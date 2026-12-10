package com.example.ui.components

import android.graphics.Paint
import android.graphics.PathMeasure
import android.graphics.Typeface
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ai.ChalkColorRole
import com.example.data.ai.DrawingPrimitiveType
import com.example.data.ai.WhiteboardDrawingPrimitive
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private val StageBg = Color(0xFF0A1D19)
private val StageGrid = Color(0xFFFFFFFF).copy(alpha = 0.045f)
private val StylusGlow = Color(0xFFFFEE58)

private val ChalkWhite = Color(0xFFF4F7F4)
private val ChalkYellow = Color(0xFFFFE082)
private val ChalkCyan = Color(0xFF80DEEA)
private val ChalkGreen = Color(0xFFA5D6A7)
private val ChalkCoral = Color(0xFFFFAB91)

fun chalkColorFor(role: ChalkColorRole): Color = when (role) {
    ChalkColorRole.CHALK_WHITE -> ChalkWhite
    ChalkColorRole.CHALK_YELLOW -> ChalkYellow
    ChalkColorRole.CHALK_CYAN -> ChalkCyan
    ChalkColorRole.CHALK_GREEN -> ChalkGreen
    ChalkColorRole.CHALK_CORAL -> ChalkCoral
}

/**
 * Real-time animated vector drawing canvas for the Professor Smartboard and AI Homework Solver.
 * Draws coordinate axes, smooth function curves, physics vectors, geometric shapes, diagrams,
 * and crisp bilingual Arabic/English labels stroke-by-stroke using PathMeasure, accompanied by
 * a glowing chalk stylus tip synchronized with the professor's voice narration.
 */
@Composable
fun WhiteboardVectorCanvas(
    primitives: List<WhiteboardDrawingPrimitive>,
    additionPrimitives: List<WhiteboardDrawingPrimitive> = emptyList(),
    caption: String = "",
    drawProgress: Float,
    isActivelyDrawing: Boolean,
    modifier: Modifier = Modifier,
    primitiveProgressMap: Map<Int, Float>? = null,
    highlightedPrimitiveIndices: Set<Int> = emptySet(),
    erasedPrimitiveIndices: Set<Int> = emptySet(),
    primitiveOffsets: Map<Int, Pair<Float, Float>> = emptyMap(),
    aspectRatio: Float = 16f / 10f,
    onTapPrimitive: ((Int) -> Unit)? = null
) {
    if (primitives.isEmpty() && additionPrimitives.isEmpty()) return

    val tipRadiusPulse = if (isActivelyDrawing) {
        val pulseTransition = rememberInfiniteTransition(label = "chalk_tip_pulse")
        pulseTransition.animateFloat(
            initialValue = 0.85f,
            targetValue = 1.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(420, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "chalk_tip_radius"
        ).value
    } else {
        1f
    }

    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }

    val subLabelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
    }

    Surface(
        color = StageBg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("whiteboard_vector_canvas")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (caption.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White.copy(alpha = 0.05f))
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Draw,
                        contentDescription = null,
                        tint = Color(0xFF80DEEA),
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF80DEEA),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspectRatio.coerceIn(1.25f, 2.2f))
                    .clip(RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp))
                    .then(
                        if (onTapPrimitive != null) {
                            Modifier.pointerInput(primitives, primitiveOffsets, erasedPrimitiveIndices) {
                                detectTapGestures { tapOffset ->
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val nx = (tapOffset.x / w).coerceIn(0f, 1f)
                                    val ny = (tapOffset.y / h).coerceIn(0f, 1f)
                                    var bestIdx = -1
                                    var bestDist = 0.16f
                                    primitives.forEachIndexed { idx, prim ->
                                        if (idx in erasedPrimitiveIndices) return@forEachIndexed
                                        val off = primitiveOffsets[idx] ?: (0f to 0f)
                                        val cx = when (prim.type) {
                                            DrawingPrimitiveType.CIRCLE, DrawingPrimitiveType.LABEL -> prim.x1 + off.first
                                            else -> (prim.x1 + prim.x2) / 2f + off.first
                                        }
                                        val cy = when (prim.type) {
                                            DrawingPrimitiveType.CIRCLE, DrawingPrimitiveType.LABEL -> prim.y1 + off.second
                                            else -> (prim.y1 + prim.y2) / 2f + off.second
                                        }
                                        val d = kotlin.math.hypot((nx - cx).toDouble(), (ny - cy).toDouble()).toFloat()
                                        if (d < bestDist) {
                                            bestDist = d
                                            bestIdx = idx
                                        }
                                    }
                                    if (bestIdx >= 0) onTapPrimitive(bestIdx)
                                }
                            }
                        } else Modifier
                    )
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val pad = 16.dp.toPx()
                    val innerW = (w - pad * 2f).coerceAtLeast(10f)
                    val innerH = (h - pad * 2f).coerceAtLeast(10f)

                    fun mapX(nx: Float): Float = pad + nx.coerceIn(0.02f, 0.98f) * innerW
                    fun mapY(ny: Float): Float = pad + ny.coerceIn(0.02f, 0.98f) * innerH

                    // Subtle coordinate blueprint grid
                    val step = 24.dp.toPx()
                    var gx = step
                    while (gx < w) {
                        drawLine(StageGrid, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
                        gx += step
                    }
                    var gy = step
                    while (gy < h) {
                        drawLine(StageGrid, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
                        gy += step
                    }

                    val totalMain = primitives.size.coerceAtLeast(1)
                    val clampedProgress = drawProgress.coerceIn(0f, 1f)
                    val scaled = clampedProgress * totalMain
                    var activeTip: Offset? = null

                    labelPaint.textSize = 13.dp.toPx()
                    subLabelPaint.textSize = 10.5.dp.toPx()

                    primitives.forEachIndexed { idx, rawPrim ->
                        if (idx in erasedPrimitiveIndices) return@forEachIndexed
                        val localProgress = if (primitiveProgressMap != null) {
                            (primitiveProgressMap[idx] ?: 0f).coerceIn(0f, 1f)
                        } else {
                            (scaled - idx).coerceIn(0f, 1f)
                        }
                        if (localProgress > 0.005f) {
                            val shift = primitiveOffsets[idx]
                            val prim = if (shift != null && (shift.first != 0f || shift.second != 0f)) {
                                rawPrim.copy(
                                    x1 = (rawPrim.x1 + shift.first).coerceIn(0.02f, 0.98f),
                                    y1 = (rawPrim.y1 + shift.second).coerceIn(0.02f, 0.98f),
                                    x2 = (rawPrim.x2 + shift.first).coerceIn(0.02f, 0.98f),
                                    y2 = (rawPrim.y2 + shift.second).coerceIn(0.02f, 0.98f)
                                )
                            } else rawPrim
                            val isHl = idx in highlightedPrimitiveIndices
                            val tip = drawVectorPrimitive(
                                prim = prim,
                                progress = localProgress,
                                isHighlighted = isHl,
                                highlightPulse = tipRadiusPulse,
                                mapX = ::mapX,
                                mapY = ::mapY,
                                innerMinDim = minOf(innerW, innerH),
                                labelPaint = labelPaint,
                                subLabelPaint = subLabelPaint
                            )
                            if (localProgress < 0.995f && tip != null) {
                                activeTip = tip
                            }
                        }
                    }

                    // Live Professor Q&A drawing additions (always fully visible in bright chalk highlight)
                    additionPrimitives.forEach { prim ->
                        drawVectorPrimitive(
                            prim = prim,
                            progress = 1f,
                            isHighlighted = false,
                            highlightPulse = 1f,
                            mapX = ::mapX,
                            mapY = ::mapY,
                            innerMinDim = minOf(innerW, innerH),
                            labelPaint = labelPaint,
                            subLabelPaint = subLabelPaint
                        )
                    }

                    // Animated glowing chalk stylus tip tracking the exact active drawing coordinate
                    val tipPos = activeTip
                    if (isActivelyDrawing && tipPos != null) {
                        drawCircle(
                            color = StylusGlow.copy(alpha = 0.30f),
                            radius = 13.dp.toPx() * tipRadiusPulse,
                            center = tipPos
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 4.4.dp.toPx(),
                            center = tipPos
                        )
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawVectorPrimitive(
    prim: WhiteboardDrawingPrimitive,
    progress: Float,
    isHighlighted: Boolean,
    highlightPulse: Float,
    mapX: (Float) -> Float,
    mapY: (Float) -> Float,
    innerMinDim: Float,
    labelPaint: Paint,
    subLabelPaint: Paint
): Offset? {
    val color = if (isHighlighted) StylusGlow else chalkColorFor(prim.colorRole)
    val strokeW = (if (isHighlighted) 3.4f else 2.6f).dp.toPx()
    val dashEffect = if (prim.dashed) PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f) else null

    fun drawPartialPath(androidPath: android.graphics.Path, drawColor: Color = color, widthPx: Float = strokeW): Offset? {
        val pm = PathMeasure(androidPath, false)
        val totalLen = pm.length
        if (totalLen <= 0.1f) return null
        val targetLen = (totalLen * progress.coerceIn(0f, 1f))
        val segment = android.graphics.Path()
        pm.getSegment(0f, targetLen, segment, true)
        val composePath = segment.asComposePath()
        if (isHighlighted) {
            drawPath(
                path = composePath,
                color = StylusGlow.copy(alpha = 0.24f),
                style = Stroke(
                    width = widthPx * 2.4f * highlightPulse.coerceIn(0.9f, 1.25f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
        drawPath(
            path = composePath,
            color = drawColor,
            style = Stroke(
                width = widthPx,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
                pathEffect = dashEffect
            )
        )
        val pos = FloatArray(2)
        pm.getPosTan(targetLen, pos, null)
        return Offset(pos[0], pos[1])
    }

    fun drawChalkText(text: String, x: Float, y: Float, paint: Paint, textColor: Color, alpha: Float) {
        if (text.isBlank() || alpha <= 0.05f) return
        paint.color = textColor.copy(alpha = alpha).toArgb()
        val safeX = x.coerceIn(48f, size.width - 48f)
        val safeY = y.coerceIn(22f, size.height - 10f)
        drawContext.canvas.nativeCanvas.drawText(text.take(36), safeX, safeY, paint)
    }

    return when (prim.type) {
        DrawingPrimitiveType.AXES -> {
            val left = mapX(minOf(prim.x1, prim.x2))
            val right = mapX(maxOf(prim.x1, prim.x2))
            val top = mapY(minOf(prim.y1, prim.y2))
            val bottom = mapY(maxOf(prim.y1, prim.y2))

            // Draw Y axis then X axis with arrowheads
            val yPath = android.graphics.Path().apply {
                moveTo(left, bottom)
                lineTo(left, top)
            }
            val xPath = android.graphics.Path().apply {
                moveTo(left, bottom)
                lineTo(right, bottom)
            }
            val yProg = (progress * 2f).coerceIn(0f, 1f)
            val xProg = ((progress - 0.5f) * 2f).coerceIn(0f, 1f)

            var tip: Offset? = null
            if (yProg > 0f) {
                val pm = PathMeasure(yPath, false)
                val seg = android.graphics.Path()
                pm.getSegment(0f, pm.length * yProg, seg, true)
                drawPath(seg.asComposePath(), color, style = Stroke(strokeW, cap = StrokeCap.Round))
                val p = FloatArray(2)
                pm.getPosTan(pm.length * yProg, p, null)
                tip = Offset(p[0], p[1])
            }
            if (xProg > 0f) {
                val pm = PathMeasure(xPath, false)
                val seg = android.graphics.Path()
                pm.getSegment(0f, pm.length * xProg, seg, true)
                drawPath(seg.asComposePath(), color, style = Stroke(strokeW, cap = StrokeCap.Round))
                val p = FloatArray(2)
                pm.getPosTan(pm.length * xProg, p, null)
                tip = Offset(p[0], p[1])
            }
            if (progress > 0.85f) {
                drawArrowHead(Offset(left, bottom), Offset(left, top), color, strokeW)
                drawArrowHead(Offset(left, bottom), Offset(right, bottom), color, strokeW)
                val alpha = ((progress - 0.85f) / 0.15f).coerceIn(0f, 1f)
                drawChalkText(prim.label, right - 18f, bottom + 16.dp.toPx(), subLabelPaint, color, alpha)
                drawChalkText(prim.subLabel, left + 26f, top + 6.dp.toPx(), subLabelPaint, color, alpha)
            }
            tip
        }

        DrawingPrimitiveType.CURVE -> {
            val pts = if (prim.points.size >= 2) {
                prim.points.map { Offset(mapX(it.x), mapY(it.y)) }
            } else {
                listOf(
                    Offset(mapX(prim.x1), mapY(prim.y1)),
                    Offset(mapX((prim.x1 + prim.x2) / 2f), mapY((prim.y1 + prim.y2) / 2f - 0.18f)),
                    Offset(mapX(prim.x2), mapY(prim.y2))
                )
            }
            val path = android.graphics.Path().apply {
                moveTo(pts.first().x, pts.first().y)
                if (pts.size == 2) {
                    lineTo(pts[1].x, pts[1].y)
                } else {
                    for (i in 1 until pts.size - 1) {
                        val midX = (pts[i].x + pts[i + 1].x) / 2f
                        val midY = (pts[i].y + pts[i + 1].y) / 2f
                        quadTo(pts[i].x, pts[i].y, midX, midY)
                    }
                    lineTo(pts.last().x, pts.last().y)
                }
            }
            val tip = drawPartialPath(path, widthPx = strokeW * 1.15f)
            if (progress > 0.7f && prim.label.isNotBlank()) {
                val peak = pts[pts.size / 2]
                drawChalkText(prim.label, peak.x, peak.y - 10.dp.toPx(), labelPaint, color, ((progress - 0.7f) / 0.3f).coerceIn(0f, 1f))
            }
            tip
        }

        DrawingPrimitiveType.LINE -> {
            val p1 = Offset(mapX(prim.x1), mapY(prim.y1))
            val p2 = Offset(mapX(prim.x2), mapY(prim.y2))
            val path = android.graphics.Path().apply {
                moveTo(p1.x, p1.y)
                lineTo(p2.x, p2.y)
            }
            val tip = drawPartialPath(path)
            if (progress > 0.75f && prim.label.isNotBlank()) {
                drawChalkText(prim.label, (p1.x + p2.x) / 2f, (p1.y + p2.y) / 2f - 8.dp.toPx(), subLabelPaint, color, ((progress - 0.75f) / 0.25f).coerceIn(0f, 1f))
            }
            tip
        }

        DrawingPrimitiveType.ARROW -> {
            val p1 = Offset(mapX(prim.x1), mapY(prim.y1))
            val p2 = Offset(mapX(prim.x2), mapY(prim.y2))
            val path = android.graphics.Path().apply {
                moveTo(p1.x, p1.y)
                lineTo(p2.x, p2.y)
            }
            val tip = drawPartialPath(path, widthPx = strokeW * 1.1f)
            if (progress > 0.85f) {
                drawArrowHead(p1, p2, color, strokeW * 1.1f)
            }
            if (progress > 0.65f && prim.label.isNotBlank()) {
                val mx = (p1.x + p2.x) / 2f
                val my = (p1.y + p2.y) / 2f - 9.dp.toPx()
                drawChalkText(prim.label, mx, my, labelPaint, color, ((progress - 0.65f) / 0.35f).coerceIn(0f, 1f))
            }
            tip
        }

        DrawingPrimitiveType.RECT -> {
            val left = mapX(minOf(prim.x1, prim.x2))
            val right = mapX(maxOf(prim.x1, prim.x2))
            val top = mapY(minOf(prim.y1, prim.y2))
            val bottom = mapY(maxOf(prim.y1, prim.y2))
            val corner = 8.dp.toPx()
            val path = android.graphics.Path().apply {
                addRoundRect(left, top, right, bottom, corner, corner, android.graphics.Path.Direction.CW)
            }
            if (prim.filled && progress > 0.5f) {
                drawPath(
                    path = path.asComposePath(),
                    color = color.copy(alpha = 0.14f * ((progress - 0.5f) * 2f).coerceIn(0f, 1f))
                )
            }
            val tip = drawPartialPath(path)
            if (progress > 0.7f && prim.label.isNotBlank()) {
                val alpha = ((progress - 0.7f) / 0.3f).coerceIn(0f, 1f)
                val cx = (left + right) / 2f
                val cy = (top + bottom) / 2f
                drawChalkText(prim.label, cx, cy + if (prim.subLabel.isBlank()) 4.dp.toPx() else -2.dp.toPx(), labelPaint, color, alpha)
                if (prim.subLabel.isNotBlank()) {
                    drawChalkText(prim.subLabel, cx, cy + 12.dp.toPx(), subLabelPaint, color.copy(alpha = 0.88f), alpha)
                }
            }
            tip
        }

        DrawingPrimitiveType.CIRCLE -> {
            val cx = mapX(prim.x1)
            val cy = mapY(prim.y1)
            val r = (prim.radius * innerMinDim).coerceAtLeast(14.dp.toPx())
            val path = android.graphics.Path().apply {
                addCircle(cx, cy, r, android.graphics.Path.Direction.CW)
            }
            if (prim.filled && progress > 0.5f) {
                drawCircle(
                    color = color.copy(alpha = (if (isHighlighted) 0.24f else 0.15f) * ((progress - 0.5f) * 2f).coerceIn(0f, 1f)),
                    radius = r,
                    center = Offset(cx, cy)
                )
            }
            val tip = drawPartialPath(path)
            if (progress > 0.7f && prim.label.isNotBlank()) {
                val alpha = ((progress - 0.7f) / 0.3f).coerceIn(0f, 1f)
                drawChalkText(prim.label, cx, cy + if (prim.subLabel.isBlank()) 4.dp.toPx() else -2.dp.toPx(), labelPaint, color, alpha)
                if (prim.subLabel.isNotBlank()) {
                    drawChalkText(prim.subLabel, cx, cy + 12.dp.toPx(), subLabelPaint, color.copy(alpha = 0.88f), alpha)
                }
            }
            tip
        }

        DrawingPrimitiveType.ELLIPSE -> {
            val left = mapX(minOf(prim.x1, prim.x2))
            val right = mapX(maxOf(prim.x1, prim.x2))
            val top = mapY(minOf(prim.y1, prim.y2))
            val bottom = mapY(maxOf(prim.y1, prim.y2))
            val path = android.graphics.Path().apply {
                addOval(left, top, right, bottom, android.graphics.Path.Direction.CW)
            }
            if (prim.filled && progress > 0.5f) {
                drawPath(
                    path = path.asComposePath(),
                    color = color.copy(alpha = (if (isHighlighted) 0.24f else 0.14f) * ((progress - 0.5f) * 2f).coerceIn(0f, 1f))
                )
            }
            val tip = drawPartialPath(path)
            if (progress > 0.7f && prim.label.isNotBlank()) {
                val alpha = ((progress - 0.7f) / 0.3f).coerceIn(0f, 1f)
                val cx = (left + right) / 2f
                val cy = (top + bottom) / 2f
                drawChalkText(prim.label, cx, cy + if (prim.subLabel.isBlank()) 4.dp.toPx() else -2.dp.toPx(), labelPaint, color, alpha)
                if (prim.subLabel.isNotBlank()) {
                    drawChalkText(prim.subLabel, cx, cy + 12.dp.toPx(), subLabelPaint, color.copy(alpha = 0.88f), alpha)
                }
            }
            tip
        }

        DrawingPrimitiveType.TRIANGLE -> {
            val pts = if (prim.points.size >= 3) {
                prim.points.take(3).map { Offset(mapX(it.x), mapY(it.y)) }
            } else {
                listOf(
                    Offset(mapX(prim.x1), mapY(prim.y2)),
                    Offset(mapX(prim.x2), mapY(prim.y2)),
                    Offset(mapX((prim.x1 + prim.x2) / 2f), mapY(prim.y1))
                )
            }
            val path = android.graphics.Path().apply {
                moveTo(pts[0].x, pts[0].y)
                lineTo(pts[1].x, pts[1].y)
                lineTo(pts[2].x, pts[2].y)
                close()
            }
            if (prim.filled && progress > 0.5f) {
                drawPath(
                    path = path.asComposePath(),
                    color = color.copy(alpha = 0.14f * ((progress - 0.5f) * 2f).coerceIn(0f, 1f))
                )
            }
            val tip = drawPartialPath(path)
            if (progress > 0.75f && prim.label.isNotBlank()) {
                val cx = (pts[0].x + pts[1].x + pts[2].x) / 3f
                val cy = (pts[0].y + pts[1].y + pts[2].y) / 3f
                drawChalkText(prim.label, cx, cy + 4.dp.toPx(), labelPaint, color, ((progress - 0.75f) / 0.25f).coerceIn(0f, 1f))
            }
            tip
        }

        DrawingPrimitiveType.LABEL -> {
            val x = mapX(prim.x1)
            val y = mapY(prim.y1)
            drawChalkText(prim.label, x, y, labelPaint, color, progress)
            if (prim.subLabel.isNotBlank()) {
                drawChalkText(prim.subLabel, x, y + 14.dp.toPx(), subLabelPaint, color.copy(alpha = 0.85f), progress)
            }
            Offset(x, y)
        }
    }
}

private fun DrawScope.drawArrowHead(
    from: Offset,
    to: Offset,
    color: Color,
    strokeW: Float
) {
    val angle = atan2((to.y - from.y).toDouble(), (to.x - from.x).toDouble())
    val headLen = 10.dp.toPx()
    val spread = Math.toRadians(28.0)
    val leftWing = Offset(
        x = (to.x - headLen * cos(angle - spread)).toFloat(),
        y = (to.y - headLen * sin(angle - spread)).toFloat()
    )
    val rightWing = Offset(
        x = (to.x - headLen * cos(angle + spread)).toFloat(),
        y = (to.y - headLen * sin(angle + spread)).toFloat()
    )
    val headPath = Path().apply {
        moveTo(leftWing.x, leftWing.y)
        lineTo(to.x, to.y)
        lineTo(rightWing.x, rightWing.y)
    }
    drawPath(
        path = headPath,
        color = color,
        style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}
