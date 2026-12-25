package com.example.domain.exam

import java.io.File

/**
 * Cohesive persistence helper for resumable interactive exam sessions stored under the app's
 * internal `interactive_exams` directory. Keeps file I/O and subject isolation logic out of
 * `StudyAppViewModel`.
 */
object BatchedExamStore {

    private const val EXAMS_DIR_NAME = "interactive_exams"
    private const val DEFAULT_MAX_SAVED_PER_SUBJECT = 24

    fun loadSessionsForSubject(
        baseDir: File,
        subjectId: String?,
        maxCount: Int = DEFAULT_MAX_SAVED_PER_SUBJECT
    ): List<InteractiveExamSession> {
        val filterSubject = subjectId?.takeIf { it.isNotBlank() } ?: return emptyList()
        val dir = File(baseDir, EXAMS_DIR_NAME)
        if (!dir.exists()) return emptyList()
        val loadedAll = dir.listFiles { f -> f.extension == "json" }
            .orEmpty()
            .mapNotNull { BatchedInteractiveExamEngine.loadSessionFromFile(it) }
            .sortedByDescending { it.updatedAtMillis }
        return BatchedInteractiveExamEngine
            .filterSessionsForSubject(loadedAll, filterSubject)
            .take(maxCount.coerceAtLeast(1))
    }

    fun saveSession(baseDir: File, session: InteractiveExamSession) {
        BatchedInteractiveExamEngine.saveSessionToFile(baseDir, session)
    }

    fun deleteSession(baseDir: File, examId: String) {
        BatchedInteractiveExamEngine.deleteSessionFromFile(baseDir, examId)
    }
}
