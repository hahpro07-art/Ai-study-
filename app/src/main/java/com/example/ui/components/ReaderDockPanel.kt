package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSurfaces
import com.example.ui.theme.ScholarElevation
import androidx.compose.foundation.BorderStroke

internal class DockAnchor {
    var bounds by mutableStateOf(Rect.Zero)
}
internal val LocalDockAnchor = staticCompositionLocalOf<DockAnchor?> { null }

@Composable
internal fun DockPopup(close: () -> Unit, right: Boolean = false, pinned: Boolean = false, content: @Composable () -> Unit) {
    val bar = LocalDockAnchor.current?.bounds ?: Rect.Zero
    val gap = with(androidx.compose.ui.platform.LocalDensity.current) { ScholarSpacing.xs.roundToPx() }
    val position = remember(bar, right, gap) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize,
                layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
                val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)
                val x = if (right) maxX else if (bar.isEmpty) maxX / 2 else bar.center.x.toInt() - popupContentSize.width / 2
                val y = if (bar.isEmpty) maxY else if (bar.top > windowSize.height - bar.bottom)
                    bar.top.toInt() - popupContentSize.height - gap else bar.bottom.toInt() + gap
                return IntOffset(x.coerceIn(0, maxX), y.coerceIn(0, maxY))
            }
        }
    }
    Popup(popupPositionProvider = position, onDismissRequest = close,
        properties = PopupProperties(focusable = !pinned, dismissOnClickOutside = !pinned), content = content)
}

@Composable
internal fun DockPanel(onDismissRequest: () -> Unit, pinned: Boolean = false, maxWidth: Dp = ScholarSizes.maxUtilityWidth, title: @Composable () -> Unit,
    text: @Composable () -> Unit, confirmButton: @Composable () -> Unit,
    dismissButton: @Composable () -> Unit = {}) {
    DockPopup(onDismissRequest, pinned = pinned) {
        Surface(Modifier.padding(ScholarSpacing.xs).widthIn(max = maxWidth).fillMaxWidth()
            .heightIn(max = (LocalConfiguration.current.screenHeightDp * .72f).dp),
            shape = MaterialTheme.shapes.large, color = ScholarSurfaces.overlay, shadowElevation = ScholarElevation.floating, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
            Column(Modifier.padding(ScholarSpacing.md), verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md)) {
                ProvideTextStyle(MaterialTheme.typography.titleLarge, title)
                Box(Modifier.weight(1f, fill = false)) { text() }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    dismissButton()
                    confirmButton()
                }
            }
        }
    }
}
