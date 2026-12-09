package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import android.graphics.Bitmap
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.AiCompletenessValidator
import com.example.data.ai.AutonomousTeachingStyle
import com.example.data.ai.ComparisonTableData
import com.example.data.ai.Explanation3DScene
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.QaItem
import com.example.data.ai.QuizQuestionType
import com.example.data.ai.TopicCoverageStatus
import com.example.data.ai.WhiteboardInteractionEntry
import com.example.data.ai.WhiteboardLesson
import com.example.data.ai.WhiteboardSlide
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.remote.QuizResult
import com.example.data.remote.StudyArtifact
import com.example.data.remote.StudyFlashcard
import com.example.data.remote.StudyMode
import com.example.domain.pdf.PdfSourceNavigator
import com.example.domain.rag.PdfCitation
import com.example.domain.rag.PdfSourceAnchor
import com.example.domain.rag.RagRetriever
import com.example.domain.voice.CloudTtsResult
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder
import com.example.ui.viewmodel.ActiveQuizUiState
import com.example.ui.viewmodel.AutonomousTutorUiState

@OptIn(ExperimentalLayoutApi::class)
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
    whiteboardTurns: Map<Int, List<WhiteboardInteractionEntry>> = emptyMap(),
    isProfessorEvaluating: Boolean = false,
    whiteboardFeedbackError: String? = null,
    latestProfessorReplyEventId: String? = null,
    autonomousTutorState: AutonomousTutorUiState = AutonomousTutorUiState(),
    streamingText: String?,
    isGenerating: Boolean,
    errorMessage: String?,
    availableTopics: List<com.example.data.local.KnowledgeTopicEntity> = emptyList(),
    selectedStudyTopicIds: Set<String> = emptySet(),
    wholeStudyProgress: com.example.domain.intelligence.WholeStudyProgressUpdate? = null,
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
    val modeLabels = listOf(
        StudyMode.EXPLAIN to strings.modeExplain,
        StudyMode.WHITEBOARD to strings.modeWhiteboard,
        StudyMode.EXPLAIN_3D to strings.modeExplain3D,
        StudyMode.SUMMARY to strings.modeSummary,
        StudyMode.SIMPLIFIED to strings.modeSimplified,
        StudyMode.DETAILED to strings.modeDetailed,
        StudyMode.QA to strings.modeQa,
        StudyMode.QUIZ to strings.modeQuiz,
        StudyMode.FLASHCARDS to strings.modeFlashcards,
        StudyMode.COMPARISON to strings.modeComparison,
        StudyMode.EXAM_REVIEW to strings.modeExamReview
    )

    var focusTopic by remember { mutableStateOf("") }
    var quizCount by remember { mutableIntStateOf(8) }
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
    val whiteboardLesson = remember(savedArtifact?.content, activeMode) {
        if (activeMode == StudyMode.WHITEBOARD) savedArtifact?.content?.let { WhiteboardLesson.fromJson(it) }
        else null
    }
    val hasFiles = pdfFiles.isNotEmpty()

    var showModePickerMenu by remember { mutableStateOf(false) }
    var showScopePickerMenu by remember { mutableStateOf(false) }
    var showTopicFilterDrawer by remember { mutableStateOf(false) }
    val activeModeLabel = remember(activeMode, modeLabels) {
        modeLabels.firstOrNull { it.first == activeMode }?.second ?: strings.modeExplain
    }
    val activeScopeLabel = remember(scopeFileId, pdfFiles, strings.allFilesUnified) {
        if (scopeFileId == null) strings.allFilesUnified
        else pdfFiles.firstOrNull { it.id == scopeFileId }?.displayName ?: strings.allFilesUnified
    }
    val isArLang = language == AppLanguage.AR

    Column(modifier = modifier.fillMaxSize()) {
        // 1. ERGONOMIC 1-TAP STUDY MODE SWITCHER + ALL-11-MODES PICKER
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // "All 11 Modes" Compact Menu Button (preserves study_mode_grouped_picker_button & dropdown tags)
            Box {
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { showModePickerMenu = true }
                        .testTag("study_mode_grouped_picker_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = when (activeMode) {
                                StudyMode.WHITEBOARD -> Icons.Rounded.RecordVoiceOver
                                StudyMode.EXPLAIN_3D -> Icons.Rounded.ViewInAr
                                else -> Icons.Rounded.AutoAwesome
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = activeModeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                DropdownMenu(
                    expanded = showModePickerMenu,
                    onDismissRequest = { showModePickerMenu = false }
                ) {
                    modeLabels.forEach { (mode, label) ->
                        val isSelected = activeMode == mode
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = label,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            trailingIcon = if (isSelected) {
                                { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp)) }
                            } else null,
                            onClick = {
                                onSelectMode(mode)
                                showModePickerMenu = false
                            },
                            modifier = Modifier.testTag("study_mode_${mode.key.lowercase()}")
                        )
                    }
                }
            }

            // Direct 1-Tap Horizontal Pill Bar for Quick Mode Switching (No Dropdown Hunting!)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                modeLabels.forEach { (mode, label) ->
                    val isSelected = activeMode == mode
                    Surface(
                        onClick = { onSelectMode(mode) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        // 2. STICKY ACTION & SCOPE DOCK (Generate button stays pinned and never scrolls away!)
        if (activeMode != StudyMode.WHITEBOARD) {
            val hasExistingResult = when (activeMode) {
                StudyMode.QUIZ -> activeQuiz.quiz != null
                StudyMode.FLASHCARDS -> flashcards.isNotEmpty()
                else -> savedArtifact != null
            }
            val supportsWholeDocScope = com.example.domain.intelligence.WholeDocumentStudyEngine
                .supportsMultiStageWholeCoverage(activeMode)
            val scopedMainTopics = remember(availableTopics, scopeFileId) {
                if (scopeFileId == null) emptyList()
                else availableTopics.filter { it.documentId == scopeFileId && it.level == 0 }
                    .sortedBy { it.orderIndex }
            }
            val scopeBadgeText = when (selectedStudyTopicIds.size) {
                0 -> if (isArLang) "النطاق: الملف بالكامل" else "Scope: Entire PDF"
                1 -> if (isArLang) "النطاق: موضوع واحد" else "Scope: 1 topic"
                else -> if (isArLang) "النطاق: ${selectedStudyTopicIds.size} مواضيع" else "Scope: ${selectedStudyTopicIds.size} topics"
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Left: Scope & Topic Filter Toggle + File Picker + Model Pill
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            // File Scope Selector (when > 1 PDF)
                            if (pdfFiles.size > 1) {
                                Box {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = studioHairlineBorder(0.6f),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { showScopePickerMenu = true }
                                            .testTag("study_scope_grouped_picker_button")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.FolderOpen,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = activeScopeLabel.take(12),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1
                                            )
                                            Icon(
                                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                                contentDescription = null,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }

                                    DropdownMenu(
                                        expanded = showScopePickerMenu,
                                        onDismissRequest = { showScopePickerMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    strings.allFilesUnified,
                                                    fontWeight = if (scopeFileId == null) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            trailingIcon = if (scopeFileId == null) {
                                                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                            } else null,
                                            onClick = {
                                                onSelectScopeFile(null)
                                                showScopePickerMenu = false
                                            }
                                        )
                                        pdfFiles.forEach { file ->
                                            val isSelected = scopeFileId == file.id
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        file.displayName,
                                                        maxLines = 1,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                                    )
                                                },
                                                trailingIcon = if (isSelected) {
                                                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                                } else null,
                                                onClick = {
                                                    onSelectScopeFile(file.id)
                                                    showScopePickerMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            // Collapsible Topic Scope Filter Pill
                            if (supportsWholeDocScope && scopeFileId != null) {
                                Surface(
                                    onClick = { showTopicFilterDrawer = !showTopicFilterDrawer },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selectedStudyTopicIds.isNotEmpty() || showTopicFilterDrawer) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    modifier = Modifier.testTag("study_scope_indicator_label")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = if (scopedMainTopics.isNotEmpty()) "$scopeBadgeText ▾" else scopeBadgeText,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.secondary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = selectedModel.shortLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(onClick = onOpenAiEngineClick)
                                        .padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Spacer(Modifier.width(8.dp))

                        // Right: Pinned Primary Generate / Regenerate Button
                        Button(
                            onClick = { onGenerateMode(focusTopic, quizCount, hasExistingResult) },
                            enabled = !isGenerating && hasFiles,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier
                                .height(36.dp)
                                .testTag("generate_study_mode_button")
                        ) {
                            if (isGenerating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = when (activeMode) {
                                        StudyMode.EXPLAIN_3D -> Icons.Rounded.ViewInAr
                                        else -> Icons.Rounded.AutoAwesome
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = when (activeMode) {
                                    StudyMode.QUIZ -> strings.generateQuiz
                                    StudyMode.FLASHCARDS -> strings.generateFlashcards
                                    else -> if (savedArtifact != null) strings.regenerate else strings.generateNow
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Mode-specific inline parameters (Focus input for 3D/Comparison, or Question Count for Quiz)
                    if (activeMode == StudyMode.COMPARISON || activeMode == StudyMode.EXPLAIN_3D) {
                        OutlinedTextField(
                            value = focusTopic,
                            onValueChange = { focusTopic = it },
                            placeholder = {
                                Text(
                                    if (activeMode == StudyMode.EXPLAIN_3D) strings.explain3DFocusHint
                                    else strings.comparisonFocusHint,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            },
                            singleLine = true,
                            leadingIcon = {
                                Icon(
                                    imageVector = if (activeMode == StudyMode.EXPLAIN_3D) Icons.Rounded.ViewInAr
                                    else Icons.Rounded.CompareArrows,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("study_mode_focus_input")
                        )
                    }

                    if (activeMode == StudyMode.QUIZ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(strings.quizQuestionCount, style = MaterialTheme.typography.labelSmall)
                            listOf(5, 8, 12).forEach { count ->
                                FilterChip(
                                    selected = quizCount == count,
                                    onClick = { quizCount = count },
                                    label = { Text("$count", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }

                    // Progressive-Disclosure Topic Filter Row (expands on tap or when a topic is active)
                    AnimatedVisibility(
                        visible = supportsWholeDocScope && scopeFileId != null &&
                            scopedMainTopics.isNotEmpty() &&
                            (showTopicFilterDrawer || selectedStudyTopicIds.isNotEmpty())
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = selectedStudyTopicIds.isEmpty(),
                                onClick = onClearStudyTopicSelection,
                                label = {
                                    Text(
                                        if (isArLang) "الملف بالكامل" else "Entire PDF",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag("study_scope_entire_pdf_chip")
                            )
                            scopedMainTopics.forEach { topic ->
                                val isPicked = topic.topicId in selectedStudyTopicIds
                                FilterChip(
                                    selected = isPicked,
                                    onClick = { onToggleStudyTopicSelection(topic.topicId) },
                                    label = {
                                        Text(
                                            text = topic.title.take(28),
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1
                                        )
                                    },
                                    modifier = Modifier.testTag("study_scope_topic_chip_${topic.topicId}")
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        // Hoist background-parsed, cached, incrementally-streamed prose blocks so LazyColumn
        // virtualizes long AI explanations (100s of blocks) at 60-120fps without Main-Thread stalls.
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

        // Main Mode Content (Clean & Focused — no duplicate mode header!)
        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {

            if (!errorMessage.isNullOrBlank()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiActionableErrorCard(
                            message = errorMessage,
                            language = language,
                            onOpenAiEngineClick = onOpenAiEngineClick,
                            onRetry = if (hasFiles && !isGenerating) ({
                                // When partial batches are saved, retry resumes strictly from the failed batch (forceRefresh = false)
                                onGenerateMode(focusTopic, quizCount, !wholeStudyPartialResumeAvailable)
                            }) else null
                        )
                        if (wholeStudyPartialResumeAvailable && hasFiles && !isGenerating) {
                            FilledTonalButton(
                                onClick = { onGenerateMode(focusTopic, quizCount, false) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("resume_whole_study_batches_button")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (language == AppLanguage.AR) "استئناف من آخر دفعة متبقية (دون إعادة المكتمل)"
                                    else "Resume Remaining Batches (Keep Completed)"
                                )
                            }
                        }
                    }
                }
            }

            if (isGenerating && streamingText == null) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("study_generation_progress_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.4.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = wholeStudyProgress?.statusMessage ?: strings.generatingWithAi,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (wholeStudyProgress != null && wholeStudyProgress.totalUnits > 1) {
                                        Text(
                                            text = if (language == AppLanguage.AR) {
                                                "التغطية التدريجية: ${wholeStudyProgress.completedUnits} / ${wholeStudyProgress.totalUnits} دفعة مكتملة"
                                            } else {
                                                "Staged coverage: ${wholeStudyProgress.completedUnits} / ${wholeStudyProgress.totalUnits} batches completed"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                        )
                                    }
                                }
                            }
                            if (wholeStudyProgress != null && wholeStudyProgress.totalUnits > 1) {
                                LinearProgressIndicator(
                                    progress = { wholeStudyProgress.fraction.coerceIn(0.04f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            // Mode-specific renderer
            when (activeMode) {
                StudyMode.WHITEBOARD -> {
                    item {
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
                            onOpen3DLab = { onSelectMode(StudyMode.EXPLAIN_3D) },
                            onOpenAiEngineClick = onOpenAiEngineClick,
                            classroomActions = classroomActions
                        )
                    }
                }

                StudyMode.EXPLAIN_3D -> {
                    val scene = scene3D
                    if (scene != null && (scene.nodes.isNotEmpty() || scene.fallback2DStrokes.isNotEmpty())) {
                        item {
                            Explanation3DSceneCard(
                                scene = scene,
                                strings = strings,
                                language = language,
                                onJumpToCitation = onJumpToCitation
                            )
                        }
                    } else if (!isGenerating) {
                        item { ModeEmptyHintCard(strings, hasFiles) }
                    }
                }

                StudyMode.EXPLAIN, StudyMode.SUMMARY, StudyMode.SIMPLIFIED,
                StudyMode.DETAILED, StudyMode.EXAM_REVIEW -> {
                    val textToDisplay = proseTextToDisplay
                    if (!textToDisplay.isNullOrBlank()) {
                        val isSavedOffline = streamingText == null && !isIncompleteSavedProse
                        val onRegenerate = if (hasFiles && !isGenerating) {
                            { onGenerateMode(focusTopic, quizCount, true) }
                        } else null

                        // Status banner header item (incomplete warning or saved-offline badge)
                        if (isIncompleteSavedProse || isSavedOffline) {
                            item(key = "prose_status_${activeMode.name}") {
                                ProseStudyStatusHeader(
                                    strings = strings,
                                    language = language,
                                    isSavedOffline = isSavedOffline,
                                    isIncompleteSavedArtifact = isIncompleteSavedProse,
                                    onRegenerate = onRegenerate
                                )
                            }
                        }

                        if (preparedProseBlocks == null) {
                            item(key = "prose_formatting_spinner_${activeMode.name}") {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    border = studioHairlineBorder(),
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Text(
                                            text = if (language == AppLanguage.AR) "جارٍ تنسيق الشرح الأكاديمي..." else "Formatting academic explanation...",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            if (preparedProseBlocks.size > 1) {
                                item(key = "prose_idea_count_${activeMode.name}") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (isArLang) "الأفكار والمحاور المنظمة" else "Structured Study Ideas",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer
                                        ) {
                                            Text(
                                                text = if (isArLang) "${preparedProseBlocks.size} بطاقات أفكار" else "${preparedProseBlocks.size} Idea Cards",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            // Virtualized block-level rendering: Each block is a distinct numbered Idea Card!
                            itemsIndexed(
                                items = preparedProseBlocks,
                                key = { idx, _ -> "prose_${activeMode.name}_b_$idx" }
                            ) { idx, preparedBlock ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = studioHairlineBorder(0.65f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                                            ) {
                                                Text(
                                                    text = String.format("%02d", idx + 1),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            Text(
                                                text = if (isArLang) "محور الفكرة ${idx + 1}" else "Idea Block ${idx + 1}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        BilingualEducationalBlockItem(
                                            prepared = preparedBlock,
                                            language = language,
                                            bodyStyle = MaterialTheme.typography.bodyLarge,
                                            textColor = MaterialTheme.colorScheme.onSurface,
                                            onNavigateToSourceAnchor = effectiveNavigateToAnchor
                                        )
                                    }
                                }
                            }
                        }
                    } else if (!isGenerating) {
                        item { ModeEmptyHintCard(strings, hasFiles) }
                    }
                }

                StudyMode.QA -> {
                    if (qaItems.isEmpty() && !isGenerating) {
                        item { ModeEmptyHintCard(strings, hasFiles) }
                    } else {
                        items(qaItems) { qa ->
                            ExpandableQaCard(
                                qa = qa,
                                language = language,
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
                        item { ModeEmptyHintCard(strings, hasFiles) }
                    } else if (table != null) {
                        item {
                            ComparisonTableCard(
                                table = table,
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
                        if (activeQuiz.submitted) {
                            item {
                                val total = quiz.questions.size.coerceAtLeast(1)
                                val pct = (activeQuiz.score * 100) / total
                                val semantic = MaterialTheme.scholarColors
                                Surface(
                                    color = if (pct >= 70) semantic.successContainer
                                    else MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(ScholarRadius.md),
                                    border = studioHairlineBorder(0.65f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = strings.quizScoreTitle(activeQuiz.score, total, pct),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (pct >= 70) semantic.onSuccessContainer else MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                        OutlinedButton(onClick = onResetQuiz) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(strings.retakeQuiz)
                                        }
                                    }
                                }
                            }
                        }

                        items(quiz.questions, key = { it.id }) { q ->
                            QuizQuestionCard(
                                question = q,
                                selectedAnswer = activeQuiz.selectedAnswers[q.id].orEmpty(),
                                submitted = activeQuiz.submitted,
                                strings = strings,
                                onAnswerChange = { onSelectQuizAnswer(q.id, it) },
                                onJumpToCitation = onJumpToCitation
                            )
                        }

                        if (!activeQuiz.submitted) {
                            item {
                                Button(
                                    onClick = onSubmitQuiz,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("submit_quiz_button")
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(strings.submitQuiz)
                                }
                            }
                        }
                    } else if (!isGenerating) {
                        item { ModeEmptyHintCard(strings, hasFiles) }
                    }

                    // Past Quiz Results History
                    if (quizResults.isNotEmpty()) {
                        item {
                            Text(
                                text = strings.quizHistory,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                        items(quizResults, key = { it.id }) { res ->
                            Surface(
                                shape = RoundedCornerShape(ScholarRadius.sm),
                                color = MaterialTheme.colorScheme.surface,
                                border = studioHairlineBorder(0.72f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(res.quizTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            res.summaryNote,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = "${res.percentage}%",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (res.percentage >= 70) MaterialTheme.scholarColors.success else MaterialTheme.colorScheme.secondary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                StudyMode.FLASHCARDS -> {
                    if (flashcards.isEmpty() && !isGenerating) {
                        item { ModeEmptyHintCard(strings, hasFiles) }
                    } else if (flashcards.isNotEmpty()) {
                        item {
                            InteractiveFlashcardDeck(
                                cards = flashcards,
                                strings = strings,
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

@Composable
private fun ProseStudyStatusHeader(
    strings: StudyStrings,
    language: AppLanguage,
    isSavedOffline: Boolean,
    isIncompleteSavedArtifact: Boolean = false,
    onRegenerate: (() -> Unit)? = null
) {
    if (isIncompleteSavedArtifact) {
        Surface(
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (language == AppLanguage.AR)
                        "هذا الشرح المحفوظ مسبقاً مبتور أو غير مكتمل."
                    else "This previously saved explanation appears incomplete.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
                if (onRegenerate != null) {
                    TextButton(
                        onClick = onRegenerate,
                        modifier = Modifier.testTag("regenerate_incomplete_artifact_button")
                    ) {
                        Text(
                            text = if (language == AppLanguage.AR) "إعادة التوليد الكامل" else "Regenerate Full",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    } else if (isSavedOffline) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(8.dp)
        ) {
            Text(
                text = strings.savedOfflineBadge,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun ExpandableQaCard(
    qa: QaItem,
    language: AppLanguage,
    pdfFiles: List<PdfFileEntity> = emptyList(),
    pdfPages: List<PdfPageEntity> = emptyList(),
    pdfChunks: List<PdfChunkEntity> = emptyList(),
    onNavigateToSourceAnchor: (PdfSourceAnchor) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val qaAnchor = remember(qa, pdfFiles, pdfPages, pdfChunks) {
        if (qa.fileName.isBlank()) null
        else PdfSourceNavigator.resolveAnchorAgainstMaterial(
            anchor = PdfSourceAnchor(
                documentName = qa.fileName,
                pageNumber = qa.pageNumber,
                exactQuote = qa.question,
                extractedText = qa.answer
            ),
            files = pdfFiles,
            pages = pdfPages,
            chunks = pdfChunks
        )
    }

    Card(
        onClick = { expanded = !expanded },
        shape = RoundedCornerShape(16.dp),
        border = studioHairlineBorder(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BilingualInlineText(
                    rawText = qa.question,
                    language = language,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (qaAnchor != null) {
                    AiSourceDot(
                        anchor = qaAnchor,
                        onNavigateToSource = onNavigateToSourceAnchor
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider()
                    BilingualEducationalText(
                        rawText = qa.answer,
                        language = language,
                        bodyStyle = MaterialTheme.typography.bodyMedium,
                        pdfFiles = pdfFiles,
                        pdfPages = pdfPages,
                        pdfChunks = pdfChunks,
                        fallbackAnchors = listOfNotNull(qaAnchor),
                        onNavigateToSourceAnchor = onNavigateToSourceAnchor
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComparisonTableCard(
    table: ComparisonTableData,
    pdfFiles: List<PdfFileEntity> = emptyList(),
    pdfPages: List<PdfPageEntity> = emptyList(),
    pdfChunks: List<PdfChunkEntity> = emptyList(),
    onNavigateToSourceAnchor: (PdfSourceAnchor) -> Unit
) {
    val resolvedAnchors = remember(table.citations, pdfFiles, pdfPages, pdfChunks) {
        table.citations
            .mapNotNull { PdfSourceAnchor.fromStorageString(it) }
            .map { raw ->
                PdfSourceNavigator.resolveAnchorAgainstMaterial(
                    anchor = raw,
                    files = pdfFiles,
                    pages = pdfPages,
                    chunks = pdfChunks
                )
            }
    }
    Card(
        shape = RoundedCornerShape(18.dp),
        border = studioHairlineBorder(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = table.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (resolvedAnchors.isNotEmpty()) {
                    AiSourceDotsRow(
                        anchors = resolvedAnchors,
                        onNavigateToSource = onNavigateToSourceAnchor
                    )
                }
            }

            // Horizontally scrollable crisp academic table
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            ) {
                // Header row
                Row(
                    modifier = Modifier.background(MaterialTheme.colorScheme.primaryContainer)
                ) {
                    table.columns.forEach { col ->
                        Text(
                            text = col,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .width(170.dp)
                                .padding(10.dp)
                        )
                    }
                }
                table.rows.forEachIndexed { rIdx, rowCells ->
                    Row(
                        modifier = Modifier.background(
                            if (rIdx % 2 == 0) MaterialTheme.colorScheme.surface
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        )
                    ) {
                        rowCells.forEachIndexed { cIdx, cell ->
                            Text(
                                text = cell,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (cIdx == 0) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier
                                    .width(170.dp)
                                    .padding(10.dp)
                            )
                        }
                    }
                    HorizontalDivider()
                }
            }

            if (table.takeaway.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = table.takeaway,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuizQuestionCard(
    question: com.example.data.ai.QuizQuestion,
    selectedAnswer: String,
    submitted: Boolean,
    strings: StudyStrings,
    onAnswerChange: (String) -> Unit,
    onJumpToCitation: (String, Int) -> Unit,
    immediateFeedback: Boolean = false
) {
    val showResult = submitted || (immediateFeedback && selectedAnswer.isNotBlank() &&
        (question.type == QuizQuestionType.MCQ || question.type == QuizQuestionType.TRUE_FALSE))

    val isRight = showResult && when (question.type) {
        QuizQuestionType.MCQ, QuizQuestionType.TRUE_FALSE ->
            selectedAnswer.trim().equals(question.correctAnswer.trim(), ignoreCase = true)
        QuizQuestionType.FILL_BLANK -> {
            val u = RagRetriever.normalizeForSearch(selectedAnswer)
            val e = RagRetriever.normalizeForSearch(question.correctAnswer)
            u.isNotBlank() && (u == e || u.contains(e) || e.contains(u))
        }
        QuizQuestionType.SHORT_ANSWER -> {
            val u = RagRetriever.normalizeForSearch(selectedAnswer)
            val e = RagRetriever.normalizeForSearch(question.correctAnswer)
            val tokens = e.split(" ").filter { it.length >= 3 }.distinct()
            u.isNotBlank() && (if (tokens.isEmpty()) u.contains(e) else tokens.count { u.contains(it) } >= (tokens.size * 0.4).toInt().coerceAtLeast(1))
        }
        QuizQuestionType.MATCHING -> {
            if (question.matchingPairs.isEmpty()) false
            else {
                val chosenMap = selectedAnswer.split(";;").mapNotNull { entry ->
                    val parts = entry.split("=>")
                    if (parts.size == 2) parts[0].trim() to parts[1].trim() else null
                }.toMap()
                question.matchingPairs.all { (l, r) -> chosenMap[l]?.equals(r, ignoreCase = true) == true }
            }
        }
    }

    val semantic = MaterialTheme.scholarColors
    Card(
        shape = RoundedCornerShape(ScholarRadius.md),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = if (showResult) BorderStroke(1.5.dp, if (isRight) semantic.success else MaterialTheme.colorScheme.error) else studioHairlineBorder(0.75f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Q${question.id} • ${question.type.name.replace("_", " ")}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    if (question.topicTag.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = question.topicTag.take(24),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                if (showResult) {
                    Text(
                        text = if (isRight) strings.quizCorrect else strings.quizIncorrect,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isRight) semantic.success else MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Text(
                text = question.question,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )

            when (question.type) {
                QuizQuestionType.SHORT_ANSWER, QuizQuestionType.FILL_BLANK -> {
                    OutlinedTextField(
                        value = selectedAnswer,
                        onValueChange = onAnswerChange,
                        enabled = !submitted,
                        placeholder = {
                            Text(
                                if (question.type == QuizQuestionType.FILL_BLANK) strings.examFillBlankHint
                                else strings.quizShortAnswerHint
                            )
                        },
                        singleLine = question.type == QuizQuestionType.FILL_BLANK,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quiz_text_input_${question.id}")
                    )
                }

                QuizQuestionType.MATCHING -> {
                    val shuffledRight = remember(question.id, question.matchingPairs) {
                        question.matchingPairs.map { it.second }.sorted()
                    }
                    val chosenMap = remember(selectedAnswer) {
                        selectedAnswer.split(";;").mapNotNull { entry ->
                            val parts = entry.split("=>")
                            if (parts.size == 2) parts[0].trim() to parts[1].trim() else null
                        }.toMap().toMutableMap()
                    }
                    Text(
                        text = strings.examMatchInstruction,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    question.matchingPairs.forEachIndexed { idx, (leftTerm, _) ->
                        val currentRight = chosenMap[leftTerm].orEmpty()
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${idx + 1}. $leftTerm",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    shuffledRight.forEach { candidateRight ->
                                        FilterChip(
                                            selected = currentRight == candidateRight,
                                            enabled = !submitted,
                                            onClick = {
                                                val next = chosenMap.toMutableMap()
                                                next[leftTerm] = candidateRight
                                                val encoded = next.entries.joinToString(";;") { "${it.key}=>${it.value}" }
                                                onAnswerChange(encoded)
                                            },
                                            label = { Text(candidateRight, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                QuizQuestionType.MCQ, QuizQuestionType.TRUE_FALSE -> {
                    question.options.forEach { option ->
                        val chosen = selectedAnswer == option
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (chosen) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !submitted) { onAnswerChange(option) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = chosen,
                                    onClick = if (!submitted) ({ onAnswerChange(option) }) else null
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(option, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }

            if (showResult) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val modelText = if (question.type == QuizQuestionType.MATCHING && question.matchingPairs.isNotEmpty()) {
                            question.matchingPairs.joinToString(" • ") { "${it.first} → ${it.second}" }
                        } else question.correctAnswer
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${strings.quizModelAnswer} $modelText",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            if (question.fileName.isNotBlank()) {
                                AiSourceDot(
                                    anchor = PdfSourceAnchor(
                                        documentName = question.fileName,
                                        pageNumber = question.pageNumber,
                                        exactQuote = question.question,
                                        extractedText = question.explanation
                                    ),
                                    onNavigateToSource = { anchor ->
                                        onJumpToCitation(anchor.documentName, anchor.pageNumber)
                                    }
                                )
                            }
                        }
                        Text(text = question.explanation, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun InteractiveFlashcardDeck(
    cards: List<StudyFlashcard>,
    strings: StudyStrings,
    onToggleMastery: (StudyFlashcard, Boolean) -> Unit,
    onJumpToCitation: (String, Int) -> Unit
) {
    var currentIndex by remember(cards.size) { mutableIntStateOf(0) }
    val safeIndex = currentIndex.coerceIn(0, cards.lastIndex)
    val card = cards[safeIndex]
    var flipped by remember(card.id) { mutableStateOf(false) }
    val masteredTotal = cards.count { it.mastered }
    val citation = remember(card.citation) { PdfCitation.fromStorageString(card.citation) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Mastery progress bar
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = strings.masteredCount(masteredTotal, cards.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = strings.cardProgress(safeIndex + 1, cards.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LinearProgressIndicator(
                progress = { masteredTotal.toFloat() / cards.size.coerceAtLeast(1) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp))
            )
        }

        // Flippable Flashcard
        Card(
            onClick = { flipped = !flipped },
            shape = RoundedCornerShape(22.dp),
            border = studioHairlineBorder(),
            colors = CardDefaults.cardColors(
                containerColor = if (flipped) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .testTag("flashcard_flip_surface")
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(22.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (flipped) card.back else card.front,
                        style = if (flipped) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleLarge,
                        fontWeight = if (flipped) FontWeight.Normal else FontWeight.Bold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Flip,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = strings.tapToFlip,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (citation != null) {
                            AiSourceDot(
                                anchor = PdfSourceAnchor(
                                    documentName = citation.fileName,
                                    pageNumber = citation.pageNumber,
                                    exactQuote = card.front,
                                    extractedText = card.back
                                ),
                                onNavigateToSource = { anchor ->
                                    onJumpToCitation(anchor.documentName, anchor.pageNumber)
                                }
                            )
                        }
                    }
                }
            }
        }

        // Mastery & Navigation Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = {
                    onToggleMastery(card, false)
                    flipped = false
                    if (safeIndex < cards.lastIndex) currentIndex++
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Text(strings.needsReview)
            }
            Button(
                onClick = {
                    onToggleMastery(card, true)
                    flipped = false
                    if (safeIndex < cards.lastIndex) currentIndex++
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(strings.markMastered)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            FilledTonalButton(
                onClick = { flipped = false; currentIndex = (safeIndex - 1).coerceAtLeast(0) },
                enabled = safeIndex > 0
            ) {
                Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = null)
            }
            FilledTonalButton(
                onClick = { flipped = false; currentIndex = (safeIndex + 1).coerceAtMost(cards.lastIndex) },
                enabled = safeIndex < cards.lastIndex
            ) {
                Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = null)
            }
        }
    }
}

@Composable
private fun ModeEmptyHintCard(strings: StudyStrings, hasFiles: Boolean) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = studioHairlineBorder(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                Icons.Rounded.Summarize,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp)
            )
            Text(
                text = if (hasFiles) strings.generateNow else strings.noPdfsHint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
