package com.example.data.ai

import androidx.compose.runtime.Immutable

data class ProviderChatMessage(
    val role: String, // "user" or "assistant"
    val content: String
)

enum class AiProvider(
    val displayNameAr: String,
    val displayNameEn: String,
    val shortBadge: String,
    val transportTag: String
) {
    GEMINI(
        displayNameAr = "Google Gemini",
        displayNameEn = "Google Gemini",
        shortBadge = "Gemini",
        transportTag = "FIREBASE_SDK"
    )
}

@Immutable
data class ProviderApiKeys(
    val geminiKey: String = ""
) {
    fun keyFor(provider: AiProvider): String = when (provider) {
        AiProvider.GEMINI -> geminiKey.trim()
    }

    fun hasKeyFor(provider: AiProvider): Boolean = keyFor(provider).isNotEmpty()

    fun hasAnyKey(): Boolean = geminiKey.isNotBlank()

    fun configuredCount(): Int = if (geminiKey.isNotBlank()) 1 else 0
}

enum class GeminiBillingTier {
    FREE_TIER
}

/**
 * Unified catalog of supported Google Gemini models used internally with automatic failover.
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
    val requiresLiveValidation: Boolean = false,
    val provider: AiProvider = AiProvider.GEMINI,
    val supportsVision: Boolean = true
) {
    // ── Google Gemini (Free-tier only — paid Blaze models removed) ──
    GEMINI_4_HYDROGEN(
        modelId = "gemini-4-hydrogen",
        displayName = "Gemini 4 Hydrogen",
        shortLabel = "4 Hydrogen",
        billingTier = GeminiBillingTier.FREE_TIER,
        taglineAr = "مجاني • متوازن وسريع (جيل رابع)",
        taglineEn = "Free • Balanced & Efficient (Gen 4)",
        descriptionAr = "نسخة جيل رابع مجانية ومتوازنة وخفيفة الاستهلاك للشرح اليومي والسبورة التفاعلية والاختبارات (يتحقق من التوفر الفعلي على مفتاحك).",
        descriptionEn = "Balanced, free-tier Gemini 4 model built for everyday tutoring, smartboard lessons, and quizzes (validated against live API availability).",
        requiresLiveValidation = true,
        provider = AiProvider.GEMINI,
        supportsVision = true
    ),
    GEMINI_3_8_FLASH(
        modelId = "gemini-3.8-flash",
        displayName = "Gemini 3.8 Flash",
        shortLabel = "3.8 Flash",
        billingTier = GeminiBillingTier.FREE_TIER,
        taglineAr = "الافتراضي • مجاني متوازن وقوي",
        taglineEn = "Default • Free Balanced & Versatile",
        descriptionAr = "أفضل توازن مجاني بين الذكاء والسرعة لشرح ملفات PDF، النماذج ثلاثية الأبعاد 3D، الاختبارات، وقاعدة المعرفة.",
        descriptionEn = "Frontier-class free balance of speed and quality for PDF explanations, 3D scenes, quizzes & Knowledge Base.",
        provider = AiProvider.GEMINI,
        supportsVision = true
    ),
    GEMINI_3_6_FLASH(
        modelId = "gemini-3.6-flash",
        displayName = "Gemini 3.6 Flash",
        shortLabel = "3.6 Flash",
        billingTier = GeminiBillingTier.FREE_TIER,
        taglineAr = "مجاني • سريع ومستقر (جيل 3.6)",
        taglineEn = "Free • Fast & Reliable (Gen 3.6)",
        descriptionAr = "نسخة Gemini 3.6 Flash المجانية السريعة والمستقرة للشرح العلمي، تلخيص المحاضرات، والاسترجاع المعرفي اليومي.",
        descriptionEn = "Fast, reliable free Gemini 3.6 Flash model for scientific tutoring, lecture synthesis, and grounded document Q&A.",
        provider = AiProvider.GEMINI,
        supportsVision = true
    ),
    GEMINI_3_5_FLASH(
        modelId = "gemini-3.5-flash",
        displayName = "Gemini 3.5 Flash",
        shortLabel = "3.5 Flash",
        billingTier = GeminiBillingTier.FREE_TIER,
        taglineAr = "مجاني • توافق تلقائي ← 3.6 Flash",
        taglineEn = "Free • Auto-routed → 3.6 Flash",
        descriptionAr = "يحافظ على معرّف gemini-3.5-flash المجاني للتوافق؛ تقوم واجهة Gemini API بتوجيه طلباته تلقائياً إلى gemini-3.6-flash.",
        descriptionEn = "Preserves free gemini-3.5-flash compatibility; Google's Gemini Developer API automatically routes requests to gemini-3.6-flash.",
        compatibilityRoutedTo = "gemini-3.6-flash",
        provider = AiProvider.GEMINI,
        supportsVision = true
    ),
    GEMINI_3_1_FLASH_LITE(
        modelId = "gemini-3.1-flash-lite",
        displayName = "Gemini 3.1 Flash-Lite",
        shortLabel = "3.1 Lite",
        billingTier = GeminiBillingTier.FREE_TIER,
        taglineAr = "للدراسة اليومية",
        taglineEn = "Everyday study",
        descriptionAr = "للأسئلة والملخصات واستخراج النصوص.",
        descriptionEn = "Questions, summaries and text extraction."
    ),
    GEMINI_3_5_FLASH_LITE(
        modelId = "gemini-3.5-flash-lite",
        displayName = "Gemini 3.5 Flash-Lite",
        shortLabel = "3.5 Lite",
        billingTier = GeminiBillingTier.FREE_TIER,
        taglineAr = "للمهام المعقدة",
        taglineEn = "Complex tasks",
        descriptionAr = "للشرح المتعمق ومعالجة الصفحات الصعبة.",
        descriptionEn = "Detailed explanations and difficult pages.",
        provider = AiProvider.GEMINI,
        supportsVision = true
    );

    companion object {
        fun fromModelId(id: String?): GeminiModelOption {
            val clean = id?.removePrefix("models/")?.trim().orEmpty()
            return entries.firstOrNull { it.modelId.equals(clean, ignoreCase = true) } ?: GEMINI_3_1_FLASH_LITE
        }

        fun findExactOrNull(id: String?): GeminiModelOption? {
            val clean = id?.removePrefix("models/")?.trim().orEmpty()
            if (clean.isEmpty()) return null
            return entries.firstOrNull { it.modelId.equals(clean, ignoreCase = true) }
        }

        fun forProvider(provider: AiProvider): List<GeminiModelOption> =
            listOf(GEMINI_3_1_FLASH_LITE, GEMINI_3_5_FLASH_LITE).filter { it.provider == provider }

        fun defaultForProvider(provider: AiProvider): GeminiModelOption = GEMINI_3_1_FLASH_LITE

        fun fastForProvider(provider: AiProvider): GeminiModelOption = GEMINI_3_1_FLASH_LITE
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
