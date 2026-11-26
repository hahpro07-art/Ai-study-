package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationSearching
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.domain.pdf.ActiveSourceHighlight
import com.example.domain.pdf.EraserBehaviorMode
import com.example.domain.pdf.LassoSelectionState
import com.example.domain.pdf.MarkupSubTool
import com.example.domain.pdf.NormalizedStrokePoint
import com.example.domain.pdf.PdfAnnotationGeometry
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfInteractionMode
import com.example.domain.pdf.PdfNavigationUndoEntry
import com.example.domain.pdf.PdfPageAnnotation
import com.example.domain.pdf.PdfPageRenderer
import com.example.domain.pdf.PdfSourceNavigator
import com.example.domain.pdf.PenToolSettings
import com.example.domain.pdf.TemporaryLaserStroke
import com.example.domain.rag.NormalizedPdfRect
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Professional Tablet-First Native PDF Document Viewer & Annotation Canvas.
 *
 * Upgraded Capabilities:
 * 1. Continuous Multi-Page PDF Rendering with adaptive zoom resolution buckets & LRU bitmap cache.
 * 2. Natural Multi-Touch Gestures (`PdfGestureState` + `pdfPageGestureRouter`):
 *    - Manual `+`, `-`, and `100%` zoom buttons are completely removed from the main toolbar.
 *    - 2-finger pinch-to-zoom and pan works smoothly in ALL modes (`READ`, `PEN`, `MARKUP`).
 *    - `READ` mode: 1-finger scrolls/pans pages naturally.
 *    - `PEN` mode: 1-finger / stylus draws or uses active tool without page scroll interference.
 *    - `MARKUP` mode: 1-finger selects text / applies highlight or underline.
 * 3. Full 9-Tool Pen & Annotation System (`FOUNTAIN_PEN`, `STANDARD_PEN`, `BALLPOINT_PEN`,
 *    `TECHNICAL_PEN`, `PENCIL`, `HIGHLIGHTER`, `ERASER` partial/whole stroke, `LASSO` freeform
 *    select/move/resize/delete, `LASER_POINTER` auto-fading trail).
 * 4. Precision AI Source Navigation & Highlighting:
 *    - Centers referenced `NormalizedPdfRect` bounding boxes in the viewport.
 *    - Shows animated highlight overlay on the referenced paragraph/region.
 *    - Shows "Return to previous reading position" floating button.
 */
@Composable
fun PdfViewerPane(
    selectedFile: PdfFileEntity?,
    currentPageNumber: Int,
    totalPages: Int,
    currentPageEntity: PdfPageEntity?,
    renderedBitmap: Bitmap?,
    isRendering: Boolean,
    isOcrRunning: Boolean = false,
    pdfLocalFile: File? = null,
    pdfPageRenderer: PdfPageRenderer? = null,
    fileAnnotations: List<PdfPageAnnotation> = emptyList(),
    toolSettingsMap: Map<PdfAnnotationTool, PenToolSettings> = emptyMap(),
    canUndoAnnotation: Boolean = false,
    canRedoAnnotation: Boolean = false,
    isExportingAnnotatedPdf: Boolean = false,
    activeSourceHighlight: ActiveSourceHighlight? = null,
    previousReadingPosition: PdfNavigationUndoEntry? = null,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onSelectPage: (Int) -> Unit = {},
    onExplainThisPage: () -> Unit,
    onExplainSelectedSnippet: (String) -> Unit,
    onAnalyzePageOcr: () -> Unit = {},
    onAddAnnotation: (PdfPageAnnotation) -> Unit = {},
    onDeleteAnnotations: (List<PdfPageAnnotation>) -> Unit = {},
    onReplaceAnnotations: (List<PdfPageAnnotation>, List<PdfPageAnnotation>) -> Unit = { _, _ -> },
    onClearPageAnnotations: (Int) -> Unit = {},
    onUpdateToolSettings: (PenToolSettings) -> Unit = {},
    onUndoAnnotation: () -> Unit = {},
    onRedoAnnotation: () -> Unit = {},
    onExportAnnotatedPdf: () -> Unit = {},
    onDismissSourceHighlight: () -> Unit = {},
    onReturnToPreviousPosition: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showTextOverlay by remember { mutableStateOf(false) }
    var selectedTextSnippet by remember { mutableStateOf("") }
    var showSnippetDialog by remember { mutableStateOf(false) }

    // Gesture & Interaction Mode State
    val gestureState = rememberPdfGestureState(initialMode = PdfInteractionMode.READ)
    var activeTool by remember { mutableStateOf(PdfAnnotationTool.STANDARD_PEN) }
    var eraserBehaviorMode by remember { mutableStateOf(EraserBehaviorMode.PARTIAL_SPLIT) }
    var markupSubTool by remember { mutableStateOf(MarkupSubTool.TEXT_HIGHLIGHT) }

    val activeToolSettings = remember(activeTool, toolSettingsMap) {
        toolSettingsMap[activeTool] ?: PenToolSettings.defaultFor(activeTool)
    }

    // Active stroke / tool transient state
    var activePageForGesture by remember { mutableIntStateOf(currentPageNumber.coerceAtLeast(1)) }
    val inProgressPoints = remember { mutableStateListOf<NormalizedStrokePoint>() }
    var inProgressAnnotation by remember { mutableStateOf<PdfPageAnnotation?>(null) }

    // Eraser transient state
    var eraserCursorPoint by remember { mutableStateOf<NormalizedStrokePoint?>(null) }

    // Lasso transient state
    val inProgressLassoPoints = remember { mutableStateListOf<NormalizedStrokePoint>() }
    var lassoSelection by remember { mutableStateOf<LassoSelectionState?>(null) }
    var isDraggingLassoMove by remember { mutableStateOf(false) }
    var isDraggingLassoResize by remember { mutableStateOf(false) }
    var lassoDragLastPoint by remember { mutableStateOf<NormalizedStrokePoint?>(null) }

    // Laser pointer transient state (never persisted)
    val laserStrokes = remember { mutableStateListOf<TemporaryLaserStroke>() }
    val inProgressLaserPoints = remember { mutableStateListOf<NormalizedStrokePoint>() }

    // Markup transient state
    var inProgressMarkupRect by remember { mutableStateOf<NormalizedPdfRect?>(null) }

    // Continuous multi-page list state
    val safeTotalPages = totalPages.coerceAtLeast(1)
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (currentPageNumber - 1).coerceIn(0, (safeTotalPages - 1).coerceAtLeast(0))
    )
    val coroutineScope = rememberCoroutineScope()
    var programmaticScrollTarget by remember { mutableIntStateOf(-1) }

    // Scroll LazyColumn when currentPageNumber changes externally (e.g., via AI citation dot or Next/Prev buttons)
    LaunchedEffect(selectedFile?.id, currentPageNumber, safeTotalPages) {
        val targetIdx = (currentPageNumber - 1).coerceIn(0, (safeTotalPages - 1).coerceAtLeast(0))
        if (listState.firstVisibleItemIndex != targetIdx) {
            programmaticScrollTarget = currentPageNumber
            runCatching { listState.scrollToItem(targetIdx) }
            programmaticScrollTarget = -1
        }
    }

    // Synchronize visible page changes back to ViewModel (AI & PDF Context Synchronization)
    LaunchedEffect(listState, safeTotalPages, gestureState.interactionMode) {
        snapshotFlow { listState.firstVisibleItemIndex + 1 }
            .distinctUntilChanged()
            .collect { visiblePage ->
                if (programmaticScrollTarget == -1 &&
                    visiblePage in 1..safeTotalPages &&
                    visiblePage != currentPageNumber
                ) {
                    onSelectPage(visiblePage)
                }
            }
    }

    // Center & zoom onto active AI Source Anchor when a [●] dot is clicked
    LaunchedEffect(activeSourceHighlight?.createdAtMillis) {
        val highlight = activeSourceHighlight ?: return@LaunchedEffect
        val anchor = highlight.anchor
        val targetIdx = (anchor.pageNumber - 1).coerceIn(0, (safeTotalPages - 1).coerceAtLeast(0))
        programmaticScrollTarget = anchor.pageNumber
        runCatching { listState.scrollToItem(targetIdx) }
        programmaticScrollTarget = -1

        val transform = PdfSourceNavigator.computeTargetViewportTransform(
            anchor = anchor,
            viewportWidthPx = gestureState.viewportWidthPx.coerceAtLeast(720f),
            viewportHeightPx = gestureState.viewportHeightPx.coerceAtLeast(960f),
            currentZoomScale = gestureState.zoomScale
        )
        gestureState.setViewportTransform(
            targetZoom = transform.targetZoomScale,
            targetPanX = transform.targetPanOffsetX,
            targetPanY = transform.targetPanOffsetY
        )
    }

    Card(
        modifier = modifier
            .fillMaxSize()
            .testTag("pdf_viewer_pane"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp)
        ) {
            // 1. Top Document Header Bar (NO manual ZoomIn / ZoomOut / 100% buttons!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pdf_main_header_bar"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.PictureAsPdf,
                        contentDescription = "PDF Document",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = selectedFile?.displayName ?: "لم يتم اختيار ملف PDF",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Subtle gesture zoom indicator (tap to reset to 1x when zoomed in)
                if (gestureState.zoomScale > 1.05f) {
                    AssistChip(
                        onClick = { gestureState.resetZoomAndPan() },
                        label = {
                            Text(
                                text = "إعادة الضبط ${(gestureState.zoomScale * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        modifier = Modifier.testTag("pdf_gesture_zoom_reset_chip")
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // 2. Pen & Annotation Mode Toolbar (Read | Pen [9 tools] | Markup)
            if (selectedFile != null) {
                PdfAnnotationToolbar(
                    interactionMode = gestureState.interactionMode,
                    activeTool = activeTool,
                    activeToolSettings = activeToolSettings,
                    eraserBehaviorMode = eraserBehaviorMode,
                    markupSubTool = markupSubTool,
                    hasActiveLassoSelection = lassoSelection != null,
                    canUndo = canUndoAnnotation,
                    canRedo = canRedoAnnotation,
                    isExportingPdf = isExportingAnnotatedPdf,
                    onSelectInteractionMode = { mode ->
                        gestureState.interactionMode = mode
                        if (mode != PdfInteractionMode.PEN) {
                            lassoSelection = null
                            eraserCursorPoint = null
                        }
                    },
                    onSelectTool = { tool ->
                        activeTool = tool
                        gestureState.interactionMode = PdfInteractionMode.PEN
                        if (tool != PdfAnnotationTool.LASSO) {
                            lassoSelection = null
                        }
                    },
                    onUpdateToolSettings = onUpdateToolSettings,
                    onSelectEraserBehavior = { eraserBehaviorMode = it },
                    onSelectMarkupSubTool = { markupSubTool = it },
                    onClearCurrentPageAnnotations = {
                        onClearPageAnnotations(currentPageNumber)
                    },
                    onDeleteLassoSelection = {
                        val sel = lassoSelection ?: return@PdfAnnotationToolbar
                        val toDelete = fileAnnotations.filter { it.id in sel.selectedAnnotationIds }
                        if (toDelete.isNotEmpty()) {
                            onDeleteAnnotations(toDelete)
                        }
                        lassoSelection = null
                    },
                    onClearLassoSelection = {
                        lassoSelection = null
                    },
                    onUndo = onUndoAnnotation,
                    onRedo = onRedoAnnotation,
                    onExportAnnotatedPdf = onExportAnnotatedPdf
                )

                Spacer(modifier = Modifier.height(6.dp))
            }

            // 3. Page Context Actions Row (OCR, Extracted Text Overlay, Return to Previous Reading Position)
            if (selectedFile != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (currentPageEntity != null) {
                        val contentBadge = when {
                            currentPageEntity.hasDiagramOrImage -> "مخطط / صورة علمية"
                            currentPageEntity.ocrProcessed -> "صفحة ممسوحة OCR"
                            else -> "نص أكاديمي"
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DocumentScanner,
                                    contentDescription = contentBadge,
                                    modifier = Modifier.size(13.dp),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Text(
                                    text = contentBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }

                    AssistChip(
                        onClick = { showTextOverlay = !showTextOverlay },
                        label = {
                            Text(
                                text = if (showTextOverlay) "عرض PDF" else "النص المستخرج",
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.TextFields,
                                contentDescription = "تبديل عرض النص المستخرج",
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        modifier = Modifier.testTag("toggle_pdf_text_overlay_button")
                    )

                    AssistChip(
                        onClick = onAnalyzePageOcr,
                        enabled = !isOcrRunning,
                        label = {
                            Text(
                                text = if (isOcrRunning) "جارٍ فحص OCR..." else "تحليل بصري OCR",
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        leadingIcon = {
                            if (isOcrRunning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(13.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.DocumentScanner,
                                    contentDescription = "تحليل بصري OCR للصفحة",
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            labelColor = MaterialTheme.colorScheme.onTertiaryContainer
                        ),
                        modifier = Modifier.testTag("analyze_page_ocr_button")
                    )
                }

                // Active AI Source Highlight Banner + Return to Previous Position Pill
                AnimatedVisibility(
                    visible = activeSourceHighlight != null || previousReadingPosition != null
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .testTag("pdf_source_navigation_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (activeSourceHighlight?.anchor?.isApproximatePageOnly == true) {
                                        Icons.Default.Info
                                    } else {
                                        Icons.Default.LocationSearching
                                    },
                                    contentDescription = "Source Highlight Status",
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                                val statusText = when {
                                    activeSourceHighlight?.anchor?.isApproximatePageOnly == true ->
                                        "تم الانتقال إلى الصفحة ${activeSourceHighlight.anchor.pageNumber} (موقع تقريبي في الصفحة)"
                                    activeSourceHighlight != null ->
                                        "تم تحديد الموضع المرجعي في الصفحة ${activeSourceHighlight.anchor.pageNumber}"
                                    else ->
                                        "تم الانتقال إلى المرجع"
                                }
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (previousReadingPosition != null) {
                                    TextButton(
                                        onClick = onReturnToPreviousPosition,
                                        modifier = Modifier.testTag("pdf_return_previous_position_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Undo,
                                            contentDescription = "العودة للموضع السابق",
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "العودة للموضع السابق (ص ${previousReadingPosition.pageNumber})",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                if (activeSourceHighlight != null) {
                                    IconButton(
                                        onClick = onDismissSourceHighlight,
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "إغلاق التظليل المرجعي",
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
            }

            // 4. Main PDF Viewport (Continuous Multi-Page Native Canvas + Annotation Layer)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clipToBounds()
                    .onSizeChanged { sz ->
                        gestureState.updateViewportSize(sz.width.toFloat(), sz.height.toFloat())
                    },
                contentAlignment = Alignment.Center
            ) {
                when {
                    selectedFile == null -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.MenuBook,
                                contentDescription = "No PDF Selected",
                                modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "ارفع ملف PDF دراسياً لعرض الصفحات الأصلية وتدوين الملاحظات والشرح التفاعلي",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    showTextOverlay -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "النص المستخرج من الصفحة $currentPageNumber",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                FilledTonalButton(
                                    onClick = { showSnippetDialog = true },
                                    modifier = Modifier.testTag("open_snippet_explainer_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AutoAwesome,
                                        contentDescription = "اشرح فقرة محددة",
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("اشرح جزءاً محدداً", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                            val extractedText = currentPageEntity?.extractedText.orEmpty()
                            if (extractedText.isBlank()) {
                                Text(
                                    text = "لا يوجد نص مستخرج مباشر في هذه الصفحة (قد تكون صورة أو مخططاً). يمكنك الضغط على 'تحليل بصري OCR' أو 'اشرح هذه الصفحة'.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                SelectionContainer(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    Text(
                                        text = extractedText,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            lineHeight = 26.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        // Continuous Multi-Page PDF Document Stream
                        // Notice userScrollEnabled is ONLY true in READ mode when zoom <= 1.04f;
                        // in PEN and MARKUP modes, 1-finger gestures are dedicated to writing/markup
                        // and 2-finger pinch-to-zoom/pan is handled by pdfPageGestureRouter!
                        val allowListSingleFingerScroll by remember {
                            derivedStateOf {
                                gestureState.interactionMode == PdfInteractionMode.READ &&
                                    gestureState.zoomScale <= 1.04f
                            }
                        }

                        LazyColumn(
                            state = listState,
                            userScrollEnabled = allowListSingleFingerScroll,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = gestureState.zoomScale,
                                    scaleY = gestureState.zoomScale,
                                    translationX = gestureState.panOffsetX,
                                    translationY = gestureState.panOffsetY
                                )
                                .padding(8.dp)
                                .testTag("pdf_continuous_pages_list")
                        ) {
                            items(
                                count = safeTotalPages,
                                key = { idx -> "${selectedFile.id}_page_${idx + 1}" }
                            ) { pageIdx ->
                                val pageNum = pageIdx + 1
                                val pageAnnotations = remember(fileAnnotations, pageNum) {
                                    fileAnnotations.filter { it.pageNumber == pageNum }
                                }

                                PdfContinuousPageSurface(
                                    pdfFileId = selectedFile.id,
                                    subjectId = selectedFile.subjectId,
                                    pageNumber = pageNum,
                                    totalPages = safeTotalPages,
                                    isCurrentFocusedPage = pageNum == currentPageNumber,
                                    pdfLocalFile = pdfLocalFile,
                                    pdfPageRenderer = pdfPageRenderer,
                                    fallbackCurrentPageBitmap = if (pageNum == currentPageNumber) renderedBitmap else null,
                                    isFallbackRendering = if (pageNum == currentPageNumber) isRendering else false,
                                    gestureState = gestureState,
                                    pageAnnotations = pageAnnotations,
                                    inProgressAnnotation = inProgressAnnotation?.takeIf { it.pageNumber == pageNum },
                                    lassoSelection = lassoSelection?.takeIf { it.pageNumber == pageNum },
                                    inProgressLassoPoints = if (activePageForGesture == pageNum) inProgressLassoPoints else emptyList(),
                                    eraserCursorPoint = if (activePageForGesture == pageNum) eraserCursorPoint else null,
                                    eraserRadiusNorm = 0.028f,
                                    laserStrokes = laserStrokes.filter { it.pageNumber == pageNum },
                                    inProgressLaserPoints = if (activePageForGesture == pageNum) inProgressLaserPoints else emptyList(),
                                    inProgressMarkupRect = if (activePageForGesture == pageNum) inProgressMarkupRect else null,
                                    activeSourceHighlight = activeSourceHighlight?.takeIf { it.anchor.pageNumber == pageNum },
                                    onExpireLaserStrokes = { nowMillis ->
                                        laserStrokes.removeAll { it.isExpired(nowMillis) }
                                    },
                                    onPageActivated = { activatedPage ->
                                        activePageForGesture = activatedPage
                                        if (activatedPage != currentPageNumber) {
                                            onSelectPage(activatedPage)
                                        }
                                    },
                                    onStrokeStart = { pt ->
                                        activePageForGesture = pageNum
                                        handlePenStrokeStart(
                                            pageNumber = pageNum,
                                            subjectId = selectedFile.subjectId,
                                            pdfFileId = selectedFile.id,
                                            point = pt,
                                            activeTool = activeTool,
                                            toolSettings = activeToolSettings,
                                            eraserMode = eraserBehaviorMode,
                                            pageAnnotations = pageAnnotations,
                                            currentLasso = lassoSelection,
                                            onSetInProgressAnnotation = { inProgressAnnotation = it },
                                            inProgressPoints = inProgressPoints,
                                            inProgressLassoPoints = inProgressLassoPoints,
                                            inProgressLaserPoints = inProgressLaserPoints,
                                            onSetEraserCursor = { eraserCursorPoint = it },
                                            onSetLassoDragState = { move, resize, lastPt ->
                                                isDraggingLassoMove = move
                                                isDraggingLassoResize = resize
                                                lassoDragLastPoint = lastPt
                                            },
                                            onClearLasso = { lassoSelection = null },
                                            onDeleteAnnotations = onDeleteAnnotations,
                                            onReplaceAnnotations = onReplaceAnnotations
                                        )
                                    },
                                    onStrokeMove = { pt ->
                                        handlePenStrokeMove(
                                            pageNumber = pageNum,
                                            point = pt,
                                            activeTool = activeTool,
                                            eraserMode = eraserBehaviorMode,
                                            pageAnnotations = pageAnnotations,
                                            currentLasso = lassoSelection,
                                            isDraggingLassoMove = isDraggingLassoMove,
                                            isDraggingLassoResize = isDraggingLassoResize,
                                            lassoDragLastPoint = lassoDragLastPoint,
                                            inProgressPoints = inProgressPoints,
                                            inProgressAnnotation = inProgressAnnotation,
                                            onSetInProgressAnnotation = { inProgressAnnotation = it },
                                            inProgressLassoPoints = inProgressLassoPoints,
                                            inProgressLaserPoints = inProgressLaserPoints,
                                            onSetEraserCursor = { eraserCursorPoint = it },
                                            onUpdateLassoDragLastPoint = { lassoDragLastPoint = it },
                                            onUpdateLassoSelection = { lassoSelection = it },
                                            onDeleteAnnotations = onDeleteAnnotations,
                                            onReplaceAnnotations = onReplaceAnnotations
                                        )
                                    },
                                    onStrokeEnd = {
                                        handlePenStrokeEnd(
                                            pageNumber = pageNum,
                                            activeTool = activeTool,
                                            pageAnnotations = pageAnnotations,
                                            inProgressAnnotation = inProgressAnnotation,
                                            inProgressPoints = inProgressPoints,
                                            inProgressLassoPoints = inProgressLassoPoints,
                                            inProgressLaserPoints = inProgressLaserPoints,
                                            laserStrokes = laserStrokes,
                                            onSetInProgressAnnotation = { inProgressAnnotation = it },
                                            onSetEraserCursor = { eraserCursorPoint = null },
                                            onSetLassoSelection = { lassoSelection = it },
                                            onResetLassoDrag = {
                                                isDraggingLassoMove = false
                                                isDraggingLassoResize = false
                                                lassoDragLastPoint = null
                                            },
                                            onAddAnnotation = onAddAnnotation
                                        )
                                    },
                                    onStrokeCancel = {
                                        inProgressPoints.clear()
                                        inProgressAnnotation = null
                                        inProgressLassoPoints.clear()
                                        inProgressLaserPoints.clear()
                                        eraserCursorPoint = null
                                        isDraggingLassoMove = false
                                        isDraggingLassoResize = false
                                        lassoDragLastPoint = null
                                    },
                                    onMarkupStart = { startPt ->
                                        activePageForGesture = pageNum
                                        inProgressMarkupRect = NormalizedPdfRect(
                                            x = startPt.x,
                                            y = (startPt.y - 0.012f).coerceIn(0f, 1f),
                                            width = 0.02f,
                                            height = 0.024f
                                        )
                                    },
                                    onMarkupMove = { currPt ->
                                        val existing = inProgressMarkupRect ?: return@PdfContinuousPageSurface
                                        val minX = min(existing.x, currPt.x)
                                        val maxX = max(existing.right, currPt.x)
                                        val minY = min(existing.y, currPt.y - 0.01f)
                                        val maxY = max(existing.bottom, currPt.y + 0.01f)
                                        inProgressMarkupRect = NormalizedPdfRect(
                                            x = minX,
                                            y = minY,
                                            width = (maxX - minX).coerceAtLeast(0.02f),
                                            height = (maxY - minY).coerceAtLeast(0.02f)
                                        ).clamped()
                                    },
                                    onMarkupEnd = { startPt, endPt ->
                                        inProgressMarkupRect = null
                                        val dist = hypot(endPt.x - startPt.x, endPt.y - startPt.y)
                                        if (dist >= 0.02f) {
                                            val midY = (startPt.y + endPt.y) * 0.5f
                                            val minX = min(startPt.x, endPt.x).coerceIn(0.02f, 0.96f)
                                            val maxX = max(startPt.x, endPt.x).coerceIn(minX + 0.03f, 0.98f)
                                            val highlighterSettings = toolSettingsMap[PdfAnnotationTool.HIGHLIGHTER]
                                                ?: PenToolSettings.defaultFor(PdfAnnotationTool.HIGHLIGHTER)
                                            val isUnderline = markupSubTool == MarkupSubTool.TEXT_UNDERLINE
                                            val markupAnnotation = PdfPageAnnotation(
                                                subjectId = selectedFile.subjectId,
                                                pdfFileId = selectedFile.id,
                                                pageNumber = pageNum,
                                                tool = PdfAnnotationTool.HIGHLIGHTER,
                                                colorArgb = if (isUnderline) 0xFFD32F2FL else highlighterSettings.colorArgb,
                                                strokeWidthNormalized = if (isUnderline) 0.0045f else 0.024f,
                                                opacity = if (isUnderline) 0.92f else 0.36f,
                                                pressureSensitive = false,
                                                points = listOf(
                                                    NormalizedStrokePoint(minX, midY, 1f),
                                                    NormalizedStrokePoint(maxX, midY, 1f)
                                                ),
                                                isUnderlineMarkup = isUnderline
                                            )
                                            onAddAnnotation(markupAnnotation)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 5. Bottom Page Controls & Quick AI Explain Current Page Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = {
                            val prev = (currentPageNumber - 1).coerceAtLeast(1)
                            coroutineScope.launch {
                                programmaticScrollTarget = prev
                                runCatching { listState.animateScrollToItem(prev - 1) }
                                programmaticScrollTarget = -1
                            }
                            onPreviousPage()
                        },
                        enabled = selectedFile != null && currentPageNumber > 1,
                        modifier = Modifier.testTag("pdf_prev_page_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "الصفحة السابقة"
                        )
                    }

                    Text(
                        text = if (selectedFile != null) {
                            "صفحة $currentPageNumber من $safeTotalPages"
                        } else {
                            "0 / 0"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )

                    IconButton(
                        onClick = {
                            val next = (currentPageNumber + 1).coerceAtMost(safeTotalPages)
                            coroutineScope.launch {
                                programmaticScrollTarget = next
                                runCatching { listState.animateScrollToItem(next - 1) }
                                programmaticScrollTarget = -1
                            }
                            onNextPage()
                        },
                        enabled = selectedFile != null && currentPageNumber < safeTotalPages,
                        modifier = Modifier.testTag("pdf_next_page_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "الصفحة التالية"
                        )
                    }
                }

                FilledTonalButton(
                    onClick = onExplainThisPage,
                    enabled = selectedFile != null,
                    modifier = Modifier.testTag("explain_current_pdf_page_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = "اشرح هذه الصفحة",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("اشرح ص $currentPageNumber")
                }
            }
        }
    }

    if (showSnippetDialog) {
        AlertDialog(
            onDismissRequest = { showSnippetDialog = false },
            title = { Text("شرح جزء محدد من الصفحة $currentPageNumber") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "اكتب أو الصق الجملة أو المعادلة أو المفهوم الذي تريد من المدرس الذكي شرحه بالتفصيل من هذه الصفحة:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = selectedTextSnippet,
                        onValueChange = { selectedTextSnippet = it },
                        placeholder = { Text("مثال: القانون الثاني لنيوتن أو الفقرة الثانية...") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 100.dp)
                            .testTag("snippet_input_field")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = selectedTextSnippet.trim()
                        if (clean.isNotEmpty()) {
                            onExplainSelectedSnippet(clean)
                            selectedTextSnippet = ""
                            showSnippetDialog = false
                        }
                    },
                    enabled = selectedTextSnippet.isNotBlank(),
                    modifier = Modifier.testTag("confirm_explain_snippet_button")
                ) {
                    Text("اطلب الشرح الآن")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showSnippetDialog = false }) {
                    Text("إلغاء")
                }
            }
        )
    }
}

@Composable
private fun PdfContinuousPageSurface(
    pdfFileId: String,
    subjectId: String,
    pageNumber: Int,
    totalPages: Int,
    isCurrentFocusedPage: Boolean,
    pdfLocalFile: File?,
    pdfPageRenderer: PdfPageRenderer?,
    fallbackCurrentPageBitmap: Bitmap?,
    isFallbackRendering: Boolean,
    gestureState: PdfGestureState,
    pageAnnotations: List<PdfPageAnnotation>,
    inProgressAnnotation: PdfPageAnnotation?,
    lassoSelection: LassoSelectionState?,
    inProgressLassoPoints: List<NormalizedStrokePoint>,
    eraserCursorPoint: NormalizedStrokePoint?,
    eraserRadiusNorm: Float,
    laserStrokes: List<TemporaryLaserStroke>,
    inProgressLaserPoints: List<NormalizedStrokePoint>,
    inProgressMarkupRect: NormalizedPdfRect?,
    activeSourceHighlight: ActiveSourceHighlight?,
    onExpireLaserStrokes: (Long) -> Unit,
    onPageActivated: (Int) -> Unit,
    onStrokeStart: (NormalizedStrokePoint) -> Unit,
    onStrokeMove: (NormalizedStrokePoint) -> Unit,
    onStrokeEnd: () -> Unit,
    onStrokeCancel: () -> Unit,
    onMarkupStart: (NormalizedStrokePoint) -> Unit,
    onMarkupMove: (NormalizedStrokePoint) -> Unit,
    onMarkupEnd: (NormalizedStrokePoint, NormalizedStrokePoint) -> Unit
) {
    // Quantize zoom scale into discrete resolution buckets so small pinch changes do not thrash rendering
    val zoomBucket by remember {
        derivedStateOf {
            when {
                gestureState.zoomScale < 1.25f -> 1.0f
                gestureState.zoomScale < 1.75f -> 1.5f
                gestureState.zoomScale < 2.35f -> 2.0f
                else -> 2.6f
            }
        }
    }

    val pageBitmap by produceState<Bitmap?>(
        initialValue = pdfLocalFile?.let { file ->
            pdfPageRenderer?.getCachedPageBitmap(file, pageNumber, 1080, zoomBucket)
        } ?: fallbackCurrentPageBitmap,
        key1 = pdfFileId,
        key2 = pageNumber,
        key3 = zoomBucket
    ) {
        val file = pdfLocalFile
        val renderer = pdfPageRenderer
        if (file != null && renderer != null && file.exists()) {
            // Show best cached bitmap immediately if available while high-res bucket renders
            val cached = renderer.getCachedPageBitmap(file, pageNumber, 1080, zoomBucket)
            if (cached != null) {
                value = cached
            }
            if (zoomBucket > 1.0f) {
                // Debounce high-res re-render slightly during active pinch zoom
                delay(90L)
            }
            val rendered = renderer.renderPageToBitmap(
                file = file,
                pageNumber = pageNumber,
                maxDimension = 1080,
                zoomScale = zoomBucket
            )
            if (rendered != null) {
                value = rendered
            }
            if (isCurrentFocusedPage) {
                renderer.prefetchNearbyPages(
                    file = file,
                    centerPageNumber = pageNumber,
                    totalPages = totalPages,
                    baseDimension = 1080,
                    radius = 1
                )
            }
        } else {
            value = fallbackCurrentPageBitmap
        }
    }

    val displayBitmap = pageBitmap ?: fallbackCurrentPageBitmap
    val aspectRatio = remember(displayBitmap) {
        if (displayBitmap != null && displayBitmap.height > 0) {
            (displayBitmap.width.toFloat() / displayBitmap.height.toFloat()).coerceIn(0.45f, 2.2f)
        } else {
            0.707f // Standard A4 portrait aspect ratio
        }
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color.White,
        shadowElevation = if (isCurrentFocusedPage) 4.dp else 1.dp,
        border = androidx.compose.foundation.BorderStroke(
            width = if (isCurrentFocusedPage) 1.5.dp else 0.5.dp,
            color = if (isCurrentFocusedPage) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .pdfPageGestureRouter(
                gestureState = gestureState,
                pageNumber = pageNumber,
                onPageActivated = onPageActivated,
                onStrokeStart = onStrokeStart,
                onStrokeMove = onStrokeMove,
                onStrokeEnd = onStrokeEnd,
                onStrokeCancel = onStrokeCancel,
                onMarkupStart = onMarkupStart,
                onMarkupMove = onMarkupMove,
                onMarkupEnd = onMarkupEnd
            )
            .testTag("pdf_page_surface_$pageNumber")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (displayBitmap != null && !displayBitmap.isRecycled) {
                Image(
                    bitmap = displayBitmap.asImageBitmap(),
                    contentDescription = "صفحة PDF رقم $pageNumber",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (isFallbackRendering || pdfLocalFile != null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "صفحة $pageNumber...",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.DarkGray
                        )
                    }
                }
            }

            // Synchronized Vector Annotation & Source Highlight Layer
            PdfAnnotationLayer(
                pageNumber = pageNumber,
                savedAnnotations = pageAnnotations,
                inProgressAnnotation = inProgressAnnotation,
                lassoSelection = lassoSelection,
                inProgressLassoPoints = inProgressLassoPoints,
                eraserCursorPoint = eraserCursorPoint,
                eraserRadiusNorm = eraserRadiusNorm,
                laserStrokes = laserStrokes,
                inProgressLaserPoints = inProgressLaserPoints,
                inProgressMarkupRect = inProgressMarkupRect,
                activeSourceHighlight = activeSourceHighlight,
                onExpireLaserStrokes = onExpireLaserStrokes,
                modifier = Modifier.fillMaxSize()
            )

            // Subtle Page Number Corner Badge
            Surface(
                shape = RoundedCornerShape(bottomStart = 8.dp),
                color = Color.Black.copy(alpha = 0.52f),
                modifier = Modifier.align(Alignment.TopEnd)
            ) {
                Text(
                    text = "$pageNumber / $totalPages",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

private fun handlePenStrokeStart(
    pageNumber: Int,
    subjectId: String,
    pdfFileId: String,
    point: NormalizedStrokePoint,
    activeTool: PdfAnnotationTool,
    toolSettings: PenToolSettings,
    eraserMode: EraserBehaviorMode,
    pageAnnotations: List<PdfPageAnnotation>,
    currentLasso: LassoSelectionState?,
    onSetInProgressAnnotation: (PdfPageAnnotation?) -> Unit,
    inProgressPoints: MutableList<NormalizedStrokePoint>,
    inProgressLassoPoints: MutableList<NormalizedStrokePoint>,
    inProgressLaserPoints: MutableList<NormalizedStrokePoint>,
    onSetEraserCursor: (NormalizedStrokePoint?) -> Unit,
    onSetLassoDragState: (Boolean, Boolean, NormalizedStrokePoint?) -> Unit,
    onClearLasso: () -> Unit,
    onDeleteAnnotations: (List<PdfPageAnnotation>) -> Unit,
    onReplaceAnnotations: (List<PdfPageAnnotation>, List<PdfPageAnnotation>) -> Unit
) {
    when {
        activeTool.isDrawingTool -> {
            onClearLasso()
            inProgressPoints.clear()
            inProgressPoints.add(point)
            val normWidth = (toolSettings.strokeWidthDp / 420f).coerceIn(0.0018f, 0.065f)
            onSetInProgressAnnotation(
                PdfPageAnnotation(
                    subjectId = subjectId,
                    pdfFileId = pdfFileId,
                    pageNumber = pageNumber,
                    tool = activeTool,
                    colorArgb = toolSettings.colorArgb,
                    strokeWidthNormalized = normWidth,
                    opacity = toolSettings.opacity,
                    pressureSensitive = toolSettings.pressureSensitive,
                    points = inProgressPoints.toList()
                )
            )
        }

        activeTool == PdfAnnotationTool.ERASER -> {
            onClearLasso()
            onSetEraserCursor(point)
            applyEraserAtPoint(
                point = point,
                eraserRadiusNorm = 0.028f,
                eraserMode = eraserMode,
                pageAnnotations = pageAnnotations,
                onDeleteAnnotations = onDeleteAnnotations,
                onReplaceAnnotations = onReplaceAnnotations
            )
        }

        activeTool == PdfAnnotationTool.LASSO -> {
            val activeSel = currentLasso?.takeIf { it.pageNumber == pageNumber }
            val bounds = activeSel?.selectionBounds
            if (activeSel != null && bounds != null) {
                // Check if user touched bottom-right resize handle
                val handleDist = hypot(point.x - bounds.right, point.y - bounds.bottom)
                if (handleDist <= 0.055f) {
                    onSetLassoDragState(false, true, point)
                    return
                }
                // Check if user touched inside selection box to move selected annotations
                val expanded = NormalizedPdfRect(
                    x = (bounds.x - 0.02f).coerceAtLeast(0f),
                    y = (bounds.y - 0.02f).coerceAtLeast(0f),
                    width = (bounds.width + 0.04f).coerceAtMost(1f),
                    height = (bounds.height + 0.04f).coerceAtMost(1f)
                )
                if (expanded.contains(point.x, point.y)) {
                    onSetLassoDragState(true, false, point)
                    return
                }
            }
            // Start a new freeform lasso polygon
            onClearLasso()
            onSetLassoDragState(false, false, null)
            inProgressLassoPoints.clear()
            inProgressLassoPoints.add(point)
        }

        activeTool == PdfAnnotationTool.LASER_POINTER -> {
            onClearLasso()
            inProgressLaserPoints.clear()
            inProgressLaserPoints.add(point)
        }
    }
}

private fun handlePenStrokeMove(
    pageNumber: Int,
    point: NormalizedStrokePoint,
    activeTool: PdfAnnotationTool,
    eraserMode: EraserBehaviorMode,
    pageAnnotations: List<PdfPageAnnotation>,
    currentLasso: LassoSelectionState?,
    isDraggingLassoMove: Boolean,
    isDraggingLassoResize: Boolean,
    lassoDragLastPoint: NormalizedStrokePoint?,
    inProgressPoints: MutableList<NormalizedStrokePoint>,
    inProgressAnnotation: PdfPageAnnotation?,
    onSetInProgressAnnotation: (PdfPageAnnotation?) -> Unit,
    inProgressLassoPoints: MutableList<NormalizedStrokePoint>,
    inProgressLaserPoints: MutableList<NormalizedStrokePoint>,
    onSetEraserCursor: (NormalizedStrokePoint?) -> Unit,
    onUpdateLassoDragLastPoint: (NormalizedStrokePoint) -> Unit,
    onUpdateLassoSelection: (LassoSelectionState) -> Unit,
    onDeleteAnnotations: (List<PdfPageAnnotation>) -> Unit,
    onReplaceAnnotations: (List<PdfPageAnnotation>, List<PdfPageAnnotation>) -> Unit
) {
    when {
        activeTool.isDrawingTool -> {
            val last = inProgressPoints.lastOrNull()
            if (last == null || hypot(point.x - last.x, point.y - last.y) >= 0.0015f) {
                inProgressPoints.add(point)
                if (inProgressAnnotation != null) {
                    onSetInProgressAnnotation(
                        inProgressAnnotation.copy(points = inProgressPoints.toList())
                    )
                }
            }
        }

        activeTool == PdfAnnotationTool.ERASER -> {
            onSetEraserCursor(point)
            applyEraserAtPoint(
                point = point,
                eraserRadiusNorm = 0.028f,
                eraserMode = eraserMode,
                pageAnnotations = pageAnnotations,
                onDeleteAnnotations = onDeleteAnnotations,
                onReplaceAnnotations = onReplaceAnnotations
            )
        }

        activeTool == PdfAnnotationTool.LASSO -> {
            val activeSel = currentLasso?.takeIf { it.pageNumber == pageNumber }
            val lastPt = lassoDragLastPoint
            if (activeSel != null && lastPt != null && (isDraggingLassoMove || isDraggingLassoResize)) {
                val dx = point.x - lastPt.x
                val dy = point.y - lastPt.y
                if (abs(dx) < 0.002f && abs(dy) < 0.002f) return

                val selectedOld = pageAnnotations.filter { it.id in activeSel.selectedAnnotationIds }
                if (selectedOld.isEmpty()) return

                if (isDraggingLassoMove) {
                    val moved = selectedOld.map { it.translated(dx, dy) }
                    onReplaceAnnotations(selectedOld, moved)
                    val newBounds = NormalizedPdfRect.unionAll(moved.map { it.boundingBox })
                    onUpdateLassoSelection(activeSel.copy(selectionBounds = newBounds))
                    onUpdateLassoDragLastPoint(point)
                } else if (isDraggingLassoResize) {
                    val bounds = activeSel.selectionBounds ?: return
                    val oldW = bounds.width.coerceAtLeast(0.02f)
                    val oldH = bounds.height.coerceAtLeast(0.02f)
                    val scaleX = ((oldW + dx) / oldW).coerceIn(0.6f, 1.6f)
                    val scaleY = ((oldH + dy) / oldH).coerceIn(0.6f, 1.6f)
                    val pivot = NormalizedPdfRect(bounds.x, bounds.y, 0.01f, 0.01f)
                    val resized = selectedOld.map { it.scaled(pivot, scaleX, scaleY) }
                    onReplaceAnnotations(selectedOld, resized)
                    val newBounds = NormalizedPdfRect.unionAll(resized.map { it.boundingBox })
                    onUpdateLassoSelection(activeSel.copy(selectionBounds = newBounds))
                    onUpdateLassoDragLastPoint(point)
                }
            } else {
                val last = inProgressLassoPoints.lastOrNull()
                if (last == null || hypot(point.x - last.x, point.y - last.y) >= 0.003f) {
                    inProgressLassoPoints.add(point)
                }
            }
        }

        activeTool == PdfAnnotationTool.LASER_POINTER -> {
            val last = inProgressLaserPoints.lastOrNull()
            if (last == null || hypot(point.x - last.x, point.y - last.y) >= 0.002f) {
                inProgressLaserPoints.add(point)
            }
        }
    }
}

private fun handlePenStrokeEnd(
    pageNumber: Int,
    activeTool: PdfAnnotationTool,
    pageAnnotations: List<PdfPageAnnotation>,
    inProgressAnnotation: PdfPageAnnotation?,
    inProgressPoints: MutableList<NormalizedStrokePoint>,
    inProgressLassoPoints: MutableList<NormalizedStrokePoint>,
    inProgressLaserPoints: MutableList<NormalizedStrokePoint>,
    laserStrokes: MutableList<TemporaryLaserStroke>,
    onSetInProgressAnnotation: (PdfPageAnnotation?) -> Unit,
    onSetEraserCursor: () -> Unit,
    onSetLassoSelection: (LassoSelectionState?) -> Unit,
    onResetLassoDrag: () -> Unit,
    onAddAnnotation: (PdfPageAnnotation) -> Unit
) {
    when {
        activeTool.isDrawingTool -> {
            val completed = inProgressAnnotation
            inProgressPoints.clear()
            onSetInProgressAnnotation(null)
            if (completed != null && completed.points.isNotEmpty()) {
                onAddAnnotation(completed)
            }
        }

        activeTool == PdfAnnotationTool.ERASER -> {
            onSetEraserCursor()
        }

        activeTool == PdfAnnotationTool.LASSO -> {
            onResetLassoDrag()
            if (inProgressLassoPoints.size >= 3) {
                val polygon = inProgressLassoPoints.toList()
                val matching = pageAnnotations.filter { ann ->
                    PdfAnnotationGeometry.isAnnotationSelectedByLasso(ann, polygon)
                }
                if (matching.isNotEmpty()) {
                    val unionBounds = NormalizedPdfRect.unionAll(matching.map { it.boundingBox })
                    onSetLassoSelection(
                        LassoSelectionState(
                            pageNumber = pageNumber,
                            lassoPolygon = polygon,
                            selectedAnnotationIds = matching.map { it.id }.toSet(),
                            selectionBounds = unionBounds
                        )
                    )
                }
            }
            inProgressLassoPoints.clear()
        }

        activeTool == PdfAnnotationTool.LASER_POINTER -> {
            if (inProgressLaserPoints.isNotEmpty()) {
                laserStrokes.add(
                    TemporaryLaserStroke(
                        pageNumber = pageNumber,
                        points = inProgressLaserPoints.toList(),
                        finishedAtMillis = System.currentTimeMillis()
                    )
                )
            }
            inProgressLaserPoints.clear()
        }
    }
}

private fun applyEraserAtPoint(
    point: NormalizedStrokePoint,
    eraserRadiusNorm: Float,
    eraserMode: EraserBehaviorMode,
    pageAnnotations: List<PdfPageAnnotation>,
    onDeleteAnnotations: (List<PdfPageAnnotation>) -> Unit,
    onReplaceAnnotations: (List<PdfPageAnnotation>, List<PdfPageAnnotation>) -> Unit
) {
    val hitAnnotations = pageAnnotations.filter { ann ->
        PdfAnnotationGeometry.hitTestStroke(
            annotation = ann,
            testX = point.x,
            testY = point.y,
            radiusNorm = eraserRadiusNorm
        )
    }
    if (hitAnnotations.isEmpty()) return

    when (eraserMode) {
        EraserBehaviorMode.WHOLE_STROKE -> {
            onDeleteAnnotations(hitAnnotations)
        }
        EraserBehaviorMode.PARTIAL_SPLIT -> {
            val replacements = mutableListOf<PdfPageAnnotation>()
            for (hit in hitAnnotations) {
                val remainders = PdfAnnotationGeometry.erasePartially(
                    annotation = hit,
                    eraserX = point.x,
                    eraserY = point.y,
                    eraserRadiusNorm = eraserRadiusNorm
                )
                replacements.addAll(remainders)
            }
            onReplaceAnnotations(hitAnnotations, replacements)
        }
    }
}
