package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.text.MathAstNode
import com.example.domain.text.MathExpressionParser
import com.example.domain.text.MatrixBracketStyle

/**
 * High-precision Jetpack Compose Mathematical & Chemical Expression Renderer.
 *
 * Features:
 * - Strictly renders in Left-to-Right (`LayoutDirection.Ltr`) even when embedded inside an Arabic RTL screen.
 * - Renders true stacked 2D fractions (`\frac{num}{den}`) with centered numerator, horizontal fraction bar, and denominator.
 * - Renders square/nth roots (`\sqrt{x^2 + y^2}`) with a drawn radical check symbol and overbar vinculum.
 * - Renders superscripts (`a² + b² = c²`, `Na⁺`) and subscripts (`H₂SO₄`) with proper baseline shift and font scaling.
 * - Renders 2D matrices (`\begin{pmatrix}...\end{pmatrix}`) with left/right brackets and aligned grid cells.
 * - Supports horizontal scrolling for wide equations so formulas never wrap awkwardly or clip.
 */
@Composable
fun MathExpressionText(
    expression: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    fontSize: TextUnit = 17.sp,
    fontWeight: FontWeight = FontWeight.SemiBold,
    scrollable: Boolean = true
) {
    val lines = remember(expression) {
        MathExpressionParser.parseEquationLines(expression)
    }
    if (lines.isEmpty()) return

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        val containerModifier = if (scrollable) {
            modifier.horizontalScroll(rememberScrollState())
        } else {
            modifier
        }
        Column(
            modifier = containerModifier,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.Start
        ) {
            lines.forEach { lineNodes ->
                MathNodeRow(
                    nodes = lineNodes,
                    textColor = textColor,
                    accentColor = accentColor,
                    fontSize = fontSize,
                    fontWeight = fontWeight
                )
            }
        }
    }
}

@Composable
private fun MathNodeRow(
    nodes: List<MathAstNode>,
    textColor: Color,
    accentColor: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight
) {
    // Merge adjacent PlainToken & ScriptToken runs into rich AnnotatedStrings for crisp kerning
    val groupedSegments = remember(nodes) { groupInlineRuns(nodes) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        groupedSegments.forEach { segment ->
            when (segment) {
                is GroupedMathSegment.InlineAnnotated -> {
                    Text(
                        text = segment.annotated,
                        style = TextStyle(
                            color = textColor,
                            fontSize = fontSize,
                            fontWeight = fontWeight,
                            fontFamily = FontFamily.Serif
                        )
                    )
                }
                is GroupedMathSegment.NodeItem -> {
                    when (val node = segment.node) {
                        is MathAstNode.FractionNode -> {
                            FractionComposable(
                                fraction = node,
                                textColor = textColor,
                                accentColor = accentColor,
                                fontSize = (fontSize.value * 0.88f).coerceAtLeast(12f).sp,
                                fontWeight = fontWeight
                            )
                        }
                        is MathAstNode.RadicalNode -> {
                            RadicalComposable(
                                radical = node,
                                textColor = textColor,
                                accentColor = accentColor,
                                fontSize = fontSize,
                                fontWeight = fontWeight
                            )
                        }
                        is MathAstNode.MatrixNode -> {
                            MatrixComposable(
                                matrix = node,
                                textColor = textColor,
                                accentColor = accentColor,
                                fontSize = (fontSize.value * 0.88f).coerceAtLeast(12f).sp,
                                fontWeight = fontWeight
                            )
                        }
                        else -> Unit
                    }
                }
            }
        }
    }
}

private sealed interface GroupedMathSegment {
    data class InlineAnnotated(val annotated: AnnotatedString) : GroupedMathSegment
    data class NodeItem(val node: MathAstNode) : GroupedMathSegment
}

private fun groupInlineRuns(nodes: List<MathAstNode>): List<GroupedMathSegment> {
    val out = mutableListOf<GroupedMathSegment>()
    val inlineBuffer = mutableListOf<MathAstNode>()

    fun flushInline() {
        if (inlineBuffer.isEmpty()) return
        val annotated = buildAnnotatedString {
            inlineBuffer.forEach { n ->
                when (n) {
                    is MathAstNode.PlainToken -> {
                        appendStyledMathPlain(n.text)
                    }
                    is MathAstNode.ScriptToken -> {
                        if (n.base.isNotEmpty()) {
                            appendStyledMathPlain(n.base)
                        }
                        if (n.superscript.isNotEmpty()) {
                            withStyle(
                                SpanStyle(
                                    fontSize = 0.72.em,
                                    baselineShift = BaselineShift(0.36f),
                                    fontWeight = FontWeight.Bold
                                )
                            ) {
                                append(n.superscript)
                            }
                        }
                        if (n.subscript.isNotEmpty()) {
                            withStyle(
                                SpanStyle(
                                    fontSize = 0.72.em,
                                    baselineShift = BaselineShift(-0.24f),
                                    fontWeight = FontWeight.Medium
                                )
                            ) {
                                append(n.subscript)
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }
        out.add(GroupedMathSegment.InlineAnnotated(annotated))
        inlineBuffer.clear()
    }

    for (node in nodes) {
        when (node) {
            is MathAstNode.PlainToken, is MathAstNode.ScriptToken -> inlineBuffer.add(node)
            else -> {
                flushInline()
                out.add(GroupedMathSegment.NodeItem(node))
            }
        }
    }
    flushInline()
    return out
}

private val Int.em: TextUnit
    get() = (this * 16).sp

private val Double.em: TextUnit
    get() = (this * 16.0).sp

private fun AnnotatedString.Builder.appendStyledMathPlain(text: String) {
    var i = 0
    while (i < text.length) {
        val ch = text[i]
        when {
            ch in '⁰'..'⁹' || ch in "¹²³⁴⁵⁶⁷⁸⁹⁰⁺⁻⁼⁽⁾ⁿⁱˣʸ" -> {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(ch)
                }
            }
            ch in '₀'..'₉' || ch in "₀₁₂₃₄₅₆₇₈₉₊₋₌₍₎ₐₑₒₓₙ" -> {
                withStyle(SpanStyle(fontWeight = FontWeight.Medium)) {
                    append(ch)
                }
            }
            // Italicize single Latin algebraic variables (like x, y, a, b, c, n) when not part of a chemical element or function name
            ch in 'a'..'z' &&
                (i == 0 || !text[i - 1].isLetter()) &&
                (i + 1 == text.length || !text[i + 1].isLetter()) -> {
                withStyle(SpanStyle(fontStyle = FontStyle.Italic, fontWeight = FontWeight.SemiBold)) {
                    append(ch)
                }
            }
            else -> append(ch)
        }
        i++
    }
}

@Composable
private fun FractionComposable(
    fraction: MathAstNode.FractionNode,
    textColor: Color,
    accentColor: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight
) {
    Column(
        modifier = Modifier
            .width(IntrinsicSize.Max)
            .padding(horizontal = 4.dp, vertical = 1.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            MathNodeRow(
                nodes = fraction.numerator,
                textColor = textColor,
                accentColor = accentColor,
                fontSize = fontSize,
                fontWeight = fontWeight
            )
        }
        HorizontalDivider(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            thickness = 1.6.dp,
            color = accentColor.copy(alpha = 0.85f)
        )
        Box(
            modifier = Modifier.padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            MathNodeRow(
                nodes = fraction.denominator,
                textColor = textColor,
                accentColor = accentColor,
                fontSize = fontSize,
                fontWeight = fontWeight
            )
        }
    }
}

@Composable
private fun RadicalComposable(
    radical: MathAstNode.RadicalNode,
    textColor: Color,
    accentColor: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(IntrinsicSize.Min)
    ) {
        if (radical.degree.isNotBlank()) {
            Text(
                text = radical.degree,
                style = TextStyle(
                    color = accentColor,
                    fontSize = (fontSize.value * 0.62f).sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Serif
                ),
                modifier = Modifier
                    .align(Alignment.Top)
                    .padding(top = 1.dp)
            )
        }
        // Radical check hook drawn cleanly via Canvas
        Canvas(
            modifier = Modifier
                .width(12.dp)
                .fillMaxHeight()
        ) {
            val w = size.width
            val h = size.height
            val path = Path().apply {
                moveTo(1f, h * 0.58f)
                lineTo(w * 0.36f, h * 0.54f)
                lineTo(w * 0.64f, h - 2f)
                lineTo(w, 2f)
            }
            drawPath(
                path = path,
                color = accentColor,
                style = Stroke(width = 3.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
        // Radicand with top vinculum bar
        Box(
            modifier = Modifier
                .drawBehind {
                    drawLine(
                        color = accentColor,
                        start = Offset(0f, 2f),
                        end = Offset(size.width, 2f),
                        strokeWidth = 3.8f,
                        cap = StrokeCap.Round
                    )
                }
                .padding(start = 3.dp, end = 4.dp, top = 4.dp, bottom = 1.dp)
        ) {
            MathNodeRow(
                nodes = radical.radicand,
                textColor = textColor,
                accentColor = accentColor,
                fontSize = fontSize,
                fontWeight = fontWeight
            )
        }
    }
}

@Composable
private fun MatrixComposable(
    matrix: MathAstNode.MatrixNode,
    textColor: Color,
    accentColor: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(IntrinsicSize.Min)
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        // Left bracket
        MatrixBracketCanvas(
            style = matrix.bracketStyle,
            isLeft = true,
            color = accentColor
        )
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            matrix.rows.forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    row.forEach { cellNodes ->
                        Box(
                            modifier = Modifier.widthIn(min = 20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            MathNodeRow(
                                nodes = cellNodes,
                                textColor = textColor,
                                accentColor = accentColor,
                                fontSize = fontSize,
                                fontWeight = fontWeight
                            )
                        }
                    }
                }
            }
        }
        // Right bracket
        MatrixBracketCanvas(
            style = matrix.bracketStyle,
            isLeft = false,
            color = accentColor
        )
    }
}

@Composable
private fun MatrixBracketCanvas(
    style: MatrixBracketStyle,
    isLeft: Boolean,
    color: Color
) {
    if (style == MatrixBracketStyle.NONE) {
        Spacer(Modifier.width(2.dp))
        return
    }
    Canvas(
        modifier = Modifier
            .width(8.dp)
            .fillMaxHeight()
    ) {
        val w = size.width
        val h = size.height
        val stroke = 3.5f
        when (style) {
            MatrixBracketStyle.SQUARE -> {
                val xEdge = if (isLeft) 2f else w - 2f
                val xTip = if (isLeft) w - 1f else 1f
                drawLine(color, Offset(xTip, 2f), Offset(xEdge, 2f), strokeWidth = stroke)
                drawLine(color, Offset(xEdge, 2f), Offset(xEdge, h - 2f), strokeWidth = stroke)
                drawLine(color, Offset(xEdge, h - 2f), Offset(xTip, h - 2f), strokeWidth = stroke)
            }
            MatrixBracketStyle.PIPES -> {
                val xMid = w / 2f
                drawLine(color, Offset(xMid, 2f), Offset(xMid, h - 2f), strokeWidth = stroke)
            }
            MatrixBracketStyle.PARENTHESES -> {
                val path = Path().apply {
                    if (isLeft) {
                        moveTo(w - 1f, 2f)
                        quadraticTo(0f, h / 2f, w - 1f, h - 2f)
                    } else {
                        moveTo(1f, 2f)
                        quadraticTo(w, h / 2f, 1f, h - 2f)
                    }
                }
                drawPath(path, color = color, style = Stroke(width = stroke, cap = StrokeCap.Round))
            }
            MatrixBracketStyle.NONE -> Unit
        }
    }
}
