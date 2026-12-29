package com.example.ui.components.pdf

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.pdf.PdfAnnotationTool

/**
 * Illustrated vertical stationery pen instruments rendered with crisp vector Compose [Canvas]
 * matching the dark obsidian Pin Floating capsule reference:
 * - Sculpted metallic fountain nibs, white-band ballpoint, calligraphy brush, graphite pencil
 * - Vibrant chisel highlighter, coral-pink matte eraser, hatched broad marker, drafting shape stylus
 * - Glowing red laser pointer with crisp power-ring glyph, and calibrated drafting ruler (lasso)
 *
 * Selected tools spring smoothly upward out of the capsule tray.
 */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun StationeryPenItem(
    tool: PdfAnnotationTool,
    inkColor: Color,
    isSelected: Boolean,
    contentDescription: String,
    dockScale: Float,
    onClick: () -> Unit,
    onDoubleClick: () -> Unit,
    modifier: Modifier = Modifier,
    ruler: Boolean = false
) {
    val loopColor = if (isSelected) androidx.compose.material3.MaterialTheme.colorScheme.primary
        else androidx.compose.material3.MaterialTheme.colorScheme.onSurface
    val safeScale = dockScale.coerceIn(0.84f, 1.25f)
    val slotW: Dp = (36f * safeScale).dp
    val slotH: Dp = (52f * safeScale).dp
    val liftY by animateDpAsState(
        targetValue = if (isSelected) (-9f * safeScale).dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 460f),
        label = "pen_lift_${tool.name}"
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .width(slotW)
            .height(slotH)
            .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
            .combinedClickable(role = Role.Button, onClick = onClick, onDoubleClick = onDoubleClick)
            .semantics {
                this.selected = isSelected
                this.contentDescription = contentDescription
            }
            .testTag(if (ruler) "pdf_ruler" else "pdf_tool_${tool.name.lowercase()}"),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Subtle glow under active instrument
        if (isSelected) {
            val glowColor = if (tool == PdfAnnotationTool.LASER_POINTER) Color(0xFFFF3B30)
            else if (tool == PdfAnnotationTool.ERASER) Color(0xFFFF9CA3)
            else inkColor
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
            ) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor.copy(alpha = 0.34f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.35f),
                        radius = size.width * 0.72f
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.35f),
                    radius = size.width * 0.72f
                )
            }
        }

        Canvas(
            modifier = Modifier
                .width((28f * safeScale).dp)
                .height((48f * safeScale).dp)
                .offset(y = liftY + (4f * safeScale).dp)
        ) {
            if (ruler) drawDraftingRuler(isSelected) else when (tool) {
                PdfAnnotationTool.FOUNTAIN_PEN -> drawFountainPen(inkColor, classicSilver = true)
                PdfAnnotationTool.STANDARD_PEN -> drawFountainPen(inkColor, classicSilver = false)
                PdfAnnotationTool.BALLPOINT_PEN -> drawBallpointPen(inkColor)
                PdfAnnotationTool.TECHNICAL_PEN -> drawTechnicalFineliner(inkColor)
                PdfAnnotationTool.BRUSH_PEN -> drawBrushPen(inkColor)
                PdfAnnotationTool.PENCIL -> drawPencil(inkColor)
                PdfAnnotationTool.HIGHLIGHTER -> drawHighlighter(inkColor)
                PdfAnnotationTool.MARKER -> drawHatchedMarker(inkColor)
                PdfAnnotationTool.SHAPE_TOOL -> drawShapeStylus(inkColor)
                PdfAnnotationTool.ERASER -> drawPinkEraser()
                PdfAnnotationTool.LASER_POINTER -> drawLaserPointer()
                PdfAnnotationTool.LASSO -> {
                    drawOval(loopColor, Offset(size.width * .1f, size.height * .27f),
                        androidx.compose.ui.geometry.Size(size.width * .80f, size.height * .44f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx(),
                            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 2.dp.toPx()))))
                    drawLine(loopColor, Offset(size.width * .38f, size.height * .66f),
                        Offset(size.width * .75f, size.height * .92f), 2.dp.toPx())
                }
            }
        }
    }
}

private fun DrawScope.drawFountainPen(accent: Color, classicSilver: Boolean) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f

    // Metallic sculpted split nib
    val nib = Path().apply {
        moveTo(cx, h * 0.04f)
        lineTo(cx + w * 0.25f, h * 0.34f)
        lineTo(cx + w * 0.16f, h * 0.50f)
        lineTo(cx - w * 0.16f, h * 0.50f)
        lineTo(cx - w * 0.25f, h * 0.34f)
        close()
    }
    drawPath(
        path = nib,
        brush = Brush.horizontalGradient(
            colors = if (classicSilver) {
                listOf(Color(0xFF9EA4AE), Color(0xFFF3F4F6), Color(0xFF7D8490))
            } else {
                listOf(Color(0xFF6B7280), Color(0xFFE5E7EB), Color(0xFF4B5563))
            }
        )
    )
    // Center ink slit + breather hole
    drawLine(
        color = Color(0xFF1E222A),
        start = Offset(cx, h * 0.05f),
        end = Offset(cx, h * 0.33f),
        strokeWidth = w * 0.032f
    )
    drawCircle(color = Color(0xFF272C36), radius = w * 0.045f, center = Offset(cx, h * 0.35f))

    // Collar + body barrel
    drawRoundRect(
        brush = Brush.horizontalGradient(listOf(Color(0xFF101216), Color(0xFF343944), Color(0xFF0B0C0F))),
        topLeft = Offset(cx - w * 0.22f, h * 0.48f),
        size = Size(w * 0.44f, h * 0.54f),
        cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
    )
    // Active ink collar ring
    drawRect(
        color = accent,
        topLeft = Offset(cx - w * 0.22f, h * 0.55f),
        size = Size(w * 0.44f, h * 0.06f)
    )
}

private fun DrawScope.drawBallpointPen(accent: Color) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f

    // White cone tip (matching reference screenshot!)
    val tip = Path().apply {
        moveTo(cx, h * 0.04f)
        lineTo(cx + w * 0.14f, h * 0.26f)
        lineTo(cx - w * 0.14f, h * 0.26f)
        close()
    }
    drawPath(tip, color = Color(0xFFF8FAFC))
    // Tiny ink ball point
    drawCircle(color = accent, radius = w * 0.045f, center = Offset(cx, h * 0.05f))

    // Tapered dark body
    val body = Path().apply {
        moveTo(cx - w * 0.14f, h * 0.26f)
        lineTo(cx + w * 0.14f, h * 0.26f)
        lineTo(cx + w * 0.28f, h * 0.62f)
        lineTo(cx + w * 0.28f, h * 1.02f)
        lineTo(cx - w * 0.28f, h * 1.02f)
        lineTo(cx - w * 0.28f, h * 0.62f)
        close()
    }
    drawPath(
        body,
        brush = Brush.horizontalGradient(listOf(Color(0xFF0A0B0E), Color(0xFF2B3039), Color(0xFF08090C)))
    )
    // Signature crisp white mid-band
    drawRect(
        color = Color(0xFFF3F4F6),
        topLeft = Offset(cx - w * 0.28f, h * 0.62f),
        size = Size(w * 0.56f, h * 0.13f)
    )
    // Subtle ink indicator line
    drawRect(
        color = accent.copy(alpha = 0.9f),
        topLeft = Offset(cx - w * 0.28f, h * 0.77f),
        size = Size(w * 0.56f, h * 0.045f)
    )
}

private fun DrawScope.drawTechnicalFineliner(accent: Color) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f

    // Fine needle nib
    drawRect(
        color = Color(0xFFD1D5DB),
        topLeft = Offset(cx - w * 0.04f, h * 0.06f),
        size = Size(w * 0.08f, h * 0.20f)
    )
    drawRect(
        color = accent,
        topLeft = Offset(cx - w * 0.03f, h * 0.04f),
        size = Size(w * 0.06f, h * 0.06f)
    )
    val collar = Path().apply {
        moveTo(cx - w * 0.09f, h * 0.26f)
        lineTo(cx + w * 0.09f, h * 0.26f)
        lineTo(cx + w * 0.24f, h * 0.50f)
        lineTo(cx - w * 0.24f, h * 0.50f)
        close()
    }
    drawPath(collar, color = Color(0xFF22252D))
    drawRect(
        brush = Brush.horizontalGradient(listOf(Color(0xFF101216), Color(0xFF2F343E), Color(0xFF0A0B0E))),
        topLeft = Offset(cx - w * 0.24f, h * 0.50f),
        size = Size(w * 0.48f, h * 0.52f)
    )
    drawRect(
        color = accent,
        topLeft = Offset(cx - w * 0.24f, h * 0.56f),
        size = Size(w * 0.48f, h * 0.07f)
    )
}

private fun DrawScope.drawBrushPen(accent: Color) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f

    // Flexible pointed calligraphy brush tip
    val bristle = Path().apply {
        moveTo(cx, h * 0.04f)
        quadraticTo(cx + w * 0.16f, h * 0.20f, cx + w * 0.12f, h * 0.34f)
        lineTo(cx - w * 0.12f, h * 0.34f)
        quadraticTo(cx - w * 0.16f, h * 0.20f, cx, h * 0.04f)
        close()
    }
    drawPath(
        bristle,
        brush = Brush.verticalGradient(listOf(accent, Color(0xFF1F232B)))
    )
    val neck = Path().apply {
        moveTo(cx - w * 0.12f, h * 0.34f)
        lineTo(cx + w * 0.12f, h * 0.34f)
        lineTo(cx + w * 0.25f, h * 0.52f)
        lineTo(cx - w * 0.25f, h * 0.52f)
        close()
    }
    drawPath(neck, color = Color(0xFF1A1D24))
    drawRect(
        brush = Brush.horizontalGradient(listOf(Color(0xFF0E1014), Color(0xFF2E333D), Color(0xFF0A0B0E))),
        topLeft = Offset(cx - w * 0.25f, h * 0.52f),
        size = Size(w * 0.50f, h * 0.50f)
    )
}

private fun DrawScope.drawPencil(accent: Color) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f

    // Sharpened cone
    val wood = Path().apply {
        moveTo(cx, h * 0.06f)
        lineTo(cx + w * 0.24f, h * 0.44f)
        lineTo(cx - w * 0.24f, h * 0.44f)
        close()
    }
    drawPath(
        wood,
        brush = Brush.horizontalGradient(listOf(Color(0xFF2A2D34), Color(0xFF4B505B), Color(0xFF1F2229)))
    )
    val lead = Path().apply {
        moveTo(cx, h * 0.05f)
        lineTo(cx + w * 0.09f, h * 0.20f)
        lineTo(cx - w * 0.09f, h * 0.20f)
        close()
    }
    drawPath(lead, color = if (accent == Color(0xFF0F172A)) Color(0xFF111318) else accent)

    // Faceted hexagonal barrel
    drawRect(color = Color(0xFF14161B), topLeft = Offset(cx - w * 0.25f, h * 0.44f), size = Size(w * 0.50f, h * 0.58f))
    drawLine(color = Color(0xFF3E434F), start = Offset(cx - w * 0.08f, h * 0.44f), end = Offset(cx - w * 0.08f, h * 1.02f), strokeWidth = w * 0.04f)
    drawLine(color = Color(0xFF272B33), start = Offset(cx + w * 0.09f, h * 0.44f), end = Offset(cx + w * 0.09f, h * 1.02f), strokeWidth = w * 0.04f)
}

private fun DrawScope.drawHighlighter(accent: Color) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val tipCol = if (accent.alpha < 0.9f) accent.copy(alpha = 1f) else accent

    // Iconic angled flat chisel highlighter tip
    val tip = Path().apply {
        moveTo(cx - w * 0.16f, h * 0.14f)
        lineTo(cx + w * 0.16f, h * 0.05f)
        lineTo(cx + w * 0.16f, h * 0.28f)
        lineTo(cx - w * 0.16f, h * 0.28f)
        close()
    }
    drawPath(tip, color = tipCol)

    // Shoulder + body
    val shoulder = Path().apply {
        moveTo(cx - w * 0.18f, h * 0.28f)
        lineTo(cx + w * 0.18f, h * 0.28f)
        lineTo(cx + w * 0.30f, h * 0.46f)
        lineTo(cx - w * 0.30f, h * 0.46f)
        close()
    }
    drawPath(shoulder, color = Color(0xFF1A1D24))
    drawRect(
        brush = Brush.horizontalGradient(listOf(Color(0xFF0A0B0E), Color(0xFF2B3039), Color(0xFF07080A))),
        topLeft = Offset(cx - w * 0.30f, h * 0.46f),
        size = Size(w * 0.60f, h * 0.56f)
    )
    // Vibrant matching color band
    drawRect(
        color = tipCol,
        topLeft = Offset(cx - w * 0.30f, h * 0.60f),
        size = Size(w * 0.60f, h * 0.14f)
    )
}

private fun DrawScope.drawHatchedMarker(accent: Color) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f

    val tip = Path().apply {
        moveTo(cx, h * 0.05f)
        lineTo(cx + w * 0.26f, h * 0.42f)
        lineTo(cx - w * 0.26f, h * 0.42f)
        close()
    }
    drawPath(
        tip,
        brush = Brush.horizontalGradient(listOf(Color(0xFF3A3F4B), Color(0xFF6B7280), Color(0xFF252932)))
    )
    // Diagonal hatched ribs matching the reference marker
    for (i in 0..3) {
        val y0 = h * (0.18f + i * 0.07f)
        drawLine(
            color = Color(0xFF111318),
            start = Offset(cx - w * 0.18f, y0 + h * 0.07f),
            end = Offset(cx + w * 0.18f, y0 - h * 0.04f),
            strokeWidth = w * 0.048f,
            cap = StrokeCap.Round
        )
    }
    drawRect(
        brush = Brush.horizontalGradient(listOf(Color(0xFF0A0B0E), Color(0xFF2A2E38), Color(0xFF08090C))),
        topLeft = Offset(cx - w * 0.28f, h * 0.42f),
        size = Size(w * 0.56f, h * 0.60f)
    )
    drawRect(
        color = accent.copy(alpha = 0.85f),
        topLeft = Offset(cx - w * 0.28f, h * 0.52f),
        size = Size(w * 0.56f, h * 0.05f)
    )
}

private fun DrawScope.drawShapeStylus(accent: Color) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f

    // Geometric diamond drafting tip
    val diamond = Path().apply {
        moveTo(cx, h * 0.06f)
        lineTo(cx + w * 0.20f, h * 0.22f)
        lineTo(cx, h * 0.36f)
        lineTo(cx - w * 0.20f, h * 0.22f)
        close()
    }
    drawPath(diamond, color = accent.copy(alpha = 0.28f))
    drawPath(diamond, color = accent, style = Stroke(width = w * 0.055f))
    drawRect(
        brush = Brush.horizontalGradient(listOf(Color(0xFF12141A), Color(0xFF313641), Color(0xFF0A0B0E))),
        topLeft = Offset(cx - w * 0.22f, h * 0.36f),
        size = Size(w * 0.44f, h * 0.66f)
    )
}

private fun DrawScope.drawPinkEraser() {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f

    // Soft matte coral-pink eraser head
    drawRoundRect(
        brush = Brush.horizontalGradient(listOf(Color(0xFFF08A95), Color(0xFFFFC1C7), Color(0xFFE17A85))),
        topLeft = Offset(cx - w * 0.27f, h * 0.08f),
        size = Size(w * 0.54f, h * 0.38f),
        cornerRadius = CornerRadius(w * 0.14f, w * 0.14f)
    )
    // Graphite sleeve
    drawRect(
        brush = Brush.horizontalGradient(listOf(Color(0xFF101216), Color(0xFF333842), Color(0xFF0A0B0E))),
        topLeft = Offset(cx - w * 0.29f, h * 0.40f),
        size = Size(w * 0.58f, h * 0.62f)
    )
}

private fun DrawScope.drawLaserPointer() {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f

    // Glowing red dome emitter
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFE4E6), Color(0xFFFF3B30), Color(0xFF991B1B).copy(alpha = 0.0f)),
            center = Offset(cx, h * 0.16f),
            radius = w * 0.46f
        ),
        center = Offset(cx, h * 0.16f),
        radius = w * 0.46f
    )
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(Color(0xFFFF6B6B), Color(0xFFDC2626))),
        topLeft = Offset(cx - w * 0.25f, h * 0.12f),
        size = Size(w * 0.50f, h * 0.20f),
        cornerRadius = CornerRadius(w * 0.14f, w * 0.14f)
    )
    // Silver ring bezel
    drawRect(color = Color(0xFFE5E7EB), topLeft = Offset(cx - w * 0.28f, h * 0.30f), size = Size(w * 0.56f, h * 0.05f))
    // Sleek dark body
    drawRect(
        brush = Brush.horizontalGradient(listOf(Color(0xFF0A0B0E), Color(0xFF2B303A), Color(0xFF07080A))),
        topLeft = Offset(cx - w * 0.28f, h * 0.35f),
        size = Size(w * 0.56f, h * 0.67f)
    )
    // Crisp white power icon
    val powerCenter = Offset(cx, h * 0.64f)
    val pr = w * 0.11f
    drawArc(
        color = Color.White.copy(alpha = 0.88f),
        startAngle = -55f,
        sweepAngle = 290f,
        useCenter = false,
        topLeft = Offset(powerCenter.x - pr, powerCenter.y - pr),
        size = Size(pr * 2f, pr * 2f),
        style = Stroke(width = w * 0.042f, cap = StrokeCap.Round)
    )
    drawLine(
        color = Color.White.copy(alpha = 0.88f),
        start = Offset(cx, powerCenter.y - pr * 1.25f),
        end = Offset(cx, powerCenter.y - pr * 0.15f),
        strokeWidth = w * 0.042f,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawDraftingRuler(isSelected: Boolean) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val rx = cx - w * 0.32f
    val rw = w * 0.64f

    drawRoundRect(
        brush = Brush.horizontalGradient(
            listOf(Color(0xFF1A1D24), Color(0xFF2D333F), Color(0xFF171920))
        ),
        topLeft = Offset(rx, h * 0.08f),
        size = Size(rw, h * 0.94f),
        cornerRadius = CornerRadius(w * 0.06f, w * 0.06f)
    )
    if (isSelected) {
        drawRoundRect(
            color = Color(0xFF38BDF8),
            topLeft = Offset(rx, h * 0.08f),
            size = Size(rw, h * 0.94f),
            cornerRadius = CornerRadius(w * 0.06f, w * 0.06f),
            style = Stroke(width = w * 0.045f)
        )
    }
    // Crisp millimeter tick marks
    for (i in 0..8) {
        val ty = h * (0.16f + i * 0.095f)
        val tickLen = if (i % 2 == 0) rw * 0.42f else rw * 0.24f
        drawLine(
            color = Color.White.copy(alpha = 0.72f),
            start = Offset(rx + 2f, ty),
            end = Offset(rx + 2f + tickLen, ty),
            strokeWidth = w * 0.032f,
            cap = StrokeCap.Round
        )
    }
}
