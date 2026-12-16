package us.snakepit.hylo.system.notifications

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.graphics.toColorInt
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import us.snakepit.hylo.R
import us.snakepit.hylo.core.database.dao.MachineDao
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.database.prefs.HyloPreferencesRepository
import us.snakepit.hylo.core.network.ConnectionStatus
import us.snakepit.hylo.core.network.GatewaySessionEngine
import us.snakepit.hylo.core.network.PendingServerRequest
import us.snakepit.hylo.core.network.ServerRequestTransport
import us.snakepit.hylo.core.network.di.GatewayEngineScope
import us.snakepit.hylo.core.protocol.GatewayEvent
import us.snakepit.hylo.core.protocol.ServerRequestPayload
import us.snakepit.hylo.system.intent.HyloSystemIntents
import us.snakepit.hylo.ui.navigation.TopLevelDestination
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

enum class LiveTurnStage(val label: String, val defaultProgress: Int) {
    THINKING("Thinking", 25),
    TOOL_RUNNING("Running tools", 55),
    STREAMING("Writing reply", 82),
    SUBAGENT("Subagent active", 65),
}

data class LiveTurnSnapshot(
    val machineId: String = "",
    val profileName: String = "default",
    val sessionId: String = "",
    val title: String = "",
    val stage: LiveTurnStage = LiveTurnStage.THINKING,
    val detail: String = "",
    val progress: Int = 25,
    val activeSubagents: Int = 0,
    val toolCount: Int = 0,
) {
    val shortChipText: String
        get() = when {
            activeSubagents > 0 -> "${activeSubagents} sub"
            stage == LiveTurnStage.TOOL_RUNNING -> "Tools"
            stage == LiveTurnStage.STREAMING -> "Reply"
            else -> "Hermes"
        }
}

/**
 * Coordinates Android 16 Live Updates (`Notification.ProgressStyle` + promoted ongoing notifications)
 * for in-flight turns & active subagents, plus high-priority background approval/clarify/secret alerts.
 */
@Singleton
class HyloLiveUpdateManager private constructor(
    private val context: Context,
    private val machineDao: MachineDao,
    private val gatewaySessionEngine: GatewaySessionEngine,
    private val scope: CoroutineScope,
    private val preferencesRepository: HyloPreferencesRepository?,
    private val monotonicClockMs: () -> Long,
    @Suppress("UNUSED_PARAMETER") unusedConstructorTag: Boolean,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        machineDao: MachineDao,
        gatewaySessionEngine: GatewaySessionEngine,
        @GatewayEngineScope scope: CoroutineScope,
        preferencesRepository: HyloPreferencesRepository,
    ) : this(
        context = context,
        machineDao = machineDao,
        gatewaySessionEngine = gatewaySessionEngine,
        scope = scope,
        preferencesRepository = preferencesRepository,
        monotonicClockMs = { SystemClock.elapsedRealtime() },
        unusedConstructorTag = false,
    )

    internal constructor(
        context: Context,
        machineDao: MachineDao,
        gatewaySessionEngine: GatewaySessionEngine,
        scope: CoroutineScope,
        monotonicClockMs: () -> Long = { SystemClock.elapsedRealtime() },
    ) : this(
        context = context,
        machineDao = machineDao,
        gatewaySessionEngine = gatewaySessionEngine,
        scope = scope,
        preferencesRepository = null,
        monotonicClockMs = monotonicClockMs,
        unusedConstructorTag = true,
    )

    private val notificationManager: NotificationManager =
        context.getSystemService(NotificationManager::class.java)

    private data class LiveRunEntry(
        val notificationId: Int,
        val snapshot: LiveTurnSnapshot,
        val activeSubagentIds: MutableSet<String> = LinkedHashSet(),
        val previewTextTail: String = "",
    )

    private data class LiveNotificationThrottleState(
        var lastPostedAtMs: Long = Long.MIN_VALUE,
        var lastPostedSnapshot: LiveTurnSnapshot? = null,
        var pendingSnapshot: LiveTurnSnapshot? = null,
        var flushJob: Job? = null,
    )

    private val _activeTurn = MutableStateFlow<LiveTurnSnapshot?>(null)
    val activeTurn: StateFlow<LiveTurnSnapshot?> = _activeTurn.asStateFlow()

    private val runLock = Any()
    private val activeRuns = LinkedHashMap<String, LiveRunEntry>()

    private val liveNotifyLock = Any()
    private val liveNotifyStates = HashMap<Int, LiveNotificationThrottleState>()
    private val lastCronAlertAtMs = AtomicLong(Long.MIN_VALUE)

    private val approvalLock = Any()
    private val appInForeground = AtomicBoolean(false)
    private val cronNotificationsEnabled = AtomicBoolean(true)
    private var latestPendingRequests: List<PendingServerRequest> = emptyList()
    private val notifiedRequestIds = LinkedHashSet<String>()

    private var primaryMachine: MachineEntity? = null
    private var observerJob: Job? = null

    fun ensureChannelsCreated() {
        val liveChannel = NotificationChannel(
            CHANNEL_LIVE_UPDATES,
            "Live Agent Progress",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Ongoing Android 16 Live Updates for in-flight turns and active subagents."
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }

        val approvalChannel = NotificationChannel(
            CHANNEL_APPROVALS,
            "Approval & Security Prompts",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Alerts when Hermes requests command approval, clarification, or secret input."
            enableVibration(true)
            setShowBadge(true)
        }

        val cronBackgroundChannel = NotificationChannel(
            CHANNEL_CRON_BACKGROUND,
            "Cron & Background Results",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Notifications when scheduled routines, background tasks, or background replies finish."
            setShowBadge(true)
        }

        notificationManager.createNotificationChannel(liveChannel)
        notificationManager.createNotificationChannel(approvalChannel)
        notificationManager.createNotificationChannel(cronBackgroundChannel)
    }

    fun startObserving() {
        if (observerJob != null) return
        ensureChannelsCreated()

        observerJob = scope.launch {
            launch {
                machineDao.observePrimaryMachine().collect { machine ->
                    primaryMachine = machine
                }
            }
            preferencesRepository?.let { repo ->
                launch {
                    repo.preferences.collect { prefs ->
                        cronNotificationsEnabled.set(prefs.cronNotificationsEnabled)
                    }
                }
            }
            launch {
                gatewaySessionEngine.events.collect { envelope ->
                    handleGatewayEvent(
                        sessionId = envelope.sessionId.orEmpty(),
                        event = envelope.event,
                        isReplay = envelope.isReplay,
                    )
                }
            }
            launch {
                gatewaySessionEngine.connectionState.collect { status ->
                    if (status is ConnectionStatus.Disconnected || status is ConnectionStatus.ReauthRequired) {
                        clearLiveUpdate()
                    }
                }
            }
            launch {
                gatewaySessionEngine.pendingServerRequests.collect { requests ->
                    syncApprovalAlerts(requests)
                }
            }
        }
    }

    fun setAppInForeground(inForeground: Boolean) {
        val changed = appInForeground.getAndSet(inForeground) != inForeground
        if (!changed) return
        synchronized(approvalLock) {
            if (inForeground) {
                notifiedRequestIds.toList().forEach { requestId ->
                    notificationManager.cancel(approvalNotificationId(requestId))
                }
                notifiedRequestIds.clear()
            } else {
                latestPendingRequests.forEach { req ->
                    if (req.id !in notifiedRequestIds) {
                        postApprovalAlert(req)
                        notifiedRequestIds.add(req.id)
                    }
                }
            }
        }
    }

    internal fun handleGatewayEvent(
        sessionId: String,
        event: GatewayEvent,
        isReplay: Boolean = false,
    ) {
        if (isReplay) return
        val machine = primaryMachine
        val machineId = machine?.machineId.orEmpty()
        val fallbackProfile = machine?.activeProfileName?.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
            ?: MachineEntity.DEFAULT_PROFILE_NAME
        val profile = sessionId.takeIf { it.isNotBlank() && machineId.isNotBlank() }
            ?.let { sid ->
                gatewaySessionEngine.getSessionWatermark(machineId, sid)
                    ?.profileName
                    ?.takeIf { it.isNotBlank() }
            }
            ?: fallbackProfile

        when (event) {
            is GatewayEvent.MessageStart -> {
                if (sessionId.isBlank()) return
                val existingSubagents = synchronized(runLock) { activeRuns[sessionId]?.activeSubagentIds?.size ?: 0 }
                val snapshot = LiveTurnSnapshot(
                    machineId = machineId,
                    profileName = profile,
                    sessionId = sessionId,
                    title = "@$profile · Working",
                    stage = LiveTurnStage.THINKING,
                    detail = event.payload.displayText?.takeIf { it.isNotBlank() } ?: "Thinking…",
                    progress = LiveTurnStage.THINKING.defaultProgress,
                    activeSubagents = existingSubagents,
                )
                publishLiveUpdateForSession(sessionId, snapshot)
            }

            is GatewayEvent.ToolStart -> {
                val targetKey = sessionId.ifBlank { primaryActiveSessionKey() ?: return }
                val current = synchronized(runLock) { activeRuns[targetKey]?.snapshot } ?: LiveTurnSnapshot(
                    machineId = machineId,
                    profileName = profile,
                    sessionId = targetKey,
                    title = "@$profile · Working",
                )
                val nextCount = current.toolCount + 1
                val updated = current.copy(
                    sessionId = targetKey,
                    stage = LiveTurnStage.TOOL_RUNNING,
                    detail = "Running ${event.payload.name.ifBlank { "tool" }}",
                    toolCount = nextCount,
                    progress = (40 + (nextCount * 6)).coerceAtMost(75),
                )
                publishLiveUpdateForSession(targetKey, updated)
            }

            is GatewayEvent.ToolProgress -> {
                val targetKey = sessionId.ifBlank { primaryActiveSessionKey() } ?: return
                val current = synchronized(runLock) { activeRuns[targetKey]?.snapshot } ?: return
                val pct = event.payload.percent?.coerceIn(30, 80) ?: current.progress
                val msg = event.payload.message?.takeIf { it.isNotBlank() }
                    ?: "Running ${event.payload.name.ifBlank { "tool" }}"
                publishLiveUpdateForSession(
                    targetKey,
                    current.copy(stage = LiveTurnStage.TOOL_RUNNING, detail = msg, progress = pct),
                )
            }

            is GatewayEvent.MessageDelta -> {
                val targetKey = sessionId.ifBlank { primaryActiveSessionKey() } ?: return
                val deltaChunk = event.payload.text.orEmpty()
                val updated = synchronized(runLock) {
                    val current = activeRuns[targetKey] ?: return@synchronized null
                    val mergedTail = if (deltaChunk.isNotEmpty()) {
                        (current.previewTextTail + deltaChunk).takeLast(MAX_NOTIFICATION_PREVIEW_CHARS)
                    } else {
                        current.previewTextTail
                    }
                    val stageChanged = current.snapshot.stage != LiveTurnStage.STREAMING
                    val nextSnapshot = if (stageChanged) {
                        current.snapshot.copy(
                            stage = LiveTurnStage.STREAMING,
                            detail = "Streaming response…",
                            progress = LiveTurnStage.STREAMING.defaultProgress,
                        )
                    } else {
                        current.snapshot
                    }
                    activeRuns[targetKey] = current.copy(
                        snapshot = nextSnapshot,
                        previewTextTail = mergedTail,
                    )
                    if (stageChanged) {
                        refreshPrimaryActiveTurnLocked()
                        current.notificationId to nextSnapshot
                    } else {
                        null
                    }
                }
                if (updated != null) {
                    notifyLiveUpdate(updated.first, updated.second)
                }
            }

            is GatewayEvent.SessionTitle -> {
                val matchedKey = synchronized(runLock) {
                    val candidates = buildList {
                        addAll(event.payload.candidateSessionIds())
                        if (sessionId.isNotBlank()) add(sessionId)
                    }
                    candidates.firstOrNull { activeRuns.containsKey(it) } ?: primaryActiveSessionKey()
                } ?: return
                val current = synchronized(runLock) { activeRuns[matchedKey]?.snapshot } ?: return
                val sanitizedTitle = event.payload.title.trim()
                if (sanitizedTitle.isNotEmpty()) {
                    publishLiveUpdateForSession(matchedKey, current.copy(title = sanitizedTitle))
                }
            }

            is GatewayEvent.SubagentActivity -> {
                val payload = event.payload
                val targetKey = sessionId.ifBlank { primaryActiveSessionKey() ?: "_subagent" }
                val subKey = payload.subagentId?.takeIf { it.isNotBlank() }
                    ?: payload.delegationId?.takeIf { it.isNotBlank() }
                    ?: payload.childSessionId?.takeIf { it.isNotBlank() }
                    ?: payload.goal.takeIf { it.isNotBlank() }?.let { "goal:$it" }
                    ?: "idx:${payload.taskIndex}"
                val isCompleted = event.kind == GatewayEvent.EVENT_SUBAGENT_COMPLETE ||
                    payload.status in setOf("completed", "failed", "error", "interrupted", "timeout")

                var shouldClear = false
                var snapshotToPublish: LiveTurnSnapshot? = null
                var notificationIdToPublish = LIVE_UPDATE_NOTIFICATION_ID

                synchronized(runLock) {
                    val existing = activeRuns[targetKey]
                    val subIds = existing?.activeSubagentIds ?: LinkedHashSet()
                    if (isCompleted) {
                        if (!subIds.remove(subKey) && subIds.isNotEmpty() &&
                            payload.subagentId.isNullOrBlank() && payload.delegationId.isNullOrBlank() && payload.childSessionId.isNullOrBlank()
                        ) {
                            subIds.iterator().let {
                                if (it.hasNext()) {
                                    it.next()
                                    it.remove()
                                }
                            }
                        }
                    } else if (event.kind == GatewayEvent.EVENT_SUBAGENT_START || subIds.isEmpty()) {
                        subIds.add(subKey)
                    } else {
                        subIds.add(subKey)
                    }

                    val base = existing?.snapshot ?: LiveTurnSnapshot(
                        machineId = machineId,
                        profileName = profile,
                        sessionId = targetKey.takeUnless { it == "_subagent" }.orEmpty(),
                        title = "@$profile · Subagent",
                    )

                    if (isCompleted && subIds.isEmpty() && base.stage == LiveTurnStage.SUBAGENT) {
                        shouldClear = true
                    } else {
                        val goalSnippet = payload.goal.takeIf { it.isNotBlank() }?.take(64)
                            ?: payload.toolName?.let { "Tool: $it" }
                            ?: "Subagent active"
                        val updated = base.copy(
                            stage = LiveTurnStage.SUBAGENT,
                            detail = goalSnippet,
                            activeSubagents = subIds.size,
                            progress = LiveTurnStage.SUBAGENT.defaultProgress,
                        )
                        val nid = existing?.notificationId ?: allocateNotificationIdLocked(targetKey)
                        activeRuns[targetKey] = LiveRunEntry(
                            notificationId = nid,
                            snapshot = updated,
                            activeSubagentIds = subIds,
                            previewTextTail = existing?.previewTextTail.orEmpty(),
                        )
                        notificationIdToPublish = nid
                        snapshotToPublish = updated
                        refreshPrimaryActiveTurnLocked()
                    }
                }

                val toPublish = snapshotToPublish
                if (shouldClear) {
                    clearSessionLiveUpdate(targetKey)
                } else if (toPublish != null) {
                    notifyLiveUpdate(notificationIdToPublish, toPublish)
                }
            }

            is GatewayEvent.MessageComplete -> {
                val targetKey = sessionId.ifBlank { primaryActiveSessionKey() } ?: return
                val current = synchronized(runLock) { activeRuns[targetKey] } ?: return
                if (current.activeSubagentIds.isEmpty()) {
                    clearSessionLiveUpdate(targetKey)
                    val resolvedMachineId = current.snapshot.machineId.ifBlank { machineId }
                    val resolvedProfile = current.snapshot.profileName.ifBlank { profile }
                    val resolvedSessionId = current.snapshot.sessionId.ifBlank { targetKey }
                    if (
                        !appInForeground.get() &&
                        resolvedMachineId.isNotBlank() &&
                        resolvedSessionId.isNotBlank() &&
                        event.payload.paused != true &&
                        event.payload.error.isNullOrBlank() &&
                        cronNotificationsEnabled.get() &&
                        canPostNotifications(context)
                    ) {
                        val summary = stripMarkdownForNotification(
                            event.payload.text.ifBlank { current.previewTextTail },
                        ).ifBlank { "Reply ready." }
                        ensureChannelsCreated()
                        val notifId = completionNotificationId("reply:$resolvedMachineId:$resolvedSessionId")
                        val notification = buildBackgroundReplyNotification(
                            machineId = resolvedMachineId,
                            profileName = resolvedProfile,
                            sessionId = resolvedSessionId,
                            title = current.snapshot.title.ifBlank { "Hermes replied" },
                            summary = summary,
                            notificationId = notifId,
                        )
                        notificationManager.notify(notifId, notification)
                    }
                } else {
                    publishLiveUpdateForSession(
                        targetKey,
                        current.snapshot.copy(
                            stage = LiveTurnStage.SUBAGENT,
                            detail = "${current.activeSubagentIds.size} subagent(s) still running",
                            progress = LiveTurnStage.SUBAGENT.defaultProgress,
                        ),
                    )
                }
            }

            is GatewayEvent.BackgroundComplete -> {
                if (appInForeground.get() || !cronNotificationsEnabled.get() || !canPostNotifications(context)) return
                ensureChannelsCreated()
                val summary = stripMarkdownForNotification(event.payload.text)
                    .ifBlank { stripMarkdownForNotification(event.payload.question.orEmpty()) }
                    .ifBlank { "Background task finished." }
                val tapIntent = if (machineId.isNotBlank() && sessionId.isNotBlank()) {
                    HyloSystemIntents.openSessionIntent(
                        context = context,
                        machineId = machineId,
                        profileName = profile,
                        sessionId = sessionId,
                        title = "Background task complete",
                    )
                } else {
                    HyloSystemIntents.openDestinationIntent(context, TopLevelDestination.CHATS)
                }
                val notifId = completionNotificationId(
                    "bg:${event.payload.taskId.ifBlank { sessionId.ifBlank { "default" } }}",
                )
                notificationManager.notify(
                    notifId,
                    buildCronBackgroundAlertNotification(
                        title = "Background task complete",
                        body = summary,
                        tapIntent = tapIntent,
                        notificationId = notifId,
                        onlyAlertOnce = true,
                    ),
                )
            }

            is GatewayEvent.CronChanged -> {
                if (appInForeground.get() || !cronNotificationsEnabled.get() || !canPostNotifications(context)) return
                val now = monotonicClockMs()
                val previous = lastCronAlertAtMs.get()
                if (previous != Long.MIN_VALUE && (now - previous) < CRON_ALERT_MIN_INTERVAL_MS) {
                    return
                }
                if (!lastCronAlertAtMs.compareAndSet(previous, now)) {
                    return
                }
                ensureChannelsCreated()
                val profileSummary = event.payload.profiles
                    ?.filter { it.isNotBlank() }
                    ?.takeIf { it.isNotEmpty() }
                    ?.joinToString(", ")
                val body = if (profileSummary != null) {
                    "Updated scheduled routine activity for $profileSummary."
                } else {
                    "Scheduled routine activity updated. Open Routines to inspect."
                }
                val tapIntent = HyloSystemIntents.openDestinationIntent(context, TopLevelDestination.ROUTINES)
                notificationManager.notify(
                    CRON_CHANGED_NOTIFICATION_ID,
                    buildCronBackgroundAlertNotification(
                        title = "Scheduled routine update",
                        body = body,
                        tapIntent = tapIntent,
                        notificationId = CRON_CHANGED_NOTIFICATION_ID,
                        onlyAlertOnce = true,
                    ),
                )
            }

            is GatewayEvent.Error -> {
                if (sessionId.isNotBlank()) {
                    clearSessionLiveUpdate(sessionId)
                } else {
                    clearLiveUpdate()
                }
            }

            else -> Unit
        }
    }

    internal fun syncApprovalAlerts(pendingRequests: List<PendingServerRequest>) {
        synchronized(approvalLock) {
            latestPendingRequests = pendingRequests
            val currentIds = pendingRequests.mapTo(HashSet()) { it.id }

            // Cancel notifications for answered/dismissed requests.
            val removed = notifiedRequestIds.filterNot { it in currentIds }
            removed.forEach { requestId ->
                notificationManager.cancel(approvalNotificationId(requestId))
                notifiedRequestIds.remove(requestId)
            }

            if (appInForeground.get()) return

            // Notify any newly arrived interactive requests while backgrounded.
            pendingRequests.forEach { req ->
                if (req.id !in notifiedRequestIds) {
                    postApprovalAlert(req)
                    notifiedRequestIds.add(req.id)
                }
            }
        }
    }

    fun publishLiveUpdate(snapshot: LiveTurnSnapshot) {
        val key = snapshot.sessionId.ifBlank { "_default" }
        publishLiveUpdateForSession(key, snapshot)
    }

    private fun publishLiveUpdateForSession(sessionKey: String, snapshot: LiveTurnSnapshot) {
        val notificationId: Int
        synchronized(runLock) {
            val existing = activeRuns[sessionKey]
            notificationId = existing?.notificationId ?: allocateNotificationIdLocked(sessionKey)
            val subIds = existing?.activeSubagentIds ?: LinkedHashSet()
            activeRuns[sessionKey] = LiveRunEntry(
                notificationId = notificationId,
                snapshot = snapshot,
                activeSubagentIds = subIds,
                previewTextTail = existing?.previewTextTail.orEmpty(),
            )
            refreshPrimaryActiveTurnLocked()
        }
        notifyLiveUpdate(notificationId, snapshot)
    }

    private fun notifyLiveUpdate(notificationId: Int, snapshot: LiveTurnSnapshot) {
        if (!canPostNotifications(context)) return
        var snapshotToPostNow: LiveTurnSnapshot? = null
        synchronized(liveNotifyLock) {
            val state = liveNotifyStates.getOrPut(notificationId) { LiveNotificationThrottleState() }
            if (
                state.pendingSnapshot == snapshot ||
                (state.pendingSnapshot == null && state.lastPostedSnapshot == snapshot)
            ) {
                return
            }
            val now = monotonicClockMs()
            val elapsed = if (state.lastPostedAtMs == Long.MIN_VALUE) {
                Long.MAX_VALUE
            } else {
                (now - state.lastPostedAtMs).coerceAtLeast(0L)
            }
            if (elapsed >= LIVE_UPDATE_MIN_INTERVAL_MS && state.flushJob == null) {
                state.lastPostedAtMs = now
                state.lastPostedSnapshot = snapshot
                state.pendingSnapshot = null
                snapshotToPostNow = snapshot
            } else {
                state.pendingSnapshot = snapshot
                if (state.flushJob == null) {
                    val delayMs = (LIVE_UPDATE_MIN_INTERVAL_MS - elapsed)
                        .coerceIn(1L, LIVE_UPDATE_MIN_INTERVAL_MS)
                    state.flushJob = scope.launch {
                        delay(delayMs)
                        flushPendingLiveUpdate(notificationId)
                    }
                }
            }
        }
        snapshotToPostNow?.let { postLiveUpdateImmediate(notificationId, it) }
    }

    private fun flushPendingLiveUpdate(notificationId: Int) {
        val toPost: LiveTurnSnapshot? = synchronized(liveNotifyLock) {
            val state = liveNotifyStates[notificationId] ?: return
            state.flushJob = null
            val pending = state.pendingSnapshot ?: return
            state.pendingSnapshot = null
            val stillActive = synchronized(runLock) {
                activeRuns.values.any { it.notificationId == notificationId }
            }
            if (!stillActive || state.lastPostedSnapshot == pending) {
                null
            } else {
                state.lastPostedAtMs = monotonicClockMs()
                state.lastPostedSnapshot = pending
                pending
            }
        }
        if (toPost != null) {
            postLiveUpdateImmediate(notificationId, toPost)
        }
    }

    private fun postLiveUpdateImmediate(notificationId: Int, snapshot: LiveTurnSnapshot) {
        if (!canPostNotifications(context)) return
        ensureChannelsCreated()
        val notification = buildLiveUpdateNotification(snapshot, notificationId)
        notificationManager.notify(notificationId, notification)
    }

    private fun cancelPendingLiveUpdate(notificationId: Int) {
        synchronized(liveNotifyLock) {
            liveNotifyStates.remove(notificationId)?.flushJob?.cancel()
        }
    }

    private fun cancelAllPendingLiveUpdates() {
        synchronized(liveNotifyLock) {
            liveNotifyStates.values.forEach { it.flushJob?.cancel() }
            liveNotifyStates.clear()
        }
    }

    private fun clearSessionLiveUpdate(sessionKey: String) {
        val removedId: Int? = synchronized(runLock) {
            val entry = activeRuns.remove(sessionKey)
            refreshPrimaryActiveTurnLocked()
            entry?.notificationId
        }
        if (removedId != null) {
            cancelPendingLiveUpdate(removedId)
            notificationManager.cancel(removedId)
        }
    }

    fun clearLiveUpdate() {
        val idsToCancel: List<Int> = synchronized(runLock) {
            val ids = activeRuns.values.map { it.notificationId }
            activeRuns.clear()
            _activeTurn.value = null
            ids
        }
        cancelAllPendingLiveUpdates()
        if (idsToCancel.isEmpty()) {
            notificationManager.cancel(LIVE_UPDATE_NOTIFICATION_ID)
        } else {
            idsToCancel.forEach { notificationManager.cancel(it) }
        }
    }

    private fun primaryActiveSessionKey(): String? = synchronized(runLock) {
        activeRuns.entries.firstOrNull { it.value.notificationId == LIVE_UPDATE_NOTIFICATION_ID }?.key
            ?: activeRuns.keys.lastOrNull()
    }

    private fun refreshPrimaryActiveTurnLocked() {
        val primary = activeRuns.values.firstOrNull { it.notificationId == LIVE_UPDATE_NOTIFICATION_ID }
            ?: activeRuns.values.lastOrNull()
        _activeTurn.value = primary?.snapshot
    }

    private fun allocateNotificationIdLocked(sessionKey: String): Int {
        val used = activeRuns.values.mapTo(HashSet()) { it.notificationId }
        if (LIVE_UPDATE_NOTIFICATION_ID !in used) {
            return LIVE_UPDATE_NOTIFICATION_ID
        }
        var candidate = LIVE_UPDATE_NOTIFICATION_ID + 1 + ((sessionKey.hashCode() and 0x7FFF) % 90)
        while (candidate in used) {
            candidate = if (candidate >= APPROVAL_NOTIFICATION_BASE_ID - 1) {
                LIVE_UPDATE_NOTIFICATION_ID + 1
            } else {
                candidate + 1
            }
        }
        return candidate
    }

    fun postApprovalAlert(request: PendingServerRequest) {
        if (appInForeground.get() || !canPostNotifications(context)) return
        ensureChannelsCreated()
        val notification = buildApprovalNotification(request)
        notificationManager.notify(approvalNotificationId(request.id), notification)
    }

    internal fun buildLiveUpdateNotification(
        snapshot: LiveTurnSnapshot,
        notificationId: Int = LIVE_UPDATE_NOTIFICATION_ID,
    ): Notification {
        val tapIntent = if (snapshot.sessionId.isNotBlank()) {
            HyloSystemIntents.openSessionIntent(
                context = context,
                machineId = snapshot.machineId,
                profileName = snapshot.profileName,
                sessionId = snapshot.sessionId,
                title = snapshot.title,
            )
        } else {
            HyloSystemIntents.newChatIntent(context, profileOverride = snapshot.profileName)
        }
        val contentIntent = HyloSystemIntents.activityPendingIntent(
            context = context,
            requestCode = notificationId,
            intent = tapIntent,
        )

        return if (Build.VERSION.SDK_INT >= 36) {
            buildAndroid16LiveUpdateNotification(snapshot, contentIntent)
        } else {
            NotificationCompat.Builder(context, CHANNEL_LIVE_UPDATES)
                .setSmallIcon(R.drawable.ic_hylo_notification)
                .setContentTitle(snapshot.title.ifBlank { "Hermes is working" })
                .setContentText(snapshot.detail.ifBlank { snapshot.stage.label })
                .setSubText(snapshot.shortChipText)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setProgress(100, snapshot.progress.coerceIn(0, 100), false)
                .setContentIntent(contentIntent)
                .build()
        }
    }

    @RequiresApi(36)
    private fun buildAndroid16LiveUpdateNotification(
        snapshot: LiveTurnSnapshot,
        contentIntent: android.app.PendingIntent,
    ): Notification {
        val progressStyle = Notification.ProgressStyle()
            .setStyledByProgress(true)
            .setProgress(snapshot.progress.coerceIn(0, 100))
            .addProgressSegment(
                Notification.ProgressStyle.Segment(34).setColor(COLOR_SEGMENT_THINKING),
            )
            .addProgressSegment(
                Notification.ProgressStyle.Segment(38).setColor(COLOR_SEGMENT_TOOLS),
            )
            .addProgressSegment(
                Notification.ProgressStyle.Segment(28).setColor(COLOR_SEGMENT_STREAMING),
            )

        return Notification.Builder(context, CHANNEL_LIVE_UPDATES)
            .setSmallIcon(R.drawable.ic_hylo_notification)
            .setContentTitle(snapshot.title.ifBlank { "Hermes is working" })
            .setContentText(snapshot.detail.ifBlank { snapshot.stage.label })
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addExtras(Bundle().apply { putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true) })
            .setShortCriticalText(snapshot.shortChipText)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setStyle(progressStyle)
            .setContentIntent(contentIntent)
            .build()
    }

    internal fun buildApprovalNotification(request: PendingServerRequest): Notification {
        val (title, body) = when (val payload = request.payload) {
            is ServerRequestPayload.Approval -> {
                val cmdSnippet = payload.params.command.take(96).ifBlank { payload.params.description.take(96) }
                "Approval needed" to cmdSnippet.ifBlank { "Hermes requested permission to run a command." }
            }
            is ServerRequestPayload.Clarify -> {
                val firstQuestion = payload.params.questions.firstOrNull()?.question.orEmpty()
                "Hermes has a question" to firstQuestion.take(120).ifBlank { "Input needed to continue." }
            }
            is ServerRequestPayload.Sudo -> {
                "Privileged command prompt" to "Tap to respond securely to a sudo authentication prompt in Hylo."
            }
            is ServerRequestPayload.Secret -> {
                // Never place secret values or sensitive metadata in notification text.
                "Secret input requested" to "Tap to securely provide credentials in Hylo."
            }
            is ServerRequestPayload.VaultCode,
            is ServerRequestPayload.VaultUnlock,
            is ServerRequestPayload.VaultSaveLogin,
            -> {
                "Vault action requested" to "Tap to complete the protected vault request in Hylo."
            }
            is ServerRequestPayload.BrowserHandoff -> {
                val target = payload.params.displayOrigin.ifBlank { "remote browser" }
                "Browser takeover needed" to "Tap to take control of $target in Hylo."
            }
            is ServerRequestPayload.Unsupported -> {
                "Action required" to "Open Hylo to respond to ${request.method}."
            }
        }

        val notifId = approvalNotificationId(request.id)
        val resolvedProfile = request.sessionId.takeIf { it.isNotBlank() && request.machineId.isNotBlank() }
            ?.let { sid ->
                gatewaySessionEngine.getSessionWatermark(request.machineId, sid)
                    ?.profileName
                    ?.takeIf { it.isNotBlank() }
            }
            ?: (request.transport as? ServerRequestTransport.CanonicalControl)
                ?.profileName
                ?.takeIf { it.isNotBlank() }
            ?: (request.payload as? ServerRequestPayload.BrowserHandoff)
                ?.params
                ?.profile
                ?.takeIf { it.isNotBlank() }
            ?: primaryMachine?.activeProfileName?.ifBlank { "default" }
            ?: "default"
        val tapIntent = HyloSystemIntents.openSessionIntent(
            context = context,
            machineId = request.machineId,
            profileName = resolvedProfile,
            sessionId = request.sessionId,
            title = title,
        )
        val contentIntent = HyloSystemIntents.activityPendingIntent(
            context = context,
            requestCode = notifId,
            intent = tapIntent,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_APPROVALS)
            .setSmallIcon(R.drawable.ic_hylo_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)

        when (val payload = request.payload) {
            is ServerRequestPayload.Approval -> {
                // High-risk, `Always`, `Sudo`, `Secret`, and `Vault*` always remain tap-to-open only.
                if (!payload.params.isHighRiskApproval()) {
                    val approveIntent = HyloSystemIntents.broadcastPendingIntent(
                        context = context,
                        requestCode = notifId * 10 + 1,
                        intent = HyloSystemIntents.notificationApprovalIntent(
                            context = context,
                            requestId = request.id,
                            notificationId = notifId,
                            approveOnce = true,
                        ),
                        mutable = false,
                    )
                    val denyIntent = HyloSystemIntents.broadcastPendingIntent(
                        context = context,
                        requestCode = notifId * 10 + 2,
                        intent = HyloSystemIntents.notificationApprovalIntent(
                            context = context,
                            requestId = request.id,
                            notificationId = notifId,
                            approveOnce = false,
                        ),
                        mutable = false,
                    )
                    builder.addAction(0, "Approve once", approveIntent)
                    builder.addAction(0, "Deny", denyIntent)
                }
            }

            is ServerRequestPayload.Clarify -> {
                val singleQuestion = payload.params.questions.singleOrNull()
                if (singleQuestion != null && !singleQuestion.multiSelect) {
                    val remoteInput = RemoteInput.Builder(HyloSystemIntents.KEY_REMOTE_INPUT_REPLY)
                        .setLabel(singleQuestion.question.take(40).ifBlank { "Reply" })
                        .apply {
                            val quickChoices = singleQuestion.choices
                                ?.filter { it.isNotBlank() }
                                ?.take(5)
                                ?.map { it.take(48) }
                                ?.toTypedArray()
                            if (!quickChoices.isNullOrEmpty()) {
                                setChoices(quickChoices)
                            }
                        }
                        .build()
                    val replyPendingIntent = HyloSystemIntents.broadcastPendingIntent(
                        context = context,
                        requestCode = notifId * 10 + 3,
                        intent = HyloSystemIntents.notificationClarifyReplyIntent(
                            context = context,
                            requestId = request.id,
                            questionId = singleQuestion.qid,
                            notificationId = notifId,
                        ),
                        mutable = true,
                    )
                    builder.addAction(
                        NotificationCompat.Action.Builder(0, "Reply", replyPendingIntent)
                            .addRemoteInput(remoteInput)
                            .setAllowGeneratedReplies(false)
                            .build(),
                    )
                }
            }

            else -> Unit
        }

        return builder.build()
    }

    internal fun buildBackgroundReplyNotification(
        machineId: String,
        profileName: String,
        sessionId: String,
        title: String,
        summary: String,
        notificationId: Int = completionNotificationId("reply:$machineId:$sessionId"),
    ): Notification {
        val tapIntent = HyloSystemIntents.openSessionIntent(
            context = context,
            machineId = machineId,
            profileName = profileName,
            sessionId = sessionId,
            title = title,
        )
        val contentIntent = HyloSystemIntents.activityPendingIntent(
            context = context,
            requestCode = notificationId,
            intent = tapIntent,
        )
        val remoteInput = RemoteInput.Builder(HyloSystemIntents.KEY_REMOTE_INPUT_REPLY)
            .setLabel("Quick reply")
            .build()
        val replyPendingIntent = HyloSystemIntents.broadcastPendingIntent(
            context = context,
            requestCode = notificationId * 10 + 4,
            intent = HyloSystemIntents.notificationQuickReplyIntent(
                context = context,
                machineId = machineId,
                profileName = profileName,
                sessionId = sessionId,
                notificationId = notificationId,
            ),
            mutable = true,
        )

        return NotificationCompat.Builder(context, CHANNEL_CRON_BACKGROUND)
            .setSmallIcon(R.drawable.ic_hylo_notification)
            .setContentTitle(title)
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .addAction(
                NotificationCompat.Action.Builder(0, "Reply", replyPendingIntent)
                    .addRemoteInput(remoteInput)
                    .setAllowGeneratedReplies(false)
                    .build(),
            )
            .build()
    }

    internal fun buildCronBackgroundAlertNotification(
        title: String,
        body: String,
        tapIntent: Intent,
        notificationId: Int,
        onlyAlertOnce: Boolean = true,
    ): Notification {
        val contentIntent = HyloSystemIntents.activityPendingIntent(
            context = context,
            requestCode = notificationId,
            intent = tapIntent,
        )
        return NotificationCompat.Builder(context, CHANNEL_CRON_BACKGROUND)
            .setSmallIcon(R.drawable.ic_hylo_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setOnlyAlertOnce(onlyAlertOnce)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()
    }

    internal fun setCronNotificationsEnabledForTest(enabled: Boolean) {
        cronNotificationsEnabled.set(enabled)
    }

    fun canPostPromotedLiveUpdates(): Boolean = if (Build.VERSION.SDK_INT >= 36) {
        notificationManager.canPostPromotedNotifications()
    } else {
        canPostNotifications(context)
    }

    companion object {
        const val CHANNEL_LIVE_UPDATES: String = "hylo_live_updates"
        const val CHANNEL_APPROVALS: String = "hylo_approvals"
        const val CHANNEL_CRON_BACKGROUND: String = "hylo_cron_background"
        const val LIVE_UPDATE_NOTIFICATION_ID: Int = 5100
        private const val APPROVAL_NOTIFICATION_BASE_ID: Int = 5200
        const val CRON_CHANGED_NOTIFICATION_ID: Int = 5300
        private const val COMPLETION_NOTIFICATION_BASE_ID: Int = 5400
        private const val MAX_NOTIFICATION_PREVIEW_CHARS: Int = 240
        internal const val LIVE_UPDATE_MIN_INTERVAL_MS: Long = 500L
        internal const val CRON_ALERT_MIN_INTERVAL_MS: Long = 2_000L
        private const val EXTRA_REQUEST_PROMOTED_ONGOING: String = "android.requestPromotedOngoing"

        private val COLOR_SEGMENT_THINKING: Int = "#6246EA".toColorInt()
        private val COLOR_SEGMENT_TOOLS: Int = "#007A87".toColorInt()
        private val COLOR_SEGMENT_STREAMING: Int = "#1F7A5A".toColorInt()

        fun approvalNotificationId(requestId: String): Int =
            APPROVAL_NOTIFICATION_BASE_ID + (requestId.hashCode() and 0x0FFF)

        fun completionNotificationId(key: String): Int =
            COMPLETION_NOTIFICATION_BASE_ID + (key.hashCode() and 0x0FFF)

        internal fun stripMarkdownForNotification(
            raw: String,
            maxChars: Int = MAX_NOTIFICATION_PREVIEW_CHARS,
        ): String {
            if (raw.isBlank()) return ""
            var cleaned = raw
                .replace(Regex("```[a-zA-Z0-9_-]*"), " ")
                .replace(Regex("(?m)^\\s*MEDIA:.*$"), " ")
                .replace(Regex("!\\[([^\\]]*)]\\([^)]+\\)"), "$1")
                .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
                .replace(Regex("`([^`]*)`"), "$1")
                .replace(Regex("(?m)^\\s{0,3}#{1,6}\\s+"), "")
                .replace(Regex("(?m)^\\s{0,3}>\\s?"), "")
                .replace("**", "")
                .replace("__", "")
                .replace("~~", "")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (cleaned.length > maxChars) {
                cleaned = cleaned.take(maxChars - 1).trimEnd() + "…"
            }
            return cleaned
        }

        fun canPostNotifications(context: Context): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }

        fun buildPromotedNotificationsSettingsIntent(context: Context): Intent =
            if (Build.VERSION.SDK_INT >= 36) {
                Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }

        fun isIgnoringBatteryOptimizations(context: Context): Boolean = runCatching {
            val powerManager = context.getSystemService(PowerManager::class.java)
            powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
        }.getOrDefault(false)

        @SuppressLint("BatteryLife")
        fun buildBatteryOptimizationSettingsIntent(
            context: Context,
            isAlreadyIgnoring: Boolean = isIgnoringBatteryOptimizations(context),
        ): Intent {
            val intent = if (!isAlreadyIgnoring) {
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    "package:${context.packageName}".toUri(),
                )
            } else {
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            }
            if (context !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return intent
        }

        fun openBatteryOptimizationSettings(context: Context): Boolean {
            val candidates = listOf(
                buildBatteryOptimizationSettingsIntent(context),
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                    if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    "package:${context.packageName}".toUri(),
                ).apply {
                    if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
            return candidates.any { candidate ->
                runCatching { context.startActivity(candidate) }.isSuccess
            }
        }
    }
}
