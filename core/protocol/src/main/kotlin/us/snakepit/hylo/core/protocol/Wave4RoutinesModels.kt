package us.snakepit.hylo.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// ── Wave 4 Pillar 1: Cron Routines, Blueprints, Runs & Inbox ─────────────────────────────────────

@Serializable
data class CronRepeatSpec(
    val times: Int? = null,
    val completed: Int = 0,
)

@Serializable
data class CronJobItem(
    val id: String = "",
    val name: String = "",
    val prompt: String = "",
    val skills: List<String> = emptyList(),
    val skill: String? = null,
    val model: String? = null,
    val provider: String? = null,
    @SerialName("base_url") val baseUrl: String? = null,
    val script: String? = null,
    @SerialName("no_agent") val noAgent: Boolean = false,
    val schedule: JsonElement? = null,
    @SerialName("schedule_display") val scheduleDisplay: String = "",
    val repeat: CronRepeatSpec? = null,
    val enabled: Boolean = true,
    val state: String = "scheduled",
    @SerialName("paused_at") val pausedAt: String? = null,
    @SerialName("paused_reason") val pausedReason: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("next_run_at") val nextRunAt: String? = null,
    @SerialName("last_run_at") val lastRunAt: String? = null,
    @SerialName("last_status") val lastStatus: String? = null,
    @SerialName("last_error") val lastError: String? = null,
    @SerialName("last_delivery_error") val lastDeliveryError: String? = null,
    @SerialName("failure_streak") val failureStreak: Int = 0,
    val deliver: JsonElement? = null,
    val workdir: String? = null,
    val timezone: String? = null,
    val profile: String? = null,
    @SerialName("profile_name") val profileName: String? = null,
    @SerialName("is_default_profile") val isDefaultProfile: Boolean = false,
    @SerialName("scheduler_heartbeat_age_s") val schedulerHeartbeatAgeSeconds: Double? = null,
) {
    val displayTitle: String
        get() = name.trim().ifBlank { id.ifBlank { "Untitled routine" } }

    val deliverDisplay: String
        get() = when (val d = deliver) {
            null, is JsonNull -> "local"
            is JsonPrimitive -> d.contentOrNull.orEmpty().ifBlank { "local" }
            else -> d.toString()
        }

    val effectiveProfile: String
        get() = profileName?.takeIf { it.isNotBlank() }
            ?: profile?.takeIf { it.isNotBlank() }
            ?: "default"
}

@Serializable
data class CronJobCreateRequest(
    val schedule: String,
    val prompt: String = "",
    val name: String = "",
    val deliver: String = "local",
    val paused: Boolean = false,
    val repeat: JsonElement? = null,
    val skills: List<String>? = null,
    val model: String? = null,
    val provider: String? = null,
    val workdir: String? = null,
    val timezone: String? = null,
)

@Serializable
data class CronJobUpdateRequest(
    val updates: JsonObject,
)

@Serializable
data class CronCancelResponse(
    val success: Boolean = true,
    val cancelled: Boolean = false,
    @SerialName("execution_id") val executionId: String? = null,
    val detail: String = "",
    @SerialName("job_id") val jobId: String = "",
    val status: String? = null,
    val pid: Int? = null,
)

@Serializable
data class CronRunRow(
    val id: String = "",
    val source: String = "cron",
    @SerialName("cron_job_id") val cronJobId: String? = null,
    @SerialName("cron_execution_id") val cronExecutionId: String? = null,
    val title: String? = null,
    val preview: String? = null,
    @SerialName("started_at") val startedAt: JsonElement? = null,
    @SerialName("last_active") val lastActive: JsonElement? = null,
    @SerialName("ended_at") val endedAt: JsonElement? = null,
    @SerialName("end_reason") val endReason: String? = null,
    @SerialName("message_count") val messageCount: Int = 0,
    @SerialName("tool_call_count") val toolCallCount: Int = 0,
    @SerialName("input_tokens") val inputTokens: Long = 0L,
    @SerialName("output_tokens") val outputTokens: Long = 0L,
    val model: String? = null,
    val cwd: String? = null,
    val archived: Boolean = false,
    @SerialName("is_active") val isActive: Boolean = false,
    val profile: String? = null,
    @SerialName("profile_name") val profileName: String? = null,
) {
    val canOpenInChat: Boolean
        get() = source != "cron_output" && id.isNotBlank() && !id.startsWith("cron_output:")

    val startedAtDisplay: String
        get() = (startedAt as? JsonPrimitive)?.contentOrNull.orEmpty()
}

@Serializable
data class CronRunsResponse(
    val runs: List<CronRunRow> = emptyList(),
    val limit: Int = 20,
)

@Serializable
data class CronDeliveryTarget(
    val id: String = "",
    val name: String = "",
    @SerialName("home_target_set") val homeTargetSet: Boolean = false,
    @SerialName("home_env_var") val homeEnvVar: String? = null,
)

@Serializable
data class CronDeliveryTargetsResponse(
    val targets: List<CronDeliveryTarget> = emptyList(),
)

@Serializable
data class CronBlueprintField(
    val name: String = "",
    val type: String = "text",
    val label: String = "",
    val default: JsonElement? = null,
    val options: List<JsonElement> = emptyList(),
    val optional: Boolean = false,
    val strict: Boolean = false,
    val help: String = "",
) {
    val defaultString: String
        get() = when (val d = default) {
            null, is JsonNull -> ""
            is JsonPrimitive -> d.contentOrNull.orEmpty()
            else -> d.toString()
        }

    val optionLabels: List<String>
        get() = options.mapNotNull { elem ->
            when (elem) {
                is JsonPrimitive -> elem.contentOrNull?.takeIf { it.isNotBlank() }
                is JsonObject -> (elem["value"] as? JsonPrimitive)?.contentOrNull
                    ?: (elem["id"] as? JsonPrimitive)?.contentOrNull
                    ?: (elem["label"] as? JsonPrimitive)?.contentOrNull
                else -> null
            }
        }
}

@Serializable
data class CronBlueprintPrefill(
    val prompt: String = "",
    val schedule: String = "",
    val name: String = "",
    val deliver: String = "local",
    val skills: List<String> = emptyList(),
)

@Serializable
data class CronBlueprintEntry(
    val key: String = "",
    val title: String = "",
    val description: String = "",
    val category: String = "",
    val tags: List<String> = emptyList(),
    val source: String = "builtin",
    val plugin: String? = null,
    val schedule: String = "",
    val scheduleHuman: String = "",
    val command: String = "",
    val appUrl: String = "",
    val prefill: CronBlueprintPrefill? = null,
    val fields: List<CronBlueprintField> = emptyList(),
)

@Serializable
data class CronBlueprintsResponse(
    val blueprints: List<CronBlueprintEntry> = emptyList(),
)

@Serializable
data class CronBlueprintInstantiateRequest(
    val blueprint: String,
    val values: JsonObject,
)

// ── Cron Execution Inbox (WS JSON-RPC `inbox.list` / `inbox.read`) ───────────────────────────────

@Serializable
data class InboxListParams(
    val profile: String? = null,
    val limit: Int = 50,
)

@Serializable
data class InboxItem(
    @SerialName("session_id") val sessionId: String = "",
    @SerialName("job_id") val jobId: String = "",
    @SerialName("job_name") val jobName: String = "",
    @SerialName("delivered_at") val deliveredAt: Double = 0.0,
    val preview: String = "",
    val unread: Boolean = false,
    val running: Boolean = false,
)

@Serializable
data class InboxListResult(
    val items: List<InboxItem> = emptyList(),
    @SerialName("unread_count") val unreadCount: Int = 0,
)

@Serializable
data class InboxReadParams(
    val profile: String? = null,
    @SerialName("session_id") val sessionId: String,
    val read: Boolean = true,
)

@Serializable
data class InboxReadResult(
    @SerialName("session_id") val sessionId: String = "",
    val unread: Boolean = false,
)

// ── Wave 4 Pillar 2: Native Kanban Task Board (`/api/plugins/kanban/*`) ──────────────────────────

@Serializable
data class KanbanBoardMeta(
    val slug: String = "",
    val name: String = "",
    val description: String? = null,
    val icon: String? = null,
    val color: String? = null,
    @SerialName("default_workdir") val defaultWorkdir: String? = null,
    @SerialName("project_id") val projectId: String? = null,
    @SerialName("project_name") val projectName: String? = null,
    @SerialName("default_workspace_kind") val defaultWorkspaceKind: String? = null,
    @SerialName("created_at") val createdAt: JsonElement? = null,
    val archived: Boolean = false,
    @SerialName("is_current") val isCurrent: Boolean = false,
    val counts: Map<String, Int> = emptyMap(),
    val total: Int = 0,
) {
    val displayTitle: String
        get() = name.trim().ifBlank { slug.ifBlank { "default" } }
}

@Serializable
data class KanbanBoardsResponse(
    val boards: List<KanbanBoardMeta> = emptyList(),
    val current: String = "default",
)

@Serializable
data class KanbanCreateBoardRequest(
    val slug: String,
    val name: String? = null,
    val description: String? = null,
    @SerialName("default_workdir") val defaultWorkdir: String? = null,
    val switch: Boolean = true,
)

@Serializable
data class KanbanCreateBoardResponse(
    val board: KanbanBoardMeta? = null,
    val current: String = "",
)

@Serializable
data class KanbanSwitchBoardResponse(
    val current: String = "",
)

@Serializable
data class KanbanWorkflowColumn(
    val key: String = "",
    val label: String = "",
    val icon: String? = null,
    @SerialName("drag_target") val dragTarget: Boolean = true,
)

@Serializable
data class KanbanWorkflowResponse(
    val columns: List<KanbanWorkflowColumn> = emptyList(),
    val manual: Map<String, List<String>> = emptyMap(),
    val archived: String = "archived",
)

@Serializable
data class KanbanLinkCounts(
    val parents: Int = 0,
    val children: Int = 0,
)

@Serializable
data class KanbanTaskProgress(
    val done: Int = 0,
    val total: Int = 0,
)

@Serializable
data class KanbanTaskCard(
    val id: String = "",
    val title: String = "",
    val body: String? = null,
    val assignee: String? = null,
    val status: String = "todo",
    val priority: Int = 0,
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("created_at") val createdAt: Long? = null,
    @SerialName("started_at") val startedAt: Long? = null,
    @SerialName("completed_at") val completedAt: Long? = null,
    @SerialName("workspace_kind") val workspaceKind: String? = null,
    @SerialName("workspace_path") val workspacePath: String? = null,
    @SerialName("branch_name") val branchName: String? = null,
    val result: String? = null,
    @SerialName("last_failure_error") val lastFailureError: String? = null,
    @SerialName("latest_summary") val latestSummary: String? = null,
    @SerialName("session_id") val sessionId: String? = null,
    @SerialName("model_override") val modelOverride: String? = null,
    @SerialName("provider_override") val providerOverride: String? = null,
    @SerialName("comment_count") val commentCount: Int = 0,
    @SerialName("link_counts") val linkCounts: KanbanLinkCounts? = null,
    val progress: KanbanTaskProgress? = null,
    val skills: List<String> = emptyList(),
)

@Serializable
data class KanbanColumnSnapshot(
    val name: String = "",
    val tasks: List<KanbanTaskCard> = emptyList(),
)

@Serializable
data class KanbanBoardSnapshotResponse(
    val columns: List<KanbanColumnSnapshot> = emptyList(),
    val tenants: List<String> = emptyList(),
    val assignees: List<String> = emptyList(),
    @SerialName("latest_event_id") val latestEventId: Long = 0L,
    val now: Long = 0L,
)

@Serializable
data class KanbanCommentItem(
    val id: Long = 0L,
    @SerialName("task_id") val taskId: String = "",
    val author: String = "",
    val body: String = "",
    @SerialName("created_at") val createdAt: Long = 0L,
)

@Serializable
data class KanbanEventItem(
    val id: Long = 0L,
    @SerialName("task_id") val taskId: String = "",
    val kind: String = "",
    val payload: JsonElement? = null,
    @SerialName("created_at") val createdAt: Long = 0L,
    @SerialName("run_id") val runId: Long? = null,
)

@Serializable
data class KanbanRunItem(
    val id: Long = 0L,
    @SerialName("task_id") val taskId: String = "",
    val profile: String? = null,
    @SerialName("step_key") val stepKey: String? = null,
    val status: String = "",
    val outcome: String? = null,
    val summary: String? = null,
    val error: String? = null,
    @SerialName("started_at") val startedAt: Long? = null,
    @SerialName("ended_at") val endedAt: Long? = null,
)

@Serializable
data class KanbanLinkTaskSummary(
    val id: String = "",
    val title: String = "",
    val status: String = "",
)

@Serializable
data class KanbanTaskLinks(
    val parents: List<String> = emptyList(),
    val children: List<String> = emptyList(),
)

@Serializable
data class KanbanTaskDetailResponse(
    val task: KanbanTaskCard? = null,
    val comments: List<KanbanCommentItem> = emptyList(),
    val events: List<KanbanEventItem> = emptyList(),
    val links: KanbanTaskLinks? = null,
    @SerialName("link_tasks") val linkTasks: List<KanbanLinkTaskSummary> = emptyList(),
    val runs: List<KanbanRunItem> = emptyList(),
)

@Serializable
data class KanbanCreateTaskRequest(
    val title: String,
    val body: String? = null,
    val assignee: String? = null,
    val priority: Int = 0,
    val parents: List<String> = emptyList(),
    val triage: Boolean = false,
    val skills: List<String>? = null,
    @SerialName("model_override") val modelOverride: String? = null,
    @SerialName("provider_override") val providerOverride: String? = null,
)

@Serializable
data class KanbanUpdateTaskRequest(
    val status: String? = null,
    val assignee: String? = null,
    val priority: Int? = null,
    val title: String? = null,
    val body: String? = null,
    @SerialName("block_reason") val blockReason: String? = null,
    val summary: String? = null,
)

@Serializable
data class KanbanTaskMutationResponse(
    val task: KanbanTaskCard? = null,
    val warning: String? = null,
)

@Serializable
data class KanbanDeleteTaskResponse(
    val deleted: Boolean = true,
    @SerialName("task_id") val taskId: String = "",
)

@Serializable
data class KanbanAddCommentRequest(
    val body: String,
    val author: String = "dashboard",
)

@Serializable
data class KanbanTaskLogResponse(
    @SerialName("task_id") val taskId: String = "",
    val path: String? = null,
    val exists: Boolean = false,
    @SerialName("size_bytes") val sizeBytes: Long = 0L,
    val content: String = "",
    val truncated: Boolean = false,
)

@Serializable
data class KanbanDispatchResponse(
    val spawned: JsonArray = JsonArray(emptyList()),
    val promoted: JsonElement? = null,
    val reclaimed: JsonElement? = null,
) {
    val spawnedCount: Int
        get() = spawned.size
}
