package com.example.data.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONException
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/**
 * Unified error taxonomy for all ScholarAI networking, HTTP, streaming, and provider failures.
 */
enum class AiNetworkErrorCategory(
    val isTransientRetryable: Boolean,
    val isPermanentClientError: Boolean
) {
    HTTP_400_INVALID_REQUEST(isTransientRetryable = false, isPermanentClientError = true),
    HTTP_401_AUTH_FAILURE(isTransientRetryable = false, isPermanentClientError = true),
    HTTP_403_PERMISSION_DENIED(isTransientRetryable = false, isPermanentClientError = true),
    HTTP_404_NOT_FOUND(isTransientRetryable = false, isPermanentClientError = true),
    HTTP_408_REQUEST_TIMEOUT(isTransientRetryable = true, isPermanentClientError = false),
    HTTP_413_PAYLOAD_TOO_LARGE(isTransientRetryable = false, isPermanentClientError = true),
    HTTP_429_RATE_LIMIT(isTransientRetryable = true, isPermanentClientError = false),
    HTTP_500_INTERNAL_SERVER_ERROR(isTransientRetryable = true, isPermanentClientError = false),
    HTTP_502_BAD_GATEWAY(isTransientRetryable = true, isPermanentClientError = false),
    HTTP_503_SERVICE_UNAVAILABLE(isTransientRetryable = true, isPermanentClientError = false),
    HTTP_504_GATEWAY_TIMEOUT(isTransientRetryable = true, isPermanentClientError = false),
    STREAMING_INTERRUPTED(isTransientRetryable = true, isPermanentClientError = false),
    INVALID_JSON_RESPONSE(isTransientRetryable = false, isPermanentClientError = false),
    NETWORK_UNAVAILABLE(isTransientRetryable = false, isPermanentClientError = false),
    UNKNOWN_PROVIDER_ERROR(isTransientRetryable = false, isPermanentClientError = false)
}

/**
 * Structured diagnostic report separating user-friendly messaging from redacted debug details.
 */
data class AiDiagnosticError(
    val category: AiNetworkErrorCategory,
    val provider: AiProvider?,
    val modelId: String,
    val httpStatusCode: Int?,
    val isRetryable: Boolean,
    val userMessageAr: String,
    val userMessageEn: String,
    val redactedTechnicalDetail: String
)

/**
 * Typed exception raised when an SSE stream drops after emitting valid partial text so callers
 * can preserve or seamlessly continue the partial output without losing already-received tokens.
 */
class AiStreamingInterruptedException(
    val partialText: String,
    val provider: AiProvider,
    val modelId: String,
    val reason: String,
    cause: Throwable? = null
) : IOException("Streaming interrupted for ${provider.displayNameEn}/$modelId ($reason) after ${partialText.length} chars", cause)

/**
 * Typed exception raised when a provider returns malformed or non-JSON content where JSON is required.
 */
class AiInvalidJsonResponseException(
    val provider: AiProvider,
    val modelId: String,
    detail: String,
    cause: Throwable? = null
) : IOException("Invalid JSON response from ${provider.displayNameEn}/$modelId: ${AiSecretRedactor.redact(detail)}", cause)

/**
 * Strips API keys, Bearer tokens, and auth headers from ALL debug logs and user-facing strings.
 */
object AiSecretRedactor {
    private val secretPatterns = listOf(
        Regex("""AIza[0-9A-Za-z_\-]{12,}"""),
        Regex("""AQ\.[0-9A-Za-z_\-.]{10,}"""),
        Regex("""gsk_[0-9A-Za-z_\-]{10,}"""),
        Regex("""sk-or-v1-[0-9A-Za-z_\-]{10,}"""),
        Regex("""sk-ant-[0-9A-Za-z_\-]{10,}"""),
        Regex("""sk-(?:proj-)?[0-9A-Za-z_\-]{12,}"""),
        Regex("""(?i)(authorization\s*[:=]\s*bearer\s+)[^\s,;'"}\]]+"""),
        Regex("""(?i)(bearer\s+)[0-9A-Za-z_\-.:]{10,}"""),
        Regex("""(?i)((?:x-goog-api-key|x-api-key|api[_-]?key)\s*[:=]\s*)[^\s,;'"}\]]+"""),
        Regex("""(?i)([?&]key=)[^&\s]+""")
    )

    fun redact(input: String?): String {
        if (input.isNullOrEmpty()) return ""
        var out: String = input
        for (pattern in secretPatterns) {
            out = pattern.replace(out) { match ->
                if (match.groups.size > 1 && match.groups[1] != null) {
                    "${match.groups[1]!!.value}[REDACTED]"
                } else {
                    "[REDACTED_KEY]"
                }
            }
        }
        return out
    }
}

/**
 * Bounded exponential backoff with jitter for transient HTTP 5xx / 408 / 429 / network-timeout retries.
 * Never retries permanent client errors (400 after schema fallback, 401, 403, 413).
 */
object AiRetryPolicy {
    const val DEFAULT_MAX_TRANSIENT_RETRIES = 2
    const val DEFAULT_BASE_DELAY_MS = 450L
    const val DEFAULT_MAX_DELAY_MS = 4_500L

    /**
     * Test hook allowing deterministic fast retries in local unit/mock-server tests.
     * Production always uses real bounded exponential backoff with jitter (`1.0`).
     */
    @Volatile
    internal var backoffScaleForTesting: Double = 1.0

    fun isTransientServerStatus(code: Int): Boolean =
        code == 408 || code == 500 || code == 502 || code == 503 || code == 504 || code == 529

    fun isPermanentNonRetryableStatus(code: Int): Boolean =
        code == 400 || code == 401 || code == 403 || code == 413

    fun computeBackoffWithJitterMs(
        retryIndex: Int,
        baseDelayMs: Long = DEFAULT_BASE_DELAY_MS,
        maxDelayMs: Long = DEFAULT_MAX_DELAY_MS,
        jitterRatio: Double = 0.25,
        randomDouble: () -> Double = { Random.nextDouble() }
    ): Long {
        val safeAttempt = retryIndex.coerceAtLeast(0)
        val expDelay = (baseDelayMs.toDouble() * 2.0.pow(safeAttempt)).toLong().coerceAtMost(maxDelayMs)
        val jitterSpan = (expDelay * jitterRatio.coerceIn(0.0, 0.5)).toLong().coerceAtLeast(1L)
        val jitterOffset = ((randomDouble().coerceIn(0.0, 1.0) * 2.0 - 1.0) * jitterSpan).toLong()
        val withJitter = (expDelay + jitterOffset).coerceIn(baseDelayMs / 2L, maxDelayMs)
        val scale = backoffScaleForTesting.coerceIn(0.0, 1.0)
        return (withJitter * scale).toLong().coerceAtLeast(if (scale == 0.0) 0L else 1L)
    }
}

/**
 * Unified error classifier mapping HTTP codes, exceptions, and streaming failures into
 * actionable user messages (Arabic + English) and redacted debug logs.
 */
object AiErrorDiagnostics {

    fun categoryForHttpStatus(code: Int): AiNetworkErrorCategory = when (code) {
        400 -> AiNetworkErrorCategory.HTTP_400_INVALID_REQUEST
        401 -> AiNetworkErrorCategory.HTTP_401_AUTH_FAILURE
        403 -> AiNetworkErrorCategory.HTTP_403_PERMISSION_DENIED
        404 -> AiNetworkErrorCategory.HTTP_404_NOT_FOUND
        408 -> AiNetworkErrorCategory.HTTP_408_REQUEST_TIMEOUT
        413 -> AiNetworkErrorCategory.HTTP_413_PAYLOAD_TOO_LARGE
        429 -> AiNetworkErrorCategory.HTTP_429_RATE_LIMIT
        500 -> AiNetworkErrorCategory.HTTP_500_INTERNAL_SERVER_ERROR
        502 -> AiNetworkErrorCategory.HTTP_502_BAD_GATEWAY
        503, 529 -> AiNetworkErrorCategory.HTTP_503_SERVICE_UNAVAILABLE
        504 -> AiNetworkErrorCategory.HTTP_504_GATEWAY_TIMEOUT
        else -> AiNetworkErrorCategory.UNKNOWN_PROVIDER_ERROR
    }

    fun classify(
        error: Throwable,
        provider: AiProvider? = null,
        modelId: String = ""
    ): AiDiagnosticError {
        val chain = generateSequence(error) { it.cause }.take(8).toList()
        val httpEx = chain.filterIsInstance<GeminiApiHttpException>().firstOrNull()
        val interruptedEx = chain.filterIsInstance<AiStreamingInterruptedException>().firstOrNull()
        val invalidJsonEx = chain.filterIsInstance<AiInvalidJsonResponseException>().firstOrNull()
        val resolvedProvider = provider ?: interruptedEx?.provider ?: invalidJsonEx?.provider
        val resolvedModel = modelId.ifBlank { interruptedEx?.modelId ?: invalidJsonEx?.modelId ?: "" }
        val rawCombined = chain.mapNotNull { it.message?.trim() }.filter { it.isNotBlank() }.joinToString(" | ")
        val lower = rawCombined.lowercase()

        val statusCode = httpEx?.statusCode ?: extractHttpStatusFromText(lower)
        val category = when {
            interruptedEx != null -> AiNetworkErrorCategory.STREAMING_INTERRUPTED
            invalidJsonEx != null || chain.any { it is JSONException } ||
                lower.contains("invalid json") || lower.contains("malformed json") ->
                AiNetworkErrorCategory.INVALID_JSON_RESPONSE
            statusCode != null -> categoryForHttpStatus(statusCode)
            chain.any { it is TimeoutCancellationException || it is SocketTimeoutException } ||
                lower.contains("timed out") || lower.contains("timeout") ->
                AiNetworkErrorCategory.HTTP_408_REQUEST_TIMEOUT
            chain.any { it is UnknownHostException || it is ConnectException } ||
                lower.contains("unable to resolve host") || lower.contains("failed to connect") ||
                lower.contains("device is offline") || lower.contains("network is unreachable") ->
                AiNetworkErrorCategory.NETWORK_UNAVAILABLE
            lower.contains("stream") && (lower.contains("interrupt") || lower.contains("closed") || lower.contains("eof")) ->
                AiNetworkErrorCategory.STREAMING_INTERRUPTED
            else -> AiNetworkErrorCategory.UNKNOWN_PROVIDER_ERROR
        }

        val providerAr = resolvedProvider?.displayNameAr ?: "مزوّد الذكاء الاصطناعي"
        val providerEn = resolvedProvider?.displayNameEn ?: "AI provider"
        val (ar, en) = buildFriendlyMessages(category, providerAr, providerEn)

        return AiDiagnosticError(
            category = category,
            provider = resolvedProvider,
            modelId = resolvedModel,
            httpStatusCode = statusCode,
            isRetryable = category.isTransientRetryable,
            userMessageAr = ar,
            userMessageEn = en,
            redactedTechnicalDetail = AiSecretRedactor.redact(
                rawCombined.ifBlank { error.javaClass.simpleName }
            ).take(400)
        )
    }

    private fun extractHttpStatusFromText(lower: String): Int? {
        val m = Regex("""(?:http|status)\s*(400|401|403|404|408|413|429|500|502|503|504|529)\b""").find(lower)
        return m?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    private fun buildFriendlyMessages(
        category: AiNetworkErrorCategory,
        providerAr: String,
        providerEn: String
    ): Pair<String, String> = when (category) {
        AiNetworkErrorCategory.HTTP_400_INVALID_REQUEST ->
            "رفض $providerAr صيغة الطلب (HTTP 400). قد يكون أحد المعاملات أو المرفقات غير مدعوم لهذا النموذج." to
                "$providerEn rejected the request format (HTTP 400). A parameter or attachment may be unsupported for this model."
        AiNetworkErrorCategory.HTTP_401_AUTH_FAILURE ->
            "فشل التحقق من مفتاح API الخاص بـ $providerAr (HTTP 401). تأكد من صحة المفتاح في إعدادات محرك الذكاء الاصطناعي." to
                "Authentication failed for $providerEn (HTTP 401). Please check your API key in AI Engine settings."
        AiNetworkErrorCategory.HTTP_403_PERMISSION_DENIED ->
            "لا يملك مفتاح $providerAr صلاحية الوصول إلى هذا النموذج أو الميزة (HTTP 403)." to
                "Your $providerEn API key does not have permission to access this model or endpoint (HTTP 403)."
        AiNetworkErrorCategory.HTTP_404_NOT_FOUND ->
            "النموذج أو نقطة الاتصال غير متوفرة حالياً لدى $providerAr (HTTP 404). جرّب نموذجاً آخر." to
                "The requested model or endpoint was not found on $providerEn (HTTP 404). Try switching models."
        AiNetworkErrorCategory.HTTP_408_REQUEST_TIMEOUT ->
            "انتهت مهلة الاتصال بخادم $providerAr (HTTP 408). جرّب مرة أخرى أو اختر نموذجاً أسرع." to
                "The request to $providerEn timed out (HTTP 408). Please retry or choose a faster model."
        AiNetworkErrorCategory.HTTP_413_PAYLOAD_TOO_LARGE ->
            "حجم الطلب أو الملف المرفق أكبر من الحد المسموح به لدى $providerAr (HTTP 413). قلّل عدد الصفحات أو حجم الملف." to
                "The request or attachment exceeds $providerEn's maximum payload size (HTTP 413). Reduce pages or file size."
        AiNetworkErrorCategory.HTTP_429_RATE_LIMIT ->
            "تم بلوغ حد الطلبات أو الحصة المجانية لدى $providerAr (HTTP 429). انتظر قليلاً أو بدّل النموذج/المزوّد." to
                "Rate limit or quota reached on $providerEn (HTTP 429). Wait briefly or switch model/provider."
        AiNetworkErrorCategory.HTTP_500_INTERNAL_SERVER_ERROR ->
            "حدث خطأ داخلي مؤقت في خوادم $providerAr (HTTP 500). أعد المحاولة بعد لحظات أو بدّل النموذج." to
                "$providerEn encountered a temporary internal server error (HTTP 500). Retry shortly or switch models."
        AiNetworkErrorCategory.HTTP_502_BAD_GATEWAY ->
            "تعذّر الاتصال عبر البوابة الوسيطة لـ $providerAr (HTTP 502). أعد المحاولة." to
                "$providerEn returned a temporary Bad Gateway error (HTTP 502). Please retry."
        AiNetworkErrorCategory.HTTP_503_SERVICE_UNAVAILABLE ->
            "خوادم $providerAr مشغولة مؤقتاً بسبب الضغط العالي (HTTP 503). أعد المحاولة أو بدّل النموذج." to
                "$providerEn servers are temporarily overloaded (HTTP 503). Retry or switch to another model."
        AiNetworkErrorCategory.HTTP_504_GATEWAY_TIMEOUT ->
            "انتهت مهلة البوابة لدى $providerAr (HTTP 504). أعد المحاولة الآن." to
                "$providerEn gateway timed out (HTTP 504). Please retry."
        AiNetworkErrorCategory.STREAMING_INTERRUPTED ->
            "انقطع البث المباشر للرد أثناء التوليد. تم الاحتفاظ بالجزء الذي وصل إن وُجد." to
                "The live response stream was interrupted mid-generation. Any received partial text has been preserved."
        AiNetworkErrorCategory.INVALID_JSON_RESPONSE ->
            "أعاد $providerAr استجابة غير صالحة أو غير مكتملة التنسيق. أعد المحاولة." to
                "$providerEn returned a malformed or invalid JSON response. Please try again."
        AiNetworkErrorCategory.NETWORK_UNAVAILABLE ->
            "تعذّر الاتصال بالإنترنت أو الوصول إلى خادم $providerAr. تحقق من الشبكة ثم أعد المحاولة." to
                "Network unavailable — could not reach $providerEn servers. Check your connection and retry."
        AiNetworkErrorCategory.UNKNOWN_PROVIDER_ERROR ->
            "حدث خطأ غير متوقع أثناء الاتصال بـ $providerAr. يرجى المحاولة مرة أخرى." to
                "An unexpected error occurred while communicating with $providerEn. Please try again."
    }
}

/**
 * Represents a fully reassembled Server-Sent Event (SSE) frame.
 */
data class SseEvent(
    val eventType: String = "",
    val data: String = ""
)

/**
 * Stateful, UTF-8 safe W3C Server-Sent Events (SSE) parser supporting:
 * - Multi-line `data:` fields assembled per event frame (terminated by blank line)
 * - Fragmented JSON split across multiple `data:` lines or TCP chunks
 * - Immediate stop on `[DONE]` sentinel (never hangs waiting for TCP close)
 * - SSE comment lines (`: keep-alive`, `: OPENROUTER PROCESSING`) ignored cleanly
 * - Clean EOF flush when a provider closes the stream without `[DONE]` or trailing blank line
 * - Cooperative coroutine cancellation checks and guaranteed stream/reader closing
 */
object SseEventStreamParser {

    /**
     * Reads UTF-8 SSE frames from [inputStream] and invokes [onEvent] for each complete data frame.
     * Returns `true` if a `[DONE]` sentinel was explicitly received, `false` if stream ended at EOF.
     */
    suspend fun readEvents(
        inputStream: InputStream,
        onEvent: suspend (SseEvent) -> Unit
    ): Boolean {
        var sawDone = false
        BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8), 8_192).use { reader ->
            var currentEventType = ""
            val dataLines = StringBuilder()
            // Buffer for fragmented JSON that a proxy/gateway splits across separate `data:` lines
            val pendingJsonFragment = StringBuilder()

            suspend fun dispatchPayload(eventType: String, rawPayload: String): Boolean {
                val trimmed = rawPayload.trim()
                if (trimmed.isEmpty()) return false
                if (trimmed == "[DONE]") {
                    sawDone = true
                    return true
                }
                if (pendingJsonFragment.isNotEmpty()) {
                    pendingJsonFragment.append(trimmed)
                    val combined = pendingJsonFragment.toString()
                    if (isBalancedJsonCandidate(combined)) {
                        pendingJsonFragment.clear()
                        onEvent(SseEvent(eventType = eventType, data = combined))
                    }
                    return false
                }
                if ((trimmed.startsWith("{") || trimmed.startsWith("[")) && !isBalancedJsonCandidate(trimmed)) {
                    // JSON object was fragmented across multiple chunks/frames — buffer until balanced!
                    pendingJsonFragment.append(trimmed)
                    return false
                }
                onEvent(SseEvent(eventType = eventType, data = trimmed))
                return false
            }

            suspend fun flushFrame(): Boolean {
                if (dataLines.isEmpty()) {
                    currentEventType = ""
                    return false
                }
                val payload = dataLines.toString()
                val evtType = currentEventType
                dataLines.clear()
                currentEventType = ""
                return dispatchPayload(evtType, payload)
            }

            while (true) {
                currentCoroutineContext().ensureActive()
                val rawLine = reader.readLine() ?: break
                val line = rawLine.removeSuffix("\r")

                if (line.isEmpty()) {
                    // Blank line terminates an SSE event frame
                    if (flushFrame()) break
                    continue
                }
                if (line.startsWith(":")) {
                    // SSE comment / heartbeat (e.g., ": OPENROUTER PROCESSING")
                    continue
                }
                when {
                    line.startsWith("event:") -> {
                        currentEventType = line.removePrefix("event:").trim()
                    }
                    line.startsWith("data:") -> {
                        val content = line.removePrefix("data:").let {
                            if (it.startsWith(" ")) it.substring(1) else it
                        }
                        if (content.trim() == "[DONE]") {
                            // Flush any pending event before terminating cleanly
                            if (dataLines.isNotEmpty()) {
                                flushFrame()
                            }
                            sawDone = true
                            break
                        }
                        if (dataLines.isEmpty()) {
                            dataLines.append(content)
                            // If this single data line is already a complete JSON object and we're not inside
                            // a multi-line payload, emit immediately on next blank line — OR if a non-standard
                            // server streams back-to-back `data:` lines without blank separators, check below!
                        } else {
                            // Check whether previous dataLines already formed a complete JSON object
                            // (some proxies omit blank lines between `data:` events!).
                            val prev = dataLines.toString().trim()
                            if ((prev.startsWith("{") || prev.startsWith("[")) && isBalancedJsonCandidate(prev)) {
                                val evtType = currentEventType
                                dataLines.clear()
                                if (dispatchPayload(evtType, prev)) break
                                dataLines.append(content)
                            } else {
                                dataLines.append('\n').append(content)
                            }
                        }
                    }
                    line.startsWith("id:") || line.startsWith("retry:") -> {
                        // Standard SSE metadata fields — ignored safely
                    }
                    else -> {
                        // Fallback for non-SSE raw JSON lines (e.g., NDJSON or error JSON returned directly)
                        val trimmed = line.trim()
                        if (trimmed.startsWith("{") || pendingJsonFragment.isNotEmpty()) {
                            if (dispatchPayload(currentEventType, trimmed)) break
                        }
                    }
                }
            }

            // EOF flush: handle streams that terminate cleanly without sending `[DONE]` or trailing blank line
            if (!sawDone) {
                if (dataLines.isNotEmpty()) {
                    flushFrame()
                }
                if (pendingJsonFragment.isNotEmpty()) {
                    val leftover = pendingJsonFragment.toString().trim()
                    pendingJsonFragment.clear()
                    if (leftover.isNotEmpty()) {
                        onEvent(SseEvent(eventType = currentEventType, data = leftover))
                    }
                }
            }
        }
        return sawDone
    }

    /**
     * Fast structural JSON balance check (respecting quoted strings & escapes) to detect
     * fragmented JSON objects split across chunks without throwing expensive parse exceptions.
     */
    internal fun isBalancedJsonCandidate(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        val first = trimmed.first()
        if (first != '{' && first != '[') return true
        var depth = 0
        var inString = false
        var escaped = false
        for (i in trimmed.indices) {
            val c = trimmed[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (c == '\\') {
                    escaped = true
                } else if (c == '"') {
                    inString = false
                }
            } else {
                when (c) {
                    '"' -> inString = true
                    '{', '[' -> depth++
                    '}', ']' -> {
                        depth--
                        if (depth < 0) return false
                    }
                }
            }
        }
        return !inString && depth == 0 && (trimmed.endsWith("}") || trimmed.endsWith("]"))
    }
}
