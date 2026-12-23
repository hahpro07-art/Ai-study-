package com.example.domain.pdf

import android.graphics.Bitmap
import com.example.core.PerformanceMonitor
import java.util.LinkedHashMap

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
        val heightPx: Int
    )

    private val lruMap = LinkedHashMap<String, CacheEntry>(24, 0.75f, true)

    fun setMemoryBudgetBytes(newBudgetBytes: Long) {
        synchronized(lock) {
            budgetBytes = newBudgetBytes.coerceAtLeast(8L * 1024L * 1024L)
            trimToBudgetLocked()
        }
    }

    fun get(fileKey: String, pageIndexZeroBased: Int, bucketWidthPx: Int): Bitmap? {
        val key = buildKey(fileKey, pageIndexZeroBased, bucketWidthPx)
        synchronized(lock) {
            val entry = lruMap[key]
            if (entry == null) {
                PerformanceMonitor.recordPdfCacheMiss()
                return null
            }
            if (isBitmapRecycledSafely(entry.bitmap)) {
                lruMap.remove(key)
                currentBytes = (currentBytes - entry.sizeBytes).coerceAtLeast(0L)
                PerformanceMonitor.recordPdfCacheMiss()
                return null
            }
            PerformanceMonitor.recordPdfCacheHit()
            return entry.bitmap
        }
    }

    /**
     * Returns the best available cached bitmap for `(fileKey, pageIndexZeroBased)` even if rendered
     * at a different zoom resolution bucket, allowing instant zero-flicker display while a higher-res
     * bucket renders in the background.
     */
    fun getBestAvailable(fileKey: String, pageIndexZeroBased: Int, preferredWidthPx: Int): Bitmap? {
        val exact = get(fileKey, pageIndexZeroBased, quantizeTargetWidthPx(preferredWidthPx, 1f))
        if (exact != null) return exact
        val prefix = "$fileKey#$pageIndexZeroBased#"
        synchronized(lock) {
            val candidates = lruMap.values.filter {
                it.key.startsWith(prefix) && !isBitmapRecycledSafely(it.bitmap)
            }
            if (candidates.isEmpty()) return null
            return candidates.minByOrNull { kotlin.math.abs(it.widthPx - preferredWidthPx) }?.bitmap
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
            val previous = lruMap.remove(key)
            if (previous != null) {
                currentBytes = (currentBytes - previous.sizeBytes).coerceAtLeast(0L)
            }
            lruMap[key] = CacheEntry(
                key = key,
                bitmap = bitmap,
                sizeBytes = size,
                widthPx = w,
                heightPx = h
            )
            currentBytes += size
            trimToBudgetLocked()
        }
    }

    fun invalidateFile(fileKey: String) {
        val prefix = "$fileKey#"
        synchronized(lock) {
            val iter = lruMap.entries.iterator()
            while (iter.hasNext()) {
                val entry = iter.next().value
                if (entry.key.startsWith(prefix)) {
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
