package us.snakepit.hylo

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import us.snakepit.hylo.coil.HardenedCoilImageLoader
import us.snakepit.hylo.core.database.dao.MachineDao
import us.snakepit.hylo.core.network.di.GatewayEngineScope
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Provider

@HiltAndroidApp
class HyloApplication : Application(), SingletonImageLoader.Factory {

    @Inject
    lateinit var okHttpClientProvider: Provider<OkHttpClient>

    @Inject
    lateinit var machineDaoProvider: Provider<MachineDao>

    @Inject
    @GatewayEngineScope
    lateinit var engineScope: CoroutineScope

    private val allowPrivateCleartextFlag = AtomicBoolean(false)

    override fun onCreate() {
        super.onCreate()
        if (::engineScope.isInitialized && ::machineDaoProvider.isInitialized) {
            engineScope.launch {
                machineDaoProvider.get().observePrimaryMachine().collectLatest { primary ->
                    allowPrivateCleartextFlag.set(primary?.allowPrivateCleartext == true)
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
