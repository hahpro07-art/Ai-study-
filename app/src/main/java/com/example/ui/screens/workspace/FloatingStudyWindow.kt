package com.example.ui.screens.workspace

import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.OpenInFull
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

internal enum class StudyDockEdge { LEFT, RIGHT }

internal data class StudyDockLayout(
    val reader: StudyWindowBounds, val assistant: StudyWindowBounds, val divider: StudyWindowBounds
)

internal object StudyWindowGeometry {
    const val DIVIDER = 8f

    const val DEFAULT_DOCK_FRACTION = .30f
    const val MIN_DOCK_FRACTION = .25f
    const val MAX_DOCK_FRACTION = .40f
    const val UNDOCK_DISTANCE = 24f

    fun closestEdge(b: StudyWindowBounds, vw: Float): StudyDockEdge =
        if (b.x + b.width / 2 < vw / 2) StudyDockEdge.LEFT else StudyDockEdge.RIGHT

    fun dock(vw: Float, vh: Float, edge: StudyDockEdge, fraction: Float = DEFAULT_DOCK_FRACTION): StudyDockLayout {
        val available = (vw - DIVIDER).coerceAtLeast(2f)
        val size = available * fraction.coerceIn(MIN_DOCK_FRACTION, MAX_DOCK_FRACTION)
        val rest = available - size
        return when (edge) {
            StudyDockEdge.LEFT -> StudyDockLayout(
                StudyWindowBounds(size + DIVIDER, 0f, rest, vh), StudyWindowBounds(0f, 0f, size, vh),
                StudyWindowBounds(size, 0f, DIVIDER, vh))
            StudyDockEdge.RIGHT -> StudyDockLayout(
                StudyWindowBounds(0f, 0f, rest, vh), StudyWindowBounds(rest + DIVIDER, 0f, size, vh),
                StudyWindowBounds(rest, 0f, DIVIDER, vh))
        }
    }

    fun shouldUndock(edge: StudyDockEdge, dx: Float): Boolean =
        if (edge == StudyDockEdge.LEFT) dx >= UNDOCK_DISTANCE else dx <= -UNDOCK_DISTANCE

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
    var dockFraction by rememberSaveable { mutableFloatStateOf(StudyWindowGeometry.DEFAULT_DOCK_FRACTION) }
    var previewEdge by remember { mutableStateOf<StudyDockEdge?>(null) }
    var undockPreview by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val openLabel = if (ar) "أدوات الدراسة" else uiLabel("Study Tools", language)
    val pinLabel = com.example.core.readerCopy(com.example.core.ReaderCopy.DOCK_GRIP, language)
    val undockLabel = com.example.core.readerCopy(com.example.core.ReaderCopy.UNDOCK, language)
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
        val effectiveEdge = dockEdge
        val split = if (open && pinned && !expanded) StudyWindowGeometry.dock(vw, vh, effectiveEdge, dockFraction) else null
        val bounds = split?.assistant ?: floatingBounds
        fun positionModifier(b: StudyWindowBounds) = Modifier
            .absoluteOffset { IntOffset(with(density) { b.x.dp.roundToPx() }, with(density) { b.y.dp.roundToPx() }) }
            .size(b.width.dp, b.height.dp)
        // One mounted reader, remeasured in its own rectangle only while docked.
        val readerBounds = split?.reader ?: StudyWindowBounds(0f, 0f, vw, vh)
        Box(positionModifier(readerBounds).clipToBounds().testTag("study_reader_region")) {
            readerContent(Modifier.fillMaxSize())
        }
        if (split != null) {
            val latestResizeCallback by rememberUpdatedState(onReaderResizing)
            val direction = if (effectiveEdge == StudyDockEdge.LEFT) 1f else -1f
            Box(positionModifier(split.divider)
                .background(MaterialTheme.colorScheme.outlineVariant)
                .testTag("study_window_split_divider")
                .pointerInput(effectiveEdge, vw, vh, density) {
                    try {
                        detectDragGestures(onDragStart = { latestResizeCallback(true) },
                            onDragEnd = { latestResizeCallback(false) },
                            onDragCancel = { latestResizeCallback(false) }) { change, delta ->
                            change.consume()
                            val span = (vw - StudyWindowGeometry.DIVIDER).coerceAtLeast(2f)
                            val dp = with(density) { delta.x.toDp().value }
                            dockFraction = (dockFraction + direction * dp / span)
                                .coerceIn(StudyWindowGeometry.MIN_DOCK_FRACTION, StudyWindowGeometry.MAX_DOCK_FRACTION)
                        }
                    } finally { latestResizeCallback(false) }
                }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(3.dp, 36.dp)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))
            }
        }
        val currentBounds by rememberUpdatedState(bounds)
        fun pin(edge: StudyDockEdge) {
            dockEdge = edge
            dockFraction = StudyWindowGeometry.DEFAULT_DOCK_FRACTION
            expanded = false
            pinned = true
        }
        fun undock() {
            // Return the same conversation to a floating window inside the reader.
            x = .5f
            y = .14f
            expanded = false
            pinned = false
        }
        val latestPin by rememberUpdatedState<(StudyDockEdge) -> Unit>(::pin)
        val latestUndock by rememberUpdatedState<() -> Unit>(::undock)
        val dragModifier = Modifier.pointerInput(open, pinned, expanded, vw, vh, density) {
            if (!open) {
                var dragBounds = currentBounds
                detectDragGestures(onDragStart = { dragBounds = currentBounds },
                    onDragEnd = { bubbleX = if (bubbleX < .5f) 0f else 1f }) { change, delta ->
                    change.consume()
                    val dx = with(density) { delta.x.toDp().value }
                    val dy = with(density) { delta.y.toDp().value }
                    bubbleX = StudyWindowGeometry.positionFraction(dragBounds.x + dx, vw, dragBounds.width)
                    bubbleY = StudyWindowGeometry.positionFraction(dragBounds.y + dy, vh, dragBounds.height)
                    dragBounds = dragBounds.copy(x = StudyWindowGeometry.MARGIN + (availableWidth - dragBounds.width) * bubbleX,
                        y = StudyWindowGeometry.MARGIN + (availableHeight - dragBounds.height) * bubbleY)
                }
            } else if (!expanded) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    var dragBounds = currentBounds
                    var movement = Offset.Zero
                    var held = false
                    var moving = false
                    var released = false
                    var cancelled = false
                    try {
                        // A long press previews the side without resizing/recomposing the reader.
                        // A normal drag still moves the floating window.
                        val early = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null) { cancelled = true; return@withTimeoutOrNull false }
                                if (change.isConsumed || event.changes.any { it.id != down.id && it.pressed }) {
                                    cancelled = true; return@withTimeoutOrNull false
                                }
                                if (!change.pressed) { released = true; return@withTimeoutOrNull false }
                                movement += change.positionChange()
                                change.consume()
                                if (movement.getDistance() >= viewConfiguration.touchSlop) {
                                    moving = true; return@withTimeoutOrNull true
                                }
                            }
                            @Suppress("UNREACHABLE_CODE") false
                        }
                        if (early == null) {
                            held = true
                            if (!pinned) previewEdge = StudyWindowGeometry.closestEdge(dragBounds, vw)
                        }
                        fun update(delta: Offset) {
                            if (pinned) {
                                undockPreview = StudyWindowGeometry.shouldUndock(effectiveEdge,
                                    with(density) { movement.x.toDp().value })
                            } else {
                                val dx = with(density) { delta.x.toDp().value }
                                val dy = with(density) { delta.y.toDp().value }
                                x = StudyWindowGeometry.positionFraction(dragBounds.x + dx, vw, dragBounds.width)
                                y = StudyWindowGeometry.positionFraction(dragBounds.y + dy, vh, dragBounds.height)
                                dragBounds = dragBounds.copy(x = StudyWindowGeometry.MARGIN + (availableWidth - dragBounds.width) * x,
                                    y = StudyWindowGeometry.MARGIN + (availableHeight - dragBounds.height) * y)
                                if (held) previewEdge = StudyWindowGeometry.closestEdge(dragBounds, vw)
                            }
                        }
                        if (moving) update(movement)
                        while (!released && !cancelled) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || change.isConsumed || event.changes.any { it.id != down.id && it.pressed }) {
                                cancelled = true
                                break
                            }
                            if (!change.pressed) { released = true; change.consume(); break }
                            val delta = change.positionChange()
                            movement += delta
                            change.consume()
                            update(delta)
                        }
                        if (released && !cancelled) {
                            if (pinned && undockPreview) latestUndock()
                            else if (!pinned && held) previewEdge?.let(latestPin)
                        }
                    } finally {
                        previewEdge = null
                        undockPreview = false
                    }
                }
            }
        }
        val preview = previewEdge?.let { StudyWindowGeometry.dock(vw, vh, it).assistant }
            ?: if (undockPreview) StudyWindowGeometry.fit(vw, vh, width, height, .5f, .14f, false, false) else null
        val windowModifier = if (split == null) positionModifier(bounds) else positionModifier(bounds).clipToBounds()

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
        }
        val lastExpanded = remember { mutableStateOf(windowModifier) }
        if (open) androidx.compose.runtime.SideEffect { lastExpanded.value = windowModifier }
        androidx.compose.animation.AnimatedVisibility(
            visible = open,
            modifier = if (open) windowModifier else lastExpanded.value,
            enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.scaleIn(initialScale = .93f),
            exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.scaleOut(targetScale = .93f)
        ) {
            Surface(
                modifier = Modifier.fillMaxSize().testTag("floating_study_window"),
                shape = RoundedCornerShape(if (split != null) 0.dp else 20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = if (split != null) 0.dp else 12.dp,
            ) {
                Column(Modifier.fillMaxSize()) {
                    val narrow = bounds.width < 220f
                    val controlSize = if (narrow) (bounds.width / 3).coerceIn(24f, 42f).dp else 42.dp
                    val grip: @Composable (Modifier) -> Unit = { modifier ->
                        Box(
                            modifier.then(dragModifier)
                                .semantics {
                                    contentDescription = if (split != null) undockLabel else pinLabel
                                    customActions = if (split != null) listOf(CustomAccessibilityAction(undockLabel) { undock(); true })
                                    else listOf(
                                        CustomAccessibilityAction(com.example.core.readerCopy(com.example.core.ReaderCopy.DOCK_LEFT, language)) { pin(StudyDockEdge.LEFT); true },
                                        CustomAccessibilityAction(com.example.core.readerCopy(com.example.core.ReaderCopy.DOCK_RIGHT, language)) { pin(StudyDockEdge.RIGHT); true }
                                    )
                                }
                                .testTag("study_window_drag"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(Modifier.widthIn(max = 42.dp).fillMaxWidth(.7f).height(4.dp)
                                .background(if (previewEdge != null || undockPreview) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f), CircleShape))
                        }
                    }
                    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                        if (narrow) grip(Modifier.fillMaxWidth().height(32.dp))
                        Row(
                            Modifier.fillMaxWidth().height(44.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.End
                        ) {
                            if (!narrow) grip(Modifier.weight(1f).fillMaxHeight())
                            stateHolder.SaveableStateProvider("study_timer") { StudyWindowTimer(language, controlSize) }
                            IconButton(onClick = { expanded = !expanded }, modifier = Modifier.size(controlSize).testTag("study_window_expand")) {
                                Icon(if (expanded) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                                    contentDescription = if (expanded) restoreLabel else expandLabel, modifier = Modifier.size(20.dp))
                            }
                            IconButton(onClick = {
                                bubbleX = if (split != null) (if (effectiveEdge == StudyDockEdge.LEFT) 0f else 1f) else if (x < .5f) 0f else 1f
                                bubbleY = y
                                onOpenChange(false)
                            }, modifier = Modifier.size(controlSize).testTag("study_window_minimize")) {
                                Icon(Icons.Rounded.Remove, contentDescription = minimizeLabel, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                    WorkspaceAssistantTabs(activeDestination = activeTab, onSelectDestination = onTabChange, language = language)
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        androidx.compose.animation.Crossfade(targetState = activeTab, label = "study tab") { tab ->
                            stateHolder.SaveableStateProvider(tab.name) {
                                content(tab, Modifier.fillMaxSize())
                            }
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
        if (preview != null) {
            Surface(positionModifier(preview).testTag("study_window_dock_preview"),
                color = MaterialTheme.colorScheme.primary.copy(alpha = .14f),
                border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(16.dp)) {}
        }

    }
}
