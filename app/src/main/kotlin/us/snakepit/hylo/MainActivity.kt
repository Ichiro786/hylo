package us.snakepit.hylo

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import us.snakepit.hylo.core.designsystem.color.PaletteSource
import us.snakepit.hylo.core.designsystem.component.HyloContainedLoadingIndicator
import us.snakepit.hylo.core.designsystem.theme.HyloExpressiveTheme
import us.snakepit.hylo.core.network.ConnectionStatus
import us.snakepit.hylo.system.intent.HyloSystemAction
import us.snakepit.hylo.system.intent.HyloSystemIntents
import us.snakepit.hylo.ui.agents.AgentsStudioViewModel
import us.snakepit.hylo.ui.chat.AuthenticatedGatewayMediaLoader
import us.snakepit.hylo.ui.chat.CameraCaptureStorage
import us.snakepit.hylo.ui.chat.ChatLinkPreviewRepository
import us.snakepit.hylo.ui.chat.ChatThreadViewModel
import us.snakepit.hylo.ui.chat.ChatsHubViewModel
import us.snakepit.hylo.ui.chat.LocalChatLinkPreviewFetcher
import us.snakepit.hylo.ui.chat.LocalGatewayMediaLoader
import us.snakepit.hylo.ui.chat.LocalLinkPreviewImageLoader
import us.snakepit.hylo.ui.host.ConfigSubMode
import us.snakepit.hylo.ui.host.HostControlTab
import us.snakepit.hylo.ui.host.HostControlViewModel
import us.snakepit.hylo.ui.navigation.TopLevelDestination
import us.snakepit.hylo.ui.onboarding.OnboardingScreen
import us.snakepit.hylo.ui.onboarding.OnboardingViewModel
import us.snakepit.hylo.ui.routines.RoutinesViewModel
import us.snakepit.hylo.ui.shell.OnboardingOverlayRequest
import us.snakepit.hylo.ui.shell.PendingSystemActionEvent
import us.snakepit.hylo.ui.shell.routePhaseFiveAction
import us.snakepit.hylo.ui.shell.StudioDeckShell
import us.snakepit.hylo.ui.shell.StudioDeckViewModel
import javax.inject.Inject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val _authBounceEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val authBounceEvents: SharedFlow<Unit> = _authBounceEvents.asSharedFlow()

    @Inject
    lateinit var chatLinkPreviewRepository: ChatLinkPreviewRepository

    @Inject
    lateinit var gatewayMediaLoader: AuthenticatedGatewayMediaLoader

    private val studioDeckViewModel: StudioDeckViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null &&
            ((intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0
        ) {
            handleIncomingIntent(intent)
        }

        setContent {
            CompositionLocalProvider(
                LocalChatLinkPreviewFetcher provides chatLinkPreviewRepository,
                LocalLinkPreviewImageLoader provides chatLinkPreviewRepository.previewImageLoader,
                LocalGatewayMediaLoader provides gatewayMediaLoader,
            ) {
                HyloAppRoot(studioDeckViewModel = studioDeckViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) {
            handleIncomingIntent(intent)
        }
    }

    private fun handleIncomingIntent(candidate: Intent?) {
        handleAuthBounceIntent(candidate)
        val systemAction = HyloSystemIntents.parseSystemAction(this, candidate)
        if (systemAction != null) {
            studioDeckViewModel.submitSystemAction(systemAction)
            // Clear consumed action/extras so configuration changes never replay it.
            HyloSystemIntents.clearConsumedSystemAction(candidate)
        }
    }

    private fun handleAuthBounceIntent(candidate: Intent?) {
        if (isAuthCompleteIntent(candidate)) {
            _authBounceEvents.tryEmit(Unit)
            // Clear the consumed deep-link data so rotation never replays stale auth bounce state.
            candidate?.data = null
        }
    }

    companion object {
        const val AUTH_COMPLETE_SCHEME: String = "hylo"
        const val AUTH_COMPLETE_HOST: String = "auth-complete"

        fun isAuthCompleteIntent(intent: Intent?): Boolean {
            if (intent == null || intent.action != Intent.ACTION_VIEW) return false
            val uri = intent.data ?: return false
            return uri.scheme.equals(AUTH_COMPLETE_SCHEME, ignoreCase = true) &&
                uri.host.equals(AUTH_COMPLETE_HOST, ignoreCase = true)
        }
    }
}

@Composable
fun HyloAppRoot(
    studioDeckViewModel: StudioDeckViewModel = hiltViewModel(),
) {
    val deckState by studioDeckViewModel.uiState.collectAsStateWithLifecycle()
    val pendingSystemAction by studioDeckViewModel.pendingSystemAction.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()
    val darkTheme = deckState.resolveDarkTheme(systemDark)

    val onboardingOverlay = deckState.onboardingOverlay
    val showOnboarding = deckState.isInitialLoadComplete &&
        (!deckState.hasPairedMachine || onboardingOverlay != null)

    val effectivePaletteSource = if (showOnboarding) {
        PaletteSource.Signature
    } else {
        deckState.resolvedPaletteSource
    }

    HyloExpressiveTheme(
        darkTheme = darkTheme,
        paletteSource = effectivePaletteSource,
        amoledBlack = deckState.preferences.amoledDark,
        calmerMotion = deckState.preferences.calmerMotion,
    ) {
        when {
            !deckState.isInitialLoadComplete -> {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        HyloContainedLoadingIndicator(
                            modifier = Modifier.size(64.dp),
                            contentDescription = "Loading Hylo workspace",
                        )
                    }
                }
            }

            showOnboarding -> {
                val onboardingViewModel: OnboardingViewModel = hiltViewModel()
                val canReturnToDeck = deckState.hasPairedMachine

                LaunchedEffect(onboardingOverlay?.requestId) {
                    when (val req = onboardingOverlay) {
                        is OnboardingOverlayRequest.ReauthMachine -> {
                            onboardingViewModel.applyOverlayRequest(
                                requestId = req.requestId,
                                existingMachine = req.machine,
                            )
                        }
                        is OnboardingOverlayRequest.AddNewMachine -> {
                            onboardingViewModel.applyOverlayRequest(
                                requestId = req.requestId,
                                existingMachine = null,
                            )
                        }
                        null -> {
                            onboardingViewModel.applyOverlayRequest(
                                requestId = null,
                                existingMachine = null,
                            )
                        }
                    }
                }

                if (canReturnToDeck) {
                    BackHandler(onBack = studioDeckViewModel::dismissOnboardingOverlay)
                }

                OnboardingScreen(
                    viewModel = onboardingViewModel,
                    onOnboardingComplete = {
                        studioDeckViewModel.dismissOnboardingOverlay()
                    },
                    onNavigateBack = if (canReturnToDeck) {
                        studioDeckViewModel::dismissOnboardingOverlay
                    } else {
                        null
                    },
                )
            }

            else -> {
                val context = LocalContext.current
                val coroutineScope = rememberCoroutineScope()
                val chatsHubViewModel: ChatsHubViewModel = hiltViewModel()
                val chatThreadViewModel: ChatThreadViewModel = hiltViewModel()
                val agentsStudioViewModel: AgentsStudioViewModel = hiltViewModel()
                val routinesViewModel: RoutinesViewModel = hiltViewModel()
                val hostControlViewModel: HostControlViewModel = hiltViewModel()

                LaunchedEffect(
                    pendingSystemAction?.eventId,
                    deckState.primaryMachine?.machineId,
                    deckState.connectionStatus,
                ) {
                    val event = pendingSystemAction ?: return@LaunchedEffect
                    when (val action = event.action) {
                        is HyloSystemAction.SelectDestination -> {
                            studioDeckViewModel.selectDestination(action.destination)
                            if (!action.configCategory.isNullOrBlank()) {
                                hostControlViewModel.selectTab(HostControlTab.CONFIG)
                                hostControlViewModel.selectConfigSubMode(ConfigSubMode.SCHEMA)
                                hostControlViewModel.selectConfigCategory(action.configCategory)
                            }
                            studioDeckViewModel.consumeSystemAction(event.eventId)
                        }

                        is HyloSystemAction.OpenSession -> {
                            val machineId = action.machineId.ifBlank {
                                deckState.primaryMachine?.machineId.orEmpty()
                            }
                            if (machineId.isBlank()) {
                                return@LaunchedEffect
                            }
                            studioDeckViewModel.selectDestination(TopLevelDestination.CHATS)
                            chatThreadViewModel.openExistingSession(
                                machineId = machineId,
                                profileName = action.profileName.ifBlank { deckState.activeProfileName },
                                sessionId = action.sessionId,
                                fallbackTitle = action.title,
                                fallbackModel = action.model,
                            )
                            studioDeckViewModel.consumeSystemAction(event.eventId)
                        }

                        is HyloSystemAction.StartNewChat -> {
                            if (action.requiresConfirmation) {
                                return@LaunchedEffect
                            }
                            if (deckState.primaryMachine == null ||
                                deckState.connectionStatus !is ConnectionStatus.Connected
                            ) {
                                return@LaunchedEffect
                            }
                            studioDeckViewModel.selectDestination(TopLevelDestination.CHATS)
                            chatsHubViewModel.createNewChat(profileOverride = action.profileOverride) { machineId, profileName, snapshot ->
                                chatThreadViewModel.openCreatedSession(
                                    machineId = machineId,
                                    profileName = profileName,
                                    snapshot = snapshot,
                                )
                                if (!action.initialText.isNullOrBlank()) {
                                    chatThreadViewModel.onDraftChanged(action.initialText)
                                }
                                action.cachedImagePaths.forEach { path ->
                                    chatThreadViewModel.attachCameraPhoto(File(path))
                                }
                                if (action.sharedImageUris.isNotEmpty()) {
                                    chatThreadViewModel.attachPhotos(action.sharedImageUris)
                                }
                            }
                            studioDeckViewModel.consumeSystemAction(event.eventId)
                        }

                        is HyloSystemAction.OpenBrowserHandoff,
                        is HyloSystemAction.OpenTeammate,
                        is HyloSystemAction.OpenLivingBoard,
                        -> {
                            val handled = routePhaseFiveAction(
                                action = action,
                                primaryMachineId = deckState.primaryMachine?.machineId.orEmpty(),
                                availableProfiles = deckState.profiles,
                                deck = studioDeckViewModel,
                                chatsHub = chatsHubViewModel,
                                chatThread = chatThreadViewModel,
                                agents = agentsStudioViewModel,
                            )
                            if (handled) {
                                studioDeckViewModel.consumeSystemAction(event.eventId)
                            }
                        }
                    }
                }

                val shareConfirmationEvent = pendingSystemAction?.takeIf { event ->
                    val startAction = event.action as? HyloSystemAction.StartNewChat
                    startAction?.requiresConfirmation == true && deckState.primaryMachine != null
                }
                if (shareConfirmationEvent != null) {
                    val shareAction = shareConfirmationEvent.action as HyloSystemAction.StartNewChat
                    val targetProfile = shareAction.profileOverride?.takeIf { it.isNotBlank() }
                        ?: deckState.activeProfileName
                    AlertDialog(
                        onDismissRequest = {
                            studioDeckViewModel.consumeSystemAction(shareConfirmationEvent.eventId)
                        },
                        title = {
                            Text("Share to a new chat with @$targetProfile?")
                        },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (!shareAction.initialText.isNullOrBlank()) {
                                    Text(
                                        text = shareAction.initialText,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (shareAction.sharedImageUris.isNotEmpty()) {
                                    val count = shareAction.sharedImageUris.size
                                    Text(
                                        text = if (count == 1) {
                                            "1 shared image attached"
                                        } else {
                                            "$count shared images attached"
                                        },
                                    )
                                }
                                if (shareAction.droppedImageCount > 0) {
                                    Text(
                                        text = "${shareAction.droppedImageCount} additional image(s) skipped (max ${HyloSystemIntents.MAX_SHARED_IMAGES})",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                if (deckState.connectionStatus !is ConnectionStatus.Connected) {
                                    Text(
                                        text = "Connecting to host — chat will open automatically once connected.",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    studioDeckViewModel.consumeSystemAction(shareConfirmationEvent.eventId)
                                    val appContext = context.applicationContext
                                    coroutineScope.launch {
                                        val (cachedPaths, remainingUris) = if (shareAction.sharedImageUris.isNotEmpty()) {
                                            copySharedImageUrisToCache(
                                                context = appContext,
                                                uris = shareAction.sharedImageUris,
                                            )
                                        } else {
                                            emptyList<String>() to emptyList()
                                        }
                                        // Re-queue without confirmation so LaunchedEffect opens the chat
                                        // immediately if connected or as soon as connection establishes.
                                        studioDeckViewModel.submitSystemAction(
                                            shareAction.copy(
                                                sharedImageUris = remainingUris,
                                                cachedImagePaths = cachedPaths,
                                                requiresConfirmation = false,
                                            ),
                                        )
                                    }
                                },
                            ) {
                                Text("Start chat")
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = {
                                    studioDeckViewModel.consumeSystemAction(shareConfirmationEvent.eventId)
                                },
                            ) {
                                Text("Cancel")
                            }
                        },
                    )
                }

                StudioDeckShell(
                    uiState = deckState,
                    onSelectDestination = studioDeckViewModel::selectDestination,
                    onSelectAgentProfile = studioDeckViewModel::selectAgentProfile,
                    onOpenAgentSwitcher = studioDeckViewModel::openAgentSwitcher,
                    onDismissAgentSwitcher = studioDeckViewModel::dismissAgentSwitcher,
                    onOpenAppearanceSheet = studioDeckViewModel::openAppearanceSheet,
                    onDismissAppearanceSheet = studioDeckViewModel::dismissAppearanceSheet,
                    onOpenMachineSheet = studioDeckViewModel::openMachineDiagnosticsSheet,
                    onDismissMachineSheet = studioDeckViewModel::dismissMachineDiagnosticsSheet,
                    onSelectPrimaryMachine = studioDeckViewModel::switchPrimaryMachine,
                    onThemeModeChange = studioDeckViewModel::setThemeMode,
                    onPaletteSourceChange = studioDeckViewModel::setPaletteSource,
                    onAmoledDarkChange = studioDeckViewModel::setAmoledDark,
                    onCalmerMotionChange = studioDeckViewModel::setCalmerMotion,
                    onLinkPreviewsChange = studioDeckViewModel::setLinkPreviewsEnabled,
                    onCronNotificationsChange = studioDeckViewModel::setCronNotificationsEnabled,
                    onAppModeChange = studioDeckViewModel::setAppMode,
                    onChatSettingsAction = studioDeckViewModel::applyChatSettingsAction,
                    onNotificationSettingsAction = studioDeckViewModel::applyNotificationSettingsAction,
                    onUpdateChatDisplayOverrides = studioDeckViewModel::updateChatDisplayOverrides,
                    onClearChatDisplayOverrides = studioDeckViewModel::clearChatDisplayOverrides,
                    onReconnect = studioDeckViewModel::reconnect,
                    onRequestReauth = studioDeckViewModel::requestReauth,
                    onRequestAddMachine = studioDeckViewModel::requestAddMachine,
                    chatsHubViewModel = chatsHubViewModel,
                    chatThreadViewModel = chatThreadViewModel,
                    agentsStudioViewModel = agentsStudioViewModel,
                    routinesViewModel = routinesViewModel,
                    hostControlViewModel = hostControlViewModel,
                    onRemoveMachine = studioDeckViewModel::removeMachine,
                )
            }
        }
    }
}

private const val MAX_SHARED_IMAGE_CACHE_BYTES: Long = 25L * 1024L * 1024L

private suspend fun copySharedImageUrisToCache(
    context: Context,
    uris: List<Uri>,
): Pair<List<String>, List<Uri>> = withContext(Dispatchers.IO) {
    val captureDir = CameraCaptureStorage.cameraCaptureDir(context)
    val cachedPaths = mutableListOf<String>()
    val remainingUris = mutableListOf<Uri>()
    val resolver = context.contentResolver
    uris.forEach { uri ->
        val ext = when (resolver.getType(uri)?.lowercase()) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> "jpg"
        }
        val destFile = File(
            captureDir,
            "hylo_share_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.$ext",
        )
        val copied = runCatching {
            resolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                FileOutputStream(destFile).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_SHARED_IMAGE_CACHE_BYTES) {
                            throw IllegalStateException("Shared image exceeds size limit")
                        }
                        output.write(buffer, 0, read)
                    }
                }
                total > 0L
            } ?: false
        }.getOrDefault(false)
        if (copied) {
            cachedPaths += destFile.absolutePath
        } else {
            destFile.delete()
            remainingUris += uri
        }
    }
    cachedPaths to remainingUris
}
