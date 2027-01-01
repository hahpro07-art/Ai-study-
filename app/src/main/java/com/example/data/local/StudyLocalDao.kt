package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class PageListReference(val id: String, val pages: String)

const val UNFILED_SUBJECT_ID = "__unfiled__"

data class PageEditSnapshot(
    val page: PdfPageEntity?, val marks: List<PdfAnnotationEntity>, val chunks: List<PdfChunkEntity>,
    val blocks: List<DocumentBlockEntity>, val checkpoints: List<PageProcessingCheckpointEntity>,
    val semantic: List<PageListReference>, val topics: List<PageListReference>,
    val explanations: List<PageListReference>, val versions: List<PageListReference>,
    val anchors: List<PageAnchor>, val courses: List<PageSpan>, val diagrams: String
)
data class PageAnchor(val id: String, val pageNumber: Int)
data class PageSpan(val id: String, val startPage: Int, val endPage: Int)

@Dao
interface StudyLocalDao {
    @Query("SELECT * FROM pdf_files WHERE subjectId = :subjectId AND isTrashed = 0 ORDER BY sortOrder ASC, addedAtMillis ASC")
    fun observePdfFiles(subjectId: String): Flow<List<PdfFileEntity>>

    @Query("SELECT * FROM pdf_files WHERE subjectId = :subjectId AND isTrashed = 0 ORDER BY sortOrder ASC, addedAtMillis ASC")
    suspend fun getPdfFiles(subjectId: String): List<PdfFileEntity>

    @Query("SELECT * FROM pdf_files WHERE subjectId = :subjectId ORDER BY sortOrder ASC, addedAtMillis ASC")
    suspend fun getAllPdfFilesForSubjectIncludingTrash(subjectId: String): List<PdfFileEntity>

    @Query("SELECT * FROM pdf_files WHERE isTrashed = 0 ORDER BY addedAtMillis DESC")
    fun observeAllActivePdfFiles(): Flow<List<PdfFileEntity>>

    @Query("SELECT * FROM pdf_files WHERE isTrashed = 1 ORDER BY trashedAtMillis DESC")
    fun observeTrashedPdfFiles(): Flow<List<PdfFileEntity>>

    @Query("SELECT * FROM pdf_files WHERE isTrashed = 1")
    suspend fun getTrashedPdfFiles(): List<PdfFileEntity>

    @Query("SELECT * FROM pdf_files WHERE id = :pdfFileId LIMIT 1")
    suspend fun getPdfFileById(pdfFileId: String): PdfFileEntity?

    @Upsert
    suspend fun upsertPdfFile(file: PdfFileEntity)

    // Append without replacing the parent row or touching its existing pages, chunks or ink.
    @Query("UPDATE pdf_files SET localPath = :newPath, pageCount = :newCount, fileSizeBytes = :bytes, contentHash = :hash WHERE id = :id AND localPath = :oldPath AND pageCount = :oldCount AND contentHash = :oldHash AND isTrashed = 0")
    suspend fun updateAppendedPdf(id: String, oldPath: String, oldCount: Int, oldHash: String,
        newPath: String, newCount: Int, bytes: Long, hash: String): Int

    @Transaction
    suspend fun commitAppendedPdf(previous: PdfFileEntity, newPath: String, bytes: Long, hash: String, insertAt: Int = previous.pageCount + 1): Boolean {
        val current = getPdfFileById(previous.id) ?: return false
        if (current.subjectId != previous.subjectId) return false
        val next = previous.pageCount + 1
        require(insertAt in 1..next)
        if (updateAppendedPdf(previous.id, previous.localPath, previous.pageCount, previous.contentHash,
                newPath, next, bytes, hash) != 1) return false
        remapPages(current, insertAt, next, 1)
        insertPages(listOf(PdfPageEntity(subjectId = current.subjectId, pdfFileId = current.id,
            fileName = current.displayName, pageNumber = insertAt, extractedText = "",
            ocrProcessed = true, pageHash = "$hash:$insertAt")))
        return true
    }

    @Query("DELETE FROM pdf_pages WHERE pdfFileId = :id AND pageNumber = :at AND pageHash = :hash")
    suspend fun removeInsertedPage(id: String, at: Int, hash: String): Int

    @Transaction
    suspend fun undoPageInsertion(before: PdfFileEntity, after: PdfFileEntity, at: Int): Boolean {
        val current = getPdfFileById(before.id) ?: return false
        if (current.isTrashed || current.subjectId != before.subjectId || current.contentHash != after.contentHash ||
            current.localPath != after.localPath || current.pageCount != before.pageCount + 1) return false
        if (getAnnotationsForPage(before.id, at).any { it.noteTitle != "knowra_custom_layer_v1" }) return false
        if (removeInsertedPage(before.id, at, "${after.contentHash}:$at") != 1) return false
        check(updateAppendedPdf(before.id, after.localPath, after.pageCount, after.contentHash,
            before.localPath, before.pageCount, before.fileSizeBytes, before.contentHash) == 1)
        remapPages(current, at + 1, current.pageCount, -1)
        clampFilePage(before.id, before.pageCount)
        clampAfterRemoval(before.id, before.pageCount)
        return true
    }

    @Query("UPDATE pdf_files SET lastReadPage = MIN(lastReadPage, :count) WHERE id = :id")
    suspend fun clampFilePage(id: String, count: Int)

    @Query("UPDATE pdf_reading_positions SET pageNumber = MIN(pageNumber, :count), visiblePageNumber = MIN(visiblePageNumber, :count) WHERE documentId = :id")
    suspend fun clampAfterRemoval(id: String, count: Int)

    suspend fun remapPages(previous: PdfFileEntity, insertAt: Int, next: Int, delta: Int, references: Boolean = true) {
        if (insertAt < next || delta < 0) {
            stageShiftedPages(previous.id, insertAt, next)
            finishShiftedPages(previous.id, next, delta)
            shiftChunks(previous.id, insertAt, delta)
            shiftAnnotations(previous.id, insertAt, delta)
            shiftReadingPosition(previous.id, insertAt, delta)
            shiftDocumentBlocks(previous.id, insertAt, delta)
            stageCheckpoints(previous.id, insertAt, next)
            finishCheckpoints(previous.id, next, delta)
            if (!references) return
            shiftExplanationPage(previous.id, insertAt, delta)
            shiftCourseTopics(previous.subjectId, previous.displayName, insertAt, delta)
            updateInsertedFileMetadata(previous.id, insertAt, delta,
                previous.diagramPages().sorted().joinToString(",") { (if (it >= insertAt) it + delta else it).toString() })
            fun csv(pages: String) = pages.split(',').mapNotNull { it.trim().toIntOrNull() }
                .joinToString(",") { (if (it >= insertAt) it + delta else it).toString() }
            fun json(pages: String): String {
                val array = org.json.JSONArray(pages)
                return org.json.JSONArray().apply {
                    for (i in 0 until array.length()) {
                        val page = array.getInt(i)
                        put(if (page >= insertAt) page + delta else page)
                    }
                }.toString()
            }
            for (ref in semanticPageLists(previous.id)) updateSemanticPageList(ref.id, csv(ref.pages))
            for (ref in topicPageLists(previous.id)) updateTopicPageList(ref.id, json(ref.pages))
            for (ref in explanationPageLists(previous.id)) updateExplanationPageList(ref.id, json(ref.pages))
            for (ref in versionPageLists(previous.id)) updateVersionPageList(ref.id, json(ref.pages))
        }
    }

    @Query("SELECT * FROM pdf_chunks WHERE pdfFileId = :id AND pageNumber = :at")
    suspend fun pageChunks(id: String, at: Int): List<PdfChunkEntity>
    @Query("SELECT * FROM document_blocks WHERE documentId = :id AND pageNumber = :at")
    suspend fun pageBlocks(id: String, at: Int): List<DocumentBlockEntity>
    @Query("SELECT * FROM page_processing_checkpoints WHERE documentId = :id AND pageNumber = :at")
    suspend fun pageCheckpoints(id: String, at: Int): List<PageProcessingCheckpointEntity>
    @Query("SELECT explanationId AS id, pageNumber FROM topic_explanations WHERE documentId = :id")
    suspend fun pageAnchors(id: String): List<PageAnchor>
    @Query("SELECT id, startPage, endPage FROM course_topics WHERE subjectId = :sid AND sourceFileName = :name")
    suspend fun pageSpans(sid: String, name: String): List<PageSpan>
    @Query("UPDATE topic_explanations SET pageNumber = :at WHERE explanationId = :id")
    suspend fun setAnchorPage(id: String, at: Int)
    @Query("UPDATE course_topics SET startPage = :start, endPage = :end WHERE id = :id")
    suspend fun setPageSpan(id: String, start: Int, end: Int)
    @Query("UPDATE pdf_files SET diagramPageNumbersCsv = :csv WHERE id = :id")
    suspend fun setPageDiagrams(id: String, csv: String)
    @Query("DELETE FROM pdf_pages WHERE pdfFileId = :id AND pageNumber = :at")
    suspend fun detachPage(id: String, at: Int)
    @Query("DELETE FROM document_blocks WHERE documentId = :id AND pageNumber = :at")
    suspend fun detachBlocks(id: String, at: Int)
    @Query("DELETE FROM page_processing_checkpoints WHERE documentId = :id AND pageNumber = :at")
    suspend fun detachCheckpoints(id: String, at: Int)
    @Insert
    suspend fun attachBlocks(rows: List<DocumentBlockEntity>)
    @Insert
    suspend fun attachCheckpoints(rows: List<PageProcessingCheckpointEntity>)

    @Transaction
    suspend fun changePageOrder(before: PdfFileEntity, after: PdfFileEntity, from: Int, to: Int?,
        restore: PageEditSnapshot? = null): PageEditSnapshot {
        val id = before.id
        val undo = restore != null
        val old = if (undo) after else before
        val target = if (undo) before else after
        val remove = if (undo) to else from
        val insert = if (undo) from else to
        require(from in 1..before.pageCount && (to == null || to in 1..before.pageCount))
        require(after.pageCount > 0 && after.pageCount == before.pageCount - (if (to == null) 1 else 0))
        check(updateAppendedPdf(id, old.localPath, old.pageCount, old.contentHash,
            target.localPath, target.pageCount, target.fileSizeBytes, target.contentHash) == 1)
        val snapshot = restore ?: PageEditSnapshot(getPage(id, from),
            getAnnotationsForPage(id, from).filterNot { it.noteTitle == "knowra_custom_layer_v1" },
            pageChunks(id, from), pageBlocks(id, from), pageCheckpoints(id, from),
            semanticPageLists(id), topicPageLists(id), explanationPageLists(id), versionPageLists(id),
            pageAnchors(id), pageSpans(before.subjectId, before.displayName), before.diagramPageNumbersCsv)
        if (remove != null) {
            detachPage(id, remove)
            detachBlocks(id, remove)
            detachCheckpoints(id, remove)
            deleteChunksForPage(id, remove)
            snapshot.marks.map { it.id }.chunked(500).forEach { deleteAnnotationsByIds(it) }
            remapPages(old, remove + 1, old.pageCount, -1, false)
        }
        if (insert != null) {
            remapPages(old, insert, target.pageCount, 1, false)
            snapshot.page?.let { insertPages(listOf(it.copy(pageNumber = insert))) }
            insertChunks(snapshot.chunks.map { it.copy(pageNumber = insert) })
            attachBlocks(snapshot.blocks.map { it.copy(pageNumber = insert) })
            attachCheckpoints(snapshot.checkpoints.map { it.copy(pageNumber = insert, checkpointId = "$id::p$insert") })
            upsertAnnotations(snapshot.marks.map { it.copy(pageNumber = insert) })
        }
        fun mapped(n: Int): Int? {
            if (undo || n < 1) return n
            if (n == from) return to
            val remaining = if (n > from) n - 1 else n
            return if (to != null && remaining >= to) remaining + 1 else remaining
        }
        fun csv(value: String) = value.split(',').mapNotNull { it.trim().toIntOrNull()?.let(::mapped) }.joinToString(",")
        fun json(value: String): String {
            val source = org.json.JSONArray(value)
            val result = org.json.JSONArray()
            for (i in 0 until source.length()) mapped(source.getInt(i))?.let { result.put(it) }
            return result.toString()
        }
        snapshot.semantic.forEach { updateSemanticPageList(it.id, csv(it.pages)) }
        snapshot.topics.forEach { updateTopicPageList(it.id, json(it.pages)) }
        snapshot.explanations.forEach { updateExplanationPageList(it.id, json(it.pages)) }
        snapshot.versions.forEach { updateVersionPageList(it.id, json(it.pages)) }
        snapshot.anchors.forEach { setAnchorPage(it.id, mapped(it.pageNumber) ?: 0) }
        snapshot.courses.forEach {
            val boundaries = listOfNotNull(mapped(it.startPage), mapped(it.endPage),
                if (from in it.startPage..it.endPage) mapped(from) else null,
                if (it.startPage == from && from < it.endPage) mapped(from + 1) else null,
                if (it.endPage == from && from > it.startPage) mapped(from - 1) else null)
            setPageSpan(it.id, boundaries.minOrNull() ?: 0, boundaries.maxOrNull() ?: 0)
        }
        setPageDiagrams(id, csv(snapshot.diagrams))
        clampFilePage(id, target.pageCount)
        clampAfterRemoval(id, target.pageCount)
        return snapshot
    }

    // Two-phase shift avoids violating the unique (file, page) index in SQLite.
    @Query("UPDATE pdf_pages SET pageNumber = pageNumber + :offset WHERE pdfFileId = :id AND pageNumber >= :at")
    suspend fun stageShiftedPages(id: String, at: Int, offset: Int)
    @Query("UPDATE pdf_pages SET pageNumber = pageNumber - :offset + :delta WHERE pdfFileId = :id AND pageNumber > :offset")
    suspend fun finishShiftedPages(id: String, offset: Int, delta: Int)
    @Query("UPDATE pdf_chunks SET pageNumber = pageNumber + :delta WHERE pdfFileId = :id AND pageNumber >= :at")
    suspend fun shiftChunks(id: String, at: Int, delta: Int)
    @Query("UPDATE pdf_annotations SET pageNumber = pageNumber + :delta WHERE pdfFileId = :id AND pageNumber >= :at AND noteTitle != 'knowra_custom_layer_v1'")
    suspend fun shiftAnnotations(id: String, at: Int, delta: Int)
    @Query("UPDATE pdf_reading_positions SET pageNumber = pageNumber + CASE WHEN pageNumber >= :at THEN :delta ELSE 0 END, visiblePageNumber = visiblePageNumber + CASE WHEN visiblePageNumber >= :at THEN :delta ELSE 0 END WHERE documentId = :id")
    suspend fun shiftReadingPosition(id: String, at: Int, delta: Int)
    @Query("UPDATE pdf_files SET lastReadPage = lastReadPage + CASE WHEN lastReadPage >= :at THEN :delta ELSE 0 END, diagramPageNumbersCsv = :diagrams WHERE id = :id")
    suspend fun updateInsertedFileMetadata(id: String, at: Int, delta: Int, diagrams: String)
    @Query("UPDATE document_blocks SET pageNumber = pageNumber + :delta WHERE documentId = :id AND pageNumber >= :at")
    suspend fun shiftDocumentBlocks(id: String, at: Int, delta: Int)
    @Query("UPDATE page_processing_checkpoints SET checkpointId = checkpointId || ':shift', pageNumber = pageNumber + :offset WHERE documentId = :id AND pageNumber >= :at")
    suspend fun stageCheckpoints(id: String, at: Int, offset: Int)
    @Query("UPDATE page_processing_checkpoints SET checkpointId = documentId || '::p' || (pageNumber - :offset + :delta), pageNumber = pageNumber - :offset + :delta WHERE documentId = :id AND pageNumber > :offset")
    suspend fun finishCheckpoints(id: String, offset: Int, delta: Int)
    @Query("UPDATE topic_explanations SET pageNumber = pageNumber + :delta WHERE documentId = :id AND pageNumber >= :at")
    suspend fun shiftExplanationPage(id: String, at: Int, delta: Int)
    @Query("UPDATE course_topics SET startPage = startPage + CASE WHEN startPage >= :at THEN :delta ELSE 0 END, endPage = endPage + CASE WHEN endPage >= :at THEN :delta ELSE 0 END WHERE subjectId = :subject AND sourceFileName = :name")
    suspend fun shiftCourseTopics(subject: String, name: String, at: Int, delta: Int)
    @Query("SELECT chunkId AS id, pageNumbersCsv AS pages FROM semantic_chunks WHERE documentId = :id")
    suspend fun semanticPageLists(id: String): List<PageListReference>
    @Query("UPDATE semantic_chunks SET pageNumbersCsv = :pages WHERE chunkId = :id")
    suspend fun updateSemanticPageList(id: String, pages: String)
    @Query("SELECT topicId AS id, pageNumbersJson AS pages FROM knowledge_topics WHERE documentId = :id")
    suspend fun topicPageLists(id: String): List<PageListReference>
    @Query("UPDATE knowledge_topics SET pageNumbersJson = :pages WHERE topicId = :id")
    suspend fun updateTopicPageList(id: String, pages: String)
    @Query("SELECT explanationId AS id, sourcePageNumbersJson AS pages FROM topic_explanations WHERE documentId = :id")
    suspend fun explanationPageLists(id: String): List<PageListReference>
    @Query("UPDATE topic_explanations SET sourcePageNumbersJson = :pages WHERE explanationId = :id")
    suspend fun updateExplanationPageList(id: String, pages: String)
    @Query("SELECT versionId AS id, sourcePageNumbersJson AS pages FROM topic_explanation_versions WHERE documentId = :id")
    suspend fun versionPageLists(id: String): List<PageListReference>
    @Query("UPDATE topic_explanation_versions SET sourcePageNumbersJson = :pages WHERE versionId = :id")
    suspend fun updateVersionPageList(id: String, pages: String)

    @Query("UPDATE pdf_files SET ocrApplied = :ocrApplied, diagramPageNumbersCsv = :diagramCsv WHERE id = :pdfFileId")
    suspend fun updatePdfOcrMetadata(pdfFileId: String, ocrApplied: Boolean, diagramCsv: String)

    @Query("UPDATE pdf_files SET isTrashed = :isTrashed, trashedAtMillis = :trashedAtMillis WHERE id = :pdfFileId")
    suspend fun setPdfTrashed(pdfFileId: String, isTrashed: Boolean, trashedAtMillis: Long)

    @Query("UPDATE pdf_files SET displayName = :newName WHERE id = :pdfFileId")
    suspend fun renamePdfFile(pdfFileId: String, newName: String)

    @Query("UPDATE pdf_pages SET fileName = :newName WHERE pdfFileId = :pdfFileId")
    suspend fun updatePagesFileName(pdfFileId: String, newName: String)

    @Query("UPDATE pdf_chunks SET fileName = :newName WHERE pdfFileId = :pdfFileId")
    suspend fun updateChunksFileName(pdfFileId: String, newName: String)

    @Query("UPDATE pdf_files SET subjectId = :targetSubjectId, sortOrder = :sortOrder WHERE id = :pdfFileId")
    suspend fun movePdfFileToSubject(pdfFileId: String, targetSubjectId: String, sortOrder: Int)

    @Query("UPDATE pdf_pages SET subjectId = :targetSubjectId WHERE pdfFileId = :pdfFileId")
    suspend fun movePdfPagesToSubject(pdfFileId: String, targetSubjectId: String)

    @Query("UPDATE pdf_chunks SET subjectId = :targetSubjectId WHERE pdfFileId = :pdfFileId")
    suspend fun movePdfChunksToSubject(pdfFileId: String, targetSubjectId: String)

    @Query("UPDATE pdf_annotations SET subjectId = :targetSubjectId WHERE pdfFileId = :pdfFileId")
    suspend fun movePdfAnnotationsToSubject(pdfFileId: String, targetSubjectId: String)

    @Query("UPDATE pdf_reading_positions SET subjectId = :targetSubjectId WHERE documentId = :pdfFileId")
    suspend fun movePdfReadingPositionToSubject(pdfFileId: String, targetSubjectId: String)

    @Query("UPDATE pdf_files SET sortOrder = :order WHERE id = :pdfFileId")
    suspend fun updatePdfSortOrder(pdfFileId: String, order: Int)

    @Query("UPDATE pdf_files SET lastReadPage = :page WHERE id = :pdfFileId")
    suspend fun updateLastReadPage(pdfFileId: String, page: Int)

    @Query("DELETE FROM pdf_files WHERE id = :pdfFileId")
    suspend fun deletePdfFile(pdfFileId: String)

    @Query("DELETE FROM pdf_files WHERE isTrashed = 1")
    suspend fun deleteAllTrashedPdfFiles()

    @Query("DELETE FROM pdf_files WHERE subjectId = :subjectId")
    suspend fun deletePdfFilesBySubject(subjectId: String)

    // Pages
    @Query("SELECT * FROM pdf_pages WHERE pdfFileId = :pdfFileId ORDER BY pageNumber ASC")
    fun observePagesForFile(pdfFileId: String): Flow<List<PdfPageEntity>>

    @Query("SELECT * FROM pdf_pages WHERE pdfFileId = :pdfFileId AND pageNumber = :pageNumber LIMIT 1")
    suspend fun getPage(pdfFileId: String, pageNumber: Int): PdfPageEntity?

    @Query(
        "SELECT * FROM pdf_pages WHERE subjectId = :subjectId " +
            "AND pdfFileId NOT IN (SELECT id FROM pdf_files WHERE isTrashed = 1) " +
            "ORDER BY pdfFileId ASC, pageNumber ASC"
    )
    suspend fun getPagesForSubject(subjectId: String): List<PdfPageEntity>

    @Query(
        "SELECT * FROM pdf_pages WHERE subjectId = :subjectId " +
            "AND pdfFileId NOT IN (SELECT id FROM pdf_files WHERE isTrashed = 1) " +
            "ORDER BY pdfFileId ASC, pageNumber ASC"
    )
    fun observePagesForSubject(subjectId: String): Flow<List<PdfPageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPages(pages: List<PdfPageEntity>)

    @Query("DELETE FROM pdf_pages WHERE pdfFileId = :pdfFileId")
    suspend fun deletePagesForFile(pdfFileId: String)

    @Query("DELETE FROM pdf_pages WHERE pdfFileId = :pdfFileId AND pageNumber > :maxPageNumber")
    suspend fun deletePagesAboveNumber(pdfFileId: String, maxPageNumber: Int)

    @Query(
        "UPDATE pdf_pages SET extractedText = :text, ocrProcessed = :ocrProcessed, hasDiagramOrImage = :hasDiagram " +
            "WHERE pdfFileId = :pdfFileId AND pageNumber = :pageNumber"
    )
    suspend fun updatePageText(
        pdfFileId: String,
        pageNumber: Int,
        text: String,
        ocrProcessed: Boolean,
        hasDiagram: Boolean
    )

    @Query("SELECT * FROM pdf_files WHERE isTrashed = 0 ORDER BY addedAtMillis DESC")
    suspend fun getAllActivePdfFilesSnapshot(): List<PdfFileEntity>

    @Query("SELECT COUNT(*) FROM pdf_files WHERE isTrashed = 0 AND contentHash = :contentHash AND id != :excludeDocumentId")
    suspend fun countActiveFilesByContentHash(contentHash: String, excludeDocumentId: String): Int

    // Chunks
    @Query(
        "SELECT * FROM pdf_chunks WHERE subjectId = :subjectId " +
            "AND pdfFileId NOT IN (SELECT id FROM pdf_files WHERE isTrashed = 1)"
    )
    suspend fun getChunksForSubject(subjectId: String): List<PdfChunkEntity>

    @Query(
        "SELECT * FROM pdf_chunks WHERE subjectId = :subjectId " +
            "AND pdfFileId NOT IN (SELECT id FROM pdf_files WHERE isTrashed = 1)"
    )
    fun observeChunksForSubject(subjectId: String): Flow<List<PdfChunkEntity>>

    @Query(
        "SELECT c.* FROM pdf_chunks c INNER JOIN pdf_files f ON c.pdfFileId = f.id " +
            "WHERE c.subjectId = :subjectId AND f.isTrashed = 0"
    )
    suspend fun getActiveChunksForSubject(subjectId: String): List<PdfChunkEntity>

    @Query(
        "SELECT c.* FROM pdf_chunks c INNER JOIN pdf_files f ON c.pdfFileId = f.id " +
            "WHERE f.isTrashed = 0 ORDER BY c.subjectId ASC, c.pdfFileId ASC, c.pageNumber ASC, c.chunkIndex ASC"
    )
    suspend fun getAllActiveChunksForGlobalSearch(): List<PdfChunkEntity>

    @Query("SELECT * FROM pdf_chunks WHERE pdfFileId = :pdfFileId")
    suspend fun getChunksForFile(pdfFileId: String): List<PdfChunkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChunks(chunks: List<PdfChunkEntity>)

    @Query("DELETE FROM pdf_chunks WHERE pdfFileId = :pdfFileId")
    suspend fun deleteChunksForFile(pdfFileId: String)

    @Query("DELETE FROM pdf_chunks WHERE pdfFileId = :pdfFileId AND pageNumber = :pageNumber")
    suspend fun deleteChunksForPage(pdfFileId: String, pageNumber: Int)

    // PDF Annotations
    @Query("SELECT * FROM pdf_annotations WHERE pdfFileId = :pdfFileId ORDER BY pageNumber ASC, createdAtMillis ASC")
    fun observeAnnotationsForFile(pdfFileId: String): Flow<List<PdfAnnotationEntity>>

    @Query("SELECT * FROM pdf_annotations WHERE pdfFileId = :pdfFileId ORDER BY pageNumber ASC, createdAtMillis ASC")
    suspend fun getAnnotationsForFile(pdfFileId: String): List<PdfAnnotationEntity>

    @Query("SELECT * FROM pdf_annotations WHERE pdfFileId = :pdfFileId AND pageNumber = :pageNumber ORDER BY createdAtMillis ASC")
    suspend fun getAnnotationsForPage(pdfFileId: String, pageNumber: Int): List<PdfAnnotationEntity>

    @Query("SELECT * FROM pdf_annotations WHERE id = :annotationId LIMIT 1")
    suspend fun getAnnotationById(annotationId: String): PdfAnnotationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAnnotation(annotation: PdfAnnotationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAnnotations(annotations: List<PdfAnnotationEntity>)

    @Query("DELETE FROM pdf_annotations WHERE id = :annotationId")
    suspend fun deleteAnnotationById(annotationId: String)

    @Query("DELETE FROM pdf_annotations WHERE id IN (:annotationIds)")
    suspend fun deleteAnnotationsByIds(annotationIds: List<String>)

    @Transaction
    suspend fun replaceAnnotationRows(oldIds: List<String>, newRows: List<PdfAnnotationEntity>) {
        if (oldIds.isNotEmpty()) deleteAnnotationsByIds(oldIds)
        if (newRows.isNotEmpty()) upsertAnnotations(newRows)
    }

    @Query("DELETE FROM pdf_annotations WHERE pdfFileId = :pdfFileId AND pageNumber = :pageNumber")
    suspend fun deleteAnnotationsForPage(pdfFileId: String, pageNumber: Int)

    // PDF Reading Positions (Independent per-document persistence)
    @Query("SELECT * FROM pdf_reading_positions WHERE documentId = :documentId LIMIT 1")
    suspend fun getPdfReadingPosition(documentId: String): PdfReadingPositionEntity?

    @Query("SELECT * FROM pdf_reading_positions WHERE subjectId = :subjectId ORDER BY lastOpenedAtMillis DESC")
    suspend fun getPdfReadingPositionsForSubject(subjectId: String): List<PdfReadingPositionEntity>

    @Query("SELECT * FROM pdf_reading_positions ORDER BY lastOpenedAtMillis DESC LIMIT :limit")
    suspend fun getRecentReadingPositions(limit: Int = 10): List<PdfReadingPositionEntity>

    @Query("SELECT documentId FROM pdf_reading_positions WHERE lastOpenedAtMillis > 0 ORDER BY lastOpenedAtMillis DESC, documentId")
    fun observeRecentlyOpenedIds(): kotlinx.coroutines.flow.Flow<List<String>>

    @Upsert
    suspend fun upsertPdfReadingPosition(position: PdfReadingPositionEntity)

    @Query("DELETE FROM pdf_reading_positions WHERE documentId = :documentId")
    suspend fun deletePdfReadingPosition(documentId: String)

    // --- BACKUP & RESTORE QUERIES ---
    @Query("SELECT * FROM pdf_files ORDER BY addedAtMillis ASC")
    suspend fun getAllPdfFilesForBackup(): List<PdfFileEntity>

    @Query("SELECT * FROM pdf_pages ORDER BY pdfFileId ASC, pageNumber ASC")
    suspend fun getAllPdfPagesForBackup(): List<PdfPageEntity>

    @Query("SELECT * FROM pdf_chunks ORDER BY pdfFileId ASC, pageNumber ASC, chunkIndex ASC")
    suspend fun getAllPdfChunksForBackup(): List<PdfChunkEntity>

    @Query("SELECT * FROM pdf_annotations ORDER BY pdfFileId ASC, pageNumber ASC, createdAtMillis ASC")
    suspend fun getAllPdfAnnotationsForBackup(): List<PdfAnnotationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPdfFilesForRestore(files: List<PdfFileEntity>)

    @Query("DELETE FROM pdf_annotations")
    suspend fun deleteAllPdfAnnotations()

    @Query("DELETE FROM pdf_chunks")
    suspend fun deleteAllPdfChunks()

    @Query("DELETE FROM pdf_pages")
    suspend fun deleteAllPdfPages()

    @Query("DELETE FROM pdf_files")
    suspend fun deleteAllPdfFiles()
}

