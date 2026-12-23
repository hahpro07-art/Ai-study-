package com.example.domain.ecosystem

import android.content.Context
import android.content.Intent
import com.example.MainActivity

/**
 * Unified deep-link contract for Android ecosystem entry points:
 * home screen widgets, smart notifications, static/dynamic shortcuts,
 * Quick Settings tiles, and AI Professor media playback controls.
 */
object StudyDeepLinkContract {
    const val ACTION_OPEN_DOCUMENT = "com.example.action.OPEN_DOCUMENT"
    const val ACTION_OPEN_FLASHCARDS = "com.example.action.OPEN_FLASHCARDS"
    const val ACTION_OPEN_SOLVER = "com.example.action.OPEN_SOLVER"
    const val ACTION_OPEN_MATERIALS = "com.example.action.OPEN_MATERIALS"
    const val ACTION_OPEN_STUDY_TOOLS = "com.example.action.OPEN_STUDY_TOOLS"
    const val ACTION_OPEN_AI_PROFESSOR = "com.example.action.OPEN_AI_PROFESSOR"
    const val ACTION_OPEN_EXAM = "com.example.action.OPEN_EXAM"
    const val ACTION_OPEN_SUBJECT = "com.example.action.OPEN_SUBJECT"
    const val ACTION_OPEN_RECENT_SESSION = "com.example.action.OPEN_RECENT_SESSION"
    const val ACTION_OPEN_SETTINGS = "com.example.action.OPEN_SETTINGS"

    const val EXTRA_TARGET = "ecosystem_target"
    const val EXTRA_SUBJECT_ID = "ecosystem_subject_id"
    const val EXTRA_DOCUMENT_ID = "ecosystem_document_id"
    const val EXTRA_PAGE_NUMBER = "ecosystem_page_number"
    const val EXTRA_SCROLL_FRACTION = "ecosystem_scroll_fraction"
    const val EXTRA_EXAM_ID = "ecosystem_exam_id"
    const val EXTRA_SETTINGS_CATEGORY = "ecosystem_settings_category"
    const val EXTRA_START_IMMEDIATELY = "ecosystem_start_immediately"
    const val EXTRA_ORIGIN = "ecosystem_origin"

    const val TARGET_DOCUMENT = "document"
    const val TARGET_FLASHCARDS = "flashcards"
    const val TARGET_SOLVER = "solver"
    const val TARGET_MATERIALS = "materials"
    const val TARGET_STUDY_TOOLS = "study_tools"
    const val TARGET_AI_PROFESSOR = "ai_professor"
    const val TARGET_EXAM = "exam"
    const val TARGET_SUBJECT = "subject"
    const val TARGET_RECENT_SESSION = "recent_session"
    const val TARGET_SETTINGS = "settings"

    data class DeepLinkDestination(
        val target: String,
        val subjectId: String = "",
        val documentId: String = "",
        val pageNumber: Int? = null,
        val scrollFraction: Float? = null,
        val examId: String = "",
        val settingsCategory: String = "",
        val startImmediately: Boolean = false,
        val origin: String = ""
    )

    fun createMainActivityIntent(
        context: Context,
        destination: DeepLinkDestination
    ): Intent {
        val action = when (destination.target) {
            TARGET_DOCUMENT -> ACTION_OPEN_DOCUMENT
            TARGET_FLASHCARDS -> ACTION_OPEN_FLASHCARDS
            TARGET_SOLVER -> ACTION_OPEN_SOLVER
            TARGET_MATERIALS -> ACTION_OPEN_MATERIALS
            TARGET_STUDY_TOOLS -> ACTION_OPEN_STUDY_TOOLS
            TARGET_AI_PROFESSOR -> ACTION_OPEN_AI_PROFESSOR
            TARGET_EXAM -> ACTION_OPEN_EXAM
            TARGET_SUBJECT -> ACTION_OPEN_SUBJECT
            TARGET_RECENT_SESSION -> ACTION_OPEN_RECENT_SESSION
            TARGET_SETTINGS -> ACTION_OPEN_SETTINGS
            else -> ACTION_OPEN_MATERIALS
        }
        return Intent(context, MainActivity::class.java).apply {
            this.action = action
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_TARGET, destination.target)
            if (destination.subjectId.isNotBlank()) putExtra(EXTRA_SUBJECT_ID, destination.subjectId)
            if (destination.documentId.isNotBlank()) putExtra(EXTRA_DOCUMENT_ID, destination.documentId)
            destination.pageNumber?.takeIf { it > 0 }?.let { putExtra(EXTRA_PAGE_NUMBER, it) }
            destination.scrollFraction?.takeIf { it in 0f..1f }?.let { putExtra(EXTRA_SCROLL_FRACTION, it) }
            if (destination.examId.isNotBlank()) putExtra(EXTRA_EXAM_ID, destination.examId)
            if (destination.settingsCategory.isNotBlank()) putExtra(EXTRA_SETTINGS_CATEGORY, destination.settingsCategory)
            if (destination.startImmediately) putExtra(EXTRA_START_IMMEDIATELY, true)
            if (destination.origin.isNotBlank()) putExtra(EXTRA_ORIGIN, destination.origin)
        }
    }

    fun parse(intent: Intent?): DeepLinkDestination? {
        if (intent == null) return null
        val action = intent.action.orEmpty()
        val explicitTarget = intent.getStringExtra(EXTRA_TARGET).orEmpty()
        val target = explicitTarget.ifBlank {
            when (action) {
                ACTION_OPEN_DOCUMENT -> TARGET_DOCUMENT
                ACTION_OPEN_FLASHCARDS -> TARGET_FLASHCARDS
                ACTION_OPEN_SOLVER -> TARGET_SOLVER
                ACTION_OPEN_MATERIALS -> TARGET_MATERIALS
                ACTION_OPEN_STUDY_TOOLS -> TARGET_STUDY_TOOLS
                ACTION_OPEN_AI_PROFESSOR -> TARGET_AI_PROFESSOR
                ACTION_OPEN_EXAM -> TARGET_EXAM
                ACTION_OPEN_SUBJECT -> TARGET_SUBJECT
                ACTION_OPEN_RECENT_SESSION -> TARGET_RECENT_SESSION
                ACTION_OPEN_SETTINGS -> TARGET_SETTINGS
                else -> ""
            }
        }
        if (target.isBlank()) return null
        return DeepLinkDestination(
            target = target,
            subjectId = intent.getStringExtra(EXTRA_SUBJECT_ID).orEmpty(),
            documentId = intent.getStringExtra(EXTRA_DOCUMENT_ID).orEmpty(),
            pageNumber = intent.getIntExtra(EXTRA_PAGE_NUMBER, -1).takeIf { it > 0 },
            scrollFraction = intent.getFloatExtra(EXTRA_SCROLL_FRACTION, -1f).takeIf { it in 0f..1f },
            examId = intent.getStringExtra(EXTRA_EXAM_ID).orEmpty(),
            settingsCategory = intent.getStringExtra(EXTRA_SETTINGS_CATEGORY).orEmpty(),
            startImmediately = intent.getBooleanExtra(EXTRA_START_IMMEDIATELY, false),
            origin = intent.getStringExtra(EXTRA_ORIGIN).orEmpty()
        )
    }

    fun isDeepLinkIntent(intent: Intent?): Boolean = parse(intent) != null
}
