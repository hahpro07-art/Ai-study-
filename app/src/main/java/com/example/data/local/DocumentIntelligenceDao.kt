package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DocumentIntelligenceDao {
    @androidx.room.Transaction
    suspend fun applyTopicGrouping(previous: KnowledgeMapEntity, before: List<KnowledgeTopicEntity>,
                                   updated: KnowledgeMapEntity, after: List<KnowledgeTopicEntity>) {
        check(getKnowledgeMapForDocument(previous.documentId) == previous)
        check(getTopicsForMap(previous.mapId) == before)
        upsertKnowledgeMap(updated)
        upsertTopics(after)
    }

    /** Recover extracted material when a page has no searchable chunk yet. */
    @Query("""
        SELECT b.* FROM document_blocks b
        INNER JOIN pdf_files f ON f.id = b.documentId AND f.subjectId = b.subjectId
        WHERE b.subjectId = :subjectId AND f.isTrashed = 0 AND b.extractionStatus = 'COMPLETED'
        AND b.blockType NOT IN ('OCR_PENDING', 'EXTRACTION_FAILED') AND trim(b.content) != ''
        AND NOT EXISTS (SELECT 1 FROM pdf_chunks c WHERE c.pdfFileId = b.documentId
            AND c.pageNumber = b.pageNumber AND trim(c.text) != '')
        ORDER BY b.documentId, b.pageNumber, b.readingOrder
    """)
    suspend fun getUnchunkedActiveBlocks(subjectId: String): List<DocumentBlockEntity>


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

    @Query(
        "SELECT s.* FROM semantic_chunks s INNER JOIN pdf_files f ON s.documentId = f.id " +
            "WHERE f.isTrashed = 0 ORDER BY s.subjectId ASC, s.documentId ASC, s.chunkOrder ASC"
    )
    suspend fun getAllActiveSemanticChunksForGlobalSearch(): List<SemanticChunkEntity>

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

    @Query("SELECT * FROM knowledge_topics WHERE documentId = :documentId ORDER BY level ASC, orderIndex ASC")
    fun observeTopicsForDocument(documentId: String): Flow<List<KnowledgeTopicEntity>>

    @Query("SELECT * FROM knowledge_topics WHERE documentId = :documentId ORDER BY level ASC, orderIndex ASC")
    suspend fun getTopicsForDocument(documentId: String): List<KnowledgeTopicEntity>

    @Query("DELETE FROM knowledge_topics WHERE mapId = :mapId")
    suspend fun deleteTopicsForMap(mapId: String)

    @Query("DELETE FROM knowledge_topics WHERE mapId = :mapId AND topicId GLOB 'local-index:*'")
    suspend fun deleteLocalIndex(mapId: String)

    @androidx.room.Transaction
    suspend fun replaceLocalIndex(map: KnowledgeMapEntity, entries: List<KnowledgeTopicEntity>) {
        deleteLocalIndex(map.mapId)
        if (entries.isNotEmpty()) upsertTopics(entries)
        upsertKnowledgeMap(map)
    }

    @Query("DELETE FROM knowledge_topics WHERE documentId = :documentId")
    suspend fun deleteTopicsForDocument(documentId: String)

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

    // --- CACHED TOPIC & PAGE EXPLANATIONS (STRICTLY SCOPED BY DOCUMENT + TOPIC) ---
    @Query("SELECT * FROM topic_explanations WHERE subjectId = :subjectId ORDER BY updatedAtMillis DESC")
    fun observeTopicExplanationsForSubject(subjectId: String): Flow<List<TopicExplanationEntity>>

    @Query("SELECT * FROM topic_explanations WHERE documentId = :documentId ORDER BY updatedAtMillis DESC")
    fun observeTopicExplanationsForDocument(documentId: String): Flow<List<TopicExplanationEntity>>

    @Query("SELECT * FROM topic_explanations WHERE documentId = :documentId ORDER BY updatedAtMillis DESC")
    suspend fun getTopicExplanationsForDocument(documentId: String): List<TopicExplanationEntity>

    @Query(
        "SELECT * FROM topic_explanations WHERE documentId = :documentId AND topicId = :topicId " +
            "AND workflowType = :workflowType ORDER BY updatedAtMillis DESC LIMIT 1"
    )
    suspend fun getLatestExplanationForTopicInDocument(
        documentId: String,
        topicId: String,
        workflowType: String = "TOPIC"
    ): TopicExplanationEntity?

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

    @Query("DELETE FROM topic_explanation_versions WHERE explanationId = :id")
    suspend fun deleteSavedVersions(id: String)

    @Query("DELETE FROM topic_explanations WHERE explanationId = :id AND workflowType = 'TOPIC'")
    suspend fun deleteSavedTopicRow(id: String): Int

    @androidx.room.Transaction
    suspend fun deleteSavedTopic(expected: TopicExplanationEntity) {
        val id = expected.explanationId
        check(expected.workflowType == "TOPIC" && getTopicExplanationById(id) == expected)
        deleteDuplicateFindingsForExplanation(id)
        deleteSectionProgressForExplanation(id)
        deleteLearningProgressForExplanation(id)
        deleteSavedVersions(id)
        check(deleteSavedTopicRow(id) == 1)
    }

    @Query("DELETE FROM knowledge_topics WHERE topicId = :id AND mapId = :mapId")
    suspend fun deleteIndexedTopicRow(id: String, mapId: String): Int

    @androidx.room.Transaction
    suspend fun applyTopicRemoval(
        request: TopicRemoval,
        lessons: List<TopicExplanationEntity>,
        promoted: List<KnowledgeTopicEntity>
    ) {
        val current = getTopicExplanationsForDocument(request.documentId).filter(request::matches)
        check(current.toSet() == lessons.toSet())
        check(request.lesson == null || request.lesson in current)
        request.topic?.let { topic ->
            check(getTopicById(topic.topicId) == topic)
            check(request.promoted(getTopicsForMap(topic.mapId)).toSet() == promoted.toSet())
            if (promoted.isNotEmpty()) upsertTopics(promoted)
            check(deleteIndexedTopicRow(topic.topicId, topic.mapId) == 1)
        }
        current.forEach { deleteSavedTopic(it) }
    }

    @Query("DELETE FROM topic_explanations WHERE documentId = :documentId")
    suspend fun deleteExplanationsForDocument(documentId: String)

    @Query("DELETE FROM topic_explanations WHERE subjectId = :subjectId")
    suspend fun deleteExplanationsForSubject(subjectId: String)

    // --- EXPLANATION VERSION HISTORY (NON-DESTRUCTIVE RE-EXPLAIN) ---
    @Query("SELECT * FROM topic_explanation_versions WHERE explanationId = :explanationId ORDER BY versionNumber DESC")
    fun observeVersionsForExplanation(explanationId: String): Flow<List<TopicExplanationVersionEntity>>

    @Query("SELECT * FROM topic_explanation_versions WHERE explanationId = :explanationId ORDER BY versionNumber DESC")
    suspend fun getVersionsForExplanation(explanationId: String): List<TopicExplanationVersionEntity>

    @Query("SELECT * FROM topic_explanation_versions WHERE documentId = :documentId AND topicId = :topicId ORDER BY versionNumber DESC")
    suspend fun getVersionsForTopicInDocument(documentId: String, topicId: String): List<TopicExplanationVersionEntity>

    @Query("SELECT * FROM topic_explanation_versions WHERE versionId = :versionId LIMIT 1")
    suspend fun getExplanationVersionById(versionId: String): TopicExplanationVersionEntity?

    @Query("SELECT MAX(versionNumber) FROM topic_explanation_versions WHERE explanationId = :explanationId")
    suspend fun getMaxVersionNumberForExplanation(explanationId: String): Int?

    @Query("SELECT COUNT(*) FROM topic_explanation_versions WHERE explanationId = :explanationId")
    suspend fun getVersionCountForExplanation(explanationId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExplanationVersion(version: TopicExplanationVersionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExplanationVersionsForRestore(items: List<TopicExplanationVersionEntity>)

    @Query("SELECT * FROM topic_explanation_versions ORDER BY createdAtMillis ASC")
    suspend fun getAllExplanationVersionsForBackup(): List<TopicExplanationVersionEntity>

    @Query("DELETE FROM topic_explanation_versions WHERE documentId = :documentId")
    suspend fun deleteExplanationVersionsForDocument(documentId: String)

    @Query("DELETE FROM topic_explanation_versions WHERE subjectId = :subjectId")
    suspend fun deleteExplanationVersionsForSubject(subjectId: String)

    @Query("DELETE FROM topic_explanation_versions")
    suspend fun deleteAllExplanationVersions()

    /**
     * Atomically commits the active [explanation] AND its immutable [version] snapshot so
     * re-explaining never deletes or corrupts prior saved versions and "Explained" state is
     * only reflected after both records persist cleanly.
     */
    @androidx.room.Transaction
    suspend fun saveExplanationWithVersionAtomically(
        explanation: TopicExplanationEntity,
        version: TopicExplanationVersionEntity
    ) {
        upsertExplanationVersion(version)
        upsertTopicExplanation(explanation)
    }

    @Query("DELETE FROM semantic_chunks WHERE chunkId IN (:chunkIds)")
    suspend fun deleteSemanticChunksByIds(chunkIds: List<String>)

    @Query("UPDATE semantic_chunks SET isAnalyzed = 1 WHERE chunkId IN (:chunkIds)")
    suspend fun markChunksAnalyzedByIds(chunkIds: List<String>)

    // --- DETERMINISTIC PAGE PROCESSING CHECKPOINTS ---
    @Query("SELECT * FROM page_processing_checkpoints WHERE documentId = :documentId ORDER BY pageNumber ASC")
    suspend fun getPageCheckpointsForDocument(documentId: String): List<PageProcessingCheckpointEntity>

    @Query("SELECT * FROM page_processing_checkpoints WHERE documentId = :documentId ORDER BY pageNumber ASC")
    fun observePageCheckpointsForDocument(documentId: String): Flow<List<PageProcessingCheckpointEntity>>

    @Query("SELECT * FROM page_processing_checkpoints WHERE subjectId = :subjectId ORDER BY documentId ASC, pageNumber ASC")
    fun observePageCheckpointsForSubject(subjectId: String): Flow<List<PageProcessingCheckpointEntity>>

    @Query("SELECT * FROM page_processing_checkpoints WHERE documentId = :documentId AND pageNumber = :pageNumber LIMIT 1")
    suspend fun getPageCheckpoint(documentId: String, pageNumber: Int): PageProcessingCheckpointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPageCheckpoint(checkpoint: PageProcessingCheckpointEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPageCheckpoints(checkpoints: List<PageProcessingCheckpointEntity>)

    @Query("DELETE FROM page_processing_checkpoints WHERE documentId = :documentId")
    suspend fun deletePageCheckpointsForDocument(documentId: String)

    @Query("DELETE FROM page_processing_checkpoints WHERE subjectId = :subjectId")
    suspend fun deletePageCheckpointsForSubject(subjectId: String)

    // --- LAYER 2: PAGE-LEVEL OCR RESULT CACHE ---
    @Query("SELECT * FROM ocr_result_cache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getOcrCacheByKey(cacheKey: String): OcrResultCacheEntity?

    @Query(
        "SELECT * FROM ocr_result_cache WHERE documentFingerprint = :docFingerprint " +
            "AND pageNumber = :pageNumber AND processingVersion = :version ORDER BY updatedAtMillis DESC LIMIT 1"
    )
    suspend fun getLatestOcrCacheForPage(
        docFingerprint: String,
        pageNumber: Int,
        version: Int = ProcessingPipelineVersion.CURRENT
    ): OcrResultCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOcrCache(entry: OcrResultCacheEntity)

    @Query("DELETE FROM ocr_result_cache WHERE documentFingerprint = :fingerprint")
    suspend fun deleteOcrCacheByFingerprint(fingerprint: String)

    // --- DOCUMENT PROCESSING JOBS ---
    @Query("SELECT * FROM document_processing_jobs WHERE documentId = :documentId LIMIT 1")
    suspend fun getProcessingJob(documentId: String): DocumentProcessingJobEntity?

    @Query("SELECT * FROM document_processing_jobs WHERE documentId = :documentId LIMIT 1")
    fun observeProcessingJob(documentId: String): Flow<DocumentProcessingJobEntity?>

    @Query("SELECT * FROM document_processing_jobs WHERE subjectId = :subjectId ORDER BY updatedAtMillis DESC")
    fun observeProcessingJobsForSubject(subjectId: String): Flow<List<DocumentProcessingJobEntity>>

    @Query("SELECT * FROM document_processing_jobs WHERE documentFingerprint = :fingerprint AND status = 'COMPLETED' LIMIT 1")
    suspend fun findCompletedJobByFingerprint(fingerprint: String): DocumentProcessingJobEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProcessingJob(job: DocumentProcessingJobEntity)

    @Query("DELETE FROM document_processing_jobs WHERE documentId = :documentId")
    suspend fun deleteProcessingJob(documentId: String)

    @Query("DELETE FROM document_processing_jobs WHERE subjectId = :subjectId")
    suspend fun deleteProcessingJobsForSubject(subjectId: String)

    // --- BACKUP & RESTORE QUERIES (EXCLUDES DISPOSABLE OCR CACHE) ---
    @Query("SELECT * FROM document_blocks ORDER BY documentId ASC, pageNumber ASC, readingOrder ASC")
    suspend fun getAllBlocksForBackup(): List<DocumentBlockEntity>

    @Query("SELECT * FROM semantic_chunks ORDER BY documentId ASC, chunkOrder ASC")
    suspend fun getAllSemanticChunksForBackup(): List<SemanticChunkEntity>

    @Query("SELECT * FROM knowledge_maps ORDER BY updatedAtMillis ASC")
    suspend fun getAllKnowledgeMapsForBackup(): List<KnowledgeMapEntity>

    @Query("SELECT * FROM knowledge_topics ORDER BY mapId ASC, level ASC, orderIndex ASC")
    suspend fun getAllKnowledgeTopicsForBackup(): List<KnowledgeTopicEntity>

    @Query("SELECT * FROM document_coverage ORDER BY updatedAtMillis ASC")
    suspend fun getAllDocumentCoveragesForBackup(): List<DocumentCoverageEntity>

    @Query("SELECT * FROM topic_explanations ORDER BY updatedAtMillis ASC")
    suspend fun getAllTopicExplanationsForBackup(): List<TopicExplanationEntity>

    @Query("SELECT * FROM page_processing_checkpoints ORDER BY documentId ASC, pageNumber ASC")
    suspend fun getAllPageCheckpointsForBackup(): List<PageProcessingCheckpointEntity>

    @Query("SELECT * FROM document_processing_jobs ORDER BY updatedAtMillis ASC")
    suspend fun getAllProcessingJobsForBackup(): List<DocumentProcessingJobEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertKnowledgeMapsForRestore(maps: List<KnowledgeMapEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocumentCoveragesForRestore(items: List<DocumentCoverageEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTopicExplanationsForRestore(items: List<TopicExplanationEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProcessingJobsForRestore(items: List<DocumentProcessingJobEntity>)

    @Query("DELETE FROM document_blocks")
    suspend fun deleteAllBlocks()

    @Query("DELETE FROM semantic_chunks")
    suspend fun deleteAllSemanticChunks()

    @Query("DELETE FROM knowledge_maps")
    suspend fun deleteAllKnowledgeMaps()

    @Query("DELETE FROM knowledge_topics")
    suspend fun deleteAllKnowledgeTopics()

    @Query("DELETE FROM document_coverage")
    suspend fun deleteAllDocumentCoverages()

    @Query("DELETE FROM topic_explanations")
    suspend fun deleteAllTopicExplanations()

    @Query("DELETE FROM page_processing_checkpoints")
    suspend fun deleteAllPageCheckpoints()

    @Query("DELETE FROM document_processing_jobs")
    suspend fun deleteAllProcessingJobs()

    // --- DEEP TOPIC TEACHING: LEARNING PROGRESS TAGS ---
    @Query("SELECT * FROM teaching_learning_progress WHERE subjectId = :subjectId ORDER BY updatedAtMillis DESC")
    fun observeLearningProgressForSubject(subjectId: String): Flow<List<TeachingLearningProgressEntity>>

    @Query("SELECT * FROM teaching_learning_progress WHERE explanationId = :explanationId LIMIT 1")
    suspend fun getLearningProgressForExplanation(explanationId: String): TeachingLearningProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLearningProgress(progress: TeachingLearningProgressEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLearningProgressList(items: List<TeachingLearningProgressEntity>)

    @Query("DELETE FROM teaching_learning_progress WHERE explanationId = :explanationId")
    suspend fun deleteLearningProgressForExplanation(explanationId: String)

    // --- DEEP TOPIC TEACHING: SECTION PROGRESS STATES ---
    @Query("SELECT * FROM teaching_section_progress WHERE explanationId = :explanationId ORDER BY sectionIndex ASC")
    fun observeSectionProgressForExplanation(explanationId: String): Flow<List<TeachingSectionProgressEntity>>

    @Query("SELECT * FROM teaching_section_progress WHERE explanationId = :explanationId ORDER BY sectionIndex ASC")
    suspend fun getSectionProgressForExplanation(explanationId: String): List<TeachingSectionProgressEntity>

    @Query("SELECT * FROM teaching_section_progress WHERE subjectId = :subjectId ORDER BY explanationId ASC, sectionIndex ASC")
    fun observeSectionProgressForSubject(subjectId: String): Flow<List<TeachingSectionProgressEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSectionProgress(progress: TeachingSectionProgressEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSectionProgressList(items: List<TeachingSectionProgressEntity>)

    @Query("DELETE FROM teaching_section_progress WHERE explanationId = :explanationId")
    suspend fun deleteSectionProgressForExplanation(explanationId: String)

    // --- DEEP TOPIC TEACHING: ADJACENT-SECTION DUPLICATE FINDINGS CACHE ---
    @Query("SELECT * FROM teaching_duplicate_findings WHERE explanationId = :explanationId")
    fun observeDuplicateFindingsForExplanation(explanationId: String): Flow<List<TeachingDuplicateInfoEntity>>

    @Query("SELECT * FROM teaching_duplicate_findings WHERE explanationId = :explanationId AND contentHash = :contentHash")
    suspend fun getCachedDuplicateFindings(
        explanationId: String,
        contentHash: String
    ): List<TeachingDuplicateInfoEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDuplicateFindings(items: List<TeachingDuplicateInfoEntity>)

    @Query("DELETE FROM teaching_duplicate_findings WHERE explanationId = :explanationId")
    suspend fun deleteDuplicateFindingsForExplanation(explanationId: String)

    // --- BACKUP & RESTORE QUERIES FOR LEARNING PROGRESS & DUPLICATE FINDINGS ---
    @Query("SELECT * FROM teaching_learning_progress ORDER BY updatedAtMillis ASC")
    suspend fun getAllTeachingLearningProgressForBackup(): List<TeachingLearningProgressEntity>

    @Query("SELECT * FROM teaching_section_progress ORDER BY updatedAtMillis ASC")
    suspend fun getAllTeachingSectionProgressForBackup(): List<TeachingSectionProgressEntity>

    @Query("SELECT * FROM teaching_duplicate_findings ORDER BY updatedAtMillis ASC")
    suspend fun getAllTeachingDuplicateFindingsForBackup(): List<TeachingDuplicateInfoEntity>

    @Query("DELETE FROM teaching_learning_progress")
    suspend fun deleteAllTeachingLearningProgress()

    @Query("DELETE FROM teaching_section_progress")
    suspend fun deleteAllTeachingSectionProgress()

    @Query("DELETE FROM teaching_duplicate_findings")
    suspend fun deleteAllTeachingDuplicateFindings()

    @Query("DELETE FROM teaching_learning_progress WHERE documentId = :documentId")
    suspend fun deleteLearningProgressForDocument(documentId: String)

    @Query("DELETE FROM teaching_learning_progress WHERE subjectId = :subjectId")
    suspend fun deleteLearningProgressForSubject(subjectId: String)

    @Query(
        "DELETE FROM teaching_section_progress WHERE explanationId IN " +
            "(SELECT explanationId FROM topic_explanations WHERE documentId = :documentId)"
    )
    suspend fun deleteSectionProgressForDocument(documentId: String)

    @Query("DELETE FROM teaching_section_progress WHERE subjectId = :subjectId")
    suspend fun deleteSectionProgressForSubject(subjectId: String)

    @Query(
        "DELETE FROM teaching_duplicate_findings WHERE explanationId IN " +
            "(SELECT explanationId FROM topic_explanations WHERE documentId = :documentId)"
    )
    suspend fun deleteDuplicateFindingsForDocument(documentId: String)

    @Query("DELETE FROM teaching_duplicate_findings WHERE subjectId = :subjectId")
    suspend fun deleteDuplicateFindingsForSubject(subjectId: String)

    /**
     * Atomically removes ALL intelligence, checkpoints, jobs, topics, explanations, and teaching
     * progress rows linked to [documentId] so deleting or replacing a file leaves zero orphan rows.
     */
    @androidx.room.Transaction
    suspend fun deleteDocumentIntelligenceAtomically(documentId: String) {
        deleteSectionProgressForDocument(documentId)
        deleteDuplicateFindingsForDocument(documentId)
        deleteLearningProgressForDocument(documentId)
        deleteExplanationVersionsForDocument(documentId)
        deleteExplanationsForDocument(documentId)
        deleteTopicsForDocument(documentId)
        deleteKnowledgeMapForDocument(documentId)
        deleteCoverageForDocument(documentId)
        deletePageCheckpointsForDocument(documentId)
        deleteProcessingJob(documentId)
        deleteBlocksForDocument(documentId)
        deleteSemanticChunksForDocument(documentId)
    }

    @androidx.room.Transaction
    suspend fun deleteSubjectIntelligenceAtomically(subjectId: String) {
        deleteSectionProgressForSubject(subjectId)
        deleteDuplicateFindingsForSubject(subjectId)
        deleteLearningProgressForSubject(subjectId)
        deleteKnowledgeMapsForSubject(subjectId)
        deleteTopicsForSubject(subjectId)
        deleteCoverageForSubject(subjectId)
        deleteExplanationsForSubject(subjectId)
        deleteExplanationVersionsForSubject(subjectId)
        deletePageCheckpointsForSubject(subjectId)
        deleteProcessingJobsForSubject(subjectId)
    }

    /**
     * Atomically commits incremental Knowledge Base updates for a specific subset of pages
     * without EVER deleting or modifying blocks, topics, or checkpoints belonging to other pages.
     */
    @androidx.room.Transaction
    suspend fun commitIncrementalPageKnowledgeAtomically(
        documentId: String,
        updatedPageNumbers: List<Int>,
        newBlocksForPages: List<DocumentBlockEntity>,
        newChunksForPages: List<SemanticChunkEntity>,
        mergedTopics: List<KnowledgeTopicEntity>,
        updatedMap: KnowledgeMapEntity,
        updatedCheckpoints: List<PageProcessingCheckpointEntity>,
        updatedCoverage: DocumentCoverageEntity
    ) {
        for (pageNum in updatedPageNumbers.distinct()) {
            deleteBlocksForPage(documentId, pageNum)
        }
        if (newBlocksForPages.isNotEmpty()) {
            upsertBlocks(newBlocksForPages)
        }
        if (newChunksForPages.isNotEmpty()) {
            upsertSemanticChunks(newChunksForPages)
        }
        if (mergedTopics.isNotEmpty()) {
            upsertTopics(mergedTopics)
        }
        upsertKnowledgeMap(updatedMap)
        if (updatedCheckpoints.isNotEmpty()) {
            upsertPageCheckpoints(updatedCheckpoints)
        }
        upsertCoverage(updatedCoverage)
    }

    /**
     * Atomically replaces extracted blocks, semantic chunks, and coverage for a document so a
     * mid-operation crash or cancellation can never leave empty blocks or orphaned chunks.
     */
    @androidx.room.Transaction
    suspend fun replaceDocumentStructureAtomically(
        documentId: String,
        blocks: List<DocumentBlockEntity>,
        chunks: List<SemanticChunkEntity>,
        coverage: DocumentCoverageEntity
    ) {
        deleteBlocksForDocument(documentId)
        deleteSemanticChunksForDocument(documentId)
        if (blocks.isNotEmpty()) {
            upsertBlocks(blocks)
        }
        if (chunks.isNotEmpty()) {
            upsertSemanticChunks(chunks)
        }
        upsertCoverage(coverage)
    }
}
