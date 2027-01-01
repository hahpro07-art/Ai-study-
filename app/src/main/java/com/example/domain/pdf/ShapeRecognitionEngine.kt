package com.example.domain.pdf

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Geometric shape kinds supported by [PdfAnnotationTool.SHAPE_TOOL] and Auto-Shape Recognition.
 */
enum class ShapeToolKind(val titleAr: String, val titleEn: String) {
    AUTO("تلقائي ذكي", "Auto Snap"),
    LINE("خط مستقيم", "Line"),
    ARROW("سهم", "Arrow"),
    DOUBLE_ARROW("سهم مزدوج", "Double Arrow"),
    RECTANGLE("مستطيل", "Rectangle"),
    ROUNDED_RECT("مستطيل ناعم", "Rounded Rect"),
    ELLIPSE("دائرة / بيضاوي", "Circle / Oval"),
    TRIANGLE("مثلث", "Triangle"),
    DIAMOND("معيّن", "Diamond"),
    HEXAGON("سداسي", "Hexagon"),
    STAR("نجمة", "Star"),
    CUBE("مكعب", "Cube"),
    CYLINDER("أسطوانة", "Cylinder"),
    CONE("مخروط", "Cone");

    companion object {
        fun fromRaw(raw: String?): ShapeToolKind =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: AUTO
    }
}

/**
 * Real-time stroke stabilization & weighted smoothing engine (inspired by Goodnotes & Samsung Notes).
 *
 * - At `stabilization = 0f`: raw 120Hz hardware input (zero smoothing).
 * - At `stabilization = 0.5f..1.0f`: applies exponential weighted moving average + Chaikin corner softening
 *   while preserving crisp start/end anchors and exact single-tap dots.
 */
object StrokeStabilizer {

    /**
     * Smooths an incoming live point against the previous point using exponential weighted smoothing.
     * `stabilization` in `[0f..1f]`.
     */
    fun smoothLivePoint(
        previous: NormalizedStrokePoint,
        incoming: NormalizedStrokePoint,
        stabilization: Float
    ): NormalizedStrokePoint {
        val s = stabilization.coerceIn(0f, 1f)
        if (s <= 0.02f) return incoming
        // Higher stabilization = lower alpha (more weight on previous trajectory, smoother line)
        val travel = hypot(incoming.x - previous.x, incoming.y - previous.y)
        val motion = ((travel - .002f) / .018f).coerceIn(0f, 1f)
        val alpha = (1f - s * .62f * (1f - motion * .72f)).coerceIn(.32f, 1f)
        return NormalizedStrokePoint(
            x = PdfInkWorkspace.clampX((previous.x + (incoming.x - previous.x) * alpha)),
            y = (previous.y + (incoming.y - previous.y) * alpha).coerceIn(0f, 1f),
            pressure = (previous.pressure + (incoming.pressure - previous.pressure) * 0.55f).coerceIn(0.15f, 1.6f),
            tilt = (previous.tilt + (incoming.tilt - previous.tilt) * 0.5f).coerceIn(0f, 1f)
        )
    }

    /**
     * Post-stroke lightweight Chaikin smoothing pass when `stabilization >= 0.25f`.
     * Never distorts single-tap dots (`points.size <= 2`).
     */
    fun stabilizeCompletedStroke(
        points: List<NormalizedStrokePoint>,
        stabilization: Float
    ): List<NormalizedStrokePoint> {
        val s = stabilization.coerceIn(0f, 1f)
        if (points.size < 4 || s < 0.22f) return points

        val weight = (s * 0.35f).coerceIn(0.08f, 0.32f)
        val out = ArrayList<NormalizedStrokePoint>(points.size)
        out.add(points.first())
        for (i in 1 until points.lastIndex) {
            val prev = points[i - 1]
            val curr = points[i]
            val next = points[i + 1]
            val avgX = (prev.x + next.x) * 0.5f
            val avgY = (prev.y + next.y) * 0.5f
            out.add(
                NormalizedStrokePoint(
                    x = PdfInkWorkspace.clampX((curr.x * (1f - weight) + avgX * weight)),
                    y = (curr.y * (1f - weight) + avgY * weight).coerceIn(0f, 1f),
                    pressure = curr.pressure,
                    tilt = curr.tilt
                )
            )
        }
        out.add(points.last())
        return out
    }
}

/**
 * Pure-Kotlin Geometric Shape Generator & Freehand-to-Shape Recognizer.
 *
 * Powers both:
 * 1. Explicit [PdfAnnotationTool.SHAPE_TOOL] (Line, Arrow, Rectangle, Circle/Ellipse, Triangle).
 * 2. Goodnotes/Apple-Notes-style **Auto-Shape Snap** (converts rough hand-drawn lines, arrows,
 *    rectangles, triangles, and circles/ellipses into crisp geometric vectors!).
 */
object ShapeRecognitionEngine {

    /**
     * Generates clean normalized points for a shape dragged from [start] to [end].
     */
    fun generateShapePoints(
        kind: ShapeToolKind,
        start: NormalizedStrokePoint,
        end: NormalizedStrokePoint,
        pageAspectRatio: Float = 0.707f
    ): List<NormalizedStrokePoint> {
        val sx = PdfInkWorkspace.clampX(start.x)
        val sy = start.y.coerceIn(0f, 1f)
        val ex = PdfInkWorkspace.clampX(end.x)
        val ey = end.y.coerceIn(0f, 1f)

        return when (kind) {
            ShapeToolKind.AUTO,
            ShapeToolKind.LINE -> buildStraightLine(sx, sy, ex, ey)
            ShapeToolKind.ARROW -> buildArrow(sx, sy, ex, ey, pageAspectRatio)
            ShapeToolKind.DOUBLE_ARROW -> buildDoubleArrow(sx, sy, ex, ey, pageAspectRatio)
            ShapeToolKind.RECTANGLE -> buildRectangle(
                min(sx, ex), min(sy, ey),
                max(sx, ex), max(sy, ey)
            )
            ShapeToolKind.ROUNDED_RECT -> buildRoundedRectangle(
                min(sx, ex), min(sy, ey),
                max(sx, ex), max(sy, ey),
                pageAspectRatio
            )
            ShapeToolKind.ELLIPSE -> buildEllipse(
                cx = (sx + ex) * 0.5f,
                cy = (sy + ey) * 0.5f,
                rx = abs(ex - sx) * 0.5f,
                ry = abs(ey - sy) * 0.5f
            )
            ShapeToolKind.TRIANGLE -> buildTriangle(
                min(sx, ex), min(sy, ey),
                max(sx, ex), max(sy, ey)
            )
            ShapeToolKind.DIAMOND -> buildDiamond(
                min(sx, ex), min(sy, ey),
                max(sx, ex), max(sy, ey)
            )
            ShapeToolKind.HEXAGON -> buildHexagon(
                cx = (sx + ex) * 0.5f,
                cy = (sy + ey) * 0.5f,
                rx = abs(ex - sx) * 0.5f,
                ry = abs(ey - sy) * 0.5f
            )
            ShapeToolKind.STAR -> buildStar(
                cx = (sx + ex) * 0.5f,
                cy = (sy + ey) * 0.5f,
                rx = abs(ex - sx) * 0.5f,
                ry = abs(ey - sy) * 0.5f
            )
            ShapeToolKind.CUBE -> buildCube(min(sx, ex), min(sy, ey), max(sx, ex), max(sy, ey))
            ShapeToolKind.CYLINDER -> buildCylinder(min(sx, ex), min(sy, ey), max(sx, ex), max(sy, ey), cone = false)
            ShapeToolKind.CONE -> buildCylinder(min(sx, ex), min(sy, ey), max(sx, ex), max(sy, ey), cone = true)
        }
    }

    /**
     * Attempts to recognize a rough freehand stroke as a clean geometric shape
     * (Straight Line, Circle/Ellipse, Rectangle, or Triangle).
     * Returns `null` if the stroke looks like normal handwriting / cursive text so text is NEVER mangled!
     */
    fun trySnapFreehandToShape(
        rawPoints: List<NormalizedStrokePoint>,
        pageAspectRatio: Float = 0.707f
    ): List<NormalizedStrokePoint>? {
        if (rawPoints.size < 2) return null

        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = 1f
        var maxY = 0f
        val aspect = pageAspectRatio.coerceIn(.3f, 3f)
        var pathLen = 0f
        for (i in rawPoints.indices) {
            val p = rawPoints[i]
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y
            if (p.y > maxY) maxY = p.y
            if (i > 0) {
                pathLen += hypot((p.x - rawPoints[i - 1].x) * aspect, p.y - rawPoints[i - 1].y)
            }
        }

        val boxW = maxX - minX
        val boxH = maxY - minY
        val diag = hypot(boxW * aspect, boxH)
        if (diag < 0.008f || pathLen < 0.012f) return null

        val first = rawPoints.first()
        val last = rawPoints.last()
        val startEndDist = hypot((last.x - first.x) * aspect, last.y - first.y)

        // 1. STRAIGHT LINE CHECK: path length closely matches direct endpoint distance
        if (startEndDist >= 0.035f && pathLen / startEndDist <= 1.14f) {
            val maxPerp = maxDistanceFromLine(rawPoints.map { it.copy(x = it.x * aspect) }, first.copy(x = first.x * aspect), last.copy(x = last.x * aspect))
            if (maxPerp <= startEndDist * 0.075f) {
                return buildStraightLine(first.x, first.y, last.x, last.y)
            }
        }

        if (rawPoints.size < 4) return null

        // A single-stroke arrow has a straight shaft followed by two short wings on opposite sides.
        fun length(p: NormalizedStrokePoint, q: NormalizedStrokePoint) = hypot((p.x-q.x)*aspect,p.y-q.y)
        val endIndex = rawPoints.indices.maxBy { length(first, rawPoints[it]) }
        val tip = rawPoints[endIndex]
        val shaft = length(first,tip)
        if (shaft > .055f && endIndex in 1..rawPoints.size-4 &&
            maxDistanceFromLine(rawPoints.subList(0,endIndex+1).map { it.copy(x = it.x * aspect) }, first.copy(x = first.x * aspect), tip.copy(x = tip.x * aspect)) < shaft*.07f) {
            val dx = (tip.x-first.x)*aspect/shaft
            val dy = (tip.y-first.y)/shaft
            var left = false
            var right = false
            var returned = false
            var valid = true
            for (i in endIndex+1..rawPoints.lastIndex) {
                val q = rawPoints[i]
                val x = (tip.x-q.x)*aspect/shaft
                val y = (tip.y-q.y)/shaft
                val back = x*dx + y*dy
                val side = x*dy - y*dx
                if (back !in -.035f.. .43f || abs(side) > .35f) { valid = false; break }
                if ((left || right) && hypot(x,y) < .07f) returned = true
                if (back > .075f && abs(side) > .05f) {
                    if (side > 0) left = true else right = true
                }
            }
            if (valid && left && right && returned) return buildArrow(first.x,first.y,tip.x,tip.y,aspect)
        }

        // 2. CLOSED SHAPE CHECK (Circle / Ellipse / Rectangle / Triangle)
        val isClosed = startEndDist <= diag * 0.35f && pathLen >= diag * 1.75f
        if (!isClosed || pathLen > 3.65f * diag || boxW < 0.003f || boxH < 0.0005f) return null

        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val rx = boxW * 0.5f
        val ry = boxH * 0.5f

        // Measure ellipse fit error: normalized radial distance from unit ellipse should hover near 1.0
        var radialErrSum = 0f
        for (p in rawPoints) {
            val nx = (p.x - cx) / rx
            val ny = (p.y - cy) / ry
            val r = hypot(nx, ny)
            radialErrSum += abs(r - 1f)
        }
        val avgEllipseErr = radialErrSum / rawPoints.size

        // Measure rectangle perimeter fit error: distance of each point to nearest bounding-box edge
        var rectErrSum = 0f
        for (p in rawPoints) {
            val dLeft = abs(p.x - minX) / boxW
            val dRight = abs(p.x - maxX) / boxW
            val dTop = abs(p.y - minY) / boxH
            val dBottom = abs(p.y - maxY) / boxH
            rectErrSum += min(min(dLeft, dRight), min(dTop, dBottom))
        }
        val avgRectErr = rectErrSum / rawPoints.size

        val areaFraction = abs(computePolygonArea(rawPoints)) / (boxW * boxH)
        if (areaFraction < .29f || areaFraction > 1.04f) return null
        // Fit a box in physical page coordinates, not independently normalized axes.
        // Four actual corner visits distinguish a box from a circle even with rounded handwriting.
        fitClosedBox(rawPoints, aspect, pathLen, startEndDist)?.let { return it }

        // Require meaningful enclosed area even when many samples lie near an edge.
        // Check circle/ellipse vs rectangle
        if (areaFraction in .65f.. .9f && avgEllipseErr < 0.13f && avgEllipseErr < avgRectErr * 1.15f) {
            // If nearly circular in physical page aspect ratio, snap to a true circle!
            val physicalW = boxW * pageAspectRatio
            val physicalH = boxH
            val ratio = if (physicalH > 0f) physicalW / physicalH else 1f
            return if (ratio in 0.80f..1.25f) {
                val avgPhysRadius = (physicalW + physicalH) * 0.25f
                buildEllipse(
                    cx = cx,
                    cy = cy,
                    rx = (avgPhysRadius / pageAspectRatio).coerceAtMost(0.48f),
                    ry = avgPhysRadius.coerceAtMost(0.48f)
                )
            } else {
                buildEllipse(cx, cy, rx, ry)
            }
        }

        if (areaFraction in .30f.. .61f) {
            // Estimate three corners in bounding-box space, preserving the drawn orientation.
            fun distance(a: NormalizedStrokePoint, b: NormalizedStrokePoint) =
                hypot((a.x - b.x) / boxW, (a.y - b.y) / boxH)
            val a = rawPoints.maxBy { distance(it, first) }
            val b = rawPoints.maxBy { distance(it, a) }
            fun cross(p: NormalizedStrokePoint, q: NormalizedStrokePoint, r: NormalizedStrokePoint) =
                abs((q.x-p.x)*(r.y-p.y) - (q.y-p.y)*(r.x-p.x)) / (boxW * boxH)
            val c = rawPoints.maxBy { cross(a, b, it) }
            val triangleArea = cross(a, b, c) * .5f
            if (triangleArea < .27f || abs(triangleArea - areaFraction) > .095f) return null
            val error = rawPoints.sumOf {
                minOf(cross(a,b,it), cross(b,c,it), cross(c,a,it)).toDouble()
            } / rawPoints.size
            if (error > .065) return null
            return listOf(a, b, c, a)
        }

        return null
    }


    private fun fitClosedBox(
        points: List<NormalizedStrokePoint>, aspect: Float, pathLength: Float, closure: Float
    ): List<NormalizedStrokePoint>? {
        data class Box(val angle: Float, val l: Float, val t: Float, val r: Float, val b: Float) {
            val area get() = (r - l) * (b - t)
        }
        // Minimum-area oriented bounding box. Search a bounded set of angles;
        // a rotated square should stay rotated instead of becoming a wide rectangle.
        val physical = points.map { it.x * aspect to it.y }
        var best: Box? = null
        for (degrees in 0 until 90 step 3) {
            val angle = (degrees * PI / 180).toFloat()
            val c = cos(angle)
            val sn = sin(angle)
            var l = Float.POSITIVE_INFINITY
            var t = Float.POSITIVE_INFINITY
            var r = Float.NEGATIVE_INFINITY
            var b = Float.NEGATIVE_INFINITY
            for ((x, y) in physical) {
                val u = x * c + y * sn
                val v = -x * sn + y * c
                l = min(l, u); r = max(r, u)
                t = min(t, v); b = max(b, v)
            }
            val box = Box(angle, l, t, r, b)
            if (best == null || box.area < best.area * .995f) best = box
        }
        val box = best ?: return null
        val w = box.r - box.l
        val h = box.b - box.t
        if (min(w, h) < .004f || box.area <= 0f) return null
        val perimeter = 2f * (w + h)
        if ((pathLength + closure) / perimeter !in .82f..1.22f) return null
        val area = abs(computePolygonArea(points)) * aspect / box.area
        if (area !in .72f..1.04f) return null
        val c = cos(box.angle)
        val sn = sin(box.angle)
        val cornerDistance = FloatArray(4) { Float.POSITIVE_INFINITY }
        var edgeError = 0f
        var traversed = 0f
        var previous: Pair<Float, Float>? = null
        for ((x, y) in physical) {
            val u = (x * c + y * sn - box.l) / w
            val v = (-x * sn + y * c - box.t) / h
            val ds = floatArrayOf(hypot(u, v), hypot(1f-u, v), hypot(1f-u, 1f-v), hypot(u, 1f-v))
            for (i in ds.indices) cornerDistance[i] = min(cornerDistance[i], ds[i])
            previous?.let { (pu, pv) ->
                val len = hypot((u-pu)*w, (v-pv)*h)
                val mu = (u+pu)*.5f
                val mv = (v+pv)*.5f
                edgeError += minOf(mu, 1f-mu, mv, 1f-mv).coerceAtLeast(0f) * len
                traversed += len
            }
            previous = u to v
        }
        if (cornerDistance.any { it > .23f } || traversed <= 0f || edgeError / traversed > .10f) return null
        // A near-square gets exactly equal physical sides; intentional rectangles keep their ratio.
        val side = (w+h)*.5f
        val square = w / h in .72f..1.39f
        val hw = (if (square) side else w)*.5f
        val hh = (if (square) side else h)*.5f
        val u0 = (box.l+box.r)*.5f
        val v0 = (box.t+box.b)*.5f
        val centerX = u0*c-v0*sn
        val centerY = u0*sn+v0*c
        // Preserve proportions at page and writable-margin boundaries by scaling uniformly.
        val extentX = abs(hw*c) + abs(hh*sn)
        val extentY = abs(hw*sn) + abs(hh*c)
        val scale = minOf(1f, (centerX + PdfInkWorkspace.SIDE*aspect)/extentX,
            ((1f+PdfInkWorkspace.SIDE)*aspect-centerX)/extentX, centerY/extentY, (1f-centerY)/extentY)
        if (scale < .5f) return null
        val corners = listOf(-hw to -hh, hw to -hh, hw to hh, -hw to hh, -hw to -hh).map { (u,v) ->
            NormalizedStrokePoint((centerX + (u*c-v*sn)*scale)/aspect,
                centerY + (u*sn+v*c)*scale, 1f)
        }
        return interpolatePolyline(corners, stepsPerEdge = 5)
    }

    // A connected wireframe route; repeated edges have identical coordinates, no stray diagonals.
    private fun buildCube(l: Float, t: Float, r: Float, b: Float): List<NormalizedStrokePoint> {
        val dx = (r - l) * .28f
        val dy = (b - t) * .28f
        val v = listOf(
            NormalizedStrokePoint(l, t + dy), NormalizedStrokePoint(r - dx, t + dy),
            NormalizedStrokePoint(r - dx, b), NormalizedStrokePoint(l, b),
            NormalizedStrokePoint(l + dx, t), NormalizedStrokePoint(r, t),
            NormalizedStrokePoint(r, b - dy), NormalizedStrokePoint(l + dx, b - dy)
        )
        return listOf(0,1,2,3,0,4,5,1,5,6,2,6,7,3,7,4,0).map { v[it] }
    }

    private fun buildCylinder(l: Float, t: Float, r: Float, b: Float, cone: Boolean): List<NormalizedStrokePoint> {
        val cx = (l + r) / 2f
        val rx = (r - l) / 2f
        val ry = (b - t) * .13f
        fun ellipse(cy: Float): List<NormalizedStrokePoint> = (0..40).map { i ->
            val a = PI * 2 * i / 40
            NormalizedStrokePoint((cx + rx * cos(a).toFloat()).coerceIn(l, r),
                (cy + ry * sin(a).toFloat()).coerceIn(t, b))
        }
        val bottom = ellipse(b - ry)
        return if (cone) {
            bottom + NormalizedStrokePoint(cx, t) + NormalizedStrokePoint(l, b - ry)
        } else {
            val top = ellipse(t + ry)
            top + bottom + NormalizedStrokePoint(r, t + ry) +
                top.take(21).drop(1) + NormalizedStrokePoint(l, b - ry)
        }
    }

    private fun buildStraightLine(
        sx: Float,
        sy: Float,
        ex: Float,
        ey: Float
    ): List<NormalizedStrokePoint> {
        val steps = 8
        return (0..steps).map { i ->
            val t = i.toFloat() / steps
            NormalizedStrokePoint(
                x = PdfInkWorkspace.clampX((sx + (ex - sx) * t)),
                y = (sy + (ey - sy) * t).coerceIn(0f, 1f),
                pressure = 1f
            )
        }
    }

    private fun buildArrow(
        sx: Float,
        sy: Float,
        ex: Float,
        ey: Float,
        aspectRatio: Float
    ): List<NormalizedStrokePoint> {
        val dx = (ex - sx) * aspectRatio
        val dy = ey - sy
        val len = hypot(dx, dy).coerceAtLeast(0.01f)
        val angle = atan2(dy, dx)
        val headLen = (len * 0.22f).coerceIn(0.018f, 0.055f)
        val spread = 0.52 // ~30 degrees

        val wing1X = PdfInkWorkspace.clampX((ex - (headLen * cos(angle - spread).toFloat()) / aspectRatio))
        val wing1Y = (ey - headLen * sin(angle - spread).toFloat()).coerceIn(0f, 1f)
        val wing2X = PdfInkWorkspace.clampX((ex - (headLen * cos(angle + spread).toFloat()) / aspectRatio))
        val wing2Y = (ey - headLen * sin(angle + spread).toFloat()).coerceIn(0f, 1f)

        val out = ArrayList<NormalizedStrokePoint>(14)
        out.addAll(buildStraightLine(sx, sy, ex, ey))
        out.add(NormalizedStrokePoint(wing1X, wing1Y, 1f))
        out.add(NormalizedStrokePoint(ex, ey, 1f))
        out.add(NormalizedStrokePoint(wing2X, wing2Y, 1f))
        return out
    }

    private fun buildRectangle(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float
    ): List<NormalizedStrokePoint> {
        val corners = listOf(
            NormalizedStrokePoint(left, top, 1f),
            NormalizedStrokePoint(right, top, 1f),
            NormalizedStrokePoint(right, bottom, 1f),
            NormalizedStrokePoint(left, bottom, 1f),
            NormalizedStrokePoint(left, top, 1f)
        )
        return interpolatePolyline(corners, stepsPerEdge = 5)
    }

    private fun buildTriangle(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float
    ): List<NormalizedStrokePoint> {
        val midX = (left + right) * 0.5f
        val corners = listOf(
            NormalizedStrokePoint(midX, top, 1f),
            NormalizedStrokePoint(right, bottom, 1f),
            NormalizedStrokePoint(left, bottom, 1f),
            NormalizedStrokePoint(midX, top, 1f)
        )
        return interpolatePolyline(corners, stepsPerEdge = 6)
    }

    private fun buildDoubleArrow(
        sx: Float,
        sy: Float,
        ex: Float,
        ey: Float,
        aspectRatio: Float
    ): List<NormalizedStrokePoint> {
        val dx = (ex - sx) * aspectRatio
        val dy = ey - sy
        val len = hypot(dx, dy).coerceAtLeast(0.01f)
        val angle = atan2(dy, dx)
        val headLen = (len * 0.2f).coerceIn(0.016f, 0.05f)
        val spread = 0.52

        val startW1X = PdfInkWorkspace.clampX((sx + (headLen * cos(angle - spread).toFloat()) / aspectRatio))
        val startW1Y = (sy + headLen * sin(angle - spread).toFloat()).coerceIn(0f, 1f)
        val startW2X = PdfInkWorkspace.clampX((sx + (headLen * cos(angle + spread).toFloat()) / aspectRatio))
        val startW2Y = (sy + headLen * sin(angle + spread).toFloat()).coerceIn(0f, 1f)

        val endW1X = PdfInkWorkspace.clampX((ex - (headLen * cos(angle - spread).toFloat()) / aspectRatio))
        val endW1Y = (ey - headLen * sin(angle - spread).toFloat()).coerceIn(0f, 1f)
        val endW2X = PdfInkWorkspace.clampX((ex - (headLen * cos(angle + spread).toFloat()) / aspectRatio))
        val endW2Y = (ey - headLen * sin(angle + spread).toFloat()).coerceIn(0f, 1f)

        val out = ArrayList<NormalizedStrokePoint>(20)
        out.add(NormalizedStrokePoint(startW1X, startW1Y, 1f))
        out.add(NormalizedStrokePoint(sx, sy, 1f))
        out.add(NormalizedStrokePoint(startW2X, startW2Y, 1f))
        out.add(NormalizedStrokePoint(sx, sy, 1f))
        out.addAll(buildStraightLine(sx, sy, ex, ey))
        out.add(NormalizedStrokePoint(endW1X, endW1Y, 1f))
        out.add(NormalizedStrokePoint(ex, ey, 1f))
        out.add(NormalizedStrokePoint(endW2X, endW2Y, 1f))
        return out
    }

    private fun buildRoundedRectangle(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        aspectRatio: Float
    ): List<NormalizedStrokePoint> {
        val w = (right - left).coerceAtLeast(0.01f)
        val h = (bottom - top).coerceAtLeast(0.01f)
        val physR = min(w * aspectRatio, h) * 0.22f
        val rx = (physR / aspectRatio).coerceAtMost(w * 0.4f)
        val ry = physR.coerceAtMost(h * 0.4f)
        val arcSteps = 5
        val out = ArrayList<NormalizedStrokePoint>(arcSteps * 4 + 8)

        fun addArc(cx: Float, cy: Float, startAngle: Double, endAngle: Double) {
            for (i in 0..arcSteps) {
                val theta = startAngle + (endAngle - startAngle) * (i.toDouble() / arcSteps)
                out.add(
                    NormalizedStrokePoint(
                        x = PdfInkWorkspace.clampX((cx + rx * cos(theta).toFloat())),
                        y = (cy + ry * sin(theta).toFloat()).coerceIn(0f, 1f),
                        pressure = 1f
                    )
                )
            }
        }
        addArc(right - rx, top + ry, -PI / 2.0, 0.0)
        addArc(right - rx, bottom - ry, 0.0, PI / 2.0)
        addArc(left + rx, bottom - ry, PI / 2.0, PI)
        addArc(left + rx, top + ry, PI, 1.5 * PI)
        out.add(out.first())
        return out
    }

    private fun buildDiamond(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float
    ): List<NormalizedStrokePoint> {
        val midX = (left + right) * 0.5f
        val midY = (top + bottom) * 0.5f
        val corners = listOf(
            NormalizedStrokePoint(midX, top, 1f),
            NormalizedStrokePoint(right, midY, 1f),
            NormalizedStrokePoint(midX, bottom, 1f),
            NormalizedStrokePoint(left, midY, 1f),
            NormalizedStrokePoint(midX, top, 1f)
        )
        return interpolatePolyline(corners, stepsPerEdge = 5)
    }

    private fun buildHexagon(
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float
    ): List<NormalizedStrokePoint> {
        val corners = (0..6).map { i ->
            val theta = (2.0 * PI * i) / 6.0 - PI / 2.0
            NormalizedStrokePoint(
                x = PdfInkWorkspace.clampX((cx + rx * cos(theta).toFloat())),
                y = (cy + ry * sin(theta).toFloat()).coerceIn(0f, 1f),
                pressure = 1f
            )
        }
        return interpolatePolyline(corners, stepsPerEdge = 4)
    }

    private fun buildStar(
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float
    ): List<NormalizedStrokePoint> {
        val innerRatio = 0.44f
        val corners = (0..10).map { i ->
            val theta = (PI * i) / 5.0 - PI / 2.0
            val scale = if (i % 2 == 0) 1f else innerRatio
            NormalizedStrokePoint(
                x = PdfInkWorkspace.clampX((cx + rx * scale * cos(theta).toFloat())),
                y = (cy + ry * scale * sin(theta).toFloat()).coerceIn(0f, 1f),
                pressure = 1f
            )
        }
        return interpolatePolyline(corners, stepsPerEdge = 3)
    }

    private fun buildEllipse(
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        segments: Int = 44
    ): List<NormalizedStrokePoint> {
        val out = ArrayList<NormalizedStrokePoint>(segments + 1)
        for (i in 0..segments) {
            val theta = (2.0 * PI * i) / segments
            val px = PdfInkWorkspace.clampX((cx + rx * cos(theta).toFloat()))
            val py = (cy + ry * sin(theta).toFloat()).coerceIn(0f, 1f)
            out.add(NormalizedStrokePoint(px, py, 1f))
        }
        return out
    }

    private fun interpolatePolyline(
        vertices: List<NormalizedStrokePoint>,
        stepsPerEdge: Int
    ): List<NormalizedStrokePoint> {
        val out = ArrayList<NormalizedStrokePoint>(vertices.size * stepsPerEdge)
        for (i in 0 until vertices.lastIndex) {
            val a = vertices[i]
            val b = vertices[i + 1]
            for (s in 0 until stepsPerEdge) {
                val t = s.toFloat() / stepsPerEdge
                out.add(
                    NormalizedStrokePoint(
                        x = PdfInkWorkspace.clampX((a.x + (b.x - a.x) * t)),
                        y = (a.y + (b.y - a.y) * t).coerceIn(0f, 1f),
                        pressure = 1f
                    )
                )
            }
        }
        out.add(vertices.last())
        return out
    }

    private fun maxDistanceFromLine(
        points: List<NormalizedStrokePoint>,
        a: NormalizedStrokePoint,
        b: NormalizedStrokePoint
    ): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = hypot(dx, dy).coerceAtLeast(1e-6f)
        var maxDist = 0f
        for (p in points) {
            val cross = abs((p.x - a.x) * dy - (p.y - a.y) * dx) / len
            if (cross > maxDist) maxDist = cross
        }
        return maxDist
    }

    private fun computePolygonArea(points: List<NormalizedStrokePoint>): Float {
        if (points.size < 3) return 0f
        var sum = 0f
        for (i in points.indices) {
            val a = points[i]
            val b = points[(i + 1) % points.size]
            sum += (a.x * b.y - b.x * a.y)
        }
        return sum * 0.5f
    }
}
