package com.example.data.ai

import android.graphics.Bitmap
import com.example.core.AiFallbackPolicy
import com.example.core.AppLanguage
import com.example.core.AppLogger
import com.example.core.StudyErrorFormatter
import com.example.data.local.PdfChunkEntity
import com.example.data.remote.StudyMode
import com.example.data.remote.TutorChatMessage
import com.example.domain.ai.AiCallAuditContext
import com.example.domain.ai.AiTaskProfile
import com.example.domain.ai.GeminiEmptyResponseCause
import com.example.domain.ai.GeminiEmptyResponseException
import com.example.domain.ai.GeminiResponseInspection
import com.example.domain.ai.GeminiThinkingConfigResolver
import com.example.domain.ai.ResolvedThinkingConfig
import com.example.domain.ai.StreamingUsageAccumulator
import com.example.domain.ai.TokenEstimator
import com.example.domain.language.AcademicQualityResult
import com.example.domain.pdf.PdfSelectionAiAction
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.UsageMetadata
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal const val AI_TAG = "StudyAiService"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 45_000L
private const val REST_CASCADE_TIMEOUT_MS = 65_000L
internal const val FALLBACK_TIMEOUT_MS = 35_000L
private const val STREAM_FIRST_CHUNK_TIMEOUT_MS = 45_000L
private const val STREAM_IDLE_CHUNK_TIMEOUT_MS = 25_000L
private const val STREAM_MAX_TOTAL_DURATION_MS = 120_000L
private const val DEFAULT_MAX_OUTPUT_TOKENS = 8192
private const val MAX_INLINE_PDF_TOTAL_BYTES = 4L * 1024L * 1024L // Fast & reliable inline PDF cap (4 MB)
private const val MAX_INLINE_PDF_COUNT = 2
internal const val MAX_CASCADE_CANDIDATES = 3
private const val MAX_CONTINUATION_PASSES = 2

// Exceptions, completeness validator, and inline PDF payload models
// (MaxTokensTruncatedException, IncompleteStreamException, AiCompletenessValidator,
// PdfInlineSource, PdfPageSnapshot) live in StudyAiServiceTypes.kt.

/**
 * Primary AI orchestration service routing study, solver, OCR, knowledge-base, and
 * autonomous professor calls across Firebase AI Logic, direct Gemini REST fallback,
 * and optional user-configured external providers with streaming completeness validation.
 */
class StudyAiService(
    private val customApiKeyProvider: suspend () -> String = { "" },
    private val providerApiKeysProvider: suspend () -> ProviderApiKeys = {
        ProviderApiKeys(geminiKey = customApiKeyProvider())
    },
    internal val isOnlineProvider: () -> Boolean = { true },
    internal val onUsageRecorded: (AiUsageEvent) -> Unit = {}
) {

    private val modelCache = ConcurrentHashMap<String, GenerativeModel>()

    val autonomousTutorClient: AutonomousTutorAiClient = AutonomousTutorAiClient(
        customApiKeyProvider = customApiKeyProvider,
        providerApiKeysProvider = providerApiKeysProvider,
        isOnlineProvider = isOnlineProvider,
        onUsageRecorded = onUsageRecorded
    )

    internal suspend fun resolveProviderApiKeys(): ProviderApiKeys {
        val keys = providerApiKeysProvider()
        return if (keys.geminiKey.isBlank()) {
            val legacy = customApiKeyProvider().trim()
            if (legacy.isNotEmpty()) keys.copy(geminiKey = legacy) else keys
        } else {
            keys
        }
    }

    internal fun emitUsageValues(
        modelId: String,
        taskLabel: String,
        prompt: Int,
        output: Int,
        total: Int,
        usageMetadataAvailable: Boolean = true,
        durationMs: Long = 0L,
        retried: Boolean = false,
        retryReason: String = "",
        thoughtsTokens: Int = 0,
        cachedContentTokens: Int = 0,
        estimatedInputTokens: Int = 0,
        finishReason: String = "",
        status: String = "SUCCESS",
        errorMessage: String = "",
        thinkingConfigLabel: String = "DEFAULT",
        transport: String = "FIREBASE_SDK",
        retryAttempt: Int = 0,
        payloadHash: String = "",
        auditContext: AiCallAuditContext = AiCallAuditContext(),
        requestedModelId: String = modelId,
        wasFallback: Boolean = false,
        wasRouted: Boolean = false,
        routingNote: String = ""
    ) {
        val safeTotal = if (usageMetadataAvailable) {
            if (total > 0) total else (prompt + output + thoughtsTokens)
        } else {
            0
        }
        runCatching {
            onUsageRecorded(
                AiUsageEvent(
                    modelId = modelId,
                    taskLabel = taskLabel,
                    promptTokens = if (usageMetadataAvailable) prompt else 0,
                    outputTokens = if (usageMetadataAvailable) output else 0,
                    totalTokens = safeTotal,
                    usageMetadataAvailable = usageMetadataAvailable,
                    apiRequestCount = 1,
                    durationMs = durationMs,
                    retried = retried || retryAttempt > 0,
                    retryReason = retryReason,
                    status = status,
                    requestId = TokenEstimator.newRequestId(),
                    parentOperationId = auditContext.parentOperationId,
                    documentId = auditContext.documentId,
                    documentFingerprint = auditContext.documentFingerprint,
                    stage = auditContext.stage.ifBlank { taskLabel },
                    pageNumbersCsv = auditContext.pageNumbersCsv,
                    batchIndex = auditContext.batchIndex,
                    waveIndex = auditContext.waveIndex,
                    thinkingConfigLabel = thinkingConfigLabel,
                    transport = transport,
                    retryAttempt = retryAttempt,
                    estimatedInputTokens = estimatedInputTokens,
                    thoughtsTokens = if (usageMetadataAvailable) thoughtsTokens else 0,
                    cachedContentTokens = if (usageMetadataAvailable) cachedContentTokens else 0,
                    finishReason = finishReason,
                    payloadHash = payloadHash,
                    errorMessage = errorMessage.take(240),
                    requestedModelId = requestedModelId.ifBlank { modelId },
                    wasFallback = wasFallback,
                    wasRouted = wasRouted,
                    routingNote = routingNote
                )
            )
        }
    }

    private fun resolveFirebaseThinkingLevel(
        modelId: String,
        @Suppress("UNUSED_PARAMETER") taskProfile: AiTaskProfile
    ): com.google.firebase.ai.type.ThinkingLevel? {
        val norm = modelId.trim().lowercase()
        return when {
            norm.startsWith("gemini-3.5-flash-lite") ->
                com.google.firebase.ai.type.ThinkingLevel.MINIMAL
            norm.startsWith("gemini-4-hydrogen") || norm.startsWith("gemini-3.8-flash") || norm.startsWith("gemini-3.6-flash") ->
                com.google.firebase.ai.type.ThinkingLevel.LOW
            norm.startsWith("gemini-4-argon") ->
                com.google.firebase.ai.type.ThinkingLevel.LOW
            else -> null
        }
    }

    internal fun getGeneralModel(
        modelId: String,
        taskProfile: AiTaskProfile = AiTaskProfile.DEEP_TEACHING,
        maxOutputTokensLimit: Int = DEFAULT_MAX_OUTPUT_TOKENS
    ): GenerativeModel {
        val resolvedThinking = GeminiThinkingConfigResolver.resolve(modelId, taskProfile)
        val sdkLevel = resolveFirebaseThinkingLevel(modelId, taskProfile)
        val cacheKey = "general::$modelId::${resolvedThinking.label}::${sdkLevel?.toString().orEmpty()}::$maxOutputTokensLimit"
        return modelCache.getOrPut(cacheKey) {
            studyFirebaseAi.generativeModel(
                modelName = modelId,
                generationConfig = generationConfig {
                    maxOutputTokens = maxOutputTokensLimit
                    if (sdkLevel != null) {
                        thinkingConfig = thinkingConfig {
                            thinkingLevel = sdkLevel
                        }
                    } else {
                        resolvedThinking.thinkingBudget?.let { budget ->
                            thinkingConfig = thinkingConfig {
                                thinkingBudget = budget
                            }
                        }
                    }
                }
            )
        }
    }

    private fun getStructuredModel(
        modelId: String,
        schemaKey: String,
        schema: Schema,
        taskProfile: AiTaskProfile = AiTaskProfile.STRUCTURED_JSON,
        maxOutputTokensLimit: Int = DEFAULT_MAX_OUTPUT_TOKENS
    ): GenerativeModel {
        val resolvedThinking = GeminiThinkingConfigResolver.resolve(modelId, taskProfile)
        val sdkLevel = resolveFirebaseThinkingLevel(modelId, taskProfile)
        val cacheKey = "$schemaKey::$modelId::${resolvedThinking.label}::${sdkLevel?.toString().orEmpty()}::$maxOutputTokensLimit"
        return modelCache.getOrPut(cacheKey) {
            studyFirebaseAi.generativeModel(
                modelName = modelId,
                generationConfig = generationConfig {
                    responseMimeType = "application/json"
                    responseSchema = schema
                    maxOutputTokens = maxOutputTokensLimit
                    if (sdkLevel != null) {
                        thinkingConfig = thinkingConfig {
                            thinkingLevel = sdkLevel
                        }
                    } else {
                        resolvedThinking.thinkingBudget?.let { budget ->
                            thinkingConfig = thinkingConfig {
                                thinkingBudget = budget
                            }
                        }
                    }
                }
            )
        }
    }

    internal fun emitUsage(
        modelId: String,
        taskLabel: String,
        meta: UsageMetadata?,
        durationMs: Long = 0L,
        retried: Boolean = false,
        retryReason: String = "",
        estimatedInputTokens: Int = 0,
        finishReason: String = "",
        status: String = "SUCCESS",
        errorMessage: String = "",
        thinkingConfigLabel: String = "DEFAULT",
        transport: String = "FIREBASE_SDK",
        retryAttempt: Int = 0,
        payloadHash: String = "",
        auditContext: AiCallAuditContext = AiCallAuditContext(),
        requestedModelId: String = modelId,
        wasFallback: Boolean = false,
        wasRouted: Boolean = false,
        routingNote: String = ""
    ) {
        val available = meta != null
        val prompt = meta?.promptTokenCount ?: 0
        val output = meta?.candidatesTokenCount ?: 0
        val thoughts = meta?.thoughtsTokenCount ?: 0
        val cached = meta?.cachedContentTokenCount ?: 0
        val total = meta?.totalTokenCount ?: (prompt + output + thoughts)
        if (thoughts > 0 || status != "SUCCESS") {
            AppLogger.d(AI_TAG, "$taskLabel ($modelId) [$status/$thinkingConfigLabel]: in=$prompt, out=$output, thoughts=$thoughts, cached=$cached, total=$total (${durationMs}ms)")
        }
        emitUsageValues(
            modelId = modelId,
            taskLabel = taskLabel,
            prompt = prompt,
            output = output,
            total = total,
            usageMetadataAvailable = available,
            durationMs = durationMs,
            retried = retried,
            retryReason = retryReason,
            thoughtsTokens = thoughts,
            cachedContentTokens = cached,
            estimatedInputTokens = estimatedInputTokens,
            finishReason = finishReason,
            status = status,
            errorMessage = errorMessage,
            thinkingConfigLabel = thinkingConfigLabel,
            transport = transport,
            retryAttempt = retryAttempt,
            payloadHash = payloadHash,
            auditContext = auditContext,
            requestedModelId = requestedModelId,
            wasFallback = wasFallback,
            wasRouted = wasRouted,
            routingNote = routingNote
        )
    }


    /**
     * Builds primary multimodal payload (attaches raw PDFs up to 4 MB total for fast full-document fidelity;
     * falls back to lightweight rendered page JPEG snapshots when PDFs exceed 4 MB).
     */
    private suspend fun buildPrimaryContent(
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        textPrompt: String
    ): Content = withContext(Dispatchers.IO) {
        val attachedFiles = mutableListOf<Pair<String, ByteArray>>()
        var totalBytes = 0L

        for (src in pdfSources.take(MAX_INLINE_PDF_COUNT)) {
            if (!src.file.exists() || !src.file.canRead()) continue
            val len = src.file.length()
            if (len <= 0L || totalBytes + len > MAX_INLINE_PDF_TOTAL_BYTES) continue
            val bytes = runCatching { src.file.readBytes() }.getOrNull() ?: continue
            attachedFiles.add(src.displayName to bytes)
            totalBytes += bytes.size
        }

        content {
            if (attachedFiles.isNotEmpty()) {
                attachedFiles.forEach { (name, bytes) ->
                    text("ATTACHED PDF DOCUMENT — Exact fileName to cite: \"$name\"")
                    inlineData(bytes, "application/pdf")
                }
            } else {
                pageSnapshots.forEach { snap ->
                    text("PDF PAGE IMAGE — fileName: \"${snap.fileName}\", page: ${snap.pageNumber}")
                    inlineData(snap.jpegBytes, "image/jpeg")
                }
            }
            text(textPrompt)
        }
    }

    private suspend fun buildPrimaryRestParts(
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>
    ): List<RestInlinePart> = withContext(Dispatchers.IO) {
        val parts = mutableListOf<RestInlinePart>()
        var totalBytes = 0L

        for (src in pdfSources.take(MAX_INLINE_PDF_COUNT)) {
            if (!src.file.exists() || !src.file.canRead()) continue
            val len = src.file.length()
            if (len <= 0L || totalBytes + len > MAX_INLINE_PDF_TOTAL_BYTES) continue
            val bytes = runCatching { src.file.readBytes() }.getOrNull() ?: continue
            parts.add(
                RestInlinePart(
                    mimeType = "application/pdf",
                    bytes = bytes,
                    label = "ATTACHED PDF DOCUMENT — Exact fileName to cite: \"${src.displayName}\""
                )
            )
            totalBytes += bytes.size
        }

        if (parts.isEmpty()) {
            pageSnapshots.take(4).forEach { snap ->
                parts.add(
                    RestInlinePart(
                        mimeType = "image/jpeg",
                        bytes = snap.jpegBytes,
                        label = "PDF PAGE IMAGE — fileName: \"${snap.fileName}\", page: ${snap.pageNumber}"
                    )
                )
            }
        }
        parts
    }

    private fun buildCompactRestParts(pageSnapshots: List<PdfPageSnapshot>): List<RestInlinePart> =
        pageSnapshots.take(4).map { snap ->
            RestInlinePart(
                mimeType = "image/jpeg",
                bytes = snap.jpegBytes,
                label = "PDF PAGE IMAGE — fileName: \"${snap.fileName}\", page: ${snap.pageNumber}"
            )
        }

    /**
     * Compact fallback payload using lightweight page JPEG snapshots + RAG text excerpts
     * (never exceeds ~300 KB so Gemini responds rapidly even when raw PDF bytes fail or time out).
     */
    private fun buildCompactFallbackContent(
        pageSnapshots: List<PdfPageSnapshot>,
        textPrompt: String
    ): Content = content {
        pageSnapshots.take(4).forEach { snap ->
            text("PDF PAGE IMAGE — fileName: \"${snap.fileName}\", page: ${snap.pageNumber}")
            inlineData(snap.jpegBytes, "image/jpeg")
        }
        text(textPrompt)
    }

    /**
     * Executes a unary Gemini request with the user's selected Gemini model + automatic resilient fallback:
     * 1) Primary selected Gemini model with primary multimodal content
     * 2) On timeout OR any transient/payload exception -> Gemini 3.5 Flash-Lite with compact visual/text payload.
     */
    internal suspend fun generateWithResilientFallback(
        selectedModel: GeminiModelOption,
        schemaKey: String,
        schema: Schema,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        textPrompt: String,
        taskLabel: String,
        taskProfile: AiTaskProfile = AiTaskProfile.STRUCTURED_JSON,
        auditContext: AiCallAuditContext = AiCallAuditContext(),
        maxOutputTokensLimit: Int = DEFAULT_MAX_OUTPUT_TOKENS,
        propagateMaxTokens: Boolean = false
    ): String = withContext(Dispatchers.IO) {
        if (!isOnlineProvider()) {
            throw java.io.IOException("Device is offline — internet connection is required for $taskLabel.")
        }
        val startedMs = System.currentTimeMillis()
        val deadlineMs = startedMs + REST_CASCADE_TIMEOUT_MS
        fun remainingBudgetMs(): Long = (deadlineMs - System.currentTimeMillis()).coerceAtLeast(0L)
        var retried = false
        var retryReason = ""
        val payloadHash = TokenEstimator.shortSha256("$schemaKey|$textPrompt")
        val estimatedInputTokens = TokenEstimator.estimateTextTokens(textPrompt) +
            pageSnapshots.size * 516 +
            pdfSources.size * 1_200
        val providerKeys = resolveProviderApiKeys()
        val customApiKey = providerKeys.geminiKey.trim()
        val effectiveGeminiModel = GeminiThinkingConfigResolver.studyModel(taskProfile, taskLabel)
        val primaryThinking = GeminiThinkingConfigResolver.resolve(effectiveGeminiModel.modelId, taskProfile)
        if (customApiKey.isEmpty() && MeteredStudy.enabled) {
            return@withContext extractJsonObject(MeteredStudy.generate(effectiveGeminiModel,
                GeminiDirectRestClient.appendJsonContractToPrompt(textPrompt, schemaKey),
                buildPrimaryRestParts(pdfSources, pageSnapshots), true, maxOutputTokensLimit, taskLabel, onUsageRecorded))
        }
        var customKeyError: Throwable? = null

        if (customApiKey.isNotEmpty()) {
            val primaryParts = buildPrimaryRestParts(pdfSources, pageSnapshots)
            val candidates = GeminiDirectRestClient.candidateRestModels(effectiveGeminiModel)
            var restAttemptCount = 0
            val primaryBudgetMs = remainingBudgetMs().coerceAtLeast(15_000L)
            try {
                val res = withTimeout(primaryBudgetMs + 5_000L) {
                    GeminiDirectRestClient.generateContent(
                        apiKey = customApiKey,
                        modelCandidates = candidates,
                        inlineParts = primaryParts,
                        textPrompt = textPrompt,
                        responseSchemaKey = schemaKey,
                        readTimeoutMs = 45_000,
                        maxOutputTokens = maxOutputTokensLimit,
                        thinkingBudget = primaryThinking.thinkingBudget,
                        maxCascadeModels = MAX_CASCADE_CANDIDATES,
                        totalBudgetMs = primaryBudgetMs,
                        taskLabel = taskLabel,
                        onAttemptFailed = { failedModel, statusCode, errMsg ->
                            restAttemptCount++
                            emitUsageValues(
                                modelId = failedModel,
                                taskLabel = taskLabel,
                                prompt = 0,
                                output = 0,
                                total = 0,
                                usageMetadataAvailable = false,
                                durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                                retried = restAttemptCount > 1,
                                retryReason = statusCode?.let { "HTTP $it" } ?: "RestError",
                                estimatedInputTokens = estimatedInputTokens,
                                status = "FAILED",
                                errorMessage = errMsg,
                                thinkingConfigLabel = GeminiThinkingConfigResolver.resolve(failedModel, taskProfile).label,
                                transport = "DIRECT_REST",
                                retryAttempt = restAttemptCount,
                                payloadHash = payloadHash,
                                auditContext = auditContext
                            )
                        }
                    )
                }
                val usedThinkingLabel = GeminiThinkingConfigResolver.resolve(res.modelUsed, taskProfile).label
                val isTruncated = isTokenLimitFinishReason(res.usage.finishReason)
                emitUsageValues(
                    modelId = res.modelUsed,
                    taskLabel = taskLabel,
                    prompt = res.usage.promptTokens,
                    output = res.usage.outputTokens,
                    total = res.usage.totalTokens,
                    usageMetadataAvailable = res.usage.usageMetadataAvailable,
                    durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                    retried = retried || restAttemptCount > 0,
                    retryReason = retryReason,
                    thoughtsTokens = res.usage.thoughtsTokens,
                    cachedContentTokens = res.usage.cachedContentTokens,
                    estimatedInputTokens = estimatedInputTokens,
                    finishReason = res.usage.finishReason,
                    status = if (isTruncated) "TRUNCATED" else "SUCCESS",
                    thinkingConfigLabel = usedThinkingLabel,
                    transport = "DIRECT_REST",
                    retryAttempt = restAttemptCount,
                    payloadHash = payloadHash,
                    auditContext = auditContext,
                    requestedModelId = res.requestedModelId,
                    wasFallback = res.wasFallback,
                    wasRouted = res.wasRouted,
                    routingNote = res.routingNote
                )
                if (isTruncated && propagateMaxTokens) {
                    throw MaxTokensTruncatedException(res.modelUsed, res.text.trim())
                }
                return@withContext extractJsonObject(res.text.trim())
            } catch (e: MaxTokensTruncatedException) {
                throw e
            } catch (e: CancellationException) {
                if (e !is TimeoutCancellationException) throw e
                customKeyError = e
                retried = true
                retryReason = "Timeout"
                emitUsageValues(
                    modelId = selectedModel.modelId,
                    taskLabel = taskLabel,
                    prompt = 0,
                    output = 0,
                    total = 0,
                    usageMetadataAvailable = false,
                    durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                    retried = true,
                    retryReason = "Timeout",
                    estimatedInputTokens = estimatedInputTokens,
                    status = "FAILED",
                    errorMessage = "REST timeout",
                    thinkingConfigLabel = primaryThinking.label,
                    transport = "DIRECT_REST",
                    retryAttempt = restAttemptCount + 1,
                    payloadHash = payloadHash,
                    auditContext = auditContext
                )
                AppLogger.w(AI_TAG, "$taskLabel timed out via custom API key; checking compact fallback", e)
            } catch (e: GeminiApiHttpException) {
                val isBadKey = e.statusCode == 401 || e.statusCode == 403 ||
                    e.message.contains("API key not valid", ignoreCase = true) ||
                    e.message.contains("API_KEY_INVALID", ignoreCase = true)
                if (isBadKey) {
                    throw e
                }
                customKeyError = e
                retried = true
                retryReason = "HTTP ${e.statusCode}"
                AppLogger.w(AI_TAG, "$taskLabel custom key exhausted REST candidates (${e.message})")
            } catch (e: java.io.IOException) {
                if (e is java.net.UnknownHostException || e is java.net.ConnectException || !isOnlineProvider()) {
                    throw e
                }
                customKeyError = e
                retried = true
                retryReason = "Network"
            }

            // If heavy inline media was attached and primary REST timed out, hit 413, or hit 503 overload,
            // retry ONCE with genuinely smaller compact media strictly within the remaining unified budget.
            val httpCode = (customKeyError as? GeminiApiHttpException)?.statusCode
            val compactBudgetMs = remainingBudgetMs()
            val canTryCompactRest = compactBudgetMs >= 15_000L &&
                isOnlineProvider() &&
                (httpCode == 413 || ((pdfSources.isNotEmpty() || pageSnapshots.size > 2) &&
                    httpCode != 400 && httpCode != 401 && httpCode != 403 && httpCode != 429))
            if (canTryCompactRest) {
                val compact = buildCompactRestParts(pageSnapshots)
                val primaryBytes = primaryParts.sumOf { it.bytes.size }
                val compactBytes = compact.sumOf { it.bytes.size }
                if (compactBytes < primaryBytes) {
                    val compactRes = runCatching {
                        val refreshedCandidates = GeminiDirectRestClient.candidateRestModels(effectiveGeminiModel)
                        withTimeout(compactBudgetMs + 3_000L) {
                            GeminiDirectRestClient.generateContent(
                                apiKey = customApiKey,
                                modelCandidates = refreshedCandidates,
                                inlineParts = compact,
                                textPrompt = textPrompt,
                                responseSchemaKey = schemaKey,
                                readTimeoutMs = compactBudgetMs.toInt().coerceIn(15_000, 30_000),
                                maxOutputTokens = maxOutputTokensLimit,
                                thinkingBudget = null,
                                maxCascadeModels = 2,
                                totalBudgetMs = compactBudgetMs,
                                taskLabel = "$taskLabel:CompactRescue"
                            )
                        }
                    }.getOrNull()
                    if (compactRes != null) {
                        emitUsageValues(
                            modelId = compactRes.modelUsed,
                            taskLabel = taskLabel,
                            prompt = compactRes.usage.promptTokens,
                            output = compactRes.usage.outputTokens,
                            total = compactRes.usage.totalTokens,
                            usageMetadataAvailable = compactRes.usage.usageMetadataAvailable,
                            durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                            retried = true,
                            retryReason = "CompactRestRescue",
                            thoughtsTokens = compactRes.usage.thoughtsTokens,
                            cachedContentTokens = compactRes.usage.cachedContentTokens,
                            estimatedInputTokens = estimatedInputTokens,
                            finishReason = compactRes.usage.finishReason,
                            status = "SUCCESS",
                            thinkingConfigLabel = GeminiThinkingConfigResolver.resolve(compactRes.modelUsed, taskProfile).label,
                            transport = "DIRECT_REST",
                            retryAttempt = restAttemptCount + 1,
                            payloadHash = payloadHash,
                            auditContext = auditContext,
                            requestedModelId = compactRes.requestedModelId,
                            wasFallback = compactRes.wasFallback,
                            wasRouted = compactRes.wasRouted,
                            routingNote = compactRes.routingNote
                        )
                        return@withContext extractJsonObject(compactRes.text.trim())
                    }
                }
            }

            throw customKeyError
        }

        if (!isOnlineProvider()) {
            throw customKeyError ?: java.io.IOException("Device is offline — internet connection is required.")
        }

        try {
            com.example.core.prepareFirebaseAppCheckForRequest()
        } catch (e: IllegalStateException) {
            throw customKeyError ?: e
        }
        val candidateIds = AiFallbackPolicy.buildCandidateModelIds(effectiveGeminiModel).take(MAX_CASCADE_CANDIDATES)
        val primaryInput = buildPrimaryContent(pdfSources, pageSnapshots, textPrompt)
        val compactInput by lazy { buildCompactFallbackContent(pageSnapshots, textPrompt) }
        val contractPrompt by lazy { GeminiDirectRestClient.appendJsonContractToPrompt(textPrompt, schemaKey) }
        val schemaFreeCompactInput by lazy { buildCompactFallbackContent(pageSnapshots, contractPrompt) }
        var lastError: Throwable? = customKeyError

        for ((idx, modelId) in candidateIds.withIndex()) {
            if (!isOnlineProvider()) {
                lastError = java.io.IOException("Connection lost during $taskLabel.")
                break
            }
            val sdkRemainingMs = remainingBudgetMs()
            if (idx > 0 && sdkRemainingMs < 8_000L) break
            val attemptStartedMs = System.currentTimeMillis()
            val resolvedThinking = GeminiThinkingConfigResolver.resolve(modelId, taskProfile)
            val model = getStructuredModel(modelId, schemaKey, schema, taskProfile, maxOutputTokensLimit)
            val inputPayload = if (idx == 0) primaryInput else compactInput
            val timeout = sdkRemainingMs
                .coerceAtLeast(10_000L)
                .coerceAtMost(if (idx == 0) PRIMARY_TIMEOUT_MS else FALLBACK_TIMEOUT_MS)
            try {
                val response = withTimeout(timeout) {
                    PlanPreview.request { com.example.core.withAppCheckRecovery { model.generateContent(inputPayload) } }
                }
                val finishReason = response.candidates.firstOrNull()?.finishReason?.name.orEmpty().trim()
                val text = response.text?.trim()
                val isTruncated = isTokenLimitFinishReason(finishReason)
                if (!text.isNullOrBlank()) {
                    AiFallbackPolicy.markModelHealthy(modelId)
                    val sdkExec = AiFallbackPolicy.resolveExecutionMetadata(
                        requestedModelId = selectedModel.modelId,
                        attemptedModelId = modelId,
                        reportedModelVersion = ""
                    )
                    emitUsage(
                        modelId = modelId,
                        taskLabel = taskLabel,
                        meta = response.usageMetadata,
                        durationMs = (System.currentTimeMillis() - attemptStartedMs).coerceAtLeast(1L),
                        retried = retried || idx > 0,
                        retryReason = if (idx > 0 && retryReason.isBlank()) "ModelFallback" else retryReason,
                        estimatedInputTokens = estimatedInputTokens,
                        finishReason = finishReason,
                        status = if (isTruncated) "TRUNCATED" else "SUCCESS",
                        thinkingConfigLabel = resolvedThinking.label,
                        transport = "FIREBASE_SDK",
                        retryAttempt = idx,
                        payloadHash = payloadHash,
                        auditContext = auditContext,
                        requestedModelId = sdkExec.requestedModelId,
                        wasFallback = sdkExec.wasFallback,
                        wasRouted = sdkExec.wasRouted,
                        routingNote = sdkExec.routingNote
                    )
                    if (isTruncated && propagateMaxTokens) {
                        throw MaxTokensTruncatedException(modelId, text)
                    }
                    return@withContext extractJsonObject(text)
                }
                emitUsage(
                    modelId = modelId,
                    taskLabel = taskLabel,
                    meta = response.usageMetadata,
                    durationMs = (System.currentTimeMillis() - attemptStartedMs).coerceAtLeast(1L),
                    retried = retried || idx > 0,
                    retryReason = "EmptyResponse",
                    estimatedInputTokens = estimatedInputTokens,
                    finishReason = finishReason,
                    status = "FAILED",
                    errorMessage = "Empty response",
                    thinkingConfigLabel = resolvedThinking.label,
                    transport = "FIREBASE_SDK",
                    retryAttempt = idx,
                    payloadHash = payloadHash,
                    auditContext = auditContext
                )
                lastError = IllegalStateException("Empty response from Gemini ($taskLabel on $modelId).")
            } catch (e: MaxTokensTruncatedException) {
                throw e
            } catch (e: TimeoutCancellationException) {
                AppLogger.w(AI_TAG, "$taskLabel timed out on $modelId; cascading", e)
                emitUsage(
                    modelId = modelId,
                    taskLabel = taskLabel,
                    meta = null,
                    durationMs = (System.currentTimeMillis() - attemptStartedMs).coerceAtLeast(1L),
                    retried = true,
                    retryReason = "Timeout",
                    estimatedInputTokens = estimatedInputTokens,
                    status = "FAILED",
                    errorMessage = "Timeout",
                    thinkingConfigLabel = resolvedThinking.label,
                    transport = "FIREBASE_SDK",
                    retryAttempt = idx,
                    payloadHash = payloadHash,
                    auditContext = auditContext
                )
                lastError = e
                retried = true
                retryReason = "Timeout"
            } catch (e: CancellationException) {
                throw e
            } catch (e: com.google.firebase.ai.type.ResponseStoppedException) {
                val stoppedReason = e.response.candidates.firstOrNull()?.finishReason?.name.orEmpty().trim()
                val partialText = runCatching { e.response.text?.trim().orEmpty() }.getOrDefault("")
                AppLogger.w(AI_TAG, "$taskLabel stopped early on $modelId ($stoppedReason, ${partialText.length} chars)", e)
                emitUsage(
                    modelId = modelId,
                    taskLabel = taskLabel,
                    meta = e.response.usageMetadata,
                    durationMs = (System.currentTimeMillis() - attemptStartedMs).coerceAtLeast(1L),
                    retried = retried || idx > 0,
                    retryReason = stoppedReason.ifBlank { "ResponseStopped" },
                    estimatedInputTokens = estimatedInputTokens,
                    finishReason = stoppedReason,
                    status = if (isTokenLimitFinishReason(stoppedReason)) "TRUNCATED" else "FAILED",
                    errorMessage = stoppedReason,
                    thinkingConfigLabel = resolvedThinking.label,
                    transport = "FIREBASE_SDK",
                    retryAttempt = idx,
                    payloadHash = payloadHash,
                    auditContext = auditContext
                )
                lastError = e
                if (isBlockedFinishReason(stoppedReason)) {
                    break
                }
                if (isTokenLimitFinishReason(stoppedReason) && propagateMaxTokens) {
                    throw MaxTokensTruncatedException(modelId, partialText, e)
                }
                retried = true
                retryReason = stoppedReason.ifBlank { "ResponseStopped" }
                if (isTokenLimitFinishReason(stoppedReason) && idx == 0) {
                    val rescueStart = System.currentTimeMillis()
                    val rescueResult = runCatching {
                        val generalModel = getGeneralModel(modelId, AiTaskProfile.DEEP_TEACHING, maxOutputTokensLimit)
                        withTimeout(FALLBACK_TIMEOUT_MS) {
                            PlanPreview.request { com.example.core.withAppCheckRecovery { generalModel.generateContent(schemaFreeCompactInput) } }
                        }
                    }.getOrNull()
                    val rescueText = rescueResult?.text?.trim()
                    if (!rescueText.isNullOrBlank()) {
                        AiFallbackPolicy.markModelHealthy(modelId)
                        emitUsage(
                            modelId = modelId,
                            taskLabel = taskLabel,
                            meta = rescueResult.usageMetadata,
                            durationMs = (System.currentTimeMillis() - rescueStart).coerceAtLeast(1L),
                            retried = true,
                            retryReason = "CompactTokenRescue",
                            estimatedInputTokens = estimatedInputTokens,
                            finishReason = rescueResult.candidates.firstOrNull()?.finishReason?.name.orEmpty(),
                            status = "SUCCESS",
                            thinkingConfigLabel = resolvedThinking.label,
                            transport = "FIREBASE_SDK",
                            retryAttempt = idx + 1,
                            payloadHash = payloadHash,
                            auditContext = auditContext
                        )
                        return@withContext extractJsonObject(rescueText)
                    }
                    break
                }
            } catch (e: Exception) {
                AppLogger.w(AI_TAG, "$taskLabel failed on $modelId (${e.message}); checking quota/cascade", e)
                emitUsage(
                    modelId = modelId,
                    taskLabel = taskLabel,
                    meta = null,
                    durationMs = (System.currentTimeMillis() - attemptStartedMs).coerceAtLeast(1L),
                    retried = retried || idx > 0,
                    retryReason = e.javaClass.simpleName,
                    estimatedInputTokens = estimatedInputTokens,
                    status = "FAILED",
                    errorMessage = e.message.orEmpty(),
                    thinkingConfigLabel = resolvedThinking.label,
                    transport = "FIREBASE_SDK",
                    retryAttempt = idx,
                    payloadHash = payloadHash,
                    auditContext = auditContext
                )
                lastError = e
                val errCat = AiRequestRetryPolicy.classifyError(e)
                if (resolvedThinking.thinkingBudget != null &&
                    errCat == AiErrorCategory.INVALID_REQUEST &&
                    GeminiThinkingConfigResolver.isThinkingConfigRejection(e.message.orEmpty())
                ) {
                    GeminiThinkingConfigResolver.markModelRejectedThinkingBudget(modelId)
                }
                if (StudyErrorFormatter.isAuthOrAppCheckError(e)) {
                    if (StudyErrorFormatter.isAppCheckError(e)) com.example.core.markAppCheckFallbackRejected()
                    if (customKeyError != null) {
                        lastError = customKeyError
                    }
                    break
                }
                if (errCat == AiErrorCategory.NETWORK_ERROR) {
                    break
                }
                val isQuota = StudyErrorFormatter.isQuotaExhaustedError(e)
                val isUnavailable = StudyErrorFormatter.isModelUnavailableOrNotFoundError(e)
                if (isQuota || isUnavailable) {
                    AiFallbackPolicy.markModelExhausted(
                        modelId = modelId,
                        errorMessage = e.message.orEmpty(),
                        isDailyOrUnavailable = isUnavailable
                    )
                    retried = true
                    retryReason = if (isQuota) "429/Quota" else "ModelUnavailable"
                    continue
                }
                // Attempt schema-free rescue (without thinkingConfig) on the primary candidate only when remaining budget allows
                if (idx == 0 && remainingBudgetMs() >= 14_000L) {
                    val rescueStart = System.currentTimeMillis()
                    val rescueTimeout = remainingBudgetMs().coerceAtMost(FALLBACK_TIMEOUT_MS)
                    val rescueResult = runCatching {
                        val generalModel = getGeneralModel(modelId, AiTaskProfile.DEEP_TEACHING, maxOutputTokensLimit)
                        withTimeout(rescueTimeout) {
                            PlanPreview.request { com.example.core.withAppCheckRecovery { generalModel.generateContent(schemaFreeCompactInput) } }
                        }
                    }.getOrNull()
                    val rescueText = rescueResult?.text?.trim()
                    if (!rescueText.isNullOrBlank()) {
                        AiFallbackPolicy.markModelHealthy(modelId)
                        emitUsage(
                            modelId = modelId,
                            taskLabel = taskLabel,
                            meta = rescueResult.usageMetadata,
                            durationMs = (System.currentTimeMillis() - rescueStart).coerceAtLeast(1L),
                            retried = true,
                            retryReason = "SchemaFreeRescue",
                            estimatedInputTokens = estimatedInputTokens,
                            finishReason = rescueResult.candidates.firstOrNull()?.finishReason?.name.orEmpty(),
                            status = "SUCCESS",
                            thinkingConfigLabel = resolvedThinking.label,
                            transport = "FIREBASE_SDK",
                            retryAttempt = 1,
                            payloadHash = payloadHash,
                            auditContext = auditContext
                        )
                        return@withContext extractJsonObject(rescueText)
                    }
                }
            }
        }

        val capturedLastError = lastError
        val finalError = if (customKeyError != null && capturedLastError != null && StudyErrorFormatter.isAppCheckError(capturedLastError)) {
            customKeyError
        } else {
            capturedLastError
        }
        throw finalError ?: IllegalStateException("AI request failed ($taskLabel).")
    }

    /**
     * Streams a Gemini text response with stall-aware timeouts (wait up to 35s for first token,
     * 28s idle between chunks, up to 150s total), explicit `finishReason` verification, automatic
     * seamless continuation on `MAX_TOKENS` or mid-stream interruption, and transparent
     * [IncompleteStreamException] reporting instead of silently truncating after 1–2 lines.
     */
    private class StreamSessionContext(
        val selectedModel: GeminiModelOption,
        val effectiveGeminiModel: GeminiModelOption,
        val pdfSources: List<PdfInlineSource>,
        val pageSnapshots: List<PdfPageSnapshot>,
        val textPrompt: String,
        val taskLabel: String,
        val lazyPageSnapshots: (suspend () -> List<PdfPageSnapshot>)?,
        val taskProfile: AiTaskProfile,
        val auditContext: AiCallAuditContext,
        val providerKeys: ProviderApiKeys,
        val startedMs: Long,
        val streamDeadlineMs: Long,
        val payloadHash: String,
        val estimatedInputTokens: Int,
        val primaryThinking: ResolvedThinkingConfig
    ) {
        var retried: Boolean = false
        var retryReason: String = ""
        private var resolvedFallbackSnapshots: List<PdfPageSnapshot>? = null

        fun remainingStreamBudgetMs(): Long =
            (streamDeadlineMs - System.currentTimeMillis()).coerceAtLeast(0L)

        suspend fun resolveCompactSnapshots(): List<PdfPageSnapshot> {
            if (pageSnapshots.isNotEmpty()) return pageSnapshots
            resolvedFallbackSnapshots?.let { return it }
            val loaded = runCatching { lazyPageSnapshots?.invoke().orEmpty() }.getOrDefault(emptyList())
            resolvedFallbackSnapshots = loaded
            return loaded
        }
    }

    internal fun streamWithResilientFallback(
        selectedModel: GeminiModelOption,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        textPrompt: String,
        taskLabel: String,
        lazyPageSnapshots: (suspend () -> List<PdfPageSnapshot>)? = null,
        taskProfile: AiTaskProfile = AiTaskProfile.DEEP_TEACHING,
        auditContext: AiCallAuditContext = AiCallAuditContext()
    ): Flow<String> = flow {
        if (!isOnlineProvider()) {
            throw java.io.IOException("Device is offline — internet connection is required for $taskLabel.")
        }
        val startedMs = System.currentTimeMillis()
        val providerKeys = resolveProviderApiKeys()
        val effectiveGeminiModel = GeminiThinkingConfigResolver.studyModel(taskProfile, taskLabel)
        val ctx = StreamSessionContext(
            selectedModel = selectedModel,
            effectiveGeminiModel = effectiveGeminiModel,
            pdfSources = pdfSources,
            pageSnapshots = pageSnapshots,
            textPrompt = textPrompt,
            taskLabel = taskLabel,
            lazyPageSnapshots = lazyPageSnapshots,
            taskProfile = taskProfile,
            auditContext = auditContext,
            providerKeys = providerKeys,
            startedMs = startedMs,
            streamDeadlineMs = startedMs + STREAM_MAX_TOTAL_DURATION_MS,
            payloadHash = TokenEstimator.shortSha256(textPrompt),
            estimatedInputTokens = TokenEstimator.estimateTextTokens(textPrompt) +
                pageSnapshots.size * 516 +
                pdfSources.size * 1_200,
            primaryThinking = GeminiThinkingConfigResolver.resolve(effectiveGeminiModel.modelId, taskProfile)
        )
        val customApiKey = providerKeys.geminiKey.trim()

        if (customApiKey.isNotEmpty()) {
            streamDirectRestWithRecovery(ctx, customApiKey)
            return@flow
        }

        if (MeteredStudy.enabled) {
            emit(MeteredStudy.generate(effectiveGeminiModel, textPrompt, buildPrimaryRestParts(pdfSources, pageSnapshots),
                false, if (taskLabel == "StudyScope") 256 else DEFAULT_MAX_OUTPUT_TOKENS, taskLabel, onUsageRecorded))
            return@flow
        }
        streamFirebaseSdkWithRecovery(ctx)
    }.flowOn(Dispatchers.IO)

    private suspend fun FlowCollector<String>.streamDirectRestWithRecovery(
        ctx: StreamSessionContext,
        customApiKey: String
    ) {
        val primaryParts = buildPrimaryRestParts(ctx.pdfSources, ctx.pageSnapshots)
        val candidates = GeminiDirectRestClient.candidateRestModels(ctx.effectiveGeminiModel)
        val accumulatedRest = StringBuilder()
        var restFailed = false
        var restError: Throwable? = null
        var restFinishReason = ""
        var restModelUsed = candidates.firstOrNull().orEmpty()
        var restRetryAttempt = 0
        val initialStreamBudgetMs = ctx.remainingStreamBudgetMs().coerceAtLeast(20_000L)

        try {
            collectWithStallTimeout(
                source = GeminiDirectRestClient.streamGenerateContent(
                    apiKey = customApiKey,
                    modelCandidates = candidates,
                    inlineParts = primaryParts,
                    textPrompt = ctx.textPrompt,
                    maxOutputTokens = DEFAULT_MAX_OUTPUT_TOKENS,
                    thinkingBudget = ctx.primaryThinking.thinkingBudget,
                    readTimeoutMs = STREAM_IDLE_CHUNK_TIMEOUT_MS.toInt(),
                    maxCascadeModels = MAX_CASCADE_CANDIDATES,
                    totalBudgetMs = initialStreamBudgetMs,
                    taskLabel = ctx.taskLabel,
                    onAttemptFailed = { failedModel, statusCode, errMsg ->
                        restRetryAttempt++
                        emitUsageValues(
                            modelId = failedModel,
                            taskLabel = ctx.taskLabel,
                            prompt = 0,
                            output = 0,
                            total = 0,
                            usageMetadataAvailable = false,
                            durationMs = (System.currentTimeMillis() - ctx.startedMs).coerceAtLeast(1L),
                            retried = restRetryAttempt > 1,
                            retryReason = statusCode?.let { "HTTP $it" } ?: "StreamError",
                            estimatedInputTokens = ctx.estimatedInputTokens,
                            status = "FAILED",
                            errorMessage = errMsg,
                            thinkingConfigLabel = GeminiThinkingConfigResolver.resolve(failedModel, ctx.taskProfile).label,
                            transport = "DIRECT_REST",
                            retryAttempt = restRetryAttempt,
                            payloadHash = ctx.payloadHash,
                            auditContext = ctx.auditContext
                        )
                    },
                    onCompleted = { usedModel, usage ->
                        restModelUsed = usedModel
                        restFinishReason = usage.finishReason
                        emitUsageValues(
                            modelId = usedModel,
                            taskLabel = ctx.taskLabel,
                            prompt = usage.promptTokens,
                            output = usage.outputTokens,
                            total = usage.totalTokens,
                            usageMetadataAvailable = usage.usageMetadataAvailable,
                            durationMs = (System.currentTimeMillis() - ctx.startedMs).coerceAtLeast(1L),
                            retried = ctx.retried || restRetryAttempt > 0,
                            retryReason = ctx.retryReason,
                            thoughtsTokens = usage.thoughtsTokens,
                            cachedContentTokens = usage.cachedContentTokens,
                            estimatedInputTokens = ctx.estimatedInputTokens,
                            finishReason = usage.finishReason,
                            status = if (isTokenLimitFinishReason(usage.finishReason)) "TRUNCATED" else "SUCCESS",
                            thinkingConfigLabel = GeminiThinkingConfigResolver.resolve(usedModel, ctx.taskProfile).label,
                            transport = "DIRECT_REST",
                            retryAttempt = restRetryAttempt,
                            payloadHash = ctx.payloadHash,
                            auditContext = ctx.auditContext,
                            requestedModelId = usage.requestedModelId.ifBlank { ctx.selectedModel.modelId },
                            wasFallback = usage.wasFallback,
                            wasRouted = usage.wasRouted,
                            routingNote = usage.routingNote
                        )
                    }
                ),
                firstItemTimeoutMs = STREAM_FIRST_CHUNK_TIMEOUT_MS,
                idleItemTimeoutMs = STREAM_IDLE_CHUNK_TIMEOUT_MS,
                maxTotalDurationMs = initialStreamBudgetMs
            ) { partial ->
                accumulatedRest.clear()
                accumulatedRest.append(partial)
                emit(partial)
            }
        } catch (e: AiStreamingInterruptedException) {
            if (e.partialText.length > accumulatedRest.length) {
                accumulatedRest.clear()
                accumulatedRest.append(e.partialText)
                emit(e.partialText)
            }
            restFailed = true
            restError = e
            ctx.retried = true
            ctx.retryReason = e.reason
        } catch (e: GeminiApiHttpException) {
            val msg = e.message.orEmpty()
            val isPermanentReject = e.statusCode == 401 || e.statusCode == 403 || e.statusCode == 413 ||
                msg.contains("API_KEY_INVALID", ignoreCase = true) ||
                msg.contains("API key not valid", ignoreCase = true)
            if (isPermanentReject) {
                throw e
            }
            restFailed = true
            restError = e
            ctx.retried = true
            ctx.retryReason = "HTTP ${e.statusCode}"
        } catch (e: TimeoutCancellationException) {
            restFailed = true
            restError = e
            ctx.retried = true
            ctx.retryReason = "Timeout"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is java.net.UnknownHostException || e is java.net.ConnectException || !isOnlineProvider()) {
                if (accumulatedRest.isNotBlank()) {
                    throw IncompleteStreamException(accumulatedRest.toString(), "Network", e)
                }
                throw e
            }
            restFailed = true
            restError = e
            ctx.retried = true
            ctx.retryReason = "StreamError"
        }

        if (isBlockedFinishReason(restFinishReason)) {
            throw IncompleteStreamException(accumulatedRest.toString(), restFinishReason, restError)
        }

        val restHttpCode = (restError as? GeminiApiHttpException)?.statusCode
        val compactStreamBudgetMs = ctx.remainingStreamBudgetMs()
        val canRetryCompactRest = restFailed &&
            compactStreamBudgetMs >= 18_000L &&
            accumulatedRest.length < 120 &&
            (restHttpCode == 413 || (primaryParts.isNotEmpty() &&
                restHttpCode != 400 &&
                restHttpCode != 401 &&
                restHttpCode != 403 &&
                restHttpCode != 429))
        if (canRetryCompactRest) {
            if (!isOnlineProvider()) {
                throw restError ?: java.io.IOException("Device is offline.")
            }
            val compact = buildCompactRestParts(ctx.resolveCompactSnapshots())
            val primaryBytes = primaryParts.sumOf { it.bytes.size }
            val compactBytes = compact.sumOf { it.bytes.size }
            if (compactBytes < primaryBytes) {
                val nextCandidates = GeminiDirectRestClient.candidateRestModels(ctx.effectiveGeminiModel)
                accumulatedRest.clear()
                restFailed = false
                restError = null
                restFinishReason = ""
                try {
                    collectWithStallTimeout(
                        source = GeminiDirectRestClient.streamGenerateContent(
                            apiKey = customApiKey,
                            modelCandidates = nextCandidates,
                            inlineParts = compact,
                            textPrompt = ctx.textPrompt,
                            maxOutputTokens = DEFAULT_MAX_OUTPUT_TOKENS,
                            thinkingBudget = null,
                            readTimeoutMs = STREAM_IDLE_CHUNK_TIMEOUT_MS.toInt(),
                            maxCascadeModels = 2,
                            totalBudgetMs = compactStreamBudgetMs,
                            taskLabel = "${ctx.taskLabel}:CompactStream",
                            onCompleted = { usedModel, usage ->
                                restModelUsed = usedModel
                                restFinishReason = usage.finishReason
                                emitUsageValues(
                                    modelId = usedModel,
                                    taskLabel = ctx.taskLabel,
                                    prompt = usage.promptTokens,
                                    output = usage.outputTokens,
                                    total = usage.totalTokens,
                                    usageMetadataAvailable = usage.usageMetadataAvailable,
                                    durationMs = (System.currentTimeMillis() - ctx.startedMs).coerceAtLeast(1L),
                                    retried = true,
                                    retryReason = ctx.retryReason,
                                    thoughtsTokens = usage.thoughtsTokens,
                                    cachedContentTokens = usage.cachedContentTokens,
                                    estimatedInputTokens = ctx.estimatedInputTokens,
                                    finishReason = usage.finishReason,
                                    status = "SUCCESS",
                                    thinkingConfigLabel = GeminiThinkingConfigResolver.resolve(usedModel, ctx.taskProfile).label,
                                    transport = "DIRECT_REST",
                                    retryAttempt = restRetryAttempt + 1,
                                    payloadHash = ctx.payloadHash,
                                    auditContext = ctx.auditContext,
                                    requestedModelId = usage.requestedModelId.ifBlank { ctx.effectiveGeminiModel.modelId },
                                    wasFallback = usage.wasFallback,
                                    wasRouted = usage.wasRouted,
                                    routingNote = usage.routingNote
                                )
                            }
                        ),
                        firstItemTimeoutMs = STREAM_FIRST_CHUNK_TIMEOUT_MS.coerceAtMost(compactStreamBudgetMs),
                        idleItemTimeoutMs = STREAM_IDLE_CHUNK_TIMEOUT_MS,
                        maxTotalDurationMs = compactStreamBudgetMs
                    ) { partial ->
                        accumulatedRest.clear()
                        accumulatedRest.append(partial)
                        emit(partial)
                    }
                } catch (fbErr: Exception) {
                    if (fbErr is CancellationException && fbErr !is TimeoutCancellationException) throw fbErr
                    if (accumulatedRest.isNotBlank()) {
                        throw IncompleteStreamException(accumulatedRest.toString(), "FallbackInterrupted", fbErr)
                    }
                    throw IllegalStateException(
                        fbErr.localizedMessage ?: restError?.localizedMessage ?: "Gemini API request failed.",
                        fbErr
                    )
                }
            }
        }

        var restContPass = 0
        while (
            restContPass < MAX_CONTINUATION_PASSES &&
            isOnlineProvider() &&
            accumulatedRest.length >= 24 &&
            !isBlockedFinishReason(restFinishReason) &&
            restHttpCode !in setOf(400, 401, 403) &&
            ctx.remainingStreamBudgetMs() >= 15_000L &&
            (restFailed || AiCompletenessValidator.isStreamOutputIncomplete(accumulatedRest.toString(), restFinishReason))
        ) {
            restContPass++
            val contBudgetMs = ctx.remainingStreamBudgetMs().coerceIn(15_000L, 45_000L)
            val basePrefix = accumulatedRest.toString()
            val continuationPrompt = buildSeamlessContinuationPrompt(
                alreadyGenerated = basePrefix,
                originalPrompt = ctx.textPrompt
            )
            var contFinishReason = ""
            var contMadeProgress = false
            try {
                val orderedModels = GeminiDirectRestClient.candidateRestModels(ctx.effectiveGeminiModel)
                val contCandidates = if (restContPass == 1 && restModelUsed.isNotBlank()) {
                    listOf(restModelUsed) + orderedModels.filterNot { it == restModelUsed }
                } else {
                    orderedModels.filterNot { it == restModelUsed }.ifEmpty { orderedModels }
                }
                collectWithStallTimeout(
                    source = GeminiDirectRestClient.streamGenerateContent(
                        apiKey = customApiKey,
                        modelCandidates = contCandidates,
                        inlineParts = emptyList(),
                        textPrompt = continuationPrompt,
                        maxOutputTokens = DEFAULT_MAX_OUTPUT_TOKENS,
                        thinkingBudget = GeminiThinkingConfigResolver.resolve(contCandidates.first(), AiTaskProfile.STREAM_CONTINUATION).thinkingBudget,
                        readTimeoutMs = STREAM_IDLE_CHUNK_TIMEOUT_MS.toInt(),
                        maxCascadeModels = 2,
                        totalBudgetMs = contBudgetMs,
                        taskLabel = "${ctx.taskLabel}:Continue#$restContPass",
                        onCompleted = { usedModel, usage ->
                            restModelUsed = usedModel
                            contFinishReason = usage.finishReason
                            emitUsageValues(
                                modelId = usedModel,
                                taskLabel = "${ctx.taskLabel}:Continue#$restContPass",
                                prompt = usage.promptTokens,
                                output = usage.outputTokens,
                                total = usage.totalTokens,
                                usageMetadataAvailable = usage.usageMetadataAvailable,
                                durationMs = (System.currentTimeMillis() - ctx.startedMs).coerceAtLeast(1L),
                                retried = true,
                                retryReason = if (isTokenLimitFinishReason(restFinishReason)) "MaxTokensContinue" else "StreamContinue",
                                thoughtsTokens = usage.thoughtsTokens,
                                cachedContentTokens = usage.cachedContentTokens,
                                estimatedInputTokens = TokenEstimator.estimateTextTokens(continuationPrompt),
                                finishReason = usage.finishReason,
                                status = "SUCCESS",
                                thinkingConfigLabel = GeminiThinkingConfigResolver.resolve(usedModel, AiTaskProfile.STREAM_CONTINUATION).label,
                                transport = "DIRECT_REST",
                                retryAttempt = restContPass,
                                payloadHash = TokenEstimator.shortSha256(continuationPrompt),
                                auditContext = ctx.auditContext
                            )
                        }
                    ),
                    firstItemTimeoutMs = STREAM_FIRST_CHUNK_TIMEOUT_MS.coerceAtMost(contBudgetMs),
                    idleItemTimeoutMs = STREAM_IDLE_CHUNK_TIMEOUT_MS,
                    maxTotalDurationMs = contBudgetMs
                ) { contPartial ->
                    if (contPartial.isNotBlank()) {
                        contMadeProgress = true
                        val merged = mergeContinuationText(basePrefix, contPartial)
                        accumulatedRest.clear()
                        accumulatedRest.append(merged)
                        emit(merged)
                    }
                }
                restFinishReason = contFinishReason
                if (isBlockedFinishReason(contFinishReason)) break
                if (contMadeProgress && !AiCompletenessValidator.isStreamOutputIncomplete(accumulatedRest.toString(), contFinishReason)) {
                    restFailed = false
                    break
                }
                if (!contMadeProgress) break
            } catch (contErr: CancellationException) {
                if (contErr !is TimeoutCancellationException) throw contErr
                break
            } catch (_: Exception) {
                break
            }
        }

        if (accumulatedRest.isBlank()) {
            throw restError ?: GeminiEmptyResponseException(
                GeminiResponseInspection(
                    modelId = ctx.selectedModel.modelId,
                    apiVersion = "",
                    httpStatus = 200,
                    candidateCount = 0,
                    finishReason = restFinishReason,
                    promptBlockReason = "",
                    blockedSafetyCategories = emptyList(),
                    visibleText = "",
                    thoughtPartCount = 0,
                    nonTextPartCount = 0,
                    hasContentObject = false,
                    isStreaming = true,
                    cause = GeminiEmptyResponseCause.EMPTY_STREAM
                )
            )
        }
        val finalRestTrunc = AiCompletenessValidator.detectTruncationReason(
            text = accumulatedRest.toString(),
            finishReason = restFinishReason,
            isStream = true
        )
        if (isBlockedFinishReason(restFinishReason) || restFailed || finalRestTrunc != null) {
            throw IncompleteStreamException(
                partialText = accumulatedRest.toString(),
                reason = finalRestTrunc ?: ctx.retryReason.ifBlank { restFinishReason.ifBlank { "StreamInterrupted" } },
                cause = restError
            )
        }
    }

    private class FirebaseStreamAccumState(firstModelId: String) {
        val accumulated = StringBuilder()
        val usageAccumulator = StreamingUsageAccumulator()
        var lastError: Throwable? = null
        var actualModelId: String = firstModelId
        var latestFinishReason: String = ""
        var midStreamInterrupted: Boolean = false
        var completedCleanly: Boolean = false
        var bestPartialText: String = ""
        var bestPartialReason: String = ""
        var bestPartialMeta: UsageMetadata? = null
        var bestPartialModelId: String = firstModelId

        fun addMeta(meta: UsageMetadata?) {
            if (meta != null) {
                usageAccumulator.addPass(
                    prompt = meta.promptTokenCount,
                    output = meta.candidatesTokenCount ?: 0,
                    thoughts = meta.thoughtsTokenCount,
                    cached = meta.cachedContentTokenCount,
                    total = meta.totalTokenCount,
                    metadataAvailable = true
                )
            }
        }

        fun captureBestPartial(
            attemptBuffer: StringBuilder,
            attemptMeta: UsageMetadata?,
            modelId: String,
            reasonHint: String
        ) {
            if (attemptBuffer.length > bestPartialText.length) {
                bestPartialText = attemptBuffer.toString()
                bestPartialReason = reasonHint
                bestPartialMeta = attemptMeta
                bestPartialModelId = modelId
            }
        }
    }

    private suspend fun FlowCollector<String>.streamFirebaseSdkWithRecovery(
        ctx: StreamSessionContext
    ) {
        com.example.core.prepareFirebaseAppCheckForRequest()
        val candidateIds = AiFallbackPolicy.buildCandidateModelIds(ctx.effectiveGeminiModel).take(MAX_CASCADE_CANDIDATES)
        val primaryInput = buildPrimaryContent(ctx.pdfSources, ctx.pageSnapshots, ctx.textPrompt)
        val state = FirebaseStreamAccumState(candidateIds.first())

        for ((idx, modelId) in candidateIds.withIndex()) {
            if (!isOnlineProvider()) {
                state.lastError = java.io.IOException("Connection lost during ${ctx.taskLabel}.")
                break
            }
            val sdkStreamBudgetMs = ctx.remainingStreamBudgetMs()
            if (idx > 0 && sdkStreamBudgetMs < 12_000L) break
            val model = getGeneralModel(modelId, ctx.taskProfile, DEFAULT_MAX_OUTPUT_TOKENS)
            val inputPayload = if (idx == 0) {
                primaryInput
            } else {
                buildCompactFallbackContent(ctx.resolveCompactSnapshots(), ctx.textPrompt)
            }
            val attemptBuffer = StringBuilder()
            var attemptMeta: UsageMetadata? = null
            var attemptFinishReason = ""

            try {
                val attemptMaxTotalMs = sdkStreamBudgetMs.coerceAtLeast(15_000L)
                collectWithStallTimeout(
                    source = PlanPreview.stream(model.generateContentStream(inputPayload)),
                    firstItemTimeoutMs = STREAM_FIRST_CHUNK_TIMEOUT_MS.coerceAtMost(attemptMaxTotalMs),
                    idleItemTimeoutMs = STREAM_IDLE_CHUNK_TIMEOUT_MS,
                    maxTotalDurationMs = attemptMaxTotalMs
                ) { chunk ->
                    chunk.usageMetadata?.let { attemptMeta = it }
                    val reason = chunk.candidates.firstOrNull()?.finishReason?.name.orEmpty().trim()
                    if (reason.isNotEmpty()) {
                        attemptFinishReason = reason
                    }
                    val piece = chunk.text.orEmpty()
                    if (piece.isNotEmpty()) {
                        attemptBuffer.append(piece)
                        emit(attemptBuffer.toString())
                    }
                }
                state.addMeta(attemptMeta)
                if (attemptBuffer.isNotBlank()) {
                    state.actualModelId = modelId
                    state.latestFinishReason = attemptFinishReason
                    state.accumulated.clear()
                    state.accumulated.append(attemptBuffer)
                    val truncReason = AiCompletenessValidator.detectTruncationReason(
                        text = attemptBuffer.toString(),
                        finishReason = attemptFinishReason,
                        isStream = true
                    )
                    if (truncReason == null) {
                        AiFallbackPolicy.markModelHealthy(modelId)
                        state.completedCleanly = true
                        break
                    }
                    if (isBlockedFinishReason(attemptFinishReason)) {
                        break
                    }
                    if (attemptBuffer.length >= 24 || idx == candidateIds.lastIndex) {
                        state.midStreamInterrupted = true
                        ctx.retried = true
                        ctx.retryReason = truncReason
                        break
                    }
                    state.captureBestPartial(attemptBuffer, attemptMeta, modelId, truncReason)
                    state.accumulated.clear()
                    AppLogger.w(AI_TAG, "Streaming ${ctx.taskLabel} ended incomplete early ($truncReason, ${attemptBuffer.length} chars) on $modelId; cascading")
                }
            } catch (e: com.google.firebase.ai.type.ResponseStoppedException) {
                state.lastError = e
                e.response.usageMetadata?.let { attemptMeta = it }
                state.addMeta(attemptMeta)
                val stoppedReason = e.response.candidates.firstOrNull()?.finishReason?.name.orEmpty().trim()
                if (stoppedReason.isNotEmpty()) {
                    attemptFinishReason = stoppedReason
                }
                val trailingPiece = runCatching { e.response.text.orEmpty() }.getOrDefault("")
                if (trailingPiece.isNotEmpty() && !attemptBuffer.endsWith(trailingPiece)) {
                    attemptBuffer.append(trailingPiece)
                    emit(attemptBuffer.toString())
                }
                if (isBlockedFinishReason(attemptFinishReason)) {
                    state.actualModelId = modelId
                    state.latestFinishReason = attemptFinishReason
                    state.accumulated.clear()
                    state.accumulated.append(attemptBuffer)
                    break
                }
                state.captureBestPartial(attemptBuffer, attemptMeta, modelId, attemptFinishReason.ifBlank { "ResponseStopped" })
                ctx.retried = true
                ctx.retryReason = attemptFinishReason.ifBlank { "ResponseStopped" }
                if (attemptBuffer.length >= 80 || (attemptBuffer.isNotBlank() && idx == candidateIds.lastIndex)) {
                    state.actualModelId = modelId
                    state.latestFinishReason = attemptFinishReason
                    state.accumulated.clear()
                    state.accumulated.append(attemptBuffer)
                    state.midStreamInterrupted = true
                    break
                }
                AppLogger.w(AI_TAG, "Streaming ${ctx.taskLabel} stopped ($attemptFinishReason, ${attemptBuffer.length} chars) on $modelId; cascading", e)
            } catch (e: TimeoutCancellationException) {
                state.lastError = e
                state.addMeta(attemptMeta)
                ctx.retried = true
                ctx.retryReason = "Timeout"
                state.captureBestPartial(attemptBuffer, attemptMeta, modelId, "Timeout")
                if (attemptBuffer.length >= 120) {
                    state.actualModelId = modelId
                    state.latestFinishReason = attemptFinishReason
                    state.accumulated.clear()
                    state.accumulated.append(attemptBuffer)
                    state.midStreamInterrupted = true
                    break
                }
                AppLogger.w(AI_TAG, "Streaming ${ctx.taskLabel} stalled early on $modelId (${attemptBuffer.length} chars); cascading", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.lastError = e
                state.addMeta(attemptMeta)
                state.captureBestPartial(attemptBuffer, attemptMeta, modelId, "StreamInterrupted")
                if (attemptBuffer.length >= 120) {
                    state.actualModelId = modelId
                    state.latestFinishReason = attemptFinishReason
                    state.accumulated.clear()
                    state.accumulated.append(attemptBuffer)
                    state.midStreamInterrupted = true
                    ctx.retryReason = "StreamInterrupted"
                    break
                }
                AppLogger.w(AI_TAG, "Streaming ${ctx.taskLabel} failed on $modelId (${e.message}); cascading", e)
                val errCat = AiRequestRetryPolicy.classifyError(e)
                if (StudyErrorFormatter.isAuthOrAppCheckError(e)) {
                    if (StudyErrorFormatter.isAppCheckError(e)) com.example.core.markAppCheckFallbackRejected()
                    break
                }
                if (errCat == AiErrorCategory.INVALID_REQUEST ||
                    errCat == AiErrorCategory.NETWORK_ERROR
                ) {
                    break
                }
                val isQuota = StudyErrorFormatter.isQuotaExhaustedError(e)
                val isUnavailable = StudyErrorFormatter.isModelUnavailableOrNotFoundError(e)
                if (isQuota || isUnavailable) {
                    AiFallbackPolicy.markModelExhausted(
                        modelId = modelId,
                        errorMessage = e.message.orEmpty(),
                        isDailyOrUnavailable = isUnavailable
                    )
                    ctx.retried = true
                    ctx.retryReason = if (isQuota) "429/Quota" else "ModelUnavailable"
                    continue
                }
                if (idx == 0) {
                    val compactSnaps = ctx.resolveCompactSnapshots()
                    val unaryRescue = runCatching {
                        withTimeout(FALLBACK_TIMEOUT_MS) {
                            PlanPreview.request { model.generateContent(buildCompactFallbackContent(compactSnaps, ctx.textPrompt)) }
                        }
                    }.getOrNull()
                    val rescueText = unaryRescue?.text?.trim().orEmpty()
                    state.addMeta(unaryRescue?.usageMetadata)
                    if (rescueText.isNotEmpty()) {
                        state.actualModelId = modelId
                        state.latestFinishReason = unaryRescue?.candidates?.firstOrNull()?.finishReason?.name.orEmpty().trim()
                        ctx.retried = true
                        state.accumulated.clear()
                        state.accumulated.append(rescueText)
                        emit(rescueText)
                        val rescueTrunc = AiCompletenessValidator.detectTruncationReason(
                            text = rescueText,
                            finishReason = state.latestFinishReason,
                            isStream = false
                        )
                        if (rescueTrunc == null) {
                            AiFallbackPolicy.markModelHealthy(modelId)
                            ctx.retryReason = "UnaryRescue"
                            state.completedCleanly = true
                        } else {
                            ctx.retryReason = "UnaryRescue:$rescueTrunc"
                            state.midStreamInterrupted = true
                        }
                        break
                    }
                }
            }
        }

        if (state.accumulated.isBlank() && state.bestPartialText.isNotBlank()) {
            state.accumulated.append(state.bestPartialText)
            state.actualModelId = state.bestPartialModelId
            if (state.latestFinishReason.isBlank()) {
                state.latestFinishReason = state.bestPartialReason
            }
            state.midStreamInterrupted = true
        }

        var continuationPass = 0
        while (
            continuationPass < MAX_CONTINUATION_PASSES &&
            isOnlineProvider() &&
            state.accumulated.length >= 24 &&
            !isBlockedFinishReason(state.latestFinishReason) &&
            ctx.remainingStreamBudgetMs() >= 15_000L &&
            (state.midStreamInterrupted || !state.completedCleanly || isTokenLimitFinishReason(state.latestFinishReason))
        ) {
            continuationPass++
            val sdkContBudgetMs = ctx.remainingStreamBudgetMs().coerceIn(15_000L, 45_000L)
            val basePrefix = state.accumulated.toString()
            val continuationPrompt = buildSeamlessContinuationPrompt(
                alreadyGenerated = basePrefix,
                originalPrompt = ctx.textPrompt
            )
            val passModelId = if (continuationPass == 1) {
                state.actualModelId
            } else {
                candidateIds.firstOrNull { it != state.actualModelId && !AiFallbackPolicy.isModelExhausted(it) } ?: state.actualModelId
            }
            var contFinish = ""
            var contMadeProgress = false
            var contPassMeta: UsageMetadata? = null
            try {
                val contModel = getGeneralModel(passModelId, AiTaskProfile.STREAM_CONTINUATION, DEFAULT_MAX_OUTPUT_TOKENS)
                var firstContChunk = true
                collectWithStallTimeout(
                    source = PlanPreview.stream(contModel.generateContentStream(continuationPrompt)),
                    firstItemTimeoutMs = STREAM_FIRST_CHUNK_TIMEOUT_MS.coerceAtMost(sdkContBudgetMs),
                    idleItemTimeoutMs = STREAM_IDLE_CHUNK_TIMEOUT_MS,
                    maxTotalDurationMs = sdkContBudgetMs
                ) { chunk ->
                    chunk.usageMetadata?.let { contPassMeta = it }
                    val reason = chunk.candidates.firstOrNull()?.finishReason?.name.orEmpty().trim()
                    if (reason.isNotEmpty()) contFinish = reason
                    val piece = chunk.text.orEmpty()
                    if (piece.isNotEmpty()) {
                        contMadeProgress = true
                        val nextTotal = if (firstContChunk) {
                            firstContChunk = false
                            mergeContinuationText(state.accumulated.toString(), piece)
                        } else {
                            state.accumulated.toString() + piece
                        }
                        state.accumulated.clear()
                        state.accumulated.append(nextTotal)
                        emit(nextTotal)
                    }
                }
                state.addMeta(contPassMeta)
                if (contFinish.isNotEmpty()) {
                    state.latestFinishReason = contFinish
                }
                if (isBlockedFinishReason(contFinish)) break
                if (contMadeProgress && !AiCompletenessValidator.isStreamOutputIncomplete(state.accumulated.toString(), contFinish)) {
                    AiFallbackPolicy.markModelHealthy(passModelId)
                    state.actualModelId = passModelId
                    state.midStreamInterrupted = false
                    state.completedCleanly = true
                    break
                }
                if (!contMadeProgress) break
            } catch (contStopped: com.google.firebase.ai.type.ResponseStoppedException) {
                state.addMeta(contStopped.response.usageMetadata)
                val stoppedReason = contStopped.response.candidates.firstOrNull()?.finishReason?.name.orEmpty().trim()
                if (stoppedReason.isNotEmpty()) contFinish = stoppedReason
                val trailingPiece = runCatching { contStopped.response.text.orEmpty() }.getOrDefault("")
                if (trailingPiece.isNotEmpty()) {
                    val merged = mergeContinuationText(state.accumulated.toString(), trailingPiece)
                    state.accumulated.clear()
                    state.accumulated.append(merged)
                    emit(merged)
                }
                if (stoppedReason.isNotEmpty()) state.latestFinishReason = stoppedReason
                if (isBlockedFinishReason(stoppedReason)) break
            } catch (contErr: CancellationException) {
                if (contErr !is TimeoutCancellationException) throw contErr
                break
            } catch (_: Exception) {
                break
            }
        }

        val finalText = state.accumulated.toString()
        val finalTruncReason = if (finalText.isBlank()) {
            "EmptyResponse"
        } else {
            AiCompletenessValidator.detectTruncationReason(
                text = finalText,
                finishReason = state.latestFinishReason,
                isStream = true
            )
        }
        val finalFailedOrTruncated = finalText.isBlank() ||
            isBlockedFinishReason(state.latestFinishReason) ||
            state.midStreamInterrupted ||
            !state.completedCleanly ||
            finalTruncReason != null

        emitUsageValues(
            modelId = state.actualModelId,
            taskLabel = ctx.taskLabel,
            prompt = state.usageAccumulator.promptTokens,
            output = state.usageAccumulator.outputTokens,
            total = state.usageAccumulator.totalTokens,
            usageMetadataAvailable = state.usageAccumulator.hasActualMetadata,
            durationMs = (System.currentTimeMillis() - ctx.startedMs).coerceAtLeast(1L),
            retried = ctx.retried || continuationPass > 0,
            retryReason = if (continuationPass > 0 && ctx.retryReason.isBlank()) "Continue#$continuationPass" else ctx.retryReason,
            thoughtsTokens = state.usageAccumulator.thoughtsTokens,
            cachedContentTokens = state.usageAccumulator.cachedContentTokens,
            estimatedInputTokens = ctx.estimatedInputTokens,
            finishReason = state.latestFinishReason,
            status = when {
                !finalFailedOrTruncated -> "SUCCESS"
                isTokenLimitFinishReason(state.latestFinishReason) -> "TRUNCATED"
                else -> "FAILED"
            },
            errorMessage = if (finalFailedOrTruncated) (finalTruncReason ?: state.lastError?.message.orEmpty()) else "",
            thinkingConfigLabel = GeminiThinkingConfigResolver.resolve(state.actualModelId, ctx.taskProfile).label,
            transport = "FIREBASE_SDK",
            retryAttempt = continuationPass,
            payloadHash = ctx.payloadHash,
            auditContext = ctx.auditContext
        )

        if (finalText.isBlank()) {
            throw state.lastError ?: GeminiEmptyResponseException(
                GeminiResponseInspection(
                    modelId = state.actualModelId,
                    apiVersion = "firebase-sdk",
                    httpStatus = 200,
                    candidateCount = 0,
                    finishReason = state.latestFinishReason,
                    promptBlockReason = "",
                    blockedSafetyCategories = emptyList(),
                    visibleText = "",
                    thoughtPartCount = 0,
                    nonTextPartCount = 0,
                    hasContentObject = false,
                    isStreaming = true,
                    cause = GeminiEmptyResponseCause.EMPTY_STREAM
                )
            )
        }
        if (finalFailedOrTruncated) {
            throw IncompleteStreamException(
                partialText = finalText,
                reason = finalTruncReason ?: ctx.retryReason.ifBlank { state.latestFinishReason.ifBlank { "StreamInterrupted" } },
                cause = state.lastError
            )
        }
    }

    private fun isTokenLimitFinishReason(reason: String): Boolean =
        reason.uppercase().contains("MAX_TOKENS")

    private fun isBlockedFinishReason(reason: String): Boolean {
        val upper = reason.uppercase()
        return upper.contains("SAFETY") ||
            upper.contains("RECITATION") ||
            upper.contains("PROHIBITED") ||
            upper.contains("BLOCKLIST")
    }

    internal fun buildSeamlessContinuationPrompt(
        alreadyGenerated: String,
        originalPrompt: String = ""
    ): String {
        val tail = alreadyGenerated.takeLast(1_400)
        val groundingContext = extractCompactContinuationGrounding(originalPrompt)
        return buildString {
            appendLine("Continue the academic response below seamlessly from the exact character/word where it stopped.")
            appendLine("CRITICAL RULES:")
            appendLine("- Do NOT repeat, paraphrase, or re-introduce any earlier part.")
            appendLine("- Stay strictly grounded in the source material below; never invent facts outside the provided document.")
            appendLine("- Maintain the exact same language, tone, markdown headings, page citations, and $$ ... $$ equation formatting.")
            appendLine("- Complete all remaining concepts from the source material and finish with a clear closing takeaway.")
            if (groundingContext.isNotBlank()) {
                appendLine()
                appendLine("ORIGINAL TASK & SOURCE GROUNDING (STAY STRICTLY FAITHFUL TO THIS):")
                appendLine(groundingContext)
            }
            appendLine()
            appendLine("TAIL OF ALREADY WRITTEN TEXT:")
            append(tail)
        }.trim()
    }

    /**
     * Extracts a bounded, token-efficient grounding slice (task header + source evidence blocks)
     * from [originalPrompt] so mid-stream continuations stay anchored to the exact PDF page/topic
     * without re-sending verbose boilerplate instructions.
     */
    private fun extractCompactContinuationGrounding(
        originalPrompt: String,
        maxChars: Int = 6_000
    ): String {
        val cleaned = originalPrompt.trim()
        if (cleaned.isEmpty()) return ""
        if (cleaned.length <= maxChars) return cleaned

        val header = cleaned.take(450).trimEnd()
        val sourceMarkers = listOf(
            "TOPIC-SCOPED ORIGINAL DOCUMENT BLOCKS",
            "COMPLETE EXTRACTED BLOCKS OF PAGE",
            "SOURCE EXCERPTS FOR THIS BATCH ONLY",
            "UNCOVERED SOURCE BLOCKS",
            "SUBJECT PDF FILES",
            "SOURCE MATERIAL"
        )
        val markerIdx = sourceMarkers
            .map { cleaned.indexOf(it, ignoreCase = true) }
            .filter { it >= 0 }
            .minOrNull()

        return if (markerIdx != null && markerIdx > 450) {
            val remainingBudget = (maxChars - header.length - 40).coerceAtLeast(1_200)
            val evidenceSlice = cleaned.substring(markerIdx).take(remainingBudget).trimEnd()
            "$header\n...\n$evidenceSlice"
        } else {
            val headPart = cleaned.take(1_200).trimEnd()
            val tailBudget = (maxChars - headPart.length - 20).coerceAtLeast(1_000)
            val tailPart = cleaned.takeLast(tailBudget).trimStart()
            "$headPart\n...\n$tailPart"
        }
    }

    internal fun mergeContinuationText(prefix: String, continuationCumulative: String): String {
        if (continuationCumulative.isBlank()) return prefix
        if (prefix.isBlank()) return continuationCumulative

        val trimmedPrefixEnd = prefix.trimEnd()
        val trimmedContStart = continuationCumulative.trimStart()
        if (trimmedContStart.isEmpty()) return prefix
        if (trimmedPrefixEnd.endsWith(trimmedContStart)) return prefix

        // 1) Exact suffix/prefix overlap deduplication
        val maxWindow = minOf(trimmedPrefixEnd.length, trimmedContStart.length, 400)
        var overlapLen = 0
        for (len in maxWindow downTo 6) {
            if (trimmedPrefixEnd.regionMatches(trimmedPrefixEnd.length - len, trimmedContStart, 0, len)) {
                overlapLen = len
                break
            }
        }

        // 2) Whitespace-normalized overlap fallback for minor newline/double-space differences
        val dedupedContinuation = if (overlapLen > 0) {
            trimmedContStart.substring(overlapLen)
        } else {
            val normalizedTail = trimmedPrefixEnd.takeLast(240).replace(Regex("\\s+"), " ").trimEnd()
            val normalizedHead = trimmedContStart.take(240).replace(Regex("\\s+"), " ").trimStart()
            var normOverlap = 0
            val maxNorm = minOf(normalizedTail.length, normalizedHead.length)
            for (len in maxNorm downTo 14) {
                if (normalizedTail.regionMatches(normalizedTail.length - len, normalizedHead, 0, len)) {
                    normOverlap = len
                    break
                }
            }
            if (normOverlap > 0) {
                var rawIdx = 0
                var normCount = 0
                var prevWasSpace = false
                while (rawIdx < trimmedContStart.length && normCount < normOverlap) {
                    val ch = trimmedContStart[rawIdx]
                    if (ch.isWhitespace()) {
                        if (!prevWasSpace) {
                            normCount++
                            prevWasSpace = true
                        }
                    } else {
                        normCount++
                        prevWasSpace = false
                    }
                    rawIdx++
                }
                trimmedContStart.substring(rawIdx)
            } else {
                continuationCumulative
            }
        }

        if (dedupedContinuation.isBlank()) return prefix
        val needsSpacer = !prefix.last().isWhitespace() &&
            !dedupedContinuation.first().isWhitespace() &&
            dedupedContinuation.first() !in listOf('.', ',', '،', ';', '؛', ':', ')', ']', '؟', '!')
        return if (needsSpacer) "$prefix $dedupedContinuation" else "$prefix$dedupedContinuation"
    }


    /**
     * Runs the independent 4-stage Language Quality Control pipeline (AI contextual review + local rules)
     * on any generated summary, explanation, or lesson text and returns structured display + speech output.
     */
    suspend fun runIndependentLanguageQualityControl(
        rawText: String,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_1_FLASH_LITE,
        sourceContextHint: String = "",
        hasEnglishTtsAvailable: Boolean = true
    ): AcademicQualityResult = autonomousTutorClient.runIndependentLanguageQualityControl(
        rawText = rawText,
        language = language,
        selectedModel = selectedModel,
        sourceContextHint = sourceContextHint,
        hasEnglishTtsAvailable = hasEnglishTtsAvailable
    )

    private val pageVisionRequests = PageVisionRequests(this)
    private val studyMaterialRequests = StudyMaterialRequests(this)
    private val documentTeachingRequests = DocumentTeachingRequests(this)

    suspend fun ocrAndAnalyzePage(
        bitmap: Bitmap,
        fileName: String,
        pageNumber: Int,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_1_FLASH_LITE,
        timeoutMs: Long = 30_000L,
        adaptiveWidthPx: Int = 1280,
        isEscalationPass: Boolean = false,
        auditContext: AiCallAuditContext = AiCallAuditContext(
            stage = if (isEscalationPass) "OCR_ESCALATION" else "VISION_OCR",
            pageNumbersCsv = pageNumber.toString()
        )
    ): Pair<String, Boolean> = pageVisionRequests.ocrAndAnalyzePage(bitmap, fileName, pageNumber, language, selectedModel, timeoutMs, adaptiveWidthPx, isEscalationPass, auditContext)

    suspend fun buildKnowledgeBase(
        subjectTitle: String,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        chunks: List<PdfChunkEntity>,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_1_FLASH_LITE
    ): KnowledgeBaseData = studyMaterialRequests.buildKnowledgeBase(subjectTitle, pdfSources, pageSnapshots, chunks, language, selectedModel)

    suspend fun generate3DExplanationJson(
        subjectTitle: String,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        chunks: List<PdfChunkEntity>,
        focusTopic: String,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_1_FLASH_LITE
    ): String = studyMaterialRequests.generate3DExplanationJson(subjectTitle, pdfSources, pageSnapshots, chunks, focusTopic, language, selectedModel)

    fun streamProseStudyMode(
        mode: StudyMode,
        subjectTitle: String,
        scopeLabel: String,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        chunks: List<PdfChunkEntity>,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_1_FLASH_LITE,
        lazyPageSnapshots: (suspend () -> List<PdfPageSnapshot>)? = null,
        customMemoryPromptBlock: String = ""
    ): Flow<String> = studyMaterialRequests.streamProseStudyMode(mode, subjectTitle, scopeLabel, pdfSources, pageSnapshots, chunks, language, selectedModel, lazyPageSnapshots, customMemoryPromptBlock)

    suspend fun generateQaBankJson(
        subjectTitle: String,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        chunks: List<PdfChunkEntity>,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_1_FLASH_LITE
    ): String = studyMaterialRequests.generateQaBankJson(subjectTitle, pdfSources, pageSnapshots, chunks, language, selectedModel)

    suspend fun generateQuiz(
        subjectTitle: String,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        chunks: List<PdfChunkEntity>,
        questionCount: Int,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_1_FLASH_LITE,
        difficulty: ExamDifficulty = ExamDifficulty.MEDIUM,
        weakTopicsFocus: List<String> = emptyList(),
        examLanguage: com.example.core.ExamLanguage? = null,
        examExplanationLanguage: com.example.core.ExamExplanationLanguage? = null,
        choiceTypes: Set<String>? = null,
        previousQuestions: List<String> = emptyList(),
        bilingualPair: com.example.core.BilingualLanguagePair = com.example.core.AcademicLanguageRuntime.currentBilingualPair
    ): GeneratedQuiz = studyMaterialRequests.generateQuiz(subjectTitle, pdfSources, pageSnapshots, chunks, questionCount, language, selectedModel, difficulty, weakTopicsFocus, examLanguage, examExplanationLanguage, choiceTypes, previousQuestions, bilingualPair)

    suspend fun generateFlashcards(
        subjectTitle: String,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        chunks: List<PdfChunkEntity>,
        count: Int,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_1_FLASH_LITE
    ): List<Triple<String, String, String>> = studyMaterialRequests.generateFlashcards(subjectTitle, pdfSources, pageSnapshots, chunks, count, language, selectedModel)

    suspend fun generateComparisonJson(
        subjectTitle: String,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        chunks: List<PdfChunkEntity>,
        focusTopic: String,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_1_FLASH_LITE
    ): String = studyMaterialRequests.generateComparisonJson(subjectTitle, pdfSources, pageSnapshots, chunks, focusTopic, language, selectedModel)

    suspend fun generateWhiteboardLessonJson(
        subjectTitle: String,
        scopeLabel: String,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        chunks: List<PdfChunkEntity>,
        focusTopic: String,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_1_FLASH_LITE
    ): String = studyMaterialRequests.generateWhiteboardLessonJson(subjectTitle, scopeLabel, pdfSources, pageSnapshots, chunks, focusTopic, language, selectedModel)

    suspend fun evaluateWhiteboardStudentTurn(
        subjectTitle: String,
        slide: WhiteboardSlide,
        studentInput: String,
        isStudentQuestion: Boolean,
        recentTurns: List<WhiteboardInteractionEntry>,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        chunks: List<PdfChunkEntity>,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_1_FLASH_LITE
    ): ProfessorFeedbackResponse = studyMaterialRequests.evaluateWhiteboardStudentTurn(subjectTitle, slide, studentInput, isStudentQuestion, recentTurns, pdfSources, pageSnapshots, chunks, language, selectedModel)

    suspend fun solveHomeworkProblem(
        problemText: String,
        imageBitmap: Bitmap?,
        subjectTag: HomeworkSubjectTag,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_1_FLASH_LITE
    ): HomeworkSolutionData = studyMaterialRequests.solveHomeworkProblem(problemText, imageBitmap, subjectTag, language, selectedModel)

    fun streamHomeworkFollowUp(
        solution: HomeworkSolutionData,
        followUpQuestion: String,
        history: List<HomeworkFollowUpTurn>,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_1_FLASH_LITE
    ): Flow<String> = studyMaterialRequests.streamHomeworkFollowUp(solution, followUpQuestion, history, language, selectedModel)

    fun streamWeakTopicsRevisionPlan(
        subjectTitle: String,
        weakTopicsSummary: String,
        chunks: List<PdfChunkEntity>,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_1_FLASH_LITE
    ): Flow<String> = studyMaterialRequests.streamWeakTopicsRevisionPlan(subjectTitle, weakTopicsSummary, chunks, language, selectedModel)

    fun streamTutorReply(
        subjectTitle: String,
        question: String,
        selectedSnippet: String?,
        scopeFileName: String?,
        pdfSources: List<PdfInlineSource>,
        pageSnapshots: List<PdfPageSnapshot>,
        retrievedChunks: List<PdfChunkEntity>,
        recentHistory: List<TutorChatMessage>,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_1_FLASH_LITE,
        teachingStyle: TutorTeachingStyle = TutorTeachingStyle.SIMPLE,
        subjectMemoryContext: String = "",
        earlierConversationSummary: String = "",
        customMemoryPromptBlock: String = ""
    ): Flow<String> = studyMaterialRequests.streamTutorReply(subjectTitle, question, selectedSnippet, scopeFileName, pdfSources, pageSnapshots, retrievedChunks, recentHistory, language, selectedModel, teachingStyle, subjectMemoryContext, earlierConversationSummary, customMemoryPromptBlock)

    suspend fun analyzeKnowledgeMapBatch(
        documentName: String,
        batchIndex: Int,
        totalBatches: Int,
        batchContent: String,
        existingMainTopicTitles: List<String>,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        denseBatch: Boolean = false,
        auditContext: AiCallAuditContext = AiCallAuditContext(
            stage = "KNOWLEDGE_MAP_BATCH",
            batchIndex = batchIndex
        ),
        pageSnapshots: List<PdfPageSnapshot> = emptyList()
    ): String = documentTeachingRequests.analyzeKnowledgeMapBatch(documentName, batchIndex, totalBatches, batchContent, existingMainTopicTitles, language, userSelectedModel, denseBatch, auditContext, pageSnapshots)

    suspend fun synthesizeKnowledgeMapCrossLinks(
        documentName: String,
        topicOutlineDigest: String,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        auditContext: AiCallAuditContext = AiCallAuditContext(stage = "KNOWLEDGE_MAP_SYNTHESIS")
    ): String = documentTeachingRequests.synthesizeKnowledgeMapCrossLinks(documentName, topicOutlineDigest, language, userSelectedModel, auditContext)

    suspend fun generateDeepTopicTeachingSection(
        documentName: String,
        topicTitle: String,
        sectionTitle: String,
        sectionIndex: Int,
        totalSections: Int,
        assembledEvidence: String,
        relatedTopicsContext: String,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        includeExternalKnowledge: Boolean = false,
        auditContext: AiCallAuditContext = AiCallAuditContext(stage = "DEEP_TEACHING")
    ): String = documentTeachingRequests.generateDeepTopicTeachingSection(documentName, topicTitle, sectionTitle, sectionIndex, totalSections, assembledEvidence, relatedTopicsContext, language, userSelectedModel, includeExternalKnowledge, auditContext)

    suspend fun generateWholeStudyBatch(
        mode: StudyMode,
        subjectTitle: String,
        scopeLabel: String,
        unit: com.example.domain.intelligence.StudyBatchUnit,
        unitIndex: Int,
        totalUnits: Int,
        priorHeadingsOutline: String,
        language: AppLanguage,
        selectedModel: GeminiModelOption,
        customMemoryPromptBlock: String = "",
        pageSnapshots: List<PdfPageSnapshot> = emptyList(),
        auditContext: AiCallAuditContext = AiCallAuditContext(stage = "WHOLE_STUDY_${mode.key}")
    ): String = documentTeachingRequests.generateWholeStudyBatch(mode, subjectTitle, scopeLabel, unit, unitIndex, totalUnits, priorHeadingsOutline, language, selectedModel, customMemoryPromptBlock, pageSnapshots, auditContext)

    suspend fun repairWholeStudyMissingPages(
        mode: StudyMode,
        subjectTitle: String,
        unit: com.example.domain.intelligence.StudyBatchUnit,
        missingPages: List<Int>,
        missingSourceText: String,
        language: AppLanguage,
        selectedModel: GeminiModelOption,
        pageSnapshots: List<PdfPageSnapshot> = emptyList(),
        auditContext: AiCallAuditContext = AiCallAuditContext(stage = "WHOLE_STUDY_PAGE_REPAIR_${mode.key}")
    ): String = documentTeachingRequests.repairWholeStudyMissingPages(mode, subjectTitle, unit, missingPages, missingSourceText, language, selectedModel, pageSnapshots, auditContext)

    suspend fun generateWholeStudyIntegratedRecap(
        mode: StudyMode,
        scopeLabel: String,
        orderedOutline: String,
        language: AppLanguage,
        selectedModel: GeminiModelOption,
        auditContext: AiCallAuditContext = AiCallAuditContext(stage = "WHOLE_STUDY_RECAP")
    ): String = documentTeachingRequests.generateWholeStudyIntegratedRecap(mode, scopeLabel, orderedOutline, language, selectedModel, auditContext)

    suspend fun generateDeepTopicGapFill(
        documentName: String,
        topicTitle: String,
        uncoveredEvidence: String,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        auditContext: AiCallAuditContext = AiCallAuditContext(stage = "DEEP_TEACHING_GAP_FILL")
    ): String = documentTeachingRequests.generateDeepTopicGapFill(documentName, topicTitle, uncoveredEvidence, language, userSelectedModel, auditContext)

    suspend fun generateCompletePageExplanation(
        documentName: String,
        pageNumber: Int,
        pageBlocksContent: String,
        pageSnapshot: PdfPageSnapshot?,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        auditContext: AiCallAuditContext = AiCallAuditContext(
            stage = "PAGE_EXPLANATION",
            pageNumbersCsv = pageNumber.toString()
        )
    ): String = documentTeachingRequests.generateCompletePageExplanation(documentName, pageNumber, pageBlocksContent, pageSnapshot, language, userSelectedModel, auditContext)

    suspend fun distillDocumentSummaryWindow(
        documentName: String,
        windowIndex: Int,
        totalWindows: Int,
        pageRangeLabel: String,
        windowContent: String,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        auditContext: AiCallAuditContext = AiCallAuditContext(stage = "DOCUMENT_SUMMARY_DISTILL")
    ): String = documentTeachingRequests.distillDocumentSummaryWindow(documentName, windowIndex, totalWindows, pageRangeLabel, windowContent, language, userSelectedModel, auditContext)

    suspend fun generateComprehensiveDocumentSummary(
        documentName: String,
        totalPages: Int,
        knowledgeMapBlueprint: String,
        documentSourceMaterial: String,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        regenerationReason: String = "",
        coveredPageNumbers: List<Int> = emptyList(),
        unprocessedPageNumbers: List<Int> = emptyList(),
        ocrPendingPageNumbers: List<Int> = emptyList(),
        hasTables: Boolean = false,
        hasEquations: Boolean = false,
        hasFigures: Boolean = false,
        auditContext: AiCallAuditContext = AiCallAuditContext(stage = "DOCUMENT_SUMMARY")
    ): String = documentTeachingRequests.generateComprehensiveDocumentSummary(documentName, totalPages, knowledgeMapBlueprint, documentSourceMaterial, language, userSelectedModel, regenerationReason, coveredPageNumbers, unprocessedPageNumbers, ocrPendingPageNumbers, hasTables, hasEquations, hasFigures, auditContext)

    suspend fun updateDocumentSummaryIncrementally(
        documentName: String,
        existingSummaryMarkdown: String,
        affectedPages: List<Int>,
        affectedPagesContent: String,
        affectedTopicsContext: String,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        auditContext: AiCallAuditContext = AiCallAuditContext(stage = "DOCUMENT_SUMMARY_INCREMENTAL_UPDATE")
    ): String = documentTeachingRequests.updateDocumentSummaryIncrementally(documentName, existingSummaryMarkdown, affectedPages, affectedPagesContent, affectedTopicsContext, language, userSelectedModel, auditContext)

    suspend fun quickDocumentSelectionAction(
        action: PdfSelectionAiAction,
        selectedText: String,
        documentName: String,
        pageNumber: Int,
        surroundingPageContext: String = "",
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        auditContext: AiCallAuditContext = AiCallAuditContext(stage = "PDF_SELECTION_ACTION")
    ): String = documentTeachingRequests.quickDocumentSelectionAction(action, selectedText, documentName, pageNumber, surroundingPageContext, language, userSelectedModel, auditContext)
}

/**
 * Collects a stream with separate first-token, inter-chunk idle, and maximum total duration budgets
 * so healthy long explanations/summaries are never prematurely severed at 25 seconds while stalled
 * streams still fail fast and cascade cleanly.
 */
internal suspend fun <T> collectWithStallTimeout(
    source: Flow<T>,
    firstItemTimeoutMs: Long,
    idleItemTimeoutMs: Long,
    maxTotalDurationMs: Long,
    onItem: suspend (T) -> Unit
) = coroutineScope {
    val channel = Channel<Result<T>>(Channel.UNLIMITED)
    val producer = launch {
        try {
            source.collect { item ->
                channel.send(Result.success(item))
            }
            channel.close()
        } catch (e: CancellationException) {
            channel.close(e)
            throw e
        } catch (t: Throwable) {
            channel.send(Result.failure(t))
            channel.close()
        }
    }
    val startedAt = System.currentTimeMillis()
    var receivedAny = false
    try {
        while (true) {
            val remainingTotal = maxTotalDurationMs - (System.currentTimeMillis() - startedAt)
            if (remainingTotal <= 0L) {
                withTimeout(1L) { delay(50L) }
            }
            val stepLimit = minOf(
                if (receivedAny) idleItemTimeoutMs else firstItemTimeoutMs,
                remainingTotal.coerceAtLeast(1L)
            )
            val received = withTimeout(stepLimit) { channel.receiveCatching() }
            if (received.isClosed) {
                val err = received.exceptionOrNull()
                if (err != null) throw err
                break
            }
            received.getOrThrow().fold(
                onSuccess = { item ->
                    receivedAny = true
                    onItem(item)
                },
                onFailure = { err -> throw err }
            )
        }
    } finally {
        producer.cancel()
        channel.close()
    }
}
