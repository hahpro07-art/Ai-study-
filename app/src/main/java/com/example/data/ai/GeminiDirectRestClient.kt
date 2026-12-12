package com.example.data.ai

import android.util.Base64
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
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.Closeable
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val REST_TAG = "GeminiDirectRest"
private const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
private const val VERTEX_EXPRESS_V1_BASE = "https://aiplatform.googleapis.com/v1/publishers/google"
private const val VERTEX_EXPRESS_V1BETA1_BASE = "https://aiplatform.googleapis.com/v1beta1/publishers/google"

data class RestInlinePart(
    val mimeType: String,
    val bytes: ByteArray,
    val label: String? = null
)

data class RestUsage(
    val promptTokens: Int = 0,
    val outputTokens: Int = 0,
    val totalTokens: Int = 0,
    val usageMetadataAvailable: Boolean = false,
    val finishReason: String = "",
    val thoughtsTokens: Int = 0,
    val cachedContentTokens: Int = 0,
    val requestedModelId: String = "",
    val actualModelVersion: String = "",
    val wasFallback: Boolean = false,
    val wasRouted: Boolean = false,
    val routingNote: String = ""
)

data class RestGenerateResult(
    val text: String,
    val modelUsed: String,
    val usage: RestUsage,
    val requestedModelId: String = modelUsed,
    val wasFallback: Boolean = false,
    val wasRouted: Boolean = false,
    val routingNote: String = ""
)

data class RestEmbeddingResult(
    val values: FloatArray,
    val modelUsed: String
)

class GeminiApiHttpException(
    val statusCode: Int,
    override val message: String
) : Exception(message)

/**
 * Direct REST client for Google Gemini API using an end-user-supplied API key entered inside the app.
 * Uses x-goog-api-key header so the key is never placed in URL query strings.
 */
object GeminiDirectRestClient {

    enum class ApiEndpointMode {
        GOOGLE_AI_STUDIO,
        VERTEX_EXPRESS
    }

    private data class CachedModelList(
        val models: List<String>,
        val cachedAtMs: Long
    )

    private data class UnaryHttpResponse(
        val statusCode: Int,
        val body: String,
        val retryAfterHeader: String?
    )

    private class EmbeddedSseErrorAbort(val httpError: GeminiApiHttpException) : Exception(httpError.message)

    private val cachedLiveModelsByKeyHash = java.util.concurrent.ConcurrentHashMap<String, CachedModelList>()
    private val discoveryFailedUntilByKeyHash = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val cachedEmbeddingModelsByKeyHash = java.util.concurrent.ConcurrentHashMap<String, List<String>>()
    private val cachedEndpointModeByKeyHash = java.util.concurrent.ConcurrentHashMap<String, ApiEndpointMode>()
    private val keyCooldownUntilByHash = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun apiKeyFingerprint(rawKey: String): String =
        com.example.domain.ai.TokenEstimator.shortSha256(rawKey.trim())

    private const val MODEL_DISCOVERY_TTL_MS = 15L * 60_000L
    private const val MODEL_DISCOVERY_FAILURE_COOLDOWN_MS = 2L * 60_000L
    private const val KEY_QUOTA_COOLDOWN_MS = 65_000L
    private const val KEY_OVERLOAD_COOLDOWN_MS = 25_000L

    internal const val DEFAULT_CONNECT_TIMEOUT_MS = 10_000
    internal const val DEFAULT_UNARY_READ_TIMEOUT_MS = 45_000
    internal const val DEFAULT_STREAM_READ_TIMEOUT_MS = 45_000
    internal const val DEFAULT_UNARY_TOTAL_BUDGET_MS = 65_000L
    internal const val DEFAULT_STREAM_TOTAL_BUDGET_MS = 120_000L
    internal const val DEFAULT_MAX_CASCADE_MODELS = 3
    private const val MAX_TOTAL_INLINE_BYTES = 18L * 1024L * 1024L

    private val httpWorkerExecutor = java.util.concurrent.ThreadPoolExecutor(
        4,
        12,
        30L,
        java.util.concurrent.TimeUnit.SECONDS,
        java.util.concurrent.LinkedBlockingQueue(64),
        java.util.concurrent.ThreadFactory { r ->
            Thread(r, "GeminiHttpWorker").apply { isDaemon = true }
        },
        java.util.concurrent.ThreadPoolExecutor.CallerRunsPolicy()
    ).apply {
        allowCoreThreadTimeOut(true)
    }

    private val httpCleanupScheduler: ScheduledExecutorService = Executors.newScheduledThreadPool(2) { r ->
        Thread(r, "GeminiHttpCleanup").apply { isDaemon = true }
    }

    private fun disconnectAsync(conn: HttpURLConnection?, stream: Closeable? = null) {
        if (conn == null && stream == null) return
        httpCleanupScheduler.execute {
            runCatching { stream?.close() }
            runCatching { conn?.disconnect() }
        }
    }

    private suspend fun executeUnaryPostCancellable(
        opened: HttpURLConnection,
        bodyToSend: String
    ): UnaryHttpResponse = suspendCancellableCoroutine { cont ->
        val future = httpWorkerExecutor.submit {
            try {
                OutputStreamWriter(opened.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(bodyToSend)
                    writer.flush()
                }
                val code = opened.responseCode
                val retryAfter = opened.getHeaderField("Retry-After")
                val body = readStreamText(if (code in 200..299) opened.inputStream else opened.errorStream)
                if (cont.isActive) {
                    cont.resume(UnaryHttpResponse(code, body, retryAfter))
                }
            } catch (t: Throwable) {
                if (cont.isActive) {
                    cont.resumeWithException(t)
                }
            } finally {
                runCatching { opened.disconnect() }
            }
        }
        cont.invokeOnCancellation {
            future.cancel(true)
            disconnectAsync(opened)
        }
    }

    private suspend fun openStreamResponseCancellable(
        opened: HttpURLConnection,
        bodyToSend: String
    ): Pair<Int, String?> = suspendCancellableCoroutine { cont ->
        val future = httpWorkerExecutor.submit {
            try {
                OutputStreamWriter(opened.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(bodyToSend)
                    writer.flush()
                }
                val code = opened.responseCode
                val retryAfter = opened.getHeaderField("Retry-After")
                if (cont.isActive) {
                    cont.resume(code to retryAfter)
                } else {
                    disconnectAsync(opened)
                }
            } catch (t: Throwable) {
                if (cont.isActive) {
                    cont.resumeWithException(t)
                }
                disconnectAsync(opened)
            }
        }
        cont.invokeOnCancellation {
            future.cancel(true)
            disconnectAsync(opened)
        }
    }

    private fun extractSafeHost(endpointUrl: String): String =
        runCatching { URL(endpointUrl).host.orEmpty() }.getOrDefault("gemini-endpoint")

    /**
     * Parses one or more user-supplied Gemini API keys separated by newlines, commas, or semicolons.
     * Fully backwards-compatible with single keys while allowing automatic backup-key rotation on 429/503.
     */
    fun parseApiKeys(rawInput: String): List<String> =
        rawInput
            .split('\n', '\r', ',', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    internal fun markKeyTemporarilyCoolingDown(
        cleanKey: String,
        cooldownMs: Long = KEY_QUOTA_COOLDOWN_MS,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val trimmed = cleanKey.trim()
        if (trimmed.isEmpty()) return
        keyCooldownUntilByHash[apiKeyFingerprint(trimmed)] = nowMs + cooldownMs.coerceAtLeast(5_000L)
    }

    internal fun markKeyHealthy(cleanKey: String) {
        val trimmed = cleanKey.trim()
        if (trimmed.isEmpty()) return
        keyCooldownUntilByHash.remove(apiKeyFingerprint(trimmed))
    }

    internal fun clearKeyCooldowns() {
        keyCooldownUntilByHash.clear()
    }

    /**
     * Orders parsed API keys so healthy (non-cooling-down) keys are attempted first, while
     * cooling-down keys remain at the tail as a last-resort fallback.
     */
    internal fun orderKeysForAttempt(
        keys: List<String>,
        nowMs: Long = System.currentTimeMillis()
    ): List<String> {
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

    fun getCachedLiveModels(apiKey: String): List<String> {
        val keys = parseApiKeys(apiKey)
        if (keys.isEmpty()) return emptyList()
        val now = System.currentTimeMillis()
        return keys.flatMap { key ->
            val entry = cachedLiveModelsByKeyHash[apiKeyFingerprint(key)]
            if (entry != null && now - entry.cachedAtMs <= MODEL_DISCOVERY_TTL_MS) entry.models else emptyList()
        }.distinct()
    }

    /**
     * Checks whether a key uses the newer `AQ.` prefix (which Google uses for BOTH Google AI Studio
     * keys and Vertex AI Express Mode keys). Never assume `AQ.` is Vertex-only — always default to
     * Google AI Studio (`generativelanguage.googleapis.com`) unless resolved as Vertex Express.
     */
    fun hasAqKeyPrefix(apiKey: String): Boolean {
        val primary = parseApiKeys(apiKey).firstOrNull().orEmpty()
        return primary.startsWith("AQ.")
    }

    fun getResolvedEndpointMode(apiKey: String): ApiEndpointMode {
        val primary = parseApiKeys(apiKey).firstOrNull().orEmpty()
        if (primary.isEmpty()) return ApiEndpointMode.GOOGLE_AI_STUDIO
        return cachedEndpointModeByKeyHash[apiKeyFingerprint(primary)] ?: ApiEndpointMode.GOOGLE_AI_STUDIO
    }

    internal fun setResolvedEndpointModeForTesting(apiKey: String, mode: ApiEndpointMode?) {
        val hash = apiKeyFingerprint(apiKey)
        if (mode == null) cachedEndpointModeByKeyHash.remove(hash)
        else cachedEndpointModeByKeyHash[hash] = mode
    }

    /**
     * Test-only base URL override (null in production -> always uses official HTTPS Gemini/Vertex endpoints).
     */
    @Volatile
    internal var baseUrlOverrideForTesting: String? = null

    internal fun clearTestingOverrides() {
        baseUrlOverrideForTesting = null
        cachedLiveModelsByKeyHash.clear()
        discoveryFailedUntilByKeyHash.clear()
        cachedEmbeddingModelsByKeyHash.clear()
        cachedEndpointModeByKeyHash.clear()
        keyCooldownUntilByHash.clear()
    }

    internal fun buildModelEndpointUrls(
        cleanKey: String,
        modelId: String,
        action: String,
        querySuffix: String = "",
        preferBetaForVertex: Boolean = false
    ): List<String> {
        val testBase = baseUrlOverrideForTesting?.trimEnd('/')?.takeIf { it.isNotEmpty() }
        if (testBase != null) {
            return listOf("$testBase/models/$modelId:$action$querySuffix")
        }
        val mode = getResolvedEndpointMode(cleanKey)
        return if (mode == ApiEndpointMode.VERTEX_EXPRESS) {
            val v1 = "$VERTEX_EXPRESS_V1_BASE/models/$modelId:$action$querySuffix"
            val v1beta1 = "$VERTEX_EXPRESS_V1BETA1_BASE/models/$modelId:$action$querySuffix"
            if (preferBetaForVertex) listOf(v1beta1, v1) else listOf(v1, v1beta1)
        } else {
            val studioUrl = "$GEMINI_BASE_URL/models/$modelId:$action$querySuffix"
            // For untested AQ. keys, Google AI Studio is ALWAYS primary; Vertex Express is only a secondary fallback on 401/403
            if (hasAqKeyPrefix(cleanKey) && cachedEndpointModeByKeyHash[apiKeyFingerprint(cleanKey)] == null) {
                val v1 = "$VERTEX_EXPRESS_V1_BASE/models/$modelId:$action$querySuffix"
                val v1beta1 = "$VERTEX_EXPRESS_V1BETA1_BASE/models/$modelId:$action$querySuffix"
                if (preferBetaForVertex) listOf(studioUrl, v1beta1, v1) else listOf(studioUrl, v1, v1beta1)
            } else {
                listOf(studioUrl)
            }
        }
    }

    private fun isVertexUrl(url: String): Boolean = url.startsWith("https://aiplatform.googleapis.com/")

    private fun recordEndpointModeFromUrl(cleanKey: String, endpointUrl: String) {
        if (baseUrlOverrideForTesting != null) return
        cachedEndpointModeByKeyHash[apiKeyFingerprint(cleanKey)] = if (isVertexUrl(endpointUrl)) {
            ApiEndpointMode.VERTEX_EXPRESS
        } else {
            ApiEndpointMode.GOOGLE_AI_STUDIO
        }
    }

    /**
     * Tests the user's Gemini API key.
     * Always tests Google AI Studio (`generativelanguage.googleapis.com`) FIRST for both `AIza...`
     * and `AQ....` keys. Only if Google AI Studio rejects an `AQ.` key with HTTP 400/401/403 does
     * it probe Vertex AI Express Mode (`aiplatform.googleapis.com`).
     */
    suspend fun testApiKey(apiKey: String): Result<List<String>> = withContext(Dispatchers.IO) {
        val keys = parseApiKeys(apiKey)
        if (keys.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("API key is empty"))
        }
        val aggregatedModels = LinkedHashSet<String>()
        var lastFailure: Throwable? = null
        var verifiedCount = 0
        for (singleKey in keys) {
            val singleRes = testSingleApiKey(singleKey)
            singleRes.onSuccess { models ->
                verifiedCount++
                markKeyHealthy(singleKey)
                aggregatedModels.addAll(models)
            }.onFailure { err ->
                lastFailure = err
            }
        }
        if (verifiedCount > 0) {
            Result.success(aggregatedModels.toList())
        } else {
            Result.failure(lastFailure ?: IllegalStateException("API key verification failed"))
        }
    }

    private suspend fun testSingleApiKey(cleanKey: String): Result<List<String>> {
        val keyHash = apiKeyFingerprint(cleanKey)
        var conn: HttpURLConnection? = null
        var studioFailure: Throwable? = null
        var studioStatusCode: Int? = null
        try {
            val url = URL("$GEMINI_BASE_URL/models?pageSize=100")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 15_000
                setRequestProperty("x-goog-api-key", cleanKey)
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            val body = readStreamText(if (code in 200..299) conn.inputStream else conn.errorStream)
            if (code in 200..299) {
                cachedEndpointModeByKeyHash[keyHash] = ApiEndpointMode.GOOGLE_AI_STUDIO
                val models = parseGenerateContentModelList(body)
                if (models.isNotEmpty()) {
                    cachedLiveModelsByKeyHash[keyHash] = CachedModelList(models, System.currentTimeMillis())
                    discoveryFailedUntilByKeyHash.remove(keyHash)
                }
                return Result.success(models)
            }
            studioStatusCode = code
            studioFailure = GeminiApiHttpException(code, parseErrorMessage(body, code))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            studioFailure = e
        } finally {
            conn?.disconnect()
        }

        // Only probe Vertex AI Express Mode if the key has the AQ. prefix and Google AI Studio rejected auth/project
        if (hasAqKeyPrefix(cleanKey) && (studioStatusCode == 400 || studioStatusCode == 401 || studioStatusCode == 403)) {
            val vertexResult = testVertexExpressApiKey(cleanKey)
            if (vertexResult.isSuccess) {
                cachedEndpointModeByKeyHash[keyHash] = ApiEndpointMode.VERTEX_EXPRESS
                return vertexResult
            }
        }

        return Result.failure(studioFailure)
    }

    private val VERTEX_EXPRESS_EXTRA_PROBE_MODELS = listOf(
        "gemini-2.5-flash",
        "gemini-2.5-flash-lite"
    )

    internal fun isDirectRestUsableTextModel(modelId: String): Boolean {
        val lower = modelId.removePrefix("models/").trim().lowercase()
        if (!lower.startsWith("gemini-")) return false
        if (lower.startsWith("gemini-1.")) return false
        return !lower.contains("tts") &&
            !lower.contains("image") &&
            !lower.contains("banana") &&
            !lower.contains("embedding") &&
            !lower.contains("aqa") &&
            !lower.contains("veo") &&
            !lower.contains("imagen") &&
            !lower.contains("live") &&
            !lower.contains("transcribe") &&
            !lower.contains("robotics") &&
            !lower.contains("computer-use") &&
            !lower.contains("thinking") &&
            !lower.contains("carbon") &&
            !lower.contains("argon") &&
            !lower.contains("neon") &&
            !lower.contains("-pro") &&
            !lower.contains("ultra")
    }

    internal fun directRestModelRank(modelId: String): Int {
        val lower = modelId.removePrefix("models/").trim().lowercase()
        val staticIdx = AiFallbackPolicy.FULL_CASCADE_ORDER.indexOfFirst { it.equals(lower, ignoreCase = true) }
        if (staticIdx >= 0) return staticIdx
        return when {
            lower.startsWith("gemini-4") && !lower.contains("lite") -> 10
            lower.startsWith("gemini-4") -> 15
            lower.startsWith("gemini-3") && lower.contains("flash") && !lower.contains("lite") -> 25
            lower.startsWith("gemini-3") && !lower.contains("lite") -> 30
            lower.startsWith("gemini-2.5-flash") && !lower.contains("lite") -> 40
            lower.startsWith("gemini-2.5-pro") -> 45
            lower.startsWith("gemini-2.5-flash-lite") -> 50
            lower.startsWith("gemini-2.0-flash") && !lower.contains("lite") -> 60
            lower.contains("flash-lite") || lower.contains("lite") -> 90
            else -> 70
        }
    }

    private fun testVertexExpressApiKey(cleanKey: String): Result<List<String>> {
        val pingBody = JSONObject()
            .put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", "OK")))
                )
            )
            .put("generationConfig", JSONObject().put("maxOutputTokens", 4))
            .toString()

        val probeOrder = (AiFallbackPolicy.FULL_CASCADE_ORDER + VERTEX_EXPRESS_EXTRA_PROBE_MODELS)
            .distinctBy { it.lowercase() }
        var lastError: Throwable? = null
        for (modelId in probeOrder) {
            val urls = listOf(
                "$VERTEX_EXPRESS_V1_BASE/models/$modelId:generateContent",
                "$VERTEX_EXPRESS_V1BETA1_BASE/models/$modelId:generateContent"
            )
            for (endpoint in urls) {
                var conn: HttpURLConnection? = null
                try {
                    conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        doOutput = true
                        connectTimeout = 10_000
                        readTimeout = 12_000
                        setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                        setRequestProperty("x-goog-api-key", cleanKey)
                    }
                    OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                        writer.write(pingBody)
                        writer.flush()
                    }
                    val code = conn.responseCode
                    val body = readStreamText(if (code in 200..299) conn.inputStream else conn.errorStream)
                    if (code in 200..299) {
                        val verifiedList = (listOf(modelId) + probeOrder.filterNot { it.equals(modelId, ignoreCase = true) })
                        val keyHash = apiKeyFingerprint(cleanKey)
                        cachedEndpointModeByKeyHash[keyHash] = ApiEndpointMode.VERTEX_EXPRESS
                        cachedLiveModelsByKeyHash[keyHash] = CachedModelList(verifiedList, System.currentTimeMillis())
                        return Result.success(verifiedList)
                    }
                    val errMsg = parseErrorMessage(body, code)
                    lastError = GeminiApiHttpException(code, errMsg)
                    if (code == 401 || code == 403) {
                        return Result.failure(lastError)
                    }
                    if (code != 404) break
                } catch (e: Exception) {
                    lastError = e
                    break
                } finally {
                    conn?.disconnect()
                }
            }
        }
        return Result.failure(lastError ?: IllegalStateException("Vertex AI Express key verification failed"))
    }

    private fun parseGenerateContentModelList(body: String): List<String> {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("models") ?: JSONArray()
        val models = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val name = obj.optString("name").removePrefix("models/").trim()
            val methods = obj.optJSONArray("supportedGenerationMethods")
            var supportsGenerate = false
            if (methods != null) {
                for (m in 0 until methods.length()) {
                    if (methods.optString(m) == "generateContent") {
                        supportsGenerate = true
                        break
                    }
                }
            }
            if (supportsGenerate && name.contains("gemini", ignoreCase = true)) {
                models.add(name)
            }
        }
        return models.distinct()
    }

    internal fun parseEmbeddingModelList(body: String): List<String> {
        val parsedViaOrgJson = runCatching {
            val root = JSONObject(body)
            val arr = root.optJSONArray("models") ?: JSONArray()
            val models = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name").removePrefix("models/").trim()
                val methods = obj.optJSONArray("supportedGenerationMethods") ?: continue
                for (m in 0 until methods.length()) {
                    if (methods.optString(m) == "embedContent") {
                        if (name.isNotBlank()) models.add(name)
                        break
                    }
                }
            }
            models.distinct()
        }.getOrNull()
        if (parsedViaOrgJson != null) return parsedViaOrgJson

        // Pure-Kotlin fallback parser (used in pure JVM unit tests where Android org.json is stubbed)
        val objRegex = Regex("\\{[^{}]*\"name\"\\s*:\\s*\"([^\"]+)\"[^{}]*\"supportedGenerationMethods\"\\s*:\\s*\\[([^\\]]*)\\][^{}]*\\}")
        return objRegex.findAll(body)
            .filter { m -> m.groupValues[2].contains("\"embedContent\"") }
            .map { m -> m.groupValues[1].removePrefix("models/").trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .toList()
    }

    internal fun extractModelVersionFromRawJson(rawJson: String): String {
        val viaOrgJson = runCatching {
            extractModelVersion(JSONObject(rawJson))
        }.getOrNull()
        if (!viaOrgJson.isNullOrBlank()) return viaOrgJson
        return Regex("\"modelVersion\"\\s*:\\s*\"([^\"]+)\"")
            .find(rawJson)
            ?.groupValues
            ?.getOrNull(1)
            ?.removePrefix("models/")
            ?.trim()
            .orEmpty()
    }

    /**
     * Discovers live embedding-capable models (`supportedGenerationMethods` contains `embedContent`)
     * directly from the user's Gemini API key without inventing or hardcoding retired model IDs.
     */
    fun discoverLiveEmbeddingModelsSync(cleanKey: String): List<String> {
        if (cleanKey.isEmpty() || getResolvedEndpointMode(cleanKey) == ApiEndpointMode.VERTEX_EXPRESS) {
            return emptyList()
        }
        val keyHash = apiKeyFingerprint(cleanKey)
        cachedEmbeddingModelsByKeyHash[keyHash]?.let { return it }
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("$GEMINI_BASE_URL/models?pageSize=100")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7_500
                readTimeout = 8_500
                setRequestProperty("x-goog-api-key", cleanKey)
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            if (code in 200..299) {
                val body = readStreamText(conn.inputStream)
                val genModels = parseGenerateContentModelList(body)
                if (genModels.isNotEmpty()) {
                    cachedLiveModelsByKeyHash[keyHash] = CachedModelList(genModels, System.currentTimeMillis())
                    discoveryFailedUntilByKeyHash.remove(keyHash)
                }
                val embModels = parseEmbeddingModelList(body)
                cachedEmbeddingModelsByKeyHash[keyHash] = embModels
                embModels
            } else {
                emptyList()
            }
        } catch (_: Exception) {
            emptyList()
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Requests a real semantic embedding vector from Gemini's `embedContent` REST endpoint using
     * only a live-discovered embedding model enabled on the active API key. Returns `null` cleanly
     * when no key or live embedding model is available (callers then fall back to lexical retrieval).
     */
    suspend fun embedText(
        apiKey: String,
        text: String,
        taskType: String = "RETRIEVAL_DOCUMENT",
        readTimeoutMs: Int = 12_000
    ): RestEmbeddingResult? = withContext(Dispatchers.IO) {
        val cleanKey = orderKeysForAttempt(parseApiKeys(apiKey)).firstOrNull().orEmpty()
        val cleanText = text.trim()
        if (cleanKey.isEmpty() || cleanText.isEmpty()) return@withContext null
        val embeddingModels = discoverLiveEmbeddingModelsSync(cleanKey)
        if (embeddingModels.isEmpty()) return@withContext null

        val preferred = embeddingModels.sortedWith(
            compareBy<String>(
                { id ->
                    val lower = id.lowercase()
                    when {
                        lower.contains("gemini-embedding") -> 0
                        lower.contains("text-embedding") -> 1
                        else -> 2
                    }
                },
                { it }
            )
        )

        val requestPayload = JSONObject()
            .put(
                "content",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", cleanText.take(6_000)))
                )
            )
            .put("taskType", taskType)
            .toString()

        for (modelId in preferred.take(2)) {
            var conn: HttpURLConnection? = null
            try {
                val url = URL("$GEMINI_BASE_URL/models/$modelId:embedContent")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 8_000
                    readTimeout = readTimeoutMs
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("x-goog-api-key", cleanKey)
                }
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(requestPayload)
                    writer.flush()
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    if (code == 401 || code == 403 || code == 429) return@withContext null
                    continue
                }
                val body = readStreamText(conn.inputStream)
                val vector = parseEmbeddingValues(body)
                if (vector != null && vector.isNotEmpty()) {
                    return@withContext RestEmbeddingResult(values = vector, modelUsed = modelId)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Gracefully try next discovered embedding model or fall back to lexical retrieval
            } finally {
                conn?.disconnect()
            }
        }
        null
    }

    internal fun parseEmbeddingValues(body: String): FloatArray? {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val valuesArr = root.optJSONObject("embedding")?.optJSONArray("values") ?: return null
        if (valuesArr.length() == 0) return null
        val result = FloatArray(valuesArr.length())
        for (i in 0 until valuesArr.length()) {
            result[i] = valuesArr.optDouble(i, 0.0).toFloat()
        }
        return result
    }

    /**
     * Lazily discovers and caches the live `generateContent` models enabled on the user's API key.
     * Works for both `AIza...` and Google AI Studio `AQ....` keys; skips only keys confirmed as Vertex Express.
     */
    private fun discoverLiveModelsSync(cleanKey: String): List<String> {
        if (baseUrlOverrideForTesting != null) return emptyList()
        if (cleanKey.isEmpty() || getResolvedEndpointMode(cleanKey) == ApiEndpointMode.VERTEX_EXPRESS) return emptyList()
        val keyHash = apiKeyFingerprint(cleanKey)
        val now = System.currentTimeMillis()
        cachedLiveModelsByKeyHash[keyHash]?.let { cached ->
            if (cached.models.isNotEmpty() && now - cached.cachedAtMs <= MODEL_DISCOVERY_TTL_MS) {
                return cached.models
            }
        }
        val failUntil = discoveryFailedUntilByKeyHash[keyHash]
        if (failUntil != null && now < failUntil) {
            return cachedLiveModelsByKeyHash[keyHash]?.models.orEmpty()
        }

        var conn: HttpURLConnection? = null
        return try {
            val url = URL("$GEMINI_BASE_URL/models?pageSize=100")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3_500
                readTimeout = 4_000
                setRequestProperty("x-goog-api-key", cleanKey)
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            if (code in 200..299) {
                cachedEndpointModeByKeyHash[keyHash] = ApiEndpointMode.GOOGLE_AI_STUDIO
                val body = readStreamText(conn.inputStream)
                val models = parseGenerateContentModelList(body)
                if (models.isNotEmpty()) {
                    cachedLiveModelsByKeyHash[keyHash] = CachedModelList(models, now)
                    discoveryFailedUntilByKeyHash.remove(keyHash)
                }
                models
            } else {
                discoveryFailedUntilByKeyHash[keyHash] = now + MODEL_DISCOVERY_FAILURE_COOLDOWN_MS
                cachedLiveModelsByKeyHash[keyHash]?.models.orEmpty()
            }
        } catch (_: Exception) {
            discoveryFailedUntilByKeyHash[keyHash] = now + MODEL_DISCOVERY_FAILURE_COOLDOWN_MS
            cachedLiveModelsByKeyHash[keyHash]?.models.orEmpty()
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Merges the caller's primary model candidates with ALL live text/multimodal Gemini models
     * discovered on the user's API key (excluding TTS-only, image-only, embedding, and retired models),
     * ranked by capability (Gemini 4 -> Gemini 3.8 -> other Gemini 3 -> Flash-Lite LAST) and
     * ordered by live quota availability so quota-exhausted models are automatically bypassed.
     */
    internal fun resolveTextModelCandidates(
        cleanKey: String,
        primaryCandidates: List<String>,
        liveModelsOverride: List<String>? = null
    ): List<String> {
        val discovered = liveModelsOverride ?: discoverLiveModelsSync(cleanKey)
        val trimmedDiscovered = discovered.map { it.trim() }
        val modernEligible = trimmedDiscovered.filter { AiFallbackPolicy.isSupportedActiveTextModel(it) }
        val eligibleDiscovered = (if (modernEligible.isNotEmpty()) {
            modernEligible
        } else {
            trimmedDiscovered.filter { isDirectRestUsableTextModel(it) }
        }).sortedWith(
            compareBy<String>(
                { directRestModelRank(it) },
                { id ->
                    val lower = id.lowercase()
                    if (!lower.contains("preview") && !lower.contains("exp")) 0 else 1
                },
                { it }
            )
        )
        val discoveredLowerSet = discovered
            .map { it.removePrefix("models/").trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()

        val cleanedPrimary = primaryCandidates
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val vertexExtras = if (getResolvedEndpointMode(cleanKey) == ApiEndpointMode.VERTEX_EXPRESS || hasAqKeyPrefix(cleanKey)) {
            VERTEX_EXPRESS_EXTRA_PROBE_MODELS
        } else {
            emptyList()
        }

        val merged = if (discoveredLowerSet.isNotEmpty()) {
            val verifiedPrimary = mutableListOf<String>()
            val unverifiedPrimary = mutableListOf<String>()
            for (candidate in cleanedPrimary) {
                val lower = candidate.lowercase()
                val routedTarget = GeminiModelOption.findExactOrNull(candidate)
                    ?.compatibilityRoutedTo
                    ?.lowercase()
                val isConfirmedLive = lower in discoveredLowerSet ||
                    (routedTarget != null && routedTarget in discoveredLowerSet)
                if (isConfirmedLive) verifiedPrimary.add(candidate) else unverifiedPrimary.add(candidate)
            }
            (verifiedPrimary + eligibleDiscovered + vertexExtras + unverifiedPrimary)
                .distinctBy { it.lowercase() }
        } else {
            (cleanedPrimary + eligibleDiscovered + vertexExtras)
                .distinctBy { it.lowercase() }
        }
        return AiFallbackPolicy.orderByQuotaAvailability(merged)
    }

    /**
     * Fast candidate resolution for interactive streaming and generation:
     * uses already-cached live models immediately (0 ms overhead) or discovers them once per key.
     */
    internal fun resolveTextModelCandidatesFast(
        cleanKey: String,
        primaryCandidates: List<String>
    ): List<String> {
        val now = System.currentTimeMillis()
        val cached = cachedLiveModelsByKeyHash[apiKeyFingerprint(cleanKey)]
        val liveModels = if (cached != null && cached.models.isNotEmpty() && now - cached.cachedAtMs <= MODEL_DISCOVERY_TTL_MS) {
            cached.models
        } else {
            discoverLiveModelsSync(cleanKey)
        }
        return resolveTextModelCandidates(
            cleanKey = cleanKey,
            primaryCandidates = primaryCandidates,
            liveModelsOverride = liveModels
        )
    }

    internal fun resolveTtsModelCandidates(
        cleanKey: String,
        primaryCandidates: List<String>,
        liveModelsOverride: List<String>? = null
    ): List<String> {
        val discovered = liveModelsOverride ?: discoverLiveModelsSync(cleanKey)
        val liveTts = discovered.filter { id ->
            val lower = id.lowercase()
            lower.contains("tts") &&
                !lower.startsWith("gemini-1.") &&
                !lower.startsWith("gemini-2.") &&
                !lower.startsWith("gemini-3.1-")
        }
        val merged = (primaryCandidates + liveTts).distinct().take(5)
        return AiFallbackPolicy.orderByQuotaAvailability(merged)
    }

    internal const val MAX_ALLOWED_CASCADE_MODELS = 5

    internal fun capCascadeCandidates(
        candidates: List<String>,
        maxCascadeModels: Int
    ): List<String> = candidates.take(maxCascadeModels.coerceIn(1, MAX_ALLOWED_CASCADE_MODELS))

    internal fun shouldAttemptUnaryRescue(
        lastError: Throwable?,
        hadPartialOutput: Boolean
    ): Boolean {
        if (hadPartialOutput) return false
        if (lastError == null) return true
        if (lastError is AiStreamingInterruptedException) return false
        if (lastError is CancellationException && lastError !is kotlinx.coroutines.TimeoutCancellationException) {
            return false
        }
        if (lastError is java.net.UnknownHostException || lastError is java.net.ConnectException) {
            return false
        }
        if (lastError is com.example.domain.ai.GeminiEmptyResponseException &&
            lastError.inspection.cause.isDeterministicContentBlock
        ) {
            return false
        }
        if (lastError is GeminiApiHttpException) {
            val code = lastError.statusCode
            if (code == 400 || code == 401 || code == 403 || code == 404 || code == 413 || code == 429) {
                return false
            }
        }
        return true
    }

    internal fun isFallbackableHttpStatus(code: Int): Boolean =
        code == 404 || code == 408 || code == 429 || code == 500 || code == 502 || code == 503 || code == 504

    private fun isInvalidApiKeyError(code: Int, errorMessage: String): Boolean =
        code == 401 || code == 403 ||
            errorMessage.contains("API key not valid", ignoreCase = true) ||
            errorMessage.contains("API_KEY_INVALID", ignoreCase = true)

    private fun isTransientOverloadStatus(code: Int): Boolean =
        code == 408 || code == 500 || code == 502 || code == 503 || code == 504 || code == 529

    private fun isHardDailyQuotaZero(errorMessage: String): Boolean =
        errorMessage.contains("limit: 0", ignoreCase = true) ||
            errorMessage.contains("per_day", ignoreCase = true) ||
            errorMessage.contains("per day", ignoreCase = true)

    fun candidateRestModels(option: GeminiModelOption): List<String> =
        AiFallbackPolicy.buildCandidateModelIds(option)

    /**
     * Prevents wasting an extra timeout retrying a compatibility-routed alias (e.g. `gemini-3.5-flash`)
     * right after its actual backend target (`gemini-3.6-flash`) already failed in the same cascade,
     * or vice versa.
     */
    internal fun shouldSkipRedundantRoutedAlias(
        candidateModelId: String,
        failedModelsLower: Set<String>
    ): Boolean {
        val lower = candidateModelId.removePrefix("models/").trim().lowercase()
        val option = GeminiModelOption.findExactOrNull(lower)
        val routedTarget = option?.compatibilityRoutedTo?.lowercase()
        if (routedTarget != null && routedTarget in failedModelsLower) {
            return true
        }
        return GeminiModelOption.entries.any { alias ->
            alias.compatibilityRoutedTo?.equals(lower, ignoreCase = true) == true &&
                alias.modelId.lowercase() in failedModelsLower
        }
    }

    /**
     * Appends a compact, unambiguous JSON structure contract to the prompt when a `responseSchemaKey`
     * is specified. This allows us to use lightweight `responseMimeType = "application/json"` without
     * attaching a massive recursive `responseSchema` object that triggers constrained-decoding HTTP 503
     * overload errors on Gemini `v1beta`.
     */
    internal fun appendJsonContractToPrompt(
        textPrompt: String,
        responseSchemaKey: String?
    ): String {
        if (responseSchemaKey.isNullOrBlank()) return textPrompt
        if (textPrompt.contains("RETURN ONLY VALID RAW JSON", ignoreCase = true)) {
            return textPrompt
        }
        val contract = when (responseSchemaKey) {
            "homework_solver" -> """
                RETURN ONLY VALID RAW JSON (no markdown code fences) matching this exact structure:
                {
                  "detectedSubject": "Mathematics|Physics|Chemistry|Biology|General",
                  "subjectTag": "Mathematics|Physics|Chemistry|Biology|General",
                  "recognizedProblem": "string",
                  "conceptSummary": "string",
                  "keyFormula": "string",
                  "steps": [
                    {
                      "stepNumber": 1,
                      "title": "string",
                      "equation": "string",
                      "explanation": "string",
                      "reasoning": "string"
                    }
                  ],
                  "finalAnswer": "string",
                  "alternativeMethod": "string",
                  "visualPrimitives": [
                    {
                      "type": "AXES|CURVE|LINE|ARROW|RECT|CIRCLE|ELLIPSE|TRIANGLE|LABEL",
                      "x1": 0.15,
                      "y1": 0.5,
                      "x2": 0.85,
                      "y2": 0.5,
                      "radius": 0.12,
                      "points": [{"x": 0.2, "y": 0.7}, {"x": 0.8, "y": 0.3}],
                      "label": "string",
                      "colorRole": "CHALK_CYAN|CHALK_YELLOW|CHALK_GREEN|CHALK_CORAL|CHALK_WHITE",
                      "dashed": false,
                      "filled": false
                    }
                  ]
                }
            """.trimIndent()
            "kb" -> """
                RETURN ONLY VALID RAW JSON (no markdown fences) with keys:
                {"overview":"string","units":[{"unitTitle":"string","summary":"string","topics":["string"],"fileName":"string","pageNumber":1}],"concepts":[{"term":"string","definition":"string","fileName":"string","pageNumber":1}],"crossFileRelations":[{"title":"string","explanation":"string","sourceFiles":["string"]}],"conflictsAndDuplicates":[{"kind":"DUPLICATE|CONFLICT","topic":"string","details":"string","references":"string"}],"glossary":[{"termArabic":"string","termEnglish":"string","meaning":"string","fileName":"string","pageNumber":1}]}
            """.trimIndent()
            "doc_km_batch" -> """
                RETURN ONLY VALID RAW JSON (no markdown fences) with keys:
                {"batchSummary":"string","topics":[{"title":"string","parentTitle":"string","level":0,"nodeType":"MAIN_TOPIC|SUBTOPIC|CONCEPT|DEFINITION|PROCESS|EQUATION|TABLE|FIGURE|CLASSIFICATION|EXAMPLE|COMPARISON|CLINICAL","summary":"string","pageNumbers":[1],"blockIds":["string"],"definitions":["string"],"terminology":["string"],"mechanisms":["string"],"equations":["string"],"tables":["string"],"figures":["string"],"examples":["string"],"comparisons":["string"],"clinicalApps":["string"],"crossReferences":["string"]}]}
            """.trimIndent()
            "doc_km_links" -> """
                RETURN ONLY VALID RAW JSON (no markdown fences) with keys:
                {"documentOverview":"string","crossLinks":[{"sourceTopic":"string","targetTopic":"string","relationship":"string"}]}
            """.trimIndent()
            "qa" -> """
                RETURN ONLY VALID RAW JSON (no markdown fences) with keys:
                {"items":[{"question":"string","answer":"string","fileName":"string","pageNumber":1}]}
            """.trimIndent()
            "quiz" -> """
                RETURN ONLY VALID RAW JSON (no markdown fences) with keys:
                {"quizTitle":"string","questions":[{"type":"MCQ|TRUE_FALSE|FILL_BLANK|SHORT_ANSWER|MATCHING","question":"string","options":["string"],"correctAnswer":"string","explanation":"string","topicTag":"string","matchingPairs":[{"left":"string","right":"string"}],"fileName":"string","pageNumber":1}]}
            """.trimIndent()
            "flashcards" -> """
                RETURN ONLY VALID RAW JSON (no markdown fences) with keys:
                {"cards":[{"front":"string","back":"string","fileName":"string","pageNumber":1}]}
            """.trimIndent()
            "comparison" -> """
                RETURN ONLY VALID RAW JSON (no markdown fences) with keys:
                {"title":"string","columns":["string"],"rows":[{"cells":["string"]}],"takeaway":"string","citations":["string"]}
            """.trimIndent()
            "whiteboard_lesson" -> """
                RETURN ONLY VALID RAW JSON (no markdown fences) with keys:
                {"lessonTitle":"string","professorIntro":"string","slides":[{"slideNumber":1,"title":"string","spokenScript":"string","boardItems":[{"kind":"HEADING|BULLET|FORMULA|CALLOUT|STEP","text":"string","subtext":"string","colorRole":"CHALK_WHITE|CHALK_YELLOW|CHALK_CYAN|CHALK_GREEN|CHALK_CORAL"}],"diagramLinks":[{"fromLabel":"string","toLabel":"string","relation":"string"}],"canvasScene":{"sceneKind":"DIAGRAM","caption":"string","primitives":[{"type":"AXES|CURVE|LINE|ARROW|RECT|CIRCLE|ELLIPSE|TRIANGLE|LABEL","x1":0.15,"y1":0.5,"x2":0.85,"y2":0.5,"points":[{"x":0.2,"y":0.5}],"label":"string","colorRole":"CHALK_CYAN","dashed":false,"filled":false}]},"checkpointQuestion":{"prompt":"string","quickOptions":["string"],"expectedKeyPoints":"string","hint":"string","difficulty":"EASY|MEDIUM|CHALLENGE"},"fileName":"string","pageNumber":1}],"summaryTakeaway":"string"}
            """.trimIndent()
            "whiteboard_feedback" -> """
                RETURN ONLY VALID RAW JSON (no markdown fences) with keys:
                {"verdict":"CORRECT|PARTIAL|NEEDS_CORRECTION|QUESTION_ANSWERED","spokenReply":"string","boardAdditions":[{"kind":"HEADING|BULLET|FORMULA|CALLOUT|STEP|PROFESSOR_NOTE","text":"string","subtext":"string","colorRole":"CHALK_GREEN"}],"drawingAdditions":[],"followUpQuestion":"string","readyToAdvance":true,"fileName":"string","pageNumber":1}
            """.trimIndent()
            "explain3d" -> """
                RETURN ONLY VALID RAW JSON (no markdown fences) with keys:
                {"sceneTitle":"string","overview":"string","domain":"BIOLOGY|ANATOMY|CHEMISTRY|PHYSICS|ENGINEERING_GEOMETRY|CONCEPTUAL","recommendedModality":"MODEL_3D|DIAGRAM_2D|TEXT_EQUATION","modalityRationale":"string","educationalObjective":"string","fidelityLevel":"SCIENTIFIC_STRUCTURAL|SCHEMATIC_APPROXIMATION","fidelityDisclaimer":"string","nodes":[{"id":"node_1","label":"string","x":0.0,"y":0.0,"z":0.0,"radius":0.25,"shape":"SPHERE","layer":"INTERNAL","scaleX":1.0,"scaleY":1.0,"scaleZ":1.0,"opacity":1.0,"internalDetail":"string","motionType":"NONE","colorRole":"PRIMARY","explanation":"string","fileName":"string","pageNumber":1}],"connections":[{"fromId":"node_1","toId":"node_2","label":"string","animatedFlow":true,"bondOrder":1,"style":"FLOW"}],"guidedSteps":[{"stepTitle":"string","narration":"string","focusNodeId":"node_1","cameraYaw":0.0,"cameraPitch":18.0,"crossSectionTarget":0.0,"motionDescription":"string","fileName":"string","pageNumber":1}],"fallback2DStrokes":[]}
            """.trimIndent()
            else -> return textPrompt
        }
        return "$textPrompt\n\n$contract"
    }

    suspend fun generateContent(
        apiKey: String,
        modelCandidates: List<String>,
        inlineParts: List<RestInlinePart>,
        textPrompt: String,
        responseSchemaKey: String? = null,
        readTimeoutMs: Int = DEFAULT_UNARY_READ_TIMEOUT_MS,
        maxOutputTokens: Int = 8192,
        thinkingBudget: Int? = null,
        maxCascadeModels: Int = DEFAULT_MAX_CASCADE_MODELS,
        connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
        totalBudgetMs: Long = DEFAULT_UNARY_TOTAL_BUDGET_MS,
        maxTransientRetries: Int = 1,
        taskLabel: String = "GeminiRest",
        onAttemptFailed: ((modelId: String, statusCode: Int?, errorMessage: String) -> Unit)? = null
    ): RestGenerateResult = withContext(Dispatchers.IO) {
        val orderedKeys = orderKeysForAttempt(parseApiKeys(apiKey))
        if (orderedKeys.isEmpty()) {
            throw IllegalArgumentException("Gemini API key is empty.")
        }
        val effectivePrompt = appendJsonContractToPrompt(textPrompt, responseSchemaKey)
        val startedMs = System.currentTimeMillis()
        val deadlineMs = startedMs + totalBudgetMs.coerceAtLeast(400L)
        fun remainingBudgetMs(): Long = (deadlineMs - System.currentTimeMillis()).coerceAtLeast(0L)

        fun buildBody(
            useJson: Boolean,
            budget: Int?,
            tokensLimit: Int = maxOutputTokens,
            includeSafety: Boolean = true
        ): String = buildRequestBodyJson(
            inlineParts = inlineParts,
            textPrompt = effectivePrompt,
            useJsonMimeType = useJson,
            maxOutputTokens = tokensLimit,
            thinkingBudget = budget,
            includeSafetySettings = includeSafety
        ).toString()

        val primaryRequestedModel = modelCandidates.firstOrNull()?.trim().orEmpty()
        var lastError: Throwable? = null
        val boundedConnectTimeout = connectTimeoutMs.coerceIn(1_000, 20_000)
        val boundedReadTimeout = readTimeoutMs.coerceIn(150, 90_000)
        val cappedTransientRetries = maxTransientRetries.coerceIn(0, 2)
        var globalAttemptCounter = 0

        for ((keyIndex, cleanKey) in orderedKeys.withIndex()) {
            currentCoroutineContext().ensureActive()
            if (remainingBudgetMs() <= 0L) {
                lastError = lastError ?: java.net.SocketTimeoutException("Gemini request exceeded total budget (${totalBudgetMs}ms).")
                break
            }
            val hasNextKey = keyIndex < orderedKeys.lastIndex
            val resolvedCandidates = capCascadeCandidates(
                resolveTextModelCandidatesFast(cleanKey, modelCandidates),
                maxCascadeModels
            )
            val failedInCascade = HashSet<String>()
            var keyHitQuota = false
            var keyHitOverload = false
            var keyInvalid = false

            for ((index, modelId) in resolvedCandidates.withIndex()) {
                currentCoroutineContext().ensureActive()
                if (remainingBudgetMs() <= 0L) {
                    lastError = lastError ?: java.net.SocketTimeoutException("Gemini request exceeded total budget (${totalBudgetMs}ms).")
                    break
                }
                if (shouldSkipRedundantRoutedAlias(modelId, failedInCascade)) {
                    Log.i(REST_TAG, "Skipping redundant compatibility-routed alias $modelId because its target backend already failed in this cascade")
                    continue
                }
                val isLastModelOnKey = index == resolvedCandidates.lastIndex
                val nextFallbackModel = resolvedCandidates.getOrNull(index + 1).orEmpty()
                val endpoints = buildModelEndpointUrls(cleanKey, modelId, "generateContent")
                var endpointIdx = 0
                var strippedThinkingOn400 = false
                var strippedJsonOn400 = false
                var strippedSafetyOn400 = false
                var retried429Once = false
                var retriedThoughtExpansionOnce = false
                var transientRetries = 0
                var useJsonMime = !responseSchemaKey.isNullOrBlank()
                var includeSafety = true
                var activeMaxOutputTokens = maxOutputTokens
                var activeThinkingBudget = if (com.example.domain.ai.GeminiThinkingConfigResolver.supportsThinkingBudget(modelId)) {
                    thinkingBudget
                } else {
                    null
                }

                while (endpointIdx < endpoints.size) {
                    currentCoroutineContext().ensureActive()
                    val budgetLeft = remainingBudgetMs()
                    if (budgetLeft <= 0L) {
                        lastError = lastError ?: java.net.SocketTimeoutException("Gemini request exceeded total budget (${totalBudgetMs}ms).")
                        break
                    }
                    val endpointUrl = endpoints[endpointIdx]
                    val endpointHost = extractSafeHost(endpointUrl)
                    val apiVersion = com.example.domain.ai.GeminiResponseInspector.extractApiVersionFromUrl(endpointUrl)
                    val attemptStartMs = System.currentTimeMillis()
                    globalAttemptCounter++
                    val effectiveReadTimeout = minOf(boundedReadTimeout.toLong(), budgetLeft).toInt().coerceAtLeast(150)
                    val effectiveConnectTimeout = minOf(boundedConnectTimeout.toLong(), budgetLeft).toInt().coerceAtLeast(150)

                    try {
                        val bodyToSend = buildBody(
                            useJson = useJsonMime,
                            budget = activeThinkingBudget,
                            tokensLimit = activeMaxOutputTokens,
                            includeSafety = includeSafety
                        )
                        val url = URL(endpointUrl)
                        val opened = (url.openConnection() as HttpURLConnection).apply {
                            requestMethod = "POST"
                            doOutput = true
                            connectTimeout = effectiveConnectTimeout
                            readTimeout = effectiveReadTimeout
                            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                            setRequestProperty("Accept", "application/json")
                            setRequestProperty("x-goog-api-key", cleanKey)
                        }
                        val httpRes = executeUnaryPostCancellable(opened, bodyToSend)
                        val code = httpRes.statusCode
                        val body = httpRes.body
                        val elapsedMs = (System.currentTimeMillis() - attemptStartMs).coerceAtLeast(1L)

                        if (code !in 200..299) {
                            val errMsg = parseErrorMessage(body, code)
                            val httpEx = GeminiApiHttpException(code, errMsg)
                            lastError = httpEx
                            onAttemptFailed?.invoke(modelId, code, errMsg)
                            AiDiagnosticTraceLog.record(
                                AiRequestTraceEntry(
                                    taskLabel = taskLabel,
                                    provider = "GEMINI",
                                    modelId = modelId,
                                    endpointHost = endpointHost,
                                    attempt = globalAttemptCounter,
                                    httpStatus = code,
                                    durationMs = elapsedMs,
                                    outcome = "HTTP_ERROR",
                                    detail = errMsg
                                )
                            )

                            val nextUrl = endpoints.getOrNull(endpointIdx + 1)
                            val shouldTryNextEndpoint = nextUrl != null && (
                                ((code == 404 || (code == 400 && activeThinkingBudget == null)) && isVertexUrl(endpointUrl) && isVertexUrl(nextUrl)) ||
                                    ((code == 400 || code == 401 || code == 403) && !isVertexUrl(endpointUrl) && isVertexUrl(nextUrl))
                                )
                            if (shouldTryNextEndpoint) {
                                endpointIdx++
                                strippedThinkingOn400 = false
                                strippedJsonOn400 = false
                                transientRetries = 0
                                continue
                            }

                            // Targeted HTTP 400 recovery: ONLY strip thinkingConfig or responseMimeType when Google's
                            // error specifically rejects that parameter. Any unrelated 400 fails immediately (no loop).
                            if (code == 400) {
                                if (!strippedThinkingOn400 &&
                                    activeThinkingBudget != null &&
                                    com.example.domain.ai.GeminiThinkingConfigResolver.isThinkingConfigRejection(errMsg)
                                ) {
                                    Log.w(REST_TAG, "Model $modelId rejected thinkingConfig (HTTP 400); retrying once without thinkingConfig")
                                    com.example.domain.ai.GeminiThinkingConfigResolver.markModelRejectedThinkingBudget(modelId)
                                    activeThinkingBudget = null
                                    strippedThinkingOn400 = true
                                    continue
                                }
                                if (!strippedJsonOn400 &&
                                    useJsonMime &&
                                    com.example.domain.ai.GeminiThinkingConfigResolver.isJsonMimeOrSchemaRejection(errMsg)
                                ) {
                                    Log.w(REST_TAG, "Model $modelId rejected responseMimeType (HTTP 400); retrying once with plain JSON prompt")
                                    useJsonMime = false
                                    strippedJsonOn400 = true
                                    continue
                                }
                                if (!strippedSafetyOn400 &&
                                    includeSafety &&
                                    com.example.domain.ai.GeminiResponseInspector.isSafetySettingsRejection(errMsg)
                                ) {
                                    Log.w(REST_TAG, "Model $modelId rejected safetySettings (HTTP 400); retrying once without safetySettings")
                                    includeSafety = false
                                    strippedSafetyOn400 = true
                                    continue
                                }
                                throw httpEx
                            }

                            if (code == 413) {
                                throw httpEx
                            }

                            if (isInvalidApiKeyError(code, errMsg)) {
                                keyInvalid = true
                                if (hasNextKey) {
                                    Log.w(REST_TAG, "API key #${keyIndex + 1} rejected (HTTP $code); rotating to backup key...")
                                    break
                                }
                                throw httpEx
                            }

                            if (code == 429) {
                                keyHitQuota = true
                                val retryAfterWaitMs = AiRetryPolicy.computeBoundedRetryAfterWaitMs(
                                    headerValue = httpRes.retryAfterHeader,
                                    maxWaitMs = 3_000L
                                )
                                if (!retried429Once &&
                                    isLastModelOnKey &&
                                    !hasNextKey &&
                                    retryAfterWaitMs != null &&
                                    retryAfterWaitMs + 500L < remainingBudgetMs()
                                ) {
                                    retried429Once = true
                                    if (retryAfterWaitMs > 0L) kotlinx.coroutines.delay(retryAfterWaitMs)
                                    continue
                                }
                                failedInCascade.add(modelId.lowercase())
                                if (!hasNextKey) {
                                    AiFallbackPolicy.markModelExhausted(
                                        modelId = modelId,
                                        errorMessage = errMsg,
                                        isDailyOrUnavailable = isHardDailyQuotaZero(errMsg),
                                        isUnavailable404 = false
                                    )
                                }
                                Log.w(REST_TAG, "Model $modelId hit HTTP 429 on key #${keyIndex + 1}; cascading (${index + 1}/${resolvedCandidates.size})...")
                                break
                            }

                            if (code == 404) {
                                failedInCascade.add(modelId.lowercase())
                                if (!AiErrorDiagnostics.isEndpointOrVersionNotFound404(errMsg)) {
                                    AiFallbackPolicy.markModelExhausted(
                                        modelId = modelId,
                                        errorMessage = errMsg,
                                        isDailyOrUnavailable = true,
                                        isUnavailable404 = true
                                    )
                                }
                                Log.w(REST_TAG, "Model $modelId unavailable (HTTP 404); cascading (${index + 1}/${resolvedCandidates.size})...")
                                break
                            }

                            if (isTransientOverloadStatus(code)) {
                                keyHitOverload = true
                                if (transientRetries < cappedTransientRetries) {
                                    val backoffMs = AiRetryPolicy.computeBackoffWithJitterMs(transientRetries)
                                    if (backoffMs + 250L < remainingBudgetMs()) {
                                        Log.w(REST_TAG, "Model $modelId transient HTTP $code; backoff ${backoffMs}ms (retry ${transientRetries + 1}/$cappedTransientRetries)")
                                        // Only reduce an explicitly non-null thinkingBudget to 0; never inject thinkingConfig when null!
                                        if (activeThinkingBudget != null &&
                                            com.example.domain.ai.GeminiThinkingConfigResolver.supportsZeroThinkingBudget(modelId)
                                        ) {
                                            activeThinkingBudget = 0
                                        }
                                        transientRetries++
                                        if (backoffMs > 0L) kotlinx.coroutines.delay(backoffMs)
                                        continue
                                    }
                                }
                                failedInCascade.add(modelId.lowercase())
                                AiFallbackPolicy.markModelTemporarilyOverloaded(modelId)
                                Log.w(REST_TAG, "Model $modelId overloaded (HTTP $code); failing over (${index + 1}/${resolvedCandidates.size})...")
                                break
                            }

                            if (isFallbackableHttpStatus(code)) {
                                failedInCascade.add(modelId.lowercase())
                                break
                            }
                            throw httpEx
                        }

                        recordEndpointModeFromUrl(cleanKey, endpointUrl)
                        markKeyHealthy(cleanKey)
                        val root = try {
                            JSONObject(body)
                        } catch (je: Exception) {
                            throw AiInvalidJsonResponseException(
                                provider = AiProvider.GEMINI,
                                modelId = modelId,
                                detail = "Malformed Gemini JSON body: ${body.take(180)}",
                                cause = je
                            )
                        }
                        val rawUsage = parseUsageMetadata(root.optJSONObject("usageMetadata"))
                        val inspection = com.example.domain.ai.GeminiResponseInspector.inspectUnaryResponse(
                            root = root,
                            modelId = modelId,
                            apiVersion = apiVersion,
                            httpStatus = code,
                            retryCount = transientRetries + if (retriedThoughtExpansionOnce) 1 else 0,
                            fallbackModelId = nextFallbackModel,
                            usage = rawUsage
                        )
                        val text = if (!responseSchemaKey.isNullOrBlank()) {
                            extractJsonObject(inspection.visibleText)
                        } else {
                            inspection.visibleText
                        }
                        if (text.isBlank()) {
                            val diagSummary = inspection.formatDiagnosticSummary()
                            Log.w(REST_TAG, diagSummary)
                            onAttemptFailed?.invoke(modelId, code, diagSummary)
                            AiDiagnosticTraceLog.record(
                                AiRequestTraceEntry(
                                    taskLabel = taskLabel,
                                    provider = "GEMINI",
                                    modelId = modelId,
                                    endpointHost = endpointHost,
                                    attempt = globalAttemptCounter,
                                    httpStatus = code,
                                    durationMs = elapsedMs,
                                    outcome = inspection.cause.name,
                                    finishReason = inspection.finishReason.ifBlank { inspection.promptBlockReason },
                                    detail = diagSummary
                                )
                            )
                            lastError = com.example.domain.ai.GeminiEmptyResponseException(inspection)

                            // Recovery 1: Thought-only or MAX_TOKENS empty output — expand token budget / disable thinking once
                            if (inspection.shouldRetrySameModelWithAdjustedBudget &&
                                !retriedThoughtExpansionOnce &&
                                remainingBudgetMs() >= 4_000L
                            ) {
                                retriedThoughtExpansionOnce = true
                                activeMaxOutputTokens = (activeMaxOutputTokens * 2).coerceIn(4096, 16_384)
                                if (com.example.domain.ai.GeminiThinkingConfigResolver.supportsThinkingBudget(modelId) &&
                                    com.example.domain.ai.GeminiThinkingConfigResolver.supportsZeroThinkingBudget(modelId)
                                ) {
                                    activeThinkingBudget = 0
                                }
                                Log.w(REST_TAG, "Model $modelId hit ${inspection.cause.name}; retrying once with maxOutputTokens=$activeMaxOutputTokens")
                                continue
                            }

                            // Recovery 2: Transient empty candidates/parts — bounded backoff retry on same model before failing over
                            if (inspection.isTransientSameModelRetryable && transientRetries < cappedTransientRetries) {
                                val backoffMs = AiRetryPolicy.computeBackoffWithJitterMs(transientRetries)
                                if (backoffMs + 400L < remainingBudgetMs()) {
                                    transientRetries++
                                    if (backoffMs > 0L) kotlinx.coroutines.delay(backoffMs)
                                    continue
                                }
                            }

                            failedInCascade.add(modelId.lowercase())
                            break
                        }
                        AiFallbackPolicy.markModelHealthy(modelId)
                        val finishReason = inspection.finishReason.ifBlank { extractFinishReason(root) }
                        val reportedModelVersion = extractModelVersion(root)
                        val execResolution = AiFallbackPolicy.resolveExecutionMetadata(
                            requestedModelId = primaryRequestedModel.ifBlank { modelId },
                            attemptedModelId = modelId,
                            reportedModelVersion = reportedModelVersion
                        )
                        val usage = parseUsageMetadata(root.optJSONObject("usageMetadata"))
                            .copy(
                                finishReason = finishReason,
                                requestedModelId = execResolution.requestedModelId,
                                actualModelVersion = execResolution.actualModelId,
                                wasFallback = execResolution.wasFallback,
                                wasRouted = execResolution.wasRouted,
                                routingNote = execResolution.routingNote
                            )
                        AiDiagnosticTraceLog.record(
                            AiRequestTraceEntry(
                                taskLabel = taskLabel,
                                provider = "GEMINI",
                                modelId = execResolution.actualModelId,
                                endpointHost = endpointHost,
                                attempt = globalAttemptCounter,
                                httpStatus = code,
                                durationMs = elapsedMs,
                                outcome = "SUCCESS",
                                finishReason = finishReason
                            )
                        )
                        return@withContext RestGenerateResult(
                            text = text,
                            modelUsed = execResolution.actualModelId,
                            usage = usage,
                            requestedModelId = execResolution.requestedModelId,
                            wasFallback = execResolution.wasFallback,
                            wasRouted = execResolution.wasRouted,
                            routingNote = execResolution.routingNote
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: GeminiApiHttpException) {
                        lastError = e
                        if (!isFallbackableHttpStatus(e.statusCode)) throw e
                        break
                    } catch (e: AiInvalidJsonResponseException) {
                        lastError = e
                        onAttemptFailed?.invoke(modelId, null, AiSecretRedactor.redact(e.message))
                        throw e
                    } catch (e: java.net.SocketTimeoutException) {
                        lastError = e
                        keyHitOverload = true
                        onAttemptFailed?.invoke(modelId, 408, "SocketTimeoutException: ${e.localizedMessage ?: "timed out"}")
                        AiDiagnosticTraceLog.record(
                            AiRequestTraceEntry(
                                taskLabel = taskLabel,
                                provider = "GEMINI",
                                modelId = modelId,
                                endpointHost = endpointHost,
                                attempt = globalAttemptCounter,
                                httpStatus = 408,
                                durationMs = (System.currentTimeMillis() - attemptStartMs).coerceAtLeast(1L),
                                outcome = "TIMEOUT",
                                detail = e.localizedMessage ?: "SocketTimeoutException"
                            )
                        )
                        if (transientRetries < cappedTransientRetries) {
                            val backoffMs = AiRetryPolicy.computeBackoffWithJitterMs(transientRetries)
                            if (backoffMs + 250L < remainingBudgetMs()) {
                                transientRetries++
                                if (backoffMs > 0L) kotlinx.coroutines.delay(backoffMs)
                                continue
                            }
                        }
                        failedInCascade.add(modelId.lowercase())
                        AiFallbackPolicy.markModelTemporarilyOverloaded(modelId)
                        break
                    } catch (e: Exception) {
                        lastError = e
                        failedInCascade.add(modelId.lowercase())
                        val redacted = AiSecretRedactor.redact(e.localizedMessage ?: e.javaClass.simpleName)
                        onAttemptFailed?.invoke(modelId, null, redacted)
                        AiDiagnosticTraceLog.record(
                            AiRequestTraceEntry(
                                taskLabel = taskLabel,
                                provider = "GEMINI",
                                modelId = modelId,
                                endpointHost = endpointHost,
                                attempt = globalAttemptCounter,
                                httpStatus = null,
                                durationMs = (System.currentTimeMillis() - attemptStartMs).coerceAtLeast(1L),
                                outcome = "IO_ERROR",
                                detail = redacted
                            )
                        )
                        val isOfflineOrDns = e is java.net.UnknownHostException || e is java.net.ConnectException
                        if (isOfflineOrDns) throw e
                        break
                    }
                }
                if (keyInvalid) break
            }

            if (hasNextKey && remainingBudgetMs() > 0L) {
                when {
                    keyInvalid || keyHitQuota -> markKeyTemporarilyCoolingDown(cleanKey, KEY_QUOTA_COOLDOWN_MS)
                    keyHitOverload -> markKeyTemporarilyCoolingDown(cleanKey, KEY_OVERLOAD_COOLDOWN_MS)
                }
                Log.w(REST_TAG, "Exhausted candidates on API key #${keyIndex + 1}; rotating to backup key #${keyIndex + 2}/${orderedKeys.size}...")
            }
        }
        throw lastError ?: IllegalStateException("All Gemini REST model candidates failed.")
    }

    data class RestBinaryResult(
        val bytes: ByteArray,
        val mimeType: String,
        val modelUsed: String
    )

    sealed interface RestBinaryOutcome {
        data class Success(val result: RestBinaryResult) : RestBinaryOutcome
        data class Failure(
            val reason: String,
            val httpStatusCode: Int? = null,
            val modelAttempted: String = ""
        ) : RestBinaryOutcome
    }

    private fun buildBinaryModalityBody(
        textPrompt: String,
        responseModalities: List<String>,
        speechVoiceName: String?,
        speechLanguageCode: String?,
        speechStyle: String?,
        includeExtendedSpeechFields: Boolean
    ): String {
        val genCfg = JSONObject().apply {
            val modArr = JSONArray()
            responseModalities.forEach { modArr.put(it) }
            put("responseModalities", modArr)
            if (!speechVoiceName.isNullOrBlank()) {
                val speechCfg = JSONObject().put(
                    "voiceConfig",
                    JSONObject().put(
                        "prebuiltVoiceConfig",
                        JSONObject().put("voiceName", speechVoiceName)
                    )
                )
                if (includeExtendedSpeechFields && !speechLanguageCode.isNullOrBlank()) {
                    speechCfg.put("languageCode", speechLanguageCode)
                }
                put("speechConfig", speechCfg)
            }
        }
        val textPartObj = JSONObject().put("text", textPrompt).apply {
            if (includeExtendedSpeechFields && !speechStyle.isNullOrBlank()) {
                put("speechMetadata", JSONObject().put("style", speechStyle))
            }
        }
        return JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(textPartObj))
                )
            )
            put("generationConfig", genCfg)
        }.toString()
    }

    /**
     * Calls Gemini REST API requesting a binary response modality (e.g. AUDIO for Cloud TTS
     * or IMAGE for scientific illustration) and returns full diagnostic outcome (bytes + mimeType
     * or exact HTTP status code + error reason).
     * Automatically falls back to a universal standard TTS payload if the endpoint rejects
     * `speechMetadata` or `languageCode` with HTTP 400, and backs off on HTTP 503 high demand.
     */
    suspend fun generateBinaryModalityDetailed(
        apiKey: String,
        modelCandidates: List<String>,
        textPrompt: String,
        responseModalities: List<String>,
        speechVoiceName: String? = null,
        speechLanguageCode: String? = null,
        speechStyle: String? = null,
        readTimeoutMs: Int = 55_000
    ): RestBinaryOutcome = withContext(Dispatchers.IO) {
        val cleanKey = orderKeysForAttempt(parseApiKeys(apiKey)).firstOrNull().orEmpty()
        if (cleanKey.isEmpty()) {
            return@withContext RestBinaryOutcome.Failure("Custom Gemini API key is empty")
        }

        val isAudioRequest = responseModalities.any { it.equals("AUDIO", ignoreCase = true) }
        val resolvedModels = if (isAudioRequest) {
            resolveTtsModelCandidates(cleanKey, modelCandidates)
        } else {
            modelCandidates.distinct()
        }

        val fullBody = buildBinaryModalityBody(
            textPrompt = textPrompt,
            responseModalities = responseModalities,
            speechVoiceName = speechVoiceName,
            speechLanguageCode = speechLanguageCode,
            speechStyle = speechStyle,
            includeExtendedSpeechFields = true
        )
        val minimalBody by lazy {
            buildBinaryModalityBody(
                textPrompt = textPrompt,
                responseModalities = responseModalities,
                speechVoiceName = speechVoiceName,
                speechLanguageCode = null,
                speechStyle = null,
                includeExtendedSpeechFields = false
            )
        }

        var lastFailure: RestBinaryOutcome.Failure? = null
        for (modelId in resolvedModels) {
            val endpoints = buildModelEndpointUrls(
                cleanKey = cleanKey,
                modelId = modelId,
                action = "generateContent",
                preferBetaForVertex = true
            )
            val payloadVariants = if (!speechLanguageCode.isNullOrBlank() || !speechStyle.isNullOrBlank()) {
                listOf(fullBody, minimalBody).distinct()
            } else {
                listOf(fullBody)
            }

            var endpointIdx = 0
            var variantIndex = 0
            var transientRetried = false
            while (endpointIdx < endpoints.size && variantIndex < payloadVariants.size) {
                val requestBody = payloadVariants[variantIndex]
                var conn: HttpURLConnection? = null
                try {
                    val url = URL(endpoints[endpointIdx])
                    conn = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        doOutput = true
                        connectTimeout = 18_000
                        readTimeout = readTimeoutMs
                        setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                        setRequestProperty("x-goog-api-key", cleanKey)
                    }
                    OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                        writer.write(requestBody)
                        writer.flush()
                    }
                    val code = conn.responseCode
                    val body = readStreamText(if (code in 200..299) conn.inputStream else conn.errorStream)
                    if (code !in 200..299) {
                        val errMsg = parseErrorMessage(body, code)
                        Log.w(REST_TAG, "Binary modality $modelId (ep=$endpointIdx, variant=$variantIndex) returned HTTP $code: $errMsg")
                        lastFailure = RestBinaryOutcome.Failure(
                            reason = errMsg,
                            httpStatusCode = code,
                            modelAttempted = modelId
                        )
                        val currentUrl = endpoints[endpointIdx]
                        val nextUrl = endpoints.getOrNull(endpointIdx + 1)
                        val shouldTryNextEndpoint = nextUrl != null && (
                            (code == 404 && isVertexUrl(currentUrl) && isVertexUrl(nextUrl)) ||
                                ((code == 401 || code == 403) && !isVertexUrl(currentUrl) && isVertexUrl(nextUrl))
                            )
                        if (shouldTryNextEndpoint) {
                            endpointIdx++
                            variantIndex = 0
                            continue
                        }
                        // If HTTP 400 on full TTS payload, immediately retry the universal minimal TTS payload on the same model
                        if (code == 400 && variantIndex + 1 < payloadVariants.size) {
                            variantIndex++
                            continue
                        }
                        // Mark exhausted TTS models in AiFallbackPolicy so subsequent audio requests bypass 429'd models immediately
                        if (isAudioRequest && (code == 429 || code == 404)) {
                            AiFallbackPolicy.markModelExhausted(
                                modelId = modelId,
                                errorMessage = errMsg,
                                isDailyOrUnavailable = code == 404 || isHardDailyQuotaZero(errMsg)
                            )
                            break
                        }
                        // If HTTP 503/500 transient overload, wait 900ms and retry once on the same model
                        if (isTransientOverloadStatus(code) && !transientRetried) {
                            transientRetried = true
                            kotlinx.coroutines.delay(900L)
                            continue
                        }
                        if (isFallbackableHttpStatus(code) || code == 400) {
                            break
                        }
                        return@withContext lastFailure
                    }

                    recordEndpointModeFromUrl(cleanKey, endpoints[endpointIdx])
                    if (isAudioRequest) {
                        AiFallbackPolicy.markModelHealthy(modelId)
                    }
                    val root = JSONObject(body)
                    val candidates = root.optJSONArray("candidates")
                    if (candidates == null || candidates.length() == 0) {
                        val msg = "Gemini REST ($modelId) returned no candidates"
                        Log.w(REST_TAG, msg)
                        lastFailure = RestBinaryOutcome.Failure(reason = msg, httpStatusCode = code, modelAttempted = modelId)
                        break
                    }
                    for (c in 0 until candidates.length()) {
                        val parts = candidates.optJSONObject(c)
                            ?.optJSONObject("content")
                            ?.optJSONArray("parts") ?: continue
                        for (p in 0 until parts.length()) {
                            val partObj = parts.optJSONObject(p) ?: continue
                            val inline = partObj.optJSONObject("inlineData")
                                ?: partObj.optJSONObject("inline_data")
                                ?: continue
                            val b64 = inline.optString("data").trim()
                            val mime = inline.optString("mimeType").ifBlank { inline.optString("mime_type") }.trim()
                            if (b64.isNotEmpty()) {
                                val bytes = Base64.decode(b64, Base64.DEFAULT)
                                if (bytes.isNotEmpty()) {
                                    return@withContext RestBinaryOutcome.Success(
                                        RestBinaryResult(
                                            bytes = bytes,
                                            mimeType = mime,
                                            modelUsed = modelId
                                        )
                                    )
                                }
                            }
                        }
                    }
                    val noPartMsg = "Gemini REST ($modelId) returned HTTP $code without inlineData audio/image bytes"
                    Log.w(REST_TAG, noPartMsg)
                    lastFailure = RestBinaryOutcome.Failure(reason = noPartMsg, httpStatusCode = code, modelAttempted = modelId)
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val msg = "${e.javaClass.simpleName}: ${e.localizedMessage ?: "network/IO error"}"
                    Log.e(REST_TAG, "Binary modality $modelId error: $msg", e)
                    lastFailure = RestBinaryOutcome.Failure(reason = msg, httpStatusCode = null, modelAttempted = modelId)
                    break
                } finally {
                    conn?.disconnect()
                }
            }
        }
        lastFailure ?: RestBinaryOutcome.Failure("All Gemini REST binary modality models failed")
    }

    /**
     * Convenience wrapper for callers that only need bytes + mimeType (e.g. scientific illustrations).
     */
    suspend fun generateBinaryModality(
        apiKey: String,
        modelCandidates: List<String>,
        textPrompt: String,
        responseModalities: List<String>,
        speechVoiceName: String? = null,
        readTimeoutMs: Int = 55_000
    ): Pair<ByteArray, String>? = when (
        val outcome = generateBinaryModalityDetailed(
            apiKey = apiKey,
            modelCandidates = modelCandidates,
            textPrompt = textPrompt,
            responseModalities = responseModalities,
            speechVoiceName = speechVoiceName,
            readTimeoutMs = readTimeoutMs
        )
    ) {
        is RestBinaryOutcome.Success -> outcome.result.bytes to outcome.result.mimeType
        is RestBinaryOutcome.Failure -> null
    }

    fun streamGenerateContent(
        apiKey: String,
        modelCandidates: List<String>,
        inlineParts: List<RestInlinePart>,
        textPrompt: String,
        maxOutputTokens: Int = 8192,
        thinkingBudget: Int? = null,
        maxCascadeModels: Int = DEFAULT_MAX_CASCADE_MODELS,
        readTimeoutMs: Int = DEFAULT_STREAM_READ_TIMEOUT_MS,
        connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
        totalBudgetMs: Long = DEFAULT_STREAM_TOTAL_BUDGET_MS,
        maxTransientRetries: Int = 1,
        taskLabel: String = "GeminiStream",
        onAttemptFailed: ((modelId: String, statusCode: Int?, errorMessage: String) -> Unit)? = null,
        onCompleted: (modelUsed: String, usage: RestUsage) -> Unit
    ): Flow<String> = flow {
        val orderedKeys = orderKeysForAttempt(parseApiKeys(apiKey))
        if (orderedKeys.isEmpty()) {
            throw IllegalArgumentException("Gemini API key is empty.")
        }
        val startedMs = System.currentTimeMillis()
        val streamDeadlineMs = startedMs + totalBudgetMs.coerceAtLeast(300L)
        fun remainingStreamBudgetMs(): Long = (streamDeadlineMs - System.currentTimeMillis()).coerceAtLeast(0L)

        fun buildStreamBody(
            budget: Int?,
            tokensLimit: Int = maxOutputTokens,
            includeSafety: Boolean = true
        ): String = buildRequestBodyJson(
            inlineParts = inlineParts,
            textPrompt = textPrompt,
            useJsonMimeType = false,
            maxOutputTokens = tokensLimit,
            thinkingBudget = budget,
            includeSafetySettings = includeSafety
        ).toString()

        val primaryRequestedModel = modelCandidates.firstOrNull()?.trim().orEmpty()
        val boundedConnectTimeout = connectTimeoutMs.coerceIn(1_000, 20_000)
        val boundedStreamReadTimeout = readTimeoutMs.coerceIn(150, 90_000)
        val cappedTransientRetries = maxTransientRetries.coerceIn(0, 2)
        var lastError: Throwable? = null
        var succeeded = false
        var hadAnyPartialOutput = false
        var lastResolvedCandidates: List<String> = modelCandidates
        var globalAttemptCounter = 0

        for ((keyIndex, cleanKey) in orderedKeys.withIndex()) {
            currentCoroutineContext().ensureActive()
            if (remainingStreamBudgetMs() <= 0L) {
                lastError = lastError ?: java.net.SocketTimeoutException("Gemini streaming exceeded total budget (${totalBudgetMs}ms).")
                break
            }
            val hasNextKey = keyIndex < orderedKeys.lastIndex
            val resolvedCandidates = capCascadeCandidates(
                resolveTextModelCandidatesFast(cleanKey, modelCandidates),
                maxCascadeModels
            )
            lastResolvedCandidates = resolvedCandidates
            val failedInCascade = HashSet<String>()
            var keyHitQuota = false
            var keyHitOverload = false
            var keyInvalid = false

            for ((modelIdx, modelId) in resolvedCandidates.withIndex()) {
                currentCoroutineContext().ensureActive()
                if (remainingStreamBudgetMs() <= 0L) {
                    lastError = lastError ?: java.net.SocketTimeoutException("Gemini streaming exceeded total budget (${totalBudgetMs}ms).")
                    break
                }
                if (shouldSkipRedundantRoutedAlias(modelId, failedInCascade)) {
                    Log.i(REST_TAG, "Skipping redundant compatibility-routed streaming alias $modelId because its target backend already failed in this cascade")
                    continue
                }
                val isLastModelOnKey = modelIdx == resolvedCandidates.lastIndex
                val nextStreamFallbackModel = resolvedCandidates.getOrNull(modelIdx + 1).orEmpty()
                val streamEndpoints = buildModelEndpointUrls(
                    cleanKey = cleanKey,
                    modelId = modelId,
                    action = "streamGenerateContent",
                    querySuffix = "?alt=sse"
                )
                var activeBudget = if (com.example.domain.ai.GeminiThinkingConfigResolver.supportsThinkingBudget(modelId)) {
                    thinkingBudget
                } else {
                    null
                }
                var activeStreamMaxOutputTokens = maxOutputTokens
                var includeSafety = true
                var epIdx = 0
                var strippedThinkingOn400 = false
                var strippedSafetyOn400 = false
                var retriedThoughtExpansionOnce = false
                var retried429Once = false
                var transientRetries = 0

                while (epIdx < streamEndpoints.size) {
                    currentCoroutineContext().ensureActive()
                    val budgetLeft = remainingStreamBudgetMs()
                    if (budgetLeft <= 0L) {
                        lastError = lastError ?: java.net.SocketTimeoutException("Gemini streaming exceeded total budget (${totalBudgetMs}ms).")
                        break
                    }
                    val endpointUrl = streamEndpoints[epIdx]
                    val endpointHost = extractSafeHost(endpointUrl)
                    val streamApiVersion = com.example.domain.ai.GeminiResponseInspector.extractApiVersionFromUrl(endpointUrl)
                    val attemptStartMs = System.currentTimeMillis()
                    globalAttemptCounter++

                    var conn: HttpURLConnection? = null
                    var rawStream: InputStream? = null
                    var cancelHandle: kotlinx.coroutines.DisposableHandle? = null
                    var deadlineFuture: ScheduledFuture<*>? = null
                    val deadlineTriggered = java.util.concurrent.atomic.AtomicBoolean(false)

                    val accumulated = StringBuilder()
                    var latestUsage = RestUsage()
                    var latestFinishReason = ""
                    var latestModelVersion = ""
                    var latestPromptBlockReason = ""
                    val blockedSafetyCategories = linkedSetOf<String>()
                    var maxCandidateCount = 0
                    var totalThoughtPartCount = 0
                    var totalNonTextPartCount = 0
                    var sawAnyContentObject = false
                    var emittedAny = false
                    var lastEmittedLen = 0
                    var lastEmitMs = 0L

                    suspend fun flushPendingEmit(force: Boolean) {
                        val currentLen = accumulated.length
                        if (currentLen <= lastEmittedLen) return
                        val now = System.currentTimeMillis()
                        if (force || lastEmittedLen == 0 || (currentLen - lastEmittedLen) >= 16 || (now - lastEmitMs) >= 32L) {
                            lastEmittedLen = currentLen
                            lastEmitMs = now
                            emit(accumulated.toString())
                        }
                    }

                    try {
                        val effectiveReadTimeout = minOf(boundedStreamReadTimeout.toLong(), budgetLeft).toInt().coerceAtLeast(150)
                        val effectiveConnectTimeout = minOf(boundedConnectTimeout.toLong(), budgetLeft).toInt().coerceAtLeast(150)
                        val url = URL(endpointUrl)
                        val opened = (url.openConnection() as HttpURLConnection).apply {
                            requestMethod = "POST"
                            doOutput = true
                            connectTimeout = effectiveConnectTimeout
                            readTimeout = effectiveReadTimeout
                            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                            setRequestProperty("Accept", "text/event-stream")
                            setRequestProperty("x-goog-api-key", cleanKey)
                        }
                        conn = opened
                        val (code, retryAfterHeader) = openStreamResponseCancellable(
                            opened,
                            buildStreamBody(
                                budget = activeBudget,
                                tokensLimit = activeStreamMaxOutputTokens,
                                includeSafety = includeSafety
                            )
                        )
                        if (code !in 200..299) {
                            val errBody = readStreamText(opened.errorStream)
                            val errMsg = parseErrorMessage(errBody, code)
                            val httpEx = GeminiApiHttpException(code, errMsg)
                            lastError = httpEx
                            onAttemptFailed?.invoke(modelId, code, errMsg)
                            AiDiagnosticTraceLog.record(
                                AiRequestTraceEntry(
                                    taskLabel = taskLabel,
                                    provider = "GEMINI",
                                    modelId = modelId,
                                    endpointHost = endpointHost,
                                    attempt = globalAttemptCounter,
                                    httpStatus = code,
                                    durationMs = (System.currentTimeMillis() - attemptStartMs).coerceAtLeast(1L),
                                    outcome = "STREAM_HTTP_ERROR",
                                    detail = errMsg
                                )
                            )

                            val nextUrl = streamEndpoints.getOrNull(epIdx + 1)
                            val shouldTryNextEndpoint = nextUrl != null && (
                                ((code == 404 || (code == 400 && activeBudget == null)) && isVertexUrl(endpointUrl) && isVertexUrl(nextUrl)) ||
                                    ((code == 400 || code == 401 || code == 403) && !isVertexUrl(endpointUrl) && isVertexUrl(nextUrl))
                                )
                            if (shouldTryNextEndpoint) {
                                epIdx++
                                strippedThinkingOn400 = false
                                transientRetries = 0
                                continue
                            }

                            if (code == 400) {
                                if (!strippedThinkingOn400 &&
                                    activeBudget != null &&
                                    com.example.domain.ai.GeminiThinkingConfigResolver.isThinkingConfigRejection(errMsg)
                                ) {
                                    Log.w(REST_TAG, "Streaming model $modelId rejected thinkingConfig (HTTP 400); retrying once without thinkingConfig")
                                    com.example.domain.ai.GeminiThinkingConfigResolver.markModelRejectedThinkingBudget(modelId)
                                    activeBudget = null
                                    strippedThinkingOn400 = true
                                    continue
                                }
                                if (!strippedSafetyOn400 &&
                                    includeSafety &&
                                    com.example.domain.ai.GeminiResponseInspector.isSafetySettingsRejection(errMsg)
                                ) {
                                    Log.w(REST_TAG, "Streaming model $modelId rejected safetySettings (HTTP 400); retrying once without safetySettings")
                                    includeSafety = false
                                    strippedSafetyOn400 = true
                                    continue
                                }
                                throw httpEx
                            }

                            if (code == 413) {
                                throw httpEx
                            }

                            if (isInvalidApiKeyError(code, errMsg)) {
                                keyInvalid = true
                                if (hasNextKey) {
                                    Log.w(REST_TAG, "Streaming API key #${keyIndex + 1} rejected (HTTP $code); rotating to backup key...")
                                    break
                                }
                                throw httpEx
                            }

                            if (code == 429) {
                                keyHitQuota = true
                                val retryAfterWaitMs = AiRetryPolicy.computeBoundedRetryAfterWaitMs(
                                    headerValue = retryAfterHeader,
                                    maxWaitMs = 3_000L
                                )
                                if (!retried429Once &&
                                    isLastModelOnKey &&
                                    !hasNextKey &&
                                    retryAfterWaitMs != null &&
                                    retryAfterWaitMs + 500L < remainingStreamBudgetMs()
                                ) {
                                    retried429Once = true
                                    if (retryAfterWaitMs > 0L) kotlinx.coroutines.delay(retryAfterWaitMs)
                                    continue
                                }
                                failedInCascade.add(modelId.lowercase())
                                if (!hasNextKey) {
                                    AiFallbackPolicy.markModelExhausted(
                                        modelId = modelId,
                                        errorMessage = errMsg,
                                        isDailyOrUnavailable = isHardDailyQuotaZero(errMsg),
                                        isUnavailable404 = false
                                    )
                                }
                                break
                            }

                            if (code == 404) {
                                failedInCascade.add(modelId.lowercase())
                                if (!AiErrorDiagnostics.isEndpointOrVersionNotFound404(errMsg)) {
                                    AiFallbackPolicy.markModelExhausted(
                                        modelId = modelId,
                                        errorMessage = errMsg,
                                        isDailyOrUnavailable = true,
                                        isUnavailable404 = true
                                    )
                                }
                                break
                            }

                            if (isTransientOverloadStatus(code)) {
                                keyHitOverload = true
                                if (transientRetries < cappedTransientRetries) {
                                    val backoffMs = AiRetryPolicy.computeBackoffWithJitterMs(transientRetries)
                                    if (backoffMs + 250L < remainingStreamBudgetMs()) {
                                        transientRetries++
                                        if (backoffMs > 0L) kotlinx.coroutines.delay(backoffMs)
                                        continue
                                    }
                                }
                                failedInCascade.add(modelId.lowercase())
                                AiFallbackPolicy.markModelTemporarilyOverloaded(modelId)
                                break
                            }

                            if (isFallbackableHttpStatus(code)) {
                                failedInCascade.add(modelId.lowercase())
                                break
                            }
                            throw httpEx
                        }

                        recordEndpointModeFromUrl(cleanKey, endpointUrl)
                        markKeyHealthy(cleanKey)

                        val streamIn = opened.inputStream
                        rawStream = streamIn
                        cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                            if (cause != null) {
                                disconnectAsync(opened, streamIn)
                            }
                        }
                        val remainingForRead = remainingStreamBudgetMs()
                        if (remainingForRead > 0L) {
                            deadlineFuture = httpCleanupScheduler.schedule(
                                {
                                    deadlineTriggered.set(true)
                                    runCatching { streamIn.close() }
                                    runCatching { opened.disconnect() }
                                },
                                remainingForRead,
                                TimeUnit.MILLISECONDS
                            )
                        }

                        var streamEmbeddedError: GeminiApiHttpException? = null
                        val readSummary = try {
                            SseEventStreamParser.readEventsDetailed(
                                inputStream = streamIn,
                                deadlineMs = streamDeadlineMs
                            ) { sseEvent ->
                                val chunkObj = runCatching { JSONObject(sseEvent.data) }.getOrNull() ?: return@readEventsDetailed
                                val errObj = chunkObj.optJSONObject("error")
                                if (errObj != null) {
                                    val errCode = errObj.optInt("code", 500).takeIf { it in 400..599 } ?: 500
                                    val errMsg = AiSecretRedactor.redact(errObj.optString("message", "Gemini streaming error"))
                                    val embedded = GeminiApiHttpException(errCode, "HTTP $errCode: $errMsg")
                                    streamEmbeddedError = embedded
                                    throw EmbeddedSseErrorAbort(embedded)
                                }
                                val chunkPromptBlock = com.example.domain.ai.GeminiResponseInspector.extractPromptBlockReason(chunkObj)
                                if (chunkPromptBlock.isNotEmpty()) {
                                    latestPromptBlockReason = chunkPromptBlock
                                }
                                blockedSafetyCategories.addAll(
                                    com.example.domain.ai.GeminiResponseInspector.extractBlockedSafetyCategories(chunkObj)
                                )
                                val chunkInspection = com.example.domain.ai.GeminiResponseInspector.inspectUnaryResponse(
                                    root = chunkObj,
                                    modelId = modelId,
                                    apiVersion = streamApiVersion,
                                    httpStatus = code
                                )
                                if (chunkInspection.candidateCount > maxCandidateCount) {
                                    maxCandidateCount = chunkInspection.candidateCount
                                }
                                totalThoughtPartCount += chunkInspection.thoughtPartCount
                                totalNonTextPartCount += chunkInspection.nonTextPartCount
                                if (chunkInspection.hasContentObject) {
                                    sawAnyContentObject = true
                                }
                                chunkObj.optJSONObject("usageMetadata")?.let {
                                    latestUsage = parseUsageMetadata(it)
                                }
                                val chunkVersion = extractModelVersion(chunkObj)
                                if (chunkVersion.isNotEmpty()) {
                                    latestModelVersion = chunkVersion
                                }
                                val chunkFinish = chunkInspection.finishReason.ifBlank { extractFinishReason(chunkObj) }
                                if (chunkFinish.isNotEmpty()) {
                                    latestFinishReason = chunkFinish
                                }
                                val piece = chunkInspection.visibleText
                                if (piece.isNotEmpty()) {
                                    emittedAny = true
                                    hadAnyPartialOutput = true
                                    accumulated.append(piece)
                                    flushPendingEmit(force = false)
                                }
                            }
                        } catch (abort: EmbeddedSseErrorAbort) {
                            streamEmbeddedError = abort.httpError
                            SseStreamReadSummary(sawDone = false, eventCount = 0, hadTruncatedJsonAtEof = false)
                        }

                        // Ensure every buffered character reaches the UI before handling completion or errors
                        flushPendingEmit(force = true)

                        if (streamEmbeddedError != null) {
                            val embedded = streamEmbeddedError!!
                            if (emittedAny && accumulated.isNotBlank()) {
                                throw AiStreamingInterruptedException(
                                    partialText = accumulated.toString(),
                                    provider = AiProvider.GEMINI,
                                    modelId = modelId,
                                    reason = "SseError:HTTP_${embedded.statusCode}",
                                    cause = embedded
                                )
                            }
                            lastError = embedded
                            onAttemptFailed?.invoke(modelId, embedded.statusCode, embedded.message)
                            if (isTransientOverloadStatus(embedded.statusCode) && transientRetries < cappedTransientRetries) {
                                val backoffMs = AiRetryPolicy.computeBackoffWithJitterMs(transientRetries)
                                if (backoffMs + 250L < remainingStreamBudgetMs()) {
                                    transientRetries++
                                    if (backoffMs > 0L) kotlinx.coroutines.delay(backoffMs)
                                    continue
                                }
                            }
                            if (!isFallbackableHttpStatus(embedded.statusCode)) throw embedded
                            break
                        }

                        if (readSummary.hitDeadline || deadlineTriggered.get()) {
                            throw AiStreamingInterruptedException(
                                partialText = accumulated.toString(),
                                provider = AiProvider.GEMINI,
                                modelId = modelId,
                                reason = "TotalDurationExceeded"
                            )
                        }

                        if (readSummary.hadTruncatedJsonAtEof) {
                            throw AiStreamingInterruptedException(
                                partialText = accumulated.toString(),
                                provider = AiProvider.GEMINI,
                                modelId = modelId,
                                reason = "TruncatedJsonAtEOF"
                            )
                        }

                        if (accumulated.isNotBlank()) {
                            // If stream ended at EOF with NO finishReason and NO [DONE] sentinel, treat as interrupted!
                            if (latestFinishReason.isBlank() && !readSummary.sawDone) {
                                throw AiStreamingInterruptedException(
                                    partialText = accumulated.toString(),
                                    provider = AiProvider.GEMINI,
                                    modelId = modelId,
                                    reason = "UnexpectedEOF"
                                )
                            }

                            val upperFinish = latestFinishReason.uppercase()
                            val isBlocked = upperFinish.contains("SAFETY") ||
                                upperFinish.contains("RECITATION") ||
                                upperFinish.contains("PROHIBITED") ||
                                upperFinish.contains("BLOCKLIST")
                            if (!isBlocked && !AiCompletenessValidator.isStreamOutputIncomplete(accumulated.toString(), latestFinishReason)) {
                                AiFallbackPolicy.markModelHealthy(modelId)
                            }
                            val execResolution = AiFallbackPolicy.resolveExecutionMetadata(
                                requestedModelId = primaryRequestedModel.ifBlank { modelId },
                                attemptedModelId = modelId,
                                reportedModelVersion = latestModelVersion
                            )
                            AiDiagnosticTraceLog.record(
                                AiRequestTraceEntry(
                                    taskLabel = taskLabel,
                                    provider = "GEMINI",
                                    modelId = execResolution.actualModelId,
                                    endpointHost = endpointHost,
                                    attempt = globalAttemptCounter,
                                    httpStatus = code,
                                    durationMs = (System.currentTimeMillis() - attemptStartMs).coerceAtLeast(1L),
                                    outcome = "STREAM_SUCCESS",
                                    finishReason = latestFinishReason
                                )
                            )
                            onCompleted(
                                execResolution.actualModelId,
                                latestUsage.copy(
                                    finishReason = latestFinishReason,
                                    requestedModelId = execResolution.requestedModelId,
                                    actualModelVersion = execResolution.actualModelId,
                                    wasFallback = execResolution.wasFallback,
                                    wasRouted = execResolution.wasRouted,
                                    routingNote = execResolution.routingNote
                                )
                            )
                            succeeded = true
                            break
                        } else {
                            val streamInspection = com.example.domain.ai.GeminiResponseInspector.inspectEmptyStreamCompletion(
                                modelId = modelId,
                                apiVersion = streamApiVersion,
                                httpStatus = code,
                                maxCandidateCount = maxCandidateCount,
                                finishReason = latestFinishReason,
                                promptBlockReason = latestPromptBlockReason,
                                blockedSafetyCategories = blockedSafetyCategories.toList(),
                                thoughtPartCount = totalThoughtPartCount,
                                nonTextPartCount = totalNonTextPartCount,
                                hasContentObject = sawAnyContentObject,
                                streamEventCount = readSummary.eventCount,
                                wasInterrupted = readSummary.hitDeadline || readSummary.hadTruncatedJsonAtEof || deadlineTriggered.get(),
                                retryCount = transientRetries + if (retriedThoughtExpansionOnce) 1 else 0,
                                fallbackModelId = nextStreamFallbackModel,
                                usage = latestUsage.takeIf { it.usageMetadataAvailable }
                            )
                            val diagSummary = streamInspection.formatDiagnosticSummary()
                            Log.w(REST_TAG, diagSummary)
                            onAttemptFailed?.invoke(modelId, code, diagSummary)
                            AiDiagnosticTraceLog.record(
                                AiRequestTraceEntry(
                                    taskLabel = taskLabel,
                                    provider = "GEMINI",
                                    modelId = modelId,
                                    endpointHost = endpointHost,
                                    attempt = globalAttemptCounter,
                                    httpStatus = code,
                                    durationMs = (System.currentTimeMillis() - attemptStartMs).coerceAtLeast(1L),
                                    outcome = streamInspection.cause.name,
                                    finishReason = streamInspection.finishReason.ifBlank { streamInspection.promptBlockReason },
                                    detail = diagSummary
                                )
                            )
                            lastError = com.example.domain.ai.GeminiEmptyResponseException(streamInspection)

                            if (streamInspection.shouldRetrySameModelWithAdjustedBudget &&
                                !retriedThoughtExpansionOnce &&
                                remainingStreamBudgetMs() >= 4_000L
                            ) {
                                retriedThoughtExpansionOnce = true
                                activeStreamMaxOutputTokens = (activeStreamMaxOutputTokens * 2).coerceIn(4096, 16_384)
                                if (com.example.domain.ai.GeminiThinkingConfigResolver.supportsThinkingBudget(modelId) &&
                                    com.example.domain.ai.GeminiThinkingConfigResolver.supportsZeroThinkingBudget(modelId)
                                ) {
                                    activeBudget = 0
                                }
                                continue
                            }

                            if (streamInspection.isTransientSameModelRetryable && transientRetries < cappedTransientRetries) {
                                val backoffMs = AiRetryPolicy.computeBackoffWithJitterMs(transientRetries)
                                if (backoffMs + 400L < remainingStreamBudgetMs()) {
                                    transientRetries++
                                    if (backoffMs > 0L) kotlinx.coroutines.delay(backoffMs)
                                    continue
                                }
                            }
                            failedInCascade.add(modelId.lowercase())
                            break
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: AiStreamingInterruptedException) {
                        throw e
                    } catch (e: GeminiApiHttpException) {
                        lastError = e
                        flushPendingEmit(force = true)
                        if (emittedAny && accumulated.isNotBlank()) {
                            throw AiStreamingInterruptedException(
                                partialText = accumulated.toString(),
                                provider = AiProvider.GEMINI,
                                modelId = modelId,
                                reason = "HTTP ${e.statusCode}",
                                cause = e
                            )
                        }
                        if (!isFallbackableHttpStatus(e.statusCode)) throw e
                        break
                    } catch (e: java.net.SocketTimeoutException) {
                        lastError = e
                        keyHitOverload = true
                        flushPendingEmit(force = true)
                        onAttemptFailed?.invoke(modelId, 408, "SocketTimeoutException: ${e.localizedMessage ?: "timed out"}")
                        if (emittedAny && accumulated.isNotBlank()) {
                            throw AiStreamingInterruptedException(
                                partialText = accumulated.toString(),
                                provider = AiProvider.GEMINI,
                                modelId = modelId,
                                reason = if (deadlineTriggered.get()) "TotalDurationExceeded" else "StreamTimeout",
                                cause = e
                            )
                        }
                        if (transientRetries < cappedTransientRetries) {
                            val backoffMs = AiRetryPolicy.computeBackoffWithJitterMs(transientRetries)
                            if (backoffMs + 250L < remainingStreamBudgetMs()) {
                                transientRetries++
                                if (backoffMs > 0L) kotlinx.coroutines.delay(backoffMs)
                                continue
                            }
                        }
                        failedInCascade.add(modelId.lowercase())
                        AiFallbackPolicy.markModelTemporarilyOverloaded(modelId)
                        break
                    } catch (e: Exception) {
                        lastError = e
                        flushPendingEmit(force = true)
                        if (deadlineTriggered.get()) {
                            throw AiStreamingInterruptedException(
                                partialText = accumulated.toString(),
                                provider = AiProvider.GEMINI,
                                modelId = modelId,
                                reason = "TotalDurationExceeded",
                                cause = e
                            )
                        }
                        currentCoroutineContext().ensureActive()
                        failedInCascade.add(modelId.lowercase())
                        onAttemptFailed?.invoke(modelId, null, AiSecretRedactor.redact(e.localizedMessage ?: e.javaClass.simpleName))
                        if (emittedAny && accumulated.isNotBlank()) {
                            throw AiStreamingInterruptedException(
                                partialText = accumulated.toString(),
                                provider = AiProvider.GEMINI,
                                modelId = modelId,
                                reason = e.javaClass.simpleName,
                                cause = e
                            )
                        }
                        val isOfflineOrDns = e is java.net.UnknownHostException || e is java.net.ConnectException
                        if (isOfflineOrDns) throw e
                        break
                    } finally {
                        deadlineFuture?.cancel(false)
                        deadlineFuture = null
                        cancelHandle?.dispose()
                        cancelHandle = null
                        disconnectAsync(conn, rawStream)
                        rawStream = null
                        conn = null
                    }
                }
                if (succeeded || keyInvalid) break
            }
            if (succeeded) break
            if (hasNextKey && remainingStreamBudgetMs() > 0L) {
                when {
                    keyInvalid || keyHitQuota -> markKeyTemporarilyCoolingDown(cleanKey, KEY_QUOTA_COOLDOWN_MS)
                    keyHitOverload -> markKeyTemporarilyCoolingDown(cleanKey, KEY_OVERLOAD_COOLDOWN_MS)
                }
                Log.w(REST_TAG, "Streaming candidates exhausted on API key #${keyIndex + 1}; rotating to backup key #${keyIndex + 2}/${orderedKeys.size}...")
            }
        }

        // Only rescue via unary generateContent on transient SSE transport/503 failure with zero partial output
        // and sufficient remaining budget (>= 8s), strictly capped to 1 candidate.
        val rescueBudgetMs = remainingStreamBudgetMs()
        if (!succeeded &&
            !hadAnyPartialOutput &&
            rescueBudgetMs >= 8_000L &&
            shouldAttemptUnaryRescue(lastError, hadPartialOutput = false)
        ) {
            currentCoroutineContext().ensureActive()
            val rescueModels = AiFallbackPolicy.orderByQuotaAvailability(lastResolvedCandidates)
            val unaryRescue = try {
                generateContent(
                    apiKey = apiKey,
                    modelCandidates = rescueModels,
                    inlineParts = inlineParts,
                    textPrompt = textPrompt,
                    responseSchemaKey = null,
                    readTimeoutMs = minOf(boundedStreamReadTimeout.toLong(), rescueBudgetMs).toInt(),
                    maxOutputTokens = maxOutputTokens,
                    thinkingBudget = null,
                    maxCascadeModels = 1,
                    connectTimeoutMs = boundedConnectTimeout,
                    totalBudgetMs = rescueBudgetMs,
                    maxTransientRetries = 0,
                    taskLabel = "$taskLabel:UnaryRescue",
                    onAttemptFailed = onAttemptFailed
                )
            } catch (e: CancellationException) {
                if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                null
            } catch (_: Exception) {
                null
            }
            if (unaryRescue != null && unaryRescue.text.isNotBlank()) {
                emit(unaryRescue.text)
                onCompleted(unaryRescue.modelUsed, unaryRescue.usage)
                succeeded = true
            }
        }

        if (!succeeded) {
            throw lastError ?: IllegalStateException("Gemini API streaming failed.")
        }
    }.flowOn(Dispatchers.IO)

    internal fun buildRequestBodyJson(
        inlineParts: List<RestInlinePart>,
        textPrompt: String,
        useJsonMimeType: Boolean,
        maxOutputTokens: Int = 8192,
        thinkingBudget: Int? = null,
        includeSafetySettings: Boolean = true
    ): JSONObject {
        val parts = JSONArray()
        val validInlineParts = inlineParts.filter { it.bytes.isNotEmpty() && it.mimeType.isNotBlank() }
        if (inlineParts.isNotEmpty() && validInlineParts.isEmpty()) {
            throw IllegalArgumentException("Inline media payload is empty and cannot be sent to Gemini.")
        }
        val totalInlineBytes = validInlineParts.sumOf { it.bytes.size.toLong() }
        if (totalInlineBytes > MAX_TOTAL_INLINE_BYTES) {
            throw GeminiApiHttpException(
                413,
                "HTTP 413: Inline attachment size (${totalInlineBytes / (1024 * 1024)} MB) exceeds safe Gemini REST inline limit (18 MB)."
            )
        }
        validInlineParts.forEach { part ->
            val normalizedMime = part.mimeType.trim().lowercase().let { if (it == "image/jpg") "image/jpeg" else it }
            if (!part.label.isNullOrBlank()) {
                parts.put(JSONObject().put("text", part.label.trim()))
            }
            val b64 = Base64.encodeToString(part.bytes, Base64.NO_WRAP)
            parts.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", normalizedMime)
                        .put("data", b64)
                )
            )
        }
        val cleanPrompt = textPrompt.trim()
        if (cleanPrompt.isNotEmpty() || validInlineParts.isEmpty()) {
            parts.put(JSONObject().put("text", if (cleanPrompt.isNotEmpty()) textPrompt else "Hello."))
        }

        val contentObj = JSONObject()
            .put("role", "user")
            .put("parts", parts)

        val genConfig = JSONObject()
            .put("maxOutputTokens", maxOutputTokens.coerceIn(16, 65_536))
        if (useJsonMimeType) {
            genConfig.put("responseMimeType", "application/json")
        }
        if (thinkingBudget != null) {
            genConfig.put("thinkingConfig", JSONObject().put("thinkingBudget", thinkingBudget.coerceAtLeast(0)))
        }

        return JSONObject()
            .put("contents", JSONArray().put(contentObj))
            .put("generationConfig", genConfig)
            .apply {
                if (includeSafetySettings) {
                    put("safetySettings", com.example.domain.ai.GeminiResponseInspector.buildAcademicSafetySettings())
                }
            }
    }

    internal fun extractTextFromResponse(root: JSONObject): String {
        val candidates = root.optJSONArray("candidates") ?: return ""
        val first = candidates.optJSONObject(0) ?: return ""
        val content = first.optJSONObject("content") ?: return ""
        val parts = content.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            if (part.optBoolean("thought", false)) continue
            val text = part.optString("text", "")
            if (text.isNotEmpty()) sb.append(text)
        }
        return sb.toString()
    }

    internal fun extractFinishReason(root: JSONObject): String {
        val candidates = root.optJSONArray("candidates") ?: return ""
        val first = candidates.optJSONObject(0) ?: return ""
        return first.optString("finishReason", "").trim()
    }

    internal fun extractModelVersion(root: JSONObject): String =
        root.optString("modelVersion", "").removePrefix("models/").trim()

    internal fun parseUsageMetadata(meta: JSONObject?): RestUsage {
        if (meta == null) return RestUsage(usageMetadataAvailable = false)
        val prompt = meta.optInt("promptTokenCount", 0)
        val output = meta.optInt("candidatesTokenCount", 0)
        val thoughts = meta.optInt("thoughtsTokenCount", 0)
        val cached = meta.optInt("cachedContentTokenCount", 0)
        val total = meta.optInt("totalTokenCount", prompt + output + thoughts)
        return RestUsage(
            promptTokens = prompt,
            outputTokens = output,
            totalTokens = total,
            usageMetadataAvailable = true,
            thoughtsTokens = thoughts,
            cachedContentTokens = cached
        )
    }

    private fun parseErrorMessage(body: String, statusCode: Int): String {
        val parsed = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("")
        val safeParsed = AiSecretRedactor.redact(parsed)
        return if (safeParsed.isNotBlank()) "HTTP $statusCode: $safeParsed" else "HTTP $statusCode: Gemini API error"
    }

    private fun readStreamText(stream: java.io.InputStream?): String {
        if (stream == null) return ""
        return BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
    }

    private fun jsonObjSchema(properties: Map<String, JSONObject>, required: List<String> = properties.keys.toList()): JSONObject {
        val propsObj = JSONObject()
        properties.forEach { (k, v) -> propsObj.put(k, v) }
        return JSONObject()
            .put("type", "OBJECT")
            .put("properties", propsObj)
            .put("required", JSONArray(required))
    }

    private fun jsonArrSchema(items: JSONObject): JSONObject =
        JSONObject().put("type", "ARRAY").put("items", items)

    private fun jsonStr(desc: String? = null): JSONObject =
        JSONObject().put("type", "STRING").apply { if (!desc.isNullOrBlank()) put("description", desc) }

    private fun jsonEnum(values: List<String>): JSONObject =
        JSONObject().put("type", "STRING").put("enum", JSONArray(values))

    private fun jsonInt(): JSONObject = JSONObject().put("type", "INTEGER")
    private fun jsonNum(): JSONObject = JSONObject().put("type", "NUMBER")
    private fun jsonBool(): JSONObject = JSONObject().put("type", "BOOLEAN")

    private fun schemaJsonForKey(key: String): JSONObject? = when (key) {
        "kb" -> jsonObjSchema(
            mapOf(
                "overview" to jsonStr(),
                "units" to jsonArrSchema(
                    jsonObjSchema(
                        mapOf(
                            "unitTitle" to jsonStr(),
                            "summary" to jsonStr(),
                            "topics" to jsonArrSchema(jsonStr()),
                            "fileName" to jsonStr(),
                            "pageNumber" to jsonInt()
                        )
                    )
                ),
                "concepts" to jsonArrSchema(
                    jsonObjSchema(
                        mapOf(
                            "term" to jsonStr(),
                            "definition" to jsonStr(),
                            "fileName" to jsonStr(),
                            "pageNumber" to jsonInt()
                        )
                    )
                ),
                "crossFileRelations" to jsonArrSchema(
                    jsonObjSchema(
                        mapOf(
                            "title" to jsonStr(),
                            "explanation" to jsonStr(),
                            "sourceFiles" to jsonArrSchema(jsonStr())
                        )
                    )
                ),
                "conflictsAndDuplicates" to jsonArrSchema(
                    jsonObjSchema(
                        mapOf(
                            "kind" to jsonEnum(listOf("DUPLICATE", "CONFLICT")),
                            "topic" to jsonStr(),
                            "details" to jsonStr(),
                            "references" to jsonStr()
                        )
                    )
                ),
                "glossary" to jsonArrSchema(
                    jsonObjSchema(
                        mapOf(
                            "termArabic" to jsonStr(),
                            "termEnglish" to jsonStr(),
                            "meaning" to jsonStr(),
                            "fileName" to jsonStr(),
                            "pageNumber" to jsonInt()
                        )
                    )
                )
            )
        )
        "explain3d" -> jsonObjSchema(
            mapOf(
                "sceneTitle" to jsonStr(),
                "overview" to jsonStr(),
                "domain" to jsonEnum(listOf("BIOLOGY", "ANATOMY", "CHEMISTRY", "PHYSICS", "ENGINEERING_GEOMETRY", "CONCEPTUAL")),
                "recommendedModality" to jsonEnum(listOf("MODEL_3D", "DIAGRAM_2D", "TEXT_EQUATION")),
                "modalityRationale" to jsonStr(),
                "educationalObjective" to jsonStr(),
                "fidelityLevel" to jsonEnum(listOf("SCIENTIFIC_STRUCTURAL", "SCHEMATIC_APPROXIMATION")),
                "fidelityDisclaimer" to jsonStr(),
                "nodes" to jsonArrSchema(
                    jsonObjSchema(
                        mapOf(
                            "id" to jsonStr(),
                            "label" to jsonStr(),
                            "x" to jsonNum(),
                            "y" to jsonNum(),
                            "z" to jsonNum(),
                            "radius" to jsonNum(),
                            "shape" to jsonEnum(
                                listOf(
                                    "CELL_MEMBRANE", "NUCLEUS", "MITOCHONDRION", "HELIX",
                                    "ORGAN_CHAMBER", "VESSEL_TUBE", "TISSUE_LAYER",
                                    "ATOM_SPHERE", "ORBITAL_LOBE",
                                    "VECTOR_ARROW", "FIELD_LINES", "WAVE_SURFACE", "SPRING_COIL",
                                    "SPHERE", "ELLIPSOID", "CUBOID", "CYLINDER", "CONE", "PYRAMID", "PRISM", "TORUS"
                                )
                            ),
                            "layer" to jsonEnum(listOf("OUTER_SHELL", "INTERNAL", "PATHWAY_FIELD", "ANNOTATION")),
                            "scaleX" to jsonNum(),
                            "scaleY" to jsonNum(),
                            "scaleZ" to jsonNum(),
                            "opacity" to jsonNum(),
                            "internalDetail" to jsonStr(),
                            "motionType" to jsonEnum(listOf("NONE", "PULSE", "ROTATE", "OSCILLATE", "FLOW", "ORBIT")),
                            "colorRole" to jsonEnum(listOf("PRIMARY", "SECONDARY", "ACCENT", "ALERT", "NEUTRAL")),
                            "explanation" to jsonStr(),
                            "fileName" to jsonStr(),
                            "pageNumber" to jsonInt()
                        )
                    )
                ),
                "connections" to jsonArrSchema(
                    jsonObjSchema(
                        mapOf(
                            "fromId" to jsonStr(),
                            "toId" to jsonStr(),
                            "label" to jsonStr(),
                            "animatedFlow" to jsonBool(),
                            "bondOrder" to jsonInt(),
                            "style" to jsonEnum(listOf("FLOW", "CHEMICAL_BOND", "FORCE_VECTOR", "STRUCTURAL"))
                        )
                    )
                ),
                "guidedSteps" to jsonArrSchema(
                    jsonObjSchema(
                        mapOf(
                            "stepTitle" to jsonStr(),
                            "narration" to jsonStr(),
                            "focusNodeId" to jsonStr(),
                            "cameraYaw" to jsonNum(),
                            "cameraPitch" to jsonNum(),
                            "crossSectionTarget" to jsonNum(),
                            "motionDescription" to jsonStr(),
                            "fileName" to jsonStr(),
                            "pageNumber" to jsonInt()
                        )
                    )
                ),
                "fallback2DStrokes" to jsonArrSchema(
                    jsonObjSchema(
                        mapOf(
                            "d" to jsonStr(),
                            "colorRole" to jsonEnum(listOf("CHALK_WHITE", "CHALK_YELLOW", "CHALK_CYAN", "CHALK_GREEN", "CHALK_CORAL")),
                            "strokeWidth" to jsonNum(),
                            "filled" to jsonBool(),
                            "dashed" to jsonBool(),
                            "label" to jsonStr(),
                            "labelX" to jsonNum(),
                            "labelY" to jsonNum()
                        )
                    )
                )
            )
        )
        "qa" -> jsonObjSchema(
            mapOf(
                "items" to jsonArrSchema(
                    jsonObjSchema(
                        mapOf(
                            "question" to jsonStr(),
                            "answer" to jsonStr(),
                            "fileName" to jsonStr(),
                            "pageNumber" to jsonInt()
                        )
                    )
                )
            )
        )
        "quiz" -> jsonObjSchema(
            mapOf(
                "quizTitle" to jsonStr(),
                "questions" to jsonArrSchema(
                    jsonObjSchema(
                        mapOf(
                            "type" to jsonEnum(listOf("MCQ", "TRUE_FALSE", "FILL_BLANK", "SHORT_ANSWER", "MATCHING")),
                            "question" to jsonStr(),
                            "options" to jsonArrSchema(jsonStr()),
                            "correctAnswer" to jsonStr(),
                            "explanation" to jsonStr(),
                            "topicTag" to jsonStr(),
                            "matchingPairs" to jsonArrSchema(
                                jsonObjSchema(
                                    mapOf(
                                        "left" to jsonStr(),
                                        "right" to jsonStr()
                                    )
                                )
                            ),
                            "fileName" to jsonStr(),
                            "pageNumber" to jsonInt()
                        )
                    )
                )
            )
        )
        "flashcards" -> jsonObjSchema(
            mapOf(
                "cards" to jsonArrSchema(
                    jsonObjSchema(
                        mapOf(
                            "front" to jsonStr(),
                            "back" to jsonStr(),
                            "fileName" to jsonStr(),
                            "pageNumber" to jsonInt()
                        )
                    )
                )
            )
        )
        "comparison" -> jsonObjSchema(
            mapOf(
                "title" to jsonStr(),
                "columns" to jsonArrSchema(jsonStr()),
                "rows" to jsonArrSchema(
                    jsonObjSchema(mapOf("cells" to jsonArrSchema(jsonStr())))
                ),
                "takeaway" to jsonStr(),
                "citations" to jsonArrSchema(jsonStr())
            )
        )
        "whiteboard_lesson" -> jsonObjSchema(
            mapOf(
                "lessonTitle" to jsonStr(),
                "professorIntro" to jsonStr(),
                "slides" to jsonArrSchema(
                    jsonObjSchema(
                        mapOf(
                            "slideNumber" to jsonInt(),
                            "title" to jsonStr(),
                            "spokenScript" to jsonStr(),
                            "boardItems" to jsonArrSchema(
                                jsonObjSchema(
                                    mapOf(
                                        "kind" to jsonEnum(listOf("HEADING", "BULLET", "FORMULA", "CALLOUT", "STEP")),
                                        "text" to jsonStr(),
                                        "subtext" to jsonStr(),
                                        "colorRole" to jsonEnum(listOf("CHALK_WHITE", "CHALK_YELLOW", "CHALK_CYAN", "CHALK_GREEN", "CHALK_CORAL"))
                                    )
                                )
                            ),
                            "diagramLinks" to jsonArrSchema(
                                jsonObjSchema(
                                    mapOf(
                                        "fromLabel" to jsonStr(),
                                        "toLabel" to jsonStr(),
                                        "relation" to jsonStr()
                                    )
                                )
                            ),
                            "canvasScene" to canvasSceneJsonSchema(),
                            "checkpointQuestion" to jsonObjSchema(
                                mapOf(
                                    "prompt" to jsonStr(),
                                    "quickOptions" to jsonArrSchema(jsonStr()),
                                    "expectedKeyPoints" to jsonStr(),
                                    "hint" to jsonStr(),
                                    "difficulty" to jsonEnum(listOf("EASY", "MEDIUM", "CHALLENGE"))
                                )
                            ),
                            "fileName" to jsonStr(),
                            "pageNumber" to jsonInt()
                        )
                    )
                ),
                "summaryTakeaway" to jsonStr()
            )
        )
        "whiteboard_feedback" -> jsonObjSchema(
            mapOf(
                "verdict" to jsonEnum(listOf("CORRECT", "PARTIAL", "NEEDS_CORRECTION", "QUESTION_ANSWERED")),
                "spokenReply" to jsonStr(),
                "boardAdditions" to jsonArrSchema(
                    jsonObjSchema(
                        mapOf(
                            "kind" to jsonEnum(listOf("HEADING", "BULLET", "FORMULA", "CALLOUT", "STEP", "PROFESSOR_NOTE")),
                            "text" to jsonStr(),
                            "subtext" to jsonStr(),
                            "colorRole" to jsonEnum(listOf("CHALK_WHITE", "CHALK_YELLOW", "CHALK_CYAN", "CHALK_GREEN", "CHALK_CORAL"))
                        )
                    )
                ),
                "drawingAdditions" to jsonArrSchema(drawingPrimitiveJsonSchema()),
                "followUpQuestion" to jsonStr(),
                "readyToAdvance" to jsonBool(),
                "fileName" to jsonStr(),
                "pageNumber" to jsonInt()
            )
        )
        "homework_solver" -> jsonObjSchema(
            mapOf(
                "recognizedProblem" to jsonStr(),
                "subjectTag" to jsonStr(),
                "conceptSummary" to jsonStr(),
                "keyFormula" to jsonStr(),
                "steps" to jsonArrSchema(
                    jsonObjSchema(
                        mapOf(
                            "stepNumber" to jsonInt(),
                            "title" to jsonStr(),
                            "equation" to jsonStr(),
                            "reasoning" to jsonStr()
                        )
                    )
                ),
                "finalAnswer" to jsonStr(),
                "alternativeMethod" to jsonStr(),
                "diagramScene" to canvasSceneJsonSchema()
            )
        )
        else -> null
    }

    private fun drawingPrimitiveJsonSchema(): JSONObject = jsonObjSchema(
        mapOf(
            "type" to jsonEnum(listOf("AXES", "CURVE", "LINE", "ARROW", "RECT", "CIRCLE", "ELLIPSE", "TRIANGLE", "LABEL")),
            "points" to jsonArrSchema(
                jsonObjSchema(
                    mapOf(
                        "x" to jsonNum(),
                        "y" to jsonNum()
                    )
                )
            ),
            "label" to jsonStr(),
            "colorRole" to jsonEnum(listOf("CHALK_WHITE", "CHALK_YELLOW", "CHALK_CYAN", "CHALK_GREEN", "CHALK_CORAL")),
            "dashed" to jsonBool(),
            "filled" to jsonBool(),
            "strokeWidth" to jsonNum()
        )
    )

    private fun canvasSceneJsonSchema(): JSONObject = jsonObjSchema(
        mapOf(
            "sceneKind" to jsonStr(),
            "caption" to jsonStr(),
            "primitives" to jsonArrSchema(drawingPrimitiveJsonSchema())
        )
    )
}
