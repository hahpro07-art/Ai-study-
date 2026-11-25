package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.graphics.Bitmap
import com.example.core.StudyStrings
import com.example.data.ai.AiUsageStats
import com.example.core.AppLanguage
import com.example.data.ai.AutonomousTeachingStyle
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.KnowledgeBaseData
import com.example.data.ai.TopicCoverageStatus
import com.example.data.ai.TutorTeachingStyle
import com.example.data.ai.WhiteboardSlide
import com.example.data.local.PdfFileEntity
import com.example.data.remote.QuizResult
import com.example.data.remote.StudyArtifact
import com.example.data.remote.StudyFlashcard
import com.example.data.remote.StudyMode
import com.example.data.remote.StudySubject
import com.example.data.remote.TutorChatMessage
import com.example.domain.voice.CloudTtsResult
import com.example.ui.components.AiActionableErrorCard
import com.example.ui.components.AiTutorPane
import com.example.ui.components.GeminiModelUsageChip
import com.example.ui.components.ClassroomActions
import com.example.ui.components.IngestionProgressCard
import com.example.ui.components.KnowledgeBasePane
import com.example.ui.components.PdfViewerPane
import com.example.ui.components.RenamePdfDialog
import com.example.ui.components.StudyModesPane
import com.example.ui.theme.SubjectAccentColors
import com.example.ui.theme.studioHairlineBorder
import com.example.ui.viewmodel.AutonomousTutorUiState
import com.example.ui.viewmodel.WorkspaceUiState

private enum class WorkspaceRightTab { STUDY, TUTOR, KNOWLEDGE }
private enum class PhoneTab { PDF, STUDY, TUTOR, KNOWLEDGE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubjectWorkspaceScreen(
    subject: StudySubject,
    strings: StudyStrings,
    language: AppLanguage = AppLanguage.AR,
    workspace: WorkspaceUiState,
    autonomousTutorState: AutonomousTutorUiState = AutonomousTutorUiState(),
    pdfFiles: List<PdfFileEntity>,
    artifacts: List<StudyArtifact>,
    flashcards: List<StudyFlashcard>,
    quizResults: List<QuizResult>,
    chatMessages: List<TutorChatMessage>,
    isOnline: Boolean,
    selectedModel: GeminiModelOption,
    aiUsageStats: AiUsageStats,
    onOpenAiEngineClick: () -> Unit,
    onBack: () -> Unit,
    onUploadPdfs: () -> Unit,
    onReplacePdf: (PdfFileEntity) -> Unit,
    onRenamePdf: (String, String) -> Unit,
    onReorderPdf: (String, Boolean) -> Unit,
    onDeletePdf: (PdfFileEntity) -> Unit,
    onSelectPdf: (String, Int) -> Unit,
    onPageChange: (Int) -> Unit,
    onJumpToCitation: (String, Int) -> Unit,
    onSelectScopeFile: (String?) -> Unit,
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
    onSetSelectedSnippet: (String) -> Unit,
    onDismissBanner: () -> Unit,
    classroomActions: ClassroomActions = ClassroomActions()
) {
    BackHandler(onBack = onBack)

    var showFilesSidebar by remember { mutableStateOf(true) }
    var showPdfSplitPane by remember { mutableStateOf(true) }
    var rightTab by remember { mutableStateOf(WorkspaceRightTab.STUDY) }
    var phoneTab by remember { mutableStateOf(PhoneTab.PDF) }
    var pdfToRename by remember { mutableStateOf<PdfFileEntity?>(null) }

    val knowledgeBase = remember(artifacts) {
        artifacts.firstOrNull { it.mode == "KNOWLEDGE_BASE" }
            ?.content
            ?.let { KnowledgeBaseData.fromJsonString(it) }
    }
    val selectedPdf = remember(pdfFiles, workspace.selectedPdfFileId) {
        pdfFiles.firstOrNull { it.id == workspace.selectedPdfFileId } ?: pdfFiles.firstOrNull()
    }
    val accent = SubjectAccentColors[subject.colorIndex.coerceIn(0, SubjectAccentColors.lastIndex)]

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("workspace_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = subject.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${strings.filesCount(pdfFiles.size)} • ${strings.progressLabel(subject.progressPercent)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent
                        )
                    }
                },
                actions = {
                    GeminiModelUsageChip(
                        selectedModel = selectedModel,
                        usageStats = aiUsageStats,
                        onClick = onOpenAiEngineClick,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                    FilledTonalButton(
                        onClick = onUploadPdfs,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .padding(end = 6.dp)
                            .testTag("workspace_upload_pdfs_button")
                    ) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.uploadPdfs, style = MaterialTheme.typography.labelMedium)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isTablet = maxWidth >= 840.dp

            Column(modifier = Modifier.fillMaxSize()) {
                AnimatedVisibility(visible = !isOnline) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.CloudOff, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(strings.offlineBanner, style = MaterialTheme.typography.bodySmall)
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

                if (isTablet) {
                    // TABLET-FIRST MULTI-PANE SPLIT-SCREEN WORKSPACE
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Pane 1: Collapsible Files & Chapters Sidebar
                        if (showFilesSidebar) {
                            FilesAndChaptersSidebar(
                                strings = strings,
                                pdfFiles = pdfFiles,
                                selectedFileId = selectedPdf?.id,
                                knowledgeBase = knowledgeBase,
                                onSelectPdf = { onSelectPdf(it.id, it.lastReadPage.coerceAtLeast(1)) },
                                onRenamePdf = { pdfToRename = it },
                                onReplacePdf = onReplacePdf,
                                onReorderPdf = onReorderPdf,
                                onDeletePdf = onDeletePdf,
                                onJumpToUnit = { fileName, page ->
                                    showPdfSplitPane = true
                                    onJumpToCitation(fileName, page)
                                },
                                modifier = Modifier
                                    .width(250.dp)
                                    .fillMaxHeight()
                            )
                        }

                        // Pane 2: Interactive PDF Viewer (Split-screen toggleable!)
                        if (showPdfSplitPane) {
                            PdfViewerPane(
                                strings = strings,
                                selectedFile = selectedPdf,
                                currentPageNumber = workspace.currentPageNumber,
                                renderedBitmap = workspace.renderedBitmap,
                                isRendering = workspace.isRenderingPage,
                                pageEntity = workspace.currentPageEntity,
                                isRunningOcr = workspace.isRunningPageOcr,
                                onPageChange = onPageChange,
                                onUploadPdfs = onUploadPdfs,
                                onRunVisionOcr = onRunPageOcr,
                                onAskTutorWithSnippet = { snippet, prompt ->
                                    onSetSelectedSnippet(snippet)
                                    rightTab = WorkspaceRightTab.TUTOR
                                    onSendTutorQuestion(prompt)
                                },
                                modifier = Modifier
                                    .weight(1.05f)
                                    .fillMaxHeight()
                            )
                        }

                        // Pane 3: Study Modes / AI Tutor / Knowledge Base Studio
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            shape = RoundedCornerShape(18.dp),
                            border = studioHairlineBorder(),
                            modifier = Modifier
                                .weight(1.15f)
                                .fillMaxHeight()
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                // Studio top switcher + Split toggles
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    IconButton(
                                        onClick = { showFilesSidebar = !showFilesSidebar },
                                        modifier = Modifier.testTag("toggle_sidebar_button")
                                    ) {
                                        Icon(Icons.Rounded.ViewSidebar, contentDescription = strings.filesAndChapters)
                                    }

                                    SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                                        SegmentedButton(
                                            selected = rightTab == WorkspaceRightTab.STUDY,
                                            onClick = { rightTab = WorkspaceRightTab.STUDY },
                                            shape = SegmentedButtonDefaults.itemShape(0, 3),
                                            modifier = Modifier.testTag("tablet_tab_study")
                                        ) {
                                            Text(strings.studyStudio, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        SegmentedButton(
                                            selected = rightTab == WorkspaceRightTab.TUTOR,
                                            onClick = { rightTab = WorkspaceRightTab.TUTOR },
                                            shape = SegmentedButtonDefaults.itemShape(1, 3),
                                            modifier = Modifier.testTag("tablet_tab_tutor")
                                        ) {
                                            Text(strings.aiTutor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        SegmentedButton(
                                            selected = rightTab == WorkspaceRightTab.KNOWLEDGE,
                                            onClick = { rightTab = WorkspaceRightTab.KNOWLEDGE },
                                            shape = SegmentedButtonDefaults.itemShape(2, 3),
                                            modifier = Modifier.testTag("tablet_tab_kb")
                                        ) {
                                            Text(strings.knowledgeBase, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }

                                    TextButton(
                                        onClick = { showPdfSplitPane = !showPdfSplitPane },
                                        modifier = Modifier.testTag("toggle_pdf_split_button")
                                    ) {
                                        Text(
                                            if (showPdfSplitPane) strings.hidePdfPane else strings.showSplitView,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }

                                HorizontalDivider()

                                Box(modifier = Modifier.weight(1f)) {
                                    when (rightTab) {
                                        WorkspaceRightTab.STUDY -> StudyModesPane(
                                            strings = strings,
                                            language = language,
                                            isOnline = isOnline,
                                            activeMode = workspace.activeStudyMode,
                                            selectedModel = selectedModel,
                                            pdfFiles = pdfFiles,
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
                                                showPdfSplitPane = true
                                                onJumpToCitation(file, page)
                                            },
                                            classroomActions = classroomActions
                                        )
                                        WorkspaceRightTab.TUTOR -> AiTutorPane(
                                            strings = strings,
                                            language = language,
                                            teachingStyle = workspace.tutorTeachingStyle,
                                            onSelectTeachingStyle = onSelectTutorStyle,
                                            pdfFiles = pdfFiles,
                                            scopeFileId = workspace.scopeFileId,
                                            selectedSnippet = workspace.selectedSnippet,
                                            messages = chatMessages,
                                            streamingReply = workspace.streamingTutorReply,
                                            isResponding = workspace.isTutorResponding,
                                            errorMessage = workspace.tutorError,
                                            onSelectScopeFile = onSelectScopeFile,
                                            onClearSnippet = { onSetSelectedSnippet("") },
                                            onSendQuestion = onSendTutorQuestion,
                                            onJumpToCitation = { file, page ->
                                                showPdfSplitPane = true
                                                onJumpToCitation(file, page)
                                            },
                                            onOpenAiEngineClick = onOpenAiEngineClick,
                                            onRetryLastQuestion = onRetryTutorQuestion
                                        )
                                        WorkspaceRightTab.KNOWLEDGE -> KnowledgeBasePane(
                                            strings = strings,
                                            knowledgeBase = knowledgeBase,
                                            isBuilding = workspace.isBuildingKnowledgeBase,
                                            errorMessage = workspace.knowledgeBaseError,
                                            hasFiles = pdfFiles.isNotEmpty(),
                                            onBuildClick = onBuildKnowledgeBase,
                                            onJumpToCitation = { file, page ->
                                                showPdfSplitPane = true
                                                onJumpToCitation(file, page)
                                            },
                                            language = language,
                                            onOpenAiEngineClick = onOpenAiEngineClick
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // PHONE ADAPTIVE LAYOUT WITH BOTTOM NAVIGATION BAR
                    Box(modifier = Modifier.weight(1f)) {
                        when (phoneTab) {
                            PhoneTab.PDF -> {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    if (pdfFiles.isNotEmpty()) {
                                        CompactFilesStrip(
                                            strings = strings,
                                            pdfFiles = pdfFiles,
                                            selectedFileId = selectedPdf?.id,
                                            onSelectPdf = { onSelectPdf(it.id, it.lastReadPage.coerceAtLeast(1)) },
                                            onRenamePdf = { pdfToRename = it },
                                            onReplacePdf = onReplacePdf,
                                            onReorderPdf = onReorderPdf,
                                            onDeletePdf = onDeletePdf
                                        )
                                    }
                                    PdfViewerPane(
                                        strings = strings,
                                        selectedFile = selectedPdf,
                                        currentPageNumber = workspace.currentPageNumber,
                                        renderedBitmap = workspace.renderedBitmap,
                                        isRendering = workspace.isRenderingPage,
                                        pageEntity = workspace.currentPageEntity,
                                        isRunningOcr = workspace.isRunningPageOcr,
                                        onPageChange = onPageChange,
                                        onUploadPdfs = onUploadPdfs,
                                        onRunVisionOcr = onRunPageOcr,
                                        onAskTutorWithSnippet = { snippet, prompt ->
                                            onSetSelectedSnippet(snippet)
                                            phoneTab = PhoneTab.TUTOR
                                            onSendTutorQuestion(prompt)
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(8.dp)
                                    )
                                }
                            }
                            PhoneTab.STUDY -> StudyModesPane(
                                strings = strings,
                                language = language,
                                isOnline = isOnline,
                                activeMode = workspace.activeStudyMode,
                                selectedModel = selectedModel,
                                pdfFiles = pdfFiles,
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
                                    onJumpToCitation(file, page)
                                    phoneTab = PhoneTab.PDF
                                },
                                classroomActions = classroomActions
                            )
                            PhoneTab.TUTOR -> AiTutorPane(
                                strings = strings,
                                language = language,
                                teachingStyle = workspace.tutorTeachingStyle,
                                onSelectTeachingStyle = onSelectTutorStyle,
                                pdfFiles = pdfFiles,
                                scopeFileId = workspace.scopeFileId,
                                selectedSnippet = workspace.selectedSnippet,
                                messages = chatMessages,
                                streamingReply = workspace.streamingTutorReply,
                                isResponding = workspace.isTutorResponding,
                                errorMessage = workspace.tutorError,
                                onSelectScopeFile = onSelectScopeFile,
                                onClearSnippet = { onSetSelectedSnippet("") },
                                onSendQuestion = onSendTutorQuestion,
                                onJumpToCitation = { file, page ->
                                    onJumpToCitation(file, page)
                                    phoneTab = PhoneTab.PDF
                                },
                                onOpenAiEngineClick = onOpenAiEngineClick,
                                onRetryLastQuestion = onRetryTutorQuestion
                            )
                            PhoneTab.KNOWLEDGE -> KnowledgeBasePane(
                                strings = strings,
                                knowledgeBase = knowledgeBase,
                                isBuilding = workspace.isBuildingKnowledgeBase,
                                errorMessage = workspace.knowledgeBaseError,
                                hasFiles = pdfFiles.isNotEmpty(),
                                onBuildClick = onBuildKnowledgeBase,
                                onJumpToCitation = { file, page ->
                                    onJumpToCitation(file, page)
                                    phoneTab = PhoneTab.PDF
                                },
                                language = language,
                                onOpenAiEngineClick = onOpenAiEngineClick
                            )
                        }
                    }

                    NavigationBar {
                        NavigationBarItem(
                            selected = phoneTab == PhoneTab.PDF,
                            onClick = { phoneTab = PhoneTab.PDF },
                            icon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = strings.pdfViewer) },
                            label = { Text(strings.pdfViewer, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                        NavigationBarItem(
                            selected = phoneTab == PhoneTab.STUDY,
                            onClick = { phoneTab = PhoneTab.STUDY },
                            icon = { Icon(Icons.Rounded.School, contentDescription = strings.studyStudio) },
                            label = { Text(strings.studyStudio, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                        NavigationBarItem(
                            selected = phoneTab == PhoneTab.TUTOR,
                            onClick = { phoneTab = PhoneTab.TUTOR },
                            icon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = strings.aiTutor) },
                            label = { Text(strings.aiTutor, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                        NavigationBarItem(
                            selected = phoneTab == PhoneTab.KNOWLEDGE,
                            onClick = { phoneTab = PhoneTab.KNOWLEDGE },
                            icon = { Icon(Icons.Rounded.AccountTree, contentDescription = strings.knowledgeBase) },
                            label = { Text(strings.knowledgeBase, maxLines = 1, overflow = TextOverflow.Ellipsis) }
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
        shape = RoundedCornerShape(18.dp),
        border = studioHairlineBorder(),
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
    var expanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        border = studioHairlineBorder(0.65f),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("pdf_file_item_${file.id}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.PictureAsPdf,
                contentDescription = null,
                tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.displayName,
                    style = MaterialTheme.typography.labelLarge,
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
                    onClick = { expanded = true },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "File options", modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuItem(
                        text = { Text(strings.rename) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = { expanded = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text(strings.replaceFile) },
                        leadingIcon = { Icon(Icons.Rounded.FindReplace, contentDescription = null) },
                        onClick = { expanded = false; onReplace() }
                    )
                    if (canMoveUp) {
                        DropdownMenuItem(
                            text = { Text(strings.moveUp) },
                            leadingIcon = { Icon(Icons.Rounded.ArrowUpward, contentDescription = null) },
                            onClick = { expanded = false; onMoveUp() }
                        )
                    }
                    if (canMoveDown) {
                        DropdownMenuItem(
                            text = { Text(strings.moveDown) },
                            leadingIcon = { Icon(Icons.Rounded.ArrowDownward, contentDescription = null) },
                            onClick = { expanded = false; onMoveDown() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(strings.delete, color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { expanded = false; onDelete() }
                    )
                }
            }
        }
    }
}
