package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DocumentIntelligenceDao {

    // --- DOCUMENT BLOCKS ---
    @Query("SELECT * FROM document_blocks WHERE documentId = :documentId ORDER BY pageNumber ASC, readingOrder ASC")
    suspend fun getBlocksForDocument(documentId: String): List<DocumentBlockEntity>

    @Query("SELECT * FROM document_blocks WHERE subjectId = :subjectId ORDER BY documentId ASC, pageNumber ASC, readingOrder ASC")
    suspend fun getBlocksForSubject(subjectId: String): List<DocumentBlockEntity>

    @Query("SELECT * FROM document_blocks WHERE documentId = :documentId AND pageNumber = :pageNumber ORDER BY readingOrder ASC")
    suspend fun getBlocksForPage(documentId: String, pageNumber: Int): List<DocumentBlockEntity>

    @Query("SELECT * FROM document_blocks WHERE blockId IN (:blockIds) ORDER BY pageNumber ASC, readingOrder ASC")
    suspend fun getBlocksByIds(blockIds: List<String>): List<DocumentBlockEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBlocks(blocks: List<DocumentBlockEntity>)

    @Query("UPDATE document_blocks SET isIndexed = 1 WHERE blockId IN (:blockIds)")
    suspend fun markBlocksIndexed(blockIds: List<String>)

    @Query("DELETE FROM document_blocks WHERE documentId = :documentId")
    suspend fun deleteBlocksForDocument(documentId: String)

    @Query("DELETE FROM document_blocks WHERE documentId = :documentId AND pageNumber = :pageNumber")
    suspend fun deleteBlocksForPage(documentId: String, pageNumber: Int)

    // --- SEMANTIC CHUNKS ---
    @Query("SELECT * FROM semantic_chunks WHERE documentId = :documentId ORDER BY chunkOrder ASC")
    suspend fun getSemanticChunksForDocument(documentId: String): List<SemanticChunkEntity>

    @Query("SELECT * FROM semantic_chunks WHERE subjectId = :subjectId ORDER BY documentId ASC, chunkOrder ASC")
    suspend fun getSemanticChunksForSubject(subjectId: String): List<SemanticChunkEntity>

    @Query("SELECT * FROM semantic_chunks WHERE documentId = :documentId AND batchIndex = :batchIndex ORDER BY chunkOrder ASC")
    suspend fun getSemanticChunksForBatch(documentId: String, batchIndex: Int): List<SemanticChunkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSemanticChunks(chunks: List<SemanticChunkEntity>)

    @Query("UPDATE semantic_chunks SET isAnalyzed = 1 WHERE documentId = :documentId AND batchIndex = :batchIndex")
    suspend fun markBatchChunksAnalyzed(documentId: String, batchIndex: Int)

    @Query("DELETE FROM semantic_chunks WHERE documentId = :documentId")
    suspend fun deleteSemanticChunksForDocument(documentId: String)

    // --- KNOWLEDGE MAPS ---
    @Query("SELECT * FROM knowledge_maps WHERE subjectId = :subjectId ORDER BY updatedAtMillis DESC")
    fun observeKnowledgeMapsForSubject(subjectId: String): Flow<List<KnowledgeMapEntity>>

    @Query("SELECT * FROM knowledge_maps WHERE documentId = :documentId LIMIT 1")
    fun observeKnowledgeMapForDocument(documentId: String): Flow<KnowledgeMapEntity?>

    @Query("SELECT * FROM knowledge_maps WHERE documentId = :documentId LIMIT 1")
    suspend fun getKnowledgeMapForDocument(documentId: String): KnowledgeMapEntity?

    @Query("SELECT * FROM knowledge_maps WHERE subjectId = :subjectId ORDER BY updatedAtMillis DESC")
    suspend fun getKnowledgeMapsForSubject(subjectId: String): List<KnowledgeMapEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertKnowledgeMap(map: KnowledgeMapEntity)

    @Query("DELETE FROM knowledge_maps WHERE documentId = :documentId")
    suspend fun deleteKnowledgeMapForDocument(documentId: String)

    @Query("DELETE FROM knowledge_maps WHERE subjectId = :subjectId")
    suspend fun deleteKnowledgeMapsForSubject(subjectId: String)

    // --- KNOWLEDGE TOPICS ---
    @Query("SELECT * FROM knowledge_topics WHERE mapId = :mapId ORDER BY level ASC, orderIndex ASC")
    fun observeTopicsForMap(mapId: String): Flow<List<KnowledgeTopicEntity>>

    @Query("SELECT * FROM knowledge_topics WHERE subjectId = :subjectId ORDER BY level ASC, orderIndex ASC")
    fun observeTopicsForSubject(subjectId: String): Flow<List<KnowledgeTopicEntity>>

    @Query("SELECT * FROM knowledge_topics WHERE mapId = :mapId ORDER BY level ASC, orderIndex ASC")
    suspend fun getTopicsForMap(mapId: String): List<KnowledgeTopicEntity>

    @Query("SELECT * FROM knowledge_topics WHERE subjectId = :subjectId ORDER BY level ASC, orderIndex ASC")
    suspend fun getTopicsForSubject(subjectId: String): List<KnowledgeTopicEntity>

    @Query("SELECT * FROM knowledge_topics WHERE topicId = :topicId LIMIT 1")
    suspend fun getTopicById(topicId: String): KnowledgeTopicEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTopics(topics: List<KnowledgeTopicEntity>)

    @Query("DELETE FROM knowledge_topics WHERE mapId = :mapId")
    suspend fun deleteTopicsForMap(mapId: String)

    @Query("DELETE FROM knowledge_topics WHERE subjectId = :subjectId")
    suspend fun deleteTopicsForSubject(subjectId: String)

    // --- DOCUMENT COVERAGE ---
    @Query("SELECT * FROM document_coverage WHERE subjectId = :subjectId ORDER BY updatedAtMillis DESC")
    fun observeCoverageForSubject(subjectId: String): Flow<List<DocumentCoverageEntity>>

    @Query("SELECT * FROM document_coverage WHERE documentId = :documentId LIMIT 1")
    fun observeCoverageForDocument(documentId: String): Flow<DocumentCoverageEntity?>

    @Query("SELECT * FROM document_coverage WHERE documentId = :documentId LIMIT 1")
    suspend fun getCoverageForDocument(documentId: String): DocumentCoverageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCoverage(coverage: DocumentCoverageEntity)

    @Query("DELETE FROM document_coverage WHERE documentId = :documentId")
    suspend fun deleteCoverageForDocument(documentId: String)

    @Query("DELETE FROM document_coverage WHERE subjectId = :subjectId")
    suspend fun deleteCoverageForSubject(subjectId: String)

    // --- CACHED TOPIC & PAGE EXPLANATIONS ---
    @Query("SELECT * FROM topic_explanations WHERE subjectId = :subjectId ORDER BY updatedAtMillis DESC")
    fun observeTopicExplanationsForSubject(subjectId: String): Flow<List<TopicExplanationEntity>>

    @Query("SELECT * FROM topic_explanations WHERE explanationId = :explanationId LIMIT 1")
    suspend fun getTopicExplanationById(explanationId: String): TopicExplanationEntity?

    @Query(
        "SELECT * FROM topic_explanations WHERE subjectId = :subjectId AND documentId = :documentId " +
            "AND workflowType = 'PAGE' AND pageNumber = :pageNumber AND materialHash = :materialHash " +
            "AND languageCode = :languageCode LIMIT 1"
    )
    suspend fun getCachedPageExplanation(
        subjectId: String,
        documentId: String,
        pageNumber: Int,
        materialHash: String,
        languageCode: String
    ): TopicExplanationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTopicExplanation(explanation: TopicExplanationEntity)

    @Query("DELETE FROM topic_explanations WHERE documentId = :documentId")
    suspend fun deleteExplanationsForDocument(documentId: String)

    @Query("DELETE FROM topic_explanations WHERE subjectId = :subjectId")
    suspend fun deleteExplanationsForSubject(subjectId: String)
}
