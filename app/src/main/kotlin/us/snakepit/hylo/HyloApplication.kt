package us.snakepit.hylo

import android.app.Activity
import android.app.Application
import android.os.Bundle
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import us.snakepit.hylo.coil.HardenedCoilImageLoader
import us.snakepit.hylo.core.database.dao.MachineDao
import us.snakepit.hylo.core.database.dao.SessionSummaryDao
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.network.di.GatewayEngineScope
import us.snakepit.hylo.system.notifications.HyloLiveUpdateManager
import us.snakepit.hylo.system.widget.HyloWidgetUpdater
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Provider

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidApp
class HyloApplication : Application(), SingletonImageLoader.Factory {

    @Inject
    lateinit var okHttpClientProvider: Provider<OkHttpClient>

    @Inject
    lateinit var machineDaoProvider: Provider<MachineDao>

    @Inject
    lateinit var sessionSummaryDaoProvider: Provider<SessionSummaryDao>

    @Inject
    lateinit var liveUpdateManagerProvider: Provider<HyloLiveUpdateManager>

    @Inject
    @GatewayEngineScope
    lateinit var engineScope: CoroutineScope

    private val allowPrivateCleartextFlag = AtomicBoolean(false)

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(
            object : ActivityLifecycleCallbacks {
                private var startedActivities = 0

                override fun onActivityStarted(activity: Activity) {
                    startedActivities++
                    if (::liveUpdateManagerProvider.isInitialized) {
                        liveUpdateManagerProvider.get().setAppInForeground(startedActivities > 0)
                    }
                }

                override fun onActivityStopped(activity: Activity) {
                    startedActivities = (startedActivities - 1).coerceAtLeast(0)
                    if (::liveUpdateManagerProvider.isInitialized) {
                        liveUpdateManagerProvider.get().setAppInForeground(startedActivities > 0)
                    }
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityResumed(activity: Activity) = Unit
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            },
        )
        if (::liveUpdateManagerProvider.isInitialized) {
            liveUpdateManagerProvider.get().startObserving()
        }
        if (::engineScope.isInitialized && ::machineDaoProvider.isInitialized) {
            engineScope.launch {
                machineDaoProvider.get().observePrimaryMachine().collectLatest { primary ->
                    allowPrivateCleartextFlag.set(primary?.allowPrivateCleartext == true)
                    HyloWidgetUpdater.refreshAllWidgetsAsync(this@HyloApplication)
                }
            }
            if (::sessionSummaryDaoProvider.isInitialized) {
                engineScope.launch {
                    machineDaoProvider.get().observePrimaryMachine()
                        .distinctUntilChanged { a, b ->
                            a?.machineId == b?.machineId && a?.activeProfileName == b?.activeProfileName
                        }
                        .flatMapLatest { primary ->
                            if (primary == null) {
                                flowOf(emptyList())
                            } else {
                                val profile = primary.activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
                                sessionSummaryDaoProvider.get().observeActiveRoster(primary.machineId, profile)
                            }
                        }
                        .collectLatest {
                            HyloWidgetUpdater.refreshAllWidgetsAsync(this@HyloApplication)
                        }
                }
            }
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        HardenedCoilImageLoader.build(
            context = context,
            sharedOkHttpClientProvider = { okHttpClientProvider.get() },
            allowPrivateCleartextProvider = { allowPrivateCleartextFlag.get() },
        )
}
