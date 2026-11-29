package com.example.domain.pdf

import android.util.Log
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.zip.Inflater

data class ExtractedPageDraft(
    val pageNumber: Int, // 1-based
    val text: String,
    val headings: String,
    val hasDiagramOrImage: Boolean,
    val needsVisionOcr: Boolean,
    val extractionMethod: String = "PDFBOX",
    val qualityReport: PageExtractionQualityReport? = null
)

/**
 * Production native PDF text extractor:
 * 1. Primary engine: PDFBox-Android (`PDDocument` + `PDFTextStripper(sortByPosition = true)`),
 *    supporting Unicode, Arabic, CID fonts, `/ToUnicode` CMaps, compressed `/ObjStm` object streams,
 *    multi-column text positioning, tables, and per-page embedded `PDImageXObject` detection at 0 AI tokens.
 * 2. Fallback engine: Pure-Kotlin FlateDecode stream parser if PDFBox fails on a malformed file.
 * 3. Quality Gate: Evaluates every page via [PageExtractionQualityEvaluator] so clean digital pages
 *    never waste Vision OCR tokens while scanned/annotated/garbled pages are conservatively flagged.
 */
class NativePdfTextExtractor {

    private data class DecodedStream(
        val objectId: Int?,
        val text: String,
        val drawsImage: Boolean
    )

    private fun buildOcrFallbackDrafts(pageCount: Int): List<ExtractedPageDraft> =
        (1..pageCount).map { pageNum ->
            val quality = PageExtractionQualityEvaluator.evaluateNativeExtraction(
                pageNumber = pageNum,
                extractedText = "",
                hasVisualGraphics = true,
                extractionMethod = "FALLBACK_EMPTY"
            )
            ExtractedPageDraft(
                pageNumber = pageNum,
                text = "",
                headings = "",
                hasDiagramOrImage = true,
                needsVisionOcr = true,
                extractionMethod = "FALLBACK_EMPTY",
                qualityReport = quality
            )
        }

    private suspend fun tryExtractWithPdfBox(file: File, expectedPageCount: Int): List<ExtractedPageDraft>? {
        return try {
            PDDocument.load(file).use { doc ->
                val actualPages = doc.numberOfPages.coerceAtLeast(0)
                if (actualPages <= 0) return null
                val targetCount = expectedPageCount.coerceAtLeast(actualPages)
                val stripper = PDFTextStripper().apply {
                    sortByPosition = true
                    addMoreFormatting = true
                }
                val results = ArrayList<ExtractedPageDraft>(targetCount)
                for (pageNum in 1..targetCount) {
                    currentCoroutineContext().ensureActive()
                    if (pageNum > actualPages) {
                        val emptyReport = PageExtractionQualityEvaluator.evaluateNativeExtraction(
                            pageNumber = pageNum,
                            extractedText = "",
                            hasVisualGraphics = true,
                            extractionMethod = "PDFBOX"
                        )
                        results.add(
                            ExtractedPageDraft(
                                pageNumber = pageNum,
                                text = "",
                                headings = "",
                                hasDiagramOrImage = true,
                                needsVisionOcr = true,
                                extractionMethod = "PDFBOX",
                                qualityReport = emptyReport
                            )
                        )
                        continue
                    }
                    stripper.startPage = pageNum
                    stripper.endPage = pageNum
                    val rawText = runCatching { stripper.getText(doc) }.getOrDefault("")
                    val cleanText = cleanExtractedText(rawText)
                    val pdPage = doc.getPage(pageNum - 1)
                    val hasEmbeddedImage = runCatching {
                        val resources = pdPage.resources
                        val xNames = resources?.xObjectNames
                        xNames?.any { name ->
                            runCatching { resources.getXObject(name) is PDImageXObject }.getOrDefault(false)
                        } ?: false
                    }.getOrDefault(false)

                    val quality = PageExtractionQualityEvaluator.evaluateNativeExtraction(
                        pageNumber = pageNum,
                        extractedText = cleanText,
                        hasVisualGraphics = hasEmbeddedImage,
                        extractionMethod = "PDFBOX"
                    )
                    val readableQuality = !isLowQualityOrGarbledText(cleanText)
                    val meaningfulChars = cleanText.count { it.isLetterOrDigit() }
                    results.add(
                        ExtractedPageDraft(
                            pageNumber = pageNum,
                            text = if (readableQuality || meaningfulChars >= 12) cleanText else "",
                            headings = if (readableQuality) extractHeadings(cleanText) else "",
                            hasDiagramOrImage = hasEmbeddedImage || quality.hasVisualGraphics,
                            needsVisionOcr = quality.requiresOcr,
                            extractionMethod = "PDFBOX",
                            qualityReport = quality
                        )
                    )
                }
                results
            }
        } catch (e: Throwable) {
            runCatching {
                Log.w("NativePdfExtractor", "PDFBox extraction failed; falling back to stream parser: ${e.message}")
            }
            null
        }
    }

    suspend fun extractPages(file: File, pageCount: Int): List<ExtractedPageDraft> =
        withContext(Dispatchers.IO) {
            if (!file.exists() || pageCount <= 0) return@withContext emptyList()
            val pdfBoxDrafts = tryExtractWithPdfBox(file, pageCount)
            if (pdfBoxDrafts != null && pdfBoxDrafts.isNotEmpty()) {
                return@withContext pdfBoxDrafts
            }
            val fileLength = runCatching { file.length() }.getOrDefault(0L)
            if (fileLength <= 0L || fileLength > MAX_IN_MEMORY_PDF_BYTES) {
                return@withContext buildOcrFallbackDrafts(pageCount)
            }
            val bytes = try {
                file.readBytes()
            } catch (_: OutOfMemoryError) {
                return@withContext buildOcrFallbackDrafts(pageCount)
            } catch (_: Exception) {
                return@withContext emptyList()
            }
            val latin = try {
                String(bytes, StandardCharsets.ISO_8859_1)
            } catch (_: OutOfMemoryError) {
                return@withContext buildOcrFallbackDrafts(pageCount)
            }

            val imageObjectsCount = Regex("/Subtype\\s*/Image\\b").findAll(latin).count()
            val customFontEncodingCount = Regex("/ToUnicode\\b|/CIDFontType|/Identity-H\\b").findAll(latin).count()
            val hasCompressedObjStreams = latin.contains("/ObjStm") || latin.contains("/XObject") || Regex("\\bBI\\s").containsMatchIn(latin)
            val streamRegex = Regex("stream\\r?\\n([\\s\\S]*?)\\r?\\nendstream")
            val objIdBeforeStreamRegex = Regex("(\\d+)\\s+\\d+\\s+obj\\b")

            val textBlocks = mutableListOf<String>()
            val hasImageFlags = mutableListOf<Boolean>()
            val streamsByObjId = HashMap<Int, DecodedStream>()
            val streamSpans = mutableListOf<IntRange>()

            for (match in streamRegex.findAll(latin)) {
                currentCoroutineContext().ensureActive()
                streamSpans.add(match.range)
                val startIdx = match.range.first
                val dictLookback = latin.substring((startIdx - 700).coerceAtLeast(0), startIdx)
                val objId = objIdBeforeStreamRegex.findAll(dictLookback).lastOrNull()
                    ?.groupValues?.getOrNull(1)?.toIntOrNull()

                val isImageStream = dictLookback.contains("/Subtype /Image") ||
                    dictLookback.contains("/Subtype/Image")
                if (isImageStream) continue

                val isFlate = dictLookback.contains("/FlateDecode")
                val streamGroup = match.groups[1] ?: continue
                val startByte = streamGroup.range.first.coerceIn(0, bytes.size)
                val endByte = (streamGroup.range.last + 1).coerceIn(startByte, bytes.size)
                val rawStreamBytes = bytes.copyOfRange(startByte, endByte)

                val decodedContent = if (isFlate) {
                    inflateSafely(rawStreamBytes) ?: continue
                } else {
                    String(rawStreamBytes, StandardCharsets.ISO_8859_1)
                }

                val drawsImage = decodedContent.contains(" Do") || Regex("\\bBI\\s").containsMatchIn(decodedContent)
                if ((decodedContent.contains("BT") && decodedContent.contains("ET")) || drawsImage) {
                    val extracted = if (decodedContent.contains("BT")) {
                        parseTextOperators(decodedContent)
                    } else {
                        ""
                    }
                    if (extracted.isNotBlank() || drawsImage) {
                        textBlocks.add(extracted)
                        hasImageFlags.add(drawsImage)
                        if (objId != null) {
                            streamsByObjId[objId] = DecodedStream(objId, extracted, drawsImage)
                        }
                    }
                }
            }

            // Try exact /Type /Page -> /Contents object mapping when PDF page dictionaries are uncompressed
            val mappedPageEntries = if (streamsByObjId.isNotEmpty()) {
                mapPagesViaObjectTree(latin, streamSpans, streamsByObjId, pageCount)
            } else {
                null
            }

            // Map extracted stream blocks onto the exact PdfRenderer pageCount
            (1..pageCount).map { pageNum ->
                currentCoroutineContext().ensureActive()
                val rawPageText: String
                val pageDrawsImage: Boolean

                if (mappedPageEntries != null) {
                    val entry = mappedPageEntries[pageNum - 1]
                    rawPageText = entry.first.trim()
                    pageDrawsImage = entry.second
                } else {
                    rawPageText = when {
                        textBlocks.isEmpty() -> ""
                        textBlocks.size == pageCount -> textBlocks[pageNum - 1]
                        textBlocks.size > pageCount -> {
                            val start = ((pageNum - 1) * textBlocks.size) / pageCount
                            val end = (pageNum * textBlocks.size) / pageCount
                            textBlocks.subList(start, end.coerceAtLeast(start + 1).coerceAtMost(textBlocks.size))
                                .joinToString("\n")
                        }
                        else -> textBlocks.getOrElse(pageNum - 1) { "" }
                    }.trim()
                    pageDrawsImage = hasImageFlags.getOrElse(pageNum - 1) { false }
                }

                val cleanText = cleanExtractedText(rawPageText)
                val readableQuality = !isLowQualityOrGarbledText(cleanText)
                val meaningfulChars = cleanText.count { it.isLetterOrDigit() }
                val hasDiagram = pageDrawsImage ||
                    ((imageObjectsCount > 0 || hasCompressedObjStreams) && meaningfulChars < 120)

                val quality = PageExtractionQualityEvaluator.evaluateNativeExtraction(
                    pageNumber = pageNum,
                    extractedText = cleanText,
                    hasVisualGraphics = hasDiagram,
                    extractionMethod = "REGEX_FALLBACK"
                )

                // Trigger Vision OCR whenever quality gate flags it or garbled CID/compressed streams hid text
                val needsOcr = quality.requiresOcr || !readableQuality ||
                    (meaningfulChars < 45 && (hasDiagram || imageObjectsCount > 0 || customFontEncodingCount > 0 || hasCompressedObjStreams))

                ExtractedPageDraft(
                    pageNumber = pageNum,
                    text = if (readableQuality || meaningfulChars >= 12) cleanText else "",
                    headings = if (readableQuality) extractHeadings(cleanText) else "",
                    hasDiagramOrImage = hasDiagram,
                    needsVisionOcr = needsOcr,
                    extractionMethod = "REGEX_FALLBACK",
                    qualityReport = quality
                )
            }
        }

    /**
     * Resolves exact 1-based page content streams using `/Type /Pages` -> `/Kids` -> `/Type /Page` -> `/Contents`
     * when the PDF catalog/page tree is uncompressed. Returns null if the PDF uses compressed `/ObjStm`
     * or lacks standard page tree dictionaries, allowing clean fallback to stream order.
     */
    private fun mapPagesViaObjectTree(
        latin: String,
        streamSpans: List<IntRange>,
        streamsByObjId: Map<Int, DecodedStream>,
        expectedPageCount: Int
    ): List<Pair<String, Boolean>>? {
        // Mask out stream contents so regex only inspects object dictionaries
        val masked = StringBuilder(latin.length)
        var cursor = 0
        for (span in streamSpans) {
            if (span.first > cursor) {
                masked.append(latin, cursor, span.first)
            }
            cursor = (span.last + 1).coerceAtLeast(cursor)
        }
        if (cursor < latin.length) {
            masked.append(latin, cursor, latin.length)
        }
        val dictsOnly = masked.toString()

        val objRegex = Regex("(\\d+)\\s+\\d+\\s+obj\\b([\\s\\S]*?)endobj")
        val objectsById = HashMap<Int, String>()
        for (m in objRegex.findAll(dictsOnly)) {
            val id = m.groupValues[1].toIntOrNull() ?: continue
            objectsById[id] = m.groupValues[2]
        }
        if (objectsById.isEmpty()) return null

        val pagesNodeTypeRegex = Regex("/Type\\s*/Pages\\b")
        val leafPageTypeRegex = Regex("/Type\\s*/Page\\b")
        val kidsRegex = Regex("/Kids\\s*\\[([\\s\\S]*?)\\]")
        val refRegex = Regex("(\\d+)\\s+\\d+\\s+R")

        // Find root /Pages node (one without /Parent, or first /Type /Pages)
        val pagesEntries = objectsById.entries.filter { pagesNodeTypeRegex.containsMatchIn(it.value) }
        val rootPagesId = pagesEntries.firstOrNull { !it.value.contains("/Parent") }?.key
            ?: pagesEntries.firstOrNull()?.key

        val orderedLeafPageIds = mutableListOf<Int>()
        val visited = HashSet<Int>()

        fun walkPages(nodeId: Int) {
            if (!visited.add(nodeId) || orderedLeafPageIds.size > expectedPageCount + 8) return
            val dict = objectsById[nodeId] ?: return
            if (pagesNodeTypeRegex.containsMatchIn(dict)) {
                val kidsInner = kidsRegex.find(dict)?.groupValues?.getOrNull(1).orEmpty()
                for (refMatch in refRegex.findAll(kidsInner)) {
                    val childId = refMatch.groupValues[1].toIntOrNull() ?: continue
                    walkPages(childId)
                }
            } else if (leafPageTypeRegex.containsMatchIn(dict)) {
                orderedLeafPageIds.add(nodeId)
            }
        }

        if (rootPagesId != null) {
            walkPages(rootPagesId)
        }
        if (orderedLeafPageIds.size != expectedPageCount) {
            val allLeafIds = objectsById.entries
                .filter { leafPageTypeRegex.containsMatchIn(it.value) && !pagesNodeTypeRegex.containsMatchIn(it.value) }
                .sortedBy { it.key }
                .map { it.key }
            if (allLeafIds.size == expectedPageCount) {
                orderedLeafPageIds.clear()
                orderedLeafPageIds.addAll(allLeafIds)
            } else {
                return null
            }
        }

        val contentsArrayRegex = Regex("/Contents\\s*\\[([\\s\\S]*?)\\]")
        val contentsSingleRegex = Regex("/Contents\\s+(\\d+)\\s+\\d+\\s+R")
        var anyResolvedStream = false

        val results = orderedLeafPageIds.map { pageObjId ->
            val dict = objectsById[pageObjId].orEmpty()
            val contentIds = mutableListOf<Int>()
            val arrMatch = contentsArrayRegex.find(dict)
            if (arrMatch != null) {
                for (rm in refRegex.findAll(arrMatch.groupValues[1])) {
                    rm.groupValues[1].toIntOrNull()?.let { contentIds.add(it) }
                }
            } else {
                contentsSingleRegex.find(dict)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let {
                    contentIds.add(it)
                }
            }
            val joinedText = StringBuilder()
            var drawsImg = dict.contains("/XObject") || dict.contains("/Image")
            for (cid in contentIds) {
                val stream = streamsByObjId[cid]
                if (stream != null) {
                    anyResolvedStream = true
                    if (stream.text.isNotBlank()) {
                        if (joinedText.isNotEmpty()) joinedText.append('\n')
                        joinedText.append(stream.text)
                    }
                    if (stream.drawsImage) drawsImg = true
                }
            }
            joinedText.toString() to drawsImg
        }
        return if (anyResolvedStream) results else null
    }

    private fun inflateSafely(input: ByteArray): String? {
        if (input.isEmpty() || input.size > 8 * 1024 * 1024) return null
        val inflater = Inflater()
        return try {
            inflater.setInput(input)
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var totalBytes = 0
            while (!inflater.finished() && totalBytes < 4 * 1024 * 1024) {
                val count = inflater.inflate(buffer)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    output.write(buffer, 0, count)
                    totalBytes += count
                }
            }
            String(output.toByteArray(), StandardCharsets.ISO_8859_1)
        } catch (_: Exception) {
            null
        } finally {
            inflater.end()
        }
    }

    private fun parseTextOperators(content: String): String {
        val sb = StringBuilder()
        val btRegex = Regex("BT([\\s\\S]*?)ET")
        for (btMatch in btRegex.findAll(content)) {
            val block = btMatch.groupValues[1]
            // Literal strings (...) Tj / ' / "
            val literalRegex = Regex("\\(([^()\\\\]*(?:\\\\.[^()\\\\]*)*)\\)\\s*(?:Tj|'|\\\")")
            for (m in literalRegex.findAll(block)) {
                val piece = unescapePdfLiteral(m.groupValues[1])
                if (piece.isNotBlank()) {
                    sb.append(piece).append(' ')
                }
            }
            // Array TJ operator: [(hello) -20 (world)] TJ
            val tjArrayRegex = Regex("\\[([\\s\\S]*?)\\]\\s*TJ")
            for (arrMatch in tjArrayRegex.findAll(block)) {
                val inner = arrMatch.groupValues[1]
                val innerLiteral = Regex("\\(([^()\\\\]*(?:\\\\.[^()\\\\]*)*)\\)")
                val lineBuilder = StringBuilder()
                for (im in innerLiteral.findAll(inner)) {
                    lineBuilder.append(unescapePdfLiteral(im.groupValues[1]))
                }
                val innerHex = Regex("<([0-9A-Fa-f\\s]+)>")
                for (hm in innerHex.findAll(inner)) {
                    lineBuilder.append(decodePdfHexString(hm.groupValues[1]))
                }
                if (lineBuilder.isNotBlank()) {
                    sb.append(lineBuilder).append(' ')
                }
            }
            // Standalone hex string <...> Tj
            val hexTjRegex = Regex("<([0-9A-Fa-f\\s]+)>\\s*Tj")
            for (hm in hexTjRegex.findAll(block)) {
                val decoded = decodePdfHexString(hm.groupValues[1])
                if (decoded.isNotBlank()) {
                    sb.append(decoded).append(' ')
                }
            }
            sb.append('\n')
        }
        return sb.toString()
    }

    private fun unescapePdfLiteral(raw: String): String {
        val out = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (val next = raw[i + 1]) {
                    'n' -> { out.append('\n'); i += 2 }
                    'r' -> { out.append('\r'); i += 2 }
                    't' -> { out.append('\t'); i += 2 }
                    '(', ')', '\\' -> { out.append(next); i += 2 }
                    in '0'..'7' -> {
                        val oct = raw.substring(i + 1, (i + 4).coerceAtMost(raw.length))
                            .takeWhile { it in '0'..'7' }
                        out.append(oct.toInt(8).toChar())
                        i += 1 + oct.length
                    }
                    else -> { out.append(next); i += 2 }
                }
            } else {
                out.append(ch)
                i++
            }
        }
        return out.toString()
    }

    private fun decodePdfHexString(rawHex: String): String {
        val hex = rawHex.filter { !it.isWhitespace() }
        if (hex.length < 2) return ""
        val padded = if (hex.length % 2 == 1) "${hex}0" else hex
        val bytes = ByteArray(padded.length / 2) { idx ->
            padded.substring(idx * 2, idx * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
        }
        return when {
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
            bytes.size >= 2 && bytes[0] == 0x00.toByte() ->
                String(bytes, StandardCharsets.UTF_16BE)
            looksLikeUtf16BeUnicodeText(bytes) ->
                String(bytes, StandardCharsets.UTF_16BE)
            else -> String(bytes, StandardCharsets.UTF_8)
        }
    }

    private fun looksLikeUtf16BeUnicodeText(bytes: ByteArray): Boolean {
        if (bytes.size < 2 || bytes.size % 2 != 0) return false
        var hasNonAsciiPrintable = false
        for (i in bytes.indices step 2) {
            val codeUnit = ((bytes[i].toInt() and 0xFF) shl 8) or (bytes[i + 1].toInt() and 0xFF)
            val isValidChar = codeUnit == 0x0009 ||
                codeUnit == 0x000A ||
                codeUnit == 0x000D ||
                codeUnit in 0x0020..0x007E ||
                codeUnit in 0x00A0..0x024F ||
                codeUnit in 0x0370..0x03FF ||
                codeUnit in 0x0600..0x06FF ||
                codeUnit in 0x0750..0x077F ||
                codeUnit in 0x2000..0x22FF ||
                codeUnit in 0xFB50..0xFDFF ||
                codeUnit in 0xFE70..0xFEFF
            if (!isValidChar) return false
            if (codeUnit >= 0x0080) hasNonAsciiPrintable = true
        }
        return hasNonAsciiPrintable
    }

    private fun cleanExtractedText(raw: String): String = cleanScientificPdfText(raw)

    private fun extractHeadings(text: String): String {
        return text.lines()
            .map { it.trim() }
            .filter { line -> line.length in 5..90 && !line.endsWith(".") && line.any { it.isLetter() } }
            .take(4)
            .joinToString(" • ")
    }

    companion object {
        internal const val MAX_IN_MEMORY_PDF_BYTES: Long = 28L * 1024L * 1024L

        private val tableColSplitRegex = Regex("""(?:\t+| {3,})""")

        /**
         * Cleans extracted PDF text while strictly preserving scientific notation:
         * - ASCII printable, Latin-1/Extended (±, ×, ÷, µ, °, ², ³, ¹, fractions, diacritics)
         * - Greek & Coptic (α, β, γ, Δ, θ, λ, μ, π, σ, Σ, Ω)
         * - Arabic & Arabic Presentation Forms
         * - Superscripts/Subscripts (₀–₉, ⁰–⁹, ⁺, ⁻), Arrows (→, ←, ↔, ⇌, ⇄), Math Operators (≤, ≥, ≠, ≈, √, ∑, ∫, ∂, ∞, ∝)
         * Also reconstructs conservative multi-column tables before collapsing prose whitespace.
         */
        fun cleanScientificPdfText(raw: String): String {
            val filtered = raw.replace('\r', '\n').filter { ch ->
                ch == '\n' || ch == '\t' || ch == ' ' ||
                    ch.code in 0x0020..0x007E || // Basic Latin
                    ch.code in 0x00A0..0x024F || // Latin-1 Supplement & Extended (±, ×, ÷, µ, °, ², ³)
                    ch.code in 0x0370..0x03FF || // Greek & Coptic (α, β, γ, Δ, μ, Ω)
                    ch.code in 0x0600..0x06FF || // Arabic
                    ch.code in 0x0750..0x077F || // Arabic Supplement
                    ch.code in 0x08A0..0x08FF || // Arabic Extended-A
                    ch.code in 0x2000..0x23FF || // Punctuation, Superscripts/Subscripts, Arrows, Math & Technical Symbols
                    ch.code in 0xFB50..0xFDFF || // Arabic Presentation Forms-A
                    ch.code in 0xFE70..0xFEFF    // Arabic Presentation Forms-B
            }
            val tableReconstructed = reconstructConservativeTables(filtered)
            return tableReconstructed
                .lines()
                .joinToString("\n") { line ->
                    if (line.startsWith("|")) line.trim()
                    else line.replace(Regex("[ \\t]{2,}"), " ").trimEnd()
                }
                .replace(Regex("\\n{3,}"), "\n\n")
                .trim()
        }

        /**
         * Detects contiguous tabular runs (3+ lines with tab or >=3-space column gaps) and
         * converts them into structured Markdown tables while preserving headers, units, and
         * empty cells. If row widths are inconsistent/ragged, flags the block transparently
         * with `[table-structure-uncertain]` without inventing missing cell values.
         */
        fun reconstructConservativeTables(text: String): String {
            val lines = text.lines()
            if (lines.size < 3) return text

            val out = mutableListOf<String>()
            var i = 0
            while (i < lines.size) {
                val trimmed = lines[i].trim()
                if (!trimmed.startsWith("|") && isMultiColumnCandidate(lines[i])) {
                    val run = mutableListOf<String>()
                    var j = i
                    while (j < lines.size && isMultiColumnCandidate(lines[j])) {
                        run += lines[j]
                        j++
                    }
                    if (run.size >= 3) {
                        out.addAll(formatTableRun(run))
                        i = j
                        continue
                    }
                }
                out += lines[i]
                i++
            }
            return out.joinToString("\n")
        }

        private fun isMultiColumnCandidate(rawLine: String): Boolean {
            val trimmed = rawLine.trim()
            if (trimmed.length < 6 || trimmed.startsWith("|")) return false
            val tabCount = trimmed.count { it == '\t' }
            val gapCount = Regex(""" {3,}""").findAll(trimmed).count()
            return tabCount >= 1 || gapCount >= 2 || (gapCount == 1 && trimmed.length <= 90)
        }

        private fun formatTableRun(run: List<String>): List<String> {
            val splitRows = run.map { line ->
                val rawCells = if (line.contains('\t')) {
                    line.trimEnd().split('\t')
                } else {
                    tableColSplitRegex.split(line.trim())
                }
                rawCells.map { cell -> cell.replace(Regex("\\s+"), " ").trim() }
            }
            val maxCols = splitRows.maxOfOrNull { it.size } ?: 0
            if (maxCols < 2) return run

            val expectedCols = splitRows.groupingBy { it.size }.eachCount()
                .maxByOrNull { it.value }?.key ?: maxCols
            val raggedRows = splitRows.count { it.size != expectedCols }
            val isUncertain = raggedRows > 0

            val formatted = mutableListOf<String>()
            if (isUncertain) {
                formatted += "[table-structure-uncertain]"
            }
            splitRows.forEachIndexed { idx, row ->
                val padded = List(maxCols) { col -> row.getOrElse(col) { "" } }
                formatted += "| " + padded.joinToString(" | ") + " |"
                if (idx == 0) {
                    formatted += "| " + List(maxCols) { "---" }.joinToString(" | ") + " |"
                }
            }
            return formatted
        }

        /**
         * Returns true when text is empty, placeholder-only, too sparse, or looks like garbled
         * CID/Identity-H glyph noise (many disconnected 1-char fragments / symbols, no real words).
         */
        fun isLowQualityOrGarbledText(text: String): Boolean {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return true
            if (trimmed.startsWith("Image document:", ignoreCase = true)) return true

            val meaningfulChars = trimmed.count { it.isLetterOrDigit() }
            if (meaningfulChars < 45) return true

            val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotBlank() }
            if (tokens.isEmpty()) return true

            var multiLetterWordCount = 0
            var singleCharOrSymbolTokens = 0
            for (token in tokens) {
                val letterRun = token.count { it.isLetter() }
                if (letterRun >= 2) {
                    multiLetterWordCount++
                } else if (token.length <= 2) {
                    singleCharOrSymbolTokens++
                }
            }

            if (multiLetterWordCount < 2) return true
            val noiseRatio = singleCharOrSymbolTokens.toFloat() / tokens.size.toFloat()
            val letterCount = trimmed.count { it.isLetter() }
            val nonSpaceLen = trimmed.count { !it.isWhitespace() }.coerceAtLeast(1)
            val letterRatio = letterCount.toFloat() / nonSpaceLen.toFloat()

            return (noiseRatio > 0.68f && multiLetterWordCount < 5) || letterRatio < 0.30f
        }
    }
}
