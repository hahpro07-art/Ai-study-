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
    private val maxOpenSessions = 2
    private val sessionPool = LinkedHashMap<String, OpenPdfSession>(4, 0.75f, true)
    private val inFlightRenders = ConcurrentHashMap<String, CompletableDeferred<Bitmap?>>()
    private val activeForegroundRenders = AtomicInteger(0)
    private val thumbnailSemaphore = Semaphore(permits = 2)

    private fun fileSessionKey(file: File): String =
        runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)

    private suspend fun acquireSession(file: File): OpenPdfSession? {
        if (!file.exists() || file.length() < 16L) return null
        val key = fileSessionKey(file)
        val mod = file.lastModified()
        val sessionsToClose = ArrayList<OpenPdfSession>(2)
        val acquired = poolMutex.withLock {
            val existing = sessionPool[key]
            if (existing != null && !existing.isClosed.get() && existing.lastModified == mod) {
                return@withLock existing
            }
            if (existing != null) {
                sessionPool.remove(key)
                sessionsToClose.add(existing)
                renderCache.invalidateFile(key)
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

    suspend fun closeSession(file: File) {
        val key = fileSessionKey(file)
        val removed = poolMutex.withLock {
            sessionPool.remove(key)
        }
        removed?.closeSafely()
        renderCache.invalidateFile(key)
    }

    suspend fun releaseScratchBuffers() {
        val snapshot = poolMutex.withLock { sessionPool.values.toList() }
        for (session in snapshot) {
            session.releaseScratchBitmapSafely()
        }
    }

    suspend fun trimMemory(aggressive: Boolean) {
        releaseScratchBuffers()
        if (aggressive) {
            renderCache.clear()
            closeAllSessions()
        } else {
            renderCache.trimToFraction(0.5f)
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

    suspend fun validatePdf(file: File): PdfValidationResult = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() < 16L) {
            return@withContext PdfValidationResult.Corrupted("File does not exist or is empty.")
        }
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            val count = renderer.pageCount
            if (count <= 0) {
                PdfValidationResult.Corrupted("PDF contains zero pages.")
            } else {
                PdfValidationResult.Valid(count)
            }
        } catch (_: SecurityException) {
            PdfValidationResult.PasswordProtected
        } catch (e: IOException) {
            PdfValidationResult.Corrupted(e.localizedMessage ?: "Invalid or corrupted PDF format.")
        } catch (e: Exception) {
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
     * Returns a cached bitmap strictly for the 1-based [pageNumber] (0-based index `pageNumber - 1`).
     * Never falls back to `pageNumber` as a 0-based index (which would erroneously return the next page!).
     */
    fun getCachedPageBitmap(
        file: File,
        pageNumber: Int,
        targetWidthPx: Int = 1080,
        zoomScale: Float = 1f
    ): Bitmap? {
        val key = fileSessionKey(file)
        val bucketWidth = PdfRenderCache.quantizeTargetWidthPx(targetWidthPx, zoomScale)
        val idxZero = (pageNumber - 1).coerceAtLeast(0)
        return renderCache.get(key, idxZero, bucketWidth)
            ?: renderCache.getBestAvailable(key, idxZero, bucketWidth)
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
        val key = fileSessionKey(file)
        val bucketWidth = PdfRenderCache.quantizeTargetWidthPx(targetWidthPx, zoomScale)

        if (useCache) {
            renderCache.get(key, pageIndexZeroBased, bucketWidth)?.let { return@withContext it }
        }

        // Deduplicate concurrent renders for the exact same (file, page, resolution bucket)
        val renderKey = "$key#$pageIndexZeroBased#$bucketWidth"
        if (useCache) {
            inFlightRenders[renderKey]?.let { existingDeferred ->
                val awaited = runCatching { existingDeferred.await() }.getOrNull()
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
                val awaited = runCatching { racer.await() }.getOrNull()
                if (awaited != null && !awaited.isRecycled) {
                    return@withContext awaited
                }
            }
        }

        if (!isPrefetch) activeForegroundRenders.incrementAndGet()
        val renderStartNs = System.nanoTime()
        var rendered: Bitmap? = null
        try {
            val session = acquireSession(file) ?: return@withContext null
            currentCoroutineContext().ensureActive()

            rendered = session.pageMutex.withLock {
                currentCoroutineContext().ensureActive()
                if (session.isClosed.get()) return@withLock null
                if (useCache) {
                    renderCache.get(key, pageIndexZeroBased, bucketWidth)?.let { return@withLock it }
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

                        val rawBitmap = try {
                            session.obtainScratchBitmap(width, height)
                        } catch (_: OutOfMemoryError) {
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
                            renderCache.trimToFraction(0.25f)
                            runCatching {
                                rawBitmap.copy(Bitmap.Config.RGB_565, false)
                            }.getOrNull()
                        }
                    }
                } catch (_: Exception) {
                    null
                }
            }

            if (rendered != null && useCache) {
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
     * Lightweight, concurrency-throttled page-1 thumbnail renderer for document library grids.
     * Renders directly at [maxWidthPx] (default 280px) in RGB_565 without evicting active reading
     * sessions or inflating [PdfRenderCache] with oversized 720px bitmaps.
     */
    suspend fun renderThumbnailBitmap(
        file: File,
        maxWidthPx: Int = 280
    ): Bitmap? = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        if (!file.exists() || file.length() < 16L) return@withContext null
        thumbnailSemaphore.withPermit {
            currentCoroutineContext().ensureActive()
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            var scratch: Bitmap? = null
            try {
                pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(pfd)
                if (renderer.pageCount <= 0) return@withPermit null
                renderer.openPage(0).use { page ->
                    val rawW = page.width.coerceAtLeast(1)
                    val rawH = page.height.coerceAtLeast(1)
                    val aspect = rawH.toFloat() / rawW.toFloat()
                    val width = maxWidthPx.coerceIn(120, 400)
                    val height = (width * aspect).toInt().coerceIn(120, 560)
                    scratch = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(scratch!!)
                    canvas.drawColor(Color.WHITE)
                    page.render(scratch!!, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    runCatching {
                        scratch!!.copy(Bitmap.Config.RGB_565, false)
                    }.getOrNull() ?: scratch!!.copy(Bitmap.Config.ARGB_8888, false)
                }
            } catch (_: Exception) {
                null
            } finally {
                scratch?.let { if (!it.isRecycled) runCatching { it.recycle() } }
                runCatching { renderer?.close() }
                runCatching { pfd?.close() }
            }
        }
    }

    /**
     * Pre-renders nearby pages (`currentPage - 1`, `currentPage + 1`) at base resolution
     * in the background when not already cached so page scrolling feels instantaneous.
     */
    suspend fun prefetchNearbyPages(
        file: File,
        centerPageZeroBased: Int,
        totalPages: Int,
        baseWidthPx: Int = 1080
    ) = withContext(Dispatchers.IO) {
        if (!file.exists() || totalPages <= 1) return@withContext
        val key = fileSessionKey(file)
        val bucketWidth = PdfRenderCache.quantizeTargetWidthPx(baseWidthPx, 1f)
        val neighbors = listOf(centerPageZeroBased + 1, centerPageZeroBased - 1)
            .filter { it in 0 until totalPages }
        for (neighborIdx in neighbors) {
            currentCoroutineContext().ensureActive()
            if (renderCache.get(key, neighborIdx, bucketWidth) == null) {
                if (activeForegroundRenders.get() > 0) continue
                renderPageBitmap(
                    file = file,
                    pageIndexZeroBased = neighborIdx,
                    targetWidthPx = bucketWidth,
                    zoomScale = 1f,
                    useCache = true,
                    isPrefetch = true
                )
            }
        }
    }

    suspend fun prefetchNearbyPages(
        file: File,
        centerPageNumber: Int,
        totalPages: Int,
        baseDimension: Int = 1080,
        @Suppress("UNUSED_PARAMETER") radius: Int = 1
    ) = prefetchNearbyPages(
        file = file,
        centerPageZeroBased = (centerPageNumber - 1).coerceAtLeast(0),
        totalPages = totalPages,
        baseWidthPx = baseDimension
    )
}
