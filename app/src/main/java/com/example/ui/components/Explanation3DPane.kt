package com.example.ui.components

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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.StudyStrings
import com.example.data.ai.Explanation3DScene
import com.example.data.ai.Node3D
import com.example.data.ai.Shape3D
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private data class Vec3(val x: Float, val y: Float, val z: Float)

private data class ProjectedPoint(
    val screenX: Float,
    val screenY: Float,
    val depth: Float,
    val scale: Float
)

private data class ProjectedNode(
    val node: Node3D,
    val projected: ProjectedPoint,
    val screenRadius: Float
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Explanation3DSceneCard(
    scene: Explanation3DScene,
    strings: StudyStrings,
    onJumpToCitation: (fileName: String, pageNumber: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var targetYaw by remember(scene) { mutableFloatStateOf(24f) }
    var targetPitch by remember(scene) { mutableFloatStateOf(20f) }
    var zoom by remember(scene) { mutableFloatStateOf(1.0f) }
    var autoOrbit by remember(scene) { mutableStateOf(true) }
    var activeStepIdx by remember(scene) { mutableIntStateOf(0) }
    var selectedNodeId by remember(scene) {
        mutableStateOf(
            scene.guidedSteps.firstOrNull()?.focusNodeId?.takeIf { id -> scene.nodes.any { it.id == id } }
                ?: scene.nodes.firstOrNull()?.id
        )
    }

    // Smooth auto-orbit loop when enabled
    LaunchedEffect(autoOrbit, scene) {
        while (autoOrbit) {
            delay(32L)
            targetYaw = (targetYaw + 0.55f) % 360f
        }
    }

    val animatedYaw by animateFloatAsState(
        targetValue = targetYaw,
        animationSpec = if (autoOrbit) tween(durationMillis = 32, easing = LinearEasing)
        else spring(stiffness = Spring.StiffnessMediumLow),
        label = "cameraYaw"
    )
    val animatedPitch by animateFloatAsState(
        targetValue = targetPitch,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "cameraPitch"
    )
    val animatedZoom by animateFloatAsState(
        targetValue = zoom,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "cameraZoom"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "3d_flow")
    val flowPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "flowPhase"
    )
    val pulsePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulsePhase"
    )

    val textMeasurer = rememberTextMeasurer()
    var lastProjectedNodes by remember { mutableStateOf<List<ProjectedNode>>(emptyList()) }

    val selectedNode = remember(scene.nodes, selectedNodeId) {
        scene.nodes.firstOrNull { it.id == selectedNodeId } ?: scene.nodes.firstOrNull()
    }
    val activeStep = scene.guidedSteps.getOrNull(activeStepIdx)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Scene Title & Overview Header
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.ViewInAr,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = scene.sceneTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = strings.geminiEngineBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (scene.overview.isNotBlank()) {
                    Text(
                        text = scene.overview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Interactive 3D Viewport Stage
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFF0B1424),
            border = BorderStroke(1.dp, Color(0xFF1F3554)),
            shadowElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(350.dp)
                .testTag("interactive_3d_stage")
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(scene) {
                            detectDragGestures(
                                onDragStart = { autoOrbit = false },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    targetYaw += dragAmount.x * 0.45f
                                    targetPitch = (targetPitch - dragAmount.y * 0.35f).coerceIn(-60f, 65f)
                                }
                            )
                        }
                        .pointerInput(scene, lastProjectedNodes) {
                            detectTapGestures { tapOffset ->
                                val hit = lastProjectedNodes
                                    .asReversed()
                                    .firstOrNull { pn ->
                                        val dx = tapOffset.x - pn.projected.screenX
                                        val dy = tapOffset.y - pn.projected.screenY
                                        hypot(dx, dy) <= (pn.screenRadius + 24f)
                                    }
                                if (hit != null) {
                                    autoOrbit = false
                                    selectedNodeId = hit.node.id
                                    val matchingStep = scene.guidedSteps.indexOfFirst { it.focusNodeId == hit.node.id }
                                    if (matchingStep >= 0) activeStepIdx = matchingStep
                                }
                            }
                        }
                ) {
                    val w = size.width
                    val h = size.height
                    val cx = w * 0.5f
                    val cy = h * 0.50f
                    val fov = minOf(w, h) * 0.92f * animatedZoom
                    val camDist = 3.55f

                    // Atmospheric 3D stage background radial glow
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFF152946), Color(0xFF0A1322)),
                            center = Offset(cx, cy * 0.9f),
                            radius = maxOf(w, h) * 0.78f
                        )
                    )

                    val yawRad = (animatedYaw * PI / 180.0).toFloat()
                    val pitchRad = (animatedPitch * PI / 180.0).toFloat()

                    fun project(p: Vec3): ProjectedPoint {
                        // Rotate around Y (yaw)
                        val cosY = cos(yawRad)
                        val sinY = sin(yawRad)
                        val x1 = p.x * cosY - p.z * sinY
                        val z1 = p.x * sinY + p.z * cosY
                        // Rotate around X (pitch)
                        val cosP = cos(pitchRad)
                        val sinP = sin(pitchRad)
                        val y2 = p.y * cosP - z1 * sinP
                        val z2 = p.y * sinP + z1 * cosP
                        val depth = (z2 + camDist).coerceAtLeast(0.8f)
                        val scale = fov / depth
                        return ProjectedPoint(
                            screenX = cx + x1 * scale,
                            screenY = cy - y2 * scale,
                            depth = depth,
                            scale = scale
                        )
                    }

                    // 1. Perspective 3D Floor Reference Grid (y = -1.05)
                    val gridY = -1.05f
                    val gridExtent = 1.25f
                    val gridSteps = 6
                    for (i in -gridSteps..gridSteps) {
                        val t = (i.toFloat() / gridSteps) * gridExtent
                        val a1 = project(Vec3(t, gridY, -gridExtent))
                        val a2 = project(Vec3(t, gridY, gridExtent))
                        drawLine(
                            color = Color(0xFF2DD4BF).copy(alpha = if (i == 0) 0.24f else 0.10f),
                            start = Offset(a1.screenX, a1.screenY),
                            end = Offset(a2.screenX, a2.screenY),
                            strokeWidth = if (i == 0) 1.5f else 1f
                        )
                        val b1 = project(Vec3(-gridExtent, gridY, t))
                        val b2 = project(Vec3(gridExtent, gridY, t))
                        drawLine(
                            color = Color(0xFF2DD4BF).copy(alpha = if (i == 0) 0.24f else 0.10f),
                            start = Offset(b1.screenX, b1.screenY),
                            end = Offset(b2.screenX, b2.screenY),
                            strokeWidth = if (i == 0) 1.5f else 1f
                        )
                    }

                    // 2. Project all 3D nodes & sort back-to-front (largest depth first)
                    val projectedList = scene.nodes.map { node ->
                        val proj = project(Vec3(node.x, node.y, node.z))
                        val rPx = (node.radius * proj.scale * 0.62f).coerceIn(16f, 68f)
                        ProjectedNode(node = node, projected = proj, screenRadius = rPx)
                    }.sortedByDescending { it.projected.depth }

                    lastProjectedNodes = projectedList
                    val projectedMap = projectedList.associateBy { it.node.id }

                    // 3. Draw directed 3D Connections + Animated Flow Particles
                    scene.connections.forEach { conn ->
                        val from = projectedMap[conn.fromId] ?: return@forEach
                        val to = projectedMap[conn.toId] ?: return@forEach
                        val p1 = Offset(from.projected.screenX, from.projected.screenY)
                        val p2 = Offset(to.projected.screenX, to.projected.screenY)
                        val isHighlighted = conn.fromId == selectedNodeId || conn.toId == selectedNodeId
                        val lineColor = if (isHighlighted) Color(0xFFFBBF24) else Color(0xFF38BDF8)

                        drawLine(
                            color = lineColor.copy(alpha = if (isHighlighted) 0.78f else 0.42f),
                            start = p1,
                            end = p2,
                            strokeWidth = if (isHighlighted) 3.5f else 2.2f,
                            cap = StrokeCap.Round
                        )

                        // Directional arrowhead
                        val angle = atan2((p2.y - p1.y).toDouble(), (p2.x - p1.x).toDouble()).toFloat()
                        val tipDist = (to.screenRadius + 6f)
                        val totalLen = hypot(p2.x - p1.x, p2.y - p1.y)
                        if (totalLen > tipDist + 14f) {
                            val ratio = (totalLen - tipDist) / totalLen
                            val tip = Offset(p1.x + (p2.x - p1.x) * ratio, p1.y + (p2.y - p1.y) * ratio)
                            val headLen = 11f
                            val wing1 = Offset(
                                tip.x - headLen * cos(angle - 0.45f),
                                tip.y - headLen * sin(angle - 0.45f)
                            )
                            val wing2 = Offset(
                                tip.x - headLen * cos(angle + 0.45f),
                                tip.y - headLen * sin(angle + 0.45f)
                            )
                            drawLine(lineColor.copy(alpha = 0.85f), tip, wing1, strokeWidth = 2.5f)
                            drawLine(lineColor.copy(alpha = 0.85f), tip, wing2, strokeWidth = 2.5f)
                        }

                        // Animated glowing signal particles traveling along 3D pathway
                        if (conn.animatedFlow) {
                            listOf(flowPhase, (flowPhase + 0.5f) % 1f).forEach { t ->
                                val px = p1.x + (p2.x - p1.x) * t
                                val py = p1.y + (p2.y - p1.y) * t
                                drawCircle(
                                    color = Color(0xFFFDE68A).copy(alpha = 0.35f),
                                    radius = 9f,
                                    center = Offset(px, py)
                                )
                                drawCircle(
                                    color = Color.White,
                                    radius = 4f,
                                    center = Offset(px, py)
                                )
                            }
                        }
                    }

                    // 4. Draw depth-sorted 3D Shapes + Labels
                    projectedList.forEach { pn ->
                        val center = Offset(pn.projected.screenX, pn.projected.screenY)
                        val r = pn.screenRadius
                        val isSelected = pn.node.id == selectedNodeId
                        val baseColor = colorFor3DRole(pn.node.colorRole)

                        // Soft ground shadow reflection
                        val floorShadow = project(Vec3(pn.node.x, gridY, pn.node.z))
                        drawOval(
                            color = Color.Black.copy(alpha = 0.32f),
                            topLeft = Offset(floorShadow.screenX - r * 0.7f, floorShadow.screenY - r * 0.22f),
                            size = Size(r * 1.4f, r * 0.44f)
                        )

                        // Active selection halo pulse
                        if (isSelected) {
                            val haloR = r * (1.32f + pulsePhase * 0.28f)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(Color(0xFFFBBF24).copy(alpha = 0.45f), Color.Transparent),
                                    center = center,
                                    radius = haloR * 1.2f
                                ),
                                radius = haloR * 1.2f,
                                center = center
                            )
                            drawCircle(
                                color = Color(0xFFFDE68A),
                                radius = haloR,
                                center = center,
                                style = Stroke(width = 2.5f)
                            )
                        }

                        draw3DPrimitive(
                            shape = pn.node.shape,
                            center = center,
                            radius = r,
                            baseColor = baseColor,
                            isSelected = isSelected
                        )

                        // Floating crisp 3D label pill
                        val labelLayout = textMeasurer.measure(
                            text = pn.node.label.take(26),
                            style = TextStyle(
                                color = if (isSelected) Color(0xFF0F172A) else Color.White,
                                fontSize = if (isSelected) 11.5.sp else 10.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            constraints = Constraints(maxWidth = 190)
                        )
                        val padH = 8f
                        val padV = 4f
                        val boxW = labelLayout.size.width + padH * 2
                        val boxH = labelLayout.size.height + padV * 2
                        val labelTopLeft = Offset(
                            x = (center.x - boxW / 2f).coerceIn(8f, (w - boxW - 8f).coerceAtLeast(8f)),
                            y = (center.y + r + 6f).coerceIn(8f, (h - boxH - 8f).coerceAtLeast(8f))
                        )
                        drawRoundRect(
                            color = if (isSelected) Color(0xFFFDE68A) else Color(0xCC0F172A),
                            topLeft = labelTopLeft,
                            size = Size(boxW, boxH),
                            cornerRadius = CornerRadius(10f, 10f)
                        )
                        drawText(
                            textLayoutResult = labelLayout,
                            topLeft = Offset(labelTopLeft.x + padH, labelTopLeft.y + padV)
                        )
                    }
                }

                // Top-Start 3D Hint Pill
                Surface(
                    color = Color(0xAA0F172A),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                ) {
                    Text(
                        text = strings.explain3DDragHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFE2E8F0),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                // Top-End Camera Control Bar (Accessible 48dp targets)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = { autoOrbit = !autoOrbit },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color(0xBB1E293B),
                            contentColor = if (autoOrbit) Color(0xFF2DD4BF) else Color.White
                        ),
                        modifier = Modifier.testTag("3d_auto_orbit_toggle")
                    ) {
                        Icon(
                            imageVector = if (autoOrbit) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = strings.explain3DAutoRotate
                        )
                    }
                    FilledTonalIconButton(
                        onClick = { zoom = (zoom + 0.18f).coerceAtMost(1.8f) },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color(0xBB1E293B),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.testTag("3d_zoom_in")
                    ) {
                        Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom In")
                    }
                    FilledTonalIconButton(
                        onClick = { zoom = (zoom - 0.18f).coerceAtLeast(0.65f) },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color(0xBB1E293B),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.testTag("3d_zoom_out")
                    ) {
                        Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom Out")
                    }
                    FilledTonalIconButton(
                        onClick = {
                            targetYaw = 24f
                            targetPitch = 20f
                            zoom = 1.0f
                            autoOrbit = true
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color(0xBB1E293B),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.testTag("3d_reset_camera")
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = strings.explain3DResetView)
                    }
                }
            }
        }

        // Guided 3D Step-by-Step Walkthrough Card
        if (activeStep != null && scene.guidedSteps.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = strings.explain3DStepLabel(activeStepIdx + 1, scene.guidedSteps.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = {
                                    if (activeStepIdx > 0) {
                                        val nextIdx = activeStepIdx - 1
                                        activeStepIdx = nextIdx
                                        val step = scene.guidedSteps[nextIdx]
                                        autoOrbit = false
                                        targetYaw = step.cameraYaw
                                        targetPitch = step.cameraPitch
                                        if (scene.nodes.any { it.id == step.focusNodeId }) {
                                            selectedNodeId = step.focusNodeId
                                        }
                                    }
                                },
                                enabled = activeStepIdx > 0,
                                modifier = Modifier.testTag("3d_prev_step_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(strings.explain3DPrevStep)
                            }
                            FilledTonalButton(
                                onClick = {
                                    if (activeStepIdx < scene.guidedSteps.lastIndex) {
                                        val nextIdx = activeStepIdx + 1
                                        activeStepIdx = nextIdx
                                        val step = scene.guidedSteps[nextIdx]
                                        autoOrbit = false
                                        targetYaw = step.cameraYaw
                                        targetPitch = step.cameraPitch
                                        if (scene.nodes.any { it.id == step.focusNodeId }) {
                                            selectedNodeId = step.focusNodeId
                                        }
                                    }
                                },
                                enabled = activeStepIdx < scene.guidedSteps.lastIndex,
                                modifier = Modifier.testTag("3d_next_step_button")
                            ) {
                                Text(strings.explain3DNextStep)
                                Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    Text(
                        text = activeStep.stepTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = activeStep.narration,
                        style = MaterialTheme.typography.bodyLarge
                    )
                    if (activeStep.fileName.isNotBlank()) {
                        AssistChip(
                            onClick = { onJumpToCitation(activeStep.fileName, activeStep.pageNumber) },
                            label = { Text(strings.jumpToPage(activeStep.fileName, activeStep.pageNumber)) },
                            leadingIcon = { Icon(Icons.Rounded.Bookmark, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                }
            }
        }

        // Interactive Component Chips + Selected Node Inspector
        if (scene.nodes.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = strings.explain3DComponentsLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    scene.nodes.forEach { node ->
                        val isSelected = node.id == selectedNodeId
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                autoOrbit = false
                                selectedNodeId = node.id
                                val matchingStep = scene.guidedSteps.indexOfFirst { it.focusNodeId == node.id }
                                if (matchingStep >= 0) {
                                    activeStepIdx = matchingStep
                                    targetYaw = scene.guidedSteps[matchingStep].cameraYaw
                                    targetPitch = scene.guidedSteps[matchingStep].cameraPitch
                                }
                            },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(colorFor3DRole(node.colorRole))
                                )
                            },
                            label = { Text(node.label, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
            }
        }

        if (selectedNode != null) {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, colorFor3DRole(selectedNode.colorRole).copy(alpha = 0.55f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(colorFor3DRole(selectedNode.colorRole))
                        )
                        Text(
                            text = selectedNode.label,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = selectedNode.explanation,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (selectedNode.fileName.isNotBlank()) {
                        AssistChip(
                            onClick = { onJumpToCitation(selectedNode.fileName, selectedNode.pageNumber) },
                            label = { Text(strings.jumpToPage(selectedNode.fileName, selectedNode.pageNumber)) },
                            leadingIcon = { Icon(Icons.Rounded.Bookmark, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                }
            }
        }
    }
}

private fun colorFor3DRole(role: String): Color = when (role.uppercase()) {
    "PRIMARY" -> Color(0xFF14B8A6)   // Academic Teal Glow
    "SECONDARY" -> Color(0xFFF59E0B) // Scholar Amber
    "ACCENT" -> Color(0xFF6366F1)    // Scholar Indigo
    "ALERT" -> Color(0xFFEF4444)     // Threshold / Critical Coral
    else -> Color(0xFF64748B)        // Slate Neutral
}

private fun DrawScope.draw3DPrimitive(
    shape: Shape3D,
    center: Offset,
    radius: Float,
    baseColor: Color,
    isSelected: Boolean
) {
    val lightSpot = Offset(center.x - radius * 0.32f, center.y - radius * 0.34f)
    val darkTint = Color(
        red = (baseColor.red * 0.38f).coerceIn(0f, 1f),
        green = (baseColor.green * 0.38f).coerceIn(0f, 1f),
        blue = (baseColor.blue * 0.45f).coerceIn(0f, 1f),
        alpha = 1f
    )
    val brightTint = Color(
        red = (baseColor.red + (1f - baseColor.red) * 0.55f).coerceIn(0f, 1f),
        green = (baseColor.green + (1f - baseColor.green) * 0.55f).coerceIn(0f, 1f),
        blue = (baseColor.blue + (1f - baseColor.blue) * 0.55f).coerceIn(0f, 1f),
        alpha = 1f
    )

    when (shape) {
        Shape3D.SPHERE -> {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(brightTint, baseColor, darkTint),
                    center = lightSpot,
                    radius = radius * 1.45f
                ),
                radius = radius,
                center = center
            )
            // Specular glossy dot
            drawCircle(
                color = Color.White.copy(alpha = 0.42f),
                radius = radius * 0.22f,
                center = lightSpot
            )
            drawCircle(
                color = if (isSelected) Color.White else brightTint.copy(alpha = 0.45f),
                radius = radius,
                center = center,
                style = Stroke(width = if (isSelected) 2.2f else 1.2f)
            )
        }

        Shape3D.CYLINDER -> {
            val w = radius * 1.4f
            val h = radius * 1.85f
            val left = center.x - w / 2f
            val top = center.y - h / 2f
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(darkTint, baseColor, brightTint, baseColor, darkTint),
                    startX = left,
                    endX = left + w
                ),
                topLeft = Offset(left, top),
                size = Size(w, h),
                cornerRadius = CornerRadius(w * 0.45f, w * 0.25f)
            )
            // Top elliptical cap
            drawOval(
                color = brightTint,
                topLeft = Offset(left, top),
                size = Size(w, w * 0.34f)
            )
            drawRoundRect(
                color = if (isSelected) Color.White else brightTint.copy(alpha = 0.5f),
                topLeft = Offset(left, top),
                size = Size(w, h),
                cornerRadius = CornerRadius(w * 0.45f, w * 0.25f),
                style = Stroke(width = if (isSelected) 2.2f else 1.2f)
            )
        }

        Shape3D.BOX -> {
            val half = radius * 0.85f
            val bevel = radius * 0.32f
            // Front face
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(baseColor, darkTint),
                    start = Offset(center.x - half, center.y - half),
                    end = Offset(center.x + half, center.y + half)
                ),
                topLeft = Offset(center.x - half, center.y - half),
                size = Size(half * 2, half * 2)
            )
            // Top 3D bevel face
            val topFace = Path().apply {
                moveTo(center.x - half, center.y - half)
                lineTo(center.x - half + bevel, center.y - half - bevel)
                lineTo(center.x + half + bevel, center.y - half - bevel)
                lineTo(center.x + half, center.y - half)
                close()
            }
            drawPath(topFace, color = brightTint.copy(alpha = 0.85f))
            // Right 3D side bevel face
            val rightFace = Path().apply {
                moveTo(center.x + half, center.y - half)
                lineTo(center.x + half + bevel, center.y - half - bevel)
                lineTo(center.x + half + bevel, center.y + half - bevel)
                lineTo(center.x + half, center.y + half)
                close()
            }
            drawPath(rightFace, color = darkTint)
            drawRect(
                color = if (isSelected) Color.White else brightTint.copy(alpha = 0.6f),
                topLeft = Offset(center.x - half, center.y - half),
                size = Size(half * 2, half * 2),
                style = Stroke(width = if (isSelected) 2.2f else 1.2f)
            )
        }

        Shape3D.RING -> {
            val outerW = radius * 2.15f
            val outerH = radius * 1.15f
            drawOval(
                brush = Brush.linearGradient(
                    colors = listOf(brightTint, baseColor, darkTint),
                    start = Offset(center.x - outerW / 2, center.y - outerH / 2),
                    end = Offset(center.x + outerW / 2, center.y + outerH / 2)
                ),
                topLeft = Offset(center.x - outerW / 2f, center.y - outerH / 2f),
                size = Size(outerW, outerH),
                style = Stroke(width = radius * 0.34f)
            )
            drawOval(
                color = if (isSelected) Color.White else brightTint.copy(alpha = 0.7f),
                topLeft = Offset(center.x - outerW / 2f, center.y - outerH / 2f),
                size = Size(outerW, outerH),
                style = Stroke(width = 1.6f)
            )
        }
    }
}
