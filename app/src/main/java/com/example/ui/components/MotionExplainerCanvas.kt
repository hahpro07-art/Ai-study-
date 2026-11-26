package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ai.MotionCallout
import com.example.data.ai.MotionScene
import com.example.data.ai.MotionVisualKind

private val MotionBackground = Color(0xFF071321)
private val MotionNavy = Color(0xFF0B1D31)
private val MotionOrange = Color(0xFFFF713D)
private val MotionYellow = Color(0xFFFFD34E)
private val MotionCyan = Color(0xFF43D5E8)
private val MotionGreen = Color(0xFF42D6A4)
private val MotionWhite = Color(0xFFF3F7FB)
private val MotionMuted = Color(0xFF9CB0C4)

@Composable
fun MotionExplainerCanvas(
    scenes: List<MotionScene>,
    narrationProgress: Float,
    fallbackTitle: String,
    fallbackCaption: String,
    modifier: Modifier = Modifier
) {
    val safeProgress = narrationProgress.coerceIn(0f, 1f)

    val safeScenes = remember(scenes, fallbackTitle, fallbackCaption) {
        if (scenes.isNotEmpty()) {
            scenes.sortedBy { it.startFraction }
        } else {
            listOf(
                MotionScene(
                    id = "fallback",
                    title = fallbackTitle,
                    caption = fallbackCaption,
                    narration = fallbackCaption,
                    visualKind = MotionVisualKind.GENERIC,
                    startFraction = 0f,
                    endFraction = 1f
                )
            )
        }
    }

    val activeIndex = safeScenes.indexOfLast {
        safeProgress >= it.startFraction
    }.coerceAtLeast(0).coerceAtMost(safeScenes.lastIndex)

    val scene = safeScenes[activeIndex]
    val span = (scene.endFraction - scene.startFraction).coerceAtLeast(0.01f)
    val localProgress = ((safeProgress - scene.startFraction) / span).coerceIn(0f, 1f)
    val reveal = (localProgress * 4f).coerceIn(0f, 1f)
    val scaleValue = 0.84f + (0.16f * reveal)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(18.dp))
            .background(MotionBackground)
    ) {
        val canvasHeight = maxHeight
        val canvasWidth = maxWidth

        Canvas(Modifier.fillMaxSize()) {
            drawRect(MotionBackground)

            // Deterministic low-cost star field. It does not allocate on every frame.
            for (i in 0 until 48) {
                val x = ((i * 73) % 997) / 997f * size.width
                val y = ((i * 139 + 37) % 991) / 991f * size.height
                val radius = if (i % 7 == 0) 1.8f else 0.9f
                val alpha = if (i % 5 == 0) 0.42f else 0.18f
                drawCircle(
                    color = MotionCyan.copy(alpha = alpha),
                    radius = radius,
                    center = androidx.compose.ui.geometry.Offset(x, y)
                )
            }

            // Soft central halo.
            drawCircle(
                color = MotionCyan.copy(alpha = 0.055f),
                radius = size.minDimension * 0.34f,
                center = androidx.compose.ui.geometry.Offset(
                    size.width * 0.5f,
                    size.height * 0.48f
                )
            )

            val center = androidx.compose.ui.geometry.Offset(
                size.width * 0.5f,
                size.height * 0.49f
            )
            scale(scaleValue, pivot = center) {
                drawScientificVisual(scene.visualKind, center, size.minDimension)
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                text = scene.title.ifBlank { fallbackTitle },
                color = MotionWhite,
                fontSize = 19.sp,
                lineHeight = 23.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2
            )

            if (scene.highlightText.isNotBlank()) {
                Surface(
                    color = MotionYellow.copy(alpha = 0.16f),
                    contentColor = MotionYellow,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = scene.highlightText,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 5.dp),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        scene.callouts.forEach { callout ->
            CalloutPill(
                callout = callout,
                maxWidth = canvasWidth,
                maxHeight = canvasHeight
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = scene.caption.ifBlank { fallbackCaption },
                color = MotionWhite,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 3
            )

            Spacer(Modifier.height(2.dp))

            Box(
                Modifier
                    .fillMaxWidth(0.42f)
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MotionWhite.copy(alpha = 0.14f))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(reveal.coerceIn(0.04f, 1f))
                        .height(3.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MotionCyan)
                )
            }
        }
    }
}

@Composable
private fun CalloutPill(
    callout: MotionCallout,
    maxWidth: androidx.compose.ui.unit.Dp,
    maxHeight: androidx.compose.ui.unit.Dp
) {
    val color = when (callout.color.uppercase()) {
        "CYAN" -> MotionCyan
        "GREEN" -> MotionGreen
        "CORAL" -> MotionOrange
        "WHITE" -> MotionWhite
        else -> MotionYellow
    }

    Surface(
        color = color.copy(alpha = 0.14f),
        contentColor = color,
        shape = RoundedCornerShape(50),
        modifier = Modifier
            .offset(
                x = maxWidth * callout.x,
                y = maxHeight * callout.y
            )
    ) {
        Text(
            text = callout.text,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

private fun DrawScope.drawScientificVisual(
    kind: MotionVisualKind,
    center: androidx.compose.ui.geometry.Offset,
    minDimension: Float
) {
    val r = minDimension * 0.16f
    val stroke = (minDimension * 0.009f).coerceAtLeast(2.5f)

    // Outer glow rings.
    drawCircle(
        color = MotionCyan.copy(alpha = 0.10f),
        radius = r * 1.65f,
        center = center,
        style = Stroke(width = stroke * 1.4f)
    )
    drawCircle(
        color = MotionCyan.copy(alpha = 0.06f),
        radius = r * 1.35f,
        center = center
    )

    when (kind) {
        MotionVisualKind.THYROID -> drawThyroid(center, r, stroke)
        MotionVisualKind.KIDNEY -> drawKidneys(center, r, stroke)
        MotionVisualKind.HEART -> drawHeart(center, r, stroke)
        MotionVisualKind.LUNGS -> drawLungs(center, r, stroke)
        MotionVisualKind.BRAIN -> drawBrain(center, r, stroke)
        MotionVisualKind.MOLECULE -> drawMolecule(center, r, stroke)
        MotionVisualKind.CELL -> drawCell(center, r, stroke)
        MotionVisualKind.GENERIC -> drawGeneric(center, r, stroke)
    }
}

private fun DrawScope.drawThyroid(
    c: androidx.compose.ui.geometry.Offset,
    r: Float,
    stroke: Float
) {
    // Stylized two-lobed thyroid gland, matching the visual language of the reference reel.
    drawOval(
        color = MotionOrange,
        topLeft = androidx.compose.ui.geometry.Offset(c.x - r * 0.92f, c.y - r * 0.72f),
        size = androidx.compose.ui.geometry.Size(r * 0.88f, r * 1.42f)
    )
    drawOval(
        color = MotionOrange,
        topLeft = androidx.compose.ui.geometry.Offset(c.x + r * 0.04f, c.y - r * 0.72f),
        size = androidx.compose.ui.geometry.Size(r * 0.88f, r * 1.42f)
    )
    drawRoundRect(
        color = MotionOrange,
        topLeft = androidx.compose.ui.geometry.Offset(c.x - r * 0.20f, c.y - r * 0.16f),
        size = androidx.compose.ui.geometry.Size(r * 0.40f, r * 0.34f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(r * 0.12f)
    )
    drawLine(
        color = MotionYellow.copy(alpha = 0.9f),
        start = androidx.compose.ui.geometry.Offset(c.x, c.y - r * 0.98f),
        end = androidx.compose.ui.geometry.Offset(c.x, c.y + r * 0.95f),
        strokeWidth = stroke
    )
}

private fun DrawScope.drawKidneys(
    c: androidx.compose.ui.geometry.Offset,
    r: Float,
    stroke: Float
) {
    val left = Path().apply {
        moveTo(c.x - r * 0.18f, c.y - r * 0.75f)
        cubicTo(c.x - r * 1.12f, c.y - r * 0.95f, c.x - r * 1.08f, c.y + r * 0.70f, c.x - r * 0.18f, c.y + r * 0.70f)
        cubicTo(c.x + r * 0.18f, c.y + r * 0.38f, c.x + r * 0.04f, c.y - r * 0.38f, c.x - r * 0.18f, c.y - r * 0.75f)
        close()
    }
    val right = Path().apply {
        moveTo(c.x + r * 0.18f, c.y - r * 0.75f)
        cubicTo(c.x + r * 1.12f, c.y - r * 0.95f, c.x + r * 1.08f, c.y + r * 0.70f, c.x + r * 0.18f, c.y + r * 0.70f)
        cubicTo(c.x - r * 0.18f, c.y + r * 0.38f, c.x - r * 0.04f, c.y - r * 0.38f, c.x + r * 0.18f, c.y - r * 0.75f)
        close()
    }
    drawPath(left, MotionOrange)
    drawPath(right, MotionOrange)
    drawLine(MotionCyan, androidx.compose.ui.geometry.Offset(c.x - r * 0.10f, c.y + r * 0.42f), androidx.compose.ui.geometry.Offset(c.x - r * 0.10f, c.y + r * 1.18f), strokeWidth = stroke)
    drawLine(MotionCyan, androidx.compose.ui.geometry.Offset(c.x + r * 0.10f, c.y + r * 0.42f), androidx.compose.ui.geometry.Offset(c.x + r * 0.10f, c.y + r * 1.18f), strokeWidth = stroke)
}

private fun DrawScope.drawHeart(
    c: androidx.compose.ui.geometry.Offset,
    r: Float,
    stroke: Float
) {
    val p = Path().apply {
        moveTo(c.x, c.y + r * 0.82f)
        cubicTo(c.x - r * 1.55f, c.y - r * 0.10f, c.x - r * 1.02f, c.y - r * 1.18f, c.x, c.y - r * 0.48f)
        cubicTo(c.x + r * 1.02f, c.y - r * 1.18f, c.x + r * 1.55f, c.y - r * 0.10f, c.x, c.y + r * 0.82f)
        close()
    }
    drawPath(p, MotionOrange)
    drawLine(MotionYellow, androidx.compose.ui.geometry.Offset(c.x, c.y - r * 0.42f), androidx.compose.ui.geometry.Offset(c.x + r * 0.30f, c.y + r * 0.10f), strokeWidth = stroke * 1.5f)
}

private fun DrawScope.drawLungs(
    c: androidx.compose.ui.geometry.Offset,
    r: Float,
    stroke: Float
) {
    drawLine(MotionWhite, androidx.compose.ui.geometry.Offset(c.x, c.y - r * 1.05f), androidx.compose.ui.geometry.Offset(c.x, c.y - r * 0.05f), strokeWidth = stroke * 2f)
    drawLine(MotionWhite, androidx.compose.ui.geometry.Offset(c.x, c.y - r * 0.15f), androidx.compose.ui.geometry.Offset(c.x - r * 0.45f, c.y + r * 0.10f), strokeWidth = stroke * 1.5f)
    drawLine(MotionWhite, androidx.compose.ui.geometry.Offset(c.x, c.y - r * 0.15f), androidx.compose.ui.geometry.Offset(c.x + r * 0.45f, c.y + r * 0.10f), strokeWidth = stroke * 1.5f)
    drawOval(MotionOrange, androidx.compose.ui.geometry.Offset(c.x - r * 1.05f, c.y - r * 0.10f), androidx.compose.ui.geometry.Size(r * 0.92f, r * 1.42f))
    drawOval(MotionOrange, androidx.compose.ui.geometry.Offset(c.x + r * 0.13f, c.y - r * 0.10f), androidx.compose.ui.geometry.Size(r * 0.92f, r * 1.42f))
}

private fun DrawScope.drawBrain(
    c: androidx.compose.ui.geometry.Offset,
    r: Float,
    stroke: Float
) {
    drawCircle(MotionOrange, r * 0.70f, androidx.compose.ui.geometry.Offset(c.x - r * 0.40f, c.y - r * 0.12f))
    drawCircle(MotionOrange, r * 0.70f, androidx.compose.ui.geometry.Offset(c.x + r * 0.40f, c.y - r * 0.12f))
    drawLine(MotionYellow, androidx.compose.ui.geometry.Offset(c.x, c.y - r * 0.75f), androidx.compose.ui.geometry.Offset(c.x, c.y + r * 0.55f), strokeWidth = stroke)
    drawCircle(MotionCyan, r * 0.11f, androidx.compose.ui.geometry.Offset(c.x - r * 0.62f, c.y - r * 0.48f))
    drawCircle(MotionCyan, r * 0.11f, androidx.compose.ui.geometry.Offset(c.x + r * 0.62f, c.y + r * 0.22f))
}

private fun DrawScope.drawMolecule(
    c: androidx.compose.ui.geometry.Offset,
    r: Float,
    stroke: Float
) {
    val points = listOf(
        androidx.compose.ui.geometry.Offset(c.x, c.y - r * 0.78f),
        androidx.compose.ui.geometry.Offset(c.x - r * 0.72f, c.y + r * 0.45f),
        androidx.compose.ui.geometry.Offset(c.x + r * 0.72f, c.y + r * 0.45f)
    )
    drawLine(MotionCyan, points[0], points[1], strokeWidth = stroke * 2f)
    drawLine(MotionCyan, points[0], points[2], strokeWidth = stroke * 2f)
    drawLine(MotionCyan, points[1], points[2], strokeWidth = stroke * 2f)
    points.forEachIndexed { index, point ->
        drawCircle(if (index == 0) MotionOrange else MotionYellow, r * 0.28f, point)
    }
}

private fun DrawScope.drawCell(
    c: androidx.compose.ui.geometry.Offset,
    r: Float,
    stroke: Float
) {
    drawCircle(MotionOrange.copy(alpha = 0.88f), r, c)
    drawCircle(MotionYellow, r * 0.29f, androidx.compose.ui.geometry.Offset(c.x + r * 0.12f, c.y - r * 0.08f))
    drawCircle(MotionCyan.copy(alpha = 0.9f), r * 0.10f, androidx.compose.ui.geometry.Offset(c.x - r * 0.48f, c.y + r * 0.35f))
    drawCircle(MotionCyan.copy(alpha = 0.9f), r * 0.08f, androidx.compose.ui.geometry.Offset(c.x + r * 0.52f, c.y + r * 0.35f))
    drawCircle(MotionWhite.copy(alpha = 0.8f), r, c, style = Stroke(width = stroke))
}

private fun DrawScope.drawGeneric(
    c: androidx.compose.ui.geometry.Offset,
    r: Float,
    stroke: Float
) {
    drawCircle(MotionOrange, r * 0.66f, c)
    drawCircle(MotionYellow, r * 0.25f, c)
    drawCircle(MotionCyan.copy(alpha = 0.8f), r * 0.96f, c, style = Stroke(width = stroke))
    drawLine(MotionCyan, androidx.compose.ui.geometry.Offset(c.x - r * 1.15f, c.y), androidx.compose.ui.geometry.Offset(c.x + r * 1.15f, c.y), strokeWidth = stroke)
    drawLine(MotionCyan, androidx.compose.ui.geometry.Offset(c.x, c.y - r * 1.15f), androidx.compose.ui.geometry.Offset(c.x, c.y + r * 1.15f), strokeWidth = stroke)
}
