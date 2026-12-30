package com.example.domain.ai

import com.example.data.ai.AiSecretRedactor
import com.example.data.ai.RestUsage
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * Exhaustive classification of why a Gemini API response produced no usable visible text.
 * Never collapses distinct failure causes (safety block, thought-only token exhaustion,
 * empty candidates, blank-content stop, interrupted stream, malformed JSON) into a generic error.
 */
enum class GeminiEmptyResponseCause(
    val isDeterministicContentBlock: Boolean,
    val isTransientRetryable: Boolean
) {
    NONE(isDeterministicContentBlock = false, isTransientRetryable = false),
    PROMPT_SAFETY_BLOCKED(isDeterministicContentBlock = true, isTransientRetryable = false),
    CANDIDATE_SAFETY_BLOCKED(isDeterministicContentBlock = true, isTransientRetryable = false),
    RECITATION_BLOCKED(isDeterministicContentBlock = true, isTransientRetryable = false),
    THOUGHT_ONLY_MAX_TOKENS(isDeterministicContentBlock = false, isTransientRetryable = true),
    THOUGHT_ONLY_STOP(isDeterministicContentBlock = false, isTransientRetryable = true),
    MAX_TOKENS_EMPTY(isDeterministicContentBlock = false, isTransientRetryable = true),
    EMPTY_CANDIDATES(isDeterministicContentBlock = false, isTransientRetryable = true),
    NO_CONTENT_OR_PARTS(isDeterministicContentBlock = false, isTransientRetryable = true),
    NON_TEXT_PARTS_ONLY(isDeterministicContentBlock = false, isTransientRetryable = false),
    EMPTY_STREAM(isDeterministicContentBlock = false, isTransientRetryable = true),
    INTERRUPTED_STREAM(isDeterministicContentBlock = false, isTransientRetryable = true),
    MALFORMED_JSON(isDeterministicContentBlock = false, isTransientRetryable = false)
}

/**
 * Complete redacted diagnostic snapshot of a Gemini unary or streaming response.
 * Never stores API keys, Authorization headers, or raw user prompt/document content.
 */
data class GeminiResponseInspection(
    val modelId: String,
    val apiVersion: String,
    val httpStatus: Int,
    val candidateCount: Int,
    val finishReason: String,
    val promptBlockReason: String,
    val blockedSafetyCategories: List<String>,
    val visibleText: String,
    val thoughtPartCount: Int,
    val nonTextPartCount: Int,
    val hasContentObject: Boolean,
    val isStreaming: Boolean,
    val streamEventCount: Int = 0,
    val retryCount: Int = 0,
    val fallbackModelId: String = "",
    val cause: GeminiEmptyResponseCause,
    val usage: RestUsage? = null
) {
    val hasUsableText: Boolean get() = visibleText.isNotBlank() && cause == GeminiEmptyResponseCause.NONE

    val shouldRetrySameModelWithAdjustedBudget: Boolean
        get() = cause == GeminiEmptyResponseCause.THOUGHT_ONLY_MAX_TOKENS ||
            cause == GeminiEmptyResponseCause.MAX_TOKENS_EMPTY

    val isTransientSameModelRetryable: Boolean
        get() = cause == GeminiEmptyResponseCause.EMPTY_CANDIDATES ||
            cause == GeminiEmptyResponseCause.EMPTY_STREAM ||
            (cause == GeminiEmptyResponseCause.NO_CONTENT_OR_PARTS && !finishReason.equals("STOP", ignoreCase = true))

    val shouldTryFallbackModel: Boolean
        get() = cause != GeminiEmptyResponseCause.NONE && cause != GeminiEmptyResponseCause.MALFORMED_JSON

    /**
     * Concise, secret-redacted diagnostic summary for logs, Token Diagnostics UI, and exceptions.
     */
    fun formatDiagnosticSummary(): String {
        val parts = mutableListOf<String>()
        parts += "cause=${cause.name}"
        parts += "model=$modelId"
        if (apiVersion.isNotBlank()) parts += "api=$apiVersion"
        if (httpStatus > 0) parts += "http=$httpStatus"
        if (finishReason.isNotBlank()) parts += "finish=$finishReason"
        if (promptBlockReason.isNotBlank()) parts += "block=$promptBlockReason"
        if (blockedSafetyCategories.isNotEmpty()) {
            parts += "safety=${blockedSafetyCategories.joinToString(",")}"
        }
        parts += "candidates=$candidateCount"
        if (thoughtPartCount > 0) parts += "thoughtParts=$thoughtPartCount"
        if (nonTextPartCount > 0) parts += "nonTextParts=$nonTextPartCount"
        parts += "stream=$isStreaming"
        if (isStreaming) parts += "events=$streamEventCount"
        if (retryCount > 0) parts += "retries=$retryCount"
        if (fallbackModelId.isNotBlank()) parts += "fallback=$fallbackModelId"
        usage?.takeIf { it.usageMetadataAvailable }?.let { u ->
            parts += "tokens(in=${u.promptTokens},out=${u.outputTokens},think=${u.thoughtsTokens})"
        }
        return AiSecretRedactor.redact("Gemini empty response [${parts.joinToString(" | ")}]")
    }

    /**
     * Actionable Arabic/English explanation revealing the real failure cause instead of a generic empty error.
     */
    fun userFriendlyMessage(isAr: Boolean): String = when (cause) {
        GeminiEmptyResponseCause.PROMPT_SAFETY_BLOCKED,
        GeminiEmptyResponseCause.CANDIDATE_SAFETY_BLOCKED -> if (isAr) {
            val reasonTag = promptBlockReason.ifBlank { finishReason }.ifBlank { "SAFETY" }
            "حجب فلتر الأمان في Gemini هذه الصفحة/الصورة مؤقتاً ($reasonTag — شائع في صور الأنسجة أو الشرائح الطبية). جرّب نموذجاً آخر أو أعد المحاولة."
        } else {
            val reasonTag = promptBlockReason.ifBlank { finishReason }.ifBlank { "SAFETY" }
            "Gemini safety filters blocked this page/content ($reasonTag — common on medical/histology images). Try an alternate model."
        }
        GeminiEmptyResponseCause.RECITATION_BLOCKED -> if (isAr) {
            "أوقف Gemini الاستجابة بسبب قيد الاقتباس الحرفي (RECITATION). جرّب إعادة الصياغة أو استخدام نموذج آخر."
        } else {
            "${com.example.core.uiLabel("Gemini stopped output due to a copyright/recitation filter (RECITATION). Try rephrasing or another model")}."
        }
        GeminiEmptyResponseCause.THOUGHT_ONLY_MAX_TOKENS,
        GeminiEmptyResponseCause.THOUGHT_ONLY_STOP -> if (isAr) {
            "استهلك النموذج ($modelId) كامل حد التوكنات في التفكير الداخلي دون إنتاج نص ظاهر ($finishReason). أعد المحاولة أو بدّل إلى نموذج أسرع."
        } else {
            "${com.example.core.uiLabel("Model")} $modelId ${com.example.core.uiLabel("spent its output token budget on internal reasoning without emitting visible text")} ($finishReason). ${com.example.core.uiLabel("Retry or switch to a faster model")}."
        }
        GeminiEmptyResponseCause.MAX_TOKENS_EMPTY -> if (isAr) {
            "وصل النموذج ($modelId) إلى الحد الأقصى للتوكنات (MAX_TOKENS) قبل إخراج النص. أعد المحاولة مع تقليل حجم الجزء المطلوب."
        } else {
            "${com.example.core.uiLabel("Model")} $modelId ${com.example.core.uiLabel("hit MAX_TOKENS before producing visible output. Retry with a smaller input chunk")}."
        }
        GeminiEmptyResponseCause.INTERRUPTED_STREAM -> if (isAr) {
            "انقطع بث استجابة Gemini قبل وصول النص. تحقق من الاتصال وأعد المحاولة."
        } else {
            "${com.example.core.uiLabel("Gemini response stream was interrupted before visible text arrived. Check your connection and retry")}."
        }
        GeminiEmptyResponseCause.EMPTY_STREAM,
        GeminiEmptyResponseCause.EMPTY_CANDIDATES,
        GeminiEmptyResponseCause.NO_CONTENT_OR_PARTS,
        GeminiEmptyResponseCause.NON_TEXT_PARTS_ONLY -> if (isAr) {
            "أعاد خادم Gemini استجابة بدون نص ظاهر من $modelId (${cause.name}${if (finishReason.isNotBlank()) " / $finishReason" else ""}). يرجى المحاولة مجدداً أو اختيار نموذج آخر."
        } else {
            "Gemini server returned no visible text from $modelId (${cause.name}${if (finishReason.isNotBlank()) " / $finishReason" else ""}). Retry or switch models."
        }
        GeminiEmptyResponseCause.MALFORMED_JSON -> if (isAr) {
            "أعاد خادم Gemini استجابة JSON غير صالحة من $modelId. يرجى إعادة المحاولة."
        } else {
            "${com.example.core.uiLabel("Gemini returned a malformed JSON payload from")} $modelId. ${com.example.core.uiLabel("Please retry")}."
        }
        GeminiEmptyResponseCause.NONE -> ""
    }
}

/**
 * Typed exception raised whenever Gemini returns an empty/unusable response, preserving full
 * redacted diagnostic metadata and usage counts for callers, logs, and recovery policies.
 */
class GeminiEmptyResponseException(
    val inspection: GeminiResponseInspection,
    cause: Throwable? = null
) : IOException(inspection.formatDiagnosticSummary(), cause)

/**
 * Inspects full Gemini unary & streaming responses to diagnose empty responses accurately,
 * extract safety/block reasons, detect thought-only outputs, and build academic safety settings.
 */
object GeminiResponseInspector {

    private val API_VERSION_REGEX = Regex("""/(v\d+(?:beta\d*|alpha\d*)?)/""", RegexOption.IGNORE_CASE)

    private val SAFETY_BLOCK_REASONS = setOf(
        "SAFETY",
        "IMAGE_SAFETY",
        "PROHIBITED_CONTENT",
        "SPII",
        "BLOCKLIST",
        "IMAGE_PROHIBITED_CONTENT",
        "SEXUALLY_EXPLICIT",
        "DANGEROUS_CONTENT"
    )

    fun extractApiVersionFromUrl(url: String): String {
        val match = API_VERSION_REGEX.find(url) ?: return "unknown"
        return match.groupValues.getOrNull(1).orEmpty().ifBlank { "unknown" }
    }

    /**
     * Standard `BLOCK_ONLY_HIGH` safety thresholds across the four Gemini harm categories.
     * Prevents false-positive safety blocks on legitimate academic medical, anatomy, pathology,
     * chemistry, and histology slides while maintaining high-severity safety protection.
     */
    fun buildAcademicSafetySettings(): JSONArray = JSONArray().apply {
        listOf(
            "HARM_CATEGORY_HARASSMENT",
            "HARM_CATEGORY_HATE_SPEECH",
            "HARM_CATEGORY_SEXUALLY_EXPLICIT",
            "HARM_CATEGORY_DANGEROUS_CONTENT"
        ).forEach { category ->
            put(
                JSONObject()
                    .put("category", category)
                    .put("threshold", "BLOCK_ONLY_HIGH")
            )
        }
    }

    fun isSafetySettingsRejection(errorMessage: String): Boolean {
        val lower = errorMessage.lowercase()
        return lower.contains("safetysettings") ||
            lower.contains("safety_settings") ||
            lower.contains("harm_category") ||
            lower.contains("block_only_high")
    }

    fun extractPromptBlockReason(root: JSONObject): String {
        val pf = root.optJSONObject("promptFeedback") ?: return ""
        return pf.optString("blockReason", "").trim()
    }

    fun extractBlockedSafetyCategories(root: JSONObject): List<String> {
        val blocked = linkedSetOf<String>()
        fun collectFromRatings(ratings: JSONArray?) {
            if (ratings == null) return
            for (i in 0 until ratings.length()) {
                val item = ratings.optJSONObject(i) ?: continue
                val isBlocked = item.optBoolean("blocked", false)
                val prob = item.optString("probability", "").uppercase()
                if (isBlocked || prob == "HIGH" || prob == "MEDIUM") {
                    val cat = item.optString("category", "").removePrefix("HARM_CATEGORY_").trim()
                    if (cat.isNotEmpty()) blocked.add(if (isBlocked) "$cat:BLOCKED" else "$cat:$prob")
                }
            }
        }
        collectFromRatings(root.optJSONObject("promptFeedback")?.optJSONArray("safetyRatings"))
        val candidates = root.optJSONArray("candidates")
        if (candidates != null && candidates.length() > 0) {
            collectFromRatings(candidates.optJSONObject(0)?.optJSONArray("safetyRatings"))
        }
        return blocked.toList()
    }

    /**
     * Fully inspects a unary Gemini `generateContent` JSON response object.
     */
    fun inspectUnaryResponse(
        root: JSONObject,
        modelId: String,
        apiVersion: String,
        httpStatus: Int,
        retryCount: Int = 0,
        fallbackModelId: String = "",
        usage: RestUsage? = null
    ): GeminiResponseInspection {
        val promptBlockReason = extractPromptBlockReason(root)
        val blockedCategories = extractBlockedSafetyCategories(root)
        val candidates = root.optJSONArray("candidates")
        val candidateCount = candidates?.length() ?: 0
        val firstCandidate = if (candidateCount > 0) candidates?.optJSONObject(0) else null
        val finishReason = firstCandidate?.optString("finishReason", "")?.trim().orEmpty()
        val contentObj = firstCandidate?.optJSONObject("content")
        val parts = contentObj?.optJSONArray("parts")

        val visibleBuilder = StringBuilder()
        var thoughtParts = 0
        var nonTextParts = 0

        if (parts != null) {
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (part.optBoolean("thought", false)) {
                    thoughtParts++
                    continue
                }
                val txt = part.optString("text", "")
                if (txt.isNotEmpty()) {
                    visibleBuilder.append(txt)
                } else if (part.has("inlineData") || part.has("functionCall") || part.has("executableCode")) {
                    nonTextParts++
                }
            }
        }

        val visibleText = visibleBuilder.toString()
        val cause = classifyCause(
            visibleText = visibleText,
            candidateCount = candidateCount,
            finishReason = finishReason,
            promptBlockReason = promptBlockReason,
            thoughtPartCount = thoughtParts,
            nonTextPartCount = nonTextParts,
            isStreaming = false,
            wasInterrupted = false
        )

        return GeminiResponseInspection(
            modelId = modelId,
            apiVersion = apiVersion,
            httpStatus = httpStatus,
            candidateCount = candidateCount,
            finishReason = finishReason,
            promptBlockReason = promptBlockReason,
            blockedSafetyCategories = blockedCategories,
            visibleText = visibleText,
            thoughtPartCount = thoughtParts,
            nonTextPartCount = nonTextParts,
            hasContentObject = contentObj != null,
            isStreaming = false,
            streamEventCount = 0,
            retryCount = retryCount,
            fallbackModelId = fallbackModelId,
            cause = cause,
            usage = usage
        )
    }

    /**
     * Classifies an SSE streaming attempt that ended with zero visible text.
     */
    fun inspectEmptyStreamCompletion(
        modelId: String,
        apiVersion: String,
        httpStatus: Int,
        maxCandidateCount: Int,
        finishReason: String,
        promptBlockReason: String,
        blockedSafetyCategories: List<String>,
        thoughtPartCount: Int,
        nonTextPartCount: Int,
        hasContentObject: Boolean,
        streamEventCount: Int,
        wasInterrupted: Boolean,
        retryCount: Int = 0,
        fallbackModelId: String = "",
        usage: RestUsage? = null
    ): GeminiResponseInspection {
        val cause = classifyCause(
            visibleText = "",
            candidateCount = maxCandidateCount,
            finishReason = finishReason,
            promptBlockReason = promptBlockReason,
            thoughtPartCount = thoughtPartCount,
            nonTextPartCount = nonTextPartCount,
            isStreaming = true,
            wasInterrupted = wasInterrupted
        )
        return GeminiResponseInspection(
            modelId = modelId,
            apiVersion = apiVersion,
            httpStatus = httpStatus,
            candidateCount = maxCandidateCount,
            finishReason = finishReason,
            promptBlockReason = promptBlockReason,
            blockedSafetyCategories = blockedSafetyCategories,
            visibleText = "",
            thoughtPartCount = thoughtPartCount,
            nonTextPartCount = nonTextPartCount,
            hasContentObject = hasContentObject,
            isStreaming = true,
            streamEventCount = streamEventCount,
            retryCount = retryCount,
            fallbackModelId = fallbackModelId,
            cause = cause,
            usage = usage
        )
    }

    internal fun classifyCause(
        visibleText: String,
        candidateCount: Int,
        finishReason: String,
        promptBlockReason: String,
        thoughtPartCount: Int,
        nonTextPartCount: Int,
        isStreaming: Boolean,
        wasInterrupted: Boolean
    ): GeminiEmptyResponseCause {
        if (visibleText.isNotBlank()) return GeminiEmptyResponseCause.NONE

        val blockUpper = promptBlockReason.trim().uppercase()
        val finishUpper = finishReason.trim().uppercase()

        if (blockUpper.isNotEmpty() && blockUpper != "BLOCK_REASON_UNSPECIFIED") {
            return GeminiEmptyResponseCause.PROMPT_SAFETY_BLOCKED
        }
        if (finishUpper in SAFETY_BLOCK_REASONS ||
            finishUpper.contains("SAFETY") ||
            finishUpper.contains("PROHIBITED") ||
            finishUpper.contains("BLOCKLIST")
        ) {
            return GeminiEmptyResponseCause.CANDIDATE_SAFETY_BLOCKED
        }
        if (finishUpper == "RECITATION") {
            return GeminiEmptyResponseCause.RECITATION_BLOCKED
        }
        if (wasInterrupted) {
            return GeminiEmptyResponseCause.INTERRUPTED_STREAM
        }
        if (thoughtPartCount > 0) {
            return if (finishUpper == "MAX_TOKENS") {
                GeminiEmptyResponseCause.THOUGHT_ONLY_MAX_TOKENS
            } else {
                GeminiEmptyResponseCause.THOUGHT_ONLY_STOP
            }
        }
        if (finishUpper == "MAX_TOKENS") {
            return GeminiEmptyResponseCause.MAX_TOKENS_EMPTY
        }
        if (isStreaming && candidateCount == 0) {
            return GeminiEmptyResponseCause.EMPTY_STREAM
        }
        if (candidateCount == 0) {
            return GeminiEmptyResponseCause.EMPTY_CANDIDATES
        }
        if (nonTextPartCount > 0) {
            return GeminiEmptyResponseCause.NON_TEXT_PARTS_ONLY
        }
        return if (isStreaming && finishUpper.isEmpty()) {
            GeminiEmptyResponseCause.EMPTY_STREAM
        } else {
            GeminiEmptyResponseCause.NO_CONTENT_OR_PARTS
        }
    }
}
