package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface StudyWorkspaceLocalDao {
    // --- SUBJECTS ---
    @Query("SELECT * FROM local_subjects ORDER BY updatedAtMillis DESC, createdAtMillis DESC")
    fun observeSubjects(): Flow<List<LocalSubjectEntity>>

    @Query("SELECT * FROM local_subjects WHERE id = :subjectId LIMIT 1")
    suspend fun getSubjectById(subjectId: String): LocalSubjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubject(subject: LocalSubjectEntity)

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

    // --- CHAT MESSAGES ---
    @Query("SELECT * FROM local_chat_messages WHERE subjectId = :subjectId ORDER BY createdAtMillis ASC")
    fun observeChatMessages(subjectId: String): Flow<List<LocalChatMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChatMessage(message: LocalChatMessageEntity)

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

    // --- CONTENT-HASH ANALYSIS CACHE ---
    @Query("SELECT * FROM ai_analysis_cache WHERE cacheKey = :cacheKey AND isComplete = 1 LIMIT 1")
    suspend fun getCompleteAnalysisCache(cacheKey: String): AiAnalysisCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAnalysisCache(entry: AiAnalysisCacheEntity)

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
}

