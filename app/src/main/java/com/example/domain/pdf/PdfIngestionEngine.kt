package com.example.domain.pdf

import android.net.Uri
import android.util.Log
import com.example.core.AppLanguage
import com.example.core.StudyErrorFormatter
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.StudyAiService
import com.example.data.local.MaterialExtractionReportEntity
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.PdfStorageManager
import com.example.data.local.StudyLocalDao
import com.example.domain.ai.ContentHashUtil
import com.example.domain.ai.IncrementalPageDiffer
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
    private val aiService: StudyAiService
) {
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
        val existingFiles = localDao.getPdfFiles(subjectId)
        var nextOrder = (existingFiles.maxOfOrNull { it.sortOrder } ?: -1) + 1
        val failed = mutableListOf<Pair<String, String>>()
        var succeeded = 0
        var totalPagesAdded = 0
        var lastAutoOcrError: Throwable? = null
        var anyAutoOcrSucceeded = false

        uris.forEachIndexed { index, uri ->
            currentCoroutineContext().ensureActive()
            val baseFraction = index.toFloat() / uris.size.coerceAtLeast(1)
            val stepSize = 1f / uris.size.coerceAtLeast(1)
            var displayName = "PDF #${index + 1}"

            try {
                onProgress(
                    IngestionProgress(
                        currentFileIndex = index + 1,
                        totalFiles = uris.size,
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
                        totalFiles = uris.size,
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
                            totalFiles = uris.size,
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
                            if (isOnline) {
                                onProgress(
                                    IngestionProgress(
                                        currentFileIndex = index + 1,
                                        totalFiles = uris.size,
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
                    localDao.upsertPdfFile(
                        PdfFileEntity(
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
                    )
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
                                totalFiles = uris.size,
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
                        }.take(if (isOnline) 4 else 0)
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
                                    targetWidthPx = 1152
                                )
                                if (bitmap != null) {
                                    try {
                                        val (ocrText, diagramFound) = aiService.ocrAndAnalyzePage(
                                            bitmap = bitmap,
                                            fileName = displayName,
                                            pageNumber = draft.pageNumber,
                                            language = language,
                                            selectedModel = selectedModel,
                                            timeoutMs = 26_000L
                                        )
                                        if (ocrText.isNotBlank()) {
                                            pageText = ocrText
                                            ocrDone = true
                                            anyOcrApplied = true
                                            anyAutoOcrSucceeded = true
                                            consecutiveOcrErrors = 0
                                        }
                                        if (diagramFound) hasDiagram = true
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
                                pageHash = draftHashes[draft.pageNumber].orEmpty()
                            )
                            changedFinalPages.add(entity)
                            allFinalPages.add(entity)
                        }

                        onProgress(
                            IngestionProgress(
                                currentFileIndex = index + 1,
                                totalFiles = uris.size,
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

                        localDao.upsertPdfFile(
                            PdfFileEntity(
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
                        )
                        if (changedFinalPages.isNotEmpty()) {
                            localDao.insertPages(changedFinalPages)
                        }
                        if (changedChunks.isNotEmpty()) {
                            localDao.insertChunks(changedChunks)
                        }

                        succeeded++
                        totalPagesAdded += pageCount
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed.add(displayName to (e.localizedMessage ?: "CORRUPTED"))
            }
        }

        onProgress(
            IngestionProgress(
                currentFileIndex = uris.size,
                totalFiles = uris.size,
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
     * Runs Gemini Vision OCR on a specific PDF page or image on demand and updates Room chunks immediately.
     */
    suspend fun runVisionOcrForSinglePage(
        pdfFile: PdfFileEntity,
        pageNumber: Int,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH
    ): String {
        val file = File(pdfFile.localPath)
        if (!file.exists()) {
            throw IllegalStateException("Source document file is missing on disk.")
        }
        val bitmap = if (pdfFile.docFormat.equals("IMAGE", ignoreCase = true)) {
            MultiFormatDocumentExtractor.decodeSampledImageBitmap(file, 1440)
        } else {
            pageRenderer.renderPageBitmap(file, pageNumber - 1, targetWidthPx = 1280)
        } ?: throw IllegalStateException("Could not render page or image for Vision OCR.")

        return try {
            val (ocrText, hasDiagram) = aiService.ocrAndAnalyzePage(
                bitmap = bitmap,
                fileName = pdfFile.displayName,
                pageNumber = pageNumber,
                language = language,
                selectedModel = selectedModel,
                timeoutMs = 45_000L
            )
            val cleanOcrText = ocrText.trim()
            if (cleanOcrText.isEmpty()) {
                throw IllegalStateException("Vision OCR returned empty text for ${pdfFile.displayName} p.$pageNumber.")
            }

            val existingPage = localDao.getPage(pdfFile.id, pageNumber)
            if (existingPage != null) {
                localDao.updatePageText(
                    pdfFileId = pdfFile.id,
                    pageNumber = pageNumber,
                    text = cleanOcrText,
                    ocrProcessed = true,
                    hasDiagram = hasDiagram
                )
            } else {
                localDao.insertPages(
                    listOf(
                        PdfPageEntity(
                            subjectId = pdfFile.subjectId,
                            pdfFileId = pdfFile.id,
                            fileName = pdfFile.displayName,
                            pageNumber = pageNumber,
                            extractedText = cleanOcrText,
                            headings = "",
                            hasDiagramOrImage = hasDiagram,
                            ocrProcessed = true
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
                pageText = cleanOcrText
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
            cleanOcrText
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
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
        val pages = localDao.getPagesForSubject(subjectId)
        val pendingPages = pages.filter { p ->
            !p.ocrProcessed &&
                NativePdfTextExtractor.isLowQualityOrGarbledText(p.extractedText) &&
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
        val lastError: Throwable? = null
    )

    /**
     * Runs one fast, bounded-parallel (3 concurrent workers) resumable Vision OCR wave on pending
     * scanned / image-heavy / garbled pages belonging specifically to [pdfFile].
     * First self-heals any missing page rows so 100% of pages `1..pageCount` are covered.
     */
    suspend fun runVisionOcrForDocumentPendingPages(
        pdfFile: PdfFileEntity,
        language: AppLanguage,
        selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH,
        maxPages: Int = 9,
        maxConcurrency: Int = 3,
        onPageProgress: (processedInWave: Int, waveTotal: Int, pageNumber: Int, totalRemainingBeforeWave: Int) -> Unit = { _, _, _, _ -> }
    ): DocumentOcrWaveResult {
        val docPages = ensureAllPdfPageRowsExist(pdfFile)
        val allPending = docPages.filter { p -> DocumentStructureExtractor.pageNeedsVisionOcr(p) }
        if (allPending.isEmpty()) {
            return DocumentOcrWaveResult(processedPages = 0, remainingPendingPages = 0)
        }

        val wave = allPending.take(maxPages.coerceAtLeast(1))
        val processedCount = AtomicInteger(0)
        val completedOrTried = AtomicInteger(0)
        val consecutiveErrors = AtomicInteger(0)
        val fatalAuthError = AtomicBoolean(false)
        val lastError = AtomicReference<Throwable?>(null)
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
                                consecutiveErrors.incrementAndGet()
                                Log.w(INGEST_TAG, "Document OCR wave timed out for ${pdfFile.displayName} p.${page.pageNumber}", e)
                            } else {
                                throw e
                            }
                        } catch (e: Exception) {
                            lastError.set(e)
                            consecutiveErrors.incrementAndGet()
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
        val remaining = (allPending.size - done).coerceAtLeast(0)
        return DocumentOcrWaveResult(
            processedPages = done,
            remainingPendingPages = remaining,
            lastError = lastError.get()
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
