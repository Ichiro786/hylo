package us.snakepit.hylo.ui.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import us.snakepit.hylo.core.database.dao.AgentProfileDao
import us.snakepit.hylo.core.database.dao.MachineDao
import us.snakepit.hylo.core.database.entity.AgentProfileEntity
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.database.prefs.HyloPreferencesRepository
import us.snakepit.hylo.core.database.prefs.PaletteSourceMode
import us.snakepit.hylo.core.database.prefs.ThemeMode
import us.snakepit.hylo.core.network.ConnectionStatus
import us.snakepit.hylo.core.network.GatewaySessionEngine
import us.snakepit.hylo.core.security.CredentialVault
import us.snakepit.hylo.system.intent.HyloSystemAction
import us.snakepit.hylo.ui.navigation.TopLevelDestination
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

data class PendingSystemActionEvent(
    val eventId: Long,
    val action: HyloSystemAction,
)

private data class LocalShellOverlayState(
    val destination: TopLevelDestination = TopLevelDestination.CHATS,
    val isAgentSwitcherOpen: Boolean = false,
    val isAppearanceSheetOpen: Boolean = false,
    val isMachineSheetOpen: Boolean = false,
    val onboardingOverlay: OnboardingOverlayRequest? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StudioDeckViewModel internal constructor(
    private val machineDao: MachineDao,
    private val agentProfileDao: AgentProfileDao,
    private val preferencesRepository: HyloPreferencesRepository,
    private val connectionStateFlow: StateFlow<ConnectionStatus>,
    private val connectAction: (String) -> Unit,
    private val reconnectAction: () -> Unit,
    private val disconnectAction: () -> Unit = {},
    private val onClearMachineCredentials: suspend (String) -> Unit = {},
) : ViewModel() {

    @Inject
    constructor(
        machineDao: MachineDao,
        agentProfileDao: AgentProfileDao,
        preferencesRepository: HyloPreferencesRepository,
        gatewaySessionEngine: GatewaySessionEngine,
        credentialVault: CredentialVault,
    ) : this(
        machineDao = machineDao,
        agentProfileDao = agentProfileDao,
        preferencesRepository = preferencesRepository,
        connectionStateFlow = gatewaySessionEngine.connectionState,
        connectAction = { machineId -> gatewaySessionEngine.connect(machineId = machineId, force = false) },
        reconnectAction = { gatewaySessionEngine.reconnect() },
        disconnectAction = { gatewaySessionEngine.disconnect() },
        onClearMachineCredentials = { machineId -> credentialVault.deleteCredentials(machineId) },
    )

    private val overlayState = MutableStateFlow(LocalShellOverlayState())
    private val overlayRequestCounter = AtomicLong(0L)

    private val machinesFlow = machineDao.observeMachines()
    private val primaryMachineFlow = machineDao.observePrimaryMachine()

    private val profilesFlow = primaryMachineFlow
        .map { it?.machineId }
        .distinctUntilChanged()
        .flatMapLatest { machineId ->
            if (machineId == null) {
                flowOf(emptyList<AgentProfileEntity>())
            } else {
                agentProfileDao.observeProfilesForMachine(machineId)
            }
        }

    val uiState: StateFlow<StudioDeckUiState> = combine(
        combine(machinesFlow, primaryMachineFlow, profilesFlow) { machines, primary, profiles ->
            Triple(machines, primary ?: machines.firstOrNull(), profiles)
        },
        preferencesRepository.preferences,
        connectionStateFlow,
        overlayState,
    ) { (machines, primaryMachine, profiles), preferences, connectionStatus, overlay ->
        StudioDeckUiState(
            isInitialLoadComplete = true,
            machines = machines,
            primaryMachine = primaryMachine,
            profiles = profiles,
            preferences = preferences,
            connectionStatus = connectionStatus,
            currentDestination = overlay.destination,
            isAgentSwitcherOpen = overlay.isAgentSwitcherOpen,
            isAppearanceSheetOpen = overlay.isAppearanceSheetOpen,
            isMachineSheetOpen = overlay.isMachineSheetOpen,
            onboardingOverlay = overlay.onboardingOverlay,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StudioDeckUiState(),
    )

    init {
        viewModelScope.launch {
            primaryMachineFlow
                .map { it?.machineId }
                .distinctUntilChanged()
                .collect { primaryMachineId ->
                    if (!primaryMachineId.isNullOrBlank()) {
                        val currentStatus = connectionStateFlow.value
                        val alreadyReauthForSameMachine = currentStatus is ConnectionStatus.ReauthRequired &&
                            currentStatus.machineId == primaryMachineId
                        if (!alreadyReauthForSameMachine) {
                            connectAction(primaryMachineId)
                        }
                    }
                }
        }
    }

    fun selectDestination(destination: TopLevelDestination) {
        overlayState.update { it.copy(destination = destination) }
    }

    fun openAgentSwitcher() {
        overlayState.update { it.copy(isAgentSwitcherOpen = true) }
    }

    fun dismissAgentSwitcher() {
        overlayState.update { it.copy(isAgentSwitcherOpen = false) }
    }

    fun openAppearanceSheet() {
        overlayState.update { it.copy(isAppearanceSheetOpen = true) }
    }

    fun dismissAppearanceSheet() {
        overlayState.update { it.copy(isAppearanceSheetOpen = false) }
    }

    fun openMachineDiagnosticsSheet() {
        overlayState.update { it.copy(isMachineSheetOpen = true) }
    }

    fun dismissMachineDiagnosticsSheet() {
        overlayState.update { it.copy(isMachineSheetOpen = false) }
    }

    fun requestAddMachine() {
        val nextId = overlayRequestCounter.incrementAndGet()
        overlayState.update {
            it.copy(
                isMachineSheetOpen = false,
                onboardingOverlay = OnboardingOverlayRequest.AddNewMachine(requestId = nextId),
            )
        }
    }

    fun requestReauth(machine: MachineEntity?) {
        val nextId = overlayRequestCounter.incrementAndGet()
        overlayState.update {
            it.copy(
                isMachineSheetOpen = false,
                onboardingOverlay = OnboardingOverlayRequest.ReauthMachine(
                    requestId = nextId,
                    machine = machine,
                ),
            )
        }
    }

    fun dismissOnboardingOverlay() {
        overlayState.update { it.copy(onboardingOverlay = null) }
    }

    fun selectAgentProfile(profileName: String) {
        val targetMachineId = uiState.value.primaryMachine?.machineId ?: return
        overlayState.update { it.copy(isAgentSwitcherOpen = false) }
        viewModelScope.launch {
            machineDao.updateActiveProfile(
                machineId = targetMachineId,
                profileName = profileName,
            )
        }
    }

    fun switchPrimaryMachine(machineId: String) {
        overlayState.update { it.copy(isMachineSheetOpen = false) }
        viewModelScope.launch {
            machineDao.switchPrimaryMachine(machineId)
            connectAction(machineId)
        }
    }

    fun removeMachine(machineId: String) {
        if (machineId.isBlank()) return
        overlayState.update { it.copy(isMachineSheetOpen = false) }
        viewModelScope.launch {
            val activeConnectedId = when (val status = connectionStateFlow.value) {
                is ConnectionStatus.Connected -> status.machineId
                is ConnectionStatus.Connecting -> status.machineId
                is ConnectionStatus.Reconnecting -> status.machineId
                is ConnectionStatus.ReauthRequired -> status.machineId
                ConnectionStatus.Disconnected -> null
            }
            if (activeConnectedId == machineId || uiState.value.primaryMachine?.machineId == machineId) {
                disconnectAction()
            }
            onClearMachineCredentials(machineId)
            machineDao.deleteAndPromoteNextPrimary(machineId)
        }
    }

    fun reconnect() {
        reconnectAction()
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            preferencesRepository.setThemeMode(mode)
        }
    }

    fun setPaletteSource(source: PaletteSourceMode) {
        viewModelScope.launch {
            preferencesRepository.setPaletteSource(source)
        }
    }

    fun setAmoledDark(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setAmoledDark(enabled)
        }
    }

    private val systemActionSeq = AtomicLong(0L)
    private val _pendingSystemAction = MutableStateFlow<PendingSystemActionEvent?>(null)
    val pendingSystemAction: StateFlow<PendingSystemActionEvent?> = _pendingSystemAction.asStateFlow()

    fun submitSystemAction(action: HyloSystemAction) {
        _pendingSystemAction.value = PendingSystemActionEvent(
            eventId = systemActionSeq.incrementAndGet(),
            action = action,
        )
    }

    fun consumeSystemAction(eventId: Long) {
        val current = _pendingSystemAction.value
        if (current != null && current.eventId == eventId) {
            _pendingSystemAction.value = null
        }
    }

    fun setCalmerMotion(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setCalmerMotion(enabled)
        }
    }

    fun setLinkPreviewsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setLinkPreviewsEnabled(enabled)
        }
    }

    fun setCronNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setCronNotificationsEnabled(enabled)
        }
    }
}
