package com.example.data.ai

import android.graphics.Bitmap
import com.example.core.AiFallbackPolicy
import com.example.core.AppLanguage
import com.example.core.AppLogger
import com.example.core.StudyErrorFormatter
import com.example.domain.ai.AiCallAuditContext
import com.example.domain.ai.AiTaskProfile
import com.example.domain.ai.GeminiEmptyResponseCause
import com.example.domain.ai.GeminiEmptyResponseException
import com.example.domain.ai.GeminiResponseInspection
import com.example.domain.ai.GeminiThinkingConfigResolver
import com.example.domain.ai.TokenEstimator
import com.google.firebase.Firebase
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.thinkingConfig
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal class PageVisionRequests(private val service: StudyAiService) {
    /**
     * Multimodal Vision OCR + Scientific Diagram & Table Extractor for scanned or image-rich PDF pages.
     * Flattens transparent alpha onto white, tries the user's selected Gemini model cascade, retries once
     * with a compact image payload on transient timeouts/overloads, and never marks empty responses as valid.
     */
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
    ): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            throw IllegalStateException("Page bitmap is invalid or recycled for OCR.")
        }
        if (!service.isOnlineProvider()) {
            throw java.io.IOException("Device is offline — internet connection is required for Vision OCR.")
        }
        val startedMs = System.currentTimeMillis()
        val effectiveOcrModel = GeminiThinkingConfigResolver.routeOcrModel(selectedModel, isEscalationPass)
        val ocrTaskProfile = if (isEscalationPass) AiTaskProfile.OCR_ESCALATION else AiTaskProfile.VISION_OCR
        val resolvedThinking = GeminiThinkingConfigResolver.resolve(effectiveOcrModel.modelId, ocrTaskProfile)
        val ocrTaskLabel = if (isEscalationPass) "VisionOCR_Escalate_p$pageNumber" else "VisionOCR_p$pageNumber"

        val langHint = if (language == AppLanguage.AR) "Arabic and English" else "English and Arabic"
        val prompt = """
            You are an academic OCR and scientific document reader analyzing "$fileName" (page $pageNumber).
            Transcribe ALL visible printed or handwritten text, headings, equations, and table entries accurately in their original language ($langHint).
            Preserve logical reading order (Arabic RTL paragraphs, English/scientific terms verbatim, math/chemical formulas cleanly, and tables row-by-row).
            If the page contains a scientific diagram, chart, graph, histology/microscopy slide, or anatomical/circuit figure (even with no labels), write a concise educational description starting with [DIAGRAM_DETECTED] describing the visible structures, stains, labels, and relationships.
            If the page is genuinely blank or a decorative divider with zero readable text and zero scientific figures, output exactly: [NO_TEXT_PAGE]
            Never return an empty response. Output clean plain text only without markdown code fences. Never invent unseen content.
        """.trimIndent()

        val effectiveTimeoutMs = timeoutMs.coerceAtLeast(22_000L)
        val boundedWidth = adaptiveWidthPx.coerceIn(960, 1440)
        val rawPrimaryJpeg = encodeBitmapForVisionJpeg(bitmap, maxWidthPx = boundedWidth, quality = 78)
        val primaryInlinePart = if (isValidJpegBytes(rawPrimaryJpeg)) {
            RestInlinePart(mimeType = "image/jpeg", bytes = rawPrimaryJpeg)
        } else {
            val pngBytes = encodeBitmapForVisionPng(bitmap, maxWidthPx = boundedWidth.coerceAtMost(1024))
            if (pngBytes.isEmpty()) {
                throw IllegalStateException("Failed to encode page bitmap for Vision OCR ($fileName p.$pageNumber).")
            }
            RestInlinePart(mimeType = "image/png", bytes = pngBytes)
        }
        val compactInlinePart by lazy {
            val jpeg = encodeBitmapForVisionJpeg(bitmap, maxWidthPx = 920, quality = 64)
            if (isValidJpegBytes(jpeg)) {
                RestInlinePart(mimeType = "image/jpeg", bytes = jpeg)
            } else {
                RestInlinePart(mimeType = "image/png", bytes = encodeBitmapForVisionPng(bitmap, maxWidthPx = 800))
            }
        }
        val pngFallbackPart by lazy {
            RestInlinePart(mimeType = "image/png", bytes = encodeBitmapForVisionPng(bitmap, maxWidthPx = 800))
        }
        val estInputTokens = TokenEstimator.estimateTextTokens(prompt) +
            TokenEstimator.estimateImageTokens(boundedWidth, ((bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1)) * boundedWidth).toInt())
        val payloadHash = TokenEstimator.shortSha256("$fileName|p$pageNumber|${primaryInlinePart.bytes.size}|$isEscalationPass")

        fun parseOcrOutcome(raw: String, modelLabel: String): Pair<String, Boolean> {
            val cleaned = raw
                .replace(Regex("^```(?:markdown|text)?\\s*", RegexOption.IGNORE_CASE), "")
                .replace(Regex("```\\s*$"), "")
                .trim()
            if (cleaned.isBlank()) {
                throw GeminiEmptyResponseException(
                    GeminiResponseInspection(
                        modelId = modelLabel,
                        apiVersion = "",
                        httpStatus = 200,
                        candidateCount = 1,
                        finishReason = "STOP",
                        promptBlockReason = "",
                        blockedSafetyCategories = emptyList(),
                        visibleText = "",
                        thoughtPartCount = 0,
                        nonTextPartCount = 0,
                        hasContentObject = true,
                        isStreaming = false,
                        cause = GeminiEmptyResponseCause.NO_CONTENT_OR_PARTS
                    )
                )
            }
            if (cleaned.equals("[NO_TEXT_PAGE]", ignoreCase = true) ||
                cleaned.contains("[NO_TEXT_PAGE]", ignoreCase = true) && cleaned.length <= 40
            ) {
                val marker = if (language == AppLanguage.AR) {
                    "📄 صفحة بصرية أو فاصل بدون نص مطبوع (صفحة $pageNumber)"
                } else {
                    "📄 Visual or divider page with no printed text (Page $pageNumber)"
                }
                return marker to true
            }
            val hasDiagram = cleaned.contains("[DIAGRAM_DETECTED]", ignoreCase = true)
            val formatted = cleaned
                .replace(Regex("\\[DIAGRAM_DETECTED]\\s*", RegexOption.IGNORE_CASE), "📊 ")
                .trim()
            return formatted to hasDiagram
        }

        val providerKeys = service.resolveProviderApiKeys()
        val customApiKey = providerKeys.geminiKey.trim()
        val effectiveGeminiOcrModel = effectiveOcrModel
        val effectiveGeminiSelectedModel = selectedModel
        val ocrCandidates = GeminiThinkingConfigResolver.buildOcrCandidateModelIds(
            effectiveGeminiOcrModel,
            effectiveGeminiSelectedModel
        )
        var customKeyPrimaryError: Throwable? = null

        val ocrTotalBudgetMs = (effectiveTimeoutMs * 2L).coerceIn(45_000L, 65_000L)
        val ocrDeadlineMs = startedMs + ocrTotalBudgetMs
        fun remainingOcrBudgetMs(): Long = (ocrDeadlineMs - System.currentTimeMillis()).coerceAtLeast(0L)

        if (customApiKey.isNotEmpty()) {
            val perRequestReadTimeout = 30_000
            val primaryOcrBudgetMs = remainingOcrBudgetMs().coerceAtLeast(20_000L)
            var firstError: Throwable? = null
            try {
                val res = withTimeout(primaryOcrBudgetMs + 4_000L) {
                    GeminiDirectRestClient.generateContent(
                        apiKey = customApiKey,
                        modelCandidates = ocrCandidates,
                        inlineParts = listOf(primaryInlinePart),
                        textPrompt = prompt,
                        responseSchemaKey = null,
                        readTimeoutMs = perRequestReadTimeout,
                        maxOutputTokens = 4096,
                        thinkingBudget = resolvedThinking.thinkingBudget,
                        maxCascadeModels = MAX_CASCADE_CANDIDATES,
                        totalBudgetMs = primaryOcrBudgetMs,
                        taskLabel = ocrTaskLabel,
                        onAttemptFailed = { failedModel, statusCode, errMsg ->
                            val extractedCause = Regex("""cause=([A-Z0-9_]+)""").find(errMsg)?.groupValues?.getOrNull(1)
                            service.emitUsageValues(
                                modelId = failedModel,
                                taskLabel = ocrTaskLabel,
                                prompt = 0,
                                output = 0,
                                total = 0,
                                usageMetadataAvailable = false,
                                durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                                retried = false,
                                retryReason = extractedCause ?: statusCode?.let { "HTTP $it" } ?: "OcrError",
                                estimatedInputTokens = estInputTokens,
                                status = "FAILED",
                                errorMessage = errMsg,
                                thinkingConfigLabel = resolvedThinking.label,
                                transport = "DIRECT_REST",
                                payloadHash = payloadHash,
                                auditContext = auditContext
                            )
                        }
                    )
                }
                val parsed = parseOcrOutcome(res.text, res.modelUsed)
                service.emitUsageValues(
                    modelId = res.modelUsed,
                    taskLabel = ocrTaskLabel,
                    prompt = res.usage.promptTokens,
                    output = res.usage.outputTokens,
                    total = res.usage.totalTokens,
                    usageMetadataAvailable = res.usage.usageMetadataAvailable,
                    durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                    thoughtsTokens = res.usage.thoughtsTokens,
                    cachedContentTokens = res.usage.cachedContentTokens,
                    estimatedInputTokens = estInputTokens,
                    finishReason = res.usage.finishReason,
                    status = "SUCCESS",
                    thinkingConfigLabel = GeminiThinkingConfigResolver.resolve(res.modelUsed, ocrTaskProfile).label,
                    transport = "DIRECT_REST",
                    payloadHash = payloadHash,
                    auditContext = auditContext,
                    requestedModelId = res.requestedModelId,
                    wasFallback = res.wasFallback,
                    wasRouted = res.wasRouted,
                    routingNote = res.routingNote
                )
                return@withContext parsed
            } catch (e: CancellationException) {
                if (e !is TimeoutCancellationException) throw e
                firstError = e
                AppLogger.w(AI_TAG, "Custom API Vision OCR timed out for $fileName p.$pageNumber; checking compact image retry", e)
            } catch (e: GeminiApiHttpException) {
                val isBadKey = e.statusCode == 401 || e.statusCode == 403 ||
                    e.message.contains("API key not valid", ignoreCase = true) ||
                    e.message.contains("API_KEY_INVALID", ignoreCase = true)
                if (isBadKey) {
                    AppLogger.e(AI_TAG, "Custom API Vision OCR auth error (${e.statusCode}) for $fileName p.$pageNumber", e)
                    throw e
                }
                firstError = e
                AppLogger.w(AI_TAG, "Custom API Vision OCR HTTP ${e.statusCode} for $fileName p.$pageNumber; checking compact image retry", e)
            } catch (e: Exception) {
                if (e is java.net.UnknownHostException || e is java.net.ConnectException || !service.isOnlineProvider()) {
                    throw e
                }
                firstError = e
                AppLogger.w(AI_TAG, "Custom API Vision OCR failed for $fileName p.$pageNumber; checking compact image retry", e)
            }
            customKeyPrimaryError = firstError

            if (!service.isOnlineProvider()) throw firstError
            val firstHttpCode = (firstError as? GeminiApiHttpException)?.statusCode
            val isDeterministicBlock = (firstError as? GeminiEmptyResponseException)
                ?.inspection?.cause?.isDeterministicContentBlock == true
            val retryPart = if (firstHttpCode == 400 && primaryInlinePart.mimeType == "image/jpeg") {
                if (pngFallbackPart.bytes.isNotEmpty()) pngFallbackPart else compactInlinePart
            } else {
                compactInlinePart
            }
            val compactOcrBudgetMs = remainingOcrBudgetMs()
            val canCompactOcrRetry = !isDeterministicBlock &&
                compactOcrBudgetMs >= 14_000L &&
                retryPart.bytes.isNotEmpty() &&
                firstHttpCode != 429 &&
                firstHttpCode != 401 &&
                firstHttpCode != 403 &&
                !(firstHttpCode == 400 && primaryInlinePart.mimeType != "image/jpeg")
            val compactParsed = if (canCompactOcrRetry) {
                try {
                    val refreshedOcrCandidates = GeminiThinkingConfigResolver.buildOcrCandidateModelIds(effectiveGeminiOcrModel, effectiveGeminiSelectedModel)
                    val compactRes = withTimeout(compactOcrBudgetMs + 3_000L) {
                        GeminiDirectRestClient.generateContent(
                            apiKey = customApiKey,
                            modelCandidates = refreshedOcrCandidates,
                            inlineParts = listOf(retryPart),
                            textPrompt = prompt,
                            responseSchemaKey = null,
                            readTimeoutMs = compactOcrBudgetMs.toInt().coerceIn(14_000, 26_000),
                            maxOutputTokens = 4096,
                            thinkingBudget = null,
                            maxCascadeModels = 2,
                            totalBudgetMs = compactOcrBudgetMs,
                            taskLabel = "$ocrTaskLabel:Compact"
                        )
                    }
                    val parsed = parseOcrOutcome(compactRes.text, compactRes.modelUsed)
                    service.emitUsageValues(
                        modelId = compactRes.modelUsed,
                        taskLabel = ocrTaskLabel,
                        prompt = compactRes.usage.promptTokens,
                        output = compactRes.usage.outputTokens,
                        total = compactRes.usage.totalTokens,
                        usageMetadataAvailable = compactRes.usage.usageMetadataAvailable,
                        durationMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L),
                        retried = true,
                        retryReason = if (retryPart.mimeType == "image/png") "PngRescueRetry" else "CompactJpegRetry",
                        thoughtsTokens = compactRes.usage.thoughtsTokens,
                        cachedContentTokens = compactRes.usage.cachedContentTokens,
                        estimatedInputTokens = estInputTokens,
                        finishReason = compactRes.usage.finishReason,
                        status = "SUCCESS",
                        thinkingConfigLabel = GeminiThinkingConfigResolver.resolve(compactRes.modelUsed, ocrTaskProfile).label,
                        transport = "DIRECT_REST",
                        retryAttempt = 1,
                        payloadHash = payloadHash,
                        auditContext = auditContext,
                        requestedModelId = compactRes.requestedModelId,
                        wasFallback = compactRes.wasFallback,
                        wasRouted = compactRes.wasRouted,
                        routingNote = compactRes.routingNote
                    )
                    parsed
                } catch (e: CancellationException) {
                    if (e !is TimeoutCancellationException) throw e
                    null
                } catch (e: Exception) {
                    customKeyPrimaryError = e
                    AppLogger.w(AI_TAG, "Custom API Vision OCR compact/PNG retry failed for $fileName p.$pageNumber", e)
                    null
                }
            } else null
            if (compactParsed != null) {
                return@withContext compactParsed
            }
            throw customKeyPrimaryError
        }

        if (MeteredStudy.enabled) {
            val text = MeteredStudy.generate(effectiveOcrModel, prompt, listOf(primaryInlinePart),
                false, 4096, ocrTaskLabel, service.onUsageRecorded)
            return@withContext parseOcrOutcome(text, effectiveOcrModel.modelId)
        }
        try {
            com.example.core.prepareFirebaseAppCheckForRequest()
        } catch (e: IllegalStateException) {
            throw customKeyPrimaryError ?: e
        }
        // Firebase AI Logic SDK OCR cascade (strictly bounded to MAX_CASCADE_CANDIDATES within unified budget)
        var lastError: Throwable? = customKeyPrimaryError
        for ((idx, ocrModelId) in ocrCandidates.take(MAX_CASCADE_CANDIDATES).withIndex()) {
            if (!service.isOnlineProvider()) {
                lastError = java.io.IOException("Connection lost during Vision OCR.")
                break
            }
            val sdkOcrBudgetMs = remainingOcrBudgetMs()
            if (idx > 0 && sdkOcrBudgetMs < 10_000L) break
            val payloadPart = if (idx == 0) primaryInlinePart else compactInlinePart
            if (payloadPart.bytes.isEmpty()) continue
            val attemptTimeout = sdkOcrBudgetMs
                .coerceAtLeast(12_000L)
                .coerceAtMost(if (idx == 0) effectiveTimeoutMs else FALLBACK_TIMEOUT_MS)
            var retriedWithoutThinking = false
            while (true) {
                val attemptStart = System.currentTimeMillis()
                val candidateThinking = GeminiThinkingConfigResolver.resolve(ocrModelId, ocrTaskProfile)
                val ocrModel = service.getGeneralModel(ocrModelId, ocrTaskProfile, maxOutputTokensLimit = 4096)
                try {
                    val response = withTimeout(attemptTimeout) {
                        val input = content {
                            inlineData(payloadPart.bytes, payloadPart.mimeType)
                            text(prompt)
                        }
                        PlanPreview.request { com.example.core.withAppCheckRecovery { ocrModel.generateContent(input) } }
                    }
                    val rawSdkText = response.text.orEmpty()
                    if (rawSdkText.isBlank()) {
                        val sdkFinish = response.candidates.firstOrNull()?.finishReason?.name.orEmpty()
                        val sdkBlock = response.promptFeedback?.blockReason?.name.orEmpty()
                        val sdkCause = when {
                            sdkBlock.isNotBlank() && !sdkBlock.equals("BLOCK_REASON_UNSPECIFIED", ignoreCase = true) ->
                                GeminiEmptyResponseCause.PROMPT_SAFETY_BLOCKED
                            sdkFinish.contains("SAFETY", ignoreCase = true) ||
                                sdkFinish.contains("PROHIBITED", ignoreCase = true) ||
                                sdkFinish.contains("BLOCKLIST", ignoreCase = true) ->
                                GeminiEmptyResponseCause.CANDIDATE_SAFETY_BLOCKED
                            sdkFinish.contains("RECITATION", ignoreCase = true) ->
                                GeminiEmptyResponseCause.RECITATION_BLOCKED
                            sdkFinish.contains("MAX_TOKENS", ignoreCase = true) ->
                                GeminiEmptyResponseCause.MAX_TOKENS_EMPTY
                            response.candidates.isEmpty() -> GeminiEmptyResponseCause.EMPTY_CANDIDATES
                            else -> GeminiEmptyResponseCause.NO_CONTENT_OR_PARTS
                        }
                        throw GeminiEmptyResponseException(
                            GeminiResponseInspection(
                                modelId = ocrModelId,
                                apiVersion = "firebase-sdk",
                                httpStatus = 200,
                                candidateCount = response.candidates.size,
                                finishReason = sdkFinish,
                                promptBlockReason = sdkBlock,
                                blockedSafetyCategories = emptyList(),
                                visibleText = "",
                                thoughtPartCount = 0,
                                nonTextPartCount = 0,
                                hasContentObject = response.candidates.isNotEmpty(),
                                isStreaming = false,
                                retryCount = idx,
                                cause = sdkCause
                            )
                        )
                    }
                    val parsed = parseOcrOutcome(rawSdkText, ocrModelId)
                    AiFallbackPolicy.markModelHealthy(ocrModelId)
                    service.emitUsage(
                        modelId = ocrModelId,
                        taskLabel = ocrTaskLabel,
                        meta = response.usageMetadata,
                        durationMs = (System.currentTimeMillis() - attemptStart).coerceAtLeast(1L),
                        retried = idx > 0 || retriedWithoutThinking,
                        retryReason = when {
                            retriedWithoutThinking -> "ThinkingOmittedRetry"
                            idx > 0 -> "ModelFallback"
                            else -> ""
                        },
                        estimatedInputTokens = estInputTokens,
                        finishReason = response.candidates.firstOrNull()?.finishReason?.name.orEmpty(),
                        status = "SUCCESS",
                        thinkingConfigLabel = candidateThinking.label,
                        transport = "FIREBASE_SDK",
                        retryAttempt = idx + if (retriedWithoutThinking) 1 else 0,
                        payloadHash = payloadHash,
                        auditContext = auditContext
                    )
                    return@withContext parsed
                } catch (e: CancellationException) {
                    if (e !is TimeoutCancellationException) throw e
                    lastError = e
                    service.emitUsage(
                        modelId = ocrModelId,
                        taskLabel = ocrTaskLabel,
                        meta = null,
                        durationMs = (System.currentTimeMillis() - attemptStart).coerceAtLeast(1L),
                        retried = idx > 0,
                        retryReason = "Timeout",
                        estimatedInputTokens = estInputTokens,
                        status = "FAILED",
                        errorMessage = "OCR timeout",
                        thinkingConfigLabel = candidateThinking.label,
                        transport = "FIREBASE_SDK",
                        retryAttempt = idx,
                        payloadHash = payloadHash,
                        auditContext = auditContext
                    )
                    break
                } catch (e: Exception) {
                    val errCat = AiRequestRetryPolicy.classifyError(e)
                    if (!retriedWithoutThinking &&
                        candidateThinking.thinkingBudget != null &&
                        errCat == AiErrorCategory.INVALID_REQUEST &&
                        GeminiThinkingConfigResolver.isThinkingConfigRejection(e.message.orEmpty())
                    ) {
                        GeminiThinkingConfigResolver.markModelRejectedThinkingBudget(ocrModelId)
                        retriedWithoutThinking = true
                        AppLogger.w(AI_TAG, "Firebase SDK Vision OCR HTTP 400 with thinkingBudget on $ocrModelId; retrying immediately without thinkingConfig")
                        continue
                    }
                    // When the user configured a custom API key, keep the real custom-API error instead of
                    // overwriting it with a Firebase App Check failure on direct-APK / Huawei devices.
                    lastError = if (customKeyPrimaryError != null && StudyErrorFormatter.isAuthOrAppCheckError(e)) {
                        customKeyPrimaryError
                    } else {
                        e
                    }
                    AppLogger.w(AI_TAG, "Vision OCR failed on $ocrModelId for $fileName p.$pageNumber: ${e.message}")
                    service.emitUsage(
                        modelId = ocrModelId,
                        taskLabel = ocrTaskLabel,
                        meta = null,
                        durationMs = (System.currentTimeMillis() - attemptStart).coerceAtLeast(1L),
                        retried = idx > 0,
                        retryReason = e.javaClass.simpleName,
                        estimatedInputTokens = estInputTokens,
                        status = "FAILED",
                        errorMessage = e.message.orEmpty(),
                        thinkingConfigLabel = candidateThinking.label,
                        transport = "FIREBASE_SDK",
                        retryAttempt = idx,
                        payloadHash = payloadHash,
                        auditContext = auditContext
                    )
                    if (StudyErrorFormatter.isAuthOrAppCheckError(e)) {
                        if (StudyErrorFormatter.isAppCheckError(e)) com.example.core.markAppCheckFallbackRejected()
                        throw lastError
                    }
                    if (errCat == AiErrorCategory.NETWORK_ERROR) {
                        throw lastError
                    }
                    val isQuota = StudyErrorFormatter.isQuotaExhaustedError(e)
                    val isUnavailable = StudyErrorFormatter.isModelUnavailableOrNotFoundError(e)
                    if (isQuota || isUnavailable) {
                        AiFallbackPolicy.markModelExhausted(
                            modelId = ocrModelId,
                            errorMessage = e.message.orEmpty(),
                            isDailyOrUnavailable = isUnavailable,
                            isUnavailable404 = isUnavailable
                        )
                    }
                    break
                }
            }
        }
        throw lastError ?: IllegalStateException("Vision OCR failed for $fileName p.$pageNumber")
    }

    private fun isValidJpegBytes(bytes: ByteArray): Boolean =
        bytes.size >= 100 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()

    private fun encodeBitmapForVisionJpeg(
        bitmap: Bitmap,
        maxWidthPx: Int,
        quality: Int
    ): ByteArray {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return ByteArray(0)
        val maxHeightPx = (maxWidthPx * 1.75f).toInt().coerceAtLeast(maxWidthPx)
        var working = bitmap
        var scaledTemp: Bitmap? = null
        if (bitmap.width > maxWidthPx || bitmap.height > maxHeightPx) {
            val scale = minOf(
                maxWidthPx.toFloat() / bitmap.width.coerceAtLeast(1).toFloat(),
                maxHeightPx.toFloat() / bitmap.height.coerceAtLeast(1).toFloat()
            )
            val targetW = (bitmap.width * scale).toInt().coerceAtLeast(1)
            val targetH = (bitmap.height * scale).toInt().coerceAtLeast(1)
            scaledTemp = runCatching { Bitmap.createScaledBitmap(bitmap, targetW, targetH, true) }.getOrNull()
            if (scaledTemp != null) working = scaledTemp
        }

        // Normalize to opaque white-backed ARGB_8888 so RGB_565 / HARDWARE / alpha bitmaps always
        // produce standards-compliant JPEG streams across all Android & Huawei/EMUI encoders.
        var flattenedTemp: Bitmap? = null
        if (working.hasAlpha() || working.config != Bitmap.Config.ARGB_8888) {
            flattenedTemp = runCatching {
                val outBmp = Bitmap.createBitmap(working.width, working.height, Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(outBmp)
                canvas.drawColor(android.graphics.Color.WHITE)
                canvas.drawBitmap(working, 0f, 0f, null)
                outBmp
            }.getOrNull()
            if (flattenedTemp != null) working = flattenedTemp
        }

        return try {
            ByteArrayOutputStream().use { out ->
                val ok = working.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(40, 95), out)
                if (ok) out.toByteArray() else ByteArray(0)
            }
        } catch (_: Exception) {
            ByteArray(0)
        } finally {
            if (flattenedTemp != null && !flattenedTemp.isRecycled) flattenedTemp.recycle()
            if (scaledTemp != null && scaledTemp !== bitmap && !scaledTemp.isRecycled) {
                scaledTemp.recycle()
            }
        }
    }

    private fun encodeBitmapForVisionPng(
        bitmap: Bitmap,
        maxWidthPx: Int
    ): ByteArray {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return ByteArray(0)
        val maxHeightPx = (maxWidthPx * 1.75f).toInt().coerceAtLeast(maxWidthPx)
        var working = bitmap
        var scaledTemp: Bitmap? = null
        if (bitmap.width > maxWidthPx || bitmap.height > maxHeightPx) {
            val scale = minOf(
                maxWidthPx.toFloat() / bitmap.width.coerceAtLeast(1).toFloat(),
                maxHeightPx.toFloat() / bitmap.height.coerceAtLeast(1).toFloat()
            )
            val targetW = (bitmap.width * scale).toInt().coerceAtLeast(1)
            val targetH = (bitmap.height * scale).toInt().coerceAtLeast(1)
            scaledTemp = runCatching { Bitmap.createScaledBitmap(bitmap, targetW, targetH, true) }.getOrNull()
            if (scaledTemp != null) working = scaledTemp
        }
        var flattenedTemp: Bitmap? = null
        if (working.hasAlpha() || working.config != Bitmap.Config.ARGB_8888) {
            flattenedTemp = runCatching {
                val outBmp = Bitmap.createBitmap(working.width, working.height, Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(outBmp)
                canvas.drawColor(android.graphics.Color.WHITE)
                canvas.drawBitmap(working, 0f, 0f, null)
                outBmp
            }.getOrNull()
            if (flattenedTemp != null) working = flattenedTemp
        }
        return try {
            ByteArrayOutputStream().use { out ->
                val ok = working.compress(Bitmap.CompressFormat.PNG, 100, out)
                if (ok) out.toByteArray() else ByteArray(0)
            }
        } catch (_: Exception) {
            ByteArray(0)
        } finally {
            if (flattenedTemp != null && !flattenedTemp.isRecycled) flattenedTemp.recycle()
            if (scaledTemp != null && scaledTemp !== bitmap && !scaledTemp.isRecycled) {
                scaledTemp.recycle()
            }
        }
    }
}
