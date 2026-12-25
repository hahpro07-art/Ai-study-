package com.example.domain.office

import android.graphics.Color as AndroidColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.StringReader
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipFile
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Pure-Kotlin offline Excel (.xlsx) visual parser.
 * Resolves OOXML theme colors + tints, indexed palette colors, custom number/date/currency/percentage
 * formats, cell borders, wrapText, formulas, custom row heights & column widths, hidden rows/cols,
 * merged cells, and frozen panes.
 */
object XlsxVisualParser {

    private const val MAX_ROWS = 500
    private const val MAX_COLS = 60
    private const val MAX_SHEETS = 30

    private data class FontStyle(
        val bold: Boolean = false,
        val italic: Boolean = false,
        val colorArgb: Int? = null
    )

    private data class BorderFlags(
        val top: Boolean = false,
        val bottom: Boolean = false,
        val left: Boolean = false,
        val right: Boolean = false
    )

    private data class CellXfStyle(
        val fontIdx: Int = 0,
        val fillIdx: Int = 0,
        val borderIdx: Int = 0,
        val numFmtId: Int = 0,
        val align: OfficeTextAlign = OfficeTextAlign.START,
        val wrapText: Boolean = false
    )

    private data class XlsxStyles(
        val fonts: List<FontStyle> = emptyList(),
        val fills: List<Int?> = emptyList(),
        val borders: List<BorderFlags> = emptyList(),
        val cellXfs: List<CellXfStyle> = emptyList(),
        val customNumFmts: Map<Int, String> = emptyMap()
    )

    suspend fun parse(file: File, useCache: Boolean = true): XlsxWorkbook = withContext(Dispatchers.IO) {
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        if (!file.exists() || file.length() < 20L) {
            OfficeDocumentCache.invalidateFile(file)
            return@withContext XlsxWorkbook(warningMessage = "Excel file is missing or empty.")
        }
        if (useCache) {
            OfficeDocumentCache.getXlsx(file)?.let { return@withContext it }
        }
        val startNs = System.nanoTime()
        try {
            val result = ZipFile(file).use { zip ->
                val themePalette = parseThemePalette(zip)
                val sharedStrings = parseSharedStrings(zip)
                val styles = parseStyles(zip, themePalette)
                val sheetEntries = resolveSheets(zip).take(MAX_SHEETS)

                val sheets = sheetEntries.map { (sheetName, sheetPath) ->
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    parseSheet(zip, sheetName, sheetPath, sharedStrings, styles)
                }
                XlsxWorkbook(sheets = sheets)
            }
            if (useCache && result.sheets.isNotEmpty()) {
                OfficeDocumentCache.putXlsx(file, result)
            }
            com.example.core.PerformanceMonitor.recordCategoryMs(
                "office_parse_xlsx",
                (System.nanoTime() - startNs) / 1_000_000L,
                slowThresholdMs = 450L
            )
            result
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            OfficeDocumentCache.invalidateFile(file)
            XlsxWorkbook(warningMessage = e.message ?: "Unable to parse XLSX file.")
        }
    }

    private fun parseThemePalette(zip: ZipFile): List<Int> {
        // Standard OOXML Excel index order: 0=lt1, 1=dk1, 2=lt2, 3=dk2, 4..9=accent1..accent6
        val defaults = mutableListOf(
            AndroidColor.WHITE,
            AndroidColor.BLACK,
            AndroidColor.parseColor("#E7E6E6"),
            AndroidColor.parseColor("#44546A"),
            AndroidColor.parseColor("#4472C4"),
            AndroidColor.parseColor("#ED7D31"),
            AndroidColor.parseColor("#A5A5A5"),
            AndroidColor.parseColor("#FFC000"),
            AndroidColor.parseColor("#5B9BD5"),
            AndroidColor.parseColor("#70AD47")
        )
        val themePath = zip.entries().asSequence().map { it.name }
            .firstOrNull { it.matches(Regex("^xl/theme/theme\\d+\\.xml$", RegexOption.IGNORE_CASE)) }
            ?: return defaults
        val xml = readEntryText(zip, themePath) ?: return defaults
        val keyToIndex = mapOf(
            "lt1" to 0, "dk1" to 1, "lt2" to 2, "dk2" to 3,
            "accent1" to 4, "accent2" to 5, "accent3" to 6, "accent4" to 7, "accent5" to 8, "accent6" to 9
        )
        runCatching {
            val parser = newParser(xml)
            var event = parser.eventType
            var insideClr = false
            var currentKey: String? = null
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = localName(parser.name)
                        when {
                            tag == "clrScheme" -> insideClr = true
                            insideClr && currentKey == null && tag in keyToIndex -> currentKey = tag
                            insideClr && currentKey != null && tag == "srgbClr" -> {
                                OfficeColorUtil.parseHexColor(parser.getAttributeValue(null, "val"))?.let { c ->
                                    keyToIndex[currentKey]?.let { defaults[it] = c }
                                }
                            }
                            insideClr && currentKey != null && tag == "sysClr" -> {
                                OfficeColorUtil.parseHexColor(parser.getAttributeValue(null, "lastClr"))?.let { c ->
                                    keyToIndex[currentKey]?.let { defaults[it] = c }
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = localName(parser.name)
                        if (tag == "clrScheme") insideClr = false
                        else if (tag == currentKey) currentKey = null
                    }
                }
                event = parser.next()
            }
        }
        return defaults
    }

    private fun resolveSheets(zip: ZipFile): List<Pair<String, String>> {
        val wbRels = parseRelationships(zip, "xl/_rels/workbook.xml.rels")
        val wbXml = readEntryText(zip, "xl/workbook.xml")
        val resolved = mutableListOf<Pair<String, String>>()
        if (wbXml != null) {
            runCatching {
                val parser = newParser(wbXml)
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG && localName(parser.name) == "sheet") {
                        val name = parser.getAttributeValue(null, "name").orEmpty().ifBlank { "Sheet ${resolved.size + 1}" }
                        val rId = (0 until parser.attributeCount)
                            .firstOrNull { localName(parser.getAttributeName(it)) == "id" && parser.getAttributeName(it).contains(':') }
                            ?.let { parser.getAttributeValue(it) }
                        val target = rId?.let { wbRels[it] }
                        val path = if (target != null) {
                            normalizeZipPath("xl", target)
                        } else {
                            "xl/worksheets/sheet${resolved.size + 1}.xml"
                        }
                        if (zip.getEntry(path) != null) {
                            resolved.add(name to path)
                        }
                    }
                    event = parser.next()
                }
            }
        }
        if (resolved.isNotEmpty()) return resolved

        val regex = Regex("^xl/worksheets/sheet(\\d+)\\.xml$", RegexOption.IGNORE_CASE)
        return zip.entries().asSequence()
            .map { it.name }
            .mapNotNull { name ->
                val num = regex.matchEntire(name)?.groupValues?.get(1)?.toIntOrNull()
                if (num != null) num to name else null
            }
            .sortedBy { it.first }
            .map { (num, path) -> "Sheet $num" to path }
            .toList()
    }

    private fun parseSharedStrings(zip: ZipFile): List<String> {
        val xml = readEntryText(zip, "xl/sharedStrings.xml") ?: return emptyList()
        val list = mutableListOf<String>()
        runCatching {
            val parser = newParser(xml)
            var event = parser.eventType
            var inSi = false
            var inT = false
            val buf = StringBuilder()
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        when (localName(parser.name)) {
                            "si" -> { inSi = true; buf.setLength(0) }
                            "t" -> if (inSi) inT = true
                        }
                    }
                    XmlPullParser.TEXT -> if (inT) buf.append(parser.text.orEmpty())
                    XmlPullParser.END_TAG -> {
                        when (localName(parser.name)) {
                            "t" -> inT = false
                            "si" -> {
                                list.add(buf.toString())
                                inSi = false
                            }
                        }
                    }
                }
                event = parser.next()
            }
        }
        return list
    }

    private fun parseStyles(zip: ZipFile, themePalette: List<Int>): XlsxStyles {
        val xml = readEntryText(zip, "xl/styles.xml") ?: return XlsxStyles()
        val fonts = mutableListOf<FontStyle>()
        val fills = mutableListOf<Int?>()
        val borders = mutableListOf<BorderFlags>()
        val cellXfs = mutableListOf<CellXfStyle>()
        val customNumFmts = mutableMapOf<Int, String>()

        runCatching {
            val parser = newParser(xml)
            var event = parser.eventType
            var section = ""
            var inFont = false
            var fBold = false
            var fItalic = false
            var fColor: Int? = null
            var inFill = false
            var fillPattern = ""
            var fillColor: Int? = null
            var inBorder = false
            var bTop = false
            var bBot = false
            var bLeft = false
            var bRight = false
            var inXf = false
            var xfFont = 0
            var xfFill = 0
            var xfBorder = 0
            var xfNumFmt = 0
            var xfAlign = OfficeTextAlign.START
            var xfWrap = false

            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = localName(parser.name)
                        when {
                            tag == "numFmts" || tag == "fonts" || tag == "fills" || tag == "borders" || tag == "cellXfs" -> {
                                section = tag
                            }
                            section == "numFmts" && tag == "numFmt" -> {
                                val id = parser.getAttributeValue(null, "numFmtId")?.toIntOrNull()
                                val code = parser.getAttributeValue(null, "formatCode")
                                if (id != null && !code.isNullOrBlank()) customNumFmts[id] = code
                            }
                            section == "fonts" && tag == "font" -> {
                                inFont = true; fBold = false; fItalic = false; fColor = null
                            }
                            inFont && tag == "b" -> fBold = parser.getAttributeValue(null, "val") != "0"
                            inFont && tag == "i" -> fItalic = parser.getAttributeValue(null, "val") != "0"
                            inFont && tag == "color" -> fColor = resolveExcelColor(parser, themePalette)
                            section == "fills" && tag == "fill" -> {
                                inFill = true; fillPattern = ""; fillColor = null
                            }
                            inFill && tag == "patternFill" -> {
                                fillPattern = parser.getAttributeValue(null, "patternType").orEmpty()
                            }
                            inFill && tag == "fgColor" -> {
                                if (!fillPattern.equals("none", ignoreCase = true) &&
                                    !fillPattern.equals("gray125", ignoreCase = true)
                                ) {
                                    fillColor = resolveExcelColor(parser, themePalette)
                                }
                            }
                            section == "borders" && tag == "border" -> {
                                inBorder = true; bTop = false; bBot = false; bLeft = false; bRight = false
                            }
                            inBorder && tag == "top" -> if (hasBorderStyle(parser)) bTop = true
                            inBorder && tag == "bottom" -> if (hasBorderStyle(parser)) bBot = true
                            inBorder && tag == "left" -> if (hasBorderStyle(parser)) bLeft = true
                            inBorder && tag == "right" -> if (hasBorderStyle(parser)) bRight = true
                            section == "cellXfs" && tag == "xf" -> {
                                inXf = true
                                xfFont = parser.getAttributeValue(null, "fontId")?.toIntOrNull() ?: 0
                                xfFill = parser.getAttributeValue(null, "fillId")?.toIntOrNull() ?: 0
                                xfBorder = parser.getAttributeValue(null, "borderId")?.toIntOrNull() ?: 0
                                xfNumFmt = parser.getAttributeValue(null, "numFmtId")?.toIntOrNull() ?: 0
                                xfAlign = OfficeTextAlign.START
                                xfWrap = false
                            }
                            inXf && tag == "alignment" -> {
                                xfAlign = when (parser.getAttributeValue(null, "horizontal")?.lowercase()) {
                                    "center" -> OfficeTextAlign.CENTER
                                    "right" -> OfficeTextAlign.END
                                    else -> OfficeTextAlign.START
                                }
                                xfWrap = parser.getAttributeValue(null, "wrapText") == "1" ||
                                    parser.getAttributeValue(null, "wrapText").equals("true", true)
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = localName(parser.name)
                        when {
                            tag == "font" && inFont -> {
                                fonts.add(FontStyle(fBold, fItalic, fColor)); inFont = false
                            }
                            tag == "fill" && inFill -> {
                                fills.add(fillColor); inFill = false
                            }
                            tag == "border" && inBorder -> {
                                borders.add(BorderFlags(bTop, bBot, bLeft, bRight)); inBorder = false
                            }
                            tag == "xf" && inXf -> {
                                cellXfs.add(CellXfStyle(xfFont, xfFill, xfBorder, xfNumFmt, xfAlign, xfWrap)); inXf = false
                            }
                            tag == section -> section = ""
                        }
                    }
                }
                event = parser.next()
            }
        }
        return XlsxStyles(fonts, fills, borders, cellXfs, customNumFmts)
    }

    private fun hasBorderStyle(parser: XmlPullParser): Boolean {
        val style = parser.getAttributeValue(null, "style")
        return !style.isNullOrBlank() && !style.equals("none", ignoreCase = true)
    }

    private fun parseSheet(
        zip: ZipFile,
        sheetName: String,
        sheetPath: String,
        sharedStrings: List<String>,
        styles: XlsxStyles
    ): XlsxSheet {
        val xml = readEntryText(zip, sheetPath) ?: return XlsxSheet(sheetName, 0, 0, emptyMap())
        val cells = HashMap<Long, XlsxCell>()
        val colWidths = HashMap<Int, Float>()
        val rowHeights = HashMap<Int, Float>()
        val hiddenRows = HashSet<Int>()
        val hiddenCols = HashSet<Int>()
        val merged = mutableListOf<XlsxMergedRange>()
        var maxRow = 0
        var maxCol = 0
        var truncated = false
        var frozenRows = 0
        var frozenCols = 0

        runCatching {
            val parser = newParser(xml)
            var event = parser.eventType
            var currentRowIdx = 0
            var currentColIdx = 0
            var cellType = ""
            var styleIdx = -1
            var inV = false
            var inF = false
            var inIsT = false
            var valueBuf = StringBuilder()
            var formulaBuf = StringBuilder()

            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        when (localName(parser.name)) {
                            "pane" -> {
                                val state = parser.getAttributeValue(null, "state")
                                if (state == null || state.startsWith("frozen")) {
                                    frozenRows = parser.getAttributeValue(null, "ySplit")?.toFloatOrNull()?.toInt()?.coerceIn(0, 10) ?: 0
                                    frozenCols = parser.getAttributeValue(null, "xSplit")?.toFloatOrNull()?.toInt()?.coerceIn(0, 5) ?: 0
                                }
                            }
                            "col" -> {
                                val min = (parser.getAttributeValue(null, "min")?.toIntOrNull() ?: 1) - 1
                                val max = (parser.getAttributeValue(null, "max")?.toIntOrNull() ?: (min + 1)) - 1
                                val w = parser.getAttributeValue(null, "width")?.toFloatOrNull()
                                val isHidden = parser.getAttributeValue(null, "hidden") == "1"
                                for (c in min.coerceAtLeast(0)..max.coerceAtMost(MAX_COLS - 1)) {
                                    if (w != null && w > 0f) {
                                        colWidths[c] = (w * 8.4f).coerceIn(60f, 280f)
                                    }
                                    if (isHidden) hiddenCols.add(c)
                                }
                            }
                            "row" -> {
                                val r = (parser.getAttributeValue(null, "r")?.toIntOrNull() ?: (currentRowIdx + 1)) - 1
                                currentRowIdx = r.coerceAtLeast(0)
                                currentColIdx = 0
                                if (currentRowIdx < MAX_ROWS) {
                                    parser.getAttributeValue(null, "ht")?.toFloatOrNull()?.let { ht ->
                                        rowHeights[currentRowIdx] = (ht * 1.45f).coerceIn(30f, 140f)
                                    }
                                    if (parser.getAttributeValue(null, "hidden") == "1") {
                                        hiddenRows.add(currentRowIdx)
                                    }
                                } else {
                                    truncated = true
                                }
                            }
                            "c" -> {
                                val ref = parser.getAttributeValue(null, "r")
                                val (r, c) = parseCellRef(ref, currentRowIdx, currentColIdx)
                                currentRowIdx = r
                                currentColIdx = c
                                cellType = parser.getAttributeValue(null, "t").orEmpty()
                                styleIdx = parser.getAttributeValue(null, "s")?.toIntOrNull() ?: -1
                                valueBuf = StringBuilder()
                                formulaBuf = StringBuilder()
                            }
                            "v" -> inV = true
                            "f" -> inF = true
                            "t" -> if (cellType == "inlineStr") inIsT = true
                            "mergeCell" -> {
                                val rangeStr = parser.getAttributeValue(null, "ref")
                                parseMergedRange(rangeStr)?.let { merged.add(it) }
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        when {
                            inV || inIsT -> valueBuf.append(parser.text.orEmpty())
                            inF -> formulaBuf.append(parser.text.orEmpty())
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        when (localName(parser.name)) {
                            "v" -> inV = false
                            "f" -> inF = false
                            "t" -> inIsT = false
                            "c" -> {
                                if (currentRowIdx in 0 until MAX_ROWS && currentColIdx in 0 until MAX_COLS) {
                                    val raw = valueBuf.toString()
                                    val formula = formulaBuf.toString().trim()
                                    val xf = styles.cellXfs.getOrNull(styleIdx)
                                    val font = xf?.let { styles.fonts.getOrNull(it.fontIdx) }
                                    val fill = xf?.let { styles.fills.getOrNull(it.fillIdx) }
                                    val border = xf?.let { styles.borders.getOrNull(it.borderIdx) }

                                    val isNumeric = cellType.isEmpty() || cellType == "n"
                                    val numFmtId = xf?.numFmtId ?: 0
                                    val fmtCode = styles.customNumFmts[numFmtId]
                                    val display = when (cellType) {
                                        "s" -> raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                                        "inlineStr", "str" -> raw
                                        "b" -> if (raw == "1") "TRUE" else "FALSE"
                                        else -> formatExcelNumber(raw, numFmtId, fmtCode)
                                    }

                                    if (display.isNotEmpty() || fill != null || formula.isNotEmpty()) {
                                        val align = when {
                                            xf?.align != null && xf.align != OfficeTextAlign.START -> xf.align
                                            isNumeric && display.isNotEmpty() -> OfficeTextAlign.END
                                            else -> OfficeTextAlign.START
                                        }
                                        cells[XlsxSheet.cellKey(currentRowIdx, currentColIdx)] = XlsxCell(
                                            row = currentRowIdx,
                                            col = currentColIdx,
                                            displayText = display,
                                            rawValue = if (formula.isNotEmpty()) "=$formula" else if (cellType == "s") display else raw,
                                            isNumeric = isNumeric && display.isNotEmpty(),
                                            isBold = font?.bold == true,
                                            isItalic = font?.italic == true,
                                            fillColorArgb = fill,
                                            textColorArgb = font?.colorArgb,
                                            align = align,
                                            wrapText = xf?.wrapText == true || display.contains('\n'),
                                            isFormula = formula.isNotEmpty(),
                                            formulaText = if (formula.isNotEmpty()) "=$formula" else "",
                                            hasTopBorder = border?.top == true,
                                            hasBottomBorder = border?.bottom == true,
                                            hasLeftBorder = border?.left == true,
                                            hasRightBorder = border?.right == true
                                        )
                                        if (currentRowIdx + 1 > maxRow) maxRow = currentRowIdx + 1
                                        if (currentColIdx + 1 > maxCol) maxCol = currentColIdx + 1
                                    }
                                } else {
                                    truncated = true
                                }
                                currentColIdx++
                            }
                        }
                    }
                }
                event = parser.next()
            }
        }
        return XlsxSheet(
            name = sheetName,
            rowCount = maxRow,
            colCount = maxCol,
            cells = cells,
            columnWidthsDp = colWidths,
            rowHeightsDp = rowHeights,
            mergedRanges = merged.filter { it.startRow < MAX_ROWS && it.startCol < MAX_COLS },
            wasTruncated = truncated,
            hiddenRows = hiddenRows,
            hiddenCols = hiddenCols,
            frozenRows = frozenRows,
            frozenCols = frozenCols
        )
    }

    private fun parseCellRef(ref: String?, fallbackRow: Int, fallbackCol: Int): Pair<Int, Int> {
        if (ref.isNullOrBlank()) return fallbackRow to fallbackCol
        var col = 0
        var i = 0
        while (i < ref.length && ref[i].isLetter()) {
            col = col * 26 + (ref[i].uppercaseChar() - 'A' + 1)
            i++
        }
        val row = ref.substring(i).toIntOrNull()
        return if (col > 0 && row != null && row > 0) {
            (row - 1) to (col - 1)
        } else {
            fallbackRow to fallbackCol
        }
    }

    private fun parseMergedRange(ref: String?): XlsxMergedRange? {
        if (ref.isNullOrBlank() || !ref.contains(':')) return null
        val (a, b) = ref.split(':').take(2).let { it[0] to it[1] }
        val (r1, c1) = parseCellRef(a, -1, -1)
        val (r2, c2) = parseCellRef(b, -1, -1)
        if (r1 < 0 || c1 < 0 || r2 < r1 || c2 < c1) return null
        return XlsxMergedRange(r1, c1, r2, c2)
    }

    private fun formatExcelNumber(raw: String, numFmtId: Int, customCode: String?): String {
        val d = raw.toDoubleOrNull() ?: return raw
        val lowerCode = customCode?.lowercase().orEmpty()

        // Percentage formats (built-in 9, 10 or custom %)
        if (numFmtId in listOf(9, 10) || lowerCode.contains("%")) {
            val pct = d * 100.0
            return if (abs(pct - pct.toLong()) < 1e-6) "${pct.toLong()}%" else String.format(Locale.US, "%.1f%%", pct)
        }

        // Excel serial date formats (14..22 or custom yy/mm/dd format without literal text escape)
        val looksLikeDateCode = numFmtId in 14..22 ||
            (lowerCode.isNotBlank() && !lowerCode.contains("#") && !lowerCode.contains("0") &&
                (lowerCode.contains("yy") || (lowerCode.contains("mm") && lowerCode.contains("dd"))))
        if (looksLikeDateCode && d in 1.0..100_000.0) {
            return formatExcelSerialDate(d, includeTime = numFmtId == 22 || lowerCode.contains("h:"))
        }

        // Currency prefix detection
        val currencySymbol = when {
            numFmtId in 5..8 -> "$"
            lowerCode.contains("€") -> "€"
            lowerCode.contains("£") -> "£"
            lowerCode.contains("$") -> "$"
            else -> ""
        }

        // Thousands-separated formats (3, 4, 5..8, 37..44, or custom '#,##')
        val useGrouping = numFmtId in setOf(3, 4, 5, 6, 7, 8, 37, 38, 39, 40) || lowerCode.contains("#,##")
        if (useGrouping) {
            val syms = DecimalFormatSymbols(Locale.US)
            val hasDecimals = numFmtId in setOf(4, 6, 8, 39, 40) || lowerCode.contains(".0")
            val pattern = if (hasDecimals) "#,##0.00" else "#,##0.##"
            val formatted = DecimalFormat(pattern, syms).format(d)
            return if (currencySymbol.isNotEmpty()) "$currencySymbol$formatted" else formatted
        }

        if (abs(d - d.toLong()) < 1e-9 && abs(d) < 1e12) {
            val intStr = d.toLong().toString()
            return if (currencySymbol.isNotEmpty()) "$currencySymbol$intStr" else intStr
        }
        val dec = String.format(Locale.US, "%.4f", d).trimEnd('0').trimEnd('.')
        return if (currencySymbol.isNotEmpty()) "$currencySymbol$dec" else dec
    }

    private fun formatExcelSerialDate(serial: Double, includeTime: Boolean): String {
        val days = serial.toInt()
        val fracDay = (serial - days).coerceIn(0.0, 0.99999)
        // Excel 1900 epoch with Lotus 1900 leap-year bug offset
        val adjustedDays = if (days > 59) days - 1 else days
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US).apply {
            clear()
            set(1899, Calendar.DECEMBER, 31)
            add(Calendar.DAY_OF_YEAR, adjustedDays)
            val totalSeconds = (fracDay * 86_400.0).roundToLong().toInt()
            add(Calendar.SECOND, totalSeconds)
        }
        val fmtPattern = if (includeTime) "yyyy-MM-dd HH:mm" else "yyyy-MM-dd"
        return SimpleDateFormat(fmtPattern, Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(cal.time)
    }

    private fun resolveExcelColor(parser: XmlPullParser, themePalette: List<Int>): Int? {
        val rgb = parser.getAttributeValue(null, "rgb")
        parseExcelRgb(rgb)?.let { return it }

        val themeIdx = parser.getAttributeValue(null, "theme")?.toIntOrNull()
        if (themeIdx != null && themeIdx in themePalette.indices) {
            var base = themePalette[themeIdx]
            val tintVal = parser.getAttributeValue(null, "tint")?.toFloatOrNull()
            if (tintVal != null) {
                base = applyExcelTint(base, tintVal)
            }
            return base
        }

        val indexed = parser.getAttributeValue(null, "indexed")?.toIntOrNull()
        if (indexed != null) {
            return INDEXED_EXCEL_COLORS[indexed]
        }
        return null
    }

    private fun applyExcelTint(baseColor: Int, tint: Float): Int {
        val r = AndroidColor.red(baseColor) / 255f
        val g = AndroidColor.green(baseColor) / 255f
        val b = AndroidColor.blue(baseColor) / 255f
        fun adj(c: Float): Int {
            val out = if (tint < 0f) c * (1f + tint) else c * (1f - tint) + tint
            return (out * 255f).toInt().coerceIn(0, 255)
        }
        return AndroidColor.rgb(adj(r), adj(g), adj(b))
    }

    private fun parseExcelRgb(rgb: String?): Int? {
        if (rgb.isNullOrBlank()) return null
        val clean = rgb.trim().uppercase()
        if (clean == "00000000") return null
        return OfficeColorUtil.parseHexColor(if (clean.length == 8 && clean.startsWith("FF")) clean.substring(2) else clean)
    }

    private fun parseRelationships(zip: ZipFile, relsPath: String): Map<String, String> {
        val xml = readEntryText(zip, relsPath) ?: return emptyMap()
        val map = mutableMapOf<String, String>()
        runCatching {
            val parser = newParser(xml)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && localName(parser.name) == "Relationship") {
                    val id = parser.getAttributeValue(null, "Id")
                    val target = parser.getAttributeValue(null, "Target")
                    if (!id.isNullOrBlank() && !target.isNullOrBlank()) map[id] = target
                }
                event = parser.next()
            }
        }
        return map
    }

    private fun normalizeZipPath(baseDir: String, target: String): String {
        val clean = target.replace('\\', '/')
        if (clean.startsWith("/")) return clean.removePrefix("/")
        val parts = (baseDir.split('/') + clean.split('/')).filter { it.isNotEmpty() }
        val resolved = ArrayDeque<String>()
        for (p in parts) {
            when (p) {
                "." -> Unit
                ".." -> if (resolved.isNotEmpty()) resolved.removeLast()
                else -> resolved.addLast(p)
            }
        }
        return resolved.joinToString("/")
    }

    private const val MAX_XML_ENTRY_BYTES = 16 * 1024 * 1024

    private fun readEntryText(zip: ZipFile, path: String): String? {
        val cleanPath = path.trimStart('/')
        val entry = zip.getEntry(cleanPath)
            ?: zip.getEntry(path)
            ?: zip.entries().asSequence().firstOrNull {
                it.name.trimStart('/').equals(cleanPath, ignoreCase = true)
            }
            ?: return null
        return runCatching {
            zip.getInputStream(entry).use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_XML_ENTRY_BYTES) return null
                    out.write(buf, 0, read)
                }
                out.toString(Charsets.UTF_8.name())
            }
        }.getOrNull()
    }

    private fun newParser(xml: String): XmlPullParser =
        XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser().apply {
            setInput(StringReader(xml))
        }

    private fun localName(raw: String): String = raw.substringAfter(':')

    private val INDEXED_EXCEL_COLORS: Map<Int, Int> = mapOf(
        0 to AndroidColor.BLACK,
        1 to AndroidColor.WHITE,
        2 to AndroidColor.RED,
        3 to AndroidColor.GREEN,
        4 to AndroidColor.BLUE,
        5 to AndroidColor.YELLOW,
        6 to AndroidColor.MAGENTA,
        7 to AndroidColor.CYAN,
        8 to AndroidColor.BLACK,
        9 to AndroidColor.WHITE,
        10 to AndroidColor.parseColor("#FF0000"),
        11 to AndroidColor.parseColor("#00FF00"),
        12 to AndroidColor.parseColor("#0000FF"),
        13 to AndroidColor.parseColor("#FFFF00"),
        17 to AndroidColor.parseColor("#008000"),
        18 to AndroidColor.parseColor("#000080"),
        22 to AndroidColor.parseColor("#C0C0C0"),
        23 to AndroidColor.parseColor("#808080"),
        41 to AndroidColor.parseColor("#3366FF"),
        42 to AndroidColor.parseColor("#33CCCC"),
        43 to AndroidColor.parseColor("#99CC00"),
        44 to AndroidColor.parseColor("#FFCC00"),
        47 to AndroidColor.parseColor("#666699")
    )
}
