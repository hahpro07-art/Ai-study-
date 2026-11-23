package com.example.domain.pdf

import android.net.Uri
import android.util.Log
import com.example.core.AppLanguage
import com.example.data.ai.StudyAiService
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.PdfStorageManager
import com.example.data.local.StudyLocalDao
import com.example.domain.rag.RagRetriever
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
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
     * previously analyzed files or artifacts. Supports replacing an existing file ID.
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
                                            timeoutMs = 30_000L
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

                        val pagesNeedingOcr = drafts.filter { it.needsVisionOcr }.take(if (isOnline) 2 else 0)
                        val ocrSet = pagesNeedingOcr.map { it.pageNumber }.toSet()
                        var consecutiveOcrTimeouts = 0

                        for (draft in drafts) {
                            var pageText = draft.text
                            var hasDiagram = draft.hasDiagramOrImage
                            var ocrDone = false

                            if (draft.pageNumber in ocrSet && isOnline && consecutiveOcrTimeouts < 1) {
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
                                    targetWidthPx = 896
                                )
                                if (bitmap != null) {
                                    try {
                                        val (ocrText, diagramFound) = aiService.ocrAndAnalyzePage(
                                            bitmap = bitmap,
                                            fileName = displayName,
                                            pageNumber = draft.pageNumber,
                                            language = language,
                                            timeoutMs = 20_000L
                                        )
                                        consecutiveOcrTimeouts = 0
                                        if (ocrText.isNotBlank()) {
                                            pageText = ocrText
                                            ocrDone = true
                                            anyOcrApplied = true
                                        }
                                        if (diagramFound) hasDiagram = true
                                    } catch (e: TimeoutCancellationException) {
                                        consecutiveOcrTimeouts++
                                        Log.w(INGEST_TAG, "Auto Vision OCR timed out for $displayName p.${draft.pageNumber}; continuing import.", e)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        Log.w(INGEST_TAG, "Auto Vision OCR skipped for $displayName p.${draft.pageNumber}", e)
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
}
