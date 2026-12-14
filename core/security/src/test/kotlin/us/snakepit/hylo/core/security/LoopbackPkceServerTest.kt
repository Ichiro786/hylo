package us.snakepit.hylo.core.security

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

class LoopbackPkceServerTest {

    @Test
    fun rfc7636AppendixB_computesExactS256ChallengeAndRedactsVerifier() {
        // RFC 7636 Appendix B canonical S256 vector
        val rfcVerifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        val expectedChallenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"

        assertEquals(
            expectedChallenge,
            PkceChallengeGenerator.computeS256Challenge(rfcVerifier),
        )

        val generated = PkceChallengeGenerator.generate()
        assertEquals("S256", generated.codeChallengeMethod)
        assertTrue(generated.codeVerifier.length >= 43)
        assertFalse(generated.codeVerifier.contains("="))
        assertTrue(generated.state.length >= 43)
        assertFalse(generated.state.contains("="))
        assertEquals(
            PkceChallengeGenerator.computeS256Challenge(generated.codeVerifier),
            generated.codeChallenge,
        )

        val str = generated.toString()
        assertTrue(str.contains("[REDACTED]"))
        assertFalse(str.contains(generated.codeVerifier))
    }

    @Test(timeout = 10_000)
    fun loopbackServer_binds127001EphemeralPortAndReturnsIntentBounceOnValidCallback() = runBlocking {
        val server = LoopbackPkceServer()
        server.start().use { session ->
            assertTrue(session.port in 1..65535)
            assertEquals("http://127.0.0.1:${session.port}/cb", session.redirectUri)
            assertFalse(session.redirectUri.contains("localhost"))

            val authorizeUrl = session.buildAuthorizeUrl(
                baseUrl = "https://hermes.snakepit.us",
                provider = "nous",
            )
            assertTrue(authorizeUrl.startsWith("https://hermes.snakepit.us/auth/native/authorize?"))
            assertTrue(authorizeUrl.contains("provider=nous"))
            assertTrue(authorizeUrl.contains("code_challenge=${session.challenge.codeChallenge}"))
            assertTrue(authorizeUrl.contains("code_challenge_method=S256"))
            assertTrue(authorizeUrl.contains("state=${session.challenge.state}"))

            val callbackDeferred = async(Dispatchers.IO) {
                session.awaitCallback()
            }

            // Browser favicon probe must not kill the pending callback listener
            val faviconConn = (URL("http://127.0.0.1:${session.port}/favicon.ico").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3_000
                readTimeout = 3_000
            }
            assertEquals(404, faviconConn.responseCode)
            faviconConn.disconnect()

            val cbUrl = URL("http://127.0.0.1:${session.port}/cb?code=gw_123&state=${session.challenge.state}")
            val conn = (cbUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 3_000
                readTimeout = 3_000
            }
            assertEquals(200, conn.responseCode)
            val cacheControl = conn.getHeaderField("Cache-Control").orEmpty()
            assertTrue("Expected no-store header, got $cacheControl", cacheControl.contains("no-store"))
            val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()

            assertTrue(
                "Expected intent deep-link bounce in HTML: $html",
                html.contains("intent://auth-complete#Intent;scheme=hylo;package=us.snakepit.hylo;end"),
            )
            assertTrue("Expected fallback button in HTML: $html", html.contains("Return to Hylo"))

            val result = withTimeout(3_000) { callbackDeferred.await() }
            assertTrue("Expected Authorized, got $result", result is LoopbackCallbackResult.Authorized)
            val authorized = result as LoopbackCallbackResult.Authorized
            assertEquals("gw_123", authorized.code)
            assertEquals(session.challenge.codeVerifier, authorized.codeVerifier)
            assertEquals(session.redirectUri, authorized.redirectUri)

            val rendered = authorized.toString()
            assertTrue(rendered.contains("[REDACTED]"))
            assertFalse(rendered.contains("gw_123"))
            assertFalse(rendered.contains(session.challenge.codeVerifier))
            assertTrue(session.isClosed)
        }
    }

    @Test(timeout = 10_000)
    fun loopbackServer_rejectsMismatchedStateWith400AndFailsClosed() = runBlocking {
        val server = LoopbackPkceServer()
        server.start().use { session ->
            val callbackDeferred = async(Dispatchers.IO) {
                runCatching { session.awaitCallback() }
            }

            val forgedUrl = URL("http://127.0.0.1:${session.port}/cb?code=gw_attacker&state=forged_wrong_state")
            val conn = (forgedUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 3_000
                readTimeout = 3_000
            }
            assertEquals(400, conn.responseCode)
            conn.disconnect()

            val outcome = withTimeout(3_000) { callbackDeferred.await() }
            assertTrue("Expected awaitCallback to fail on state mismatch", outcome.isFailure)
            assertTrue(
                "Expected PkceStateMismatchException, got ${outcome.exceptionOrNull()}",
                outcome.exceptionOrNull() is PkceStateMismatchException,
            )
            assertTrue(session.isClosed)
        }
    }

    @Test(timeout = 10_000)
    fun loopbackServer_closesSocketCleanlyOnCancellationAndTimeout() = runBlocking {
        val server = LoopbackPkceServer()
        val session = server.start()
        val port = session.port
        var caughtCancellation = false

        val waiterJob = launch(Dispatchers.IO) {
            try {
                session.awaitCallback()
            } catch (e: CancellationException) {
                caughtCancellation = true
                throw e
            }
        }

        // Deterministic proof that awaitCallback() is actively serving inside accept()
        val probeConn = (URL("http://127.0.0.1:$port/favicon.ico").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 3_000
            readTimeout = 3_000
        }
        assertEquals(404, probeConn.responseCode)
        probeConn.disconnect()

        waiterJob.cancel()
        withTimeout(2_000) { waiterJob.join() }

        assertTrue(caughtCancellation)
        assertTrue(session.isClosed)

        try {
            Socket().use { sock ->
                sock.connect(InetSocketAddress("127.0.0.1", port), 500)
            }
            fail("Expected loopback socket on port $port to be closed after cancellation")
        } catch (_: ConnectException) {
            // Expected: socket closed cleanly
        }

        // Also verify short timeout closes cleanly
        server.start(timeoutMs = 120L).use { timedSession ->
            try {
                timedSession.awaitCallback()
                fail("Expected LoopbackPkceTimeoutException")
            } catch (_: LoopbackPkceTimeoutException) {
                assertTrue(timedSession.isClosed)
            }
        }
    }
}
