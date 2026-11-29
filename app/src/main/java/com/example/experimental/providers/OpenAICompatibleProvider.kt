package com.example.experimental.providers

import com.example.experimental.config.ExperimentalConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * OpenAI-Compatible Local / Self-Hosted Inference Provider (`/v1/chat/completions`, `/v1/models`).
 *
 * Works with open-source zero-cost inference servers such as:
 * - `llama-server` (`llama.cpp`)
 * - `LM Studio` local server
 * - `vLLM`
 * - `LocalAI`
 *
 * Enforces the same local loopback & privacy policy via [ExperimentalConfig.isEndpointPermitted].
 */
class OpenAICompatibleProvider(
    private val configProvider: () -> ExperimentalConfig = { ExperimentalConfig.DEFAULT },
    private val transport: ExperimentalHttpTransport = DefaultUrlConnectionTransport
) : ExperimentalAIProvider {

    override val providerId: String = ExperimentalConfig.PROVIDER_OPENAI_COMPATIBLE

    override suspend fun generate(request: ExperimentalAIRequest): ExperimentalAIResponse =
        withContext(Dispatchers.IO) {
            val config = configProvider()
            val baseUrl = config.openAiCompatibleBaseUrl.trimEnd('/')
            val permission = config.isEndpointPermitted(
                url = baseUrl,
                includesDocumentContent = request.contextPassages.isNotEmpty()
            )
            if (!permission.allowed) {
                throw IllegalStateException("OpenAICompatibleProvider blocked: ${permission.reason}")
            }

            val startNs = System.nanoTime()
            val payload = buildChatCompletionsPayload(request, stream = false)
            val headers = buildHeaders(config.openAiCompatibleOptionalToken)

            val httpResponse = transport.execute(
                ExperimentalHttpRequest(
                    url = "$baseUrl/v1/chat/completions",
                    method = "POST",
                    headers = headers,
                    body = payload,
                    connectTimeoutMs = config.connectTimeoutMs,
                    readTimeoutMs = request.timeoutMs.coerceAtLeast(1_000)
                )
            )

            if (httpResponse.statusCode !in 200..299) {
                throw RuntimeException(
                    "OpenAI-Compatible HTTP ${httpResponse.statusCode}: ${httpResponse.body.take(280)}"
                )
            }

            val content = ExperimentalJsonHelper.extractStringField(httpResponse.body, "content")
                .ifEmpty { ExperimentalJsonHelper.extractStringField(httpResponse.body, "text") }
                .trim()

            if (content.isEmpty()) {
                throw RuntimeException("OpenAI-Compatible endpoint returned empty message content.")
            }

            val promptTokens = ExperimentalJsonHelper.extractIntField(
                httpResponse.body,
                "prompt_tokens",
                (request.prompt.length / 4).coerceAtLeast(1)
            )
            val completionTokens = ExperimentalJsonHelper.extractIntField(
                httpResponse.body,
                "completion_tokens",
                (content.length / 4).coerceAtLeast(1)
            )
            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

            ExperimentalAIResponse(
                providerId = providerId,
                modelId = request.modelId,
                text = content,
                latencyMs = latencyMs,
                promptTokensEstimate = promptTokens,
                completionTokensEstimate = completionTokens
            )
        }

    override fun stream(request: ExperimentalAIRequest): Flow<ExperimentalAIStreamChunk> = flow {
        val response = generate(request)
        val words = response.text.split(" ")
        val step = (words.size / 6).coerceAtLeast(1)
        var i = 0
        while (i < words.size) {
            val end = (i + step).coerceAtMost(words.size)
            val piece = words.subList(i, end).joinToString(" ") + if (end < words.size) " " else ""
            emit(
                ExperimentalAIStreamChunk(
                    providerId = providerId,
                    modelId = request.modelId,
                    deltaText = piece,
                    isDone = end >= words.size,
                    latencyMs = response.latencyMs
                )
            )
            i = end
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun healthCheck(): ExperimentalModelHealth = withContext(Dispatchers.IO) {
        val config = configProvider()
        val baseUrl = config.openAiCompatibleBaseUrl.trimEnd('/')
        val permission = config.isEndpointPermitted(url = baseUrl, includesDocumentContent = false)
        if (!permission.allowed) {
            return@withContext ExperimentalModelHealth(
                providerId = providerId,
                endpoint = baseUrl,
                status = ExperimentalHealthStatus.BLOCKED_BY_POLICY,
                message = permission.reason
            )
        }

        val startNs = System.nanoTime()
        return@withContext try {
            val response = transport.execute(
                ExperimentalHttpRequest(
                    url = "$baseUrl/v1/models",
                    method = "GET",
                    headers = buildHeaders(config.openAiCompatibleOptionalToken),
                    connectTimeoutMs = config.connectTimeoutMs,
                    readTimeoutMs = 4_000
                )
            )
            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            if (response.statusCode in 200..299) {
                val models = ExperimentalJsonHelper.extractAllStringValues(response.body, "id")
                ExperimentalModelHealth(
                    providerId = providerId,
                    endpoint = baseUrl,
                    status = ExperimentalHealthStatus.HEALTHY,
                    availableModels = models,
                    latencyMs = latencyMs,
                    message = "OpenAI-Compatible server online (${models.size} models)."
                )
            } else {
                ExperimentalModelHealth(
                    providerId = providerId,
                    endpoint = baseUrl,
                    status = ExperimentalHealthStatus.UNAVAILABLE,
                    latencyMs = latencyMs,
                    message = "Server responded with HTTP ${response.statusCode}."
                )
            }
        } catch (e: Exception) {
            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            ExperimentalModelHealth(
                providerId = providerId,
                endpoint = baseUrl,
                status = ExperimentalHealthStatus.UNAVAILABLE,
                latencyMs = latencyMs,
                message = "OpenAI-Compatible endpoint unreachable at $baseUrl (${e.javaClass.simpleName})."
            )
        }
    }

    override fun getCapabilities(): ExperimentalModelCapabilities {
        return ExperimentalModelCapabilities(
            providerId = providerId,
            displayName = "OpenAI-Compatible Local Runtime (llama.cpp / LM Studio / vLLM)",
            supportsTextGeneration = true,
            supportsQuestionAnswering = true,
            supportsSummarization = true,
            supportsScientificExplanation = true,
            supportsStructuredOutput = true,
            supportsStreaming = true,
            supportsEmbeddings = true,
            requiresNetworkDaemon = true,
            isZeroMandatoryCost = true,
            supportedModelFamilies = listOf("Qwen 2.5 GGUF", "Gemma 2 GGUF", "Phi-3.5 GGUF")
        )
    }

    private fun buildHeaders(optionalToken: String?): Map<String, String> {
        val headers = mutableMapOf("Content-Type" to "application/json; charset=utf-8")
        if (!optionalToken.isNullOrBlank()) {
            headers["Authorization"] = "Bearer ${optionalToken.trim()}"
        }
        return headers
    }

    private fun buildChatCompletionsPayload(
        request: ExperimentalAIRequest,
        stream: Boolean
    ): String {
        val messages = mutableListOf<Pair<String, String>>()
        if (request.systemInstruction.isNotBlank()) {
            messages.add("system" to request.systemInstruction)
        }
        for (msg in request.conversationHistory) {
            messages.add(msg.role to msg.content)
        }
        messages.add("user" to request.prompt)

        val messagesJson = messages.joinToString(",") { (role, content) ->
            """{"role":${ExperimentalJsonHelper.quote(role)},"content":${ExperimentalJsonHelper.quote(content)}}"""
        }
        val formatPart = if (request.requireStructuredJson) ""","response_format":{"type":"json_object"}""" else ""
        return """{"model":${ExperimentalJsonHelper.quote(request.modelId)},"messages":[$messagesJson],"temperature":${request.temperature},"max_tokens":${request.maxTokens},"stream":$stream$formatPart}"""
    }
}

