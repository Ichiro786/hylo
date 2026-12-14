package us.snakepit.hylo.core.genui.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import us.snakepit.hylo.core.genui.state.GenUiBoardRepository
import us.snakepit.hylo.core.genui.state.GenUiLivingBoardRegistry
import us.snakepit.hylo.core.network.HermesGatewayRestClient
import us.snakepit.hylo.core.network.di.GatewayEngineScope
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object GenUiModule {

    @Provides
    @Singleton
    fun provideGenUiBoardRepository(
        restClient: HermesGatewayRestClient,
        @GatewayEngineScope scope: CoroutineScope,
    ): GenUiBoardRepository = GenUiBoardRepository(
        restClient = restClient,
        scope = scope,
    )

    @Provides
    @Singleton
    fun provideGenUiLivingBoardRegistry(): GenUiLivingBoardRegistry =
        GenUiLivingBoardRegistry()
}
