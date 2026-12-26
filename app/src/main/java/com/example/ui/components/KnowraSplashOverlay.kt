package com.example.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

@Composable
fun KnowraSplashOverlay(visible: Boolean, modifier: Modifier = Modifier) {
    AnimatedVisibility(visible, modifier, enter = fadeIn(), exit = fadeOut(tween(280))) {
        val motion = rememberInfiniteTransition(label = "logo")
        val phase by motion.animateFloat(
            0f, 1f, infiniteRepeatable(tween(1650, easing = LinearEasing)), label = "page"
        )
        Box(
            Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFF143950), Color(0xFF081323))))
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.size(126.dp)) {
                val mint = Color(0xFF68EAD3)
                rotate(phase * 360f) {
                    drawArc(Brush.sweepGradient(listOf(Color.Transparent, mint)), 0f, 352f,
                        false, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                }
            }
            val context = androidx.compose.ui.platform.LocalContext.current
            val logo = remember(context) {
                val icon = context.packageManager.getApplicationIcon(context.applicationInfo)
                android.graphics.Bitmap.createBitmap(384, 384, android.graphics.Bitmap.Config.ARGB_8888).also {
                    icon.setBounds(0, 0, 384, 384)
                    icon.draw(android.graphics.Canvas(it))
                }.asImageBitmap()
            }
            androidx.compose.foundation.Image(logo, null, Modifier.size(100.dp)
                .clip(androidx.compose.foundation.shape.CircleShape))
        }
    }
}
