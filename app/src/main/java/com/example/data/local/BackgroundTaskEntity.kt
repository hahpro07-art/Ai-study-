package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object BackgroundTaskType {
    const val KNOWLEDGE_MAP_INDEX = "KNOWLEDGE_MAP_INDEX"
    const val INCREMENTAL_KB_PAGES = "INCREMENTAL_KB_PAGES"
    const val DOCUMENT_OCR = "DOCUMENT_OCR"
    const val STUDY_MODE_GENERATION = "STUDY_MODE_GENERATION"
    const val DEEP_TOPIC_TEACHING = "DEEP_TOPIC_TEACHING"
    const val DEEP_TEACH_ALL_FILE_TOPICS = "DEEP_TEACH_ALL_FILE_TOPICS"
    const val DOCUMENT_SUMMARY_GENERATION = "DOCUMENT_SUMMARY_GENERATION"
    const val COMPLETE_PAGE_EXPLANATION = "COMPLETE_PAGE_EXPLANATION"
    const val PDF_INGESTION = "PDF_INGESTION"
    const val EXAM_BATCH_GENERATION = "EXAM_BATCH_GENERATION"
}

object BackgroundTaskStatus {
    const val QUEUED = "QUEUED"
    const val RUNNING = "RUNNING"
    const val WAITING = "WAITING"
    const val RETRYING = "RETRYING"
    const val COMPLETED = "COMPLETED"
    const val COMPLETED_WITH_WARNINGS = "COMPLETED_WITH_WARNINGS"
    const val FAILED = "FAILED"
    const val CANCELLED = "CANCELLED"

    val ACTIVE_STATUSES: Set<String> = setOf(QUEUED, RUNNING, WAITING, RETRYING)
    val TERMINAL_STATUSES: Set<String> = setOf(COMPLETED, COMPLETED_WITH_WARNINGS, FAILED, CANCELLED)

    fun isActive(status: String): Boolean = status in ACTIVE_STATUSES
    fun isTerminal(status: String): Boolean = status in TERMINAL_STATUSES
}

/**
 * Persistent Room record for every long-running ScholarAI background operation.
 * Decoupled from Activity / ViewModel / Composable lifecycle so leaving the app,
 * locking the screen, or process death never loses task state, progress, or checkpoints.
 *
 * Security rule: NEVER store API keys, OAuth tokens, or sensitive credentials in [payloadJson].
 */
@Entity(
    tableName = "background_tasks",
    indices = [
        Index(value = ["ownerUserId", "updatedAtMillis"]),
        Index(value = ["uniqueWorkKey"]),
        Index(value = ["status"]),
        Index(value = ["subjectId"]),
        Index(value = ["documentId"])
    ]
)
data class BackgroundTaskEntity(
    @PrimaryKey val taskId: String,
    val uniqueWorkKey: String,
    val taskType: String,
    val ownerUserId: String = "local_guest",
    val subjectId: String = "",
    val documentId: String = "",
    val documentName: String = "",
    val titleAr: String = "",
    val titleEn: String = "",
    val pageRangeCsv: String = "",
    val payloadJson: String = "{}",
    val status: String = BackgroundTaskStatus.QUEUED,
    val currentStage: String = "",
    val progressFraction: Float = 0f,
    val completedItems: Int = 0,
    val totalItems: Int = 0,
    val startedAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val errorMessage: String = "",
    val retryCount: Int = 0,
    val maxRetries: Int = 3,
    val canCancel: Boolean = true,
    val canRetry: Boolean = false,
    val canResume: Boolean = false,
    val resultReferenceId: String = "",
    val partialOutputPreview: String = "",
    val isDismissedFromBanner: Boolean = false
) {
    val isActive: Boolean
        get() = BackgroundTaskStatus.isActive(status)

    val isTerminal: Boolean
        get() = BackgroundTaskStatus.isTerminal(status)

    val primaryPageNumber: Int?
        get() = pageRangeCsv
            .split(",", "-", " ")
            .firstNotNullOfOrNull { it.trim().toIntOrNull() }
}
