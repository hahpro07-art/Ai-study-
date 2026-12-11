package com.example.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import com.example.core.PerformanceMonitor
import com.example.domain.pdf.ContinuousPdfStylusMapper
import com.example.domain.pdf.HandwritingToolSettings
import com.example.domain.pdf.NormalizedStrokePoint
import com.example.domain.pdf.PageViewportRect
import com.example.domain.pdf.PdfInteractionMode
import com.example.domain.pdf.PdfZoomAnchorMath
import com.example.domain.pdf.PdfZoomPinchAnchor
import com.example.domain.pdf.StylusHardwareEventBus
import com.example.domain.pdf.StylusHardwareTrigger
import com.example.domain.pdf.StylusPressureEraserController
import com.example.domain.pdf.StylusPressureEraserTransition
import com.example.domain.pdf.StylusShortcutAction
import com.example.domain.pdf.VisiblePageSnapshot
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * Pure-Kotlin input separation & palm-rejection policy for tablet + Huawei M-Pencil writing.
 * Guarantees that stylus strokes are NEVER treated as finger scrolls and resting palms
 * never cancel active stylus strokes or trigger accidental page jumps.
 */
object StylusInputPolicy {
    const val POST_STYLUS_PALM_COOLDOWN_MS = 120L
    const val ACTIVE_STYLUS_HOVER_PALM_WINDOW_MS = 140L

    fun isStylusPointer(type: PointerType): Boolean =
        type == PointerType.Stylus || type == PointerType.Eraser

    /**
     * When multiple pointers are pressed simultaneously:
     * - If at least one Stylus/Eraser pointer is present, all concurrent Touch pointers are
     *   resting palm contacts and MUST be rejected/consumed without canceling the stylus stroke!
     * - Multi-touch pinch/zoom ONLY activates when ALL pressed pointers are non-stylus Touch pointers.
     */
    fun shouldTreatMultiPointerAsPalmWithStylus(pointerTypes: List<PointerType>): Boolean {
        if (pointerTypes.size < 2) return false
        return pointerTypes.any { isStylusPointer(it) }
    }

    /**
     * Suppresses residual palm touches landing immediately after a stylus stroke lifts.
     */
    fun isWithinPostStylusPalmCooldown(nowMs: Long, lastStylusUpMs: Long): Boolean {
        if (lastStylusUpMs <= 0L) return false
        val delta = nowMs - lastStylusUpMs
        return delta in 0L..POST_STYLUS_PALM_COOLDOWN_MS
    }

    /**
     * Stylus writing near the bottom or top margin of a PDF page must NEVER trigger automatic
     * viewport edge scrolling or unexpected page jumping.
     */
    fun allowAutoEdgeScrollForStylus(): Boolean = false
}

/**
 * State holder for the PDF viewport zoom, horizontal pan, and active interaction mode.
 *
 * Non-Clipping Seamless Zoom Architecture:
 * - Each PDF page inside `LazyColumn` is laid out at its true zoomed width & height
 *   (`basePageWidth * zoomScale`, `zoomedWidth / aspectRatio`).
 * - Vertical navigation through the entire zoomed document is handled natively by `LazyColumn`
 *   so the top and bottom of every page are 100% reachable at ANY zoom level (zero clipping!).
 * - Horizontal panning (`panOffsetX`) is clamped strictly to the exact half-overflow of the zoomed
 *   page width relative to the viewport width, so left & right edges are 100% reachable (zero clipping!).
 * - Zoom level is preserved across page scrolls, tool switches, and panel resizes.
 */
@Stable
class PdfGestureState(
    initialMode: PdfInteractionMode = PdfInteractionMode.READ,
    initialZoom: Float = 1f
) {
    var interactionMode by mutableStateOf(initialMode)
    var zoomScale by mutableFloatStateOf(initialZoom.coerceIn(MIN_ZOOM, MAX_ZOOM))
    var panOffsetX by mutableFloatStateOf(0f)
    var panOffsetY by mutableFloatStateOf(0f)
    var viewportWidthPx by mutableFloatStateOf(0f)
    var viewportHeightPx by mutableFloatStateOf(0f)
    var basePageWidthPx by mutableFloatStateOf(0f)
    var isMultiTouchActive by mutableStateOf(false)
    var isStylusWritingActive by mutableStateOf(false)
    var isTextSelectionHandleDragging by mutableStateOf(false)
    var lastStylusContactUpMs: Long = 0L
    var lastStylusHoverOrContactMs: Long = 0L

    fun updateViewportSize(widthPx: Float, heightPx: Float, pageBaseWidthPx: Float = widthPx) {
        if (widthPx > 0f && heightPx > 0f) {
            viewportWidthPx = widthPx
            viewportHeightPx = heightPx
            basePageWidthPx = pageBaseWidthPx.coerceAtLeast(1f)
            clampPanOffsets()
        }
    }

    /**
     * Exact maximum horizontal pan distance so both the left-most and right-most pixels of the
     * zoomed PDF page remain completely reachable inside the viewport with zero cut-off.
     */
    fun computeMaxPanX(targetZoom: Float = zoomScale): Float {
        if (targetZoom <= 1.005f || viewportWidthPx <= 0f) return 0f
        val effectiveBaseW = if (basePageWidthPx > 0f) basePageWidthPx else viewportWidthPx
        val zoomedW = effectiveBaseW * targetZoom
        val edgeMargin = 12f
        return max(0f, (zoomedW - viewportWidthPx) * 0.5f + edgeMargin)
    }

    /**
     * Applies a focal-point-anchored zoom multiplier and horizontal pan delta.
     * Returns the actual applied zoom ratio (`newZoom / oldZoom`) so the caller can compensate
     * vertical `LazyColumn` scroll offset around the pinch centroid.
     */
    fun applyFocalZoomAndPanX(
        zoomMultiplier: Float,
        panDeltaX: Float,
        focalViewportX: Float
    ): Float {
        val oldZoom = zoomScale
        val newZoom = (oldZoom * zoomMultiplier).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val actualRatio = if (oldZoom > 0f) newZoom / oldZoom else 1f
        zoomScale = newZoom

        if (newZoom <= 1.01f) {
            panOffsetX = 0f
            panOffsetY = 0f
        } else {
            val centerX = viewportWidthPx * 0.5f
            val focalOffsetFromCenter = focalViewportX - centerX
            // Keep the page point under the pinch centroid anchored horizontally with zero jump
            val anchoredPanX = panOffsetX * actualRatio + focalOffsetFromCenter * (1f - actualRatio) + panDeltaX
            panOffsetX = anchoredPanX
            clampPanOffsets()
        }
        return actualRatio
    }

    fun applyHorizontalPan(panDeltaX: Float): Float {
        if (zoomScale <= 1.01f) return 0f
        val oldX = panOffsetX
        panOffsetX += panDeltaX
        clampPanOffsets()
        return panOffsetX - oldX
    }

    /**
     * Compatibility helper used by unit tests and viewport resets.
     */
    fun applyZoomAndPan(zoomMultiplier: Float, panDeltaX: Float, panDeltaY: Float) {
        val centerX = viewportWidthPx * 0.5f
        applyFocalZoomAndPanX(zoomMultiplier, panDeltaX, centerX)
        if (zoomScale <= 1.01f) {
            panOffsetY = 0f
        } else {
            panOffsetY = (panOffsetY + panDeltaY).coerceIn(
                -viewportHeightPx * (zoomScale - 1f) * 0.5f,
                viewportHeightPx * (zoomScale - 1f) * 0.5f
            )
        }
    }

    fun setViewportTransform(targetZoom: Float, targetPanX: Float, targetPanY: Float = 0f) {
        zoomScale = targetZoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        panOffsetX = targetPanX
        panOffsetY = 0f
        clampPanOffsets()
    }

    fun resetZoomAndPan() {
        zoomScale = 1f
        panOffsetX = 0f
        panOffsetY = 0f
    }

    fun clampPanOffsets() {
        if (zoomScale <= 1.005f || viewportWidthPx <= 0f) {
            panOffsetX = 0f
            panOffsetY = 0f
            return
        }
        val maxPanX = computeMaxPanX(zoomScale)
        panOffsetX = panOffsetX.coerceIn(-maxPanX, maxPanX)
        panOffsetY = 0f
    }

    companion object {
        const val MIN_ZOOM = 1.0f
        const val MAX_ZOOM = 4.0f
    }
}

@Composable
fun rememberPdfGestureState(
    initialMode: PdfInteractionMode = PdfInteractionMode.READ
): PdfGestureState {
    return remember { PdfGestureState(initialMode = initialMode) }
}

private class ReadDoubleTapTracker {
    var lastTapTimeMs: Long = 0L
    var lastTapPos: Offset = Offset.Unspecified
}

/**
 * Viewport-level gesture controller attached to the **non-scaled outer PDF viewport container**.
 *
 * Key Guarantees:
 * - Coordinates are ALWAYS in stable, unscaled viewport pixels (zero feedback jitter!).
 * - Uses `PointerEventPass.Initial` for 2+ non-stylus fingers so pinch-to-zoom & 2-finger pan
 *   work identically in ALL modes (`READ`, `PEN`, `MARKUP`) without fighting `LazyColumn` or pen.
 * - Preserves focal point (zooms around where the user's fingers touch, NOT screen center!).
 * - Supports smooth 1-finger panning in all directions when zoomed in `READ` mode (and in `PEN`
 *   mode when `palmRejectionStylusOnly == true`, so your finger scrolls/pans while M-Pencil writes!).
 * - Supports quick Double-Tap Zoom toggle (1x <-> 2.1x around tap point) in `READ` mode.
 */
fun Modifier.pdfViewportZoomPanRouter(
    gestureState: PdfGestureState,
    palmRejectionStylusOnly: Boolean = false,
    itemSpacingPx: Float = 4f,
    getVisiblePages: () -> List<VisiblePageSnapshot>,
    onApplyAnchoredScroll: (index: Int, scrollOffsetPx: Int) -> Unit
): Modifier = composed {
    val currentGetVisiblePages by rememberUpdatedState(getVisiblePages)
    val currentOnApplyAnchoredScroll by rememberUpdatedState(onApplyAnchoredScroll)
    val currentPalmRejection by rememberUpdatedState(palmRejectionStylusOnly)
    val currentItemSpacingPx by rememberUpdatedState(itemSpacingPx)
    val readDoubleTapTracker = remember { ReadDoubleTapTracker() }

    this.pointerInput(gestureState) {
        awaitEachGesture {
            var inMultiTouch = false
            var prevCentroid: Offset? = null
            var prevSpan: Float? = null
            var lockedPinchAnchor: PdfZoomPinchAnchor? = null
            var prevSingleTouchPos: Offset? = null
            var singleTouchDownPos: Offset = Offset.Unspecified
            var singleTouchDownTimeMs = 0L
            var singleTouchMaxTravel = 0f
            var singleTouchWasFinger = false

            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.isEmpty()) {
                        // Double-tap zoom in READ mode (quick finger tap — anchored to exact page & tap point!)
                        if (!inMultiTouch &&
                            !gestureState.isTextSelectionHandleDragging &&
                            singleTouchWasFinger &&
                            gestureState.interactionMode == PdfInteractionMode.READ &&
                            singleTouchDownPos != Offset.Unspecified &&
                            singleTouchMaxTravel <= 18f &&
                            (System.currentTimeMillis() - singleTouchDownTimeMs) <= 230L
                        ) {
                            val now = System.currentTimeMillis()
                            val prevTap = readDoubleTapTracker.lastTapPos
                            val prevTime = readDoubleTapTracker.lastTapTimeMs
                            if (prevTap != Offset.Unspecified &&
                                (now - prevTime) in 45L..320L &&
                                hypot(singleTouchDownPos.x - prevTap.x, singleTouchDownPos.y - prevTap.y) <= 64f
                            ) {
                                readDoubleTapTracker.lastTapTimeMs = 0L
                                readDoubleTapTracker.lastTapPos = Offset.Unspecified
                                val tapAnchor = PdfZoomAnchorMath.captureAnchor(
                                    visibleItems = currentGetVisiblePages(),
                                    centroidY = singleTouchDownPos.y,
                                    currentZoom = gestureState.zoomScale
                                )
                                val targetZoom = if (gestureState.zoomScale > 1.25f) 1.0f else 2.1f
                                val mult = targetZoom / gestureState.zoomScale.coerceAtLeast(0.5f)
                                gestureState.applyFocalZoomAndPanX(
                                    zoomMultiplier = mult,
                                    panDeltaX = 0f,
                                    focalViewportX = singleTouchDownPos.x
                                )
                                if (targetZoom <= 1.01f) {
                                    gestureState.resetZoomAndPan()
                                }
                                if (tapAnchor != null) {
                                    val anchored = PdfZoomAnchorMath.computeAnchoredScrollPosition(
                                        anchor = tapAnchor,
                                        newZoom = gestureState.zoomScale,
                                        targetViewportY = singleTouchDownPos.y,
                                        itemSpacingPx = currentItemSpacingPx
                                    )
                                    currentOnApplyAnchoredScroll(
                                        anchored.firstVisibleItemIndex,
                                        anchored.firstVisibleItemScrollOffset
                                    )
                                }
                            } else {
                                readDoubleTapTracker.lastTapTimeMs = now
                                readDoubleTapTracker.lastTapPos = singleTouchDownPos
                            }
                        }
                        break
                    }

                    // Stylus palm rejection: if a stylus/eraser is actively pressed, hovering in-range (NOT Exit),
                    // or within post-stylus cooldown, never treat resting palm touches as multi-touch zoom or pan.
                    // Crucial: on PointerEventType.Exit (pen lifted/removed from tablet), immediately clear
                    // lastStylusHoverOrContactMs so finger scrolling, pinch-zoom & navigation stay 100% responsive!
                    val nowZoomMs = System.currentTimeMillis()
                    val isExitEvent = event.type == PointerEventType.Exit
                    val hasActiveStylus = !isExitEvent && event.changes.any {
                        (it.type == PointerType.Stylus || it.type == PointerType.Eraser) &&
                            (it.pressed || event.type == PointerEventType.Move || event.type == PointerEventType.Enter)
                    }
                    if (hasActiveStylus) {
                        gestureState.lastStylusHoverOrContactMs = nowZoomMs
                    } else if (isExitEvent) {
                        gestureState.lastStylusHoverOrContactMs = 0L
                    }
                    val withinHoverWindow = gestureState.lastStylusHoverOrContactMs > 0L &&
                        (nowZoomMs - gestureState.lastStylusHoverOrContactMs) in 0L..StylusInputPolicy.ACTIVE_STYLUS_HOVER_PALM_WINDOW_MS
                    val inStylusOrCooldown = hasActiveStylus ||
                        gestureState.isStylusWritingActive ||
                        (pressed.size < 2 && withinHoverWindow) ||
                        StylusInputPolicy.isWithinPostStylusPalmCooldown(
                            nowMs = nowZoomMs,
                            lastStylusUpMs = gestureState.lastStylusContactUpMs
                        )
                    if (inStylusOrCooldown) {
                        if (inMultiTouch || gestureState.isMultiTouchActive) {
                            inMultiTouch = false
                            gestureState.isMultiTouchActive = false
                            prevCentroid = null
                            prevSpan = null
                            lockedPinchAnchor = null
                        }
                        prevSingleTouchPos = null
                        singleTouchWasFinger = false
                        continue
                    }

                    // 1. TWO OR MORE FINGERS -> SMOOTH MULTI-PAGE FOCAL-POINT PINCH-TO-ZOOM & 2-FINGER PAN
                    if (pressed.size >= 2) {
                        val centroid = computeCentroid(pressed)
                        val span = computeAverageSpan(pressed, centroid)

                        if (!inMultiTouch) {
                            inMultiTouch = true
                            gestureState.isMultiTouchActive = true
                            prevSingleTouchPos = null
                            singleTouchWasFinger = false
                            // Lock exact page & vertical fraction under the fingers at pinch start!
                            lockedPinchAnchor = PdfZoomAnchorMath.captureAnchor(
                                visibleItems = currentGetVisiblePages(),
                                centroidY = centroid.y,
                                currentZoom = gestureState.zoomScale
                            )
                        }

                        val oldCentroid = prevCentroid
                        val oldSpan = prevSpan
                        if (oldCentroid != null && oldSpan != null && oldSpan > 12f && span > 12f) {
                            val rawZoomDelta = (span / oldSpan).coerceIn(0.84f, 1.18f)
                            val zoomDelta = if (abs(rawZoomDelta - 1f) < 0.0018f) 1f else rawZoomDelta
                            val panDelta = centroid - oldCentroid

                            gestureState.applyFocalZoomAndPanX(
                                zoomMultiplier = zoomDelta,
                                panDeltaX = panDelta.x,
                                focalViewportX = centroid.x
                            )

                            val anchor = lockedPinchAnchor ?: PdfZoomAnchorMath.captureAnchor(
                                visibleItems = currentGetVisiblePages(),
                                centroidY = centroid.y,
                                currentZoom = gestureState.zoomScale
                            ).also { lockedPinchAnchor = it }

                            if (anchor != null) {
                                val anchored = PdfZoomAnchorMath.computeAnchoredScrollPosition(
                                    anchor = anchor,
                                    newZoom = gestureState.zoomScale,
                                    targetViewportY = centroid.y,
                                    itemSpacingPx = currentItemSpacingPx
                                )
                                currentOnApplyAnchoredScroll(
                                    anchored.firstVisibleItemIndex,
                                    anchored.firstVisibleItemScrollOffset
                                )
                            }
                        }

                        prevCentroid = centroid
                        prevSpan = span
                        pressed.forEach { it.consume() }
                        continue
                    }

                    // After multi-touch started, swallow remaining single finger until all fingers lift
                    if (inMultiTouch) {
                        prevCentroid = null
                        prevSpan = null
                        lockedPinchAnchor = null
                        pressed.forEach { it.consume() }
                        continue
                    }

                    // 2. SINGLE FINGER PAN:
                    // Active in READ and PEN modes (finger is strictly reserved for navigation, zoom & text selection;
                    // M-Pencil handles handwriting!). Suppressed whenever dragging a text selection handle.
                    val allowFingerNavigation = !gestureState.isTextSelectionHandleDragging &&
                        (gestureState.interactionMode == PdfInteractionMode.READ ||
                            gestureState.interactionMode == PdfInteractionMode.PEN)

                    if (allowFingerNavigation) {
                        val primary = pressed.first()
                        if (singleTouchDownPos == Offset.Unspecified) {
                            singleTouchDownPos = primary.position
                            singleTouchDownTimeMs = System.currentTimeMillis()
                            singleTouchMaxTravel = 0f
                            singleTouchWasFinger = primary.type == PointerType.Touch
                        } else {
                            val d = hypot(
                                primary.position.x - singleTouchDownPos.x,
                                primary.position.y - singleTouchDownPos.y
                            )
                            singleTouchMaxTravel = max(singleTouchMaxTravel, d)
                        }

                        if (gestureState.zoomScale > 1.01f) {
                            val prevPos = prevSingleTouchPos
                            if (prevPos != null && primary.positionChanged()) {
                                val dx = primary.position.x - prevPos.x
                                val dy = primary.position.y - prevPos.y
                                if (abs(dx) > 0.25f) {
                                    gestureState.applyHorizontalPan(dx)
                                    // Consume only when predominantly horizontal so LazyColumn keeps smooth vertical scroll
                                    if (abs(dx) > abs(dy) * 1.35f) {
                                        primary.consume()
                                    }
                                }
                            }
                            prevSingleTouchPos = primary.position
                        } else {
                            prevSingleTouchPos = null
                        }
                    } else {
                        prevSingleTouchPos = null
                    }
                }
            } finally {
                if (inMultiTouch || gestureState.isMultiTouchActive) {
                    gestureState.isMultiTouchActive = false
                }
            }
        }
    }
}

private class StylusDoubleTapTracker {
    var lastTapTimeMs: Long = 0L
    var lastTapPos: Offset = Offset.Unspecified
}

/**
 * Single-page drawing, markup, hover cursor & stylus shortcut gesture router attached directly
 * to the unbordered PDF page `Image` coordinate space (0px offset!).
 *
 * Key Guarantees:
 * 1. **Exact Dot / Period (`النقطة`) Precision**: Any quick tap with travel `<= 6.5px` collapses
 *    cleanly to the exact `DOWN` nib coordinate via [onSingleTapDot], preventing unintended tiny
 *    slashes from pen lift-off jitter and ensuring every Arabic diacritic/period renders reliably!
 * 2. **Hardware Stylus Palm Rejection**:
 *    - When a stylus is touching, simultaneous palm `Touch` pointers are ignored.
 *    - When `handwritingSettings.palmRejectionStylusOnly == true`, finger touches never start ink
 *      strokes at all (letting fingers scroll & pan while M-Pencil writes!).
 * 3. **Automatic `PointerType.Eraser` Detection** (Huawei MatePad M-Pencil OS double-tap to eraser!):
 *    Notifies [onHardwareEraserActive] when the stylus reports `PointerType.Eraser`.
 * 4. **Stylus Tilt & Hover Cursor**: Reads hardware tilt from [StylusHardwareEventBus] and tracks
 *    stylus hover moves (`PointerEventType.Move` while unpressed) via [onStylusHover].
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.pdfPageGestureRouter(
    gestureState: PdfGestureState,
    pageNumber: Int,
    handwritingSettings: HandwritingToolSettings = HandwritingToolSettings(),
    onPageActivated: (Int) -> Unit = {},
    onHardwareEraserActive: (Boolean) -> Unit = {},
    onStrokeStart: (NormalizedStrokePoint) -> Unit = {},
    onStrokeMove: (NormalizedStrokePoint) -> Unit = {},
    onSingleTapDot: (NormalizedStrokePoint) -> Unit = {},
    onStrokeEnd: () -> Unit = {},
    onStrokeCancel: () -> Unit = {},
    onStylusHover: (NormalizedStrokePoint?) -> Unit = {},
    onMarkupStart: (NormalizedStrokePoint) -> Unit = {},
    onMarkupMove: (NormalizedStrokePoint) -> Unit = {},
    onMarkupEnd: (NormalizedStrokePoint, NormalizedStrokePoint) -> Unit = { _, _ -> },
    onStylusTrigger: (StylusHardwareTrigger) -> Unit = {}
): Modifier = composed {
    val latestSettings by rememberUpdatedState(handwritingSettings)
    val latestOnPageActivated by rememberUpdatedState(onPageActivated)
    val latestOnHardwareEraser by rememberUpdatedState(onHardwareEraserActive)
    val latestOnStrokeStart by rememberUpdatedState(onStrokeStart)
    val latestOnStrokeMove by rememberUpdatedState(onStrokeMove)
    val latestOnSingleTapDot by rememberUpdatedState(onSingleTapDot)
    val latestOnStrokeEnd by rememberUpdatedState(onStrokeEnd)
    val latestOnStrokeCancel by rememberUpdatedState(onStrokeCancel)
    val latestOnStylusHover by rememberUpdatedState(onStylusHover)
    val latestOnMarkupStart by rememberUpdatedState(onMarkupStart)
    val latestOnMarkupMove by rememberUpdatedState(onMarkupMove)
    val latestOnMarkupEnd by rememberUpdatedState(onMarkupEnd)
    val latestOnStylusTrigger by rememberUpdatedState(onStylusTrigger)
    val stylusTracker = remember(pageNumber) { StylusDoubleTapTracker() }

    this
        // Hover cursor tracking for Huawei M-Pencil / S-Pen (zero interference with strokes)
        .pointerInput(pageNumber) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val hoverChange = event.changes.firstOrNull {
                        !it.pressed && (it.type == PointerType.Stylus || it.type == PointerType.Eraser)
                    }
                    when (event.type) {
                        PointerEventType.Move, PointerEventType.Enter -> {
                            if (hoverChange != null) {
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                latestOnStylusHover(
                                    NormalizedStrokePoint(
                                        x = (hoverChange.position.x / w).coerceIn(0f, 1f),
                                        y = (hoverChange.position.y / h).coerceIn(0f, 1f),
                                        pressure = 1f,
                                        tilt = StylusHardwareEventBus.latestHardwareTilt
                                    )
                                )
                            } else if (event.changes.any { it.pressed }) {
                                latestOnStylusHover(null)
                            }
                        }
                        PointerEventType.Exit, PointerEventType.Press -> {
                            latestOnStylusHover(null)
                        }
                        else -> Unit
                    }
                }
            }
        }
        .pointerInput(gestureState, pageNumber) {
            awaitEachGesture {
                var activePointerId: PointerId? = null
                var activePointerIsStylus = false
                var activePointerIsHardwareEraser = false
                var activeSingleStrokeStarted = false
                var activeMarkupStarted = false
                var pageActivatedDispatched = false
                var gestureDownTimeMs = 0L
                var startLocalPos = Offset.Zero
                var startNormalizedPt = NormalizedStrokePoint(0f, 0f, 1f)
                var lastNormalizedPt = NormalizedStrokePoint(0f, 0f, 1f)
                var maxSingleFingerTravelPx = 0f

                fun finishOrCancelStrokeOnMultiTouch() {
                    if (activeSingleStrokeStarted) {
                        if (maxSingleFingerTravelPx <= MULTI_TOUCH_CANCEL_THRESHOLD_PX) {
                            latestOnStrokeCancel()
                        } else {
                            latestOnStrokeEnd()
                        }
                        activeSingleStrokeStarted = false
                    }
                    if (activeMarkupStarted) {
                        activeMarkupStarted = false
                    }
                    if (activePointerIsHardwareEraser) {
                        activePointerIsHardwareEraser = false
                        latestOnHardwareEraser(false)
                    }
                    activePointerId = null
                }

                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val nowMs = System.currentTimeMillis()
                    val pressed = event.changes.filter { it.pressed }

                    if (pressed.isEmpty()) {
                        val wasCanceledByOs = gestureDownTimeMs > 0L && (
                            StylusHardwareEventBus.lastFullCancelTimeMs >= gestureDownTimeMs ||
                                (!activePointerIsStylus && StylusHardwareEventBus.lastPalmCancelTimeMs >= gestureDownTimeMs)
                            )
                        if (wasCanceledByOs) {
                            if (activeSingleStrokeStarted || activeMarkupStarted) {
                                latestOnStrokeCancel()
                                activeSingleStrokeStarted = false
                                activeMarkupStarted = false
                            }
                            if (activePointerIsHardwareEraser) {
                                activePointerIsHardwareEraser = false
                                latestOnHardwareEraser(false)
                            }
                            break
                        }

                        val tapDurationMs = if (gestureDownTimeMs > 0L) nowMs - gestureDownTimeMs else 9999L
                        val wasQuickStylusTap = activePointerIsStylus &&
                            latestSettings.enableCanvasStylusDoubleTap &&
                            tapDurationMs <= STYLUS_TAP_MAX_DURATION_MS &&
                            maxSingleFingerTravelPx <= STYLUS_TAP_MAX_TRAVEL_PX

                        if (wasQuickStylusTap) {
                            val prevPos = stylusTracker.lastTapPos
                            val prevTime = stylusTracker.lastTapTimeMs
                            val isDoubleTap = prevPos != Offset.Unspecified &&
                                (nowMs - prevTime) in 35L..STYLUS_DOUBLE_TAP_WINDOW_MS &&
                                hypot(startLocalPos.x - prevPos.x, startLocalPos.y - prevPos.y) <= STYLUS_DOUBLE_TAP_SLOP_PX

                            if (isDoubleTap) {
                                stylusTracker.lastTapTimeMs = 0L
                                stylusTracker.lastTapPos = Offset.Unspecified
                                if (activeSingleStrokeStarted) {
                                    latestOnStrokeCancel()
                                    activeSingleStrokeStarted = false
                                }
                                activeMarkupStarted = false
                                if (activePointerIsHardwareEraser) {
                                    activePointerIsHardwareEraser = false
                                    latestOnHardwareEraser(false)
                                }
                                latestOnStylusTrigger(StylusHardwareTrigger.DOUBLE_TAP)
                                break
                            } else {
                                stylusTracker.lastTapTimeMs = nowMs
                                stylusTracker.lastTapPos = startLocalPos
                            }
                        }

                        if (activeSingleStrokeStarted) {
                            // DOT / PERIOD PRECISION FIX:
                            // If total nib travel was tiny (quick dot/diacritic tap), snap cleanly
                            // to the exact initial nib contact point to prevent lift-off micro-slashes!
                            if (maxSingleFingerTravelPx <= DOT_TAP_SNAP_TRAVEL_PX && tapDurationMs <= DOT_TAP_MAX_DURATION_MS) {
                                latestOnSingleTapDot(startNormalizedPt)
                            }
                            latestOnStrokeEnd()
                            activeSingleStrokeStarted = false
                        }
                        if (activeMarkupStarted) {
                            latestOnMarkupEnd(startNormalizedPt, lastNormalizedPt)
                            activeMarkupStarted = false
                        }
                        if (activePointerIsHardwareEraser) {
                            activePointerIsHardwareEraser = false
                            latestOnHardwareEraser(false)
                        }
                        break
                    }

                    // Check for Stylus/Eraser priority (hardware palm rejection!)
                    val stylusPointer = pressed.firstOrNull {
                        it.type == PointerType.Stylus || it.type == PointerType.Eraser
                    }

                    // In READ mode, still track quick stylus taps so optional canvas double-tap works
                    if (gestureState.interactionMode == PdfInteractionMode.READ) {
                        if (!pageActivatedDispatched) {
                            pageActivatedDispatched = true
                            latestOnPageActivated(pageNumber)
                        }
                        if (stylusPointer != null) {
                            if (activePointerId == null) {
                                activePointerId = stylusPointer.id
                                activePointerIsStylus = true
                                gestureDownTimeMs = nowMs
                                startLocalPos = stylusPointer.position
                                maxSingleFingerTravelPx = 0f
                            } else if (stylusPointer.id == activePointerId) {
                                val travel = hypot(
                                    stylusPointer.position.x - startLocalPos.x,
                                    stylusPointer.position.y - startLocalPos.y
                                )
                                maxSingleFingerTravelPx = max(maxSingleFingerTravelPx, travel)
                            }
                        }
                        continue
                    }

                    // If viewport router took over multi-touch pinch-to-zoom (and no stylus is actively writing), abort tentative finger stroke
                    if (gestureState.isMultiTouchActive && !activePointerIsStylus) {
                        finishOrCancelStrokeOnMultiTouch()
                        continue
                    }

                    if (stylusPointer == null && pressed.size >= 2) {
                        finishOrCancelStrokeOnMultiTouch()
                        continue
                    }

                    // Stylus-Only Palm Rejection mode: in PEN mode, let fingers scroll/pan instead of drawing!
                    if (gestureState.interactionMode == PdfInteractionMode.PEN &&
                        latestSettings.palmRejectionStylusOnly &&
                        stylusPointer == null &&
                        !activePointerIsStylus
                    ) {
                        continue
                    }

                    // Pick the tracked pointer (preferring stylus if present)
                    val primary: PointerInputChange = when {
                        activePointerId != null -> {
                            pressed.firstOrNull { it.id == activePointerId }
                                ?: if (stylusPointer != null) {
                                    // If a palm finger was just canceled as the stylus arrived, cancel the palm stroke first
                                    if (!activePointerIsStylus && activeSingleStrokeStarted) {
                                        latestOnStrokeCancel()
                                        activeSingleStrokeStarted = false
                                    }
                                    activePointerId = stylusPointer.id
                                    activePointerIsStylus = true
                                    gestureDownTimeMs = nowMs
                                    stylusPointer
                                } else {
                                    val wasPalmCancel = gestureDownTimeMs > 0L && (
                                        StylusHardwareEventBus.lastFullCancelTimeMs >= gestureDownTimeMs ||
                                            (!activePointerIsStylus && StylusHardwareEventBus.lastPalmCancelTimeMs >= gestureDownTimeMs)
                                        )
                                    if (wasPalmCancel) {
                                        if (activeSingleStrokeStarted || activeMarkupStarted) {
                                            latestOnStrokeCancel()
                                            activeSingleStrokeStarted = false
                                            activeMarkupStarted = false
                                        }
                                    } else {
                                        if (activeSingleStrokeStarted) {
                                            latestOnStrokeEnd()
                                            activeSingleStrokeStarted = false
                                        }
                                        if (activeMarkupStarted) {
                                            latestOnMarkupEnd(startNormalizedPt, lastNormalizedPt)
                                            activeMarkupStarted = false
                                        }
                                    }
                                    if (activePointerIsHardwareEraser) {
                                        activePointerIsHardwareEraser = false
                                        latestOnHardwareEraser(false)
                                    }
                                    break
                                }
                        }
                        stylusPointer != null -> {
                            activePointerId = stylusPointer.id
                            activePointerIsStylus = true
                            gestureDownTimeMs = nowMs
                            stylusPointer
                        }
                        else -> {
                            val first = pressed.first()
                            if (first.isConsumed) continue
                            activePointerId = first.id
                            activePointerIsStylus = false
                            gestureDownTimeMs = nowMs
                            first
                        }
                    }

                    if (!pageActivatedDispatched) {
                        pageActivatedDispatched = true
                        latestOnPageActivated(pageNumber)
                    }

                    val widthPx = size.width.toFloat().coerceAtLeast(1f)
                    val heightPx = size.height.toFloat().coerceAtLeast(1f)
                    val activeSettings = latestSettings
                    val currentTilt = if (activePointerIsStylus) StylusHardwareEventBus.latestHardwareTilt else 0f

                    fun toNormalized(pos: Offset, pressureVal: Float): NormalizedStrokePoint =
                        NormalizedStrokePoint(
                            x = (pos.x / widthPx).coerceIn(0f, 1f),
                            y = (pos.y / heightPx).coerceIn(0f, 1f),
                            pressure = activeSettings.applyPenPressureSensitivity(pressureVal),
                            tilt = currentTilt
                        )

                    val currentPressure = primary.pressure
                    val normPoint = toNormalized(primary.position, currentPressure)

                    when (gestureState.interactionMode) {
                        PdfInteractionMode.PEN -> {
                            if (!activeSingleStrokeStarted) {
                                val isHwEraser = primary.type == PointerType.Eraser
                                activePointerIsHardwareEraser = isHwEraser
                                latestOnHardwareEraser(isHwEraser)

                                activeSingleStrokeStarted = true
                                startLocalPos = primary.position
                                startNormalizedPt = normPoint
                                maxSingleFingerTravelPx = 0f
                                latestOnStylusHover(null)
                                latestOnStrokeStart(normPoint)
                            } else {
                                val historical = primary.historical
                                if (historical.isNotEmpty()) {
                                    val prevPressure = lastNormalizedPt.pressure
                                    val hCount = historical.size
                                    for (idx in 0 until hCount) {
                                        val h = historical[idx]
                                        val frac = (idx + 1).toFloat() / (hCount + 1).toFloat()
                                        val interpPressure = prevPressure + (currentPressure - prevPressure) * frac
                                        val hNorm = toNormalized(h.position, interpPressure)
                                        val travel = hypot(
                                            h.position.x - startLocalPos.x,
                                            h.position.y - startLocalPos.y
                                        )
                                        maxSingleFingerTravelPx = max(maxSingleFingerTravelPx, travel)
                                        latestOnStrokeMove(hNorm)
                                        lastNormalizedPt = hNorm
                                    }
                                }
                                val travel = hypot(
                                    primary.position.x - startLocalPos.x,
                                    primary.position.y - startLocalPos.y
                                )
                                maxSingleFingerTravelPx = max(maxSingleFingerTravelPx, travel)
                                if (primary.positionChanged()) {
                                    latestOnStrokeMove(normPoint)
                                }
                            }
                            lastNormalizedPt = normPoint
                            primary.consume()
                        }

                        PdfInteractionMode.MARKUP -> {
                            if (!activeMarkupStarted) {
                                activeMarkupStarted = true
                                startLocalPos = primary.position
                                startNormalizedPt = normPoint
                                lastNormalizedPt = normPoint
                                latestOnMarkupStart(normPoint)
                            } else {
                                lastNormalizedPt = normPoint
                                if (primary.positionChanged()) {
                                    latestOnMarkupMove(normPoint)
                                }
                            }
                            primary.consume()
                        }

                        PdfInteractionMode.READ -> Unit
                    }
                }
            }
        }
}

/**
 * Document/viewport-level Continuous Cross-Page Stylus & Markup Dispatcher.
 *
 * Mounted ONCE on the outer container wrapping the continuous PDF `LazyColumn` (underneath
 * the floating toolbar overlay so toolbar taps remain untouched).
 *
 * Solves per-page pointer capture isolation completely:
 * - Tracks an active stylus/pen gesture continuously from DOWN -> MOVE -> UP across ALL visible pages.
 * - Maps every pointer sample (including 120Hz `primary.historical` samples) via [ContinuousPdfStylusMapper]
 *   using live viewport page bounds that already incorporate zoomScale, panOffsetX, and LazyColumn scroll.
 * - When a stroke crosses from page N into page N+1 (or N-1) without lifting the pen:
 *   1. Interpolates the exact boundary exit point on page N (`y = 1.0f` or `0.0f`), appends it, and commits
 *      page N's stroke segment to page N (`onStrokeEnd(pageN)`).
 *   2. Immediately opens a seamless continuation segment on page N+1 at the exact boundary entry point
 *      (`y = 0.0f` or `1.0f`) with identical pressure/tilt/tool state (`onStrokeStart(pageN+1, entry)`).
 *   3. Zero pen lift required, zero duplicate ink across pages, zero stroke pinning to page N's bottom edge!
 * - Also supports continuous cross-page erasing, subtle auto-edge-scroll near viewport top/bottom edges,
 *   hardware palm rejection (letting fingers scroll LazyColumn freely), 2-finger pinch protection,
 *   stylus hover across all pages, and M-Pencil barrel/double-tap triggers.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.pdfDocumentStylusDispatcher(
    gestureState: PdfGestureState,
    handwritingSettings: HandwritingToolSettings,
    allowCrossPageContinuation: Boolean,
    getVisiblePageRects: () -> List<PageViewportRect>,
    onAutoEdgeScroll: (deltaPx: Float) -> Unit,
    onPageActivated: (pageNumber: Int) -> Unit,
    onStylusTrigger: (StylusHardwareTrigger) -> Unit,
    onHardwareEraserActive: (Boolean) -> Unit,
    onSingleTapDot: (pageNumber: Int, point: NormalizedStrokePoint) -> Unit,
    onStylusHover: (pageNumber: Int, point: NormalizedStrokePoint?) -> Unit,
    onStrokeStart: (pageNumber: Int, point: NormalizedStrokePoint) -> Unit,
    onStrokeMove: (pageNumber: Int, point: NormalizedStrokePoint) -> Unit,
    onStrokeEnd: (pageNumber: Int) -> Unit,
    onStrokeCancel: () -> Unit,
    onMarkupStart: (pageNumber: Int, point: NormalizedStrokePoint) -> Unit,
    onMarkupMove: (pageNumber: Int, point: NormalizedStrokePoint) -> Unit,
    onMarkupEnd: (pageNumber: Int, startPoint: NormalizedStrokePoint, endPoint: NormalizedStrokePoint) -> Unit,
    onStylusContactStarted: () -> Unit = {}
): Modifier = composed {
    val latestSettings by rememberUpdatedState(handwritingSettings)
    val latestAllowCrossPage by rememberUpdatedState(allowCrossPageContinuation)
    val latestGetRects by rememberUpdatedState(getVisiblePageRects)
    val latestOnAutoEdgeScroll by rememberUpdatedState(onAutoEdgeScroll)
    val latestOnPageActivated by rememberUpdatedState(onPageActivated)
    val latestOnStylusTrigger by rememberUpdatedState(onStylusTrigger)
    val latestOnHardwareEraser by rememberUpdatedState(onHardwareEraserActive)
    val latestOnSingleTapDot by rememberUpdatedState(onSingleTapDot)
    val latestOnStylusHover by rememberUpdatedState(onStylusHover)
    val latestOnStrokeStart by rememberUpdatedState(onStrokeStart)
    val latestOnStrokeMove by rememberUpdatedState(onStrokeMove)
    val latestOnStrokeEnd by rememberUpdatedState(onStrokeEnd)
    val latestOnStrokeCancel by rememberUpdatedState(onStrokeCancel)
    val latestOnMarkupStart by rememberUpdatedState(onMarkupStart)
    val latestOnMarkupMove by rememberUpdatedState(onMarkupMove)
    val latestOnMarkupEnd by rememberUpdatedState(onMarkupEnd)
    val latestOnStylusContactStarted by rememberUpdatedState(onStylusContactStarted)

    var lastStylusTapUpTimeMs by remember { mutableStateOf(0L) }
    var lastStylusTapUpPos by remember { mutableStateOf(Offset.Zero) }
    var lastStylusTapDownTimeMs by remember { mutableStateOf(0L) }
    var lastHoveredPage by remember { mutableStateOf<Int?>(null) }
    val pressureEraserController = remember { StylusPressureEraserController() }

    this.pointerInput(gestureState) {
        awaitPointerEventScope {
            var activeStrokeStarted = false
            var activeMarkupStarted = false
            var strokeCancelledByMultiTouch = false
            var currentPageNumber: Int? = null
            var activePointerId: PointerId? = null
            var activePointerWasStylus = false
            var startViewportPos = Offset.Zero
            var lastViewportPos = Offset.Zero
            var startNormalizedPt: NormalizedStrokePoint? = null
            var lastNormalizedPt: NormalizedStrokePoint? = null
            var strokeStartTimeMs = 0L
            var maxTravelPx = 0f
            var barrelButtonWasDown = false
            var barrelTriggeredThisGesture = false
            var longPressTriggeredThisGesture = false
            var lastEraserDispatchState = false
            var lastTelemetryReportMs = 0L
            val ignoredPalmPointerIds = HashSet<PointerId>()

            fun resetActiveStrokeState() {
                activeStrokeStarted = false
                activeMarkupStarted = false
                strokeCancelledByMultiTouch = false
                currentPageNumber = null
                activePointerId = null
                activePointerWasStylus = false
                startNormalizedPt = null
                lastNormalizedPt = null
                maxTravelPx = 0f
                barrelTriggeredThisGesture = false
                longPressTriggeredThisGesture = false
                gestureState.isStylusWritingActive = false
            }

            try {
                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                    val changes = event.changes
                    val isExitEvent = event.type == PointerEventType.Exit
                    val rawPressedChanges = changes.filter { it.pressed }

                    // Prune lifted pointers from ignoredPalmPointerIds without allocating temporary HashSets
                    if (ignoredPalmPointerIds.isNotEmpty()) {
                        if (rawPressedChanges.isEmpty()) {
                            ignoredPalmPointerIds.clear()
                        } else {
                            val iter = ignoredPalmPointerIds.iterator()
                            while (iter.hasNext()) {
                                val trackedId = iter.next()
                                var stillPressed = false
                                for (c in rawPressedChanges) {
                                    if (c.id == trackedId) {
                                        stillPressed = true
                                        break
                                    }
                                }
                                if (!stillPressed) iter.remove()
                            }
                        }
                    }

                    val hoverStylus = changes.firstOrNull {
                        !it.pressed && StylusInputPolicy.isStylusPointer(it.type)
                    }
                    val activeHoverStylus = if (isExitEvent) null else hoverStylus
                    val pressedStylus = rawPressedChanges.firstOrNull {
                        StylusInputPolicy.isStylusPointer(it.type)
                    }

                    if (isExitEvent && hoverStylus != null && pressedStylus == null) {
                        // Pen pulled away or detached from tablet -> immediately release finger scroll & navigation!
                        gestureState.lastStylusHoverOrContactMs = 0L
                    } else if (activeHoverStylus != null || pressedStylus != null) {
                        val nowStylusMs = System.currentTimeMillis()
                        gestureState.lastStylusHoverOrContactMs = nowStylusMs
                        gestureState.isMultiTouchActive = false

                        // CRITICAL PALM-FIRST PREEMPTION:
                        // If a stylus is pressed OR actively hovering over the page (not 2-finger pinch with pen aside),
                        // reject concurrent non-stylus palm pointers without interrupting M-Pencil strokes.
                        val shouldPreemptTouch = pressedStylus != null || rawPressedChanges.size == 1
                        if (shouldPreemptTouch && rawPressedChanges.isNotEmpty()) {
                            for (c in rawPressedChanges) {
                                if (!StylusInputPolicy.isStylusPointer(c.type)) {
                                    ignoredPalmPointerIds.add(c.id)
                                    c.consume()
                                }
                            }
                            if (!activePointerWasStylus && (activeStrokeStarted || activeMarkupStarted || activePointerId != null)) {
                                if (activeStrokeStarted || activeMarkupStarted) {
                                    latestOnStrokeCancel()
                                }
                                resetActiveStrokeState()
                            }
                        }
                    }

                    // Consume any known resting-palm pointers still on the glass
                    if (ignoredPalmPointerIds.isNotEmpty()) {
                        for (c in rawPressedChanges) {
                            if (c.id in ignoredPalmPointerIds) {
                                c.consume()
                            }
                        }
                    }

                    val pressedChanges = if (ignoredPalmPointerIds.isEmpty()) {
                        rawPressedChanges
                    } else {
                        rawPressedChanges.filterNot { it.id in ignoredPalmPointerIds }
                    }

                    // Stylus hover across ALL visible pages
                    if (event.type == PointerEventType.Move ||
                        event.type == PointerEventType.Enter ||
                        isExitEvent
                    ) {
                        if (hoverStylus != null) {
                            val hoverIsHwEraser = hoverStylus.type == PointerType.Eraser
                            if (hoverIsHwEraser != lastEraserDispatchState && !activeStrokeStarted) {
                                lastEraserDispatchState = hoverIsHwEraser
                                latestOnHardwareEraser(hoverIsHwEraser)
                            }
                            if (isExitEvent) {
                                lastHoveredPage?.let { p -> latestOnStylusHover(p, null) }
                                lastHoveredPage = null
                            } else {
                                val rects = latestGetRects()
                                val mapped = ContinuousPdfStylusMapper.mapViewportToPage(
                                    vx = hoverStylus.position.x,
                                    vy = hoverStylus.position.y,
                                    visiblePages = rects,
                                    activePageHint = lastHoveredPage,
                                    pressure = 0.5f,
                                    tilt = StylusHardwareEventBus.latestHardwareTilt,
                                    horizontalTolerancePx = 64f
                                )
                                if (mapped != null) {
                                    if (lastHoveredPage != null && lastHoveredPage != mapped.pageNumber) {
                                        latestOnStylusHover(lastHoveredPage!!, null)
                                    }
                                    lastHoveredPage = mapped.pageNumber
                                    latestOnStylusHover(mapped.pageNumber, mapped.point)
                                } else {
                                    lastHoveredPage?.let { p -> latestOnStylusHover(p, null) }
                                    lastHoveredPage = null
                                }
                            }
                            if (pressedChanges.isEmpty() && !activeStrokeStarted && !activeMarkupStarted) {
                                continue
                            }
                        }
                    }

                    val hasStylusAlongsidePalm = rawPressedChanges.size >= 2 && pressedStylus != null

                    if (hasStylusAlongsidePalm) {
                        // CRITICAL PALM REJECTION: consume all resting Touch (palm) pointers so
                        // LazyColumn NEVER scrolls or flings and the active M-Pencil stroke NEVER cancels!
                        for (c in rawPressedChanges) {
                            if (!StylusInputPolicy.isStylusPointer(c.type)) {
                                ignoredPalmPointerIds.add(c.id)
                                c.consume()
                            }
                        }
                    } else if ((pressedChanges.size >= 2 || gestureState.isMultiTouchActive) && pressedStylus == null) {
                        // True multi-finger pinch/pan (no stylus present): cancel accidental finger touch-down stroke cleanly
                        if (activeStrokeStarted || activeMarkupStarted) {
                            if (maxTravelPx < MULTI_TOUCH_CANCEL_THRESHOLD_PX) {
                                latestOnStrokeCancel()
                                strokeCancelledByMultiTouch = true
                            } else {
                                val activePage = currentPageNumber
                                if (activeStrokeStarted && activePage != null) {
                                    latestOnStrokeEnd(activePage)
                                } else if (activeMarkupStarted && activePage != null) {
                                    val s = startNormalizedPt
                                    val e = lastNormalizedPt
                                    if (s != null && e != null) latestOnMarkupEnd(activePage, s, e)
                                }
                            }
                            activeStrokeStarted = false
                            activeMarkupStarted = false
                        }
                        if (pressedChanges.isEmpty()) {
                            resetActiveStrokeState()
                        }
                        continue
                    }

                    // Active pointer(s) lifted -> finish current page's stroke segment cleanly
                    if (pressedChanges.isEmpty() || (activePointerWasStylus && pressedStylus == null)) {
                        val activePage = currentPageNumber
                        if (!strokeCancelledByMultiTouch && activePage != null) {
                            val elapsedMs = (System.currentTimeMillis() - strokeStartTimeMs).coerceAtLeast(0L)
                            if (activeStrokeStarted) {
                                val settings = latestSettings
                                val isQuickTapDot = maxTravelPx <= DOT_TAP_SNAP_TRAVEL_PX &&
                                    elapsedMs <= DOT_TAP_MAX_DURATION_MS
                                if (isQuickTapDot && startNormalizedPt != null) {
                                    latestOnSingleTapDot(activePage, startNormalizedPt!!)
                                }
                                latestOnStrokeEnd(activePage)

                                if (activePointerWasStylus &&
                                    settings.enableCanvasStylusDoubleTap &&
                                    maxTravelPx <= STYLUS_TAP_MAX_TRAVEL_PX &&
                                    elapsedMs <= STYLUS_TAP_MAX_DURATION_MS &&
                                    settings.stylusDoubleTapAction != StylusShortcutAction.NONE
                                ) {
                                    val nowUpMs = System.currentTimeMillis()
                                    val tapGapMs = nowUpMs - lastStylusTapUpTimeMs
                                    val tapDistPx = hypot(
                                        startViewportPos.x - lastStylusTapUpPos.x,
                                        startViewportPos.y - lastStylusTapUpPos.y
                                    )
                                    if (tapGapMs in 35L..STYLUS_DOUBLE_TAP_WINDOW_MS &&
                                        tapDistPx <= STYLUS_DOUBLE_TAP_SLOP_PX &&
                                        nowUpMs - lastStylusTapDownTimeMs < 700L
                                    ) {
                                        lastStylusTapUpTimeMs = 0L
                                        latestOnStylusTrigger(StylusHardwareTrigger.DOUBLE_TAP)
                                    } else {
                                        lastStylusTapUpTimeMs = nowUpMs
                                        lastStylusTapUpPos = startViewportPos
                                    }
                                }
                            } else if (activeMarkupStarted) {
                                val s = startNormalizedPt
                                val e = lastNormalizedPt
                                if (s != null && e != null) {
                                    latestOnMarkupEnd(activePage, s, e)
                                }
                            }
                        }
                        if (activePointerWasStylus) {
                            val nowUp = System.currentTimeMillis()
                            gestureState.lastStylusContactUpMs = nowUp
                            gestureState.lastStylusHoverOrContactMs = nowUp
                        }
                        val liftTransition = pressureEraserController.onStylusUp(
                            returnToPenOnLift = latestSettings.pressureEraserReturnToPen
                        )
                        if (liftTransition == StylusPressureEraserTransition.EXIT_TO_PEN || lastEraserDispatchState) {
                            lastEraserDispatchState = false
                            latestOnHardwareEraser(false)
                        }
                        lastHoveredPage?.let { p -> latestOnStylusHover(p, null) }
                        lastHoveredPage = null

                        // Mark any remaining pressed non-stylus pointers as resting palm contacts
                        for (c in rawPressedChanges) {
                            if (!StylusInputPolicy.isStylusPointer(c.type)) {
                                ignoredPalmPointerIds.add(c.id)
                                c.consume()
                            }
                        }
                        resetActiveStrokeState()
                        continue
                    }

                    // Always prefer the stylus pointer over any concurrent resting palm pointer
                    val primary = pressedStylus
                        ?: pressedChanges.firstOrNull { it.id == activePointerId }
                        ?: pressedChanges.first()
                    if (activePointerId == null || pressedStylus != null) {
                        activePointerId = primary.id
                    }

                    val settings = latestSettings
                    val isStylus = StylusInputPolicy.isStylusPointer(primary.type)
                    val isHardwareEraser = primary.type == PointerType.Eraser
                    val mode = gestureState.interactionMode

                    if (isStylus) {
                        strokeCancelledByMultiTouch = false
                    }

                    // Suppress residual palm touch ONLY during active stylus hover/contact or tight 120ms lift cooldown;
                    // never lock out finger scrolling/navigation for 600ms after pen leaves or is detached!
                    val nowCheckMs = System.currentTimeMillis()
                    val withinActiveStylusWindow =
                        pressedStylus != null ||
                            activeHoverStylus != null ||
                            (gestureState.lastStylusHoverOrContactMs > 0L &&
                                (nowCheckMs - gestureState.lastStylusHoverOrContactMs) in 0L..StylusInputPolicy.ACTIVE_STYLUS_HOVER_PALM_WINDOW_MS) ||
                            StylusInputPolicy.isWithinPostStylusPalmCooldown(
                                nowMs = nowCheckMs,
                                lastStylusUpMs = gestureState.lastStylusContactUpMs
                            )
                    if (!isStylus &&
                        !activeStrokeStarted &&
                        !activeMarkupStarted &&
                        withinActiveStylusWindow
                    ) {
                        ignoredPalmPointerIds.add(primary.id)
                        primary.consume()
                        continue
                    }

                    // Instant stylus wake: touching the PDF with a stylus in READ mode switches directly to PEN mode
                    // and immediately clears any active finger text selection so writing is uninterrupted.
                    if (isStylus) {
                        if (!activeStrokeStarted && !activeMarkupStarted) {
                            latestOnStylusContactStarted()
                        }
                        if (mode == PdfInteractionMode.READ) {
                            gestureState.interactionMode = PdfInteractionMode.PEN
                        }
                    }
                    val effectiveMode = gestureState.interactionMode

                    // Strict Stylus vs Finger Input Separation (PdfInputSourcePolicy):
                    // - Stylus / M-Pencil / Eraser ALWAYS writes/erases and NEVER activates text selection!
                    // - Finger (`TOOL_TYPE_FINGER` / `PointerType.Touch`) NEVER draws handwriting in PEN mode
                    //   (passes cleanly to LazyColumn scroll, pinch-zoom, and finger-only text selection).
                    val recentAgeMs = System.currentTimeMillis() - StylusHardwareEventBus.lastObservedMotionToolTimeMs
                    val pointerKind = com.example.domain.pdf.PdfInputSourcePolicy.resolvePointerKind(
                        composePointerType = primary.type,
                        recentMotionEventToolType = StylusHardwareEventBus.lastObservedMotionToolType,
                        recentToolAgeMs = recentAgeMs
                    )
                    val shouldDraw = when {
                        isStylus -> true
                        effectiveMode == PdfInteractionMode.MARKUP -> true
                        else -> com.example.domain.pdf.PdfInputSourcePolicy.canDrawHandwriting(
                            kind = pointerKind,
                            interactionMode = effectiveMode
                        )
                    }
                    if (!shouldDraw) {
                        continue
                    }

                    // Unconditionally consume stylus pointer events on Initial pass so LazyColumn NEVER
                    // interprets a stylus stroke (even near bottom/edges) as a vertical scroll or fling!
                    if (isStylus) {
                        primary.consume()
                    } else if (primary.isConsumed && !activeStrokeStarted && !activeMarkupStarted) {
                        continue
                    }

                    // Hardware barrel button detection
                    val barrelButtonPressed =
                        event.buttons.isSecondaryPressed || event.buttons.isTertiaryPressed
                    if (isStylus && barrelButtonPressed && !barrelButtonWasDown && !barrelTriggeredThisGesture) {
                        barrelTriggeredThisGesture = true
                        if (activeStrokeStarted && maxTravelPx < 16f) {
                            latestOnStrokeCancel()
                            activeStrokeStarted = false
                            strokeCancelledByMultiTouch = true
                        }
                        latestOnStylusTrigger(StylusHardwareTrigger.MAIN_BUTTON_SINGLE_CLICK)
                    }
                    barrelButtonWasDown = barrelButtonPressed
                    if (barrelTriggeredThisGesture && !activeStrokeStarted) {
                        primary.consume()
                        continue
                    }

                    val rects = latestGetRects()
                    if (rects.isEmpty()) continue

                    val sampleStartNs = System.nanoTime()
                    val nowSampleMs = System.currentTimeMillis()
                    val rawPressure = if (isStylus) {
                        if (primary.pressure > 0.01f) primary.pressure else 0.72f
                    } else {
                        1.0f
                    }

                    if (isStylus && (!activeStrokeStarted || nowSampleMs - lastTelemetryReportMs >= 32L)) {
                        lastTelemetryReportMs = nowSampleMs
                        StylusHardwareEventBus.reportStylusSample(
                            pressure = rawPressure,
                            tiltRad = StylusHardwareEventBus.latestHardwareTilt * 1.15f,
                            isHover = false,
                            isEraserToolType = isHardwareEraser
                        )
                    }

                    // Opt-In Pressure-Activated Eraser:
                    // - Only allowed to enter eraser near initial touch-down (maxTravelPx <= 14f) so bold
                    //   handwriting mid-word NEVER gets hijacked into an eraser.
                    // - Once activated, stays in eraser mode for the full drag until pen lift (returnToPenOnRelax = false)
                    //   so back-and-forth rubbing NEVER oscillates back to drawing pen ink mid-rub!
                    if (isStylus && !isHardwareEraser && effectiveMode == PdfInteractionMode.PEN) {
                        val allowEnterEraserNow = !activeStrokeStarted ||
                            pressureEraserController.isPressureEraserActive ||
                            maxTravelPx <= 14f
                        val pressureTransition = if (allowEnterEraserNow) {
                            pressureEraserController.onStylusPressureSample(
                                pressure = rawPressure,
                                timestampMs = nowSampleMs,
                                enabled = settings.pressureEraserEnabled,
                                threshold = settings.clampedPressureEraserThreshold,
                                returnToPenOnRelax = false,
                                hasReliableVariablePressure = StylusHardwareEventBus.hasReliableVariablePressure
                            )
                        } else {
                            StylusPressureEraserTransition.NONE
                        }
                        when (pressureTransition) {
                            StylusPressureEraserTransition.ENTER_ERASER -> {
                                if (activeStrokeStarted && currentPageNumber != null) {
                                    latestOnStrokeCancel()
                                    activeStrokeStarted = false
                                }
                                lastEraserDispatchState = true
                                latestOnHardwareEraser(true)
                            }
                            StylusPressureEraserTransition.EXIT_TO_PEN -> {
                                if (activeStrokeStarted && currentPageNumber != null) {
                                    latestOnStrokeEnd(currentPageNumber!!)
                                    activeStrokeStarted = false
                                }
                                lastEraserDispatchState = false
                                latestOnHardwareEraser(false)
                            }
                            StylusPressureEraserTransition.NONE -> Unit
                        }
                    }

                    val effectiveEraserActive = isHardwareEraser || pressureEraserController.isPressureEraserActive
                    val pressure = settings.applyPenPressureSensitivity(rawPressure)
                    val currentTilt = if (isStylus) StylusHardwareEventBus.latestHardwareTilt else 0f

                    // Helper to process a single viewport sample (used for both historical 120Hz points & current point)
                    fun dispatchSample(vx: Float, vy: Float, samplePressure: Float) {
                        val hintPage = currentPageNumber
                        val mapped = ContinuousPdfStylusMapper.mapViewportToPage(
                            vx = vx,
                            vy = vy,
                            visiblePages = rects,
                            activePageHint = hintPage,
                            pressure = samplePressure,
                            tilt = currentTilt,
                            horizontalTolerancePx = 64f
                        ) ?: return

                        if (effectiveMode == PdfInteractionMode.MARKUP) {
                            val anchorPage = hintPage ?: mapped.pageNumber
                            val anchorRect = rects.firstOrNull { it.pageNumber == anchorPage } ?: return
                            val pt = anchorRect.toNormalizedPoint(vx, vy, samplePressure, tilt = currentTilt)
                            if (!activeMarkupStarted) {
                                activeMarkupStarted = true
                                gestureState.isStylusWritingActive = isStylus
                                currentPageNumber = anchorPage
                                activePointerWasStylus = isStylus
                                startViewportPos = Offset(vx, vy)
                                lastViewportPos = Offset(vx, vy)
                                startNormalizedPt = pt
                                lastNormalizedPt = pt
                                strokeStartTimeMs = System.currentTimeMillis()
                                latestOnPageActivated(anchorPage)
                                latestOnMarkupStart(anchorPage, pt)
                            } else {
                                lastViewportPos = Offset(vx, vy)
                                lastNormalizedPt = pt
                                latestOnMarkupMove(anchorPage, pt)
                            }
                            return
                        }

                        // PEN / ERASER / HIGHLIGHTER / LASSO / LASER mode
                        if (!activeStrokeStarted) {
                            activeStrokeStarted = true
                            gestureState.isStylusWritingActive = isStylus
                            currentPageNumber = mapped.pageNumber
                            activePointerWasStylus = isStylus
                            startViewportPos = Offset(vx, vy)
                            lastViewportPos = Offset(vx, vy)
                            startNormalizedPt = mapped.point
                            lastNormalizedPt = mapped.point
                            strokeStartTimeMs = System.currentTimeMillis()
                            if (isStylus) lastStylusTapDownTimeMs = strokeStartTimeMs
                            maxTravelPx = 0f
                            lastEraserDispatchState = effectiveEraserActive
                            latestOnHardwareEraser(effectiveEraserActive)
                            latestOnPageActivated(mapped.pageNumber)
                            latestOnStrokeStart(mapped.pageNumber, mapped.point)
                            return
                        }

                        val travel = hypot(vx - startViewportPos.x, vy - startViewportPos.y)
                        maxTravelPx = max(maxTravelPx, travel)

                        val prevPageNum = currentPageNumber
                        if (prevPageNum != null && mapped.pageNumber != prevPageNum) {
                            // CRITICAL STABILITY FIX (Issue 3):
                            // Lock stylus writing strictly to its originating page instead of jumping
                            // across pages when writing near page bottom/top margins!
                            val stayRect = rects.firstOrNull { it.pageNumber == prevPageNum }
                            if (stayRect != null) {
                                val stayPt = stayRect.toNormalizedPoint(vx, vy, samplePressure, tilt = currentTilt)
                                latestOnStrokeMove(prevPageNum, stayPt)
                                lastViewportPos = Offset(vx, vy)
                                lastNormalizedPt = stayPt
                                return
                            }
                        }

                        val targetPage = currentPageNumber ?: mapped.pageNumber
                        latestOnStrokeMove(targetPage, mapped.point)
                        lastViewportPos = Offset(vx, vy)
                        lastNormalizedPt = mapped.point
                    }

                    // Process 120Hz historical samples first for silky-smooth curves
                    var processedSamples = 0
                    if (activeStrokeStarted && primary.historical.isNotEmpty()) {
                        for (h in primary.historical) {
                            dispatchSample(h.position.x, h.position.y, pressure)
                            processedSamples++
                        }
                    }
                    if (!activeStrokeStarted && !activeMarkupStarted) {
                        dispatchSample(primary.position.x, primary.position.y, pressure)
                        processedSamples++
                    } else if (primary.positionChanged()) {
                        dispatchSample(primary.position.x, primary.position.y, pressure)
                        processedSamples++
                    }

                    // Auto-edge-scroll is strictly disabled for stylus strokes so writing near
                    // the bottom or top margin of a PDF page NEVER triggers accidental page jumping!
                    if (!isStylus &&
                        StylusInputPolicy.allowAutoEdgeScrollForStylus() &&
                        activeStrokeStarted &&
                        latestAllowCrossPage &&
                        maxTravelPx > 14f
                    ) {
                        val edgeZonePx = (size.height * 0.085f).coerceIn(36f, 84f)
                        val scrollDelta = ContinuousPdfStylusMapper.computeAutoEdgeScrollDeltaPx(
                            vy = primary.position.y,
                            viewportHeightPx = size.height.toFloat(),
                            edgeZonePx = edgeZonePx,
                            maxStepPx = 16f
                        )
                        if (abs(scrollDelta) > 0.5f) {
                            latestOnAutoEdgeScroll(scrollDelta)
                        }
                    }

                    // Stylus stationary long-press shortcut
                    if (isStylus && activeStrokeStarted && !longPressTriggeredThisGesture &&
                        settings.stylusButtonLongPressAction != StylusShortcutAction.NONE &&
                        maxTravelPx <= STYLUS_TAP_MAX_TRAVEL_PX &&
                        (System.currentTimeMillis() - strokeStartTimeMs) >= 540L
                    ) {
                        longPressTriggeredThisGesture = true
                        latestOnStrokeCancel()
                        activeStrokeStarted = false
                        strokeCancelledByMultiTouch = true
                        latestOnStylusTrigger(StylusHardwareTrigger.BUTTON_LONG_PRESS)
                    }

                    if (processedSamples > 0) {
                        val elapsedUs = (System.nanoTime() - sampleStartNs) / 1_000L
                        PerformanceMonitor.recordStylusSampleBatch(processedSamples, elapsedUs)
                    }

                    if (activeStrokeStarted || activeMarkupStarted || isStylus) {
                        primary.consume()
                    }
                }
            } finally {
                gestureState.isStylusWritingActive = false
            }
        }
    }
}

private fun computeCentroid(changes: List<PointerInputChange>): Offset {
    if (changes.isEmpty()) return Offset.Zero
    var sumX = 0f
    var sumY = 0f
    for (c in changes) {
        sumX += c.position.x
        sumY += c.position.y
    }
    return Offset(sumX / changes.size, sumY / changes.size)
}

private fun computeAverageSpan(changes: List<PointerInputChange>, centroid: Offset): Float {
    if (changes.isEmpty()) return 0f
    var sumDist = 0f
    for (c in changes) {
        sumDist += hypot(c.position.x - centroid.x, c.position.y - centroid.y)
    }
    return sumDist / changes.size
}

private const val MULTI_TOUCH_CANCEL_THRESHOLD_PX = 18f
private const val DOT_TAP_SNAP_TRAVEL_PX = 7.5f
private const val DOT_TAP_MAX_DURATION_MS = 280L
private const val STYLUS_TAP_MAX_DURATION_MS = 230L
private const val STYLUS_TAP_MAX_TRAVEL_PX = 14f
private const val STYLUS_DOUBLE_TAP_WINDOW_MS = 340L
private const val STYLUS_DOUBLE_TAP_SLOP_PX = 34f
