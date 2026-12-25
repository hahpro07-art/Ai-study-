package com.example.ui.viewmodel

import android.graphics.Bitmap
import com.example.data.ai.AutonomousTeachingState
import com.example.data.ai.AutonomousTeachingStyle
import com.example.data.ai.BusyActivityItem
import com.example.data.ai.ClassroomBoard
import com.example.data.ai.ExamDifficulty
import com.example.data.ai.ExamFeedbackMode
import com.example.data.ai.GeneratedQuiz
import com.example.data.ai.HomeworkFollowUpTurn
import com.example.data.ai.HomeworkSolutionData
import com.example.data.ai.InterruptAnchor
import com.example.data.ai.LessonPreparationPlan
import com.example.data.ai.MultiQuestionQuizState
import com.example.data.ai.ProfessorDockSide
import com.example.data.ai.SmartboardElement
import com.example.data.ai.SpokenBoardSegment
import com.example.data.ai.StudentAnswerEvaluation
import com.example.data.ai.TopicCoverageStatus
import com.example.data.ai.TutorExpression
import com.example.data.ai.TutorQuestionType
import com.example.data.ai.TutorStageFocus
import com.example.data.ai.TutorTeachingStyle
import com.example.data.ai.WhiteboardInteractionEntry
import com.example.data.local.CourseTopicEntity
import com.example.data.local.MaterialExtractionReportEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.PdfReadingPositionEntity
import com.example.data.remote.StudyArtifact
import com.example.data.remote.StudyMode
import com.example.domain.assistant.CentralAssistantResponse
import com.example.domain.exam.InteractiveExamSession
import com.example.domain.intelligence.WholeStudyProgressUpdate
import com.example.domain.pdf.ActiveSourceHighlight
import com.example.domain.pdf.IngestionProgress
import com.example.domain.pdf.MaterialPipelineState
import com.example.domain.pdf.PdfNavigationUndoEntry
import com.example.domain.pdf.PdfSelectionAiAction
import com.example.domain.tutor.LessonPreparationEngine

/**
 * Immutable UI state contracts exposed by [StudyAppViewModel].
 * Kept in a dedicated file alongside [DocumentIntelligenceUiState] for clear navigation.
 */
sealed interface DataUiState<out T> {
    data object Loading : DataUiState<Nothing>
    data class Success<T>(val data: T) : DataUiState<T>
    data class Error(val message: String) : DataUiState<Nothing>
}

data class StartupReadinessState(
    val preferencesReady: Boolean = false,
    val subjectsReady: Boolean = false,
    val filesReady: Boolean = false,
    val bindingsVerified: Boolean = false,
    val restoredSubjectCount: Int = 0
) {
    val isFullyReady: Boolean
        get() = preferencesReady && subjectsReady && filesReady && bindingsVerified
}

data class LibraryNavigationState(
    val filterModeName: String = "FOLDER",
    val selectedFolderId: String? = null,
    val hasExplicitSelection: Boolean = false
)

fun resolveLibraryNavigationState(
    subjectIds: Set<String>,
    current: LibraryNavigationState
): LibraryNavigationState {
    if (current.filterModeName != "FOLDER") {
        return current
    }
    if (subjectIds.isEmpty()) {
        return current.copy(filterModeName = "UNFILED", selectedFolderId = null)
    }
    val chosen = current.selectedFolderId
    return if (chosen != null && chosen in subjectIds) {
        current
    } else {
        current.copy(selectedFolderId = subjectIds.first())
    }
}

data class ActiveQuizUiState(
    val quiz: GeneratedQuiz? = null,
    val subjectId: String? = null,
    val selectedAnswers: Map<Int, String> = emptyMap(),
    val submitted: Boolean = false,
    val score: Int = 0,
    val difficulty: ExamDifficulty = ExamDifficulty.MEDIUM,
    val timerMinutes: Int = 0,
    val remainingSeconds: Int = 0,
    val timedOut: Boolean = false,
    val feedbackMode: ExamFeedbackMode = ExamFeedbackMode.END_OF_EXAM,
    val topicAccuracyMap: Map<String, Pair<Int, Int>> = emptyMap(),
    val isGenerating: Boolean = false,
    val errorMessage: String? = null,
    val revisionPlanText: String? = null,
    val isGeneratingRevisionPlan: Boolean = false
)

data class HomeworkSolverUiState(
    val activeSolutionId: String? = null,
    val activeSolution: HomeworkSolutionData? = null,
    val isSolving: Boolean = false,
    val solverError: String? = null,
    val followUpTurns: List<HomeworkFollowUpTurn> = emptyList(),
    val streamingFollowUp: String? = null,
    val isFollowUpResponding: Boolean = false
)

data class AutonomousTutorUiState(
    val sessionId: String = "",
    val syllabusTopics: List<CourseTopicEntity> = emptyList(),
    val extractionReport: MaterialExtractionReportEntity? = null,
    val activeTopicId: String = "",
    val preferredStyle: AutonomousTeachingStyle = AutonomousTeachingStyle.SIMPLE_FROM_ZERO,
    val teachingState: AutonomousTeachingState = AutonomousTeachingState.IDLE,
    val isAutopilotEnabled: Boolean = true,
    val isVoiceAutoListenEnabled: Boolean = true,
    val isLessonPaused: Boolean = false,
    val turnCount: Int = 0,
    val currentHeadline: String = "",
    val currentSubConcept: String = "",
    val stageFocus: TutorStageFocus = TutorStageFocus.TUTOR_AND_BOARD,
    val tutorExpression: TutorExpression = TutorExpression.EXPLAINING,
    val recommended3DConcept: String = "",
    val boardElements: List<SmartboardElement> = emptyList(),
    val segments: List<SpokenBoardSegment> = emptyList(),
    val latestTurnEventId: String? = null,
    val autoListenTriggerId: String? = null,
    val checkpointQuestion: String = "",
    val checkpointHint: String = "",
    val questionType: TutorQuestionType = TutorQuestionType.QUICK_CHECK,
    val latestAnswerEvaluation: StudentAnswerEvaluation? = null,
    val qaHistory: List<StudentAnswerEvaluation> = emptyList(),
    val completedObjectivesList: List<String> = emptyList(),
    val remainingObjectivesList: List<String> = emptyList(),
    val rollingContextSummary: String = "",
    val askedQuestionsHistory: List<String> = emptyList(),
    val reteachAttemptsByConcept: Map<String, Int> = emptyMap(),
    val interruptStack: List<InterruptAnchor> = emptyList(),
    val suggestNextTopic: Boolean = false,
    val isBuildingSyllabus: Boolean = false,
    val isGeneratingTurn: Boolean = false,
    val isRunningRemainingOcr: Boolean = false,
    val pipelineState: MaterialPipelineState = MaterialPipelineState(),
    val generatingImageElementIds: Set<String> = emptySet(),
    val imageErrorsByElementId: Map<String, String> = emptyMap(),
    val errorMessage: String? = null,
    // Interactive Multi-Board Classroom, 3-Phase Preparation & In-Board Quiz State
    val preparationPlan: LessonPreparationPlan = LessonPreparationPlan(),
    val classroomBoards: List<ClassroomBoard> = emptyList(),
    val activeBoardId: String = "",
    val activeSegmentIndexSaved: Int = 0,
    val showProfessorInBoard: Boolean = true,
    val professorDockSide: ProfessorDockSide = ProfessorDockSide.RIGHT,
    val isBoardFullscreen: Boolean = false,
    val showLessonOutlineSheet: Boolean = false,
    val showVoicePickerSheet: Boolean = false,
    val pendingIncompleteGuardTargetBoardId: String? = null,
    val pendingIncompleteGuardMissingPoints: List<String> = emptyList(),
    val redrawTriggerCounter: Int = 0,
    val previousBoardIdBeforeQuiz: String = "",
    val inBoardQuiz: MultiQuestionQuizState = MultiQuestionQuizState(),
    val busyActivities: List<BusyActivityItem> = emptyList(),
    val isPrefetchingNextIdea: Boolean = false,
    val prefetchStatusLabel: String = "",
    val isApplyingProfessorAction: Boolean = false,
    val evaluatingQuestionIds: Set<String> = emptySet()
) {
    val activeTopic: CourseTopicEntity?
        get() = syllabusTopics.firstOrNull { it.id == activeTopicId } ?: syllabusTopics.firstOrNull()

    val masteredTopicsCount: Int
        get() = syllabusTopics.count { it.coverageStatus == TopicCoverageStatus.MASTERED.key }

    val activeClassroomBoard: ClassroomBoard?
        get() = classroomBoards.firstOrNull { it.id == activeBoardId } ?: classroomBoards.firstOrNull()

    val hasPreparedClassroom: Boolean
        get() = classroomBoards.isNotEmpty()

    val lessonProgressPercent: Int
        get() = if (classroomBoards.isNotEmpty() || preparationPlan.mainIdeas.isNotEmpty()) {
            LessonPreparationEngine.computeLessonProgressPercent(classroomBoards, preparationPlan)
        } else {
            realCoveragePercent
        }

    val realCoveragePercent: Int
        get() {
            if (syllabusTopics.isEmpty()) return 0
            val totalWeight = syllabusTopics.size * 100
            val earned = syllabusTopics.sumOf { topic ->
                when (TopicCoverageStatus.fromKey(topic.coverageStatus)) {
                    TopicCoverageStatus.MASTERED -> 100
                    TopicCoverageStatus.IN_PROGRESS -> {
                        val ratio = topic.objectivesCoveredCount.toFloat() /
                            topic.objectivesTotalCount.coerceAtLeast(1).toFloat()
                        (ratio * 85f).toInt().coerceIn(15, 85)
                    }
                    TopicCoverageStatus.SKIPPED, TopicCoverageStatus.NOT_STARTED -> 0
                }
            }
            return ((earned * 100) / totalWeight).coerceIn(0, 100)
        }
}

data class WorkspaceUiState(
    val activeSubjectId: String? = null,
    val selectedPdfFileId: String? = null,
    val currentPageNumber: Int = 1,
    val explicitPageNavNonce: Long = 0L,
    val renderedBitmap: Bitmap? = null,
    val isRenderingPage: Boolean = false,
    val currentPageEntity: PdfPageEntity? = null,
    val scopeFileId: String? = null, // null when explicit All Files or when no file exists
    val isExplicitAllFilesScope: Boolean = false, // Only true after explicit user opt-in to All Files
    val selectedSnippet: String = "",
    val activeStudyMode: StudyMode = StudyMode.EXPLAIN,
    val streamingStudyText: String? = null,
    val isGeneratingStudy: Boolean = false,
    val studyError: String? = null,
    val isBuildingKnowledgeBase: Boolean = false,
    val knowledgeBaseError: String? = null,
    val isRunningPageOcr: Boolean = false,
    val streamingTutorReply: String? = null,
    val isTutorResponding: Boolean = false,
    val tutorError: String? = null,
    val tutorTeachingStyle: TutorTeachingStyle = TutorTeachingStyle.SIMPLE,
    val ingestionProgress: IngestionProgress? = null,
    val activeQuiz: ActiveQuizUiState = ActiveQuizUiState(),
    val localArtifactsCache: Map<String, StudyArtifact> = emptyMap(),
    val whiteboardTurns: Map<Int, List<WhiteboardInteractionEntry>> = emptyMap(),
    val isProfessorEvaluating: Boolean = false,
    val whiteboardFeedbackError: String? = null,
    val latestProfessorReplyEventId: String? = null,
    val statusBannerMessage: String? = null,
    val generatingStudyKeys: Set<String> = emptySet(),
    val streamingStudyTextByKey: Map<String, String> = emptyMap(),
    val studyErrorByKey: Map<String, String> = emptyMap(),
    val activeSourceHighlight: ActiveSourceHighlight? = null,
    val previousReadingPosition: PdfNavigationUndoEntry? = null,
    val isExportingAnnotatedPdf: Boolean = false,
    val selectedStudyTopicIds: Set<String> = emptySet(),
    val wholeStudyProgress: WholeStudyProgressUpdate? = null,
    val wholeStudyPartialResumeAvailable: Boolean = false,
    val activeReadingPosition: PdfReadingPositionEntity? = null,
    val readingPositionRestoreNonce: Long = 0L,
    val selectionAiAction: PdfSelectionAiAction? = null,
    val selectionAiSelectedText: String = "",
    val selectionAiPageNumber: Int = 1,
    val selectionAiResult: String = "",
    val isRunningSelectionAi: Boolean = false,
    val selectionAiError: String? = null,
    val centralAssistantResponsesByMsgKey: Map<String, CentralAssistantResponse> = emptyMap(),
    val activeBatchedExam: InteractiveExamSession? = null,
    val isGeneratingExamBatch: Boolean = false,
    val examBatchError: String? = null,
    val savedBatchedExams: List<InteractiveExamSession> = emptyList(),
    val showBatchedExamSheet: Boolean = false
)
