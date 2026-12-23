package com.example.domain.office

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.StringReader
import java.util.Locale
import java.util.zip.ZipFile
import kotlin.math.abs

/**
 * Pure-Kotlin offline Excel (.xlsx) visual parser.
 * Extracts ordered workbook sheets, shared strings, basic font/fill/alignment styles,
 * merged cells, column widths, and formatted values using JDK ZipFile + XmlPullParser.
 */
object XlsxVisualParser {

    private const val MAX_ROWS = 250
    private const val MAX_COLS = 40
    private const val MAX_SHEETS = 20

    private data class FontStyle(
        val bold: Boolean = false,
        val italic: Boolean = false,
        val colorArgb: Int? = null
    )

    private data class CellXfStyle(
        val fontIdx: Int = 0,
        val fillIdx: Int = 0,
        val numFmtId: Int = 0,
        val align: OfficeTextAlign = OfficeTextAlign.START
    )

    private data class XlsxStyles(
        val fonts: List<FontStyle> = emptyList(),
        val fills: List<Int?> = emptyList(),
        val cellXfs: List<CellXfStyle> = emptyList()
    )

    suspend fun parse(file: File): XlsxWorkbook = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() < 20L) {
            return@withContext XlsxWorkbook(warningMessage = "Excel file is missing or empty.")
        }
        try {
            ZipFile(file).use { zip ->
                val sharedStrings = parseSharedStrings(zip)
                val styles = parseStyles(zip)
                val sheetEntries = resolveSheets(zip).take(MAX_SHEETS)

                val sheets = sheetEntries.map { (sheetName, sheetPath) ->
                    parseSheet(zip, sheetName, sheetPath, sharedStrings, styles)
                }
                XlsxWorkbook(sheets = sheets)
            }
        } catch (e: Exception) {
            XlsxWorkbook(warningMessage = e.message ?: "Unable to parse XLSX file.")
        }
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

    private fun parseStyles(zip: ZipFile): XlsxStyles {
        val xml = readEntryText(zip, "xl/styles.xml") ?: return XlsxStyles()
        val fonts = mutableListOf<FontStyle>()
        val fills = mutableListOf<Int?>()
        val cellXfs = mutableListOf<CellXfStyle>()

        runCatching {
            val parser = newParser(xml)
            var event = parser.eventType
            var section = ""
            var inFont = false
            var fBold = false
            var fItalic = false
            var fColor: Int? = null
            var inFill = false
            var fillColor: Int? = null
            var inXf = false
            var xfFont = 0
            var xfFill = 0
            var xfNumFmt = 0
            var xfAlign = OfficeTextAlign.START

            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = localName(parser.name)
                        when {
                            tag == "fonts" || tag == "fills" || tag == "cellXfs" -> section = tag
                            section == "fonts" && tag == "font" -> {
                                inFont = true; fBold = false; fItalic = false; fColor = null
                            }
                            inFont && tag == "b" -> fBold = parser.getAttributeValue(null, "val") != "0"
                            inFont && tag == "i" -> fItalic = parser.getAttributeValue(null, "val") != "0"
                            inFont && tag == "color" -> {
                                val rgb = parser.getAttributeValue(null, "rgb")
                                fColor = parseExcelRgb(rgb)
                            }
                            section == "fills" && tag == "fill" -> {
                                inFill = true; fillColor = null
                            }
                            inFill && tag == "fgColor" -> {
                                val rgb = parser.getAttributeValue(null, "rgb")
                                fillColor = parseExcelRgb(rgb)
                            }
                            section == "cellXfs" && tag == "xf" -> {
                                inXf = true
                                xfFont = parser.getAttributeValue(null, "fontId")?.toIntOrNull() ?: 0
                                xfFill = parser.getAttributeValue(null, "fillId")?.toIntOrNull() ?: 0
                                xfNumFmt = parser.getAttributeValue(null, "numFmtId")?.toIntOrNull() ?: 0
                                xfAlign = OfficeTextAlign.START
                            }
                            inXf && tag == "alignment" -> {
                                xfAlign = when (parser.getAttributeValue(null, "horizontal")?.lowercase()) {
                                    "center" -> OfficeTextAlign.CENTER
                                    "right" -> OfficeTextAlign.END
                                    else -> OfficeTextAlign.START
                                }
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
                            tag == "xf" && inXf -> {
                                cellXfs.add(CellXfStyle(xfFont, xfFill, xfNumFmt, xfAlign)); inXf = false
                            }
                            tag == section -> section = ""
                        }
                    }
                }
                event = parser.next()
            }
        }
        return XlsxStyles(fonts, fills, cellXfs)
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
        val merged = mutableListOf<XlsxMergedRange>()
        var maxRow = 0
        var maxCol = 0
        var truncated = false

        runCatching {
            val parser = newParser(xml)
            var event = parser.eventType
            var currentRowIdx = 0
            var currentColIdx = 0
            var cellType = ""
            var styleIdx = -1
            var inV = false
            var inIsT = false
            var valueBuf = StringBuilder()

            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        when (localName(parser.name)) {
                            "col" -> {
                                val min = (parser.getAttributeValue(null, "min")?.toIntOrNull() ?: 1) - 1
                                val max = (parser.getAttributeValue(null, "max")?.toIntOrNull() ?: (min + 1)) - 1
                                val w = parser.getAttributeValue(null, "width")?.toFloatOrNull()
                                if (w != null && w > 0f) {
                                    val dpWidth = (w * 8.2f).coerceIn(58f, 260f)
                                    for (c in min.coerceAtLeast(0)..max.coerceAtMost(MAX_COLS - 1)) {
                                        colWidths[c] = dpWidth
                                    }
                                }
                            }
                            "row" -> {
                                val r = (parser.getAttributeValue(null, "r")?.toIntOrNull() ?: (currentRowIdx + 1)) - 1
                                currentRowIdx = r.coerceAtLeast(0)
                                currentColIdx = 0
                                if (currentRowIdx >= MAX_ROWS) truncated = true
                            }
                            "c" -> {
                                val ref = parser.getAttributeValue(null, "r")
                                val (r, c) = parseCellRef(ref, currentRowIdx, currentColIdx)
                                currentRowIdx = r
                                currentColIdx = c
                                cellType = parser.getAttributeValue(null, "t").orEmpty()
                                styleIdx = parser.getAttributeValue(null, "s")?.toIntOrNull() ?: -1
                                valueBuf = StringBuilder()
                            }
                            "v" -> inV = true
                            "t" -> if (cellType == "inlineStr") inIsT = true
                            "mergeCell" -> {
                                val rangeStr = parser.getAttributeValue(null, "ref")
                                parseMergedRange(rangeStr)?.let { merged.add(it) }
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inV || inIsT) valueBuf.append(parser.text.orEmpty())
                    }
                    XmlPullParser.END_TAG -> {
                        when (localName(parser.name)) {
                            "v" -> inV = false
                            "t" -> inIsT = false
                            "c" -> {
                                if (currentRowIdx in 0 until MAX_ROWS && currentColIdx in 0 until MAX_COLS) {
                                    val raw = valueBuf.toString()
                                    val xf = styles.cellXfs.getOrNull(styleIdx)
                                    val font = xf?.let { styles.fonts.getOrNull(it.fontIdx) }
                                    val fill = xf?.let { styles.fills.getOrNull(it.fillIdx) }

                                    val isNumeric = cellType.isEmpty() || cellType == "n"
                                    val display = when (cellType) {
                                        "s" -> raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                                        "inlineStr", "str" -> raw
                                        "b" -> if (raw == "1") "TRUE" else "FALSE"
                                        else -> formatExcelNumber(raw, xf?.numFmtId ?: 0)
                                    }

                                    if (display.isNotEmpty() || fill != null) {
                                        val align = when {
                                            xf?.align != null && xf.align != OfficeTextAlign.START -> xf.align
                                            isNumeric && display.isNotEmpty() -> OfficeTextAlign.END
                                            else -> OfficeTextAlign.START
                                        }
                                        cells[XlsxSheet.cellKey(currentRowIdx, currentColIdx)] = XlsxCell(
                                            row = currentRowIdx,
                                            col = currentColIdx,
                                            displayText = display,
                                            rawValue = if (cellType == "s") display else raw,
                                            isNumeric = isNumeric && display.isNotEmpty(),
                                            isBold = font?.bold == true,
                                            isItalic = font?.italic == true,
                                            fillColorArgb = fill,
                                            textColorArgb = font?.colorArgb,
                                            align = align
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
            mergedRanges = merged.filter { it.startRow < MAX_ROWS && it.startCol < MAX_COLS },
            wasTruncated = truncated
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

    private fun formatExcelNumber(raw: String, numFmtId: Int): String {
        val d = raw.toDoubleOrNull() ?: return raw
        if (numFmtId in listOf(9, 10)) {
            val pct = d * 100.0
            return if (abs(pct - pct.toLong()) < 1e-6) "${pct.toLong()}%" else String.format(Locale.US, "%.1f%%", pct)
        }
        if (abs(d - d.toLong()) < 1e-9 && abs(d) < 1e12) {
            return d.toLong().toString()
        }
        return String.format(Locale.US, "%.2f", d).trimEnd('0').trimEnd('.')
    }

    private fun parseExcelRgb(rgb: String?): Int? {
        if (rgb.isNullOrBlank()) return null
        val clean = rgb.trim().uppercase()
        // Ignore default transparent/black placeholder "00000000"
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

    private fun readEntryText(zip: ZipFile, path: String): String? {
        val entry = zip.getEntry(path) ?: return null
        return runCatching {
            zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull()
    }

    private fun newParser(xml: String): XmlPullParser =
        XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser().apply {
            setInput(StringReader(xml))
        }

    private fun localName(raw: String): String = raw.substringAfter(':')
}
