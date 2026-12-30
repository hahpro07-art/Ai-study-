package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.data.ai.TutorExpression
import com.example.data.ai.TutorStageFocus
import com.example.domain.voice.MouthViseme
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private val StudioBgTop = Color(0xFF0B1F1C)
private val StudioBgBottom = Color(0xFF13332D)
private val BlazerMain = Color(0xFF1E3246)
private val BlazerShadow = Color(0xFF142332)
private val BlazerLapel = Color(0xFF28435D)
private val ShirtWhite = Color(0xFFF3F6F8)
private val TieAccent = Color(0xFF1B8A7A)
private val SkinBase = Color(0xFFF0C4A0)
private val SkinShadow = Color(0xFFD9A27B)
private val SkinHighlight = Color(0xFFF9D8BC)
private val CheekWarm = Color(0xFFE58E7B)
private val HairDark = Color(0xFF231F24)
private val HairHighlight = Color(0xFF3E3843)
private val GlassesFrame = Color(0xFF1B2733)
private val MouthInterior = Color(0xFF5D222B)
private val TongueWarm = Color(0xFFC95A65)
private val LipColor = Color(0xFFB55A56)
private val ChalkGlowGold = Color(0xFFFFE082)

/**
 * Full Interactive Animated AI Professor Studio Card.
 * Renders a smooth 60 FPS procedural 2.5D professor avatar with:
 * - Real audio-driven lip-sync (MouthViseme + RMS audio amplitude)
 * - Dynamic facial expressions (EXPLAINING, POINTING_BOARD, THINKING, LISTENING, ENCOURAGING, QUESTIONING)
 * - Natural blink cycle, breathing, gaze direction, and pointing chalk stylus gesture
 * - Real-time symmetrical Audio Waveform bar synchronized to professor voice or student mic
 * - Interactive tap nod/sparkle response and stage focus toggle
 */
@Composable
fun AnimatedTutorStudioCard(
    expression: TutorExpression,
    viseme: MouthViseme,
    audioAmplitude: Float,
    studentMicRms: Float,
    isSpeaking: Boolean,
    isListening: Boolean,
    isThinking: Boolean,
    stageFocus: TutorStageFocus,
    language: AppLanguage,
    compactHeight: Boolean = false,
    standingFullBody: Boolean = false,
    pointTowardLeft: Boolean = true,
    onToggleStageFocus: () -> Unit,
    onTutorTapped: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR

    val auraTargetColor = when {
        isListening -> Color(0xFF26C6DA)
        isThinking -> Color(0xFFB39DDB)
        expression == TutorExpression.ANSWERING -> Color(0xFF4FC3F7)
        expression == TutorExpression.POINTING_BOARD -> Color(0xFFFFCA28)
        expression == TutorExpression.ENCOURAGING -> Color(0xFF69F0AE)
        expression == TutorExpression.QUESTIONING -> Color(0xFFFFAB40)
        expression == TutorExpression.IDLE && !isSpeaking -> Color(0xFF607D8B)
        else -> Color(0xFF4DB6AC)
    }
    val auraColor by animateColorAsState(
        targetValue = auraTargetColor,
        animationSpec = tween(380),
        label = "tutor_aura_color"
    )

    var tapPulseTrigger by remember { mutableStateOf(0) }
    val tapBounce = remember { Animatable(0f) }
    LaunchedEffect(tapPulseTrigger) {
        if (tapPulseTrigger > 0) {
            tapBounce.snapTo(0f)
            tapBounce.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium))
            tapBounce.animateTo(0f, tween(340))
        }
    }

    val statusText = remember(expression, isSpeaking, isListening, isThinking, isAr) {
        when {
            isListening -> if (isAr) "يستمع إليك الآن..." else "${com.example.core.uiLabel("Listening to you")}..."
            isThinking -> if (isAr) "يفكّر ويحضّر الشرح..." else "${com.example.core.uiLabel("Planning lesson")}..."
            isSpeaking && expression == TutorExpression.ANSWERING ->
                if (isAr) "يجيب على سؤالك" else com.example.core.uiLabel("Answering your question")
            isSpeaking && expression == TutorExpression.POINTING_BOARD ->
                if (isAr) "يشير ويرسم على السبورة" else com.example.core.uiLabel("Drawing & pointing on board")
            isSpeaking && expression == TutorExpression.QUESTIONING ->
                if (isAr) "يطرح سؤالاً تفاعلياً" else com.example.core.uiLabel("Asking a checkpoint question")
            isSpeaking && expression == TutorExpression.ENCOURAGING ->
                if (isAr) "يشجّعك ويثبّت الفهم" else com.example.core.uiLabel("Encouraging & reinforcing")
            isSpeaking -> if (isAr) "يشرح بصوت متزامن" else com.example.core.uiLabel("Speaking & explaining live")
            expression == TutorExpression.QUESTIONING ->
                if (isAr) "بانتظار إجابتك" else com.example.core.uiLabel("Awaiting your answer")
            else -> if (isAr) "المدرّس جاهز للتفاعل (وضع السكون)" else "${com.example.core.uiLabel("Tutor ready (Idle")})"
        }
    }

    Surface(
        color = StudioBgTop,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            width = if (isSpeaking || isListening) 1.6.dp else 1.dp,
            color = auraColor.copy(alpha = if (isSpeaking || isListening) 0.72f else 0.30f)
        ),
        shadowElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("animated_tutor_studio_card")
    ) {
        if (standingFullBody) {
            // Full-height Standing Virtual Professor docked beside the Smartboard (20% Row sibling)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(StudioBgTop, StudioBgBottom, Color(0xFF081714))))
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = auraColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(0.8.dp, auraColor.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(auraColor)
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFE0F2F1),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            tapPulseTrigger++
                            onTutorTapped()
                        }
                        .testTag("animated_tutor_avatar_canvas")
                ) {
                    AnimatedProfessorAvatarCanvas(
                        expression = expression,
                        viseme = viseme,
                        audioAmplitude = audioAmplitude,
                        isSpeaking = isSpeaking,
                        isListening = isListening,
                        isThinking = isThinking,
                        auraColor = auraColor,
                        tapBounce = tapBounce.value,
                        standingFullBody = true,
                        pointTowardLeft = pointTowardLeft,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                LiveAudioWaveformBar(
                    level = if (isListening) studentMicRms else audioAmplitude,
                    isActive = isSpeaking || isListening,
                    accentColor = auraColor,
                    barCount = 15,
                    barHeight = 22.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tutor_live_waveform")
                )
            }
        } else if (compactHeight) {
            // Sleek horizontal studio card for Phones so the character sits gracefully above the Smartboard without hiding content
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.horizontalGradient(listOf(StudioBgTop, StudioBgBottom)))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(104.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            tapPulseTrigger++
                            onTutorTapped()
                        }
                        .testTag("animated_tutor_avatar_canvas")
                ) {
                    AnimatedProfessorAvatarCanvas(
                        expression = expression,
                        viseme = viseme,
                        audioAmplitude = audioAmplitude,
                        isSpeaking = isSpeaking,
                        isListening = isListening,
                        isThinking = isThinking,
                        auraColor = auraColor,
                        tapBounce = tapBounce.value,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(auraColor)
                            )
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFE0F2F1),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = onToggleStageFocus,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("toggle_stage_focus_button")
                        ) {
                            Icon(
                                imageVector = if (stageFocus == TutorStageFocus.BOARD_FULL_FOCUS)
                                    Icons.Rounded.OpenInFull else Icons.Rounded.CloseFullscreen,
                                contentDescription = if (isAr) "تبديل حجم السبورة" else com.example.core.uiLabel("Toggle board focus"),
                                tint = Color(0xFFB2DFDB),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    LiveAudioWaveformBar(
                        level = if (isListening) studentMicRms else audioAmplitude,
                        isActive = isSpeaking || isListening,
                        accentColor = auraColor,
                        barCount = 19,
                        barHeight = 28.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tutor_live_waveform")
                    )

                    Text(
                        text = if (isAr) "اضغط على المدرّس للتفاعل أو تبديل العرض" else com.example.core.uiLabel("Tap tutor to interact or switch view"),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF80CBC4),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            // Rich vertical portrait studio card for Tablets (side-by-side) and Spotlight mode
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(StudioBgTop, StudioBgBottom)))
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        color = auraColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(0.8.dp, auraColor.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(auraColor)
                            )
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFE0F2F1),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = onToggleStageFocus,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("toggle_stage_focus_button")
                    ) {
                        Icon(
                            imageVector = if (stageFocus == TutorStageFocus.BOARD_FULL_FOCUS)
                                Icons.Rounded.OpenInFull else Icons.Rounded.CloseFullscreen,
                            contentDescription = if (isAr) "توسيع السبورة" else com.example.core.uiLabel("Expand board"),
                            tint = Color(0xFFB2DFDB),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.05f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            tapPulseTrigger++
                            onTutorTapped()
                        }
                        .testTag("animated_tutor_avatar_canvas")
                ) {
                    AnimatedProfessorAvatarCanvas(
                        expression = expression,
                        viseme = viseme,
                        audioAmplitude = audioAmplitude,
                        isSpeaking = isSpeaking,
                        isListening = isListening,
                        isThinking = isThinking,
                        auraColor = auraColor,
                        tapBounce = tapBounce.value,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                LiveAudioWaveformBar(
                    level = if (isListening) studentMicRms else audioAmplitude,
                    isActive = isSpeaking || isListening,
                    accentColor = auraColor,
                    barCount = 21,
                    barHeight = 30.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tutor_live_waveform")
                )
            }
        }
    }
}

/**
 * Ultra-compact Picture-in-Picture strip for `BOARD_FULL_FOCUS` mode:
 * keeps the animated lip-syncing professor and live audio waveform visible without taking vertical space.
 */
@Composable
fun CompactTutorPipChip(
    expression: TutorExpression,
    viseme: MouthViseme,
    audioAmplitude: Float,
    studentMicRms: Float,
    isSpeaking: Boolean,
    isListening: Boolean,
    isThinking: Boolean,
    language: AppLanguage,
    onExpandTutor: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val auraColor = when {
        isListening -> Color(0xFF26C6DA)
        isThinking -> Color(0xFFB39DDB)
        expression == TutorExpression.POINTING_BOARD -> Color(0xFFFFCA28)
        else -> Color(0xFF4DB6AC)
    }

    Surface(
        color = StudioBgTop,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, auraColor.copy(alpha = 0.5f)),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onExpandTutor)
            .testTag("compact_tutor_pip_chip")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
            ) {
                AnimatedProfessorAvatarCanvas(
                    expression = expression,
                    viseme = viseme,
                    audioAmplitude = audioAmplitude,
                    isSpeaking = isSpeaking,
                    isListening = isListening,
                    isThinking = isThinking,
                    auraColor = auraColor,
                    tapBounce = 0f,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = if (isAr) "المدرّس الذكي • وضع تركيز السبورة" else com.example.core.uiLabel("AI Tutor • Full Board Focus"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFE0F2F1),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                LiveAudioWaveformBar(
                    level = if (isListening) studentMicRms else audioAmplitude,
                    isActive = isSpeaking || isListening,
                    accentColor = auraColor,
                    barCount = 15,
                    barHeight = 16.dp,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Surface(
                color = auraColor.copy(alpha = 0.16f),
                shape = RoundedCornerShape(10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Rounded.RecordVoiceOver,
                        contentDescription = null,
                        tint = auraColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (isAr) "إظهار المدرّس" else com.example.core.uiLabel("Show Tutor"),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFE0F2F1)
                    )
                }
            }
        }
    }
}

/**
 * 1-tap banner shown whenever the Autonomous AI Tutor recommends exploring a spatial 3D model
 * (e.g. anatomy, molecular geometry, crystal lattice) in the built-in 3D Lab.
 */
@Composable
fun Recommended3DLabBanner(
    conceptName: String,
    language: AppLanguage,
    onOpen3DLab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    Surface(
        color = Color(0xFF122C38),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color(0xFF4DD0E1).copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen3DLab)
            .testTag("open_recommended_3d_lab_banner")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                color = Color(0xFF4DD0E1).copy(alpha = 0.18f),
                shape = CircleShape,
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.ViewInAr,
                        contentDescription = null,
                        tint = Color(0xFF4DD0E1),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isAr) "مجسّم ثلاثي الأبعاد مقترح للشرح" else com.example.core.uiLabel("Recommended Interactive 3D Visual"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFE0F7FA)
                )
                if (conceptName.isNotBlank()) {
                    Text(
                        text = conceptName,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF80DEEA),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Surface(
                color = Color(0xFF4DD0E1),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = if (isAr) "فتح 3D" else com.example.core.uiLabel("Open 3D"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF071D24),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

/**
 * Symmetrical multi-bar real-time Audio Waveform synchronized directly with live speech RMS
 * (professor voice or student microphone input).
 */
@Composable
fun LiveAudioWaveformBar(
    level: Float,
    isActive: Boolean,
    accentColor: Color,
    barCount: Int = 21,
    barHeight: Dp = 28.dp,
    modifier: Modifier = Modifier
) {
    val smoothLevel by animateFloatAsState(
        targetValue = if (isActive) level.coerceIn(0.06f, 1f) else 0.04f,
        animationSpec = tween(durationMillis = 70, easing = LinearEasing),
        label = "waveform_level"
    )
    val phase = if (isActive) {
        val infinite = rememberInfiniteTransition(label = "waveform_phase")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1250, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wave_phase"
        ).value
    } else {
        0f
    }

    Canvas(
        modifier = modifier.height(barHeight)
    ) {
        val count = barCount.coerceAtLeast(5)
        val gap = 3.dp.toPx()
        val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2.dp.toPx())
        val mid = (count - 1) / 2f
        val centerY = size.height / 2f

        for (i in 0 until count) {
            val distNorm = abs(i - mid) / mid.coerceAtLeast(1f)
            val envelopeWeight = 1f - distNorm * 0.62f
            val harmonic = if (isActive) {
                0.55f + 0.45f * abs(sin(phase + i * 0.72f))
            } else {
                0.22f + 0.14f * abs(sin(phase * 0.5f + i * 0.45f))
            }
            val frac = if (isActive) {
                (0.14f + smoothLevel * envelopeWeight * harmonic * 0.86f).coerceIn(0.12f, 1f)
            } else {
                (0.14f + 0.10f * envelopeWeight * harmonic).coerceIn(0.12f, 0.28f)
            }
            val h = (size.height * frac).coerceAtLeast(3.dp.toPx())
            val x = i * (barW + gap)
            val alpha = if (isActive) (0.45f + 0.55f * envelopeWeight) else 0.28f
            drawRoundRect(
                color = accentColor.copy(alpha = alpha),
                topLeft = Offset(x, centerY - h / 2f),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}

/**
 * Procedural 60 FPS 2.5D Animated Professor Canvas.
 * Uses only lightweight Compose Canvas vector primitives — zero videos, zero bitmaps,
 * low CPU/memory footprint across real Android phones and tablets.
 */
@Composable
private fun AnimatedProfessorAvatarCanvas(
    expression: TutorExpression,
    viseme: MouthViseme,
    audioAmplitude: Float,
    isSpeaking: Boolean,
    isListening: Boolean,
    isThinking: Boolean,
    auraColor: Color,
    tapBounce: Float,
    standingFullBody: Boolean = false,
    pointTowardLeft: Boolean = true,
    modifier: Modifier = Modifier
) {
    val isProfessorActive = isSpeaking || isListening || isThinking
    val breathPhase = if (isProfessorActive) {
        val infinite = rememberInfiniteTransition(label = "professor_idle")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(3400, easing = LinearEasing), RepeatMode.Restart),
            label = "breath"
        ).value
    } else {
        0f
    }
    val gesturePhase = if (isProfessorActive) {
        val infiniteGesture = rememberInfiniteTransition(label = "professor_gesture")
        infiniteGesture.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(1900, easing = LinearEasing), RepeatMode.Restart),
            label = "gesture"
        ).value
    } else {
        0f
    }

    // Natural organic eye blink timer
    var blinkTarget by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var cycle = 0
        while (true) {
            val waitMs = if (cycle % 3 == 0) 4100L else if (cycle % 2 == 0) 2950L else 3550L
            delay(waitMs)
            blinkTarget = 1f
            delay(125L)
            blinkTarget = 0f
            cycle++
        }
    }
    val blinkAmount by animateFloatAsState(
        targetValue = blinkTarget,
        animationSpec = tween(durationMillis = 85),
        label = "blink"
    )

    // Smooth real-time lip-sync openness driven strictly by active audio playback envelope / viseme.
    // Snaps immediately to 0f when audio stops, pauses, or finishes.
    val targetMouthOpen = when {
        !isSpeaking || audioAmplitude <= 0.008f -> 0f
        viseme == MouthViseme.CLOSED -> (audioAmplitude * 0.12f).coerceIn(0f, 0.12f)
        viseme == MouthViseme.SMALL_ROUND -> (0.24f + audioAmplitude * 0.30f).coerceIn(0.18f, 0.55f)
        viseme == MouthViseme.WIDE_EE -> (0.32f + audioAmplitude * 0.36f).coerceIn(0.24f, 0.70f)
        viseme == MouthViseme.ROUND_OO -> (0.40f + audioAmplitude * 0.42f).coerceIn(0.28f, 0.85f)
        viseme == MouthViseme.OPEN_AH -> (0.52f + audioAmplitude * 0.45f).coerceIn(0.40f, 1.0f)
        else -> audioAmplitude.coerceIn(0f, 1f)
    }
    val mouthOpen by animateFloatAsState(
        targetValue = targetMouthOpen,
        animationSpec = tween(durationMillis = if (isSpeaking) 55 else 35, easing = LinearEasing),
        label = "mouth_open"
    )

    val targetMouthWidth = when {
        !isSpeaking && expression == TutorExpression.ENCOURAGING -> 1.15f
        !isSpeaking && expression == TutorExpression.THINKING -> 0.82f
        !isSpeaking -> 0.96f
        viseme == MouthViseme.WIDE_EE -> 1.28f
        viseme == MouthViseme.ROUND_OO -> 0.66f
        viseme == MouthViseme.OPEN_AH -> 1.05f
        viseme == MouthViseme.SMALL_ROUND -> 0.82f
        else -> 0.96f
    }
    val mouthWidthFactor by animateFloatAsState(
        targetValue = targetMouthWidth,
        animationSpec = tween(durationMillis = 75),
        label = "mouth_width"
    )

    val targetHeadTilt = when {
        isThinking || expression == TutorExpression.THINKING -> -5.5f
        expression == TutorExpression.QUESTIONING -> 6.5f
        expression == TutorExpression.POINTING_BOARD && isSpeaking -> 4.0f
        expression == TutorExpression.ANSWERING && isSpeaking -> 2.5f
        isListening || expression == TutorExpression.LISTENING -> -3.2f
        else -> 0f
    }
    val headTilt by animateFloatAsState(
        targetValue = targetHeadTilt,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
        label = "head_tilt"
    )

    val boardDir = if (pointTowardLeft) -1f else 1f
    val targetGazeX = when {
        expression == TutorExpression.POINTING_BOARD || (standingFullBody && isSpeaking) -> 0.30f * boardDir
        isThinking || expression == TutorExpression.THINKING -> -0.22f * boardDir
        else -> if (standingFullBody) 0.14f * boardDir else 0f
    }
    val gazeX by animateFloatAsState(
        targetValue = targetGazeX,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "gaze_x"
    )
    val targetGazeY = when {
        isThinking || expression == TutorExpression.THINKING -> -0.24f
        expression == TutorExpression.POINTING_BOARD -> 0.06f
        else -> 0f
    }
    val gazeY by animateFloatAsState(
        targetValue = targetGazeY,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "gaze_y"
    )

    val targetBrowLift = when {
        expression == TutorExpression.QUESTIONING -> 0.36f
        expression == TutorExpression.ENCOURAGING -> 0.24f
        isThinking || expression == TutorExpression.THINKING -> -0.15f
        isListening -> 0.16f
        else -> if (isSpeaking) (audioAmplitude * 0.16f) else 0f
    }
    val browLift by animateFloatAsState(
        targetValue = targetBrowLift,
        animationSpec = tween(180),
        label = "brow_lift"
    )

    val pointingBlend by animateFloatAsState(
        targetValue = when {
            expression == TutorExpression.POINTING_BOARD -> 1f
            standingFullBody && isSpeaking -> 0.72f
            standingFullBody -> 0.28f
            else -> 0f
        },
        animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow),
        label = "pointing_blend"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val unit = if (standingFullBody) minOf(w * 0.92f, h * 0.42f) else minOf(w, h)
        val breathOffset = sin(breathPhase) * unit * 0.012f
        val speakBob = if (isSpeaking) sin(gesturePhase * 2f) * audioAmplitude * unit * 0.012f else 0f
        val nodOffset = -tapBounce * unit * 0.03f

        // 1. Studio atmospheric gradient + reactive halo behind tutor
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    auraColor.copy(alpha = if (isSpeaking || isListening) 0.28f else 0.16f),
                    StudioBgBottom,
                    StudioBgTop
                ),
                center = Offset(cx, h * 0.42f),
                radius = unit * 0.72f
            )
        )

        // Subtle acoustic halo rings when actively speaking or listening
        if (isSpeaking || isListening) {
            val ringRadius = unit * (0.34f + audioAmplitude * 0.08f + abs(sin(gesturePhase)) * 0.03f)
            drawCircle(
                color = auraColor.copy(alpha = 0.16f + audioAmplitude * 0.12f),
                radius = ringRadius,
                center = Offset(cx, h * 0.43f),
                style = Stroke(width = unit * 0.008f)
            )
        }

        // 2. Tailored Academic Body (Full Standing Figure vs Bust Portrait)
        val headCenter: Offset
        val headRx: Float
        val headRy: Float

        if (standingFullBody) {
            val floorY = h * 0.94f
            // Soft classroom studio floor shadow beneath standing feet
            drawOval(
                color = Color.Black.copy(alpha = 0.36f),
                topLeft = Offset(cx - unit * 0.36f, floorY - unit * 0.045f),
                size = Size(unit * 0.72f, unit * 0.09f)
            )

            // Standing Trousers & Shoes (lower body: 0.57h..0.94h)
            val waistY = h * 0.565f + breathOffset * 0.5f
            val trouserColor = Color(0xFF152433)
            val trouserShade = Color(0xFF0E1924)
            val shoeColor = Color(0xFF1E1B18)
            val legW = unit * 0.135f
            val legGap = unit * 0.035f
            // Left leg
            drawRoundRect(
                color = trouserColor,
                topLeft = Offset(cx - legGap / 2f - legW, waistY),
                size = Size(legW, (floorY - waistY - unit * 0.04f).coerceAtLeast(10f)),
                cornerRadius = CornerRadius(unit * 0.04f, unit * 0.04f)
            )
            // Right leg
            drawRoundRect(
                color = trouserShade,
                topLeft = Offset(cx + legGap / 2f, waistY),
                size = Size(legW, (floorY - waistY - unit * 0.04f).coerceAtLeast(10f)),
                cornerRadius = CornerRadius(unit * 0.04f, unit * 0.04f)
            )
            // Shoes
            drawOval(
                color = shoeColor,
                topLeft = Offset(cx - legGap / 2f - legW * 1.15f, floorY - unit * 0.075f),
                size = Size(legW * 1.25f, unit * 0.078f)
            )
            drawOval(
                color = shoeColor,
                topLeft = Offset(cx + legGap / 2f - legW * 0.05f, floorY - unit * 0.075f),
                size = Size(legW * 1.25f, unit * 0.078f)
            )

            // Tailored Full-Length Academic Blazer Torso (0.29h..0.59h)
            val shoulderTopY = h * 0.295f + breathOffset
            val blazerBottomY = h * 0.595f + breathOffset * 0.5f
            val shoulderHalfW = unit * 0.34f
            val waistHalfW = unit * 0.25f
            val blazerPath = Path().apply {
                moveTo(cx - waistHalfW, blazerBottomY)
                lineTo(cx - shoulderHalfW, shoulderTopY + unit * 0.06f)
                quadraticTo(cx - shoulderHalfW * 0.85f, shoulderTopY - unit * 0.01f, cx - unit * 0.13f, shoulderTopY - unit * 0.025f)
                lineTo(cx + unit * 0.13f, shoulderTopY - unit * 0.025f)
                quadraticTo(cx + shoulderHalfW * 0.85f, shoulderTopY - unit * 0.01f, cx + shoulderHalfW, shoulderTopY + unit * 0.06f)
                lineTo(cx + waistHalfW, blazerBottomY)
                close()
            }
            drawPath(blazerPath, color = BlazerMain)

            // Non-pointing resting arm (on side away from Smartboard)
            val restDir = -boardDir
            val restShoulder = Offset(cx + restDir * shoulderHalfW * 0.86f, shoulderTopY + unit * 0.08f)
            val restElbow = Offset(cx + restDir * (shoulderHalfW * 1.02f), h * 0.455f + breathOffset)
            val restHand = Offset(cx + restDir * (waistHalfW * 0.92f), h * 0.575f + breathOffset)
            drawLine(
                color = BlazerShadow,
                start = restShoulder,
                end = restElbow,
                strokeWidth = unit * 0.115f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = BlazerShadow,
                start = restElbow,
                end = restHand,
                strokeWidth = unit * 0.10f,
                cap = StrokeCap.Round
            )
            drawCircle(color = SkinBase, radius = unit * 0.048f, center = restHand)

            // Shirt V-neck & tie
            val shirtPath = Path().apply {
                moveTo(cx - unit * 0.095f, shoulderTopY - unit * 0.02f)
                lineTo(cx, shoulderTopY + unit * 0.21f)
                lineTo(cx + unit * 0.095f, shoulderTopY - unit * 0.02f)
                close()
            }
            drawPath(shirtPath, color = ShirtWhite)

            val tiePath = Path().apply {
                moveTo(cx - unit * 0.022f, shoulderTopY + unit * 0.015f)
                lineTo(cx + unit * 0.022f, shoulderTopY + unit * 0.015f)
                lineTo(cx + unit * 0.028f, shoulderTopY + unit * 0.19f)
                lineTo(cx, shoulderTopY + unit * 0.23f)
                lineTo(cx - unit * 0.028f, shoulderTopY + unit * 0.19f)
                close()
            }
            drawPath(tiePath, color = TieAccent)

            // Blazer lapels & buttons
            val leftLapel = Path().apply {
                moveTo(cx - unit * 0.11f, shoulderTopY - unit * 0.02f)
                lineTo(cx - unit * 0.012f, shoulderTopY + unit * 0.19f)
                lineTo(cx - unit * 0.145f, shoulderTopY + unit * 0.14f)
                close()
            }
            val rightLapel = Path().apply {
                moveTo(cx + unit * 0.11f, shoulderTopY - unit * 0.02f)
                lineTo(cx + unit * 0.012f, shoulderTopY + unit * 0.19f)
                lineTo(cx + unit * 0.145f, shoulderTopY + unit * 0.14f)
                close()
            }
            drawPath(leftLapel, color = BlazerLapel)
            drawPath(rightLapel, color = BlazerLapel)
            drawCircle(
                color = ChalkGlowGold,
                radius = unit * 0.014f,
                center = Offset(cx + unit * 0.095f, shoulderTopY + unit * 0.095f)
            )
            // Blazer center seam + 2 buttons
            drawLine(
                color = BlazerShadow,
                start = Offset(cx, shoulderTopY + unit * 0.22f),
                end = Offset(cx, blazerBottomY),
                strokeWidth = unit * 0.012f
            )
            drawCircle(color = BlazerShadow, radius = unit * 0.014f, center = Offset(cx + unit * 0.026f, shoulderTopY + unit * 0.27f))
            drawCircle(color = BlazerShadow, radius = unit * 0.014f, center = Offset(cx + unit * 0.026f, shoulderTopY + unit * 0.36f))

            // Neck
            drawRoundRect(
                color = SkinBase,
                topLeft = Offset(cx - unit * 0.062f, h * 0.235f + breathOffset),
                size = Size(unit * 0.124f, unit * 0.13f),
                cornerRadius = CornerRadius(unit * 0.045f, unit * 0.045f)
            )
            drawOval(
                color = SkinShadow.copy(alpha = 0.45f),
                topLeft = Offset(cx - unit * 0.066f, h * 0.245f + breathOffset),
                size = Size(unit * 0.132f, unit * 0.06f)
            )

            headCenter = Offset(cx, h * 0.168f + breathOffset + speakBob + nodOffset)
            headRx = unit * 0.185f
            headRy = unit * 0.215f
        } else {
            val shoulderTopY = h * 0.67f + breathOffset
            val blazerPath = Path().apply {
                moveTo(cx - unit * 0.42f, h + unit * 0.05f)
                quadraticTo(cx - unit * 0.38f, shoulderTopY, cx - unit * 0.14f, shoulderTopY - unit * 0.03f)
                lineTo(cx + unit * 0.14f, shoulderTopY - unit * 0.03f)
                quadraticTo(cx + unit * 0.38f, shoulderTopY, cx + unit * 0.42f, h + unit * 0.05f)
                close()
            }
            drawPath(blazerPath, color = BlazerMain)

            val shirtPath = Path().apply {
                moveTo(cx - unit * 0.105f, shoulderTopY - unit * 0.025f)
                lineTo(cx, shoulderTopY + unit * 0.19f)
                lineTo(cx + unit * 0.105f, shoulderTopY - unit * 0.025f)
                close()
            }
            drawPath(shirtPath, color = ShirtWhite)

            val tiePath = Path().apply {
                moveTo(cx - unit * 0.024f, shoulderTopY + unit * 0.015f)
                lineTo(cx + unit * 0.024f, shoulderTopY + unit * 0.015f)
                lineTo(cx + unit * 0.032f, shoulderTopY + unit * 0.19f)
                lineTo(cx, shoulderTopY + unit * 0.23f)
                lineTo(cx - unit * 0.032f, shoulderTopY + unit * 0.19f)
                close()
            }
            drawPath(tiePath, color = TieAccent)

            val leftLapel = Path().apply {
                moveTo(cx - unit * 0.12f, shoulderTopY - unit * 0.025f)
                lineTo(cx - unit * 0.015f, shoulderTopY + unit * 0.18f)
                lineTo(cx - unit * 0.155f, shoulderTopY + unit * 0.14f)
                close()
            }
            val rightLapel = Path().apply {
                moveTo(cx + unit * 0.12f, shoulderTopY - unit * 0.025f)
                lineTo(cx + unit * 0.015f, shoulderTopY + unit * 0.18f)
                lineTo(cx + unit * 0.155f, shoulderTopY + unit * 0.14f)
                close()
            }
            drawPath(leftLapel, color = BlazerLapel)
            drawPath(rightLapel, color = BlazerLapel)

            drawCircle(
                color = ChalkGlowGold,
                radius = unit * 0.014f,
                center = Offset(cx + unit * 0.105f, shoulderTopY + unit * 0.095f)
            )

            drawRoundRect(
                color = SkinBase,
                topLeft = Offset(cx - unit * 0.068f, h * 0.54f + breathOffset),
                size = Size(unit * 0.136f, unit * 0.15f),
                cornerRadius = CornerRadius(unit * 0.05f, unit * 0.05f)
            )
            drawOval(
                color = SkinShadow.copy(alpha = 0.45f),
                topLeft = Offset(cx - unit * 0.072f, h * 0.56f + breathOffset),
                size = Size(unit * 0.144f, unit * 0.075f)
            )

            headCenter = Offset(cx, h * 0.415f + breathOffset + speakBob + nodOffset)
            headRx = unit * 0.195f
            headRy = unit * 0.228f
        }

        withTransform({
            rotate(degrees = headTilt + sin(breathPhase) * 1.1f, pivot = headCenter)
        }) {
            // Back hair volume
            drawOval(
                color = HairDark,
                topLeft = Offset(headCenter.x - headRx * 1.12f, headCenter.y - headRy * 1.14f),
                size = Size(headRx * 2.24f, headRy * 1.68f)
            )

            // Ears
            drawOval(
                color = SkinShadow,
                topLeft = Offset(headCenter.x - headRx * 1.11f, headCenter.y - headRy * 0.08f),
                size = Size(headRx * 0.28f, headRy * 0.42f)
            )
            drawOval(
                color = SkinShadow,
                topLeft = Offset(headCenter.x + headRx * 0.83f, headCenter.y - headRy * 0.08f),
                size = Size(headRx * 0.28f, headRy * 0.42f)
            )

            // Sculpted Face Oval with subtle 2.5D key-light shading
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(SkinHighlight, SkinBase, SkinShadow),
                    center = Offset(headCenter.x - headRx * 0.28f, headCenter.y - headRy * 0.22f),
                    radius = headRy * 1.45f
                ),
                topLeft = Offset(headCenter.x - headRx, headCenter.y - headRy),
                size = Size(headRx * 2f, headRy * 2f)
            )

            // Soft warm cheek blush
            val blushAlpha = if (expression == TutorExpression.ENCOURAGING || tapBounce > 0.1f) 0.28f else 0.14f
            drawOval(
                color = CheekWarm.copy(alpha = blushAlpha),
                topLeft = Offset(headCenter.x - headRx * 0.72f, headCenter.y + headRy * 0.12f),
                size = Size(headRx * 0.42f, headRy * 0.22f)
            )
            drawOval(
                color = CheekWarm.copy(alpha = blushAlpha),
                topLeft = Offset(headCenter.x + headRx * 0.30f, headCenter.y + headRy * 0.12f),
                size = Size(headRx * 0.42f, headRy * 0.22f)
            )

            // Styled Front Hair Swoop
            val hairFront = Path().apply {
                moveTo(headCenter.x - headRx * 1.02f, headCenter.y - headRy * 0.18f)
                cubicTo(
                    headCenter.x - headRx * 0.95f, headCenter.y - headRy * 1.08f,
                    headCenter.x + headRx * 0.40f, headCenter.y - headRy * 1.24f,
                    headCenter.x + headRx * 1.03f, headCenter.y - headRy * 0.28f
                )
                quadraticTo(
                    headCenter.x + headRx * 0.55f, headCenter.y - headRy * 0.72f,
                    headCenter.x - headRx * 0.08f, headCenter.y - headRy * 0.62f
                )
                quadraticTo(
                    headCenter.x - headRx * 0.68f, headCenter.y - headRy * 0.56f,
                    headCenter.x - headRx * 1.02f, headCenter.y - headRy * 0.18f
                )
                close()
            }
            drawPath(hairFront, color = HairDark)

            // Hair sheen highlight arc
            drawArc(
                color = HairHighlight.copy(alpha = 0.65f),
                startAngle = 215f,
                sweepAngle = 72f,
                useCenter = false,
                topLeft = Offset(headCenter.x - headRx * 0.72f, headCenter.y - headRy * 0.98f),
                size = Size(headRx * 1.44f, headRy * 0.68f),
                style = Stroke(width = unit * 0.018f, cap = StrokeCap.Round)
            )

            // Eyes (sclera + directional iris + specular glint + organic blink)
            val eyeY = headCenter.y - headRy * 0.04f
            val eyeSpacing = headRx * 0.42f
            val eyeR = headRx * 0.155f
            drawProfessorEye(
                center = Offset(headCenter.x - eyeSpacing, eyeY),
                radius = eyeR,
                gazeX = gazeX,
                gazeY = gazeY,
                blink = blinkAmount
            )
            drawProfessorEye(
                center = Offset(headCenter.x + eyeSpacing, eyeY),
                radius = eyeR,
                gazeX = gazeX,
                gazeY = gazeY,
                blink = blinkAmount
            )

            // Expressive Eyebrows (asymmetric lift on QUESTIONING for natural curiosity)
            val browY = eyeY - eyeR * (1.85f + browLift)
            val leftBrowTilt = if (expression == TutorExpression.QUESTIONING) -eyeR * 0.42f
            else if (isThinking) eyeR * 0.26f else 0f
            val rightBrowTilt = if (expression == TutorExpression.QUESTIONING) eyeR * 0.52f
            else if (isThinking) -eyeR * 0.18f else 0f

            val leftBrow = Path().apply {
                moveTo(headCenter.x - eyeSpacing - eyeR * 1.15f, browY + eyeR * 0.15f)
                quadraticTo(
                    headCenter.x - eyeSpacing, browY - eyeR * 0.35f + leftBrowTilt,
                    headCenter.x - eyeSpacing + eyeR * 1.05f, browY + leftBrowTilt * 0.4f
                )
            }
            val rightBrow = Path().apply {
                moveTo(headCenter.x + eyeSpacing - eyeR * 1.05f, browY + rightBrowTilt * 0.4f)
                quadraticTo(
                    headCenter.x + eyeSpacing, browY - eyeR * 0.35f - rightBrowTilt,
                    headCenter.x + eyeSpacing + eyeR * 1.15f, browY + eyeR * 0.15f
                )
            }
            drawPath(leftBrow, color = HairDark, style = Stroke(width = unit * 0.017f, cap = StrokeCap.Round))
            drawPath(rightBrow, color = HairDark, style = Stroke(width = unit * 0.017f, cap = StrokeCap.Round))

            // Modern Academic Glasses with subtle glass sheen
            val lensW = eyeR * 2.55f
            val lensH = eyeR * 2.05f
            val frameStroke = Stroke(width = unit * 0.012f, join = StrokeJoin.Round)
            val leftLensTopLeft = Offset(headCenter.x - eyeSpacing - lensW / 2f, eyeY - lensH / 2f)
            val rightLensTopLeft = Offset(headCenter.x + eyeSpacing - lensW / 2f, eyeY - lensH / 2f)

            drawRoundRect(
                color = Color.White.copy(alpha = 0.08f),
                topLeft = leftLensTopLeft,
                size = Size(lensW, lensH),
                cornerRadius = CornerRadius(eyeR * 0.65f, eyeR * 0.65f)
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.08f),
                topLeft = rightLensTopLeft,
                size = Size(lensW, lensH),
                cornerRadius = CornerRadius(eyeR * 0.65f, eyeR * 0.65f)
            )
            drawRoundRect(
                color = GlassesFrame,
                topLeft = leftLensTopLeft,
                size = Size(lensW, lensH),
                cornerRadius = CornerRadius(eyeR * 0.65f, eyeR * 0.65f),
                style = frameStroke
            )
            drawRoundRect(
                color = GlassesFrame,
                topLeft = rightLensTopLeft,
                size = Size(lensW, lensH),
                cornerRadius = CornerRadius(eyeR * 0.65f, eyeR * 0.65f),
                style = frameStroke
            )
            // Nose bridge of glasses
            drawLine(
                color = GlassesFrame,
                start = Offset(headCenter.x - eyeSpacing + lensW / 2f, eyeY - eyeR * 0.12f),
                end = Offset(headCenter.x + eyeSpacing - lensW / 2f, eyeY - eyeR * 0.12f),
                strokeWidth = unit * 0.012f
            )

            // Soft Nose Contour
            val nosePath = Path().apply {
                moveTo(headCenter.x, eyeY + eyeR * 0.45f)
                quadraticTo(
                    headCenter.x + headRx * 0.08f, headCenter.y + headRy * 0.22f,
                    headCenter.x - headRx * 0.04f, headCenter.y + headRy * 0.28f
                )
            }
            drawPath(
                nosePath,
                color = SkinShadow.copy(alpha = 0.85f),
                style = Stroke(width = unit * 0.011f, cap = StrokeCap.Round)
            )

            // Lip-Synced Mouth (driven by MouthViseme + audioAmplitude + TutorExpression)
            drawProfessorMouth(
                center = Offset(headCenter.x, headCenter.y + headRy * 0.52f),
                baseWidth = headRx * 0.48f * mouthWidthFactor,
                maxHeight = headRy * 0.28f,
                openAmount = mouthOpen,
                expression = expression,
                unit = unit
            )
        }

        // 4. Expressive Gestures: Board-side Gesturing Arm & Chalk Pointer aimed toward the Smartboard
        if (standingFullBody) {
            val wave = if (isSpeaking) sin(gesturePhase) * unit * 0.024f else sin(breathPhase) * unit * 0.008f
            val armShoulder = Offset(cx + boardDir * unit * 0.30f, h * 0.33f + breathOffset)
            val armElbow = Offset(
                x = cx + boardDir * unit * (0.37f + 0.05f * pointingBlend),
                y = h * (0.46f - 0.04f * pointingBlend) + wave * 0.5f
            )
            val handCenter = Offset(
                x = cx + boardDir * unit * (0.36f + 0.14f * pointingBlend),
                y = h * (0.50f - 0.15f * pointingBlend) + wave
            )
            drawLine(
                color = BlazerShadow,
                start = armShoulder,
                end = armElbow,
                strokeWidth = unit * 0.115f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = BlazerMain,
                start = armElbow,
                end = handCenter,
                strokeWidth = unit * 0.10f,
                cap = StrokeCap.Round
            )
            // Academic wooden/gold pointer extending toward the Smartboard edge
            val tip = Offset(
                x = (handCenter.x + boardDir * unit * (0.20f + 0.08f * pointingBlend)).coerceIn(w * 0.03f, w * 0.97f),
                y = handCenter.y - unit * (0.14f + 0.06f * pointingBlend)
            )
            drawLine(
                color = ChalkGlowGold,
                start = handCenter,
                end = tip,
                strokeWidth = unit * 0.022f,
                cap = StrokeCap.Round
            )
            if (isSpeaking || expression == TutorExpression.POINTING_BOARD) {
                drawCircle(
                    color = ChalkGlowGold.copy(alpha = 0.36f * pointingBlend),
                    radius = unit * 0.046f,
                    center = tip
                )
                drawCircle(
                    color = Color.White,
                    radius = unit * 0.016f,
                    center = tip
                )
            }
            drawCircle(color = SkinBase, radius = unit * 0.048f, center = handCenter)
        } else if (pointingBlend > 0.04f) {
            val wave = sin(gesturePhase) * unit * 0.018f
            val handCenter = Offset(
                x = cx + boardDir * unit * (0.28f + 0.04f * pointingBlend),
                y = h * (0.76f - 0.18f * pointingBlend) + wave
            )
            drawLine(
                color = BlazerShadow,
                start = Offset(cx + boardDir * unit * 0.24f, h * 0.96f),
                end = handCenter,
                strokeWidth = unit * 0.085f,
                cap = StrokeCap.Round
            )
            val tip = Offset(handCenter.x + boardDir * unit * 0.12f, handCenter.y - unit * 0.12f)
            drawLine(
                color = ChalkGlowGold,
                start = Offset(handCenter.x - boardDir * unit * 0.02f, handCenter.y + unit * 0.02f),
                end = tip,
                strokeWidth = unit * 0.020f,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = ChalkGlowGold.copy(alpha = 0.35f * pointingBlend),
                radius = unit * 0.042f,
                center = tip
            )
            drawCircle(
                color = Color.White,
                radius = unit * 0.015f,
                center = tip
            )
            drawCircle(
                color = SkinBase,
                radius = unit * 0.048f,
                center = handCenter
            )
        }

        if (isThinking || expression == TutorExpression.THINKING) {
            val bob1 = sin(gesturePhase) * unit * 0.014f
            val bob2 = sin(gesturePhase + 1.1f) * unit * 0.014f
            drawCircle(
                color = auraColor.copy(alpha = 0.55f),
                radius = unit * 0.016f,
                center = Offset(cx + unit * 0.27f, h * 0.25f + bob1)
            )
            drawCircle(
                color = auraColor.copy(alpha = 0.72f),
                radius = unit * 0.025f,
                center = Offset(cx + unit * 0.33f, h * 0.18f + bob2)
            )
        }
    }
}

private fun DrawScope.drawProfessorEye(
    center: Offset,
    radius: Float,
    gazeX: Float,
    gazeY: Float,
    blink: Float
) {
    val openFactor = (1f - blink).coerceIn(0.06f, 1f)
    if (openFactor <= 0.14f) {
        // Closed eyelid curve during blink
        drawLine(
            color = HairDark,
            start = Offset(center.x - radius, center.y),
            end = Offset(center.x + radius, center.y),
            strokeWidth = radius * 0.24f,
            cap = StrokeCap.Round
        )
        return
    }
    // Sclera
    drawOval(
        color = Color(0xFFFDFEFE),
        topLeft = Offset(center.x - radius, center.y - radius * openFactor),
        size = Size(radius * 2f, radius * 2f * openFactor)
    )
    // Directional Iris + Pupil
    val irisCenter = Offset(
        x = center.x + gazeX * radius * 0.42f,
        y = center.y + gazeY * radius * 0.34f * openFactor
    )
    drawCircle(
        color = Color(0xFF2C4A52),
        radius = radius * 0.56f * openFactor.coerceAtLeast(0.5f),
        center = irisCenter
    )
    drawCircle(
        color = Color(0xFF10181D),
        radius = radius * 0.30f * openFactor.coerceAtLeast(0.5f),
        center = irisCenter
    )
    // Specular catch-light for warmth and life
    drawCircle(
        color = Color.White,
        radius = radius * 0.15f,
        center = Offset(irisCenter.x - radius * 0.18f, irisCenter.y - radius * 0.16f)
    )
}

private fun DrawScope.drawProfessorMouth(
    center: Offset,
    baseWidth: Float,
    maxHeight: Float,
    openAmount: Float,
    expression: TutorExpression,
    unit: Float
) {
    val smileCurve = when (expression) {
        TutorExpression.ENCOURAGING -> maxHeight * 0.55f
        TutorExpression.EXPLAINING, TutorExpression.POINTING_BOARD, TutorExpression.ANSWERING -> maxHeight * 0.30f
        TutorExpression.LISTENING, TutorExpression.IDLE -> maxHeight * 0.20f
        TutorExpression.THINKING -> -maxHeight * 0.08f
        TutorExpression.QUESTIONING -> maxHeight * 0.10f
    }

    if (openAmount < 0.08f) {
        // Expressive closed mouth curve
        val closed = Path().apply {
            moveTo(center.x - baseWidth * 0.5f, center.y)
            quadraticTo(
                center.x, center.y + smileCurve,
                center.x + baseWidth * 0.5f, center.y
            )
        }
        drawPath(
            path = closed,
            color = LipColor,
            style = Stroke(width = unit * 0.015f, cap = StrokeCap.Round)
        )
    } else {
        // Articulated open mouth with inner cavity, upper teeth line, and warm tongue accent
        val openH = (maxHeight * openAmount).coerceAtLeast(unit * 0.018f)
        val halfW = baseWidth * 0.52f
        val mouthPath = Path().apply {
            moveTo(center.x - halfW, center.y)
            quadraticTo(
                center.x, center.y - openH * 0.25f,
                center.x + halfW, center.y
            )
            quadraticTo(
                center.x, center.y + openH * 1.15f + smileCurve * 0.35f,
                center.x - halfW, center.y
            )
            close()
        }
        drawPath(mouthPath, color = MouthInterior)

        // Subtle upper teeth highlight when wide/open
        if (openAmount > 0.22f) {
            drawRoundRect(
                color = Color(0xFFF7F8FA),
                topLeft = Offset(center.x - halfW * 0.58f, center.y - openH * 0.06f),
                size = Size(halfW * 1.16f, openH * 0.26f),
                cornerRadius = CornerRadius(unit * 0.01f, unit * 0.01f)
            )
        }
        // Subtle lower tongue curve when open wide
        if (openAmount > 0.42f) {
            drawOval(
                color = TongueWarm.copy(alpha = 0.85f),
                topLeft = Offset(center.x - halfW * 0.42f, center.y + openH * 0.34f),
                size = Size(halfW * 0.84f, openH * 0.44f)
            )
        }
        // Crisp lip border
        drawPath(
            path = mouthPath,
            color = LipColor,
            style = Stroke(width = unit * 0.011f, join = StrokeJoin.Round)
        )
    }
}
