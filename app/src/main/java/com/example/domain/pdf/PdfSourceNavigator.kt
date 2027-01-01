package com.example.domain.pdf

import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.domain.rag.NormalizedPdfRect
import com.example.domain.rag.PdfSourceAnchor
import com.example.domain.rag.RagRetriever
import com.example.domain.rag.SourceAnchorType
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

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

private val highlightEventCounter = AtomicLong(1L)

/**
 * Active highlight state rendered on the PDF canvas when the user taps an AI source dot [●].
 * Includes a strictly monotonic [eventId] so repeated clicks on the same source dot always
 * re-trigger centering, zooming, and pulsing smoothly.
 */
data class ActiveSourceHighlight(
    val anchor: PdfSourceAnchor,
    val triggeredAtMillis: Long = System.currentTimeMillis(),
    val previousPosition: PdfNavigationUndoEntry? = null,
    val eventId: Long = highlightEventCounter.getAndIncrement()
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

    // Matches either square-bracket citations `[...]` OR parenthetical citations that contain a page cue `( ... صفحة 3 )`
    private val citationContainerRegex = Regex("""\[([^\[\]]+?)\]|\(([^()]{2,140}?(?:صفحة|ص\.?|page|p\.?)\s*[0-9٠-٩۰-۹]+[^()]{0,40})\)""", RegexOption.IGNORE_CASE)
    private val nestedPageBracketRegex = Regex("""(صفحة|ص\.?|page|p\.?)\s*\[\s*([0-9٠-٩۰-۹]+)\s*]""", RegexOption.IGNORE_CASE)
    private val pageNumRegex = Regex("""(?:صفحة|ص\.?|page|p\.?|PAGE:|p=)\s*([0-9٠-٩۰-۹]+)""", RegexOption.IGNORE_CASE)
    private val pipePageRegex = Regex("""\|\s*([0-9٠-٩۰-۹]+)\s*(?:\||$)""")

    private val latinScientificTokenRegex = Regex("""[A-Za-z][A-Za-z0-9_+-]{2,}""")
    private val arabicWordTokenRegex = Regex("""[\u0621-\u064A]{3,}""")
    private val formulaTokenRegex = Regex("""[A-Z][a-z]?\d+(?:[A-Z][a-z]?\d*)*""")

    private val latinStopWords = setOf(
        "the", "and", "for", "with", "that", "this", "from", "are", "was", "were", "have",
        "has", "had", "not", "but", "all", "can", "may", "will", "into", "over", "under",
        "only", "also", "such", "more", "most", "some", "many", "each", "other", "than",
        "then", "when", "where", "which", "while", "about", "between", "through", "page",
        "pdf", "file", "slide", "figure", "table", "note", "notes", "example", "one", "two"
    )

    private val arabicStopWords = setOf(
        "في", "من", "على", "إلى", "الى", "عن", "مع", "هذا", "هذه", "ذلك", "تلك",
        "التي", "الذي", "الذين", "وهو", "وهي", "كما", "بين", "عند", "بعد", "قبل",
        "حيث", "أكثر", "اكثر", "تكون", "يكون", "يمكن", "تحتوي", "يحتوي", "مثل",
        "فقط", "جدا", "جداً", "صفحة", "ملف", "المصدر", "بشكل", "خلال", "جميع", "بعض"
    )

    fun inlineDotToken(index: Int): String = "$INLINE_DOT_TOKEN_PREFIX$index$INLINE_DOT_TOKEN_SUFFIX"

    fun normalizeDigits(input: String): String {
        if (input.isEmpty()) return input
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
                in '۰'..'۹' -> sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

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
     *   and computes line-relative normalized bounding boxes (`QUOTE_RESOLVED` or `OCR_LINE_RESOLVED`),
     *   including bilingual Arabic-explains-English scientific term matching.
     * - If the cited page has no match at all, checks sibling pages in the same document ONLY when an
     *   unmistakably strong match (>= 0.86 confidence) exists on another page (catching off-by-one slide citations).
     * - If the quote cannot be located anywhere, returns `PAGE_APPROXIMATE` with `boundingBoxes = emptyList()`
     *   and NEVER fabricates coordinates.
     */
    fun resolveAnchorAgainstMaterial(
        anchor: PdfSourceAnchor,
        files: List<PdfFileEntity>,
        pages: List<PdfPageEntity>,
        chunks: List<PdfChunkEntity> = emptyList()
    ): PdfSourceAnchor {
        val matchedFile = resolveDocument(anchor.documentId, anchor.documentName, files)
            ?: files.singleOrNull()
        val resolvedDocId = matchedFile?.id ?: anchor.documentId
        val resolvedDocName = matchedFile?.displayName ?: anchor.documentName
        val maxPages = matchedFile?.pageCount?.coerceAtLeast(1) ?: Int.MAX_VALUE
        val safePage = anchor.pageNumber.coerceIn(1, maxPages)

        fun textForPage(pageNum: Int): Pair<PdfPageEntity?, String> {
            val entity = pages.firstOrNull {
                ((resolvedDocId.isNotEmpty() && it.pdfFileId == resolvedDocId) ||
                    it.fileName.equals(resolvedDocName, ignoreCase = true)) &&
                    it.pageNumber == pageNum
            }
            val chunksText = chunks
                .filter {
                    ((resolvedDocId.isNotEmpty() && it.pdfFileId == resolvedDocId) ||
                        it.fileName.equals(resolvedDocName, ignoreCase = true)) &&
                        it.pageNumber == pageNum
                }
                .sortedBy { it.chunkIndex }
                .joinToString("\n") { it.text }
            val fullText = entity?.extractedText?.takeIf { it.isNotBlank() } ?: chunksText
            return entity to fullText
        }

        val (pageEntity, fullPageText) = textForPage(safePage)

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

        // 2. Try to locate the exactQuote or supporting statement inside the cited page's extracted text
        val candidateQuote = anchor.exactQuote.ifBlank { anchor.extractedText }.trim()
        if (fullPageText.isNotBlank() && candidateQuote.length >= 4) {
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

        // 2b. If cited page had no match (e.g. off-by-one slide number or empty text), check other pages
        // in the SAME document ONLY for a very strong scientific/verbatim match (>= 0.84 confidence)
        if (candidateQuote.length >= 6) {
            val docPages = pages
                .filter {
                    (resolvedDocId.isNotEmpty() && it.pdfFileId == resolvedDocId) ||
                        it.fileName.equals(resolvedDocName, ignoreCase = true)
                }
                .filter { it.pageNumber != safePage && it.extractedText.isNotBlank() }

            var bestOtherPage: PdfPageEntity? = null
            var bestOtherLocalized: QuoteLocalizationResult? = null
            for (candidatePage in docPages) {
                val loc = localizeQuoteInPageText(candidatePage.extractedText, candidateQuote)
                if (loc != null && loc.confidence >= 0.84f) {
                    if (bestOtherLocalized == null || loc.confidence > bestOtherLocalized.confidence) {
                        bestOtherLocalized = loc
                        bestOtherPage = candidatePage
                    }
                }
            }
            if (bestOtherPage != null && bestOtherLocalized != null && bestOtherLocalized.boxes.isNotEmpty()) {
                return anchor.copy(
                    documentId = resolvedDocId,
                    documentName = resolvedDocName,
                    pageNumber = bestOtherPage.pageNumber.coerceIn(1, maxPages),
                    extractedText = bestOtherPage.extractedText.take(360),
                    exactQuote = bestOtherLocalized.matchedText,
                    normalizedBoundingBox = NormalizedPdfRect.unionAll(bestOtherLocalized.boxes),
                    boundingBoxes = bestOtherLocalized.boxes,
                    anchorType = if (bestOtherPage.ocrProcessed) SourceAnchorType.OCR_LINE_RESOLVED else SourceAnchorType.QUOTE_RESOLVED,
                    sourceConfidence = bestOtherLocalized.confidence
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
     * Locates a quote or bilingual AI explanation within the extracted lines of a PDF page and
     * derives normalized document-relative line bounding boxes based on line vertical position
     * and character span.
     *
     * Supports:
     * 1. Exact or normalized substring match (same language).
     * 2. Token-coverage match (Arabic with stemmer or English).
     * 3. Bilingual cross-script scientific keyword match (e.g., Arabic explanation mentioning
     *    `(Unsaturated)` / `(Double bond)` / `C6H12O6` matched accurately onto an English slide!).
     *
     * Returns null when the concept/quote is not genuinely present on the page.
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

        // Extract script-specific scientific keywords for bilingual matching
        val quoteLatinKeywords = latinScientificTokenRegex.findAll(quote)
            .map { it.value.lowercase() }
            .filter { it !in latinStopWords && it.length >= 3 }
            .distinct()
            .toList()

        val quoteFormulas = formulaTokenRegex.findAll(quote)
            .map { it.value.lowercase() }
            .distinct()
            .toList()

        val quoteArabicKeywords = arabicWordTokenRegex.findAll(RagRetriever.normalizeForSearch(quote))
            .map { RagRetriever.stemArabicToken(it.value) }
            .filter { it.length >= 3 && it !in arabicStopWords }
            .distinct()
            .toList()

        val totalLines = rawLines.size.coerceAtLeast(1)
        val topMargin = 0.07f
        val usableHeight = 0.86f
        val lineSlotHeight = (usableHeight / totalLines.toFloat()).coerceIn(0.024f, 0.085f)

        val normLines = rawLines.map { RagRetriever.normalizeForSearch(it) }
        val pageHasLatin = rawLines.any { latinScientificTokenRegex.containsMatchIn(it) }
        val pageHasArabic = rawLines.any { arabicWordTokenRegex.containsMatchIn(it) }

        var bestStartLine = -1
        var bestEndLine = -1
        var bestScore = 0f

        for (i in rawLines.indices) {
            for (span in 1..minOf(4, rawLines.size - i)) {
                val rawCombined = rawLines.subList(i, i + span).joinToString(" ")
                val combinedNorm = normLines.subList(i, i + span).joinToString(" ")
                if (combinedNorm.isBlank()) continue

                val spanPenalty = (span - 1) * 0.025f
                var windowScore = 0f

                // Pass A: Direct normalized substring containment
                if (normQuote.length >= 10 && combinedNorm.contains(normQuote)) {
                    windowScore = maxOf(windowScore, 0.96f - spanPenalty)
                } else if (combinedNorm.length >= 12 && normQuote.contains(combinedNorm)) {
                    windowScore = maxOf(windowScore, 0.91f - spanPenalty)
                }

                // Pass B: Same-language token overlap
                val lineTokens = combinedNorm.split(' ').filter { it.length >= 2 }.toSet()
                val stemmedLineTokens = lineTokens.map { RagRetriever.stemArabicToken(it) }.toSet()
                if (lineTokens.isNotEmpty()) {
                    val hits = quoteTokens.count { qt ->
                        qt in lineTokens || RagRetriever.stemArabicToken(qt) in stemmedLineTokens
                    }
                    val coverage = hits.toFloat() / quoteTokens.size.toFloat()
                    if (hits >= 2 && coverage >= 0.50f) {
                        windowScore = maxOf(windowScore, (0.68f + coverage * 0.25f) - spanPenalty)
                    }
                }

                // Pass C: Cross-script Latin scientific terms & chemical formulas (Arabic AI explaining English PDF)
                if (pageHasLatin && (quoteLatinKeywords.isNotEmpty() || quoteFormulas.isNotEmpty())) {
                    val rawLower = rawCombined.lowercase()
                    val lineLatinTokens = latinScientificTokenRegex.findAll(rawLower)
                        .map { it.value }
                        .toSet()

                    var formulaHits = 0
                    for (f in quoteFormulas) {
                        if (rawLower.contains(f)) formulaHits++
                    }

                    var exactLatinHits = 0
                    var strongTermHit = false
                    for (kw in quoteLatinKeywords) {
                        val matched = kw in lineLatinTokens ||
                            lineLatinTokens.any { lt ->
                                (kw.length >= 5 && (lt.startsWith(kw.take(kw.length - 1)) || kw.startsWith(lt.take((lt.length - 1).coerceAtLeast(4))))) ||
                                    (lt.length >= 5 && (lt.contains(kw) || kw.contains(lt)))
                            }
                        if (matched) {
                            exactLatinHits++
                            if (kw.length >= 6) strongTermHit = true
                        }
                    }

                    val totalScientificTargets = (quoteLatinKeywords.size + quoteFormulas.size).coerceAtLeast(1)
                    val totalScientificHits = exactLatinHits + formulaHits
                    val sciCoverage = totalScientificHits.toFloat() / totalScientificTargets.toFloat()

                    val crossScriptScore = when {
                        totalScientificHits >= 2 && sciCoverage >= 0.50f ->
                            (0.78f + sciCoverage * 0.16f) - spanPenalty
                        totalScientificHits >= 2 ->
                            (0.74f + (totalScientificHits.coerceAtMost(4) * 0.04f)) - spanPenalty
                        formulaHits >= 1 ->
                            0.85f - spanPenalty
                        exactLatinHits == 1 && strongTermHit ->
                            // Single distinctive scientific term (e.g. "Unsaturated", "Glycogen", "Cellulose")
                            0.74f - spanPenalty
                        else -> 0f
                    }
                    windowScore = maxOf(windowScore, crossScriptScore)
                }

                // Pass D: Arabic keyword match (for Arabic PDF pages with paraphrased Arabic AI explanations)
                if (pageHasArabic && quoteArabicKeywords.isNotEmpty()) {
                    val lineArabicStems = arabicWordTokenRegex.findAll(combinedNorm)
                        .map { RagRetriever.stemArabicToken(it.value) }
                        .filter { it.length >= 3 && it !in arabicStopWords }
                        .toSet()
                    if (lineArabicStems.isNotEmpty()) {
                        val arHits = quoteArabicKeywords.count { it in lineArabicStems }
                        val arCov = arHits.toFloat() / quoteArabicKeywords.size.toFloat()
                        if (arHits >= 2 && (arCov >= 0.35f || arHits >= 3)) {
                            windowScore = maxOf(windowScore, (0.70f + arCov * 0.22f) - spanPenalty)
                        }
                    }
                }

                if (windowScore > bestScore) {
                    bestScore = windowScore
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
            val widthRatio = (lineText.length.toFloat() / 64f).coerceIn(0.32f, 0.86f)
            val x = if (isRtlLine) {
                (0.93f - widthRatio).coerceIn(0.07f, 0.70f)
            } else {
                0.07f
            }
            NormalizedPdfRect(
                x = x,
                y = y,
                width = widthRatio,
                height = lineSlotHeight.coerceIn(0.028f, 0.085f)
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
     * Parses AI prose containing either structured source anchors, nested-bracket citations,
     * parenthetical citations, or legacy `[fileName - p. X]` citations, associates each citation
     * with the exact statement before it, replaces the verbose citation with an inline clickable
     * source dot token `⟪SRC_DOT:idx⟫`, and resolves each anchor against the subject's PDF files
     * and extracted pages.
     */
    fun parseTextWithInlineSourceAnchors(
        rawText: String,
        files: List<PdfFileEntity>,
        pages: List<PdfPageEntity> = emptyList(),
        chunks: List<PdfChunkEntity> = emptyList(),
        fallbackAnchors: List<PdfSourceAnchor> = emptyList(),
        resolveExactBoundingBoxes: Boolean = true
    ): ParsedAnchoredText {
        if (rawText.isBlank()) return ParsedAnchoredText(rawText, emptyList())

        // Pre-normalize accidental nested brackets from LLM output like `[file.pdf - صفحة [3]]` -> `[file.pdf - صفحة 3]`
        val normalizedRaw = nestedPageBracketRegex.replace(rawText) { m ->
            "${m.groupValues[1]} ${normalizeDigits(m.groupValues[2])}"
        }

        val anchors = mutableListOf<PdfSourceAnchor>()
        val sb = StringBuilder(normalizedRaw.length)
        var lastCursor = 0

        for (match in citationContainerRegex.findAll(normalizedRaw)) {
            val bracketInside = match.groupValues.getOrNull(1).orEmpty().trim()
            val parenInside = match.groupValues.getOrNull(2).orEmpty().trim()
            val inside = bracketInside.ifEmpty { parenInside }
            if (inside.isEmpty()) continue

            val precedingSlice = normalizedRaw.substring(
                (match.range.first - 240).coerceAtLeast(0),
                match.range.first
            )
            val statementQuote = extractPrecedingStatement(precedingSlice)

            val parsedAnchor = parseSingleBracketAnchor(
                inside = inside,
                statementQuote = statementQuote,
                files = files,
                pages = pages,
                chunks = chunks,
                fallbackAnchors = fallbackAnchors,
                resolveExactBoundingBoxes = resolveExactBoundingBoxes
            )

            if (parsedAnchor != null) {
                sb.append(normalizedRaw, lastCursor, match.range.first)
                val idx = anchors.size
                anchors.add(parsedAnchor)
                sb.append(" ").append(inlineDotToken(idx))
                lastCursor = match.range.last + 1
            }
        }

        if (lastCursor < normalizedRaw.length) {
            sb.append(normalizedRaw, lastCursor, normalizedRaw.length)
        }

        return ParsedAnchoredText(
            textWithInlineTokens = sb.toString(),
            anchors = anchors
        )
    }

    private val srcDotStripRegex = Regex("""⟪SRC_DOT:\d+⟫""")
    private val markdownStripRegex = Regex("""\*\*|`|^#+\s*""")
    private val sentenceSplitRegex = Regex("""(?<=[.!?؟؛\n])\s+""")
    private val explicitQuotedRegex = Regex(""""([^"]{4,240})"""")

    private fun extractPrecedingStatement(precedingSlice: String): String {
        val cleaned = precedingSlice
            .replace(srcDotStripRegex, " ")
            .replace(markdownStripRegex, "")
            .trim()
        if (cleaned.isEmpty()) return ""
        val sentences = cleaned.split(sentenceSplitRegex)
            .map { it.trim().trimStart('-', '*', '•', '●') }
            .filter { it.length >= 6 }
        return sentences.lastOrNull()?.take(240) ?: cleaned.takeLast(200)
    }

    private val internalBracketNoiseRegex = Regex(
        """^(?:B\s*:\s*p?\d+_\d+|BLOCK\s*:|CHUNK\s*:|P\d+\s*\|\s*(?:P|H|DEF|EQ|TBL|FIG|LIST|CAP)|PAGE\s*:\s*\d+\s*\|\s*STATUS\s*:|MAIN_TOPIC$|SUBTOPIC$|CONCEPT$|DEFINITION$|PROCESS$|EQUATION$|TABLE$|FIGURE$|CLASSIFICATION$|EXAMPLE$|COMPARISON$|CLINICAL$|p\d+_\d+(?:\s*[,،|]\s*p\d+_\d+)*$)""",
        RegexOption.IGNORE_CASE
    )

    private fun parseSingleBracketAnchor(
        inside: String,
        statementQuote: String,
        files: List<PdfFileEntity>,
        pages: List<PdfPageEntity>,
        chunks: List<PdfChunkEntity>,
        fallbackAnchors: List<PdfSourceAnchor>,
        resolveExactBoundingBoxes: Boolean = true
    ): PdfSourceAnchor? {
        val normalizedInside = normalizeDigits(inside).trim()
        if (internalBracketNoiseRegex.containsMatchIn(normalizedInside)) {
            return null
        }

        // 1. Check structured key-value syntax: [●|docId=...|file=...|p=3|quote=...|bbox=0.1,0.2,0.8,0.06]
        if (normalizedInside.startsWith("●|") ||
            normalizedInside.startsWith("SRC|") ||
            normalizedInside.contains("docId=", ignoreCase = true) ||
            normalizedInside.contains("bbox=", ignoreCase = true)
        ) {
            val map = linkedMapOf<String, String>()
            normalizedInside.split('|').forEach { part ->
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
            if (docId.isNotEmpty() || file.isNotEmpty() || files.isNotEmpty()) {
                val fallbackFile = files.singleOrNull() ?: fallbackAnchors.firstOrNull()?.let {
                    resolveDocument(it.documentId, it.documentName, files)
                } ?: files.firstOrNull()
                val base = PdfSourceAnchor(
                    documentId = docId.ifBlank { fallbackFile?.id.orEmpty() },
                    documentName = file.ifBlank { fallbackFile?.displayName.orEmpty() },
                    pageNumber = page,
                    exactQuote = quote,
                    normalizedBoundingBox = bbox,
                    boundingBoxes = listOfNotNull(bbox),
                    anchorType = if (bbox != null) SourceAnchorType.EXACT_BBOX else SourceAnchorType.PAGE_APPROXIMATE
                )
                return if (resolveExactBoundingBoxes) {
                    resolveAnchorAgainstMaterial(base, files, pages, chunks)
                } else {
                    val matched = resolveDocument(base.documentId, base.documentName, files) ?: fallbackFile
                    val maxP = matched?.pageCount?.coerceAtLeast(1) ?: Int.MAX_VALUE
                    base.copy(
                        documentId = matched?.id ?: base.documentId,
                        documentName = matched?.displayName ?: base.documentName,
                        pageNumber = base.pageNumber.coerceIn(1, maxP)
                    )
                }
            }
        }

        // 2. Check legacy or semi-structured bracket/parenthetical citation:
        //    e.g., `[fileName - صفحة 3]`, `[صفحة 3]`, `(ص 3)`, `[docId | fileName - p. 3 | "quote"]`
        val legacyCitation = com.example.domain.assistant.AcademicCitation.parse(normalizedInside)
        val page = legacyCitation?.page ?: pageNumRegex.find(normalizedInside)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: pipePageRegex.find(normalizedInside)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: return null

        val explicitQuotedMatch = explicitQuotedRegex.find(normalizedInside)?.groupValues?.getOrNull(1).orEmpty()
        val effectiveQuote = explicitQuotedMatch.ifBlank { statementQuote }

        val matchedById = files.firstOrNull { file ->
            normalizedInside.contains(file.id, ignoreCase = true)
        }
        val matchedFile = matchedById ?: files.firstOrNull { file ->
            val stem = file.displayName.removeSuffix(".pdf").removeSuffix(".PDF")
            normalizedInside.contains(file.displayName, ignoreCase = true) ||
                (stem.length >= 2 && normalizedInside.contains(stem, ignoreCase = true))
        } ?: fallbackAnchors.firstOrNull { it.pageNumber == page }?.let { fb ->
            resolveDocument(fb.documentId, fb.documentName, files)
        } ?: files.singleOrNull() ?: files.firstOrNull()

        val docName = matchedFile?.displayName
            ?: fallbackAnchors.firstOrNull { it.pageNumber == page }?.documentName
            ?: legacyCitation?.file
            ?: extractProbableFileNameFromBracket(normalizedInside)
            ?: return null

        val maxP = matchedFile?.pageCount?.coerceAtLeast(1) ?: Int.MAX_VALUE
        val base = PdfSourceAnchor(
            documentId = matchedFile?.id.orEmpty(),
            documentName = docName,
            pageNumber = page.coerceIn(1, maxP),
            exactQuote = effectiveQuote,
            anchorType = SourceAnchorType.PAGE_APPROXIMATE
        )
        return if (resolveExactBoundingBoxes) {
            resolveAnchorAgainstMaterial(base, files, pages, chunks)
        } else {
            base
        }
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
     * Computes the exact vertical `LazyColumn` scroll offset (in pixels from the top of the target page)
     * so that the referenced bounding box's vertical center lands cleanly near the center of the viewport.
     */
    fun computeVerticalScrollOffsetForAnchor(
        anchor: PdfSourceAnchor,
        zoomedPageHeightPx: Float,
        viewportHeightPx: Float
    ): Int {
        val box = anchor.primaryBoundingBox ?: return 0
        if (zoomedPageHeightPx <= 1f || viewportHeightPx <= 1f) return 0
        val boxCenterYPx = box.centerY * zoomedPageHeightPx
        val desiredTopOffset = boxCenterYPx - (viewportHeightPx * 0.42f)
        val maxScrollWithinPage = (zoomedPageHeightPx - viewportHeightPx * 0.35f).coerceAtLeast(0f)
        return desiredTopOffset.coerceIn(0f, maxScrollWithinPage).roundToInt()
    }

    /**
     * Computes the exact zoom scale and horizontal pan offset (in viewport pixels) to center a
     * normalized bounding box `[0..1]` inside the current PDF viewer viewport without clipping edges.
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
                targetZoomScale = currentZoomScale.coerceIn(1.0f, 2.0f),
                targetPanOffsetX = 0f,
                targetPanOffsetY = 0f
            )
        }

        // Comfortable reading zoom that focuses on the cited idea without over-zooming
        val desiredZoom = maxOf(currentZoomScale, 1.38f).coerceIn(1.22f, 1.95f)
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
