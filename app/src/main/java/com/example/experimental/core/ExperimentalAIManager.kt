package com.example.experimental.core

import com.example.experimental.config.ExperimentalConfig
import com.example.experimental.config.ExperimentalModelDescriptor
import com.example.experimental.config.ExperimentalModelRegistry
import com.example.experimental.config.ExperimentalTaskKind
import com.example.experimental.documents.ExperimentalDocumentChunk
import com.example.experimental.documents.ExperimentalEmbeddingManager
import com.example.experimental.documents.ExperimentalPDFExtractor
import com.example.experimental.documents.ExperimentalParsedDocument
import com.example.experimental.documents.ExperimentalRetrievalEngine
import com.example.experimental.documents.ExperimentalSemanticChunker
import com.example.experimental.memory.ExperimentalCache
import com.example.experimental.memory.ExperimentalMemory
import com.example.experimental.providers.ExperimentalAIRequest
import com.example.experimental.providers.ExperimentalAIResponse
import com.example.experimental.providers.ExperimentalChatMessage
import com.example.experimental.providers.ExperimentalModelHealth
import java.io.File

/**
 * Top-level orchestrator for the ScholarAI Experimental Independent AI Engine.
 *
 * Strict Isolation Guarantees:
 * - Disabled by default (`config.enabled == false`).
 * - Never touches production `StudyAiService`, `StudyLocalDatabase`, or Firebase collections.
 * - Uses its own isolated [ExperimentalMemory], [ExperimentalCache], [ProviderRegistry],
 *   [ModelRouter], [FallbackManager], and [ExperimentalRetrievalEngine].
 */
class ExperimentalAIManager(
    initialConfig: ExperimentalConfig = ExperimentalConfig.DEFAULT,
    storageRootDir: File? = null,
    customProviderRegistry: ProviderRegistry? = null,
    val embeddingManager: ExperimentalEmbeddingManager = ExperimentalEmbeddingManager(),
    val retrievalEngine: ExperimentalRetrievalEngine = ExperimentalRetrievalEngine(embeddingManager),
    val cache: ExperimentalCache = ExperimentalCache()
) {
    @Volatile
    var currentConfig: ExperimentalConfig = initialConfig
        private set

    val providerRegistry: ProviderRegistry = customProviderRegistry ?: ProviderRegistry { currentConfig }

    val memory: ExperimentalMemory = ExperimentalMemory(
        storageRootDir = storageRootDir,
        namespaceProvider = { currentConfig.storageNamespace }
    )

    val modelRouter: ModelRouter = ModelRouter { currentConfig }
    val fallbackManager: FallbackManager = FallbackManager(providerRegistry) { currentConfig }

    fun updateConfig(newConfig: ExperimentalConfig) {
        currentConfig = newConfig
    }

    fun isEnabled(): Boolean = currentConfig.enabled

    fun listRegisteredModels(): List<ExperimentalModelDescriptor> =
        ExperimentalModelRegistry.listModels()

    suspend fun checkProvidersHealth(): Map<String, ExperimentalModelHealth> {
        return providerRegistry.checkAllHealth()
    }

    /**
     * Indexes a document in read-only mode into the isolated experimental index for [userId].
     */
    fun indexDocumentForExperiment(
        userId: String,
        parsedDocument: ExperimentalParsedDocument
    ): List<ExperimentalDocumentChunk> {
        requireEnabled()
        val chunks = ExperimentalSemanticChunker.chunkDocument(
            document = parsedDocument,
            targetChunkChars = currentConfig.chunkTargetChars,
            overlapChars = currentConfig.chunkOverlapChars
        )
        val embeddedChunks = chunks.map { chunk ->
            val vec = cache.getOrComputeEmbedding(chunk.chunkId) {
                embeddingManager.embedText(chunk.text)
            }
            chunk.copy(embedding = vec)
        }
        memory.saveDocumentChunks(userId = userId, documentId = parsedDocument.documentId, chunks = embeddedChunks)
        return embeddedChunks
    }

    /**
     * Extracts a PDF file in read-only mode and indexes its chunks into isolated experimental storage.
     */
    fun indexPdfFileForExperiment(
        userId: String,
        documentId: String,
        pdfFile: File
    ): List<ExperimentalDocumentChunk> {
        requireEnabled()
        val parsed = ExperimentalPDFExtractor.extractFromPdfFile(
            pdfFile = pdfFile,
            documentId = documentId
        )
        return indexDocumentForExperiment(userId = userId, parsedDocument = parsed)
    }

    /**
     * Executes an experimental AI request with optional document retrieval, caching,
     * model routing, fallback recovery, and citation verification.
     */
    suspend fun ask(
        userId: String,
        prompt: String,
        documentId: String? = null,
        taskKind: ExperimentalTaskKind = ExperimentalTaskKind.SCIENTIFIC_EXPLANATION,
        preferredProviderId: String? = null,
        preferredModelId: String? = null,
        languageCode: String = "ar",
        requireStructuredJson: Boolean = false,
        useCache: Boolean = true
    ): ExperimentalAIResponse {
        requireEnabled()
        require(userId.isNotBlank()) { "userId is required for experimental user isolation." }

        val indexedChunks = if (!documentId.isNullOrBlank()) {
            memory.getDocumentChunks(userId = userId, documentId = documentId)
        } else {
            memory.getAllUserChunks(userId = userId)
        }

        val retrievedPassages = if (indexedChunks.isNotEmpty()) {
            retrievalEngine.retrieveTopK(
                query = prompt,
                chunks = indexedChunks,
                topK = currentConfig.maxContextChunks
            )
        } else {
            emptyList()
        }

        val route = modelRouter.selectRoute(
            prompt = prompt,
            taskKind = taskKind,
            preferredProviderId = preferredProviderId,
            preferredModelId = preferredModelId,
            languageCode = languageCode
        )

        val cacheKey = buildString {
            append(userId).append('|')
            append(documentId.orEmpty()).append('|')
            append(route.primaryProviderId).append('|')
            append(route.selectedModel.modelId).append('|')
            append(taskKind.name).append('|')
            append(requireStructuredJson).append('|')
            append(prompt.trim())
        }

        if (useCache) {
            cache.getResponse(cacheKey)?.let { cached ->
                return cached.copy(fromCache = true)
            }
        }

        val systemInstruction = ExperimentalPromptBuilder.buildSystemInstruction(
            taskKind = taskKind,
            languageCode = languageCode,
            requireStructuredJson = requireStructuredJson
        )
        val augmentedPrompt = ExperimentalPromptBuilder.buildUserPromptWithContext(
            userQuery = prompt,
            passages = retrievedPassages,
            languageCode = languageCode
        )
        val history = memory.getConversationHistory(userId = userId, sessionId = documentId ?: "default")
            .takeLast(6)

        val request = ExperimentalAIRequest(
            prompt = augmentedPrompt,
            systemInstruction = systemInstruction,
            modelId = route.selectedModel.modelId,
            taskKind = taskKind,
            languageCode = languageCode,
            contextPassages = retrievedPassages,
            conversationHistory = history,
            requireStructuredJson = requireStructuredJson,
            timeoutMs = currentConfig.readTimeoutMs
        )

        val rawResponse = fallbackManager.executeWithFallback(
            baseRequest = request,
            routeDecision = route
        )

        val validatedResponse = ExperimentalResponseValidator.validateAndEnrich(
            rawResponse = rawResponse,
            sourcePassages = retrievedPassages
        )

        memory.appendConversationTurn(
            userId = userId,
            sessionId = documentId ?: "default",
            userMessage = ExperimentalChatMessage(role = "user", content = prompt),
            assistantMessage = ExperimentalChatMessage(role = "assistant", content = validatedResponse.text)
        )

        if (useCache) {
            cache.putResponse(cacheKey, validatedResponse)
        }

        return validatedResponse
    }

    /**
     * Purges all experimental data (conversations, document indexes, embeddings, and caches)
     * without affecting any production database or user files.
     */
    fun purgeAllExperimentalData() {
        memory.clearAllExperimentalData()
        cache.clearAll()
    }

    private fun requireEnabled() {
        if (!currentConfig.enabled) {
            throw IllegalStateException(
                "Experimental AI Engine is disabled by default (EXPERIMENTAL_AI_ENABLED=false). " +
                    "Enable it explicitly in ExperimentalConfig to run experimental operations."
            )
        }
    }
}
