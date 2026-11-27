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
    val parsedAnchorsResult = remember(rawText, pdfFiles, pdfPages, pdfChunks, fallbackAnchors) {
        if (onNavigateToSourceAnchor != null && (pdfFiles.isNotEmpty() || fallbackAnchors.isNotEmpty())) {
            PdfSourceNavigator.parseTextWithInlineSourceAnchors(
                rawText = rawText,
                files = pdfFiles,
                pages = pdfPages,
                chunks = pdfChunks,
                fallbackAnchors = fallbackAnchors
            )
        } else {
            null
        }
    }

    val effectiveRawText = parsedAnchorsResult?.textWithInlineTokens ?: rawText
    val allInlineAnchors = parsedAnchorsResult?.anchors.orEmpty()

    val blocks = remember(effectiveRawText, language) {
        EducationalTextFormatter.parseEducationalBlocks(effectiveRawText, language)
    }

    val termBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    val termFg = MaterialTheme.colorScheme.onPrimaryContainer

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is EducationalBlock.Heading -> {
                    val (cleanTitle, blockAnchors) = remember(block.text, allInlineAnchors) {
                        extractBlockAnchors(block.text, allInlineAnchors)
                    }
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
                        val styledTitle = remember(cleanTitle, termBg, termFg) {
                            parseInlineRichText(cleanTitle, termBg, termFg)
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
                    val (cleanParagraph, blockAnchors) = remember(block.text, allInlineAnchors) {
                        extractBlockAnchors(block.text, allInlineAnchors)
                    }
                    val styledParagraph = remember(cleanParagraph, termBg, termFg) {
                        parseInlineRichText(cleanParagraph, termBg, termFg)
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
                    val (cleanBullet, blockAnchors) = remember(block.text, allInlineAnchors) {
                        extractBlockAnchors(block.text, allInlineAnchors)
                    }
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
                            val styledBullet = remember(cleanBullet, termBg, termFg) {
                                parseInlineRichText(cleanBullet, termBg, termFg)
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
                    val (cleanFormula, _) = remember(block.formula, allInlineAnchors) {
                        extractBlockAnchors(block.formula, allInlineAnchors)
                    }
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
                                    expression = cleanFormula,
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
                    val (cleanBody, blockAnchors) = remember(block.body, allInlineAnchors) {
                        extractBlockAnchors(block.body, allInlineAnchors)
                    }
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
                            val styledBody = remember(cleanBody, termBg, termFg) {
                                parseInlineRichText(cleanBody, termBg, termFg)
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
    }
}

private val inlineDotTokenRegex = Regex("""⟪\u2066?SRC_DOT:(\d+)\u2069?⟫""")
private val multiWhitespaceRegex = Regex("""\s{2,}""")
private val inlineRichTokenRegex = Regex("""(\*\*[^*]+\*\*|`[^`]+`)""")

private fun extractBlockAnchors(
    blockText: String,
    allAnchors: List<PdfSourceAnchor>
): Pair<String, List<PdfSourceAnchor>> {
    if (allAnchors.isEmpty() || !blockText.contains("SRC_DOT:")) {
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
    fontWeight: FontWeight? = null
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
        modifier = modifier
    )
}

/**
 * Converts inline **bold** and `code/term` tokens into crisp AnnotatedString spans
 * so students never see ugly markdown asterisks or backticks.
 */
private fun parseInlineRichText(
    input: String,
    termBg: Color,
    termFg: Color
): AnnotatedString {
    if (!input.contains("**") && !input.contains('`')) {
        return AnnotatedString(input)
    }
    return buildAnnotatedString {
        var cursor = 0
        for (match in inlineRichTokenRegex.findAll(input)) {
            if (match.range.first > cursor) {
                append(input.substring(cursor, match.range.first))
            }
            val token = match.value
            when {
                token.startsWith("**") && token.endsWith("**") && token.length > 4 -> {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(token.substring(2, token.length - 2))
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
                else -> append(token)
            }
            cursor = match.range.last + 1
        }
        if (cursor < input.length) {
            append(input.substring(cursor))
        }
    }
}
