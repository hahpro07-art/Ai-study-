package com.example.ui.components

import kotlinx.coroutines.launch
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppLanguage
import com.example.data.ai.AutonomousTeachingState
import com.example.data.ai.AutonomousTeachingStyle
import com.example.data.ai.SpokenBoardSegment
import com.example.ui.components.tutor.BloomTutorDepth
import com.example.ui.components.tutor.TutorPedagogyControlStrip
import com.example.ui.components.tutor.buildPedagogyPrompt
import com.example.data.ai.TopicCoverageStatus
import com.example.data.ai.TutorExpression
import com.example.data.ai.TutorStageFocus
import com.example.data.local.CourseTopicEntity
import com.example.data.local.MaterialExtractionReportEntity
import com.example.domain.pdf.MaterialPipelineStage
import com.example.domain.pdf.MaterialPipelineState
import com.example.domain.voice.AudioEngineBackend
import com.example.domain.voice.AudioPlaybackState
import com.example.domain.voice.CloudTtsResult
import com.example.domain.voice.HybridProfessorAudioEngine
import com.example.domain.voice.MouthViseme
import com.example.domain.voice.StudentSpeechInputController
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.studioHairlineBorder
import com.example.ui.viewmodel.AutonomousTutorUiState
import org.json.JSONArray

/**
 * Unified Classroom Presentation State synchronizing:
 * - Virtual Professor expression (`IDLE`, `THINKING`, `EXPLAINING`, `LISTENING`, `ANSWERING`, etc.)
 * - Real-time audio-gated lip-sync (`effectiveViseme` and `effectiveAudioAmplitude` snap to CLOSED/0f when not playing)
 * - Smartboard active linked elements & progressive drawing progress
 * - Audio playback state & active segment index
 */
@androidx.compose.runtime.Stable
data class ClassroomLiveAudioFlows(
    val segmentProgress: kotlinx.coroutines.flow.StateFlow<Float>,
    val audioAmplitude: kotlinx.coroutines.flow.StateFlow<Float>,
    val activeViseme: kotlinx.coroutines.flow.StateFlow<MouthViseme>,
    val studentMicRms: kotlinx.coroutines.flow.StateFlow<Float>
)

@androidx.compose.runtime.Stable
data class ClassroomPresentationState(
    val professorExpression: TutorExpression,
    val effectiveViseme: MouthViseme = MouthViseme.CLOSED,
    val effectiveAudioAmplitude: Float = 0f,
    val isSpeaking: Boolean,
    val isListening: Boolean,
    val isThinking: Boolean,
    val activeSegmentIndex: Int,
    val activeSegment: SpokenBoardSegment?,
    val activeLinkedElementIds: Set<String>,
    val segmentProgress: Float = 0f,
    val stageFocus: TutorStageFocus,
    val liveAudioFlows: ClassroomLiveAudioFlows? = null
)

/**
 * Full Autonomous AI Private Tutor Studio:
 *  - Material Extraction Completeness Banner (truthful page extraction & OCR progress)
 *  - Collapsible Full-Course Curriculum & Real Coverage Map (Chapters -> Units -> Topics)
 *  - 6 Autonomous Teaching Style Chips
 *  - Dynamic Hybrid Smartboard (SVG, vectors, equations, tables, flowcharts, source pages, AI images)
 *  - Real-Device Hardened Hybrid Audio Engine Controls + Built-in Live Audio Self-Test & Diagnostics
 *  - Synchronized Spoken Segments (tap any caption to play & highlight linked board elements)
 *  - Live Student Interrupt -> Answer -> Auto-Resume Stack + Voice & Text Interaction Bar
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutonomousTutorStudioPane(
    state: AutonomousTutorUiState,
    hasFiles: Boolean,
    isOnline: Boolean,
    language: AppLanguage,
    onBuildSyllabus: () -> Unit,
    onRunRemainingOcr: () -> Unit,
    onSelectTopic: (topicId: String) -> Unit,
    onUpdateTopicStatus: (topicId: String, status: TopicCoverageStatus) -> Unit,
    onSelectTeachingStyle: (AutonomousTeachingStyle) -> Unit,
    onRequestNextTurn: (studentInput: String?, isInterrupt: Boolean) -> Unit,
    onResumeFromInterrupt: () -> Unit,
    onConsumeTurnEvent: () -> Unit,
    onRetryScientificImage: (elementId: String) -> Unit,
    onClearSmartboard: () -> Unit,
    onLoadSourcePageBitmap: suspend (fileName: String, pageNumber: Int) -> Bitmap?,
    onSynthesizeCloudSpeech: suspend (text: String, language: AppLanguage) -> CloudTtsResult,
    onJumpToCitation: (fileName: String, pageNumber: Int) -> Unit,
    onOpen3DLab: () -> Unit = {},
    onOpenAiEngineClick: (() -> Unit)? = null,
    onTurnPresentationFinished: (String) -> Unit = {},
    onToggleAutopilot: () -> Unit = {},
    onToggleVoiceAutoListen: () -> Unit = {},
    onToggleLessonPause: () -> Unit = {},
    onConsumeAutoListenTrigger: () -> Unit = {},
    onListeningStateChanged: (Boolean) -> Unit = {},
    classroomActions: ClassroomActions = ClassroomActions(),
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Always read live connectivity & cloud TTS provider without recreating the audio engine
    val latestIsOnlineState = rememberUpdatedState(isOnline)
    val latestCloudTtsState = rememberUpdatedState(onSynthesizeCloudSpeech)

    val audioEngine = remember(context) {
        HybridProfessorAudioEngine(
            context = context,
            isOnlineProvider = { latestIsOnlineState.value },
            cloudTtsProvider = { text, lang -> latestCloudTtsState.value(text, lang) }
        )
    }
    val speechController = remember(context) { StudentSpeechInputController(context) }

    var selectedBloomDepth by rememberSaveable { mutableStateOf(BloomTutorDepth.UNDERSTAND) }
    var socraticModeEnabled by rememberSaveable { mutableStateOf(false) }

    // Lifecycle-aware pause/resume so audio never breaks on screen switch or backgrounding
    DisposableEffect(lifecycleOwner, audioEngine, speechController) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> audioEngine.onLifecyclePause()
                Lifecycle.Event.ON_RESUME -> audioEngine.onLifecycleResume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            audioEngine.release()
            speechController.release()
        }
    }

    val diagnostics by audioEngine.diagnostics.collectAsStateWithLifecycle()
    val playbackState by audioEngine.playbackState.collectAsStateWithLifecycle()
    val isMuted by audioEngine.isMuted.collectAsStateWithLifecycle()
    val speechRate by audioEngine.speechRate.collectAsStateWithLifecycle()
    val speechPitch by audioEngine.speechPitch.collectAsStateWithLifecycle()
    val availableVoices by audioEngine.availableVoices.collectAsStateWithLifecycle()
    val installedEngines by audioEngine.installedEngines.collectAsStateWithLifecycle()
    val selectedVoiceId by audioEngine.selectedVoiceId.collectAsStateWithLifecycle()
    val activeSegmentIndex by audioEngine.activeSegmentIndex.collectAsStateWithLifecycle()
    val activeSegment by audioEngine.activeSegment.collectAsStateWithLifecycle()

    val isListening by speechController.isListening.collectAsStateWithLifecycle()
    val partialSpeech by speechController.partialTranscript.collectAsStateWithLifecycle()
    val speechError by speechController.errorMessage.collectAsStateWithLifecycle()

    // Phase 8: Synchronize AI Professor audio/lesson state with MediaSession notification controls
    DisposableEffect(audioEngine) {
        com.example.domain.voice.ProfessorPlaybackStateBus.setCommandHandler { cmd ->
            when (cmd) {
                com.example.domain.voice.ProfessorMediaCommand.PAUSE -> audioEngine.pause()
                com.example.domain.voice.ProfessorMediaCommand.RESUME -> audioEngine.resume()
                com.example.domain.voice.ProfessorMediaCommand.STOP -> {
                    audioEngine.stop()
                    com.example.domain.voice.ProfessorPlaybackStateBus.clear()
                    com.example.domain.voice.ProfessorMediaPlaybackService.stopService(context)
                }
            }
        }
        onDispose {
            com.example.domain.voice.ProfessorPlaybackStateBus.setCommandHandler(null)
            com.example.domain.voice.ProfessorPlaybackStateBus.clear()
            com.example.domain.voice.ProfessorMediaPlaybackService.stopService(context)
        }
    }

    LaunchedEffect(playbackState, activeSegmentIndex, state.activeTopic, state.segments.size, language) {
        val isActive = playbackState == AudioPlaybackState.PLAYING ||
            playbackState == AudioPlaybackState.PAUSED ||
            playbackState == AudioPlaybackState.LOADING
        if (isActive) {
            val lessonTitle = state.activeTopic?.topicTitle.orEmpty()
                .ifBlank { if (isAr) "درس الأستاذ الذكي" else com.example.core.uiLabel("AI Professor Lesson") }
            val sessionTitle = state.activeTopic?.chapterTitle.orEmpty()
                .ifBlank { if (isAr) "KNOWRA" else "KNOWRA" }
            com.example.domain.voice.ProfessorPlaybackStateBus.updateState(
                com.example.domain.voice.ProfessorMediaPlaybackSnapshot(
                    isSessionActive = true,
                    isPlaying = playbackState == AudioPlaybackState.PLAYING,
                    isPaused = playbackState == AudioPlaybackState.PAUSED,
                    isLoading = playbackState == AudioPlaybackState.LOADING,
                    subjectId = state.activeTopic?.subjectId.orEmpty(),
                    sessionTitle = sessionTitle,
                    lessonTitle = lessonTitle,
                    segmentIndex = activeSegmentIndex.coerceAtLeast(0),
                    totalSegments = state.segments.size
                )
            )
            com.example.domain.voice.ProfessorMediaPlaybackService.syncWithPlaybackState(
                context = context,
                enabled = true,
                language = language
            )
        } else {
            com.example.domain.voice.ProfessorPlaybackStateBus.clear()
            com.example.domain.voice.ProfessorMediaPlaybackService.stopService(context)
        }
    }

    // High-frequency 20Hz audio telemetry flows stay uncollected at pane root to eliminate full-screen recomposition
    val liveAudioFlows = remember(audioEngine, speechController) {
        ClassroomLiveAudioFlows(
            segmentProgress = audioEngine.segmentProgress,
            audioAmplitude = audioEngine.audioAmplitude,
            activeViseme = audioEngine.activeViseme,
            studentMicRms = speechController.rmsLevel
        )
    }

    var showCurriculumMap by rememberSaveable { mutableStateOf(false) }
    var showAudioDiagnostics by rememberSaveable { mutableStateOf(false) }
    var showVoicePicker by rememberSaveable { mutableStateOf(false) }
    var showCheckpointHint by rememberSaveable { mutableStateOf(false) }
    var studentInputText by rememberSaveable { mutableStateOf("") }
    var micPermissionError by remember { mutableStateOf<String?>(null) }
    var userStageOverride by remember { mutableStateOf<TutorStageFocus?>(null) }

    val effectiveClassroomActions = remember(classroomActions) {
        classroomActions.copy(
            onOpenVoicePicker = { showVoicePicker = true }
        )
    }

    LaunchedEffect(state.showVoicePickerSheet) {
        if (state.showVoicePickerSheet) {
            showVoicePicker = true
        }
    }

    val latestOnRequestNextTurn = rememberUpdatedState(onRequestNextTurn)
    val latestOnTurnPresentationFinished = rememberUpdatedState(onTurnPresentationFinished)
    val latestCheckpointQuestion = rememberUpdatedState(state.checkpointQuestion)
    val latestIsAutopilot = rememberUpdatedState(state.isAutopilotEnabled)
    val latestIsGenerating = rememberUpdatedState(state.isGeneratingTurn)

    fun startVoiceCapture(autoSubmitAnswer: Boolean) {
        audioEngine.pause()
        speechController.startListening(
            language = language,
            onNoSpeech = { onListeningStateChanged(false) }
        ) { finalText ->
            onListeningStateChanged(false)
            val cleaned = finalText.trim()
            if (cleaned.isNotEmpty()) {
                if (autoSubmitAnswer && !latestIsGenerating.value) {
                    studentInputText = ""
                    latestOnRequestNextTurn.value(cleaned, false)
                } else {
                    studentInputText = cleaned
                }
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            micPermissionError = null
            startVoiceCapture(
                autoSubmitAnswer = latestIsAutopilot.value && latestCheckpointQuestion.value.isNotBlank()
            )
        } else {
            micPermissionError = if (isAr) {
                "يرجى السماح بصلاحية الميكروفون للتحدث مع المدرّس بالصوت."
            } else {
                "${com.example.core.uiLabel("Please grant microphone permission to speak with your AI Tutor")}."
            }
        }
    }

    // Strict separation between SPEAKING and LISTENING: never allow mic recording while professor speaks
    LaunchedEffect(playbackState) {
        if (playbackState == AudioPlaybackState.PLAYING || playbackState == AudioPlaybackState.LOADING) {
            if (isListening) {
                speechController.stopListening()
            }
        }
    }

    LaunchedEffect(isListening) {
        onListeningStateChanged(isListening)
    }

    // Hands-free Auto-Listening when professor finishes speaking a checkpoint question
    LaunchedEffect(state.autoListenTriggerId) {
        val triggerId = state.autoListenTriggerId
        if (!triggerId.isNullOrBlank()) {
            onConsumeAutoListenTrigger()
            val canAutoListen = state.isVoiceAutoListenEnabled &&
                !state.isLessonPaused &&
                !state.isGeneratingTurn &&
                playbackState != AudioPlaybackState.PLAYING &&
                playbackState != AudioPlaybackState.LOADING &&
                speechController.isAvailable &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
            if (canAutoListen) {
                kotlinx.coroutines.delay(320L)
                if (audioEngine.playbackState.value != AudioPlaybackState.PLAYING &&
                    audioEngine.playbackState.value != AudioPlaybackState.LOADING
                ) {
                    startVoiceCapture(autoSubmitAnswer = true)
                }
            }
        }
    }

    // Live preview of partial recognized voice text inside the student input box
    LaunchedEffect(partialSpeech) {
        if (partialSpeech.isNotBlank()) {
            studentInputText = partialSpeech
        }
    }

    var lastSpokenTurnEventId by rememberSaveable { mutableStateOf("") }

    // Auto-speak newly generated tutor turn segments seamlessly & trigger Autopilot/Listening on completion
    // Guarded by lastSpokenTurnEventId so Compose recompositions never re-trigger TTS playback.
    LaunchedEffect(state.latestTurnEventId) {
        val eventId = state.latestTurnEventId
        if (!eventId.isNullOrBlank() && eventId != lastSpokenTurnEventId && state.segments.isNotEmpty()) {
            lastSpokenTurnEventId = eventId
            showCheckpointHint = false
            userStageOverride = null
            if (isListening) {
                speechController.stopListening()
            }
            if (isMuted) {
                // When muted, display full board & let student read briefly, then notify completion
                onConsumeTurnEvent()
                kotlinx.coroutines.delay(2_200L)
                latestOnTurnPresentationFinished.value(eventId)
            } else {
                val startIdx = state.activeSegmentIndexSaved.coerceIn(0, state.segments.lastIndex)
                val activeBoardIdForSpeech = state.activeBoardId
                audioEngine.speakSegments(
                    segments = state.segments,
                    language = language,
                    startIndex = startIdx,
                    onSegmentCompleted = { segIdx ->
                        if (activeBoardIdForSpeech.isNotBlank()) {
                            classroomActions.onMarkSegmentCompleted(activeBoardIdForSpeech, segIdx)
                        }
                    },
                    onComplete = {
                        latestOnTurnPresentationFinished.value(eventId)
                    },
                    onError = {
                        // Even if audio fails on a device without TTS, still allow checkpoint listening/reading
                        latestOnTurnPresentationFinished.value(eventId)
                    }
                )
                onConsumeTurnEvent()
            }
        }
    }

    // Persist exact spoken segment index inside active classroom board so returning resumes cleanly
    LaunchedEffect(activeSegmentIndex, state.activeBoardId) {
        if (state.activeBoardId.isNotBlank() && activeSegmentIndex >= 0 && state.classroomBoards.isNotEmpty()) {
            classroomActions.onRecordSegmentPosition(state.activeBoardId, activeSegmentIndex)
        }
    }

    val isSpeaking = playbackState == AudioPlaybackState.PLAYING
    val isTutorThinking = state.isBuildingSyllabus || state.isGeneratingTurn || playbackState == AudioPlaybackState.LOADING
    val effectiveStageFocus = userStageOverride ?: state.stageFocus

    val classroomState = remember(
        isListening,
        isTutorThinking,
        isSpeaking,
        activeSegmentIndex,
        activeSegment,
        effectiveStageFocus,
        state.checkpointQuestion,
        state.interruptStack,
        state.tutorExpression,
        liveAudioFlows
    ) {
        val currentSegment = activeSegment
        val resolvedExpression = when {
            isListening -> TutorExpression.LISTENING
            isTutorThinking -> TutorExpression.THINKING
            isSpeaking && state.interruptStack.isNotEmpty() -> TutorExpression.ANSWERING
            isSpeaking && currentSegment != null -> currentSegment.tutorExpression
            isSpeaking -> TutorExpression.EXPLAINING
            state.checkpointQuestion.isNotBlank() -> TutorExpression.QUESTIONING
            else -> TutorExpression.IDLE
        }
        ClassroomPresentationState(
            professorExpression = resolvedExpression,
            isSpeaking = isSpeaking,
            isListening = isListening,
            isThinking = isTutorThinking,
            activeSegmentIndex = activeSegmentIndex,
            activeSegment = activeSegment,
            activeLinkedElementIds = activeSegment?.linkedElementIds?.toSet().orEmpty(),
            stageFocus = effectiveStageFocus,
            liveAudioFlows = liveAudioFlows
        )
    }

    val activeLinkedElementIds = classroomState.activeLinkedElementIds

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("autonomous_tutor_studio_pane"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val reading = state.activeClassroomBoard?.segments?.ifEmpty { state.segments } ?: state.segments
        var controlsOpen by rememberSaveable { mutableStateOf(false) }
        if (reading.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(state.activeTopic?.topicTitle.orEmpty(), style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                TextButton(onClick = { controlsOpen = !controlsOpen }) {
                    Text(if (isAr) (if (controlsOpen) "إخفاء الأدوات" else "أدوات الدرس")
                        else if (controlsOpen) "Hide tools" else "Lesson tools")
                }
            }
        }
        // 7. Synchronized Spoken Segments / Transcript List (tap any segment to speak & highlight board!)
        if (reading.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = null,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.currentHeadline.isNotBlank()) {
                        BilingualInlineText(
                            rawText = state.currentHeadline,
                            language = language,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    reading.forEachIndexed { idx, seg ->
                        val isSegActive = idx == activeSegmentIndex
                        Surface(
                            color = if (isSegActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            else MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            border = if (isSegActive) BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    val bId = state.activeBoardId
                                    audioEngine.speakSegments(
                                        segments = reading,
                                        language = language,
                                        startIndex = idx,
                                        onSegmentCompleted = { segIdx ->
                                            if (bId.isNotBlank()) classroomActions.onMarkSegmentCompleted(bId, segIdx)
                                        }
                                    )
                                }
                                .testTag("spoken_segment_$idx")
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (isSegActive && isSpeaking) Icons.Rounded.GraphicEq else Icons.AutoMirrored.Rounded.VolumeUp,
                                    contentDescription = null,
                                    tint = if (isSegActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    BilingualInlineText(
                                        rawText = seg.spokenText.ifBlank { seg.displayCaption },
                                        language = language,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (isSegActive) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (seg.isFromSource) {
                                                seg.sourceCitation.ifBlank { if (isAr) "من المادة" else com.example.core.uiLabel("From Material") }
                                            } else {
                                                if (isAr) "تشبيه / توضيح إضافي" else com.example.core.uiLabel("Analogy / Supplemental")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (seg.isFromSource) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }


        if (reading.isEmpty() || controlsOpen || state.pipelineState.isRunning || state.pipelineState.failedStage != null) {
        // 1. Hero Header + Real Course Coverage Progress Bar
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.RecordVoiceOver,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = if (isAr) "المدرّس الخصوصي الذكي المستقل" else com.example.core.uiLabel("Autonomous AI Private Tutor"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (state.syllabusTopics.isNotEmpty()) {
                                    if (isAr) "التغطية الفعلية: ${state.masteredTopicsCount}/${state.syllabusTopics.size} موضوع (${state.realCoveragePercent}%)"
                                    else "${com.example.core.uiLabel("Real Coverage")}: ${state.masteredTopicsCount}/${state.syllabusTopics.size} ${com.example.core.uiLabel("topics")} (${state.realCoveragePercent}%)"
                                } else {
                                    if (isAr) "يقرأ المادة كاملة، يبني خريطة المنهج، ويشرح بالصوت والسبورة التفاعلية"
                                    else com.example.core.uiLabel("Reads full material, maps full curriculum, and teaches live with voice & smartboard")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (state.syllabusTopics.isNotEmpty()) {
                        FilledTonalButton(
                            onClick = { showCurriculumMap = !showCurriculumMap },
                            modifier = Modifier.testTag("toggle_curriculum_map_button")
                        ) {
                            Icon(Icons.Rounded.AccountTree, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (isAr) "خريطة المنهج" else com.example.core.uiLabel("Curriculum"),
                                style = MaterialTheme.typography.labelMedium
                            )
                            Icon(
                                imageVector = if (showCurriculumMap) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                if (state.syllabusTopics.isNotEmpty()) {
                    LinearProgressIndicator(
                        progress = { (state.realCoveragePercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )
                }

                // Material Extraction Completeness Truthful Banner
                state.extractionReport?.let { report ->
                    ExtractionCompletenessStrip(
                        report = report,
                        isRunningOcr = state.isRunningRemainingOcr,
                        isAr = isAr,
                        onRunRemainingOcr = onRunRemainingOcr
                    )
                }

                // Primary Action: Build Full Course Syllabus OR Start/Continue Teaching
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.syllabusTopics.isEmpty()) {
                        Button(
                            onClick = onBuildSyllabus,
                            enabled = hasFiles && !state.isBuildingSyllabus,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("build_course_syllabus_button")
                        ) {
                            if (state.isBuildingSyllabus) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (state.isBuildingSyllabus) {
                                    if (isAr) "جارٍ قراءة المادة وبناء خريطة المنهج..." else "${com.example.core.uiLabel("Analyzing full material & mapping course")}..."
                                } else {
                                    if (isAr) "تحليل المادة بالكامل وبناء خطة التدريس" else com.example.core.uiLabel("Analyze Full Material & Build Course Plan")
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Button(
                            onClick = {
                                if (socraticModeEnabled || selectedBloomDepth != BloomTutorDepth.UNDERSTAND) {
                                    val base = if (isAr) {
                                        if (state.segments.isEmpty()) "ابدأ شرح هذا الموضوع بأسلوب تفاعلي." else "واصل الشرح للخطوة التالية."
                                    } else {
                                        if (state.segments.isEmpty()) "Start teaching this topic interactively." else "Continue to the next step."
                                    }
                                    onRequestNextTurn(
                                        buildPedagogyPrompt(base, selectedBloomDepth, socraticModeEnabled, language),
                                        false
                                    )
                                } else {
                                    onRequestNextTurn(null, false)
                                }
                            },
                            enabled = !state.isGeneratingTurn && !state.isBuildingSyllabus,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("autonomous_next_step_button")
                        ) {
                            if (state.isGeneratingTurn) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = when {
                                    state.isGeneratingTurn -> if (isAr) "المدرّس يجهّز الشرح والرسم..." else "${com.example.core.uiLabel("Tutor preparing step & board")}..."
                                    state.segments.isEmpty() -> if (isAr) "ابدأ شرح هذا الموضوع" else com.example.core.uiLabel("Start Teaching Topic")
                                    state.isAutopilotEnabled && !state.isLessonPaused -> if (isAr) "تخطي للخطوة التالية (الشرح التلقائي نشط)" else "${com.example.core.uiLabel("Next Step (Autopilot Active")})"
                                    else -> if (isAr) "واصل الشرح (الخطوة التالية)" else "${com.example.core.uiLabel("Continue Lesson (Next Step")})"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onBuildSyllabus,
                            enabled = hasFiles && !state.isBuildingSyllabus && !state.isGeneratingTurn,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("rebuild_syllabus_button")
                        ) {
                            Icon(Icons.Rounded.Replay, contentDescription = if (isAr) "إعادة بناء المنهج" else com.example.core.uiLabel("Rebuild map"), modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Adaptive Pedagogy Control Strip (Bloom's Taxonomy + Socratic Mode + Mastery Pulse Checks)
                if (state.syllabusTopics.isNotEmpty()) {
                    TutorPedagogyControlStrip(
                        language = language,
                        selectedDepth = selectedBloomDepth,
                        socraticMode = socraticModeEnabled,
                        enabled = !state.isGeneratingTurn && !state.isBuildingSyllabus,
                        onSelectDepth = { selectedBloomDepth = it },
                        onToggleSocratic = { socraticModeEnabled = !socraticModeEnabled },
                        onTriggerPulseCheck = { prompt ->
                            onRequestNextTurn(prompt, true)
                        }
                    )
                }

                // Live Autonomous Professor Lifecycle Status & Autopilot / Pause / Auto-Listen Controls
                if (state.syllabusTopics.isNotEmpty()) {
                    val liveStatusLabel = when {
                        isListening -> if (isAr) "يستمع إليك الآن — تحدث بإجابتك..." else "${com.example.core.uiLabel("Listening to your answer")}..."
                        state.isLessonPaused -> if (isAr) "تم إيقاف الدرس مؤقتاً — اضغط متابعة للاستئناف" else com.example.core.uiLabel("Lesson paused — tap Resume to continue")
                        else -> if (isAr) state.teachingState.arLabel else state.teachingState.enLabel
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            when {
                                isListening -> ErrorCoral.copy(alpha = 0.6f)
                                state.teachingState == AutonomousTeachingState.COMPLETED -> SuccessGreen.copy(alpha = 0.6f)
                                else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("autonomous_lifecycle_status_strip")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isListening -> ErrorCoral
                                                state.teachingState == AutonomousTeachingState.COMPLETED -> SuccessGreen
                                                isSpeaking -> MaterialTheme.colorScheme.primary
                                                else -> MaterialTheme.colorScheme.secondary
                                            }
                                        )
                                )
                                Text(
                                    text = liveStatusLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (state.currentSubConcept.isNotBlank()) {
                                    Text(
                                        text = state.currentSubConcept,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 150.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilterChip(
                                    selected = state.isAutopilotEnabled,
                                    onClick = onToggleAutopilot,
                                    leadingIcon = {
                                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                                    },
                                    label = {
                                        Text(
                                            text = if (state.isAutopilotEnabled) {
                                                if (isAr) "تدريس تلقائي مستمر" else com.example.core.uiLabel("Autopilot ON")
                                            } else {
                                                if (isAr) "وضع يدوي" else com.example.core.uiLabel("Manual Mode")
                                            },
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    modifier = Modifier.testTag("autonomous_autopilot_toggle")
                                )
                                FilterChip(
                                    selected = state.isVoiceAutoListenEnabled,
                                    onClick = onToggleVoiceAutoListen,
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(15.dp))
                                    },
                                    label = {
                                        Text(
                                            text = if (state.isVoiceAutoListenEnabled) {
                                                if (isAr) "استماع تلقائي بعد السؤال" else com.example.core.uiLabel("Auto-Listen ON")
                                            } else {
                                                if (isAr) "ميكروفون يدوي" else com.example.core.uiLabel("Manual Mic")
                                            },
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    modifier = Modifier.testTag("autonomous_autolisten_toggle")
                                )
                                AssistChip(
                                    onClick = {
                                        if (!state.isLessonPaused) {
                                            audioEngine.pause()
                                            speechController.stopListening()
                                        }
                                        onToggleLessonPause()
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (state.isLessonPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = if (state.isLessonPaused) {
                                                if (isAr) "متابعة الدرس" else com.example.core.uiLabel("Resume Lesson")
                                            } else {
                                                if (isAr) "إيقاف مؤقت" else com.example.core.uiLabel("Pause Lesson")
                                            },
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    modifier = Modifier.testTag("autonomous_pause_resume_button")
                                )
                            }
                        }
                    }
                }

                // 11-Stage Material Processing & Lesson Generation Pipeline Progress Tracker
                if (state.pipelineState.isRunning || state.pipelineState.failedStage != null) {
                    MaterialPipelineProgressCard(
                        pipelineState = state.pipelineState,
                        isAr = isAr,
                        onRetryFromFailedStage = onBuildSyllabus
                    )
                }
            }
        }

        // 2. Collapsible Full Course Curriculum & Prerequisite Map
        AnimatedVisibility(visible = showCurriculumMap && state.syllabusTopics.isNotEmpty()) {
            CourseCurriculumMapCard(
                topics = state.syllabusTopics,
                activeTopicId = state.activeTopic?.id.orEmpty(),
                isAr = isAr,
                onSelectTopic = { topicId ->
                    audioEngine.stop()
                    onSelectTopic(topicId)
                    showCurriculumMap = false
                },
                onUpdateStatus = onUpdateTopicStatus,
                onJumpToCitation = onJumpToCitation
            )
        }

        // 3. Active Topic Banner + 6 Pedagogical Teaching Style Chips
        state.activeTopic?.let { topic ->
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                border = studioHairlineBorder(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            if (topic.chapterTitle.isNotBlank() || topic.unitTitle.isNotBlank()) {
                                Text(
                                    text = listOf(topic.chapterTitle, topic.unitTitle).filter { it.isNotBlank() }.joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = topic.topicTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isAr)
                                    "الأهداف المغطاة: ${topic.objectivesCoveredCount}/${topic.objectivesTotalCount} • المصدر: ${topic.sourceFileName} (ص ${topic.startPage}–${topic.endPage})"
                                else
                                    "${com.example.core.uiLabel("Objectives")}: ${topic.objectivesCoveredCount}/${topic.objectivesTotalCount} • ${com.example.core.uiLabel("Source")}: ${topic.sourceFileName} (p.${topic.startPage}–${topic.endPage})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (topic.sourceFileName.isNotBlank()) {
                            IconButton(
                                onClick = { onJumpToCitation(topic.sourceFileName, topic.startPage) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("open_active_topic_source")
                            ) {
                                Icon(
                                    Icons.Rounded.Bookmark,
                                    contentDescription = if (isAr) "فتح صفحة المصدر" else com.example.core.uiLabel("Open source page"),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    // 6 Adaptive Teaching Style Selector Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AutonomousTeachingStyle.entries.forEach { style ->
                            FilterChip(
                                selected = state.preferredStyle == style,
                                onClick = { onSelectTeachingStyle(style) },
                                label = {
                                    Text(
                                        text = if (isAr) style.arLabel else style.enLabel,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag("teaching_style_${style.key.lowercase()}")
                            )
                        }
                    }
                }
            }
        }

        }
        // 5. Real-Device Offline Multi-Engine Audio Control, Voice Picker & Live Diagnostics Bar
        HybridAudioControlBar(
            playbackState = playbackState,
            isMuted = isMuted,
            speechRate = speechRate,
            segmentProgressFlow = audioEngine.segmentProgress,
            hasSegments = reading.isNotEmpty(),
            diagnostics = diagnostics,
            voiceCount = availableVoices.size,
            showDiagnostics = showAudioDiagnostics,
            isAr = isAr,
            onTogglePlayPause = {
                when (playbackState) {
                    AudioPlaybackState.PLAYING, AudioPlaybackState.LOADING -> audioEngine.pause()
                    AudioPlaybackState.PAUSED -> audioEngine.resume()
                    else -> {
                        if (reading.isNotEmpty()) {
                            val startIdx = (if (activeSegmentIndex < 0) state.activeSegmentIndexSaved else activeSegmentIndex).coerceIn(0, reading.lastIndex)
                            val bId = state.activeBoardId
                            audioEngine.speakSegments(
                                segments = reading,
                                language = language,
                                startIndex = startIdx,
                                onSegmentCompleted = { segIdx ->
                                    if (bId.isNotBlank()) classroomActions.onMarkSegmentCompleted(bId, segIdx)
                                }
                            )
                        }
                    }
                }
            },
            onReplaySegment = { audioEngine.replayCurrentSegment() },
            onStop = { audioEngine.stop() },
            onToggleMute = { audioEngine.toggleMute() },
            onSelectSpeed = { audioEngine.setSpeechRate(it) },
            onOpenVoicePicker = { showVoicePicker = true },
            onToggleDiagnostics = { showAudioDiagnostics = !showAudioDiagnostics },
            onRunSelfTest = {
                showAudioDiagnostics = true
                audioEngine.runLiveAudioSelfTest(language)
            },
            onInstallTtsData = {
                HybridProfessorAudioEngine.openTtsSettingsOrInstall(context)
            },
            onRefreshLocalTts = {
                audioEngine.refreshLocalTtsEngines()
            }
        )


        // Visible Actionable Error Card (never silent, zero raw quota dumps)
        if (!state.errorMessage.isNullOrBlank()) {
            AiActionableErrorCard(
                message = state.errorMessage,
                language = language,
                onOpenAiEngineClick = onOpenAiEngineClick,
                onRetry = when {
                    !hasFiles || state.isBuildingSyllabus || state.isGeneratingTurn -> null
                    state.syllabusTopics.isEmpty() -> onBuildSyllabus
                    else -> ({ onRequestNextTurn(null, false) })
                }
            )
        }

        // 4. Active Interrupt Auto-Resume Banner
        val activeInterrupt = state.interruptStack.lastOrNull()
        if (activeInterrupt != null) {
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("interrupt_resume_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.QuestionAnswer, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isAr) "أجبتُ عن مقاطعتك — جاهز للعودة إلى الدرس" else com.example.core.uiLabel("Interrupt answered — ready to resume lesson"),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = activeInterrupt.resumeNote.ifBlank { activeInterrupt.topicTitle },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilledTonalButton(
                        onClick = onResumeFromInterrupt,
                        enabled = !state.isGeneratingTurn,
                        modifier = Modifier.testTag("resume_after_interrupt_button")
                    ) {
                        Text(if (isAr) "استئناف الدرس" else com.example.core.uiLabel("Resume"))
                    }
                }
            }
        }

        // 6. Centerpiece Interactive Multi-Board Smartboard Workspace (Fullscreen Edge-to-Edge, Side Professor, Timeline Drawings, Completeness Guard & In-Board Quizzes)
        val activeBoardSegments = state.activeClassroomBoard?.segments?.ifEmpty { state.segments } ?: state.segments
        ClassroomBoardWorkspace(
            state = state,
            presentation = classroomState,
            playbackState = playbackState,
            studentMicRms = 0f,
            language = language,
            actions = effectiveClassroomActions,
            onPlayOrResumeVoice = {
                when (playbackState) {
                    AudioPlaybackState.PAUSED -> audioEngine.resume()
                    else -> {
                        if (activeBoardSegments.isNotEmpty()) {
                            val startIdx = state.activeSegmentIndexSaved.coerceIn(0, activeBoardSegments.lastIndex)
                            val bId = state.activeBoardId
                            audioEngine.speakSegments(
                                segments = activeBoardSegments,
                                language = language,
                                startIndex = startIdx,
                                onSegmentCompleted = { segIdx ->
                                    if (bId.isNotBlank()) classroomActions.onMarkSegmentCompleted(bId, segIdx)
                                }
                            )
                        } else if (!state.isGeneratingTurn) {
                            classroomActions.onPrepareFullLesson(false)
                        }
                    }
                }
            },
            onPauseVoice = { audioEngine.pause() },
            onSpeakSegmentAt = { idx ->
                if (activeBoardSegments.isNotEmpty()) {
                    val bId = state.activeBoardId
                    audioEngine.speakSegments(
                        segments = activeBoardSegments,
                        language = language,
                        startIndex = idx.coerceIn(0, activeBoardSegments.lastIndex),
                        onSegmentCompleted = { segIdx ->
                            if (bId.isNotBlank()) classroomActions.onMarkSegmentCompleted(bId, segIdx)
                        }
                    )
                }
            },
            onLoadSourcePageBitmap = onLoadSourcePageBitmap,
            onJumpToCitation = onJumpToCitation,
            onRetryScientificImage = onRetryScientificImage,
            onClearSmartboard = onClearSmartboard
        )

        // Preserve legacy single-turn Smartboard display if user generated a single turn before running 3-phase multi-board preparation
        if (state.classroomBoards.isEmpty() && state.boardElements.isNotEmpty()) {
            val legacyProgress by audioEngine.segmentProgress.collectAsStateWithLifecycle()
            DynamicSmartboardCanvas(
                elements = state.boardElements,
                activeLinkedElementIds = activeLinkedElementIds,
                isProfessorSpeaking = isSpeaking,
                generatingImageElementIds = state.generatingImageElementIds,
                imageErrorsByElementId = state.imageErrorsByElementId,
                language = language,
                onLoadSourcePageBitmap = onLoadSourcePageBitmap,
                onJumpToCitation = onJumpToCitation,
                onRetryScientificImage = onRetryScientificImage,
                onClearBoard = onClearSmartboard,
                segments = state.segments,
                activeSegmentIndex = activeSegmentIndex,
                segmentProgress = legacyProgress
            )
        }

        // Autonomous 3D Lab recommendation banner whenever the AI Tutor identifies a spatial 3D concept
        if (state.stageFocus == TutorStageFocus.MODEL_3D_FOCUS || state.recommended3DConcept.isNotBlank()) {
            Recommended3DLabBanner(
                conceptName = state.recommended3DConcept.ifBlank { state.activeTopic?.topicTitle.orEmpty() },
                language = language,
                onOpen3DLab = onOpen3DLab
            )
        }

        // 8. Comprehension Checkpoint Card (when professor asks a question)
        if (state.checkpointQuestion.isNotBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("checkpoint_question_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Text(
                            text = if (isAr) "سؤال التحقق من الفهم" else com.example.core.uiLabel("Understanding Check"),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    BilingualInlineText(
                        rawText = state.checkpointQuestion,
                        language = language,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (state.checkpointHint.isNotBlank()) {
                        TextButton(
                            onClick = { showCheckpointHint = !showCheckpointHint },
                            modifier = Modifier.testTag("toggle_checkpoint_hint")
                        ) {
                            Icon(Icons.Rounded.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (showCheckpointHint) (if (isAr) "إخفاء التلميح" else com.example.core.uiLabel("Hide Hint")) else (if (isAr) "إظهار تلميح" else com.example.core.uiLabel("Show Hint")))
                        }
                        AnimatedVisibility(visible = showCheckpointHint) {
                            BilingualInlineText(
                                rawText = state.checkpointHint,
                                language = language,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }
        }

        // Suggest moving to next topic once objectives are mastered
        if (state.suggestNextTopic && state.syllabusTopics.size > 1) {
            val activeIdx = state.syllabusTopics.indexOfFirst { it.id == state.activeTopic?.id }
            val nextTopic = state.syllabusTopics.getOrNull(activeIdx + 1)
            if (nextTopic != null) {
                FilledTonalButton(
                    onClick = {
                        audioEngine.stop()
                        onSelectTopic(nextTopic.id)
                        onRequestNextTurn(null, false)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("advance_next_topic_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isAr) "الانتقال للموضوع التالي: ${nextTopic.topicTitle}" else "${com.example.core.uiLabel("Next Topic")}: ${nextTopic.topicTitle}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 9. Interactive Student Voice + Text Input Bar (Answer Checkpoint OR Interrupt with Any Question)
        if (state.syllabusTopics.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = studioHairlineBorder(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isAr) "تفاعل مع المدرّس أو قاطعه بأي سؤال (نصاً أو صوتاً)" else "${com.example.core.uiLabel("Respond or Interrupt Tutor with Any Question (Text or Voice")})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = studentInputText,
                            onValueChange = { studentInputText = it },
                            placeholder = {
                                Text(
                                    if (isAr) "اكتب إجابتك، اشرح بأسلوبك، أو اسأل سؤالاً..."
                                    else "${com.example.core.uiLabel("Type your answer, explain in your own words, or ask")}..."
                                )
                            },
                            maxLines = 3,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("autonomous_student_input")
                        )

                        FilledTonalIconButton(
                            onClick = {
                                if (isListening) {
                                    speechController.stopListening()
                                } else {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        micPermissionError = null
                                        startVoiceCapture(
                                            autoSubmitAnswer = state.isAutopilotEnabled && state.checkpointQuestion.isNotBlank()
                                        )
                                    } else {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("autonomous_voice_mic_button")
                        ) {
                            Icon(
                                imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = if (isAr) "تحدث بالميكروفون" else com.example.core.uiLabel("Speak with microphone"),
                                tint = if (isListening) ErrorCoral else MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    if (!micPermissionError.isNullOrBlank() || !speechError.isNullOrBlank()) {
                        Text(
                            text = micPermissionError ?: speechError.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = {
                                val text = studentInputText.trim()
                                if (text.isNotEmpty()) {
                                    studentInputText = ""
                                    audioEngine.pause()
                                    onRequestNextTurn(text, false)
                                }
                            },
                            enabled = studentInputText.isNotBlank() && !state.isGeneratingTurn,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("autonomous_send_answer_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isAr) "إرسال الإجابة" else com.example.core.uiLabel("Submit Answer"))
                        }

                        OutlinedButton(
                            onClick = {
                                val text = studentInputText.trim()
                                if (text.isNotEmpty()) {
                                    studentInputText = ""
                                    audioEngine.pause()
                                    onRequestNextTurn(text, true)
                                }
                            },
                            enabled = studentInputText.isNotBlank() && !state.isGeneratingTurn,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("autonomous_interrupt_question_button")
                        ) {
                            Icon(Icons.Rounded.QuestionAnswer, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isAr) "مقاطعة بسؤال" else com.example.core.uiLabel("Interrupt & Ask"))
                        }

                        AssistChip(
                            onClick = {
                                audioEngine.pause()
                                onRequestNextTurn(
                                    if (isAr) "لم أفهم هذه النقطة جيداً، اشرحها لي بأسلوب مختلف مع مثال مبسّط ورسم أوضح."
                                    else "${com.example.core.uiLabel("I didn't fully understand that. Please reteach it using a simpler style, concrete example, and clearer visual")}.",
                                    false
                                )
                            },
                            enabled = !state.isGeneratingTurn,
                            label = { Text(if (isAr) "أعد الشرح بطريقة أبسط" else com.example.core.uiLabel("Reteach Simpler")) },
                            modifier = Modifier.testTag("autonomous_reteach_simpler_chip")
                        )
                    }
                }
            }
        }
    }

    // Offline System TTS Voice Picker Sheet
    if (showVoicePicker) {
        VoicePickerSheet(
            diagnostics = diagnostics,
            availableVoices = availableVoices,
            installedEngines = installedEngines,
            selectedVoiceId = selectedVoiceId,
            speechRate = speechRate,
            speechPitch = speechPitch,
            language = language,
            onSelectVoice = { voice ->
                audioEngine.selectLocalVoice(voice, resumeIfPlaying = true)
            },
            onAuditionVoice = { voice ->
                audioEngine.auditionVoice(voice, language)
            },
            onSpeechRateChange = { audioEngine.setSpeechRate(it) },
            onSpeechPitchChange = { audioEngine.setSpeechPitch(it) },
            onRefreshEngines = { audioEngine.refreshLocalTtsEngines() },
            onOpenSystemTtsSettings = {
                HybridProfessorAudioEngine.openTtsSettingsOrInstall(context)
            },
            onDismiss = { showVoicePicker = false }
        )
    }
}

@Composable
private fun ExtractionCompletenessStrip(
    report: MaterialExtractionReportEntity,
    isRunningOcr: Boolean,
    isAr: Boolean,
    onRunRemainingOcr: () -> Unit
) {
    val unextractable = remember(report.unextractablePagesJson) {
        runCatching {
            val arr = JSONArray(report.unextractablePagesJson)
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }.getOrDefault(emptyList())
    }
    val hasPending = unextractable.isNotEmpty()
    val tint = if (hasPending) MaterialTheme.colorScheme.secondary else SuccessGreen

    Surface(
        color = tint.copy(alpha = 0.12f),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (hasPending) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isAr)
                            "استيعاب المادة: ${report.extractedTextPages}/${report.totalPages} صفحة (${report.coveragePercent}%) • OCR: ${report.ocrCompletedPages}"
                        else
                            "${com.example.core.uiLabel("Material Read")}: ${report.extractedTextPages}/${report.totalPages} ${com.example.core.uiLabel("pages")} (${report.coveragePercent}%) • OCR: ${report.ocrCompletedPages}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (hasPending) {
                    TextButton(
                        onClick = onRunRemainingOcr,
                        enabled = !isRunningOcr,
                        modifier = Modifier.testTag("run_remaining_ocr_button")
                    ) {
                        if (isRunningOcr) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.DocumentScanner, contentDescription = null, modifier = Modifier.size(15.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isAr) "إكمال OCR (${unextractable.size})" else "${com.example.core.uiLabel("Run OCR")} (${unextractable.size})",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            if (hasPending) {
                Text(
                    text = if (isAr)
                        "صفحات لم يُستخرج نصها بعد (لن يخمّن المدرّس محتواها): ${unextractable.take(5).joinToString("، ")}"
                    else
                        "Unextracted pages (tutor will never fabricate these): ${unextractable.take(5).joinToString(", ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CourseCurriculumMapCard(
    topics: List<CourseTopicEntity>,
    activeTopicId: String,
    isAr: Boolean,
    onSelectTopic: (String) -> Unit,
    onUpdateStatus: (String, TopicCoverageStatus) -> Unit,
    onJumpToCitation: (String, Int) -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        border = studioHairlineBorder(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("course_curriculum_map_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (isAr) "خريطة المنهج الكاملة (اضغط على أي موضوع للبدء أو التخطي)" else "${com.example.core.uiLabel("Full Course Knowledge Map (Tap any topic to study or skip")})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            topics.forEach { topic ->
                val status = TopicCoverageStatus.fromKey(topic.coverageStatus)
                val isSelected = topic.id == activeTopicId
                val statusColor = when (status) {
                    TopicCoverageStatus.MASTERED -> SuccessGreen
                    TopicCoverageStatus.IN_PROGRESS -> MaterialTheme.colorScheme.primary
                    TopicCoverageStatus.SKIPPED -> MaterialTheme.colorScheme.outline
                    TopicCoverageStatus.NOT_STARTED -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(12.dp),
                    border = if (isSelected) BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectTopic(topic.id) }
                        .testTag("curriculum_topic_${topic.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = when (status) {
                                TopicCoverageStatus.MASTERED -> Icons.Rounded.CheckCircle
                                TopicCoverageStatus.SKIPPED -> Icons.Rounded.SkipNext
                                else -> Icons.Rounded.RadioButtonUnchecked
                            },
                            contentDescription = status.key,
                            tint = statusColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${topic.orderIndex + 1}. ${topic.topicTitle}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${topic.chapterTitle.ifBlank { topic.unitTitle }} • ${topic.sourceFileName} (p.${topic.startPage}–${topic.endPage})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = {
                                val next = if (status == TopicCoverageStatus.MASTERED) TopicCoverageStatus.NOT_STARTED else TopicCoverageStatus.MASTERED
                                onUpdateStatus(topic.id, next)
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = if (isAr) "تحديد كمُتقَن" else com.example.core.uiLabel("Toggle mastered"),
                                tint = if (status == TopicCoverageStatus.MASTERED) SuccessGreen else MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        if (topic.sourceFileName.isNotBlank()) {
                            IconButton(
                                onClick = { onJumpToCitation(topic.sourceFileName, topic.startPage) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Bookmark,
                                    contentDescription = if (isAr) "فتح المصدر" else com.example.core.uiLabel("Open source"),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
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
private fun HybridAudioControlBar(
    playbackState: AudioPlaybackState,
    isMuted: Boolean,
    speechRate: Float,
    segmentProgressFlow: kotlinx.coroutines.flow.StateFlow<Float>,
    hasSegments: Boolean,
    diagnostics: com.example.domain.voice.AudioDiagnostics,
    voiceCount: Int,
    showDiagnostics: Boolean,
    isAr: Boolean,
    onTogglePlayPause: () -> Unit,
    onReplaySegment: () -> Unit,
    onStop: () -> Unit,
    onToggleMute: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onOpenVoicePicker: () -> Unit,
    onToggleDiagnostics: () -> Unit,
    onRunSelfTest: () -> Unit,
    onInstallTtsData: () -> Unit,
    onRefreshLocalTts: () -> Unit = {}
) {
    val localContext = LocalContext.current
    val pack = remember(localContext) { com.example.domain.voice.LocalNarrator(localContext.applicationContext) }
    val downloadScope = androidx.compose.runtime.rememberCoroutineScope()
    var downloading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var revision by remember { mutableStateOf(0) }
    val neuralEnabled = remember(revision, diagnostics.lastError, playbackState) { pack.enabled }
    val backendBadgeText = if (neuralEnabled) "Supertonic 3 · Offline" else when (diagnostics.activeBackend) {
        AudioEngineBackend.LOCAL_ANDROID_TTS -> if (isAr) "صوت محلي بدون إنترنت (Android TTS)" else com.example.core.uiLabel("Offline Android TTS")
        AudioEngineBackend.CLOUD_GEMINI_TTS -> if (isAr) "صوت سحابي" else com.example.core.uiLabel("Cloud TTS")
        AudioEngineBackend.INITIALIZING -> if (isAr) "جاري اكتشاف أصوات الجهاز..." else "${com.example.core.uiLabel("Scanning Device Voices")}..."
        AudioEngineBackend.UNAVAILABLE -> if (isAr) "حزمة الصوت المحلي غير مفعّلة" else com.example.core.uiLabel("Local Voice Pack Missing")
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 2.dp,
        border = BorderStroke(
            1.dp,
            if (playbackState == AudioPlaybackState.ERROR) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hybrid_audio_control_bar")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledIconButton(
                        onClick = onTogglePlayPause,
                        enabled = hasSegments,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("audio_play_pause_button")
                    ) {
                        when (playbackState) {
                            AudioPlaybackState.LOADING -> CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            AudioPlaybackState.PLAYING -> Icon(
                                Icons.Rounded.Pause,
                                contentDescription = if (isAr) "إيقاف مؤقت" else com.example.core.uiLabel("Pause")
                            )
                            else -> Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = if (isAr) "تشغيل الصوت" else com.example.core.uiLabel("Play")
                            )
                        }
                    }

                    IconButton(
                        onClick = onReplaySegment,
                        enabled = hasSegments,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("audio_replay_segment_button")
                    ) {
                        Icon(Icons.Rounded.Replay, contentDescription = if (isAr) "إعادة الفقرة" else com.example.core.uiLabel("Replay segment"))
                    }

                    IconButton(
                        onClick = onStop,
                        enabled = playbackState == AudioPlaybackState.PLAYING || playbackState == AudioPlaybackState.PAUSED,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("audio_stop_button")
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = if (isAr) "إيقاف" else com.example.core.uiLabel("Stop"))
                    }

                    IconButton(
                        onClick = onToggleMute,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("audio_mute_button")
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = if (isAr) "كتم الصوت" else com.example.core.uiLabel("Toggle mute"),
                            tint = if (isMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // Engine status pill (tappable to expand Audio Self-Test & Diagnostics)
                AssistChip(
                    onClick = onToggleDiagnostics,
                    leadingIcon = {
                        Icon(
                            imageVector = if (diagnostics.activeBackend == AudioEngineBackend.CLOUD_GEMINI_TTS)
                                Icons.Rounded.CloudDone else Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    },
                    label = {
                        Text(
                            text = backendBadgeText,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("audio_diagnostics_toggle_chip")
                )
            }

            // Speed pills + Live Audio Self-Test button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(0.75f, 1.0f, 1.25f, 1.5f).forEach { speed ->
                    FilterChip(
                        selected = kotlin.math.abs(speechRate - speed) < 0.05f,
                        onClick = { onSelectSpeed(speed) },
                        label = { Text("${speed}x", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("audio_speed_${(speed * 100).toInt()}")
                    )
                }
                Spacer(Modifier.width(4.dp))
                FilledTonalButton(
                    onClick = onOpenVoicePicker,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("open_voice_picker_bar_button")
                ) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isAr) {
                            if (voiceCount > 0) "أصوات الأستاذ ($voiceCount)" else "أصوات الأستاذ"
                        } else {
                            if (voiceCount > 0) "Voices ($voiceCount)" else "Voices"
                        },
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                OutlinedButton(
                    onClick = onRunSelfTest,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("audio_self_test_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isAr) "اختبار الصوت الآن" else com.example.core.uiLabel("Test Audio Now"),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            if (playbackState == AudioPlaybackState.PLAYING) {
                val liveSegmentProgress by segmentProgressFlow.collectAsStateWithLifecycle()
                LinearProgressIndicator(
                    progress = { liveSegmentProgress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            }

            // Visible Audio Self-Test Result, Full Diagnostics & Install Arabic Voice Data Shortcut
            TextButton(onClick = onToggleDiagnostics) { Text(if (isAr) "إعدادات الصوت المحلي" else "Offline voice settings") }
            if (showDiagnostics) {
                Text(if (isAr) "صوت محلي عربي وإنجليزي · Supertonic 3" else "Supertonic 3 · Offline Arabic & English")
                TextButton(onClick = {
                    runCatching { localContext.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(com.example.domain.voice.LocalNarrator.LICENSE))) }.onFailure { android.widget.Toast.makeText(localContext, com.example.domain.voice.LocalNarrator.LICENSE, android.widget.Toast.LENGTH_LONG).show() }
                }) { Text("OpenRAIL-M · Supertone") }
                var licenseAccepted by remember { mutableStateOf(false) }
                if (!pack.installed) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(checked = licenseAccepted,
                            onCheckedChange = { licenseAccepted = it }, enabled = !downloading)
                        Text(if (isAr) "أوافق على رخصة النموذج وقيود الاستخدام الواردة في الملحق أ."
                            else "I accept the model license and the use restrictions in Attachment A.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                OutlinedButton(enabled = !downloading && (pack.installed || licenseAccepted), onClick = {
                    if (pack.installed) {
                        pack.enabled = !pack.enabled
                        revision++
                    } else {
                        downloading = true
                        failed = false
                        downloadScope.launch {
                            try { pack.install(); revision++ }
                            catch (e: kotlinx.coroutines.CancellationException) { throw e }
                            catch (_: Exception) { failed = true }
                            finally { downloading = false }
                        }
                    }
                }) {
                    Text(when {
                        downloading -> if (isAr) "جارٍ تنزيل الصوت…" else "Downloading…"
                        neuralEnabled -> if (isAr) "استخدام صوت الجهاز" else "Use device voice"
                        pack.installed -> if (isAr) "تفعيل الصوت المحلي" else "Enable Supertonic"
                        else -> if (isAr) "تنزيل الصوت وتفعيله · حوالي ١٢٣ م.ب" else "Download & enable · ~123 MB"
                    })
                }
                if (failed) Text(if (isAr) "تعذّر التنزيل. تحقق من الاتصال والمساحة وأعد المحاولة." else "Download failed. Check storage and connection and retry.")
                if (neuralEnabled) {
                    var speaker by remember { mutableStateOf(pack.speaker) }
                    OutlinedButton(onClick = { speaker = (speaker + 1) % 10; pack.speaker = speaker }) {
                        Text((if (isAr) "تغيير الصوت " else "Change voice ") + (speaker + 1) + "/10")
                    }
                }
            }
            if (showDiagnostics || !diagnostics.lastError.isNullOrBlank() || diagnostics.lastTestStatus.isNotBlank()) {
                val hasFailure = !diagnostics.lastError.isNullOrBlank() || diagnostics.lastTestSucceeded == false
                Surface(
                    color = if (hasFailure)
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = if (isAr)
                                "المحرك النشط: $backendBadgeText • محرك الجهاز: ${diagnostics.localEnginePackage.ifBlank { "غير متاح" }}"
                            else
                                "Active Backend: $backendBadgeText • Device Engine: ${diagnostics.localEnginePackage.ifBlank { "None" }}",
                            style = MaterialTheme.typography.labelSmall
                        )
                        if (diagnostics.lastCloudModelUsed.isNotBlank() || diagnostics.lastAudioMimeType.isNotBlank() || diagnostics.lastHttpStatusCode != null) {
                            val httpPart = diagnostics.lastHttpStatusCode?.let { "HTTP $it" } ?: "—"
                            val sizePart = if (diagnostics.lastAudioSizeBytes > 0) "${diagnostics.lastAudioSizeBytes} B" else "0 B"
                            Text(
                                text = if (isAr)
                                    "Gemini TTS: ${diagnostics.lastCloudModelUsed.ifBlank { "—" }} (${diagnostics.lastCloudTransport.ifBlank { "—" }}) • الحالة: $httpPart • MIME: ${diagnostics.lastAudioMimeType.ifBlank { "—" }} • الحجم: $sizePart"
                                else
                                    "Gemini TTS: ${diagnostics.lastCloudModelUsed.ifBlank { "—" }} (${diagnostics.lastCloudTransport.ifBlank { "—" }}) • Status: $httpPart • MIME: ${diagnostics.lastAudioMimeType.ifBlank { "—" }} • Size: $sizePart",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        if (diagnostics.lastPlayerInitStatus.isNotBlank()) {
                            Text(
                                text = if (isAr)
                                    "المشغّل: ${diagnostics.lastPlayerInitStatus}"
                                else
                                    "${com.example.core.uiLabel("Player")}: ${diagnostics.lastPlayerInitStatus}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        if (!diagnostics.lastGeminiFailureReason.isNullOrBlank()) {
                            Text(
                                text = if (isAr)
                                    "سبب فشل Gemini: ${diagnostics.lastGeminiFailureReason}"
                                else
                                    "${com.example.core.uiLabel("Gemini Failure")}: ${diagnostics.lastGeminiFailureReason}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        if (diagnostics.lastTestStatus.isNotBlank()) {
                            val testColor = when (diagnostics.lastTestSucceeded) {
                                true -> SuccessGreen
                                false -> MaterialTheme.colorScheme.error
                                null -> MaterialTheme.colorScheme.primary
                            }
                            val testPrefix = when (diagnostics.lastTestSucceeded) {
                                true -> "✓ "
                                false -> "✗ "
                                null -> "… "
                            }
                            Text(
                                text = "$testPrefix${diagnostics.lastTestStatus}",
                                style = MaterialTheme.typography.labelSmall,
                                color = testColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (!diagnostics.lastError.isNullOrBlank()) {
                            Text(
                                text = if (isAr) "آخر خطأ: ${diagnostics.lastError}" else "${com.example.core.uiLabel("Last Error")}: ${diagnostics.lastError}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = onRefreshLocalTts,
                                modifier = Modifier.testTag("refresh_local_tts_button")
                            ) {
                                Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isAr) "إعادة فحص محرك الصوت المحلي" else com.example.core.uiLabel("Re-scan Local TTS"),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            if (!diagnostics.localArabicSupported) {
                                TextButton(
                                    onClick = onInstallTtsData,
                                    modifier = Modifier.testTag("install_tts_voice_data_button")
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = if (isAr) "إعدادات الصوت العربي في الجهاز" else com.example.core.uiLabel("Device TTS Settings"),
                                        style = MaterialTheme.typography.labelSmall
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MaterialPipelineProgressCard(
    pipelineState: MaterialPipelineState,
    isAr: Boolean,
    onRetryFromFailedStage: () -> Unit
) {
    val activeOrFailed = pipelineState.currentStage ?: pipelineState.failedStage
    val isFailed = pipelineState.failedStage != null && !pipelineState.isRunning

    Surface(
        color = if (isFailed) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
        else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isFailed) MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("material_pipeline_progress_card")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (pipelineState.isRunning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else if (isFailed) {
                        Icon(
                            Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        val stageTitle = activeOrFailed?.let { st ->
                            val stepLabel = if (isAr) st.labelAr else com.example.core.uiLabel(st.labelEn)
                            "(${st.stepNumber}/${MaterialPipelineStage.TOTAL_STAGES}) $stepLabel"
                        } ?: ""
                        if (stageTitle.isNotBlank()) {
                            Text(
                                text = stageTitle,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        }
                        if (pipelineState.statusDetail.isNotBlank()) {
                            Text(
                                text = pipelineState.statusDetail,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (isFailed) {
                    FilledTonalButton(
                        onClick = onRetryFromFailedStage,
                        modifier = Modifier.testTag("resume_pipeline_stage_button")
                    ) {
                        Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isAr) "إعادة المحاولة من هذه المرحلة" else com.example.core.uiLabel("Retry Stage"),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            if (pipelineState.isRunning) {
                LinearProgressIndicator(
                    progress = { pipelineState.progressFraction.coerceIn(0.05f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            }
        }
    }
}

