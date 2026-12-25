package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.assistant.AcademicBlock
import com.example.domain.assistant.CalloutKind
import com.example.domain.assistant.FormattedAcademicResponse
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors

/**
 * Renders a sanitized [FormattedAcademicResponse] using clear university-lecture visual hierarchy:
 * headings, comfortable paragraph spacing, bold/highlighted terms, bullets, equations, callouts,
 * and comparison tables — never raw Markdown symbols or leaked technical artifacts.
 */
@Composable
fun FormattedAcademicBody(
    formatted: FormattedAcademicResponse,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val scholarColors = MaterialTheme.scholarColors

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("formatted_academic_body"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        formatted.blocks.forEach { block ->
            when (block) {
                is AcademicBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        2 -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        else -> MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = if (block.level <= 2) 6.dp else 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (block.level <= 2) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .size(width = 3.dp, height = if (block.level == 1) 20.dp else 16.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(colorScheme.primary)
                            )
                        }
                        Text(
                            text = buildInlineStyledText(
                                text = block.text,
                                termHighlightColor = colorScheme.primary,
                                codeBgColor = colorScheme.surfaceContainerHigh
                            ),
                            style = style,
                            color = colorScheme.onSurface
                        )
                    }
                }

                is AcademicBlock.Paragraph -> {
                    Text(
                        text = buildInlineStyledText(
                            text = block.text,
                            termHighlightColor = colorScheme.primary,
                            codeBgColor = colorScheme.surfaceContainerHigh
                        ),
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 23.sp),
                        color = colorScheme.onSurface
                    )
                }

                is AcademicBlock.BulletItem -> {
                    val startPad = (4 + block.indentLevel * 16).dp
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = startPad),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        if (block.number != null) {
                            Surface(
                                shape = CircleShape,
                                color = colorScheme.primaryContainer,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(20.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = block.number.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .padding(top = 9.dp)
                                    .size(if (block.indentLevel > 0) 5.dp else 6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (block.indentLevel > 0) colorScheme.secondary
                                        else colorScheme.primary
                                    )
                            )
                        }
                        Text(
                            text = buildInlineStyledText(
                                text = block.text,
                                termHighlightColor = colorScheme.primary,
                                codeBgColor = colorScheme.surfaceContainerHigh
                            ),
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                            color = colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is AcademicBlock.Equation -> {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.md),
                            color = colorScheme.surfaceContainerHigh,
                            border = BorderStroke(0.75.dp, colorScheme.primary.copy(alpha = 0.28f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Functions,
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = block.expression,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        lineHeight = 21.sp
                                    ),
                                    color = colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                is AcademicBlock.Callout -> {
                    val (bg, accent, icon) = when (block.kind) {
                        CalloutKind.DEFINITION -> Triple(
                            colorScheme.primaryContainer.copy(alpha = 0.45f),
                            colorScheme.primary,
                            Icons.Rounded.MenuBook
                        )
                        CalloutKind.EXAM_TIP -> Triple(
                            scholarColors.warningContainer.copy(alpha = 0.7f),
                            scholarColors.warning,
                            Icons.Rounded.WarningAmber
                        )
                        CalloutKind.EXAMPLE -> Triple(
                            colorScheme.secondaryContainer.copy(alpha = 0.55f),
                            colorScheme.secondary,
                            Icons.Rounded.Functions
                        )
                        CalloutKind.EXTERNAL_CONTEXT -> Triple(
                            colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                            colorScheme.tertiary,
                            Icons.Rounded.AutoAwesome
                        )
                        CalloutKind.KEY_TAKEAWAY -> Triple(
                            scholarColors.successContainer.copy(alpha = 0.6f),
                            scholarColors.success,
                            Icons.Rounded.Lightbulb
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.md),
                        color = bg,
                        border = BorderStroke(0.75.dp, accent.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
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
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = accent
                                )
                            }
                            Text(
                                text = buildInlineStyledText(
                                    text = block.body,
                                    termHighlightColor = colorScheme.primary,
                                    codeBgColor = colorScheme.surfaceContainerHigh
                                ),
                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                                color = colorScheme.onSurface
                            )
                        }
                    }
                }

                is AcademicBlock.Table -> {
                    val colWidths = remember(block.headers, block.rows) {
                        computeAcademicTableColumnWidthsDp(block.headers, block.rows)
                    }
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.md),
                        color = colorScheme.surfaceContainerLowest,
                        border = BorderStroke(0.75.dp, colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            Row(
                                modifier = Modifier
                                    .background(colorScheme.surfaceContainerHigh)
                                    .padding(vertical = 8.dp, horizontal = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                block.headers.forEachIndexed { cIdx, header ->
                                    Text(
                                        text = buildInlineStyledText(
                                            text = header,
                                            termHighlightColor = colorScheme.primary,
                                            codeBgColor = colorScheme.surfaceContainer
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.onSurface,
                                        modifier = Modifier.width(colWidths.getOrElse(cIdx) { 128.dp })
                                    )
                                }
                            }
                            block.rows.forEachIndexed { rIdx, row ->
                                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))
                                Row(
                                    modifier = Modifier
                                        .background(
                                            if (rIdx % 2 == 1) colorScheme.surfaceContainerLow.copy(alpha = 0.5f)
                                            else Color.Transparent
                                        )
                                        .padding(vertical = 8.dp, horizontal = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    block.headers.indices.forEach { cIdx ->
                                        val cell = row.getOrNull(cIdx).orEmpty()
                                        Text(
                                            text = buildInlineStyledText(
                                                text = cell,
                                                termHighlightColor = colorScheme.primary,
                                                codeBgColor = colorScheme.surfaceContainerHigh
                                            ),
                                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                                            color = colorScheme.onSurface,
                                            modifier = Modifier.width(colWidths.getOrElse(cIdx) { 128.dp })
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                AcademicBlock.Divider -> {
                    HorizontalDivider(
                        color = colorScheme.outlineVariant.copy(alpha = 0.55f),
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun buildInlineStyledText(
    text: String,
    termHighlightColor: Color,
    codeBgColor: Color
): AnnotatedString = remember(text, termHighlightColor, codeBgColor) {
    parseInlineAcademicMarkdown(
        input = text,
        termHighlightColor = termHighlightColor,
        codeBgColor = codeBgColor
    )
}

internal fun parseInlineAcademicMarkdown(
    input: String,
    termHighlightColor: Color,
    codeBgColor: Color
): AnnotatedString = buildAnnotatedString {
    var i = 0
    val n = input.length
    while (i < n) {
        when {
            input.startsWith("**", i) -> {
                val end = input.indexOf("**", i + 2)
                if (end > i + 2) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(input.substring(i + 2, end))
                    pop()
                    i = end + 2
                } else {
                    append("**")
                    i += 2
                }
            }
            input[i] == '`' -> {
                val end = input.indexOf('`', i + 1)
                if (end > i + 1) {
                    pushStyle(
                        SpanStyle(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Medium,
                            color = termHighlightColor,
                            background = codeBgColor
                        )
                    )
                    // Unicode LRI/PDI isolates keep inline code/units LTR inside Arabic RTL prose
                    append('\u2066')
                    append(input.substring(i + 1, end))
                    append('\u2069')
                    pop()
                    i = end + 1
                } else {
                    append('`')
                    i++
                }
            }
            input[i] == '$' && (i + 1 < n && input[i + 1] != ' ') -> {
                val end = input.indexOf('$', i + 1)
                if (end > i + 1) {
                    pushStyle(
                        SpanStyle(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            color = termHighlightColor
                        )
                    )
                    // Unicode LRI/PDI isolates keep inline formulas/equations LTR inside Arabic RTL prose
                    append('\u2066')
                    append(input.substring(i + 1, end))
                    append('\u2069')
                    pop()
                    i = end + 1
                } else {
                    append('$')
                    i++
                }
            }
            input[i] == '*' && (i + 1 < n && input[i + 1] != ' ' && input[i + 1] != '*') -> {
                val end = input.indexOf('*', i + 1)
                if (end > i + 1) {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(input.substring(i + 1, end))
                    pop()
                    i = end + 1
                } else {
                    append('*')
                    i++
                }
            }
            else -> {
                append(input[i])
                i++
            }
        }
    }
}

/**
 * Computes content-aware column widths for academic comparison tables so short columns stay
 * compact and long Arabic/English headers remain readable without truncation.
 */
internal fun computeAcademicTableColumnWidthsDp(
    headers: List<String>,
    rows: List<List<String>>
): List<Dp> = headers.mapIndexed { colIdx, header ->
    val maxLen = maxOf(
        header.length,
        rows.maxOfOrNull { it.getOrNull(colIdx)?.length ?: 0 } ?: 0
    )
    (76 + maxLen * 4.5f).coerceIn(88f, 220f).dp
}
