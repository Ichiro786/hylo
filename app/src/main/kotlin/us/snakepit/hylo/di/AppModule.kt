package us.snakepit.hylo.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import us.snakepit.hylo.BuildConfig
import us.snakepit.hylo.core.network.di.HyloAppVersion
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    /**
     * The installed app version, announced to the gateway in `client.hello` next to the client
     * name and kind (`W2-D2`). `BuildConfig` only exists in `:app`, so the binding lives here.
     */
    @Provides
    @Singleton
    @HyloAppVersion
    fun provideHyloAppVersion(): String = BuildConfig.VERSION_NAME
}
