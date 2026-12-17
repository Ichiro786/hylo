package us.snakepit.hylo.core.network.di

import android.util.Log
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import us.snakepit.hylo.core.database.dao.AgentProfileDao
import us.snakepit.hylo.core.database.dao.MachineDao
import us.snakepit.hylo.core.network.BrowserStreamClientFactory
import us.snakepit.hylo.core.network.GatewaySessionEngine
import us.snakepit.hylo.core.network.HermesGatewayRestClient
import us.snakepit.hylo.core.network.NousPortalClient
import us.snakepit.hylo.core.network.TokenRefreshCoordinator
import us.snakepit.hylo.core.network.enforceCleartextEndpointSecurity
import us.snakepit.hylo.core.protocol.CanonicalClientIdentity
import us.snakepit.hylo.core.security.CredentialVault
import us.snakepit.hylo.core.security.EndpointSecurityValidator
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class GatewayEngineScope

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideOkHttpClient(
        endpointSecurityValidator: EndpointSecurityValidator,
    ): OkHttpClient = OkHttpClient.Builder()
        .enforceCleartextEndpointSecurity(endpointSecurityValidator)
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    @Provides
    @Singleton
    @GatewayEngineScope
    fun provideGatewayEngineScope(): CoroutineScope = CoroutineScope(
        SupervisorJob() +
            Dispatchers.IO +
            CoroutineExceptionHandler { _, throwable ->
                // Root application-scope uncaught exception guard for background gateway jobs.
                Log.w("NetworkModule", "Uncaught gateway scope error: ${throwable::class.java.simpleName}")
            },
    )

    @Provides
    @Singleton
    fun provideNousPortalClient(
        okHttpClient: OkHttpClient,
        credentialVault: CredentialVault,
        endpointSecurityValidator: EndpointSecurityValidator,
    ): NousPortalClient = NousPortalClient(
        okHttpClient = okHttpClient,
        credentialVault = credentialVault,
        endpointSecurityValidator = endpointSecurityValidator,
    )

    @Provides
    @Singleton
    fun provideTokenRefreshCoordinator(
        okHttpClient: OkHttpClient,
        credentialVault: CredentialVault,
        endpointSecurityValidator: EndpointSecurityValidator,
        nousPortalClient: NousPortalClient,
    ): TokenRefreshCoordinator = TokenRefreshCoordinator(
        okHttpClient = okHttpClient,
        credentialVault = credentialVault,
        endpointSecurityValidator = endpointSecurityValidator,
        cloudPassMinter = { cloudAgentId ->
            nousPortalClient.mintCloudAgentPassForRefresh(cloudAgentId)
        },
    )

    @Provides
    @Singleton
    fun provideHermesGatewayRestClient(
        okHttpClient: OkHttpClient,
        credentialVault: CredentialVault,
        endpointSecurityValidator: EndpointSecurityValidator,
        tokenRefreshCoordinator: TokenRefreshCoordinator,
    ): HermesGatewayRestClient = HermesGatewayRestClient(
        okHttpClient = okHttpClient,
        credentialVault = credentialVault,
        endpointSecurityValidator = endpointSecurityValidator,
        tokenRefreshCoordinator = tokenRefreshCoordinator,
    )

    @Provides
    @Singleton
    fun provideGatewaySessionEngine(
        okHttpClient: OkHttpClient,
        restClient: HermesGatewayRestClient,
        tokenRefreshCoordinator: TokenRefreshCoordinator,
        endpointSecurityValidator: EndpointSecurityValidator,
        credentialVault: CredentialVault,
        machineDao: MachineDao,
        agentProfileDao: AgentProfileDao,
        @GatewayEngineScope scope: CoroutineScope,
        @HyloAppVersion appVersion: String,
    ): GatewaySessionEngine = GatewaySessionEngine(
        okHttpClient = okHttpClient,
        restClient = restClient,
        tokenRefreshCoordinator = tokenRefreshCoordinator,
        endpointSecurityValidator = endpointSecurityValidator,
        credentialVault = credentialVault,
        machineDao = machineDao,
        agentProfileDao = agentProfileDao,
        scope = scope,
        // The handshake announces the same client identity (name, kind, version) as `session.create`.
        clientIdentity = CanonicalClientIdentity.hylo(version = appVersion),
    )

    @Provides
    @Singleton
    fun provideBrowserStreamClientFactory(
        okHttpClient: OkHttpClient,
        restClient: HermesGatewayRestClient,
        endpointSecurityValidator: EndpointSecurityValidator,
        credentialVault: CredentialVault,
    ): BrowserStreamClientFactory = BrowserStreamClientFactory(
        okHttpClient = okHttpClient,
        restClient = restClient,
        endpointSecurityValidator = endpointSecurityValidator,
        credentialVault = credentialVault,
    )
}

/** The installed Hylo version (`BuildConfig.VERSION_NAME`), bound by `:app`. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class HyloAppVersion
