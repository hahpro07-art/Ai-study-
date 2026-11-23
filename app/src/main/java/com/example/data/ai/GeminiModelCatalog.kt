package com.example.data.ai

import androidx.compose.runtime.Immutable

enum class GeminiBillingTier {
    FREE_TIER,
    BLAZE_PLAN
}

enum class GeminiModelOption(
    val modelId: String,
    val displayName: String,
    val shortLabel: String,
    val billingTier: GeminiBillingTier,
    val taglineAr: String,
    val taglineEn: String,
    val descriptionAr: String,
    val descriptionEn: String
) {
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
    GEMINI_3_5_FLASH_LITE(
        modelId = "gemini-3.5-flash-lite",
        displayName = "Gemini 3.5 Flash-Lite",
        shortLabel = "3.5 Lite",
        billingTier = GeminiBillingTier.FREE_TIER,
        taglineAr = "فائق السرعة • اقتصادي",
        taglineEn = "Ultra Fast • Lightweight",
        descriptionAr = "استجابة فورية واستهلاك خفيف جداً — مثالي للملخصات السريعة، البطاقات التعليمية، والتحليل البصري OCR.",
        descriptionEn = "Ultra-low latency workhorse — ideal for rapid summaries, flashcards, Vision OCR & high-volume study."
    ),
    GEMINI_4_ARGON(
        modelId = "gemini-4-argon",
        displayName = "Gemini 4 Argon",
        shortLabel = "4 Argon",
        billingTier = GeminiBillingTier.BLAZE_PLAN,
        taglineAr = "الأقوى للاستدلال العميق",
        taglineEn = "Deep Reasoning • STEM Pro",
        descriptionAr = "أعلى قدرة تحليلية للمواد الطبية والهندسية والرياضيات المعقدة والربط العميق بين المحاضرات (يتطلب خطة Blaze).",
        descriptionEn = "Maximum reasoning power for complex medicine, math, STEM derivations & deep synthesis (requires Blaze plan)."
    );

    companion object {
        fun fromModelId(id: String?): GeminiModelOption =
            entries.firstOrNull { it.modelId.equals(id, ignoreCase = true) } ?: GEMINI_3_8_FLASH
    }
}

@Immutable
data class AiUsageEvent(
    val modelId: String,
    val taskLabel: String,
    val promptTokens: Int,
    val outputTokens: Int,
    val totalTokens: Int
)

@Immutable
data class AiUsageStats(
    val totalRequests: Long = 0L,
    val totalPromptTokens: Long = 0L,
    val totalOutputTokens: Long = 0L,
    val totalTokens: Long = 0L,
    val lastModelId: String = "",
    val lastTaskLabel: String = "",
    val lastPromptTokens: Int = 0,
    val lastOutputTokens: Int = 0,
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
