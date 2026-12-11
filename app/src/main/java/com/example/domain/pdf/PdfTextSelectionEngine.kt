package com.example.domain.pdf

import android.content.Context
import android.util.LruCache
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.StringWriter
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Normalized `[0f..1f]` rectangle in upright rendered PDF page coordinates
 * (origin at top-left of the rendered bitmap).
 */
data class PdfTextNormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)

    fun contains(x: Float, y: Float, paddingX: Float = 0f, paddingY: Float = 0f): Boolean {
        return x >= (left - paddingX) &&
            x <= (right + paddingX) &&
            y >= (top - paddingY) &&
            y <= (bottom + paddingY)
    }

    fun distanceToPoint(x: Float, y: Float): Float {
        val dx = when {
            x < left -> left - x
            x > right -> x - right
            else -> 0f
        }
        val dy = when {
            y < top -> top - y
            y > bottom -> y - bottom
            else -> 0f
        }
        return hypot(dx.toDouble(), dy.toDouble()).toFloat()
    }

    fun union(other: PdfTextNormalizedRect): PdfTextNormalizedRect = PdfTextNormalizedRect(
        left = min(left, other.left).coerceIn(0f, 1f),
        top = min(top, other.top).coerceIn(0f, 1f),
        right = max(right, other.right).coerceIn(0f, 1f),
        bottom = max(bottom, other.bottom).coerceIn(0f, 1f)
    )
}

enum class TextSelectionGranularity {
    WORD,
    SENTENCE,
    PARAGRAPH,
    CUSTOM
}

data class PdfTextWord(
    val index: Int,
    val lineIndex: Int,
    val paragraphIndex: Int,
    val text: String,
    val bounds: PdfTextNormalizedRect,
    val isRtl: Boolean = false
)

data class PdfTextLine(
    val lineIndex: Int,
    val paragraphIndex: Int,
    val startWordIndex: Int,
    val endWordIndex: Int,
    val bounds: PdfTextNormalizedRect,
    val isRtl: Boolean = false
)

data class PdfPageTextLayer(
    val documentId: String,
    val pageNumber: Int,
    val words: List<PdfTextWord>,
    val lines: List<PdfTextLine>,
    val isApproximateFallback: Boolean = false
) {
    val isEmpty: Boolean get() = words.isEmpty()
}

data class PdfTextSelection(
    val documentId: String,
    val pageNumber: Int,
    val startWordIndex: Int,
    val endWordIndex: Int,
    val selectedText: String,
    val lineRects: List<PdfTextNormalizedRect>,
    val startHandleRect: PdfTextNormalizedRect,
    val endHandleRect: PdfTextNormalizedRect,
    val granularity: TextSelectionGranularity = TextSelectionGranularity.WORD,
    val isRtl: Boolean = false
) {
    val overallBounds: PdfTextNormalizedRect
        get() = lineRects.reduceOrNull { acc, r -> acc.union(r) } ?: startHandleRect
}

data class PdfDocumentSearchMatch(
    val pageNumber: Int,
    val snippet: String,
    val matchCount: Int
)

/**
 * Pure-Kotlin PDF Text Selection Engine supporting:
 * - Accurate hit-testing on PDF word bounding boxes (with generous finger touch tolerance).
 * - Word, Sentence, and Paragraph selection expansion (English & Arabic punctuation aware).
 * - Smooth Start/End handle dragging with automatic start/end inversion handling.
 * - Line-by-line merged highlight rectangles for Highlight / Underline annotations and UI overlays.
 * - Accurate copied text assembly respecting line breaks and RTL/LTR direction.
 * - Instant in-document search across extracted pages.
 */
object PdfTextSelectionEngine {

    private val sentenceTerminators = setOf('.', '!', '?', '؟', '؛', '\n')

    fun containsArabic(text: String): Boolean =
        text.any { ch ->
            ch in '\u0600'..'\u06FF' ||
                ch in '\u0750'..'\u077F' ||
                ch in '\u08A0'..'\u08FF' ||
                ch in '\uFB50'..'\uFDFF' ||
                ch in '\uFE70'..'\uFEFF'
        }

    /**
     * Finds the word closest to normalized page touch point `(normX, normY)`.
     * Prefers direct hits (with small finger margin), falling back to nearest word within [maxDistance].
     */
    fun hitTestWord(
        layer: PdfPageTextLayer,
        normX: Float,
        normY: Float,
        maxDistance: Float = 0.085f
    ): PdfTextWord? {
        if (layer.words.isEmpty()) return null
        val x = normX.coerceIn(0f, 1f)
        val y = normY.coerceIn(0f, 1f)

        // Pass 1: exact or padded finger hit
        val directHits = layer.words.filter { it.bounds.contains(x, y, paddingX = 0.012f, paddingY = 0.014f) }
        if (directHits.isNotEmpty()) {
            return directHits.minByOrNull { word ->
                hypot((word.bounds.centerX - x).toDouble(), (word.bounds.centerY - y).toDouble())
            }
        }

        // Pass 2: nearest word within touch radius (vertical distance weighted slightly higher so lines don't jump)
        var bestWord: PdfTextWord? = null
        var bestScore = Float.MAX_VALUE
        for (word in layer.words) {
            val rawDist = word.bounds.distanceToPoint(x, y)
            if (rawDist <= maxDistance) {
                val dy = abs(word.bounds.centerY - y)
                val dx = abs(word.bounds.centerX - x)
                val score = rawDist + dy * 0.35f + dx * 0.05f
                if (score < bestScore) {
                    bestScore = score
                    bestWord = word
                }
            }
        }
        return bestWord
    }

    fun selectWord(layer: PdfPageTextLayer, wordIndex: Int): PdfTextSelection? {
        if (wordIndex !in layer.words.indices) return null
        return buildSelection(layer, wordIndex, wordIndex, TextSelectionGranularity.WORD)
    }

    fun selectAtPoint(layer: PdfPageTextLayer, normX: Float, normY: Float): PdfTextSelection? {
        val hit = hitTestWord(layer, normX, normY) ?: return null
        return selectWord(layer, hit.index)
    }

    fun expandToSentence(layer: PdfPageTextLayer, current: PdfTextSelection): PdfTextSelection {
        if (layer.words.isEmpty()) return current
        val anchorStart = current.startWordIndex.coerceIn(0, layer.words.lastIndex)
        val anchorEnd = current.endWordIndex.coerceIn(anchorStart, layer.words.lastIndex)
        val paragraphId = layer.words[anchorStart].paragraphIndex

        var start = anchorStart
        while (start > 0) {
            val prev = layer.words[start - 1]
            if (prev.paragraphIndex != paragraphId) break
            val prevTrimmed = prev.text.trimEnd()
            if (prevTrimmed.isNotEmpty() && prevTrimmed.last() in sentenceTerminators) break
            start--
        }

        var end = anchorEnd
        while (end < layer.words.lastIndex) {
            val curWord = layer.words[end]
            val trimmed = curWord.text.trimEnd()
            if (trimmed.isNotEmpty() && trimmed.last() in sentenceTerminators) break
            val next = layer.words[end + 1]
            if (next.paragraphIndex != curWord.paragraphIndex) break
            end++
        }

        return buildSelection(layer, start, end, TextSelectionGranularity.SENTENCE) ?: current
    }

    fun expandToParagraph(layer: PdfPageTextLayer, current: PdfTextSelection): PdfTextSelection {
        if (layer.words.isEmpty()) return current
        val anchorStart = current.startWordIndex.coerceIn(0, layer.words.lastIndex)
        val anchorEnd = current.endWordIndex.coerceIn(anchorStart, layer.words.lastIndex)
        val startParagraph = layer.words[anchorStart].paragraphIndex
        val endParagraph = layer.words[anchorEnd].paragraphIndex

        var start = anchorStart
        while (start > 0 && layer.words[start - 1].paragraphIndex == startParagraph) {
            start--
        }
        var end = anchorEnd
        while (end < layer.words.lastIndex && layer.words[end + 1].paragraphIndex == endParagraph) {
            end++
        }
        return buildSelection(layer, start, end, TextSelectionGranularity.PARAGRAPH) ?: current
    }

    /**
     * Updates either the start handle or end handle to the word nearest `(normX, normY)`.
     * Automatically normalizes range if the user drags past the opposite handle.
     */
    fun updateSelectionHandle(
        layer: PdfPageTextLayer,
        current: PdfTextSelection,
        isStartHandle: Boolean,
        normX: Float,
        normY: Float
    ): PdfTextSelection {
        val hit = hitTestWord(layer, normX, normY, maxDistance = 0.25f) ?: return current
        val rawStart = if (isStartHandle) hit.index else current.startWordIndex
        val rawEnd = if (isStartHandle) current.endWordIndex else hit.index
        val newStart = min(rawStart, rawEnd).coerceIn(0, layer.words.lastIndex)
        val newEnd = max(rawStart, rawEnd).coerceIn(newStart, layer.words.lastIndex)
        if (newStart == current.startWordIndex && newEnd == current.endWordIndex) {
            return current
        }
        return buildSelection(layer, newStart, newEnd, TextSelectionGranularity.CUSTOM) ?: current
    }

    fun buildSelection(
        layer: PdfPageTextLayer,
        startWordIndex: Int,
        endWordIndex: Int,
        granularity: TextSelectionGranularity
    ): PdfTextSelection? {
        if (layer.words.isEmpty()) return null
        val start = min(startWordIndex, endWordIndex).coerceIn(0, layer.words.lastIndex)
        val end = max(startWordIndex, endWordIndex).coerceIn(start, layer.words.lastIndex)
        val slice = layer.words.subList(start, end + 1)

        val text = buildCopiedText(layer, start, end)
        val isRtl = containsArabic(text)

        // Merge bounds per line for clean, continuous highlight & underline boxes
        val groupedByLine = linkedMapOf<Int, MutableList<PdfTextWord>>()
        for (w in slice) {
            groupedByLine.getOrPut(w.lineIndex) { mutableListOf() }.add(w)
        }
        val lineRects = groupedByLine.values.map { lineWords ->
            lineWords.map { it.bounds }.reduce { acc, r -> acc.union(r) }
        }

        val startRect = slice.first().bounds
        val endRect = slice.last().bounds
        return PdfTextSelection(
            documentId = layer.documentId,
            pageNumber = layer.pageNumber,
            startWordIndex = start,
            endWordIndex = end,
            selectedText = text,
            lineRects = lineRects,
            startHandleRect = startRect,
            endHandleRect = endRect,
            granularity = granularity,
            isRtl = isRtl
        )
    }

    fun buildCopiedText(layer: PdfPageTextLayer, startWordIndex: Int, endWordIndex: Int): String {
        if (layer.words.isEmpty()) return ""
        val start = min(startWordIndex, endWordIndex).coerceIn(0, layer.words.lastIndex)
        val end = max(startWordIndex, endWordIndex).coerceIn(start, layer.words.lastIndex)
        val sb = StringBuilder()
        var prevLine = -1
        var prevParagraph = -1
        for (i in start..end) {
            val w = layer.words[i]
            if (prevLine != -1) {
                when {
                    w.paragraphIndex != prevParagraph -> sb.append("\n\n")
                    w.lineIndex != prevLine -> sb.append('\n')
                    else -> sb.append(' ')
                }
            }
            sb.append(w.text)
            prevLine = w.lineIndex
            prevParagraph = w.paragraphIndex
        }
        return sb.toString().trim()
    }

    /**
     * Searches across all extracted pages of the current document for [query] (case-insensitive)
     * and returns page numbers with concise highlighted snippets.
     */
    fun searchInDocumentPages(
        query: String,
        pages: List<Pair<Int, String>>,
        maxResults: Int = 25
    ): List<PdfDocumentSearchMatch> {
        val needle = query.trim()
        if (needle.length < 2) return emptyList()
        val matches = mutableListOf<PdfDocumentSearchMatch>()
        for ((pageNum, rawText) in pages.sortedBy { it.first }) {
            if (rawText.isBlank()) continue
            var searchFrom = 0
            var count = 0
            var firstHitIdx = -1
            while (true) {
                val idx = rawText.indexOf(needle, startIndex = searchFrom, ignoreCase = true)
                if (idx < 0) break
                if (firstHitIdx < 0) firstHitIdx = idx
                count++
                searchFrom = idx + needle.length
            }
            if (count > 0 && firstHitIdx >= 0) {
                val snippetStart = (firstHitIdx - 48).coerceAtLeast(0)
                val snippetEnd = (firstHitIdx + needle.length + 72).coerceAtMost(rawText.length)
                val snippet = buildString {
                    if (snippetStart > 0) append("…")
                    append(rawText.substring(snippetStart, snippetEnd).replace(Regex("\\s+"), " ").trim())
                    if (snippetEnd < rawText.length) append("…")
                }
                matches.add(
                    PdfDocumentSearchMatch(
                        pageNumber = pageNum,
                        snippet = snippet,
                        matchCount = count
                    )
                )
                if (matches.size >= maxResults) break
            }
        }
        return matches
    }

    /**
     * Builds a normalized word/line layout from plain OCR/extracted text when a scanned PDF page
     * lacks an embedded PDFBox glyph text stream, so finger text selection still works gracefully.
     */
    fun buildFallbackLayerFromPlainText(
        documentId: String,
        pageNumber: Int,
        plainText: String
    ): PdfPageTextLayer {
        val rawLines = plainText.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (rawLines.isEmpty()) {
            return PdfPageTextLayer(documentId, pageNumber, emptyList(), emptyList(), isApproximateFallback = true)
        }
        val words = mutableListOf<PdfTextWord>()
        val lines = mutableListOf<PdfTextLine>()
        val topMargin = 0.07f
        val bottomMargin = 0.93f
        val usableHeight = (bottomMargin - topMargin)
        val lineStep = (usableHeight / rawLines.size.coerceAtLeast(12)).coerceIn(0.022f, 0.055f)
        val lineHeight = (lineStep * 0.72f).coerceIn(0.015f, 0.04f)
        var paragraphIdx = 0

        rawLines.forEachIndexed { lineIdx, lineText ->
            val top = (topMargin + lineIdx * lineStep).coerceIn(0.02f, 0.95f)
            val bottom = (top + lineHeight).coerceIn(top + 0.01f, 0.99f)
            val isRtl = containsArabic(lineText)
            val tokens = lineText.split(Regex("\\s+")).filter { it.isNotBlank() }
            if (tokens.isEmpty()) return@forEachIndexed
            val totalChars = tokens.sumOf { it.length }.coerceAtLeast(1)
            val leftMargin = 0.06f
            val rightMargin = 0.94f
            val usableWidth = rightMargin - leftMargin
            val startWordIdx = words.size
            var cursor = if (isRtl) rightMargin else leftMargin

            tokens.forEach { token ->
                val share = (token.length.toFloat() / totalChars.toFloat()) * usableWidth * 0.92f
                val wWidth = share.coerceIn(0.025f, 0.45f)
                val gap = (usableWidth * 0.08f / tokens.size.coerceAtLeast(1)).coerceIn(0.004f, 0.02f)
                val rect = if (isRtl) {
                    val r = cursor.coerceIn(leftMargin, rightMargin)
                    val l = (r - wWidth).coerceIn(leftMargin, r)
                    cursor = (l - gap).coerceAtLeast(leftMargin)
                    PdfTextNormalizedRect(l, top, r, bottom)
                } else {
                    val l = cursor.coerceIn(leftMargin, rightMargin)
                    val r = (l + wWidth).coerceIn(l, rightMargin)
                    cursor = (r + gap).coerceAtMost(rightMargin)
                    PdfTextNormalizedRect(l, top, r, bottom)
                }
                words.add(
                    PdfTextWord(
                        index = words.size,
                        lineIndex = lineIdx,
                        paragraphIndex = paragraphIdx,
                        text = token,
                        bounds = rect,
                        isRtl = isRtl
                    )
                )
            }
            val endWordIdx = (words.size - 1).coerceAtLeast(startWordIdx)
            val lineBounds = words.subList(startWordIdx, endWordIdx + 1)
                .map { it.bounds }
                .reduce { acc, r -> acc.union(r) }
            lines.add(
                PdfTextLine(
                    lineIndex = lineIdx,
                    paragraphIndex = paragraphIdx,
                    startWordIndex = startWordIdx,
                    endWordIndex = endWordIdx,
                    bounds = lineBounds,
                    isRtl = isRtl
                )
            )
            if (lineText.endsWith('.') || lineText.endsWith('؟') || lineText.endsWith('!')) {
                paragraphIdx++
            }
        }
        return PdfPageTextLayer(
            documentId = documentId,
            pageNumber = pageNumber,
            words = words,
            lines = lines,
            isApproximateFallback = true
        )
    }

    /**
     * Transforms a normalized rectangle from unrotated PDF page coordinates into upright rendered
     * bitmap coordinates according to `pdPage.rotation` (`0`, `90`, `180`, `270`).
     */
    fun applyPageRotationToNormalizedRect(
        rect: PdfTextNormalizedRect,
        rotationDegrees: Int
    ): PdfTextNormalizedRect {
        val rot = ((rotationDegrees % 360) + 360) % 360
        return when (rot) {
            90 -> PdfTextNormalizedRect(
                left = (1f - rect.bottom).coerceIn(0f, 1f),
                top = rect.left.coerceIn(0f, 1f),
                right = (1f - rect.top).coerceIn(0f, 1f),
                bottom = rect.right.coerceIn(0f, 1f)
            )
            180 -> PdfTextNormalizedRect(
                left = (1f - rect.right).coerceIn(0f, 1f),
                top = (1f - rect.bottom).coerceIn(0f, 1f),
                right = (1f - rect.left).coerceIn(0f, 1f),
                bottom = (1f - rect.top).coerceIn(0f, 1f)
            )
            270 -> PdfTextNormalizedRect(
                left = rect.top.coerceIn(0f, 1f),
                top = (1f - rect.right).coerceIn(0f, 1f),
                right = rect.bottom.coerceIn(0f, 1f),
                bottom = (1f - rect.left).coerceIn(0f, 1f)
            )
            else -> rect
        }
    }
}

/**
 * Extracts real word & line bounding boxes directly from PDF files using PDFBox-Android's
 * [PDFTextStripper.writeString] glyph coordinates, with bounded LRU caching per `(file, page)`.
 * Falls back cleanly to OCR/extracted page text if the page is a pure scanned image.
 */
object PdfTextCoordinateExtractor {

    private val pageLayerCache = LruCache<String, PdfPageTextLayer>(48)

    @Volatile
    private var pdfBoxInitialized: Boolean = false

    fun clearCacheForDocument(documentId: String) {
        val snapshot = pageLayerCache.snapshot()
        snapshot.keys.filter { it.startsWith("$documentId::") }.forEach {
            pageLayerCache.remove(it)
        }
    }

    suspend fun extractPageTextLayer(
        context: Context,
        documentId: String,
        pdfFile: File?,
        pageNumber: Int,
        fallbackPlainText: String = ""
    ): PdfPageTextLayer = withContext(Dispatchers.IO) {
        val cacheKey = "$documentId::$pageNumber::${pdfFile?.lastModified() ?: 0L}"
        pageLayerCache.get(cacheKey)?.let { cached ->
            if (!cached.isEmpty || fallbackPlainText.isBlank()) return@withContext cached
        }

        val extracted = if (pdfFile != null && pdfFile.exists() && pdfFile.length() > 0L) {
            runCatching {
                if (!pdfBoxInitialized) {
                    PDFBoxResourceLoader.init(context.applicationContext)
                    pdfBoxInitialized = true
                }
                extractWithPdfBox(documentId, pdfFile, pageNumber)
            }.getOrNull()
        } else {
            null
        }

        val finalLayer = when {
            extracted != null && !extracted.isEmpty -> extracted
            fallbackPlainText.isNotBlank() ->
                PdfTextSelectionEngine.buildFallbackLayerFromPlainText(documentId, pageNumber, fallbackPlainText)
            else ->
                PdfPageTextLayer(documentId, pageNumber, emptyList(), emptyList(), isApproximateFallback = true)
        }

        pageLayerCache.put(cacheKey, finalLayer)
        finalLayer
    }

    private data class RawWordBox(
        val text: String,
        val rect: PdfTextNormalizedRect,
        val isRtl: Boolean
    )

    private fun extractWithPdfBox(
        documentId: String,
        pdfFile: File,
        pageNumber: Int
    ): PdfPageTextLayer {
        PDDocument.load(pdfFile).use { pdDoc ->
            val totalPages = pdDoc.numberOfPages
            if (pageNumber !in 1..totalPages) {
                return PdfPageTextLayer(documentId, pageNumber, emptyList(), emptyList())
            }
            val pdPage = pdDoc.getPage(pageNumber - 1)
            val cropBox = pdPage.cropBox ?: pdPage.mediaBox
            val pageW = cropBox.width.coerceAtLeast(1f)
            val pageH = cropBox.height.coerceAtLeast(1f)
            val originX = cropBox.lowerLeftX
            val originY = cropBox.lowerLeftY
            val rotation = pdPage.rotation

            val rawWords = mutableListOf<RawWordBox>()
            val stripper = object : PDFTextStripper() {
                init {
                    sortByPosition = true
                    startPage = pageNumber
                    endPage = pageNumber
                }

                override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                    if (text.isNullOrBlank() || textPositions.isNullOrEmpty()) return
                    // Split TextPositions into whitespace-delimited words while preserving exact glyph bounds
                    val currentChars = StringBuilder()
                    var minX = Float.MAX_VALUE
                    var minY = Float.MAX_VALUE
                    var maxX = Float.MIN_VALUE
                    var maxY = Float.MIN_VALUE

                    fun flushWord() {
                        val wordText = currentChars.toString().trim()
                        if (wordText.isNotEmpty() && minX < maxX && minY < maxY) {
                            val normRect = PdfTextNormalizedRect(
                                left = ((minX - originX) / pageW).coerceIn(0f, 1f),
                                top = (minY / pageH).coerceIn(0f, 1f),
                                right = ((maxX - originX) / pageW).coerceIn(0f, 1f),
                                bottom = (maxY / pageH).coerceIn(0f, 1f)
                            )
                            val rotated = PdfTextSelectionEngine.applyPageRotationToNormalizedRect(
                                rect = normRect,
                                rotationDegrees = rotation
                            )
                            if (rotated.width > 0.0005f && rotated.height > 0.0005f) {
                                rawWords.add(
                                    RawWordBox(
                                        text = wordText,
                                        rect = rotated,
                                        isRtl = PdfTextSelectionEngine.containsArabic(wordText)
                                    )
                                )
                            }
                        }
                        currentChars.setLength(0)
                        minX = Float.MAX_VALUE
                        minY = Float.MAX_VALUE
                        maxX = Float.MIN_VALUE
                        maxY = Float.MIN_VALUE
                    }

                    for (tp in textPositions) {
                        val unicode = tp.unicode ?: ""
                        if (unicode.isBlank()) {
                            flushWord()
                            continue
                        }
                        val gx = tp.xDirAdj
                        val gw = tp.widthDirAdj.coerceAtLeast(1f)
                        val gh = tp.heightDir.coerceAtLeast(tp.fontSizeInPt.coerceAtLeast(4f) * 0.85f)
                        // PDFTextStripper yDirAdj is baseline from top of page (0 at top, pageH at bottom)
                        val gyBottom = (tp.yDirAdj + gh * 0.22f) - originY * 0f
                        val gyTop = (tp.yDirAdj - gh * 0.95f)

                        if (currentChars.isNotEmpty() && maxX != Float.MIN_VALUE) {
                            val spaceGap = gx - maxX
                            val avgSpace = tp.widthOfSpace.takeIf { it > 0.5f } ?: (gw * 0.5f)
                            if (spaceGap > avgSpace * 0.72f) {
                                flushWord()
                            }
                        }

                        currentChars.append(unicode)
                        minX = min(minX, gx)
                        maxX = max(maxX, gx + gw)
                        minY = min(minY, gyTop)
                        maxY = max(maxY, gyBottom)
                    }
                    flushWord()
                }
            }
            stripper.writeText(pdDoc, StringWriter())

            if (rawWords.isEmpty()) {
                return PdfPageTextLayer(documentId, pageNumber, emptyList(), emptyList())
            }

            // Group words into visual lines by vertical center proximity
            val sortedVertical = rawWords.sortedBy { it.rect.centerY }
            val lineBuckets = mutableListOf<MutableList<RawWordBox>>()
            for (word in sortedVertical) {
                val targetBucket = lineBuckets.lastOrNull { bucket ->
                    val ref = bucket.first().rect
                    val avgH = max(ref.height, word.rect.height).coerceAtLeast(0.012f)
                    abs(word.rect.centerY - ref.centerY) <= avgH * 0.65f
                }
                if (targetBucket != null) {
                    targetBucket.add(word)
                } else {
                    lineBuckets.add(mutableListOf(word))
                }
            }

            // Sort lines top-to-bottom; inside each line sort LTR or RTL based on dominant script
            val orderedBuckets = lineBuckets.sortedBy { bucket -> bucket.minOf { it.rect.top } }
            val finalWords = mutableListOf<PdfTextWord>()
            val finalLines = mutableListOf<PdfTextLine>()
            var paragraphIndex = 0
            var prevLineBottom = -1f
            var prevLineHeight = 0.02f

            orderedBuckets.forEachIndexed { lineIdx, bucket ->
                val rtlCount = bucket.count { it.isRtl }
                val lineIsRtl = rtlCount > bucket.size / 2
                val orderedLineWords = if (lineIsRtl) {
                    bucket.sortedByDescending { it.rect.right }
                } else {
                    bucket.sortedBy { it.rect.left }
                }
                val lineRect = orderedLineWords.map { it.rect }.reduce { acc, r -> acc.union(r) }
                if (prevLineBottom >= 0f) {
                    val gap = lineRect.top - prevLineBottom
                    if (gap > prevLineHeight * 1.45f) {
                        paragraphIndex++
                    }
                }
                val startWordIdx = finalWords.size
                orderedLineWords.forEach { rw ->
                    finalWords.add(
                        PdfTextWord(
                            index = finalWords.size,
                            lineIndex = lineIdx,
                            paragraphIndex = paragraphIndex,
                            text = rw.text,
                            bounds = rw.rect,
                            isRtl = lineIsRtl
                        )
                    )
                }
                val endWordIdx = (finalWords.size - 1).coerceAtLeast(startWordIdx)
                finalLines.add(
                    PdfTextLine(
                        lineIndex = lineIdx,
                        paragraphIndex = paragraphIndex,
                        startWordIndex = startWordIdx,
                        endWordIndex = endWordIdx,
                        bounds = lineRect,
                        isRtl = lineIsRtl
                    )
                )
                prevLineBottom = lineRect.bottom
                prevLineHeight = lineRect.height.coerceAtLeast(0.012f)
            }

            return PdfPageTextLayer(
                documentId = documentId,
                pageNumber = pageNumber,
                words = finalWords,
                lines = finalLines,
                isApproximateFallback = false
            )
        }
    }
}
