package com.example.domain.office

import com.example.core.PerformanceMonitor
import com.example.data.local.PdfFileEntity
import com.example.domain.pdf.DocumentFormat
import com.example.domain.pdf.MultiFormatDocumentExtractor
import com.example.domain.pdf.PdfPageRenderer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Lightweight, bounded, cancellable background document preparation scheduler.
 *
 * Strategy:
 * - Never blocks the first usable frame or eagerly decodes every page of a document.
 * - Prioritizes the currently selected file's likely next view, then the top recent files.
 * - Caps preparation per context switch to at most [MAX_PDF_THUMBNAILS_PER_BATCH] PDF page-1
 *   thumbnails + page-count checks and [MAX_OFFICE_FILES_PER_BATCH] Office/TXT warm-ups.
 * - Cancels obsolete preparation immediately when the user switches subjects or documents.
 */
class DocumentPreparationScheduler(
    private val scope: CoroutineScope,
    private val pageRenderer: PdfPageRenderer,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    @Volatile
    private var activePrepJob: Job? = null

    @Volatile
    private var lastContextKey: String? = null

    fun scheduleSubjectPreparation(
        subjectId: String,
        files: List<PdfFileEntity>,
        excludeFileId: String? = null,
        initialDelayMs: Long = 350L
    ) {
        if (subjectId.isBlank() || files.isEmpty()) return
        val signature = "$subjectId|${excludeFileId.orEmpty()}|${files.size}"
        if (signature == lastContextKey && activePrepJob?.isActive == true) return
        lastContextKey = signature

        activePrepJob?.cancel()
        val prioritized = files
            .filter { it.id != excludeFileId && it.localPath.isNotBlank() && !it.isTrashed }
            .sortedWith(compareByDescending<PdfFileEntity> { it.lastReadPage > 1 }.thenByDescending { it.addedAtMillis })

        if (prioritized.isEmpty()) return

        activePrepJob = scope.launch(ioDispatcher) {
            try {
                if (initialDelayMs > 0L) delay(initialDelayMs)
                ensureActive()

                val startNs = System.nanoTime()
                var preparedPdfs = 0
                var preparedOffice = 0

                for (entity in prioritized) {
                    ensureActive()
                    if (preparedPdfs >= MAX_PDF_THUMBNAILS_PER_BATCH && preparedOffice >= MAX_OFFICE_FILES_PER_BATCH) {
                        break
                    }
                    val file = File(entity.localPath)
                    if (!file.exists() || file.length() <= 0L) continue

                    when (DocumentFormat.fromStored(entity.docFormat)) {
                        DocumentFormat.PDF -> {
                            if (preparedPdfs < MAX_PDF_THUMBNAILS_PER_BATCH) {
                                // Lightweight page-1 thumbnail warm-up only (never eager full-doc decode)
                                pageRenderer.renderThumbnailBitmap(file, maxWidthPx = 280)
                                preparedPdfs++
                            }
                        }
                        DocumentFormat.DOCX -> {
                            if (preparedOffice < MAX_OFFICE_FILES_PER_BATCH &&
                                file.length() <= MAX_WARMUP_OFFICE_BYTES &&
                                OfficeDocumentCache.peekDocx(file) == null
                            ) {
                                DocxVisualParser.parse(file, useCache = true)
                                preparedOffice++
                            }
                        }
                        DocumentFormat.PPTX -> {
                            if (preparedOffice < MAX_OFFICE_FILES_PER_BATCH &&
                                file.length() <= MAX_WARMUP_OFFICE_BYTES &&
                                OfficeDocumentCache.peekPptx(file) == null
                            ) {
                                PptxVisualParser.parse(file, useCache = true)
                                preparedOffice++
                            }
                        }
                        DocumentFormat.XLSX -> {
                            if (preparedOffice < MAX_OFFICE_FILES_PER_BATCH &&
                                file.length() <= MAX_WARMUP_OFFICE_BYTES &&
                                OfficeDocumentCache.peekXlsx(file) == null
                            ) {
                                XlsxVisualParser.parse(file, useCache = true)
                                preparedOffice++
                            }
                        }
                        DocumentFormat.TXT -> {
                            if (preparedOffice < MAX_OFFICE_FILES_PER_BATCH &&
                                file.length() <= MAX_WARMUP_TXT_BYTES &&
                                OfficeDocumentCache.peekTxt(file) == null
                            ) {
                                val text = withContext(ioDispatcher) {
                                    MultiFormatDocumentExtractor.readTextPreservingEncoding(file)
                                }
                                OfficeDocumentCache.putTxt(file, text)
                                preparedOffice++
                            }
                        }
                        DocumentFormat.IMAGE -> {
                            if (preparedOffice < MAX_OFFICE_FILES_PER_BATCH) {
                                MultiFormatDocumentExtractor.readImageMetadata(file)
                                preparedOffice++
                            }
                        }
                        DocumentFormat.EPUB -> Unit
                    }
                }

                if (preparedPdfs > 0 || preparedOffice > 0) {
                    PerformanceMonitor.recordCategoryMs(
                        "doc_prepare_batch",
                        (System.nanoTime() - startNs) / 1_000_000L,
                        slowThresholdMs = 900L
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Best-effort warm-up must never crash the app
            }
        }
    }

    fun cancelAll() {
        activePrepJob?.cancel()
        activePrepJob = null
        lastContextKey = null
    }

    companion object {
        const val MAX_PDF_THUMBNAILS_PER_BATCH = 4
        const val MAX_OFFICE_FILES_PER_BATCH = 2
        const val MAX_WARMUP_OFFICE_BYTES = 12L * 1024L * 1024L
        const val MAX_WARMUP_TXT_BYTES = 1L * 1024L * 1024L
    }
}
