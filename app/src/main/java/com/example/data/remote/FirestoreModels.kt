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
    @ServerTimestamp val createdAt: Timestamp? = null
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
