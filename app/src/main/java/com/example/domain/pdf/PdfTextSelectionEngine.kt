package com.example.domain.pdf

import com.example.domain.rag.NormalizedPdfRect
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

enum class PdfSelectionScope(val arLabel: String, val enLabel: String) {
    WORD("كلمة", "Word"),
    SENTENCE("جملة", "Sentence"),
    PARAGRAPH("فقرة", "Paragraph")
}

enum class PdfTextExtractionSource {
    PDF_NATIVE_COORDINATES,
    OCR_OVERLAY_COORDINATES,
    NONE
}

enum class PdfSelectionAiAction(val arLabel: String, val enLabel: String) {
    TRANSLATE("ترجمة", "Translate"),
    DEFINE("تعريف", "Define"),
    EXPLAIN("شرح", "Explain")
}

data class PdfTextWord(
    val indexInPage: Int,
    val lineIndex: Int,
    val text: String,
    val bounds: NormalizedPdfRect,
    val baselineY: Float,
    val isRtl: Boolean = false
)

data class PdfTextLine(
    val lineIndex: Int,
    val wordIndices: IntRange,
    val bounds: NormalizedPdfRect,
    val baselineY: Float,
    val isRtl: Boolean = false
)

data class PdfPageTextLayout(
    val pdfFileId: String,
    val pageNumber: Int,
    val words: List<PdfTextWord>,
    val lines: List<PdfTextLine>,
    val source: PdfTextExtractionSource,
    val needsOcr: Boolean = false
) {
    val isEmpty: Boolean get() = words.isEmpty()

    val fullText: String
        get() = if (words.isEmpty()) {
            ""
        } else {
            lines.joinToString("\n") { line ->
                line.wordIndices
                    .filter { it in words.indices }
                    .joinToString(" ") { words[it].text }
            }
        }
}

data class PdfTextSelectionRange(
    val pdfFileId: String,
    val pageNumber: Int,
    val startWordIndex: Int,
    val endWordIndex: Int,
    val scope: PdfSelectionScope = PdfSelectionScope.WORD
) {
    val normalizedStart: Int get() = min(startWordIndex, endWordIndex)
    val normalizedEnd: Int get() = max(startWordIndex, endWordIndex)
}

/**
 * Dual-path PDF text coordinate extraction & pure-Kotlin selection engine:
 * - Path A (Text-based PDFs): Extracts exact single-page word/line bounding boxes via PDFBox-Android
 *   (`PDDocument` + `PDFTextStripper.writeString`) respecting CropBox & Page Rotation, cached in a
 *   bounded 16-page LRU cache. Never converts text PDFs to images or invokes OCR.
 * - Path B (Scanned / Image-only PDFs): Preserves the original rendered page image and constructs a
 *   transparent coordinate-mapped word/line overlay from Vision OCR text.
 */
object PdfTextSelectionEngine {

    private const val MAX_CACHED_PAGES = 16
    private const val MIN_MEANINGFUL_CHARS_FOR_NATIVE = 12

    private val cacheLock = Any()
    private val layoutCache = object : LinkedHashMap<String, PdfPageTextLayout>(
        MAX_CACHED_PAGES + 4,
        0.75f,
        true
    ) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PdfPageTextLayout>?): Boolean {
            return size > MAX_CACHED_PAGES
        }
    }

    fun clearCacheForDocument(pdfFileId: String) {
        synchronized(cacheLock) {
            val keys = layoutCache.keys.filter { it.startsWith("$pdfFileId::") }
            keys.forEach { layoutCache.remove(it) }
        }
    }

    fun clearAllCache() {
        synchronized(cacheLock) {
            layoutCache.clear()
        }
    }

    suspend fun extractPageTextLayout(
        pdfFile: File?,
        pdfFileId: String,
        pageNumber: Int,
        fallbackOcrText: String = ""
    ): PdfPageTextLayout = withContext(Dispatchers.IO) {
        val cleanFallback = fallbackOcrText.trim()
        val cacheKey = buildString {
            append(pdfFileId)
            append("::")
            append(pageNumber)
            append("::")
            append(pdfFile?.lastModified() ?: 0L)
            append("::")
            append(cleanFallback.hashCode())
        }
        synchronized(cacheLock) {
            layoutCache[cacheKey]?.let { return@withContext it }
        }

        val nativeLayout = if (pdfFile != null && pdfFile.exists() && pageNumber >= 1) {
            runCatching {
                extractNativePdfBoxPageLayout(pdfFile, pdfFileId, pageNumber)
            }.getOrNull()
        } else {
            null
        }

        val nativeMeaningfulChars = nativeLayout?.words?.sumOf { word ->
            word.text.count { ch -> ch.isLetterOrDigit() }
        } ?: 0

        val resolved = when {
            nativeLayout != null && nativeMeaningfulChars >= MIN_MEANINGFUL_CHARS_FOR_NATIVE -> {
                nativeLayout
            }
            cleanFallback.count { it.isLetterOrDigit() } >= MIN_MEANINGFUL_CHARS_FOR_NATIVE -> {
                buildOcrOverlayLayout(
                    pdfFileId = pdfFileId,
                    pageNumber = pageNumber,
                    ocrText = cleanFallback
                )
            }
            nativeLayout != null && nativeLayout.words.isNotEmpty() -> {
                nativeLayout
            }
            cleanFallback.isNotBlank() -> {
                buildOcrOverlayLayout(
                    pdfFileId = pdfFileId,
                    pageNumber = pageNumber,
                    ocrText = cleanFallback
                )
            }
            else -> {
                PdfPageTextLayout(
                    pdfFileId = pdfFileId,
                    pageNumber = pageNumber,
                    words = emptyList(),
                    lines = emptyList(),
                    source = PdfTextExtractionSource.NONE,
                    needsOcr = true
                )
            }
        }

        synchronized(cacheLock) {
            layoutCache[cacheKey] = resolved
        }
        resolved
    }

    private fun extractNativePdfBoxPageLayout(
        pdfFile: File,
        pdfFileId: String,
        pageNumber: Int
    ): PdfPageTextLayout? {
        PDDocument.load(pdfFile).use { document ->
            if (pageNumber < 1 || pageNumber > document.numberOfPages) return null
            val pdPage = document.getPage(pageNumber - 1)
            val mediaBox = pdPage.mediaBox ?: PDRectangle.A4
            val cropBox = pdPage.cropBox ?: mediaBox
            val rotation = ((pdPage.rotation % 360) + 360) % 360

            val (originX, originY, visWidth, visHeight) = computeVisibleViewportBounds(
                mediaBox = mediaBox,
                cropBox = cropBox,
                rotation = rotation
            )

            val rawWords = ArrayList<RawWordToken>(128)
            val stripper = object : PDFTextStripper() {
                init {
                    sortByPosition = true
                    addMoreFormatting = false
                    startPage = pageNumber
                    endPage = pageNumber
                }

                override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                    if (textPositions.isNullOrEmpty()) {
                        super.writeString(text, textPositions)
                        return
                    }
                    // Arabic PDF producers differ in stream order. Use physical glyph positions
                    // when each letter has its own coordinate; preserve shaped ligatures as units.
                    val start = rawWords.size
                    collectWordsFromTextPositions(
                        textPositions = textPositions,
                        originX = originX,
                        originY = originY,
                        visWidth = visWidth,
                        visHeight = visHeight,
                        outWords = rawWords
                    )
                    val logical = nativeLogicalWord(text)?.let { word ->
                        if (containsRtlChar(word)) arabicByPosition(word, textPositions.map {
                            it.xDirAdj to it.unicode.orEmpty()
                        }) else word
                    }
                    if (logical != null && containsRtlChar(logical) && rawWords.size > start) {
                        val glyphs = rawWords.subList(start, rawWords.size)
                        val merged = RawWordToken(
                            text = logical,
                            left = glyphs.minOf { it.left }, top = glyphs.minOf { it.top },
                            right = glyphs.maxOf { it.right }, bottom = glyphs.maxOf { it.bottom },
                            baselineY = glyphs.map { it.baselineY }.average().toFloat(),
                            isRtl = true
                        )
                        glyphs.clear()
                        rawWords.add(merged)
                    }
                    super.writeString(text, textPositions)
                }
            }
            stripper.getText(document)

            if (rawWords.isEmpty()) return null
            return assembleWordsAndLines(
                pdfFileId = pdfFileId,
                pageNumber = pageNumber,
                rawWords = rawWords,
                source = PdfTextExtractionSource.PDF_NATIVE_COORDINATES
            )
        }
    }

    private data class VisibleBounds(
        val originX: Float,
        val originY: Float,
        val width: Float,
        val height: Float
    )

    private fun computeVisibleViewportBounds(
        mediaBox: PDRectangle,
        cropBox: PDRectangle,
        rotation: Int
    ): VisibleBounds {
        val rawCropW = cropBox.width.coerceAtLeast(1f)
        val rawCropH = cropBox.height.coerceAtLeast(1f)
        return when (rotation) {
            90 -> VisibleBounds(
                originX = (cropBox.lowerLeftY - mediaBox.lowerLeftY).coerceAtLeast(0f),
                originY = (cropBox.lowerLeftX - mediaBox.lowerLeftX).coerceAtLeast(0f),
                width = rawCropH,
                height = rawCropW
            )
            180 -> VisibleBounds(
                originX = (mediaBox.upperRightX - cropBox.upperRightX).coerceAtLeast(0f),
                originY = (cropBox.lowerLeftY - mediaBox.lowerLeftY).coerceAtLeast(0f),
                width = rawCropW,
                height = rawCropH
            )
            270 -> VisibleBounds(
                originX = (mediaBox.upperRightY - cropBox.upperRightY).coerceAtLeast(0f),
                originY = (mediaBox.upperRightX - cropBox.upperRightX).coerceAtLeast(0f),
                width = rawCropH,
                height = rawCropW
            )
            else -> VisibleBounds(
                originX = (cropBox.lowerLeftX - mediaBox.lowerLeftX).coerceAtLeast(0f),
                originY = (mediaBox.upperRightY - cropBox.upperRightY).coerceAtLeast(0f),
                width = rawCropW,
                height = rawCropH
            )
        }
    }

    private data class RawWordToken(
        val text: String,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val baselineY: Float,
        val isRtl: Boolean
    )

    private fun collectWordsFromTextPositions(
        textPositions: List<TextPosition>,
        originX: Float,
        originY: Float,
        visWidth: Float,
        visHeight: Float,
        outWords: MutableList<RawWordToken>
    ) {
        val tokenChars = StringBuilder()
        var minLeft = Float.MAX_VALUE
        var minTop = Float.MAX_VALUE
        var maxRight = -Float.MAX_VALUE
        var maxBottom = -Float.MAX_VALUE
        var baselineSum = 0f
        var posCount = 0
        var prevEndX = Float.NaN
        var prevBaselineY = Float.NaN
        var prevCharWidth = 0f

        fun flushToken() {
            val normalizedText = normalizeGlyphText(tokenChars.toString()).trim()
            if (normalizedText.isNotEmpty() && posCount > 0) {
                val left = ((minLeft - originX) / visWidth).coerceIn(0f, 0.995f)
                val top = ((minTop - originY) / visHeight).coerceIn(0f, 0.995f)
                val right = ((maxRight - originX) / visWidth).coerceIn((left + 0.004f).coerceAtMost(1f), 1f)
                val bottom = ((maxBottom - originY) / visHeight).coerceIn((top + 0.008f).coerceAtMost(1f), 1f)
                val avgBase = (((baselineSum / posCount) - originY) / visHeight).coerceIn(top, bottom)
                if (right > left && bottom > top) {
                    outWords.add(
                        RawWordToken(
                            text = normalizedText,
                            left = left,
                            top = top,
                            right = right,
                            bottom = bottom,
                            baselineY = avgBase,
                            isRtl = containsRtlChar(normalizedText)
                        )
                    )
                }
            }
            tokenChars.setLength(0)
            minLeft = Float.MAX_VALUE
            minTop = Float.MAX_VALUE
            maxRight = -Float.MAX_VALUE
            maxBottom = -Float.MAX_VALUE
            baselineSum = 0f
            posCount = 0
        }

        for (tp in textPositions) {
            val rawStr = tp.unicode ?: continue
            val isWhitespaceOnly = rawStr.isBlank()
            val x = tp.xDirAdj
            val yBase = tp.yDirAdj
            val glyphW = tp.widthDirAdj.coerceAtLeast(0.5f)
            val glyphH = max(tp.heightDir, tp.fontSizeInPt * 0.72f).coerceAtLeast(4f)
            val topY = yBase - glyphH * 0.92f
            val bottomY = yBase + glyphH * 0.24f

            if (isWhitespaceOnly) {
                flushToken()
                prevEndX = Float.NaN
                continue
            }

            if (posCount > 0 && !prevEndX.isNaN()) {
                val horizontalGap = abs(x - prevEndX)
                val backwardJump = (prevEndX - (x + glyphW))
                val baselineShift = abs(yBase - prevBaselineY)
                val gapLimit = max(prevCharWidth * 0.68f, glyphH * 0.34f)
                if (baselineShift > glyphH * 0.55f ||
                    (horizontalGap > gapLimit && backwardJump < prevCharWidth * 0.2f) ||
                    horizontalGap > gapLimit * 2.2f
                ) {
                    flushToken()
                }
            }

            tokenChars.append(rawStr)
            if (x < minLeft) minLeft = x
            if (topY < minTop) minTop = topY
            if (x + glyphW > maxRight) maxRight = x + glyphW
            if (bottomY > maxBottom) maxBottom = bottomY
            baselineSum += yBase
            posCount++

            prevEndX = x + glyphW
            prevBaselineY = yBase
            prevCharWidth = glyphW
        }
        flushToken()
    }

    private fun assembleWordsAndLines(
        pdfFileId: String,
        pageNumber: Int,
        rawWords: List<RawWordToken>,
        source: PdfTextExtractionSource
    ): PdfPageTextLayout {
        // Group raw tokens into horizontal lines by overlapping Y / close baseline
        val sortedByY = rawWords.sortedWith(compareBy<RawWordToken> { it.baselineY }.thenBy { it.left })
        val lineBuckets = mutableListOf<MutableList<RawWordToken>>()

        for (tok in sortedByY) {
            val tokHeight = (tok.bottom - tok.top).coerceAtLeast(0.01f)
            val targetBucket = lineBuckets.lastOrNull { bucket ->
                val ref = bucket.first()
                val refHeight = (ref.bottom - ref.top).coerceAtLeast(0.01f)
                val yTol = max(tokHeight, refHeight) * 0.62f
                abs(tok.baselineY - ref.baselineY) <= yTol
            }
            if (targetBucket != null) {
                targetBucket.add(tok)
            } else {
                lineBuckets.add(mutableListOf(tok))
            }
        }

        val finalWords = ArrayList<PdfTextWord>(rawWords.size)
        val finalLines = ArrayList<PdfTextLine>(lineBuckets.size)

        lineBuckets.forEachIndexed { lineIdx, bucket ->
            val rtlCount = bucket.count { it.isRtl }
            val lineIsRtl = rtlCount * 2 >= bucket.size
            // Order words in natural reading direction for the line
            val physical = if (lineIsRtl) bucket.sortedByDescending { it.right } else bucket.sortedBy { it.left }
            val ordered = mutableListOf<RawWordToken>()
            var runStart = 0
            while (runStart < physical.size) {
                var runEnd = runStart + 1
                while (runEnd < physical.size && physical[runEnd].isRtl == physical[runStart].isRtl) runEnd++
                val run = physical.subList(runStart, runEnd)
                ordered.addAll(if (physical[runStart].isRtl != lineIsRtl) run.asReversed() else run)
                runStart = runEnd
            }
            val startIdx = finalWords.size
            var lineLeft = 1f
            var lineTop = 1f
            var lineRight = 0f
            var lineBottom = 0f
            var baseSum = 0f

            ordered.forEach { tok ->
                val wordIdx = finalWords.size
                finalWords.add(
                    PdfTextWord(
                        indexInPage = wordIdx,
                        lineIndex = lineIdx,
                        text = tok.text,
                        bounds = NormalizedPdfRect(
                            x = tok.left,
                            y = tok.top,
                            width = (tok.right - tok.left).coerceAtLeast(0.004f),
                            height = (tok.bottom - tok.top).coerceAtLeast(0.008f)
                        ),
                        baselineY = tok.baselineY,
                        isRtl = tok.isRtl
                    )
                )
                lineLeft = min(lineLeft, tok.left)
                lineTop = min(lineTop, tok.top)
                lineRight = max(lineRight, tok.right)
                lineBottom = max(lineBottom, tok.bottom)
                baseSum += tok.baselineY
            }
            val endIdx = finalWords.size - 1
            if (endIdx >= startIdx) {
                finalLines.add(
                    PdfTextLine(
                        lineIndex = lineIdx,
                        wordIndices = startIdx..endIdx,
                        bounds = NormalizedPdfRect(
                            x = lineLeft,
                            y = lineTop,
                            width = (lineRight - lineLeft).coerceAtLeast(0.01f),
                            height = (lineBottom - lineTop).coerceAtLeast(0.01f)
                        ),
                        baselineY = baseSum / ordered.size,
                        isRtl = lineIsRtl
                    )
                )
            }
        }

        return PdfPageTextLayout(
            pdfFileId = pdfFileId,
            pageNumber = pageNumber,
            words = finalWords,
            lines = finalLines,
            source = source,
            needsOcr = false
        )
    }

    /**
     * Builds a transparent coordinate-mapped text overlay from Vision OCR output for scanned /
     * image-only PDF pages while keeping the original rendered page image completely untouched.
     */
    fun buildOcrOverlayLayout(
        pdfFileId: String,
        pageNumber: Int,
        ocrText: String
    ): PdfPageTextLayout {
        val cleanLines = ocrText
            .replace("\r\n", "\n")
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotBlank() }

        if (cleanLines.isEmpty()) {
            return PdfPageTextLayout(
                pdfFileId = pdfFileId,
                pageNumber = pageNumber,
                words = emptyList(),
                lines = emptyList(),
                source = PdfTextExtractionSource.NONE,
                needsOcr = true
            )
        }

        val words = ArrayList<PdfTextWord>(cleanLines.size * 7)
        val lines = ArrayList<PdfTextLine>(cleanLines.size)

        val topMargin = 0.06f
        val bottomMargin = 0.94f
        val leftMargin = 0.06f
        val rightMargin = 0.94f
        val usableHeight = bottomMargin - topMargin
        val slotCount = cleanLines.size.coerceAtLeast(8)
        val lineStep = (usableHeight / slotCount.toFloat()).coerceIn(0.018f, 0.055f)
        val lineHeight = (lineStep * 0.78f).coerceIn(0.015f, 0.044f)

        cleanLines.forEachIndexed { lineIdx, rawLine ->
            val tokens = rawLine.split(Regex("\\s+")).filter { it.isNotBlank() }
            if (tokens.isEmpty()) return@forEachIndexed

            val lineTop = (topMargin + lineIdx * lineStep).coerceAtMost(0.95f)
            val lineBottom = (lineTop + lineHeight).coerceAtMost(0.985f)
            val baselineY = lineTop + (lineBottom - lineTop) * 0.78f
            val isRtl = containsRtlChar(rawLine)
            val startIdx = words.size

            val totalChars = tokens.sumOf { it.length.coerceAtLeast(1) }.coerceAtLeast(1)
            val lineSpan = (rightMargin - leftMargin)
                .times((totalChars.toFloat() / 46f).coerceIn(0.28f, 1.0f))
            val gap = 0.008f
            val totalGap = gap * (tokens.size - 1).coerceAtLeast(0)
            val availableWordSpan = (lineSpan - totalGap).coerceAtLeast(0.06f)

            var cursorX = if (isRtl) rightMargin else leftMargin
            tokens.forEach { token ->
                val weight = token.length.coerceAtLeast(1).toFloat() / totalChars.toFloat()
                val wordW = (availableWordSpan * weight).coerceAtLeast(0.014f)
                val wordLeft: Float
                val wordRight: Float
                if (isRtl) {
                    wordRight = cursorX.coerceIn(0.02f, 0.98f)
                    wordLeft = (cursorX - wordW).coerceIn(0.01f, wordRight - 0.004f)
                    cursorX = wordLeft - gap
                } else {
                    wordLeft = cursorX.coerceIn(0.01f, 0.98f)
                    wordRight = (cursorX + wordW).coerceIn(wordLeft + 0.004f, 0.99f)
                    cursorX = wordRight + gap
                }
                words.add(
                    PdfTextWord(
                        indexInPage = words.size,
                        lineIndex = lines.size,
                        text = token,
                        bounds = NormalizedPdfRect(
                            x = wordLeft,
                            y = lineTop,
                            width = (wordRight - wordLeft).coerceAtLeast(0.004f),
                            height = (lineBottom - lineTop).coerceAtLeast(0.01f)
                        ),
                        baselineY = baselineY,
                        isRtl = isRtl
                    )
                )
            }
            val endIdx = words.size - 1
            if (endIdx >= startIdx) {
                val minX = words.subList(startIdx, endIdx + 1).minOf { it.bounds.x }
                val maxX = words.subList(startIdx, endIdx + 1).maxOf { it.bounds.x + it.bounds.width }
                lines.add(
                    PdfTextLine(
                        lineIndex = lines.size,
                        wordIndices = startIdx..endIdx,
                        bounds = NormalizedPdfRect(
                            x = minX,
                            y = lineTop,
                            width = (maxX - minX).coerceAtLeast(0.01f),
                            height = (lineBottom - lineTop).coerceAtLeast(0.01f)
                        ),
                        baselineY = baselineY,
                        isRtl = isRtl
                    )
                )
            }
        }

        return PdfPageTextLayout(
            pdfFileId = pdfFileId,
            pageNumber = pageNumber,
            words = words,
            lines = lines,
            source = PdfTextExtractionSource.OCR_OVERLAY_COORDINATES,
            needsOcr = false
        )
    }

    // --- PURE-KOTLIN SELECTION HIT-TESTING & EXPANSION ---

    fun findWordAt(
        layout: PdfPageTextLayout,
        normX: Float,
        normY: Float,
        maxRadiusNorm: Float = 0.012f
    ): PdfTextWord? {
        if (layout.words.isEmpty()) return null
        val x = normX.coerceIn(0f, 1f)
        val y = normY.coerceIn(0f, 1f)

        // 1. Exact word box hit (with minimal sub-character edge tolerance)
        layout.words.firstOrNull { word ->
            val b = word.bounds
            x in b.x..(b.x + b.width) &&
                y in b.y..(b.y + b.height)
        }?.let { return it }

        // 2. Very tight perimeter tolerance only (never snap across blank margins or distant paragraphs)
        if (maxRadiusNorm <= 0f) return null
        var best: PdfTextWord? = null
        var bestDist = maxRadiusNorm
        for (word in layout.words) {
            val b = word.bounds
            val cx = x.coerceIn(b.x, b.x + b.width)
            val cy = y.coerceIn(b.y, b.y + b.height)
            val dist = hypot(x - cx, y - cy)
            if (dist < bestDist) {
                bestDist = dist
                best = word
            }
        }
        return best
    }

    fun findNearestWordIndex(
        layout: PdfPageTextLayout,
        normX: Float,
        normY: Float
    ): Int? {
        if (layout.words.isEmpty()) return null
        val x = normX.coerceIn(0f, 1f)
        val y = normY.coerceIn(0f, 1f)

        findWordAt(layout, x, y, 0f)?.let { return it.indexInPage }
        var bestIndex = 0
        var bestScore = Float.MAX_VALUE
        for (word in layout.words) {
            val b = word.bounds
            val cx = x.coerceIn(b.x, b.x + b.width)
            val cy = y.coerceIn(b.y, b.y + b.height)
            val dx = abs(x - cx)
            val inLineBand = y in (b.y - 0.003f)..(b.y + b.height + 0.003f)
            val dyPenalty = if (inLineBand) 0f else abs(y - cy) * 6.5f
            val score = hypot(dx, dyPenalty)
            if (score < bestScore) {
                bestScore = score
                bestIndex = word.indexInPage
            }
        }
        return bestIndex
    }

    fun expandSelection(
        layout: PdfPageTextLayout,
        anchorWordIndex: Int,
        scope: PdfSelectionScope
    ): PdfTextSelectionRange? {
        if (anchorWordIndex !in layout.words.indices) return null
        return when (scope) {
            PdfSelectionScope.WORD -> PdfTextSelectionRange(
                pdfFileId = layout.pdfFileId,
                pageNumber = layout.pageNumber,
                startWordIndex = anchorWordIndex,
                endWordIndex = anchorWordIndex,
                scope = PdfSelectionScope.WORD
            )
            PdfSelectionScope.SENTENCE -> {
                var start = anchorWordIndex
                while (start > 0) {
                    val prevWord = layout.words[start - 1]
                    val currWord = layout.words[start]
                    if (endsSentence(prevWord.text) || abs(currWord.lineIndex - prevWord.lineIndex) > 1) {
                        break
                    }
                    start--
                }
                var end = anchorWordIndex
                while (end < layout.words.lastIndex) {
                    val currWord = layout.words[end]
                    if (endsSentence(currWord.text)) break
                    val nextWord = layout.words[end + 1]
                    if (abs(nextWord.lineIndex - currWord.lineIndex) > 1) break
                    end++
                }
                PdfTextSelectionRange(
                    pdfFileId = layout.pdfFileId,
                    pageNumber = layout.pageNumber,
                    startWordIndex = start,
                    endWordIndex = end,
                    scope = PdfSelectionScope.SENTENCE
                )
            }
            PdfSelectionScope.PARAGRAPH -> {
                val anchorLine = layout.words[anchorWordIndex].lineIndex
                val normalLineGap = computeMedianLineGap(layout.lines)
                val avgLineHeight = layout.lines.map { it.bounds.height }.average().toFloat().coerceAtLeast(0.008f)
                val paragraphBreakGap = max(normalLineGap * 1.65f, avgLineHeight * 1.25f)
                var topLine = anchorLine
                while (topLine > 0 && topLine in layout.lines.indices) {
                    val prevLine = layout.lines[topLine - 1]
                    val currLine = layout.lines[topLine]
                    val gap = currLine.bounds.y - (prevLine.bounds.y + prevLine.bounds.height)
                    if (gap > paragraphBreakGap) break
                    topLine--
                }
                var bottomLine = anchorLine
                while (bottomLine < layout.lines.lastIndex && bottomLine in layout.lines.indices) {
                    val currLine = layout.lines[bottomLine]
                    val nextLine = layout.lines[bottomLine + 1]
                    val gap = nextLine.bounds.y - (currLine.bounds.y + currLine.bounds.height)
                    if (gap > paragraphBreakGap) break
                    bottomLine++
                }
                val startWord = layout.lines.getOrNull(topLine)?.wordIndices?.first ?: anchorWordIndex
                val endWord = layout.lines.getOrNull(bottomLine)?.wordIndices?.last ?: anchorWordIndex
                PdfTextSelectionRange(
                    pdfFileId = layout.pdfFileId,
                    pageNumber = layout.pageNumber,
                    startWordIndex = startWord,
                    endWordIndex = endWord,
                    scope = PdfSelectionScope.PARAGRAPH
                )
            }
        }
    }

    fun extractSelectedText(
        layout: PdfPageTextLayout,
        selection: PdfTextSelectionRange
    ): String {
        if (layout.words.isEmpty()) return ""
        val start = selection.normalizedStart.coerceIn(0, layout.words.lastIndex)
        val end = selection.normalizedEnd.coerceIn(start, layout.words.lastIndex)
        val out = StringBuilder()
        var lastLineIdx = -1
        for (i in start..end) {
            val w = layout.words[i]
            if (out.isNotEmpty()) {
                if (w.lineIndex != lastLineIdx) out.append('\n') else out.append(' ')
            }
            out.append(w.text)
            lastLineIdx = w.lineIndex
        }
        // Determine direction from surrounding glyphs even for a single ambiguous word.
        val selected = out.toString().trim()
        val lines = layout.words.subList(start, end + 1).map { it.lineIndex }.distinct()
        val context = layout.words.filter { it.lineIndex in lines }.groupBy { it.lineIndex }
        return selected.split('\n').mapIndexed { index, part ->
            val line = context[lines.getOrNull(index)]?.joinToString(" ") { it.text }.orEmpty()
            val reverseLine = automaticArabicOrder(line) != line
            part.split(' ').joinToString(" ") { word ->
                val reverse = toggleArabicOrder(word)
                when {
                    automaticArabicOrder(word) != word -> reverse
                    automaticArabicOrder(reverse) == word -> word
                    reverseLine -> reverse
                    else -> word
                }
            }
        }.joinToString("\n")
    }

    internal fun selectionContext(layout: PdfPageTextLayout, selection: PdfTextSelectionRange): String {
        if (layout.words.isEmpty()) return ""
        val start = selection.normalizedStart.coerceIn(layout.words.indices)
        val end = selection.normalizedEnd.coerceIn(start, layout.words.lastIndex)
        fun slice(first: Int, last: Int) = if (last < first) "" else extractSelectedText(layout,
            selection.copy(startWordIndex = first, endWordIndex = last))
        val left = slice(max(0, start - 60), start - 1).takeLast(600)
        val right = slice(end + 1, min(layout.words.lastIndex, end + 60)).take(600)
        return "$left ⟦${slice(start, end).take(580)}⟧ $right".trim()
    }

    // Score each selected line so that words with no direction cues follow their neighbours.
    internal fun automaticArabicOrder(text: String): String = text.split('\n').joinToString("\n") { line ->
        fun score(value: String) = arabicWord.findAll(value).map { match ->
            val word = match.value
            when {
                word in setOf("في", "من", "إلى", "على", "هذا", "هذه", "هو", "هي", "مع", "مرحبا", "اهلا", "أهلا", "أهلاً", "سهلا") -> 3
                word.startsWith("ال") && word.length >= 4 -> 2
                word.endsWith("ة") -> 2
                word.startsWith("ة") || word.startsWith("ى") -> -3
                word.endsWith("ى") || word.endsWith("ات") || word.endsWith("ون") -> 2
                else -> 0
            }
        }.sum()
        if (!arabicWord.containsMatchIn(line)) return@joinToString line
        val reversed = toggleArabicOrder(line)
        if (score(reversed) >= score(line) + 2) reversed else line
    }

    /**
     * Groups contiguous selected words on each line into one clean highlight/underline/strike rectangle
     * per line.
     */
    fun computeSelectionLineRects(
        layout: PdfPageTextLayout,
        selection: PdfTextSelectionRange
    ): List<NormalizedPdfRect> {
        if (layout.words.isEmpty()) return emptyList()
        val start = selection.normalizedStart.coerceIn(0, layout.words.lastIndex)
        val end = selection.normalizedEnd.coerceIn(start, layout.words.lastIndex)
        val selectedWords = layout.words.subList(start, end + 1)
        return selectedWords
            .groupBy { it.lineIndex }
            .toSortedMap()
            .values
            .mapNotNull { lineWords ->
                // Citation rectangles have minimum margins and sizes. Selection must
                // follow the actual glyphs, even a narrow word against the page edge.
                val boxes = lineWords.map { it.bounds }.filter {
                    it.x.isFinite() && it.y.isFinite() && it.width.isFinite() && it.height.isFinite() &&
                        it.width > 0f && it.height > 0f && it.x < 1f && it.y < 1f &&
                        it.right > 0f && it.bottom > 0f
                }
                if (boxes.isEmpty()) return@mapNotNull null
                val left = boxes.minOf { it.x }.coerceAtLeast(0f)
                val top = boxes.minOf { it.y }.coerceAtLeast(0f)
                val right = boxes.maxOf { it.right }
                val bottom = boxes.maxOf { it.bottom }
                NormalizedPdfRect(left, top, right - left, bottom - top)
            }
    }

    /**
     * Converts per-line selection rectangles into `(startPoint, endPoint)` normalized coordinate pairs
     * for vector persistence (`PdfPageAnnotation`).
     * [verticalPositionRatio]: `0.5f` for Highlight or Strikethrough, `0.92f` for Underline.
     */
    fun selectionRectsToMarkupPoints(
        rects: List<NormalizedPdfRect>,
        verticalPositionRatio: Float
    ): List<NormalizedStrokePoint> {
        val ratio = verticalPositionRatio.coerceIn(0.1f, 0.98f)
        val points = ArrayList<NormalizedStrokePoint>(rects.size * 2)
        for (rect in rects) {
            val y = (rect.y + rect.height * ratio).coerceIn(0f, 1f)
            points.add(NormalizedStrokePoint(x = rect.x.coerceIn(0f, 1f), y = y))
            points.add(NormalizedStrokePoint(x = (rect.x + rect.width).coerceIn(0f, 1f), y = y))
        }
        return points
    }

    private fun endsSentence(word: String): Boolean {
        val trimmed = word.trim()
        if (trimmed.isEmpty()) return false
        val last = trimmed.last()
        return last == '.' || last == '!' || last == '?' || last == '؟' || last == '؛'
    }

    private fun computeMedianLineGap(lines: List<PdfTextLine>): Float {
        if (lines.size < 2) return 0.012f
        val gaps = ArrayList<Float>(lines.size - 1)
        for (i in 0 until lines.lastIndex) {
            val g = lines[i + 1].bounds.y - (lines[i].bounds.y + lines[i].bounds.height)
            if (g > 0f && g < 0.25f) gaps.add(g)
        }
        if (gaps.isEmpty()) return 0.012f
        gaps.sort()
        val typicalIdx = (gaps.size / 3).coerceIn(0, gaps.lastIndex)
        return gaps[typicalIdx].coerceAtLeast(0.005f)
    }

    private val arabicRun = Regex("""[\u0620-\u063F\u0641-\u064A\u066E-\u066F\u0671-\u06D3\u06FA-\u06FC\uFB50-\uFDFF\uFE70-\uFEFC][\p{M}]*""")
    private val arabicWord = Regex("""(?:[\u0620-\u063F\u0641-\u064A\u066E-\u066F\u0671-\u06D3\u06FA-\u06FC\uFB50-\uFDFF\uFE70-\uFEFC]\p{M}*)+""")

    internal fun arabicByPosition(word: String, positions: List<Pair<Float, String>>): String {
        if (!arabicWord.matches(word)) return word
        val glyphs = positions.filter { it.second.isNotBlank() }
        if (glyphs.size < 2 || glyphs.any { !it.first.isFinite() || !arabicRun.matches(it.second) } ||
            glyphs.distinctBy { it.first }.size != glyphs.size) return word
        val result = glyphs.sortedByDescending { it.first }.joinToString("") { normalizeGlyphText(it.second) }
        return if (result.toList().sorted() == word.toList().sorted()) result else word
    }

    // Some PDFs have unusable coordinates or store a whole word in a single glyph.
    fun toggleArabicOrder(text: String): String = arabicWord.replace(text) { match ->
        arabicRun.findAll(match.value).map { it.value }.toList().asReversed().joinToString("")
    }

    internal fun nativeLogicalWord(text: String?): String? =
        text?.let(::normalizeGlyphText)?.trim()?.takeIf { it.isNotEmpty() && it.none(Char::isWhitespace) }

    private fun normalizeGlyphText(input: String): String {
        val hasArabicPresForms = input.any { ch -> ch in '\uFB50'..'\uFEFF' }
        return if (hasArabicPresForms) {
            runCatching { Normalizer.normalize(input, Normalizer.Form.NFKC) }.getOrDefault(input)
        } else {
            input
        }
    }

    private fun containsRtlChar(text: String): Boolean =
        text.any { ch -> ch in '\u0590'..'\u08FF' || ch in '\uFB50'..'\uFEFF' }
}
