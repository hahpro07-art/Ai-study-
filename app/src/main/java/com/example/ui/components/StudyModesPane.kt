package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.AiCompletenessValidator
import com.example.data.ai.AutonomousTeachingStyle
import com.example.data.ai.ComparisonTableData
import com.example.data.ai.Explanation3DScene
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.QaItem
import com.example.data.ai.QuizQuestion
import com.example.data.ai.TopicCoverageStatus
import com.example.data.ai.WhiteboardSlide
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.remote.QuizResult
import com.example.data.remote.StudyArtifact
import com.example.data.remote.StudyFlashcard
import com.example.data.remote.StudyMode
import com.example.domain.intelligence.WholeStudyProgressUpdate
import com.example.domain.rag.PdfSourceAnchor
import com.example.domain.voice.CloudTtsResult
import com.example.ui.components.study.ComparisonTableCard
import com.example.ui.components.study.ExpandableQaCard
import com.example.ui.components.study.InteractiveFlashcardDeck
import com.example.ui.components.study.InteractiveQuizWorkspace
import com.example.ui.components.study.QaStudyHeaderBar
import com.example.ui.components.study.StudyErrorAndResumeBanner
import com.example.ui.components.study.StudyGenerationProgressBanner
import com.example.ui.components.study.StudyModeEmptyState
import com.example.ui.components.study.StudySessionDock
import com.example.ui.components.study.renderFocusedProseStudyItems
import com.example.ui.components.study.renderQuizHistoryItems
import com.example.ui.screens.workspace.WorkspaceStudyModeSelector
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.studioHairlineBorder
import com.example.ui.viewmodel.ActiveQuizUiState
import com.example.ui.viewmodel.AutonomousTutorUiState

@Composable
fun StudyModesPane(
    strings: StudyStrings,
    language: AppLanguage = AppLanguage.AR,
    isOnline: Boolean = true,
    activeMode: StudyMode,
    selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH,
    pdfFiles: List<PdfFileEntity>,
    pdfPages: List<PdfPageEntity> = emptyList(),
    pdfChunks: List<PdfChunkEntity> = emptyList(),
    scopeFileId: String?,
    artifacts: List<StudyArtifact>,
    flashcards: List<StudyFlashcard>,
    quizResults: List<QuizResult>,
    activeQuiz: ActiveQuizUiState,
    whiteboardTurns: Map<Int, List<com.example.data.ai.WhiteboardInteractionEntry>> = emptyMap(),
    isProfessorEvaluating: Boolean = false,
    whiteboardFeedbackError: String? = null,
    latestProfessorReplyEventId: String? = null,
    autonomousTutorState: AutonomousTutorUiState = AutonomousTutorUiState(),
    streamingText: String?,
    isGenerating: Boolean,
    errorMessage: String?,
    availableTopics: List<KnowledgeTopicEntity> = emptyList(),
    selectedStudyTopicIds: Set<String> = emptySet(),
    wholeStudyProgress: WholeStudyProgressUpdate? = null,
    wholeStudyPartialResumeAvailable: Boolean = false,
    onToggleStudyTopicSelection: (String) -> Unit = {},
    onClearStudyTopicSelection: () -> Unit = {},
    onOpenAiEngineClick: () -> Unit = {},
    onSelectMode: (StudyMode) -> Unit,
    onSelectScopeFile: (String?) -> Unit,
    onGenerateMode: (comparisonFocus: String, quizCount: Int, forceRefresh: Boolean) -> Unit,
    onSubmitWhiteboardTurn: (slideIndex: Int, slide: WhiteboardSlide, input: String, isStudentQuestion: Boolean) -> Unit = { _, _, _, _ -> },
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
    onJumpToCitation: (fileName: String, pageNumber: Int) -> Unit,
    onNavigateToSourceAnchor: ((PdfSourceAnchor) -> Unit)? = null,
    classroomActions: ClassroomActions = ClassroomActions(),
    modifier: Modifier = Modifier
) {
    val effectiveNavigateToAnchor: (PdfSourceAnchor) -> Unit = remember(onNavigateToSourceAnchor, onJumpToCitation) {
        onNavigateToSourceAnchor ?: { anchor ->
            onJumpToCitation(anchor.documentName, anchor.pageNumber)
        }
    }

    var focusTopic by remember { mutableStateOf("") }
    var quizCount by remember { mutableIntStateOf(8) }
    var qaAllExpanded by remember(activeMode, artifacts) { mutableStateOf<Boolean?>(null) }

    val savedArtifact = remember(artifacts, activeMode) {
        artifacts.firstOrNull { it.mode == activeMode.key }
    }
    val qaItems = remember(savedArtifact?.content, activeMode) {
        if (activeMode == StudyMode.QA) savedArtifact?.content?.let { QaItem.listFromJson(it) }.orEmpty()
        else emptyList()
    }
    val comparisonTable = remember(savedArtifact?.content, activeMode) {
        if (activeMode == StudyMode.COMPARISON) savedArtifact?.content?.let { ComparisonTableData.fromJson(it) }
        else null
    }
    val scene3D = remember(savedArtifact?.content, activeMode) {
        if (activeMode == StudyMode.EXPLAIN_3D) savedArtifact?.content?.let { Explanation3DScene.fromJson(it) }
        else null
    }
    val hasFiles = pdfFiles.isNotEmpty()
    val activeScopeLabel = remember(scopeFileId, pdfFiles, strings.allFilesUnified) {
        if (scopeFileId == null) strings.allFilesUnified
        else pdfFiles.firstOrNull { it.id == scopeFileId }?.displayName ?: strings.allFilesUnified
    }

    val modeAvailability = remember(artifacts, flashcards, activeQuiz.quiz, autonomousTutorState.boardElements, autonomousTutorState.syllabusTopics) {
        StudyMode.entries.associateWith { mode ->
            when (mode) {
                StudyMode.QUIZ -> activeQuiz.quiz != null
                StudyMode.FLASHCARDS -> flashcards.isNotEmpty()
                StudyMode.WHITEBOARD -> autonomousTutorState.boardElements.isNotEmpty() || autonomousTutorState.syllabusTopics.isNotEmpty()
                else -> artifacts.any { it.mode == mode.key && it.content.isNotBlank() }
            }
        }
    }

    val autonomousEnabled by com.example.core.FeatureFlags.isAutonomousClassroomEnabled.collectAsState()
    val is3DEnabled by com.example.core.FeatureFlags.is3DExplanationEnabled.collectAsState()
    val hasExistingResult = modeAvailability[activeMode] == true
    val isProseStudyMode = activeMode == StudyMode.EXPLAIN ||
        activeMode == StudyMode.SUMMARY ||
        activeMode == StudyMode.SIMPLIFIED ||
        activeMode == StudyMode.DETAILED ||
        activeMode == StudyMode.EXAM_REVIEW
    val proseTextToDisplay = if (isProseStudyMode) (streamingText ?: savedArtifact?.content) else null
    val isIncompleteSavedProse = remember(proseTextToDisplay, isGenerating, streamingText, activeMode) {
        if (isProseStudyMode && !proseTextToDisplay.isNullOrBlank() && !isGenerating && streamingText == null) {
            AiCompletenessValidator.detectTruncationReason(
                text = proseTextToDisplay,
                finishReason = "STOP",
                isStream = false,
                requireSubstantiveProse = true,
                sourceChars = 600
            ) != null
        } else {
            false
        }
    }
    val preparedProseBlocks = if (isProseStudyMode && !proseTextToDisplay.isNullOrBlank()) {
        rememberPreparedEducationalBlocks(
            rawText = proseTextToDisplay,
            language = language,
            pdfFiles = pdfFiles,
            enableCitations = true,
            isStreaming = streamingText != null || isGenerating
        )
    } else {
        emptyList()
    }

    val triggerGenerate: () -> Unit = {
        onGenerateMode(focusTopic, quizCount, hasExistingResult)
    }

    val renderEmptyState: @Composable () -> Unit = {
        StudyModeEmptyState(
            mode = activeMode,
            strings = strings,
            language = language,
            hasFiles = hasFiles,
            scopeLabel = activeScopeLabel,
            topicSelectionCount = selectedStudyTopicIds.size,
            quizCount = quizCount,
            onGenerateClick = triggerGenerate
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        // 1. Grouped Study Hub Selector (Understand · Visualize · Practice — all 11 modes + Saved badges)
        WorkspaceStudyModeSelector(
            activeMode = activeMode,
            strings = strings,
            language = language,
            onSelectMode = onSelectMode,
            modeAvailability = modeAvailability
        )

        // 2. Compact, Streamlined Session Dock (hidden for Whiteboard studio so canvas owns vertical viewport)
        if (activeMode != StudyMode.WHITEBOARD) {
            StudySessionDock(
                activeMode = activeMode,
                strings = strings,
                language = language,
                selectedModel = selectedModel,
                pdfFiles = pdfFiles,
                scopeFileId = scopeFileId,
                availableTopics = availableTopics,
                selectedStudyTopicIds = selectedStudyTopicIds,
                hasExistingResult = hasExistingResult,
                isGenerating = isGenerating,
                hasFiles = hasFiles,
                focusTopic = focusTopic,
                onFocusTopicChange = { focusTopic = it },
                quizCount = quizCount,
                onQuizCountChange = { quizCount = it },
                onSelectScopeFile = onSelectScopeFile,
                onToggleStudyTopicSelection = onToggleStudyTopicSelection,
                onClearStudyTopicSelection = onClearStudyTopicSelection,
                onOpenAiEngineClick = onOpenAiEngineClick,
                onGenerateClick = triggerGenerate
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        // 3. Main Content Viewport (Adaptive optimal reading measure on wide tablets)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            val contentWidthModifier = if (activeMode == StudyMode.WHITEBOARD) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
            }

            LazyColumn(
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = contentWidthModifier
            ) {
                if (!errorMessage.isNullOrBlank()) {
                    item(key = "study_error_banner") {
                        StudyErrorAndResumeBanner(
                            errorMessage = errorMessage,
                            language = language,
                            hasFiles = hasFiles,
                            isGenerating = isGenerating,
                            wholeStudyPartialResumeAvailable = wholeStudyPartialResumeAvailable,
                            onOpenAiEngineClick = onOpenAiEngineClick,
                            onRetry = { onGenerateMode(focusTopic, quizCount, !wholeStudyPartialResumeAvailable) },
                            onResumeRemainingBatches = { onGenerateMode(focusTopic, quizCount, false) }
                        )
                    }
                }

                if (isGenerating && streamingText == null) {
                    item(key = "study_generation_progress") {
                        StudyGenerationProgressBanner(
                            strings = strings,
                            language = language,
                            wholeStudyProgress = wholeStudyProgress
                        )
                    }
                }

                when (activeMode) {
                    StudyMode.WHITEBOARD -> {
                        if (!autonomousEnabled) {
                            item(key = "whiteboard_wip_disabled") {
                                Surface(
                                    shape = RoundedCornerShape(ScholarRadius.lg),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = studioHairlineBorder(0.7f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = if (language == AppLanguage.AR) "الصف التفاعلي الذاتي (قيد التطوير)" else "Autonomous Classroom (WIP Preview)",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (language == AppLanguage.AR)
                                                "تم عزل هذه الميزة مؤقتاً خلف راية تطوير للحفاظ على استقرار التجربة الأساسية. يمكنك استخدام المدرس الذكي والملخصات والاختبارات بشكل كامل."
                                            else
                                                "This experimental module is currently isolated behind a feature flag to keep the core study experience stable. Smart Teacher, summaries, and exams remain fully available.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            item(key = "whiteboard_distinction_cue") {
                                Surface(
                                    shape = RoundedCornerShape(ScholarRadius.md),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = studioHairlineBorder(0.6f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.RecordVoiceOver,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = if (language == AppLanguage.AR)
                                                "السبورة الذكية للأستاذ التفاعلي — تختلف عن صفحات السبورة الفارغة في تبويب المستند"
                                            else
                                                "AI Professor Smartboard — narrated interactive lessons (distinct from blank PDF pages in Document)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            item(key = "whiteboard_studio_pane") {
                                AutonomousTutorStudioPane(
                                    state = autonomousTutorState,
                                    hasFiles = hasFiles,
                                    isOnline = isOnline,
                                    language = language,
                                    onBuildSyllabus = onBuildAutonomousSyllabus,
                                    onRunRemainingOcr = onRunRemainingOcr,
                                    onSelectTopic = onSelectAutonomousTopic,
                                    onUpdateTopicStatus = onUpdateAutonomousTopicStatus,
                                    onSelectTeachingStyle = onSelectAutonomousTeachingStyle,
                                    onRequestNextTurn = onRequestNextAutonomousTurn,
                                    onResumeFromInterrupt = onResumeFromInterrupt,
                                    onConsumeTurnEvent = onConsumeAutonomousTurnEvent,
                                    onTurnPresentationFinished = onTurnPresentationFinished,
                                    onToggleAutopilot = onToggleAutonomousAutopilot,
                                    onToggleVoiceAutoListen = onToggleAutonomousVoiceAutoListen,
                                    onToggleLessonPause = onToggleAutonomousLessonPause,
                                    onConsumeAutoListenTrigger = onConsumeAutoListenTrigger,
                                    onListeningStateChanged = onListeningStateChanged,
                                    onRetryScientificImage = onRetryScientificImage,
                                    onClearSmartboard = onClearSmartboard,
                                    onLoadSourcePageBitmap = onLoadSourcePageBitmap,
                                    onSynthesizeCloudSpeech = onSynthesizeCloudSpeech,
                                    onJumpToCitation = onJumpToCitation,
                                    onOpen3DLab = {},
                                    onOpenAiEngineClick = onOpenAiEngineClick,
                                    classroomActions = classroomActions
                                )
                            }
                        }
                    }

                    StudyMode.EXPLAIN_3D -> {
                        if (!is3DEnabled) {
                            item(key = "explain_3d_wip_disabled") {
                                Surface(
                                    shape = RoundedCornerShape(ScholarRadius.lg),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = studioHairlineBorder(0.7f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = if (language == AppLanguage.AR) "الشرح ثلاثي الأبعاد (قيد التطوير)" else "3D Explanation Mode (WIP Preview)",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (language == AppLanguage.AR)
                                                "تم عزل عارض المشاهد ثلاثية الأبعاد خلف راية تطوير للحفاظ على الأداء والذاكرة. يمكنك استخدام الشرح النصي والخرائط المعرفية في نفس الوقت."
                                            else
                                                "The interactive 3D viewport is currently isolated behind a feature flag to protect memory and stability. Use structured explanations and Knowledge Maps in the meantime.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            val scene = scene3D
                            if (scene != null && (scene.nodes.isNotEmpty() || scene.fallback2DStrokes.isNotEmpty())) {
                                item(key = "explain_3d_scene") {
                                    Explanation3DSceneCard(
                                        scene = scene,
                                        strings = strings,
                                        language = language,
                                        onJumpToCitation = onJumpToCitation,
                                        onAskTutorAboutPart = { prompt ->
                                            onSelectMode(StudyMode.WHITEBOARD)
                                            if (autonomousTutorState.syllabusTopics.isNotEmpty()) {
                                                onRequestNextAutonomousTurn(prompt, true)
                                            }
                                        }
                                    )
                                }
                            } else if (!isGenerating) {
                                item(key = "empty_3d") { renderEmptyState() }
                            }
                        }
                    }

                    StudyMode.EXPLAIN, StudyMode.SUMMARY, StudyMode.SIMPLIFIED,
                    StudyMode.DETAILED, StudyMode.EXAM_REVIEW -> {
                        val textToDisplay = proseTextToDisplay
                        if (!textToDisplay.isNullOrBlank()) {
                            val isSavedOffline = streamingText == null && !isIncompleteSavedProse
                            renderFocusedProseStudyItems(
                                activeMode = activeMode,
                                strings = strings,
                                language = language,
                                scopeLabel = savedArtifact?.scopeLabel?.ifBlank { activeScopeLabel } ?: activeScopeLabel,
                                isSavedOffline = isSavedOffline,
                                isIncompleteSavedArtifact = isIncompleteSavedProse,
                                preparedProseBlocks = preparedProseBlocks,
                                onRegenerateIncomplete = if (hasFiles && !isGenerating) {
                                    { onGenerateMode(focusTopic, quizCount, true) }
                                } else null,
                                onSelectPracticeMode = onSelectMode,
                                onNavigateToSourceAnchor = effectiveNavigateToAnchor
                            )
                        } else if (!isGenerating) {
                            item(key = "empty_prose_${activeMode.name}") { renderEmptyState() }
                        }
                    }

                    StudyMode.QA -> {
                        if (qaItems.isEmpty() && !isGenerating) {
                            item(key = "empty_qa") { renderEmptyState() }
                        } else if (qaItems.isNotEmpty()) {
                            item(key = "qa_header_bar") {
                                QaStudyHeaderBar(
                                    count = qaItems.size,
                                    allExpanded = qaAllExpanded == true,
                                    onToggleExpandAll = {
                                        qaAllExpanded = !(qaAllExpanded ?: false)
                                    },
                                    language = language
                                )
                            }
                            itemsIndexed(qaItems, key = { idx, item -> "qa_${idx}_${item.question.hashCode()}" }) { idx, qa ->
                                ExpandableQaCard(
                                    index = idx,
                                    qa = qa,
                                    language = language,
                                    forceExpandState = qaAllExpanded,
                                    pdfFiles = pdfFiles,
                                    pdfPages = pdfPages,
                                    pdfChunks = pdfChunks,
                                    onNavigateToSourceAnchor = effectiveNavigateToAnchor
                                )
                            }
                        }
                    }

                    StudyMode.COMPARISON -> {
                        val table = comparisonTable
                        if (table == null && !isGenerating) {
                            item(key = "empty_comparison") { renderEmptyState() }
                        } else if (table != null) {
                            item(key = "comparison_table") {
                                ComparisonTableCard(
                                    table = table,
                                    language = language,
                                    pdfFiles = pdfFiles,
                                    pdfPages = pdfPages,
                                    pdfChunks = pdfChunks,
                                    onNavigateToSourceAnchor = effectiveNavigateToAnchor
                                )
                            }
                        }
                    }

                    StudyMode.QUIZ -> {
                        val quiz = activeQuiz.quiz
                        if (quiz != null) {
                            item(key = "interactive_quiz_workspace") {
                                InteractiveQuizWorkspace(
                                    activeQuiz = activeQuiz,
                                    strings = strings,
                                    language = language,
                                    onSelectQuizAnswer = onSelectQuizAnswer,
                                    onSubmitQuiz = onSubmitQuiz,
                                    onResetQuiz = onResetQuiz,
                                    onJumpToCitation = onJumpToCitation
                                )
                            }
                        } else if (!isGenerating) {
                            item(key = "empty_quiz") { renderEmptyState() }
                        }

                        renderQuizHistoryItems(
                            quizResults = quizResults,
                            strings = strings,
                            language = language,
                            initiallyExpanded = quiz == null
                        )
                    }

                    StudyMode.FLASHCARDS -> {
                        if (flashcards.isEmpty() && !isGenerating) {
                            item(key = "empty_flashcards") { renderEmptyState() }
                        } else if (flashcards.isNotEmpty()) {
                            item(key = "interactive_flashcards") {
                                InteractiveFlashcardDeck(
                                    cards = flashcards,
                                    strings = strings,
                                    language = language,
                                    onToggleMastery = onToggleFlashcardMastery,
                                    onJumpToCitation = onJumpToCitation
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Preserved public symbol for callers like [com.example.ui.screens.StudyToolsScreen] while
 * delegating rendering to the redesigned Study Hub QuizQuestionCard.
 */
@Composable
fun QuizQuestionCard(
    question: QuizQuestion,
    selectedAnswer: String,
    submitted: Boolean,
    strings: StudyStrings,
    onAnswerChange: (String) -> Unit,
    onJumpToCitation: (String, Int) -> Unit,
    immediateFeedback: Boolean = false
) {
    com.example.ui.components.study.QuizQuestionCard(
        question = question,
        selectedAnswer = selectedAnswer,
        submitted = submitted,
        strings = strings,
        onAnswerChange = onAnswerChange,
        onJumpToCitation = onJumpToCitation,
        immediateFeedback = immediateFeedback
    )
}
