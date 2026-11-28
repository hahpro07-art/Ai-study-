package com.example.data.remote

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class StudyCloudRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun userRoot(uid: String) = db.collection("users").document(uid)

    // --- SUBJECTS ---
    fun observeSubjects(userId: String): Flow<List<StudySubject>> = flow {
        val path = "users/$userId/subjects"
        emitAll(
            userRoot(userId).collection("subjects")
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        StudySubject::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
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
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/subjects"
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
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/subjects/$subjectId"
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
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/subjects/$subjectId"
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
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/subjects/$subjectId"
        return try {
            val uid = requireUserId()
            val root = userRoot(uid)
            val childCollections = listOf("artifacts", "flashcards", "quizResults", "chatMessages", "activities")
            for (collectionName in childCollections) {
                docPath = "users/$uid/$collectionName"
                val snap = root.collection(collectionName)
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
            }
            val ref = root.collection("subjects").document(subjectId)
            docPath = ref.path
            ref.delete().await()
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
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/artifacts"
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

    suspend fun addFlashcards(
        subjectId: String,
        cards: List<Triple<String, String, String>> // front, back, citation
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/flashcards"
        return try {
            val uid = requireUserId()
            val col = userRoot(uid).collection("flashcards")
            val batch = db.batch()
            for ((front, back, citation) in cards) {
                val cleanFront = front.trim().take(1000)
                val cleanBack = back.trim().take(2500)
                if (cleanFront.isEmpty() || cleanBack.isEmpty()) continue
                val ref = col.document()
                docPath = ref.path
                batch.set(
                    ref,
                    mapOf(
                        "userId" to uid,
                        "subjectId" to subjectId,
                        "front" to cleanFront,
                        "back" to cleanBack,
                        "citation" to citation.trim().take(240),
                        "mastered" to false,
                        "reviewCount" to 0,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateFlashcardMastery(
        cardId: String,
        mastered: Boolean,
        reviewCount: Int
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/flashcards/$cardId"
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
        summaryNote: String
    ): Result<Unit> {
        val safeTotal = totalQuestions.coerceIn(1, 200)
        val safeScore = score.coerceIn(0, safeTotal)
        val pct = ((safeScore * 100f) / safeTotal).toInt().coerceIn(0, 100)
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/quizResults"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("quizResults").document()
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
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/chatMessages"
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
        var path = "users/${auth.currentUser?.uid ?: "unauth"}/chatMessages"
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
        var docPath = "users/${auth.currentUser?.uid ?: "unauth"}/activities"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("activities").document()
            docPath = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "subjectId" to subjectId,
                    "subjectTitle" to cleanTitle,
                    "activityType" to activityType,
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

    private fun logStreamError(error: Throwable, expectedUid: String, path: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
        }
    }
}
