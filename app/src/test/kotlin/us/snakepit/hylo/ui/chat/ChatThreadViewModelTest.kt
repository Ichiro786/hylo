package us.snakepit.hylo.ui.chat

import android.content.Context
import android.os.Looper
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import us.snakepit.hylo.core.database.HyloDatabase
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.database.entity.PendingSubmissionEntity
import us.snakepit.hylo.core.database.entity.PendingSubmissionStatus
import us.snakepit.hylo.core.genui.state.GenUiBoardRepository
import us.snakepit.hylo.core.genui.state.GenUiLivingBoardRegistry
import us.snakepit.hylo.core.network.ConnectionStatus
import us.snakepit.hylo.core.network.GatewaySessionEngine
import us.snakepit.hylo.core.network.HermesGatewayRestClient
import us.snakepit.hylo.core.network.TokenRefreshCoordinator
import us.snakepit.hylo.core.network.enforceCleartextEndpointSecurity
import us.snakepit.hylo.core.protocol.AuthKind
import us.snakepit.hylo.core.protocol.CanonicalSnapshot
import us.snakepit.hylo.core.protocol.CanonicalSnapshotInfo
import us.snakepit.hylo.core.protocol.GatewayMethods
import us.snakepit.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import us.snakepit.hylo.core.protocol.HyloJson
import us.snakepit.hylo.core.security.EndpointSecurityValidator
import us.snakepit.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatThreadViewModelTest {

    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var engineScope: CoroutineScope
    private lateinit var collectorScope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var vm: ChatThreadViewModel
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()
    private val rpcHandlerRef = AtomicReference<((WebSocket, JsonObject) -> Boolean)?>(null)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        database = HyloDatabase.buildInMemory(context)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        collectorScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        okHttpClient = OkHttpClient.Builder()
            .enforceCleartextEndpointSecurity(validator)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, vault, validator)
        val restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refreshCoordinator)
        sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
            initialBackoffMs = 25L,
            maxBackoffMs = 50L,
            jitterFactorProvider = { 0.0 },
        )

        val wsListener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                trackedSockets.add(webSocket)
                webSocket.send(
                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":false}}}""",
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val frame = HyloJson.parseToJsonElement(text).jsonObject
                if (rpcHandlerRef.get()?.invoke(webSocket, frame) == true) return
                val id = frame["id"]?.jsonPrimitive?.content ?: return
                when (frame["method"]?.jsonPrimitive?.content) {
                    GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":[]}}""",
                    )
                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-vm","profile_id":"default","authority_epoch":1,"capabilities":[],"session_create":{"sources":[],"parameters":[]}}}""",
                    )
                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}]}}""",
                    )
                }
            }
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/ws-ticket" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"ticket":"wst_vm","ttl_seconds":30}""")
                "/api/ws" -> MockResponse()
                    .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                    .withWebSocketUpgrade(wsListener)
                else -> MockResponse().setResponseCode(404)
            }
        }

        runBlocking {
            val machine = MachineEntity(
                machineId = "m-vm",
                displayName = "VM Host",
                baseUrl = "http://127.0.0.1:${server.port}",
                authKind = AuthKind.NATIVE_PKCE,
                authProviderName = "nous",
                allowPrivateCleartext = true,
                activeProfileName = "default",
                isPrimary = true,
                createdAtEpochMs = 1_000L,
            )
            database.machineDao().upsertAsPrimary(machine)
            vault.saveNativeTokens(
                machineId = machine.machineId,
                accessToken = "at_vm",
                refreshToken = "rt_vm",
            )
        }

        val genUiRepo = GenUiBoardRepository(restClient = restClient, scope = engineScope)
        val genUiRegistry = GenUiLivingBoardRegistry()
        vm = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = genUiRepo,
            genUiLivingBoardRegistry = genUiRegistry,
            photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
        )
        // Keep WhileSubscribed uiState active for tests that inspect vm.uiState.value directly.
        collectorScope.launch {
            vm.uiState.collect { }
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        for (ws in trackedSockets) {
            runCatching { ws.close(1000, "tearDown") }
        }
        collectorScope.cancel()
        vm.viewModelScope.cancel()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        engineScope.cancel()
        okHttpClient.connectionPool.evictAll()
        database.close()
        runCatching { server.shutdown() }
    }

    private fun awaitCondition(description: String, timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(20L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        if (!predicate()) {
            throw AssertionError("Timed out waiting for: $description")
        }
    }

    private fun connectAndAwait() {
        sessionEngine.connect("m-vm")
        awaitCondition("connected") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected
        }
    }

    private fun snapshot(sessionId: String, running: Boolean = false) = CanonicalSnapshot(
        sessionId = sessionId,
        storedSessionId = sessionId,
        running = running,
        authorityEpoch = 1L,
        executionGeneration = 1L,
        info = CanonicalSnapshotInfo(title = "Chat $sessionId"),
    )

    @Test
    fun switchingSessionsMidFlight_dropsStaleLoadOlderTranscriptAndSteerResponses() {
        connectAndAwait()

        val initialLoadDone = CountDownLatch(1)
        val transcriptStarted = CountDownLatch(1)
        val transcriptRelease = CountDownLatch(1)
        val steerStarted = CountDownLatch(1)
        val steerRelease = CountDownLatch(1)

        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            when (method) {
                GatewayMethods.SESSION_RESUME -> {
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-1","stored_session_id":"sess-1","running":true,"authority_epoch":1,"execution_generation":1,"info":{"title":"Chat sess-1"}}}""")
                    true
                }
                GatewayMethods.SESSION_TRANSCRIPT -> {
                    val params = frame["params"]?.jsonObject
                    val cursor = (params?.get("cursor") as? JsonPrimitive)?.contentOrNull
                    if (cursor == null) {
                        ws.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-1","rows":[{"row_kind":"message","role":"user","text":"Recent sess-1","row_id":200}],"next_cursor":"c-page-1","reset":false}}""",
                        )
                        initialLoadDone.countDown()
                    } else {
                        Thread {
                            transcriptStarted.countDown()
                            transcriptRelease.await(3, TimeUnit.SECONDS)
                            ws.send(
                                """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"sess-1","rows":[{"row_kind":"message","role":"user","text":"Stale older from sess-1","row_id":100}],"next_cursor":null,"reset":false}}""",
                            )
                        }.start()
                    }
                    true
                }
                GatewayMethods.SESSION_STEER -> {
                    Thread {
                        steerStarted.countDown()
                        steerRelease.await(3, TimeUnit.SECONDS)
                        ws.send(
                            """{"jsonrpc":"2.0","id":"$id","error":{"code":-32000,"message":"Steer failed for sess-1"}}""",
                        )
                    }.start()
                    true
                }
                else -> false
            }
        }

        vm.openExistingSession("m-vm", "default", "sess-1")
        awaitCondition("sess-1 cursor ready") {
            initialLoadDone.count == 0L &&
                vm.uiState.value.activeSessionId == "sess-1" &&
                !vm.uiState.value.nextTranscriptCursor.isNullOrBlank() &&
                !vm.uiState.value.isLoadingTranscript
        }

        vm.loadOlderTranscript()
        awaitCondition("loadOlderTranscript RPC started") { transcriptStarted.count == 0L }

        vm.onDraftChanged("Steer sess-1 text")
        vm.steerTurn()
        awaitCondition("steerTurn RPC started") { steerStarted.count == 0L }

        // Switch to sess-2 mid-flight and set its own draft
        vm.openCreatedSession("m-vm", "default", snapshot("sess-2", running = false))
        vm.onDraftChanged("Draft in sess-2")
        awaitCondition("sess-2 active") {
            vm.uiState.value.activeSessionId == "sess-2" && vm.uiState.value.draftText == "Draft in sess-2"
        }

        // Release both in-flight sess-1 RPCs
        transcriptRelease.countDown()
        steerRelease.countDown()
        Thread.sleep(150L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val sess2State = vm.uiState.value
        assertEquals("sess-2", sess2State.activeSessionId)
        assertFalse(sess2State.isLoadingOlderTranscript)
        assertTrue(sess2State.timeline.isEmpty())
        assertEquals("Draft in sess-2", sess2State.draftText)
        assertNull(sess2State.statusNotice)

        // Switching back to sess-1 finds its failed steer draft safely restored into sess-1's draft
        vm.openCreatedSession("m-vm", "default", snapshot("sess-1", running = true))
        awaitCondition("sess-1 restored steer draft") {
            vm.uiState.value.activeSessionId == "sess-1" && vm.uiState.value.draftText == "Steer sess-1 text"
        }
    }

    @Test
    fun cancellingSlashCompleteDebounce_doesNotWipeNewerSuggestions() {
        connectAndAwait()
        val firstStarted = CountDownLatch(1)
        val firstRelease = CountDownLatch(1)

        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            if (method != GatewayMethods.COMPLETE_SLASH) return@set false
            val query = frame["params"]?.jsonObject?.get("text")?.jsonPrimitive?.content.orEmpty()
            if (query == "/mo") {
                Thread {
                    firstStarted.countDown()
                    firstRelease.await(3, TimeUnit.SECONDS)
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"items":[{"text":"/model","display":"/model"}],"replace_from":0}}""",
                    )
                }.start()
            } else if (query == "/he") {
                ws.send(
                    """{"jsonrpc":"2.0","id":"$id","result":{"items":[{"text":"/he-initial","display":"/he-initial"}],"replace_from":0}}""",
                )
            } else {
                ws.send(
                    """{"jsonrpc":"2.0","id":"$id","result":{"items":[{"text":"/help","display":"/help"}],"replace_from":0}}""",
                )
            }
            true
        }

        vm.openCreatedSession("m-vm", "default", snapshot("sess-slash"))
        vm.onDraftChanged("/he")
        awaitCondition("/he suggestion populated") {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            vm.uiState.value.slashSuggestions.map { it.text } == listOf("/he-initial")
        }

        // Start a second completion for "/mo", wait for RPC in flight, then cancel via "/help"
        vm.onDraftChanged("/mo")
        awaitCondition("/mo RPC started") {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            firstStarted.count == 0L
        }
        vm.onDraftChanged("/help")
        firstRelease.countDown()
        // Immediately after cancellation (before 140ms debounce for /help fires), suggestions are NOT wiped
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(vm.uiState.value.slashSuggestions.isEmpty())

        awaitCondition("/help suggestion completes cleanly") {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            vm.uiState.value.slashSuggestions.map { it.text } == listOf("/help")
        }
    }

    @Test
    fun outbox_stopsRetryingAfterMaxCapAndFailsImmediatelyOnMalformedResponse() {
        val submitAttempts = AtomicInteger(0)
        rpcHandlerRef.set { ws, frame ->
            val id = frame["id"]?.jsonPrimitive?.content ?: return@set false
            val method = frame["method"]?.jsonPrimitive?.content ?: return@set false
            if (method == GatewayMethods.PROMPT_SUBMIT) {
                val attempt = submitAttempts.incrementAndGet()
                if (attempt <= ChatThreadViewModel.MAX_OUTBOX_RETRIES) {
                    // Drop WebSocket cleanly to trigger SocketClosedException (IOException) and reconnect retry
                    ws.close(1012, "transient drop #$attempt")
                } else {
                    // Attempt #6 (new prompt): return malformed JSON -> SerializationException
                    ws.send("""{"jsonrpc":"2.0","id":"$id","result":"unexpected-string-payload"}""")
                }
                true
            } else {
                false
            }
        }

        vm.openCreatedSession("m-vm", "default", snapshot("sess-outbox"))
        runBlocking {
            database.pendingSubmissionDao().enqueueIdempotent(
                PendingSubmissionEntity(
                    submissionId = "sub-cap-1",
                    machineId = "m-vm",
                    profileName = "default",
                    sessionId = "sess-outbox",
                    text = "Persist across brief offline",
                    attachmentPathsJson = """[{"path":"uploads/cap.png","mime":"image/png"}]""",
                    queued = false,
                    status = PendingSubmissionStatus.PENDING,
                    createdAtEpochMs = 2_000L,
                ),
            )
        }
        connectAndAwait()

        awaitCondition("outbox retries reached cap and cleared row") {
            submitAttempts.get() >= ChatThreadViewModel.MAX_OUTBOX_RETRIES &&
                runBlocking {
                    database.pendingSubmissionDao()
                        .listPendingForMachine("m-vm", PendingSubmissionStatus.PENDING)
                        .isEmpty()
                } &&
                vm.uiState.value.draftText == "Persist across brief offline" &&
                vm.uiState.value.draftAttachments.singleOrNull()?.remoteAttachment?.path == "uploads/cap.png"
        }
        assertEquals(ChatThreadViewModel.MAX_OUTBOX_RETRIES, submitAttempts.get())
        assertTrue(vm.uiState.value.statusNotice?.contains("${ChatThreadViewModel.MAX_OUTBOX_RETRIES} attempts") == true)

        // Wait for reconnect after the 5th drop, then verify malformed response fails immediately on 1st attempt
        awaitCondition("reconnected after drops") {
            sessionEngine.connectionState.value is ConnectionStatus.Connected
        }
        vm.sendPrompt(textOverride = "Malformed response test")
        awaitCondition("malformed response fails immediately and restores draft") {
            vm.uiState.value.draftText.contains("Malformed response test") &&
                vm.uiState.value.statusNotice?.contains("malformed", ignoreCase = true) == true
        }
        assertEquals(ChatThreadViewModel.MAX_OUTBOX_RETRIES + 1, submitAttempts.get())
        val remaining = runBlocking {
            database.pendingSubmissionDao()
                .listPendingForMachine("m-vm", PendingSubmissionStatus.PENDING)
        }
        assertTrue(remaining.isEmpty())
    }
}
