package us.snakepit.hylo.ui.routines

import us.snakepit.hylo.core.database.entity.AgentProfileEntity
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.protocol.CronBlueprintEntry
import us.snakepit.hylo.core.protocol.CronDeliveryTarget
import us.snakepit.hylo.core.protocol.CronJobItem
import us.snakepit.hylo.core.protocol.CronRunRow
import us.snakepit.hylo.core.protocol.InboxItem
import us.snakepit.hylo.core.protocol.KanbanBoardMeta
import us.snakepit.hylo.core.protocol.KanbanColumnSnapshot
import us.snakepit.hylo.core.protocol.KanbanTaskDetailResponse
import us.snakepit.hylo.core.protocol.KanbanTaskLogResponse
import us.snakepit.hylo.core.protocol.KanbanWorkflowResponse

enum class RoutinesHubTab(val label: String) {
    CRON("Cron"),
    BLUEPRINTS("Blueprints"),
    INBOX("Inbox"),
    KANBAN("Kanban"),
}

data class RoutinesUiState(
    val machine: MachineEntity? = null,
    val activeProfileName: String = "default",
    val profiles: List<AgentProfileEntity> = emptyList(),
    val selectedTab: RoutinesHubTab = RoutinesHubTab.CRON,
    val isLoading: Boolean = false,
    val isBusy: Boolean = false,
    val bannerMessage: String? = null,
    val errorMessage: String? = null,
    // Cron Routines
    val cronJobs: List<CronJobItem> = emptyList(),
    val deliveryTargets: List<CronDeliveryTarget> = emptyList(),
    val selectedJobForRuns: CronJobItem? = null,
    val selectedJobRuns: List<CronRunRow> = emptyList(),
    val isLoadingRuns: Boolean = false,
    // Automation Blueprints
    val blueprints: List<CronBlueprintEntry> = emptyList(),
    val blueprintCategoryFilter: String? = null,
    // Execution Inbox
    val inboxItems: List<InboxItem> = emptyList(),
    val unreadInboxCount: Int = 0,
    // Native Kanban Board
    val kanbanBoards: List<KanbanBoardMeta> = emptyList(),
    val activeBoardSlug: String = "default",
    val kanbanWorkflow: KanbanWorkflowResponse? = null,
    val kanbanColumns: List<KanbanColumnSnapshot> = emptyList(),
    val kanbanAssignees: List<String> = emptyList(),
    val kanbanUnavailableReason: String? = null,
    val selectedTaskDetail: KanbanTaskDetailResponse? = null,
    val selectedTaskLog: KanbanTaskLogResponse? = null,
    val isLoadingTaskDetail: Boolean = false,
    val isLoadingTaskLog: Boolean = false,
) {
    val blueprintCategories: List<String>
        get() = blueprints
            .map { it.category.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()

    val filteredBlueprints: List<CronBlueprintEntry>
        get() = if (blueprintCategoryFilter.isNullOrBlank()) {
            blueprints
        } else {
            blueprints.filter { it.category.equals(blueprintCategoryFilter, ignoreCase = true) }
        }

    fun allowedTransitionsFor(status: String): List<String> {
        val fromWorkflow = kanbanWorkflow?.manual?.get(status)
        if (!fromWorkflow.isNullOrEmpty()) return fromWorkflow
        return DEFAULT_KANBAN_MOVE_TARGETS.filterNot { it == status }
    }

    companion object {
        val DEFAULT_KANBAN_MOVE_TARGETS = listOf(
            "triage",
            "todo",
            "scheduled",
            "ready",
            "blocked",
            "review",
            "done",
        )
    }
}

object RoutinesTestTags {
    const val ROOT = "routines_hub_root"
    const val TAB_PREFIX = "routines_tab_"
    const val NEW_CRON_BUTTON = "routines_new_cron_button"
    const val REFRESH_BUTTON = "routines_refresh_button"
    const val CRON_CARD_PREFIX = "routines_cron_card_"
    const val CRON_SHEET_NAME = "routines_cron_sheet_name"
    const val CRON_SHEET_SCHEDULE = "routines_cron_sheet_schedule"
    const val CRON_SHEET_PROMPT = "routines_cron_sheet_prompt"
    const val CRON_SHEET_SUBMIT = "routines_cron_sheet_submit"
    const val BLUEPRINT_CARD_PREFIX = "routines_blueprint_card_"
    const val BLUEPRINT_INSTANTIATE_SUBMIT = "routines_blueprint_instantiate_submit"
    const val INBOX_ITEM_PREFIX = "routines_inbox_item_"
    const val KANBAN_NEW_TASK_BUTTON = "routines_kanban_new_task"
    const val KANBAN_NEW_BOARD_BUTTON = "routines_kanban_new_board"
    const val KANBAN_DISPATCH_BUTTON = "routines_kanban_dispatch"
    const val KANBAN_BOARD_CHIP_PREFIX = "routines_kanban_board_"
    const val KANBAN_TASK_CARD_PREFIX = "routines_kanban_task_"
    const val KANBAN_TASK_TITLE_INPUT = "routines_kanban_task_title_input"
    const val KANBAN_TASK_SUBMIT = "routines_kanban_task_submit"
    const val KANBAN_COMMENT_INPUT = "routines_kanban_comment_input"
    const val KANBAN_COMMENT_SEND = "routines_kanban_comment_send"
}
