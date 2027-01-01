package com.example.domain.pdf

import com.example.domain.rag.NormalizedPdfRect
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.hypot

/**
 * Primary PDF interaction modes controlling gesture routing:
 * - [READ]: 1-finger scroll/pan, 2-finger zoom & pan. No drawing or editing.
 * - [PEN]: 1-finger / Stylus draws or uses active tool; 2 fingers continue to zoom & pan seamlessly.
 * - [MARKUP]: 1-finger selects text / applies text highlight or underline; 2 fingers zoom & pan.
 */
enum class PdfInteractionMode(val arLabel: String, val enLabel: String) {
    READ("قراءة", "Read"),
    PEN("قلم ورسم", "Pen"),
    MARKUP("تحديد وتظليل", "Markup");

    val titleAr: String get() = arLabel
    val titleEn: String get() = enLabel
}

/**
 * Complete professional annotation toolset inspired by Goodnotes, Samsung Notes, Flexcil,
 * Noteshelf, Apple Notes, and Xodo:
 * 1. Fountain Pen    2. Ballpoint Pen   3. Fineliner (TECHNICAL_PEN for DB compat)
 * 4. Brush Pen       5. Pencil          6. Highlighter
 * 7. Marker          8. Eraser          9. Shape Tool
 * 10. Laser Pointer  + Standard Pen & Lasso Selection.
 */
enum class PdfAnnotationTool(
    val arLabel: String,
    val enLabel: String,
    val defaultColorArgb: Long,
    val defaultWidthNorm: Float,
    val defaultWidthDp: Float,
    val minWidthDp: Float,
    val maxWidthDp: Float,
    val defaultOpacity: Float,
    val isDrawingTool: Boolean,
    val supportsPressure: Boolean,
    val supportsTilt: Boolean = false
) {
    FOUNTAIN_PEN(
        arLabel = "قلم حبر سائل",
        enLabel = "Fountain Pen",
        defaultColorArgb = 0xFF1E3A8AL,
        defaultWidthNorm = 0.0048f,
        defaultWidthDp = 2.4f,
        minWidthDp = 0.8f,
        maxWidthDp = 12.0f,
        defaultOpacity = 0.96f,
        isDrawingTool = true,
        supportsPressure = true,
        supportsTilt = false
    ),
    BALLPOINT_PEN(
        arLabel = "قلم جاف",
        enLabel = "Ballpoint Pen",
        defaultColorArgb = 0xFF0F172AL,
        defaultWidthNorm = 0.0032f,
        defaultWidthDp = 1.6f,
        minWidthDp = 0.6f,
        maxWidthDp = 8.0f,
        defaultOpacity = 0.96f,
        isDrawingTool = true,
        supportsPressure = false,
        supportsTilt = false
    ),
    TECHNICAL_PEN(
        arLabel = "فاين لاينر",
        enLabel = "Fineliner",
        defaultColorArgb = 0xFF111827L,
        defaultWidthNorm = 0.0022f,
        defaultWidthDp = 1.1f,
        minWidthDp = 0.4f,
        maxWidthDp = 6.0f,
        defaultOpacity = 1.0f,
        isDrawingTool = true,
        supportsPressure = false,
        supportsTilt = false
    ),
    BRUSH_PEN(
        arLabel = "قلم فرشاة",
        enLabel = "Brush Pen",
        defaultColorArgb = 0xFF1D4ED8L,
        defaultWidthNorm = 0.0072f,
        defaultWidthDp = 3.8f,
        minWidthDp = 1.5f,
        maxWidthDp = 18.0f,
        defaultOpacity = 0.94f,
        isDrawingTool = true,
        supportsPressure = true,
        supportsTilt = true
    ),
    PENCIL(
        arLabel = "قلم رصاص",
        enLabel = "Pencil",
        defaultColorArgb = 0xFF475569L,
        defaultWidthNorm = 0.0042f,
        defaultWidthDp = 2.2f,
        minWidthDp = 0.8f,
        maxWidthDp = 12.0f,
        defaultOpacity = 0.72f,
        isDrawingTool = true,
        supportsPressure = true,
        supportsTilt = true
    ),
    HIGHLIGHTER(
        arLabel = "تظليل",
        enLabel = "Highlighter",
        defaultColorArgb = 0xFFFACC15L,
        defaultWidthNorm = 0.022f,
        defaultWidthDp = 12.0f,
        minWidthDp = 6.0f,
        maxWidthDp = 28.0f,
        defaultOpacity = 0.36f,
        isDrawingTool = true,
        supportsPressure = false,
        supportsTilt = false
    ),
    MARKER(
        arLabel = "ماركر",
        enLabel = "Marker",
        defaultColorArgb = 0xFF00796BL,
        defaultWidthNorm = 0.014f,
        defaultWidthDp = 7.5f,
        minWidthDp = 3.0f,
        maxWidthDp = 22.0f,
        defaultOpacity = 0.78f,
        isDrawingTool = true,
        supportsPressure = true,
        supportsTilt = true
    ),
    SHAPE_TOOL(
        arLabel = "أشكال هندسية",
        enLabel = "Shape Tool",
        defaultColorArgb = 0xFF1E3A8AL,
        defaultWidthNorm = 0.0038f,
        defaultWidthDp = 2.0f,
        minWidthDp = 0.8f,
        maxWidthDp = 10.0f,
        defaultOpacity = 0.96f,
        isDrawingTool = true,
        supportsPressure = false,
        supportsTilt = false
    ),
    ERASER(
        arLabel = "ممحاة",
        enLabel = "Eraser",
        defaultColorArgb = 0xFFEF4444L,
        defaultWidthNorm = 0.028f,
        defaultWidthDp = 14.0f,
        minWidthDp = 6.0f,
        maxWidthDp = 32.0f,
        defaultOpacity = 1.0f,
        isDrawingTool = false,
        supportsPressure = false,
        supportsTilt = false
    ),
    LASSO(
        arLabel = "تحديد حر",
        enLabel = "Lasso",
        defaultColorArgb = 0xFF2563EBL,
        defaultWidthNorm = 0.003f,
        defaultWidthDp = 1.5f,
        minWidthDp = 1.0f,
        maxWidthDp = 4.0f,
        defaultOpacity = 1.0f,
        isDrawingTool = false,
        supportsPressure = false,
        supportsTilt = false
    ),
    LASER_POINTER(
        arLabel = "مؤشر ليزر",
        enLabel = "Laser",
        defaultColorArgb = 0xFFEF4444L,
        defaultWidthNorm = 0.006f,
        defaultWidthDp = 3.0f,
        minWidthDp = 2.0f,
        maxWidthDp = 8.0f,
        defaultOpacity = 0.95f,
        isDrawingTool = false,
        supportsPressure = false,
        supportsTilt = false
    ),
    STANDARD_PEN(
        arLabel = "قلم قياسي",
        enLabel = "Standard Pen",
        defaultColorArgb = 0xFF0F172AL,
        defaultWidthNorm = 0.0038f,
        defaultWidthDp = 2.0f,
        minWidthDp = 0.8f,
        maxWidthDp = 10.0f,
        defaultOpacity = 1.0f,
        isDrawingTool = true,
        supportsPressure = true,
        supportsTilt = false
    );

    val titleAr: String get() = arLabel
    val titleEn: String get() = enLabel

    companion object {
        val INK_STYLES = listOf(FOUNTAIN_PEN, BALLPOINT_PEN, TECHNICAL_PEN, BRUSH_PEN)
        val DOCK_TOOLS = listOf(
            FOUNTAIN_PEN,
            PENCIL,
            HIGHLIGHTER,
            MARKER,
            SHAPE_TOOL,
            ERASER,
            LASSO,
            LASER_POINTER
        )

        val PEN_FAMILY: List<PdfAnnotationTool> = listOf(
            FOUNTAIN_PEN,
            BALLPOINT_PEN,
            TECHNICAL_PEN,
            BRUSH_PEN,
            PENCIL,
            STANDARD_PEN
        )

        val HIGHLIGHT_FAMILY: List<PdfAnnotationTool> = listOf(
            HIGHLIGHTER,
            MARKER
        )

        fun fromRaw(raw: String): PdfAnnotationTool {
            val clean = raw.trim()
            if (clean.equals("FINELINER", ignoreCase = true)) return TECHNICAL_PEN
            return entries.firstOrNull { it.name.equals(clean, ignoreCase = true) }
                ?: STANDARD_PEN
        }
    }
}

enum class EraserBehaviorMode(val arLabel: String, val enLabel: String) {
    PARTIAL_SPLIT("مسح جزئي للخط", "Partial Stroke"),
    WHOLE_STROKE("مسح الخط كاملاً", "Whole Stroke");

    val titleAr: String get() = arLabel
    val titleEn: String get() = enLabel
}

enum class MarkupSubTool(val arLabel: String, val enLabel: String) {
    TEXT_HIGHLIGHT("تظليل نص", "Highlight Text"),
    TEXT_UNDERLINE("تسطير نص", "Underline Text"),
    TEXT_STRIKETHROUGH("يتوسطه خط", "Strikethrough"),
    STICKY_NOTE("ملاحظة لاصقة", "Sticky Note");

    val titleAr: String get() = arLabel
    val titleEn: String get() = enLabel
}

/**
 * Per-tool configurable pen settings persisted across sessions.
 * Includes Goodnotes/Samsung Notes controls: color, thickness, opacity, pressure, tilt,
 * real-time stabilization/smoothing, and auto-shape snapping.
 */
enum class InkPattern(val ar: String, val en: String) {
    SOLID("متصل", "Solid"), DASH("متقطع", "Dashed"), DOT("منقّط", "Dotted"),
    WAVE("متموّج", "Wave"), ZIGZAG("متعرّج", "Zigzag"), DOUBLE("مزدوج", "Double")
}

data class PenToolSettings(
    val tool: PdfAnnotationTool,
    val colorArgb: Long = tool.defaultColorArgb,
    val strokeWidthDp: Float = tool.defaultWidthDp,
    val opacity: Float = tool.defaultOpacity,
    val pressureSensitive: Boolean = tool.supportsPressure,
    val tiltSensitive: Boolean = tool.supportsTilt,
    val stabilization: Float = if (tool == PdfAnnotationTool.FOUNTAIN_PEN || tool == PdfAnnotationTool.BRUSH_PEN) 0.35f else 0.18f,
    val autoShapeEnabled: Boolean = tool == PdfAnnotationTool.HIGHLIGHTER || tool == PdfAnnotationTool.SHAPE_TOOL,
    val predictInk: Boolean = true,
    val laserTrail: Boolean = true,
    val fadeMillis: Long = 1450L,
    val eraseHighlightsOnly: Boolean = false,
    val areaErase: Boolean = false,
    val nibAngle: Float = 45f,
    val nibContrast: Float = 0f,
    val inkFlow: Float = 1f,
    val pressureGain: Float = 1f,
    val returnAfterErase: Boolean = false,
    val rectangularLasso: Boolean = false,
    val lassoMask: Int = 15,
    val pattern: InkPattern = InkPattern.SOLID,
    val dashLength: Float = 4f,
    val dashGap: Float = 3f,
    val snapOnRelease: Boolean = true
) {
    fun sample(point: NormalizedStrokePoint, last: NormalizedStrokePoint?, aspect: Float): NormalizedStrokePoint {
        if (tool !in PdfAnnotationTool.PEN_FAMILY) return point
        val edge = if (last != null && nibContrast > 0f) {
            val direction = kotlin.math.atan2(point.y-last.y, (point.x-last.x)*aspect)
            val width = kotlin.math.abs(kotlin.math.sin(direction - nibAngle * .017453293f))
            1f - nibContrast*(1f-width)*.84f
        } else 1f
        val force = if (pressureSensitive) point.pressure*pressureGain else 1f
        return point.copy(pressure = (force*edge).coerceIn(.15f,1.6f), tilt = if (tiltSensitive) point.tilt else 0f)
    }

    val strokeWidthNorm: Float
        get() = (strokeWidthDp / 420f).coerceIn(0.0010f, 0.068f)

    val pressureSensitivityEnabled: Boolean
        get() = pressureSensitive

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("tool", tool.name)
        put("color", colorArgb)
        put("widthDp", strokeWidthDp.toDouble())
        put("opacity", opacity.toDouble())
        put("pressure", pressureSensitive)
        put("tilt", tiltSensitive)
        put("stabilization", stabilization.toDouble())
        put("snapOnRelease", snapOnRelease)
        put("autoShape", autoShapeEnabled)
        put("predictInk", predictInk)
        put("eraseHighlightsOnly", eraseHighlightsOnly)
        put("areaErase", areaErase)
        put("nibAngle", nibAngle.toDouble())
        put("nibContrast", nibContrast.toDouble())
        put("inkFlow", inkFlow.toDouble())
        put("pressureGain", pressureGain.toDouble())
        put("returnAfterErase", returnAfterErase)
        put("rectangularLasso", rectangularLasso)
        put("lassoMask", lassoMask)
        put("pattern", pattern.name)
        put("dashLength", dashLength.toDouble())
        put("dashGap", dashGap.toDouble())
        put("laserTrail", laserTrail)
        put("fadeMillis", fadeMillis)
    }

    companion object {
        fun defaultFor(tool: PdfAnnotationTool): PenToolSettings = PenToolSettings(tool = tool)

        fun fromJsonObject(obj: JSONObject): PenToolSettings {
            val tool = PdfAnnotationTool.fromRaw(obj.optString("tool", ""))
            return PenToolSettings(
                tool = tool,
                colorArgb = obj.optLong("color", obj.optLong("colorArgb", tool.defaultColorArgb)),
                strokeWidthDp = obj.optDouble(
                    "widthDp",
                    obj.optDouble("strokeWidthDp", tool.defaultWidthDp.toDouble())
                ).toFloat().coerceIn(tool.minWidthDp, tool.maxWidthDp),
                opacity = obj.optDouble("opacity", tool.defaultOpacity.toDouble())
                    .toFloat().coerceIn(0.12f, 1.0f),
                pressureSensitive = obj.optBoolean(
                    "pressure",
                    obj.optBoolean("pressureSensitive", tool.supportsPressure)
                ),
                tiltSensitive = obj.optBoolean("tilt", tool.supportsTilt),
                stabilization = obj.optDouble(
                    "stabilization",
                    if (tool == PdfAnnotationTool.FOUNTAIN_PEN || tool == PdfAnnotationTool.BRUSH_PEN) 0.35 else 0.18
                ).toFloat().coerceIn(0f, 1f),
                predictInk = obj.optBoolean("predictInk", true),
                areaErase = obj.optBoolean("areaErase",false),
                nibAngle = obj.optDouble("nibAngle",45.0).toFloat().coerceIn(0f,180f),
                nibContrast = obj.optDouble("nibContrast",0.0).toFloat().coerceIn(0f,1f),
                inkFlow = obj.optDouble("inkFlow",1.0).toFloat().coerceIn(.25f,1f),
                pressureGain = obj.optDouble("pressureGain",1.0).toFloat().coerceIn(.5f,2f),
                eraseHighlightsOnly = obj.optBoolean("eraseHighlightsOnly", false),
                returnAfterErase = obj.optBoolean("returnAfterErase", false),
                rectangularLasso = obj.optBoolean("rectangularLasso", false),
                pattern = InkPattern.entries.firstOrNull { it.name == obj.optString("pattern") } ?: InkPattern.SOLID,
                dashLength = obj.optDouble("dashLength", 4.0).toFloat().coerceIn(1f,12f),
                dashGap = obj.optDouble("dashGap", 3.0).toFloat().coerceIn(1f,12f),
                lassoMask = obj.optInt("lassoMask", 15),
                laserTrail = obj.optBoolean("laserTrail", true),
                fadeMillis = obj.optLong("fadeMillis", 1450L).coerceIn(250L, 5000L),
                snapOnRelease = obj.optBoolean("snapOnRelease", true),
                autoShapeEnabled = obj.optBoolean(
                    "autoShape",
                    tool == PdfAnnotationTool.HIGHLIGHTER || tool == PdfAnnotationTool.SHAPE_TOOL
                )
            )
        }
    }
}

/**
 * User-created custom favorite pen preset (e.g. "Red Exam Fineliner 1.2pt", "Blue Lecture Fountain 2.4pt").
 */
data class CustomPenPreset(
    val id: String = "preset_${UUID.randomUUID().toString().replace("-", "").take(8)}",
    val name: String,
    val settings: PenToolSettings
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("settings", settings.toJsonObject())
    }

    companion object {
        fun fromJson(obj: JSONObject): CustomPenPreset? {
            val settingsObj = obj.optJSONObject("settings") ?: return null
            val settings = PenToolSettings.fromJsonObject(settingsObj)
            val name = obj.optString("name", "").ifBlank { settings.tool.titleAr }
            return CustomPenPreset(
                id = obj.optString("id", "").ifBlank {
                    "preset_${UUID.randomUUID().toString().replace("-", "").take(8)}"
                },
                name = name,
                settings = settings
            )
        }

        fun encodeList(presets: List<CustomPenPreset>): String {
            val arr = JSONArray()
            presets.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun decodeList(json: String): List<CustomPenPreset> {
            if (json.isBlank()) return defaultPresets()
            return runCatching {
                val arr = JSONArray(json)
                val out = ArrayList<CustomPenPreset>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    fromJson(obj)?.let { out.add(it) }
                }
                if (out.isEmpty()) defaultPresets() else out
            }.getOrDefault(defaultPresets())
        }

        fun defaultPresets(): List<CustomPenPreset> = listOf(
            CustomPenPreset(
                id = "default_blue_fountain",
                name = "حبر أزرق",
                settings = PenToolSettings(
                    tool = PdfAnnotationTool.FOUNTAIN_PEN,
                    colorArgb = 0xFF1E3A8AL,
                    strokeWidthDp = 2.2f,
                    opacity = 0.96f,
                    pressureSensitive = true,
                    stabilization = 0.35f
                )
            ),
            CustomPenPreset(
                id = "default_red_fineliner",
                name = "أحمر مهم",
                settings = PenToolSettings(
                    tool = PdfAnnotationTool.TECHNICAL_PEN,
                    colorArgb = 0xFFD32F2FL,
                    strokeWidthDp = 1.4f,
                    opacity = 1.0f,
                    pressureSensitive = false,
                    stabilization = 0.25f
                )
            ),
            CustomPenPreset(
                id = "default_yellow_hl",
                name = "تظليل أصفر",
                settings = PenToolSettings(
                    tool = PdfAnnotationTool.HIGHLIGHTER,
                    colorArgb = 0xFFFACC15L,
                    strokeWidthDp = 13.0f,
                    opacity = 0.35f,
                    pressureSensitive = false,
                    autoShapeEnabled = true
                )
            )
        )
    }
}

/**
 * Normalized point relative to page width and height; ink x may lie in the side workspace, y remains [0..1], with optional stylus pressure
 * `[0.15 .. 1.6]` and stylus tilt `[0.0 .. 1.0]` (`0` = vertical, `1` = strongly tilted for shading).
 */
data class NormalizedStrokePoint(
    val x: Float,
    val y: Float,
    val pressure: Float = 1.0f,
    val tilt: Float = 0.0f
) {
    fun clamped(): NormalizedStrokePoint = NormalizedStrokePoint(
        x = PdfInkWorkspace.clampX(x),
        y = y.coerceIn(0f, 1f),
        pressure = pressure.coerceIn(0.15f, 1.6f),
        tilt = tilt.coerceIn(0f, 1f)
    )
}

internal const val IMAGE_NOTE_MARKER = "scholar_image_v1"
internal const val PAGE_BOOKMARK_MARKER = "knowra_page_bookmark_v1"
internal const val CUSTOM_LAYER_MARKER = "knowra_custom_layer_v1"

internal fun customInkLayer(subjectId: String, documentId: String, name: String): PdfPageAnnotation =
    PdfPageAnnotation(id = "layer_${UUID.randomUUID().toString().replace("-", "").take(16)}",
        subjectId = subjectId, pdfFileId = documentId, pageNumber = 1, noteTitle = CUSTOM_LAYER_MARKER,
        anchoredText = name.trim().take(60), points = emptyList())

internal fun validCustomLayerId(raw: String): String =
    raw.takeIf { it.matches(Regex("layer_[a-f0-9]{16}")) }.orEmpty()

internal val PdfPageAnnotation.isInkLayerDefinition: Boolean
    get() = noteTitle == CUSTOM_LAYER_MARKER && points.isEmpty() && anchoredText.isNotBlank() && validCustomLayerId(id).isNotBlank()

internal val PdfPageAnnotation.isReaderMetadata: Boolean
    get() = isPageBookmark || isReaderMedia || isInkLayerDefinition

internal fun pageBookmark(subjectId: String, documentId: String, page: Int): PdfPageAnnotation =
    PdfPageAnnotation(id = "bookmark_${documentId}_$page", subjectId = subjectId,
        pdfFileId = documentId, pageNumber = page, noteTitle = PAGE_BOOKMARK_MARKER, points = emptyList())

internal enum class PdfInkLayer(val ar: String, val en: String) {
    INK("الكتابة والأشكال", "Ink & shapes"),
    HIGHLIGHTS("التظليل", "Highlights"),
    NOTES("النص والملاحظات", "Text & notes"),
    IMAGES("الصور", "Images");

    companion object {
        fun of(annotation: PdfPageAnnotation): PdfInkLayer = when {
            annotation.isInlineImage -> IMAGES
            annotation.isStickyNote || annotation.textOverlay.isNotBlank() -> NOTES
            annotation.tool in PdfAnnotationTool.HIGHLIGHT_FAMILY || annotation.isUnderlineMarkup || annotation.isStrikethroughMarkup -> HIGHLIGHTS
            else -> INK
        }
    }
}

/** Sticky-note text styling is stored in the existing noteTitle string, like text-note styles.
 * Legacy titles remain unmodified and use the original dark text color. */
internal object StickyNoteStyle {
    const val DEFAULT_TEXT_COLOR = 0xff24221dL
    private const val PREFIX = "knowra_sticky_ink_v1:"
    private fun encodedColor(value: String): Long? {
        if (!value.startsWith(PREFIX)) return null
        val hex = value.removePrefix(PREFIX).substringBefore(':')
        if (hex.length != 8 || ':' !in value.removePrefix(PREFIX)) return null
        return hex.toLongOrNull(16)?.takeIf { it ushr 24 == 0xffL }
    }
    fun title(value: String): String =
        if (encodedColor(value) != null) value.removePrefix(PREFIX).substringAfter(':') else value
    fun textColor(value: String): Long = encodedColor(value) ?: DEFAULT_TEXT_COLOR
    fun encode(title: String, color: Long): String =
        if (color == DEFAULT_TEXT_COLOR) title else PREFIX + (color and 0xffffffffL).toString(16).padStart(8, '0') + ":" + title
}

/** Persistent document-relative annotation on a specific PDF page. */
data class PdfPageAnnotation(
    val id: String = "ann_${UUID.randomUUID().toString().replace("-", "").take(12)}",
    val subjectId: String,
    val pdfFileId: String,
    val pageNumber: Int, // 1-based
    val tool: PdfAnnotationTool = PdfAnnotationTool.STANDARD_PEN,
    val colorArgb: Long = tool.defaultColorArgb,
    val strokeWidthNormalized: Float = tool.defaultWidthNorm,
    val opacity: Float = tool.defaultOpacity,
    val pressureSensitive: Boolean = tool.supportsPressure,
    val points: List<NormalizedStrokePoint> = emptyList(),
    val isUnderlineMarkup: Boolean = false,
    val isStrikethroughMarkup: Boolean = false,
    val isStickyNote: Boolean = false,
    val noteTitle: String = "",
    val anchoredText: String = "",
    val textOverlay: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val customLayerId: String = "",
    val pattern: InkPattern = InkPattern.SOLID,
    val dashLength: Float = 4f,
    val dashGap: Float = 3f
) {
    constructor(
        id: String = "ann_${UUID.randomUUID().toString().replace("-", "").take(12)}",
        subjectId: String,
        pdfFileId: String,
        pageNumber: Int,
        toolType: PdfAnnotationTool,
        colorArgb: Long,
        strokeWidthNorm: Float,
        opacity: Float,
        points: List<NormalizedStrokePoint>,
        isUnderlineMarkup: Boolean = false,
        isStrikethroughMarkup: Boolean = false,
        isStickyNote: Boolean = false,
        noteTitle: String = "",
        anchoredText: String = "",
        textSnippet: String = "",
        createdAtMillis: Long = System.currentTimeMillis(),
        updatedAtMillis: Long = System.currentTimeMillis()
    ) : this(
        id = id,
        subjectId = subjectId,
        pdfFileId = pdfFileId,
        pageNumber = pageNumber,
        tool = toolType,
        colorArgb = colorArgb,
        strokeWidthNormalized = strokeWidthNorm,
        opacity = opacity,
        pressureSensitive = toolType.supportsPressure,
        points = points,
        isUnderlineMarkup = isUnderlineMarkup,
        isStrikethroughMarkup = isStrikethroughMarkup,
        isStickyNote = isStickyNote,
        noteTitle = noteTitle,
        anchoredText = anchoredText,
        textOverlay = textSnippet,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    val strokeWidthNorm: Float
        get() = strokeWidthNormalized

    val textSnippet: String
        get() = textOverlay

    val isAnchoredHighlightMarkup: Boolean
        get() = tool == PdfAnnotationTool.HIGHLIGHTER &&
            !isUnderlineMarkup &&
            !isStrikethroughMarkup &&
            !isStickyNote &&
            textOverlay.isBlank() &&
            anchoredText.isNotBlank() &&
            points.size >= 2

    val isMultiSegmentLineMarkup: Boolean
        get() = points.size >= 2 &&
            points.size % 2 == 0 &&
            (isUnderlineMarkup || isStrikethroughMarkup || isAnchoredHighlightMarkup)

    val isInlineImage: Boolean get() = noteTitle == IMAGE_NOTE_MARKER && anchoredText.isNotBlank()
    val isPageBookmark: Boolean get() = noteTitle == PAGE_BOOKMARK_MARKER && points.isEmpty() && anchoredText.isBlank()

    val boundingBox: NormalizedPdfRect
        get() = computeBoundingBox()

    fun computeBoundingBox(): NormalizedPdfRect {
        if (points.isEmpty()) return NormalizedPdfRect(0f, 0f, 0.02f, 0.02f)
        if (isStickyNote && points.size >= 2) {
            val a = points.first()
            val b = points.last()
            val w = kotlin.math.abs(b.x - a.x).coerceIn(.045f, 1f)
            val h = kotlin.math.abs(b.y - a.y).coerceIn(.035f, 1f)
            return NormalizedPdfRect(minOf(a.x,b.x).coerceIn(0f,1f-w), minOf(a.y,b.y).coerceIn(0f,1f-h), w,h)
        }
        if (isStickyNote || textOverlay.isNotBlank()) {
            val p = points.first()
            val w = if (isStickyNote) .24f else 0.24f
            val h = if (isStickyNote) .145f else 0.09f
            val x = (p.x - w * 0.2f).coerceIn(0f, 1f - w)
            val y = (p.y - h * 0.2f).coerceIn(0f, 1f - h)
            return NormalizedPdfRect(x, y, w, h)
        }
        var minX = Float.POSITIVE_INFINITY
        var minY = 1f
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = 0f
        for (p in points) {
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
        }
        // Image points already describe the frame. Ink padding would grow it on each edit.
        if (isInlineImage && maxX > minX && maxY > minY) {
            return NormalizedPdfRect(minX, minY, maxX - minX, maxY - minY)
        }
        val pad = (strokeWidthNormalized * 0.6f).coerceAtLeast(0.004f)
        val hasMarginInk = minX < 0f || maxX > 1f
        val leftLimit = if (hasMarginInk) -PdfInkWorkspace.SIDE else 0f
        val rightLimit = if (hasMarginInk) 1f + PdfInkWorkspace.SIDE else 1f
        val x = (minX - pad).coerceIn(leftLimit, rightLimit - .02f)
        val y = (minY - pad).coerceIn(0f, 0.98f)
        val w = ((maxX + pad) - x).coerceIn(0.015f, rightLimit - x)
        val h = ((maxY + pad) - y).coerceIn(0.01f, 1f - y)
        return NormalizedPdfRect(x, y, w, h)
    }

    fun translated(dx: Float, dy: Float): PdfPageAnnotation = translatedBy(dx, dy)

    fun translatedBy(dxNorm: Float, dyNorm: Float): PdfPageAnnotation = copy(
        points = points.map { p ->
            NormalizedStrokePoint(
                x = if (isInlineImage || isStickyNote || textOverlay.isNotBlank()) (p.x + dxNorm).coerceIn(0f, 1f) else PdfInkWorkspace.clampX(p.x + dxNorm),
                y = (p.y + dyNorm).coerceIn(0f, 1f),
                pressure = p.pressure,
                tilt = p.tilt
            )
        },
        updatedAtMillis = System.currentTimeMillis()
    )

    fun scaled(
        pivot: NormalizedPdfRect,
        scaleX: Float,
        scaleY: Float
    ): PdfPageAnnotation {
        val factor = ((scaleX + scaleY) * 0.5f).coerceIn(0.5f, 2.2f)
        return copy(
            strokeWidthNormalized = (strokeWidthNormalized * factor).coerceIn(0.001f, 0.055f),
            points = points.map { p ->
                NormalizedStrokePoint(
                    x = if (isInlineImage || isStickyNote || textOverlay.isNotBlank()) (pivot.x + (p.x - pivot.x) * scaleX).coerceIn(0f, 1f) else PdfInkWorkspace.clampX(pivot.x + (p.x - pivot.x) * scaleX),
                    y = (pivot.y + (p.y - pivot.y) * scaleY).coerceIn(0f, 1f),
                    pressure = p.pressure,
                    tilt = p.tilt
                )
            },
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    fun scaledWithinSelection(
        oldBounds: NormalizedPdfRect,
        newBounds: NormalizedPdfRect
    ): PdfPageAnnotation {
        val safeOldW = oldBounds.width.coerceAtLeast(0.005f)
        val safeOldH = oldBounds.height.coerceAtLeast(0.005f)
        val scaleFactor = ((newBounds.width / safeOldW) + (newBounds.height / safeOldH)) * 0.5f
        return copy(
            strokeWidthNormalized = (strokeWidthNormalized * scaleFactor.coerceIn(0.5f, 2.2f)).coerceIn(0.001f, 0.055f),
            points = points.map { p ->
                val relX = ((p.x - oldBounds.x) / safeOldW).coerceIn(0f, 1f)
                val relY = ((p.y - oldBounds.y) / safeOldH).coerceIn(0f, 1f)
                NormalizedStrokePoint(
                    x = if (isInlineImage || isStickyNote || textOverlay.isNotBlank()) (newBounds.x + relX * newBounds.width).coerceIn(0f, 1f) else PdfInkWorkspace.clampX(newBounds.x + relX * newBounds.width),
                    y = (newBounds.y + relY * newBounds.height).coerceIn(0f, 1f),
                    pressure = p.pressure,
                    tilt = p.tilt
                )
            },
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    fun encodePointsJson(): String {
        val arr = JSONArray()
        for (pt in points) {
            val ptArr = JSONArray()
                .put((pt.x * 10000f).toInt() / 10000.0)
                .put((pt.y * 10000f).toInt() / 10000.0)
                .put((pt.pressure * 100f).toInt() / 100.0)
            if (pt.tilt > 0.01f) {
                ptArr.put((pt.tilt * 100f).toInt() / 100.0)
            }
            arr.put(ptArr)
        }
        return arr.toString()
    }

    companion object {
        fun decodePointsJson(json: String): List<NormalizedStrokePoint> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                val list = ArrayList<NormalizedStrokePoint>(arr.length())
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONArray(i)
                    if (item != null && item.length() >= 2) {
                        list.add(
                            NormalizedStrokePoint(
                                x = item.optDouble(0, 0.0).toFloat(),
                                y = item.optDouble(1, 0.0).toFloat(),
                                pressure = item.optDouble(2, 1.0).toFloat(),
                                tilt = item.optDouble(3, 0.0).toFloat()
                            ).clamped()
                        )
                    } else {
                        val obj = arr.optJSONObject(i)
                        if (obj != null) {
                            list.add(
                                NormalizedStrokePoint(
                                    x = obj.optDouble("x", 0.0).toFloat(),
                                    y = obj.optDouble("y", 0.0).toFloat(),
                                    pressure = obj.optDouble("p", 1.0).toFloat(),
                                    tilt = obj.optDouble("t", 0.0).toFloat()
                                ).clamped()
                            )
                        }
                    }
                }
                list
            }.getOrDefault(emptyList())
        }
    }
}

/**
 * Ephemeral Laser Pointer trail that automatically fades out and is NEVER persisted to disk or PDF.
 */
data class TemporaryLaserStroke(
    val id: String = UUID.randomUUID().toString(),
    val pageNumber: Int,
    val points: List<NormalizedStrokePoint>,
    val finishedAtMillis: Long = System.currentTimeMillis(),
    val style: PenToolSettings = PenToolSettings(PdfAnnotationTool.LASER_POINTER)
) {
    val lastUpdatedMillis: Long
        get() = finishedAtMillis

    fun computeAlpha(nowMillis: Long): Float {
        val elapsed = (nowMillis - finishedAtMillis).coerceAtLeast(0L)
        if (elapsed >= style.fadeMillis) return 0f
        return (1f - (elapsed.toFloat() / style.fadeMillis)).coerceIn(0f, 1f)
    }

    fun isExpired(nowMillis: Long): Boolean = computeAlpha(nowMillis) <= 0.01f
}

/**
 * Active Lasso selection state on a page, supporting move, resize, and delete of selected annotations.
 */
data class LassoSelectionState(
    val pageNumber: Int,
    val lassoPolygon: List<NormalizedStrokePoint>,
    val selectedAnnotationIds: Set<String>,
    val selectionBounds: NormalizedPdfRect? = null
)

/**
 * Pure-Kotlin geometry engine for stroke hit-testing, partial stroke erasing/splitting,
 * and freeform Lasso polygon selection.
 */
object PdfAnnotationGeometry {

    fun hitTestTapAnnotation(
        annotations: List<PdfPageAnnotation>,
        tapX: Float,
        tapY: Float
    ): PdfPageAnnotation? {
        val pt = NormalizedStrokePoint(tapX.coerceIn(0f, 1f), tapY.coerceIn(0f, 1f))
        // Prioritize sticky notes and text notes first (top-most first)
        for (i in annotations.indices.reversed()) {
            val ann = annotations[i]
            if (ann.isInlineImage || ann.isStickyNote || ann.textOverlay.isNotBlank()) {
                val box = ann.computeBoundingBox()
                val padX = 0.018f
                val padY = 0.016f
                if (pt.x in (box.x - padX)..(box.x + box.width + padX) &&
                    pt.y in (box.y - padY)..(box.y + box.height + padY)
                ) {
                    return ann
                }
            }
        }
        // Then text markups (highlight / underline / strikethrough)
        for (i in annotations.indices.reversed()) {
            val ann = annotations[i]
            if (ann.isMultiSegmentLineMarkup && hitsStroke(ann, pt, eraserRadiusNorm = 0.018f)) {
                return ann
            }
        }
        return null
    }

    fun hitTestStroke(
        annotation: PdfPageAnnotation,
        testX: Float,
        testY: Float,
        radiusNorm: Float = 0.026f
    ): Boolean = hitsStroke(
        annotation = annotation,
        eraserPoint = NormalizedStrokePoint(testX, testY),
        eraserRadiusNorm = radiusNorm
    )

    /**
     * Checks if any segment or vertex of [annotation] is within [eraserRadiusNorm] of [eraserPoint].
     */
    fun hitsStroke(
        annotation: PdfPageAnnotation,
        eraserPoint: NormalizedStrokePoint,
        eraserRadiusNorm: Float = 0.026f
    ): Boolean {
        val pts = annotation.points
        if (annotation.isInlineImage || annotation.isStickyNote || annotation.textOverlay.isNotBlank()) {
            val box = annotation.computeBoundingBox()
            return eraserPoint.x in (box.x - eraserRadiusNorm)..(box.x + box.width + eraserRadiusNorm) &&
                eraserPoint.y in (box.y - eraserRadiusNorm)..(box.y + box.height + eraserRadiusNorm)
        }
        if (pts.isEmpty()) return false
        val threshold = eraserRadiusNorm + annotation.strokeWidthNormalized * 0.55f
        if (annotation.isMultiSegmentLineMarkup) {
            var i = 0
            while (i + 1 < pts.size) {
                if (distancePointToSegment(eraserPoint, pts[i], pts[i + 1]) <= threshold) {
                    return true
                }
                i += 2
            }
            return false
        }
        if (pts.size == 1) {
            return hypot(pts[0].x - eraserPoint.x, pts[0].y - eraserPoint.y) <= threshold
        }
        for (i in 0 until pts.lastIndex) {
            if (distancePointToSegment(eraserPoint, pts[i], pts[i + 1]) <= threshold) {
                return true
            }
        }
        return false
    }

    /**
     * Partial stroke erasing overload for a single eraser point `(eraserX, eraserY)`.
     */
    fun erasePartially(
        annotation: PdfPageAnnotation,
        eraserX: Float,
        eraserY: Float,
        eraserRadiusNorm: Float = 0.022f
    ): List<PdfPageAnnotation> = erasePartially(
        annotation = annotation,
        eraserPoints = listOf(NormalizedStrokePoint(eraserX, eraserY)),
        eraserRadiusNorm = eraserRadiusNorm
    )

    /**
     * Partial stroke erasing: removes points of [annotation] that fall within [eraserRadiusNorm]
     * of [eraserPoints] and splits the remaining points into 0, 1, or multiple contiguous sub-strokes.
     */
    fun erasePartially(
        annotation: PdfPageAnnotation,
        eraserPoints: List<NormalizedStrokePoint>,
        eraserRadiusNorm: Float = 0.022f
    ): List<PdfPageAnnotation> {
        if (annotation.isStickyNote || eraserPoints.isEmpty() || annotation.points.isEmpty()) return listOf(annotation)
        if (annotation.isInlineImage || annotation.textOverlay.isNotBlank() || annotation.isMultiSegmentLineMarkup) {
            val hit = eraserPoints.any { ep -> hitsStroke(annotation, ep, eraserRadiusNorm) }
            return if (hit) emptyList() else listOf(annotation)
        }
        val threshold = (eraserRadiusNorm + annotation.strokeWidthNormalized * 0.45f).coerceAtLeast(0.012f)

        // Subdivide long segments first so erasing through the middle of a straight line splits cleanly
        val densePoints = densifyPoints(annotation.points, maxStepNorm = 0.010f)
        val keptRuns = mutableListOf<MutableList<NormalizedStrokePoint>>()
        var currentRun = mutableListOf<NormalizedStrokePoint>()
        var anyErased = false

        for (pt in densePoints) {
            val hit = eraserPoints.any { ep ->
                hypot(pt.x - ep.x, pt.y - ep.y) <= threshold
            }
            if (hit) {
                anyErased = true
                if (currentRun.size >= 2) {
                    keptRuns.add(currentRun)
                }
                currentRun = mutableListOf()
            } else {
                currentRun.add(pt)
            }
        }
        if (currentRun.size >= 2) {
            keptRuns.add(currentRun)
        }

        if (!anyErased) return listOf(annotation)
        val now = System.currentTimeMillis()
        return keptRuns.mapIndexed { idx, run ->
            annotation.copy(
                id = if (idx == 0) annotation.id else "ann_${UUID.randomUUID().toString().replace("-", "").take(12)}",
                points = run,
                updatedAtMillis = now
            )
        }
    }

    private fun densifyPoints(
        points: List<NormalizedStrokePoint>,
        maxStepNorm: Float
    ): List<NormalizedStrokePoint> {
        if (points.size < 2) return points
        val out = ArrayList<NormalizedStrokePoint>(points.size * 2)
        out.add(points.first())
        for (i in 0 until points.lastIndex) {
            val a = points[i]
            val b = points[i + 1]
            val dist = hypot(b.x - a.x, b.y - a.y)
            if (dist > maxStepNorm) {
                val steps = (dist / maxStepNorm).toInt().coerceIn(2, 24)
                for (s in 1 until steps) {
                    val t = s.toFloat() / steps.toFloat()
                    out.add(
                        NormalizedStrokePoint(
                            x = a.x + (b.x - a.x) * t,
                            y = a.y + (b.y - a.y) * t,
                            pressure = a.pressure + (b.pressure - a.pressure) * t,
                            tilt = a.tilt + (b.tilt - a.tilt) * t
                        )
                    )
                }
            }
            out.add(b)
        }
        return out
    }

    /**
     * Returns true when [annotation] has at least 40% of its points (or its center) inside the
     * freeform closed [lassoPolygon].
     */
    fun isAnnotationSelectedByLasso(
        annotation: PdfPageAnnotation,
        lassoPolygon: List<NormalizedStrokePoint>
    ): Boolean {
        if (lassoPolygon.size < 3 || annotation.points.isEmpty()) return false
        val insideCount = annotation.points.count { pt -> isPointInPolygon(pt, lassoPolygon) }
        if (insideCount * 2 >= annotation.points.size.coerceAtLeast(1)) return true
        val box = annotation.computeBoundingBox()
        return isPointInPolygon(NormalizedStrokePoint(box.x + box.width / 2f, box.centerY), lassoPolygon)
    }

    fun isPointInPolygon(
        point: NormalizedStrokePoint,
        polygon: List<NormalizedStrokePoint>
    ): Boolean {
        var inside = false
        var j = polygon.lastIndex
        for (i in polygon.indices) {
            val pi = polygon[i]
            val pj = polygon[j]
            val intersects = ((pi.y > point.y) != (pj.y > point.y)) &&
                (point.x < (pj.x - pi.x) * (point.y - pi.y) / ((pj.y - pi.y).let { if (kotlin.math.abs(it) < 1e-6f) 1e-6f else it }) + pi.x)
            if (intersects) inside = !inside
            j = i
        }
        return inside
    }

    private fun distancePointToSegment(
        p: NormalizedStrokePoint,
        a: NormalizedStrokePoint,
        b: NormalizedStrokePoint
    ): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq <= 1e-7f) return hypot(p.x - a.x, p.y - a.y)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
        val projX = a.x + t * dx
        val projY = a.y + t * dy
        return hypot(p.x - projX, p.y - projY)
    }

    fun unionAnnotationBounds(annotations: List<PdfPageAnnotation>): NormalizedPdfRect? =
        annotations.takeIf { it.isNotEmpty() }?.map { it.computeBoundingBox() }?.let { boxes ->
            if (boxes.all { it.x >= 0f && it.x + it.width <= 1f }) {
                NormalizedPdfRect.unionAll(boxes)
            } else {
                val x = boxes.minOf { it.x }
                val y = boxes.minOf { it.y }
                NormalizedPdfRect(x, y, boxes.maxOf { it.x + it.width } - x, boxes.maxOf { it.y + it.height } - y)
            }
        }
}
