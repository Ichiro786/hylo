package us.snakepit.hylo.core.network

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.protocol.CronBlueprintInstantiateRequest
import us.snakepit.hylo.core.protocol.CronBlueprintsResponse
import us.snakepit.hylo.core.protocol.CronCancelResponse
import us.snakepit.hylo.core.protocol.CronDeliveryTargetsResponse
import us.snakepit.hylo.core.protocol.CronJobCreateRequest
import us.snakepit.hylo.core.protocol.CronJobItem
import us.snakepit.hylo.core.protocol.CronJobUpdateRequest
import us.snakepit.hylo.core.protocol.CronRunsResponse
import us.snakepit.hylo.core.protocol.GatewayOkResponse
import us.snakepit.hylo.core.protocol.KanbanAddCommentRequest
import us.snakepit.hylo.core.protocol.KanbanBoardSnapshotResponse
import us.snakepit.hylo.core.protocol.KanbanBoardsResponse
import us.snakepit.hylo.core.protocol.KanbanCreateBoardRequest
import us.snakepit.hylo.core.protocol.KanbanCreateBoardResponse
import us.snakepit.hylo.core.protocol.KanbanCreateTaskRequest
import us.snakepit.hylo.core.protocol.KanbanDeleteTaskResponse
import us.snakepit.hylo.core.protocol.KanbanDispatchResponse
import us.snakepit.hylo.core.protocol.KanbanSwitchBoardResponse
import us.snakepit.hylo.core.protocol.KanbanTaskDetailResponse
import us.snakepit.hylo.core.protocol.KanbanTaskLogResponse
import us.snakepit.hylo.core.protocol.KanbanTaskMutationResponse
import us.snakepit.hylo.core.protocol.KanbanUpdateTaskRequest
import us.snakepit.hylo.core.protocol.KanbanWorkflowResponse

// ── Wave 4 Pillar 1: Cron Routines, Blueprints & Runs (`/api/cron/*`) ────────────────────────────

suspend fun HermesGatewayRestClient.listCronJobs(
    machine: MachineEntity,
    profile: String = "all",
): List<CronJobItem> = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "cron", "jobs"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = ListSerializer(CronJobItem.serializer()),
)

suspend fun HermesGatewayRestClient.createCronJob(
    machine: MachineEntity,
    profile: String?,
    request: CronJobCreateRequest,
): CronJobItem = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "cron", "jobs"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = { encodeJsonBody(CronJobCreateRequest.serializer(), request) },
    serializer = CronJobItem.serializer(),
)

suspend fun HermesGatewayRestClient.updateCronJob(
    machine: MachineEntity,
    jobId: String,
    profile: String?,
    updates: JsonObject,
): CronJobItem = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "cron", "jobs", jobId), listOf("profile" to profile)),
    method = "PUT",
    bodyFactory = {
        encodeJsonBody(CronJobUpdateRequest.serializer(), CronJobUpdateRequest(updates = updates))
    },
    serializer = CronJobItem.serializer(),
)

suspend fun HermesGatewayRestClient.deleteCronJob(
    machine: MachineEntity,
    jobId: String,
    profile: String?,
): GatewayOkResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "cron", "jobs", jobId), listOf("profile" to profile)),
    method = "DELETE",
    bodyFactory = { null },
    serializer = GatewayOkResponse.serializer(),
)

suspend fun HermesGatewayRestClient.pauseCronJob(
    machine: MachineEntity,
    jobId: String,
    profile: String?,
): CronJobItem = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "cron", "jobs", jobId, "pause"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = { emptyRequestBody() },
    serializer = CronJobItem.serializer(),
)

suspend fun HermesGatewayRestClient.resumeCronJob(
    machine: MachineEntity,
    jobId: String,
    profile: String?,
): CronJobItem = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "cron", "jobs", jobId, "resume"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = { emptyRequestBody() },
    serializer = CronJobItem.serializer(),
)

suspend fun HermesGatewayRestClient.triggerCronJob(
    machine: MachineEntity,
    jobId: String,
    profile: String?,
): CronJobItem = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "cron", "jobs", jobId, "trigger"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = { emptyRequestBody() },
    serializer = CronJobItem.serializer(),
)

suspend fun HermesGatewayRestClient.cancelCronJob(
    machine: MachineEntity,
    jobId: String,
    profile: String?,
): CronCancelResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "cron", "jobs", jobId, "cancel"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = { emptyRequestBody() },
    serializer = CronCancelResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getCronJobRuns(
    machine: MachineEntity,
    jobId: String,
    profile: String?,
    limit: Int = 20,
): CronRunsResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "cron", "jobs", jobId, "runs"),
        listOf("profile" to profile, "limit" to limit.coerceIn(1, 100).toString()),
    ),
    method = "GET",
    bodyFactory = { null },
    serializer = CronRunsResponse.serializer(),
)

suspend fun HermesGatewayRestClient.listCronDeliveryTargets(
    machine: MachineEntity,
    profile: String?,
): CronDeliveryTargetsResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "cron", "delivery-targets"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = CronDeliveryTargetsResponse.serializer(),
)

suspend fun HermesGatewayRestClient.listCronBlueprints(
    machine: MachineEntity,
    profile: String?,
): CronBlueprintsResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "cron", "blueprints"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = CronBlueprintsResponse.serializer(),
)

suspend fun HermesGatewayRestClient.instantiateCronBlueprint(
    machine: MachineEntity,
    profile: String?,
    blueprintKey: String,
    values: JsonObject,
): CronJobItem = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "cron", "blueprints", "instantiate"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = {
        encodeJsonBody(
            CronBlueprintInstantiateRequest.serializer(),
            CronBlueprintInstantiateRequest(blueprint = blueprintKey, values = values),
        )
    },
    serializer = CronJobItem.serializer(),
)

// ── Wave 4 Pillar 2: Native Kanban Task Board (`/api/plugins/kanban/*`) ──────────────────────────

suspend fun HermesGatewayRestClient.listKanbanBoards(
    machine: MachineEntity,
    profile: String?,
    includeArchived: Boolean = false,
): KanbanBoardsResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "plugins", "kanban", "boards"),
        listOf(
            "include_archived" to if (includeArchived) "true" else "false",
            "profile" to profile,
        ),
    ),
    method = "GET",
    bodyFactory = { null },
    serializer = KanbanBoardsResponse.serializer(),
)

suspend fun HermesGatewayRestClient.createKanbanBoard(
    machine: MachineEntity,
    profile: String?,
    request: KanbanCreateBoardRequest,
): KanbanCreateBoardResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "plugins", "kanban", "boards"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = { encodeJsonBody(KanbanCreateBoardRequest.serializer(), request) },
    serializer = KanbanCreateBoardResponse.serializer(),
)

suspend fun HermesGatewayRestClient.switchKanbanBoard(
    machine: MachineEntity,
    slug: String,
    profile: String?,
): KanbanSwitchBoardResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "plugins", "kanban", "boards", slug, "switch"),
        listOf("profile" to profile),
    ),
    method = "POST",
    bodyFactory = { emptyRequestBody() },
    serializer = KanbanSwitchBoardResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getKanbanWorkflow(
    machine: MachineEntity,
    profile: String?,
): KanbanWorkflowResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "plugins", "kanban", "workflow"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = KanbanWorkflowResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getKanbanBoard(
    machine: MachineEntity,
    board: String?,
    profile: String?,
    includeArchived: Boolean = false,
): KanbanBoardSnapshotResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "plugins", "kanban", "board"),
        listOf(
            "board" to board,
            "include_archived" to if (includeArchived) "true" else "false",
            "profile" to profile,
        ),
    ),
    method = "GET",
    bodyFactory = { null },
    serializer = KanbanBoardSnapshotResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getKanbanTaskDetail(
    machine: MachineEntity,
    taskId: String,
    board: String?,
    profile: String?,
): KanbanTaskDetailResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "plugins", "kanban", "tasks", taskId),
        listOf("board" to board, "profile" to profile),
    ),
    method = "GET",
    bodyFactory = { null },
    serializer = KanbanTaskDetailResponse.serializer(),
)

suspend fun HermesGatewayRestClient.createKanbanTask(
    machine: MachineEntity,
    board: String?,
    profile: String?,
    request: KanbanCreateTaskRequest,
): KanbanTaskMutationResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "plugins", "kanban", "tasks"),
        listOf("board" to board, "profile" to profile),
    ),
    method = "POST",
    bodyFactory = { encodeJsonBody(KanbanCreateTaskRequest.serializer(), request) },
    serializer = KanbanTaskMutationResponse.serializer(),
)

suspend fun HermesGatewayRestClient.updateKanbanTask(
    machine: MachineEntity,
    taskId: String,
    board: String?,
    profile: String?,
    request: KanbanUpdateTaskRequest,
): KanbanTaskMutationResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "plugins", "kanban", "tasks", taskId),
        listOf("board" to board, "profile" to profile),
    ),
    method = "PATCH",
    bodyFactory = { encodeJsonBody(KanbanUpdateTaskRequest.serializer(), request) },
    serializer = KanbanTaskMutationResponse.serializer(),
)

suspend fun HermesGatewayRestClient.deleteKanbanTask(
    machine: MachineEntity,
    taskId: String,
    board: String?,
    profile: String?,
): KanbanDeleteTaskResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "plugins", "kanban", "tasks", taskId),
        listOf("board" to board, "profile" to profile),
    ),
    method = "DELETE",
    bodyFactory = { null },
    serializer = KanbanDeleteTaskResponse.serializer(),
)

suspend fun HermesGatewayRestClient.addKanbanTaskComment(
    machine: MachineEntity,
    taskId: String,
    board: String?,
    profile: String?,
    body: String,
    author: String = "dashboard",
): GatewayOkResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "plugins", "kanban", "tasks", taskId, "comments"),
        listOf("board" to board, "profile" to profile),
    ),
    method = "POST",
    bodyFactory = {
        encodeJsonBody(
            KanbanAddCommentRequest.serializer(),
            KanbanAddCommentRequest(body = body, author = author),
        )
    },
    serializer = GatewayOkResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getKanbanTaskLog(
    machine: MachineEntity,
    taskId: String,
    board: String?,
    profile: String?,
    tail: Int = 12000,
): KanbanTaskLogResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "plugins", "kanban", "tasks", taskId, "log"),
        listOf("tail" to tail.toString(), "board" to board, "profile" to profile),
    ),
    method = "GET",
    bodyFactory = { null },
    serializer = KanbanTaskLogResponse.serializer(),
)

suspend fun HermesGatewayRestClient.dispatchKanbanBoard(
    machine: MachineEntity,
    board: String?,
    profile: String?,
    max: Int = 8,
): KanbanDispatchResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "plugins", "kanban", "dispatch"),
        listOf("max" to max.toString(), "board" to board, "profile" to profile),
    ),
    method = "POST",
    bodyFactory = { emptyRequestBody() },
    serializer = KanbanDispatchResponse.serializer(),
)
