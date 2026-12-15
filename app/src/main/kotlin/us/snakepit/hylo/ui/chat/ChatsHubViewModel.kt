package us.snakepit.hylo.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import us.snakepit.hylo.BuildConfig
import us.snakepit.hylo.core.database.dao.AgentProfileDao
import us.snakepit.hylo.core.database.dao.MachineDao
import us.snakepit.hylo.core.database.dao.SessionSummaryDao
import us.snakepit.hylo.core.database.entity.AgentIdentityDefaults
import us.snakepit.hylo.core.database.entity.AgentProfileEntity
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.database.entity.SessionSummaryEntity
import us.snakepit.hylo.core.designsystem.component.AgentShapeId
import us.snakepit.hylo.core.genui.state.GenUiLivingBoardRegistry
import us.snakepit.hylo.core.network.ConnectionStatus
import us.snakepit.hylo.core.network.GatewaySessionEngine
import us.snakepit.hylo.core.network.sendRpc
import us.snakepit.hylo.core.protocol.CanonicalClientIdentity
import us.snakepit.hylo.core.protocol.CanonicalCreateParams
import us.snakepit.hylo.core.protocol.CanonicalListParams
import us.snakepit.hylo.core.protocol.CanonicalListResult
import us.snakepit.hylo.core.protocol.CanonicalSessionListRow
import us.snakepit.hylo.core.protocol.CanonicalSnapshot
import us.snakepit.hylo.core.protocol.GatewayEvent
import us.snakepit.hylo.core.protocol.GatewayMethods
import us.snakepit.hylo.core.protocol.JsonRpcErrorCodes
import us.snakepit.hylo.core.protocol.SessionArchiveParams
import us.snakepit.hylo.core.protocol.SessionArchiveResult
import us.snakepit.hylo.core.protocol.SessionDeleteParams
import us.snakepit.hylo.core.protocol.SessionDeleteResult
import us.snakepit.hylo.core.protocol.SessionMutateParams
import us.snakepit.hylo.core.protocol.SessionMutateResult
import us.snakepit.hylo.core.protocol.SessionTitleParams
import us.snakepit.hylo.core.protocol.SessionTitleResult
import java.util.UUID
import javax.inject.Inject
import kotlin.math.roundToLong

private data class LocalRosterTransientState(
    val searchQuery: String = "",
    val showCronSessions: Boolean = false,
    val showBotSessions: Boolean = false,
    val showOtherProfiles: Boolean = false,
    val showArchivedSessions: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingOlder: Boolean = false,
    val nextCursor: String? = null,
    val isCreatingSession: Boolean = false,
    val statusNotice: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class ChatsHubViewModel @Inject constructor(
    private val machineDao: MachineDao,
    private val agentProfileDao: AgentProfileDao,
    private val sessionSummaryDao: SessionSummaryDao,
    private val gatewaySessionEngine: GatewaySessionEngine,
    private val genUiLivingBoardRegistry: GenUiLivingBoardRegistry,
) : ViewModel() {

    private val transientState = MutableStateFlow(LocalRosterTransientState())
    private val primaryMachineFlow: StateFlow<MachineEntity?> = machineDao.observePrimaryMachine()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = null,
        )

    private val profilesFlow = primaryMachineFlow
        .map { it?.machineId }
        .distinctUntilChanged()
        .flatMapLatest { machineId ->
            if (machineId.isNullOrBlank()) {
                flowOf(emptyList<AgentProfileEntity>())
            } else {
                agentProfileDao.observeProfilesForMachine(machineId)
            }
        }

    private val activeRosterFlow = combine(
        primaryMachineFlow.map { machine ->
            machine?.let { it.machineId to it.activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME } }
        }.distinctUntilChanged(),
        transientState.map { it.showOtherProfiles to it.showArchivedSessions }.distinctUntilChanged(),
    ) { target, filters ->
        target to filters
    }.flatMapLatest { (target, filters) ->
        val (showOtherProfiles, showArchived) = filters
        if (target == null) {
            flowOf(emptyList())
        } else if (showArchived) {
            if (showOtherProfiles) {
                sessionSummaryDao.observeArchivedRosterAllProfiles(machineId = target.first)
            } else {
                sessionSummaryDao.observeArchivedRoster(
                    machineId = target.first,
                    profileName = target.second,
                )
            }
        } else if (showOtherProfiles) {
            sessionSummaryDao.observeActiveRosterAllProfiles(machineId = target.first)
        } else {
            sessionSummaryDao.observeActiveRoster(
                machineId = target.first,
                profileName = target.second,
            )
        }
    }

    val uiState: StateFlow<ChatsHubUiState> = combine(
        primaryMachineFlow,
        profilesFlow,
        activeRosterFlow,
        transientState,
    ) { primaryMachine, profiles, allActiveSessions, transient ->
        val profileName = primaryMachine?.activeProfileName
            ?.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
            ?: MachineEntity.DEFAULT_PROFILE_NAME
        val activeProfile = profiles.firstOrNull { it.profileName == profileName }
            ?: profiles.firstOrNull()
        val displayName = activeProfile?.displayName?.takeIf { it.isNotBlank() }
            ?: profileName.replaceFirstChar { it.uppercase() }
        val shapeId = AgentShapeId.fromIdOrDefault(
            activeProfile?.shapeId ?: AgentIdentityDefaults.defaultShapeIdForProfile(profileName),
        )

        val queryTrimmed = transient.searchQuery.trim()
        val categoryFiltered = allActiveSessions.filter { row ->
            val profileMatches = transient.showOtherProfiles || row.profileName == profileName
            val cronAllowed = transient.showCronSessions || !SessionCategoryClassifier.isCron(row)
            val botAllowed = transient.showOtherProfiles || !SessionCategoryClassifier.isBot(row)
            profileMatches && cronAllowed && botAllowed
        }
        val filtered = if (queryTrimmed.isEmpty()) {
            categoryFiltered
        } else {
            categoryFiltered.filter { row ->
                row.title.contains(queryTrimmed, ignoreCase = true) ||
                    row.preview.contains(queryTrimmed, ignoreCase = true) ||
                    row.lastReply.contains(queryTrimmed, ignoreCase = true) ||
                    row.gitBranch?.contains(queryTrimmed, ignoreCase = true) == true ||
                    row.cwd?.contains(queryTrimmed, ignoreCase = true) == true ||
                    row.profileName.contains(queryTrimmed, ignoreCase = true) ||
                    row.sessionId.contains(queryTrimmed, ignoreCase = true)
            }
        }

        ChatsHubUiState(
            machineId = primaryMachine?.machineId.orEmpty(),
            machineDisplayName = primaryMachine?.displayName ?: "Hermes host",
            activeProfileName = profileName,
            activeAgentDisplayName = displayName,
            activeAgentShapeId = shapeId,
            profiles = profiles,
            searchQuery = transient.searchQuery,
            showCronSessions = transient.showCronSessions,
            showBotSessions = transient.showBotSessions,
            showOtherProfiles = transient.showOtherProfiles,
            showArchivedSessions = transient.showArchivedSessions,
            pinnedSessions = filtered.filter { it.isPinned },
            sessions = filtered,
            isLoading = transient.isLoading,
            isLoadingOlder = transient.isLoadingOlder,
            nextCursor = transient.nextCursor,
            isCreatingSession = transient.isCreatingSession,
            statusNotice = transient.statusNotice,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ChatsHubUiState(),
    )

    init {
        // Refresh live + stored sessions whenever machine, profile, or Connected status settles.
        viewModelScope.launch {
            combine(
                primaryMachineFlow.map { m ->
                    m?.let { it.machineId to it.activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME } }
                }.distinctUntilChanged(),
                gatewaySessionEngine.connectionState.map { it is ConnectionStatus.Connected }.distinctUntilChanged(),
                transientState
                    .map { it.searchQuery.trim() }
                    .distinctUntilChanged()
                    .debounce { query -> if (query.isEmpty()) 0L else 180L },
                transientState.map { it.showOtherProfiles }.distinctUntilChanged(),
                profilesFlow.map { list -> list.map { it.profileName } }.distinctUntilChanged(),
            ) { target, isConnected, query, showOtherProfiles, profileNames ->
                RosterFetchRequest(
                    target = target,
                    isConnected = isConnected,
                    query = query,
                    showOtherProfiles = showOtherProfiles,
                    profileNames = profileNames,
                )
            }.collectLatest { req ->
                if (req.target != null && req.isConnected) {
                    val siblingProfiles = if (req.showOtherProfiles) {
                        req.profileNames.filterNot { it == req.target.second }
                    } else {
                        emptyList()
                    }
                    fetchAndMergeRoster(
                        machineId = req.target.first,
                        profileName = req.target.second,
                        query = req.query.takeIf { it.isNotBlank() },
                        siblingProfiles = siblingProfiles,
                    )
                }
            }
        }

        // React to live gateway events that mutate session titles, running badges, or roster changes.
        viewModelScope.launch {
            gatewaySessionEngine.events.collect { envelope ->
                val machine = primaryMachineFlow.value ?: return@collect
                val machineId = machine.machineId
                val profileName = machine.activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
                val sid = envelope.sessionId.orEmpty()

                when (val event = envelope.event) {
                    is GatewayEvent.SessionTitle -> {
                        val sanitized = SessionTitleGenerator.sanitizeTitle(event.payload.title)
                        val targetProfile = event.payload.profile?.takeIf { it.isNotBlank() }
                        val candidateIds = buildSet {
                            addAll(event.payload.candidateSessionIds())
                            if (sid.isNotBlank()) add(sid)
                        }
                        if (sanitized.isNotEmpty() && candidateIds.isNotEmpty()) {
                            for (targetSid in candidateIds) {
                                if (targetProfile != null) {
                                    sessionSummaryDao.updateTitle(
                                        machineId = machineId,
                                        profileName = targetProfile,
                                        sessionId = targetSid,
                                        title = sanitized,
                                    )
                                } else {
                                    sessionSummaryDao.updateTitleAcrossProfiles(
                                        machineId = machineId,
                                        sessionId = targetSid,
                                        title = sanitized,
                                    )
                                }
                            }
                        }
                    }

                    is GatewayEvent.Unknown -> {
                        if ((event.name == "session.updated" || event.name == "session.info") && sid.isNotBlank()) {
                            val obj = event.rawPayload as? JsonObject
                            val rawTitle = (obj?.get("title") as? JsonPrimitive)?.contentOrNull
                                ?: ((obj?.get("payload") as? JsonObject)?.get("title") as? JsonPrimitive)?.contentOrNull
                            val sanitized = rawTitle?.let(SessionTitleGenerator::sanitizeTitle).orEmpty()
                            if (sanitized.isNotEmpty() && !SessionTitleGenerator.isUntitledSessionTitle(sanitized, sid)) {
                                val targetProfile = (obj?.get("profile") as? JsonPrimitive)?.contentOrNull
                                    ?.takeIf { it.isNotBlank() }
                                if (targetProfile != null) {
                                    sessionSummaryDao.updateTitle(
                                        machineId = machineId,
                                        profileName = targetProfile,
                                        sessionId = sid,
                                        title = sanitized,
                                    )
                                } else {
                                    sessionSummaryDao.updateTitleAcrossProfiles(
                                        machineId = machineId,
                                        sessionId = sid,
                                        title = sanitized,
                                    )
                                }
                            }
                        }
                    }

                    is GatewayEvent.MessageStart -> {
                        if (sid.isNotBlank()) {
                            sessionSummaryDao.setRunning(
                                machineId = machineId,
                                profileName = profileName,
                                sessionId = sid,
                                isRunning = true,
                            )
                        }
                    }

                    is GatewayEvent.MessageComplete -> {
                        if (sid.isNotBlank()) {
                            sessionSummaryDao.setRunning(
                                machineId = machineId,
                                profileName = profileName,
                                sessionId = sid,
                                isRunning = false,
                            )
                        }
                    }

                    is GatewayEvent.SessionsChanged -> {
                        val deletedForProfile = event.payload.changes
                            .orEmpty()
                            .filter { it.profile.isBlank() || it.profile == profileName }
                            .flatMap { it.deletedIds.orEmpty() }
                        for (deletedId in deletedForProfile) {
                            sessionSummaryDao.deleteSession(machineId, profileName, deletedId)
                        }
                        if (gatewaySessionEngine.connectionState.value is ConnectionStatus.Connected) {
                            fetchAndMergeRoster(
                                machineId = machineId,
                                profileName = profileName,
                                query = transientState.value.searchQuery.trim().takeIf { it.isNotBlank() },
                            )
                        }
                    }

                    else -> Unit
                }
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        transientState.update { it.copy(searchQuery = query) }
    }

    fun clearSearchQuery() {
        transientState.update { it.copy(searchQuery = "") }
    }

    fun toggleShowCronSessions() {
        transientState.update { it.copy(showCronSessions = !it.showCronSessions) }
    }

    fun toggleShowBotSessions() {
        transientState.update { it.copy(showBotSessions = !it.showBotSessions) }
    }

    fun toggleShowOtherProfiles() {
        transientState.update { it.copy(showOtherProfiles = !it.showOtherProfiles) }
    }

    fun toggleShowArchivedSessions() {
        transientState.update { it.copy(showArchivedSessions = !it.showArchivedSessions) }
    }

    fun dismissStatusNotice() {
        transientState.update { it.copy(statusNotice = null) }
    }

    fun refreshRoster() {
        val current = uiState.value
        if (current.machineId.isBlank()) return
        val siblingProfiles = if (current.showOtherProfiles) {
            current.profiles.map { it.profileName }.filterNot { it == current.activeProfileName }
        } else {
            emptyList()
        }
        viewModelScope.launch {
            fetchAndMergeRoster(
                machineId = current.machineId,
                profileName = current.activeProfileName,
                query = current.searchQuery.trim().takeIf { it.isNotBlank() },
                siblingProfiles = siblingProfiles,
            )
        }
    }

    fun loadOlderSessions() {
        val current = uiState.value
        val cursor = current.nextCursor?.takeIf { it.isNotBlank() } ?: return
        if (current.machineId.isBlank() || current.isLoadingOlder) return

        viewModelScope.launch {
            transientState.update { it.copy(isLoadingOlder = true) }
            try {
                val page = gatewaySessionEngine.sendRpc<CanonicalListParams, CanonicalListResult>(
                    machineId = current.machineId,
                    method = GatewayMethods.SESSION_LIST,
                    params = CanonicalListParams(
                        profile = current.activeProfileName,
                        scope = "stored",
                        picker = true,
                        limit = DEFAULT_PAGE_LIMIT,
                        query = current.searchQuery.trim().takeIf { it.isNotBlank() },
                        cursor = cursor,
                    ),
                )
                val now = System.currentTimeMillis()
                val existingById = sessionSummaryDao
                    .listForProfile(current.machineId, current.activeProfileName, includeArchived = true)
                    .associateBy { it.sessionId }
                val mapped = page.sessions
                    .filter { it.effectiveSessionId.isNotBlank() }
                    .map { row ->
                        mergeRowWithExisting(
                            machineId = current.machineId,
                            profileName = current.activeProfileName,
                            storedRow = row,
                            liveRow = null,
                            existing = existingById[row.effectiveSessionId],
                            nowEpochMs = now,
                        )
                    }
                if (mapped.isNotEmpty()) {
                    sessionSummaryDao.upsertAll(mapped)
                }
                transientState.update {
                    it.copy(
                        isLoadingOlder = false,
                        nextCursor = page.nextCursor?.takeIf { c -> c.isNotBlank() },
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                transientState.update {
                    it.copy(
                        isLoadingOlder = false,
                        statusNotice = err.message ?: "Failed to load older sessions",
                    )
                }
            }
        }
    }

    fun togglePin(session: SessionSummaryEntity) {
        val nextPinned = !session.isPinned
        viewModelScope.launch {
            sessionSummaryDao.setPinned(
                machineId = session.machineId,
                profileName = session.profileName,
                sessionId = session.sessionId,
                isPinned = nextPinned,
            )
            try {
                sendRosterMutationWithConflictRetry(
                    machineId = session.machineId,
                    profileName = session.profileName,
                    sessionId = session.sessionId,
                    operation = "sidebar",
                    payload = JsonObject(mapOf("pinned" to JsonPrimitive(nextPinned))),
                    includeGeneration = false,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // Local pin persists even when the session is stored-only or socket is offline.
            }
        }
    }

    fun archiveSession(
        session: SessionSummaryEntity,
        onArchived: ((String) -> Unit)? = null,
    ) {
        archiveSessionById(
            machineId = session.machineId,
            sessionId = session.sessionId,
            profileName = session.profileName,
            onArchived = onArchived,
        )
    }

    fun unarchiveSession(session: SessionSummaryEntity) {
        archiveSessionById(
            machineId = session.machineId,
            sessionId = session.sessionId,
            profileName = session.profileName,
            archived = false,
        )
    }

    fun archiveSessionById(
        sessionId: String,
        profileName: String,
        machineId: String = uiState.value.machineId.ifBlank { primaryMachineFlow.value?.machineId.orEmpty() },
        archived: Boolean = true,
        onArchived: ((String) -> Unit)? = null,
    ) {
        if (machineId.isBlank() || sessionId.isBlank()) return
        val actionPast = if (archived) "Archived" else "Restored"
        viewModelScope.launch {
            sessionSummaryDao.setArchived(
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                isArchived = archived,
            )
            if (archived) {
                onArchived?.invoke(sessionId)
            }
            try {
                sendRosterMutationWithConflictRetry(
                    machineId = machineId,
                    profileName = profileName,
                    sessionId = sessionId,
                    operation = "archive",
                    payload = JsonObject(mapOf("archived" to JsonPrimitive(archived))),
                    includeGeneration = false,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (rpcEx: GatewaySessionEngine.GatewayRpcException) {
                if (rpcEx.rpcError.code == JsonRpcErrorCodes.METHOD_NOT_FOUND) {
                    try {
                        gatewaySessionEngine.sendRpc<SessionArchiveParams, SessionArchiveResult>(
                            machineId = machineId,
                            method = GatewayMethods.SESSION_ARCHIVE,
                            params = SessionArchiveParams(
                                sessionId = sessionId,
                                archived = archived,
                                profile = profileName,
                            ),
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (legacyErr: Throwable) {
                        transientState.update {
                            it.copy(
                                statusNotice = "$actionPast locally; host sync failed: ${legacyErr.message ?: "offline"}",
                            )
                        }
                    }
                } else {
                    transientState.update {
                        it.copy(
                            statusNotice = "$actionPast locally; host sync failed: ${rpcEx.message ?: "error"}",
                        )
                    }
                }
            } catch (err: Throwable) {
                transientState.update {
                    it.copy(
                        statusNotice = "$actionPast locally; host sync failed: ${err.message ?: "offline"}",
                    )
                }
            }
        }
    }

    fun renameSession(
        sessionId: String,
        profileName: String,
        newTitle: String,
    ) {
        val trimmed = newTitle.trim()
        val machineId = uiState.value.machineId.ifBlank { primaryMachineFlow.value?.machineId.orEmpty() }
        if (machineId.isBlank() || sessionId.isBlank() || trimmed.isEmpty()) return

        viewModelScope.launch {
            sessionSummaryDao.updateTitle(
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                title = trimmed,
            )
            try {
                val res = sendRosterMutationWithConflictRetry(
                    machineId = machineId,
                    profileName = profileName,
                    sessionId = sessionId,
                    operation = "rename",
                    payload = JsonObject(mapOf("title" to JsonPrimitive(trimmed))),
                    includeGeneration = false,
                )
                val confirmedTitle = res.title?.trim().orEmpty()
                if (confirmedTitle.isNotEmpty()) {
                    sessionSummaryDao.updateTitle(
                        machineId = machineId,
                        profileName = profileName,
                        sessionId = sessionId,
                        title = confirmedTitle,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (rpcEx: GatewaySessionEngine.GatewayRpcException) {
                if (rpcEx.rpcError.code == JsonRpcErrorCodes.METHOD_NOT_FOUND) {
                    try {
                        val legacyRes = gatewaySessionEngine.sendRpc<SessionTitleParams, SessionTitleResult>(
                            machineId = machineId,
                            method = GatewayMethods.SESSION_TITLE,
                            params = SessionTitleParams(
                                sessionId = sessionId,
                                profile = profileName,
                                title = trimmed,
                            ),
                        )
                        if (legacyRes.title.isNotBlank()) {
                            sessionSummaryDao.updateTitle(
                                machineId = machineId,
                                profileName = profileName,
                                sessionId = sessionId,
                                title = legacyRes.title,
                            )
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (legacyErr: Throwable) {
                        transientState.update {
                            it.copy(statusNotice = legacyErr.message ?: "Failed to rename session")
                        }
                    }
                } else {
                    transientState.update {
                        it.copy(statusNotice = rpcEx.message ?: "Failed to rename session")
                    }
                }
            } catch (err: Throwable) {
                transientState.update {
                    it.copy(statusNotice = err.message ?: "Failed to rename session")
                }
            }
        }
    }

    fun deleteSession(
        sessionId: String,
        profileName: String,
        onDeleted: ((String) -> Unit)? = null,
    ) {
        val machineId = uiState.value.machineId.ifBlank { primaryMachineFlow.value?.machineId.orEmpty() }
        if (machineId.isBlank() || sessionId.isBlank()) return

        viewModelScope.launch {
            var remoteDeleteSucceeded = false
            var errorNotice: String? = null
            try {
                sendRosterMutationWithConflictRetry(
                    machineId = machineId,
                    profileName = profileName,
                    sessionId = sessionId,
                    operation = "delete",
                    payload = JsonObject(emptyMap()),
                    includeGeneration = true,
                )
                remoteDeleteSucceeded = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (rpcEx: GatewaySessionEngine.GatewayRpcException) {
                val reason = rpcEx.errorReason()
                when {
                    rpcEx.rpcError.code == JsonRpcErrorCodes.METHOD_NOT_FOUND -> {
                        try {
                            gatewaySessionEngine.sendRpc<SessionDeleteParams, SessionDeleteResult>(
                                machineId = machineId,
                                method = GatewayMethods.SESSION_DELETE,
                                params = SessionDeleteParams(
                                    sessionId = sessionId,
                                    profile = profileName,
                                ),
                            )
                            remoteDeleteSucceeded = true
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (legacyErr: Throwable) {
                            val legacyRpc = legacyErr as? GatewaySessionEngine.GatewayRpcException
                            val legacyReason = legacyRpc?.errorReason()
                            errorNotice = if (legacyRpc?.rpcError?.code == 4023 ||
                                legacyReason == "cannot delete an active session"
                            ) {
                                "Can't delete a chat while it is running. Stop the turn first."
                            } else {
                                "Unable to delete session: ${legacyErr.message ?: "unknown error"}"
                            }
                        }
                    }

                    reason == "not_found" || rpcEx.rpcError.code == 4007 -> {
                        remoteDeleteSucceeded = true
                    }

                    reason == "session_busy" || rpcEx.rpcError.code == 4023 -> {
                        errorNotice = "Can't delete a chat while it is running. Stop the turn first."
                    }

                    reason == "session_pinned" -> {
                        errorNotice = "Unpin this session before deleting it."
                    }

                    else -> {
                        errorNotice = "Unable to delete session: ${rpcEx.message ?: reason}"
                    }
                }
            } catch (err: Throwable) {
                errorNotice = "Unable to delete session while offline: ${err.message ?: "not connected"}"
            }

            if (!remoteDeleteSucceeded) {
                transientState.update { it.copy(statusNotice = errorNotice) }
                return@launch
            }

            sessionSummaryDao.deleteSession(
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
            )
            gatewaySessionEngine.removeSessionCursor(machineId, sessionId)
            genUiLivingBoardRegistry.clearSession(sessionId)
            transientState.update { it.copy(statusNotice = null) }
            onDeleted?.invoke(sessionId)
        }
    }

    private suspend fun sendRosterMutationWithConflictRetry(
        machineId: String,
        profileName: String,
        sessionId: String,
        operation: String,
        payload: JsonObject,
        includeGeneration: Boolean = false,
    ): SessionMutateResult {
        suspend fun sendOnce(expectedRevision: Long, expectedGeneration: Long?): SessionMutateResult =
            gatewaySessionEngine.sendRpc(
                machineId = machineId,
                method = GatewayMethods.SESSION_MUTATE,
                params = SessionMutateParams(
                    sessionId = sessionId,
                    requestId = UUID.randomUUID().toString(),
                    expectedRevision = expectedRevision,
                    operation = operation,
                    payload = payload,
                    expectedGeneration = expectedGeneration,
                    profile = profileName,
                ),
            )

        return try {
            sendOnce(
                expectedRevision = 0L,
                expectedGeneration = if (includeGeneration) 0L else null,
            )
        } catch (rpcEx: GatewaySessionEngine.GatewayRpcException) {
            val reason = rpcEx.errorReason()
            if (reason != "revision_conflict" && reason != "stale_generation") {
                throw rpcEx
            }
            val errorData = rpcEx.rpcError.data as? JsonObject
            val freshRevision = (errorData?.get("revision") as? JsonPrimitive)?.longOrNull
            val freshGeneration = (errorData?.get("execution_generation") as? JsonPrimitive)?.longOrNull
            if (freshRevision != null && (!includeGeneration || freshGeneration != null)) {
                sendOnce(
                    expectedRevision = freshRevision,
                    expectedGeneration = if (includeGeneration) freshGeneration else null,
                )
            } else {
                throw rpcEx
            }
        }
    }

    private fun GatewaySessionEngine.GatewayRpcException.errorReason(): String {
        val errorData = rpcError.data as? JsonObject
        return (errorData?.get("reason") as? JsonPrimitive)?.contentOrNull ?: rpcError.message
    }

    /**
     * Creates a new canonical Hermes session passing `source = "gui"` and `client = webapp/hylo`
     * (`W2-D2`) so `hermes-genui` activates native `::blocks{id="..."}` inline drawing automatically.
     */
    fun createNewChat(
        profileOverride: String? = null,
        onCreated: (machineId: String, profileName: String, snapshot: CanonicalSnapshot) -> Unit,
    ) {
        val current = uiState.value
        val fallbackMachine = primaryMachineFlow.value
        val machineId = current.machineId.ifBlank { fallbackMachine?.machineId.orEmpty() }
        if (machineId.isBlank() || current.isCreatingSession) return
        val baseProfile = current.activeProfileName.takeIf { current.machineId.isNotBlank() }
            ?: fallbackMachine?.activeProfileName
            ?: MachineEntity.DEFAULT_PROFILE_NAME
        val targetProfile = (profileOverride ?: baseProfile)
            .trim()
            .ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }

        viewModelScope.launch {
            transientState.update { it.copy(isCreatingSession = true, statusNotice = null) }
            try {
                if (targetProfile != current.activeProfileName) {
                    machineDao.updateActiveProfile(machineId, targetProfile)
                }
                val clientIdentity = CanonicalClientIdentity(
                    name = "Hylo",
                    version = BuildConfig.VERSION_NAME,
                    kind = CanonicalClientIdentity.DEFAULT_KIND,
                ).normalizedForGateway()

                val snapshot = gatewaySessionEngine.sendRpc<CanonicalCreateParams, CanonicalSnapshot>(
                    machineId = machineId,
                    method = GatewayMethods.SESSION_CREATE,
                    params = CanonicalCreateParams(
                        profile = targetProfile,
                        source = CanonicalCreateParams.DEFAULT_DRAWING_SOURCE,
                        client = clientIdentity,
                    ),
                )
                val now = System.currentTimeMillis()
                val summary = SessionSummaryEntity(
                    machineId = machineId,
                    profileName = targetProfile,
                    sessionId = snapshot.sessionId,
                    title = snapshot.info.title.orEmpty().ifBlank { "New chat" },
                    preview = "",
                    lastReply = "",
                    model = snapshot.info.model.orEmpty(),
                    source = snapshot.info.source?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
                        ?: CanonicalCreateParams.DEFAULT_DRAWING_SOURCE,
                    gitBranch = snapshot.info.branch?.takeIf { it.isNotBlank() },
                    cwd = snapshot.info.cwd?.takeIf { it.isNotBlank() },
                    messageCount = snapshot.messageCount,
                    isRunning = snapshot.running,
                    isPinned = false,
                    isArchived = false,
                    lastActiveAtEpochMs = now,
                    updatedAtEpochMs = now,
                )
                sessionSummaryDao.upsert(summary)
                transientState.update { it.copy(isCreatingSession = false) }
                onCreated(machineId, targetProfile, snapshot)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                transientState.update {
                    it.copy(
                        isCreatingSession = false,
                        statusNotice = err.message ?: "Unable to start new chat",
                    )
                }
            }
        }
    }

    private suspend fun fetchAndMergeRoster(
        machineId: String,
        profileName: String,
        query: String?,
        siblingProfiles: List<String> = emptyList(),
    ) {
        transientState.update { it.copy(isLoading = true) }
        try {
            val primaryNextCursor = fetchAndMergeSingleProfile(
                machineId = machineId,
                profileName = profileName,
                query = query,
                autoBackfillInteractive = query.isNullOrBlank(),
            )
            if (siblingProfiles.isNotEmpty()) {
                coroutineScope {
                    siblingProfiles.distinct().map { sibling ->
                        async {
                            runCatching {
                                fetchAndMergeSingleProfile(
                                    machineId = machineId,
                                    profileName = sibling,
                                    query = query,
                                    autoBackfillInteractive = false,
                                )
                            }
                        }
                    }.forEach { it.await() }
                }
            }
            transientState.update {
                it.copy(
                    isLoading = false,
                    nextCursor = primaryNextCursor,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            transientState.update {
                it.copy(
                    isLoading = false,
                    statusNotice = err.message ?: "Unable to refresh sessions",
                )
            }
        }
    }

    private suspend fun fetchAndMergeSingleProfile(
        machineId: String,
        profileName: String,
        query: String?,
        autoBackfillInteractive: Boolean,
    ): String? {
        val (firstStoredResult, liveResult) = coroutineScope {
            val storedDeferred = async {
                gatewaySessionEngine.sendRpc<CanonicalListParams, CanonicalListResult>(
                    machineId = machineId,
                    method = GatewayMethods.SESSION_LIST,
                    params = CanonicalListParams(
                        profile = profileName,
                        scope = "stored",
                        picker = true,
                        limit = DEFAULT_PAGE_LIMIT,
                        query = query,
                    ),
                )
            }
            val liveDeferred = async {
                runCatching {
                    gatewaySessionEngine.sendRpc<CanonicalListParams, CanonicalListResult>(
                        machineId = machineId,
                        method = GatewayMethods.SESSION_LIST,
                        params = CanonicalListParams(
                            profile = profileName,
                            scope = "live",
                            picker = true,
                            query = query,
                        ),
                    )
                }.getOrDefault(CanonicalListResult(sessions = emptyList(), scope = "live"))
            }
            storedDeferred.await() to liveDeferred.await()
        }

        val allStoredRows = ArrayList<CanonicalSessionListRow>(firstStoredResult.sessions)
        var cursor = firstStoredResult.nextCursor?.takeIf { it.isNotBlank() }

        // Hosts with busy cron schedules can fill the newest rows with cron runs; page forward a
        // few batches automatically so interactive chats stay visible by default.
        if (autoBackfillInteractive) {
            var extraPages = 0
            while (
                cursor != null &&
                extraPages < MAX_AUTO_BACKFILL_PAGES &&
                allStoredRows.count { row ->
                    !SessionCategoryClassifier.isCron(row.source, row.effectiveSessionId) &&
                        !SessionCategoryClassifier.isBot(row.source, row.title)
                } < TARGET_INITIAL_INTERACTIVE_COUNT
            ) {
                val nextPage = runCatching {
                    gatewaySessionEngine.sendRpc<CanonicalListParams, CanonicalListResult>(
                        machineId = machineId,
                        method = GatewayMethods.SESSION_LIST,
                        params = CanonicalListParams(
                            profile = profileName,
                            scope = "stored",
                            picker = true,
                            limit = DEFAULT_PAGE_LIMIT,
                            query = query,
                            cursor = cursor,
                        ),
                    )
                }.getOrNull() ?: break
                if (nextPage.sessions.isEmpty()) {
                    cursor = null
                    break
                }
                allStoredRows += nextPage.sessions
                cursor = nextPage.nextCursor?.takeIf { it.isNotBlank() }
                extraPages++
            }
        }

        val now = System.currentTimeMillis()
        val existingById = sessionSummaryDao
            .listForProfile(machineId, profileName, includeArchived = true)
            .associateBy { it.sessionId }

        val storedById = allStoredRows
            .filter { it.effectiveSessionId.isNotBlank() }
            .associateBy { it.effectiveSessionId }
        val liveById = liveResult.sessions
            .filter { it.effectiveSessionId.isNotBlank() }
            .associateBy { it.effectiveSessionId }

        val orderedIds = LinkedHashSet<String>().apply {
            addAll(liveById.keys)
            addAll(storedById.keys)
        }

        val mergedEntities = orderedIds.map { sid ->
            mergeRowWithExisting(
                machineId = machineId,
                profileName = profileName,
                storedRow = storedById[sid],
                liveRow = liveById[sid],
                existing = existingById[sid],
                nowEpochMs = now,
            )
        }

        if (mergedEntities.isNotEmpty()) {
            sessionSummaryDao.upsertAll(mergedEntities)
        }
        return cursor
    }

    private fun mergeRowWithExisting(
        machineId: String,
        profileName: String,
        storedRow: CanonicalSessionListRow?,
        liveRow: CanonicalSessionListRow?,
        existing: SessionSummaryEntity?,
        nowEpochMs: Long,
    ): SessionSummaryEntity {
        val primary = liveRow ?: storedRow!!
        val fallback = storedRow ?: liveRow!!
        val sid = primary.effectiveSessionId

        val resolvedTitle = primary.title.ifBlank { fallback.title }.ifBlank { existing?.title.orEmpty() }
        val resolvedPreview = primary.preview?.takeIf { it.isNotBlank() }
            ?: fallback.preview?.takeIf { it.isNotBlank() }
            ?: existing?.preview.orEmpty()
        val resolvedLastReply = primary.lastReply?.takeIf { it.isNotBlank() }
            ?: fallback.lastReply?.takeIf { it.isNotBlank() }
            ?: existing?.lastReply.orEmpty()
        val resolvedModel = primary.model?.takeIf { it.isNotBlank() }
            ?: fallback.model?.takeIf { it.isNotBlank() }
            ?: existing?.model.orEmpty()
        val resolvedSource = primary.source?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
            ?: fallback.source?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
            ?: existing?.source
        val resolvedBranch = primary.gitBranch?.takeIf { it.isNotBlank() }
            ?: fallback.gitBranch?.takeIf { it.isNotBlank() }
            ?: existing?.gitBranch
        val resolvedCwd = primary.cwd?.takeIf { it.isNotBlank() }
            ?: fallback.cwd?.takeIf { it.isNotBlank() }
            ?: existing?.cwd
        val resolvedMsgCount = maxOf(
            liveRow?.messageCount ?: 0,
            storedRow?.messageCount ?: 0,
            existing?.messageCount ?: 0,
        )
        val resolvedRunning = (liveRow?.running == true) || (storedRow?.running == true)
        val resolvedPinned = (liveRow?.pinned == true) ||
            (storedRow?.pinned == true) ||
            (existing?.isPinned == true)
        val resolvedArchived = existing?.isArchived == true

        val activeSeconds = listOfNotNull(
            liveRow?.lastActiveAt,
            storedRow?.lastActiveAt,
            liveRow?.startedAt,
            storedRow?.startedAt,
        ).maxOrNull()
        val resolvedLastActiveMs = activeSeconds?.let { (it * 1_000.0).roundToLong() }
            ?: existing?.lastActiveAtEpochMs
            ?: nowEpochMs

        return SessionSummaryEntity(
            machineId = machineId,
            profileName = profileName,
            sessionId = sid,
            title = resolvedTitle,
            preview = resolvedPreview,
            lastReply = resolvedLastReply,
            model = resolvedModel,
            source = resolvedSource,
            gitBranch = resolvedBranch,
            cwd = resolvedCwd,
            messageCount = resolvedMsgCount,
            isRunning = resolvedRunning,
            isPinned = resolvedPinned,
            isArchived = resolvedArchived,
            lastActiveAtEpochMs = resolvedLastActiveMs,
            updatedAtEpochMs = nowEpochMs,
        )
    }

    companion object {
        const val DEFAULT_PAGE_LIMIT: Int = 200
        private const val TARGET_INITIAL_INTERACTIVE_COUNT: Int = 15
        private const val MAX_AUTO_BACKFILL_PAGES: Int = 3
    }
}

private data class RosterFetchRequest(
    val target: Pair<String, String>?,
    val isConnected: Boolean,
    val query: String,
    val showOtherProfiles: Boolean,
    val profileNames: List<String>,
)
