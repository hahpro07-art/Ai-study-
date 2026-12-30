package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Rotate90DegreesCcw
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.Explanation3DScene
import com.example.data.ai.FidelityLevel
import com.example.data.ai.Layer3D
import com.example.data.ai.ModalityRecommendation
import com.example.data.ai.Node3D
import com.example.ui.theme.ScholarRadius
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.roundToInt

/**
 * Interactive 3D Educational Controller managing:
 * - Camera orbit (`targetYaw`, `targetPitch`), multi-touch pinch zoom (`zoom`), and pan (`panOffset`)
 * - Direct 3D component selection (`selectedNodeId`) and camera auto-focus on tapped 3D parts
 * - Layer visibility (`OUTER_SHELL`, `INTERNAL`, `PATHWAY_FIELD`) and individual part isolation
 * - Cross-section cutaway slicing (`crossSectionRatio` 0..1)
 * - Guided step-by-step pedagogical walkthrough synchronization
 */
@Stable
class ThreeDInteractionController(
    private val scene: Explanation3DScene
) {
    var targetYaw by mutableFloatStateOf(scene.guidedSteps.firstOrNull()?.cameraYaw ?: -28f)
    var targetPitch by mutableFloatStateOf(scene.guidedSteps.firstOrNull()?.cameraPitch ?: 22f)
    var zoom by mutableFloatStateOf(1.0f)
    var panOffset by mutableStateOf(Offset.Zero)
    var isPanMode by mutableStateOf(false)
    var crossSectionRatio by mutableFloatStateOf(scene.guidedSteps.firstOrNull()?.crossSectionTarget ?: 0f)
    var explodeRatio by mutableFloatStateOf(0f)
    var xrayMode by mutableStateOf(false)
    var autoOrbit by mutableStateOf(false)
    var useWebGlEngine by mutableStateOf(true)
    var cameraCommandVersion by mutableIntStateOf(0)
    var resetCommandVersion by mutableIntStateOf(0)
    var animateMotion by mutableStateOf(true)
    var showLabels by mutableStateOf(true)
    var visibleLayers by mutableStateOf(Layer3D.entries.toSet())
    var hiddenNodeIds by mutableStateOf(emptySet<String>())
    var showPartsDrawer by mutableStateOf(false)
    var activeStepIdx by mutableIntStateOf(0)
    var selectedNodeId by mutableStateOf(
        scene.guidedSteps.firstOrNull()?.focusNodeId?.takeIf { id -> scene.nodes.any { it.id == id } }
            ?: scene.nodes.firstOrNull()?.id.orEmpty()
    )

    fun onTransformGesture(pan: Offset, zoomChange: Float) {
        if (zoomChange != 1f && kotlin.math.abs(zoomChange - 1f) > 0.004f) {
            zoom = (zoom * zoomChange).coerceIn(0.55f, 2.35f)
        }
        if (pan != Offset.Zero) {
            if (isPanMode) {
                panOffset = Offset(
                    x = (panOffset.x + pan.x).coerceIn(-200f, 200f),
                    y = (panOffset.y + pan.y).coerceIn(-160f, 160f)
                )
            } else {
                targetYaw = (targetYaw + pan.x * 0.48f) % 360f
                targetPitch = (targetPitch - pan.y * 0.36f).coerceIn(-68f, 68f)
            }
        }
    }

    fun selectNode(nodeId: String, focusCamera: Boolean = false) {
        val node = scene.nodes.firstOrNull { it.id == nodeId } ?: return
        selectedNodeId = node.id
        if (focusCamera) {
            focusCameraOnNode(node)
        }
    }

    fun focusCameraOnNode(node: Node3D) {
        // Compute natural viewing yaw/pitch that brings the selected 3D node toward the front
        if (kotlin.math.abs(node.x) > 0.05f || kotlin.math.abs(node.z) > 0.05f) {
            val angleDeg = (-atan2(node.x.toDouble(), node.z.toDouble().coerceAtLeast(0.15)) * 180.0 / PI).toFloat()
            targetYaw = angleDeg.coerceIn(-160f, 160f)
        }
        targetPitch = (node.y * 32f + 18f).coerceIn(-48f, 52f)
        if (node.layer == Layer3D.INTERNAL && scene.nodes.any { it.layer == Layer3D.OUTER_SHELL }) {
            crossSectionRatio = crossSectionRatio.coerceAtLeast(0.45f)
        }
        zoom = zoom.coerceAtLeast(1.15f)
        cameraCommandVersion++
    }

    fun toggleLayer(layer: Layer3D) {
        visibleLayers = if (layer in visibleLayers) visibleLayers - layer else visibleLayers + layer
    }

    fun togglePartVisibility(nodeId: String) {
        hiddenNodeIds = if (nodeId in hiddenNodeIds) hiddenNodeIds - nodeId else hiddenNodeIds + nodeId
    }

    fun applyGuidedStep(stepIdx: Int) {
        val clamped = stepIdx.coerceIn(0, (scene.guidedSteps.size - 1).coerceAtLeast(0))
        activeStepIdx = clamped
        scene.guidedSteps.getOrNull(clamped)?.let { step ->
            targetYaw = step.cameraYaw
            targetPitch = step.cameraPitch
            crossSectionRatio = step.crossSectionTarget
            if (step.focusNodeId.isNotBlank() && scene.nodes.any { it.id == step.focusNodeId }) {
                selectedNodeId = step.focusNodeId
            }
            cameraCommandVersion++
        }
    }

    fun adjustZoom(delta: Float) {
        zoom = (zoom + delta).coerceIn(0.55f, 2.35f)
        cameraCommandVersion++
    }

    fun resetView() {
        targetYaw = -28f
        targetPitch = 22f
        zoom = 1.0f
        panOffset = Offset.Zero
        crossSectionRatio = 0f
        explodeRatio = 0f
        xrayMode = false
        autoOrbit = false
        hiddenNodeIds = emptySet()
        visibleLayers = Layer3D.entries.toSet()
        resetCommandVersion++
    }
}

/**
 * Adaptive 3D Learning Engine Studio (Section 12).
 *
 * - Evaluates & honors the AI pedagogical modality decision (shows crisp 2D diagram when 2D beats 3D).
 * - Displays an honest Scientific Fidelity Badge (Structural Model vs Schematic Approximation).
 * - Renders 21 domain-authentic 3D shapes across Biology, Anatomy, Chemistry, Physics, & Geometry.
 * - Full interactive camera: Drag-to-Rotate, Pan/Move mode, Zoom +/-, Reset, Play/Pause mechanism motion.
 * - Cross-Section Cutaway Slider (0%..100%) + Layer Visibility Chips + Individual Part Hide/Show toggles.
 * - Bilingual RTL/LTR academic narration & component inspector powered by BilingualEducationalText.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Explanation3DSceneCard(
    scene: Explanation3DScene,
    strings: StudyStrings,
    onJumpToCitation: (String, Int) -> Unit,
    language: AppLanguage = AppLanguage.AR,
    onAskTutorAboutPart: ((prompt: String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val context = LocalContext.current

    // Pedagogical modality: default to 2D if AI recommended DIAGRAM_2D and provided strokes
    var prefer2DView by remember(scene) {
        mutableStateOf(
            scene.recommendedModality == ModalityRecommendation.DIAGRAM_2D &&
                scene.fallback2DStrokes.isNotEmpty()
        )
    }

    val controller = remember(scene) { ThreeDInteractionController(scene) }

    // Offline Android TTS for 3D guided step voice narration
    var ttsEngine by remember { mutableStateOf<TextToSpeech?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    var isNarratingStep by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        var localTts: TextToSpeech? = null
        localTts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
            }
        }
        localTts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { isNarratingStep = false }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { isNarratingStep = false }
        })
        ttsEngine = localTts
        onDispose {
            isNarratingStep = false
            runCatching { localTts.stop() }
            runCatching { localTts.shutdown() }
            ttsEngine = null
        }
    }

    fun stopStepNarration() {
        runCatching { ttsEngine?.stop() }
        isNarratingStep = false
    }

    fun toggleStepNarration(text: String) {
        val tts = ttsEngine ?: return
        if (isNarratingStep) {
            stopStepNarration()
            return
        }
        if (!ttsReady || text.isBlank()) return
        runCatching {
            tts.language = if (isAr) Locale.forLanguageTag("ar") else Locale.US
            isNarratingStep = true
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "step3d_${controller.activeStepIdx}")
        }.onFailure { isNarratingStep = false }
    }

    val smoothYaw by animateFloatAsState(targetValue = controller.targetYaw, animationSpec = tween(420), label = "yaw3d")
    val smoothPitch by animateFloatAsState(targetValue = controller.targetPitch, animationSpec = tween(420), label = "pitch3d")
    val smoothCutaway by animateFloatAsState(targetValue = controller.crossSectionRatio, animationSpec = tween(360), label = "cutaway3d")

    val animPhase = if (!prefer2DView && !controller.useWebGlEngine && controller.animateMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "adaptive3dMotion")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
            label = "animPhase3d"
        ).value
    } else {
        0f
    }

    val activeStep = scene.guidedSteps.getOrNull(controller.activeStepIdx)
    val selectedNode = scene.nodes.firstOrNull { it.id == controller.selectedNodeId } ?: scene.nodes.firstOrNull()
    val hasOuterShell = remember(scene) { scene.nodes.any { it.layer == Layer3D.OUTER_SHELL } }

    // Sync initial step on new scene & stop narration when switching steps
    LaunchedEffect(scene) {
        stopStepNarration()
        if (scene.guidedSteps.isNotEmpty()) {
            controller.applyGuidedStep(0)
        }
    }
    LaunchedEffect(controller.activeStepIdx) {
        stopStepNarration()
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Header: Scientific Domain + Title + Honest Fidelity Badge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ViewInAr,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(9.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (isAr) scene.domain.arLabel else scene.domain.enLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    BilingualInlineText(
                        rawText = scene.sceneTitle.ifBlank { strings.modeExplain3D },
                        language = language,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Honest Scientific Fidelity & Modality Badges
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val isStructural = scene.fidelityLevel == FidelityLevel.SCIENTIFIC_STRUCTURAL
                Surface(
                    color = if (isStructural) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (isStructural) Icons.Rounded.Verified else Icons.Rounded.Info,
                            contentDescription = null,
                            tint = if (isStructural) MaterialTheme.colorScheme.onSecondaryContainer
                            else MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isAr) scene.fidelityLevel.arBadge else scene.fidelityLevel.enBadge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isStructural) MaterialTheme.colorScheme.onSecondaryContainer
                            else MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }

                if (scene.fallback2DStrokes.isNotEmpty()) {
                    FilterChip(
                        selected = !prefer2DView,
                        onClick = { prefer2DView = !prefer2DView },
                        leadingIcon = {
                            Icon(
                                imageVector = if (prefer2DView) Icons.Rounded.ViewInAr else Icons.Rounded.Science,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        label = {
                            Text(
                                text = if (prefer2DView) {
                                    if (isAr) "معاينة ثلاثية الأبعاد (اختياري)" else "${com.example.core.uiLabel("View 3D Model (Optional")})"
                                } else {
                                    if (isAr) "التبديل للرسم التوضيحي 2D" else com.example.core.uiLabel("Switch to 2D Diagram")
                                },
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        modifier = Modifier.testTag("toggle_2d_3d_modality_button")
                    )
                }

                if (!prefer2DView) {
                    FilterChip(
                        selected = controller.useWebGlEngine,
                        onClick = { controller.useWebGlEngine = !controller.useWebGlEngine },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Memory,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        label = {
                            Text(
                                text = if (controller.useWebGlEngine) {
                                    if (isAr) "محرك WebGL 3D" else com.example.core.uiLabel("WebGL 3D Engine")
                                } else {
                                    if (isAr) "رسم متجهي (Canvas)" else com.example.core.uiLabel("Vector Canvas")
                                },
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        modifier = Modifier.testTag("toggle_webgl_canvas_engine_chip")
                    )
                }
            }

            // Educational Objective & Modality Rationale Banner
            if (scene.educationalObjective.isNotBlank() || scene.modalityRationale.isNotBlank() || scene.fidelityDisclaimer.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(11.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (scene.educationalObjective.isNotBlank()) {
                            BilingualInlineText(
                                rawText = (if (isAr) "**الهدف التعليمي:** " else "**${com.example.core.uiLabel("Learning Objective")}:** ") + scene.educationalObjective,
                                language = language,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (scene.modalityRationale.isNotBlank() && scene.recommendedModality != ModalityRecommendation.MODEL_3D) {
                            BilingualInlineText(
                                rawText = (if (isAr) "**لماذا هذا العرض الأنسب؟** " else "**${com.example.core.uiLabel("Why this view fits best")}:** ") + scene.modalityRationale,
                                language = language,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (scene.fidelityDisclaimer.isNotBlank()) {
                            BilingualInlineText(
                                rawText = scene.fidelityDisclaimer,
                                language = language,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (scene.overview.isNotBlank()) {
                BilingualEducationalText(
                    rawText = scene.overview,
                    language = language,
                    bodyStyle = MaterialTheme.typography.bodyMedium
                )
            }

            // 2. Interactive Viewport: Either 2D Pedagogical Diagram OR Adaptive Volumetric 3D Stage
            if (prefer2DView && scene.fallback2DStrokes.isNotEmpty()) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(290.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            Brush.linearGradient(listOf(Color(0xFF0B1730), Color(0xFF15345B)))
                        )
                        .testTag("adaptive_2d_diagram_stage")
                ) {
                    val density = LocalDensity.current
                    val wPx = with(density) { maxWidth.toPx() }
                    val hPx = with(density) { maxHeight.toPx() }
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawFallback2DSvgStrokes(scene.fallback2DStrokes)
                    }
                    scene.fallback2DStrokes.filter { it.label.isNotBlank() }.forEach { st ->
                        Surface(
                            color = Color(0xCC0F172A),
                            shape = RoundedCornerShape(com.example.ui.theme.ScholarRadius.xs),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                            modifier = Modifier.offset {
                                IntOffset(
                                    x = (st.labelX * wPx - 48f).roundToInt().coerceIn(6, (wPx - 120f).roundToInt().coerceAtLeast(8)),
                                    y = (st.labelY * hPx - 14f).roundToInt().coerceIn(6, (hPx - 36f).roundToInt().coerceAtLeast(8))
                                )
                            }
                        ) {
                            Text(
                                text = st.label,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            } else {
                // Volumetric 3D Viewport with Rotate, Pinch-Zoom, Pan, Direct 3D Tap Selection, Cutaway & Motion
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .clip(RoundedCornerShape(com.example.ui.theme.ScholarRadius.lg))
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color(0xFF15345B), Color(0xFF0B1730), Color(0xFF060E1F))
                            )
                        )
                        .testTag("scene_3d_canvas")
                ) {
                    val density = LocalDensity.current
                    val widthPx = with(density) { maxWidth.toPx() }
                    val heightPx = with(density) { maxHeight.toPx() }

                    if (controller.useWebGlEngine) {
                        WebGL3DViewport(
                            scene = scene,
                            controller = controller,
                            onWebGlUnavailable = { controller.useWebGlEngine = false },
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("webgl_3d_viewport")
                        )
                    } else {
                        val cx = widthPx / 2f
                        val cy = heightPx / 2f
                        val baseScale = minOf(widthPx, heightPx) * 0.34f * controller.zoom
                        val yawRad = smoothYaw * PI / 180.0
                        val pitchRad = smoothPitch * PI / 180.0

                        val activeNodes = remember(scene.nodes, controller.visibleLayers, controller.hiddenNodeIds) {
                            scene.nodes.filter { it.layer in controller.visibleLayers && it.id !in controller.hiddenNodeIds }
                        }

                        val projectedNodes = activeNodes.map { node ->
                            val (mx, my, mz) = resolveNodeMotionOffset(node, animPhase, controller.animateMotion)
                            val explodeFactor = controller.explodeRatio * when (node.layer) {
                                Layer3D.OUTER_SHELL -> 0.55f
                                Layer3D.PATHWAY_FIELD -> 0.35f
                                Layer3D.INTERNAL -> 0.18f
                                Layer3D.ANNOTATION -> 0.45f
                            }
                            val (sx, sy, depth) = projectPoint3D(
                                x = node.x * (1f + explodeFactor) + mx,
                                y = node.y * (1f + explodeFactor) + my,
                                z = node.z * (1f + explodeFactor) + mz,
                                yawRad = yawRad,
                                pitchRad = pitchRad,
                                centerX = cx,
                                centerY = cy,
                                baseScale = baseScale,
                                panOffset = controller.panOffset
                            )
                            val cameraDist = 3.55f
                            val persp = cameraDist / (cameraDist - depth).coerceAtLeast(0.85f)
                            Projected3DNode(
                                node = node,
                                screenX = sx,
                                screenY = sy,
                                depth = depth,
                                screenRadius = (node.radius * baseScale * persp).coerceIn(14f, 108f),
                                perspectiveScale = persp
                            )
                        }.sortedBy { it.depth }

                        val latestProjectedNodes by rememberUpdatedState(projectedNodes)
                        val projectedMap = projectedNodes.associateBy { it.node.id }

                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(controller) {
                                    detectTapGestures(
                                        onTap = { tapOffset ->
                                            val tappedId = findTappedNodeId(tapOffset, latestProjectedNodes)
                                            if (tappedId != null) {
                                                controller.selectNode(tappedId, focusCamera = false)
                                            }
                                        },
                                        onDoubleTap = { tapOffset ->
                                            val tappedId = findTappedNodeId(tapOffset, latestProjectedNodes)
                                            if (tappedId != null) {
                                                controller.selectNode(tappedId, focusCamera = true)
                                            } else {
                                                controller.resetView()
                                            }
                                        }
                                    )
                                }
                                .pointerInput(controller) {
                                    detectTransformGestures { _, pan, zoomChange, _ ->
                                        controller.onTransformGesture(pan, zoomChange)
                                    }
                                }
                        ) {
                            draw3DReferenceGrid(yawRad, pitchRad, cx, cy, baseScale, controller.panOffset)

                            // Ground-plane spatial drop shadows beneath 3D nodes for clear depth perception
                            projectedNodes.forEach { proj ->
                                drawNodeGroundShadow(
                                    proj = proj,
                                    yawRad = yawRad,
                                    pitchRad = pitchRad,
                                    cx = cx,
                                    cy = cy,
                                    baseScale = baseScale,
                                    panOffset = controller.panOffset,
                                    isFocused = proj.node.id == controller.selectedNodeId
                                )
                            }

                            // Draw Connections (chemical bonds, vectors, flows)
                            if (Layer3D.PATHWAY_FIELD in controller.visibleLayers) {
                                scene.connections.forEach { conn ->
                                    val from = projectedMap[conn.fromId] ?: return@forEach
                                    val to = projectedMap[conn.toId] ?: return@forEach
                                    draw3DConnection(
                                        conn = conn,
                                        from = from,
                                        to = to,
                                        animPhase = animPhase,
                                        animateMotion = controller.animateMotion,
                                        isHighlighted = conn.fromId == controller.selectedNodeId || conn.toId == controller.selectedNodeId
                                    )
                                }
                            }

                            // Draw Depth-Sorted Volumetric Domain Shapes
                            projectedNodes.forEach { proj ->
                                val effectiveCutaway = if (controller.xrayMode && proj.node.layer == Layer3D.OUTER_SHELL) {
                                    smoothCutaway.coerceAtLeast(0.55f)
                                } else {
                                    smoothCutaway
                                }
                                drawDomain3DNode(
                                    proj = proj,
                                    isFocused = proj.node.id == controller.selectedNodeId,
                                    crossSectionRatio = effectiveCutaway,
                                    animPhase = animPhase,
                                    animateMotion = controller.animateMotion,
                                    yawRad = yawRad
                                )
                            }
                        }

                        // Interactive Node Labels (clickable, toggleable)
                        if (controller.showLabels) {
                            projectedNodes.forEach { proj ->
                                val isSelected = proj.node.id == controller.selectedNodeId
                                Surface(
                                    color = if (isSelected) Color(0xFFFBBF24) else Color(0xCC0F172A),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) Color.White else Color.White.copy(alpha = 0.25f)
                                    ),
                                    modifier = Modifier
                                        .offset {
                                            IntOffset(
                                                x = (proj.screenX - 50f).roundToInt().coerceIn(4, (widthPx - 122f).roundToInt().coerceAtLeast(6)),
                                                y = (proj.screenY + proj.screenRadius * 0.65f).roundToInt().coerceIn(4, (heightPx - 32f).roundToInt().coerceAtLeast(6))
                                            )
                                        }
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { controller.selectNode(proj.node.id) }
                                        .testTag("node_3d_${proj.node.id}")
                                ) {
                                    Text(
                                        text = proj.node.label,
                                        color = if (isSelected) Color(0xFF0F172A) else Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Top-Left Mode Hint Pill
                    Surface(
                        color = Color(0xAA0F172A),
                        shape = RoundedCornerShape(ScholarRadius.pill),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (controller.isPanMode) Icons.Rounded.OpenWith else Icons.Rounded.ViewInAr,
                                contentDescription = null,
                                tint = Color(0xFF65D5F5),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (controller.isPanMode) {
                                    if (isAr) "وضع التحريك — اسحب لنقل المشهد" else com.example.core.uiLabel("Pan Mode — Drag to move")
                                } else {
                                    if (isAr) "اسحب للتدوير • قرّب بإصبعين • انقر على أي جزء" else com.example.core.uiLabel("Drag to rotate • Pinch to zoom • Tap any part")
                                },
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Top-Right Camera Control Toolbar (Rotate/Pan, Auto-Orbit, Motion, Zoom+, Zoom-, Reset)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                    ) {
                        Small3DIconButton(
                            icon = if (controller.isPanMode) Icons.Rounded.OpenWith else Icons.Rounded.Rotate90DegreesCcw,
                            description = if (isAr) "التبديل بين التدوير والتحريك" else com.example.core.uiLabel("Toggle Rotate / Pan"),
                            active = controller.isPanMode,
                            testTag = "toggle_pan_3d_button",
                            onClick = { controller.isPanMode = !controller.isPanMode }
                        )
                        Small3DIconButton(
                            icon = Icons.Rounded.AutoMode,
                            description = if (isAr) "تدوير تلقائي" else com.example.core.uiLabel("Auto-Orbit"),
                            active = controller.autoOrbit,
                            testTag = "toggle_auto_orbit_3d_button",
                            onClick = { controller.autoOrbit = !controller.autoOrbit }
                        )
                        Small3DIconButton(
                            icon = if (controller.animateMotion) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            description = if (isAr) "تشغيل أو إيقاف الحركة" else com.example.core.uiLabel("Toggle Motion"),
                            active = controller.animateMotion,
                            testTag = "toggle_motion_3d_button",
                            onClick = { controller.animateMotion = !controller.animateMotion }
                        )
                        Small3DIconButton(
                            icon = Icons.Rounded.ZoomIn,
                            description = if (isAr) "تكبير" else com.example.core.uiLabel("Zoom In"),
                            testTag = "zoom_in_3d_button",
                            onClick = { controller.adjustZoom(0.18f) }
                        )
                        Small3DIconButton(
                            icon = Icons.Rounded.ZoomOut,
                            description = if (isAr) "تصغير" else com.example.core.uiLabel("Zoom Out"),
                            testTag = "zoom_out_3d_button",
                            onClick = { controller.adjustZoom(-0.18f) }
                        )
                        Small3DIconButton(
                            icon = Icons.Rounded.Refresh,
                            description = if (isAr) "إعادة ضبط المنظور" else com.example.core.uiLabel("Reset 3D View"),
                            testTag = "reset_3d_view_button",
                            onClick = { controller.resetView() }
                        )
                    }
                }

                // 3. Cross-Section / Cutaway Slider + Layer & Part Visibility Strip
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (hasOuterShell || controller.crossSectionRatio > 0f) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    Icons.Rounded.ContentCut,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (isAr) "مقطع عرضي (كشف الداخل): ${(controller.crossSectionRatio * 100).roundToInt()}%"
                                    else "${com.example.core.uiLabel("Cross-Section Cutaway")}: ${(controller.crossSectionRatio * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            com.example.ui.components.KnowraSlider(
                                value = controller.crossSectionRatio,
                                onValueChange = { controller.crossSectionRatio = it },
                                valueRange = 0f..1f,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("cutaway_3d_slider")
                            )
                        }

                        // Exploded View Slider (فك الطبقات)
                        if (scene.nodes.size > 1) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    Icons.Rounded.OpenInFull,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (isAr) "فك الطبقات (Explode): ${(controller.explodeRatio * 100).roundToInt()}%"
                                    else "${com.example.core.uiLabel("Exploded View")}: ${(controller.explodeRatio * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            com.example.ui.components.KnowraSlider(
                                value = controller.explodeRatio,
                                onValueChange = { controller.explodeRatio = it },
                                valueRange = 0f..1f,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("explode_3d_slider")
                            )
                        }

                        // Layer, X-Ray & Labels Visibility Filter Chips
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Layers,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            FilterChip(
                                selected = controller.xrayMode,
                                onClick = { controller.xrayMode = !controller.xrayMode },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.GraphicEq,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = if (isAr) "أشعة سينية" else com.example.core.uiLabel("X-Ray"),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag("toggle_3d_xray_chip")
                            )
                            listOf(Layer3D.OUTER_SHELL, Layer3D.INTERNAL, Layer3D.PATHWAY_FIELD).forEach { layer ->
                                val isShown = layer in controller.visibleLayers
                                FilterChip(
                                    selected = isShown,
                                    onClick = { controller.toggleLayer(layer) },
                                    label = {
                                        Text(
                                            text = if (isAr) layer.arLabel else layer.enLabel,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    modifier = Modifier.testTag("layer_chip_${layer.name.lowercase()}")
                                )
                            }
                            FilterChip(
                                selected = controller.showLabels,
                                onClick = { controller.showLabels = !controller.showLabels },
                                label = {
                                    Text(
                                        text = if (isAr) "التسميات" else com.example.core.uiLabel("Labels"),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag("toggle_3d_labels_chip")
                            )
                            FilterChip(
                                selected = controller.showPartsDrawer,
                                onClick = { controller.showPartsDrawer = !controller.showPartsDrawer },
                                label = {
                                    Text(
                                        text = if (isAr) "الأجزاء (${scene.nodes.size})" else "${com.example.core.uiLabel("Parts")} (${scene.nodes.size})",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag("toggle_3d_parts_drawer")
                            )
                        }

                        // Individual Part Hide/Show Drawer
                        AnimatedVisibility(visible = controller.showPartsDrawer) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                scene.nodes.forEach { node ->
                                    val isHidden = node.id in controller.hiddenNodeIds
                                    FilterChip(
                                        selected = !isHidden,
                                        onClick = { controller.togglePartVisibility(node.id) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (isHidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = node.label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        },
                                        modifier = Modifier.testTag("part_visibility_${node.id}")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. Guided Step-by-Step Interactive Walkthrough (camera + cutaway + explanation)
            if (scene.guidedSteps.isNotEmpty() && activeStep != null) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isAr) "الخطوة ${controller.activeStepIdx + 1}/${scene.guidedSteps.size}"
                                else "${com.example.core.uiLabel("Step")} ${controller.activeStepIdx + 1}/${scene.guidedSteps.size}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val speakText = buildString {
                                            append(activeStep.stepTitle)
                                            append(". ")
                                            append(activeStep.narration)
                                        }
                                        toggleStepNarration(speakText)
                                    },
                                    enabled = ttsReady || isNarratingStep,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("narrate_3d_step_button")
                                ) {
                                    Icon(
                                        imageVector = if (isNarratingStep) Icons.Rounded.Stop else Icons.Rounded.RecordVoiceOver,
                                        contentDescription = if (isAr) {
                                            if (isNarratingStep) "إيقاف القراءة الصوتية" else "استمع لشرح الخطوة"
                                        } else {
                                            if (isNarratingStep) "Stop step narration" else "Listen to step"
                                        }
                                    )
                                }
                                OutlinedButton(
                                    onClick = { if (controller.activeStepIdx > 0) controller.applyGuidedStep(controller.activeStepIdx - 1) },
                                    enabled = controller.activeStepIdx > 0,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("step_3d_prev")
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = if (isAr) "الخطوة السابقة" else com.example.core.uiLabel("Previous step"))
                                }
                                FilledTonalButton(
                                    onClick = {
                                        if (controller.activeStepIdx < scene.guidedSteps.lastIndex) {
                                            controller.applyGuidedStep(controller.activeStepIdx + 1)
                                        }
                                    },
                                    enabled = controller.activeStepIdx < scene.guidedSteps.lastIndex,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("step_3d_next")
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = if (isAr) "الخطوة التالية" else com.example.core.uiLabel("Next step"))
                                }
                            }
                        }

                        BilingualInlineText(
                            rawText = activeStep.stepTitle,
                            language = language,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        BilingualEducationalText(
                            rawText = activeStep.narration,
                            language = language,
                            bodyStyle = MaterialTheme.typography.bodyMedium
                        )
                        if (activeStep.motionDescription.isNotBlank()) {
                            BilingualInlineText(
                                rawText = (if (isAr) "**دلالة الحركة / المقطع:** " else "**${com.example.core.uiLabel("Visual Change Meaning")}:** ") + activeStep.motionDescription,
                                language = language,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (activeStep.fileName.isNotBlank()) {
                            AssistChip(
                                onClick = { onJumpToCitation(activeStep.fileName, activeStep.pageNumber) },
                                leadingIcon = { Icon(Icons.Rounded.Bookmark, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                label = { Text(strings.jumpToPage(activeStep.fileName, activeStep.pageNumber)) }
                            )
                        }
                    }
                }
            }

            // 5. Selected Component Inspector (with BilingualEducationalText + Internal Detail)
            if (selectedNode != null) {
                HorizontalDivider()
                Text(
                    text = if (isAr) "فاحص الجزء المحدد" else com.example.core.uiLabel("Selected Component Inspector"),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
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
                            BilingualInlineText(
                                rawText = selectedNode.label,
                                language = language,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (isAr) selectedNode.layer.arLabel else selectedNode.layer.enLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        BilingualEducationalText(
                            rawText = selectedNode.explanation,
                            language = language,
                            bodyStyle = MaterialTheme.typography.bodyMedium
                        )
                        if (selectedNode.internalDetail.isNotBlank()) {
                            BilingualInlineText(
                                rawText = (if (isAr) "**التركيب الداخلي:** " else "**${com.example.core.uiLabel("Internal Detail")}:** ") + selectedNode.internalDetail,
                                language = language,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AssistChip(
                                onClick = { controller.focusCameraOnNode(selectedNode) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.CenterFocusStrong,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                },
                                label = {
                                    Text(if (isAr) "تركيز الكاميرا على هذا الجزء" else com.example.core.uiLabel("Focus Camera on Part"))
                                },
                                modifier = Modifier.testTag("focus_camera_on_node_chip")
                            )
                            if (selectedNode.fileName.isNotBlank()) {
                                AssistChip(
                                    onClick = { onJumpToCitation(selectedNode.fileName, selectedNode.pageNumber) },
                                    leadingIcon = { Icon(Icons.Rounded.Bookmark, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                    label = { Text(strings.jumpToPage(selectedNode.fileName, selectedNode.pageNumber)) }
                                )
                            }
                        }
                        if (onAskTutorAboutPart != null) {
                            FilledTonalButton(
                                onClick = {
                                    val prompt = if (isAr) {
                                        "اشرح لي الجزء \"${selectedNode.label}\" من نموذج \"${scene.sceneTitle}\" بأسلوب مبسّط مع مثال عملي وربطه بالتركيب الداخلي: ${selectedNode.explanation.take(240)}"
                                    } else {
                                        "${com.example.core.uiLabel("Explain the component")} \"${selectedNode.label}\" ${com.example.core.uiLabel("from the 3D model")} \"${scene.sceneTitle}\" ${com.example.core.uiLabel("clearly with a real-world analogy and functional role")}: ${selectedNode.explanation.take(240)}"
                                    }
                                    onAskTutorAboutPart(prompt)
                                },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("ask_tutor_about_3d_part_button")
                            ) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (isAr) "اسأل المدرس الذكي عن هذا الجزء" else com.example.core.uiLabel("Ask Smart Tutor about this part"),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Small3DIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    testTag: String,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        color = if (active) Color(0xFF2788E8) else Color(0xCC0B1730),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = if (active) 0.6f else 0.22f))
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(48.dp)
                .testTag(testTag)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
