package com.example.data.ai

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
    EMPTY_RESPONSE_BLOCKED(isTransientRetryable = false, isPermanentClientError = false),
    EMPTY_RESPONSE_THOUGHT_ONLY(isTransientRetryable = true, isPermanentClientError = false),
    EMPTY_RESPONSE_NO_CONTENT(isTransientRetryable = true, isPermanentClientError = false),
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

    /**
     * Parses HTTP `Retry-After` header (integer seconds or HTTP-date) into milliseconds.
     */
    fun parseRetryAfterMs(headerValue: String?, nowMs: Long = System.currentTimeMillis()): Long? {
        val raw = headerValue?.trim().orEmpty()
        if (raw.isEmpty()) return null
        raw.toLongOrNull()?.let { seconds ->
            return if (seconds > 0L) seconds * 1_000L else 0L
        }
        val parsedDateMs = runCatching {
            val fmt = java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", java.util.Locale.US)
            fmt.parse(raw)?.time
        }.getOrNull()
        return parsedDateMs?.let { (it - nowMs).coerceAtLeast(0L) }
    }

    /**
     * Computes a bounded wait from `Retry-After`, scaled by test hook and capped at [maxWaitMs].
     */
    fun computeBoundedRetryAfterWaitMs(
        headerValue: String?,
        maxWaitMs: Long = 3_000L,
        nowMs: Long = System.currentTimeMillis()
    ): Long? {
        val parsed = parseRetryAfterMs(headerValue, nowMs) ?: return null
        if (parsed > maxWaitMs) return null
        val scale = backoffScaleForTesting.coerceIn(0.0, 1.0)
        return (parsed * scale).toLong().coerceAtLeast(if (scale == 0.0) 0L else 1L)
    }
}

/**
 * Redacted structured request trace entry recorded for every AI network attempt.
 * Never stores API keys, Authorization headers, or raw user prompt/PDF contents.
 */
data class AiRequestTraceEntry(
    val timestampMs: Long = System.currentTimeMillis(),
    val taskLabel: String,
    val provider: String,
    val modelId: String,
    val endpointHost: String,
    val attempt: Int,
    val httpStatus: Int?,
    val durationMs: Long,
    val outcome: String,
    val finishReason: String = "",
    val detail: String = ""
)

/**
 * Thread-safe bounded ring buffer capturing recent AI request traces for engineering diagnostics.
 */
object AiDiagnosticTraceLog {
    private const val MAX_ENTRIES = 60
    private val entries = java.util.concurrent.ConcurrentLinkedDeque<AiRequestTraceEntry>()

    fun record(entry: AiRequestTraceEntry) {
        val safeEntry = entry.copy(
            endpointHost = AiSecretRedactor.redact(entry.endpointHost).take(120),
            detail = AiSecretRedactor.redact(entry.detail).take(260)
        )
        entries.addLast(safeEntry)
        while (entries.size > MAX_ENTRIES) {
            entries.pollFirst()
        }
    }

    fun snapshot(): List<AiRequestTraceEntry> = entries.toList()

    fun clear() {
        entries.clear()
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
        val emptyRespEx = chain.filterIsInstance<com.example.domain.ai.GeminiEmptyResponseException>().firstOrNull()
        val httpEx = chain.filterIsInstance<GeminiApiHttpException>().firstOrNull()
        val interruptedEx = chain.filterIsInstance<AiStreamingInterruptedException>().firstOrNull()
        val invalidJsonEx = chain.filterIsInstance<AiInvalidJsonResponseException>().firstOrNull()
        val resolvedProvider = provider
            ?: emptyRespEx?.let { AiProvider.GEMINI }
            ?: interruptedEx?.provider
            ?: invalidJsonEx?.provider
        val resolvedModel = modelId.ifBlank {
            emptyRespEx?.inspection?.modelId ?: interruptedEx?.modelId ?: invalidJsonEx?.modelId ?: ""
        }
        val rawCombined = chain.mapNotNull { it.message?.trim() }.filter { it.isNotBlank() }.joinToString(" | ")
        val lower = rawCombined.lowercase()

        if (emptyRespEx != null) {
            val insp = emptyRespEx.inspection
            val emptyCategory = when {
                insp.cause.isDeterministicContentBlock -> AiNetworkErrorCategory.EMPTY_RESPONSE_BLOCKED
                insp.cause == com.example.domain.ai.GeminiEmptyResponseCause.THOUGHT_ONLY_MAX_TOKENS ||
                    insp.cause == com.example.domain.ai.GeminiEmptyResponseCause.THOUGHT_ONLY_STOP ||
                    insp.cause == com.example.domain.ai.GeminiEmptyResponseCause.MAX_TOKENS_EMPTY ->
                    AiNetworkErrorCategory.EMPTY_RESPONSE_THOUGHT_ONLY
                insp.cause == com.example.domain.ai.GeminiEmptyResponseCause.INTERRUPTED_STREAM ->
                    AiNetworkErrorCategory.STREAMING_INTERRUPTED
                insp.cause == com.example.domain.ai.GeminiEmptyResponseCause.MALFORMED_JSON ->
                    AiNetworkErrorCategory.INVALID_JSON_RESPONSE
                else -> AiNetworkErrorCategory.EMPTY_RESPONSE_NO_CONTENT
            }
            return AiDiagnosticError(
                category = emptyCategory,
                provider = resolvedProvider ?: AiProvider.GEMINI,
                modelId = resolvedModel,
                httpStatusCode = insp.httpStatus.takeIf { it > 0 },
                isRetryable = insp.cause.isTransientRetryable,
                userMessageAr = insp.userFriendlyMessage(isAr = true),
                userMessageEn = insp.userFriendlyMessage(isAr = false),
                redactedTechnicalDetail = insp.formatDiagnosticSummary().take(400)
            )
        }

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

    /**
     * Distinguishes a bad API route/version 404 from a model-specific 404 so callers do not
     * mis-mark healthy models as permanently unavailable due to an endpoint path mismatch.
     */
    fun isEndpointOrVersionNotFound404(errorMessage: String): Boolean {
        val lower = errorMessage.lowercase()
        val mentionsModel = lower.contains("models/") || lower.contains("model ") || lower.contains("not found for api version")
        val mentionsPath = lower.contains("requested url") || lower.contains("no route") || lower.contains("unknown method")
        return mentionsPath && !mentionsModel
    }

    private fun buildFriendlyMessages(
        category: AiNetworkErrorCategory,
        providerAr: String,
        providerEn: String
    ): Pair<String, String> = when (category) {
        AiNetworkErrorCategory.HTTP_400_INVALID_REQUEST ->
            "رفض $providerAr صيغة الطلب (HTTP 400). قد يكون أحد المعاملات أو المرفقات غير مدعوم لهذا النموذج." to
                "$providerEn ${com.example.core.uiLabel("rejected the request format (HTTP 400). A parameter or attachment may be unsupported for this model")}."
        AiNetworkErrorCategory.HTTP_401_AUTH_FAILURE ->
            "فشل التحقق من مفتاح API الخاص بـ $providerAr (HTTP 401). تأكد من صحة المفتاح في إعدادات محرك الذكاء الاصطناعي." to
                "${com.example.core.uiLabel("Authentication failed for")} $providerEn (${com.example.core.uiLabel("HTTP 401). Please check your API key in AI Engine settings")}."
        AiNetworkErrorCategory.HTTP_403_PERMISSION_DENIED ->
            "لا يملك مفتاح $providerAr صلاحية الوصول إلى هذا النموذج أو الميزة (HTTP 403)." to
                "${com.example.core.uiLabel("Your")} $providerEn ${com.example.core.uiLabel("API key does not have permission to access this model or endpoint (HTTP 403")})."
        AiNetworkErrorCategory.HTTP_404_NOT_FOUND ->
            "النموذج أو نقطة الاتصال غير متوفرة حالياً لدى $providerAr (HTTP 404). جرّب نموذجاً آخر." to
                "${com.example.core.uiLabel("The requested model or endpoint was not found on")} $providerEn (${com.example.core.uiLabel("HTTP 404). Try switching models")}."
        AiNetworkErrorCategory.HTTP_408_REQUEST_TIMEOUT ->
            "انتهت مهلة الاتصال بخادم $providerAr (HTTP 408). جرّب مرة أخرى أو اختر نموذجاً أسرع." to
                "${com.example.core.uiLabel("The request to")} $providerEn ${com.example.core.uiLabel("timed out (HTTP 408). Please retry or choose a faster model")}."
        AiNetworkErrorCategory.HTTP_413_PAYLOAD_TOO_LARGE ->
            "حجم الطلب أو الملف المرفق أكبر من الحد المسموح به لدى $providerAr (HTTP 413). قلّل عدد الصفحات أو حجم الملف." to
                "${com.example.core.uiLabel("The request or attachment exceeds")} $providerEn'${com.example.core.uiLabel("s maximum payload size (HTTP 413). Reduce pages or file size")}."
        AiNetworkErrorCategory.HTTP_429_RATE_LIMIT ->
            "تم بلوغ حد الطلبات أو الحصة المجانية لدى $providerAr (HTTP 429). انتظر قليلاً أو بدّل النموذج/المزوّد." to
                "${com.example.core.uiLabel("Rate limit or quota reached on")} $providerEn (${com.example.core.uiLabel("HTTP 429). Wait briefly or switch model/provider")}."
        AiNetworkErrorCategory.HTTP_500_INTERNAL_SERVER_ERROR ->
            "حدث خطأ داخلي مؤقت في خوادم $providerAr (HTTP 500). أعد المحاولة بعد لحظات أو بدّل النموذج." to
                "$providerEn ${com.example.core.uiLabel("encountered a temporary internal server error (HTTP 500). Retry shortly or switch models")}."
        AiNetworkErrorCategory.HTTP_502_BAD_GATEWAY ->
            "تعذّر الاتصال عبر البوابة الوسيطة لـ $providerAr (HTTP 502). أعد المحاولة." to
                "$providerEn ${com.example.core.uiLabel("returned a temporary Bad Gateway error (HTTP 502). Please retry")}."
        AiNetworkErrorCategory.HTTP_503_SERVICE_UNAVAILABLE ->
            "خوادم $providerAr مشغولة مؤقتاً بسبب الضغط العالي (HTTP 503). أعد المحاولة أو بدّل النموذج." to
                "$providerEn ${com.example.core.uiLabel("servers are temporarily overloaded (HTTP 503). Retry or switch to another model")}."
        AiNetworkErrorCategory.HTTP_504_GATEWAY_TIMEOUT ->
            "انتهت مهلة البوابة لدى $providerAr (HTTP 504). أعد المحاولة الآن." to
                "$providerEn ${com.example.core.uiLabel("gateway timed out (HTTP 504). Please retry")}."
        AiNetworkErrorCategory.STREAMING_INTERRUPTED ->
            "انقطع البث المباشر للرد أثناء التوليد. تم الاحتفاظ بالجزء الذي وصل إن وُجد." to
                "The live response stream was interrupted mid-generation. Any received partial text has been preserved."
        AiNetworkErrorCategory.EMPTY_RESPONSE_BLOCKED ->
            "حجب فلتر الأمان في $providerAr هذه الاستجابة مؤقتاً. جرّب نموذجاً آخر أو أعد صياغة الطلب." to
                "$providerEn ${com.example.core.uiLabel("safety filters blocked this response. Try another model or rephrase")}."
        AiNetworkErrorCategory.EMPTY_RESPONSE_THOUGHT_ONLY ->
            "استهلك $providerAr حد التوكنات في التفكير الداخلي دون إخراج نص ظاهر. أعد المحاولة أو بدّل النموذج." to
                "$providerEn ${com.example.core.uiLabel("exhausted output tokens on internal reasoning without visible text. Retry or switch models")}."
        AiNetworkErrorCategory.EMPTY_RESPONSE_NO_CONTENT ->
            "أعاد $providerAr استجابة بدون محتوى نصي ظاهر. أعد المحاولة أو جرّب نموذجاً آخر." to
                "$providerEn ${com.example.core.uiLabel("returned a response with no visible text content. Retry or switch models")}."
        AiNetworkErrorCategory.INVALID_JSON_RESPONSE ->
            "أعاد $providerAr استجابة غير صالحة أو غير مكتملة التنسيق. أعد المحاولة." to
                "$providerEn ${com.example.core.uiLabel("returned a malformed or invalid JSON response. Please try again")}."
        AiNetworkErrorCategory.NETWORK_UNAVAILABLE ->
            "تعذّر الاتصال بالإنترنت أو الوصول إلى خادم $providerAr. تحقق من الشبكة ثم أعد المحاولة." to
                "${com.example.core.uiLabel("Network unavailable — could not reach")} $providerEn ${com.example.core.uiLabel("servers. Check your connection and retry")}."
        AiNetworkErrorCategory.UNKNOWN_PROVIDER_ERROR ->
            "حدث خطأ غير متوقع أثناء الاتصال بـ $providerAr. يرجى المحاولة مرة أخرى." to
                "${com.example.core.uiLabel("An unexpected error occurred while communicating with")} $providerEn. ${com.example.core.uiLabel("Please try again")}."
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
 * Structured summary of an SSE stream read pass, explicitly flagging mid-JSON EOF truncation
 * and total-duration deadline interruption so callers never mistake truncated streams for success.
 */
data class SseStreamReadSummary(
    val sawDone: Boolean,
    val eventCount: Int,
    val hadTruncatedJsonAtEof: Boolean,
    val hitDeadline: Boolean = false,
    val truncatedFragmentPreview: String = ""
)

/**
 * Stateful, UTF-8 safe W3C Server-Sent Events (SSE) parser supporting:
 * - Multi-line `data:` fields assembled per event frame (terminated by blank line)
 * - Fragmented JSON split across multiple `data:` lines or TCP chunks without cross-event corruption
 * - Immediate stop on `[DONE]` sentinel or elapsed [deadlineMs]
 * - SSE comment lines (`: keep-alive`, `: OPENROUTER PROCESSING`) ignored cleanly
 * - Explicit mid-JSON EOF truncation detection via [readEventsDetailed]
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
    ): Boolean = readEventsDetailed(inputStream = inputStream, deadlineMs = 0L, onEvent = onEvent).sawDone

    /**
     * Detailed UTF-8 SSE reader returning [SseStreamReadSummary] with explicit mid-JSON EOF truncation
     * and deadline flags so streaming clients never silently treat truncated connections as clean completion.
     */
    suspend fun readEventsDetailed(
        inputStream: InputStream,
        deadlineMs: Long = 0L,
        onEvent: suspend (SseEvent) -> Unit
    ): SseStreamReadSummary {
        var sawDone = false
        var eventCount = 0
        var hadTruncatedJsonAtEof = false
        var hitDeadline = false
        var truncatedPreview = ""

        BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8), 8_192).use { reader ->
            var currentEventType = ""
            val dataLines = StringBuilder()
            val pendingJsonFragment = StringBuilder()

            suspend fun dispatchPayload(eventType: String, rawPayload: String): Boolean {
                val trimmed = rawPayload.trim()
                if (trimmed.isEmpty()) return false
                if (trimmed == "[DONE]") {
                    sawDone = true
                    return true
                }
                if (pendingJsonFragment.isNotEmpty()) {
                    // Guard against cross-event corruption: if the incoming frame is already a fresh,
                    // complete balanced JSON object, drop the stale broken fragment instead of merging them!
                    if ((trimmed.startsWith("{") || trimmed.startsWith("[")) && isBalancedJsonCandidate(trimmed)) {
                        pendingJsonFragment.clear()
                        eventCount++
                        onEvent(SseEvent(eventType = eventType, data = trimmed))
                        return false
                    }
                    pendingJsonFragment.append(trimmed)
                    val combined = pendingJsonFragment.toString()
                    if (isBalancedJsonCandidate(combined)) {
                        pendingJsonFragment.clear()
                        eventCount++
                        onEvent(SseEvent(eventType = eventType, data = combined))
                    }
                    return false
                }
                if ((trimmed.startsWith("{") || trimmed.startsWith("[")) && !isBalancedJsonCandidate(trimmed)) {
                    pendingJsonFragment.append(trimmed)
                    return false
                }
                eventCount++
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
                if (deadlineMs > 0L && System.currentTimeMillis() >= deadlineMs) {
                    hitDeadline = true
                    break
                }
                val rawLine = reader.readLine() ?: break
                if (deadlineMs > 0L && System.currentTimeMillis() >= deadlineMs) {
                    hitDeadline = true
                    break
                }
                val line = rawLine.removeSuffix("\r")

                if (line.isEmpty()) {
                    if (flushFrame()) break
                    continue
                }
                if (line.startsWith(":")) {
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
                            if (dataLines.isNotEmpty()) {
                                flushFrame()
                            }
                            sawDone = true
                            break
                        }
                        if (dataLines.isEmpty()) {
                            dataLines.append(content)
                        } else {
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
                        val trimmed = line.trim()
                        if (trimmed.startsWith("{") || pendingJsonFragment.isNotEmpty()) {
                            if (dispatchPayload(currentEventType, trimmed)) break
                        }
                    }
                }
            }

            if (!sawDone && !hitDeadline) {
                if (dataLines.isNotEmpty()) {
                    flushFrame()
                }
                if (pendingJsonFragment.isNotEmpty()) {
                    val leftover = pendingJsonFragment.toString().trim()
                    pendingJsonFragment.clear()
                    if (leftover.isNotEmpty()) {
                        if ((leftover.startsWith("{") || leftover.startsWith("[")) && !isBalancedJsonCandidate(leftover)) {
                            hadTruncatedJsonAtEof = true
                            truncatedPreview = AiSecretRedactor.redact(leftover).take(120)
                        } else {
                            eventCount++
                            onEvent(SseEvent(eventType = currentEventType, data = leftover))
                        }
                    }
                }
            }
        }
        return SseStreamReadSummary(
            sawDone = sawDone,
            eventCount = eventCount,
            hadTruncatedJsonAtEof = hadTruncatedJsonAtEof,
            hitDeadline = hitDeadline,
            truncatedFragmentPreview = truncatedPreview
        )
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
