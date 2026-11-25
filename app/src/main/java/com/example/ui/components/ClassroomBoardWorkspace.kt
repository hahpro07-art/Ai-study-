package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.ShortText
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.AppLanguage
import com.example.data.ai.AutonomousTeachingState
import com.example.data.ai.ClassroomBoard
import com.example.data.ai.ClassroomBoardKind
import com.example.data.ai.ProfessorControlAction
import com.example.data.ai.TutorStageFocus
import com.example.domain.voice.AudioPlaybackState
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.studioHairlineBorder
import com.example.ui.viewmodel.AutonomousTutorUiState

/**
 * Large Centerpiece Interactive Smartboard Workspace:
 * - Embeds the Animated Virtual Professor INSIDE the Smartboard (never overlapping content)
 * - Show / Hide Professor toggle (hiding expands the board to 100% width)
 * - True Fullscreen classroom mode with Exit Fullscreen button & safe system-bar insets
 * - Dynamic Multi-Board Tab Strip (Intro, Idea 1..N, Comparison, Practice Q&A, Full Quiz)
 * - Interactive "مخطط الشرح" trigger + live progress %
 * - Dedicated Professor Control Deck (Pause/Resume, Prev/Next Idea, Re-explain, Extra Example,
 *   Simplify, More Detail, Summarize, Questions / Back to Explanation)
 * - Grounded Busy-Time Learning Activities while the professor prepares/prefetches
 */
@Composable
fun ClassroomBoardWorkspace(
    state: AutonomousTutorUiState,
    presentation: ClassroomPresentationState,
    playbackState: AudioPlaybackState,
    studentMicRms: Float,
    language: AppLanguage,
    actions: ClassroomActions,
    onPlayOrResumeVoice: () -> Unit,
    onPauseVoice: () -> Unit,
    onSpeakSegmentAt: (Int) -> Unit,
    onLoadSourcePageBitmap: suspend (fileName: String, pageNumber: Int) -> Bitmap?,
    onJumpToCitation: (fileName: String, pageNumber: Int) -> Unit,
    onRetryScientificImage: (elementId: String) -> Unit,
    onClearSmartboard: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contentBlock: @Composable (Boolean) -> Unit = { inFullscreen ->
        ClassroomBoardCore(
            state = state,
            presentation = presentation,
            playbackState = playbackState,
            studentMicRms = studentMicRms,
            language = language,
            isFullscreen = inFullscreen,
            actions = actions,
            onPlayOrResumeVoice = onPlayOrResumeVoice,
            onPauseVoice = onPauseVoice,
            onSpeakSegmentAt = onSpeakSegmentAt,
            onLoadSourcePageBitmap = onLoadSourcePageBitmap,
            onJumpToCitation = onJumpToCitation,
            onRetryScientificImage = onRetryScientificImage,
            onClearSmartboard = onClearSmartboard,
            modifier = if (inFullscreen) {
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(12.dp)
            } else {
                modifier.fillMaxWidth()
            }
        )
    }

    if (state.isBoardFullscreen) {
        Dialog(
            onDismissRequest = { actions.onSetBoardFullscreen(false) },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            contentBlock(true)
        }
    } else {
        contentBlock(false)
    }

    if (state.showLessonOutlineSheet) {
        LessonOutlineSheet(
            plan = state.preparationPlan,
            boards = state.classroomBoards,
            activeBoardId = state.activeBoardId,
            progressPercent = state.lessonProgressPercent,
            language = language,
            onJumpToIdea = { actions.onJumpToOutlineIdea(it) },
            onSwitchBoard = { actions.onSwitchBoard(it, false) },
            onPrepareLesson = { actions.onPrepareFullLesson(true) },
            onDismiss = { actions.onSetOutlineVisible(false) }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClassroomBoardCore(
    state: AutonomousTutorUiState,
    presentation: ClassroomPresentationState,
    playbackState: AudioPlaybackState,
    studentMicRms: Float,
    language: AppLanguage,
    isFullscreen: Boolean,
    actions: ClassroomActions,
    onPlayOrResumeVoice: () -> Unit,
    onPauseVoice: () -> Unit,
    onSpeakSegmentAt: (Int) -> Unit,
    onLoadSourcePageBitmap: suspend (fileName: String, pageNumber: Int) -> Bitmap?,
    onJumpToCitation: (fileName: String, pageNumber: Int) -> Unit,
    onRetryScientificImage: (elementId: String) -> Unit,
    onClearSmartboard: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val activeBoard = state.activeClassroomBoard
    val isBusy = state.isGeneratingTurn || state.isPrefetchingNextIdea || state.isApplyingProfessorAction

    // Live truthful professor status label
    val professorStateLabel = when {
        state.isGeneratingTurn || state.isApplyingProfessorAction ->
            if (isAr) "يفكر ويجهّز الشرح..." else "Thinking & preparing..."
        state.isPrefetchingNextIdea && !presentation.isSpeaking ->
            if (isAr) "يجهّز الفكرة التالية..." else "Preparing next idea..."
        presentation.isListening ->
            if (isAr) "يستمع لإجابتك..." else "Listening to you..."
        presentation.isSpeaking ->
            if (isAr) "يشرح الآن" else "Explaining live"
        playbackState == AudioPlaybackState.PAUSED ->
            if (isAr) "متوقف مؤقتاً" else "Paused"
        activeBoard?.kind == ClassroomBoardKind.PRACTICE_QA || activeBoard?.kind == ClassroomBoardKind.QUIZ ||
            state.teachingState == AutonomousTeachingState.LISTENING ->
            if (isAr) "يطرح سؤالاً وينتظر إجابتك" else "Asking & awaiting answer"
        else ->
            if (isAr) "جاهز للشرح" else "Ready to teach"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        shape = RoundedCornerShape(if (isFullscreen) 12.dp else 20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier.testTag("interactive_smartboard_workspace")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isFullscreen) Modifier.fillMaxHeight() else Modifier)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. TOP SMARTBOARD HEADER BAR
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.School,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = state.preparationPlan.lessonTitle.ifBlank {
                                state.activeTopic?.topicTitle ?: (if (isAr) "اللوح الذكي التفاعلي" else "Interactive Smartboard")
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (isAr) "التقدم: ${state.lessonProgressPercent}%" else "Progress: ${state.lessonProgressPercent}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (state.prefetchStatusLabel.isNotBlank()) {
                            Text(
                                text = "• ${state.prefetchStatusLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Header utility buttons: Outline, Show/Hide Professor, Fullscreen
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = { actions.onSetOutlineVisible(true) },
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .testTag("open_lesson_outline_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.FormatListBulleted,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isAr) "مخطط الشرح" else "Outline",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }

                    FilledTonalIconButton(
                        onClick = { actions.onToggleProfessorInBoard() },
                        modifier = Modifier.testTag("toggle_professor_in_board_button")
                    ) {
                        Icon(
                            imageVector = if (state.showProfessorInBoard) Icons.Rounded.PersonOff else Icons.Rounded.Person,
                            contentDescription = if (state.showProfessorInBoard) {
                                if (isAr) "إخفاء الأستاذ وتوسيع اللوح" else "Hide Professor & expand board"
                            } else {
                                if (isAr) "إظهار الأستاذ داخل اللوح" else "Show Professor inside board"
                            }
                        )
                    }

                    FilledTonalIconButton(
                        onClick = { actions.onSetBoardFullscreen(!isFullscreen) },
                        modifier = Modifier.testTag("toggle_board_fullscreen_button")
                    ) {
                        Icon(
                            imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                            contentDescription = if (isFullscreen) {
                                if (isAr) "خروج من ملء الشاشة" else "Exit Fullscreen"
                            } else {
                                if (isAr) "تكبير اللوح لملء الشاشة" else "Fullscreen Smartboard"
                            }
                        )
                    }
                }
            }

            // 2. DYNAMIC MULTI-BOARD TAB STRIP
            if (state.classroomBoards.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .testTag("multi_board_tab_strip"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.classroomBoards.forEach { board ->
                        val isSelected = board.id == state.activeBoardId
                        val chipIcon = when (board.kind) {
                            ClassroomBoardKind.INTRO -> Icons.Rounded.AutoAwesome
                            ClassroomBoardKind.CONCEPT -> if (board.isExplained) Icons.Rounded.CheckCircle else Icons.Rounded.School
                            ClassroomBoardKind.EXAMPLE -> Icons.Rounded.Lightbulb
                            ClassroomBoardKind.COMPARISON -> Icons.Rounded.CompareArrows
                            ClassroomBoardKind.PRACTICE_QA -> Icons.Rounded.HelpOutline
                            ClassroomBoardKind.QUIZ -> Icons.Rounded.Quiz
                        }
                        FilterChip(
                            selected = isSelected,
                            onClick = { actions.onSwitchBoard(board.id, false) },
                            leadingIcon = {
                                Icon(
                                    imageVector = chipIcon,
                                    contentDescription = null,
                                    tint = if (board.isExplained && board.kind == ClassroomBoardKind.CONCEPT) SuccessGreen
                                    else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                val shortLabel = when (board.kind) {
                                    ClassroomBoardKind.CONCEPT ->
                                        if (isAr) "الفكرة ${board.conceptIndex + 1}: ${board.title.take(18)}"
                                        else "Idea ${board.conceptIndex + 1}: ${board.title.take(18)}"
                                    else -> board.title
                                }
                                Text(shortLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            modifier = Modifier.testTag("board_tab_${board.id}")
                        )
                    }
                }
            }

            // 3. EMBEDDED PROFESSOR + LARGE SMARTBOARD STAGE (Adaptive Tablet & Phone Layout)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isFullscreen) Modifier.weight(1f) else Modifier.heightIn(min = 380.dp))
            ) {
                val isWideTablet = maxWidth >= 660.dp
                val showProf = state.showProfessorInBoard

                if (isWideTablet && showProf) {
                    // Wide Tablet (e.g. Huawei MatePad 11.5): Non-overlapping Professor bay inside Smartboard beside spacious Board
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        EmbeddedProfessorBay(
                            presentation = presentation,
                            studentMicRms = studentMicRms,
                            statusLabel = professorStateLabel,
                            language = language,
                            compact = false,
                            onHideProfessor = { actions.onToggleProfessorInBoard() },
                            modifier = Modifier.width(235.dp)
                        )
                        SmartboardStageArea(
                            state = state,
                            activeBoard = activeBoard,
                            presentation = presentation,
                            language = language,
                            isFullscreen = isFullscreen,
                            actions = actions,
                            onSpeakSegmentAt = onSpeakSegmentAt,
                            onLoadSourcePageBitmap = onLoadSourcePageBitmap,
                            onJumpToCitation = onJumpToCitation,
                            onRetryScientificImage = onRetryScientificImage,
                            onClearSmartboard = onClearSmartboard,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    // Compact phone OR Professor hidden (100% board width!)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AnimatedVisibility(visible = showProf) {
                            EmbeddedProfessorBay(
                                presentation = presentation,
                                studentMicRms = studentMicRms,
                                statusLabel = professorStateLabel,
                                language = language,
                                compact = true,
                                onHideProfessor = { actions.onToggleProfessorInBoard() },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        SmartboardStageArea(
                            state = state,
                            activeBoard = activeBoard,
                            presentation = presentation,
                            language = language,
                            isFullscreen = isFullscreen,
                            actions = actions,
                            onSpeakSegmentAt = onSpeakSegmentAt,
                            onLoadSourcePageBitmap = onLoadSourcePageBitmap,
                            onJumpToCitation = onJumpToCitation,
                            onRetryScientificImage = onRetryScientificImage,
                            onClearSmartboard = onClearSmartboard,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // 4. GROUNDED BUSY-TIME LEARNING ACTIVITIES (Non-blocking while preparing/prefetching)
            if (isBusy && state.busyActivities.isNotEmpty()) {
                BusyTimeActivityCard(
                    activities = state.busyActivities,
                    statusLabel = state.prefetchStatusLabel,
                    isBusy = true,
                    language = language
                )
            }

            // 5. DEDICATED PROFESSOR CONTROL DECK
            ProfessorControlDeck(
                state = state,
                playbackState = playbackState,
                currentSegmentText = presentation.activeSegment?.spokenText
                    ?: activeBoard?.segments?.getOrNull(state.activeSegmentIndexSaved)?.spokenText
                    ?: activeBoard?.summary.orEmpty(),
                language = language,
                actions = actions,
                onPlayOrResumeVoice = onPlayOrResumeVoice,
                onPauseVoice = onPauseVoice
            )
        }
    }
}

@Composable
private fun EmbeddedProfessorBay(
    presentation: ClassroomPresentationState,
    studentMicRms: Float,
    statusLabel: String,
    language: AppLanguage,
    compact: Boolean,
    onHideProfessor: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    Surface(
        color = Color(0xFF0E2320),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFF1F4E46)),
        modifier = modifier.testTag("embedded_professor_bay")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = Color(0xFF163C35),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (presentation.isSpeaking) Color(0xFF34D399)
                                    else if (presentation.isThinking) Color(0xFFFBBF24)
                                    else Color(0xFF94A3B8)
                                )
                        )
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFE2F7F2),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = onHideProfessor,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Rounded.PersonOff,
                        contentDescription = if (isAr) "إخفاء الأستاذ" else "Hide Professor",
                        tint = Color(0xFF94D2C7),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            AnimatedTutorStudioCard(
                expression = presentation.professorExpression,
                viseme = presentation.effectiveViseme,
                audioAmplitude = presentation.effectiveAudioAmplitude,
                studentMicRms = studentMicRms,
                isSpeaking = presentation.isSpeaking,
                isListening = presentation.isListening,
                isThinking = presentation.isThinking,
                stageFocus = TutorStageFocus.TUTOR_AND_BOARD,
                language = language,
                compactHeight = compact,
                onToggleStageFocus = onHideProfessor,
                modifier = Modifier.fillMaxWidth()
            )

            // Live synchronized caption right under the embedded professor
            val caption = presentation.activeSegment?.displayCaption.orEmpty()
            if (caption.isNotBlank()) {
                Surface(
                    color = Color(0xFF132F2B),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFD9F2EC),
                        maxLines = if (compact) 2 else 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SmartboardStageArea(
    state: AutonomousTutorUiState,
    activeBoard: ClassroomBoard?,
    presentation: ClassroomPresentationState,
    language: AppLanguage,
    isFullscreen: Boolean,
    actions: ClassroomActions,
    onSpeakSegmentAt: (Int) -> Unit,
    onLoadSourcePageBitmap: suspend (fileName: String, pageNumber: Int) -> Bitmap?,
    onJumpToCitation: (fileName: String, pageNumber: Int) -> Unit,
    onRetryScientificImage: (elementId: String) -> Unit,
    onClearSmartboard: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val scrollModifier = if (isFullscreen) Modifier.verticalScroll(rememberScrollState()) else Modifier

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(16.dp),
        border = studioHairlineBorder(),
        modifier = modifier.testTag("smartboard_stage_area")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(scrollModifier)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (activeBoard == null) {
                // Empty pre-preparation call to action
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = if (isAr) "جهّز غرفة الدرس التفاعلية المتعددة الألواح" else "Prepare Interactive Multi-Board Classroom",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isAr) {
                            "سيحلّل الأستاذ محتوى الدرس، يبني مخطط الأفكار، يجهّز الفكرة الأولى للبدء فوراً ويحضّر باقي الأفكار تلقائياً أثناء الشرح."
                        } else {
                            "The professor will analyze the lesson, build the interactive outline, deeply prepare Idea #1, and prefetch the remaining ideas automatically."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { actions.onPrepareFullLesson(false) },
                        enabled = !state.isGeneratingTurn,
                        modifier = Modifier.testTag("prepare_full_lesson_cta")
                    ) {
                        if (state.isGeneratingTurn) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(state.prefetchStatusLabel.ifBlank { if (isAr) "جاري التحضير..." else "Preparing..." })
                        } else {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isAr) "تحضير الدرس وبدء الشرح التفاعلي" else "Prepare Lesson & Start Teaching")
                        }
                    }
                }
                return@Column
            }

            // Board Title + Subtitle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeBoard.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    if (activeBoard.summary.isNotBlank()) {
                        Text(
                            text = activeBoard.summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (state.isApplyingProfessorAction) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }

            // Explicit Relation-to-Previous-Idea Banner (for Idea 2+)
            if (activeBoard.relationToPrevious.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Link,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = activeBoard.relationToPrevious,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }

            when (activeBoard.kind) {
                ClassroomBoardKind.QUIZ -> {
                    InBoardMultiQuizPane(
                        quizState = state.inBoardQuiz,
                        plan = state.preparationPlan,
                        evaluatingQuestionIds = state.evaluatingQuestionIds,
                        language = language,
                        actions = actions
                    )
                }

                ClassroomBoardKind.PRACTICE_QA -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isAr) "أسئلة تطبيقية وتدريبية من الدرس (${activeBoard.questions.size})"
                            else "Lesson Practice Questions (${activeBoard.questions.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        FilledTonalButton(
                            onClick = { actions.onProfessorControlAction(ProfessorControlAction.RETURN_TO_EXPLANATION, "") },
                            modifier = Modifier.testTag("return_to_explanation_button")
                        ) {
                            Text(if (isAr) "العودة للشرح" else "Back to Lesson")
                        }
                    }
                    if (activeBoard.questions.isEmpty()) {
                        Text(
                            text = if (isAr) "ستظهر الأسئلة التطبيقية هنا تلقائياً مع تحضير أفكار الدرس."
                            else "Practice questions will appear here automatically as ideas are prepared.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            activeBoard.questions.forEach { q ->
                                InBoardQuestionCard(
                                    question = q,
                                    isEvaluating = q.id in state.evaluatingQuestionIds,
                                    language = language,
                                    onSubmitAnswer = { ans ->
                                        actions.onSubmitBoardQuestionAnswer(activeBoard.id, q.id, ans)
                                    },
                                    onRevealHint = { actions.onRevealBoardQuestionHint(activeBoard.id, q.id) },
                                    onRetry = { actions.onRetryBoardQuestion(activeBoard.id, q.id) },
                                    onReviewRelatedIdea = { ideaIdx -> actions.onJumpToOutlineIdea(ideaIdx) }
                                )
                            }
                        }
                    }
                }

                else -> {
                    // INTRO / CONCEPT / COMPARISON BOARD
                    if (activeBoard.boardElements.isNotEmpty()) {
                        DynamicSmartboardCanvas(
                            elements = activeBoard.boardElements,
                            activeLinkedElementIds = presentation.activeLinkedElementIds,
                            isProfessorSpeaking = presentation.isSpeaking,
                            generatingImageElementIds = state.generatingImageElementIds,
                            imageErrorsByElementId = state.imageErrorsByElementId,
                            language = language,
                            onLoadSourcePageBitmap = onLoadSourcePageBitmap,
                            onJumpToCitation = onJumpToCitation,
                            onRetryScientificImage = onRetryScientificImage,
                            onClearBoard = onClearSmartboard,
                            segments = activeBoard.segments,
                            activeSegmentIndex = presentation.activeSegmentIndex,
                            segmentProgress = presentation.segmentProgress
                        )
                    }

                    // Structured Key Points
                    if (activeBoard.keyPoints.isNotEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (isAr) "النقاط الأساسية في هذه اللوحة" else "Key Takeaways",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                activeBoard.keyPoints.forEach { pt ->
                                    Text(
                                        text = "• $pt",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        }
                    }

                    // Key Definitions
                    if (activeBoard.definitions.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (isAr) "المفاهيم والتعريفات المهمة" else "Key Definitions",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            activeBoard.definitions.forEach { def ->
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.32f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            text = def.term,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = def.definition,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Worked Examples
                    if (activeBoard.examples.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (isAr) "أمثلة تطبيقية مشروحة" else "Worked Examples",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            activeBoard.examples.forEachIndexed { idx, ex ->
                                Surface(
                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "${idx + 1}. $ex",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Interactive Clickable Spoken Script Segments (tap any point to hear professor explain from there)
                    if (activeBoard.segments.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (isAr) "فقرات الشرح الصوتي (اضغط على أي فقرة للشرح منها)" else "Spoken Explanation Segments (tap any segment to play)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            activeBoard.segments.forEachIndexed { idx, seg ->
                                val isCurrent = idx == presentation.activeSegmentIndex || idx == state.activeSegmentIndexSaved
                                Surface(
                                    color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    else MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(
                                        width = if (isCurrent) 1.5.dp else 1.dp,
                                        color = if (isCurrent) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            actions.onRecordSegmentPosition(activeBoard.id, idx)
                                            onSpeakSegmentAt(idx)
                                        }
                                        .testTag("board_segment_${activeBoard.id}_$idx")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.VolumeUp,
                                            contentDescription = null,
                                            tint = if (isCurrent) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .padding(top = 2.dp)
                                                .size(18.dp)
                                        )
                                        Text(
                                            text = seg.displayCaption.ifBlank { seg.spokenText },
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Inline Idea Understanding Questions right inside the Concept Board
                    if (activeBoard.questions.isNotEmpty()) {
                        HorizontalDivider()
                        Text(
                            text = if (isAr) "تحقق من فهمك لهذه الفكرة" else "Check Your Understanding",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            activeBoard.questions.forEach { q ->
                                InBoardQuestionCard(
                                    question = q,
                                    isEvaluating = q.id in state.evaluatingQuestionIds,
                                    language = language,
                                    onSubmitAnswer = { ans ->
                                        actions.onSubmitBoardQuestionAnswer(activeBoard.id, q.id, ans)
                                    },
                                    onRevealHint = { actions.onRevealBoardQuestionHint(activeBoard.id, q.id) },
                                    onRetry = { actions.onRetryBoardQuestion(activeBoard.id, q.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfessorControlDeck(
    state: AutonomousTutorUiState,
    playbackState: AudioPlaybackState,
    currentSegmentText: String,
    language: AppLanguage,
    actions: ClassroomActions,
    onPlayOrResumeVoice: () -> Unit,
    onPauseVoice: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    val isSpeaking = playbackState == AudioPlaybackState.PLAYING || playbackState == AudioPlaybackState.LOADING
    val isOnQuestionBoard = state.activeClassroomBoard?.kind == ClassroomBoardKind.PRACTICE_QA ||
        state.activeClassroomBoard?.kind == ClassroomBoardKind.QUIZ
    val busyAction = state.isApplyingProfessorAction || state.isGeneratingTurn

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        border = studioHairlineBorder(),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("professor_control_deck")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Primary Playback & Idea Navigation Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { actions.onProfessorControlAction(ProfessorControlAction.PREVIOUS_IDEA, currentSegmentText) },
                    enabled = !busyAction && state.classroomBoards.size > 1,
                    modifier = Modifier.testTag("ctrl_prev_idea")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(if (isAr) "الفكرة السابقة" else "Prev")
                }

                Button(
                    onClick = { if (isSpeaking) onPauseVoice() else onPlayOrResumeVoice() },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ctrl_play_pause_professor")
                ) {
                    Icon(
                        imageVector = if (isSpeaking) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = when {
                            isSpeaking -> if (isAr) "إيقاف مؤقت" else "Pause"
                            playbackState == AudioPlaybackState.PAUSED -> if (isAr) "استكمال الشرح" else "Resume"
                            else -> if (isAr) "بدء الشرح الصوتي" else "Play Voice"
                        }
                    )
                }

                OutlinedButton(
                    onClick = { actions.onProfessorControlAction(ProfessorControlAction.NEXT_IDEA, currentSegmentText) },
                    enabled = !busyAction && state.classroomBoards.size > 1,
                    modifier = Modifier.testTag("ctrl_next_idea")
                ) {
                    Text(if (isAr) "الفكرة التالية" else "Next")
                    Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }

            // Targeted Professor Pedagogical Actions Row
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AssistChip(
                    onClick = { actions.onProfessorControlAction(ProfessorControlAction.RE_EXPLAIN_CURRENT, currentSegmentText) },
                    enabled = !busyAction,
                    leadingIcon = { Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(if (isAr) "أعد هذه النقطة فقط" else "Re-explain Point") },
                    modifier = Modifier.testTag("ctrl_reexplain_point")
                )
                AssistChip(
                    onClick = { actions.onProfessorControlAction(ProfessorControlAction.EXTRA_EXAMPLE, currentSegmentText) },
                    enabled = !busyAction,
                    leadingIcon = { Icon(Icons.Rounded.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(if (isAr) "مثال إضافي" else "Extra Example") },
                    modifier = Modifier.testTag("ctrl_extra_example")
                )
                AssistChip(
                    onClick = { actions.onProfessorControlAction(ProfessorControlAction.SIMPLIFY_IDEA, currentSegmentText) },
                    enabled = !busyAction,
                    leadingIcon = { Icon(Icons.Rounded.ShortText, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(if (isAr) "تبسيط الفكرة" else "Simplify") },
                    modifier = Modifier.testTag("ctrl_simplify_idea")
                )
                AssistChip(
                    onClick = { actions.onProfessorControlAction(ProfessorControlAction.MORE_DETAIL, currentSegmentText) },
                    enabled = !busyAction,
                    leadingIcon = { Icon(Icons.Rounded.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(if (isAr) "تعمّق أكثر" else "More Detail") },
                    modifier = Modifier.testTag("ctrl_more_detail")
                )
                AssistChip(
                    onClick = { actions.onProfessorControlAction(ProfessorControlAction.SUMMARIZE_IDEA, currentSegmentText) },
                    enabled = !busyAction,
                    leadingIcon = { Icon(Icons.Rounded.Summarize, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(if (isAr) "تلخيص الفكرة" else "Summarize") },
                    modifier = Modifier.testTag("ctrl_summarize_idea")
                )
                if (isOnQuestionBoard) {
                    AssistChip(
                        onClick = { actions.onProfessorControlAction(ProfessorControlAction.RETURN_TO_EXPLANATION, currentSegmentText) },
                        leadingIcon = { Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(if (isAr) "العودة للشرح السابق" else "Back to Lesson") },
                        modifier = Modifier.testTag("ctrl_return_to_explanation")
                    )
                } else {
                    AssistChip(
                        onClick = { actions.onProfessorControlAction(ProfessorControlAction.JUMP_TO_QUESTIONS, currentSegmentText) },
                        enabled = state.classroomBoards.isNotEmpty(),
                        leadingIcon = { Icon(Icons.Rounded.HelpOutline, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(if (isAr) "الانتقال للأسئلة" else "Jump to Questions") },
                        modifier = Modifier.testTag("ctrl_jump_questions")
                    )
                }
            }
        }
    }
}
