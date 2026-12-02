package com.example.core

import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight, privacy-safe performance instrumentation for ScholarAI.
 *
 * PRIVACY GUARANTEE:
 * Only numeric durations, counts, and coarse category labels (never document text,
 * handwriting coordinates, user notes, OAuth tokens, or secrets) are recorded.
 */
object PerformanceMonitor {
    private const val TAG = "ScholarAI.Perf"

    @Volatile
    var verboseLoggingEnabled: Boolean = false

    private val pdfCacheHits = AtomicLong(0L)
    private val pdfCacheMisses = AtomicLong(0L)
    private val pdfRenderCount = AtomicLong(0L)
    private val pdfRenderTotalMs = AtomicLong(0L)
    private val pdfRenderMaxMs = AtomicLong(0L)
    private val stylusCrossPageTransitions = AtomicLong(0L)
    private val stylusSamplesProcessed = AtomicLong(0L)
    private val stylusMaxBatchUs = AtomicLong(0L)
    private val slowOperationsCount = AtomicLong(0L)
    private val categoryTotalsMs = ConcurrentHashMap<String, AtomicLong>()
    private val categoryCounts = ConcurrentHashMap<String, AtomicLong>()

    data class Snapshot(
        val pdfCacheHits: Long,
        val pdfCacheMisses: Long,
        val pdfRenderCount: Long,
        val pdfRenderAvgMs: Double,
        val pdfRenderMaxMs: Long,
        val stylusSamplesProcessed: Long,
        val stylusCrossPageTransitions: Long,
        val stylusMaxBatchUs: Long,
        val slowOperationsCount: Long,
        val categoryAvgMs: Map<String, Double>
    ) {
        val pdfCacheHitRatePercent: Int
            get() {
                val total = pdfCacheHits + pdfCacheMisses
                return if (total <= 0L) 0 else ((pdfCacheHits * 100L) / total).toInt().coerceIn(0, 100)
            }
    }

    fun recordPdfCacheHit() {
        pdfCacheHits.incrementAndGet()
    }

    fun recordPdfCacheMiss() {
        pdfCacheMisses.incrementAndGet()
    }

    fun recordPdfRenderMs(durationMs: Long) {
        val safe = durationMs.coerceAtLeast(0L)
        pdfRenderCount.incrementAndGet()
        pdfRenderTotalMs.addAndGet(safe)
        updateMax(pdfRenderMaxMs, safe)
        recordCategoryMs("pdf_render", safe, slowThresholdMs = 120L)
    }

    fun recordStylusSampleBatch(sampleCount: Int, durationMicros: Long) {
        if (sampleCount > 0) {
            stylusSamplesProcessed.addAndGet(sampleCount.toLong())
        }
        val safeUs = durationMicros.coerceAtLeast(0L)
        updateMax(stylusMaxBatchUs, safeUs)
        if (safeUs >= 8_000L) {
            slowOperationsCount.incrementAndGet()
            logSafely("Stylus batch took ${safeUs}us for $sampleCount samples")
        }
    }

    fun recordStylusCrossPageTransition() {
        stylusCrossPageTransitions.incrementAndGet()
    }

    fun recordCategoryMs(category: String, durationMs: Long, slowThresholdMs: Long = 100L) {
        val safeCategory = sanitizeCategory(category)
        val safeMs = durationMs.coerceAtLeast(0L)
        categoryTotalsMs.computeIfAbsent(safeCategory) { AtomicLong(0L) }.addAndGet(safeMs)
        categoryCounts.computeIfAbsent(safeCategory) { AtomicLong(0L) }.incrementAndGet()
        if (safeMs >= slowThresholdMs) {
            slowOperationsCount.incrementAndGet()
            logSafely("Slow op [$safeCategory]: ${safeMs}ms")
        }
    }

    inline fun <T> measure(category: String, slowThresholdMs: Long = 100L, block: () -> T): T {
        val startNs = System.nanoTime()
        return try {
            block()
        } finally {
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            recordCategoryMs(category, elapsedMs, slowThresholdMs)
        }
    }

    fun snapshot(): Snapshot {
        val renders = pdfRenderCount.get()
        val avgRender = if (renders > 0L) pdfRenderTotalMs.get().toDouble() / renders.toDouble() else 0.0
        val avgs = linkedMapOf<String, Double>()
        for ((cat, total) in categoryTotalsMs) {
            val count = categoryCounts[cat]?.get() ?: 0L
            if (count > 0L) {
                avgs[cat] = total.get().toDouble() / count.toDouble()
            }
        }
        return Snapshot(
            pdfCacheHits = pdfCacheHits.get(),
            pdfCacheMisses = pdfCacheMisses.get(),
            pdfRenderCount = renders,
            pdfRenderAvgMs = avgRender,
            pdfRenderMaxMs = pdfRenderMaxMs.get(),
            stylusSamplesProcessed = stylusSamplesProcessed.get(),
            stylusCrossPageTransitions = stylusCrossPageTransitions.get(),
            stylusMaxBatchUs = stylusMaxBatchUs.get(),
            slowOperationsCount = slowOperationsCount.get(),
            categoryAvgMs = avgs
        )
    }

    fun reset() {
        pdfCacheHits.set(0L)
        pdfCacheMisses.set(0L)
        pdfRenderCount.set(0L)
        pdfRenderTotalMs.set(0L)
        pdfRenderMaxMs.set(0L)
        stylusCrossPageTransitions.set(0L)
        stylusSamplesProcessed.set(0L)
        stylusMaxBatchUs.set(0L)
        slowOperationsCount.set(0L)
        categoryTotalsMs.clear()
        categoryCounts.clear()
    }

    private fun updateMax(target: AtomicLong, candidate: Long) {
        while (true) {
            val current = target.get()
            if (candidate <= current || target.compareAndSet(current, candidate)) return
        }
    }

    private fun sanitizeCategory(raw: String): String {
        val cleaned = raw.lowercase().replace(Regex("[^a-z0-9_.-]"), "_").take(40)
        return cleaned.ifBlank { "unknown" }
    }

    private fun logSafely(message: String) {
        if (!verboseLoggingEnabled) return
        runCatching { Log.d(TAG, message) }
    }
}
