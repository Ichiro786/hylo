package us.snakepit.hylo

import android.app.Application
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
