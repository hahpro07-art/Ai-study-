package com.example.domain.pdf

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * Writing style presets for Real-time Handwriting Beautification (inspired by Freenotes).
 */
enum class HandwritingStylePreset(
    val titleAr: String,
    val titleEn: String,
    val subtitleAr: String,
    val subtitleEn: String
) {
    SIMPLE_NOTE(
        titleAr = "بسيط ومرتّب (SimpleNote)",
        titleEn = "SimpleNote",
        subtitleAr = "توازن طبيعي بين وضوح الحروف والنعومة",
        subtitleEn = "Balanced clarity and smooth organic strokes"
    ),
    CALLIGRAPHIC_NASKH(
        titleAr = "نسخ انسيابي (Naskh)",
        titleEn = "Calligraphic Naskh",
        subtitleAr = "إبراز أنيق للانحناءات والخطوط الأفقية العربية",
        subtitleEn = "Graceful curves and expressive calligraphic contrast"
    ),
    NEAT_PRINT(
        titleAr = "مطبعي منتظم (Neat Print)",
        titleEn = "Neat Print",
        subtitleAr = "تقويم أقوى للخطوط المستقيمة والزوايا",
        subtitleEn = "Crisper stems, straighter strokes, cleaner geometry"
    ),
    CURSIVE_FLOW(
        titleAr = "انسيابي سريع (Cursive Flow)",
        titleEn = "Cursive Flow",
        subtitleAr = "حركة ناعمة متصلة للكتابة السريعة",
        subtitleEn = "Extra-fluid continuous curve smoothing"
    );

    companion object {
        fun fromKey(raw: String?): HandwritingStylePreset {
            if (raw.isNullOrBlank()) return SIMPLE_NOTE
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: SIMPLE_NOTE
        }
    }
}

/**
 * Language profile for handwriting beautification.
 * Arabic mode protects diacritics/dots (`النقاط`) and favors horizontal baseline flow;
 * English mode favors slightly stronger vertical stem regularization.
 */
enum class HandwritingLanguageMode(
    val titleAr: String,
    val titleEn: String
) {
    AUTO("تلقائي (عربي / إنجليزي)", "Auto (Arabic / English)"),
    ARABIC("العربية (حماية النقاط والتشكيل)", "Arabic"),
    ENGLISH("الإنجليزية (English)", "English");

    companion object {
        fun fromKey(raw: String?): HandwritingLanguageMode {
            if (raw.isNullOrBlank()) return AUTO
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: AUTO
        }
    }
}

/**
 * Persisted configuration for Real-time Handwriting Beautification (`تحسين الخط الفوري`).
 */
data class HandwritingBeautificationSettings(
    val enabled: Boolean = false,
    val writingFont: HandwritingStylePreset = HandwritingStylePreset.SIMPLE_NOTE,
    val dynamicBold: Boolean = false,
    val writingLanguage: HandwritingLanguageMode = HandwritingLanguageMode.AUTO,
    val unifySizeAndSpacing: Boolean = false,
    val snappingIntensity: Float = 0.55f // 0.15f (Weak) .. 0.55f (Standard) .. 0.95f (Strong)
) {
    val clampedIntensity: Float
        get() = snappingIntensity.coerceIn(MIN_SNAPPING, MAX_SNAPPING)

    /**
     * Extra live stabilization contributed while writing so ink immediately feels refined.
     */
    val effectiveLiveSmoothingBoost: Float
        get() = if (!enabled) 0f else (0.18f + clampedIntensity * 0.57f).coerceIn(0f, 0.72f)

    fun intensityLabel(isArabic: Boolean): String = when {
        clampedIntensity < 0.38f -> if (isArabic) "ضعيف" else "Weak"
        clampedIntensity < 0.72f -> if (isArabic) "قياسي" else "Standard"
        else -> if (isArabic) "قوي" else "Strong"
    }

    companion object {
        const val MIN_SNAPPING = 0.15f
        const val MAX_SNAPPING = 0.95f
        const val SNAP_WEAK = 0.25f
        const val SNAP_STANDARD = 0.55f
        const val SNAP_STRONG = 0.90f
    }
}

/**
 * Pure-Kotlin, deterministic real-time handwriting beautification engine.
 *
 * Processing pipeline on stroke completion:
 * 1. **Dot & Diacritic Preservation**: Tiny strokes (periods, Arabic dots `النقاط`, short accents)
 *    bypass smoothing and snapping untouched so Arabic script stays razor-sharp.
 * 2. **Tremor Filtering**: Lightweight Douglas-Peucker simplification removes micro-hand-jitter
 *    proportional to `snappingIntensity`.
 * 3. **Style-Aware Curve Smoothing**: Chaikin corner-cutting rounds jagged corners into smooth
 *    natural curves according to `writingFont` (`SimpleNote`, `Naskh`, `Neat Print`, `Cursive Flow`).
 * 4. **Axis & Baseline Regularization**: Gently aligns near-horizontal connectors and near-vertical
 *    stems without distorting intentional loops or diagonals.
 * 5. **Dynamic Bold**: Modulates per-point pressure based on stroke direction (classic calligraphic
 *    thick downstrokes / crisp upstrokes) and speed so letters look expressive and balanced.
 * 6. **Unify Font Size & Line Spacing**: Compares the stroke against recent nearby strokes on the
 *    same horizontal writing line and gently pulls baseline drift and outlier height toward the
 *    line's running baseline & median cap height.
 */
object HandwritingBeautifier {

    private const val DOT_MAX_SPAN_NORM = 0.013f
    private const val DOT_MAX_ARC_NORM = 0.022f

    fun beautifyStroke(
        points: List<NormalizedStrokePoint>,
        settings: HandwritingBeautificationSettings,
        recentPageAnnotations: List<PdfPageAnnotation> = emptyList()
    ): List<NormalizedStrokePoint> {
        if (!settings.enabled || points.size <= 1) return points

        // 1. Protect dots, periods, and tiny Arabic diacritics (النقاط والحركات الصغيرة)
        if (isTinyDotOrDiacritic(points)) {
            return if (settings.dynamicBold) {
                points.map { it.copy(pressure = (it.pressure * 1.12f).coerceIn(0.35f, 1.55f)) }
            } else {
                points
            }
        }

        val intensity = settings.clampedIntensity

        // 2. Tremor reduction via Douglas-Peucker (calibrated for normalized [0..1] PDF coordinates)
        val dpEpsilon = when (settings.writingFont) {
            HandwritingStylePreset.NEAT_PRINT -> 0.00055f + intensity * 0.00145f
            HandwritingStylePreset.CURSIVE_FLOW -> 0.00050f + intensity * 0.00125f
            HandwritingStylePreset.CALLIGRAPHIC_NASKH -> 0.00042f + intensity * 0.00105f
            HandwritingStylePreset.SIMPLE_NOTE -> 0.00045f + intensity * 0.00120f
        }
        // Smooth isolated hand tremor while keeping corners, endpoints and pressure.
        val stabilized = points.mapIndexed { i, current ->
            if (i == 0 || i == points.lastIndex) return@mapIndexed current
            val before = points[i - 1]
            val after = points[i + 1]
            val dx = (before.x + after.x) * 0.5f - current.x
            val dy = (before.y + after.y) * 0.5f - current.y
            val offset = kotlin.math.sqrt(dx * dx + dy * dy)
            val blend = intensity * 0.5f * (1f - offset / (dpEpsilon * 3f)).coerceIn(0f, 1f)
            current.copy(x = current.x + blend * dx, y = current.y + blend * dy)
        }
        var working = douglasPeucker(stabilized, dpEpsilon)

        // 3. Style-aware Chaikin smoothing passes
        val smoothPasses = when (settings.writingFont) {
            HandwritingStylePreset.CURSIVE_FLOW -> if (intensity >= 0.45f) 3 else 2
            HandwritingStylePreset.CALLIGRAPHIC_NASKH -> 2
            HandwritingStylePreset.SIMPLE_NOTE -> if (intensity >= 0.7f) 2 else 1
            HandwritingStylePreset.NEAT_PRINT -> 1
        }
        val tension = when (settings.writingFont) {
            HandwritingStylePreset.CURSIVE_FLOW -> 0.26f
            HandwritingStylePreset.CALLIGRAPHIC_NASKH -> 0.24f
            HandwritingStylePreset.SIMPLE_NOTE -> 0.22f
            HandwritingStylePreset.NEAT_PRINT -> 0.16f
        }
        repeat(smoothPasses) {
            if (working.size in 3..420) {
                working = chaikinSmooth(working, tension)
            }
        }

        // 4. Subtle axis & posture regularization (language- & style-aware)
        working = applyPostureRegularization(working, settings)

        // 5. Optional Unify Font Size & Line Spacing across strokes on the same writing line
        if (settings.unifySizeAndSpacing && recentPageAnnotations.isNotEmpty()) {
            working = unifyWithWritingLine(working, recentPageAnnotations, intensity)
        }

        // 6. Optional Dynamic Bold (calligraphic directional pressure contrast)
        if (settings.dynamicBold || settings.writingFont == HandwritingStylePreset.CALLIGRAPHIC_NASKH) {
            working = applyDynamicBoldPressure(
                points = working,
                strongBold = settings.dynamicBold,
                isCalligraphicFont = settings.writingFont == HandwritingStylePreset.CALLIGRAPHIC_NASKH,
                isArabicPreferred = settings.writingLanguage == HandwritingLanguageMode.ARABIC
            )
        }

        return working.map { it.clamped() }
    }

    internal fun isTinyDotOrDiacritic(points: List<NormalizedStrokePoint>): Boolean {
        if (points.size <= 2) {
            if (points.size <= 1) return true
            return hypot(points[1].x - points[0].x, points[1].y - points[0].y) < DOT_MAX_SPAN_NORM
        }
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = Float.MIN_VALUE
        var maxY = Float.MIN_VALUE
        var arc = 0f
        for (i in points.indices) {
            val p = points[i]
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
            if (i > 0) {
                arc += hypot(p.x - points[i - 1].x, p.y - points[i - 1].y)
            }
        }
        val span = max(maxX - minX, maxY - minY)
        return span <= DOT_MAX_SPAN_NORM && arc <= DOT_MAX_ARC_NORM
    }

    private fun douglasPeucker(
        points: List<NormalizedStrokePoint>,
        epsilon: Float
    ): List<NormalizedStrokePoint> {
        if (points.size <= 3) return points
        // Iterative subdivision keeps long, jagged strokes off the call stack.
        val keep = BooleanArray(points.size)
        val pending = ArrayDeque<IntRange>()
        pending.add(points.indices)
        while (pending.isNotEmpty()) {
            val range = pending.removeLast()
            val start = range.first
            val end = range.last
            keep[start] = true
            keep[end] = true
            if (end - start < 2) continue
            var split = -1
            var farthest = epsilon
            for (i in start + 1 until end) {
                val distance = perpendicularDistance(points[i], points[start], points[end])
                if (distance > farthest) {
                    split = i
                    farthest = distance
                }
            }
            if (split < 0) keep[(start + end + 1) / 2] = true
            else {
                pending.add(start..split)
                pending.add(split..end)
            }
        }
        return points.filterIndexed { i, _ -> keep[i] }
    }

    private fun perpendicularDistance(
        p: NormalizedStrokePoint,
        a: NormalizedStrokePoint,
        b: NormalizedStrokePoint
    ): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-10f) return hypot(p.x - a.x, p.y - a.y)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
        val projX = a.x + t * dx
        val projY = a.y + t * dy
        return hypot(p.x - projX, p.y - projY)
    }

    private fun chaikinSmooth(
        points: List<NormalizedStrokePoint>,
        ratio: Float
    ): List<NormalizedStrokePoint> {
        if (points.size <= 2) return points
        val keep = 1f - ratio
        val out = ArrayList<NormalizedStrokePoint>(points.size * 2)
        out.add(points.first())
        for (i in 0 until points.lastIndex) {
            val p0 = points[i]
            val p1 = points[i + 1]
            val q = NormalizedStrokePoint(
                x = p0.x * keep + p1.x * ratio,
                y = p0.y * keep + p1.y * ratio,
                pressure = p0.pressure * keep + p1.pressure * ratio
            )
            val r = NormalizedStrokePoint(
                x = p0.x * ratio + p1.x * keep,
                y = p0.y * ratio + p1.y * keep,
                pressure = p0.pressure * ratio + p1.pressure * keep
            )
            out.add(q)
            out.add(r)
        }
        out.add(points.last())
        return out
    }

    /**
     * Gently straightens nearly-horizontal or nearly-vertical handwriting segments
     * without erasing organic letter curves.
     */
    private fun applyPostureRegularization(
        points: List<NormalizedStrokePoint>,
        settings: HandwritingBeautificationSettings
    ): List<NormalizedStrokePoint> {
        if (points.size < 3) return points
        val intensity = settings.clampedIntensity
        val basePull = when (settings.writingFont) {
            HandwritingStylePreset.NEAT_PRINT -> 0.42f * intensity
            HandwritingStylePreset.SIMPLE_NOTE -> 0.26f * intensity
            HandwritingStylePreset.CALLIGRAPHIC_NASKH -> 0.24f * intensity
            HandwritingStylePreset.CURSIVE_FLOW -> 0.16f * intensity
        }
        val horizontalBoost = when (settings.writingLanguage) {
            HandwritingLanguageMode.ARABIC -> 1.25f
            HandwritingLanguageMode.ENGLISH -> 0.90f
            HandwritingLanguageMode.AUTO -> 1.05f
        }
        val verticalBoost = when (settings.writingLanguage) {
            HandwritingLanguageMode.ENGLISH -> 1.22f
            HandwritingLanguageMode.ARABIC -> 0.92f
            HandwritingLanguageMode.AUTO -> 1.05f
        }

        // Check overall stroke orientation: if the whole stroke is nearly a straight horizontal
        // or vertical bar (like a cross-bar, underline, Alif, or 'l'), gently straighten wobble.
        val first = points.first()
        val last = points.last()
        val totalDx = last.x - first.x
        val totalDy = last.y - first.y
        val chord = hypot(totalDx, totalDy)
        if (chord < 0.008f) return points

        var maxDev = 0f
        for (i in 1 until points.lastIndex) {
            maxDev = max(maxDev, perpendicularDistance(points[i], first, last))
        }
        val straightnessRatio = maxDev / chord
        if (straightnessRatio < 0.16f) {
            val angleDeg = abs(Math.toDegrees(atan2(totalDy.toDouble(), totalDx.toDouble()))).toFloat()
            val nearHorizontal = angleDeg < 12f || angleDeg > 168f
            val nearVertical = angleDeg in 78f..102f
            if (nearHorizontal || nearVertical) {
                val pull = (basePull * if (nearHorizontal) horizontalBoost else verticalBoost).coerceIn(0f, 0.72f)
                val targetY = (first.y + last.y) * 0.5f
                val targetX = (first.x + last.x) * 0.5f
                return points.mapIndexed { idx, p ->
                    val frac = idx.toFloat() / points.lastIndex.coerceAtLeast(1)
                    if (nearHorizontal) {
                        val idealY = first.y + (last.y - first.y) * frac
                        val levelY = idealY * (1f - pull * 0.65f) + targetY * (pull * 0.65f)
                        p.copy(y = p.y * (1f - pull) + levelY * pull)
                    } else {
                        val idealX = first.x + (last.x - first.x) * frac
                        val levelX = idealX * (1f - pull * 0.65f) + targetX * (pull * 0.65f)
                        p.copy(x = p.x * (1f - pull) + levelX * pull)
                    }
                }
            }
        }
        return points
    }

    /**
     * Unifies baseline alignment and cap-height consistency with recent strokes written
     * on the same horizontal text line.
     */
    private fun unifyWithWritingLine(
        points: List<NormalizedStrokePoint>,
        recentAnnotations: List<PdfPageAnnotation>,
        intensity: Float
    ): List<NormalizedStrokePoint> {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = Float.MIN_VALUE
        var maxY = Float.MIN_VALUE
        for (p in points) {
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
        }
        val strokeH = (maxY - minY).coerceAtLeast(0.002f)
        val strokeCenterY = (minY + maxY) * 0.5f
        val strokeBaseline = maxY

        // Only consider recent handwriting strokes (not giant drawings or highlighters)
        val lineNeighbors = recentAnnotations
            .asReversed()
            .asSequence()
            .filter {
                it.tool in PdfAnnotationTool.PEN_FAMILY &&
                    it.points.size >= 3
            }
            .take(14)
            .mapNotNull { ann ->
                val box = ann.boundingBox
                if (box.height !in 0.010f..0.095f) return@mapNotNull null
                val cy = box.y + box.height * 0.5f
                val verticalBand = max(strokeH, box.height) * 0.6f + 0.004f
                if (abs(cy - strokeCenterY) <= verticalBand) box else null
            }
            .toList()

        if (lineNeighbors.isEmpty()) return points

        fun median(values: List<Float>): Float {
            val sorted = values.sorted()
            return (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2f
        }
        val avgBaseline = median(lineNeighbors.map { it.y + it.height })
        val avgHeight = median(lineNeighbors.map { it.height })

        // Only unify handwriting-sized strokes (ignore large diagrams or tall arrows)
        if (strokeH > 0.11f || strokeH < 0.008f) return points

        val alignStrength = (0.30f + intensity * 0.66f).coerceIn(0.25f, 0.91f)
        val dyShift = ((avgBaseline - strokeBaseline) * alignStrength).coerceIn(-0.018f, 0.018f)

        val heightRatio = (avgHeight / strokeH).coerceIn(0.76f, 1.32f)
        val blendedScaleY = 1f + (heightRatio - 1f) * (alignStrength * 0.65f)
        val pivotY = strokeBaseline

        return points.map { p ->
            val scaledY = pivotY + (p.y - pivotY) * blendedScaleY + dyShift
            p.copy(y = scaledY)
        }
    }

    /**
     * Applies calligraphic directional thickness ("Dynamic Bold"):
     * strokes moving at ~45°/downward gain crisp ink weight while hairline connectors taper cleanly.
     */
    private fun applyDynamicBoldPressure(
        points: List<NormalizedStrokePoint>,
        strongBold: Boolean,
        isCalligraphicFont: Boolean,
        isArabicPreferred: Boolean
    ): List<NormalizedStrokePoint> {
        if (points.size < 2) return points
        // Traditional Arabic reed-pen nib sits around ~38–45°, Latin copperplate around ~90° downstroke
        val nibAngleRad = if (isArabicPreferred || isCalligraphicFont) {
            Math.toRadians(42.0)
        } else {
            Math.toRadians(78.0)
        }
        val nibCos = cos(nibAngleRad).toFloat()
        val nibSin = sin(nibAngleRad).toFloat()

        val boldGain = when {
            strongBold && isCalligraphicFont -> 0.48f
            strongBold -> 0.40f
            isCalligraphicFont -> 0.24f
            else -> 0f
        }
        val baseLift = if (strongBold) 1.12f else 1.0f

        val rawPressures = FloatArray(points.size)
        for (i in points.indices) {
            val prev = points[(i - 1).coerceAtLeast(0)]
            val next = points[(i + 1).coerceAtMost(points.lastIndex)]
            val dx = next.x - prev.x
            val dy = next.y - prev.y
            val len = hypot(dx, dy).coerceAtLeast(1e-5f)
            val ux = dx / len
            val uy = dy / len

            // Cross product magnitude with nib direction gives natural calligraphy stroke width
            val cross = abs(ux * nibSin - uy * nibCos).coerceIn(0f, 1f)
            val downBias = if (uy > 0f) 0.14f * uy else -0.06f * abs(uy)

            // Slight graceful taper at the very start & tail of each stroke
            val endTaper = when {
                i == 0 || i == points.lastIndex -> 0.86f
                i == 1 || i == points.lastIndex - 1 -> 0.94f
                else -> 1f
            }

            val targetMod = (baseLift + (cross - 0.35f) * boldGain + downBias) * endTaper
            rawPressures[i] = (points[i].pressure * targetMod).coerceIn(0.28f, 1.58f)
        }

        // 3-point moving average on pressure so width transitions feel silky smooth
        return points.mapIndexed { i, p ->
            val pPrev = rawPressures[(i - 1).coerceAtLeast(0)]
            val pCur = rawPressures[i]
            val pNext = rawPressures[(i + 1).coerceAtMost(points.lastIndex)]
            val smoothed = (pPrev * 0.25f + pCur * 0.5f + pNext * 0.25f).coerceIn(0.28f, 1.58f)
            p.copy(pressure = smoothed)
        }
    }
}
