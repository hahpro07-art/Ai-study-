package com.example.data.local

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Independent, offline-first Room repository managing per-document PDF reading positions.
 *
 * Guarantees:
 * - Each PDF document (`documentId`) keeps its own independent page number, visible page,
 *   pixel scroll offset, relative scroll fraction, horizontal pan offset, and zoom scale.
 * - Switching files flushes the active file before loading the next file so fast switching
 *   never bleeds coordinates or pages between documents.
 * - High-frequency scroll/zoom updates are debounced cleanly in memory while explicit navigation,
 *   document switches, viewer disposal, and lifecycle backgrounding flush immediately to Room.
 */
class ReadingPositionRepository(
    private val localDao: StudyLocalDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val dbMutex = Mutex()
    private val cache = ConcurrentHashMap<String, PdfReadingPositionEntity>()
    private val pendingWrites = ConcurrentHashMap<String, PdfReadingPositionEntity>()
    private val debounceJobs = ConcurrentHashMap<String, Job>()

    suspend fun getPosition(
        documentId: String,
        subjectId: String,
        fallbackLastReadPage: Int = 1,
        maxPageCount: Int = Int.MAX_VALUE
    ): PdfReadingPositionEntity {
        val safeMax = maxPageCount.coerceAtLeast(1)
        val cachedOrPending = pendingWrites[documentId] ?: cache[documentId]
        if (cachedOrPending != null) {
            return normalize(cachedOrPending, safeMax)
        }

        val fromDb = withContext(ioDispatcher) {
            localDao.getPdfReadingPosition(documentId)
        }
        if (fromDb != null) {
            val normalized = normalize(fromDb, safeMax)
            cache[documentId] = normalized
            return normalized
        }

        val fallbackPage = fallbackLastReadPage.coerceIn(1, safeMax)
        return PdfReadingPositionEntity(
            documentId = documentId,
            subjectId = subjectId,
            pageNumber = fallbackPage,
            visiblePageNumber = fallbackPage,
            scrollOffsetPx = 0,
            scrollOffsetFraction = 0f,
            horizontalOffsetPx = 0,
            zoomScale = 1f,
            lastOpenedAtMillis = System.currentTimeMillis()
        ).also { cache[documentId] = it }
    }

    fun peekCachedPosition(documentId: String): PdfReadingPositionEntity? =
        pendingWrites[documentId] ?: cache[documentId]

    fun scheduleDebouncedSave(
        position: PdfReadingPositionEntity,
        debounceMs: Long = 220L
    ) {
        if (position.documentId.isBlank()) return
        val normalized = normalize(position, Int.MAX_VALUE)
        cache[normalized.documentId] = normalized
        pendingWrites[normalized.documentId] = normalized

        debounceJobs.remove(normalized.documentId)?.cancel()
        debounceJobs[normalized.documentId] = scope.launch {
            delay(debounceMs)
            flushDocumentNow(normalized.documentId)
        }
    }

    suspend fun savePositionNow(position: PdfReadingPositionEntity) {
        if (position.documentId.isBlank()) return
        val normalized = normalize(position, Int.MAX_VALUE)
        debounceJobs.remove(normalized.documentId)?.cancel()
        pendingWrites.remove(normalized.documentId)
        cache[normalized.documentId] = normalized

        withContext(ioDispatcher + NonCancellable) {
            dbMutex.withLock {
                localDao.upsertPdfReadingPosition(normalized)
                localDao.updateLastReadPage(normalized.documentId, normalized.pageNumber)
            }
        }
    }

    suspend fun flushDocumentNow(documentId: String) {
        if (documentId.isBlank()) return
        debounceJobs.remove(documentId)?.cancel()
        val dirty = pendingWrites.remove(documentId) ?: return
        cache[documentId] = dirty
        withContext(ioDispatcher + NonCancellable) {
            dbMutex.withLock {
                localDao.upsertPdfReadingPosition(dirty)
                localDao.updateLastReadPage(dirty.documentId, dirty.pageNumber)
            }
        }
    }

    suspend fun flushAllPending() {
        val docIds = pendingWrites.keys().toList()
        if (docIds.isEmpty()) return
        for (docId in docIds) {
            flushDocumentNow(docId)
        }
    }

    fun flushAllPendingAsync() {
        scope.launch {
            flushAllPending()
        }
    }

    suspend fun clearForDocument(documentId: String) {
        if (documentId.isBlank()) return
        debounceJobs.remove(documentId)?.cancel()
        pendingWrites.remove(documentId)
        cache.remove(documentId)
        withContext(ioDispatcher + NonCancellable) {
            dbMutex.withLock {
                localDao.deletePdfReadingPosition(documentId)
            }
        }
    }

    /**
     * Cancels all pending debounce jobs and closes the internal coroutine scope.
     * Call [flushAllPending] prior to [close] when shutting down a ViewModel session.
     */
    fun close() {
        debounceJobs.values.forEach { it.cancel() }
        debounceJobs.clear()
        scope.cancel()
    }

    private fun normalize(
        entity: PdfReadingPositionEntity,
        maxPageCount: Int
    ): PdfReadingPositionEntity {
        val clampedPage = entity.pageNumber.coerceIn(1, maxPageCount.coerceAtLeast(1))
        val clampedVisible = entity.visiblePageNumber.coerceIn(1, maxPageCount.coerceAtLeast(1))
        return entity.copy(
            pageNumber = clampedPage,
            visiblePageNumber = clampedVisible,
            scrollOffsetPx = entity.scrollOffsetPx.coerceAtLeast(0),
            scrollOffsetFraction = entity.scrollOffsetFraction.coerceIn(0f, 1f),
            zoomScale = com.example.core.PdfReadingZoom.clamp(entity.zoomScale)
        )
    }
}
