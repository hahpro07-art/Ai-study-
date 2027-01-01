package com.example.domain.pdf

import kotlin.math.abs

/** Side writing is bounded to half a page on either side; original PDF coordinates never change. */
object PdfInkWorkspace {
    const val SIDE = 0.5f
    fun clampX(x: Float): Float = if (x.isFinite()) x.coerceIn(-SIDE, 1f + SIDE) else 0f
    fun maxPan(pageWidth: Float, viewportWidth: Float): Float =
        ((pageWidth * (1f + 2f * SIDE) - viewportWidth) / 2f).coerceAtLeast(0f)
}

/**
 * Live geometric bounds of a visible PDF page expressed in the outer PDF viewport's local pixel coordinates.
 * Already reflects current zoom scale, horizontal pan offset, and LazyColumn vertical scroll position.
 */
data class PageViewportRect(
    val pageNumber: Int,
    val leftPx: Float,
    val topPx: Float,
    val widthPx: Float,
    val heightPx: Float,
    val writableMargins: Boolean = false
) {
    val rightPx: Float get() = leftPx + widthPx
    val bottomPx: Float get() = topPx + heightPx

    fun inkX(x: Float): Float = if (writableMargins) PdfInkWorkspace.clampX(x) else x.coerceIn(0f, 1f)
    fun containsWritableX(vx: Float, tolerance: Float): Boolean =
        vx in (leftPx - (if (writableMargins) widthPx * PdfInkWorkspace.SIDE else tolerance))..
            (rightPx + (if (writableMargins) widthPx * PdfInkWorkspace.SIDE else tolerance))

    fun containsY(vy: Float): Boolean = vy in topPx..bottomPx

    fun containsPoint(vx: Float, vy: Float): Boolean =
        vx in leftPx..rightPx && vy in topPx..bottomPx

    fun toNormalizedPoint(
        vx: Float,
        vy: Float,
        pressure: Float = 1f,
        tilt: Float = 0f
    ): NormalizedStrokePoint {
        val safeW = widthPx.coerceAtLeast(1f)
        val safeH = heightPx.coerceAtLeast(1f)
        return NormalizedStrokePoint(
            x = inkX((vx - leftPx) / safeW),
            y = ((vy - topPx) / safeH).coerceIn(0f, 1f),
            pressure = pressure.coerceIn(0.15f, 1.6f),
            tilt = tilt.coerceIn(0f, 1f)
        )
    }
}

/**
 * Result of mapping a viewport pointer coordinate `(vx, vy)` onto the continuous multi-page PDF surface.
 */
data class MappedViewportPoint(
    val pageNumber: Int,
    val point: NormalizedStrokePoint,
    val isInsideExactBounds: Boolean
)

/**
 * Clean non-overlapping split points when a single continuous stylus stroke crosses from
 * [exitPageNumber] into [entryPageNumber] across the inter-page seam without lifting the pen.
 */
data class CrossPageTransitionSplit(
    val exitPageNumber: Int,
    val exitPoint: NormalizedStrokePoint,
    val entryPageNumber: Int,
    val entryPoint: NormalizedStrokePoint
)

/**
 * Pure-Kotlin coordinate mapper & continuous cross-page stroke splitter for the PDF viewer.
 *
 * Solves the per-page pointer-isolation bug where starting a stylus stroke on page N and dragging
 * across the boundary into page N+1 without lifting the pen previously pinned ink to page N's edge.
 *
 * Design guarantees:
 * 1. Exact zoom & pan invariance: pages report their transformed viewport bounds, so normalized
 *    `(x, y) in [0..1]` coordinates match saved PDF coordinates identically at 1x, 2x, or 3x zoom.
 * 2. Zero seam duplication: every pointer sample maps deterministically to at most ONE page.
 * 3. Smooth boundary continuity: crossing from page N to N+1 linearly interpolates the exact
 *    `(x, pressure, tilt)` exit point at `y = 1.0f` on page N and entry point at `y = 0.0f` on page N+1
 *    (and vice versa when writing upward from N+1 into N).
 */
object ContinuousPdfStylusMapper {

    /**
     * Maps a pointer sample in viewport pixel coordinates `(vx, vy)` onto the corresponding visible PDF page.
     *
     * Rules:
     * - If `vy` lies strictly inside a page's `[topPx, bottomPx]`, that exact page wins immediately.
     * - If `vy` falls inside the narrow inter-page seam gap between page A and page B:
     *   - If [activePageHint] is null (initial DOWN), picks the nearest page by vertical distance.
     *   - If [activePageHint] is one of the adjacent pages, snaps cleanly to the closer edge ONLY once
     *     the pointer crosses past the seam midpoint, preventing oscillation/jitter right on the hairline seam.
     * - If `vy` is above the first visible page or below the last visible page (during rapid drags),
     *   clamps smoothly to the nearest edge page.
     */
    fun mapViewportToPage(
        vx: Float,
        vy: Float,
        visiblePages: List<PageViewportRect>,
        activePageHint: Int? = null,
        pressure: Float = 1f,
        tilt: Float = 0f,
        horizontalTolerancePx: Float = 24f
    ): MappedViewportPoint? {
        if (visiblePages.isEmpty()) return null
        val ordered = visiblePages.sortedBy { it.topPx }

        // 1. Exact vertical band containment (fast path — covers >99% of samples)
        val exactVertical = ordered.firstOrNull { it.containsY(vy) }
        if (exactVertical != null) {
            val insideHorizontal = exactVertical.containsWritableX(vx, horizontalTolerancePx)
            if (activePageHint == null && !insideHorizontal) {
                // Reject initial touch down far outside the horizontal page margin
                return null
            }
            return MappedViewportPoint(
                pageNumber = exactVertical.pageNumber,
                point = exactVertical.toNormalizedPoint(vx, vy, pressure, tilt),
                isInsideExactBounds = exactVertical.containsPoint(vx, vy)
            )
        }

        // 2. Seam gap between two consecutive visible pages
        for (i in 0 until ordered.lastIndex) {
            val upper = ordered[i]
            val lower = ordered[i + 1]
            if (vy > upper.bottomPx && vy < lower.topPx) {
                val midpoint = (upper.bottomPx + lower.topPx) * 0.5f
                val target = when (activePageHint) {
                    upper.pageNumber -> if (vy <= midpoint) upper else lower
                    lower.pageNumber -> if (vy >= midpoint) lower else upper
                    else -> if (abs(vy - upper.bottomPx) <= abs(vy - lower.topPx)) upper else lower
                }
                if (activePageHint == null && !target.containsWritableX(vx, horizontalTolerancePx)) return null
                return MappedViewportPoint(
                    pageNumber = target.pageNumber,
                    point = target.toNormalizedPoint(vx, vy, pressure, tilt),
                    isInsideExactBounds = false
                )
            }
        }

        // 3. Above topmost visible page or below bottommost visible page
        if (activePageHint == null) {
            // Do not start a brand-new stroke outside all visible pages
            return null
        }
        val boundaryPage = if (vy < ordered.first().topPx) ordered.first() else ordered.last()
        return MappedViewportPoint(
            pageNumber = boundaryPage.pageNumber,
            point = boundaryPage.toNormalizedPoint(vx, vy, pressure, tilt),
            isInsideExactBounds = false
        )
    }

    /**
     * Computes exact boundary exit and entry normalized points when a continuous stroke transitions
     * from [fromPage] (`prevViewportX`, `prevViewportY`) to [toPage] (`currViewportX`, `currViewportY`).
     *
     * Guarantees:
     * - Exit point lies strictly on [fromPage]'s boundary (`y = 1.0f` when moving downward, `y = 0.0f` upward).
     * - Entry point lies strictly on [toPage]'s boundary (`y = 0.0f` when moving downward, `y = 1.0f` upward).
     * - Horizontal `x`, `pressure`, `tiltX`, `tiltY`, and `timestampMs` are linearly interpolated at the
     *   exact geometric seam intersection so the stroke looks completely continuous across the page break.
     */
    fun computeBoundarySplit(
        fromPage: PageViewportRect,
        toPage: PageViewportRect,
        prevViewportX: Float,
        prevViewportY: Float,
        prevPoint: NormalizedStrokePoint,
        currViewportX: Float,
        currViewportY: Float,
        currPoint: NormalizedStrokePoint
    ): CrossPageTransitionSplit {
        val movingDown = toPage.pageNumber > fromPage.pageNumber || toPage.topPx >= fromPage.bottomPx
        val exitEdgeY = if (movingDown) fromPage.bottomPx else fromPage.topPx
        val entryEdgeY = if (movingDown) toPage.topPx else toPage.bottomPx
        val dy = currViewportY - prevViewportY

        val tExit = if (abs(dy) > 1e-4f) {
            ((exitEdgeY - prevViewportY) / dy).coerceIn(0f, 1f)
        } else {
            0.5f
        }
        val tEntry = if (abs(dy) > 1e-4f) {
            ((entryEdgeY - prevViewportY) / dy).coerceIn(0f, 1f)
        } else {
            0.5f
        }

        val exitVx = prevViewportX + (currViewportX - prevViewportX) * tExit
        val entryVx = prevViewportX + (currViewportX - prevViewportX) * tEntry

        val exitPressure = lerp(prevPoint.pressure, currPoint.pressure, tExit)
        val entryPressure = lerp(prevPoint.pressure, currPoint.pressure, tEntry)
        val exitTilt = lerp(prevPoint.tilt, currPoint.tilt, tExit)
        val entryTilt = lerp(prevPoint.tilt, currPoint.tilt, tEntry)

        val exitNorm = NormalizedStrokePoint(
            x = fromPage.inkX((exitVx - fromPage.leftPx) / fromPage.widthPx.coerceAtLeast(1f)),
            y = if (movingDown) 1f else 0f,
            pressure = exitPressure.coerceIn(0.15f, 1.6f),
            tilt = exitTilt.coerceIn(0f, 1f)
        )
        val entryNorm = NormalizedStrokePoint(
            x = toPage.inkX((entryVx - toPage.leftPx) / toPage.widthPx.coerceAtLeast(1f)),
            y = if (movingDown) 0f else 1f,
            pressure = entryPressure.coerceIn(0.15f, 1.6f),
            tilt = entryTilt.coerceIn(0f, 1f)
        )
        return CrossPageTransitionSplit(
            exitPageNumber = fromPage.pageNumber,
            exitPoint = exitNorm,
            entryPageNumber = toPage.pageNumber,
            entryPoint = entryNorm
        )
    }

    /**
     * Computes a gentle vertical auto-scroll step (in px) when an active stylus stroke reaches
     * the top or bottom edge strip of the viewport so writing can flow uninterrupted into the next page.
     */
    fun computeAutoEdgeScrollDeltaPx(
        vy: Float,
        viewportHeightPx: Float,
        edgeZonePx: Float,
        maxStepPx: Float = 18f
    ): Float {
        if (viewportHeightPx <= edgeZonePx * 2f || edgeZonePx <= 1f) return 0f
        return when {
            vy > viewportHeightPx - edgeZonePx -> {
                val depth = ((vy - (viewportHeightPx - edgeZonePx)) / edgeZonePx).coerceIn(0f, 1f)
                depth * maxStepPx
            }
            vy < edgeZonePx -> {
                val depth = ((edgeZonePx - vy) / edgeZonePx).coerceIn(0f, 1f)
                -depth * maxStepPx
            }
            else -> 0f
        }
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
