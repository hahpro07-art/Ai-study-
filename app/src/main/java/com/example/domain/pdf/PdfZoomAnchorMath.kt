package com.example.domain.pdf

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Snapshot of a visible PDF page item inside a continuous vertical `LazyColumn`.
 * Pure Kotlin (no Compose runtime dependency) so multi-page zoom anchoring is 100% unit-testable.
 */
data class VisiblePageSnapshot(
    val index: Int,
    val offsetPx: Int,
    val sizePx: Int
)

/**
 * Captures the exact page & normalized vertical point directly underneath the user's pinch centroid
 * when a multi-touch zoom gesture begins.
 *
 * Locking this anchor for the duration of the pinch guarantees:
 * 1. Zooming on Page 1 -> scrolling to Page 5 -> zooming in MORE on Page 5 ALWAYS keeps Page 5
 *    pinned under the fingers (mathematically impossible to jump back to Page 1!).
 * 2. Zero accumulated floating-point drift across 60–120Hz pinch frames.
 */
data class PdfZoomPinchAnchor(
    val pageIndex: Int,
    val pointFractionY: Float,
    val pageHeightAt1xPx: Float,
    val prevPageHeightAt1xPx: Float,
    val startZoom: Float
)

data class AnchoredScrollPosition(
    val firstVisibleItemIndex: Int,
    val firstVisibleItemScrollOffset: Int
)

object PdfZoomAnchorMath {

    /**
     * Returns the 1-based page number that dominates the vertical center of the viewport.
     * Prevents reporting Page N-1 when only a tiny bottom sliver of Page N-1 is peeking at the top
     * while 90% of the screen is showing Page N.
     */
    fun findDominantVisiblePage(
        visibleItems: List<VisiblePageSnapshot>,
        viewportHeightPx: Float
    ): Int {
        if (visibleItems.isEmpty()) return 1
        val centerY = viewportHeightPx * 0.5f
        val containingCenter = visibleItems.firstOrNull { item ->
            centerY >= item.offsetPx.toFloat() && centerY <= (item.offsetPx + item.sizePx).toFloat()
        }
        if (containingCenter != null) {
            return containingCenter.index + 1
        }
        val bestOverlap = visibleItems.maxByOrNull { item ->
            val top = item.offsetPx.toFloat().coerceAtLeast(0f)
            val bottom = (item.offsetPx + item.sizePx).toFloat().coerceAtMost(viewportHeightPx.coerceAtLeast(1f))
            (bottom - top).coerceAtLeast(0f)
        }
        return (bestOverlap?.index ?: visibleItems.first().index) + 1
    }

    /**
     * Captures the exact page and normalized point inside that page directly under [centroidY]
     * at the start of a pinch gesture or double-tap zoom.
     */
    fun captureAnchor(
        visibleItems: List<VisiblePageSnapshot>,
        centroidY: Float,
        currentZoom: Float
    ): PdfZoomPinchAnchor? {
        if (visibleItems.isEmpty()) return null
        val safeZoom = currentZoom.coerceAtLeast(0.5f)
        val focalItem = visibleItems.firstOrNull { item ->
            centroidY >= item.offsetPx.toFloat() && centroidY <= (item.offsetPx + item.sizePx).toFloat()
        } ?: visibleItems.minByOrNull { item ->
            val itemCenter = item.offsetPx + item.sizePx * 0.5f
            abs(centroidY - itemCenter)
        } ?: return null

        val itemSize = focalItem.sizePx.toFloat().coerceAtLeast(1f)
        val pointInsideItemPx = (centroidY - focalItem.offsetPx.toFloat()).coerceIn(0f, itemSize)
        val fractionY = (pointInsideItemPx / itemSize).coerceIn(0f, 1f)

        val prevItem = visibleItems.firstOrNull { it.index == focalItem.index - 1 }
        val prevHeightAt1x = (prevItem?.sizePx?.toFloat() ?: itemSize) / safeZoom

        return PdfZoomPinchAnchor(
            pageIndex = focalItem.index,
            pointFractionY = fractionY,
            pageHeightAt1xPx = itemSize / safeZoom,
            prevPageHeightAt1xPx = prevHeightAt1x,
            startZoom = safeZoom
        )
    }

    /**
     * Computes the exact `(firstVisibleItemIndex, firstVisibleItemScrollOffset)` needed so that
     * the locked [anchor] point on `anchor.pageIndex` lands at [targetViewportY] after zooming to [newZoom].
     */
    fun computeAnchoredScrollPosition(
        anchor: PdfZoomPinchAnchor,
        newZoom: Float,
        targetViewportY: Float,
        itemSpacingPx: Float = 4f
    ): AnchoredScrollPosition {
        val safeZoom = newZoom.coerceAtLeast(1f)
        val newPageHeight = (anchor.pageHeightAt1xPx * safeZoom).coerceAtLeast(1f)
        val pointInsideNewPagePx = anchor.pointFractionY * newPageHeight

        // Where the top edge of `anchor.pageIndex` must be in viewport coordinates
        // so that `pointInsideNewPagePx` sits exactly at `targetViewportY`:
        val desiredAnchorTopPx = targetViewportY - pointInsideNewPagePx

        if (desiredAnchorTopPx <= 0f) {
            // Top of anchor page is at or above the viewport top -> anchor page IS firstVisibleItem!
            val scrollOffset = (-desiredAnchorTopPx).roundToInt()
                .coerceIn(0, (newPageHeight - 1f).roundToInt().coerceAtLeast(0))
            return AnchoredScrollPosition(
                firstVisibleItemIndex = anchor.pageIndex,
                firstVisibleItemScrollOffset = scrollOffset
            )
        }

        // Top of anchor page is below the viewport top (previous page is partially visible above it).
        if (anchor.pageIndex <= 0) {
            return AnchoredScrollPosition(
                firstVisibleItemIndex = 0,
                firstVisibleItemScrollOffset = 0
            )
        }

        val prevNewHeight = (anchor.prevPageHeightAt1xPx * safeZoom).coerceAtLeast(1f)
        val prevSpanWithGap = prevNewHeight + itemSpacingPx.coerceAtLeast(0f)
        return if (desiredAnchorTopPx < prevSpanWithGap) {
            val prevOffset = (prevSpanWithGap - desiredAnchorTopPx).roundToInt().coerceAtLeast(0)
            AnchoredScrollPosition(
                firstVisibleItemIndex = anchor.pageIndex - 1,
                firstVisibleItemScrollOffset = prevOffset
            )
        } else {
            // Even more space above -> step back cleanly without jumping to page 0
            val stepsBack = ((desiredAnchorTopPx / prevSpanWithGap).toInt()).coerceAtMost(anchor.pageIndex)
            val targetIdx = (anchor.pageIndex - stepsBack).coerceAtLeast(0)
            val remainder = desiredAnchorTopPx - stepsBack * prevSpanWithGap
            val offset = (prevSpanWithGap - remainder).roundToInt().coerceAtLeast(0)
            AnchoredScrollPosition(
                firstVisibleItemIndex = targetIdx,
                firstVisibleItemScrollOffset = if (targetIdx == 0 && remainder >= prevSpanWithGap) 0 else offset
            )
        }
    }
}
