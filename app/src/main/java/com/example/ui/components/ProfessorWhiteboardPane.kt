package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.ProfessorVerdict
import com.example.data.ai.TutorExpression
import com.example.data.ai.TutorStageFocus
import com.example.data.ai.WhiteboardInteractionEntry
import com.example.data.ai.WhiteboardLesson
import com.example.data.ai.WhiteboardSlide
import com.example.domain.voice.MouthViseme
import com.example.domain.voice.ProfessorTtsEngine
import com.example.domain.voice.StudentSpeechInputController
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.SuccessGreen
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfessorWhiteboardPane(
    lesson: WhiteboardLesson,
    language: AppLanguage,
    strings: StudyStrings,
    turnsBySlide: Map<Int, List<WhiteboardInteractionEntry>>,
    isProfessorEvaluating: Boolean,
    feedbackError: String?,
    latestProfessorReplyEventId: String?,
    onConsumeLatestReplyEvent: () -> Unit,
    onSubmitStudentTurn: (slideIndex: Int, slide: WhiteboardSlide, input: String, isStudentQuestion: Boolean) -> Unit,
    onJumpToCitation: (fileName: String, pageNumber: Int) -> Unit,
    onOpenAiEngineClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val ttsEngine = remember(context) { ProfessorTtsEngine(context) }
    val speechController = remember(context) { StudentSpeechInputController(context) }

    DisposableEffect(ttsEngine, speechController) {
        onDispose {
            ttsEngine.release()
            speechController.release()
        }
    }

    val isSpeaking by ttsEngine.isSpeaking.collectAsStateWithLifecycle()
    val isMuted by ttsEngine.isMuted.collectAsStateWithLifecycle()
    val speechRate by ttsEngine.speechRate.collectAsStateWithLifecycle()
    val spokenProgress by ttsEngine.spokenProgress.collectAsStateWithLifecycle()
    val ttsError by ttsEngine.errorMessage.collectAsStateWithLifecycle()

    val isListening by speechController.isListening.collectAsStateWithLifecycle()
    val partialTranscript by speechController.partialTranscript.collectAsStateWithLifecycle()
    val speechError by speechController.errorMessage.collectAsStateWithLifecycle()

    var activeSlideIndex by rememberSaveable(lesson.lessonTitle) { mutableIntStateOf(0) }
    val safeIndex = activeSlideIndex.coerceIn(0, (lesson.slides.size - 1).coerceAtLeast(0))
    val currentSlide = lesson.slides[safeIndex]

    val totalBoardChars = remember(currentSlide) {
        currentSlide.boardItems.sumOf { it.text.length + it.subtext.length + 1 }.coerceAtLeast(1)
    }

    var revealCharCount by remember(lesson.lessonTitle, safeIndex) { mutableIntStateOf(0) }
    var isWritingActive by remember(lesson.lessonTitle, safeIndex) { mutableStateOf(true) }
    var playSessionNonce by remember(lesson.lessonTitle, safeIndex) { mutableIntStateOf(0) }

    var isAskMode by rememberSaveable { mutableStateOf(false) }
    var isMotionExplainerMode by rememberSaveable { mutableStateOf(true) }
    var studentInput by remember { mutableStateOf("") }
    var showHint by remember(safeIndex) { mutableStateOf(false) }
    var micPermissionDeniedMsg by remember { mutableStateOf<String?>(null) }

    val currentTurns = turnsBySlide[safeIndex].orEmpty()
    val liveAdditions = remember(currentTurns) {
        currentTurns.flatMap { it.feedback.boardAdditions }
    }
    val liveDrawingAdditions = remember(currentTurns) {
        currentTurns.flatMap { it.feedback.drawingAdditions }
    }
    val latestTurn = currentTurns.lastOrNull()

    // Runtime permission launcher for RECORD_AUDIO (least-privilege, optional with text fallback)
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            micPermissionDeniedMsg = null
            ttsEngine.stop()
            speechController.startListening(language) { recognized ->
                studentInput = recognized
            }
        } else {
            micPermissionDeniedMsg = strings.whiteboardMicPermissionDenied
        }
    }

    fun startCurrentBoardLecture(restartBoard: Boolean = false) {
        speechController.stopListening()
        if (restartBoard || revealCharCount >= totalBoardChars) {
            revealCharCount = 0
        }
        isWritingActive = true
        playSessionNonce++
        val introPrefix = if (safeIndex == 0 && lesson.professorIntro.isNotBlank() && restartBoard) {
            "${lesson.professorIntro}. "
        } else ""
        val scriptToSpeak = buildString {
            append(introPrefix)
            append(currentSlide.spokenScript)
            currentSlide.checkpointQuestion?.prompt?.takeIf { it.isNotBlank() }?.let { q ->
                append(". ")
                append(q)
            }
        }
        ttsEngine.speak(scriptToSpeak, language) {
            revealCharCount = totalBoardChars
            isWritingActive = false
        }
    }

    var lastAutoSpokenSlideKey by rememberSaveable { mutableStateOf("") }

    // Automatically start writing & lecturing only when opening or switching to a new board slide
    LaunchedEffect(lesson.lessonTitle, safeIndex) {
        val slideKey = "${lesson.lessonTitle}::$safeIndex"
        if (lastAutoSpokenSlideKey == slideKey) {
            return@LaunchedEffect
        }
        lastAutoSpokenSlideKey = slideKey
        revealCharCount = 0
        isWritingActive = true
        val script = buildString {
            if (safeIndex == 0 && lesson.professorIntro.isNotBlank()) {
                append(lesson.professorIntro)
                append(". ")
            }
            append(currentSlide.spokenScript)
            currentSlide.checkpointQuestion?.prompt?.takeIf { it.isNotBlank() }?.let { q ->
                append(". ")
                append(q)
            }
        }
        ttsEngine.speak(script, language) {
            revealCharCount = totalBoardChars
            isWritingActive = false
        }
    }

    // Progressive chalk writing loop synced with TTS progress + smooth fallback cadence
    LaunchedEffect(lesson.lessonTitle, safeIndex, isWritingActive, playSessionNonce, speechRate) {
        if (!isWritingActive) return@LaunchedEffect
        val stepDelayMs = (36L / speechRate).toLong().coerceIn(18L, 65L)
        while (revealCharCount < totalBoardChars && isWritingActive) {
            val ttsTarget = if (isSpeaking && spokenProgress > 0.03f) {
                (totalBoardChars * spokenProgress).toInt().coerceIn(0, totalBoardChars)
            } else {
                revealCharCount + 2
            }
            revealCharCount = maxOf(revealCharCount + 2, ttsTarget).coerceAtMost(totalBoardChars)
            delay(stepDelayMs)
        }
        if (revealCharCount >= totalBoardChars) {
            isWritingActive = false
        }
    }

    // Automatically speak the professor's live reply when a new evaluation arrives!
    LaunchedEffect(latestProfessorReplyEventId) {
        if (!latestProfessorReplyEventId.isNullOrBlank() && latestTurn != null && latestTurn.id == latestProfessorReplyEventId) {
            val replySpeech = buildString {
                append(latestTurn.feedback.spokenReply)
                if (latestTurn.feedback.followUpQuestion.isNotBlank()) {
                    append(". ")
                    append(latestTurn.feedback.followUpQuestion)
                }
            }
            revealCharCount = totalBoardChars
            isWritingActive = false
            ttsEngine.speak(replySpeech, language)
            onConsumeLatestReplyEvent()
        }
    }

    // Reflect live partial speech transcript in input bar while speaking
    LaunchedEffect(partialTranscript, isListening) {
        if (isListening && partialTranscript.isNotBlank()) {
            studentInput = partialTranscript
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Professor Lecture Header Card
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.RecordVoiceOver,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = lesson.lessonTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (lesson.professorIntro.isNotBlank()) {
                            Text(
                                text = lesson.professorIntro,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Board Stepper Pills
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    lesson.slides.forEachIndexed { idx, slide ->
                        val answeredCorrect = turnsBySlide[idx].orEmpty()
                            .any { it.feedback.verdict == ProfessorVerdict.CORRECT }
                        FilterChip(
                            selected = idx == safeIndex,
                            onClick = {
                                ttsEngine.stop()
                                activeSlideIndex = idx
                            },
                            leadingIcon = if (answeredCorrect) {
                                {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = SuccessGreen,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else null,
                            label = {
                                Text(
                                    text = "${idx + 1}. ${slide.title.take(18)}",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            modifier = Modifier.testTag("whiteboard_slide_chip_$idx")
                        )
                    }
                }
            }
        }

        // Mode Switch: Motion Explainer vs Smartboard
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = isMotionExplainerMode,
                onClick = { isMotionExplainerMode = true },
                label = { Text("Motion Explainer") },
                modifier = Modifier.testTag("whiteboard_mode_motion_explainer")
            )
            Spacer(Modifier.width(8.dp))
            FilterChip(
                selected = !isMotionExplainerMode,
                onClick = { isMotionExplainerMode = false },
                label = { Text("Smartboard") },
                modifier = Modifier.testTag("whiteboard_mode_smartboard")
            )
        }

        // 2. Horizontal Sibling Row: 80% Interactive Chalkboard Surface + 20% Full-Body Standing Professor
        val isRtlLayout = LocalLayoutDirection.current == LayoutDirection.Rtl
        val liveExpression = when {
            isListening -> TutorExpression.LISTENING
            isProfessorEvaluating -> TutorExpression.THINKING
            isSpeaking && isWritingActive -> TutorExpression.POINTING_BOARD
            isSpeaking -> TutorExpression.EXPLAINING
            else -> TutorExpression.IDLE
        }
        val liveViseme = if (isSpeaking) {
            when (((spokenProgress * 20f).toInt()) % 4) {
                0 -> MouthViseme.OPEN_AH
                1 -> MouthViseme.WIDE_EE
                2 -> MouthViseme.SMALL_ROUND
                else -> MouthViseme.ROUND_OO
            }
        } else {
            MouthViseme.CLOSED
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(480.dp)
                .testTag("whiteboard_stage_horizontal_row"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            if (isRtlLayout) {
                AnimatedTutorStudioCard(
                    expression = liveExpression,
                    viseme = liveViseme,
                    audioAmplitude = if (isSpeaking) 0.58f else 0f,
                    studentMicRms = if (isListening) 0.5f else 0f,
                    isSpeaking = isSpeaking,
                    isListening = isListening,
                    isThinking = isProfessorEvaluating,
                    stageFocus = TutorStageFocus.TUTOR_AND_BOARD,
                    language = language,
                    standingFullBody = true,
                    pointTowardLeft = true,
                    onToggleStageFocus = {},
                    modifier = Modifier
                        .weight(0.20f)
                        .fillMaxHeight()
                )
            }

            Box(
                modifier = Modifier
                    .weight(0.80f)
                    .fillMaxHeight()
            ) {
                if (isMotionExplainerMode) {
                    MotionExplainerCanvas(
                        scenes = currentSlide.motionScenes,
                        narrationProgress = spokenProgress,
                        fallbackTitle = currentSlide.title,
                        fallbackCaption = currentSlide.spokenScript,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    WhiteboardCanvasSection(
                        slide = currentSlide,
                        slideIndex = safeIndex,
                        totalSlides = lesson.slides.size,
                        revealCharCount = revealCharCount,
                        totalBoardChars = totalBoardChars,
                        isSpeaking = isSpeaking,
                        isWriting = isWritingActive,
                        liveAdditions = liveAdditions,
                        liveDrawingAdditions = liveDrawingAdditions,
                        strings = strings,
                        onRevealAllClick = {
                            revealCharCount = totalBoardChars
                            isWritingActive = false
                        },
                        onJumpToCitation = onJumpToCitation
                    )
                }
            }

            if (!isRtlLayout) {
                AnimatedTutorStudioCard(
                    expression = liveExpression,
                    viseme = liveViseme,
                    audioAmplitude = if (isSpeaking) 0.58f else 0f,
                    studentMicRms = if (isListening) 0.5f else 0f,
                    isSpeaking = isSpeaking,
                    isListening = isListening,
                    isThinking = isProfessorEvaluating,
                    stageFocus = TutorStageFocus.TUTOR_AND_BOARD,
                    language = language,
                    standingFullBody = true,
                    pointTowardLeft = true,
                    onToggleStageFocus = {},
                    modifier = Modifier
                        .weight(0.20f)
                        .fillMaxHeight()
                )
            }
        }

        // 3. Voice & Board Transport Control Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Prev Board
                    FilledTonalIconButton(
                        onClick = {
                            if (safeIndex > 0) {
                                ttsEngine.stop()
                                activeSlideIndex = safeIndex - 1
                            }
                        },
                        enabled = safeIndex > 0,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("whiteboard_prev_slide_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = strings.explain3DPrevStep)
                    }

                    // Play / Pause Lecture Voice + Writing
                    Button(
                        onClick = {
                            if (isSpeaking || isWritingActive) {
                                ttsEngine.stop()
                                isWritingActive = false
                            } else {
                                startCurrentBoardLecture(restartBoard = revealCharCount >= totalBoardChars)
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                            .testTag("whiteboard_play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (isSpeaking || isWritingActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isSpeaking || isWritingActive) strings.whiteboardPauseVoice else strings.whiteboardPlayVoice,
                            maxLines = 1
                        )
                    }

                    // Next Board
                    FilledTonalIconButton(
                        onClick = {
                            if (safeIndex < lesson.slides.lastIndex) {
                                ttsEngine.stop()
                                activeSlideIndex = safeIndex + 1
                            }
                        },
                        enabled = safeIndex < lesson.slides.lastIndex,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("whiteboard_next_slide_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = strings.explain3DNextStep)
                    }
                }

                // Secondary controls: Replay, Speed, Mute
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AssistChip(
                        onClick = { startCurrentBoardLecture(restartBoard = true) },
                        leadingIcon = { Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(strings.whiteboardReplayBoard, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("whiteboard_replay_button")
                    )

                    AssistChip(
                        onClick = {
                            val nextRate = when {
                                speechRate < 0.95f -> 1.0f
                                speechRate < 1.15f -> 1.2f
                                speechRate < 1.35f -> 1.4f
                                else -> 0.85f
                            }
                            ttsEngine.setSpeechRate(nextRate)
                        },
                        leadingIcon = { Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("${speechRate}x", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("whiteboard_speed_button")
                    )

                    AssistChip(
                        onClick = { ttsEngine.toggleMute() },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(
                                text = if (isMuted) "Muted" else "Audio",
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        modifier = Modifier.testTag("whiteboard_mute_button")
                    )
                }
                if (!ttsError.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = ttsError.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { ttsEngine.openSystemTtsSettings() },
                                modifier = Modifier.testTag("whiteboard_open_tts_settings_button")
                            ) {
                                Text(
                                    text = if (language == AppLanguage.AR) "إعدادات الصوت" else "TTS Settings",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Professor Checkpoint Question & Interactive Dialogue Dock
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val activePrompt = latestTurn?.feedback?.followUpQuestion?.takeIf { it.isNotBlank() }
                    ?: currentSlide.checkpointQuestion?.prompt

                if (!activePrompt.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.School,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (latestTurn?.feedback?.followUpQuestion?.isNotBlank() == true)
                                            strings.whiteboardFollowUpLabel
                                        else strings.whiteboardCheckpointTitle,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(
                                    onClick = { ttsEngine.speak(activePrompt, language) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                        contentDescription = strings.whiteboardPlayVoice,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            Text(
                                text = activePrompt,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )

                            val hintText = currentSlide.checkpointQuestion?.hint.orEmpty()
                            if (hintText.isNotBlank()) {
                                TextButton(
                                    onClick = { showHint = !showHint },
                                    modifier = Modifier.testTag("whiteboard_hint_toggle")
                                ) {
                                    Icon(Icons.Rounded.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(strings.whiteboardShowHint)
                                }
                                AnimatedVisibility(visible = showHint) {
                                    Text(
                                        text = hintText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                }
                            }

                            // Quick-tap answer options (only before first follow-up or while checkpoint active)
                            val quickOpts = currentSlide.checkpointQuestion?.quickOptions.orEmpty()
                            if (quickOpts.isNotEmpty() && latestTurn?.feedback?.followUpQuestion.isNullOrBlank()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    quickOpts.forEachIndexed { idx, opt ->
                                        OutlinedButton(
                                            onClick = {
                                                ttsEngine.stop()
                                                isAskMode = false
                                                onSubmitStudentTurn(safeIndex, currentSlide, opt, false)
                                            },
                                            enabled = !isProfessorEvaluating,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.testTag("whiteboard_quick_option_$idx")
                                        ) {
                                            Text(opt, style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Answer Professor vs Ask Professor Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !isAskMode,
                        onClick = { isAskMode = false },
                        leadingIcon = { Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(strings.whiteboardAnswerTab, style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier.testTag("whiteboard_mode_answer")
                    )
                    FilterChip(
                        selected = isAskMode,
                        onClick = { isAskMode = true },
                        leadingIcon = { Icon(Icons.Rounded.HelpOutline, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(strings.whiteboardAskTab, style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier.testTag("whiteboard_mode_ask")
                    )
                }

                // Live listening banner
                if (isListening) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                            Text(
                                text = strings.whiteboardMicListening,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                val activeMicError = micPermissionDeniedMsg ?: speechError
                if (!activeMicError.isNullOrBlank()) {
                    Text(
                        text = activeMicError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                // Voice Mic + Text Input + Send Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = {
                            speechController.clearError()
                            if (isListening) {
                                speechController.stopListening()
                            } else {
                                val hasMicPerm = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasMicPerm) {
                                    ttsEngine.stop()
                                    speechController.startListening(language) { recognized ->
                                        studentInput = recognized
                                    }
                                } else {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        },
                        enabled = !isProfessorEvaluating,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (isListening) ErrorCoral.copy(alpha = 0.22f)
                            else MaterialTheme.colorScheme.secondaryContainer
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("whiteboard_mic_button")
                    ) {
                        Icon(
                            imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = if (isListening) "Stop listening" else "Speak to professor",
                            tint = if (isListening) ErrorCoral else MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }

                    OutlinedTextField(
                        value = studentInput,
                        onValueChange = { studentInput = it },
                        placeholder = {
                            Text(
                                text = if (isAskMode) strings.whiteboardAskInputHint else strings.whiteboardAnswerInputHint,
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        maxLines = 3,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("whiteboard_student_input")
                    )

                    FilledIconButton(
                        onClick = {
                            val trimmed = studentInput.trim()
                            if (trimmed.isNotEmpty()) {
                                speechController.stopListening()
                                ttsEngine.stop()
                                onSubmitStudentTurn(safeIndex, currentSlide, trimmed, isAskMode)
                                studentInput = ""
                            }
                        },
                        enabled = studentInput.isNotBlank() && !isProfessorEvaluating,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("whiteboard_send_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = strings.send)
                    }
                }

                // Professor evaluating loader
                if (isProfessorEvaluating) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(
                                text = strings.whiteboardProfessorThinking,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                if (!feedbackError.isNullOrBlank()) {
                    AiActionableErrorCard(
                        message = feedbackError,
                        language = language,
                        onOpenAiEngineClick = onOpenAiEngineClick
                    )
                }

                // Live Professor & Student Dialogue History for Current Board
                if (currentTurns.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        currentTurns.forEach { turn ->
                            ProfessorTurnFeedbackCard(
                                turn = turn,
                                strings = strings,
                                onReplayVoice = {
                                    ttsEngine.speak(turn.feedback.spokenReply, language)
                                },
                                onJumpToCitation = onJumpToCitation
                            )
                        }

                        if (latestTurn?.feedback?.readyToAdvance == true && safeIndex < lesson.slides.lastIndex) {
                            FilledTonalButton(
                                onClick = {
                                    ttsEngine.stop()
                                    activeSlideIndex = safeIndex + 1
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("whiteboard_continue_next_board")
                            ) {
                                Text(strings.whiteboardContinueNextBoard, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = null)
                            }
                        }
                    }
                }
            }
        }

        // 5. Closing Professor Summary Takeaway on the Final Slide
        if (safeIndex == lesson.slides.lastIndex && lesson.summaryTakeaway.isNotBlank()) {
            Surface(
                color = SuccessGreen.copy(alpha = 0.14f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = strings.whiteboardLectureTakeaway,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = SuccessGreen
                    )
                    Text(
                        text = lesson.summaryTakeaway,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfessorTurnFeedbackCard(
    turn: WhiteboardInteractionEntry,
    strings: StudyStrings,
    onReplayVoice: () -> Unit,
    onJumpToCitation: (String, Int) -> Unit
) {
    val (badgeLabel, badgeColor, badgeIcon) = when (turn.feedback.verdict) {
        ProfessorVerdict.CORRECT -> Triple(strings.whiteboardVerdictCorrect, SuccessGreen, Icons.Rounded.CheckCircle)
        ProfessorVerdict.PARTIAL -> Triple(strings.whiteboardVerdictPartial, MaterialTheme.colorScheme.tertiary, Icons.Rounded.Lightbulb)
        ProfessorVerdict.NEEDS_CORRECTION -> Triple(strings.whiteboardVerdictCorrection, ErrorCoral, Icons.Rounded.ErrorOutline)
        ProfessorVerdict.QUESTION_ANSWERED -> Triple(strings.whiteboardVerdictAnswered, MaterialTheme.colorScheme.primary, Icons.Rounded.RecordVoiceOver)
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Student bubble
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = turn.studentInput,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }

            // Professor verdict header + Replay voice button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(badgeIcon, contentDescription = null, tint = badgeColor, modifier = Modifier.size(18.dp))
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = badgeColor
                    )
                }
                IconButton(
                    onClick = onReplayVoice,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = strings.whiteboardPlayVoice,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Professor spoken explanation
            Text(
                text = turn.feedback.spokenReply,
                style = MaterialTheme.typography.bodyMedium
            )

            // Citation chip if available
            if (turn.feedback.fileName.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f))
                        .clickable { onJumpToCitation(turn.feedback.fileName, turn.feedback.pageNumber) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bookmark,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = strings.jumpToPage(turn.feedback.fileName.take(24), turn.feedback.pageNumber),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
