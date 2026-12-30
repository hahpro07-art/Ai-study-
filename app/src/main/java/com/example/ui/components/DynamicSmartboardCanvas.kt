package com.example.ui.components

import com.example.domain.text.MathExpressionParser
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.PathMeasure
import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import com.example.ui.theme.MonoFontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.AppLanguage
import com.example.data.ai.AnswerEvaluationVerdict
import com.example.data.ai.BoardElementType
import com.example.data.ai.SmartboardElement
import com.example.data.ai.SpokenBoardSegment
import com.example.data.ai.StudentAnswerEvaluation
import com.example.data.ai.SvgPathStroke
import com.example.domain.tutor.ClassroomTimelineState
import com.example.domain.tutor.SmartboardValidator
import com.example.domain.tutor.TimelineElementRenderState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.ceil
import kotlin.math.hypot

private val ChalkboardOuter = Color(0xFF0A1B18)
private val ChalkboardCardBg = Color(0xFF102823)
private val ChalkboardActiveBorder = Color(0xFFFFE082)
private val ChalkboardGridLine = Color(0xFFFFFFFF).copy(alpha = 0.045f)
private val ChalkboardSourceBadge = Color(0xFF4DD0E1)
private val ChalkboardExtraBadge = Color(0xFFFFCA28)

/**
 * Dynamic Hybrid Smartboard for the Autonomous AI Private Tutor.
 * Supports:
 * - Pinch-to-zoom & pan viewport (0.6x..3.0x) with explicit toolbar controls.
 * - Non-overlapping structured rendering of SVG_PATH freeform drawings (with animated chalk stylus),
 *   VECTOR_PRIMITIVE diagrams, formatted scientific EQUATION cards, comparison TABLEs,
 *   FLOWCHART pathways, TEXT_NOTE callouts, uploaded SOURCE_PAGE_SNAPSHOT diagrams,
 *   and AI_SCIENTIFIC_IMAGE illustrations generated by Gemini.
 * - Live highlight locking to the professor's active SpokenBoardSegment.
 */
@Composable
fun DynamicSmartboardCanvas(
    elements: List<SmartboardElement>,
    activeLinkedElementIds: Set<String>,
    isProfessorSpeaking: Boolean,
    generatingImageElementIds: Set<String>,
    imageErrorsByElementId: Map<String, String>,
    language: AppLanguage,
    onLoadSourcePageBitmap: suspend (fileName: String, pageNumber: Int) -> Bitmap?,
    onJumpToCitation: (fileName: String, pageNumber: Int) -> Unit,
    onRetryScientificImage: (elementId: String) -> Unit,
    onClearBoard: () -> Unit,
    modifier: Modifier = Modifier,
    segments: List<SpokenBoardSegment> = emptyList(),
    activeSegmentIndex: Int = -1,
    segmentProgress: Float = 1f,
    timelineState: ClassroomTimelineState? = null,
    fullBleed: Boolean = false,
    onRedrawDiagrams: (() -> Unit)? = null,
    onTapElementPrimitive: ((elementId: String, primitiveIndex: Int) -> Unit)? = null
) {
    val isAr = language == AppLanguage.AR
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var showAllElements by remember { mutableStateOf(false) }
    var manuallyHighlightedPrim by remember { mutableStateOf<Pair<String, Int>?>(null) }

    // Map each board element to the FIRST segment index that introduces/explains it
    val firstSegmentIndexById = remember(segments) {
        val map = mutableMapOf<String, Int>()
        segments.forEachIndexed { idx, seg ->
            seg.linkedElementIds.forEach { elId ->
                if (elId !in map) map[elId] = idx
            }
        }
        map
    }

    // Reset "Show All" override whenever a fresh set of segments arrives so choreography plays cleanly
    LaunchedEffect(segments) {
        showAllElements = false
        manuallyHighlightedPrim = null
    }

    val queuedFutureCount = remember(elements, firstSegmentIndexById, activeSegmentIndex, showAllElements, timelineState) {
        if (showAllElements || activeSegmentIndex < 0) 0
        else if (timelineState != null) {
            elements.count { el ->
                val st = timelineState.elementStates[el.id]
                st != null && !st.isVisible && !st.isErased
            }
        } else {
            elements.count { el ->
                val firstIdx = firstSegmentIndexById[el.id]
                firstIdx != null && firstIdx > activeSegmentIndex
            }
        }
    }

    Surface(
        color = ChalkboardOuter,
        shape = if (fullBleed) RoundedCornerShape(0.dp) else RoundedCornerShape(18.dp),
        border = if (fullBleed) null else BorderStroke(1.5.dp, Color(0xFF2B4D45)),
        shadowElevation = if (fullBleed) 0.dp else 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("dynamic_smartboard_canvas")
    ) {
        Column(modifier = if (fullBleed) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
            // Smartboard Toolbar (Header + Live Drawing Progress + Redraw/Zoom/Reset/Clear Controls)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF132D27))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (isProfessorSpeaking) Color(0xFF69F0AE) else Color(0xFF80CBC4))
                    )
                    val drawCounter = if (timelineState != null && timelineState.totalPrimitiveCount > 0) {
                        if (isAr) " • رسم ${timelineState.drawnPrimitiveCount}/${timelineState.totalPrimitiveCount}"
                        else " • ${com.example.core.uiLabel("Drawn")} ${timelineState.drawnPrimitiveCount}/${timelineState.totalPrimitiveCount}"
                    } else ""
                    Text(
                        text = (if (isAr) "لوح الشرح والرسم (${elements.size})" else "${com.example.core.uiLabel("Smartboard")} (${elements.size})") + drawCounter,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFE0F2F1),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onRedrawDiagrams != null && elements.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                showAllElements = false
                                onRedrawDiagrams()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("smartboard_redraw_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = if (isAr) "إعادة رسم المخطط خطوة بخطوة" else com.example.core.uiLabel("Redraw diagram step by step"),
                                tint = Color(0xFF80DEEA),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    if (queuedFutureCount > 0 || showAllElements) {
                        IconButton(
                            onClick = { showAllElements = !showAllElements },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("smartboard_toggle_reveal_all")
                        ) {
                            Icon(
                                imageVector = if (showAllElements) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (isAr) "إظهار جميع العناصر" else com.example.core.uiLabel("Show all elements"),
                                tint = ChalkboardActiveBorder,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = { zoomScale = (zoomScale - 0.2f).coerceIn(0.6f, 3.0f) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("smartboard_zoom_out")
                    ) {
                        Icon(
                            Icons.Rounded.ZoomOut,
                            contentDescription = if (isAr) "تصغير السبورة" else com.example.core.uiLabel("Zoom out"),
                            tint = Color(0xFFB2DFDB),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = "${(zoomScale * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF80CBC4)
                    )
                    IconButton(
                        onClick = { zoomScale = (zoomScale + 0.2f).coerceIn(0.6f, 3.0f) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("smartboard_zoom_in")
                    ) {
                        Icon(
                            Icons.Rounded.ZoomIn,
                            contentDescription = if (isAr) "تكبير السبورة" else com.example.core.uiLabel("Zoom in"),
                            tint = Color(0xFFB2DFDB),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (zoomScale != 1f || panOffset != Offset.Zero) {
                        IconButton(
                            onClick = {
                                zoomScale = 1f
                                panOffset = Offset.Zero
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("smartboard_reset_view")
                        ) {
                            Icon(
                                Icons.Rounded.CenterFocusStrong,
                                contentDescription = if (isAr) "إعادة الضبط" else com.example.core.uiLabel("Reset view"),
                                tint = ChalkboardActiveBorder,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    if (elements.isNotEmpty()) {
                        IconButton(
                            onClick = onClearBoard,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("smartboard_clear_button")
                        ) {
                            Icon(
                                Icons.Rounded.ClearAll,
                                contentDescription = if (isAr) "مسح السبورة" else com.example.core.uiLabel("Clear board"),
                                tint = Color(0xFFEF9A9A),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

            // Interactive Zoom/Pan Viewport
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (fullBleed) Modifier.weight(1f) else Modifier.heightIn(min = 240.dp))
                    .clipToBounds()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (zoomScale * zoom).coerceIn(0.6f, 3.0f)
                            zoomScale = nextScale
                            if (nextScale > 1.02f) {
                                val maxShift = 420f * (nextScale - 1f)
                                panOffset = Offset(
                                    x = (panOffset.x + pan.x).coerceIn(-maxShift, maxShift),
                                    y = (panOffset.y + pan.y).coerceIn(-maxShift, maxShift)
                                )
                            } else {
                                panOffset = Offset.Zero
                            }
                        }
                    }
                    .padding(if (fullBleed) 8.dp else 12.dp)
            ) {
                if (elements.isEmpty()) {
                    EmptySmartboardPlaceholder(isAr = isAr)
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (fullBleed) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                            .animateContentSize(animationSpec = tween(300))
                            .graphicsLayer(
                                scaleX = zoomScale,
                                scaleY = zoomScale,
                                translationX = panOffset.x,
                                translationY = panOffset.y
                            )
                    ) {
                        elements.forEach { element ->
                            val elTimeline = timelineState?.elementStates?.get(element.id)
                            val firstSegIdx = firstSegmentIndexById[element.id]
                            val isQueuedForFuture = when {
                                showAllElements -> false
                                elTimeline != null -> !elTimeline.isVisible
                                activeSegmentIndex >= 0 && firstSegIdx != null -> firstSegIdx > activeSegmentIndex
                                else -> false
                            }
                            val isActive = element.id in activeLinkedElementIds ||
                                element.highlighted ||
                                (elTimeline?.isHighlighted == true)
                            val isBeingIntroducedNow = isProfessorSpeaking &&
                                !showAllElements &&
                                (elTimeline != null && elTimeline.elementRevealProgress < 0.99f ||
                                    (activeSegmentIndex >= 0 && firstSegIdx == activeSegmentIndex))

                            val targetReveal = when {
                                showAllElements -> 1f
                                elTimeline != null -> elTimeline.elementRevealProgress.coerceIn(0.08f, 1f)
                                isBeingIntroducedNow -> ((segmentProgress - 0.02f) / 0.88f).coerceIn(0.08f, 1f)
                                else -> 1f
                            }
                            val smoothReveal by animateFloatAsState(
                                targetValue = targetReveal,
                                animationSpec = tween(durationMillis = 120, easing = LinearEasing),
                                label = "reveal_${element.id}"
                            )

                            val manualPrimIdx = manuallyHighlightedPrim?.takeIf { it.first == element.id }?.second
                            val effectiveElTimeline = if (showAllElements) null else elTimeline

                            AnimatedVisibility(
                                visible = !isQueuedForFuture,
                                enter = fadeIn(tween(260)) + expandVertically(tween(280)),
                                exit = fadeOut(tween(200)) + shrinkVertically(tween(220))
                            ) {
                                SmartboardElementCard(
                                    element = element,
                                    isActive = isActive,
                                    isProfessorSpeaking = isProfessorSpeaking,
                                    revealProgress = smoothReveal,
                                    isActivelyWriting = isBeingIntroducedNow && smoothReveal < 0.99f,
                                    isGeneratingImage = element.id in generatingImageElementIds,
                                    imageError = imageErrorsByElementId[element.id],
                                    isAr = isAr,
                                    timelineRenderState = effectiveElTimeline,
                                    manuallyHighlightedPrimitive = manualPrimIdx,
                                    onTapPrimitive = { pIdx ->
                                        manuallyHighlightedPrim = if (manualPrimIdx == pIdx) null else (element.id to pIdx)
                                        onTapElementPrimitive?.invoke(element.id, pIdx)
                                    },
                                    onLoadSourcePageBitmap = onLoadSourcePageBitmap,
                                    onJumpToCitation = onJumpToCitation,
                                    onRetryScientificImage = onRetryScientificImage
                                )
                            }
                        }

                        if (queuedFutureCount > 0) {
                            Surface(
                                color = Color(0xFF132D27),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(0.8.dp, ChalkboardActiveBorder.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showAllElements = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (isAr)
                                            "سيتم رسم/كتابة $queuedFutureCount عنصر قادم بالتزامن مع صوت المدرّس..."
                                        else
                                            "$queuedFutureCount ${com.example.core.uiLabel("upcoming board item(s) synced to tutor narration")}...",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFB2DFDB),
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = if (isAr) "عرض الكل" else com.example.core.uiLabel("Show All"),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = ChalkboardActiveBorder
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
private fun EmptySmartboardPlaceholder(isAr: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 36.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Draw,
            contentDescription = null,
            tint = Color(0xFF80CBC4).copy(alpha = 0.65f),
            modifier = Modifier.size(40.dp)
        )
        Text(
            text = if (isAr)
                "السبورة جاهزة! سيقوم المدرّس بالرسم، كتابة المعادلات، عرض صفحات الملف، أو توليد صور علمية هنا تلقائياً."
            else
                "${com.example.core.uiLabel("Smartboard ready! Your AI Tutor will dynamically draw diagrams, write equations, display source pages, and generate scientific visuals here")}.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFFB2DFDB),
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SmartboardElementCard(
    element: SmartboardElement,
    isActive: Boolean,
    isProfessorSpeaking: Boolean,
    revealProgress: Float,
    isActivelyWriting: Boolean,
    isGeneratingImage: Boolean,
    imageError: String?,
    isAr: Boolean,
    timelineRenderState: TimelineElementRenderState?,
    manuallyHighlightedPrimitive: Int?,
    onTapPrimitive: (Int) -> Unit,
    onLoadSourcePageBitmap: suspend (String, Int) -> Bitmap?,
    onJumpToCitation: (String, Int) -> Unit,
    onRetryScientificImage: (String) -> Unit
) {
    val borderColor by animateColorAsState(
        targetValue = if (isActive) ChalkboardActiveBorder else Color.White.copy(alpha = 0.14f),
        animationSpec = tween(280),
        label = "element_border"
    )
    val accentColor = chalkColorFor(element.colorRole)

    Surface(
        color = ChalkboardCardBg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(if (isActive) 1.8.dp else 1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("smartboard_element_${element.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Element Header Row with Type Icon + Title + Grounding Badge (Source vs Extra)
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
                    Icon(
                        imageVector = iconForElementType(element.type),
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    if (element.title.isNotBlank()) {
                        Text(
                            text = element.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = accentColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.width(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (isActive && isProfessorSpeaking) {
                        Surface(
                            color = ChalkboardActiveBorder.copy(alpha = 0.20f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(0.8.dp, ChalkboardActiveBorder.copy(alpha = 0.7f))
                        ) {
                            Text(
                                text = if (isAr) "يشرح الآن" else com.example.core.uiLabel("Explaining"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = ChalkboardActiveBorder,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    // Clear distinction between Source-grounded vs Supplemental Analogy/Illustration
                    val badgeText = when {
                        element.isFromSource && element.sourceCitation.isNotBlank() -> element.sourceCitation
                        element.isFromSource -> if (isAr) "من الملف" else com.example.core.uiLabel("From Source")
                        else -> if (isAr) "توضيح إضافي" else com.example.core.uiLabel("Extra Analogy")
                    }
                    val badgeColor = if (element.isFromSource) ChalkboardSourceBadge else ChalkboardExtraBadge
                    Surface(
                        color = badgeColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(0.8.dp, badgeColor.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = element.sourceFileName.isNotBlank() && element.sourcePageNumber > 0) {
                                onJumpToCitation(element.sourceFileName, element.sourcePageNumber)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (element.isFromSource) Icons.Rounded.Bookmark else Icons.Rounded.Lightbulb,
                                contentDescription = null,
                                tint = badgeColor,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = badgeText.take(26),
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Element Body Renderer
            when (element.type) {
                BoardElementType.SVG_PATH -> {
                    SvgFreeformChalkCanvas(
                        elementId = element.id,
                        strokes = element.svgStrokes,
                        syncedProgress = if (isActivelyWriting) revealProgress else null,
                        isActivelyDrawing = isActive && isProfessorSpeaking
                    )
                    if (element.content.isNotBlank()) {
                        ProgressiveChalkText(
                            fullText = element.content,
                            revealProgress = revealProgress,
                            isActivelyWriting = isActivelyWriting,
                            accentColor = accentColor,
                            style = MaterialTheme.typography.bodySmall,
                            textColor = Color(0xFFE0F2F1)
                        )
                    }
                }

                BoardElementType.VECTOR_PRIMITIVE -> {
                    val combinedHighlights = buildSet {
                        timelineRenderState?.highlightedPrimitives?.let { addAll(it) }
                        if (manuallyHighlightedPrimitive != null) add(manuallyHighlightedPrimitive)
                    }
                    WhiteboardVectorCanvas(
                        primitives = element.primitives,
                        caption = "",
                        drawProgress = revealProgress,
                        isActivelyDrawing = isActive && isProfessorSpeaking,
                        primitiveProgressMap = timelineRenderState?.primitiveProgress?.takeIf { it.isNotEmpty() },
                        highlightedPrimitiveIndices = combinedHighlights,
                        erasedPrimitiveIndices = timelineRenderState?.erasedPrimitives.orEmpty(),
                        primitiveOffsets = timelineRenderState?.primitiveOffsets.orEmpty(),
                        onTapPrimitive = onTapPrimitive
                    )
                    if (manuallyHighlightedPrimitive != null) {
                        val tapped = element.primitives.getOrNull(manuallyHighlightedPrimitive)
                        if (tapped != null && (tapped.label.isNotBlank() || tapped.subLabel.isNotBlank())) {
                            Surface(
                                color = ChalkboardActiveBorder.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(0.8.dp, ChalkboardActiveBorder.copy(alpha = 0.55f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = buildString {
                                        append(if (isAr) "الجزء المحدد: " else "${com.example.core.uiLabel("Selected part")}: ")
                                        append(tapped.label)
                                        if (tapped.subLabel.isNotBlank()) {
                                            append(" — ")
                                            append(tapped.subLabel)
                                        }
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ChalkboardActiveBorder,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                    if (element.content.isNotBlank()) {
                        ProgressiveChalkText(
                            fullText = element.content,
                            revealProgress = revealProgress,
                            isActivelyWriting = isActivelyWriting,
                            accentColor = accentColor,
                            style = MaterialTheme.typography.bodySmall,
                            textColor = Color(0xFFE0F2F1)
                        )
                    }
                }

                BoardElementType.EQUATION -> {
                    val normalizedForAst = remember(element.content) {
                        MathExpressionParser.normalizeForMathAst(element.content)
                    }
                    val formattedReadable = remember(element.content) {
                        SmartboardValidator.formatScientificFormula(element.content)
                    }
                    Surface(
                        color = Color(0xFF091714),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            width = if (isActive) 1.4.dp else 1.dp,
                            color = accentColor.copy(alpha = if (isActive) 0.80f else 0.45f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!isActivelyWriting || revealProgress >= 0.85f) {
                                MathExpressionText(
                                    expression = normalizedForAst,
                                    textColor = accentColor,
                                    accentColor = accentColor,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                val shownChars = ceil(formattedReadable.length * revealProgress).toInt()
                                    .coerceIn(1, formattedReadable.length.coerceAtLeast(1))
                                val slice = formattedReadable.take(shownChars)
                                Text(
                                    text = "$slice▍",
                                    fontFamily = MonoFontFamily,
                                    fontSize = 18.sp,
                                    lineHeight = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = accentColor,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            // Chalk highlight underline sweeps across beneath active equation
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth(0.75f)
                                    .height(4.dp)
                            ) {
                                val sweepW = size.width * revealProgress.coerceIn(0.05f, 1f)
                                drawLine(
                                    color = accentColor.copy(alpha = if (isActive) 0.65f else 0.28f),
                                    start = Offset(0f, size.height / 2f),
                                    end = Offset(sweepW, size.height / 2f),
                                    strokeWidth = 3.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            }
                            // Progressive step-by-step equation derivation lines synchronized to narration
                            if (element.flowSteps.isNotEmpty()) {
                                val visibleStepCount = ceil(element.flowSteps.size * revealProgress)
                                    .toInt()
                                    .coerceIn(1, element.flowSteps.size)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    element.flowSteps.take(visibleStepCount).forEachIndexed { stepIdx, stepText ->
                                        val isCurrentStep = isActive && stepIdx == visibleStepCount - 1
                                        Surface(
                                            color = if (isCurrentStep) accentColor.copy(alpha = 0.16f)
                                            else Color(0xFF0E2420),
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(
                                                width = if (isCurrentStep) 1.2.dp else 0.6.dp,
                                                color = if (isCurrentStep) accentColor else Color.White.copy(alpha = 0.12f)
                                            ),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "${stepIdx + 1}. $stepText",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = if (isCurrentStep) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isCurrentStep) Color(0xFFFFF8E1) else Color(0xFFD0ECE7),
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                BoardElementType.TABLE -> {
                    SmartboardTableRenderer(
                        headers = element.tableHeaders,
                        rows = element.tableRows,
                        accentColor = accentColor,
                        revealProgress = revealProgress
                    )
                }

                BoardElementType.FLOWCHART -> {
                    SmartboardFlowchartRenderer(
                        steps = element.flowSteps,
                        accentColor = accentColor,
                        revealProgress = revealProgress
                    )
                }

                BoardElementType.TEXT_NOTE -> {
                    ProgressiveChalkText(
                        fullText = element.content,
                        revealProgress = revealProgress,
                        isActivelyWriting = isActivelyWriting,
                        accentColor = accentColor,
                        style = MaterialTheme.typography.bodyMedium,
                        textColor = Color(0xFFECEFF1)
                    )
                }

                BoardElementType.DEFINITION -> {
                    Surface(
                        color = Color(0xFF0A1D19),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (isAr) "تعريف ومفهوم أساسي" else com.example.core.uiLabel("Core Definition & Concept"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = accentColor
                            )
                            ProgressiveChalkText(
                                fullText = element.content,
                                revealProgress = revealProgress,
                                isActivelyWriting = isActivelyWriting,
                                accentColor = accentColor,
                                style = MaterialTheme.typography.bodyMedium,
                                textColor = Color(0xFFE8F5E9)
                            )
                        }
                    }
                }

                BoardElementType.CHECKPOINT_QUESTION -> {
                    SmartboardCheckpointQuestionRenderer(
                        question = element.content,
                        hint = element.questionHint,
                        revealProgress = revealProgress,
                        isActivelyWriting = isActivelyWriting,
                        isAr = isAr
                    )
                }

                BoardElementType.ANSWER_EVALUATION -> {
                    SmartboardAnswerEvaluationRenderer(
                        evaluation = element.answerEvaluation,
                        fallbackText = element.content,
                        isAr = isAr
                    )
                }

                BoardElementType.SOURCE_PAGE_SNAPSHOT -> {
                    SourcePageSnapshotRenderer(
                        fileName = element.sourceFileName,
                        pageNumber = element.sourcePageNumber,
                        caption = element.content,
                        isAr = isAr,
                        onLoadBitmap = onLoadSourcePageBitmap,
                        onOpenPage = { onJumpToCitation(element.sourceFileName, element.sourcePageNumber) }
                    )
                }

                BoardElementType.AI_SCIENTIFIC_IMAGE -> {
                    AiScientificImageRenderer(
                        element = element,
                        isGenerating = isGeneratingImage,
                        errorMessage = imageError,
                        isAr = isAr,
                        onRetry = { onRetryScientificImage(element.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ProgressiveChalkText(
    fullText: String,
    revealProgress: Float,
    isActivelyWriting: Boolean,
    accentColor: Color,
    style: androidx.compose.ui.text.TextStyle,
    textColor: Color
) {
    val shownChars = if (revealProgress >= 0.99f) fullText.length
    else ceil(fullText.length * revealProgress).toInt().coerceIn(1, fullText.length.coerceAtLeast(1))
    val display = remember(fullText, shownChars, isActivelyWriting) {
        val slice = fullText.take(shownChars)
        if (isActivelyWriting && shownChars < fullText.length) "$slice ✎" else slice
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = display,
            style = style,
            color = textColor,
            lineHeight = 22.sp
        )
        if (isActivelyWriting && revealProgress < 0.99f) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            ) {
                drawLine(
                    color = accentColor.copy(alpha = 0.5f),
                    start = Offset(0f, 1f),
                    end = Offset(size.width * revealProgress.coerceIn(0.05f, 1f), 1f),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

@Composable
private fun SvgFreeformChalkCanvas(
    elementId: String,
    strokes: List<SvgPathStroke>,
    syncedProgress: Float?,
    isActivelyDrawing: Boolean
) {
    if (strokes.isEmpty()) return

    val progressAnim = remember(elementId, strokes.size) { Animatable(0f) }
    LaunchedEffect(elementId, strokes.size) {
        progressAnim.snapTo(0f)
        progressAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = (strokes.size * 520).coerceIn(900, 3200), easing = FastOutSlowInEasing)
        )
    }

    val effectiveProgress = syncedProgress?.coerceIn(0.04f, 1f) ?: progressAnim.value

    val pulse = if (isActivelyDrawing || effectiveProgress < 0.99f) {
        val pulseTransition = rememberInfiniteTransition(label = "svg_stylus_pulse")
        pulseTransition.animateFloat(
            initialValue = 0.85f,
            targetValue = 1.35f,
            animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
            label = "svg_pulse"
        ).value
    } else {
        1f
    }

    val parsedStrokes = remember(strokes) {
        strokes.map { s -> s to SmartboardValidator.parseSvgPathOps(s.d) }
    }
    val (coordW, coordH) = remember(strokes) {
        SmartboardValidator.detectStrokeCoordinateSpace(strokes)
    }

    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 10f)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF081613))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val pad = 14.dp.toPx()
            val innerW = (w - pad * 2f).coerceAtLeast(10f)
            val innerH = (h - pad * 2f).coerceAtLeast(10f)

            // Blueprint chalk grid
            val step = 26.dp.toPx()
            var gx = step
            while (gx < w) {
                drawLine(ChalkboardGridLine, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
                gx += step
            }
            var gy = step
            while (gy < h) {
                drawLine(ChalkboardGridLine, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
                gy += step
            }

            fun sx(x: Float): Float = pad + (x / coordW).coerceIn(0f, 1f) * innerW
            fun sy(y: Float): Float = pad + (y / coordH).coerceIn(0f, 1f) * innerH

            val total = parsedStrokes.size.coerceAtLeast(1)
            val scaled = effectiveProgress * total
            var tipOffset: Offset? = null
            var tipTangent = Offset(1f, -0.6f)
            var tipColor = Color(0xFFFFEE58)
            labelPaint.textSize = 11.5.dp.toPx()

            parsedStrokes.forEachIndexed { idx, (stroke, ops) ->
                val localProg = (scaled - idx).coerceIn(0f, 1f)
                if (localProg <= 0f || ops.isEmpty()) return@forEachIndexed

                val androidPath = android.graphics.Path()
                for (op in ops) {
                    when (op) {
                        is SmartboardValidator.SvgDrawOp.MoveTo -> androidPath.moveTo(sx(op.x), sy(op.y))
                        is SmartboardValidator.SvgDrawOp.LineTo -> androidPath.lineTo(sx(op.x), sy(op.y))
                        is SmartboardValidator.SvgDrawOp.QuadTo -> androidPath.quadTo(sx(op.cx), sy(op.cy), sx(op.x), sy(op.y))
                        is SmartboardValidator.SvgDrawOp.CubicTo -> androidPath.cubicTo(
                            sx(op.c1x), sy(op.c1y),
                            sx(op.c2x), sy(op.c2y),
                            sx(op.x), sy(op.y)
                        )
                        SmartboardValidator.SvgDrawOp.Close -> androidPath.close()
                    }
                }

                val strokeColor = chalkColorFor(stroke.colorRole)
                if (stroke.filled && localProg > 0.6f) {
                    drawPath(
                        path = androidPath.asComposePath(),
                        color = strokeColor.copy(alpha = 0.16f * ((localProg - 0.6f) / 0.4f).coerceIn(0f, 1f))
                    )
                }

                val pm = PathMeasure(androidPath, false)
                val len = pm.length
                if (len > 0.5f) {
                    val seg = android.graphics.Path()
                    pm.getSegment(0f, len * localProg, seg, true)
                    val composeSeg = seg.asComposePath()
                    val dash = if (stroke.dashed) PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f) else null
                    val pxStrokeW = stroke.strokeWidth.dp.toPx() * 0.85f

                    // Soft outer chalk bloom for tactile blackboard realism
                    drawPath(
                        path = composeSeg,
                        color = strokeColor.copy(alpha = 0.22f),
                        style = Stroke(
                            width = pxStrokeW * 2.15f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = dash
                        )
                    )
                    // Crisp primary chalk stroke
                    drawPath(
                        path = composeSeg,
                        color = strokeColor,
                        style = Stroke(
                            width = pxStrokeW,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = dash
                        )
                    )
                    if (localProg < 0.995f) {
                        val pos = FloatArray(2)
                        val tan = FloatArray(2)
                        pm.getPosTan(len * localProg, pos, tan)
                        tipOffset = Offset(pos[0], pos[1])
                        tipTangent = Offset(tan[0], tan[1])
                        tipColor = strokeColor
                    }
                }

                if (stroke.label.isNotBlank() && localProg > 0.7f) {
                    val alpha = ((localProg - 0.7f) / 0.3f).coerceIn(0f, 1f)
                    labelPaint.color = strokeColor.copy(alpha = alpha).toArgb()
                    val lx = (pad + stroke.labelX.coerceIn(0.08f, 0.92f) * innerW).coerceIn(46f, w - 46f)
                    val ly = (pad + stroke.labelY.coerceIn(0.10f, 0.90f) * innerH).coerceIn(20f, h - 10f)
                    drawContext.canvas.nativeCanvas.drawText(stroke.label.take(34), lx, ly, labelPaint)
                }
            }

            // Realistic angled chalk/stylus pen drawing along the live stroke trajectory
            val currentTip = tipOffset
            if ((isActivelyDrawing || effectiveProgress < 0.99f) && currentTip != null) {
                val t = currentTip
                val norm = hypot(tipTangent.x.toDouble(), tipTangent.y.toDouble()).toFloat().coerceAtLeast(0.01f)
                // Angle stylus naturally upward-right like a hand holding chalk
                val penDirX = (0.62f - (tipTangent.x / norm) * 0.25f)
                val penDirY = (-0.78f - (tipTangent.y / norm) * 0.15f)
                val penLen = 28.dp.toPx()
                val penEnd = Offset(t.x + penDirX * penLen, t.y + penDirY * penLen)

                drawCircle(tipColor.copy(alpha = 0.28f), 11.dp.toPx() * pulse, t)
                // Stylus shaft
                drawLine(
                    color = Color(0xFFECEFF1),
                    start = t,
                    end = penEnd,
                    strokeWidth = 5.dp.toPx(),
                    cap = StrokeCap.Round
                )
                // Colored grip band
                drawLine(
                    color = tipColor,
                    start = Offset(t.x + penDirX * (penLen * 0.18f), t.y + penDirY * (penLen * 0.18f)),
                    end = Offset(t.x + penDirX * (penLen * 0.45f), t.y + penDirY * (penLen * 0.45f)),
                    strokeWidth = 5.4.dp.toPx(),
                    cap = StrokeCap.Round
                )
                // Glowing chalk nib point
                drawCircle(Color.White, 3.5.dp.toPx(), t)
            }
        }
    }
}

@Composable
private fun SmartboardTableRenderer(
    headers: List<String>,
    rows: List<List<String>>,
    accentColor: Color,
    revealProgress: Float = 1f
) {
    val visibleRowCount = if (revealProgress >= 0.98f || rows.isEmpty()) rows.size
    else ceil(rows.size * revealProgress).toInt().coerceIn(1, rows.size)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0A1A17))
            .animateContentSize(tween(220))
    ) {
        if (headers.isNotEmpty()) {
            Row(modifier = Modifier.background(accentColor.copy(alpha = 0.2f))) {
                headers.forEach { header ->
                    Text(
                        text = header,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = accentColor,
                        modifier = Modifier
                            .width(136.dp)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
        }
        rows.take(visibleRowCount).forEachIndexed { idx, row ->
            Row(
                modifier = Modifier.background(
                    if (idx % 2 == 0) Color(0xFF0E221E) else Color(0xFF132C27)
                )
            ) {
                row.forEachIndexed { cIdx, cell ->
                    Text(
                        text = SmartboardValidator.formatScientificFormula(cell),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (cIdx == 0) FontWeight.SemiBold else FontWeight.Normal,
                        color = Color(0xFFE0F2F1),
                        modifier = Modifier
                            .width(136.dp)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.07f))
        }
    }
}

@Composable
private fun SmartboardFlowchartRenderer(
    steps: List<String>,
    accentColor: Color,
    revealProgress: Float = 1f
) {
    val visibleStepCount = if (revealProgress >= 0.98f || steps.isEmpty()) steps.size
    else ceil(steps.size * revealProgress).toInt().coerceIn(1, steps.size)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(tween(220)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        steps.take(visibleStepCount).forEachIndexed { idx, step ->
            val isLatestStep = idx == visibleStepCount - 1 && revealProgress < 0.98f
            Surface(
                color = accentColor.copy(alpha = if (isLatestStep) 0.24f else 0.14f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(
                    width = if (isLatestStep) 1.5.dp else 1.dp,
                    color = accentColor.copy(alpha = if (isLatestStep) 0.90f else 0.55f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = accentColor,
                        shape = CircleShape,
                        modifier = Modifier.size(22.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0A1B18)
                            )
                        }
                    }
                    Text(
                        text = SmartboardValidator.formatScientificFormula(step),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFE0F2F1),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            if (idx < visibleStepCount - 1) {
                Icon(
                    imageVector = Icons.Rounded.ArrowDownward,
                    contentDescription = null,
                    tint = accentColor.copy(alpha = 0.75f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun SourcePageSnapshotRenderer(
    fileName: String,
    pageNumber: Int,
    caption: String,
    isAr: Boolean,
    onLoadBitmap: suspend (String, Int) -> Bitmap?,
    onOpenPage: () -> Unit
) {
    var bitmap by remember(fileName, pageNumber) { mutableStateOf<Bitmap?>(null) }
    var loaded by remember(fileName, pageNumber) { mutableStateOf(false) }

    LaunchedEffect(fileName, pageNumber) {
        loaded = false
        bitmap = onLoadBitmap(fileName, pageNumber)
        loaded = true
    }

    val snapshotImageBitmap = remember(bitmap) {
        bitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 160.dp, max = 280.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF081613))
                .clickable(onClick = onOpenPage),
            contentAlignment = Alignment.Center
        ) {
            when {
                !loaded -> CircularProgressIndicator(color = ChalkboardSourceBadge, modifier = Modifier.size(28.dp))
                snapshotImageBitmap != null -> Image(
                    bitmap = snapshotImageBitmap,
                    contentDescription = "$fileName page $pageNumber",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                else -> Text(
                    text = if (isAr) "تعذّر عرض معاينة الصفحة ($fileName - ص $pageNumber). اضغط لفتحها."
                    else "${com.example.core.uiLabel("Preview unavailable")} ($fileName - p.$pageNumber). ${com.example.core.uiLabel("Tap to open page")}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFB2DFDB),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
        if (caption.isNotBlank()) {
            Text(
                text = caption,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFCFD8DC)
            )
        }
    }
}

@Composable
private fun AiScientificImageRenderer(
    element: SmartboardElement,
    isGenerating: Boolean,
    errorMessage: String?,
    isAr: Boolean,
    onRetry: () -> Unit
) {
    var bitmap by remember(element.imageCachePath) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(element.imageCachePath) {
        if (element.imageCachePath.isNotBlank()) {
            bitmap = withContext(Dispatchers.IO) {
                val f = File(element.imageCachePath)
                if (f.exists() && f.length() > 0L) {
                    com.example.domain.pdf.MultiFormatDocumentExtractor.decodeSampledImageBitmap(f, maxDimensionPx = 1280)
                } else null
            }
        } else {
            bitmap = null
        }
    }

    val scientificImageBitmap = remember(bitmap) {
        bitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 180.dp, max = 300.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF081613)),
            contentAlignment = Alignment.Center
        ) {
            when {
                scientificImageBitmap != null -> Image(
                    bitmap = scientificImageBitmap,
                    contentDescription = element.title.ifBlank { element.imagePrompt },
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                isGenerating -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(20.dp)
                ) {
                    CircularProgressIndicator(color = ChalkboardExtraBadge, modifier = Modifier.size(30.dp))
                    Text(
                        text = if (isAr) "جارٍ توليد رسم علمي دقيق بالذكاء الاصطناعي..."
                        else "${com.example.core.uiLabel("Generating textbook scientific illustration")}...",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFE0F2F1),
                        textAlign = TextAlign.Center
                    )
                }
                !errorMessage.isNullOrBlank() -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = Color(0xFFEF9A9A),
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFFCDD2),
                        textAlign = TextAlign.Center
                    )
                    OutlinedButton(
                        onClick = onRetry,
                        modifier = Modifier.testTag("retry_scientific_image_${element.id}")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isAr) "إعادة المحاولة" else com.example.core.uiLabel("Retry"))
                    }
                }
                else -> OutlinedButton(
                    onClick = onRetry,
                    modifier = Modifier.testTag("generate_scientific_image_${element.id}")
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isAr) "توليد الرسم العلمي الآن" else com.example.core.uiLabel("Generate Illustration"))
                }
            }
        }
        if (element.content.isNotBlank()) {
            Text(
                text = element.content,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFE0F2F1)
            )
        }
    }
}

@Composable
private fun SmartboardCheckpointQuestionRenderer(
    question: String,
    hint: String,
    revealProgress: Float,
    isActivelyWriting: Boolean,
    isAr: Boolean
) {
    var showHint by remember(question) { mutableStateOf(false) }
    val gold = Color(0xFFFFD54F)
    Surface(
        color = Color(0xFF1A2818),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.2.dp, gold.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("smartboard_checkpoint_question_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                    contentDescription = null,
                    tint = gold,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (isAr) "سؤال تفاعلي على السبورة — أجب بصوتك أو كتابة"
                    else com.example.core.uiLabel("Interactive Smartboard Question — Answer by Voice or Text"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = gold
                )
            }
            ProgressiveChalkText(
                fullText = question,
                revealProgress = revealProgress,
                isActivelyWriting = isActivelyWriting,
                accentColor = gold,
                style = MaterialTheme.typography.bodyLarge,
                textColor = Color(0xFFFFF8E1)
            )
            if (hint.isNotBlank()) {
                Surface(
                    color = gold.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showHint = !showHint }
                ) {
                    Text(
                        text = if (showHint) {
                            if (isAr) "تلميح: $hint" else "${com.example.core.uiLabel("Hint")}: $hint"
                        } else {
                            if (isAr) "اضغط لإظهار التلميح" else com.example.core.uiLabel("Tap to show hint")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = gold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SmartboardAnswerEvaluationRenderer(
    evaluation: StudentAnswerEvaluation?,
    fallbackText: String,
    isAr: Boolean
) {
    val verdict = evaluation?.verdict ?: AnswerEvaluationVerdict.PARTIALLY_CORRECT
    val (accent, bgColor, icon) = when (verdict) {
        AnswerEvaluationVerdict.CORRECT -> Triple(Color(0xFF69F0AE), Color(0xFF0C2A1E), Icons.Rounded.CheckCircle)
        AnswerEvaluationVerdict.PARTIALLY_CORRECT -> Triple(Color(0xFFFFD54F), Color(0xFF282210), Icons.Rounded.WarningAmber)
        AnswerEvaluationVerdict.INCORRECT -> Triple(Color(0xFFFF8A80), Color(0xFF2C1414), Icons.Rounded.ErrorOutline)
        AnswerEvaluationVerdict.UNCLEAR, AnswerEvaluationVerdict.NONE -> Triple(Color(0xFF4DD0E1), Color(0xFF0E2528), Icons.AutoMirrored.Rounded.FactCheck)
    }

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.3.dp, accent.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("smartboard_answer_evaluation_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                Text(
                    text = if (isAr) verdict.arLabel.ifBlank { "تحليل إجابتك" } else verdict.enLabel.ifBlank { "Answer Evaluation" },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
            }

            if (evaluation != null) {
                if (evaluation.studentAnswer.isNotBlank()) {
                    Text(
                        text = if (isAr) "إجابتك: ${evaluation.studentAnswer}" else "${com.example.core.uiLabel("Your Answer")}: ${evaluation.studentAnswer}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFCFD8DC)
                    )
                }
                if (evaluation.correctPart.isNotBlank()) {
                    Text(
                        text = if (isAr) "✓ الجزء الصحيح: ${evaluation.correctPart}" else "✓ ${com.example.core.uiLabel("What You Got Right")}: ${evaluation.correctPart}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFA5D6A7)
                    )
                }
                if (evaluation.misconceptionPart.isNotBlank()) {
                    Text(
                        text = if (isAr) "✗ موضع الخلل / النقص: ${evaluation.misconceptionPart}" else "✗ ${com.example.core.uiLabel("Misconception / Gap")}: ${evaluation.misconceptionPart}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFFAB91)
                    )
                }
                if (evaluation.explanation.isNotBlank()) {
                    Text(
                        text = evaluation.explanation,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFECEFF1)
                    )
                }
                if (evaluation.correctModelAnswer.isNotBlank()) {
                    Surface(
                        color = Color(0xFF0A1916),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(0.8.dp, Color(0xFF69F0AE).copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isAr) "الإجابة النموذجية: ${evaluation.correctModelAnswer}"
                            else "${com.example.core.uiLabel("Model Answer")}: ${evaluation.correctModelAnswer}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFB9F6CA),
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
                if (evaluation.newExample.isNotBlank()) {
                    Text(
                        text = if (isAr) "مثال توضيحي جديد: ${evaluation.newExample}" else "${com.example.core.uiLabel("Fresh Example")}: ${evaluation.newExample}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFFF59D)
                    )
                }
            } else if (fallbackText.isNotBlank()) {
                Text(
                    text = fallbackText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFECEFF1)
                )
            }
        }
    }
}

private fun iconForElementType(type: BoardElementType) = when (type) {
    BoardElementType.SVG_PATH, BoardElementType.VECTOR_PRIMITIVE -> Icons.Rounded.Draw
    BoardElementType.EQUATION -> Icons.Rounded.Functions
    BoardElementType.TABLE -> Icons.Rounded.TableChart
    BoardElementType.FLOWCHART -> Icons.Rounded.AccountTree
    BoardElementType.TEXT_NOTE -> Icons.Rounded.Lightbulb
    BoardElementType.DEFINITION -> Icons.AutoMirrored.Rounded.MenuBook
    BoardElementType.CHECKPOINT_QUESTION -> Icons.AutoMirrored.Rounded.HelpOutline
    BoardElementType.ANSWER_EVALUATION -> Icons.AutoMirrored.Rounded.FactCheck
    BoardElementType.SOURCE_PAGE_SNAPSHOT -> Icons.Rounded.PictureAsPdf
    BoardElementType.AI_SCIENTIFIC_IMAGE -> Icons.Rounded.Image
}
