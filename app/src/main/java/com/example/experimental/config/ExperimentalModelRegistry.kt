package com.example.experimental.config

/**
 * Open-weight model families evaluated in the ScholarAI Experimental Engine.
 */
enum class ExperimentalModelFamily(val displayName: String) {
    QWEN("Alibaba Qwen 2.5"),
    GEMMA("Google Gemma 2"),
    PHI("Microsoft Phi-3.5 / Phi-4"),
    EXTRACTIVE_BASELINE("Deterministic Extractive Scientific Baseline")
}

/**
 * Academic tasks supported by the experimental model router.
 */
enum class ExperimentalTaskKind {
    TEXT_GENERATION,
    QUESTION_ANSWERING,
    SUMMARIZATION,
    SCIENTIFIC_EXPLANATION,
    STRUCTURED_JSON
}

/**
 * Detailed specification for an open-weight model candidate, including hardware constraints,
 * quantization level, license terms, and bilingual scientific capabilities.
 */
data class ExperimentalModelDescriptor(
    val modelId: String,
    val ollamaTag: String,
    val family: ExperimentalModelFamily,
    val parameterCountBillions: Double,
    val quantization: String,
    val minRamMb: Int,
    val recommendedVramMb: Int,
    val contextWindowTokens: Int,
    val licenseName: String,
    val commercialUsePermitted: Boolean,
    val supportsArabicScientificProse: Boolean,
    val supportsStructuredJson: Boolean,
    val supportsStreaming: Boolean,
    val scientificReasoningTier: Int, // 1..5
    val notes: String
)

/**
 * Registry of open-weight models evaluated for zero-cost local and self-hosted operation.
 *
 * Explicitly documents hardware constraints, quantizations, and license differences across
 * Qwen, Gemma, and Microsoft Phi families.
 */
object ExperimentalModelRegistry {

    val QWEN_2_5_7B_Q4 = ExperimentalModelDescriptor(
        modelId = "qwen2.5:7b-instruct-q4_K_M",
        ollamaTag = "qwen2.5:7b",
        family = ExperimentalModelFamily.QWEN,
        parameterCountBillions = 7.6,
        quantization = "Q4_K_M (4-bit GGUF)",
        minRamMb = 6_144,
        recommendedVramMb = 6_144,
        contextWindowTokens = 32_768,
        licenseName = "Apache-2.0",
        commercialUsePermitted = true,
        supportsArabicScientificProse = true,
        supportsStructuredJson = true,
        supportsStreaming = true,
        scientificReasoningTier = 5,
        notes = "Strongest bilingual (Arabic + English) scientific terminology and structured JSON adherence among 7B open-weight models."
    )

    val QWEN_2_5_3B_Q4 = ExperimentalModelDescriptor(
        modelId = "qwen2.5:3b-instruct-q4_K_M",
        ollamaTag = "qwen2.5:3b",
        family = ExperimentalModelFamily.QWEN,
        parameterCountBillions = 3.1,
        quantization = "Q4_K_M (4-bit GGUF)",
        minRamMb = 3_072,
        recommendedVramMb = 3_072,
        contextWindowTokens = 32_768,
        licenseName = "Qwen Research License (check commercial threshold)",
        commercialUsePermitted = false,
        supportsArabicScientificProse = true,
        supportsStructuredJson = true,
        supportsStreaming = true,
        scientificReasoningTier = 4,
        notes = "Compact 3B model suitable for 4GB-6GB RAM laptops/devices; note that Qwen2.5-3B uses Qwen Research License unlike 7B (Apache-2.0)."
    )

    val GEMMA_2_9B_Q4 = ExperimentalModelDescriptor(
        modelId = "gemma2:9b-instruct-q4_K_M",
        ollamaTag = "gemma2:9b",
        family = ExperimentalModelFamily.GEMMA,
        parameterCountBillions = 9.2,
        quantization = "Q4_K_M (4-bit GGUF)",
        minRamMb = 7_680,
        recommendedVramMb = 8_192,
        contextWindowTokens = 8_192,
        licenseName = "Gemma Terms of Use",
        commercialUsePermitted = true,
        supportsArabicScientificProse = true,
        supportsStructuredJson = true,
        supportsStreaming = true,
        scientificReasoningTier = 5,
        notes = "High factual precision on medical/biological mechanisms; requires 8GB+ RAM and has an 8K context window."
    )

    val GEMMA_2_2B_Q4 = ExperimentalModelDescriptor(
        modelId = "gemma2:2b-instruct-q4_K_M",
        ollamaTag = "gemma2:2b",
        family = ExperimentalModelFamily.GEMMA,
        parameterCountBillions = 2.6,
        quantization = "Q4_K_M (4-bit GGUF)",
        minRamMb = 2_560,
        recommendedVramMb = 2_560,
        contextWindowTokens = 8_192,
        licenseName = "Gemma Terms of Use",
        commercialUsePermitted = true,
        supportsArabicScientificProse = true,
        supportsStructuredJson = false,
        supportsStreaming = true,
        scientificReasoningTier = 3,
        notes = "Ultra-lightweight model for low-RAM machines; fast summarization and basic QA, less reliable on deeply nested JSON."
    )

    val PHI_3_5_MINI_Q4 = ExperimentalModelDescriptor(
        modelId = "phi3.5:3.8b-mini-instruct-q4_K_M",
        ollamaTag = "phi3.5:3.8b",
        family = ExperimentalModelFamily.PHI,
        parameterCountBillions = 3.8,
        quantization = "Q4_K_M (4-bit GGUF)",
        minRamMb = 3_584,
        recommendedVramMb = 4_096,
        contextWindowTokens = 128_000,
        licenseName = "MIT License",
        commercialUsePermitted = true,
        supportsArabicScientificProse = false,
        supportsStructuredJson = true,
        supportsStreaming = true,
        scientificReasoningTier = 4,
        notes = "Permissive MIT license and 128K context window; excels at English STEM reasoning and equations, but weaker in fluent Arabic prose."
    )

    val EXTRACTIVE_SCIENTIFIC_BASELINE = ExperimentalModelDescriptor(
        modelId = "extractive-scientific-v1",
        ollamaTag = "extractive-scientific-v1",
        family = ExperimentalModelFamily.EXTRACTIVE_BASELINE,
        parameterCountBillions = 0.0,
        quantization = "Deterministic JVM Engine",
        minRamMb = 64,
        recommendedVramMb = 0,
        contextWindowTokens = 64_000,
        licenseName = "Internal Apache-2.0 Compatible",
        commercialUsePermitted = true,
        supportsArabicScientificProse = true,
        supportsStructuredJson = true,
        supportsStreaming = true,
        scientificReasoningTier = 2,
        notes = "Zero-network deterministic grounded synthesizer that answers strictly from retrieved PDF chunks with 0% fabricated citations."
    )

    private val allModels: List<ExperimentalModelDescriptor> = listOf(
        QWEN_2_5_7B_Q4,
        QWEN_2_5_3B_Q4,
        GEMMA_2_9B_Q4,
        GEMMA_2_2B_Q4,
        PHI_3_5_MINI_Q4,
        EXTRACTIVE_SCIENTIFIC_BASELINE
    )

    fun listModels(): List<ExperimentalModelDescriptor> = allModels

    fun findById(modelId: String): ExperimentalModelDescriptor? {
        val normalized = modelId.trim().lowercase()
        return allModels.firstOrNull {
            it.modelId.lowercase() == normalized || it.ollamaTag.lowercase() == normalized
        }
    }

    /**
     * Recommends the best open-weight model given available system RAM, language requirement,
     * and academic task kind.
     */
    fun recommendModel(
        availableRamMb: Int,
        requiresArabic: Boolean,
        taskKind: ExperimentalTaskKind
    ): ExperimentalModelDescriptor {
        val candidates = allModels.filter { model ->
            model.family != ExperimentalModelFamily.EXTRACTIVE_BASELINE &&
                model.minRamMb <= availableRamMb &&
                (!requiresArabic || model.supportsArabicScientificProse) &&
                (taskKind != ExperimentalTaskKind.STRUCTURED_JSON || model.supportsStructuredJson)
        }

        return candidates.maxWithOrNull(
            compareBy<ExperimentalModelDescriptor> { it.scientificReasoningTier }
                .thenBy { it.contextWindowTokens }
                .thenBy { -it.minRamMb }
        ) ?: if (availableRamMb >= QWEN_2_5_3B_Q4.minRamMb) {
            QWEN_2_5_3B_Q4
        } else if (availableRamMb >= GEMMA_2_2B_Q4.minRamMb) {
            GEMMA_2_2B_Q4
        } else {
            EXTRACTIVE_SCIENTIFIC_BASELINE
        }
    }
}
