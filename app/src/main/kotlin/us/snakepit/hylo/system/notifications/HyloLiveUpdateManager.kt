package us.snakepit.hylo.system.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import us.snakepit.hylo.R
import us.snakepit.hylo.core.database.dao.MachineDao
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.network.ConnectionStatus
import us.snakepit.hylo.core.network.GatewaySessionEngine
import us.snakepit.hylo.core.network.PendingServerRequest
import us.snakepit.hylo.core.network.di.GatewayEngineScope
import us.snakepit.hylo.core.protocol.GatewayEvent
import us.snakepit.hylo.core.protocol.ServerRequestPayload
import us.snakepit.hylo.system.intent.HyloSystemIntents
import java.util.concurrent.atomic.AtomicBoolean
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
class HyloLiveUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val machineDao: MachineDao,
    private val gatewaySessionEngine: GatewaySessionEngine,
    @GatewayEngineScope private val scope: CoroutineScope,
) {
    private val notificationManager: NotificationManager =
        context.getSystemService(NotificationManager::class.java)

    private data class LiveRunEntry(
        val notificationId: Int,
        val snapshot: LiveTurnSnapshot,
        val activeSubagentIds: MutableSet<String> = LinkedHashSet(),
    )

    private val _activeTurn = MutableStateFlow<LiveTurnSnapshot?>(null)
    val activeTurn: StateFlow<LiveTurnSnapshot?> = _activeTurn.asStateFlow()

    private val runLock = Any()
    private val activeRuns = LinkedHashMap<String, LiveRunEntry>()

    private val approvalLock = Any()
    private val appInForeground = AtomicBoolean(false)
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

        notificationManager.createNotificationChannel(liveChannel)
        notificationManager.createNotificationChannel(approvalChannel)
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
        val profile = machine?.activeProfileName?.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
            ?: MachineEntity.DEFAULT_PROFILE_NAME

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
                val current = synchronized(runLock) { activeRuns[targetKey]?.snapshot } ?: return
                if (current.stage != LiveTurnStage.STREAMING) {
                    publishLiveUpdateForSession(
                        targetKey,
                        current.copy(
                            stage = LiveTurnStage.STREAMING,
                            detail = "Streaming response…",
                            progress = LiveTurnStage.STREAMING.defaultProgress,
                        ),
                    )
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
                        activeRuns[targetKey] = LiveRunEntry(nid, updated, subIds)
                        notificationIdToPublish = nid
                        snapshotToPublish = updated
                        refreshPrimaryActiveTurnLocked()
                    }
                }

                if (shouldClear) {
                    clearSessionLiveUpdate(targetKey)
                } else if (snapshotToPublish != null) {
                    notifyLiveUpdate(notificationIdToPublish, snapshotToPublish!!)
                }
            }

            is GatewayEvent.MessageComplete -> {
                val targetKey = sessionId.ifBlank { primaryActiveSessionKey() } ?: return
                val current = synchronized(runLock) { activeRuns[targetKey] } ?: return
                if (current.activeSubagentIds.isEmpty()) {
                    clearSessionLiveUpdate(targetKey)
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
            )
            refreshPrimaryActiveTurnLocked()
        }
        notifyLiveUpdate(notificationId, snapshot)
    }

    private fun notifyLiveUpdate(notificationId: Int, snapshot: LiveTurnSnapshot) {
        if (!canPostNotifications(context)) return
        ensureChannelsCreated()
        val notification = buildLiveUpdateNotification(snapshot, notificationId)
        notificationManager.notify(notificationId, notification)
    }

    private fun clearSessionLiveUpdate(sessionKey: String) {
        val removedId: Int? = synchronized(runLock) {
            val entry = activeRuns.remove(sessionKey)
            refreshPrimaryActiveTurnLocked()
            entry?.notificationId
        }
        if (removedId != null) {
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
            is ServerRequestPayload.Unsupported -> {
                "Action required" to "Open Hylo to respond to ${request.method}."
            }
        }

        val tapIntent = HyloSystemIntents.openSessionIntent(
            context = context,
            machineId = request.machineId,
            profileName = primaryMachine?.activeProfileName?.ifBlank { "default" } ?: "default",
            sessionId = request.sessionId,
            title = title,
        )
        val contentIntent = HyloSystemIntents.activityPendingIntent(
            context = context,
            requestCode = approvalNotificationId(request.id),
            intent = tapIntent,
        )

        return NotificationCompat.Builder(context, CHANNEL_APPROVALS)
            .setSmallIcon(R.drawable.ic_hylo_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()
    }

    fun canPostPromotedLiveUpdates(): Boolean = if (Build.VERSION.SDK_INT >= 36) {
        notificationManager.canPostPromotedNotifications()
    } else {
        canPostNotifications(context)
    }

    companion object {
        const val CHANNEL_LIVE_UPDATES: String = "hylo_live_updates"
        const val CHANNEL_APPROVALS: String = "hylo_approvals"
        const val LIVE_UPDATE_NOTIFICATION_ID: Int = 5100
        private const val APPROVAL_NOTIFICATION_BASE_ID: Int = 5200
        private const val EXTRA_REQUEST_PROMOTED_ONGOING: String = "android.requestPromotedOngoing"

        private val COLOR_SEGMENT_THINKING: Int = Color.parseColor("#6246EA")
        private val COLOR_SEGMENT_TOOLS: Int = Color.parseColor("#007A87")
        private val COLOR_SEGMENT_STREAMING: Int = Color.parseColor("#1F7A5A")

        fun approvalNotificationId(requestId: String): Int =
            APPROVAL_NOTIFICATION_BASE_ID + (requestId.hashCode() and 0x0FFF)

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
    }
}
