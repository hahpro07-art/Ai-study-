package com.example.data.ai.gateway

import android.util.Log
import com.example.data.ai.AiDiagnosticError
import com.example.data.ai.AiErrorDiagnostics
import com.example.data.ai.AiInvalidJsonResponseException
import com.example.data.ai.AiProvider
import com.example.data.ai.AiRetryPolicy
import com.example.data.ai.AiSecretRedactor
import com.example.data.ai.AiStreamingInterruptedException
import com.example.data.ai.ExternalAiProvidersClient
import com.example.data.ai.GeminiApiHttpException
import com.example.data.ai.GeminiDirectRestClient
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.ProviderApiKeys
import com.example.data.ai.ProviderChatMessage
import com.example.data.ai.RestInlinePart
import com.example.data.ai.RestUsage
import com.example.data.ai.SseEventStreamParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

private const val GATEWAY_TAG = "ScholarAiGateway"

enum class GatewayExecutionMode {
    REMOTE_HYBRID_GATEWAY,
    DIRECT_GEMINI_REST,
    DIRECT_EXTERNAL_PROVIDER
}

/**
 * Configuration for ScholarAI's hybrid AI gateway.
 *
 * Security rule: NEVER hardcode shared provider API keys in this config or anywhere in the APK.
 * When [remoteEndpointUrl] is configured, shared provider secrets live strictly in the remote
 * backend worker (e.g., Cloudflare Worker Secrets). When [remoteEndpointUrl] is blank, the gateway
 * transparently uses the user's encrypted local provider keys via direct resilient REST transport.
 */
data class ScholarAiGatewayConfig(
    val remoteEndpointUrl: String = "",
    val remoteAuthTokenProvider: (suspend () -> String?)? = null,
    val preferRemoteWhenConfigured: Boolean = false,
    val connectTimeoutMs: Int = 12_000,
    val unaryReadTimeoutMs: Int = 45_000,
    val streamReadTimeoutMs: Int = 55_000,
    val maxTransientRetries: Int = 2
) {
    val isRemoteConfigured: Boolean
        get() = remoteEndpointUrl.trim().startsWith("https://") ||
            remoteEndpointUrl.trim().startsWith("http://127.0.0.1") ||
            remoteEndpointUrl.trim().startsWith("http://localhost")
}

data class GatewayGenerationRequest(
    val selectedModel: GeminiModelOption,
    val providerKeys: ProviderApiKeys = ProviderApiKeys(),
    val prompt: String,
    val systemInstruction: String? = null,
    val conversationHistory: List<ProviderChatMessage> = emptyList(),
    val inlineParts: List<RestInlinePart> = emptyList(),
    val maxOutputTokens: Int = 8_192,
    val expectJson: Boolean = false,
    val responseSchemaKey: String? = null,
    val taskLabel: String = "ScholarAiGateway"
)

data class GatewayResponse(
    val text: String,
    val providerUsed: AiProvider,
    val modelUsed: String,
    val executionMode: GatewayExecutionMode,
    val usage: RestUsage = RestUsage(),
    val latencyMs: Long = 0L,
    val wasFallback: Boolean = false,
    val diagnosticNote: String = ""
)

data class GatewayStreamCompletion(
    val fullText: String,
    val providerUsed: AiProvider,
    val modelUsed: String,
    val executionMode: GatewayExecutionMode,
    val usage: RestUsage = RestUsage(),
    val latencyMs: Long = 0L,
    val wasFallback: Boolean = false,
    val diagnosticNote: String = ""
)

/**
 * Independent, secure Hybrid AI Gateway for ScholarAI.
 *
 * Design guarantees:
 * 1. Gemini remains primary by default; Groq, OpenRouter, DeepSeek, OpenAI, and Anthropic are
 *    supported cleanly without duplicating provider clients.
 * 2. **No silent provider switching**: honors [GatewayGenerationRequest.selectedModel] and
 *    [UserProviderKeys.allowExternalFallbackFromGemini]. Every response explicitly reports
 *    [GatewayResponse.providerUsed], [GatewayResponse.modelUsed], and [GatewayResponse.wasFallback].
 * 3. **Hybrid routing**: routes via the configured remote backend proxy (with Bearer auth token and
 *    zero shared secrets in APK) when enabled, or executes directly via [GeminiDirectRestClient] /
 *    [ExternalAiProvidersClient] with user-supplied locally encrypted keys.
 * 4. **Resilient error handling & streaming**: classifies HTTP 400/401/403/429/500/503/504 via
 *    [AiErrorDiagnostics], uses bounded exponential backoff + jitter on transient failures only,
 *    never retries permanent 400/401/403, preserves partial streamed output via
 *    [AiStreamingInterruptedException], and redacts all secrets from logs/errors.
 */
class ScholarAiGateway(
    private val configProvider: () -> ScholarAiGatewayConfig = { ScholarAiGatewayConfig() }
) {
    /**
     * Resolves the ordered execution plan respecting user provider choice and fallback settings.
     * NEVER silently injects another provider unless `allowExternalFallbackFromGemini == true`.
     */
    fun resolveExecutionPlan(request: GatewayGenerationRequest): List<Pair<AiProvider, String>> {
        val primary = request.selectedModel.provider to request.selectedModel.modelId
        val plan = mutableListOf(primary)
        if (request.selectedModel.provider == AiProvider.GEMINI &&
            request.providerKeys.allowExternalFallbackFromGemini
        ) {
            for (fallbackProvider in listOf(AiProvider.GROQ, AiProvider.OPENROUTER, AiProvider.DEEPSEEK, AiProvider.OPENAI, AiProvider.ANTHROPIC)) {
                if (request.providerKeys.hasKeyFor(fallbackProvider)) {
                    val fallbackModel = GeminiModelOption.forProvider(fallbackProvider).firstOrNull()?.modelId
                    if (!fallbackModel.isNullOrBlank()) {
                        plan += fallbackProvider to fallbackModel
                    }
                }
            }
        }
        return plan.distinctBy { it.first }
    }

    /**
     * Executes a unary (non-streaming) AI generation request through either the configured Remote
     * Hybrid Gateway or the direct provider transport.
     */
    suspend fun generate(request: GatewayGenerationRequest): GatewayResponse {
        val startedMs = System.currentTimeMillis()
        val cfg = configProvider()
        val requestedProvider = request.selectedModel.provider
        val requestedModelId = request.selectedModel.modelId

        // 1. Optional Remote Hybrid Gateway path (zero shared API keys in APK)
        if (cfg.isRemoteConfigured && (cfg.preferRemoteWhenConfigured || !request.providerKeys.hasKeyFor(requestedProvider))) {
            return executeRemoteUnary(
                cfg = cfg,
                request = request,
                startedMs = startedMs
            )
        }

        // 2. Direct resilient provider path using locally encrypted user keys
        val plan = resolveExecutionPlan(request)
        var lastError: Throwable? = null

        for ((index, entry) in plan.withIndex()) {
            val (provider, modelId) = entry
            val isFallbackAttempt = index > 0
            val rawKey = request.providerKeys.keyFor(provider).trim()
            if (rawKey.isBlank()) {
                lastError = GeminiApiHttpException(
                    statusCode = 401,
                    message = "${provider.displayNameEn} API key is not configured."
                )
                continue
            }
            try {
                val result = if (provider == AiProvider.GEMINI) {
                    val promptWithSystem = combineSystemAndPrompt(request.systemInstruction, request.prompt)
                    GeminiDirectRestClient.generateContent(
                        apiKey = rawKey,
                        modelCandidates = listOf(modelId),
                        inlineParts = request.inlineParts,
                        textPrompt = promptWithSystem,
                        responseSchemaKey = if (request.expectJson) request.responseSchemaKey else null,
                        readTimeoutMs = cfg.unaryReadTimeoutMs,
                        maxOutputTokens = request.maxOutputTokens,
                        connectTimeoutMs = cfg.connectTimeoutMs,
                        maxTransientRetries = cfg.maxTransientRetries,
                        taskLabel = request.taskLabel
                    )
                } else {
                    ExternalAiProvidersClient.generateContent(
                        provider = provider,
                        rawApiKey = rawKey,
                        modelCandidates = listOf(modelId),
                        inlineParts = request.inlineParts,
                        textPrompt = request.prompt,
                        expectJson = request.expectJson,
                        responseSchemaKey = request.responseSchemaKey,
                        readTimeoutMs = cfg.unaryReadTimeoutMs,
                        maxOutputTokens = request.maxOutputTokens,
                        systemInstruction = request.systemInstruction,
                        conversationHistory = request.conversationHistory
                    )
                }
                return GatewayResponse(
                    text = result.text,
                    providerUsed = provider,
                    modelUsed = result.modelUsed.ifBlank { modelId },
                    executionMode = if (provider == AiProvider.GEMINI) {
                        GatewayExecutionMode.DIRECT_GEMINI_REST
                    } else {
                        GatewayExecutionMode.DIRECT_EXTERNAL_PROVIDER
                    },
                    usage = result.usage,
                    latencyMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(0L),
                    wasFallback = isFallbackAttempt,
                    diagnosticNote = if (isFallbackAttempt) {
                        "Explicitly fell back from ${requestedProvider.displayNameEn} to ${provider.displayNameEn} (user-approved fallback)."
                    } else {
                        ""
                    }
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                lastError = e
                val diag = AiErrorDiagnostics.classify(e, provider, modelId)
                Log.w(
                    GATEWAY_TAG,
                    "Direct gateway attempt failed for ${provider.name}/$modelId (${diag.category}): ${diag.redactedTechnicalDetail}"
                )
                if (diag.category.isPermanentClientError && !isFallbackAttempt && plan.size == 1) {
                    throw e
                }
            }
        }

        throw lastError ?: IOException("All configured AI gateway routes failed for ${requestedProvider.displayNameEn}/$requestedModelId")
    }

    /**
     * Streams AI output tokens through either the Remote Hybrid Gateway (SSE) or the direct
     * provider transport, preserving partial text on disconnect and reporting exact provider/model.
     */
    fun stream(
        request: GatewayGenerationRequest,
        onCompleted: (GatewayStreamCompletion) -> Unit = {}
    ): Flow<String> = flow {
        val startedMs = System.currentTimeMillis()
        val cfg = configProvider()
        val requestedProvider = request.selectedModel.provider
        val requestedModelId = request.selectedModel.modelId

        if (cfg.isRemoteConfigured && (cfg.preferRemoteWhenConfigured || !request.providerKeys.hasKeyFor(requestedProvider))) {
            val acc = StringBuilder()
            var remoteModel = requestedModelId
            var remoteProvider = requestedProvider
            var remoteFallback = false
            executeRemoteStream(
                cfg = cfg,
                request = request,
                onMeta = { p, m, fb ->
                    remoteProvider = p
                    remoteModel = m
                    remoteFallback = fb
                }
            ).collect { delta ->
                if (delta.isNotEmpty()) {
                    acc.append(delta)
                    emit(delta)
                }
            }
            onCompleted(
                GatewayStreamCompletion(
                    fullText = acc.toString(),
                    providerUsed = remoteProvider,
                    modelUsed = remoteModel,
                    executionMode = GatewayExecutionMode.REMOTE_HYBRID_GATEWAY,
                    latencyMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(0L),
                    wasFallback = remoteFallback
                )
            )
            return@flow
        }

        val plan = resolveExecutionPlan(request)
        var lastError: Throwable? = null

        for ((index, entry) in plan.withIndex()) {
            val (provider, modelId) = entry
            val isFallbackAttempt = index > 0
            val rawKey = request.providerKeys.keyFor(provider).trim()
            if (rawKey.isBlank()) {
                lastError = GeminiApiHttpException(401, "${provider.displayNameEn} API key is not configured.")
                continue
            }
            val acc = StringBuilder()
            var completedModel = modelId
            var completedUsage = RestUsage()
            try {
                val sourceFlow = if (provider == AiProvider.GEMINI) {
                    val promptWithSystem = combineSystemAndPrompt(request.systemInstruction, request.prompt)
                    GeminiDirectRestClient.streamGenerateContent(
                        apiKey = rawKey,
                        modelCandidates = listOf(modelId),
                        inlineParts = request.inlineParts,
                        textPrompt = promptWithSystem,
                        maxOutputTokens = request.maxOutputTokens,
                        readTimeoutMs = cfg.streamReadTimeoutMs,
                        connectTimeoutMs = cfg.connectTimeoutMs,
                        maxTransientRetries = cfg.maxTransientRetries,
                        taskLabel = request.taskLabel,
                        onCompleted = { usedModel, usage ->
                            completedModel = usedModel
                            completedUsage = usage
                        }
                    )
                } else {
                    ExternalAiProvidersClient.streamGenerateContent(
                        provider = provider,
                        rawApiKey = rawKey,
                        modelCandidates = listOf(modelId),
                        inlineParts = request.inlineParts,
                        textPrompt = request.prompt,
                        maxOutputTokens = request.maxOutputTokens,
                        readTimeoutMs = cfg.streamReadTimeoutMs,
                        systemInstruction = request.systemInstruction,
                        conversationHistory = request.conversationHistory,
                        onCompleted = { usedModel, usage ->
                            completedModel = usedModel
                            completedUsage = usage
                        }
                    )
                }
                sourceFlow.collect { delta ->
                    if (delta.isNotEmpty()) {
                        acc.append(delta)
                        emit(delta)
                    }
                }
                onCompleted(
                    GatewayStreamCompletion(
                        fullText = acc.toString(),
                        providerUsed = provider,
                        modelUsed = completedModel,
                        executionMode = if (provider == AiProvider.GEMINI) {
                            GatewayExecutionMode.DIRECT_GEMINI_REST
                        } else {
                            GatewayExecutionMode.DIRECT_EXTERNAL_PROVIDER
                        },
                        usage = completedUsage,
                        latencyMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(0L),
                        wasFallback = isFallbackAttempt
                    )
                )
                return@flow
            } catch (ce: CancellationException) {
                throw ce
            } catch (interrupted: AiStreamingInterruptedException) {
                // Never silently discard already-emitted partial text
                throw interrupted
            } catch (e: Throwable) {
                if (acc.isNotEmpty()) {
                    throw AiStreamingInterruptedException(
                        partialText = acc.toString(),
                        provider = provider,
                        modelId = modelId,
                        reason = AiSecretRedactor.redact(e.message ?: e::class.java.simpleName),
                        cause = e
                    )
                }
                lastError = e
            }
        }

        throw lastError ?: IOException("Streaming gateway failed for ${requestedProvider.displayNameEn}/$requestedModelId")
    }.flowOn(Dispatchers.IO)

    /**
     * Produces a clear user-facing diagnostic classification that NEVER blames Gemini for
     * Firebase App Check, network connectivity, or API key permission issues.
     */
    fun diagnoseFailure(
        error: Throwable,
        provider: AiProvider,
        modelId: String
    ): AiDiagnosticError = AiErrorDiagnostics.classify(error, provider, modelId)

    private suspend fun executeRemoteUnary(
        cfg: ScholarAiGatewayConfig,
        request: GatewayGenerationRequest,
        startedMs: Long
    ): GatewayResponse = withContext(Dispatchers.IO) {
        val endpoint = cfg.remoteEndpointUrl.trim().trimEnd('/') + "/v1/generate"
        val bodyJson = buildRemotePayloadJson(request, stream = false)
        val authToken = runCatching { cfg.remoteAuthTokenProvider?.invoke() }.getOrNull().orEmpty()
        var lastError: Throwable? = null

        val maxAttempts = (cfg.maxTransientRetries.coerceIn(0, 3)) + 1
        for (attempt in 0 until maxAttempts) {
            currentCoroutineContext().ensureActive()
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = cfg.connectTimeoutMs
                    readTimeout = cfg.unaryReadTimeoutMs
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("X-ScholarAI-Provider", request.selectedModel.provider.name)
                    setRequestProperty("X-ScholarAI-Model", request.selectedModel.modelId)
                    setRequestProperty(
                        "X-ScholarAI-Allow-Fallback",
                        request.providerKeys.allowExternalFallbackFromGemini.toString()
                    )
                    if (authToken.isNotBlank()) {
                        setRequestProperty("Authorization", "Bearer $authToken")
                    }
                }
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(bodyJson) }

                val code = conn.responseCode
                val rawBody = readStreamSafely(if (code in 200..299) conn.inputStream else conn.errorStream)
                if (code !in 200..299) {
                    val retryAfterHeader = conn.getHeaderField("Retry-After")
                    val err = GeminiApiHttpException(
                        statusCode = code,
                        message = AiSecretRedactor.redact(rawBody.take(400))
                    )
                    lastError = err
                    if (AiRetryPolicy.isPermanentNonRetryableStatus(code) || attempt == maxAttempts - 1) {
                        throw err
                    }
                    if (AiRetryPolicy.isTransientServerStatus(code) || code == 429) {
                        val backoff = AiRetryPolicy.parseRetryAfterMs(retryAfterHeader)
                            ?.coerceAtMost(5_000L)
                            ?: AiRetryPolicy.computeBackoffWithJitterMs(attempt)
                        delay(backoff)
                        continue
                    }
                    throw err
                }

                val parsed = try {
                    JSONObject(rawBody)
                } catch (e: Exception) {
                    throw AiInvalidJsonResponseException(
                        provider = request.selectedModel.provider,
                        modelId = request.selectedModel.modelId,
                        detail = "Remote gateway returned malformed JSON",
                        cause = e
                    )
                }

                val text = parsed.optString("text", "").ifBlank {
                    parsed.optString("output", "")
                }
                val respProviderName = parsed.optString("provider", request.selectedModel.provider.name)
                val respProvider = AiProvider.entries.firstOrNull {
                    it.name.equals(respProviderName, ignoreCase = true)
                } ?: request.selectedModel.provider
                val respModel = parsed.optString("model", request.selectedModel.modelId)
                val wasFallback = parsed.optBoolean("wasFallback", respProvider != request.selectedModel.provider)
                val usageObj = parsed.optJSONObject("usage")
                val usage = RestUsage(
                    promptTokens = usageObj?.optInt("promptTokens", 0) ?: 0,
                    outputTokens = usageObj?.optInt("outputTokens", 0) ?: 0,
                    totalTokens = usageObj?.optInt("totalTokens", 0) ?: 0
                )

                return@withContext GatewayResponse(
                    text = text,
                    providerUsed = respProvider,
                    modelUsed = respModel,
                    executionMode = GatewayExecutionMode.REMOTE_HYBRID_GATEWAY,
                    usage = usage,
                    latencyMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(0L),
                    wasFallback = wasFallback,
                    diagnosticNote = parsed.optString("note", "")
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: SocketTimeoutException) {
                lastError = e
                if (attempt == maxAttempts - 1) throw e
                delay(AiRetryPolicy.computeBackoffWithJitterMs(attempt))
            } catch (e: IOException) {
                lastError = e
                if (attempt == maxAttempts - 1) throw e
                delay(AiRetryPolicy.computeBackoffWithJitterMs(attempt))
            } finally {
                conn?.disconnect()
            }
        }
        throw lastError ?: IOException("Remote ScholarAI Gateway request failed")
    }

    private fun executeRemoteStream(
        cfg: ScholarAiGatewayConfig,
        request: GatewayGenerationRequest,
        onMeta: (AiProvider, String, Boolean) -> Unit
    ): Flow<String> = flow {
        val endpoint = cfg.remoteEndpointUrl.trim().trimEnd('/') + "/v1/stream"
        val bodyJson = buildRemotePayloadJson(request, stream = true)
        val authToken = runCatching { cfg.remoteAuthTokenProvider?.invoke() }.getOrNull().orEmpty()
        var conn: HttpURLConnection? = null
        val acc = StringBuilder()
        var sawDone = false

        try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = cfg.connectTimeoutMs
                readTimeout = cfg.streamReadTimeoutMs
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "text/event-stream")
                setRequestProperty("X-ScholarAI-Provider", request.selectedModel.provider.name)
                setRequestProperty("X-ScholarAI-Model", request.selectedModel.modelId)
                setRequestProperty(
                    "X-ScholarAI-Allow-Fallback",
                    request.providerKeys.allowExternalFallbackFromGemini.toString()
                )
                if (authToken.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $authToken")
                }
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(bodyJson) }

            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = readStreamSafely(conn.errorStream)
                throw GeminiApiHttpException(
                    statusCode = code,
                    message = AiSecretRedactor.redact(errBody.take(400))
                )
            }

            val headerProvider = conn.getHeaderField("X-ScholarAI-Provider-Used")
            val headerModel = conn.getHeaderField("X-ScholarAI-Model-Used")
            val resolvedProvider = AiProvider.entries.firstOrNull {
                it.name.equals(headerProvider, ignoreCase = true)
            } ?: request.selectedModel.provider
            val resolvedModel = headerModel?.takeIf { it.isNotBlank() } ?: request.selectedModel.modelId
            onMeta(resolvedProvider, resolvedModel, resolvedProvider != request.selectedModel.provider)

            var finishReason = ""
            val summary = SseEventStreamParser.readEventsDetailed(conn.inputStream) { event ->
                val data = event.data.trim()
                if (data.isBlank()) return@readEventsDetailed
                val json = runCatching { JSONObject(data) }.getOrNull() ?: return@readEventsDetailed
                val delta = json.optString("delta", "").ifBlank { json.optString("text", "") }
                val eventFinish = json.optString("finishReason", "")
                if (eventFinish.isNotBlank()) finishReason = eventFinish
                if (json.has("provider") || json.has("model")) {
                    val p = AiProvider.entries.firstOrNull {
                        it.name.equals(json.optString("provider"), ignoreCase = true)
                    } ?: resolvedProvider
                    val m = json.optString("model", resolvedModel)
                    onMeta(p, m, json.optBoolean("wasFallback", p != request.selectedModel.provider))
                }
                if (delta.isNotEmpty()) {
                    acc.append(delta)
                    emit(delta)
                }
            }
            sawDone = summary.sawDone

            if ((!sawDone && finishReason.isBlank() && acc.isNotEmpty()) || summary.hadTruncatedJsonAtEof) {
                throw AiStreamingInterruptedException(
                    partialText = acc.toString(),
                    provider = resolvedProvider,
                    modelId = resolvedModel,
                    reason = "Remote gateway SSE ended without [DONE] or finishReason"
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (interrupted: AiStreamingInterruptedException) {
            throw interrupted
        } catch (e: Throwable) {
            if (acc.isNotEmpty()) {
                throw AiStreamingInterruptedException(
                    partialText = acc.toString(),
                    provider = request.selectedModel.provider,
                    modelId = request.selectedModel.modelId,
                    reason = AiSecretRedactor.redact(e.message ?: e::class.java.simpleName),
                    cause = e
                )
            }
            throw e
        } finally {
            conn?.disconnect()
        }
    }.flowOn(Dispatchers.IO)

    internal fun buildRemotePayloadJson(request: GatewayGenerationRequest, stream: Boolean): String {
        val root = JSONObject().apply {
            put("provider", request.selectedModel.provider.name)
            put("model", request.selectedModel.modelId)
            put("allowFallback", request.providerKeys.allowExternalFallbackFromGemini)
            put("stream", stream)
            put("prompt", request.prompt)
            put("maxOutputTokens", request.maxOutputTokens.coerceIn(128, 32_768))
            put("expectJson", request.expectJson)
            put("taskLabel", request.taskLabel)
            if (!request.systemInstruction.isNullOrBlank()) {
                put("systemInstruction", request.systemInstruction)
            }
            if (!request.responseSchemaKey.isNullOrBlank()) {
                put("responseSchemaKey", request.responseSchemaKey)
            }
            if (request.conversationHistory.isNotEmpty()) {
                val arr = JSONArray()
                request.conversationHistory.forEach { msg ->
                    arr.put(
                        JSONObject().apply {
                            put("role", msg.role)
                            put("content", msg.content)
                        }
                    )
                }
                put("history", arr)
            }
        }
        return root.toString()
    }

    private fun combineSystemAndPrompt(systemInstruction: String?, prompt: String): String {
        val sys = systemInstruction?.trim().orEmpty()
        return if (sys.isBlank()) prompt else "$sys\n\n$prompt"
    }

    private fun readStreamSafely(stream: java.io.InputStream?): String {
        if (stream == null) return ""
        return runCatching {
            stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrDefault("")
    }
}
