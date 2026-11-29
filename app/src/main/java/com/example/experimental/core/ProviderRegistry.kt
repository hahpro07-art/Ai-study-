package com.example.experimental.core

import com.example.experimental.config.ExperimentalConfig
import com.example.experimental.providers.ExperimentalAIProvider
import com.example.experimental.providers.ExperimentalModelCapabilities
import com.example.experimental.providers.ExperimentalModelHealth
import com.example.experimental.providers.ExtractiveOfflineProvider
import com.example.experimental.providers.OllamaProvider
import com.example.experimental.providers.OpenAICompatibleProvider
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe registry of experimental zero-mandatory-cost AI providers.
 *
 * Strictly forbids registering any paid or production Gemini provider so that the
 * experimental engine can never silently consume paid API quotas.
 */
class ProviderRegistry(
    private val configProvider: () -> ExperimentalConfig = { ExperimentalConfig.DEFAULT }
) {
    private val providers = ConcurrentHashMap<String, ExperimentalAIProvider>()

    init {
        register(OllamaProvider(configProvider))
        register(OpenAICompatibleProvider(configProvider))
        register(ExtractiveOfflineProvider(configProvider))
    }

    fun register(provider: ExperimentalAIProvider) {
        require(provider.getCapabilities().isZeroMandatoryCost) {
            "Provider '${provider.providerId}' is not marked as zero-mandatory-cost and cannot be registered in the experimental engine."
        }
        providers[provider.providerId] = provider
    }

    fun unregister(providerId: String) {
        providers.remove(providerId)
    }

    fun getProvider(providerId: String): ExperimentalAIProvider? = providers[providerId]

    fun listProviders(): List<ExperimentalAIProvider> = providers.values.toList()

    fun listCapabilities(): List<ExperimentalModelCapabilities> =
        providers.values.map { it.getCapabilities() }

    suspend fun checkAllHealth(): Map<String, ExperimentalModelHealth> {
        val report = LinkedHashMap<String, ExperimentalModelHealth>()
        for ((id, provider) in providers) {
            report[id] = provider.healthCheck()
        }
        return report
    }
}
