package com.example.data.local

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Offline-first Room repository managing independent reading positions for:
 * 1. Every PDF document (`PdfReadingPositionEntity`)
 * 2. Every Knowledge Base list/tab view (`KnowledgeBasePositionEntity`)
 * 3. Every Knowledge Base Topic / Explanation (`TopicReadingPositionEntity`)
 *
 * Key Guarantees:
 * - Debounced writes during continuous scrolling/zooming to prevent database write storms.
 * - Per-key pending map so rapidly switching File A -> File B or Topic A -> Topic B NEVER drops
 *   or mixes pending positions across items.
 * - Immediate flush API (`flushAllPending()` / `flushPdfPosition(documentId)`) invoked on
 *   document/topic switches, screen exit, and `Activity.onPause()` / `onStop()`.
 * - Works 100% offline with Room as the single authoritative local source.
 */
class ReadingPositionRepository(
    private val dao: ReadingPositionDao,
    private val studyLocalDao: StudyLocalDao? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val externalScope: CoroutineScope = CoroutineScope(SupervisorJob() + ioDispatcher)
) {
    private val pendingPdfPositions = ConcurrentHashMap<String, PdfReadingPositionEntity>()
    private val pdfDebounceJobs = ConcurrentHashMap<String, Job>()

    private val pendingKbPositions = ConcurrentHashMap<String, KnowledgeBasePositionEntity>()
    private val kbDebounceJobs = ConcurrentHashMap<String, Job>()

    private val pendingTopicPositions = ConcurrentHashMap<String, TopicReadingPositionEntity>()
    private val topicDebounceJobs = ConcurrentHashMap<String, Job>()

    // --- PDF Reading Positions ---

    fun observePdfPosition(documentId: String): Flow<PdfReadingPositionEntity?> =
        dao.observePdfPosition(documentId)

    fun observePdfPositionsForSubject(subjectId: String): Flow<List<PdfReadingPositionEntity>> =
        dao.observePdfPositionsForSubject(subjectId)

    suspend fun getPdfPosition(
        documentId: String,
        currentPageCount: Int? = null
    ): PdfReadingPositionEntity? = withContext(ioDispatcher) {
        val raw = pendingPdfPositions[documentId] ?: dao.getPdfPosition(documentId) ?: return@withContext null
        if (currentPageCount != null && currentPageCount > 0) {
            ReadingPositionValidator.clampPdfPosition(raw, currentPageCount)
        } else {
            raw
        }
    }

    /**
     * Schedules a debounced Room write for [position]. Keeps the latest snapshot in memory
     * immediately so switching files or calling [flushAllPending] persists the exact latest state.
     */
    fun scheduleSavePdfPosition(
        position: PdfReadingPositionEntity,
        currentPageCount: Int? = null,
        debounceMs: Long = DEFAULT_PDF_DEBOUNCE_MS
    ) {
        if (position.documentId.isBlank()) return
        val normalized = if (currentPageCount != null && currentPageCount > 0) {
            ReadingPositionValidator.clampPdfPosition(position, currentPageCount)
        } else {
            position.copy(
                pageNumber = position.pageNumber.coerceAtLeast(1),
                visiblePageNumber = position.visiblePageNumber.coerceAtLeast(1),
                scrollOffsetPx = position.scrollOffsetPx.coerceAtLeast(0),
                scrollOffsetFraction = position.scrollOffsetFraction.coerceIn(0f, 1f),
                zoomScale = position.zoomScale.coerceIn(ReadingPositionValidator.MIN_ZOOM, ReadingPositionValidator.MAX_ZOOM)
            )
        }
        pendingPdfPositions[normalized.documentId] = normalized
        pdfDebounceJobs.remove(normalized.documentId)?.cancel()
        val job = externalScope.launch(ioDispatcher) {
            if (debounceMs > 0L) delay(debounceMs)
            val latest = pendingPdfPositions[normalized.documentId] ?: return@launch
            persistPdfInternal(latest)
            pendingPdfPositions.remove(normalized.documentId, latest)
            pdfDebounceJobs.remove(normalized.documentId)
        }
        pdfDebounceJobs[normalized.documentId] = job
    }

    suspend fun savePdfPositionImmediately(
        position: PdfReadingPositionEntity,
        currentPageCount: Int? = null
    ) = withContext(ioDispatcher) {
        if (position.documentId.isBlank()) return@withContext
        val normalized = if (currentPageCount != null && currentPageCount > 0) {
            ReadingPositionValidator.clampPdfPosition(position, currentPageCount)
        } else {
            position.copy(
                pageNumber = position.pageNumber.coerceAtLeast(1),
                visiblePageNumber = position.visiblePageNumber.coerceAtLeast(1),
                scrollOffsetPx = position.scrollOffsetPx.coerceAtLeast(0),
                scrollOffsetFraction = position.scrollOffsetFraction.coerceIn(0f, 1f),
                zoomScale = position.zoomScale.coerceIn(ReadingPositionValidator.MIN_ZOOM, ReadingPositionValidator.MAX_ZOOM)
            )
        }
        pdfDebounceJobs.remove(normalized.documentId)?.cancel()
        pendingPdfPositions.remove(normalized.documentId)
        persistPdfInternal(normalized)
    }

    suspend fun flushPdfPosition(documentId: String) = withContext(ioDispatcher) {
        if (documentId.isBlank()) return@withContext
        pdfDebounceJobs.remove(documentId)?.cancel()
        val pending = pendingPdfPositions.remove(documentId) ?: return@withContext
        persistPdfInternal(pending)
    }

    suspend fun deletePdfPosition(documentId: String) = withContext(ioDispatcher) {
        pdfDebounceJobs.remove(documentId)?.cancel()
        pendingPdfPositions.remove(documentId)
        dao.deletePdfPosition(documentId)
        dao.deleteKbPositionsForDocument(documentId)
        dao.deleteTopicPositionsForDocument(documentId)
    }

    suspend fun deletePositionsForSubject(subjectId: String) = withContext(ioDispatcher) {
        pendingPdfPositions.entries.removeIf { it.value.subjectId == subjectId }
        pendingKbPositions.entries.removeIf { it.value.subjectId == subjectId }
        pendingTopicPositions.entries.removeIf { it.value.subjectId == subjectId }
        dao.deletePdfPositionsForSubject(subjectId)
        dao.deleteKbPositionsForSubject(subjectId)
        dao.deleteTopicPositionsForSubject(subjectId)
    }

    private suspend fun persistPdfInternal(position: PdfReadingPositionEntity) {
        dao.upsertPdfPosition(position)
        studyLocalDao?.let { sDao ->
            runCatching { sDao.updateLastReadPage(position.documentId, position.pageNumber) }
        }
    }

    // --- Knowledge Base List/Tab Positions ---

    fun observeKbPosition(subjectId: String, documentId: String? = null): Flow<KnowledgeBasePositionEntity?> =
        dao.observeKbPosition(KnowledgeBasePositionEntity.buildScopeKey(subjectId, documentId))

    fun observeKbPositionsForSubject(subjectId: String): Flow<List<KnowledgeBasePositionEntity>> =
        dao.observeKbPositionsForSubject(subjectId)

    suspend fun getKbPosition(
        subjectId: String,
        documentId: String? = null
    ): KnowledgeBasePositionEntity? = withContext(ioDispatcher) {
        val key = KnowledgeBasePositionEntity.buildScopeKey(subjectId, documentId)
        pendingKbPositions[key] ?: dao.getKbPosition(key)
    }

    fun scheduleSaveKbPosition(
        position: KnowledgeBasePositionEntity,
        debounceMs: Long = DEFAULT_KB_DEBOUNCE_MS
    ) {
        if (position.scopeKey.isBlank()) return
        val safe = position.copy(
            listPageNumber = position.listPageNumber.coerceAtLeast(1),
            firstVisibleItemIndex = position.firstVisibleItemIndex.coerceAtLeast(0),
            firstVisibleItemScrollOffset = position.firstVisibleItemScrollOffset.coerceAtLeast(0),
            zoomScale = position.zoomScale.coerceIn(ReadingPositionValidator.MIN_ZOOM, ReadingPositionValidator.MAX_ZOOM)
        )
        pendingKbPositions[safe.scopeKey] = safe
        kbDebounceJobs.remove(safe.scopeKey)?.cancel()
        val job = externalScope.launch(ioDispatcher) {
            if (debounceMs > 0L) delay(debounceMs)
            val latest = pendingKbPositions[safe.scopeKey] ?: return@launch
            dao.upsertKbPosition(latest)
            pendingKbPositions.remove(safe.scopeKey, latest)
            kbDebounceJobs.remove(safe.scopeKey)
        }
        kbDebounceJobs[safe.scopeKey] = job
    }

    suspend fun saveKbPositionImmediately(position: KnowledgeBasePositionEntity) = withContext(ioDispatcher) {
        if (position.scopeKey.isBlank()) return@withContext
        val safe = position.copy(
            listPageNumber = position.listPageNumber.coerceAtLeast(1),
            firstVisibleItemIndex = position.firstVisibleItemIndex.coerceAtLeast(0),
            firstVisibleItemScrollOffset = position.firstVisibleItemScrollOffset.coerceAtLeast(0),
            zoomScale = position.zoomScale.coerceIn(ReadingPositionValidator.MIN_ZOOM, ReadingPositionValidator.MAX_ZOOM)
        )
        kbDebounceJobs.remove(safe.scopeKey)?.cancel()
        pendingKbPositions.remove(safe.scopeKey)
        dao.upsertKbPosition(safe)
    }

    // --- Per-Topic Reading Positions ---

    fun observeTopicPositionsForSubject(subjectId: String): Flow<List<TopicReadingPositionEntity>> =
        dao.observeTopicPositionsForSubject(subjectId)

    suspend fun getTopicPosition(
        documentId: String,
        topicId: String,
        explanationId: String = ""
    ): TopicReadingPositionEntity? = withContext(ioDispatcher) {
        val key = TopicReadingPositionEntity.buildTopicKey(documentId, topicId, explanationId)
        pendingTopicPositions[key]
            ?: dao.getTopicPosition(key)
            ?: explanationId.takeIf { it.isNotBlank() }?.let { expId ->
                pendingTopicPositions.values.firstOrNull { it.explanationId == expId }
                    ?: dao.getTopicPositionByExplanationId(expId)
            }
            ?: topicId.takeIf { it.isNotBlank() }?.let { tid ->
                dao.getTopicPositionByDocumentAndTopic(documentId, tid)
            }
    }

    fun scheduleSaveTopicPosition(
        position: TopicReadingPositionEntity,
        debounceMs: Long = DEFAULT_TOPIC_DEBOUNCE_MS
    ) {
        if (position.topicKey.isBlank()) return
        val safe = position.copy(
            firstVisibleItemIndex = position.firstVisibleItemIndex.coerceAtLeast(0),
            firstVisibleItemScrollOffset = position.firstVisibleItemScrollOffset.coerceAtLeast(0),
            scrollProgressFraction = position.scrollProgressFraction.coerceIn(0f, 1f),
            sectionIndex = position.sectionIndex.coerceAtLeast(0),
            zoomScale = position.zoomScale.coerceIn(ReadingPositionValidator.MIN_ZOOM, ReadingPositionValidator.MAX_ZOOM)
        )
        pendingTopicPositions[safe.topicKey] = safe
        topicDebounceJobs.remove(safe.topicKey)?.cancel()
        val job = externalScope.launch(ioDispatcher) {
            if (debounceMs > 0L) delay(debounceMs)
            val latest = pendingTopicPositions[safe.topicKey] ?: return@launch
            dao.upsertTopicPosition(latest)
            pendingTopicPositions.remove(safe.topicKey, latest)
            topicDebounceJobs.remove(safe.topicKey)
        }
        topicDebounceJobs[safe.topicKey] = job
    }

    suspend fun saveTopicPositionImmediately(position: TopicReadingPositionEntity) = withContext(ioDispatcher) {
        if (position.topicKey.isBlank()) return@withContext
        val safe = position.copy(
            firstVisibleItemIndex = position.firstVisibleItemIndex.coerceAtLeast(0),
            firstVisibleItemScrollOffset = position.firstVisibleItemScrollOffset.coerceAtLeast(0),
            scrollProgressFraction = position.scrollProgressFraction.coerceIn(0f, 1f),
            sectionIndex = position.sectionIndex.coerceAtLeast(0),
            zoomScale = position.zoomScale.coerceIn(ReadingPositionValidator.MIN_ZOOM, ReadingPositionValidator.MAX_ZOOM)
        )
        topicDebounceJobs.remove(safe.topicKey)?.cancel()
        pendingTopicPositions.remove(safe.topicKey)
        dao.upsertTopicPosition(safe)
    }

    // --- Global Flush (onPause, onStop, onDispose, subject close) ---

    suspend fun flushAllPending() = withContext(ioDispatcher) {
        val pdfKeys = pendingPdfPositions.keys.toList()
        for (docId in pdfKeys) {
            pdfDebounceJobs.remove(docId)?.cancel()
            val pos = pendingPdfPositions.remove(docId) ?: continue
            runCatching { persistPdfInternal(pos) }
        }
        val kbKeys = pendingKbPositions.keys.toList()
        for (scopeKey in kbKeys) {
            kbDebounceJobs.remove(scopeKey)?.cancel()
            val pos = pendingKbPositions.remove(scopeKey) ?: continue
            runCatching { dao.upsertKbPosition(pos) }
        }
        val topicKeys = pendingTopicPositions.keys.toList()
        for (topicKey in topicKeys) {
            topicDebounceJobs.remove(topicKey)?.cancel()
            val pos = pendingTopicPositions.remove(topicKey) ?: continue
            runCatching { dao.upsertTopicPosition(pos) }
        }
    }

    fun flushAllPendingAsync() {
        externalScope.launch(ioDispatcher) {
            flushAllPending()
        }
    }

    companion object {
        const val DEFAULT_PDF_DEBOUNCE_MS = 420L
        const val DEFAULT_KB_DEBOUNCE_MS = 320L
        const val DEFAULT_TOPIC_DEBOUNCE_MS = 320L
    }
}
