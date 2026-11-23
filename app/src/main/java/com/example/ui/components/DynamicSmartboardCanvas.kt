package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.PathMeasure
import android.graphics.Typeface
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TableChart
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.AppLanguage
import com.example.data.ai.BoardElementType
import com.example.data.ai.SmartboardElement
import com.example.data.ai.SvgPathStroke
import com.example.domain.tutor.SmartboardValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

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
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    Surface(
        color = ChalkboardOuter,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.5.dp, Color(0xFF2B4D45)),
        shadowElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("dynamic_smartboard_canvas")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Smartboard Toolbar (Header + Zoom/Reset/Clear Controls)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF132D27))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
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
                    Text(
                        text = if (isAr) "السبورة الذكية التفاعلية (${elements.size})" else "Dynamic Smartboard (${elements.size})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFE0F2F1),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { zoomScale = (zoomScale - 0.2f).coerceIn(0.6f, 3.0f) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("smartboard_zoom_out")
                    ) {
                        Icon(
                            Icons.Rounded.ZoomOut,
                            contentDescription = if (isAr) "تصغير السبورة" else "Zoom out",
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
                            contentDescription = if (isAr) "تكبير السبورة" else "Zoom in",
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
                                contentDescription = if (isAr) "إعادة الضبط" else "Reset view",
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
                                contentDescription = if (isAr) "مسح السبورة" else "Clear board",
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
                    .heightIn(min = 240.dp)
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
                    .padding(12.dp)
            ) {
                if (elements.isEmpty()) {
                    EmptySmartboardPlaceholder(isAr = isAr)
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer(
                                scaleX = zoomScale,
                                scaleY = zoomScale,
                                translationX = panOffset.x,
                                translationY = panOffset.y
                            )
                    ) {
                        elements.forEach { element ->
                            val isActive = element.id in activeLinkedElementIds || element.highlighted
                            SmartboardElementCard(
                                element = element,
                                isActive = isActive,
                                isProfessorSpeaking = isProfessorSpeaking,
                                isGeneratingImage = element.id in generatingImageElementIds,
                                imageError = imageErrorsByElementId[element.id],
                                isAr = isAr,
                                onLoadSourcePageBitmap = onLoadSourcePageBitmap,
                                onJumpToCitation = onJumpToCitation,
                                onRetryScientificImage = onRetryScientificImage
                            )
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
                "Smartboard ready! Your AI Tutor will dynamically draw diagrams, write equations, display source pages, and generate scientific visuals here.",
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
    isGeneratingImage: Boolean,
    imageError: String?,
    isAr: Boolean,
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

                // Clear distinction between Source-grounded vs Supplemental Analogy/Illustration
                val badgeText = when {
                    element.isFromSource && element.sourceCitation.isNotBlank() -> element.sourceCitation
                    element.isFromSource -> if (isAr) "من الملف" else "From Source"
                    else -> if (isAr) "توضيح إضافي" else "Extra Analogy"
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

            // Element Body Renderer
            when (element.type) {
                BoardElementType.SVG_PATH -> {
                    SvgFreeformChalkCanvas(
                        elementId = element.id,
                        strokes = element.svgStrokes,
                        isActivelyDrawing = isActive && isProfessorSpeaking
                    )
                    if (element.content.isNotBlank()) {
                        Text(
                            text = element.content,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFE0F2F1)
                        )
                    }
                }

                BoardElementType.VECTOR_PRIMITIVE -> {
                    WhiteboardVectorCanvas(
                        primitives = element.primitives,
                        caption = "",
                        drawProgress = 1f,
                        isActivelyDrawing = isActive && isProfessorSpeaking
                    )
                    if (element.content.isNotBlank()) {
                        Text(
                            text = element.content,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFE0F2F1)
                        )
                    }
                }

                BoardElementType.EQUATION -> {
                    val formatted = remember(element.content) {
                        SmartboardValidator.formatScientificFormula(element.content)
                    }
                    Surface(
                        color = Color(0xFF091714),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = formatted,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 18.sp,
                            lineHeight = 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = accentColor,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp)
                        )
                    }
                }

                BoardElementType.TABLE -> {
                    SmartboardTableRenderer(
                        headers = element.tableHeaders,
                        rows = element.tableRows,
                        accentColor = accentColor
                    )
                }

                BoardElementType.FLOWCHART -> {
                    SmartboardFlowchartRenderer(
                        steps = element.flowSteps,
                        accentColor = accentColor
                    )
                }

                BoardElementType.TEXT_NOTE -> {
                    Text(
                        text = element.content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFECEFF1),
                        lineHeight = 22.sp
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
private fun SvgFreeformChalkCanvas(
    elementId: String,
    strokes: List<SvgPathStroke>,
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

    val pulseTransition = rememberInfiniteTransition(label = "svg_stylus_pulse")
    val pulse by pulseTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
        label = "svg_pulse"
    )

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
            val scaled = progressAnim.value * total
            var tipOffset: Offset? = null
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
                    val dash = if (stroke.dashed) PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f) else null
                    drawPath(
                        path = seg.asComposePath(),
                        color = strokeColor,
                        style = Stroke(
                            width = stroke.strokeWidth.dp.toPx() * 0.85f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = dash
                        )
                    )
                    if (localProg < 0.995f) {
                        val pos = FloatArray(2)
                        pm.getPosTan(len * localProg, pos, null)
                        tipOffset = Offset(pos[0], pos[1])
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

            if ((isActivelyDrawing || progressAnim.value < 0.99f) && tipOffset != null) {
                val t = tipOffset!!
                drawCircle(Color(0xFFFFEE58).copy(alpha = 0.3f), 11.dp.toPx() * pulse, t)
                drawCircle(Color.White, 4.dp.toPx(), t)
            }
        }
    }
}

@Composable
private fun SmartboardTableRenderer(
    headers: List<String>,
    rows: List<List<String>>,
    accentColor: Color
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0A1A17))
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
        rows.forEachIndexed { idx, row ->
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
    accentColor: Color
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        steps.forEachIndexed { idx, step ->
            Surface(
                color = accentColor.copy(alpha = 0.14f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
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
            if (idx < steps.lastIndex) {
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
                bitmap != null -> Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = "$fileName page $pageNumber",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                else -> Text(
                    text = if (isAr) "تعذّر عرض معاينة الصفحة ($fileName - ص $pageNumber). اضغط لفتحها."
                    else "Preview unavailable ($fileName - p.$pageNumber). Tap to open page.",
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
                if (f.exists() && f.length() > 0L) BitmapFactory.decodeFile(f.absolutePath) else null
            }
        } else {
            bitmap = null
        }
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
                bitmap != null -> Image(
                    bitmap = bitmap!!.asImageBitmap(),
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
                        else "Generating textbook scientific illustration...",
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
                        Text(if (isAr) "إعادة المحاولة" else "Retry")
                    }
                }
                else -> OutlinedButton(
                    onClick = onRetry,
                    modifier = Modifier.testTag("generate_scientific_image_${element.id}")
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isAr) "توليد الرسم العلمي الآن" else "Generate Illustration")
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

private fun iconForElementType(type: BoardElementType) = when (type) {
    BoardElementType.SVG_PATH, BoardElementType.VECTOR_PRIMITIVE -> Icons.Rounded.Draw
    BoardElementType.EQUATION -> Icons.Rounded.Functions
    BoardElementType.TABLE -> Icons.Rounded.TableChart
    BoardElementType.FLOWCHART -> Icons.Rounded.AccountTree
    BoardElementType.TEXT_NOTE -> Icons.Rounded.Lightbulb
    BoardElementType.SOURCE_PAGE_SNAPSHOT -> Icons.Rounded.PictureAsPdf
    BoardElementType.AI_SCIENTIFIC_IMAGE -> Icons.Rounded.Image
}
