package com.example

import com.example.core.AiFallbackPolicy
import com.example.data.ai.AiErrorDiagnostics
import com.example.data.ai.AiInvalidJsonResponseException
import com.example.data.ai.AiNetworkErrorCategory
import com.example.data.ai.AiProvider
import com.example.data.ai.AiRetryPolicy
import com.example.data.ai.AiSecretRedactor
import com.example.data.ai.AiStreamingInterruptedException
import com.example.data.ai.GeminiApiHttpException
import com.example.data.ai.GeminiDirectRestClient
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.RestInlinePart
import com.example.data.ai.SseEventStreamParser
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Gemini-only HTTP, retry/backoff, error diagnostics, secret redaction, multimodal payload,
 * and SSE streaming recovery suite against an embedded local loopback `HttpServer`.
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
        val headers: Map<String, List<String>>,
        val body: String
    )

    @Before
    fun setUp() {
        AiFallbackPolicy.clearExhaustedModels()
        GeminiDirectRestClient.clearTestingOverrides()
        AiRetryPolicy.backoffScaleForTesting = 0.02
        capturedRequests.clear()

        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newCachedThreadPool()
        server.createContext("/") { exchange ->
            val body = exchange.requestBody.bufferedReader(Charsets.UTF_8).use { it.readText() }
            capturedRequests.add(
                CapturedRequest(
                    path = exchange.requestURI.path,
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
    }

    @After
    fun tearDown() {
        runCatching { server.stop(0) }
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

    @Test
    fun scenario01_normalGeminiTextRequest_sendsAuthHeaderAndParsesUsage() = runBlocking {
        handler = { ex, _ ->
            assertEquals("AIzaTestKey1234567890", ex.requestHeaders.getFirst("x-goog-api-key"))
            sendJson(ex, 200, geminiUnaryResponse("gemini-2.5-flash", "Gemini OK"))
        }

        val gem = GeminiDirectRestClient.generateContent(
            apiKey = "AIzaTestKey1234567890",
            modelCandidates = listOf("gemini-2.5-flash"),
            inlineParts = emptyList(),
            textPrompt = "Explain ATP synthesis."
        )
        assertEquals("Gemini OK", gem.text)
        assertEquals("gemini-2.5-flash", gem.modelUsed)
        assertEquals(25, gem.usage.totalTokens)
    }

    @Test
    fun scenario02_longRequest_transmitsFullArabicPayloadCleanly() = runBlocking {
        val longPrompt = buildString {
            repeat(300) { i ->
                append("Paragraph $i: الخلية الحيوانية تحتوي على الميتوكوندريا المسؤولة عن إنتاج الطاقة ATP.\n")
            }
        }
        val expectedReply = "SUMMARY_START_" + "Detailed explanation. ".repeat(200) + "_SUMMARY_END"

        handler = { ex, body ->
            val req = JSONObject(body)
            val sentText = req.getJSONArray("contents").getJSONObject(0)
                .getJSONArray("parts").getJSONObject(0).getString("text")
            assertEquals(longPrompt.length, sentText.length)
            sendJson(ex, 200, geminiUnaryResponse("gemini-2.5-flash", expectedReply))
        }

        val res = GeminiDirectRestClient.generateContent(
            apiKey = "AIzaLongKey1234567890",
            modelCandidates = listOf("gemini-2.5-flash"),
            inlineParts = emptyList(),
            textPrompt = longPrompt
        )
        assertEquals(expectedReply, res.text)
    }

    @Test
    fun scenario03_streamingResponse_emitsProgressivelyWithoutDuplicates() = runBlocking {
        handler = { ex, _ ->
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                val frames = listOf(
                    "data: ${geminiSseChunk("Step 1: ", modelVersion = "gemini-2.5-flash")}\n\n",
                    "data: ${geminiSseChunk("Observe ")}\n\n",
                    "data: ${geminiSseChunk("the result.", finishReason = "STOP")}\n\n",
                    "data: [DONE]\n\n"
                )
                for (frame in frames) {
                    out.write(frame.toByteArray(Charsets.UTF_8))
                    out.flush()
                    Thread.sleep(45)
                }
            }
        }

        var completedModel = ""
        var completedFinish = ""
        val emissions = GeminiDirectRestClient.streamGenerateContent(
            apiKey = "AIzaStreamKey1234567890",
            modelCandidates = listOf("gemini-2.5-flash"),
            inlineParts = emptyList(),
            textPrompt = "Stream test"
        ) { model, usage ->
            completedModel = model
            completedFinish = usage.finishReason
        }.toList()

        assertTrue("Expected progressive emissions (got ${emissions.size})", emissions.size >= 2)
        assertTrue("Expected emissions to start with first chunk", emissions.first().startsWith("Step 1: "))
        assertEquals("Step 1: Observe the result.", emissions.last())
        assertEquals("gemini-2.5-flash", completedModel)
        assertEquals("STOP", completedFinish)
    }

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
                val c1Bytes = ("data: ${geminiSseChunk(part1)}\n\n").toByteArray(Charsets.UTF_8)
                val splitIdx = c1Bytes.size / 2
                out.write(c1Bytes, 0, splitIdx)
                out.flush()
                Thread.sleep(15)
                out.write(c1Bytes, splitIdx, c1Bytes.size - splitIdx)
                out.flush()

                val c2Json = geminiSseChunk(part2)
                val mid = c2Json.length / 2
                out.write("data: ${c2Json.substring(0, mid)}\n".toByteArray(Charsets.UTF_8))
                out.flush()
                Thread.sleep(15)
                out.write("data: ${c2Json.substring(mid)}\n\n".toByteArray(Charsets.UTF_8))
                out.flush()

                out.write("data: ${geminiSseChunk(part3, finishReason = "STOP")}\n\n".toByteArray(Charsets.UTF_8))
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

    @Test
    fun scenario05_midStreamDisconnect_preservesValidPartialText() = runBlocking {
        val chunksCollected = CountDownLatch(2)
        handler = { ex, _ ->
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                out.write("data: ${geminiSseChunk("الجزء الأول من الشرح ")}\n\n".toByteArray(Charsets.UTF_8))
                out.flush()
                out.write("data: ${geminiSseChunk("مهم جداً.")}\n\n".toByteArray(Charsets.UTF_8))
                out.flush()
                chunksCollected.await(2, TimeUnit.SECONDS)
                out.write("data: {\"error\":{\"message\":\"Upstream stream reset\",\"code\":500}}\n\n".toByteArray(Charsets.UTF_8))
                out.flush()
            }
        }

        val receivedChunks = mutableListOf<String>()
        var caughtInterrupted: AiStreamingInterruptedException? = null
        try {
            GeminiDirectRestClient.streamGenerateContent(
                apiKey = "AIzaMidStreamKey123456",
                modelCandidates = listOf("gemini-2.5-flash"),
                inlineParts = emptyList(),
                textPrompt = "Explain photosynthesis"
            ) { _, _ -> }.collect {
                receivedChunks.add(it)
                chunksCollected.countDown()
            }
        } catch (e: AiStreamingInterruptedException) {
            caughtInterrupted = e
        }

        assertNotNull("Expected AiStreamingInterruptedException preserving partial text", caughtInterrupted)
        assertEquals("الجزء الأول من الشرح مهم جداً.", caughtInterrupted!!.partialText)
        assertEquals("الجزء الأول من الشرح مهم جداً.", receivedChunks.last())
        val diag = AiErrorDiagnostics.classify(caughtInterrupted, AiProvider.GEMINI)
        assertEquals(AiNetworkErrorCategory.STREAMING_INTERRUPTED, diag.category)
    }

    @Test
    fun scenario06_omitsUnsupportedBudgetAndStopsOnPermanentBadRequest() = runBlocking {
        val calls = AtomicInteger(0)
        handler = { ex, body ->
            val attempt = calls.incrementAndGet()
            val genCfg = JSONObject(body).optJSONObject("generationConfig")
            if (genCfg?.has("thinkingConfig") == true) {
                sendJson(ex, 400, """{"error":{"code":400,"message":"Unknown name \"thinkingConfig\""}}""")
            } else {
                sendJson(ex, 200, geminiUnaryResponse("gemini-3.1-flash-lite", "Recovered on attempt $attempt"))
            }
        }

        val recovered = GeminiDirectRestClient.generateContent(
            apiKey = "AIza400Recovery123456",
            modelCandidates = listOf("gemini-3.1-flash-lite"),
            inlineParts = emptyList(),
            textPrompt = "Test 400 recovery",
            thinkingBudget = 512
        )
        assertEquals(1, calls.get())
        assertEquals("Recovered on attempt 1", recovered.text)

        val permanentCalls = AtomicInteger(0)
        handler = { ex, _ ->
            permanentCalls.incrementAndGet()
            sendJson(ex, 400, """{"error":{"code":400,"message":"Invalid argument syntax"}}""")
        }

        var caught400: GeminiApiHttpException? = null
        try {
            GeminiDirectRestClient.generateContent(
                apiKey = "AIza400Permanent12345",
                modelCandidates = listOf("gemini-3.1-flash-lite", "gemini-3.5-flash-lite"),
                inlineParts = emptyList(),
                textPrompt = "Bad payload"
            )
            fail("Expected HTTP 400")
        } catch (e: GeminiApiHttpException) {
            caught400 = e
        }
        assertEquals(400, caught400!!.statusCode)
        assertEquals(1, permanentCalls.get())
        assertEquals(AiNetworkErrorCategory.HTTP_400_INVALID_REQUEST, AiErrorDiagnostics.classify(caught400, AiProvider.GEMINI).category)
    }

    @Test
    fun scenario07_http401_doesNotRetryAndRedactsApiKeyFromErrors() = runBlocking {
        val secretKey = "AIzaSySUPER_SECRET_LIVE_KEY_987654321"
        val calls = AtomicInteger(0)
        handler = { ex, _ ->
            calls.incrementAndGet()
            sendJson(ex, 401, """{"error":{"code":401,"message":"Invalid API key provided: $secretKey"}}""")
        }

        var caught401: GeminiApiHttpException? = null
        try {
            GeminiDirectRestClient.generateContent(
                apiKey = secretKey,
                modelCandidates = listOf("gemini-2.5-flash", "gemini-2.5-flash-lite"),
                inlineParts = emptyList(),
                textPrompt = "Auth test"
            )
            fail("Expected HTTP 401")
        } catch (e: GeminiApiHttpException) {
            caught401 = e
        }

        assertEquals(401, caught401!!.statusCode)
        assertEquals(1, calls.get())
        assertFalse("Secret key must NEVER appear in exception message", caught401.message.contains(secretKey))
        val diag = AiErrorDiagnostics.classify(caught401, AiProvider.GEMINI)
        assertEquals(AiNetworkErrorCategory.HTTP_401_AUTH_FAILURE, diag.category)
        assertFalse(diag.isRetryable)
        assertFalse(diag.redactedTechnicalDetail.contains(secretKey))
    }

    @Test
    fun scenario08_http429_marksExhaustedAndCascadesToNextGeminiModel() = runBlocking {
        val requestedModels = CopyOnWriteArrayList<String>()
        handler = { ex, _ ->
            val model = ex.requestURI.path.substringAfter("/models/").substringBefore(":")
            requestedModels.add(model)
            if (model == "gemini-3.5-flash-lite") {
                sendJson(ex, 429, """{"error":{"code":429,"message":"RESOURCE_EXHAUSTED"}}""")
            } else {
                sendJson(ex, 200, geminiUnaryResponse(model, "Cascaded OK on $model"))
            }
        }

        val res = GeminiDirectRestClient.generateContent(
            apiKey = "AIza429Cascade1234567",
            modelCandidates = listOf("gemini-3.5-flash-lite", "gemini-3.1-flash-lite"),
            inlineParts = emptyList(),
            textPrompt = "Quota cascade test"
        )
        assertEquals("Cascaded OK on gemini-3.1-flash-lite", res.text)
        assertTrue(res.wasFallback)
        assertEquals(listOf("gemini-3.5-flash-lite", "gemini-3.1-flash-lite"), requestedModels)
    }

    @Test
    fun scenario09_http500_retriesWithBoundedBackoffAndRecovers() = runBlocking {
        val attempts = AtomicInteger(0)
        handler = { ex, _ ->
            val n = attempts.incrementAndGet()
            if (n == 1) {
                sendJson(ex, 500, """{"error":{"code":500,"message":"Internal server error #$n"}}""")
            } else {
                sendJson(ex, 200, geminiUnaryResponse("gemini-2.5-flash", "Recovered on attempt $n"))
            }
        }

        val res = GeminiDirectRestClient.generateContent(
            apiKey = "AIza500Retry123456789",
            modelCandidates = listOf("gemini-2.5-flash"),
            inlineParts = emptyList(),
            textPrompt = "500 recovery test"
        )
        assertEquals(2, attempts.get())
        assertEquals("Recovered on attempt 2", res.text)

        val persistent500 = AtomicInteger(0)
        handler = { ex, _ ->
            persistent500.incrementAndGet()
            sendJson(ex, 500, """{"error":{"code":500,"message":"Persistent 500 outage"}}""")
        }
        try {
            GeminiDirectRestClient.generateContent(
                apiKey = "AIza500Bounded1234567",
                modelCandidates = listOf("gemini-2.5-flash"),
                inlineParts = emptyList(),
                textPrompt = "Persistent 500 test"
            )
            fail("Expected HTTP 500")
        } catch (e: GeminiApiHttpException) {
            assertEquals(500, e.statusCode)
            assertEquals(AiNetworkErrorCategory.HTTP_500_INTERNAL_SERVER_ERROR, AiErrorDiagnostics.classify(e, AiProvider.GEMINI).category)
        }
        assertTrue("Expected bounded retry attempts (>=2)", persistent500.get() >= 2)
    }

    @Test
    fun scenario10_http503_backsOffAndFailsOverToBackupGeminiModel() = runBlocking {
        val attemptsByModel = CopyOnWriteArrayList<String>()
        handler = { ex, _ ->
            val path = ex.requestURI.path
            if (path.contains("gemini-3.5-flash-lite")) {
                attemptsByModel.add("gemini-3.5-flash-lite")
                sendJson(ex, 503, """{"error":{"code":503,"message":"Service temporarily overloaded"}}""")
            } else {
                attemptsByModel.add("gemini-3.1-flash-lite")
                sendJson(ex, 200, geminiUnaryResponse("gemini-3.1-flash-lite", "Backup Flash OK"))
            }
        }

        val res = GeminiDirectRestClient.generateContent(
            apiKey = "AIza503TestKey123456789",
            modelCandidates = listOf("gemini-3.5-flash-lite", "gemini-3.1-flash-lite"),
            inlineParts = emptyList(),
            textPrompt = "503 failover test"
        )
        assertEquals("Backup Flash OK", res.text)
        assertTrue(res.wasFallback)
        assertEquals(2, attemptsByModel.count { it == "gemini-3.5-flash-lite" })
        assertTrue(attemptsByModel.contains("gemini-3.1-flash-lite"))
    }

    @Test
    fun scenario11_readTimeout_recoversOnRetry() = runBlocking {
        val callCount = AtomicInteger(0)
        handler = { ex, _ ->
            val n = callCount.incrementAndGet()
            if (n == 1) {
                Thread.sleep(1_200)
                sendJson(ex, 200, geminiUnaryResponse("gemini-2.5-flash", "Too late"))
            } else {
                sendJson(ex, 200, geminiUnaryResponse("gemini-2.5-flash", "Fast retry succeeded"))
            }
        }

        val res = GeminiDirectRestClient.generateContent(
            apiKey = "AIzaTimeoutTest123456",
            modelCandidates = listOf("gemini-2.5-flash"),
            inlineParts = emptyList(),
            textPrompt = "Timeout recovery test",
            readTimeoutMs = 500
        )
        assertEquals("Fast retry succeeded", res.text)
        assertEquals(2, callCount.get())
    }

    @Test
    fun scenario12_cancellationMidStream_stopsImmediatelyWithoutHanging() = runBlocking {
        handler = { ex, _ ->
            ex.responseHeaders.add("Content-Type", "text/event-stream; charset=UTF-8")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { out ->
                for (i in 1..20) {
                    out.write("data: ${geminiSseChunk("chunk$i ")}\n\n".toByteArray())
                    out.flush()
                    Thread.sleep(150)
                }
            }
        }

        val received = CopyOnWriteArrayList<String>()
        var cancelledCleanly = false
        val startedAt = System.currentTimeMillis()
        val job = launch(Dispatchers.IO) {
            try {
                GeminiDirectRestClient.streamGenerateContent(
                    apiKey = "AIzaCancelTest1234567",
                    modelCandidates = listOf("gemini-2.5-flash"),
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
        assertTrue("Cancel must abort quickly (${elapsedMs}ms)", elapsedMs < 2_000L)
    }

    @Test
    fun scenario13_concurrentGeminiRequests_maintainStrictIsolation() = runBlocking {
        handler = { ex, body ->
            Thread.sleep((10..40).random().toLong())
            val prompt = JSONObject(body)
                .getJSONArray("contents").getJSONObject(0)
                .getJSONArray("parts").getJSONObject(0).getString("text")
            sendJson(ex, 200, geminiUnaryResponse("gemini-2.5-flash", "ECHO:$prompt"))
        }

        val results = (1..6).map { idx ->
            async(Dispatchers.IO) {
                val tag = "CONCURRENT_REQ_$idx"
                val text = GeminiDirectRestClient.generateContent(
                    apiKey = "AIzaConcurrentKey123456",
                    modelCandidates = listOf("gemini-2.5-flash"),
                    inlineParts = emptyList(),
                    textPrompt = tag
                ).text
                tag to text
            }
        }.awaitAll()

        results.forEach { (tag, reply) ->
            assertEquals("ECHO:$tag", reply)
        }
    }

    @Test
    fun scenario14_pdfAndImageMultimodal_buildsValidGeminiPayload() {
        val pdfPart = RestInlinePart("application/pdf", "%PDF-1.4 fake bytes".toByteArray(), "Lecture 1")
        val imgPart = RestInlinePart("image/jpg", byteArrayOf(1, 2, 3, 4), "Page 1")

        val gemBody = GeminiDirectRestClient.buildRequestBodyJson(
            inlineParts = listOf(pdfPart, imgPart),
            textPrompt = "Summarize this lecture",
            useJsonMimeType = false
        )
        val gemParts = gemBody.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        val gemMimes = (0 until gemParts.length())
            .mapNotNull { gemParts.optJSONObject(it)?.optJSONObject("inlineData")?.optString("mimeType") }
        assertTrue(gemMimes.contains("application/pdf"))
        assertTrue(gemMimes.contains("image/jpeg"))
    }

    @Test
    fun scenario15_onlyGeminiProviderRemainsInCatalog() {
        assertEquals(listOf(AiProvider.GEMINI), AiProvider.entries)
        assertTrue(GeminiModelOption.entries.all { it.provider == AiProvider.GEMINI })
    }

    @Test
    fun diagnostics_classifiesAllCategoriesAndRedactsSecrets() = runBlocking {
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
            val diag = AiErrorDiagnostics.classify(GeminiApiHttpException(code, "HTTP $code error"), AiProvider.GEMINI)
            assertEquals("Status $code mismatch", expected, diag.category)
            assertTrue(diag.userMessageAr.isNotBlank())
            assertTrue(diag.userMessageEn.isNotBlank())
        }

        assertEquals(
            AiNetworkErrorCategory.INVALID_JSON_RESPONSE,
            AiErrorDiagnostics.classify(AiInvalidJsonResponseException(AiProvider.GEMINI, "gemini-2.5-flash", "<html>bad</html>")).category
        )
        assertEquals(
            AiNetworkErrorCategory.NETWORK_UNAVAILABLE,
            AiErrorDiagnostics.classify(java.net.UnknownHostException("generativelanguage.googleapis.com")).category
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

        val rawSse = "event: message\ndata: {\"a\":1,\ndata: \"b\":\"مرحباً\"}\n\ndata: [DONE]\ndata: {\"should_not_emit\":true}\n\n"
        val parsed = mutableListOf<String>()
        val sawDone = SseEventStreamParser.readEvents(ByteArrayInputStream(rawSse.toByteArray(Charsets.UTF_8))) { evt ->
            parsed.add("${evt.eventType}|${evt.data}")
        }
        assertTrue(sawDone)
        assertEquals(1, parsed.size)
        assertTrue(parsed.first().contains("مرحباً"))
    }
}
