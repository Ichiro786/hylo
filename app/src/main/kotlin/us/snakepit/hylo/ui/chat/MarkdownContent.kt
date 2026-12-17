package us.snakepit.hylo.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableBody
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableHead
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Document
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.Image as CmImage
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser
import us.snakepit.hylo.core.designsystem.component.ExtractedMarkdownMath
import us.snakepit.hylo.core.designsystem.component.HyloLoadingIndicator
import us.snakepit.hylo.core.designsystem.component.HyloMathBlockCard
import us.snakepit.hylo.core.designsystem.component.appendLatexInlineMath
import us.snakepit.hylo.core.designsystem.component.extractMarkdownMath
import us.snakepit.hylo.core.designsystem.component.splitTextByMathSentinels
import us.snakepit.hylo.core.designsystem.motion.HyloMotion
import us.snakepit.hylo.core.designsystem.shape.HyloShapeTokens
import us.snakepit.hylo.core.designsystem.type.HyloMonoFontFamily
import us.snakepit.hylo.core.genui.safety.GenUiSafetyFilter
import org.commonmark.node.Text as CmText

/**
 * Pure-Compose CommonMark + GFM Tables + GFM Strikethrough renderer for borderless assistant
 * prose (`W2-D7`, `docs/creative/DIRECTION-wave2-chat.md` §2.B & §2.C).
 *
 * - Never mounts a WebView or executes scripts.
 * - Sanitizes inline Markdown links strictly to `http://` and `https://` (`GenUiSafetyFilter.sanitizeHttpUrl`).
 * - Renders `JetBrains Mono` fenced code blocks with syntax token tinting and a `>= 48.dp` `"Copy"`
 *   -> `"Copied"` feedback control.
 * - Wraps GFM tables in a horizontal-scrolling `12.dp` `surfaceContainerLow` frame so narrow
 *   `320dp` phones never crush wide columns.
 */
@Composable
fun MarkdownContent(
    markdown: String,
    modifier: Modifier = Modifier,
    keyPrefix: String = "md",
    onOpenUrl: ((String) -> Unit)? = null,
) {
    if (markdown.isBlank()) return

    val context = LocalContext.current
    val localOpener = LocalHyloUrlOpener.current
    val resolvedUrlOpener = remember(onOpenUrl, localOpener, context) {
        { rawUrl: String ->
            val safeUrl = GenUiSafetyFilter.sanitizeHttpUrl(rawUrl)
            if (safeUrl != null) {
                val delegate = onOpenUrl ?: localOpener
                if (delegate != null) {
                    delegate(safeUrl)
                } else {
                    openSafeHyloUrl(context = context, rawUrl = safeUrl, openInApp = true)
                }
            }
        }
    }

    val (sealedPrefix, activeTail) = remember(markdown) {
        splitMarkdownForIncrementalParse(markdown)
    }
    val sealedBlocks = remember(sealedPrefix) {
        if (sealedPrefix.isBlank()) emptyList() else parseMarkdownBlocks(sealedPrefix)
    }
    val tailBlocks = remember(activeTail) {
        if (activeTail.isBlank()) emptyList() else parseMarkdownBlocks(activeTail)
    }
    val astBlocks = remember(sealedBlocks, tailBlocks) {
        when {
            sealedBlocks.isEmpty() -> tailBlocks
            tailBlocks.isEmpty() -> sealedBlocks
            else -> sealedBlocks + tailBlocks
        }
    }

    SelectionContainer(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            astBlocks.forEachIndexed { idx, block ->
                MarkdownBlockView(
                    block = block,
                    blockKey = "${keyPrefix}_$idx",
                    onOpenUrl = resolvedUrlOpener,
                )
            }
        }
    }
}

@Immutable
internal sealed interface MdBlockNode {
    @Immutable
    data class HeadingBlock(
        val level: Int,
        val inlines: List<MdInlineNode>,
    ) : MdBlockNode

    @Immutable
    data class ParagraphBlock(
        val inlines: List<MdInlineNode>,
    ) : MdBlockNode

    @Immutable
    data class CodeBlock(
        val language: String,
        val code: String,
    ) : MdBlockNode

    @Immutable
    data class MathBlock(
        val latex: String,
    ) : MdBlockNode

    @Immutable
    data class QuoteBlock(
        val children: List<MdBlockNode>,
    ) : MdBlockNode

    @Immutable
    data class ListBlock(
        val ordered: Boolean,
        val startNumber: Int,
        val items: List<List<MdBlockNode>>,
    ) : MdBlockNode

    @Immutable
    data class GfmTableBlock(
        val headers: List<List<MdInlineNode>>,
        val rows: List<List<List<MdInlineNode>>>,
    ) : MdBlockNode

    @Immutable
    data class ImageBlock(
        val source: String,
        val alt: String = "",
    ) : MdBlockNode

    data object DividerBlock : MdBlockNode
}

@Immutable
internal sealed interface MdInlineNode {
    @Immutable
    data class Plain(val text: String) : MdInlineNode

    @Immutable
    data class CodeSpan(val code: String) : MdInlineNode

    @Immutable
    data class InlineMath(val latex: String) : MdInlineNode

    @Immutable
    data class BlockMathSentinel(val latex: String) : MdInlineNode

    @Immutable
    data class ImageRef(
        val source: String,
        val alt: String = "",
    ) : MdInlineNode

    @Immutable
    data class Bold(val children: List<MdInlineNode>) : MdInlineNode

    @Immutable
    data class Italic(val children: List<MdInlineNode>) : MdInlineNode

    @Immutable
    data class Strike(val children: List<MdInlineNode>) : MdInlineNode

    @Immutable
    data class SafeLink(
        val url: String?,
        val children: List<MdInlineNode>,
    ) : MdInlineNode
}

private val sharedMarkdownParser: Parser by lazy {
    Parser.builder()
        .extensions(
            listOf(
                TablesExtension.create(),
                StrikethroughExtension.create(),
            ),
        )
        .build()
}

private val MATH_FENCE_LANGUAGES = setOf("math", "latex", "tex")

private val REFERENCE_LINK_DEF_REGEX = Regex("(?m)^ {0,3}\\[[^\\]]+]:")
private val CONTINUATION_MARKER_REGEX = Regex("^(?:[-*+]|\\d+[.)])(?:\\s|$).*")

internal fun splitMarkdownForIncrementalParse(markdown: String): Pair<String, String> {
    if (markdown.length < 400 || REFERENCE_LINK_DEF_REGEX.containsMatchIn(markdown)) {
        return "" to markdown
    }
    var inCodeFenceChar: Char? = null
    var codeFenceLen = 0
    var inMathBlock = false
    var prevWasBlank = false
    var candidateBlankEnd = -1
    var lastSafeSplit = -1
    var idx = 0
    val len = markdown.length

    while (idx < len) {
        val lineEnd = markdown.indexOf('\n', idx).let { if (it == -1) len else it + 1 }
        val rawLine = markdown.substring(idx, lineEnd).trimEnd('\r', '\n')
        val trimmed = rawLine.trim()

        if (inCodeFenceChar != null) {
            val fence = rawLine.trimStart()
            var count = 0
            while (count < fence.length && fence[count] == inCodeFenceChar) {
                count++
            }
            if (count >= codeFenceLen && fence.substring(count).isBlank()) {
                inCodeFenceChar = null
                codeFenceLen = 0
            }
            prevWasBlank = false
        } else {
            val leadingTrim = rawLine.trimStart()
            val leadingSpaces = rawLine.length - leadingTrim.length
            val fenceChar = leadingTrim.firstOrNull()?.takeIf { it == '`' || it == '~' }
            val fenceRun = if (fenceChar != null && leadingSpaces <= 3) {
                var c = 0
                while (c < leadingTrim.length && leadingTrim[c] == fenceChar) c++
                if (c >= 3 && (fenceChar == '~' || !leadingTrim.substring(c).contains('`'))) c else 0
            } else {
                0
            }
            if (fenceRun >= 3) {
                inCodeFenceChar = fenceChar
                codeFenceLen = fenceRun
                prevWasBlank = false
            } else if (!inMathBlock && trimmed == "$$") {
                inMathBlock = true
                prevWasBlank = false
            } else if (inMathBlock) {
                if (trimmed == "$$" || (trimmed.endsWith("$$") && trimmed != "$$")) {
                    inMathBlock = false
                }
                prevWasBlank = false
            } else if (trimmed.isEmpty()) {
                if (!prevWasBlank) {
                    candidateBlankEnd = lineEnd
                }
                prevWasBlank = true
            } else {
                if (prevWasBlank && candidateBlankEnd > 0) {
                    val isIndented = rawLine.startsWith("\t") || leadingSpaces >= 2
                    val isContinuation = isIndented ||
                        leadingTrim.startsWith(">") ||
                        leadingTrim.startsWith("|") ||
                        CONTINUATION_MARKER_REGEX.matches(leadingTrim)
                    if (!isContinuation) {
                        lastSafeSplit = candidateBlankEnd
                    }
                }
                prevWasBlank = false
                candidateBlankEnd = -1
            }
        }
        idx = lineEnd
    }

    return if (lastSafeSplit in 1 until len) {
        markdown.substring(0, lastSafeSplit) to markdown.substring(lastSafeSplit)
    } else {
        "" to markdown
    }
}

internal fun parseMarkdownBlocks(raw: String): List<MdBlockNode> {
    val extracted = extractMarkdownMath(raw)
    val doc = sharedMarkdownParser.parse(extracted.processedMarkdown) as? Document ?: return emptyList()
    return collectChildBlocks(doc, extracted)
}

private fun collectChildBlocks(
    parent: Node,
    extracted: ExtractedMarkdownMath,
): List<MdBlockNode> {
    val out = mutableListOf<MdBlockNode>()
    var cursor: Node? = parent.firstChild
    while (cursor != null) {
        when (val node = cursor) {
            is Heading -> out += MdBlockNode.HeadingBlock(
                level = node.level.coerceIn(1, 6),
                inlines = collectInlines(node, extracted, allowBlockSentinelMarker = false),
            )
            is Paragraph -> {
                val rawInlines = expandStandaloneMediaInlines(
                    collectInlines(node, extracted, allowBlockSentinelMarker = true),
                )
                var currentInline = mutableListOf<MdInlineNode>()
                for (inline in rawInlines) {
                    when (inline) {
                        is MdInlineNode.BlockMathSentinel -> {
                            val trimmedParagraph = trimEdgeWhitespaceInlines(currentInline)
                            if (trimmedParagraph.isNotEmpty()) {
                                out += MdBlockNode.ParagraphBlock(trimmedParagraph)
                            }
                            currentInline = mutableListOf()
                            out += MdBlockNode.MathBlock(inline.latex)
                        }

                        is MdInlineNode.ImageRef -> {
                            val trimmedParagraph = trimEdgeWhitespaceInlines(currentInline)
                            if (trimmedParagraph.isNotEmpty()) {
                                out += MdBlockNode.ParagraphBlock(trimmedParagraph)
                            }
                            currentInline = mutableListOf()
                            out += MdBlockNode.ImageBlock(
                                source = inline.source,
                                alt = inline.alt,
                            )
                        }

                        else -> currentInline += inline
                    }
                }
                val trailingParagraph = trimEdgeWhitespaceInlines(currentInline)
                if (trailingParagraph.isNotEmpty()) {
                    out += MdBlockNode.ParagraphBlock(trailingParagraph)
                }
            }
            is FencedCodeBlock -> {
                val language = node.info?.trim()?.substringBefore(' ').orEmpty()
                val code = node.literal?.trimEnd('\n', '\r').orEmpty()
                if (language.lowercase() in MATH_FENCE_LANGUAGES && code.isNotBlank()) {
                    out += MdBlockNode.MathBlock(code)
                } else {
                    out += MdBlockNode.CodeBlock(
                        language = language,
                        code = code,
                    )
                }
            }
            is IndentedCodeBlock -> out += MdBlockNode.CodeBlock(
                language = "",
                code = node.literal?.trimEnd('\n', '\r').orEmpty(),
            )
            is BlockQuote -> out += MdBlockNode.QuoteBlock(
                children = collectChildBlocks(node, extracted),
            )
            is BulletList -> out += MdBlockNode.ListBlock(
                ordered = false,
                startNumber = 1,
                items = collectListItems(node, extracted),
            )
            is OrderedList -> out += MdBlockNode.ListBlock(
                ordered = true,
                startNumber = node.markerStartNumber ?: 1,
                items = collectListItems(node, extracted),
            )
            is TableBlock -> out += extractTableBlock(node, extracted)
            is ThematicBreak -> out += MdBlockNode.DividerBlock
            else -> {
                val fallback = collectChildBlocks(node, extracted)
                if (fallback.isNotEmpty()) {
                    out += fallback
                } else {
                    val inlineFallback = collectInlines(node, extracted, allowBlockSentinelMarker = false)
                    if (inlineFallback.isNotEmpty()) {
                        out += MdBlockNode.ParagraphBlock(inlineFallback)
                    }
                }
            }
        }
        cursor = cursor.next
    }
    return out
}

private fun collectListItems(
    listParent: Node,
    extracted: ExtractedMarkdownMath,
): List<List<MdBlockNode>> {
    val items = mutableListOf<List<MdBlockNode>>()
    var child = listParent.firstChild
    while (child != null) {
        if (child is ListItem) {
            items += collectChildBlocks(child, extracted)
        }
        child = child.next
    }
    return items
}

private fun extractTableBlock(
    table: TableBlock,
    extracted: ExtractedMarkdownMath,
): MdBlockNode.GfmTableBlock {
    val headers = mutableListOf<List<MdInlineNode>>()
    val bodyRows = mutableListOf<List<List<MdInlineNode>>>()

    var section = table.firstChild
    while (section != null) {
        when (section) {
            is TableHead -> {
                val firstRow = section.firstChild as? TableRow
                var cell = firstRow?.firstChild
                while (cell != null) {
                    if (cell is TableCell) {
                        headers += collectInlines(cell, extracted, allowBlockSentinelMarker = false)
                    }
                    cell = cell.next
                }
            }
            is TableBody -> {
                var row = section.firstChild
                while (row != null) {
                    if (row is TableRow) {
                        val cells = mutableListOf<List<MdInlineNode>>()
                        var cell = row.firstChild
                        while (cell != null) {
                            if (cell is TableCell) {
                                cells += collectInlines(cell, extracted, allowBlockSentinelMarker = false)
                            }
                            cell = cell.next
                        }
                        bodyRows += cells
                    }
                    row = row.next
                }
            }
        }
        section = section.next
    }
    return MdBlockNode.GfmTableBlock(headers = headers, rows = bodyRows)
}

private fun collectInlines(
    parent: Node,
    extracted: ExtractedMarkdownMath,
    allowBlockSentinelMarker: Boolean,
): List<MdInlineNode> {
    val out = mutableListOf<MdInlineNode>()
    var cursor = parent.firstChild
    while (cursor != null) {
        when (val node = cursor) {
            is CmText -> {
                for (segment in splitTextByMathSentinels(node.literal.orEmpty(), extracted)) {
                    when {
                        segment.inlineFormula != null -> out += MdInlineNode.InlineMath(segment.inlineFormula!!)
                        segment.blockFormula != null -> {
                            out += if (allowBlockSentinelMarker) {
                                MdInlineNode.BlockMathSentinel(segment.blockFormula!!)
                            } else {
                                MdInlineNode.InlineMath(segment.blockFormula!!)
                            }
                        }
                        segment.text.isNotEmpty() -> out += MdInlineNode.Plain(segment.text)
                    }
                }
            }
            is SoftLineBreak -> out += MdInlineNode.Plain("\n")
            is HardLineBreak -> out += MdInlineNode.Plain("\n")
            is Code -> out += MdInlineNode.CodeSpan(node.literal.orEmpty())
            is StrongEmphasis -> out += MdInlineNode.Bold(collectInlines(node, extracted, allowBlockSentinelMarker = false))
            is Emphasis -> out += MdInlineNode.Italic(collectInlines(node, extracted, allowBlockSentinelMarker = false))
            is Strikethrough -> out += MdInlineNode.Strike(collectInlines(node, extracted, allowBlockSentinelMarker = false))
            is Link -> out += MdInlineNode.SafeLink(
                url = GenUiSafetyFilter.sanitizeHttpUrl(node.destination),
                children = collectInlines(node, extracted, allowBlockSentinelMarker = false),
            )
            is CmImage -> {
                val destination = node.destination?.trim().orEmpty()
                if (destination.isNotEmpty()) {
                    val alt = collectPlainText(node).ifBlank { node.title.orEmpty().trim() }
                    out += MdInlineNode.ImageRef(source = destination, alt = alt)
                }
            }
            else -> out += collectInlines(node, extracted, allowBlockSentinelMarker = false)
        }
        cursor = cursor.next
    }
    return out
}

private val STANDALONE_MEDIA_LINE_REGEX = Regex("^\\s*MEDIA:(\\S.*?)\\s*$")

private fun expandStandaloneMediaInlines(inlines: List<MdInlineNode>): List<MdInlineNode> {
    if (inlines.none { it is MdInlineNode.Plain && it.text.contains("MEDIA:") }) {
        return inlines
    }
    val splitLines = mutableListOf<MdInlineNode>()
    for (node in inlines) {
        if (node is MdInlineNode.Plain && node.text.contains('\n')) {
            val parts = node.text.split('\n')
            parts.forEachIndexed { idx, part ->
                if (part.isNotEmpty()) splitLines += MdInlineNode.Plain(part)
                if (idx < parts.lastIndex) splitLines += MdInlineNode.Plain("\n")
            }
        } else {
            splitLines += node
        }
    }
    val result = mutableListOf<MdInlineNode>()
    var idx = 0
    while (idx < splitLines.size) {
        val node = splitLines[idx]
        val atLineStart = idx == 0 || (splitLines[idx - 1] as? MdInlineNode.Plain)?.text == "\n"
        val atLineEnd = idx == splitLines.lastIndex || (splitLines[idx + 1] as? MdInlineNode.Plain)?.text == "\n"
        val mediaMatch = if (atLineStart && atLineEnd && node is MdInlineNode.Plain) {
            STANDALONE_MEDIA_LINE_REGEX.matchEntire(node.text)
        } else {
            null
        }
        if (mediaMatch != null) {
            val mediaPath = mediaMatch.groupValues[1].trim()
            if (mediaPath.isNotEmpty()) {
                result += MdInlineNode.ImageRef(source = mediaPath, alt = "Generated media")
            }
        } else {
            result += node
        }
        idx++
    }
    return result
}

private fun collectPlainText(node: Node): String {
    val sb = StringBuilder()
    var cursor = node.firstChild
    while (cursor != null) {
        when (cursor) {
            is CmText -> sb.append(cursor.literal.orEmpty())
            is Code -> sb.append(cursor.literal.orEmpty())
            is SoftLineBreak, is HardLineBreak -> sb.append(' ')
            else -> sb.append(collectPlainText(cursor))
        }
        cursor = cursor.next
    }
    return sb.toString().trim()
}

private fun trimEdgeWhitespaceInlines(inlines: List<MdInlineNode>): List<MdInlineNode> {
    val mutable = inlines.toMutableList()
    while (mutable.isNotEmpty()) {
        val first = mutable.first() as? MdInlineNode.Plain ?: break
        val trimmed = first.text.trimStart()
        if (trimmed.isEmpty()) {
            mutable.removeAt(0)
        } else {
            if (trimmed != first.text) mutable[0] = MdInlineNode.Plain(trimmed)
            break
        }
    }
    while (mutable.isNotEmpty()) {
        val last = mutable.last() as? MdInlineNode.Plain ?: break
        val trimmed = last.text.trimEnd()
        if (trimmed.isEmpty()) {
            mutable.removeAt(mutable.lastIndex)
        } else {
            if (trimmed != last.text) mutable[mutable.lastIndex] = MdInlineNode.Plain(trimmed)
            break
        }
    }
    return mutable
}

@Composable
private fun MarkdownBlockView(
    block: MdBlockNode,
    blockKey: String,
    onOpenUrl: (String) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    when (block) {
        is MdBlockNode.HeadingBlock -> {
            val style = when (block.level) {
                1 -> MaterialTheme.typography.headlineSmallEmphasized
                2 -> MaterialTheme.typography.titleLargeEmphasized
                3 -> MaterialTheme.typography.titleMediumEmphasized
                else -> MaterialTheme.typography.titleSmallEmphasized
            }
            val annotated = remember(block.inlines, colorScheme, onOpenUrl) {
                buildInlineAnnotatedString(block.inlines, colorScheme, onOpenUrl)
            }
            Text(
                text = annotated,
                style = style,
                color = colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
        }

        is MdBlockNode.ParagraphBlock -> {
            val annotated = remember(block.inlines, colorScheme, onOpenUrl) {
                buildInlineAnnotatedString(block.inlines, colorScheme, onOpenUrl)
            }
            Text(
                text = annotated,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 16.sp,
                    lineHeight = 24.sp,
                ),
                color = colorScheme.onSurface,
            )
        }

        is MdBlockNode.CodeBlock -> {
            MarkdownFencedCodeCard(
                language = block.language,
                code = block.code,
                copyTestTag = "${ChatTestTags.CHAT_CODE_COPY_PREFIX}$blockKey",
            )
        }

        is MdBlockNode.MathBlock -> {
            HyloMathBlockCard(
                latex = block.latex,
                copyTestTag = "${ChatTestTags.CHAT_MATH_COPY_PREFIX}$blockKey",
            )
        }

        is MdBlockNode.QuoteBlock -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .fillMaxHeight()
                        .clip(HyloShapeTokens.ExtraSmall)
                        .background(colorScheme.primary.copy(alpha = 0.6f)),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    block.children.forEachIndexed { idx, child ->
                        MarkdownBlockView(
                            block = child,
                            blockKey = "${blockKey}_q$idx",
                            onOpenUrl = onOpenUrl,
                        )
                    }
                }
            }
        }

        is MdBlockNode.ListBlock -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                block.items.forEachIndexed { idx, itemBlocks ->
                    val marker = if (block.ordered) "${block.startNumber + idx}." else "•"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = marker,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = if (block.ordered) HyloMonoFontFamily else FontFamily.Default,
                                lineHeight = 24.sp,
                            ),
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.widthIn(min = 18.dp),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            itemBlocks.forEachIndexed { childIdx, child ->
                                MarkdownBlockView(
                                    block = child,
                                    blockKey = "${blockKey}_li${idx}_$childIdx",
                                    onOpenUrl = onOpenUrl,
                                )
                            }
                        }
                    }
                }
            }
        }

        is MdBlockNode.GfmTableBlock -> {
            MarkdownGfmTableCard(
                table = block,
                onOpenUrl = onOpenUrl,
            )
        }

        is MdBlockNode.ImageBlock -> {
            MarkdownRemoteMediaBlock(
                block = block,
                blockKey = blockKey,
            )
        }

        MdBlockNode.DividerBlock -> {
            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.6f))
        }
    }
}

@Composable
private fun MarkdownRemoteMediaBlock(
    block: MdBlockNode.ImageBlock,
    blockKey: String,
) {
    val mediaLoader = LocalGatewayMediaLoader.current
    val colorScheme = MaterialTheme.colorScheme
    var loadedMedia by remember(block.source, mediaLoader) { mutableStateOf<DecodedGatewayMedia?>(null) }
    var isLoading by remember(block.source, mediaLoader) { mutableStateOf(mediaLoader != null) }
    var showLightbox by remember { mutableStateOf(false) }

    LaunchedEffect(block.source, mediaLoader) {
        if (mediaLoader == null) {
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        loadedMedia = try {
            mediaLoader.loadMedia(block.source)
        } finally {
            isLoading = false
        }
    }

    val media = loadedMedia
    if (media != null) {
        Surface(
            shape = HyloShapeTokens.Large,
            color = colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            modifier = Modifier
                .widthIn(max = 360.dp)
                .clip(HyloShapeTokens.Large)
                .clickable(role = Role.Button) { showLightbox = true }
                .testTag("${ChatTestTags.CHAT_MEDIA_IMAGE_PREFIX}$blockKey"),
        ) {
            Image(
                bitmap = media.bitmap,
                contentDescription = block.alt.ifBlank { "Image attachment" },
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
            )
        }
        if (showLightbox) {
            ChatMediaLightboxDialog(
                media = media,
                title = block.alt.ifBlank { block.source.substringAfterLast('/') },
                onDismiss = { showLightbox = false },
            )
        }
    } else if (isLoading) {
        Surface(
            shape = HyloShapeTokens.Medium,
            color = colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HyloLoadingIndicator(
                    modifier = Modifier.size(16.dp),
                    color = colorScheme.primary,
                    contentDescription = "Loading image",
                )
                Text(
                    text = "Loading image…",
                    style = MaterialTheme.typography.labelMedium,
                    color = colorScheme.onSurfaceVariant,
                )
            }
        }
    } else {
        val label = block.alt.ifBlank {
            block.source.substringAfterLast('/').take(40).ifBlank { "Image" }
        }
        Surface(
            shape = HyloShapeTokens.Medium,
            color = colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Image,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MarkdownFencedCodeCard(
    language: String,
    code: String,
    copyTestTag: String,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500L)
            copied = false
        }
    }

    val highlighted = remember(code, language, colorScheme) {
        syntaxHighlightCode(code = code, colorScheme = colorScheme)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = HyloShapeTokens.Medium,
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 36.dp)
                    .background(colorScheme.surfaceContainer)
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = language.ifBlank { "code" },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = colorScheme.onSurfaceVariant,
                )
                TextButton(
                    onClick = {
                        val clipboard =
                            context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Code block", code))
                        copied = true
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = if (copied) colorScheme.tertiary else colorScheme.onSurfaceVariant,
                    ),
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(copyTestTag),
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (copied) "Copied" else "Copy",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp),
            ) {
                Text(
                    text = highlighted,
                    style = TextStyle(
                        fontFamily = HyloMonoFontFamily,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = colorScheme.onSurface,
                    ),
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun MarkdownGfmTableCard(
    table: MdBlockNode.GfmTableBlock,
    onOpenUrl: (String) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val colCount = maxOf(
        table.headers.size,
        table.rows.maxOfOrNull { it.size } ?: 0,
    ).coerceAtLeast(1)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = HyloShapeTokens.Medium,
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            if (table.headers.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .background(colorScheme.surfaceContainer)
                        .padding(vertical = 8.dp, horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    for (col in 0 until colCount) {
                        val cellNodes = table.headers.getOrNull(col).orEmpty()
                        val annotatedCell = remember(cellNodes, colorScheme, onOpenUrl) {
                            buildInlineAnnotatedString(cellNodes, colorScheme, onOpenUrl)
                        }
                        Text(
                            text = annotatedCell,
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = colorScheme.onSurface,
                            modifier = Modifier.width(132.dp),
                        )
                    }
                }
                HorizontalDivider(color = colorScheme.outlineVariant)
            }

            table.rows.forEachIndexed { rowIdx, rowCells ->
                if (rowIdx > 0) {
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))
                }
                Row(
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    for (col in 0 until colCount) {
                        val cellNodes = rowCells.getOrNull(col).orEmpty()
                        val annotatedCell = remember(cellNodes, colorScheme, onOpenUrl) {
                            buildInlineAnnotatedString(cellNodes, colorScheme, onOpenUrl)
                        }
                        Text(
                            text = annotatedCell,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurface,
                            modifier = Modifier.width(132.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun buildInlineAnnotatedString(
    nodes: List<MdInlineNode>,
    colorScheme: ColorScheme,
    onOpenUrl: (String) -> Unit,
): AnnotatedString = buildAnnotatedString {
    fun appendNodes(list: List<MdInlineNode>) {
        for (node in list) {
            when (node) {
                is MdInlineNode.Plain -> append(node.text)
                is MdInlineNode.CodeSpan -> {
                    withStyle(
                        SpanStyle(
                            fontFamily = HyloMonoFontFamily,
                            fontSize = 14.sp,
                            background = colorScheme.surfaceContainerHigh,
                            color = colorScheme.onSurface,
                        ),
                    ) {
                        append("\u00A0${node.code}\u00A0")
                    }
                }
                is MdInlineNode.InlineMath -> {
                    appendLatexInlineMath(
                        latex = node.latex,
                        mathColor = colorScheme.onSurface,
                        accentColor = colorScheme.primary,
                        baseFontSize = 16.sp,
                    )
                }
                is MdInlineNode.ImageRef -> {
                    append(node.alt.ifBlank { node.source.substringAfterLast('/') })
                }
                is MdInlineNode.BlockMathSentinel -> {
                    appendLatexInlineMath(
                        latex = node.latex,
                        mathColor = colorScheme.onSurface,
                        accentColor = colorScheme.primary,
                        baseFontSize = 16.sp,
                    )
                }
                is MdInlineNode.Bold -> {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                        appendNodes(node.children)
                    }
                }
                is MdInlineNode.Italic -> {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        appendNodes(node.children)
                    }
                }
                is MdInlineNode.Strike -> {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                        appendNodes(node.children)
                    }
                }
                is MdInlineNode.SafeLink -> {
                    val safeUrl = node.url
                    if (safeUrl != null) {
                        val linkAnnotation = LinkAnnotation.Clickable(
                            tag = safeUrl,
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    color = colorScheme.primary,
                                    textDecoration = TextDecoration.Underline,
                                    fontWeight = FontWeight.Medium,
                                ),
                            ),
                            linkInteractionListener = {
                                onOpenUrl(safeUrl)
                            },
                        )
                        withLink(linkAnnotation) {
                            appendNodes(node.children)
                        }
                    } else {
                        appendNodes(node.children)
                    }
                }
            }
        }
    }
    appendNodes(nodes)
}

private val CODE_KEYWORDS = setOf(
    "fun", "val", "var", "class", "object", "interface", "sealed", "data", "return",
    "if", "else", "when", "for", "while", "try", "catch", "finally", "throw", "import",
    "package", "private", "internal", "override", "suspend", "async", "await", "const",
    "def", "from", "export", "function", "let", "true", "false", "null", "None", "True", "False",
)

private val CODE_TOKEN_REGEX = Regex(
    """(//[^\n]*|#[^\n]*)|("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')|\b(\d+(?:\.\d+)?)\b|\b([A-Za-z_][A-Za-z0-9_]*)\b""",
)

private fun syntaxHighlightCode(
    code: String,
    colorScheme: ColorScheme,
): AnnotatedString = buildAnnotatedString {
    append(code)
    for (match in CODE_TOKEN_REGEX.findAll(code)) {
        val range = match.range
        val color: Color? = when {
            match.groups[1] != null -> colorScheme.onSurfaceVariant // comment
            match.groups[2] != null -> colorScheme.tertiary // string literal
            match.groups[3] != null -> colorScheme.secondary // number
            match.groups[4] != null -> {
                val ident = match.groupValues[4]
                when {
                    ident in CODE_KEYWORDS -> colorScheme.primary
                    ident.first().isUpperCase() -> colorScheme.secondary
                    else -> null
                }
            }
            else -> null
        }
        if (color != null) {
            addStyle(
                style = SpanStyle(
                    color = color,
                    fontWeight = if (color == colorScheme.primary) FontWeight.Medium else FontWeight.Normal,
                ),
                start = range.first,
                end = range.last + 1,
            )
        }
    }
}
