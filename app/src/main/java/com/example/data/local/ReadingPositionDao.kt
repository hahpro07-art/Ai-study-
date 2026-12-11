package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ReadingPositionDao {

    // --- PDF Reading Positions ---
    @Query("SELECT * FROM pdf_reading_positions WHERE documentId = :documentId LIMIT 1")
    suspend fun getPdfPosition(documentId: String): PdfReadingPositionEntity?

    @Query("SELECT * FROM pdf_reading_positions WHERE documentId = :documentId LIMIT 1")
    fun observePdfPosition(documentId: String): Flow<PdfReadingPositionEntity?>

    @Query("SELECT * FROM pdf_reading_positions WHERE subjectId = :subjectId ORDER BY lastReadAtMillis DESC")
    fun observePdfPositionsForSubject(subjectId: String): Flow<List<PdfReadingPositionEntity>>

    @Query("SELECT * FROM pdf_reading_positions WHERE subjectId = :subjectId ORDER BY lastReadAtMillis DESC")
    suspend fun getPdfPositionsForSubject(subjectId: String): List<PdfReadingPositionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPdfPosition(position: PdfReadingPositionEntity)

    @Query("DELETE FROM pdf_reading_positions WHERE documentId = :documentId")
    suspend fun deletePdfPosition(documentId: String)

    @Query("DELETE FROM pdf_reading_positions WHERE subjectId = :subjectId")
    suspend fun deletePdfPositionsForSubject(subjectId: String)

    // --- Knowledge Base List/Tab Reading Positions ---
    @Query("SELECT * FROM kb_reading_positions WHERE scopeKey = :scopeKey LIMIT 1")
    suspend fun getKbPosition(scopeKey: String): KnowledgeBasePositionEntity?

    @Query("SELECT * FROM kb_reading_positions WHERE scopeKey = :scopeKey LIMIT 1")
    fun observeKbPosition(scopeKey: String): Flow<KnowledgeBasePositionEntity?>

    @Query("SELECT * FROM kb_reading_positions WHERE subjectId = :subjectId ORDER BY lastReadAtMillis DESC")
    fun observeKbPositionsForSubject(subjectId: String): Flow<List<KnowledgeBasePositionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertKbPosition(position: KnowledgeBasePositionEntity)

    @Query("DELETE FROM kb_reading_positions WHERE documentId = :documentId AND documentId != ''")
    suspend fun deleteKbPositionsForDocument(documentId: String)

    @Query("DELETE FROM kb_reading_positions WHERE subjectId = :subjectId")
    suspend fun deleteKbPositionsForSubject(subjectId: String)

    // --- Per-Topic Reading Positions ---
    @Query("SELECT * FROM topic_reading_positions WHERE topicKey = :topicKey LIMIT 1")
    suspend fun getTopicPosition(topicKey: String): TopicReadingPositionEntity?

    @Query("SELECT * FROM topic_reading_positions WHERE explanationId = :explanationId ORDER BY lastReadAtMillis DESC LIMIT 1")
    suspend fun getTopicPositionByExplanationId(explanationId: String): TopicReadingPositionEntity?

    @Query("SELECT * FROM topic_reading_positions WHERE documentId = :documentId AND topicId = :topicId ORDER BY lastReadAtMillis DESC LIMIT 1")
    suspend fun getTopicPositionByDocumentAndTopic(documentId: String, topicId: String): TopicReadingPositionEntity?

    @Query("SELECT * FROM topic_reading_positions WHERE subjectId = :subjectId ORDER BY lastReadAtMillis DESC")
    fun observeTopicPositionsForSubject(subjectId: String): Flow<List<TopicReadingPositionEntity>>

    @Query("SELECT * FROM topic_reading_positions WHERE subjectId = :subjectId ORDER BY lastReadAtMillis DESC")
    suspend fun getTopicPositionsForSubject(subjectId: String): List<TopicReadingPositionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTopicPosition(position: TopicReadingPositionEntity)

    @Query("DELETE FROM topic_reading_positions WHERE documentId = :documentId")
    suspend fun deleteTopicPositionsForDocument(documentId: String)

    @Query("DELETE FROM topic_reading_positions WHERE subjectId = :subjectId")
    suspend fun deleteTopicPositionsForSubject(subjectId: String)
}
