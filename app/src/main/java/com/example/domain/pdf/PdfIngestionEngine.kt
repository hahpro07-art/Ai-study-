package com.example.domain.pdf

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import com.example.core.AppLanguage
import com.example.core.StudyErrorFormatter
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.StudyAiService
import com.example.data.local.DocumentIntelligenceDao
import com.example.data.local.MaterialExtractionReportEntity
import com.example.data.local.OcrResultCacheEntity
import com.example.data.local.PageProcessingCheckpointEntity
import com.example.data.local.PageProcessingStage
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.PdfStorageManager
import com.example.data.local.ProcessingPipelineVersion
import com.example.data.local.StudyLocalDao
import com.example.domain.ai.AiCallAuditContext
import com.example.domain.ai.ContentHashUtil
import com.example.domain.ai.GeminiThinkingConfigResolver
import com.example.domain.ai.IncrementalPageDiffer
import com.example.domain.ai.TokenEstimator
import com.example.domain.intelligence.DocumentProcessingCoordinator
import com.example.domain.intelligence.DocumentStructureExtractor
import com.example.domain.rag.RagRetriever
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

private const val INGEST_TAG = "PdfIngestionEngine"

enum class IngestionStage {
    COPYING, VALIDATING, EXTRACTING, VISION_OCR, CHUNKING, COMPLETE
}

data class IngestionProgress(
    val currentFileIndex: Int,
    val totalFiles: Int,
    val currentFileName: String,
    val stage: IngestionStage,
    val fraction: Float,
    val failedFiles: List<Pair<String, String>> = emptyList()
)

data class IngestionOcrAuditReport(
    val totalPdfPages: Int = 0,
    val nativeExtractedPages: Int = 0,
    val localGpuOcrPages: Int = 0,
    val baiduOcrPages: Int = 0,
    val geminiOcrPages: Int = 0,
    val cacheHitOcrPages: Int = 0,
    val skippedNativeSufficientPages: Int = 0,
    val visualAnalysisNeededPages: Int = 0,
    val extractionFailurePages: Int = 0,
    val perPageDecisions: List<PageExtractionQualityReport> = emptyList()
) {
    fun formatConciseSummary(isArabic: Boolean): String {
        if (totalPdfPages <= 0) return ""
        return if (isArabic) {
            buildString {
                append("ملخص استخراج PDF ($totalPdfPages صفحة): ")
                append("نص أصلي $nativeExtractedPages • ")
                append("تم تجاوز OCR $skippedNativeSufficientPages • ")
                if (localGpuOcrPages > 0) append("GPU محلي $localGpuOcrPages • ")
                append("Baidu OCR $baiduOcrPages • ")
                append("Gemini OCR $geminiOcrPages")
                if (cacheHitOcrPages > 0) append(" • كاش $cacheHitOcrPages")
                if (visualAnalysisNeededPages > 0) append(" • تحليل بصري $visualAnalysisNeededPages")
                if (extractionFailurePages > 0) append(" • فشل $extractionFailurePages")
            }
        } else {
            buildString {
                append("PDF Extraction Audit ($totalPdfPages pages): ")
                append("Native $nativeExtractedPages • ")
                append("OCR Skipped $skippedNativeSufficientPages • ")
                if (localGpuOcrPages > 0) append("Local GPU OCR $localGpuOcrPages • ")
                append("Baidu OCR $baiduOcrPages • ")
                append("Gemini OCR $geminiOcrPages")
                if (cacheHitOcrPages > 0) append(" • Cached $cacheHitOcrPages")
                if (visualAnalysisNeededPages > 0) append(" • Visual Analysis $visualAnalysisNeededPages")
                if (extractionFailurePages > 0) append(" • Failed $extractionFailurePages")
            }
        }
    }
}

data class IngestionSummary(
    val succeededCount: Int,
    val totalPagesAdded: Int,
    val failedFiles: List<Pair<String, String>>,
    val ocrFailure: Throwable? = null,
    val auditReport: IngestionOcrAuditReport = IngestionOcrAuditReport()
)

class PdfIngestionEngine(
    private val storageManager: PdfStorageManager,
    private val localDao: StudyLocalDao,
    private val pageRenderer: PdfPageRenderer,
    private val textExtractor: NativePdfTextExtractor,
    private val aiService: StudyAiService,
    private val docIntelligenceDao: DocumentIntelligenceDao? = null,
    val ocrManager: com.example.domain.ocr.ScholarOcrManager =
        com.example.domain.ocr.ScholarOcrManager.fromStudyAiService(
            quotaManager = com.example.domain.ocr.BaiduQuotaManager(
                persistence = com.example.domain.ocr.InMemoryOcrQuotaPersistence(),
                configuredMonthlyLimitProvider = {
                    com.example.data.ai.BaiduUnlimitedOcrConfig().configuredMonthlyQuotaPages
                },
                isBaiduConfiguredProvider = {
                    com.example.data.ai.BaiduUnlimitedOcrConfig().isConfigured
                }
            ),
            baiduTransport = com.example.data.ai.BaiduUnlimitedOcrClient(),
            aiService = aiService
        )
) {
    private val inFlightUriKeys = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /**
     * Incrementally ingests one or multiple study files into a subject without losing
     * previously analyzed files or artifacts. Supports replacing an existing file ID
     * and reuses already-extracted Room pages/chunks if the exact same file is uploaded again.
     */
    suspend fun ingestPdfs(
        subjectId: String,
        uris: List<Uri>,
        isOnline: Boolean,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH,
        replaceFileId: String? = null,
        onProgress: (IngestionProgress) -> Unit
    ): IngestionSummary {
        val uniqueUris = uris.distinctBy { it.toString() }
        val existingFiles = localDao.getPdfFiles(subjectId).toMutableList()
        var nextOrder = (existingFiles.maxOfOrNull { it.sortOrder } ?: -1) + 1
        val failed = mutableListOf<Pair<String, String>>()
        var succeeded = 0
        var totalPagesAdded = 0
        var lastAutoOcrError: Throwable? = null
        var anyAutoOcrSucceeded = false
        var auditTotalPdfPages = 0
        var auditNativeExtractedPages = 0
        var auditLocalGpuOcrPages = 0
        var auditBaiduOcrPages = 0
        var auditGeminiOcrPages = 0
        var auditCacheHitOcrPages = 0
        var auditSkippedNativeSufficientPages = 0
        var auditVisualAnalysisNeededPages = 0
        var auditExtractionFailurePages = 0
        val auditPerPageDecisions = mutableListOf<PageExtractionQualityReport>()
        val canRunOcrNow = isOnline || ocrManager.isLocalGpuOcrReady()

        uniqueUris.forEachIndexed { index, uri ->
            currentCoroutineContext().ensureActive()
            val uriLockKey = "$subjectId|${uri}|${replaceFileId.orEmpty()}"
            if (!inFlightUriKeys.add(uriLockKey)) {
                Log.i(INGEST_TAG, "Skipping duplicate in-flight ingestion for $uri")
                return@forEachIndexed
            }
            val baseFraction = index.toFloat() / uniqueUris.size.coerceAtLeast(1)
            val stepSize = 1f / uniqueUris.size.coerceAtLeast(1)
            var displayName = "PDF #${index + 1}"

            try {
                onProgress(
                    IngestionProgress(
                        currentFileIndex = index + 1,
                        totalFiles = uniqueUris.size,
                        currentFileName = displayName,
                        stage = IngestionStage.COPYING,
                        fraction = (baseFraction + stepSize * 0.1f).coerceIn(0f, 0.99f),
                        failedFiles = failed.toList()
                    )
                )

                val copied = storageManager.copyPdfFromUri(uri, existingFileId = replaceFileId)
                displayName = copied.displayName
                val fileHash = ContentHashUtil.sha256File(copied.localFile)

                // Fast deduplication by SHA-256 contentHash (with legacy displayName+size fallback)
                if (replaceFileId == null) {
                    val alreadyIngested = existingFiles.firstOrNull {
                        it.status == "READY" &&
                            File(it.localPath).exists() &&
                            (
                                (fileHash.isNotBlank() && it.contentHash == fileHash) ||
                                    (it.contentHash.isBlank() &&
                                        it.displayName.equals(displayName, ignoreCase = true) &&
                                        it.fileSizeBytes == copied.sizeBytes)
                                )
                    }
                    if (alreadyIngested != null) {
                        val existingChunks = localDao.getChunksForFile(alreadyIngested.id)
                        if (existingChunks.isNotEmpty()) {
                            if (alreadyIngested.contentHash.isBlank() && fileHash.isNotBlank()) {
                                localDao.upsertPdfFile(alreadyIngested.copy(contentHash = fileHash))
                            }
                            storageManager.deleteLocalPdf(copied.localFile.absolutePath)
                            succeeded++
                            totalPagesAdded += alreadyIngested.pageCount
                            return@forEachIndexed
                        }
                    }
                }

                onProgress(
                    IngestionProgress(
                        currentFileIndex = index + 1,
                        totalFiles = uniqueUris.size,
                        currentFileName = displayName,
                        stage = IngestionStage.VALIDATING,
                        fraction = (baseFraction + stepSize * 0.25f).coerceIn(0f, 0.99f),
                        failedFiles = failed.toList()
                    )
                )

                if (copied.format != DocumentFormat.PDF) {
                    onProgress(
                        IngestionProgress(
                            currentFileIndex = index + 1,
                            totalFiles = uniqueUris.size,
                            currentFileName = displayName,
                            stage = IngestionStage.EXTRACTING,
                            fraction = (baseFraction + stepSize * 0.48f).coerceIn(0f, 0.99f),
                            failedFiles = failed.toList()
                        )
                    )
                    val extractedPages = mutableListOf<ExtractedDocumentPage>()
                    var anyOcr = false
                    when (copied.format) {
                        DocumentFormat.DOCX -> extractedPages.addAll(MultiFormatDocumentExtractor.extractDocxPages(copied.localFile))
                        DocumentFormat.PPTX -> extractedPages.addAll(MultiFormatDocumentExtractor.extractPptxSlides(copied.localFile))
                        DocumentFormat.EPUB -> extractedPages.addAll(MultiFormatDocumentExtractor.extractEpubPages(copied.localFile))
                        DocumentFormat.TXT -> extractedPages.addAll(MultiFormatDocumentExtractor.extractTxtPages(copied.localFile))
                        DocumentFormat.IMAGE -> {
                            var imgText = ""
                            var hasDiag = true
                            if (canRunOcrNow) {
                                onProgress(
                                    IngestionProgress(
                                        currentFileIndex = index + 1,
                                        totalFiles = uniqueUris.size,
                                        currentFileName = displayName,
                                        stage = IngestionStage.VISION_OCR,
                                        fraction = (baseFraction + stepSize * 0.68f).coerceIn(0f, 0.99f),
                                        failedFiles = failed.toList()
                                    )
                                )
                                val bmp = MultiFormatDocumentExtractor.decodeSampledImageBitmap(copied.localFile, 1280)
                                if (bmp != null) {
                                    try {
                                        val unifiedImg = ocrManager.ocrSinglePage(
                                            bitmap = bmp,
                                            documentId = copied.fileId,
                                            documentFingerprint = fileHash.ifBlank { copied.fileId },
                                            fileName = displayName,
                                            pageNumber = 1,
                                            language = language,
                                            selectedGeminiModel = selectedModel
                                        )
                                        val ocrText = unifiedImg.extractedText
                                        val diagFound = unifiedImg.hasDiagram
                                        if (ocrText.isNotBlank()) {
                                            imgText = ocrText
                                            anyOcr = true
                                            anyAutoOcrSucceeded = true
                                        }
                                        hasDiag = diagFound || true
                                    } catch (e: CancellationException) {
                                        if (e is TimeoutCancellationException) {
                                            lastAutoOcrError = e
                                            Log.w(INGEST_TAG, "Image OCR timed out for $displayName", e)
                                        } else {
                                            throw e
                                        }
                                    } catch (e: Exception) {
                                        lastAutoOcrError = e
                                        Log.w(INGEST_TAG, "Image OCR failed for $displayName", e)
                                    } finally {
                                        bmp.recycle()
                                    }
                                }
                            }
                            extractedPages.add(
                                ExtractedDocumentPage(
                                    pageNumber = 1,
                                    // Keep empty if OCR didn't complete so batch OCR & completeness report track it honestly
                                    text = imgText,
                                    headings = displayName,
                                    hasDiagramOrImage = hasDiag
                                )
                            )
                        }
                        DocumentFormat.PDF -> Unit
                    }

                    val rawExtracted = extractedPages.ifEmpty {
                        listOf(ExtractedDocumentPage(1, "", displayName))
                    }
                    val existingPagesForFile = if (replaceFileId != null) {
                        localDao.getPagesForSubject(subjectId).filter { it.pdfFileId == copied.fileId }
                    } else {
                        emptyList()
                    }
                    val existingByNum = existingPagesForFile.associateBy { it.pageNumber }
                    val newHashes = rawExtracted.associate { p ->
                        p.pageNumber to ContentHashUtil.computePageHash(
                            pageNumber = p.pageNumber,
                            extractedText = p.text,
                            headings = p.headings,
                            hasDiagramOrImage = p.hasDiagramOrImage,
                            extraVisualFingerprint = if (copied.format == DocumentFormat.IMAGE) fileHash else ""
                        )
                    }
                    val diff = IncrementalPageDiffer.diffPages(existingPagesForFile, newHashes)

                    val finalPages = mutableListOf<PdfPageEntity>()
                    val changedPages = mutableListOf<PdfPageEntity>()
                    val changedChunks = mutableListOf<PdfChunkEntity>()

                    for (p in rawExtracted) {
                        val existing = existingByNum[p.pageNumber]
                        if (p.pageNumber !in diff.changedOrNewPageNumbers && existing != null) {
                            val updatedExisting = if (existing.fileName != displayName) existing.copy(fileName = displayName) else existing
                            finalPages.add(updatedExisting)
                        } else {
                            val entity = PdfPageEntity(
                                id = existing?.id ?: 0L,
                                subjectId = subjectId,
                                pdfFileId = copied.fileId,
                                fileName = displayName,
                                pageNumber = p.pageNumber,
                                extractedText = p.text,
                                headings = p.headings,
                                hasDiagramOrImage = p.hasDiagramOrImage,
                                ocrProcessed = anyOcr,
                                pageHash = newHashes[p.pageNumber].orEmpty()
                            )
                            finalPages.add(entity)
                            changedPages.add(entity)
                            changedChunks.addAll(
                                RagRetriever.chunkPageText(
                                    subjectId = subjectId,
                                    pdfFileId = copied.fileId,
                                    fileName = displayName,
                                    pageNumber = entity.pageNumber,
                                    pageText = entity.extractedText
                                )
                            )
                        }
                    }

                    val existingOrder = if (replaceFileId != null) {
                        existingFiles.firstOrNull { it.id == replaceFileId }?.sortOrder ?: nextOrder++
                    } else {
                        nextOrder++
                    }
                    if (replaceFileId != null) {
                        diff.changedOrNewPageNumbers.forEach { localDao.deleteChunksForPage(replaceFileId, it) }
                        diff.removedPageNumbers.forEach { localDao.deleteChunksForPage(replaceFileId, it) }
                        localDao.deletePagesAboveNumber(replaceFileId, rawExtracted.size)
                    }
                    val diagramPages = finalPages.filter { it.hasDiagramOrImage }.map { it.pageNumber }
                    val savedNonPdf = PdfFileEntity(
                        id = copied.fileId,
                        subjectId = subjectId,
                        displayName = displayName,
                        localPath = copied.localFile.absolutePath,
                        pageCount = finalPages.size,
                        fileSizeBytes = copied.sizeBytes,
                        sortOrder = existingOrder,
                        lastReadPage = 1,
                        diagramPageNumbersCsv = diagramPages.joinToString(","),
                        ocrApplied = anyOcr || finalPages.any { it.ocrProcessed },
                        status = "READY",
                        docFormat = copied.format.name,
                        contentHash = fileHash,
                        documentKind = when (copied.format) {
                            DocumentFormat.IMAGE -> "IMAGE"
                            DocumentFormat.EPUB -> "EPUB"
                            DocumentFormat.DOCX, DocumentFormat.PPTX, DocumentFormat.TXT -> "OFFICE"
                            DocumentFormat.PDF -> "PDF"
                        }
                    )
                    localDao.upsertPdfFile(savedNonPdf)
                    existingFiles.removeAll { it.id == savedNonPdf.id }
                    existingFiles.add(savedNonPdf)
                    if (changedPages.isNotEmpty()) localDao.insertPages(changedPages)
                    if (changedChunks.isNotEmpty()) localDao.insertChunks(changedChunks)
                    succeeded++
                    totalPagesAdded += finalPages.size
                    return@forEachIndexed
                }

                when (val validation = pageRenderer.validatePdf(copied.localFile)) {
                    is PdfValidationResult.PasswordProtected -> {
                        storageManager.deleteLocalPdf(copied.localFile.absolutePath)
                        failed.add(displayName to "PASSWORD_PROTECTED")
                        return@forEachIndexed
                    }
                    is PdfValidationResult.Corrupted -> {
                        storageManager.deleteLocalPdf(copied.localFile.absolutePath)
                        failed.add(displayName to "CORRUPTED: ${validation.reason}")
                        return@forEachIndexed
                    }
                    is PdfValidationResult.Valid -> {
                        val pageCount = validation.pageCount

                        onProgress(
                            IngestionProgress(
                                currentFileIndex = index + 1,
                                totalFiles = uniqueUris.size,
                                currentFileName = displayName,
                                stage = IngestionStage.EXTRACTING,
                                fraction = (baseFraction + stepSize * 0.45f).coerceIn(0f, 0.99f),
                                failedFiles = failed.toList()
                            )
                        )

                        val drafts = textExtractor.extractPages(copied.localFile, pageCount)
                        val existingPagesForFile = if (replaceFileId != null) {
                            localDao.getPagesForSubject(subjectId).filter { it.pdfFileId == copied.fileId }
                        } else {
                            emptyList()
                        }
                        val existingByNum = existingPagesForFile.associateBy { it.pageNumber }
                        val draftHashes = drafts.associate { d ->
                            d.pageNumber to ContentHashUtil.computePageHash(
                                pageNumber = d.pageNumber,
                                extractedText = d.text,
                                headings = d.headings,
                                hasDiagramOrImage = d.hasDiagramOrImage,
                                extraVisualFingerprint = if (d.needsVisionOcr) "$fileHash:${d.pageNumber}" else ""
                            )
                        }
                        val diff = IncrementalPageDiffer.diffPages(existingPagesForFile, draftHashes)

                        val changedFinalPages = mutableListOf<PdfPageEntity>()
                        val allFinalPages = mutableListOf<PdfPageEntity>()
                        val changedChunks = mutableListOf<PdfChunkEntity>()
                        val diagramPageNums = mutableListOf<Int>()
                        val engineTagByPage = mutableMapOf<Int, String>()
                        val ocrReasonByPage = mutableMapOf<Int, String>()
                        var anyOcrApplied = false

                        // Strict Native-First: ONLY pages where the authoritative decision engine verified
                        // missing/unreadable/corrupted text (`quality.requiresOcr`) may enter the OCR set.
                        // Native readable pages (even short titles, equations, tables, Arabic, or pages with images)
                        // consume ZERO Baidu quota and ZERO Gemini OCR calls.
                        val authoritativeReports = drafts.associate { d ->
                            val rep = d.qualityReport ?: PageExtractionQualityEvaluator.evaluateNativeExtraction(
                                pageNumber = d.pageNumber,
                                extractedText = d.text,
                                hasVisualGraphics = d.hasDiagramOrImage,
                                extractionMethod = d.extractionMethod
                            )
                            d.pageNumber to rep
                        }
                        auditTotalPdfPages += drafts.size
                        auditPerPageDecisions.addAll(authoritativeReports.values.sortedBy { it.pageNumber })

                        val pagesNeedingOcr = drafts.filter { d ->
                            val rep = authoritativeReports[d.pageNumber]
                            (rep?.requiresOcr == true) && d.pageNumber in diff.changedOrNewPageNumbers
                        }.take(if (canRunOcrNow) 4 else 0)
                        val ocrSet = pagesNeedingOcr.map { it.pageNumber }.toSet()
                        var ocrCircuitBroken = false
                        var consecutiveOcrErrors = 0

                        for (draft in drafts) {
                            currentCoroutineContext().ensureActive()
                            val qualityReport = authoritativeReports[draft.pageNumber]
                            val existingPage = existingByNum[draft.pageNumber]
                            if (draft.pageNumber !in diff.changedOrNewPageNumbers && existingPage != null) {
                                if (existingPage.hasDiagramOrImage) diagramPageNums.add(existingPage.pageNumber)
                                if (existingPage.ocrProcessed) anyOcrApplied = true
                                val existingEval = PageExtractionQualityEvaluator.evaluateStoredPage(existingPage)
                                if (!existingEval.requiresOcr) {
                                    auditNativeExtractedPages++
                                    auditSkippedNativeSufficientPages++
                                    if (existingEval.requiresVisualAnalysis) auditVisualAnalysisNeededPages++
                                }
                                allFinalPages.add(existingPage)
                                continue
                            }

                            var pageText = draft.text
                            var hasDiagram = draft.hasDiagramOrImage
                            var ocrDone = false

                            val recommendedWidth = qualityReport?.recommendedOcrWidthPx ?: 1280
                            var ocrConfidence = 0

                            if (qualityReport == null || !qualityReport.requiresOcr) {
                                auditNativeExtractedPages++
                                auditSkippedNativeSufficientPages++
                                if (qualityReport?.requiresVisualAnalysis == true) {
                                    auditVisualAnalysisNeededPages++
                                }
                                engineTagByPage[draft.pageNumber] = draft.extractionMethod
                            } else if (draft.pageNumber in ocrSet && canRunOcrNow && !ocrCircuitBroken) {
                                ocrReasonByPage[draft.pageNumber] = qualityReport.ocrEligibilityReason
                                Log.i(
                                    INGEST_TAG,
                                    "OCR authorized for $displayName p.${draft.pageNumber}: ${qualityReport.ocrEligibilityReason}"
                                )
                                onProgress(
                                    IngestionProgress(
                                        currentFileIndex = index + 1,
                                        totalFiles = uniqueUris.size,
                                        currentFileName = "$displayName (p.${draft.pageNumber})",
                                        stage = IngestionStage.VISION_OCR,
                                        fraction = (baseFraction + stepSize * 0.68f).coerceIn(0f, 0.99f),
                                        failedFiles = failed.toList()
                                    )
                                )
                                val docFp = fileHash.ifBlank { copied.fileId }
                                // Fast doc-fingerprint cache check BEFORE rendering bitmap
                                val docLevelCached = docIntelligenceDao?.getLatestOcrCacheForPage(docFp, draft.pageNumber)
                                    ?.takeIf { it.extractedText.isNotBlank() }
                                if (docLevelCached != null) {
                                    pageText = PageExtractionQualityEvaluator.mergeNativeAndOcrText(
                                        draft.text,
                                        docLevelCached.extractedText
                                    )
                                    ocrDone = true
                                    ocrConfidence = docLevelCached.ocrConfidence
                                    anyOcrApplied = true
                                    anyAutoOcrSucceeded = true
                                    auditCacheHitOcrPages++
                                    engineTagByPage[draft.pageNumber] = com.example.domain.ocr.OcrEngineSource.CACHE.storageTag
                                    if (docLevelCached.hasDiagram) hasDiagram = true
                                } else {
                                    val effectiveRenderWidth = if (ocrManager.isLocalGpuOcrReady()) {
                                        minOf(recommendedWidth, ocrManager.recommendedLocalRenderWidthPx())
                                    } else recommendedWidth
                                    val bitmap = pageRenderer.renderPageBitmap(
                                        copied.localFile,
                                        draft.pageNumber - 1,
                                        targetWidthPx = effectiveRenderWidth,
                                        useCache = false
                                    )
                                    if (bitmap != null) {
                                        try {
                                            val imgFp = computeBitmapFingerprint(bitmap, draft.pageNumber)
                                            val cacheKey = buildOcrCacheKey(docFp, draft.pageNumber, imgFp, language)
                                            val cachedOcr = docIntelligenceDao?.getOcrCacheByKey(cacheKey)
                                            if (cachedOcr != null && cachedOcr.extractedText.isNotBlank()) {
                                                pageText = PageExtractionQualityEvaluator.mergeNativeAndOcrText(
                                                    draft.text,
                                                    cachedOcr.extractedText
                                                )
                                                ocrDone = true
                                                ocrConfidence = cachedOcr.ocrConfidence
                                                anyOcrApplied = true
                                                anyAutoOcrSucceeded = true
                                                auditCacheHitOcrPages++
                                                engineTagByPage[draft.pageNumber] = com.example.domain.ocr.OcrEngineSource.CACHE.storageTag
                                                if (cachedOcr.hasDiagram) hasDiagram = true
                                            } else {
                                                val unifiedImport = ocrManager.ocrSinglePage(
                                                    bitmap = bitmap,
                                                    documentId = copied.fileId,
                                                    documentFingerprint = docFp,
                                                    fileName = displayName,
                                                    pageNumber = draft.pageNumber,
                                                    language = language,
                                                    selectedGeminiModel = selectedModel,
                                                    isEscalationPass = false,
                                                    auditContext = AiCallAuditContext(
                                                        documentId = copied.fileId,
                                                        documentFingerprint = docFp,
                                                        stage = "VISION_OCR_IMPORT",
                                                        pageNumbersCsv = draft.pageNumber.toString()
                                                    )
                                                )
                                                val ocrText = unifiedImport.extractedText
                                                val diagramFound = unifiedImport.hasDiagram
                                                if (ocrText.isNotBlank()) {
                                                    val verification = PageExtractionQualityEvaluator.evaluateOcrOutput(
                                                        ocrText = ocrText,
                                                        nativeFallbackText = draft.text,
                                                        hadEquationOrTableHint = qualityReport.hasEquationSignals || qualityReport.hasTableSignals
                                                    )
                                                    pageText = PageExtractionQualityEvaluator.mergeNativeAndOcrText(draft.text, ocrText)
                                                    ocrDone = true
                                                    ocrConfidence = minOf(verification.confidenceScore, unifiedImport.confidenceScore)
                                                    anyOcrApplied = true
                                                    anyAutoOcrSucceeded = true
                                                    consecutiveOcrErrors = 0
                                                    engineTagByPage[draft.pageNumber] = unifiedImport.source.storageTag
                                                    when (unifiedImport.source) {
                                                        com.example.domain.ocr.OcrEngineSource.BAIDU_LOCAL_GPU_OCR -> auditLocalGpuOcrPages++
                                                        com.example.domain.ocr.OcrEngineSource.BAIDU_UNLIMITED_OCR_2 -> auditBaiduOcrPages++
                                                        com.example.domain.ocr.OcrEngineSource.GEMINI_VISION -> auditGeminiOcrPages++
                                                        com.example.domain.ocr.OcrEngineSource.CACHE -> auditCacheHitOcrPages++
                                                        else -> Unit
                                                    }
                                                    if (diagramFound) hasDiagram = true
                                                    docIntelligenceDao?.upsertOcrCache(
                                                        OcrResultCacheEntity(
                                                            cacheKey = cacheKey,
                                                            documentFingerprint = docFp,
                                                            pageNumber = draft.pageNumber,
                                                            imageFingerprint = imgFp,
                                                            ocrModel = unifiedImport.modelUsed,
                                                            ocrConfigKey = "${unifiedImport.source.storageTag}:w$recommendedWidth:${language.code}",
                                                            processingVersion = ProcessingPipelineVersion.CURRENT,
                                                            extractedText = ocrText,
                                                            hasDiagram = hasDiagram,
                                                            ocrConfidence = ocrConfidence,
                                                            qualityWarningsJson = DocumentStructureExtractor.encodeStringList(
                                                                (verification.warnings + unifiedImport.qualityWarnings).distinct()
                                                            ),
                                                            updatedAtMillis = System.currentTimeMillis()
                                                        )
                                                    )
                                                } else {
                                                    auditExtractionFailurePages++
                                                }
                                                if (diagramFound) hasDiagram = true
                                            }
                                        } catch (e: TimeoutCancellationException) {
                                            lastAutoOcrError = e
                                            auditExtractionFailurePages++
                                            consecutiveOcrErrors++
                                            if (consecutiveOcrErrors >= 2) ocrCircuitBroken = true
                                            Log.w(INGEST_TAG, "Auto Vision OCR timed out for $displayName p.${draft.pageNumber}", e)
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            lastAutoOcrError = e
                                            auditExtractionFailurePages++
                                            consecutiveOcrErrors++
                                            if (StudyErrorFormatter.isAuthOrAppCheckError(e) || consecutiveOcrErrors >= 2) {
                                                ocrCircuitBroken = true
                                            }
                                            Log.w(INGEST_TAG, "Auto Vision OCR skipped for $displayName p.${draft.pageNumber}", e)
                                        } finally {
                                            bitmap.recycle()
                                        }
                                    } else {
                                        auditExtractionFailurePages++
                                    }
                                }
                            } else {
                                // Eligible for OCR but deferred (offline or beyond initial 4-page import cap)
                                auditExtractionFailurePages++
                                ocrReasonByPage[draft.pageNumber] = qualityReport.ocrEligibilityReason
                            }

                            if (hasDiagram) diagramPageNums.add(draft.pageNumber)

                            val finalPageHash = ContentHashUtil.computePageHash(
                                pageNumber = draft.pageNumber,
                                extractedText = pageText,
                                headings = draft.headings,
                                hasDiagramOrImage = hasDiagram,
                                extraVisualFingerprint = if (!ocrDone && qualityReport?.requiresOcr == true) "$fileHash:${draft.pageNumber}" else ""
                            )

                            val entity = PdfPageEntity(
                                id = existingPage?.id ?: 0L,
                                subjectId = subjectId,
                                pdfFileId = copied.fileId,
                                fileName = displayName,
                                pageNumber = draft.pageNumber,
                                extractedText = pageText,
                                headings = draft.headings,
                                hasDiagramOrImage = hasDiagram,
                                ocrProcessed = ocrDone,
                                pageHash = finalPageHash
                            )
                            changedFinalPages.add(entity)
                            allFinalPages.add(entity)
                        }

                        onProgress(
                            IngestionProgress(
                                currentFileIndex = index + 1,
                                totalFiles = uniqueUris.size,
                                currentFileName = displayName,
                                stage = IngestionStage.CHUNKING,
                                fraction = (baseFraction + stepSize * 0.88f).coerceIn(0f, 0.99f),
                                failedFiles = failed.toList()
                            )
                        )

                        for (page in changedFinalPages) {
                            val chunks = RagRetriever.chunkPageText(
                                subjectId = subjectId,
                                pdfFileId = copied.fileId,
                                fileName = displayName,
                                pageNumber = page.pageNumber,
                                pageText = page.extractedText
                            )
                            changedChunks.addAll(chunks)
                        }

                        val existingOrder = if (replaceFileId != null) {
                            existingFiles.firstOrNull { it.id == replaceFileId }?.sortOrder ?: nextOrder++
                        } else {
                            nextOrder++
                        }

                        if (replaceFileId != null) {
                            diff.changedOrNewPageNumbers.forEach { localDao.deleteChunksForPage(replaceFileId, it) }
                            diff.removedPageNumbers.forEach { localDao.deleteChunksForPage(replaceFileId, it) }
                            localDao.deletePagesAboveNumber(replaceFileId, pageCount)
                        }

                        val savedPdf = PdfFileEntity(
                            id = copied.fileId,
                            subjectId = subjectId,
                            displayName = displayName,
                            localPath = copied.localFile.absolutePath,
                            pageCount = pageCount,
                            fileSizeBytes = copied.sizeBytes,
                            sortOrder = existingOrder,
                            lastReadPage = 1,
                            diagramPageNumbersCsv = diagramPageNums.joinToString(","),
                            ocrApplied = anyOcrApplied,
                            status = "READY",
                            docFormat = DocumentFormat.PDF.name,
                            contentHash = fileHash
                        )
                        localDao.upsertPdfFile(savedPdf)
                        existingFiles.removeAll { it.id == savedPdf.id }
                        existingFiles.add(savedPdf)
                        if (changedFinalPages.isNotEmpty()) {
                            localDao.insertPages(changedFinalPages)
                        }
                        if (changedChunks.isNotEmpty()) {
                            localDao.insertChunks(changedChunks)
                        }
                        // Persist deterministic per-page checkpoints from native extraction / import OCR
                        docIntelligenceDao?.let { intelDao ->
                            val draftsByPage = drafts.associateBy { it.pageNumber }
                            val checkpoints = changedFinalPages.map { p ->
                                val d = draftsByPage[p.pageNumber]
                                val storedEval = PageExtractionQualityEvaluator.evaluateStoredPage(p)
                                val needsOcr = storedEval.requiresOcr
                                val methodTag = engineTagByPage[p.pageNumber]
                                    ?: if (p.ocrProcessed) com.example.domain.ocr.OcrEngineSource.BAIDU_UNLIMITED_OCR_2.storageTag
                                    else (d?.extractionMethod ?: "PDFBOX")
                                PageProcessingCheckpointEntity(
                                    checkpointId = "${copied.fileId}::p${p.pageNumber}",
                                    documentId = copied.fileId,
                                    subjectId = subjectId,
                                    pageNumber = p.pageNumber,
                                    stage = when {
                                        p.ocrProcessed -> PageProcessingStage.OCR_VERIFIED
                                        needsOcr -> PageProcessingStage.OCR_REQUIRED
                                        else -> PageProcessingStage.EXTRACTION_VERIFIED
                                    },
                                    processingVersion = ProcessingPipelineVersion.CURRENT,
                                    inputHash = p.pageHash,
                                    outputHash = p.pageHash,
                                    extractionMethod = methodTag,
                                    extractionQualityScore = d?.qualityReport?.qualityScore ?: storedEval.qualityScore,
                                    status = if (needsOcr) "PENDING" else "COMPLETED",
                                    processCount = 1,
                                    lastReprocessReason = ocrReasonByPage[p.pageNumber].orEmpty().take(180),
                                    updatedAtMillis = System.currentTimeMillis()
                                )
                            }
                            if (checkpoints.isNotEmpty()) {
                                intelDao.upsertPageCheckpoints(checkpoints)
                            }
                        }

                        succeeded++
                        totalPagesAdded += pageCount
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed.add(displayName to (e.localizedMessage ?: "CORRUPTED"))
            } finally {
                inFlightUriKeys.remove(uriLockKey)
            }
        }

        onProgress(
            IngestionProgress(
                currentFileIndex = uniqueUris.size,
                totalFiles = uniqueUris.size,
                currentFileName = "",
                stage = IngestionStage.COMPLETE,
                fraction = 1f,
                failedFiles = failed.toList()
            )
        )

        val auditReport = IngestionOcrAuditReport(
            totalPdfPages = auditTotalPdfPages,
            nativeExtractedPages = auditNativeExtractedPages,
            localGpuOcrPages = auditLocalGpuOcrPages,
            baiduOcrPages = auditBaiduOcrPages,
            geminiOcrPages = auditGeminiOcrPages,
            cacheHitOcrPages = auditCacheHitOcrPages,
            skippedNativeSufficientPages = auditSkippedNativeSufficientPages,
            visualAnalysisNeededPages = auditVisualAnalysisNeededPages,
            extractionFailurePages = auditExtractionFailurePages,
            perPageDecisions = auditPerPageDecisions.toList()
        )
        if (auditTotalPdfPages > 0) {
            Log.i(INGEST_TAG, auditReport.formatConciseSummary(isArabic = false))
        }

        return IngestionSummary(
            succeededCount = succeeded,
            totalPagesAdded = totalPagesAdded,
            failedFiles = failed,
            ocrFailure = if (!anyAutoOcrSucceeded) lastAutoOcrError else null,
            auditReport = auditReport
        )
    }

    /**
     * Runs Gemini Vision OCR on a specific PDF page or image with:
     * - Layer 2 persistent OCR result cache lookup (0 AI tokens on cache hit)
     * - Adaptive scientific image resolution (1088px standard / 1280px diagrams / 1440px equations & tables)
     * - Cost-efficient model routing (Flash-Lite + thinkingBudget=0) with single-page escalation to Flash ONLY if OCR verification scores poorly
     * - Lossless native + OCR text merging
     * - Deterministic [PageProcessingCheckpointEntity] updates and updated [PdfPageEntity.pageHash]
     */
    suspend fun runVisionOcrForSinglePage(
        pdfFile: PdfFileEntity,
        pageNumber: Int,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH,
        bypassCache: Boolean = false,
        forceEngine: com.example.domain.ocr.OcrEngineSource? = null
    ): String {
        val file = File(pdfFile.localPath)
        if (!file.exists()) {
            throw IllegalStateException("Source document file is missing on disk.")
        }
        val existingPage = localDao.getPage(pdfFile.id, pageNumber)
        val existingNativeText = existingPage?.extractedText.orEmpty()
        val nativeQuality = existingPage?.let {
            PageExtractionQualityEvaluator.evaluateStoredPage(it)
        } ?: PageExtractionQualityEvaluator.evaluateNativeExtraction(
            pageNumber = pageNumber,
            extractedText = existingNativeText,
            hasVisualGraphics = true,
            extractionMethod = "PDFBOX"
        )

        // Strict Native-First Quota Protection Gate:
        // Never send a readable native PDF page to Baidu or Gemini OCR unless explicitly forced by the user.
        if (!bypassCache &&
            forceEngine == null &&
            !pdfFile.docFormat.equals("IMAGE", ignoreCase = true) &&
            existingPage != null &&
            !nativeQuality.requiresOcr
        ) {
            Log.i(
                INGEST_TAG,
                "Quota protection: skipping OCR for ${pdfFile.displayName} p.$pageNumber (${nativeQuality.ocrEligibilityReason})"
            )
            return existingNativeText
        }

        Log.i(
            INGEST_TAG,
            "OCR authorized for ${pdfFile.displayName} p.$pageNumber (force=${forceEngine?.storageTag ?: "auto"}, bypassCache=$bypassCache): ${nativeQuality.ocrEligibilityReason}"
        )

        val adaptiveWidth = if (pdfFile.docFormat.equals("IMAGE", ignoreCase = true)) {
            1440
        } else {
            nativeQuality.recommendedOcrWidthPx.coerceIn(1088, 1440)
        }
        val hadEquationOrTableHint = nativeQuality.hasEquationSignals || nativeQuality.hasTableSignals

        val docFingerprint = pdfFile.contentHash.ifBlank { pdfFile.id }
        val existingCheckpoint = docIntelligenceDao?.getPageCheckpoint(pdfFile.id, pageNumber)

        // Fast doc-fingerprint cache check BEFORE even rendering the bitmap
        if (!bypassCache && forceEngine == null) {
            val fastDocCached = docIntelligenceDao?.getLatestOcrCacheForPage(docFingerprint, pageNumber)
                ?.takeIf { it.extractedText.isNotBlank() }
            if (fastDocCached != null) {
                Log.i(INGEST_TAG, "OCR cache hit (doc fingerprint) for ${pdfFile.displayName} p.$pageNumber — 0 quota consumed")
                val mergedCached = PageExtractionQualityEvaluator.mergeNativeAndOcrText(
                    nativeText = existingNativeText,
                    ocrText = fastDocCached.extractedText.trim()
                )
                val newPageHash = ContentHashUtil.computePageHash(
                    pageNumber = pageNumber,
                    extractedText = mergedCached,
                    headings = existingPage?.headings.orEmpty(),
                    hasDiagramOrImage = fastDocCached.hasDiagram || (existingPage?.hasDiagramOrImage == true)
                )
                if (existingPage != null) {
                    localDao.insertPages(
                        listOf(
                            existingPage.copy(
                                extractedText = mergedCached,
                                hasDiagramOrImage = fastDocCached.hasDiagram || existingPage.hasDiagramOrImage,
                                ocrProcessed = true,
                                pageHash = newPageHash
                            )
                        )
                    )
                }
                return mergedCached
            }
        }

        val bitmap = if (pdfFile.docFormat.equals("IMAGE", ignoreCase = true)) {
            MultiFormatDocumentExtractor.decodeSampledImageBitmap(file, adaptiveWidth)
        } else {
            pageRenderer.renderPageBitmap(file, pageNumber - 1, targetWidthPx = adaptiveWidth, useCache = false)
        } ?: throw IllegalStateException("Could not render page or image for Vision OCR.")

        return try {
            val imageFingerprint = computeBitmapFingerprint(bitmap, pageNumber)
            val cacheKey = buildOcrCacheKey(docFingerprint, pageNumber, imageFingerprint, language)

            val cachedEntry = if (!bypassCache && forceEngine == null) {
                docIntelligenceDao?.getOcrCacheByKey(cacheKey)
                    ?: docIntelligenceDao?.getLatestOcrCacheForPage(docFingerprint, pageNumber)
                        ?.takeIf { it.imageFingerprint == imageFingerprint && it.extractedText.isNotBlank() }
            } else null

            val chosenOcrText: String
            val hasDiagram: Boolean
            val ocrConfidence: Int
            val ocrModelUsed: String
            val extractionEngineTag: String
            val needsReview: Boolean
            val wasCacheHit: Boolean

            if (cachedEntry != null && cachedEntry.extractedText.isNotBlank()) {
                chosenOcrText = cachedEntry.extractedText.trim()
                hasDiagram = cachedEntry.hasDiagram
                ocrConfidence = cachedEntry.ocrConfidence.coerceAtLeast(80)
                ocrModelUsed = "${cachedEntry.ocrModel} (cache)"
                extractionEngineTag = com.example.domain.ocr.OcrEngineSource.CACHE.storageTag
                needsReview = false
                wasCacheHit = true
            } else {
                wasCacheHit = false
                val primaryResult = ocrManager.ocrSinglePage(
                    bitmap = bitmap,
                    documentId = pdfFile.id,
                    documentFingerprint = docFingerprint,
                    fileName = pdfFile.displayName,
                    pageNumber = pageNumber,
                    language = language,
                    selectedGeminiModel = selectedModel,
                    isEscalationPass = false,
                    forceEngine = forceEngine,
                    auditContext = AiCallAuditContext(
                        documentId = pdfFile.id,
                        documentFingerprint = docFingerprint,
                        stage = "VISION_OCR",
                        pageNumbersCsv = pageNumber.toString()
                    )
                )
                var bestText = primaryResult.extractedText.trim()
                var bestDiagram = primaryResult.hasDiagram
                var verification = PageExtractionQualityEvaluator.evaluateOcrOutput(
                    ocrText = bestText,
                    nativeFallbackText = existingNativeText,
                    hadEquationOrTableHint = hadEquationOrTableHint
                )
                var usedModel = primaryResult.modelUsed
                var usedSource = primaryResult.source
                var combinedWarnings = (verification.warnings + primaryResult.qualityWarnings).distinct()

                // Escalate ONLY this single page if post-OCR verification flags poor quality / refusal / missing equations
                if (verification.shouldEscalateToStrongerModel ||
                    primaryResult.status == com.example.domain.ocr.OcrProcessingStatus.COMPLETED_LOW_QUALITY
                ) {
                    val alternateEngine = if (usedSource == com.example.domain.ocr.OcrEngineSource.BAIDU_UNLIMITED_OCR_2) {
                        com.example.domain.ocr.OcrEngineSource.GEMINI_VISION
                    } else {
                        null
                    }
                    Log.i(INGEST_TAG, "Escalating OCR for ${pdfFile.displayName} p.$pageNumber (score=${verification.confidenceScore}, source=$usedSource): ${combinedWarnings.joinToString("; ")}")
                    val highResBitmap = if (!pdfFile.docFormat.equals("IMAGE", ignoreCase = true) && adaptiveWidth < 1440) {
                        pageRenderer.renderPageBitmap(file, pageNumber - 1, targetWidthPx = 1440, useCache = false)
                    } else null
                    try {
                        val escalationResult = ocrManager.ocrSinglePage(
                            bitmap = highResBitmap ?: bitmap,
                            documentId = pdfFile.id,
                            documentFingerprint = docFingerprint,
                            fileName = pdfFile.displayName,
                            pageNumber = pageNumber,
                            language = language,
                            selectedGeminiModel = selectedModel,
                            isEscalationPass = true,
                            forceEngine = alternateEngine ?: com.example.domain.ocr.OcrEngineSource.GEMINI_VISION,
                            allowQualityAutoFallbackToGemini = false,
                            auditContext = AiCallAuditContext(
                                documentId = pdfFile.id,
                                documentFingerprint = docFingerprint,
                                stage = "OCR_ESCALATION",
                                pageNumbersCsv = pageNumber.toString()
                            )
                        )
                        val escText = escalationResult.extractedText.trim()
                        val escVerification = PageExtractionQualityEvaluator.evaluateOcrOutput(
                            ocrText = escText,
                            nativeFallbackText = existingNativeText,
                            hadEquationOrTableHint = hadEquationOrTableHint
                        )
                        if (escText.isNotEmpty() && escVerification.confidenceScore >= verification.confidenceScore) {
                            bestText = escText
                            bestDiagram = bestDiagram || escalationResult.hasDiagram
                            verification = escVerification
                            usedModel = escalationResult.modelUsed
                            usedSource = escalationResult.source
                            combinedWarnings = (escVerification.warnings + escalationResult.qualityWarnings).distinct()
                        }
                    } catch (escErr: Exception) {
                        if (escErr is CancellationException && escErr !is TimeoutCancellationException) throw escErr
                        Log.w(INGEST_TAG, "OCR escalation fallback failed for p.$pageNumber; keeping primary OCR", escErr)
                    } finally {
                        highResBitmap?.let { if (!it.isRecycled) it.recycle() }
                    }
                }

                if (bestText.isEmpty()) {
                    throw IllegalStateException("Vision OCR returned empty text for ${pdfFile.displayName} p.$pageNumber.")
                }

                chosenOcrText = bestText
                hasDiagram = bestDiagram
                ocrConfidence = minOf(verification.confidenceScore, primaryResult.confidenceScore.coerceAtLeast(verification.confidenceScore))
                ocrModelUsed = usedModel
                extractionEngineTag = usedSource.storageTag
                needsReview = verification.needsManualReview
                docIntelligenceDao?.upsertOcrCache(
                    OcrResultCacheEntity(
                        cacheKey = cacheKey,
                        documentFingerprint = docFingerprint,
                        pageNumber = pageNumber,
                        imageFingerprint = imageFingerprint,
                        ocrModel = usedModel,
                        ocrConfigKey = "${usedSource.storageTag}:w$adaptiveWidth:${language.code}",
                        processingVersion = ProcessingPipelineVersion.CURRENT,
                        extractedText = chosenOcrText,
                        hasDiagram = hasDiagram,
                        ocrConfidence = ocrConfidence,
                        qualityWarningsJson = DocumentStructureExtractor.encodeStringList(combinedWarnings),
                        updatedAtMillis = System.currentTimeMillis()
                    )
                )
            }

            // Lossless merge preserving any unique native scientific text alongside Vision OCR output
            val mergedText = PageExtractionQualityEvaluator.mergeNativeAndOcrText(
                nativeText = existingNativeText,
                ocrText = chosenOcrText
            )
            val newPageHash = ContentHashUtil.computePageHash(
                pageNumber = pageNumber,
                extractedText = mergedText,
                headings = existingPage?.headings.orEmpty(),
                hasDiagramOrImage = hasDiagram
            )

            if (existingPage != null) {
                localDao.insertPages(
                    listOf(
                        existingPage.copy(
                            extractedText = mergedText,
                            hasDiagramOrImage = hasDiagram,
                            ocrProcessed = true,
                            pageHash = newPageHash
                        )
                    )
                )
            } else {
                localDao.insertPages(
                    listOf(
                        PdfPageEntity(
                            subjectId = pdfFile.subjectId,
                            pdfFileId = pdfFile.id,
                            fileName = pdfFile.displayName,
                            pageNumber = pageNumber,
                            extractedText = mergedText,
                            headings = "",
                            hasDiagramOrImage = hasDiagram,
                            ocrProcessed = true,
                            pageHash = newPageHash
                        )
                    )
                )
            }
            localDao.deleteChunksForPage(pdfFile.id, pageNumber)
            val newChunks = RagRetriever.chunkPageText(
                subjectId = pdfFile.subjectId,
                pdfFileId = pdfFile.id,
                fileName = pdfFile.displayName,
                pageNumber = pageNumber,
                pageText = mergedText
            )
            if (newChunks.isNotEmpty()) {
                localDao.insertChunks(newChunks)
            }
            val latestFile = localDao.getPdfFileById(pdfFile.id) ?: pdfFile
            val updatedDiagrams = if (hasDiagram) {
                (latestFile.diagramPages() + pageNumber).distinct().sorted().joinToString(",")
            } else {
                latestFile.diagramPageNumbersCsv
            }
            localDao.updatePdfOcrMetadata(
                pdfFileId = pdfFile.id,
                ocrApplied = true,
                diagramCsv = updatedDiagrams
            )

            // Update deterministic page checkpoint ledger
            docIntelligenceDao?.upsertPageCheckpoint(
                PageProcessingCheckpointEntity(
                    checkpointId = "${pdfFile.id}::p$pageNumber",
                    documentId = pdfFile.id,
                    subjectId = pdfFile.subjectId,
                    pageNumber = pageNumber,
                    stage = if (needsReview) PageProcessingStage.NEEDS_REVIEW else PageProcessingStage.OCR_VERIFIED,
                    processingVersion = ProcessingPipelineVersion.CURRENT,
                    inputHash = imageFingerprint,
                    outputHash = newPageHash,
                    indexedContentHash = existingCheckpoint?.indexedContentHash.orEmpty(),
                    extractionMethod = extractionEngineTag,
                    extractionQualityScore = nativeQuality.qualityScore,
                    ocrConfidence = ocrConfidence,
                    modelUsed = ocrModelUsed,
                    status = if (needsReview) "NEEDS_REVIEW" else "COMPLETED",
                    retryCount = existingCheckpoint?.retryCount ?: 0,
                    processCount = (existingCheckpoint?.processCount ?: 0) + if (wasCacheHit) 0 else 1,
                    lastReprocessReason = when {
                        existingCheckpoint != null && !wasCacheHit && existingCheckpoint.processCount > 0 ->
                            if (bypassCache) "manual_re_ocr" else "ocr_refresh"
                        else -> nativeQuality.ocrEligibilityReason.take(180)
                    },
                    lastError = "",
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            mergedText
        } catch (err: Exception) {
            if (err !is CancellationException || err is TimeoutCancellationException) {
                val structuredError = (err as? com.example.domain.ai.GeminiEmptyResponseException)
                    ?.inspection?.formatDiagnosticSummary()
                    ?: (err.localizedMessage ?: err.javaClass.simpleName)
                docIntelligenceDao?.upsertPageCheckpoint(
                    (existingCheckpoint ?: PageProcessingCheckpointEntity(
                        checkpointId = "${pdfFile.id}::p$pageNumber",
                        documentId = pdfFile.id,
                        subjectId = pdfFile.subjectId,
                        pageNumber = pageNumber
                    )).copy(
                        stage = PageProcessingStage.FAILED,
                        status = "FAILED",
                        retryCount = (existingCheckpoint?.retryCount ?: 0) + 1,
                        lastError = structuredError.take(300),
                        updatedAtMillis = System.currentTimeMillis()
                    )
                )
            }
            throw err
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private fun buildOcrCacheKey(
        docFingerprint: String,
        pageNumber: Int,
        imageFingerprint: String,
        language: AppLanguage
    ): String = TokenEstimator.shortSha256(
        "$docFingerprint|p$pageNumber|$imageFingerprint|${language.code}|v${ProcessingPipelineVersion.CURRENT}"
    )

    private fun computeBitmapFingerprint(bitmap: Bitmap, pageNumber: Int): String {
        val w = bitmap.width
        val h = bitmap.height
        val sb = StringBuilder(192)
        sb.append(w).append('x').append(h).append(':').append(pageNumber).append(':')
        val stepX = (w / 8).coerceAtLeast(1)
        val stepY = (h / 8).coerceAtLeast(1)
        var y = stepY / 2
        while (y < h) {
            var x = stepX / 2
            while (x < w) {
                sb.append(bitmap.getPixel(x, y) ushr 4).append(',')
                x += stepX
            }
            y += stepY
        }
        return TokenEstimator.shortSha256(sb.toString())
    }

    /**
     * Self-heals any missing [PdfPageEntity] rows for [pdfFile] (for example after an earlier
     * interrupted import or legacy DB cascade) without overwriting already-OCR'd pages.
     * Guarantees every page `1..pdfFile.pageCount` exists in Room so coverage & OCR waves never miss pages.
     */
    suspend fun ensureAllPdfPageRowsExist(pdfFile: PdfFileEntity): List<PdfPageEntity> {
        val existingPages = localDao.getPagesForSubject(pdfFile.subjectId)
            .filter { it.pdfFileId == pdfFile.id }
            .sortedBy { it.pageNumber }
        val expectedCount = pdfFile.pageCount.coerceAtLeast(existingPages.maxOfOrNull { it.pageNumber } ?: 0)
        if (expectedCount <= 0) return existingPages

        val existingByNum = existingPages.associateBy { it.pageNumber }
        val missingPageNums = (1..expectedCount).filter { it !in existingByNum }
        if (missingPageNums.isEmpty()) return existingPages

        val diskFile = File(pdfFile.localPath)
        val extractedDraftsByPage = if (diskFile.exists() && pdfFile.docFormat.equals("PDF", ignoreCase = true)) {
            runCatching { textExtractor.extractPages(diskFile, expectedCount).associateBy { it.pageNumber } }
                .getOrDefault(emptyMap())
        } else {
            emptyMap()
        }

        val rowsToInsert = missingPageNums.map { pNum ->
            val draft = extractedDraftsByPage[pNum]
            PdfPageEntity(
                subjectId = pdfFile.subjectId,
                pdfFileId = pdfFile.id,
                fileName = pdfFile.displayName,
                pageNumber = pNum,
                extractedText = draft?.text.orEmpty(),
                headings = draft?.headings.orEmpty(),
                hasDiagramOrImage = draft?.hasDiagramOrImage ?: true,
                ocrProcessed = false
            )
        }
        if (rowsToInsert.isNotEmpty()) {
            localDao.insertPages(rowsToInsert)
            val newChunks = rowsToInsert.flatMap { p ->
                if (p.extractedText.isNotBlank()) {
                    RagRetriever.chunkPageText(
                        subjectId = pdfFile.subjectId,
                        pdfFileId = pdfFile.id,
                        fileName = pdfFile.displayName,
                        pageNumber = p.pageNumber,
                        pageText = p.extractedText
                    )
                } else emptyList()
            }
            if (newChunks.isNotEmpty()) {
                localDao.insertChunks(newChunks)
            }
        }
        return localDao.getPagesForSubject(pdfFile.subjectId)
            .filter { it.pdfFileId == pdfFile.id }
            .sortedBy { it.pageNumber }
    }

    /**
     * Runs resumable Vision OCR across remaining scanned / empty / garbled pages in a subject
     * so long scanned textbooks achieve full material intelligence without silently swallowing errors.
     */
    suspend fun runRemainingVisionOcrForSubject(
        subjectId: String,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH,
        maxPagesPerPass: Int = 25,
        onProgress: (IngestionProgress) -> Unit
    ): Int {
        val files = localDao.getPdfFiles(subjectId)
        val filesById = files.associateBy { it.id }
        files.forEach { file ->
            if (file.docFormat.equals("PDF", ignoreCase = true) && file.pageCount > 0) {
                runCatching { ensureAllPdfPageRowsExist(file) }
            }
        }
        val pages = localDao.getPagesForSubject(subjectId)
        val pendingPages = pages.filter { p ->
            DocumentStructureExtractor.pageNeedsVisionOcr(p) &&
                filesById.containsKey(p.pdfFileId)
        }.take(maxPagesPerPass)

        if (pendingPages.isEmpty()) return 0

        var processedCount = 0
        var consecutiveErrors = 0
        var lastError: Throwable? = null
        var fatalAuthError = false

        for ((idx, page) in pendingPages.withIndex()) {
            currentCoroutineContext().ensureActive()
            if (consecutiveErrors >= 3 || fatalAuthError) break
            val pdfFile = filesById[page.pdfFileId] ?: continue
            onProgress(
                IngestionProgress(
                    currentFileIndex = idx + 1,
                    totalFiles = pendingPages.size,
                    currentFileName = "${pdfFile.displayName} (p.${page.pageNumber})",
                    stage = IngestionStage.VISION_OCR,
                    fraction = ((idx + 1).toFloat() / pendingPages.size.coerceAtLeast(1)).coerceIn(0.05f, 0.99f)
                )
            )
            try {
                runVisionOcrForSinglePage(
                    pdfFile = pdfFile,
                    pageNumber = page.pageNumber,
                    language = language,
                    selectedModel = selectedModel
                )
                processedCount++
                consecutiveErrors = 0
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    lastError = e
                    consecutiveErrors++
                    Log.w(INGEST_TAG, "Remaining OCR timed out for ${pdfFile.displayName} p.${page.pageNumber}", e)
                } else {
                    throw e
                }
            } catch (e: Exception) {
                lastError = e
                consecutiveErrors++
                if (StudyErrorFormatter.isAuthOrAppCheckError(e)) {
                    fatalAuthError = true
                }
                Log.w(INGEST_TAG, "Remaining OCR failed for ${pdfFile.displayName} p.${page.pageNumber}", e)
            }
        }
        onProgress(
            IngestionProgress(
                currentFileIndex = pendingPages.size,
                totalFiles = pendingPages.size,
                currentFileName = "",
                stage = IngestionStage.COMPLETE,
                fraction = 1f
            )
        )
        if (processedCount == 0 && lastError != null) {
            throw lastError
        }
        return processedCount
    }

    data class DocumentOcrWaveResult(
        val processedPages: Int,
        val remainingPendingPages: Int,
        val lastError: Throwable? = null,
        val failedPageNumbers: Set<Int> = emptySet()
    )

    /**
     * Runs one fast, bounded-parallel (3 concurrent workers) resumable Vision OCR wave on pending
     * scanned / image-heavy / garbled pages belonging specifically to [pdfFile].
     * First self-heals any missing page rows so 100% of pages `1..pageCount` are covered.
     * [excludePages] prevents re-attempting pages that already failed earlier in the same run
     * (stopping repeated identical-payload retry loops).
     */
    suspend fun runVisionOcrForDocumentPendingPages(
        pdfFile: PdfFileEntity,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH,
        maxPages: Int = 9,
        maxConcurrency: Int = 3,
        holdLock: Boolean = true,
        excludePages: Set<Int> = emptySet(),
        onPageProgress: (processedInWave: Int, waveTotal: Int, pageNumber: Int, totalRemainingBeforeWave: Int) -> Unit = { _, _, _, _ -> }
    ): DocumentOcrWaveResult {
        val body: suspend () -> DocumentOcrWaveResult = {
            val docPages = ensureAllPdfPageRowsExist(pdfFile)
            val allPending = docPages.filter { p ->
                p.pageNumber !in excludePages && DocumentStructureExtractor.pageNeedsVisionOcr(p)
            }
            if (allPending.isEmpty()) {
                DocumentOcrWaveResult(processedPages = 0, remainingPendingPages = 0)
            } else {
                runDocumentOcrWaveInternal(
                    pdfFile = pdfFile,
                    allPending = allPending,
                    language = language,
                    selectedModel = selectedModel,
                    maxPages = maxPages,
                    maxConcurrency = maxConcurrency,
                    onPageProgress = onPageProgress
                )
            }
        }
        return if (holdLock) {
            DocumentProcessingCoordinator.withDocumentLock(pdfFile.id) { body() }
        } else {
            body()
        }
    }

    private suspend fun runDocumentOcrWaveInternal(
        pdfFile: PdfFileEntity,
        allPending: List<PdfPageEntity>,
        language: AppLanguage,
        selectedModel: GeminiModelOption,
        maxPages: Int,
        maxConcurrency: Int,
        onPageProgress: (processedInWave: Int, waveTotal: Int, pageNumber: Int, totalRemainingBeforeWave: Int) -> Unit
    ): DocumentOcrWaveResult {
        val file = File(pdfFile.localPath)
        val routingDecision = ocrManager.quotaManager.evaluateRoutingDecision(pagesNeeded = allPending.size)

        // Multi-page On-Device GPU / Baidu Unlimited-OCR 2 fast path: submits ONLY genuinely eligible,
        // uncached pending PDF pages without unnecessary overhead, persists every completed page immediately,
        // works 100% offline when On-Device GPU Unlimited-OCR 2 is installed, and seamlessly falls back to
        // cloud/Gemini if needed!
        if (pdfFile.docFormat.equals("PDF", ignoreCase = true) &&
            file.exists() &&
            (ocrManager.isLocalGpuOcrReady() ||
                ocrManager.isLocalOnlyModeEnabled() ||
                routingDecision.engine == com.example.domain.ocr.OcrEngineSource.BAIDU_UNLIMITED_OCR_2)
        ) {
            val wavePageLimit = maxPages.coerceAtLeast(1).coerceAtLeast(24).coerceAtMost(40)
            val wave = allPending.take(wavePageLimit)
            val docFingerprint = pdfFile.contentHash.ifBlank { pdfFile.id }
            val completedInWave = AtomicInteger(0)
            onPageProgress(1, wave.size, wave.first().pageNumber, allPending.size)

            // Pre-filter via OCR Cache so unchanged pages NEVER consume Baidu quota again!
            val cachedHandledPages = mutableSetOf<Int>()
            val uncachedPendingNums = mutableListOf<Int>()
            for (p in wave) {
                val cached = docIntelligenceDao?.getLatestOcrCacheForPage(docFingerprint, p.pageNumber)
                    ?.takeIf { it.extractedText.isNotBlank() }
                if (cached != null) {
                    val cachedUnified = com.example.domain.ocr.UnifiedOcrParser.buildUnifiedPageResult(
                        pageNumber = p.pageNumber,
                        rawText = cached.extractedText,
                        source = com.example.domain.ocr.OcrEngineSource.CACHE,
                        modelUsed = "${cached.ocrModel} (cache)",
                        hasDiagramHint = cached.hasDiagram,
                        usedCache = true
                    ).copy(
                        status = com.example.domain.ocr.OcrProcessingStatus.COMPLETED,
                        confidenceScore = cached.ocrConfidence.coerceAtLeast(80)
                    )
                    persistUnifiedPageResult(
                        pdfFile = pdfFile,
                        docFingerprint = docFingerprint,
                        language = language,
                        unified = cachedUnified
                    )
                    cachedHandledPages += p.pageNumber
                    val step = completedInWave.incrementAndGet().coerceAtMost(wave.size)
                    onPageProgress(step, wave.size, p.pageNumber, allPending.size)
                } else {
                    uncachedPendingNums += p.pageNumber
                }
            }

            if (uncachedPendingNums.isEmpty()) {
                val remainingAfterCache = (allPending.size - cachedHandledPages.size).coerceAtLeast(0)
                return DocumentOcrWaveResult(
                    processedPages = cachedHandledPages.size,
                    remainingPendingPages = remainingAfterCache
                )
            }

            val batchOutcome = ocrManager.ocrDocumentPages(
                pdfFile = file,
                totalPdfPages = pdfFile.pageCount.coerceAtLeast(wave.maxOf { it.pageNumber }),
                documentId = pdfFile.id,
                documentFingerprint = docFingerprint,
                fileName = pdfFile.displayName,
                pendingPageNumbers = uncachedPendingNums,
                language = language,
                selectedGeminiModel = selectedModel,
                pageBitmapProvider = { pageNum ->
                    val adaptiveWidth = if (ocrManager.isLocalGpuOcrReady()) {
                        ocrManager.recommendedLocalRenderWidthPx()
                    } else 1280
                    pageRenderer.renderPageBitmap(file, pageNum - 1, targetWidthPx = adaptiveWidth, useCache = false)
                },
                onPageCompleted = { unified ->
                    persistUnifiedPageResult(
                        pdfFile = pdfFile,
                        docFingerprint = docFingerprint,
                        language = language,
                        unified = unified
                    )
                    val step = completedInWave.incrementAndGet().coerceAtMost(wave.size)
                    onPageProgress(step, wave.size, unified.pageNumber, allPending.size)
                }
            )

            // Record checkpoint failures for any failed pages in this wave without overwriting successful ones
            if (batchOutcome.failedPageNumbers.isNotEmpty()) {
                val errSummary = batchOutcome.lastError?.localizedMessage?.take(300) ?: "OCR batch failed"
                batchOutcome.failedPageNumbers.forEach { failedPage ->
                    val existingCp = docIntelligenceDao?.getPageCheckpoint(pdfFile.id, failedPage)
                    docIntelligenceDao?.upsertPageCheckpoint(
                        (existingCp ?: PageProcessingCheckpointEntity(
                            checkpointId = "${pdfFile.id}::p$failedPage",
                            documentId = pdfFile.id,
                            subjectId = pdfFile.subjectId,
                            pageNumber = failedPage
                        )).copy(
                            stage = PageProcessingStage.FAILED,
                            status = "FAILED",
                            retryCount = (existingCp?.retryCount ?: 0) + 1,
                            lastError = errSummary,
                            updatedAtMillis = System.currentTimeMillis()
                        )
                    )
                }
            }

            val done = batchOutcome.resultsByPage.size + cachedHandledPages.size
            val remaining = (allPending.size - done - batchOutcome.failedPageNumbers.size).coerceAtLeast(0)
            return DocumentOcrWaveResult(
                processedPages = done,
                remainingPendingPages = remaining,
                lastError = batchOutcome.lastError,
                failedPageNumbers = batchOutcome.failedPageNumbers
            )
        }

        val wave = allPending.take(maxPages.coerceAtLeast(1))
        val processedCount = AtomicInteger(0)
        val completedOrTried = AtomicInteger(0)
        val consecutiveErrors = AtomicInteger(0)
        val fatalAuthError = AtomicBoolean(false)
        val lastError = AtomicReference<Throwable?>(null)
        val failedPages = ConcurrentHashMap.newKeySet<Int>()
        val gate = Semaphore(maxConcurrency.coerceIn(1, 4))

        // Report wave start immediately so UI never appears stalled on page 1 of wave
        onPageProgress(1, wave.size, wave.first().pageNumber, allPending.size)

        coroutineScope {
            wave.map { page ->
                async {
                    gate.withPermit {
                        currentCoroutineContext().ensureActive()
                        if (consecutiveErrors.get() >= 3 || fatalAuthError.get()) return@withPermit
                        try {
                            runVisionOcrForSinglePage(
                                pdfFile = pdfFile,
                                pageNumber = page.pageNumber,
                                language = language,
                                selectedModel = selectedModel
                            )
                            processedCount.incrementAndGet()
                            consecutiveErrors.set(0)
                        } catch (e: CancellationException) {
                            if (e is TimeoutCancellationException) {
                                lastError.set(e)
                                failedPages.add(page.pageNumber)
                                consecutiveErrors.incrementAndGet()
                                Log.w(INGEST_TAG, "Document OCR wave timed out for ${pdfFile.displayName} p.${page.pageNumber}", e)
                            } else {
                                throw e
                            }
                        } catch (e: Exception) {
                            lastError.set(e)
                            failedPages.add(page.pageNumber)
                            val isDeterministicBlock = (e as? com.example.domain.ai.GeminiEmptyResponseException)
                                ?.inspection?.cause?.isDeterministicContentBlock == true
                            // Deterministic single-page safety/recitation block should not abort healthy sibling pages.
                            if (!isDeterministicBlock) {
                                consecutiveErrors.incrementAndGet()
                            }
                            if (StudyErrorFormatter.isAuthOrAppCheckError(e)) {
                                fatalAuthError.set(true)
                            }
                            Log.w(INGEST_TAG, "Document OCR wave failed for ${pdfFile.displayName} p.${page.pageNumber}", e)
                        } finally {
                            val step = completedOrTried.incrementAndGet().coerceAtMost(wave.size)
                            onPageProgress(step, wave.size, page.pageNumber, allPending.size)
                        }
                    }
                }
            }.awaitAll()
        }

        val done = processedCount.get()
        val remaining = (allPending.size - done - failedPages.size).coerceAtLeast(0)
        return DocumentOcrWaveResult(
            processedPages = done,
            remainingPendingPages = remaining,
            lastError = lastError.get(),
            failedPageNumbers = failedPages.toSet()
        )
    }

    /**
     * Persists a [com.example.domain.ocr.UnifiedOcrPageResult] produced by multi-page Baidu OCR
     * or automatic Gemini fallback into Room (`PdfPageEntity`, `PdfChunkEntity`, `OcrResultCacheEntity`,
     * and `PageProcessingCheckpointEntity`) preserving exact page order and recording which engine processed it.
     */
    private suspend fun persistUnifiedPageResult(
        pdfFile: PdfFileEntity,
        docFingerprint: String,
        language: AppLanguage,
        unified: com.example.domain.ocr.UnifiedOcrPageResult
    ) {
        val pageNumber = unified.pageNumber
        val existingPage = localDao.getPage(pdfFile.id, pageNumber)
        val existingNativeText = existingPage?.extractedText.orEmpty()
        val nativeQuality = PageExtractionQualityEvaluator.evaluateNativeExtraction(
            pageNumber = pageNumber,
            extractedText = existingNativeText,
            hasVisualGraphics = existingPage?.hasDiagramOrImage ?: true,
            extractionMethod = "STORED"
        )
        val mergedText = PageExtractionQualityEvaluator.mergeNativeAndOcrText(
            nativeText = existingNativeText,
            ocrText = unified.extractedText
        )
        val newPageHash = ContentHashUtil.computePageHash(
            pageNumber = pageNumber,
            extractedText = mergedText,
            headings = existingPage?.headings.orEmpty(),
            hasDiagramOrImage = unified.hasDiagram
        )

        if (existingPage != null) {
            localDao.insertPages(
                listOf(
                    existingPage.copy(
                        extractedText = mergedText,
                        hasDiagramOrImage = unified.hasDiagram || existingPage.hasDiagramOrImage,
                        ocrProcessed = true,
                        pageHash = newPageHash
                    )
                )
            )
        } else {
            localDao.insertPages(
                listOf(
                    PdfPageEntity(
                        subjectId = pdfFile.subjectId,
                        pdfFileId = pdfFile.id,
                        fileName = pdfFile.displayName,
                        pageNumber = pageNumber,
                        extractedText = mergedText,
                        headings = "",
                        hasDiagramOrImage = unified.hasDiagram,
                        ocrProcessed = true,
                        pageHash = newPageHash
                    )
                )
            )
        }

        localDao.deleteChunksForPage(pdfFile.id, pageNumber)
        val newChunks = RagRetriever.chunkPageText(
            subjectId = pdfFile.subjectId,
            pdfFileId = pdfFile.id,
            fileName = pdfFile.displayName,
            pageNumber = pageNumber,
            pageText = mergedText
        )
        if (newChunks.isNotEmpty()) {
            localDao.insertChunks(newChunks)
        }

        val latestFile = localDao.getPdfFileById(pdfFile.id) ?: pdfFile
        val updatedDiagrams = if (unified.hasDiagram) {
            (latestFile.diagramPages() + pageNumber).distinct().sorted().joinToString(",")
        } else {
            latestFile.diagramPageNumbersCsv
        }
        localDao.updatePdfOcrMetadata(
            pdfFileId = pdfFile.id,
            ocrApplied = true,
            diagramCsv = updatedDiagrams
        )

        val cacheKey = buildOcrCacheKey(docFingerprint, pageNumber, "docpdf:$docFingerprint:p$pageNumber", language)
        docIntelligenceDao?.upsertOcrCache(
            OcrResultCacheEntity(
                cacheKey = cacheKey,
                documentFingerprint = docFingerprint,
                pageNumber = pageNumber,
                imageFingerprint = "docpdf:$docFingerprint:p$pageNumber",
                ocrModel = unified.modelUsed,
                ocrConfigKey = "${unified.source.storageTag}:batch:${language.code}",
                processingVersion = ProcessingPipelineVersion.CURRENT,
                extractedText = unified.extractedText,
                hasDiagram = unified.hasDiagram,
                ocrConfidence = unified.confidenceScore,
                qualityWarningsJson = DocumentStructureExtractor.encodeStringList(unified.qualityWarnings),
                updatedAtMillis = System.currentTimeMillis()
            )
        )

        val existingCheckpoint = docIntelligenceDao?.getPageCheckpoint(pdfFile.id, pageNumber)
        val needsReview = unified.status == com.example.domain.ocr.OcrProcessingStatus.COMPLETED_LOW_QUALITY
        docIntelligenceDao?.upsertPageCheckpoint(
            PageProcessingCheckpointEntity(
                checkpointId = "${pdfFile.id}::p$pageNumber",
                documentId = pdfFile.id,
                subjectId = pdfFile.subjectId,
                pageNumber = pageNumber,
                stage = if (needsReview) PageProcessingStage.NEEDS_REVIEW else PageProcessingStage.OCR_VERIFIED,
                processingVersion = ProcessingPipelineVersion.CURRENT,
                inputHash = "docpdf:$docFingerprint:p$pageNumber",
                outputHash = newPageHash,
                indexedContentHash = existingCheckpoint?.indexedContentHash.orEmpty(),
                extractionMethod = unified.source.storageTag,
                extractionQualityScore = nativeQuality.qualityScore,
                ocrConfidence = unified.confidenceScore,
                modelUsed = unified.modelUsed,
                status = if (needsReview) "NEEDS_REVIEW" else "COMPLETED",
                retryCount = existingCheckpoint?.retryCount ?: 0,
                processCount = (existingCheckpoint?.processCount ?: 0) + 1,
                lastReprocessReason = existingCheckpoint?.lastReprocessReason.orEmpty(),
                lastError = "",
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    /**
     * Dedicated Visual-Analysis path (SEPARATE from full-page OCR).
     * Used ONLY when a page already has clean readable native text (`!report.requiresOcr`)
     * AND contains a diagram, chart, or figure (`report.requiresVisualAnalysis`) that explicitly
     * needs visual interpretation.
     *
     * Guarantees:
     * - NEVER consumes Baidu Unlimited-OCR 2 quota.
     * - NEVER discards or overwrites the clean native PDF text; appends a demarcated
     *   `[VISUAL_DIAGRAM_ANALYSIS]` section alongside the original native text.
     */
    suspend fun analyzePageVisualsOnly(
        pdfFile: PdfFileEntity,
        pageNumber: Int,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH
    ): String {
        val file = File(pdfFile.localPath)
        if (!file.exists()) {
            throw IllegalStateException("Source document file is missing on disk.")
        }
        val existingPage = localDao.getPage(pdfFile.id, pageNumber)
            ?: throw IllegalStateException("Page $pageNumber not found for visual analysis.")
        val report = PageExtractionQualityEvaluator.evaluateStoredPage(existingPage)
        if (!report.requiresVisualAnalysis) {
            return existingPage.extractedText
        }
        if (existingPage.extractedText.contains("[VISUAL_DIAGRAM_ANALYSIS]")) {
            return existingPage.extractedText
        }

        val bitmap = pageRenderer.renderPageBitmap(file, pageNumber - 1, targetWidthPx = 1280, useCache = false)
            ?: throw IllegalStateException("Could not render page for visual diagram analysis.")
        val docFingerprint = pdfFile.contentHash.ifBlank { pdfFile.id }

        return try {
            val (diagramNotes, _) = aiService.ocrAndAnalyzePage(
                bitmap = bitmap,
                fileName = "${pdfFile.displayName} [DIAGRAM_VISUAL_ANALYSIS_ONLY]",
                pageNumber = pageNumber,
                language = language,
                selectedModel = selectedModel,
                auditContext = AiCallAuditContext(
                    documentId = pdfFile.id,
                    documentFingerprint = docFingerprint,
                    stage = "VISUAL_DIAGRAM_ANALYSIS",
                    pageNumbersCsv = pageNumber.toString()
                )
            )
            val cleanNotes = diagramNotes.trim()
            if (cleanNotes.isEmpty()) return existingPage.extractedText
            val augmented = buildString {
                append(existingPage.extractedText.trim())
                append("\n\n[VISUAL_DIAGRAM_ANALYSIS]\n")
                append(cleanNotes)
            }.trim()
            val newHash = ContentHashUtil.computePageHash(
                pageNumber = pageNumber,
                extractedText = augmented,
                headings = existingPage.headings,
                hasDiagramOrImage = true
            )
            localDao.insertPages(listOf(existingPage.copy(extractedText = augmented, pageHash = newHash)))
            augmented
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    /**
     * Computes a truthful extraction completeness report across all files and pages of a subject,
     * using the authoritative [PageExtractionQualityEvaluator.evaluateStoredPage] engine so
     * short readable title/equation/Arabic pages are never miscounted as unextractable.
     */
    suspend fun computeExtractionReport(subjectId: String): MaterialExtractionReportEntity {
        val files = localDao.getPdfFiles(subjectId)
        val pages = localDao.getPagesForSubject(subjectId)
        val totalPages = pages.size
        var extractedTextPages = 0
        var ocrPages = 0
        val unextractableArr = JSONArray()

        for (page in pages) {
            if (page.ocrProcessed) {
                ocrPages++
            }
            val evaluation = PageExtractionQualityEvaluator.evaluateStoredPage(page)
            if (!evaluation.requiresOcr && evaluation.nativeTextReadable) {
                extractedTextPages++
            } else {
                unextractableArr.put("${page.fileName} - p.${page.pageNumber}")
            }
        }

        val coverage = if (totalPages <= 0) 0 else ((extractedTextPages * 100) / totalPages).coerceIn(0, 100)
        return MaterialExtractionReportEntity(
            subjectId = subjectId,
            totalFiles = files.size,
            totalPages = totalPages,
            extractedTextPages = extractedTextPages,
            ocrCompletedPages = ocrPages,
            unextractablePagesJson = unextractableArr.toString(),
            coveragePercent = coverage,
            updatedAtMillis = System.currentTimeMillis()
        )
    }
}
