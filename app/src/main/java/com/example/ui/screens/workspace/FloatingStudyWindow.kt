package com.example.ui.screens.workspace

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.uiLabel

/** All dimensions are density-independent, measured in physical screen coordinates. */
internal data class StudyWindowBounds(val x: Float, val y: Float, val width: Float, val height: Float)

internal enum class StudyDockEdge { LEFT, RIGHT, TOP, BOTTOM }

internal data class StudyDockLayout(
    val reader: StudyWindowBounds, val assistant: StudyWindowBounds, val divider: StudyWindowBounds
)

internal object StudyWindowGeometry {
    const val DIVIDER = 8f

    fun closestEdge(b: StudyWindowBounds, vw: Float, vh: Float): StudyDockEdge {
        val horizontal = if (b.x + b.width / 2 < vw / 2) StudyDockEdge.LEFT else StudyDockEdge.RIGHT
        val vertical = if (b.y + b.height / 2 < vh / 2) StudyDockEdge.TOP else StudyDockEdge.BOTTOM
        if (vw < 480f && vh >= 420f) return vertical
        if (vh < 420f && vw >= 480f) return horizontal
        val horizontalDistance = minOf(b.x, vw - b.x - b.width) / vw
        val verticalDistance = minOf(b.y, vh - b.y - b.height) / vh
        return if (horizontalDistance <= verticalDistance) horizontal else vertical
    }

    fun dock(vw: Float, vh: Float, edge: StudyDockEdge, fraction: Float): StudyDockLayout {
        val side = edge == StudyDockEdge.LEFT || edge == StudyDockEdge.RIGHT
        val span = if (side) vw else vh
        val available = (span - DIVIDER).coerceAtLeast(2f)
        val minReader = minOf(160f, available * .40f)
        val maxAssistant = available - minReader
        val minAssistant = minOf(if (side) MIN_WIDTH else MIN_HEIGHT, maxAssistant, available * .60f)
        val size = (span * fraction).coerceIn(minAssistant, maxAssistant)
        val rest = available - size
        return when (edge) {
            StudyDockEdge.LEFT -> StudyDockLayout(
                StudyWindowBounds(size + DIVIDER, 0f, rest, vh), StudyWindowBounds(0f, 0f, size, vh),
                StudyWindowBounds(size, 0f, DIVIDER, vh))
            StudyDockEdge.RIGHT -> StudyDockLayout(
                StudyWindowBounds(0f, 0f, rest, vh), StudyWindowBounds(rest + DIVIDER, 0f, size, vh),
                StudyWindowBounds(rest, 0f, DIVIDER, vh))
            StudyDockEdge.TOP -> StudyDockLayout(
                StudyWindowBounds(0f, size + DIVIDER, vw, rest), StudyWindowBounds(0f, 0f, vw, size),
                StudyWindowBounds(0f, size, vw, DIVIDER))
            StudyDockEdge.BOTTOM -> StudyDockLayout(
                StudyWindowBounds(0f, 0f, vw, rest), StudyWindowBounds(0f, rest + DIVIDER, vw, size),
                StudyWindowBounds(0f, rest, vw, DIVIDER))
        }
    }

    const val MARGIN = 8f
    const val MIN_WIDTH = 296f
    const val MIN_HEIGHT = 260f
    const val BUBBLE = 52f

    fun fit(viewWidth: Float, viewHeight: Float, widthFraction: Float, heightFraction: Float,
            xFraction: Float, yFraction: Float, expanded: Boolean,
            minimized: Boolean): StudyWindowBounds {
        val maxWidth = (viewWidth - 2 * MARGIN).coerceAtLeast(1f)
        val maxHeight = (viewHeight - 2 * MARGIN).coerceAtLeast(1f)
        val width = when {
            minimized -> BUBBLE.coerceAtMost(maxWidth)
            expanded -> maxWidth
            else -> (widthFraction * maxWidth).coerceIn(MIN_WIDTH.coerceAtMost(maxWidth), maxWidth)
        }
        val height = when {
            minimized -> BUBBLE.coerceAtMost(maxHeight)
            expanded -> maxHeight
            else -> (heightFraction * maxHeight).coerceIn(MIN_HEIGHT.coerceAtMost(maxHeight), maxHeight)
        }
        val x = MARGIN + (maxWidth - width) * xFraction.coerceIn(0f, 1f)
        val y = MARGIN + (maxHeight - height) * (if (expanded && !minimized) 0f else yFraction.coerceIn(0f, 1f))
        return StudyWindowBounds(x, y, width, height)
    }

    fun positionFraction(position: Float, viewport: Float, size: Float): Float {
        val travel = viewport - 2 * MARGIN - size
        return if (travel <= 0f) 0f else ((position - MARGIN) / travel).coerceIn(0f, 1f)
    }

    fun resized(bounds: StudyWindowBounds, dx: Float, dy: Float, fromLeft: Boolean,
                viewWidth: Float, viewHeight: Float): StudyWindowBounds {
        val maxWidth = (if (fromLeft) bounds.x + bounds.width - MARGIN else viewWidth - MARGIN - bounds.x).coerceAtLeast(1f)
        val maxHeight = (viewHeight - MARGIN - bounds.y).coerceAtLeast(1f)
        val width = (bounds.width + if (fromLeft) -dx else dx).coerceIn(MIN_WIDTH.coerceAtMost(maxWidth), maxWidth)
        val height = (bounds.height + dy).coerceIn(MIN_HEIGHT.coerceAtMost(maxHeight), maxHeight)
        return bounds.copy(x = if (fromLeft) bounds.x + bounds.width - width else bounds.x, width = width, height = height)
    }
}

/**
 * The reader is always composed underneath this non-modal window. Only its grip and resize
 * handles consume drag gestures, so reading/inking outside the actual window is unaffected.
 */
@Composable
internal fun FloatingStudyWindow(
    language: AppLanguage,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    activeTab: WorkspaceDestination,
    onTabChange: (WorkspaceDestination) -> Unit,
    modifier: Modifier = Modifier,
    readerContent: @Composable (Modifier) -> Unit = {},
    onReaderResizing: (Boolean) -> Unit = {},
    content: @Composable (WorkspaceDestination, Modifier) -> Unit
) {
    val ar = language == AppLanguage.AR
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val stateHolder = rememberSaveableStateHolder()
    var x by rememberSaveable { mutableFloatStateOf(if (rtl) 0f else 1f) }
    var y by rememberSaveable { mutableFloatStateOf(0.14f) }
    var bubbleX by rememberSaveable { mutableFloatStateOf(if (rtl) 0f else 1f) }
    var bubbleY by rememberSaveable { mutableFloatStateOf(0.35f) }
    var width by rememberSaveable { mutableFloatStateOf(0.44f) }
    var height by rememberSaveable { mutableFloatStateOf(0.82f) }
    var pinned by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var dockEdge by rememberSaveable { mutableStateOf(StudyDockEdge.RIGHT) }
    var dockFraction by rememberSaveable { mutableFloatStateOf(.44f) }
    val density = LocalDensity.current
    val openLabel = if (ar) "أدوات الدراسة" else uiLabel("Study Tools", language)
    val pinLabel = if (ar) "تقسيم مساحة الدراسة" else uiLabel("Split Screen", language)
    val minimizeLabel = if (ar) "تصغير" else uiLabel("Minimize", language)
    val expandLabel = if (ar) "تكبير" else uiLabel("Expand", language)
    val restoreLabel = if (ar) "استعادة" else uiLabel("Restore", language)

    BoxWithConstraints(modifier = modifier.fillMaxSize(), contentAlignment = AbsoluteAlignment.TopLeft) {
        val vw = maxWidth.value
        val vh = maxHeight.value
        if (vw <= 16f || vh <= 16f) return@BoxWithConstraints
        val availableWidth = vw - 2 * StudyWindowGeometry.MARGIN
        val availableHeight = vh - 2 * StudyWindowGeometry.MARGIN
        val floatingBounds = StudyWindowGeometry.fit(vw, vh, width, height,
            if (open) x else bubbleX, if (open) y else bubbleY, expanded, !open)
        val effectiveEdge = if (vw < 480f && vh >= 420f && dockEdge in listOf(StudyDockEdge.LEFT, StudyDockEdge.RIGHT)) {
            if (y < .5f) StudyDockEdge.TOP else StudyDockEdge.BOTTOM
        } else if (vh < 420f && vw >= 480f && dockEdge in listOf(StudyDockEdge.TOP, StudyDockEdge.BOTTOM)) {
            if (x < .5f) StudyDockEdge.LEFT else StudyDockEdge.RIGHT
        } else dockEdge
        val split = if (open && pinned && !expanded) StudyWindowGeometry.dock(vw, vh, effectiveEdge, dockFraction) else null
        val bounds = split?.assistant ?: floatingBounds
        fun positionModifier(b: StudyWindowBounds) = Modifier
            .absoluteOffset { IntOffset(with(density) { b.x.dp.roundToPx() }, with(density) { b.y.dp.roundToPx() }) }
            .size(b.width.dp, b.height.dp)
        // One mounted reader, remeasured in its own rectangle only while docked.
        val readerBounds = split?.reader ?: StudyWindowBounds(0f, 0f, vw, vh)
        Box(positionModifier(readerBounds).testTag("study_reader_region")) {
            readerContent(Modifier.fillMaxSize())
        }
        if (split != null) {
            val latestResizeCallback by rememberUpdatedState(onReaderResizing)
            val side = effectiveEdge == StudyDockEdge.LEFT || effectiveEdge == StudyDockEdge.RIGHT
            val direction = if (effectiveEdge == StudyDockEdge.LEFT || effectiveEdge == StudyDockEdge.TOP) 1f else -1f
            Box(positionModifier(split.divider)
                .background(MaterialTheme.colorScheme.outlineVariant)
                .testTag("study_window_split_divider")
                .pointerInput(effectiveEdge, vw, vh, density) {
                    try {
                        detectDragGestures(onDragStart = { latestResizeCallback(true) },
                            onDragEnd = { latestResizeCallback(false) },
                            onDragCancel = { latestResizeCallback(false) }) { change, delta ->
                            change.consume()
                            val span = if (side) vw else vh
                            val dp = with(density) { (if (side) delta.x else delta.y).toDp().value }
                            val next = StudyWindowGeometry.dock(vw, vh, effectiveEdge, dockFraction + direction * dp / span)
                            dockFraction = (if (side) next.assistant.width else next.assistant.height) / span
                        }
                    } finally { latestResizeCallback(false) }
                }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(if (side) 3.dp else 36.dp, if (side) 36.dp else 3.dp)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))
            }
        }
        val currentBounds by rememberUpdatedState(bounds)
        val dragModifier = Modifier.pointerInput(open, pinned, expanded, vw, vh, density) {
            var dragBounds = currentBounds
            detectDragGestures(
                onDragStart = { dragBounds = currentBounds },
                onDragEnd = {
                    if (!open) bubbleX = if (bubbleX < 0.5f) 0f else 1f
                }
            ) { change, delta ->
                if (!open || !pinned && !expanded) {
                    change.consume()
                    val b = dragBounds
                    val dx = with(density) { delta.x.toDp().value }
                    val dy = with(density) { delta.y.toDp().value }
                    val nx = StudyWindowGeometry.positionFraction(b.x + dx, vw, b.width)
                    val ny = StudyWindowGeometry.positionFraction(b.y + dy, vh, b.height)
                    dragBounds = b.copy(
                        x = StudyWindowGeometry.MARGIN + (availableWidth - b.width) * nx,
                        y = StudyWindowGeometry.MARGIN + (availableHeight - b.height) * ny
                    )
                    if (open) { x = nx; y = ny } else { bubbleX = nx; bubbleY = ny }
                }
            }
        }
        val windowModifier = positionModifier(bounds)

        if (!open) {
            Surface(
                onClick = { onOpenChange(true) },
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = CircleShape,
                shadowElevation = 5.dp,
                modifier = windowModifier.then(dragModifier).testTag("study_window_restore")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = openLabel, modifier = Modifier.size(25.dp))
                }
            }
        } else {
            Surface(
                modifier = windowModifier.testTag("floating_study_window"),
                shape = RoundedCornerShape(if (split != null) 0.dp else 20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = if (split != null) 0.dp else 12.dp,
            ) {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().height(44.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Fixed physical drag handle, independent from body scroll and stylus.
                        Box(
                            Modifier.weight(1f).fillMaxHeight().then(dragModifier)
                                .testTag("study_window_drag"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(Modifier.width(42.dp).height(4.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f), CircleShape))
                        }
                        stateHolder.SaveableStateProvider("study_timer") { StudyWindowTimer(language) }
                        IconToggleButton(checked = pinned, onCheckedChange = { checked ->
                            if (checked) {
                                val proposed = StudyWindowGeometry.fit(vw, vh, width, height, x, y, false, false)
                                dockEdge = StudyWindowGeometry.closestEdge(proposed, vw, vh)
                                dockFraction = if (dockEdge == StudyDockEdge.LEFT || dockEdge == StudyDockEdge.RIGHT)
                                    proposed.width / vw else proposed.height / vh
                                expanded = false
                            }
                            pinned = checked
                        }, modifier = Modifier.size(42.dp).testTag("study_window_pin")) {
                            Icon(Icons.Rounded.PushPin, contentDescription = pinLabel,
                                tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp))
                        }
                        IconButton(onClick = { expanded = !expanded }, modifier = Modifier.size(42.dp).testTag("study_window_expand")) {
                            Icon(if (expanded) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                                contentDescription = if (expanded) restoreLabel else expandLabel, modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = {
                            bubbleX = if (x < .5f) 0f else 1f
                            bubbleY = y
                            onOpenChange(false)
                        }, modifier = Modifier.size(42.dp).testTag("study_window_minimize")) {
                            Icon(Icons.Rounded.Remove, contentDescription = minimizeLabel, modifier = Modifier.size(22.dp))
                        }
                    }
                    WorkspaceAssistantTabs(activeDestination = activeTab, onSelectDestination = onTabChange, language = language)
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        stateHolder.SaveableStateProvider(activeTab.name) {
                            content(activeTab, Modifier.fillMaxSize())
                        }
                    }
                    if (!expanded && split == null) {
                        // Reserve a strip for resize handles; never place it over a send button.
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Row(Modifier.fillMaxWidth().height(26.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                for (left in listOf(true, false)) {
                                    val lineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .65f)
                                    Canvas(Modifier.size(38.dp, 26.dp)
                                        .testTag(if (left) "study_window_resize_left" else "study_window_resize_right")
                                        .pointerInput(left, vw, vh, density) {
                                            var resizeBounds = currentBounds
                                            detectDragGestures(onDragStart = { resizeBounds = currentBounds }) { change, delta ->
                                                change.consume()
                                                val b = StudyWindowGeometry.resized(
                                                    resizeBounds, with(density) { delta.x.toDp().value },
                                                    with(density) { delta.y.toDp().value }, left, vw, vh
                                                )
                                                resizeBounds = b
                                                width = (b.width / availableWidth).coerceIn(0f, 1f)
                                                height = (b.height / availableHeight).coerceIn(0f, 1f)
                                                x = StudyWindowGeometry.positionFraction(b.x, vw, b.width)
                                                y = StudyWindowGeometry.positionFraction(b.y, vh, b.height)
                                            }
                                        }) {
                                        for (i in 0..2) {
                                            val startX = if (left) size.width * .25f + i * 5f else size.width * .75f - i * 5f
                                            val endX = if (left) startX + 12f else startX - 12f
                                            drawLine(lineColor, Offset(startX, size.height * .75f), Offset(endX, size.height * .75f - 12f), strokeWidth = 2f)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
