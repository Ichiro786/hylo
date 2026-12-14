package us.snakepit.hylo.core.network

import app.cash.turbine.test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import us.snakepit.hylo.core.security.EndpointRejectionReason
import us.snakepit.hylo.core.security.EndpointSecurityValidator
import us.snakepit.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class HermesGatewayRestClientTest {

    private lateinit var server: MockWebServer
    private lateinit var credentialVault: InMemoryCredentialVault
    private lateinit var validator: EndpointSecurityValidator
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var refreshCoordinator: TokenRefreshCoordinator
    private lateinit var restClient: HermesGatewayRestClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)

        credentialVault = InMemoryCredentialVault()
        validator = EndpointSecurityValidator()
        okHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        refreshCoordinator = TokenRefreshCoordinator(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = validator,
        )
        restClient = HermesGatewayRestClient(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = validator,
            tokenRefreshCoordinator = refreshCoordinator,
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun baseUrl(): String = "http://127.0.0.1:${server.port}"

    @Test
    fun preAuthProbe_parsesStatusAndInteractiveOrSessionTokenProviders() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/status" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """
                        {
                          "version": "0.9.4",
                          "release_date": "2026-12-14",
                          "gateway_running": true,
                          "gateway_state": "ready",
                          "auth_required": true,
                          "auth_providers": ["nous", "basic"],
                          "install_id": "inst-aurora-01"
                        }
                        """.trimIndent(),
                    )
                "/api/auth/providers" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """
                        {
                          "providers": [
                            {"name": "nous", "display_name": "Nous Account", "supports_password": false},
                            {"name": "basic", "display_name": "Gateway Password", "supports_password": true}
                          ]
                        }
                        """.trimIndent(),
                    )
                else -> MockResponse().setResponseCode(404)
            }
        }

        val probe = restClient.probeHost(
            baseUrl = "${baseUrl()}///",
            allowPrivateCleartext = true,
        )

        assertEquals(baseUrl(), probe.normalizedBaseUrl)
        assertEquals("0.9.4", probe.status.version)
        assertTrue(probe.status.gatewayRunning)
        assertTrue(probe.status.authRequired)
        assertEquals(2, probe.providers.size)
        assertEquals("nous", probe.providers[0].name)
        assertEquals(false, probe.providers[0].supportsPassword)
        assertEquals("basic", probe.providers[1].name)
        assertEquals(true, probe.providers[1].supportsPassword)

        // Verify empty providers list for Deployment Session Token mode (D7 / D9)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/providers" -> MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"providers": []}""")
                else -> MockResponse().setResponseCode(404)
            }
        }

        val tokenModeProviders = restClient.listAuthProviders(
            baseUrl = baseUrl(),
            allowPrivateCleartext = true,
        )
        assertTrue(tokenModeProviders.providers.isEmpty())
    }

    @Test
    fun preFlightValidator_rejectsCleartextWithoutOptInAndPublicCleartextBeforeOpeningSocket() = runTest {
        try {
            restClient.probeStatus(
                baseUrl = baseUrl(),
                allowPrivateCleartext = false,
            )
            fail("Expected cleartext rejection without opt-in")
        } catch (expected: GatewayNetworkException) {
            val err = expected.error
            assertTrue("Expected EndpointRejected, got $err", err is GatewayNetworkError.EndpointRejected)
            assertEquals(
                EndpointRejectionReason.CLEARTEXT_NOT_OPTED_IN,
                (err as GatewayNetworkError.EndpointRejected).reason,
            )
        }
        assertEquals("No HTTP socket may open on pre-flight rejection", 0, server.requestCount)

        val publicValidator = EndpointSecurityValidator {
            listOf(InetAddress.getByAddress(byteArrayOf(203.toByte(), 0, 113, 42)))
        }
        val publicClient = HermesGatewayRestClient(
            okHttpClient = okHttpClient,
            credentialVault = credentialVault,
            endpointSecurityValidator = publicValidator,
            tokenRefreshCoordinator = refreshCoordinator,
        )

        try {
            publicClient.probeStatus(
                baseUrl = "http://public.example.com:9120",
                allowPrivateCleartext = true,
            )
            fail("Expected public IP cleartext rejection")
        } catch (expected: GatewayNetworkException) {
            val err = expected.error
            assertTrue("Expected EndpointRejected, got $err", err is GatewayNetworkError.EndpointRejected)
            assertEquals(
                EndpointRejectionReason.PUBLIC_CLEARTEXT_FORBIDDEN,
                (err as GatewayNetworkError.EndpointRejected).reason,
            )
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun authenticatedRedirect_isRefusedWithoutFollowingOrLeakingBearerHeader() = runTest {
        val machineId = "machine-redirect-guard"
        credentialVault.saveNativeTokens(
            machineId = machineId,
            accessToken = "at_top_secret_bearer_token",
            refreshToken = "rt_top_secret",
            provider = "nous",
        )

        val observedRequests = CopyOnWriteArrayList<RecordedRequest>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                observedRequests.add(request)
                return when (request.path) {
                    "/api/profiles" -> MockResponse()
                        .setResponseCode(302)
                        .setHeader("Location", "${baseUrl()}/redirected-sink")
                    "/redirected-sink" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"profiles": []}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        try {
            restClient.listProfiles(
                machineId = machineId,
                baseUrl = baseUrl(),
                allowPrivateCleartext = true,
            )
            fail("Expected HTTP 302 redirect on authenticated endpoint to be refused")
        } catch (expected: GatewayNetworkException) {
            val err = expected.error
            assertTrue("Expected RedirectRefused, got $err", err is GatewayNetworkError.RedirectRefused)
            assertEquals(302, (err as GatewayNetworkError.RedirectRefused).statusCode)
        }

        assertEquals("OkHttp must never follow redirect on authenticated endpoint", 1, observedRequests.size)
        assertEquals("/api/profiles", observedRequests.single().path)
    }

    @Test
    fun concurrent401Calls_coalesceIntoSingleflightRefresh_rotateVaultAndReplayBothCallers() = runBlocking {
        val machineId = "machine-singleflight"
        credentialVault.saveCustomHeaders(
            machineId = machineId,
            customHeaders = mapOf("CF-Access-Client-Id" to "cf-client-123"),
        )
        credentialVault.saveNativeTokens(
            machineId = machineId,
            accessToken = "at_expired_v1",
            refreshToken = "rt_valid_v1",
            expiresAtEpochSeconds = 1_700_000_000L,
            provider = "nous",
            userId = "user-1",
        )

        val simultaneous401Barrier = CountDownLatch(2)
        val refreshCalls = AtomicInteger(0)
        val refreshRequestBodies = CopyOnWriteArrayList<String>()
        val refreshCustomHeaderValues = CopyOnWriteArrayList<String>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val authHeader = request.getHeader("Authorization")
                return when (request.path) {
                    "/api/profiles" -> {
                        if (authHeader == "Bearer at_expired_v1") {
                            simultaneous401Barrier.countDown()
                            simultaneous401Barrier.await(2, TimeUnit.SECONDS)
                            MockResponse()
                                .setResponseCode(401)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"detail":"Token expired"}""")
                        } else if (authHeader == "Bearer at_rotated_v2") {
                            MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody(
                                    """
                                    {
                                      "profiles": [
                                        {"name": "default", "display_name": "Hermes", "is_default": true}
                                      ]
                                    }
                                    """.trimIndent(),
                                )
                        } else {
                            MockResponse().setResponseCode(401)
                        }
                    }
                    "/api/auth/ws-ticket" -> {
                        if (authHeader == "Bearer at_expired_v1") {
                            simultaneous401Barrier.countDown()
                            simultaneous401Barrier.await(2, TimeUnit.SECONDS)
                            MockResponse()
                                .setResponseCode(401)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"detail":"Token expired"}""")
                        } else if (authHeader == "Bearer at_rotated_v2") {
                            MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"ticket": "wst_fresh_99", "ttl_seconds": 30}""")
                        } else {
                            MockResponse().setResponseCode(401)
                        }
                    }
                    "/auth/native/refresh" -> {
                        refreshCalls.incrementAndGet()
                        refreshRequestBodies.add(request.body.readUtf8())
                        refreshCustomHeaderValues.add(request.getHeader("CF-Access-Client-Id").orEmpty())
                        // Realistic network RTT window so concurrent callers overlap deterministically
                        Thread.sleep(75)
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(
                                """
                                {
                                  "access_token": "at_rotated_v2",
                                  "refresh_token": "rt_rotated_v2",
                                  "token_type": "Bearer",
                                  "expires_at": 1797300000.0,
                                  "provider": "nous",
                                  "user_id": "user-1"
                                }
                                """.trimIndent(),
                            )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val profilesDeferred = async(Dispatchers.IO) {
            restClient.listProfiles(
                machineId = machineId,
                baseUrl = baseUrl(),
                allowPrivateCleartext = true,
            )
        }
        val ticketDeferred = async(Dispatchers.IO) {
            restClient.mintWsTicket(
                machineId = machineId,
                baseUrl = baseUrl(),
                allowPrivateCleartext = true,
            )
        }

        val profilesResult = profilesDeferred.await()
        val ticketResult = ticketDeferred.await()

        assertEquals("Concurrent 401s must coalesce into exactly 1 refresh call", 1, refreshCalls.get())
        assertEquals(1, profilesResult.profiles.size)
        assertEquals("default", profilesResult.profiles.single().name)
        assertEquals("wst_fresh_99", ticketResult.ticket)
        assertEquals("cf-client-123", refreshCustomHeaderValues.single())
        assertTrue(refreshRequestBodies.single().contains("\"refresh_token\":\"rt_valid_v1\""))
        assertTrue(refreshRequestBodies.single().contains("\"provider\":\"nous\""))

        val rotatedVault = credentialVault.getCredentials(machineId)
        assertNotNull(rotatedVault)
        assertEquals("at_rotated_v2", rotatedVault?.accessToken)
        assertEquals("rt_rotated_v2", rotatedVault?.refreshToken)
        assertEquals(1_797_300_000L, rotatedVault?.expiresAtEpochSeconds)
        assertEquals("cf-client-123", rotatedVault?.customHeaders?.get("CF-Access-Client-Id"))
    }

    @Test
    fun refresh401SessionExpired_clearsAuthTokensPreservesCustomHeadersAndEmitsOutcome() = runTest {
        val machineId = "machine-expired"
        credentialVault.saveCustomHeaders(
            machineId = machineId,
            customHeaders = mapOf("CF-Access-Client-Id" to "cf-keep"),
        )
        credentialVault.saveNativeTokens(
            machineId = machineId,
            accessToken = "at_stale",
            refreshToken = "rt_revoked",
            provider = "nous",
        )

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/auth/me" -> MockResponse()
                    .setResponseCode(401)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"detail":"Unauthorized"}""")
                "/auth/native/refresh" -> MockResponse()
                    .setResponseCode(401)
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """
                        {
                          "error": "session_expired",
                          "detail": "Refresh token expired or invalid; start a new sign-in."
                        }
                        """.trimIndent(),
                    )
                else -> MockResponse().setResponseCode(404)
            }
        }

        refreshCoordinator.sessionExpiredEvents.test {
            try {
                restClient.fetchAuthMe(
                    machineId = machineId,
                    baseUrl = baseUrl(),
                    allowPrivateCleartext = true,
                )
                fail("Expected SessionExpired exception")
            } catch (expected: GatewayNetworkException) {
                assertTrue(
                    "Expected GatewayNetworkError.SessionExpired, got ${expected.error}",
                    expected.error is GatewayNetworkError.SessionExpired,
                )
            }

            val expiredEvent = awaitItem()
            assertEquals(machineId, expiredEvent.machineId)
            assertTrue(expiredEvent.detail.contains("Refresh token expired"))
            cancelAndIgnoreRemainingEvents()
        }

        val remainingCreds = credentialVault.getCredentials(machineId)
        assertNotNull("Custom proxy headers must survive auth token clear", remainingCreds)
        assertNull(remainingCreds?.accessToken)
        assertNull(remainingCreds?.refreshToken)
        assertNull(remainingCreds?.bearerToken)
        assertEquals("cf-keep", remainingCreds?.customHeaders?.get("CF-Access-Client-Id"))
    }

    @Test
    fun refresh503TransientOutage_preservesTokensInCredentialVault() = runTest {
        val machineId = "machine-idp-503"
        credentialVault.saveNativeTokens(
            machineId = machineId,
            accessToken = "at_before_503",
            refreshToken = "rt_preserve_me",
            provider = "nous",
        )

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/auth/native/refresh" -> MockResponse()
                    .setResponseCode(503)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"detail":"Auth provider 'nous' unreachable"}""")
                else -> MockResponse().setResponseCode(404)
            }
        }

        val outcome = refreshCoordinator.refresh(
            machineId = machineId,
            baseUrl = baseUrl(),
            allowPrivateCleartext = true,
            failedAccessToken = "at_before_503",
        )

        assertTrue("Expected TransientFailure on 503, got $outcome", outcome is AuthRefreshOutcome.TransientFailure)
        val transient = outcome as AuthRefreshOutcome.TransientFailure
        assertTrue(transient.error is GatewayNetworkError.HttpStatus)
        assertEquals(503, (transient.error as GatewayNetworkError.HttpStatus).statusCode)

        val preserved = credentialVault.getCredentials(machineId)
        assertEquals("at_before_503", preserved?.accessToken)
        assertEquals("rt_preserve_me", preserved?.refreshToken)
    }

    @Test
    fun redeemNativeCode_andVerifySessionTokenPurgesCandidateOnNon200() = runTest {
        val machineId = "machine-session-tok"
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/auth/native/token" -> {
                    val body = request.body.readUtf8()
                    if (body.contains("\"code\":\"gw_code_1\"") && body.contains("\"code_verifier\":\"ver_123\"")) {
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(
                                """
                                {
                                  "access_token": "at_pkce_1",
                                  "refresh_token": "rt_pkce_1",
                                  "token_type": "Bearer",
                                  "expires_at": 1797299999.0,
                                  "provider": "self-hosted",
                                  "user_id": "u-oidc"
                                }
                                """.trimIndent(),
                            )
                    } else {
                        MockResponse().setResponseCode(400)
                    }
                }
                "/api/auth/me" -> {
                    if (request.getHeader("Authorization") == "Bearer valid_deploy_tok") {
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(
                                """
                                {
                                  "user_id": "local",
                                  "display_name": "Local",
                                  "provider": "session-token",
                                  "expires_at": 0
                                }
                                """.trimIndent(),
                            )
                    } else {
                        MockResponse()
                            .setResponseCode(401)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"detail":"Unauthorized"}""")
                    }
                }
                else -> MockResponse().setResponseCode(404)
            }
        }

        val redeemed = restClient.redeemNativeCode(
            baseUrl = baseUrl(),
            allowPrivateCleartext = true,
            code = "gw_code_1",
            codeVerifier = "ver_123",
        )
        assertEquals("at_pkce_1", redeemed.accessToken)
        assertEquals("rt_pkce_1", redeemed.refreshToken)
        assertEquals("self-hosted", redeemed.provider)

        // D9: Non-200 on candidate Deployment Session Token purges it immediately
        try {
            restClient.verifySessionToken(
                machineId = machineId,
                baseUrl = baseUrl(),
                allowPrivateCleartext = true,
                sessionToken = "bad_deploy_tok",
            )
            fail("Expected invalid session token to fail verification")
        } catch (_: GatewayNetworkException) {
            // expected
        }
        assertNull("Invalid candidate session token must be purged immediately", credentialVault.getCredentials(machineId))

        // Valid Deployment Session Token remains stored in vault
        val authMe = restClient.verifySessionToken(
            machineId = machineId,
            baseUrl = baseUrl(),
            allowPrivateCleartext = true,
            sessionToken = "valid_deploy_tok",
        )
        assertEquals("local", authMe.userId)
        assertEquals("valid_deploy_tok", credentialVault.getCredentials(machineId)?.sessionToken)
    }
}
