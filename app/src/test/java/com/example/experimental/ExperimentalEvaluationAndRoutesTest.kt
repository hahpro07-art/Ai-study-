package com.example.experimental

import com.example.experimental.api.ExperimentalApiRequest
import com.example.experimental.api.ExperimentalRoutes
import com.example.experimental.config.ExperimentalConfig
import com.example.experimental.core.ExperimentalAIManager
import com.example.experimental.evaluation.ExperimentalTestRunner
import com.example.experimental.providers.ExperimentalJsonHelper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExperimentalEvaluationAndRoutesTest {

    @Test
    fun experimentalBenchmarkRunnerEvaluatesScientificCorpusWithZeroFabricatedCitations() = runBlocking {
        val config = ExperimentalConfig(
            enabled = true,
            defaultProviderId = ExperimentalConfig.PROVIDER_EXTRACTIVE_OFFLINE,
            enableOfflineExtractiveFallback = true
        )
        val manager = ExperimentalAIManager(initialConfig = config)
        val runner = ExperimentalTestRunner(manager)

        val summary = runner.runBenchmarkSuite(
            userId = "benchmark_user",
            preferredProviderId = ExperimentalConfig.PROVIDER_EXTRACTIVE_OFFLINE
        )

        assertEquals(3, summary.totalCases)
        assertTrue("Expected retrieval recall >= 0.90, got ${summary.averageRetrievalRecall}", summary.averageRetrievalRecall >= 0.90)
        assertTrue("Expected factual accuracy >= 0.80, got ${summary.averageFactualAccuracy}", summary.averageFactualAccuracy >= 0.80)
        assertTrue("Expected terminology coverage >= 0.80, got ${summary.averageTerminologyCoverage}", summary.averageTerminologyCoverage >= 0.80)
        assertEquals("Expected 100% verified citation correctness", 1.0, summary.averageCitationCorrectness, 0.01)
        assertEquals("Expected 0% hallucination rate", 0.0, summary.averageHallucinationRate, 0.01)
        assertTrue(summary.limitationsReport.isNotEmpty())
    }

    @Test
    fun isolatedExperimentalApiRoutesHandleHealthModelsDocumentsChatAndEvaluate() = runBlocking {
        val manager = ExperimentalAIManager(
            initialConfig = ExperimentalConfig(
                enabled = true,
                defaultProviderId = ExperimentalConfig.PROVIDER_EXTRACTIVE_OFFLINE
            )
        )
        val routes = ExperimentalRoutes(manager)

        // 1. GET /api/experimental-ai/health
        val healthResp = routes.handle(ExperimentalApiRequest(path = ExperimentalRoutes.ROUTE_HEALTH))
        assertEquals(200, healthResp.statusCode)
        assertTrue(ExperimentalJsonHelper.extractBooleanField(healthResp.bodyJson, "enabled"))
        assertTrue(healthResp.bodyJson.contains("ollama"))

        // 2. GET /api/experimental-ai/models
        val modelsResp = routes.handle(ExperimentalApiRequest(path = ExperimentalRoutes.ROUTE_MODELS))
        assertEquals(200, modelsResp.statusCode)
        val modelIds = ExperimentalJsonHelper.extractAllStringValues(modelsResp.bodyJson, "modelId")
        assertTrue(modelIds.size >= 5)

        // 3. POST /api/experimental-ai/documents
        val docBody = """
            {
              "documentId": "route_test_doc",
              "documentName": "Physiology_Ch1.pdf",
              "pages": {
                "1": "Resting membrane potential is -70 mV due to K+ leak channels and Na+/K+ ATPase.",
                "2": "Fixed anions inside the cell cannot cross the plasma membrane."
              }
            }
        """.trimIndent()
        val docResp = routes.handle(
            ExperimentalApiRequest(
                path = ExperimentalRoutes.ROUTE_DOCUMENTS,
                method = "POST",
                userId = "route_tester",
                bodyJson = docBody
            )
        )
        assertEquals(200, docResp.statusCode)
        assertEquals(2, ExperimentalJsonHelper.extractIntField(docResp.bodyJson, "totalPages"))

        // 4. POST /api/experimental-ai/chat
        val chatBody = """
            {
              "documentId": "route_test_doc",
              "providerId": "${ExperimentalConfig.PROVIDER_EXTRACTIVE_OFFLINE}",
              "languageCode": "en",
              "prompt": "What is the resting membrane potential and why?"
            }
        """.trimIndent()
        val chatResp = routes.handle(
            ExperimentalApiRequest(
                path = ExperimentalRoutes.ROUTE_CHAT,
                method = "POST",
                userId = "route_tester",
                bodyJson = chatBody
            )
        )
        assertEquals(200, chatResp.statusCode)
        val chatText = ExperimentalJsonHelper.extractStringField(chatResp.bodyJson, "text")
        assertTrue(chatText.contains("-70 mV"))
        assertTrue(chatResp.bodyJson.contains("verifiedInSource"))

        // 5. POST /api/experimental-ai/evaluate
        val evalResp = routes.handle(
            ExperimentalApiRequest(
                path = ExperimentalRoutes.ROUTE_EVALUATE,
                method = "POST",
                userId = "route_tester",
                bodyJson = """{"providerId":"${ExperimentalConfig.PROVIDER_EXTRACTIVE_OFFLINE}"}"""
            )
        )
        assertEquals(200, evalResp.statusCode)
        assertEquals(3, ExperimentalJsonHelper.extractIntField(evalResp.bodyJson, "totalCases"))
    }
}

