package us.snakepit.hylo.core.network

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import us.snakepit.hylo.core.database.HyloDatabase
import us.snakepit.hylo.core.database.dao.AgentProfileDao
import us.snakepit.hylo.core.database.dao.MachineDao
import us.snakepit.hylo.core.database.entity.AgentIdentityDefaults
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.protocol.AuthKind
import us.snakepit.hylo.core.protocol.GatewayMethods
import us.snakepit.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import us.snakepit.hylo.core.protocol.HyloJson
import us.snakepit.hylo.core.protocol.JsonRpcErrorCodes
import us.snakepit.hylo.core.protocol.ProfileDescriptor
import us.snakepit.hylo.core.security.EndpointSecurityValidator
import us.snakepit.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class GatewaySessionEngineTest {

    private lateinit var server: MockWebServer
    private lateinit var db: HyloDatabase
    private lateinit var machineDao: MachineDao
    private lateinit var agentProfileDao: AgentProfileDao
    private lateinit var credentialVault: InMemoryCredentialVault
    private lateinit var validator: EndpointSecurityValidator
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var refreshCoordinator: TokenRefreshCoordinator
    private lateinit var restClient: HermesGatewayRestClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)

        val context = ApplicationProvider.getApplicationContext<Context>()
        db = HyloDatabase.buildInMemory(context)
        machineDao = db.machineDao()
        agentProfileDao = db.agentProfileDao()

        credentialVault = InMemoryCredentialVault()
        validator = EndpointSecurityValidator()
        okHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        refreshCoordinator = TokenRefreshCoordinator(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = validator,
        )
        restClient = HermesGatewayRestClient(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = validator,
            tokenRefreshCoordinator = refreshCoordinator,
        )
    }

    private val trackedServerSockets = CopyOnWriteArrayList<WebSocket>()

    private abstract inner class ServerWsListener : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            trackedServerSockets.add(webSocket)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            runCatching { webSocket.close(code, reason) }
        }
    }

    @After
    fun tearDown() {
        for (ws in trackedServerSockets) {
            runCatching { ws.close(1000, "tearDown") }
        }
        okHttpClient.connectionPool.evictAll()
        db.close()
        server.shutdown()
    }

    private fun baseUrl(): String = "http://127.0.0.1:${server.port}"

    private suspend fun seedMachine(
        machineId: String = "machine-aurora",
        accessToken: String = "at_live_1",
        refreshToken: String = "rt_live_1",
    ): MachineEntity {
        val entity = MachineEntity(
            machineId = machineId,
            displayName = "Aurora Studio",
            baseUrl = baseUrl(),
            authKind = AuthKind.NATIVE_PKCE,
            authProviderName = "nous",
            allowPrivateCleartext = true,
            activeProfileName = "default",
            isPrimary = true,
            createdAtEpochMs = 1_000L,
        )
        machineDao.upsert(entity)
        credentialVault.saveNativeTokens(
            machineId = machineId,
            accessToken = accessToken,
            refreshToken = refreshToken,
            provider = "nous",
            userId = "jason",
        )
        return entity
    }

    private suspend fun <T> Channel<T>.receiveRealTime(timeoutMs: Long = 5_000L): T =
        withContext(Dispatchers.Default) {
            withTimeout(timeoutMs) { receive() }
        }

    private fun parseJson(raw: String): JsonObject =
        HyloJson.parseToJsonElement(raw).jsonObject

    @Test
    fun upgradeRequest_mintsTicketAndCarriesSubprotocolWithZeroQueryCredentials() = runTest {
        val machine = seedMachine(accessToken = "at_initial_secret")
        val ticketRequests = CopyOnWriteArrayList<RecordedRequest>()
        val wsUpgradeRequests = CopyOnWriteArrayList<RecordedRequest>()

        val serverSocketListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                webSocket.send(
                    """
                    {
                      "jsonrpc": "2.0",
                      "method": "event",
                      "params": {
                        "type": "gateway.ready",
                        "payload": {
                          "resumed_handshake": true,
                          "session_authority": true,
                          "replay_epoch": "ep-1"
                        }
                      }
                    }
                    """.trimIndent(),
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val root = parseJson(text)
                val id = root["id"]?.jsonPrimitive?.content ?: return
                when (root["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":["clarify","approval"]},"skin_etag":"etag-1","per_session_replay":[],"open_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-1","profile_id":"default","authority_epoch":7,"capabilities":["plugin-rpc-v1"],"session_create":{"sources":["webapp"],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}],"bot_mode_protocol":true,"install_id":"inst-1"}}""",
                    )
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path?.substringBefore('?')) {
                "/api/auth/ws-ticket" -> {
                    ticketRequests.add(request)
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"ticket":"wst_single_use_778899","ttl_seconds":30}""")
                }
                "/api/ws" -> {
                    wsUpgradeRequests.add(request)
                    MockResponse()
                        .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                        .withWebSocketUpgrade(serverSocketListener)
                }
                else -> MockResponse().setResponseCode(404)
            }
        }

        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = backgroundScope,
            jitterFactorProvider = { 0.0 },
        )

        engine.connectionState.test {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(machine.machineId)

            val connecting = awaitItem()
            assertTrue("Expected Connecting, got $connecting", connecting is ConnectionStatus.Connecting)

            val connected = awaitItem()
            assertTrue("Expected Connected, got $connected", connected is ConnectionStatus.Connected)
            cancelAndIgnoreRemainingEvents()
        }

        assertEquals(1, ticketRequests.size)
        assertEquals("POST", ticketRequests.single().method)
        assertEquals("Bearer at_initial_secret", ticketRequests.single().getHeader("Authorization"))

        assertEquals(1, wsUpgradeRequests.size)
        val upgradeReq = wsUpgradeRequests.single()
        assertEquals("/api/ws", upgradeReq.path)
        assertNull("WS upgrade URL must carry zero query parameters", upgradeReq.requestUrl?.query)
        assertFalse(upgradeReq.path.orEmpty().contains("ticket"))
        assertFalse(upgradeReq.path.orEmpty().contains("token"))
        assertNull("WS upgrade must not put Bearer token in Authorization header", upgradeReq.getHeader("Authorization"))
        assertEquals(
            "hermes-gateway-v1, hermes-gateway-ticket.wst_single_use_778899",
            upgradeReq.getHeader("Sec-WebSocket-Protocol"),
        )

        engine.disconnect()
    }

    @Test
    fun resumedHandshakeReady_sendsClientHelloRuntimeDescribeAndProfilesList_preservingCustomAppearance() = runTest {
        val machine = seedMachine()

        // Pre-seed customized "coder" profile in Room to verify appearance preservation across WS hydration
        agentProfileDao.syncDescriptorsForMachine(
            machineId = machine.machineId,
            descriptors = listOf(
                ProfileDescriptor(
                    name = "coder",
                    displayName = "Old Coder Name",
                    description = "Old description",
                    model = "old-model",
                    provider = "old-provider",
                ),
            ),
            updatedAtEpochMs = 1_000L,
        )
        agentProfileDao.updateAppearance(
            machineId = machine.machineId,
            profileName = "coder",
            seedColorArgb = AgentIdentityDefaults.PLUM_EDITORIAL_ARGB,
            shapeId = "GEM",
            updatedAtEpochMs = 2_000L,
        )

        val receivedClientFrames = Channel<JsonObject>(Channel.UNLIMITED)

        val serverSocketListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                webSocket.send(
                    """
                    {
                      "jsonrpc": "2.0",
                      "method": "event",
                      "params": {
                        "type": "gateway.ready",
                        "payload": {
                          "resumed_handshake": true,
                          "session_authority": true,
                          "replay_epoch": "ep-42"
                        }
                      }
                    }
                    """.trimIndent(),
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                receivedClientFrames.trySend(frame)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":["clarify"]},"skin_etag":"etag-2","per_session_replay":[],"open_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-aurora","profile_id":"default","authority_epoch":12,"capabilities":["sessions-v1"],"session_create":{"sources":["webapp"],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """
                        {
                          "jsonrpc": "2.0",
                          "id": "$id",
                          "result": {
                            "profiles": [
                              {
                                "name": "default",
                                "display_name": "Hermes",
                                "description": "Primary Studio Orchestrator",
                                "model": "gemini-4-hydrogen",
                                "provider": "google",
                                "is_default": true,
                                "gateway_running": true
                              },
                              {
                                "name": "coder",
                                "display_name": "Software Engineer",
                                "description": "Implementation & TDD specialist",
                                "model": "gemini-4-carbon",
                                "provider": "google",
                                "is_default": false,
                                "gateway_running": true
                              }
                            ],
                            "bot_mode_protocol": true,
                            "install_id": "inst-aurora"
                          }
                        }
                        """.trimIndent(),
                    )
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_hello_1","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(serverSocketListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = backgroundScope,
            jitterFactorProvider = { 0.0 },
        )
        engine.updateSessionCursor(
            machineId = machine.machineId,
            sessionId = "sess-77",
            seq = 18L,
            epoch = "sess-ep-77",
        )

        engine.connectionState.test {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(machine.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)

            val connected = awaitItem() as ConnectionStatus.Connected
            assertTrue(connected.usedClientHello)
            assertEquals("inst-aurora", connected.runtime?.instanceId)
            assertEquals(12L, connected.runtime?.authorityEpoch)
            cancelAndIgnoreRemainingEvents()
        }

        val helloFrame = receivedClientFrames.receiveRealTime()
        assertEquals(GatewayMethods.CLIENT_HELLO, helloFrame["method"]?.jsonPrimitive?.content)
        val helloParams = helloFrame["params"]!!.jsonObject
        assertEquals(
            true,
            helloParams["capabilities"]?.jsonObject?.get("server_requests")?.jsonPrimitive?.booleanOrNull,
        )
        assertEquals("18", helloParams["watermarks"]?.jsonObject?.get("sess-77")?.jsonPrimitive?.content)
        assertEquals("sess-ep-77", helloParams["session_epochs"]?.jsonObject?.get("sess-77")?.jsonPrimitive?.content)

        val secondFrame = receivedClientFrames.receiveRealTime()
        val thirdFrame = receivedClientFrames.receiveRealTime()
        assertEquals(
            setOf(GatewayMethods.RUNTIME_DESCRIBE, GatewayMethods.PROFILES_LIST),
            setOf(
                secondFrame["method"]?.jsonPrimitive?.content,
                thirdFrame["method"]?.jsonPrimitive?.content,
            ),
        )

        val profiles = agentProfileDao.getProfilesForMachine(machine.machineId).associateBy { it.profileName }
        assertEquals(2, profiles.size)
        assertEquals("Hermes", profiles.getValue("default").displayName)
        val coder = profiles.getValue("coder")
        assertEquals("Software Engineer", coder.displayName)
        assertEquals("gemini-4-carbon", coder.modelName)
        assertEquals(AgentIdentityDefaults.PLUM_EDITORIAL_ARGB, coder.seedColorArgb)
        assertEquals("GEM", coder.shapeId)

        engine.disconnect()
    }

    @Test
    fun clientHello32601_fallsBackOnSameSocketToClientCapabilitiesAndRuntimeDescribe() = runTest {
        val machine = seedMachine()
        val wsUpgrades = AtomicInteger(0)
        val observedMethods = CopyOnWriteArrayList<String>()

        val serverSocketListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                webSocket.send(
                    """
                    {
                      "jsonrpc": "2.0",
                      "method": "event",
                      "params": {
                        "type": "gateway.ready",
                        "payload": {
                          "resumed_handshake": true,
                          "replay_epoch": "ep-legacy"
                        }
                      }
                    }
                    """.trimIndent(),
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                val method = frame["method"]?.jsonPrimitive?.content ?: return
                observedMethods.add(method)
                when (method) {
                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","error":{"code":-32601,"message":"Method not found: client.hello"}}""",
                    )
                    GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":["clarify","approval"]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-fallback","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}],"bot_mode_protocol":true,"install_id":"inst-fallback"}}""",
                    )
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_fb_1","ttl_seconds":30}""")
                "/api/ws" -> {
                    wsUpgrades.incrementAndGet()
                    MockResponse()
                        .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                        .withWebSocketUpgrade(serverSocketListener)
                }
                else -> MockResponse().setResponseCode(404)
            }
        }

        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = backgroundScope,
            jitterFactorProvider = { 0.0 },
        )

        engine.connectionState.test {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(machine.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)

            val connected = awaitItem() as ConnectionStatus.Connected
            assertFalse("Fallback connection must report usedClientHello = false", connected.usedClientHello)
            assertEquals("inst-fallback", connected.runtime?.instanceId)
            cancelAndIgnoreRemainingEvents()
        }

        assertEquals("Fallback must reuse the SAME WebSocket without redialing", 1, wsUpgrades.get())
        assertEquals(GatewayMethods.CLIENT_HELLO, observedMethods[0])
        assertEquals(GatewayMethods.CLIENT_CAPABILITIES, observedMethods[1])
        assertTrue(observedMethods.contains(GatewayMethods.RUNTIME_DESCRIBE))
        assertTrue(observedMethods.contains(GatewayMethods.PROFILES_LIST))

        engine.disconnect()
    }

    @Test
    fun incomingServerRequest_immediatelyReceives32601MethodNotFoundErrorResponse() = runTest {
        val machine = seedMachine()
        val serverReplies = Channel<JsonObject>(Channel.UNLIMITED)
        val activeServerSockets = CopyOnWriteArrayList<WebSocket>()

        val serverSocketListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                activeServerSockets.add(webSocket)
                webSocket.send(
                    """
                    {
                      "jsonrpc": "2.0",
                      "method": "event",
                      "params": {
                        "type": "gateway.ready",
                        "payload": {
                          "resumed_handshake": false
                        }
                      }
                    }
                    """.trimIndent(),
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                if (frame["method"] == null && frame["error"] != null) {
                    serverReplies.trySend(frame)
                    return
                }
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":["window.read"]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-srq","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}],"bot_mode_protocol":true,"install_id":"inst-srq"}}""",
                    )
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_srq_1","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(serverSocketListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = backgroundScope,
            jitterFactorProvider = { 0.0 },
        )

        engine.connectionState.test {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(machine.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)
            assertTrue(awaitItem() is ConnectionStatus.Connected)
            cancelAndIgnoreRemainingEvents()
        }

        // Server pushes an unhandled Wave 1 server->client request
        activeServerSockets.single().send(
            """{"jsonrpc":"2.0","id":"srq-9","method":"window.read","params":{}}""",
        )

        val errorReply = serverReplies.receiveRealTime()
        assertEquals("2.0", errorReply["jsonrpc"]?.jsonPrimitive?.content)
        assertEquals("srq-9", errorReply["id"]?.jsonPrimitive?.content)
        val errObj = errorReply["error"]!!.jsonObject
        assertEquals(JsonRpcErrorCodes.METHOD_NOT_FOUND, errObj["code"]?.jsonPrimitive?.intOrNull)

        engine.disconnect()
    }

    @Test
    fun periodicPingFiresAt25sVirtualTime_andDisconnectReconnectsWithFreshTicketAndCappedBackoff() = runTest {
        // Verify pure capped exponential backoff & jitter math (500ms -> 30s + 20% jitter)
        assertEquals(500L, GatewaySessionEngine.computeReconnectDelayMs(attempt = 0, jitterFraction = 0.0))
        assertEquals(1_000L, GatewaySessionEngine.computeReconnectDelayMs(attempt = 1, jitterFraction = 0.0))
        assertEquals(2_000L, GatewaySessionEngine.computeReconnectDelayMs(attempt = 2, jitterFraction = 0.0))
        assertEquals(16_000L, GatewaySessionEngine.computeReconnectDelayMs(attempt = 5, jitterFraction = 0.0))
        assertEquals(30_000L, GatewaySessionEngine.computeReconnectDelayMs(attempt = 6, jitterFraction = 0.0))
        assertEquals(30_000L, GatewaySessionEngine.computeReconnectDelayMs(attempt = 20, jitterFraction = 0.0))
        assertEquals(600L, GatewaySessionEngine.computeReconnectDelayMs(attempt = 0, jitterFraction = 0.20))
        assertEquals(400L, GatewaySessionEngine.computeReconnectDelayMs(attempt = 0, jitterFraction = -0.20))

        val machine = seedMachine()
        val mintedTicketSeq = AtomicInteger(0)
        val upgradedProtocols = CopyOnWriteArrayList<String>()
        val pingFrames = Channel<JsonObject>(Channel.UNLIMITED)
        val serverSockets = CopyOnWriteArrayList<WebSocket>()

        val serverSocketListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                serverSockets.add(webSocket)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":[]},"skin_etag":"","per_session_replay":[],"open_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-ping","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}],"bot_mode_protocol":true,"install_id":"inst-ping"}}""",
                    )
                    GatewayMethods.PING -> {
                        pingFrames.trySend(frame)
                        webSocket.send("""{"jsonrpc":"2.0","id":"$id","result":{"pong":true}}""")
                    }
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> {
                    val seq = mintedTicketSeq.incrementAndGet()
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"ticket":"wst_seq_$seq","ttl_seconds":30}""")
                }
                "/api/ws" -> {
                    upgradedProtocols.add(request.getHeader("Sec-WebSocket-Protocol").orEmpty())
                    MockResponse()
                        .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                        .withWebSocketUpgrade(serverSocketListener)
                }
                else -> MockResponse().setResponseCode(404)
            }
        }

        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = backgroundScope,
            pingIntervalMs = 25_000L,
            jitterFactorProvider = { 0.0 },
        )

        engine.connectionState.test {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(machine.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)
            assertTrue(awaitItem() is ConnectionStatus.Connected)

            // Advance virtual clock by 25s -> periodic ping must fire immediately without wall-clock sleep
            advanceTimeBy(25_000L)
            runCurrent()
            val ping = pingFrames.receiveRealTime()
            assertEquals(GatewayMethods.PING, ping["method"]?.jsonPrimitive?.content)

            // Drop socket from server -> engine transitions to Reconnecting(500ms) -> reconnects withwst_seq_2
            serverSockets.first().close(1011, "server restarting")

            val reconnecting = awaitItem()
            assertTrue("Expected Reconnecting, got $reconnecting", reconnecting is ConnectionStatus.Reconnecting)
            assertEquals(500L, (reconnecting as ConnectionStatus.Reconnecting).nextDelayMs)

            advanceTimeBy(500L)
            runCurrent()

            val reconnected = awaitItem()
            assertTrue("Expected Connected after backoff, got $reconnected", reconnected is ConnectionStatus.Connected)
            cancelAndIgnoreRemainingEvents()
        }

        assertEquals(2, mintedTicketSeq.get())
        assertEquals(
            listOf(
                "hermes-gateway-v1, hermes-gateway-ticket.wst_seq_1",
                "hermes-gateway-v1, hermes-gateway-ticket.wst_seq_2",
            ),
            upgradedProtocols.toList(),
        )

        engine.disconnect()
    }

    @Test
    fun wsClose4401_triggersSingleflightRefreshBeforeRedial_andFencesReauthRequiredWhenExpired() = runTest {
        val machine = seedMachine(accessToken = "at_gen_1", refreshToken = "rt_gen_1")
        val refreshAttempts = AtomicInteger(0)
        val ticketAuthHeaders = CopyOnWriteArrayList<String>()
        val serverSockets = CopyOnWriteArrayList<WebSocket>()

        val serverSocketListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                val socketIndex = serverSockets.size
                serverSockets.add(webSocket)
                if (socketIndex == 0) {
                    // First socket immediately closes with 4401 to exercise WS auth-rejection refresh
                    webSocket.close(4401, "auth: ticket_invalid")
                } else {
                    webSocket.send(
                        """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true}}}""",
                    )
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":[]},"skin_etag":"","per_session_replay":[],"open_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-4401","profile_id":"default","authority_epoch":2,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}],"bot_mode_protocol":true,"install_id":"inst-4401"}}""",
                    )
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> {
                    val auth = request.getHeader("Authorization").orEmpty()
                    ticketAuthHeaders.add(auth)
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"ticket":"wst_${ticketAuthHeaders.size}","ttl_seconds":30}""")
                }
                "/auth/native/refresh" -> {
                    val attempt = refreshAttempts.incrementAndGet()
                    if (attempt == 1) {
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(
                                """
                                {
                                  "access_token": "at_gen_2",
                                  "refresh_token": "rt_gen_2",
                                  "token_type": "Bearer",
                                  "expires_at": 1797350000.0,
                                  "provider": "nous",
                                  "user_id": "jason"
                                }
                                """.trimIndent(),
                            )
                    } else {
                        MockResponse()
                            .setResponseCode(401)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"error":"session_expired","detail":"Refresh token revoked"}""")
                    }
                }
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(serverSocketListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = backgroundScope,
            jitterFactorProvider = { 0.0 },
        )

        engine.connectionState.test {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(machine.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)

            // First socket closed 4401 -> refresh #1 rotated at_gen_1 -> at_gen_2 -> redialed & connected!
            val connected = awaitItem()
            assertTrue("Expected Connected after 4401 refresh recovery, got $connected", connected is ConnectionStatus.Connected)
            assertEquals(1, refreshAttempts.get())
            assertEquals(listOf("Bearer at_gen_1", "Bearer at_gen_2"), ticketAuthHeaders.toList())

            // Now server closes second active socket with 4401 and refresh #2 returns 401 session_expired
            serverSockets[1].close(4401, "auth: session_revoked")

            val reauth = awaitItem()
            assertTrue("Expected ReauthRequired on terminal 4401 expiry, got $reauth", reauth is ConnectionStatus.ReauthRequired)
            cancelAndIgnoreRemainingEvents()
        }

        assertEquals(2, refreshAttempts.get())
        assertNull("Auth tokens must be cleared on terminal ReauthRequired", credentialVault.getCredentials(machine.machineId))

        engine.disconnect()
    }

    @Test
    fun preFlightRejectionAndExternalRestSessionExpiry_fenceEngineCleanly() = runTest {
        // 1. Cleartext machine without opt-in must fail closed pre-flight with 0 network requests
        val disallowedCleartextMachine = MachineEntity(
            machineId = "machine-disallowed-http",
            displayName = "Unopted LAN Host",
            baseUrl = baseUrl(),
            authKind = AuthKind.NATIVE_PKCE,
            authProviderName = "nous",
            allowPrivateCleartext = false,
            activeProfileName = "default",
            isPrimary = false,
            createdAtEpochMs = 500L,
        )
        machineDao.upsert(disallowedCleartextMachine)

        val engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = machineDao,
            agentProfileDao = agentProfileDao,
            scope = backgroundScope,
            jitterFactorProvider = { 0.0 },
        )

        engine.connectionState.test {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(disallowedCleartextMachine.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals("Pre-flight rejection must open zero HTTP or WS sockets", 0, server.requestCount)

        // 2. External REST 401 -> session_expired transitions live Connected engine to ReauthRequired
        val validMachine = seedMachine(machineId = "machine-live-expiry")
        val serverSocketListener = object : ServerWsListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = parseJson(text)
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":[]},"skin_etag":"","per_session_replay":[],"open_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-live","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}],"bot_mode_protocol":true,"install_id":"inst-live"}}""",
                    )
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_live_1","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(serverSocketListener)
                "/api/auth/me" -> MockResponse().setResponseCode(401)
                "/auth/native/refresh" -> MockResponse()
                    .setResponseCode(401)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"error":"session_expired","detail":"Session revoked on host"}""")
                else -> MockResponse().setResponseCode(404)
            }
        }

        engine.connectionState.test {
            assertEquals(ConnectionStatus.Disconnected, awaitItem())
            engine.connect(validMachine.machineId)
            assertTrue(awaitItem() is ConnectionStatus.Connecting)
            assertTrue(awaitItem() is ConnectionStatus.Connected)

            runCatching {
                restClient.fetchAuthMe(
                    machineId = validMachine.machineId,
                    baseUrl = baseUrl(),
                    allowPrivateCleartext = true,
                )
            }

            val reauth = awaitItem()
            assertTrue("Expected live engine to transition to ReauthRequired, got $reauth", reauth is ConnectionStatus.ReauthRequired)
            cancelAndIgnoreRemainingEvents()
        }

        engine.disconnect()
    }
}
