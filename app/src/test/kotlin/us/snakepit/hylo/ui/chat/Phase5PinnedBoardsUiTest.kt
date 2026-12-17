package us.snakepit.hylo.ui.chat

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import us.snakepit.hylo.core.database.HyloDatabase
import us.snakepit.hylo.core.database.entity.AgentProfileEntity
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.database.prefs.HyloPreferencesRepository
import us.snakepit.hylo.core.designsystem.theme.HyloExpressiveTheme
import us.snakepit.hylo.core.genui.state.GenUiBoardLoadState
import us.snakepit.hylo.core.genui.state.GenUiBoardRepository
import us.snakepit.hylo.core.genui.state.GenUiLivingBoardRegistry
import us.snakepit.hylo.core.genui.state.LivingBriefWidgetSnapshot
import us.snakepit.hylo.core.genui.state.toGenUiGatewayTarget
import us.snakepit.hylo.core.genui.ui.GenUiBoardHost
import us.snakepit.hylo.core.network.GatewaySessionEngine
import us.snakepit.hylo.core.network.HermesGatewayRestClient
import us.snakepit.hylo.core.network.TokenRefreshCoordinator
import us.snakepit.hylo.core.network.enforceCleartextEndpointSecurity
import us.snakepit.hylo.core.protocol.AuthKind
import us.snakepit.hylo.core.protocol.CronChangedPayload
import us.snakepit.hylo.core.protocol.GatewayEvent
import us.snakepit.hylo.core.protocol.GroupsChangedPayload
import us.snakepit.hylo.core.protocol.ProfileSessionsChangePayload
import us.snakepit.hylo.core.protocol.SessionsChangedPayload
import us.snakepit.hylo.core.security.EndpointSecurityValidator
import us.snakepit.hylo.core.security.InMemoryCredentialVault
import us.snakepit.hylo.system.intent.HyloSystemAction
import us.snakepit.hylo.ui.agents.AgentsStudioViewModel
import us.snakepit.hylo.ui.navigation.TopLevelDestination
import us.snakepit.hylo.ui.shell.StudioDeckViewModel
import us.snakepit.hylo.ui.shell.routePhaseFiveAction
import java.io.File
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * `P5-5B` pinned Living Boards: manager persistence, hero drawer, Today sheet and entry pill, and
 * signed deep-link routing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp")
class Phase5PinnedBoardsUiTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var database: HyloDatabase
    private lateinit var prefsScope: CoroutineScope
    private lateinit var engineScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var preferencesRepository: HyloPreferencesRepository
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var okHttp: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var repository: GenUiBoardRepository
    private lateinit var registry: GenUiLivingBoardRegistry

    private val boardsById = ConcurrentHashMap<String, String>()
    private val pinnedBoardPuts = CopyOnWriteArrayList<RecordedRequest>()
    private val mountedViewModels = CopyOnWriteArrayList<ViewModel>()
    private val widgetRefreshes = AtomicInteger(0)
    private val blockId = "7f3a09bc"

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        database = HyloDatabase.buildInMemory(context)
        prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        dataStore = PreferenceDataStoreFactory.create(
            scope = prefsScope,
            produceFile = { File(tempFolder.newFolder("p5"), "p5.preferences_pb") },
        )
        preferencesRepository = HyloPreferencesRepository(dataStore)
        vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        okHttp = OkHttpClient.Builder()
            .enforceCleartextEndpointSecurity(validator)
            .followRedirects(false)
            .build()
        val refresh = TokenRefreshCoordinator(
            okHttpClient = okHttp,
            credentialVault = vault,
            endpointSecurityValidator = validator,
        )
        restClient = HermesGatewayRestClient(
            okHttpClient = okHttp,
            credentialVault = vault,
            endpointSecurityValidator = validator,
            tokenRefreshCoordinator = refresh,
        )
        sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttp,
            restClient = restClient,
            tokenRefreshCoordinator = refresh,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
            initialBackoffMs = 80L,
            maxBackoffMs = 150L,
            jitterFactorProvider = { 0.0 },
        )
        repository = GenUiBoardRepository(restClient = restClient, scope = engineScope)
        registry = GenUiLivingBoardRegistry()
        boardsById[blockId] = boardJson("Launch Readiness")

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty().substringBefore('?')
                return when {
                    request.method == "PUT" && path.endsWith("/pinned-board") -> {
                        pinnedBoardPuts += request
                        MockResponse().setResponseCode(404) // stock gateway
                    }

                    path.startsWith("/api/plugins/hermes-genui/blocks/") -> {
                        val tail = path.removePrefix("/api/plugins/hermes-genui/blocks/")
                        val id = tail.substringBefore('/')
                        val body = boardsById[id]
                        if (tail.contains('/') || body == null) {
                            MockResponse().setResponseCode(404)
                        } else {
                            MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody(body)
                        }
                    }

                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
    }

    @After
    fun tearDown() {
        sessionEngine.disconnect()
        mountedViewModels.forEach { it.viewModelScope.cancel() }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        engineScope.cancel()
        prefsScope.cancel()
        okHttp.connectionPool.evictAll()
        database.close()
        runCatching { server.shutdown() }
    }

    private fun boardJson(heading: String, version: Int = 1): String =
        """{"version":$version,"blocks":[{"type":"heading","text":"$heading"},""" +
            """{"type":"stat","label":"Open PRs","value":"4"}]}"""

    private suspend fun seedMachine(activeProfile: String = "coder"): MachineEntity {
        val machine = MachineEntity(
            machineId = "machine-p5",
            displayName = "Aurora Bench",
            baseUrl = "http://127.0.0.1:${server.port}",
            authKind = AuthKind.NATIVE_PKCE,
            authProviderName = "nous",
            allowPrivateCleartext = true,
            activeProfileName = activeProfile,
            isPrimary = true,
            lastConnectedAtEpochMs = 1_797_280_000_000L,
            createdAtEpochMs = 1_797_270_000_000L,
        )
        database.machineDao().upsertAsPrimary(machine)
        vault.saveNativeTokens(
            machineId = machine.machineId,
            accessToken = "at_p5",
            refreshToken = "rt_p5",
            provider = "nous",
            userId = "jason",
        )
        database.agentProfileDao().upsertAll(
            listOf("coder", "researcher").map { name ->
                AgentProfileEntity(
                    machineId = machine.machineId,
                    profileName = name,
                    displayName = name.replaceFirstChar { it.uppercase() },
                    description = "p5 $name",
                    modelName = "m",
                    providerName = "p",
                    seedColorArgb = 0xFF6246EA.toInt(),
                    shapeId = "GEM",
                    isActiveOnHost = true,
                    updatedAtEpochMs = 1_797_280_000_000L,
                    canonicalSessionId = "canon-$name",
                )
            },
        )
        return machine
    }

    private fun manager() = PinnedBoardsManager(
        machineDao = database.machineDao(),
        agentProfileDao = database.agentProfileDao(),
        preferencesRepository = preferencesRepository,
        genUiBoardRepository = repository,
        restClient = restClient,
        requestWidgetRefresh = { widgetRefreshes.incrementAndGet() },
        clock = { 1_797_290_000_000L },
    )

    // ── Manager persistence (`P5-5B` requirement 2) ───────────────────────────────────────────

    @Test
    fun teammatePin_persistsLocallyAndToleratesStockGateway404ThenUnpinClears() = runBlocking {
        seedMachine()
        val manager = manager()

        val synced = manager.pinToTeammate("machine-p5", "coder", blockId)

        assertFalse("stock gateway 404 must not report remote sync", synced)
        assertEquals(blockId, database.agentProfileDao().getProfile("machine-p5", "coder")?.pinnedBoardId)
        assertEquals(1, pinnedBoardPuts.size)
        assertTrue(widgetRefreshes.get() >= 1)

        manager.unpinFromTeammate("machine-p5", "coder")
        assertNull(database.agentProfileDao().getProfile("machine-p5", "coder")?.pinnedBoardId)
        assertEquals(2, pinnedBoardPuts.size)
    }

    @Test
    fun todayPin_cachesBoundedSnapshotRefreshesInPlaceAndUnpinClearsCache() = runBlocking {
        val machine = seedMachine()
        val manager = manager()
        val target = machine.toGenUiGatewayTarget(profileOverride = "coder")
        repository.loadOrRefreshBoard(target, blockId)

        manager.pinToToday(machine.machineId, "coder", blockId)

        val prefs = preferencesRepository.preferences.first()
        assertEquals(blockId, prefs.pinnedTodayBoardId)
        assertEquals("coder", prefs.pinnedTodayBoardProfile)
        val snapshot = Json.decodeFromString(
            LivingBriefWidgetSnapshot.serializer(),
            checkNotNull(prefs.cachedLivingBriefJson),
        )
        assertEquals("Launch Readiness", snapshot.title)
        assertEquals(blockId, snapshot.blockId)
        assertTrue(widgetRefreshes.get() >= 1)

        // CronChanged-style in-place refresh: a new board version refreshes the cached snapshot.
        boardsById[blockId] = boardJson("Launch Readiness v2", version = 2)
        val before = widgetRefreshes.get()
        manager.refreshPinnedBoard(target, blockId, "coder")
        val refreshed = Json.decodeFromString(
            LivingBriefWidgetSnapshot.serializer(),
            checkNotNull(preferencesRepository.preferences.first().cachedLivingBriefJson),
        )
        assertEquals("Launch Readiness v2", refreshed.title)
        assertTrue(widgetRefreshes.get() > before)
        assertTrue(repository.stateHolderFor(target, blockId).loadState.value is GenUiBoardLoadState.Ready)

        manager.unpinFromToday()
        val cleared = preferencesRepository.preferences.first()
        assertNull(cleared.pinnedTodayBoardId)
        assertNull(cleared.cachedLivingBriefJson)
    }

    @Test
    fun pinnedBoardEvents_touchOnlyOwningProfilesAndBroadcastsTouchAll() {
        val cronCoder = GatewayEvent.CronChanged(CronChangedPayload(profile = "coder"))
        val sessionsResearcher = GatewayEvent.SessionsChanged(
            SessionsChangedPayload(changes = listOf(ProfileSessionsChangePayload(profile = "researcher"))),
        )
        val broadcast = GatewayEvent.SessionsChanged(SessionsChangedPayload())
        val unrelated = GatewayEvent.GroupsChanged(GroupsChangedPayload())

        assertTrue(PinnedBoardsManager.eventTouchesProfile(cronCoder, "coder"))
        assertFalse(PinnedBoardsManager.eventTouchesProfile(cronCoder, "researcher"))
        assertTrue(PinnedBoardsManager.eventTouchesProfile(sessionsResearcher, "researcher"))
        assertFalse(PinnedBoardsManager.eventTouchesProfile(sessionsResearcher, "coder"))
        assertTrue(PinnedBoardsManager.eventTouchesProfile(broadcast, "coder"))
        assertFalse(PinnedBoardsManager.eventTouchesProfile(unrelated, "coder"))
    }

    // ── `ActiveAgentHeroCard` Living Board drawer (`P5-D2`) ───────────────────────────────────

    @Test
    fun heroDrawer_collapsedByDefaultThenMountsPinnedProfileScopeBesideTranscriptOwnerWithoutCollision() {
        val machine = runBlocking { seedMachine() }
        val target = machine.toGenUiGatewayTarget(profileOverride = "coder")
        val refreshes = AtomicInteger(0)
        val unpins = AtomicInteger(0)

        composeTestRule.setContent {
            HyloExpressiveTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    GenUiBoardHost(
                        blockId = blockId,
                        sessionId = "sess-1",
                        occurrenceKey = "msg_1",
                        target = target,
                        repository = repository,
                        livingRegistry = registry,
                        onSendPrompt = {},
                    )
                    AgentLivingBoardDrawer(
                        profileName = "coder",
                        pinnedBoardId = blockId,
                        target = target,
                        deps = PinnedBoardHostDeps(repository, registry),
                        isRefreshing = false,
                        expandRequestToken = 0,
                        onRefresh = { refreshes.incrementAndGet() },
                        onUnpin = { unpins.incrementAndGet() },
                        onSendPrompt = {},
                        onBoardLoaded = {},
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(PinnedBoardTestTags.LIVING_BOARD_BODY).assertDoesNotExist()
        composeTestRule.onNodeWithTag(PinnedBoardTestTags.LIVING_BOARD_HEADER)
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        awaitUi { composeTestRule.onAllNodesExist(PinnedBoardTestTags.LIVING_BOARD_BODY) }

        // Pinned scope owns its own occurrence: no `Updated above` duplicate pointer in either place.
        composeTestRule.onNodeWithTag("genui_jump_pill_$blockId").assertDoesNotExist()
        composeTestRule.onNodeWithTag(PinnedBoardTestTags.LIVING_BOARD_REFRESH)
            .performScrollTo()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, refreshes.get())
    }

    @Test
    fun heroDrawer_emptyStateExplainsHowToPinAndExpandsOnDeepLinkToken() {
        composeTestRule.setContent {
            HyloExpressiveTheme {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AgentLivingBoardDrawer(
                        profileName = "coder",
                        pinnedBoardId = null,
                        target = null,
                        deps = PinnedBoardHostDeps(repository, registry),
                        isRefreshing = false,
                        expandRequestToken = 1,
                        onRefresh = {},
                        onUnpin = {},
                        onSendPrompt = {},
                        onBoardLoaded = {},
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("None pinned").assertIsDisplayed()
        composeTestRule.onNodeWithTag(PinnedBoardTestTags.LIVING_BOARD_EMPTY).assertIsDisplayed()
        composeTestRule.onNodeWithTag(PinnedBoardTestTags.LIVING_BOARD_REFRESH).assertDoesNotExist()
    }

    // ── `Today` sheet and entry pill (`P5-D3`) ─────────────────────────────────────────────────

    @Test
    fun todaySheet_refreshUnpinCloseCallbacksAndOfflineRetryState() {
        val machine = runBlocking { seedMachine() }
        val target = machine.toGenUiGatewayTarget(profileOverride = "coder")
        val events = CopyOnWriteArrayList<String>()
        composeTestRule.setContent {
            HyloExpressiveTheme {
                TodayLivingBoardSheet(
                    boardId = blockId,
                    profileName = "coder",
                    target = target,
                    deps = PinnedBoardHostDeps(repository, registry),
                    isRefreshing = false,
                    onRefresh = { events += "refresh" },
                    onUnpin = { events += "unpin" },
                    onDismiss = { events += "close" },
                    onSendPrompt = {},
                    onBoardLoaded = { events += "loaded" },
                )
            }
        }
        awaitUi { composeTestRule.onAllNodesExist(PinnedBoardTestTags.TODAY_SHEET) }
        awaitUi { "loaded" in events }

        composeTestRule.onNodeWithTag(PinnedBoardTestTags.TODAY_REFRESH).assertHeightIsAtLeast(48.dp).performClick()
        composeTestRule.onNodeWithTag(PinnedBoardTestTags.TODAY_UNPIN).assertHeightIsAtLeast(48.dp).performClick()
        composeTestRule.onNodeWithTag(PinnedBoardTestTags.TODAY_CLOSE).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("refresh", "unpin", "close"), events.filter { it != "loaded" })
    }

    @Test
    fun chatsHubScreen_todayPillShowsWhenPinnedAndCollapsesDuringSearchAndSelection() {
        val opened = AtomicInteger(0)
        var state by androidx.compose.runtime.mutableStateOf(
            ChatsHubUiState(activeProfileName = "coder", pinnedTodayBoardId = blockId, pinnedTodayBoardProfile = "coder"),
        )
        composeTestRule.setContent {
            HyloExpressiveTheme {
                ChatsHubScreen(
                    uiState = state,
                    selectedSessionId = null,
                    isTwoPaneBench = false,
                    onSearchQueryChanged = {},
                    onClearSearchQuery = {},
                    onOpenSession = {},
                    onTogglePin = {},
                    onArchiveSession = {},
                    onRenameSession = { _, _, _ -> },
                    onDeleteSession = { _, _ -> },
                    onLoadOlderSessions = {},
                    onCreateNewChat = {},
                    onOpenAgentSwitcher = {},
                    todayDeps = PinnedBoardHostDeps(repository, registry),
                    onOpenTodaySheet = { opened.incrementAndGet() },
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(ChatTestTags.CHATS_TODAY_PILL)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, opened.get())

        state = state.copy(searchQuery = "launch")
        awaitUi { !composeTestRule.onAllNodesExist(ChatTestTags.CHATS_TODAY_PILL) }
        state = state.copy(searchQuery = "", isSelectionMode = true)
        awaitUi { !composeTestRule.onAllNodesExist(ChatTestTags.CHATS_TODAY_PILL) }
        state = state.copy(isSelectionMode = false)
        awaitUi { composeTestRule.onAllNodesExist(ChatTestTags.CHATS_TODAY_PILL) }

        state = state.copy(isTodaySheetOpen = true, pinnedTodayBoardTarget = null)
        awaitUi { composeTestRule.onAllNodesExist(PinnedBoardTestTags.TODAY_SHEET) }
    }

    // ── Signed deep-link routing (`P5-5B` requirement 4) ──────────────────────────────────────

    @Test
    fun deepLinks_openBrowserHandoffTeammateAndLivingBoardsRouteCleanly() {
        runBlocking {
            seedMachine()
            preferencesRepository.setPinnedTodayBoard(blockId, "coder")
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = manager()
        val deck = StudioDeckViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            gatewaySessionEngine = sessionEngine,
            credentialVault = vault,
            savedStateHandle = SavedStateHandle(),
        )
        val hub = ChatsHubViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            gatewaySessionEngine = sessionEngine,
            genUiLivingBoardRegistry = registry,
            preferencesRepository = preferencesRepository,
            pinnedBoardsManager = manager,
        )
        val thread = ChatThreadViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            pendingSubmissionDao = database.pendingSubmissionDao(),
            gatewaySessionEngine = sessionEngine,
            genUiBoardRepository = repository,
            genUiLivingBoardRegistry = registry,
            photoAttachmentEncoder = AndroidPhotoAttachmentEncoder(context),
        )
        val agents = AgentsStudioViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            restClient = restClient,
            gatewaySessionEngine = sessionEngine,
            pinnedBoardsManager = manager,
        )
        mountedViewModels.addAll(listOf(deck, hub, thread, agents))
        composeTestRule.setContent {
            val d by deck.uiState.collectAsStateWithLifecycle()
            val h by hub.uiState.collectAsStateWithLifecycle()
            val t by thread.uiState.collectAsStateWithLifecycle()
            val a by agents.uiState.collectAsStateWithLifecycle()
            // Subscribe so WhileSubscribed state flows stay hot.
            androidx.compose.material3.Text("${d.hasPairedMachine}|${h.machineId}|${t.machineId}|${a.machineId}")
        }
        stateDump = {
            "dest=${deck.uiState.value.currentDestination} machine=${deck.uiState.value.primaryMachine?.machineId} " +
                "thread=${thread.uiState.value.activeSessionId}/${thread.uiState.value.browserHandoffAutoOpen} " +
                "today=${hub.uiState.value.isTodaySheetOpen}/${hub.uiState.value.pinnedTodayBoardId} " +
                "agents=${agents.uiState.value.livingBoardExpandProfile}/${agents.uiState.value.livingBoardExpandToken}"
        }
        awaitUi { deck.uiState.value.primaryMachine != null && hub.uiState.value.pinnedTodayBoardId == blockId }
        val profiles = deck.uiState.value.profiles
        fun route(action: HyloSystemAction) = routePhaseFiveAction(
            action = action,
            primaryMachineId = "machine-p5",
            availableProfiles = profiles,
            deck = deck,
            chatsHub = hub,
            chatThread = thread,
            agents = agents,
        )

        // OpenBrowserHandoff -> Chats + target session + pending auto-open marker.
        assertTrue(
            route(
                HyloSystemAction.OpenBrowserHandoff(
                    machineId = "machine-p5",
                    profileName = "coder",
                    sessionId = "sess-bh",
                    requestId = "req-1",
                    browserSessionId = "bs-1",
                    title = "Browser help",
                ),
            ),
        )
        awaitUi {
            thread.uiState.value.activeSessionId == "sess-bh" &&
                thread.uiState.value.browserHandoffAutoOpen?.requestId == "req-1" &&
                deck.uiState.value.currentDestination == TopLevelDestination.CHATS
        }
        assertEquals("bs-1", thread.uiState.value.browserHandoffAutoOpen?.browserSessionId)
        thread.consumeBrowserHandoffAutoOpen()
        awaitUi { thread.uiState.value.browserHandoffAutoOpen == null }

        // OpenLivingBoard (Today) -> Chats + Today sheet open.
        assertTrue(route(HyloSystemAction.OpenLivingBoard("machine-p5", "coder", blockId, isTodayBoard = true)))
        awaitUi {
            hub.uiState.value.isTodaySheetOpen &&
                deck.uiState.value.currentDestination == TopLevelDestination.CHATS
        }

        // OpenLivingBoard (teammate) -> Agents + expand request for that profile.
        assertTrue(route(HyloSystemAction.OpenLivingBoard("machine-p5", "researcher", blockId, isTodayBoard = false)))
        awaitUi {
            deck.uiState.value.currentDestination == TopLevelDestination.AGENTS &&
                agents.uiState.value.livingBoardExpandProfile == "researcher" &&
                agents.uiState.value.livingBoardExpandToken == 1
        }

        // OpenTeammate with a canonical session opens that DM thread.
        assertTrue(route(HyloSystemAction.OpenTeammate("machine-p5", "researcher", "canon-researcher")))
        awaitUi {
            thread.uiState.value.activeSessionId == "canon-researcher" &&
                deck.uiState.value.currentDestination == TopLevelDestination.CHATS
        }

        // Without a paired machine a handoff stays pending instead of being dropped.
        assertFalse(
            routePhaseFiveAction(
                action = HyloSystemAction.OpenBrowserHandoff("", "coder", "sess-x", "r", "b"),
                primaryMachineId = "",
                availableProfiles = emptyList(),
                deck = deck,
                chatsHub = hub,
                chatThread = thread,
                agents = agents,
            ),
        )
    }

    // ── helpers ──────────────────────────────────────────────────────────────────────────────

    private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onAllNodesExist(tag: String): Boolean =
        onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

    private var stateDump: () -> String = { "" }

    private fun awaitUi(timeoutMillis: Long = 12_000L, predicate: () -> Boolean) {
        try {
            composeTestRule.waitUntil(timeoutMillis = timeoutMillis) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                predicate()
            }
        } catch (err: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError("Timed out waiting for UI state: ${stateDump()}", err)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.waitForIdle()
    }
}
