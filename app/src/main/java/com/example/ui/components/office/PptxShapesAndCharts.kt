package com.example.ui.components.office

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.office.PptxShapeKind
import com.example.domain.office.PptxSlideElement
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Draws PowerPoint connector lines (horizontal, vertical, diagonal, flipped) with arrowheads
 * and geometric preset shapes (triangle, diamond, block arrows) including gradient fills
 * using native Compose Canvas paths.
 */
@Composable
internal fun PptxVectorShapeBackdrop(
    element: PptxSlideElement.Shape,
    strokeWidthPx: Float,
    modifier: Modifier = Modifier
) {
    val fillCol = element.fillColorArgb?.let { Color(it) }
    val gradEndCol = element.gradientEndColorArgb?.let { Color(it) }
    val strokeCol = element.strokeColorArgb?.let { Color(it) }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = if (element.flipH) -1f else 1f
                scaleY = if (element.flipV) -1f else 1f
            }
    ) {
        val w = size.width
        val h = size.height
        val fillBrush = if (fillCol != null && gradEndCol != null) {
            Brush.verticalGradient(listOf(fillCol, gradEndCol))
        } else {
            null
        }

        fun drawFilledAndStroked(path: Path) {
            when {
                fillBrush != null -> drawPath(path, brush = fillBrush, style = Fill)
                fillCol != null -> drawPath(path, color = fillCol, style = Fill)
            }
            if (strokeCol != null && strokeWidthPx > 0f) {
                drawPath(path, color = strokeCol, style = Stroke(strokeWidthPx))
            }
        }

        when (element.kind) {
            PptxShapeKind.LINE -> {
                val c = strokeCol ?: fillCol ?: Color(0xFF334155)
                val sw = strokeWidthPx.coerceAtLeast(1.8f)
                val isNearlyHorizontal = h <= max(12f, w * 0.14f)
                val isNearlyVertical = w <= max(12f, h * 0.14f)
                val start = when {
                    isNearlyHorizontal -> Offset(0f, h / 2f)
                    isNearlyVertical -> Offset(w / 2f, 0f)
                    else -> Offset(0f, 0f)
                }
                val end = when {
                    isNearlyHorizontal -> Offset(w, h / 2f)
                    isNearlyVertical -> Offset(w / 2f, h)
                    else -> Offset(w, h)
                }
                drawLine(
                    color = c,
                    start = start,
                    end = end,
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
                val angle = atan2((end.y - start.y).toDouble(), (end.x - start.x).toDouble())
                val arrowSize = (sw * 3.8f).coerceIn(8f, max(w, h) * 0.28f)
                if (element.hasHeadArrow) {
                    val headAngle = angle + Math.PI
                    val p = Path().apply {
                        moveTo(start.x, start.y)
                        lineTo(
                            (start.x - arrowSize * cos(headAngle - 0.5)).toFloat(),
                            (start.y - arrowSize * sin(headAngle - 0.5)).toFloat()
                        )
                        lineTo(
                            (start.x - arrowSize * cos(headAngle + 0.5)).toFloat(),
                            (start.y - arrowSize * sin(headAngle + 0.5)).toFloat()
                        )
                        close()
                    }
                    drawPath(p, color = c, style = Fill)
                }
                if (element.hasTailArrow) {
                    val p = Path().apply {
                        moveTo(end.x, end.y)
                        lineTo(
                            (end.x - arrowSize * cos(angle - 0.5)).toFloat(),
                            (end.y - arrowSize * sin(angle - 0.5)).toFloat()
                        )
                        lineTo(
                            (end.x - arrowSize * cos(angle + 0.5)).toFloat(),
                            (end.y - arrowSize * sin(angle + 0.5)).toFloat()
                        )
                        close()
                    }
                    drawPath(p, color = c, style = Fill)
                }
            }

            PptxShapeKind.TRIANGLE -> {
                val p = Path().apply {
                    moveTo(w / 2f, 0f)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                drawFilledAndStroked(p)
            }

            PptxShapeKind.DIAMOND -> {
                val p = Path().apply {
                    moveTo(w / 2f, 0f)
                    lineTo(w, h / 2f)
                    lineTo(w / 2f, h)
                    lineTo(0f, h / 2f)
                    close()
                }
                drawFilledAndStroked(p)
            }

            PptxShapeKind.RIGHT_ARROW -> {
                val shaftTop = h * 0.28f
                val shaftBot = h * 0.72f
                val headStart = w * 0.62f
                val p = Path().apply {
                    moveTo(0f, shaftTop)
                    lineTo(headStart, shaftTop)
                    lineTo(headStart, 0f)
                    lineTo(w, h / 2f)
                    lineTo(headStart, h)
                    lineTo(headStart, shaftBot)
                    lineTo(0f, shaftBot)
                    close()
                }
                drawFilledAndStroked(p)
            }

            PptxShapeKind.LEFT_ARROW -> {
                val shaftTop = h * 0.28f
                val shaftBot = h * 0.72f
                val headEnd = w * 0.38f
                val p = Path().apply {
                    moveTo(w, shaftTop)
                    lineTo(headEnd, shaftTop)
                    lineTo(headEnd, 0f)
                    lineTo(0f, h / 2f)
                    lineTo(headEnd, h)
                    lineTo(headEnd, shaftBot)
                    lineTo(w, shaftBot)
                    close()
                }
                drawFilledAndStroked(p)
            }

            PptxShapeKind.UP_ARROW -> {
                val shaftL = w * 0.28f
                val shaftR = w * 0.72f
                val headEnd = h * 0.38f
                val p = Path().apply {
                    moveTo(shaftL, h)
                    lineTo(shaftL, headEnd)
                    lineTo(0f, headEnd)
                    lineTo(w / 2f, 0f)
                    lineTo(w, headEnd)
                    lineTo(shaftR, headEnd)
                    lineTo(shaftR, h)
                    close()
                }
                drawFilledAndStroked(p)
            }

            PptxShapeKind.DOWN_ARROW -> {
                val shaftL = w * 0.28f
                val shaftR = w * 0.72f
                val headStart = h * 0.62f
                val p = Path().apply {
                    moveTo(shaftL, 0f)
                    lineTo(shaftL, headStart)
                    lineTo(0f, headStart)
                    lineTo(w / 2f, h)
                    lineTo(w, headStart)
                    lineTo(shaftR, headStart)
                    lineTo(shaftR, 0f)
                    close()
                }
                drawFilledAndStroked(p)
            }

            else -> Unit
        }
    }
}

private val CHART_PALETTE = listOf(
    Color(0xFF2563EB),
    Color(0xFF0EA5E9),
    Color(0xFF10B981),
    Color(0xFFF59E0B),
    Color(0xFF8B5CF6),
    Color(0xFFEC4899)
)

/**
 * Clean native preview card for embedded PowerPoint charts extracted from ppt/charts/chart*.xml.
 */
@Composable
internal fun PptxChartPreviewView(
    element: PptxSlideElement.Chart,
    x: Dp,
    y: Dp,
    w: Dp,
    h: Dp,
    fontScaleFactor: Float,
    isAr: Boolean
) {
    Column(
        modifier = Modifier
            .offset(x = x, y = y)
            .size(width = w, height = h)
            .background(Color.White.copy(alpha = 0.94f), RoundedCornerShape(6.dp))
            .border(0.75.dp, Color(0xFFCBD5E1), RoundedCornerShape(6.dp))
            .padding((6f * fontScaleFactor).coerceAtLeast(4f).dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = element.title.ifBlank {
                    if (isAr) "رسم بياني (${element.chartKind})" else "${com.example.core.uiLabel("Chart")} (${element.chartKind})"
                },
                style = MaterialTheme.typography.labelSmall,
                fontSize = (11f * fontScaleFactor).coerceIn(7f, 13f).sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0F172A),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = element.seriesName.ifBlank { if (isAr) "معاينة" else com.example.core.uiLabel("Chart") },
                fontSize = (8.5f * fontScaleFactor).coerceIn(6f, 10f).sp,
                color = Color(0xFF64748B)
            )
        }

        if (element.values.isNotEmpty()) {
            val maxVal = element.values.maxOf { kotlin.math.abs(it) }.takeIf { it > 0f } ?: 1f
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cw = size.width
                    val ch = size.height
                    when (element.chartKind.uppercase()) {
                        "PIE" -> {
                            val total = element.values.sumOf { kotlin.math.abs(it).toDouble() }.toFloat().takeIf { it > 0f } ?: 1f
                            val diameter = minOf(cw, ch) * 0.88f
                            val topLeft = Offset((cw - diameter) / 2f, (ch - diameter) / 2f)
                            var startAngle = -90f
                            element.values.forEachIndexed { idx, v ->
                                val sweep = (kotlin.math.abs(v) / total) * 360f
                                drawArc(
                                    color = CHART_PALETTE[idx % CHART_PALETTE.size],
                                    startAngle = startAngle,
                                    sweepAngle = sweep,
                                    useCenter = true,
                                    topLeft = topLeft,
                                    size = Size(diameter, diameter)
                                )
                                startAngle += sweep
                            }
                        }
                        "LINE" -> {
                            val stepX = if (element.values.size > 1) cw / (element.values.size - 1) else cw
                            val path = Path()
                            element.values.forEachIndexed { idx, v ->
                                val px = idx * stepX
                                val py = ch - (v.coerceAtLeast(0f) / maxVal) * (ch * 0.88f) - ch * 0.05f
                                if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
                                drawCircle(CHART_PALETTE[0], radius = 4f, center = Offset(px, py))
                            }
                            drawPath(path, CHART_PALETTE[0], style = Stroke(width = 2.5f))
                        }
                        else -> {
                            val count = element.values.size.coerceAtLeast(1)
                            val slotW = cw / count
                            val barW = slotW * 0.62f
                            element.values.forEachIndexed { idx, v ->
                                val barH = (kotlin.math.abs(v) / maxVal) * (ch * 0.90f)
                                drawRect(
                                    color = CHART_PALETTE[idx % CHART_PALETTE.size],
                                    topLeft = Offset(idx * slotW + (slotW - barW) / 2f, ch - barH),
                                    size = Size(barW, barH)
                                )
                            }
                        }
                    }
                }
            }
            if (element.categories.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    element.categories.take(5).forEach { cat ->
                        Text(
                            text = cat,
                            fontSize = (8f * fontScaleFactor).coerceIn(6f, 10f).sp,
                            color = Color(0xFF475569),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
