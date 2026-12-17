package us.snakepit.hylo.system.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import us.snakepit.hylo.R
import us.snakepit.hylo.core.database.dao.MachineDao
import us.snakepit.hylo.core.database.dao.SessionSummaryDao
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.database.entity.SessionSummaryEntity
import us.snakepit.hylo.system.intent.HyloSystemIntents
import us.snakepit.hylo.ui.navigation.TopLevelDestination

@EntryPoint
@InstallIn(SingletonComponent::class)
interface HyloWidgetEntryPoint {
    fun machineDao(): MachineDao
    fun sessionSummaryDao(): SessionSummaryDao
}

data class WidgetSnapshot(
    val hostDisplayName: String = "Hylo",
    val activeProfileName: String = MachineEntity.DEFAULT_PROFILE_NAME,
    val machineId: String = "",
    val recentSessions: List<SessionSummaryEntity> = emptyList(),
)

object HyloWidgetUpdater {
    private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val WIDGET_REFRESH_DEBOUNCE_MS = 1_500L

    @Volatile
    private var pendingRefreshJob: Job? = null

    fun refreshAllWidgetsAsync(context: Context) {
        val appContext = context.applicationContext
        synchronized(this) {
            pendingRefreshJob?.cancel()
            pendingRefreshJob = widgetScope.launch {
                delay(WIDGET_REFRESH_DEBOUNCE_MS)
                refreshAllWidgetsNow(appContext)
            }
        }
    }

    suspend fun refreshAllWidgetsNow(context: Context) {
        val appWidgetManager = AppWidgetManager.getInstance(context) ?: return
        val quickIds = appWidgetManager.getAppWidgetIds(
            ComponentName(context, HyloQuickLauncherWidgetProvider::class.java),
        )
        val recentIds = appWidgetManager.getAppWidgetIds(
            ComponentName(context, HyloRecentChatsWidgetProvider::class.java),
        )
        if (quickIds.isEmpty() && recentIds.isEmpty()) return

        val snapshot = loadSnapshot(context)
        if (quickIds.isNotEmpty()) {
            val views = buildQuickLauncherViews(context, snapshot)
            quickIds.forEach { id -> appWidgetManager.updateAppWidget(id, views) }
        }
        if (recentIds.isNotEmpty()) {
            val views = buildRecentChatsViews(context, snapshot)
            recentIds.forEach { id -> appWidgetManager.updateAppWidget(id, views) }
        }
    }

    suspend fun loadSnapshot(context: Context): WidgetSnapshot {
        val entryPoint = runCatching {
            EntryPointAccessors.fromApplication(context.applicationContext, HyloWidgetEntryPoint::class.java)
        }.getOrNull() ?: return WidgetSnapshot()

        val primary = runCatching {
            entryPoint.machineDao().observePrimaryMachine().firstOrNull()
        }.getOrNull() ?: return WidgetSnapshot()

        val profile = primary.activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
        val sessions = runCatching {
            entryPoint.sessionSummaryDao()
                .listForProfile(primary.machineId, profile, includeArchived = false)
                .filterNot { it.source.equals("cron", ignoreCase = true) || it.source.equals("cron_output", ignoreCase = true) }
                .take(3)
        }.getOrDefault(emptyList())

        return WidgetSnapshot(
            hostDisplayName = primary.displayName.ifBlank { "Hylo" },
            activeProfileName = profile,
            machineId = primary.machineId,
            recentSessions = sessions,
        )
    }

    fun buildQuickLauncherViews(
        context: Context,
        snapshot: WidgetSnapshot,
    ): RemoteViews = RemoteViews(context.packageName, R.layout.widget_hylo_quick_launcher).apply {
        setTextViewText(R.id.widget_host_title, snapshot.hostDisplayName)
        setTextViewText(R.id.widget_profile_subtitle, "@${snapshot.activeProfileName}")

        setOnClickPendingIntent(
            R.id.widget_btn_new_chat,
            HyloSystemIntents.activityPendingIntent(
                context = context,
                requestCode = REQ_QUICK_NEW_CHAT,
                intent = HyloSystemIntents.newChatIntent(context, profileOverride = snapshot.activeProfileName),
            ),
        )
        setOnClickPendingIntent(
            R.id.widget_btn_agents,
            HyloSystemIntents.activityPendingIntent(
                context = context,
                requestCode = REQ_QUICK_AGENTS,
                intent = HyloSystemIntents.openDestinationIntent(context, TopLevelDestination.AGENTS),
            ),
        )
        setOnClickPendingIntent(
            R.id.widget_btn_routines,
            HyloSystemIntents.activityPendingIntent(
                context = context,
                requestCode = REQ_QUICK_ROUTINES,
                intent = HyloSystemIntents.openDestinationIntent(context, TopLevelDestination.ROUTINES),
            ),
        )
        setOnClickPendingIntent(
            R.id.widget_btn_host,
            HyloSystemIntents.activityPendingIntent(
                context = context,
                requestCode = REQ_QUICK_HOST,
                intent = HyloSystemIntents.openDestinationIntent(context, TopLevelDestination.HOST),
            ),
        )
    }

    fun buildRecentChatsViews(
        context: Context,
        snapshot: WidgetSnapshot,
    ): RemoteViews = RemoteViews(context.packageName, R.layout.widget_hylo_recent_chats).apply {
        setTextViewText(R.id.widget_recents_host, snapshot.hostDisplayName)
        setTextViewText(R.id.widget_recents_profile, "@${snapshot.activeProfileName} · Recent chats")
        setOnClickPendingIntent(
            R.id.widget_recents_btn_new,
            HyloSystemIntents.activityPendingIntent(
                context = context,
                requestCode = REQ_RECENTS_NEW_CHAT,
                intent = HyloSystemIntents.newChatIntent(context, profileOverride = snapshot.activeProfileName),
            ),
        )

        val rowIds = listOf(
            R.id.widget_recents_row_1,
            R.id.widget_recents_row_2,
            R.id.widget_recents_row_3,
        )
        if (snapshot.recentSessions.isEmpty()) {
            setViewVisibility(R.id.widget_recents_empty, View.VISIBLE)
            rowIds.forEach { setViewVisibility(it, View.GONE) }
        } else {
            setViewVisibility(R.id.widget_recents_empty, View.GONE)
            rowIds.forEachIndexed { idx, viewId ->
                val session = snapshot.recentSessions.getOrNull(idx)
                if (session == null) {
                    setViewVisibility(viewId, View.GONE)
                } else {
                    setViewVisibility(viewId, View.VISIBLE)
                    val title = session.title.ifBlank { session.preview.ifBlank { session.sessionId } }
                    val prefix = if (session.isRunning) "● " else ""
                    setTextViewText(viewId, "$prefix$title")
                    setOnClickPendingIntent(
                        viewId,
                        HyloSystemIntents.activityPendingIntent(
                            context = context,
                            requestCode = REQ_RECENTS_ROW_BASE + idx,
                            intent = HyloSystemIntents.openSessionIntent(
                                context = context,
                                machineId = session.machineId,
                                profileName = session.profileName,
                                sessionId = session.sessionId,
                                title = title,
                                model = session.model,
                            ),
                        ),
                    )
                }
            }
        }
    }

    fun requestPinQuickWidget(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context) ?: return false
        if (!manager.isRequestPinAppWidgetSupported) return false
        val provider = ComponentName(context, HyloQuickLauncherWidgetProvider::class.java)
        return manager.requestPinAppWidget(provider, null, null)
    }

    internal const val REQ_QUICK_NEW_CHAT = 5501
    internal const val REQ_QUICK_AGENTS = 5502
    internal const val REQ_QUICK_ROUTINES = 5503
    internal const val REQ_QUICK_HOST = 5504
    internal const val REQ_RECENTS_NEW_CHAT = 5505
    internal const val REQ_RECENTS_ROW_BASE = 5510
}

class HyloQuickLauncherWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val snapshot = HyloWidgetUpdater.loadSnapshot(context)
                val views = HyloWidgetUpdater.buildQuickLauncherViews(context, snapshot)
                appWidgetIds.forEach { id -> appWidgetManager.updateAppWidget(id, views) }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class HyloRecentChatsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val snapshot = HyloWidgetUpdater.loadSnapshot(context)
                val views = HyloWidgetUpdater.buildRecentChatsViews(context, snapshot)
                appWidgetIds.forEach { id -> appWidgetManager.updateAppWidget(id, views) }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
