package com.example.domain.ai

import com.example.data.ai.GeminiModelOption
import java.security.MessageDigest
import java.util.UUID

/**
 * Semantic AI task profiles used to route model selection, thinking budgets,
 * and token ledger stage classification without sacrificing deep reasoning quality.
 */
enum class AiTaskProfile(val stageName: String) {
    VISION_OCR("OCR"),
    OCR_ESCALATION("OCR_ESCALATION"),
    KM_BATCH_INDEXING("KNOWLEDGE_MAP"),
    KM_DENSE_BATCH("KNOWLEDGE_MAP_DENSE"),
    KM_CROSS_LINKING("CROSS_LINKING"),
    KNOWLEDGE_MAP_BATCH("KNOWLEDGE_MAP_BATCH"),
    KNOWLEDGE_MAP_SYNTHESIS("KNOWLEDGE_MAP_SYNTHESIS"),
    STRUCTURED_JSON("STRUCTURED_JSON"),
    STREAM_CONTINUATION("STREAM_CONTINUATION"),
    DEEP_TEACHING("DEEP_TEACHING"),
    PAGE_EXPLANATION("PAGE_EXPLANATION"),
    TUTOR_CHAT("TUTOR"),
    STUDY_MODE("STUDY_MODE"),
    GENERAL("GENERAL");

    companion object {
        fun inferFromTaskLabel(taskLabel: String): AiTaskProfile {
            val lower = taskLabel.lowercase()
            return when {
                lower.contains("ocr_escalat") -> OCR_ESCALATION
                lower.contains("ocr") -> VISION_OCR
                lower.contains("knowledgemapsynthesis") || lower.contains("crosslink") -> KNOWLEDGE_MAP_SYNTHESIS
                lower.contains("knowledgemapbatch") && lower.contains("dense") -> KM_DENSE_BATCH
                lower.contains("knowledgemap") -> KNOWLEDGE_MAP_BATCH
                lower.contains("deeptopicteach") || lower.contains("gapfill") -> DEEP_TEACHING
                lower.contains("completepageexplain") -> PAGE_EXPLANATION
                lower.contains("tutor") || lower.contains("chat") -> TUTOR_CHAT
                lower.contains("studymode") || lower.contains("quiz") || lower.contains("exam") ||
                    lower.contains("flashcard") || lower.contains("knowledgebase") -> STUDY_MODE
                else -> GENERAL
            }
        }
    }
}

/**
 * Resolved model-compatible thinking configuration.
 * - `thinkingBudget == 0`: explicitly disables hidden chain-of-thought tokens on models that support budget 0.
 * - `thinkingBudget > 0`: caps hidden thinking tokens to a safe bounded ceiling.
 * - `thinkingBudget == null`: leaves thinking unrestricted (model default) for deep academic reasoning tasks.
 */
data class ResolvedThinkingConfig(
    val thinkingBudget: Int?,
    val label: String,
    val supportsThinkingConfig: Boolean
)

/**
 * Resolves safe, model-compatible thinking settings per task profile so high-volume extraction
 * stages (OCR, structured batch indexing) do not burn thousands of hidden thinking tokens while
 * university-level Deep Topic Teaching and complex STEM/medical synthesis retain full reasoning power.
 */
object GeminiThinkingConfigResolver {

    private const val THINKING_REJECTION_TTL_MS = 15L * 60_000L

    private val rejectedThinkingBudgetUntilMs: java.util.concurrent.ConcurrentHashMap<String, Long> =
        java.util.concurrent.ConcurrentHashMap()

    fun markModelRejectedThinkingBudget(modelId: String, nowMs: Long = System.currentTimeMillis()) {
        val norm = modelId.trim().lowercase()
        if (norm.isNotEmpty()) {
            rejectedThinkingBudgetUntilMs[norm] = nowMs + THINKING_REJECTION_TTL_MS
        }
    }

    internal fun clearRejectedThinkingCache() {
        rejectedThinkingBudgetUntilMs.clear()
    }

    /**
     * Returns true ONLY when Google's HTTP 400 error specifically rejects `thinkingConfig` / `thinkingBudget` / `thinkingLevel`.
     * Prevents false-positive retries on unrelated HTTP 400 errors (such as malformed media or invalid contents).
     */
    fun isThinkingConfigRejection(errorMessage: String): Boolean {
        val lower = errorMessage.lowercase()
        return lower.contains("thinkingconfig") ||
            lower.contains("thinking_config") ||
            lower.contains("thinkingbudget") ||
            lower.contains("thinking_budget") ||
            lower.contains("thinkinglevel") ||
            lower.contains("thinking_level") ||
            (lower.contains("thinking") && (lower.contains("not supported") || lower.contains("cannot find field") || lower.contains("unknown name") || lower.contains("invalid")))
    }

    /**
     * Returns true ONLY when Google's HTTP 400 error specifically rejects `responseMimeType` / `responseSchema` / JSON mode.
     */
    fun isJsonMimeOrSchemaRejection(errorMessage: String): Boolean {
        val lower = errorMessage.lowercase()
        return lower.contains("responsemimetype") ||
            lower.contains("response_mime_type") ||
            lower.contains("responseschema") ||
            lower.contains("response_schema") ||
            lower.contains("json mode") ||
            (lower.contains("application/json") && (lower.contains("not enabled") || lower.contains("unsupported") || lower.contains("invalid")))
    }

    /**
     * Checks whether [modelId] accepts `generationConfig.thinkingConfig.thinkingBudget` (integer token budget).
     * Integer `thinkingBudget` is supported by Gemini 2.5 models (`gemini-2.5-*`), whereas Gemini 3 / Gemini 4
     * endpoints reject `thinkingConfig.thinkingBudget` with `HTTP 400`.
     */
    fun supportsThinkingBudget(modelId: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val norm = modelId.trim().lowercase()
        if (norm.isBlank()) return false
        val rejectedUntil = rejectedThinkingBudgetUntilMs[norm]
        if (rejectedUntil != null) {
            if (nowMs < rejectedUntil) return false
            rejectedThinkingBudgetUntilMs.remove(norm, rejectedUntil)
        }
        if (norm.contains("tts") || norm.contains("image") || norm.contains("embedding") || norm.contains("nano-banana")) {
            return false
        }
        return norm.startsWith("gemini-2.5")
    }

    /**
     * Flash / Flash-Lite variants support thinkingBudget = 0.
     */
    fun supportsZeroThinkingBudget(modelId: String): Boolean {
        val norm = modelId.trim().lowercase()
        return norm.contains("flash") || norm.contains("lite") || norm.contains("hydrogen") || norm.contains("neon")
    }

    fun resolve(modelId: String, profile: AiTaskProfile): ResolvedThinkingConfig {
        if (!supportsThinkingBudget(modelId)) {
            return ResolvedThinkingConfig(
                thinkingBudget = null,
                label = "MODEL_DEFAULT_OMITTED",
                supportsThinkingConfig = false
            )
        }
        val canZero = supportsZeroThinkingBudget(modelId)
        return when (profile) {
            AiTaskProfile.VISION_OCR -> ResolvedThinkingConfig(
                thinkingBudget = if (canZero) 0 else 128,
                label = if (canZero) "BUDGET_0_OCR" else "BUDGET_128_OCR",
                supportsThinkingConfig = true
            )
            AiTaskProfile.OCR_ESCALATION -> ResolvedThinkingConfig(
                thinkingBudget = 512,
                label = "BUDGET_512_OCR_VERIFY",
                supportsThinkingConfig = true
            )
            AiTaskProfile.KM_BATCH_INDEXING,
            AiTaskProfile.KNOWLEDGE_MAP_BATCH -> ResolvedThinkingConfig(
                thinkingBudget = 256,
                label = "BUDGET_256_KM_BATCH",
                supportsThinkingConfig = true
            )
            AiTaskProfile.KM_DENSE_BATCH -> ResolvedThinkingConfig(
                thinkingBudget = 384,
                label = "BUDGET_384_KM_DENSE",
                supportsThinkingConfig = true
            )
            AiTaskProfile.KM_CROSS_LINKING,
            AiTaskProfile.KNOWLEDGE_MAP_SYNTHESIS -> ResolvedThinkingConfig(
                thinkingBudget = 512,
                label = "BUDGET_512_CROSS_LINKS",
                supportsThinkingConfig = true
            )
            AiTaskProfile.STRUCTURED_JSON,
            AiTaskProfile.STUDY_MODE -> ResolvedThinkingConfig(
                thinkingBudget = 512,
                label = "BUDGET_512_STRUCTURED",
                supportsThinkingConfig = true
            )
            AiTaskProfile.STREAM_CONTINUATION -> ResolvedThinkingConfig(
                thinkingBudget = 256,
                label = "BUDGET_256_CONTINUATION",
                supportsThinkingConfig = true
            )
            AiTaskProfile.TUTOR_CHAT -> ResolvedThinkingConfig(
                thinkingBudget = 1024,
                label = "BUDGET_1024_TUTOR",
                supportsThinkingConfig = true
            )
            // Deep Teaching & Complete Page Explanation preserve full model reasoning quality!
            AiTaskProfile.DEEP_TEACHING,
            AiTaskProfile.PAGE_EXPLANATION -> ResolvedThinkingConfig(
                thinkingBudget = null,
                label = "FULL_REASONING_DEFAULT",
                supportsThinkingConfig = false
            )
            AiTaskProfile.GENERAL -> ResolvedThinkingConfig(
                thinkingBudget = 512,
                label = "BUDGET_512_GENERAL",
                supportsThinkingConfig = true
            )
        }
    }

    /**
     * Selects the optimal, quality-preserving model for each stage (adaptive routing):
     * - Vision OCR uses Flash-Lite by default (fast, accurate transcription, zero thinking waste),
     *   escalating to Gemini 3.8 Flash ONLY for specific pages whose OCR verification fails or scores low.
     * - Deep Teaching respects the user's flagship model (never downgrading deep academic reasoning).
     */
    fun routeOcrModel(userSelected: GeminiModelOption, isEscalationPass: Boolean): GeminiModelOption {
        return when (userSelected.provider) {
            com.example.data.ai.AiProvider.GROQ ->
                GeminiModelOption.GROQ_LLAMA_4_SCOUT
            com.example.data.ai.AiProvider.OPENROUTER ->
                if (isEscalationPass) GeminiModelOption.OPENROUTER_GEMMA_4_31B_FREE else GeminiModelOption.OPENROUTER_FREE_AUTO
            com.example.data.ai.AiProvider.OPENAI ->
                if (isEscalationPass) GeminiModelOption.OPENAI_GPT_4O else GeminiModelOption.OPENAI_GPT_4O_MINI
            com.example.data.ai.AiProvider.ANTHROPIC ->
                if (isEscalationPass) GeminiModelOption.CLAUDE_SONNET_4 else GeminiModelOption.CLAUDE_3_5_HAIKU
            com.example.data.ai.AiProvider.DEEPSEEK ->
                // DeepSeek endpoints are text-only; use free Gemini Vision for image OCR
                if (isEscalationPass) GeminiModelOption.GEMINI_3_8_FLASH else GeminiModelOption.GEMINI_3_5_FLASH_LITE
            com.example.data.ai.AiProvider.GEMINI ->
                if (isEscalationPass) GeminiModelOption.GEMINI_3_8_FLASH else GeminiModelOption.GEMINI_3_5_FLASH_LITE
        }
    }

    /**
     * Builds an ordered OCR candidate cascade prioritizing fast, cost-efficient multimodal models
     * within the active vision provider.
     */
    fun buildOcrCandidateModelIds(
        effectiveOcrModel: GeminiModelOption,
        userSelected: GeminiModelOption
    ): List<String> {
        if (effectiveOcrModel.provider != com.example.data.ai.AiProvider.GEMINI) {
            val siblings = GeminiModelOption.forProvider(effectiveOcrModel.provider)
                .filter { it.supportsVision }
                .map { it.modelId }
            return com.example.core.AiFallbackPolicy.orderByQuotaAvailability(
                (listOf(effectiveOcrModel.modelId) + siblings).distinct()
            )
        }
        val preferred = listOf(
            effectiveOcrModel.modelId,
            GeminiModelOption.GEMINI_3_8_FLASH.modelId,
            GeminiModelOption.GEMINI_3_6_FLASH.modelId,
            GeminiModelOption.GEMINI_4_HYDROGEN.modelId,
            if (userSelected.provider == com.example.data.ai.AiProvider.GEMINI) userSelected.modelId else GeminiModelOption.GEMINI_3_8_FLASH.modelId
        )
        val full = com.example.core.AiFallbackPolicy.buildCandidateModelIds(
            if (userSelected.provider == com.example.data.ai.AiProvider.GEMINI) userSelected else GeminiModelOption.GEMINI_3_8_FLASH
        )
        return com.example.core.AiFallbackPolicy.orderByQuotaAvailability((preferred + full).distinct())
    }
}

/**
 * Script-aware conservative token estimator for batch planning and fallback estimation
 * when Gemini usageMetadata is absent.
 * - Latin / English / numbers: ~3.6 chars/token
 * - Arabic / Unicode non-ASCII / math symbols: ~2.1 chars/token
 */
object TokenEstimator {
    fun estimateTextTokens(text: String): Int {
        if (text.isBlank()) return 0
        var asciiChars = 0
        var nonAsciiChars = 0
        for (ch in text) {
            if (ch.code <= 0x7F) asciiChars++ else nonAsciiChars++
        }
        val asciiTokens = asciiChars / 3.6
        val nonAsciiTokens = nonAsciiChars / 2.1
        return (asciiTokens + nonAsciiTokens).toInt().coerceAtLeast(1)
    }

    fun estimateImageTokens(widthPx: Int, heightPx: Int): Int {
        if (widthPx <= 0 || heightPx <= 0) return 258
        if (widthPx <= 768 && heightPx <= 768) return 258
        val cols = ((widthPx + 767) / 768).coerceAtLeast(1)
        val rows = ((heightPx + 767) / 768).coerceAtLeast(1)
        // Overview tile + individual 768x768 tiles
        return (1 + cols * rows) * 258
    }

    fun shortSha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    fun newRequestId(prefix: String = "req"): String =
        "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
}

/**
 * Context metadata attached to every Gemini API invocation for deterministic request-level
 * ledger logging, stage attribution, and reprocessing detection.
 */
data class AiCallAuditContext(
    val requestId: String = TokenEstimator.newRequestId(),
    val parentOperationId: String = "",
    val subjectId: String = "",
    val documentId: String = "",
    val documentFingerprint: String = "",
    val stage: String = "",
    val taskProfile: AiTaskProfile = AiTaskProfile.GENERAL,
    val pageNumbersCsv: String = "",
    val batchIndex: Int = -1,
    val waveIndex: Int = -1,
    val payloadHash: String = ""
)

/**
 * Accumulates Gemini usageMetadata across streaming initial + continuation passes so
 * continuation calls NEVER overwrite and erase the tokens consumed by earlier passes.
 */
class StreamingUsageAccumulator {
    var promptTokens: Int = 0
        private set
    var outputTokens: Int = 0
        private set
    var thoughtsTokens: Int = 0
        private set
    var cachedContentTokens: Int = 0
        private set
    var totalTokens: Int = 0
        private set
    var estimatedInputTokens: Int = 0
        private set
    var apiCalls: Int = 0
        private set
    var hasActualMetadata: Boolean = false
        private set
    var lastFinishReason: String = ""
        private set

    fun addPass(
        prompt: Int,
        output: Int,
        thoughts: Int,
        cached: Int,
        total: Int,
        metadataAvailable: Boolean,
        estimatedInput: Int = 0,
        finishReason: String = ""
    ) {
        recordPass(
            promptTokens = prompt,
            outputTokens = output,
            thoughtsTokens = thoughts,
            cachedContentTokens = cached,
            totalTokens = total,
            estimatedInputTokens = estimatedInput,
            hasActualMetadata = metadataAvailable,
            finishReason = finishReason
        )
    }

    fun recordPass(
        promptTokens: Int,
        outputTokens: Int,
        thoughtsTokens: Int,
        cachedContentTokens: Int,
        totalTokens: Int,
        estimatedInputTokens: Int = 0,
        hasActualMetadata: Boolean,
        finishReason: String = ""
    ) {
        apiCalls++
        this.estimatedInputTokens += estimatedInputTokens.coerceAtLeast(0)
        if (finishReason.isNotBlank()) {
            lastFinishReason = finishReason
        }
        if (hasActualMetadata) {
            this.hasActualMetadata = true
            val safePrompt = promptTokens.coerceAtLeast(0)
            val safeOut = outputTokens.coerceAtLeast(0)
            val safeThoughts = thoughtsTokens.coerceAtLeast(0)
            val safeCached = cachedContentTokens.coerceAtLeast(0)
            val safeTotal = totalTokens.coerceAtLeast(safePrompt + safeOut + safeThoughts)
            this.promptTokens += safePrompt
            this.outputTokens += safeOut
            this.thoughtsTokens += safeThoughts
            this.cachedContentTokens += safeCached
            this.totalTokens += safeTotal
        }
    }
}
