package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.studioHairlineBorder

/**
 * Centered KNOWRA startup splash screen gated strictly on real async readiness
 * (DataStore preferences + Room DB instance warm-up + verified file-to-subject bindings).
 * Displays the official brand emblem cleanly without synthetic drawings or fixed fake delays.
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
                Color(0xFF060C18),
                Color(0xFF0D1B32),
                Color(0xFF060C18)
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
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = Color(0xFF010611),
                    border = studioHairlineBorder(0.7f),
                    shadowElevation = 12.dp,
                    modifier = Modifier.size(104.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_knowra_logo),
                        contentDescription = "KNOWRA",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                            .testTag("knowra_splash_logo")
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
