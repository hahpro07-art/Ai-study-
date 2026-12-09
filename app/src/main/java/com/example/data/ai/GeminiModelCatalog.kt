package com.example.data.ai

import androidx.compose.runtime.Immutable

enum class AiProvider(
    val displayNameAr: String,
    val displayNameEn: String,
    val shortBadge: String,
    val transportTag: String
) {
    GEMINI(
        displayNameAr = "Google Gemini (مجاني)",
        displayNameEn = "Google Gemini (Free)",
        shortBadge = "Gemini",
        transportTag = "DIRECT_REST"
    ),
    GROQ(
        displayNameAr = "Groq (مجاني فائق السرعة)",
        displayNameEn = "Groq (Free Ultra-Fast)",
        shortBadge = "Groq",
        transportTag = "GROQ_REST"
    ),
    OPENROUTER(
        displayNameAr = "OpenRouter (نماذج مجانية)",
        displayNameEn = "OpenRouter (Free Models)",
        shortBadge = "OpenRouter",
        transportTag = "OPENROUTER_REST"
    ),
    OPENAI(
        displayNameAr = "ChatGPT (OpenAI)",
        displayNameEn = "ChatGPT (OpenAI)",
        shortBadge = "ChatGPT",
        transportTag = "OPENAI_REST"
    ),
    DEEPSEEK(
        displayNameAr = "DeepSeek",
        displayNameEn = "DeepSeek",
        shortBadge = "DeepSeek",
        transportTag = "DEEPSEEK_REST"
    ),
    ANTHROPIC(
        displayNameAr = "Claude (Anthropic)",
        displayNameEn = "Claude (Anthropic)",
        shortBadge = "Claude",
        transportTag = "CLAUDE_REST"
    )
}

@Immutable
data class ProviderApiKeys(
    val geminiKey: String = "",
    val groqKey: String = "",
    val openRouterKey: String = "",
    val openAiKey: String = "",
    val deepSeekKey: String = "",
    val anthropicKey: String = "",
    val allowExternalFallbackFromGemini: Boolean = false
) {
    fun keyFor(provider: AiProvider): String = when (provider) {
        AiProvider.GEMINI -> geminiKey.trim()
        AiProvider.GROQ -> groqKey.trim()
        AiProvider.OPENROUTER -> openRouterKey.trim()
        AiProvider.OPENAI -> openAiKey.trim()
        AiProvider.DEEPSEEK -> deepSeekKey.trim()
        AiProvider.ANTHROPIC -> anthropicKey.trim()
    }

    fun hasKeyFor(provider: AiProvider): Boolean = keyFor(provider).isNotEmpty()

    fun hasAnyKey(): Boolean =
        geminiKey.isNotBlank() ||
            groqKey.isNotBlank() ||
            openRouterKey.isNotBlank() ||
            openAiKey.isNotBlank() ||
            deepSeekKey.isNotBlank() ||
            anthropicKey.isNotBlank()

    fun configuredExternalProviders(excluding: AiProvider? = null): List<AiProvider> =
        listOf(
            AiProvider.GROQ,
            AiProvider.OPENROUTER,
            AiProvider.OPENAI,
            AiProvider.DEEPSEEK,
            AiProvider.ANTHROPIC
        ).filter { it != excluding && hasKeyFor(it) }

    fun configuredCount(): Int = listOf(
        geminiKey,
        groqKey,
        openRouterKey,
        openAiKey,
        deepSeekKey,
        anthropicKey
    ).count { it.isNotBlank() }
}

enum class GeminiBillingTier {
    FREE_TIER,
    EXTERNAL_API_KEY
}

/**
 * Unified catalog of supported free-tier Google Gemini models (no paid Blaze-plan Gemini models)
 * alongside ChatGPT (OpenAI), DeepSeek, and Claude (Anthropic) models.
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
    GEMINI_3_5_FLASH_LITE(
        modelId = "gemini-3.5-flash-lite",
        displayName = "Gemini 3.5 Flash-Lite",
        shortLabel = "3.5 Lite",
        billingTier = GeminiBillingTier.FREE_TIER,
        taglineAr = "مجاني • احتياطي فائق السرعة",
        taglineEn = "Free • Ultra Fast Fallback",
        descriptionAr = "استجابة فورية واستهلاك خفيف جداً — يعمل كاحتياطي مجاني أخير عند ضغط النسخ الأعلى.",
        descriptionEn = "Ultra-low latency lightweight free workhorse — serves as the final free fallback when higher-tier quotas exhaust.",
        provider = AiProvider.GEMINI,
        supportsVision = true
    ),

    // ── Groq API (Free Tier — Ultra-Fast LPU Inference) ──
    GROQ_LLAMA_3_3_70B(
        modelId = "llama-3.3-70b-versatile",
        displayName = "Groq Llama 3.3 70B",
        shortLabel = "Llama 3.3 70B",
        billingTier = GeminiBillingTier.FREE_TIER,
        taglineAr = "Groq مجاني • قوي جداً وفائق السرعة (128K)",
        taglineEn = "Groq Free • Flagship & Ultra-Fast (128K)",
        descriptionAr = "أقوى نموذج مجاني على Groq بسياق 128K وسرعة توليد فائقة للشرح الأكاديمي، التلخيص، والاختبارات بدون ضغط 503.",
        descriptionEn = "Groq's flagship free-tier production model with 128K context and ultra-fast LPU generation for tutoring, summaries, and quizzes.",
        provider = AiProvider.GROQ,
        supportsVision = false
    ),
    GROQ_LLAMA_4_SCOUT(
        modelId = "meta-llama/llama-4-scout-17b-16e-instruct",
        displayName = "Groq Llama 4 Scout Vision",
        shortLabel = "Llama 4 Scout",
        billingTier = GeminiBillingTier.FREE_TIER,
        taglineAr = "Groq مجاني • يدعم قراءة الصور والنص (131K)",
        taglineEn = "Groq Free • Multimodal Vision + Text (131K)",
        descriptionAr = "نموذج Llama 4 متعدد الوسائط على Groq لقراءة صور الصفحات، المخططات، والشرح السريع مجاناً مع دعم OCR.",
        descriptionEn = "Multimodal Llama 4 Scout model on Groq supporting page image reading, diagrams, OCR, and fast explanations on the free tier.",
        provider = AiProvider.GROQ,
        supportsVision = true
    ),
    GROQ_LLAMA_3_1_8B(
        modelId = "llama-3.1-8b-instant",
        displayName = "Groq Llama 3.1 8B Instant",
        shortLabel = "Llama 3.1 8B",
        billingTier = GeminiBillingTier.FREE_TIER,
        taglineAr = "Groq مجاني • استجابة فورية واحتياطي سريع",
        taglineEn = "Groq Free • Instant Fallback & Indexing",
        descriptionAr = "نموذج خفيف وفوري الاستجابة على Groq للفهرسة السريعة، البطاقات التعليمية، والعمل كاحتياطي مجاني عند نفاد حصة 70B.",
        descriptionEn = "Instant-response lightweight Groq free model for rapid Knowledge Map indexing, flashcards, and high-throughput fallback.",
        provider = AiProvider.GROQ,
        supportsVision = false
    ),

    // ── OpenRouter (Free Models — $0/token) ──
    OPENROUTER_FREE_AUTO(
        modelId = "openrouter/free",
        displayName = "OpenRouter Auto Free",
        shortLabel = "OR Auto Free",
        billingTier = GeminiBillingTier.FREE_TIER,
        taglineAr = "OpenRouter مجاني • يختار تلقائياً أفضل نموذج متاح",
        taglineEn = "OpenRouter Free • Smart Auto Free Router",
        descriptionAr = "الموجّه المجاني الذكي من OpenRouter ($0)؛ يختار تلقائياً نموذجاً مجانياً متاحاً يدعم النص أو الصور أو JSON دون توقف.",
        descriptionEn = "OpenRouter's official $0 auto-router that dynamically selects a healthy free model matching your text, vision, or JSON request.",
        provider = AiProvider.OPENROUTER,
        supportsVision = true
    ),
    OPENROUTER_GEMMA_4_31B_FREE(
        modelId = "google/gemma-4-31b-it:free",
        displayName = "Gemma 4 31B (Free)",
        shortLabel = "Gemma 4 Free",
        billingTier = GeminiBillingTier.FREE_TIER,
        taglineAr = "OpenRouter مجاني • متعدد الوسائط وممتاز للعربية",
        taglineEn = "OpenRouter Free • Multimodal & Strong Arabic",
        descriptionAr = "نموذج Google Gemma 4 31B المجاني عبر OpenRouter للشرح العلمي العميق وقراءة صور الصفحات باللغتين العربية والإنجليزية.",
        descriptionEn = "Free Google Gemma 4 31B model on OpenRouter for clear academic explanations and multimodal page vision in Arabic & English.",
        provider = AiProvider.OPENROUTER,
        supportsVision = true
    ),
    OPENROUTER_QWEN_3_8_27B_FREE(
        modelId = "qwen/qwen3.8-27b:free",
        displayName = "Qwen 3.8 27B (Free)",
        shortLabel = "Qwen 3.8 Free",
        billingTier = GeminiBillingTier.FREE_TIER,
        taglineAr = "OpenRouter مجاني • قوي في العلوم والبرمجة والعربية",
        taglineEn = "OpenRouter Free • STEM, Coding & Multilingual",
        descriptionAr = "نموذج Qwen 3.8 27B المجاني عبر OpenRouter المتفوق في الرياضيات، البرمجة، واللغات المتعددة.",
        descriptionEn = "Free Qwen 3.8 27B model on OpenRouter excelling at multilingual Arabic/English study, mathematics, and STEM reasoning.",
        provider = AiProvider.OPENROUTER,
        supportsVision = false
    ),
    OPENROUTER_NEMOTRON_SUPER_VL_FREE(
        modelId = "nvidia/nemotron-3.5-super-vl:free",
        displayName = "Nemotron 3.5 Super VL (Free)",
        shortLabel = "Nemotron Free",
        billingTier = GeminiBillingTier.FREE_TIER,
        taglineAr = "OpenRouter مجاني • سياق ضخم + رؤية بصرية",
        taglineEn = "OpenRouter Free • Huge Context + Vision",
        descriptionAr = "نموذج NVIDIA Nemotron المجاني عبر OpenRouter بسياق طويل جداً وقدرات استدلال وقراءة صور للمحاضرات الطويلة.",
        descriptionEn = "Free NVIDIA Nemotron 3.5 Super VL model on OpenRouter featuring a huge context window, strong reasoning, and vision.",
        provider = AiProvider.OPENROUTER,
        supportsVision = true
    ),

    // ── ChatGPT (OpenAI) ──
    OPENAI_GPT_4O(
        modelId = "gpt-4o",
        displayName = "ChatGPT GPT-4o",
        shortLabel = "GPT-4o",
        billingTier = GeminiBillingTier.EXTERNAL_API_KEY,
        taglineAr = "ChatGPT • قوي ومتعدد الوسائط",
        taglineEn = "ChatGPT • Flagship Multimodal",
        descriptionAr = "نموذج OpenAI الرائد للشرح الجامعي العميق، قراءة صور الصفحات والمخططات، وحل المسائل العلمية والهندسية بدقة عالية.",
        descriptionEn = "OpenAI's flagship multimodal model for deep academic explanations, page/diagram vision reading, and precise STEM problem-solving.",
        provider = AiProvider.OPENAI,
        supportsVision = true
    ),
    OPENAI_GPT_4O_MINI(
        modelId = "gpt-4o-mini",
        displayName = "ChatGPT GPT-4o mini",
        shortLabel = "GPT-4o mini",
        billingTier = GeminiBillingTier.EXTERNAL_API_KEY,
        taglineAr = "ChatGPT • سريع واقتصادي",
        taglineEn = "ChatGPT • Fast & Cost-Efficient",
        descriptionAr = "نسخة OpenAI السريعة والاقتصادية مع دعم قراءة الصور — ممتازة للتلخيص، الاختبارات، والفهرسة السريعة.",
        descriptionEn = "Fast, cost-efficient OpenAI model with vision support — great for summaries, quizzes, flashcards, and rapid indexing.",
        provider = AiProvider.OPENAI,
        supportsVision = true
    ),

    // ── DeepSeek ──
    DEEPSEEK_CHAT(
        modelId = "deepseek-chat",
        displayName = "DeepSeek V3",
        shortLabel = "DeepSeek V3",
        billingTier = GeminiBillingTier.EXTERNAL_API_KEY,
        taglineAr = "DeepSeek • سريع وذكي واقتصادي",
        taglineEn = "DeepSeek • Fast, Smart & Economical",
        descriptionAr = "نموذج DeepSeek V3 المتميز للشرح الأكاديمي، البرمجة، والعلوم بتكلفة منخفضة جداً واستقرار عالٍ.",
        descriptionEn = "DeepSeek V3 delivers strong academic explanations, STEM clarity, and coding mastery with high reliability and low token cost.",
        provider = AiProvider.DEEPSEEK,
        supportsVision = false
    ),
    DEEPSEEK_REASONER(
        modelId = "deepseek-reasoner",
        displayName = "DeepSeek R1",
        shortLabel = "DeepSeek R1",
        billingTier = GeminiBillingTier.EXTERNAL_API_KEY,
        taglineAr = "DeepSeek • استدلال عميق خطوة بخطوة",
        taglineEn = "DeepSeek • Deep Step-by-Step Reasoning",
        descriptionAr = "نموذج التفكير المنطقي العميق من DeepSeek للمعادلات الصعبة، البراهين الرياضية، والتحليل الطبي والعلمي المتقدم.",
        descriptionEn = "DeepSeek's dedicated reasoning model for complex equations, mathematical proofs, and advanced scientific analysis.",
        provider = AiProvider.DEEPSEEK,
        supportsVision = false
    ),

    // ── Claude (Anthropic) ──
    CLAUDE_SONNET_4(
        modelId = "claude-sonnet-4-20250514",
        displayName = "Claude Sonnet 4",
        shortLabel = "Claude Sonnet",
        billingTier = GeminiBillingTier.EXTERNAL_API_KEY,
        taglineAr = "Claude • أسلوب تدريس متقن وتحليل PDF",
        taglineEn = "Claude • Masterful Tutoring & PDF Vision",
        descriptionAr = "نموذج Anthropic المتفوق في الصياغة التعليمية المنظمة، الفهم العميق لملفات PDF والصور، والشرح الواضح بالعربية والإنجليزية.",
        descriptionEn = "Anthropic's flagship tutor model with native PDF & vision reading, structured academic prose, and deep reasoning.",
        provider = AiProvider.ANTHROPIC,
        supportsVision = true
    ),
    CLAUDE_3_5_HAIKU(
        modelId = "claude-3-5-haiku-20241022",
        displayName = "Claude 3.5 Haiku",
        shortLabel = "Claude Haiku",
        billingTier = GeminiBillingTier.EXTERNAL_API_KEY,
        taglineAr = "Claude • فائق السرعة مع دعم الصور",
        taglineEn = "Claude • Ultra-Fast with Vision",
        descriptionAr = "نموذج Anthropic السريع والخفيف للمراجعة اليومية، الاختبارات، البطاقات التعليمية، وقراءة صور الصفحات.",
        descriptionEn = "Fast, responsive Anthropic model with vision support for rapid review, quizzes, flashcards, and everyday tutoring.",
        provider = AiProvider.ANTHROPIC,
        supportsVision = true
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

        fun forProvider(provider: AiProvider): List<GeminiModelOption> =
            entries.filter { it.provider == provider }

        fun defaultForProvider(provider: AiProvider): GeminiModelOption = when (provider) {
            AiProvider.GEMINI -> GEMINI_3_8_FLASH
            AiProvider.GROQ -> GROQ_LLAMA_3_3_70B
            AiProvider.OPENROUTER -> OPENROUTER_FREE_AUTO
            AiProvider.OPENAI -> OPENAI_GPT_4O
            AiProvider.DEEPSEEK -> DEEPSEEK_CHAT
            AiProvider.ANTHROPIC -> CLAUDE_SONNET_4
        }

        fun fastForProvider(provider: AiProvider): GeminiModelOption = when (provider) {
            AiProvider.GEMINI -> GEMINI_3_5_FLASH_LITE
            AiProvider.GROQ -> GROQ_LLAMA_3_1_8B
            AiProvider.OPENROUTER -> OPENROUTER_FREE_AUTO
            AiProvider.OPENAI -> OPENAI_GPT_4O_MINI
            AiProvider.DEEPSEEK -> DEEPSEEK_CHAT
            AiProvider.ANTHROPIC -> CLAUDE_3_5_HAIKU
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
