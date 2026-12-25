package com.example.ui.viewmodel

import com.example.data.local.PdfFileEntity
import com.example.data.local.UNFILED_SUBJECT_ID
import com.example.data.remote.StudySubject

/**
 * Lightweight, cohesive state-domain descriptors documenting and scoping
 * the 7 logical responsibilities hosted inside [StudyAppViewModel] during
 * incremental modular decomposition:
 * 1. Library (folders, standalone unfiled PDFs, search & trash)
 * 2. Workspace (active subject/standalone file, page & split state)
 * 3. Smart Teacher / Tutor (grounded Q&A, explanations, citations)
 * 4. Autonomous Classroom (WIP feature-flagged smartboard lessons)
 * 5. Exams & Study (batched exams, flashcards, quizzes, SM-2 review)
 * 6. Solver (homework problem photo/text step-by-step solutions)
 * 7. Settings (language, theme, AI engine, updates, feature flags)
 */
object KnowraDomainCoordinators {
    fun resolveLibraryScopeFiles(
        allActiveFiles: List<PdfFileEntity>,
        subjects: List<StudySubject>,
        targetSubjectId: String?,
        standaloneFileId: String? = null
    ): List<PdfFileEntity> {
        val validIds = subjects.mapTo(HashSet(subjects.size)) { it.id }
        return when {
            targetSubjectId == UNFILED_SUBJECT_ID && !standaloneFileId.isNullOrBlank() ->
                allActiveFiles.filter { it.id == standaloneFileId }
            targetSubjectId == UNFILED_SUBJECT_ID ->
                allActiveFiles.filter {
                    it.subjectId == UNFILED_SUBJECT_ID || it.subjectId.isBlank() || it.subjectId !in validIds
                }
            targetSubjectId != null ->
                allActiveFiles.filter { it.subjectId == targetSubjectId }
            else -> allActiveFiles
        }
    }

    fun isStandaloneUnfiled(subjectId: String?): Boolean =
        subjectId.isNullOrBlank() || subjectId == UNFILED_SUBJECT_ID
}
