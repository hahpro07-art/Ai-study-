package com.example.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import com.example.domain.pdf.NormalizedStrokePoint
import com.example.domain.pdf.PdfInteractionMode
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * State holder for the PDF viewport zoom, pan, and active interaction mode.
 *
 * Designed so that:
 * - READ mode uses 1-finger to scroll/pan and 2-finger pinch to zoom & pan.
 * - PEN mode uses 1-finger / stylus exclusively for drawing/erasing/lasso/laser
 *   while 2 fingers simultaneously pinch-to-zoom & pan without mode-switching.
 * - MARKUP mode uses 1-finger drag to select text / apply highlight or underline
 *   while 2 fingers pinch-to-zoom & pan.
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

    fun updateViewportSize(widthPx: Float, heightPx: Float) {
        if (widthPx > 0f && heightPx > 0f) {
            viewportWidthPx = widthPx
            viewportHeightPx = heightPx
            clampPanOffsets()
        }
    }

    fun applyZoomAndPan(zoomMultiplier: Float, panDeltaX: Float, panDeltaY: Float) {
        val nextZoom = (zoomScale * zoomMultiplier).coerceIn(MIN_ZOOM, MAX_ZOOM)
        zoomScale = nextZoom
        if (nextZoom <= 1.02f) {
            panOffsetX = 0f
            panOffsetY = 0f
        } else {
            panOffsetX += panDeltaX
            panOffsetY += panDeltaY
            clampPanOffsets()
        }
    }

    fun setViewportTransform(targetZoom: Float, targetPanX: Float, targetPanY: Float) {
        zoomScale = targetZoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        panOffsetX = targetPanX
        panOffsetY = targetPanY
        clampPanOffsets()
    }

    fun resetZoomAndPan() {
        zoomScale = 1f
        panOffsetX = 0f
        panOffsetY = 0f
    }

    fun clampPanOffsets() {
        if (zoomScale <= 1.01f || viewportWidthPx <= 0f || viewportHeightPx <= 0f) {
            panOffsetX = 0f
            panOffsetY = 0f
            return
        }
        val maxPanX = (viewportWidthPx * (zoomScale - 1f)) * 0.55f
        val maxPanY = (viewportHeightPx * (zoomScale - 1f)) * 0.55f
        panOffsetX = panOffsetX.coerceIn(-maxPanX, maxPanX)
        panOffsetY = panOffsetY.coerceIn(-maxPanY, maxPanY)
    }

    companion object {
        const val MIN_ZOOM = 1.0f
        const val MAX_ZOOM = 3.2f
    }
}

@Composable
fun rememberPdfGestureState(
    initialMode: PdfInteractionMode = PdfInteractionMode.READ
): PdfGestureState {
    return remember { PdfGestureState(initialMode = initialMode) }
}

/**
 * Multi-touch gesture router for a single rendered PDF page surface.
 *
 * Rules enforced:
 * 1. Whenever 2 or more pointers are down, ANY mode (`READ`, `PEN`, `MARKUP`) routes immediately to
 *    smooth pinch-to-zoom and two-finger pan. If a tentative single-finger stroke was just started
 *    and moved less than [MULTI_TOUCH_CANCEL_THRESHOLD_PX], `onStrokeCancel()` is invoked so no
 *    accidental dot is left behind when placing two fingers on the screen.
 * 2. When 1 pointer is down:
 *    - `PEN` mode: consumes pointer changes so the parent vertical `LazyColumn` never scrolls while
 *      writing, converts pointer coordinates into normalized page coordinates `[0..1]`, and fires
 *      `onStrokeStart`, `onStrokeMove`, `onStrokeEnd`.
 *    - `MARKUP` mode: consumes pointer changes and fires `onMarkupStart`, `onMarkupMove`, `onMarkupEnd`
 *      in normalized page coordinates `[0..1]`.
 *    - `READ` mode: if zoomed in (`zoomScale > 1.04f`), pans horizontally and vertically within
 *      the zoomed page bounds (releasing vertical events at top/bottom boundary so page list can scroll);
 *      if at 1x zoom, does not consume vertical drag so `LazyColumn` scrolls naturally with 1 finger.
 */
fun Modifier.pdfPageGestureRouter(
    gestureState: PdfGestureState,
    pageNumber: Int,
    onPageActivated: (Int) -> Unit = {},
    onStrokeStart: (NormalizedStrokePoint) -> Unit = {},
    onStrokeMove: (NormalizedStrokePoint) -> Unit = {},
    onStrokeEnd: () -> Unit = {},
    onStrokeCancel: () -> Unit = {},
    onMarkupStart: (NormalizedStrokePoint) -> Unit = {},
    onMarkupMove: (NormalizedStrokePoint) -> Unit = {},
    onMarkupEnd: (NormalizedStrokePoint, NormalizedStrokePoint) -> Unit = { _, _ -> }
): Modifier = this.pointerInput(gestureState.interactionMode, pageNumber) {
    awaitEachGesture {
        var isMultiTouchGesture = false
        var activeSingleStrokeStarted = false
        var activeMarkupStarted = false
        var startScreenPos = Offset.Zero
        var startNormalizedPt = NormalizedStrokePoint(0f, 0f, 1f)
        var lastNormalizedPt = NormalizedStrokePoint(0f, 0f, 1f)
        var maxSingleFingerTravelPx = 0f

        var prevCentroid: Offset? = null
        var prevSpan: Float? = null

        while (true) {
            val event = awaitPointerEvent()
            val pressedChanges = event.changes.filter { it.pressed }
            if (pressedChanges.isEmpty()) {
                if (activeSingleStrokeStarted) {
                    onStrokeEnd()
                    activeSingleStrokeStarted = false
                }
                if (activeMarkupStarted) {
                    onMarkupEnd(startNormalizedPt, lastNormalizedPt)
                    activeMarkupStarted = false
                }
                break
            }

            onPageActivated(pageNumber)

            // 1. TWO OR MORE FINGERS -> PINCH TO ZOOM & 2-FINGER PAN IN ALL MODES
            if (pressedChanges.size >= 2) {
                if (!isMultiTouchGesture) {
                    isMultiTouchGesture = true
                    if (activeSingleStrokeStarted) {
                        if (maxSingleFingerTravelPx <= MULTI_TOUCH_CANCEL_THRESHOLD_PX) {
                            onStrokeCancel()
                        } else {
                            onStrokeEnd()
                        }
                        activeSingleStrokeStarted = false
                    }
                    if (activeMarkupStarted) {
                        activeMarkupStarted = false
                    }
                }

                val centroid = computeCentroid(pressedChanges)
                val span = computeAverageSpan(pressedChanges, centroid)

                val oldCentroid = prevCentroid
                val oldSpan = prevSpan
                if (oldCentroid != null && oldSpan != null && oldSpan > 8f && span > 8f) {
                    val zoomDelta = (span / oldSpan).coerceIn(0.85f, 1.18f)
                    val panDelta = centroid - oldCentroid
                    gestureState.applyZoomAndPan(
                        zoomMultiplier = zoomDelta,
                        panDeltaX = panDelta.x,
                        panDeltaY = panDelta.y
                    )
                }
                prevCentroid = centroid
                prevSpan = span
                pressedChanges.forEach { it.consume() }
                continue
            }

            // If we already transitioned to multi-touch during this gesture, wait until all fingers lift
            if (isMultiTouchGesture) {
                prevCentroid = null
                prevSpan = null
                pressedChanges.forEach { it.consume() }
                continue
            }

            // 2. SINGLE FINGER / STYLUS INTERACTION
            val primary = pressedChanges.first()
            val widthPx = size.width.toFloat().coerceAtLeast(1f)
            val heightPx = size.height.toFloat().coerceAtLeast(1f)
            gestureState.updateViewportSize(widthPx, heightPx)

            val normX = (primary.position.x / widthPx).coerceIn(0f, 1f)
            val normY = (primary.position.y / heightPx).coerceIn(0f, 1f)
            val pressure = primary.pressure.takeIf { it > 0f }?.coerceIn(0.15f, 1.6f) ?: 1f
            val normPoint = NormalizedStrokePoint(x = normX, y = normY, pressure = pressure)

            when (gestureState.interactionMode) {
                PdfInteractionMode.PEN -> {
                    if (!activeSingleStrokeStarted) {
                        activeSingleStrokeStarted = true
                        startScreenPos = primary.position
                        maxSingleFingerTravelPx = 0f
                        onStrokeStart(normPoint)
                    } else {
                        val travel = hypot(
                            primary.position.x - startScreenPos.x,
                            primary.position.y - startScreenPos.y
                        )
                        maxSingleFingerTravelPx = max(maxSingleFingerTravelPx, travel)
                        if (primary.positionChanged()) {
                            onStrokeMove(normPoint)
                        }
                    }
                    lastNormalizedPt = normPoint
                    primary.consume()
                }

                PdfInteractionMode.MARKUP -> {
                    if (!activeMarkupStarted) {
                        activeMarkupStarted = true
                        startScreenPos = primary.position
                        startNormalizedPt = normPoint
                        lastNormalizedPt = normPoint
                        onMarkupStart(normPoint)
                    } else {
                        lastNormalizedPt = normPoint
                        if (primary.positionChanged()) {
                            onMarkupMove(normPoint)
                        }
                    }
                    primary.consume()
                }

                PdfInteractionMode.READ -> {
                    // In READ mode:
                    // - When zoomed in (> 1.04x), allow 1-finger panning across the zoomed canvas.
                    //   Only consume vertical delta if panOffsetY hasn't hit the top/bottom clamp,
                    //   allowing seamless scroll to the next/previous page at page edges.
                    if (gestureState.zoomScale > 1.04f && primary.positionChanged()) {
                        val delta = primary.position - primary.previousPosition
                        val oldPanX = gestureState.panOffsetX
                        val oldPanY = gestureState.panOffsetY
                        gestureState.applyZoomAndPan(
                            zoomMultiplier = 1f,
                            panDeltaX = delta.x,
                            panDeltaY = delta.y
                        )
                        val consumedX = abs(gestureState.panOffsetX - oldPanX) > 0.5f
                        val consumedY = abs(gestureState.panOffsetY - oldPanY) > 0.5f
                        if (consumedX || consumedY) {
                            primary.consume()
                        }
                    }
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

private const val MULTI_TOUCH_CANCEL_THRESHOLD_PX = 16f
