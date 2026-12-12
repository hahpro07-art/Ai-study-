package com.example.data.ai

import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

private const val BAIDU_OCR_TAG = "BaiduUnlimitedOcr"

/**
 * Distinct failure taxonomy for Baidu Unlimited-OCR 2 API responses.
 * Strictly separates quota exhaustion (triggers Gemini fallback) from rate-limiting / transient
 * network issues (retry Baidu with backoff) and authentication errors.
 */
enum class BaiduOcrErrorKind {
    QUOTA_EXHAUSTED,
    RATE_LIMITED,
    AUTH_OR_CONFIG_ERROR,
    PAYLOAD_OR_FORMAT_ERROR,
    TRANSIENT_SERVER_OR_NETWORK
}

class BaiduOcrException(
    val kind: BaiduOcrErrorKind,
    val httpStatus: Int,
    val providerErrorCode: String,
    val retryAfterMs: Long? = null,
    val uncertainOutcome: Boolean = false,
    message: String,
    cause: Throwable? = null
) : IOException(AiSecretRedactor.redact(message), cause)

/**
 * Runtime configuration for Baidu Unlimited-OCR 2.
 *
 * Security model:
 * - Production mode: set [proxyEndpointUrl] to your authenticated backend proxy (`https://...`);
 *   the app authenticates using the signed-in user's Firebase Auth ID token and NO Baidu secret
 *   exists on the client.
 * - Prototype / AI Studio Secrets mode: configure `BAIDU_OCR_API_KEY` via AI Studio Secrets / `.env`
 *   (injected via `BuildConfig`, never hardcoded in source, never exposed to UI).
 */
data class BaiduUnlimitedOcrConfig(
    val directEndpointUrl: String = DEFAULT_OFFICIAL_ENDPOINT,
    val proxyEndpointUrl: String = BuildConfig.BAIDU_OCR_PROXY_URL.trim(),
    val apiKey: String = BuildConfig.BAIDU_OCR_API_KEY.trim(),
    val modelId: String = OFFICIAL_MODEL_ID,
    val configuredMonthlyQuotaPages: Int? = BuildConfig.BAIDU_OCR_MONTHLY_QUOTA.trim().toIntOrNull()?.takeIf { it > 0 },
    val firebaseIdTokenProvider: (suspend () -> String?)? = null
) {
    val isProxyConfigured: Boolean
        get() = proxyEndpointUrl.startsWith("https://", ignoreCase = true) ||
            proxyEndpointUrl.startsWith("http://127.0.0.1", ignoreCase = true) ||
            proxyEndpointUrl.startsWith("http://localhost", ignoreCase = true)

    val isDirectKeyConfigured: Boolean
        get() = apiKey.isNotBlank() &&
            !apiKey.equals("BAIDU_OCR_API_KEY_DEFAULT_VALUE", ignoreCase = true) &&
            !apiKey.startsWith("YOUR_", ignoreCase = true)

    val isConfigured: Boolean
        get() = isProxyConfigured || isDirectKeyConfigured

    companion object {
        /** Official Baidu AI Cloud / Qianfan OpenAI-compatible Unlimited-OCR-2 endpoint. */
        const val DEFAULT_OFFICIAL_ENDPOINT = "https://api.baiduqianfan.ai/v1/chat/completions"
        /** Official fixed model identifier from Baidu Qianfan Unlimited-OCR-2 docs. */
        const val OFFICIAL_MODEL_ID = "unlimited-ocr-2"
        /** Verified official single-request page cap (requests > 500 pages are rejected). */
        const val MAX_PAGES_PER_REQUEST = 500
        /** Verified official PDF Base64 size cap (50 MB inclusive). */
        const val MAX_PDF_BASE64_RAW_BYTES = 50L * 1024L * 1024L
        /** Verified official single-image size cap (< 10 MB). */
        const val MAX_IMAGE_RAW_BYTES = 10L * 1024L * 1024L
        /** Verified official single-image longest side cap (8,192 px). */
        const val MAX_IMAGE_LONGEST_SIDE_PX = 8192
        /** Official docs recommend SSE streaming (`stream=true`) for documents > 10 pages. */
        const val STREAM_RECOMMENDED_MIN_PAGES = 11
    }
}

/**
 * Single media item (PDF or page image) submitted to Baidu Unlimited-OCR 2.
 */
data class BaiduOcrMediaItem(
    val mimeType: String,
    val rawBytes: ByteArray,
    val pageCount: Int = 1
)

/**
 * Structured response from a Baidu Unlimited-OCR 2 invocation.
 */
data class BaiduOcrRawResponse(
    val contentText: String,
    val modelUsed: String,
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = 0,
    val usageMetadataAvailable: Boolean = false,
    val finishReason: String = "",
    val headerRemainingQuota: Int? = null,
    val headerMonthlyLimit: Int? = null,
    val wasStreaming: Boolean = false
)

/**
 * Transport interface for Baidu Unlimited-OCR 2 (enables deterministic unit tests without live network).
 */
interface BaiduOcrTransport {
    suspend fun execute(
        mediaItems: List<BaiduOcrMediaItem>,
        totalPageCount: Int,
        requestId: String,
        readTimeoutMs: Int = 90_000
    ): BaiduOcrRawResponse
}

/**
 * Official Baidu Unlimited-OCR 2 REST client using the verified Qianfan OpenAI-compatible
 * `/v1/chat/completions` contract (`model = "unlimited-ocr-2"`).
 *
 * Verified specification rules implemented:
 * - Passes multi-page PDFs (`data:application/pdf;base64,...`) or images (`data:image/jpeg;base64,...`)
 *   inside `messages[0].content` as `{"type": "image_url", "image_url": {"url": "..."}}` with NO
 *   redundant text prompt (parsing instructions are built into `unlimited-ocr-2`).
 * - Enforces verified limits (<= 500 pages per call, <= 50 MB PDF Base64, < 10 MB image).
 * - Automatically uses `stream = true` (SSE) when total pages > 10 as recommended by Baidu docs.
 * - Never logs API keys, Authorization headers, or document contents.
 */
class BaiduUnlimitedOcrClient(
    private val configProvider: () -> BaiduUnlimitedOcrConfig = { BaiduUnlimitedOcrConfig() }
) : BaiduOcrTransport {

    override suspend fun execute(
        mediaItems: List<BaiduOcrMediaItem>,
        totalPageCount: Int,
        requestId: String,
        readTimeoutMs: Int
    ): BaiduOcrRawResponse = withContext(Dispatchers.IO) {
        val cfg = configProvider()
        if (!cfg.isConfigured) {
            throw BaiduOcrException(
                kind = BaiduOcrErrorKind.AUTH_OR_CONFIG_ERROR,
                httpStatus = 0,
                providerErrorCode = "NOT_CONFIGURED",
                message = "Baidu Unlimited-OCR 2 credentials or backend proxy are not configured."
            )
        }
        validatePayloadLimits(mediaItems, totalPageCount)

        val endpointUrl = if (cfg.isProxyConfigured) cfg.proxyEndpointUrl else cfg.directEndpointUrl
        val authBearer = if (cfg.isProxyConfigured) {
            val idToken = cfg.firebaseIdTokenProvider?.invoke()?.trim().orEmpty()
            if (idToken.isBlank()) {
                throw BaiduOcrException(
                    kind = BaiduOcrErrorKind.AUTH_OR_CONFIG_ERROR,
                    httpStatus = 401,
                    providerErrorCode = "PROXY_AUTH_REQUIRED",
                    message = "Sign-in is required to authenticate with the Baidu OCR backend proxy."
                )
            }
            idToken
        } else {
            cfg.apiKey
        }

        val useStreaming = totalPageCount >= BaiduUnlimitedOcrConfig.STREAM_RECOMMENDED_MIN_PAGES
        val payloadJson = buildRequestPayloadJson(
            modelId = cfg.modelId,
            mediaItems = mediaItems,
            stream = useStreaming
        )

        var conn: HttpURLConnection? = null
        try {
            currentCoroutineContext().ensureActive()
            conn = (URL(endpointUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = readTimeoutMs.coerceIn(25_000, 300_000)
                doInput = true
                doOutput = true
                setRequestProperty("Authorization", "Bearer $authBearer")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", if (useStreaming) "text/event-stream" else "application/json")
                if (requestId.isNotBlank()) {
                    setRequestProperty("X-Request-Id", requestId)
                }
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payloadJson)
                writer.flush()
            }

            val statusCode = conn.responseCode
            val headerRemaining = parseOptionalIntHeader(
                conn,
                listOf("x-quota-remaining", "x-baidu-quota-remaining", "x-ocr-quota-remaining")
            )
            val headerLimit = parseOptionalIntHeader(
                conn,
                listOf("x-quota-limit", "x-baidu-quota-limit", "x-ocr-quota-limit")
            )
            val retryAfterMs = parseRetryAfterMs(conn.getHeaderField("Retry-After"))

            if (statusCode !in 200..299) {
                val errBody = runCatching {
                    (conn.errorStream ?: conn.inputStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull().orEmpty()
                throw classifyErrorResponse(
                    httpStatus = statusCode,
                    rawBody = errBody,
                    retryAfterMs = retryAfterMs
                )
            }

            val contentType = conn.contentType.orEmpty().lowercase()
            if (useStreaming || contentType.contains("text/event-stream")) {
                parseSseStreamResponse(
                    conn = conn,
                    fallbackModelId = cfg.modelId,
                    headerRemaining = headerRemaining,
                    headerLimit = headerLimit
                )
            } else {
                val rawBody = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                parseUnaryJsonResponse(
                    rawBody = rawBody,
                    fallbackModelId = cfg.modelId,
                    headerRemaining = headerRemaining,
                    headerLimit = headerLimit
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: BaiduOcrException) {
            throw e
        } catch (e: SocketTimeoutException) {
            // Request was already transmitted; server outcome may be uncertain so mark uncertainOutcome = true
            throw BaiduOcrException(
                kind = BaiduOcrErrorKind.TRANSIENT_SERVER_OR_NETWORK,
                httpStatus = 0,
                providerErrorCode = "TIMEOUT",
                uncertainOutcome = true,
                message = "Baidu Unlimited-OCR 2 request timed out (${e.message ?: "socket timeout"}).",
                cause = e
            )
        } catch (e: UnknownHostException) {
            throw BaiduOcrException(
                kind = BaiduOcrErrorKind.TRANSIENT_SERVER_OR_NETWORK,
                httpStatus = 0,
                providerErrorCode = "DNS_OFFLINE",
                uncertainOutcome = false,
                message = "Unable to reach Baidu Unlimited-OCR 2 endpoint (network/DNS unavailable).",
                cause = e
            )
        } catch (e: IOException) {
            throw BaiduOcrException(
                kind = BaiduOcrErrorKind.TRANSIENT_SERVER_OR_NETWORK,
                httpStatus = 0,
                providerErrorCode = "NETWORK_IO",
                uncertainOutcome = true,
                message = "Temporary network error communicating with Baidu Unlimited-OCR 2: ${e.message.orEmpty()}",
                cause = e
            )
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    companion object {
        fun validatePayloadLimits(mediaItems: List<BaiduOcrMediaItem>, totalPageCount: Int) {
            if (mediaItems.isEmpty()) {
                throw BaiduOcrException(
                    kind = BaiduOcrErrorKind.PAYLOAD_OR_FORMAT_ERROR,
                    httpStatus = 400,
                    providerErrorCode = "EMPTY_MEDIA",
                    message = "No PDF or image payload supplied to Baidu Unlimited-OCR 2."
                )
            }
            if (totalPageCount > BaiduUnlimitedOcrConfig.MAX_PAGES_PER_REQUEST) {
                throw BaiduOcrException(
                    kind = BaiduOcrErrorKind.PAYLOAD_OR_FORMAT_ERROR,
                    httpStatus = 400,
                    providerErrorCode = "PAGE_LIMIT_EXCEEDED",
                    message = "Single Baidu Unlimited-OCR 2 request exceeds official 500-page cap ($totalPageCount pages)."
                )
            }
            mediaItems.forEach { item ->
                if (item.rawBytes.isEmpty()) {
                    throw BaiduOcrException(
                        kind = BaiduOcrErrorKind.PAYLOAD_OR_FORMAT_ERROR,
                        httpStatus = 400,
                        providerErrorCode = "216200",
                        message = "Empty media buffer supplied to Baidu Unlimited-OCR 2."
                    )
                }
                val isPdf = item.mimeType.equals("application/pdf", ignoreCase = true)
                val maxBytes = if (isPdf) {
                    BaiduUnlimitedOcrConfig.MAX_PDF_BASE64_RAW_BYTES
                } else {
                    BaiduUnlimitedOcrConfig.MAX_IMAGE_RAW_BYTES
                }
                if (item.rawBytes.size.toLong() > maxBytes) {
                    throw BaiduOcrException(
                        kind = BaiduOcrErrorKind.PAYLOAD_OR_FORMAT_ERROR,
                        httpStatus = 413,
                        providerErrorCode = "216202",
                        message = "Media item (${item.mimeType}) size ${item.rawBytes.size} bytes exceeds official Baidu Unlimited-OCR 2 limit ($maxBytes bytes)."
                    )
                }
            }
        }

        /**
         * Builds the verified official Baidu Qianfan Unlimited-OCR-2 JSON request payload.
         */
        fun buildRequestPayloadJson(
            modelId: String,
            mediaItems: List<BaiduOcrMediaItem>,
            stream: Boolean
        ): String {
            val contentArray = JSONArray()
            mediaItems.forEach { item ->
                val b64 = Base64.encodeToString(item.rawBytes, Base64.NO_WRAP)
                val dataUrl = "data:${item.mimeType};base64,$b64"
                contentArray.put(
                    JSONObject()
                        .put("type", "image_url")
                        .put("image_url", JSONObject().put("url", dataUrl))
                )
            }
            val userMessage = JSONObject()
                .put("role", "user")
                .put("content", contentArray)

            return JSONObject()
                .put("model", modelId)
                .put("messages", JSONArray().put(userMessage))
                .put("stream", stream)
                .toString()
        }

        /**
         * Parses a synchronous OpenAI-compatible JSON completion from Baidu Qianfan Unlimited-OCR-2.
         * Also catches HTTP 200 responses that carry a Baidu BCE `error_code` body.
         */
        fun parseUnaryJsonResponse(
            rawBody: String,
            fallbackModelId: String,
            headerRemaining: Int? = null,
            headerLimit: Int? = null
        ): BaiduOcrRawResponse {
            val root = try {
                JSONObject(rawBody)
            } catch (e: Exception) {
                throw BaiduOcrException(
                    kind = BaiduOcrErrorKind.TRANSIENT_SERVER_OR_NETWORK,
                    httpStatus = 200,
                    providerErrorCode = "MALFORMED_JSON",
                    message = "Baidu Unlimited-OCR 2 returned malformed JSON response.",
                    cause = e
                )
            }

            // Baidu BCE APIs can return HTTP 200 with {"error_code": ..., "error_msg": ...}
            if (root.has("error_code") || root.has("error")) {
                throw classifyErrorResponse(httpStatus = 200, rawBody = rawBody, retryAfterMs = null)
            }

            val choices = root.optJSONArray("choices")
            val firstChoice = choices?.optJSONObject(0)
            val content = firstChoice?.optJSONObject("message")?.optString("content", "").orEmpty().trim()
            val finishReason = firstChoice?.optString("finish_reason", "").orEmpty()
            val modelUsed = root.optString("model", fallbackModelId).ifBlank { fallbackModelId }

            val usageObj = root.optJSONObject("usage")
            val promptTokens = usageObj?.optInt("prompt_tokens", 0) ?: 0
            val completionTokens = usageObj?.optInt(
                "completion_tokens",
                usageObj.optInt("completion_data_tokens", 0)
            ) ?: 0
            val totalTokens = usageObj?.optInt("total_tokens", promptTokens + completionTokens) ?: 0

            if (content.isBlank()) {
                throw BaiduOcrException(
                    kind = BaiduOcrErrorKind.TRANSIENT_SERVER_OR_NETWORK,
                    httpStatus = 200,
                    providerErrorCode = "EMPTY_CONTENT",
                    message = "Baidu Unlimited-OCR 2 returned empty content (finish_reason=$finishReason)."
                )
            }

            return BaiduOcrRawResponse(
                contentText = content,
                modelUsed = modelUsed,
                promptTokens = promptTokens,
                completionTokens = completionTokens,
                totalTokens = totalTokens,
                usageMetadataAvailable = usageObj != null,
                finishReason = finishReason,
                headerRemainingQuota = headerRemaining,
                headerMonthlyLimit = headerLimit,
                wasStreaming = false
            )
        }

        private fun parseSseStreamResponse(
            conn: HttpURLConnection,
            fallbackModelId: String,
            headerRemaining: Int?,
            headerLimit: Int?
        ): BaiduOcrRawResponse {
            val contentBuilder = StringBuilder()
            var modelUsed = fallbackModelId
            var finishReason = ""
            var promptTokens = 0
            var completionTokens = 0
            var totalTokens = 0
            var hasUsage = false

            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val trimmed = line?.trim().orEmpty()
                    if (trimmed.isEmpty() || trimmed.startsWith(":")) continue
                    if (!trimmed.startsWith("data:")) continue
                    val data = trimmed.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    if (data.isEmpty()) continue

                    val chunk = runCatching { JSONObject(data) }.getOrNull() ?: continue
                    if (chunk.has("error_code") || chunk.has("error")) {
                        throw classifyErrorResponse(httpStatus = 200, rawBody = data, retryAfterMs = null)
                    }
                    chunk.optString("model", "").takeIf { it.isNotBlank() }?.let { modelUsed = it }
                    val choices = chunk.optJSONArray("choices")
                    val first = choices?.optJSONObject(0)
                    val delta = first?.optJSONObject("delta")
                    val deltaText = delta?.optString("content", "").orEmpty()
                    if (deltaText.isNotEmpty()) {
                        contentBuilder.append(deltaText)
                    }
                    first?.optString("finish_reason", "")
                        ?.takeIf { it.isNotBlank() && it != "null" }
                        ?.let { finishReason = it }

                    chunk.optJSONObject("usage")?.let { u ->
                        hasUsage = true
                        promptTokens = u.optInt("prompt_tokens", promptTokens)
                        completionTokens = u.optInt(
                            "completion_tokens",
                            u.optInt("completion_data_tokens", completionTokens)
                        )
                        totalTokens = u.optInt("total_tokens", promptTokens + completionTokens)
                    }
                }
            }

            val fullText = contentBuilder.toString().trim()
            if (fullText.isBlank()) {
                throw BaiduOcrException(
                    kind = BaiduOcrErrorKind.TRANSIENT_SERVER_OR_NETWORK,
                    httpStatus = 200,
                    providerErrorCode = "EMPTY_STREAM",
                    uncertainOutcome = true,
                    message = "Baidu Unlimited-OCR 2 SSE stream completed with empty content."
                )
            }

            return BaiduOcrRawResponse(
                contentText = fullText,
                modelUsed = modelUsed,
                promptTokens = promptTokens,
                completionTokens = completionTokens,
                totalTokens = totalTokens,
                usageMetadataAvailable = hasUsage,
                finishReason = finishReason,
                headerRemainingQuota = headerRemaining,
                headerMonthlyLimit = headerLimit,
                wasStreaming = true
            )
        }

        /**
         * Authoritative classifier for Baidu Qianfan (OpenAI-compatible) AND Baidu BCE error payloads.
         * Never assumes HTTP 429 means quota exhaustion — inspects actual error_code / error.code / message!
         */
        fun classifyErrorResponse(
            httpStatus: Int,
            rawBody: String,
            retryAfterMs: Long?
        ): BaiduOcrException {
            val parsed = runCatching { JSONObject(rawBody) }.getOrNull()
            val errorObj = parsed?.optJSONObject("error")
            val bceCode = parsed?.optInt("error_code", -1)?.takeIf { it >= 0 }
            val codeStr = when {
                bceCode != null -> bceCode.toString()
                errorObj != null -> errorObj.optString("code", "").ifBlank { errorObj.optString("type", "") }
                else -> ""
            }.trim()
            val msg = when {
                parsed != null && parsed.has("error_msg") -> parsed.optString("error_msg", "")
                errorObj != null -> errorObj.optString("message", "")
                else -> rawBody.take(240)
            }.trim()

            val combinedLower = "$codeStr $msg".lowercase()

            // 1. Confirmed quota / balance / resource-pack exhaustion (authorizes Gemini OCR fallback)
            val isBceQuotaExhausted = bceCode in setOf(4, 17, 19, 336502, 336503)
            val isTextQuotaExhausted = combinedLower.contains("insufficient_quota") ||
                combinedLower.contains("quota_exceeded") ||
                combinedLower.contains("quota exhausted") ||
                combinedLower.contains("daily request limit reached") ||
                combinedLower.contains("total request limit reached") ||
                combinedLower.contains("balance_insufficient") ||
                combinedLower.contains("insufficient balance") ||
                combinedLower.contains("resource_pack_exhausted") ||
                combinedLower.contains("account_arrears") ||
                combinedLower.contains("billing_not_active") ||
                combinedLower.contains("out of quota") ||
                combinedLower.contains("no remaining quota") ||
                httpStatus == 402

            if (isBceQuotaExhausted || isTextQuotaExhausted) {
                return BaiduOcrException(
                    kind = BaiduOcrErrorKind.QUOTA_EXHAUSTED,
                    httpStatus = httpStatus,
                    providerErrorCode = codeStr.ifBlank { "QUOTA_EXHAUSTED" },
                    retryAfterMs = retryAfterMs,
                    message = "Baidu Unlimited-OCR 2 quota exhausted (HTTP $httpStatus, code=${codeStr.ifBlank { "quota" }}): $msg"
                )
            }

            // 2. Authentication / expired credentials / permission errors (kept distinct from quota)
            val isBceAuthError = bceCode in setOf(6, 14, 110, 111)
            val isTextAuthError = httpStatus == 401 ||
                (httpStatus == 403 && !isTextQuotaExhausted) ||
                combinedLower.contains("invalid_api_key") ||
                combinedLower.contains("access token invalid") ||
                combinedLower.contains("access token expired") ||
                combinedLower.contains("iam certification failed") ||
                combinedLower.contains("unauthorized") ||
                combinedLower.contains("no permission") ||
                combinedLower.contains("authentication")

            if (isBceAuthError || isTextAuthError) {
                return BaiduOcrException(
                    kind = BaiduOcrErrorKind.AUTH_OR_CONFIG_ERROR,
                    httpStatus = httpStatus,
                    providerErrorCode = codeStr.ifBlank { "HTTP_$httpStatus" },
                    message = "Baidu Unlimited-OCR 2 authentication/config error (HTTP $httpStatus, code=${codeStr.ifBlank { "auth" }}): $msg"
                )
            }

            // 3. Rate limiting / QPS / RPM throttling (NOT quota exhaustion — backoff & retry Baidu!)
            val isBceRateLimited = bceCode in setOf(18, 336501)
            val isTextRateLimited = httpStatus == 429 ||
                combinedLower.contains("rate_limit") ||
                combinedLower.contains("qps") ||
                combinedLower.contains("rpm") ||
                combinedLower.contains("tpm") ||
                combinedLower.contains("too_many_requests") ||
                combinedLower.contains("too many requests") ||
                combinedLower.contains("throttl")

            if (isBceRateLimited || isTextRateLimited) {
                return BaiduOcrException(
                    kind = BaiduOcrErrorKind.RATE_LIMITED,
                    httpStatus = httpStatus,
                    providerErrorCode = codeStr.ifBlank { "429_RATE_LIMIT" },
                    retryAfterMs = retryAfterMs ?: 2_000L,
                    message = "Baidu Unlimited-OCR 2 rate limited (HTTP $httpStatus, code=${codeStr.ifBlank { "qps" }}): $msg"
                )
            }

            // 4. Payload / format validation errors (bad request / file too large)
            val isBcePayloadErr = bceCode in setOf(100, 216100, 216101, 216102, 216200, 216201, 216202)
            if (isBcePayloadErr || httpStatus == 400 || httpStatus == 413 || httpStatus == 422) {
                return BaiduOcrException(
                    kind = BaiduOcrErrorKind.PAYLOAD_OR_FORMAT_ERROR,
                    httpStatus = httpStatus,
                    providerErrorCode = codeStr.ifBlank { "HTTP_$httpStatus" },
                    message = "Baidu Unlimited-OCR 2 payload/format error (HTTP $httpStatus, code=${codeStr.ifBlank { "400" }}): $msg"
                )
            }

            // 5. Transient server error (5xx / Baidu 282000 internal error)
            Log.w(BAIDU_OCR_TAG, "Baidu transient error HTTP $httpStatus code=$codeStr")
            return BaiduOcrException(
                kind = BaiduOcrErrorKind.TRANSIENT_SERVER_OR_NETWORK,
                httpStatus = httpStatus,
                providerErrorCode = codeStr.ifBlank { "HTTP_$httpStatus" },
                retryAfterMs = retryAfterMs,
                uncertainOutcome = httpStatus in setOf(502, 504),
                message = "Baidu Unlimited-OCR 2 temporary server error (HTTP $httpStatus, code=${codeStr.ifBlank { "server" }}): $msg"
            )
        }

        private fun parseOptionalIntHeader(conn: HttpURLConnection, names: List<String>): Int? {
            for (name in names) {
                val raw = conn.getHeaderField(name)?.trim()
                if (!raw.isNullOrBlank()) {
                    raw.toIntOrNull()?.let { return it }
                }
            }
            return null
        }

        private fun parseRetryAfterMs(raw: String?): Long? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            val seconds = trimmed.toLongOrNull() ?: return null
            return (seconds * 1000L).coerceIn(500L, 30_000L)
        }
    }
}
