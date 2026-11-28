package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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

    return blocks.map { block ->
        val rawBlockText = when (block) {
            is EducationalBlock.Heading -> block.text
            is EducationalBlock.Paragraph -> block.text
            is EducationalBlock.BulletItem -> block.text
            is EducationalBlock.EquationBlock -> block.formula
            is EducationalBlock.CalloutBlock -> block.body
        }
        val (cleanText, blockAnchors) = extractBlockAnchors(rawBlockText, allInlineAnchors)
        PreparedEducationalBlock(
            block = block,
            cleanText = cleanText,
            anchors = if (!enableCitations || block is EducationalBlock.EquationBlock) emptyList() else blockAnchors
        )
    }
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
    onNavigateToSourceAnchor: ((PdfSourceAnchor) -> Unit)? = null
) {
    val fileSignature = remember(pdfFiles) { pdfFiles.map { "${it.id}:${it.displayName}:${it.pageCount}" } }
    val enableCitations = onNavigateToSourceAnchor != null

    // For short/medium prose, parse fast inline (O(n), < 1ms since resolveExactBoundingBoxes = false);
    // for long university lectures (> 3,500 chars), parse asynchronously on Dispatchers.Default so UI never freezes.
    val isLongText = rawText.length > 3_500
    val fastInlineBlocks = remember(rawText, language, fileSignature, fallbackAnchors, enableCitations, isLongText) {
        if (!isLongText) {
            parsePreparedEducationalBlocks(
                rawText = rawText,
                language = language,
                pdfFiles = pdfFiles,
                fallbackAnchors = fallbackAnchors,
                enableCitations = enableCitations
            )
        } else {
            emptyList()
        }
    }
    val asyncBlocks by androidx.compose.runtime.produceState<List<PreparedEducationalBlock>?>(
        initialValue = if (isLongText) null else fastInlineBlocks,
        key1 = rawText,
        key2 = language,
        key3 = fileSignature
    ) {
        value = if (!isLongText) {
            fastInlineBlocks
        } else {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                parsePreparedEducationalBlocks(
                    rawText = rawText,
                    language = language,
                    pdfFiles = pdfFiles,
                    fallbackAnchors = fallbackAnchors,
                    enableCitations = enableCitations
                )
            }
        }
    }

    val preparedBlocks = asyncBlocks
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
                text = if (language == AppLanguage.AR) "جارٍ تنسيق الشرح الأكاديمي..." else "Formatting academic explanation...",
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
                onNavigateToSourceAnchor = onNavigateToSourceAnchor
            )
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
    val termBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    val termFg = MaterialTheme.colorScheme.onPrimaryContainer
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
                val styledTitle = remember(cleanText, termBg, termFg) {
                    parseInlineRichText(cleanText, termBg, termFg)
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
            val styledParagraph = remember(cleanText, termBg, termFg) {
                parseInlineRichText(cleanText, termBg, termFg)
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
                    val styledBullet = remember(cleanText, termBg, termFg) {
                        parseInlineRichText(cleanText, termBg, termFg)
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
                    val styledBody = remember(cleanText, termBg, termFg) {
                        parseInlineRichText(cleanText, termBg, termFg)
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
    val termBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
    val termFg = MaterialTheme.colorScheme.onPrimaryContainer
    val styled = remember(formatted, termBg, termFg) {
        parseInlineRichText(formatted, termBg, termFg)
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
    termBg: Color,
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
                            background = termBg,
                            color = termFg
                        )
                    )
                    append(" ${token.substring(1, token.length - 1)} ")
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
