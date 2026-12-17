package us.snakepit.hylo.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.protocol.BrowserStreamAck
import us.snakepit.hylo.core.protocol.BrowserStreamKey
import us.snakepit.hylo.core.protocol.BrowserStreamMetaEvent
import us.snakepit.hylo.core.protocol.BrowserStreamMode
import us.snakepit.hylo.core.protocol.BrowserStreamNav
import us.snakepit.hylo.core.protocol.BrowserStreamScroll
import us.snakepit.hylo.core.protocol.BrowserStreamTap
import us.snakepit.hylo.core.protocol.BrowserStreamText
import us.snakepit.hylo.core.protocol.BrowserStreamViewport
import us.snakepit.hylo.core.protocol.HyloJson
import us.snakepit.hylo.core.protocol.buildSubprotocolHeaderValue
import us.snakepit.hylo.core.security.CredentialVault
import us.snakepit.hylo.core.security.EndpointSecurityValidator
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

sealed interface BrowserStreamConnectionState {
    data object Idle : BrowserStreamConnectionState
    data object Connecting : BrowserStreamConnectionState
    data object Connected : BrowserStreamConnectionState
    data class Closed(val code: Int, val reason: String) : BrowserStreamConnectionState
    data class Error(val message: String) : BrowserStreamConnectionState
}

class BrowserStreamFrame(
    val frameId: Int,
    val imageBytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is BrowserStreamFrame && frameId == other.frameId)

    override fun hashCode(): Int = frameId

    override fun toString(): String = "BrowserStreamFrame(frameId=$frameId, bytes=${imageBytes.size})"
}

data class BrowserStreamState(
    val connectionState: BrowserStreamConnectionState = BrowserStreamConnectionState.Idle,
    val meta: BrowserStreamMetaEvent? = null,
    val latestFrame: BrowserStreamFrame? = null,
    val interactive: Boolean = false,
    val errorMessage: String? = null,
)

class BrowserStreamClientFactory(
    private val okHttpClient: OkHttpClient,
    private val restClient: HermesGatewayRestClient,
    private val endpointSecurityValidator: EndpointSecurityValidator,
    private val credentialVault: CredentialVault? = null,
    private val json: Json = HyloJson,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    fun create(): BrowserStreamClient = BrowserStreamClient(
        okHttpClient = okHttpClient,
        restClient = restClient,
        endpointSecurityValidator = endpointSecurityValidator,
        credentialVault = credentialVault,
        json = json,
        ioDispatcher = ioDispatcher,
    )
}

/**
 * Ticket-authenticated WebSocket client for `/api/browser/stream/{session}` (Teammate Mode Phase 2).
 *
 * - Validates endpoint security and enforces cleartext opt-in before dialing.
 * - Mints a single-use ticket via `POST /api/auth/ws-ticket` and sends it via `Sec-WebSocket-Protocol`
 *   (zero credentials in URLs).
 * - Relays backpressure `ack` frames immediately after accepting each binary `0x01 + frame_id` frame.
 * - Zeroes frame byte arrays and clears state immediately on [close].
 */
class BrowserStreamClient(
    okHttpClient: OkHttpClient,
    private val restClient: HermesGatewayRestClient,
    private val endpointSecurityValidator: EndpointSecurityValidator,
    private val credentialVault: CredentialVault? = null,
    private val json: Json = HyloJson,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val wsHttpClient: OkHttpClient = okHttpClient.newBuilder()
        .enforceCleartextEndpointSecurity(endpointSecurityValidator)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val _state = MutableStateFlow(BrowserStreamState())
    val state: StateFlow<BrowserStreamState> = _state.asStateFlow()

    private val socketRef = AtomicReference<WebSocket?>(null)
    private val isClosed = AtomicBoolean(false)

    suspend fun connect(
        machine: MachineEntity,
        browserSessionId: String,
        interactive: Boolean,
    ) {
        val trimmedSession = browserSessionId.trim()
        if (trimmedSession.isEmpty()) {
            _state.update {
                it.copy(
                    connectionState = BrowserStreamConnectionState.Error("Browser session ID is missing."),
                    errorMessage = "Browser session ID is missing.",
                )
            }
            return
        }
        if (trimmedSession == "." ||
            trimmedSession == ".." ||
            trimmedSession.any { it == '/' || it == '\\' || it == '?' || it == '#' || it < ' ' }
        ) {
            _state.update {
                it.copy(
                    connectionState = BrowserStreamConnectionState.Error("Invalid browser session ID."),
                    errorMessage = "Invalid browser session ID.",
                )
            }
            return
        }

        isClosed.set(false)
        closeActiveSocketQuietly()
        _state.value = BrowserStreamState(
            connectionState = BrowserStreamConnectionState.Connecting,
            interactive = interactive,
        )

        try {
            val validEndpoint = withContext(ioDispatcher) {
                endpointSecurityValidator.requireValid(
                    rawUrl = machine.baseUrl,
                    allowPrivateCleartext = machine.allowPrivateCleartext,
                )
            }
            val ticket = restClient.mintWsTicket(
                machineId = machine.machineId,
                baseUrl = validEndpoint.normalizedBaseUrl,
                allowPrivateCleartext = machine.allowPrivateCleartext,
            )
            if (isClosed.get()) return

            val customHeaders = withContext(ioDispatcher) {
                credentialVault?.getCredentials(machine.machineId)?.customHeaders.orEmpty()
            }
            val encodedId = URLEncoder.encode(trimmedSession, "UTF-8").replace("+", "%20")
            val wsUrl = validEndpoint.toWebSocketUrl("/api/browser/stream/$encodedId")
            val request = Request.Builder()
                .url(wsUrl)
                .withCleartextPolicy(allowPrivateCleartext = machine.allowPrivateCleartext)
                .applyCustomHeaders(customHeaders, allowAuthorization = false)
                .header("Sec-WebSocket-Protocol", buildSubprotocolHeaderValue(ticket.ticket))
                .build()

            val socket = wsHttpClient.newWebSocket(request, createListener(interactive))
            if (!socketRef.compareAndSet(null, socket)) {
                socket.close(NORMAL_CLOSE_CODE, "superseded")
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            val message = err.message ?: "Unable to connect to live browser stream."
            _state.update {
                it.copy(
                    connectionState = BrowserStreamConnectionState.Error(message),
                    errorMessage = message,
                )
            }
        }
    }

    fun setInteractive(interactive: Boolean): Boolean {
        _state.update { it.copy(interactive = interactive) }
        return sendPayload(BrowserStreamMode.serializer(), BrowserStreamMode(interactive = interactive))
    }

    fun sendTap(
        xNorm: Double,
        yNorm: Double,
        button: String = "left",
        clickCount: Int = 1,
    ): Boolean = sendPayload(
        BrowserStreamTap.serializer(),
        BrowserStreamTap(
            xNorm = xNorm.coerceIn(0.0, 1.0),
            yNorm = yNorm.coerceIn(0.0, 1.0),
            button = button,
            clickCount = clickCount,
        ),
    )

    fun sendScroll(
        xNorm: Double,
        yNorm: Double,
        deltaX: Double,
        deltaY: Double,
    ): Boolean = sendPayload(
        BrowserStreamScroll.serializer(),
        BrowserStreamScroll(
            xNorm = xNorm.coerceIn(0.0, 1.0),
            yNorm = yNorm.coerceIn(0.0, 1.0),
            deltaX = deltaX,
            deltaY = deltaY,
        ),
    )

    fun sendText(value: String): Boolean {
        if (value.isEmpty()) return false
        return sendPayload(BrowserStreamText.serializer(), BrowserStreamText(value = value))
    }

    fun sendKey(key: String): Boolean {
        if (key.isBlank()) return false
        return sendPayload(BrowserStreamKey.serializer(), BrowserStreamKey(key = key))
    }

    fun sendNav(action: String): Boolean {
        if (action.isBlank()) return false
        return sendPayload(BrowserStreamNav.serializer(), BrowserStreamNav(action = action))
    }

    fun sendViewport(width: Int, height: Int, mobile: Boolean): Boolean = sendPayload(
        BrowserStreamViewport.serializer(),
        BrowserStreamViewport(width = width, height = height, mobile = mobile),
    )

    fun close() {
        isClosed.set(true)
        closeActiveSocketQuietly()
        val prevFrame = _state.value.latestFrame
        prevFrame?.imageBytes?.fill(0)
        _state.value = BrowserStreamState(
            connectionState = BrowserStreamConnectionState.Closed(NORMAL_CLOSE_CODE, "closed"),
            meta = null,
            latestFrame = null,
            interactive = false,
            errorMessage = null,
        )
    }

    private fun closeActiveSocketQuietly() {
        socketRef.getAndSet(null)?.let { ws ->
            runCatching { ws.close(NORMAL_CLOSE_CODE, "client closed") }
        }
    }

    private fun <T> sendPayload(
        serializer: KSerializer<T>,
        payload: T,
    ): Boolean {
        val ws = socketRef.get() ?: return false
        val encoded = json.encodeToString(serializer, payload)
        return ws.send(encoded)
    }

    private fun createListener(initialInteractive: Boolean): WebSocketListener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (isClosed.get()) {
                webSocket.close(NORMAL_CLOSE_CODE, "closed")
                return
            }
            _state.update {
                it.copy(
                    connectionState = BrowserStreamConnectionState.Connected,
                    errorMessage = null,
                )
            }
            val modeFrame = json.encodeToString(
                BrowserStreamMode.serializer(),
                BrowserStreamMode(interactive = initialInteractive),
            )
            webSocket.send(modeFrame)
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            if (isClosed.get()) return
            if (bytes.size <= 5 || bytes[0] != FRAME_TYPE_IMAGE) return
            val frameId = ((bytes[1].toInt() and 0xFF) shl 24) or
                ((bytes[2].toInt() and 0xFF) shl 16) or
                ((bytes[3].toInt() and 0xFF) shl 8) or
                (bytes[4].toInt() and 0xFF)
            val imageBytes = bytes.substring(5).toByteArray()
            val frame = BrowserStreamFrame(frameId = frameId, imageBytes = imageBytes)
            _state.update { current ->
                current.copy(
                    connectionState = BrowserStreamConnectionState.Connected,
                    latestFrame = frame,
                )
            }
            val ackJson = json.encodeToString(
                BrowserStreamAck.serializer(),
                BrowserStreamAck(frameId = frameId),
            )
            webSocket.send(ackJson)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (isClosed.get()) return
            val obj = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return
            val type = (obj["type"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            when (type) {
                "meta" -> {
                    val meta = runCatching {
                        json.decodeFromJsonElement(BrowserStreamMetaEvent.serializer(), obj)
                    }.getOrNull() ?: return
                    _state.update {
                        it.copy(
                            meta = meta,
                            errorMessage = meta.error ?: it.errorMessage,
                        )
                    }
                }
                "error" -> {
                    val msg = (obj["message"] as? JsonPrimitive)?.contentOrNull
                        ?: (obj["error"] as? JsonPrimitive)?.contentOrNull
                        ?: "Browser stream error"
                    _state.update { it.copy(errorMessage = msg) }
                }
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            runCatching { webSocket.close(code, reason) }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            socketRef.compareAndSet(webSocket, null)
            if (!isClosed.get()) {
                _state.update {
                    it.copy(connectionState = BrowserStreamConnectionState.Closed(code, reason))
                }
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            socketRef.compareAndSet(webSocket, null)
            if (!isClosed.get()) {
                val msg = t.message ?: response?.message ?: "Browser stream disconnected"
                _state.update {
                    it.copy(
                        connectionState = BrowserStreamConnectionState.Error(msg),
                        errorMessage = msg,
                    )
                }
            }
        }
    }

    companion object {
        private const val FRAME_TYPE_IMAGE: Byte = 0x01
        private const val NORMAL_CLOSE_CODE: Int = 1000
    }
}
