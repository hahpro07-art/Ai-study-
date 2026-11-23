package com.example.data.ai

import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
import java.net.URL

private const val REST_TAG = "GeminiDirectRest"
private const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"

data class RestInlinePart(
    val mimeType: String,
    val bytes: ByteArray,
    val label: String? = null
)

data class RestUsage(
    val promptTokens: Int = 0,
    val outputTokens: Int = 0,
    val totalTokens: Int = 0
)

data class RestGenerateResult(
    val text: String,
    val modelUsed: String,
    val usage: RestUsage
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

    /**
     * Tests the user's Gemini API key by querying the available models endpoint.
     * Returns the list of available Gemini model IDs on success.
     */
    suspend fun testApiKey(apiKey: String): Result<List<String>> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("API key is empty"))
        }
        var conn: HttpURLConnection? = null
        try {
            val url = URL("$GEMINI_BASE_URL/models?pageSize=50")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("x-goog-api-key", cleanKey)
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            val body = readStreamText(if (code in 200..299) conn.inputStream else conn.errorStream)
            if (code !in 200..299) {
                val errMsg = parseErrorMessage(body, code)
                return@withContext Result.failure(GeminiApiHttpException(code, errMsg))
            }
            val root = JSONObject(body)
            val arr = root.optJSONArray("models") ?: JSONArray()
            val models = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name").removePrefix("models/")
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
            Result.success(models)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Candidate model IDs for a given GeminiModelOption on the direct Gemini REST API.
     * Tries the exact selected ID first, then falls back cleanly to standard public AI Studio model IDs
     * if the selected ID returns 404 Not Found on the user's API key.
     */
    private fun isFallbackableHttpStatus(code: Int): Boolean =
        code == 404 || code == 429 || code == 500 || code == 503

    fun candidateRestModels(option: GeminiModelOption): List<String> = when (option) {
        GeminiModelOption.GEMINI_3_8_FLASH -> listOf(
            GeminiModelOption.GEMINI_3_8_FLASH.modelId,
            GeminiModelOption.GEMINI_3_5_FLASH_LITE.modelId
        )
        GeminiModelOption.GEMINI_3_5_FLASH_LITE -> listOf(
            GeminiModelOption.GEMINI_3_5_FLASH_LITE.modelId,
            GeminiModelOption.GEMINI_3_8_FLASH.modelId
        )
        GeminiModelOption.GEMINI_4_ARGON -> listOf(
            GeminiModelOption.GEMINI_4_ARGON.modelId,
            GeminiModelOption.GEMINI_3_8_FLASH.modelId,
            GeminiModelOption.GEMINI_3_5_FLASH_LITE.modelId
        )
    }.distinct()

    suspend fun generateContent(
        apiKey: String,
        modelCandidates: List<String>,
        inlineParts: List<RestInlinePart>,
        textPrompt: String,
        responseSchemaKey: String? = null,
        readTimeoutMs: Int = 55_000
    ): RestGenerateResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        val requestBody = buildRequestBodyJson(inlineParts, textPrompt, responseSchemaKey).toString()

        var lastError: Throwable? = null
        for (modelId in modelCandidates) {
            var conn: HttpURLConnection? = null
            try {
                val url = URL("$GEMINI_BASE_URL/models/$modelId:generateContent")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 20_000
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
                    val httpEx = GeminiApiHttpException(code, errMsg)
                    lastError = httpEx
                    if (isFallbackableHttpStatus(code)) {
                        Log.w(REST_TAG, "Model $modelId returned HTTP $code on direct API key; falling back to next candidate...")
                        continue
                    }
                    throw httpEx
                }

                val root = JSONObject(body)
                val text = extractTextFromResponse(root)
                if (text.isBlank()) {
                    lastError = IllegalStateException("Gemini API returned an empty response for $modelId.")
                    continue
                }
                val usage = parseUsageMetadata(root.optJSONObject("usageMetadata"))
                return@withContext RestGenerateResult(text = text, modelUsed = modelId, usage = usage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: GeminiApiHttpException) {
                lastError = e
                if (!isFallbackableHttpStatus(e.statusCode)) throw e
            } catch (e: Exception) {
                lastError = e
                throw e
            } finally {
                conn?.disconnect()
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

    /**
     * Calls Gemini REST API requesting a binary response modality (e.g. AUDIO for Cloud TTS
     * or IMAGE for scientific illustration) and returns full diagnostic outcome (bytes + mimeType
     * or exact HTTP status code + error reason). Never logs the API key.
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
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext RestBinaryOutcome.Failure("Custom Gemini API key is empty")
        }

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
                if (!speechLanguageCode.isNullOrBlank()) {
                    speechCfg.put("languageCode", speechLanguageCode)
                }
                put("speechConfig", speechCfg)
            }
        }
        val textPartObj = JSONObject().put("text", textPrompt).apply {
            if (!speechStyle.isNullOrBlank()) {
                put("speechMetadata", JSONObject().put("style", speechStyle))
            }
        }
        val requestBody = JSONObject().apply {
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

        var lastFailure: RestBinaryOutcome.Failure? = null
        for (modelId in modelCandidates) {
            var conn: HttpURLConnection? = null
            try {
                val url = URL("$GEMINI_BASE_URL/models/$modelId:generateContent")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 20_000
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
                    Log.e(REST_TAG, "Binary modality $modelId failed ($errMsg)")
                    lastFailure = RestBinaryOutcome.Failure(
                        reason = errMsg,
                        httpStatusCode = code,
                        modelAttempted = modelId
                    )
                    if (isFallbackableHttpStatus(code)) continue
                    return@withContext lastFailure
                }
                val root = JSONObject(body)
                val candidates = root.optJSONArray("candidates")
                if (candidates == null || candidates.length() == 0) {
                    val msg = "Gemini REST ($modelId) returned no candidates"
                    Log.w(REST_TAG, msg)
                    lastFailure = RestBinaryOutcome.Failure(reason = msg, httpStatusCode = code, modelAttempted = modelId)
                    continue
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "${e.javaClass.simpleName}: ${e.localizedMessage ?: "network/IO error"}"
                Log.e(REST_TAG, "Binary modality $modelId error: $msg", e)
                lastFailure = RestBinaryOutcome.Failure(reason = msg, httpStatusCode = null, modelAttempted = modelId)
            } finally {
                conn?.disconnect()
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
        onCompleted: (modelUsed: String, usage: RestUsage) -> Unit
    ): Flow<String> = flow {
        val cleanKey = apiKey.trim()
        val requestBody = buildRequestBodyJson(inlineParts, textPrompt, responseSchemaKey = null).toString()

        var lastError: Throwable? = null
        var succeeded = false

        for (modelId in modelCandidates) {
            var conn: HttpURLConnection? = null
            val accumulated = StringBuilder()
            var latestUsage = RestUsage()

            try {
                val url = URL("$GEMINI_BASE_URL/models/$modelId:streamGenerateContent?alt=sse")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 20_000
                    readTimeout = 60_000
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Accept", "text/event-stream")
                    setRequestProperty("x-goog-api-key", cleanKey)
                }
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(requestBody)
                    writer.flush()
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    val errBody = readStreamText(conn.errorStream)
                    val errMsg = parseErrorMessage(errBody, code)
                    val httpEx = GeminiApiHttpException(code, errMsg)
                    lastError = httpEx
                    if (isFallbackableHttpStatus(code)) {
                        Log.w(REST_TAG, "Streaming model $modelId returned HTTP $code; trying next candidate...")
                        continue
                    }
                    throw httpEx
                }

                BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        val trimmed = line?.trim().orEmpty()
                        if (!trimmed.startsWith("data:")) continue
                        val jsonStr = trimmed.removePrefix("data:").trim()
                        if (jsonStr.isEmpty() || jsonStr == "[DONE]") continue
                        val chunkObj = runCatching { JSONObject(jsonStr) }.getOrNull() ?: continue
                        chunkObj.optJSONObject("usageMetadata")?.let {
                            latestUsage = parseUsageMetadata(it)
                        }
                        val piece = extractTextFromResponse(chunkObj)
                        if (piece.isNotEmpty()) {
                            accumulated.append(piece)
                            emit(accumulated.toString())
                        }
                    }
                }

                if (accumulated.isNotBlank()) {
                    onCompleted(modelId, latestUsage)
                    succeeded = true
                    break
                } else {
                    lastError = IllegalStateException("Empty streaming response from $modelId")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: GeminiApiHttpException) {
                lastError = e
                if (!isFallbackableHttpStatus(e.statusCode) || accumulated.isNotBlank()) throw e
            } catch (e: Exception) {
                lastError = e
                throw e
            } finally {
                conn?.disconnect()
            }
        }

        if (!succeeded) {
            throw lastError ?: IllegalStateException("Gemini API streaming failed.")
        }
    }.flowOn(Dispatchers.IO)

    private fun buildRequestBodyJson(
        inlineParts: List<RestInlinePart>,
        textPrompt: String,
        responseSchemaKey: String?
    ): JSONObject {
        val parts = JSONArray()
        inlineParts.forEach { part ->
            if (!part.label.isNullOrBlank()) {
                parts.put(JSONObject().put("text", part.label))
            }
            val b64 = Base64.encodeToString(part.bytes, Base64.NO_WRAP)
            parts.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", part.mimeType)
                        .put("data", b64)
                )
            )
        }
        parts.put(JSONObject().put("text", textPrompt))

        val contentObj = JSONObject()
            .put("role", "user")
            .put("parts", parts)

        val root = JSONObject().put("contents", JSONArray().put(contentObj))

        if (!responseSchemaKey.isNullOrBlank()) {
            val schemaJson = schemaJsonForKey(responseSchemaKey)
            val genConfig = JSONObject().put("responseMimeType", "application/json")
            if (schemaJson != null) {
                genConfig.put("responseSchema", schemaJson)
            }
            root.put("generationConfig", genConfig)
        }
        return root
    }

    private fun extractTextFromResponse(root: JSONObject): String {
        val candidates = root.optJSONArray("candidates") ?: return ""
        val first = candidates.optJSONObject(0) ?: return ""
        val content = first.optJSONObject("content") ?: return ""
        val parts = content.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            val text = part.optString("text", "")
            if (text.isNotEmpty()) sb.append(text)
        }
        return sb.toString()
    }

    private fun parseUsageMetadata(meta: JSONObject?): RestUsage {
        if (meta == null) return RestUsage()
        val prompt = meta.optInt("promptTokenCount", 0)
        val output = meta.optInt("candidatesTokenCount", 0)
        val total = meta.optInt("totalTokenCount", prompt + output)
        return RestUsage(promptTokens = prompt, outputTokens = output, totalTokens = total)
    }

    private fun parseErrorMessage(body: String, statusCode: Int): String {
        val parsed = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("")
        return if (parsed.isNotBlank()) "HTTP $statusCode: $parsed" else "HTTP $statusCode: Gemini API error"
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
