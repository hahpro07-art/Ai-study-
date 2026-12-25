package com.example.domain.office

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor

/**
 * Shared immutable visual models for offline PowerPoint (PPTX), Word (DOCX),
 * and Excel (XLSX) document rendering inside ScholarAI.
 */
object OfficeColorUtil {
    fun parseHexColor(raw: String?, fallback: Int? = null): Int? {
        if (raw.isNullOrBlank()) return fallback
        val clean = raw.trim().removePrefix("#").uppercase()
        return runCatching {
            when (clean.length) {
                6 -> AndroidColor.parseColor("#$clean")
                8 -> AndroidColor.parseColor("#$clean")
                else -> fallback
            }
        }.getOrDefault(fallback)
    }

    fun applyTintOrShade(baseColor: Int, lumModPct: Float? = null, lumOffPct: Float? = null, tintPct: Float? = null, shadePct: Float? = null): Int {
        var r = AndroidColor.red(baseColor) / 255f
        var g = AndroidColor.green(baseColor) / 255f
        var b = AndroidColor.blue(baseColor) / 255f
        val a = AndroidColor.alpha(baseColor)

        if (tintPct != null) {
            val t = tintPct.coerceIn(0f, 1f)
            r = r * t + (1f - t)
            g = g * t + (1f - t)
            b = b * t + (1f - t)
        }
        if (shadePct != null) {
            val s = shadePct.coerceIn(0f, 1f)
            r *= s
            g *= s
            b *= s
        }
        if (lumModPct != null || lumOffPct != null) {
            val mod = lumModPct ?: 1f
            val off = lumOffPct ?: 0f
            r = (r * mod + off).coerceIn(0f, 1f)
            g = (g * mod + off).coerceIn(0f, 1f)
            b = (b * mod + off).coerceIn(0f, 1f)
        }
        return AndroidColor.argb(
            a,
            (r * 255f).toInt().coerceIn(0, 255),
            (g * 255f).toInt().coerceIn(0, 255),
            (b * 255f).toInt().coerceIn(0, 255)
        )
    }
}

// ---------- PowerPoint (PPTX) Models ----------

enum class OfficeTextAlign { START, CENTER, END, JUSTIFY }

data class PptxThemePalette(
    val colors: Map<String, Int> = defaultColors()
) {
    fun resolve(schemeKey: String?): Int? {
        if (schemeKey.isNullOrBlank()) return null
        return when (schemeKey) {
            "tx1" -> colors["dk1"] ?: AndroidColor.BLACK
            "bg1" -> colors["lt1"] ?: AndroidColor.WHITE
            "tx2" -> colors["dk2"] ?: AndroidColor.parseColor("#1F2937")
            "bg2" -> colors["lt2"] ?: AndroidColor.parseColor("#F1F5F9")
            else -> colors[schemeKey]
        }
    }

    companion object {
        fun defaultColors(): Map<String, Int> = mapOf(
            "dk1" to AndroidColor.parseColor("#0F172A"),
            "lt1" to AndroidColor.WHITE,
            "dk2" to AndroidColor.parseColor("#1E3A5F"),
            "lt2" to AndroidColor.parseColor("#E2E8F0"),
            "accent1" to AndroidColor.parseColor("#2563EB"),
            "accent2" to AndroidColor.parseColor("#0EA5E9"),
            "accent3" to AndroidColor.parseColor("#10B981"),
            "accent4" to AndroidColor.parseColor("#F59E0B"),
            "accent5" to AndroidColor.parseColor("#8B5CF6"),
            "accent6" to AndroidColor.parseColor("#EC4899"),
            "hlink" to AndroidColor.parseColor("#1D4ED8"),
            "folHlink" to AndroidColor.parseColor("#7C3AED")
        )
    }
}

data class PptxBackground(
    val solidColor: Int = AndroidColor.WHITE,
    val gradientEndColor: Int? = null,
    val imageBitmap: Bitmap? = null
)

data class PptxTextRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val fontSizeSp: Float = 16f,
    val colorArgb: Int = AndroidColor.parseColor("#111827"),
    val fontFamily: String? = null
)

data class PptxParagraph(
    val runs: List<PptxTextRun>,
    val align: OfficeTextAlign = OfficeTextAlign.START,
    val isRtl: Boolean = false,
    val bullet: String? = null,
    val indentLevel: Int = 0,
    val spaceBeforePt: Float = 0f,
    val spaceAfterPt: Float = 2f,
    val lineSpacingMultiplier: Float = 1.18f,
    val marginLeftPt: Float = 0f,
    val hangingIndentPt: Float = 0f
)

enum class PptxShapeKind {
    RECT, ROUND_RECT, ELLIPSE, LINE, TRIANGLE, DIAMOND, RIGHT_ARROW, LEFT_ARROW, UP_ARROW, DOWN_ARROW, OTHER
}

data class PptxRectNorm(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float
)

data class PptxTableCell(
    val paragraphs: List<PptxParagraph>,
    val fillColorArgb: Int? = null,
    val borderColorArgb: Int? = null,
    val colSpan: Int = 1,
    val rowSpan: Int = 1,
    val isMergedContinuation: Boolean = false,
    val verticalAlign: String = "ctr"
)

sealed interface PptxSlideElement {
    val bounds: PptxRectNorm

    data class Shape(
        override val bounds: PptxRectNorm,
        val kind: PptxShapeKind = PptxShapeKind.RECT,
        val fillColorArgb: Int? = null,
        val gradientEndColorArgb: Int? = null,
        val strokeColorArgb: Int? = null,
        val strokeWidthPt: Float = 0f,
        val paragraphs: List<PptxParagraph> = emptyList(),
        val verticalCenter: Boolean = false,
        val verticalAlign: String = if (verticalCenter) "ctr" else "t",
        val insetLeftPt: Float = 7.2f,
        val insetTopPt: Float = 3.6f,
        val insetRightPt: Float = 7.2f,
        val insetBottomPt: Float = 3.6f,
        val fontScale: Float = 1f,
        val lineSpacingReduction: Float = 0f,
        val wrapText: Boolean = true,
        val rotationDeg: Float = 0f,
        val hasHeadArrow: Boolean = false,
        val hasTailArrow: Boolean = false,
        val cornerRadiusRatio: Float = 0.12f,
        val flipH: Boolean = false,
        val flipV: Boolean = false
    ) : PptxSlideElement

    data class Image(
        override val bounds: PptxRectNorm,
        val bitmap: Bitmap,
        val rotationDeg: Float = 0f,
        val cropLeft: Float = 0f,
        val cropTop: Float = 0f,
        val cropRight: Float = 0f,
        val cropBottom: Float = 0f,
        val flipH: Boolean = false,
        val flipV: Boolean = false
    ) : PptxSlideElement

    data class Table(
        override val bounds: PptxRectNorm,
        val rows: List<List<PptxTableCell>>,
        val columnWeights: List<Float> = emptyList(),
        val firstRowHeader: Boolean = false,
        val bandedRows: Boolean = false
    ) : PptxSlideElement

    data class Chart(
        override val bounds: PptxRectNorm,
        val title: String = "",
        val chartKind: String = "BAR", // BAR, LINE, PIE
        val categories: List<String> = emptyList(),
        val values: List<Float> = emptyList(),
        val seriesName: String = ""
    ) : PptxSlideElement
}

data class PptxSlide(
    val slideNumber: Int,
    val background: PptxBackground = PptxBackground(),
    val elements: List<PptxSlideElement> = emptyList(),
    val speakerNotes: String = ""
) {
    val inferredTitle: String
        get() = elements.filterIsInstance<PptxSlideElement.Shape>()
            .sortedBy { it.bounds.y }
            .firstNotNullOfOrNull { shape ->
                shape.paragraphs.firstOrNull()?.runs?.joinToString("") { it.text }?.trim()?.takeIf { it.isNotBlank() }
            }.orEmpty()
}

data class PptxPresentation(
    val slideWidthEmu: Long = 12_192_000L, // Standard 16:9 default (13.333 in)
    val slideHeightEmu: Long = 6_858_000L,
    val slides: List<PptxSlide> = emptyList(),
    val warningMessage: String? = null
) {
    val aspectRatio: Float
        get() = if (slideHeightEmu > 0L) {
            (slideWidthEmu.toFloat() / slideHeightEmu.toFloat()).coerceIn(0.6f, 2.5f)
        } else {
            16f / 9f
        }
}

// ---------- Word (DOCX) Models ----------

data class DocxRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val fontSizeSp: Float? = null,
    val colorArgb: Int? = null,
    val highlightArgb: Int? = null,
    val hyperlinkUrl: String? = null,
    val isSuperscript: Boolean = false,
    val isSubscript: Boolean = false,
    val isMonospace: Boolean = false
)

sealed interface DocxBlock {
    data class Paragraph(
        val runs: List<DocxRun>,
        val headingLevel: Int = 0, // 0 body, 1 title/h1, 2..6 subheadings
        val align: OfficeTextAlign = OfficeTextAlign.START,
        val isRtl: Boolean = false,
        val bulletPrefix: String? = null,
        val indentLevel: Int = 0,
        val shadingColorArgb: Int? = null,
        val hasLeftBorder: Boolean = false,
        val leftBorderColorArgb: Int? = null,
        val spaceBeforeDp: Float = 0f,
        val spaceAfterDp: Float = 0f,
        val lineSpacingMultiplier: Float = 1.48f,
        val leftIndentDp: Float = 0f
    ) : DocxBlock

    data class Image(
        val bitmap: Bitmap,
        val aspectRatio: Float = 1.6f
    ) : DocxBlock

    data class Table(
        val rows: List<List<DocxTableCell>>,
        val columnWeights: List<Float> = emptyList()
    ) : DocxBlock

    data class PageBreak(
        val pageIndexAfter: Int
    ) : DocxBlock
}

data class DocxTableCell(
    val paragraphs: List<DocxBlock.Paragraph>,
    val fillColorArgb: Int? = null,
    val colSpan: Int = 1,
    val rowSpan: Int = 1,
    val isHeader: Boolean = false,
    val images: List<DocxBlock.Image> = emptyList(),
    val isVerticalMergedContinuation: Boolean = false
)

data class DocxOutlineItem(
    val title: String,
    val headingLevel: Int,
    val blockIndex: Int
)

data class DocxDocument(
    val blocks: List<DocxBlock> = emptyList(),
    val warningMessage: String? = null,
    val headers: List<String> = emptyList(),
    val footers: List<String> = emptyList(),
    val pageWidthPt: Float = 595f,
    val pageHeightPt: Float = 842f,
    val marginTopPt: Float = 54f,
    val marginRightPt: Float = 54f,
    val marginBottomPt: Float = 54f,
    val marginLeftPt: Float = 54f
) {
    val outline: List<DocxOutlineItem>
        get() = blocks.mapIndexedNotNull { idx, block ->
            if (block is DocxBlock.Paragraph && block.headingLevel in 1..4) {
                val txt = block.runs.joinToString("") { it.text }.trim()
                if (txt.isNotBlank()) DocxOutlineItem(txt, block.headingLevel, idx) else null
            } else null
        }

    fun plainTextSummary(maxChars: Int = 12_000): String = buildString {
        for (block in blocks) {
            if (length >= maxChars) break
            when (block) {
                is DocxBlock.Paragraph -> {
                    val t = block.runs.joinToString("") { it.text }.trim()
                    if (t.isNotBlank()) appendLine(t)
                }
                is DocxBlock.Table -> {
                    block.rows.forEach { row ->
                        appendLine(row.joinToString(" | ") { cell ->
                            cell.paragraphs.joinToString(" ") { p -> p.runs.joinToString("") { it.text } }.trim()
                        })
                    }
                }
                is DocxBlock.Image, is DocxBlock.PageBreak -> Unit
            }
        }
    }.take(maxChars)
}

// ---------- Excel (XLSX) Models ----------

data class XlsxMergedRange(
    val startRow: Int,
    val startCol: Int,
    val endRow: Int,
    val endCol: Int
)

data class XlsxCell(
    val row: Int,
    val col: Int,
    val displayText: String,
    val rawValue: String = displayText,
    val isNumeric: Boolean = false,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val fillColorArgb: Int? = null,
    val textColorArgb: Int? = null,
    val align: OfficeTextAlign = OfficeTextAlign.START,
    val wrapText: Boolean = false,
    val isFormula: Boolean = false,
    val formulaText: String = "",
    val hasTopBorder: Boolean = false,
    val hasBottomBorder: Boolean = false,
    val hasLeftBorder: Boolean = false,
    val hasRightBorder: Boolean = false
)

data class XlsxSheet(
    val name: String,
    val rowCount: Int,
    val colCount: Int,
    val cells: Map<Long, XlsxCell>, // key = (row.toLong() shl 32) or col.toLong()
    val columnWidthsDp: Map<Int, Float> = emptyMap(),
    val rowHeightsDp: Map<Int, Float> = emptyMap(),
    val mergedRanges: List<XlsxMergedRange> = emptyList(),
    val wasTruncated: Boolean = false,
    val hiddenRows: Set<Int> = emptySet(),
    val hiddenCols: Set<Int> = emptySet(),
    val frozenRows: Int = 0,
    val frozenCols: Int = 0
) {
    fun cellAt(row: Int, col: Int): XlsxCell? = cells[cellKey(row, col)]

    companion object {
        fun cellKey(row: Int, col: Int): Long = (row.toLong() shl 32) or (col.toLong() and 0xFFFFFFFFL)

        fun columnLabel(index: Int): String {
            var n = index
            val sb = StringBuilder()
            do {
                sb.append(('A'.code + (n % 26)).toChar())
                n = n / 26 - 1
            } while (n >= 0)
            return sb.reverse().toString()
        }
    }
}

data class XlsxWorkbook(
    val sheets: List<XlsxSheet> = emptyList(),
    val warningMessage: String? = null
)
