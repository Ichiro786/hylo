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
import us.snakepit.hylo.core.network.GatewaySessionEngine
import us.snakepit.hylo.core.network.PendingServerRequest
import us.snakepit.hylo.core.network.di.GatewayEngineScope
import us.snakepit.hylo.core.protocol.GatewayEvent
import us.snakepit.hylo.core.protocol.ServerRequestPayload
import us.snakepit.hylo.system.intent.HyloSystemIntents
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

    private val _activeTurn = MutableStateFlow<LiveTurnSnapshot?>(null)
    val activeTurn: StateFlow<LiveTurnSnapshot?> = _activeTurn.asStateFlow()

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
                    handleGatewayEvent(envelope.sessionId.orEmpty(), envelope.event)
                }
            }
            launch {
                gatewaySessionEngine.pendingServerRequests.collect { requests ->
                    syncApprovalAlerts(requests)
                }
            }
        }
    }

    internal fun handleGatewayEvent(sessionId: String, event: GatewayEvent) {
        val machine = primaryMachine
        val machineId = machine?.machineId.orEmpty()
        val profile = machine?.activeProfileName?.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
            ?: MachineEntity.DEFAULT_PROFILE_NAME

        when (event) {
            is GatewayEvent.MessageStart -> {
                if (sessionId.isBlank()) return
                val snapshot = LiveTurnSnapshot(
                    machineId = machineId,
                    profileName = profile,
                    sessionId = sessionId,
                    title = "@$profile · Working",
                    stage = LiveTurnStage.THINKING,
                    detail = event.payload.displayText?.takeIf { it.isNotBlank() } ?: "Thinking…",
                    progress = LiveTurnStage.THINKING.defaultProgress,
                    activeSubagents = _activeTurn.value?.activeSubagents ?: 0,
                )
                publishLiveUpdate(snapshot)
            }

            is GatewayEvent.ToolStart -> {
                val current = _activeTurn.value ?: LiveTurnSnapshot(
                    machineId = machineId,
                    profileName = profile,
                    sessionId = sessionId,
                    title = "@$profile · Working",
                )
                val nextCount = current.toolCount + 1
                val updated = current.copy(
                    sessionId = sessionId.ifBlank { current.sessionId },
                    stage = LiveTurnStage.TOOL_RUNNING,
                    detail = "Running ${event.payload.name.ifBlank { "tool" }}",
                    toolCount = nextCount,
                    progress = (40 + (nextCount * 6)).coerceAtMost(75),
                )
                publishLiveUpdate(updated)
            }

            is GatewayEvent.ToolProgress -> {
                val current = _activeTurn.value ?: return
                val pct = event.payload.percent?.coerceIn(30, 80) ?: current.progress
                val msg = event.payload.message?.takeIf { it.isNotBlank() }
                    ?: "Running ${event.payload.name.ifBlank { "tool" }}"
                publishLiveUpdate(current.copy(stage = LiveTurnStage.TOOL_RUNNING, detail = msg, progress = pct))
            }

            is GatewayEvent.MessageDelta -> {
                val current = _activeTurn.value ?: return
                if (current.stage != LiveTurnStage.STREAMING) {
                    publishLiveUpdate(
                        current.copy(
                            stage = LiveTurnStage.STREAMING,
                            detail = "Streaming response…",
                            progress = LiveTurnStage.STREAMING.defaultProgress,
                        ),
                    )
                }
            }

            is GatewayEvent.SessionTitle -> {
                val current = _activeTurn.value ?: return
                if (event.payload.title.isNotBlank() &&
                    (event.payload.sessionId.isBlank() || event.payload.sessionId == current.sessionId)
                ) {
                    publishLiveUpdate(current.copy(title = event.payload.title))
                }
            }

            is GatewayEvent.SubagentActivity -> {
                val payload = event.payload
                val current = _activeTurn.value ?: LiveTurnSnapshot(
                    machineId = machineId,
                    profileName = profile,
                    sessionId = sessionId,
                    title = "@$profile · Subagent",
                )
                val isCompleted = event.kind == GatewayEvent.EVENT_SUBAGENT_COMPLETE ||
                    payload.status in setOf("completed", "failed", "error", "interrupted", "timeout")
                val nextSubagents = if (isCompleted) {
                    (current.activeSubagents - 1).coerceAtLeast(0)
                } else {
                    (current.activeSubagents.coerceAtLeast(0) + if (event.kind == GatewayEvent.EVENT_SUBAGENT_START) 1 else 0)
                        .coerceAtLeast(1)
                }
                if (isCompleted && nextSubagents == 0 && current.stage == LiveTurnStage.SUBAGENT) {
                    clearLiveUpdate()
                } else {
                    val goalSnippet = payload.goal.takeIf { it.isNotBlank() }?.take(64)
                        ?: payload.toolName?.let { "Tool: $it" }
                        ?: "Subagent active"
                    publishLiveUpdate(
                        current.copy(
                            stage = LiveTurnStage.SUBAGENT,
                            detail = goalSnippet,
                            activeSubagents = nextSubagents,
                            progress = LiveTurnStage.SUBAGENT.defaultProgress,
                        ),
                    )
                }
            }

            is GatewayEvent.MessageComplete -> {
                val current = _activeTurn.value
                if (current != null && current.activeSubagents <= 0) {
                    clearLiveUpdate()
                } else if (current != null) {
                    publishLiveUpdate(
                        current.copy(
                            stage = LiveTurnStage.SUBAGENT,
                            detail = "${current.activeSubagents} subagent(s) still running",
                            progress = LiveTurnStage.SUBAGENT.defaultProgress,
                        ),
                    )
                }
            }

            else -> Unit
        }
    }

    internal fun syncApprovalAlerts(pendingRequests: List<PendingServerRequest>) {
        val currentIds = pendingRequests.mapTo(HashSet()) { it.id }

        // Cancel notifications for answered/dismissed requests.
        val removed = notifiedRequestIds.filterNot { it in currentIds }
        removed.forEach { requestId ->
            notificationManager.cancel(approvalNotificationId(requestId))
            notifiedRequestIds.remove(requestId)
        }

        // Notify any newly arrived interactive requests.
        pendingRequests.forEach { req ->
            if (req.id !in notifiedRequestIds) {
                postApprovalAlert(req)
                notifiedRequestIds.add(req.id)
            }
        }
    }

    fun publishLiveUpdate(snapshot: LiveTurnSnapshot) {
        _activeTurn.value = snapshot
        if (!canPostNotifications(context)) return
        ensureChannelsCreated()
        val notification = buildLiveUpdateNotification(snapshot)
        notificationManager.notify(LIVE_UPDATE_NOTIFICATION_ID, notification)
    }

    fun clearLiveUpdate() {
        _activeTurn.value = null
        notificationManager.cancel(LIVE_UPDATE_NOTIFICATION_ID)
    }

    fun postApprovalAlert(request: PendingServerRequest) {
        if (!canPostNotifications(context)) return
        ensureChannelsCreated()
        val notification = buildApprovalNotification(request)
        notificationManager.notify(approvalNotificationId(request.id), notification)
    }

    internal fun buildLiveUpdateNotification(snapshot: LiveTurnSnapshot): Notification {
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
            requestCode = LIVE_UPDATE_NOTIFICATION_ID,
            intent = tapIntent,
        )

        return if (Build.VERSION.SDK_INT >= 36) {
            buildAndroid16LiveUpdateNotification(snapshot, contentIntent)
        } else {
            NotificationCompat.Builder(context, CHANNEL_LIVE_UPDATES)
                .setSmallIcon(R.drawable.ic_hylo_qs_tile)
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
            .setSmallIcon(R.drawable.ic_hylo_qs_tile)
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
            .setSmallIcon(R.drawable.ic_hylo_qs_tile)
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
