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
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.isForwardPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import com.example.domain.pdf.NormalizedStrokePoint
import com.example.domain.pdf.PdfInteractionMode
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * State holder for the PDF viewport zoom, horizontal pan, and active interaction mode.
 *
 * Non-Clipping Zoom Architecture:
 * - Each PDF page inside `LazyColumn` is laid out at its true zoomed width & height
 *   (`basePageWidth * zoomScale`, `zoomedWidth / aspectRatio`).
 * - Vertical navigation through the entire zoomed document is handled natively by `LazyColumn`
 *   so the top and bottom of every page are 100% reachable at ANY zoom level (zero clipping!).
 * - Horizontal panning (`panOffsetX`) is clamped strictly to the exact half-overflow of the zoomed
 *   page width relative to the viewport width, so the left and right edges of every page are 100%
 *   reachable at ANY zoom level (zero clipping!).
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
        val edgeMargin = 16f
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
            // Keep the page point under the pinch centroid anchored horizontally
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
     * Legacy compatibility helper used by unit tests and viewport resets.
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
        const val MAX_ZOOM = 3.5f
    }
}

@Composable
fun rememberPdfGestureState(
    initialMode: PdfInteractionMode = PdfInteractionMode.READ
): PdfGestureState {
    return remember { PdfGestureState(initialMode = initialMode) }
}

/**
 * Viewport-level gesture controller attached to the **non-scaled outer PDF viewport container**.
 *
 * Why viewport-level?
 * - Coordinates are ALWAYS in stable, unscaled viewport pixels (eliminates zoom/pan feedback loops).
 * - Uses `PointerEventPass.Initial` for 2+ non-stylus fingers so pinch-to-zoom & two-finger pan
 *   work identically and seamlessly in ALL modes (`READ`, `PEN`, `MARKUP`) without fighting
 *   `LazyColumn` or individual page canvases.
 * - Includes hardware **stylus palm rejection**: when any pointer is `PointerType.Stylus` or
 *   `PointerType.Eraser`, simultaneous `PointerType.Touch` palm events are ignored so resting a
 *   hand on the tablet never triggers accidental zoom or cancels handwriting.
 * - In `READ` mode when zoomed in (`zoomScale > 1.01f`), smoothly handles 1-finger horizontal
 *   panning simultaneously with `LazyColumn`'s native 1-finger vertical scrolling.
 */
fun Modifier.pdfViewportZoomPanRouter(
    gestureState: PdfGestureState,
    onVerticalScrollDelta: (Float) -> Unit,
    getCurrentScrollOffsetPx: () -> Float
): Modifier = composed {
    val currentOnVerticalScroll by rememberUpdatedState(onVerticalScrollDelta)
    val currentGetScrollOffset by rememberUpdatedState(getCurrentScrollOffsetPx)

    this.pointerInput(gestureState) {
        awaitEachGesture {
            var inMultiTouch = false
            var prevCentroid: Offset? = null
            var prevSpan: Float? = null
            var prevSingleTouchPos: Offset? = null

            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.isEmpty()) {
                        break
                    }

                    // Stylus palm rejection: if a stylus/eraser is active, never treat palm touches as multi-touch zoom
                    val hasStylus = pressed.any {
                        it.type == PointerType.Stylus || it.type == PointerType.Eraser
                    }
                    if (hasStylus) {
                        if (inMultiTouch) {
                            inMultiTouch = false
                            gestureState.isMultiTouchActive = false
                            prevCentroid = null
                            prevSpan = null
                        }
                        prevSingleTouchPos = null
                        continue
                    }

                    // 1. TWO OR MORE FINGERS -> PINCH-TO-ZOOM & 2-FINGER PAN IN ALL MODES
                    if (pressed.size >= 2) {
                        if (!inMultiTouch) {
                            inMultiTouch = true
                            gestureState.isMultiTouchActive = true
                            prevSingleTouchPos = null
                        }

                        val centroid = computeCentroid(pressed)
                        val span = computeAverageSpan(pressed, centroid)

                        val oldCentroid = prevCentroid
                        val oldSpan = prevSpan
                        if (oldCentroid != null && oldSpan != null && oldSpan > 12f && span > 12f) {
                            val rawZoomDelta = (span / oldSpan).coerceIn(0.86f, 1.16f)
                            val zoomDelta = if (abs(rawZoomDelta - 1f) < 0.002f) 1f else rawZoomDelta
                            val panDelta = centroid - oldCentroid

                            val appliedRatio = gestureState.applyFocalZoomAndPanX(
                                zoomMultiplier = zoomDelta,
                                panDeltaX = panDelta.x,
                                focalViewportX = centroid.x
                            )

                            // Keep the vertical content under the pinch centroid anchored + apply 2-finger vertical pan
                            val currentItemOffset = currentGetScrollOffset()
                            val focalYCompensation = (currentItemOffset + centroid.y) * (appliedRatio - 1f)
                            val verticalScrollPx = focalYCompensation - panDelta.y
                            if (abs(verticalScrollPx) > 0.25f) {
                                currentOnVerticalScroll(verticalScrollPx)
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
                        pressed.forEach { it.consume() }
                        continue
                    }

                    // 2. SINGLE FINGER IN READ MODE WHEN ZOOMED IN -> HORIZONTAL PAN ALONGSIDE VERTICAL LAZYCOLUMN SCROLL
                    if (gestureState.interactionMode == PdfInteractionMode.READ && gestureState.zoomScale > 1.01f) {
                        val primary = pressed.first()
                        val prevPos = prevSingleTouchPos
                        if (prevPos != null && primary.positionChanged()) {
                            val dx = primary.position.x - prevPos.x
                            val dy = primary.position.y - prevPos.y
                            if (abs(dx) > 0.25f) {
                                gestureState.applyHorizontalPan(dx)
                                // Only consume if gesture is predominantly horizontal so LazyColumn keeps smooth vertical scroll!
                                if (abs(dx) > abs(dy) * 1.35f) {
                                    primary.consume()
                                }
                            }
                        }
                        prevSingleTouchPos = primary.position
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
    var lastButtonDownTimeMs: Long = 0L
    var secondaryWasPressed: Boolean = false
    var tertiaryWasPressed: Boolean = false
}

/**
 * Single-page drawing, markup & stylus shortcut gesture router attached to each [PdfContinuousPageSurface].
 *
 * Key Guarantees:
 * 1. Uses `composed` + `rememberUpdatedState` for ALL callbacks — zero stale closures!
 * 2. Tracks the exact `activePointerId` from DOWN to UP so stray fingers/palms never hijack strokes.
 * 3. Hardware Stylus Palm Rejection: if a `Stylus` / `Eraser` pointer is active, ignores all
 *    simultaneous `Touch` palm pointers so handwriting stays 100% continuous.
 * 4. Applies user-configured `handwritingSettings.penSensitivity` to stylus pressure & responsiveness.
 * 5. Detects Stylus Double-Tap (on-canvas stylus double tap) and Stylus Barrel Buttons
 *    (primary/secondary click & long press) to fire user-configured [StylusHardwareTrigger] actions!
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.pdfPageGestureRouter(
    gestureState: PdfGestureState,
    pageNumber: Int,
    handwritingSettings: com.example.domain.pdf.HandwritingToolSettings =
        com.example.domain.pdf.HandwritingToolSettings(),
    onPageActivated: (Int) -> Unit = {},
    onStrokeStart: (NormalizedStrokePoint) -> Unit = {},
    onStrokeMove: (NormalizedStrokePoint) -> Unit = {},
    onStrokeEnd: () -> Unit = {},
    onStrokeCancel: () -> Unit = {},
    onMarkupStart: (NormalizedStrokePoint) -> Unit = {},
    onMarkupMove: (NormalizedStrokePoint) -> Unit = {},
    onMarkupEnd: (NormalizedStrokePoint, NormalizedStrokePoint) -> Unit = { _, _ -> },
    onStylusTrigger: (com.example.domain.pdf.StylusHardwareTrigger) -> Unit = {}
): Modifier = composed {
    val latestSettings by rememberUpdatedState(handwritingSettings)
    val latestOnPageActivated by rememberUpdatedState(onPageActivated)
    val latestOnStrokeStart by rememberUpdatedState(onStrokeStart)
    val latestOnStrokeMove by rememberUpdatedState(onStrokeMove)
    val latestOnStrokeEnd by rememberUpdatedState(onStrokeEnd)
    val latestOnStrokeCancel by rememberUpdatedState(onStrokeCancel)
    val latestOnMarkupStart by rememberUpdatedState(onMarkupStart)
    val latestOnMarkupMove by rememberUpdatedState(onMarkupMove)
    val latestOnMarkupEnd by rememberUpdatedState(onMarkupEnd)
    val latestOnStylusTrigger by rememberUpdatedState(onStylusTrigger)
    val stylusTracker = remember(pageNumber) { StylusDoubleTapTracker() }

    this.pointerInput(gestureState, pageNumber) {
        awaitEachGesture {
            var activePointerId: PointerId? = null
            var activePointerIsStylus = false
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
                activePointerId = null
            }

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val nowMs = System.currentTimeMillis()

                // Detect hardware stylus barrel buttons (hover or touch)
                val isStylusEvent = event.changes.any {
                    it.type == PointerType.Stylus || it.type == PointerType.Eraser
                }
                if (isStylusEvent) {
                    val secDown = event.buttons.isSecondaryPressed || event.buttons.isBackPressed
                    val tertDown = event.buttons.isTertiaryPressed || event.buttons.isForwardPressed

                    if (secDown && !stylusTracker.secondaryWasPressed) {
                        stylusTracker.secondaryWasPressed = true
                        stylusTracker.lastButtonDownTimeMs = nowMs
                    } else if (!secDown && stylusTracker.secondaryWasPressed) {
                        stylusTracker.secondaryWasPressed = false
                        val heldMs = nowMs - stylusTracker.lastButtonDownTimeMs
                        if (heldMs >= 430L) {
                            latestOnStylusTrigger(com.example.domain.pdf.StylusHardwareTrigger.BUTTON_LONG_PRESS)
                        } else {
                            latestOnStylusTrigger(com.example.domain.pdf.StylusHardwareTrigger.MAIN_BUTTON_SINGLE_CLICK)
                        }
                    }

                    if (tertDown && !stylusTracker.tertiaryWasPressed) {
                        stylusTracker.tertiaryWasPressed = true
                    } else if (!tertDown && stylusTracker.tertiaryWasPressed) {
                        stylusTracker.tertiaryWasPressed = false
                        latestOnStylusTrigger(com.example.domain.pdf.StylusHardwareTrigger.SECONDARY_BUTTON_SINGLE_CLICK)
                    }
                }

                val pressed = event.changes.filter { it.pressed }

                if (pressed.isEmpty()) {
                    // Check for On-Canvas Stylus Double Tap before finalizing a tiny tap dot
                    val wasQuickStylusTap = activePointerIsStylus &&
                        latestSettings.enableCanvasStylusDoubleTap &&
                        gestureDownTimeMs > 0L &&
                        (nowMs - gestureDownTimeMs) <= STYLUS_TAP_MAX_DURATION_MS &&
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
                            latestOnStylusTrigger(com.example.domain.pdf.StylusHardwareTrigger.DOUBLE_TAP)
                            break
                        } else {
                            stylusTracker.lastTapTimeMs = nowMs
                            stylusTracker.lastTapPos = startLocalPos
                        }
                    }

                    if (activeSingleStrokeStarted) {
                        latestOnStrokeEnd()
                        activeSingleStrokeStarted = false
                    }
                    if (activeMarkupStarted) {
                        latestOnMarkupEnd(startNormalizedPt, lastNormalizedPt)
                        activeMarkupStarted = false
                    }
                    break
                }

                // Check for Stylus/Eraser priority (palm rejection!)
                val stylusPointer = pressed.firstOrNull {
                    it.type == PointerType.Stylus || it.type == PointerType.Eraser
                }

                // In READ mode, still track quick stylus taps so stylus double-tap works even from Read mode!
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

                // Pick the tracked pointer (preferring stylus if present)
                val primary: PointerInputChange = when {
                    activePointerId != null -> {
                        pressed.firstOrNull { it.id == activePointerId }
                            ?: if (stylusPointer != null) {
                                activePointerId = stylusPointer.id
                                activePointerIsStylus = true
                                stylusPointer
                            } else {
                                if (activeSingleStrokeStarted) {
                                    latestOnStrokeEnd()
                                    activeSingleStrokeStarted = false
                                }
                                if (activeMarkupStarted) {
                                    latestOnMarkupEnd(startNormalizedPt, lastNormalizedPt)
                                    activeMarkupStarted = false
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

                fun toNormalized(pos: Offset, pressureVal: Float): NormalizedStrokePoint =
                    NormalizedStrokePoint(
                        x = (pos.x / widthPx).coerceIn(0f, 1f),
                        y = (pos.y / heightPx).coerceIn(0f, 1f),
                        pressure = activeSettings.applyPenPressureSensitivity(pressureVal)
                    )

                val currentPressure = primary.pressure
                val normPoint = toNormalized(primary.position, currentPressure)

                when (gestureState.interactionMode) {
                    PdfInteractionMode.PEN -> {
                        if (!activeSingleStrokeStarted) {
                            activeSingleStrokeStarted = true
                            startLocalPos = primary.position
                            maxSingleFingerTravelPx = 0f
                            latestOnStrokeStart(normPoint)
                        } else {
                            val historical = primary.historical
                            for (h in historical) {
                                val hNorm = toNormalized(h.position, currentPressure)
                                val travel = hypot(
                                    h.position.x - startLocalPos.x,
                                    h.position.y - startLocalPos.y
                                )
                                maxSingleFingerTravelPx = max(maxSingleFingerTravelPx, travel)
                                latestOnStrokeMove(hNorm)
                                lastNormalizedPt = hNorm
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
private const val STYLUS_TAP_MAX_DURATION_MS = 230L
private const val STYLUS_TAP_MAX_TRAVEL_PX = 14f
private const val STYLUS_DOUBLE_TAP_WINDOW_MS = 340L
private const val STYLUS_DOUBLE_TAP_SLOP_PX = 34f
