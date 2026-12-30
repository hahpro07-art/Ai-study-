package com.example.ui.components

import kotlin.math.roundToInt
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class WorkspaceSplitDisplayMode {
    SPLIT,
    MAXIMIZE_PDF,
    MAXIMIZE_AI
}

/**
 * Professional Tablet-First PDF + AI Split-Screen Workspace Container.
 *
 * Upgraded Reliability & Ergonomics:
 * - Uses `movableContentOf` for both PDF and AI panels so switching between `SPLIT`,
 *   `MAXIMIZE_PDF`, and `MAXIMIZE_AI` preserves live PDF zoom, scroll position, active pen tools,
 *   and AI conversation state without recreating either panel.
 * - Uses `rememberUpdatedState` + RTL/LTR-aware drag direction inside the draggable divider
 *   so resizing tracks the finger 1:1 smoothly without snapping back or jittering.
 * - Supports smooth draggable resizing in BOTH landscape side-by-side split and portrait vertical split.
 * - Top control bar scrolls horizontally on narrow screens so chips never clip or wrap awkwardly.
 */
@Composable
fun PdfSplitWorkspace(
    splitDisplayMode: WorkspaceSplitDisplayMode,
    splitRatio: Float,
    onSplitDisplayModeChange: (WorkspaceSplitDisplayMode) -> Unit,
    onSplitRatioChange: (Float) -> Unit,
    pdfPanelContent: @Composable (Modifier) -> Unit,
    aiPanelContent: @Composable (Modifier) -> Unit,
    showTopControlBar: Boolean = true,
    onResizingChanged: (Boolean) -> Unit = {},
    onSplitRatioCommit: ((Float) -> Unit)? = null,
    fullscreen: Boolean = false,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val isRtl = layoutDirection == LayoutDirection.Rtl

    // Keep live references so divider gestures NEVER read stale closures
    val currentSplitRatio by rememberUpdatedState(splitRatio)
    val currentOnSplitRatioChange by rememberUpdatedState(onSplitRatioChange)
    val currentOnSplitRatioCommit by rememberUpdatedState(onSplitRatioCommit)
    val currentOnResizingChanged by rememberUpdatedState(onResizingChanged)
    var swapped by rememberSaveable { mutableStateOf(false) }
    val currentSwapped by rememberUpdatedState(swapped)
    val currentIsRtl by rememberUpdatedState(isRtl != swapped)
    var open by remember { mutableStateOf(false) }
    val swapOptions: @Composable (Boolean) -> Unit = { portrait ->

        Box(Modifier.size(1.dp)) {
            KnowraMenu(open, { open = false }) {
                KnowraMenuItem(
                    text = { Text(if (isRtl) "تبديل مكان الملف والمساعد" else com.example.core.uiLabel("Swap document and AI")) },
                    leadingIcon = { Icon(ReaderIcons.ArrowRightLeft, null, Modifier.rotate(if (portrait) 90f else 0f)) },
                    modifier = Modifier.testTag("swap_reader_panels"),
                    onClick = { open = false; swapped = !swapped }
                )
                KnowraMenuItem(
                    text = { Text(if (isRtl) "تقسيم بالتساوي" else com.example.core.uiLabel("Equal split")) },
                    leadingIcon = { Icon(ReaderIcons.Grid2x2, null) },
                    modifier = Modifier.testTag("balance_reader_panels"),
                    onClick = {
                        open = false
                        currentOnSplitRatioChange(.5f)
                        currentOnSplitRatioCommit?.invoke(.5f)
                    }
                )
            }
        }
    }

    val latestPdfPanelContent by rememberUpdatedState(pdfPanelContent)
    val latestAiPanelContent by rememberUpdatedState(aiPanelContent)

    val saveableStateHolder = rememberSaveableStateHolder()
    // Preserve panel Compose state (PDF scroll, zoom, active pen tool, AI chat scroll) across mode transitions
    val movablePdfPanel = remember {
        movableContentOf<Modifier> { panelMod ->
            saveableStateHolder.SaveableStateProvider("split_pdf_panel") {
                latestPdfPanelContent(panelMod)
            }
        }
    }
    val movableAiPanel = remember {
        movableContentOf<Modifier> { panelMod ->
            saveableStateHolder.SaveableStateProvider("split_ai_panel") {
                latestAiPanelContent(panelMod)
            }
        }
    }

    var isDraggingDivider by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("pdf_split_workspace_root")
    ) {
        val totalWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
        val totalHeightPx = with(density) { maxHeight.toPx().coerceAtLeast(1f) }
        val isWideTabletOrLandscape = maxWidth >= 680.dp || maxWidth > maxHeight

        // Keep each pane in its original composition slot, including its PDF renderer and scroll state.
        val travel = androidx.compose.animation.core.animateFloatAsState(
            if (swapped) 1f else 0f, tween(220), label = "swap_panes")
        var pdfSpan by remember(isWideTabletOrLandscape) { mutableStateOf(0) }
        var aiSpan by remember(isWideTabletOrLandscape) { mutableStateOf(0) }
        fun Modifier.arrive(side: Int) = onSizeChanged {
            val span = if (isWideTabletOrLandscape) it.width else it.height
            if (side > 0) pdfSpan = span else if (side < 0) aiSpan = span
        }.offset {
            val distance = when (side) {
                1 -> aiSpan + 24.dp.roundToPx()
                -1 -> -pdfSpan - 24.dp.roundToPx()
                else -> aiSpan - pdfSpan
            }
            val shift = (distance * travel.value).roundToInt()
            if (isWideTabletOrLandscape) IntOffset(shift, 0) else IntOffset(0, shift)
        }

        androidx.compose.runtime.CompositionLocalProvider(
            LocalHeadersReversed provides (swapped && !fullscreen && splitDisplayMode == WorkspaceSplitDisplayMode.SPLIT && isWideTabletOrLandscape)
        ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Optional Split-Screen Control Bar (hidden when merged into the slim unified workspace bar or fullscreen!)
            if (showTopControlBar && !fullscreen) {
                val isArBar = isRtl
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
                    .testTag("split_workspace_control_bar"),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        SplitModePill(
                            selected = splitDisplayMode == WorkspaceSplitDisplayMode.SPLIT,
                            label = if (isArBar) "مقسمة" else com.example.core.uiLabel("Split"),
                            icon = Icons.Default.VerticalSplit,
                            contentDesc = if (isArBar) "استعادة الشاشة المقسمة" else com.example.core.uiLabel("Restore split view"),
                            tag = "split_mode_restore_button",
                            onClick = { onSplitDisplayModeChange(WorkspaceSplitDisplayMode.SPLIT) }
                        )
                        SplitModePill(
                            selected = splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF,
                            label = if (isArBar) "المستند فقط" else com.example.core.uiLabel("PDF Only"),
                            icon = Icons.Default.PictureAsPdf,
                            contentDesc = if (isArBar) "تكبير لوحة المستند" else com.example.core.uiLabel("Maximize PDF panel"),
                            tag = "split_mode_maximize_pdf_button",
                            onClick = {
                                onSplitDisplayModeChange(
                                    if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF) {
                                        WorkspaceSplitDisplayMode.SPLIT
                                    } else {
                                        WorkspaceSplitDisplayMode.MAXIMIZE_PDF
                                    }
                                )
                            }
                        )
                        SplitModePill(
                            selected = splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_AI,
                            label = if (isArBar) "المساعد فقط" else com.example.core.uiLabel("AI Only"),
                            icon = Icons.Default.AutoAwesome,
                            contentDesc = if (isArBar) "تكبير لوحة المساعد الذكي" else com.example.core.uiLabel("Maximize AI panel"),
                            tag = "split_mode_maximize_ai_button",
                            onClick = {
                                onSplitDisplayModeChange(
                                    if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_AI) {
                                        WorkspaceSplitDisplayMode.SPLIT
                                    } else {
                                        WorkspaceSplitDisplayMode.MAXIMIZE_AI
                                    }
                                )
                            }
                        )
                    }

                    if (splitDisplayMode == WorkspaceSplitDisplayMode.SPLIT) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(start = 6.dp)
                        ) {
                            val pdfPct = (splitRatio.coerceIn(0.25f, 0.75f) * 100).toInt()
                            val aiPct = 100 - pdfPct
                            Text(
                                text = "$pdfPct% / $aiPct%",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isDraggingDivider) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (isDraggingDivider) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                            if (kotlin.math.abs(splitRatio - 0.50f) > 0.02f) {
                                IconButton(
                                    onClick = { onSplitRatioChange(0.50f) },
                                    modifier = Modifier.testTag("split_ratio_reset_button")
                                ) {
                                    Icon(
                                        imageVector = ReaderIcons.Minimize,
                                        contentDescription = if (isArBar) "إعادة ضبط التقسيم 50/50" else com.example.core.uiLabel("Reset split 50/50"),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        IconButton(
                            onClick = { onSplitDisplayModeChange(WorkspaceSplitDisplayMode.SPLIT) },
                            modifier = Modifier.testTag("split_quick_restore_icon_button")
                        ) {
                            Icon(
                                imageVector = ReaderIcons.Minimize,
                                contentDescription = if (isArBar) "العودة للشاشة المقسمة" else com.example.core.uiLabel("Return to split view"),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
            }

            // Main Workspace Body
            when (if (fullscreen) WorkspaceSplitDisplayMode.MAXIMIZE_PDF else splitDisplayMode) {
                WorkspaceSplitDisplayMode.MAXIMIZE_PDF -> {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        movablePdfPanel(Modifier.fillMaxSize())
                    }
                }

                WorkspaceSplitDisplayMode.MAXIMIZE_AI -> {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        movableAiPanel(Modifier.fillMaxSize())
                    }
                }

                WorkspaceSplitDisplayMode.SPLIT -> {
                    if (isWideTabletOrLandscape) {
                        val clampedRatio = splitRatio.coerceIn(0.25f, 0.75f)
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("split_workspace_side_by_side_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // PDF PANEL
                            Box(
                                modifier = Modifier
                                    .weight(clampedRatio)
                                    .fillMaxHeight()
                                    .arrive(1).clipToBounds()
                            ) {
                                movablePdfPanel(Modifier.fillMaxSize())
                            }

                            // SLEEK 18dp DRAGGABLE DIVIDER HANDLE (RTL/LTR Aware, Stationary Root Coords — zero jitter!)
                            var hDividerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                            Box(
                                modifier = Modifier
                                    .width(24.dp)
                                    .fillMaxHeight()
                                    .arrive(0).zIndex(1f)
                                    .onGloballyPositioned { coords -> hDividerCoords = coords }
                                    .pointerInput(Unit) {
                                        detectTapGestures(onTap = { open = true })
                                    }
                                    .pointerInput(totalWidthPx) {
                                        var dragStartRatio = 0.5f
                                        var dragStartRootX = 0f
                                        var firstSampleOffset = androidx.compose.ui.geometry.Offset.Zero
                                        var hasFirstSample = false
                                        detectHorizontalDragGestures(
                                            onDragStart = { startOffset ->
                                                dragStartRatio = currentSplitRatio
                                                firstSampleOffset = startOffset
                                                hasFirstSample = false
                                                val coords = hDividerCoords
                                                dragStartRootX = if (coords != null && coords.isAttached) {
                                                    coords.localToRoot(startOffset).x
                                                } else {
                                                    startOffset.x
                                                }
                                                isDraggingDivider = true
                                                currentOnResizingChanged(true)
                                            },
                                            onDragEnd = {
                                                isDraggingDivider = false
                                                currentOnResizingChanged(false)
                                                currentOnSplitRatioCommit?.invoke(currentSplitRatio)
                                            },
                                            onDragCancel = {
                                                isDraggingDivider = false
                                                currentOnResizingChanged(false)
                                                currentOnSplitRatioCommit?.invoke(currentSplitRatio)
                                            },
                                            onHorizontalDrag = { change, dragAmount ->
                                                change.consume()
                                                val coords = hDividerCoords
                                                val currentRootX = if (coords != null && coords.isAttached) {
                                                    if (!hasFirstSample) {
                                                        hasFirstSample = true
                                                        // Anchor baseline to root at drag-start position
                                                    }
                                                    coords.localToRoot(change.position).x
                                                } else {
                                                    dragStartRootX += dragAmount
                                                    dragStartRootX
                                                }
                                                val dx = currentRootX - dragStartRootX
                                                val deltaRatio = dx / totalWidthPx
                                                // In RTL, PDF is on the right side of the Row so dragging left (negative) widens PDF.
                                                // In LTR, PDF is on the left side of the Row so dragging right (positive) widens PDF.
                                                val signedDelta = if (currentIsRtl) -deltaRatio else deltaRatio
                                                val next = (dragStartRatio + signedDelta).coerceIn(0.25f, 0.75f)
                                                currentOnSplitRatioChange(next)
                                            }
                                        )
                                    }
                                    .testTag("split_workspace_draggable_divider"),
                                contentAlignment = Alignment.Center
                            ) {
                                swapOptions(false)
                                // Vertical track line
                                Box(
                                    modifier = Modifier
                                        .width(if (isDraggingDivider) 2.dp else 1.dp)
                                        .fillMaxHeight(0.94f)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(
                                            if (isDraggingDivider) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                                        )
                                )
                                DividerGrip(vertical = true, active = isDraggingDivider || open,
                                    label = if (isRtl) "تبديل اللوحتين أو ضبط التقسيم" else com.example.core.uiLabel("Swap or balance panes"))
                            }

                            // AI ASSISTANT PANEL
                            Box(
                                modifier = Modifier
                                    .weight((1f - clampedRatio).coerceIn(0.25f, 0.75f))
                                    .fillMaxHeight()
                                    .arrive(-1).clipToBounds()
                            ) {
                                movableAiPanel(Modifier.fillMaxSize())
                            }
                        }
                    } else {
                        // Portrait / Narrow Adaptive Vertical Split-Screen with Draggable Horizontal Divider
                        val clampedRatio = splitRatio.coerceIn(0.28f, 0.72f)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("split_workspace_portrait_column")
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(clampedRatio)
                                    .fillMaxWidth()
                                    .arrive(1).clipToBounds()
                            ) {
                                movablePdfPanel(Modifier.fillMaxSize())
                            }

                            // Draggable horizontal divider for portrait split-screen (Stationary Root Coords)
                            var vDividerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(24.dp)
                                    .arrive(0).zIndex(1f)
                                    .onGloballyPositioned { coords -> vDividerCoords = coords }
                                    .pointerInput(Unit) {
                                        detectTapGestures(onTap = { open = true })
                                    }
                                    .pointerInput(totalHeightPx) {
                                        var dragStartRatio = 0.5f
                                        var dragStartRootY = 0f
                                        detectVerticalDragGestures(
                                            onDragStart = { startOffset ->
                                                dragStartRatio = currentSplitRatio
                                                val coords = vDividerCoords
                                                dragStartRootY = if (coords != null && coords.isAttached) {
                                                    coords.localToRoot(startOffset).y
                                                } else {
                                                    startOffset.y
                                                }
                                                isDraggingDivider = true
                                                currentOnResizingChanged(true)
                                            },
                                            onDragEnd = {
                                                isDraggingDivider = false
                                                currentOnResizingChanged(false)
                                                currentOnSplitRatioCommit?.invoke(currentSplitRatio)
                                            },
                                            onDragCancel = {
                                                isDraggingDivider = false
                                                currentOnResizingChanged(false)
                                                currentOnSplitRatioCommit?.invoke(currentSplitRatio)
                                            },
                                            onVerticalDrag = { change, dragAmount ->
                                                change.consume()
                                                val coords = vDividerCoords
                                                val currentRootY = if (coords != null && coords.isAttached) {
                                                    coords.localToRoot(change.position).y
                                                } else {
                                                    dragStartRootY += dragAmount
                                                    dragStartRootY
                                                }
                                                val dy = currentRootY - dragStartRootY
                                                val deltaRatio = dy / totalHeightPx
                                                val next = (dragStartRatio + (if (currentSwapped) -deltaRatio else deltaRatio)).coerceIn(0.28f, 0.72f)
                                                currentOnSplitRatioChange(next)
                                            }
                                        )
                                    }
                                    .testTag("split_workspace_portrait_divider"),
                                contentAlignment = Alignment.Center
                            ) {
                                swapOptions(true)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.92f)
                                        .height(if (isDraggingDivider) 2.dp else 1.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(
                                            if (isDraggingDivider) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                                        )
                                )
                                DividerGrip(vertical = false, active = isDraggingDivider || open,
                                    label = if (isRtl) "تبديل اللوحتين أو ضبط التقسيم" else com.example.core.uiLabel("Swap or balance panes"))
                            }

                            Box(
                                modifier = Modifier
                                    .weight((1f - clampedRatio).coerceIn(0.28f, 0.72f))
                                    .fillMaxWidth()
                                    .arrive(-1).clipToBounds()
                            ) {
                                movableAiPanel(Modifier.fillMaxSize())
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun SplitModePill(
    selected: Boolean,
    label: String,
    icon: ImageVector,
    contentDesc: String,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 1.dp else 0.5.dp,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDesc,
                tint = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DividerGrip(vertical: Boolean, active: Boolean, label: String) {
    val scheme = MaterialTheme.colorScheme
    val tint by androidx.compose.animation.animateColorAsState(
        if (active) scheme.primary else scheme.primaryContainer,
        animationSpec = tween(120), label = "divider_grip"
    )
    val shape = RoundedCornerShape(12.dp)
    val grip = if (vertical) Modifier.size(22.dp, 44.dp) else Modifier.size(44.dp, 22.dp)
    androidx.compose.foundation.Canvas(grip.clip(shape)
        .background(if (active) scheme.primaryContainer else scheme.surfaceContainerHigh)
        .semantics { contentDescription = label }) {
        for (i in -1..1) {
            val offset = i * 8.dp.toPx()
            val point = if (vertical) center.copy(y = center.y + offset) else center.copy(x = center.x + offset)
            drawCircle(if (active) tint else scheme.onSurfaceVariant, 2.dp.toPx(), point)
        }
    }
}

internal val LocalHeadersReversed = androidx.compose.runtime.compositionLocalOf { false }

// Reverse placement only. Text and menu contents keep the user's language direction.
@Composable
internal fun headerArrangement(gap: androidx.compose.ui.unit.Dp): Arrangement.Horizontal {
    return paneArrangement(gap, LocalHeadersReversed.current)
}

internal fun paneArrangement(gap: androidx.compose.ui.unit.Dp, reversed: Boolean): Arrangement.Horizontal {
    val base: Arrangement.Horizontal = Arrangement.spacedBy(gap)
    if (!reversed) return base
    return object : Arrangement.Horizontal by base {
        override fun androidx.compose.ui.unit.Density.arrange(
            totalSize: Int, sizes: IntArray, layoutDirection: LayoutDirection, outPositions: IntArray
        ) {
            val opposite = if (layoutDirection == LayoutDirection.Rtl) LayoutDirection.Ltr else LayoutDirection.Rtl
            with(base) { arrange(totalSize, sizes, opposite, outPositions) }
        }
    }
}
