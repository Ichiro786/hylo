package us.snakepit.hylo.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import us.snakepit.hylo.core.database.dao.AgentProfileDao
import us.snakepit.hylo.core.database.dao.MachineDao
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.protocol.ClientCapabilitiesParams
import us.snakepit.hylo.core.protocol.ClientCapabilitiesResult
import us.snakepit.hylo.core.protocol.ClientHelloParams
import us.snakepit.hylo.core.protocol.EmptyRpcParams
import us.snakepit.hylo.core.protocol.GatewayEvent
import us.snakepit.hylo.core.protocol.GatewayMethods
import us.snakepit.hylo.core.protocol.GatewayReadyPayload
import us.snakepit.hylo.core.protocol.HyloJson
import us.snakepit.hylo.core.protocol.IncomingRpcFrame
import us.snakepit.hylo.core.protocol.JsonRpcError
import us.snakepit.hylo.core.protocol.JsonRpcErrorCodes
import us.snakepit.hylo.core.protocol.JsonRpcRequest
import us.snakepit.hylo.core.protocol.ProfilesListParams
import us.snakepit.hylo.core.protocol.ProfilesListResult
import us.snakepit.hylo.core.protocol.RuntimeDescribeResult
import us.snakepit.hylo.core.protocol.ServerRequestFrame
import us.snakepit.hylo.core.protocol.SessionResumedResult
import us.snakepit.hylo.core.protocol.buildMethodNotFoundResponse
import us.snakepit.hylo.core.protocol.buildSubprotocolHeaderValue
import us.snakepit.hylo.core.protocol.parseIncomingRpcFrame
import us.snakepit.hylo.core.security.CredentialVault
import us.snakepit.hylo.core.security.EndpointSecurityException
import us.snakepit.hylo.core.security.EndpointSecurityValidator
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.min
import kotlin.random.Random

/**
 * Canonical Hermes Gateway Webapp `/api/ws` (`hermes-gateway-v1`) connection & authority handshake
 * engine (`D1`, `D10`, `D11`, `D13`, `D14`).
 *
 * - Mints a fresh 30-second single-use ticket via `POST /api/auth/ws-ticket` before every dial and reconnect.
 * - Upgrades `/api/ws` carrying `Sec-WebSocket-Protocol: hermes-gateway-v1, hermes-gateway-ticket.<ticket>`
 *   with zero credentials in the URL query string or `Authorization` header.
 * - Executes `client.hello` (`capabilities = {server_requests = true}`, `watermarks`, `session_epochs`)
 *   when `gateway.ready.resumed_handshake == true`, falling back automatically on `-32601` to
 *   `client.capabilities({server_requests = true})` on the same WebSocket.
 * - Fetches `runtime.describe` + `profiles.list` immediately to hydrate [AgentProfileDao] while
 *   preserving user-customized seed colors and polygon shapes.
 * - Answers any incoming Wave 1 `server_request` immediately with JSON-RPC `-32601` (`Method not found`)
 *   so the agent never blocks waiting for an interactive UI handler.
 * - Maintains liveness via `ping` every [pingIntervalMs] (`25s`), reconnects with capped exponential
 *   backoff (`500ms` -> `30s` + `±20%` jitter), and triggers singleflight refresh on WebSocket close `4401`.
 */
class GatewaySessionEngine(
    okHttpClient: OkHttpClient,
    private val restClient: HermesGatewayRestClient,
    private val tokenRefreshCoordinator: TokenRefreshCoordinator,
    private val endpointSecurityValidator: EndpointSecurityValidator,
    private val credentialVault: CredentialVault,
    private val machineDao: MachineDao,
    private val agentProfileDao: AgentProfileDao,
    private val scope: CoroutineScope,
    private val json: Json = HyloJson,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val pingIntervalMs: Long = DEFAULT_PING_INTERVAL_MS,
    private val rpcTimeoutMs: Long = DEFAULT_RPC_TIMEOUT_MS,
    private val initialBackoffMs: Long = DEFAULT_INITIAL_BACKOFF_MS,
    private val maxBackoffMs: Long = DEFAULT_MAX_BACKOFF_MS,
    private val jitterFactorProvider: () -> Double = {
        Random.Default.nextDouble(-DEFAULT_JITTER_RATIO, DEFAULT_JITTER_RATIO)
    },
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
) {
    private val wsHttpClient: OkHttpClient = okHttpClient.newBuilder()
        .enforceCleartextEndpointSecurity(endpointSecurityValidator)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val _connectionState = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Disconnected)
    val connectionState: StateFlow<ConnectionStatus> = _connectionState.asStateFlow()

    private val _activeMachineId = MutableStateFlow<String?>(null)
    val activeMachineId: StateFlow<String?> = _activeMachineId.asStateFlow()

    private val _events = MutableSharedFlow<GatewayEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<GatewayEvent> = _events.asSharedFlow()

    private val requestIdCounter = AtomicLong(0L)
    private val activeWebSocketRef = AtomicReference<WebSocket?>(null)
    private val stateLock = Any()
    private var connectionJob: Job? = null

    private val perMachineWatermarks = ConcurrentHashMap<String, ConcurrentHashMap<String, Long>>()
    private val perMachineSessionEpochs = ConcurrentHashMap<String, ConcurrentHashMap<String, String>>()

    private val rootExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        val machineId = _activeMachineId.value.orEmpty()
        closeActiveSocketQuietly(NORMAL_CLOSE_CODE, "engine error")
        _connectionState.value = if (machineId.isNotEmpty()) {
            ConnectionStatus.Reconnecting(
                machineId = machineId,
                attempt = 1,
                nextDelayMs = initialBackoffMs,
                lastError = throwable.message ?: throwable::class.java.simpleName,
            )
        } else {
            ConnectionStatus.Disconnected
        }
    }

    fun updateSessionCursor(
        machineId: String,
        sessionId: String,
        seq: Long,
        epoch: String? = null,
    ) {
        perMachineWatermarks
            .computeIfAbsent(machineId) { ConcurrentHashMap() }[sessionId] = seq
        if (!epoch.isNullOrBlank()) {
            perMachineSessionEpochs
                .computeIfAbsent(machineId) { ConcurrentHashMap() }[sessionId] = epoch
        }
    }

    fun connect(machineId: String, force: Boolean = false) {
        if (machineId.isBlank()) return
        synchronized(stateLock) {
            val currentState = _connectionState.value
            val alreadyManagingSameMachine = !force &&
                _activeMachineId.value == machineId &&
                connectionJob?.isActive == true &&
                currentState !is ConnectionStatus.Disconnected &&
                currentState !is ConnectionStatus.ReauthRequired
            if (alreadyManagingSameMachine) {
                return
            }

            connectionJob?.cancel()
            closeActiveSocketQuietly(NORMAL_CLOSE_CODE, "switching session")
            _activeMachineId.value = machineId
            _connectionState.value = ConnectionStatus.Connecting(machineId = machineId)

            connectionJob = scope.launch(rootExceptionHandler) {
                runManagedSession(machineId)
            }
        }
    }

    fun reconnect() {
        val targetMachineId = _activeMachineId.value
        if (!targetMachineId.isNullOrBlank()) {
            connect(machineId = targetMachineId, force = true)
        } else {
            scope.launch(rootExceptionHandler) {
                val primary = withContext(ioDispatcher) { machineDao.getPrimaryMachine() }
                if (primary != null) {
                    connect(machineId = primary.machineId, force = true)
                }
            }
        }
    }

    fun disconnect() {
        synchronized(stateLock) {
            connectionJob?.cancel()
            connectionJob = null
            _activeMachineId.value = null
            closeActiveSocketQuietly(NORMAL_CLOSE_CODE, "client disconnect")
            _connectionState.value = ConnectionStatus.Disconnected
        }
    }

    private suspend fun runManagedSession(machineId: String) = coroutineScope {
        val expiryWatcher = launch {
            tokenRefreshCoordinator.sessionExpiredEvents.collect { expired ->
                if (expired.machineId == machineId) {
                    closeActiveSocketQuietly(NORMAL_CLOSE_CODE, "session expired")
                    _connectionState.value = ConnectionStatus.ReauthRequired(
                        machineId = machineId,
                        reason = expired.detail,
                    )
                }
            }
        }

        try {
            runReconnectLoop(machineId)
        } finally {
            expiryWatcher.cancel()
        }
    }

    private suspend fun runReconnectLoop(machineId: String) {
        var reconnectAttempt = 0
        var refreshedAfter4401 = false

        while (true) {
            val machine = withContext(ioDispatcher) { machineDao.getMachineById(machineId) }
            if (machine == null) {
                _connectionState.value = ConnectionStatus.Disconnected
                return
            }

            val validEndpoint = try {
                withContext(ioDispatcher) {
                    endpointSecurityValidator.requireValid(
                        rawUrl = machine.baseUrl,
                        allowPrivateCleartext = machine.allowPrivateCleartext,
                    )
                }
            } catch (securityEx: EndpointSecurityException) {
                _connectionState.value = ConnectionStatus.Disconnected
                return
            }

            val ticketResponse = try {
                restClient.mintWsTicket(
                    machineId = machine.machineId,
                    baseUrl = validEndpoint.normalizedBaseUrl,
                    allowPrivateCleartext = machine.allowPrivateCleartext,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (netEx: GatewayNetworkException) {
                when (val err = netEx.error) {
                    is GatewayNetworkError.SessionExpired -> {
                        _connectionState.value = ConnectionStatus.ReauthRequired(
                            machineId = machineId,
                            reason = err.detail,
                        )
                        return
                    }
                    is GatewayNetworkError.EndpointRejected -> {
                        _connectionState.value = ConnectionStatus.Disconnected
                        return
                    }
                    else -> {
                        val backoffMs = scheduleBackoff(machineId, reconnectAttempt, err.message)
                        reconnectAttempt++
                        delay(backoffMs)
                        continue
                    }
                }
            } catch (unexpected: Throwable) {
                val backoffMs = scheduleBackoff(
                    machineId = machineId,
                    attempt = reconnectAttempt,
                    errorMessage = unexpected.message ?: unexpected::class.java.simpleName,
                )
                reconnectAttempt++
                delay(backoffMs)
                continue
            }

            val customHeaders = withContext(ioDispatcher) {
                credentialVault.getCredentials(machineId)?.customHeaders.orEmpty()
            }

            val wsUrl = validEndpoint.toWebSocketUrl("/api/ws")
            val upgradeRequest = Request.Builder()
                .url(wsUrl)
                .withCleartextPolicy(allowPrivateCleartext = machine.allowPrivateCleartext)
                .applyCustomHeaders(customHeaders, allowAuthorization = false)
                .header("Sec-WebSocket-Protocol", buildSubprotocolHeaderValue(ticketResponse.ticket))
                .build()

            val socketContext = ActiveSocketContext(machineId = machineId)
            val webSocket = wsHttpClient.newWebSocket(upgradeRequest, socketContext.listener)
            activeWebSocketRef.set(webSocket)

            val disconnectOutcome: SocketDisconnect = try {
                val readyPayload = awaitOnIo(rpcTimeoutMs) {
                    socketContext.readyDeferred.await()
                }
                val handshakeOutcome = performAuthorityHandshake(
                    machine = machine,
                    normalizedBaseUrl = validEndpoint.normalizedBaseUrl,
                    webSocket = webSocket,
                    socketContext = socketContext,
                    readyPayload = readyPayload,
                )

                reconnectAttempt = 0
                refreshedAfter4401 = false
                withContext(ioDispatcher) {
                    machineDao.updateLastConnected(machineId, clockEpochMs())
                }

                _connectionState.value = ConnectionStatus.Connected(
                    machineId = machineId,
                    runtime = handshakeOutcome.runtime,
                    usedClientHello = handshakeOutcome.usedClientHello,
                    skin = handshakeOutcome.runtime?.skin ?: readyPayload.skin,
                )

                awaitDisconnectWithPeriodicPing(
                    webSocket = webSocket,
                    socketContext = socketContext,
                )
            } catch (cancelled: CancellationException) {
                runCatching { webSocket.close(NORMAL_CLOSE_CODE, "cancelled") }
                activeWebSocketRef.compareAndSet(webSocket, null)
                throw cancelled
            } catch (earlyClose: SocketClosedException) {
                earlyClose.disconnect
            } catch (handshakeError: Throwable) {
                runCatching { webSocket.close(PROTOCOL_RETRY_CLOSE_CODE, "handshake retry") }
                SocketDisconnect.Failed(handshakeError, httpCode = null)
            } finally {
                activeWebSocketRef.compareAndSet(webSocket, null)
            }

            if (_connectionState.value is ConnectionStatus.ReauthRequired) {
                return
            }

            val isWsAuthRejection = (disconnectOutcome is SocketDisconnect.Closed &&
                disconnectOutcome.code == WS_CLOSE_AUTH_REJECTED) ||
                (disconnectOutcome is SocketDisconnect.Failed && disconnectOutcome.httpCode == 401)

            if (isWsAuthRejection) {
                if (refreshedAfter4401) {
                    val expired = tokenRefreshCoordinator.markSessionExpired(
                        machineId = machineId,
                        detail = "Gateway rejected WebSocket credentials after refresh. Sign in again.",
                    )
                    _connectionState.value = ConnectionStatus.ReauthRequired(
                        machineId = machineId,
                        reason = expired.detail,
                    )
                    return
                }

                val refreshOutcome = tokenRefreshCoordinator.refresh(
                    machineId = machine.machineId,
                    baseUrl = validEndpoint.normalizedBaseUrl,
                    allowPrivateCleartext = machine.allowPrivateCleartext,
                )
                when (refreshOutcome) {
                    is AuthRefreshOutcome.Refreshed -> {
                        refreshedAfter4401 = true
                        continue
                    }
                    is AuthRefreshOutcome.SessionExpired -> {
                        _connectionState.value = ConnectionStatus.ReauthRequired(
                            machineId = machineId,
                            reason = refreshOutcome.detail,
                        )
                        return
                    }
                    is AuthRefreshOutcome.TransientFailure -> {
                        val backoffMs = scheduleBackoff(
                            machineId = machineId,
                            attempt = reconnectAttempt,
                            errorMessage = refreshOutcome.error.message,
                        )
                        reconnectAttempt++
                        delay(backoffMs)
                        continue
                    }
                }
            }

            val disconnectSummary = when (disconnectOutcome) {
                is SocketDisconnect.Closed ->
                    "Connection closed (${disconnectOutcome.code}${disconnectOutcome.reason.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()})"
                is SocketDisconnect.Failed ->
                    disconnectOutcome.throwable.message ?: disconnectOutcome.throwable::class.java.simpleName
            }
            val backoffMs = scheduleBackoff(
                machineId = machineId,
                attempt = reconnectAttempt,
                errorMessage = disconnectSummary,
            )
            reconnectAttempt++
            delay(backoffMs)
        }
    }

    private suspend fun performAuthorityHandshake(
        machine: MachineEntity,
        normalizedBaseUrl: String,
        webSocket: WebSocket,
        socketContext: ActiveSocketContext,
        readyPayload: GatewayReadyPayload,
    ): HandshakeOutcome {
        val capabilities = ClientCapabilitiesParams(serverRequests = true)
        var usedClientHello = false

        if (readyPayload.resumedHandshake == true) {
            val watermarksSnapshot = perMachineWatermarks[machine.machineId]?.toMap().orEmpty()
            val epochsSnapshot = perMachineSessionEpochs[machine.machineId]?.toMap().orEmpty()
            val helloParams = ClientHelloParams(
                capabilities = capabilities,
                watermarks = watermarksSnapshot,
                sessionEpochs = epochsSnapshot,
            )
            val helloResponse = sendRawRpc(
                webSocket = webSocket,
                socketContext = socketContext,
                method = GatewayMethods.CLIENT_HELLO,
                params = helloParams,
                paramsSerializer = ClientHelloParams.serializer(),
            )
            val helloErr = helloResponse.error
            if (helloErr != null) {
                if (helloErr.code == JsonRpcErrorCodes.METHOD_NOT_FOUND) {
                    // Fallback on the SAME socket to client.capabilities (D14)
                    sendTypedRpc(
                        webSocket = webSocket,
                        socketContext = socketContext,
                        method = GatewayMethods.CLIENT_CAPABILITIES,
                        params = capabilities,
                        paramsSerializer = ClientCapabilitiesParams.serializer(),
                        resultSerializer = ClientCapabilitiesResult.serializer(),
                    )
                    usedClientHello = false
                } else {
                    throw GatewayRpcException(GatewayMethods.CLIENT_HELLO, helloErr)
                }
            } else {
                val resultElement = helloResponse.result
                    ?: throw IOException("client.hello response omitted result")
                val resumed = json.decodeFromJsonElement(SessionResumedResult.serializer(), resultElement)
                applyReplayWatermarks(machine.machineId, resumed)
                for (openReq in resumed.openRequests) {
                    socketContext.replyMethodNotFoundOnce(
                        webSocket = webSocket,
                        idString = openReq.id,
                        rawId = JsonPrimitive(openReq.id),
                    )
                }
                usedClientHello = true
            }
        } else {
            sendTypedRpc(
                webSocket = webSocket,
                socketContext = socketContext,
                method = GatewayMethods.CLIENT_CAPABILITIES,
                params = capabilities,
                paramsSerializer = ClientCapabilitiesParams.serializer(),
                resultSerializer = ClientCapabilitiesResult.serializer(),
            )
            usedClientHello = false
        }

        return coroutineScope {
            val runtimeDeferred = async {
                val resp = sendRawRpc(
                    webSocket = webSocket,
                    socketContext = socketContext,
                    method = GatewayMethods.RUNTIME_DESCRIBE,
                    params = EmptyRpcParams(),
                    paramsSerializer = EmptyRpcParams.serializer(),
                )
                val err = resp.error
                when {
                    err == null && resp.result != null ->
                        json.decodeFromJsonElement(RuntimeDescribeResult.serializer(), resp.result!!)
                    err != null && err.code == JsonRpcErrorCodes.METHOD_NOT_FOUND -> null
                    err != null -> throw GatewayRpcException(GatewayMethods.RUNTIME_DESCRIBE, err)
                    else -> null
                }
            }

            val profilesDeferred = async {
                val resp = sendRawRpc(
                    webSocket = webSocket,
                    socketContext = socketContext,
                    method = GatewayMethods.PROFILES_LIST,
                    params = ProfilesListParams(),
                    paramsSerializer = ProfilesListParams.serializer(),
                )
                val err = resp.error
                val rpcProfiles = when {
                    err == null && resp.result != null ->
                        json.decodeFromJsonElement(ProfilesListResult.serializer(), resp.result!!)
                    err != null && err.code == JsonRpcErrorCodes.METHOD_NOT_FOUND -> null
                    err != null -> throw GatewayRpcException(GatewayMethods.PROFILES_LIST, err)
                    else -> null
                }
                if (rpcProfiles != null && rpcProfiles.profiles.isNotEmpty()) {
                    rpcProfiles
                } else {
                    try {
                        restClient.listProfiles(
                            machineId = machine.machineId,
                            baseUrl = normalizedBaseUrl,
                            allowPrivateCleartext = machine.allowPrivateCleartext,
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                        rpcProfiles
                    }
                }
            }

            val runtimeResult = runtimeDeferred.await()
            val profilesResult = profilesDeferred.await()

            if (profilesResult != null && profilesResult.profiles.isNotEmpty()) {
                withContext(ioDispatcher) {
                    agentProfileDao.syncDescriptorsForMachine(
                        machineId = machine.machineId,
                        descriptors = profilesResult.profiles,
                        updatedAtEpochMs = clockEpochMs(),
                    )
                    if (profilesResult.profiles.none { it.name == machine.activeProfileName }) {
                        val fallbackProfile = profilesResult.profiles.firstOrNull { it.isDefault }?.name
                            ?: profilesResult.profiles.first().name
                        machineDao.updateActiveProfile(machine.machineId, fallbackProfile)
                    }
                }
            }

            HandshakeOutcome(
                runtime = runtimeResult,
                usedClientHello = usedClientHello,
            )
        }
    }

    private fun applyReplayWatermarks(
        machineId: String,
        resumed: SessionResumedResult,
    ) {
        val watermarks = perMachineWatermarks.computeIfAbsent(machineId) { ConcurrentHashMap() }
        val epochs = perMachineSessionEpochs.computeIfAbsent(machineId) { ConcurrentHashMap() }
        for (snapshot in resumed.perSessionReplay) {
            if (snapshot.error == "not_found") {
                watermarks.remove(snapshot.sessionId)
                epochs.remove(snapshot.sessionId)
                continue
            }
            if (snapshot.error == null) {
                val seq = maxOf(snapshot.latestSeq, snapshot.lastSequence)
                if (seq > 0L) {
                    watermarks[snapshot.sessionId] = seq
                }
                val resolvedEpoch = snapshot.epoch.ifBlank { snapshot.replayEpoch }
                if (resolvedEpoch.isNotBlank()) {
                    epochs[snapshot.sessionId] = resolvedEpoch
                }
            }
        }
    }

    private suspend fun awaitDisconnectWithPeriodicPing(
        webSocket: WebSocket,
        socketContext: ActiveSocketContext,
    ): SocketDisconnect = coroutineScope {
        val pingJob = launch {
            while (isActive && !socketContext.disconnectDeferred.isCompleted) {
                delay(pingIntervalMs)
                if (socketContext.disconnectDeferred.isCompleted) break
                try {
                    val pingResponse = sendRawRpc(
                        webSocket = webSocket,
                        socketContext = socketContext,
                        method = GatewayMethods.PING,
                        params = EmptyRpcParams(),
                        paramsSerializer = EmptyRpcParams.serializer(),
                    )
                    val err = pingResponse.error
                    if (err != null && err.code != JsonRpcErrorCodes.METHOD_NOT_FOUND) {
                        throw GatewayRpcException(GatewayMethods.PING, err)
                    }
                    if (err == null && pingResponse.result == null) {
                        throw IOException("JSON-RPC response for '${GatewayMethods.PING}' omitted result.")
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (pingFailure: Throwable) {
                    runCatching { webSocket.close(PROTOCOL_RETRY_CLOSE_CODE, "ping timeout") }
                    socketContext.failAll(SocketDisconnect.Failed(pingFailure, httpCode = null))
                    break
                }
            }
        }

        try {
            socketContext.disconnectDeferred.await()
        } finally {
            pingJob.cancel()
        }
    }

    private suspend fun <P, R> sendTypedRpc(
        webSocket: WebSocket,
        socketContext: ActiveSocketContext,
        method: String,
        params: P,
        paramsSerializer: KSerializer<P>,
        resultSerializer: KSerializer<R>,
    ): R {
        val response = sendRawRpc(
            webSocket = webSocket,
            socketContext = socketContext,
            method = method,
            params = params,
            paramsSerializer = paramsSerializer,
        )
        val err = response.error
        if (err != null) {
            throw GatewayRpcException(method, err)
        }
        val resultElement = response.result
            ?: throw IOException("JSON-RPC response for '$method' omitted result.")
        return json.decodeFromJsonElement(resultSerializer, resultElement)
    }

    private suspend fun <P> sendRawRpc(
        webSocket: WebSocket,
        socketContext: ActiveSocketContext,
        method: String,
        params: P,
        paramsSerializer: KSerializer<P>,
    ): IncomingRpcFrame.Response {
        val id = "hylo-${requestIdCounter.incrementAndGet()}"
        val responseDeferred = CompletableDeferred<IncomingRpcFrame.Response>()
        socketContext.registerPendingRpc(id, responseDeferred)

        val encodedFrame = json.encodeToString(
            JsonRpcRequest.serializer(paramsSerializer),
            JsonRpcRequest(
                id = id,
                method = method,
                params = params,
            ),
        )

        val enqueued = webSocket.send(encodedFrame)
        if (!enqueued) {
            socketContext.removePendingRpc(id)
            val existingDisconnect = socketContext.currentDisconnectOrNull()
            if (existingDisconnect != null) {
                throw SocketClosedException(existingDisconnect)
            }
            throw IOException("Failed to enqueue JSON-RPC frame '$method' on WebSocket.")
        }

        return try {
            awaitOnIo(rpcTimeoutMs) {
                responseDeferred.await()
            }
        } finally {
            socketContext.removePendingRpc(id)
        }
    }

    private suspend fun <T> awaitOnIo(
        timeoutMs: Long,
        block: suspend () -> T,
    ): T = withContext(ioDispatcher) {
        try {
            withTimeout(timeoutMs) {
                block()
            }
        } catch (_: TimeoutCancellationException) {
            ensureActive()
            throw IOException("RPC timeout")
        }
    }

    private fun scheduleBackoff(
        machineId: String,
        attempt: Int,
        errorMessage: String?,
    ): Long {
        val delayMs = computeReconnectDelayMs(
            attempt = attempt,
            initialDelayMs = initialBackoffMs,
            maxDelayMs = maxBackoffMs,
            jitterFraction = jitterFactorProvider(),
        )
        _connectionState.value = ConnectionStatus.Reconnecting(
            machineId = machineId,
            attempt = attempt + 1,
            nextDelayMs = delayMs,
            lastError = errorMessage,
        )
        return delayMs
    }

    private fun closeActiveSocketQuietly(code: Int, reason: String) {
        val existing = activeWebSocketRef.getAndSet(null) ?: return
        runCatching { existing.close(code, reason) }
    }

    private data class HandshakeOutcome(
        val runtime: RuntimeDescribeResult?,
        val usedClientHello: Boolean,
    )

    private sealed interface SocketDisconnect {
        data class Closed(val code: Int, val reason: String) : SocketDisconnect
        data class Failed(val throwable: Throwable, val httpCode: Int?) : SocketDisconnect
    }

    private class SocketClosedException(
        val disconnect: SocketDisconnect,
    ) : IOException("WebSocket closed: $disconnect")

    class GatewayRpcException(
        val method: String,
        val rpcError: JsonRpcError,
    ) : IOException("JSON-RPC '$method' failed (${rpcError.code}): ${rpcError.message}")

    private inner class ActiveSocketContext(
        private val machineId: String,
    ) {
        val readyDeferred = CompletableDeferred<GatewayReadyPayload>()
        val disconnectDeferred = CompletableDeferred<SocketDisconnect>()
        private val pendingRpc = ConcurrentHashMap<String, CompletableDeferred<IncomingRpcFrame.Response>>()
        private val answeredServerRequestIds = LinkedHashSet<String>()
        private val closedFlag = AtomicReference<SocketDisconnect?>(null)

        fun currentDisconnectOrNull(): SocketDisconnect? = closedFlag.get()

        fun registerPendingRpc(
            id: String,
            deferred: CompletableDeferred<IncomingRpcFrame.Response>,
        ) {
            pendingRpc[id] = deferred
            val closed = closedFlag.get()
            if (closed != null) {
                pendingRpc.remove(id)?.completeExceptionally(SocketClosedException(closed))
            }
        }

        fun removePendingRpc(id: String) {
            pendingRpc.remove(id)
        }

        fun replyMethodNotFoundOnce(
            webSocket: WebSocket,
            idString: String,
            rawId: JsonPrimitive,
        ) {
            val shouldReply = synchronized(answeredServerRequestIds) {
                if (!answeredServerRequestIds.add(idString)) {
                    false
                } else {
                    if (answeredServerRequestIds.size > MAX_ANSWERED_SERVER_REQUEST_IDS) {
                        val iterator = answeredServerRequestIds.iterator()
                        if (iterator.hasNext()) {
                            iterator.next()
                            iterator.remove()
                        }
                    }
                    true
                }
            }
            if (shouldReply) {
                webSocket.send(
                    buildMethodNotFoundResponse(
                        id = rawId,
                        json = json,
                    ),
                )
            }
        }

        fun failAll(disconnect: SocketDisconnect) {
            closedFlag.compareAndSet(null, disconnect)
            val effective = closedFlag.get() ?: disconnect
            disconnectDeferred.complete(effective)
            val closedEx = SocketClosedException(effective)
            readyDeferred.completeExceptionally(closedEx)
            val ids = pendingRpc.keys.toList()
            for (id in ids) {
                pendingRpc.remove(id)?.completeExceptionally(closedEx)
            }
        }

        val listener: WebSocketListener = object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val parsed = runCatching { parseIncomingRpcFrame(text, json) }.getOrNull() ?: return
                when (parsed) {
                    is ServerRequestFrame -> {
                        replyMethodNotFoundOnce(
                            webSocket = webSocket,
                            idString = parsed.id,
                            rawId = parsed.rawId,
                        )
                    }

                    is IncomingRpcFrame.Response -> {
                        val id = parsed.id?.content ?: return
                        pendingRpc.remove(id)?.complete(parsed)
                    }

                    is IncomingRpcFrame.EventNotification -> {
                        if (!parsed.sessionId.isNullOrBlank() && parsed.seq != null) {
                            updateSessionCursor(
                                machineId = machineId,
                                sessionId = parsed.sessionId!!,
                                seq = parsed.seq!!,
                            )
                        }
                        _events.tryEmit(parsed.event)
                        when (val event = parsed.event) {
                            is GatewayEvent.GatewayReady -> {
                                readyDeferred.complete(event.payload)
                            }
                            is GatewayEvent.SkinChanged -> {
                                _connectionState.update { current ->
                                    if (current is ConnectionStatus.Connected && current.machineId == machineId) {
                                        current.copy(skin = event.payload)
                                    } else {
                                        current
                                    }
                                }
                            }
                            is GatewayEvent.Unknown -> Unit
                        }
                    }
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                val validEchoCode = if (code in 1000..4999) code else NORMAL_CLOSE_CODE
                runCatching { webSocket.close(validEchoCode, reason.take(120)) }
                failAll(SocketDisconnect.Closed(code = code, reason = reason))
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                failAll(SocketDisconnect.Closed(code = code, reason = reason))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                failAll(SocketDisconnect.Failed(throwable = t, httpCode = response?.code))
            }
        }
    }

    companion object {
        const val DEFAULT_PING_INTERVAL_MS: Long = 25_000L
        const val DEFAULT_RPC_TIMEOUT_MS: Long = 15_000L
        const val DEFAULT_INITIAL_BACKOFF_MS: Long = 500L
        const val DEFAULT_MAX_BACKOFF_MS: Long = 30_000L
        const val DEFAULT_JITTER_RATIO: Double = 0.20

        const val WS_CLOSE_AUTH_REJECTED: Int = 4401
        private const val NORMAL_CLOSE_CODE: Int = 1000
        private const val PROTOCOL_RETRY_CLOSE_CODE: Int = 4000
        private const val MAX_ANSWERED_SERVER_REQUEST_IDS: Int = 256

        /**
         * Computes capped exponential reconnect backoff (`500ms` -> `30s`) with bounded jitter (`D14`).
         */
        fun computeReconnectDelayMs(
            attempt: Int,
            initialDelayMs: Long = DEFAULT_INITIAL_BACKOFF_MS,
            maxDelayMs: Long = DEFAULT_MAX_BACKOFF_MS,
            jitterFraction: Double = 0.0,
        ): Long {
            val safeShift = attempt.coerceIn(0, 16)
            val baseDelay = min(maxDelayMs, initialDelayMs * (1L shl safeShift))
            val clampedJitter = jitterFraction.coerceIn(-DEFAULT_JITTER_RATIO, DEFAULT_JITTER_RATIO)
            val jittered = (baseDelay * (1.0 + clampedJitter)).toLong()
            return jittered.coerceAtLeast(100L)
        }
    }
}
