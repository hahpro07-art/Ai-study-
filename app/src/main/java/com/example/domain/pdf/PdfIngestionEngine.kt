package com.example.domain.pdf

import android.net.Uri
import android.util.Log
import com.example.core.AppLanguage
import com.example.data.ai.StudyAiService
import com.example.data.local.MaterialExtractionReportEntity
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.PdfStorageManager
import com.example.data.local.StudyLocalDao
import com.example.domain.rag.RagRetriever
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import java.io.File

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
    val failedFiles: List<Pair<String, String>>
)

class PdfIngestionEngine(
    private val storageManager: PdfStorageManager,
    private val localDao: StudyLocalDao,
    private val pageRenderer: PdfPageRenderer,
    private val textExtractor: NativePdfTextExtractor,
    private val aiService: StudyAiService
) {
    /**
     * Incrementally ingests one or multiple PDF URIs into a subject without losing
     * previously analyzed files or artifacts. Supports replacing an existing file ID
     * and reuses already-extracted Room pages/chunks if the exact same file is uploaded again.
     */
    suspend fun ingestPdfs(
        subjectId: String,
        uris: List<Uri>,
        isOnline: Boolean,
        language: AppLanguage,
        replaceFileId: String? = null,
        onProgress: (IngestionProgress) -> Unit
    ): IngestionSummary {
        val existingFiles = localDao.getPdfFiles(subjectId)
        var nextOrder = (existingFiles.maxOfOrNull { it.sortOrder } ?: -1) + 1
        val failed = mutableListOf<Pair<String, String>>()
        var succeeded = 0
        var totalPagesAdded = 0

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

                // Fast deduplication: if an identical file (same displayName + fileSizeBytes) is already
                // extracted and READY in this subject (and we are not explicitly replacing a file), reuse it!
                if (replaceFileId == null) {
                    val alreadyIngested = existingFiles.firstOrNull {
                        it.status == "READY" &&
                            it.displayName.equals(displayName, ignoreCase = true) &&
                            it.fileSizeBytes == copied.sizeBytes &&
                            File(it.localPath).exists()
                    }
                    if (alreadyIngested != null) {
                        val existingChunks = localDao.getChunksForFile(alreadyIngested.id)
                        if (existingChunks.isNotEmpty()) {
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
                                            timeoutMs = 15_000L
                                        )
                                        if (ocrText.isNotBlank()) {
                                            imgText = ocrText
                                            anyOcr = true
                                        }
                                        hasDiag = diagFound || true
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        Log.w(INGEST_TAG, "Image OCR skipped for $displayName", e)
                                    } finally {
                                        bmp.recycle()
                                    }
                                }
                            }
                            extractedPages.add(
                                ExtractedDocumentPage(
                                    pageNumber = 1,
                                    text = imgText.ifBlank { "Image document: $displayName" },
                                    headings = displayName,
                                    hasDiagramOrImage = hasDiag
                                )
                            )
                        }
                        DocumentFormat.PDF -> Unit
                    }

                    val finalPages = extractedPages.ifEmpty {
                        listOf(ExtractedDocumentPage(1, "", displayName))
                    }.map { p ->
                        PdfPageEntity(
                            subjectId = subjectId,
                            pdfFileId = copied.fileId,
                            fileName = displayName,
                            pageNumber = p.pageNumber,
                            extractedText = p.text,
                            headings = p.headings,
                            hasDiagramOrImage = p.hasDiagramOrImage,
                            ocrProcessed = anyOcr
                        )
                    }
                    val allChunks = finalPages.flatMap { page ->
                        RagRetriever.chunkPageText(
                            subjectId = subjectId,
                            pdfFileId = copied.fileId,
                            fileName = displayName,
                            pageNumber = page.pageNumber,
                            pageText = page.extractedText
                        )
                    }
                    val existingOrder = if (replaceFileId != null) {
                        existingFiles.firstOrNull { it.id == replaceFileId }?.sortOrder ?: nextOrder++
                    } else {
                        nextOrder++
                    }
                    if (replaceFileId != null) {
                        localDao.deletePagesForFile(replaceFileId)
                        localDao.deleteChunksForFile(replaceFileId)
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
                            ocrApplied = anyOcr,
                            status = "READY",
                            docFormat = copied.format.name
                        )
                    )
                    localDao.insertPages(finalPages)
                    if (allChunks.isNotEmpty()) localDao.insertChunks(allChunks)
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
                        val finalPages = mutableListOf<PdfPageEntity>()
                        val allChunks = mutableListOf<PdfChunkEntity>()
                        val diagramPageNums = mutableListOf<Int>()
                        var anyOcrApplied = false

                        // Only run fast Vision OCR on up to 4 genuinely image-heavy/scanned pages during initial import;
                        // remaining scanned pages can be processed on-demand or during background OCR pass without blocking import.
                        val pagesNeedingOcr = drafts.filter { it.needsVisionOcr }.take(if (isOnline) 4 else 0)
                        val ocrSet = pagesNeedingOcr.map { it.pageNumber }.toSet()
                        var ocrCircuitBroken = false

                        for (draft in drafts) {
                            currentCoroutineContext().ensureActive()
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
                                    targetWidthPx = 840
                                )
                                if (bitmap != null) {
                                    try {
                                        val (ocrText, diagramFound) = aiService.ocrAndAnalyzePage(
                                            bitmap = bitmap,
                                            fileName = displayName,
                                            pageNumber = draft.pageNumber,
                                            language = language,
                                            timeoutMs = 12_000L
                                        )
                                        if (ocrText.isNotBlank()) {
                                            pageText = ocrText
                                            ocrDone = true
                                            anyOcrApplied = true
                                        }
                                        if (diagramFound) hasDiagram = true
                                    } catch (e: TimeoutCancellationException) {
                                        ocrCircuitBroken = true
                                        Log.w(INGEST_TAG, "Auto Vision OCR timed out for $displayName p.${draft.pageNumber}; deferring remaining OCR.", e)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        ocrCircuitBroken = true
                                        Log.w(INGEST_TAG, "Auto Vision OCR skipped for $displayName p.${draft.pageNumber}; deferring remaining OCR.", e)
                                    } finally {
                                        bitmap.recycle()
                                    }
                                }
                            }

                            if (hasDiagram) diagramPageNums.add(draft.pageNumber)

                            finalPages.add(
                                PdfPageEntity(
                                    subjectId = subjectId,
                                    pdfFileId = copied.fileId,
                                    fileName = displayName,
                                    pageNumber = draft.pageNumber,
                                    extractedText = pageText,
                                    headings = draft.headings,
                                    hasDiagramOrImage = hasDiagram,
                                    ocrProcessed = ocrDone
                                )
                            )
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

                        for (page in finalPages) {
                            val chunks = RagRetriever.chunkPageText(
                                subjectId = subjectId,
                                pdfFileId = copied.fileId,
                                fileName = displayName,
                                pageNumber = page.pageNumber,
                                pageText = page.extractedText
                            )
                            allChunks.addAll(chunks)
                        }

                        val existingOrder = if (replaceFileId != null) {
                            existingFiles.firstOrNull { it.id == replaceFileId }?.sortOrder ?: nextOrder++
                        } else {
                            nextOrder++
                        }

                        if (replaceFileId != null) {
                            localDao.deletePagesForFile(replaceFileId)
                            localDao.deleteChunksForFile(replaceFileId)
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
                                docFormat = DocumentFormat.PDF.name
                            )
                        )
                        localDao.insertPages(finalPages)
                        if (allChunks.isNotEmpty()) {
                            localDao.insertChunks(allChunks)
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
            failedFiles = failed
        )
    }

    /**
     * Runs Gemini Vision OCR on a specific PDF page on demand and updates Room chunks immediately.
     */
    suspend fun runVisionOcrForSinglePage(
        pdfFile: PdfFileEntity,
        pageNumber: Int,
        language: AppLanguage
    ): String {
        val file = File(pdfFile.localPath)
        val bitmap = if (pdfFile.docFormat.equals("IMAGE", ignoreCase = true)) {
            MultiFormatDocumentExtractor.decodeSampledImageBitmap(file, 1280)
        } else {
            pageRenderer.renderPageBitmap(file, pageNumber - 1, targetWidthPx = 1024)
        } ?: throw IllegalStateException("Could not render page or image for Vision OCR.")
        return try {
            val (ocrText, hasDiagram) = aiService.ocrAndAnalyzePage(
                bitmap = bitmap,
                fileName = pdfFile.displayName,
                pageNumber = pageNumber,
                language = language,
                timeoutMs = 60_000L
            )
            localDao.updatePageText(
                pdfFileId = pdfFile.id,
                pageNumber = pageNumber,
                text = ocrText,
                ocrProcessed = true,
                hasDiagram = hasDiagram
            )
            localDao.deleteChunksForPage(pdfFile.id, pageNumber)
            val newChunks = RagRetriever.chunkPageText(
                subjectId = pdfFile.subjectId,
                pdfFileId = pdfFile.id,
                fileName = pdfFile.displayName,
                pageNumber = pageNumber,
                pageText = ocrText
            )
            if (newChunks.isNotEmpty()) {
                localDao.insertChunks(newChunks)
            }
            val updatedDiagrams = if (hasDiagram) {
                (pdfFile.diagramPages() + pageNumber).sorted().joinToString(",")
            } else {
                pdfFile.diagramPageNumbersCsv
            }
            localDao.upsertPdfFile(
                pdfFile.copy(ocrApplied = true, diagramPageNumbersCsv = updatedDiagrams)
            )
            ocrText
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Runs resumable Vision OCR across ALL remaining scanned / low-text pages in a subject
     * so long scanned textbooks achieve full material intelligence without silently skipping pages.
     */
    suspend fun runRemainingVisionOcrForSubject(
        subjectId: String,
        language: AppLanguage,
        maxPagesPerPass: Int = 25,
        onProgress: (IngestionProgress) -> Unit
    ): Int {
        val files = localDao.getPdfFiles(subjectId)
        val filesById = files.associateBy { it.id }
        val pages = localDao.getPagesForSubject(subjectId)
        val pendingPages = pages.filter { p ->
            !p.ocrProcessed && p.extractedText.trim().length < 40 && filesById.containsKey(p.pdfFileId)
        }.take(maxPagesPerPass)

        if (pendingPages.isEmpty()) return 0

        var processedCount = 0
        var consecutiveErrors = 0
        pendingPages.forEachIndexed { idx, page ->
            if (consecutiveErrors >= 3) return@forEachIndexed
            val pdfFile = filesById[page.pdfFileId] ?: return@forEachIndexed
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
                runVisionOcrForSinglePage(pdfFile, page.pageNumber, language)
                processedCount++
                consecutiveErrors = 0
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                consecutiveErrors++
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
        return processedCount
    }

    /**
     * Computes a truthful extraction completeness report across all files and pages of a subject,
     * explicitly listing any pages that could not be extracted so the AI Tutor never hallucinates them.
     */
    suspend fun computeExtractionReport(subjectId: String): MaterialExtractionReportEntity {
        val files = localDao.getPdfFiles(subjectId)
        val pages = localDao.getPagesForSubject(subjectId)
        val totalPages = pages.size
        var extractedTextPages = 0
        var ocrPages = 0
        val unextractableArr = JSONArray()

        for (page in pages) {
            val cleanLen = page.extractedText.trim().length
            if (page.ocrProcessed) {
                ocrPages++
            }
            if (cleanLen >= 25) {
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

