package com.example.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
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
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfInputSourcePolicy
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
import kotlin.math.roundToInt
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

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
    private var zoomValue by mutableFloatStateOf(initialZoom.takeIf { it.isFinite() }?.coerceIn(MIN_ZOOM, MAX_ZOOM) ?: com.example.core.PdfReadingZoom.FIT)
    // Emit actual rounded zoom changes from the single viewport owner, not from an observed
    // composition. No replay: opening the reader does not flash an old percentage.
    private val mutableZoomFeedback = MutableSharedFlow<Int>(
        replay = 0, extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    internal val zoomFeedbackEvents = mutableZoomFeedback.asSharedFlow()
    var zoomScale: Float
        get() = zoomValue
        set(value) {
            if (!value.isFinite()) return
            val previous = (zoomValue * 100f).roundToInt()
            zoomValue = value
            val current = (value * 100f).roundToInt()
            if (previous != current) mutableZoomFeedback.tryEmit(current)
        }
    var writableMargins by mutableStateOf(false)
    var panOffsetX by mutableFloatStateOf(0f)
    var panOffsetY by mutableFloatStateOf(0f)
    var viewportWidthPx by mutableFloatStateOf(0f)
    var viewportHeightPx by mutableFloatStateOf(0f)
    var basePageWidthPx by mutableFloatStateOf(0f)
    var isMultiTouchActive by mutableStateOf(false)
    var isStylusWritingActive by mutableStateOf(false)
    var isSelectingTextOrHandle by mutableStateOf(false)
    var lastStylusContactUpMs: Long = 0L
    var lastStylusHoverOrContactMs: Long = 0L
    var lastMultiTouchEndMs: Long = 0L

    fun updateViewportSize(widthPx: Float, heightPx: Float, pageBaseWidthPx: Float = widthPx) {
        if (widthPx > 0f && heightPx > 0f) {
            viewportWidthPx = widthPx
            viewportHeightPx = heightPx
            basePageWidthPx = pageBaseWidthPx.coerceAtLeast(1f)
            zoomScale = zoomScale.coerceIn(MIN_ZOOM, maxZoomForPage(basePageWidthPx))
            clampPanOffsets()
        }
    }

    /**
     * Exact maximum horizontal pan distance so both the left-most and right-most pixels of the
     * zoomed PDF page remain completely reachable inside the viewport with zero cut-off.
     */
    fun computeMaxPanX(targetZoom: Float = zoomScale): Float {
        if (viewportWidthPx <= 0f || (!writableMargins && targetZoom <= 1.005f)) return 0f
        val effectiveBaseW = if (basePageWidthPx > 0f) basePageWidthPx else viewportWidthPx
        val zoomedW = effectiveBaseW * targetZoom
        if (writableMargins) return com.example.domain.pdf.PdfInkWorkspace.maxPan(zoomedW, viewportWidthPx)
        return max(0f, (zoomedW - viewportWidthPx) * 0.5f)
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
        if (!zoomMultiplier.isFinite() || !panDeltaX.isFinite() || !focalViewportX.isFinite()) return 1f
        val newZoom = (oldZoom * zoomMultiplier).coerceIn(MIN_ZOOM, maxZoomForPage(basePageWidthPx))
        val actualRatio = if (oldZoom > 0f) newZoom / oldZoom else 1f
        zoomScale = newZoom

        if (!writableMargins && newZoom <= 1.01f) {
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
        if (!writableMargins && zoomScale <= 1.01f) return 0f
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
        zoomScale = targetZoom.takeIf { it.isFinite() }?.coerceIn(MIN_ZOOM, maxZoomForPage(basePageWidthPx)) ?: com.example.core.PdfReadingZoom.FIT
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
        if ((!writableMargins && zoomScale <= 1.005f) || viewportWidthPx <= 0f) {
            panOffsetX = 0f
            panOffsetY = 0f
            return
        }
        val maxPanX = computeMaxPanX(zoomScale)
        panOffsetX = panOffsetX.coerceIn(-maxPanX, maxPanX)
        panOffsetY = 0f
    }

    companion object {
        const val MIN_ZOOM = com.example.core.PdfReadingZoom.MIN
        const val MAX_ZOOM = com.example.core.PdfReadingZoom.MAX

        // Compose packs width and height into one Constraints value. The tallest
        // supported page has width/height = .45, so 14400 px implies at most 32000 px.
        fun maxZoomForPage(baseWidthPx: Float): Float =
            if (baseWidthPx.isFinite() && baseWidthPx > 0f)
                (14400f / baseWidthPx).coerceIn(MIN_ZOOM, MAX_ZOOM)
            else MAX_ZOOM

        val Saver = listSaver<PdfGestureState, Any>(
            save = { state ->
                listOf(state.interactionMode.name, state.zoomScale)
            },
            restore = { saved ->
                val modeName = saved.getOrNull(0) as? String
                val mode = PdfInteractionMode.entries.firstOrNull { it.name == modeName }
                    ?: PdfInteractionMode.READ
                val zoom = (saved.getOrNull(1) as? Float) ?: 1f
                PdfGestureState(initialMode = mode, initialZoom = zoom)
            }
        )
    }
}

@Composable
fun rememberPdfGestureState(
    initialMode: PdfInteractionMode = PdfInteractionMode.READ
): PdfGestureState {
    return rememberSaveable(saver = PdfGestureState.Saver) {
        PdfGestureState(initialMode = initialMode)
    }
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
                            singleTouchWasFinger &&
                            !gestureState.isSelectingTextOrHandle &&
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
                                val targetZoom = if (abs(gestureState.zoomScale - 1f) > .01f) 1.0f else 2.1f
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
                                focalViewportX = oldCentroid.x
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
                    // Active in READ, PEN, and MARKUP modes unless dragging a text selection handle or active selection!
                    val allowFingerNavigation = !gestureState.isSelectingTextOrHandle

                    if (allowFingerNavigation) {
                        val primary = pressed.first()
                        val hardwareSource = PdfInputSourcePolicy.classifyPointerType(primary.type)
                        if (hardwareSource.isStylusOrEraser) {
                            prevSingleTouchPos = null
                            continue
                        }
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

                        if (gestureState.computeMaxPanX() > 0f && !gestureState.isSelectingTextOrHandle) {
                            val prevPos = prevSingleTouchPos
                            if (prevPos != null && primary.positionChanged()) {
                                val dx = primary.position.x - prevPos.x
                                val dy = primary.position.y - prevPos.y
                                if (abs(dx) > 0.25f && abs(dx) > abs(dy) * 1.35f) {
                                    gestureState.applyHorizontalPan(dx)
                                    primary.consume()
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
                    gestureState.lastMultiTouchEndMs = System.currentTimeMillis()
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
                val tracker = SinglePageGestureTracker()
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val shouldContinue = processSinglePageGestureStep(
                        event = event,
                        viewportWidthPx = size.width.toFloat().coerceAtLeast(1f),
                        viewportHeightPx = size.height.toFloat().coerceAtLeast(1f),
                        gestureState = gestureState,
                        pageNumber = pageNumber,
                        settings = latestSettings,
                        stylusTracker = stylusTracker,
                        tracker = tracker,
                        onPageActivated = latestOnPageActivated,
                        onHardwareEraser = latestOnHardwareEraser,
                        onStrokeStart = latestOnStrokeStart,
                        onStrokeMove = latestOnStrokeMove,
                        onSingleTapDot = latestOnSingleTapDot,
                        onStrokeEnd = latestOnStrokeEnd,
                        onStrokeCancel = latestOnStrokeCancel,
                        onStylusHover = latestOnStylusHover,
                        onMarkupStart = latestOnMarkupStart,
                        onMarkupMove = latestOnMarkupMove,
                        onMarkupEnd = latestOnMarkupEnd,
                        onStylusTrigger = latestOnStylusTrigger
                    )
                    if (!shouldContinue) break
                }
            }
        }
}

private class SinglePageGestureTracker {
    var activePointerId: PointerId? = null
    var activePointerIsStylus: Boolean = false
    var activePointerIsHardwareEraser: Boolean = false
    var activeSingleStrokeStarted: Boolean = false
    var activeMarkupStarted: Boolean = false
    var pageActivatedDispatched: Boolean = false
    var gestureDownTimeMs: Long = 0L
    var startLocalPos: Offset = Offset.Zero
    var startNormalizedPt: NormalizedStrokePoint = NormalizedStrokePoint(0f, 0f, 1f)
    var lastNormalizedPt: NormalizedStrokePoint = NormalizedStrokePoint(0f, 0f, 1f)
    var maxSingleFingerTravelPx: Float = 0f
}

private fun finishOrCancelSinglePageStrokeOnMultiTouch(
    tracker: SinglePageGestureTracker,
    onStrokeCancel: () -> Unit,
    onStrokeEnd: () -> Unit,
    onHardwareEraser: (Boolean) -> Unit
) {
    if (tracker.activeSingleStrokeStarted) {
        if (tracker.maxSingleFingerTravelPx <= MULTI_TOUCH_CANCEL_THRESHOLD_PX) {
            onStrokeCancel()
        } else {
            onStrokeEnd()
        }
        tracker.activeSingleStrokeStarted = false
    }
    if (tracker.activeMarkupStarted) {
        tracker.activeMarkupStarted = false
    }
    if (tracker.activePointerIsHardwareEraser) {
        tracker.activePointerIsHardwareEraser = false
        onHardwareEraser(false)
    }
    tracker.activePointerId = null
}

@OptIn(ExperimentalComposeUiApi::class)
private fun processSinglePageGestureStep(
    event: PointerEvent,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    gestureState: PdfGestureState,
    pageNumber: Int,
    settings: HandwritingToolSettings,
    stylusTracker: StylusDoubleTapTracker,
    tracker: SinglePageGestureTracker,
    onPageActivated: (Int) -> Unit,
    onHardwareEraser: (Boolean) -> Unit,
    onStrokeStart: (NormalizedStrokePoint) -> Unit,
    onStrokeMove: (NormalizedStrokePoint) -> Unit,
    onSingleTapDot: (NormalizedStrokePoint) -> Unit,
    onStrokeEnd: () -> Unit,
    onStrokeCancel: () -> Unit,
    onStylusHover: (NormalizedStrokePoint?) -> Unit,
    onMarkupStart: (NormalizedStrokePoint) -> Unit,
    onMarkupMove: (NormalizedStrokePoint) -> Unit,
    onMarkupEnd: (NormalizedStrokePoint, NormalizedStrokePoint) -> Unit,
    onStylusTrigger: (StylusHardwareTrigger) -> Unit
): Boolean {
    val nowMs = System.currentTimeMillis()
    val pressed = event.changes.filter { it.pressed }

    if (pressed.isEmpty()) {
        val wasCanceledByOs = tracker.gestureDownTimeMs > 0L && (
            StylusHardwareEventBus.lastFullCancelTimeMs >= tracker.gestureDownTimeMs ||
                (!tracker.activePointerIsStylus && StylusHardwareEventBus.lastPalmCancelTimeMs >= tracker.gestureDownTimeMs)
            )
        if (wasCanceledByOs) {
            if (tracker.activeSingleStrokeStarted || tracker.activeMarkupStarted) {
                onStrokeCancel()
                tracker.activeSingleStrokeStarted = false
                tracker.activeMarkupStarted = false
            }
            if (tracker.activePointerIsHardwareEraser) {
                tracker.activePointerIsHardwareEraser = false
                onHardwareEraser(false)
            }
            return false
        }

        val tapDurationMs = if (tracker.gestureDownTimeMs > 0L) nowMs - tracker.gestureDownTimeMs else 9999L
        val wasQuickStylusTap = tracker.activePointerIsStylus &&
            settings.enableCanvasStylusDoubleTap &&
            tapDurationMs <= STYLUS_TAP_MAX_DURATION_MS &&
            tracker.maxSingleFingerTravelPx <= STYLUS_TAP_MAX_TRAVEL_PX

        if (wasQuickStylusTap) {
            val prevPos = stylusTracker.lastTapPos
            val prevTime = stylusTracker.lastTapTimeMs
            val isDoubleTap = prevPos != Offset.Unspecified &&
                (nowMs - prevTime) in 35L..STYLUS_DOUBLE_TAP_WINDOW_MS &&
                hypot(tracker.startLocalPos.x - prevPos.x, tracker.startLocalPos.y - prevPos.y) <= STYLUS_DOUBLE_TAP_SLOP_PX

            if (isDoubleTap) {
                stylusTracker.lastTapTimeMs = 0L
                stylusTracker.lastTapPos = Offset.Unspecified
                if (tracker.activeSingleStrokeStarted) {
                    onStrokeCancel()
                    tracker.activeSingleStrokeStarted = false
                }
                tracker.activeMarkupStarted = false
                if (tracker.activePointerIsHardwareEraser) {
                    tracker.activePointerIsHardwareEraser = false
                    onHardwareEraser(false)
                }
                onStylusTrigger(StylusHardwareTrigger.DOUBLE_TAP)
                return false
            } else {
                stylusTracker.lastTapTimeMs = nowMs
                stylusTracker.lastTapPos = tracker.startLocalPos
            }
        }

        if (tracker.activeSingleStrokeStarted) {
            if (tracker.maxSingleFingerTravelPx <= DOT_TAP_SNAP_TRAVEL_PX && tapDurationMs <= DOT_TAP_MAX_DURATION_MS) {
                onSingleTapDot(tracker.startNormalizedPt)
            }
            onStrokeEnd()
            tracker.activeSingleStrokeStarted = false
        }
        if (tracker.activeMarkupStarted) {
            onMarkupEnd(tracker.startNormalizedPt, tracker.lastNormalizedPt)
            tracker.activeMarkupStarted = false
        }
        if (tracker.activePointerIsHardwareEraser) {
            tracker.activePointerIsHardwareEraser = false
            onHardwareEraser(false)
        }
        return false
    }

    val stylusPointer = pressed.firstOrNull {
        it.type == PointerType.Stylus || it.type == PointerType.Eraser
    }

    if (gestureState.interactionMode == PdfInteractionMode.READ) {
        if (!tracker.pageActivatedDispatched) {
            tracker.pageActivatedDispatched = true
            onPageActivated(pageNumber)
        }
        if (stylusPointer != null) {
            if (tracker.activePointerId == null) {
                tracker.activePointerId = stylusPointer.id
                tracker.activePointerIsStylus = true
                tracker.gestureDownTimeMs = nowMs
                tracker.startLocalPos = stylusPointer.position
                tracker.maxSingleFingerTravelPx = 0f
            } else if (stylusPointer.id == tracker.activePointerId) {
                val travel = hypot(
                    stylusPointer.position.x - tracker.startLocalPos.x,
                    stylusPointer.position.y - tracker.startLocalPos.y
                )
                tracker.maxSingleFingerTravelPx = max(tracker.maxSingleFingerTravelPx, travel)
            }
        }
        return true
    }

    if (gestureState.isMultiTouchActive && !tracker.activePointerIsStylus) {
        finishOrCancelSinglePageStrokeOnMultiTouch(tracker, onStrokeCancel, onStrokeEnd, onHardwareEraser)
        return true
    }

    if (stylusPointer == null && pressed.size >= 2) {
        finishOrCancelSinglePageStrokeOnMultiTouch(tracker, onStrokeCancel, onStrokeEnd, onHardwareEraser)
        return true
    }

    if (stylusPointer == null && !tracker.activePointerIsStylus) {
        return true
    }

    val primary: PointerInputChange = when {
        tracker.activePointerId != null -> {
            pressed.firstOrNull { it.id == tracker.activePointerId }
                ?: if (stylusPointer != null) {
                    if (!tracker.activePointerIsStylus && tracker.activeSingleStrokeStarted) {
                        onStrokeCancel()
                        tracker.activeSingleStrokeStarted = false
                    }
                    tracker.activePointerId = stylusPointer.id
                    tracker.activePointerIsStylus = true
                    tracker.gestureDownTimeMs = nowMs
                    stylusPointer
                } else {
                    val wasPalmCancel = tracker.gestureDownTimeMs > 0L && (
                        StylusHardwareEventBus.lastFullCancelTimeMs >= tracker.gestureDownTimeMs ||
                            (!tracker.activePointerIsStylus && StylusHardwareEventBus.lastPalmCancelTimeMs >= tracker.gestureDownTimeMs)
                        )
                    if (wasPalmCancel) {
                        if (tracker.activeSingleStrokeStarted || tracker.activeMarkupStarted) {
                            onStrokeCancel()
                            tracker.activeSingleStrokeStarted = false
                            tracker.activeMarkupStarted = false
                        }
                    } else {
                        if (tracker.activeSingleStrokeStarted) {
                            onStrokeEnd()
                            tracker.activeSingleStrokeStarted = false
                        }
                        if (tracker.activeMarkupStarted) {
                            onMarkupEnd(tracker.startNormalizedPt, tracker.lastNormalizedPt)
                            tracker.activeMarkupStarted = false
                        }
                    }
                    if (tracker.activePointerIsHardwareEraser) {
                        tracker.activePointerIsHardwareEraser = false
                        onHardwareEraser(false)
                    }
                    return false
                }
        }
        stylusPointer != null -> {
            tracker.activePointerId = stylusPointer.id
            tracker.activePointerIsStylus = true
            tracker.gestureDownTimeMs = nowMs
            stylusPointer
        }
        else -> {
            val first = pressed.first()
            if (first.isConsumed) return true
            tracker.activePointerId = first.id
            tracker.activePointerIsStylus = false
            tracker.gestureDownTimeMs = nowMs
            first
        }
    }

    if (!tracker.pageActivatedDispatched) {
        tracker.pageActivatedDispatched = true
        onPageActivated(pageNumber)
    }

    val currentTilt = if (tracker.activePointerIsStylus) StylusHardwareEventBus.latestHardwareTilt else 0f
    fun toNormalized(pos: Offset, pressureVal: Float): NormalizedStrokePoint =
        NormalizedStrokePoint(
            x = (pos.x / viewportWidthPx).coerceIn(0f, 1f),
            y = (pos.y / viewportHeightPx).coerceIn(0f, 1f),
            pressure = settings.applyPenPressureSensitivity(pressureVal),
            tilt = currentTilt
        )

    val currentPressure = primary.pressure
    val normPoint = toNormalized(primary.position, currentPressure)

    when (gestureState.interactionMode) {
        PdfInteractionMode.PEN -> {
            if (!tracker.activeSingleStrokeStarted) {
                val isHwEraser = primary.type == PointerType.Eraser
                tracker.activePointerIsHardwareEraser = isHwEraser
                onHardwareEraser(isHwEraser)

                tracker.activeSingleStrokeStarted = true
                tracker.startLocalPos = primary.position
                tracker.startNormalizedPt = normPoint
                tracker.maxSingleFingerTravelPx = 0f
                onStylusHover(null)
                onStrokeStart(normPoint)
            } else {
                val historical = primary.historical
                if (historical.isNotEmpty()) {
                    val prevPressure = tracker.lastNormalizedPt.pressure
                    val hCount = historical.size
                    for (idx in 0 until hCount) {
                        val h = historical[idx]
                        val frac = (idx + 1).toFloat() / (hCount + 1).toFloat()
                        val interpPressure = prevPressure + (currentPressure - prevPressure) * frac
                        val hNorm = toNormalized(h.position, interpPressure)
                        val travel = hypot(
                            h.position.x - tracker.startLocalPos.x,
                            h.position.y - tracker.startLocalPos.y
                        )
                        tracker.maxSingleFingerTravelPx = max(tracker.maxSingleFingerTravelPx, travel)
                        onStrokeMove(hNorm)
                        tracker.lastNormalizedPt = hNorm
                    }
                }
                val travel = hypot(
                    primary.position.x - tracker.startLocalPos.x,
                    primary.position.y - tracker.startLocalPos.y
                )
                tracker.maxSingleFingerTravelPx = max(tracker.maxSingleFingerTravelPx, travel)
                if (primary.positionChanged()) {
                    onStrokeMove(normPoint)
                }
            }
            tracker.lastNormalizedPt = normPoint
            primary.consume()
        }

        PdfInteractionMode.MARKUP -> {
            if (!tracker.activeMarkupStarted) {
                tracker.activeMarkupStarted = true
                tracker.startLocalPos = primary.position
                tracker.startNormalizedPt = normPoint
                tracker.lastNormalizedPt = normPoint
                onMarkupStart(normPoint)
            } else {
                tracker.lastNormalizedPt = normPoint
                if (primary.positionChanged()) {
                    onMarkupMove(normPoint)
                }
            }
            primary.consume()
        }

        PdfInteractionMode.READ -> Unit
    }
    return true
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
    allowCrossPageEraser: Boolean,
    getVisiblePageRects: () -> List<PageViewportRect>,
    onAutoEdgeScroll: (deltaPx: Float) -> Unit,
    onPageActivated: (pageNumber: Int) -> Unit,
    onStylusTrigger: (StylusHardwareTrigger) -> Unit,
    onHardwareEraserActive: (Boolean) -> Unit,
    onSingleTapDot: (pageNumber: Int, point: NormalizedStrokePoint) -> Unit,
    onStylusHover: (pageNumber: Int, point: NormalizedStrokePoint?) -> Unit,
    onStrokeStart: (pageNumber: Int, point: NormalizedStrokePoint) -> Unit,
    onStrokeMove: (pageNumber: Int, point: NormalizedStrokePoint) -> Unit,
    onStrokeEnd: (pageNumber: Int, continuingOnNextPage: Boolean) -> Unit,
    onStrokeCancel: () -> Unit,
    onMarkupStart: (pageNumber: Int, point: NormalizedStrokePoint) -> Unit,
    onMarkupMove: (pageNumber: Int, point: NormalizedStrokePoint) -> Unit,
    onMarkupEnd: (pageNumber: Int, startPoint: NormalizedStrokePoint, endPoint: NormalizedStrokePoint) -> Unit
): Modifier = composed {
    val latestSettings by rememberUpdatedState(handwritingSettings)
    val latestAllowCrossPage by rememberUpdatedState(allowCrossPageContinuation)
    val latestAllowCrossPageEraser by rememberUpdatedState(allowCrossPageEraser)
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

    val pointerMemory = remember { StylusPointerMemory() }
    val pressureEraserController = remember { StylusPressureEraserController() }

    this.pointerInput(gestureState) {
        awaitPointerEventScope {
            val tracker = StylusStrokeTracker(
                gestureState = gestureState,
                memory = pointerMemory,
                pressureEraserController = pressureEraserController
            )
            try {
                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                    processStylusPointerEvent(
                        event = event,
                        viewportHeightPx = size.height.toFloat(),
                        tracker = tracker,
                        settings = latestSettings,
                        allowCrossPage = latestAllowCrossPage,
                        allowCrossPageEraser = latestAllowCrossPageEraser,
                        getRects = latestGetRects,
                        onAutoEdgeScroll = latestOnAutoEdgeScroll,
                        onPageActivated = latestOnPageActivated,
                        onStylusTrigger = latestOnStylusTrigger,
                        onHardwareEraser = latestOnHardwareEraser,
                        onSingleTapDot = latestOnSingleTapDot,
                        onStylusHover = latestOnStylusHover,
                        onStrokeStart = latestOnStrokeStart,
                        onStrokeMove = latestOnStrokeMove,
                        onStrokeEnd = latestOnStrokeEnd,
                        onStrokeCancel = latestOnStrokeCancel,
                        onMarkupStart = latestOnMarkupStart,
                        onMarkupMove = latestOnMarkupMove,
                        onMarkupEnd = latestOnMarkupEnd
                    )
                }
            } finally {
                gestureState.isStylusWritingActive = false
            }
        }
    }
}

internal class StylusPointerMemory {
    var lastStylusTapUpTimeMs: Long = 0L
    var lastStylusTapUpPos: Offset = Offset.Zero
    var lastStylusTapDownTimeMs: Long = 0L
    var lastHoveredPage: Int? = null
}

internal class StylusStrokeTracker(
    val gestureState: PdfGestureState,
    val memory: StylusPointerMemory,
    val pressureEraserController: StylusPressureEraserController
) {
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
}

@OptIn(ExperimentalComposeUiApi::class)
private fun processStylusPointerEvent(
    event: PointerEvent,
    viewportHeightPx: Float,
    tracker: StylusStrokeTracker,
    settings: HandwritingToolSettings,
    allowCrossPage: Boolean,
    allowCrossPageEraser: Boolean,
    getRects: () -> List<PageViewportRect>,
    onAutoEdgeScroll: (deltaPx: Float) -> Unit,
    onPageActivated: (pageNumber: Int) -> Unit,
    onStylusTrigger: (StylusHardwareTrigger) -> Unit,
    onHardwareEraser: (Boolean) -> Unit,
    onSingleTapDot: (pageNumber: Int, point: NormalizedStrokePoint) -> Unit,
    onStylusHover: (pageNumber: Int, point: NormalizedStrokePoint?) -> Unit,
    onStrokeStart: (pageNumber: Int, point: NormalizedStrokePoint) -> Unit,
    onStrokeMove: (pageNumber: Int, point: NormalizedStrokePoint) -> Unit,
    onStrokeEnd: (pageNumber: Int, continuingOnNextPage: Boolean) -> Unit,
    onStrokeCancel: () -> Unit,
    onMarkupStart: (pageNumber: Int, point: NormalizedStrokePoint) -> Unit,
    onMarkupMove: (pageNumber: Int, point: NormalizedStrokePoint) -> Unit,
    onMarkupEnd: (pageNumber: Int, startPoint: NormalizedStrokePoint, endPoint: NormalizedStrokePoint) -> Unit
) {
    val changes = event.changes
    val isExitEvent = event.type == PointerEventType.Exit
    val rawPressedChanges = changes.filter { it.pressed }

    pruneLiftedIgnoredPalmPointers(tracker.ignoredPalmPointerIds, rawPressedChanges)

    val hoverStylus = changes.firstOrNull { !it.pressed && StylusInputPolicy.isStylusPointer(it.type) }
    val activeHoverStylus = if (isExitEvent) null else hoverStylus
    val pressedStylus = rawPressedChanges.firstOrNull { StylusInputPolicy.isStylusPointer(it.type) }

    if (isExitEvent && hoverStylus != null && pressedStylus == null) {
        tracker.gestureState.lastStylusHoverOrContactMs = 0L
    } else if (activeHoverStylus != null || pressedStylus != null) {
        tracker.gestureState.lastStylusHoverOrContactMs = System.currentTimeMillis()
        tracker.gestureState.isMultiTouchActive = false
        val shouldPreemptTouch = pressedStylus != null || rawPressedChanges.size == 1
        if (shouldPreemptTouch && rawPressedChanges.isNotEmpty()) {
            for (c in rawPressedChanges) {
                if (!StylusInputPolicy.isStylusPointer(c.type)) {
                    tracker.ignoredPalmPointerIds.add(c.id)
                    c.consume()
                }
            }
            if (!tracker.activePointerWasStylus &&
                (tracker.activeStrokeStarted || tracker.activeMarkupStarted || tracker.activePointerId != null)
            ) {
                if (tracker.activeStrokeStarted || tracker.activeMarkupStarted) {
                    onStrokeCancel()
                }
                tracker.resetActiveStrokeState()
            }
        }
    }

    if (tracker.ignoredPalmPointerIds.isNotEmpty()) {
        for (c in rawPressedChanges) {
            if (c.id in tracker.ignoredPalmPointerIds) {
                c.consume()
            }
        }
    }

    val pressedChanges = if (tracker.ignoredPalmPointerIds.isEmpty()) {
        rawPressedChanges
    } else {
        rawPressedChanges.filterNot { it.id in tracker.ignoredPalmPointerIds }
    }

    if ((event.type == PointerEventType.Move || event.type == PointerEventType.Enter || isExitEvent) &&
        hoverStylus != null
    ) {
        handleStylusHoverEvent(
            hoverStylus = hoverStylus,
            isExitEvent = isExitEvent,
            tracker = tracker,
            getRects = getRects,
            onHardwareEraser = onHardwareEraser,
            onStylusHover = onStylusHover
        )
        if (pressedChanges.isEmpty() && !tracker.activeStrokeStarted && !tracker.activeMarkupStarted) {
            return
        }
    }

    val hasStylusAlongsidePalm = rawPressedChanges.size >= 2 && pressedStylus != null
    if (hasStylusAlongsidePalm) {
        for (c in rawPressedChanges) {
            if (!StylusInputPolicy.isStylusPointer(c.type)) {
                tracker.ignoredPalmPointerIds.add(c.id)
                c.consume()
            }
        }
    } else if ((pressedChanges.size >= 2 || tracker.gestureState.isMultiTouchActive) && pressedStylus == null) {
        if (tracker.activeStrokeStarted || tracker.activeMarkupStarted) {
            if (tracker.maxTravelPx < MULTI_TOUCH_CANCEL_THRESHOLD_PX) {
                onStrokeCancel()
                tracker.strokeCancelledByMultiTouch = true
            } else {
                val activePage = tracker.currentPageNumber
                if (tracker.activeStrokeStarted && activePage != null) {
                    onStrokeEnd(activePage, false)
                } else if (tracker.activeMarkupStarted && activePage != null) {
                    val s = tracker.startNormalizedPt
                    val e = tracker.lastNormalizedPt
                    if (s != null && e != null) onMarkupEnd(activePage, s, e)
                }
            }
            tracker.activeStrokeStarted = false
            tracker.activeMarkupStarted = false
        }
        if (pressedChanges.isEmpty()) {
            tracker.resetActiveStrokeState()
        }
        return
    }

    if (pressedChanges.isEmpty() || (tracker.activePointerWasStylus && pressedStylus == null)) {
        handleStylusPointerLift(
            rawPressedChanges = rawPressedChanges,
            tracker = tracker,
            settings = settings,
            onStylusTrigger = onStylusTrigger,
            onHardwareEraser = onHardwareEraser,
            onSingleTapDot = onSingleTapDot,
            onStylusHover = onStylusHover,
            onStrokeEnd = onStrokeEnd,
            onMarkupEnd = onMarkupEnd
        )
        return
    }

    val primary = pressedStylus
        ?: pressedChanges.firstOrNull { it.id == tracker.activePointerId }
        ?: pressedChanges.first()
    if (tracker.activePointerId == null || pressedStylus != null) {
        tracker.activePointerId = primary.id
    }

    val isStylus = StylusInputPolicy.isStylusPointer(primary.type)
    val isHardwareEraser = primary.type == PointerType.Eraser
    val mode = tracker.gestureState.interactionMode

    if (isStylus) {
        tracker.strokeCancelledByMultiTouch = false
    }

    val nowCheckMs = System.currentTimeMillis()
    val withinActiveStylusWindow =
        pressedStylus != null ||
            activeHoverStylus != null ||
            (tracker.gestureState.lastStylusHoverOrContactMs > 0L &&
                (nowCheckMs - tracker.gestureState.lastStylusHoverOrContactMs) in 0L..StylusInputPolicy.ACTIVE_STYLUS_HOVER_PALM_WINDOW_MS) ||
            StylusInputPolicy.isWithinPostStylusPalmCooldown(
                nowMs = nowCheckMs,
                lastStylusUpMs = tracker.gestureState.lastStylusContactUpMs
            )
    if (!isStylus &&
        !tracker.activeStrokeStarted &&
        !tracker.activeMarkupStarted &&
        withinActiveStylusWindow
    ) {
        tracker.ignoredPalmPointerIds.add(primary.id)
        primary.consume()
        return
    }

    if (isStylus && (mode == PdfInteractionMode.READ || isHardwareEraser)) {
        tracker.gestureState.interactionMode = PdfInteractionMode.PEN
    }
    val effectiveMode = tracker.gestureState.interactionMode

    val hardwareSource = PdfInputSourcePolicy.classifyPointerType(primary.type)
    val shouldDraw = PdfInputSourcePolicy.canDrawOrEraseInk(
        source = hardwareSource,
        interactionMode = effectiveMode
    )
    if (!shouldDraw) return

    if (isStylus) {
        primary.consume()
    } else if (primary.isConsumed && !tracker.activeStrokeStarted && !tracker.activeMarkupStarted) {
        return
    }

    val barrelButtonPressed = event.buttons.isSecondaryPressed || event.buttons.isTertiaryPressed
    if (isStylus && barrelButtonPressed && !tracker.barrelButtonWasDown && !tracker.barrelTriggeredThisGesture) {
        tracker.barrelTriggeredThisGesture = true
        if (tracker.activeStrokeStarted && tracker.maxTravelPx < 16f) {
            onStrokeCancel()
            tracker.activeStrokeStarted = false
            tracker.strokeCancelledByMultiTouch = true
        }
        onStylusTrigger(StylusHardwareTrigger.MAIN_BUTTON_SINGLE_CLICK)
    }
    tracker.barrelButtonWasDown = barrelButtonPressed
    if (tracker.barrelTriggeredThisGesture && !tracker.activeStrokeStarted) {
        primary.consume()
        return
    }

    val rects = getRects()
    if (rects.isEmpty()) return

    val sampleStartNs = System.nanoTime()
    val nowSampleMs = System.currentTimeMillis()
    val rawPressure = if (isStylus) {
        if (primary.pressure > 0.01f) primary.pressure else 0.72f
    } else {
        1.0f
    }

    if (isStylus && (!tracker.activeStrokeStarted || nowSampleMs - tracker.lastTelemetryReportMs >= 32L)) {
        tracker.lastTelemetryReportMs = nowSampleMs
        StylusHardwareEventBus.reportStylusSample(
            pressure = rawPressure,
            tiltRad = StylusHardwareEventBus.latestHardwareTilt * 1.15f,
            isHover = false,
            isEraserToolType = isHardwareEraser
        )
    }

    if (isStylus && !isHardwareEraser && effectiveMode == PdfInteractionMode.PEN) {
        val allowEnterEraserNow = !tracker.activeStrokeStarted ||
            tracker.pressureEraserController.isPressureEraserActive ||
            tracker.maxTravelPx <= 14f
        val pressureTransition = if (allowEnterEraserNow) {
            tracker.pressureEraserController.onStylusPressureSample(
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
                if (tracker.activeStrokeStarted && tracker.currentPageNumber != null) {
                    onStrokeCancel()
                    tracker.activeStrokeStarted = false
                }
                tracker.lastEraserDispatchState = true
                onHardwareEraser(true)
            }
            StylusPressureEraserTransition.EXIT_TO_PEN -> {
                val activePage = tracker.currentPageNumber
                if (tracker.activeStrokeStarted && activePage != null) {
                    onStrokeEnd(activePage, false)
                    tracker.activeStrokeStarted = false
                }
                tracker.lastEraserDispatchState = false
                onHardwareEraser(false)
            }
            StylusPressureEraserTransition.NONE -> Unit
        }
    }

    val effectiveEraserActive = isHardwareEraser || tracker.pressureEraserController.isPressureEraserActive
    val crossPageForGesture = if (effectiveEraserActive) allowCrossPageEraser else allowCrossPage
    val pressure = settings.applyPenPressureSensitivity(rawPressure)
    val currentTilt = if (isStylus) StylusHardwareEventBus.latestHardwareTilt else 0f

    var processedSamples = 0
    if (tracker.activeStrokeStarted && primary.historical.isNotEmpty()) {
        for (h in primary.historical) {
            dispatchStylusSample(
                vx = h.position.x,
                vy = h.position.y,
                samplePressure = pressure,
                currentTilt = currentTilt,
                isStylus = isStylus,
                effectiveMode = effectiveMode,
                effectiveEraserActive = effectiveEraserActive,
                rects = rects,
                tracker = tracker,
                allowCrossPage = crossPageForGesture,
                onStrokeEnd = onStrokeEnd,
                onHardwareEraser = onHardwareEraser,
                onPageActivated = onPageActivated,
                onStrokeStart = onStrokeStart,
                onStrokeMove = onStrokeMove,
                onMarkupStart = onMarkupStart,
                onMarkupMove = onMarkupMove
            )
            processedSamples++
        }
    }
    if (!tracker.activeStrokeStarted && !tracker.activeMarkupStarted) {
        dispatchStylusSample(
            vx = primary.position.x,
            vy = primary.position.y,
            samplePressure = pressure,
            currentTilt = currentTilt,
            isStylus = isStylus,
            effectiveMode = effectiveMode,
            effectiveEraserActive = effectiveEraserActive,
            rects = rects,
            tracker = tracker,
                allowCrossPage = crossPageForGesture,
                onStrokeEnd = onStrokeEnd,
            onHardwareEraser = onHardwareEraser,
            onPageActivated = onPageActivated,
            onStrokeStart = onStrokeStart,
            onStrokeMove = onStrokeMove,
            onMarkupStart = onMarkupStart,
            onMarkupMove = onMarkupMove
        )
        processedSamples++
    } else if (primary.positionChanged()) {
        dispatchStylusSample(
            vx = primary.position.x,
            vy = primary.position.y,
            samplePressure = pressure,
            currentTilt = currentTilt,
            isStylus = isStylus,
            effectiveMode = effectiveMode,
            effectiveEraserActive = effectiveEraserActive,
            rects = rects,
            tracker = tracker,
                allowCrossPage = crossPageForGesture,
                onStrokeEnd = onStrokeEnd,
            onHardwareEraser = onHardwareEraser,
            onPageActivated = onPageActivated,
            onStrokeStart = onStrokeStart,
            onStrokeMove = onStrokeMove,
            onMarkupStart = onMarkupStart,
            onMarkupMove = onMarkupMove
        )
        processedSamples++
    }

    if (!isStylus &&
        StylusInputPolicy.allowAutoEdgeScrollForStylus() &&
        tracker.activeStrokeStarted &&
        crossPageForGesture &&
        tracker.maxTravelPx > 14f
    ) {
        val edgeZonePx = (viewportHeightPx * 0.085f).coerceIn(36f, 84f)
        val scrollDelta = ContinuousPdfStylusMapper.computeAutoEdgeScrollDeltaPx(
            vy = primary.position.y,
            viewportHeightPx = viewportHeightPx,
            edgeZonePx = edgeZonePx,
            maxStepPx = 16f
        )
        if (abs(scrollDelta) > 0.5f) {
            onAutoEdgeScroll(scrollDelta)
        }
    }

    if (isStylus && tracker.activeStrokeStarted && !tracker.longPressTriggeredThisGesture &&
        settings.stylusButtonLongPressAction != StylusShortcutAction.NONE &&
        tracker.maxTravelPx <= STYLUS_TAP_MAX_TRAVEL_PX &&
        (System.currentTimeMillis() - tracker.strokeStartTimeMs) >= 540L
    ) {
        tracker.longPressTriggeredThisGesture = true
        onStrokeCancel()
        tracker.activeStrokeStarted = false
        tracker.strokeCancelledByMultiTouch = true
        onStylusTrigger(StylusHardwareTrigger.BUTTON_LONG_PRESS)
    }

    if (processedSamples > 0) {
        val elapsedUs = (System.nanoTime() - sampleStartNs) / 1_000L
        PerformanceMonitor.recordStylusSampleBatch(processedSamples, elapsedUs)
    }

    if (tracker.activeStrokeStarted || tracker.activeMarkupStarted || isStylus) {
        primary.consume()
    }
}

private fun pruneLiftedIgnoredPalmPointers(
    ignoredPalmPointerIds: HashSet<PointerId>,
    rawPressedChanges: List<PointerInputChange>
) {
    if (ignoredPalmPointerIds.isEmpty()) return
    if (rawPressedChanges.isEmpty()) {
        ignoredPalmPointerIds.clear()
        return
    }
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

private fun handleStylusHoverEvent(
    hoverStylus: PointerInputChange,
    isExitEvent: Boolean,
    tracker: StylusStrokeTracker,
    getRects: () -> List<PageViewportRect>,
    onHardwareEraser: (Boolean) -> Unit,
    onStylusHover: (pageNumber: Int, point: NormalizedStrokePoint?) -> Unit
) {
    val hoverIsHwEraser = hoverStylus.type == PointerType.Eraser
    if (hoverIsHwEraser != tracker.lastEraserDispatchState && !tracker.activeStrokeStarted) {
        tracker.lastEraserDispatchState = hoverIsHwEraser
        onHardwareEraser(hoverIsHwEraser)
    }
    if (isExitEvent) {
        tracker.memory.lastHoveredPage?.let { p -> onStylusHover(p, null) }
        tracker.memory.lastHoveredPage = null
        return
    }
    val rects = getRects()
    val mapped = ContinuousPdfStylusMapper.mapViewportToPage(
        vx = hoverStylus.position.x,
        vy = hoverStylus.position.y,
        visiblePages = rects,
        activePageHint = tracker.memory.lastHoveredPage,
        pressure = 0.5f,
        tilt = StylusHardwareEventBus.latestHardwareTilt,
        horizontalTolerancePx = 64f
    )
    if (mapped != null) {
        val prevHover = tracker.memory.lastHoveredPage
        if (prevHover != null && prevHover != mapped.pageNumber) {
            onStylusHover(prevHover, null)
        }
        tracker.memory.lastHoveredPage = mapped.pageNumber
        onStylusHover(mapped.pageNumber, mapped.point)
    } else {
        tracker.memory.lastHoveredPage?.let { p -> onStylusHover(p, null) }
        tracker.memory.lastHoveredPage = null
    }
}

private fun handleStylusPointerLift(
    rawPressedChanges: List<PointerInputChange>,
    tracker: StylusStrokeTracker,
    settings: HandwritingToolSettings,
    onStylusTrigger: (StylusHardwareTrigger) -> Unit,
    onHardwareEraser: (Boolean) -> Unit,
    onSingleTapDot: (pageNumber: Int, point: NormalizedStrokePoint) -> Unit,
    onStylusHover: (pageNumber: Int, point: NormalizedStrokePoint?) -> Unit,
    onStrokeEnd: (pageNumber: Int, continuingOnNextPage: Boolean) -> Unit,
    onMarkupEnd: (pageNumber: Int, startPoint: NormalizedStrokePoint, endPoint: NormalizedStrokePoint) -> Unit
) {
    val activePage = tracker.currentPageNumber
    if (!tracker.strokeCancelledByMultiTouch && activePage != null) {
        val elapsedMs = (System.currentTimeMillis() - tracker.strokeStartTimeMs).coerceAtLeast(0L)
        if (tracker.activeStrokeStarted) {
            val isQuickTapDot = tracker.maxTravelPx <= DOT_TAP_SNAP_TRAVEL_PX &&
                elapsedMs <= DOT_TAP_MAX_DURATION_MS
            val startPt = tracker.startNormalizedPt
            if (isQuickTapDot && startPt != null) {
                onSingleTapDot(activePage, startPt)
            }
            onStrokeEnd(activePage, false)

            if (tracker.activePointerWasStylus &&
                settings.enableCanvasStylusDoubleTap &&
                tracker.maxTravelPx <= STYLUS_TAP_MAX_TRAVEL_PX &&
                elapsedMs <= STYLUS_TAP_MAX_DURATION_MS &&
                settings.stylusDoubleTapAction != StylusShortcutAction.NONE
            ) {
                val nowUpMs = System.currentTimeMillis()
                val tapGapMs = nowUpMs - tracker.memory.lastStylusTapUpTimeMs
                val tapDistPx = hypot(
                    tracker.startViewportPos.x - tracker.memory.lastStylusTapUpPos.x,
                    tracker.startViewportPos.y - tracker.memory.lastStylusTapUpPos.y
                )
                if (tapGapMs in 35L..STYLUS_DOUBLE_TAP_WINDOW_MS &&
                    tapDistPx <= STYLUS_DOUBLE_TAP_SLOP_PX &&
                    nowUpMs - tracker.memory.lastStylusTapDownTimeMs < 700L
                ) {
                    tracker.memory.lastStylusTapUpTimeMs = 0L
                    onStylusTrigger(StylusHardwareTrigger.DOUBLE_TAP)
                } else {
                    tracker.memory.lastStylusTapUpTimeMs = nowUpMs
                    tracker.memory.lastStylusTapUpPos = tracker.startViewportPos
                }
            }
        } else if (tracker.activeMarkupStarted) {
            val s = tracker.startNormalizedPt
            val e = tracker.lastNormalizedPt
            if (s != null && e != null) {
                onMarkupEnd(activePage, s, e)
            }
        }
    }
    if (tracker.activePointerWasStylus) {
        val nowUp = System.currentTimeMillis()
        tracker.gestureState.lastStylusContactUpMs = nowUp
        tracker.gestureState.lastStylusHoverOrContactMs = nowUp
    }
    val liftTransition = tracker.pressureEraserController.onStylusUp(
        returnToPenOnLift = settings.pressureEraserReturnToPen
    )
    if (liftTransition == StylusPressureEraserTransition.EXIT_TO_PEN || tracker.lastEraserDispatchState) {
        tracker.lastEraserDispatchState = false
        onHardwareEraser(false)
    }
    tracker.memory.lastHoveredPage?.let { p -> onStylusHover(p, null) }
    tracker.memory.lastHoveredPage = null

    for (c in rawPressedChanges) {
        if (!StylusInputPolicy.isStylusPointer(c.type)) {
            tracker.ignoredPalmPointerIds.add(c.id)
            c.consume()
        }
    }
    tracker.resetActiveStrokeState()
}

internal fun dispatchStylusSample(
    vx: Float,
    vy: Float,
    samplePressure: Float,
    currentTilt: Float,
    isStylus: Boolean,
    effectiveMode: PdfInteractionMode,
    effectiveEraserActive: Boolean,
    rects: List<PageViewportRect>,
    tracker: StylusStrokeTracker,
    allowCrossPage: Boolean,
    onStrokeEnd: (pageNumber: Int, continuingOnNextPage: Boolean) -> Unit,
    onHardwareEraser: (Boolean) -> Unit,
    onPageActivated: (pageNumber: Int) -> Unit,
    onStrokeStart: (pageNumber: Int, point: NormalizedStrokePoint) -> Unit,
    onStrokeMove: (pageNumber: Int, point: NormalizedStrokePoint) -> Unit,
    onMarkupStart: (pageNumber: Int, point: NormalizedStrokePoint) -> Unit,
    onMarkupMove: (pageNumber: Int, point: NormalizedStrokePoint) -> Unit
) {
    val hintPage = tracker.currentPageNumber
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
        val pt = anchorRect.copy(writableMargins = false).toNormalizedPoint(vx, vy, samplePressure, tilt = currentTilt)
        if (!tracker.activeMarkupStarted) {
            tracker.activeMarkupStarted = true
            tracker.gestureState.isStylusWritingActive = isStylus
            tracker.currentPageNumber = anchorPage
            tracker.activePointerWasStylus = isStylus
            tracker.startViewportPos = Offset(vx, vy)
            tracker.lastViewportPos = Offset(vx, vy)
            tracker.startNormalizedPt = pt
            tracker.lastNormalizedPt = pt
            tracker.strokeStartTimeMs = System.currentTimeMillis()
            onPageActivated(anchorPage)
            onMarkupStart(anchorPage, pt)
        } else {
            tracker.lastViewportPos = Offset(vx, vy)
            tracker.lastNormalizedPt = pt
            onMarkupMove(anchorPage, pt)
        }
        return
    }

    if (!tracker.activeStrokeStarted) {
        tracker.activeStrokeStarted = true
        tracker.gestureState.isStylusWritingActive = isStylus
        tracker.currentPageNumber = mapped.pageNumber
        tracker.activePointerWasStylus = isStylus
        tracker.startViewportPos = Offset(vx, vy)
        tracker.lastViewportPos = Offset(vx, vy)
        tracker.startNormalizedPt = mapped.point
        tracker.lastNormalizedPt = mapped.point
        tracker.strokeStartTimeMs = System.currentTimeMillis()
        if (isStylus) tracker.memory.lastStylusTapDownTimeMs = tracker.strokeStartTimeMs
        tracker.maxTravelPx = 0f
        tracker.lastEraserDispatchState = effectiveEraserActive
        onHardwareEraser(effectiveEraserActive)
        onPageActivated(mapped.pageNumber)
        onStrokeStart(mapped.pageNumber, mapped.point)
        return
    }

    val travel = hypot(vx - tracker.startViewportPos.x, vy - tracker.startViewportPos.y)
    tracker.maxTravelPx = max(tracker.maxTravelPx, travel)

    val prevPageNum = tracker.currentPageNumber
    if (prevPageNum != null && mapped.pageNumber != prevPageNum) {
        val stayRect = rects.firstOrNull { it.pageNumber == prevPageNum }
        val nextRect = rects.firstOrNull { it.pageNumber == mapped.pageNumber }
        val previous = tracker.lastNormalizedPt
        if (allowCrossPage && stayRect?.writableMargins == true &&
            nextRect != null && previous != null) {
            val split = ContinuousPdfStylusMapper.computeBoundarySplit(stayRect, nextRect,
                tracker.lastViewportPos.x, tracker.lastViewportPos.y, previous, vx, vy, mapped.point)
            onStrokeMove(prevPageNum, split.exitPoint)
            onStrokeEnd(prevPageNum, true)
            tracker.currentPageNumber = mapped.pageNumber
            onPageActivated(mapped.pageNumber)
            onStrokeStart(mapped.pageNumber, split.entryPoint)
            onStrokeMove(mapped.pageNumber, mapped.point)
            tracker.lastViewportPos = Offset(vx, vy)
            tracker.lastNormalizedPt = mapped.point
            return
        }
        if (stayRect != null) {
            val stayPt = stayRect.toNormalizedPoint(vx, vy, samplePressure, tilt = currentTilt)
            onStrokeMove(prevPageNum, stayPt)
            tracker.lastViewportPos = Offset(vx, vy)
            tracker.lastNormalizedPt = stayPt
            return
        }
        // Never store a neighbouring page's normalized coordinates under the original page ID.
        return
    }

    val targetPage = tracker.currentPageNumber ?: mapped.pageNumber
    onStrokeMove(targetPage, mapped.point)
    tracker.lastViewportPos = Offset(vx, vy)
    tracker.lastNormalizedPt = mapped.point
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

internal fun canContinuePdfStrokeAcrossPages(tool: PdfAnnotationTool, areaErase: Boolean): Boolean =
    tool.isDrawingTool || tool == PdfAnnotationTool.LASER_POINTER ||
        (tool == PdfAnnotationTool.ERASER && !areaErase)
