package com.example.domain.ocr

import com.example.data.ai.AiSecretRedactor
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Authoritative source engine that produced an OCR page result.
 */
enum class OcrEngineSource(val storageTag: String, val displayLabel: String) {
    BAIDU_LOCAL_GPU_OCR("BAIDU_LOCAL_GPU_OCR", "Unlimited-OCR 2 (On-Device GPU)"),
    BAIDU_UNLIMITED_OCR_2("BAIDU_UNLIMITED_OCR_2", "Baidu Unlimited-OCR 2 (Cloud)"),
    GEMINI_VISION("GEMINI_VISION", "Gemini Vision"),
    CACHE("VISION_OCR_CACHE", "Persistent OCR Cache")
}

/**
 * Structural element types preserved in unified OCR output.
 */
enum class OcrElementType {
    HEADING,
    PARAGRAPH,
    TABLE,
    EQUATION,
    LIST_ITEM,
    DIAGRAM,
    OTHER
}

/**
 * Processing quality state for a single unified OCR page result.
 */
enum class OcrProcessingStatus {
    COMPLETED,
    COMPLETED_LOW_QUALITY,
    FAILED
}

/**
 * Normalized bounding box coordinates in [0f..1f] relative to page width & height.
 */
data class OcrNormalizedBBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    fun isValid(): Boolean =
        left in 0f..1f && top in 0f..1f && right in 0f..1f && bottom in 0f..1f &&
            right > left && bottom > top
}

/**
 * Single ordered structural element extracted from a PDF page.
 */
data class UnifiedOcrElement(
    val orderIndex: Int,
    val type: OcrElementType,
    val content: String,
    val bbox: OcrNormalizedBBox? = null,
    val languageTag: String? = null
)

/**
 * Unified, engine-agnostic OCR result for a single document page.
 * Downstream ScholarAI features (PDF Reader, Knowledge Base, Deep Teaching, AI Tutor,
 * Document Summary) consume this structure identically regardless of whether Baidu or Gemini ran.
 */
data class UnifiedOcrPageResult(
    val pageNumber: Int,
    val extractedText: String,
    val elements: List<UnifiedOcrElement>,
    val source: OcrEngineSource,
    val modelUsed: String,
    val status: OcrProcessingStatus,
    val confidenceScore: Int,
    val hasDiagram: Boolean,
    val detectedLanguage: String? = null,
    val qualityWarnings: List<String> = emptyList(),
    val usedCache: Boolean = false
)

/**
 * Health & quota state machine for the primary Baidu Unlimited-OCR 2 engine.
 */
enum class BaiduQuotaState {
    AVAILABLE,
    APPROACHING_LIMIT,
    EXHAUSTED,
    RATE_LIMITED,
    TRANSIENT_ERROR,
    AUTH_OR_CONFIG_ERROR,
    NOT_CONFIGURED
}

/**
 * Persistent, serializable snapshot of Baidu Unlimited-OCR 2 quota & OCR engine statistics.
 * Stored in DataStore and synced safely across sessions/backups (contains ZERO credentials).
 */
data class BaiduQuotaSnapshot(
    val billingCycleKeyUtc8: String = currentBeijingMonthKey(),
    val monthlyQuotaLimitPages: Int? = null,
    val apiReportedRemainingPages: Int? = null,
    val baiduPagesProcessedThisMonth: Int = 0,
    val baiduTotalPagesProcessed: Long = 0L,
    val geminiFallbackPagesProcessed: Long = 0L,
    val state: BaiduQuotaState = BaiduQuotaState.AVAILABLE,
    val lastErrorCode: String = "",
    val lastErrorMessage: String = "",
    val lastUpdatedAtMs: Long = 0L,
    val nextMonthlyResetAtMs: Long = computeNextBeijingMonthResetMs(),
    val quotaExhaustedConfirmedAtMs: Long = 0L,
    val uncertainOutcomeCount: Int = 0,
    val activeRoutingMode: String = "BAIDU_PRIMARY"
) {
    /**
     * Best-effort remaining monthly page count:
     * 1. Authoritative value from API response header if available.
     * 2. Computed from configured [monthlyQuotaLimitPages] minus verified [baiduPagesProcessedThisMonth].
     * 3. `0` if API explicitly confirmed [BaiduQuotaState.EXHAUSTED].
     * 4. `null` if unknown (no configured monthly cap and API does not expose balance query).
     */
    val effectiveRemainingPages: Int?
        get() = when {
            state == BaiduQuotaState.EXHAUSTED -> 0
            apiReportedRemainingPages != null -> apiReportedRemainingPages.coerceAtLeast(0)
            monthlyQuotaLimitPages != null && monthlyQuotaLimitPages > 0 ->
                (monthlyQuotaLimitPages - baiduPagesProcessedThisMonth).coerceAtLeast(0)
            else -> null
        }

    fun toJson(): String = JSONObject().apply {
        put("billingCycleKeyUtc8", billingCycleKeyUtc8)
        if (monthlyQuotaLimitPages != null) put("monthlyQuotaLimitPages", monthlyQuotaLimitPages)
        if (apiReportedRemainingPages != null) put("apiReportedRemainingPages", apiReportedRemainingPages)
        put("baiduPagesProcessedThisMonth", baiduPagesProcessedThisMonth)
        put("baiduTotalPagesProcessed", baiduTotalPagesProcessed)
        put("geminiFallbackPagesProcessed", geminiFallbackPagesProcessed)
        put("state", state.name)
        put("lastErrorCode", AiSecretRedactor.redact(lastErrorCode).take(64))
        put("lastErrorMessage", AiSecretRedactor.redact(lastErrorMessage).take(260))
        put("lastUpdatedAtMs", lastUpdatedAtMs)
        put("nextMonthlyResetAtMs", nextMonthlyResetAtMs)
        put("quotaExhaustedConfirmedAtMs", quotaExhaustedConfirmedAtMs)
        put("uncertainOutcomeCount", uncertainOutcomeCount)
        put("activeRoutingMode", activeRoutingMode)
    }.toString()

    companion object {
        private val BEIJING_TZ: TimeZone = TimeZone.getTimeZone("Asia/Shanghai")

        fun currentBeijingMonthKey(nowMs: Long = System.currentTimeMillis()): String {
            val cal = Calendar.getInstance(BEIJING_TZ, Locale.US).apply { timeInMillis = nowMs }
            val year = cal.get(Calendar.YEAR)
            val month = cal.get(Calendar.MONTH) + 1
            return String.format(Locale.US, "%04d-%02d", year, month)
        }

        fun computeNextBeijingMonthResetMs(nowMs: Long = System.currentTimeMillis()): Long {
            val cal = Calendar.getInstance(BEIJING_TZ, Locale.US).apply {
                timeInMillis = nowMs
                set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                add(Calendar.MONTH, 1)
            }
            return cal.timeInMillis
        }

        fun fromJson(raw: String?): BaiduQuotaSnapshot? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                val parsedState = runCatching {
                    BaiduQuotaState.valueOf(obj.optString("state", BaiduQuotaState.AVAILABLE.name))
                }.getOrDefault(BaiduQuotaState.AVAILABLE)
                BaiduQuotaSnapshot(
                    billingCycleKeyUtc8 = obj.optString("billingCycleKeyUtc8", currentBeijingMonthKey()),
                    monthlyQuotaLimitPages = if (obj.has("monthlyQuotaLimitPages") && !obj.isNull("monthlyQuotaLimitPages")) {
                        obj.optInt("monthlyQuotaLimitPages").takeIf { it > 0 }
                    } else null,
                    apiReportedRemainingPages = if (obj.has("apiReportedRemainingPages") && !obj.isNull("apiReportedRemainingPages")) {
                        obj.optInt("apiReportedRemainingPages").coerceAtLeast(0)
                    } else null,
                    baiduPagesProcessedThisMonth = obj.optInt("baiduPagesProcessedThisMonth", 0).coerceAtLeast(0),
                    baiduTotalPagesProcessed = obj.optLong("baiduTotalPagesProcessed", 0L).coerceAtLeast(0L),
                    geminiFallbackPagesProcessed = obj.optLong("geminiFallbackPagesProcessed", 0L).coerceAtLeast(0L),
                    state = parsedState,
                    lastErrorCode = obj.optString("lastErrorCode", ""),
                    lastErrorMessage = obj.optString("lastErrorMessage", ""),
                    lastUpdatedAtMs = obj.optLong("lastUpdatedAtMs", 0L).coerceAtLeast(0L),
                    nextMonthlyResetAtMs = obj.optLong("nextMonthlyResetAtMs", computeNextBeijingMonthResetMs()),
                    quotaExhaustedConfirmedAtMs = obj.optLong("quotaExhaustedConfirmedAtMs", 0L).coerceAtLeast(0L),
                    uncertainOutcomeCount = obj.optInt("uncertainOutcomeCount", 0).coerceAtLeast(0),
                    activeRoutingMode = obj.optString("activeRoutingMode", "BAIDU_PRIMARY")
                )
            }.getOrNull()
        }
    }
}

/**
 * Deterministic parser converting raw Baidu Unlimited-OCR 2 (`<PAGE>` delimited Markdown/HTML/LaTeX
 * + optional inline 0..1000 bbox tags) or Gemini Vision plain text into [UnifiedOcrPageResult]
 * WITHOUT rewriting, rephrasing, or altering medical/scientific terminology.
 */
object UnifiedOcrParser {

    // Official Unlimited-OCR-2 multi-page delimiter token: <PAGE>
    private val PAGE_DELIMITER_REGEX = Regex("""<PAGE>""", RegexOption.IGNORE_CASE)

    // Optional layout coordinate marker emitted by Unlimited-OCR-2 layout blocks: [[x1, y1, x2, y2]]
    private val INLINE_BBOX_REGEX = Regex("""\[\[(\d{1,4})\s*,\s*(\d{1,4})\s*,\s*(\d{1,4})\s*,\s*(\d{1,4})]]""")

    private val HEADING_REGEX = Regex("""^\s{0,3}#{1,6}\s+.+$""")
    private val LIST_ITEM_REGEX = Regex("""^\s*(?:[-*•]|(?:\d+[.)]))\s+.+$""")
    private val EQUATION_BLOCK_REGEX = Regex("""(?:\$\$[\s\S]*?\$\$|\\\[[\s\S]*?\\]|\\begin\{(?:equation|align|gather|matrix|cases))""")
    private val TABLE_HTML_REGEX = Regex("""<table[\s\S]*?</table>""", RegexOption.IGNORE_CASE)
    private val DIAGRAM_MARKER_REGEX = Regex("""(?:📊|\[DIAGRAM_DETECTED]|!\[[^]]*]\([^)]*\))""", RegexOption.IGNORE_CASE)
    private val ARABIC_CHAR_REGEX = Regex("""[\u0600-\u06FF\u0750-\u077F\u08A0-\u08FF]""")
    private val LATIN_CHAR_REGEX = Regex("""[A-Za-z]""")

    /**
     * Splits a multi-page Baidu Unlimited-OCR 2 output into ordered page texts mapped 1:1
     * to [requestedPageNumbers].
     */
    fun splitBaiduMultiPageContent(
        rawOutput: String,
        requestedPageNumbers: List<Int>
    ): Map<Int, String> {
        if (requestedPageNumbers.isEmpty()) return emptyMap()
        val trimmed = rawOutput.trim()
        if (trimmed.isEmpty()) return emptyMap()
        if (requestedPageNumbers.size == 1) {
            val cleanedSingle = trimmed.replace(PAGE_DELIMITER_REGEX, "").trim()
            return if (cleanedSingle.isNotEmpty()) mapOf(requestedPageNumbers.first() to cleanedSingle) else emptyMap()
        }

        val rawParts = PAGE_DELIMITER_REGEX.split(trimmed)
            .map { it.trim() }
            .let { parts ->
                // Leading <PAGE> creates an initial empty split element — drop only leading/trailing empty delimiters
                val dropLeading = if (parts.size > requestedPageNumbers.size && parts.first().isEmpty()) {
                    parts.drop(1)
                } else parts
                if (dropLeading.size > requestedPageNumbers.size && dropLeading.last().isEmpty()) {
                    dropLeading.dropLast(1)
                } else dropLeading
            }

        if (rawParts.size == requestedPageNumbers.size) {
            return requestedPageNumbers.zip(rawParts).toMap()
        }

        // If the model emitted fewer or slightly more <PAGE> splits than requested, map as cleanly as possible
        val mapped = linkedMapOf<Int, String>()
        if (rawParts.size > requestedPageNumbers.size) {
            for (i in 0 until requestedPageNumbers.size - 1) {
                mapped[requestedPageNumbers[i]] = rawParts[i]
            }
            val mergedTail = rawParts.drop(requestedPageNumbers.size - 1).filter { it.isNotBlank() }.joinToString("\n\n")
            mapped[requestedPageNumbers.last()] = mergedTail
        } else if (rawParts.size == 1 && requestedPageNumbers.size > 1) {
            // No <PAGE> delimiters returned at all — avoid misassigning multi-page text silently to wrong pages
            return emptyMap()
        } else {
            rawParts.forEachIndexed { idx, text ->
                if (idx < requestedPageNumbers.size && text.isNotBlank()) {
                    mapped[requestedPageNumbers[idx]] = text
                }
            }
        }
        return mapped
    }

    /**
     * Converts raw page OCR text from either Baidu or Gemini into a structured [UnifiedOcrPageResult]
     * preserving verbatim medical/scientific terms, tables, formulas, and reading order.
     */
    fun buildUnifiedPageResult(
        pageNumber: Int,
        rawText: String,
        source: OcrEngineSource,
        modelUsed: String,
        hasDiagramHint: Boolean = false,
        usedCache: Boolean = false
    ): UnifiedOcrPageResult {
        val normalizedRaw = rawText
            .replace("\r\n", "\n")
            .replace(PAGE_DELIMITER_REGEX, "")
            .trim()

        val elements = mutableListOf<UnifiedOcrElement>()
        val cleanTextBlocks = mutableListOf<String>()
        val detectedLang = detectLanguageTag(normalizedRaw)
        var orderIdx = 0
        var hasDiagram = hasDiagramHint || DIAGRAM_MARKER_REGEX.containsMatchIn(normalizedRaw)

        // Split on blank-line boundaries while keeping Markdown tables & display LaTeX blocks intact
        val rawBlocks = splitPreservingStructuredBlocks(normalizedRaw)
        for (block in rawBlocks) {
            val trimmedBlock = block.trim()
            if (trimmedBlock.isEmpty()) continue

            val bboxMatch = INLINE_BBOX_REGEX.find(trimmedBlock)
            val bbox = bboxMatch?.let { m ->
                val x1 = (m.groupValues[1].toFloatOrNull() ?: 0f) / 1000f
                val y1 = (m.groupValues[2].toFloatOrNull() ?: 0f) / 1000f
                val x2 = (m.groupValues[3].toFloatOrNull() ?: 0f) / 1000f
                val y2 = (m.groupValues[4].toFloatOrNull() ?: 0f) / 1000f
                OcrNormalizedBBox(
                    left = x1.coerceIn(0f, 1f),
                    top = y1.coerceIn(0f, 1f),
                    right = x2.coerceIn(0f, 1f),
                    bottom = y2.coerceIn(0f, 1f)
                ).takeIf { it.isValid() }
            }
            val contentWithoutBboxTag = trimmedBlock.replace(INLINE_BBOX_REGEX, "").trim()
            if (contentWithoutBboxTag.isEmpty()) continue

            val elementType = classifyElementType(contentWithoutBboxTag)
            if (elementType == OcrElementType.DIAGRAM) hasDiagram = true

            elements += UnifiedOcrElement(
                orderIndex = orderIdx++,
                type = elementType,
                content = contentWithoutBboxTag,
                bbox = bbox,
                languageTag = detectLanguageTag(contentWithoutBboxTag)
            )
            cleanTextBlocks += contentWithoutBboxTag
        }

        val finalText = cleanTextBlocks.joinToString("\n\n").trim()
        val warnings = mutableListOf<String>()
        var confidence = 90

        if (finalText.isBlank()) {
            warnings += "Empty OCR output"
            confidence = 0
        } else {
            if (hasRepetitionLoopAnomaly(finalText)) {
                warnings += "Detected repetition loop anomaly (common on unsupported dense RTL/Arabic layout)"
                confidence = minOf(confidence, 35)
            }
            if (source == OcrEngineSource.BAIDU_UNLIMITED_OCR_2 &&
                detectedLang == "ar" &&
                finalText.count { it == '\uFFFD' } >= 3
            ) {
                warnings += "Arabic glyph corruption detected in Baidu output; Gemini re-OCR recommended"
                confidence = minOf(confidence, 42)
            }
            if (finalText.length < 18 && !hasDiagram) {
                warnings += "Very short extracted text (<18 chars)"
                confidence = minOf(confidence, 55)
            }
        }

        val status = when {
            finalText.isBlank() -> OcrProcessingStatus.FAILED
            confidence < 55 -> OcrProcessingStatus.COMPLETED_LOW_QUALITY
            else -> OcrProcessingStatus.COMPLETED
        }

        return UnifiedOcrPageResult(
            pageNumber = pageNumber,
            extractedText = finalText,
            elements = elements,
            source = source,
            modelUsed = modelUsed,
            status = status,
            confidenceScore = confidence,
            hasDiagram = hasDiagram,
            detectedLanguage = detectedLang,
            qualityWarnings = warnings,
            usedCache = usedCache
        )
    }

    /**
     * Detects degenerate generative repetition loops (e.g. a token/phrase repeated 8+ times in a row),
     * which official community evaluations noted can occur on Baidu Unlimited-OCR 2 with dense RTL Arabic.
     */
    fun hasRepetitionLoopAnomaly(text: String): Boolean {
        val tokens = text.split(Regex("\\s+")).filter { it.length >= 2 }
        if (tokens.size < 16) return false
        var consecutive = 1
        for (i in 1 until tokens.size) {
            if (tokens[i].equals(tokens[i - 1], ignoreCase = true)) {
                consecutive++
                if (consecutive >= 8) return true
            } else {
                consecutive = 1
            }
        }
        // Check 3-gram phrase repetition dominating the page
        if (tokens.size >= 36) {
            val trigramCounts = HashMap<String, Int>()
            for (i in 0..tokens.size - 3) {
                val tri = "${tokens[i]} ${tokens[i + 1]} ${tokens[i + 2]}".lowercase(Locale.ROOT)
                val next = (trigramCounts[tri] ?: 0) + 1
                if (next >= 10) return true
                trigramCounts[tri] = next
            }
        }
        return false
    }

    fun detectLanguageTag(text: String): String? {
        val arCount = ARABIC_CHAR_REGEX.findAll(text).count()
        val latinCount = LATIN_CHAR_REGEX.findAll(text).count()
        return when {
            arCount == 0 && latinCount == 0 -> null
            arCount > 0 && latinCount > 0 -> {
                val total = (arCount + latinCount).toFloat()
                when {
                    arCount / total >= 0.78f -> "ar"
                    latinCount / total >= 0.78f -> "en"
                    else -> "ar-en"
                }
            }
            arCount > 0 -> "ar"
            else -> "en"
        }
    }

    private fun splitPreservingStructuredBlocks(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val blocks = mutableListOf<String>()
        val current = StringBuilder()
        var inMathBlock = false
        var inHtmlTable = false

        fun flush() {
            val s = current.toString().trim()
            if (s.isNotEmpty()) blocks += s
            current.setLength(0)
        }

        val lines = text.lines()
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.contains("<table", ignoreCase = true)) inHtmlTable = true
            if (trimmed.startsWith("$$") && !trimmed.drop(2).contains("$$")) {
                inMathBlock = !inMathBlock
            }

            val withoutBbox = trimmed.replace(INLINE_BBOX_REGEX, "").trim()
            val isHeadingLine = !inMathBlock && !inHtmlTable && HEADING_REGEX.matches(withoutBbox)

            if (trimmed.isEmpty() && !inMathBlock && !inHtmlTable) {
                flush()
            } else if (isHeadingLine) {
                flush()
                current.append(line)
                flush()
            } else {
                if (current.isNotEmpty()) current.append('\n')
                current.append(line)
            }

            if (trimmed.contains("</table>", ignoreCase = true)) {
                inHtmlTable = false
                flush()
            }
        }
        flush()
        return blocks
    }

    private fun classifyElementType(block: String): OcrElementType {
        val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return OcrElementType.OTHER

        if (DIAGRAM_MARKER_REGEX.containsMatchIn(block)) return OcrElementType.DIAGRAM
        if (TABLE_HTML_REGEX.containsMatchIn(block) || isMarkdownTable(lines)) return OcrElementType.TABLE
        if (EQUATION_BLOCK_REGEX.containsMatchIn(block)) return OcrElementType.EQUATION
        if (lines.size == 1 && HEADING_REGEX.matches(lines.first())) return OcrElementType.HEADING
        if (lines.all { LIST_ITEM_REGEX.matches(it) }) return OcrElementType.LIST_ITEM
        return OcrElementType.PARAGRAPH
    }

    private fun isMarkdownTable(lines: List<String>): Boolean {
        if (lines.size < 2) return false
        val pipeLines = lines.count { it.contains('|') }
        val hasSeparator = lines.any { it.matches(Regex("""^\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)+\|?$""")) }
        return pipeLines >= 2 && hasSeparator
    }

    fun encodeElementsJson(elements: List<UnifiedOcrElement>): String = JSONArray().apply {
        elements.forEach { el ->
            put(
                JSONObject().apply {
                    put("orderIndex", el.orderIndex)
                    put("type", el.type.name)
                    put("content", el.content)
                    el.languageTag?.let { put("languageTag", it) }
                    el.bbox?.let { box ->
                        put("bbox", JSONArray().apply {
                            put(box.left.toDouble())
                            put(box.top.toDouble())
                            put(box.right.toDouble())
                            put(box.bottom.toDouble())
                        })
                    }
                }
            )
        }
    }.toString()
}
