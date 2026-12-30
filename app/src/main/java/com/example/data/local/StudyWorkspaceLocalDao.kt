package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface StudyWorkspaceLocalDao {
    // --- SUBJECTS ---
    @Query("SELECT * FROM local_subjects ORDER BY updatedAtMillis DESC, createdAtMillis DESC")
    fun observeSubjects(): Flow<List<LocalSubjectEntity>>

    @Query("SELECT * FROM local_subjects")
    suspend fun getAllSubjectsSnapshot(): List<LocalSubjectEntity>

    @Query("SELECT * FROM local_subjects WHERE id = :subjectId LIMIT 1")
    suspend fun getSubjectById(subjectId: String): LocalSubjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubject(subject: LocalSubjectEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubjects(subjects: List<LocalSubjectEntity>)

    @Query(
        "UPDATE local_subjects SET title = :title, description = :description, " +
            "colorIndex = :colorIndex, iconKey = :iconKey, updatedAtMillis = :updatedAtMillis " +
            "WHERE id = :subjectId"
    )
    suspend fun updateSubjectMetadata(
        subjectId: String,
        title: String,
        description: String,
        colorIndex: Int,
        iconKey: String,
        updatedAtMillis: Long
    )

    @Query("DELETE FROM local_subjects WHERE id = :subjectId")
    suspend fun deleteSubject(subjectId: String)

    // --- ARTIFACTS ---
    @Query("SELECT * FROM local_artifacts WHERE subjectId = :subjectId ORDER BY updatedAtMillis DESC, createdAtMillis DESC")
    fun observeArtifacts(subjectId: String): Flow<List<LocalArtifactEntity>>

    @Query("SELECT * FROM local_artifacts WHERE id = :artifactId LIMIT 1")
    suspend fun getArtifactById(artifactId: String): LocalArtifactEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArtifact(artifact: LocalArtifactEntity)

    @Query("DELETE FROM local_artifacts WHERE subjectId = :subjectId")
    suspend fun deleteArtifactsBySubject(subjectId: String)

    // --- FLASHCARDS & SM-2 SPACED REPETITION ---
    @Query("SELECT * FROM local_flashcards WHERE subjectId = :subjectId ORDER BY createdAtMillis DESC")
    fun observeFlashcards(subjectId: String): Flow<List<LocalFlashcardEntity>>

    @Query("SELECT * FROM local_flashcards ORDER BY nextReviewAtMillis ASC, createdAtMillis DESC")
    fun observeAllFlashcards(): Flow<List<LocalFlashcardEntity>>

    @Query("SELECT * FROM local_flashcards WHERE id = :cardId LIMIT 1")
    suspend fun getFlashcardById(cardId: String): LocalFlashcardEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFlashcards(cards: List<LocalFlashcardEntity>)

    @Query(
        "UPDATE local_flashcards SET mastered = :mastered, reviewCount = :reviewCount, " +
            "updatedAtMillis = :updatedAtMillis WHERE id = :cardId"
    )
    suspend fun updateFlashcardMastery(
        cardId: String,
        mastered: Boolean,
        reviewCount: Int,
        updatedAtMillis: Long
    )

    @Query(
        "UPDATE local_flashcards SET mastered = :mastered, reviewCount = :reviewCount, " +
            "easeFactor = :easeFactor, intervalDays = :intervalDays, repetitions = :repetitions, " +
            "nextReviewAtMillis = :nextReviewAtMillis, updatedAtMillis = :updatedAtMillis WHERE id = :cardId"
    )
    suspend fun updateFlashcardSm2(
        cardId: String,
        mastered: Boolean,
        reviewCount: Int,
        easeFactor: Float,
        intervalDays: Int,
        repetitions: Int,
        nextReviewAtMillis: Long,
        updatedAtMillis: Long
    )

    @Query("DELETE FROM local_flashcards WHERE subjectId = :subjectId")
    suspend fun deleteFlashcardsBySubject(subjectId: String)

    // --- QUIZ RESULTS ---
    @Query("SELECT * FROM local_quiz_results WHERE subjectId = :subjectId ORDER BY createdAtMillis DESC")
    fun observeQuizResults(subjectId: String): Flow<List<LocalQuizResultEntity>>

    @Query("SELECT * FROM local_quiz_results ORDER BY createdAtMillis DESC LIMIT 25")
    fun observeRecentQuizResults(): Flow<List<LocalQuizResultEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuizResult(result: LocalQuizResultEntity)

    @Query("DELETE FROM local_quiz_results WHERE subjectId = :subjectId")
    suspend fun deleteQuizResultsBySubject(subjectId: String)

    // --- CONVERSATION MANAGEMENT ---
    @Query(
        "SELECT * FROM local_conversations WHERE subjectId = :subjectId " +
            "ORDER BY isPinned DESC, updatedAtMillis DESC, createdAtMillis DESC"
    )
    fun observeConversations(subjectId: String): Flow<List<LocalConversationEntity>>

    @Query(
        "SELECT * FROM local_conversations WHERE subjectId = :subjectId " +
            "ORDER BY isPinned DESC, updatedAtMillis DESC, createdAtMillis DESC"
    )
    suspend fun getConversations(subjectId: String): List<LocalConversationEntity>

    @Query("SELECT * FROM local_conversations WHERE id = :conversationId LIMIT 1")
    suspend fun getConversationById(conversationId: String): LocalConversationEntity?

    @Query(
        "SELECT * FROM local_conversations WHERE subjectId = :subjectId " +
            "AND (title LIKE '%' || :query || '%' OR lastMessagePreview LIKE '%' || :query || '%' " +
            "OR linkedDocumentName LIKE '%' || :query || '%') " +
            "ORDER BY isPinned DESC, updatedAtMillis DESC"
    )
    suspend fun searchConversations(subjectId: String, query: String): List<LocalConversationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversation(conversation: LocalConversationEntity)

    @Query("UPDATE local_conversations SET title = :title, updatedAtMillis = :updatedAtMillis WHERE id = :conversationId")
    suspend fun renameConversation(conversationId: String, title: String, updatedAtMillis: Long)

    @Query("UPDATE local_conversations SET isPinned = :isPinned WHERE id = :conversationId")
    suspend fun setConversationPinned(conversationId: String, isPinned: Boolean)

    @Query(
        "UPDATE local_conversations SET lastMessagePreview = :preview, messageCount = :messageCount, " +
            "updatedAtMillis = :updatedAtMillis WHERE id = :conversationId"
    )
    suspend fun updateConversationPreview(
        conversationId: String,
        preview: String,
        messageCount: Int,
        updatedAtMillis: Long
    )

    @Query("DELETE FROM local_conversations WHERE id = :conversationId")
    suspend fun deleteConversation(conversationId: String)

    @Query("DELETE FROM local_conversations WHERE subjectId = :subjectId")
    suspend fun deleteConversationsBySubject(subjectId: String)

    @Query("SELECT * FROM local_chat_messages WHERE conversationId = :conversationId ORDER BY createdAtMillis ASC, rowid ASC")
    suspend fun messagesForExport(conversationId: String): List<LocalChatMessageEntity>

    // --- CHAT MESSAGES (PER-CONVERSATION ISOLATED + PAGINATED) ---
    @Query("SELECT * FROM local_chat_messages WHERE subjectId = :subjectId ORDER BY createdAtMillis ASC")
    fun observeChatMessages(subjectId: String): Flow<List<LocalChatMessageEntity>>

    @Query(
        "SELECT * FROM (SELECT * FROM local_chat_messages WHERE conversationId = :conversationId " +
            "ORDER BY createdAtMillis DESC LIMIT :limit) ORDER BY createdAtMillis ASC"
    )
    fun observeRecentMessagesForConversation(
        conversationId: String,
        limit: Int = 50
    ): Flow<List<LocalChatMessageEntity>>

    @Query(
        "SELECT * FROM (SELECT * FROM local_chat_messages WHERE conversationId = :conversationId " +
            "AND createdAtMillis < :beforeMillis ORDER BY createdAtMillis DESC LIMIT :limit) " +
            "ORDER BY createdAtMillis ASC"
    )
    suspend fun getOlderMessagesForConversation(
        conversationId: String,
        beforeMillis: Long,
        limit: Int = 40
    ): List<LocalChatMessageEntity>

    @Query("SELECT COUNT(*) FROM local_chat_messages WHERE conversationId = :conversationId")
    suspend fun countMessagesInConversation(conversationId: String): Int

    @Query("SELECT COUNT(*) FROM local_chat_messages WHERE subjectId = :subjectId AND conversationId = ''")
    suspend fun countUnassignedMessagesForSubject(subjectId: String): Int

    @Query("UPDATE local_chat_messages SET conversationId = :conversationId WHERE subjectId = :subjectId AND conversationId = ''")
    suspend fun assignUnassignedMessagesToConversation(subjectId: String, conversationId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChatMessage(message: LocalChatMessageEntity)

    @Query("DELETE FROM local_chat_messages WHERE conversationId = :conversationId")
    suspend fun deleteChatMessagesByConversation(conversationId: String)

    @Query("DELETE FROM local_chat_messages WHERE subjectId = :subjectId")
    suspend fun deleteChatMessagesBySubject(subjectId: String)

    // --- RECENT ACTIVITIES ---
    @Query("SELECT * FROM local_activities ORDER BY createdAtMillis DESC LIMIT 15")
    fun observeActivities(): Flow<List<LocalActivityEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertActivity(activity: LocalActivityEntity)

    @Query("DELETE FROM local_activities WHERE subjectId = :subjectId")
    suspend fun deleteActivitiesBySubject(subjectId: String)

    // --- HOMEWORK SOLVER HISTORY ---
    @Query("SELECT * FROM homework_solutions ORDER BY createdAtMillis DESC LIMIT 30")
    fun observeHomeworkSolutions(): Flow<List<HomeworkSolutionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHomeworkSolution(solution: HomeworkSolutionEntity)

    @Query("DELETE FROM homework_solutions WHERE id = :solutionId")
    suspend fun deleteHomeworkSolution(solutionId: String)

    // --- WEAK-TOPIC ANALYTICS ---
    @Query("SELECT * FROM topic_mastery ORDER BY (CAST(correctCount AS REAL) / MAX(totalCount, 1)) ASC, lastTestedAtMillis DESC")
    fun observeAllTopicMastery(): Flow<List<TopicMasteryEntity>>

    @Query("SELECT * FROM topic_mastery WHERE subjectId = :subjectId ORDER BY (CAST(correctCount AS REAL) / MAX(totalCount, 1)) ASC")
    fun observeSubjectTopicMastery(subjectId: String): Flow<List<TopicMasteryEntity>>

    @Query("SELECT * FROM topic_mastery WHERE subjectId = :subjectId AND topicKey = :topicKey LIMIT 1")
    suspend fun getTopicMastery(subjectId: String, topicKey: String): TopicMasteryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTopicMastery(entity: TopicMasteryEntity)

    @Query("DELETE FROM topic_mastery WHERE subjectId = :subjectId")
    suspend fun deleteTopicMasteryBySubject(subjectId: String)

    // --- FULL MATERIAL INTELLIGENCE: COURSE CURRICULUM TOPICS ---
    @Query("SELECT * FROM course_topics WHERE subjectId = :subjectId ORDER BY orderIndex ASC")
    fun observeCourseTopics(subjectId: String): Flow<List<CourseTopicEntity>>

    @Query("SELECT * FROM course_topics WHERE subjectId = :subjectId ORDER BY orderIndex ASC")
    suspend fun getCourseTopics(subjectId: String): List<CourseTopicEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCourseTopics(topics: List<CourseTopicEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCourseTopic(topic: CourseTopicEntity)

    @Query("DELETE FROM course_topics WHERE subjectId = :subjectId")
    suspend fun deleteCourseTopicsBySubject(subjectId: String)

    // --- MATERIAL EXTRACTION REPORT ---
    @Query("SELECT * FROM material_extraction_reports WHERE subjectId = :subjectId LIMIT 1")
    fun observeExtractionReport(subjectId: String): Flow<MaterialExtractionReportEntity?>

    @Query("SELECT * FROM material_extraction_reports WHERE subjectId = :subjectId LIMIT 1")
    suspend fun getExtractionReport(subjectId: String): MaterialExtractionReportEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExtractionReport(report: MaterialExtractionReportEntity)

    @Query("DELETE FROM material_extraction_reports WHERE subjectId = :subjectId")
    suspend fun deleteExtractionReport(subjectId: String)

    // --- AUTONOMOUS TUTOR PERSISTENT SESSION ---
    @Query("SELECT * FROM autonomous_tutor_sessions WHERE subjectId = :subjectId LIMIT 1")
    fun observeAutonomousSession(subjectId: String): Flow<AutonomousTutorSessionEntity?>

    @Query("SELECT * FROM autonomous_tutor_sessions WHERE subjectId = :subjectId LIMIT 1")
    suspend fun getAutonomousSession(subjectId: String): AutonomousTutorSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAutonomousSession(session: AutonomousTutorSessionEntity)

    @Query("DELETE FROM autonomous_tutor_sessions WHERE subjectId = :subjectId")
    suspend fun deleteAutonomousSession(subjectId: String)

    // --- CONTENT-HASH ANALYSIS CACHE (WITH BOUNDED LRU EVICTION) ---
    @Query("SELECT * FROM ai_analysis_cache WHERE cacheKey = :cacheKey AND isComplete = 1 LIMIT 1")
    suspend fun getCompleteAnalysisCache(cacheKey: String): AiAnalysisCacheEntity?

    @Query("SELECT * FROM ai_analysis_cache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getAnyAnalysisCache(cacheKey: String): AiAnalysisCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAnalysisCache(entry: AiAnalysisCacheEntity)

    @Query(
        "DELETE FROM ai_analysis_cache WHERE cacheKey NOT IN " +
            "(SELECT cacheKey FROM ai_analysis_cache ORDER BY updatedAtMillis DESC LIMIT :maxEntries)"
    )
    suspend fun pruneOldAnalysisCache(maxEntries: Int = 80)

    @Query("DELETE FROM ai_analysis_cache WHERE subjectId = :subjectId")
    suspend fun invalidateSubjectAnalysisCache(subjectId: String)

    // --- SMART SUBJECT MEMORY ---
    @Query("SELECT * FROM subject_memory WHERE subjectId = :subjectId LIMIT 1")
    suspend fun getSubjectMemory(subjectId: String): SubjectMemoryEntity?

    @Query("SELECT * FROM subject_memory WHERE subjectId = :subjectId LIMIT 1")
    fun observeSubjectMemory(subjectId: String): Flow<SubjectMemoryEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubjectMemory(memory: SubjectMemoryEntity)

    @Query("DELETE FROM subject_memory WHERE subjectId = :subjectId")
    suspend fun deleteSubjectMemory(subjectId: String)

    // --- PER-OPERATION AI TELEMETRY LOGS ---
    @Query("SELECT * FROM ai_usage_logs ORDER BY createdAtMillis DESC LIMIT 60")
    fun observeAiUsageLogs(): Flow<List<AiUsageLogEntity>>

    @Query("SELECT * FROM ai_usage_logs ORDER BY createdAtMillis DESC LIMIT 60")
    suspend fun getRecentAiUsageLogs(): List<AiUsageLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAiUsageLog(log: AiUsageLogEntity)

    @Query("DELETE FROM ai_usage_logs")
    suspend fun clearAiUsageLogs()

    // --- PER-DOCUMENT AI MEMORY & CUSTOM NOTES (STRICTLY ISOLATED BY pdfFileId) ---
    @Query("SELECT * FROM document_ai_memory WHERE pdfFileId = :pdfFileId LIMIT 1")
    fun observeDocumentAiMemory(pdfFileId: String): Flow<DocumentAiMemoryEntity?>

    @Query("SELECT * FROM document_ai_memory WHERE pdfFileId = :pdfFileId LIMIT 1")
    suspend fun getDocumentAiMemory(pdfFileId: String): DocumentAiMemoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocumentAiMemory(memory: DocumentAiMemoryEntity)

    @Query("DELETE FROM document_ai_memory WHERE pdfFileId = :pdfFileId")
    suspend fun deleteDocumentAiMemory(pdfFileId: String)

    @Query("DELETE FROM document_ai_memory WHERE subjectId = :subjectId")
    suspend fun deleteDocumentAiMemoryBySubject(subjectId: String)

    // --- SEMANTIC CHUNK EMBEDDINGS (OPTIONAL REAL GEMINI EMBEDDINGS CACHE) ---
    @Query("SELECT * FROM chunk_embeddings WHERE subjectId = :subjectId AND embeddingModel = :embeddingModel")
    suspend fun getChunkEmbeddingsForSubject(
        subjectId: String,
        embeddingModel: String
    ): List<ChunkEmbeddingEntity>

    @Query("SELECT * FROM chunk_embeddings WHERE documentId = :documentId AND embeddingModel = :embeddingModel")
    suspend fun getChunkEmbeddingsForDocument(
        documentId: String,
        embeddingModel: String
    ): List<ChunkEmbeddingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChunkEmbeddings(embeddings: List<ChunkEmbeddingEntity>)

    @Query("DELETE FROM chunk_embeddings WHERE documentId = :documentId")
    suspend fun deleteChunkEmbeddingsForDocument(documentId: String)

    @Query("DELETE FROM chunk_embeddings WHERE subjectId = :subjectId")
    suspend fun deleteChunkEmbeddingsForSubject(subjectId: String)

    // --- PHASE 2: SAFE LOCAL DATA OWNERSHIP BINDING ---
    @Query("UPDATE local_conversations SET userId = :uid WHERE userId = '' OR userId = 'local_guest'")
    suspend fun claimUnassignedConversationsOwner(uid: String)

    @Query("UPDATE local_chat_messages SET userId = :uid WHERE userId = '' OR userId = 'local_guest'")
    suspend fun claimUnassignedMessagesOwner(uid: String)

    // --- BACKUP & RESTORE QUERIES (ALL USER-OWNED TABLES; EXCLUDES DISPOSABLE CACHES) ---
    @Query("SELECT * FROM local_subjects ORDER BY createdAtMillis ASC")
    suspend fun getAllSubjectsForBackup(): List<LocalSubjectEntity>

    @Query("SELECT * FROM local_artifacts ORDER BY createdAtMillis ASC")
    suspend fun getAllArtifactsForBackup(): List<LocalArtifactEntity>

    @Query("SELECT * FROM local_flashcards ORDER BY createdAtMillis ASC")
    suspend fun getAllFlashcardsForBackup(): List<LocalFlashcardEntity>

    @Query("SELECT * FROM local_quiz_results ORDER BY createdAtMillis ASC")
    suspend fun getAllQuizResultsForBackup(): List<LocalQuizResultEntity>

    @Query("SELECT * FROM local_conversations ORDER BY createdAtMillis ASC")
    suspend fun getAllConversationsForBackup(): List<LocalConversationEntity>

    @Query("SELECT * FROM local_chat_messages ORDER BY createdAtMillis ASC")
    suspend fun getAllChatMessagesForBackup(): List<LocalChatMessageEntity>

    @Query("SELECT * FROM local_activities ORDER BY createdAtMillis ASC")
    suspend fun getAllActivitiesForBackup(): List<LocalActivityEntity>

    @Query("SELECT * FROM homework_solutions ORDER BY createdAtMillis ASC")
    suspend fun getAllHomeworkSolutionsForBackup(): List<HomeworkSolutionEntity>

    @Query("SELECT * FROM topic_mastery ORDER BY lastTestedAtMillis ASC")
    suspend fun getAllTopicMasteryForBackup(): List<TopicMasteryEntity>

    @Query("SELECT * FROM course_topics ORDER BY subjectId ASC, orderIndex ASC")
    suspend fun getAllCourseTopicsForBackup(): List<CourseTopicEntity>

    @Query("SELECT * FROM material_extraction_reports")
    suspend fun getAllExtractionReportsForBackup(): List<MaterialExtractionReportEntity>

    @Query("SELECT * FROM autonomous_tutor_sessions")
    suspend fun getAllAutonomousSessionsForBackup(): List<AutonomousTutorSessionEntity>

    @Query("SELECT * FROM subject_memory")
    suspend fun getAllSubjectMemoriesForBackup(): List<SubjectMemoryEntity>

    @Query("SELECT * FROM document_ai_memory")
    suspend fun getAllDocumentAiMemoriesForBackup(): List<DocumentAiMemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubjectsForRestore(items: List<LocalSubjectEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArtifactsForRestore(items: List<LocalArtifactEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQuizResultsForRestore(items: List<LocalQuizResultEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversationsForRestore(items: List<LocalConversationEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChatMessagesForRestore(items: List<LocalChatMessageEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertActivitiesForRestore(items: List<LocalActivityEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHomeworkSolutionsForRestore(items: List<HomeworkSolutionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTopicMasteryForRestore(items: List<TopicMasteryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExtractionReportsForRestore(items: List<MaterialExtractionReportEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAutonomousSessionsForRestore(items: List<AutonomousTutorSessionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubjectMemoriesForRestore(items: List<SubjectMemoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocumentAiMemoriesForRestore(items: List<DocumentAiMemoryEntity>)

    @Query("DELETE FROM local_subjects")
    suspend fun deleteAllSubjects()

    @Query("DELETE FROM local_artifacts")
    suspend fun deleteAllArtifacts()

    @Query("DELETE FROM local_flashcards")
    suspend fun deleteAllFlashcards()

    @Query("DELETE FROM local_quiz_results")
    suspend fun deleteAllQuizResults()

    @Query("DELETE FROM local_conversations")
    suspend fun deleteAllConversations()

    @Query("DELETE FROM local_chat_messages")
    suspend fun deleteAllChatMessages()

    @Query("DELETE FROM local_activities")
    suspend fun deleteAllActivities()

    @Query("DELETE FROM homework_solutions")
    suspend fun deleteAllHomeworkSolutions()

    @Query("DELETE FROM topic_mastery")
    suspend fun deleteAllTopicMastery()

    @Query("DELETE FROM course_topics")
    suspend fun deleteAllCourseTopics()

    @Query("DELETE FROM material_extraction_reports")
    suspend fun deleteAllExtractionReports()

    @Query("DELETE FROM autonomous_tutor_sessions")
    suspend fun deleteAllAutonomousSessions()

    @Query("DELETE FROM subject_memory")
    suspend fun deleteAllSubjectMemories()

    @Query("DELETE FROM document_ai_memory")
    suspend fun deleteAllDocumentAiMemories()

    @Transaction
    suspend fun deleteSubjectWorkspaceAtomically(subjectId: String) {
        deleteArtifactsBySubject(subjectId)
        deleteFlashcardsBySubject(subjectId)
        deleteQuizResultsBySubject(subjectId)
        deleteChatMessagesBySubject(subjectId)
        deleteConversationsBySubject(subjectId)
        deleteChunkEmbeddingsForSubject(subjectId)
        deleteActivitiesBySubject(subjectId)
        deleteTopicMasteryBySubject(subjectId)
        invalidateSubjectAnalysisCache(subjectId)
        deleteSubjectMemory(subjectId)
        deleteCourseTopicsBySubject(subjectId)
        deleteExtractionReport(subjectId)
        deleteAutonomousSession(subjectId)
        deleteDocumentAiMemoryBySubject(subjectId)
        deleteSubject(subjectId)
    }
}

