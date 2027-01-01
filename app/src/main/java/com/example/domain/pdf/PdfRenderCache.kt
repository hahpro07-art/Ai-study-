package com.example.domain.pdf

import android.graphics.Bitmap
import com.example.core.PerformanceMonitor
import java.util.LinkedHashMap

/** Three-page lookahead in either direction, with at most seven display-quality pages. */
internal data class ReaderPageWindow(val fullPages: List<Int>, val previewPages: List<Int>) {
    companion object {
        const val RADIUS = 3
        const val MAX_FULL_PAGES = 7
        const val PREVIEW_WIDTH = 720
        fun around(center: Int, totalPages: Int): ReaderPageWindow {
            if (totalPages <= 0) return ReaderPageWindow(emptyList(), emptyList())
            val current = center.coerceIn(1, totalPages)
            val ordered = buildList {
                add(current)
                for (delta in 1..RADIUS) {
                    if (current + delta <= totalPages) add(current + delta)
                    if (current - delta >= 1) add(current - delta)
                }
            }
            return ReaderPageWindow(ordered.take(MAX_FULL_PAGES), ordered.drop(MAX_FULL_PAGES))
        }
        fun zoomBucket(scale: Float): Float = when {
            scale < 1.25f -> 1f
            scale < 1.75f -> 1.45f
            scale < 2.40f -> 2f
            else -> 2.5f
        }
    }
}

/**
 * Thread-safe LRU Bitmap cache for rendered PDF pages with a configurable memory budget
 * and adaptive zoom-tier resolution quantization.
 *
 * Uses a pure-Kotlin synchronized `LinkedHashMap(16, 0.75f, true)` sized in bytes so it works
 * identically on Android devices and in local JVM unit tests without mocking `android.util.LruCache`.
 */
class PdfRenderCache(
    maxMemoryBytes: Long = defaultCacheBudgetBytes()
) {
    private val lock = Any()

    @Volatile
    var budgetBytes: Long = maxMemoryBytes.coerceAtLeast(8L * 1024L * 1024L)
        private set

    private var currentBytes: Long = 0L

    private data class CacheEntry(
        val key: String,
        val bitmap: Bitmap,
        val sizeBytes: Long,
        val widthPx: Int,
        val heightPx: Int,
        val fileKey: String,
        val pageIndex: Int,
        val bucketWidthPx: Int
    )

    private val lruMap = LinkedHashMap<String, CacheEntry>(24, 0.75f, true)
    private data class ReaderRetention(val fileKey: String, val bucketsByPageIndex: Map<Int, Int>)
    private var readerRetention: ReaderRetention? = null

    /** Keep one requested raster tier per nearby page; never recycle a displayed bitmap. */
    internal fun retainReaderWindow(fileKey: String, window: ReaderPageWindow, fullBucket: Int) {
        synchronized(lock) {
            val previous = readerRetention
            val buckets = buildMap {
                window.fullPages.forEach { put(it - 1, fullBucket) }
                window.previewPages.forEach { put(it - 1, ReaderPageWindow.PREVIEW_WIDTH) }
            }
            readerRetention = ReaderRetention(fileKey, buckets)
            val iter = lruMap.entries.iterator()
            while (iter.hasNext()) {
                val entry = iter.next().value
                val target = buckets[entry.pageIndex]
                val isPromotedPreview = target != null && target > ReaderPageWindow.PREVIEW_WIDTH &&
                    entry.bucketWidthPx == ReaderPageWindow.PREVIEW_WIDTH &&
                    !lruMap.containsKey(buildKey(fileKey, entry.pageIndex, target))
                val obsolete = entry.fileKey == fileKey && target != entry.bucketWidthPx && !isPromotedPreview
                val previousFile = previous != null && previous.fileKey != fileKey && entry.fileKey == previous.fileKey
                if (obsolete || previousFile) {
                    iter.remove()
                    currentBytes = (currentBytes - entry.sizeBytes).coerceAtLeast(0L)
                }
            }
        }
    }

    fun setMemoryBudgetBytes(newBudgetBytes: Long) {
        synchronized(lock) {
            budgetBytes = newBudgetBytes.coerceAtLeast(8L * 1024L * 1024L)
            trimToBudgetLocked()
        }
    }

    fun get(fileKey: String, pageIndexZeroBased: Int, bucketWidthPx: Int): Bitmap? =
        getExact(fileKey, pageIndexZeroBased, bucketWidthPx, recordStats = true)

    fun getExact(
        fileKey: String,
        pageIndexZeroBased: Int,
        bucketWidthPx: Int,
        recordStats: Boolean = true
    ): Bitmap? {
        val key = buildKey(fileKey, pageIndexZeroBased, bucketWidthPx)
        synchronized(lock) {
            val entry = lruMap[key]
            if (entry == null) {
                if (recordStats) PerformanceMonitor.recordPdfCacheMiss()
                return null
            }
            if (isBitmapRecycledSafely(entry.bitmap)) {
                lruMap.remove(key)
                currentBytes = (currentBytes - entry.sizeBytes).coerceAtLeast(0L)
                if (recordStats) PerformanceMonitor.recordPdfCacheMiss()
                return null
            }
            if (recordStats) PerformanceMonitor.recordPdfCacheHit()
            return entry.bitmap
        }
    }

    /**
     * Returns the best available cached bitmap for `(fileKey, pageIndexZeroBased)` without
     * double-quantizing [preferredWidthPx].
     *
     * Quality priority:
     * 1. Exact bucket match.
     * 2. Smallest cached bitmap whose width is `>= preferredWidthPx` (preserves sharpness).
     * 3. Largest cached bitmap whose width is `< preferredWidthPx` (zero-flicker preview while
     *    the caller re-renders the exact target bucket).
     */
    fun getBestAvailable(fileKey: String, pageIndexZeroBased: Int, preferredWidthPx: Int): Bitmap? {
        val targetWidth = preferredWidthPx.coerceAtLeast(1)
        val exactKey = buildKey(fileKey, pageIndexZeroBased, targetWidth)
        val prefix = "$fileKey#$pageIndexZeroBased#"
        synchronized(lock) {
            val exact = lruMap[exactKey]
            if (exact != null && !isBitmapRecycledSafely(exact.bitmap)) {
                PerformanceMonitor.recordPdfCacheHit()
                return exact.bitmap
            }
            if (exact != null) {
                lruMap.remove(exactKey)
                currentBytes = (currentBytes - exact.sizeBytes).coerceAtLeast(0L)
            }
            val candidates = ArrayList<CacheEntry>(4)
            val staleKeys = ArrayList<String>(2)
            for ((k, entry) in lruMap) {
                if (!k.startsWith(prefix)) continue
                if (isBitmapRecycledSafely(entry.bitmap)) {
                    staleKeys.add(k)
                } else {
                    candidates.add(entry)
                }
            }
            for (stale in staleKeys) {
                lruMap.remove(stale)?.let { currentBytes = (currentBytes - it.sizeBytes).coerceAtLeast(0L) }
            }
            if (candidates.isEmpty()) {
                PerformanceMonitor.recordPdfCacheMiss()
                return null
            }
            val sharper = candidates.filter { it.widthPx >= targetWidth }.minByOrNull { it.widthPx }
            val chosen = sharper ?: candidates.maxByOrNull { it.widthPx }
            if (chosen != null) {
                PerformanceMonitor.recordPdfCacheHit()
            } else {
                PerformanceMonitor.recordPdfCacheMiss()
            }
            return chosen?.bitmap
        }
    }

    fun put(
        fileKey: String,
        pageIndexZeroBased: Int,
        bucketWidthPx: Int,
        bitmap: Bitmap
    ) {
        if (isBitmapRecycledSafely(bitmap)) return
        val key = buildKey(fileKey, pageIndexZeroBased, bucketWidthPx)
        val size = estimateBitmapBytes(bitmap)
        val w = runCatching { bitmap.width }.getOrDefault(bucketWidthPx)
        val h = runCatching { bitmap.height }.getOrDefault(bucketWidthPx)
        synchronized(lock) {
            val retention = readerRetention
            if (retention?.fileKey == fileKey) {
                if (retention.bucketsByPageIndex[pageIndexZeroBased] != bucketWidthPx) return
                val iter = lruMap.entries.iterator()
                while (iter.hasNext()) {
                    val entry = iter.next().value
                    if (entry.fileKey == fileKey && entry.pageIndex == pageIndexZeroBased && entry.bucketWidthPx != bucketWidthPx) {
                        iter.remove()
                        currentBytes = (currentBytes - entry.sizeBytes).coerceAtLeast(0L)
                    }
                }
            }
            val previous = lruMap.remove(key)
            if (previous != null) {
                currentBytes = (currentBytes - previous.sizeBytes).coerceAtLeast(0L)
            }
            lruMap[key] = CacheEntry(
                key = key,
                bitmap = bitmap,
                sizeBytes = size,
                widthPx = w,
                heightPx = h,
                fileKey = fileKey,
                pageIndex = pageIndexZeroBased,
                bucketWidthPx = bucketWidthPx
            )
            currentBytes += size
            trimToBudgetLocked()
        }
    }

    fun invalidateFile(fileKey: String) {
        val exactPrefix = "$fileKey#"
        val versionedPrefix = "$fileKey@"
        synchronized(lock) {
            val iter = lruMap.entries.iterator()
            while (iter.hasNext()) {
                val entry = iter.next().value
                if (entry.key.startsWith(exactPrefix) || entry.key.startsWith(versionedPrefix)) {
                    iter.remove()
                    currentBytes = (currentBytes - entry.sizeBytes).coerceAtLeast(0L)
                }
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            lruMap.clear()
            currentBytes = 0L
        }
    }

    /**
     * Evicts least-recently-used pages until memory usage is at or below [fraction] of [budgetBytes].
     */
    fun trimToFraction(fraction: Float) {
        val targetBytes = (budgetBytes * fraction.coerceIn(0f, 1f)).toLong()
        synchronized(lock) {
            val iter = lruMap.entries.iterator()
            while (currentBytes > targetBytes && iter.hasNext()) {
                val eldest = iter.next().value
                iter.remove()
                currentBytes = (currentBytes - eldest.sizeBytes).coerceAtLeast(0L)
            }
        }
    }

    fun currentUsageBytes(): Long = synchronized(lock) { currentBytes }

    fun cachedEntryCount(): Int = synchronized(lock) { lruMap.size }

    private fun trimToBudgetLocked() {
        val iter = lruMap.entries.iterator()
        while (currentBytes > budgetBytes && lruMap.size > 2 && iter.hasNext()) {
            val eldest = iter.next().value
            iter.remove()
            currentBytes = (currentBytes - eldest.sizeBytes).coerceAtLeast(0L)
        }
    }

    private fun buildKey(fileKey: String, pageIndexZeroBased: Int, bucketWidthPx: Int): String =
        "$fileKey#$pageIndexZeroBased#$bucketWidthPx"

    companion object {
        private val RESOLUTION_BUCKETS = intArrayOf(720, 1080, 1440, 2048, 2880, 3600)

        fun defaultCacheBudgetBytes(): Long {
            val maxHeap = runCatching { Runtime.getRuntime().maxMemory() }.getOrDefault(256L * 1024L * 1024L)
            return (maxHeap / 5L).coerceIn(24L * 1024L * 1024L, 96L * 1024L * 1024L)
        }

        /**
         * Quantizes requested pixel width + zoom factor into discrete adaptive resolution buckets
         * so both native-screen DPI and 2x-4x magnification stay razor sharp without blurry upscaling.
         */
        fun quantizeTargetWidthPx(baseWidthPx: Int, zoomScale: Float): Int {
            val effectiveZoom = when {
                zoomScale <= 1.15f -> 1.0f
                zoomScale <= 1.60f -> 1.45f
                zoomScale <= 2.25f -> 2.0f
                zoomScale <= 3.10f -> 2.75f
                else -> 3.4f
            }
            val rawTarget = (baseWidthPx.coerceAtLeast(640) * effectiveZoom).toInt().coerceIn(640, 3600)
            return RESOLUTION_BUCKETS.minByOrNull { kotlin.math.abs(it - rawTarget) } ?: 1080
        }

        private fun estimateBitmapBytes(bitmap: Bitmap): Long {
            val alloc = runCatching { bitmap.allocationByteCount.toLong() }.getOrDefault(0L)
            if (alloc > 0L) return alloc
            val w = runCatching { bitmap.width.toLong() }.getOrDefault(1080L)
            val h = runCatching { bitmap.height.toLong() }.getOrDefault(1440L)
            return (w * h * 4L).coerceAtLeast(4096L)
        }

        private fun isBitmapRecycledSafely(bitmap: Bitmap): Boolean =
            runCatching { bitmap.isRecycled }.getOrDefault(false)
    }
}
