package com.example.domain.pdf

import android.graphics.Path as AndroidPath
import androidx.compose.ui.graphics.Path as ComposePath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * User-selectable real-time handwriting smoothing & stabilization presets.
 * Changes apply live to both active strokes and rendered document ink without modifying
 * stored raw coordinates.
 */
enum class InkSmoothingLevel(
    val titleAr: String,
    val titleEn: String,
    val streamline: Float,
    val smoothing: Float,
    val thinning: Float
) {
    OFF(
        titleAr = "إيقاف",
        titleEn = "Off",
        streamline = 0.0f,
        smoothing = 0.20f,
        thinning = 0.35f
    ),
    LOW(
        titleAr = "منخفض",
        titleEn = "Low",
        streamline = 0.25f,
        smoothing = 0.40f,
        thinning = 0.35f
    ),
    MEDIUM(
        titleAr = "متوسط",
        titleEn = "Medium",
        streamline = 0.45f,
        smoothing = 0.55f,
        thinning = 0.40f
    ),
    HIGH(
        titleAr = "عالٍ",
        titleEn = "High",
        streamline = 0.65f,
        smoothing = 0.70f,
        thinning = 0.45f
    );

    companion object {
        fun fromKey(raw: String?, fallback: InkSmoothingLevel = MEDIUM): InkSmoothingLevel {
            if (raw.isNullOrBlank()) return fallback
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: fallback
        }
    }
}

/**
 * Pure-Kotlin 2D outline vertex produced by [FreehandInkEngine].
 */
data class OutlineVertex(
    val x: Float,
    val y: Float
)

/**
 * Configuration for generating a variable-width freehand ink polygon outline.
 */
data class FreehandStrokeOptions(
    val size: Float = 8f,
    val thinning: Float = 0.45f,
    val smoothing: Float = 0.55f,
    val streamline: Float = 0.45f,
    val simulatePressure: Boolean = true,
    val taperStart: Float = 0f,
    val taperEnd: Float = 0f,
    val capStart: Boolean = true,
    val capEnd: Boolean = true,
    val isComplete: Boolean = true
)

/**
 * Native Kotlin port of the `perfect-freehand` variable-width ribbon outline algorithm,
 * tailored for 120Hz tablet styluses (Huawei M-Pencil, Samsung S Pen) and touch handwriting.
 *
 * Key properties:
 * 1. **Streamline & Smoothing**: Eliminates hand tremor and jagged chords on fast diagonals,
 *    small Arabic loops, and tight circles while keeping crisp corner fidelity.
 * 2. **True Pressure + Velocity Dynamics**: Honors real hardware stylus pressure when present,
 *    and gracefully simulates organic nib pressure from stroke velocity for finger/flat-pressure input.
 * 3. **Natural Start & End Tapering**: Smooth cubic-eased nib entry and lift-off taper for
 *    Fountain Pen and Brush Pen strokes, plus crisp semicircular end caps when untapered.
 * 4. **Sharp-Corner Rounding**: Prevents ribbon pinch/folding when turning sharply (`dot < 0`).
 * 5. **Unified Cross-Surface Rendering**: Produces identical vector polygons for live Jetpack Compose
 *    `DrawScope`, offscreen `PageBakedInkCache`, and high-DPI PDF export (`PdfAnnotationRepository`).
 */
object FreehandInkEngine {

    private const val RATE_OF_PRESSURE_CHANGE = 0.275f
    private const val FIXED_PI = (PI + 0.0001).toFloat()

    internal data class ProcessedStrokePoint(
        val x: Float,
        val y: Float,
        val pressure: Float,
        val distance: Float,
        val vx: Float,
        val vy: Float,
        val runningLength: Float
    )

    /**
     * Resolves tool-aware [FreehandStrokeOptions] combining the pen nib character with the
     * user's live [InkSmoothingLevel] and pressure/tilt state.
     */
    fun optionsForTool(
        tool: PdfAnnotationTool,
        baseWidthPx: Float,
        pressureSensitive: Boolean,
        smoothingLevel: InkSmoothingLevel,
        hasRealHardwarePressure: Boolean,
        avgTilt: Float = 0f,
        isComplete: Boolean = true
    ): FreehandStrokeOptions {
        val safeSize = baseWidthPx.coerceIn(1.6f, 76f)
        val simulatePressure = pressureSensitive && !hasRealHardwarePressure

        return when (tool) {
            PdfAnnotationTool.FOUNTAIN_PEN -> FreehandStrokeOptions(
                size = safeSize * 1.24f,
                thinning = if (pressureSensitive) (smoothingLevel.thinning + 0.18f).coerceIn(0.25f, 0.72f) else 0.18f,
                smoothing = smoothingLevel.smoothing,
                streamline = smoothingLevel.streamline,
                simulatePressure = simulatePressure,
                taperStart = (safeSize * 1.6f).coerceIn(4f, 22f),
                taperEnd = (safeSize * 2.6f).coerceIn(6f, 30f),
                capStart = true,
                capEnd = true,
                isComplete = isComplete
            )

            PdfAnnotationTool.BRUSH_PEN -> {
                val tiltScale = 1f + avgTilt.coerceIn(0f, 1f) * 0.65f
                FreehandStrokeOptions(
                    size = (safeSize * 1.48f * tiltScale).coerceIn(2.0f, 78f),
                    thinning = if (pressureSensitive) (smoothingLevel.thinning + 0.28f).coerceIn(0.35f, 0.82f) else 0.30f,
                    smoothing = (smoothingLevel.smoothing + 0.08f).coerceIn(0.2f, 0.85f),
                    streamline = (smoothingLevel.streamline + 0.05f).coerceIn(0f, 0.78f),
                    simulatePressure = simulatePressure,
                    taperStart = (safeSize * 2.2f).coerceIn(6f, 34f),
                    taperEnd = (safeSize * 3.3f).coerceIn(8f, 44f),
                    capStart = true,
                    capEnd = true,
                    isComplete = isComplete
                )
            }

            PdfAnnotationTool.STANDARD_PEN -> FreehandStrokeOptions(
                size = safeSize * 1.03f,
                thinning = if (pressureSensitive) (smoothingLevel.thinning * 0.82f).coerceIn(0.18f, 0.52f) else 0.08f,
                smoothing = smoothingLevel.smoothing,
                streamline = smoothingLevel.streamline,
                simulatePressure = simulatePressure,
                taperStart = (safeSize * 0.7f).coerceIn(0f, 10f),
                taperEnd = (safeSize * 1.3f).coerceIn(2f, 18f),
                capStart = true,
                capEnd = true,
                isComplete = isComplete
            )

            PdfAnnotationTool.BALLPOINT_PEN -> FreehandStrokeOptions(
                size = (safeSize * 0.88f).coerceIn(1.3f, 46f),
                thinning = if (pressureSensitive) 0.16f else 0.05f,
                smoothing = smoothingLevel.smoothing,
                streamline = smoothingLevel.streamline,
                simulatePressure = simulatePressure,
                taperStart = 0f,
                taperEnd = (safeSize * 0.8f).coerceIn(0f, 12f),
                capStart = true,
                capEnd = true,
                isComplete = isComplete
            )

            PdfAnnotationTool.TECHNICAL_PEN -> FreehandStrokeOptions(
                size = safeSize * .90f,
                thinning = 0.0f,
                smoothing = smoothingLevel.smoothing,
                streamline = smoothingLevel.streamline,
                simulatePressure = false,
                taperStart = 0f,
                taperEnd = 0f,
                capStart = true,
                capEnd = true,
                isComplete = isComplete
            )

            PdfAnnotationTool.PENCIL -> {
                val tiltScale = 1f + avgTilt.coerceIn(0f, 1f) * 0.55f
                FreehandStrokeOptions(
                    size = (safeSize * 1.05f * tiltScale).coerceIn(1.5f, 52f),
                    thinning = if (pressureSensitive) 0.24f else 0.08f,
                    smoothing = (smoothingLevel.smoothing * 0.75f).coerceIn(0.15f, 0.65f),
                    streamline = (smoothingLevel.streamline * 0.75f).coerceIn(0f, 0.55f),
                    simulatePressure = simulatePressure,
                    taperStart = 0f,
                    taperEnd = (safeSize * 0.9f).coerceIn(0f, 14f),
                    capStart = true,
                    capEnd = true,
                    isComplete = isComplete
                )
            }

            else -> FreehandStrokeOptions(
                size = safeSize,
                thinning = 0f,
                smoothing = smoothingLevel.smoothing,
                streamline = smoothingLevel.streamline,
                simulatePressure = false,
                taperStart = 0f,
                taperEnd = 0f,
                capStart = true,
                capEnd = true,
                isComplete = isComplete
            )
        }
    }

    /**
     * Checks whether raw stroke points contain genuine varying hardware stylus pressure
     * (versus uniform default `1.0f` from finger touch).
     */
    fun hasRealPressureVariation(points: List<NormalizedStrokePoint>): Boolean {
        if (points.size < 2) return false
        var minP = Float.MAX_VALUE
        var maxP = -Float.MAX_VALUE
        for (i in points.indices) {
            val p = points[i].pressure
            if (p < minP) minP = p
            if (p > maxP) maxP = p
            if (maxP - minP > 0.04f) return true
        }
        return minP < 0.92f
    }

    /**
     * Generates a closed smooth polygon outline from normalized page points `[0..1]`.
     */
    fun getStrokeOutline(
        points: List<NormalizedStrokePoint>,
        canvasW: Float,
        canvasH: Float,
        options: FreehandStrokeOptions
    ): List<OutlineVertex> {
        if (points.isEmpty() || canvasW <= 0f || canvasH <= 0f) return emptyList()
        val strokePoints = getStrokePoints(points, canvasW, canvasH, options)
        return getStrokeOutlinePoints(strokePoints, options)
    }

    /**
     * Step 1 of `perfect-freehand`: Streamline EMA filtering, deduplication, tangent vectors,
     * and cumulative running length computation in pixel coordinates.
     */
    internal fun getStrokePoints(
        rawPoints: List<NormalizedStrokePoint>,
        canvasW: Float,
        canvasH: Float,
        options: FreehandStrokeOptions
    ): List<ProcessedStrokePoint> {
        if (rawPoints.isEmpty()) return emptyList()

        val t = 0.15f + (1f - options.streamline.coerceIn(0f, 0.95f)) * 0.85f
        val size = options.size.coerceAtLeast(1f)

        // Convert normalized input to pixel coordinates and map pressure cleanly into [0..1] range
        val ptsX = FloatArray(rawPoints.size + 2)
        val ptsY = FloatArray(rawPoints.size + 2)
        val ptsP = FloatArray(rawPoints.size + 2)
        var count = 0

        for (i in rawPoints.indices) {
            val p = rawPoints[i]
            ptsX[count] = p.x * canvasW
            ptsY[count] = p.y * canvasH
            // App stores pressure in ~[0.15..1.6]; map to [0.08..1.0] for perfect-freehand thinning math
            ptsP[count] = (p.pressure / 1.35f).coerceIn(0.08f, 1.0f)
            count++
        }

        // Single dot -> synthesize a tiny 2-point micro-segment so circle cap logic emits a crisp dot
        if (count == 1) {
            ptsX[1] = ptsX[0] + 0.01f
            ptsY[1] = ptsY[0] + 0.01f
            ptsP[1] = ptsP[0]
            count = 2
        } else if (count == 2) {
            // Interpolate midpoints on 2-point strokes for natural tapering
            val ax = ptsX[0]
            val ay = ptsY[0]
            val ap = ptsP[0]
            val bx = ptsX[1]
            val by = ptsY[1]
            val bp = ptsP[1]
            val out = ArrayList<ProcessedStrokePoint>(5)
            var running = 0f
            var prevX = ax
            var prevY = ay
            val dx = bx - ax
            val dy = by - ay
            val totalD = hypot(dx, dy).coerceAtLeast(0.0001f)
            val ux = dx / totalD
            val uy = dy / totalD
            out.add(ProcessedStrokePoint(ax, ay, ap, 0f, ux, uy, 0f))
            for (step in 1..3) {
                val frac = step * 0.25f
                val nx = ax + dx * frac
                val ny = ay + dy * frac
                val np = ap + (bp - ap) * frac
                val segD = hypot(nx - prevX, ny - prevY)
                running += segD
                out.add(ProcessedStrokePoint(nx, ny, np, segD, ux, uy, running))
                prevX = nx
                prevY = ny
            }
            val endD = hypot(bx - prevX, by - prevY)
            running += endD
            out.add(ProcessedStrokePoint(bx, by, bp, endD, ux, uy, running))
            return out
        }

        val strokePoints = ArrayList<ProcessedStrokePoint>(count + 1)
        var prevX = ptsX[0]
        var prevY = ptsY[0]
        var prevRunning = 0f
        var prevVx = 1f
        var prevVy = 0f

        strokePoints.add(
            ProcessedStrokePoint(
                x = prevX,
                y = prevY,
                pressure = if (options.simulatePressure) 0.5f else ptsP[0],
                distance = 0f,
                vx = 1f,
                vy = 0f,
                runningLength = 0f
            )
        )

        var hasReachedMinimumLength = false
        val maxIdx = count - 1

        for (i in 1..maxIdx) {
            val isLast = i == maxIdx
            val nextX: Float
            val nextY: Float
            if (options.isComplete && isLast) {
                nextX = ptsX[i]
                nextY = ptsY[i]
            } else {
                nextX = prevX + (ptsX[i] - prevX) * t
                nextY = prevY + (ptsY[i] - prevY) * t
            }

            if (abs(nextX - prevX) < 0.001f && abs(nextY - prevY) < 0.001f) {
                continue
            }

            val dx = nextX - prevX
            val dy = nextY - prevY
            val dist = hypot(dx, dy)
            val running = prevRunning + dist

            if (i < maxIdx && !hasReachedMinimumLength) {
                if (running < size * 0.35f) {
                    continue
                }
                hasReachedMinimumLength = true
            }

            // Direction vector points from current back toward previous (matching perfect-freehand convention)
            val vx = if (dist > 0.0001f) -dx / dist else prevVx
            val vy = if (dist > 0.0001f) -dy / dist else prevVy

            strokePoints.add(
                ProcessedStrokePoint(
                    x = nextX,
                    y = nextY,
                    pressure = ptsP[i],
                    distance = dist,
                    vx = vx,
                    vy = vy,
                    runningLength = running
                )
            )
            prevX = nextX
            prevY = nextY
            prevRunning = running
            prevVx = vx
            prevVy = vy
        }

        // Align first point's vector with the second point's vector
        if (strokePoints.size > 1) {
            val first = strokePoints[0]
            val second = strokePoints[1]
            strokePoints[0] = first.copy(vx = second.vx, vy = second.vy)
        }

        return strokePoints
    }

    /**
     * Step 2 of `perfect-freehand`: Converts streamlined center points into a closed,
     * pressure-sensitive, tapered polygon outline with smooth corners and round caps.
     */
    internal fun getStrokeOutlinePoints(
        points: List<ProcessedStrokePoint>,
        options: FreehandStrokeOptions
    ): List<OutlineVertex> {
        if (points.isEmpty() || options.size <= 0f) return emptyList()

        val size = options.size
        val thinning = options.thinning.coerceIn(-0.9f, 0.9f)
        val smoothing = options.smoothing.coerceIn(0f, 1f)
        val totalLength = points.last().runningLength

        val taperStart = options.taperStart.coerceIn(0f, totalLength)
        val taperEnd = options.taperEnd.coerceIn(0f, totalLength)
        val minDistance = (size * smoothing).let { it * it }

        // Very short stroke or single dot -> render a clean 16-vertex circle
        if (points.size == 1 || totalLength <= max(size * 0.45f, 1.8f)) {
            val first = points.first()
            val dotRadius = max(
                computeStrokeRadius(size, thinning, first.pressure),
                max(size * 0.42f, 2.2f)
            )
            val circle = ArrayList<OutlineVertex>(16)
            val steps = 16
            for (k in 0 until steps) {
                val angle = (k.toFloat() / steps) * (2f * PI.toFloat())
                circle.add(
                    OutlineVertex(
                        x = first.x + cos(angle) * dotRadius,
                        y = first.y + sin(angle) * dotRadius
                    )
                )
            }
            return circle
        }

        val leftPts = ArrayList<OutlineVertex>(points.size + 8)
        val rightPts = ArrayList<OutlineVertex>(points.size + 8)

        // Warm up initial pressure from the first few segments so stroke entry doesn't blob
        var prevPressure = points[0].pressure
        val warmupCount = min(10, points.size)
        for (i in 0 until warmupCount) {
            var p = points[i].pressure
            if (options.simulatePressure) {
                val sp = min(1f, points[i].distance / size)
                val rp = min(1f, 1f - sp)
                p = min(1f, prevPressure + (rp - prevPressure) * (sp * RATE_OF_PRESSURE_CHANGE))
            }
            prevPressure = (prevPressure + p) * 0.5f
        }

        var radius = computeStrokeRadius(size, thinning, points.last().pressure)
        var firstRadius: Float? = null
        var prevVx = points[0].vx
        var prevVy = points[0].vy
        var plx = points[0].x
        var ply = points[0].y
        var prx = points[0].x
        var pry = points[0].y
        var isPrevPointSharpCorner = false

        for (i in points.indices) {
            val curr = points[i]
            var pressure = curr.pressure

            // Skip negligible tail point to keep end cap direction clean
            if (i < points.lastIndex && totalLength - curr.runningLength < 1.5f) {
                continue
            }

            if (thinning != 0f) {
                if (options.simulatePressure) {
                    val sp = min(1f, curr.distance / size)
                    val rp = min(1f, 1f - sp)
                    pressure = min(1f, prevPressure + (rp - prevPressure) * (sp * RATE_OF_PRESSURE_CHANGE))
                }
                radius = computeStrokeRadius(size, thinning, pressure)
            } else {
                radius = size * 0.5f
            }

            if (firstRadius == null) {
                firstRadius = radius
            }

            val ts = if (taperStart > 0f && curr.runningLength < taperStart) {
                val ratio = (curr.runningLength / taperStart).coerceIn(0f, 1f)
                ratio * ratio * ratio
            } else 1f

            val te = if (taperEnd > 0f && (totalLength - curr.runningLength) < taperEnd) {
                val ratio = ((totalLength - curr.runningLength) / taperEnd).coerceIn(0f, 1f)
                1f - (1f - ratio) * (1f - ratio) * (1f - ratio)
            } else 1f

            radius = max(0.35f, radius * min(ts, te))

            val nextVx = if (i < points.lastIndex) points[i + 1].vx else curr.vx
            val nextVy = if (i < points.lastIndex) points[i + 1].vy else curr.vy
            val nextDpr = if (i < points.lastIndex) (curr.vx * nextVx + curr.vy * nextVy) else 1f
            val prevDpr = curr.vx * prevVx + curr.vy * prevVy

            val isPointSharpCorner = prevDpr < 0f && !isPrevPointSharpCorner
            val isNextPointSharpCorner = nextDpr < 0f

            if (isPointSharpCorner || isNextPointSharpCorner) {
                // Round out sharp corners using perpendicular of previous vector so curves never pinch
                val offX = prevVy * radius
                val offY = -prevVx * radius
                val stepCount = 6
                for (s in 0..stepCount) {
                    val frac = s.toFloat() / stepCount
                    val angle = FIXED_PI * frac
                    val rotatedLeft = rotateAround(curr.x - offX, curr.y - offY, curr.x, curr.y, angle)
                    val rotatedRight = rotateAround(curr.x + offX, curr.y + offY, curr.x, curr.y, -angle)
                    leftPts.add(rotatedLeft)
                    rightPts.add(rotatedRight)
                }
                plx = leftPts.last().x
                ply = leftPts.last().y
                prx = rightPts.last().x
                pry = rightPts.last().y

                if (isNextPointSharpCorner) {
                    isPrevPointSharpCorner = true
                }
                prevPressure = pressure
                prevVx = curr.vx
                prevVy = curr.vy
                continue
            }

            isPrevPointSharpCorner = false

            // Last point: emit exact offset edges
            if (i == points.lastIndex) {
                val offX = curr.vy * radius
                val offY = -curr.vx * radius
                leftPts.add(OutlineVertex(curr.x - offX, curr.y - offY))
                rightPts.add(OutlineVertex(curr.x + offX, curr.y + offY))
                prevPressure = pressure
                prevVx = curr.vx
                prevVy = curr.vy
                continue
            }

            // Smoothly blend vector with next vector for fluid organic curves
            val blendVx = nextVx + (curr.vx - nextVx) * nextDpr.coerceIn(0f, 1f)
            val blendVy = nextVy + (curr.vy - nextVy) * nextDpr.coerceIn(0f, 1f)
            val blendLen = hypot(blendVx, blendVy).coerceAtLeast(0.0001f)
            val ux = blendVx / blendLen
            val uy = blendVy / blendLen

            val offX = uy * radius
            val offY = -ux * radius

            val lx = curr.x - offX
            val ly = curr.y - offY
            if (i <= 1 || distSq(plx, ply, lx, ly) > minDistance) {
                leftPts.add(OutlineVertex(lx, ly))
                plx = lx
                ply = ly
            }

            val rx = curr.x + offX
            val ry = curr.y + offY
            if (i <= 1 || distSq(prx, pry, rx, ry) > minDistance) {
                rightPts.add(OutlineVertex(rx, ry))
                prx = rx
                pry = ry
            }

            prevPressure = pressure
            prevVx = curr.vx
            prevVy = curr.vy
        }

        if (leftPts.isEmpty() || rightPts.isEmpty()) return emptyList()

        val firstPt = points.first()
        val lastPt = points.last()

        // Start Cap
        val startCap = ArrayList<OutlineVertex>(10)
        if (taperStart > 0f) {
            startCap.add(OutlineVertex(firstPt.x, firstPt.y))
        } else if (options.capStart) {
            val startLeft = leftPts.first()
            val startRight = rightPts.first()
            val steps = 8
            for (s in 1..steps) {
                val angle = FIXED_PI * (s.toFloat() / steps)
                startCap.add(rotateAround(startRight.x, startRight.y, firstPt.x, firstPt.y, angle))
            }
            if (startCap.isEmpty()) startCap.add(startLeft)
        } else {
            val l0 = leftPts.first()
            val r0 = rightPts.first()
            startCap.add(OutlineVertex((l0.x + r0.x) * 0.5f, (l0.y + r0.y) * 0.5f))
        }

        // End Cap
        val endCap = ArrayList<OutlineVertex>(12)
        if (taperEnd > 0f) {
            endCap.add(OutlineVertex(lastPt.x, lastPt.y))
        } else if (options.capEnd) {
            val endLeft = leftPts.last()
            val endRight = rightPts.last()
            val cx = (endLeft.x + endRight.x) * 0.5f
            val cy = (endLeft.y + endRight.y) * 0.5f
            val steps = 10
            for (s in 1 until steps) {
                val angle = FIXED_PI * (s.toFloat() / steps)
                endCap.add(rotateAround(endLeft.x, endLeft.y, cx, cy, angle))
            }
        } else {
            val ln = leftPts.last()
            val rn = rightPts.last()
            endCap.add(OutlineVertex((ln.x + rn.x) * 0.5f, (ln.y + rn.y) * 0.5f))
        }

        // Assemble closed polygon: leftPts -> endCap -> reversed(rightPts) -> startCap
        val result = ArrayList<OutlineVertex>(leftPts.size + endCap.size + rightPts.size + startCap.size)
        result.addAll(leftPts)
        result.addAll(endCap)
        for (i in rightPts.lastIndex downTo 0) {
            result.add(rightPts[i])
        }
        result.addAll(startCap)
        return result
    }

    /**
     * Fills a reusable Jetpack Compose [ComposePath] from polygon outline points using
     * quadratic midpoint smoothing (`getSvgPathFromStroke` equivalent).
     */
    fun fillComposeOutlinePath(
        path: ComposePath,
        outline: List<OutlineVertex>
    ): Boolean {
        path.rewind()
        val n = outline.size
        if (n < 3) return false

        val first = outline[0]
        val second = outline[1]
        path.moveTo(first.x, first.y)
        path.quadraticTo(
            first.x,
            first.y,
            (first.x + second.x) * 0.5f,
            (first.y + second.y) * 0.5f
        )

        for (i in 1 until n) {
            val curr = outline[i]
            val next = outline[(i + 1) % n]
            path.quadraticTo(
                curr.x,
                curr.y,
                (curr.x + next.x) * 0.5f,
                (curr.y + next.y) * 0.5f
            )
        }
        path.close()
        return true
    }

    /**
     * Fills a reusable Android Graphics [AndroidPath] from polygon outline points using
     * the exact same quadratic midpoint smoothing for offscreen bitmap baking & PDF export.
     */
    fun fillAndroidOutlinePath(
        path: AndroidPath,
        outline: List<OutlineVertex>
    ): Boolean {
        path.rewind()
        val n = outline.size
        if (n < 3) return false

        val first = outline[0]
        val second = outline[1]
        path.moveTo(first.x, first.y)
        path.quadTo(
            first.x,
            first.y,
            (first.x + second.x) * 0.5f,
            (first.y + second.y) * 0.5f
        )

        for (i in 1 until n) {
            val curr = outline[i]
            val next = outline[(i + 1) % n]
            path.quadTo(
                curr.x,
                curr.y,
                (curr.x + next.x) * 0.5f,
                (curr.y + next.y) * 0.5f
            )
        }
        path.close()
        return true
    }

    private fun computeStrokeRadius(size: Float, thinning: Float, pressure: Float): Float {
        val factor = 0.5f - thinning * (0.5f - pressure.coerceIn(0.05f, 1.0f))
        return max(0.45f, size * factor.coerceIn(0.12f, 0.95f))
    }

    private fun rotateAround(px: Float, py: Float, cx: Float, cy: Float, angleRad: Float): OutlineVertex {
        val s = sin(angleRad)
        val c = cos(angleRad)
        val dx = px - cx
        val dy = py - cy
        return OutlineVertex(
            x = cx + (dx * c - dy * s),
            y = cy + (dx * s + dy * c)
        )
    }

    private fun distSq(ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        return dx * dx + dy * dy
    }
}
