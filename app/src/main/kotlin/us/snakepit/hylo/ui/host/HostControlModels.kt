package us.snakepit.hylo.ui.host

import kotlinx.serialization.json.JsonObject
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.protocol.AnalyticsUsageResponse
import us.snakepit.hylo.core.protocol.BackgroundActionStatusResponse
import us.snakepit.hylo.core.protocol.BrowserSessionDescriptor
import us.snakepit.hylo.core.protocol.ConfigIssueItem
import us.snakepit.hylo.core.protocol.ConfigSchemaField
import us.snakepit.hylo.core.protocol.CuratorStatusResponse
import us.snakepit.hylo.core.protocol.DelegationStatusResult
import us.snakepit.hylo.core.protocol.EnvVarEntry
import us.snakepit.hylo.core.protocol.FsListEntry
import us.snakepit.hylo.core.protocol.FsReadTextResponse
import us.snakepit.hylo.core.protocol.GitBranchEntry
import us.snakepit.hylo.core.protocol.GitPrListItem
import us.snakepit.hylo.core.protocol.GitReviewFileItem
import us.snakepit.hylo.core.protocol.GitShipInfoResponse
import us.snakepit.hylo.core.protocol.GitStatusResponse
import us.snakepit.hylo.core.protocol.GitWorktreeEntry
import us.snakepit.hylo.core.protocol.HermesUpdateCheckResponse
import us.snakepit.hylo.core.protocol.LearningGraphResponse
import us.snakepit.hylo.core.protocol.LearningNodeReadResponse
import us.snakepit.hylo.core.protocol.MemoryStatusResponse
import us.snakepit.hylo.core.protocol.ProcessEntry
import us.snakepit.hylo.core.protocol.SubagentRosterSession
import us.snakepit.hylo.core.protocol.SubagentSnapshot
import us.snakepit.hylo.core.protocol.SubagentTailResult

enum class HostControlTab(val label: String) {
    WORKSPACE("Workspace"),
    RUNTIME("Runtime"),
    CONFIG("Config"),
    OPS("Ops"),
}

enum class WorkspaceSubMode(val label: String) {
    FILES("Files"),
    GIT("Git"),
}

enum class RuntimeSubMode(val label: String) {
    SUBAGENTS("Subagents"),
    PROCESSES("Processes"),
    MEMORY("Memory"),
    BROWSERS("Browsers"),
}

enum class ConfigSubMode(val label: String) {
    SCHEMA("Settings"),
    RAW_YAML("YAML"),
    ENV(".env Secrets"),
}

enum class OpsSubMode(val label: String) {
    ANALYTICS("Analytics"),
    LOGS("Logs"),
    MAINTENANCE("Ops & Update"),
}

data class HostControlUiState(
    val machine: MachineEntity? = null,
    val activeProfileName: String = "default",
    val selectedTab: HostControlTab = HostControlTab.WORKSPACE,
    val workspaceSubMode: WorkspaceSubMode = WorkspaceSubMode.FILES,
    val runtimeSubMode: RuntimeSubMode = RuntimeSubMode.SUBAGENTS,
    val configSubMode: ConfigSubMode = ConfigSubMode.SCHEMA,
    val opsSubMode: OpsSubMode = OpsSubMode.ANALYTICS,
    val isLoading: Boolean = false,
    val isBusy: Boolean = false,
    val bannerMessage: String? = null,
    val errorMessage: String? = null,
    // Workspace Files
    val currentPath: String = "",
    val defaultCwd: String = "",
    val directoryEntries: List<FsListEntry> = emptyList(),
    val directoryError: String? = null,
    val openFile: FsReadTextResponse? = null,
    // Git Manager
    val gitStatus: GitStatusResponse? = null,
    val gitReviewFiles: List<GitReviewFileItem> = emptyList(),
    val gitBranches: List<GitBranchEntry> = emptyList(),
    val gitWorktrees: List<GitWorktreeEntry> = emptyList(),
    val gitShipInfo: GitShipInfoResponse? = null,
    val gitPrs: List<GitPrListItem> = emptyList(),
    val activeDiffFile: String? = null,
    val activeDiffText: String? = null,
    // Runtime: Subagents & Background Processes
    val subagentRoster: List<SubagentRosterSession> = emptyList(),
    val delegationStatus: DelegationStatusResult? = null,
    val activeSubagentSnapshots: List<SubagentSnapshot> = emptyList(),
    val selectedSubagentTail: SubagentTailResult? = null,
    val selectedSubagentSessionId: String? = null,
    val backgroundProcesses: List<ProcessEntry> = emptyList(),
    val processOwnerSessions: Map<String, String> = emptyMap(),
    val liveProcessOutputs: Map<String, String> = emptyMap(),
    // Runtime: Memory & Learning Graph
    val memoryStatus: MemoryStatusResponse? = null,
    val learningGraph: LearningGraphResponse? = null,
    val curatorStatus: CuratorStatusResponse? = null,
    val learningSearchQuery: String = "",
    val openedLearningNode: LearningNodeReadResponse? = null,
    // Runtime: Live Browser Sessions
    val browserSessions: List<BrowserSessionDescriptor> = emptyList(),
    val browsersUnavailableReason: String? = null,
    // Config & .env
    val configSchemaFields: Map<String, ConfigSchemaField> = emptyMap(),
    val configCategoryOrder: List<String> = emptyList(),
    val selectedConfigCategory: String? = null,
    val configValues: JsonObject = JsonObject(emptyMap()),
    val configIssues: List<ConfigIssueItem> = emptyList(),
    val rawConfigYaml: String = "",
    val rawConfigPath: String = "",
    val envVars: Map<String, EnvVarEntry> = emptyMap(),
    val envSearchQuery: String = "",
    val revealedEnvValues: Map<String, String> = emptyMap(),
    // Ops: Analytics, Logs & Maintenance
    val analyticsDays: Int = 30,
    val usageAnalytics: AnalyticsUsageResponse? = null,
    val selectedLogFile: String = "agent",
    val selectedLogLevel: String = "ALL",
    val logSearchQuery: String = "",
    val logLines: List<String> = emptyList(),
    val updateCheck: HermesUpdateCheckResponse? = null,
    val activeOpsAction: BackgroundActionStatusResponse? = null,
)

object HostControlTestTags {
    const val ROOT = "host_control_root"
    const val TAB_PREFIX = "host_tab_"
    const val SUBMODE_PREFIX = "host_submode_"
    const val REFRESH_BUTTON = "host_refresh_button"
    const val FILE_ROW_PREFIX = "host_file_row_"
    const val FILE_EDITOR_INPUT = "host_file_editor_input"
    const val FILE_EDITOR_SAVE = "host_file_editor_save"
    const val GIT_COMMIT_INPUT = "host_git_commit_input"
    const val GIT_COMMIT_BUTTON = "host_git_commit_button"
    const val GIT_STAGE_ALL_BUTTON = "host_git_stage_all"
    const val GIT_PUSH_BUTTON = "host_git_push_button"
    const val SUBAGENT_CARD_PREFIX = "host_subagent_"
    const val PROCESS_CARD_PREFIX = "host_process_"
    const val MEMORY_NODE_PREFIX = "host_memory_node_"
    const val BROWSER_SESSION_CARD_PREFIX = "host_browser_session_"
    const val CONFIG_RAW_INPUT = "host_config_raw_input"
    const val CONFIG_RAW_SAVE = "host_config_raw_save"
    const val CONFIG_SEARCH_INPUT = "host_config_search_input"
    const val CONFIG_MENU_LIST = "host_config_menu_list"
    const val CONFIG_ISSUES_BANNER = "host_config_issues_banner"
    const val CONFIG_CATEGORY_ROW_PREFIX = "host_config_category_"
    const val CONFIG_CATEGORY_BACK = "host_config_category_back"
    const val CONFIG_FIELD_ROW_PREFIX = "host_config_field_"
    const val CONFIG_EDIT_SHEET = "host_config_edit_sheet"
    const val CONFIG_EDIT_INPUT = "host_config_edit_input"
    const val CONFIG_EDIT_SAVE = "host_config_edit_save"
    const val APP_APPEARANCE_ROW = "host_app_appearance_row"
    const val APP_ANDROID16_ROW = "host_app_android16_row"
    const val APP_LIVE_UPDATES_ROW = "host_app_live_updates_row"
    const val APP_PIN_WIDGET_ROW = "host_app_pin_widget_row"
    const val APP_LINK_PREVIEWS_SWITCH = "host_app_link_previews_switch"
    const val APP_CRON_NOTIFICATIONS_SWITCH = "host_app_cron_notifications_switch"
    const val APP_BATTERY_OPTIMIZATION_ROW = "host_app_battery_optimization_row"
    const val APP_SYSTEM_BATTERY_OPTIMIZATION_ROW = "host_app_system_battery_optimization_row"
    const val ENV_ROW_PREFIX = "host_env_row_"
    const val ENV_ADD_BUTTON = "host_env_add_button"
    const val ENV_KEY_INPUT = "host_env_key_input"
    const val ENV_VALUE_INPUT = "host_env_value_input"
    const val ENV_SAVE_BUTTON = "host_env_save_button"
    const val LOG_LINES_BOX = "host_log_lines_box"
    const val OPS_DOCTOR_BUTTON = "host_ops_doctor_button"
    const val OPS_AUDIT_BUTTON = "host_ops_audit_button"
    const val OPS_UPDATE_CHECK_BUTTON = "host_ops_update_check"
    const val OPS_UPDATE_APPLY_BUTTON = "host_ops_update_apply"
}
