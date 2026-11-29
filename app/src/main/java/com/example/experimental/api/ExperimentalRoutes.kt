package com.example.experimental.api

import com.example.experimental.config.ExperimentalTaskKind
import com.example.experimental.core.ExperimentalAIManager
import com.example.experimental.documents.ExperimentalPDFExtractor
import com.example.experimental.evaluation.ExperimentalTestRunner
import com.example.experimental.providers.ExperimentalJsonHelper

data class ExperimentalApiRequest(
    val path: String,
    val method: String = "GET",
    val userId: String = "exp_developer",
    val bodyJson: String? = null
)

data class ExperimentalApiResponse(
    val statusCode: Int,
    val bodyJson: String
)

/**
 * Isolated Experimental API Namespace Dispatcher (Section 9).
 *
 * Exposes separate experimental routes without modifying or replacing any production route
 * or repository:
 * - `GET  /api/experimental-ai/health`
 * - `GET  /api/experimental-ai/models`
 * - `POST /api/experimental-ai/chat`
 * - `POST /api/experimental-ai/documents`
 * - `POST /api/experimental-ai/evaluate`
 *
 * Never called by the production app unless the developer explicitly invokes it from the
 * isolated Experimental AI Lab or test runner.
 */
class ExperimentalRoutes(
    private val aiManager: ExperimentalAIManager,
    private val testRunner: ExperimentalTestRunner = ExperimentalTestRunner(aiManager)
) {
    companion object {
        const val ROUTE_HEALTH = "/api/experimental-ai/health"
        const val ROUTE_MODELS = "/api/experimental-ai/models"
        const val ROUTE_CHAT = "/api/experimental-ai/chat"
        const val ROUTE_DOCUMENTS = "/api/experimental-ai/documents"
        const val ROUTE_EVALUATE = "/api/experimental-ai/evaluate"
    }

    suspend fun handle(request: ExperimentalApiRequest): ExperimentalApiResponse {
        val cleanPath = request.path.trim().removeSuffix("/")
        return try {
            when (cleanPath) {
                ROUTE_HEALTH -> handleHealth()
                ROUTE_MODELS -> handleModels()
                ROUTE_CHAT -> handleChat(request)
                ROUTE_DOCUMENTS -> handleDocuments(request)
                ROUTE_EVALUATE -> handleEvaluate(request)
                else -> ExperimentalApiResponse(
                    statusCode = 404,
                    bodyJson = """{"error":${ExperimentalJsonHelper.quote("Unknown experimental route: $cleanPath")}}"""
                )
            }
        } catch (e: IllegalStateException) {
            ExperimentalApiResponse(
                statusCode = 403,
                bodyJson = """{"error":${ExperimentalJsonHelper.quote(e.message ?: "Experimental AI Engine is disabled.")},"enabled":${aiManager.isEnabled()}}"""
            )
        } catch (e: Exception) {
            ExperimentalApiResponse(
                statusCode = 500,
                bodyJson = """{"error":${ExperimentalJsonHelper.quote("${e.javaClass.simpleName}: ${e.message}")}}"""
            )
        }
    }

    private suspend fun handleHealth(): ExperimentalApiResponse {
        val healthMap = aiManager.checkProvidersHealth()
        val providersJson = healthMap.entries.joinToString(",") { (id, health) ->
            val modelsJson = health.availableModels.joinToString(",") { ExperimentalJsonHelper.quote(it) }
            """{"providerId":${ExperimentalJsonHelper.quote(id)},"endpoint":${ExperimentalJsonHelper.quote(health.endpoint)},"status":${ExperimentalJsonHelper.quote(health.status.name)},"latencyMs":${health.latencyMs},"message":${ExperimentalJsonHelper.quote(health.message)},"availableModels":[$modelsJson]}"""
        }
        val body = """{"enabled":${aiManager.isEnabled()},"defaultProvider":${ExperimentalJsonHelper.quote(aiManager.currentConfig.defaultProviderId)},"allowRemote":${aiManager.currentConfig.allowRemoteEndpoints},"providers":[$providersJson]}"""
        return ExperimentalApiResponse(statusCode = 200, bodyJson = body)
    }

    private fun handleModels(): ExperimentalApiResponse {
        val models = aiManager.listRegisteredModels()
        val modelsJson = models.joinToString(",") { m ->
            """{"modelId":${ExperimentalJsonHelper.quote(m.modelId)},"ollamaTag":${ExperimentalJsonHelper.quote(m.ollamaTag)},"family":${ExperimentalJsonHelper.quote(m.family.displayName)},"parameterCountBillions":${m.parameterCountBillions},"quantization":${ExperimentalJsonHelper.quote(m.quantization)},"minRamMb":${m.minRamMb},"contextWindowTokens":${m.contextWindowTokens},"licenseName":${ExperimentalJsonHelper.quote(m.licenseName)},"commercialUsePermitted":${m.commercialUsePermitted},"supportsArabicScientificProse":${m.supportsArabicScientificProse},"supportsStructuredJson":${m.supportsStructuredJson},"notes":${ExperimentalJsonHelper.quote(m.notes)}}"""
        }
        return ExperimentalApiResponse(
            statusCode = 200,
            bodyJson = """{"models":[$modelsJson]}"""
        )
    }

    private suspend fun handleChat(request: ExperimentalApiRequest): ExperimentalApiResponse {
        val rawBody = request.bodyJson.orEmpty()
        val prompt = ExperimentalJsonHelper.extractStringField(rawBody, "prompt").trim()
        if (prompt.isEmpty()) {
            return ExperimentalApiResponse(
                statusCode = 400,
                bodyJson = """{"error":"Missing 'prompt' field."}"""
            )
        }
        val documentId = ExperimentalJsonHelper.extractStringField(rawBody, "documentId").takeIf { it.isNotBlank() }
        val providerId = ExperimentalJsonHelper.extractStringField(rawBody, "providerId").takeIf { it.isNotBlank() }
        val modelId = ExperimentalJsonHelper.extractStringField(rawBody, "modelId").takeIf { it.isNotBlank() }
        val languageCode = ExperimentalJsonHelper.extractStringField(rawBody, "languageCode", "ar")
        val taskKindStr = ExperimentalJsonHelper.extractStringField(
            rawBody,
            "taskKind",
            ExperimentalTaskKind.SCIENTIFIC_EXPLANATION.name
        )
        val taskKind = runCatching { ExperimentalTaskKind.valueOf(taskKindStr) }
            .getOrDefault(ExperimentalTaskKind.SCIENTIFIC_EXPLANATION)

        val response = aiManager.ask(
            userId = request.userId,
            prompt = prompt,
            documentId = documentId,
            taskKind = taskKind,
            preferredProviderId = providerId,
            preferredModelId = modelId,
            languageCode = languageCode
        )

        val citationsJson = response.citations.joinToString(",") { c ->
            """{"documentId":${ExperimentalJsonHelper.quote(c.documentId)},"documentName":${ExperimentalJsonHelper.quote(c.documentName)},"pageNumber":${c.pageNumber},"exactQuote":${ExperimentalJsonHelper.quote(c.exactQuote)},"verifiedInSource":${c.verifiedInSource}}"""
        }
        val warningsJson = response.validationWarnings.joinToString(",") { ExperimentalJsonHelper.quote(it) }
        val trailJson = response.fallbackTrail.joinToString(",") { ExperimentalJsonHelper.quote(it) }

        val out = """{"providerId":${ExperimentalJsonHelper.quote(response.providerId)},"modelId":${ExperimentalJsonHelper.quote(response.modelId)},"text":${ExperimentalJsonHelper.quote(response.text)},"latencyMs":${response.latencyMs},"fromCache":${response.fromCache},"fallbackUsed":${response.fallbackUsed},"fallbackTrail":[$trailJson],"citations":[$citationsJson],"validationWarnings":[$warningsJson]}"""
        return ExperimentalApiResponse(statusCode = 200, bodyJson = out)
    }

    private fun handleDocuments(request: ExperimentalApiRequest): ExperimentalApiResponse {
        val rawBody = request.bodyJson.orEmpty()
        val documentId = ExperimentalJsonHelper.extractStringField(
            rawBody,
            "documentId",
            "exp_doc_${System.currentTimeMillis()}"
        )
        val documentName = ExperimentalJsonHelper.extractStringField(
            rawBody,
            "documentName",
            "Experimental_Document.pdf"
        )

        val rawPages = LinkedHashMap<Int, String>()
        val pageEntryRegex = Regex(""""(\d+)"\s*:\s*"((?:\\.|[^"\\])*)"""")
        val pagesSection = rawBody.substringAfter("\"pages\"", "")
        for (m in pageEntryRegex.findAll(pagesSection)) {
            val pageNum = m.groupValues[1].toIntOrNull() ?: continue
            val pageText = ExperimentalJsonHelper.unescape(m.groupValues[2])
            rawPages[pageNum] = pageText
        }

        val parsed = ExperimentalPDFExtractor.extractFromRawPages(
            documentId = documentId,
            documentName = documentName,
            rawPages = rawPages
        )
        val chunks = aiManager.indexDocumentForExperiment(
            userId = request.userId,
            parsedDocument = parsed
        )

        return ExperimentalApiResponse(
            statusCode = 200,
            bodyJson = """{"documentId":${ExperimentalJsonHelper.quote(documentId)},"documentName":${ExperimentalJsonHelper.quote(documentName)},"totalPages":${parsed.totalPages},"indexedChunks":${chunks.size}}"""
        )
    }

    private suspend fun handleEvaluate(request: ExperimentalApiRequest): ExperimentalApiResponse {
        val rawBody = request.bodyJson.orEmpty()
        val providerId = ExperimentalJsonHelper.extractStringField(rawBody, "providerId").takeIf { it.isNotBlank() }
        val modelId = ExperimentalJsonHelper.extractStringField(rawBody, "modelId").takeIf { it.isNotBlank() }

        val summary = testRunner.runBenchmarkSuite(
            userId = request.userId,
            preferredProviderId = providerId,
            preferredModelId = modelId
        )

        val casesJson = summary.caseResults.joinToString(",") { c ->
            """{"testCaseId":${ExperimentalJsonHelper.quote(c.testCaseId)},"title":${ExperimentalJsonHelper.quote(c.title)},"providerId":${ExperimentalJsonHelper.quote(c.providerId)},"modelId":${ExperimentalJsonHelper.quote(c.modelId)},"factualAccuracy":${c.factualAccuracy},"terminologyCoverage":${c.terminologyCoverage},"multiStepReasoningScore":${c.multiStepReasoningScore},"citationCorrectness":${c.citationCorrectness},"hallucinationRate":${c.hallucinationRate},"retrievalPrecision":${c.retrievalPrecision},"retrievalRecall":${c.retrievalRecall},"compositeQualityScore":${c.compositeQualityScore},"latencyMs":${c.latencyMs},"recoveredViaFallback":${c.recoveredViaFallback}}"""
        }
        val limitationsJson = summary.limitationsReport.joinToString(",") { ExperimentalJsonHelper.quote(it) }

        val out = """{"totalCases":${summary.totalCases},"averageFactualAccuracy":${summary.averageFactualAccuracy},"averageTerminologyCoverage":${summary.averageTerminologyCoverage},"averageMultiStepReasoning":${summary.averageMultiStepReasoning},"averageCitationCorrectness":${summary.averageCitationCorrectness},"averageHallucinationRate":${summary.averageHallucinationRate},"averageRetrievalPrecision":${summary.averageRetrievalPrecision},"averageRetrievalRecall":${summary.averageRetrievalRecall},"averageLatencyMs":${summary.averageLatencyMs},"fallbackRecoveryCount":${summary.fallbackRecoveryCount},"cases":[$casesJson],"limitationsReport":[$limitationsJson]}"""

        return ExperimentalApiResponse(statusCode = 200, bodyJson = out)
    }
}

