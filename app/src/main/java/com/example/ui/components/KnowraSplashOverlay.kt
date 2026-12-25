package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Centered KNOWRA startup splash screen gated strictly on real async readiness
 * (DataStore preferences + Room DB instance warm-up + language runtime sync).
 * Uses zero arbitrary fixed delays and never preloads large PDF binaries into RAM.
 */
@Composable
fun KnowraSplashOverlay(
    visible: Boolean,
    isArabic: Boolean,
    statusLabel: String = "",
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        val bgBrush = Brush.verticalGradient(
            colors = listOf(
                Color(0xFF0A1628),
                Color(0xFF0F213B),
                Color(0xFF0A1628)
            )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgBrush)
                .testTag("knowra_splash_overlay"),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Crisp vector KNOWRA academic emblem (no raster blur)
                Canvas(modifier = Modifier.size(88.dp)) {
                    val w = size.width
                    val h = size.height
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFF1D4ED8), Color(0xFF0EA5E9))
                        ),
                        topLeft = Offset(w * 0.08f, h * 0.08f),
                        size = Size(w * 0.84f, h * 0.84f),
                        cornerRadius = CornerRadius(w * 0.24f, w * 0.24f)
                    )
                    // Minimal open-book + rising-spark vector mark
                    val leftPage = Path().apply {
                        moveTo(w * 0.50f, h * 0.34f)
                        quadraticTo(w * 0.38f, h * 0.28f, w * 0.26f, h * 0.35f)
                        lineTo(w * 0.26f, h * 0.68f)
                        quadraticTo(w * 0.38f, h * 0.61f, w * 0.50f, h * 0.68f)
                        close()
                    }
                    val rightPage = Path().apply {
                        moveTo(w * 0.50f, h * 0.34f)
                        quadraticTo(w * 0.62f, h * 0.28f, w * 0.74f, h * 0.35f)
                        lineTo(w * 0.74f, h * 0.68f)
                        quadraticTo(w * 0.62f, h * 0.61f, w * 0.50f, h * 0.68f)
                        close()
                    }
                    drawPath(leftPage, color = Color.White.copy(alpha = 0.94f))
                    drawPath(rightPage, color = Color.White.copy(alpha = 0.84f))
                    drawLine(
                        color = Color(0xFF0EA5E9),
                        start = Offset(w * 0.50f, h * 0.34f),
                        end = Offset(w * 0.50f, h * 0.68f),
                        strokeWidth = w * 0.025f,
                        cap = StrokeCap.Round
                    )
                    drawCircle(
                        color = Color(0xFF93C5FD),
                        radius = w * 0.45f,
                        style = Stroke(width = w * 0.014f)
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = "KNOWRA",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 5.sp,
                    color = Color.White
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = if (isArabic) "منصة التعلّم الأكاديمي الذكي" else "Intelligent Academic Learning",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF94A3B8)
                )

                Spacer(modifier = Modifier.height(24.dp))

                LinearProgressIndicator(
                    color = Color(0xFF38BDF8),
                    trackColor = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier
                        .width(136.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp))
                )

                if (statusLabel.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF94A3B8).copy(alpha = 0.88f)
                    )
                }
            }
        }
    }
}
