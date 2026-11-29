package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.remote.QuizResult
import com.example.data.remote.StudyActivity
import com.example.data.remote.StudyArtifact
import com.example.data.remote.StudyFlashcard
import com.example.data.remote.StudySubject
import com.example.data.remote.TutorChatMessage
import com.google.firebase.Timestamp
import org.json.JSONArray

@Entity(tableName = "local_subjects")
data class LocalSubjectEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String = "",
    val colorIndex: Int = 0,
    val iconKey: String = "science",
    val fileCount: Int = 0,
    val totalPages: Int = 0,
    val progressPercent: Int = 0,
    val lastFileName: String = "",
    val lastPageRead: Int = 0,
    val knowledgeSummary: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "local_artifacts",
    indices = [Index(value = ["subjectId", "mode"])]
)
data class LocalArtifactEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val mode: String,
    val title: String,
    val content: String,
    val scopeLabel: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "local_flashcards",
    indices = [Index(value = ["subjectId"])]
)
data class LocalFlashcardEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val front: String,
    val back: String,
    val citation: String = "",
    val mastered: Boolean = false,
    val reviewCount: Int = 0,
    val easeFactor: Float = 2.5f,
    val intervalDays: Int = 0,
    val repetitions: Int = 0,
    val nextReviewAtMillis: Long = 0L,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "local_quiz_results",
    indices = [Index(value = ["subjectId"])]
)
data class LocalQuizResultEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val quizTitle: String,
    val score: Int,
    val totalQuestions: Int,
    val percentage: Int,
    val summaryNote: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "local_conversations",
    indices = [
        Index(value = ["subjectId", "isPinned", "updatedAtMillis"]),
        Index(value = ["updatedAtMillis"])
    ]
)
data class LocalConversationEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val userId: String = "",
    val title: String,
    val linkedDocumentId: String = "",
    val linkedDocumentName: String = "",
    val lastMessagePreview: String = "",
    val messageCount: Int = 0,
    val isPinned: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "local_chat_messages",
    indices = [
        Index(value = ["subjectId", "createdAtMillis"]),
        Index(value = ["conversationId", "createdAtMillis"])
    ]
)
data class LocalChatMessageEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val senderRole: String,
    val content: String,
    val citationsJson: String = "[]",
    val scopeFileName: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val conversationId: String = "",
    val userId: String = "",
    val attachmentsJson: String = "[]",
    val modelUsed: String = "",
    val requestedModelId: String = ""
)

@Entity(
    tableName = "chunk_embeddings",
    indices = [
        Index(value = ["documentId", "embeddingModel"]),
        Index(value = ["subjectId", "embeddingModel"])
    ]
)
data class ChunkEmbeddingEntity(
    @PrimaryKey val chunkKey: String,
    val chunkId: String,
    val documentId: String,
    val subjectId: String,
    val contentHash: String,
    val embeddingModel: String,
    val dimensions: Int,
    val vectorJson: String,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "local_activities",
    indices = [Index(value = ["createdAtMillis"])]
)
data class LocalActivityEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val subjectTitle: String,
    val activityType: String,
    val detail: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "homework_solutions",
    indices = [Index(value = ["createdAtMillis"])]
)
data class HomeworkSolutionEntity(
    @PrimaryKey val id: String,
    val subjectTag: String = "GENERAL",
    val problemText: String,
    val imagePath: String = "",
    val solutionJson: String,
    val followUpsJson: String = "[]",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "topic_mastery",
    indices = [Index(value = ["subjectId", "topicKey"], unique = true)]
)
data class TopicMasteryEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val topicKey: String,
    val topicLabel: String,
    val correctCount: Int = 0,
    val totalCount: Int = 0,
    val lastTestedAtMillis: Long = System.currentTimeMillis()
) {
    val accuracyPercent: Int
        get() = if (totalCount <= 0) 0 else ((correctCount * 100) / totalCount).coerceIn(0, 100)
}

@Entity(
    tableName = "course_topics",
    indices = [Index(value = ["subjectId", "orderIndex"])]
)
data class CourseTopicEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val orderIndex: Int,
    val chapterTitle: String = "",
    val unitTitle: String = "",
    val topicTitle: String,
    val subConceptsJson: String = "[]",
    val objectivesJson: String = "[]",
    val prerequisitesJson: String = "[]",
    val sourceFileName: String = "",
    val startPage: Int = 1,
    val endPage: Int = 1,
    val coverageStatus: String = "NOT_STARTED",
    val objectivesCoveredCount: Int = 0,
    val objectivesTotalCount: Int = 1,
    val understandingScore: Int = 0,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "material_extraction_reports")
data class MaterialExtractionReportEntity(
    @PrimaryKey val subjectId: String,
    val totalFiles: Int = 0,
    val totalPages: Int = 0,
    val extractedTextPages: Int = 0,
    val ocrCompletedPages: Int = 0,
    val unextractablePagesJson: String = "[]",
    val coveragePercent: Int = 0,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "autonomous_tutor_sessions")
data class AutonomousTutorSessionEntity(
    @PrimaryKey val subjectId: String,
    val activeTopicId: String = "",
    val preferredStyleKey: String = "SIMPLE_FROM_ZERO",
    val turnCount: Int = 0,
    val boardElementsJson: String = "[]",
    val segmentsHistoryJson: String = "[]",
    val interruptStackJson: String = "[]",
    val lastSegmentIndex: Int = 0,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "ai_analysis_cache",
    indices = [Index(value = ["subjectId", "operationType"])]
)
data class AiAnalysisCacheEntity(
    @PrimaryKey val cacheKey: String,
    val subjectId: String,
    val operationType: String,
    val scopeFileId: String = "",
    val materialHash: String,
    val focusKey: String = "",
    val languageCode: String = "ar",
    val title: String = "",
    val resultJson: String,
    val modelUsed: String = "",
    val isComplete: Boolean = true,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "subject_memory")
data class SubjectMemoryEntity(
    @PrimaryKey val subjectId: String,
    val materialHash: String = "",
    val extractedDigest: String = "",
    val summaryDigest: String = "",
    val keyConceptsJson: String = "[]",
    val terminologyGlossaryJson: String = "[]",
    val explanationsDigest: String = "",
    val quizzesDigest: String = "",
    val weakTopicsJson: String = "[]",
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "ai_usage_logs",
    indices = [
        Index(value = ["createdAtMillis"]),
        Index(value = ["documentId"]),
        Index(value = ["stage"])
    ]
)
data class AiUsageLogEntity(
    @PrimaryKey val id: String,
    val operationName: String,
    val subjectId: String = "",
    val modelId: String = "",
    val apiRequestCount: Int = 1,
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val totalTokens: Int = 0,
    val hasActualUsageMetadata: Boolean = true,
    val durationMs: Long = 0L,
    val usedCache: Boolean = false,
    val reusedPreviousResult: Boolean = false,
    val retried: Boolean = false,
    val retryReason: String = "",
    val status: String = "SUCCESS",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val requestId: String = "",
    val parentOperationId: String = "",
    val documentId: String = "",
    val documentFingerprint: String = "",
    val stage: String = "",
    val pageNumbersCsv: String = "",
    val batchIndex: Int = -1,
    val waveIndex: Int = -1,
    val thinkingConfigLabel: String = "DEFAULT",
    val transport: String = "",
    val retryAttempt: Int = 0,
    val estimatedInputTokens: Int = 0,
    val thoughtsTokens: Int = 0,
    val cachedContentTokens: Int = 0,
    val finishReason: String = "",
    val payloadHash: String = "",
    val errorMessage: String = ""
)

@Entity(
    tableName = "document_ai_memory",
    indices = [Index(value = ["subjectId"])]
)
data class DocumentAiMemoryEntity(
    @PrimaryKey val pdfFileId: String,
    val subjectId: String,
    val documentInstructions: String = "",
    val instructionsEnabled: Boolean = true,
    val customNotesJson: String = "[]",
    val notesEnabled: Boolean = true,
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    fun toDomain(): com.example.domain.ai.DocumentAiMemory = com.example.domain.ai.DocumentAiMemory(
        pdfFileId = pdfFileId,
        subjectId = subjectId,
        documentInstructions = documentInstructions,
        customNotes = com.example.domain.ai.CustomMemoryNote.decodeList(customNotesJson),
        isEnabled = instructionsEnabled,
        updatedAtMillis = updatedAtMillis
    )

    companion object {
        fun fromDomain(memory: com.example.domain.ai.DocumentAiMemory): DocumentAiMemoryEntity =
            DocumentAiMemoryEntity(
                pdfFileId = memory.pdfFileId,
                subjectId = memory.subjectId,
                documentInstructions = memory.documentInstructions.trim().take(4000),
                instructionsEnabled = memory.isEnabled,
                customNotesJson = com.example.domain.ai.CustomMemoryNote.encodeList(memory.customNotes),
                notesEnabled = memory.isEnabled,
                updatedAtMillis = System.currentTimeMillis()
            )
    }
}

private const val LOCAL_GUEST_UID = "local_guest"

private fun Long.toFirebaseTimestamp(): Timestamp =
    Timestamp(this / 1000L, ((this % 1000L) * 1_000_000L).toInt().coerceAtLeast(0))

fun LocalSubjectEntity.toDomain(): StudySubject = StudySubject(
    id = id,
    userId = LOCAL_GUEST_UID,
    title = title,
    description = description,
    colorIndex = colorIndex,
    iconKey = iconKey,
    fileCount = fileCount,
    totalPages = totalPages,
    progressPercent = progressPercent,
    lastFileName = lastFileName,
    lastPageRead = lastPageRead,
    knowledgeSummary = knowledgeSummary,
    createdAt = createdAtMillis.toFirebaseTimestamp(),
    updatedAt = updatedAtMillis.toFirebaseTimestamp()
)

fun LocalArtifactEntity.toDomain(): StudyArtifact = StudyArtifact(
    id = id,
    userId = LOCAL_GUEST_UID,
    subjectId = subjectId,
    mode = mode,
    title = title,
    content = content,
    scopeLabel = scopeLabel,
    createdAt = createdAtMillis.toFirebaseTimestamp(),
    updatedAt = updatedAtMillis.toFirebaseTimestamp()
)

fun LocalFlashcardEntity.toDomain(): StudyFlashcard = StudyFlashcard(
    id = id,
    userId = LOCAL_GUEST_UID,
    subjectId = subjectId,
    front = front,
    back = back,
    citation = citation,
    mastered = mastered,
    reviewCount = reviewCount,
    createdAt = createdAtMillis.toFirebaseTimestamp(),
    updatedAt = updatedAtMillis.toFirebaseTimestamp()
)

fun LocalQuizResultEntity.toDomain(): QuizResult = QuizResult(
    id = id,
    userId = LOCAL_GUEST_UID,
    subjectId = subjectId,
    quizTitle = quizTitle,
    score = score,
    totalQuestions = totalQuestions,
    percentage = percentage,
    summaryNote = summaryNote,
    createdAt = createdAtMillis.toFirebaseTimestamp()
)

data class TutorConversation(
    val id: String,
    val subjectId: String,
    val userId: String = LOCAL_GUEST_UID,
    val title: String,
    val linkedDocumentId: String = "",
    val linkedDocumentName: String = "",
    val lastMessagePreview: String = "",
    val messageCount: Int = 0,
    val isPinned: Boolean = false,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
)

fun LocalConversationEntity.toDomain(): TutorConversation = TutorConversation(
    id = id,
    subjectId = subjectId,
    userId = userId.ifBlank { LOCAL_GUEST_UID },
    title = title,
    linkedDocumentId = linkedDocumentId,
    linkedDocumentName = linkedDocumentName,
    lastMessagePreview = lastMessagePreview,
    messageCount = messageCount,
    isPinned = isPinned,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

fun LocalChatMessageEntity.toDomain(): TutorChatMessage {
    val citationsList = decodeStringListJson(citationsJson)
    val attachmentsList = decodeStringListJson(attachmentsJson)
    return TutorChatMessage(
        id = id,
        userId = userId.ifBlank { LOCAL_GUEST_UID },
        subjectId = subjectId,
        senderRole = senderRole,
        content = content,
        citations = citationsList,
        scopeFileName = scopeFileName,
        createdAt = createdAtMillis.toFirebaseTimestamp(),
        conversationId = conversationId,
        modelUsed = modelUsed,
        requestedModelId = requestedModelId,
        attachments = attachmentsList
    )
}

fun LocalActivityEntity.toDomain(): StudyActivity = StudyActivity(
    id = id,
    userId = LOCAL_GUEST_UID,
    subjectId = subjectId,
    subjectTitle = subjectTitle,
    activityType = activityType,
    detail = detail,
    createdAt = createdAtMillis.toFirebaseTimestamp()
)

fun encodeCitationsToJson(citations: List<String>): String {
    val arr = JSONArray()
    citations.take(25).forEach { arr.put(it.take(1200)) }
    return arr.toString()
}

fun decodeStringListJson(rawJson: String): List<String> {
    if (rawJson.isBlank() || rawJson == "[]") return emptyList()
    val parsedViaOrgJson = runCatching {
        val arr = JSONArray(rawJson)
        buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optString(i).trim()
                if (item.isNotEmpty()) add(item)
            }
        }
    }.getOrNull()
    if (parsedViaOrgJson != null) return parsedViaOrgJson

    val trimmed = rawJson.trim()
    if (!trimmed.startsWith("[") || !trimmed.endsWith("]")) return emptyList()
    return Regex("\"((?:\\\\.|[^\"\\\\])*)\"")
        .findAll(trimmed)
        .map { m -> m.groupValues[1].replace("\\\"", "\"").replace("\\\\", "\\").trim() }
        .filter { it.isNotEmpty() }
        .toList()
}
