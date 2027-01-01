package com.example.domain.pdf

import kotlin.math.hypot

/** Short, bounded, display-only tip prediction; never part of stored or exported strokes. */
internal object InkMotionPrediction {
    fun tip(points: List<NormalizedStrokePoint>): NormalizedStrokePoint? {
        if (points.size < 3) return null
        val a = points[points.lastIndex - 2]
        val b = points[points.lastIndex - 1]
        val c = points.last()
        val dx = c.x - b.x; val dy = c.y - b.y
        val px = b.x - a.x; val py = b.y - a.y
        val speed = hypot(dx, dy)
        val previous = hypot(px, py)
        if (speed < .0018f || previous < .001f) return null
        // Avoid overshooting sharp corners, reversal or sudden stopping.
        if ((dx * px + dy * py) / (speed * previous) < .78f || speed < previous * .38f) return null
        val distance = (speed * .52f).coerceAtMost(.008f)
        return c.copy(x = PdfInkWorkspace.clampX((c.x + dx / speed * distance)),
            y = (c.y + dy / speed * distance).coerceIn(0f, 1f))
    }
}
