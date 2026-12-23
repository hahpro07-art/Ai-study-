package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.data.ai.KnowledgeBaseData
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfStorageManager
import com.example.data.remote.StudyMode
import com.example.domain.assistant.AssistantSmartActionKind
import com.example.domain.assistant.StructuredQaItem
import com.example.domain.rag.PdfSourceAnchor
import com.example.ui.components.AiActionableErrorCard
import com.example.ui.components.AiTutorPane
import com.example.ui.components.isInfoBannerMessage
import com.example.ui.components.BatchedInteractiveExamDialog
import com.example.ui.components.DocumentPipelineStatusStrip
import com.example.ui.components.IngestionProgressCard
import com.example.ui.components.KnowledgeBasePane
import com.example.ui.components.PdfSplitWorkspace
import com.example.ui.components.PdfViewerPane
import com.example.ui.components.StudyModesPane
import com.example.ui.components.WorkspaceSplitDisplayMode
import com.example.ui.screens.workspace.WorkspaceAssistantTabs
import com.example.ui.screens.workspace.WorkspaceBottomNavBar
import com.example.ui.screens.workspace.WorkspaceChromeActions
import com.example.ui.screens.workspace.WorkspaceDataBundle
import com.example.ui.screens.workspace.WorkspaceDestination
import com.example.ui.screens.workspace.WorkspaceDocumentActions
import com.example.ui.screens.workspace.WorkspaceFilesBottomSheet
import com.example.ui.screens.workspace.WorkspaceFilesSidebar
import com.example.ui.screens.workspace.WorkspaceKnowledgeActions
import com.example.ui.screens.workspace.WorkspaceModalHost
import com.example.ui.screens.workspace.WorkspacePhoneAssistantHeader
import com.example.ui.screens.workspace.WorkspaceStudyActions
import com.example.ui.screens.workspace.WorkspaceTutorActions
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder
import java.io.File

/**
 * Modular, calm Subject Workspace orchestrator built around four canonical destinations:
 * Document · Study · Tutor · Knowledge.
 *
 * State and callbacks are grouped into cohesive @Immutable bundles backed directly by the
 * single ViewModel source of truth. Phones use a crisp 4-destination NavigationBar;
 * tablets and landscape windows use an adaptive split layout with a 3-tab assistant pane.
 */
@Composable
fun SubjectWorkspaceScreen(
    data: WorkspaceDataBundle,
    documentActions: WorkspaceDocumentActions,
    studyActions: WorkspaceStudyActions,
    tutorActions: WorkspaceTutorActions,
    knowledgeActions: WorkspaceKnowledgeActions,
    chromeActions: WorkspaceChromeActions
) {
    val workspace = data.workspace
    val strings = data.strings
    val language = data.language
    val isArabic = language == AppLanguage.AR

    var isPdfFullscreen by rememberSaveable { mutableStateOf(false) }
    var showFilesDrawer by rememberSaveable { mutableStateOf(false) }
    var showAiMemoryDialog by rememberSaveable { mutableStateOf(false) }
    var showNotebookDialog by rememberSaveable { mutableStateOf(false) }
    var showWhiteboardDialog by rememberSaveable { mutableStateOf(false) }
    var pdfToRename by remember { mutableStateOf<PdfFileEntity?>(null) }

    var phoneDestination by rememberSaveable { mutableStateOf(WorkspaceDestination.DOCUMENT) }
    var assistantTab by rememberSaveable { mutableStateOf(WorkspaceDestination.STUDY) }

    var splitDisplayMode by rememberSaveable { mutableStateOf(data.initialSplitDisplayMode) }
    var splitRatio by rememberSaveable {
        mutableFloatStateOf(data.initialSplitRatio.coerceIn(0.25f, 0.75f))
    }
    var isSplitResizing by remember { mutableStateOf(false) }

    LaunchedEffect(data.initialSplitDisplayMode) {
        splitDisplayMode = data.initialSplitDisplayMode
    }
    LaunchedEffect(data.initialSplitRatio) {
        splitRatio = data.initialSplitRatio.coerceIn(0.25f, 0.75f)
    }

    val hostView = LocalView.current
    androidx.compose.runtime.DisposableEffect(hostView, data.keepScreenOn) {
        if (data.keepScreenOn) {
            hostView.keepScreenOn = true
        }
        onDispose {
            if (data.keepScreenOn) {
                hostView.keepScreenOn = false
            }
        }
    }

    BackHandler {
        when {
            showFilesDrawer -> showFilesDrawer = false
            isPdfFullscreen -> isPdfFullscreen = false
            else -> chromeActions.onBack()
        }
    }

    val updateSplitMode: (WorkspaceSplitDisplayMode, Float?) -> Unit = { mode, customRatio ->
        splitDisplayMode = mode
        val nextRatio = (customRatio ?: splitRatio).coerceIn(0.25f, 0.75f)
        splitRatio = nextRatio
        chromeActions.onPersistSplitLayout(mode, nextRatio)
    }
    val commitSplitRatio: (Float) -> Unit = { finalRatio ->
        val clamped = finalRatio.coerceIn(0.25f, 0.75f)
        splitRatio = clamped
        chromeActions.onPersistSplitLayout(splitDisplayMode, clamped)
    }

    val hasActiveAiMemory = remember(data.globalAiMemory, data.activeDocumentAiMemory) {
        val global = data.globalAiMemory
        val doc = data.activeDocumentAiMemory
        (global.globalMemoryEnabled && global.globalInstructions.isNotBlank()) ||
            (global.documentMemoryEnabled && doc?.isEnabled == true && doc.documentInstructions.isNotBlank()) ||
            (global.customNotesEnabled && doc?.isEnabled == true && doc.customNotes.isNotEmpty())
    }

    val knowledgeBase = remember(data.artifacts) {
        data.artifacts.firstOrNull { it.mode == "KNOWLEDGE_BASE" }
            ?.content
            ?.let { KnowledgeBaseData.fromJsonString(it) }
    }
    val selectedPdf = remember(data.pdfFiles, workspace.selectedPdfFileId) {
        data.pdfFiles.firstOrNull { it.id == workspace.selectedPdfFileId } ?: data.pdfFiles.firstOrNull()
    }
    val localContext = LocalContext.current
    val selectedPdfLocalFile = remember(selectedPdf?.id, selectedPdf?.localPath) {
        PdfStorageManager.resolveLocalPdfFile(localContext, selectedPdf)
            ?: selectedPdf?.localPath?.takeIf { it.isNotBlank() }?.let { File(it) }
    }
    val pdfPagesForSelectedFile = remember(data.pdfPages, selectedPdf?.id) {
        val fid = selectedPdf?.id.orEmpty()
        if (fid.isBlank()) emptyList() else data.pdfPages.filter { it.pdfFileId == fid }
    }
    val totalPagesForSelectedPdf = (selectedPdf?.pageCount ?: 1).coerceAtLeast(1)

    val navigateToSourceAnchor: (PdfSourceAnchor) -> Unit = { anchor ->
        if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_AI) {
            splitDisplayMode = WorkspaceSplitDisplayMode.SPLIT
        }
        phoneDestination = WorkspaceDestination.DOCUMENT
        documentActions.onNavigateToSourceAnchor(anchor)
    }

    val openTutorAndExplainPage: () -> Unit = {
        val fileLabel = selectedPdf?.displayName.orEmpty()
        val pageNum = workspace.currentPageNumber
        val pageExcerpt = workspace.currentPageEntity?.extractedText.orEmpty().take(550)
        tutorActions.onSetSelectedSnippet(pageExcerpt)
        assistantTab = WorkspaceDestination.TUTOR
        phoneDestination = WorkspaceDestination.TUTOR
        if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF) {
            splitDisplayMode = WorkspaceSplitDisplayMode.SPLIT
        }
        val prompt = if (isArabic) {
            "اشرح محتوى الصفحة $pageNum من ملف $fileLabel بالتفصيل الأكاديمي المنهجي."
        } else {
            "Explain the content of page $pageNum of $fileLabel in structured academic detail."
        }
        tutorActions.onSendTutorQuestion(prompt)
    }

    val openTutorAndExplainSnippet: (String) -> Unit = { snippet ->
        tutorActions.onSetSelectedSnippet(snippet)
        assistantTab = WorkspaceDestination.TUTOR
        phoneDestination = WorkspaceDestination.TUTOR
        if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF) {
            splitDisplayMode = WorkspaceSplitDisplayMode.SPLIT
        }
        val prompt = if (isArabic) {
            "اشرح هذا الجزء المحدد من الصفحة ${workspace.currentPageNumber} بالتفصيل مع التوضيح:"
        } else {
            "Explain this selected excerpt from page ${workspace.currentPageNumber} in detail:"
        }
        tutorActions.onSendTutorQuestion(prompt)
    }

    val documentPanel: @Composable (Modifier) -> Unit = { panelModifier ->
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
            pdfPageRenderer = data.pdfPageRenderer,
            allDocumentPages = pdfPagesForSelectedFile,
            fileAnnotations = data.fileAnnotations,
            toolSettingsMap = data.penToolSettingsMap,
            handwritingSettings = data.handwritingSettings,
            canUndoAnnotation = data.canUndoAnnotation,
            canRedoAnnotation = data.canRedoAnnotation,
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
                documentActions.onPageChange((workspace.currentPageNumber - 1).coerceAtLeast(1))
            },
            onNextPage = {
                documentActions.onPageChange((workspace.currentPageNumber + 1).coerceAtMost(totalPagesForSelectedPdf))
            },
            onSelectPage = documentActions.onPageChange,
            onVisiblePageScrolled = documentActions.onVisiblePageScrolled,
            onReadingViewportChanged = documentActions.onReadingViewportChanged,
            onFlushReadingPositions = documentActions.onFlushReadingPositions,
            onExplainThisPage = openTutorAndExplainPage,
            onCompareSelectedSnippet = { selectedText, fileName, pageNumber ->
                assistantTab = WorkspaceDestination.TUTOR
                phoneDestination = WorkspaceDestination.TUTOR
                if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF) {
                    splitDisplayMode = WorkspaceSplitDisplayMode.SPLIT
                }
                tutorActions.onCompareSelectedSnippet(selectedText, fileName, pageNumber)
            },
            onExplainSelectedSnippet = openTutorAndExplainSnippet,
            onAnalyzePageOcr = documentActions.onRunPageOcr,
            onAddAnnotation = documentActions.onAddAnnotation,
            onUpdateAnnotation = documentActions.onUpdateAnnotation,
            onDeleteAnnotations = documentActions.onDeleteAnnotations,
            onReplaceAnnotations = documentActions.onReplaceAnnotations,
            onClearPageAnnotations = documentActions.onClearPageAnnotations,
            onUpdateToolSettings = documentActions.onUpdatePenToolSettings,
            onUpdateHandwritingSettings = documentActions.onUpdateHandwritingSettings,
            onUndoAnnotation = documentActions.onUndoAnnotation,
            onRedoAnnotation = documentActions.onRedoAnnotation,
            onRunSelectionAiAction = documentActions.onRunSelectionAiAction,
            onDismissSelectionAiResult = documentActions.onDismissSelectionAiResult,
            onSaveExtractedSelectionNote = documentActions.onSaveExtractedSelectionNote,
            onExportAnnotatedPdf = documentActions.onExportAnnotatedPdf,
            onDismissSourceHighlight = documentActions.onDismissSourceHighlight,
            onReturnToPreviousPosition = documentActions.onReturnToPreviousPdfPosition,
            customPenPresets = data.customPenPresets,
            favoritePenColors = data.favoritePenColors,
            isFullscreen = isPdfFullscreen,
            onToggleFullscreen = { isPdfFullscreen = !isPdfFullscreen },
            onSaveCustomPenPreset = documentActions.onSaveCustomPenPreset,
            onDeleteCustomPenPreset = documentActions.onDeleteCustomPenPreset,
            onToggleFavoritePenColor = documentActions.onToggleFavoritePenColor,
            penFloatingCorner = data.pdfPenFloatingCorner,
            undoRedoFloatingCorner = data.pdfUndoRedoFloatingCorner,
            onPenFloatingCornerChanged = documentActions.onPdfPenFloatingCornerChanged,
            onUndoRedoFloatingCornerChanged = documentActions.onPdfUndoRedoFloatingCornerChanged,
            isSplitResizing = isSplitResizing,
            onProgrammaticNavigationSettled = documentActions.onProgrammaticNavigationSettled,
            onLayoutResizeAnchorLock = documentActions.onLayoutResizeAnchorLock,
            onStylusWritingStateChanged = documentActions.onStylusWritingStateChanged,
            missingKnowledgeBasePages = selectedPdf?.id?.let {
                data.documentIntelligenceState.missingPagesByDocumentId[it]
            }.orEmpty(),
            isAddingPagesToKnowledgeBase = data.documentIntelligenceState.isAddingPagesIncrementally,
            onAddPagesToKnowledgeBase = { pages, generateExplanation ->
                selectedPdf?.id?.let { fid ->
                    documentActions.onAddPagesIncrementallyToKnowledgeBase(fid, pages, generateExplanation)
                }
            },
            subjectTitle = data.subject.title,
            workspaceFiles = data.pdfFiles,
            onBack = chromeActions.onBack,
            onSelectWorkspaceFile = { fileId -> documentActions.onSelectPdf(fileId, null) },
            onToggleFilesDrawer = { showFilesDrawer = !showFilesDrawer },
            onCreateQuickNote = documentActions.onCreateQuickNote,
            onOpenWhiteboardCreator = { showWhiteboardDialog = true },
            onOpenNotebookCreator = { showNotebookDialog = true },
            onImportImages = documentActions.onImportImages,
            onImportPdfOnly = documentActions.onImportPdfOnly,
            onImportOfficeOrEpub = documentActions.onImportOfficeOrEpub,
            showWorkspaceSplitControls = true,
            splitDisplayMode = splitDisplayMode,
            splitRatio = splitRatio,
            onSelectSplitMode = updateSplitMode,
            keepScreenOn = data.keepScreenOn,
            onToggleKeepScreenOn = chromeActions.onToggleKeepScreenOn,
            onOpenBatchedExam = chromeActions.onOpenBatchedExamSheet,
            modifier = panelModifier
        )
    }

    val assistantContent: @Composable (WorkspaceDestination, Modifier) -> Unit = { target, contentModifier ->
        when (target) {
            WorkspaceDestination.STUDY -> StudyModesPane(
                strings = strings,
                language = language,
                isOnline = data.isOnline,
                activeMode = workspace.activeStudyMode,
                selectedModel = data.selectedModel,
                pdfFiles = data.pdfFiles,
                pdfPages = data.pdfPages,
                pdfChunks = data.pdfChunks,
                scopeFileId = workspace.scopeFileId,
                artifacts = data.artifacts,
                flashcards = data.flashcards,
                quizResults = data.quizResults,
                activeQuiz = workspace.activeQuiz,
                whiteboardTurns = workspace.whiteboardTurns,
                isProfessorEvaluating = workspace.isProfessorEvaluating,
                whiteboardFeedbackError = workspace.whiteboardFeedbackError,
                latestProfessorReplyEventId = workspace.latestProfessorReplyEventId,
                autonomousTutorState = data.autonomousTutorState,
                streamingText = workspace.streamingStudyText,
                isGenerating = workspace.isGeneratingStudy,
                errorMessage = workspace.studyError,
                availableTopics = data.documentIntelligenceState.knowledgeTopics,
                selectedStudyTopicIds = workspace.selectedStudyTopicIds,
                wholeStudyProgress = workspace.wholeStudyProgress,
                wholeStudyPartialResumeAvailable = workspace.wholeStudyPartialResumeAvailable,
                onToggleStudyTopicSelection = studyActions.onToggleStudyTopicSelection,
                onClearStudyTopicSelection = studyActions.onClearStudyTopicSelection,
                onOpenAiEngineClick = chromeActions.onOpenAiEngineClick,
                onSelectMode = studyActions.onSelectStudyMode,
                onSelectScopeFile = studyActions.onSelectScopeFile,
                onGenerateMode = studyActions.onGenerateStudyMode,
                onSubmitWhiteboardTurn = studyActions.onSubmitWhiteboardTurn,
                onConsumeLatestProfessorReplyEvent = studyActions.onConsumeLatestProfessorReplyEvent,
                onBuildAutonomousSyllabus = studyActions.onBuildAutonomousSyllabus,
                onRunRemainingOcr = studyActions.onRunRemainingOcr,
                onSelectAutonomousTopic = studyActions.onSelectAutonomousTopic,
                onUpdateAutonomousTopicStatus = studyActions.onUpdateAutonomousTopicStatus,
                onSelectAutonomousTeachingStyle = studyActions.onSelectAutonomousTeachingStyle,
                onRequestNextAutonomousTurn = studyActions.onRequestNextAutonomousTurn,
                onResumeFromInterrupt = studyActions.onResumeFromInterrupt,
                onConsumeAutonomousTurnEvent = studyActions.onConsumeAutonomousTurnEvent,
                onTurnPresentationFinished = studyActions.onTurnPresentationFinished,
                onToggleAutonomousAutopilot = studyActions.onToggleAutonomousAutopilot,
                onToggleAutonomousVoiceAutoListen = studyActions.onToggleAutonomousVoiceAutoListen,
                onToggleAutonomousLessonPause = studyActions.onToggleAutonomousLessonPause,
                onConsumeAutoListenTrigger = studyActions.onConsumeAutoListenTrigger,
                onListeningStateChanged = studyActions.onListeningStateChanged,
                onRetryScientificImage = studyActions.onRetryScientificImage,
                onClearSmartboard = studyActions.onClearSmartboard,
                onLoadSourcePageBitmap = studyActions.onLoadSourcePageBitmap,
                onSynthesizeCloudSpeech = studyActions.onSynthesizeCloudSpeech,
                onSelectQuizAnswer = studyActions.onSelectQuizAnswer,
                onSubmitQuiz = studyActions.onSubmitQuiz,
                onResetQuiz = studyActions.onResetQuiz,
                onToggleFlashcardMastery = studyActions.onToggleFlashcardMastery,
                onJumpToCitation = { file, page ->
                    navigateToSourceAnchor(PdfSourceAnchor(documentName = file, pageNumber = page))
                },
                onNavigateToSourceAnchor = navigateToSourceAnchor,
                classroomActions = studyActions.classroomActions,
                modifier = contentModifier
            )

            WorkspaceDestination.TUTOR -> Column(modifier = contentModifier.fillMaxSize()) {
                val activeSnapshot = selectedPdf?.id?.let { id ->
                    data.pipelineSnapshots.firstOrNull { it.documentId == id }
                }
                DocumentPipelineStatusStrip(
                    snapshot = activeSnapshot,
                    isArabic = isArabic
                )
                AiTutorPane(
                    strings = strings,
                    language = language,
                    teachingStyle = workspace.tutorTeachingStyle,
                    onSelectTeachingStyle = tutorActions.onSelectTutorStyle,
                    pdfFiles = data.pdfFiles,
                    pdfPages = data.pdfPages,
                    pdfChunks = data.pdfChunks,
                    activePdfFile = selectedPdf,
                    currentPdfPageNumber = workspace.currentPageNumber,
                    scopeFileId = workspace.scopeFileId,
                    selectedSnippet = workspace.selectedSnippet,
                    messages = data.chatMessages,
                    streamingReply = workspace.streamingTutorReply,
                    isResponding = workspace.isTutorResponding,
                    errorMessage = workspace.tutorError,
                    onSelectScopeFile = studyActions.onSelectScopeFile,
                    onClearSnippet = { tutorActions.onSetSelectedSnippet("") },
                    onSendQuestion = tutorActions.onSendTutorQuestion,
                    onAskAboutVisiblePdfPage = openTutorAndExplainPage,
                    onJumpToCitation = { file, page ->
                        navigateToSourceAnchor(PdfSourceAnchor(documentName = file, pageNumber = page))
                    },
                    onNavigateToSourceAnchor = navigateToSourceAnchor,
                    onOpenAiEngineClick = chromeActions.onOpenAiEngineClick,
                    onRetryLastQuestion = tutorActions.onRetryTutorQuestion,
                    onClearChat = tutorActions.onClearTutorChat,
                    hasActiveAiMemory = hasActiveAiMemory,
                    onOpenAiMemoryClick = null,
                    conversations = data.conversations,
                    activeConversationId = data.activeConversationId,
                    hasOlderMessages = data.hasOlderConversationMessages,
                    onSelectConversation = tutorActions.onSelectConversation,
                    onNewConversation = tutorActions.onNewConversation,
                    onRenameConversation = tutorActions.onRenameConversation,
                    onTogglePinConversation = tutorActions.onTogglePinConversation,
                    onDeleteConversation = tutorActions.onDeleteConversation,
                    onLoadOlderMessages = tutorActions.onLoadOlderMessages,
                    structuredResponsesByMsgKey = workspace.centralAssistantResponsesByMsgKey,
                    onSaveQaAsFlashcard = tutorActions.onSaveQaAsFlashcard,
                    onSmartAction = { action, resp ->
                        when (action) {
                            AssistantSmartActionKind.OPEN_WHITEBOARD -> {
                                studyActions.onSelectStudyMode(StudyMode.WHITEBOARD)
                                assistantTab = WorkspaceDestination.STUDY
                                phoneDestination = WorkspaceDestination.STUDY
                            }
                            AssistantSmartActionKind.OPEN_3D_SCENE -> {
                                studyActions.onSelectStudyMode(StudyMode.EXPLAIN_3D)
                                assistantTab = WorkspaceDestination.STUDY
                                phoneDestination = WorkspaceDestination.STUDY
                            }
                            AssistantSmartActionKind.OPEN_AUTONOMOUS_TUTOR -> {
                                if (data.autonomousTutorState.syllabusTopics.isEmpty()) {
                                    studyActions.onBuildAutonomousSyllabus()
                                }
                                studyActions.onSelectStudyMode(StudyMode.WHITEBOARD)
                                assistantTab = WorkspaceDestination.STUDY
                                phoneDestination = WorkspaceDestination.STUDY
                            }
                            AssistantSmartActionKind.START_INTERACTIVE_EXAM -> {
                                val reqCount = resp.requestedExamQuestionCount
                                if (reqCount != null && reqCount >= 10) {
                                    chromeActions.onStartBatchedExam(reqCount)
                                } else {
                                    chromeActions.onOpenBatchedExamSheet()
                                }
                            }
                            AssistantSmartActionKind.OPEN_SOURCE_PAGE -> {
                                resp.citations.firstOrNull()?.let { c ->
                                    navigateToSourceAnchor(
                                        PdfSourceAnchor(documentName = c.fileName, pageNumber = c.pageNumber)
                                    )
                                }
                            }
                            AssistantSmartActionKind.SAVE_AS_FLASHCARD -> {
                                val firstQa = resp.qaItems.firstOrNull()
                                if (firstQa != null) {
                                    tutorActions.onSaveQaAsFlashcard(firstQa)
                                } else {
                                    val cite = resp.citations.firstOrNull()
                                    tutorActions.onSaveQaAsFlashcard(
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

            WorkspaceDestination.KNOWLEDGE,
            WorkspaceDestination.DOCUMENT -> KnowledgeBasePane(
                strings = strings,
                knowledgeBase = knowledgeBase,
                isBuilding = workspace.isBuildingKnowledgeBase,
                errorMessage = workspace.knowledgeBaseError,
                hasFiles = data.pdfFiles.isNotEmpty(),
                onBuildClick = knowledgeActions.onBuildKnowledgeBase,
                onJumpToCitation = { file, page ->
                    navigateToSourceAnchor(PdfSourceAnchor(documentName = file, pageNumber = page))
                },
                pdfFiles = data.pdfFiles,
                pdfPages = data.pdfPages,
                pdfChunks = data.pdfChunks,
                onNavigateToSourceAnchor = navigateToSourceAnchor,
                language = language,
                onOpenAiEngineClick = chromeActions.onOpenAiEngineClick,
                documentIntelligenceState = data.documentIntelligenceState,
                selectedPdfFileId = workspace.selectedPdfFileId,
                currentPageNumber = workspace.currentPageNumber,
                isRunningOcr = data.autonomousTutorState.isRunningRemainingOcr || workspace.isRunningPageOcr,
                onBuildOrResumeKnowledgeMap = knowledgeActions.onBuildOrResumeKnowledgeMap,
                onCancelKnowledgeMapIndexing = knowledgeActions.onCancelKnowledgeMapIndexing,
                onCancelTopicTeaching = knowledgeActions.onCancelTopicTeaching,
                onTeachTopicDeeply = knowledgeActions.onTeachTopicDeeply,
                onTeachAllFileTopics = knowledgeActions.onTeachAllFileTopics,
                onGenerateOrOpenDocumentSummary = knowledgeActions.onGenerateOrOpenDocumentSummary,
                onExplainPageCompletely = knowledgeActions.onExplainPageCompletely,
                onOpenCachedExplanation = knowledgeActions.onOpenCachedExplanation,
                onDismissActiveExplanation = knowledgeActions.onDismissActiveExplanation,
                onToggleExternalKnowledge = knowledgeActions.onToggleExternalKnowledge,
                onRunRemainingOcr = studyActions.onRunRemainingOcr,
                onAddMissingPagesIncrementally = { docId, missingPages ->
                    documentActions.onAddPagesIncrementallyToKnowledgeBase(docId, missingPages, false)
                },
                deepTeachingReaderActions = knowledgeActions.deepTeachingReaderActions,
                onSelectPdfFile = { fileId -> documentActions.onSelectPdf(fileId, null) },
                onSelectExplanationVersion = knowledgeActions.onSelectExplanationVersion,
                onReexplainTopic = knowledgeActions.onReexplainTopic,
                modifier = contentModifier
            )
        }
    }

    // Auto-dismiss harmless info confirmations so they don't linger on screen
    LaunchedEffect(workspace.statusBannerMessage) {
        val msg = workspace.statusBannerMessage
        if (!msg.isNullOrBlank() && isInfoBannerMessage(msg.lowercase())) {
            kotlinx.coroutines.delay(3500L)
            chromeActions.onDismissBanner()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideWorkspace = maxWidth >= 720.dp || maxWidth > maxHeight

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(top = 2.dp, bottom = 2.dp)
        ) {
            if (workspace.ingestionProgress != null) {
                IngestionProgressCard(
                    strings = strings,
                    progress = workspace.ingestionProgress,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            when {
                isPdfFullscreen -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        documentPanel(Modifier.fillMaxSize())
                    }
                }

                isWideWorkspace -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        PdfSplitWorkspace(
                            splitDisplayMode = splitDisplayMode,
                            splitRatio = splitRatio,
                            onSplitDisplayModeChange = { updateSplitMode(it, null) },
                            onSplitRatioChange = { splitRatio = it.coerceIn(0.25f, 0.75f) },
                            onSplitRatioCommit = commitSplitRatio,
                            pdfPanelContent = documentPanel,
                            aiPanelContent = { aiModifier ->
                                Surface(
                                    color = MaterialTheme.colorScheme.background,
                                    shape = RoundedCornerShape(ScholarRadius.md),
                                    border = studioHairlineBorder(0.45f),
                                    modifier = aiModifier
                                ) {
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        WorkspaceAssistantTabs(
                                            activeDestination = assistantTab,
                                            strings = strings,
                                            onSelectDestination = { assistantTab = it },
                                            language = language,
                                            backgroundTasks = data.backgroundTasks,
                                            showBackAndFilesControls = splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_AI,
                                            keepScreenOn = data.keepScreenOn,
                                            hasActiveAiMemory = hasActiveAiMemory,
                                            selectedModel = data.selectedModel,
                                            aiUsageStats = data.aiUsageStats,
                                            splitDisplayMode = splitDisplayMode,
                                            splitRatio = splitRatio,
                                            onBack = chromeActions.onBack,
                                            onToggleFilesDrawer = { showFilesDrawer = !showFilesDrawer },
                                            onOpenTaskCenter = chromeActions.onOpenTaskCenterClick,
                                            onCreateQuickNote = documentActions.onCreateQuickNote,
                                            onOpenWhiteboardCreator = { showWhiteboardDialog = true },
                                            onOpenNotebookCreator = { showNotebookDialog = true },
                                            onImportImages = documentActions.onImportImages,
                                            onImportPdfOnly = documentActions.onImportPdfOnly,
                                            onImportOfficeOrEpub = documentActions.onImportOfficeOrEpub,
                                            onToggleKeepScreenOn = chromeActions.onToggleKeepScreenOn,
                                            onSelectSplitMode = updateSplitMode,
                                            onOpenBatchedExam = chromeActions.onOpenBatchedExamSheet,
                                            onOpenAiMemory = { showAiMemoryDialog = true },
                                            onOpenAiEngine = chromeActions.onOpenAiEngineClick,
                                            isExportingAnnotatedPdf = workspace.isExportingAnnotatedPdf,
                                            onExportAnnotatedPdf = documentActions.onExportAnnotatedPdf
                                        )
                                        Box(modifier = Modifier.weight(1f)) {
                                            assistantContent(assistantTab, Modifier.fillMaxSize())
                                        }
                                    }
                                }
                            },
                            showTopControlBar = false,
                            onResizingChanged = { resizing ->
                                isSplitResizing = resizing
                                documentActions.onLayoutResizeAnchorLock(resizing)
                            },
                            modifier = Modifier.fillMaxSize()
                        )

                        androidx.compose.animation.AnimatedVisibility(
                            visible = showFilesDrawer,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.28f))
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) { showFilesDrawer = false }
                                )
                                Surface(
                                    shape = RoundedCornerShape(ScholarRadius.md),
                                    color = MaterialTheme.colorScheme.surface,
                                    shadowElevation = 8.dp,
                                    border = BorderStroke(0.75.dp, MaterialTheme.scholarColors.hairlineBorder),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .width(284.dp)
                                        .fillMaxHeight()
                                        .padding(4.dp)
                                ) {
                                    WorkspaceFilesSidebar(
                                        strings = strings,
                                        language = language,
                                        pdfFiles = data.pdfFiles,
                                        selectedFileId = selectedPdf?.id,
                                        knowledgeBase = knowledgeBase,
                                        onSelectPdf = {
                                            documentActions.onSelectPdf(it.id, null)
                                            showFilesDrawer = false
                                        },
                                        onImportClick = documentActions.onUploadPdfs,
                                        onRenamePdf = { pdfToRename = it },
                                        onReplacePdf = documentActions.onReplacePdf,
                                        onReorderPdf = documentActions.onReorderPdf,
                                        onReorderPdfList = documentActions.onReorderPdfList,
                                        onDeletePdf = documentActions.onDeletePdf,
                                        onJumpToUnit = { fileName, page ->
                                            showFilesDrawer = false
                                            navigateToSourceAnchor(
                                                PdfSourceAnchor(documentName = fileName, pageNumber = page)
                                            )
                                        },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }
                }

                else -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(
                                horizontal = if (phoneDestination == WorkspaceDestination.DOCUMENT) 4.dp else 8.dp,
                                vertical = 4.dp
                            )
                    ) {
                        if (phoneDestination == WorkspaceDestination.DOCUMENT) {
                            documentPanel(Modifier.fillMaxSize())
                        } else {
                            Surface(
                                color = MaterialTheme.colorScheme.background,
                                shape = RoundedCornerShape(ScholarRadius.md),
                                border = studioHairlineBorder(0.5f),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    WorkspacePhoneAssistantHeader(
                                        subjectTitle = data.subject.title,
                                        selectedPdf = selectedPdf,
                                        pdfFiles = data.pdfFiles,
                                        language = language,
                                        keepScreenOn = data.keepScreenOn,
                                        hasActiveAiMemory = hasActiveAiMemory,
                                        selectedModel = data.selectedModel,
                                        aiUsageStats = data.aiUsageStats,
                                        backgroundTasks = data.backgroundTasks,
                                        onBack = chromeActions.onBack,
                                        onToggleFilesDrawer = { showFilesDrawer = !showFilesDrawer },
                                        onOpenTaskCenter = chromeActions.onOpenTaskCenterClick,
                                        onCreateQuickNote = documentActions.onCreateQuickNote,
                                        onOpenWhiteboardCreator = { showWhiteboardDialog = true },
                                        onOpenNotebookCreator = { showNotebookDialog = true },
                                        onImportImages = documentActions.onImportImages,
                                        onImportPdfOnly = documentActions.onImportPdfOnly,
                                        onImportOfficeOrEpub = documentActions.onImportOfficeOrEpub,
                                        onToggleKeepScreenOn = chromeActions.onToggleKeepScreenOn,
                                        onOpenBatchedExam = chromeActions.onOpenBatchedExamSheet,
                                        onOpenAiMemory = { showAiMemoryDialog = true },
                                        onOpenAiEngine = chromeActions.onOpenAiEngineClick,
                                        isExportingAnnotatedPdf = workspace.isExportingAnnotatedPdf,
                                        onExportAnnotatedPdf = documentActions.onExportAnnotatedPdf
                                    )
                                    Box(modifier = Modifier.weight(1f)) {
                                        assistantContent(phoneDestination, Modifier.fillMaxSize())
                                    }
                                }
                            }
                        }
                    }

                    WorkspaceBottomNavBar(
                        activeDestination = phoneDestination,
                        strings = strings,
                        onSelectDestination = { dest ->
                            phoneDestination = dest
                            if (dest != WorkspaceDestination.DOCUMENT) {
                                assistantTab = dest
                            }
                        }
                    )
                }
            }
        }

        if (!isWideWorkspace && showFilesDrawer) {
            WorkspaceFilesBottomSheet(
                strings = strings,
                language = language,
                pdfFiles = data.pdfFiles,
                selectedFileId = selectedPdf?.id,
                knowledgeBase = knowledgeBase,
                onDismiss = { showFilesDrawer = false },
                onSelectPdf = { documentActions.onSelectPdf(it.id, null) },
                onImportClick = documentActions.onUploadPdfs,
                onRenamePdf = { pdfToRename = it },
                onReplacePdf = documentActions.onReplacePdf,
                onReorderPdf = documentActions.onReorderPdf,
                onReorderPdfList = documentActions.onReorderPdfList,
                onDeletePdf = documentActions.onDeletePdf,
                onJumpToUnit = { fileName, page ->
                    navigateToSourceAnchor(
                        PdfSourceAnchor(documentName = fileName, pageNumber = page)
                    )
                }
            )
        }
        // Floating compact warning/error/offline pills overlay (zero layout shift!)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AnimatedVisibility(
                visible = !data.isOnline,
                enter = fadeIn() + slideInVertically { -it / 2 },
                exit = fadeOut() + slideOutVertically { -it / 2 }
            ) {
                Surface(
                    color = MaterialTheme.scholarColors.warningContainer.copy(alpha = 0.95f),
                    shape = RoundedCornerShape(ScholarRadius.pill),
                    shadowElevation = 4.dp,
                    border = BorderStroke(0.75.dp, MaterialTheme.scholarColors.warning.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.scholarColors.onWarningContainer,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            strings.offlineBanner,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.scholarColors.onWarningContainer,
                            maxLines = 1
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = !workspace.statusBannerMessage.isNullOrBlank(),
                enter = fadeIn() + slideInVertically { -it / 2 },
                exit = fadeOut() + slideOutVertically { -it / 2 }
            ) {
                workspace.statusBannerMessage?.takeIf { it.isNotBlank() }?.let { bannerText ->
                    AiActionableErrorCard(
                        message = bannerText,
                        language = language,
                        onOpenAiEngineClick = chromeActions.onOpenAiEngineClick,
                        onDismiss = chromeActions.onDismissBanner
                    )
                }
            }
        }
    }

    WorkspaceModalHost(
        strings = strings,
        language = language,
        pdfToRename = pdfToRename,
        showAiMemoryDialog = showAiMemoryDialog,
        showNotebookDialog = showNotebookDialog,
        showWhiteboardDialog = showWhiteboardDialog,
        selectedPdf = selectedPdf,
        currentPageNumber = workspace.currentPageNumber,
        globalAiMemory = data.globalAiMemory,
        activeDocumentAiMemory = data.activeDocumentAiMemory,
        onDismissRename = { pdfToRename = null },
        onConfirmRename = { file, newName ->
            documentActions.onRenamePdf(file.id, newName)
            pdfToRename = null
        },
        onDismissAiMemory = { showAiMemoryDialog = false },
        onUpdateGlobalAiMemory = chromeActions.onUpdateGlobalAiMemory,
        onUpdateDocumentAiMemory = chromeActions.onUpdateDocumentAiMemory,
        onAddDocumentMemoryNote = chromeActions.onAddDocumentMemoryNote,
        onDeleteDocumentMemoryNote = chromeActions.onDeleteDocumentMemoryNote,
        onDismissNotebookDialog = { showNotebookDialog = false },
        onConfirmNotebook = { title, template, color, pageCount ->
            showNotebookDialog = false
            documentActions.onCreateNotebook(title, template, color, pageCount)
        },
        onDismissWhiteboardDialog = { showWhiteboardDialog = false },
        onConfirmWhiteboard = { title, template, color ->
            showWhiteboardDialog = false
            documentActions.onCreateWhiteboard(title, template, color)
        }
    )

    if (workspace.showBatchedExamSheet) {
        BatchedInteractiveExamDialog(
            isArabic = isArabic,
            subjectTitle = data.subject.title,
            activeSession = workspace.activeBatchedExam,
            savedSessions = workspace.savedBatchedExams,
            isGeneratingBatch = workspace.isGeneratingExamBatch,
            batchError = workspace.examBatchError,
            onStartExam = chromeActions.onStartBatchedExam,
            onGenerateNextBatch = chromeActions.onGenerateNextExamBatch,
            onSelectAnswer = chromeActions.onSelectBatchedExamAnswer,
            onToggleFlag = chromeActions.onToggleBatchedExamFlag,
            onNavigateToIndex = chromeActions.onNavigateBatchedExamIndex,
            onSubmitExam = chromeActions.onSubmitBatchedExam,
            onRetestWeakTopics = chromeActions.onRetestWeakBatchedExamTopics,
            onResumeSavedExam = chromeActions.onResumeSavedBatchedExam,
            onJumpToSource = { file, page ->
                chromeActions.onCloseBatchedExamSheet()
                navigateToSourceAnchor(PdfSourceAnchor(documentName = file, pageNumber = page))
            },
            onClose = chromeActions.onCloseBatchedExamSheet
        )
    }
}
