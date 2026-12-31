package com.example.domain.pdf

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.hypot
import kotlin.math.PI

/** Geometry is in viewport pixels. Persisted strokes remain in normalized document coordinates. */
internal data class RulerSegment(val ax: Float, val ay: Float, val bx: Float, val by: Float) {
    val length: Float get() = hypot(bx - ax, by - ay)
    fun nearest(x: Float, y: Float): Pair<Float, Float> {
        val dx = bx - ax; val dy = by - ay
        val denominator = (dx * dx + dy * dy).coerceAtLeast(1f)
        val t = (((x - ax) * dx + (y - ay) * dy) / denominator).coerceIn(0f, 1f)
        return ax + dx * t to ay + dy * t
    }
    /** Real document centimetres, not a measurement of physical screen size. */
    fun documentCentimeters(page: PageViewportRect, widthPt: Int, heightPt: Int): Float? {
        if (!page.containsPoint(ax, ay) || !page.containsPoint(bx, by)) return null
        val dxPt = (bx - ax) / page.widthPx.coerceAtLeast(1f) * widthPt
        val dyPt = (by - ay) / page.heightPx.coerceAtLeast(1f) * heightPt
        return hypot(dxPt, dyPt) * 2.54f / 72f
    }
    fun snap(point: NormalizedStrokePoint, page: PageViewportRect, tolerancePx: Float? = null): NormalizedStrokePoint? {
        val x = page.leftPx + point.x * page.widthPx
        val y = page.topPx + point.y * page.heightPx
        val (px, py) = nearest(x, y)
        if (tolerancePx != null && hypot(x - px, y - py) > tolerancePx) return null
        if (!page.containsPoint(px, py)) return null
        return page.toNormalizedPoint(px, py, point.pressure, point.tilt)
    }
}

internal fun rulerSegment(w: Float, h: Float, centerX: Float, centerY: Float, degrees: Float, fraction: Float): RulerSegment {
    val theta = degrees * PI / 180.0
    val half = (minOf(w, h) * fraction.coerceIn(.25f, .9f)) / 2f
    val dx = cos(theta).toFloat() * half
    val dy = sin(theta).toFloat() * half
    val cx = (centerX.coerceIn(0f, 1f) * w).coerceIn(kotlin.math.abs(dx).coerceAtMost(w / 2), (w - kotlin.math.abs(dx)).coerceAtLeast(w / 2))
    val cy = (centerY.coerceIn(0f, 1f) * h).coerceIn(kotlin.math.abs(dy).coerceAtMost(h / 2), (h - kotlin.math.abs(dy)).coerceAtLeast(h / 2))
    return RulerSegment(cx - dx, cy - dy, cx + dx, cy + dy)
}
