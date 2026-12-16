package us.snakepit.hylo.ui.agents

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import us.snakepit.hylo.core.database.dao.AgentProfileDao
import us.snakepit.hylo.core.database.dao.MachineDao
import us.snakepit.hylo.core.database.entity.AgentIdentityDefaults
import us.snakepit.hylo.core.database.entity.AgentProfileEntity
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.designsystem.component.AgentShapeId
import us.snakepit.hylo.core.network.ConnectionStatus
import us.snakepit.hylo.core.network.GatewaySessionEngine
import us.snakepit.hylo.core.network.HermesGatewayRestClient
import us.snakepit.hylo.core.network.addCredentialPoolEntry
import us.snakepit.hylo.core.network.cancelMcpOAuthFlow
import us.snakepit.hylo.core.network.createMcpServer
import us.snakepit.hylo.core.network.createProfile
import us.snakepit.hylo.core.network.createSkill
import us.snakepit.hylo.core.network.deleteCredentialPoolEntry
import us.snakepit.hylo.core.network.deleteMcpServer
import us.snakepit.hylo.core.network.deleteProfile
import us.snakepit.hylo.core.network.exportProfile
import us.snakepit.hylo.core.network.getAuxiliaryModels
import us.snakepit.hylo.core.network.getBackgroundActionStatus
import us.snakepit.hylo.core.network.getCredentialPool
import us.snakepit.hylo.core.network.getGatewayConfig
import us.snakepit.hylo.core.network.getMoaConfig
import us.snakepit.hylo.core.network.getModelInfo
import us.snakepit.hylo.core.network.getModelOptions
import us.snakepit.hylo.core.network.getPluginsHub
import us.snakepit.hylo.core.network.getProfileSoul
import us.snakepit.hylo.core.network.getSkillContent
import us.snakepit.hylo.core.network.getSkillHubOfficial
import us.snakepit.hylo.core.network.getSkillHubUpdates
import us.snakepit.hylo.core.network.importProfile
import us.snakepit.hylo.core.network.installHubSkill
import us.snakepit.hylo.core.network.listInstalledSkills
import us.snakepit.hylo.core.network.listMcpServers
import us.snakepit.hylo.core.network.listToolsets
import us.snakepit.hylo.core.network.pollMcpOAuthFlow
import us.snakepit.hylo.core.network.renameProfile
import us.snakepit.hylo.core.network.searchSkillHub
import us.snakepit.hylo.core.network.sendRpc
import us.snakepit.hylo.core.network.setActiveProfileOnHost
import us.snakepit.hylo.core.network.setAgentPluginEnabledRest
import us.snakepit.hylo.core.network.setModelAssignment
import us.snakepit.hylo.core.network.startMcpOAuthFlow
import us.snakepit.hylo.core.network.testMcpServer
import us.snakepit.hylo.core.network.toggleMcpServer
import us.snakepit.hylo.core.network.toggleSkill
import us.snakepit.hylo.core.network.toggleToolset
import us.snakepit.hylo.core.network.uninstallHubSkill
import us.snakepit.hylo.core.network.updateGatewayConfig
import us.snakepit.hylo.core.network.updateHubSkills
import us.snakepit.hylo.core.network.updateMoaConfig
import us.snakepit.hylo.core.network.updateProfileDescription
import us.snakepit.hylo.core.network.updateProfileModel
import us.snakepit.hylo.core.network.updateProfileSoul
import us.snakepit.hylo.core.network.updateSkillContent
import us.snakepit.hylo.core.network.lockSkill
import us.snakepit.hylo.core.protocol.AgentPluginHubItem
import us.snakepit.hylo.core.protocol.AuxiliaryTaskSlot
import us.snakepit.hylo.core.protocol.CanonicalClientIdentity
import us.snakepit.hylo.core.protocol.CanonicalCreateParams
import us.snakepit.hylo.core.protocol.CanonicalSnapshot
import us.snakepit.hylo.core.protocol.CredentialPoolAddRequest
import us.snakepit.hylo.core.protocol.CredentialPoolProvider
import us.snakepit.hylo.core.protocol.GatewayEvent
import us.snakepit.hylo.core.protocol.GatewayMethods
import us.snakepit.hylo.core.protocol.GroupsApproveParams
import us.snakepit.hylo.core.protocol.GroupsApproveResult
import us.snakepit.hylo.core.protocol.GroupsContextParams
import us.snakepit.hylo.core.protocol.GroupsContextResult
import us.snakepit.hylo.core.protocol.GroupsContinueParams
import us.snakepit.hylo.core.protocol.GroupsCreateParams
import us.snakepit.hylo.core.protocol.GroupsCreateResult
import us.snakepit.hylo.core.protocol.GroupsDisbandParams
import us.snakepit.hylo.core.protocol.GroupsDiscardParams
import us.snakepit.hylo.core.protocol.GroupsListParams
import us.snakepit.hylo.core.protocol.GroupsListResult
import us.snakepit.hylo.core.protocol.GroupsLogParams
import us.snakepit.hylo.core.protocol.GroupsLogResult
import us.snakepit.hylo.core.protocol.GroupsMembersUpdateParams
import us.snakepit.hylo.core.protocol.GroupsRetryParams
import us.snakepit.hylo.core.protocol.GroupsSendParams
import us.snakepit.hylo.core.protocol.GroupsSendPayload
import us.snakepit.hylo.core.protocol.GroupsSendResult
import us.snakepit.hylo.core.protocol.GroupsStateParams
import us.snakepit.hylo.core.protocol.GroupsStateResult
import us.snakepit.hylo.core.protocol.GroupsStopParams
import us.snakepit.hylo.core.protocol.GroupsStopResult
import us.snakepit.hylo.core.protocol.InstalledSkillItem
import us.snakepit.hylo.core.protocol.McpOAuthFlowSnapshot
import us.snakepit.hylo.core.protocol.McpServerConfigItem
import us.snakepit.hylo.core.protocol.McpServerCreateRequest
import us.snakepit.hylo.core.protocol.McpServerLiveStatusItem
import us.snakepit.hylo.core.protocol.McpServersStatusParams
import us.snakepit.hylo.core.protocol.McpServersStatusResult
import us.snakepit.hylo.core.protocol.MoaConfigResponse
import us.snakepit.hylo.core.protocol.MoaConfigUpdateRequest
import us.snakepit.hylo.core.protocol.MoaModelSlot
import us.snakepit.hylo.core.protocol.ModelInfoResponse
import us.snakepit.hylo.core.protocol.ModelOptionProvider
import us.snakepit.hylo.core.protocol.ModelOptionsParams
import us.snakepit.hylo.core.protocol.ModelOptionsResult
import us.snakepit.hylo.core.protocol.ModelSetRequest
import us.snakepit.hylo.core.protocol.PluginsManageParams
import us.snakepit.hylo.core.protocol.PluginsManageResult
import us.snakepit.hylo.core.protocol.ProfileCanonicalSession
import us.snakepit.hylo.core.protocol.ProfileCreateRequest
import us.snakepit.hylo.core.protocol.ProfilesListParams
import us.snakepit.hylo.core.protocol.ProfilesListResult
import us.snakepit.hylo.core.protocol.ReloadMcpParams
import us.snakepit.hylo.core.protocol.ReloadMcpResult
import us.snakepit.hylo.core.protocol.RoomContext
import us.snakepit.hylo.core.protocol.RoomDescriptor
import us.snakepit.hylo.core.protocol.RoomDriverStatus
import us.snakepit.hylo.core.protocol.RoomEvent
import us.snakepit.hylo.core.protocol.RoomMemberInput
import us.snakepit.hylo.core.protocol.RoomPendingAction
import us.snakepit.hylo.core.protocol.SkillHubMeta
import us.snakepit.hylo.core.protocol.SkillHubUpdateEntry
import us.snakepit.hylo.core.protocol.ToolsetSummaryItem
import us.snakepit.hylo.core.protocol.UsageBarsParams
import us.snakepit.hylo.core.protocol.UsageBarsResult
import java.util.UUID
import javax.inject.Inject
import kotlin.math.roundToInt

private data class StudioWorkingState(
    val selectedTab: AgentsStudioTab = AgentsStudioTab.AGENTS,
    val selectedCapabilitiesSubTab: CapabilitiesSubTab = CapabilitiesSubTab.SKILLS,
    val canonicalSessionsByProfile: Map<String, ProfileCanonicalSession> = emptyMap(),
    val isLoadingProfiles: Boolean = false,
    val isMutatingProfile: Boolean = false,
    val soulEditor: SoulEditorState? = null,
    val lastExportedArchivePath: String? = null,

    val rooms: List<RoomDescriptor> = emptyList(),
    val isLoadingRooms: Boolean = false,
    val isMutatingRoom: Boolean = false,
    val activeRoom: RoomDescriptor? = null,
    val activeRoomDriverStatus: RoomDriverStatus? = null,
    val activeRoomContext: RoomContext? = null,
    val activeRoomEvents: List<RoomEvent> = emptyList(),
    val activeRoomCursor: Long = 0L,
    val activeRoomThreadId: String = "main",
    val roomDraftText: String = "",
    val isSendingRoomMessage: Boolean = false,

    val isLoadingModels: Boolean = false,
    val isSavingModels: Boolean = false,
    val modelProviders: List<ModelOptionProvider> = emptyList(),
    val activeModelId: String = "",
    val activeProviderSlug: String = "",
    val modelInfo: ModelInfoResponse? = null,
    val auxiliaryTasks: List<AuxiliaryTaskSlot> = emptyList(),
    val moaConfig: MoaConfigResponse? = null,
    val fallbackProviders: List<FallbackProviderEntry> = emptyList(),
    val credentialPool: List<CredentialPoolProvider> = emptyList(),
    val usageBars: UsageBarsResult? = null,
    val quotaRings: List<QuotaRingMetric> = emptyList(),
    val pendingModelConfirm: PendingRoutingModelConfirm? = null,

    val isLoadingSkills: Boolean = false,
    val installedSkills: List<InstalledSkillItem> = emptyList(),
    val featuredHubSkills: List<SkillHubMeta> = emptyList(),
    val skillHubSearchQuery: String = "",
    val skillHubSearchResults: List<SkillHubMeta> = emptyList(),
    val isSearchingSkillHub: Boolean = false,
    val availableSkillUpdates: List<SkillHubUpdateEntry> = emptyList(),
    val skillEditor: SkillEditorState? = null,
    val activeBackgroundActionLabel: String? = null,

    val isLoadingToolsets: Boolean = false,
    val toolsets: List<ToolsetSummaryItem> = emptyList(),

    val isLoadingPlugins: Boolean = false,
    val plugins: List<AgentPluginHubItem> = emptyList(),

    val isLoadingMcp: Boolean = false,
    val mcpServers: List<MergedMcpServerEntry> = emptyList(),
    val activeMcpOAuthFlow: McpOAuthFlowSnapshot? = null,
    val isReloadingMcp: Boolean = false,

    val statusNotice: String? = null,
    val isErrorNotice: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AgentsStudioViewModel @Inject constructor(
    private val machineDao: MachineDao,
    private val agentProfileDao: AgentProfileDao,
    private val restClient: HermesGatewayRestClient,
    private val gatewaySessionEngine: GatewaySessionEngine,
) : ViewModel() {

    private val working = MutableStateFlow(StudioWorkingState())
    private var currentMachine: MachineEntity? = null
    private var mcpOAuthPollJob: Job? = null
    private var bgActionPollJob: Job? = null

    private val primaryMachineFlow = machineDao.observePrimaryMachine()

    private val profilesFlow = primaryMachineFlow
        .map { it?.machineId }
        .distinctUntilChanged()
        .flatMapLatest { machineId ->
            if (machineId.isNullOrBlank()) {
                flowOf(emptyList())
            } else {
                agentProfileDao.observeProfilesForMachine(machineId)
            }
        }

    val uiState: StateFlow<AgentsStudioUiState> = combine(
        primaryMachineFlow,
        profilesFlow,
        working,
    ) { machine, profiles, work ->
        currentMachine = machine
        val activeProfileName = machine?.activeProfileName
            ?.takeIf { it.isNotBlank() }
            ?: MachineEntity.DEFAULT_PROFILE_NAME
        val activeEntity = profiles.firstOrNull { it.profileName == activeProfileName }
            ?: profiles.firstOrNull()
        val displayName = activeEntity?.displayName?.takeIf { it.isNotBlank() }
            ?: activeProfileName.replaceFirstChar { it.uppercase() }
        val shapeId = AgentShapeId.fromIdOrDefault(
            activeEntity?.shapeId ?: AgentIdentityDefaults.defaultShapeIdForProfile(activeProfileName),
        )

        AgentsStudioUiState(
            machineId = machine?.machineId.orEmpty(),
            machineDisplayName = machine?.displayName ?: "Hermes host",
            activeProfileName = activeProfileName,
            activeAgentDisplayName = displayName,
            activeAgentShapeId = shapeId,
            profiles = profiles,
            canonicalSessionsByProfile = work.canonicalSessionsByProfile,
            selectedTab = work.selectedTab,
            selectedCapabilitiesSubTab = work.selectedCapabilitiesSubTab,
            isLoadingProfiles = work.isLoadingProfiles,
            isMutatingProfile = work.isMutatingProfile,
            soulEditor = work.soulEditor,
            lastExportedArchivePath = work.lastExportedArchivePath,
            rooms = work.rooms,
            isLoadingRooms = work.isLoadingRooms,
            isMutatingRoom = work.isMutatingRoom,
            activeRoom = work.activeRoom,
            activeRoomDriverStatus = work.activeRoomDriverStatus,
            activeRoomContext = work.activeRoomContext,
            activeRoomEvents = work.activeRoomEvents,
            activeRoomCursor = work.activeRoomCursor,
            activeRoomThreadId = work.activeRoomThreadId,
            roomDraftText = work.roomDraftText,
            isSendingRoomMessage = work.isSendingRoomMessage,
            isLoadingModels = work.isLoadingModels,
            isSavingModels = work.isSavingModels,
            modelProviders = work.modelProviders,
            activeModelId = work.activeModelId.ifBlank { activeEntity?.modelName.orEmpty() },
            activeProviderSlug = work.activeProviderSlug.ifBlank { activeEntity?.providerName.orEmpty() },
            modelInfo = work.modelInfo,
            auxiliaryTasks = work.auxiliaryTasks,
            moaConfig = work.moaConfig,
            fallbackProviders = work.fallbackProviders,
            credentialPool = work.credentialPool,
            usageBars = work.usageBars,
            quotaRings = work.quotaRings,
            pendingModelConfirm = work.pendingModelConfirm,
            isLoadingSkills = work.isLoadingSkills,
            installedSkills = work.installedSkills,
            featuredHubSkills = work.featuredHubSkills,
            skillHubSearchQuery = work.skillHubSearchQuery,
            skillHubSearchResults = work.skillHubSearchResults,
            isSearchingSkillHub = work.isSearchingSkillHub,
            availableSkillUpdates = work.availableSkillUpdates,
            skillEditor = work.skillEditor,
            activeBackgroundActionLabel = work.activeBackgroundActionLabel,
            isLoadingToolsets = work.isLoadingToolsets,
            toolsets = work.toolsets,
            isLoadingPlugins = work.isLoadingPlugins,
            plugins = work.plugins,
            isLoadingMcp = work.isLoadingMcp,
            mcpServers = work.mcpServers,
            activeMcpOAuthFlow = work.activeMcpOAuthFlow,
            isReloadingMcp = work.isReloadingMcp,
            statusNotice = work.statusNotice,
            isErrorNotice = work.isErrorNotice,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AgentsStudioUiState(),
    )

    init {
        viewModelScope.launch {
            primaryMachineFlow
                .map { m -> m?.let { it.machineId to it.activeProfileName } }
                .distinctUntilChanged()
                .collect { coords ->
                    if (coords != null) {
                        refreshVisibleTab()
                    }
                }
        }

        // Re-sync live WS-backed data (canonical Bot Chat, Rooms, Quotas, MCP live status) once connected.
        viewModelScope.launch {
            gatewaySessionEngine.connectionState
                .map { status -> (status as? ConnectionStatus.Connected)?.machineId }
                .distinctUntilChanged()
                .collect { connectedMachineId ->
                    if (!connectedMachineId.isNullOrBlank()) {
                        refreshVisibleTab()
                    }
                }
        }

        // Listen for `groups.changed` WS push events to incrementally refresh open Group Rooms.
        viewModelScope.launch {
            gatewaySessionEngine.events.collect { envelope ->
                val evt = envelope.event
                if (evt is GatewayEvent.GroupsChanged) {
                    val activeRoomId = working.value.activeRoom?.roomId
                    val touched = evt.payload.roomIds
                    if (activeRoomId != null && (touched == null || activeRoomId in touched)) {
                        refreshActiveRoomIncremental()
                    } else if (working.value.selectedTab == AgentsStudioTab.ROOMS) {
                        refreshRooms()
                    }
                }
            }
        }
    }

    fun selectTab(tab: AgentsStudioTab) {
        working.update { it.copy(selectedTab = tab, statusNotice = null) }
        refreshTab(tab)
    }

    fun selectCapabilitiesSubTab(subTab: CapabilitiesSubTab) {
        working.update { it.copy(selectedCapabilitiesSubTab = subTab, statusNotice = null) }
        refreshCapabilitiesSubTab(subTab)
    }

    fun dismissNotice() {
        working.update { it.copy(statusNotice = null, isErrorNotice = false) }
    }

    fun refreshVisibleTab() {
        refreshTab(working.value.selectedTab)
    }

    private fun refreshTab(tab: AgentsStudioTab) {
        when (tab) {
            AgentsStudioTab.AGENTS -> refreshProfiles()
            AgentsStudioTab.ROOMS -> refreshRooms()
            AgentsStudioTab.MODELS -> refreshModelRouting(forceModelRefresh = false)
            AgentsStudioTab.CAPABILITIES -> refreshCapabilitiesSubTab(working.value.selectedCapabilitiesSubTab)
        }
    }

    // ── Pillar 1: Agents / Profiles CRUD, SOUL.md, Identity, Export/Import & Bot Chat ───────────

    fun refreshProfiles() {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            working.update { it.copy(isLoadingProfiles = true) }
            try {
                val listed = if (gatewaySessionEngine.connectionState.value is ConnectionStatus.Connected) {
                    runCatching {
                        gatewaySessionEngine.sendRpc<ProfilesListParams, ProfilesListResult>(
                            machineId = machine.machineId,
                            method = GatewayMethods.PROFILES_LIST,
                            params = ProfilesListParams(includeSessions = true),
                        )
                    }.getOrElse {
                        restClient.listProfiles(
                            machineId = machine.machineId,
                            baseUrl = machine.baseUrl,
                            allowPrivateCleartext = machine.allowPrivateCleartext,
                        )
                    }
                } else {
                    restClient.listProfiles(
                        machineId = machine.machineId,
                        baseUrl = machine.baseUrl,
                        allowPrivateCleartext = machine.allowPrivateCleartext,
                    )
                }
                if (listed.profiles.isNotEmpty()) {
                    agentProfileDao.syncDescriptorsForMachine(
                        machineId = machine.machineId,
                        descriptors = listed.profiles,
                    )
                }
                val canonicalByProfile = listed.profiles
                    .mapNotNull { desc -> desc.canonicalSession?.let { desc.name to it } }
                    .toMap()
                working.update {
                    it.copy(
                        isLoadingProfiles = false,
                        canonicalSessionsByProfile = canonicalByProfile,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isLoadingProfiles = false,
                        statusNotice = err.message ?: "Unable to refresh agents",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun createAgent(
        name: String,
        description: String = "",
        soul: String = "",
        cloneFrom: String? = null,
        provider: String? = null,
        model: String? = null,
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            working.update { it.copy(isMutatingProfile = true, statusNotice = null) }
            try {
                val res = restClient.createProfile(
                    machine = machine,
                    request = ProfileCreateRequest(
                        name = cleanName,
                        description = description.trim().takeIf { it.isNotEmpty() },
                        soul = soul.trim().takeIf { it.isNotEmpty() },
                        cloneFrom = cloneFrom?.trim()?.takeIf { it.isNotEmpty() },
                        provider = provider?.trim()?.takeIf { it.isNotEmpty() },
                        model = model?.trim()?.takeIf { it.isNotEmpty() },
                    ),
                )
                refreshProfiles()
                val createdName = res.name.ifBlank { cleanName }
                val warningTail = res.warnings.firstOrNull()?.let { " ($it)" }.orEmpty()
                working.update {
                    it.copy(
                        isMutatingProfile = false,
                        statusNotice = "Created agent @$createdName$warningTail",
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isMutatingProfile = false,
                        statusNotice = err.message ?: "Failed to create agent",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun renameAgent(
        profileName: String,
        newName: String,
    ) {
        val trimmed = newName.trim()
        if (profileName.isBlank() || trimmed.isEmpty()) return
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            working.update { it.copy(isMutatingProfile = true, statusNotice = null) }
            try {
                val res = restClient.renameProfile(machine, profileName, trimmed)
                val updatedSlug = res.name.ifBlank { profileName }
                if (machine.activeProfileName == profileName && updatedSlug != profileName) {
                    machineDao.updateActiveProfile(machine.machineId, updatedSlug)
                }
                refreshProfiles()
                working.update {
                    it.copy(
                        isMutatingProfile = false,
                        statusNotice = "Renamed agent to ${res.displayName ?: updatedSlug}",
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isMutatingProfile = false,
                        statusNotice = err.message ?: "Failed to rename agent",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun deleteAgent(profileName: String) {
        if (profileName.isBlank() || profileName == MachineEntity.DEFAULT_PROFILE_NAME) {
            working.update {
                it.copy(
                    statusNotice = "The default profile cannot be deleted.",
                    isErrorNotice = true,
                )
            }
            return
        }
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            working.update { it.copy(isMutatingProfile = true, statusNotice = null) }
            try {
                restClient.deleteProfile(machine, profileName)
                if (machine.activeProfileName == profileName) {
                    machineDao.updateActiveProfile(machine.machineId, MachineEntity.DEFAULT_PROFILE_NAME)
                }
                refreshProfiles()
                working.update {
                    it.copy(
                        isMutatingProfile = false,
                        statusNotice = "Deleted agent @$profileName",
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isMutatingProfile = false,
                        statusNotice = err.message ?: "Failed to delete agent",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun setActiveAgent(profileName: String) {
        if (profileName.isBlank()) return
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            machineDao.updateActiveProfile(machine.machineId, profileName)
            runCatching { restClient.setActiveProfileOnHost(machine, profileName) }
        }
    }

    fun updateAgentIdentity(
        profileName: String,
        seedColorArgb: Int,
        shapeId: AgentShapeId,
    ) {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            agentProfileDao.updateAppearance(
                machineId = machine.machineId,
                profileName = profileName,
                seedColorArgb = seedColorArgb,
                shapeId = shapeId.name,
            )
            working.update {
                it.copy(
                    statusNotice = "Updated @$profileName badge & palette",
                    isErrorNotice = false,
                )
            }
        }
    }

    fun updateAgentDescription(
        profileName: String,
        description: String,
    ) {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            working.update { it.copy(isMutatingProfile = true) }
            try {
                restClient.updateProfileDescription(machine, profileName, description.trim())
                refreshProfiles()
                working.update {
                    it.copy(
                        isMutatingProfile = false,
                        statusNotice = "Updated description for @$profileName",
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isMutatingProfile = false,
                        statusNotice = err.message ?: "Failed to update description",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun updateAgentDefaultModel(
        profileName: String,
        provider: String,
        model: String,
    ) {
        val cleanModel = model.trim()
        val cleanProvider = provider.trim()
        if (cleanModel.isEmpty() || cleanProvider.isEmpty()) return
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            working.update { it.copy(isMutatingProfile = true) }
            try {
                restClient.updateProfileModel(machine, profileName, cleanProvider, cleanModel)
                refreshProfiles()
                working.update {
                    it.copy(
                        isMutatingProfile = false,
                        statusNotice = "Set @$profileName default model to $cleanModel",
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isMutatingProfile = false,
                        statusNotice = err.message ?: "Failed to update profile model",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun openSoulEditor(profile: AgentProfileEntity) {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            working.update {
                it.copy(
                    soulEditor = SoulEditorState(
                        profileName = profile.profileName,
                        displayName = profile.displayName,
                        isLoading = true,
                    ),
                )
            }
            try {
                val res = restClient.getProfileSoul(machine, profile.profileName)
                working.update { state ->
                    if (state.soulEditor?.profileName != profile.profileName) return@update state
                    state.copy(
                        soulEditor = state.soulEditor.copy(
                            content = res.content,
                            existsOnHost = res.exists,
                            isLoading = false,
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        soulEditor = null,
                        statusNotice = err.message ?: "Unable to read SOUL.md",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun onSoulContentChanged(nextContent: String) {
        working.update { state ->
            val editor = state.soulEditor ?: return@update state
            state.copy(soulEditor = editor.copy(content = nextContent))
        }
    }

    fun saveSoulEditor() {
        val editor = working.value.soulEditor ?: return
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            working.update { it.copy(soulEditor = editor.copy(isSaving = true)) }
            try {
                restClient.updateProfileSoul(machine, editor.profileName, editor.content)
                working.update {
                    it.copy(
                        soulEditor = null,
                        statusNotice = "Saved SOUL.md for @${editor.profileName}",
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        soulEditor = editor.copy(isSaving = false),
                        statusNotice = err.message ?: "Failed to save SOUL.md",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun dismissSoulEditor() {
        working.update { it.copy(soulEditor = null) }
    }

    fun exportAgent(profileName: String) {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            working.update { it.copy(isMutatingProfile = true) }
            try {
                val res = restClient.exportProfile(machine, profileName)
                working.update {
                    it.copy(
                        isMutatingProfile = false,
                        lastExportedArchivePath = res.archive,
                        statusNotice = "Exported @$profileName to ${res.archive}",
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isMutatingProfile = false,
                        statusNotice = err.message ?: "Failed to export profile",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun importAgent(
        archivePath: String,
        targetName: String? = null,
    ) {
        val cleanArchive = archivePath.trim()
        if (cleanArchive.isEmpty()) return
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            working.update { it.copy(isMutatingProfile = true) }
            try {
                val res = restClient.importProfile(machine, cleanArchive, targetName)
                refreshProfiles()
                working.update {
                    it.copy(
                        isMutatingProfile = false,
                        statusNotice = "Imported agent @${res.name}",
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isMutatingProfile = false,
                        statusNotice = err.message ?: "Failed to import profile",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    /**
     * Resolves an agent's canonical Bot Chat session from `profiles.list(include_sessions = true)`
     * or creates one cleanly via `session.create(title = "Bot Chat")`, then invokes [onOpenBotChat].
     */
    fun openCanonicalBotChat(
        profile: AgentProfileEntity,
        onOpenBotChat: (machineId: String, profileName: String, sessionId: String, title: String, model: String) -> Unit,
    ) {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val existingCanonical = working.value.canonicalSessionsByProfile[profile.profileName]
            val existingId = existingCanonical?.resolvedId?.takeIf { it.isNotBlank() }
                ?: existingCanonical?.id?.takeIf { it.isNotBlank() }
            if (existingId != null) {
                machineDao.updateActiveProfile(machine.machineId, profile.profileName)
                onOpenBotChat(
                    machine.machineId,
                    profile.profileName,
                    existingId,
                    existingCanonical?.title?.ifBlank { "Bot Chat" } ?: "Bot Chat",
                    profile.modelName,
                )
                return@launch
            }
            working.update { it.copy(isMutatingProfile = true) }
            try {
                val created = gatewaySessionEngine.sendRpc<CanonicalCreateParams, CanonicalSnapshot>(
                    machineId = machine.machineId,
                    method = GatewayMethods.SESSION_CREATE,
                    params = CanonicalCreateParams(
                        profile = profile.profileName,
                        requestId = UUID.randomUUID().toString(),
                        source = CanonicalCreateParams.DEFAULT_DRAWING_SOURCE,
                        title = "Bot Chat",
                        client = CanonicalClientIdentity.hylo(),
                    ),
                )
                machineDao.updateActiveProfile(machine.machineId, profile.profileName)
                working.update { it.copy(isMutatingProfile = false) }
                onOpenBotChat(
                    machine.machineId,
                    profile.profileName,
                    created.sessionId,
                    created.info.title?.ifBlank { "Bot Chat" } ?: "Bot Chat",
                    created.info.model ?: profile.modelName,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isMutatingProfile = false,
                        statusNotice = err.message ?: "Unable to open Bot Chat",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    // ── Pillar 2: Multi-Bot Group Rooms (`groups.*` JSON-RPC) ────────────────────────────────────

    fun refreshRooms() {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            working.update { it.copy(isLoadingRooms = true) }
            try {
                val res = gatewaySessionEngine.sendRpc<GroupsListParams, GroupsListResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_LIST,
                    params = GroupsListParams(
                        profile = activeProfileSlug(machine),
                        includeDisbanded = false,
                        limit = 100,
                    ),
                )
                working.update {
                    it.copy(
                        rooms = res.rooms,
                        isLoadingRooms = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isLoadingRooms = false,
                        statusNotice = err.message ?: "Unable to load group rooms",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun createRoom(
        name: String,
        members: List<RoomMemberInput>,
    ) {
        val cleanName = name.trim()
        val validationError = validateRoomMembers(members)
        if (cleanName.isEmpty() || validationError != null) {
            working.update {
                it.copy(
                    statusNotice = validationError ?: "Room name cannot be empty",
                    isErrorNotice = true,
                )
            }
            return
        }
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            working.update { it.copy(isMutatingRoom = true, statusNotice = null) }
            try {
                val roomId = "room_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                val created = gatewaySessionEngine.sendRpc<GroupsCreateParams, GroupsCreateResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_CREATE,
                    params = GroupsCreateParams(
                        roomId = roomId,
                        name = cleanName,
                        members = members,
                        profile = activeProfileSlug(machine),
                    ),
                )
                working.update { state ->
                    state.copy(
                        isMutatingRoom = false,
                        rooms = listOf(created.room) + state.rooms.filterNot { it.roomId == created.room.roomId },
                        statusNotice = "Created room '${created.room.name}'",
                        isErrorNotice = false,
                    )
                }
                openRoom(created.room.roomId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isMutatingRoom = false,
                        statusNotice = err.message ?: "Failed to create room",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun openRoom(roomId: String) {
        if (roomId.isBlank()) return
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update {
                it.copy(
                    isLoadingRooms = true,
                    activeRoom = it.rooms.firstOrNull { r -> r.roomId == roomId } ?: RoomDescriptor(roomId = roomId),
                    activeRoomEvents = emptyList(),
                    activeRoomCursor = 0L,
                    activeRoomDriverStatus = null,
                    activeRoomContext = null,
                )
            }
            try {
                val stateRes = gatewaySessionEngine.sendRpc<GroupsStateParams, GroupsStateResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_STATE,
                    params = GroupsStateParams(roomId = roomId, profile = profile),
                )
                val logRes = gatewaySessionEngine.sendRpc<GroupsLogParams, GroupsLogResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_LOG,
                    params = GroupsLogParams(roomId = roomId, sinceSeq = 0L, limit = 200, profile = profile),
                )
                working.update { state ->
                    if (state.activeRoom?.roomId != roomId) return@update state
                    state.copy(
                        isLoadingRooms = false,
                        activeRoom = stateRes.room,
                        activeRoomDriverStatus = stateRes.driverStatus,
                        activeRoomContext = stateRes.context,
                        activeRoomEvents = logRes.events,
                        activeRoomCursor = maxOf(logRes.cursor, logRes.latestSeq),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isLoadingRooms = false,
                        statusNotice = err.message ?: "Unable to open room",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun closeRoom() {
        working.update {
            it.copy(
                activeRoom = null,
                activeRoomDriverStatus = null,
                activeRoomContext = null,
                activeRoomEvents = emptyList(),
                activeRoomCursor = 0L,
                roomDraftText = "",
            )
        }
    }

    fun onRoomDraftChanged(nextDraft: String) {
        working.update { it.copy(roomDraftText = nextDraft) }
    }

    fun refreshActiveRoomIncremental() {
        val roomId = working.value.activeRoom?.roomId?.takeIf { it.isNotBlank() } ?: return
        val cursor = working.value.activeRoomCursor
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            runCatching {
                val stateRes = gatewaySessionEngine.sendRpc<GroupsStateParams, GroupsStateResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_STATE,
                    params = GroupsStateParams(roomId = roomId, profile = profile),
                )
                val logRes = gatewaySessionEngine.sendRpc<GroupsLogParams, GroupsLogResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_LOG,
                    params = GroupsLogParams(roomId = roomId, sinceSeq = cursor, limit = 200, profile = profile),
                )
                working.update { state ->
                    if (state.activeRoom?.roomId != roomId) return@update state
                    val merged = mergeRoomEvents(state.activeRoomEvents, logRes.events)
                    state.copy(
                        activeRoom = stateRes.room,
                        activeRoomDriverStatus = stateRes.driverStatus,
                        activeRoomContext = stateRes.context,
                        activeRoomEvents = merged,
                        activeRoomCursor = maxOf(state.activeRoomCursor, logRes.cursor, logRes.latestSeq),
                    )
                }
            }
        }
    }

    fun sendRoomMessage(textOverride: String? = null) {
        val state = working.value
        val roomId = state.activeRoom?.roomId?.takeIf { it.isNotBlank() } ?: return
        val text = (textOverride ?: state.roomDraftText).trim()
        if (text.isEmpty()) return
        val threadId = state.activeRoomThreadId.ifBlank { "main" }

        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            if (textOverride == null) {
                working.update { it.copy(roomDraftText = "", isSendingRoomMessage = true) }
            } else {
                working.update { it.copy(isSendingRoomMessage = true) }
            }
            try {
                val res = gatewaySessionEngine.sendRpc<GroupsSendParams, GroupsSendResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_SEND,
                    params = GroupsSendParams(
                        roomId = roomId,
                        eventId = UUID.randomUUID().toString(),
                        payload = GroupsSendPayload(
                            text = text,
                            threadId = threadId,
                        ),
                        profile = activeProfileSlug(machine),
                    ),
                )
                working.update { cur ->
                    if (cur.activeRoom?.roomId != roomId) return@update cur
                    val merged = mergeRoomEvents(cur.activeRoomEvents, listOf(res.event))
                    cur.copy(
                        isSendingRoomMessage = false,
                        activeRoomEvents = merged,
                        activeRoomCursor = maxOf(cur.activeRoomCursor, res.event.seq),
                    )
                }
                refreshActiveRoomIncremental()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update { cur ->
                    cur.copy(
                        isSendingRoomMessage = false,
                        roomDraftText = if (textOverride == null && cur.roomDraftText.isBlank()) text else cur.roomDraftText,
                        statusNotice = err.message ?: "Failed to send room message",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun updateActiveRoomMembers(members: List<RoomMemberInput>) {
        val room = working.value.activeRoom ?: return
        val validationError = validateRoomMembers(members)
        if (validationError != null) {
            working.update { it.copy(statusNotice = validationError, isErrorNotice = true) }
            return
        }
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            working.update { it.copy(isMutatingRoom = true) }
            try {
                val res = gatewaySessionEngine.sendRpc<GroupsMembersUpdateParams, GroupsCreateResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_MEMBERS_UPDATE,
                    params = GroupsMembersUpdateParams(
                        roomId = room.roomId,
                        eventId = UUID.randomUUID().toString(),
                        expectedRevision = room.revision,
                        members = members,
                        profile = activeProfileSlug(machine),
                    ),
                )
                working.update { cur ->
                    cur.copy(
                        isMutatingRoom = false,
                        activeRoom = res.room,
                        rooms = cur.rooms.map { if (it.roomId == res.room.roomId) res.room else it },
                        statusNotice = "Updated room members (${res.room.members.size})",
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isMutatingRoom = false,
                        statusNotice = err.message ?: "Failed to update room members",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun updateActiveRoomContext(
        purpose: String,
        notes: String,
        routing: String,
        leadMemberId: String? = null,
    ) {
        val room = working.value.activeRoom ?: return
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            working.update { it.copy(isMutatingRoom = true) }
            try {
                val res = gatewaySessionEngine.sendRpc<GroupsContextParams, GroupsContextResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_CONTEXT,
                    params = GroupsContextParams(
                        roomId = room.roomId,
                        eventId = UUID.randomUUID().toString(),
                        purpose = purpose.trim(),
                        notes = notes.trim(),
                        routing = routing,
                        leadMemberId = leadMemberId?.takeIf { it.isNotBlank() },
                        profile = activeProfileSlug(machine),
                    ),
                )
                working.update { cur ->
                    cur.copy(
                        isMutatingRoom = false,
                        activeRoomContext = res.context,
                        statusNotice = "Updated room routing (${res.context.routing})",
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isMutatingRoom = false,
                        statusNotice = err.message ?: "Failed to update room context",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun stopActiveRoom() {
        val room = working.value.activeRoom ?: return
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            runCatching {
                gatewaySessionEngine.sendRpc<GroupsStopParams, GroupsStopResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_STOP,
                    params = GroupsStopParams(
                        roomId = room.roomId,
                        cancelId = UUID.randomUUID().toString(),
                        profile = activeProfileSlug(machine),
                    ),
                )
                refreshActiveRoomIncremental()
            }.onFailure { err ->
                working.update {
                    it.copy(
                        statusNotice = err.message ?: "Failed to stop room",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun continueRoomDiscussion(discussionEventId: String) {
        val room = working.value.activeRoom ?: return
        if (discussionEventId.isBlank()) return
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            runCatching {
                gatewaySessionEngine.sendRpc<GroupsContinueParams, JsonElement>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_CONTINUE,
                    params = GroupsContinueParams(
                        roomId = room.roomId,
                        discussionEventId = discussionEventId,
                        profile = activeProfileSlug(machine),
                    ),
                )
                refreshActiveRoomIncremental()
            }.onFailure { err ->
                working.update {
                    it.copy(
                        statusNotice = err.message ?: "Failed to continue discussion",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun approveRoomAction(
        action: RoomPendingAction,
        allow: Boolean,
    ) {
        val room = working.value.activeRoom ?: return
        val reqId = action.requestId?.takeIf { it.isNotBlank() } ?: return
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            try {
                gatewaySessionEngine.sendRpc<GroupsApproveParams, GroupsApproveResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_APPROVE,
                    params = GroupsApproveParams(
                        roomId = room.roomId,
                        memberId = action.memberId,
                        taskId = action.taskId,
                        executionGeneration = action.executionGeneration.coerceAtLeast(1L),
                        choice = if (allow) "once" else "deny",
                        requestId = reqId,
                        profile = activeProfileSlug(machine),
                    ),
                )
                refreshActiveRoomIncremental()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        statusNotice = err.message ?: "Failed to respond to room approval",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun retryRoomAction(action: RoomPendingAction) {
        val room = working.value.activeRoom ?: return
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            runCatching {
                gatewaySessionEngine.sendRpc<GroupsRetryParams, JsonElement>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_RETRY,
                    params = GroupsRetryParams(
                        roomId = room.roomId,
                        taskId = action.taskId,
                        memberId = action.memberId,
                        executionGeneration = action.executionGeneration.coerceAtLeast(1L),
                        profile = activeProfileSlug(machine),
                    ),
                )
                refreshActiveRoomIncremental()
            }.onFailure { err ->
                working.update {
                    it.copy(statusNotice = err.message ?: "Retry failed", isErrorNotice = true)
                }
            }
        }
    }

    fun discardRoomAction(action: RoomPendingAction) {
        val room = working.value.activeRoom ?: return
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            runCatching {
                gatewaySessionEngine.sendRpc<GroupsDiscardParams, JsonElement>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_DISCARD,
                    params = GroupsDiscardParams(
                        roomId = room.roomId,
                        memberId = action.memberId,
                        taskId = action.taskId,
                        executionGeneration = action.executionGeneration.coerceAtLeast(1L),
                        profile = activeProfileSlug(machine),
                    ),
                )
                refreshActiveRoomIncremental()
            }.onFailure { err ->
                working.update {
                    it.copy(statusNotice = err.message ?: "Discard failed", isErrorNotice = true)
                }
            }
        }
    }

    fun disbandRoom(roomId: String) {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            working.update { it.copy(isMutatingRoom = true) }
            try {
                gatewaySessionEngine.sendRpc<GroupsDisbandParams, JsonElement>(
                    machineId = machine.machineId,
                    method = GatewayMethods.GROUPS_DISBAND,
                    params = GroupsDisbandParams(
                        roomId = roomId,
                        cancelId = UUID.randomUUID().toString(),
                        profile = activeProfileSlug(machine),
                    ),
                )
                working.update { cur ->
                    cur.copy(
                        isMutatingRoom = false,
                        rooms = cur.rooms.filterNot { it.roomId == roomId },
                        activeRoom = if (cur.activeRoom?.roomId == roomId) null else cur.activeRoom,
                        statusNotice = "Room disbanded",
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isMutatingRoom = false,
                        statusNotice = err.message ?: "Failed to disband room",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    // ── Pillar 3: Model & Routing Studio + Live Quota Rings ──────────────────────────────────────

    fun refreshModelRouting(forceModelRefresh: Boolean = false) {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update { it.copy(isLoadingModels = true) }
            try {
                coroutineScope {
                    val optionsDeferred = async {
                        runCatching {
                            if (gatewaySessionEngine.connectionState.value is ConnectionStatus.Connected) {
                                gatewaySessionEngine.sendRpc<ModelOptionsParams, ModelOptionsResult>(
                                    machineId = machine.machineId,
                                    method = GatewayMethods.MODEL_OPTIONS,
                                    params = ModelOptionsParams(
                                        profile = profile,
                                        refresh = if (forceModelRefresh) true else null,
                                    ),
                                )
                            } else {
                                restClient.getModelOptions(machine, profile, refresh = forceModelRefresh)
                            }
                        }.getOrElse {
                            runCatching { restClient.getModelOptions(machine, profile, refresh = forceModelRefresh) }.getOrNull()
                        }
                    }
                    val infoDeferred = async {
                        runCatching { restClient.getModelInfo(machine, profile) }.getOrNull()
                    }
                    val auxDeferred = async {
                        runCatching { restClient.getAuxiliaryModels(machine, profile) }.getOrNull()
                    }
                    val moaDeferred = async {
                        runCatching { restClient.getMoaConfig(machine, profile) }.getOrNull()
                    }
                    val poolDeferred = async {
                        runCatching { restClient.getCredentialPool(machine, profile) }.getOrNull()
                    }
                    val configDeferred = async {
                        runCatching { restClient.getGatewayConfig(machine, profile) }.getOrNull()
                    }
                    val usageBarsDeferred = async {
                        runCatching {
                            gatewaySessionEngine.sendRpc<UsageBarsParams, UsageBarsResult>(
                                machineId = machine.machineId,
                                method = GatewayMethods.USAGE_BARS,
                                params = UsageBarsParams(profile = profile),
                            )
                        }.getOrNull()
                    }

                    val options = optionsDeferred.await()
                    val info = infoDeferred.await()
                    val aux = auxDeferred.await()
                    val moa = moaDeferred.await()
                    val pool = poolDeferred.await()
                    val config = configDeferred.await()
                    val usageBars = usageBarsDeferred.await()

                    val sortedProviders = options?.providers.orEmpty()
                        .sortedWith(
                            compareByDescending<ModelOptionProvider> { it.isCurrent == true }
                                .thenByDescending { it.authenticated == true }
                                .thenBy { it.name.lowercase() },
                        )
                    val fallbacks = parseFallbackProviders(config)
                    val rings = buildQuotaRings(usageBars, sortedProviders)

                    working.update { state ->
                        state.copy(
                            isLoadingModels = false,
                            modelProviders = sortedProviders,
                            activeModelId = options?.model?.takeIf { it.isNotBlank() }
                                ?: info?.model?.takeIf { it.isNotBlank() }
                                ?: state.activeModelId,
                            activeProviderSlug = options?.provider?.takeIf { it.isNotBlank() }
                                ?: info?.provider?.takeIf { it.isNotBlank() }
                                ?: state.activeProviderSlug,
                            modelInfo = info,
                            auxiliaryTasks = aux?.tasks.orEmpty(),
                            moaConfig = moa,
                            fallbackProviders = fallbacks,
                            credentialPool = pool?.providers.orEmpty(),
                            usageBars = usageBars,
                            quotaRings = rings,
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isLoadingModels = false,
                        statusNotice = err.message ?: "Unable to load model routing studio",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun assignModel(
        scope: String,
        provider: String,
        model: String,
        task: String = "",
        confirmExpensive: Boolean = false,
    ) {
        val cleanProvider = provider.trim()
        val cleanModel = model.trim()
        if (cleanProvider.isEmpty() || cleanModel.isEmpty()) return
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update { it.copy(isSavingModels = true, pendingModelConfirm = null) }
            try {
                val res = restClient.setModelAssignment(
                    machine = machine,
                    profile = profile,
                    request = ModelSetRequest(
                        scope = scope,
                        provider = cleanProvider,
                        model = cleanModel,
                        task = task,
                        confirmExpensiveModel = confirmExpensive,
                        profile = profile,
                    ),
                )
                if (res.confirmRequired == true) {
                    working.update {
                        it.copy(
                            isSavingModels = false,
                            pendingModelConfirm = PendingRoutingModelConfirm(
                                scope = scope,
                                provider = cleanProvider,
                                model = cleanModel,
                                task = task,
                                message = res.confirmMessage ?: "Confirm switching to $cleanModel?",
                            ),
                        )
                    }
                    return@launch
                }
                refreshModelRouting(forceModelRefresh = false)
                if (scope == "main") {
                    refreshProfiles()
                }
                working.update {
                    it.copy(
                        isSavingModels = false,
                        statusNotice = if (scope == "main") {
                            "Profile default model set to $cleanModel"
                        } else {
                            "Updated auxiliary model for ${task.ifBlank { "all tasks" }}"
                        },
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isSavingModels = false,
                        statusNotice = err.message ?: "Failed to assign model",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun confirmPendingModelAssignment() {
        val pending = working.value.pendingModelConfirm ?: return
        assignModel(
            scope = pending.scope,
            provider = pending.provider,
            model = pending.model,
            task = pending.task,
            confirmExpensive = true,
        )
    }

    fun dismissPendingModelAssignment() {
        working.update { it.copy(pendingModelConfirm = null) }
    }

    fun saveMoaConfig(
        enabled: Boolean,
        referenceModels: List<MoaModelSlot>,
        aggregator: MoaModelSlot,
        degradedPolicy: String = "loud",
    ) {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            val current = working.value.moaConfig
            working.update { it.copy(isSavingModels = true) }
            try {
                val updated = restClient.updateMoaConfig(
                    machine = machine,
                    profile = profile,
                    request = MoaConfigUpdateRequest(
                        defaultPreset = current?.defaultPreset ?: "default",
                        activePreset = current?.activePreset.orEmpty(),
                        referenceModels = referenceModels,
                        aggregator = aggregator,
                        degradedReferencePolicy = degradedPolicy,
                        enabled = enabled,
                        profile = profile,
                    ),
                )
                working.update {
                    it.copy(
                        isSavingModels = false,
                        moaConfig = updated,
                        statusNotice = if (updated.enabled) "Saved Mixture-of-Agents routing" else "Disabled MoA routing",
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isSavingModels = false,
                        statusNotice = err.message ?: "Failed to save MoA configuration",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun saveFallbackProviders(entries: List<FallbackProviderEntry>) {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update { it.copy(isSavingModels = true) }
            try {
                val serialized = JsonArray(
                    entries.map { entry ->
                        JsonObject(
                            mapOf(
                                "provider" to JsonPrimitive(entry.provider.trim()),
                                "model" to JsonPrimitive(entry.model.trim()),
                            ),
                        )
                    },
                )
                restClient.updateGatewayConfig(
                    machine = machine,
                    profile = profile,
                    partialConfig = JsonObject(mapOf("fallback_providers" to serialized)),
                )
                working.update {
                    it.copy(
                        isSavingModels = false,
                        fallbackProviders = entries,
                        statusNotice = "Updated fallback routing (${entries.size})",
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isSavingModels = false,
                        statusNotice = err.message ?: "Failed to update fallback providers",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun addCredentialPoolKey(
        provider: String,
        apiKey: String,
        label: String? = null,
    ) {
        val cleanProvider = provider.trim()
        val cleanKey = apiKey.trim()
        if (cleanProvider.isEmpty() || cleanKey.isEmpty()) return
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update { it.copy(isSavingModels = true) }
            try {
                restClient.addCredentialPoolEntry(
                    machine = machine,
                    profile = profile,
                    request = CredentialPoolAddRequest(
                        provider = cleanProvider,
                        apiKey = cleanKey,
                        label = label?.trim()?.takeIf { it.isNotEmpty() },
                    ),
                )
                val refreshed = restClient.getCredentialPool(machine, profile)
                working.update {
                    it.copy(
                        isSavingModels = false,
                        credentialPool = refreshed.providers,
                        statusNotice = "Added credential to $cleanProvider pool",
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isSavingModels = false,
                        statusNotice = err.message ?: "Failed to add credential",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun deleteCredentialPoolKey(
        provider: String,
        index: Int,
    ) {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update { it.copy(isSavingModels = true) }
            try {
                restClient.deleteCredentialPoolEntry(machine, profile, provider, index)
                val refreshed = restClient.getCredentialPool(machine, profile)
                working.update {
                    it.copy(
                        isSavingModels = false,
                        credentialPool = refreshed.providers,
                        statusNotice = "Removed credential #$index from $provider",
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isSavingModels = false,
                        statusNotice = err.message ?: "Failed to remove credential",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    // ── Pillar 4: Skills Hub, Toolsets, Plugins & MCP + OAuth Manager ────────────────────────────

    private fun refreshCapabilitiesSubTab(subTab: CapabilitiesSubTab) {
        when (subTab) {
            CapabilitiesSubTab.SKILLS -> refreshSkills()
            CapabilitiesSubTab.TOOLSETS -> refreshToolsets()
            CapabilitiesSubTab.PLUGINS -> refreshPlugins()
            CapabilitiesSubTab.MCP -> refreshMcpServers()
        }
    }

    fun refreshSkills() {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update { it.copy(isLoadingSkills = true) }
            try {
                coroutineScope {
                    val installedDef = async {
                        runCatching { restClient.listInstalledSkills(machine, profile) }.getOrDefault(emptyList())
                    }
                    val officialDef = async {
                        runCatching { restClient.getSkillHubOfficial(machine, profile).skills }.getOrDefault(emptyList())
                    }
                    val updatesDef = async {
                        runCatching { restClient.getSkillHubUpdates(machine, profile).updates }.getOrDefault(emptyList())
                    }
                    working.update {
                        it.copy(
                            isLoadingSkills = false,
                            installedSkills = installedDef.await(),
                            featuredHubSkills = officialDef.await(),
                            availableSkillUpdates = updatesDef.await(),
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isLoadingSkills = false,
                        statusNotice = err.message ?: "Unable to load skills",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun onSkillHubSearchQueryChanged(query: String) {
        working.update { it.copy(skillHubSearchQuery = query) }
        if (query.trim().isEmpty()) {
            working.update { it.copy(skillHubSearchResults = emptyList(), isSearchingSkillHub = false) }
        }
    }

    fun executeSkillHubSearch() {
        val query = working.value.skillHubSearchQuery.trim()
        if (query.isEmpty()) {
            working.update { it.copy(skillHubSearchResults = emptyList(), isSearchingSkillHub = false) }
            return
        }
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update { it.copy(isSearchingSkillHub = true) }
            try {
                val res = restClient.searchSkillHub(machine, profile, query = query, limit = 25)
                working.update {
                    it.copy(
                        isSearchingSkillHub = false,
                        skillHubSearchResults = res.results,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isSearchingSkillHub = false,
                        statusNotice = err.message ?: "Skill search failed",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun toggleSkill(skillName: String, enabled: Boolean) {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update { state ->
                state.copy(
                    installedSkills = state.installedSkills.map {
                        if (it.name == skillName) it.copy(enabled = enabled) else it
                    },
                )
            }
            runCatching {
                restClient.toggleSkill(machine, profile, skillName, enabled)
            }.onFailure { err ->
                refreshSkills()
                working.update {
                    it.copy(
                        statusNotice = err.message ?: "Failed to toggle skill",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun lockSkill(skillName: String, locked: Boolean) {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            runCatching {
                restClient.lockSkill(machine, profile, skillName, locked)
                working.update { state ->
                    state.copy(
                        installedSkills = state.installedSkills.map {
                            if (it.name == skillName) it.copy(locked = locked) else it
                        },
                    )
                }
            }.onFailure { err ->
                working.update {
                    it.copy(statusNotice = err.message ?: "Failed to lock skill", isErrorNotice = true)
                }
            }
        }
    }

    fun openSkillEditor(skillName: String) {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update {
                it.copy(
                    skillEditor = SkillEditorState(
                        skillName = skillName,
                        isNew = false,
                        isLoading = true,
                    ),
                )
            }
            try {
                val res = restClient.getSkillContent(machine, profile, skillName)
                working.update { state ->
                    if (state.skillEditor?.skillName != skillName) return@update state
                    state.copy(
                        skillEditor = state.skillEditor.copy(
                            content = res.content,
                            isLoading = false,
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        skillEditor = null,
                        statusNotice = err.message ?: "Unable to read SKILL.md",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun openNewSkillEditor() {
        working.update {
            it.copy(
                skillEditor = SkillEditorState(
                    skillName = "",
                    content = "---\nname: my-skill\ndescription: Short description\n---\n\n# Instructions\n",
                    isNew = true,
                    isLoading = false,
                ),
            )
        }
    }

    fun onSkillEditorChanged(
        name: String? = null,
        content: String? = null,
        category: String? = null,
    ) {
        working.update { state ->
            val ed = state.skillEditor ?: return@update state
            state.copy(
                skillEditor = ed.copy(
                    skillName = name ?: ed.skillName,
                    content = content ?: ed.content,
                    category = category ?: ed.category,
                ),
            )
        }
    }

    fun saveSkillEditor() {
        val editor = working.value.skillEditor ?: return
        val cleanName = editor.skillName.trim()
        if (cleanName.isEmpty()) return
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update { it.copy(skillEditor = editor.copy(isSaving = true)) }
            try {
                if (editor.isNew) {
                    restClient.createSkill(
                        machine = machine,
                        profile = profile,
                        name = cleanName,
                        content = editor.content,
                        category = editor.category.trim().takeIf { it.isNotEmpty() },
                    )
                } else {
                    restClient.updateSkillContent(
                        machine = machine,
                        profile = profile,
                        name = cleanName,
                        content = editor.content,
                    )
                }
                refreshSkills()
                working.update {
                    it.copy(
                        skillEditor = null,
                        statusNotice = "Saved SKILL.md for $cleanName",
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        skillEditor = editor.copy(isSaving = false),
                        statusNotice = err.message ?: "Failed to save skill",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun dismissSkillEditor() {
        working.update { it.copy(skillEditor = null) }
    }

    fun installHubSkill(identifier: String) {
        if (identifier.isBlank()) return
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            try {
                val started = restClient.installHubSkill(machine, profile, identifier)
                pollBackgroundAction(machine, started.name, "Installing $identifier") {
                    refreshSkills()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(statusNotice = err.message ?: "Skill install failed", isErrorNotice = true)
                }
            }
        }
    }

    fun uninstallSkill(skillName: String) {
        if (skillName.isBlank()) return
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            try {
                val started = restClient.uninstallHubSkill(machine, profile, skillName)
                pollBackgroundAction(machine, started.name, "Removing $skillName") {
                    refreshSkills()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(statusNotice = err.message ?: "Skill uninstall failed", isErrorNotice = true)
                }
            }
        }
    }

    fun updateAllHubSkills() {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            try {
                val started = restClient.updateHubSkills(machine, profile)
                pollBackgroundAction(machine, started.name.ifBlank { "skills-update" }, "Updating skills") {
                    refreshSkills()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(statusNotice = err.message ?: "Skill update failed", isErrorNotice = true)
                }
            }
        }
    }

    private fun pollBackgroundAction(
        machine: MachineEntity,
        actionName: String,
        label: String,
        onComplete: () -> Unit,
    ) {
        bgActionPollJob?.cancel()
        bgActionPollJob = viewModelScope.launch {
            working.update { it.copy(activeBackgroundActionLabel = label) }
            try {
                repeat(20) {
                    val status = runCatching {
                        restClient.getBackgroundActionStatus(machine, actionName)
                    }.getOrNull()
                    if (status == null || !status.running) {
                        val exitCode = status?.exitCode
                        val failed = exitCode != null && exitCode != 0
                        working.update {
                            it.copy(
                                activeBackgroundActionLabel = null,
                                statusNotice = if (failed) {
                                    "$label failed (exit $exitCode)"
                                } else {
                                    "$label complete"
                                },
                                isErrorNotice = failed,
                            )
                        }
                        onComplete()
                        return@launch
                    }
                    delay(1_000L)
                }
                working.update { it.copy(activeBackgroundActionLabel = null) }
                onComplete()
            } catch (cancelled: CancellationException) {
                throw cancelled
            }
        }
    }

    fun refreshToolsets() {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update { it.copy(isLoadingToolsets = true) }
            try {
                val items = restClient.listToolsets(machine, profile)
                working.update {
                    it.copy(
                        isLoadingToolsets = false,
                        toolsets = items,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isLoadingToolsets = false,
                        statusNotice = err.message ?: "Unable to load toolsets",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun toggleToolset(toolsetName: String, enabled: Boolean) {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update { state ->
                state.copy(
                    toolsets = state.toolsets.map {
                        if (it.name == toolsetName) it.copy(enabled = enabled) else it
                    },
                )
            }
            runCatching {
                restClient.toggleToolset(machine, profile, toolsetName, enabled)
            }.onFailure { err ->
                refreshToolsets()
                working.update {
                    it.copy(
                        statusNotice = err.message ?: "Failed to toggle toolset",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun refreshPlugins() {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update { it.copy(isLoadingPlugins = true) }
            try {
                val plugins = runCatching {
                    gatewaySessionEngine.sendRpc<PluginsManageParams, PluginsManageResult>(
                        machineId = machine.machineId,
                        method = GatewayMethods.PLUGINS_MANAGE,
                        params = PluginsManageParams(profile = profile, action = "list"),
                    ).plugins
                }.getOrElse {
                    restClient.getPluginsHub(machine, profile).plugins
                }
                working.update {
                    it.copy(
                        isLoadingPlugins = false,
                        plugins = plugins,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isLoadingPlugins = false,
                        statusNotice = err.message ?: "Unable to load plugins",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun togglePlugin(plugin: AgentPluginHubItem, enabled: Boolean) {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update { state ->
                state.copy(
                    plugins = state.plugins.map {
                        if (it.name == plugin.name) {
                            it.copy(
                                enabled = enabled,
                                runtimeStatus = if (enabled) "enabled" else "disabled",
                            )
                        } else {
                            it
                        }
                    },
                )
            }
            try {
                runCatching {
                    gatewaySessionEngine.sendRpc<PluginsManageParams, PluginsManageResult>(
                        machineId = machine.machineId,
                        method = GatewayMethods.PLUGINS_MANAGE,
                        params = PluginsManageParams(
                            profile = profile,
                            action = "toggle",
                            name = plugin.name,
                            key = plugin.key.takeIf { it.isNotBlank() },
                            enable = enabled,
                        ),
                    )
                }.getOrElse {
                    restClient.setAgentPluginEnabledRest(machine, plugin.name, enabled)
                }
                working.update {
                    it.copy(
                        statusNotice = "${if (enabled) "Enabled" else "Disabled"} plugin ${plugin.name}",
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                refreshPlugins()
                working.update {
                    it.copy(
                        statusNotice = err.message ?: "Failed to update plugin",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun refreshMcpServers() {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update { it.copy(isLoadingMcp = true) }
            try {
                coroutineScope {
                    val configsDef = async {
                        restClient.listMcpServers(machine, profile).servers
                    }
                    val statusDef = async {
                        runCatching {
                            gatewaySessionEngine.sendRpc<McpServersStatusParams, McpServersStatusResult>(
                                machineId = machine.machineId,
                                method = GatewayMethods.MCP_SERVERS_STATUS,
                                params = McpServersStatusParams(profile = profile),
                            ).servers
                        }.getOrDefault(emptyList())
                    }
                    val configs = configsDef.await()
                    val statusesByName = statusDef.await().associateBy { it.name }
                    val existingByName = working.value.mcpServers.associateBy { it.name }
                    val merged = configs.map { cfg ->
                        val prev = existingByName[cfg.name]
                        MergedMcpServerEntry(
                            config = cfg,
                            liveStatus = statusesByName[cfg.name],
                            lastTestTools = prev?.lastTestTools,
                            lastTestError = prev?.lastTestError,
                        )
                    }
                    working.update {
                        it.copy(
                            isLoadingMcp = false,
                            mcpServers = merged,
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isLoadingMcp = false,
                        statusNotice = err.message ?: "Unable to load MCP servers",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun addMcpServer(
        name: String,
        isHttp: Boolean,
        urlOrCommand: String,
        argsText: String = "",
        authMode: String = "none",
        bearerToken: String = "",
    ) {
        val cleanName = name.trim()
        val cleanTarget = urlOrCommand.trim()
        if (cleanName.isEmpty() || cleanTarget.isEmpty()) return
        val parsedArgs = argsText.trim()
            .takeIf { it.isNotEmpty() }
            ?.split(Regex("\\s+"))
            ?.filter { it.isNotBlank() }

        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            try {
                restClient.createMcpServer(
                    machine = machine,
                    profile = profile,
                    request = McpServerCreateRequest(
                        name = cleanName,
                        url = if (isHttp) cleanTarget else null,
                        command = if (!isHttp) cleanTarget else null,
                        args = if (!isHttp) parsedArgs else null,
                        auth = if (isHttp) authMode else null,
                        bearerToken = if (isHttp && authMode == "header") {
                            bearerToken.trim().takeIf { it.isNotEmpty() }
                        } else {
                            null
                        },
                        profile = profile,
                    ),
                )
                refreshMcpServers()
                working.update {
                    it.copy(
                        statusNotice = "Added MCP server '$cleanName'",
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        statusNotice = err.message ?: "Failed to add MCP server",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun toggleMcpServer(serverName: String, enabled: Boolean) {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update { state ->
                state.copy(
                    mcpServers = state.mcpServers.map { entry ->
                        if (entry.name == serverName) {
                            entry.copy(config = entry.config.copy(enabled = enabled))
                        } else {
                            entry
                        }
                    },
                )
            }
            runCatching {
                restClient.toggleMcpServer(machine, profile, serverName, enabled)
            }.onFailure { err ->
                refreshMcpServers()
                working.update {
                    it.copy(
                        statusNotice = err.message ?: "Failed to toggle MCP server",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun deleteMcpServer(serverName: String) {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            try {
                restClient.deleteMcpServer(machine, profile, serverName)
                working.update { state ->
                    state.copy(
                        mcpServers = state.mcpServers.filterNot { it.name == serverName },
                        statusNotice = "Removed MCP server '$serverName'",
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        statusNotice = err.message ?: "Failed to delete MCP server",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun testMcpServer(serverName: String) {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            working.update { state ->
                state.copy(
                    mcpServers = state.mcpServers.map {
                        if (it.name == serverName) it.copy(isTesting = true, lastTestError = null) else it
                    },
                )
            }
            try {
                val res = restClient.testMcpServer(machine, profile, serverName, refresh = true)
                working.update { state ->
                    state.copy(
                        mcpServers = state.mcpServers.map {
                            if (it.name == serverName) {
                                it.copy(
                                    isTesting = false,
                                    lastTestTools = if (res.ok) res.tools else null,
                                    lastTestError = if (!res.ok) res.error ?: "Connection failed" else null,
                                )
                            } else {
                                it
                            }
                        },
                        statusNotice = if (res.ok) {
                            "$serverName ready (${res.tools.size} tools)"
                        } else {
                            "$serverName test failed: ${res.error ?: "unreachable"}"
                        },
                        isErrorNotice = !res.ok,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update { state ->
                    state.copy(
                        mcpServers = state.mcpServers.map {
                            if (it.name == serverName) {
                                it.copy(isTesting = false, lastTestError = err.message)
                            } else {
                                it
                            }
                        },
                        statusNotice = err.message ?: "MCP test failed",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun reloadMcpServers() {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            working.update { it.copy(isReloadingMcp = true) }
            try {
                val res = gatewaySessionEngine.sendRpc<ReloadMcpParams, ReloadMcpResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.RELOAD_MCP,
                    params = ReloadMcpParams(confirm = true),
                )
                refreshMcpServers()
                working.update {
                    it.copy(
                        isReloadingMcp = false,
                        statusNotice = res.message?.takeIf { m -> m.isNotBlank() } ?: "MCP servers reloaded",
                        isErrorNotice = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        isReloadingMcp = false,
                        statusNotice = err.message ?: "Failed to reload MCP",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    fun startMcpOAuth(
        serverName: String,
        onLaunchAuthUrl: (String) -> Unit,
    ) {
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            val profile = activeProfileSlug(machine)
            try {
                val snapshot = restClient.startMcpOAuthFlow(machine, profile, serverName)
                working.update { it.copy(activeMcpOAuthFlow = snapshot) }
                val authUrl = snapshot.authorizationUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                if (authUrl != null) {
                    onLaunchAuthUrl(authUrl)
                }
                if (snapshot.flowId.isNotBlank()) {
                    startMcpOAuthPolling(machine, profile, snapshot.flowId)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                working.update {
                    it.copy(
                        statusNotice = err.message ?: "Unable to start MCP OAuth",
                        isErrorNotice = true,
                    )
                }
            }
        }
    }

    private fun startMcpOAuthPolling(
        machine: MachineEntity,
        profile: String?,
        flowId: String,
    ) {
        mcpOAuthPollJob?.cancel()
        mcpOAuthPollJob = viewModelScope.launch {
            repeat(45) {
                delay(2_000L)
                val poll = runCatching {
                    restClient.pollMcpOAuthFlow(machine, profile, flowId)
                }.getOrNull() ?: return@repeat
                working.update { it.copy(activeMcpOAuthFlow = poll) }
                val normalizedStatus = poll.status.lowercase()
                if (normalizedStatus in setOf("complete", "completed", "approved", "authorized", "success")) {
                    working.update {
                        it.copy(
                            activeMcpOAuthFlow = null,
                            statusNotice = "Authorized MCP server '${poll.serverName}'",
                            isErrorNotice = false,
                        )
                    }
                    refreshMcpServers()
                    return@launch
                }
                if (normalizedStatus in setOf("error", "failed", "expired", "cancelled")) {
                    working.update {
                        it.copy(
                            activeMcpOAuthFlow = null,
                            statusNotice = poll.error ?: "MCP OAuth ${poll.status}",
                            isErrorNotice = true,
                        )
                    }
                    return@launch
                }
            }
        }
    }

    fun cancelMcpOAuth() {
        val flow = working.value.activeMcpOAuthFlow ?: return
        mcpOAuthPollJob?.cancel()
        working.update { it.copy(activeMcpOAuthFlow = null) }
        viewModelScope.launch {
            val machine = resolveMachine() ?: return@launch
            runCatching {
                restClient.cancelMcpOAuthFlow(machine, activeProfileSlug(machine), flow.flowId)
            }
        }
    }

    // ── Pure Helpers ─────────────────────────────────────────────────────────────────────────────

    private suspend fun resolveMachine(): MachineEntity? =
        currentMachine ?: machineDao.getPrimaryMachine().also { currentMachine = it }

    private fun activeProfileSlug(machine: MachineEntity): String =
        machine.activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }

    companion object {
        const val MIN_ROOM_MEMBERS: Int = 2
        const val MAX_ROOM_MEMBERS: Int = 6

        fun validateRoomMembers(members: List<RoomMemberInput>): String? {
            if (members.size < MIN_ROOM_MEMBERS || members.size > MAX_ROOM_MEMBERS) {
                return "Group rooms require $MIN_ROOM_MEMBERS to $MAX_ROOM_MEMBERS agents."
            }
            val seenHandles = HashSet<String>()
            for (member in members) {
                val cleanHandle = member.handle.trim().removePrefix("@").lowercase()
                if (cleanHandle.isEmpty()) {
                    return "Every member needs a handle."
                }
                if (cleanHandle == "all" || cleanHandle == "everyone") {
                    return "Handles cannot be @all or @everyone."
                }
                if (!seenHandles.add(cleanHandle)) {
                    return "Duplicate handle @$cleanHandle."
                }
            }
            return null
        }

        fun mergeRoomEvents(
            existing: List<RoomEvent>,
            incoming: List<RoomEvent>,
        ): List<RoomEvent> {
            if (incoming.isEmpty()) return existing
            val byKey = LinkedHashMap<String, RoomEvent>(existing.size + incoming.size)
            for (evt in existing) {
                val key = if (evt.seq > 0L) "seq_${evt.seq}" else "id_${evt.eventId}"
                byKey[key] = evt
            }
            for (evt in incoming) {
                val key = if (evt.seq > 0L) "seq_${evt.seq}" else "id_${evt.eventId}"
                byKey[key] = evt
            }
            return byKey.values.sortedBy { it.seq }
        }

        fun parseFallbackProviders(config: JsonObject?): List<FallbackProviderEntry> {
            val raw = config?.get("fallback_providers") as? JsonArray ?: return emptyList()
            return raw.mapNotNull { elem ->
                val obj = runCatching { elem.jsonObject }.getOrNull() ?: return@mapNotNull null
                val provider = (obj["provider"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                val model = (obj["model"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (provider.isEmpty() && model.isEmpty()) {
                    null
                } else {
                    FallbackProviderEntry(provider = provider, model = model)
                }
            }
        }

        fun buildQuotaRings(
            usageBars: UsageBarsResult?,
            providers: List<ModelOptionProvider>,
        ): List<QuotaRingMetric> {
            val rings = mutableListOf<QuotaRingMetric>()
            if (usageBars != null && usageBars.available) {
                usageBars.planBar?.let { bar ->
                    val fraction = bar.fillFraction.toFloat().coerceIn(0f, 1f)
                    val pct = bar.pctUsed ?: (fraction * 100f).roundToInt()
                    rings += QuotaRingMetric(
                        id = "nous_plan",
                        label = usageBars.planName?.ifBlank { "Plan" } ?: "Plan",
                        valueLabel = bar.remainingDisplay.ifBlank { "${100 - pct}%" },
                        progress = fraction,
                        subtitle = usageBars.renewsDisplay.orEmpty(),
                        isWarning = fraction >= 0.85f,
                    )
                }
                usageBars.topupBar?.let { bar ->
                    val fraction = bar.fillFraction.toFloat().coerceIn(0f, 1f)
                    rings += QuotaRingMetric(
                        id = "nous_topup",
                        label = "Top-up",
                        valueLabel = bar.remainingDisplay.ifBlank { "${(fraction * 100f).roundToInt()}%" },
                        progress = fraction,
                        subtitle = bar.totalDisplay,
                    )
                }
            }
            for (provider in providers) {
                provider.planUsage?.gauges.orEmpty().forEachIndexed { idx, gauge ->
                    val usedFraction = (1.0 - gauge.leftFraction).toFloat().coerceIn(0f, 1f)
                    val leftPct = (gauge.leftFraction * 100.0).roundToInt().coerceIn(0, 100)
                    rings += QuotaRingMetric(
                        id = "plan_${provider.slug}_$idx",
                        label = gauge.label.ifBlank { provider.name },
                        valueLabel = "$leftPct% left",
                        progress = usedFraction,
                        subtitle = provider.name,
                        isWarning = usedFraction >= 0.85f,
                    )
                }
                provider.usage?.windows.orEmpty().forEachIndexed { idx, win ->
                    val usedFrac = (win.usedPercent / 100.0).toFloat().coerceIn(0f, 1f)
                    rings += QuotaRingMetric(
                        id = "win_${provider.slug}_$idx",
                        label = "${provider.name} · ${win.label}",
                        valueLabel = "${win.usedPercent.roundToInt()}%",
                        progress = usedFrac,
                        subtitle = win.scope,
                        isWarning = usedFrac >= 0.85f,
                    )
                }
            }
            return rings.distinctBy { it.id }.take(6)
        }
    }
}
