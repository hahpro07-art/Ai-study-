package com.example.data.ai

import android.util.Base64
import android.util.Log
import com.example.core.AiFallbackPolicy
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
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

private const val EXT_AI_TAG = "ExternalAiClient"

private const val OPENAI_BASE_URL = "https://api.openai.com/v1"
private const val GROQ_BASE_URL = "https://api.groq.com/openai/v1"
private const val OPENROUTER_BASE_URL = "https://openrouter.ai/api/v1"
private const val DEEPSEEK_BASE_URL = "https://api.deepseek.com"
private const val ANTHROPIC_BASE_URL = "https://api.anthropic.com/v1"
private const val ANTHROPIC_API_VERSION = "2023-06-01"

/**
 * Multi-turn chat message used when building native provider conversation arrays.
 */
data class ProviderChatMessage(
    val role: String, // "user" or "assistant"
    val content: String
)

/**
 * Per-provider schema & capability profile preventing HTTP 400 errors caused by sending
 * unsupported OpenAI-only parameters (like `stream_options` or `response_format`) to
 * providers or free-tier routes that reject them.
 */
internal data class ProviderCompatibilityProfile(
    val supportsStreamOptions: Boolean,
    val supportsJsonObjectFormat: Boolean,
    val supportsNativePdfDocument: Boolean,
    val maxTokensCeiling: Int,
    val defaultSystemPrompt: String? = null
)

/**
 * Direct REST client for external AI providers configured by the user in ScholarAI:
 * - Groq Free Tier (OpenAI-compatible REST + SSE)
 * - OpenRouter Free Models (OpenAI-compatible REST + SSE)
 * - OpenAI (ChatGPT — OpenAI REST + SSE)
 * - DeepSeek (OpenAI-compatible REST + SSE)
 * - Anthropic (Claude — Messages API REST + SSE)
 *
 * All API keys are passed strictly via request headers (`Authorization: Bearer ...` or `x-api-key`)
 * and NEVER placed in URLs or logged.
 */
object ExternalAiProvidersClient {

    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val DEFAULT_UNARY_READ_TIMEOUT_MS = 35_000
    private const val DEFAULT_STREAM_READ_TIMEOUT_MS = 45_000
    private const val KEY_QUOTA_COOLDOWN_MS = 65_000L
    private const val KEY_OVERLOAD_COOLDOWN_MS = 25_000L

    private val SUPPORTED_IMAGE_MIME_TYPES = setOf(
        "image/jpeg",
        "image/jpg",
        "image/png",
        "image/webp",
        "image/gif"
    )

    private val keyCooldownUntilByHash = ConcurrentHashMap<String, Long>()

    private fun apiKeyFingerprint(rawKey: String): String =
        com.example.domain.ai.TokenEstimator.shortSha256(rawKey.trim())

    /**
     * Test-only base URL override registry (empty in production).
     * Allows local mock-server integration tests to exercise the full HTTP & SSE pipeline.
     */
    internal val baseUrlOverridesForTesting = ConcurrentHashMap<AiProvider, String>()

    internal fun clearTestingOverrides() {
        baseUrlOverridesForTesting.clear()
        keyCooldownUntilByHash.clear()
    }

    internal fun resolveBaseUrl(provider: AiProvider): String {
        baseUrlOverridesForTesting[provider]?.trimEnd('/')?.takeIf { it.isNotEmpty() }?.let { return it }
        return when (provider) {
            AiProvider.OPENAI -> OPENAI_BASE_URL
            AiProvider.GROQ -> GROQ_BASE_URL
            AiProvider.OPENROUTER -> OPENROUTER_BASE_URL
            AiProvider.DEEPSEEK -> DEEPSEEK_BASE_URL
            AiProvider.ANTHROPIC -> ANTHROPIC_BASE_URL
            AiProvider.GEMINI -> error("Gemini uses GeminiDirectRestClient")
        }
    }

    internal fun compatibilityProfile(provider: AiProvider, modelId: String): ProviderCompatibilityProfile {
        val lower = modelId.lowercase()
        return when (provider) {
            AiProvider.OPENAI -> ProviderCompatibilityProfile(
                supportsStreamOptions = true,
                supportsJsonObjectFormat = true,
                supportsNativePdfDocument = false,
                maxTokensCeiling = 16_384
            )
            AiProvider.GROQ -> ProviderCompatibilityProfile(
                // Groq routes intermittently reject `stream_options` with HTTP 400 depending on model
                supportsStreamOptions = false,
                supportsJsonObjectFormat = true,
                supportsNativePdfDocument = false,
                maxTokensCeiling = 8_192
            )
            AiProvider.OPENROUTER -> ProviderCompatibilityProfile(
                // Free-tier upstream providers behind OpenRouter frequently reject `stream_options`
                // and strict `response_format` with HTTP 400 — keep streaming & JSON maximally compatible
                supportsStreamOptions = false,
                supportsJsonObjectFormat = false,
                supportsNativePdfDocument = false,
                maxTokensCeiling = 8_192
            )
            AiProvider.DEEPSEEK -> ProviderCompatibilityProfile(
                supportsStreamOptions = false,
                supportsJsonObjectFormat = !lower.contains("reasoner"),
                supportsNativePdfDocument = false,
                maxTokensCeiling = 8_192
            )
            AiProvider.ANTHROPIC -> ProviderCompatibilityProfile(
                supportsStreamOptions = false,
                supportsJsonObjectFormat = false,
                supportsNativePdfDocument = true,
                maxTokensCeiling = 8_192
            )
            AiProvider.GEMINI -> ProviderCompatibilityProfile(
                supportsStreamOptions = false,
                supportsJsonObjectFormat = true,
                supportsNativePdfDocument = true,
                maxTokensCeiling = 8_192
            )
        }
    }

    fun parseApiKeys(rawInput: String): List<String> =
        rawInput
            .split('\n', '\r', ',', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    private fun orderKeysForAttempt(keys: List<String>, nowMs: Long = System.currentTimeMillis()): List<String> {
        if (keys.size <= 1) return keys
        val ready = mutableListOf<String>()
        val cooling = mutableListOf<Pair<String, Long>>()
        for (key in keys) {
            val hash = apiKeyFingerprint(key)
            val until = keyCooldownUntilByHash[hash]
            if (until == null || nowMs >= until) {
                if (until != null) keyCooldownUntilByHash.remove(hash, until)
                ready.add(key)
            } else {
                cooling.add(key to until)
            }
        }
        return ready + cooling.sortedBy { it.second }.map { it.first }
    }

    private fun markKeyCoolingDown(cleanKey: String, cooldownMs: Long) {
        if (cleanKey.isBlank()) return
        keyCooldownUntilByHash[apiKeyFingerprint(cleanKey)] = System.currentTimeMillis() + cooldownMs
    }

    private fun markKeyHealthy(cleanKey: String) {
        if (cleanKey.isBlank()) return
        keyCooldownUntilByHash.remove(apiKeyFingerprint(cleanKey))
    }

    fun candidateModelsForProvider(
        provider: AiProvider,
        preferredModel: GeminiModelOption?
    ): List<String> {
        val providerModels = GeminiModelOption.forProvider(provider).map { it.modelId }
        val ordered = if (preferredModel != null && preferredModel.provider == provider) {
            (listOf(preferredModel.modelId) + providerModels).distinct()
        } else {
            providerModels
        }
        return AiFallbackPolicy.orderByQuotaAvailability(ordered)
    }

    /**
     * Verifies a user-supplied API key for Groq, OpenRouter, OpenAI, DeepSeek, or Anthropic.
     */
    suspend fun testProviderApiKey(
        provider: AiProvider,
        rawApiKey: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        if (provider == AiProvider.GEMINI) {
            return@withContext GeminiDirectRestClient.testApiKey(rawApiKey)
        }
        val keys = parseApiKeys(rawApiKey)
        if (keys.isEmpty()) {
            return@withContext Result.failure(
                IllegalArgumentException("${provider.displayNameEn} API key is empty.")
            )
        }
        val primaryKey = keys.first()
        var conn: HttpURLConnection? = null
        try {
            val baseUrl = resolveBaseUrl(provider)
            val isTestingOverride = baseUrlOverridesForTesting.containsKey(provider)
            // OpenRouter's /models endpoint is public even with invalid keys; verify real keys via /auth/key first.
            if (provider == AiProvider.OPENROUTER && !isTestingOverride) {
                var authConn: HttpURLConnection? = null
                try {
                    authConn = (URL("$baseUrl/auth/key").openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = CONNECT_TIMEOUT_MS
                        readTimeout = 15_000
                        setRequestProperty("Accept", "application/json")
                        applyAuthHeaders(this, provider, primaryKey)
                    }
                    val authCode = authConn.responseCode
                    val authBody = readStreamText(if (authCode in 200..299) authConn.inputStream else authConn.errorStream)
                    if (authCode in 200..299) {
                        markKeyHealthy(primaryKey)
                        return@withContext Result.success(
                            GeminiModelOption.forProvider(provider).map { it.modelId }
                        )
                    }
                    if (authCode == 401 || authCode == 403) {
                        return@withContext Result.failure(
                            GeminiApiHttpException(authCode, parseErrorMessage(provider, authBody, authCode))
                        )
                    }
                } finally {
                    authConn?.disconnect()
                }
            }
            val endpoint = "$baseUrl/models"
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                applyAuthHeaders(this, provider, primaryKey)
            }
            val code = conn.responseCode
            val body = readStreamText(if (code in 200..299) conn.inputStream else conn.errorStream)
            if (code in 200..299) {
                markKeyHealthy(primaryKey)
                val discovered = parseModelsList(body)
                val fallbackList = GeminiModelOption.forProvider(provider).map { it.modelId }
                return@withContext Result.success(discovered.ifEmpty { fallbackList })
            }
            val errMsg = parseErrorMessage(provider, body, code)
            if (code == 404 && provider == AiProvider.ANTHROPIC) {
                val probe = runCatching {
                    generateContent(
                        provider = provider,
                        rawApiKey = primaryKey,
                        modelCandidates = listOf(GeminiModelOption.CLAUDE_3_5_HAIKU.modelId),
                        inlineParts = emptyList(),
                        textPrompt = "Reply with OK.",
                        expectJson = false,
                        maxOutputTokens = 32,
                        readTimeoutMs = 15_000
                    )
                }
                if (probe.isSuccess) {
                    markKeyHealthy(primaryKey)
                    return@withContext Result.success(
                        GeminiModelOption.forProvider(provider).map { it.modelId }
                    )
                }
                return@withContext Result.failure(
                    probe.exceptionOrNull() ?: GeminiApiHttpException(code, errMsg)
                )
            }
            Result.failure(GeminiApiHttpException(code, errMsg))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(EXT_AI_TAG, "Key test failed for ${provider.displayNameEn}: ${AiSecretRedactor.redact(e.message)}")
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Unary text / JSON / multimodal generation for Groq, OpenRouter, OpenAI, DeepSeek, or Anthropic.
     */
    suspend fun generateContent(
        provider: AiProvider,
        rawApiKey: String,
        modelCandidates: List<String>,
        inlineParts: List<RestInlinePart>,
        textPrompt: String,
        expectJson: Boolean = false,
        responseSchemaKey: String? = null,
        readTimeoutMs: Int = DEFAULT_UNARY_READ_TIMEOUT_MS,
        maxOutputTokens: Int = 8_192,
        systemInstruction: String? = null,
        conversationHistory: List<ProviderChatMessage> = emptyList(),
        onAttemptFailed: ((modelId: String, statusCode: Int?, errorMessage: String) -> Unit)? = null
    ): RestGenerateResult = withContext(Dispatchers.IO) {
        val orderedKeys = orderKeysForAttempt(parseApiKeys(rawApiKey))
        if (orderedKeys.isEmpty()) {
            throw GeminiApiHttpException(401, "${provider.displayNameEn} API key is not configured.")
        }
        val effectivePrompt = sanitizePrompt(
            if (expectJson && !responseSchemaKey.isNullOrBlank()) {
                GeminiDirectRestClient.appendJsonContractToPrompt(textPrompt, responseSchemaKey)
            } else {
                textPrompt
            },
            hasInlineParts = inlineParts.any { it.bytes.isNotEmpty() }
        )
        val candidates = AiFallbackPolicy.orderByQuotaAvailability(
            modelCandidates.ifEmpty { GeminiModelOption.forProvider(provider).map { it.modelId } }
        )
        val session = ExtUnarySession(
            provider = provider,
            candidates = candidates,
            primaryRequestedModel = candidates.firstOrNull().orEmpty(),
            inlineParts = inlineParts,
            effectivePrompt = effectivePrompt,
            expectJson = expectJson,
            boundedReadTimeout = readTimeoutMs.coerceIn(1_500, 75_000),
            maxOutputTokens = maxOutputTokens,
            systemInstruction = systemInstruction,
            conversationHistory = conversationHistory,
            onAttemptFailed = onAttemptFailed
        )

        for ((keyIndex, cleanKey) in orderedKeys.withIndex()) {
            currentCoroutineContext().ensureActive()
            val result = tryExternalUnaryWithKey(
                session = session,
                cleanKey = cleanKey,
                hasNextKey = keyIndex < orderedKeys.lastIndex
            )
            if (result != null) return@withContext result
        }
        throw session.lastError ?: IllegalStateException("All ${provider.displayNameEn} model candidates failed.")
    }

    /**
     * Real-time SSE streaming for Groq, OpenRouter, OpenAI, DeepSeek, and Anthropic.
     * Emits cumulative text snapshots matching [GeminiDirectRestClient.streamGenerateContent].
     */
    fun streamGenerateContent(
        provider: AiProvider,
        rawApiKey: String,
        modelCandidates: List<String>,
        inlineParts: List<RestInlinePart>,
        textPrompt: String,
        maxOutputTokens: Int = 8_192,
        readTimeoutMs: Int = DEFAULT_STREAM_READ_TIMEOUT_MS,
        systemInstruction: String? = null,
        conversationHistory: List<ProviderChatMessage> = emptyList(),
        onAttemptFailed: ((modelId: String, statusCode: Int?, errorMessage: String) -> Unit)? = null,
        onCompleted: (modelUsed: String, usage: RestUsage) -> Unit
    ): Flow<String> = flow {
        val orderedKeys = orderKeysForAttempt(parseApiKeys(rawApiKey))
        if (orderedKeys.isEmpty()) {
            throw GeminiApiHttpException(401, "${provider.displayNameEn} API key is not configured.")
        }
        val effectivePrompt = sanitizePrompt(
            textPrompt,
            hasInlineParts = inlineParts.any { it.bytes.isNotEmpty() }
        )
        val candidates = AiFallbackPolicy.orderByQuotaAvailability(
            modelCandidates.ifEmpty { GeminiModelOption.forProvider(provider).map { it.modelId } }
        )
        val session = ExtStreamSession(
            provider = provider,
            candidates = candidates,
            primaryRequestedModel = candidates.firstOrNull().orEmpty(),
            inlineParts = inlineParts,
            effectivePrompt = effectivePrompt,
            maxOutputTokens = maxOutputTokens,
            boundedReadTimeout = readTimeoutMs.coerceIn(1_500, 90_000),
            systemInstruction = systemInstruction,
            conversationHistory = conversationHistory,
            onAttemptFailed = onAttemptFailed,
            onCompleted = onCompleted
        )

        for ((keyIndex, cleanKey) in orderedKeys.withIndex()) {
            currentCoroutineContext().ensureActive()
            val succeeded = tryExternalStreamWithKey(
                session = session,
                cleanKey = cleanKey,
                hasNextKey = keyIndex < orderedKeys.lastIndex,
                onEmitSnapshot = { emit(it) }
            )
            if (succeeded) return@flow
        }

        throw session.lastError ?: IllegalStateException("${provider.displayNameEn} streaming failed.")
    }.flowOn(Dispatchers.IO)

    private sealed interface ExtStepOutcome<out T> {
        data object RetrySameModel : ExtStepOutcome<Nothing>
        data object NextModel : ExtStepOutcome<Nothing>
        data object RotateKey : ExtStepOutcome<Nothing>
        data class Done<T>(val value: T) : ExtStepOutcome<T>
    }

    private class ExtUnarySession(
        val provider: AiProvider,
        val candidates: List<String>,
        val primaryRequestedModel: String,
        val inlineParts: List<RestInlinePart>,
        val effectivePrompt: String,
        val expectJson: Boolean,
        val boundedReadTimeout: Int,
        val maxOutputTokens: Int,
        val systemInstruction: String?,
        val conversationHistory: List<ProviderChatMessage>,
        val onAttemptFailed: ((modelId: String, statusCode: Int?, errorMessage: String) -> Unit)?
    ) {
        var lastError: Throwable? = null
    }

    private class ExtRetryFlags(
        var useJsonFormat: Boolean = false,
        var includeStreamOptions: Boolean = false,
        var allowMultimodal: Boolean = true
    ) {
        var transientRetries: Int = 0
        var schemaFallbackCount: Int = 0
    }

    private suspend fun tryExternalUnaryWithKey(
        session: ExtUnarySession,
        cleanKey: String,
        hasNextKey: Boolean
    ): RestGenerateResult? {
        var keyInvalid = false
        var keyHitQuota = false
        var keyHitOverload = false

        for (modelId in session.candidates) {
            currentCoroutineContext().ensureActive()
            val profile = compatibilityProfile(session.provider, modelId)
            val flags = ExtRetryFlags(
                useJsonFormat = session.expectJson && profile.supportsJsonObjectFormat,
                allowMultimodal = session.inlineParts.isNotEmpty()
            )
            while (true) {
                currentCoroutineContext().ensureActive()
                val step = executeExternalUnaryAttempt(
                    session = session,
                    modelId = modelId,
                    cleanKey = cleanKey,
                    hasNextKey = hasNextKey,
                    flags = flags,
                    onKeyInvalid = { keyInvalid = true },
                    onQuota = { keyHitQuota = true },
                    onOverload = { keyHitOverload = true }
                )
                when (step) {
                    is ExtStepOutcome.Done -> return step.value
                    ExtStepOutcome.RetrySameModel -> continue
                    ExtStepOutcome.NextModel -> break
                    ExtStepOutcome.RotateKey -> break
                }
            }
            if (keyInvalid) break
        }

        if (hasNextKey) {
            when {
                keyInvalid || keyHitQuota -> markKeyCoolingDown(cleanKey, KEY_QUOTA_COOLDOWN_MS)
                keyHitOverload -> markKeyCoolingDown(cleanKey, KEY_OVERLOAD_COOLDOWN_MS)
            }
        }
        return null
    }

    private suspend fun executeExternalUnaryAttempt(
        session: ExtUnarySession,
        modelId: String,
        cleanKey: String,
        hasNextKey: Boolean,
        flags: ExtRetryFlags,
        onKeyInvalid: () -> Unit,
        onQuota: () -> Unit,
        onOverload: () -> Unit
    ): ExtStepOutcome<RestGenerateResult> {
        val provider = session.provider
        var conn: HttpURLConnection? = null
        var cancelHandle: kotlinx.coroutines.DisposableHandle? = null
        return try {
            val endpoint = buildGenerationEndpoint(provider)
            val payload = buildProviderPayload(
                provider = provider,
                modelId = modelId,
                inlineParts = if (flags.allowMultimodal) session.inlineParts else emptyList(),
                textPrompt = session.effectivePrompt,
                systemInstruction = session.systemInstruction,
                conversationHistory = session.conversationHistory,
                stream = false,
                includeStreamOptions = false,
                useJsonObjectFormat = flags.useJsonFormat,
                maxOutputTokens = session.maxOutputTokens
            )
            val opened = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = session.boundedReadTimeout
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                applyAuthHeaders(this, provider, cleanKey)
            }
            conn = opened
            cancelHandle = currentCoroutineContext()[kotlinx.coroutines.Job]?.invokeOnCompletion { cause ->
                if (cause != null) runCatching { opened.disconnect() }
            }
            OutputStreamWriter(opened.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload)
                writer.flush()
            }

            val code = opened.responseCode
            val body = readStreamText(if (code in 200..299) opened.inputStream else opened.errorStream)
            if (code !in 200..299) {
                val errMsg = parseErrorMessage(provider, body, code)
                val httpEx = GeminiApiHttpException(code, errMsg)
                session.lastError = httpEx
                session.onAttemptFailed?.invoke(modelId, code, errMsg)
                Log.w(EXT_AI_TAG, "${provider.displayNameEn} ($modelId) HTTP $code: ${AiSecretRedactor.redact(errMsg)}")

                if (code == 400 && flags.schemaFallbackCount < 2) {
                    if (flags.useJsonFormat) {
                        flags.useJsonFormat = false
                        flags.schemaFallbackCount++
                        return ExtStepOutcome.RetrySameModel
                    }
                    if (flags.allowMultimodal) {
                        flags.allowMultimodal = false
                        flags.schemaFallbackCount++
                        return ExtStepOutcome.RetrySameModel
                    }
                }
                if (code == 401 || code == 403) {
                    onKeyInvalid()
                    if (hasNextKey) return ExtStepOutcome.RotateKey else throw httpEx
                }
                if (code == 413 || code == 400) throw httpEx
                if (code == 429 || code == 404) {
                    if (code == 429) onQuota()
                    if (!hasNextKey || code == 404) {
                        AiFallbackPolicy.markModelExhausted(
                            modelId = modelId,
                            errorMessage = errMsg,
                            isDailyOrUnavailable = code == 404,
                            isUnavailable404 = code == 404
                        )
                    }
                    return ExtStepOutcome.NextModel
                }
                if (AiRetryPolicy.isTransientServerStatus(code)) {
                    onOverload()
                    if (flags.transientRetries < AiRetryPolicy.DEFAULT_MAX_TRANSIENT_RETRIES) {
                        val backoffMs = AiRetryPolicy.computeBackoffWithJitterMs(flags.transientRetries)
                        flags.transientRetries++
                        Log.w(
                            EXT_AI_TAG,
                            "${provider.displayNameEn} ($modelId) transient HTTP $code — backoff ${backoffMs}ms (retry ${flags.transientRetries}/${AiRetryPolicy.DEFAULT_MAX_TRANSIENT_RETRIES})"
                        )
                        if (backoffMs > 0L) delay(backoffMs)
                        return ExtStepOutcome.RetrySameModel
                    }
                    AiFallbackPolicy.markModelTemporarilyOverloaded(modelId)
                    return ExtStepOutcome.NextModel
                }
                throw httpEx
            }

            markKeyHealthy(cleanKey)
            val root = try {
                JSONObject(body)
            } catch (je: Exception) {
                throw AiInvalidJsonResponseException(
                    provider = provider,
                    modelId = modelId,
                    detail = "Non-JSON HTTP $code body: ${body.take(180)}",
                    cause = je
                )
            }
            parseEmbeddedErrorPayload(provider, root)?.let { embedded ->
                session.lastError = embedded
                session.onAttemptFailed?.invoke(modelId, embedded.statusCode, embedded.message)
                if (AiRetryPolicy.isTransientServerStatus(embedded.statusCode) &&
                    flags.transientRetries < AiRetryPolicy.DEFAULT_MAX_TRANSIENT_RETRIES
                ) {
                    val backoffMs = AiRetryPolicy.computeBackoffWithJitterMs(flags.transientRetries)
                    flags.transientRetries++
                    if (backoffMs > 0L) delay(backoffMs)
                    return ExtStepOutcome.RetrySameModel
                }
                if (AiRetryPolicy.isPermanentNonRetryableStatus(embedded.statusCode)) throw embedded
                return ExtStepOutcome.NextModel
            }

            val (rawText, usage, reportedModel) = if (provider == AiProvider.ANTHROPIC) {
                parseAnthropicUnaryResponse(root)
            } else {
                parseOpenAiUnaryResponse(root)
            }
            val finalText = if (session.expectJson) extractJsonObject(rawText) else rawText
            if (finalText.isBlank()) {
                val emptyMsg = "${provider.displayNameEn} returned an empty response for $modelId."
                session.onAttemptFailed?.invoke(modelId, code, emptyMsg)
                session.lastError = IllegalStateException(emptyMsg)
                return ExtStepOutcome.NextModel
            }

            AiFallbackPolicy.markModelHealthy(modelId)
            val actualModel = reportedModel.ifBlank { modelId }
            val wasFallback = !modelId.equals(session.primaryRequestedModel, ignoreCase = true)
            ExtStepOutcome.Done(
                RestGenerateResult(
                    text = finalText,
                    modelUsed = actualModel,
                    usage = usage.copy(
                        requestedModelId = session.primaryRequestedModel.ifBlank { modelId },
                        actualModelVersion = actualModel,
                        wasFallback = wasFallback
                    ),
                    requestedModelId = session.primaryRequestedModel.ifBlank { modelId },
                    wasFallback = wasFallback
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: GeminiApiHttpException) {
            session.lastError = e
            if (AiRetryPolicy.isPermanentNonRetryableStatus(e.statusCode)) throw e
            ExtStepOutcome.NextModel
        } catch (e: AiInvalidJsonResponseException) {
            session.lastError = e
            session.onAttemptFailed?.invoke(modelId, null, AiSecretRedactor.redact(e.message))
            throw e
        } catch (e: SocketTimeoutException) {
            session.lastError = e
            onOverload()
            session.onAttemptFailed?.invoke(modelId, 408, "SocketTimeoutException: ${e.localizedMessage ?: "timed out"}")
            if (flags.transientRetries < AiRetryPolicy.DEFAULT_MAX_TRANSIENT_RETRIES) {
                val backoffMs = AiRetryPolicy.computeBackoffWithJitterMs(flags.transientRetries)
                flags.transientRetries++
                if (backoffMs > 0L) delay(backoffMs)
                return ExtStepOutcome.RetrySameModel
            }
            AiFallbackPolicy.markModelTemporarilyOverloaded(modelId)
            ExtStepOutcome.NextModel
        } catch (e: Exception) {
            session.lastError = e
            session.onAttemptFailed?.invoke(modelId, null, AiSecretRedactor.redact(e.localizedMessage ?: e.javaClass.simpleName))
            val isOfflineOrDns = e is java.net.UnknownHostException || e is java.net.ConnectException
            if (isOfflineOrDns) throw e
            ExtStepOutcome.NextModel
        } finally {
            cancelHandle?.dispose()
            conn?.disconnect()
        }
    }

    private class ExtStreamSession(
        val provider: AiProvider,
        val candidates: List<String>,
        val primaryRequestedModel: String,
        val inlineParts: List<RestInlinePart>,
        val effectivePrompt: String,
        val maxOutputTokens: Int,
        val boundedReadTimeout: Int,
        val systemInstruction: String?,
        val conversationHistory: List<ProviderChatMessage>,
        val onAttemptFailed: ((modelId: String, statusCode: Int?, errorMessage: String) -> Unit)?,
        val onCompleted: (modelUsed: String, usage: RestUsage) -> Unit
    ) {
        var lastError: Throwable? = null
    }

    private suspend fun tryExternalStreamWithKey(
        session: ExtStreamSession,
        cleanKey: String,
        hasNextKey: Boolean,
        onEmitSnapshot: suspend (String) -> Unit
    ): Boolean {
        var keyInvalid = false
        var keyHitQuota = false
        var keyHitOverload = false
        var succeeded = false

        for (modelId in session.candidates) {
            currentCoroutineContext().ensureActive()
            val profile = compatibilityProfile(session.provider, modelId)
            val flags = ExtRetryFlags(
                includeStreamOptions = profile.supportsStreamOptions,
                allowMultimodal = session.inlineParts.isNotEmpty()
            )
            while (true) {
                currentCoroutineContext().ensureActive()
                val step = executeExternalStreamAttempt(
                    session = session,
                    modelId = modelId,
                    cleanKey = cleanKey,
                    hasNextKey = hasNextKey,
                    flags = flags,
                    onKeyInvalid = { keyInvalid = true },
                    onQuota = { keyHitQuota = true },
                    onOverload = { keyHitOverload = true },
                    onEmitSnapshot = onEmitSnapshot
                )
                when (step) {
                    is ExtStepOutcome.Done -> {
                        succeeded = step.value
                        break
                    }
                    ExtStepOutcome.RetrySameModel -> continue
                    ExtStepOutcome.NextModel -> break
                    ExtStepOutcome.RotateKey -> break
                }
            }
            if (succeeded || keyInvalid) break
        }
        if (succeeded) return true
        if (hasNextKey) {
            when {
                keyInvalid || keyHitQuota -> markKeyCoolingDown(cleanKey, KEY_QUOTA_COOLDOWN_MS)
                keyHitOverload -> markKeyCoolingDown(cleanKey, KEY_OVERLOAD_COOLDOWN_MS)
            }
        }
        return false
    }

    private suspend fun executeExternalStreamAttempt(
        session: ExtStreamSession,
        modelId: String,
        cleanKey: String,
        hasNextKey: Boolean,
        flags: ExtRetryFlags,
        onKeyInvalid: () -> Unit,
        onQuota: () -> Unit,
        onOverload: () -> Unit,
        onEmitSnapshot: suspend (String) -> Unit
    ): ExtStepOutcome<Boolean> {
        val provider = session.provider
        var conn: HttpURLConnection? = null
        var cancelHandle: kotlinx.coroutines.DisposableHandle? = null
        val accumulated = StringBuilder()
        var latestUsage = RestUsage()
        var latestFinishReason = ""
        var reportedModel = ""
        var emittedAny = false

        return try {
            val endpoint = buildGenerationEndpoint(provider)
            val payload = buildProviderPayload(
                provider = provider,
                modelId = modelId,
                inlineParts = if (flags.allowMultimodal) session.inlineParts else emptyList(),
                textPrompt = session.effectivePrompt,
                systemInstruction = session.systemInstruction,
                conversationHistory = session.conversationHistory,
                stream = true,
                includeStreamOptions = flags.includeStreamOptions,
                useJsonObjectFormat = false,
                maxOutputTokens = session.maxOutputTokens
            )
            val opened = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = session.boundedReadTimeout
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "text/event-stream")
                applyAuthHeaders(this, provider, cleanKey)
            }
            conn = opened
            cancelHandle = currentCoroutineContext()[kotlinx.coroutines.Job]?.invokeOnCompletion { cause ->
                if (cause != null) runCatching { opened.disconnect() }
            }
            OutputStreamWriter(opened.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload)
                writer.flush()
            }

            val code = opened.responseCode
            if (code !in 200..299) {
                val errBody = readStreamText(opened.errorStream)
                val errMsg = parseErrorMessage(provider, errBody, code)
                val httpEx = GeminiApiHttpException(code, errMsg)
                session.lastError = httpEx
                session.onAttemptFailed?.invoke(modelId, code, errMsg)
                Log.w(EXT_AI_TAG, "Streaming ${provider.displayNameEn} ($modelId) HTTP $code: ${AiSecretRedactor.redact(errMsg)}")

                if (code == 400 && flags.schemaFallbackCount < 2) {
                    if (flags.includeStreamOptions) {
                        flags.includeStreamOptions = false
                        flags.schemaFallbackCount++
                        return ExtStepOutcome.RetrySameModel
                    }
                    if (flags.allowMultimodal) {
                        flags.allowMultimodal = false
                        flags.schemaFallbackCount++
                        return ExtStepOutcome.RetrySameModel
                    }
                }
                if (code == 401 || code == 403) {
                    onKeyInvalid()
                    if (hasNextKey) return ExtStepOutcome.RotateKey else throw httpEx
                }
                if (code == 413 || code == 400) throw httpEx
                if (code == 429 || code == 404) {
                    if (code == 429) onQuota()
                    if (!hasNextKey || code == 404) {
                        AiFallbackPolicy.markModelExhausted(
                            modelId = modelId,
                            errorMessage = errMsg,
                            isDailyOrUnavailable = code == 404,
                            isUnavailable404 = code == 404
                        )
                    }
                    return ExtStepOutcome.NextModel
                }
                if (AiRetryPolicy.isTransientServerStatus(code)) {
                    onOverload()
                    if (flags.transientRetries < AiRetryPolicy.DEFAULT_MAX_TRANSIENT_RETRIES) {
                        val backoffMs = AiRetryPolicy.computeBackoffWithJitterMs(flags.transientRetries)
                        flags.transientRetries++
                        if (backoffMs > 0L) delay(backoffMs)
                        return ExtStepOutcome.RetrySameModel
                    }
                    AiFallbackPolicy.markModelTemporarilyOverloaded(modelId)
                    return ExtStepOutcome.NextModel
                }
                throw httpEx
            }

            markKeyHealthy(cleanKey)
            var streamEmbeddedError: GeminiApiHttpException? = null
            SseEventStreamParser.readEvents(opened.inputStream) { sseEvent ->
                val obj = runCatching { JSONObject(sseEvent.data) }.getOrNull() ?: return@readEvents
                parseEmbeddedErrorPayload(provider, obj)?.let { embedded ->
                    streamEmbeddedError = embedded
                    return@readEvents
                }
                val delta = if (provider == AiProvider.ANTHROPIC) {
                    parseAnthropicSseDelta(obj, sseEvent.eventType)
                } else {
                    parseOpenAiSseDelta(obj)
                } ?: return@readEvents

                if (delta.modelVersion.isNotEmpty()) reportedModel = delta.modelVersion
                if (delta.finishReason.isNotEmpty()) latestFinishReason = delta.finishReason
                if (delta.usage != null) latestUsage = mergeUsage(latestUsage, delta.usage)
                if (delta.textPiece.isNotEmpty()) {
                    emittedAny = true
                    accumulated.append(delta.textPiece)
                    onEmitSnapshot(accumulated.toString())
                }
            }

            val embedded = streamEmbeddedError
            if (embedded != null) {
                if (emittedAny && accumulated.isNotBlank()) {
                    throw AiStreamingInterruptedException(
                        partialText = accumulated.toString(),
                        provider = provider,
                        modelId = modelId,
                        reason = "HTTP ${embedded.statusCode}",
                        cause = embedded
                    )
                }
                session.lastError = embedded
                session.onAttemptFailed?.invoke(modelId, embedded.statusCode, embedded.message)
                if (AiRetryPolicy.isTransientServerStatus(embedded.statusCode) &&
                    flags.transientRetries < AiRetryPolicy.DEFAULT_MAX_TRANSIENT_RETRIES
                ) {
                    val backoffMs = AiRetryPolicy.computeBackoffWithJitterMs(flags.transientRetries)
                    flags.transientRetries++
                    if (backoffMs > 0L) delay(backoffMs)
                    return ExtStepOutcome.RetrySameModel
                }
                if (AiRetryPolicy.isPermanentNonRetryableStatus(embedded.statusCode)) throw embedded
                return ExtStepOutcome.NextModel
            }

            if (accumulated.isNotBlank()) {
                AiFallbackPolicy.markModelHealthy(modelId)
                val actualModel = reportedModel.ifBlank { modelId }
                val wasFallback = !modelId.equals(session.primaryRequestedModel, ignoreCase = true)
                val normalizedFinish = normalizeFinishReason(latestFinishReason)
                session.onCompleted(
                    actualModel,
                    latestUsage.copy(
                        finishReason = normalizedFinish,
                        requestedModelId = session.primaryRequestedModel.ifBlank { modelId },
                        actualModelVersion = actualModel,
                        wasFallback = wasFallback
                    )
                )
                ExtStepOutcome.Done(true)
            } else {
                val emptyMsg = "${provider.displayNameEn} ($modelId) returned an empty stream."
                session.onAttemptFailed?.invoke(modelId, code, emptyMsg)
                session.lastError = IllegalStateException(emptyMsg)
                ExtStepOutcome.NextModel
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: AiStreamingInterruptedException) {
            throw e
        } catch (e: GeminiApiHttpException) {
            session.lastError = e
            if (emittedAny && accumulated.isNotBlank()) {
                throw AiStreamingInterruptedException(
                    partialText = accumulated.toString(),
                    provider = provider,
                    modelId = modelId,
                    reason = "HTTP ${e.statusCode}",
                    cause = e
                )
            }
            if (AiRetryPolicy.isPermanentNonRetryableStatus(e.statusCode)) throw e
            ExtStepOutcome.NextModel
        } catch (e: SocketTimeoutException) {
            session.lastError = e
            onOverload()
            session.onAttemptFailed?.invoke(modelId, 408, "SocketTimeoutException: ${e.localizedMessage ?: "timed out"}")
            if (emittedAny && accumulated.isNotBlank()) {
                throw AiStreamingInterruptedException(
                    partialText = accumulated.toString(),
                    provider = provider,
                    modelId = modelId,
                    reason = "StreamTimeout",
                    cause = e
                )
            }
            if (flags.transientRetries < AiRetryPolicy.DEFAULT_MAX_TRANSIENT_RETRIES) {
                val backoffMs = AiRetryPolicy.computeBackoffWithJitterMs(flags.transientRetries)
                flags.transientRetries++
                if (backoffMs > 0L) delay(backoffMs)
                return ExtStepOutcome.RetrySameModel
            }
            AiFallbackPolicy.markModelTemporarilyOverloaded(modelId)
            ExtStepOutcome.NextModel
        } catch (e: Exception) {
            session.lastError = e
            session.onAttemptFailed?.invoke(modelId, null, AiSecretRedactor.redact(e.localizedMessage ?: e.javaClass.simpleName))
            if (emittedAny && accumulated.isNotBlank()) {
                throw AiStreamingInterruptedException(
                    partialText = accumulated.toString(),
                    provider = provider,
                    modelId = modelId,
                    reason = e.javaClass.simpleName,
                    cause = e
                )
            }
            val isOfflineOrDns = e is java.net.UnknownHostException || e is java.net.ConnectException
            if (isOfflineOrDns) throw e
            ExtStepOutcome.NextModel
        } finally {
            cancelHandle?.dispose()
            conn?.disconnect()
        }
    }

    // ─── Per-Provider Endpoint & Auth Builders ──────────────────────────────────

    internal fun buildGenerationEndpoint(provider: AiProvider): String {
        val baseUrl = resolveBaseUrl(provider)
        return when (provider) {
            AiProvider.OPENAI, AiProvider.GROQ, AiProvider.OPENROUTER, AiProvider.DEEPSEEK ->
                "$baseUrl/chat/completions"
            AiProvider.ANTHROPIC -> "$baseUrl/messages"
            AiProvider.GEMINI -> error("Gemini uses GeminiDirectRestClient")
        }
    }

    private fun applyAuthHeaders(conn: HttpURLConnection, provider: AiProvider, cleanKey: String) {
        when (provider) {
            AiProvider.OPENAI, AiProvider.GROQ, AiProvider.DEEPSEEK -> {
                conn.setRequestProperty("Authorization", "Bearer $cleanKey")
            }
            AiProvider.OPENROUTER -> {
                conn.setRequestProperty("Authorization", "Bearer $cleanKey")
                conn.setRequestProperty("HTTP-Referer", "https://scholarai.app")
                conn.setRequestProperty("X-Title", "ScholarAI")
            }
            AiProvider.ANTHROPIC -> {
                conn.setRequestProperty("x-api-key", cleanKey)
                conn.setRequestProperty("anthropic-version", ANTHROPIC_API_VERSION)
            }
            AiProvider.GEMINI -> {
                conn.setRequestProperty("x-goog-api-key", cleanKey)
            }
        }
    }

    // ─── Per-Provider Request Builders (HTTP 400 Prevention) ──────────────────────

    internal fun buildProviderPayload(
        provider: AiProvider,
        modelId: String,
        inlineParts: List<RestInlinePart>,
        textPrompt: String,
        systemInstruction: String? = null,
        conversationHistory: List<ProviderChatMessage> = emptyList(),
        stream: Boolean,
        includeStreamOptions: Boolean,
        useJsonObjectFormat: Boolean,
        maxOutputTokens: Int
    ): String = when (provider) {
        AiProvider.ANTHROPIC -> buildAnthropicPayload(
            modelId = modelId,
            inlineParts = inlineParts,
            textPrompt = textPrompt,
            systemInstruction = systemInstruction,
            conversationHistory = conversationHistory,
            stream = stream,
            maxOutputTokens = maxOutputTokens
        )
        AiProvider.OPENAI, AiProvider.GROQ, AiProvider.OPENROUTER, AiProvider.DEEPSEEK ->
            buildOpenAiCompatiblePayload(
                provider = provider,
                modelId = modelId,
                inlineParts = inlineParts,
                textPrompt = textPrompt,
                systemInstruction = systemInstruction,
                conversationHistory = conversationHistory,
                stream = stream,
                includeStreamOptions = includeStreamOptions,
                useJsonObjectFormat = useJsonObjectFormat,
                maxOutputTokens = maxOutputTokens
            )
        AiProvider.GEMINI -> error("Gemini uses GeminiDirectRestClient")
    }

    internal fun buildOpenAiCompatiblePayload(
        provider: AiProvider,
        modelId: String,
        inlineParts: List<RestInlinePart>,
        textPrompt: String,
        systemInstruction: String? = null,
        conversationHistory: List<ProviderChatMessage> = emptyList(),
        stream: Boolean,
        includeStreamOptions: Boolean = false,
        useJsonObjectFormat: Boolean = false,
        maxOutputTokens: Int
    ): String {
        val modelOption = GeminiModelOption.findExactOrNull(modelId)
        val profile = compatibilityProfile(provider, modelId)
        val supportsVision = modelOption?.supportsVision ?: (provider == AiProvider.OPENAI)
        val imageParts = if (supportsVision) {
            inlineParts.filter { part ->
                val mime = normalizeMimeType(part.mimeType)
                part.bytes.isNotEmpty() && mime in SUPPORTED_IMAGE_MIME_TYPES
            }
        } else {
            emptyList()
        }

        val messages = JSONArray()
        val cleanSystem = systemInstruction?.trim().orEmpty()
        if (cleanSystem.isNotEmpty()) {
            messages.put(JSONObject().put("role", "system").put("content", cleanSystem))
        }

        // Preserve valid non-empty prior conversation turns with normalized roles
        for (turn in conversationHistory) {
            val content = turn.content.trim()
            if (content.isEmpty()) continue
            val role = when (turn.role.trim().lowercase()) {
                "assistant", "model", "tutor" -> "assistant"
                else -> "user"
            }
            messages.put(JSONObject().put("role", role).put("content", content))
        }

        val safePrompt = sanitizePrompt(textPrompt, hasInlineParts = imageParts.isNotEmpty())
        val userMsg = JSONObject().put("role", "user")
        if (imageParts.isEmpty()) {
            userMsg.put("content", safePrompt)
        } else {
            val contentArr = JSONArray()
            for (part in imageParts) {
                val normalizedMime = normalizeMimeType(part.mimeType)
                if (!part.label.isNullOrBlank()) {
                    contentArr.put(JSONObject().put("type", "text").put("text", part.label.trim()))
                }
                val b64 = Base64.encodeToString(part.bytes, Base64.NO_WRAP)
                contentArr.put(
                    JSONObject()
                        .put("type", "image_url")
                        .put(
                            "image_url",
                            JSONObject().put("url", "data:$normalizedMime;base64,$b64")
                        )
                )
            }
            contentArr.put(JSONObject().put("type", "text").put("text", safePrompt))
            userMsg.put("content", contentArr)
        }
        messages.put(userMsg)

        val safeMaxTokens = maxOutputTokens.coerceIn(16, profile.maxTokensCeiling)
        val root = JSONObject()
            .put("model", modelId)
            .put("messages", messages)
            .put("max_tokens", safeMaxTokens)
            .put("stream", stream)

        if (stream && includeStreamOptions && profile.supportsStreamOptions) {
            root.put("stream_options", JSONObject().put("include_usage", true))
        }
        if (!stream && useJsonObjectFormat && profile.supportsJsonObjectFormat) {
            root.put("response_format", JSONObject().put("type", "json_object"))
        }
        return root.toString()
    }

    internal fun buildAnthropicPayload(
        modelId: String,
        inlineParts: List<RestInlinePart>,
        textPrompt: String,
        systemInstruction: String? = null,
        conversationHistory: List<ProviderChatMessage> = emptyList(),
        stream: Boolean,
        maxOutputTokens: Int
    ): String {
        val profile = compatibilityProfile(AiProvider.ANTHROPIC, modelId)
        val messages = JSONArray()

        // Anthropic requires strict alternating user/assistant messages starting with user
        val sanitizedTurns = mutableListOf<Pair<String, String>>()
        for (turn in conversationHistory) {
            val content = turn.content.trim()
            if (content.isEmpty()) continue
            val role = when (turn.role.trim().lowercase()) {
                "assistant", "model", "tutor" -> "assistant"
                else -> "user"
            }
            if (sanitizedTurns.isEmpty() && role == "assistant") continue
            if (sanitizedTurns.isNotEmpty() && sanitizedTurns.last().first == role) {
                val prev = sanitizedTurns.removeAt(sanitizedTurns.lastIndex)
                sanitizedTurns.add(role to "${prev.second}\n\n$content")
            } else {
                sanitizedTurns.add(role to content)
            }
        }
        for ((role, content) in sanitizedTurns) {
            messages.put(JSONObject().put("role", role).put("content", content))
        }

        val contentArr = JSONArray()
        for (part in inlineParts) {
            if (part.bytes.isEmpty()) continue
            val mime = normalizeMimeType(part.mimeType)
            when {
                mime == "application/pdf" -> {
                    if (!part.label.isNullOrBlank()) {
                        contentArr.put(JSONObject().put("type", "text").put("text", part.label.trim()))
                    }
                    val b64 = Base64.encodeToString(part.bytes, Base64.NO_WRAP)
                    contentArr.put(
                        JSONObject()
                            .put("type", "document")
                            .put(
                                "source",
                                JSONObject()
                                    .put("type", "base64")
                                    .put("media_type", "application/pdf")
                                    .put("data", b64)
                            )
                    )
                }
                mime in SUPPORTED_IMAGE_MIME_TYPES -> {
                    if (!part.label.isNullOrBlank()) {
                        contentArr.put(JSONObject().put("type", "text").put("text", part.label.trim()))
                    }
                    val b64 = Base64.encodeToString(part.bytes, Base64.NO_WRAP)
                    contentArr.put(
                        JSONObject()
                            .put("type", "image")
                            .put(
                                "source",
                                JSONObject()
                                    .put("type", "base64")
                                    .put("media_type", mime)
                                    .put("data", b64)
                            )
                    )
                }
            }
        }

        val safePrompt = sanitizePrompt(textPrompt, hasInlineParts = contentArr.length() > 0)
        contentArr.put(JSONObject().put("type", "text").put("text", safePrompt))

        // If the last history message was also "user", merge cleanly to satisfy Anthropic alternating roles
        if (messages.length() > 0 && messages.optJSONObject(messages.length() - 1)?.optString("role") == "user") {
            val prevText = messages.optJSONObject(messages.length() - 1)?.optString("content").orEmpty()
            messages.remove(messages.length() - 1)
            val mergedArr = JSONArray()
            if (prevText.isNotBlank()) {
                mergedArr.put(JSONObject().put("type", "text").put("text", prevText))
            }
            for (i in 0 until contentArr.length()) {
                mergedArr.put(contentArr.get(i))
            }
            messages.put(JSONObject().put("role", "user").put("content", mergedArr))
        } else {
            messages.put(JSONObject().put("role", "user").put("content", contentArr))
        }

        val safeMaxTokens = maxOutputTokens.coerceIn(16, profile.maxTokensCeiling)
        val root = JSONObject()
            .put("model", modelId)
            .put("max_tokens", safeMaxTokens)
            .put("messages", messages)
            .put("stream", stream)

        val cleanSystem = systemInstruction?.trim().orEmpty()
        if (cleanSystem.isNotEmpty()) {
            root.put("system", cleanSystem)
        }
        return root.toString()
    }

    private fun normalizeMimeType(raw: String): String {
        val lower = raw.trim().lowercase()
        return if (lower == "image/jpg") "image/jpeg" else lower
    }

    private fun sanitizePrompt(rawPrompt: String, hasInlineParts: Boolean): String {
        val trimmed = rawPrompt.trim()
        if (trimmed.isNotEmpty()) return rawPrompt
        return if (hasInlineParts) {
            "Analyze the attached content clearly."
        } else {
            "Hello."
        }
    }

    // ─── Response & SSE Delta Parsers ───────────────────────────────────────────

    internal data class ParsedSseDelta(
        val textPiece: String = "",
        val finishReason: String = "",
        val modelVersion: String = "",
        val usage: RestUsage? = null
    )

    private fun parseEmbeddedErrorPayload(provider: AiProvider, obj: JSONObject): GeminiApiHttpException? {
        val errObj = obj.optJSONObject("error") ?: return null
        val message = errObj.optString("message").ifBlank { errObj.toString() }.trim()
        val rawCode = errObj.optInt("code", 0).takeIf { it in 400..599 }
            ?: errObj.optString("status").toIntOrNull()?.takeIf { it in 400..599 }
            ?: 500
        return GeminiApiHttpException(
            rawCode,
            "HTTP $rawCode (${provider.displayNameEn}): ${AiSecretRedactor.redact(message)}"
        )
    }

    internal fun parseOpenAiUnaryResponse(root: JSONObject): Triple<String, RestUsage, String> {
        val model = root.optString("model", "").trim()
        val choices = root.optJSONArray("choices")
        val first = choices?.optJSONObject(0)
        val finishReason = normalizeFinishReason(first?.optString("finish_reason", "").orEmpty())
        val msg = first?.optJSONObject("message")
        val content = extractOpenAiMessageContent(msg)
        val usageObj = root.optJSONObject("usage")
        val usage = parseOpenAiUsage(usageObj, finishReason)
        return Triple(content, usage, model)
    }

    private fun extractOpenAiMessageContent(msg: JSONObject?): String {
        if (msg == null) return ""
        val raw = msg.opt("content")
        return when (raw) {
            is String -> raw
            is JSONArray -> buildString {
                for (i in 0 until raw.length()) {
                    val part = raw.optJSONObject(i) ?: continue
                    val t = part.optString("text", "")
                    if (t.isNotEmpty()) append(t)
                }
            }
            else -> ""
        }
    }

    internal fun parseAnthropicUnaryResponse(root: JSONObject): Triple<String, RestUsage, String> {
        val model = root.optString("model", "").trim()
        val stopReason = normalizeFinishReason(root.optString("stop_reason", ""))
        val contentArr = root.optJSONArray("content")
        val sb = StringBuilder()
        if (contentArr != null) {
            for (i in 0 until contentArr.length()) {
                val block = contentArr.optJSONObject(i) ?: continue
                if (block.optString("type") == "text") {
                    sb.append(block.optString("text", ""))
                }
            }
        }
        val usage = parseAnthropicUsage(root.optJSONObject("usage"), stopReason)
        return Triple(sb.toString(), usage, model)
    }

    internal fun parseOpenAiSseDelta(obj: JSONObject): ParsedSseDelta? {
        val model = obj.optString("model", "").trim()
        val choices = obj.optJSONArray("choices")
        val first = choices?.optJSONObject(0)
        val deltaObj = first?.optJSONObject("delta")
        val piece = when {
            deltaObj != null && !deltaObj.isNull("content") -> deltaObj.optString("content", "")
            else -> ""
        }
        val finish = first?.takeIf { !it.isNull("finish_reason") }?.optString("finish_reason", "").orEmpty()
        val usageObj = obj.optJSONObject("usage")
        val usage = if (usageObj != null) parseOpenAiUsage(usageObj, finish) else null
        if (piece.isEmpty() && finish.isEmpty() && usage == null && model.isEmpty()) return null
        return ParsedSseDelta(
            textPiece = piece,
            finishReason = finish,
            modelVersion = model,
            usage = usage
        )
    }

    internal fun parseAnthropicSseDelta(obj: JSONObject, eventTypeHint: String = ""): ParsedSseDelta? {
        val type = obj.optString("type", "").ifBlank { eventTypeHint }
        return when (type) {
            "message_start" -> {
                val msg = obj.optJSONObject("message") ?: return null
                val model = msg.optString("model", "").trim()
                val usage = parseAnthropicUsage(msg.optJSONObject("usage"), "")
                ParsedSseDelta(modelVersion = model, usage = usage)
            }
            "content_block_delta" -> {
                val delta = obj.optJSONObject("delta") ?: return null
                if (delta.optString("type") != "text_delta") return null
                val text = delta.optString("text", "")
                if (text.isEmpty()) null else ParsedSseDelta(textPiece = text)
            }
            "message_delta" -> {
                val delta = obj.optJSONObject("delta")
                val stopReason = delta?.optString("stop_reason", "").orEmpty()
                val usage = parseAnthropicUsage(obj.optJSONObject("usage"), stopReason)
                ParsedSseDelta(finishReason = stopReason, usage = usage)
            }
            else -> null
        }
    }

    private fun parseOpenAiUsage(meta: JSONObject?, finishReason: String): RestUsage {
        if (meta == null) return RestUsage(usageMetadataAvailable = false, finishReason = finishReason)
        val prompt = meta.optInt("prompt_tokens", 0)
        val output = meta.optInt("completion_tokens", 0)
        val total = meta.optInt("total_tokens", prompt + output)
        return RestUsage(
            promptTokens = prompt,
            outputTokens = output,
            totalTokens = total,
            usageMetadataAvailable = true,
            finishReason = finishReason
        )
    }

    private fun parseAnthropicUsage(meta: JSONObject?, finishReason: String): RestUsage {
        if (meta == null) return RestUsage(usageMetadataAvailable = false, finishReason = finishReason)
        val prompt = meta.optInt("input_tokens", 0)
        val output = meta.optInt("output_tokens", 0)
        return RestUsage(
            promptTokens = prompt,
            outputTokens = output,
            totalTokens = prompt + output,
            usageMetadataAvailable = prompt > 0 || output > 0,
            finishReason = finishReason
        )
    }

    private fun mergeUsage(base: RestUsage, incoming: RestUsage): RestUsage {
        val prompt = if (incoming.promptTokens > 0) incoming.promptTokens else base.promptTokens
        val output = if (incoming.outputTokens > 0) incoming.outputTokens else base.outputTokens
        val total = if (incoming.totalTokens > 0) incoming.totalTokens else (prompt + output)
        return base.copy(
            promptTokens = prompt,
            outputTokens = output,
            totalTokens = total,
            usageMetadataAvailable = base.usageMetadataAvailable || incoming.usageMetadataAvailable,
            finishReason = incoming.finishReason.ifBlank { base.finishReason }
        )
    }

    internal fun normalizeFinishReason(raw: String): String = when (raw.trim().lowercase()) {
        "stop", "end_turn", "stop_sequence" -> "STOP"
        "length", "max_tokens" -> "MAX_TOKENS"
        "content_filter", "refusal" -> "SAFETY"
        else -> raw.trim().uppercase()
    }

    private fun parseModelsList(body: String): List<String> = runCatching {
        val root = JSONObject(body)
        val data = root.optJSONArray("data") ?: return emptyList()
        buildList {
            for (i in 0 until data.length()) {
                val id = data.optJSONObject(i)?.optString("id")?.trim().orEmpty()
                if (id.isNotEmpty()) add(id)
            }
        }
    }.getOrDefault(emptyList())

    private fun parseErrorMessage(provider: AiProvider, body: String, statusCode: Int): String {
        val parsed = runCatching {
            val root = JSONObject(body)
            val errObj = root.optJSONObject("error")
            errObj?.optString("message")?.takeIf { it.isNotBlank() }
                ?: root.optString("message").takeIf { it.isNotBlank() }
                ?: ""
        }.getOrDefault("")
        val safeParsed = AiSecretRedactor.redact(parsed)
        return if (safeParsed.isNotBlank()) {
            "HTTP $statusCode (${provider.displayNameEn}): $safeParsed"
        } else {
            "HTTP $statusCode: ${provider.displayNameEn} API error"
        }
    }

    private fun readStreamText(stream: java.io.InputStream?): String {
        if (stream == null) return ""
        return BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
    }

    private fun extractJsonObject(raw: String): String {
        val trimmed = raw.trim()
        val unfenced = if (trimmed.startsWith("```")) {
            trimmed
                .removePrefix("```json")
                .removePrefix("```JSON")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        } else {
            trimmed
        }
        val start = unfenced.indexOf('{')
        val end = unfenced.lastIndexOf('}')
        return if (start >= 0 && end > start) unfenced.substring(start, end + 1) else unfenced
    }
}
