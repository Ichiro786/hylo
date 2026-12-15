package us.snakepit.hylo

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import us.snakepit.hylo.core.designsystem.color.PaletteSource
import us.snakepit.hylo.core.designsystem.component.HyloContainedLoadingIndicator
import us.snakepit.hylo.core.designsystem.theme.HyloExpressiveTheme
import us.snakepit.hylo.system.intent.HyloSystemAction
import us.snakepit.hylo.system.intent.HyloSystemIntents
import us.snakepit.hylo.ui.agents.AgentsStudioViewModel
import us.snakepit.hylo.ui.chat.ChatThreadViewModel
import us.snakepit.hylo.ui.chat.ChatsHubViewModel
import us.snakepit.hylo.ui.host.HostControlViewModel
import us.snakepit.hylo.ui.navigation.TopLevelDestination
import us.snakepit.hylo.ui.onboarding.OnboardingScreen
import us.snakepit.hylo.ui.onboarding.OnboardingViewModel
import us.snakepit.hylo.ui.routines.RoutinesViewModel
import us.snakepit.hylo.ui.shell.OnboardingOverlayRequest
import us.snakepit.hylo.ui.shell.StudioDeckShell
import us.snakepit.hylo.ui.shell.StudioDeckViewModel
import java.util.concurrent.atomic.AtomicLong

data class PendingSystemActionEvent(
    val eventId: Long,
    val action: HyloSystemAction,
)

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val _authBounceEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val authBounceEvents: SharedFlow<Unit> = _authBounceEvents.asSharedFlow()

    private val systemActionSeq = AtomicLong(0L)
    private val _pendingSystemAction = MutableStateFlow<PendingSystemActionEvent?>(null)
    val pendingSystemAction: StateFlow<PendingSystemActionEvent?> = _pendingSystemAction.asStateFlow()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)

        setContent {
            val queuedSystemAction by pendingSystemAction.collectAsStateWithLifecycle()
            HyloAppRoot(
                pendingSystemAction = queuedSystemAction,
                onConsumeSystemAction = ::consumeSystemAction,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(candidate: Intent?) {
        handleAuthBounceIntent(candidate)
        val systemAction = HyloSystemIntents.parseSystemAction(candidate)
        if (systemAction != null) {
            _pendingSystemAction.value = PendingSystemActionEvent(
                eventId = systemActionSeq.incrementAndGet(),
                action = systemAction,
            )
            // Clear consumed action/extras so configuration changes never replay it.
            HyloSystemIntents.clearConsumedSystemAction(candidate)
        }
    }

    private fun consumeSystemAction(eventId: Long) {
        val current = _pendingSystemAction.value
        if (current != null && current.eventId == eventId) {
            _pendingSystemAction.value = null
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
    pendingSystemAction: PendingSystemActionEvent? = null,
    onConsumeSystemAction: (Long) -> Unit = {},
) {
    val deckState by studioDeckViewModel.uiState.collectAsStateWithLifecycle()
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
                val chatsHubViewModel: ChatsHubViewModel = hiltViewModel()
                val chatThreadViewModel: ChatThreadViewModel = hiltViewModel()
                val agentsStudioViewModel: AgentsStudioViewModel = hiltViewModel()
                val routinesViewModel: RoutinesViewModel = hiltViewModel()
                val hostControlViewModel: HostControlViewModel = hiltViewModel()

                LaunchedEffect(pendingSystemAction?.eventId) {
                    val event = pendingSystemAction ?: return@LaunchedEffect
                    when (val action = event.action) {
                        is HyloSystemAction.SelectDestination -> {
                            studioDeckViewModel.selectDestination(action.destination)
                        }

                        is HyloSystemAction.OpenSession -> {
                            val machineId = action.machineId.ifBlank {
                                deckState.primaryMachine?.machineId.orEmpty()
                            }
                            if (machineId.isNotBlank()) {
                                studioDeckViewModel.selectDestination(TopLevelDestination.CHATS)
                                chatThreadViewModel.openExistingSession(
                                    machineId = machineId,
                                    profileName = action.profileName.ifBlank { deckState.activeProfileName },
                                    sessionId = action.sessionId,
                                    fallbackTitle = action.title,
                                    fallbackModel = action.model,
                                )
                            }
                        }

                        is HyloSystemAction.StartNewChat -> {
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
                                if (action.sharedImageUris.isNotEmpty()) {
                                    chatThreadViewModel.attachPhotos(action.sharedImageUris)
                                }
                            }
                        }
                    }
                    onConsumeSystemAction(event.eventId)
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
                    onReconnect = studioDeckViewModel::reconnect,
                    onRequestReauth = studioDeckViewModel::requestReauth,
                    onRequestAddMachine = studioDeckViewModel::requestAddMachine,
                    chatsHubViewModel = chatsHubViewModel,
                    chatThreadViewModel = chatThreadViewModel,
                    agentsStudioViewModel = agentsStudioViewModel,
                    routinesViewModel = routinesViewModel,
                    hostControlViewModel = hostControlViewModel,
                )
            }
        }
    }
}
