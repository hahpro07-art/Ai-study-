package com.example.experimental.core

import com.example.experimental.config.ExperimentalConfig
import com.example.experimental.providers.ExperimentalAIRequest
import com.example.experimental.providers.ExperimentalAIResponse
import kotlinx.coroutines.delay

/**
 * Resilient failover and retry manager for the Experimental AI Engine.
 *
 * Guarantees:
 * 1. Retries transient failures on the active provider up to `maxRetriesPerProvider`.
 * 2. Walks the ordered zero-cost fallback chain produced by [ModelRouter].
 * 3. NEVER falls back to paid cloud APIs or production Gemini services.
 * 4. Records the exact `fallbackTrail` so evaluation reports and the Experimental AI Lab UI
 *    show complete transparency when a fallback occurred.
 */
class FallbackManager(
    private val providerRegistry: ProviderRegistry,
    private val configProvider: () -> ExperimentalConfig = { ExperimentalConfig.DEFAULT }
) {

    suspend fun executeWithFallback(
        baseRequest: ExperimentalAIRequest,
        routeDecision: ExperimentalRouteDecision
    ): ExperimentalAIResponse {
        val config = configProvider()
        if (!config.enabled) {
            throw IllegalStateException(
                "Experimental AI Engine is disabled (EXPERIMENTAL_AI_ENABLED=false). Enable it explicitly in ExperimentalConfig to run experiments."
            )
        }

        val trail = mutableListOf<String>()
        var lastError: Throwable? = null
        val maxAttemptsPerStage = (config.maxRetriesPerProvider + 1).coerceAtLeast(1)

        for ((stageIndex, candidate) in routeDecision.fallbackChain.withIndex()) {
            val (providerId, modelId) = candidate
            val provider = providerRegistry.getProvider(providerId)
            if (provider == null) {
                trail.add("$providerId/$modelId: provider_not_registered")
                continue
            }

            for (attempt in 1..maxAttemptsPerStage) {
                try {
                    val stageRequest = baseRequest.copy(modelId = modelId)
                    val response = provider.generate(stageRequest)
                    val usedFallback = stageIndex > 0 || attempt > 1
                    if (usedFallback) {
                        trail.add("$providerId/$modelId: succeeded_on_attempt_$attempt")
                    }
                    return response.copy(
                        fallbackUsed = stageIndex > 0,
                        fallbackTrail = trail.toList()
                    )
                } catch (e: Throwable) {
                    lastError = e
                    trail.add("$providerId/$modelId(attempt=$attempt): ${e.javaClass.simpleName}: ${e.message?.take(120)}")
                    if (attempt < maxAttemptsPerStage && config.retryBackoffMs > 0) {
                        delay(config.retryBackoffMs * attempt)
                    }
                }
            }
        }

        throw RuntimeException(
            "All experimental providers failed. Trail: ${trail.joinToString(" -> ")}",
            lastError
        )
    }
}
