package com.example.ui.components

import com.example.ui.components.KnowraAlert as AlertDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.AppLanguage
import com.example.data.local.PdfPageEntity
import com.example.domain.pdf.PdfInputSourcePolicy
import com.example.domain.pdf.PdfPageAnnotation
import com.example.domain.pdf.PdfPageTextLayout
import com.example.domain.pdf.PdfSelectionAiAction
import com.example.domain.pdf.PdfSelectionScope
import com.example.domain.pdf.PdfTextSelectionEngine
import com.example.domain.pdf.PdfTextSelectionRange
import com.example.ui.theme.studioHairlineBorder
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Finger-only page interaction modifier attached to each PDF page surface:
 * - Long-press (only with Finger / Mouse, NEVER Stylus/Eraser) selects the word under the finger
 *   and allows dragging smoothly to expand selection before lifting.
 * - Quick Finger tap hit-tests existing annotations (Sticky Notes, Text Notes, Highlights, Underlines,
 *   Strikethroughs) or places Sticky Notes / clears selection without blocking LazyColumn scroll.
 */
fun Modifier.pdfFingerPageInteraction(
    gestureState: PdfGestureState,
    pageNumber: Int,
    isScrollInProgress: () -> Boolean = { false },
    onLongPressSelectWord: (normX: Float, normY: Float) -> Unit,
    onLongPressDragExpand: (normX: Float, normY: Float) -> Unit,
    onFingerTap: (normX: Float, normY: Float) -> Unit
): Modifier = composed {
    val latestOnLongPress by rememberUpdatedState(onLongPressSelectWord)
    val latestOnDragExpand by rememberUpdatedState(onLongPressDragExpand)
    val latestOnTap by rememberUpdatedState(onFingerTap)
    val latestIsScrolling by rememberUpdatedState(isScrollInProgress)
    val haptics = LocalHapticFeedback.current

    this.pointerInput(gestureState, pageNumber) {
        val touchSlop = viewConfiguration.touchSlop
        val maxMoveSlop = minOf(touchSlop * 0.65f, 16f).coerceAtLeast(6f)
        val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
            val source = PdfInputSourcePolicy.classifyPointerType(down.type)
            if (!PdfInputSourcePolicy.canStartTextSelection(source)) {
                return@awaitEachGesture
            }
            val nowAtDownMs = System.currentTimeMillis()
            if (down.isConsumed ||
                latestIsScrolling() ||
                gestureState.isStylusWritingActive ||
                gestureState.isMultiTouchActive ||
                gestureState.isSelectingTextOrHandle ||
                (nowAtDownMs - gestureState.lastMultiTouchEndMs) in 0L..260L
            ) {
                return@awaitEachGesture
            }

            val downPos = down.position
            var triggeredLongPress = false
            var cancelledByMoveOrScroll = false
            var liftedEarly = false

            val longPressResult = withTimeoutOrNull(longPressTimeoutMs) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.size > 1 ||
                        gestureState.isStylusWritingActive ||
                        gestureState.isMultiTouchActive ||
                        gestureState.isSelectingTextOrHandle ||
                        latestIsScrolling()
                    ) {
                        cancelledByMoveOrScroll = true
                        return@withTimeoutOrNull false
                    }
                    val tracked = event.changes.firstOrNull { it.id == down.id } ?: pressed.firstOrNull()
                    if (tracked == null || !tracked.pressed) {
                        liftedEarly = true
                        return@withTimeoutOrNull false
                    }
                    if (tracked.isConsumed) {
                        cancelledByMoveOrScroll = true
                        return@withTimeoutOrNull false
                    }
                    val dist = hypot(tracked.position.x - downPos.x, tracked.position.y - downPos.y)
                    if (dist > maxMoveSlop) {
                        cancelledByMoveOrScroll = true
                        return@withTimeoutOrNull false
                    }
                }
            }

            // Timeout elapsed while finger stayed completely stationary on a page (never scrolling/panning)
            if (longPressResult == null &&
                !cancelledByMoveOrScroll &&
                !liftedEarly &&
                !latestIsScrolling() &&
                !gestureState.isMultiTouchActive &&
                !gestureState.isStylusWritingActive
            ) {
                triggeredLongPress = true
                val w = size.width.toFloat().coerceAtLeast(1f)
                val h = size.height.toFloat().coerceAtLeast(1f)
                val startNormX = (downPos.x / w).coerceIn(0f, 1f)
                val startNormY = (downPos.y / h).coerceIn(0f, 1f)

                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                gestureState.isSelectingTextOrHandle = true
                latestOnLongPress(startNormX, startNormY)

                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val tracked = event.changes.firstOrNull { it.id == down.id }
                            ?: event.changes.firstOrNull { it.pressed }
                        if (tracked == null || !tracked.pressed) {
                            break
                        }
                        if (PdfInputSourcePolicy.canStartTextSelection(
                                PdfInputSourcePolicy.classifyPointerType(tracked.type)
                            )
                        ) {
                            tracked.consume()
                            val curNormX = (tracked.position.x / w).coerceIn(0f, 1f)
                            val curNormY = (tracked.position.y / h).coerceIn(0f, 1f)
                            latestOnDragExpand(curNormX, curNormY)
                        }
                    }
                } finally {
                    gestureState.isSelectingTextOrHandle = false
                }
            } else if (!triggeredLongPress && liftedEarly && !cancelledByMoveOrScroll && !latestIsScrolling()) {
                val w = size.width.toFloat().coerceAtLeast(1f)
                val h = size.height.toFloat().coerceAtLeast(1f)
                val tapNormX = (downPos.x / w).coerceIn(0f, 1f)
                val tapNormY = (downPos.y / h).coerceIn(0f, 1f)
                latestOnTap(tapNormX, tapNormY)
            }
        }
    }
}

/**
 * Renders selected line highlights and draggable circular Start / End handles strictly responding to
 * Finger (`PointerType.Touch` / `Mouse`) and completely transparent to Stylus/Eraser strokes.
 *
 * Handle dragging runs in the stationary parent page coordinate space (with initial finger-to-caret
 * offset compensation) so the moving handle never fights its own coordinate origin.
 */
@Composable
fun PdfPageTextSelectionLayer(
    layout: PdfPageTextLayout,
    selection: PdfTextSelectionRange,
    gestureState: PdfGestureState,
    onDragHandle: (isStartHandle: Boolean, normX: Float, normY: Float) -> Unit,
    onHandleDragStart: (isStartHandle: Boolean) -> Unit = {},
    onHandleDragEnd: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val lineRects = remember(layout, selection) {
        PdfTextSelectionEngine.computeSelectionLineRects(layout, selection)
    }
    if (lineRects.isEmpty()) return

    val startWord = layout.words.getOrNull(selection.normalizedStart) ?: return
    val endWord = layout.words.getOrNull(selection.normalizedEnd) ?: return

    val startAnchorNormX = if (startWord.isRtl) {
        (startWord.bounds.x + startWord.bounds.width).coerceIn(0f, 1f)
    } else {
        startWord.bounds.x.coerceIn(0f, 1f)
    }
    val startAnchorNormY = (startWord.bounds.y + startWord.bounds.height).coerceIn(0f, 1f)
    val startCaretMidNormY = (startWord.bounds.y + startWord.bounds.height * 0.5f).coerceIn(0f, 1f)

    val endAnchorNormX = if (endWord.isRtl) {
        endWord.bounds.x.coerceIn(0f, 1f)
    } else {
        (endWord.bounds.x + endWord.bounds.width).coerceIn(0f, 1f)
    }
    val endAnchorNormY = (endWord.bounds.y + endWord.bounds.height).coerceIn(0f, 1f)
    val endCaretMidNormY = (endWord.bounds.y + endWord.bounds.height * 0.5f).coerceIn(0f, 1f)

    val selectionColor = MaterialTheme.colorScheme.primary
    val haptics = LocalHapticFeedback.current

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val pageWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
        val pageHeightPx = with(density) { maxHeight.toPx().coerceAtLeast(1f) }
        val handleVisualSize = 30.dp
        val handleVisualPx = with(density) { handleVisualSize.toPx() }
        val dropGapPx = with(density) { 14.dp.toPx() }
        val handleHitRadiusPx = with(density) { 32.dp.toPx() }

        // Page coordinates have a physical top-left origin in both UI directions.
        val startAnchor = Offset(startAnchorNormX * pageWidthPx, startAnchorNormY * pageHeightPx)
        val endAnchor = Offset(endAnchorNormX * pageWidthPx, endAnchorNormY * pageHeightPx)
        val insetX = minOf(handleVisualPx / 2, pageWidthPx / 2)
        val insetY = minOf(handleVisualPx / 2, pageHeightPx / 2)
        fun handleCenter(anchor: Offset) = Offset(
            anchor.x.coerceIn(insetX, pageWidthPx - insetX),
            (anchor.y + dropGapPx).coerceIn(insetY, pageHeightPx - insetY)
        )
        var startCenterPx = handleCenter(startAnchor)
        var endCenterPx = handleCenter(endAnchor)
        // Separate short selections by physical position, including mixed-direction text.
        val gap = minOf(handleVisualPx, pageWidthPx - 2 * insetX)
        if (kotlin.math.abs(startCenterPx.y - endCenterPx.y) < handleVisualPx &&
            kotlin.math.abs(startCenterPx.x - endCenterPx.x) < gap
        ) {
            val startOnLeft = if (startAnchor.x == endAnchor.x) !startWord.isRtl else startAnchor.x < endAnchor.x
            val left = ((startCenterPx.x + endCenterPx.x - gap) / 2)
                .coerceIn(insetX, (pageWidthPx - insetX - gap).coerceAtLeast(insetX))
            startCenterPx = startCenterPx.copy(x = if (startOnLeft) left else left + gap)
            endCenterPx = endCenterPx.copy(x = if (startOnLeft) left + gap else left)
        }
        val startHandleCenterPx = startCenterPx
        val endHandleCenterPx = endCenterPx

        val latestStartHandleCenter by rememberUpdatedState(startHandleCenterPx)
        val latestEndHandleCenter by rememberUpdatedState(endHandleCenterPx)
        val latestStartCaretTarget by rememberUpdatedState(
            Offset(startAnchorNormX * pageWidthPx, startCaretMidNormY * pageHeightPx)
        )
        val latestEndCaretTarget by rememberUpdatedState(
            Offset(endAnchorNormX * pageWidthPx, endCaretMidNormY * pageHeightPx)
        )
        val latestOnDragHandle by rememberUpdatedState(onDragHandle)
        val latestOnHandleDragStart by rememberUpdatedState(onHandleDragStart)
        val latestOnHandleDragEnd by rememberUpdatedState(onHandleDragEnd)

        Box(
            contentAlignment = AbsoluteAlignment.TopLeft,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(gestureState, pageWidthPx, pageHeightPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val source = PdfInputSourcePolicy.classifyPointerType(down.type)
                        if (!PdfInputSourcePolicy.canDragSelectionHandle(source)) {
                            return@awaitEachGesture
                        }

                        val startCenter = latestStartHandleCenter
                        val endCenter = latestEndHandleCenter
                        val distToStart = hypot(down.position.x - startCenter.x, down.position.y - startCenter.y)
                        val distToEnd = hypot(down.position.x - endCenter.x, down.position.y - endCenter.y)

                        val grabbedStart: Boolean = when {
                            distToStart <= handleHitRadiusPx && distToEnd <= handleHitRadiusPx -> distToStart < distToEnd
                            distToStart <= handleHitRadiusPx -> true
                            distToEnd <= handleHitRadiusPx -> false
                            else -> return@awaitEachGesture
                        }

                        down.consume()
                        gestureState.isSelectingTextOrHandle = true
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        latestOnHandleDragStart(grabbedStart)

                        // Lock fixed finger-to-caret offset so the selection tracks the line cleanly above the finger
                        val initialCaretTarget = if (grabbedStart) latestStartCaretTarget else latestEndCaretTarget
                        val grabOffset = initialCaretTarget - down.position

                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) {
                                    break
                                }
                                if (PdfInputSourcePolicy.canDragSelectionHandle(
                                        PdfInputSourcePolicy.classifyPointerType(change.type)
                                    )
                                ) {
                                    change.consume()
                                    val targetPx = change.position + grabOffset
                                    val nx = (targetPx.x / pageWidthPx).coerceIn(0f, 1f)
                                    val ny = (targetPx.y / pageHeightPx).coerceIn(0f, 1f)
                                    latestOnDragHandle(grabbedStart, nx, ny)
                                }
                            }
                        } finally {
                            gestureState.isSelectingTextOrHandle = false
                            latestOnHandleDragEnd()
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                if (w <= 1f || h <= 1f) return@Canvas

                for (rect in lineRects) {
                    val left = (rect.x * w).coerceIn(0f, w)
                    val top = (rect.y * h).coerceIn(0f, h)
                    val rw = (rect.width * w).coerceIn(4f, (w - left).coerceAtLeast(4f))
                    val rh = (rect.height * h).coerceIn(8f, (h - top).coerceAtLeast(8f))
                    drawRoundRect(
                        color = selectionColor.copy(alpha = 0.28f),
                        topLeft = Offset(left, top),
                        size = Size(rw, rh),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                }

                // Crisp carets connecting text boundaries to Start & End handles
                val startTopY = (startWord.bounds.y * h).coerceIn(0f, h)
                val startBotY = (startAnchorNormY * h).coerceIn(startTopY, h)
                val startX = startAnchorNormX * w
                drawLine(
                    color = selectionColor,
                    start = Offset(startX, startTopY),
                    end = Offset(startX, startBotY),
                    strokeWidth = 4f
                )

                val endTopY = (endWord.bounds.y * h).coerceIn(0f, h)
                val endBotY = (endAnchorNormY * h).coerceIn(endTopY, h)
                val endX = endAnchorNormX * w
                drawLine(
                    color = selectionColor,
                    start = Offset(endX, endTopY),
                    end = Offset(endX, endBotY),
                    strokeWidth = 4f
                )
                drawLine(selectionColor, startAnchor, startHandleCenterPx, 2.dp.toPx())
                drawLine(selectionColor, endAnchor, endHandleCenterPx, 2.dp.toPx())
            }

            SelectionHandleVisual(
                centerPx = startHandleCenterPx,
                visualSize = handleVisualSize,
                visualPx = handleVisualPx,
                accentColor = selectionColor,
                testTagName = "pdf_selection_handle_start"
            )

            SelectionHandleVisual(
                centerPx = endHandleCenterPx,
                visualSize = handleVisualSize,
                visualPx = handleVisualPx,
                accentColor = selectionColor,
                testTagName = "pdf_selection_handle_end"
            )
        }
    }
}

@Composable
private fun SelectionHandleVisual(
    centerPx: Offset,
    visualSize: androidx.compose.ui.unit.Dp,
    visualPx: Float,
    accentColor: Color,
    testTagName: String
) {
    val offsetX = (centerPx.x - visualPx * 0.5f).roundToInt()
    val offsetY = (centerPx.y - visualPx * 0.5f).roundToInt()

    Box(
        modifier = Modifier
            .absoluteOffset { IntOffset(offsetX, offsetY) }
            .size(visualSize)
            .testTag(testTagName),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension * 0.34f
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            // Crisp white halo so handles stay visible over dark/highlighted text
            drawCircle(color = Color.White, radius = r + 1.5.dp.toPx(), center = Offset(cx, cy))
            drawCircle(color = accentColor, radius = r, center = Offset(cx, cy))
            drawCircle(color = Color.White, radius = r * 0.36f, center = Offset(cx, cy))
        }
    }
}

/**
 * Floating Contextual Action Bar shown whenever text is selected on the PDF page.
 * Provides Scope expansion (Word / Sentence / Paragraph), direct Markups (Highlight / Underline /
 * Strikethrough / Sticky Note), Copy, AI Actions (Translate / Define / Explain / Ask AI), Search, and Extract.
 */
@Composable
fun PdfSelectionActionToolbar(
    selectedText: String,
    activeScope: PdfSelectionScope,
    language: AppLanguage,
    onChangeScope: (PdfSelectionScope) -> Unit,
    onCopy: () -> Unit,
    onHighlight: () -> Unit,
    onUnderline: () -> Unit,
    onStrikethrough: () -> Unit,
    onCreateStickyNote: () -> Unit,
    onAiAction: (PdfSelectionAiAction) -> Unit,
    onAskAiTutor: () -> Unit,
    onSearchInDocument: () -> Unit,
    onExtractToNotes: () -> Unit,
    onDismiss: () -> Unit,
    onFlipArabic: (() -> Unit)? = null,
    onCompareSelected: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    Surface(
        modifier = modifier
            .widthIn(max = 620.dp)
            .fillMaxWidth()
            .testTag("pdf_text_selection_toolbar"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
        border = studioHairlineBorder(0.85f),
        shadowElevation = 10.dp,
        tonalElevation = 4.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Top bar: Selected excerpt + Scope Switchers (Word / Sentence / Paragraph) + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "\"${selectedText.replace('\n', ' ').take(44)}\"",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                PdfSelectionScope.entries.forEach { scope ->
                    val selected = activeScope == scope
                    Surface(
                        onClick = { onChangeScope(scope) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier.testTag("pdf_selection_scope_${scope.name.lowercase()}")
                    ) {
                        Text(
                            text = if (isAr) scope.arLabel else scope.enLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("pdf_selection_dismiss_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = if (isAr) "إلغاء التحديد" else com.example.core.uiLabel("Clear selection"),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Action strip: Markups + Clipboard + AI Study Tools
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SelectionActionChip(
                    icon = Icons.Default.ContentCopy,
                    label = if (isAr) "نسخ" else com.example.core.uiLabel("Copy"),
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = onCopy,
                    testTag = "pdf_sel_copy"
                )
                if (onFlipArabic != null) SelectionActionChip(
                    icon = Icons.Default.SwapHoriz,
                    label = if (isAr) "عكس الحروف" else "Reverse Arabic letters",
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = onFlipArabic,
                    testTag = "pdf_sel_arabic_order"
                )
                SelectionActionChip(
                    icon = Icons.Default.Highlight,
                    label = if (isAr) "تظليل" else com.example.core.uiLabel("Highlight"),
                    tint = Color(0xFFD97706),
                    onClick = onHighlight,
                    testTag = "pdf_sel_highlight"
                )
                SelectionActionChip(
                    icon = Icons.Default.FormatUnderlined,
                    label = if (isAr) "تسطير" else com.example.core.uiLabel("Underline"),
                    tint = Color(0xFFD81B60),
                    onClick = onUnderline,
                    testTag = "pdf_sel_underline"
                )
                SelectionActionChip(
                    icon = Icons.Default.FormatStrikethrough,
                    label = if (isAr) "شطب" else com.example.core.uiLabel("Strike"),
                    tint = MaterialTheme.colorScheme.error,
                    onClick = onStrikethrough,
                    testTag = "pdf_sel_strike"
                )
                SelectionActionChip(
                    icon = Icons.AutoMirrored.Filled.StickyNote2,
                    label = if (isAr) "ملاحظة لاصقة" else com.example.core.uiLabel("Sticky Note"),
                    tint = MaterialTheme.colorScheme.tertiary,
                    onClick = onCreateStickyNote,
                    testTag = "pdf_sel_sticky_note"
                )
                SelectionActionChip(
                    icon = Icons.Default.Translate,
                    label = if (isAr) "ترجمة" else com.example.core.uiLabel("Translate"),
                    tint = MaterialTheme.colorScheme.secondary,
                    onClick = { onAiAction(PdfSelectionAiAction.TRANSLATE) },
                    testTag = "pdf_sel_translate"
                )
                SelectionActionChip(
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    label = if (isAr) "تعريف" else com.example.core.uiLabel("Define"),
                    tint = MaterialTheme.colorScheme.tertiary,
                    onClick = { onAiAction(PdfSelectionAiAction.DEFINE) },
                    testTag = "pdf_sel_define"
                )
                SelectionActionChip(
                    icon = Icons.Default.Psychology,
                    label = if (isAr) "شرح" else com.example.core.uiLabel("Explain"),
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = { onAiAction(PdfSelectionAiAction.EXPLAIN) },
                    testTag = "pdf_sel_explain"
                )
                SelectionActionChip(
                    icon = Icons.Default.AutoAwesome,
                    label = if (isAr) "مقارنة" else com.example.core.uiLabel("Compare"),
                    tint = MaterialTheme.colorScheme.secondary,
                    onClick = { (onCompareSelected ?: onAskAiTutor).invoke() },
                    testTag = "pdf_sel_compare"
                )
                SelectionActionChip(
                    icon = Icons.Default.AutoAwesome,
                    label = if (isAr) "اسأل AI" else com.example.core.uiLabel("Ask AI"),
                    tint = MaterialTheme.colorScheme.primary,
                    emphasized = true,
                    onClick = onAskAiTutor,
                    testTag = "pdf_sel_ask_ai"
                )
                SelectionActionChip(
                    icon = Icons.Default.Search,
                    label = if (isAr) "بحث" else com.example.core.uiLabel("Search"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = onSearchInDocument,
                    testTag = "pdf_sel_search"
                )
                SelectionActionChip(
                    icon = Icons.Default.BookmarkAdd,
                    label = if (isAr) "استخراج" else com.example.core.uiLabel("Extract"),
                    tint = MaterialTheme.colorScheme.secondary,
                    onClick = onExtractToNotes,
                    testTag = "pdf_sel_extract"
                )
            }
        }
    }
}

@Composable
private fun SelectionActionChip(
    icon: ImageVector,
    label: String,
    tint: Color,
    emphasized: Boolean = false,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (emphasized) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (emphasized) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
            }
        ),
        modifier = Modifier
            .heightIn(min = 38.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (emphasized) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
        }
    }
}

/**
 * Inline AI result popup for Translate / Define / Explain actions without moving or closing the PDF!
 */
@Composable
fun PdfSelectionAiResultCard(
    action: PdfSelectionAiAction,
    selectedText: String,
    pageNumber: Int,
    isLoading: Boolean,
    resultText: String,
    errorMessage: String?,
    language: AppLanguage,
    onCopyResult: () -> Unit,
    onAskFollowUp: () -> Unit,
    onSaveAsStickyNote: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .testTag("pdf_selection_ai_result_card"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = studioHairlineBorder(0.9f),
        shadowElevation = 10.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "${if (isAr) action.arLabel else action.enLabel} • ص $pageNumber",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(
                    onClick = onDismiss
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = if (isAr) "إغلاق" else com.example.core.uiLabel("Close"),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(com.example.ui.theme.ScholarRadius.sm),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Text(
                    text = selectedText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp, max = 210.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                when {
                    isLoading -> {
                        Row(
                            modifier = Modifier.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(
                                text = if (isAr) "جارٍ التحليل الفوري بالذكاء الاصطناعي..." else "${com.example.core.uiLabel("Analyzing with Knowra")}...",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    !errorMessage.isNullOrBlank() -> {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    else -> {
                        Text(
                            text = resultText,
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (!isLoading && resultText.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onCopyResult) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isAr) "نسخ" else com.example.core.uiLabel("Copy"), style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = onSaveAsStickyNote) {
                        Icon(Icons.AutoMirrored.Filled.StickyNote2, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isAr) "حفظ كملاحظة لاصقة" else com.example.core.uiLabel("Pin as Sticky Note"), style = MaterialTheme.typography.labelSmall)
                    }
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = onAskFollowUp) {
                        Text(if (isAr) "متابعة في المحادثة" else com.example.core.uiLabel("Continue in Tutor"), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

/**
 * Interactive Sticky Note / Markup Inspector & Editor dialog triggered when tapping any
 * Sticky Note, Text Note, Highlight, Underline, or Strikethrough annotation.
 */
@Composable
fun PdfAnnotationEditorDialog(
    annotation: PdfPageAnnotation,
    language: AppLanguage,
    onSave: (PdfPageAnnotation) -> Unit,
    onDelete: (PdfPageAnnotation) -> Unit,
    onDismiss: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    var noteTitle by remember(annotation.id) { mutableStateOf(annotation.noteTitle) }
    var noteBody by remember(annotation.id) { mutableStateOf(annotation.textOverlay) }
    var selectedColor by remember(annotation.id) { mutableLongStateOf(annotation.colorArgb) }

    val colorOptions = remember {
        listOf(
            0xFFFACC15L, // Amber Yellow
            0xFF10B981L, // Emerald Green
            0xFF38BDF8L, // Sky Blue
            0xFFF43F5EL, // Rose Red
            0xFF8B5CF6L, // Violet
            0xFFD81B60L  // Crimson Magenta
        )
    }

    val typeTitle = when {
        annotation.isStickyNote -> if (isAr) "ملاحظة لاصقة" else com.example.core.uiLabel("Sticky Note")
        annotation.textOverlay.isNotBlank() -> if (isAr) "ملاحظة نصية" else com.example.core.uiLabel("Text Note")
        annotation.isStrikethroughMarkup -> if (isAr) "خط شطب النص" else com.example.core.uiLabel("Strikethrough")
        annotation.isUnderlineMarkup -> if (isAr) "تسطير النص" else com.example.core.uiLabel("Underline")
        else -> if (isAr) "تظليل النص" else com.example.core.uiLabel("Text Highlight")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$typeTitle • ص ${annotation.pageNumber}") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (annotation.anchoredText.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Text(
                            text = annotation.anchoredText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (annotation.isStickyNote) {
                    OutlinedTextField(
                        value = noteTitle,
                        onValueChange = { noteTitle = it },
                        label = { Text(if (isAr) "عنوان الملاحظة (اختياري)" else "${com.example.core.uiLabel("Title (optional")})") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = noteBody,
                    onValueChange = { noteBody = it },
                    label = {
                        Text(
                            if (isAr) "محتوى الملاحظة / التعليق" else com.example.core.uiLabel("Note / Comment")
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 84.dp)
                )

                Text(
                    text = if (isAr) "اللون:" else "${com.example.core.uiLabel("Color")}:",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    colorOptions.forEach { colorVal ->
                        val selected = selectedColor == colorVal
                        Box(
                            modifier = Modifier
                                .size(if (selected) 34.dp else 28.dp)
                                .clip(CircleShape)
                                .background(Color(colorVal))
                                .clickable { selectedColor = colorVal }
                                .padding(2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        annotation.copy(
                            noteTitle = noteTitle.trim(),
                            textOverlay = noteBody.trim(),
                            colorArgb = selectedColor,
                            updatedAtMillis = System.currentTimeMillis()
                        )
                    )
                },
                modifier = Modifier.testTag("pdf_annotation_editor_save")
            ) {
                Text(if (isAr) "حفظ التعديل" else com.example.core.uiLabel("Save"))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    onClick = { onDelete(annotation) },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("pdf_annotation_editor_delete")
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isAr) "حذف" else com.example.core.uiLabel("Delete"))
                }
                OutlinedButton(onClick = onDismiss) {
                    Text(if (isAr) "إغلاق" else com.example.core.uiLabel("Close"))
                }
            }
        }
    )
}

/**
 * Sticky Note creation dialog (when tapping Sticky Note on selection or tapping canvas in Markup Sticky Note mode).
 */
@Composable
fun PdfCreateStickyNoteDialog(
    pageNumber: Int,
    anchoredQuote: String,
    language: AppLanguage,
    onConfirm: (title: String, body: String, colorArgb: Long) -> Unit,
    onDismiss: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    var title by remember { mutableStateOf("") }
    var body by remember(anchoredQuote) { mutableStateOf("") }
    var colorArgb by remember { mutableLongStateOf(0xFFFACC15L) }

    val colorOptions = remember {
        listOf(0xFFFACC15L, 0xFF10B981L, 0xFF38BDF8L, 0xFFF43F5EL, 0xFF8B5CF6L)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isAr) "ملاحظة لاصقة على الصفحة $pageNumber" else "${com.example.core.uiLabel("Sticky Note • Page")} $pageNumber") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (anchoredQuote.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Text(
                            text = "\"$anchoredQuote\"",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(if (isAr) "العنوان (اختياري)" else "${com.example.core.uiLabel("Title (optional")})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text(if (isAr) "نص الملاحظة" else com.example.core.uiLabel("Note text")) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 90.dp)
                        .testTag("pdf_sticky_note_body_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    colorOptions.forEach { colorVal ->
                        val selected = colorArgb == colorVal
                        Box(
                            modifier = Modifier
                                .size(if (selected) 32.dp else 26.dp)
                                .clip(CircleShape)
                                .background(Color(colorVal))
                                .clickable { colorArgb = colorVal },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(title.trim(), body.trim(), colorArgb) },
                enabled = body.isNotBlank() || anchoredQuote.isNotBlank(),
                modifier = Modifier.testTag("pdf_sticky_note_confirm")
            ) {
                Text(if (isAr) "تثبيت الملاحظة" else com.example.core.uiLabel("Pin Note"))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(if (isAr) "إلغاء" else com.example.core.uiLabel("Cancel"))
            }
        }
    )
}

/**
 * In-Document Search modal allowing instant keyword lookup across all extracted/OCR pages
 * with 1-tap navigation directly to any matching PDF page.
 */
@Composable
fun PdfInDocumentSearchDialog(
    initialQuery: String,
    documentName: String,
    pages: List<PdfPageEntity>,
    language: AppLanguage,
    onJumpToPage: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }

    val matches = remember(query, pages) {
        val q = query.trim()
        if (q.length < 2) {
            emptyList()
        } else {
            pages.mapNotNull { page ->
                val idx = page.extractedText.indexOf(q, ignoreCase = true)
                if (idx >= 0) {
                    val start = (idx - 48).coerceAtLeast(0)
                    val end = (idx + q.length + 84).coerceAtMost(page.extractedText.length)
                    val excerpt = page.extractedText.substring(start, end).replace('\n', ' ').trim()
                    page.pageNumber to excerpt
                } else {
                    null
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isAr) "بحث داخل $documentName" else "${com.example.core.uiLabel("Search in")} $documentName",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(if (isAr) "ابحث عن كلمة أو مصطلح..." else "${com.example.core.uiLabel("Search keyword or phrase")}...") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pdf_in_doc_search_input")
                )

                Text(
                    text = if (query.trim().length < 2) {
                        if (isAr) "اكتب حرفين على الأقل للبحث." else "${com.example.core.uiLabel("Enter at least 2 characters")}."
                    } else if (matches.isEmpty()) {
                        if (isAr) "لا توجد نتائج مطابقة في الصفحات المستخرجة." else "${com.example.core.uiLabel("No matches found in indexed pages")}."
                    } else {
                        if (isAr) "النتائج المطابقة: ${matches.size}" else "${com.example.core.uiLabel("Matches found")}: ${matches.size}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider()

                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(matches, key = { it.first }) { (pageNum, excerpt) ->
                        Surface(
                            onClick = {
                                onJumpToPage(pageNum)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = if (isAr) "صفحة $pageNum" else "${com.example.core.uiLabel("Page")} $pageNum",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = excerpt,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(if (isAr) "إغلاق" else com.example.core.uiLabel("Close"))
            }
        }
    )
}
