package com.example.experimental.providers

import com.example.experimental.config.ExperimentalConfig
import com.example.experimental.config.ExperimentalModelRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Pluggable HTTP transport for [OllamaProvider] so unit tests can verify full request/response,
 * streaming, timeout, and error recovery without requiring a live background Ollama daemon.
 */
fun interface ExperimentalHttpTransport {
    fun execute(request: ExperimentalHttpRequest): ExperimentalHttpResponse
}

data class ExperimentalHttpRequest(
    val url: String,
    val method: String,
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
    val connectTimeoutMs: Int = 5_000,
    val readTimeoutMs: Int = 45_000
)

data class ExperimentalHttpResponse(
    val statusCode: Int,
    val body: String,
    val errorMessage: String? = null
)

object DefaultUrlConnectionTransport : ExperimentalHttpTransport {
    override fun execute(request: ExperimentalHttpRequest): ExperimentalHttpResponse {
        val connection = (URL(request.url).openConnection() as HttpURLConnection).apply {
            requestMethod = request.method
            connectTimeout = request.connectTimeoutMs
            readTimeout = request.readTimeoutMs
            doInput = true
            for ((k, v) in request.headers) {
                setRequestProperty(k, v)
            }
        }
        return try {
            if (request.body != null && (request.method == "POST" || request.method == "PUT")) {
                connection.doOutput = true
                OutputStreamWriter(connection.outputStream, StandardCharsets.UTF_8).use { writer ->
                    writer.write(request.body)
                    writer.flush()
                }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.let { input ->
                BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { it.readText() }
            } ?: ""
            ExperimentalHttpResponse(statusCode = code, body = responseText)
        } finally {
            connection.disconnect()
        }
    }
}

/**
 * Local Ollama Inference Provider (`/api/chat`, `/api/tags`, `/api/embeddings`).
 *
 * Supports Qwen 2.5, Gemma 2, and Microsoft Phi-3.5 / Phi-4 running locally with zero paid API keys.
 */
class OllamaProvider(
    private val configProvider: () -> ExperimentalConfig = { ExperimentalConfig.DEFAULT },
    private val transport: ExperimentalHttpTransport = DefaultUrlConnectionTransport
) : ExperimentalAIProvider {

    override val providerId: String = ExperimentalConfig.PROVIDER_OLLAMA

    override suspend fun generate(request: ExperimentalAIRequest): ExperimentalAIResponse =
        withContext(Dispatchers.IO) {
            val config = configProvider()
            val baseUrl = config.ollamaBaseUrl.trimEnd('/')
            val permission = config.isEndpointPermitted(
                url = baseUrl,
                includesDocumentContent = request.contextPassages.isNotEmpty()
            )
            if (!permission.allowed) {
                throw IllegalStateException("OllamaProvider blocked: ${permission.reason}")
            }

            val startNs = System.nanoTime()
            val resolvedTag = ExperimentalModelRegistry.findById(request.modelId)?.ollamaTag
                ?: request.modelId

            val payload = buildChatJsonPayload(request, resolvedTag, stream = false)
            val httpResponse = transport.execute(
                ExperimentalHttpRequest(
                    url = "$baseUrl/api/chat",
                    method = "POST",
                    headers = mapOf("Content-Type" to "application/json; charset=utf-8"),
                    body = payload,
                    connectTimeoutMs = config.connectTimeoutMs,
                    readTimeoutMs = request.timeoutMs.coerceAtLeast(1_000)
                )
            )

            if (httpResponse.statusCode !in 200..299) {
                throw RuntimeException(
                    "Ollama HTTP ${httpResponse.statusCode}: ${httpResponse.body.take(280)}"
                )
            }

            val content = ExperimentalJsonHelper.extractOllamaContent(httpResponse.body)
            if (content.isEmpty()) {
                throw RuntimeException("Ollama returned an empty response body.")
            }

            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            val promptEvalCount = ExperimentalJsonHelper.extractIntField(
                httpResponse.body,
                "prompt_eval_count",
                estimateTokens(request.prompt)
            )
            val evalCount = ExperimentalJsonHelper.extractIntField(
                httpResponse.body,
                "eval_count",
                estimateTokens(content)
            )

            ExperimentalAIResponse(
                providerId = providerId,
                modelId = request.modelId,
                text = content,
                latencyMs = latencyMs,
                promptTokensEstimate = promptEvalCount,
                completionTokensEstimate = evalCount
            )
        }

    override fun stream(request: ExperimentalAIRequest): Flow<ExperimentalAIStreamChunk> = flow {
        val config = configProvider()
        val baseUrl = config.ollamaBaseUrl.trimEnd('/')
        val permission = config.isEndpointPermitted(
            url = baseUrl,
            includesDocumentContent = request.contextPassages.isNotEmpty()
        )
        if (!permission.allowed) {
            throw IllegalStateException("OllamaProvider stream blocked: ${permission.reason}")
        }

        val startNs = System.nanoTime()
        val resolvedTag = ExperimentalModelRegistry.findById(request.modelId)?.ollamaTag
            ?: request.modelId
        val payload = buildChatJsonPayload(request, resolvedTag, stream = true)

        val httpResponse = transport.execute(
            ExperimentalHttpRequest(
                url = "$baseUrl/api/chat",
                method = "POST",
                headers = mapOf("Content-Type" to "application/json; charset=utf-8"),
                body = payload,
                connectTimeoutMs = config.connectTimeoutMs,
                readTimeoutMs = request.timeoutMs.coerceAtLeast(1_000)
            )
        )

        if (httpResponse.statusCode !in 200..299) {
            throw RuntimeException("Ollama stream HTTP ${httpResponse.statusCode}: ${httpResponse.body.take(240)}")
        }

        val lines = httpResponse.body.lines().filter { it.isNotBlank() }
        for ((index, line) in lines.withIndex()) {
            val delta = ExperimentalJsonHelper.extractOllamaContent(line)
            val done = ExperimentalJsonHelper.extractBooleanField(line, "done", index == lines.lastIndex)
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            emit(
                ExperimentalAIStreamChunk(
                    providerId = providerId,
                    modelId = request.modelId,
                    deltaText = delta,
                    isDone = done,
                    latencyMs = elapsedMs
                )
            )
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun healthCheck(): ExperimentalModelHealth = withContext(Dispatchers.IO) {
        val config = configProvider()
        val baseUrl = config.ollamaBaseUrl.trimEnd('/')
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
                    url = "$baseUrl/api/tags",
                    method = "GET",
                    connectTimeoutMs = config.connectTimeoutMs,
                    readTimeoutMs = 4_000
                )
            )
            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            if (response.statusCode in 200..299) {
                val names = ExperimentalJsonHelper.extractAllStringValues(response.body, "name")
                ExperimentalModelHealth(
                    providerId = providerId,
                    endpoint = baseUrl,
                    status = ExperimentalHealthStatus.HEALTHY,
                    availableModels = names,
                    latencyMs = latencyMs,
                    message = "Ollama daemon online (${names.size} local models installed)."
                )
            } else {
                ExperimentalModelHealth(
                    providerId = providerId,
                    endpoint = baseUrl,
                    status = ExperimentalHealthStatus.UNAVAILABLE,
                    latencyMs = latencyMs,
                    message = "Ollama responded with HTTP ${response.statusCode}."
                )
            }
        } catch (e: Exception) {
            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            ExperimentalModelHealth(
                providerId = providerId,
                endpoint = baseUrl,
                status = ExperimentalHealthStatus.UNAVAILABLE,
                latencyMs = latencyMs,
                message = "Ollama daemon unreachable at $baseUrl (${e.javaClass.simpleName}: ${e.message})."
            )
        }
    }

    override fun getCapabilities(): ExperimentalModelCapabilities {
        return ExperimentalModelCapabilities(
            providerId = providerId,
            displayName = "Ollama Local Inference Runtime (Qwen / Gemma / Phi)",
            supportsTextGeneration = true,
            supportsQuestionAnswering = true,
            supportsSummarization = true,
            supportsScientificExplanation = true,
            supportsStructuredOutput = true,
            supportsStreaming = true,
            supportsEmbeddings = true,
            requiresNetworkDaemon = true,
            isZeroMandatoryCost = true,
            supportedModelFamilies = listOf("Qwen 2.5", "Gemma 2", "Phi-3.5 / Phi-4")
        )
    }

    private fun buildChatJsonPayload(
        request: ExperimentalAIRequest,
        resolvedTag: String,
        stream: Boolean
    ): String {
        val messages = mutableListOf<Pair<String, String>>()
        if (request.systemInstruction.isNotBlank()) {
            messages.add("system" to request.systemInstruction)
        }
        for (historyMsg in request.conversationHistory) {
            messages.add(historyMsg.role to historyMsg.content)
        }
        messages.add("user" to request.prompt)

        val messagesJson = messages.joinToString(",") { (role, content) ->
            """{"role":${ExperimentalJsonHelper.quote(role)},"content":${ExperimentalJsonHelper.quote(content)}}"""
        }
        val formatPart = if (request.requireStructuredJson) ""","format":"json"""" else ""
        return """{"model":${ExperimentalJsonHelper.quote(resolvedTag)},"messages":[$messagesJson],"stream":$stream,"options":{"temperature":${request.temperature},"num_predict":${request.maxTokens}}$formatPart}"""
    }

    private fun estimateTokens(text: String): Int = (text.length / 4).coerceAtLeast(1)
}

/**
 * Pure Kotlin JSON helper that does not depend on Android framework `org.json.*` stubs,
 * ensuring 100% compatibility in both Android runtime and pure JVM unit tests.
 */
object ExperimentalJsonHelper {
    private val stringFieldCache = java.util.concurrent.ConcurrentHashMap<String, Regex>()
    private val intFieldCache = java.util.concurrent.ConcurrentHashMap<String, Regex>()
    private val boolFieldCache = java.util.concurrent.ConcurrentHashMap<String, Regex>()

    fun quote(value: String): String {
        val sb = StringBuilder(value.length + 8)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }

    fun unescape(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length) {
                when (val next = raw[i + 1]) {
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    '/' -> sb.append('/')
                    else -> sb.append(next)
                }
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    fun extractStringField(json: String, fieldName: String, default: String = ""): String {
        val regex = stringFieldCache.getOrPut(fieldName) {
            Regex(""""${Regex.escape(fieldName)}"\s*:\s*"((?:\\.|[^"\\])*)"""")
        }
        val match = regex.find(json) ?: return default
        return unescape(match.groupValues[1])
    }

    fun extractAllStringValues(json: String, fieldName: String): List<String> {
        val regex = stringFieldCache.getOrPut(fieldName) {
            Regex(""""${Regex.escape(fieldName)}"\s*:\s*"((?:\\.|[^"\\])*)"""")
        }
        return regex.findAll(json).map { unescape(it.groupValues[1]) }.filter { it.isNotBlank() }.toList()
    }

    fun extractIntField(json: String, fieldName: String, default: Int = 0): Int {
        val regex = intFieldCache.getOrPut(fieldName) {
            Regex(""""${Regex.escape(fieldName)}"\s*:\s*(-?\d+)""")
        }
        return regex.find(json)?.groupValues?.get(1)?.toIntOrNull() ?: default
    }

    fun extractBooleanField(json: String, fieldName: String, default: Boolean = false): Boolean {
        val regex = boolFieldCache.getOrPut(fieldName) {
            Regex(""""${Regex.escape(fieldName)}"\s*:\s*(true|false)""", RegexOption.IGNORE_CASE)
        }
        return regex.find(json)?.groupValues?.get(1)?.lowercase()?.toBooleanStrictOrNull() ?: default
    }

    fun extractOllamaContent(json: String): String {
        val content = extractStringField(json, "content")
        if (content.isNotEmpty()) return content
        return extractStringField(json, "response")
    }
}

