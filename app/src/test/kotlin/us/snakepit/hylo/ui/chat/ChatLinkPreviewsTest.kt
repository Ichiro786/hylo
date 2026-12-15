package us.snakepit.hylo.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import us.snakepit.hylo.core.designsystem.theme.HyloExpressiveTheme
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class ChatLinkPreviewsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun extractPreviewableUrls_filtersCodeUnsafeSchemesPrivateHostsAndCapsAtMax() {
        val text = """
            Check [Docs](https://developer.android.com/jetpack/compose?hl=en), https://kotlinlang.org/docs/home.html.
            Duplicate: https://kotlinlang.org/docs/home.html and [Balance](https://en.wikipedia.org/wiki/Function_(mathematics)).
            Extra valid fourth URL: https://github.com/google/material-components-android.
            Unsafe/cleartext/local ignored: http://example.com, https://localhost/admin, https://127.0.0.1/x, https://192.168.1.5/y, https://10.0.0.2/z, https://printer.local/, javascript:alert(1).
            Code ignored: `https://ignored-inline.example.com/`
            ```kotlin
            val url = "https://ignored-fenced.example.com/"
            ```
        """.trimIndent()

        val urls = extractPreviewableUrls(text, maxUrls = 3)
        assertEquals(
            listOf(
                "https://developer.android.com/jetpack/compose?hl=en",
                "https://kotlinlang.org/docs/home.html",
                "https://en.wikipedia.org/wiki/Function_(mathematics)",
            ),
            urls,
        )
    }

    @Test
    fun parseLinkPreviewHtml_extractsOpenGraphTwitterEntitiesAndRejectsUnsafeImages() {
        val html = """
            <!doctype html>
            <html>
            <head>
              <meta content="Kotlin &amp; Compose &#39;Guide&#39;" property="og:title">
              <meta name="description" content="Modern UI toolkit &quot;basics&quot;">
              <meta property="og:site_name" content="Kotlin Docs">
              <meta property="og:image" content="/assets/hero.png">
              <title>Fallback Title</title>
            </head>
            </html>
        """.trimIndent()

        val meta = parseLinkPreviewHtml(
            url = "https://kotlinlang.org/docs/compose.html",
            html = html,
        )
        assertEquals("Kotlin & Compose 'Guide'", meta.title)
        assertEquals("Modern UI toolkit \"basics\"", meta.description)
        assertEquals("Kotlin Docs", meta.siteName)
        assertEquals("kotlinlang.org", meta.domain)
        assertEquals("https://kotlinlang.org/assets/hero.png", meta.imageUrl)

        val unsafeImgHtml = """<meta property="og:title" content="Test"><meta property="og:image" content="http://127.0.0.1/leak.png">"""
        val safeMeta = parseLinkPreviewHtml("https://example.org/post", unsafeImgHtml)
        assertNull(safeMeta.imageUrl)
    }

    @Test
    fun repository_fetchesHtmlCachesRepeatedRequestsAndRejectsNonHtml() {
        val requestCounter = AtomicInteger(0)
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                requestCounter.incrementAndGet()
                return when (request.path) {
                    "/article" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "text/html; charset=utf-8")
                        .setBody(
                            """
                            <html><head>
                              <meta property="og:title" content="Mock Article Title">
                              <meta property="og:description" content="Concise article summary">
                              <meta property="og:site_name" content="MockSite">
                            </head></html>
                            """.trimIndent(),
                        )
                    "/binary" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/octet-stream")
                        .setBody("BINARY")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val repo = ChatLinkPreviewRepository(
            okHttpClient = OkHttpClient(),
            allowLoopbackForTests = true,
        )
        val articleUrl = server.url("/article").toString()
        val first = runBlocking { repo.fetchPreview(articleUrl) }
        val second = runBlocking { repo.fetchPreview(articleUrl) }

        assertEquals("Mock Article Title", first?.title)
        assertEquals("Concise article summary", first?.description)
        assertEquals("MockSite", first?.siteName)
        assertEquals(first, second)
        assertEquals("Cached fetch should issue only one HTTP GET", 1, requestCounter.get())

        val binaryUrl = server.url("/binary").toString()
        val binaryFallback = runBlocking { repo.fetchPreview(binaryUrl) }
        assertTrue(binaryFallback != null && binaryFallback.description.isEmpty())
    }

    @Test
    fun linkPreviewStrip_honorsEnabledToggleWithoutNetworkFetchWhenDisabled() {
        val fetchCount = AtomicInteger(0)
        val fakeFetcher = object : ChatLinkPreviewFetcher {
            override suspend fun fetchPreview(url: String): LinkPreviewMetadata {
                fetchCount.incrementAndGet()
                return LinkPreviewMetadata(
                    url = url,
                    domain = "developer.android.com",
                    title = "Jetpack Compose Guide",
                    description = "Build native Android UIs declaratively",
                    siteName = "Android Developers",
                )
            }
        }
        var previewsEnabled by mutableStateOf(false)

        composeTestRule.setContent {
            HyloExpressiveTheme {
                CompositionLocalProvider(LocalChatLinkPreviewFetcher provides fakeFetcher) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        ChatLinkPreviewStrip(
                            text = "See https://developer.android.com/compose for details.",
                            enabled = previewsEnabled,
                        )
                    }
                }
            }
        }

        composeTestRule.waitForIdle()
        assertEquals(0, fetchCount.get())
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_LINK_PREVIEW_PREFIX}0").assertDoesNotExist()

        previewsEnabled = true
        composeTestRule.waitForIdle()
        composeTestRule.waitUntil(timeoutMillis = 3_000L) { fetchCount.get() == 1 }
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_LINK_PREVIEW_PREFIX}0").assertIsDisplayed()
        composeTestRule.onNodeWithText("Jetpack Compose Guide").assertIsDisplayed()
        composeTestRule.onNodeWithText("Android Developers").assertIsDisplayed()
    }
}
