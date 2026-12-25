package com.example.data.ai

import android.util.Base64
import com.example.core.AppLogger
import com.example.core.AiFallbackPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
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
        val session = UnaryGenerateSession(
            inlineParts = inlineParts,
            effectivePrompt = appendJsonContractToPrompt(textPrompt, responseSchemaKey),
            responseSchemaKey = responseSchemaKey,
            modelCandidates = modelCandidates,
            primaryRequestedModel = modelCandidates.firstOrNull()?.trim().orEmpty(),
            maxOutputTokens = maxOutputTokens,
            thinkingBudget = thinkingBudget,
            maxCascadeModels = maxCascadeModels,
            boundedConnectTimeout = connectTimeoutMs.coerceIn(1_000, 20_000),
            boundedReadTimeout = readTimeoutMs.coerceIn(150, 90_000),
            cappedTransientRetries = maxTransientRetries.coerceIn(0, 2),
            totalBudgetMs = totalBudgetMs,
            deadlineMs = System.currentTimeMillis() + totalBudgetMs.coerceAtLeast(400L),
            taskLabel = taskLabel,
            onAttemptFailed = onAttemptFailed
        )

        for ((keyIndex, cleanKey) in orderedKeys.withIndex()) {
            currentCoroutineContext().ensureActive()
            if (session.remainingBudgetMs() <= 0L) {
                session.lastError = session.lastError ?: java.net.SocketTimeoutException(
                    "Gemini request exceeded total budget (${totalBudgetMs}ms)."
                )
                break
            }
            val result = tryUnaryWithKey(
                session = session,
                keyIndex = keyIndex,
                cleanKey = cleanKey,
                totalKeys = orderedKeys.size
            )
            if (result != null) return@withContext result
        }
        throw session.lastError ?: IllegalStateException("All Gemini REST model candidates failed.")
    }

    private sealed interface UnaryAttemptOutcome {
        data object ContinueEndpoint : UnaryAttemptOutcome
        data object NextModel : UnaryAttemptOutcome
        data object RotateKey : UnaryAttemptOutcome
        data class Success(val result: RestGenerateResult) : UnaryAttemptOutcome
    }

    private class UnaryGenerateSession(
        val inlineParts: List<RestInlinePart>,
        val effectivePrompt: String,
        val responseSchemaKey: String?,
        val modelCandidates: List<String>,
        val primaryRequestedModel: String,
        val maxOutputTokens: Int,
        val thinkingBudget: Int?,
        val maxCascadeModels: Int,
        val boundedConnectTimeout: Int,
        val boundedReadTimeout: Int,
        val cappedTransientRetries: Int,
        val totalBudgetMs: Long,
        val deadlineMs: Long,
        val taskLabel: String,
        val onAttemptFailed: ((modelId: String, statusCode: Int?, errorMessage: String) -> Unit)?
    ) {
        var lastError: Throwable? = null
        var globalAttemptCounter: Int = 0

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
    }

    private class UnaryModelState(
        val modelId: String,
        val isLastModelOnKey: Boolean,
        val nextFallbackModel: String,
        val endpoints: List<String>,
        useJsonInitial: Boolean,
        maxOutputTokensInitial: Int,
        thinkingBudgetInitial: Int?
    ) {
        var endpointIdx: Int = 0
        var strippedThinkingOn400: Boolean = false
        var strippedJsonOn400: Boolean = false
        var strippedSafetyOn400: Boolean = false
        var retried429Once: Boolean = false
        var retriedThoughtExpansionOnce: Boolean = false
        var transientRetries: Int = 0
        var useJsonMime: Boolean = useJsonInitial
        var includeSafety: Boolean = true
        var activeMaxOutputTokens: Int = maxOutputTokensInitial
        var activeThinkingBudget: Int? = thinkingBudgetInitial
    }

    private suspend fun tryUnaryWithKey(
        session: UnaryGenerateSession,
        keyIndex: Int,
        cleanKey: String,
        totalKeys: Int
    ): RestGenerateResult? {
        val hasNextKey = keyIndex < totalKeys - 1
        val resolvedCandidates = capCascadeCandidates(
            resolveTextModelCandidatesFast(cleanKey, session.modelCandidates),
            session.maxCascadeModels
        )
        val failedInCascade = HashSet<String>()
        var keyHitQuota = false
        var keyHitOverload = false
        var keyInvalid = false

        for ((index, modelId) in resolvedCandidates.withIndex()) {
            currentCoroutineContext().ensureActive()
            if (session.remainingBudgetMs() <= 0L) {
                session.lastError = session.lastError ?: java.net.SocketTimeoutException(
                    "Gemini request exceeded total budget (${session.totalBudgetMs}ms)."
                )
                break
            }
            if (shouldSkipRedundantRoutedAlias(modelId, failedInCascade)) {
                AppLogger.i(REST_TAG, "Skipping redundant compatibility-routed alias $modelId because its target backend already failed in this cascade")
                continue
            }
            val modelState = UnaryModelState(
                modelId = modelId,
                isLastModelOnKey = index == resolvedCandidates.lastIndex,
                nextFallbackModel = resolvedCandidates.getOrNull(index + 1).orEmpty(),
                endpoints = buildModelEndpointUrls(cleanKey, modelId, "generateContent"),
                useJsonInitial = !session.responseSchemaKey.isNullOrBlank(),
                maxOutputTokensInitial = session.maxOutputTokens,
                thinkingBudgetInitial = if (com.example.domain.ai.GeminiThinkingConfigResolver.supportsThinkingBudget(modelId)) {
                    session.thinkingBudget
                } else {
                    null
                }
            )
            var rotateKeyNow = false
            while (modelState.endpointIdx < modelState.endpoints.size) {
                currentCoroutineContext().ensureActive()
                val outcome = executeSingleUnaryEndpoint(
                    session = session,
                    state = modelState,
                    cleanKey = cleanKey,
                    keyIndex = keyIndex,
                    modelIndex = index,
                    totalModels = resolvedCandidates.size,
                    hasNextKey = hasNextKey,
                    failedInCascade = failedInCascade,
                    onQuota = { keyHitQuota = true },
                    onOverload = { keyHitOverload = true },
                    onKeyInvalid = { keyInvalid = true }
                )
                when (outcome) {
                    is UnaryAttemptOutcome.Success -> return outcome.result
                    UnaryAttemptOutcome.ContinueEndpoint -> continue
                    UnaryAttemptOutcome.NextModel -> break
                    UnaryAttemptOutcome.RotateKey -> {
                        rotateKeyNow = true
                        break
                    }
                }
            }
            if (keyInvalid || rotateKeyNow) break
        }

        if (hasNextKey && session.remainingBudgetMs() > 0L) {
            when {
                keyInvalid || keyHitQuota -> markKeyTemporarilyCoolingDown(cleanKey, KEY_QUOTA_COOLDOWN_MS)
                keyHitOverload -> markKeyTemporarilyCoolingDown(cleanKey, KEY_OVERLOAD_COOLDOWN_MS)
            }
            AppLogger.w(REST_TAG, "Exhausted candidates on API key #${keyIndex + 1}; rotating to backup key #${keyIndex + 2}/$totalKeys...")
        }
        return null
    }

    private suspend fun executeSingleUnaryEndpoint(
        session: UnaryGenerateSession,
        state: UnaryModelState,
        cleanKey: String,
        keyIndex: Int,
        modelIndex: Int,
        totalModels: Int,
        hasNextKey: Boolean,
        failedInCascade: MutableSet<String>,
        onQuota: () -> Unit,
        onOverload: () -> Unit,
        onKeyInvalid: () -> Unit
    ): UnaryAttemptOutcome {
        val budgetLeft = session.remainingBudgetMs()
        if (budgetLeft <= 0L) {
            session.lastError = session.lastError ?: java.net.SocketTimeoutException(
                "Gemini request exceeded total budget (${session.totalBudgetMs}ms)."
            )
            return UnaryAttemptOutcome.NextModel
        }
        val endpointUrl = state.endpoints[state.endpointIdx]
        val endpointHost = extractSafeHost(endpointUrl)
        val apiVersion = com.example.domain.ai.GeminiResponseInspector.extractApiVersionFromUrl(endpointUrl)
        val attemptStartMs = System.currentTimeMillis()
        session.globalAttemptCounter++
        val attemptNum = session.globalAttemptCounter
        val effectiveReadTimeout = minOf(session.boundedReadTimeout.toLong(), budgetLeft).toInt().coerceAtLeast(150)
        val effectiveConnectTimeout = minOf(session.boundedConnectTimeout.toLong(), budgetLeft).toInt().coerceAtLeast(150)
        val modelId = state.modelId

        return try {
            val bodyToSend = session.buildBody(
                useJson = state.useJsonMime,
                budget = state.activeThinkingBudget,
                tokensLimit = state.activeMaxOutputTokens,
                includeSafety = state.includeSafety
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
                return handleUnaryHttpErrorStatus(
                    session = session,
                    state = state,
                    endpointUrl = endpointUrl,
                    endpointHost = endpointHost,
                    attemptNum = attemptNum,
                    code = code,
                    body = body,
                    retryAfterHeader = httpRes.retryAfterHeader,
                    elapsedMs = elapsedMs,
                    keyIndex = keyIndex,
                    modelIndex = modelIndex,
                    totalModels = totalModels,
                    hasNextKey = hasNextKey,
                    failedInCascade = failedInCascade,
                    onQuota = onQuota,
                    onOverload = onOverload,
                    onKeyInvalid = onKeyInvalid
                )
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
                retryCount = state.transientRetries + if (state.retriedThoughtExpansionOnce) 1 else 0,
                fallbackModelId = state.nextFallbackModel,
                usage = rawUsage
            )
            val text = if (!session.responseSchemaKey.isNullOrBlank()) {
                extractJsonObject(inspection.visibleText)
            } else {
                inspection.visibleText
            }
            if (text.isBlank()) {
                val diagSummary = inspection.formatDiagnosticSummary()
                AppLogger.w(REST_TAG, diagSummary)
                session.onAttemptFailed?.invoke(modelId, code, diagSummary)
                AiDiagnosticTraceLog.record(
                    AiRequestTraceEntry(
                        taskLabel = session.taskLabel,
                        provider = "GEMINI",
                        modelId = modelId,
                        endpointHost = endpointHost,
                        attempt = attemptNum,
                        httpStatus = code,
                        durationMs = elapsedMs,
                        outcome = inspection.cause.name,
                        finishReason = inspection.finishReason.ifBlank { inspection.promptBlockReason },
                        detail = diagSummary
                    )
                )
                session.lastError = com.example.domain.ai.GeminiEmptyResponseException(inspection)

                if (inspection.shouldRetrySameModelWithAdjustedBudget &&
                    !state.retriedThoughtExpansionOnce &&
                    session.remainingBudgetMs() >= 4_000L
                ) {
                    state.retriedThoughtExpansionOnce = true
                    state.activeMaxOutputTokens = (state.activeMaxOutputTokens * 2).coerceIn(4096, 16_384)
                    if (com.example.domain.ai.GeminiThinkingConfigResolver.supportsThinkingBudget(modelId) &&
                        com.example.domain.ai.GeminiThinkingConfigResolver.supportsZeroThinkingBudget(modelId)
                    ) {
                        state.activeThinkingBudget = 0
                    }
                    AppLogger.w(REST_TAG, "Model $modelId hit ${inspection.cause.name}; retrying once with maxOutputTokens=${state.activeMaxOutputTokens}")
                    return UnaryAttemptOutcome.ContinueEndpoint
                }

                if (inspection.isTransientSameModelRetryable && state.transientRetries < session.cappedTransientRetries) {
                    val backoffMs = AiRetryPolicy.computeBackoffWithJitterMs(state.transientRetries)
                    if (backoffMs + 400L < session.remainingBudgetMs()) {
                        state.transientRetries++
                        if (backoffMs > 0L) kotlinx.coroutines.delay(backoffMs)
                        return UnaryAttemptOutcome.ContinueEndpoint
                    }
                }

                failedInCascade.add(modelId.lowercase())
                return UnaryAttemptOutcome.NextModel
            }

            AiFallbackPolicy.markModelHealthy(modelId)
            val finishReason = inspection.finishReason.ifBlank { extractFinishReason(root) }
            val reportedModelVersion = extractModelVersion(root)
            val execResolution = AiFallbackPolicy.resolveExecutionMetadata(
                requestedModelId = session.primaryRequestedModel.ifBlank { modelId },
                attemptedModelId = modelId,
                reportedModelVersion = reportedModelVersion
            )
            val usage = parseUsageMetadata(root.optJSONObject("usageMetadata")).copy(
                finishReason = finishReason,
                requestedModelId = execResolution.requestedModelId,
                actualModelVersion = execResolution.actualModelId,
                wasFallback = execResolution.wasFallback,
                wasRouted = execResolution.wasRouted,
                routingNote = execResolution.routingNote
            )
            AiDiagnosticTraceLog.record(
                AiRequestTraceEntry(
                    taskLabel = session.taskLabel,
                    provider = "GEMINI",
                    modelId = execResolution.actualModelId,
                    endpointHost = endpointHost,
                    attempt = attemptNum,
                    httpStatus = code,
                    durationMs = elapsedMs,
                    outcome = "SUCCESS",
                    finishReason = finishReason
                )
            )
            UnaryAttemptOutcome.Success(
                RestGenerateResult(
                    text = text,
                    modelUsed = execResolution.actualModelId,
                    usage = usage,
                    requestedModelId = execResolution.requestedModelId,
                    wasFallback = execResolution.wasFallback,
                    wasRouted = execResolution.wasRouted,
                    routingNote = execResolution.routingNote
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: GeminiApiHttpException) {
            session.lastError = e
            if (!isFallbackableHttpStatus(e.statusCode)) throw e
            UnaryAttemptOutcome.NextModel
        } catch (e: AiInvalidJsonResponseException) {
            session.lastError = e
            session.onAttemptFailed?.invoke(modelId, null, AiSecretRedactor.redact(e.message))
            throw e
        } catch (e: java.net.SocketTimeoutException) {
            session.lastError = e
            onOverload()
            session.onAttemptFailed?.invoke(modelId, 408, "SocketTimeoutException: ${e.localizedMessage ?: "timed out"}")
            AiDiagnosticTraceLog.record(
                AiRequestTraceEntry(
                    taskLabel = session.taskLabel,
                    provider = "GEMINI",
                    modelId = modelId,
                    endpointHost = endpointHost,
                    attempt = attemptNum,
                    httpStatus = 408,
                    durationMs = (System.currentTimeMillis() - attemptStartMs).coerceAtLeast(1L),
                    outcome = "TIMEOUT",
                    detail = e.localizedMessage ?: "SocketTimeoutException"
                )
            )
            if (state.transientRetries < session.cappedTransientRetries) {
                val backoffMs = AiRetryPolicy.computeBackoffWithJitterMs(state.transientRetries)
                if (backoffMs + 250L < session.remainingBudgetMs()) {
                    state.transientRetries++
                    if (backoffMs > 0L) kotlinx.coroutines.delay(backoffMs)
                    return UnaryAttemptOutcome.ContinueEndpoint
                }
            }
            failedInCascade.add(modelId.lowercase())
            AiFallbackPolicy.markModelTemporarilyOverloaded(modelId)
            UnaryAttemptOutcome.NextModel
        } catch (e: Exception) {
            session.lastError = e
            failedInCascade.add(modelId.lowercase())
            val redacted = AiSecretRedactor.redact(e.localizedMessage ?: e.javaClass.simpleName)
            session.onAttemptFailed?.invoke(modelId, null, redacted)
            AiDiagnosticTraceLog.record(
                AiRequestTraceEntry(
                    taskLabel = session.taskLabel,
                    provider = "GEMINI",
                    modelId = modelId,
                    endpointHost = endpointHost,
                    attempt = attemptNum,
                    httpStatus = null,
                    durationMs = (System.currentTimeMillis() - attemptStartMs).coerceAtLeast(1L),
                    outcome = "IO_ERROR",
                    detail = redacted
                )
            )
            val isOfflineOrDns = e is java.net.UnknownHostException || e is java.net.ConnectException
            if (isOfflineOrDns) throw e
            UnaryAttemptOutcome.NextModel
        }
    }

    private suspend fun handleUnaryHttpErrorStatus(
        session: UnaryGenerateSession,
        state: UnaryModelState,
        endpointUrl: String,
        endpointHost: String,
        attemptNum: Int,
        code: Int,
        body: String,
        retryAfterHeader: String?,
        elapsedMs: Long,
        keyIndex: Int,
        modelIndex: Int,
        totalModels: Int,
        hasNextKey: Boolean,
        failedInCascade: MutableSet<String>,
        onQuota: () -> Unit,
        onOverload: () -> Unit,
        onKeyInvalid: () -> Unit
    ): UnaryAttemptOutcome {
        val modelId = state.modelId
        val errMsg = parseErrorMessage(body, code)
        val httpEx = GeminiApiHttpException(code, errMsg)
        session.lastError = httpEx
        session.onAttemptFailed?.invoke(modelId, code, errMsg)
        AiDiagnosticTraceLog.record(
            AiRequestTraceEntry(
                taskLabel = session.taskLabel,
                provider = "GEMINI",
                modelId = modelId,
                endpointHost = endpointHost,
                attempt = attemptNum,
                httpStatus = code,
                durationMs = elapsedMs,
                outcome = "HTTP_ERROR",
                detail = errMsg
            )
        )

        val nextUrl = state.endpoints.getOrNull(state.endpointIdx + 1)
        val shouldTryNextEndpoint = nextUrl != null && (
            ((code == 404 || (code == 400 && state.activeThinkingBudget == null)) && isVertexUrl(endpointUrl) && isVertexUrl(nextUrl)) ||
                ((code == 400 || code == 401 || code == 403) && !isVertexUrl(endpointUrl) && isVertexUrl(nextUrl))
            )
        if (shouldTryNextEndpoint) {
            state.endpointIdx++
            state.strippedThinkingOn400 = false
            state.strippedJsonOn400 = false
            state.transientRetries = 0
            return UnaryAttemptOutcome.ContinueEndpoint
        }

        if (code == 400) {
            if (!state.strippedThinkingOn400 &&
                state.activeThinkingBudget != null &&
                com.example.domain.ai.GeminiThinkingConfigResolver.isThinkingConfigRejection(errMsg)
            ) {
                AppLogger.w(REST_TAG, "Model $modelId rejected thinkingConfig (HTTP 400); retrying once without thinkingConfig")
                com.example.domain.ai.GeminiThinkingConfigResolver.markModelRejectedThinkingBudget(modelId)
                state.activeThinkingBudget = null
                state.strippedThinkingOn400 = true
                return UnaryAttemptOutcome.ContinueEndpoint
            }
            if (!state.strippedJsonOn400 &&
                state.useJsonMime &&
                com.example.domain.ai.GeminiThinkingConfigResolver.isJsonMimeOrSchemaRejection(errMsg)
            ) {
                AppLogger.w(REST_TAG, "Model $modelId rejected responseMimeType (HTTP 400); retrying once with plain JSON prompt")
                state.useJsonMime = false
                state.strippedJsonOn400 = true
                return UnaryAttemptOutcome.ContinueEndpoint
            }
            if (!state.strippedSafetyOn400 &&
                state.includeSafety &&
                com.example.domain.ai.GeminiResponseInspector.isSafetySettingsRejection(errMsg)
            ) {
                AppLogger.w(REST_TAG, "Model $modelId rejected safetySettings (HTTP 400); retrying once without safetySettings")
                state.includeSafety = false
                state.strippedSafetyOn400 = true
                return UnaryAttemptOutcome.ContinueEndpoint
            }
            throw httpEx
        }

        if (code == 413) throw httpEx

        if (isInvalidApiKeyError(code, errMsg)) {
            onKeyInvalid()
            if (hasNextKey) {
                AppLogger.w(REST_TAG, "API key #${keyIndex + 1} rejected (HTTP $code); rotating to backup key...")
                return UnaryAttemptOutcome.RotateKey
            }
            throw httpEx
        }

        if (code == 429) {
            onQuota()
            val retryAfterWaitMs = AiRetryPolicy.computeBoundedRetryAfterWaitMs(
                headerValue = retryAfterHeader,
                maxWaitMs = 3_000L
            )
            if (!state.retried429Once &&
                state.isLastModelOnKey &&
                !hasNextKey &&
                retryAfterWaitMs != null &&
                retryAfterWaitMs + 500L < session.remainingBudgetMs()
            ) {
                state.retried429Once = true
                if (retryAfterWaitMs > 0L) kotlinx.coroutines.delay(retryAfterWaitMs)
                return UnaryAttemptOutcome.ContinueEndpoint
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
            AppLogger.w(REST_TAG, "Model $modelId hit HTTP 429 on key #${keyIndex + 1}; cascading (${modelIndex + 1}/$totalModels)...")
            return UnaryAttemptOutcome.NextModel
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
            AppLogger.w(REST_TAG, "Model $modelId unavailable (HTTP 404); cascading (${modelIndex + 1}/$totalModels)...")
            return UnaryAttemptOutcome.NextModel
        }

        if (isTransientOverloadStatus(code)) {
            onOverload()
            if (state.transientRetries < session.cappedTransientRetries) {
                val backoffMs = AiRetryPolicy.computeBackoffWithJitterMs(state.transientRetries)
                if (backoffMs + 250L < session.remainingBudgetMs()) {
                    AppLogger.w(REST_TAG, "Model $modelId transient HTTP $code; backoff ${backoffMs}ms (retry ${state.transientRetries + 1}/${session.cappedTransientRetries})")
                    if (state.activeThinkingBudget != null &&
                        com.example.domain.ai.GeminiThinkingConfigResolver.supportsZeroThinkingBudget(modelId)
                    ) {
                        state.activeThinkingBudget = 0
                    }
                    state.transientRetries++
                    if (backoffMs > 0L) kotlinx.coroutines.delay(backoffMs)
                    return UnaryAttemptOutcome.ContinueEndpoint
                }
            }
            failedInCascade.add(modelId.lowercase())
            AiFallbackPolicy.markModelTemporarilyOverloaded(modelId)
            AppLogger.w(REST_TAG, "Model $modelId overloaded (HTTP $code); failing over (${modelIndex + 1}/$totalModels)...")
            return UnaryAttemptOutcome.NextModel
        }

        if (isFallbackableHttpStatus(code)) {
            failedInCascade.add(modelId.lowercase())
            return UnaryAttemptOutcome.NextModel
        }
        throw httpEx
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
                        AppLogger.w(REST_TAG, "Binary modality $modelId (ep=$endpointIdx, variant=$variantIndex) returned HTTP $code: $errMsg")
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
                        AppLogger.w(REST_TAG, msg)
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
                    AppLogger.w(REST_TAG, noPartMsg)
                    lastFailure = RestBinaryOutcome.Failure(reason = noPartMsg, httpStatusCode = code, modelAttempted = modelId)
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val msg = "${e.javaClass.simpleName}: ${e.localizedMessage ?: "network/IO error"}"
                    AppLogger.e(REST_TAG, "Binary modality $modelId error: $msg", e)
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

    private enum class EndpointLoopOutcome {
        CONTINUE_ENDPOINT,
        BREAK_MODEL,
        SUCCEEDED
    }

    private class RestStreamSession(
        val inlineParts: List<RestInlinePart>,
        val textPrompt: String,
        val maxOutputTokens: Int,
        val primaryRequestedModel: String,
        val boundedConnectTimeout: Int,
        val boundedStreamReadTimeout: Int,
        val cappedTransientRetries: Int,
        val totalBudgetMs: Long,
        val streamDeadlineMs: Long,
        val taskLabel: String,
        val onAttemptFailed: ((modelId: String, statusCode: Int?, errorMessage: String) -> Unit)?,
        val onCompleted: (modelUsed: String, usage: RestUsage) -> Unit,
        initialCandidates: List<String>
    ) {
        var lastError: Throwable? = null
        var succeeded: Boolean = false
        var hadAnyPartialOutput: Boolean = false
        var lastResolvedCandidates: List<String> = initialCandidates
        var globalAttemptCounter: Int = 0

        fun remainingStreamBudgetMs(): Long =
            (streamDeadlineMs - System.currentTimeMillis()).coerceAtLeast(0L)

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
    }

    private class RestModelLoopState(
        var activeBudget: Int?,
        var activeStreamMaxOutputTokens: Int
    ) {
        var includeSafety: Boolean = true
        var epIdx: Int = 0
        var strippedThinkingOn400: Boolean = false
        var strippedSafetyOn400: Boolean = false
        var retriedThoughtExpansionOnce: Boolean = false
        var retried429Once: Boolean = false
        var transientRetries: Int = 0
    }

    private class SseAttemptState {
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

        suspend fun flushPendingEmit(collector: FlowCollector<String>, force: Boolean) {
            val currentLen = accumulated.length
            if (currentLen <= lastEmittedLen) return
            val now = System.currentTimeMillis()
            if (force || lastEmittedLen == 0 || (currentLen - lastEmittedLen) >= 16 || (now - lastEmitMs) >= 32L) {
                lastEmittedLen = currentLen
                lastEmitMs = now
                collector.emit(accumulated.toString())
            }
        }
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
        val session = RestStreamSession(
            inlineParts = inlineParts,
            textPrompt = textPrompt,
            maxOutputTokens = maxOutputTokens,
            primaryRequestedModel = modelCandidates.firstOrNull()?.trim().orEmpty(),
            boundedConnectTimeout = connectTimeoutMs.coerceIn(1_000, 20_000),
            boundedStreamReadTimeout = readTimeoutMs.coerceIn(150, 90_000),
            cappedTransientRetries = maxTransientRetries.coerceIn(0, 2),
            totalBudgetMs = totalBudgetMs,
            streamDeadlineMs = startedMs + totalBudgetMs.coerceAtLeast(300L),
            taskLabel = taskLabel,
            onAttemptFailed = onAttemptFailed,
            onCompleted = onCompleted,
            initialCandidates = modelCandidates
        )

        for ((keyIndex, cleanKey) in orderedKeys.withIndex()) {
            currentCoroutineContext().ensureActive()
            if (session.remainingStreamBudgetMs() <= 0L) {
                session.lastError = session.lastError ?: java.net.SocketTimeoutException("Gemini streaming exceeded total budget (${totalBudgetMs}ms).")
                break
            }
            val hasNextKey = keyIndex < orderedKeys.lastIndex
            tryStreamWithKey(
                session = session,
                cleanKey = cleanKey,
                keyIndex = keyIndex,
                totalKeys = orderedKeys.size,
                hasNextKey = hasNextKey,
                modelCandidates = modelCandidates,
                thinkingBudget = thinkingBudget,
                maxCascadeModels = maxCascadeModels
            )
            if (session.succeeded) break
        }

        val rescueBudgetMs = session.remainingStreamBudgetMs()
        if (!session.succeeded &&
            !session.hadAnyPartialOutput &&
            rescueBudgetMs >= 8_000L &&
            shouldAttemptUnaryRescue(session.lastError, hadPartialOutput = false)
        ) {
            currentCoroutineContext().ensureActive()
            val rescueModels = AiFallbackPolicy.orderByQuotaAvailability(session.lastResolvedCandidates)
            val unaryRescue = try {
                generateContent(
                    apiKey = apiKey,
                    modelCandidates = rescueModels,
                    inlineParts = inlineParts,
                    textPrompt = textPrompt,
                    responseSchemaKey = null,
                    readTimeoutMs = minOf(session.boundedStreamReadTimeout.toLong(), rescueBudgetMs).toInt(),
                    maxOutputTokens = maxOutputTokens,
                    thinkingBudget = null,
                    maxCascadeModels = 1,
                    connectTimeoutMs = session.boundedConnectTimeout,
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
                session.succeeded = true
            }
        }

        if (!session.succeeded) {
            throw session.lastError ?: IllegalStateException("Gemini API streaming failed.")
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun FlowCollector<String>.tryStreamWithKey(
        session: RestStreamSession,
        cleanKey: String,
        keyIndex: Int,
        totalKeys: Int,
        hasNextKey: Boolean,
        modelCandidates: List<String>,
        thinkingBudget: Int?,
        maxCascadeModels: Int
    ) {
        val resolvedCandidates = capCascadeCandidates(
            resolveTextModelCandidatesFast(cleanKey, modelCandidates),
            maxCascadeModels
        )
        session.lastResolvedCandidates = resolvedCandidates
        val failedInCascade = HashSet<String>()
        var keyHitQuota = false
        var keyHitOverload = false
        var keyInvalid = false

        for ((modelIdx, modelId) in resolvedCandidates.withIndex()) {
            currentCoroutineContext().ensureActive()
            if (session.remainingStreamBudgetMs() <= 0L) {
                session.lastError = session.lastError ?: java.net.SocketTimeoutException("Gemini streaming exceeded total budget (${session.totalBudgetMs}ms).")
                break
            }
            if (shouldSkipRedundantRoutedAlias(modelId, failedInCascade)) {
                AppLogger.i(REST_TAG, "Skipping redundant compatibility-routed streaming alias $modelId because its target backend already failed in this cascade")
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
            val modelState = RestModelLoopState(
                activeBudget = if (com.example.domain.ai.GeminiThinkingConfigResolver.supportsThinkingBudget(modelId)) {
                    thinkingBudget
                } else {
                    null
                },
                activeStreamMaxOutputTokens = session.maxOutputTokens
            )

            while (modelState.epIdx < streamEndpoints.size) {
                currentCoroutineContext().ensureActive()
                val budgetLeft = session.remainingStreamBudgetMs()
                if (budgetLeft <= 0L) {
                    session.lastError = session.lastError ?: java.net.SocketTimeoutException("Gemini streaming exceeded total budget (${session.totalBudgetMs}ms).")
                    break
                }
                val endpointUrl = streamEndpoints[modelState.epIdx]
                val nextUrl = streamEndpoints.getOrNull(modelState.epIdx + 1)
                val outcome = executeSingleStreamEndpoint(
                    session = session,
                    modelState = modelState,
                    cleanKey = cleanKey,
                    keyIndex = keyIndex,
                    hasNextKey = hasNextKey,
                    modelId = modelId,
                    isLastModelOnKey = isLastModelOnKey,
                    nextStreamFallbackModel = nextStreamFallbackModel,
                    endpointUrl = endpointUrl,
                    nextUrl = nextUrl,
                    budgetLeft = budgetLeft,
                    failedInCascade = failedInCascade,
                    onKeyQuota = { keyHitQuota = true },
                    onKeyOverload = { keyHitOverload = true },
                    onKeyInvalid = { keyInvalid = true }
                )
                if (outcome == EndpointLoopOutcome.SUCCEEDED) {
                    session.succeeded = true
                    break
                }
                if (outcome == EndpointLoopOutcome.BREAK_MODEL) break
            }
            if (session.succeeded || keyInvalid) break
        }

        if (!session.succeeded && hasNextKey && session.remainingStreamBudgetMs() > 0L) {
            when {
                keyInvalid || keyHitQuota -> markKeyTemporarilyCoolingDown(cleanKey, KEY_QUOTA_COOLDOWN_MS)
                keyHitOverload -> markKeyTemporarilyCoolingDown(cleanKey, KEY_OVERLOAD_COOLDOWN_MS)
            }
            AppLogger.w(REST_TAG, "Streaming candidates exhausted on API key #${keyIndex + 1}; rotating to backup key #${keyIndex + 2}/$totalKeys...")
        }
    }

    private suspend fun FlowCollector<String>.executeSingleStreamEndpoint(
        session: RestStreamSession,
        modelState: RestModelLoopState,
        cleanKey: String,
        keyIndex: Int,
        hasNextKey: Boolean,
        modelId: String,
        isLastModelOnKey: Boolean,
        nextStreamFallbackModel: String,
        endpointUrl: String,
        nextUrl: String?,
        budgetLeft: Long,
        failedInCascade: MutableSet<String>,
        onKeyQuota: () -> Unit,
        onKeyOverload: () -> Unit,
        onKeyInvalid: () -> Unit
    ): EndpointLoopOutcome {
        val endpointHost = extractSafeHost(endpointUrl)
        val streamApiVersion = com.example.domain.ai.GeminiResponseInspector.extractApiVersionFromUrl(endpointUrl)
        val attemptStartMs = System.currentTimeMillis()
        session.globalAttemptCounter++

        var conn: HttpURLConnection? = null
        var rawStream: InputStream? = null
        var cancelHandle: kotlinx.coroutines.DisposableHandle? = null
        var deadlineFuture: ScheduledFuture<*>? = null
        val deadlineTriggered = java.util.concurrent.atomic.AtomicBoolean(false)
        val sseState = SseAttemptState()

        try {
            val effectiveReadTimeout = minOf(session.boundedStreamReadTimeout.toLong(), budgetLeft).toInt().coerceAtLeast(150)
            val effectiveConnectTimeout = minOf(session.boundedConnectTimeout.toLong(), budgetLeft).toInt().coerceAtLeast(150)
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
                session.buildStreamBody(
                    budget = modelState.activeBudget,
                    tokensLimit = modelState.activeStreamMaxOutputTokens,
                    includeSafety = modelState.includeSafety
                )
            )
            if (code !in 200..299) {
                return handleStreamHttpErrorStatus(
                    session = session,
                    modelState = modelState,
                    opened = opened,
                    code = code,
                    retryAfterHeader = retryAfterHeader,
                    keyIndex = keyIndex,
                    hasNextKey = hasNextKey,
                    modelId = modelId,
                    isLastModelOnKey = isLastModelOnKey,
                    endpointUrl = endpointUrl,
                    nextUrl = nextUrl,
                    endpointHost = endpointHost,
                    attemptStartMs = attemptStartMs,
                    failedInCascade = failedInCascade,
                    onKeyQuota = onKeyQuota,
                    onKeyOverload = onKeyOverload,
                    onKeyInvalid = onKeyInvalid
                )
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
            val remainingForRead = session.remainingStreamBudgetMs()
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
                    deadlineMs = session.streamDeadlineMs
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
                        sseState.latestPromptBlockReason = chunkPromptBlock
                    }
                    sseState.blockedSafetyCategories.addAll(
                        com.example.domain.ai.GeminiResponseInspector.extractBlockedSafetyCategories(chunkObj)
                    )
                    val chunkInspection = com.example.domain.ai.GeminiResponseInspector.inspectUnaryResponse(
                        root = chunkObj,
                        modelId = modelId,
                        apiVersion = streamApiVersion,
                        httpStatus = code
                    )
                    if (chunkInspection.candidateCount > sseState.maxCandidateCount) {
                        sseState.maxCandidateCount = chunkInspection.candidateCount
                    }
                    sseState.totalThoughtPartCount += chunkInspection.thoughtPartCount
                    sseState.totalNonTextPartCount += chunkInspection.nonTextPartCount
                    if (chunkInspection.hasContentObject) {
                        sseState.sawAnyContentObject = true
                    }
                    chunkObj.optJSONObject("usageMetadata")?.let {
                        sseState.latestUsage = parseUsageMetadata(it)
                    }
                    val chunkVersion = extractModelVersion(chunkObj)
                    if (chunkVersion.isNotEmpty()) {
                        sseState.latestModelVersion = chunkVersion
                    }
                    val chunkFinish = chunkInspection.finishReason.ifBlank { extractFinishReason(chunkObj) }
                    if (chunkFinish.isNotEmpty()) {
                        sseState.latestFinishReason = chunkFinish
                    }
                    val piece = chunkInspection.visibleText
                    if (piece.isNotEmpty()) {
                        sseState.emittedAny = true
                        session.hadAnyPartialOutput = true
                        sseState.accumulated.append(piece)
                        sseState.flushPendingEmit(this, force = false)
                    }
                }
            } catch (abort: EmbeddedSseErrorAbort) {
                streamEmbeddedError = abort.httpError
                SseStreamReadSummary(sawDone = false, eventCount = 0, hadTruncatedJsonAtEof = false)
            }

            sseState.flushPendingEmit(this, force = true)

            if (streamEmbeddedError != null) {
                val embedded = streamEmbeddedError!!
                if (sseState.emittedAny && sseState.accumulated.isNotBlank()) {
                    throw AiStreamingInterruptedException(
                        partialText = sseState.accumulated.toString(),
                        provider = AiProvider.GEMINI,
                        modelId = modelId,
                        reason = "SseError:HTTP_${embedded.statusCode}",
                        cause = embedded
                    )
                }
                session.lastError = embedded
                session.onAttemptFailed?.invoke(modelId, embedded.statusCode, embedded.message)
                if (isTransientOverloadStatus(embedded.statusCode) && modelState.transientRetries < session.cappedTransientRetries) {
                    val backoffMs = AiRetryPolicy.computeBackoffWithJitterMs(modelState.transientRetries)
                    if (backoffMs + 250L < session.remainingStreamBudgetMs()) {
                        modelState.transientRetries++
                        if (backoffMs > 0L) kotlinx.coroutines.delay(backoffMs)
                        return EndpointLoopOutcome.CONTINUE_ENDPOINT
                    }
                }
                if (!isFallbackableHttpStatus(embedded.statusCode)) throw embedded
                return EndpointLoopOutcome.BREAK_MODEL
            }

            if (readSummary.hitDeadline || deadlineTriggered.get()) {
                throw AiStreamingInterruptedException(
                    partialText = sseState.accumulated.toString(),
                    provider = AiProvider.GEMINI,
                    modelId = modelId,
                    reason = "TotalDurationExceeded"
                )
            }

            if (readSummary.hadTruncatedJsonAtEof) {
                throw AiStreamingInterruptedException(
                    partialText = sseState.accumulated.toString(),
                    provider = AiProvider.GEMINI,
                    modelId = modelId,
                    reason = "TruncatedJsonAtEOF"
                )
            }

            if (sseState.accumulated.isNotBlank()) {
                if (sseState.latestFinishReason.isBlank() && !readSummary.sawDone) {
                    throw AiStreamingInterruptedException(
                        partialText = sseState.accumulated.toString(),
                        provider = AiProvider.GEMINI,
                        modelId = modelId,
                        reason = "UnexpectedEOF"
                    )
                }
                val upperFinish = sseState.latestFinishReason.uppercase()
                val isBlocked = upperFinish.contains("SAFETY") ||
                    upperFinish.contains("RECITATION") ||
                    upperFinish.contains("PROHIBITED") ||
                    upperFinish.contains("BLOCKLIST")
                if (!isBlocked && !AiCompletenessValidator.isStreamOutputIncomplete(sseState.accumulated.toString(), sseState.latestFinishReason)) {
                    AiFallbackPolicy.markModelHealthy(modelId)
                }
                val execResolution = AiFallbackPolicy.resolveExecutionMetadata(
                    requestedModelId = session.primaryRequestedModel.ifBlank { modelId },
                    attemptedModelId = modelId,
                    reportedModelVersion = sseState.latestModelVersion
                )
                AiDiagnosticTraceLog.record(
                    AiRequestTraceEntry(
                        taskLabel = session.taskLabel,
                        provider = "GEMINI",
                        modelId = execResolution.actualModelId,
                        endpointHost = endpointHost,
                        attempt = session.globalAttemptCounter,
                        httpStatus = code,
                        durationMs = (System.currentTimeMillis() - attemptStartMs).coerceAtLeast(1L),
                        outcome = "STREAM_SUCCESS",
                        finishReason = sseState.latestFinishReason
                    )
                )
                session.onCompleted(
                    execResolution.actualModelId,
                    sseState.latestUsage.copy(
                        finishReason = sseState.latestFinishReason,
                        requestedModelId = execResolution.requestedModelId,
                        actualModelVersion = execResolution.actualModelId,
                        wasFallback = execResolution.wasFallback,
                        wasRouted = execResolution.wasRouted,
                        routingNote = execResolution.routingNote
                    )
                )
                return EndpointLoopOutcome.SUCCEEDED
            }

            val streamInspection = com.example.domain.ai.GeminiResponseInspector.inspectEmptyStreamCompletion(
                modelId = modelId,
                apiVersion = streamApiVersion,
                httpStatus = code,
                maxCandidateCount = sseState.maxCandidateCount,
                finishReason = sseState.latestFinishReason,
                promptBlockReason = sseState.latestPromptBlockReason,
                blockedSafetyCategories = sseState.blockedSafetyCategories.toList(),
                thoughtPartCount = sseState.totalThoughtPartCount,
                nonTextPartCount = sseState.totalNonTextPartCount,
                hasContentObject = sseState.sawAnyContentObject,
                streamEventCount = readSummary.eventCount,
                wasInterrupted = readSummary.hitDeadline || readSummary.hadTruncatedJsonAtEof || deadlineTriggered.get(),
                retryCount = modelState.transientRetries + if (modelState.retriedThoughtExpansionOnce) 1 else 0,
                fallbackModelId = nextStreamFallbackModel,
                usage = sseState.latestUsage.takeIf { it.usageMetadataAvailable }
            )
            val diagSummary = streamInspection.formatDiagnosticSummary()
            AppLogger.w(REST_TAG, diagSummary)
            session.onAttemptFailed?.invoke(modelId, code, diagSummary)
            AiDiagnosticTraceLog.record(
                AiRequestTraceEntry(
                    taskLabel = session.taskLabel,
                    provider = "GEMINI",
                    modelId = modelId,
                    endpointHost = endpointHost,
                    attempt = session.globalAttemptCounter,
                    httpStatus = code,
                    durationMs = (System.currentTimeMillis() - attemptStartMs).coerceAtLeast(1L),
                    outcome = streamInspection.cause.name,
                    finishReason = streamInspection.finishReason.ifBlank { streamInspection.promptBlockReason },
                    detail = diagSummary
                )
            )
            session.lastError = com.example.domain.ai.GeminiEmptyResponseException(streamInspection)

            if (streamInspection.shouldRetrySameModelWithAdjustedBudget &&
                !modelState.retriedThoughtExpansionOnce &&
                session.remainingStreamBudgetMs() >= 4_000L
            ) {
                modelState.retriedThoughtExpansionOnce = true
                modelState.activeStreamMaxOutputTokens = (modelState.activeStreamMaxOutputTokens * 2).coerceIn(4096, 16_384)
                if (com.example.domain.ai.GeminiThinkingConfigResolver.supportsThinkingBudget(modelId) &&
                    com.example.domain.ai.GeminiThinkingConfigResolver.supportsZeroThinkingBudget(modelId)
                ) {
                    modelState.activeBudget = 0
                }
                return EndpointLoopOutcome.CONTINUE_ENDPOINT
            }

            if (streamInspection.isTransientSameModelRetryable && modelState.transientRetries < session.cappedTransientRetries) {
                val backoffMs = AiRetryPolicy.computeBackoffWithJitterMs(modelState.transientRetries)
                if (backoffMs + 400L < session.remainingStreamBudgetMs()) {
                    modelState.transientRetries++
                    if (backoffMs > 0L) kotlinx.coroutines.delay(backoffMs)
                    return EndpointLoopOutcome.CONTINUE_ENDPOINT
                }
            }
            failedInCascade.add(modelId.lowercase())
            return EndpointLoopOutcome.BREAK_MODEL
        } catch (e: CancellationException) {
            throw e
        } catch (e: AiStreamingInterruptedException) {
            throw e
        } catch (e: GeminiApiHttpException) {
            session.lastError = e
            sseState.flushPendingEmit(this, force = true)
            if (sseState.emittedAny && sseState.accumulated.isNotBlank()) {
                throw AiStreamingInterruptedException(
                    partialText = sseState.accumulated.toString(),
                    provider = AiProvider.GEMINI,
                    modelId = modelId,
                    reason = "HTTP ${e.statusCode}",
                    cause = e
                )
            }
            if (!isFallbackableHttpStatus(e.statusCode)) throw e
            return EndpointLoopOutcome.BREAK_MODEL
        } catch (e: java.net.SocketTimeoutException) {
            session.lastError = e
            onKeyOverload()
            sseState.flushPendingEmit(this, force = true)
            session.onAttemptFailed?.invoke(modelId, 408, "SocketTimeoutException: ${e.localizedMessage ?: "timed out"}")
            if (sseState.emittedAny && sseState.accumulated.isNotBlank()) {
                throw AiStreamingInterruptedException(
                    partialText = sseState.accumulated.toString(),
                    provider = AiProvider.GEMINI,
                    modelId = modelId,
                    reason = if (deadlineTriggered.get()) "TotalDurationExceeded" else "StreamTimeout",
                    cause = e
                )
            }
            if (modelState.transientRetries < session.cappedTransientRetries) {
                val backoffMs = AiRetryPolicy.computeBackoffWithJitterMs(modelState.transientRetries)
                if (backoffMs + 250L < session.remainingStreamBudgetMs()) {
                    modelState.transientRetries++
                    if (backoffMs > 0L) kotlinx.coroutines.delay(backoffMs)
                    return EndpointLoopOutcome.CONTINUE_ENDPOINT
                }
            }
            failedInCascade.add(modelId.lowercase())
            AiFallbackPolicy.markModelTemporarilyOverloaded(modelId)
            return EndpointLoopOutcome.BREAK_MODEL
        } catch (e: Exception) {
            session.lastError = e
            sseState.flushPendingEmit(this, force = true)
            if (deadlineTriggered.get()) {
                throw AiStreamingInterruptedException(
                    partialText = sseState.accumulated.toString(),
                    provider = AiProvider.GEMINI,
                    modelId = modelId,
                    reason = "TotalDurationExceeded",
                    cause = e
                )
            }
            currentCoroutineContext().ensureActive()
            failedInCascade.add(modelId.lowercase())
            session.onAttemptFailed?.invoke(modelId, null, AiSecretRedactor.redact(e.localizedMessage ?: e.javaClass.simpleName))
            if (sseState.emittedAny && sseState.accumulated.isNotBlank()) {
                throw AiStreamingInterruptedException(
                    partialText = sseState.accumulated.toString(),
                    provider = AiProvider.GEMINI,
                    modelId = modelId,
                    reason = e.javaClass.simpleName,
                    cause = e
                )
            }
            val isOfflineOrDns = e is java.net.UnknownHostException || e is java.net.ConnectException
            if (isOfflineOrDns) throw e
            return EndpointLoopOutcome.BREAK_MODEL
        } finally {
            deadlineFuture?.cancel(false)
            cancelHandle?.dispose()
            disconnectAsync(conn, rawStream)
        }
    }

    private suspend fun handleStreamHttpErrorStatus(
        session: RestStreamSession,
        modelState: RestModelLoopState,
        opened: HttpURLConnection,
        code: Int,
        retryAfterHeader: String?,
        keyIndex: Int,
        hasNextKey: Boolean,
        modelId: String,
        isLastModelOnKey: Boolean,
        endpointUrl: String,
        nextUrl: String?,
        endpointHost: String,
        attemptStartMs: Long,
        failedInCascade: MutableSet<String>,
        onKeyQuota: () -> Unit,
        onKeyOverload: () -> Unit,
        onKeyInvalid: () -> Unit
    ): EndpointLoopOutcome {
        val errBody = readStreamText(opened.errorStream)
        val errMsg = parseErrorMessage(errBody, code)
        val httpEx = GeminiApiHttpException(code, errMsg)
        session.lastError = httpEx
        session.onAttemptFailed?.invoke(modelId, code, errMsg)
        AiDiagnosticTraceLog.record(
            AiRequestTraceEntry(
                taskLabel = session.taskLabel,
                provider = "GEMINI",
                modelId = modelId,
                endpointHost = endpointHost,
                attempt = session.globalAttemptCounter,
                httpStatus = code,
                durationMs = (System.currentTimeMillis() - attemptStartMs).coerceAtLeast(1L),
                outcome = "STREAM_HTTP_ERROR",
                detail = errMsg
            )
        )

        val shouldTryNextEndpoint = nextUrl != null && (
            ((code == 404 || (code == 400 && modelState.activeBudget == null)) && isVertexUrl(endpointUrl) && isVertexUrl(nextUrl)) ||
                ((code == 400 || code == 401 || code == 403) && !isVertexUrl(endpointUrl) && isVertexUrl(nextUrl))
            )
        if (shouldTryNextEndpoint) {
            modelState.epIdx++
            modelState.strippedThinkingOn400 = false
            modelState.transientRetries = 0
            return EndpointLoopOutcome.CONTINUE_ENDPOINT
        }

        if (code == 400) {
            if (!modelState.strippedThinkingOn400 &&
                modelState.activeBudget != null &&
                com.example.domain.ai.GeminiThinkingConfigResolver.isThinkingConfigRejection(errMsg)
            ) {
                AppLogger.w(REST_TAG, "Streaming model $modelId rejected thinkingConfig (HTTP 400); retrying once without thinkingConfig")
                com.example.domain.ai.GeminiThinkingConfigResolver.markModelRejectedThinkingBudget(modelId)
                modelState.activeBudget = null
                modelState.strippedThinkingOn400 = true
                return EndpointLoopOutcome.CONTINUE_ENDPOINT
            }
            if (!modelState.strippedSafetyOn400 &&
                modelState.includeSafety &&
                com.example.domain.ai.GeminiResponseInspector.isSafetySettingsRejection(errMsg)
            ) {
                AppLogger.w(REST_TAG, "Streaming model $modelId rejected safetySettings (HTTP 400); retrying once without safetySettings")
                modelState.includeSafety = false
                modelState.strippedSafetyOn400 = true
                return EndpointLoopOutcome.CONTINUE_ENDPOINT
            }
            throw httpEx
        }

        if (code == 413) {
            throw httpEx
        }

        if (isInvalidApiKeyError(code, errMsg)) {
            onKeyInvalid()
            if (hasNextKey) {
                AppLogger.w(REST_TAG, "Streaming API key #${keyIndex + 1} rejected (HTTP $code); rotating to backup key...")
                return EndpointLoopOutcome.BREAK_MODEL
            }
            throw httpEx
        }

        if (code == 429) {
            onKeyQuota()
            val retryAfterWaitMs = AiRetryPolicy.computeBoundedRetryAfterWaitMs(
                headerValue = retryAfterHeader,
                maxWaitMs = 3_000L
            )
            if (!modelState.retried429Once &&
                isLastModelOnKey &&
                !hasNextKey &&
                retryAfterWaitMs != null &&
                retryAfterWaitMs + 500L < session.remainingStreamBudgetMs()
            ) {
                modelState.retried429Once = true
                if (retryAfterWaitMs > 0L) kotlinx.coroutines.delay(retryAfterWaitMs)
                return EndpointLoopOutcome.CONTINUE_ENDPOINT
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
            return EndpointLoopOutcome.BREAK_MODEL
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
            return EndpointLoopOutcome.BREAK_MODEL
        }

        if (isTransientOverloadStatus(code)) {
            onKeyOverload()
            if (modelState.transientRetries < session.cappedTransientRetries) {
                val backoffMs = AiRetryPolicy.computeBackoffWithJitterMs(modelState.transientRetries)
                if (backoffMs + 250L < session.remainingStreamBudgetMs()) {
                    modelState.transientRetries++
                    if (backoffMs > 0L) kotlinx.coroutines.delay(backoffMs)
                    return EndpointLoopOutcome.CONTINUE_ENDPOINT
                }
            }
            failedInCascade.add(modelId.lowercase())
            AiFallbackPolicy.markModelTemporarilyOverloaded(modelId)
            return EndpointLoopOutcome.BREAK_MODEL
        }

        if (isFallbackableHttpStatus(code)) {
            failedInCascade.add(modelId.lowercase())
            return EndpointLoopOutcome.BREAK_MODEL
        }
        throw httpEx
    }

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
