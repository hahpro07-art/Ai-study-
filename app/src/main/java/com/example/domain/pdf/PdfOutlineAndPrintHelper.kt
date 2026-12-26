package com.example.domain.pdf

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class PdfOutlineEntry(
    val title: String,
    val pageNumber: Int, // 1-based
    val depth: Int = 0
)

/**
 * Extracts embedded PDF Table of Contents / Outline entries via PDFBox without loading page bitmaps.
 */
object PdfOutlineExtractor {
    suspend fun extractOutline(pdfFile: File?, maxEntries: Int = 250): List<PdfOutlineEntry> =
        withContext(Dispatchers.IO) {
            if (pdfFile == null || !pdfFile.exists() || pdfFile.length() == 0L) return@withContext emptyList()
            runCatching {
                PDDocument.load(pdfFile).use { doc ->
                    val root = doc.documentCatalog?.documentOutline ?: return@use emptyList()
                    val totalPages = doc.numberOfPages
                    val results = mutableListOf<PdfOutlineEntry>()
                    fun walk(item: PDOutlineItem?, depth: Int) {
                        var current = item
                        while (current != null && results.size < maxEntries) {
                            val title = current.title?.trim().orEmpty()
                            val dest = runCatching { current.findDestinationPage(doc) }.getOrNull()
                            val pageIdx = when {
                                dest != null -> doc.pages.indexOf(dest)
                                current.destination is PDPageDestination -> {
                                    (current.destination as PDPageDestination).retrievePageNumber()
                                }
                                else -> -1
                            }
                            if (title.isNotBlank() && pageIdx in 0 until totalPages) {
                                results.add(PdfOutlineEntry(title = title, pageNumber = pageIdx + 1, depth = depth.coerceAtMost(4)))
                            }
                            if (current.hasChildren()) {
                                walk(current.firstChild, depth + 1)
                            }
                            current = current.nextSibling
                        }
                    }
                    walk(root.firstChild, 0)
                    results
                }
            }.getOrDefault(emptyList())
        }
}

/**
 * Pure Kotlin helper for recently visited PDF pages (MRU, deduplicated).
 */
object PdfReadingHistoryTracker {
    fun recordVisit(currentHistory: List<Int>, pageNumber: Int, maxSize: Int = 10): List<Int> {
        if (pageNumber <= 0) return currentHistory
        return (listOf(pageNumber) + currentHistory.filterNot { it == pageNumber }).take(maxSize)
    }
}

/**
 * Pure Kotlin helper for Two-Page Spread indexing (cover page solo, then pairs (2,3), (4,5), ...).
 */
object PdfSpreadCalculator {
    fun buildSpreads(totalPages: Int): List<Pair<Int, Int?>> {
        val safeTotal = totalPages.coerceAtLeast(1)
        val spreads = mutableListOf<Pair<Int, Int?>>()
        spreads.add(1 to null)
        var p = 2
        while (p <= safeTotal) {
            val right = if (p + 1 <= safeTotal) p + 1 else null
            spreads.add(p to right)
            p += 2
        }
        return spreads
    }

    fun spreadIndexForPage(pageNumber: Int, totalPages: Int): Int {
        val safePage = pageNumber.coerceIn(1, totalPages.coerceAtLeast(1))
        if (safePage == 1) return 0
        return 1 + (safePage - 2) / 2
    }
}

/**
 * Secure PDF Share (via FileProvider) and Print (via Android PrintManager) utilities.
 */
object PdfPrintAndShareHelper {

    fun shareDocumentFile(
        context: Context,
        file: File,
        displayName: String,
        mimeType: String = "application/pdf"
    ): Boolean {
        if (!file.exists()) return false
        return runCatching {
            val authority = "${context.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(context, authority, file,
                displayName.substringAfterLast('/').substringAfterLast('\\').ifBlank { file.name })
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, displayName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, displayName).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun printPdfFile(
        context: Context,
        file: File,
        jobName: String
    ): Boolean {
        if (!file.exists()) return false
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return false
        return runCatching {
            val adapter = object : PrintDocumentAdapter() {
                override fun onLayout(
                    oldAttributes: PrintAttributes?,
                    newAttributes: PrintAttributes?,
                    cancellationSignal: CancellationSignal?,
                    callback: LayoutResultCallback?,
                    extras: Bundle?
                ) {
                    if (cancellationSignal?.isCanceled == true) {
                        callback?.onLayoutCancelled()
                        return
                    }
                    val info = PrintDocumentInfo.Builder(jobName.ifBlank { file.name })
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                        .build()
                    callback?.onLayoutFinished(info, true)
                }

                override fun onWrite(
                    pages: Array<out PageRange>?,
                    destination: ParcelFileDescriptor?,
                    cancellationSignal: CancellationSignal?,
                    callback: WriteResultCallback?
                ) {
                    if (destination == null) {
                        callback?.onWriteFailed("Missing output descriptor")
                        return
                    }
                    // PrintManager calls onWrite on the main thread. Large documents must not
                    // block input while their data is copied to the print spooler.
                    Thread({
                        val main = android.os.Handler(android.os.Looper.getMainLooper())
                        try {
                            var cancelled = false
                            FileInputStream(file).use { input ->
                                FileOutputStream(destination.fileDescriptor).use { output ->
                                    val buf = ByteArray(64 * 1024)
                                    while (true) {
                                        if (cancellationSignal?.isCanceled == true) {
                                            cancelled = true
                                            break
                                        }
                                        val read = input.read(buf)
                                        if (read <= 0) break
                                        output.write(buf, 0, read)
                                    }
                                }
                            }
                            main.post {
                                if (cancelled || cancellationSignal?.isCanceled == true) callback?.onWriteCancelled()
                                else callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                            }
                        } catch (e: Exception) {
                            main.post { callback?.onWriteFailed(e.localizedMessage ?: "Print error") }
                        }
                    }, "document-print-writer").start()
                }
            }
            printManager.print(jobName.ifBlank { file.name }, adapter, null)
            true
        }.getOrDefault(false)
    }
}
