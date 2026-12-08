package com.example.data.ai

import android.util.Log
import com.example.core.AiFallbackPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

private const val EXT_AI_TAG = "ExternalAiProviders"
private const val GROQ_BASE_URL = "https://api.groq.com/openai/v1"
private const val OPENROUTER_BASE_URL = "https://openrouter.ai/api/v1"
private const val OPENAI_BASE_URL = "https://api.openai.com/v1"
private const val DEEPSEEK_BASE_URL = "https://api.deepseek.com"
private const val ANTHROPIC_BASE_URL = "https://api.anthropic.com/v1"
private const val ANTHROPIC_API_VERSION = "2023-06-01"

/**
 * Direct REST + SSE streaming client for external AI providers:
 * - Groq Free Tier (llama-3.3-70b-versatile, meta-llama/llama-4-scout-17b-16e-instruct, llama-3.1-8b-instant)
 * - OpenRouter Free Models (openrouter/free, google/gemma-4-31b-it:free, qwen/qwen3.8-27b:free, nvidia/nemotron-3.5-super-vl:free)
 * - ChatGPT (OpenAI: gpt-4o, gpt-4o-mini)
 * - DeepSeek (deepseek-chat, deepseek-reasoner)
 * - Claude (Anthropic: claude-sonnet-4-20250514, claude-3-5-haiku-20241022)
 *
 * Uses end-user-supplied API keys stored encrypted locally on device (never hardcoded in APK).
 * Normalizes finish reasons and usage statistics to match [RestGenerateResult] / [RestUsage].
 */
object ExternalAiProvidersClient {

    private const val CONNECT_TIMEOUT_MS = 14_000
    private const val STREAM_INITIAL_READ_TIMEOUT_MS = 20_000
    private const val STREAM_ACTIVE_READ_TIMEOUT_MS = 40_000

    private fun encodeBase64NoWrap(bytes: ByteArray): String =
        runCatching { android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP) }
            .getOrElse { java.util.Base64.getEncoder().encodeToString(bytes) }

    fun candidateModelsForProvider(
        provider: AiProvider,
        preferredModel: GeminiModelOption? = null
    ): List<String> {
        val base = if (preferredModel != null && preferredModel.provider == provider) {
            AiFallbackPolicy.buildCandidateModelIds(preferredModel)
        } else {
            AiFallbackPolicy.buildCandidateModelIds(GeminiModelOption.defaultForProvider(provider))
        }
        return base.distinctBy { it.lowercase() }
    }

    /**
     * Verifies a user-supplied API key for OpenAI, DeepSeek, or Anthropic by calling the provider's
     * live `/models` endpoint (zero generation token cost).
     */
    suspend fun testProviderApiKey(
        provider: AiProvider,
        rawApiKey: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        if (provider == AiProvider.GEMINI) {
            return@withContext GeminiDirectRestClient.testApiKey(rawApiKey)
        }
        val keys = GeminiDirectRestClient.parseApiKeys(rawApiKey)
        if (keys.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("API key is empty"))
        }
        var lastError: Throwable? = null
        val collected = linkedSetOf<String>()
        for (key in keys) {
            val res = runCatching { fetchLiveModelsSingleKey(provider, key) }
            if (res.isSuccess) {
                GeminiDirectRestClient.markKeyHealthy(key)
                collected.addAll(res.getOrDefault(emptyList()))
            } else {
                lastError = res.exceptionOrNull()
            }
        }
        if (collected.isNotEmpty() || lastError == null) {
            val catalogDefaults = GeminiModelOption.forProvider(provider).map { it.modelId }
            val resultList = if (collected.isNotEmpty()) collected.toList() else catalogDefaults
            Result.success(resultList)
        } else {
            Result.failure(lastError)
        }
    }

    private fun fetchLiveModelsSingleKey(provider: AiProvider, apiKey: String): List<String> {
        if (provider == AiProvider.OPENROUTER) {
            // OpenRouter's /models endpoint is public and does not reject invalid keys;
            // validate the API key against /auth/key first before listing :free models.
            val authConn = (URL("$OPENROUTER_BASE_URL/auth/key").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 12_000
                applyAuthHeaders(provider, apiKey)
            }
            try {
                val authCode = authConn.responseCode
                val authStream = if (authCode in 200..299) authConn.inputStream else authConn.errorStream
                val authBody = authStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (authCode !in 200..299) {
                    throw GeminiApiHttpException(authCode, extractProviderErrorMessage(provider, authCode, authBody))
                }
            } finally {
                authConn.disconnect()
            }
        }
        val endpoint = when (provider) {
            AiProvider.GROQ -> "$GROQ_BASE_URL/models"
            AiProvider.OPENROUTER -> "$OPENROUTER_BASE_URL/models"
            AiProvider.OPENAI -> "$OPENAI_BASE_URL/models"
            AiProvider.DEEPSEEK -> "$DEEPSEEK_BASE_URL/models"
            AiProvider.ANTHROPIC -> "$ANTHROPIC_BASE_URL/models"
            AiProvider.GEMINI -> throw IllegalArgumentException("Use GeminiDirectRestClient for Gemini")
        }
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 12_000
            applyAuthHeaders(provider, apiKey)
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                if (provider == AiProvider.OPENROUTER) {
                    return GeminiModelOption.forProvider(provider).map { it.modelId }
                }
                throw GeminiApiHttpException(code, extractProviderErrorMessage(provider, code, body))
            }
            val root = JSONObject(body)
            val data = root.optJSONArray("data") ?: return emptyList()
            val models = mutableListOf<String>()
            for (i in 0 until data.length()) {
                val id = data.optJSONObject(i)?.optString("id")?.trim().orEmpty()
                if (id.isNotEmpty()) {
                    if (provider != AiProvider.OPENROUTER || id.endsWith(":free", ignoreCase = true) || id.equals("openrouter/free", ignoreCase = true)) {
                        models.add(id)
                    }
                }
            }
            // Prioritize models that match our catalog so the test badge shows familiar model names first
            val catalogSet = GeminiModelOption.forProvider(provider).map { it.modelId.lowercase() }.toSet()
            return models.sortedBy { if (it.lowercase() in catalogSet) 0 else 1 }
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Executes a unary text / JSON / multimodal generation request against OpenAI, DeepSeek, or Claude
     * with intra-provider model failover and multi-key rotation.
     */
    suspend fun generateContent(
        provider: AiProvider,
        rawApiKey: String,
        modelCandidates: List<String>,
        inlineParts: List<RestInlinePart>,
        textPrompt: String,
        expectJson: Boolean = false,
        responseSchemaKey: String? = null,
        readTimeoutMs: Int = 28_000,
        maxOutputTokens: Int = 8_192,
        onAttemptFailed: ((modelId: String, statusCode: Int?, errorMessage: String) -> Unit)? = null
    ): RestGenerateResult = withContext(Dispatchers.IO) {
        val parsedKeys = GeminiDirectRestClient.parseApiKeys(rawApiKey)
        if (parsedKeys.isEmpty()) {
            throw GeminiApiHttpException(401, "${provider.displayNameEn} API key is not configured.")
        }
        val orderedKeys = GeminiDirectRestClient.orderKeysForAttempt(parsedKeys)
        val candidates = modelCandidates.distinctBy { it.lowercase() }.ifEmpty {
            candidateModelsForProvider(provider)
        }
        val requestedModelId = candidates.first()
        val effectivePrompt = if (expectJson && !responseSchemaKey.isNullOrBlank()) {
            GeminiDirectRestClient.appendJsonContractToPrompt(textPrompt, responseSchemaKey)
        } else {
            textPrompt
        }

        var lastError: Throwable? = null
        for ((keyIndex, activeKey) in orderedKeys.withIndex()) {
            var keyHitQuotaOrAuth = false
            for (modelId in candidates) {
                currentCoroutineContext().ensureActive()
                val attempt = runCatching {
                    when (provider) {
                        AiProvider.GROQ, AiProvider.OPENROUTER, AiProvider.OPENAI, AiProvider.DEEPSEEK -> executeOpenAiCompatibleUnary(
                            provider = provider,
                            apiKey = activeKey,
                            modelId = modelId,
                            inlineParts = inlineParts,
                            prompt = effectivePrompt,
                            expectJson = expectJson,
                            readTimeoutMs = readTimeoutMs,
                            maxOutputTokens = maxOutputTokens
                        )
                        AiProvider.ANTHROPIC -> executeAnthropicUnary(
                            apiKey = activeKey,
                            modelId = modelId,
                            inlineParts = inlineParts,
                            prompt = effectivePrompt,
                            expectJson = expectJson,
                            readTimeoutMs = readTimeoutMs,
                            maxOutputTokens = maxOutputTokens
                        )
                        AiProvider.GEMINI -> throw IllegalArgumentException("Use GeminiDirectRestClient for Gemini")
                    }
                }
                if (attempt.isSuccess) {
                    val res = attempt.getOrThrow()
                    GeminiDirectRestClient.markKeyHealthy(activeKey)
                    AiFallbackPolicy.markModelHealthy(modelId)
                    val resolution = AiFallbackPolicy.resolveExecutionMetadata(
                        requestedModelId = requestedModelId,
                        attemptedModelId = modelId,
                        reportedModelVersion = res.modelUsed
                    )
                    return@withContext res.copy(
                        modelUsed = resolution.actualModelId,
                        requestedModelId = resolution.requestedModelId,
                        wasFallback = resolution.wasFallback,
                        wasRouted = resolution.wasRouted,
                        routingNote = resolution.routingNote,
                        usage = res.usage.copy(
                            requestedModelId = resolution.requestedModelId,
                            actualModelVersion = resolution.actualModelId,
                            wasFallback = resolution.wasFallback,
                            wasRouted = resolution.wasRouted,
                            routingNote = resolution.routingNote
                        )
                    )
                }
                val err = attempt.exceptionOrNull()!!
                if (err is CancellationException) throw err
                lastError = err
                val httpErr = err as? GeminiApiHttpException
                val statusCode = httpErr?.statusCode
                onAttemptFailed?.invoke(modelId, statusCode, err.message.orEmpty())
                Log.w(EXT_AI_TAG, "${provider.shortBadge} unary failed on $modelId (http=$statusCode): ${err.message}")

                if (statusCode == 401 || statusCode == 403) {
                    keyHitQuotaOrAuth = true
                    if (keyIndex < orderedKeys.lastIndex) break else throw err
                }
                if (statusCode == 404) {
                    AiFallbackPolicy.markModelExhausted(modelId, err.message.orEmpty(), isDailyOrUnavailable = true, isUnavailable404 = true)
                    continue
                }
                if (statusCode == 429 || statusCode == 402) {
                    AiFallbackPolicy.markModelExhausted(modelId, err.message.orEmpty())
                    keyHitQuotaOrAuth = true
                    continue
                }
                if (statusCode in listOf(500, 502, 503, 504, 529) || err is SocketTimeoutException) {
                    AiFallbackPolicy.markModelTemporarilyOverloaded(modelId)
                    continue
                }
                // Non-retryable 400 etc. -> try next model in case of model-specific constraint
            }
            if (keyHitQuotaOrAuth && orderedKeys.size > 1) {
                GeminiDirectRestClient.markKeyTemporarilyCoolingDown(activeKey)
            }
        }
        throw lastError ?: IllegalStateException("${provider.displayNameEn} request failed.")
    }

    /**
     * Streams a text response via SSE from OpenAI, DeepSeek, or Claude with intra-provider failover,
     * multi-key rotation, and real token usage reporting via [onCompleted].
     */
    fun streamGenerateContent(
        provider: AiProvider,
        rawApiKey: String,
        modelCandidates: List<String>,
        inlineParts: List<RestInlinePart>,
        textPrompt: String,
        maxOutputTokens: Int = 8_192,
        onAttemptFailed: ((modelId: String, statusCode: Int?, errorMessage: String) -> Unit)? = null,
        onCompleted: ((modelUsed: String, usage: RestUsage) -> Unit)? = null
    ): Flow<String> = flow {
        val parsedKeys = GeminiDirectRestClient.parseApiKeys(rawApiKey)
        if (parsedKeys.isEmpty()) {
            throw GeminiApiHttpException(401, "${provider.displayNameEn} API key is not configured.")
        }
        val orderedKeys = GeminiDirectRestClient.orderKeysForAttempt(parsedKeys)
        val candidates = modelCandidates.distinctBy { it.lowercase() }.ifEmpty {
            candidateModelsForProvider(provider)
        }
        val requestedModelId = candidates.first()
        var lastError: Throwable? = null

        for ((keyIndex, activeKey) in orderedKeys.withIndex()) {
            var keyHitQuotaOrAuth = false
            for (modelId in candidates) {
                currentCoroutineContext().ensureActive()
                val accumulated = StringBuilder()
                var usage = RestUsage()
                var reportedModel = modelId
                var emittedAny = false
                var succeeded = false

                try {
                    val endpoint = when (provider) {
                        AiProvider.GROQ -> "$GROQ_BASE_URL/chat/completions"
                        AiProvider.OPENROUTER -> "$OPENROUTER_BASE_URL/chat/completions"
                        AiProvider.OPENAI -> "$OPENAI_BASE_URL/chat/completions"
                        AiProvider.DEEPSEEK -> "$DEEPSEEK_BASE_URL/chat/completions"
                        AiProvider.ANTHROPIC -> "$ANTHROPIC_BASE_URL/messages"
                        AiProvider.GEMINI -> throw IllegalArgumentException("Use GeminiDirectRestClient for Gemini")
                    }
                    val payload = when (provider) {
                        AiProvider.GROQ, AiProvider.OPENROUTER, AiProvider.OPENAI, AiProvider.DEEPSEEK -> buildOpenAiCompatiblePayload(
                            provider = provider,
                            modelId = modelId,
                            inlineParts = inlineParts,
                            prompt = textPrompt,
                            expectJson = false,
                            stream = true,
                            maxOutputTokens = maxOutputTokens
                        )
                        AiProvider.ANTHROPIC -> buildAnthropicPayload(
                            modelId = modelId,
                            inlineParts = inlineParts,
                            prompt = textPrompt,
                            expectJson = false,
                            stream = true,
                            maxOutputTokens = maxOutputTokens
                        )
                        AiProvider.GEMINI -> JSONObject()
                    }

                    val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = CONNECT_TIMEOUT_MS
                        readTimeout = STREAM_INITIAL_READ_TIMEOUT_MS
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                        setRequestProperty("Accept", "text/event-stream")
                        applyAuthHeaders(provider, activeKey)
                    }
                    val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion {
                        runCatching { conn.disconnect() }
                    }
                    try {
                        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                            writer.write(payload.toString())
                        }
                        val code = conn.responseCode
                        if (code !in 200..299) {
                            val errBody = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                            throw GeminiApiHttpException(code, extractProviderErrorMessage(provider, code, errBody))
                        }
                        BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                            var line: String?
                            while (reader.readLine().also { line = it } != null) {
                                currentCoroutineContext().ensureActive()
                                val trimmed = line?.trim().orEmpty()
                                if (!trimmed.startsWith("data:")) continue
                                val dataStr = trimmed.removePrefix("data:").trim()
                                if (dataStr.isEmpty() || dataStr == "[DONE]") continue

                                val parsedDelta = when (provider) {
                                    AiProvider.GROQ, AiProvider.OPENROUTER, AiProvider.OPENAI, AiProvider.DEEPSEEK ->
                                        parseOpenAiSseDelta(dataStr)
                                    AiProvider.ANTHROPIC -> parseAnthropicSseDelta(dataStr)
                                    AiProvider.GEMINI -> null
                                } ?: continue

                                if (parsedDelta.modelVersion.isNotBlank()) {
                                    reportedModel = parsedDelta.modelVersion
                                }
                                usage = mergeStreamUsage(usage, parsedDelta)

                                if (parsedDelta.textDelta.isNotEmpty()) {
                                    if (!emittedAny) {
                                        runCatching { conn.readTimeout = STREAM_ACTIVE_READ_TIMEOUT_MS }
                                    }
                                    emittedAny = true
                                    accumulated.append(parsedDelta.textDelta)
                                    emit(accumulated.toString())
                                }
                            }
                        }
                    } finally {
                        cancelHandle?.dispose()
                        conn.disconnect()
                    }

                    if (accumulated.isNotBlank()) {
                        GeminiDirectRestClient.markKeyHealthy(activeKey)
                        AiFallbackPolicy.markModelHealthy(modelId)
                        val resolution = AiFallbackPolicy.resolveExecutionMetadata(
                            requestedModelId = requestedModelId,
                            attemptedModelId = modelId,
                            reportedModelVersion = reportedModel
                        )
                        val finalUsage = usage.copy(
                            totalTokens = if (usage.totalTokens > 0) usage.totalTokens else (usage.promptTokens + usage.outputTokens),
                            requestedModelId = resolution.requestedModelId,
                            actualModelVersion = resolution.actualModelId,
                            wasFallback = resolution.wasFallback,
                            wasRouted = resolution.wasRouted,
                            routingNote = resolution.routingNote
                        )
                        onCompleted?.invoke(resolution.actualModelId, finalUsage)
                        succeeded = true
                    } else {
                        throw IllegalStateException("${provider.shortBadge} ($modelId) returned an empty stream.")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (emittedAny && accumulated.isNotBlank()) {
                        // Partial stream already delivered to caller; surface so StudyAiService can seamlessly continue
                        throw e
                    }
                    lastError = e
                    val statusCode = (e as? GeminiApiHttpException)?.statusCode
                    onAttemptFailed?.invoke(modelId, statusCode, e.message.orEmpty())
                    Log.w(EXT_AI_TAG, "${provider.shortBadge} stream failed on $modelId (http=$statusCode): ${e.message}")

                    if (statusCode == 401 || statusCode == 403) {
                        keyHitQuotaOrAuth = true
                        if (keyIndex < orderedKeys.lastIndex) break else throw e
                    }
                    if (statusCode == 404) {
                        AiFallbackPolicy.markModelExhausted(modelId, e.message.orEmpty(), isDailyOrUnavailable = true, isUnavailable404 = true)
                    } else if (statusCode == 429 || statusCode == 402) {
                        AiFallbackPolicy.markModelExhausted(modelId, e.message.orEmpty())
                        keyHitQuotaOrAuth = true
                    } else if (statusCode in listOf(500, 502, 503, 504, 529) || e is SocketTimeoutException) {
                        AiFallbackPolicy.markModelTemporarilyOverloaded(modelId)
                    }
                }

                if (succeeded) return@flow
            }
            if (keyHitQuotaOrAuth && orderedKeys.size > 1) {
                GeminiDirectRestClient.markKeyTemporarilyCoolingDown(activeKey)
            }
        }
        throw lastError ?: IllegalStateException("${provider.displayNameEn} streaming request failed.")
    }.flowOn(Dispatchers.IO)

    // ─────────────────────────────────────────────────────────────────────────────
    // OpenAI / DeepSeek (Chat Completions) implementation
    // ─────────────────────────────────────────────────────────────────────────────

    private fun executeOpenAiCompatibleUnary(
        provider: AiProvider,
        apiKey: String,
        modelId: String,
        inlineParts: List<RestInlinePart>,
        prompt: String,
        expectJson: Boolean,
        readTimeoutMs: Int,
        maxOutputTokens: Int
    ): RestGenerateResult {
        val endpoint = when (provider) {
            AiProvider.GROQ -> "$GROQ_BASE_URL/chat/completions"
            AiProvider.OPENROUTER -> "$OPENROUTER_BASE_URL/chat/completions"
            AiProvider.OPENAI -> "$OPENAI_BASE_URL/chat/completions"
            else -> "$DEEPSEEK_BASE_URL/chat/completions"
        }
        val useJsonResponseFormat = expectJson &&
            !modelId.contains("reasoner", ignoreCase = true) &&
            !modelId.equals("openrouter/free", ignoreCase = true)
        val primaryBody = buildOpenAiCompatiblePayload(
            provider = provider,
            modelId = modelId,
            inlineParts = inlineParts,
            prompt = prompt,
            expectJson = useJsonResponseFormat,
            stream = false,
            maxOutputTokens = maxOutputTokens
        )
        return try {
            val rawResponse = postJson(endpoint, provider, apiKey, primaryBody.toString(), readTimeoutMs)
            parseOpenAiUnaryResponse(rawResponse, modelId)
        } catch (httpErr: GeminiApiHttpException) {
            // If strict JSON response_format caused HTTP 400 on a provider/model variant, retry once without it
            if (httpErr.statusCode == 400 && useJsonResponseFormat) {
                val fallbackBody = buildOpenAiCompatiblePayload(
                    provider = provider,
                    modelId = modelId,
                    inlineParts = inlineParts,
                    prompt = prompt,
                    expectJson = false,
                    stream = false,
                    maxOutputTokens = maxOutputTokens
                )
                val rawResponse = postJson(endpoint, provider, apiKey, fallbackBody.toString(), readTimeoutMs)
                parseOpenAiUnaryResponse(rawResponse, modelId)
            } else {
                throw httpErr
            }
        }
    }

    internal fun buildOpenAiCompatiblePayload(
        provider: AiProvider,
        modelId: String,
        inlineParts: List<RestInlinePart>,
        prompt: String,
        expectJson: Boolean,
        stream: Boolean,
        maxOutputTokens: Int
    ): JSONObject {
        val messages = JSONArray()
        val isReasoner = modelId.contains("reasoner", ignoreCase = true)
        if (expectJson) {
            messages.put(
                JSONObject()
                    .put("role", "system")
                    .put("content", "Return ONLY one valid raw JSON object matching the user's schema. Never wrap in markdown code fences or add extra commentary.")
            )
        }

        val modelSupportsVision = GeminiModelOption.findExactOrNull(modelId)?.supportsVision
            ?: (provider == AiProvider.OPENAI || provider == AiProvider.OPENROUTER)
        val imageParts = if (modelSupportsVision) {
            inlineParts.filter { it.mimeType.startsWith("image/", ignoreCase = true) && it.bytes.isNotEmpty() }
        } else {
            // Text-only models (e.g. DeepSeek, Groq Llama 3.3/3.1, Qwen text) receive extracted PDF text cleanly
            emptyList()
        }

        val userMsg = JSONObject().put("role", "user")
        if (imageParts.isNotEmpty()) {
            val contentArr = JSONArray()
            for (img in imageParts) {
                if (!img.label.isNullOrBlank()) {
                    contentArr.put(JSONObject().put("type", "text").put("text", img.label))
                }
                val dataUrl = "data:${img.mimeType};base64,${encodeBase64NoWrap(img.bytes)}"
                contentArr.put(
                    JSONObject()
                        .put("type", "image_url")
                        .put("image_url", JSONObject().put("url", dataUrl))
                )
            }
            contentArr.put(JSONObject().put("type", "text").put("text", prompt))
            userMsg.put("content", contentArr)
        } else {
            userMsg.put("content", prompt)
        }
        messages.put(userMsg)

        return JSONObject().apply {
            put("model", modelId)
            put("messages", messages)
            put("max_tokens", maxOutputTokens.coerceIn(512, 8_192))
            if (stream) {
                put("stream", true)
                put("stream_options", JSONObject().put("include_usage", true))
            }
            if (expectJson && !isReasoner) {
                put("response_format", JSONObject().put("type", "json_object"))
            }
        }
    }

    internal fun parseOpenAiUnaryResponse(rawJson: String, fallbackModelId: String): RestGenerateResult {
        val root = JSONObject(rawJson)
        val modelUsed = root.optString("model").trim().ifBlank { fallbackModelId }
        val choices = root.optJSONArray("choices")
        val firstChoice = choices?.optJSONObject(0)
        val message = firstChoice?.optJSONObject("message")
        val contentText = message?.optString("content")?.trim().orEmpty()
        if (contentText.isBlank()) {
            throw IllegalStateException("Model ($modelUsed) returned an empty response.")
        }
        val finishReason = normalizeFinishReason(firstChoice?.optString("finish_reason").orEmpty())
        val usageObj = root.optJSONObject("usage")
        val promptTokens = usageObj?.optInt("prompt_tokens", 0) ?: 0
        val completionTokens = usageObj?.optInt("completion_tokens", 0) ?: 0
        val totalTokens = usageObj?.optInt("total_tokens", 0)?.takeIf { it > 0 } ?: (promptTokens + completionTokens)
        val reasoningTokens = usageObj?.optJSONObject("completion_tokens_details")?.optInt("reasoning_tokens", 0) ?: 0
        val cachedTokens = usageObj?.optJSONObject("prompt_tokens_details")?.optInt("cached_tokens", 0)
            ?: usageObj?.optInt("prompt_cache_hit_tokens", 0)
            ?: 0

        return RestGenerateResult(
            text = contentText,
            modelUsed = modelUsed,
            usage = RestUsage(
                promptTokens = promptTokens,
                outputTokens = completionTokens,
                totalTokens = totalTokens,
                usageMetadataAvailable = usageObj != null,
                finishReason = finishReason,
                thoughtsTokens = reasoningTokens,
                cachedContentTokens = cachedTokens
            )
        )
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // Anthropic Claude (Messages API) implementation
    // ─────────────────────────────────────────────────────────────────────────────

    private fun executeAnthropicUnary(
        apiKey: String,
        modelId: String,
        inlineParts: List<RestInlinePart>,
        prompt: String,
        expectJson: Boolean,
        readTimeoutMs: Int,
        maxOutputTokens: Int
    ): RestGenerateResult {
        val body = buildAnthropicPayload(
            modelId = modelId,
            inlineParts = inlineParts,
            prompt = prompt,
            expectJson = expectJson,
            stream = false,
            maxOutputTokens = maxOutputTokens
        )
        val rawResponse = postJson("$ANTHROPIC_BASE_URL/messages", AiProvider.ANTHROPIC, apiKey, body.toString(), readTimeoutMs)
        return parseAnthropicUnaryResponse(rawResponse, modelId)
    }

    internal fun buildAnthropicPayload(
        modelId: String,
        inlineParts: List<RestInlinePart>,
        prompt: String,
        expectJson: Boolean,
        stream: Boolean,
        maxOutputTokens: Int
    ): JSONObject {
        val contentBlocks = JSONArray()
        for (part in inlineParts) {
            if (part.bytes.isEmpty()) continue
            val mime = part.mimeType.trim().lowercase()
            if (!part.label.isNullOrBlank()) {
                contentBlocks.put(JSONObject().put("type", "text").put("text", part.label))
            }
            when {
                mime == "image/jpeg" || mime == "image/png" || mime == "image/gif" || mime == "image/webp" -> {
                    contentBlocks.put(
                        JSONObject()
                            .put("type", "image")
                            .put(
                                "source",
                                JSONObject()
                                    .put("type", "base64")
                                    .put("media_type", mime)
                                    .put("data", encodeBase64NoWrap(part.bytes))
                            )
                    )
                }
                mime == "application/pdf" -> {
                    contentBlocks.put(
                        JSONObject()
                            .put("type", "document")
                            .put(
                                "source",
                                JSONObject()
                                    .put("type", "base64")
                                    .put("media_type", "application/pdf")
                                    .put("data", encodeBase64NoWrap(part.bytes))
                            )
                    )
                }
            }
        }
        contentBlocks.put(JSONObject().put("type", "text").put("text", prompt))

        val messages = JSONArray().put(
            JSONObject()
                .put("role", "user")
                .put("content", contentBlocks)
        )

        return JSONObject().apply {
            put("model", modelId)
            put("max_tokens", maxOutputTokens.coerceIn(512, 8_192))
            if (expectJson) {
                put("system", "Return ONLY one valid raw JSON object matching the user's schema. Never wrap in markdown code fences or add extra commentary.")
            }
            if (stream) {
                put("stream", true)
            }
            put("messages", messages)
        }
    }

    internal fun parseAnthropicUnaryResponse(rawJson: String, fallbackModelId: String): RestGenerateResult {
        val root = JSONObject(rawJson)
        val modelUsed = root.optString("model").trim().ifBlank { fallbackModelId }
        val contentArr = root.optJSONArray("content")
        val textBuilder = StringBuilder()
        if (contentArr != null) {
            for (i in 0 until contentArr.length()) {
                val block = contentArr.optJSONObject(i) ?: continue
                if (block.optString("type") == "text") {
                    textBuilder.append(block.optString("text"))
                }
            }
        }
        val contentText = textBuilder.toString().trim()
        if (contentText.isBlank()) {
            throw IllegalStateException("Claude ($modelUsed) returned an empty response.")
        }
        val finishReason = normalizeFinishReason(root.optString("stop_reason"))
        val usageObj = root.optJSONObject("usage")
        val inputTokens = usageObj?.optInt("input_tokens", 0) ?: 0
        val outputTokens = usageObj?.optInt("output_tokens", 0) ?: 0
        val cachedTokens = usageObj?.optInt("cache_read_input_tokens", 0) ?: 0

        return RestGenerateResult(
            text = contentText,
            modelUsed = modelUsed,
            usage = RestUsage(
                promptTokens = inputTokens,
                outputTokens = outputTokens,
                totalTokens = inputTokens + outputTokens,
                usageMetadataAvailable = usageObj != null,
                finishReason = finishReason,
                cachedContentTokens = cachedTokens
            )
        )
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // SSE Delta Parsers (tested directly in JVM unit tests)
    // ─────────────────────────────────────────────────────────────────────────────

    internal data class ParsedSseDelta(
        val textDelta: String = "",
        val modelVersion: String = "",
        val finishReason: String = "",
        val promptTokens: Int = 0,
        val outputTokens: Int = 0,
        val totalTokens: Int = 0,
        val reasoningTokens: Int = 0,
        val cachedTokens: Int = 0,
        val hasUsage: Boolean = false
    )

    internal fun parseOpenAiSseDelta(jsonPayload: String): ParsedSseDelta? {
        val obj = runCatching { JSONObject(jsonPayload) }.getOrNull() ?: return null
        val model = obj.optString("model").trim()
        val choices = obj.optJSONArray("choices")
        val firstChoice = choices?.optJSONObject(0)
        val delta = firstChoice?.optJSONObject("delta")
        val text = if (delta != null && !delta.isNull("content")) delta.optString("content", "") else ""
        val finishReason = if (firstChoice != null && !firstChoice.isNull("finish_reason")) {
            normalizeFinishReason(firstChoice.optString("finish_reason", ""))
        } else {
            ""
        }
        val usageObj = if (!obj.isNull("usage")) obj.optJSONObject("usage") else null
        return ParsedSseDelta(
            textDelta = text,
            modelVersion = model,
            finishReason = finishReason,
            promptTokens = usageObj?.optInt("prompt_tokens", 0) ?: 0,
            outputTokens = usageObj?.optInt("completion_tokens", 0) ?: 0,
            totalTokens = usageObj?.optInt("total_tokens", 0) ?: 0,
            reasoningTokens = usageObj?.optJSONObject("completion_tokens_details")?.optInt("reasoning_tokens", 0) ?: 0,
            cachedTokens = usageObj?.optJSONObject("prompt_tokens_details")?.optInt("cached_tokens", 0)
                ?: usageObj?.optInt("prompt_cache_hit_tokens", 0)
                ?: 0,
            hasUsage = usageObj != null
        )
    }

    internal fun parseAnthropicSseDelta(jsonPayload: String): ParsedSseDelta? {
        val obj = runCatching { JSONObject(jsonPayload) }.getOrNull() ?: return null
        return when (obj.optString("type")) {
            "message_start" -> {
                val msg = obj.optJSONObject("message")
                val usage = msg?.optJSONObject("usage")
                ParsedSseDelta(
                    modelVersion = msg?.optString("model").orEmpty().trim(),
                    promptTokens = usage?.optInt("input_tokens", 0) ?: 0,
                    cachedTokens = usage?.optInt("cache_read_input_tokens", 0) ?: 0,
                    hasUsage = usage != null
                )
            }
            "content_block_delta" -> {
                val delta = obj.optJSONObject("delta")
                val text = if (delta?.optString("type") == "text_delta") delta.optString("text", "") else ""
                ParsedSseDelta(textDelta = text)
            }
            "message_delta" -> {
                val delta = obj.optJSONObject("delta")
                val usage = obj.optJSONObject("usage")
                ParsedSseDelta(
                    finishReason = normalizeFinishReason(delta?.optString("stop_reason").orEmpty()),
                    outputTokens = usage?.optInt("output_tokens", 0) ?: 0,
                    hasUsage = usage != null
                )
            }
            "error" -> {
                val errMsg = obj.optJSONObject("error")?.optString("message").orEmpty().ifBlank { "Anthropic stream error" }
                throw GeminiApiHttpException(500, "Claude stream error: $errMsg")
            }
            else -> null
        }
    }

    private fun mergeStreamUsage(current: RestUsage, delta: ParsedSseDelta): RestUsage {
        val nextPrompt = if (delta.promptTokens > 0) delta.promptTokens else current.promptTokens
        val nextOutput = if (delta.outputTokens > 0) delta.outputTokens else current.outputTokens
        val nextThoughts = if (delta.reasoningTokens > 0) delta.reasoningTokens else current.thoughtsTokens
        val nextCached = if (delta.cachedTokens > 0) delta.cachedTokens else current.cachedContentTokens
        val nextTotal = when {
            delta.totalTokens > 0 -> delta.totalTokens
            nextPrompt > 0 || nextOutput > 0 -> nextPrompt + nextOutput
            else -> current.totalTokens
        }
        return current.copy(
            promptTokens = nextPrompt,
            outputTokens = nextOutput,
            totalTokens = nextTotal,
            thoughtsTokens = nextThoughts,
            cachedContentTokens = nextCached,
            usageMetadataAvailable = current.usageMetadataAvailable || delta.hasUsage,
            finishReason = delta.finishReason.ifBlank { current.finishReason }
        )
    }

    internal fun normalizeFinishReason(rawReason: String): String = when (rawReason.trim().lowercase()) {
        "stop", "end_turn", "stop_sequence" -> "STOP"
        "length", "max_tokens" -> "MAX_TOKENS"
        "content_filter", "refusal" -> "SAFETY"
        else -> rawReason.trim().uppercase()
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // HTTP Helpers
    // ─────────────────────────────────────────────────────────────────────────────

    private fun HttpURLConnection.applyAuthHeaders(provider: AiProvider, apiKey: String) {
        when (provider) {
            AiProvider.GROQ, AiProvider.OPENAI, AiProvider.DEEPSEEK -> {
                setRequestProperty("Authorization", "Bearer $apiKey")
            }
            AiProvider.OPENROUTER -> {
                setRequestProperty("Authorization", "Bearer $apiKey")
                setRequestProperty("HTTP-Referer", "https://scholarai.app")
                setRequestProperty("X-Title", "ScholarAI")
            }
            AiProvider.ANTHROPIC -> {
                setRequestProperty("x-api-key", apiKey)
                setRequestProperty("anthropic-version", ANTHROPIC_API_VERSION)
            }
            AiProvider.GEMINI -> {
                setRequestProperty("x-goog-api-key", apiKey)
            }
        }
    }

    private fun postJson(
        endpoint: String,
        provider: AiProvider,
        apiKey: String,
        jsonBody: String,
        readTimeoutMs: Int
    ): String {
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = readTimeoutMs
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            applyAuthHeaders(provider, apiKey)
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(jsonBody)
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val responseBody = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw GeminiApiHttpException(code, extractProviderErrorMessage(provider, code, responseBody))
            }
            return responseBody
        } finally {
            conn.disconnect()
        }
    }

    private fun extractProviderErrorMessage(provider: AiProvider, httpCode: Int, rawBody: String): String {
        val parsedMsg = runCatching {
            val root = JSONObject(rawBody)
            root.optJSONObject("error")?.optString("message")?.trim()
                ?: root.optString("message").trim()
        }.getOrNull().orEmpty()
        val detail = parsedMsg.ifBlank { rawBody.take(220).trim() }
        return "${provider.shortBadge} HTTP $httpCode: ${detail.ifBlank { "Request failed" }}"
    }
}
