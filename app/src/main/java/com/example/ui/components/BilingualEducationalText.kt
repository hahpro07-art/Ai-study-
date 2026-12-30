package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.AppLanguage
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.domain.pdf.PdfSourceNavigator
import com.example.domain.rag.PdfSourceAnchor
import com.example.domain.text.CalloutKind
import com.example.domain.text.EducationalBlock
import com.example.domain.text.EducationalTextFormatter
import com.example.ui.theme.MonoFontFamily

/**
 * Rich academic bilingual text renderer for Arabic (RTL) & English (LTR) educational prose.
 *
 * Features:
 * - Zero leaked JSON/tool/system directives via EducationalTextFormatter.
 * - Statement-level precision source anchor parsing: replaces verbose `[fileName - p. X]` labels
 *   with compact clickable `[●]` source dots (`AiSourceDot`) attached to the exact supporting statement.
 * - Clean RTL/LTR directional isolation for mixed Arabic + English scientific terms.
 * - Dedicated LTR-enforced mathematical & chemical equation cards that never mirror in RTL.
 * - Semantic academic callouts for Worked Examples, Key Summaries, and Conceptual Intuition.
 */
/**
 * Pre-parsed renderable block ready for instant main-thread composition or LazyColumn virtualization.
 */
data class PreparedEducationalBlock(
    val block: EducationalBlock,
    val cleanText: String,
    val anchors: List<PdfSourceAnchor>
)

/**
 * Thread-safe bounded LRU cache for parsed [PreparedEducationalBlock] lists so scrolling,
 * recompositions, tab switches, or new incoming chat messages NEVER re-parse completed AI answers.
 */
object PreparedEducationalBlocksCache {
    private const val MAX_ENTRIES = 96

    private val lru = object : LinkedHashMap<String, List<PreparedEducationalBlock>>(64, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, List<PreparedEducationalBlock>>?
        ): Boolean = size > MAX_ENTRIES
    }

    fun buildKey(
        rawText: String,
        language: AppLanguage,
        fileSignature: String,
        enableCitations: Boolean,
        fallbackAnchorsCount: Int
    ): String {
        val len = rawText.length
        val head = if (len <= 48) rawText else rawText.substring(0, 48)
        val tail = if (len <= 48) "" else rawText.substring(len - 48)
        return "$len|${rawText.hashCode()}|${head.hashCode()}|${tail.hashCode()}|${language.name}|${fileSignature.hashCode()}|$enableCitations|$fallbackAnchorsCount"
    }

    @Synchronized
    fun get(key: String): List<PreparedEducationalBlock>? = lru[key]

    @Synchronized
    fun put(key: String, blocks: List<PreparedEducationalBlock>) {
        lru[key] = blocks
    }

    @Synchronized
    fun clearForTest() {
        lru.clear()
    }

    @Synchronized
    fun sizeForTest(): Int = lru.size
}

/**
 * Pure background-safe parser converting raw AI educational markdown + citations into lightweight
 * [PreparedEducationalBlock] items without scanning every PDF page synchronously on the UI thread.
 * Exact bounding-box localization executes lazily on [Dispatchers.Default] when a student taps a dot.
 */
fun parsePreparedEducationalBlocks(
    rawText: String,
    language: AppLanguage,
    pdfFiles: List<PdfFileEntity> = emptyList(),
    fallbackAnchors: List<PdfSourceAnchor> = emptyList(),
    enableCitations: Boolean = true
): List<PreparedEducationalBlock> {
    if (rawText.isBlank()) return emptyList()
    val parsedAnchorsResult = PdfSourceNavigator.parseTextWithInlineSourceAnchors(
        rawText = rawText,
        files = pdfFiles,
        pages = emptyList(),
        chunks = emptyList(),
        fallbackAnchors = fallbackAnchors,
        resolveExactBoundingBoxes = false
    )

    val effectiveRawText = parsedAnchorsResult.textWithInlineTokens
    val allInlineAnchors = parsedAnchorsResult.anchors
    val blocks = EducationalTextFormatter.parseEducationalBlocks(effectiveRawText, language)

    return blocks.flatMap { block ->
        val rawBlockText = when (block) {
            is EducationalBlock.Heading -> block.text
            is EducationalBlock.Paragraph -> block.text
            is EducationalBlock.BulletItem -> block.text
            is EducationalBlock.EquationBlock -> block.formula
            is EducationalBlock.CalloutBlock -> block.body
        }
        val (cleanText, blockAnchors) = extractBlockAnchors(rawBlockText, allInlineAnchors)
        val effectiveAnchors = if (!enableCitations || block is EducationalBlock.EquationBlock) emptyList() else blockAnchors
        // Split extraordinarily long unbroken paragraphs (> 1100 chars) on sentence boundaries
        // so individual Text layouts stay lightweight and LazyColumn virtualization stays granular.
        if (block is EducationalBlock.Paragraph && cleanText.length > 1_100) {
            splitLongParagraphForVirtualization(cleanText).mapIndexed { partIdx, part ->
                PreparedEducationalBlock(
                    block = EducationalBlock.Paragraph(part),
                    cleanText = part,
                    anchors = if (partIdx == 0) effectiveAnchors else emptyList()
                )
            }
        } else {
            listOf(
                PreparedEducationalBlock(
                    block = block,
                    cleanText = cleanText,
                    anchors = effectiveAnchors
                )
            )
        }
    }
}

/**
 * Incremental append-only parser for live streaming responses:
 * When [newRawText] extends [previousRawText] beyond a stable paragraph boundary (`\n\n`),
 * keeps already-finalized prefix blocks immutable and re-parses ONLY the newly appended tail
 * (turning O(N^2) streaming parsing into O(delta)).
 */
data class IncrementalParseState(
    val sourceText: String = "",
    val stablePrefixLength: Int = 0,
    val stablePrefixBlocks: List<PreparedEducationalBlock> = emptyList(),
    val allBlocks: List<PreparedEducationalBlock> = emptyList()
)

fun parsePreparedEducationalBlocksIncremental(
    previous: IncrementalParseState?,
    newRawText: String,
    language: AppLanguage,
    pdfFiles: List<PdfFileEntity> = emptyList(),
    fallbackAnchors: List<PdfSourceAnchor> = emptyList(),
    enableCitations: Boolean = true
): IncrementalParseState {
    if (newRawText.isBlank()) {
        return IncrementalParseState()
    }
    if (previous != null && previous.sourceText == newRawText && previous.allBlocks.isNotEmpty()) {
        return previous
    }

    val canUsePrefixFastPath = previous != null &&
        previous.stablePrefixLength > 0 &&
        newRawText.length >= previous.stablePrefixLength &&
        newRawText.regionMatches(0, previous.sourceText, 0, previous.stablePrefixLength)

    if (canUsePrefixFastPath) {
        val tailText = newRawText.substring(previous.stablePrefixLength)
        // Advance stable boundary if the tail now contains completed paragraphs (leave the last paragraph open for streaming)
        val lastBoundaryInTail = tailText.lastIndexOf("\n\n")
        if (lastBoundaryInTail > 120 && !isInsideUnclosedFence(newRawText.substring(0, previous.stablePrefixLength + lastBoundaryInTail + 2))) {
            val newlyStableText = tailText.substring(0, lastBoundaryInTail + 2)
            val remainingTailText = tailText.substring(lastBoundaryInTail + 2)
            val newlyStableBlocks = parsePreparedEducationalBlocks(
                rawText = newlyStableText,
                language = language,
                pdfFiles = pdfFiles,
                fallbackAnchors = fallbackAnchors,
                enableCitations = enableCitations
            )
            val tailBlocks = if (remainingTailText.isBlank()) {
                emptyList()
            } else {
                parsePreparedEducationalBlocks(
                    rawText = remainingTailText,
                    language = language,
                    pdfFiles = pdfFiles,
                    fallbackAnchors = fallbackAnchors,
                    enableCitations = enableCitations
                )
            }
            val nextStableBlocks = previous.stablePrefixBlocks + newlyStableBlocks
            return IncrementalParseState(
                sourceText = newRawText,
                stablePrefixLength = previous.stablePrefixLength + lastBoundaryInTail + 2,
                stablePrefixBlocks = nextStableBlocks,
                allBlocks = nextStableBlocks + tailBlocks
            )
        } else {
            val tailBlocks = parsePreparedEducationalBlocks(
                rawText = tailText,
                language = language,
                pdfFiles = pdfFiles,
                fallbackAnchors = fallbackAnchors,
                enableCitations = enableCitations
            )
            return previous.copy(
                sourceText = newRawText,
                allBlocks = previous.stablePrefixBlocks + tailBlocks
            )
        }
    }

    // Initial full parse or non-append text replacement: establish a stable prefix boundary if large
    val lastBoundary = newRawText.lastIndexOf("\n\n")
    return if (lastBoundary > 240 && !isInsideUnclosedFence(newRawText.substring(0, lastBoundary + 2))) {
        val stableText = newRawText.substring(0, lastBoundary + 2)
        val tailText = newRawText.substring(lastBoundary + 2)
        val stableBlocks = parsePreparedEducationalBlocks(
            rawText = stableText,
            language = language,
            pdfFiles = pdfFiles,
            fallbackAnchors = fallbackAnchors,
            enableCitations = enableCitations
        )
        val tailBlocks = if (tailText.isBlank()) {
            emptyList()
        } else {
            parsePreparedEducationalBlocks(
                rawText = tailText,
                language = language,
                pdfFiles = pdfFiles,
                fallbackAnchors = fallbackAnchors,
                enableCitations = enableCitations
            )
        }
        IncrementalParseState(
            sourceText = newRawText,
            stablePrefixLength = lastBoundary + 2,
            stablePrefixBlocks = stableBlocks,
            allBlocks = stableBlocks + tailBlocks
        )
    } else {
        val all = parsePreparedEducationalBlocks(
            rawText = newRawText,
            language = language,
            pdfFiles = pdfFiles,
            fallbackAnchors = fallbackAnchors,
            enableCitations = enableCitations
        )
        IncrementalParseState(
            sourceText = newRawText,
            stablePrefixLength = 0,
            stablePrefixBlocks = emptyList(),
            allBlocks = all
        )
    }
}

private fun isInsideUnclosedFence(text: String): Boolean {
    var fenceCount = 0
    var idx = 0
    while (true) {
        val found = text.indexOf("```", idx)
        if (found < 0) break
        fenceCount++
        idx = found + 3
    }
    if (fenceCount % 2 == 1) return true
    var mathCount = 0
    idx = 0
    while (true) {
        val found = text.indexOf("$$", idx)
        if (found < 0) break
        mathCount++
        idx = found + 2
    }
    return mathCount % 2 == 1
}

internal fun splitLongParagraphForVirtualization(text: String, maxChunkChars: Int = 850): List<String> {
    if (text.length <= maxChunkChars) return listOf(text)
    val result = mutableListOf<String>()
    var start = 0
    while (start < text.length) {
        val remaining = text.length - start
        if (remaining <= maxChunkChars) {
            val tail = text.substring(start).trim()
            if (tail.isNotEmpty()) result.add(tail)
            break
        }
        val windowEnd = (start + maxChunkChars).coerceAtMost(text.length)
        var splitAt = -1
        for (i in windowEnd downTo (start + (maxChunkChars / 2))) {
            val ch = text[i - 1]
            if ((ch == '.' || ch == '؟' || ch == '!' || ch == '؛' || ch == '\n') &&
                (i == text.length || text[i].isWhitespace())
            ) {
                splitAt = i
                break
            }
        }
        if (splitAt <= start) {
            val spaceIdx = text.lastIndexOf(' ', windowEnd)
            splitAt = if (spaceIdx > start + 200) spaceIdx + 1 else windowEnd
        }
        val piece = text.substring(start, splitAt).trim()
        if (piece.isNotEmpty()) result.add(piece)
        start = splitAt
    }
    return result.ifEmpty { listOf(text) }
}

/**
 * Remembers & asynchronously prepares [PreparedEducationalBlock] items with:
 * - Instant synchronous LRU cache lookup (zero flash on scroll/recomposition).
 * - Off-main-thread parsing on [Dispatchers.Default] for long prose (> 1,500 chars) or streaming text.
 * - Zero spinner flashes during streaming: preserves previous blocks while throttling tail updates.
 */
@Composable
fun rememberPreparedEducationalBlocks(
    rawText: String,
    language: AppLanguage,
    pdfFiles: List<PdfFileEntity> = emptyList(),
    fallbackAnchors: List<PdfSourceAnchor> = emptyList(),
    enableCitations: Boolean = true,
    isStreaming: Boolean = false
): List<PreparedEducationalBlock>? {
    val fileSignature = remember(pdfFiles) {
        pdfFiles.joinToString("|") { "${it.id}:${it.displayName}:${it.pageCount}" }
    }
    val cacheKey = remember(rawText, language, fileSignature, enableCitations, fallbackAnchors.size) {
        PreparedEducationalBlocksCache.buildKey(
            rawText = rawText,
            language = language,
            fileSignature = fileSignature,
            enableCitations = enableCitations,
            fallbackAnchorsCount = fallbackAnchors.size
        )
    }

    val cachedHit = remember(cacheKey) {
        if (!isStreaming) PreparedEducationalBlocksCache.get(cacheKey) else null
    }
    val isShortSync = !isStreaming && rawText.length <= 1_500
    val syncBlocks = remember(cacheKey, isShortSync) {
        when {
            rawText.isBlank() -> emptyList()
            cachedHit != null -> cachedHit
            isShortSync -> {
                parsePreparedEducationalBlocks(
                    rawText = rawText,
                    language = language,
                    pdfFiles = pdfFiles,
                    fallbackAnchors = fallbackAnchors,
                    enableCitations = enableCitations
                ).also { PreparedEducationalBlocksCache.put(cacheKey, it) }
            }
            else -> null
        }
    }

    val incrementalStateRef = remember(language, fileSignature, enableCitations) {
        androidx.compose.runtime.mutableStateOf<IncrementalParseState?>(null)
    }
    val latestRenderedRef = remember(language, fileSignature, enableCitations) {
        androidx.compose.runtime.mutableStateOf<List<PreparedEducationalBlock>?>(syncBlocks)
    }

    if (syncBlocks != null) {
        if (latestRenderedRef.value !== syncBlocks) {
            latestRenderedRef.value = syncBlocks
        }
        return syncBlocks
    }

    androidx.compose.runtime.LaunchedEffect(cacheKey, isStreaming) {
        if (rawText.isBlank()) {
            incrementalStateRef.value = null
            latestRenderedRef.value = emptyList()
            return@LaunchedEffect
        }
        if (isStreaming && latestRenderedRef.value != null) {
            // Coalesce rapid streaming token emissions so Main Thread stays 60-120fps smooth
            kotlinx.coroutines.delay(90L)
        }
        val prev = incrementalStateRef.value
        val nextState = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            parsePreparedEducationalBlocksIncremental(
                previous = prev,
                newRawText = rawText,
                language = language,
                pdfFiles = pdfFiles,
                fallbackAnchors = fallbackAnchors,
                enableCitations = enableCitations
            )
        }
        incrementalStateRef.value = nextState
        latestRenderedRef.value = nextState.allBlocks
        if (!isStreaming) {
            PreparedEducationalBlocksCache.put(cacheKey, nextState.allBlocks)
        }
    }

    return latestRenderedRef.value
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BilingualEducationalText(
    rawText: String,
    language: AppLanguage,
    modifier: Modifier = Modifier,
    bodyStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    pdfFiles: List<PdfFileEntity> = emptyList(),
    pdfPages: List<PdfPageEntity> = emptyList(),
    pdfChunks: List<PdfChunkEntity> = emptyList(),
    fallbackAnchors: List<PdfSourceAnchor> = emptyList(),
    isStreaming: Boolean = false,
    groupSources: Boolean = false,
    onNavigateToSourceAnchor: ((PdfSourceAnchor) -> Unit)? = null
) {
    val preparedBlocks = rememberPreparedEducationalBlocks(
        rawText = rawText,
        language = language,
        pdfFiles = pdfFiles,
        fallbackAnchors = fallbackAnchors,
        enableCitations = onNavigateToSourceAnchor != null,
        isStreaming = isStreaming
    )

    if (preparedBlocks == null) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            androidx.compose.material3.CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp
            )
            Text(
                text = if (language == AppLanguage.AR) "جارٍ تنسيق الشرح الأكاديمي..." else "${com.example.core.uiLabel("Formatting academic explanation", language)}...",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        preparedBlocks.forEach { item ->
            BilingualEducationalBlockItem(
                prepared = item,
                language = language,
                bodyStyle = bodyStyle,
                textColor = textColor,
                onNavigateToSourceAnchor = if (groupSources) null else onNavigateToSourceAnchor
            )
        }
        if (groupSources && onNavigateToSourceAnchor != null) {
            val sources = remember(preparedBlocks, fallbackAnchors) {
                (preparedBlocks.flatMap { it.anchors } + fallbackAnchors)
                    .distinctBy { it.documentId.ifBlank { it.documentName } to it.pageNumber }
            }
            if (sources.isNotEmpty()) {
                val open = remember(rawText) { androidx.compose.runtime.mutableStateOf(false) }
                androidx.compose.material3.TextButton(onClick = { open.value = !open.value }) {
                    Text(if (language == AppLanguage.AR) {
                        if (open.value) "إخفاء المصادر" else "المصادر (${sources.size})"
                    } else if (open.value) "Hide sources" else "Sources (${sources.size})")
                }
                if (open.value) AiSourceDotsRow(
                    anchors = sources, language = language, onNavigateToAnchor = onNavigateToSourceAnchor
                )
            }
        }
    }
}

/**
 * Renders a single pre-parsed [PreparedEducationalBlock] cleanly.
 * Designed to be used either inside [BilingualEducationalText] or directly as virtualized items
 * inside a `LazyColumn` (such as [DeepTopicExplanationReaderView]) for zero-jank scrolling.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BilingualEducationalBlockItem(
    prepared: PreparedEducationalBlock,
    language: AppLanguage,
    bodyStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    onNavigateToSourceAnchor: ((PdfSourceAnchor) -> Unit)? = null
) {
    val termFg = MaterialTheme.colorScheme.primary
    val block = prepared.block
    val cleanText = prepared.cleanText
    val blockAnchors = prepared.anchors

    when (block) {
        is EducationalBlock.Heading -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (block.level == 1) 6.dp else 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(if (block.level == 1) 4.dp else 3.dp)
                        .height(if (block.level == 1) 22.dp else 18.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (block.level == 1) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.secondary
                        )
                )
                val styledTitle = remember(cleanText, termFg) {
                    parseInlineRichText(cleanText, termFg)
                }
                Text(
                    text = styledTitle,
                    style = when (block.level) {
                        1 -> MaterialTheme.typography.titleMedium
                        2 -> MaterialTheme.typography.titleSmall
                        else -> MaterialTheme.typography.labelLarge
                    },
                    fontWeight = FontWeight.Bold,
                    color = if (block.level == 1) MaterialTheme.colorScheme.primary else textColor,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (blockAnchors.isNotEmpty() && onNavigateToSourceAnchor != null) {
                    AiSourceDotsRow(
                        anchors = blockAnchors,
                        language = language,
                        onNavigateToAnchor = onNavigateToSourceAnchor
                    )
                }
            }
        }

        is EducationalBlock.Paragraph -> {
            val styledParagraph = remember(cleanText, termFg) {
                parseInlineRichText(cleanText, termFg)
            }
            if (blockAnchors.isEmpty() || onNavigateToSourceAnchor == null) {
                Text(
                    text = styledParagraph,
                    style = bodyStyle.copy(lineHeight = (bodyStyle.fontSize.value * 1.55f).sp),
                    color = textColor
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = styledParagraph,
                        style = bodyStyle.copy(lineHeight = (bodyStyle.fontSize.value * 1.55f).sp),
                        color = textColor
                    )
                    AiSourceDotsRow(
                        anchors = blockAnchors,
                        language = language,
                        onNavigateToAnchor = onNavigateToSourceAnchor
                    )
                }
            }
        }

        is EducationalBlock.BulletItem -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.padding(top = 3.dp)
                ) {
                    Text(
                        text = block.marker,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val styledBullet = remember(cleanText, termFg) {
                        parseInlineRichText(cleanText, termFg)
                    }
                    Text(
                        text = styledBullet,
                        style = bodyStyle.copy(lineHeight = (bodyStyle.fontSize.value * 1.5f).sp),
                        color = textColor
                    )
                    if (blockAnchors.isNotEmpty() && onNavigateToSourceAnchor != null) {
                        AiSourceDotsRow(
                            anchors = blockAnchors,
                            language = language,
                            onNavigateToAnchor = onNavigateToSourceAnchor
                        )
                    }
                }
            }
        }

        is EducationalBlock.EquationBlock -> {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Functions,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        MathExpressionText(
                            expression = cleanText,
                            textColor = MaterialTheme.colorScheme.onSurface,
                            accentColor = MaterialTheme.colorScheme.primary,
                            fontSize = 16.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        is EducationalBlock.CalloutBlock -> {
            val (bg, accent, icon) = when (block.kind) {
                CalloutKind.EXAMPLE -> Triple(
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                    MaterialTheme.colorScheme.primary,
                    Icons.Rounded.Lightbulb
                )
                CalloutKind.SUMMARY -> Triple(
                    MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.48f),
                    MaterialTheme.colorScheme.tertiary,
                    Icons.Rounded.Summarize
                )
                CalloutKind.WHY_IT_MATTERS -> Triple(
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.48f),
                    MaterialTheme.colorScheme.secondary,
                    Icons.Rounded.Psychology
                )
                CalloutKind.NOTE -> Triple(
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    MaterialTheme.colorScheme.primary,
                    Icons.Rounded.AutoAwesome
                )
            }
            Surface(
                color = bg,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = block.title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                            modifier = Modifier.weight(1f)
                        )
                        if (blockAnchors.isNotEmpty() && onNavigateToSourceAnchor != null) {
                            AiSourceDotsRow(
                                anchors = blockAnchors,
                                language = language,
                                onNavigateToAnchor = onNavigateToSourceAnchor
                            )
                        }
                    }
                    val styledBody = remember(cleanText, termFg) {
                        parseInlineRichText(cleanText, termFg)
                    }
                    Text(
                        text = styledBody,
                        style = bodyStyle.copy(lineHeight = (bodyStyle.fontSize.value * 1.48f).sp),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

private val inlineDotTokenRegex = Regex("""⟪\u2066?SRC_DOT:(\d+)\u2069?⟫""")
private val multiWhitespaceRegex = Regex("""\s{2,}""")
private val inlineRichTokenRegex = Regex("""(\*\*\*[^*]+\*\*\*|\*\*[^*]+\*\*|__[^_]+__|`[^`]+`|(?<![*A-Za-z0-9])\*[^*\n]{1,90}\*(?![*A-Za-z0-9]))""")
private val strayMarkdownDelimiterRegex = Regex("""\*{2,}|_{2,}|`+""")

private fun extractBlockAnchors(
    blockText: String,
    allAnchors: List<PdfSourceAnchor>
): Pair<String, List<PdfSourceAnchor>> {
    if (!blockText.contains("SRC_DOT:")) {
        return blockText to emptyList()
    }
    val found = mutableListOf<PdfSourceAnchor>()
    val cleaned = inlineDotTokenRegex.replace(blockText) { match ->
        val idx = match.groupValues[1].toIntOrNull()
        if (idx != null && idx in allAnchors.indices) {
            found.add(allAnchors[idx])
        }
        ""
    }.replace(multiWhitespaceRegex, " ").trim()
    return cleaned to found
}

/**
 * Lightweight bilingual inline text renderer for captions, 3D inspector summaries,
 * and spoken segment cards with clean RTL/LTR isolation and zero raw markdown symbols.
 */
@Composable
fun BilingualInlineText(
    rawText: String,
    language: AppLanguage,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    color: Color = MaterialTheme.colorScheme.onSurface,
    fontWeight: FontWeight? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: androidx.compose.ui.text.style.TextOverflow = androidx.compose.ui.text.style.TextOverflow.Clip
) {
    val formatted = remember(rawText, language) {
        EducationalTextFormatter.formatInlineEducationalText(rawText, language)
    }
    val termFg = MaterialTheme.colorScheme.primary
    val styled = remember(formatted, termFg) {
        parseInlineRichText(formatted, termFg)
    }
    Text(
        text = styled,
        style = style.copy(lineHeight = (style.fontSize.value * 1.48f).sp),
        color = color,
        fontWeight = fontWeight,
        maxLines = maxLines,
        overflow = overflow,
        modifier = modifier
    )
}

/**
 * Converts inline ***bold italic***, **bold**, __bold__, *italic*, and `code/term` tokens into
 * crisp AnnotatedString spans and strips any unmatched stray markdown markers (`**`, `__`, `` ` ``)
 * so students never see ugly markdown asterisks or backticks.
 */
private fun parseInlineRichText(
    input: String,
    termFg: Color
): AnnotatedString {
    if (!input.contains('*') && !input.contains('`') && !input.contains("__")) {
        return AnnotatedString(input)
    }
    return buildAnnotatedString {
        var cursor = 0
        for (match in inlineRichTokenRegex.findAll(input)) {
            if (match.range.first > cursor) {
                append(strayMarkdownDelimiterRegex.replace(input.substring(cursor, match.range.first), ""))
            }
            val token = match.value
            when {
                token.startsWith("***") && token.endsWith("***") && token.length > 6 -> {
                    pushStyle(
                        SpanStyle(
                            fontWeight = FontWeight.Bold,
                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                        )
                    )
                    append(token.substring(3, token.length - 3))
                    pop()
                }
                token.startsWith("**") && token.endsWith("**") && token.length > 4 -> {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(token.substring(2, token.length - 2))
                    pop()
                }
                token.startsWith("__") && token.endsWith("__") && token.length > 4 -> {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(token.substring(2, token.length - 2))
                    pop()
                }
                token.startsWith("*") && token.endsWith("*") && token.length > 2 -> {
                    pushStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic))
                    append(token.substring(1, token.length - 1))
                    pop()
                }
                token.startsWith("`") && token.endsWith("`") && token.length > 2 -> {
                    pushStyle(
                        SpanStyle(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            color = termFg
                        )
                    )
                    append(token.substring(1, token.length - 1))
                    pop()
                }
                else -> append(strayMarkdownDelimiterRegex.replace(token, ""))
            }
            cursor = match.range.last + 1
        }
        if (cursor < input.length) {
            append(strayMarkdownDelimiterRegex.replace(input.substring(cursor), ""))
        }
    }
}
