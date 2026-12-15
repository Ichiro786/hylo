package us.snakepit.hylo.ui.chat

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import us.snakepit.hylo.core.designsystem.motion.HyloMotion
import us.snakepit.hylo.core.designsystem.shape.HyloShapeTokens
import us.snakepit.hylo.core.genui.safety.GenUiSafetyFilter
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Immutable
data class LinkPreviewMetadata(
    val url: String,
    val domain: String,
    val title: String,
    val description: String = "",
    val imageUrl: String? = null,
    val siteName: String? = null,
)

interface ChatLinkPreviewFetcher {
    suspend fun fetchPreview(url: String): LinkPreviewMetadata?
}

private object NoOpChatLinkPreviewFetcher : ChatLinkPreviewFetcher {
    override suspend fun fetchPreview(url: String): LinkPreviewMetadata? = null
}

val LocalChatLinkPreviewFetcher: ProvidableCompositionLocal<ChatLinkPreviewFetcher> =
    staticCompositionLocalOf { NoOpChatLinkPreviewFetcher }

private val FENCED_CODE_BACKTICK_REGEX = Regex("""```[\s\S]*?```|~~~[\s\S]*?~~~""")
private val INLINE_CODE_SPAN_REGEX = Regex("""`+[^`\n]*?`+""")
private val MARKDOWN_LINK_URL_REGEX = Regex("""\[[^\]]*\]\(([^()\s]*(?:\([^()\s]*\)[^()\s]*)*)\)""")
private val BARE_URL_REGEX = Regex("""https?://[^\s<>\[\]"`]+""", RegexOption.IGNORE_CASE)
private val TRAILING_PUNCTUATION = setOf('.', ',', ';', ':', '!', '?', '\'', '"')
private val TITLE_TAG_REGEX = Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE)
private val META_TAG_REGEX = Regex("""<meta\b([^>]*)/?>""", RegexOption.IGNORE_CASE)
private val ATTR_REGEX = Regex(
    """([A-Za-z_:][A-Za-z0-9_.:-]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))""",
)

/**
 * Extracts up to [maxUrls] unique, public `https://` URLs from Markdown prose (ignoring code blocks
 * and inline code spans, and rejecting cleartext `http://` or private/loopback/local hosts).
 */
fun extractPreviewableUrls(
    text: String,
    maxUrls: Int = 3,
): List<String> {
    if (text.isBlank() || maxUrls <= 0) return emptyList()
    var scrubbed = FENCED_CODE_BACKTICK_REGEX.replace(text, " ")
    scrubbed = INLINE_CODE_SPAN_REGEX.replace(scrubbed, " ")

    val orderedCandidates = mutableListOf<Pair<Int, String>>()
    scrubbed = MARKDOWN_LINK_URL_REGEX.replace(scrubbed) { match ->
        orderedCandidates += match.range.first to match.groupValues[1]
        " ".repeat(match.value.length)
    }
    for (match in BARE_URL_REGEX.findAll(scrubbed)) {
        orderedCandidates += match.range.first to match.value
    }

    val seen = LinkedHashSet<String>()
    for ((_, raw) in orderedCandidates.sortedBy { it.first }) {
        val cleaned = trimUrlTrailingPunctuation(raw)
        val safeUrl = GenUiSafetyFilter.sanitizeHttpUrl(cleaned) ?: continue
        val parsed = safeUrl.toHttpUrlOrNull() ?: continue
        if (!parsed.isHttps) continue
        if (!isPublicPreviewHost(parsed.host)) continue
        seen += parsed.toString()
        if (seen.size >= maxUrls) break
    }
    return seen.toList()
}

internal fun isPublicPreviewHost(
    host: String,
    allowLoopbackForTests: Boolean = false,
): Boolean {
    val normalized = host.trim().trimStart('[').trimEnd(']').lowercase(Locale.US)
    if (normalized.isEmpty()) return false
    if (normalized == "localhost" || normalized == "ip6-localhost" || normalized == "0.0.0.0") {
        return allowLoopbackForTests && normalized == "localhost"
    }
    if (normalized.endsWith(".local") || normalized.endsWith(".internal") || normalized.endsWith(".localhost")) {
        return false
    }
    if (allowLoopbackForTests && (normalized == "127.0.0.1" || normalized == "::1")) {
        return true
    }

    // Check IPv4 literals or IPv6 literals directly without triggering DNS lookups on hostnames.
    val looksLikeIp = normalized.all { it in '0'..'9' || it == '.' } || ':' in normalized
    if (looksLikeIp) {
        val addr = runCatching { InetAddress.getByName(normalized) }.getOrNull() ?: return false
        if (addr.isAnyLocalAddress ||
            addr.isLoopbackAddress ||
            addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress ||
            addr.isMulticastAddress
        ) {
            return false
        }
        val bytes = addr.address
        if (bytes.size == 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            // CGNAT 100.64.0.0/10 & RFC1918
            if (b0 == 100 && b1 in 64..127) return false
            if (b0 == 10 || (b0 == 172 && b1 in 16..31) || (b0 == 192 && b1 == 168)) return false
        } else if (bytes.size == 16) {
            val b0 = bytes[0].toInt() and 0xFF
            // Unique Local IPv6 fc00::/7
            if ((b0 and 0xFE) == 0xFC) return false
        }
    }
    return true
}

/**
 * Parses OpenGraph / Twitter / standard `<meta>` and `<title>` tags from HTML into [LinkPreviewMetadata].
 */
fun parseLinkPreviewHtml(
    url: String,
    html: String,
    allowLoopbackImagesForTests: Boolean = false,
): LinkPreviewMetadata {
    val parsedUrl = url.toHttpUrlOrNull()
    val domain = parsedUrl?.host?.removePrefix("www.").orEmpty().ifBlank { url }
    val defaultTitle = buildDefaultUrlTitle(url, domain)

    if (html.isBlank()) {
        return LinkPreviewMetadata(
            url = url,
            domain = domain,
            title = defaultTitle,
        )
    }

    val metaValues = LinkedHashMap<String, String>()
    for (match in META_TAG_REGEX.findAll(html)) {
        val attrsText = match.groupValues[1]
        var key: String? = null
        var content: String? = null
        for (attr in ATTR_REGEX.findAll(attrsText)) {
            val attrName = attr.groupValues[1].lowercase(Locale.US)
            val attrVal = attr.groupValues[2].ifEmpty {
                attr.groupValues[3].ifEmpty { attr.groupValues[4] }
            }
            when (attrName) {
                "property", "name", "itemprop" -> key = attrVal.trim().lowercase(Locale.US)
                "content" -> content = attrVal
            }
        }
        if (!key.isNullOrBlank() && !content.isNullOrBlank()) {
            metaValues.putIfAbsent(key, decodeHtmlEntities(content).replace(Regex("""\s+"""), " ").trim())
        }
    }

    val titleTag = TITLE_TAG_REGEX.find(html)?.groupValues?.getOrNull(1)
        ?.let(::decodeHtmlEntities)
        ?.replace(Regex("""\s+"""), " ")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

    val resolvedTitle = listOfNotNull(
        metaValues["og:title"],
        metaValues["twitter:title"],
        titleTag,
    ).firstOrNull { it.isNotBlank() }?.take(160) ?: defaultTitle

    val resolvedDescription = listOfNotNull(
        metaValues["og:description"],
        metaValues["twitter:description"],
        metaValues["description"],
    ).firstOrNull { it.isNotBlank() }?.take(260).orEmpty()

    val resolvedSiteName = metaValues["og:site_name"]?.takeIf { it.isNotBlank() }?.take(64)

    val rawImage = listOfNotNull(
        metaValues["og:image:secure_url"],
        metaValues["og:image"],
        metaValues["twitter:image"],
        metaValues["twitter:image:src"],
    ).firstOrNull { it.isNotBlank() }

    val resolvedImageUrl = rawImage?.let { candidate ->
        val resolved = parsedUrl?.resolve(candidate)?.toString() ?: candidate
        val imgHttpUrl = resolved.toHttpUrlOrNull()
        val schemeOk = if (allowLoopbackImagesForTests) {
            resolved.startsWith("https://", ignoreCase = true) || resolved.startsWith("http://", ignoreCase = true)
        } else {
            imgHttpUrl?.isHttps == true
        }
        if (imgHttpUrl != null && schemeOk && isPublicPreviewHost(imgHttpUrl.host, allowLoopbackImagesForTests)) {
            imgHttpUrl.toString()
        } else {
            null
        }
    }

    return LinkPreviewMetadata(
        url = url,
        domain = domain,
        title = resolvedTitle,
        description = resolvedDescription,
        imageUrl = resolvedImageUrl,
        siteName = resolvedSiteName,
    )
}

@Singleton
class ChatLinkPreviewRepository internal constructor(
    okHttpClient: OkHttpClient,
    private val allowLoopbackForTests: Boolean,
) : ChatLinkPreviewFetcher {

    @Inject
    constructor(okHttpClient: OkHttpClient) : this(
        okHttpClient = okHttpClient,
        allowLoopbackForTests = false,
    )

    // Derived directly from Hylo's hardened shared OkHttpClient (`D11`) — never instantiated bare.
    private val previewClient: OkHttpClient = okHttpClient.newBuilder()
        .callTimeout(5, TimeUnit.SECONDS)
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<String, LinkPreviewMetadata>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LinkPreviewMetadata>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<LinkPreviewMetadata?>>()

    override suspend fun fetchPreview(url: String): LinkPreviewMetadata? {
        val httpUrl = url.toHttpUrlOrNull() ?: return null
        if (!allowLoopbackForTests && !httpUrl.isHttps) return null
        if (!isPublicPreviewHost(httpUrl.host, allowLoopbackForTests = allowLoopbackForTests)) return null
        val canonicalUrl = httpUrl.toString()

        synchronized(cacheLock) {
            cache[canonicalUrl]?.let { return it }
        }

        val fresh = CompletableDeferred<LinkPreviewMetadata?>()
        val existing = inFlight.putIfAbsent(canonicalUrl, fresh)
        if (existing != null) {
            return existing.await()
        }

        return try {
            val fetched = withContext(Dispatchers.IO) {
                fetchAndParse(canonicalUrl)
            } ?: buildFallbackMetadata(canonicalUrl)
            synchronized(cacheLock) {
                cache[canonicalUrl] = fetched
            }
            fresh.complete(fetched)
            fetched
        } catch (cancelled: CancellationException) {
            fresh.cancel(cancelled)
            throw cancelled
        } catch (_: Throwable) {
            val fallback = buildFallbackMetadata(canonicalUrl)
            synchronized(cacheLock) {
                cache[canonicalUrl] = fallback
            }
            fresh.complete(fallback)
            fallback
        } finally {
            inFlight.remove(canonicalUrl, fresh)
        }
    }

    private fun fetchAndParse(url: String): LinkPreviewMetadata? {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.1")
            .header("User-Agent", "HyloAndroid/1.0 LinkPreview")
            .get()
            .build()

        previewClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val finalUrl = response.request.url
            if (!allowLoopbackForTests && !finalUrl.isHttps) return null
            if (!isPublicPreviewHost(finalUrl.host, allowLoopbackForTests = allowLoopbackForTests)) return null

            val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.US)
            if (contentType.isNotBlank() && "html" !in contentType && "xhtml" !in contentType) {
                return null
            }

            val body = response.body ?: return null
            val bytes = readBoundedBytes(body.byteStream(), MAX_HTML_BYTES)
            val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
            val html = bytes.toString(charset)
            return parseLinkPreviewHtml(
                url = url,
                html = html,
                allowLoopbackImagesForTests = allowLoopbackForTests,
            )
        }
    }

    companion object {
        private const val MAX_CACHE_ENTRIES = 128
        private const val MAX_HTML_BYTES = 65_536
    }
}

@Composable
fun ChatLinkPreviewStrip(
    text: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onOpenUrl: ((String) -> Unit)? = null,
) {
    if (!enabled || text.isBlank()) return
    val urls = remember(text) { extractPreviewableUrls(text) }
    if (urls.isEmpty()) return

    val context = LocalContext.current
    val fetcher = LocalChatLinkPreviewFetcher.current
    val resolvedOpener = remember(onOpenUrl, context) {
        onOpenUrl ?: { rawUrl ->
            GenUiSafetyFilter.sanitizeHttpUrl(rawUrl)?.let { safeUrl ->
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        urls.forEachIndexed { index, url ->
            val fallback = remember(url) { buildFallbackMetadata(url) }
            var metadata by remember(url) { mutableStateOf(fallback) }

            LaunchedEffect(url, fetcher) {
                fetcher.fetchPreview(url)?.let { loaded ->
                    metadata = loaded
                }
            }

            LinkPreviewCard(
                metadata = metadata,
                onClick = { resolvedOpener(metadata.url) },
                modifier = Modifier.testTag("${ChatTestTags.CHAT_LINK_PREVIEW_PREFIX}$index"),
            )
        }
    }
}

@Composable
private fun LinkPreviewCard(
    metadata: LinkPreviewMetadata,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = HyloShapeTokens.Medium,
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
            .clip(HyloShapeTokens.Medium)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!metadata.imageUrl.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(HyloShapeTokens.Small)
                        .background(colorScheme.surfaceContainer),
                ) {
                    AsyncImage(
                        model = metadata.imageUrl,
                        contentDescription = metadata.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = metadata.siteName?.takeIf { it.isNotBlank() } ?: metadata.domain,
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = metadata.title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (metadata.description.isNotBlank()) {
                    Text(
                        text = metadata.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = "Open link",
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

private fun buildFallbackMetadata(url: String): LinkPreviewMetadata {
    val parsed = url.toHttpUrlOrNull()
    val domain = parsed?.host?.removePrefix("www.").orEmpty().ifBlank { url }
    return LinkPreviewMetadata(
        url = url,
        domain = domain,
        title = buildDefaultUrlTitle(url, domain),
    )
}

private fun buildDefaultUrlTitle(url: String, domain: String): String {
    val parsed = url.toHttpUrlOrNull() ?: return domain
    val path = parsed.encodedPath.trimEnd('/')
    return if (path.isBlank()) domain else "$domain$path"
}

private fun trimUrlTrailingPunctuation(raw: String): String {
    var trimmed = raw.trim()
    while (trimmed.isNotEmpty()) {
        val last = trimmed.last()
        val drop = when {
            last in TRAILING_PUNCTUATION -> true
            last == ')' -> trimmed.count { it == ')' } > trimmed.count { it == '(' }
            last == ']' -> trimmed.count { it == ']' } > trimmed.count { it == '[' }
            else -> false
        }
        if (!drop) break
        trimmed = trimmed.dropLast(1)
    }
    return trimmed
}

private fun readBoundedBytes(stream: java.io.InputStream, maxBytes: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(4096)
    var total = 0
    while (total < maxBytes) {
        val toRead = minOf(buf.size, maxBytes - total)
        val n = stream.read(buf, 0, toRead)
        if (n <= 0) break
        out.write(buf, 0, n)
        total += n
    }
    return out.toByteArray()
}

private fun decodeHtmlEntities(raw: String): String {
    if ('&' !in raw) return raw
    return raw
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&nbsp;", " ")
        .replace(Regex("""&#x([0-9a-fA-F]+);""")) { m ->
            val code = m.groupValues[1].toIntOrNull(16)
            if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else m.value
        }
        .replace(Regex("""&#(\d+);""")) { m ->
            val code = m.groupValues[1].toIntOrNull()
            if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else m.value
        }
}
