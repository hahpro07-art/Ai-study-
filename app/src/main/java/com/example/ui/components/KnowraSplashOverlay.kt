package com.example.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

@Composable
fun KnowraSplashOverlay(visible: Boolean, modifier: Modifier = Modifier) {
    AnimatedVisibility(visible, modifier, enter = fadeIn(), exit = fadeOut(tween(280))) {
        val motion = rememberInfiniteTransition(label = "book")
        val phase by motion.animateFloat(
            0f, 1f, infiniteRepeatable(tween(1650, easing = LinearEasing)), label = "page"
        )
        Box(
            Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF143950), Color(0xFF081323))))
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.size(126.dp)) {
                val w = size.width
                val mint = Color(0xFF68EAD3)
                rotate(phase * 360f) {
                    drawArc(Brush.sweepGradient(listOf(Color.Transparent, mint)), 0f, 352f,
                        false, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                }
                fun leaf(side: Float, color: Color) {
                    val x = w * (0.5f + 0.28f * side)
                    val mid = (x + center.x) / 2f
                    val path = Path().apply {
                        moveTo(center.x, w * 0.41f)
                        quadraticBezierTo(mid, w * 0.31f, x, w * 0.34f)
                        lineTo(x, w * 0.64f)
                        quadraticBezierTo(mid, w * 0.61f, center.x, w * 0.71f)
                        close()
                    }
                    drawPath(path, color)
                }
                leaf(-1f, Color(0xFF5092CC))
                leaf(1f, Color(0xFF2AB4B9))
                leaf(kotlin.math.cos(phase * Math.PI).toFloat(), Color(0xFFD7FFFA))
                drawLine(mint, Offset(center.x, w * 0.41f), Offset(center.x, w * 0.71f), 1.dp.toPx())
            }
        }
    }
}
