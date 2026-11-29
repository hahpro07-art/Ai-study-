package com.example.experimental

import com.example.experimental.config.ExperimentalConfig
import com.example.experimental.config.ExperimentalModelFamily
import com.example.experimental.config.ExperimentalModelRegistry
import com.example.experimental.config.ExperimentalTaskKind
import com.example.experimental.core.ExperimentalAIManager
import com.example.experimental.core.FallbackManager
import com.example.experimental.core.ModelRouter
import com.example.experimental.core.ProviderRegistry
import com.example.experimental.providers.ExperimentalAIRequest
import com.example.experimental.providers.ExperimentalHealthStatus
import com.example.experimental.providers.ExperimentalHttpResponse
import com.example.experimental.providers.ExperimentalSourcePassage
import com.example.experimental.providers.OllamaProvider
import com.example.experimental.providers.OpenAICompatibleProvider
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExperimentalProviderAndFallbackTest {

    @Test
    fun experimentalEngineIsDisabledByDefaultAndBlocksExecutionUntilExplicitlyEnabled() = runBlocking {
        val defaultConfig = ExperimentalConfig.DEFAULT
        assertFalse(defaultConfig.enabled)
        assertFalse(defaultConfig.allowRemoteEndpoints)
        assertEquals(ExperimentalConfig.PROVIDER_OLLAMA, defaultConfig.defaultProviderId)

        val manager = ExperimentalAIManager(initialConfig = defaultConfig)
        assertFalse(manager.isEnabled())

        var blockedExceptionThrown = false
        try {
            manager.ask(
                userId = "student_1",
                prompt = "Explain resting membrane potential."
            )
        } catch (e: IllegalStateException) {
            blockedExceptionThrown = true
            assertTrue(e.message.orEmpty().contains("disabled", ignoreCase = true))
        }
        assertTrue("Expected ExperimentalAIManager.ask to fail when disabled by default", blockedExceptionThrown)
    }

    @Test
    fun endpointPrivacyGuardAllowsLocalLoopbackAndBlocksUnauthorizedRemoteDocumentUploads() {
        val enabledLocalOnly = ExperimentalConfig(
            enabled = true,
            allowRemoteEndpoints = false,
            explicitUserConsentForRemoteDocuments = false
        )

        // Localhost, 127.0.0.1, and Android Emulator 10.0.2.2 are permitted
        assertTrue(enabledLocalOnly.isEndpointPermitted("http://127.0.0.1:11434", includesDocumentContent = true).allowed)
        assertTrue(enabledLocalOnly.isEndpointPermitted("http://localhost:11434", includesDocumentContent = true).allowed)
        assertTrue(enabledLocalOnly.isEndpointPermitted("http://10.0.2.2:11434", includesDocumentContent = true).allowed)

        // Remote URL is blocked when allowRemoteEndpoints = false
        val remoteAttempt = enabledLocalOnly.isEndpointPermitted("https://remote-llm.example.org", includesDocumentContent = false)
        assertFalse(remoteAttempt.allowed)

        // Even if allowRemoteEndpoints = true, uploading private document passages without explicitUserConsentForRemoteDocuments = true is blocked
        val remoteWithoutDocConsent = ExperimentalConfig(
            enabled = true,
            allowRemoteEndpoints = true,
            explicitUserConsentForRemoteDocuments = false
        )
        assertTrue(remoteWithoutDocConsent.isEndpointPermitted("https://remote-llm.example.org", includesDocumentContent = false).allowed)
        assertFalse(remoteWithoutDocConsent.isEndpointPermitted("https://remote-llm.example.org", includesDocumentContent = true).allowed)
    }

    @Test
    fun modelRouterSelectsAppropriateOpenWeightCandidateBasedOnRamAndLanguage() {
        val highRamConfig = ExperimentalConfig(enabled = true, maxAvailableRamMbHint = 8_192)
        val router8Gb = ModelRouter { highRamConfig }

        // Arabic scientific explanation on 8GB RAM -> selects Qwen 2.5 7B or Gemma 2 9B (Tier 5 bilingual)
        val arabicDecision = router8Gb.selectRoute(
            prompt = "اشرح آلية عمل مضخة الصوديوم والبوتاسيوم Na+/K+ ATPase وجهد الغشاء",
            taskKind = ExperimentalTaskKind.SCIENTIFIC_EXPLANATION,
            languageCode = "ar"
        )
        assertTrue(arabicDecision.selectedModel.supportsArabicScientificProse)
        assertEquals(5, arabicDecision.selectedModel.scientificReasoningTier)

        // Low-RAM machine (3.6 GB RAM) + English STEM query -> fits Phi-3.5 Mini or Qwen 2.5 3B
        val lowRamConfig = ExperimentalConfig(enabled = true, maxAvailableRamMbHint = 3_600)
        val routerLowRam = ModelRouter { lowRamConfig }
        val englishLowRamDecision = routerLowRam.selectRoute(
            prompt = "Calculate the equilibrium potential for K+ using the Nernst equation.",
            taskKind = ExperimentalTaskKind.SCIENTIFIC_EXPLANATION,
            languageCode = "en"
        )
        assertTrue(englishLowRamDecision.selectedModel.minRamMb <= 3_600)
        assertTrue(
            englishLowRamDecision.selectedModel.family in setOf(
                ExperimentalModelFamily.PHI,
                ExperimentalModelFamily.QWEN
            )
        )
    }

    @Test
    fun ollamaAndOpenAiCompatibleProvidersGenerateStreamAndCheckHealthWithMockTransport() = runBlocking {
        val activeConfig = ExperimentalConfig(enabled = true)

        val mockOllama = OllamaProvider(
            configProvider = { activeConfig },
            transport = { req ->
                when {
                    req.url.endsWith("/api/tags") -> ExperimentalHttpResponse(
                        statusCode = 200,
                        body = """{"models":[{"name":"qwen2.5:7b"},{"name":"gemma2:9b"},{"name":"phi3.5:3.8b"}]}"""
                    )
                    req.url.endsWith("/api/chat") && req.body.orEmpty().contains("\"stream\":true") -> ExperimentalHttpResponse(
                        statusCode = 200,
                        body = """
                            {"message":{"content":"The resting membrane potential "},"done":false}
                            {"message":{"content":"is -70 mV [Bio.pdf - page 1 | \"-70 mV\"]."},"done":true}
                        """.trimIndent()
                    )
                    req.url.endsWith("/api/chat") -> ExperimentalHttpResponse(
                        statusCode = 200,
                        body = """{"message":{"content":"Na+/K+ ATPase pumps 3 Na+ out and 2 K+ in [Bio.pdf - page 2 | \"3 Na+ ions out\"]."},"prompt_eval_count":42,"eval_count":18}"""
                    )
                    else -> ExperimentalHttpResponse(statusCode = 404, body = "Not found")
                }
            }
        )

        val health = mockOllama.healthCheck()
        assertEquals(ExperimentalHealthStatus.HEALTHY, health.status)
        assertEquals(3, health.availableModels.size)

        val genResp = mockOllama.generate(
            ExperimentalAIRequest(
                prompt = "How does Na+/K+ pump work?",
                modelId = ExperimentalModelRegistry.QWEN_2_5_7B_Q4.modelId
            )
        )
        assertTrue(genResp.text.contains("3 Na+ out"))
        assertEquals(42, genResp.promptTokensEstimate)

        val streamChunks = mockOllama.stream(
            ExperimentalAIRequest(
                prompt = "Stream RMP",
                modelId = ExperimentalModelRegistry.QWEN_2_5_7B_Q4.modelId
            )
        ).toList()
        assertEquals(2, streamChunks.size)
        assertTrue(streamChunks.last().isDone)

        val mockOpenAiCompat = OpenAICompatibleProvider(
            configProvider = { activeConfig },
            transport = { req ->
                when {
                    req.url.endsWith("/v1/models") -> ExperimentalHttpResponse(
                        statusCode = 200,
                        body = """{"data":[{"id":"qwen2.5-7b-instruct"}]}"""
                    )
                    req.url.endsWith("/v1/chat/completions") -> ExperimentalHttpResponse(
                        statusCode = 200,
                        body = """{"choices":[{"message":{"content":"Depolarization reaches +30 mV [Bio.pdf - page 4 | \"+30 mV\"]."}}],"usage":{"prompt_tokens":30,"completion_tokens":14}}"""
                    )
                    else -> ExperimentalHttpResponse(statusCode = 404, body = "")
                }
            }
        )
        val openAiHealth = mockOpenAiCompat.healthCheck()
        assertEquals(ExperimentalHealthStatus.HEALTHY, openAiHealth.status)
        val openAiResp = mockOpenAiCompat.generate(ExperimentalAIRequest(prompt = "Depolarization peak?"))
        assertTrue(openAiResp.text.contains("+30 mV"))
    }

    @Test
    fun fallbackManagerRecoversAutomaticallyWhenOllamaDaemonIsOffline() = runBlocking {
        val activeConfig = ExperimentalConfig(
            enabled = true,
            maxRetriesPerProvider = 0,
            retryBackoffMs = 1L,
            enableOfflineExtractiveFallback = true
        )
        val registry = ProviderRegistry { activeConfig }
        // Register an Ollama provider whose daemon is offline
        registry.register(
            OllamaProvider(
                configProvider = { activeConfig },
                transport = { throw java.net.ConnectException("Connection refused to 127.0.0.1:11434") }
            )
        )
        // Register an OpenAI-compatible provider that is also offline
        registry.register(
            OpenAICompatibleProvider(
                configProvider = { activeConfig },
                transport = { throw java.net.ConnectException("Connection refused to 127.0.0.1:8080") }
            )
        )

        val router = ModelRouter { activeConfig }
        val fallbackManager = FallbackManager(registry) { activeConfig }

        val route = router.selectRoute(
            prompt = "Why is the resting membrane potential -70 mV?",
            taskKind = ExperimentalTaskKind.SCIENTIFIC_EXPLANATION,
            preferredProviderId = ExperimentalConfig.PROVIDER_OLLAMA,
            languageCode = "en"
        )

        val passage = ExperimentalSourcePassage(
            documentId = "doc_phys",
            documentName = "Physiology.pdf",
            pageNumber = 1,
            chunkId = "doc_phys_p1_c1",
            sectionHeading = "Resting Membrane Potential",
            text = "The Resting Membrane Potential (RMP) of an inactive neuron is approximately -70 mV because the inside of the cell is negative compared to the outside.",
            relevanceScore = 0.92
        )

        val response = fallbackManager.executeWithFallback(
            baseRequest = ExperimentalAIRequest(
                prompt = "Why is the resting membrane potential -70 mV?",
                languageCode = "en",
                contextPassages = listOf(passage)
            ),
            routeDecision = route
        )

        assertNotNull(response)
        assertTrue("Expected fallbackUsed=true when primary Ollama is down", response.fallbackUsed)
        assertEquals(ExperimentalConfig.PROVIDER_EXTRACTIVE_OFFLINE, response.providerId)
        assertTrue(response.text.contains("-70 mV"))
        assertTrue(response.fallbackTrail.isNotEmpty())
    }
}
