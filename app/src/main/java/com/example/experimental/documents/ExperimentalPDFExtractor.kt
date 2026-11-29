package com.example.experimental.documents

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File

data class ExperimentalExtractedTable(
    val pageNumber: Int,
    val rows: List<List<String>>,
    val rawText: String
)

data class ExperimentalExtractedPage(
    val pageNumber: Int,
    val rawText: String,
    val reconstructedParagraphs: List<String>,
    val detectedHeadings: List<String>,
    val extractedTables: List<ExperimentalExtractedTable>,
    val needsOcr: Boolean
)

data class ExperimentalParsedDocument(
    val documentId: String,
    val documentName: String,
    val totalPages: Int,
    val pages: List<ExperimentalExtractedPage>
)

/**
 * Isolated, read-only PDF & document structure extractor for the Experimental AI Engine.
 *
 * Capabilities:
 * 1. Text extraction per page using PDFBox (`PDDocument` + `PDFTextStripper`) without modifying
 *    or locking any production PDF file.
 * 2. Strict 1-based page number preservation.
 * 3. Heading detection (numbered academic headings, uppercase titles, and Arabic section titles).
 * 4. Paragraph reconstruction (re-joining wrapped lines while preserving structural breaks).
 * 5. Table extraction (detecting pipe/tab/multi-column aligned rows).
 * 6. Scanned page detection (`needsOcr = true` when extractable text is below threshold) with
 *    a pluggable [ExperimentalOcrCallback] for local OCR engines (e.g., Tesseract / local Vision).
 */
fun interface ExperimentalOcrCallback {
    fun performOcrOnPage(documentId: String, pageNumber: Int): String?
}

object ExperimentalPDFExtractor {

    private val numberedHeadingRegex = Regex(
        """^(?:(?:Chapter|Section|Unit|Part|الفصل|الوحدة|المبحث|أولاً|ثانياً|ثالثاً)\s+\d+[:.\-\s]*|[0-9]+(?:\.[0-9]+){0,3}\s+[A-Z\u0600-\u06FF]|[IVXLCDM]+\.\s+[A-Z\u0600-\u06FF]).{2,95}$""",
        RegexOption.IGNORE_CASE
    )

    private val allCapsHeadingRegex = Regex("""^[A-Z][A-Z0-9\s\-:,()/]{3,75}$""")

    /**
     * Reads a PDF file in strictly read-only mode and extracts structured pages.
     */
    fun extractFromPdfFile(
        pdfFile: File,
        documentId: String,
        documentName: String = pdfFile.name,
        ocrCallback: ExperimentalOcrCallback? = null
    ): ExperimentalParsedDocument {
        require(pdfFile.exists() && pdfFile.canRead()) {
            "ExperimentalPDFExtractor cannot read file: ${pdfFile.absolutePath}"
        }

        PDDocument.load(pdfFile).use { pdDoc ->
            val totalPages = pdDoc.numberOfPages.coerceAtLeast(0)
            val stripper = PDFTextStripper().apply {
                sortByPosition = true
            }
            val rawPageTexts = LinkedHashMap<Int, String>()
            for (pageIndex in 1..totalPages) {
                stripper.startPage = pageIndex
                stripper.endPage = pageIndex
                val extracted = runCatching { stripper.getText(pdDoc) }.getOrDefault("").trim()
                rawPageTexts[pageIndex] = extracted
            }
            return extractFromRawPages(
                documentId = documentId,
                documentName = documentName,
                rawPages = rawPageTexts,
                ocrCallback = ocrCallback
            )
        }
    }

    /**
     * Builds an [ExperimentalParsedDocument] from a map of `1-based pageNumber -> rawPageText`.
     * Useful both for PDFBox extraction and for deterministic JVM testing without binary PDFs.
     */
    fun extractFromRawPages(
        documentId: String,
        documentName: String,
        rawPages: Map<Int, String>,
        ocrCallback: ExperimentalOcrCallback? = null
    ): ExperimentalParsedDocument {
        val sortedEntries = rawPages.entries.sortedBy { it.key }
        val extractedPages = sortedEntries.map { (pageNum, initialText) ->
            var effectiveText = initialText.trim()
            val initiallySparse = effectiveText.replace(Regex("\\s+"), "").length < 25

            if (initiallySparse && ocrCallback != null) {
                val ocrText = runCatching { ocrCallback.performOcrOnPage(documentId, pageNum) }
                    .getOrNull()?.trim().orEmpty()
                if (ocrText.isNotBlank()) {
                    effectiveText = ocrText
                }
            }

            val stillNeedsOcr = effectiveText.replace(Regex("\\s+"), "").length < 25
            val headings = detectHeadings(effectiveText)
            val tables = extractTables(pageNum, effectiveText)
            val paragraphs = reconstructParagraphs(effectiveText)

            ExperimentalExtractedPage(
                pageNumber = pageNum,
                rawText = effectiveText,
                reconstructedParagraphs = paragraphs,
                detectedHeadings = headings,
                extractedTables = tables,
                needsOcr = stillNeedsOcr
            )
        }

        return ExperimentalParsedDocument(
            documentId = documentId,
            documentName = documentName,
            totalPages = extractedPages.size,
            pages = extractedPages
        )
    }

    fun detectHeadings(pageText: String): List<String> {
        if (pageText.isBlank()) return emptyList()
        val headings = mutableListOf<String>()
        for (rawLine in pageText.lines()) {
            val line = rawLine.trim()
            if (line.length !in 4..100) continue
            if (line.endsWith(".") || line.endsWith("۔")) continue

            val isMarkdownHeading = line.startsWith("#")
            val isNumbered = numberedHeadingRegex.matches(line)
            val isAllCaps = allCapsHeadingRegex.matches(line) && line.any { it.isLetter() }
            if (isMarkdownHeading || isNumbered || isAllCaps) {
                headings.add(line.removePrefix("###").removePrefix("##").removePrefix("#").trim())
            }
        }
        return headings.distinct()
    }

    fun reconstructParagraphs(pageText: String): List<String> {
        if (pageText.isBlank()) return emptyList()
        val lines = pageText.lines()
        val paragraphs = mutableListOf<String>()
        val current = StringBuilder()

        fun flushCurrent() {
            val text = current.toString().trim()
            if (text.isNotEmpty()) {
                paragraphs.add(text)
            }
            current.clear()
        }

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) {
                flushCurrent()
                continue
            }
            val isBullet = line.startsWith("•") || line.startsWith("-") || line.startsWith("*") ||
                Regex("""^\d+[.)]\s+.*""").matches(line)
            val isHeading = numberedHeadingRegex.matches(line) || allCapsHeadingRegex.matches(line)

            if (isBullet || isHeading) {
                flushCurrent()
                paragraphs.add(line)
                continue
            }

            if (current.isEmpty()) {
                current.append(line)
            } else {
                // Reconnect soft-hyphenated words at line wraps
                if (current.endsWith("-") && line.firstOrNull()?.isLowerCase() == true) {
                    current.setLength(current.length - 1)
                    current.append(line)
                } else {
                    current.append(' ').append(line)
                }
            }
        }
        flushCurrent()
        return paragraphs
    }

    fun extractTables(pageNumber: Int, pageText: String): List<ExperimentalExtractedTable> {
        if (pageText.isBlank()) return emptyList()
        val tables = mutableListOf<ExperimentalExtractedTable>()
        val currentRows = mutableListOf<List<String>>()
        val currentRaw = mutableListOf<String>()

        fun flushTable() {
            if (currentRows.size >= 2) {
                tables.add(
                    ExperimentalExtractedTable(
                        pageNumber = pageNumber,
                        rows = currentRows.toList(),
                        rawText = currentRaw.joinToString("\n")
                    )
                )
            }
            currentRows.clear()
            currentRaw.clear()
        }

        for (rawLine in pageText.lines()) {
            val line = rawLine.trim()
            val isPipeRow = line.count { it == '|' } >= 2
            val isTabRow = line.count { it == '\t' } >= 2
            val isMultiSpaceColumnRow = Regex("""\S+\s{3,}\S+\s{3,}\S+""").containsMatchIn(line)

            if (isPipeRow || isTabRow || isMultiSpaceColumnRow) {
                // Skip pure markdown separator rows like |---|---|
                if (Regex("""^[|\s:\-]+$""").matches(line)) continue
                val cells = when {
                    isPipeRow -> line.trim('|').split('|').map { it.trim() }.filter { it.isNotEmpty() }
                    isTabRow -> line.split('\t').map { it.trim() }.filter { it.isNotEmpty() }
                    else -> line.split(Regex("""\s{3,}""")).map { it.trim() }.filter { it.isNotEmpty() }
                }
                if (cells.size >= 2) {
                    currentRows.add(cells)
                    currentRaw.add(line)
                }
            } else {
                flushTable()
            }
        }
        flushTable()
        return tables
    }
}
