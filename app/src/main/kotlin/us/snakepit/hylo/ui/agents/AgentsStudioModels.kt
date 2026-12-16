package us.snakepit.hylo.ui.agents

import androidx.compose.runtime.Immutable
import us.snakepit.hylo.core.database.entity.AgentProfileEntity
import us.snakepit.hylo.core.designsystem.component.AgentShapeId
import us.snakepit.hylo.core.protocol.AgentPluginHubItem
import us.snakepit.hylo.core.protocol.AuxiliaryTaskSlot
import us.snakepit.hylo.core.protocol.CredentialPoolProvider
import us.snakepit.hylo.core.protocol.InstalledSkillItem
import us.snakepit.hylo.core.protocol.McpOAuthFlowSnapshot
import us.snakepit.hylo.core.protocol.McpProbeTool
import us.snakepit.hylo.core.protocol.McpServerConfigItem
import us.snakepit.hylo.core.protocol.McpServerLiveStatusItem
import us.snakepit.hylo.core.protocol.MoaConfigResponse
import us.snakepit.hylo.core.protocol.ModelInfoResponse
import us.snakepit.hylo.core.protocol.ModelOptionProvider
import us.snakepit.hylo.core.protocol.ProfileCanonicalSession
import us.snakepit.hylo.core.protocol.RoomContext
import us.snakepit.hylo.core.protocol.RoomDescriptor
import us.snakepit.hylo.core.protocol.RoomDriverStatus
import us.snakepit.hylo.core.protocol.RoomEvent
import us.snakepit.hylo.core.protocol.SkillHubMeta
import us.snakepit.hylo.core.protocol.SkillHubUpdateEntry
import us.snakepit.hylo.core.protocol.ToolsetSummaryItem
import us.snakepit.hylo.core.protocol.UsageBarsResult

enum class AgentsStudioTab(val label: String) {
    AGENTS("Agents"),
    ROOMS("Rooms"),
    MODELS("Models"),
    CAPABILITIES("Tools"),
}

enum class CapabilitiesSubTab(val label: String) {
    SKILLS("Skills"),
    TOOLSETS("Toolsets"),
    PLUGINS("Plugins"),
    MCP("MCP"),
}

object AgentsStudioTestTags {
    const val STUDIO_ROOT = "agents_studio_root"
    const val TAB_PREFIX = "agents_studio_tab_"
    const val CAP_SUBTAB_PREFIX = "agents_cap_subtab_"

    // Pillar 1: Agents CRUD & Identity
    const val AGENT_HERO_CARD = "agent_hero_card"
    const val AGENT_ROW_PREFIX = "agent_row_"
    const val AGENT_CREATE_BUTTON = "agent_create_button"
    const val AGENT_IMPORT_BUTTON = "agent_import_button"
    const val AGENT_SOUL_BUTTON = "agent_soul_button"
    const val AGENT_IDENTITY_BUTTON = "agent_identity_button"
    const val AGENT_BOT_CHAT_BUTTON = "agent_bot_chat_button"
    const val AGENT_EXPORT_BUTTON = "agent_export_button"
    const val AGENT_RENAME_BUTTON = "agent_rename_button"
    const val AGENT_DELETE_BUTTON = "agent_delete_button"
    const val AGENT_SOUL_EDITOR_INPUT = "agent_soul_editor_input"
    const val AGENT_SOUL_SAVE_BUTTON = "agent_soul_save_button"
    const val AGENT_CREATE_NAME_INPUT = "agent_create_name_input"
    const val AGENT_CREATE_CONFIRM_BUTTON = "agent_create_confirm_button"
    const val AGENT_SHAPE_OPTION_PREFIX = "agent_shape_option_"
    const val AGENT_SEED_OPTION_PREFIX = "agent_seed_option_"

    // Pillar 2: Multi-Bot Group Rooms
    const val ROOMS_CREATE_BUTTON = "rooms_create_button"
    const val ROOM_ROW_PREFIX = "room_row_"
    const val ROOM_STAGE = "room_stage"
    const val ROOM_BACK_BUTTON = "room_back_button"
    const val ROOM_COMPOSER_INPUT = "room_composer_input"
    const val ROOM_SEND_BUTTON = "room_send_button"
    const val ROOM_STOP_BUTTON = "room_stop_button"
    const val ROOM_MEMBERS_BUTTON = "room_members_button"
    const val ROOM_APPROVE_ONCE_PREFIX = "room_approve_once_"
    const val ROOM_APPROVE_DENY_PREFIX = "room_approve_deny_"
    const val ROOM_CREATE_NAME_INPUT = "room_create_name_input"
    const val ROOM_CREATE_MEMBER_PREFIX = "room_create_member_"
    const val ROOM_CREATE_SUBMIT_BUTTON = "room_create_submit_button"
    const val ROOM_ACTIVITY_EMOJI = "agents_room_activity_emoji"

    // Pillar 3: Model & Routing Studio + Quota Rings
    const val QUOTA_RINGS_CARD = "quota_rings_card"
    const val QUOTA_RING_PREFIX = "quota_ring_"
    const val MODELS_MAIN_PICKER_BUTTON = "models_main_picker_button"
    const val MODELS_MOA_TOGGLE = "models_moa_toggle"
    const val MODELS_MOA_SAVE_BUTTON = "models_moa_save_button"
    const val MODELS_CRED_POOL_ADD_BUTTON = "models_cred_pool_add_button"

    // Pillar 4: Capabilities (Skills, Toolsets, Plugins, MCP)
    const val SKILLS_CAROUSEL = "skills_hub_carousel"
    const val SKILLS_SEARCH_INPUT = "skills_search_input"
    const val SKILLS_ROW_PREFIX = "skills_row_"
    const val SKILLS_TOGGLE_PREFIX = "skills_toggle_"
    const val SKILLS_EDITOR_INPUT = "skills_editor_input"
    const val SKILLS_EDITOR_SAVE_BUTTON = "skills_editor_save_button"
    const val TOOLSET_TOGGLE_PREFIX = "toolset_toggle_"
    const val PLUGIN_TOGGLE_PREFIX = "plugin_toggle_"
    const val MCP_ADD_BUTTON = "mcp_add_button"
    const val MCP_RELOAD_BUTTON = "mcp_reload_button"
    const val MCP_ROW_PREFIX = "mcp_row_"
    const val MCP_TEST_BUTTON_PREFIX = "mcp_test_button_"
    const val MCP_OAUTH_BUTTON_PREFIX = "mcp_oauth_button_"
}

@Immutable
data class SoulEditorState(
    val profileName: String,
    val displayName: String,
    val content: String = "",
    val existsOnHost: Boolean = false,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
)

@Immutable
data class SkillEditorState(
    val skillName: String,
    val content: String = "",
    val category: String = "",
    val isNew: Boolean = false,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
)

@Immutable
data class QuotaRingMetric(
    val id: String,
    val label: String,
    val valueLabel: String,
    val progress: Float,
    val subtitle: String = "",
    val isWarning: Boolean = false,
)

@Immutable
data class FallbackProviderEntry(
    val provider: String,
    val model: String,
)

@Immutable
data class MergedMcpServerEntry(
    val config: McpServerConfigItem,
    val liveStatus: McpServerLiveStatusItem? = null,
    val lastTestTools: List<McpProbeTool>? = null,
    val lastTestError: String? = null,
    val isTesting: Boolean = false,
) {
    val name: String get() = config.name
    val enabled: Boolean get() = config.enabled
    val statusLabel: String
        get() = when {
            !config.enabled || liveStatus?.disabled == true -> "disabled"
            liveStatus?.needsAuth == true -> "needs_auth"
            !liveStatus?.status.isNullOrBlank() -> liveStatus!!.status
            else -> "configured"
        }
    val toolCount: Int
        get() = lastTestTools?.size ?: liveStatus?.tools ?: 0
}

@Immutable
data class PendingRoutingModelConfirm(
    val scope: String,
    val provider: String,
    val model: String,
    val task: String,
    val message: String,
)

@Immutable
data class AgentsStudioUiState(
    val machineId: String = "",
    val machineDisplayName: String = "Hermes host",
    val activeProfileName: String = "default",
    val activeAgentDisplayName: String = "Default",
    val activeAgentShapeId: AgentShapeId = AgentShapeId.DEFAULT,
    val profiles: List<AgentProfileEntity> = emptyList(),
    val canonicalSessionsByProfile: Map<String, ProfileCanonicalSession> = emptyMap(),
    val selectedTab: AgentsStudioTab = AgentsStudioTab.AGENTS,
    val selectedCapabilitiesSubTab: CapabilitiesSubTab = CapabilitiesSubTab.SKILLS,
    val isLoadingProfiles: Boolean = false,
    val isMutatingProfile: Boolean = false,
    val soulEditor: SoulEditorState? = null,
    val lastExportedArchivePath: String? = null,

    // Pillar 2: Multi-Bot Group Rooms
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

    // Pillar 3: Model & Routing Studio + Live Quota Rings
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

    // Pillar 4: Capabilities Hub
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
) {
    val activeProfile: AgentProfileEntity?
        get() = profiles.firstOrNull { it.profileName == activeProfileName } ?: profiles.firstOrNull()
}
