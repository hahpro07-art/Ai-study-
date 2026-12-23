package com.example.domain.office

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.StringReader
import java.util.zip.ZipFile

/**
 * Pure-Kotlin offline Word (.docx) visual parser.
 * Extracts styled paragraphs (headings, bold, italic, underline, strike, colors, highlight,
 * alignment, RTL, bullets, shading), inline embedded images (word/media/), and tables.
 */
object DocxVisualParser {

    private const val MAX_IMAGE_DIM_PX = 1024
    private const val MAX_MEDIA_BYTES = 12 * 1024 * 1024

    suspend fun parse(file: File): DocxDocument = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() < 20L) {
            return@withContext DocxDocument(warningMessage = "Word file is missing or empty.")
        }
        try {
            ZipFile(file).use { zip ->
                val rels = parseRelationships(zip, "word/_rels/document.xml.rels")
                val xml = zip.getEntry("word/document.xml")?.let { entry ->
                    zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                } ?: return@withContext DocxDocument(warningMessage = "Invalid DOCX structure.")

                val bitmapCache = HashMap<String, Bitmap>()
                val blocks = parseDocumentBlocks(xml, rels, zip, bitmapCache)
                DocxDocument(blocks = blocks)
            }
        } catch (e: Exception) {
            DocxDocument(warningMessage = e.message ?: "Unable to parse DOCX file.")
        }
    }

    private fun parseDocumentBlocks(
        xml: String,
        rels: Map<String, String>,
        zip: ZipFile,
        bitmapCache: MutableMap<String, Bitmap>
    ): List<DocxBlock> {
        val blocks = mutableListOf<DocxBlock>()
        val parser = newParser(xml)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (localName(parser.name)) {
                    "p" -> {
                        val (para, images) = parseParagraphWithImages(parser, rels, zip, bitmapCache)
                        if (para != null) blocks.add(para)
                        blocks.addAll(images)
                    }
                    "tbl" -> {
                        parseTable(parser, rels, zip, bitmapCache)?.let { blocks.add(it) }
                    }
                }
            }
            event = parser.next()
        }
        return blocks
    }

    private fun parseParagraphWithImages(
        parser: XmlPullParser,
        rels: Map<String, String>,
        zip: ZipFile,
        bitmapCache: MutableMap<String, Bitmap>
    ): Pair<DocxBlock.Paragraph?, List<DocxBlock.Image>> {
        val startDepth = parser.depth
        val runs = mutableListOf<DocxRun>()
        val images = mutableListOf<DocxBlock.Image>()

        var headingLevel = 0
        var align = OfficeTextAlign.START
        var isRtl = false
        var bulletPrefix: String? = null
        var indentLevel = 0
        var shadingColor: Int? = null
        var hasLeftBorder = false

        var inPPr = false
        var inNumPr = false
        var inRun = false
        var inRPr = false
        var inText = false

        var runBuf = StringBuilder()
        var bold = false
        var italic = false
        var underline = false
        var strike = false
        var sizeSp: Float? = null
        var colorArgb: Int? = null
        var highlightArgb: Int? = null

        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == startDepth) && event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = localName(parser.name)
                    when {
                        tag == "pPr" -> inPPr = true
                        inPPr && tag == "pStyle" -> {
                            val styleVal = getValAttr(parser)?.lowercase().orEmpty()
                            headingLevel = when {
                                styleVal == "title" || styleVal.contains("heading1") || styleVal == "heading 1" || styleVal == "1" -> 1
                                styleVal.contains("heading2") || styleVal == "heading 2" || styleVal == "subtitle" -> 2
                                styleVal.contains("heading3") || styleVal == "heading 3" -> 3
                                styleVal.contains("heading4") || styleVal == "heading 4" -> 4
                                styleVal.startsWith("heading") -> 5
                                else -> 0
                            }
                        }
                        inPPr && tag == "jc" -> {
                            align = when (getValAttr(parser)?.lowercase()) {
                                "center" -> OfficeTextAlign.CENTER
                                "right", "end" -> OfficeTextAlign.END
                                "both", "distribute" -> OfficeTextAlign.JUSTIFY
                                else -> OfficeTextAlign.START
                            }
                        }
                        inPPr && tag == "bidi" -> {
                            val v = getValAttr(parser)
                            isRtl = v == null || v == "1" || v.equals("true", ignoreCase = true)
                        }
                        inPPr && tag == "numPr" -> {
                            inNumPr = true
                            bulletPrefix = "•"
                        }
                        inPPr && inNumPr && tag == "ilvl" -> {
                            indentLevel = getValAttr(parser)?.toIntOrNull()?.coerceIn(0, 5) ?: 0
                        }
                        inPPr && tag == "shd" -> {
                            val fill = parser.getAttributeValue(null, "w:fill")
                                ?: parser.getAttributeValue(null, "fill")
                            if (!fill.equals("auto", ignoreCase = true)) {
                                shadingColor = OfficeColorUtil.parseHexColor(fill)
                            }
                        }
                        inPPr && (tag == "left" || tag == "start") -> {
                            val sz = parser.getAttributeValue(null, "w:sz") ?: parser.getAttributeValue(null, "sz")
                            if ((sz?.toIntOrNull() ?: 0) > 0) hasLeftBorder = true
                        }
                        tag == "r" -> {
                            inRun = true
                            runBuf = StringBuilder()
                            bold = false
                            italic = false
                            underline = false
                            strike = false
                            sizeSp = null
                            colorArgb = null
                            highlightArgb = null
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
                                sizeSp = (it / 2f).coerceIn(9f, 36f)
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
                        tag == "t" && inRun -> inText = true
                        tag == "tab" && inRun -> runBuf.append("    ")
                        tag == "br" && inRun -> runBuf.append("\n")
                        tag == "blip" -> {
                            val embed = getEmbedAttr(parser)
                            val target = embed?.let { rels[it] }
                            if (target != null) {
                                val bmp = decodeZipBitmap(zip, normalizeZipPath("word", target), bitmapCache)
                                if (bmp != null) {
                                    val ratio = if (bmp.height > 0) (bmp.width.toFloat() / bmp.height.toFloat()).coerceIn(0.4f, 3.2f) else 1.6f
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
                        "pPr" -> inPPr = false
                        "t" -> inText = false
                        "rPr" -> inRPr = false
                        "r" -> {
                            if (runBuf.isNotEmpty()) {
                                val str = runBuf.toString()
                                if (!isRtl && str.any { it in '\u0600'..'\u06FF' }) isRtl = true
                                runs.add(
                                    DocxRun(
                                        text = str,
                                        bold = bold,
                                        italic = italic,
                                        underline = underline,
                                        strike = strike,
                                        fontSizeSp = sizeSp,
                                        colorArgb = colorArgb,
                                        highlightArgb = highlightArgb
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

        val hasText = runs.any { it.text.isNotBlank() }
        val paragraph = if (hasText) {
            DocxBlock.Paragraph(
                runs = runs,
                headingLevel = headingLevel,
                align = align,
                isRtl = isRtl,
                bulletPrefix = bulletPrefix,
                indentLevel = indentLevel,
                shadingColorArgb = shadingColor,
                hasLeftBorder = hasLeftBorder
            )
        } else null
        return paragraph to images
    }

    private fun parseTable(
        parser: XmlPullParser,
        rels: Map<String, String>,
        zip: ZipFile,
        bitmapCache: MutableMap<String, Bitmap>
    ): DocxBlock.Table? {
        val startDepth = parser.depth
        val rows = mutableListOf<List<DocxTableCell>>()
        var currentRow: MutableList<DocxTableCell>? = null

        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == startDepth) && event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (localName(parser.name)) {
                        "tr" -> currentRow = mutableListOf()
                        "tc" -> {
                            val cell = parseTableCell(parser, rels, zip, bitmapCache, isHeaderRow = rows.isEmpty())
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
        return if (rows.isNotEmpty()) DocxBlock.Table(rows) else null
    }

    private fun parseTableCell(
        parser: XmlPullParser,
        rels: Map<String, String>,
        zip: ZipFile,
        bitmapCache: MutableMap<String, Bitmap>,
        isHeaderRow: Boolean
    ): DocxTableCell {
        val startDepth = parser.depth
        val paras = mutableListOf<DocxBlock.Paragraph>()
        var fillColor: Int? = null
        var colSpan = 1

        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.depth == startDepth) && event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (localName(parser.name)) {
                    "shd" -> {
                        val fill = parser.getAttributeValue(null, "w:fill") ?: parser.getAttributeValue(null, "fill")
                        if (!fill.equals("auto", ignoreCase = true)) {
                            fillColor = OfficeColorUtil.parseHexColor(fill)
                        }
                    }
                    "gridSpan" -> {
                        colSpan = getValAttr(parser)?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                    }
                    "p" -> {
                        val (para, _) = parseParagraphWithImages(parser, rels, zip, bitmapCache)
                        if (para != null) paras.add(para)
                    }
                }
            }
            event = parser.next()
        }
        return DocxTableCell(
            paragraphs = paras,
            fillColorArgb = fillColor,
            colSpan = colSpan,
            isHeader = isHeaderRow
        )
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
        val entry = zip.getEntry(relsPath) ?: return emptyMap()
        val xml = runCatching {
            zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull() ?: return emptyMap()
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
        val entry = zip.getEntry(entryPath) ?: return null
        if (entry.size > MAX_MEDIA_BYTES) return null
        return runCatching {
            val bytes = zip.getInputStream(entry).use { it.readBytes() }
            if (bytes.isEmpty() || bytes.size > MAX_MEDIA_BYTES) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > MAX_IMAGE_DIM_PX || bounds.outHeight / sample > MAX_IMAGE_DIM_PX) {
                sample *= 2
            }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            if (bmp != null) cache[entryPath] = bmp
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

    private fun getEmbedAttr(parser: XmlPullParser): String? {
        for (i in 0 until parser.attributeCount) {
            if (localName(parser.getAttributeName(i)) == "embed") {
                return parser.getAttributeValue(i)
            }
        }
        return null
    }

    private fun newParser(xml: String): XmlPullParser =
        XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser().apply {
            setInput(StringReader(xml))
        }

    private fun localName(raw: String): String = raw.substringAfter(':')
}
