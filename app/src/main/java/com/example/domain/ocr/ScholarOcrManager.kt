package com.example.domain.ocr

import android.graphics.Bitmap
import android.util.Log
import com.example.core.AppLanguage
import com.example.data.ai.BaiduOcrErrorKind
import com.example.data.ai.BaiduOcrException
import com.example.data.ai.BaiduOcrMediaItem
import com.example.data.ai.BaiduOcrTransport
import com.example.data.ai.BaiduUnlimitedOcrConfig
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.StudyAiService
import com.example.domain.ai.AiCallAuditContext
import com.example.domain.ai.GeminiThinkingConfigResolver
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

private const val OCR_MGR_TAG = "ScholarOcrManager"

/**
 * Adapter encapsulating Gemini Vision OCR fallback calls (purely for OCR — never touches
 * Gemini models used for Deep Teaching, Document Summaries, AI Tutor, or Quizzes).
 */
fun interface GeminiOcrFallbackDelegate {
    suspend fun ocrPageWithGemini(
        bitmap: Bitmap,
        fileName: String,
        pageNumber: Int,
        language: AppLanguage,
        selectedModel: GeminiModelOption,
        isEscalationPass: Boolean,
        auditContext: AiCallAuditContext?
    ): Pair<String, Boolean>
}

/**
 * Helper for extracting a clean sub-PDF containing ONLY specified 1-based [pageNumbers]
 * so multi-page Baidu Unlimited-OCR 2 requests avoid unnecessary page-by-page splitting
 * while never resending already-completed pages.
 */
fun interface PdfChunkSlicer {
    suspend fun buildPdfBytesForPages(pdfFile: File, pageNumbers: List<Int>, totalPdfPages: Int): ByteArray?
}

object PdfBoxChunkSlicer : PdfChunkSlicer {
    override suspend fun buildPdfBytesForPages(
        pdfFile: File,
        pageNumbers: List<Int>,
        totalPdfPages: Int
    ): ByteArray? = withContext(Dispatchers.IO) {
        if (!pdfFile.exists() || pageNumbers.isEmpty()) return@withContext null
        val sorted = pageNumbers.distinct().sorted()
        // Zero unnecessary splitting: if ALL pages are requested and file is within official 50 MB & 500-page caps, send raw PDF directly!
        val isWholePdf = sorted.size == totalPdfPages &&
            sorted.first() == 1 &&
            sorted.last() == totalPdfPages &&
            pdfFile.length() <= BaiduUnlimitedOcrConfig.MAX_PDF_BASE64_RAW_BYTES &&
            totalPdfPages <= BaiduUnlimitedOcrConfig.MAX_PAGES_PER_REQUEST
        if (isWholePdf) {
            return@withContext runCatching { pdfFile.readBytes() }.getOrNull()
        }
        // Otherwise slice ONLY the uncompleted pending pages into a single clean sub-PDF
        runCatching {
            PDDocument.load(pdfFile).use { sourceDoc ->
                PDDocument().use { chunkDoc ->
                    val maxIdx = sourceDoc.numberOfPages
                    sorted.forEach { pNum ->
                        if (pNum in 1..maxIdx) {
                            chunkDoc.importPage(sourceDoc.getPage(pNum - 1))
                        }
                    }
                    if (chunkDoc.numberOfPages == 0) return@runCatching null
                    ByteArrayOutputStream().use { out ->
                        chunkDoc.save(out)
                        out.toByteArray()
                    }
                }
            }
        }.getOrNull()
    }
}

/**
 * Aggregated outcome of a unified multi-page document OCR execution.
 */
data class DocumentOcrBatchOutcome(
    val resultsByPage: Map<Int, UnifiedOcrPageResult>,
    val failedPageNumbers: Set<Int>,
    val baiduCompletedPages: Int,
    val geminiFallbackPages: Int,
    val switchedToGeminiMidDocument: Boolean,
    val lastError: Throwable? = null
)

/**
 * Unified OCR Manager — the SINGLE entry point for ALL OCR operations in ScholarAI:
 * PDF Reader, Knowledge Base, Deep Explanation, AI Tutor, Lecture Extraction, and Background Jobs.
 *
 * Guarantees:
 * - **Baidu Unlimited-OCR 2** is the default primary OCR engine.
 * - **Gemini Vision** is automatic OCR fallback ONLY when Baidu quota is confirmed exhausted,
 *   Baidu is unconfigured, Baidu credentials fail auth, or a single poor-quality page needs escalation.
 * - **Transient Baidu network / QPS rate-limit errors** retry Baidu with exponential backoff and
 *   NEVER falsely trigger Gemini quota fallback or corrupt quota state.
 * - **Mid-document seamless handoff**: if Baidu processes pages 1..40 and exhausts quota on page 41,
 *   pages 1..40 are preserved and persisted immediately while pages 41..N finish automatically via Gemini
 *   in exact page order with zero re-processing and zero duplication.
 */
class ScholarOcrManager(
    val quotaManager: BaiduQuotaManager,
    private val baiduTransport: BaiduOcrTransport,
    private val geminiDelegate: GeminiOcrFallbackDelegate,
    private val localGpuDelegate: LocalOnDeviceOcrDelegate? = null,
    private val pdfChunkSlicer: PdfChunkSlicer = PdfBoxChunkSlicer,
    private val maxTransientRetries: Int = 2,
    private val baseRetryDelayMs: Long = 1_200L,
    private val maxPagesPerBaiduPdfChunk: Int = 40,
    private val maxRawPdfChunkBytes: Long = 18L * 1024L * 1024L
) {
    /** True when the on-device `Unlimited-OCR-2_int8.litertlm` model is installed and verified safe to load. */
    fun isLocalGpuOcrReady(): Boolean = localGpuDelegate?.isModelReady() == true

    /** True when strict Local-Only Mode is active (must NEVER silently send pages to cloud OCR). */
    fun isLocalOnlyModeEnabled(): Boolean = localGpuDelegate?.isLocalOnlyMode == true

    /** Adaptive page render width in px based on the active performance profile (960 / 1152 / 1344). */
    fun recommendedLocalRenderWidthPx(): Int =
        localGpuDelegate?.recommendedRenderWidthPx() ?: LocalOcrPerformanceProfile.BALANCED.maxImageSidePx

    /**
     * Unified single-page or image OCR entry point.
     * Supports [forceEngine] for single-page re-OCR using the alternate engine without reprocessing the whole file.
     */
    suspend fun ocrSinglePage(
        bitmap: Bitmap,
        documentId: String,
        documentFingerprint: String,
        fileName: String,
        pageNumber: Int,
        language: AppLanguage,
        selectedGeminiModel: GeminiModelOption,
        isEscalationPass: Boolean = false,
        forceEngine: OcrEngineSource? = null,
        allowQualityAutoFallbackToGemini: Boolean = true,
        auditContext: AiCallAuditContext? = null
    ): UnifiedOcrPageResult {
        val idempotencyKey = "$documentFingerprint::p$pageNumber"
        val localEngine = localGpuDelegate
        val localOnly = localEngine?.isLocalOnlyMode == true

        // Phase 0 (Zero-API On-Device Primary — only if verified compatible & safely loadable):
        val shouldTryLocalGpu = localEngine != null &&
            localEngine.isModelReady() &&
            (forceEngine == null || forceEngine == OcrEngineSource.BAIDU_LOCAL_GPU_OCR)
        if (shouldTryLocalGpu) {
            try {
                val rawLocalText = localEngine.ocrPageBitmap(
                    bitmap = bitmap,
                    pageNumber = pageNumber,
                    language = language
                )
                val accelTag = localEngine.activeAcceleratorLabel.ifBlank { "On-Device" }
                val unifiedLocal = UnifiedOcrParser.buildUnifiedPageResult(
                    pageNumber = pageNumber,
                    rawText = rawLocalText,
                    source = OcrEngineSource.BAIDU_LOCAL_GPU_OCR,
                    modelUsed = "Unlimited-OCR-2 ($accelTag)"
                )
                if (unifiedLocal.status != OcrProcessingStatus.FAILED) {
                    if (unifiedLocal.status == OcrProcessingStatus.COMPLETED_LOW_QUALITY &&
                        allowQualityAutoFallbackToGemini &&
                        !localOnly &&
                        forceEngine != OcrEngineSource.BAIDU_LOCAL_GPU_OCR
                    ) {
                        Log.i(OCR_MGR_TAG, "Local OCR returned low quality for $fileName p.$pageNumber; trying Gemini rescue.")
                        val rescued = runCatching {
                            runGeminiSinglePage(
                                bitmap = bitmap,
                                idempotencyKey = idempotencyKey,
                                fileName = fileName,
                                pageNumber = pageNumber,
                                language = language,
                                selectedGeminiModel = selectedGeminiModel,
                                isEscalationPass = isEscalationPass,
                                auditContext = auditContext
                            )
                        }.getOrNull()
                        if (rescued != null && rescued.confidenceScore > unifiedLocal.confidenceScore) {
                            return rescued
                        }
                    }
                    return unifiedLocal
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (forceEngine == OcrEngineSource.BAIDU_LOCAL_GPU_OCR || localOnly) throw t
                Log.w(OCR_MGR_TAG, "On-device Unlimited-OCR 2 stopped for $fileName p.$pageNumber (${t.message}); falling back to next OCR engine.")
            } finally {
                localEngine.onBatchCompleted()
            }
        }

        // Strict Local-Only Mode guard (Section 10): NEVER silently transmit pages to any cloud OCR!
        if (localOnly && forceEngine != OcrEngineSource.BAIDU_UNLIMITED_OCR_2 && forceEngine != OcrEngineSource.GEMINI_VISION) {
            throw LocalOcrSafetyException(
                stopReason = LocalOcrSafetyException.StopReason.LOCAL_ONLY_CLOUD_BLOCKED,
                message = "Local-Only OCR mode is enabled, and on-device Unlimited-OCR-2 is unavailable or paused for device safety. Cloud OCR fallback is blocked."
            )
        }

        val decision = when (forceEngine) {
            OcrEngineSource.GEMINI_VISION -> OcrRoutingDecision(
                engine = OcrEngineSource.GEMINI_VISION,
                reason = "Explicit single-page Gemini OCR requested.",
                quotaState = quotaManager.currentSnapshot.state
            )
            OcrEngineSource.BAIDU_UNLIMITED_OCR_2 -> OcrRoutingDecision(
                engine = OcrEngineSource.BAIDU_UNLIMITED_OCR_2,
                reason = "Explicit single-page Baidu OCR requested.",
                quotaState = quotaManager.currentSnapshot.state
            )
            else -> quotaManager.evaluateRoutingDecision(pagesNeeded = 1)
        }

        if (decision.engine == OcrEngineSource.BAIDU_UNLIMITED_OCR_2) {
            val jpegBytes = encodeBitmapForBaiduJpeg(bitmap)
            if (jpegBytes.isNotEmpty()) {
                val requestId = "baidu_p${pageNumber}_${UUID.randomUUID().toString().take(8)}"
                val attempt = executeBaiduWithBoundedRetry(
                    mediaItems = listOf(BaiduOcrMediaItem("image/jpeg", jpegBytes, pageCount = 1)),
                    totalPageCount = 1,
                    requestId = requestId
                )
                when (attempt) {
                    is BaiduAttemptOutcome.Success -> {
                        val raw = attempt.response
                        val unified = UnifiedOcrParser.buildUnifiedPageResult(
                            pageNumber = pageNumber,
                            rawText = raw.contentText,
                            source = OcrEngineSource.BAIDU_UNLIMITED_OCR_2,
                            modelUsed = raw.modelUsed
                        )
                        if (unified.status != OcrProcessingStatus.FAILED) {
                            quotaManager.recordBaiduSuccess(
                                pageCount = 1,
                                pageIdempotencyKeys = listOf(idempotencyKey),
                                requestId = requestId,
                                apiReportedRemainingPages = raw.headerRemainingQuota,
                                apiReportedMonthlyLimit = raw.headerMonthlyLimit
                            )
                            if (unified.status == OcrProcessingStatus.COMPLETED_LOW_QUALITY &&
                                allowQualityAutoFallbackToGemini &&
                                forceEngine != OcrEngineSource.BAIDU_UNLIMITED_OCR_2
                            ) {
                                Log.i(OCR_MGR_TAG, "Baidu returned low-quality OCR for $fileName p.$pageNumber (${unified.qualityWarnings.joinToString()}); trying single-page Gemini quality rescue.")
                                val rescued = runCatching {
                                    runGeminiSinglePage(
                                        bitmap = bitmap,
                                        idempotencyKey = idempotencyKey,
                                        fileName = fileName,
                                        pageNumber = pageNumber,
                                        language = language,
                                        selectedGeminiModel = selectedGeminiModel,
                                        isEscalationPass = isEscalationPass,
                                        auditContext = auditContext
                                    )
                                }.getOrNull()
                                if (rescued != null && rescued.confidenceScore > unified.confidenceScore) {
                                    return rescued
                                }
                            }
                            return unified
                        }
                    }

                    is BaiduAttemptOutcome.QuotaExhausted -> {
                        // Confirmed quota depletion -> automatically switch to Gemini!
                        Log.i(OCR_MGR_TAG, "Baidu quota exhausted on $fileName p.$pageNumber -> automatic Gemini OCR fallback.")
                    }

                    is BaiduAttemptOutcome.AuthOrConfigError -> {
                        // Separate service-failure policy: do not mark quota exhausted, fall back to Gemini so student isn't blocked.
                        Log.w(OCR_MGR_TAG, "Baidu auth/config error on $fileName p.$pageNumber -> falling back to Gemini (quota state preserved).")
                    }

                    is BaiduAttemptOutcome.PayloadError -> {
                        Log.w(OCR_MGR_TAG, "Baidu rejected image payload on $fileName p.$pageNumber -> falling back to Gemini.")
                    }

                    is BaiduAttemptOutcome.TransientFailure -> {
                        // CRITICAL: Do NOT call Gemini on transient Baidu network/rate-limit error!
                        throw attempt.error
                    }
                }
            }
        }

        return runGeminiSinglePage(
            bitmap = bitmap,
            idempotencyKey = idempotencyKey,
            fileName = fileName,
            pageNumber = pageNumber,
            language = language,
            selectedGeminiModel = selectedGeminiModel,
            isEscalationPass = isEscalationPass,
            auditContext = auditContext
        )
    }

    /**
     * Unified multi-page PDF document OCR entry point.
     *
     * - Skips [alreadyCompletedPages] so completed pages are NEVER reprocessed.
     * - Uses Baidu Unlimited-OCR 2 multi-page PDF support (no unnecessary single-page splitting).
     * - On mid-document quota exhaustion, preserves all completed Baidu pages via [onPageCompleted]
     *   and seamlessly completes the remaining pages on Gemini Vision OCR in exact page order.
     */
    suspend fun ocrDocumentPages(
        pdfFile: File,
        totalPdfPages: Int,
        documentId: String,
        documentFingerprint: String,
        fileName: String,
        pendingPageNumbers: List<Int>,
        alreadyCompletedPages: Set<Int> = emptySet(),
        language: AppLanguage,
        selectedGeminiModel: GeminiModelOption,
        pageBitmapProvider: suspend (pageNumber: Int) -> Bitmap?,
        onPageCompleted: suspend (UnifiedOcrPageResult) -> Unit = {},
        allowSinglePageQualityFallbackToGemini: Boolean = true
    ): DocumentOcrBatchOutcome {
        val orderedPending = pendingPageNumbers
            .filter { it in 1..totalPdfPages.coerceAtLeast(1) && it !in alreadyCompletedPages }
            .distinct()
            .sorted()

        if (orderedPending.isEmpty()) {
            return DocumentOcrBatchOutcome(
                resultsByPage = emptyMap(),
                failedPageNumbers = emptySet(),
                baiduCompletedPages = 0,
                geminiFallbackPages = 0,
                switchedToGeminiMidDocument = false
            )
        }

        val completedResults = linkedMapOf<Int, UnifiedOcrPageResult>()
        val failedPages = linkedSetOf<Int>()
        var baiduPagesDone = 0
        var geminiPagesDone = 0
        var switchedMidDoc = false
        var lastError: Throwable? = null

        val remainingQueue = ArrayDeque(orderedPending)

        // Phase 0: On-Device Unlimited-OCR 2 (Zero API, 1-page-at-a-time sequential with thermal/RAM safety!)
        val localEngine = localGpuDelegate
        val localOnly = localEngine?.isLocalOnlyMode == true
        if (localEngine != null && localEngine.isModelReady()) {
            var consecutiveLocalErrors = 0
            try {
                while (remainingQueue.isNotEmpty() && consecutiveLocalErrors < 2) {
                    currentCoroutineContext().ensureActive()
                    localEngine.awaitSessionResumedOrCancel()

                    val safety = localEngine.checkPrePageSafety()
                    if (safety != null && !safety.allowedToProceed) {
                        lastError = LocalOcrSafetyException(
                            stopReason = safety.stopReason ?: LocalOcrSafetyException.StopReason.LOW_MEMORY,
                            message = safety.humanMessageEn
                        )
                        Log.w(OCR_MGR_TAG, "Stopping local OCR safely before page ${remainingQueue.first()}: ${safety.humanMessageEn}")
                        break
                    }

                    val pageNum = remainingQueue.first()
                    val bmp = pageBitmapProvider(pageNum)
                    if (bmp == null) {
                        remainingQueue.removeFirst()
                        failedPages += pageNum
                        continue
                    }
                    try {
                        val rawLocalText = localEngine.ocrPageBitmap(
                            bitmap = bmp,
                            pageNumber = pageNum,
                            language = language
                        )
                        val accelTag = localEngine.activeAcceleratorLabel.ifBlank { "On-Device" }
                        val unified = UnifiedOcrParser.buildUnifiedPageResult(
                            pageNumber = pageNum,
                            rawText = rawLocalText,
                            source = OcrEngineSource.BAIDU_LOCAL_GPU_OCR,
                            modelUsed = "Unlimited-OCR-2 ($accelTag)"
                        )
                        if (unified.status != OcrProcessingStatus.FAILED) {
                            remainingQueue.removeFirst()
                            completedResults[pageNum] = unified
                            baiduPagesDone++
                            consecutiveLocalErrors = 0
                            onPageCompleted(unified)
                        } else {
                            consecutiveLocalErrors++
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (safetyEx: LocalOcrSafetyException) {
                        // Safety stop (OOM / thermal / pause-cancel / incompatible): DO NOT hammer retries!
                        lastError = safetyEx
                        Log.w(OCR_MGR_TAG, "Local OCR safety stop on $fileName p.$pageNum: ${safetyEx.message}")
                        break
                    } catch (t: Throwable) {
                        lastError = t
                        consecutiveLocalErrors++
                        Log.w(OCR_MGR_TAG, "On-device OCR failed on $fileName p.$pageNum (${t.message})")
                    } finally {
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                }
            } finally {
                // Always release weights on Battery Saver / Balanced after document batch completes
                localEngine.onBatchCompleted()
            }
            if (remainingQueue.isEmpty() || localOnly || lastError is LocalOcrSafetyException) {
                failedPages.addAll(remainingQueue)
                return DocumentOcrBatchOutcome(
                    resultsByPage = completedResults.toSortedMap(),
                    failedPageNumbers = failedPages.toSet(),
                    baiduCompletedPages = baiduPagesDone,
                    geminiFallbackPages = 0,
                    switchedToGeminiMidDocument = false,
                    lastError = lastError
                )
            }
        } else if (localOnly) {
            return DocumentOcrBatchOutcome(
                resultsByPage = emptyMap(),
                failedPageNumbers = orderedPending.toSet(),
                baiduCompletedPages = 0,
                geminiFallbackPages = 0,
                switchedToGeminiMidDocument = false,
                lastError = LocalOcrSafetyException(
                    stopReason = LocalOcrSafetyException.StopReason.LOCAL_ONLY_CLOUD_BLOCKED,
                    message = "Local-Only OCR mode is enabled, and on-device Unlimited-OCR-2 is not ready/compatible right now. Cloud fallback is blocked."
                )
            )
        }

        // Phase 1: Primary Baidu Unlimited-OCR 2 multi-page batch processing
        while (remainingQueue.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val routing = quotaManager.evaluateRoutingDecision(pagesNeeded = remainingQueue.size)
            if (routing.engine != OcrEngineSource.BAIDU_UNLIMITED_OCR_2) {
                if (baiduPagesDone > 0) switchedMidDoc = true
                break
            }

            // Determine chunk size respecting official 500-page limit, mobile Base64 RAM budget, and remaining quota
            val maxBatch = listOfNotNull(
                BaiduUnlimitedOcrConfig.MAX_PAGES_PER_REQUEST,
                maxPagesPerBaiduPdfChunk.coerceAtLeast(1),
                routing.recommendedMaxPagesForBaidu
            ).minOrNull()?.coerceAtLeast(1) ?: 1

            val batchPages = mutableListOf<Int>()
            repeat(minOf(maxBatch, remainingQueue.size)) {
                batchPages += remainingQueue.first()
                remainingQueue.removeFirst()
            }

            val chunkPdfBytes = pdfChunkSlicer.buildPdfBytesForPages(
                pdfFile = pdfFile,
                pageNumbers = batchPages,
                totalPdfPages = totalPdfPages
            )

            // If chunk PDF exceeds safe Base64 limit and has > 1 page, split chunk in half and re-queue cleanly
            if (chunkPdfBytes != null &&
                chunkPdfBytes.size.toLong() > maxRawPdfChunkBytes.coerceAtMost(BaiduUnlimitedOcrConfig.MAX_PDF_BASE64_RAW_BYTES) &&
                batchPages.size > 1
            ) {
                val mid = batchPages.size / 2
                // Push second half then first half back to front of queue preserving order
                for (p in batchPages.subList(mid, batchPages.size).asReversed()) remainingQueue.addFirst(p)
                for (p in batchPages.subList(0, mid).asReversed()) remainingQueue.addFirst(p)
                continue
            }

            if (chunkPdfBytes == null || chunkPdfBytes.isEmpty()) {
                // Could not build sub-PDF (e.g., non-PDF or corrupted container) -> put pages back for single-page fallback
                for (p in batchPages.asReversed()) remainingQueue.addFirst(p)
                break
            }

            val requestId = "baidu_doc_${documentId.take(10)}_p${batchPages.first()}_${batchPages.last()}_${UUID.randomUUID().toString().take(6)}"
            val attempt = executeBaiduWithBoundedRetry(
                mediaItems = listOf(
                    BaiduOcrMediaItem(
                        mimeType = "application/pdf",
                        rawBytes = chunkPdfBytes,
                        pageCount = batchPages.size
                    )
                ),
                totalPageCount = batchPages.size,
                requestId = requestId
            )

            when (attempt) {
                is BaiduAttemptOutcome.Success -> {
                    val raw = attempt.response
                    val perPageTexts = UnifiedOcrParser.splitBaiduMultiPageContent(
                        rawOutput = raw.contentText,
                        requestedPageNumbers = batchPages
                    )
                    if (perPageTexts.isEmpty()) {
                        // Model omitted <PAGE> delimiters on a multi-page batch: if batch > 1, re-queue in smaller slices
                        if (batchPages.size > 1) {
                            val mid = batchPages.size / 2
                            for (p in batchPages.subList(mid, batchPages.size).asReversed()) remainingQueue.addFirst(p)
                            for (p in batchPages.subList(0, mid).asReversed()) remainingQueue.addFirst(p)
                            continue
                        } else {
                            failedPages += batchPages.first()
                            continue
                        }
                    }

                    val successfulKeys = mutableListOf<String>()
                    val missingInBatch = mutableListOf<Int>()

                    for (pageNum in batchPages) {
                        val pageText = perPageTexts[pageNum]
                        if (pageText.isNullOrBlank()) {
                            missingInBatch += pageNum
                            continue
                        }
                        var unified = UnifiedOcrParser.buildUnifiedPageResult(
                            pageNumber = pageNum,
                            rawText = pageText,
                            source = OcrEngineSource.BAIDU_UNLIMITED_OCR_2,
                            modelUsed = raw.modelUsed
                        )
                        if (unified.status == OcrProcessingStatus.COMPLETED_LOW_QUALITY &&
                            allowSinglePageQualityFallbackToGemini
                        ) {
                            val bmp = pageBitmapProvider(pageNum)
                            if (bmp != null) {
                                try {
                                    val rescued = runCatching {
                                        runGeminiSinglePage(
                                            bitmap = bmp,
                                            idempotencyKey = "$documentFingerprint::p$pageNum",
                                            fileName = fileName,
                                            pageNumber = pageNum,
                                            language = language,
                                            selectedGeminiModel = selectedGeminiModel,
                                            isEscalationPass = false,
                                            auditContext = AiCallAuditContext(
                                                documentId = documentId,
                                                documentFingerprint = documentFingerprint,
                                                stage = "VISION_OCR_QUALITY_RESCUE",
                                                pageNumbersCsv = pageNum.toString()
                                            )
                                        )
                                    }.getOrNull()
                                    if (rescued != null && rescued.confidenceScore > unified.confidenceScore) {
                                        unified = rescued
                                        geminiPagesDone++
                                    }
                                } finally {
                                    if (!bmp.isRecycled) bmp.recycle()
                                }
                            }
                        }

                        if (unified.source == OcrEngineSource.BAIDU_UNLIMITED_OCR_2) {
                            successfulKeys += "$documentFingerprint::p$pageNum"
                            baiduPagesDone++
                        }
                        completedResults[pageNum] = unified
                        onPageCompleted(unified)
                    }

                    if (successfulKeys.isNotEmpty()) {
                        quotaManager.recordBaiduSuccess(
                            pageCount = successfulKeys.size,
                            pageIdempotencyKeys = successfulKeys,
                            requestId = requestId,
                            apiReportedRemainingPages = raw.headerRemainingQuota,
                            apiReportedMonthlyLimit = raw.headerMonthlyLimit
                        )
                    }

                    // Any individual pages missing from Baidu output go back to remaining queue
                    if (missingInBatch.isNotEmpty()) {
                        for (p in missingInBatch.asReversed()) remainingQueue.addFirst(p)
                    }
                }

                is BaiduAttemptOutcome.QuotaExhausted -> {
                    // Preserve all already-completed Baidu pages and hand ONLY remaining pages to Gemini!
                    lastError = attempt.error
                    for (p in batchPages.asReversed()) remainingQueue.addFirst(p)
                    if (baiduPagesDone > 0) switchedMidDoc = true
                    break
                }

                is BaiduAttemptOutcome.AuthOrConfigError -> {
                    // Separate service-failure policy: flag auth error, fall back to Gemini without marking quota exhausted
                    lastError = attempt.error
                    for (p in batchPages.asReversed()) remainingQueue.addFirst(p)
                    if (baiduPagesDone > 0) switchedMidDoc = true
                    break
                }

                is BaiduAttemptOutcome.PayloadError -> {
                    lastError = attempt.error
                    if (batchPages.size > 1) {
                        val mid = batchPages.size / 2
                        for (p in batchPages.subList(mid, batchPages.size).asReversed()) remainingQueue.addFirst(p)
                        for (p in batchPages.subList(0, mid).asReversed()) remainingQueue.addFirst(p)
                        continue
                    } else {
                        // Single-page PDF rejected by Baidu payload validator -> fall back to Gemini image OCR for this page
                        for (p in batchPages.asReversed()) remainingQueue.addFirst(p)
                        break
                    }
                }

                is BaiduAttemptOutcome.TransientFailure -> {
                    // CRITICAL REQUIREMENT: Do NOT call Gemini due to a temporary Baidu network/rate-limit error!
                    lastError = attempt.error
                    failedPages.addAll(batchPages)
                    failedPages.addAll(remainingQueue)
                    return DocumentOcrBatchOutcome(
                        resultsByPage = completedResults.toSortedMap(),
                        failedPageNumbers = failedPages,
                        baiduCompletedPages = baiduPagesDone,
                        geminiFallbackPages = geminiPagesDone,
                        switchedToGeminiMidDocument = switchedMidDoc,
                        lastError = lastError
                    )
                }
            }
        }

        // Phase 2: Automatic Gemini Vision Fallback for remaining uncompleted pages ONLY
        while (remainingQueue.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val pageNum = remainingQueue.removeFirst()
            if (pageNum in completedResults || pageNum in alreadyCompletedPages) continue
            val bitmap = pageBitmapProvider(pageNum)
            if (bitmap == null) {
                failedPages += pageNum
                continue
            }
            try {
                val result = runGeminiSinglePage(
                    bitmap = bitmap,
                    idempotencyKey = "$documentFingerprint::p$pageNum",
                    fileName = fileName,
                    pageNumber = pageNum,
                    language = language,
                    selectedGeminiModel = selectedGeminiModel,
                    isEscalationPass = false,
                    auditContext = AiCallAuditContext(
                        documentId = documentId,
                        documentFingerprint = documentFingerprint,
                        stage = "VISION_OCR_GEMINI_FALLBACK",
                        pageNumbersCsv = pageNum.toString()
                    )
                )
                completedResults[pageNum] = result
                geminiPagesDone++
                onPageCompleted(result)
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    lastError = e
                    failedPages += pageNum
                } else {
                    throw e
                }
            } catch (e: Exception) {
                lastError = e
                failedPages += pageNum
                Log.w(OCR_MGR_TAG, "Gemini fallback OCR failed for $fileName p.$pageNum", e)
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }

        return DocumentOcrBatchOutcome(
            resultsByPage = completedResults.toSortedMap(),
            failedPageNumbers = failedPages,
            baiduCompletedPages = baiduPagesDone,
            geminiFallbackPages = geminiPagesDone,
            switchedToGeminiMidDocument = switchedMidDoc,
            lastError = lastError
        )
    }

    private suspend fun runGeminiSinglePage(
        bitmap: Bitmap,
        idempotencyKey: String,
        fileName: String,
        pageNumber: Int,
        language: AppLanguage,
        selectedGeminiModel: GeminiModelOption,
        isEscalationPass: Boolean,
        auditContext: AiCallAuditContext?
    ): UnifiedOcrPageResult {
        val (text, hasDiagram) = geminiDelegate.ocrPageWithGemini(
            bitmap = bitmap,
            fileName = fileName,
            pageNumber = pageNumber,
            language = language,
            selectedModel = selectedGeminiModel,
            isEscalationPass = isEscalationPass,
            auditContext = auditContext
        )
        val modelId = GeminiThinkingConfigResolver.routeOcrModel(selectedGeminiModel, isEscalationPass).modelId
        val unified = UnifiedOcrParser.buildUnifiedPageResult(
            pageNumber = pageNumber,
            rawText = text,
            source = OcrEngineSource.GEMINI_VISION,
            modelUsed = modelId,
            hasDiagramHint = hasDiagram
        )
        if (unified.status == OcrProcessingStatus.FAILED) {
            throw IllegalStateException("Gemini fallback OCR returned empty text for $fileName p.$pageNumber.")
        }
        quotaManager.recordGeminiFallbackSuccess(
            pageCount = 1,
            pageIdempotencyKeys = listOf(idempotencyKey)
        )
        return unified
    }

    private sealed interface BaiduAttemptOutcome {
        data class Success(val response: com.example.data.ai.BaiduOcrRawResponse) : BaiduAttemptOutcome
        data class QuotaExhausted(val error: BaiduOcrException) : BaiduAttemptOutcome
        data class AuthOrConfigError(val error: BaiduOcrException) : BaiduAttemptOutcome
        data class PayloadError(val error: BaiduOcrException) : BaiduAttemptOutcome
        data class TransientFailure(val error: BaiduOcrException) : BaiduAttemptOutcome
    }

    private suspend fun executeBaiduWithBoundedRetry(
        mediaItems: List<BaiduOcrMediaItem>,
        totalPageCount: Int,
        requestId: String
    ): BaiduAttemptOutcome {
        var attempt = 0
        var lastTransient: BaiduOcrException? = null
        while (attempt <= maxTransientRetries) {
            currentCoroutineContext().ensureActive()
            try {
                val res = baiduTransport.execute(
                    mediaItems = mediaItems,
                    totalPageCount = totalPageCount,
                    requestId = requestId
                )
                return BaiduAttemptOutcome.Success(res)
            } catch (e: CancellationException) {
                throw e
            } catch (e: BaiduOcrException) {
                when (e.kind) {
                    BaiduOcrErrorKind.QUOTA_EXHAUSTED -> {
                        quotaManager.markQuotaExhausted(
                            errorCode = e.providerErrorCode,
                            errorMessage = e.message.orEmpty()
                        )
                        return BaiduAttemptOutcome.QuotaExhausted(e)
                    }

                    BaiduOcrErrorKind.AUTH_OR_CONFIG_ERROR -> {
                        quotaManager.recordAuthOrConfigError(
                            errorCode = e.providerErrorCode,
                            errorMessage = e.message.orEmpty()
                        )
                        return BaiduAttemptOutcome.AuthOrConfigError(e)
                    }

                    BaiduOcrErrorKind.PAYLOAD_OR_FORMAT_ERROR -> {
                        return BaiduAttemptOutcome.PayloadError(e)
                    }

                    BaiduOcrErrorKind.RATE_LIMITED -> {
                        quotaManager.recordRateLimited(
                            errorCode = e.providerErrorCode,
                            errorMessage = e.message.orEmpty()
                        )
                        lastTransient = e
                        if (attempt < maxTransientRetries) {
                            val backoff = e.retryAfterMs ?: (baseRetryDelayMs * (1L shl attempt))
                            delay(backoff.coerceIn(50L, 12_000L))
                        }
                    }

                    BaiduOcrErrorKind.TRANSIENT_SERVER_OR_NETWORK -> {
                        quotaManager.recordTransientError(
                            errorCode = e.providerErrorCode,
                            errorMessage = e.message.orEmpty(),
                            uncertainRequestId = if (e.uncertainOutcome) requestId else ""
                        )
                        lastTransient = e
                        if (attempt < maxTransientRetries) {
                            val backoff = e.retryAfterMs ?: (baseRetryDelayMs * (1L shl attempt))
                            delay(backoff.coerceIn(50L, 12_000L))
                        }
                    }
                }
            }
            attempt++
        }
        return BaiduAttemptOutcome.TransientFailure(
            lastTransient ?: BaiduOcrException(
                kind = BaiduOcrErrorKind.TRANSIENT_SERVER_OR_NETWORK,
                httpStatus = 0,
                providerErrorCode = "TRANSIENT_RETRY_EXHAUSTED",
                message = "Baidu Unlimited-OCR 2 failed after bounded transient retries."
            )
        )
    }

    private fun encodeBitmapForBaiduJpeg(bitmap: Bitmap): ByteArray {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return ByteArray(0)
        val maxSide = BaiduUnlimitedOcrConfig.MAX_IMAGE_LONGEST_SIDE_PX.coerceAtMost(2048)
        val working = if (bitmap.width > maxSide || bitmap.height > maxSide) {
            val scale = maxSide.toFloat() / maxOf(bitmap.width, bitmap.height).toFloat()
            runCatching {
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            }.getOrNull() ?: bitmap
        } else bitmap
        return try {
            ByteArrayOutputStream().use { out ->
                working.compress(Bitmap.CompressFormat.JPEG, 82, out)
                out.toByteArray()
            }
        } finally {
            if (working !== bitmap && !working.isRecycled) working.recycle()
        }
    }

    companion object {
        fun fromStudyAiService(
            quotaManager: BaiduQuotaManager,
            baiduTransport: BaiduOcrTransport,
            aiService: StudyAiService,
            localGpuDelegate: LocalOnDeviceOcrDelegate? = null
        ): ScholarOcrManager = ScholarOcrManager(
            quotaManager = quotaManager,
            baiduTransport = baiduTransport,
            geminiDelegate = GeminiOcrFallbackDelegate { bitmap, fileName, pageNumber, language, selectedModel, isEscalation, auditCtx ->
                aiService.ocrAndAnalyzePage(
                    bitmap = bitmap,
                    fileName = fileName,
                    pageNumber = pageNumber,
                    language = language,
                    selectedModel = selectedModel,
                    timeoutMs = if (isEscalation) 50_000L else 45_000L,
                    adaptiveWidthPx = if (isEscalation) 1440 else 1280,
                    isEscalationPass = isEscalation,
                    auditContext = auditCtx ?: AiCallAuditContext(
                        stage = if (isEscalation) "OCR_ESCALATION" else "VISION_OCR",
                        pageNumbersCsv = pageNumber.toString()
                    )
                )
            },
            localGpuDelegate = localGpuDelegate
        )
    }
}
