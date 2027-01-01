package com.example.domain.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.core.PerformanceMonitor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.LinkedHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

sealed interface PdfValidationResult {
    data class Valid(val pageCount: Int) : PdfValidationResult
    data object PasswordProtected : PdfValidationResult
    data class Corrupted(val reason: String) : PdfValidationResult
}

data class PdfPageDimensions(
    val widthPt: Int,
    val heightPt: Int
) {
    val widthPoints: Int get() = widthPt
    val heightPoints: Int get() = heightPt
    val aspectRatioHeightOverWidth: Float
        get() = heightPt.coerceAtLeast(1).toFloat() / widthPt.coerceAtLeast(1).toFloat()
}

/**
 * High-performance Android PDF rendering engine featuring:
 * - Reusable `PdfRenderer` + `ParcelFileDescriptor` sessions (up to 4 open documents in an LRU pool)
 *   so navigating or zooming pages does not reopen and re-parse the PDF file on every frame.
 * - Integrated [PdfRenderCache] with configurable byte budget and adaptive zoom-tier quantization.
 * - Coroutine cancellation checks (`ensureActive()`) before acquiring locks or allocating bitmaps.
 * - Prioritized current-page rendering and background neighbor page pre-rendering.
 */
class PdfPageRenderer(
    val renderCache: PdfRenderCache = PdfRenderCache()
) {
    private class OpenPdfSession(
        val fileKey: String,
        val lastModified: Long,
        val fileLength: Long,
        val pfd: ParcelFileDescriptor,
        val renderer: PdfRenderer,
        val pageMutex: Mutex = Mutex(),
        val dimensionsByPage: MutableMap<Int, PdfPageDimensions> = HashMap(),
        var scratchArgbBitmap: Bitmap? = null,
        val isClosed: AtomicBoolean = AtomicBoolean(false)
    ) {
        fun obtainScratchBitmap(width: Int, height: Int): Bitmap {
            val existing = scratchArgbBitmap
            if (existing != null && !existing.isRecycled && existing.width == width && existing.height == height) {
                return existing
            }
            existing?.let { if (!it.isRecycled) it.recycle() }
            val created = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            scratchArgbBitmap = created
            return created
        }

        suspend fun releaseScratchBitmapSafely() {
            pageMutex.withLock {
                scratchArgbBitmap?.let { if (!it.isRecycled) runCatching { it.recycle() } }
                scratchArgbBitmap = null
            }
        }

        suspend fun closeSafely() {
            pageMutex.withLock {
                if (isClosed.compareAndSet(false, true)) {
                    scratchArgbBitmap?.let { if (!it.isRecycled) runCatching { it.recycle() } }
                    scratchArgbBitmap = null
                    runCatching { renderer.close() }
                    runCatching { pfd.close() }
                }
            }
        }
    }

    private val poolMutex = Mutex()
    private val maxOpenSessions = 3
    private val sessionPool = LinkedHashMap<String, OpenPdfSession>(6, 0.75f, true)
    private val inFlightRenders = ConcurrentHashMap<String, CompletableDeferred<Bitmap?>>()
    private val activeForegroundRenders = AtomicInteger(0)
    private val thumbnailSemaphore = Semaphore(permits = 2)

    // Bounded 6 MB LRU cache strictly for lightweight page thumbnails
    private val thumbnailLock = Any()
    private val thumbnailBudgetBytes: Long = 6L * 1024L * 1024L
    private var thumbnailUsageBytes: Long = 0L
    private data class ThumbnailEntry(val key: String, val bitmap: Bitmap, val sizeBytes: Long)
    private val thumbnailLru = LinkedHashMap<String, ThumbnailEntry>(32, 0.75f, true)

    private fun fileSessionKey(file: File): String =
        runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)

    internal fun fileVersionKey(file: File): String {
        val path = fileSessionKey(file)
        val mod = runCatching { file.lastModified() }.getOrDefault(0L)
        val len = runCatching { file.length() }.getOrDefault(0L)
        return "$path@${mod}_$len"
    }

    private fun getCachedThumbnail(key: String): Bitmap? {
        synchronized(thumbnailLock) {
            val entry = thumbnailLru[key] ?: run {
                PerformanceMonitor.recordThumbnailCacheMiss()
                return null
            }
            if (runCatching { entry.bitmap.isRecycled }.getOrDefault(false)) {
                thumbnailLru.remove(key)
                thumbnailUsageBytes = (thumbnailUsageBytes - entry.sizeBytes).coerceAtLeast(0L)
                PerformanceMonitor.recordThumbnailCacheMiss()
                return null
            }
            PerformanceMonitor.recordThumbnailCacheHit()
            return entry.bitmap
        }
    }

    private fun putCachedThumbnail(key: String, bitmap: Bitmap) {
        if (runCatching { bitmap.isRecycled }.getOrDefault(false)) return
        val size = runCatching { bitmap.allocationByteCount.toLong() }
            .getOrDefault(0L)
            .takeIf { it > 0L }
            ?: (bitmap.width.toLong() * bitmap.height.toLong() * 2L).coerceAtLeast(1024L)
        synchronized(thumbnailLock) {
            thumbnailLru.remove(key)?.let { thumbnailUsageBytes = (thumbnailUsageBytes - it.sizeBytes).coerceAtLeast(0L) }
            thumbnailLru[key] = ThumbnailEntry(key, bitmap, size)
            thumbnailUsageBytes += size
            val iter = thumbnailLru.entries.iterator()
            while (thumbnailUsageBytes > thumbnailBudgetBytes && thumbnailLru.size > 4 && iter.hasNext()) {
                val eldest = iter.next().value
                iter.remove()
                thumbnailUsageBytes = (thumbnailUsageBytes - eldest.sizeBytes).coerceAtLeast(0L)
            }
        }
    }

    private fun invalidateThumbnailsForPath(pathKey: String) {
        val prefix = "$pathKey@"
        synchronized(thumbnailLock) {
            val iter = thumbnailLru.entries.iterator()
            while (iter.hasNext()) {
                val entry = iter.next().value
                if (entry.key.startsWith(prefix)) {
                    iter.remove()
                    thumbnailUsageBytes = (thumbnailUsageBytes - entry.sizeBytes).coerceAtLeast(0L)
                }
            }
        }
    }

    fun thumbnailCacheUsageBytes(): Long = synchronized(thumbnailLock) { thumbnailUsageBytes }
    fun thumbnailCacheEntryCount(): Int = synchronized(thumbnailLock) { thumbnailLru.size }

    private suspend fun acquireSession(file: File): OpenPdfSession? {
        if (!file.exists() || file.length() < 16L) return null
        val key = fileSessionKey(file)
        val mod = file.lastModified()
        val len = file.length()
        val sessionsToClose = ArrayList<OpenPdfSession>(2)
        val acquired = poolMutex.withLock {
            val existing = sessionPool[key]
            if (existing != null && !existing.isClosed.get() && existing.lastModified == mod && existing.fileLength == len) {
                return@withLock existing
            }
            if (existing != null) {
                sessionPool.remove(key)
                sessionsToClose.add(existing)
                renderCache.invalidateFile(key)
                invalidateThumbnailsForPath(key)
            }
            while (sessionPool.size >= maxOpenSessions) {
                val eldestKey = sessionPool.keys.firstOrNull() ?: break
                sessionPool.remove(eldestKey)?.let { sessionsToClose.add(it) }
            }
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            try {
                pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(pfd)
                val session = OpenPdfSession(
                    fileKey = key,
                    lastModified = mod,
                    fileLength = len,
                    pfd = pfd,
                    renderer = renderer
                )
                sessionPool[key] = session
                session
            } catch (_: Exception) {
                runCatching { renderer?.close() }
                runCatching { pfd?.close() }
                null
            }
        }
        // Close evicted/stale sessions outside poolMutex and strictly under each session's pageMutex
        for (stale in sessionsToClose) {
            stale.closeSafely()
        }
        return acquired
    }

    /** Rasterize only a visible region at the actual screen scale, not the whole zoomed page. */
    suspend fun renderVisibleRegion(file: File, pageNumber: Int, pageWidth: Int, pageHeight: Int,
                                    region: android.graphics.Rect): Bitmap? = withContext(Dispatchers.IO) {
        if (region.width() !in 1..3072 || region.height() !in 1..3072 ||
            pageWidth <= 0 || pageHeight <= 0) return@withContext null
        try {
            val session = acquireSession(file) ?: return@withContext null
            session.pageMutex.withLock {
                if (session.isClosed.get() || pageNumber !in 1..session.renderer.pageCount) return@withLock null
                currentCoroutineContext().ensureActive()
                session.renderer.openPage(pageNumber - 1).use { page ->
                    // Keep the entire visible rectangle, downsampling it on memory-limited devices.
                    val scale = rasterScale(region.width(), region.height(), 3_000_000, 64)
                    val w = (region.width() * scale).toInt().coerceAtLeast(1)
                    val h = (region.height() * scale).toInt().coerceAtLeast(1)
                    val sx = w.toFloat() / region.width()
                    val sy = h.toFloat() / region.height()
                    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    var delivered = false
                    try {
                        bitmap.eraseColor(Color.WHITE)
                        val matrix = android.graphics.Matrix().apply {
                            setScale(pageWidth * sx / page.width, pageHeight * sy / page.height)
                            postTranslate(-region.left * sx, -region.top * sy)
                        }
                        page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        currentCoroutineContext().ensureActive()
                        delivered = true
                        bitmap
                    } finally {
                        if (!delivered) bitmap.recycle()
                    }
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: OutOfMemoryError) {
            renderCache.trimToFraction(0.25f)
            null
        } catch (_: Exception) {
            // The base layer remains visible if an optional detail tile fails.
            null
        }
    }

    private fun rasterScale(width: Int, height: Int, limit: Int, heapDivisor: Int): Float {
        val pixels = (Runtime.getRuntime().maxMemory() / heapDivisor).coerceIn(512_000L, limit.toLong())
        return kotlin.math.sqrt(pixels.toDouble() / (width.toDouble() * height)).coerceAtMost(1.0).toFloat()
    }

    suspend fun closeSession(file: File) {
        val key = fileSessionKey(file)
        val removed = poolMutex.withLock {
            sessionPool.remove(key)
        }
        removed?.closeSafely()
        renderCache.invalidateFile(key)
        invalidateThumbnailsForPath(key)
    }

    suspend fun releaseScratchBuffers() {
        val snapshot = poolMutex.withLock { sessionPool.values.toList() }
        for (session in snapshot) {
            session.releaseScratchBitmapSafely()
        }
    }

    suspend fun trimMemory(aggressive: Boolean) {
        PerformanceMonitor.recordTrimMemoryEvent()
        releaseScratchBuffers()
        if (aggressive) {
            renderCache.clear()
            synchronized(thumbnailLock) {
                thumbnailLru.clear()
                thumbnailUsageBytes = 0L
            }
            closeAllSessions()
        } else {
            renderCache.trimToFraction(0.5f)
            synchronized(thumbnailLock) {
                val target = thumbnailBudgetBytes / 2L
                val iter = thumbnailLru.entries.iterator()
                while (thumbnailUsageBytes > target && iter.hasNext()) {
                    val eldest = iter.next().value
                    iter.remove()
                    thumbnailUsageBytes = (thumbnailUsageBytes - eldest.sizeBytes).coerceAtLeast(0L)
                }
            }
        }
    }

    suspend fun closeAllSessions() {
        val snapshot = poolMutex.withLock {
            val copy = sessionPool.values.toList()
            sessionPool.clear()
            copy
        }
        for (session in snapshot) {
            session.closeSafely()
        }
    }

    suspend fun getPageCount(file: File): Int = withContext(Dispatchers.IO) {
        val session = acquireSession(file) ?: return@withContext 0
        session.pageMutex.withLock {
            if (session.isClosed.get()) return@withLock 0
            runCatching { session.renderer.pageCount }.getOrDefault(0)
        }
    }

    private fun hasPdfHeader(file: File): Boolean = runCatching {
        val buf = ByteArray(1024)
        val read = file.inputStream().use { it.read(buf) }
        if (read < 5) return@runCatching false
        val header = String(buf, 0, read, Charsets.ISO_8859_1)
        header.contains("%PDF-")
    }.getOrDefault(false)

    suspend fun validatePdf(file: File): PdfValidationResult = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() < 16L) {
            return@withContext PdfValidationResult.Corrupted("File does not exist or is empty.")
        }
        if (!hasPdfHeader(file)) {
            val pathKey = fileSessionKey(file)
            renderCache.invalidateFile(pathKey)
            invalidateThumbnailsForPath(pathKey)
            return@withContext PdfValidationResult.Corrupted("Invalid or corrupted PDF header.")
        }
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            val count = renderer.pageCount
            if (count <= 0) {
                val pathKey = fileSessionKey(file)
                renderCache.invalidateFile(pathKey)
                invalidateThumbnailsForPath(pathKey)
                PdfValidationResult.Corrupted("PDF contains zero pages.")
            } else {
                PdfValidationResult.Valid(count)
            }
        } catch (_: SecurityException) {
            val pathKey = fileSessionKey(file)
            renderCache.invalidateFile(pathKey)
            invalidateThumbnailsForPath(pathKey)
            PdfValidationResult.PasswordProtected
        } catch (e: IOException) {
            val pathKey = fileSessionKey(file)
            renderCache.invalidateFile(pathKey)
            invalidateThumbnailsForPath(pathKey)
            PdfValidationResult.Corrupted(e.localizedMessage ?: "Invalid or corrupted PDF format.")
        } catch (e: Exception) {
            val pathKey = fileSessionKey(file)
            renderCache.invalidateFile(pathKey)
            invalidateThumbnailsForPath(pathKey)
            PdfValidationResult.Corrupted(e.localizedMessage ?: "Failed to inspect PDF.")
        } finally {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
        }
    }

    suspend fun getPageDimensions(
        file: File,
        pageIndexZeroBased: Int
    ): PdfPageDimensions? = withContext(Dispatchers.IO) {
        val session = acquireSession(file) ?: return@withContext null
        session.pageMutex.withLock {
            if (session.isClosed.get()) return@withLock null
            val total = session.renderer.pageCount
            if (total <= 0) return@withLock null
            val idx = if (pageIndexZeroBased in 0 until total) {
                pageIndexZeroBased
            } else {
                (pageIndexZeroBased - 1).coerceIn(0, total - 1)
            }
            session.dimensionsByPage[idx]?.let { return@withLock it }
            runCatching {
                session.renderer.openPage(idx).use { page ->
                    val dims = PdfPageDimensions(
                        widthPt = page.width.coerceAtLeast(1),
                        heightPt = page.height.coerceAtLeast(1)
                    )
                    session.dimensionsByPage[idx] = dims
                    dims
                }
            }.getOrNull()
        }
    }

    /**
     * Returns an EXACT full-resolution cached bitmap for the 1-based [pageNumber], or null
     * if only a lower/different resolution bucket (or nothing) is cached.
     */
    fun getExactCachedPageBitmap(
        file: File,
        pageNumber: Int,
        targetWidthPx: Int = 1080,
        zoomScale: Float = 1f
    ): Bitmap? {
        val key = fileVersionKey(file)
        val bucketWidth = PdfRenderCache.quantizeTargetWidthPx(targetWidthPx, zoomScale)
        val idxZero = (pageNumber - 1).coerceAtLeast(0)
        return renderCache.getExact(key, idxZero, bucketWidth, recordStats = true)
    }

    /**
     * Returns a cached bitmap strictly for the 1-based [pageNumber] (0-based index `pageNumber - 1`).
     * Never falls back to `pageNumber` as a 0-based index (which would erroneously return the next page!).
     */
    fun getCachedPageBitmap(
        file: File,
        pageNumber: Int,
        targetWidthPx: Int = 1080,
        zoomScale: Float = 1f
    ): Bitmap? {
        val key = fileVersionKey(file)
        val bucketWidth = PdfRenderCache.quantizeTargetWidthPx(targetWidthPx, zoomScale)
        val idxZero = (pageNumber - 1).coerceAtLeast(0)
        return renderCache.getBestAvailable(key, idxZero, bucketWidth)
    }

    suspend fun renderPageToBitmap(
        file: File,
        pageNumber: Int,
        maxDimension: Int = 1280,
        zoomScale: Float = 1f,
        useCache: Boolean = true
    ): Bitmap? = renderPageBitmap(
        file = file,
        pageIndexZeroBased = (pageNumber - 1).coerceAtLeast(0),
        targetWidthPx = maxDimension,
        zoomScale = zoomScale,
        useCache = useCache
    )

    suspend fun renderPageBitmap(
        file: File,
        pageIndexZeroBased: Int,
        targetWidthPx: Int = 1280,
        zoomScale: Float = 1f,
        useCache: Boolean = true,
        isPrefetch: Boolean = false
    ): Bitmap? = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        if (!file.exists()) return@withContext null
        val key = fileVersionKey(file)
        val bucketWidth = PdfRenderCache.quantizeTargetWidthPx(targetWidthPx, zoomScale)

        if (useCache) {
            renderCache.getExact(key, pageIndexZeroBased, bucketWidth, recordStats = true)?.let {
                return@withContext it
            }
        }

        // Deduplicate concurrent renders for the exact same (file, page, resolution bucket)
        val renderKey = "$key#$pageIndexZeroBased#$bucketWidth"
        if (useCache) {
            inFlightRenders[renderKey]?.let { existingDeferred ->
                val awaited = existingDeferred.await()
                if (awaited != null && !awaited.isRecycled) {
                    return@withContext awaited
                }
            }
        }

        if (isPrefetch && activeForegroundRenders.get() > 0) {
            return@withContext null
        }

        val ownDeferred = if (useCache) CompletableDeferred<Bitmap?>() else null
        if (ownDeferred != null) {
            val racer = inFlightRenders.putIfAbsent(renderKey, ownDeferred)
            if (racer != null) {
                val awaited = racer.await()
                if (awaited != null && !awaited.isRecycled) {
                    return@withContext awaited
                }
            }
        }

        if (!isPrefetch) activeForegroundRenders.incrementAndGet()
        val renderStartNs = System.nanoTime()
        var rendered: Bitmap? = null
        var wasDegradedForOom = false
        try {
            val session = acquireSession(file) ?: return@withContext null
            currentCoroutineContext().ensureActive()

            rendered = session.pageMutex.withLock {
                currentCoroutineContext().ensureActive()
                if (session.isClosed.get()) return@withLock null
                if (useCache) {
                    renderCache.getExact(key, pageIndexZeroBased, bucketWidth, recordStats = false)?.let {
                        return@withLock it
                    }
                }
                if (pageIndexZeroBased !in 0 until session.renderer.pageCount) return@withLock null

                try {
                    session.renderer.openPage(pageIndexZeroBased).use { page ->
                        val rawW = page.width.coerceAtLeast(1)
                        val rawH = page.height.coerceAtLeast(1)
                        session.dimensionsByPage[pageIndexZeroBased] = PdfPageDimensions(rawW, rawH)
                        val aspect = rawH.toFloat() / rawW.toFloat()

                        var width = bucketWidth.coerceIn(480, 3600)
                        var height = (width * aspect).toInt().coerceAtLeast(320)
                        if (height > 4800) {
                            val clampScale = 4800f / height.toFloat()
                            height = 4800
                            width = (width * clampScale).toInt().coerceAtLeast(320)
                        }

                        // A frame may hold both the mutable scratch surface and an immutable copy.
                        val scale = rasterScale(width, height, 6_000_000, 48)
                        width = (width * scale).toInt().coerceAtLeast(1)
                        height = (height * scale).toInt().coerceAtLeast(1)
                        val rawBitmap = try {
                            session.obtainScratchBitmap(width, height)
                        } catch (_: OutOfMemoryError) {
                            wasDegradedForOom = true
                            renderCache.clear()
                            val halfW = (width / 2).coerceAtLeast(360)
                            val halfH = (height / 2).coerceAtLeast(240)
                            session.obtainScratchBitmap(halfW, halfH)
                        }
                        val canvas = Canvas(rawBitmap)
                        canvas.drawColor(Color.WHITE)
                        page.render(rawBitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                        // Preserve full 24-bit color, transparency compositing, and subpixel font/vector crispness (ARGB_8888)
                        try {
                            rawBitmap.copy(Bitmap.Config.ARGB_8888, false)
                        } catch (_: OutOfMemoryError) {
                            wasDegradedForOom = true
                            renderCache.trimToFraction(0.25f)
                            runCatching {
                                rawBitmap.copy(Bitmap.Config.RGB_565, false)
                            }.getOrNull()
                        }
                    }
                } catch (_: OutOfMemoryError) {
                    renderCache.trimToFraction(0.25f)
                    null
                } catch (_: Exception) {
                    null
                }
            }

            // Never poison a high-resolution cache bucket with an OOM-degraded half-res / RGB_565 bitmap
            currentCoroutineContext().ensureActive()
            if (rendered != null && useCache && !wasDegradedForOom) {
                renderCache.put(key, pageIndexZeroBased, bucketWidth, rendered)
            }
            PerformanceMonitor.recordPdfRenderMs((System.nanoTime() - renderStartNs) / 1_000_000L)
            rendered
        } finally {
            if (!isPrefetch) activeForegroundRenders.decrementAndGet()
            if (ownDeferred != null) {
                ownDeferred.complete(rendered)
                inFlightRenders.remove(renderKey, ownDeferred)
            }
        }
    }

    /**
     * Lightweight, concurrency-throttled page thumbnail renderer for library grids and page navigation.
     * Renders directly at [maxWidthPx] (default 280px) in RGB_565 without evicting active reading
     * sessions or inflating [PdfRenderCache] with oversized 720px bitmaps.
     */
    suspend fun renderThumbnailBitmap(
        file: File,
        maxWidthPx: Int = 280,
        pageNumber: Int = 1
    ): Bitmap? = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        if (!file.exists() || file.length() < 16L) return@withContext null
        val clampedWidth = maxWidthPx.coerceIn(120, 400)
        val thumbKey = "${fileVersionKey(file)}#$pageNumber#$clampedWidth"
        getCachedThumbnail(thumbKey)?.let { return@withContext it }

        thumbnailSemaphore.withPermit {
            currentCoroutineContext().ensureActive()
            // Re-check after waiting on semaphore
            getCachedThumbnail(thumbKey)?.let { return@withPermit it }

            // Reuse an already-open session to avoid reopening ParcelFileDescriptor + PdfRenderer
            val pathKey = fileSessionKey(file)
            val mod = file.lastModified()
            val len = file.length()
            val pooledSession = poolMutex.withLock {
                sessionPool[pathKey]?.takeIf { !it.isClosed.get() && it.lastModified == mod && it.fileLength == len }
            }
            val result = if (pooledSession != null) {
                pooledSession.pageMutex.withLock {
                    if (pooledSession.isClosed.get() || pooledSession.renderer.pageCount <= 0) {
                        null
                    } else {
                        renderPageThumbnail(pooledSession.renderer, clampedWidth, pageNumber - 1)
                    }
                }
            } else {
                var pfd: ParcelFileDescriptor? = null
                var renderer: PdfRenderer? = null
                try {
                    pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    renderer = PdfRenderer(pfd)
                    if (renderer.pageCount <= 0) null
                    else renderPageThumbnail(renderer, clampedWidth, pageNumber - 1)
                } catch (_: Exception) {
                    null
                } finally {
                    runCatching { renderer?.close() }
                    runCatching { pfd?.close() }
                }
            }
            if (result != null) {
                putCachedThumbnail(thumbKey, result)
            }
            result
        }
    }

    private fun renderPageThumbnail(renderer: PdfRenderer, clampedWidth: Int, pageIndex: Int): Bitmap? {
        if (pageIndex !in 0 until renderer.pageCount) return null
        var scratch: Bitmap? = null
        return try {
            renderer.openPage(pageIndex).use { page ->
                val rawW = page.width.coerceAtLeast(1)
                val rawH = page.height.coerceAtLeast(1)
                val aspect = rawH.toFloat() / rawW.toFloat()
                val width = minOf(clampedWidth, (560f / aspect).toInt().coerceAtLeast(1))
                val height = (width * aspect).toInt().coerceIn(1, 560)
                scratch = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(scratch)
                canvas.drawColor(Color.WHITE)
                page.render(scratch, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                runCatching {
                    scratch.copy(Bitmap.Config.RGB_565, false)
                }.getOrNull() ?: scratch.copy(Bitmap.Config.ARGB_8888, false)
            }
        } catch (_: Exception) {
            null
        } finally {
            scratch?.let { if (!it.isRecycled) runCatching { it.recycle() } }
        }
    }

    /** Bounds active-reader raster memory and warms the nearby pages without delaying visible renders. */
    internal suspend fun prepareReaderWindow(
        file: File,
        window: ReaderPageWindow,
        baseWidthPx: Int,
        zoom: Float,
        shouldPause: () -> Boolean
    ) = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext
        val key = fileVersionKey(file)
        val fullBucket = PdfRenderCache.quantizeTargetWidthPx(baseWidthPx, zoom)
        renderCache.retainReaderWindow(key, window, fullBucket)
        val candidates = window.fullPages.drop(1).map { it to fullBucket } +
            window.previewPages.map { it to ReaderPageWindow.PREVIEW_WIDTH }
        for ((page, bucket) in candidates) {
            currentCoroutineContext().ensureActive()
            if (shouldPause()) return@withContext
            while (activeForegroundRenders.get() > 0) {
                kotlinx.coroutines.delay(35)
                if (shouldPause()) return@withContext
            }
            if (renderCache.getExact(key, page - 1, bucket, recordStats = false) == null) {
                renderPageBitmap(file, page - 1, bucket, 1f, useCache = true, isPrefetch = true)
            }
            kotlinx.coroutines.yield()
        }
    }

    suspend fun prefetchNearbyPages(
        file: File,
        centerPageZeroBased: Int,
        totalPages: Int,
        baseWidthPx: Int = 1080
    ) = prefetchNearbyPages(file, centerPageZeroBased + 1, totalPages, baseWidthPx, radius = 1)

    suspend fun prefetchNearbyPages(
        file: File,
        centerPageNumber: Int,
        totalPages: Int,
        baseDimension: Int = 1080,
        radius: Int = 1
    ) = withContext(Dispatchers.IO) {
        if (!file.exists() || totalPages <= 1) return@withContext
        val key = fileVersionKey(file)
        val bucket = PdfRenderCache.quantizeTargetWidthPx(baseDimension, 1f)
        for (delta in 1..radius.coerceIn(0, ReaderPageWindow.RADIUS)) {
            for (page in listOf(centerPageNumber + delta, centerPageNumber - delta)) {
                currentCoroutineContext().ensureActive()
                if (page in 1..totalPages && activeForegroundRenders.get() == 0 &&
                    renderCache.getExact(key, page - 1, bucket, recordStats = false) == null) {
                    renderPageBitmap(file, page - 1, bucket, 1f, useCache = true, isPrefetch = true)
                }
            }
        }
    }
}
