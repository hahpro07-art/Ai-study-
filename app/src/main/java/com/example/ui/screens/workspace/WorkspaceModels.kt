package com.example.ui.screens.workspace

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.AiUsageStats
import com.example.data.ai.AutonomousTeachingStyle
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.TopicCoverageStatus
import com.example.data.ai.TutorTeachingStyle
import com.example.data.ai.WhiteboardSlide
import com.example.data.local.BackgroundTaskEntity
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.TutorConversation
import com.example.data.remote.QuizResult
import com.example.data.remote.StudyArtifact
import com.example.data.remote.StudyFlashcard
import com.example.data.remote.StudyMode
import com.example.data.remote.StudySubject
import com.example.data.remote.TutorChatMessage
import com.example.domain.ai.DocumentAiMemory
import com.example.domain.ai.GlobalAiMemoryConfig
import com.example.domain.assistant.StructuredQaItem
import com.example.domain.background.DocumentPipelineSnapshot
import com.example.domain.pdf.CustomPenPreset
import com.example.domain.pdf.HandwritingToolSettings
import com.example.domain.pdf.NotebookPaperColor
import com.example.domain.pdf.NotebookPaperTemplate
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfFloatingCorner
import com.example.domain.pdf.PdfPageAnnotation
import com.example.domain.pdf.PdfPageRenderer
import com.example.domain.pdf.PdfSelectionAiAction
import com.example.domain.pdf.PenToolSettings
import com.example.domain.rag.PdfSourceAnchor
import com.example.domain.voice.CloudTtsResult
import com.example.ui.components.ClassroomActions
import com.example.ui.components.DeepTeachingReaderActions
import com.example.ui.components.WorkspaceSplitDisplayMode
import com.example.ui.viewmodel.AutonomousTutorUiState
import com.example.ui.viewmodel.DocumentIntelligenceUiState
import com.example.ui.viewmodel.WorkspaceUiState

/**
 * The four canonical primary destinations inside a Subject Workspace.
 * Study Methods is no longer a separate destination (underlying implementations remain intact);
 * Exams and Knowledge Base are kept as distinct destinations for subsequent phases.
 */
enum class WorkspaceDestination {
    DOCUMENT,
    TUTOR,
    EXAMS,
    KNOWLEDGE
}

/** Study modes available to students. */
enum class StudyModeGroup(
    val modes: List<StudyMode>
) {
    UNDERSTAND(
        listOf(
            StudyMode.EXPLAIN,
            StudyMode.SIMPLIFIED,
            StudyMode.DETAILED,
            StudyMode.SUMMARY,
            StudyMode.QA,
            StudyMode.COMPARISON
        )
    ),
    PRACTICE(
        listOf(
            StudyMode.QUIZ,
            StudyMode.FLASHCARDS,
            StudyMode.EXAM_REVIEW
        )
    );

    fun title(isArabic: Boolean): String = when (this) {
        UNDERSTAND -> if (isArabic) "الفهم" else com.example.core.uiLabel("Understand")
        PRACTICE -> if (isArabic) "التدريب" else com.example.core.uiLabel("Practice")
    }

    fun subtitle(isArabic: Boolean): String = when (this) {
        UNDERSTAND -> if (isArabic) "شرح، تبسيط، تفصيل، ملخص، أسئلة ومقارنات" else com.example.core.uiLabel("Explain, simplify, deepen, summarize, Q&A & compare")
        PRACTICE -> if (isArabic) "اختبارات، بطاقات حفظ ومراجعة امتحان" else com.example.core.uiLabel("Quizzes, flashcards & exam review")
    }

    companion object {
        fun groupFor(mode: StudyMode): StudyModeGroup =
            entries.firstOrNull { mode in it.modes } ?: UNDERSTAND
    }
}

/**
 * Cohesive description helper for each StudyMode inside the grouped Study Hub.
 */
fun StudyMode.workspaceDescription(isArabic: Boolean): String = when (this) {
    StudyMode.EXPLAIN -> if (isArabic) "شرح أكاديمي متوازن ومنظم للمحتوى" else com.example.core.uiLabel("Balanced, structured academic explanation")
    StudyMode.SIMPLIFIED -> if (isArabic) "أفكار مبسطة بأمثلة واضحة للمبتدئين" else com.example.core.uiLabel("Simplified ideas with clear intuitive examples")
    StudyMode.DETAILED -> if (isArabic) "شرح عميق يغطي التفاصيل والعلاقات" else com.example.core.uiLabel("Deep walkthrough covering details and nuances")
    StudyMode.SUMMARY -> if (isArabic) "خلاصة مركزة لأهم النقاط والمفاهيم" else com.example.core.uiLabel("Concise synthesis of key concepts and points")
    StudyMode.QA -> if (isArabic) "أسئلة وإجابات موثقة من صفحات الملف" else com.example.core.uiLabel("Grounded questions & answers tied to pages")
    StudyMode.COMPARISON -> if (isArabic) "جدول مقارنة بين مفهومين أو موضوعين" else com.example.core.uiLabel("Side-by-side comparison table across concepts")
    StudyMode.WHITEBOARD -> if (isArabic) "شرح بصري تفاعلي بالسبورة والأستاذ الذكي" else com.example.core.uiLabel("Interactive AI whiteboard & professor session")
    StudyMode.EXPLAIN_3D -> if (isArabic) "مشهد ثلاثي الأبعاد لاستكشاف العلاقات" else com.example.core.uiLabel("Interactive 3D scene to inspect structure")
    StudyMode.QUIZ -> if (isArabic) "اختبار تفاعلي سريع مع تصحيح فوري" else com.example.core.uiLabel("Interactive quiz with instant grading & feedback")
    StudyMode.FLASHCARDS -> if (isArabic) "بطاقات حفظ ذكية للمراجعة المتباعدة" else com.example.core.uiLabel("Active-recall flashcards for spaced repetition")
    StudyMode.EXAM_REVIEW -> if (isArabic) "مراجعة نهائية للأسئلة والنقاط الحاسمة" else com.example.core.uiLabel("Final exam review of high-yield topics")
}

fun StudyMode.localizedLabel(strings: StudyStrings): String = when (this) {
    StudyMode.EXPLAIN -> strings.modeExplain
    StudyMode.WHITEBOARD -> strings.modeWhiteboard
    StudyMode.EXPLAIN_3D -> strings.modeExplain3D
    StudyMode.SUMMARY -> strings.modeSummary
    StudyMode.SIMPLIFIED -> strings.modeSimplified
    StudyMode.DETAILED -> strings.modeDetailed
    StudyMode.QA -> strings.modeQa
    StudyMode.QUIZ -> strings.modeQuiz
    StudyMode.FLASHCARDS -> strings.modeFlashcards
    StudyMode.COMPARISON -> strings.modeComparison
    StudyMode.EXAM_REVIEW -> strings.modeExamReview
}

/**
 * Immutable bundle of read-only state observed from the single ViewModel source of truth.
 * Introduces zero duplicated ViewModel state.
 */
@Immutable
data class WorkspaceDataBundle(
    val subject: StudySubject,
    val strings: StudyStrings,
    val language: AppLanguage = AppLanguage.AR,
    val workspace: WorkspaceUiState,
    val autonomousTutorState: AutonomousTutorUiState = AutonomousTutorUiState(),
    val documentIntelligenceState: DocumentIntelligenceUiState = DocumentIntelligenceUiState(),
    val pipelineSnapshots: List<DocumentPipelineSnapshot> = emptyList(),
    val pdfFiles: List<PdfFileEntity>,
    val pdfPages: List<PdfPageEntity> = emptyList(),
    val pdfChunks: List<PdfChunkEntity> = emptyList(),
    val pdfPageRenderer: PdfPageRenderer? = null,
    val fileAnnotations: List<PdfPageAnnotation> = emptyList(),
    val penToolSettingsMap: Map<PdfAnnotationTool, PenToolSettings> = emptyMap(),
    val canUndoAnnotation: Boolean = false,
    val canRedoAnnotation: Boolean = false,
    val artifacts: List<StudyArtifact>,
    val flashcards: List<StudyFlashcard>,
    val quizResults: List<QuizResult>,
    val chatMessages: List<TutorChatMessage>,
    val conversations: List<TutorConversation> = emptyList(),
    val activeConversationId: String? = null,
    val hasOlderConversationMessages: Boolean = false,
    val isOnline: Boolean,
    val selectedModel: GeminiModelOption,
    val aiUsageStats: AiUsageStats,
    val keepScreenOn: Boolean = false,
    val pdfNightMode: Boolean = false,
    val handwritingSettings: HandwritingToolSettings = HandwritingToolSettings(),
    val globalAiMemory: GlobalAiMemoryConfig = GlobalAiMemoryConfig(),
    val activeDocumentAiMemory: DocumentAiMemory? = null,
    val customPenPresets: List<CustomPenPreset> = CustomPenPreset.defaultPresets(),
    val favoritePenColors: List<Long> = emptyList(),
    val pdfPenFloatingCorner: PdfFloatingCorner = PdfFloatingCorner.BOTTOM_RIGHT,
    val pdfUndoRedoFloatingCorner: PdfFloatingCorner = PdfFloatingCorner.BOTTOM_LEFT,
    val initialSplitDisplayMode: WorkspaceSplitDisplayMode = WorkspaceSplitDisplayMode.SPLIT,
    val initialSplitRatio: Float = 0.56f,
    val backgroundTasks: List<BackgroundTaskEntity> = emptyList(),
    val kbPositionsByScope: Map<String, com.example.data.local.KnowledgeBasePositionEntity> = emptyMap(),
    val topicPositionsByKey: Map<String, com.example.data.local.TopicReadingPositionEntity> = emptyMap()
)

@Immutable
data class WorkspaceDocumentActions(
    val onUploadPdfs: () -> Unit,
    val onCreateQuickNote: () -> Unit = {},
    val onCreateWhiteboard: (title: String, template: NotebookPaperTemplate, color: NotebookPaperColor) -> Unit = { _, _, _ -> },
    val onCreateNotebook: (title: String, template: NotebookPaperTemplate, color: NotebookPaperColor, pageCount: Int) -> Unit = { _, _, _, _ -> },
    val onReorderPdfPage: (String, Int, Int?, String) -> Unit = { _, _, _, _ -> },
    val onAppendPdfPage: (String, NotebookPaperTemplate, NotebookPaperColor, Int) -> Unit = { _, _, _, _ -> },
    val onExpandPdfPageCopy: (String, Int, Float) -> Unit = { _, _, _ -> },
    val onImportImages: () -> Unit = {},
    val onImportPdfOnly: () -> Unit = onUploadPdfs,
    val onImportOfficeOrEpub: () -> Unit = onUploadPdfs,
    val onReplacePdf: (PdfFileEntity) -> Unit,
    val onRenamePdf: (String, String) -> Unit,
    val onReorderPdf: (String, Boolean) -> Unit,
    val onReorderPdfList: ((List<String>) -> Unit)? = null,
    val onDeletePdf: (PdfFileEntity) -> Unit,
    val onSelectPdf: (String, Int?) -> Unit,
    val onPageChange: (Int) -> Unit,
    val onVisiblePageScrolled: (Int) -> Unit = onPageChange,
    val onReadingViewportChanged: (
        documentId: String,
        subjectId: String,
        pageNumber: Int,
        visiblePageNumber: Int,
        scrollOffsetPx: Int,
        scrollOffsetFraction: Float,
        horizontalOffsetPx: Int,
        zoomScale: Float,
        immediate: Boolean
    ) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    val onFlushReadingPositions: () -> Unit = {},
    val onJumpToCitation: (String, Int) -> Unit,
    val onNavigateToSourceAnchor: (PdfSourceAnchor) -> Unit = { anchor ->
        onJumpToCitation(anchor.documentName, anchor.pageNumber)
    },
    val onDismissSourceHighlight: () -> Unit = {},
    val onReturnToPreviousPdfPosition: () -> Unit = {},
    val onAddAnnotation: (PdfPageAnnotation) -> Unit = {},
    val onUpdateAnnotation: (PdfPageAnnotation) -> Unit = {},
    val onDeleteAnnotations: (List<PdfPageAnnotation>) -> Unit = {},
    val onReplaceAnnotations: (List<PdfPageAnnotation>, List<PdfPageAnnotation>) -> Unit = { _, _ -> },
    val onRefineRecognizedInk: (List<PdfPageAnnotation>, List<PdfPageAnnotation>) -> Unit = { _, _ -> },
    val onClearPageAnnotations: (Int) -> Unit = {},
    val onUpdatePenToolSettings: (PenToolSettings) -> Unit = {},
    val onUpdateHandwritingSettings: (HandwritingToolSettings) -> Unit = {},
    val onUndoAnnotation: () -> Unit = {},
    val onRedoAnnotation: () -> Unit = {},
    val onRunSelectionAiAction: (PdfSelectionAiAction, String, Int, String) -> Unit = { _, _, _, _ -> },
    val onDismissSelectionAiResult: () -> Unit = {},
    val onSaveExtractedSelectionNote: (String, Int, String) -> Unit = { _, _, _ -> },
    val onExportAnnotatedPdf: () -> Unit = {},
    val onRunPageOcr: () -> Unit,
    val onSaveCustomPenPreset: (CustomPenPreset) -> Unit = {},
    val onDeleteCustomPenPreset: (String) -> Unit = {},
    val onToggleFavoritePenColor: (Long) -> Unit = {},
    val onPdfPenFloatingCornerChanged: (PdfFloatingCorner) -> Unit = {},
    val onPdfUndoRedoFloatingCornerChanged: (PdfFloatingCorner) -> Unit = {},
    val onProgrammaticNavigationSettled: (Long) -> Unit = {},
    val onLayoutResizeAnchorLock: (Boolean) -> Unit = {},
    val onStylusWritingStateChanged: (Boolean) -> Unit = {},
    val onAddPagesIncrementallyToKnowledgeBase: (pdfFileId: String, pageNumbers: List<Int>, generateExplanation: Boolean) -> Unit = { _, _, _ -> }
)

@Immutable
data class WorkspaceStudyActions(
    val onSelectScopeFile: (String?) -> Unit,
    val onToggleStudyTopicSelection: (String) -> Unit = {},
    val onClearStudyTopicSelection: () -> Unit = {},
    val onSelectStudyMode: (StudyMode) -> Unit,
    val onGenerateStudyMode: (String, Int, Boolean) -> Unit,
    val onSubmitWhiteboardTurn: (Int, WhiteboardSlide, String, Boolean) -> Unit = { _, _, _, _ -> },
    val onConsumeLatestProfessorReplyEvent: () -> Unit = {},
    val onBuildAutonomousSyllabus: () -> Unit = {},
    val onRunRemainingOcr: () -> Unit = {},
    val onSelectAutonomousTopic: (String) -> Unit = {},
    val onUpdateAutonomousTopicStatus: (String, TopicCoverageStatus) -> Unit = { _, _ -> },
    val onSelectAutonomousTeachingStyle: (AutonomousTeachingStyle) -> Unit = {},
    val onRequestNextAutonomousTurn: (studentInput: String?, isInterrupt: Boolean) -> Unit = { _, _ -> },
    val onResumeFromInterrupt: () -> Unit = {},
    val onConsumeAutonomousTurnEvent: () -> Unit = {},
    val onTurnPresentationFinished: (String) -> Unit = {},
    val onToggleAutonomousAutopilot: () -> Unit = {},
    val onToggleAutonomousVoiceAutoListen: () -> Unit = {},
    val onToggleAutonomousLessonPause: () -> Unit = {},
    val onConsumeAutoListenTrigger: () -> Unit = {},
    val onListeningStateChanged: (Boolean) -> Unit = {},
    val onRetryScientificImage: (String) -> Unit = {},
    val onClearSmartboard: () -> Unit = {},
    val onLoadSourcePageBitmap: suspend (String, Int) -> Bitmap? = { _, _ -> null },
    val onSynthesizeCloudSpeech: suspend (String, AppLanguage) -> CloudTtsResult = { _, _ ->
        CloudTtsResult.Failure("Cloud TTS provider not connected")
    },
    val onSelectQuizAnswer: (Int, String) -> Unit,
    val onSubmitQuiz: () -> Unit,
    val onResetQuiz: () -> Unit,
    val onToggleFlashcardMastery: (StudyFlashcard, Boolean) -> Unit,
    val classroomActions: ClassroomActions = ClassroomActions()
)

@Immutable
data class WorkspaceTutorActions(
    val onSelectTutorStyle: (TutorTeachingStyle) -> Unit = {},
    val onSendTutorQuestion: (String) -> Unit,
    val onSendTutorImage: ((String, ByteArray) -> Unit)? = null,
    val onSendSmartTeacherPrompt: (prompt: String, intent: com.example.domain.core.AssistantIntentKind, styleOverride: TutorTeachingStyle?) -> Unit = { p, _, _ ->
        onSendTutorQuestion(p)
    },
    val onRetryTutorQuestion: (() -> Unit)? = null,
    val onClearTutorChat: (() -> Unit)? = null,
    val onSelectConversation: (String) -> Unit = {},
    val onNewConversation: () -> Unit = {},
    val onRenameConversation: (String, String) -> Unit = { _, _ -> },
    val onTogglePinConversation: (String, Boolean) -> Unit = { _, _ -> },
    val onDeleteConversation: (String) -> Unit = {},
    val conversationForExport: suspend (String) -> List<TutorChatMessage> = { emptyList() },
    val onLoadOlderMessages: () -> Unit = {},
    val onSetSelectedSnippet: (String) -> Unit,
    val onCompareSelectedSnippet: (selectedText: String, fileName: String, pageNumber: Int) -> Unit = { _, _, _ -> },
    val onSaveQaAsFlashcard: (StructuredQaItem) -> Unit = {},
    val onSaveFlashcardsBatch: (List<StructuredQaItem>) -> Unit = { items -> items.forEach(onSaveQaAsFlashcard) },
    val onRateFlashcardSm2: (cardId: String, quality: com.example.domain.study.RecallQuality) -> Unit = { _, _ -> }
)

@Immutable
data class WorkspaceKnowledgeActions(
    val onBuildKnowledgeBase: (Boolean) -> Unit,
    val onBuildOrResumeKnowledgeMap: (pdfFileId: String?, forceRebuild: Boolean) -> Unit = { _, _ -> },
    val onCreateTopics: ((String, Boolean, Boolean) -> Unit)? = null,
    val onCancelKnowledgeMapIndexing: () -> Unit = {},
    val onCancelTopicTeaching: () -> Unit = {},
    val onTeachTopicDeeply: (topicQuery: String, topicId: String?, pdfFileId: String?, forceRegenerate: Boolean) -> Unit = { _, _, _, _ -> },
    val onTeachAllFileTopics: (pdfFileId: String?, forceRegenerate: Boolean) -> Unit = { _, _ -> },
    val onGenerateOrOpenDocumentSummary: (pdfFileId: String?, forceRegenerate: Boolean, reason: String) -> Unit = { _, _, _ -> },
    val onExplainPageCompletely: (pageNumber: Int, pdfFileId: String?, forceRegenerate: Boolean) -> Unit = { _, _, _ -> },
    val onGroupTopics: (com.example.data.local.TopicGrouping) -> Unit = {},
    val onRemoveTopic: (com.example.data.local.TopicRemoval) -> Unit = {},
    val onOpenCachedExplanation: (String) -> Unit = {},
    val onDismissActiveExplanation: () -> Unit = {},
    val onToggleExternalKnowledge: (Boolean) -> Unit = {},
    val onSelectExplanationVersion: (Int?) -> Unit = {},
    val onReexplainTopic: ((topicQuery: String, topicId: String?, pdfFileId: String?, reason: String) -> Unit)? = null,
    val deepTeachingReaderActions: DeepTeachingReaderActions = DeepTeachingReaderActions(),
    val onKnowledgeBasePositionChanged: (
        subjectId: String,
        documentId: String?,
        subTabKey: String,
        listPageNumber: Int,
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int,
        lastOpenedTopicId: String,
        lastOpenedExplanationId: String,
        zoomScale: Float,
        immediate: Boolean
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    val onTopicReadingPositionChanged: (
        subjectId: String,
        documentId: String,
        topicId: String,
        explanationId: String,
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int,
        scrollProgressFraction: Float,
        sectionId: String,
        sectionTitle: String,
        sectionIndex: Int,
        zoomScale: Float,
        immediate: Boolean
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _, _ -> }
)

@Immutable
data class WorkspaceChromeActions(
    val onBack: () -> Unit,
    val onToggleKeepScreenOn: () -> Unit = {},
    val onDismissBanner: () -> Unit,
    val onUpdateGlobalAiMemory: (GlobalAiMemoryConfig) -> Unit = {},
    val onUpdateDocumentAiMemory: (instructions: String, isEnabled: Boolean) -> Unit = { _, _ -> },
    val onAddDocumentMemoryNote: (title: String, content: String, pageHint: Int?) -> Unit = { _, _, _ -> },
    val onDeleteDocumentMemoryNote: (noteId: String) -> Unit = {},
    val onPersistSplitLayout: (WorkspaceSplitDisplayMode, Float) -> Unit = { _, _ -> },
    val onOpenBatchedExamSheet: () -> Unit = {},
    val onCloseBatchedExamSheet: () -> Unit = {},
    val onStartBatchedExam: (requestedCount: Int) -> Unit = {},
    val onGenerateNextExamBatch: () -> Unit = {},
    val onSelectBatchedExamAnswer: (Int, Set<Int>) -> Unit = { _, _ -> },
    val onToggleBatchedExamFlag: (Int) -> Unit = {},
    val onNavigateBatchedExamIndex: (Int) -> Unit = {},
    val onSubmitBatchedExam: () -> Unit = {},
    val onRetestWeakBatchedExamTopics: () -> Unit = {},
    val onResumeSavedBatchedExam: (String) -> Unit = {},
    val onConfigureAndStartBatchedExam: ((com.example.ui.components.ExamCreationRequest) -> Unit)? = null,
    val onDeleteSavedBatchedExam: ((String) -> Unit)? = null,
    val onRegenerateSavedBatchedExam: ((String) -> Unit)? = null,
    val canRegenerateBatchedExam: ((com.example.domain.exam.InteractiveExamSession) -> Boolean)? = null
)
