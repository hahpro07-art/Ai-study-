package com.example.experimental.providers

import com.example.experimental.config.ExperimentalTaskKind
import kotlinx.coroutines.flow.Flow

/**
 * Isolated types and provider contract for the ScholarAI Experimental Independent AI Engine.
 * Avoids any naming or package collision with production `StudyAiService` or `GeminiModelCatalog`.
 */
data class ExperimentalSourcePassage(
    val documentId: String,
    val documentName: String,
    val pageNumber: Int,
    val chunkId: String,
    val sectionHeading: String = "",
    val text: String,
    val relevanceScore: Double = 0.0
)

data class ExperimentalAIRequest(
    val prompt: String,
    val systemInstruction: String = "",
    val modelId: String = "qwen2.5:7b-instruct-q4_K_M",
    val taskKind: ExperimentalTaskKind = ExperimentalTaskKind.SCIENTIFIC_EXPLANATION,
    val languageCode: String = "ar",
    val contextPassages: List<ExperimentalSourcePassage> = emptyList(),
    val conversationHistory: List<ExperimentalChatMessage> = emptyList(),
    val temperature: Double = 0.2,
    val maxTokens: Int = 1024,
    val requireStructuredJson: Boolean = false,
    val timeoutMs: Int = 45_000
)

data class ExperimentalChatMessage(
    val role: String, // "user", "assistant", "system"
    val content: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class ExperimentalCitationRef(
    val documentId: String,
    val documentName: String,
    val pageNumber: Int,
    val exactQuote: String,
    val verifiedInSource: Boolean
)

data class ExperimentalAIResponse(
    val providerId: String,
    val modelId: String,
    val text: String,
    val citations: List<ExperimentalCitationRef> = emptyList(),
    val latencyMs: Long = 0L,
    val promptTokensEstimate: Int = 0,
    val completionTokensEstimate: Int = 0,
    val fromCache: Boolean = false,
    val fallbackUsed: Boolean = false,
    val fallbackTrail: List<String> = emptyList(),
    val validationWarnings: List<String> = emptyList()
)

data class ExperimentalAIStreamChunk(
    val providerId: String,
    val modelId: String,
    val deltaText: String,
    val isDone: Boolean = false,
    val latencyMs: Long = 0L
)

enum class ExperimentalHealthStatus {
    HEALTHY,
    DEGRADED,
    UNAVAILABLE,
    BLOCKED_BY_POLICY
}

data class ExperimentalModelHealth(
    val providerId: String,
    val endpoint: String,
    val status: ExperimentalHealthStatus,
    val availableModels: List<String> = emptyList(),
    val latencyMs: Long = 0L,
    val message: String = ""
)

data class ExperimentalModelCapabilities(
    val providerId: String,
    val displayName: String,
    val supportsTextGeneration: Boolean = true,
    val supportsQuestionAnswering: Boolean = true,
    val supportsSummarization: Boolean = true,
    val supportsScientificExplanation: Boolean = true,
    val supportsStructuredOutput: Boolean = true,
    val supportsStreaming: Boolean = true,
    val supportsEmbeddings: Boolean = false,
    val requiresNetworkDaemon: Boolean = true,
    val isZeroMandatoryCost: Boolean = true,
    val supportedModelFamilies: List<String> = listOf("Qwen", "Gemma", "Phi")
)

/**
 * Core provider contract matching Section 5 of the specification, adapted idiomatically
 * for Kotlin Coroutines (`suspend fun` and `Flow<ExperimentalAIStreamChunk>`).
 */
interface ExperimentalAIProvider {
    val providerId: String

    suspend fun generate(request: ExperimentalAIRequest): ExperimentalAIResponse

    fun stream(request: ExperimentalAIRequest): Flow<ExperimentalAIStreamChunk>

    suspend fun healthCheck(): ExperimentalModelHealth

    fun getCapabilities(): ExperimentalModelCapabilities
}
