package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

const val UNFILED_SUBJECT_ID = "__unfiled__"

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
    suspend fun commitAppendedPdf(previous: PdfFileEntity, newPath: String, bytes: Long, hash: String): Boolean {
        val current = getPdfFileById(previous.id) ?: return false
        if (current.subjectId != previous.subjectId) return false
        val next = previous.pageCount + 1
        if (updateAppendedPdf(previous.id, previous.localPath, previous.pageCount, previous.contentHash,
                newPath, next, bytes, hash) != 1) return false
        insertPages(listOf(PdfPageEntity(subjectId = current.subjectId, pdfFileId = current.id,
            fileName = current.displayName, pageNumber = next, extractedText = "",
            ocrProcessed = true, pageHash = "$hash:$next")))
        return true
    }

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

