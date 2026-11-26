package com.example.domain.pdf

import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.domain.rag.NormalizedPdfRect
import com.example.domain.rag.PdfCitation
import com.example.domain.rag.PdfSourceAnchor
import com.example.domain.rag.RagRetriever
import com.example.domain.rag.SourceAnchorType

/**
 * Snapshot of the user's PDF reading position before jumping to an AI source anchor,
 * enabling one-tap "Return to previous reading position".
 */
data class PdfNavigationUndoEntry(
    val documentId: String,
    val documentName: String,
    val pageNumber: Int,
    val zoomScale: Float = 1f,
    val panOffsetX: Float = 0f,
    val panOffsetY: Float = 0f
)

/**
 * Active highlight state rendered on the PDF canvas when the user taps an AI source dot [●].
 */
data class ActiveSourceHighlight(
    val anchor: PdfSourceAnchor,
    val triggeredAtMillis: Long = System.currentTimeMillis(),
    val previousPosition: PdfNavigationUndoEntry? = null
) {
    val createdAtMillis: Long
        get() = triggeredAtMillis

    val isApproximatePageOnly: Boolean
        get() = !anchor.hasExactRegion
}

/**
 * Calculated camera transform to center a normalized PDF region inside the current PDF panel viewport.
 */
data class PdfViewportTransform(
    val targetPageNumber: Int,
    val targetZoomScale: Float,
    val targetPanOffsetX: Float,
    val targetPanOffsetY: Float
)

/**
 * Result of parsing AI prose containing inline citations into clean prose with inline [●] dot markers
 * and statement-associated [PdfSourceAnchor] instances.
 */
data class ParsedAnchoredText(
    val textWithInlineTokens: String,
    val anchors: List<PdfSourceAnchor>
)

object PdfSourceNavigator {

    const val INLINE_DOT_TOKEN_PREFIX = "⟪SRC_DOT:"
    const val INLINE_DOT_TOKEN_SUFFIX = "⟫"

    private val bracketCitationRegex = Regex("""\[([^\[\]]+?)\]""")
    private val pageNumRegex = Regex("""(?:صفحة|ص\.?|page|p\.?|PAGE:|p=)\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val pipePageRegex = Regex("""\|\s*(\d+)\s*(?:\||$)""")

    fun inlineDotToken(index: Int): String = "$INLINE_DOT_TOKEN_PREFIX$index$INLINE_DOT_TOKEN_SUFFIX"

    /**
     * Resolves the target [PdfFileEntity] deterministically:
     * 1. Exact `documentId` match (prevents jumping to the wrong file when multiple PDFs share similar names).
     * 2. Exact case-insensitive `displayName` match.
     * 3. Exact case-insensitive stem match (without `.pdf` extension).
     * 4. Longest unambiguous substring match.
     */
    fun resolveDocument(
        documentId: String,
        documentName: String,
        files: List<PdfFileEntity>
    ): PdfFileEntity? {
        if (files.isEmpty()) return null
        val cleanId = documentId.trim()
        if (cleanId.isNotEmpty()) {
            files.firstOrNull { it.id == cleanId }?.let { return it }
        }
        val cleanName = documentName.trim()
        if (cleanName.isNotEmpty()) {
            files.firstOrNull { it.displayName.equals(cleanName, ignoreCase = true) }?.let { return it }
            val targetStem = cleanName.substringBeforeLast('.', cleanName).trim()
            if (targetStem.isNotEmpty()) {
                files.firstOrNull {
                    it.displayName.substringBeforeLast('.', it.displayName).trim()
                        .equals(targetStem, ignoreCase = true)
                }?.let { return it }
            }
            // Prefer the file with the closest length / longest matching stem
            files.filter { file ->
                val stem = file.displayName.substringBeforeLast('.', file.displayName)
                cleanName.contains(file.displayName, ignoreCase = true) ||
                    file.displayName.contains(cleanName, ignoreCase = true) ||
                    (stem.length >= 3 && cleanName.contains(stem, ignoreCase = true)) ||
                    (targetStem.length >= 3 && stem.contains(targetStem, ignoreCase = true))
            }.maxByOrNull { it.displayName.length }?.let { return it }
        }
        return null
    }

    /**
     * Resolves and enriches a [PdfSourceAnchor] against the subject's actual [PdfFileEntity] list
     * and extracted [PdfPageEntity] / [PdfChunkEntity] content.
     *
     * CRITICAL FALLBACK RULE:
     * - If exact bounding boxes are already valid, preserves them (`EXACT_BBOX`).
     * - Otherwise searches for `exactQuote` (or `extractedText`) inside the referenced page's extracted text
     *   and computes line-relative normalized bounding boxes (`QUOTE_RESOLVED` or `OCR_LINE_RESOLVED`).
     * - If the quote cannot be located on the page, returns `PAGE_APPROXIMATE` with `boundingBoxes = emptyList()`
     *   and NEVER fabricates coordinates.
     */
    fun resolveAnchorAgainstMaterial(
        anchor: PdfSourceAnchor,
        files: List<PdfFileEntity>,
        pages: List<PdfPageEntity>,
        chunks: List<PdfChunkEntity> = emptyList()
    ): PdfSourceAnchor {
        val matchedFile = resolveDocument(anchor.documentId, anchor.documentName, files)
        val resolvedDocId = matchedFile?.id ?: anchor.documentId
        val resolvedDocName = matchedFile?.displayName ?: anchor.documentName
        val maxPages = matchedFile?.pageCount?.coerceAtLeast(1) ?: Int.MAX_VALUE
        val safePage = anchor.pageNumber.coerceIn(1, maxPages)

        val pageEntity = pages.firstOrNull {
            (resolvedDocId.isNotEmpty() && it.pdfFileId == resolvedDocId && it.pageNumber == safePage) ||
                (it.fileName.equals(resolvedDocName, ignoreCase = true) && it.pageNumber == safePage)
        }
        val pageChunksText = chunks
            .filter {
                ((resolvedDocId.isNotEmpty() && it.pdfFileId == resolvedDocId) ||
                    it.fileName.equals(resolvedDocName, ignoreCase = true)) &&
                    it.pageNumber == safePage
            }
            .sortedBy { it.chunkIndex }
            .joinToString("\n") { it.text }

        val fullPageText = pageEntity?.extractedText?.takeIf { it.isNotBlank() } ?: pageChunksText

        // 1. If the anchor already has valid normalized bounding boxes, keep them
        val existingBoxes = anchor.effectiveBoundingBoxes
        if (existingBoxes.isNotEmpty()) {
            val union = NormalizedPdfRect.unionAll(existingBoxes)
            return anchor.copy(
                documentId = resolvedDocId,
                documentName = resolvedDocName,
                pageNumber = safePage,
                extractedText = anchor.extractedText.ifBlank { fullPageText.take(320) },
                normalizedBoundingBox = union,
                boundingBoxes = existingBoxes,
                anchorType = if (anchor.anchorType == SourceAnchorType.PAGE_APPROXIMATE) {
                    SourceAnchorType.EXACT_BBOX
                } else {
                    anchor.anchorType
                }
            )
        }

        // 2. Try to locate the exactQuote or supporting statement inside the page's extracted text
        val candidateQuote = anchor.exactQuote.ifBlank { anchor.extractedText }.trim()
        if (fullPageText.isNotBlank() && candidateQuote.length >= 6) {
            val localized = localizeQuoteInPageText(
                pageText = fullPageText,
                quote = candidateQuote
            )
            if (localized != null && localized.boxes.isNotEmpty()) {
                val isOcr = pageEntity?.ocrProcessed == true
                return anchor.copy(
                    documentId = resolvedDocId,
                    documentName = resolvedDocName,
                    pageNumber = safePage,
                    extractedText = fullPageText.take(360),
                    exactQuote = localized.matchedText,
                    normalizedBoundingBox = NormalizedPdfRect.unionAll(localized.boxes),
                    boundingBoxes = localized.boxes,
                    anchorType = if (isOcr) SourceAnchorType.OCR_LINE_RESOLVED else SourceAnchorType.QUOTE_RESOLVED,
                    sourceConfidence = localized.confidence
                )
            }
        }

        // 3. Fallback: Page-level navigation only — never invent coordinates
        return anchor.copy(
            documentId = resolvedDocId,
            documentName = resolvedDocName,
            pageNumber = safePage,
            extractedText = anchor.extractedText.ifBlank { fullPageText.take(300) },
            normalizedBoundingBox = null,
            boundingBoxes = emptyList(),
            anchorType = SourceAnchorType.PAGE_APPROXIMATE,
            sourceConfidence = 0.60f
        )
    }

    internal data class QuoteLocalizationResult(
        val matchedText: String,
        val boxes: List<NormalizedPdfRect>,
        val confidence: Float
    )

    /**
     * Locates a quote within the extracted lines of a PDF page and derives normalized
     * document-relative line bounding boxes based on line vertical position and character span.
     * Returns null when the quote is not genuinely present on the page.
     */
    internal fun localizeQuoteInPageText(
        pageText: String,
        quote: String
    ): QuoteLocalizationResult? {
        val rawLines = pageText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (rawLines.isEmpty()) return null

        val normQuote = RagRetriever.normalizeForSearch(quote)
        val quoteTokens = normQuote.split(' ').filter { it.length >= 2 }
        if (quoteTokens.isEmpty()) return null

        val totalLines = rawLines.size.coerceAtLeast(1)
        // Standard PDF page top/bottom margins (0.07 .. 0.93)
        val topMargin = 0.07f
        val usableHeight = 0.86f
        val lineSlotHeight = (usableHeight / totalLines.toFloat()).coerceIn(0.022f, 0.085f)

        // Pass 1: Direct or normalized substring match across 1 to 3 consecutive lines
        val normLines = rawLines.map { RagRetriever.normalizeForSearch(it) }
        var bestStartLine = -1
        var bestEndLine = -1
        var bestScore = 0f

        for (i in rawLines.indices) {
            for (span in 1..minOf(4, rawLines.size - i)) {
                val combinedNorm = normLines.subList(i, i + span).joinToString(" ")
                if (combinedNorm.isBlank()) continue
                val score = when {
                    normQuote.length >= 10 && combinedNorm.contains(normQuote) -> 0.96f - (span - 1) * 0.02f
                    combinedNorm.length >= 12 && normQuote.contains(combinedNorm) -> 0.90f
                    else -> {
                        val lineTokens = combinedNorm.split(' ').filter { it.length >= 2 }.toSet()
                        if (lineTokens.isEmpty()) 0f
                        else {
                            val hits = quoteTokens.count { qt ->
                                qt in lineTokens || RagRetriever.stemArabicToken(qt) in lineTokens.map { RagRetriever.stemArabicToken(it) }
                            }
                            val coverage = hits.toFloat() / quoteTokens.size.toFloat()
                            if (hits >= 2 && coverage >= 0.55f) (0.65f + coverage * 0.25f) - (span - 1) * 0.03f else 0f
                        }
                    }
                }
                if (score > bestScore) {
                    bestScore = score
                    bestStartLine = i
                    bestEndLine = i + span - 1
                }
            }
        }

        if (bestStartLine < 0 || bestScore < 0.65f) return null

        val boxes = (bestStartLine..bestEndLine).map { lineIdx ->
            val lineText = rawLines[lineIdx]
            val isRtlLine = lineText.any { it in '\u0600'..'\u06FF' }
            val lineProgress = if (totalLines <= 1) 0.18f else lineIdx.toFloat() / totalLines.toFloat()
            val y = (topMargin + lineProgress * usableHeight).coerceIn(0.04f, 0.92f)
            val widthRatio = (lineText.length.toFloat() / 68f).coerceIn(0.28f, 0.86f)
            val x = if (isRtlLine) {
                (0.93f - widthRatio).coerceIn(0.07f, 0.72f)
            } else {
                0.07f
            }
            NormalizedPdfRect(
                x = x,
                y = y,
                width = widthRatio,
                height = lineSlotHeight.coerceIn(0.026f, 0.08f)
            ).clamped()
        }

        val matchedSnippet = rawLines.subList(bestStartLine, bestEndLine + 1).joinToString(" ")
        return QuoteLocalizationResult(
            matchedText = matchedSnippet.take(280),
            boxes = boxes,
            confidence = bestScore.coerceIn(0.65f, 0.98f)
        )
    }

    /**
     * Parses AI prose containing either structured source anchors or legacy `[fileName - p. X]` citations,
     * associates each citation with the exact statement before it, replaces the bracketed citation
     * with an inline clickable source dot token `⟪SRC_DOT:idx⟫`, and resolves each anchor against the
     * subject's PDF files and extracted pages.
     */
    fun parseTextWithInlineSourceAnchors(
        rawText: String,
        files: List<PdfFileEntity>,
        pages: List<PdfPageEntity> = emptyList(),
        chunks: List<PdfChunkEntity> = emptyList(),
        fallbackAnchors: List<PdfSourceAnchor> = emptyList()
    ): ParsedAnchoredText {
        if (rawText.isBlank()) return ParsedAnchoredText(rawText, emptyList())

        val anchors = mutableListOf<PdfSourceAnchor>()
        val sb = StringBuilder(rawText.length)
        var lastCursor = 0

        for (match in bracketCitationRegex.findAll(rawText)) {
            val inside = match.groupValues[1].trim()
            val precedingSlice = rawText.substring(
                (match.range.first - 220).coerceAtLeast(0),
                match.range.first
            )
            val statementQuote = extractPrecedingStatement(precedingSlice)

            val parsedAnchor = parseSingleBracketAnchor(
                inside = inside,
                statementQuote = statementQuote,
                files = files,
                pages = pages,
                chunks = chunks,
                fallbackAnchors = fallbackAnchors
            )

            if (parsedAnchor != null) {
                sb.append(rawText, lastCursor, match.range.first)
                val idx = anchors.size
                anchors.add(parsedAnchor)
                sb.append(" ").append(inlineDotToken(idx))
                lastCursor = match.range.last + 1
            }
        }

        if (lastCursor < rawText.length) {
            sb.append(rawText, lastCursor, rawText.length)
        }

        return ParsedAnchoredText(
            textWithInlineTokens = sb.toString(),
            anchors = anchors
        )
    }

    private fun extractPrecedingStatement(precedingSlice: String): String {
        val cleaned = precedingSlice
            .replace(Regex("""\*\*|`|^#+\s*"""), "")
            .trim()
        if (cleaned.isEmpty()) return ""
        val sentences = cleaned.split(Regex("""(?<=[.!?؟؛\n])\s+"""))
            .map { it.trim().trimStart('-', '*', '•', '●') }
            .filter { it.length >= 8 }
        return sentences.lastOrNull()?.take(220) ?: cleaned.takeLast(180)
    }

    private fun parseSingleBracketAnchor(
        inside: String,
        statementQuote: String,
        files: List<PdfFileEntity>,
        pages: List<PdfPageEntity>,
        chunks: List<PdfChunkEntity>,
        fallbackAnchors: List<PdfSourceAnchor>
    ): PdfSourceAnchor? {
        // 1. Check structured key-value syntax: [●|docId=...|file=...|p=3|quote=...|bbox=0.1,0.2,0.8,0.06]
        if (inside.startsWith("●|") || inside.startsWith("SRC|") || inside.contains("docId=") || inside.contains("bbox=")) {
            val map = linkedMapOf<String, String>()
            inside.split('|').forEach { part ->
                val eq = part.indexOf('=')
                if (eq > 0) {
                    val k = part.substring(0, eq).trim().lowercase()
                    val v = part.substring(eq + 1).trim().removeSurrounding("\"")
                    map[k] = v
                }
            }
            val docId = map["docid"].orEmpty()
            val file = map["file"] ?: map["filename"].orEmpty()
            val page = map["p"]?.toIntOrNull() ?: map["page"]?.toIntOrNull() ?: 1
            val quote = map["quote"]?.ifBlank { statementQuote } ?: statementQuote
            val bbox = map["bbox"]?.let { NormalizedPdfRect.fromCompactCsv(it) }
            if (docId.isNotEmpty() || file.isNotEmpty() || files.size == 1) {
                val base = PdfSourceAnchor(
                    documentId = docId.ifBlank { files.singleOrNull()?.id.orEmpty() },
                    documentName = file.ifBlank { files.singleOrNull()?.displayName.orEmpty() },
                    pageNumber = page,
                    exactQuote = quote,
                    normalizedBoundingBox = bbox,
                    boundingBoxes = listOfNotNull(bbox),
                    anchorType = if (bbox != null) SourceAnchorType.EXACT_BBOX else SourceAnchorType.PAGE_APPROXIMATE
                )
                return resolveAnchorAgainstMaterial(base, files, pages, chunks)
            }
        }

        // 2. Check legacy or semi-structured bracket citation: [fileName - صفحة 3] or [docId | fileName - p. 3 | "quote"]
        val page = pageNumRegex.find(inside)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: pipePageRegex.find(inside)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: return null

        val explicitQuotedMatch = Regex(""""([^"]{6,240})"""").find(inside)?.groupValues?.getOrNull(1).orEmpty()
        val effectiveQuote = explicitQuotedMatch.ifBlank { statementQuote }

        val matchedById = files.firstOrNull { file ->
            inside.contains(file.id, ignoreCase = true)
        }
        val matchedFile = matchedById ?: files.firstOrNull { file ->
            val stem = file.displayName.removeSuffix(".pdf").removeSuffix(".PDF")
            inside.contains(file.displayName, ignoreCase = true) ||
                (stem.length >= 2 && inside.contains(stem, ignoreCase = true))
        } ?: fallbackAnchors.firstOrNull { it.pageNumber == page }?.let { fb ->
            resolveDocument(fb.documentId, fb.documentName, files)
        } ?: files.singleOrNull()

        val docName = matchedFile?.displayName
            ?: fallbackAnchors.firstOrNull { it.pageNumber == page }?.documentName
            ?: extractProbableFileNameFromBracket(inside)
            ?: return null

        val base = PdfSourceAnchor(
            documentId = matchedFile?.id.orEmpty(),
            documentName = docName,
            pageNumber = page,
            exactQuote = effectiveQuote,
            anchorType = SourceAnchorType.PAGE_APPROXIMATE
        )
        return resolveAnchorAgainstMaterial(base, files, pages, chunks)
    }

    private fun extractProbableFileNameFromBracket(inside: String): String? {
        val beforePage = inside
            .substringBefore(" - صفحة", inside)
            .substringBefore(" - ص", inside)
            .substringBefore(" - p.", inside)
            .substringBefore(" - page", inside)
            .substringBefore("|", inside)
            .trim()
        return beforePage.takeIf {
            it.length in 2..120 && (it.endsWith(".pdf", true) || it.any { ch -> ch.isLetterOrDigit() })
        }
    }

    /**
     * Computes the exact zoom scale and 2D pan offset (in viewport pixels) to center a
     * normalized bounding box `[0..1]` inside the current PDF viewer viewport.
     */
    fun computeTargetViewportTransform(
        anchor: PdfSourceAnchor,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        currentZoomScale: Float = 1f
    ): PdfViewportTransform {
        val box = anchor.primaryBoundingBox
        if (box == null || viewportWidthPx <= 0f || viewportHeightPx <= 0f) {
            return PdfViewportTransform(
                targetPageNumber = anchor.pageNumber.coerceAtLeast(1),
                targetZoomScale = currentZoomScale.coerceIn(1.0f, 2.5f),
                targetPanOffsetX = 0f,
                targetPanOffsetY = 0f
            )
        }

        // Choose a comfortable reading zoom that magnifies the cited paragraph without exceeding 2.15x
        val desiredZoom = maxOf(currentZoomScale, 1.45f).coerceIn(1.25f, 2.15f)
        val scaledPageW = viewportWidthPx * desiredZoom
        val scaledPageH = viewportHeightPx * desiredZoom

        // Center of the bounding box relative to the page center (0.5, 0.5)
        val dxNormalized = 0.5f - box.centerX
        val dyNormalized = 0.5f - box.centerY

        val maxPanX = ((scaledPageW - viewportWidthPx) * 0.5f).coerceAtLeast(0f)
        val maxPanY = ((scaledPageH - viewportHeightPx) * 0.5f).coerceAtLeast(0f)

        val panX = (dxNormalized * scaledPageW).coerceIn(-maxPanX, maxPanX)
        val panY = (dyNormalized * scaledPageH).coerceIn(-maxPanY, maxPanY)

        return PdfViewportTransform(
            targetPageNumber = anchor.pageNumber.coerceAtLeast(1),
            targetZoomScale = desiredZoom,
            targetPanOffsetX = panX,
            targetPanOffsetY = panY
        )
    }
}
