package com.example

import com.example.core.AiFallbackPolicy
import com.example.data.ai.AiErrorDiagnostics
import com.example.data.ai.AiInvalidJsonResponseException
import com.example.data.ai.AiNetworkErrorCategory
import com.example.data.ai.AiProvider
import com.example.data.ai.AiRetryPolicy
import com.example.data.ai.AiSecretRedactor
import com.example.data.ai.AiStreamingInterruptedException
import com.example.data.ai.ExternalAiProvidersClient
import com.example.data.ai.GeminiApiHttpException
import com.example.data.ai.GeminiDirectRestClient
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.ProviderChatMessage
import com.example.data.ai.RestInlinePart
import com.example.data.ai.SseEventStreamParser
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Comprehensive 17-scenario automated verification suite exercising the REAL HTTP,
 * JSON request builders, retry/backoff policy, error diagnostics, and SSE streaming pipeline
 * against an embedded local loopback `HttpServer` (127.0.0.1:ephemeral-port).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiNetworkingAndStreamingRecoveryTest {

    private lateinit var server: HttpServer
    private lateinit var baseUrl: String
    @Volatile
    private var handler: (HttpExchange, String) -> Unit = { ex, _ ->
        sendJson(ex, 404, """{"error":{"message":"unhandled mock path"}}""")
    }
    private val capturedRequests = CopyOnWriteArrayList<CapturedRequest>()

    private data class CapturedRequest(
        val path: String,
        val query: String?,
        val headers: Map<String, List<String>>,
        val body: String
    )

    @Before
    fun setUp() {
        AiFallbackPolicy.clearExhaustedModels()
        ExternalAiProvidersClient.clearTestingOverrides()
        GeminiDirectRestClient.clearTestingOverrides()
        AiRetryPolicy.backoffScaleForTesting = 0.02 // Fast deterministic backoff+jitter in tests
        capturedRequests.clear()

        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newCachedThreadPool()
        server.createContext("/") { exchange ->
            val body = exchange.requestBody.bufferedReader(Charsets.UTF_8).use { it.readText() }
            capturedRequests.add(
                CapturedRequest(
                    path = exchange.requestURI.path,
                    query = exchange.requestURI.query,
                    headers = exchange.requestHeaders.entries.associate { it.key.lowercase() to it.value.toList() },
                    body = body
                )
            )
            try {
                handler(exchange, body)
            } catch (_: Throwable) {
                runCatching { exchange.close() }
            }
        }
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}"

        GeminiDirectRestClient.baseUrlOverrideForTesting = baseUrl
        ExternalAiProvidersClient.baseUrlOverridesForTesting[AiProvider.GROQ] = baseUrl
        ExternalAiProvidersClient.baseUrlOverridesForTesting[AiProvider.OPENROUTER] = baseUrl
        ExternalAiProvidersClient.baseUrlOverridesForTesting[AiProvider.OPENAI] = baseUrl
        ExternalAiProvidersClient.baseUrlOverridesForTesting[AiProvider.DEEPSEEK] = baseUrl
        ExternalAiProvidersClient.baseUrlOverridesForTesting[AiProvider.ANTHROPIC] = baseUrl
    }

    @After
    fun tearDown() {
        runCatching { server.stop(0) }
        ExternalAiProvidersClient.clearTestingOverrides()
        GeminiDirectRestClient.clearTestingOverrides()
        AiFallbackPolicy.clearExhaustedModels()
        AiRetryPolicy.backoffScaleForTesting = 1.0
    }

    private fun sendJson(ex: HttpExchange, code: Int, json: String) {
        val bytes = json.toByteArray(Charsets.UTF_8)
        ex.responseHeaders.add("Content-Type", "application/json; charset=UTF-8")
        ex.sendResponseHeaders(code, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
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
            .put(
                "usage",
                JSONObject().put("prompt_tokens", 12).put("completion_tokens", 18).put("total_tokens", 30)
            )
            .toString()

    private fun geminiUnaryResponse(model: String, content: String): String =
        JSONObject()
            .put("modelVersion", model)
            .put(
                "candidates",
                JSONArray().put(
                    JSONObject()
                        .put("finishReason", "STOP")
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
                JSONObject().put("promptTokenCount", 10).put("candidatesTokenCount", 15).put("totalTokenCount", 25)
            )
            .toString()

    private fun anthropicUnaryResponse(model: String, content: String): String =
        JSONObject()
            .put("model", model)
            .put("stop_reason", "end_turn")
            .put(
                "content",
                JSONArray().put(JSONObject().put("type", "text").put("text", content))
            )
            .put("usage", JSONObject().put("input_tokens", 14).put("output_tokens", 20))
            .toString()

    // ── Scenario 1: Normal Text Request across ALL 6 Providers ───────────────────

    @Test
    fun scenario01_normalTextRequest_succeedsAcrossAllSixProviders() = runBlocking {
        handler = { ex, body ->
            val path = ex.requestURI.path
            when {
                path.contains(":generateContent") -> {
                    assertTrue(ex.requestHeaders.getFirst("x-goog-api-key") == "AIzaTestKey1234567890")
                    sendJson(ex, 200, geminiUnaryResponse("gemini-2.5-flash", "Gemini OK"))
                }
                path.endsWith("/messages") -> {
                    assertEquals("sk-ant-test-key-99999999", ex.requestHeaders.getFirst("x-api-key"))
                    assertEquals("2023-06-01", ex.requestHeaders.getFirst("anthropic-version"))
                    sendJson(ex, 200, anthropicUnaryResponse("claude-3-5-haiku-20241022", "Anthropic OK"))
                }
                path.endsWith("/chat/completions") -> {
                    val reqJson = JSONObject(body)
                    val model = reqJson.getString("model")
                    sendJson(ex, 200, openAiUnaryResponse(model, "Reply from $model"))
                }
                else -> sendJson(ex, 404, """{"error":{"message":"not found"}}""")
            }
        }

        val gem = GeminiDirectRestClient.generateContent(
            apiKey = "AIzaTestKey1234567890",
            modelCandidates = listOf("gemini-2.5-flash"),
            inlineParts = emptyList(),
            textPrompt = "Explain ATP synthesis."
        )
        assertEquals("Gemini OK", gem.text)

        val groq = ExternalAiProvidersClient.generateContent(
            provider = AiProvider.GROQ,
            rawApiKey = "gsk_testkey_1234567890",
            modelCandidates = listOf(GeminiModelOption.GROQ_LLAMA_3_3_70B.modelId),
            inlineParts = emptyList(),
            textPrompt = "Explain osmosis."
        )
        assertTrue(groq.text.contains("llama-3.3-70b-versatile"))

        val or = ExternalAiProvidersClient.generateContent(
            provider = AiProvider.OPENROUTER,
            rawApiKey = "sk-or-v1-testkey1234567890",
            modelCandidates = listOf(GeminiModelOption.OPENROUTER_FREE_AUTO.modelId),
            inlineParts = emptyList(),
            textPrompt = "Explain mitosis."
        )
        assertTrue(or.text.contains("openrouter/free"))
        assertTrue(capturedRequests.last().headers["http-referer"]?.firstOrNull() == "https://scholarai.app")

        val openai = ExternalAiProvidersClient.generateContent(
            provider = AiProvider.OPENAI,
            rawApiKey = "sk-proj-testkey1234567890",
            modelCandidates = listOf(GeminiModelOption.OPENAI_GPT_4O_MINI.modelId),
            inlineParts = emptyList(),
            textPrompt = "Explain gravity."
        )
        assertTrue(openai.text.contains("gpt-4o-mini"))

        val ds = ExternalAiProvidersClient.generateContent(
            provider = AiProvider.DEEPSEEK,
            rawApiKey = "sk-deepseektestkey1234567890",
            modelCandidates = listOf(GeminiModelOption.DEEPSEEK_CHAT.modelId),
            inlineParts = emptyList(),
            textPrompt = "Explain entropy."
        )
        assertTrue(ds.text.contains("deepseek-chat"))

        val claude = ExternalAiProvidersClient.generateContent(
            provider = AiProvider.ANTHROPIC,
            rawApiKey = "sk-ant-test-key-99999999",
            modelCandidates = listOf(GeminiModelOption.CLAUDE_3_5_HAIKU.modelId),
            inlineParts = emptyList(),
            textPrompt = "Explain DNA replication."
        )
        assertEquals("Anthropic OK", claude.text)
    }

    // ── Scenario 2: Long Request & Large Payload ─────────────────────────────────

    @Test
    fun scenario02_longRequest_transmitsFullPayloadCleanly() = runBlocking {
        val longPrompt = buildString {
            repeat(400) { i ->
                append("Paragraph $i: الخلية الحيوانية تحتوي على الميتوكوندريا المسؤولة عن إنتاج الطاقة ATP.\n")
            }
        }
        val expectedReply = "SUMMARY_START_" + "Detailed explanation. ".repeat(300) + "_SUMMARY_END"

        handler = { ex, body ->
            val req = JSONObject(body)
            val sentText = req.getJSONArray("messages").getJSONObject(0).getString("content")
            assertEquals(longPrompt.length, sentText.length)
            sendJson(ex, 200, openAiUnaryResponse("llama-3.3-70b-versatile", expectedReply))
        }

        val res = ExternalAiProvidersClient.generateContent(
            provider = AiProvider.GROQ,
            rawApiKey = "gsk_testkey_long_123456",
            modelCandidates = listOf("llama-3.3-70b-versatile"),
            inlineParts = emptyList(),
            textPrompt = longPrompt
        )
        assertEquals(expectedReply, res.text)
    }

    // ── Scenario 3: Streaming Response (Progressive + [DONE] + EOF without [DONE]) ─

    @Test
    fun scenario03_streamingResponse_emitsProgressivelyWithoutDuplicatesOrHang() = runBlocking {
        handler = { ex, body ->
            val req = JSONObject(body)
            assertTrue(req.getBoolean("stream"))
            // Groq must NOT send stream_options (fixes HTTP 400!)
            assertFalse(req.has("stream_options"))

            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                val frames = listOf(
                    ": OPENROUTER PROCESSING\n\n",
                    "data: {\"model\":\"llama-3.3-70b-versatile\",\"choices\":[{\"delta\":{\"content\":\"Step 1: \"}}]}\n\n",
                    "data: {\"choices\":[{\"delta\":{\"content\":\"Observe \"}}]}\n\n",
                    "data: {\"choices\":[{\"delta\":{}}]}\n\n", // empty chunk ignored safely
                    "data: {\"choices\":[{\"delta\":{\"content\":\"the result.\"},\"finish_reason\":\"stop\"}]}\n\n",
                    "data: [DONE]\n\n"
                )
                for (frame in frames) {
                    out.write(frame.toByteArray(Charsets.UTF_8))
                    out.flush()
                    Thread.sleep(15)
                }
            }
        }

        var completedModel = ""
        var completedFinish = ""
        val emissions = ExternalAiProvidersClient.streamGenerateContent(
            provider = AiProvider.GROQ,
            rawApiKey = "gsk_stream_test_1234567890",
            modelCandidates = listOf("llama-3.3-70b-versatile"),
            inlineParts = emptyList(),
            textPrompt = "Stream test"
        ) { model, usage ->
            completedModel = model
            completedFinish = usage.finishReason
        }.toList()

        assertEquals(listOf("Step 1: ", "Step 1: Observe ", "Step 1: Observe the result."), emissions)
        assertEquals("llama-3.3-70b-versatile", completedModel)
        assertEquals("STOP", completedFinish)

        // Also verify stream ending cleanly at EOF WITHOUT [DONE] sentinel
        handler = { ex, _ ->
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                val noDone = "data: {\"choices\":[{\"delta\":{\"content\":\"Clean EOF response.\"}}]}\n"
                out.write(noDone.toByteArray(Charsets.UTF_8))
                out.flush()
            }
        }
        val eofEmissions = ExternalAiProvidersClient.streamGenerateContent(
            provider = AiProvider.OPENROUTER,
            rawApiKey = "sk-or-v1-eof-test-123456",
            modelCandidates = listOf("openrouter/free"),
            inlineParts = emptyList(),
            textPrompt = "EOF test"
        ) { _, _ -> }.toList()
        assertEquals(listOf("Clean EOF response."), eofEmissions)
    }

    // ── Scenario 4: Arabic UTF-8 Streaming + Split Multi-Byte & Fragmented JSON ──

    @Test
    fun scenario04_arabicStreaming_handlesSplitUtf8AndFragmentedJsonFlawlessly() = runBlocking {
        val fullArabic = "التنفس الخلوي هو العملية التي تُحوّل فيها الخلايا الجلوكوز إلى طاقة كيميائية (ATP) داخل الميتوكوندريا."
        val part1 = fullArabic.substring(0, 34)
        val part2 = fullArabic.substring(34, 68)
        val part3 = fullArabic.substring(68)

        handler = { ex, _ ->
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                // Chunk 1: split right in the middle of a multi-byte UTF-8 Arabic character!
                val c1Bytes = ("data: " + JSONObject().put(
                    "candidates",
                    JSONArray().put(
                        JSONObject().put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", part1))))
                    )
                ).toString() + "\n\n").toByteArray(Charsets.UTF_8)
                val splitIdx = c1Bytes.size / 2
                out.write(c1Bytes, 0, splitIdx)
                out.flush()
                Thread.sleep(15)
                out.write(c1Bytes, splitIdx, c1Bytes.size - splitIdx)
                out.flush()

                // Chunk 2: fragmented JSON split across TWO consecutive `data:` lines!
                val c2Json = JSONObject().put(
                    "candidates",
                    JSONArray().put(
                        JSONObject().put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", part2))))
                    )
                ).toString()
                val mid = c2Json.length / 2
                out.write("data: ${c2Json.substring(0, mid)}\n".toByteArray(Charsets.UTF_8))
                out.flush()
                Thread.sleep(15)
                out.write("data: ${c2Json.substring(mid)}\n\n".toByteArray(Charsets.UTF_8))
                out.flush()

                // Chunk 3: final chunk with finishReason
                val c3Json = JSONObject().put(
                    "candidates",
                    JSONArray().put(
                        JSONObject()
                            .put("finishReason", "STOP")
                            .put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", part3))))
                    )
                ).toString()
                out.write("data: $c3Json\n\n".toByteArray(Charsets.UTF_8))
                out.flush()
            }
        }

        val emissions = GeminiDirectRestClient.streamGenerateContent(
            apiKey = "AIzaArabicStreamKey12345",
            modelCandidates = listOf("gemini-2.5-flash"),
            inlineParts = emptyList(),
            textPrompt = "اشرح التنفس الخلوي"
        ) { _, _ -> }.toList()

        assertEquals(3, emissions.size)
        assertEquals(fullArabic, emissions.last())
        assertFalse("Must have zero UTF-8 replacement characters", emissions.last().contains('\uFFFD'))
    }

    // ── Scenario 5: Mid-Stream Disconnect Preserves Valid Partial Response ───────

    @Test
    fun scenario05_midStreamDisconnect_preservesValidPartialText() = runBlocking {
        val partialDeliveredLatch = java.util.concurrent.CountDownLatch(1)
        handler = { ex, _ ->
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                out.write("data: {\"choices\":[{\"delta\":{\"content\":\"الجزء الأول من الشرح \"}}]}\n\n".toByteArray(Charsets.UTF_8))
                out.flush()
                out.write("data: {\"choices\":[{\"delta\":{\"content\":\"مهم جداً.\"}}]}\n\n".toByteArray(Charsets.UTF_8))
                out.flush()
                // Wait until the collector has drained the partial chunks before injecting mid-stream error,
                // avoiding flowOn(Dispatchers.IO) channel-cancellation race on slower CI runners.
                partialDeliveredLatch.await(3, java.util.concurrent.TimeUnit.SECONDS)
                // Provider emits an in-stream server error mid-generation!
                out.write("data: {\"error\":{\"message\":\"Upstream stream reset\",\"code\":500}}\n\n".toByteArray(Charsets.UTF_8))
                out.flush()
            }
        }

        val receivedChunks = mutableListOf<String>()
        var caughtInterrupted: AiStreamingInterruptedException? = null
        try {
            ExternalAiProvidersClient.streamGenerateContent(
                provider = AiProvider.OPENROUTER,
                rawApiKey = "sk-or-v1-midstream-123456",
                modelCandidates = listOf("openrouter/free"),
                inlineParts = emptyList(),
                textPrompt = "Explain photosynthesis"
            ) { _, _ -> }.collect { chunk ->
                receivedChunks.add(chunk)
                if (chunk == "الجزء الأول من الشرح مهم جداً.") {
                    partialDeliveredLatch.countDown()
                }
            }
        } catch (e: AiStreamingInterruptedException) {
            caughtInterrupted = e
        }

        assertNotNull("Expected AiStreamingInterruptedException preserving partial text", caughtInterrupted)
        assertEquals("الجزء الأول من الشرح مهم جداً.", caughtInterrupted!!.partialText)
        assertTrue("Collector should have received partial chunks before disconnect", receivedChunks.isNotEmpty())
        assertEquals("الجزء الأول من الشرح مهم جداً.", receivedChunks.last())
        val diag = AiErrorDiagnostics.classify(caughtInterrupted)
        assertEquals(AiNetworkErrorCategory.STREAMING_INTERRUPTED, diag.category)
    }

    // ── Scenario 6: HTTP 400 (Recoverable Schema Fallback + Permanent No-Retry) ─

    @Test
    fun scenario06_http400_recoversFromUnsupportedFieldAndStopsOnPermanentBadRequest() = runBlocking {
        // 6a) Recoverable HTTP 400: server rejects `stream_options` on OpenAI -> client retries without it and succeeds!
        val openaiCalls = AtomicInteger(0)
        handler = { ex, body ->
            val attempt = openaiCalls.incrementAndGet()
            val req = JSONObject(body)
            if (req.has("stream_options")) {
                sendJson(ex, 400, """{"error":{"message":"Unknown parameter: stream_options"}}""")
            } else {
                ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
                ex.sendResponseHeaders(200, 0)
                ex.responseBody.use { out ->
                    out.write("data: {\"choices\":[{\"delta\":{\"content\":\"Recovered after 400 (attempt $attempt)\"},\"finish_reason\":\"stop\"}]}\n\n".toByteArray())
                    out.write("data: [DONE]\n\n".toByteArray())
                }
            }
        }

        val recovered = ExternalAiProvidersClient.streamGenerateContent(
            provider = AiProvider.OPENAI,
            rawApiKey = "sk-proj-400recovery-12345",
            modelCandidates = listOf("gpt-4o-mini"),
            inlineParts = emptyList(),
            textPrompt = "Test 400 fallback"
        ) { _, _ -> }.toList()

        assertEquals(2, openaiCalls.get())
        assertEquals("Recovered after 400 (attempt 2)", recovered.last())

        // 6b) Permanent HTTP 400 on Groq plain text -> must NOT loop over backup keys or retry indefinitely
        val permanent400Calls = AtomicInteger(0)
        handler = { ex, _ ->
            permanent400Calls.incrementAndGet()
            sendJson(ex, 400, """{"error":{"message":"Invalid request body syntax"}}""")
        }

        var caught400: GeminiApiHttpException? = null
        try {
            ExternalAiProvidersClient.generateContent(
                provider = AiProvider.GROQ,
                rawApiKey = "gsk_key1_1234567890,gsk_key2_1234567890",
                modelCandidates = listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant"),
                inlineParts = emptyList(),
                textPrompt = "Bad payload test",
                expectJson = false
            )
            fail("Expected HTTP 400 exception")
        } catch (e: GeminiApiHttpException) {
            caught400 = e
        }
        assertEquals(400, caught400!!.statusCode)
        assertEquals("Permanent HTTP 400 must fail immediately without cascading keys/models", 1, permanent400Calls.get())
        assertEquals(AiNetworkErrorCategory.HTTP_400_INVALID_REQUEST, AiErrorDiagnostics.classify(caught400).category)
    }

    // ── Scenario 7: HTTP 401 (No Retry + Secret Redaction) ──────────────────────

    @Test
    fun scenario07_http401_doesNotRetryAndRedactsApiKeyFromErrors() = runBlocking {
        val secretKey = "gsk_SUPER_SECRET_LIVE_KEY_987654321"
        val calls = AtomicInteger(0)
        handler = { ex, _ ->
            calls.incrementAndGet()
            // Simulate a misbehaving proxy echoing the secret key back in the 401 error body!
            sendJson(ex, 401, """{"error":{"message":"Invalid API key provided: Bearer $secretKey"}}""")
        }

        var caught401: GeminiApiHttpException? = null
        try {
            ExternalAiProvidersClient.generateContent(
                provider = AiProvider.GROQ,
                rawApiKey = secretKey,
                modelCandidates = listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant"),
                inlineParts = emptyList(),
                textPrompt = "Auth test"
            )
            fail("Expected HTTP 401")
        } catch (e: GeminiApiHttpException) {
            caught401 = e
        }

        assertEquals(401, caught401!!.statusCode)
        assertEquals("HTTP 401 with single key must NOT retry", 1, calls.get())
        assertFalse("Secret key must NEVER appear in exception message", caught401.message.contains(secretKey))
        val diag = AiErrorDiagnostics.classify(caught401, AiProvider.GROQ)
        assertEquals(AiNetworkErrorCategory.HTTP_401_AUTH_FAILURE, diag.category)
        assertFalse(diag.isRetryable)
        assertFalse(diag.redactedTechnicalDetail.contains(secretKey))
    }

    // ── Scenario 8: HTTP 429 Rate Limit Cascades to Next Healthy Model ──────────

    @Test
    fun scenario08_http429_marksExhaustedAndCascadesToNextModel() = runBlocking {
        val requestedModels = CopyOnWriteArrayList<String>()
        handler = { ex, body ->
            val model = JSONObject(body).getString("model")
            requestedModels.add(model)
            if (model == "llama-3.3-70b-versatile") {
                sendJson(ex, 429, """{"error":{"message":"Rate limit reached. Please retry in 30s"}}""")
            } else {
                sendJson(ex, 200, openAiUnaryResponse(model, "Cascaded OK on $model"))
            }
        }

        val res = ExternalAiProvidersClient.generateContent(
            provider = AiProvider.GROQ,
            rawApiKey = "gsk_429test_1234567890",
            modelCandidates = listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant"),
            inlineParts = emptyList(),
            textPrompt = "Quota cascade test"
        )
        assertEquals("Cascaded OK on llama-3.1-8b-instant", res.text)
        assertTrue(res.wasFallback)
        assertEquals(listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant"), requestedModels)
    }

    // ── Scenario 9: HTTP 500 Bounded Exponential Backoff + Jitter Recovery ───────

    @Test
    fun scenario09_http500_retriesWithBoundedBackoffAndRecovers() = runBlocking {
        val attempts = AtomicInteger(0)
        handler = { ex, _ ->
            val n = attempts.incrementAndGet()
            if (n <= 2) {
                sendJson(ex, 500, """{"error":{"message":"Internal server error #$n"}}""")
            } else {
                sendJson(ex, 200, openAiUnaryResponse("llama-3.3-70b-versatile", "Recovered on attempt $n"))
            }
        }

        val res = ExternalAiProvidersClient.generateContent(
            provider = AiProvider.GROQ,
            rawApiKey = "gsk_500retry_1234567890",
            modelCandidates = listOf("llama-3.3-70b-versatile"),
            inlineParts = emptyList(),
            textPrompt = "500 recovery test"
        )
        assertEquals(3, attempts.get())
        assertEquals("Recovered on attempt 3", res.text)

        // Verify bounded cap when HTTP 500 never recovers (1 initial + 2 retries = 3 total attempts)
        val persistent500 = AtomicInteger(0)
        handler = { ex, _ ->
            persistent500.incrementAndGet()
            sendJson(ex, 500, """{"error":{"message":"Persistent 500 outage"}}""")
        }
        try {
            ExternalAiProvidersClient.generateContent(
                provider = AiProvider.GROQ,
                rawApiKey = "gsk_500bounded_1234567890",
                modelCandidates = listOf("llama-3.3-70b-versatile"),
                inlineParts = emptyList(),
                textPrompt = "Persistent 500 test"
            )
            fail("Expected HTTP 500")
        } catch (e: GeminiApiHttpException) {
            assertEquals(500, e.statusCode)
            assertEquals(AiNetworkErrorCategory.HTTP_500_INTERNAL_SERVER_ERROR, AiErrorDiagnostics.classify(e).category)
        }
        assertEquals(1 + AiRetryPolicy.DEFAULT_MAX_TRANSIENT_RETRIES, persistent500.get())
    }

    // ── Scenario 10: HTTP 503 Overload Backoff + Failover ────────────────────────

    @Test
    fun scenario10_http503_backsOffAndFailsOverToBackupModel() = runBlocking {
        val attemptsByModel = CopyOnWriteArrayList<String>()
        handler = { ex, _ ->
            val path = ex.requestURI.path
            when {
                path.contains("gemini-2.5-pro") -> {
                    attemptsByModel.add("gemini-2.5-pro")
                    sendJson(ex, 503, """{"error":{"message":"Service temporarily overloaded"}}""")
                }
                else -> {
                    attemptsByModel.add("gemini-2.5-flash")
                    sendJson(ex, 200, geminiUnaryResponse("gemini-2.5-flash", "Backup Flash OK"))
                }
            }
        }

        val res = GeminiDirectRestClient.generateContent(
            apiKey = "AIza503TestKey123456789",
            modelCandidates = listOf("gemini-2.5-pro", "gemini-2.5-flash"),
            inlineParts = emptyList(),
            textPrompt = "503 failover test"
        )
        assertEquals("Backup Flash OK", res.text)
        assertTrue(res.wasFallback)
        assertTrue(attemptsByModel.count { it == "gemini-2.5-pro" } == 2) // 1 initial + 1 jittered retry
        assertTrue(attemptsByModel.contains("gemini-2.5-flash"))
    }

    // ── Scenario 11: Read Timeout Detection & Diagnostic Classification ──────────

    @Test
    fun scenario11_readTimeout_triggersCleanTimeoutDiagnosticAndRecoversOnFallback() = runBlocking {
        val callCount = AtomicInteger(0)
        handler = { ex, _ ->
            val n = callCount.incrementAndGet()
            if (n == 1) {
                Thread.sleep(2_300) // Exceeds 1500ms test read timeout
                sendJson(ex, 200, openAiUnaryResponse("llama-3.3-70b-versatile", "Too late"))
            } else {
                sendJson(ex, 200, openAiUnaryResponse("llama-3.3-70b-versatile", "Fast retry succeeded"))
            }
        }

        val res = ExternalAiProvidersClient.generateContent(
            provider = AiProvider.GROQ,
            rawApiKey = "gsk_timeout_test_123456",
            modelCandidates = listOf("llama-3.3-70b-versatile"),
            inlineParts = emptyList(),
            textPrompt = "Timeout recovery test",
            readTimeoutMs = 1_500
        )
        assertEquals("Fast retry succeeded", res.text)
        assertEquals(2, callCount.get())
    }

    // ── Scenario 12: Cancellation Mid-Stream Cleans Up Immediately ───────────────

    @Test
    fun scenario12_cancellationMidStream_stopsImmediatelyWithoutHanging() = runBlocking {
        handler = { ex, _ ->
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                for (i in 1..20) {
                    out.write("data: {\"choices\":[{\"delta\":{\"content\":\"chunk$i \"}}]}\n\n".toByteArray())
                    out.flush()
                    Thread.sleep(150)
                }
                out.write("data: [DONE]\n\n".toByteArray())
            }
        }

        val received = CopyOnWriteArrayList<String>()
        var cancelledCleanly = false
        val startedAt = System.currentTimeMillis()
        val job = launch(Dispatchers.IO) {
            try {
                ExternalAiProvidersClient.streamGenerateContent(
                    provider = AiProvider.OPENAI,
                    rawApiKey = "sk-proj-canceltest-12345",
                    modelCandidates = listOf("gpt-4o-mini"),
                    inlineParts = emptyList(),
                    textPrompt = "Cancel mid-stream test"
                ) { _, _ -> }.collect { partial ->
                    received.add(partial)
                    if (received.size >= 2) {
                        cancel("User tapped stop")
                    }
                }
            } catch (_: CancellationException) {
                cancelledCleanly = true
            }
        }
        job.join()
        val elapsedMs = System.currentTimeMillis() - startedAt

        assertTrue("Expected coroutine to cancel cleanly", cancelledCleanly)
        assertTrue("Expected at least 2 chunks before cancel", received.size >= 2)
        assertTrue("Cancel must abort quickly without waiting for all 20 chunks (${elapsedMs}ms)", elapsedMs < 2_000L)
    }

    // ── Scenario 13: Switching Models Mid-Session ────────────────────────────────

    @Test
    fun scenario13_switchingModelsMidSession_routesEachRequestToSelectedModel() = runBlocking {
        handler = { ex, body ->
            val model = JSONObject(body).getString("model")
            sendJson(ex, 200, openAiUnaryResponse(model, "Answered by $model"))
        }

        val r1 = ExternalAiProvidersClient.generateContent(
            provider = AiProvider.GROQ,
            rawApiKey = "gsk_switchmodel_123456",
            modelCandidates = listOf(GeminiModelOption.GROQ_LLAMA_3_3_70B.modelId),
            inlineParts = emptyList(),
            textPrompt = "Question 1"
        )
        val r2 = ExternalAiProvidersClient.generateContent(
            provider = AiProvider.GROQ,
            rawApiKey = "gsk_switchmodel_123456",
            modelCandidates = listOf(GeminiModelOption.GROQ_LLAMA_3_1_8B.modelId),
            inlineParts = emptyList(),
            textPrompt = "Question 2"
        )

        assertEquals(GeminiModelOption.GROQ_LLAMA_3_3_70B.modelId, r1.modelUsed)
        assertEquals(GeminiModelOption.GROQ_LLAMA_3_1_8B.modelId, r2.modelUsed)
    }

    // ── Scenario 14: Switching Providers Mid-Session ─────────────────────────────

    @Test
    fun scenario14_switchingProviders_usesDistinctProtocolsAndAuthHeaders() = runBlocking {
        handler = { ex, body ->
            when {
                ex.requestURI.path.contains(":generateContent") ->
                    sendJson(ex, 200, geminiUnaryResponse("gemini-2.5-flash", "From Gemini"))
                ex.requestURI.path.endsWith("/messages") ->
                    sendJson(ex, 200, anthropicUnaryResponse("claude-sonnet-4-20250514", "From Anthropic"))
                else -> {
                    val m = JSONObject(body).getString("model")
                    sendJson(ex, 200, openAiUnaryResponse(m, "From $m"))
                }
            }
        }

        val g = GeminiDirectRestClient.generateContent("AIzaSwitch1234567890", listOf("gemini-2.5-flash"), emptyList(), "Hi")
        val q = ExternalAiProvidersClient.generateContent(AiProvider.GROQ, "gsk_switch_123456", listOf("llama-3.3-70b-versatile"), emptyList(), "Hi")
        val r = ExternalAiProvidersClient.generateContent(AiProvider.OPENROUTER, "sk-or-v1-switch-123456", listOf("openrouter/free"), emptyList(), "Hi")
        val c = ExternalAiProvidersClient.generateContent(AiProvider.ANTHROPIC, "sk-ant-switch-123456", listOf("claude-sonnet-4-20250514"), emptyList(), "Hi")

        assertEquals("From Gemini", g.text)
        assertEquals("From llama-3.3-70b-versatile", q.text)
        assertEquals("From openrouter/free", r.text)
        assertEquals("From Anthropic", c.text)
    }

    // ── Scenario 15: Concurrent Requests (Zero Race Conditions) ──────────────────

    @Test
    fun scenario15_concurrentRequests_maintainStrictIsolationWithZeroCrossContamination() = runBlocking {
        handler = { ex, body ->
            Thread.sleep((10..50).random().toLong())
            if (ex.requestURI.path.contains(":generateContent")) {
                val prompt = JSONObject(body)
                    .getJSONArray("contents").getJSONObject(0)
                    .getJSONArray("parts").getJSONObject(0).getString("text")
                sendJson(ex, 200, geminiUnaryResponse("gemini-2.5-flash", "ECHO:$prompt"))
            } else {
                val req = JSONObject(body)
                val prompt = req.getJSONArray("messages").getJSONObject(0).getString("content")
                sendJson(ex, 200, openAiUnaryResponse(req.getString("model"), "ECHO:$prompt"))
            }
        }

        val results = (1..6).map { idx ->
            async(Dispatchers.IO) {
                val tag = "CONCURRENT_REQ_$idx"
                val text = if (idx % 2 == 0) {
                    GeminiDirectRestClient.generateContent(
                        apiKey = "AIzaConcurrentKey123456",
                        modelCandidates = listOf("gemini-2.5-flash"),
                        inlineParts = emptyList(),
                        textPrompt = tag
                    ).text
                } else {
                    ExternalAiProvidersClient.generateContent(
                        provider = AiProvider.GROQ,
                        rawApiKey = "gsk_concurrent_123456",
                        modelCandidates = listOf("llama-3.3-70b-versatile"),
                        inlineParts = emptyList(),
                        textPrompt = tag
                    ).text
                }
                tag to text
            }
        }.awaitAll()

        results.forEach { (tag, reply) ->
            assertEquals("ECHO:$tag", reply)
        }
    }

    // ── Scenario 16: PDF & Multimodal Image Payload Compatibility ────────────────

    @Test
    fun scenario16_pdfAndImageMultimodal_buildsProviderSpecificValidPayloads() {
        val pdfPart = RestInlinePart("application/pdf", "%PDF-1.4 fake bytes".toByteArray(), "Lecture 1")
        val imgPart = RestInlinePart("image/jpg", byteArrayOf(1, 2, 3, 4), "Page 1")

        // Gemini: supports BOTH inline PDF + normalized image/jpeg
        val gemBody = GeminiDirectRestClient.buildRequestBodyJson(
            inlineParts = listOf(pdfPart, imgPart),
            textPrompt = "Summarize this lecture",
            useJsonMimeType = false
        )
        val gemParts = gemBody.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        val gemMimes = (0 until gemParts.length())
            .mapNotNull { gemParts.optJSONObject(it)?.optJSONObject("inlineData")?.optString("mimeType") }
        assertTrue(gemMimes.contains("application/pdf"))
        assertTrue(gemMimes.contains("image/jpeg")) // normalized from image/jpg!

        // Anthropic: native `document` block for PDF + `image` block for JPEG
        val anthBody = JSONObject(
            ExternalAiProvidersClient.buildAnthropicPayload(
                modelId = GeminiModelOption.CLAUDE_SONNET_4.modelId,
                inlineParts = listOf(pdfPart, imgPart),
                textPrompt = "", // blank prompt sanitized!
                stream = false,
                maxOutputTokens = 4096
            )
        )
        val anthContent = anthBody.getJSONArray("messages").getJSONObject(0).getJSONArray("content")
        val anthTypes = (0 until anthContent.length()).mapNotNull { anthContent.optJSONObject(it)?.optString("type") }
        assertTrue(anthTypes.contains("document"))
        assertTrue(anthTypes.contains("image"))
        assertTrue(anthContent.toString().contains("Analyze the attached content"))

        // Groq Vision model: attaches image_url, safely strips unsupported raw PDF bytes
        val groqVision = JSONObject(
            ExternalAiProvidersClient.buildOpenAiCompatiblePayload(
                provider = AiProvider.GROQ,
                modelId = GeminiModelOption.GROQ_LLAMA_4_SCOUT.modelId,
                inlineParts = listOf(pdfPart, imgPart),
                textPrompt = "Read page 1",
                stream = true,
                maxOutputTokens = 4096
            )
        )
        val groqContent = groqVision.getJSONArray("messages").getJSONObject(0).getJSONArray("content")
        val groqUrls = (0 until groqContent.length())
            .mapNotNull { groqContent.optJSONObject(it)?.optJSONObject("image_url")?.optString("url") }
        assertTrue(groqUrls.any { it.startsWith("data:image/jpeg;base64,") })
        assertFalse(groqUrls.any { it.contains("application/pdf") })
        assertFalse("Groq streaming must omit stream_options", groqVision.has("stream_options"))

        // DeepSeek text-only model: strips binary parts cleanly into plain text content (no HTTP 400!)
        val dsPayload = JSONObject(
            ExternalAiProvidersClient.buildOpenAiCompatiblePayload(
                provider = AiProvider.DEEPSEEK,
                modelId = GeminiModelOption.DEEPSEEK_CHAT.modelId,
                inlineParts = listOf(pdfPart, imgPart),
                textPrompt = "Explain chapter 2",
                stream = false,
                maxOutputTokens = 4096
            )
        )
        assertEquals("Explain chapter 2", dsPayload.getJSONArray("messages").getJSONObject(0).getString("content"))
    }

    // ── Scenario 17: Continuing a Prior Conversation (Multi-Turn History) ────────

    @Test
    fun scenario17_multiTurnConversation_preservesHistoryAndSystemPromptPerProvider() = runBlocking {
        val history = listOf(
            ProviderChatMessage("user", "ما هو قانون أوم؟"),
            ProviderChatMessage("assistant", "قانون أوم هو V = I × R."),
            ProviderChatMessage("user", "أعطني مثالاً عددياً")
        )

        handler = { ex, body ->
            val req = JSONObject(body)
            if (ex.requestURI.path.endsWith("/messages")) {
                assertEquals("You are ScholarAI tutor.", req.getString("system"))
                val msgs = req.getJSONArray("messages")
                // Last history turn was "user", so Anthropic builder merges consecutive user turns to avoid HTTP 400!
                assertEquals("user", msgs.getJSONObject(0).getString("role"))
                assertEquals("assistant", msgs.getJSONObject(1).getString("role"))
                assertEquals("user", msgs.getJSONObject(2).getString("role"))
                sendJson(ex, 200, anthropicUnaryResponse("claude-3-5-haiku-20241022", "Anthropic multi-turn OK"))
            } else {
                val msgs = req.getJSONArray("messages")
                assertEquals("system", msgs.getJSONObject(0).getString("role"))
                assertEquals("user", msgs.getJSONObject(1).getString("role"))
                assertEquals("assistant", msgs.getJSONObject(2).getString("role"))
                assertEquals("user", msgs.getJSONObject(3).getString("role"))
                assertEquals("user", msgs.getJSONObject(4).getString("role"))
                sendJson(ex, 200, openAiUnaryResponse("llama-3.3-70b-versatile", "OpenAI multi-turn OK"))
            }
        }

        val groqTurn = ExternalAiProvidersClient.generateContent(
            provider = AiProvider.GROQ,
            rawApiKey = "gsk_history_1234567890",
            modelCandidates = listOf("llama-3.3-70b-versatile"),
            inlineParts = emptyList(),
            textPrompt = "وماذا لو كانت المقاومة 5 أوم؟",
            systemInstruction = "You are ScholarAI tutor.",
            conversationHistory = history
        )
        assertEquals("OpenAI multi-turn OK", groqTurn.text)

        val claudeTurn = ExternalAiProvidersClient.generateContent(
            provider = AiProvider.ANTHROPIC,
            rawApiKey = "sk-ant-history-1234567890",
            modelCandidates = listOf("claude-3-5-haiku-20241022"),
            inlineParts = emptyList(),
            textPrompt = "وماذا لو كانت المقاومة 5 أوم؟",
            systemInstruction = "You are ScholarAI tutor.",
            conversationHistory = history
        )
        assertEquals("Anthropic multi-turn OK", claudeTurn.text)
    }

    // ── Bonus: Full Error Diagnostics Taxonomy, Redaction & Invalid JSON ─────────

    @Test
    fun diagnostics_classifiesAll15CategoriesAndRedactsEverySecretPattern() = runBlocking {
        val codes = mapOf(
            400 to AiNetworkErrorCategory.HTTP_400_INVALID_REQUEST,
            401 to AiNetworkErrorCategory.HTTP_401_AUTH_FAILURE,
            403 to AiNetworkErrorCategory.HTTP_403_PERMISSION_DENIED,
            404 to AiNetworkErrorCategory.HTTP_404_NOT_FOUND,
            408 to AiNetworkErrorCategory.HTTP_408_REQUEST_TIMEOUT,
            413 to AiNetworkErrorCategory.HTTP_413_PAYLOAD_TOO_LARGE,
            429 to AiNetworkErrorCategory.HTTP_429_RATE_LIMIT,
            500 to AiNetworkErrorCategory.HTTP_500_INTERNAL_SERVER_ERROR,
            502 to AiNetworkErrorCategory.HTTP_502_BAD_GATEWAY,
            503 to AiNetworkErrorCategory.HTTP_503_SERVICE_UNAVAILABLE,
            504 to AiNetworkErrorCategory.HTTP_504_GATEWAY_TIMEOUT
        )
        codes.forEach { (code, expected) ->
            val diag = AiErrorDiagnostics.classify(GeminiApiHttpException(code, "HTTP $code error"), AiProvider.GROQ)
            assertEquals("Status $code mismatch", expected, diag.category)
            assertTrue(diag.userMessageAr.isNotBlank())
            assertTrue(diag.userMessageEn.isNotBlank())
        }

        assertEquals(
            AiNetworkErrorCategory.INVALID_JSON_RESPONSE,
            AiErrorDiagnostics.classify(AiInvalidJsonResponseException(AiProvider.OPENAI, "gpt-4o", "<html>bad</html>")).category
        )
        assertEquals(
            AiNetworkErrorCategory.NETWORK_UNAVAILABLE,
            AiErrorDiagnostics.classify(java.net.UnknownHostException("api.groq.com")).category
        )
        assertEquals(
            AiNetworkErrorCategory.UNKNOWN_PROVIDER_ERROR,
            AiErrorDiagnostics.classify(IllegalStateException("mystery")).category
        )

        val leaked = "Authorization: Bearer sk-proj-SECRET1234567890 x-goog-api-key=AIzaSySecretKey123456789 gsk_MyGroqKey99999999 sk-or-v1-OpenRouter99999999"
        val redacted = AiSecretRedactor.redact(leaked)
        assertFalse(redacted.contains("SECRET1234567890"))
        assertFalse(redacted.contains("AIzaSySecretKey"))
        assertFalse(redacted.contains("gsk_MyGroqKey"))
        assertFalse(redacted.contains("sk-or-v1-OpenRouter"))

        // Verify SseEventStreamParser stops immediately on [DONE] and parses multi-line SSE cleanly
        val rawSse = "event: content_block_delta\ndata: {\"a\":1,\ndata: \"b\":\"مرحباً\"}\n\ndata: [DONE]\ndata: {\"should_not_emit\":true}\n\n"
        val parsed = mutableListOf<String>()
        val sawDone = SseEventStreamParser.readEvents(ByteArrayInputStream(rawSse.toByteArray(Charsets.UTF_8))) { evt ->
            parsed.add("${evt.eventType}|${evt.data}")
        }
        assertTrue(sawDone)
        assertEquals(1, parsed.size)
        assertTrue(parsed.first().contains("content_block_delta"))
        assertTrue(parsed.first().contains("مرحباً"))
    }
}
