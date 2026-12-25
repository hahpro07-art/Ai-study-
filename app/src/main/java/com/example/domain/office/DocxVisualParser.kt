package com.example.domain.office

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.StringReader
import java.util.zip.ZipFile

/**
 * Pure-Kotlin offline Word (.docx) visual parser.
 * Preserves high-resolution embedded images (up to 2400px ARGB_8888), resolves word/styles.xml
 * style inheritance, paragraph spacing/indentation/borders, super/subscript & monospace runs,
 * numbered & bullet lists, hyperlinks, highlights, RTL/LTR alignment, headers/footers,
 * page breaks, and rich tables (including cell images and vertical/horizontal merges).
 */
object DocxVisualParser {

    private const val MAX_IMAGE_DIM_PX = 2400
    private const val MAX_MEDIA_BYTES = 24 * 1024 * 1024
    private const val MAX_CUMULATIVE_MEDIA_BYTES = 28L * 1024L * 1024L
    private const val MAX_DOC_XML_BYTES = 16 * 1024 * 1024
    private const val MAX_AUX_XML_BYTES = 8 * 1024 * 1024
    private val parseMediaBudgetUsed = ThreadLocal.withInitial { LongArray(1) }
    private val parseDownscaledMedia = ThreadLocal.withInitial { BooleanArray(1) }

    private data class WordStyleDef(
        val styleId: String,
        val basedOn: String? = null,
        val outlineLevel: Int? = null, // 0..5 -> heading 1..6
        val nameLower: String = "",
        val align: OfficeTextAlign? = null,
        val spaceBeforeDp: Float? = null,
        val spaceAfterDp: Float? = null,
        val lineSpacingMultiplier: Float? = null,
        val leftIndentDp: Float? = null,
        val bold: Boolean? = null,
        val italic: Boolean? = null,
        val underline: Boolean? = null,
        val fontSizeSp: Float? = null,
        val colorArgb: Int? = null,
        val isMonospace: Boolean? = null
    )

    suspend fun parse(file: File, useCache: Boolean = true): DocxDocument = withContext(Dispatchers.IO) {
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        if (!file.exists() || file.length() < 20L) {
            OfficeDocumentCache.invalidateFile(file)
            return@withContext DocxDocument(warningMessage = "Word file is missing or empty.")
        }
        if (useCache) {
            OfficeDocumentCache.getDocx(file)?.let { return@withContext it }
        }
        val startNs = System.nanoTime()
        parseMediaBudgetUsed.get()?.set(0, 0L)
        parseDownscaledMedia.get()?.set(0, false)
        try {
            val result = ZipFile(file).use { zip ->
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                val rels = parseRelationships(zip, "word/_rels/document.xml.rels")
                val xml = readEntryTextSafe(zip, "word/document.xml", MAX_DOC_XML_BYTES)
                    ?: return@withContext DocxDocument(warningMessage = "Invalid or oversized DOCX structure.")

                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                val bitmapCache = HashMap<String, Bitmap>()
                val styles = parseStyles(zip)
                val numberingFormats = parseNumberingFormats(zip)
                val headers = extractHeadersOrFooters(zip, "header")
                val footers = extractHeadersOrFooters(zip, "footer")
                val geometry = parsePageGeometry(xml)
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                val blocks = parseDocumentBlocks(xml, rels, zip, bitmapCache, numberingFormats, styles)

                val unsupported = detectUnsupportedFeatures(xml, zip)
                if (parseDownscaledMedia.get()?.get(0) == true) {
                    unsupported.add("large images scaled for memory safety")
                }
                val warning = if (unsupported.isNotEmpty()) {
                    "Partial preview: ${unsupported.joinToString(", ")}."
                } else null

                DocxDocument(
                    blocks = blocks,
                    headers = headers,
                    footers = footers,
                    pageWidthPt = geometry.widthPt,
                    pageHeightPt = geometry.heightPt,
                    marginTopPt = geometry.marginTopPt,
                    marginRightPt = geometry.marginRightPt,
                    marginBottomPt = geometry.marginBottomPt,
                    marginLeftPt = geometry.marginLeftPt,
                    warningMessage = warning
                )
            }
            if (useCache && result.blocks.isNotEmpty()) {
                OfficeDocumentCache.putDocx(file, result)
            }
            com.example.core.PerformanceMonitor.recordCategoryMs(
                "office_parse_docx",
                (System.nanoTime() - startNs) / 1_000_000L,
                slowThresholdMs = 450L
            )
            result
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            OfficeDocumentCache.invalidateFile(file)
            DocxDocument(warningMessage = e.message ?: "Unable to parse DOCX file.")
        } finally {
            parseMediaBudgetUsed.remove()
            parseDownscaledMedia.remove()
        }
    }

    private fun detectUnsupportedFeatures(xml: String, zip: ZipFile): MutableList<String> {
        val items = mutableListOf<String>()
        if (xml.contains(":oMath", ignoreCase = true) || xml.contains("<oMath", ignoreCase = true)) {
            items.add("math equations")
        }
        if (xml.contains(":chart", ignoreCase = true) || zip.getEntry("word/charts/chart1.xml") != null) {
            items.add("embedded charts")
        }
        if (xml.contains("dgm:", ignoreCase = true) || zip.getEntry("word/diagrams/data1.xml") != null) {
            items.add("SmartArt diagrams")
        }
        if (xml.contains("OLEObject", ignoreCase = true) || xml.contains(":object", ignoreCase = true)) {
            items.add("embedded OLE objects")
        }
        if (xml.contains("v:imagedata", ignoreCase = true)) {
            items.add("legacy VML graphics")
        }
        return items
    }

    private fun parseStyles(zip: ZipFile): Map<String, WordStyleDef> {
        val xml = readEntryTextSafe(zip, "word/styles.xml", MAX_AUX_XML_BYTES) ?: return emptyMap()

        val rawMap = LinkedHashMap<String, WordStyleDef>()
        runCatching {
            val parser = newParser(xml)
            var event = parser.eventType
            var currentId: String? = null
            var nameLower = ""
            var basedOn: String? = null
            var outlineLevel: Int? = null
            var align: OfficeTextAlign? = null
            var spaceBefore: Float? = null
            var spaceAfter: Float? = null
            var lineMult: Float? = null
            var leftIndent: Float? = null
            var bold: Boolean? = null
            var italic: Boolean? = null
            var underline: Boolean? = null
            var sizeSp: Float? = null
            var color: Int? = null
            var mono: Boolean? = null
            var inPPr = false
            var inRPr = false

            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = localName(parser.name)
                        when {
                            tag == "style" -> {
                                currentId = getAttrByLocalName(parser, "styleId")
                                nameLower = ""
                                basedOn = null
                                outlineLevel = null
                                align = null
                                spaceBefore = null
                                spaceAfter = null
                                lineMult = null
                                leftIndent = null
                                bold = null
                                italic = null
                                underline = null
                                sizeSp = null
                                color = null
                                mono = null
                            }
                            currentId != null && tag == "name" -> {
                                nameLower = getValAttr(parser)?.lowercase().orEmpty()
                            }
                            currentId != null && tag == "basedOn" -> {
                                basedOn = getValAttr(parser)
                            }
                            currentId != null && tag == "pPr" -> inPPr = true
                            currentId != null && tag == "rPr" -> inRPr = true
                            inPPr && tag == "outlineLvl" -> {
                                outlineLevel = getValAttr(parser)?.toIntOrNull()?.coerceIn(0, 5)
                            }
                            inPPr && tag == "jc" -> {
                                align = parseJc(getValAttr(parser))
                            }
                            inPPr && tag == "spacing" -> {
                                getAttrByLocalName(parser, "before")?.toFloatOrNull()?.let {
                                    spaceBefore = (it / 20f).coerceIn(0f, 36f)
                                }
                                getAttrByLocalName(parser, "after")?.toFloatOrNull()?.let {
                                    spaceAfter = (it / 20f).coerceIn(0f, 36f)
                                }
                                val lineVal = getAttrByLocalName(parser, "line")?.toFloatOrNull()
                                val lineRule = getAttrByLocalName(parser, "lineRule")
                                if (lineVal != null && (lineRule == null || lineRule.equals("auto", true))) {
                                    lineMult = (lineVal / 240f).coerceIn(1.1f, 2.4f)
                                }
                            }
                            inPPr && tag == "ind" -> {
                                val leftTwips = (getAttrByLocalName(parser, "left")
                                    ?: getAttrByLocalName(parser, "start"))?.toFloatOrNull()
                                if (leftTwips != null) {
                                    leftIndent = (leftTwips / 20f).coerceIn(0f, 80f)
                                }
                            }
                            inRPr && tag == "b" -> {
                                val v = getValAttr(parser)
                                bold = v != "0" && !v.equals("false", ignoreCase = true)
                            }
                            inRPr && tag == "i" -> {
                                val v = getValAttr(parser)
                                italic = v != "0" && !v.equals("false", ignoreCase = true)
                            }
                            inRPr && tag == "u" -> {
                                val v = getValAttr(parser)
                                underline = v != "none" && v != "0"
                            }
                            inRPr && tag == "sz" -> {
                                getValAttr(parser)?.toFloatOrNull()?.let {
                                    sizeSp = (it / 2f).coerceIn(9f, 38f)
                                }
                            }
                            inRPr && tag == "color" -> {
                                val c = getValAttr(parser)
                                if (!c.equals("auto", ignoreCase = true)) {
                                    color = OfficeColorUtil.parseHexColor(c)
                                }
                            }
                            inRPr && tag == "rFonts" -> {
                                val fontName = (getAttrByLocalName(parser, "ascii")
                                    ?: getAttrByLocalName(parser, "hAnsi")
                                    ?: getAttrByLocalName(parser, "cs")).orEmpty()
                                if (isMonospaceFontName(fontName)) mono = true
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        when (localName(parser.name)) {
                            "pPr" -> inPPr = false
                            "rPr" -> inRPr = false
                            "style" -> {
                                currentId?.let { id ->
                                    rawMap[id] = WordStyleDef(
                                        styleId = id,
                                        basedOn = basedOn,
                                        outlineLevel = outlineLevel,
                                        nameLower = nameLower,
                                        align = align,
                                        spaceBeforeDp = spaceBefore,
                                        spaceAfterDp = spaceAfter,
                                        lineSpacingMultiplier = lineMult,
                                        leftIndentDp = leftIndent,
                                        bold = bold,
                                        italic = italic,
                                        underline = underline,
                                        fontSizeSp = sizeSp,
                                        colorArgb = color,
                                        isMonospace = mono
                                    )
                                }
                                currentId = null
                                inPPr = false
                                inRPr = false
                            }
                        }
                    }
                }
                event = parser.next()
            }
        }

        // Flatten inheritance up to 6 hops
        val resolved = LinkedHashMap<String, WordStyleDef>()
        for ((id, def) in rawMap) {
            var curr: WordStyleDef? = def
            var merged = def
            var hops = 0
            while (curr?.basedOn != null && hops < 6) {
                val parent = rawMap[curr.basedOn] ?: break
                merged = merged.copy(
                    outlineLevel = merged.outlineLevel ?: parent.outlineLevel,
                    align = merged.align ?: parent.align,
                    spaceBeforeDp = merged.spaceBeforeDp ?: parent.spaceBeforeDp,
                    spaceAfterDp = merged.spaceAfterDp ?: parent.spaceAfterDp,
                    lineSpacingMultiplier = merged.lineSpacingMultiplier ?: parent.lineSpacingMultiplier,
                    leftIndentDp = merged.leftIndentDp ?: parent.leftIndentDp,
                    bold = merged.bold ?: parent.bold,
                    italic = merged.italic ?: parent.italic,
                    underline = merged.underline ?: parent.underline,
                    fontSizeSp = merged.fontSizeSp ?: parent.fontSizeSp,
                    colorArgb = merged.colorArgb ?: parent.colorArgb,
                    isMonospace = merged.isMonospace ?: parent.isMonospace
                )
                curr = parent
                hops++
            }
            resolved[id] = merged
        }
        return resolved
    }

    private fun parseDocumentBlocks(
        xml: String,
        rels: Map<String, String>,
        zip: ZipFile,
        bitmapCache: MutableMap<String, Bitmap>,
        numberingFormats: Map<String, String>,
        styles: Map<String, WordStyleDef>
    ): List<DocxBlock> {
        val blocks = mutableListOf<DocxBlock>()
        val parser = newParser(xml)
        val listCounters = HashMap<String, Int>()
        var pageCountSoFar = 1
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (localName(parser.name)) {
                    "p" -> {
                        val (para, images, hasPageBreak) = parseParagraphWithImagesAndBreak(
                            parser, rels, zip, bitmapCache, numberingFormats, listCounters, styles
                        )
                        if (para != null) blocks.add(para)
                        blocks.addAll(images)
                        if (hasPageBreak) {
                            pageCountSoFar++
                            blocks.add(DocxBlock.PageBreak(pageIndexAfter = pageCountSoFar))
                        }
                    }
                    "tbl" -> {
                        parseTable(parser, rels, zip, bitmapCache, numberingFormats, styles)?.let { blocks.add(it) }
                    }
                }
            }
            event = parser.next()
        }
        return blocks
    }

    private data class DocxPageGeometry(
        val widthPt: Float = 595f,
        val heightPt: Float = 842f,
        val marginTopPt: Float = 54f,
        val marginRightPt: Float = 54f,
        val marginBottomPt: Float = 54f,
        val marginLeftPt: Float = 54f
    )

    private fun parsePageGeometry(xml: String): DocxPageGeometry {
        var widthPt = 595f
        var heightPt = 842f
        var marginTop = 54f
        var marginRight = 54f
        var marginBottom = 54f
        var marginLeft = 54f
        runCatching {
            val parser = newParser(xml)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    when (localName(parser.name)) {
                        "pgSz" -> {
                            getAttrByLocalName(parser, "w")?.toFloatOrNull()?.let {
                                widthPt = (it / 20f).coerceIn(360f, 1200f)
                            }
                            getAttrByLocalName(parser, "h")?.toFloatOrNull()?.let {
                                heightPt = (it / 20f).coerceIn(420f, 1600f)
                            }
                        }
                        "pgMar" -> {
                            getAttrByLocalName(parser, "top")?.toFloatOrNull()?.let {
                                marginTop = (it / 20f).coerceIn(18f, 144f)
                            }
                            getAttrByLocalName(parser, "right")?.toFloatOrNull()?.let {
                                marginRight = (it / 20f).coerceIn(18f, 144f)
                            }
                            getAttrByLocalName(parser, "bottom")?.toFloatOrNull()?.let {
                                marginBottom = (it / 20f).coerceIn(18f, 144f)
                            }
                            getAttrByLocalName(parser, "left")?.toFloatOrNull()?.let {
                                marginLeft = (it / 20f).coerceIn(18f, 144f)
                            }
                        }
                    }
                }
                event = parser.next()
            }
        }
        return DocxPageGeometry(widthPt, heightPt, marginTop, marginRight, marginBottom, marginLeft)
    }

    private data class ParsedParaResult(
        val paragraph: DocxBlock.Paragraph?,
        val images: List<DocxBlock.Image>,
        val hasPageBreak: Boolean
    )

    private fun resolveHeadingLevel(styleId: String?, styleDef: WordStyleDef?): Int {
        val candidates = listOfNotNull(styleId?.lowercase(), styleDef?.nameLower)
        for (s in candidates) {
            when {
                s == "title" -> return 1
                s == "subtitle" -> return 2
                s.contains("heading1") || s == "heading 1" || s == "titre 1" || s == "1" -> return 1
                s.contains("heading2") || s == "heading 2" || s == "titre 2" -> return 2
                s.contains("heading3") || s == "heading 3" || s == "titre 3" -> return 3
                s.contains("heading4") || s == "heading 4" || s == "titre 4" -> return 4
                s.startsWith("heading") || s.startsWith("titre") -> return 5
            }
        }
        val outline = styleDef?.outlineLevel
        if (outline != null && outline in 0..5) return outline + 1
        return 0
    }

    private fun parseParagraphWithImagesAndBreak(
        parser: XmlPullParser,
        rels: Map<String, String>,
        zip: ZipFile,
        bitmapCache: MutableMap<String, Bitmap>,
        numberingFormats: Map<String, String>,
        listCounters: MutableMap<String, Int>,
        styles: Map<String, WordStyleDef>
    ): ParsedParaResult {
        val startDepth = parser.depth
        val runs = mutableListOf<DocxRun>()
        val images = mutableListOf<DocxBlock.Image>()

        var appliedStyle: WordStyleDef? = null
        var headingLevel = 0
        var explicitAlign: OfficeTextAlign? = null
        var isRtl = false
        var hasNumPr = false
        var numId = ""
        var indentLevel = 0
        var shadingColor: Int? = null
        var hasLeftBorder = false
        var leftBorderColor: Int? = null
        var spaceBeforeDp: Float? = null
        var spaceAfterDp: Float? = null
        var lineSpacingMult: Float? = null
        var leftIndentDp: Float? = null
        var hasPageBreak = false

        var inPPr = false
        var inPBdr = false
        var inNumPr = false
        var inRun = false
        var inRPr = false
        var inText = false
        var currentHyperlinkUrl: String? = null

        var runBuf = StringBuilder()
        var bold: Boolean? = null
        var italic: Boolean? = null
        var underline: Boolean? = null
        var strike = false
        var sizeSp: Float? = null
        var colorArgb: Int? = null
        var highlightArgb: Int? = null
        var isSuperscript = false
        var isSubscript = false
        var isMonospace: Boolean? = null

        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == startDepth) && event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = localName(parser.name)
                    when {
                        tag == "pPr" -> inPPr = true
                        inPPr && tag == "pStyle" -> {
                            val styleVal = getValAttr(parser)
                            appliedStyle = styleVal?.let { styles[it] }
                            headingLevel = resolveHeadingLevel(styleVal, appliedStyle)
                        }
                        inPPr && tag == "jc" -> {
                            explicitAlign = parseJc(getValAttr(parser))
                        }
                        inPPr && tag == "bidi" -> {
                            val v = getValAttr(parser)
                            isRtl = v == null || v == "1" || v.equals("true", ignoreCase = true)
                        }
                        inPPr && tag == "spacing" -> {
                            getAttrByLocalName(parser, "before")?.toFloatOrNull()?.let {
                                spaceBeforeDp = (it / 20f).coerceIn(0f, 36f)
                            }
                            getAttrByLocalName(parser, "after")?.toFloatOrNull()?.let {
                                spaceAfterDp = (it / 20f).coerceIn(0f, 36f)
                            }
                            val lineVal = getAttrByLocalName(parser, "line")?.toFloatOrNull()
                            val lineRule = getAttrByLocalName(parser, "lineRule")
                            if (lineVal != null && (lineRule == null || lineRule.equals("auto", true))) {
                                lineSpacingMult = (lineVal / 240f).coerceIn(1.1f, 2.4f)
                            }
                        }
                        inPPr && tag == "ind" -> {
                            val leftTwips = (getAttrByLocalName(parser, "left")
                                ?: getAttrByLocalName(parser, "start"))?.toFloatOrNull()
                            if (leftTwips != null) {
                                leftIndentDp = (leftTwips / 20f).coerceIn(0f, 80f)
                            }
                        }
                        inPPr && tag == "numPr" -> {
                            inNumPr = true
                            hasNumPr = true
                        }
                        inPPr && inNumPr && tag == "numId" -> {
                            numId = getValAttr(parser).orEmpty()
                        }
                        inPPr && inNumPr && tag == "ilvl" -> {
                            indentLevel = getValAttr(parser)?.toIntOrNull()?.coerceIn(0, 5) ?: 0
                        }
                        inPPr && tag == "shd" -> {
                            val fill = getAttrByLocalName(parser, "fill")
                            if (!fill.equals("auto", ignoreCase = true)) {
                                shadingColor = OfficeColorUtil.parseHexColor(fill)
                            }
                        }
                        inPPr && tag == "pBdr" -> inPBdr = true
                        inPPr && inPBdr && (tag == "left" || tag == "start") -> {
                            val sz = getAttrByLocalName(parser, "sz")?.toIntOrNull() ?: 0
                            val bVal = getValAttr(parser)
                            val col = getAttrByLocalName(parser, "color")
                            val notDisabled = !bVal.equals("none", true) && !bVal.equals("nil", true)
                            if (sz > 0 || (bVal != null && notDisabled) || (col != null && notDisabled)) {
                                hasLeftBorder = true
                                if (!col.equals("auto", ignoreCase = true)) {
                                    leftBorderColor = OfficeColorUtil.parseHexColor(col)
                                }
                            }
                        }
                        tag == "hyperlink" -> {
                            val rid = getAttrByLocalName(parser, "id")
                            val target = rid?.let { rels[it] }
                            if (!target.isNullOrBlank() && (target.startsWith("http://") || target.startsWith("https://") || target.startsWith("mailto:"))) {
                                currentHyperlinkUrl = target
                            }
                        }
                        tag == "r" -> {
                            inRun = true
                            runBuf = StringBuilder()
                            bold = null
                            italic = null
                            underline = if (currentHyperlinkUrl != null) true else null
                            strike = false
                            sizeSp = null
                            colorArgb = if (currentHyperlinkUrl != null) AndroidColor.parseColor("#2563EB") else null
                            highlightArgb = null
                            isSuperscript = false
                            isSubscript = false
                            isMonospace = null
                        }
                        tag == "rPr" && inRun -> inRPr = true
                        inRPr && tag == "b" -> {
                            val v = getValAttr(parser)
                            bold = v != "0" && !v.equals("false", ignoreCase = true)
                        }
                        inRPr && tag == "i" -> {
                            val v = getValAttr(parser)
                            italic = v != "0" && !v.equals("false", ignoreCase = true)
                        }
                        inRPr && tag == "u" -> {
                            val v = getValAttr(parser)
                            underline = v != "none" && v != "0"
                        }
                        inRPr && tag == "strike" -> {
                            val v = getValAttr(parser)
                            strike = v != "0" && !v.equals("false", ignoreCase = true)
                        }
                        inRPr && tag == "sz" -> {
                            getValAttr(parser)?.toFloatOrNull()?.let {
                                sizeSp = (it / 2f).coerceIn(9f, 38f)
                            }
                        }
                        inRPr && tag == "color" -> {
                            val c = getValAttr(parser)
                            if (!c.equals("auto", ignoreCase = true)) {
                                colorArgb = OfficeColorUtil.parseHexColor(c)
                            }
                        }
                        inRPr && tag == "highlight" -> {
                            highlightArgb = mapWordHighlightColor(getValAttr(parser))
                        }
                        inRPr && tag == "vertAlign" -> {
                            when (getValAttr(parser)?.lowercase()) {
                                "superscript" -> isSuperscript = true
                                "subscript" -> isSubscript = true
                            }
                        }
                        inRPr && tag == "rFonts" -> {
                            val fontName = (getAttrByLocalName(parser, "ascii")
                                ?: getAttrByLocalName(parser, "hAnsi")
                                ?: getAttrByLocalName(parser, "cs")).orEmpty()
                            if (isMonospaceFontName(fontName)) isMonospace = true
                        }
                        tag == "t" && inRun -> inText = true
                        tag == "tab" && inRun -> runBuf.append("    ")
                        tag == "br" && inRun -> {
                            val brType = getAttrByLocalName(parser, "type")
                            if (brType.equals("page", ignoreCase = true)) {
                                hasPageBreak = true
                            } else {
                                runBuf.append("\n")
                            }
                        }
                        tag == "lastRenderedPageBreak" -> hasPageBreak = true
                        tag == "blip" -> {
                            val embed = getEmbedAttr(parser)
                            val target = embed?.let { rels[it] }
                            if (target != null) {
                                val bmp = decodeZipBitmap(zip, normalizeZipPath("word", target), bitmapCache)
                                if (bmp != null) {
                                    val ratio = if (bmp.height > 0) (bmp.width.toFloat() / bmp.height.toFloat()).coerceIn(0.35f, 3.5f) else 1.6f
                                    images.add(DocxBlock.Image(bmp, ratio))
                                }
                            }
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText) runBuf.append(parser.text.orEmpty())
                }
                XmlPullParser.END_TAG -> {
                    when (localName(parser.name)) {
                        "numPr" -> inNumPr = false
                        "pBdr" -> inPBdr = false
                        "pPr" -> inPPr = false
                        "t" -> inText = false
                        "rPr" -> inRPr = false
                        "hyperlink" -> currentHyperlinkUrl = null
                        "r" -> {
                            if (runBuf.isNotEmpty()) {
                                val str = runBuf.toString()
                                if (!isRtl && str.any { it in '\u0600'..'\u06FF' }) isRtl = true
                                runs.add(
                                    DocxRun(
                                        text = str,
                                        bold = bold ?: (appliedStyle?.bold == true),
                                        italic = italic ?: (appliedStyle?.italic == true),
                                        underline = underline ?: (appliedStyle?.underline == true),
                                        strike = strike,
                                        fontSizeSp = sizeSp ?: appliedStyle?.fontSizeSp,
                                        colorArgb = colorArgb ?: appliedStyle?.colorArgb,
                                        highlightArgb = highlightArgb,
                                        hyperlinkUrl = currentHyperlinkUrl,
                                        isSuperscript = isSuperscript,
                                        isSubscript = isSubscript,
                                        isMonospace = isMonospace ?: (appliedStyle?.isMonospace == true)
                                    )
                                )
                            }
                            inRun = false
                        }
                    }
                }
            }
            event = parser.next()
        }

        val bulletPrefix = if (hasNumPr) {
            val counterKey = "${numId}_$indentLevel"
            val numFmt = numberingFormats[counterKey] ?: numberingFormats[numId].orEmpty()
            if (numFmt == "decimal" || numFmt == "lowerLetter" || numFmt == "upperLetter" || numFmt == "lowerRoman" || numFmt == "upperRoman") {
                val next = (listCounters[counterKey] ?: 0) + 1
                listCounters[counterKey] = next
                when (numFmt) {
                    "lowerLetter" -> "${('a'.code + ((next - 1) % 26)).toChar()}."
                    "upperLetter" -> "${('A'.code + ((next - 1) % 26)).toChar()}."
                    else -> "$next."
                }
            } else {
                "•"
            }
        } else null

        val hasText = runs.any { it.text.isNotBlank() }
        val paragraph = if (hasText) {
            DocxBlock.Paragraph(
                runs = runs,
                headingLevel = headingLevel,
                align = explicitAlign ?: appliedStyle?.align ?: OfficeTextAlign.START,
                isRtl = isRtl,
                bulletPrefix = bulletPrefix,
                indentLevel = indentLevel,
                shadingColorArgb = shadingColor,
                hasLeftBorder = hasLeftBorder,
                leftBorderColorArgb = leftBorderColor,
                spaceBeforeDp = spaceBeforeDp ?: appliedStyle?.spaceBeforeDp ?: 0f,
                spaceAfterDp = spaceAfterDp ?: appliedStyle?.spaceAfterDp ?: 0f,
                lineSpacingMultiplier = lineSpacingMult ?: appliedStyle?.lineSpacingMultiplier ?: 1.48f,
                leftIndentDp = leftIndentDp ?: appliedStyle?.leftIndentDp ?: 0f
            )
        } else null
        return ParsedParaResult(paragraph, images, hasPageBreak)
    }

    private fun parseTable(
        parser: XmlPullParser,
        rels: Map<String, String>,
        zip: ZipFile,
        bitmapCache: MutableMap<String, Bitmap>,
        numberingFormats: Map<String, String>,
        styles: Map<String, WordStyleDef>
    ): DocxBlock.Table? {
        val startDepth = parser.depth
        val rows = mutableListOf<List<DocxTableCell>>()
        val gridCols = mutableListOf<Float>()
        var currentRow: MutableList<DocxTableCell>? = null

        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == startDepth) && event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (localName(parser.name)) {
                        "gridCol" -> {
                            val wTwips = getAttrByLocalName(parser, "w")?.toFloatOrNull() ?: 1440f
                            gridCols.add(wTwips.coerceAtLeast(120f))
                        }
                        "tr" -> currentRow = mutableListOf()
                        "tc" -> {
                            val cell = parseTableCell(
                                parser, rels, zip, bitmapCache,
                                isHeaderRow = rows.isEmpty(),
                                numberingFormats = numberingFormats,
                                styles = styles
                            )
                            currentRow?.add(cell)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (localName(parser.name) == "tr") {
                        currentRow?.let { if (it.isNotEmpty()) rows.add(it) }
                        currentRow = null
                    }
                }
            }
            event = parser.next()
        }
        if (rows.isEmpty()) return null
        val totalW = gridCols.sum().takeIf { it > 0f } ?: 1f
        val weights = if (gridCols.isNotEmpty()) gridCols.map { it / totalW } else emptyList()
        return DocxBlock.Table(rows = rows, columnWeights = weights)
    }

    private fun parseTableCell(
        parser: XmlPullParser,
        rels: Map<String, String>,
        zip: ZipFile,
        bitmapCache: MutableMap<String, Bitmap>,
        isHeaderRow: Boolean,
        numberingFormats: Map<String, String>,
        styles: Map<String, WordStyleDef>
    ): DocxTableCell {
        val startDepth = parser.depth
        val paras = mutableListOf<DocxBlock.Paragraph>()
        val cellImages = mutableListOf<DocxBlock.Image>()
        var fillColor: Int? = null
        var colSpan = 1
        var isVerticalMergedContinuation = false
        val localCounters = HashMap<String, Int>()

        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == startDepth) && event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (localName(parser.name)) {
                    "shd" -> {
                        val fill = getAttrByLocalName(parser, "fill")
                        if (!fill.equals("auto", ignoreCase = true)) {
                            fillColor = OfficeColorUtil.parseHexColor(fill)
                        }
                    }
                    "gridSpan" -> {
                        colSpan = getValAttr(parser)?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                    }
                    "vMerge" -> {
                        val v = getValAttr(parser)
                        if (v == null || !v.equals("restart", ignoreCase = true)) {
                            isVerticalMergedContinuation = true
                        }
                    }
                    "p" -> {
                        val res = parseParagraphWithImagesAndBreak(
                            parser, rels, zip, bitmapCache, numberingFormats, localCounters, styles
                        )
                        if (res.paragraph != null) paras.add(res.paragraph)
                        if (res.images.isNotEmpty()) cellImages.addAll(res.images)
                    }
                }
            }
            event = parser.next()
        }
        return DocxTableCell(
            paragraphs = paras,
            fillColorArgb = fillColor,
            colSpan = colSpan,
            isHeader = isHeaderRow,
            images = cellImages,
            isVerticalMergedContinuation = isVerticalMergedContinuation
        )
    }

    private fun parseNumberingFormats(zip: ZipFile): Map<String, String> {
        val xml = readEntryTextSafe(zip, "word/numbering.xml", MAX_AUX_XML_BYTES) ?: return emptyMap()
        val abstractLevelFmt = mutableMapOf<String, String>()
        val numToAbstract = mutableMapOf<String, String>()
        runCatching {
            val parser = newParser(xml)
            var currentAbstractId: String? = null
            var currentLvl = "0"
            var currentNumId: String? = null
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> when (localName(parser.name)) {
                        "abstractNum" -> currentAbstractId = getAttrByLocalName(parser, "abstractNumId")
                        "lvl" -> currentLvl = getAttrByLocalName(parser, "ilvl") ?: "0"
                        "numFmt" -> {
                            val fmt = getValAttr(parser)
                            if (currentAbstractId != null && !fmt.isNullOrBlank()) {
                                abstractLevelFmt["${currentAbstractId}_$currentLvl"] = fmt
                                if (currentLvl == "0") abstractLevelFmt[currentAbstractId] = fmt
                            }
                        }
                        "num" -> currentNumId = getAttrByLocalName(parser, "numId")
                        "abstractNumId" -> {
                            val absId = getValAttr(parser)
                            if (currentNumId != null && !absId.isNullOrBlank()) {
                                numToAbstract[currentNumId] = absId
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> when (localName(parser.name)) {
                        "abstractNum" -> currentAbstractId = null
                        "num" -> currentNumId = null
                    }
                }
                event = parser.next()
            }
        }
        val result = mutableMapOf<String, String>()
        numToAbstract.forEach { (numId, absId) ->
            abstractLevelFmt[absId]?.let { result[numId] = it }
            for (lvl in 0..5) {
                abstractLevelFmt["${absId}_$lvl"]?.let { result["${numId}_$lvl"] = it }
            }
        }
        return result
    }

    private fun extractHeadersOrFooters(zip: ZipFile, prefix: String): List<String> {
        val entries = zip.entries().toList()
            .filter { it.name.startsWith("word/$prefix") && it.name.endsWith(".xml") }
            .sortedBy { it.name }
            .take(3)
        return entries.mapNotNull { entry ->
            runCatching {
                val xml = readEntryTextSafe(zip, entry.name, MAX_AUX_XML_BYTES) ?: return@mapNotNull null
                val parser = newParser(xml)
                val sb = StringBuilder()
                var inText = false
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> if (localName(parser.name) == "t") inText = true
                        XmlPullParser.TEXT -> if (inText) sb.append(parser.text.orEmpty())
                        XmlPullParser.END_TAG -> {
                            val t = localName(parser.name)
                            if (t == "t") inText = false
                            if (t == "p" && sb.isNotEmpty() && !sb.endsWith(" ")) sb.append(" ")
                        }
                    }
                    event = parser.next()
                }
                sb.toString().trim().takeIf { it.isNotBlank() }?.take(180)
            }.getOrNull()
        }.distinct()
    }

    private fun parseJc(value: String?): OfficeTextAlign = when (value?.lowercase()) {
        "center" -> OfficeTextAlign.CENTER
        "right", "end" -> OfficeTextAlign.END
        "both", "distribute" -> OfficeTextAlign.JUSTIFY
        else -> OfficeTextAlign.START
    }

    private fun isMonospaceFontName(name: String): Boolean {
        val l = name.lowercase()
        return l.contains("courier") || l.contains("consolas") || l.contains("monaco") ||
            l.contains("menlo") || l.contains("mono") || l.contains("fira code")
    }

    private fun mapWordHighlightColor(name: String?): Int? = when (name?.lowercase()) {
        "yellow" -> AndroidColor.parseColor("#FEF08A")
        "green" -> AndroidColor.parseColor("#BBF7D0")
        "cyan" -> AndroidColor.parseColor("#A5F3FC")
        "magenta" -> AndroidColor.parseColor("#F5D0FE")
        "blue" -> AndroidColor.parseColor("#BFDBFE")
        "red" -> AndroidColor.parseColor("#FECACA")
        "lightgray", "lightgrey" -> AndroidColor.parseColor("#E2E8F0")
        else -> null
    }

    private fun parseRelationships(zip: ZipFile, relsPath: String): Map<String, String> {
        val xml = readEntryTextSafe(zip, relsPath, MAX_AUX_XML_BYTES) ?: return emptyMap()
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

    private fun decodeZipBitmap(
        zip: ZipFile,
        entryPath: String,
        cache: MutableMap<String, Bitmap>
    ): Bitmap? {
        cache[entryPath]?.takeIf { !it.isRecycled }?.let { return it }
        val cleanPath = entryPath.trimStart('/')
        val entry = zip.getEntry(cleanPath)
            ?: zip.entries().asSequence().firstOrNull { it.name.trimStart('/').equals(cleanPath, ignoreCase = true) }
            ?: return null
        if (entry.size > MAX_MEDIA_BYTES) return null
        return runCatching {
            val bytes = zip.getInputStream(entry).use { it.readBytes() }
            if (bytes.isEmpty() || bytes.size > MAX_MEDIA_BYTES) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val budgetArr = parseMediaBudgetUsed.get() ?: LongArray(1)
            val usedBytes = budgetArr[0]
            val targetCap = when {
                usedBytes >= MAX_CUMULATIVE_MEDIA_BYTES -> 960
                usedBytes >= (MAX_CUMULATIVE_MEDIA_BYTES * 2L) / 3L -> 1440
                else -> MAX_IMAGE_DIM_PX
            }
            var sample = 1
            while (bounds.outWidth / sample > targetCap || bounds.outHeight / sample > targetCap) {
                sample *= 2
            }
            if (targetCap < MAX_IMAGE_DIM_PX && (bounds.outWidth > targetCap || bounds.outHeight > targetCap)) {
                parseDownscaledMedia.get()?.set(0, true)
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = try {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            } catch (_: OutOfMemoryError) {
                parseDownscaledMedia.get()?.set(0, true)
                opts.inSampleSize = (sample * 2).coerceAtLeast(2)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            }
            if (bmp != null) {
                val estBytes = runCatching { bmp.allocationByteCount.toLong() }
                    .getOrDefault(0L)
                    .takeIf { it > 0L }
                    ?: (bmp.width.toLong() * bmp.height.toLong() * 4L)
                budgetArr[0] = usedBytes + estBytes
                cache[entryPath] = bmp
            }
            bmp
        }.getOrNull()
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

    private fun getValAttr(parser: XmlPullParser): String? {
        for (i in 0 until parser.attributeCount) {
            if (localName(parser.getAttributeName(i)) == "val") {
                return parser.getAttributeValue(i)
            }
        }
        return null
    }

    private fun getEmbedAttr(parser: XmlPullParser): String? = getAttrByLocalName(parser, "embed")

    private fun getAttrByLocalName(parser: XmlPullParser, targetLocal: String): String? {
        for (i in 0 until parser.attributeCount) {
            if (localName(parser.getAttributeName(i)) == targetLocal) {
                return parser.getAttributeValue(i)
            }
        }
        return null
    }

    private fun newParser(xml: String): XmlPullParser =
        XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser().apply {
            setInput(StringReader(xml.removePrefix("\uFEFF").trimStart()))
        }

    private fun readEntryTextSafe(zip: ZipFile, path: String, maxBytes: Int): String? {
        val cleanPath = path.trimStart('/')
        val entry = zip.getEntry(cleanPath)
            ?: zip.entries().asSequence().firstOrNull { it.name.trimStart('/').equals(cleanPath, ignoreCase = true) }
            ?: return null
        if (entry.size > maxBytes.toLong()) return null
        return runCatching {
            zip.getInputStream(entry).use { input ->
                val buffer = ByteArray(8192)
                val out = java.io.ByteArrayOutputStream()
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) return@use null
                    out.write(buffer, 0, read)
                }
                out.toString(Charsets.UTF_8.name())
            }
        }.getOrNull()
    }

    private fun localName(raw: String): String = raw.substringAfter(':')
}
