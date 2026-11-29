package com.example.data.ai

import androidx.compose.runtime.Immutable

enum class GeminiBillingTier {
    FREE_TIER,
    BLAZE_PLAN
}

/**
 * Complete catalog of currently active, supported general-use Gemini models across
 * Gemini 4 and Gemini 3 generations (never includes retired 1.x/2.x/3.1 models).
 *
 * Includes required Gemini 3.8 Flash, Gemini 3.6 Flash, Gemini 3.5 Flash (preserving explicit
 * compatibility with Google's automatic Gemini Developer API routing from `gemini-3.5-flash` to
 * `gemini-3.6-flash`), and Gemini 3.5 Flash-Lite, alongside existing Gemini 4 catalog entries
 * whose runtime availability is validated dynamically against the active API endpoint.
 */
enum class GeminiModelOption(
    val modelId: String,
    val displayName: String,
    val shortLabel: String,
    val billingTier: GeminiBillingTier,
    val taglineAr: String,
    val taglineEn: String,
    val descriptionAr: String,
    val descriptionEn: String,
    val compatibilityRoutedTo: String? = null,
    val requiresLiveValidation: Boolean = false
) {
    GEMINI_4_CARBON(
        modelId = "gemini-4-carbon",
        displayName = "Gemini 4 Carbon",
        shortLabel = "4 Carbon",
        billingTier = GeminiBillingTier.BLAZE_PLAN,
        taglineAr = "الأقوى • استدلال علمي فائق",
        taglineEn = "Flagship • Frontier Reasoning",
        descriptionAr = "أعلى قدرة استدلالية للمسائل العلمية والهندسية والطبية المعقدة والتحليل متعدد الوسائط العميق (يتحقق من التوفر الفعلي على مفتاحك).",
        descriptionEn = "Highest frontier reasoning power for complex STEM, medical, coding, and deep multimodal analysis (validated against live API availability).",
        requiresLiveValidation = true
    ),
    GEMINI_4_ARGON(
        modelId = "gemini-4-argon",
        displayName = "Gemini 4 Argon",
        shortLabel = "4 Argon",
        billingTier = GeminiBillingTier.BLAZE_PLAN,
        taglineAr = "عميق السياق • STEM احترافي",
        taglineEn = "Deep Context • STEM Pro",
        descriptionAr = "توازن متقدم بين عمق التحليل وسرعة الاستجابة للمواد الجامعية والرياضيات والربط بين المحاضرات (يتحقق من التوفر الفعلي على مفتاحك).",
        descriptionEn = "Deep-context Gemini 4 variant tuned for advanced math, sciences, and multi-lecture synthesis (validated against live API availability).",
        requiresLiveValidation = true
    ),
    GEMINI_4_NEON(
        modelId = "gemini-4-neon",
        displayName = "Gemini 4 Neon",
        shortLabel = "4 Neon",
        billingTier = GeminiBillingTier.BLAZE_PLAN,
        taglineAr = "سريع وذكي • جيل رابع",
        taglineEn = "Fast Frontier • Gen 4",
        descriptionAr = "ذكاء من الجيل الرابع مصمم لإنجاز الشروحات التفاعلية وتدفقات التدريس بسرعة عالية (يتحقق من التوفر الفعلي على مفتاحك).",
        descriptionEn = "Frontier-level Gemini 4 intelligence optimized for fast end-to-end tutoring and knowledge workflows (validated against live API availability).",
        requiresLiveValidation = true
    ),
    GEMINI_4_HYDROGEN(
        modelId = "gemini-4-hydrogen",
        displayName = "Gemini 4 Hydrogen",
        shortLabel = "4 Hydrogen",
        billingTier = GeminiBillingTier.FREE_TIER,
        taglineAr = "متوازن وسريع • جيل رابع",
        taglineEn = "Balanced & Efficient • Gen 4",
        descriptionAr = "نسخة جيل رابع متوازنة وخفيفة الاستهلاك للشرح اليومي والسبورة التفاعلية والاختبارات (يتحقق من التوفر الفعلي على مفتاحك).",
        descriptionEn = "Balanced, token-efficient Gemini 4 model built for everyday tutoring, smartboard lessons, and quizzes (validated against live API availability).",
        requiresLiveValidation = true
    ),
    GEMINI_3_8_FLASH(
        modelId = "gemini-3.8-flash",
        displayName = "Gemini 3.8 Flash",
        shortLabel = "3.8 Flash",
        billingTier = GeminiBillingTier.FREE_TIER,
        taglineAr = "الافتراضي • متوازن وقوي",
        taglineEn = "Default • Balanced & Versatile",
        descriptionAr = "أفضل توازن بين الذكاء والسرعة لشرح ملفات PDF، النماذج ثلاثية الأبعاد 3D، الاختبارات، وقاعدة المعرفة.",
        descriptionEn = "Frontier-class balance of speed and quality for PDF explanations, 3D scenes, quizzes & Knowledge Base."
    ),
    GEMINI_3_6_FLASH(
        modelId = "gemini-3.6-flash",
        displayName = "Gemini 3.6 Flash",
        shortLabel = "3.6 Flash",
        billingTier = GeminiBillingTier.FREE_TIER,
        taglineAr = "سريع ومستقر • جيل 3.6",
        taglineEn = "Fast & Reliable • Gen 3.6",
        descriptionAr = "نسخة Gemini 3.6 Flash السريعة والمستقرة للشرح العلمي، تلخيص المحاضرات، والاسترجاع المعرفي اليومي.",
        descriptionEn = "Fast, reliable Gemini 3.6 Flash model for scientific tutoring, lecture synthesis, and grounded document Q&A."
    ),
    GEMINI_3_5_FLASH(
        modelId = "gemini-3.5-flash",
        displayName = "Gemini 3.5 Flash",
        shortLabel = "3.5 Flash",
        billingTier = GeminiBillingTier.FREE_TIER,
        taglineAr = "توافق تلقائي ← 3.6 Flash",
        taglineEn = "Auto-routed compat → 3.6 Flash",
        descriptionAr = "يحافظ على معرّف gemini-3.5-flash للتوافق؛ تقوم واجهة Gemini API بتوجيه طلباته تلقائياً إلى gemini-3.6-flash ويعرض التطبيق النسخة الفعلية بشفافية.",
        descriptionEn = "Preserves gemini-3.5-flash compatibility; Google's Gemini Developer API automatically routes requests to gemini-3.6-flash and the app displays the actual executed model transparently.",
        compatibilityRoutedTo = "gemini-3.6-flash"
    ),
    GEMINI_3_5_FLASH_LITE(
        modelId = "gemini-3.5-flash-lite",
        displayName = "Gemini 3.5 Flash-Lite",
        shortLabel = "3.5 Lite",
        billingTier = GeminiBillingTier.FREE_TIER,
        taglineAr = "احتياطي أخير • فائق السرعة",
        taglineEn = "Final Fallback • Ultra Fast",
        descriptionAr = "استجابة فورية واستهلاك خفيف جداً — يعمل كاحتياطي أخير عند نفاد حصة جميع النسخ الأعلى.",
        descriptionEn = "Ultra-low latency lightweight workhorse — serves as the final fallback when higher-tier quotas exhaust."
    );

    companion object {
        fun fromModelId(id: String?): GeminiModelOption {
            val clean = id?.removePrefix("models/")?.trim().orEmpty()
            return entries.firstOrNull { it.modelId.equals(clean, ignoreCase = true) } ?: GEMINI_3_8_FLASH
        }

        fun findExactOrNull(id: String?): GeminiModelOption? {
            val clean = id?.removePrefix("models/")?.trim().orEmpty()
            if (clean.isEmpty()) return null
            return entries.firstOrNull { it.modelId.equals(clean, ignoreCase = true) }
        }
    }
}

enum class ModelAvailabilityState {
    AVAILABLE,
    LIVE_VERIFIED,
    COMPATIBILITY_ROUTED,
    QUOTA_EXHAUSTED,
    UNAVAILABLE_404
}

@Immutable
data class ModelQuotaStatus(
    val modelId: String,
    val isExhausted: Boolean,
    val cooldownRemainingSeconds: Long = 0L,
    val reason: String = "",
    val availabilityState: ModelAvailabilityState = if (isExhausted) ModelAvailabilityState.QUOTA_EXHAUSTED else ModelAvailabilityState.AVAILABLE,
    val isUnavailable404: Boolean = false,
    val routedTargetModelId: String? = null
)

@Immutable
data class AiUsageEvent(
    val modelId: String,
    val taskLabel: String,
    val promptTokens: Int,
    val outputTokens: Int,
    val totalTokens: Int,
    val usageMetadataAvailable: Boolean = true,
    val apiRequestCount: Int = 1,
    val durationMs: Long = 0L,
    val usedCache: Boolean = false,
    val reusedPreviousResult: Boolean = false,
    val retried: Boolean = false,
    val retryReason: String = "",
    val status: String = "SUCCESS",
    val subjectId: String = "",
    val requestId: String = "",
    val parentOperationId: String = "",
    val documentId: String = "",
    val documentFingerprint: String = "",
    val stage: String = "",
    val pageNumbersCsv: String = "",
    val batchIndex: Int = -1,
    val waveIndex: Int = -1,
    val thinkingConfigLabel: String = "DEFAULT",
    val transport: String = "",
    val retryAttempt: Int = 0,
    val estimatedInputTokens: Int = 0,
    val thoughtsTokens: Int = 0,
    val cachedContentTokens: Int = 0,
    val finishReason: String = "",
    val payloadHash: String = "",
    val errorMessage: String = "",
    val requestedModelId: String = modelId,
    val wasFallback: Boolean = false,
    val wasRouted: Boolean = false,
    val routingNote: String = ""
)

@Immutable
data class AiUsageStats(
    val totalRequests: Long = 0L,
    val totalPromptTokens: Long = 0L,
    val totalOutputTokens: Long = 0L,
    val totalThoughtsTokens: Long = 0L,
    val totalCachedTokens: Long = 0L,
    val totalTokens: Long = 0L,
    val totalEstimatedTokens: Long = 0L,
    val totalActualTokens: Long = 0L,
    val failedRequestCount: Long = 0L,
    val retryCount: Long = 0L,
    val truncatedCount: Long = 0L,
    val cacheHitCount: Long = 0L,
    val unavailableMetadataCount: Long = 0L,
    val lastHasActualUsageMetadata: Boolean = true,
    val lastUsedCache: Boolean = false,
    val lastModelId: String = "",
    val lastRequestedModelId: String = "",
    val lastWasFallback: Boolean = false,
    val lastWasRouted: Boolean = false,
    val lastRoutingNote: String = "",
    val lastTaskLabel: String = "",
    val lastPromptTokens: Int = 0,
    val lastOutputTokens: Int = 0,
    val lastThoughtsTokens: Int = 0,
    val lastCachedTokens: Int = 0,
    val lastTotalTokens: Int = 0,
    val perModelTokens: Map<String, Long> = emptyMap(),
    val perModelRequests: Map<String, Long> = emptyMap()
) {
    fun formatCompactTokens(tokens: Long = totalTokens): String = when {
        tokens >= 1_000_000L -> String.format("%.2fM", tokens / 1_000_000.0)
        tokens >= 1_000L -> String.format("%.1fK", tokens / 1_000.0)
        else -> tokens.toString()
    }
}
