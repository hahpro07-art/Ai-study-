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
import com.example.data.local.ChunkEmbeddingEntity
import com.example.data.local.LocalActivityEntity
import com.example.data.local.LocalArtifactEntity
import com.example.data.local.LocalChatMessageEntity
import com.example.data.local.LocalConversationEntity
import com.example.data.local.LocalFlashcardEntity
import com.example.data.local.LocalQuizResultEntity
import com.example.data.local.LocalSubjectEntity
import com.example.data.local.MaterialExtractionReportEntity
import com.example.data.local.StudyWorkspaceLocalDao
import com.example.data.local.SubjectMemoryEntity
import com.example.data.local.TopicMasteryEntity
import com.example.data.local.TutorConversation
import com.example.data.local.UNFILED_SUBJECT_ID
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
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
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
    private val auth: FirebaseAuth? = runCatching { Firebase.auth }.getOrNull(),
    private val docIntelligenceDao: DocumentIntelligenceDao? = null
) {
    // Signed-in identity is still needed for ownership, Play and backup. New learning
    // content belongs to Room. Preserve read access to legacy records during migration.
    private val mirrorStudyContent = false

    private val deletedSubjectIds = ConcurrentHashMap.newKeySet<String>()

    fun seedDeletedSubjectIds(ids: Collection<String>) {
        ids.filter { it.isNotBlank() }.forEach { deletedSubjectIds.add(it) }
    }

    fun markSubjectDeleted(subjectId: String) {
        if (subjectId.isNotBlank()) deletedSubjectIds.add(subjectId)
    }

    private fun activeCloudUid(expectedUserId: String? = null): String? {
        val current = auth?.currentUser?.uid?.takeIf { it.isNotBlank() } ?: return null
        if (expectedUserId != null && expectedUserId != current) return null
        return current
    }

    // --- SUBJECTS ---
    fun observeSubjects(signedInUserId: String?): Flow<List<StudySubject>> {
        val uid = activeCloudUid(signedInUserId)
        val localFlow = localWorkspaceDao.observeSubjects()
            .distinctUntilChanged()
            .map { list -> list.map { it.toDomain() } }

        return if (uid != null) {
            val safeCloudFlow = cloudRepo.observeSubjects(uid)
                .map { list -> list.filter { it.id !in deletedSubjectIds } }
                .distinctUntilChanged()
                .onEach { cloudSubjects ->
                    // Diff-checked single-transaction batch mirror into Room (0 writes when unchanged!)
                    runCatching {
                        val existingById = localWorkspaceDao.getAllSubjectsSnapshot().associateBy { it.id }
                        val changed = cloudSubjects.mapNotNull { s ->
                            if (s.id.isBlank() || s.id in deletedSubjectIds) return@mapNotNull null
                            val existing = existingById[s.id]
                            val createdMs = s.createdAt?.toDate()?.time
                                ?: existing?.createdAtMillis
                                ?: System.currentTimeMillis()
                            val updatedMs = s.updatedAt?.toDate()?.time
                                ?: existing?.updatedAtMillis
                                ?: System.currentTimeMillis()
                            val candidate = LocalSubjectEntity(
                                id = s.id,
                                title = s.title,
                                description = s.description,
                                colorIndex = s.colorIndex,
                                iconKey = s.iconKey,
                                fileCount = maxOf(s.fileCount, existing?.fileCount ?: 0),
                                totalPages = maxOf(s.totalPages, existing?.totalPages ?: 0),
                                progressPercent = maxOf(s.progressPercent, existing?.progressPercent ?: 0),
                                lastFileName = s.lastFileName.ifBlank { existing?.lastFileName.orEmpty() },
                                lastPageRead = maxOf(s.lastPageRead, existing?.lastPageRead ?: 0),
                                knowledgeSummary = s.knowledgeSummary.ifBlank { existing?.knowledgeSummary.orEmpty() },
                                createdAtMillis = createdMs,
                                updatedAtMillis = updatedMs
                            )
                            if (existing == candidate) null else candidate
                        }
                        if (changed.isNotEmpty()) {
                            localWorkspaceDao.upsertSubjects(changed)
                        }
                    }
                }
                .onStart { emit(emptyList()) }
                .catch { _ ->
                    // Never block or hide the student's local subjects if Firestore fails
                    // (e.g., offline, project switch token refresh, or temporary rule propagation).
                    emit(emptyList())
                }

            combine(safeCloudFlow, localFlow) { cloudSubjects, localSubjects ->
                val activeLocal = localSubjects.filter { it.id !in deletedSubjectIds }
                val activeCloud = cloudSubjects.filter { it.id !in deletedSubjectIds }
                if (activeCloud.isEmpty()) {
                    activeLocal
                } else {
                    val mergedById = LinkedHashMap<String, StudySubject>()
                    val localById = activeLocal.associateBy { it.id }
                    for (cloud in activeCloud) {
                        val local = localById[cloud.id]
                        mergedById[cloud.id] = if (local != null) {
                            cloud.copy(
                                fileCount = maxOf(cloud.fileCount, local.fileCount),
                                totalPages = maxOf(cloud.totalPages, local.totalPages),
                                progressPercent = maxOf(cloud.progressPercent, local.progressPercent),
                                lastFileName = cloud.lastFileName.ifBlank { local.lastFileName },
                                lastPageRead = maxOf(cloud.lastPageRead, local.lastPageRead),
                                knowledgeSummary = cloud.knowledgeSummary.ifBlank { local.knowledgeSummary }
                            )
                        } else {
                            cloud
                        }
                    }
                    for (local in activeLocal) {
                        if (!mergedById.containsKey(local.id)) {
                            mergedById[local.id] = local
                        }
                    }
                    mergedById.values.toList()
                }
            }.distinctUntilChanged()
        } else {
            localFlow
        }
    }

    suspend fun getLocalSubjectsSnapshot(): List<StudySubject> =
        localWorkspaceDao.getAllSubjectsSnapshot()
            .filter { it.id !in deletedSubjectIds && !isVirtualUnfiledSubject(it.id) }
            .map { it.toDomain() }

    /**
     * Guarantees every active file bound to a non-unfiled [subjectId] has a corresponding
     * persisted subject row in Room so files never fall into "Unfiled" during startup or offline loads.
     */
    suspend fun ensureSubjectAnchorExistsIfMissing(
        subjectId: String,
        filesForSubject: List<com.example.data.local.PdfFileEntity>
    ): Boolean {
        val cleanSid = subjectId.trim()
        if (isVirtualUnfiledSubject(cleanSid) || cleanSid in deletedSubjectIds) return false
        if (localWorkspaceDao.getSubjectById(cleanSid) != null) return false
        val now = System.currentTimeMillis()
        val anchorTitle = filesForSubject.firstOrNull()?.displayName
            ?.substringBeforeLast('.')
            ?.trim()
            ?.take(80)
            ?.ifBlank { "Restored Subject" }
            ?: "Restored Subject"
        localWorkspaceDao.upsertSubject(
            LocalSubjectEntity(
                id = cleanSid,
                title = anchorTitle,
                description = "",
                colorIndex = kotlin.math.abs(cleanSid.hashCode()) % 8,
                iconKey = "science",
                fileCount = filesForSubject.size,
                totalPages = filesForSubject.sumOf { it.pageCount.coerceAtLeast(1) },
                progressPercent = 0,
                lastFileName = filesForSubject.firstOrNull()?.displayName.orEmpty(),
                lastPageRead = filesForSubject.firstOrNull()?.lastReadPage ?: 0,
                knowledgeSummary = "",
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )
        return true
    }

    suspend fun createSubject(
        title: String,
        description: String,
        colorIndex: Int,
        iconKey: String
    ): Result<String> {
        val trimmedTitle = title.trim().take(120)
        val trimmedDesc = description.trim().take(500)
        if (trimmedTitle.isEmpty()) {
            return Result.failure(IllegalArgumentException("Subject title cannot be empty."))
        }
        val now = System.currentTimeMillis()
        if (activeCloudUid() != null) {
            val cloudResult = cloudRepo.createSubject(trimmedTitle, trimmedDesc, colorIndex, iconKey)
            val resolvedId = cloudResult.getOrNull()
                ?: "subj_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            runCatching {
                localWorkspaceDao.upsertSubject(
                    LocalSubjectEntity(
                        id = resolvedId,
                        title = trimmedTitle,
                        description = trimmedDesc,
                        colorIndex = colorIndex.coerceIn(0, 7),
                        iconKey = iconKey.take(40).ifBlank { "science" },
                        createdAtMillis = now,
                        updatedAtMillis = now
                    )
                )
            }
            return Result.success(resolvedId)
        }
        return try {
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
            if (activeCloudUid() != null) {
                runCatching { cloudRepo.updateSubjectMetadata(subjectId, title, description, colorIndex, iconKey) }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun isVirtualUnfiledSubject(subjectId: String): Boolean =
        subjectId.isBlank() || subjectId == UNFILED_SUBJECT_ID

    suspend fun updateSubjectProgress(
        subjectId: String,
        fileCount: Int? = null,
        totalPages: Int? = null,
        progressPercent: Int? = null,
        lastFileName: String? = null,
        lastPageRead: Int? = null,
        knowledgeSummary: String? = null
    ): Result<Unit> {
        if (subjectId.isBlank()) return Result.failure(IllegalArgumentException("Blank subjectId"))
        if (subjectId == UNFILED_SUBJECT_ID) return Result.success(Unit)
        return try {
            val existing = localWorkspaceDao.getSubjectById(subjectId)
            if (existing != null) {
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
            }
            if (activeCloudUid() != null) {
                runCatching {
                    cloudRepo.updateSubjectProgress(
                        subjectId = subjectId,
                        fileCount = fileCount,
                        totalPages = totalPages,
                        progressPercent = progressPercent,
                        lastFileName = lastFileName,
                        lastPageRead = lastPageRead,
                        knowledgeSummary = knowledgeSummary
                    )
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteSubject(subjectId: String): Result<Unit> {
        if (isVirtualUnfiledSubject(subjectId)) return Result.success(Unit)
        deletedSubjectIds.add(subjectId)
        return try {
            docIntelligenceDao?.deleteSubjectIntelligenceAtomically(subjectId)
            localWorkspaceDao.deleteSubjectWorkspaceAtomically(subjectId)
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
        val localFlow = localWorkspaceDao.observeArtifacts(subjectId)
            .distinctUntilChanged()
            .map { list -> list.map { it.toDomain() } }
        return if (uid != null) {
            val safeCloud = cloudRepo.observeArtifacts(uid, subjectId)
                .distinctUntilChanged()
                .catch { emit(emptyList()) }
            combine(safeCloud, localFlow) { cloudList, localList ->
                if (cloudList.isEmpty()) localList
                else {
                    val map = LinkedHashMap<String, StudyArtifact>()
                    cloudList.forEach { map[it.id] = it }
                    localList.forEach { if (!map.containsKey(it.id)) map[it.id] = it }
                    map.values.toList()
                }
            }.distinctUntilChanged()
        } else {
            localFlow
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
        val cleanContent = content.trim().take(159_000)
        if (subjectId.isBlank() || cleanContent.isEmpty()) {
            return Result.failure(IllegalArgumentException("Artifact content cannot be empty."))
        }
        return try {
            val now = System.currentTimeMillis()
            val cloudId = if (mirrorStudyContent && activeCloudUid() != null) {
                cloudRepo.saveArtifact(subjectId, mode, title, content, scopeLabel, existingArtifactId).getOrNull()
            } else null
            val targetId = cloudId
                ?: existingArtifactId?.takeIf { it.isNotBlank() }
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
        val localFlow = localWorkspaceDao.observeFlashcards(subjectId)
            .distinctUntilChanged()
            .map { list -> list.map { it.toDomain() } }
        return if (uid != null) {
            val safeCloud = cloudRepo.observeFlashcards(uid, subjectId)
                .distinctUntilChanged()
                .catch { emit(emptyList()) }
            combine(safeCloud, localFlow) { cloudList, localList ->
                if (cloudList.isEmpty()) localList
                else {
                    val mergedById = LinkedHashMap<String, StudyFlashcard>()
                    val seenContentKeys = HashSet<String>()
                    fun contentKey(c: StudyFlashcard): String =
                        "${c.front.trim().lowercase()}::${c.back.trim().lowercase()}"

                    val localById = localList.associateBy { it.id }
                    cloudList.forEach { cloud ->
                        val local = localById[cloud.id]
                        val resolved = if (local != null) {
                            if (local.reviewCount >= cloud.reviewCount) local else cloud
                        } else {
                            cloud
                        }
                        mergedById[resolved.id] = resolved
                        seenContentKeys.add(contentKey(resolved))
                    }
                    localList.forEach { local ->
                        if (!mergedById.containsKey(local.id) && seenContentKeys.add(contentKey(local))) {
                            mergedById[local.id] = local
                        }
                    }
                    mergedById.values.toList()
                }
            }.distinctUntilChanged()
        } else {
            localFlow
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
            localWorkspaceDao.insertFlashcards(entities)
            if (mirrorStudyContent && activeCloudUid() != null) {
                runCatching { cloudRepo.addFlashcardsWithIds(subjectId, entities) }
            }
        }
        return Result.success(Unit)
    }

    suspend fun updateFlashcardMastery(
        cardId: String,
        mastered: Boolean,
        reviewCount: Int
    ): Result<Unit> {
        return try {
            localWorkspaceDao.updateFlashcardMastery(
                cardId = cardId,
                mastered = mastered,
                reviewCount = reviewCount.coerceIn(0, 10000),
                updatedAtMillis = System.currentTimeMillis()
            )
            if (mirrorStudyContent && activeCloudUid() != null) {
                runCatching { cloudRepo.updateFlashcardMastery(cardId, mastered, reviewCount) }
            }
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
        val localFlow = localWorkspaceDao.observeQuizResults(subjectId)
            .distinctUntilChanged()
            .map { list -> list.map { it.toDomain() } }
        return if (uid != null) {
            val safeCloud = cloudRepo.observeQuizResults(uid, subjectId)
                .distinctUntilChanged()
                .catch { emit(emptyList()) }
            combine(safeCloud, localFlow) { cloudList, localList ->
                if (cloudList.isEmpty()) localList
                else {
                    val map = LinkedHashMap<String, QuizResult>()
                    cloudList.forEach { map[it.id] = it }
                    localList.forEach { if (!map.containsKey(it.id)) map[it.id] = it }
                    map.values.toList()
                }
            }.distinctUntilChanged()
        } else {
            localFlow
        }
    }

    suspend fun recordQuizResult(
        subjectId: String,
        quizTitle: String,
        score: Int,
        totalQuestions: Int,
        summaryNote: String
    ): Result<Unit> {
        val safeTotal = totalQuestions.coerceIn(1, 200)
        val safeScore = score.coerceIn(0, safeTotal)
        val pct = ((safeScore * 100f) / safeTotal).toInt().coerceIn(0, 100)
        val cleanTitle = quizTitle.trim().take(200).ifBlank { "Quiz" }
        val cleanNote = summaryNote.trim().take(1500)
        val quizId = "quiz_${UUID.randomUUID().toString().replace("-", "").take(16)}"

        return try {
            localWorkspaceDao.insertQuizResult(
                LocalQuizResultEntity(
                    id = quizId,
                    subjectId = subjectId,
                    quizTitle = cleanTitle,
                    score = safeScore,
                    totalQuestions = safeTotal,
                    percentage = pct,
                    summaryNote = cleanNote,
                    createdAtMillis = System.currentTimeMillis()
                )
            )
            if (mirrorStudyContent && activeCloudUid() != null) {
                runCatching {
                    cloudRepo.recordQuizResult(
                        subjectId = subjectId,
                        quizTitle = cleanTitle,
                        score = safeScore,
                        totalQuestions = safeTotal,
                        summaryNote = cleanNote,
                        quizResultId = quizId
                    )
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- CONVERSATIONS & AI TUTOR CHAT MESSAGES (ISOLATED PER CONVERSATION) ---
    fun observeConversations(subjectId: String): Flow<List<TutorConversation>> =
        localWorkspaceDao.observeConversations(subjectId).map { list -> list.map { it.toDomain() } }

    suspend fun getConversations(subjectId: String): List<TutorConversation> =
        localWorkspaceDao.getConversations(subjectId).map { it.toDomain() }

    suspend fun searchConversations(subjectId: String, query: String): List<TutorConversation> {
        val clean = query.trim()
        return if (clean.isEmpty()) {
            getConversations(subjectId)
        } else {
            localWorkspaceDao.searchConversations(subjectId, clean).map { it.toDomain() }
        }
    }

    suspend fun createConversation(
        subjectId: String,
        title: String,
        linkedDocumentId: String = "",
        linkedDocumentName: String = ""
    ): Result<TutorConversation> {
        if (subjectId.isBlank()) {
            return Result.failure(IllegalArgumentException("Subject ID cannot be blank."))
        }
        return try {
            val now = System.currentTimeMillis()
            val entity = LocalConversationEntity(
                id = "conv_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                subjectId = subjectId,
                userId = activeCloudUid().orEmpty(),
                title = title.trim().take(120).ifBlank { "New Conversation" },
                linkedDocumentId = linkedDocumentId.trim().take(120),
                linkedDocumentName = linkedDocumentName.trim().take(240),
                lastMessagePreview = "",
                messageCount = 0,
                isPinned = false,
                createdAtMillis = now,
                updatedAtMillis = now
            )
            localWorkspaceDao.upsertConversation(entity)
            Result.success(entity.toDomain())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Ensures at least one valid conversation exists for [subjectId], seamlessly attaching any
     * legacy unassigned messages so prior history is never lost or mixed across new threads.
     */
    suspend fun ensureActiveConversation(
        subjectId: String,
        defaultTitle: String,
        linkedDocumentId: String = "",
        linkedDocumentName: String = ""
    ): TutorConversation {
        val existing = localWorkspaceDao.getConversations(subjectId)
        val unassignedCount = localWorkspaceDao.countUnassignedMessagesForSubject(subjectId)
        if (existing.isNotEmpty()) {
            val primary = existing.first()
            if (unassignedCount > 0) {
                localWorkspaceDao.assignUnassignedMessagesToConversation(subjectId, primary.id)
                val updatedCount = localWorkspaceDao.countMessagesInConversation(primary.id)
                localWorkspaceDao.updateConversationPreview(
                    conversationId = primary.id,
                    preview = primary.lastMessagePreview,
                    messageCount = updatedCount,
                    updatedAtMillis = System.currentTimeMillis()
                )
            }
            return primary.toDomain()
        }
        val created = createConversation(
            subjectId = subjectId,
            title = defaultTitle,
            linkedDocumentId = linkedDocumentId,
            linkedDocumentName = linkedDocumentName
        ).getOrThrow()
        if (unassignedCount > 0) {
            localWorkspaceDao.assignUnassignedMessagesToConversation(subjectId, created.id)
            val updatedCount = localWorkspaceDao.countMessagesInConversation(created.id)
            localWorkspaceDao.updateConversationPreview(
                conversationId = created.id,
                preview = created.lastMessagePreview,
                messageCount = updatedCount,
                updatedAtMillis = System.currentTimeMillis()
            )
            return created.copy(messageCount = updatedCount)
        }
        return created
    }

    suspend fun renameConversation(conversationId: String, newTitle: String): Result<Unit> {
        val clean = newTitle.trim().take(120)
        if (conversationId.isBlank() || clean.isEmpty()) {
            return Result.failure(IllegalArgumentException("Conversation title cannot be empty."))
        }
        return try {
            localWorkspaceDao.renameConversation(conversationId, clean, System.currentTimeMillis())
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun togglePinConversation(conversationId: String, isPinned: Boolean): Result<Unit> {
        if (conversationId.isBlank()) return Result.success(Unit)
        return try {
            localWorkspaceDao.setConversationPinned(conversationId, isPinned)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteConversation(conversationId: String): Result<Unit> {
        if (conversationId.isBlank()) return Result.success(Unit)
        return try {
            localWorkspaceDao.deleteChatMessagesByConversation(conversationId)
            localWorkspaceDao.deleteConversation(conversationId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeConversationMessages(
        conversationId: String,
        limit: Int = 50
    ): Flow<List<TutorChatMessage>> =
        localWorkspaceDao.observeRecentMessagesForConversation(conversationId, limit)
            .map { list -> list.map { it.toDomain() } }

    suspend fun loadOlderConversationMessages(
        conversationId: String,
        beforeMillis: Long,
        limit: Int = 40
    ): List<TutorChatMessage> =
        localWorkspaceDao.getOlderMessagesForConversation(conversationId, beforeMillis, limit)
            .map { it.toDomain() }

    suspend fun conversationForExport(id: String): List<TutorChatMessage> =
        localWorkspaceDao.messagesForExport(id).map { it.toDomain() }

    suspend fun countConversationMessages(conversationId: String): Int =
        localWorkspaceDao.countMessagesInConversation(conversationId)

    fun observeChatMessages(signedInUserId: String?, subjectId: String): Flow<List<TutorChatMessage>> {
        val uid = activeCloudUid(signedInUserId)
        return if (mirrorStudyContent && uid != null) {
            cloudRepo.observeChatMessages(uid, subjectId)
        } else {
            localWorkspaceDao.observeChatMessages(subjectId).map { list -> list.map { it.toDomain() } }
        }
    }

    /**
     * Persists a message inside its isolated [conversationId] in Room (for both guest and
     * signed-in users so multi-conversation history always works offline & deterministically),
     * updates the conversation preview/title/timestamp, and mirrors to Firestore when signed in
     * using the backward-compatible `chatMessages` schema.
     */
    suspend fun addChatMessage(
        subjectId: String,
        senderRole: String,
        content: String,
        citations: List<String>,
        scopeFileName: String,
        conversationId: String = "",
        modelUsed: String = "",
        requestedModelId: String = "",
        attachments: List<String> = emptyList()
    ): Result<Unit> {
        val cleanContent = content.trim().take(39_000)
        if (cleanContent.isEmpty() || subjectId.isBlank()) {
            return Result.failure(IllegalArgumentException("Message content cannot be empty."))
        }
        return try {
            val now = System.currentTimeMillis()
            val role = if (senderRole == "TUTOR") "TUTOR" else "USER"
            val effectiveConvId = conversationId.trim().ifBlank {
                ensureActiveConversation(
                    subjectId = subjectId,
                    defaultTitle = if (role == "USER") cleanContent.take(64) else "Study Chat",
                    linkedDocumentName = scopeFileName
                ).id
            }
            val uid = activeCloudUid().orEmpty()
            localWorkspaceDao.insertChatMessage(
                LocalChatMessageEntity(
                    id = "msg_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                    subjectId = subjectId,
                    senderRole = role,
                    content = cleanContent,
                    citationsJson = encodeCitationsToJson(citations),
                    scopeFileName = scopeFileName.trim().take(240),
                    createdAtMillis = now,
                    conversationId = effectiveConvId,
                    userId = uid,
                    attachmentsJson = encodeCitationsToJson(attachments),
                    modelUsed = modelUsed.trim().take(80),
                    requestedModelId = requestedModelId.trim().take(80)
                )
            )
            // Update conversation metadata (preview, auto-title from first user message if generic, count, timestamp)
            val conv = localWorkspaceDao.getConversationById(effectiveConvId)
            val newCount = localWorkspaceDao.countMessagesInConversation(effectiveConvId)
            val preview = cleanContent.replace(Regex("\\s+"), " ").take(140)
            if (conv != null) {
                val isDefaultTitle = conv.messageCount == 0 && role == "USER" &&
                    (conv.title == "New Conversation" || conv.title == "محادثة جديدة" || conv.title == "Study Chat")
                val nextTitle = if (isDefaultTitle) {
                    cleanContent.replace(Regex("\\s+"), " ").take(60)
                } else {
                    conv.title
                }
                localWorkspaceDao.upsertConversation(
                    conv.copy(
                        title = nextTitle,
                        linkedDocumentName = conv.linkedDocumentName.ifBlank { scopeFileName.trim().take(240) },
                        lastMessagePreview = preview,
                        messageCount = newCount,
                        updatedAtMillis = now
                    )
                )
            }
            // Backward-compatible Firestore mirror for signed-in users (strictly matches existing firestore.rules)
            if (mirrorStudyContent && uid.isNotBlank()) {
                runCatching {
                    cloudRepo.addChatMessage(subjectId, role, cleanContent, citations, scopeFileName)
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun clearConversationMessages(conversationId: String): Result<Unit> {
        if (conversationId.isBlank()) return Result.success(Unit)
        return try {
            localWorkspaceDao.deleteChatMessagesByConversation(conversationId)
            localWorkspaceDao.updateConversationPreview(
                conversationId = conversationId,
                preview = "",
                messageCount = 0,
                updatedAtMillis = System.currentTimeMillis()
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
            localWorkspaceDao.deleteConversationsBySubject(subjectId)
            if (mirrorStudyContent && activeCloudUid() != null) {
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
        val localFlow = localWorkspaceDao.observeActivities().map { list -> list.map { it.toDomain() } }
        return if (uid != null) {
            val safeCloud = cloudRepo.observeActivities(uid).catch { emit(emptyList()) }
            combine(safeCloud, localFlow) { cloudList, localList ->
                if (cloudList.isEmpty()) localList
                else {
                    val map = LinkedHashMap<String, StudyActivity>()
                    cloudList.forEach { map[it.id] = it }
                    localList.forEach { if (!map.containsKey(it.id)) map[it.id] = it }
                    map.values.toList()
                }
            }
        } else {
            localFlow
        }
    }

    suspend fun recordActivity(
        subjectId: String,
        subjectTitle: String,
        activityType: String,
        detail: String
    ): Result<Unit> {
        val cleanDetail = detail.trim().take(300)
        val cleanTitle = subjectTitle.trim().take(120)
        if (isVirtualUnfiledSubject(subjectId) || cleanDetail.isEmpty() || cleanTitle.isEmpty()) {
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
            if (mirrorStudyContent && activeCloudUid() != null) {
                runCatching { cloudRepo.recordActivity(subjectId, subjectTitle, activityType, detail) }
            }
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
                if (mirrorStudyContent && activeCloudUid() != null) {
                    runCatching { cloudRepo.updateFlashcardMastery(cardId, isMastered, nextCount) }
                }
                Result.success(res.intervalDays)
            } else {
                // Card only existed in cloud; still update cloud mastery
                val isMastered = quality == RecallQuality.GOOD || quality == RecallQuality.EASY
                if (activeCloudUid() != null) {
                    cloudRepo.updateFlashcardMastery(cardId, isMastered, 1).getOrThrow()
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

    suspend fun getAnyAnalysisCache(cacheKey: String): AiAnalysisCacheEntity? =
        localWorkspaceDao.getAnyAnalysisCache(cacheKey)

    suspend fun saveAnalysisCache(entry: AiAnalysisCacheEntity) {
        if (!entry.isComplete || entry.resultJson.isBlank()) return
        localWorkspaceDao.upsertAnalysisCache(entry)
        runCatching { localWorkspaceDao.pruneOldAnalysisCache(maxEntries = 80) }
    }

    suspend fun saveResumableAnalysisCache(entry: AiAnalysisCacheEntity) {
        if (entry.resultJson.isBlank()) return
        localWorkspaceDao.upsertAnalysisCache(entry)
        runCatching { localWorkspaceDao.pruneOldAnalysisCache(maxEntries = 100) }
    }

    // --- SEMANTIC CHUNK EMBEDDINGS ---
    suspend fun getChunkEmbeddingsForSubject(
        subjectId: String,
        embeddingModel: String
    ): List<ChunkEmbeddingEntity> =
        localWorkspaceDao.getChunkEmbeddingsForSubject(subjectId, embeddingModel)

    suspend fun getChunkEmbeddingsForDocument(
        documentId: String,
        embeddingModel: String
    ): List<ChunkEmbeddingEntity> =
        localWorkspaceDao.getChunkEmbeddingsForDocument(documentId, embeddingModel)

    suspend fun saveChunkEmbeddings(embeddings: List<ChunkEmbeddingEntity>) {
        if (embeddings.isNotEmpty()) {
            localWorkspaceDao.upsertChunkEmbeddings(embeddings)
        }
    }

    suspend fun deleteChunkEmbeddingsForDocument(documentId: String) {
        if (documentId.isNotBlank()) {
            localWorkspaceDao.deleteChunkEmbeddingsForDocument(documentId)
        }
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
        if (!mirrorStudyContent || activeCloudUid() == null || isVirtualUnfiledSubject(map.subjectId)) return Result.success(Unit)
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

    suspend fun groupTopics(request: com.example.data.local.TopicGrouping) {
        val dao = checkNotNull(docIntelligenceDao)
        val doc = request.roots.first().documentId
        val map = checkNotNull(dao.getKnowledgeMapForDocument(doc))
        val before = dao.getTopicsForMap(map.mapId)
        val after = request.grouped(map, before)
        val updated = map.copy(totalTopics = after.size, updatedAtMillis = System.currentTimeMillis())
        val uid = activeCloudUid()
        if (mirrorStudyContent && uid != null && !isVirtualUnfiledSubject(map.subjectId)) {
            val coverage = checkNotNull(dao.getCoverageForDocument(doc))
            check(coverage.subjectId == map.subjectId)
            cloudRepo.syncKnowledgeMapAndTopics(updated, after, coverage).getOrThrow()
            check(activeCloudUid() == uid)
        }
        dao.applyTopicGrouping(map, before, updated, after)
        lastSyncedMapHashByDocId.remove(doc)
    }

    suspend fun removeTopic(request: com.example.data.local.TopicRemoval): Set<String> {
        val dao = checkNotNull(docIntelligenceDao)
        val lessons = dao.getTopicExplanationsForDocument(request.documentId).filter(request::matches)
        check(request.lesson == null || request.lesson in lessons)
        val promoted = request.topic?.let {
            check(dao.getTopicById(it.topicId) == it)
            request.promoted(dao.getTopicsForMap(it.mapId))
        }.orEmpty()
        val uid = activeCloudUid()
        if (uid != null && !isVirtualUnfiledSubject(request.subjectId)) {
            cloudRepo.removeTopic(uid, request, lessons, promoted)
            check(activeCloudUid() == uid)
        }
        dao.applyTopicRemoval(request, lessons, promoted)
        lastSyncedMapHashByDocId.remove(request.documentId)
        lessons.forEach { lastSyncedExplanationHashById.remove(it.explanationId) }
        return lessons.map { it.explanationId }.toSet()
    }

    suspend fun syncTopicExplanation(explanation: TopicExplanationEntity): Result<Unit> {
        if (!mirrorStudyContent || activeCloudUid() == null || isVirtualUnfiledSubject(explanation.subjectId)) return Result.success(Unit)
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
        if (activeCloudUid() == null || isVirtualUnfiledSubject(subjectId)) return Result.success(Unit)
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

    // --- PHASE 2: SAFE LOCAL OWNERSHIP BINDING & GUEST-TO-CLOUD MIGRATION ---

    /**
     * Safely attaches unassigned guest conversations/messages to [uid] and mirrors any
     * pre-existing local Room subjects into Firestore without deleting or resetting local data.
     */
    suspend fun claimLocalOwnershipAndSyncSubjects(uid: String): Result<Int> {
        if (uid.isBlank() || activeCloudUid(uid) == null) return Result.success(0)
        return try {
            localWorkspaceDao.claimUnassignedConversationsOwner(uid)
            localWorkspaceDao.claimUnassignedMessagesOwner(uid)
            // 1. Check pre-remix legacy database on the same Firebase project and pull any subjects into Room
            val migratedFromLegacy = cloudRepo.migrateFromLegacyDatabaseIfNeeded(uid)
            if (migratedFromLegacy.isNotEmpty()) {
                val existingById = localWorkspaceDao.getAllSubjectsSnapshot().associateBy { it.id }
                val toUpsert = migratedFromLegacy.mapNotNull { s ->
                    if (s.id.isBlank()) return@mapNotNull null
                    val existing = existingById[s.id]
                    val now = System.currentTimeMillis()
                    LocalSubjectEntity(
                        id = s.id,
                        title = s.title,
                        description = s.description,
                        colorIndex = s.colorIndex,
                        iconKey = s.iconKey,
                        fileCount = maxOf(s.fileCount, existing?.fileCount ?: 0),
                        totalPages = maxOf(s.totalPages, existing?.totalPages ?: 0),
                        progressPercent = maxOf(s.progressPercent, existing?.progressPercent ?: 0),
                        lastFileName = s.lastFileName.ifBlank { existing?.lastFileName.orEmpty() },
                        lastPageRead = maxOf(s.lastPageRead, existing?.lastPageRead ?: 0),
                        knowledgeSummary = s.knowledgeSummary.ifBlank { existing?.knowledgeSummary.orEmpty() },
                        createdAtMillis = s.createdAt?.toDate()?.time ?: existing?.createdAtMillis ?: now,
                        updatedAtMillis = s.updatedAt?.toDate()?.time ?: existing?.updatedAtMillis ?: now
                    )
                }
                if (toUpsert.isNotEmpty()) {
                    localWorkspaceDao.upsertSubjects(toUpsert)
                }
            }
            // 2. Push all local Room subjects to the active cloud database
            val localSubjects = localWorkspaceDao.getAllSubjectsForBackup()
                .filterNot { isVirtualUnfiledSubject(it.id) }
            var synced = 0
            localSubjects.forEach { subj ->
                val res = cloudRepo.ensureLocalSubjectInCloud(
                    subjectId = subj.id,
                    title = subj.title,
                    description = subj.description,
                    colorIndex = subj.colorIndex,
                    iconKey = subj.iconKey,
                    fileCount = subj.fileCount,
                    totalPages = subj.totalPages,
                    progressPercent = subj.progressPercent,
                    lastFileName = subj.lastFileName,
                    lastPageRead = subj.lastPageRead,
                    knowledgeSummary = subj.knowledgeSummary
                )
                if (res.isSuccess) synced++
            }
            Result.success(synced + migratedFromLegacy.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

