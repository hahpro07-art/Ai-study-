package com.example.domain.office

import android.graphics.Bitmap
import com.example.core.PerformanceMonitor
import java.io.File
import java.util.LinkedHashMap

/**
 * Thread-safe, byte-budgeted LRU cache for parsed Office documents (DOCX, PPTX, XLSX),
 * decoded plain-text files, and rendered offline HTML payloads.
 *
 * Cache keys ALWAYS incorporate canonical path, lastModified timestamp, and file length so
 * modified or replaced files are automatically invalidated and stale content is never served.
 */
object OfficeDocumentCache {

    private data class CacheEntry<T>(
        val key: String,
        val value: T,
        val sizeBytes: Long
    )

    private val lock = Any()

    @Volatile
    private var maxBudgetBytes: Long = defaultBudgetBytes()

    private var currentBytes: Long = 0L

    private val docxCache = LinkedHashMap<String, CacheEntry<DocxDocument>>(6, 0.75f, true)
    private val pptxCache = LinkedHashMap<String, CacheEntry<PptxPresentation>>(6, 0.75f, true)
    private val xlsxCache = LinkedHashMap<String, CacheEntry<XlsxWorkbook>>(6, 0.75f, true)
    private val txtCache = LinkedHashMap<String, CacheEntry<String>>(6, 0.75f, true)
    private val htmlCache = LinkedHashMap<String, CacheEntry<String>>(8, 0.75f, true)

    fun defaultBudgetBytes(): Long {
        val maxHeap = runCatching { Runtime.getRuntime().maxMemory() }.getOrDefault(256L * 1024L * 1024L)
        return (maxHeap / 8L).coerceIn(12L * 1024L * 1024L, 48L * 1024L * 1024L)
    }

    fun setMemoryBudgetBytes(budgetBytes: Long) {
        synchronized(lock) {
            maxBudgetBytes = budgetBytes.coerceAtLeast(2L * 1024L * 1024L)
            trimToBytesLocked(maxBudgetBytes)
        }
    }

    fun versionKey(file: File): String {
        val path = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        val mod = runCatching { file.lastModified() }.getOrDefault(0L)
        val len = runCatching { file.length() }.getOrDefault(0L)
        return "$path@${mod}_$len"
    }

    private fun pathPrefix(file: File): String {
        val path = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        return "$path@"
    }

    // --- DOCX ---

    fun getDocx(file: File): DocxDocument? {
        val key = versionKey(file)
        synchronized(lock) {
            val entry = docxCache[key] ?: run {
                PerformanceMonitor.recordOfficeCacheMiss()
                return null
            }
            if (hasRecycledDocxBitmap(entry.value)) {
                docxCache.remove(key)
                currentBytes = (currentBytes - entry.sizeBytes).coerceAtLeast(0L)
                PerformanceMonitor.recordOfficeCacheMiss()
                return null
            }
            PerformanceMonitor.recordOfficeCacheHit()
            return entry.value
        }
    }

    fun peekDocx(file: File): DocxDocument? {
        val key = versionKey(file)
        synchronized(lock) {
            val entry = docxCache[key] ?: return null
            return if (hasRecycledDocxBitmap(entry.value)) null else entry.value
        }
    }

    fun putDocx(file: File, doc: DocxDocument) {
        if (doc.blocks.isEmpty()) return
        val key = versionKey(file)
        val size = estimateDocxBytes(doc)
        if (size > maxBudgetBytes) return
        synchronized(lock) {
            docxCache.remove(key)?.let { currentBytes = (currentBytes - it.sizeBytes).coerceAtLeast(0L) }
            docxCache[key] = CacheEntry(key, doc, size)
            currentBytes += size
            trimToBytesLocked(maxBudgetBytes)
        }
    }

    // --- PPTX ---

    fun getPptx(file: File): PptxPresentation? {
        val key = versionKey(file)
        synchronized(lock) {
            val entry = pptxCache[key] ?: run {
                PerformanceMonitor.recordOfficeCacheMiss()
                return null
            }
            if (hasRecycledPptxBitmap(entry.value)) {
                pptxCache.remove(key)
                currentBytes = (currentBytes - entry.sizeBytes).coerceAtLeast(0L)
                PerformanceMonitor.recordOfficeCacheMiss()
                return null
            }
            PerformanceMonitor.recordOfficeCacheHit()
            return entry.value
        }
    }

    fun peekPptx(file: File): PptxPresentation? {
        val key = versionKey(file)
        synchronized(lock) {
            val entry = pptxCache[key] ?: return null
            return if (hasRecycledPptxBitmap(entry.value)) null else entry.value
        }
    }

    fun putPptx(file: File, presentation: PptxPresentation) {
        if (presentation.slides.isEmpty()) return
        val key = versionKey(file)
        val size = estimatePptxBytes(presentation)
        if (size > maxBudgetBytes) return
        synchronized(lock) {
            pptxCache.remove(key)?.let { currentBytes = (currentBytes - it.sizeBytes).coerceAtLeast(0L) }
            pptxCache[key] = CacheEntry(key, presentation, size)
            currentBytes += size
            trimToBytesLocked(maxBudgetBytes)
        }
    }

    // --- XLSX ---

    fun getXlsx(file: File): XlsxWorkbook? {
        val key = versionKey(file)
        synchronized(lock) {
            val entry = xlsxCache[key] ?: run {
                PerformanceMonitor.recordOfficeCacheMiss()
                return null
            }
            PerformanceMonitor.recordOfficeCacheHit()
            return entry.value
        }
    }

    fun peekXlsx(file: File): XlsxWorkbook? {
        val key = versionKey(file)
        synchronized(lock) { return xlsxCache[key]?.value }
    }

    fun putXlsx(file: File, workbook: XlsxWorkbook) {
        if (workbook.sheets.isEmpty()) return
        val key = versionKey(file)
        val size = estimateXlsxBytes(workbook)
        if (size > maxBudgetBytes) return
        synchronized(lock) {
            xlsxCache.remove(key)?.let { currentBytes = (currentBytes - it.sizeBytes).coerceAtLeast(0L) }
            xlsxCache[key] = CacheEntry(key, workbook, size)
            currentBytes += size
            trimToBytesLocked(maxBudgetBytes)
        }
    }

    // --- TXT ---

    fun getTxt(file: File): String? {
        val key = versionKey(file)
        synchronized(lock) {
            val entry = txtCache[key] ?: run {
                PerformanceMonitor.recordOfficeCacheMiss()
                return null
            }
            PerformanceMonitor.recordOfficeCacheHit()
            return entry.value
        }
    }

    fun peekTxt(file: File): String? {
        val key = versionKey(file)
        synchronized(lock) { return txtCache[key]?.value }
    }

    fun putTxt(file: File, content: String) {
        // Avoid retaining huge plain-text dumps in memory cache (> 4 MB chars ~= 8 MB UTF-16)
        if (content.length > 2_000_000) return
        val key = versionKey(file)
        val size = (content.length.toLong() * 2L).coerceAtLeast(256L)
        if (size > maxBudgetBytes) return
        synchronized(lock) {
            txtCache.remove(key)?.let { currentBytes = (currentBytes - it.sizeBytes).coerceAtLeast(0L) }
            txtCache[key] = CacheEntry(key, content, size)
            currentBytes += size
            trimToBytesLocked(maxBudgetBytes)
        }
    }

    // --- Rendered HTML cache (avoids repeated Base64 JPEG/PNG re-compression on tab switch) ---

    fun getHtml(htmlKey: String): String? = synchronized(lock) {
        htmlCache[htmlKey]?.value
    }

    fun putHtml(htmlKey: String, html: String) {
        val size = html.length.toLong() * 2L
        if (size > 8L * 1024L * 1024L) return
        synchronized(lock) {
            htmlCache.remove(htmlKey)?.let { currentBytes = (currentBytes - it.sizeBytes).coerceAtLeast(0L) }
            htmlCache[htmlKey] = CacheEntry(htmlKey, html, size)
            currentBytes += size
            trimToBytesLocked(maxBudgetBytes)
        }
    }

    fun invalidateFile(file: File) {
        val prefix = pathPrefix(file)
        synchronized(lock) {
            removeByPrefixLocked(docxCache, prefix)
            removeByPrefixLocked(pptxCache, prefix)
            removeByPrefixLocked(xlsxCache, prefix)
            removeByPrefixLocked(txtCache, prefix)
            removeByPrefixLocked(htmlCache, prefix)
        }
    }

    fun trimMemory(aggressive: Boolean) {
        synchronized(lock) {
            if (aggressive) {
                clearLocked()
            } else {
                // First drop rendered HTML payloads (cheaper to rebuild from cached models)
                val iter = htmlCache.entries.iterator()
                while (iter.hasNext()) {
                    val entry = iter.next().value
                    iter.remove()
                    currentBytes = (currentBytes - entry.sizeBytes).coerceAtLeast(0L)
                }
                trimToBytesLocked((maxBudgetBytes * 0.5f).toLong())
            }
        }
    }

    fun trimToFraction(fraction: Float) {
        val target = (maxBudgetBytes * fraction.coerceIn(0f, 1f)).toLong()
        synchronized(lock) {
            trimToBytesLocked(target)
        }
    }

    fun clear() {
        synchronized(lock) {
            clearLocked()
        }
    }

    fun currentUsageBytes(): Long = synchronized(lock) { currentBytes }

    fun cachedEntryCount(): Int = synchronized(lock) {
        docxCache.size + pptxCache.size + xlsxCache.size + txtCache.size + htmlCache.size
    }

    private fun clearLocked() {
        docxCache.clear()
        pptxCache.clear()
        xlsxCache.clear()
        txtCache.clear()
        htmlCache.clear()
        currentBytes = 0L
    }

    private fun <T> removeByPrefixLocked(map: LinkedHashMap<String, CacheEntry<T>>, prefix: String) {
        val iter = map.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next().value
            if (entry.key.contains(prefix)) {
                iter.remove()
                currentBytes = (currentBytes - entry.sizeBytes).coerceAtLeast(0L)
            }
        }
    }

    private fun trimToBytesLocked(targetBytes: Long) {
        // Evict derived HTML strings first, then parsed TXT/XLSX/DOCX/PPTX in LRU order
        evictOldestUntil(htmlCache, targetBytes)
        evictOldestUntil(txtCache, targetBytes)
        evictOldestUntil(xlsxCache, targetBytes)
        evictOldestUntil(docxCache, targetBytes)
        evictOldestUntil(pptxCache, targetBytes)
    }

    private fun <T> evictOldestUntil(map: LinkedHashMap<String, CacheEntry<T>>, targetBytes: Long) {
        if (currentBytes <= targetBytes) return
        val iter = map.entries.iterator()
        while (currentBytes > targetBytes && iter.hasNext()) {
            val entry = iter.next().value
            iter.remove()
            currentBytes = (currentBytes - entry.sizeBytes).coerceAtLeast(0L)
        }
    }

    private fun estimateBitmapBytes(bitmap: Bitmap): Long {
        val alloc = runCatching { bitmap.allocationByteCount.toLong() }.getOrDefault(0L)
        if (alloc > 0L) return alloc
        val w = runCatching { bitmap.width.toLong() }.getOrDefault(512L)
        val h = runCatching { bitmap.height.toLong() }.getOrDefault(512L)
        return (w * h * 4L).coerceAtLeast(1024L)
    }

    private fun isRecycled(bitmap: Bitmap): Boolean =
        runCatching { bitmap.isRecycled }.getOrDefault(false)

    private fun estimateDocxBytes(doc: DocxDocument): Long {
        var bytes = 4096L
        for (block in doc.blocks) {
            when (block) {
                is DocxBlock.Paragraph -> bytes += block.runs.sumOf { it.text.length.toLong() * 2L } + 128L
                is DocxBlock.Image -> bytes += estimateBitmapBytes(block.bitmap)
                is DocxBlock.Table -> {
                    for (row in block.rows) {
                        for (cell in row) {
                            bytes += cell.paragraphs.sumOf { p -> p.runs.sumOf { it.text.length.toLong() * 2L } + 64L }
                            bytes += cell.images.sumOf { estimateBitmapBytes(it.bitmap) }
                        }
                    }
                }
                is DocxBlock.PageBreak -> bytes += 16L
            }
        }
        return bytes
    }

    private fun hasRecycledDocxBitmap(doc: DocxDocument): Boolean {
        for (block in doc.blocks) {
            when (block) {
                is DocxBlock.Image -> if (isRecycled(block.bitmap)) return true
                is DocxBlock.Table -> {
                    for (row in block.rows) {
                        for (cell in row) {
                            if (cell.images.any { isRecycled(it.bitmap) }) return true
                        }
                    }
                }
                else -> Unit
            }
        }
        return false
    }

    private fun estimatePptxBytes(presentation: PptxPresentation): Long {
        var bytes = 4096L
        for (slide in presentation.slides) {
            slide.background.imageBitmap?.let { bytes += estimateBitmapBytes(it) }
            bytes += slide.speakerNotes.length.toLong() * 2L
            for (el in slide.elements) {
                when (el) {
                    is PptxSlideElement.Image -> bytes += estimateBitmapBytes(el.bitmap)
                    is PptxSlideElement.Shape -> bytes += el.paragraphs.sumOf { p ->
                        p.runs.sumOf { it.text.length.toLong() * 2L } + 64L
                    } + 128L
                    is PptxSlideElement.Table -> bytes += el.rows.sumOf { r ->
                        r.sumOf { c -> c.paragraphs.sumOf { p -> p.runs.sumOf { it.text.length.toLong() * 2L } + 32L } }
                    } + 256L
                    is PptxSlideElement.Chart -> bytes += 512L
                }
            }
        }
        return bytes
    }

    private fun hasRecycledPptxBitmap(presentation: PptxPresentation): Boolean {
        for (slide in presentation.slides) {
            slide.background.imageBitmap?.let { if (isRecycled(it)) return true }
            for (el in slide.elements) {
                if (el is PptxSlideElement.Image && isRecycled(el.bitmap)) return true
            }
        }
        return false
    }

    private fun estimateXlsxBytes(workbook: XlsxWorkbook): Long {
        var bytes = 4096L
        for (sheet in workbook.sheets) {
            bytes += sheet.name.length.toLong() * 2L
            bytes += sheet.cells.size.toLong() * 96L
        }
        return bytes
    }
}
