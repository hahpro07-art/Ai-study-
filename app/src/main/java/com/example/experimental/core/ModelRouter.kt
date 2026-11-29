package com.example.experimental.core

import com.example.experimental.config.ExperimentalConfig
import com.example.experimental.config.ExperimentalModelDescriptor
import com.example.experimental.config.ExperimentalModelRegistry
import com.example.experimental.config.ExperimentalTaskKind

data class ExperimentalRouteDecision(
    val primaryProviderId: String,
    val selectedModel: ExperimentalModelDescriptor,
    val fallbackChain: List<Pair<String, String>>, // (providerId, modelId)
    val rationale: String
)

/**
 * Intelligent model and provider router for the Experimental AI Engine.
 *
 * Selects the optimal open-weight model candidate (Qwen 2.5, Gemma 2, or Microsoft Phi-3.5)
 * based on:
 * 1. Explicit developer override (if requested in Experimental AI Lab).
 * 2. Language detection (Arabic or bilingual Arabic/English -> Qwen 2.5 or Gemma 2; pure English STEM -> Qwen 2.5, Gemma 2, or Phi-3.5).
 * 3. Available hardware RAM budget (`ExperimentalConfig.maxAvailableRamMbHint`).
 * 4. Task requirements (Structured JSON vs long-context retrieval vs summarization).
 */
class ModelRouter(
    private val configProvider: () -> ExperimentalConfig = { ExperimentalConfig.DEFAULT }
) {
    private val arabicUnicodeRegex = Regex("""[\u0600-\u06FF]""")

    fun selectRoute(
        prompt: String,
        taskKind: ExperimentalTaskKind,
        preferredProviderId: String? = null,
        preferredModelId: String? = null,
        languageCode: String = "ar"
    ): ExperimentalRouteDecision {
        val config = configProvider()
        val hasArabic = languageCode.lowercase().startsWith("ar") || arabicUnicodeRegex.containsMatchIn(prompt)

        val primaryProvider = preferredProviderId?.takeIf { it.isNotBlank() }
            ?: config.defaultProviderId

        val explicitModel = preferredModelId?.takeIf { it.isNotBlank() }
            ?.let { ExperimentalModelRegistry.findById(it) }

        val recommendedModel = explicitModel ?: ExperimentalModelRegistry.recommendModel(
            availableRamMb = config.maxAvailableRamMbHint,
            requiresArabic = hasArabic,
            taskKind = taskKind
        )

        val fallbackChain = buildFallbackChain(
            primaryProvider = primaryProvider,
            primaryModelId = recommendedModel.modelId,
            hasArabic = hasArabic,
            config = config
        )

        val rationale = buildString {
            append("Selected '${recommendedModel.modelId}' (${recommendedModel.family.displayName}, ")
            append("${recommendedModel.quantization}, minRAM=${recommendedModel.minRamMb}MB) ")
            append("on provider '$primaryProvider' for task=$taskKind, bilingualArabic=$hasArabic.")
        }

        return ExperimentalRouteDecision(
            primaryProviderId = primaryProvider,
            selectedModel = recommendedModel,
            fallbackChain = fallbackChain,
            rationale = rationale
        )
    }

    private fun buildFallbackChain(
        primaryProvider: String,
        primaryModelId: String,
        hasArabic: Boolean,
        config: ExperimentalConfig
    ): List<Pair<String, String>> {
        val chain = mutableListOf<Pair<String, String>>()
        chain.add(primaryProvider to primaryModelId)

        // Secondary local model on primary provider (lighter RAM footprint)
        val lighterModelId = if (hasArabic) {
            ExperimentalModelRegistry.QWEN_2_5_3B_Q4.modelId
        } else {
            ExperimentalModelRegistry.PHI_3_5_MINI_Q4.modelId
        }
        if (lighterModelId != primaryModelId && primaryProvider != ExperimentalConfig.PROVIDER_EXTRACTIVE_OFFLINE) {
            chain.add(primaryProvider to lighterModelId)
        }

        // Secondary local daemon provider (Ollama <-> OpenAI-Compatible llama.cpp)
        val secondaryDaemonProvider = when (primaryProvider) {
            ExperimentalConfig.PROVIDER_OLLAMA -> ExperimentalConfig.PROVIDER_OPENAI_COMPATIBLE
            ExperimentalConfig.PROVIDER_OPENAI_COMPATIBLE -> ExperimentalConfig.PROVIDER_OLLAMA
            else -> null
        }
        if (secondaryDaemonProvider != null) {
            chain.add(secondaryDaemonProvider to primaryModelId)
        }

        // Deterministic offline extractive scientific fallback (never uses any paid API)
        if (config.enableOfflineExtractiveFallback &&
            primaryProvider != ExperimentalConfig.PROVIDER_EXTRACTIVE_OFFLINE
        ) {
            chain.add(
                ExperimentalConfig.PROVIDER_EXTRACTIVE_OFFLINE to
                    ExperimentalModelRegistry.EXTRACTIVE_SCIENTIFIC_BASELINE.modelId
            )
        }

        return chain.distinct()
    }
}
