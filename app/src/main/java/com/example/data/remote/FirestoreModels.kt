package com.example.data.remote

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class StudyMode(val key: String) {
    EXPLAIN("EXPLAIN"),
    WHITEBOARD("WHITEBOARD"),
    EXPLAIN_3D("EXPLAIN_3D"),
    SUMMARY("SUMMARY"),
    SIMPLIFIED("SIMPLIFIED"),
    DETAILED("DETAILED"),
    QA("QA"),
    QUIZ("QUIZ"),
    FLASHCARDS("FLASHCARDS"),
    COMPARISON("COMPARISON"),
    EXAM_REVIEW("EXAM_REVIEW");

    companion object {
        fun fromKey(raw: String?): StudyMode =
            entries.firstOrNull { it.key == raw } ?: EXPLAIN
    }
}

@Keep
@IgnoreExtraProperties
data class StudySubject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val description: String = "",
    val colorIndex: Int = 0,
    val iconKey: String = "science",
    val fileCount: Int = 0,
    val totalPages: Int = 0,
    val progressPercent: Int = 0,
    val lastFileName: String = "",
    val lastPageRead: Int = 0,
    val knowledgeSummary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StudyArtifact(
    @DocumentId val id: String = "",
    val userId: String = "",
    val subjectId: String = "",
    val mode: String = "SUMMARY",
    val title: String = "",
    val content: String = "",
    val scopeLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StudyFlashcard(
    @DocumentId val id: String = "",
    val userId: String = "",
    val subjectId: String = "",
    val front: String = "",
    val back: String = "",
    val citation: String = "",
    val mastered: Boolean = false,
    val reviewCount: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class QuizResult(
    @DocumentId val id: String = "",
    val userId: String = "",
    val subjectId: String = "",
    val quizTitle: String = "",
    val score: Int = 0,
    val totalQuestions: Int = 1,
    val percentage: Int = 0,
    val summaryNote: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TutorChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val subjectId: String = "",
    val senderRole: String = "USER",
    val content: String = "",
    val citations: List<String> = emptyList(),
    val scopeFileName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    val conversationId: String = "",
    val modelUsed: String = "",
    val requestedModelId: String = "",
    val attachments: List<String> = emptyList()
)

@Keep
@IgnoreExtraProperties
data class StudyActivity(
    @DocumentId val id: String = "",
    val userId: String = "",
    val subjectId: String = "",
    val subjectTitle: String = "",
    val activityType: String = "READ",
    val detail: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudKnowledgeMap(
    @DocumentId val id: String = "",
    val userId: String = "",
    val subjectId: String = "",
    val documentId: String = "",
    val documentName: String = "",
    val materialHash: String = "",
    val status: String = "PENDING",
    val totalBatches: Int = 0,
    val completedBatches: Int = 0,
    val lastCompletedBatchIndex: Int = -1,
    val lastError: String = "",
    val overview: String = "",
    val totalTopics: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudKnowledgeTopic(
    @DocumentId val id: String = "",
    val userId: String = "",
    val mapId: String = "",
    val subjectId: String = "",
    val documentId: String = "",
    val parentTopicId: String = "",
    val level: Int = 0,
    val orderIndex: Int = 0,
    val title: String = "",
    val normalizedTitle: String = "",
    val summary: String = "",
    val nodeType: String = "MAIN_TOPIC",
    val pageNumbers: List<Int> = emptyList(),
    val blockIds: List<String> = emptyList(),
    val definitions: List<String> = emptyList(),
    val terminology: List<String> = emptyList(),
    val mechanisms: List<String> = emptyList(),
    val equations: List<String> = emptyList(),
    val tables: List<String> = emptyList(),
    val figures: List<String> = emptyList(),
    val examples: List<String> = emptyList(),
    val comparisons: List<String> = emptyList(),
    val clinicalApps: List<String> = emptyList(),
    val relatedTopicIds: List<String> = emptyList(),
    val crossReferences: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudDocumentCoverage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val subjectId: String = "",
    val documentId: String = "",
    val documentName: String = "",
    val totalPages: Int = 0,
    val extractedPages: Int = 0,
    val ocrPendingPages: Int = 0,
    val ocrCompletedPages: Int = 0,
    val failedPages: Int = 0,
    val totalBlocks: Int = 0,
    val analyzedBlocks: Int = 0,
    val indexedBlocks: Int = 0,
    val unprocessedBlocks: Int = 0,
    val failedBlocks: Int = 0,
    val tablesProcessed: Int = 0,
    val figuresProcessed: Int = 0,
    val equationsProcessed: Int = 0,
    val fullyComplete: Boolean = false,
    val incompleteReasons: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudTopicExplanation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val subjectId: String = "",
    val documentId: String = "",
    val workflowType: String = "TOPIC",
    val topicId: String = "",
    val topicQuery: String = "",
    val pageNumber: Int = 0,
    val materialHash: String = "",
    val languageCode: String = "ar",
    val title: String = "",
    val fullMarkdown: String = "",
    val sourcePageNumbers: List<Int> = emptyList(),
    val retrievedBlockIds: List<String> = emptyList(),
    val coveredBlockIds: List<String> = emptyList(),
    val uncoveredReasons: List<String> = emptyList(),
    val coveragePercent: Int = 0,
    val modelUsed: String = "",
    val versionNumber: Int = 1,
    val totalVersions: Int = 1,
    val providerUsed: String = "GEMINI",
    val regenerationReason: String = "",
    val sectionsJson: String = "[]",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

