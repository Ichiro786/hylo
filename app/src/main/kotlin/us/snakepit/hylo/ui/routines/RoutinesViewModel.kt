package us.snakepit.hylo.ui.routines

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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import us.snakepit.hylo.core.database.dao.AgentProfileDao
import us.snakepit.hylo.core.database.dao.MachineDao
import us.snakepit.hylo.core.database.entity.AgentProfileEntity
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.network.ConnectionStatus
import us.snakepit.hylo.core.network.GatewayNetworkError
import us.snakepit.hylo.core.network.GatewayNetworkException
import us.snakepit.hylo.core.network.GatewaySessionEngine
import us.snakepit.hylo.core.network.HermesGatewayRestClient
import us.snakepit.hylo.core.network.addKanbanTaskComment
import us.snakepit.hylo.core.network.cancelCronJob
import us.snakepit.hylo.core.network.createCronJob
import us.snakepit.hylo.core.network.createKanbanBoard
import us.snakepit.hylo.core.network.createKanbanTask
import us.snakepit.hylo.core.network.deleteCronJob
import us.snakepit.hylo.core.network.deleteKanbanTask
import us.snakepit.hylo.core.network.dispatchKanbanBoard
import us.snakepit.hylo.core.network.getCronJobRuns
import us.snakepit.hylo.core.network.getKanbanBoard
import us.snakepit.hylo.core.network.getKanbanTaskDetail
import us.snakepit.hylo.core.network.getKanbanTaskLog
import us.snakepit.hylo.core.network.getKanbanWorkflow
import us.snakepit.hylo.core.network.instantiateCronBlueprint
import us.snakepit.hylo.core.network.listCronBlueprints
import us.snakepit.hylo.core.network.listCronDeliveryTargets
import us.snakepit.hylo.core.network.listCronJobs
import us.snakepit.hylo.core.network.listKanbanBoards
import us.snakepit.hylo.core.network.pauseCronJob
import us.snakepit.hylo.core.network.resumeCronJob
import us.snakepit.hylo.core.network.sendRpc
import us.snakepit.hylo.core.network.switchKanbanBoard
import us.snakepit.hylo.core.network.triggerCronJob
import us.snakepit.hylo.core.network.updateCronJob
import us.snakepit.hylo.core.network.updateKanbanTask
import us.snakepit.hylo.core.protocol.CronJobCreateRequest
import us.snakepit.hylo.core.protocol.CronJobItem
import us.snakepit.hylo.core.protocol.GatewayEvent
import us.snakepit.hylo.core.protocol.GatewayMethods
import us.snakepit.hylo.core.protocol.InboxListParams
import us.snakepit.hylo.core.protocol.InboxListResult
import us.snakepit.hylo.core.protocol.InboxReadParams
import us.snakepit.hylo.core.protocol.InboxReadResult
import us.snakepit.hylo.core.protocol.KanbanCreateBoardRequest
import us.snakepit.hylo.core.protocol.KanbanCreateTaskRequest
import us.snakepit.hylo.core.protocol.KanbanUpdateTaskRequest
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RoutinesViewModel @Inject constructor(
    private val machineDao: MachineDao,
    private val agentProfileDao: AgentProfileDao,
    private val restClient: HermesGatewayRestClient,
    private val gatewaySessionEngine: GatewaySessionEngine,
) : ViewModel() {

    private val primaryMachineFlow = machineDao.observePrimaryMachine()

    private val profilesFlow = primaryMachineFlow
        .map { it?.machineId }
        .distinctUntilChanged()
        .flatMapLatest { machineId ->
            if (machineId == null) flowOf(emptyList()) else agentProfileDao.observeProfilesForMachine(machineId)
        }

    private val _state = MutableStateFlow(RoutinesUiState())

    val uiState: StateFlow<RoutinesUiState> = combine(
        primaryMachineFlow,
        profilesFlow,
        _state,
    ) { machine, profiles, local ->
        val activeProfile = machine?.activeProfileName?.takeIf { it.isNotBlank() } ?: "default"
        local.copy(
            machine = machine,
            activeProfileName = activeProfile,
            profiles = profiles,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = RoutinesUiState(),
    )

    private var currentMachine: MachineEntity? = null

    init {
        viewModelScope.launch {
            primaryMachineFlow
                .distinctUntilChanged { a, b ->
                    a?.machineId == b?.machineId && a?.activeProfileName == b?.activeProfileName
                }
                .collect { machine ->
                    currentMachine = machine
                    if (machine != null) {
                        refreshActiveTab(machine)
                    }
                }
        }

        // Refresh WS-backed Inbox whenever WebSocket transitions to Connected.
        viewModelScope.launch {
            gatewaySessionEngine.connectionState
                .map { it is ConnectionStatus.Connected }
                .distinctUntilChanged()
                .collect { connected ->
                    val machine = currentMachine
                    if (connected && machine != null) {
                        refreshInbox(silent = true)
                    }
                }
        }

        // Live refresh Cron Jobs & Inbox when server pushes `cron.changed` (debounced to coalesce bursts).
        viewModelScope.launch {
            var cronRefreshJob: Job? = null
            gatewaySessionEngine.events.collect { envelope ->
                if (envelope.event is GatewayEvent.CronChanged) {
                    val machine = currentMachine ?: return@collect
                    cronRefreshJob?.cancel()
                    cronRefreshJob = viewModelScope.launch {
                        delay(350L)
                        refreshCronJobs(machine, silent = true)
                        refreshInbox(silent = true)
                    }
                }
            }
        }
    }

    fun selectTab(tab: RoutinesHubTab) {
        _state.update { it.copy(selectedTab = tab, errorMessage = null) }
        val machine = currentMachine ?: return
        when (tab) {
            RoutinesHubTab.CRON -> viewModelScope.launch { refreshCronJobs(machine) }
            RoutinesHubTab.BLUEPRINTS -> viewModelScope.launch { refreshBlueprints(machine) }
            RoutinesHubTab.INBOX -> viewModelScope.launch { refreshInbox() }
            RoutinesHubTab.KANBAN -> viewModelScope.launch { refreshKanban(machine) }
        }
    }

    fun refreshCurrentTab() {
        val machine = currentMachine ?: return
        viewModelScope.launch { refreshActiveTab(machine) }
    }

    fun clearBanner() {
        _state.update { it.copy(bannerMessage = null, errorMessage = null) }
    }

    private suspend fun refreshActiveTab(machine: MachineEntity) {
        when (_state.value.selectedTab) {
            RoutinesHubTab.CRON -> {
                refreshCronJobs(machine)
                refreshInbox(silent = true)
            }
            RoutinesHubTab.BLUEPRINTS -> refreshBlueprints(machine)
            RoutinesHubTab.INBOX -> refreshInbox()
            RoutinesHubTab.KANBAN -> refreshKanban(machine)
        }
    }

    // ── Pillar 1: Cron Routines CRUD, Controls & Runs ────────────────────────────────────────────

    private suspend fun refreshCronJobs(
        machine: MachineEntity,
        silent: Boolean = false,
    ) {
        if (!silent) {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
        }
        try {
            val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
            coroutineScope {
                val jobsDeferred = async { restClient.listCronJobs(machine, profile = "all") }
                val targetsDeferred = async {
                    runCatching { restClient.listCronDeliveryTargets(machine, profile = profile) }.getOrNull()
                }
                val jobs = jobsDeferred.await()
                val targets = targetsDeferred.await()?.targets.orEmpty()
                _state.update {
                    it.copy(
                        isLoading = false,
                        cronJobs = jobs,
                        deliveryTargets = if (targets.isNotEmpty()) targets else it.deliveryTargets,
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            _state.update {
                it.copy(
                    isLoading = false,
                    errorMessage = if (silent) it.errorMessage else (err.message ?: "Failed to load cron jobs."),
                )
            }
        }
    }

    fun createCronRoutine(
        name: String,
        schedule: String,
        prompt: String,
        deliver: String,
        model: String? = null,
        workdir: String? = null,
        onComplete: () -> Unit = {},
    ) {
        val machine = currentMachine ?: return
        val trimmedSchedule = schedule.trim()
        if (trimmedSchedule.isBlank()) {
            _state.update { it.copy(errorMessage = "Schedule expression is required.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val created = restClient.createCronJob(
                    machine = machine,
                    profile = profile,
                    request = CronJobCreateRequest(
                        schedule = trimmedSchedule,
                        prompt = prompt.trim(),
                        name = name.trim(),
                        deliver = deliver.trim().ifBlank { "local" },
                        model = model?.trim()?.takeIf { it.isNotBlank() },
                        workdir = workdir?.trim()?.takeIf { it.isNotBlank() },
                    ),
                )
                _state.update {
                    it.copy(
                        isBusy = false,
                        bannerMessage = "Created routine '${created.displayTitle}'.",
                    )
                }
                refreshCronJobs(machine, silent = true)
                onComplete()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update { it.copy(isBusy = false, errorMessage = err.message ?: "Could not create routine.") }
            }
        }
    }

    fun updateCronRoutine(
        job: CronJobItem,
        name: String,
        schedule: String,
        prompt: String,
        deliver: String,
        onComplete: () -> Unit = {},
    ) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val updates = buildJsonObject {
                    put("name", JsonPrimitive(name.trim()))
                    if (schedule.isNotBlank()) put("schedule", JsonPrimitive(schedule.trim()))
                    put("prompt", JsonPrimitive(prompt.trim()))
                    if (deliver.isNotBlank()) put("deliver", JsonPrimitive(deliver.trim()))
                }
                val updated = restClient.updateCronJob(
                    machine = machine,
                    jobId = job.id,
                    profile = job.effectiveProfile,
                    updates = updates,
                )
                _state.update {
                    it.copy(
                        isBusy = false,
                        bannerMessage = "Updated '${updated.displayTitle}'.",
                    )
                }
                refreshCronJobs(machine, silent = true)
                onComplete()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update { it.copy(isBusy = false, errorMessage = err.message ?: "Could not update routine.") }
            }
        }
    }

    fun pauseOrResumeCronRoutine(job: CronJobItem) {
        val machine = currentMachine ?: return
        val shouldResume = !job.enabled || job.state.equals("paused", ignoreCase = true)
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val updated = if (shouldResume) {
                    restClient.resumeCronJob(machine, job.id, job.effectiveProfile)
                } else {
                    restClient.pauseCronJob(machine, job.id, job.effectiveProfile)
                }
                _state.update {
                    it.copy(
                        isBusy = false,
                        bannerMessage = if (shouldResume) {
                            "Resumed '${updated.displayTitle}'."
                        } else {
                            "Paused '${updated.displayTitle}'."
                        },
                    )
                }
                refreshCronJobs(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update { it.copy(isBusy = false, errorMessage = err.message ?: "Routine state update failed.") }
            }
        }
    }

    fun triggerCronRoutine(job: CronJobItem) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val updated = restClient.triggerCronJob(machine, job.id, job.effectiveProfile)
                _state.update {
                    it.copy(
                        isBusy = false,
                        bannerMessage = "Triggered '${updated.displayTitle}'.",
                    )
                }
                refreshCronJobs(machine, silent = true)
                refreshInbox(silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update { it.copy(isBusy = false, errorMessage = err.message ?: "Could not trigger routine.") }
            }
        }
    }

    fun cancelCronRoutine(job: CronJobItem) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val result = restClient.cancelCronJob(machine, job.id, job.effectiveProfile)
                _state.update {
                    it.copy(
                        isBusy = false,
                        bannerMessage = result.detail.ifBlank {
                            if (result.cancelled) "Cancelled running execution." else "No active run to cancel."
                        },
                    )
                }
                refreshCronJobs(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update { it.copy(isBusy = false, errorMessage = err.message ?: "Cancel request failed.") }
            }
        }
    }

    fun deleteCronRoutine(job: CronJobItem) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                restClient.deleteCronJob(machine, job.id, job.effectiveProfile)
                _state.update {
                    it.copy(
                        isBusy = false,
                        bannerMessage = "Deleted '${job.displayTitle}'.",
                    )
                }
                refreshCronJobs(machine, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update { it.copy(isBusy = false, errorMessage = err.message ?: "Could not delete routine.") }
            }
        }
    }

    fun openCronJobRuns(job: CronJobItem) {
        val machine = currentMachine ?: return
        _state.update {
            it.copy(
                selectedJobForRuns = job,
                selectedJobRuns = emptyList(),
                isLoadingRuns = true,
                errorMessage = null,
            )
        }
        viewModelScope.launch {
            try {
                val response = restClient.getCronJobRuns(
                    machine = machine,
                    jobId = job.id,
                    profile = job.effectiveProfile,
                    limit = 25,
                )
                _state.update {
                    it.copy(
                        selectedJobRuns = response.runs,
                        isLoadingRuns = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update {
                    it.copy(
                        isLoadingRuns = false,
                        errorMessage = err.message ?: "Failed to load run history.",
                    )
                }
            }
        }
    }

    fun closeCronJobRuns() {
        _state.update { it.copy(selectedJobForRuns = null, selectedJobRuns = emptyList(), isLoadingRuns = false) }
    }

    // ── Pillar 1B: Automation Blueprints ─────────────────────────────────────────────────────────

    private suspend fun refreshBlueprints(machine: MachineEntity) {
        _state.update { it.copy(isLoading = true, errorMessage = null) }
        try {
            val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
            val response = restClient.listCronBlueprints(machine, profile = profile)
            _state.update {
                it.copy(
                    isLoading = false,
                    blueprints = response.blueprints,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            _state.update {
                it.copy(
                    isLoading = false,
                    errorMessage = err.message ?: "Failed to load automation blueprints.",
                )
            }
        }
    }

    fun setBlueprintCategoryFilter(category: String?) {
        _state.update { it.copy(blueprintCategoryFilter = category) }
    }

    fun instantiateBlueprint(
        blueprintKey: String,
        values: Map<String, String>,
        onComplete: () -> Unit = {},
    ) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val jsonValues = JsonObject(
                    values
                        .filterValues { it.isNotBlank() }
                        .mapValues { (_, v) -> JsonPrimitive(v.trim()) },
                )
                val created = restClient.instantiateCronBlueprint(
                    machine = machine,
                    profile = profile,
                    blueprintKey = blueprintKey,
                    values = jsonValues,
                )
                _state.update {
                    it.copy(
                        isBusy = false,
                        bannerMessage = "Scheduled blueprint '${created.displayTitle}'.",
                        selectedTab = RoutinesHubTab.CRON,
                    )
                }
                refreshCronJobs(machine, silent = true)
                onComplete()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = err.message ?: "Could not instantiate blueprint.",
                    )
                }
            }
        }
    }

    // ── Pillar 1C: Execution Inbox (WS `inbox.list` / `inbox.read`) ──────────────────────────────

    private suspend fun refreshInbox(silent: Boolean = false) {
        val machine = currentMachine ?: return
        if (!silent) {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
        }
        try {
            val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
            val result = gatewaySessionEngine.sendRpc<InboxListParams, InboxListResult>(
                machineId = machine.machineId,
                method = GatewayMethods.INBOX_LIST,
                params = InboxListParams(profile = profile, limit = 50),
            )
            _state.update {
                it.copy(
                    isLoading = false,
                    inboxItems = result.items,
                    unreadInboxCount = result.unreadCount,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            _state.update {
                it.copy(
                    isLoading = false,
                    errorMessage = if (silent) it.errorMessage else (err.message ?: "Failed to load inbox."),
                )
            }
        }
    }

    fun markInboxItemRead(sessionId: String, read: Boolean = true) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val result = gatewaySessionEngine.sendRpc<InboxReadParams, InboxReadResult>(
                    machineId = machine.machineId,
                    method = GatewayMethods.INBOX_READ,
                    params = InboxReadParams(profile = profile, sessionId = sessionId, read = read),
                )
                _state.update { current ->
                    val updatedItems = current.inboxItems.map { item ->
                        if (item.sessionId == result.sessionId) item.copy(unread = result.unread) else item
                    }
                    current.copy(
                        inboxItems = updatedItems,
                        unreadInboxCount = updatedItems.count { it.unread },
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update { it.copy(errorMessage = err.message ?: "Could not update inbox state.") }
            }
        }
    }

    // ── Pillar 2: Native Kanban Board (`/api/plugins/kanban/*`) ──────────────────────────────────

    private suspend fun refreshKanban(
        machine: MachineEntity,
        boardOverride: String? = null,
        silent: Boolean = false,
    ) {
        if (!silent) {
            _state.update { it.copy(isLoading = true, errorMessage = null, kanbanUnavailableReason = null) }
        }
        try {
            val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
            val boardsResp = restClient.listKanbanBoards(machine, profile = profile)
            val resolvedBoard = boardOverride
                ?: _state.value.activeBoardSlug.takeIf { slug ->
                    boardsResp.boards.any { it.slug == slug }
                }
                ?: boardsResp.current.ifBlank { "default" }

            coroutineScope {
                val workflowDeferred = async {
                    runCatching { restClient.getKanbanWorkflow(machine, profile = profile) }.getOrNull()
                }
                val snapshotDeferred = async {
                    restClient.getKanbanBoard(machine, board = resolvedBoard, profile = profile)
                }
                val workflow = workflowDeferred.await()
                val snapshot = snapshotDeferred.await()
                _state.update {
                    it.copy(
                        isLoading = false,
                        kanbanBoards = boardsResp.boards,
                        activeBoardSlug = resolvedBoard,
                        kanbanWorkflow = workflow ?: it.kanbanWorkflow,
                        kanbanColumns = snapshot.columns,
                        kanbanAssignees = snapshot.assignees,
                        kanbanUnavailableReason = null,
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (netEx: GatewayNetworkException) {
            val http = netEx.error as? GatewayNetworkError.HttpStatus
            if (http != null && (http.statusCode == 404 || http.statusCode == 503)) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        kanbanUnavailableReason = "Kanban plugin is not enabled on this Hermes host.",
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = netEx.message ?: "Failed to load Kanban board.",
                    )
                }
            }
        } catch (err: Throwable) {
            _state.update {
                it.copy(
                    isLoading = false,
                    errorMessage = err.message ?: "Failed to load Kanban board.",
                )
            }
        }
    }

    fun selectKanbanBoard(slug: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, errorMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                restClient.switchKanbanBoard(machine, slug = slug, profile = profile)
                _state.update { it.copy(isBusy = false, activeBoardSlug = slug) }
                refreshKanban(machine, boardOverride = slug)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update { it.copy(isBusy = false, errorMessage = err.message ?: "Could not switch board.") }
            }
        }
    }

    fun createKanbanBoard(
        slug: String,
        name: String,
        description: String,
        onComplete: () -> Unit = {},
    ) {
        val machine = currentMachine ?: return
        val normalizedSlug = slug.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "-")
        if (normalizedSlug.isBlank()) {
            _state.update { it.copy(errorMessage = "Board slug is required.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val created = restClient.createKanbanBoard(
                    machine = machine,
                    profile = profile,
                    request = KanbanCreateBoardRequest(
                        slug = normalizedSlug,
                        name = name.trim().takeIf { it.isNotBlank() },
                        description = description.trim().takeIf { it.isNotBlank() },
                        switch = true,
                    ),
                )
                val nextBoard = created.current.ifBlank { normalizedSlug }
                _state.update {
                    it.copy(
                        isBusy = false,
                        activeBoardSlug = nextBoard,
                        bannerMessage = "Created board '$nextBoard'.",
                    )
                }
                refreshKanban(machine, boardOverride = nextBoard, silent = true)
                onComplete()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update { it.copy(isBusy = false, errorMessage = err.message ?: "Could not create board.") }
            }
        }
    }

    fun createKanbanTask(
        title: String,
        body: String,
        assignee: String?,
        priority: Int,
        onComplete: () -> Unit = {},
    ) {
        val machine = currentMachine ?: return
        val trimmedTitle = title.trim()
        if (trimmedTitle.isBlank()) {
            _state.update { it.copy(errorMessage = "Task title is required.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val board = _state.value.activeBoardSlug
                val created = restClient.createKanbanTask(
                    machine = machine,
                    board = board,
                    profile = profile,
                    request = KanbanCreateTaskRequest(
                        title = trimmedTitle,
                        body = body.trim().takeIf { it.isNotBlank() },
                        assignee = assignee?.trim()?.takeIf { it.isNotBlank() },
                        priority = priority,
                    ),
                )
                _state.update {
                    it.copy(
                        isBusy = false,
                        bannerMessage = created.warning?.takeIf { w -> w.isNotBlank() }
                            ?: "Added task '${created.task?.title ?: trimmedTitle}'.",
                    )
                }
                refreshKanban(machine, boardOverride = board, silent = true)
                onComplete()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update { it.copy(isBusy = false, errorMessage = err.message ?: "Could not create task.") }
            }
        }
    }

    fun moveKanbanTask(taskId: String, targetStatus: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val board = _state.value.activeBoardSlug
                val updated = restClient.updateKanbanTask(
                    machine = machine,
                    taskId = taskId,
                    board = board,
                    profile = profile,
                    request = KanbanUpdateTaskRequest(status = targetStatus),
                )
                _state.update {
                    it.copy(
                        isBusy = false,
                        bannerMessage = "Moved task to '$targetStatus'.",
                        selectedTaskDetail = it.selectedTaskDetail?.let { detail ->
                            if (detail.task?.id == taskId && updated.task != null) {
                                detail.copy(task = updated.task)
                            } else {
                                detail
                            }
                        },
                    )
                }
                refreshKanban(machine, boardOverride = board, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update { it.copy(isBusy = false, errorMessage = err.message ?: "Could not move task.") }
            }
        }
    }

    fun updateKanbanTaskDetails(
        taskId: String,
        title: String,
        body: String,
        assignee: String?,
        priority: Int,
    ) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val board = _state.value.activeBoardSlug
                restClient.updateKanbanTask(
                    machine = machine,
                    taskId = taskId,
                    board = board,
                    profile = profile,
                    request = KanbanUpdateTaskRequest(
                        title = title.trim(),
                        body = body.trim(),
                        assignee = assignee?.trim().orEmpty(),
                        priority = priority,
                    ),
                )
                _state.update { it.copy(isBusy = false, bannerMessage = "Saved task changes.") }
                openKanbanTaskDetail(taskId)
                refreshKanban(machine, boardOverride = board, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update { it.copy(isBusy = false, errorMessage = err.message ?: "Could not update task.") }
            }
        }
    }

    fun deleteKanbanTask(taskId: String) {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val board = _state.value.activeBoardSlug
                restClient.deleteKanbanTask(machine, taskId = taskId, board = board, profile = profile)
                _state.update {
                    it.copy(
                        isBusy = false,
                        selectedTaskDetail = null,
                        selectedTaskLog = null,
                        bannerMessage = "Deleted task.",
                    )
                }
                refreshKanban(machine, boardOverride = board, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update { it.copy(isBusy = false, errorMessage = err.message ?: "Could not delete task.") }
            }
        }
    }

    fun openKanbanTaskDetail(taskId: String) {
        val machine = currentMachine ?: return
        _state.update { it.copy(isLoadingTaskDetail = true, selectedTaskLog = null, errorMessage = null) }
        viewModelScope.launch {
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val board = _state.value.activeBoardSlug
                val detail = restClient.getKanbanTaskDetail(
                    machine = machine,
                    taskId = taskId,
                    board = board,
                    profile = profile,
                )
                _state.update {
                    it.copy(
                        selectedTaskDetail = detail,
                        isLoadingTaskDetail = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update {
                    it.copy(
                        isLoadingTaskDetail = false,
                        errorMessage = err.message ?: "Failed to load task details.",
                    )
                }
            }
        }
    }

    fun closeKanbanTaskDetail() {
        _state.update {
            it.copy(
                selectedTaskDetail = null,
                selectedTaskLog = null,
                isLoadingTaskDetail = false,
                isLoadingTaskLog = false,
            )
        }
    }

    fun addKanbanComment(taskId: String, commentBody: String) {
        val machine = currentMachine ?: return
        val trimmed = commentBody.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, errorMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val board = _state.value.activeBoardSlug
                restClient.addKanbanTaskComment(
                    machine = machine,
                    taskId = taskId,
                    board = board,
                    profile = profile,
                    body = trimmed,
                )
                _state.update { it.copy(isBusy = false, bannerMessage = "Comment added.") }
                openKanbanTaskDetail(taskId)
                refreshKanban(machine, boardOverride = board, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update { it.copy(isBusy = false, errorMessage = err.message ?: "Failed to post comment.") }
            }
        }
    }

    fun loadKanbanTaskLog(taskId: String) {
        val machine = currentMachine ?: return
        _state.update { it.copy(isLoadingTaskLog = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val board = _state.value.activeBoardSlug
                val log = restClient.getKanbanTaskLog(
                    machine = machine,
                    taskId = taskId,
                    board = board,
                    profile = profile,
                )
                _state.update { it.copy(selectedTaskLog = log, isLoadingTaskLog = false) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update {
                    it.copy(
                        isLoadingTaskLog = false,
                        errorMessage = err.message ?: "Failed to load task worker log.",
                    )
                }
            }
        }
    }

    fun dispatchKanbanBoard() {
        val machine = currentMachine ?: return
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, errorMessage = null, bannerMessage = null) }
            try {
                val profile = machine.activeProfileName.takeIf { it.isNotBlank() } ?: "default"
                val board = _state.value.activeBoardSlug
                val result = restClient.dispatchKanbanBoard(machine, board = board, profile = profile)
                _state.update {
                    it.copy(
                        isBusy = false,
                        bannerMessage = if (result.spawnedCount > 0) {
                            "Dispatched ${result.spawnedCount} ready task(s)."
                        } else {
                            "Dispatch tick completed (no new tasks spawned)."
                        },
                    )
                }
                refreshKanban(machine, boardOverride = board, silent = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _state.update { it.copy(isBusy = false, errorMessage = err.message ?: "Dispatch failed.") }
            }
        }
    }
}
