package com.example.domain.pdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.FileInputStream
import java.io.StringReader
import java.util.zip.ZipInputStream

enum class DocumentFormat(val badge: String, val extension: String) {
    PDF("PDF", "pdf"),
    DOCX("DOCX", "docx"),
    PPTX("PPTX", "pptx"),
    XLSX("XLSX", "xlsx"),
    EPUB("EPUB", "epub"),
    TXT("TXT", "txt"),
    IMAGE("IMG", "jpg");

    companion object {
        fun detect(fileName: String, mimeType: String? = null): DocumentFormat {
            val lower = fileName.lowercase()
            val mime = mimeType?.lowercase().orEmpty()
            return when {
                lower.endsWith(".pdf") || mime.contains("pdf") -> PDF
                lower.endsWith(".docx") || mime.contains("wordprocessingml") -> DOCX
                lower.endsWith(".pptx") || mime.contains("presentationml") -> PPTX
                lower.endsWith(".xlsx") || mime.contains("spreadsheetml") -> XLSX
                lower.endsWith(".epub") || mime.contains("epub") -> EPUB
                lower.endsWith(".txt") || lower.endsWith(".md") || mime.startsWith("text/") -> TXT
                lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                    lower.endsWith(".png") || lower.endsWith(".webp") ||
                    mime.startsWith("image/") -> IMAGE
                else -> PDF
            }
        }

        fun fromBadge(raw: String?): DocumentFormat =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) || it.badge.equals(raw, ignoreCase = true) } ?: PDF

        fun fromStored(raw: String?): DocumentFormat = fromBadge(raw)
    }
}

data class ExtractedDocumentPage(
    val pageNumber: Int,
    val text: String,
    val headings: String = "",
    val hasDiagramOrImage: Boolean = false
)

/**
 * Pure-Kotlin multi-format academic document parser supporting DOCX, PPTX, TXT, and Images
 * using standard JDK ZipInputStream and Android XmlPullParser with zero third-party bloat.
 */
object MultiFormatDocumentExtractor {

    private const val MAX_CHARS_PER_LOGICAL_PAGE = 1900

    suspend fun extractDocxPages(file: File): List<ExtractedDocumentPage> = withContext(Dispatchers.IO) {
        val paragraphs = mutableListOf<String>()
        ZipInputStream(FileInputStream(file)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name.equals("word/document.xml", ignoreCase = true)) {
                    val xml = zip.bufferedReader(Charsets.UTF_8).readText()
                    paragraphs.addAll(parseWordXmlParagraphs(xml))
                    break
                }
                entry = zip.nextEntry
            }
        }
        paginateParagraphs(paragraphs)
    }

    suspend fun extractPptxSlides(file: File): List<ExtractedDocumentPage> = withContext(Dispatchers.IO) {
        val slideRegex = Regex("^ppt/slides/slide(\\d+)\\.xml$", RegexOption.IGNORE_CASE)
        val slideXmlMap = sortedMapOf<Int, String>()
        ZipInputStream(FileInputStream(file)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val match = slideRegex.matchEntire(entry.name)
                if (match != null) {
                    val slideNum = match.groupValues[1].toIntOrNull() ?: 0
                    if (slideNum > 0) {
                        slideXmlMap[slideNum] = zip.bufferedReader(Charsets.UTF_8).readText()
                    }
                }
                entry = zip.nextEntry
            }
        }
        if (slideXmlMap.isEmpty()) {
            return@withContext listOf(ExtractedDocumentPage(1, "", headings = "Slide 1"))
        }
        slideXmlMap.entries.mapIndexed { idx, (_, xml) ->
            val lines = parsePptxSlideLines(xml)
            val heading = lines.firstOrNull()?.take(110).orEmpty()
            ExtractedDocumentPage(
                pageNumber = idx + 1,
                text = lines.joinToString("\n").trim(),
                headings = heading,
                hasDiagramOrImage = xml.contains("blip", ignoreCase = true) || xml.contains("graphicData", ignoreCase = true)
            )
        }
    }

    suspend fun extractXlsxPages(file: File): List<ExtractedDocumentPage> = withContext(Dispatchers.IO) {
        val workbook = com.example.domain.office.XlsxVisualParser.parse(file)
        if (workbook.sheets.isEmpty()) {
            return@withContext listOf(ExtractedDocumentPage(1, "", headings = "Sheet 1"))
        }
        workbook.sheets.mapIndexed { idx, sheet ->
            val sb = StringBuilder()
            sb.append(sheet.name).append('\n')
            val maxIndexedRows = sheet.rowCount.coerceAtMost(120)
            for (r in 0 until maxIndexedRows) {
                val rowVals = (0 until sheet.colCount.coerceAtMost(24))
                    .mapNotNull { c -> sheet.cellAt(r, c)?.displayText?.takeIf { it.isNotBlank() } }
                if (rowVals.isNotEmpty()) {
                    sb.append(rowVals.joinToString(" | ")).append('\n')
                }
            }
            ExtractedDocumentPage(
                pageNumber = idx + 1,
                text = sb.toString().trim(),
                headings = sheet.name.take(110),
                hasDiagramOrImage = false
            )
        }
    }

    suspend fun extractTxtPages(file: File): List<ExtractedDocumentPage> = withContext(Dispatchers.IO) {
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
        val paragraphs = raw.split(Regex("\\r?\\n\\s*\\r?\\n"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        paginateParagraphs(paragraphs)
    }

    suspend fun extractEpubPages(file: File): List<ExtractedDocumentPage> = withContext(Dispatchers.IO) {
        val htmlEntries = sortedMapOf<String, String>()
        ZipInputStream(FileInputStream(file)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val lower = entry.name.lowercase()
                val isContentDoc = !entry.isDirectory &&
                    (lower.endsWith(".xhtml") || lower.endsWith(".html") || lower.endsWith(".htm")) &&
                    !lower.contains("toc") && !lower.contains("nav.")
                if (isContentDoc) {
                    val content = zip.bufferedReader(Charsets.UTF_8).readText()
                    htmlEntries[entry.name] = content
                }
                entry = zip.nextEntry
            }
        }
        val allParagraphs = mutableListOf<String>()
        for ((_, html) in htmlEntries) {
            allParagraphs.addAll(parseXhtmlToParagraphs(html))
        }
        paginateParagraphs(allParagraphs)
    }

    internal fun parseXhtmlToParagraphs(xhtml: String): List<String> {
        if (xhtml.isBlank()) return emptyList()
        val bodyOnly = xhtml
            .replace(Regex("(?is)<script.*?</script>"), " ")
            .replace(Regex("(?is)<style.*?</style>"), " ")
            .replace(Regex("(?is)<head.*?</head>"), " ")
            .replace(Regex("(?i)</(p|div|h1|h2|h3|h4|h5|h6|li|tr|blockquote|section)>"), "\n\n")
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
        return bodyOnly.split(Regex("\\r?\\n\\s*\\r?\\n"))
            .map { it.replace(Regex("[ \\t]+"), " ").trim() }
            .filter { it.length >= 2 }
    }

    suspend fun decodeSampledImageBitmap(file: File, maxDimensionPx: Int = 1280): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val width = bounds.outWidth
            val height = bounds.outHeight
            if (width <= 0 || height <= 0) return@runCatching null
            var inSampleSize = 1
            while (width / inSampleSize > maxDimensionPx || height / inSampleSize > maxDimensionPx) {
                inSampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return@runCatching null
            val oriented = applyExifOrientation(file, decoded)
            flattenAlphaOntoWhiteIfNeeded(oriented)
        }.getOrNull()
    }

    private fun applyExifOrientation(file: File, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return runCatching {
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) bitmap.recycle()
            rotated
        }.getOrDefault(bitmap)
    }

    private fun flattenAlphaOntoWhiteIfNeeded(bitmap: Bitmap): Bitmap {
        if (!bitmap.hasAlpha()) return bitmap
        return runCatching {
            val flattened = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(flattened)
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(bitmap, 0f, 0f, null)
            bitmap.recycle()
            flattened
        }.getOrDefault(bitmap)
    }

    internal fun parseWordXmlParagraphs(xml: String): List<String> {
        val paragraphs = mutableListOf<String>()
        runCatching {
            val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))
            var event = parser.eventType
            val currentPara = StringBuilder()
            var insideText = false
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        if (tag == "t") insideText = true
                        else if (tag == "tab") currentPara.append(" ")
                        else if (tag == "br") currentPara.append("\n")
                    }
                    XmlPullParser.TEXT -> {
                        if (insideText) currentPara.append(parser.text.orEmpty())
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        if (tag == "t") insideText = false
                        else if (tag == "p") {
                            val line = currentPara.toString().trim()
                            if (line.isNotEmpty()) paragraphs.add(line)
                            currentPara.setLength(0)
                        }
                    }
                }
                event = parser.next()
            }
            val trailing = currentPara.toString().trim()
            if (trailing.isNotEmpty()) paragraphs.add(trailing)
        }
        return paragraphs
    }

    internal fun parsePptxSlideLines(xml: String): List<String> {
        val lines = mutableListOf<String>()
        runCatching {
            val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))
            var event = parser.eventType
            val currentPara = StringBuilder()
            var insideText = false
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        if (tag == "t") insideText = true
                    }
                    XmlPullParser.TEXT -> {
                        if (insideText) currentPara.append(parser.text.orEmpty())
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name.substringAfter(':')
                        if (tag == "t") insideText = false
                        else if (tag == "p") {
                            val line = currentPara.toString().trim()
                            if (line.isNotEmpty()) lines.add(line)
                            currentPara.setLength(0)
                        }
                    }
                }
                event = parser.next()
            }
            val trailing = currentPara.toString().trim()
            if (trailing.isNotEmpty()) lines.add(trailing)
        }
        return lines
    }

    private fun paginateParagraphs(paragraphs: List<String>): List<ExtractedDocumentPage> {
        if (paragraphs.isEmpty()) {
            return listOf(ExtractedDocumentPage(pageNumber = 1, text = ""))
        }
        val pages = mutableListOf<ExtractedDocumentPage>()
        val buffer = StringBuilder()
        var firstLine = ""
        for (para in paragraphs) {
            if (buffer.isNotEmpty() && buffer.length + para.length + 2 > MAX_CHARS_PER_LOGICAL_PAGE) {
                pages.add(
                    ExtractedDocumentPage(
                        pageNumber = pages.size + 1,
                        text = buffer.toString().trim(),
                        headings = firstLine.take(110)
                    )
                )
                buffer.setLength(0)
                firstLine = ""
            }
            if (firstLine.isEmpty()) firstLine = para
            if (buffer.isNotEmpty()) buffer.append("\n\n")
            buffer.append(para)
        }
        if (buffer.isNotEmpty()) {
            pages.add(
                ExtractedDocumentPage(
                    pageNumber = pages.size + 1,
                    text = buffer.toString().trim(),
                    headings = firstLine.take(110)
                )
            )
        }
        return pages
    }
}
