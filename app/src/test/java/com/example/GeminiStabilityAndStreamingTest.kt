package com.example

import com.example.core.AiFallbackPolicy
import com.example.data.ai.AiCompletenessValidator
import com.example.data.ai.AiDiagnosticTraceLog
import com.example.data.ai.AiErrorDiagnostics
import com.example.data.ai.AiNetworkErrorCategory
import com.example.data.ai.AiProvider
import com.example.data.ai.AiRetryPolicy
import com.example.data.ai.AiStreamingInterruptedException
import com.example.data.ai.AutonomousTutorAiClient
import com.example.data.ai.ExternalAiProvidersClient
import com.example.data.ai.GeminiApiHttpException
import com.example.data.ai.GeminiDirectRestClient
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.IncompleteStreamException
import com.example.data.ai.ProviderApiKeys
import com.example.data.ai.RestInlinePart
import com.example.data.ai.SseEventStreamParser
import com.example.data.ai.StudyAiService
import com.example.domain.ai.GeminiThinkingConfigResolver
import com.google.firebase.ai.type.Schema
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Phase 6 Verification Suite (29 tests):
 * - 12 Gemini REST stability tests (HTTP 400 targeted retries, 401/403 no-retry, 429 cascade + Retry-After,
 *   503/504/SocketTimeout recovery & cascade, offline/DNS fail-fast, prompt cancellation, budget & cascade caps)
 * - 12 Streaming tests (ordered SSE, fragmented JSON, split Arabic UTF-8, embedded 200 error, EOF per finishReason,
 *   truncated/unexpected EOF, idle timeout, total duration budget, overlap-free continuation, max 2 continuation cap,
 *   partial preservation on disconnect, prompt cancellation)
 * - 5 Non-Regression tests (Gemini isolation from external providers, external provider still works,
 *   OCR/PDF/Study/Tutor helpers & 18MB guard, SAFETY blocked stream never continues, zero secret leakage + parser recovery)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GeminiStabilityAndStreamingTest {

    @Rule
    @JvmField
    val globalTimeout: Timeout = Timeout.seconds(25)

    private lateinit var geminiServer: HttpServer
    private lateinit var geminiBaseUrl: String

    private lateinit var externalServer: HttpServer
    private lateinit var externalBaseUrl: String

    @Volatile
    private var geminiHandler: (HttpExchange, String) -> Unit = { ex, _ ->
        sendJson(ex, 404, """{"error":{"message":"unhandled gemini mock path"}}""")
    }

    @Volatile
    private var externalHandler: (HttpExchange, String) -> Unit = { ex, _ ->
        sendJson(ex, 200, openAiUnaryResponse("llama-3.3-70b-versatile", "External OK"))
    }

    private val geminiCalls = CopyOnWriteArrayList<CapturedCall>()
    private val externalCalls = CopyOnWriteArrayList<CapturedCall>()

    private data class CapturedCall(
        val path: String,
        val query: String?,
        val body: String
    )

    @Before
    fun setUp() {
        AiFallbackPolicy.clearExhaustedModels()
        GeminiThinkingConfigResolver.clearRejectedThinkingCache()
        GeminiDirectRestClient.clearTestingOverrides()
        ExternalAiProvidersClient.clearTestingOverrides()
        AiDiagnosticTraceLog.clear()
        AiRetryPolicy.backoffScaleForTesting = 0.02
        geminiCalls.clear()
        externalCalls.clear()

        geminiServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        geminiServer.executor = Executors.newCachedThreadPool { r ->
            Thread(r, "MockGeminiServer").apply { isDaemon = true }
        }
        geminiServer.createContext("/") { exchange ->
            val body = runCatching {
                exchange.requestBody.bufferedReader(Charsets.UTF_8).use { it.readText() }
            }.getOrDefault("")
            geminiCalls.add(CapturedCall(exchange.requestURI.path, exchange.requestURI.query, body))
            try {
                geminiHandler(exchange, body)
            } catch (_: Throwable) {
                runCatching { exchange.close() }
            }
        }
        geminiServer.start()
        geminiBaseUrl = "http://127.0.0.1:${geminiServer.address.port}"

        externalServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        externalServer.executor = Executors.newCachedThreadPool { r ->
            Thread(r, "MockExternalServer").apply { isDaemon = true }
        }
        externalServer.createContext("/") { exchange ->
            val body = runCatching {
                exchange.requestBody.bufferedReader(Charsets.UTF_8).use { it.readText() }
            }.getOrDefault("")
            externalCalls.add(CapturedCall(exchange.requestURI.path, exchange.requestURI.query, body))
            try {
                externalHandler(exchange, body)
            } catch (_: Throwable) {
                runCatching { exchange.close() }
            }
        }
        externalServer.start()
        externalBaseUrl = "http://127.0.0.1:${externalServer.address.port}"

        GeminiDirectRestClient.baseUrlOverrideForTesting = geminiBaseUrl
        ExternalAiProvidersClient.baseUrlOverridesForTesting[AiProvider.GROQ] = externalBaseUrl
        ExternalAiProvidersClient.baseUrlOverridesForTesting[AiProvider.OPENROUTER] = externalBaseUrl
        ExternalAiProvidersClient.baseUrlOverridesForTesting[AiProvider.OPENAI] = externalBaseUrl
        ExternalAiProvidersClient.baseUrlOverridesForTesting[AiProvider.DEEPSEEK] = externalBaseUrl
        ExternalAiProvidersClient.baseUrlOverridesForTesting[AiProvider.ANTHROPIC] = externalBaseUrl
    }

    @After
    fun tearDown() {
        runCatching { geminiServer.stop(0) }
        runCatching { externalServer.stop(0) }
        GeminiDirectRestClient.clearTestingOverrides()
        ExternalAiProvidersClient.clearTestingOverrides()
        AiFallbackPolicy.clearExhaustedModels()
        GeminiThinkingConfigResolver.clearRejectedThinkingCache()
        AiDiagnosticTraceLog.clear()
        AiRetryPolicy.backoffScaleForTesting = 1.0
    }

    private fun sendJson(ex: HttpExchange, code: Int, json: String, extraHeaders: Map<String, String> = emptyMap()) {
        val bytes = json.toByteArray(Charsets.UTF_8)
        ex.responseHeaders.add("Content-Type", "application/json; charset=UTF-8")
        extraHeaders.forEach { (k, v) -> ex.responseHeaders.add(k, v) }
        ex.sendResponseHeaders(code, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    private fun geminiUnaryResponse(model: String, content: String, finishReason: String = "STOP"): String =
        JSONObject()
            .put("modelVersion", model)
            .put(
                "candidates",
                JSONArray().put(
                    JSONObject()
                        .put("finishReason", finishReason)
                        .put(
                            "content",
                            JSONObject().put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", content))
                            )
                        )
                )
            )
            .put(
                "usageMetadata",
                JSONObject().put("promptTokenCount", 12).put("candidatesTokenCount", 24).put("totalTokenCount", 36)
            )
            .toString()

    private fun geminiSseChunk(text: String, finishReason: String? = null, modelVersion: String? = null): String {
        val cand = JSONObject().put(
            "content",
            JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text)))
        )
        if (!finishReason.isNullOrBlank()) cand.put("finishReason", finishReason)
        val root = JSONObject().put("candidates", JSONArray().put(cand))
        if (!modelVersion.isNullOrBlank()) root.put("modelVersion", modelVersion)
        return root.toString()
    }

    private fun openAiUnaryResponse(model: String, content: String): String =
        JSONObject()
            .put("model", model)
            .put(
                "choices",
                JSONArray().put(
                    JSONObject()
                        .put("finish_reason", "stop")
                        .put("message", JSONObject().put("role", "assistant").put("content", content))
                )
            )
            .toString()

    private fun extractRequestedModelFromPath(path: String): String {
        val afterModels = path.substringAfter("/models/", "")
        return afterModels.substringBefore(":")
    }

    // ══════════════════════════════════════════════════════════════════════════════
    // PART A: 12 GEMINI REST STABILITY TESTS
    // ══════════════════════════════════════════════════════════════════════════════

    @Test
    fun rest01_primaryModelSucceedsOnFirstAttempt_singleHttpCall() = runBlocking {
        geminiHandler = { ex, _ ->
            sendJson(ex, 200, geminiUnaryResponse("gemini-2.5-flash", "Primary Gemini reply"))
        }

        val result = GeminiDirectRestClient.generateContent(
            apiKey = "AIzaRest01Key1234567890",
            modelCandidates = listOf("gemini-2.5-flash", "gemini-2.5-flash-lite"),
            inlineParts = emptyList(),
            textPrompt = "Explain cellular respiration."
        )

        assertEquals("Primary Gemini reply", result.text)
        assertEquals("gemini-2.5-flash", result.modelUsed)
        assertFalse(result.wasFallback)
        assertEquals(1, geminiCalls.size)
    }

    @Test
    fun rest02_http400ThinkingConfigRejection_stripsThinkingConfigAndSucceedsOnSecondAttempt() = runBlocking {
        geminiHandler = { ex, body ->
            val genCfg = JSONObject(body).optJSONObject("generationConfig")
            if (genCfg?.has("thinkingConfig") == true) {
                sendJson(ex, 400, """{"error":{"code":400,"message":"Invalid JSON payload received. Unknown name \"thinkingConfig\" at 'generation_config'"}}""")
            } else {
                sendJson(ex, 200, geminiUnaryResponse("gemini-2.5-flash", "Succeeded without thinkingConfig"))
            }
        }

        val result = GeminiDirectRestClient.generateContent(
            apiKey = "AIzaRest02Key1234567890",
            modelCandidates = listOf("gemini-2.5-flash"),
            inlineParts = emptyList(),
            textPrompt = "Explain mitosis.",
            thinkingBudget = 1024
        )

        assertEquals("Succeeded without thinkingConfig", result.text)
        assertEquals("Must take exact 2 attempts (1 rejected + 1 stripped retry)", 2, geminiCalls.size)
        assertTrue(JSONObject(geminiCalls[0].body).getJSONObject("generationConfig").has("thinkingConfig"))
        assertFalse(JSONObject(geminiCalls[1].body).getJSONObject("generationConfig").has("thinkingConfig"))
    }

    @Test
    fun rest03_http400JsonMimeTypeRejection_stripsResponseMimeTypeAndSucceedsOnSecondAttempt() = runBlocking {
        geminiHandler = { ex, body ->
            val genCfg = JSONObject(body).optJSONObject("generationConfig")
            if (genCfg?.optString("responseMimeType") == "application/json") {
                sendJson(ex, 400, """{"error":{"code":400,"message":"JSON mode is not enabled for this model (responseMimeType unsupported)"}}""")
            } else {
                sendJson(ex, 200, geminiUnaryResponse("gemini-2.5-flash", """{"ok":true}"""))
            }
        }

        val result = GeminiDirectRestClient.generateContent(
            apiKey = "AIzaRest03Key1234567890",
            modelCandidates = listOf("gemini-2.5-flash"),
            inlineParts = emptyList(),
            textPrompt = "Return JSON.",
            responseSchemaKey = "quiz"
        )

        assertEquals("""{"ok":true}""", result.text)
        assertEquals("Must take exact 2 attempts (1 rejected JSON mode + 1 stripped retry)", 2, geminiCalls.size)
        assertTrue(JSONObject(geminiCalls[0].body).getJSONObject("generationConfig").has("responseMimeType"))
        assertFalse(JSONObject(geminiCalls[1].body).getJSONObject("generationConfig").has("responseMimeType"))
    }

    @Test
    fun rest04_persistentUnrelatedHttp400_stopsImmediatelyWithoutRetryLoop() = runBlocking {
        geminiHandler = { ex, _ ->
            sendJson(ex, 400, """{"error":{"code":400,"message":"Request contains an invalid argument: malformed content part"}}""")
        }

        var caught: GeminiApiHttpException? = null
        try {
            GeminiDirectRestClient.generateContent(
                apiKey = "AIzaRest04Key1234567890",
                modelCandidates = listOf("gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.5-pro"),
                inlineParts = emptyList(),
                textPrompt = "Malformed payload",
                thinkingBudget = 512,
                responseSchemaKey = "quiz"
            )
            fail("Expected HTTP 400")
        } catch (e: GeminiApiHttpException) {
            caught = e
        }

        assertEquals(400, caught!!.statusCode)
        assertEquals("Unrelated HTTP 400 must fail immediately on 1st call with zero retries", 1, geminiCalls.size)
    }

    @Test
    fun rest05_http401And403_neverRetrySameKey() = runBlocking {
        // 401 test
        geminiHandler = { ex, _ ->
            sendJson(ex, 401, """{"error":{"code":401,"message":"API key not valid"}}""")
        }
        try {
            GeminiDirectRestClient.generateContent(
                apiKey = "AIzaRest05Key401Invalid",
                modelCandidates = listOf("gemini-2.5-flash", "gemini-2.5-flash-lite"),
                inlineParts = emptyList(),
                textPrompt = "Auth 401 test"
            )
            fail("Expected HTTP 401")
        } catch (e: GeminiApiHttpException) {
            assertEquals(401, e.statusCode)
        }
        assertEquals("HTTP 401 must not retry same key or cascade models", 1, geminiCalls.size)

        // 403 test
        geminiCalls.clear()
        geminiHandler = { ex, _ ->
            sendJson(ex, 403, """{"error":{"code":403,"message":"Permission denied for API key"}}""")
        }
        try {
            GeminiDirectRestClient.generateContent(
                apiKey = "AIzaRest05Key403Denied",
                modelCandidates = listOf("gemini-2.5-flash", "gemini-2.5-flash-lite"),
                inlineParts = emptyList(),
                textPrompt = "Auth 403 test"
            )
            fail("Expected HTTP 403")
        } catch (e: GeminiApiHttpException) {
            assertEquals(403, e.statusCode)
        }
        assertEquals("HTTP 403 must not retry same key or cascade models", 1, geminiCalls.size)
    }

    @Test
    fun rest06_http429_cascadesAcrossModelsAndRespectsBoundedRetryAfterOnSingleCandidate() = runBlocking {
        // 6a) Multi-candidate 429 -> marks exhausted and cascades immediately
        geminiHandler = { ex, _ ->
            val model = extractRequestedModelFromPath(ex.requestURI.path)
            if (model == "gemini-2.5-pro") {
                sendJson(ex, 429, """{"error":{"code":429,"message":"RESOURCE_EXHAUSTED: quota exceeded"}}""")
            } else {
                sendJson(ex, 200, geminiUnaryResponse(model, "Cascaded from 429 onto $model"))
            }
        }
        val cascaded = GeminiDirectRestClient.generateContent(
            apiKey = "AIzaRest06CascadeKey123",
            modelCandidates = listOf("gemini-2.5-pro", "gemini-2.5-flash"),
            inlineParts = emptyList(),
            textPrompt = "Cascade 429 test"
        )
        assertEquals("Cascaded from 429 onto gemini-2.5-flash", cascaded.text)
        assertTrue(cascaded.wasFallback)
        assertEquals(2, geminiCalls.size)

        // 6b) Single candidate with short Retry-After header -> waits once and succeeds
        AiFallbackPolicy.clearExhaustedModels()
        geminiCalls.clear()
        val singleCalls = AtomicInteger(0)
        geminiHandler = { ex, _ ->
            if (singleCalls.incrementAndGet() == 1) {
                sendJson(
                    ex,
                    429,
                    """{"error":{"code":429,"message":"Rate limit hit"}}""",
                    extraHeaders = mapOf("Retry-After" to "1")
                )
            } else {
                sendJson(ex, 200, geminiUnaryResponse("gemini-2.5-flash", "Recovered after Retry-After"))
            }
        }
        val retried = GeminiDirectRestClient.generateContent(
            apiKey = "AIzaRest06SingleKey1234",
            modelCandidates = listOf("gemini-2.5-flash"),
            inlineParts = emptyList(),
            textPrompt = "Single candidate Retry-After"
        )
        assertEquals("Recovered after Retry-After", retried.text)
        assertEquals(2, singleCalls.get())
    }

    @Test
    fun rest07_http503_recoversAfterSingleJitteredRetryWithoutMutatingNullThinkingBudget() = runBlocking {
        val attempts = AtomicInteger(0)
        geminiHandler = { ex, _ ->
            if (attempts.incrementAndGet() == 1) {
                sendJson(ex, 503, """{"error":{"code":503,"message":"The model is overloaded. Please try again later."}}""")
            } else {
                sendJson(ex, 200, geminiUnaryResponse("gemini-2.5-flash", "Recovered after 503"))
            }
        }

        val result = GeminiDirectRestClient.generateContent(
            apiKey = "AIzaRest07Key1234567890",
            modelCandidates = listOf("gemini-2.5-flash"),
            inlineParts = emptyList(),
            textPrompt = "Explain DNA transcription.",
            thinkingBudget = null
        )

        assertEquals("Recovered after 503", result.text)
        assertEquals(2, attempts.get())
        // Ensure retry NEVER fabricated a thinkingConfig when thinkingBudget == null!
        assertFalse(JSONObject(geminiCalls[1].body).getJSONObject("generationConfig").has("thinkingConfig"))
    }

    @Test
    fun rest08_persistentHttp503_cascadesToFallbackModelAndSucceeds() = runBlocking {
        geminiHandler = { ex, _ ->
            val model = extractRequestedModelFromPath(ex.requestURI.path)
            if (model == "gemini-2.5-pro") {
                sendJson(ex, 503, """{"error":{"code":503,"message":"Service unavailable"}}""")
            } else {
                sendJson(ex, 200, geminiUnaryResponse(model, "Fallback after persistent 503"))
            }
        }

        val result = GeminiDirectRestClient.generateContent(
            apiKey = "AIzaRest08Key1234567890",
            modelCandidates = listOf("gemini-2.5-pro", "gemini-2.5-flash"),
            inlineParts = emptyList(),
            textPrompt = "Explain thermodynamics."
        )

        assertEquals("Fallback after persistent 503", result.text)
        assertTrue(result.wasFallback)
        assertEquals("gemini-2.5-flash", result.modelUsed)
        // Primary attempted twice (initial + 1 retry) + 1 fallback call = 3 total
        assertEquals(3, geminiCalls.size)
    }

    @Test
    fun rest09_http504AndSocketTimeout_cascadeCleanlyWithinLimit() = runBlocking {
        val modelAttempts = CopyOnWriteArrayList<String>()
        geminiHandler = { ex, _ ->
            val model = extractRequestedModelFromPath(ex.requestURI.path)
            modelAttempts.add(model)
            when (model) {
                "gemini-2.5-pro" -> {
                    // Simulate SocketTimeoutException on first model
                    Thread.sleep(600)
                    sendJson(ex, 200, geminiUnaryResponse(model, "Too slow"))
                }
                "gemini-2.5-flash" -> {
                    sendJson(ex, 504, """{"error":{"code":504,"message":"Gateway timeout"}}""")
                }
                else -> {
                    sendJson(ex, 200, geminiUnaryResponse(model, "Third model rescued 504+timeout"))
                }
            }
        }

        val result = GeminiDirectRestClient.generateContent(
            apiKey = "AIzaRest09Key1234567890",
            modelCandidates = listOf("gemini-2.5-pro", "gemini-2.5-flash", "gemini-2.5-flash-lite"),
            inlineParts = emptyList(),
            textPrompt = "Explain quantum tunneling.",
            readTimeoutMs = 250,
            maxTransientRetries = 0,
            totalBudgetMs = 8_000L
        )

        assertEquals("Third model rescued 504+timeout", result.text)
        assertEquals("gemini-2.5-flash-lite", result.modelUsed)
        assertEquals(listOf("gemini-2.5-pro", "gemini-2.5-flash", "gemini-2.5-flash-lite"), modelAttempts)
    }

    @Test
    fun rest10_offlineAndDnsFailure_stopImmediatelyWithZeroCascadeOrExternalCalls() = runBlocking {
        // 10a) Offline check inside StudyAiService
        val offlineService = StudyAiService(
            providerApiKeysProvider = {
                ProviderApiKeys(
                    geminiKey = "AIzaRest10OfflineKey123",
                    groqKey = "gsk_should_never_be_called_12345"
                )
            },
            isOnlineProvider = { false }
        )
        var offlineError: Throwable? = null
        try {
            offlineService.generateWithResilientFallback(
                selectedModel = GeminiModelOption.GEMINI_3_8_FLASH,
                schemaKey = "quiz",
                schema = Schema.obj(mapOf("ok" to Schema.boolean())),
                pdfSources = emptyList(),
                pageSnapshots = emptyList(),
                textPrompt = "Offline test",
                taskLabel = "OfflineUnitTest"
            )
            fail("Expected offline IOException")
        } catch (e: IOException) {
            offlineError = e
        }
        assertNotNull(offlineError)
        assertEquals("Offline must make zero Gemini HTTP calls", 0, geminiCalls.size)
        assertEquals("Offline must make zero external provider calls", 0, externalCalls.size)

        // 10b) DNS failure inside GeminiDirectRestClient -> immediate stop, no model cascade
        val attemptedModels = CopyOnWriteArrayList<String>()
        GeminiDirectRestClient.baseUrlOverrideForTesting = "https://nonexistent.invalid.scholarai.test"
        var dnsError: Throwable? = null
        try {
            GeminiDirectRestClient.generateContent(
                apiKey = "AIzaRest10DnsKey1234567",
                modelCandidates = listOf("gemini-2.5-pro", "gemini-2.5-flash", "gemini-2.5-flash-lite"),
                inlineParts = emptyList(),
                textPrompt = "DNS test",
                connectTimeoutMs = 1_500,
                onAttemptFailed = { modelId, _, _ -> attemptedModels.add(modelId) }
            )
            fail("Expected DNS/network error")
        } catch (e: Throwable) {
            dnsError = e
        }
        assertNotNull(dnsError)
        assertEquals("DNS error must stop immediately after 1st model without cascading", 1, attemptedModels.size)
        assertEquals(0, externalCalls.size)
    }

    @Test
    fun rest11_cancellation_abortsPromptlyWithoutCascading() = runBlocking {
        geminiHandler = { ex, _ ->
            Thread.sleep(4_000)
            sendJson(ex, 200, geminiUnaryResponse("gemini-2.5-flash", "Too late"))
        }

        val startedAt = System.currentTimeMillis()
        var cancelled = false
        val job = launch(Dispatchers.IO) {
            try {
                GeminiDirectRestClient.generateContent(
                    apiKey = "AIzaRest11CancelKey1234",
                    modelCandidates = listOf("gemini-2.5-flash", "gemini-2.5-flash-lite"),
                    inlineParts = emptyList(),
                    textPrompt = "Long request",
                    readTimeoutMs = 10_000
                )
            } catch (_: CancellationException) {
                cancelled = true
            }
        }
        kotlinx.coroutines.delay(150)
        job.cancel("User cancelled")
        job.join()
        val elapsedMs = System.currentTimeMillis() - startedAt

        assertTrue("Expected CancellationException", cancelled)
        assertTrue("Cancellation must finish promptly (<1500ms, got ${elapsedMs}ms)", elapsedMs < 1_500L)
        assertTrue("Cancelled request must not cascade to fallback models", geminiCalls.size <= 1)
    }

    @Test
    fun rest12_totalBudgetAndMaxCascadeLimitStrictlyEnforced() = runBlocking {
        // 12a) Max cascade cap (<= 3 distinct models by default even when 6 are passed)
        val distinctModelsHit = linkedSetOf<String>()
        geminiHandler = { ex, _ ->
            distinctModelsHit.add(extractRequestedModelFromPath(ex.requestURI.path))
            sendJson(ex, 503, """{"error":{"code":503,"message":"Overloaded"}}""")
        }
        try {
            GeminiDirectRestClient.generateContent(
                apiKey = "AIzaRest12CascadeCap123",
                modelCandidates = listOf(
                    "gemini-2.5-pro",
                    "gemini-2.5-flash",
                    "gemini-2.5-flash-lite",
                    "gemini-2.0-flash",
                    "gemini-2.0-flash-lite",
                    "gemini-1.5-flash"
                ),
                inlineParts = emptyList(),
                textPrompt = "Cascade cap test",
                maxTransientRetries = 0
            )
            fail("Expected failure after cascade exhausted")
        } catch (_: Throwable) {
            // expected
        }
        assertTrue(
            "Default maxCascadeModels must cap distinct models at <= 3 (got ${distinctModelsHit.size}: $distinctModelsHit)",
            distinctModelsHit.size <= 3
        )

        // 12b) Total budget strictly stops execution even with slow responses
        AiFallbackPolicy.clearExhaustedModels()
        geminiCalls.clear()
        geminiHandler = { ex, _ ->
            Thread.sleep(350)
            sendJson(ex, 503, """{"error":{"code":503,"message":"Slow 503"}}""")
        }
        val startedAt = System.currentTimeMillis()
        try {
            GeminiDirectRestClient.generateContent(
                apiKey = "AIzaRest12BudgetKey1234",
                modelCandidates = listOf("gemini-2.5-pro", "gemini-2.5-flash", "gemini-2.5-flash-lite"),
                inlineParts = emptyList(),
                textPrompt = "Total budget test",
                readTimeoutMs = 1_000,
                totalBudgetMs = 600L,
                maxTransientRetries = 1
            )
            fail("Expected budget exhaustion")
        } catch (_: Throwable) {
            // expected
        }
        val elapsedMs = System.currentTimeMillis() - startedAt
        assertTrue("Total budget must stop cascade promptly (<1800ms, got ${elapsedMs}ms)", elapsedMs < 1_800L)
    }

    // ══════════════════════════════════════════════════════════════════════════════
    // PART B: 12 STREAMING TESTS
    // ══════════════════════════════════════════════════════════════════════════════

    @Test
    fun stream01_multipleSequentialSseEvents_emitsOrderedTextWithStopFinishReason() = runBlocking {
        geminiHandler = { ex, _ ->
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                val chunks = listOf(
                    "data: ${geminiSseChunk("First paragraph of explanation. ", modelVersion = "gemini-2.5-flash")}\n\n",
                    "data: ${geminiSseChunk("Second paragraph continues smoothly. ")}\n\n",
                    "data: ${geminiSseChunk("Final concluding sentence.", finishReason = "STOP")}\n\n"
                )
                chunks.forEach { frame ->
                    out.write(frame.toByteArray(Charsets.UTF_8))
                    out.flush()
                    Thread.sleep(40)
                }
            }
        }

        var finishReason = ""
        var usedModel = ""
        val emissions = GeminiDirectRestClient.streamGenerateContent(
            apiKey = "AIzaStream01Key12345678",
            modelCandidates = listOf("gemini-2.5-flash"),
            inlineParts = emptyList(),
            textPrompt = "Explain osmosis."
        ) { model, usage ->
            usedModel = model
            finishReason = usage.finishReason
        }.toList()

        assertTrue("Expected progressive emissions", emissions.size >= 2)
        assertEquals(
            "First paragraph of explanation. Second paragraph continues smoothly. Final concluding sentence.",
            emissions.last()
        )
        assertEquals("STOP", finishReason)
        assertEquals("gemini-2.5-flash", usedModel)
    }

    @Test
    fun stream02_fragmentedJsonAcrossDataLines_reconstructsCleanlyWithoutMergingNextEvent() = runBlocking {
        val json1 = geminiSseChunk("Alpha fragment one. ")
        val json2 = geminiSseChunk("Beta fragment two.", finishReason = "STOP")
        val split = json1.length / 2

        geminiHandler = { ex, _ ->
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                out.write("data: ${json1.substring(0, split)}\n".toByteArray(Charsets.UTF_8))
                out.flush()
                Thread.sleep(20)
                out.write("data: ${json1.substring(split)}\n\n".toByteArray(Charsets.UTF_8))
                out.flush()
                Thread.sleep(20)
                out.write("data: $json2\n\n".toByteArray(Charsets.UTF_8))
                out.flush()
            }
        }

        val emissions = GeminiDirectRestClient.streamGenerateContent(
            apiKey = "AIzaStream02Key12345678",
            modelCandidates = listOf("gemini-2.5-flash"),
            inlineParts = emptyList(),
            textPrompt = "Fragment test"
        ) { _, _ -> }.toList()

        assertEquals("Alpha fragment one. Beta fragment two.", emissions.last())
    }

    @Test
    fun stream03_arabicUtf8SplitAcrossAwkward7ByteChunks_preservedWithZeroReplacementChars() = runBlocking {
        val arabicText = "الخلية الحية تعتمد على التنفس الخلوي لإنتاج جزيئات الطاقة (ATP) داخل الميتوكوندريا بدقة متناهية."
        val frameBytes = ("data: ${geminiSseChunk(arabicText, finishReason = "STOP")}\n\n").toByteArray(Charsets.UTF_8)

        geminiHandler = { ex, _ ->
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                var offset = 0
                while (offset < frameBytes.size) {
                    val len = minOf(7, frameBytes.size - offset)
                    out.write(frameBytes, offset, len)
                    out.flush()
                    offset += len
                }
            }
        }

        val emissions = GeminiDirectRestClient.streamGenerateContent(
            apiKey = "AIzaStream03Key12345678",
            modelCandidates = listOf("gemini-2.5-flash"),
            inlineParts = emptyList(),
            textPrompt = "اشرح التنفس الخلوي"
        ) { _, _ -> }.toList()

        assertEquals(arabicText, emissions.last())
        assertFalse("Zero UTF-8 replacement chars allowed", emissions.last().contains('\uFFFD'))
    }

    @Test
    fun stream04_embeddedErrorInsideHttp200Stream_throwsAiStreamingInterruptedWithPartialAndCode() = runBlocking {
        geminiHandler = { ex, _ ->
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                out.write("data: ${geminiSseChunk("الجزء الأول من الإجابة قبل الخطأ. ")}\n\n".toByteArray(Charsets.UTF_8))
                out.flush()
                Thread.sleep(40)
                out.write("data: {\"error\":{\"code\":503,\"message\":\"Upstream Gemini worker reset\"}}\n\n".toByteArray(Charsets.UTF_8))
                out.flush()
            }
        }

        var caught: AiStreamingInterruptedException? = null
        try {
            GeminiDirectRestClient.streamGenerateContent(
                apiKey = "AIzaStream04Key12345678",
                modelCandidates = listOf("gemini-2.5-flash"),
                inlineParts = emptyList(),
                textPrompt = "Embedded 200 error test"
            ) { _, _ -> }.toList()
            fail("Expected AiStreamingInterruptedException")
        } catch (e: AiStreamingInterruptedException) {
            caught = e
        }

        assertNotNull(caught)
        assertEquals("الجزء الأول من الإجابة قبل الخطأ. ", caught!!.partialText)
        assertTrue(caught.message.orEmpty().contains("503"))
    }

    @Test
    fun stream05_eofAfterCompleteText_handledStrictlyPerFinishReason() = runBlocking {
        // 5a) STOP -> completes cleanly
        geminiHandler = { ex, _ ->
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                out.write("data: ${geminiSseChunk("Complete answer ending cleanly.", finishReason = "STOP")}\n\n".toByteArray())
                out.flush()
            }
        }
        var stopReason = ""
        val stopOut = GeminiDirectRestClient.streamGenerateContent(
            apiKey = "AIzaStream05StopKey1234",
            modelCandidates = listOf("gemini-2.5-flash"),
            inlineParts = emptyList(),
            textPrompt = "Stop test"
        ) { _, usage -> stopReason = usage.finishReason }.toList()
        assertEquals("Complete answer ending cleanly.", stopOut.last())
        assertEquals("STOP", stopReason)

        // 5b) MAX_TOKENS -> completes stream with finishReason == MAX_TOKENS so caller knows it truncated
        geminiHandler = { ex, _ ->
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                out.write("data: ${geminiSseChunk("Truncated at token limit", finishReason = "MAX_TOKENS")}\n\n".toByteArray())
                out.flush()
            }
        }
        var maxReason = ""
        val maxOut = GeminiDirectRestClient.streamGenerateContent(
            apiKey = "AIzaStream05MaxKey12345",
            modelCandidates = listOf("gemini-2.5-flash"),
            inlineParts = emptyList(),
            textPrompt = "MaxTokens test"
        ) { _, usage -> maxReason = usage.finishReason }.toList()
        assertEquals("Truncated at token limit", maxOut.last())
        assertEquals("MAX_TOKENS", maxReason)
    }

    @Test
    fun stream06_midJsonEofAndUnexpectedEofWithoutFinishReason_throwAiStreamingInterrupted() = runBlocking {
        // 6a) Mid-JSON EOF (TruncatedJsonAtEOF)
        geminiHandler = { ex, _ ->
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                out.write("data: ${geminiSseChunk("Partial text before broken JSON. ")}\n\n".toByteArray())
                out.flush()
                out.write("data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"broken".toByteArray())
                out.flush()
            }
        }
        var truncatedErr: AiStreamingInterruptedException? = null
        try {
            GeminiDirectRestClient.streamGenerateContent(
                apiKey = "AIzaStream06TruncKey123",
                modelCandidates = listOf("gemini-2.5-flash"),
                inlineParts = emptyList(),
                textPrompt = "Truncated JSON EOF"
            ) { _, _ -> }.toList()
            fail("Expected AiStreamingInterruptedException on mid-JSON EOF")
        } catch (e: AiStreamingInterruptedException) {
            truncatedErr = e
        }
        assertNotNull(truncatedErr)
        assertEquals("Partial text before broken JSON. ", truncatedErr!!.partialText)
        assertTrue(truncatedErr.message.orEmpty().contains("TruncatedJsonAtEOF"))

        // 6b) Unexpected EOF with valid JSON chunk but NO finishReason and NO [DONE]
        geminiHandler = { ex, _ ->
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                out.write("data: ${geminiSseChunk("Abrupt disconnect without finishReason")}\n\n".toByteArray())
                out.flush()
            }
        }
        var unexpectedEofErr: AiStreamingInterruptedException? = null
        try {
            GeminiDirectRestClient.streamGenerateContent(
                apiKey = "AIzaStream06EofKey12345",
                modelCandidates = listOf("gemini-2.5-flash"),
                inlineParts = emptyList(),
                textPrompt = "Unexpected EOF"
            ) { _, _ -> }.toList()
            fail("Expected AiStreamingInterruptedException on unexpected EOF")
        } catch (e: AiStreamingInterruptedException) {
            unexpectedEofErr = e
        }
        assertNotNull(unexpectedEofErr)
        assertEquals("Abrupt disconnect without finishReason", unexpectedEofErr!!.partialText)
        assertTrue(unexpectedEofErr.message.orEmpty().contains("UnexpectedEOF"))
    }

    @Test
    fun stream07_idleTimeoutMidStream_triggersPromptlyPreservingPartialText() = runBlocking {
        geminiHandler = { ex, _ ->
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                out.write("data: ${geminiSseChunk("Before idle stall. ")}\n\n".toByteArray())
                out.flush()
                Thread.sleep(3_000) // Exceeds 300ms idle timeout
            }
        }

        val startedAt = System.currentTimeMillis()
        var caught: AiStreamingInterruptedException? = null
        try {
            GeminiDirectRestClient.streamGenerateContent(
                apiKey = "AIzaStream07IdleKey1234",
                modelCandidates = listOf("gemini-2.5-flash"),
                inlineParts = emptyList(),
                textPrompt = "Idle timeout test",
                readTimeoutMs = 300,
                totalBudgetMs = 5_000L
            ) { _, _ -> }.toList()
            fail("Expected idle timeout AiStreamingInterruptedException")
        } catch (e: AiStreamingInterruptedException) {
            caught = e
        }
        val elapsedMs = System.currentTimeMillis() - startedAt

        assertNotNull(caught)
        assertEquals("Before idle stall. ", caught!!.partialText)
        assertTrue("Idle timeout must fire promptly (<1500ms, got ${elapsedMs}ms)", elapsedMs < 1_500L)
    }

    @Test
    fun stream08_maxTotalDuration_interruptsSlowDripStreamWithTotalDurationExceeded() = runBlocking {
        geminiHandler = { ex, _ ->
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                // Drip every 80ms (stays under 2000ms idle timeout, but exceeds 450ms total budget)
                for (i in 1..40) {
                    out.write("data: ${geminiSseChunk("drip$i ")}\n\n".toByteArray())
                    out.flush()
                    Thread.sleep(80)
                }
            }
        }

        val startedAt = System.currentTimeMillis()
        var caught: AiStreamingInterruptedException? = null
        try {
            GeminiDirectRestClient.streamGenerateContent(
                apiKey = "AIzaStream08BudgetKey12",
                modelCandidates = listOf("gemini-2.5-flash"),
                inlineParts = emptyList(),
                textPrompt = "Max total duration test",
                readTimeoutMs = 2_000,
                totalBudgetMs = 450L
            ) { _, _ -> }.toList()
            fail("Expected TotalDurationExceeded AiStreamingInterruptedException")
        } catch (e: AiStreamingInterruptedException) {
            caught = e
        }
        val elapsedMs = System.currentTimeMillis() - startedAt

        assertNotNull(caught)
        assertTrue("Expected partial drip text preserved", caught!!.partialText.contains("drip1"))
        assertTrue("Expected TotalDurationExceeded marker, got: ${caught.message}", caught.message.orEmpty().contains("TotalDurationExceeded"))
        assertTrue("Total duration cap must abort promptly (<1500ms, got ${elapsedMs}ms)", elapsedMs < 1_500L)
    }

    @Test
    fun stream09_continuationDeduplicatesOverlapAndNeverRepeatsPriorText() = runBlocking {
        val service = StudyAiService(
            providerApiKeysProvider = { ProviderApiKeys(geminiKey = "AIzaStream09ContKey1234") }
        )

        // Direct unit check on mergeContinuationText (exact + whitespace-normalized Arabic/English overlap)
        val mergedArabic = service.mergeContinuationText(
            prefix = "تعمل الميتوكوندريا على إنتاج جزيئات ATP عبر سلسلة نقل الإلكترونات",
            continuationCumulative = "عبر سلسلة نقل الإلكترونات داخل الغشاء الداخلي بكفاءة عالية."
        )
        assertEquals(
            "تعمل الميتوكوندريا على إنتاج جزيئات ATP عبر سلسلة نقل الإلكترونات داخل الغشاء الداخلي بكفاءة عالية.",
            mergedArabic
        )

        // End-to-end streaming continuation via StudyAiService.streamWithResilientFallback
        val streamCalls = AtomicInteger(0)
        geminiHandler = { ex, _ ->
            val pass = streamCalls.incrementAndGet()
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                if (pass == 1) {
                    val part1 = "المرحلة الأولى من الشرح تتحدث عن عملية الانقسام الخلوي وأهميته في النمو والتجديد الخلوي عبر سلسلة منظمة"
                    out.write("data: ${geminiSseChunk(part1, finishReason = "MAX_TOKENS", modelVersion = "gemini-2.5-flash")}\n\n".toByteArray())
                } else {
                    // Model echoes trailing phrase before continuing!
                    val part2 = "عبر سلسلة منظمة من الأطوار الحيوية المتتابعة حتى تنقسم الخلية بالكامل."
                    out.write("data: ${geminiSseChunk(part2, finishReason = "STOP", modelVersion = "gemini-2.5-flash")}\n\n".toByteArray())
                }
                out.flush()
            }
        }

        val outputs = service.streamWithResilientFallback(
            selectedModel = GeminiModelOption.GEMINI_3_8_FLASH,
            pdfSources = emptyList(),
            pageSnapshots = emptyList(),
            textPrompt = "اشرح الانقسام الخلوي",
            taskLabel = "Stream09ContinuationTest"
        ).toList()

        val finalText = outputs.last()
        assertEquals(2, streamCalls.get())
        assertEquals(
            "المرحلة الأولى من الشرح تتحدث عن عملية الانقسام الخلوي وأهميته في النمو والتجديد الخلوي عبر سلسلة منظمة من الأطوار الحيوية المتتابعة حتى تنقسم الخلية بالكامل.",
            finalText
        )
        // Verify overlap phrase appears exactly ONCE
        assertEquals(1, Regex("عبر سلسلة منظمة").findAll(finalText).count())
    }

    @Test
    fun stream10_continuationCappedAtMaxTwoPasses() = runBlocking {
        val service = StudyAiService(
            providerApiKeysProvider = { ProviderApiKeys(geminiKey = "AIzaStream10CapKey12345") }
        )
        val passCounter = AtomicInteger(0)
        geminiHandler = { ex, _ ->
            val pass = passCounter.incrementAndGet()
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                // Every pass keeps hitting MAX_TOKENS
                out.write("data: ${geminiSseChunk("Segment number $pass continues without finishing ", finishReason = "MAX_TOKENS")}\n\n".toByteArray())
                out.flush()
            }
        }

        var caught: IncompleteStreamException? = null
        try {
            service.streamWithResilientFallback(
                selectedModel = GeminiModelOption.GEMINI_3_8_FLASH,
                pdfSources = emptyList(),
                pageSnapshots = emptyList(),
                textPrompt = "Explain everything in detail",
                taskLabel = "Stream10MaxContinuationCap"
            ).toList()
            fail("Expected IncompleteStreamException after max 2 continuation passes")
        } catch (e: IncompleteStreamException) {
            caught = e
        }

        assertNotNull(caught)
        // Exact 3 calls: 1 initial + 2 continuation passes
        assertEquals("Expected exactly 1 initial + 2 continuation passes = 3 calls", 3, passCounter.get())
        assertTrue(caught!!.partialText.contains("Segment number 1"))
        assertTrue(caught.partialText.contains("Segment number 3"))
    }

    @Test
    fun stream11_midStreamDisconnect_preservesValidPartialText() = runBlocking {
        geminiHandler = { ex, _ ->
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                out.write("data: ${geminiSseChunk("السطر الأول المكتمل بنجاح. ")}\n\n".toByteArray(Charsets.UTF_8))
                out.flush()
                Thread.sleep(45)
                out.write("data: ${geminiSseChunk("السطر الثاني قبل الانقطاع.")}\n\n".toByteArray(Charsets.UTF_8))
                out.flush()
                Thread.sleep(60)
                // Socket closes abruptly with no finishReason
            }
        }

        val collected = mutableListOf<String>()
        var caught: AiStreamingInterruptedException? = null
        try {
            GeminiDirectRestClient.streamGenerateContent(
                apiKey = "AIzaStream11PartialKey1",
                modelCandidates = listOf("gemini-2.5-flash"),
                inlineParts = emptyList(),
                textPrompt = "Partial disconnect test"
            ) { _, _ -> }.collect { collected.add(it) }
            fail("Expected AiStreamingInterruptedException")
        } catch (e: AiStreamingInterruptedException) {
            caught = e
        }

        assertNotNull(caught)
        assertEquals("السطر الأول المكتمل بنجاح. السطر الثاني قبل الانقطاع.", caught!!.partialText)
        assertTrue("Expected at least one progressive chunk emitted before disconnect", collected.isNotEmpty())
        assertTrue(caught.partialText.startsWith(collected.last()))
    }

    @Test
    fun stream12_cancellationMidStream_exitsPromptlyWithoutHanging() = runBlocking {
        geminiHandler = { ex, _ ->
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                for (i in 1..30) {
                    out.write("data: ${geminiSseChunk("token_$i ")}\n\n".toByteArray())
                    out.flush()
                    Thread.sleep(150)
                }
            }
        }

        val received = CopyOnWriteArrayList<String>()
        var cancelled = false
        val startedAt = System.currentTimeMillis()
        val job = launch(Dispatchers.IO) {
            try {
                GeminiDirectRestClient.streamGenerateContent(
                    apiKey = "AIzaStream12CancelKey12",
                    modelCandidates = listOf("gemini-2.5-flash"),
                    inlineParts = emptyList(),
                    textPrompt = "Cancel streaming test"
                ) { _, _ -> }.collect { partial ->
                    received.add(partial)
                    if (received.size >= 2) {
                        cancel("User stopped streaming")
                    }
                }
            } catch (_: CancellationException) {
                cancelled = true
            }
        }
        job.join()
        val elapsedMs = System.currentTimeMillis() - startedAt

        assertTrue("Expected clean CancellationException", cancelled)
        assertTrue("Expected at least 2 chunks received before cancel", received.size >= 2)
        assertTrue("Stream cancel must exit promptly (<1500ms, got ${elapsedMs}ms)", elapsedMs < 1_500L)
    }

    // ══════════════════════════════════════════════════════════════════════════════
    // PART C: 5 NON-REGRESSION TESTS
    // ══════════════════════════════════════════════════════════════════════════════

    @Test
    fun nonRegression01_selectedGeminiNeverSilentlyFailsOverToExternalProviders() = runBlocking {
        // Gemini always returns HTTP 401 (fails fast), while Groq + OpenAI keys ARE configured!
        geminiHandler = { ex, _ ->
            sendJson(ex, 401, """{"error":{"code":401,"message":"Invalid Gemini key"}}""")
        }

        val keysWithExternal = ProviderApiKeys(
            geminiKey = "AIzaIsolatedGeminiKey123",
            groqKey = "gsk_configured_groq_key_12345",
            openAiKey = "sk-proj-configured_openai_12345"
            // allowExternalFallbackFromGemini defaults to false!
        )
        assertFalse(keysWithExternal.allowExternalFallbackFromGemini)

        val studyService = StudyAiService(providerApiKeysProvider = { keysWithExternal })
        val tutorClient = AutonomousTutorAiClient(
            customApiKeyProvider = { keysWithExternal.geminiKey },
            providerApiKeysProvider = { keysWithExternal }
        )

        // 1) Unary StudyAiService must NOT touch external provider
        var unaryFailed = false
        try {
            studyService.generateWithResilientFallback(
                selectedModel = GeminiModelOption.GEMINI_3_8_FLASH,
                schemaKey = "quiz",
                schema = Schema.obj(mapOf("ok" to Schema.boolean())),
                pdfSources = emptyList(),
                pageSnapshots = emptyList(),
                textPrompt = "Gemini isolation unary test",
                taskLabel = "IsolationUnary"
            )
        } catch (_: Throwable) {
            unaryFailed = true
        }
        assertTrue(unaryFailed)
        assertEquals("Unary Gemini failure must NEVER call external providers", 0, externalCalls.size)

        // 2) Streaming StudyAiService must NOT touch external provider
        var streamFailed = false
        try {
            studyService.streamWithResilientFallback(
                selectedModel = GeminiModelOption.GEMINI_3_8_FLASH,
                pdfSources = emptyList(),
                pageSnapshots = emptyList(),
                textPrompt = "Gemini isolation stream test",
                taskLabel = "IsolationStream"
            ).toList()
        } catch (_: Throwable) {
            streamFailed = true
        }
        assertTrue(streamFailed)
        assertEquals("Streaming Gemini failure must NEVER call external providers", 0, externalCalls.size)

        // 3) AutonomousTutorAiClient must NOT touch external provider
        var tutorFailed = false
        try {
            tutorClient.executeJsonTextModelWithRetry(
                prompt = "Return JSON",
                selectedModel = GeminiModelOption.GEMINI_3_8_FLASH,
                taskLabel = "IsolationTutor",
                timeoutMs = 15_000L
            )
        } catch (_: Throwable) {
            tutorFailed = true
        }
        assertTrue(tutorFailed)
        assertEquals("Tutor Gemini failure must NEVER call external providers", 0, externalCalls.size)
    }

    @Test
    fun nonRegression02_selectedExternalProviderGroqStillWorksNormally() = runBlocking {
        externalHandler = { ex, body ->
            val model = JSONObject(body).getString("model")
            sendJson(ex, 200, openAiUnaryResponse(model, """{"answer":"Groq works"}"""))
        }

        val studyService = StudyAiService(
            providerApiKeysProvider = {
                ProviderApiKeys(
                    geminiKey = "AIzaUnusedGeminiKey12345",
                    groqKey = "gsk_valid_groq_key_123456"
                )
            }
        )

        val result = studyService.generateWithResilientFallback(
            selectedModel = GeminiModelOption.GROQ_LLAMA_3_3_70B,
            schemaKey = "quiz",
            schema = Schema.obj(mapOf("answer" to Schema.string())),
            pdfSources = emptyList(),
            pageSnapshots = emptyList(),
            textPrompt = "Answer in JSON",
            taskLabel = "ExternalGroqNonRegression"
        )

        assertTrue(result.contains("Groq works"))
        assertEquals("Selected Groq must call external provider", 1, externalCalls.size)
        assertEquals("Selected Groq must not call Gemini", 0, geminiCalls.size)
    }

    @Test
    fun nonRegression03_ocrPdfStudyTutorHelpersAnd18MbGuardPreserved() = runBlocking {
        // 1) appendJsonContractToPrompt deduplication (calling twice does not double-append contract)
        val once = GeminiDirectRestClient.appendJsonContractToPrompt("Extract quiz", "quiz")
        val twice = GeminiDirectRestClient.appendJsonContractToPrompt(once, "quiz")
        assertEquals("appendJsonContractToPrompt must not duplicate contract", once, twice)

        // 2) 18 MB total inline payload guard throws HTTP 413 cleanly
        val hugePart = RestInlinePart("application/pdf", ByteArray(19 * 1024 * 1024), "huge.pdf")
        var caught413: GeminiApiHttpException? = null
        try {
            GeminiDirectRestClient.buildRequestBodyJson(
                inlineParts = listOf(hugePart),
                textPrompt = "Summarize huge PDF",
                useJsonMimeType = false
            )
            fail("Expected HTTP 413 for >18MB inline payload")
        } catch (e: GeminiApiHttpException) {
            caught413 = e
        }
        assertEquals(413, caught413!!.statusCode)
        assertEquals(AiNetworkErrorCategory.HTTP_413_PAYLOAD_TOO_LARGE, AiErrorDiagnostics.classify(caught413).category)

        // 3) AutonomousTutorAiClient JSON execution succeeds cleanly via single REST path
        geminiHandler = { ex, _ ->
            sendJson(ex, 200, geminiUnaryResponse("gemini-2.5-flash", """{"concept":"Osmosis","ready":true}"""))
        }
        val tutor = AutonomousTutorAiClient(
            customApiKeyProvider = { "AIzaTutorHelperKey12345" },
            providerApiKeysProvider = { ProviderApiKeys(geminiKey = "AIzaTutorHelperKey12345") }
        )
        val tutorJson = tutor.executeJsonTextModelWithRetry(
            prompt = "Explain osmosis in JSON",
            selectedModel = GeminiModelOption.GEMINI_3_8_FLASH,
            taskLabel = "TutorNonRegression",
            timeoutMs = 15_000L
        )
        assertEquals("""{"concept":"Osmosis","ready":true}""", tutorJson)
        assertEquals(1, geminiCalls.size)

        // 4) AiCompletenessValidator detects dangling/unclosed markdown and accepts clean prose
        assertEquals("UnclosedMarkdown", AiCompletenessValidator.detectTruncationReason("هذا شرح **غير مكتمل", "STOP"))
        assertNull(AiCompletenessValidator.detectTruncationReason("هذا شرح مكتمل وواضح جداً.", "STOP"))
    }

    @Test
    fun nonRegression04_blockedSafetyStreamNeverRunsContinuationAndNeverSavedAsComplete() = runBlocking {
        val streamCalls = AtomicInteger(0)
        geminiHandler = { ex, _ ->
            streamCalls.incrementAndGet()
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                out.write("data: ${geminiSseChunk("Partial text before safety block", finishReason = "SAFETY")}\n\n".toByteArray())
                out.flush()
            }
        }

        val service = StudyAiService(
            providerApiKeysProvider = { ProviderApiKeys(geminiKey = "AIzaSafetyBlockKey12345") }
        )

        var caught: IncompleteStreamException? = null
        try {
            service.streamWithResilientFallback(
                selectedModel = GeminiModelOption.GEMINI_3_8_FLASH,
                pdfSources = emptyList(),
                pageSnapshots = emptyList(),
                textPrompt = "Safety blocked stream test",
                taskLabel = "SafetyNonRegression"
            ).toList()
            fail("Expected IncompleteStreamException on SAFETY finishReason")
        } catch (e: IncompleteStreamException) {
            caught = e
        }

        assertNotNull(caught)
        assertEquals("SAFETY", caught!!.reason)
        assertEquals("SAFETY block must NEVER run continuation passes", 1, streamCalls.get())
    }

    @Test
    fun nonRegression05_noSecretLeakageInDiagnosticsAndSseParserRecoversAfterCorruptFragment() = runBlocking {
        val secretKey = "AIzaSyULTRA_SECRET_DO_NOT_LEAK_99999"
        geminiHandler = { ex, _ ->
            // Echo secret in error body to verify redaction everywhere
            sendJson(ex, 401, """{"error":{"code":401,"message":"Rejected key=$secretKey in header"}}""")
        }

        var caught: Throwable? = null
        try {
            GeminiDirectRestClient.generateContent(
                apiKey = secretKey,
                modelCandidates = listOf("gemini-2.5-flash"),
                inlineParts = emptyList(),
                textPrompt = "Secret redaction test"
            )
            fail("Expected HTTP 401")
        } catch (e: Throwable) {
            caught = e
        }

        assertNotNull(caught)
        assertFalse("Exception message must never contain API key", caught!!.message.orEmpty().contains(secretKey))
        val traceDump = AiDiagnosticTraceLog.snapshot().joinToString("\n") { it.toString() }
        assertTrue("Expected trace entry recorded", traceDump.isNotBlank())
        assertFalse("Diagnostic trace log must never contain API key", traceDump.contains(secretKey))

        // Verify SseEventStreamParser recovers cleanly when a valid balanced JSON frame follows a broken fragment
        val brokenThenValid = (
            "data: {\"broken_unclosed\": true\n\n" +
                "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Recovered cleanly\"}]}}]}\n\n" +
                "data: [DONE]\n\n"
            ).toByteArray(Charsets.UTF_8)

        val events = mutableListOf<String>()
        val summary = SseEventStreamParser.readEventsDetailed(ByteArrayInputStream(brokenThenValid)) { ev ->
            events.add(ev.data)
        }
        assertTrue(summary.sawDone)
        assertFalse(summary.hadTruncatedJsonAtEof)
        assertEquals(1, events.size)
        assertTrue(events[0].contains("Recovered cleanly"))
    }
}
