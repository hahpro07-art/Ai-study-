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
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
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
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.core.AppLanguage
import com.example.data.ai.AutonomousTeachingState
import com.example.data.ai.ClassroomBoard
import com.example.data.ai.ClassroomBoardKind
import com.example.data.ai.IdeaTeachingStatus
import com.example.data.ai.ProfessorControlAction
import com.example.data.ai.ProfessorDockSide
import com.example.data.ai.TutorStageFocus
import com.example.domain.tutor.ClassroomTimelineEngine
import com.example.domain.voice.AudioPlaybackState
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.studioHairlineBorder
import com.example.ui.viewmodel.AutonomousTutorUiState

private val ClassroomRoomBg = Color(0xFF071613)
private val ClassroomToolbarBg = Color(0xFF0D2420)
private val ClassroomToolbarBorder = Color(0xFF1F4E46)
private val ClassroomInkPrimary = Color(0xFFEDF7F4)
private val ClassroomInkMuted = Color(0xFF9AC9BF)
private val ClassroomAccentGold = Color(0xFFFFD54F)

/**
 * Full-Screen University Virtual Classroom & Interactive Smartboard Workspace:
 * - True edge-to-edge fullscreen mode (zero outer card margins; board fills 82-100% of tablet width)
 * - Side-standing Virtual Professor docked cleanly on RIGHT or LEFT edge (1-tap flip & show/hide)
 * - Real-time synchronized progressive drawing (`ClassroomTimelineEngine`) linked to spoken segments
 * - Interactive tap-to-explain drawn parts + 1-tap Redraw Diagram + Offline Voice Picker shortcut
 * - Strict 5-state Idea Completeness Guard preventing premature advancement before an idea finishes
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
    val isAr = language == AppLanguage.AR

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
                    .background(ClassroomRoomBg)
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
            val dialogView = LocalView.current
            DisposableEffect(dialogView) {
                val window = (dialogView.parent as? DialogWindowProvider)?.window
                val controller = window?.let { WindowCompat.getInsetsController(it, dialogView) }
                controller?.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller?.hide(WindowInsetsCompat.Type.systemBars())
                onDispose {
                    controller?.show(WindowInsetsCompat.Type.systemBars())
                }
            }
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

    // Strict Idea Completeness Guard Dialog: prevents skipping unfinished points accidentally
    if (!state.pendingIncompleteGuardTargetBoardId.isNullOrBlank()) {
        AlertDialog(
            onDismissRequest = { actions.onDismissIncompleteGuard() },
            icon = {
                Icon(
                    Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary
                )
            },
            title = {
                Text(
                    text = if (isAr) "لم يكتمل شرح الفكرة الحالية بعد" else "Current Idea Not Yet Completed",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isAr) {
                            "لضمان فهم كامل ومتسلسل، لم يُكمل الأستاذ بعد النقاط التالية في هذه الفكرة:"
                        } else {
                            "To guarantee complete understanding, the professor has not finished these points yet:"
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    state.pendingIncompleteGuardMissingPoints.take(5).forEach { missing ->
                        Text(
                            text = "• $missing",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { actions.onCompleteRemainingPoints() },
                    modifier = Modifier.testTag("guard_complete_remaining_button")
                ) {
                    Text(if (isAr) "أكمل النقاط المتبقية" else "Complete Remaining Points")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { actions.onConfirmForceNextIdea() },
                    modifier = Modifier.testTag("guard_force_next_idea_button")
                ) {
                    Text(if (isAr) "انتقال يدوي على أي حال" else "Move Anyway")
                }
            }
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
    val activeIdeaNode = remember(activeBoard, state.preparationPlan) {
        activeBoard?.let { b ->
            state.preparationPlan.mainIdeas.firstOrNull { it.ideaIndex == b.conceptIndex }
        }
    }
    val completenessAudit = remember(activeBoard, activeIdeaNode, state.activeSegmentIndexSaved) {
        activeBoard?.let { b ->
            ClassroomTimelineEngine.evaluateIdeaCompleteness(
                board = b,
                ideaNode = activeIdeaNode,
                activeSegmentIndex = state.activeSegmentIndexSaved
            )
        }
    }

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
            if (isAr) "يشرح ويرسم الآن" else "Explaining & drawing"
        playbackState == AudioPlaybackState.PAUSED ->
            if (isAr) "متوقف مؤقتاً" else "Paused"
        activeBoard?.kind == ClassroomBoardKind.PRACTICE_QA || activeBoard?.kind == ClassroomBoardKind.QUIZ ||
            state.teachingState == AutonomousTeachingState.LISTENING ->
            if (isAr) "يطرح سؤالاً وينتظر إجابتك" else "Asking & awaiting answer"
        else ->
            if (isAr) "جاهز للشرح" else "Ready to teach"
    }

    val stageBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isFullscreen) Modifier.fillMaxHeight() else Modifier)
                .padding(horizontal = if (isFullscreen) 0.dp else 12.dp, vertical = if (isFullscreen) 0.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (isFullscreen) 4.dp else 10.dp)
        ) {
            // 1. TOP SMARTBOARD HEADER BAR (Edge-to-Edge Slim Glass Bar in Fullscreen)
            if (isFullscreen) {
                Surface(
                    color = ClassroomToolbarBg,
                    border = BorderStroke(0.8.dp, ClassroomToolbarBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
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
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.School,
                                    contentDescription = null,
                                    tint = ClassroomAccentGold,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = activeBoard?.title ?: state.preparationPlan.lessonTitle.ifBlank {
                                        state.activeTopic?.topicTitle ?: (if (isAr) "الفصل الافتراضي" else "Virtual Classroom")
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ClassroomInkPrimary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                activeBoard?.let { b ->
                                    IdeaStatusPill(
                                        status = b.teachingStatus,
                                        coveredCount = completenessAudit?.coveredPoints?.size ?: 0,
                                        requiredCount = completenessAudit?.requiredPoints?.size ?: 0,
                                        isAr = isAr,
                                        darkSurface = true
                                    )
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { actions.onSetOutlineVisible(true) },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .testTag("open_lesson_outline_button")
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.FormatListBulleted,
                                        contentDescription = if (isAr) "مخطط الشرح" else "Lesson Outline",
                                        tint = ClassroomInkPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { actions.onOpenVoicePicker() },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .testTag("open_voice_picker_fullscreen_button")
                                ) {
                                    Icon(
                                        Icons.Rounded.GraphicEq,
                                        contentDescription = if (isAr) "اختيار صوت الأستاذ المحلي" else "Select Offline Voice",
                                        tint = ClassroomAccentGold,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { actions.onFlipProfessorSide() },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .testTag("flip_professor_side_button")
                                ) {
                                    Icon(
                                        Icons.Rounded.SwapHoriz,
                                        contentDescription = if (isAr) "تبديل جهة الأستاذ (يمين/يسار)" else "Flip Professor Left/Right",
                                        tint = ClassroomInkPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { actions.onToggleProfessorInBoard() },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .testTag("toggle_professor_in_board_button")
                                ) {
                                    Icon(
                                        imageVector = if (state.showProfessorInBoard) Icons.Rounded.PersonOff else Icons.Rounded.Person,
                                        contentDescription = if (state.showProfessorInBoard) {
                                            if (isAr) "إخفاء الأستاذ وتوسيع اللوح 100%" else "Hide Professor (100% board)"
                                        } else {
                                            if (isAr) "إظهار الأستاذ على طرف اللوح" else "Show Professor"
                                        },
                                        tint = ClassroomInkPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { actions.onSetBoardFullscreen(false) },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .testTag("toggle_board_fullscreen_button")
                                ) {
                                    Icon(
                                        Icons.Rounded.FullscreenExit,
                                        contentDescription = if (isAr) "خروج من ملء الشاشة" else "Exit Fullscreen",
                                        tint = ClassroomInkPrimary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }

                        if (state.classroomBoards.isNotEmpty()) {
                            ClassroomBoardTabStrip(
                                boards = state.classroomBoards,
                                activeBoardId = state.activeBoardId,
                                isAr = isAr,
                                darkSurface = true,
                                onSelectBoard = { actions.onSwitchBoard(it, false) }
                            )
                        }
                    }
                }
            } else {
                // Inline (non-fullscreen) Header with prominent Enter Fullscreen Virtual Classroom CTA
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                        state.activeTopic?.topicTitle ?: (if (isAr) "الفصل الافتراضي واللوح الذكي" else "Virtual Classroom & Smartboard")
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
                                activeBoard?.let { b ->
                                    IdeaStatusPill(
                                        status = b.teachingStatus,
                                        coveredCount = completenessAudit?.coveredPoints?.size ?: 0,
                                        requiredCount = completenessAudit?.requiredPoints?.size ?: 0,
                                        isAr = isAr,
                                        darkSurface = false
                                    )
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalIconButton(
                                onClick = { actions.onOpenVoicePicker() },
                                modifier = Modifier.testTag("open_voice_picker_inline_button")
                            ) {
                                Icon(
                                    Icons.Rounded.GraphicEq,
                                    contentDescription = if (isAr) "أصوات الأستاذ المحلية" else "Offline Professor Voices"
                                )
                            }
                            FilledTonalIconButton(
                                onClick = { actions.onFlipProfessorSide() },
                                modifier = Modifier.testTag("flip_professor_side_inline_button")
                            ) {
                                Icon(
                                    Icons.Rounded.SwapHoriz,
                                    contentDescription = if (isAr) "تبديل جهة الأستاذ" else "Flip Professor Side"
                                )
                            }
                            FilledTonalIconButton(
                                onClick = { actions.onToggleProfessorInBoard() },
                                modifier = Modifier.testTag("toggle_professor_in_board_button")
                            ) {
                                Icon(
                                    imageVector = if (state.showProfessorInBoard) Icons.Rounded.PersonOff else Icons.Rounded.Person,
                                    contentDescription = if (state.showProfessorInBoard) {
                                        if (isAr) "إخفاء الأستاذ وتوسيع اللوح" else "Hide Professor"
                                    } else {
                                        if (isAr) "إظهار الأستاذ" else "Show Professor"
                                    }
                                )
                            }
                        }
                    }

                    // Prominent Hero Button: Enter True Full-Screen Virtual Classroom + Lesson Outline
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { actions.onSetBoardFullscreen(true) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 46.dp)
                                .testTag("toggle_board_fullscreen_button")
                        ) {
                            Icon(Icons.Rounded.Fullscreen, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isAr) "دخول الفصل الافتراضي بملء الشاشة" else "Enter Fullscreen Virtual Classroom",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        FilledTonalButton(
                            onClick = { actions.onSetOutlineVisible(true) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 46.dp)
                                .testTag("open_lesson_outline_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.FormatListBulleted,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (isAr) "مخطط الشرح" else "Outline")
                        }
                    }

                    if (state.classroomBoards.isNotEmpty()) {
                        ClassroomBoardTabStrip(
                            boards = state.classroomBoards,
                            activeBoardId = state.activeBoardId,
                            isAr = isAr,
                            darkSurface = false,
                            onSelectBoard = { actions.onSwitchBoard(it, false) }
                        )
                    }
                }
            }

            // 2. MANDATORY HORIZONTAL SIBLING ROW: 80% FULL-HEIGHT SMARTBOARD + 20% FULL-BODY STANDING PROFESSOR
            // Never collapses vertically below the board; both siblings share the exact same Row & fill available height.
            val isRtlLayout = LocalLayoutDirection.current == LayoutDirection.Rtl
            val showProf = state.showProfessorInBoard
            val placeProfessorFirst = if (isRtlLayout) {
                state.professorDockSide == ProfessorDockSide.RIGHT
            } else {
                state.professorDockSide == ProfessorDockSide.LEFT
            }
            val pointTowardLeft = state.professorDockSide == ProfessorDockSide.RIGHT

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isFullscreen) Modifier.weight(1f) else Modifier.height(540.dp))
                    .padding(horizontal = if (isFullscreen) 4.dp else 0.dp)
                    .testTag("classroom_stage_horizontal_row"),
                horizontalArrangement = Arrangement.spacedBy(if (isFullscreen) 6.dp else 8.dp),
                verticalAlignment = Alignment.Top
            ) {
                if (showProf && placeProfessorFirst) {
                    EmbeddedProfessorBay(
                        presentation = presentation,
                        studentMicRms = studentMicRms,
                        statusLabel = professorStateLabel,
                        language = language,
                        isFullscreen = isFullscreen,
                        pointTowardLeft = pointTowardLeft,
                        onFlipSide = { actions.onFlipProfessorSide() },
                        onHideProfessor = { actions.onToggleProfessorInBoard() },
                        modifier = Modifier
                            .weight(0.20f)
                            .fillMaxHeight()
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
                    modifier = Modifier
                        .weight(if (showProf) 0.80f else 1f)
                        .fillMaxHeight()
                )

                if (showProf && !placeProfessorFirst) {
                    EmbeddedProfessorBay(
                        presentation = presentation,
                        studentMicRms = studentMicRms,
                        statusLabel = professorStateLabel,
                        language = language,
                        isFullscreen = isFullscreen,
                        pointTowardLeft = pointTowardLeft,
                        onFlipSide = { actions.onFlipProfessorSide() },
                        onHideProfessor = { actions.onToggleProfessorInBoard() },
                        modifier = Modifier
                            .weight(0.20f)
                            .fillMaxHeight()
                    )
                }
            }

            // 3. GROUNDED BUSY-TIME ACTIVITIES (inline only when preparing, keeping fullscreen board maximal)
            if (!isFullscreen && isBusy && state.busyActivities.isNotEmpty()) {
                BusyTimeActivityCard(
                    activities = state.busyActivities,
                    statusLabel = state.prefetchStatusLabel,
                    isBusy = true,
                    language = language
                )
            }

            // 4. DEDICATED PROFESSOR CONTROL DECK (Compact dark dock in Fullscreen, full deck inline)
            ProfessorControlDeck(
                state = state,
                playbackState = playbackState,
                currentSegmentText = presentation.activeSegment?.spokenText
                    ?: activeBoard?.segments?.getOrNull(state.activeSegmentIndexSaved)?.spokenText
                    ?: activeBoard?.summary.orEmpty(),
                language = language,
                isFullscreen = isFullscreen,
                actions = actions,
                onPlayOrResumeVoice = onPlayOrResumeVoice,
                onPauseVoice = onPauseVoice
            )
        }
    }

    if (isFullscreen) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(ClassroomRoomBg)
                .testTag("interactive_smartboard_workspace")
        ) {
            stageBody()
        }
    } else {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
            shape = RoundedCornerShape(18.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = modifier.testTag("interactive_smartboard_workspace")
        ) {
            stageBody()
        }
    }
}

@Composable
private fun IdeaStatusPill(
    status: IdeaTeachingStatus,
    coveredCount: Int,
    requiredCount: Int,
    isAr: Boolean,
    darkSurface: Boolean
) {
    val label = when (status) {
        IdeaTeachingStatus.NOT_STARTED -> if (isAr) "لم تبدأ" else "Not Started"
        IdeaTeachingStatus.PREPARING -> if (isAr) "تحضير..." else "Preparing"
        IdeaTeachingStatus.READY -> if (isAr) "جاهزة" else "Ready"
        IdeaTeachingStatus.TEACHING -> if (isAr) "قيد الشرح" else "Teaching"
        IdeaTeachingStatus.COMPLETED -> if (isAr) "مكتملة ✓" else "Completed ✓"
    }
    val tint = when (status) {
        IdeaTeachingStatus.COMPLETED -> SuccessGreen
        IdeaTeachingStatus.TEACHING -> if (darkSurface) ClassroomAccentGold else MaterialTheme.colorScheme.primary
        IdeaTeachingStatus.READY -> Color(0xFF4DD0E1)
        IdeaTeachingStatus.PREPARING -> Color(0xFFFFB74D)
        IdeaTeachingStatus.NOT_STARTED -> if (darkSurface) ClassroomInkMuted else MaterialTheme.colorScheme.onSurfaceVariant
    }
    val coverageSuffix = if (requiredCount > 0) " • $coveredCount/$requiredCount" else ""
    Surface(
        color = tint.copy(alpha = if (darkSurface) 0.18f else 0.14f),
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(0.8.dp, tint.copy(alpha = 0.45f))
    ) {
        Text(
            text = "$label$coverageSuffix",
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun ClassroomBoardTabStrip(
    boards: List<ClassroomBoard>,
    activeBoardId: String,
    isAr: Boolean,
    darkSurface: Boolean,
    onSelectBoard: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .testTag("multi_board_tab_strip"),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        boards.forEach { board ->
            val isSelected = board.id == activeBoardId
            val isDone = board.teachingStatus == IdeaTeachingStatus.COMPLETED || board.isExplained
            val chipIcon = when (board.kind) {
                ClassroomBoardKind.INTRO -> Icons.Rounded.AutoAwesome
                ClassroomBoardKind.CONCEPT -> if (isDone) Icons.Rounded.CheckCircle else Icons.Rounded.School
                ClassroomBoardKind.EXAMPLE -> Icons.Rounded.Lightbulb
                ClassroomBoardKind.COMPARISON -> Icons.Rounded.CompareArrows
                ClassroomBoardKind.PRACTICE_QA -> Icons.Rounded.HelpOutline
                ClassroomBoardKind.QUIZ -> Icons.Rounded.Quiz
            }
            FilterChip(
                selected = isSelected,
                onClick = { onSelectBoard(board.id) },
                colors = if (darkSurface) {
                    FilterChipDefaults.filterChipColors(
                        containerColor = Color(0xFF102A25),
                        labelColor = ClassroomInkMuted,
                        selectedContainerColor = Color(0xFF1C4A40),
                        selectedLabelColor = ClassroomInkPrimary
                    )
                } else {
                    FilterChipDefaults.filterChipColors()
                },
                leadingIcon = {
                    Icon(
                        imageVector = chipIcon,
                        contentDescription = null,
                        tint = when {
                            isDone && board.kind == ClassroomBoardKind.CONCEPT -> SuccessGreen
                            darkSurface && isSelected -> ClassroomAccentGold
                            darkSurface -> ClassroomInkMuted
                            else -> MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(15.dp)
                    )
                },
                label = {
                    val shortLabel = when (board.kind) {
                        ClassroomBoardKind.CONCEPT ->
                            if (isAr) "الفكرة ${board.conceptIndex + 1}: ${board.title.take(18)}"
                            else "Idea ${board.conceptIndex + 1}: ${board.title.take(18)}"
                        else -> board.title
                    }
                    Text(shortLabel, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                modifier = Modifier.testTag("board_tab_${board.id}")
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
    isFullscreen: Boolean,
    pointTowardLeft: Boolean,
    onFlipSide: () -> Unit,
    onHideProfessor: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    Surface(
        color = Color(0xFF0C201D),
        shape = RoundedCornerShape(if (isFullscreen) 10.dp else 14.dp),
        border = BorderStroke(1.dp, ClassroomToolbarBorder),
        modifier = modifier.testTag("embedded_professor_bay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = Color(0xFF153932),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        presentation.isSpeaking -> Color(0xFF34D399)
                                        presentation.isThinking -> Color(0xFFFBBF24)
                                        else -> Color(0xFF94A3B8)
                                    }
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
                Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                    IconButton(
                        onClick = onFlipSide,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Rounded.SwapHoriz,
                            contentDescription = if (isAr) "تبديل جهة الأستاذ" else "Flip Side",
                            tint = Color(0xFF94D2C7),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    IconButton(
                        onClick = onHideProfessor,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Rounded.PersonOff,
                            contentDescription = if (isAr) "إخفاء الأستاذ" else "Hide Professor",
                            tint = Color(0xFF94D2C7),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            // Full-body standing professor fills the vertical 20% column beside the Smartboard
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
                compactHeight = false,
                standingFullBody = true,
                pointTowardLeft = pointTowardLeft,
                onToggleStageFocus = onHideProfessor,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )

            // Compact synchronized live caption strip beneath standing professor
            val caption = presentation.activeSegment?.displayCaption.orEmpty()
            if (caption.isNotBlank()) {
                Surface(
                    color = Color(0xFF132F2B),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(0.8.dp, ClassroomAccentGold.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFE6F7F2),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(6.dp)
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
    val useTabbedFixedStage = activeBoard != null &&
        activeBoard.kind != ClassroomBoardKind.QUIZ &&
        activeBoard.kind != ClassroomBoardKind.PRACTICE_QA
    var stageTabIndex by remember(activeBoard?.id) { mutableIntStateOf(0) }

    // Compute real-time synchronized whiteboard drawing timeline for the active board
    val effectiveSegIndex = when {
        presentation.activeSegmentIndex >= 0 -> presentation.activeSegmentIndex
        else -> state.activeSegmentIndexSaved.coerceAtLeast(0)
    }
    val effectiveSegProgress = if (presentation.isSpeaking) {
        presentation.segmentProgress
    } else if (activeBoard != null && effectiveSegIndex in activeBoard.spokenSegmentIndices) {
        1f
    } else {
        0.92f
    }
    val timelineState = remember(
        activeBoard,
        effectiveSegIndex,
        effectiveSegProgress,
        presentation.isSpeaking,
        state.redrawTriggerCounter
    ) {
        activeBoard?.let { board ->
            ClassroomTimelineEngine.computeTimelineState(
                board = board,
                activeSegmentIndex = effectiveSegIndex,
                segmentProgress = effectiveSegProgress,
                revealAllCompleted = board.teachingStatus == IdeaTeachingStatus.COMPLETED && !presentation.isSpeaking
            )
        }
    }

    val stageContainerColor = if (isFullscreen) Color(0xFF0A1B18) else MaterialTheme.colorScheme.surfaceContainerLowest
    val stageTitleColor = if (isFullscreen) ClassroomInkPrimary else MaterialTheme.colorScheme.onSurface
    val stageSubColor = if (isFullscreen) ClassroomInkMuted else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        color = stageContainerColor,
        shape = RoundedCornerShape(if (isFullscreen) 10.dp else 14.dp),
        border = if (isFullscreen) BorderStroke(1.dp, ClassroomToolbarBorder) else studioHairlineBorder(),
        modifier = modifier.testTag("smartboard_stage_area")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (!useTabbedFixedStage) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(if (isFullscreen) 6.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(if (isFullscreen) 6.dp else 8.dp)
        ) {
            if (activeBoard == null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = if (isFullscreen) ClassroomAccentGold else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(38.dp)
                    )
                    Text(
                        text = if (isAr) "جهّز الفصل الافتراضي واللوح الذكي" else "Prepare Fullscreen Virtual Classroom",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = stageTitleColor
                    )
                    Text(
                        text = if (isAr) {
                            "سيحلّل الأستاذ محتوى الدرس، يبني مخطط الأفكار، ويرسم المخططات خطوة بخطوة متزامنة مع الشرح الصوتي."
                        } else {
                            "The professor will analyze the lesson, build the interactive outline, and draw step-by-step diagrams synchronized with voice."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = stageSubColor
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

            // Board Title + Subtitle (Compact in Fullscreen so visual chalkboard dominates!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeBoard.title,
                        style = if (isFullscreen) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = stageTitleColor
                    )
                    if (activeBoard.summary.isNotBlank()) {
                        Text(
                            text = activeBoard.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = stageSubColor
                        )
                    }
                }
                if (state.isApplyingProfessorAction) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = if (isFullscreen) ClassroomAccentGold else MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Explicit Relation-to-Previous-Idea Banner (for Idea 2+)
            if (activeBoard.relationToPrevious.isNotBlank()) {
                Surface(
                    color = if (isFullscreen) Color(0xFF143630) else MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Link,
                            contentDescription = null,
                            tint = if (isFullscreen) ClassroomAccentGold else MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = activeBoard.relationToPrevious,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = if (isFullscreen) ClassroomInkPrimary else MaterialTheme.colorScheme.onTertiaryContainer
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
                            fontWeight = FontWeight.Bold,
                            color = stageTitleColor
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
                            color = stageSubColor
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
                    // Clean Classroom Stage Switcher: keeps the Chalkboard Drawing Canvas fixed & full-height
                    // without turning the virtual classroom into a long scrolled webpage!
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .testTag("smartboard_stage_tabs"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val tabs = listOf(
                            0 to (if (isAr) "اللوح والرسم" else "Board & Drawing"),
                            1 to (if (isAr) "النقاط والأمثلة" else "Notes & Examples"),
                            2 to (if (isAr) "فقرات الشرح (${activeBoard.segments.size})" else "Segments (${activeBoard.segments.size})"),
                            3 to (if (isAr) "أسئلة الفكرة (${activeBoard.questions.size})" else "Idea Qs (${activeBoard.questions.size})")
                        )
                        tabs.forEach { (idx, label) ->
                            FilterChip(
                                selected = stageTabIndex == idx,
                                onClick = { stageTabIndex = idx },
                                colors = if (isFullscreen) {
                                    FilterChipDefaults.filterChipColors(
                                        containerColor = Color(0xFF102A25),
                                        labelColor = ClassroomInkMuted,
                                        selectedContainerColor = Color(0xFF1E5246),
                                        selectedLabelColor = ClassroomAccentGold
                                    )
                                } else {
                                    FilterChipDefaults.filterChipColors()
                                },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold) },
                                modifier = Modifier.testTag("smartboard_stage_tab_$idx")
                            )
                        }
                    }

                    when (stageTabIndex) {
                        0 -> {
                            // CENTERPIECE FIXED CHALKBOARD: fills full remaining vertical & horizontal space (80% sibling)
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
                                activeSegmentIndex = effectiveSegIndex,
                                segmentProgress = effectiveSegProgress,
                                timelineState = timelineState,
                                fullBleed = true,
                                onRedrawDiagrams = { actions.onRedrawActiveDiagram() },
                                onTapElementPrimitive = { elementId, primitiveIndex ->
                                    val cues = ClassroomTimelineEngine.resolveEffectiveCues(activeBoard)
                                    val matchingCue = cues.firstOrNull { cue ->
                                        cue.targetElementId == elementId &&
                                            (primitiveIndex in cue.primitiveIndices || cue.primitiveIndices.isEmpty())
                                    }
                                    val targetSegIdx = matchingCue?.segmentIndex
                                        ?: activeBoard.segments.indexOfFirst { elementId in it.linkedElementIds }
                                            .takeIf { it >= 0 }
                                        ?: 0
                                    if (activeBoard.segments.isNotEmpty()) {
                                        val clamped = targetSegIdx.coerceIn(0, activeBoard.segments.lastIndex)
                                        actions.onRecordSegmentPosition(activeBoard.id, clamped)
                                        onSpeakSegmentAt(clamped)
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                        }

                        1 -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (activeBoard.keyPoints.isNotEmpty()) {
                                    Surface(
                                        color = if (isFullscreen) Color(0xFF102823) else MaterialTheme.colorScheme.surfaceContainerLow,
                                        shape = RoundedCornerShape(12.dp),
                                        border = if (isFullscreen) BorderStroke(0.8.dp, ClassroomToolbarBorder) else null,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Text(
                                                text = if (isAr) "النقاط الأساسية في هذه اللوحة" else "Key Takeaways",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isFullscreen) ClassroomAccentGold else MaterialTheme.colorScheme.primary
                                            )
                                            activeBoard.keyPoints.forEach { pt ->
                                                Text(
                                                    text = "• $pt",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = stageTitleColor
                                                )
                                            }
                                        }
                                    }
                                }
                                if (activeBoard.definitions.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = if (isAr) "المفاهيم والتعريفات المهمة" else "Key Definitions",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isFullscreen) Color(0xFF4DD0E1) else MaterialTheme.colorScheme.secondary
                                        )
                                        activeBoard.definitions.forEach { def ->
                                            Surface(
                                                color = if (isFullscreen) Color(0xFF112D28) else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.32f),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(10.dp)) {
                                                    Text(
                                                        text = def.term,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = FontWeight.Bold,
                                                        color = stageTitleColor
                                                    )
                                                    Text(
                                                        text = def.definition,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = stageSubColor
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                if (activeBoard.examples.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = if (isAr) "أمثلة تطبيقية مشروحة" else "Worked Examples",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isFullscreen) ClassroomAccentGold else MaterialTheme.colorScheme.tertiary
                                        )
                                        activeBoard.examples.forEachIndexed { idx, ex ->
                                            Surface(
                                                color = if (isFullscreen) Color(0xFF132F28) else MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = "${idx + 1}. $ex",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = stageTitleColor,
                                                    modifier = Modifier.padding(10.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        2 -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (isAr) "فقرات الشرح المتزامنة مع الرسم (اضغط على أي فقرة للبدء منها)"
                                    else "Drawing-Synchronized Spoken Segments (tap any segment to play)",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = stageTitleColor
                                )
                                activeBoard.segments.forEachIndexed { idx, seg ->
                                    val isCurrent = idx == effectiveSegIndex
                                    val isCompleted = idx in activeBoard.spokenSegmentIndices
                                    Surface(
                                        color = when {
                                            isCurrent && isFullscreen -> Color(0xFF1A433A)
                                            isCurrent -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                            isFullscreen -> Color(0xFF0F2521)
                                            else -> MaterialTheme.colorScheme.surfaceContainerLow
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(
                                            width = if (isCurrent) 1.5.dp else 1.dp,
                                            color = when {
                                                isCurrent && isFullscreen -> ClassroomAccentGold
                                                isCurrent -> MaterialTheme.colorScheme.primary
                                                isFullscreen -> ClassroomToolbarBorder
                                                else -> MaterialTheme.colorScheme.outlineVariant
                                            }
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
                                                imageVector = if (isCompleted && !isCurrent) Icons.Rounded.CheckCircle else Icons.AutoMirrored.Rounded.VolumeUp,
                                                contentDescription = null,
                                                tint = when {
                                                    isCompleted && !isCurrent -> SuccessGreen
                                                    isCurrent && isFullscreen -> ClassroomAccentGold
                                                    isCurrent -> MaterialTheme.colorScheme.primary
                                                    isFullscreen -> ClassroomInkMuted
                                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier
                                                    .padding(top = 2.dp)
                                                    .size(18.dp)
                                            )
                                            Text(
                                                text = seg.displayCaption.ifBlank { seg.spokenText },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = stageTitleColor,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (activeBoard.questions.isEmpty()) {
                                    Text(
                                        text = if (isAr) "لا توجد أسئلة فورية لهذه اللوحة؛ استخدم تبويب الاختبار لاختبار MCQ شامل."
                                        else "No inline checkpoint questions on this board; use the Quiz tab for a full MCQ test.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = stageSubColor
                                    )
                                } else {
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
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfessorControlDeck(
    state: AutonomousTutorUiState,
    playbackState: AudioPlaybackState,
    currentSegmentText: String,
    language: AppLanguage,
    isFullscreen: Boolean,
    actions: ClassroomActions,
    onPlayOrResumeVoice: () -> Unit,
    onPauseVoice: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    val isSpeaking = playbackState == AudioPlaybackState.PLAYING || playbackState == AudioPlaybackState.LOADING
    val isOnQuestionBoard = state.activeClassroomBoard?.kind == ClassroomBoardKind.PRACTICE_QA ||
        state.activeClassroomBoard?.kind == ClassroomBoardKind.QUIZ
    val busyAction = state.isApplyingProfessorAction || state.isGeneratingTurn

    val chipColors = if (isFullscreen) {
        AssistChipDefaults.assistChipColors(
            containerColor = Color(0xFF12302B),
            labelColor = ClassroomInkPrimary,
            leadingIconContentColor = ClassroomAccentGold
        )
    } else {
        AssistChipDefaults.assistChipColors()
    }

    Surface(
        color = if (isFullscreen) ClassroomToolbarBg else MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(if (isFullscreen) 0.dp else 14.dp),
        border = if (isFullscreen) BorderStroke(0.8.dp, ClassroomToolbarBorder) else studioHairlineBorder(),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isFullscreen) Modifier.navigationBarsPadding() else Modifier)
            .testTag("professor_control_deck")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = if (isFullscreen) 7.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(if (isFullscreen) 6.dp else 8.dp)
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
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("ctrl_prev_idea")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(if (isAr) "السابقة" else "Prev")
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
                            else -> if (isAr) "بدء الشرح والرسم" else "Play & Draw"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = { actions.onProfessorControlAction(ProfessorControlAction.NEXT_IDEA, currentSegmentText) },
                    enabled = !busyAction && state.classroomBoards.size > 1,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("ctrl_next_idea")
                ) {
                    Text(if (isAr) "التالية" else "Next")
                    Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }

            // Targeted Professor Pedagogical Actions Row (horizontally scrollable in fullscreen to save vertical space)
            val actionChips: @Composable () -> Unit = {
                AssistChip(
                    onClick = { actions.onRedrawActiveDiagram() },
                    enabled = !busyAction && state.activeClassroomBoard != null,
                    colors = chipColors,
                    leadingIcon = { Icon(Icons.Rounded.Brush, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(if (isAr) "إعادة رسم المخطط" else "Redraw Diagram") },
                    modifier = Modifier.testTag("ctrl_redraw_diagram")
                )
                AssistChip(
                    onClick = { actions.onProfessorControlAction(ProfessorControlAction.RE_EXPLAIN_CURRENT, currentSegmentText) },
                    enabled = !busyAction,
                    colors = chipColors,
                    leadingIcon = { Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(if (isAr) "أعد هذه النقطة" else "Re-explain") },
                    modifier = Modifier.testTag("ctrl_reexplain_point")
                )
                AssistChip(
                    onClick = { actions.onProfessorControlAction(ProfessorControlAction.EXTRA_EXAMPLE, currentSegmentText) },
                    enabled = !busyAction,
                    colors = chipColors,
                    leadingIcon = { Icon(Icons.Rounded.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(if (isAr) "مثال إضافي" else "Example") },
                    modifier = Modifier.testTag("ctrl_extra_example")
                )
                AssistChip(
                    onClick = { actions.onProfessorControlAction(ProfessorControlAction.SIMPLIFY_IDEA, currentSegmentText) },
                    enabled = !busyAction,
                    colors = chipColors,
                    leadingIcon = { Icon(Icons.Rounded.ShortText, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(if (isAr) "تبسيط" else "Simplify") },
                    modifier = Modifier.testTag("ctrl_simplify_idea")
                )
                AssistChip(
                    onClick = { actions.onProfessorControlAction(ProfessorControlAction.MORE_DETAIL, currentSegmentText) },
                    enabled = !busyAction,
                    colors = chipColors,
                    leadingIcon = { Icon(Icons.Rounded.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(if (isAr) "تعمّق أكثر" else "More Detail") },
                    modifier = Modifier.testTag("ctrl_more_detail")
                )
                AssistChip(
                    onClick = { actions.onProfessorControlAction(ProfessorControlAction.SUMMARIZE_IDEA, currentSegmentText) },
                    enabled = !busyAction,
                    colors = chipColors,
                    leadingIcon = { Icon(Icons.Rounded.Summarize, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(if (isAr) "تلخيص" else "Summarize") },
                    modifier = Modifier.testTag("ctrl_summarize_idea")
                )
                if (isOnQuestionBoard) {
                    AssistChip(
                        onClick = { actions.onProfessorControlAction(ProfessorControlAction.RETURN_TO_EXPLANATION, currentSegmentText) },
                        colors = chipColors,
                        leadingIcon = { Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(if (isAr) "العودة للشرح" else "Back to Lesson") },
                        modifier = Modifier.testTag("ctrl_return_to_explanation")
                    )
                } else {
                    AssistChip(
                        onClick = { actions.onProfessorControlAction(ProfessorControlAction.JUMP_TO_QUESTIONS, currentSegmentText) },
                        enabled = state.classroomBoards.isNotEmpty(),
                        colors = chipColors,
                        leadingIcon = { Icon(Icons.Rounded.HelpOutline, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(if (isAr) "الأسئلة" else "Questions") },
                        modifier = Modifier.testTag("ctrl_jump_questions")
                    )
                }
            }

            if (isFullscreen) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    actionChips()
                }
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    actionChips()
                }
            }
        }
    }
}
