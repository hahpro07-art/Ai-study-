package com.example.ui.screens

import com.example.ui.components.readerEntrance
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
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
import com.example.ui.components.AutoHidingOfflineIndicator
import com.example.ui.components.isInfoBannerMessage
import com.example.ui.components.BatchedInteractiveExamDialog
import com.example.ui.components.DocumentPipelineStatusStrip
import com.example.ui.components.IngestionProgressCard
import com.example.ui.components.KnowledgeBasePane
import com.example.ui.components.PdfSplitWorkspace
import com.example.ui.components.PdfViewerPane
import com.example.ui.components.WorkspaceSplitDisplayMode
import com.example.ui.screens.workspace.WorkspaceAssistantTabs
import com.example.ui.screens.workspace.WorkspaceBottomNavBar
import com.example.ui.screens.workspace.WorkspaceChromeActions
import com.example.ui.screens.workspace.WorkspaceDataBundle
import com.example.ui.screens.workspace.WorkspaceDestination
import com.example.ui.screens.workspace.WorkspaceDocumentActions
import com.example.ui.screens.workspace.WorkspaceExamsPane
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
 * Document · AI Tutor · Exams · Knowledge.
 *
 * State and callbacks are grouped into cohesive @Immutable bundles backed directly by the
 * single ViewModel source of truth. Compact screens use a 4-destination NavigationBar;
 * wide screens use an RTL/LTR-aware split layout with a 3-tab AI learning pane.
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

    var explanation by rememberSaveable(workspace.selectedPdfFileId) { mutableStateOf(false) }
    var isPdfFullscreen by remember(workspace.selectedPdfFileId) { mutableStateOf(false) }
    var showFilesDrawer by rememberSaveable { mutableStateOf(false) }
    var showNotebookDialog by rememberSaveable { mutableStateOf(false) }
    var showWhiteboardDialog by rememberSaveable { mutableStateOf(false) }
    var pdfToRename by remember { mutableStateOf<PdfFileEntity?>(null) }

    var phoneDestination by rememberSaveable { mutableStateOf(WorkspaceDestination.DOCUMENT) }
    var assistantTab by rememberSaveable { mutableStateOf(WorkspaceDestination.TUTOR) }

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
            explanation && phoneDestination == WorkspaceDestination.DOCUMENT -> explanation = false
            isPdfFullscreen -> isPdfFullscreen = false
            phoneDestination != WorkspaceDestination.DOCUMENT -> phoneDestination = WorkspaceDestination.DOCUMENT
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

    val knowledgeBaseRawJson = remember(data.artifacts) {
        data.artifacts.firstOrNull { it.mode == "KNOWLEDGE_BASE" }?.content
    }
    val knowledgeBase = remember(knowledgeBaseRawJson) {
        knowledgeBaseRawJson?.let { KnowledgeBaseData.fromJsonString(it) }
    }
    val selectedPdf = remember(data.pdfFiles, workspace.selectedPdfFileId) {
        data.pdfFiles.firstOrNull { it.id == workspace.selectedPdfFileId } ?: data.pdfFiles.firstOrNull()
    }
    val localContext = LocalContext.current
    val selectedPdfLocalFile = remember(selectedPdf?.id, selectedPdf?.localPath) {
        PdfStorageManager.resolveLocalPdfFile(localContext, selectedPdf)
            ?: selectedPdf?.localPath?.takeIf { it.isNotBlank() }?.let { File(it) }
    }
    val selectedPdfIdKey = selectedPdf?.id.orEmpty()
    val pdfPagesForSelectedFile = remember(data.pdfPages, selectedPdfIdKey) {
        if (selectedPdfIdKey.isBlank()) emptyList()
        else data.pdfPages.filter { it.pdfFileId == selectedPdfIdKey }
    }
    val totalPagesForSelectedPdf = (selectedPdf?.pageCount ?: 1).coerceAtLeast(1)

    val navigateToSourceAnchor: (PdfSourceAnchor) -> Unit = { anchor ->
        explanation = false
        if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_AI) {
            splitDisplayMode = WorkspaceSplitDisplayMode.SPLIT
        }
        phoneDestination = WorkspaceDestination.DOCUMENT
        documentActions.onNavigateToSourceAnchor(anchor)
    }

    val openTutorAndExplainPage: () -> Unit = {
        val pageNum = workspace.currentPageNumber
        tutorActions.onSetSelectedSnippet("")
        assistantTab = WorkspaceDestination.TUTOR
        phoneDestination = WorkspaceDestination.TUTOR
        if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF) {
            splitDisplayMode = WorkspaceSplitDisplayMode.SPLIT
        }
        val prompt = com.example.domain.assistant.SmartTeacherEngine.pageQuestion(pageNum, language)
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
            "${com.example.core.uiLabel("Explain this selected excerpt from page")} ${workspace.currentPageNumber} ${com.example.core.uiLabel("in detail")}:"
        }
        tutorActions.onSendTutorQuestion(prompt)
    }

    val readerPanel: @Composable (Modifier) -> Unit = { panelModifier ->
        PdfViewerPane(
            selectedFile = selectedPdf,
            initialNightMode = data.pdfNightMode,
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
            onReviewInk = tutorActions.onSendTutorImage?.let { sendImage ->
                { page: Int, bytes: ByteArray ->
                tutorActions.onSetSelectedSnippet("")
                assistantTab = WorkspaceDestination.TUTOR
                phoneDestination = WorkspaceDestination.TUTOR
                if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF) splitDisplayMode = WorkspaceSplitDisplayMode.SPLIT
                val request = if (isArabic) "راجع كتابتي في الصورة من صفحة $page. حدّد أول خطوة خاطئة واقتبسها ثم أعطني تلميحًا واحدًا وسؤالًا بدون كشف الحل. إذا كانت صحيحة وضّح السبب. اطلب توضيحًا إذا كان السؤال أو الخط غير واضح."
                    else "Review my handwriting in the image from page $page. Quote the first incorrect step and give one hint and a guiding question without revealing the solution. Explain if correct. Ask for clarification if the problem or ink is unclear."
                sendImage(request, bytes)
                }
            },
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
            modifier = panelModifier
        )
    }
    val documentPanel: @Composable (Modifier) -> Unit = { panelModifier ->
        Column(panelModifier.fillMaxSize()) {
            if (selectedPdf != null && !isPdfFullscreen) {
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 6.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("PDF", if (isArabic) "شرح" else "Explanation").forEachIndexed { index, title ->
                        val active = explanation == (index == 1)
                        Box(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (active) Color.White else Color.Transparent)
                            .clickable(role = androidx.compose.ui.semantics.Role.Tab) { explanation = index == 1 },
                            contentAlignment = androidx.compose.ui.Alignment.Center) {
                            androidx.compose.material3.Text(title, color = if (active) Color(0xFF18283B) else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
            val showing = explanation && selectedPdf != null && !isPdfFullscreen
            val scroll = androidx.compose.runtime.key(selectedPdfIdKey) { rememberScrollState() }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Box(if (showing) Modifier.fillMaxSize().clearAndSetSemantics {} else Modifier.fillMaxSize()) {
                    readerPanel(Modifier.fillMaxSize())
                }
                if (showing) {
                    MaterialTheme(colorScheme = androidx.compose.material3.lightColorScheme(background = Color.White, surface = Color.White)) {
                        androidx.compose.material3.Surface(color = Color.White, modifier = Modifier.fillMaxSize()
                            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }) {
                            com.example.ui.components.AutonomousTutorStudioPane(
                                state = data.autonomousTutorState, hasFiles = data.pdfFiles.isNotEmpty(),
                                isOnline = data.isOnline, language = language,
                                onBuildSyllabus = studyActions.onBuildAutonomousSyllabus,
                                onRunRemainingOcr = studyActions.onRunRemainingOcr,
                                onSelectTopic = studyActions.onSelectAutonomousTopic,
                                onUpdateTopicStatus = studyActions.onUpdateAutonomousTopicStatus,
                                onSelectTeachingStyle = studyActions.onSelectAutonomousTeachingStyle,
                                onRequestNextTurn = studyActions.onRequestNextAutonomousTurn,
                                onResumeFromInterrupt = studyActions.onResumeFromInterrupt,
                                onConsumeTurnEvent = studyActions.onConsumeAutonomousTurnEvent,
                                onRetryScientificImage = studyActions.onRetryScientificImage,
                                onClearSmartboard = studyActions.onClearSmartboard,
                                onLoadSourcePageBitmap = studyActions.onLoadSourcePageBitmap,
                                onSynthesizeCloudSpeech = studyActions.onSynthesizeCloudSpeech,
                                onJumpToCitation = { file, page -> navigateToSourceAnchor(PdfSourceAnchor(documentName = file, pageNumber = page)) },
                                onTurnPresentationFinished = studyActions.onTurnPresentationFinished,
                                onToggleAutopilot = studyActions.onToggleAutonomousAutopilot,
                                onToggleVoiceAutoListen = studyActions.onToggleAutonomousVoiceAutoListen,
                                onToggleLessonPause = studyActions.onToggleAutonomousLessonPause,
                                onConsumeAutoListenTrigger = studyActions.onConsumeAutoListenTrigger,
                                onListeningStateChanged = studyActions.onListeningStateChanged,
                                classroomActions = studyActions.classroomActions,
                                modifier = Modifier.fillMaxSize().verticalScroll(scroll).padding(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
    val latestDocumentPanel by rememberUpdatedState(documentPanel)
    val movableDocumentPanel = remember {
        movableContentOf<Modifier> { panelMod ->
            latestDocumentPanel(panelMod)
        }
    }

    val assistantContent: @Composable (WorkspaceDestination, Modifier) -> Unit = { target, contentModifier ->
        when (target) {
            WorkspaceDestination.EXAMS -> WorkspaceExamsPane(
                isArabic = isArabic,
                subjectTitle = data.subject.title,
                selectedPdf = selectedPdf,
                savedSessions = com.example.domain.exam.BatchedInteractiveExamEngine.filterSessionsForSubject(
                    workspace.savedBatchedExams,
                    data.subject.id
                ),
                quizResults = data.quizResults,
                onStartExamClick = chromeActions.onOpenBatchedExamSheet,
                onResumeSavedExam = chromeActions.onResumeSavedBatchedExam,
                onChangeFileClick = { showFilesDrawer = true },
                onDeleteSavedExam = chromeActions.onDeleteSavedBatchedExam,
                onRegenerateSavedExam = chromeActions.onRegenerateSavedBatchedExam,
                canRegenerateExam = chromeActions.canRegenerateBatchedExam,
                modifier = contentModifier
            )

            WorkspaceDestination.TUTOR -> Column(modifier = contentModifier.fillMaxSize()) {
                val tutorScopeConversations = data.conversations
                androidx.compose.runtime.key(selectedPdf?.id ?: data.subject.id, selectedPdf?.docFormat.orEmpty()) {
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
                    onSendImage = tutorActions.onSendTutorImage,
                    onSendQuestion = tutorActions.onSendTutorQuestion,
                    onAskAboutVisiblePdfPage = openTutorAndExplainPage,
                    onJumpToCitation = { file, page ->
                        navigateToSourceAnchor(PdfSourceAnchor(documentName = file, pageNumber = page))
                    },
                    onNavigateToSourceAnchor = navigateToSourceAnchor,
                    onOpenAiEngineClick = null,
                    onRetryLastQuestion = tutorActions.onRetryTutorQuestion,
                    onClearChat = tutorActions.onClearTutorChat,
                    hasActiveAiMemory = hasActiveAiMemory,
                    onOpenAiMemoryClick = null,
                    conversations = tutorScopeConversations,
                    activeConversationId = data.activeConversationId,
                    hasOlderMessages = data.hasOlderConversationMessages,
                    onSelectConversation = tutorActions.onSelectConversation,
                    onNewConversation = tutorActions.onNewConversation,
                    onRenameConversation = tutorActions.onRenameConversation,
                    onTogglePinConversation = tutorActions.onTogglePinConversation,
                    onDeleteConversation = tutorActions.onDeleteConversation,
                    conversationForExport = tutorActions.conversationForExport,
                    onLoadOlderMessages = tutorActions.onLoadOlderMessages,
                    structuredResponsesByMsgKey = workspace.centralAssistantResponsesByMsgKey,
                    onSaveQaAsFlashcard = tutorActions.onSaveQaAsFlashcard,
                    isExplicitAllFilesScope = workspace.isExplicitAllFilesScope,
                    flashcards = data.flashcards,
                    weakTopicsCount = workspace.savedBatchedExams.sumOf { it.weakTopicWrongCounts.size },
                    onSendSmartTeacherPrompt = tutorActions.onSendSmartTeacherPrompt,
                    onSaveAllFlashcards = tutorActions.onSaveFlashcardsBatch,
                    onRateFlashcardSm2 = tutorActions.onRateFlashcardSm2,
                    onSmartAction = { action, resp ->
                        when (action) {
                            // Hidden in Phase 4 ordinary UI (underlying code retained)
                            AssistantSmartActionKind.OPEN_WHITEBOARD,
                            AssistantSmartActionKind.OPEN_3D_SCENE -> Unit
                            AssistantSmartActionKind.OPEN_AUTONOMOUS_TUTOR -> {
                                explanation = true
                                phoneDestination = WorkspaceDestination.DOCUMENT
                                if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_AI) splitDisplayMode = WorkspaceSplitDisplayMode.SPLIT
                            }
                            AssistantSmartActionKind.START_INTERACTIVE_EXAM -> {
                                assistantTab = WorkspaceDestination.EXAMS
                                phoneDestination = WorkspaceDestination.EXAMS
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
                onOpenAiEngineClick = null,
                documentIntelligenceState = data.documentIntelligenceState,
                selectedPdfFileId = workspace.selectedPdfFileId,
                currentPageNumber = workspace.currentPageNumber,
                isRunningOcr = data.autonomousTutorState.isRunningRemainingOcr || workspace.isRunningPageOcr,
                onBuildOrResumeKnowledgeMap = knowledgeActions.onBuildOrResumeKnowledgeMap,
                            onCreateTopics = knowledgeActions.onCreateTopics,
                onCancelKnowledgeMapIndexing = knowledgeActions.onCancelKnowledgeMapIndexing,
                onCancelTopicTeaching = knowledgeActions.onCancelTopicTeaching,
                onTeachTopicDeeply = knowledgeActions.onTeachTopicDeeply,
                onTeachAllFileTopics = knowledgeActions.onTeachAllFileTopics,
                onGenerateOrOpenDocumentSummary = knowledgeActions.onGenerateOrOpenDocumentSummary,
                onExplainPageCompletely = knowledgeActions.onExplainPageCompletely,
                onGroupTopics = knowledgeActions.onGroupTopics,
                onRemoveTopic = knowledgeActions.onRemoveTopic,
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
                subjectId = data.subject.id,
                kbPositionsByScope = data.kbPositionsByScope,
                topicPositionsByKey = data.topicPositionsByKey,
                onKnowledgeBasePositionChanged = knowledgeActions.onKnowledgeBasePositionChanged,
                onTopicReadingPositionChanged = knowledgeActions.onTopicReadingPositionChanged,
                onFlushReadingPositions = documentActions.onFlushReadingPositions,
                pipelineSnapshots = data.pipelineSnapshots,
                isExplicitAllFilesScope = workspace.isExplicitAllFilesScope,
                onSelectScopeFile = studyActions.onSelectScopeFile,
                onOpenSmartTeacher = {
                    assistantTab = WorkspaceDestination.TUTOR
                    phoneDestination = WorkspaceDestination.TUTOR
                    if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF) {
                        splitDisplayMode = WorkspaceSplitDisplayMode.SPLIT
                    }
                },
                onOpenExams = {
                    assistantTab = WorkspaceDestination.EXAMS
                    phoneDestination = WorkspaceDestination.EXAMS
                    if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF) {
                        splitDisplayMode = WorkspaceSplitDisplayMode.SPLIT
                    }
                },
                onAskSmartTeacherForTopic = { topicTitle, pageNumber ->
                    assistantTab = WorkspaceDestination.TUTOR
                    phoneDestination = WorkspaceDestination.TUTOR
                    if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF) {
                        splitDisplayMode = WorkspaceSplitDisplayMode.SPLIT
                    }
                    val prompt = if (isArabic) {
                        if (pageNumber != null) "اشرح موضوع «$topicTitle» (ص $pageNumber) بالتفصيل مع أمثلة."
                        else "اشرح موضوع «$topicTitle» بالتفصيل مع أمثلة."
                    } else {
                        if (pageNumber != null) "Explain the topic \"$topicTitle\" (page $pageNumber) clearly with examples."
                        else "Explain the topic \"$topicTitle\" clearly with examples."
                    }
                    tutorActions.onSendSmartTeacherPrompt(
                        prompt,
                        com.example.domain.core.AssistantIntentKind.EXPLAIN,
                        null
                    )
                },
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

    val subjectFade = remember(data.subject.id) { androidx.compose.animation.core.Animatable(0.72f) }
    LaunchedEffect(subjectFade) {
        subjectFade.animateTo(1f, androidx.compose.animation.core.tween(130))
    }
    BoxWithConstraints(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = subjectFade.value }) {
        val shortLandscape = maxHeight < 480.dp && maxWidth > maxHeight
        val showProgressCard = maxHeight >= 400.dp
        val isWideWorkspace = maxWidth >= 720.dp && maxHeight >= 480.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(top = 2.dp, bottom = 2.dp)
        ) {
            if (workspace.ingestionProgress != null && showProgressCard) {
                IngestionProgressCard(
                    strings = strings,
                    progress = workspace.ingestionProgress,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            when {
                isWideWorkspace -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        val readerMenu = remember(data.subject.id) { com.example.ui.components.ReaderMenu() }
                        val mergeMenus = !isPdfFullscreen && splitDisplayMode == WorkspaceSplitDisplayMode.SPLIT
                        androidx.compose.runtime.CompositionLocalProvider(
                            com.example.ui.components.LocalReaderMenu provides if (mergeMenus) readerMenu else null
                        ) {
                        PdfSplitWorkspace(
                            fullscreen = isPdfFullscreen,
                            splitDisplayMode = splitDisplayMode,
                            splitRatio = splitRatio,
                            onSplitDisplayModeChange = { updateSplitMode(it, null) },
                            onSplitRatioChange = { splitRatio = it.coerceIn(0.25f, 0.75f) },
                            onSplitRatioCommit = commitSplitRatio,
                            pdfPanelContent = movableDocumentPanel,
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
                                            showBackAndFilesControls = splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_AI,
                                            splitDisplayMode = splitDisplayMode,
                                            splitRatio = splitRatio,
                                            onBack = chromeActions.onBack,
                                            onToggleFilesDrawer = { showFilesDrawer = !showFilesDrawer },
                                            onCreateQuickNote = documentActions.onCreateQuickNote,
                                            onOpenWhiteboardCreator = { showWhiteboardDialog = true },
                                            onOpenNotebookCreator = { showNotebookDialog = true },
                                            onImportImages = documentActions.onImportImages,
                                            onImportPdfOnly = documentActions.onImportPdfOnly,
                                            onImportOfficeOrEpub = documentActions.onImportOfficeOrEpub,
                                            onSelectSplitMode = updateSplitMode,
                                        )
                                        Box(modifier = Modifier.weight(1f)) {
                                            assistantContent(assistantTab, Modifier.fillMaxSize().readerEntrance(assistantTab))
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
                        }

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
                                        showContainerBorder = false,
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
                        if (isPdfFullscreen || phoneDestination == WorkspaceDestination.DOCUMENT) {
                            movableDocumentPanel(Modifier.fillMaxSize())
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
                                        onBack = chromeActions.onBack,
                                        onToggleFilesDrawer = { showFilesDrawer = !showFilesDrawer },
                                        onCreateQuickNote = documentActions.onCreateQuickNote,
                                        onOpenWhiteboardCreator = { showWhiteboardDialog = true },
                                        onOpenNotebookCreator = { showNotebookDialog = true },
                                        onImportImages = documentActions.onImportImages,
                                        onImportPdfOnly = documentActions.onImportPdfOnly,
                                        onImportOfficeOrEpub = documentActions.onImportOfficeOrEpub,
                                    )
                                    Box(modifier = Modifier.weight(1f)) {
                                        assistantContent(phoneDestination, Modifier.fillMaxSize().readerEntrance(phoneDestination))
                                    }
                                }
                            }
                        }
                    }

                    if (!isPdfFullscreen) WorkspaceBottomNavBar(
                        compact = shortLandscape,
                        activeDestination = phoneDestination,
                        strings = strings,
                        language = language,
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
        // Auto-hiding offline indicator pinned cleanly to the top-end corner edge
        AutoHidingOfflineIndicator(
            isOnline = data.isOnline,
            message = strings.offlineBanner,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 6.dp, end = 8.dp)
        )

        // Floating compact warning/error pills overlay (zero layout shift!)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp, start = 16.dp, end = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AnimatedVisibility(
                visible = !workspace.statusBannerMessage.isNullOrBlank(),
                enter = fadeIn() + slideInVertically { -it / 2 },
                exit = fadeOut() + slideOutVertically { -it / 2 }
            ) {
                workspace.statusBannerMessage?.takeIf { it.isNotBlank() }?.let { bannerText ->
                    AiActionableErrorCard(
                        message = bannerText,
                        language = language,
                        onOpenAiEngineClick = null,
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
        showNotebookDialog = showNotebookDialog,
        showWhiteboardDialog = showWhiteboardDialog,
        onDismissRename = { pdfToRename = null },
        onConfirmRename = { file, newName ->
            documentActions.onRenamePdf(file.id, newName)
            pdfToRename = null
        },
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
        val subjectScopedSaved = com.example.domain.exam.BatchedInteractiveExamEngine.filterSessionsForSubject(
            workspace.savedBatchedExams,
            data.subject.id
        )
        val subjectScopedActive = workspace.activeBatchedExam?.takeIf { it.blueprint.subjectId == data.subject.id }
        BatchedInteractiveExamDialog(
            isArabic = isArabic,
            subjectTitle = data.subject.title,
            activeSession = subjectScopedActive,
            savedSessions = subjectScopedSaved,
            isGeneratingBatch = workspace.isGeneratingExamBatch,
            batchError = workspace.examBatchError,
            uiLanguage = language,
            onStartExam = { count, _ -> chromeActions.onStartBatchedExam(count) },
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
            onClose = chromeActions.onCloseBatchedExamSheet,
            subjectFiles = data.pdfFiles.filter { it.subjectId == data.subject.id },
            defaultSelectedFileId = selectedPdf?.id,
            onConfigureAndStartExam = chromeActions.onConfigureAndStartBatchedExam,
            onDeleteSavedExam = chromeActions.onDeleteSavedBatchedExam,
            onRegenerateSavedExam = chromeActions.onRegenerateSavedBatchedExam,
            canRegenerateExam = chromeActions.canRegenerateBatchedExam
        )
    }
}
