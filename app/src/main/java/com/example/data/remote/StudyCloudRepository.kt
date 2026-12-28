package com.example.data.remote

import android.content.Context
import android.content.SharedPreferences
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import com.example.data.local.DocumentCoverageEntity
import com.example.data.local.KnowledgeMapEntity
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.LocalFlashcardEntity
import com.example.data.local.TopicExplanationEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONArray

class StudyCloudRepository(
    private val dbOrNull: FirebaseFirestore?,
    private val auth: FirebaseAuth? = runCatching { Firebase.auth }.getOrNull(),
    private val migrationPrefs: SharedPreferences? = null
) {
    private val db: FirebaseFirestore
        get() = dbOrNull
            ?: throw IllegalStateException("Firebase Firestore is unavailable (missing google-services.json).")

    constructor(context: Context) : this(
        dbOrNull = runCatching {
            FirebaseFirestore.getInstance(
                context.applicationContext.getString(R.string.firestore_database_id)
            )
        }.getOrNull(),
        auth = runCatching { Firebase.auth }.getOrNull(),
        migrationPrefs = context.applicationContext.getSharedPreferences(
            "scholarai_cloud_sync_meta",
            Context.MODE_PRIVATE
        )
    )

    private fun requireUserId(): String {
        return auth?.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun userRoot(uid: String) = db.collection("users").document(uid)

    /**
     * One-time migration of subjects from the pre-remix ScholarAI Firestore database on the same
     * Firebase project if the current database has 0 subjects for [userId].
     * Persisted via [migrationPrefs] so new users never incur repeated cross-DB probes.
     */
    suspend fun migrateFromLegacyDatabaseIfNeeded(userId: String): List<StudySubject> {
        if (userId.isBlank()) return emptyList()
        val prefKey = "legacy_db_migrated_$userId"
        if (migrationPrefs?.getBoolean(prefKey, false) == true) {
            return emptyList()
        }
        return try {
            val legacyDbId = "ai-studio-android-scholara-72e91351-28b0-4794-8f1a-5acb70ece910"
            val legacyDb = FirebaseFirestore.getInstance(legacyDbId)
            if (legacyDb === db) {
                migrationPrefs?.edit()?.putBoolean(prefKey, true)?.apply()
                return emptyList()
            }
            val legacySnap = legacyDb.collection("users").document(userId)
                .collection("subjects")
                .get()
                .await()
            val legacySubjects = legacySnap.toObjects(
                StudySubject::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            if (legacySubjects.isNotEmpty()) {
                for (subj in legacySubjects) {
                    if (subj.id.isBlank()) continue
                    ensureLocalSubjectInCloud(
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
                }
            }
            migrationPrefs?.edit()?.putBoolean(prefKey, true)?.apply()
            legacySubjects
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            migrationPrefs?.edit()?.putBoolean(prefKey, true)?.apply()
            emptyList()
        }
    }

    // --- SUBJECTS ---
    fun observeSubjects(userId: String): Flow<List<StudySubject>> = flow {
        val path = "users/$userId/subjects"
        // Proactively refresh the Firebase Auth ID token once when attaching listener
        // in case the app was just switched between Firebase projects.
        runCatching { auth?.currentUser?.getIdToken(false)?.await() }
        var attemptedLegacyMigration = false
        emitAll(
            userRoot(userId).collection("subjects")
                .snapshots()
                .map { snap ->
                    val list = snap.toObjects(
                        StudySubject::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                    if (list.isEmpty() && !attemptedLegacyMigration) {
                        attemptedLegacyMigration = true
                        val migrated = migrateFromLegacyDatabaseIfNeeded(userId)
                        if (migrated.isNotEmpty()) {
                            return@map migrated.sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                        }
                    }
                    list
                }
                .catch { error ->
                    // If PERMISSION_DENIED occurs due to a cached ID token from an older project,
                    // force-refresh the ID token once before propagating or falling back.
                    runCatching { auth?.currentUser?.getIdToken(true)?.await() }
                    logStreamError(error, userId, path)
                    throw error
                }
        )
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
        var docPath = "users/${auth?.currentUser?.uid ?: "unauth"}/subjects"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("subjects").document()
            docPath = ref.path
            val payload = mapOf(
                "userId" to uid,
                "title" to trimmedTitle,
                "description" to trimmedDesc,
                "colorIndex" to colorIndex.coerceIn(0, 7),
                "iconKey" to iconKey.take(40).ifBlank { "science" },
                "fileCount" to 0,
                "totalPages" to 0,
                "progressPercent" to 0,
                "lastFileName" to "",
                "lastPageRead" to 0,
                "knowledgeSummary" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Migrates a local subject to Firestore preserving its exact [subjectId] so all
     * linked Room PDFs, annotations, conversations, and knowledge maps remain attached.
     * Strictly matches `firestore.rules` subject create validation.
     */
    suspend fun ensureLocalSubjectInCloud(
        subjectId: String,
        title: String,
        description: String,
        colorIndex: Int,
        iconKey: String,
        fileCount: Int,
        totalPages: Int,
        progressPercent: Int,
        lastFileName: String,
        lastPageRead: Int,
        knowledgeSummary: String
    ): Result<Unit> {
        val safeId = sanitizeFirestoreId(subjectId, "subj")
        val trimmedTitle = title.trim().take(120).ifBlank { "Untitled Subject" }
        var docPath = "users/${auth?.currentUser?.uid ?: "unauth"}/subjects/$safeId"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("subjects").document(safeId)
            docPath = ref.path
            val existing = ref.get().await()
            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "title" to trimmedTitle,
                    "description" to description.trim().take(500),
                    "colorIndex" to colorIndex.coerceIn(0, 7),
                    "iconKey" to iconKey.take(40).ifBlank { "science" },
                    "fileCount" to fileCount.coerceIn(0, 500),
                    "totalPages" to totalPages.coerceIn(0, 100000),
                    "progressPercent" to progressPercent.coerceIn(0, 100),
                    "lastFileName" to lastFileName.take(240),
                    "lastPageRead" to lastPageRead.coerceIn(0, 100000),
                    "knowledgeSummary" to knowledgeSummary.take(8000),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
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
        var docPath = "users/${auth?.currentUser?.uid ?: "unauth"}/subjects/$subjectId"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("subjects").document(subjectId)
            docPath = ref.path
            ref.update(
                mapOf(
                    "title" to trimmedTitle,
                    "description" to description.trim().take(500),
                    "colorIndex" to colorIndex.coerceIn(0, 7),
                    "iconKey" to iconKey.take(40).ifBlank { "science" },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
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
        if (subjectId.isBlank()) return Result.failure(IllegalArgumentException("Blank subjectId"))
        var docPath = "users/${auth?.currentUser?.uid ?: "unauth"}/subjects/$subjectId"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("subjects").document(subjectId)
            docPath = ref.path
            val updates = buildMap<String, Any> {
                fileCount?.let { put("fileCount", it.coerceIn(0, 500)) }
                totalPages?.let { put("totalPages", it.coerceIn(0, 100000)) }
                progressPercent?.let { put("progressPercent", it.coerceIn(0, 100)) }
                lastFileName?.let { put("lastFileName", it.take(240)) }
                lastPageRead?.let { put("lastPageRead", it.coerceIn(0, 100000)) }
                knowledgeSummary?.let { put("knowledgeSummary", it.take(8000)) }
                put("updatedAt", FieldValue.serverTimestamp())
            }
            ref.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteSubject(subjectId: String): Result<Unit> {
        if (subjectId.isBlank()) return Result.success(Unit)
        var docPath = "users/${auth?.currentUser?.uid ?: "unauth"}/subjects/$subjectId"
        return try {
            val uid = requireUserId()
            val root = userRoot(uid)
            val safeSubjectId = sanitizeFirestoreId(subjectId, "subj")

            // Delete the parent subject document first so a mid-cleanup network drop never leaves a ghost subject.
            val subjectRef = root.collection("subjects").document(subjectId)
            docPath = subjectRef.path
            subjectRef.delete().await()
            if (safeSubjectId != subjectId) {
                runCatching { root.collection("subjects").document(safeSubjectId).delete().await() }
            }

            val rawSubjectCollections = listOf(
                "artifacts",
                "flashcards",
                "quizResults",
                "chatMessages",
                "activities"
            )
            val sanitizedSubjectCollections = listOf(
                "knowledgeMaps",
                "knowledgeTopics",
                "documentCoverage",
                "topicExplanations"
            )

            suspend fun deleteMatchingDocs(collectionName: String, querySubjectId: String) {
                docPath = "users/$uid/$collectionName"
                val snap = root.collection(collectionName)
                    .whereEqualTo("subjectId", querySubjectId)
                    .get()
                    .await()
                val docs = snap.documents
                if (docs.isNotEmpty()) {
                    docs.chunked(400).forEach { chunk ->
                        val batch = db.batch()
                        chunk.forEach { batch.delete(it.reference) }
                        batch.commit().await()
                    }
                }
            }

            for (collectionName in rawSubjectCollections) {
                deleteMatchingDocs(collectionName, subjectId)
                if (safeSubjectId != subjectId) {
                    deleteMatchingDocs(collectionName, safeSubjectId)
                }
            }
            for (collectionName in sanitizedSubjectCollections) {
                deleteMatchingDocs(collectionName, safeSubjectId)
                if (safeSubjectId != subjectId) {
                    deleteMatchingDocs(collectionName, subjectId)
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- ARTIFACTS (Knowledge Base + Study Modes) ---
    fun observeArtifacts(userId: String, subjectId: String): Flow<List<StudyArtifact>> = flow {
        val path = "users/$userId/artifacts"
        emitAll(
            userRoot(userId).collection("artifacts")
                .whereEqualTo("subjectId", subjectId)
                .limit(100)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        StudyArtifact::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamError(error, userId, path)
                    throw error
                }
        )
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
        var docPath = "users/${auth?.currentUser?.uid ?: "unauth"}/artifacts"
        return try {
            val uid = requireUserId()
            val col = userRoot(uid).collection("artifacts")
            if (!existingArtifactId.isNullOrBlank()) {
                val ref = col.document(existingArtifactId)
                docPath = ref.path
                ref.update(
                    mapOf(
                        "title" to title.trim().take(200).ifBlank { mode },
                        "content" to cleanContent,
                        "scopeLabel" to scopeLabel.trim().take(240),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(existingArtifactId)
            } else {
                val ref = col.document()
                docPath = ref.path
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "subjectId" to subjectId,
                        "mode" to mode,
                        "title" to title.trim().take(200).ifBlank { mode },
                        "content" to cleanContent,
                        "scopeLabel" to scopeLabel.trim().take(240),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(ref.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    // --- FLASHCARDS ---
    fun observeFlashcards(userId: String, subjectId: String): Flow<List<StudyFlashcard>> = flow {
        val path = "users/$userId/flashcards"
        emitAll(
            userRoot(userId).collection("flashcards")
                .whereEqualTo("subjectId", subjectId)
                .limit(300)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        StudyFlashcard::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamError(error, userId, path)
                    throw error
                }
        )
    }

    suspend fun addFlashcardsWithIds(
        subjectId: String,
        cards: List<LocalFlashcardEntity>
    ): Result<Unit> {
        var docPath = "users/${auth?.currentUser?.uid ?: "unauth"}/flashcards"
        return try {
            val uid = requireUserId()
            val col = userRoot(uid).collection("flashcards")
            val validCards = cards.mapNotNull { card ->
                val cleanFront = card.front.trim().take(1000)
                val cleanBack = card.back.trim().take(2500)
                if (cleanFront.isEmpty() || cleanBack.isEmpty()) null
                else card.copy(
                    front = cleanFront,
                    back = cleanBack,
                    citation = card.citation.trim().take(240)
                )
            }
            validCards.chunked(400).forEach { chunk ->
                val batch = db.batch()
                for (card in chunk) {
                    val ref = if (card.id.isNotBlank()) {
                        col.document(sanitizeFirestoreId(card.id, "card"))
                    } else {
                        col.document()
                    }
                    docPath = ref.path
                    batch.set(
                        ref,
                        mapOf(
                            "userId" to uid,
                            "subjectId" to subjectId,
                            "front" to card.front,
                            "back" to card.back,
                            "citation" to card.citation,
                            "mastered" to card.mastered,
                            "reviewCount" to card.reviewCount.coerceIn(0, 10000),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addFlashcards(
        subjectId: String,
        cards: List<Triple<String, String, String>> // front, back, citation
    ): Result<Unit> {
        val entities = cards.map { (front, back, citation) ->
            LocalFlashcardEntity(
                id = "",
                subjectId = subjectId,
                front = front,
                back = back,
                citation = citation
            )
        }
        return addFlashcardsWithIds(subjectId, entities)
    }

    suspend fun updateFlashcardMastery(
        cardId: String,
        mastered: Boolean,
        reviewCount: Int
    ): Result<Unit> {
        var docPath = "users/${auth?.currentUser?.uid ?: "unauth"}/flashcards/$cardId"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("flashcards").document(cardId)
            docPath = ref.path
            ref.update(
                mapOf(
                    "mastered" to mastered,
                    "reviewCount" to reviewCount.coerceIn(0, 10000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // --- QUIZ RESULTS ---
    fun observeQuizResults(userId: String, subjectId: String): Flow<List<QuizResult>> = flow {
        val path = "users/$userId/quizResults"
        emitAll(
            userRoot(userId).collection("quizResults")
                .whereEqualTo("subjectId", subjectId)
                .limit(100)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        QuizResult::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamError(error, userId, path)
                    throw error
                }
        )
    }

    suspend fun recordQuizResult(
        subjectId: String,
        quizTitle: String,
        score: Int,
        totalQuestions: Int,
        summaryNote: String,
        quizResultId: String? = null
    ): Result<Unit> {
        val safeTotal = totalQuestions.coerceIn(1, 200)
        val safeScore = score.coerceIn(0, safeTotal)
        val pct = ((safeScore * 100f) / safeTotal).toInt().coerceIn(0, 100)
        var docPath = "users/${auth?.currentUser?.uid ?: "unauth"}/quizResults"
        return try {
            val uid = requireUserId()
            val col = userRoot(uid).collection("quizResults")
            val ref = if (!quizResultId.isNullOrBlank()) {
                col.document(sanitizeFirestoreId(quizResultId, "quiz"))
            } else {
                col.document()
            }
            docPath = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "subjectId" to subjectId,
                    "quizTitle" to quizTitle.trim().take(200).ifBlank { "Quiz" },
                    "score" to safeScore,
                    "totalQuestions" to safeTotal,
                    "percentage" to pct,
                    "summaryNote" to summaryNote.trim().take(1500),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    // --- AI TUTOR CHAT MESSAGES ---
    fun observeChatMessages(userId: String, subjectId: String): Flow<List<TutorChatMessage>> = flow {
        val path = "users/$userId/chatMessages"
        emitAll(
            userRoot(userId).collection("chatMessages")
                .whereEqualTo("subjectId", subjectId)
                .limit(200)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        TutorChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp.now() }
                }
                .catch { error ->
                    logStreamError(error, userId, path)
                    throw error
                }
        )
    }

    suspend fun addChatMessage(
        subjectId: String,
        senderRole: String,
        content: String,
        citations: List<String>,
        scopeFileName: String
    ): Result<Unit> {
        val cleanContent = content.trim().take(39_000)
        if (cleanContent.isEmpty() || subjectId.isBlank()) {
            return Result.failure(IllegalArgumentException("Message content cannot be empty."))
        }
        var docPath = "users/${auth?.currentUser?.uid ?: "unauth"}/chatMessages"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("chatMessages").document()
            docPath = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "subjectId" to subjectId,
                    "senderRole" to if (senderRole == "TUTOR") "TUTOR" else "USER",
                    "content" to cleanContent,
                    "citations" to citations.take(20).map { it.take(1200) },
                    "scopeFileName" to scopeFileName.trim().take(240),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearChatMessages(subjectId: String): Result<Unit> {
        if (subjectId.isBlank()) return Result.success(Unit)
        var path = "users/${auth?.currentUser?.uid ?: "unauth"}/chatMessages"
        return try {
            val uid = requireUserId()
            path = "users/$uid/chatMessages"
            val snap = userRoot(uid).collection("chatMessages")
                .whereEqualTo("subjectId", subjectId)
                .get()
                .await()
            val docs = snap.documents
            if (docs.isNotEmpty()) {
                docs.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- RECENT ACTIVITIES ---
    fun observeActivities(userId: String): Flow<List<StudyActivity>> = flow {
        val path = "users/$userId/activities"
        emitAll(
            userRoot(userId).collection("activities")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        StudyActivity::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                        .take(15)
                }
                .catch { error ->
                    logStreamError(error, userId, path)
                    throw error
                }
        )
    }

    suspend fun recordActivity(
        subjectId: String,
        subjectTitle: String,
        activityType: String,
        detail: String
    ): Result<Unit> {
        val cleanDetail = detail.trim().take(300)
        val cleanTitle = subjectTitle.trim().take(120)
        if (subjectId.isBlank() || cleanDetail.isEmpty() || cleanTitle.isEmpty()) {
            return Result.success(Unit)
        }
        val allowedTypes = setOf(
            "UPLOAD", "ANALYZE", "STUDY_MODE", "QUIZ", "FLASHCARD",
            "TUTOR", "READ", "AUTONOMOUS_SYLLABUS", "EXAM"
        )
        val safeType = if (activityType in allowedTypes) activityType else "STUDY_MODE"
        var docPath = "users/${auth?.currentUser?.uid ?: "unauth"}/activities"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("activities").document()
            docPath = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "subjectId" to subjectId,
                    "subjectTitle" to cleanTitle,
                    "activityType" to safeType,
                    "detail" to cleanDetail,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    // --- FULL DOCUMENT INTELLIGENCE: KNOWLEDGE MAPS, TOPICS, COVERAGE & EXPLANATIONS ---

    private fun sanitizeFirestoreId(raw: String, fallbackPrefix: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
        return cleaned.ifBlank { "${fallbackPrefix}_${System.currentTimeMillis()}" }
    }

    private fun decodeStringList(json: String, maxItems: Int, maxItemLen: Int = 500): List<String> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until minOf(arr.length(), maxItems)) {
                    val v = arr.optString(i).trim().take(maxItemLen)
                    if (v.isNotEmpty()) add(v)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun decodeIntList(json: String, maxItems: Int): List<Int> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until minOf(arr.length(), maxItems)) {
                    val v = arr.optInt(i, -1)
                    if (v >= 0) add(v)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeStringList(items: List<String>): String =
        JSONArray().apply { items.forEach { put(it) } }.toString()

    private fun encodeIntList(items: List<Int>): String =
        JSONArray().apply { items.forEach { put(it) } }.toString()

    suspend fun syncKnowledgeMapAndTopics(
        map: KnowledgeMapEntity,
        topics: List<KnowledgeTopicEntity>,
        coverage: DocumentCoverageEntity
    ): Result<Unit> {
        var docPath = "users/${auth?.currentUser?.uid ?: "unauth"}/knowledgeMaps"
        return try {
            val uid = requireUserId()
            val root = userRoot(uid)
            val safeSubjectId = sanitizeFirestoreId(map.subjectId, "subj")
            val safeDocumentId = sanitizeFirestoreId(map.documentId, "doc")
            val safeMapId = sanitizeFirestoreId(map.mapId, "kmap")
            val safeCoverageId = sanitizeFirestoreId(coverage.coverageId, "cov")

            val allowedStatuses = setOf("PENDING", "IN_PROGRESS", "PARTIAL", "COMPLETED", "FAILED")
            val safeStatus = if (map.status in allowedStatuses) map.status else "PARTIAL"

            // 1. Upsert KnowledgeMap preserving immutable createdAt on update
            val mapRef = root.collection("knowledgeMaps").document(safeMapId)
            docPath = mapRef.path
            val existingMap = mapRef.get().await()
            if (existingMap.exists()) {
                mapRef.update(
                    mapOf(
                        "documentName" to map.documentName.trim().take(260).ifBlank { "Document" },
                        "materialHash" to map.materialHash.take(160),
                        "status" to safeStatus,
                        "totalBatches" to map.totalBatches.coerceIn(0, 5000),
                        "completedBatches" to map.completedBatches.coerceIn(0, 5000),
                        "lastCompletedBatchIndex" to map.lastCompletedBatchIndex.coerceIn(-1, 5000),
                        "lastError" to map.lastError.take(600),
                        "overview" to map.overview.take(6000),
                        "totalTopics" to map.totalTopics.coerceIn(0, 5000),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                mapRef.set(
                    mapOf(
                        "userId" to uid,
                        "subjectId" to safeSubjectId,
                        "documentId" to safeDocumentId,
                        "documentName" to map.documentName.trim().take(260).ifBlank { "Document" },
                        "materialHash" to map.materialHash.take(160),
                        "status" to safeStatus,
                        "totalBatches" to map.totalBatches.coerceIn(0, 5000),
                        "completedBatches" to map.completedBatches.coerceIn(0, 5000),
                        "lastCompletedBatchIndex" to map.lastCompletedBatchIndex.coerceIn(-1, 5000),
                        "lastError" to map.lastError.take(600),
                        "overview" to map.overview.take(6000),
                        "totalTopics" to map.totalTopics.coerceIn(0, 5000),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            // 2. Upsert DocumentCoverage preserving createdAt
            val covRef = root.collection("documentCoverage").document(safeCoverageId)
            docPath = covRef.path
            val existingCov = covRef.get().await()
            val safeReasons = decodeStringList(coverage.incompleteReasonsJson, maxItems = 50, maxItemLen = 300)
            if (existingCov.exists()) {
                covRef.update(
                    mapOf(
                        "documentName" to coverage.documentName.trim().take(260).ifBlank { "Document" },
                        "totalPages" to coverage.totalPages.coerceIn(0, 100000),
                        "extractedPages" to coverage.extractedPages.coerceIn(0, 100000),
                        "ocrPendingPages" to coverage.ocrPendingPages.coerceIn(0, 100000),
                        "ocrCompletedPages" to coverage.ocrCompletedPages.coerceIn(0, 100000),
                        "failedPages" to coverage.failedPages.coerceIn(0, 100000),
                        "totalBlocks" to coverage.totalBlocks.coerceIn(0, 500000),
                        "analyzedBlocks" to coverage.analyzedBlocks.coerceIn(0, 500000),
                        "indexedBlocks" to coverage.indexedBlocks.coerceIn(0, 500000),
                        "unprocessedBlocks" to coverage.unprocessedBlocks.coerceIn(0, 500000),
                        "failedBlocks" to coverage.failedBlocks.coerceIn(0, 500000),
                        "tablesProcessed" to coverage.tablesProcessed.coerceIn(0, 100000),
                        "figuresProcessed" to coverage.figuresProcessed.coerceIn(0, 100000),
                        "equationsProcessed" to coverage.equationsProcessed.coerceIn(0, 100000),
                        "fullyComplete" to coverage.isTrulyComplete,
                        "incompleteReasons" to safeReasons,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                covRef.set(
                    mapOf(
                        "userId" to uid,
                        "subjectId" to safeSubjectId,
                        "documentId" to safeDocumentId,
                        "documentName" to coverage.documentName.trim().take(260).ifBlank { "Document" },
                        "totalPages" to coverage.totalPages.coerceIn(0, 100000),
                        "extractedPages" to coverage.extractedPages.coerceIn(0, 100000),
                        "ocrPendingPages" to coverage.ocrPendingPages.coerceIn(0, 100000),
                        "ocrCompletedPages" to coverage.ocrCompletedPages.coerceIn(0, 100000),
                        "failedPages" to coverage.failedPages.coerceIn(0, 100000),
                        "totalBlocks" to coverage.totalBlocks.coerceIn(0, 500000),
                        "analyzedBlocks" to coverage.analyzedBlocks.coerceIn(0, 500000),
                        "indexedBlocks" to coverage.indexedBlocks.coerceIn(0, 500000),
                        "unprocessedBlocks" to coverage.unprocessedBlocks.coerceIn(0, 500000),
                        "failedBlocks" to coverage.failedBlocks.coerceIn(0, 500000),
                        "tablesProcessed" to coverage.tablesProcessed.coerceIn(0, 100000),
                        "figuresProcessed" to coverage.figuresProcessed.coerceIn(0, 100000),
                        "equationsProcessed" to coverage.equationsProcessed.coerceIn(0, 100000),
                        "fullyComplete" to coverage.isTrulyComplete,
                        "incompleteReasons" to safeReasons,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            // 3. Diff-aware batch-write KnowledgeTopics (chunked <= 400 per Firestore batch limit)
            val topicsCol = root.collection("knowledgeTopics")
            docPath = topicsCol.path
            val existingTopicDocs = topicsCol.whereEqualTo("mapId", safeMapId).get().await().documents
            val existingTopicById = existingTopicDocs.associateBy { it.id }
            val newTopicIds = topics.map { sanitizeFirestoreId(it.topicId, "kt") }.toSet()

            // Remove stale topics that no longer exist in the rebuilt map
            val staleDocs = existingTopicDocs.filter { it.id !in newTopicIds }
            staleDocs.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }

            val allowedNodeTypes = setOf(
                "MAIN_TOPIC", "SUBTOPIC", "CONCEPT", "DEFINITION", "PROCESS",
                "EQUATION", "TABLE", "FIGURE", "CLASSIFICATION", "EXAMPLE", "COMPARISON", "CLINICAL"
            )
            val pendingTopicWrites = topics.mapNotNull { topic ->
                val safeTopicId = sanitizeFirestoreId(topic.topicId, "kt")
                val safeParentId = if (topic.parentTopicId.isBlank()) "" else sanitizeFirestoreId(topic.parentTopicId, "kt")
                val safeNodeType = if (topic.nodeType in allowedNodeTypes) topic.nodeType else "CONCEPT"
                val contentFields = mapOf(
                    "parentTopicId" to safeParentId,
                    "level" to topic.level.coerceIn(0, 2),
                    "orderIndex" to topic.orderIndex.coerceIn(0, 50000),
                    "title" to topic.title.trim().take(220).ifBlank { "Topic" },
                    "normalizedTitle" to topic.normalizedTitle.take(220),
                    "summary" to topic.summary.take(2500),
                    "nodeType" to safeNodeType,
                    "pageNumbers" to decodeIntList(topic.pageNumbersJson, 250),
                    "blockIds" to decodeStringList(topic.blockIdsJson, 250, 140),
                    "definitions" to decodeStringList(topic.definitionsJson, 60, 400),
                    "terminology" to decodeStringList(topic.terminologyJson, 80, 200),
                    "mechanisms" to decodeStringList(topic.mechanismsJson, 60, 400),
                    "equations" to decodeStringList(topic.equationsJson, 60, 300),
                    "tables" to decodeStringList(topic.tablesJson, 40, 300),
                    "figures" to decodeStringList(topic.figuresJson, 40, 300),
                    "examples" to decodeStringList(topic.examplesJson, 40, 300),
                    "comparisons" to decodeStringList(topic.comparisonsJson, 40, 300),
                    "clinicalApps" to decodeStringList(topic.clinicalAppsJson, 40, 300),
                    "relatedTopicIds" to decodeStringList(topic.relatedTopicIdsJson, 40, 128)
                        .map { sanitizeFirestoreId(it, "kt") },
                    "crossReferences" to decodeStringList(topic.crossReferencesJson, 40, 300)
                )
                val existingDoc = existingTopicById[safeTopicId]
                if (existingDoc != null && isTopicDocUnchanged(existingDoc, contentFields)) {
                    null
                } else {
                    Triple(safeTopicId, existingDoc != null, contentFields)
                }
            }

            pendingTopicWrites.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { (safeTopicId, existsInCloud, contentFields) ->
                    val ref = topicsCol.document(safeTopicId)
                    val withUpdated = contentFields + ("updatedAt" to FieldValue.serverTimestamp())
                    if (existsInCloud) {
                        batch.update(ref, withUpdated)
                    } else {
                        batch.set(
                            ref,
                            withUpdated + mapOf(
                                "userId" to uid,
                                "mapId" to safeMapId,
                                "subjectId" to safeSubjectId,
                                "documentId" to safeDocumentId,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
                batch.commit().await()
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    private fun isTopicDocUnchanged(
        doc: DocumentSnapshot,
        expected: Map<String, Any>
    ): Boolean {
        for ((key, value) in expected) {
            val actual = doc.get(key)
            val matches = when (value) {
                is Int -> (actual as? Number)?.toInt() == value
                is List<*> -> {
                    val actualList = actual as? List<*> ?: return false
                    if (actualList.size != value.size) return false
                    value.indices.all { idx ->
                        val a = actualList[idx]
                        val b = value[idx]
                        if (b is Int) (a as? Number)?.toInt() == b else a == b
                    }
                }
                else -> actual == value
            }
            if (!matches) return false
        }
        return true
    }

    suspend fun removeTopic(
        owner: String,
        request: com.example.data.local.TopicRemoval,
        lessons: List<TopicExplanationEntity>,
        promoted: List<KnowledgeTopicEntity>
    ) {
        check(requireUserId() == owner)
        val root = userRoot(owner)
        val topics = root.collection("knowledgeTopics")
        val explanations = root.collection("topicExplanations")
        val subject = sanitizeFirestoreId(request.subjectId, "subj")
        val document = sanitizeFirestoreId(request.documentId, "doc")
        fun topicKey(id: String) = if (id.isBlank()) "" else sanitizeFirestoreId(id, "kt")
        db.runTransaction { tx ->
            // Read and verify the entire affected set before writing anything.
            val records = lessons.map { it to tx.get(explanations.document(sanitizeFirestoreId(it.explanationId, "texp"))) }
            val indexed = request.topic?.let { tx.get(topics.document(topicKey(it.topicId))) }
            val children = promoted.map { it to tx.get(topics.document(topicKey(it.topicId))) }
            fun verify(row: com.google.firebase.firestore.DocumentSnapshot) {
                check(row.getString("userId") == owner && row.getString("subjectId") == subject &&
                    row.getString("documentId") == document)
            }
            for ((lesson, row) in records) {
                if (!row.exists()) continue
                verify(row)
                check(request.matches(lesson) && row.getString("workflowType") == "TOPIC" &&
                    row.getString("topicId") == lesson.topicId.take(128) &&
                    (row.getLong("versionNumber") ?: 1L) == lesson.versionNumber.toLong() &&
                    row.getString("fullMarkdown") == lesson.fullMarkdown.trim().take(159_500).ifBlank { "-" })
                tx.delete(row.reference)
            }
            if (indexed != null && indexed.exists()) {
                verify(indexed)
                val target = requireNotNull(request.topic)
                check(indexed.getString("mapId") == sanitizeFirestoreId(target.mapId, "kmap") &&
                    indexed.getString("title") == target.title.trim().take(220).ifBlank { "Topic" } &&
                    indexed.getString("parentTopicId") == topicKey(target.parentTopicId))
                tx.delete(indexed.reference)
            }
            for ((node, row) in children) {
                if (!row.exists()) continue
                verify(row)
                check(row.getString("mapId") == sanitizeFirestoreId(node.mapId, "kmap") &&
                    row.getString("parentTopicId") in listOf(indexed?.id, topicKey(node.parentTopicId)))
                tx.update(row.reference, mapOf("parentTopicId" to topicKey(node.parentTopicId),
                    "level" to node.level.coerceIn(0, 2), "nodeType" to node.nodeType,
                    "updatedAt" to FieldValue.serverTimestamp()))
            }
            true
        }.await()
    }

    suspend fun syncTopicExplanation(explanation: TopicExplanationEntity): Result<Unit> {
        var docPath = "users/${auth?.currentUser?.uid ?: "unauth"}/topicExplanations"
        return try {
            val uid = requireUserId()
            val safeExpId = sanitizeFirestoreId(explanation.explanationId, "texp")
            val safeSubjectId = sanitizeFirestoreId(explanation.subjectId, "subj")
            val safeDocId = sanitizeFirestoreId(explanation.documentId, "doc")
            val safeWorkflow = when (explanation.workflowType) {
                "PAGE" -> "PAGE"
                "DOCUMENT_SUMMARY" -> "DOCUMENT_SUMMARY"
                else -> "TOPIC"
            }
            val safeSectionsJson = explanation.sectionsJson.trim().let { raw ->
                if (raw.isEmpty() || raw.length > 159_500) "[]" else raw
            }
            val ref = userRoot(uid).collection("topicExplanations").document(safeExpId)
            docPath = ref.path
            val existing = ref.get().await()
            val mutableFields = mapOf(
                "topicId" to explanation.topicId.take(128),
                "topicQuery" to explanation.topicQuery.take(300),
                "pageNumber" to explanation.pageNumber.coerceIn(0, 100000),
                "materialHash" to explanation.materialHash.take(160),
                "languageCode" to explanation.languageCode.take(10).ifBlank { "ar" },
                "title" to explanation.title.trim().take(260).ifBlank { "Explanation" },
                "fullMarkdown" to explanation.fullMarkdown.trim().take(159_500).ifBlank { "-" },
                "sourcePageNumbers" to decodeIntList(explanation.sourcePageNumbersJson, 250),
                "retrievedBlockIds" to decodeStringList(explanation.retrievedBlockIdsJson, 250, 140),
                "coveredBlockIds" to decodeStringList(explanation.coveredBlockIdsJson, 250, 140),
                "uncoveredReasons" to decodeStringList(explanation.uncoveredReasonsJson, 30, 300),
                "coveragePercent" to explanation.coveragePercent.coerceIn(0, 100),
                "modelUsed" to explanation.modelUsed.take(80),
                "versionNumber" to explanation.versionNumber.coerceIn(1, 10000),
                "totalVersions" to explanation.totalVersions.coerceIn(1, 10000),
                "providerUsed" to explanation.providerUsed.trim().take(40).ifBlank { "GEMINI" },
                "regenerationReason" to explanation.regenerationReason.trim().take(300),
                "sectionsJson" to safeSectionsJson,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (existing.exists()) {
                ref.update(mutableFields).await()
            } else {
                ref.set(
                    mutableFields + mapOf(
                        "userId" to uid,
                        "subjectId" to safeSubjectId,
                        "documentId" to safeDocId,
                        "workflowType" to safeWorkflow,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    data class CloudDocumentIntelligenceSnapshot(
        val maps: List<KnowledgeMapEntity>,
        val topics: List<KnowledgeTopicEntity>,
        val coverages: List<DocumentCoverageEntity>,
        val explanations: List<TopicExplanationEntity>
    )

    suspend fun fetchDocumentIntelligenceForSubject(
        subjectId: String
    ): Result<CloudDocumentIntelligenceSnapshot> {
        if (subjectId.isBlank()) {
            return Result.success(
                CloudDocumentIntelligenceSnapshot(emptyList(), emptyList(), emptyList(), emptyList())
            )
        }
        var docPath = "users/${auth?.currentUser?.uid ?: "unauth"}/knowledgeMaps"
        return try {
            val uid = requireUserId()
            val root = userRoot(uid)
            val safeSubjectId = sanitizeFirestoreId(subjectId, "subj")

            docPath = "users/$uid/knowledgeMaps"
            val mapObjs = root.collection("knowledgeMaps")
                .whereEqualTo("subjectId", safeSubjectId)
                .get().await()
                .toObjects(CloudKnowledgeMap::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

            docPath = "users/$uid/knowledgeTopics"
            val topicObjs = root.collection("knowledgeTopics")
                .whereEqualTo("subjectId", safeSubjectId)
                .get().await()
                .toObjects(CloudKnowledgeTopic::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

            docPath = "users/$uid/documentCoverage"
            val covObjs = root.collection("documentCoverage")
                .whereEqualTo("subjectId", safeSubjectId)
                .get().await()
                .toObjects(CloudDocumentCoverage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

            docPath = "users/$uid/topicExplanations"
            val expObjs = root.collection("topicExplanations")
                .whereEqualTo("subjectId", safeSubjectId)
                .get().await()
                .toObjects(CloudTopicExplanation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

            Result.success(
                CloudDocumentIntelligenceSnapshot(
                    maps = mapObjs.map { m ->
                        KnowledgeMapEntity(
                            mapId = m.id,
                            subjectId = m.subjectId,
                            documentId = m.documentId,
                            documentName = m.documentName,
                            materialHash = m.materialHash,
                            status = m.status,
                            totalBatches = m.totalBatches,
                            completedBatches = m.completedBatches,
                            lastCompletedBatchIndex = m.lastCompletedBatchIndex,
                            lastError = m.lastError,
                            overview = m.overview,
                            totalTopics = m.totalTopics,
                            updatedAtMillis = m.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                        )
                    },
                    topics = topicObjs.map { t ->
                        KnowledgeTopicEntity(
                            topicId = t.id,
                            mapId = t.mapId,
                            subjectId = t.subjectId,
                            documentId = t.documentId,
                            parentTopicId = t.parentTopicId,
                            level = t.level,
                            orderIndex = t.orderIndex,
                            title = t.title,
                            normalizedTitle = t.normalizedTitle,
                            summary = t.summary,
                            nodeType = t.nodeType,
                            pageNumbersJson = encodeIntList(t.pageNumbers),
                            blockIdsJson = encodeStringList(t.blockIds),
                            chunkIdsJson = "[]",
                            definitionsJson = encodeStringList(t.definitions),
                            terminologyJson = encodeStringList(t.terminology),
                            mechanismsJson = encodeStringList(t.mechanisms),
                            equationsJson = encodeStringList(t.equations),
                            tablesJson = encodeStringList(t.tables),
                            figuresJson = encodeStringList(t.figures),
                            examplesJson = encodeStringList(t.examples),
                            comparisonsJson = encodeStringList(t.comparisons),
                            clinicalAppsJson = encodeStringList(t.clinicalApps),
                            relatedTopicIdsJson = encodeStringList(t.relatedTopicIds),
                            crossReferencesJson = encodeStringList(t.crossReferences),
                            updatedAtMillis = t.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                        )
                    },
                    coverages = covObjs.map { c ->
                        DocumentCoverageEntity(
                            coverageId = c.id,
                            subjectId = c.subjectId,
                            documentId = c.documentId,
                            documentName = c.documentName,
                            totalPages = c.totalPages,
                            extractedPages = c.extractedPages,
                            ocrPendingPages = c.ocrPendingPages,
                            ocrCompletedPages = c.ocrCompletedPages,
                            failedPages = c.failedPages,
                            totalBlocks = c.totalBlocks,
                            analyzedBlocks = c.analyzedBlocks,
                            indexedBlocks = c.indexedBlocks,
                            unprocessedBlocks = c.unprocessedBlocks,
                            failedBlocks = c.failedBlocks,
                            tablesProcessed = c.tablesProcessed,
                            figuresProcessed = c.figuresProcessed,
                            equationsProcessed = c.equationsProcessed,
                            isTrulyComplete = c.fullyComplete,
                            incompleteReasonsJson = encodeStringList(c.incompleteReasons),
                            updatedAtMillis = c.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                        )
                    },
                    explanations = expObjs.map { e ->
                        val updatedMs = e.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                        val createdMs = e.createdAt?.toDate()?.time ?: updatedMs
                        TopicExplanationEntity(
                            explanationId = e.id,
                            subjectId = e.subjectId,
                            documentId = e.documentId,
                            workflowType = e.workflowType,
                            topicId = e.topicId,
                            topicQuery = e.topicQuery,
                            pageNumber = e.pageNumber,
                            materialHash = e.materialHash,
                            languageCode = e.languageCode,
                            title = e.title,
                            fullMarkdown = e.fullMarkdown,
                            sectionsJson = e.sectionsJson.ifBlank { "[]" },
                            sourcePageNumbersJson = encodeIntList(e.sourcePageNumbers),
                            retrievedBlockIdsJson = encodeStringList(e.retrievedBlockIds),
                            coveredBlockIdsJson = encodeStringList(e.coveredBlockIds),
                            uncoveredReasonsJson = encodeStringList(e.uncoveredReasons),
                            coveragePercent = e.coveragePercent,
                            modelUsed = e.modelUsed,
                            updatedAtMillis = updatedMs,
                            versionNumber = e.versionNumber.coerceAtLeast(1),
                            totalVersions = e.totalVersions.coerceAtLeast(e.versionNumber.coerceAtLeast(1)),
                            providerUsed = e.providerUsed.ifBlank { "GEMINI" },
                            createdAtMillis = createdMs,
                            regenerationReason = e.regenerationReason
                        )
                    }
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, docPath)
            Result.failure(e)
        }
    }

    private fun logStreamError(error: Throwable, expectedUid: String, path: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth?.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
        }
    }
}
