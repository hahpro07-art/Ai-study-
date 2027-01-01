package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSurfaces
import com.example.ui.theme.scholarColors

internal val readerSurface: Color
    @Composable get() = if (MaterialTheme.scholarColors.isDark) ScholarSurfaces.overlay else Color.White

@Composable
internal fun Modifier.readerEntrance(key: Any?): Modifier {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lowRam = remember(context) {
        context.getSystemService(android.app.ActivityManager::class.java)?.isLowRamDevice == true
    }
    if (lowRam || (android.os.Build.VERSION.SDK_INT >= 26 && !android.animation.ValueAnimator.areAnimatorsEnabled())) return this
    val phase = remember(key) { Animatable(0f) }
    LaunchedEffect(phase) { phase.animateTo(1f, tween(190)) }
    return graphicsLayer {
        val remaining = 1f - phase.value
        // Keep layers opaque at their final scale so text and ink stay sharp.
        translationY = remaining * 6.dp.toPx()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DockAction(icon: ImageVector, label: String, modifier: Modifier = Modifier,
                        active: Boolean = false, onClick: () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState()
    ) {
        IconButton(onClick = onClick, modifier = modifier.size(ScholarSizes.compactButtonHeight)) {
            Box(Modifier.size(32.dp).background(
                if (active) MaterialTheme.colorScheme.primaryContainer
                else Color.Transparent, CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(icon, label, Modifier.size(ScholarSizes.iconSm), tint = if (active) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KnowraSlider(
    value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0, onValueChangeFinished: (() -> Unit)? = null
) {
    val accent = MaterialTheme.colorScheme.primary.copy(alpha = if (enabled) 1f else .38f)
    Slider(value = value, onValueChange = onValueChange, modifier = modifier, enabled = enabled,
        valueRange = valueRange, steps = steps, onValueChangeFinished = onValueChangeFinished,
        thumb = {
            Box(Modifier.size(24.dp).background(ScholarSurfaces.content, CircleShape)
                .border(2.dp, accent, CircleShape))
        },
        track = { state ->
            val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(.0001f)
            val fraction = ((state.value - valueRange.start) / span).coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(ScholarSpacing.xs).clip(CircleShape).background(accent.copy(alpha = .14f))) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(accent, CircleShape))
            }
        })
}
