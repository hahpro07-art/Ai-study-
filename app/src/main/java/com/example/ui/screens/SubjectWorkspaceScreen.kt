package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.AiUsageStats
import com.example.data.ai.AutonomousTeachingStyle
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.KnowledgeBaseData
import com.example.data.ai.TopicCoverageStatus
import com.example.data.ai.TutorTeachingStyle
import com.example.data.ai.WhiteboardSlide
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
import androidx.compose.material.icons.rounded.Psychology
import com.example.domain.ai.DocumentAiMemory
import com.example.domain.ai.GlobalAiMemoryConfig
import com.example.domain.pdf.CustomPenPreset
import com.example.domain.pdf.HandwritingToolSettings
import com.example.domain.pdf.NotebookPaperColor
import com.example.domain.pdf.NotebookPaperTemplate
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfPageAnnotation
import com.example.domain.pdf.PdfPageRenderer
import com.example.domain.pdf.PdfSelectionAiAction
import com.example.domain.pdf.PenToolSettings
import com.example.domain.rag.PdfSourceAnchor
import com.example.domain.voice.CloudTtsResult
import com.example.ui.components.AiActionableErrorCard
import com.example.ui.components.AiMemorySheetDialog
import com.example.ui.components.AiTutorPane
import com.example.ui.components.ClassroomActions
import com.example.ui.components.CreationPlusDropdownMenu
import com.example.ui.components.GeminiModelUsageChip
import com.example.ui.components.IngestionProgressCard
import com.example.ui.components.KnowledgeBasePane
import com.example.ui.components.NewNotebookCreatorDialog
import com.example.ui.components.PdfSplitWorkspace
import com.example.ui.components.PdfViewerPane
import com.example.ui.components.RenamePdfDialog
import com.example.ui.components.StudyModesPane
import com.example.ui.components.WorkspaceSplitDisplayMode
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.SubjectAccentColors
import com.example.ui.theme.scholarColors
import com.example.domain.assistant.AssistantSmartActionKind
import com.example.domain.assistant.StructuredQaItem
import com.example.ui.components.BatchedInteractiveExamDialog
import com.example.ui.components.CentralAssistantSmartActionsStrip
import com.example.ui.components.DocumentPipelineStatusStrip
import com.example.ui.theme.studioHairlineBorder
import com.example.ui.viewmodel.AutonomousTutorUiState
import com.example.ui.viewmodel.DocumentIntelligenceUiState
import com.example.ui.viewmodel.WorkspaceUiState
import java.io.File

private enum class WorkspaceRightTab { STUDY, TUTOR, KNOWLEDGE }
private enum class PhoneTab { SPLIT, PDF, STUDY, TUTOR, KNOWLEDGE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubjectWorkspaceScreen(
    subject: StudySubject,
    strings: StudyStrings,
    language: AppLanguage = AppLanguage.AR,
    workspace: WorkspaceUiState,
    autonomousTutorState: AutonomousTutorUiState = AutonomousTutorUiState(),
    documentIntelligenceState: DocumentIntelligenceUiState = DocumentIntelligenceUiState(),
    pipelineSnapshots: List<com.example.domain.background.DocumentPipelineSnapshot> = emptyList(),
    pdfFiles: List<PdfFileEntity>,
    pdfPages: List<PdfPageEntity> = emptyList(),
    pdfChunks: List<PdfChunkEntity> = emptyList(),
    pdfPageRenderer: PdfPageRenderer? = null,
    fileAnnotations: List<PdfPageAnnotation> = emptyList(),
    penToolSettingsMap: Map<PdfAnnotationTool, PenToolSettings> = emptyMap(),
    canUndoAnnotation: Boolean = false,
    canRedoAnnotation: Boolean = false,
    artifacts: List<StudyArtifact>,
    flashcards: List<StudyFlashcard>,
    quizResults: List<QuizResult>,
    chatMessages: List<TutorChatMessage>,
    conversations: List<TutorConversation> = emptyList(),
    activeConversationId: String? = null,
    hasOlderConversationMessages: Boolean = false,
    isOnline: Boolean,
    selectedModel: GeminiModelOption,
    aiUsageStats: AiUsageStats,
    keepScreenOn: Boolean = false,
    handwritingSettings: HandwritingToolSettings = HandwritingToolSettings(),
    onToggleKeepScreenOn: () -> Unit = {},
    onUpdateHandwritingSettings: (HandwritingToolSettings) -> Unit = {},
    onOpenAiEngineClick: () -> Unit,
    onBack: () -> Unit,
    onUploadPdfs: () -> Unit,
    onCreateQuickNote: () -> Unit = {},
    onCreateWhiteboard: (title: String, template: NotebookPaperTemplate, color: NotebookPaperColor) -> Unit = { _, _, _ -> },
    onCreateNotebook: (title: String, template: NotebookPaperTemplate, color: NotebookPaperColor, pageCount: Int) -> Unit = { _, _, _, _ -> },
    onImportImages: () -> Unit = {},
    onImportPdfOnly: () -> Unit = onUploadPdfs,
    onImportOfficeOrEpub: () -> Unit = onUploadPdfs,
    onReplacePdf: (PdfFileEntity) -> Unit,
    onRenamePdf: (String, String) -> Unit,
    onReorderPdf: (String, Boolean) -> Unit,
    onDeletePdf: (PdfFileEntity) -> Unit,
    onSelectPdf: (String, Int?) -> Unit,
    onPageChange: (Int) -> Unit,
    onVisiblePageScrolled: (Int) -> Unit = onPageChange,
    onReadingViewportChanged: (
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
    onFlushReadingPositions: () -> Unit = {},
    onJumpToCitation: (String, Int) -> Unit,
    onNavigateToSourceAnchor: (PdfSourceAnchor) -> Unit = { anchor ->
        onJumpToCitation(anchor.documentName, anchor.pageNumber)
    },
    onDismissSourceHighlight: () -> Unit = {},
    onReturnToPreviousPdfPosition: () -> Unit = {},
    onAddAnnotation: (PdfPageAnnotation) -> Unit = {},
    onUpdateAnnotation: (PdfPageAnnotation) -> Unit = {},
    onDeleteAnnotations: (List<PdfPageAnnotation>) -> Unit = {},
    onReplaceAnnotations: (List<PdfPageAnnotation>, List<PdfPageAnnotation>) -> Unit = { _, _ -> },
    onClearPageAnnotations: (Int) -> Unit = {},
    onUpdatePenToolSettings: (PenToolSettings) -> Unit = {},
    onUndoAnnotation: () -> Unit = {},
    onRedoAnnotation: () -> Unit = {},
    onRunSelectionAiAction: (PdfSelectionAiAction, String, Int, String) -> Unit = { _, _, _, _ -> },
    onDismissSelectionAiResult: () -> Unit = {},
    onSaveExtractedSelectionNote: (String, Int, String) -> Unit = { _, _, _ -> },
    onExportAnnotatedPdf: () -> Unit = {},
    onSelectScopeFile: (String?) -> Unit,
    onToggleStudyTopicSelection: (String) -> Unit = {},
    onClearStudyTopicSelection: () -> Unit = {},
    onRunPageOcr: () -> Unit,
    onBuildKnowledgeBase: (Boolean) -> Unit,
    onSelectStudyMode: (StudyMode) -> Unit,
    onGenerateStudyMode: (String, Int, Boolean) -> Unit,
    onSubmitWhiteboardTurn: (Int, WhiteboardSlide, String, Boolean) -> Unit = { _, _, _, _ -> },
    onConsumeLatestProfessorReplyEvent: () -> Unit = {},
    onBuildAutonomousSyllabus: () -> Unit = {},
    onRunRemainingOcr: () -> Unit = {},
    onSelectAutonomousTopic: (String) -> Unit = {},
    onUpdateAutonomousTopicStatus: (String, TopicCoverageStatus) -> Unit = { _, _ -> },
    onSelectAutonomousTeachingStyle: (AutonomousTeachingStyle) -> Unit = {},
    onRequestNextAutonomousTurn: (studentInput: String?, isInterrupt: Boolean) -> Unit = { _, _ -> },
    onResumeFromInterrupt: () -> Unit = {},
    onConsumeAutonomousTurnEvent: () -> Unit = {},
    onTurnPresentationFinished: (String) -> Unit = {},
    onToggleAutonomousAutopilot: () -> Unit = {},
    onToggleAutonomousVoiceAutoListen: () -> Unit = {},
    onToggleAutonomousLessonPause: () -> Unit = {},
    onConsumeAutoListenTrigger: () -> Unit = {},
    onListeningStateChanged: (Boolean) -> Unit = {},
    onRetryScientificImage: (String) -> Unit = {},
    onClearSmartboard: () -> Unit = {},
    onLoadSourcePageBitmap: suspend (String, Int) -> Bitmap? = { _, _ -> null },
    onSynthesizeCloudSpeech: suspend (String, AppLanguage) -> CloudTtsResult = { _, _ -> CloudTtsResult.Failure("Cloud TTS provider not connected") },
    onSelectQuizAnswer: (Int, String) -> Unit,
    onSubmitQuiz: () -> Unit,
    onResetQuiz: () -> Unit,
    onToggleFlashcardMastery: (StudyFlashcard, Boolean) -> Unit,
    onSelectTutorStyle: (TutorTeachingStyle) -> Unit = {},
    onSendTutorQuestion: (String) -> Unit,
    onRetryTutorQuestion: (() -> Unit)? = null,
    onClearTutorChat: (() -> Unit)? = null,
    onSelectConversation: (String) -> Unit = {},
    onNewConversation: () -> Unit = {},
    onRenameConversation: (String, String) -> Unit = { _, _ -> },
    onTogglePinConversation: (String, Boolean) -> Unit = { _, _ -> },
    onDeleteConversation: (String) -> Unit = {},
    onLoadOlderMessages: () -> Unit = {},
    onSetSelectedSnippet: (String) -> Unit,
    onDismissBanner: () -> Unit,
    globalAiMemory: GlobalAiMemoryConfig = GlobalAiMemoryConfig(),
    activeDocumentAiMemory: DocumentAiMemory? = null,
    customPenPresets: List<CustomPenPreset> = CustomPenPreset.defaultPresets(),
    favoritePenColors: List<Long> = emptyList(),
    onUpdateGlobalAiMemory: (GlobalAiMemoryConfig) -> Unit = {},
    onUpdateDocumentAiMemory: (instructions: String, isEnabled: Boolean) -> Unit = { _, _ -> },
    onAddDocumentMemoryNote: (title: String, content: String, pageHint: Int?) -> Unit = { _, _, _ -> },
    onDeleteDocumentMemoryNote: (noteId: String) -> Unit = {},
    onSaveCustomPenPreset: (CustomPenPreset) -> Unit = {},
    onDeleteCustomPenPreset: (String) -> Unit = {},
    onToggleFavoritePenColor: (Long) -> Unit = {},
    pdfPenFloatingCorner: com.example.domain.pdf.PdfFloatingCorner =
        com.example.domain.pdf.PdfFloatingCorner.BOTTOM_RIGHT,
    pdfUndoRedoFloatingCorner: com.example.domain.pdf.PdfFloatingCorner =
        com.example.domain.pdf.PdfFloatingCorner.BOTTOM_LEFT,
    onPdfPenFloatingCornerChanged: (com.example.domain.pdf.PdfFloatingCorner) -> Unit = {},
    onPdfUndoRedoFloatingCornerChanged: (com.example.domain.pdf.PdfFloatingCorner) -> Unit = {},
    classroomActions: ClassroomActions = ClassroomActions(),
    initialSplitDisplayMode: WorkspaceSplitDisplayMode = WorkspaceSplitDisplayMode.SPLIT,
    initialSplitRatio: Float = 0.56f,
    onPersistSplitLayout: (WorkspaceSplitDisplayMode, Float) -> Unit = { _, _ -> },
    onBuildOrResumeKnowledgeMap: (pdfFileId: String?, forceRebuild: Boolean) -> Unit = { _, _ -> },
    onCancelKnowledgeMapIndexing: () -> Unit = {},
    onCancelTopicTeaching: () -> Unit = {},
    onTeachTopicDeeply: (topicQuery: String, topicId: String?, pdfFileId: String?, forceRegenerate: Boolean) -> Unit = { _, _, _, _ -> },
    onTeachAllFileTopics: (pdfFileId: String?, forceRegenerate: Boolean) -> Unit = { _, _ -> },
    onGenerateOrOpenDocumentSummary: (pdfFileId: String?, forceRegenerate: Boolean, reason: String) -> Unit = { _, _, _ -> },
    onExplainPageCompletely: (pageNumber: Int, pdfFileId: String?, forceRegenerate: Boolean) -> Unit = { _, _, _ -> },
    onOpenCachedExplanation: (String) -> Unit = {},
    onDismissActiveExplanation: () -> Unit = {},
    onToggleExternalKnowledge: (Boolean) -> Unit = {},
    deepTeachingReaderActions: com.example.ui.components.DeepTeachingReaderActions = com.example.ui.components.DeepTeachingReaderActions(),
    backgroundTasks: List<com.example.data.local.BackgroundTaskEntity> = emptyList(),
    onOpenTaskCenterClick: () -> Unit = {},
    onProgrammaticNavigationSettled: (Long) -> Unit = {},
    onLayoutResizeAnchorLock: (Boolean) -> Unit = {},
    onStylusWritingStateChanged: (Boolean) -> Unit = {},
    onAddPagesIncrementallyToKnowledgeBase: (pdfFileId: String, pageNumbers: List<Int>, generateExplanation: Boolean) -> Unit = { _, _, _ -> },
    onSelectExplanationVersion: (Int?) -> Unit = {},
    onReexplainTopic: ((topicQuery: String, topicId: String?, pdfFileId: String?, reason: String) -> Unit)? = null,
    onCompareSelectedSnippet: (selectedText: String, fileName: String, pageNumber: Int) -> Unit = { _, _, _ -> },
    onSaveQaAsFlashcard: (StructuredQaItem) -> Unit = {},
    onOpenBatchedExamSheet: () -> Unit = {},
    onCloseBatchedExamSheet: () -> Unit = {},
    onStartBatchedExam: (requestedCount: Int) -> Unit = {},
    onGenerateNextExamBatch: () -> Unit = {},
    onSelectBatchedExamAnswer: (Int, Set<Int>) -> Unit = { _, _ -> },
    onToggleBatchedExamFlag: (Int) -> Unit = {},
    onNavigateBatchedExamIndex: (Int) -> Unit = {},
    onSubmitBatchedExam: () -> Unit = {},
    onRetestWeakBatchedExamTopics: () -> Unit = {},
    onResumeSavedBatchedExam: (String) -> Unit = {}
) {
    var isPdfFullscreen by rememberSaveable { mutableStateOf(false) }
    var showAiMemoryDialog by remember { mutableStateOf(false) }
    var showWorkspaceToolsMenu by remember { mutableStateOf(false) }
    var isSplitResizing by remember { mutableStateOf(false) }

    BackHandler(onBack = {
        if (isPdfFullscreen) {
            isPdfFullscreen = false
        } else {
            onBack()
        }
    })

    var showFilesSidebar by rememberSaveable { mutableStateOf(false) }
    var splitDisplayMode by rememberSaveable { mutableStateOf(initialSplitDisplayMode) }
    var splitRatio by rememberSaveable { mutableFloatStateOf(initialSplitRatio.coerceIn(0.25f, 0.75f)) }
    val updateSplitMode: (WorkspaceSplitDisplayMode) -> Unit = { nextMode ->
        splitDisplayMode = nextMode
        onPersistSplitLayout(nextMode, splitRatio)
    }
    val updateSplitRatio: (Float) -> Unit = { nextRatio ->
        splitRatio = nextRatio.coerceIn(0.25f, 0.75f)
    }
    val commitSplitRatio: (Float) -> Unit = { finalRatio ->
        val clamped = finalRatio.coerceIn(0.25f, 0.75f)
        splitRatio = clamped
        onPersistSplitLayout(splitDisplayMode, clamped)
    }
    var rightTab by rememberSaveable { mutableStateOf(WorkspaceRightTab.STUDY) }
    var phoneTab by rememberSaveable { mutableStateOf(PhoneTab.SPLIT) }
    var pdfToRename by remember { mutableStateOf<PdfFileEntity?>(null) }

    val hasActiveAiMemory = remember(globalAiMemory, activeDocumentAiMemory) {
        (globalAiMemory.globalMemoryEnabled && globalAiMemory.globalInstructions.isNotBlank()) ||
            (globalAiMemory.documentMemoryEnabled && activeDocumentAiMemory?.isEnabled == true && activeDocumentAiMemory.documentInstructions.isNotBlank()) ||
            (globalAiMemory.customNotesEnabled && activeDocumentAiMemory?.isEnabled == true && !activeDocumentAiMemory.customNotes.isEmpty())
    }

    val knowledgeBase = remember(artifacts) {
        artifacts.firstOrNull { it.mode == "KNOWLEDGE_BASE" }
            ?.content
            ?.let { KnowledgeBaseData.fromJsonString(it) }
    }
    val selectedPdf = remember(pdfFiles, workspace.selectedPdfFileId) {
        pdfFiles.firstOrNull { it.id == workspace.selectedPdfFileId } ?: pdfFiles.firstOrNull()
    }
    val localContext = androidx.compose.ui.platform.LocalContext.current
    val selectedPdfLocalFile = remember(selectedPdf?.id, selectedPdf?.localPath) {
        com.example.data.local.PdfStorageManager.resolveLocalPdfFile(localContext, selectedPdf)
            ?: selectedPdf?.localPath?.takeIf { it.isNotBlank() }?.let { File(it) }
    }
    val pdfPagesForSelectedFile = remember(pdfPages, selectedPdf?.id) {
        val fid = selectedPdf?.id.orEmpty()
        if (fid.isBlank()) emptyList() else pdfPages.filter { it.pdfFileId == fid }
    }
    val totalPagesForSelectedPdf = (selectedPdf?.pageCount ?: 1).coerceAtLeast(1)
    val accent = SubjectAccentColors[subject.colorIndex.coerceIn(0, SubjectAccentColors.lastIndex)]

    // Navigating to an AI Source Anchor automatically ensures the PDF panel is visible
    // while keeping the AI assistant panel open in Split-Screen!
    val handleSourceAnchorNavigation: (PdfSourceAnchor) -> Unit = { anchor ->
        if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_AI) {
            splitDisplayMode = WorkspaceSplitDisplayMode.SPLIT
        }
        if (phoneTab != PhoneTab.SPLIT && phoneTab != PhoneTab.PDF) {
            phoneTab = PhoneTab.SPLIT
        }
        onNavigateToSourceAnchor(anchor)
    }

    val handleExplainVisiblePage: () -> Unit = {
        val fileLabel = selectedPdf?.displayName.orEmpty()
        val pageNum = workspace.currentPageNumber
        val pageExcerpt = workspace.currentPageEntity?.extractedText.orEmpty().take(550)
        onSetSelectedSnippet(pageExcerpt)
        rightTab = WorkspaceRightTab.TUTOR
        if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF) {
            splitDisplayMode = WorkspaceSplitDisplayMode.SPLIT
        }
        val prompt = if (language == AppLanguage.AR) {
            "اشرح محتوى الصفحة $pageNum من ملف $fileLabel بالتفصيل الأكاديمي المنهجي."
        } else {
            "Explain the content of page $pageNum of $fileLabel in structured academic detail."
        }
        onSendTutorQuestion(prompt)
    }

    val handleExplainSnippet: (String) -> Unit = { snippet ->
        onSetSelectedSnippet(snippet)
        rightTab = WorkspaceRightTab.TUTOR
        if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF) {
            splitDisplayMode = WorkspaceSplitDisplayMode.SPLIT
        }
        val prompt = if (language == AppLanguage.AR) {
            "اشرح هذا الجزء المحدد من الصفحة ${workspace.currentPageNumber} بالتفصيل مع التوضيح:"
        } else {
            "Explain this selected excerpt from page ${workspace.currentPageNumber} in detail:"
        }
        onSendTutorQuestion(prompt)
    }

    val pdfPanelComposable: @Composable (Modifier) -> Unit = { panelModifier ->
        PdfViewerPane(
            selectedFile = selectedPdf,
            currentPageNumber = workspace.currentPageNumber,
            explicitPageNavNonce = workspace.explicitPageNavNonce,
            totalPages = totalPagesForSelectedPdf,
            currentPageEntity = workspace.currentPageEntity,
            renderedBitmap = workspace.renderedBitmap,
            isRendering = workspace.isRenderingPage,
            isOcrRunning = workspace.isRunningPageOcr,
            language = language,
            pdfLocalFile = selectedPdfLocalFile,
            pdfPageRenderer = pdfPageRenderer,
            allDocumentPages = pdfPagesForSelectedFile,
            fileAnnotations = fileAnnotations,
            toolSettingsMap = penToolSettingsMap,
            handwritingSettings = handwritingSettings,
            canUndoAnnotation = canUndoAnnotation,
            canRedoAnnotation = canRedoAnnotation,
            isExportingAnnotatedPdf = workspace.isExportingAnnotatedPdf,
            activeSourceHighlight = workspace.activeSourceHighlight,
            previousReadingPosition = workspace.previousReadingPosition,
            activeReadingPosition = workspace.activeReadingPosition,
            readingPositionRestoreNonce = workspace.readingPositionRestoreNonce,
            selectionAiAction = workspace.selectionAiAction,
            selectionAiSelectedText = workspace.selectionAiSelectedText,
            selectionAiPageNumber = workspace.selectionAiPageNumber,
            selectionAiResult = workspace.selectionAiResult,
            isRunningSelectionAi = workspace.isRunningSelectionAi,
            selectionAiError = workspace.selectionAiError,
            onPreviousPage = {
                val prev = (workspace.currentPageNumber - 1).coerceAtLeast(1)
                onPageChange(prev)
            },
            onNextPage = {
                val next = (workspace.currentPageNumber + 1).coerceAtMost(totalPagesForSelectedPdf)
                onPageChange(next)
            },
            onSelectPage = onPageChange,
            onVisiblePageScrolled = onVisiblePageScrolled,
            onReadingViewportChanged = onReadingViewportChanged,
            onFlushReadingPositions = onFlushReadingPositions,
            onExplainThisPage = handleExplainVisiblePage,
            onCompareSelectedSnippet = { selectedText, fileName, pageNumber ->
                rightTab = WorkspaceRightTab.TUTOR
                phoneTab = PhoneTab.TUTOR
                onCompareSelectedSnippet(selectedText, fileName, pageNumber)
            },
            onExplainSelectedSnippet = handleExplainSnippet,
            onAnalyzePageOcr = onRunPageOcr,
            onAddAnnotation = onAddAnnotation,
            onUpdateAnnotation = onUpdateAnnotation,
            onDeleteAnnotations = onDeleteAnnotations,
            onReplaceAnnotations = onReplaceAnnotations,
            onClearPageAnnotations = onClearPageAnnotations,
            onUpdateToolSettings = onUpdatePenToolSettings,
            onUpdateHandwritingSettings = onUpdateHandwritingSettings,
            onUndoAnnotation = onUndoAnnotation,
            onRedoAnnotation = onRedoAnnotation,
            onRunSelectionAiAction = onRunSelectionAiAction,
            onDismissSelectionAiResult = onDismissSelectionAiResult,
            onSaveExtractedSelectionNote = onSaveExtractedSelectionNote,
            onExportAnnotatedPdf = onExportAnnotatedPdf,
            onDismissSourceHighlight = onDismissSourceHighlight,
            onReturnToPreviousPosition = onReturnToPreviousPdfPosition,
            customPenPresets = customPenPresets,
            favoritePenColors = favoritePenColors,
            isFullscreen = isPdfFullscreen,
            onToggleFullscreen = { isPdfFullscreen = !isPdfFullscreen },
            onSaveCustomPenPreset = onSaveCustomPenPreset,
            onDeleteCustomPenPreset = onDeleteCustomPenPreset,
            onToggleFavoritePenColor = onToggleFavoritePenColor,
            penFloatingCorner = pdfPenFloatingCorner,
            undoRedoFloatingCorner = pdfUndoRedoFloatingCorner,
            onPenFloatingCornerChanged = onPdfPenFloatingCornerChanged,
            onUndoRedoFloatingCornerChanged = onPdfUndoRedoFloatingCornerChanged,
            isSplitResizing = isSplitResizing,
            onProgrammaticNavigationSettled = onProgrammaticNavigationSettled,
            onLayoutResizeAnchorLock = onLayoutResizeAnchorLock,
            onStylusWritingStateChanged = onStylusWritingStateChanged,
            missingKnowledgeBasePages = selectedPdf?.id?.let {
                documentIntelligenceState.missingPagesByDocumentId[it]
            }.orEmpty(),
            isAddingPagesToKnowledgeBase = documentIntelligenceState.isAddingPagesIncrementally,
            onAddPagesToKnowledgeBase = { pages, generateExplanation ->
                selectedPdf?.id?.let { fid ->
                    onAddPagesIncrementallyToKnowledgeBase(fid, pages, generateExplanation)
                }
            },
            modifier = panelModifier
        )
    }

    var isPhoneSingleTabMode by remember { mutableStateOf(false) }

    val aiPanelComposable: @Composable (Modifier) -> Unit = { panelModifier ->
        Surface(
            color = MaterialTheme.colorScheme.background,
            shape = RoundedCornerShape(14.dp),
            border = studioHairlineBorder(),
            modifier = panelModifier
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Only show the top 3-tab AI switcher in Split-Screen / Tablet mode
                // (In Phone single-tab mode, the bottom NavigationBar already switches STUDY / TUTOR / KNOWLEDGE!)
                if (!isPhoneSingleTabMode) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val tabs = listOf(
                            Triple(WorkspaceRightTab.STUDY, strings.studyStudio, "tablet_tab_study"),
                            Triple(WorkspaceRightTab.TUTOR, strings.aiTutor, "tablet_tab_tutor"),
                            Triple(WorkspaceRightTab.KNOWLEDGE, strings.knowledgeBase, "tablet_tab_kb")
                        )
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(2.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                tabs.forEach { (tab, label, tag) ->
                                    val selected = rightTab == tab
                                    Surface(
                                        shape = RoundedCornerShape(7.dp),
                                        color = if (selected) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(7.dp))
                                            .clickable { rightTab = tab }
                                            .testTag(tag)
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (rightTab) {
                        WorkspaceRightTab.STUDY -> StudyModesPane(
                            strings = strings,
                            language = language,
                            isOnline = isOnline,
                            activeMode = workspace.activeStudyMode,
                            selectedModel = selectedModel,
                            pdfFiles = pdfFiles,
                            pdfPages = pdfPages,
                            pdfChunks = pdfChunks,
                            scopeFileId = workspace.scopeFileId,
                            artifacts = artifacts,
                            flashcards = flashcards,
                            quizResults = quizResults,
                            activeQuiz = workspace.activeQuiz,
                            whiteboardTurns = workspace.whiteboardTurns,
                            isProfessorEvaluating = workspace.isProfessorEvaluating,
                            whiteboardFeedbackError = workspace.whiteboardFeedbackError,
                            latestProfessorReplyEventId = workspace.latestProfessorReplyEventId,
                            autonomousTutorState = autonomousTutorState,
                            streamingText = workspace.streamingStudyText,
                            isGenerating = workspace.isGeneratingStudy,
                            errorMessage = workspace.studyError,
                            availableTopics = documentIntelligenceState.knowledgeTopics,
                            selectedStudyTopicIds = workspace.selectedStudyTopicIds,
                            wholeStudyProgress = workspace.wholeStudyProgress,
                            wholeStudyPartialResumeAvailable = workspace.wholeStudyPartialResumeAvailable,
                            onToggleStudyTopicSelection = onToggleStudyTopicSelection,
                            onClearStudyTopicSelection = onClearStudyTopicSelection,
                            onOpenAiEngineClick = onOpenAiEngineClick,
                            onSelectMode = onSelectStudyMode,
                            onSelectScopeFile = onSelectScopeFile,
                            onGenerateMode = onGenerateStudyMode,
                            onSubmitWhiteboardTurn = onSubmitWhiteboardTurn,
                            onConsumeLatestProfessorReplyEvent = onConsumeLatestProfessorReplyEvent,
                            onBuildAutonomousSyllabus = onBuildAutonomousSyllabus,
                            onRunRemainingOcr = onRunRemainingOcr,
                            onSelectAutonomousTopic = onSelectAutonomousTopic,
                            onUpdateAutonomousTopicStatus = onUpdateAutonomousTopicStatus,
                            onSelectAutonomousTeachingStyle = onSelectAutonomousTeachingStyle,
                            onRequestNextAutonomousTurn = onRequestNextAutonomousTurn,
                            onResumeFromInterrupt = onResumeFromInterrupt,
                            onConsumeAutonomousTurnEvent = onConsumeAutonomousTurnEvent,
                            onTurnPresentationFinished = onTurnPresentationFinished,
                            onToggleAutonomousAutopilot = onToggleAutonomousAutopilot,
                            onToggleAutonomousVoiceAutoListen = onToggleAutonomousVoiceAutoListen,
                            onToggleAutonomousLessonPause = onToggleAutonomousLessonPause,
                            onConsumeAutoListenTrigger = onConsumeAutoListenTrigger,
                            onListeningStateChanged = onListeningStateChanged,
                            onRetryScientificImage = onRetryScientificImage,
                            onClearSmartboard = onClearSmartboard,
                            onLoadSourcePageBitmap = onLoadSourcePageBitmap,
                            onSynthesizeCloudSpeech = onSynthesizeCloudSpeech,
                            onSelectQuizAnswer = onSelectQuizAnswer,
                            onSubmitQuiz = onSubmitQuiz,
                            onResetQuiz = onResetQuiz,
                            onToggleFlashcardMastery = onToggleFlashcardMastery,
                            onJumpToCitation = { file, page ->
                                handleSourceAnchorNavigation(
                                    PdfSourceAnchor(documentName = file, pageNumber = page)
                                )
                            },
                            onNavigateToSourceAnchor = handleSourceAnchorNavigation,
                            classroomActions = classroomActions
                        )
                        WorkspaceRightTab.TUTOR -> Column(modifier = Modifier.fillMaxSize()) {
                            val activeSnapshot = selectedPdf?.id?.let { id ->
                                pipelineSnapshots.firstOrNull { it.documentId == id }
                            }
                            DocumentPipelineStatusStrip(
                                snapshot = activeSnapshot,
                                isArabic = language == AppLanguage.AR
                            )
                            CentralAssistantSmartActionsStrip(
                                isArabic = language == AppLanguage.AR,
                                onOpenWhiteboard = {
                                    onSelectStudyMode(StudyMode.WHITEBOARD)
                                    rightTab = WorkspaceRightTab.STUDY
                                    phoneTab = PhoneTab.STUDY
                                },
                                onOpen3DScene = {
                                    onSelectStudyMode(StudyMode.EXPLAIN_3D)
                                    rightTab = WorkspaceRightTab.STUDY
                                    phoneTab = PhoneTab.STUDY
                                },
                                onOpenAutonomousTutor = {
                                    if (autonomousTutorState.syllabusTopics.isEmpty()) {
                                        onBuildAutonomousSyllabus()
                                    }
                                    onSelectStudyMode(StudyMode.WHITEBOARD)
                                    rightTab = WorkspaceRightTab.STUDY
                                    phoneTab = PhoneTab.STUDY
                                },
                                onOpenInteractiveExam = {
                                    onOpenBatchedExamSheet()
                                },
                                onOpenKnowledgeMap = {
                                    rightTab = WorkspaceRightTab.KNOWLEDGE
                                    phoneTab = PhoneTab.KNOWLEDGE
                                }
                            )
                            AiTutorPane(
                            strings = strings,
                            language = language,
                            teachingStyle = workspace.tutorTeachingStyle,
                            onSelectTeachingStyle = onSelectTutorStyle,
                            pdfFiles = pdfFiles,
                            pdfPages = pdfPages,
                            pdfChunks = pdfChunks,
                            activePdfFile = selectedPdf,
                            currentPdfPageNumber = workspace.currentPageNumber,
                            scopeFileId = workspace.scopeFileId,
                            selectedSnippet = workspace.selectedSnippet,
                            messages = chatMessages,
                            streamingReply = workspace.streamingTutorReply,
                            isResponding = workspace.isTutorResponding,
                            errorMessage = workspace.tutorError,
                            onSelectScopeFile = onSelectScopeFile,
                            onClearSnippet = { onSetSelectedSnippet("") },
                            onSendQuestion = onSendTutorQuestion,
                            onAskAboutVisiblePdfPage = handleExplainVisiblePage,
                            onJumpToCitation = { file, page ->
                                handleSourceAnchorNavigation(
                                    PdfSourceAnchor(documentName = file, pageNumber = page)
                                )
                            },
                            onNavigateToSourceAnchor = handleSourceAnchorNavigation,
                            onOpenAiEngineClick = onOpenAiEngineClick,
                            onRetryLastQuestion = onRetryTutorQuestion,
                            onClearChat = onClearTutorChat,
                            hasActiveAiMemory = hasActiveAiMemory,
                            onOpenAiMemoryClick = { showAiMemoryDialog = true },
                            conversations = conversations,
                            activeConversationId = activeConversationId,
                            hasOlderMessages = hasOlderConversationMessages,
                            onSelectConversation = onSelectConversation,
                            onNewConversation = onNewConversation,
                            onRenameConversation = onRenameConversation,
                            onTogglePinConversation = onTogglePinConversation,
                            onDeleteConversation = onDeleteConversation,
                            onLoadOlderMessages = onLoadOlderMessages,
                            structuredResponsesByMsgKey = workspace.centralAssistantResponsesByMsgKey,
                            onSaveQaAsFlashcard = onSaveQaAsFlashcard,
                            onSmartAction = { action, resp ->
                                when (action) {
                                    AssistantSmartActionKind.OPEN_WHITEBOARD -> {
                                        onSelectStudyMode(StudyMode.WHITEBOARD)
                                        rightTab = WorkspaceRightTab.STUDY
                                        phoneTab = PhoneTab.STUDY
                                    }
                                    AssistantSmartActionKind.OPEN_3D_SCENE -> {
                                        onSelectStudyMode(StudyMode.EXPLAIN_3D)
                                        rightTab = WorkspaceRightTab.STUDY
                                        phoneTab = PhoneTab.STUDY
                                    }
                                    AssistantSmartActionKind.OPEN_AUTONOMOUS_TUTOR -> {
                                        if (autonomousTutorState.syllabusTopics.isEmpty()) {
                                            onBuildAutonomousSyllabus()
                                        }
                                        onSelectStudyMode(StudyMode.WHITEBOARD)
                                        rightTab = WorkspaceRightTab.STUDY
                                        phoneTab = PhoneTab.STUDY
                                    }
                                    AssistantSmartActionKind.START_INTERACTIVE_EXAM -> {
                                        val reqCount = resp.requestedExamQuestionCount
                                        if (reqCount != null && reqCount >= 10) {
                                            onStartBatchedExam(reqCount)
                                        } else {
                                            onOpenBatchedExamSheet()
                                        }
                                    }
                                    AssistantSmartActionKind.OPEN_SOURCE_PAGE -> {
                                        resp.citations.firstOrNull()?.let { c ->
                                            handleSourceAnchorNavigation(
                                                PdfSourceAnchor(documentName = c.fileName, pageNumber = c.pageNumber)
                                            )
                                        }
                                    }
                                    AssistantSmartActionKind.SAVE_AS_FLASHCARD -> {
                                        val firstQa = resp.qaItems.firstOrNull()
                                        if (firstQa != null) {
                                            onSaveQaAsFlashcard(firstQa)
                                        } else {
                                            val cite = resp.citations.firstOrNull()
                                            onSaveQaAsFlashcard(
                                                StructuredQaItem(
                                                    question = resp.query.ifBlank { resp.title },
                                                    answer = resp.bodyMarkdown.take(1200),
                                                    sourcePage = cite?.pageNumber,
                                                    sourceFileName = cite?.fileName.orEmpty()
                                                )
                                            )
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        }
                        WorkspaceRightTab.KNOWLEDGE -> KnowledgeBasePane(
                            strings = strings,
                            knowledgeBase = knowledgeBase,
                            isBuilding = workspace.isBuildingKnowledgeBase,
                            errorMessage = workspace.knowledgeBaseError,
                            hasFiles = pdfFiles.isNotEmpty(),
                            onBuildClick = onBuildKnowledgeBase,
                            onJumpToCitation = { file, page ->
                                handleSourceAnchorNavigation(
                                    PdfSourceAnchor(documentName = file, pageNumber = page)
                                )
                            },
                            pdfFiles = pdfFiles,
                            pdfPages = pdfPages,
                            pdfChunks = pdfChunks,
                            onNavigateToSourceAnchor = handleSourceAnchorNavigation,
                            language = language,
                            onOpenAiEngineClick = onOpenAiEngineClick,
                            documentIntelligenceState = documentIntelligenceState,
                            selectedPdfFileId = workspace.selectedPdfFileId,
                            currentPageNumber = workspace.currentPageNumber,
                            isRunningOcr = autonomousTutorState.isRunningRemainingOcr || workspace.isRunningPageOcr,
                            onBuildOrResumeKnowledgeMap = onBuildOrResumeKnowledgeMap,
                            onCancelKnowledgeMapIndexing = onCancelKnowledgeMapIndexing,
                            onCancelTopicTeaching = onCancelTopicTeaching,
                            onTeachTopicDeeply = onTeachTopicDeeply,
                            onTeachAllFileTopics = onTeachAllFileTopics,
                            onGenerateOrOpenDocumentSummary = onGenerateOrOpenDocumentSummary,
                            onExplainPageCompletely = onExplainPageCompletely,
                            onOpenCachedExplanation = onOpenCachedExplanation,
                            onDismissActiveExplanation = onDismissActiveExplanation,
                            onToggleExternalKnowledge = onToggleExternalKnowledge,
                            onRunRemainingOcr = onRunRemainingOcr,
                            onAddMissingPagesIncrementally = { docId, missingPages ->
                                onAddPagesIncrementallyToKnowledgeBase(docId, missingPages, false)
                            },
                            deepTeachingReaderActions = deepTeachingReaderActions,
                            onSelectPdfFile = { fileId -> onSelectPdf(fileId, null) },
                            onSelectExplanationVersion = onSelectExplanationVersion,
                            onReexplainTopic = onReexplainTopic
                        )
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            if (!isPdfFullscreen) {
                // CLEAN, UNCLUTTERED WORKSPACE COMMAND BAR
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("workspace_slim_top_bar"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("workspace_back_button")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back",
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            // Subject Title + Active Document Subtitle (Tap to toggle Files & Chapters drawer)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(enabled = pdfFiles.isNotEmpty()) {
                                        showFilesSidebar = !showFilesSidebar
                                    }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = subject.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (selectedPdf != null) {
                                    Text(
                                        text = if (pdfFiles.size > 1) {
                                            "${selectedPdf.displayName} • (${pdfFiles.indexOf(selectedPdf) + 1}/${pdfFiles.size}) ▾"
                                        } else {
                                            selectedPdf.displayName
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            com.example.ui.components.ActiveBackgroundTasksPill(
                                tasks = backgroundTasks,
                                language = language,
                                onClick = onOpenTaskCenterClick
                            )

                            // Compact Icon-Only "Keep Screen On" Toggle (Eliminates crowded text labels!)
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (keepScreenOn) MaterialTheme.colorScheme.tertiaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    width = if (keepScreenOn) 1.dp else 0.5.dp,
                                    color = if (keepScreenOn) MaterialTheme.colorScheme.tertiary
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                ),
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onToggleKeepScreenOn)
                                    .testTag("keep_screen_on_toggle_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (keepScreenOn) Icons.Rounded.WbSunny else Icons.Rounded.Bedtime,
                                        contentDescription = if (language == AppLanguage.AR) "منع إطفاء الشاشة" else "Keep Screen Awake",
                                        tint = if (keepScreenOn) MaterialTheme.colorScheme.tertiary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            // Compact `+` Create / Import Menu Button
                            var showWorkspaceCreateMenu by remember { mutableStateOf(false) }
                            var showWorkspaceNotebookDialog by remember { mutableStateOf(false) }
                            var showWorkspaceWhiteboardDialog by remember { mutableStateOf(false) }
                            Box {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    modifier = Modifier
                                        .height(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { showWorkspaceCreateMenu = true }
                                        .testTag("workspace_plus_create_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.UploadFile,
                                            contentDescription = if (language == AppLanguage.AR) "إنشاء أو استيراد" else "Create or Import",
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "+",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                                CreationPlusDropdownMenu(
                                    expanded = showWorkspaceCreateMenu,
                                    language = language,
                                    onDismiss = { showWorkspaceCreateMenu = false },
                                    onCreateQuickNote = onCreateQuickNote,
                                    onCreateWhiteboard = { showWorkspaceWhiteboardDialog = true },
                                    onCreateNotebook = { showWorkspaceNotebookDialog = true },
                                    onCreateFolder = null,
                                    onImportImages = onImportImages,
                                    onImportPdf = onImportPdfOnly,
                                    onImportOfficeOrEpub = onImportOfficeOrEpub
                                )
                            }
                            if (showWorkspaceNotebookDialog) {
                                NewNotebookCreatorDialog(
                                    isWhiteboard = false,
                                    language = language,
                                    onDismiss = { showWorkspaceNotebookDialog = false },
                                    onConfirm = { title, template, color, pageCount ->
                                        showWorkspaceNotebookDialog = false
                                        onCreateNotebook(title, template, color, pageCount)
                                    }
                                )
                            }
                            if (showWorkspaceWhiteboardDialog) {
                                NewNotebookCreatorDialog(
                                    isWhiteboard = true,
                                    language = language,
                                    onDismiss = { showWorkspaceWhiteboardDialog = false },
                                    onConfirm = { title, template, color, _ ->
                                        showWorkspaceWhiteboardDialog = false
                                        onCreateWhiteboard(title, template, color)
                                    }
                                )
                            }

                            // 1-Tap AI Panel Collapse / Expand Pill
                            val isAiCollapsed = splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isAiCollapsed) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                border = BorderStroke(
                                    0.7.dp,
                                    if (isAiCollapsed) MaterialTheme.colorScheme.secondary
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                                ),
                                modifier = Modifier
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        val next = if (isAiCollapsed) {
                                            WorkspaceSplitDisplayMode.SPLIT
                                        } else {
                                            WorkspaceSplitDisplayMode.MAXIMIZE_PDF
                                        }
                                        updateSplitMode(next)
                                    }
                                    .testTag("workspace_quick_toggle_ai_panel_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = if (language == AppLanguage.AR) "طي أو إظهار المساعد الذكي" else "Toggle AI Panel",
                                        tint = if (isAiCollapsed) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "AI",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isAiCollapsed) MaterialTheme.colorScheme.onSecondaryContainer
                                        else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            // Unified Workspace Options Menu Icon Button
                            Box {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f),
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { showWorkspaceToolsMenu = true }
                                        .testTag("workspace_tools_menu_button")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreVert,
                                            contentDescription = if (language == AppLanguage.AR) "قائمة أدوات المادة" else "Workspace Menu",
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        if (hasActiveAiMemory) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(4.dp)
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primary)
                                            )
                                        }
                                    }
                                }

                                DropdownMenu(
                                    expanded = showWorkspaceToolsMenu,
                                    onDismissRequest = { showWorkspaceToolsMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (showFilesSidebar) "إخفاء قائمة الملفات والفصول"
                                                else "ملفات وفصول المادة (${pdfFiles.size})"
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.ViewSidebar, contentDescription = null, modifier = Modifier.size(18.dp))
                                        },
                                        onClick = {
                                            showWorkspaceToolsMenu = false
                                            showFilesSidebar = !showFilesSidebar
                                        },
                                        modifier = Modifier.testTag("top_bar_toggle_files_sidebar_button")
                                    )
                                    DropdownMenuItem(
                                        text = { Text(strings.uploadPdfs) },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                        },
                                        onClick = {
                                            showWorkspaceToolsMenu = false
                                            onUploadPdfs()
                                        },
                                        modifier = Modifier.testTag("workspace_upload_pdfs_button")
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (hasActiveAiMemory) "ذاكرة وتعليمات AI (مفعّلة ●)"
                                                else "ذاكرة وتعليمات AI"
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.Psychology,
                                                contentDescription = null,
                                                tint = if (hasActiveAiMemory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        onClick = {
                                            showWorkspaceToolsMenu = false
                                            showAiMemoryDialog = true
                                        },
                                        modifier = Modifier.testTag("top_bar_ai_memory_button")
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text("محرك الذكاء الاصطناعي والاستهلاك")
                                                Text(
                                                    text = "${selectedModel.shortLabel} • ${aiUsageStats.totalRequests} طلب",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                        },
                                        onClick = {
                                            showWorkspaceToolsMenu = false
                                            onOpenAiEngineClick()
                                        }
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = {
                                            val pdfPct = (splitRatio.coerceIn(0.25f, 0.75f) * 100).toInt()
                                            Text(
                                                if (splitDisplayMode == WorkspaceSplitDisplayMode.SPLIT) {
                                                    "✓ شاشة مقسمة PDF + AI ($pdfPct% / ${100 - pdfPct}%)"
                                                } else {
                                                    "استعادة الشاشة المقسمة (PDF + AI)"
                                                }
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.VerticalSplit, contentDescription = null, modifier = Modifier.size(18.dp))
                                        },
                                        onClick = {
                                            showWorkspaceToolsMenu = false
                                            splitDisplayMode = WorkspaceSplitDisplayMode.SPLIT
                                            splitRatio = 0.56f
                                            onPersistSplitLayout(WorkspaceSplitDisplayMode.SPLIT, 0.56f)
                                        },
                                        modifier = Modifier.testTag("split_mode_restore_button")
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF) "✓ PDF فقط"
                                                else "تكبير لوحة PDF فقط"
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                        },
                                        onClick = {
                                            showWorkspaceToolsMenu = false
                                            updateSplitMode(WorkspaceSplitDisplayMode.MAXIMIZE_PDF)
                                        },
                                        modifier = Modifier.testTag("split_mode_maximize_pdf_button")
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_AI) "✓ المساعد الذكي فقط"
                                                else "تكبير لوحة المساعد الذكي فقط"
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(18.dp))
                                        },
                                        onClick = {
                                            showWorkspaceToolsMenu = false
                                            updateSplitMode(WorkspaceSplitDisplayMode.MAXIMIZE_AI)
                                        },
                                        modifier = Modifier.testTag("split_mode_maximize_ai_button")
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        // Only show the second file switcher bar when the subject actually has multiple files (> 1)
                        if (pdfFiles.size > 1) {
                            SubjectQuickFileSwitcherBar(
                                pdfFiles = pdfFiles,
                                selectedFileId = selectedPdf?.id,
                                currentPageNumber = workspace.currentPageNumber,
                                showFilesSidebar = showFilesSidebar,
                                language = language,
                                onToggleSidebar = { showFilesSidebar = !showFilesSidebar },
                                onSelectFile = { fileId ->
                                    onSelectPdf(fileId, null)
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isTabletOrLandscape = maxWidth >= 720.dp || maxWidth > maxHeight
            isPhoneSingleTabMode = !isTabletOrLandscape && phoneTab != PhoneTab.SPLIT

            Column(modifier = Modifier.fillMaxSize()) {
                AnimatedVisibility(visible = !isOnline) {
                    Surface(
                        color = MaterialTheme.scholarColors.warningContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.CloudOff,
                                contentDescription = null,
                                tint = MaterialTheme.scholarColors.onWarningContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                strings.offlineBanner,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.scholarColors.onWarningContainer
                            )
                        }
                    }
                }

                if (!workspace.statusBannerMessage.isNullOrBlank()) {
                    AiActionableErrorCard(
                        message = workspace.statusBannerMessage,
                        language = language,
                        onOpenAiEngineClick = onOpenAiEngineClick,
                        onDismiss = onDismissBanner,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }

                if (workspace.ingestionProgress != null) {
                    IngestionProgressCard(
                        strings = strings,
                        progress = workspace.ingestionProgress,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }

                if (isPdfFullscreen) {
                    // TRUE FULLSCREEN READING & HANDWRITING MODE (hides TopAppBar, Sidebar & Split Chrome)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                    ) {
                        pdfPanelComposable(Modifier.fillMaxSize())
                    }
                } else if (isTabletOrLandscape) {
                    // TABLET-FIRST PROFESSIONAL PDF + AI SPLIT-SCREEN WORKSPACE
                    // Left Panel: Native PDF Viewer + 11-Tool Pen Canvas
                    // Right Panel: AI Study Assistant + Smart Citations
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (showFilesSidebar) {
                            FilesAndChaptersSidebar(
                                strings = strings,
                                pdfFiles = pdfFiles,
                                selectedFileId = selectedPdf?.id,
                                knowledgeBase = knowledgeBase,
                                onSelectPdf = { onSelectPdf(it.id, null) },
                                onRenamePdf = { pdfToRename = it },
                                onReplacePdf = onReplacePdf,
                                onReorderPdf = onReorderPdf,
                                onDeletePdf = onDeletePdf,
                                onJumpToUnit = { fileName, page ->
                                    handleSourceAnchorNavigation(
                                        PdfSourceAnchor(documentName = fileName, pageNumber = page)
                                    )
                                },
                                modifier = Modifier
                                    .width(225.dp)
                                    .fillMaxHeight()
                            )
                        }

                        PdfSplitWorkspace(
                            splitDisplayMode = splitDisplayMode,
                            splitRatio = splitRatio,
                            onSplitDisplayModeChange = updateSplitMode,
                            onSplitRatioChange = updateSplitRatio,
                            onSplitRatioCommit = commitSplitRatio,
                            pdfPanelContent = pdfPanelComposable,
                            aiPanelContent = aiPanelComposable,
                            showTopControlBar = false,
                            onResizingChanged = { resizing ->
                                isSplitResizing = resizing
                                onLayoutResizeAnchorLock(resizing)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                } else {
                    // PORTRAIT ADAPTIVE LAYOUT WITH SPLIT-SCREEN OR FOCUSED TABS
                    AnimatedVisibility(visible = showFilesSidebar && pdfFiles.isNotEmpty()) {
                        CompactFilesStrip(
                            strings = strings,
                            pdfFiles = pdfFiles,
                            selectedFileId = selectedPdf?.id,
                            onSelectPdf = { onSelectPdf(it.id, null) },
                            onRenamePdf = { pdfToRename = it },
                            onReplacePdf = onReplacePdf,
                            onReorderPdf = onReorderPdf,
                            onDeletePdf = onDeletePdf
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        when (phoneTab) {
                            PhoneTab.SPLIT -> {
                                PdfSplitWorkspace(
                                    splitDisplayMode = splitDisplayMode,
                                    splitRatio = splitRatio,
                                    onSplitDisplayModeChange = { mode ->
                                        updateSplitMode(mode)
                                        when (mode) {
                                            WorkspaceSplitDisplayMode.MAXIMIZE_PDF -> phoneTab = PhoneTab.PDF
                                            WorkspaceSplitDisplayMode.MAXIMIZE_AI -> phoneTab = PhoneTab.TUTOR
                                            WorkspaceSplitDisplayMode.SPLIT -> Unit
                                        }
                                    },
                                    onSplitRatioChange = updateSplitRatio,
                                    onSplitRatioCommit = commitSplitRatio,
                                    pdfPanelContent = pdfPanelComposable,
                                    aiPanelContent = aiPanelComposable,
                                    showTopControlBar = false,
                                    onResizingChanged = { resizing ->
                                        isSplitResizing = resizing
                                        onLayoutResizeAnchorLock(resizing)
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            PhoneTab.PDF -> {
                                pdfPanelComposable(Modifier.fillMaxSize())
                            }
                            PhoneTab.STUDY -> {
                                rightTab = WorkspaceRightTab.STUDY
                                aiPanelComposable(Modifier.fillMaxSize())
                            }
                            PhoneTab.TUTOR -> {
                                rightTab = WorkspaceRightTab.TUTOR
                                aiPanelComposable(Modifier.fillMaxSize())
                            }
                            PhoneTab.KNOWLEDGE -> {
                                rightTab = WorkspaceRightTab.KNOWLEDGE
                                aiPanelComposable(Modifier.fillMaxSize())
                            }
                        }
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        thickness = 0.75.dp
                    )
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        val navColors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.secondary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        NavigationBarItem(
                            selected = phoneTab == PhoneTab.SPLIT,
                            onClick = {
                                splitDisplayMode = WorkspaceSplitDisplayMode.SPLIT
                                phoneTab = PhoneTab.SPLIT
                            },
                            colors = navColors,
                            icon = { Icon(Icons.Rounded.VerticalSplit, contentDescription = "PDF + AI") },
                            label = { Text("PDF + AI", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                        NavigationBarItem(
                            selected = phoneTab == PhoneTab.PDF,
                            onClick = { phoneTab = PhoneTab.PDF },
                            colors = navColors,
                            icon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = strings.pdfViewer) },
                            label = { Text(strings.pdfViewer, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                        NavigationBarItem(
                            selected = phoneTab == PhoneTab.STUDY,
                            onClick = {
                                rightTab = WorkspaceRightTab.STUDY
                                phoneTab = PhoneTab.STUDY
                            },
                            colors = navColors,
                            icon = { Icon(Icons.Rounded.School, contentDescription = strings.studyStudio) },
                            label = { Text(strings.studyStudio, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                        NavigationBarItem(
                            selected = phoneTab == PhoneTab.TUTOR,
                            onClick = {
                                rightTab = WorkspaceRightTab.TUTOR
                                phoneTab = PhoneTab.TUTOR
                            },
                            colors = navColors,
                            icon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = strings.aiTutor) },
                            label = { Text(strings.aiTutor, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                        NavigationBarItem(
                            selected = phoneTab == PhoneTab.KNOWLEDGE,
                            onClick = {
                                rightTab = WorkspaceRightTab.KNOWLEDGE
                                phoneTab = PhoneTab.KNOWLEDGE
                            },
                            colors = navColors,
                            icon = { Icon(Icons.Rounded.AccountTree, contentDescription = strings.knowledgeBase) },
                            label = { Text(strings.knowledgeBase, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
            }
        }
    }

    pdfToRename?.let { file ->
        RenamePdfDialog(
            strings = strings,
            currentName = file.displayName,
            onDismiss = { pdfToRename = null },
            onConfirm = { newName ->
                onRenamePdf(file.id, newName)
                pdfToRename = null
            }
        )
    }

    if (showAiMemoryDialog) {
        AiMemorySheetDialog(
            language = language,
            globalMemory = globalAiMemory,
            activePdfFileId = selectedPdf?.id,
            activePdfFileName = selectedPdf?.displayName,
            currentPdfPageNumber = workspace.currentPageNumber,
            documentMemory = activeDocumentAiMemory,
            onUpdateGlobalMemory = onUpdateGlobalAiMemory,
            onUpdateDocumentMemory = onUpdateDocumentAiMemory,
            onAddDocumentNote = onAddDocumentMemoryNote,
            onDeleteDocumentNote = onDeleteDocumentMemoryNote,
            onDismiss = { showAiMemoryDialog = false }
        )
    }

    if (workspace.showBatchedExamSheet) {
        BatchedInteractiveExamDialog(
            isArabic = language == AppLanguage.AR,
            subjectTitle = subject.title,
            activeSession = workspace.activeBatchedExam,
            savedSessions = workspace.savedBatchedExams,
            isGeneratingBatch = workspace.isGeneratingExamBatch,
            batchError = workspace.examBatchError,
            onStartExam = onStartBatchedExam,
            onGenerateNextBatch = onGenerateNextExamBatch,
            onSelectAnswer = onSelectBatchedExamAnswer,
            onToggleFlag = onToggleBatchedExamFlag,
            onNavigateToIndex = onNavigateBatchedExamIndex,
            onSubmitExam = onSubmitBatchedExam,
            onRetestWeakTopics = onRetestWeakBatchedExamTopics,
            onResumeSavedExam = onResumeSavedBatchedExam,
            onJumpToSource = { file, page ->
                onCloseBatchedExamSheet()
                handleSourceAnchorNavigation(PdfSourceAnchor(documentName = file, pageNumber = page))
            },
            onClose = onCloseBatchedExamSheet
        )
    }
}

@Composable
private fun FilesAndChaptersSidebar(
    strings: StudyStrings,
    pdfFiles: List<PdfFileEntity>,
    selectedFileId: String?,
    knowledgeBase: KnowledgeBaseData?,
    onSelectPdf: (PdfFileEntity) -> Unit,
    onRenamePdf: (PdfFileEntity) -> Unit,
    onReplacePdf: (PdfFileEntity) -> Unit,
    onReorderPdf: (String, Boolean) -> Unit,
    onDeletePdf: (PdfFileEntity) -> Unit,
    onJumpToUnit: (String, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(ScholarRadius.md),
        border = studioHairlineBorder(0.72f),
        modifier = modifier
    ) {
        LazyColumn(
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text(
                    text = strings.filesAndChapters,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            itemsIndexed(pdfFiles, key = { _, f -> f.id }) { idx, file ->
                PdfFileRowItem(
                    file = file,
                    isSelected = file.id == selectedFileId,
                    canMoveUp = idx > 0,
                    canMoveDown = idx < pdfFiles.lastIndex,
                    strings = strings,
                    onClick = { onSelectPdf(file) },
                    onRename = { onRenamePdf(file) },
                    onReplace = { onReplacePdf(file) },
                    onMoveUp = { onReorderPdf(file.id, true) },
                    onMoveDown = { onReorderPdf(file.id, false) },
                    onDelete = { onDeletePdf(file) }
                )
            }

            if (knowledgeBase != null && knowledgeBase.units.isNotEmpty()) {
                item {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    Text(
                        text = strings.unitsAndChapters,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.Bold
                    )
                }
                itemsIndexed(knowledgeBase.units) { idx, unit ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (unit.fileName.isNotBlank()) {
                                    onJumpToUnit(unit.fileName, unit.pageNumber)
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Bookmark,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${idx + 1}. ${unit.unitTitle}",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (unit.fileName.isNotBlank()) {
                                    Text(
                                        text = "p.${unit.pageNumber}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactFilesStrip(
    strings: StudyStrings,
    pdfFiles: List<PdfFileEntity>,
    selectedFileId: String?,
    onSelectPdf: (PdfFileEntity) -> Unit,
    onRenamePdf: (PdfFileEntity) -> Unit,
    onReplacePdf: (PdfFileEntity) -> Unit,
    onReorderPdf: (String, Boolean) -> Unit,
    onDeletePdf: (PdfFileEntity) -> Unit
) {
    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        pdfFiles.forEachIndexed { idx, file ->
            PdfFileRowItem(
                file = file,
                isSelected = file.id == selectedFileId,
                canMoveUp = idx > 0,
                canMoveDown = idx < pdfFiles.lastIndex,
                strings = strings,
                onClick = { onSelectPdf(file) },
                onRename = { onRenamePdf(file) },
                onReplace = { onReplacePdf(file) },
                onMoveUp = { onReorderPdf(file.id, true) },
                onMoveDown = { onReorderPdf(file.id, false) },
                onDelete = { onDeletePdf(file) }
            )
        }
    }
}

@Composable
private fun PdfFileRowItem(
    file: PdfFileEntity,
    isSelected: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    strings: StudyStrings,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onReplace: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.PictureAsPdf,
                contentDescription = null,
                tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.displayName,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = strings.pagesCount(file.pageCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = null, modifier = Modifier.size(16.dp))
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(strings.rename) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = { menuOpen = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text(strings.replaceFile) },
                        leadingIcon = { Icon(Icons.Rounded.FindReplace, contentDescription = null) },
                        onClick = { menuOpen = false; onReplace() }
                    )
                    if (canMoveUp) {
                        DropdownMenuItem(
                            text = { Text(strings.moveUp) },
                            leadingIcon = { Icon(Icons.Rounded.ArrowUpward, contentDescription = null) },
                            onClick = { menuOpen = false; onMoveUp() }
                        )
                    }
                    if (canMoveDown) {
                        DropdownMenuItem(
                            text = { Text(strings.moveDown) },
                            leadingIcon = { Icon(Icons.Rounded.ArrowDownward, contentDescription = null) },
                            onClick = { menuOpen = false; onMoveDown() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(strings.delete, color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        }
    }
}

@Composable
private fun SubjectQuickFileSwitcherBar(
    pdfFiles: List<PdfFileEntity>,
    selectedFileId: String?,
    currentPageNumber: Int,
    showFilesSidebar: Boolean,
    language: AppLanguage,
    onToggleSidebar: () -> Unit,
    onSelectFile: (String) -> Unit
) {
    val isAr = language == AppLanguage.AR
    val selectedIndex = remember(pdfFiles, selectedFileId) {
        pdfFiles.indexOfFirst { it.id == selectedFileId }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState()

    LaunchedEffect(selectedIndex, pdfFiles.size) {
        if (pdfFiles.isNotEmpty() && selectedIndex in pdfFiles.indices) {
            listState.animateScrollToItem(selectedIndex)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag("subject_quick_file_switcher_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // 1-tap Files & Chapters sidebar toggle chip
        Surface(
            shape = RoundedCornerShape(9.dp),
            color = if (showFilesSidebar) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(
                width = if (showFilesSidebar) 1.dp else 0.5.dp,
                color = if (showFilesSidebar) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            ),
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .clickable(onClick = onToggleSidebar)
                .testTag("quick_files_sidebar_toggle")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ViewSidebar,
                    contentDescription = if (isAr) "قائمة ملفات المادة" else "Subject Files Sidebar",
                    tint = if (showFilesSidebar) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "${pdfFiles.size}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (showFilesSidebar) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (pdfFiles.size > 1) {
            val canGoPrev = selectedIndex > 0
            Surface(
                shape = CircleShape,
                color = if (canGoPrev) MaterialTheme.colorScheme.surfaceContainerHigh
                else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.5f),
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable(enabled = canGoPrev) {
                        onSelectFile(pdfFiles[selectedIndex - 1].id)
                    }
                    .testTag("quick_prev_file_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.NavigateBefore,
                        contentDescription = if (isAr) "الملف السابق" else "Previous File",
                        tint = if (canGoPrev) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        LazyRow(
            state = listState,
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            itemsIndexed(pdfFiles, key = { _, f -> f.id }) { index, file ->
                val isSelected = file.id == selectedFileId || (selectedFileId == null && index == 0)
                val cleanName = remember(file.displayName) {
                    file.displayName
                        .removeSuffix(".pdf")
                        .removeSuffix(".PDF")
                        .removeSuffix(".docx")
                        .removeSuffix(".pptx")
                }
                val pageBadge = if (isSelected) {
                    "$currentPageNumber/${file.pageCount.coerceAtLeast(1)}"
                } else {
                    if (isAr) "${file.pageCount}ص" else "${file.pageCount}p"
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        width = if (isSelected) 1.2.dp else 0.5.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectFile(file.id) }
                        .testTag("quick_file_tab_$index")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PictureAsPdf,
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "${index + 1}. $cleanName",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 175.dp)
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                        ) {
                            Text(
                                text = pageBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }
        }

        if (pdfFiles.size > 1) {
            val canGoNext = selectedIndex < pdfFiles.lastIndex
            Surface(
                shape = CircleShape,
                color = if (canGoNext) MaterialTheme.colorScheme.surfaceContainerHigh
                else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.5f),
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable(enabled = canGoNext) {
                        onSelectFile(pdfFiles[selectedIndex + 1].id)
                    }
                    .testTag("quick_next_file_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.NavigateNext,
                        contentDescription = if (isAr) "الملف التالي" else "Next File",
                        tint = if (canGoNext) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

