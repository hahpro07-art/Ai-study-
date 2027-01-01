package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*

internal class DockAnchor {
    var bounds by mutableStateOf(Rect.Zero)
}
internal val LocalDockAnchor = staticCompositionLocalOf<DockAnchor?> { null }

@Composable
internal fun DockPopup(close: () -> Unit, right: Boolean = false, content: @Composable () -> Unit) {
    val bar = LocalDockAnchor.current?.bounds ?: Rect.Zero
    val position = remember(bar, right) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize,
                layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
                val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)
                val x = if (right) maxX else if (bar.isEmpty) maxX / 2 else bar.center.x.toInt() - popupContentSize.width / 2
                val y = if (bar.isEmpty) maxY else if (bar.top > windowSize.height - bar.bottom)
                    bar.top.toInt() - popupContentSize.height - 8 else bar.bottom.toInt() + 8
                return IntOffset(x.coerceIn(0, maxX), y.coerceIn(0, maxY))
            }
        }
    }
    Popup(popupPositionProvider = position, onDismissRequest = close,
        properties = PopupProperties(focusable = true), content = content)
}

@Composable
internal fun DockPanel(onDismissRequest: () -> Unit, title: @Composable () -> Unit,
    text: @Composable () -> Unit, confirmButton: @Composable () -> Unit,
    dismissButton: @Composable () -> Unit = {}) {
    DockPopup(onDismissRequest) {
        Surface(Modifier.padding(6.dp).widthIn(max = 540.dp).fillMaxWidth()
            .heightIn(max = (LocalConfiguration.current.screenHeightDp * .72f).dp),
            shape = MaterialTheme.shapes.extraLarge, shadowElevation = 7.dp) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ProvideTextStyle(MaterialTheme.typography.titleMedium, title)
                Box(Modifier.weight(1f, fill = false)) { text() }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    dismissButton()
                    confirmButton()
                }
            }
        }
    }
}
