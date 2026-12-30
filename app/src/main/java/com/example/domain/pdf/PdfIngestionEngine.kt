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
import kotlinx.coroutines.tasks.await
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

data class IngestionSummary(
    val succeededCount: Int,
    val totalPagesAdded: Int,
    val failedFiles: List<Pair<String, String>>,
    val ocrFailure: Throwable? = null
)

class PdfIngestionEngine(
    private val storageManager: PdfStorageManager,
    private val localDao: StudyLocalDao,
    private val pageRenderer: PdfPageRenderer,
    private val textExtractor: NativePdfTextExtractor,
    private val aiService: StudyAiService,
    private val docIntelligenceDao: DocumentIntelligenceDao? = null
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
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_1_FLASH_LITE,
        replaceFileId: String? = null,
        allowDuplicateCopy: Boolean = false,
        overrideDisplayNamesByUri: Map<String, String> = emptyMap(),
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

                val copied = storageManager.copyPdfFromUri(
                    uri = uri,
                    existingFileId = replaceFileId,
                    overrideDisplayName = overrideDisplayNamesByUri[uri.toString()]
                )
                displayName = copied.displayName
                val fileHash = ContentHashUtil.sha256File(copied.localFile)

                // Fast deduplication by SHA-256 contentHash (skipped when user explicitly chose Keep Numbered Copy)
                if (replaceFileId == null && !allowDuplicateCopy) {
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
                        DocumentFormat.XLSX -> extractedPages.addAll(MultiFormatDocumentExtractor.extractXlsxPages(copied.localFile))
                        DocumentFormat.EPUB -> extractedPages.addAll(MultiFormatDocumentExtractor.extractEpubPages(copied.localFile))
                        DocumentFormat.TXT -> extractedPages.addAll(MultiFormatDocumentExtractor.extractTxtPages(copied.localFile))
                        DocumentFormat.IMAGE -> {
                            var imgText = ""
                            var hasDiag = true
                            if (!isOnline) {
                                val bmp = MultiFormatDocumentExtractor.decodeSampledImageBitmap(copied.localFile, 1280)
                                if (bmp != null) try {
                                    imgText = recognizeLatinOnDevice(bmp).orEmpty()
                                    anyOcr = imgText.isNotBlank()
                                } finally { bmp.recycle() }
                            } else {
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
                                        val (ocrText, diagFound) = aiService.ocrAndAnalyzePage(
                                            bitmap = bmp,
                                            fileName = displayName,
                                            pageNumber = 1,
                                            language = language,
                                            selectedModel = selectedModel,
                                            timeoutMs = 28_000L
                                        )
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
                            DocumentFormat.DOCX, DocumentFormat.PPTX, DocumentFormat.XLSX, DocumentFormat.TXT -> "OFFICE"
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
                        var anyOcrApplied = false

                        // Only run Vision OCR on changed/new genuinely scanned pages (up to 4 per import pass)
                        val pagesNeedingOcr = drafts.filter {
                            it.needsVisionOcr && it.pageNumber in diff.changedOrNewPageNumbers
                        }.take(4)
                        val ocrSet = pagesNeedingOcr.map { it.pageNumber }.toSet()
                        var ocrCircuitBroken = false
                        var consecutiveOcrErrors = 0

                        for (draft in drafts) {
                            currentCoroutineContext().ensureActive()
                            val existingPage = existingByNum[draft.pageNumber]
                            if (draft.pageNumber !in diff.changedOrNewPageNumbers && existingPage != null) {
                                if (existingPage.hasDiagramOrImage) diagramPageNums.add(existingPage.pageNumber)
                                if (existingPage.ocrProcessed) anyOcrApplied = true
                                allFinalPages.add(existingPage)
                                continue
                            }

                            var pageText = draft.text
                            var hasDiagram = draft.hasDiagramOrImage
                            var ocrDone = false

                            val qualityReport = draft.qualityReport
                            val recommendedWidth = qualityReport?.recommendedOcrWidthPx ?: 1280
                            var ocrConfidence = 0

                            if (draft.pageNumber in ocrSet && !isOnline) {
                                val bitmap = pageRenderer.renderPageBitmap(copied.localFile, draft.pageNumber - 1,
                                    targetWidthPx = recommendedWidth, useCache = false)
                                if (bitmap != null) try {
                                    val text = recognizeLatinOnDevice(bitmap)
                                    if (text != null) {
                                        val quality = PageExtractionQualityEvaluator.evaluateOcrOutput(
                                            ocrText = text, nativeFallbackText = draft.text,
                                            hadEquationOrTableHint = qualityReport?.hasEquationSignals == true || qualityReport?.hasTableSignals == true)
                                        if (!quality.needsManualReview && !quality.shouldEscalateToStrongerModel) {
                                            pageText = PageExtractionQualityEvaluator.mergeNativeAndOcrText(draft.text, text)
                                            ocrDone = true
                                            ocrConfidence = quality.confidenceScore
                                            anyOcrApplied = true
                                        }
                                    }
                                } finally { bitmap.recycle() }
                            }
                            if (draft.pageNumber in ocrSet && isOnline && !ocrCircuitBroken) {
                                onProgress(
                                    IngestionProgress(
                                        currentFileIndex = index + 1,
                                        totalFiles = uris.size,
                                        currentFileName = "$displayName (p.${draft.pageNumber})",
                                        stage = IngestionStage.VISION_OCR,
                                        fraction = (baseFraction + stepSize * 0.68f).coerceIn(0f, 0.99f),
                                        failedFiles = failed.toList()
                                    )
                                )
                                val bitmap = pageRenderer.renderPageBitmap(
                                    copied.localFile,
                                    draft.pageNumber - 1,
                                    targetWidthPx = recommendedWidth,
                                    useCache = false
                                )
                                if (bitmap != null) {
                                    try {
                                        val docFp = fileHash.ifBlank { copied.fileId }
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
                                            if (cachedOcr.hasDiagram) hasDiagram = true
                                        } else {
                                            val (ocrText, diagramFound) = aiService.ocrAndAnalyzePage(
                                                bitmap = bitmap,
                                                fileName = displayName,
                                                pageNumber = draft.pageNumber,
                                                language = language,
                                                selectedModel = selectedModel,
                                                timeoutMs = 26_000L,
                                                adaptiveWidthPx = recommendedWidth,
                                                isEscalationPass = false,
                                                auditContext = AiCallAuditContext(
                                                    documentId = copied.fileId,
                                                    documentFingerprint = docFp,
                                                    stage = "VISION_OCR_IMPORT",
                                                    pageNumbersCsv = draft.pageNumber.toString()
                                                )
                                            )
                                            if (ocrText.isNotBlank()) {
                                                val verification = PageExtractionQualityEvaluator.evaluateOcrOutput(
                                                    ocrText = ocrText,
                                                    nativeFallbackText = draft.text,
                                                    hadEquationOrTableHint = qualityReport?.let { it.hasEquationSignals || it.hasTableSignals } == true
                                                )
                                                pageText = PageExtractionQualityEvaluator.mergeNativeAndOcrText(draft.text, ocrText)
                                                ocrDone = true
                                                ocrConfidence = verification.confidenceScore
                                                anyOcrApplied = true
                                                anyAutoOcrSucceeded = true
                                                consecutiveOcrErrors = 0
                                                if (diagramFound) hasDiagram = true
                                                docIntelligenceDao?.upsertOcrCache(
                                                    OcrResultCacheEntity(
                                                        cacheKey = cacheKey,
                                                        documentFingerprint = docFp,
                                                        pageNumber = draft.pageNumber,
                                                        imageFingerprint = imgFp,
                                                        ocrModel = GeminiThinkingConfigResolver.routeOcrModel(selectedModel, false).modelId,
                                                        ocrConfigKey = "w$recommendedWidth:${language.code}",
                                                        processingVersion = ProcessingPipelineVersion.CURRENT,
                                                        extractedText = ocrText,
                                                        hasDiagram = hasDiagram,
                                                        ocrConfidence = verification.confidenceScore,
                                                        qualityWarningsJson = DocumentStructureExtractor.encodeStringList(verification.warnings),
                                                        updatedAtMillis = System.currentTimeMillis()
                                                    )
                                                )
                                            }
                                            if (diagramFound) hasDiagram = true
                                        }
                                    } catch (e: TimeoutCancellationException) {
                                        lastAutoOcrError = e
                                        consecutiveOcrErrors++
                                        if (consecutiveOcrErrors >= 2) ocrCircuitBroken = true
                                        Log.w(INGEST_TAG, "Auto Vision OCR timed out for $displayName p.${draft.pageNumber}", e)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        lastAutoOcrError = e
                                        consecutiveOcrErrors++
                                        if (StudyErrorFormatter.isAuthOrAppCheckError(e) || consecutiveOcrErrors >= 2) {
                                            ocrCircuitBroken = true
                                        }
                                        Log.w(INGEST_TAG, "Auto Vision OCR skipped for $displayName p.${draft.pageNumber}", e)
                                    } finally {
                                        bitmap.recycle()
                                    }
                                }
                            }

                            if (hasDiagram) diagramPageNums.add(draft.pageNumber)

                            val finalPageHash = ContentHashUtil.computePageHash(
                                pageNumber = draft.pageNumber,
                                extractedText = pageText,
                                headings = draft.headings,
                                hasDiagramOrImage = hasDiagram,
                                extraVisualFingerprint = if (!ocrDone && draft.needsVisionOcr) "$fileHash:${draft.pageNumber}" else ""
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
                                val needsOcr = DocumentStructureExtractor.pageNeedsVisionOcr(p)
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
                                    extractionMethod = if (p.ocrProcessed) "VISION_OCR" else (d?.extractionMethod ?: "PDFBOX"),
                                    extractionQualityScore = d?.qualityReport?.qualityScore ?: if (needsOcr) 20 else 90,
                                    status = if (needsOcr) "PENDING" else "COMPLETED",
                                    processCount = 1,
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

        return IngestionSummary(
            succeededCount = succeeded,
            totalPagesAdded = totalPagesAdded,
            failedFiles = failed,
            ocrFailure = if (!anyAutoOcrSucceeded) lastAutoOcrError else null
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
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_1_FLASH_LITE,
        bypassCache: Boolean = false
    ): String {
        val file = File(pdfFile.localPath)
        if (!file.exists()) {
            throw IllegalStateException("Source document file is missing on disk.")
        }
        val existingPage = localDao.getPage(pdfFile.id, pageNumber)
        val existingNativeText = existingPage?.extractedText.orEmpty()
        val nativeQuality = PageExtractionQualityEvaluator.evaluateNativeExtraction(
            pageNumber = pageNumber,
            extractedText = existingNativeText,
            hasVisualGraphics = existingPage?.hasDiagramOrImage ?: true,
            extractionMethod = "STORED"
        )
        val adaptiveWidth = if (pdfFile.docFormat.equals("IMAGE", ignoreCase = true)) {
            1440
        } else {
            nativeQuality.recommendedOcrWidthPx.coerceIn(1088, 1440)
        }
        val hadEquationOrTableHint = nativeQuality.hasEquationSignals || nativeQuality.hasTableSignals

        val bitmap = if (pdfFile.docFormat.equals("IMAGE", ignoreCase = true)) {
            MultiFormatDocumentExtractor.decodeSampledImageBitmap(file, adaptiveWidth)
        } else {
            pageRenderer.renderPageBitmap(file, pageNumber - 1, targetWidthPx = adaptiveWidth, useCache = false)
        } ?: throw IllegalStateException("Could not render page or image for Vision OCR.")

        val docFingerprint = pdfFile.contentHash.ifBlank { pdfFile.id }
        val existingCheckpoint = docIntelligenceDao?.getPageCheckpoint(pdfFile.id, pageNumber)

        return try {
            val imageFingerprint = computeBitmapFingerprint(bitmap, pageNumber)
            val cacheKey = buildOcrCacheKey(docFingerprint, pageNumber, imageFingerprint, language)

            val cachedEntry = if (!bypassCache) {
                docIntelligenceDao?.getOcrCacheByKey(cacheKey)
            } else null

            val chosenOcrText: String
            val hasDiagram: Boolean
            val ocrConfidence: Int
            val ocrModelUsed: String
            val needsReview: Boolean
            val wasCacheHit: Boolean

            if (cachedEntry != null && cachedEntry.extractedText.isNotBlank()) {
                chosenOcrText = cachedEntry.extractedText.trim()
                hasDiagram = cachedEntry.hasDiagram
                ocrConfidence = cachedEntry.ocrConfidence.coerceAtLeast(80)
                ocrModelUsed = "${cachedEntry.ocrModel} (cache)"
                needsReview = false
                wasCacheHit = true
            } else {
                wasCacheHit = false
                // The bundled recognizer handles Latin script. Keep equations, tables and
                // ambiguous scans on the verified vision path instead of losing content.
                val localText = if (bypassCache) null else recognizeLatinOnDevice(bitmap)
                val accepted = localText?.takeIf { candidate ->
                    !hadEquationOrTableHint && candidate.count(Char::isLetter) >= 80 &&
                        !PageExtractionQualityEvaluator.evaluateOcrOutput(
                            ocrText = candidate, nativeFallbackText = existingNativeText,
                            hadEquationOrTableHint = false
                        ).let { it.shouldEscalateToStrongerModel || it.needsManualReview }
                }
                var localOcr = accepted != null
                val primaryResult = if (accepted != null) accepted to (existingPage?.hasDiagramOrImage ?: true) else try {
                    aiService.ocrAndAnalyzePage(
                        bitmap = bitmap,
                        fileName = pdfFile.displayName,
                        pageNumber = pageNumber,
                        language = language,
                        selectedModel = selectedModel,
                        timeoutMs = 45_000L,
                        adaptiveWidthPx = adaptiveWidth,
                        isEscalationPass = false,
                        auditContext = AiCallAuditContext(
                            documentId = pdfFile.id,
                            documentFingerprint = docFingerprint,
                            stage = "VISION_OCR",
                            pageNumbersCsv = pageNumber.toString()
                        )
                    )
                } catch (failure: Exception) {
                    if (failure is CancellationException || !StudyErrorFormatter.isAuthOrAppCheckError(failure)) throw failure
                    val text = localText ?: throw failure
                    localOcr = true
                    text to (existingPage?.hasDiagramOrImage ?: true)
                }
                var bestText = primaryResult.first.trim()
                var bestDiagram = primaryResult.second
                var verification = PageExtractionQualityEvaluator.evaluateOcrOutput(
                    ocrText = bestText,
                    nativeFallbackText = existingNativeText,
                    hadEquationOrTableHint = hadEquationOrTableHint
                )
                var usedModel = if (localOcr) "MLKIT_LATIN_LOCAL" else GeminiThinkingConfigResolver.routeOcrModel(selectedModel, isEscalationPass = false).modelId

                // Escalate ONLY this single page if post-OCR verification flags poor quality / refusal / missing equations
                if (!localOcr && verification.shouldEscalateToStrongerModel) {
                    Log.i(INGEST_TAG, "Escalating OCR for ${pdfFile.displayName} p.$pageNumber (score=${verification.confidenceScore}): ${verification.warnings.joinToString("; ")}")
                    val highResBitmap = if (!pdfFile.docFormat.equals("IMAGE", ignoreCase = true) && adaptiveWidth < 1440) {
                        pageRenderer.renderPageBitmap(file, pageNumber - 1, targetWidthPx = 1440, useCache = false)
                    } else null
                    try {
                        val escalationResult = aiService.ocrAndAnalyzePage(
                            bitmap = highResBitmap ?: bitmap,
                            fileName = pdfFile.displayName,
                            pageNumber = pageNumber,
                            language = language,
                            selectedModel = selectedModel,
                            timeoutMs = 50_000L,
                            adaptiveWidthPx = 1440,
                            isEscalationPass = true,
                            auditContext = AiCallAuditContext(
                                documentId = pdfFile.id,
                                documentFingerprint = docFingerprint,
                                stage = "OCR_ESCALATION",
                                pageNumbersCsv = pageNumber.toString()
                            )
                        )
                        val escText = escalationResult.first.trim()
                        val escVerification = PageExtractionQualityEvaluator.evaluateOcrOutput(
                            ocrText = escText,
                            nativeFallbackText = existingNativeText,
                            hadEquationOrTableHint = hadEquationOrTableHint
                        )
                        if (escText.isNotEmpty() && escVerification.confidenceScore >= verification.confidenceScore) {
                            bestText = escText
                            bestDiagram = bestDiagram || escalationResult.second
                            verification = escVerification
                            usedModel = GeminiThinkingConfigResolver.routeOcrModel(selectedModel, isEscalationPass = true).modelId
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
                ocrConfidence = verification.confidenceScore
                ocrModelUsed = usedModel
                needsReview = (localOcr && accepted == null) || verification.needsManualReview

                if (!needsReview) docIntelligenceDao?.upsertOcrCache(
                    OcrResultCacheEntity(
                        cacheKey = cacheKey,
                        documentFingerprint = docFingerprint,
                        pageNumber = pageNumber,
                        imageFingerprint = imageFingerprint,
                        ocrModel = usedModel,
                        ocrConfigKey = "w$adaptiveWidth:${language.code}",
                        processingVersion = ProcessingPipelineVersion.CURRENT,
                        extractedText = chosenOcrText,
                        hasDiagram = hasDiagram,
                        ocrConfidence = ocrConfidence,
                        qualityWarningsJson = DocumentStructureExtractor.encodeStringList(verification.warnings),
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
                    extractionMethod = if (ocrModelUsed == "MLKIT_LATIN_LOCAL") "LOCAL_OCR" else if (wasCacheHit) "VISION_OCR_CACHE" else "VISION_OCR",
                    extractionQualityScore = nativeQuality.qualityScore,
                    ocrConfidence = ocrConfidence,
                    modelUsed = ocrModelUsed,
                    status = if (needsReview) "NEEDS_REVIEW" else "COMPLETED",
                    retryCount = existingCheckpoint?.retryCount ?: 0,
                    processCount = (existingCheckpoint?.processCount ?: 0) + if (wasCacheHit) 0 else 1,
                    lastReprocessReason = if (existingCheckpoint != null && !wasCacheHit && existingCheckpoint.processCount > 0) {
                        if (bypassCache) "manual_re_ocr" else "ocr_refresh"
                    } else existingCheckpoint?.lastReprocessReason.orEmpty(),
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

    // Bundled model, no download or external service. Leave unreadable scans pending.
    private suspend fun recognizeLatinOnDevice(bitmap: android.graphics.Bitmap): String? {
        return try {
            val input = com.google.mlkit.vision.common.InputImage.fromBitmap(bitmap, 0)
            val options = com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS
            val reader = com.google.mlkit.vision.text.TextRecognition.getClient(options)
            try {
                val text = reader.process(input).await().text.trim()
                text.takeIf { it.count(Char::isLetter) >= 12 &&
                    !NativePdfTextExtractor.isLowQualityOrGarbledText(it) }
            } finally {
                reader.close()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (unavailable: Exception) {
            null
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
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_1_FLASH_LITE,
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
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_1_FLASH_LITE,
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
     * Computes a truthful extraction completeness report across all files and pages of a subject,
     * explicitly listing any pages that could not be extracted or contain garbled CID/placeholder text.
     */
    suspend fun computeExtractionReport(subjectId: String): MaterialExtractionReportEntity {
        val files = localDao.getPdfFiles(subjectId)
        val pages = localDao.getPagesForSubject(subjectId)
        val totalPages = pages.size
        var extractedTextPages = 0
        var ocrPages = 0
        val unextractableArr = JSONArray()

        for (page in pages) {
            val trimmed = page.extractedText.trim()
            val cleanLen = trimmed.length
            if (page.ocrProcessed) {
                ocrPages++
            }
            val isPlaceholder = trimmed.startsWith("Image document:", ignoreCase = true)
            val isGarbled = cleanLen >= 45 && NativePdfTextExtractor.isLowQualityOrGarbledText(trimmed)
            if (cleanLen >= 25 && !isPlaceholder && !isGarbled) {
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
