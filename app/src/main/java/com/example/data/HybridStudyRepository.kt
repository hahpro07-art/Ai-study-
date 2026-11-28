package com.example.data

import com.example.data.local.AiAnalysisCacheEntity
import com.example.data.local.AiUsageLogEntity
import com.example.data.local.AutonomousTutorSessionEntity
import com.example.data.local.CourseTopicEntity
import com.example.data.local.DocumentCoverageEntity
import com.example.data.local.DocumentIntelligenceDao
import com.example.data.local.HomeworkSolutionEntity
import com.example.data.local.KnowledgeMapEntity
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.TopicExplanationEntity
import com.example.data.local.LocalActivityEntity
import com.example.data.local.LocalArtifactEntity
import com.example.data.local.LocalChatMessageEntity
import com.example.data.local.LocalFlashcardEntity
import com.example.data.local.LocalQuizResultEntity
import com.example.data.local.LocalSubjectEntity
import com.example.data.local.MaterialExtractionReportEntity
import com.example.data.local.StudyWorkspaceLocalDao
import com.example.data.local.SubjectMemoryEntity
import com.example.data.local.TopicMasteryEntity
import com.example.data.local.encodeCitationsToJson
import com.example.data.local.toDomain
import com.example.data.remote.QuizResult
import com.example.data.remote.StudyActivity
import com.example.data.remote.StudyArtifact
import com.example.data.remote.StudyCloudRepository
import com.example.data.remote.StudyFlashcard
import com.example.data.remote.StudySubject
import com.example.data.remote.TutorChatMessage
import com.example.domain.ai.TokenEstimator
import com.example.domain.study.RecallQuality
import com.example.domain.study.Sm2Scheduler
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import java.util.concurrent.ConcurrentHashMap
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * Unified repository supporting instant Local-First Guest Mode (Room SQLite, zero auth required)
 * and Optional Google Cloud Sync Mode (Firestore when signed in with Google).
 *
 * Strictly enforces zero Firestore queries/listeners/writes whenever unauthenticated.
 */
class HybridStudyRepository(
    private val cloudRepo: StudyCloudRepository,
    private val localWorkspaceDao: StudyWorkspaceLocalDao,
    private val auth: FirebaseAuth = Firebase.auth,
    private val docIntelligenceDao: DocumentIntelligenceDao? = null
) {
    private fun activeCloudUid(expectedUserId: String? = null): String? {
        val current = auth.currentUser?.uid?.takeIf { it.isNotBlank() } ?: return null
        if (expectedUserId != null && expectedUserId != current) return null
        return current
    }

    // --- SUBJECTS ---
    fun observeSubjects(signedInUserId: String?): Flow<List<StudySubject>> {
        val uid = activeCloudUid(signedInUserId)
        return if (uid != null) {
            cloudRepo.observeSubjects(uid)
        } else {
            localWorkspaceDao.observeSubjects().map { list -> list.map { it.toDomain() } }
        }
    }

    suspend fun createSubject(
        title: String,
        description: String,
        colorIndex: Int,
        iconKey: String
    ): Result<String> {
        if (activeCloudUid() != null) {
            return cloudRepo.createSubject(title, description, colorIndex, iconKey)
        }
        val trimmedTitle = title.trim().take(120)
        val trimmedDesc = description.trim().take(500)
        if (trimmedTitle.isEmpty()) {
            return Result.failure(IllegalArgumentException("Subject title cannot be empty."))
        }
        return try {
            val now = System.currentTimeMillis()
            val newId = "subj_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            localWorkspaceDao.upsertSubject(
                LocalSubjectEntity(
                    id = newId,
                    title = trimmedTitle,
                    description = trimmedDesc,
                    colorIndex = colorIndex.coerceIn(0, 7),
                    iconKey = iconKey.take(40).ifBlank { "science" },
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
            Result.success(newId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateSubjectMetadata(
        subjectId: String,
        title: String,
        description: String,
        colorIndex: Int,
        iconKey: String
    ): Result<Unit> {
        if (activeCloudUid() != null) {
            return cloudRepo.updateSubjectMetadata(subjectId, title, description, colorIndex, iconKey)
        }
        val trimmedTitle = title.trim().take(120)
        if (trimmedTitle.isEmpty() || subjectId.isBlank()) {
            return Result.failure(IllegalArgumentException("Invalid subject fields."))
        }
        return try {
            localWorkspaceDao.updateSubjectMetadata(
                subjectId = subjectId,
                title = trimmedTitle,
                description = description.trim().take(500),
                colorIndex = colorIndex.coerceIn(0, 7),
                iconKey = iconKey.take(40).ifBlank { "science" },
                updatedAtMillis = System.currentTimeMillis()
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateSubjectProgress(
        subjectId: String,
        fileCount: Int? = null,
        totalPages: Int? = null,
        progressPercent: Int? = null,
        lastFileName: String? = null,
        lastPageRead: Int? = null,
        knowledgeSummary: String? = null
    ): Result<Unit> {
        if (activeCloudUid() != null) {
            return cloudRepo.updateSubjectProgress(
                subjectId = subjectId,
                fileCount = fileCount,
                totalPages = totalPages,
                progressPercent = progressPercent,
                lastFileName = lastFileName,
                lastPageRead = lastPageRead,
                knowledgeSummary = knowledgeSummary
            )
        }
        if (subjectId.isBlank()) return Result.failure(IllegalArgumentException("Blank subjectId"))
        return try {
            val existing = localWorkspaceDao.getSubjectById(subjectId) ?: return Result.success(Unit)
            localWorkspaceDao.upsertSubject(
                existing.copy(
                    fileCount = fileCount?.coerceIn(0, 500) ?: existing.fileCount,
                    totalPages = totalPages?.coerceIn(0, 100000) ?: existing.totalPages,
                    progressPercent = progressPercent?.coerceIn(0, 100) ?: existing.progressPercent,
                    lastFileName = lastFileName?.take(240) ?: existing.lastFileName,
                    lastPageRead = lastPageRead?.coerceIn(0, 100000) ?: existing.lastPageRead,
                    knowledgeSummary = knowledgeSummary?.take(8000) ?: existing.knowledgeSummary,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteSubject(subjectId: String): Result<Unit> {
        if (subjectId.isBlank()) return Result.success(Unit)
        return try {
            localWorkspaceDao.deleteArtifactsBySubject(subjectId)
            localWorkspaceDao.deleteFlashcardsBySubject(subjectId)
            localWorkspaceDao.deleteQuizResultsBySubject(subjectId)
            localWorkspaceDao.deleteChatMessagesBySubject(subjectId)
            localWorkspaceDao.deleteActivitiesBySubject(subjectId)
            localWorkspaceDao.deleteTopicMasteryBySubject(subjectId)
            localWorkspaceDao.invalidateSubjectAnalysisCache(subjectId)
            localWorkspaceDao.deleteSubjectMemory(subjectId)
            localWorkspaceDao.deleteCourseTopicsBySubject(subjectId)
            localWorkspaceDao.deleteExtractionReport(subjectId)
            localWorkspaceDao.deleteAutonomousSession(subjectId)
            localWorkspaceDao.deleteDocumentAiMemoryBySubject(subjectId)
            docIntelligenceDao?.let { dao ->
                dao.deleteKnowledgeMapsForSubject(subjectId)
                dao.deleteTopicsForSubject(subjectId)
                dao.deleteCoverageForSubject(subjectId)
                dao.deleteExplanationsForSubject(subjectId)
            }
            localWorkspaceDao.deleteSubject(subjectId)
            if (activeCloudUid() != null) {
                cloudRepo.deleteSubject(subjectId)
            } else {
                Result.success(Unit)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- ARTIFACTS ---
    fun observeArtifacts(signedInUserId: String?, subjectId: String): Flow<List<StudyArtifact>> {
        val uid = activeCloudUid(signedInUserId)
        return if (uid != null) {
            cloudRepo.observeArtifacts(uid, subjectId)
        } else {
            localWorkspaceDao.observeArtifacts(subjectId).map { list -> list.map { it.toDomain() } }
        }
    }

    suspend fun saveArtifact(
        subjectId: String,
        mode: String,
        title: String,
        content: String,
        scopeLabel: String,
        existingArtifactId: String? = null
    ): Result<String> {
        if (activeCloudUid() != null) {
            return cloudRepo.saveArtifact(subjectId, mode, title, content, scopeLabel, existingArtifactId)
        }
        val cleanContent = content.trim().take(159_000)
        if (subjectId.isBlank() || cleanContent.isEmpty()) {
            return Result.failure(IllegalArgumentException("Artifact content cannot be empty."))
        }
        return try {
            val now = System.currentTimeMillis()
            val targetId = existingArtifactId?.takeIf { it.isNotBlank() }
                ?: "art_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val existing = localWorkspaceDao.getArtifactById(targetId)
            localWorkspaceDao.upsertArtifact(
                LocalArtifactEntity(
                    id = targetId,
                    subjectId = subjectId,
                    mode = mode,
                    title = title.trim().take(200).ifBlank { mode },
                    content = cleanContent,
                    scopeLabel = scopeLabel.trim().take(240),
                    createdAtMillis = existing?.createdAtMillis ?: now,
                    updatedAtMillis = now
                )
            )
            Result.success(targetId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- FLASHCARDS ---
    fun observeFlashcards(signedInUserId: String?, subjectId: String): Flow<List<StudyFlashcard>> {
        val uid = activeCloudUid(signedInUserId)
        return if (uid != null) {
            cloudRepo.observeFlashcards(uid, subjectId)
        } else {
            localWorkspaceDao.observeFlashcards(subjectId).map { list -> list.map { it.toDomain() } }
        }
    }

    suspend fun addFlashcards(
        subjectId: String,
        cards: List<Triple<String, String, String>>
    ): Result<Unit> {
        val now = System.currentTimeMillis()
        val entities = cards.mapIndexedNotNull { idx, (front, back, citation) ->
            val cleanFront = front.trim().take(1000)
            val cleanBack = back.trim().take(2500)
            if (cleanFront.isEmpty() || cleanBack.isEmpty()) null
            else LocalFlashcardEntity(
                id = "card_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                subjectId = subjectId,
                front = cleanFront,
                back = cleanBack,
                citation = citation.trim().take(240),
                mastered = false,
                reviewCount = 0,
                easeFactor = 2.5f,
                intervalDays = 0,
                repetitions = 0,
                nextReviewAtMillis = 0L,
                createdAtMillis = now + idx,
                updatedAtMillis = now + idx
            )
        }
        // Always persist into local Room so SM-2 Spaced Repetition deck works offline and in Study Tools
        if (entities.isNotEmpty()) {
            runCatching { localWorkspaceDao.insertFlashcards(entities) }
        }
        if (activeCloudUid() != null) {
            return cloudRepo.addFlashcards(subjectId, cards)
        }
        return Result.success(Unit)
    }

    suspend fun updateFlashcardMastery(
        cardId: String,
        mastered: Boolean,
        reviewCount: Int
    ): Result<Unit> {
        if (activeCloudUid() != null) {
            return cloudRepo.updateFlashcardMastery(cardId, mastered, reviewCount)
        }
        return try {
            localWorkspaceDao.updateFlashcardMastery(
                cardId = cardId,
                mastered = mastered,
                reviewCount = reviewCount.coerceIn(0, 10000),
                updatedAtMillis = System.currentTimeMillis()
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- QUIZ RESULTS ---
    fun observeQuizResults(signedInUserId: String?, subjectId: String): Flow<List<QuizResult>> {
        val uid = activeCloudUid(signedInUserId)
        return if (uid != null) {
            cloudRepo.observeQuizResults(uid, subjectId)
        } else {
            localWorkspaceDao.observeQuizResults(subjectId).map { list -> list.map { it.toDomain() } }
        }
    }

    suspend fun recordQuizResult(
        subjectId: String,
        quizTitle: String,
        score: Int,
        totalQuestions: Int,
        summaryNote: String
    ): Result<Unit> {
        if (activeCloudUid() != null) {
            return cloudRepo.recordQuizResult(subjectId, quizTitle, score, totalQuestions, summaryNote)
        }
        val safeTotal = totalQuestions.coerceIn(1, 200)
        val safeScore = score.coerceIn(0, safeTotal)
        val pct = ((safeScore * 100f) / safeTotal).toInt().coerceIn(0, 100)
        return try {
            localWorkspaceDao.insertQuizResult(
                LocalQuizResultEntity(
                    id = "quiz_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                    subjectId = subjectId,
                    quizTitle = quizTitle.trim().take(200).ifBlank { "Quiz" },
                    score = safeScore,
                    totalQuestions = safeTotal,
                    percentage = pct,
                    summaryNote = summaryNote.trim().take(1500),
                    createdAtMillis = System.currentTimeMillis()
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- AI TUTOR CHAT MESSAGES ---
    fun observeChatMessages(signedInUserId: String?, subjectId: String): Flow<List<TutorChatMessage>> {
        val uid = activeCloudUid(signedInUserId)
        return if (uid != null) {
            cloudRepo.observeChatMessages(uid, subjectId)
        } else {
            localWorkspaceDao.observeChatMessages(subjectId).map { list -> list.map { it.toDomain() } }
        }
    }

    suspend fun addChatMessage(
        subjectId: String,
        senderRole: String,
        content: String,
        citations: List<String>,
        scopeFileName: String
    ): Result<Unit> {
        if (activeCloudUid() != null) {
            return cloudRepo.addChatMessage(subjectId, senderRole, content, citations, scopeFileName)
        }
        val cleanContent = content.trim().take(39_000)
        if (cleanContent.isEmpty() || subjectId.isBlank()) {
            return Result.failure(IllegalArgumentException("Message content cannot be empty."))
        }
        return try {
            localWorkspaceDao.insertChatMessage(
                LocalChatMessageEntity(
                    id = "msg_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                    subjectId = subjectId,
                    senderRole = if (senderRole == "TUTOR") "TUTOR" else "USER",
                    content = cleanContent,
                    citationsJson = encodeCitationsToJson(citations),
                    scopeFileName = scopeFileName.trim().take(240),
                    createdAtMillis = System.currentTimeMillis()
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun clearChatMessages(subjectId: String): Result<Unit> {
        if (subjectId.isBlank()) return Result.success(Unit)
        return try {
            localWorkspaceDao.deleteChatMessagesBySubject(subjectId)
            if (activeCloudUid() != null) {
                cloudRepo.clearChatMessages(subjectId)
            } else {
                Result.success(Unit)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- RECENT ACTIVITIES ---
    fun observeActivities(signedInUserId: String?): Flow<List<StudyActivity>> {
        val uid = activeCloudUid(signedInUserId)
        return if (uid != null) {
            cloudRepo.observeActivities(uid)
        } else {
            localWorkspaceDao.observeActivities().map { list -> list.map { it.toDomain() } }
        }
    }

    suspend fun recordActivity(
        subjectId: String,
        subjectTitle: String,
        activityType: String,
        detail: String
    ): Result<Unit> {
        if (activeCloudUid() != null) {
            return cloudRepo.recordActivity(subjectId, subjectTitle, activityType, detail)
        }
        val cleanDetail = detail.trim().take(300)
        val cleanTitle = subjectTitle.trim().take(120)
        if (subjectId.isBlank() || cleanDetail.isEmpty() || cleanTitle.isEmpty()) {
            return Result.success(Unit)
        }
        return try {
            localWorkspaceDao.insertActivity(
                LocalActivityEntity(
                    id = "act_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                    subjectId = subjectId,
                    subjectTitle = cleanTitle,
                    activityType = activityType,
                    detail = cleanDetail,
                    createdAtMillis = System.currentTimeMillis()
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- SM-2 SPACED REPETITION FLASHCARDS ---
    fun observeAllLocalFlashcards(): Flow<List<LocalFlashcardEntity>> =
        localWorkspaceDao.observeAllFlashcards()

    suspend fun rateFlashcardSm2(cardId: String, quality: RecallQuality): Result<Int> {
        return try {
            val now = System.currentTimeMillis()
            val existing = localWorkspaceDao.getFlashcardById(cardId)
            if (existing != null) {
                val res = Sm2Scheduler.schedule(
                    currentEaseFactor = existing.easeFactor,
                    currentIntervalDays = existing.intervalDays,
                    currentRepetitions = existing.repetitions,
                    quality = quality,
                    nowMillis = now
                )
                val isMastered = quality == RecallQuality.GOOD || quality == RecallQuality.EASY
                val nextCount = existing.reviewCount + 1
                localWorkspaceDao.updateFlashcardSm2(
                    cardId = cardId,
                    mastered = isMastered,
                    reviewCount = nextCount,
                    easeFactor = res.easeFactor,
                    intervalDays = res.intervalDays,
                    repetitions = res.repetitions,
                    nextReviewAtMillis = res.nextReviewAtMillis,
                    updatedAtMillis = now
                )
                if (activeCloudUid() != null) {
                    runCatching { cloudRepo.updateFlashcardMastery(cardId, isMastered, nextCount) }
                }
                Result.success(res.intervalDays)
            } else {
                // Card only existed in cloud; still update cloud mastery
                val isMastered = quality == RecallQuality.GOOD || quality == RecallQuality.EASY
                if (activeCloudUid() != null) {
                    cloudRepo.updateFlashcardMastery(cardId, isMastered, 1)
                }
                Result.success(if (isMastered) 1 else 0)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- RECENT QUIZ RESULTS ---
    fun observeRecentQuizResults(): Flow<List<LocalQuizResultEntity>> =
        localWorkspaceDao.observeRecentQuizResults()

    // --- HOMEWORK SOLVER HISTORY ---
    fun observeHomeworkSolutions(): Flow<List<HomeworkSolutionEntity>> =
        localWorkspaceDao.observeHomeworkSolutions()

    suspend fun saveHomeworkSolution(entity: HomeworkSolutionEntity) {
        localWorkspaceDao.upsertHomeworkSolution(entity)
    }

    suspend fun deleteHomeworkSolution(solutionId: String) {
        localWorkspaceDao.deleteHomeworkSolution(solutionId)
    }

    // --- WEAK-TOPIC MASTERY ANALYTICS ---
    fun observeAllTopicMastery(): Flow<List<TopicMasteryEntity>> =
        localWorkspaceDao.observeAllTopicMastery()

    suspend fun recordTopicMasteryBatch(
        subjectId: String,
        topicResults: Map<String, Pair<Int, Int>>
    ) {
        if (subjectId.isBlank() || topicResults.isEmpty()) return
        val now = System.currentTimeMillis()
        topicResults.forEach { (rawTopic, pair) ->
            val label = rawTopic.trim().take(80)
            if (label.isEmpty()) return@forEach
            val key = label.lowercase().replace(Regex("\\s+"), "_")
            val existing = localWorkspaceDao.getTopicMastery(subjectId, key)
            val entity = if (existing != null) {
                existing.copy(
                    topicLabel = label,
                    correctCount = existing.correctCount + pair.first,
                    totalCount = existing.totalCount + pair.second,
                    lastTestedAtMillis = now
                )
            } else {
                TopicMasteryEntity(
                    id = "tm_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                    subjectId = subjectId,
                    topicKey = key,
                    topicLabel = label,
                    correctCount = pair.first,
                    totalCount = pair.second,
                    lastTestedAtMillis = now
                )
            }
            localWorkspaceDao.upsertTopicMastery(entity)
        }
    }

    // --- FULL MATERIAL INTELLIGENCE: COURSE CURRICULUM & EXTRACTION REPORT ---
    fun observeCourseTopics(subjectId: String): Flow<List<CourseTopicEntity>> =
        localWorkspaceDao.observeCourseTopics(subjectId)

    suspend fun getCourseTopics(subjectId: String): List<CourseTopicEntity> =
        localWorkspaceDao.getCourseTopics(subjectId)

    suspend fun replaceCourseTopics(subjectId: String, topics: List<CourseTopicEntity>) {
        localWorkspaceDao.deleteCourseTopicsBySubject(subjectId)
        if (topics.isNotEmpty()) {
            localWorkspaceDao.upsertCourseTopics(topics)
        }
    }

    suspend fun upsertCourseTopic(topic: CourseTopicEntity) {
        localWorkspaceDao.upsertCourseTopic(topic)
    }

    fun observeExtractionReport(subjectId: String): Flow<MaterialExtractionReportEntity?> =
        localWorkspaceDao.observeExtractionReport(subjectId)

    suspend fun getExtractionReport(subjectId: String): MaterialExtractionReportEntity? =
        localWorkspaceDao.getExtractionReport(subjectId)

    suspend fun saveExtractionReport(report: MaterialExtractionReportEntity) {
        localWorkspaceDao.upsertExtractionReport(report)
    }

    // --- AUTONOMOUS TUTOR PERSISTENT SESSION ---
    fun observeAutonomousSession(subjectId: String): Flow<AutonomousTutorSessionEntity?> =
        localWorkspaceDao.observeAutonomousSession(subjectId)

    suspend fun getAutonomousSession(subjectId: String): AutonomousTutorSessionEntity? =
        localWorkspaceDao.getAutonomousSession(subjectId)

    suspend fun saveAutonomousSession(session: AutonomousTutorSessionEntity) {
        localWorkspaceDao.upsertAutonomousSession(session)
    }

    suspend fun clearAutonomousSession(subjectId: String) {
        localWorkspaceDao.deleteAutonomousSession(subjectId)
    }

    // --- CONTENT-HASH ANALYSIS CACHE ---
    suspend fun getCompleteAnalysisCache(cacheKey: String): AiAnalysisCacheEntity? =
        localWorkspaceDao.getCompleteAnalysisCache(cacheKey)

    suspend fun saveAnalysisCache(entry: AiAnalysisCacheEntity) {
        if (!entry.isComplete || entry.resultJson.isBlank()) return
        localWorkspaceDao.upsertAnalysisCache(entry)
    }

    suspend fun invalidateSubjectAnalysisCache(subjectId: String) {
        if (subjectId.isNotBlank()) {
            localWorkspaceDao.invalidateSubjectAnalysisCache(subjectId)
        }
    }

    // --- SMART SUBJECT MEMORY ---
    suspend fun getSubjectMemory(subjectId: String): SubjectMemoryEntity? =
        localWorkspaceDao.getSubjectMemory(subjectId)

    fun observeSubjectMemory(subjectId: String): Flow<SubjectMemoryEntity?> =
        localWorkspaceDao.observeSubjectMemory(subjectId)

    suspend fun saveSubjectMemory(memory: SubjectMemoryEntity) {
        localWorkspaceDao.upsertSubjectMemory(memory)
    }

    // --- PER-OPERATION AI TELEMETRY LOGS ---
    fun observeAiUsageLogs(): Flow<List<AiUsageLogEntity>> =
        localWorkspaceDao.observeAiUsageLogs()

    suspend fun getRecentAiUsageLogs(): List<AiUsageLogEntity> =
        localWorkspaceDao.getRecentAiUsageLogs()

    suspend fun recordAiUsageLog(log: AiUsageLogEntity) {
        localWorkspaceDao.insertAiUsageLog(log)
    }

    suspend fun clearAiUsageLogs() {
        localWorkspaceDao.clearAiUsageLogs()
    }

    // --- PER-DOCUMENT AI MEMORY (ISOLATED PER PDF FILE) ---
    fun observeDocumentAiMemory(pdfFileId: String): Flow<com.example.domain.ai.DocumentAiMemory?> =
        localWorkspaceDao.observeDocumentAiMemory(pdfFileId).map { it?.toDomain() }

    suspend fun getDocumentAiMemory(pdfFileId: String): com.example.domain.ai.DocumentAiMemory? =
        localWorkspaceDao.getDocumentAiMemory(pdfFileId)?.toDomain()

    suspend fun saveDocumentAiMemory(memory: com.example.domain.ai.DocumentAiMemory) {
        if (memory.pdfFileId.isBlank()) return
        localWorkspaceDao.upsertDocumentAiMemory(
            com.example.data.local.DocumentAiMemoryEntity.fromDomain(memory)
        )
    }

    suspend fun deleteDocumentAiMemory(pdfFileId: String) {
        if (pdfFileId.isBlank()) return
        localWorkspaceDao.deleteDocumentAiMemory(pdfFileId)
    }

    private val lastSyncedMapHashByDocId = ConcurrentHashMap<String, String>()
    private val lastSyncedExplanationHashById = ConcurrentHashMap<String, String>()

    // --- FULL DOCUMENT INTELLIGENCE CLOUD SYNC & HYDRATION ---
    suspend fun syncKnowledgeMapAndTopics(
        map: KnowledgeMapEntity,
        topics: List<KnowledgeTopicEntity>,
        coverage: DocumentCoverageEntity
    ): Result<Unit> {
        if (activeCloudUid() == null) return Result.success(Unit)
        val syncHash = TokenEstimator.shortSha256(
            "${map.mapId}|${map.materialHash}|${map.status}|${map.completedBatches}|${map.overview.hashCode()}|" +
                "${topics.size}|${topics.sumOf { it.title.hashCode() + it.pageNumbersJson.hashCode() }}|" +
                "${coverage.indexedBlocks}|${coverage.ocrPendingPages}|${coverage.isTrulyComplete}"
        )
        if (lastSyncedMapHashByDocId[map.documentId] == syncHash) {
            return Result.success(Unit)
        }
        return cloudRepo.syncKnowledgeMapAndTopics(map, topics, coverage).onSuccess {
            lastSyncedMapHashByDocId[map.documentId] = syncHash
        }
    }

    suspend fun syncTopicExplanation(explanation: TopicExplanationEntity): Result<Unit> {
        if (activeCloudUid() == null) return Result.success(Unit)
        val syncHash = TokenEstimator.shortSha256(
            "${explanation.explanationId}|${explanation.materialHash}|${explanation.fullMarkdown.hashCode()}|${explanation.coveragePercent}"
        )
        if (lastSyncedExplanationHashById[explanation.explanationId] == syncHash) {
            return Result.success(Unit)
        }
        return cloudRepo.syncTopicExplanation(explanation).onSuccess {
            lastSyncedExplanationHashById[explanation.explanationId] = syncHash
        }
    }

    suspend fun hydrateDocumentIntelligenceFromCloud(subjectId: String): Result<Unit> {
        if (activeCloudUid() == null || subjectId.isBlank()) return Result.success(Unit)
        val dao = docIntelligenceDao ?: return Result.success(Unit)
        return cloudRepo.fetchDocumentIntelligenceForSubject(subjectId).map { snap ->
            snap.maps.forEach { cloudMap ->
                val localMap = dao.getKnowledgeMapForDocument(cloudMap.documentId)
                if (localMap == null || cloudMap.updatedAtMillis > localMap.updatedAtMillis) {
                    dao.upsertKnowledgeMap(cloudMap)
                }
            }
            if (snap.topics.isNotEmpty()) {
                val localTopics = dao.getTopicsForSubject(subjectId).associateBy { it.topicId }
                val newer = snap.topics.filter { t ->
                    val existing = localTopics[t.topicId]
                    existing == null || t.updatedAtMillis > existing.updatedAtMillis
                }
                if (newer.isNotEmpty()) {
                    dao.upsertTopics(newer)
                }
            }
            snap.coverages.forEach { cloudCov ->
                val localCov = dao.getCoverageForDocument(cloudCov.documentId)
                if (localCov == null || cloudCov.updatedAtMillis > localCov.updatedAtMillis) {
                    dao.upsertCoverage(cloudCov)
                }
            }
            snap.explanations.forEach { cloudExp ->
                val localExp = dao.getTopicExplanationById(cloudExp.explanationId)
                if (localExp == null || cloudExp.updatedAtMillis > localExp.updatedAtMillis) {
                    dao.upsertTopicExplanation(cloudExp)
                }
            }
        }
    }
}

