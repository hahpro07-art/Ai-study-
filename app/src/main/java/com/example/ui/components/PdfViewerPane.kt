package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.LocationSearching
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.example.core.AppLanguage
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.PdfReadingPositionEntity
import com.example.domain.pdf.ActiveSourceHighlight
import com.example.domain.pdf.CustomPenPreset
import com.example.domain.pdf.EraserBehaviorMode
import com.example.domain.pdf.HandwritingToolSettings
import com.example.domain.pdf.LassoSelectionState
import com.example.domain.pdf.PageViewportRect
import com.example.domain.pdf.MarkupSubTool
import com.example.domain.pdf.NormalizedStrokePoint
import com.example.domain.pdf.PdfAnnotationGeometry
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfFloatingCorner
import com.example.domain.pdf.PdfInteractionMode
import com.example.domain.pdf.PdfNavigationUndoEntry
import com.example.domain.pdf.PdfPageAnnotation
import com.example.domain.pdf.PdfPageRenderer
import com.example.domain.pdf.PdfPageTextLayout
import com.example.domain.pdf.PdfSelectionAiAction
import com.example.domain.pdf.PdfSelectionScope
import com.example.domain.pdf.PdfSourceNavigator
import com.example.domain.pdf.PdfTextSelectionEngine
import com.example.domain.pdf.PdfTextSelectionRange
import com.example.domain.pdf.PdfZoomAnchorMath
import com.example.domain.pdf.PenToolSettings
import com.example.domain.pdf.ShapeToolKind
import com.example.domain.pdf.StylusHardwareEventBus
import com.example.domain.pdf.StylusHardwareTrigger
import com.example.domain.pdf.StylusShortcutAction
import com.example.domain.pdf.TemporaryLaserStroke
import com.example.domain.pdf.VisiblePageSnapshot
import com.example.domain.rag.NormalizedPdfRect
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Professional Tablet-First Native PDF Document Viewer & Annotation Canvas.
 *
 * Upgraded Architecture:
 * 1. Non-Clipping True-Layout Zoom:
 *    - Pages inside `LazyColumn` scale their actual layout width & height cleanly with `zoomScale`
 *      (never scaling the `LazyColumn` container itself via `graphicsLayer`), guaranteeing 0% clipping
 *      vertically or horizontally across 100%–350% zoom.
 *    - Viewport-level multi-touch pinch-to-zoom & 2-finger pan runs in unscaled viewport coordinates
 *      with focal-point anchoring and stylus palm rejection.
 * 2. Zero-Stutter 120Hz Handwriting:
 *    - Uses `PdfLiveDrawingState` (draw-phase invalidation only) + `rememberUpdatedState` gesture
 *      routing + coalesced historical touch sampling so writing with finger or stylus never stutters,
 *      restarts, or drops segments.
 * 3. Precision AI Source Navigation:
 *    - Waits for target PDF match, applies comfortable zoom, scrolls the exact vertical `box.centerY`
 *      into the center of the viewport via `listState.animateScrollToItem(idx, scrollOffsetPx)`,
 *      and horizontally centers `box.centerX` with zero clipping.
 */
@Composable
fun PdfViewerPane(
    selectedFile: PdfFileEntity?,
    currentPageNumber: Int,
    explicitPageNavNonce: Long = 0L,
    totalPages: Int,
    currentPageEntity: PdfPageEntity?,
    renderedBitmap: Bitmap?,
    isRendering: Boolean,
    isOcrRunning: Boolean = false,
    language: AppLanguage = AppLanguage.AR,
    pdfLocalFile: File? = null,
    pdfPageRenderer: PdfPageRenderer? = null,
    allDocumentPages: List<PdfPageEntity> = emptyList(),
    fileAnnotations: List<PdfPageAnnotation> = emptyList(),
    toolSettingsMap: Map<PdfAnnotationTool, PenToolSettings> = emptyMap(),
    handwritingSettings: HandwritingToolSettings = HandwritingToolSettings(),
    canUndoAnnotation: Boolean = false,
    canRedoAnnotation: Boolean = false,
    isExportingAnnotatedPdf: Boolean = false,
    activeSourceHighlight: ActiveSourceHighlight? = null,
    previousReadingPosition: PdfNavigationUndoEntry? = null,
    activeReadingPosition: PdfReadingPositionEntity? = null,
    readingPositionRestoreNonce: Long = 0L,
    selectionAiAction: PdfSelectionAiAction? = null,
    selectionAiSelectedText: String = "",
    selectionAiPageNumber: Int = 1,
    selectionAiResult: String = "",
    isRunningSelectionAi: Boolean = false,
    selectionAiError: String? = null,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onSelectPage: (Int) -> Unit = {},
    onVisiblePageScrolled: (Int) -> Unit = onSelectPage,
    onReadingViewportChanged: (
        documentId: String,
        subjectId: String,
        pageNumber: Int,
        visiblePageNumber: Int,
        scrollOffsetPx: Int,
        scrollOffsetFraction: Float,
        horizontalOffsetPx: Int,
        zoomScale: Float,
        immediate: Boolean
    ) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onFlushReadingPositions: () -> Unit = {},
    onExplainThisPage: () -> Unit,
    onCompareSelectedSnippet: (selectedText: String, fileName: String, pageNumber: Int) -> Unit = { _, _, _ -> },
    onExplainSelectedSnippet: (String) -> Unit,
    onAnalyzePageOcr: () -> Unit = {},
    onAddAnnotation: (PdfPageAnnotation) -> Unit = {},
    onUpdateAnnotation: (PdfPageAnnotation) -> Unit = {},
    onDeleteAnnotations: (List<PdfPageAnnotation>) -> Unit = {},
    onReplaceAnnotations: (List<PdfPageAnnotation>, List<PdfPageAnnotation>) -> Unit = { _, _ -> },
    onClearPageAnnotations: (Int) -> Unit = {},
    onUpdateToolSettings: (PenToolSettings) -> Unit = {},
    onUpdateHandwritingSettings: (HandwritingToolSettings) -> Unit = {},
    onUndoAnnotation: () -> Unit = {},
    onRedoAnnotation: () -> Unit = {},
    onRunSelectionAiAction: (PdfSelectionAiAction, String, Int, String) -> Unit = { _, _, _, _ -> },
    onDismissSelectionAiResult: () -> Unit = {},
    onSaveExtractedSelectionNote: (String, Int, String) -> Unit = { _, _, _ -> },
    onExportAnnotatedPdf: () -> Unit = {},
    onDismissSourceHighlight: () -> Unit = {},
    onReturnToPreviousPosition: () -> Unit = {},
    customPenPresets: List<CustomPenPreset> = CustomPenPreset.defaultPresets(),
    favoritePenColors: List<Long> = emptyList(),
    isFullscreen: Boolean = false,
    onToggleFullscreen: (() -> Unit)? = null,
    onSaveCustomPenPreset: (CustomPenPreset) -> Unit = {},
    onDeleteCustomPenPreset: (String) -> Unit = {},
    onToggleFavoritePenColor: (Long) -> Unit = {},
    penFloatingCorner: PdfFloatingCorner = PdfFloatingCorner.BOTTOM_RIGHT,
    undoRedoFloatingCorner: PdfFloatingCorner = PdfFloatingCorner.BOTTOM_LEFT,
    onPenFloatingCornerChanged: (PdfFloatingCorner) -> Unit = {},
    onUndoRedoFloatingCornerChanged: (PdfFloatingCorner) -> Unit = {},
    isSplitResizing: Boolean = false,
    onProgrammaticNavigationSettled: (Long) -> Unit = {},
    onLayoutResizeAnchorLock: (Boolean) -> Unit = {},
    onStylusWritingStateChanged: (Boolean) -> Unit = {},
    missingKnowledgeBasePages: List<Int> = emptyList(),
    isAddingPagesToKnowledgeBase: Boolean = false,
    onAddPagesToKnowledgeBase: ((pageNumbers: List<Int>, generateExplanation: Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val isAr = language == AppLanguage.AR
    var showTextOverlay by remember { mutableStateOf(false) }
    var selectedTextSnippet by remember { mutableStateOf("") }
    var showSnippetDialog by remember { mutableStateOf(false) }
    var showToolsOverflowMenu by remember { mutableStateOf(false) }
    var showStylusSettingsDialog by remember { mutableStateOf(false) }
    var showAddToKbDialog by remember { mutableStateOf(false) }
    var showToolSettingsPopover by remember { mutableStateOf(false) }
    var showBeautifyPopover by remember { mutableStateOf(false) }
    var showPenStripExpanded by remember { mutableStateOf(true) }
    var showAddTextNoteDialog by remember { mutableStateOf(false) }
    var textNoteDraft by remember { mutableStateOf("") }
    var floatingToolbarOffsetX by remember { mutableFloatStateOf(0f) }
    var floatingToolbarOffsetY by remember { mutableFloatStateOf(0f) }
    var localPenCorner by remember { mutableStateOf(penFloatingCorner) }
    var localUndoRedoCorner by remember { mutableStateOf(undoRedoFloatingCorner) }
    LaunchedEffect(penFloatingCorner) { localPenCorner = penFloatingCorner }
    LaunchedEffect(undoRedoFloatingCorner) { localUndoRedoCorner = undoRedoFloatingCorner }
    var stylusToastMessage by remember { mutableStateOf<String?>(null) }

    // Interactive Text Selection, Sticky Note & Annotation Editor state (strictly isolated per file!)
    val loadedPageLayouts = remember(selectedFile?.id) {
        androidx.compose.runtime.mutableStateMapOf<Int, PdfPageTextLayout>()
    }
    var activeSelection by remember(selectedFile?.id) { mutableStateOf<PdfTextSelectionRange?>(null) }
    var selectionAnchorWordIdx by remember(selectedFile?.id) { mutableIntStateOf(-1) }
    var handleDragPivotWordIdx by remember(selectedFile?.id) { mutableIntStateOf(-1) }
    var editingAnnotation by remember { mutableStateOf<PdfPageAnnotation?>(null) }
    var pendingStickyNoteAnchor by remember { mutableStateOf<Triple<Int, NormalizedStrokePoint, String>?>(null) }
    var showInDocSearchDialog by remember { mutableStateOf(false) }
    var inDocSearchInitialQuery by remember { mutableStateOf("") }
    var isRestoringReadingPosition by remember(selectedFile?.id) {
        mutableStateOf(activeReadingPosition != null && readingPositionRestoreNonce > 0L)
    }
    var lastRestoredReadingNonce by remember { mutableLongStateOf(-1L) }

    // Resolve local PDF binary resiliently across symlinks, relative paths, and on-demand Cloud Backup recovery
    var recoveredLocalFile by remember(selectedFile?.id, selectedFile?.localPath, pdfLocalFile?.absolutePath) {
        mutableStateOf(pdfLocalFile)
    }
    var isRecoveringPdfFromCloud by remember(selectedFile?.id) { mutableStateOf(false) }

    LaunchedEffect(selectedFile?.id, selectedFile?.localPath, pdfLocalFile?.absolutePath) {
        val currentFileEntity = selectedFile ?: return@LaunchedEffect
        val resolvedNow = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            pdfLocalFile?.takeIf { it.exists() && it.length() > 0L }
                ?: com.example.data.local.PdfStorageManager.resolveLocalPdfFile(context, currentFileEntity)
                    ?.takeIf { it.exists() && it.length() > 0L }
        }
        if (resolvedNow != null) {
            recoveredLocalFile = resolvedNow
            isRecoveringPdfFromCloud = false
        } else {
            isRecoveringPdfFromCloud = true
            val cloudRecovered = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    com.example.data.backup.ScholarAIBackupManager.getInstance(context)
                        .recoverMissingPdfFileFromCloudIfPossible(currentFileEntity)
                }.getOrNull()?.takeIf { it.exists() && it.length() > 0L }
            }
            if (cloudRecovered != null) {
                recoveredLocalFile = cloudRecovered
            }
            isRecoveringPdfFromCloud = false
        }
    }

    val effectivePdfLocalFile = recoveredLocalFile ?: pdfLocalFile

    val pagesByNumber = remember(allDocumentPages, currentPageEntity) {
        val map = allDocumentPages.associateBy { it.pageNumber }.toMutableMap()
        if (currentPageEntity != null) {
            map[currentPageEntity.pageNumber] = currentPageEntity
        }
        map
    }

    // Gesture, Drawing & Document-Scoped LRU Ink Cache State
    val gestureState = rememberPdfGestureState(initialMode = PdfInteractionMode.READ)
    val liveDrawingState = rememberPdfLiveDrawingState()
    val bakedInkCachePool = rememberDocumentBakedInkCachePool(selectedFile?.id.orEmpty())

    var activeTool by remember { mutableStateOf(PdfAnnotationTool.FOUNTAIN_PEN) }
    var previousTool by remember { mutableStateOf(PdfAnnotationTool.FOUNTAIN_PEN) }
    var activeShapeKind by remember { mutableStateOf(ShapeToolKind.AUTO) }
    var hardwareEraserOverride by remember { mutableStateOf(false) }
    val syncHardwareEraserOverride = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    var eraserBehaviorMode by remember { mutableStateOf(EraserBehaviorMode.PARTIAL_SPLIT) }
    var markupSubTool by remember { mutableStateOf(MarkupSubTool.TEXT_HIGHLIGHT) }
    var lastTinyDotAddedAtMs by remember { mutableLongStateOf(0L) }
    var lastStylusTriggerType by remember { mutableStateOf<StylusHardwareTrigger?>(null) }
    var lastStylusTriggerAtMs by remember { mutableLongStateOf(0L) }
    var lastUndoActionAtMs by remember { mutableLongStateOf(0L) }
    var lastRedoActionAtMs by remember { mutableLongStateOf(0L) }

    // Keep liveDrawingState synced with active shape mode & clear optimistic buffer when switching PDFs
    LaunchedEffect(activeShapeKind) {
        liveDrawingState.activeShapeKind = activeShapeKind
    }
    LaunchedEffect(selectedFile?.id) {
        liveDrawingState.clearOptimisticBufferForDocument()
        syncHardwareEraserOverride.set(false)
        hardwareEraserOverride = false
        gestureState.isSelectingTextOrHandle = false
    }
    LaunchedEffect(activeSelection) {
        if (activeSelection == null) {
            gestureState.isSelectingTextOrHandle = false
        }
    }

    val effectiveTool = if (hardwareEraserOverride) PdfAnnotationTool.ERASER else activeTool

    val activeToolSettings = remember(activeTool, toolSettingsMap) {
        toolSettingsMap[activeTool] ?: PenToolSettings.defaultFor(activeTool)
    }

    // Lasso persistent selection + Copy/Paste clipboard
    var lassoSelection by remember { mutableStateOf<LassoSelectionState?>(null) }
    var lassoClipboard by remember { mutableStateOf<List<PdfPageAnnotation>>(emptyList()) }
    var isDraggingLassoMove by remember { mutableStateOf(false) }
    var isDraggingLassoResize by remember { mutableStateOf(false) }
    var lassoDragLastPoint by remember { mutableStateOf<NormalizedStrokePoint?>(null) }

    // Temporary glowing laser trails (never persisted to Room)
    val laserStrokes = remember { mutableStateListOf<TemporaryLaserStroke>() }

    // Track real rendered aspect ratio per page so precision source scrolling hits the exact pixel Y
    val pageAspectRatios = remember(selectedFile?.id) { mutableMapOf<Int, Float>() }
    val onAspectRatioMeasuredCallback = remember(selectedFile?.id) {
        { pageNum: Int, ratio: Float ->
            pageAspectRatios[pageNum] = ratio
        }
    }

    // Continuous multi-page list state
    val safeTotalPages = totalPages.coerceAtLeast(1)
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (currentPageNumber - 1).coerceIn(0, (safeTotalPages - 1).coerceAtLeast(0))
    )
    val coroutineScope = rememberCoroutineScope()
    var programmaticScrollTarget by remember { mutableIntStateOf(-1) }
    var lastHandledHighlightEventId by remember { mutableLongStateOf(-1L) }
    var layoutAnchorSuppressUntilMs by remember { mutableLongStateOf(0L) }
    var lastAnchoredViewportWidthPx by remember(selectedFile?.id) { mutableFloatStateOf(0f) }

    // Auto-hide Stylus shortcut feedback pill after 1.6s
    LaunchedEffect(stylusToastMessage) {
        if (stylusToastMessage != null) {
            delay(1600L)
            stylusToastMessage = null
        }
    }

    val performSingleUndo: () -> Unit = {
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastUndoActionAtMs >= 140L) {
            lastUndoActionAtMs = nowMs
            liveDrawingState.cancelAllActive()
            liveDrawingState.clearOptimisticBufferForDocument()
            lassoSelection = null
            onUndoAnnotation()
        }
    }
    val performSingleRedo: () -> Unit = {
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastRedoActionAtMs >= 140L) {
            lastRedoActionAtMs = nowMs
            liveDrawingState.cancelAllActive()
            liveDrawingState.clearOptimisticBufferForDocument()
            lassoSelection = null
            onRedoAnnotation()
        }
    }

    // Execute user-configured Stylus Shortcut Action (Double Tap, Barrel Button, Long Press, Swipe)
    val executeStylusTrigger: (StylusHardwareTrigger) -> Unit = { trigger ->
        val nowMs = System.currentTimeMillis()
        // Deduplicate duplicate hardware dispatches (e.g., Activity MotionEvent + Compose pointerInput)
        val isDuplicateHardwareDispatch =
            lastStylusTriggerType == trigger && (nowMs - lastStylusTriggerAtMs) in 0L..320L
        if (!isDuplicateHardwareDispatch) {
            lastStylusTriggerType = trigger
            lastStylusTriggerAtMs = nowMs
            val action = handwritingSettings.actionForTrigger(trigger)
            if (action != StylusShortcutAction.NONE) {
                // If an on-canvas double-tap left a stray 1-2 point dot < 480ms ago for a NON-undo/redo
                // shortcut (e.g. toggling eraser), remove that stray dot cleanly without double-undoing!
                if (action != StylusShortcutAction.UNDO &&
                    action != StylusShortcutAction.REDO &&
                    trigger == StylusHardwareTrigger.DOUBLE_TAP &&
                    nowMs - lastTinyDotAddedAtMs in 1..480L
                ) {
                    lastTinyDotAddedAtMs = 0L
                    performSingleUndo()
                }

                when (action) {
                    StylusShortcutAction.NONE -> Unit
                    StylusShortcutAction.UNDO -> {
                        lastTinyDotAddedAtMs = 0L
                        performSingleUndo()
                        stylusToastMessage = if (isAr) "تراجع (Undo)" else "Undo"
                    }
                    StylusShortcutAction.REDO -> {
                        performSingleRedo()
                        stylusToastMessage = if (isAr) "إعادة (Redo)" else "Redo"
                    }
                StylusShortcutAction.TOGGLE_ERASER -> {
                    if (gestureState.interactionMode != PdfInteractionMode.PEN) {
                        gestureState.interactionMode = PdfInteractionMode.PEN
                        showPenStripExpanded = true
                    }
                    liveDrawingState.cancelAllActive()
                    val currentlyErasing = hardwareEraserOverride ||
                        syncHardwareEraserOverride.get() ||
                        activeTool == PdfAnnotationTool.ERASER
                    syncHardwareEraserOverride.set(false)
                    hardwareEraserOverride = false
                    if (currentlyErasing) {
                        val restore = previousTool.takeIf { it != PdfAnnotationTool.ERASER }
                            ?: PdfAnnotationTool.FOUNTAIN_PEN
                        activeTool = restore
                        liveDrawingState.hoverIsEraser = false
                        liveDrawingState.invalidatePage(liveDrawingState.hoverPageNumber)
                        stylusToastMessage = if (isAr) "القلم: ${restore.titleAr}" else restore.titleEn
                    } else {
                        previousTool = activeTool
                        activeTool = PdfAnnotationTool.ERASER
                        lassoSelection = null
                        liveDrawingState.hoverIsEraser = true
                        liveDrawingState.invalidatePage(liveDrawingState.hoverPageNumber)
                        stylusToastMessage = if (isAr) "الممحاة (Eraser)" else "Eraser"
                    }
                }
                StylusShortcutAction.SWITCH_HIGHLIGHTER -> {
                    gestureState.interactionMode = PdfInteractionMode.PEN
                    syncHardwareEraserOverride.set(false)
                    hardwareEraserOverride = false
                    if (activeTool != PdfAnnotationTool.HIGHLIGHTER) previousTool = activeTool
                    activeTool = PdfAnnotationTool.HIGHLIGHTER
                    lassoSelection = null
                    stylusToastMessage = if (isAr) "المظلّل (Highlighter)" else "Highlighter"
                }
                StylusShortcutAction.SWITCH_LASSO -> {
                    gestureState.interactionMode = PdfInteractionMode.PEN
                    syncHardwareEraserOverride.set(false)
                    hardwareEraserOverride = false
                    if (activeTool != PdfAnnotationTool.LASSO) previousTool = activeTool
                    activeTool = PdfAnnotationTool.LASSO
                    stylusToastMessage = if (isAr) "التحديد الحر (Lasso)" else "Lasso"
                }
                StylusShortcutAction.SWITCH_LASER -> {
                    gestureState.interactionMode = PdfInteractionMode.PEN
                    syncHardwareEraserOverride.set(false)
                    hardwareEraserOverride = false
                    if (activeTool != PdfAnnotationTool.LASER_POINTER) previousTool = activeTool
                    activeTool = PdfAnnotationTool.LASER_POINTER
                    lassoSelection = null
                    stylusToastMessage = if (isAr) "مؤشر الليزر" else "Laser Pointer"
                }
                StylusShortcutAction.TOGGLE_READ_PEN -> {
                    val nextMode = if (gestureState.interactionMode == PdfInteractionMode.PEN) {
                        PdfInteractionMode.READ
                    } else {
                        PdfInteractionMode.PEN
                    }
                    gestureState.interactionMode = nextMode
                    if (nextMode != PdfInteractionMode.PEN) {
                        lassoSelection = null
                        liveDrawingState.cancelAllActive()
                    }
                    stylusToastMessage = if (isAr) "وضع: ${nextMode.titleAr}" else "Mode: ${nextMode.titleEn}"
                }
                StylusShortcutAction.PREVIOUS_TOOL -> {
                    gestureState.interactionMode = PdfInteractionMode.PEN
                    syncHardwareEraserOverride.set(false)
                    hardwareEraserOverride = false
                    val prev = previousTool
                    previousTool = activeTool
                    activeTool = prev
                    stylusToastMessage = if (isAr) "الأداة: ${prev.titleAr}" else prev.titleEn
                }
            }
        }
        }
    }
    val latestExecuteStylusTrigger by rememberUpdatedState(executeStylusTrigger)

    // Listen to Android Activity hardware stylus barrel button / double-tap / swipe events
    LaunchedEffect(Unit) {
        StylusHardwareEventBus.events.collect { trigger ->
            latestExecuteStylusTrigger(trigger)
        }
    }

    val latestCurrentPageNumber by rememberUpdatedState(currentPageNumber)
    val latestOnVisiblePageScrolled by rememberUpdatedState(onVisiblePageScrolled)
    val latestOnProgrammaticSettled by rememberUpdatedState(onProgrammaticNavigationSettled)
    val latestOnLayoutResizeLock by rememberUpdatedState(onLayoutResizeAnchorLock)
    val latestOnStylusWritingChanged by rememberUpdatedState(onStylusWritingStateChanged)
    val latestIsSplitResizing by rememberUpdatedState(isSplitResizing)
    val isListScrolling by remember { derivedStateOf { listState.isScrollInProgress } }

    LaunchedEffect(gestureState.isStylusWritingActive) {
        latestOnStylusWritingChanged(gestureState.isStylusWritingActive)
    }
    LaunchedEffect(isSplitResizing) {
        latestOnLayoutResizeLock(isSplitResizing)
        if (isSplitResizing) {
            layoutAnchorSuppressUntilMs = System.currentTimeMillis() + 600L
        } else {
            layoutAnchorSuppressUntilMs = System.currentTimeMillis() + 360L
            val anchorIdx = (latestCurrentPageNumber - 1).coerceIn(0, (safeTotalPages - 1).coerceAtLeast(0))
            if (listState.firstVisibleItemIndex != anchorIdx) {
                programmaticScrollTarget = latestCurrentPageNumber
                runCatching { listState.scrollToItem(anchorIdx) }
                programmaticScrollTarget = -1
            }
        }
    }

    val latestOnReadingViewportChanged by rememberUpdatedState(onReadingViewportChanged)
    val latestOnFlushReadingPositions by rememberUpdatedState(onFlushReadingPositions)
    val latestSelectedFileForPersist by rememberUpdatedState(selectedFile)

    // Precision per-document Reading Position restore (page + scroll offset + proportional fallback + pan + zoom)
    LaunchedEffect(
        selectedFile?.id,
        readingPositionRestoreNonce,
        gestureState.viewportWidthPx > 1f
    ) {
        val file = selectedFile
        val saved = activeReadingPosition
        if (file == null ||
            saved == null ||
            saved.documentId != file.id ||
            readingPositionRestoreNonce <= 0L ||
            readingPositionRestoreNonce == lastRestoredReadingNonce
        ) {
            isRestoringReadingPosition = false
            return@LaunchedEffect
        }
        if (gestureState.viewportWidthPx <= 1f || gestureState.viewportHeightPx <= 1f) {
            isRestoringReadingPosition = true
            return@LaunchedEffect
        }
        val pendingHighlight = activeSourceHighlight
        if (pendingHighlight != null &&
            pendingHighlight.eventId != lastHandledHighlightEventId &&
            (pendingHighlight.anchor.documentId.isBlank() || pendingHighlight.anchor.documentId == file.id)
        ) {
            lastRestoredReadingNonce = readingPositionRestoreNonce
            isRestoringReadingPosition = false
            return@LaunchedEffect
        }

        isRestoringReadingPosition = true
        val targetPage = (saved.visiblePageNumber.takeIf { it in 1..safeTotalPages } ?: saved.pageNumber)
            .coerceIn(1, safeTotalPages)
        val targetIdx = (targetPage - 1).coerceIn(0, (safeTotalPages - 1).coerceAtLeast(0))
        programmaticScrollTarget = targetPage
        layoutAnchorSuppressUntilMs = System.currentTimeMillis() + 340L
        try {
            gestureState.setViewportTransform(
                targetZoom = saved.zoomScale.coerceIn(1f, 4f),
                targetPanX = saved.horizontalOffsetPx.toFloat(),
                targetPanY = 0f
            )
            delay(28L)
            val initialOffsetPx = saved.scrollOffsetPx.coerceAtLeast(0)
            runCatching { listState.scrollToItem(targetIdx, initialOffsetPx) }
            if (saved.scrollOffsetFraction > 0f) {
                delay(16L)
                val measuredSize = listState.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.index == targetIdx }
                    ?.size
                    ?: 0
                if (measuredSize > 0) {
                    val proportionalPx = (saved.scrollOffsetFraction * measuredSize.toFloat()).roundToInt().coerceAtLeast(0)
                    if (abs(proportionalPx - initialOffsetPx) > 8 && initialOffsetPx == 0) {
                        runCatching { listState.scrollToItem(targetIdx, proportionalPx) }
                    }
                }
            }
            lastRestoredReadingNonce = readingPositionRestoreNonce
            delay(90L)
        } finally {
            programmaticScrollTarget = -1
            isRestoringReadingPosition = false
        }
    }

    // SINGLE SOURCE OF TRUTH for explicit navigation (file switch, Prev/Next, Sidebar, Citation).
    // Runs strictly on explicit sequence token changes — never races with Prev/Next button coroutines!
    LaunchedEffect(selectedFile?.id, explicitPageNavNonce) {
        val pendingHighlight = activeSourceHighlight
        if (pendingHighlight != null &&
            pendingHighlight.eventId != lastHandledHighlightEventId &&
            pendingHighlight.anchor.pageNumber == latestCurrentPageNumber
        ) {
            latestOnProgrammaticSettled(explicitPageNavNonce)
            return@LaunchedEffect
        }
        val saved = activeReadingPosition
        if (saved != null &&
            saved.documentId == selectedFile?.id &&
            readingPositionRestoreNonce > 0L &&
            readingPositionRestoreNonce != lastRestoredReadingNonce &&
            (saved.scrollOffsetPx > 0 || saved.scrollOffsetFraction > 0f || saved.zoomScale > 1.01f || saved.horizontalOffsetPx != 0)
        ) {
            latestOnProgrammaticSettled(explicitPageNavNonce)
            return@LaunchedEffect
        }
        val targetPage = latestCurrentPageNumber
        val targetIdx = (targetPage - 1).coerceIn(0, (safeTotalPages - 1).coerceAtLeast(0))
        programmaticScrollTarget = targetPage
        layoutAnchorSuppressUntilMs = System.currentTimeMillis() + 260L
        try {
            if (listState.firstVisibleItemIndex != targetIdx || listState.firstVisibleItemScrollOffset > 48) {
                runCatching { listState.scrollToItem(targetIdx) }
            }
        } finally {
            programmaticScrollTarget = -1
            latestOnProgrammaticSettled(explicitPageNavNonce)
        }
    }

    // Synchronize the true dominant center page back to ViewModel ONLY during genuine user scrolling.
    // Strictly suppressed during programmatic jumps, reading-position restore, split-screen resizing, pinch zoom, and stylus writing!
    LaunchedEffect(listState, safeTotalPages, selectedFile?.id) {
        snapshotFlow {
            val layout = listState.layoutInfo
            val items = layout.visibleItemsInfo
            if (items.isEmpty()) {
                listState.firstVisibleItemIndex + 1
            } else {
                val viewportCenter = layout.viewportSize.height.toFloat().coerceAtLeast(1f) * 0.5f
                var bestPage = items[0].index + 1
                var bestDist = Float.MAX_VALUE
                for (i in items.indices) {
                    val item = items[i]
                    val itemCenter = item.offset + item.size * 0.5f
                    val dist = abs(itemCenter - viewportCenter)
                    if (dist < bestDist) {
                        bestDist = dist
                        bestPage = item.index + 1
                    }
                }
                bestPage
            }
        }
            .distinctUntilChanged()
            .collect { visiblePage ->
                val nowMs = System.currentTimeMillis()
                val suppressed = programmaticScrollTarget != -1 ||
                    isRestoringReadingPosition ||
                    latestIsSplitResizing ||
                    gestureState.isMultiTouchActive ||
                    gestureState.isStylusWritingActive ||
                    nowMs < layoutAnchorSuppressUntilMs
                if (!suppressed &&
                    visiblePage in 1..safeTotalPages &&
                    visiblePage != latestCurrentPageNumber
                ) {
                    latestOnVisiblePageScrolled(visiblePage)
                }
            }
    }

    // Continuous debounced per-PDF viewport persistence (page, visible page, scroll px/fraction, pan X, zoom scale)
    LaunchedEffect(selectedFile?.id, listState, safeTotalPages) {
        snapshotFlow {
            val firstIdx = listState.firstVisibleItemIndex
            val firstOffset = listState.firstVisibleItemScrollOffset
            val itemSize = listState.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == firstIdx }
                ?.size
                ?.coerceAtLeast(1)
                ?: 1
            val fraction = (firstOffset.toFloat() / itemSize.toFloat()).coerceIn(0f, 1f)
            Triple(
                (firstIdx + 1) to firstOffset,
                fraction,
                gestureState.zoomScale to gestureState.panOffsetX.roundToInt()
            )
        }
            .distinctUntilChanged()
            .collect { (visiblePair, fraction, zoomPair) ->
                val file = latestSelectedFileForPersist ?: return@collect
                val nowMs = System.currentTimeMillis()
                val suppressed = isRestoringReadingPosition ||
                    programmaticScrollTarget != -1 ||
                    latestIsSplitResizing ||
                    gestureState.viewportWidthPx <= 1f ||
                    nowMs < layoutAnchorSuppressUntilMs
                if (!suppressed) {
                    latestOnReadingViewportChanged(
                        file.id,
                        file.subjectId,
                        latestCurrentPageNumber.coerceIn(1, safeTotalPages),
                        visiblePair.first.coerceIn(1, safeTotalPages),
                        visiblePair.second.coerceAtLeast(0),
                        fraction,
                        zoomPair.second,
                        zoomPair.first,
                        false
                    )
                }
            }
    }

    // Immediately capture and flush final position when disposing or switching away from a PDF
    DisposableEffect(selectedFile?.id) {
        val fileSnapshot = selectedFile
        onDispose {
            if (fileSnapshot != null && !isRestoringReadingPosition && gestureState.viewportWidthPx > 1f) {
                val firstIdx = listState.firstVisibleItemIndex
                val firstOffset = listState.firstVisibleItemScrollOffset.coerceAtLeast(0)
                val itemSize = listState.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.index == firstIdx }
                    ?.size
                    ?.coerceAtLeast(1)
                    ?: 1
                val fraction = (firstOffset.toFloat() / itemSize.toFloat()).coerceIn(0f, 1f)
                latestOnReadingViewportChanged(
                    fileSnapshot.id,
                    fileSnapshot.subjectId,
                    latestCurrentPageNumber.coerceIn(1, safeTotalPages),
                    (firstIdx + 1).coerceIn(1, safeTotalPages),
                    firstOffset,
                    fraction,
                    gestureState.panOffsetX.roundToInt(),
                    gestureState.zoomScale,
                    true
                )
            }
            latestOnFlushReadingPositions()
        }
    }

    // Settled background neighbor prefetch (runs ONLY when scrolling stops so pageMutex never stalls scroll!)
    LaunchedEffect(selectedFile?.id, currentPageNumber, isListScrolling, safeTotalPages) {
        if (isListScrolling) return@LaunchedEffect
        val file = pdfLocalFile ?: return@LaunchedEffect
        val renderer = pdfPageRenderer ?: return@LaunchedEffect
        if (!file.exists() || safeTotalPages <= 1) return@LaunchedEffect
        delay(140L)
        renderer.prefetchNearbyPages(
            file = file,
            centerPageNumber = currentPageNumber,
            totalPages = safeTotalPages,
            baseDimension = 960,
            radius = 1
        )
    }

    // Precision AI Source Anchor Navigation:
    // Waits until the target document is active, sets comfortable zoom, and scrolls the EXACT
    // vertical & horizontal coordinates of the referenced idea into the center of the viewport!
    LaunchedEffect(
        activeSourceHighlight?.eventId,
        selectedFile?.id,
        safeTotalPages
    ) {
        val highlight = activeSourceHighlight ?: return@LaunchedEffect
        val currentFile = selectedFile ?: return@LaunchedEffect
        val anchor = highlight.anchor

        // Wait if ViewModel is still switching to the referenced document
        if (anchor.documentId.isNotBlank() && currentFile.id != anchor.documentId) {
            return@LaunchedEffect
        }
        if (highlight.eventId == lastHandledHighlightEventId) {
            return@LaunchedEffect
        }
        lastHandledHighlightEventId = highlight.eventId

        val targetIdx = (anchor.pageNumber - 1).coerceIn(0, (safeTotalPages - 1).coerceAtLeast(0))
        val viewportW = gestureState.viewportWidthPx.coerceAtLeast(600f)
        val viewportH = gestureState.viewportHeightPx.coerceAtLeast(700f)
        val basePageW = gestureState.basePageWidthPx.coerceAtLeast((viewportW - 32f).coerceAtLeast(300f))

        val transform = PdfSourceNavigator.computeTargetViewportTransform(
            anchor = anchor,
            viewportWidthPx = basePageW,
            viewportHeightPx = viewportH,
            currentZoomScale = gestureState.zoomScale
        )

        // 1. Apply zoom + horizontal centering first so page height reflects the target zoom
        gestureState.setViewportTransform(
            targetZoom = transform.targetZoomScale,
            targetPanX = transform.targetPanOffsetX,
            targetPanY = 0f
        )

        // 2. Yield briefly so LazyColumn measures the updated zoomed item heights
        delay(32L)

        // 3. Scroll directly to the exact vertical pixel offset of the cited bounding box
        val aspectRatio = pageAspectRatios[anchor.pageNumber] ?: 0.707f
        val zoomedPageHeightPx = (basePageW * gestureState.zoomScale) / aspectRatio
        val scrollOffsetPx = PdfSourceNavigator.computeVerticalScrollOffsetForAnchor(
            anchor = anchor,
            zoomedPageHeightPx = zoomedPageHeightPx,
            viewportHeightPx = viewportH
        )

        programmaticScrollTarget = anchor.pageNumber
        runCatching {
            listState.animateScrollToItem(
                index = targetIdx,
                scrollOffset = scrollOffsetPx
            )
        }.onFailure {
            runCatching { listState.scrollToItem(targetIdx, scrollOffsetPx) }
        }
        programmaticScrollTarget = -1
    }

    Card(
        modifier = modifier
            .fillMaxSize()
            .testTag("pdf_viewer_pane"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 3.dp)
        ) {
            // 1. ULTRA-SLIM SINGLE PDF BAR (~36dp — maximizes simultaneous PDF + AI surface area!)
            // Houses compact < page/total > pill + Read/Pen pill + Zoom reset + ONE grouped Tools menu (▾)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pdf_main_header_bar"),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Compact Page Navigator Pill (< 3 / 42 >) — replaces the old 48dp bottom bar!
                if (selectedFile != null) {
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(1.dp),
                            modifier = Modifier.padding(horizontal = 2.dp, vertical = 1.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    // Single source of truth: delegate exclusively to ViewModel sequence token
                                    // so Prev/Next NEVER races two concurrent scrolls!
                                    onPreviousPage()
                                },
                                enabled = currentPageNumber > 1,
                                modifier = Modifier
                                    .size(28.dp)
                                    .testTag("pdf_prev_page_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "الصفحة السابقة",
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            PdfHeaderPageJumpBox(
                                currentPageNumber = currentPageNumber,
                                totalPages = safeTotalPages,
                                isAr = isAr,
                                onJumpToPage = { targetPage ->
                                    activeSelection = null
                                    onSelectPage(targetPage)
                                },
                                onInvalidPageInput = { msg ->
                                    stylusToastMessage = msg
                                },
                                modifier = Modifier.padding(horizontal = 2.dp)
                            )
                            IconButton(
                                onClick = {
                                    // Single source of truth: delegate exclusively to ViewModel sequence token
                                    onNextPage()
                                },
                                enabled = currentPageNumber < safeTotalPages,
                                modifier = Modifier
                                    .size(28.dp)
                                    .testTag("pdf_next_page_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = "الصفحة التالية",
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }

                Text(
                    text = selectedFile?.displayName ?: "اختر ملف PDF",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )

                // Subtle gesture zoom reset pill (only visible when zoomed in)
                if (gestureState.zoomScale > 1.05f) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { gestureState.resetZoomAndPan() }
                            .testTag("pdf_gesture_zoom_reset_chip")
                    ) {
                        Text(
                            text = "${(gestureState.zoomScale * 100).toInt()}% ↺",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }

                if (selectedFile != null) {
                    // Compact Read | Pen Quick Toggle Pill (Markup lives cleanly in Tools menu)
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Row(
                            modifier = Modifier.padding(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            listOf(PdfInteractionMode.READ, PdfInteractionMode.PEN).forEach { mode ->
                                val selected = gestureState.interactionMode == mode
                                val modeIcon = if (mode == PdfInteractionMode.READ) Icons.Default.PanTool else Icons.Default.Draw
                                Surface(
                                    shape = RoundedCornerShape(7.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(7.dp))
                                        .clickable {
                                            if (mode == PdfInteractionMode.PEN && gestureState.interactionMode == PdfInteractionMode.PEN) {
                                                // Tapping Pen again cleanly toggles the pen drawer open/closed!
                                                showPenStripExpanded = !showPenStripExpanded
                                            } else {
                                                gestureState.interactionMode = mode
                                                if (mode == PdfInteractionMode.PEN) {
                                                    showPenStripExpanded = true
                                                } else {
                                                    lassoSelection = null
                                                    liveDrawingState.cancelAllActive()
                                                }
                                            }
                                        }
                                        .testTag("pdf_mode_${mode.name.lowercase()}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = modeIcon,
                                            contentDescription = mode.titleEn,
                                            tint = if (selected) MaterialTheme.colorScheme.onPrimary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = if (mode == PdfInteractionMode.PEN && selected) {
                                                if (showPenStripExpanded) "قلم ▴" else "قلم ▾"
                                            } else {
                                                mode.titleAr
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Compact Search icon button right on the PDF header bar
                    IconButton(
                        onClick = {
                            inDocSearchInitialQuery = ""
                            showInDocSearchDialog = true
                        },
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("pdf_in_doc_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = if (isAr) "بحث في الملف" else "Search in PDF",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    // ONE Unified Grouped "أدوات" Button housing Explain Page, Markup, Text, OCR, M-Pencil Settings, Export, Fullscreen, Clear
                    Box {
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .clickable { showToolsOverflowMenu = true }
                                .testTag("pdf_tools_overflow_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                if (isOcrRunning || isExportingAnnotatedPdf) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(13.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.MoreVert,
                                        contentDescription = "أدوات الصفحة والستيلس",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Text(
                                    text = if (isAr) "أدوات" else "Tools",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = showToolsOverflowMenu,
                            onDismissRequest = { showToolsOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (isAr) "✨ اشرح الصفحة $currentPageNumber بالذكاء الاصطناعي" else "✨ Explain Page $currentPageNumber",
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    showToolsOverflowMenu = false
                                    onExplainThisPage()
                                },
                                modifier = Modifier.testTag("explain_current_pdf_page_button")
                            )
                            if (onAddPagesToKnowledgeBase != null) {
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                text = if (isAr) {
                                                    if (isAddingPagesToKnowledgeBase) "جارٍ الإضافة لقاعدة المعرفة..."
                                                    else "إضافة إلى قاعدة المعرفة (تزايدي)"
                                                } else {
                                                    if (isAddingPagesToKnowledgeBase) "Adding to Knowledge Base..."
                                                    else "Add to Knowledge Base"
                                                },
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.tertiary
                                            )
                                            val missingCount = missingKnowledgeBasePages.size
                                            Text(
                                                text = if (isAr) {
                                                    if (missingCount > 0) "صفحة $currentPageNumber أو نطاق مخصص ($missingCount صفحة ناقصة)"
                                                    else "صفحة $currentPageNumber أو نطاق مخصص دون حذف البيانات السابقة"
                                                } else {
                                                    if (missingCount > 0) "Page $currentPageNumber, range, or $missingCount missing pages"
                                                    else "Page $currentPageNumber or custom range (non-destructive)"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    enabled = !isAddingPagesToKnowledgeBase,
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.LibraryAdd,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        showToolsOverflowMenu = false
                                        showAddToKbDialog = true
                                    },
                                    modifier = Modifier.testTag("pdf_add_to_knowledge_base_menu_item")
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (gestureState.interactionMode == PdfInteractionMode.MARKUP) {
                                            "✓ وضع التحديد والتظليل (مفعّل)"
                                        } else {
                                            "وضع التحديد والتظليل (Markup)"
                                        }
                                    )
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.BorderColor, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                onClick = {
                                    showToolsOverflowMenu = false
                                    gestureState.interactionMode = if (gestureState.interactionMode == PdfInteractionMode.MARKUP) {
                                        PdfInteractionMode.READ
                                    } else {
                                        PdfInteractionMode.MARKUP
                                    }
                                    showPenStripExpanded = true
                                },
                                modifier = Modifier.testTag("pdf_mode_markup")
                            )
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(if (isAr) "إعدادات القلم و Huawei M-Pencil" else "Handwriting & Stylus Settings")
                                        Text(
                                            text = if (isAr) {
                                                "النقر المزدوج: ${handwritingSettings.stylusDoubleTapAction.shortBadgeAr}"
                                            } else {
                                                "Double Tap: ${handwritingSettings.stylusDoubleTapAction.shortBadgeEn}"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.Gesture, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                },
                                onClick = {
                                    showToolsOverflowMenu = false
                                    showStylusSettingsDialog = true
                                },
                                modifier = Modifier.testTag("pdf_menu_stylus_settings_item")
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(if (isAr) "إضافة ملاحظة لاصقة على ص $currentPageNumber" else "Pin Sticky Note on Page $currentPageNumber")
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.StickyNote2,
                                        contentDescription = null,
                                        tint = Color(0xFFD97706),
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    showToolsOverflowMenu = false
                                    pendingStickyNoteAnchor = Triple(
                                        currentPageNumber,
                                        NormalizedStrokePoint(0.78f, 0.18f),
                                        ""
                                    )
                                },
                                modifier = Modifier.testTag("pdf_menu_sticky_note")
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = {
                                    Text(if (showTextOverlay) "عرض صفحات PDF" else "النص المستخرج (Extracted Text)")
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.TextFields, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                onClick = {
                                    showTextOverlay = !showTextOverlay
                                    showToolsOverflowMenu = false
                                },
                                modifier = Modifier.testTag("toggle_pdf_text_overlay_button")
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(if (isOcrRunning) "جارٍ فحص OCR..." else "تحليل بصري OCR للصفحة")
                                },
                                enabled = !isOcrRunning,
                                leadingIcon = {
                                    Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                onClick = {
                                    showToolsOverflowMenu = false
                                    onAnalyzePageOcr()
                                },
                                modifier = Modifier.testTag("analyze_page_ocr_button")
                            )
                            if (onToggleFullscreen != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(if (isFullscreen) "إنهاء ملء الشاشة" else "تكبير PDF (ملء الشاشة)")
                                    },
                                    leadingIcon = {
                                        Icon(
                                            if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        showToolsOverflowMenu = false
                                        showToolSettingsPopover = false
                                        onToggleFullscreen()
                                    },
                                    modifier = Modifier.testTag("pdf_fullscreen_toggle_button")
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = {
                                    Text(if (isExportingAnnotatedPdf) "جارٍ التصدير..." else "تصدير PDF مع الشروح")
                                },
                                enabled = !isExportingAnnotatedPdf,
                                leadingIcon = {
                                    Icon(Icons.Default.IosShare, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                onClick = {
                                    showToolsOverflowMenu = false
                                    onExportAnnotatedPdf()
                                },
                                modifier = Modifier.testTag("pdf_export_annotated_button")
                            )
                            DropdownMenuItem(
                                text = {
                                    Text("مسح شروح الصفحة الحالية", color = MaterialTheme.colorScheme.error)
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.DeleteSweep,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    showToolsOverflowMenu = false
                                    onClearPageAnnotations(currentPageNumber)
                                },
                                modifier = Modifier.testTag("pdf_menu_clear_page_annotations")
                            )
                        }
                    }
                }
            }

            // 2. Writing toolbar now floats cleanly OVER the PDF viewport (0dp vertical space stolen!)

            // 3. Active AI Source Highlight Banner + Return to Previous Position Pill (only when active)
            if (selectedFile != null) {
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
                                            text = "السابق (ص ${previousReadingPosition.pageNumber})",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                if (activeSourceHighlight != null) {
                                    IconButton(
                                        onClick = onDismissSourceHighlight,
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "إغلاق التظليل المرجعي",
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
            }

            // 4. Main PDF Viewport (Continuous Seamless Document + Document-Level Cross-Page Stylus Input)
            val density = LocalDensity.current
            val pageSpacingPx = with(density) { 1.dp.toPx() }
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .clipToBounds()
                    .pdfViewportZoomPanRouter(
                        gestureState = gestureState,
                        palmRejectionStylusOnly = handwritingSettings.palmRejectionStylusOnly,
                        itemSpacingPx = pageSpacingPx,
                        getVisiblePages = {
                            listState.layoutInfo.visibleItemsInfo.map { item ->
                                VisiblePageSnapshot(
                                    index = item.index,
                                    offsetPx = item.offset,
                                    sizePx = item.size
                                )
                            }
                        },
                        onApplyAnchoredScroll = { targetIdx, targetOffsetPx ->
                            val clampedIdx = targetIdx.coerceIn(0, (safeTotalPages - 1).coerceAtLeast(0))
                            listState.requestScrollToItem(
                                index = clampedIdx,
                                scrollOffset = targetOffsetPx.coerceAtLeast(0)
                            )
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                val viewportWidthDp = maxWidth
                val viewportHeightDp = maxHeight
                val basePageWidthDp = viewportWidthDp.coerceAtLeast(180.dp)
                val viewportWidthPx = with(density) { viewportWidthDp.toPx().coerceAtLeast(1f) }
                val viewportHeightPx = with(density) { viewportHeightDp.toPx().coerceAtLeast(1f) }
                val basePageWidthPx = with(density) { basePageWidthDp.toPx().coerceAtLeast(1f) }

                LaunchedEffect(viewportWidthPx, viewportHeightPx, basePageWidthPx) {
                    val prevWidth = lastAnchoredViewportWidthPx
                    gestureState.updateViewportSize(
                        widthPx = viewportWidthPx,
                        heightPx = viewportHeightPx,
                        pageBaseWidthPx = basePageWidthPx
                    )
                    if (prevWidth > 1f && abs(viewportWidthPx - prevWidth) > 24f) {
                        // Split-screen resize, AI panel toggle, or orientation change:
                        // suppress passive scroll echoes and re-anchor to the authoritative page!
                        layoutAnchorSuppressUntilMs = System.currentTimeMillis() + 380L
                        val anchorIdx = (latestCurrentPageNumber - 1).coerceIn(0, (safeTotalPages - 1).coerceAtLeast(0))
                        if (listState.firstVisibleItemIndex != anchorIdx) {
                            programmaticScrollTarget = latestCurrentPageNumber
                            runCatching { listState.scrollToItem(anchorIdx) }
                            programmaticScrollTarget = -1
                        }
                    }
                    lastAnchoredViewportWidthPx = viewportWidthPx
                }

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
                        // Hardware Finger/M-Pencil separation:
                        // Finger 1-finger vertical scroll stays enabled in BOTH READ and PEN/MARKUP modes
                        // (pausing only when actively drawing with stylus, pinch-zooming, or dragging selection handles).
                        val allowListSingleFingerScroll by remember {
                            derivedStateOf {
                                !gestureState.isStylusWritingActive &&
                                    !gestureState.isMultiTouchActive &&
                                    !gestureState.isSelectingTextOrHandle
                            }
                        }

                        val annotationsByPage = remember(fileAnnotations) {
                            fileAnnotations.groupBy { it.pageNumber }
                        }
                        val latestAnnotationsByPage by rememberUpdatedState(annotationsByPage)
                        val latestSelectedFile by rememberUpdatedState(selectedFile)
                        val latestActiveTool by rememberUpdatedState(activeTool)
                        val latestEffectiveTool by rememberUpdatedState(effectiveTool)
                        val latestActiveToolSettings by rememberUpdatedState(activeToolSettings)
                        val latestEraserBehavior by rememberUpdatedState(eraserBehaviorMode)
                        val latestMarkupSubTool by rememberUpdatedState(markupSubTool)
                        val latestToolSettingsMap by rememberUpdatedState(toolSettingsMap)
                        val latestHandwritingSettings by rememberUpdatedState(handwritingSettings)
                        val allowCrossPageForTool = effectiveTool.isDrawingTool ||
                            effectiveTool == PdfAnnotationTool.ERASER ||
                            effectiveTool == PdfAnnotationTool.LASER_POINTER

                        val onExpireLaserStrokesCallback = remember(laserStrokes) {
                            { nowMillis: Long ->
                                laserStrokes.removeAll { it.isExpired(nowMillis) }
                                Unit
                            }
                        }

                        // Document-level continuous stylus surface wrapping LazyColumn ONLY
                        // (underneath the floating writing toolbar so toolbar taps are never intercepted!)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pdfDocumentStylusDispatcher(
                                    gestureState = gestureState,
                                    handwritingSettings = handwritingSettings,
                                    allowCrossPageContinuation = allowCrossPageForTool,
                                    getVisiblePageRects = {
                                        // CRITICAL 0px SYNCHRONOUS ALIGNMENT:
                                        // Derive visible page bounds directly from LazyColumn's live visibleItemsInfo
                                        // in this Box's exact local coordinate space (0, 0), eliminating any
                                        // parent/child onGloballyPositioned race or stale offscreen page rects!
                                        val visibleItems = listState.layoutInfo.visibleItemsInfo
                                        if (visibleItems.isNotEmpty()) {
                                            val pageW = (basePageWidthPx * gestureState.zoomScale).coerceAtLeast(1f)
                                            val pageLeft = (viewportWidthPx - pageW) * 0.5f + gestureState.panOffsetX
                                            visibleItems.map { item ->
                                                PageViewportRect(
                                                    pageNumber = item.index + 1,
                                                    leftPx = pageLeft,
                                                    topPx = item.offset.toFloat(),
                                                    widthPx = pageW,
                                                    heightPx = item.size.toFloat().coerceAtLeast(1f)
                                                )
                                            }
                                        } else {
                                            emptyList()
                                        }
                                    },
                                    onAutoEdgeScroll = { deltaPx ->
                                        // Disabled for stylus by StylusInputPolicy; kept safe for non-stylus calls only
                                        listState.dispatchRawDelta(deltaPx)
                                    },
                                    onPageActivated = { activatedPage ->
                                        // Track active drawing page locally without hijacking navigation/scrolling!
                                        liveDrawingState.activePageNumber = activatedPage
                                    },
                                    onStylusTrigger = executeStylusTrigger,
                                    onHardwareEraserActive = { isHwEraser ->
                                        syncHardwareEraserOverride.set(isHwEraser)
                                        hardwareEraserOverride = isHwEraser
                                    },
                                    onStylusHover = { pageNum, hoverPt ->
                                        liveDrawingState.updateStylusHover(
                                            pageNumber = pageNum,
                                            point = hoverPt,
                                            isEraser = syncHardwareEraserOverride.get() || latestEffectiveTool == PdfAnnotationTool.ERASER
                                        )
                                    },
                                    onSingleTapDot = { _, exactPt ->
                                        liveDrawingState.collapseActiveStrokeToDot(exactPt)
                                    },
                                    onStrokeStart = { pageNum, pt ->
                                        if (showToolSettingsPopover) showToolSettingsPopover = false
                                        if (showBeautifyPopover) showBeautifyPopover = false
                                        val file = latestSelectedFile ?: return@pdfDocumentStylusDispatcher
                                        val pageAnns = latestAnnotationsByPage[pageNum].orEmpty()
                                        val toolNow = if (syncHardwareEraserOverride.get()) {
                                            PdfAnnotationTool.ERASER
                                        } else {
                                            latestActiveTool
                                        }
                                        handlePenStrokeStart(
                                            pageNumber = pageNum,
                                            subjectId = file.subjectId,
                                            pdfFileId = file.id,
                                            point = pt,
                                            activeTool = toolNow,
                                            toolSettings = latestActiveToolSettings,
                                            eraserRadiusNorm = latestHandwritingSettings.effectiveEraserRadiusNorm,
                                            eraserMode = latestEraserBehavior,
                                            pageAnnotations = pageAnns,
                                            currentLasso = lassoSelection,
                                            liveDrawingState = liveDrawingState,
                                            onSetLassoDragState = { move, resize, lastPt ->
                                                isDraggingLassoMove = move
                                                isDraggingLassoResize = resize
                                                lassoDragLastPoint = lastPt
                                            },
                                            onClearLasso = { lassoSelection = null }
                                        )
                                    },
                                    onStrokeMove = { pageNum, pt ->
                                        val pageAnns = latestAnnotationsByPage[pageNum].orEmpty()
                                        val effectiveLiveStab = (latestActiveToolSettings.stabilization +
                                            latestHandwritingSettings.beautification.effectiveLiveSmoothingBoost)
                                            .coerceIn(0f, 0.92f)
                                        val toolNow = if (syncHardwareEraserOverride.get()) {
                                            PdfAnnotationTool.ERASER
                                        } else {
                                            latestActiveTool
                                        }
                                        handlePenStrokeMove(
                                            pageNumber = pageNum,
                                            point = pt,
                                            activeTool = toolNow,
                                            stabilization = effectiveLiveStab,
                                            strokeMinDistanceNorm = latestHandwritingSettings.effectiveStrokeMinDistanceNorm,
                                            eraserRadiusNorm = latestHandwritingSettings.effectiveEraserRadiusNorm,
                                            eraserMode = latestEraserBehavior,
                                            pageAnnotations = pageAnns,
                                            currentLasso = lassoSelection,
                                            isDraggingLassoMove = isDraggingLassoMove,
                                            isDraggingLassoResize = isDraggingLassoResize,
                                            lassoDragLastPoint = lassoDragLastPoint,
                                            liveDrawingState = liveDrawingState,
                                            onUpdateLassoDragLastPoint = { lassoDragLastPoint = it },
                                            onUpdateLassoSelection = { lassoSelection = it },
                                            onReplaceAnnotations = onReplaceAnnotations
                                        )
                                    },
                                    onStrokeEnd = { pageNum ->
                                        val pageAnns = latestAnnotationsByPage[pageNum].orEmpty()
                                        val toolNow = if (syncHardwareEraserOverride.get()) {
                                            PdfAnnotationTool.ERASER
                                        } else {
                                            latestActiveTool
                                        }
                                        handlePenStrokeEnd(
                                            pageNumber = pageNum,
                                            activeTool = toolNow,
                                            stabilization = latestActiveToolSettings.stabilization,
                                            autoShapeEnabled = latestActiveToolSettings.autoShapeEnabled,
                                            beautificationSettings = latestHandwritingSettings.beautification,
                                            pageAnnotations = pageAnns,
                                            liveDrawingState = liveDrawingState,
                                            laserStrokes = laserStrokes,
                                            onSetLassoSelection = { lassoSelection = it },
                                            onResetLassoDrag = {
                                                isDraggingLassoMove = false
                                                isDraggingLassoResize = false
                                                lassoDragLastPoint = null
                                            },
                                            onAddAnnotation = { annotation ->
                                                if (annotation.points.size <= 3 &&
                                                    annotation.boundingBox.width < 0.012f &&
                                                    annotation.boundingBox.height < 0.012f
                                                ) {
                                                    lastTinyDotAddedAtMs = System.currentTimeMillis()
                                                }
                                                onAddAnnotation(annotation)
                                            },
                                            onDeleteAnnotations = onDeleteAnnotations,
                                            onReplaceAnnotations = onReplaceAnnotations
                                        )
                                    },
                                    onStrokeCancel = {
                                        liveDrawingState.cancelAllActive()
                                        syncHardwareEraserOverride.set(false)
                                        hardwareEraserOverride = false
                                        isDraggingLassoMove = false
                                        isDraggingLassoResize = false
                                        lassoDragLastPoint = null
                                    },
                                    onMarkupStart = { pageNum, startPt ->
                                        if (showToolSettingsPopover) showToolSettingsPopover = false
                                        liveDrawingState.activePageNumber = pageNum
                                        liveDrawingState.inProgressMarkupRect = NormalizedPdfRect(
                                            x = startPt.x,
                                            y = (startPt.y - 0.012f).coerceIn(0f, 1f),
                                            width = 0.02f,
                                            height = 0.024f
                                        )
                                        liveDrawingState.invalidateDraw()
                                    },
                                    onMarkupMove = { _, currPt ->
                                        val existing = liveDrawingState.inProgressMarkupRect
                                            ?: return@pdfDocumentStylusDispatcher
                                        val minX = min(existing.x, currPt.x)
                                        val maxX = max(existing.right, currPt.x)
                                        val minY = min(existing.y, currPt.y - 0.01f)
                                        val maxY = max(existing.bottom, currPt.y + 0.01f)
                                        liveDrawingState.inProgressMarkupRect = NormalizedPdfRect(
                                            x = minX,
                                            y = minY,
                                            width = (maxX - minX).coerceAtLeast(0.02f),
                                            height = (maxY - minY).coerceAtLeast(0.02f)
                                        ).clamped()
                                        liveDrawingState.invalidateDraw()
                                    },
                                    onMarkupEnd = { pageNum, startPt, endPt ->
                                        liveDrawingState.inProgressMarkupRect = null
                                        liveDrawingState.invalidateDraw()
                                        val file = latestSelectedFile ?: return@pdfDocumentStylusDispatcher
                                        if (latestMarkupSubTool == MarkupSubTool.STICKY_NOTE) {
                                            pendingStickyNoteAnchor = Triple(
                                                pageNum,
                                                NormalizedStrokePoint(
                                                    x = endPt.x.coerceIn(0.06f, 0.94f),
                                                    y = endPt.y.coerceIn(0.06f, 0.94f)
                                                ),
                                                ""
                                            )
                                            return@pdfDocumentStylusDispatcher
                                        }
                                        val dist = hypot(endPt.x - startPt.x, endPt.y - startPt.y)
                                        if (dist >= 0.015f) {
                                            val midY = (startPt.y + endPt.y) * 0.5f
                                            val spanPts = listOf(
                                                NormalizedStrokePoint(min(startPt.x, endPt.x), midY, 1f),
                                                NormalizedStrokePoint(max(startPt.x, endPt.x), midY, 1f)
                                            )
                                            when (latestMarkupSubTool) {
                                                MarkupSubTool.TEXT_HIGHLIGHT -> {
                                                    val hlSettings = latestToolSettingsMap[PdfAnnotationTool.HIGHLIGHTER]
                                                        ?: PenToolSettings.defaultFor(PdfAnnotationTool.HIGHLIGHTER)
                                                    val ann = PdfPageAnnotation(
                                                        subjectId = file.subjectId,
                                                        pdfFileId = file.id,
                                                        pageNumber = pageNum,
                                                        tool = PdfAnnotationTool.HIGHLIGHTER,
                                                        colorArgb = hlSettings.colorArgb,
                                                        strokeWidthNormalized = 0.026f,
                                                        opacity = hlSettings.opacity.coerceIn(0.20f, 0.45f),
                                                        pressureSensitive = false,
                                                        points = spanPts
                                                    )
                                                    liveDrawingState.commitStrokeOptimistically(ann)
                                                    onAddAnnotation(ann)
                                                }
                                                MarkupSubTool.TEXT_UNDERLINE -> {
                                                    val ann = PdfPageAnnotation(
                                                        subjectId = file.subjectId,
                                                        pdfFileId = file.id,
                                                        pageNumber = pageNum,
                                                        tool = PdfAnnotationTool.STANDARD_PEN,
                                                        colorArgb = 0xFFD81B60L,
                                                        strokeWidthNormalized = 0.008f,
                                                        opacity = 0.92f,
                                                        pressureSensitive = false,
                                                        isUnderlineMarkup = true,
                                                        points = spanPts
                                                    )
                                                    liveDrawingState.commitStrokeOptimistically(ann)
                                                    onAddAnnotation(ann)
                                                }
                                                MarkupSubTool.TEXT_STRIKETHROUGH -> {
                                                    val ann = PdfPageAnnotation(
                                                        subjectId = file.subjectId,
                                                        pdfFileId = file.id,
                                                        pageNumber = pageNum,
                                                        tool = PdfAnnotationTool.STANDARD_PEN,
                                                        colorArgb = 0xFFE11D48L,
                                                        strokeWidthNormalized = 0.008f,
                                                        opacity = 0.92f,
                                                        pressureSensitive = false,
                                                        isStrikethroughMarkup = true,
                                                        points = spanPts
                                                    )
                                                    liveDrawingState.commitStrokeOptimistically(ann)
                                                    onAddAnnotation(ann)
                                                }
                                                MarkupSubTool.STICKY_NOTE -> Unit
                                            }
                                        }
                                    }
                                )
                        ) {
                            // Seamless Continuous Document Flow (1dp subtle hairline page seam — no boxed page cards!)
                            LazyColumn(
                                state = listState,
                                userScrollEnabled = allowListSingleFingerScroll,
                                contentPadding = PaddingValues(vertical = 0.dp),
                                verticalArrangement = Arrangement.spacedBy(1.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("pdf_continuous_pages_list")
                            ) {
                                items(
                                    count = safeTotalPages,
                                    key = { idx -> "${selectedFile.id}_page_${idx + 1}" }
                                ) { pageIdx ->
                                    val pageNum = pageIdx + 1
                                    val pageAnnotations = annotationsByPage[pageNum].orEmpty()
                                    val pageLasers = if (laserStrokes.isEmpty()) {
                                        emptyList()
                                    } else {
                                        laserStrokes.filter { it.pageNumber == pageNum }
                                    }

                                    PdfContinuousPageSurface(
                                        pdfFileId = selectedFile.id,
                                        pageNumber = pageNum,
                                        totalPages = safeTotalPages,
                                        basePageWidthDp = basePageWidthDp,
                                        pdfLocalFile = effectivePdfLocalFile,
                                        pdfPageRenderer = pdfPageRenderer,
                                        pageEntity = pagesByNumber[pageNum],
                                        isRecoveringPdfFromCloud = isRecoveringPdfFromCloud,
                                        fallbackCurrentPageBitmap = if (renderedBitmap != null && pageNum == currentPageNumber) renderedBitmap else null,
                                        isFallbackRendering = if (renderedBitmap != null && pageNum == currentPageNumber) isRendering else false,
                                        gestureState = gestureState,
                                        liveDrawingState = liveDrawingState,
                                        bakedInkCachePool = bakedInkCachePool,
                                        handwritingSettings = handwritingSettings,
                                        pageAnnotations = pageAnnotations,
                                        lassoSelection = lassoSelection?.takeIf { it.pageNumber == pageNum },
                                        eraserRadiusNorm = handwritingSettings.effectiveEraserRadiusNorm,
                                        laserStrokes = pageLasers,
                                        activeSourceHighlight = activeSourceHighlight?.takeIf { it.anchor.pageNumber == pageNum },
                                        pageTextLayout = loadedPageLayouts[pageNum],
                                        activeSelection = activeSelection?.takeIf { it.pageNumber == pageNum },
                                        isScrollInProgress = { listState.isScrollInProgress },
                                        onLongPressSelectWord = { targetPage, normX, normY ->
                                            if (listState.isScrollInProgress) return@PdfContinuousPageSurface
                                            coroutineScope.launch {
                                                val fallbackOcr = pagesByNumber[targetPage]?.extractedText.orEmpty()
                                                val layout = loadedPageLayouts[targetPage]
                                                    ?: PdfTextSelectionEngine.extractPageTextLayout(
                                                        pdfFile = effectivePdfLocalFile,
                                                        pdfFileId = selectedFile.id,
                                                        pageNumber = targetPage,
                                                        fallbackOcrText = fallbackOcr
                                                    ).also { loadedPageLayouts[targetPage] = it }

                                                if (layout.isEmpty) {
                                                    stylusToastMessage = if (isAr) {
                                                        "لا يوجد نص قابل للتحديد — استخدم OCR من أدوات الصفحة"
                                                    } else {
                                                        "No selectable text — run OCR from Tools"
                                                    }
                                                } else {
                                                    // Strict exact-word hit test: never snap to distant words when long-pressing margins/whitespace
                                                    val hitWord = PdfTextSelectionEngine.findWordAt(
                                                        layout = layout,
                                                        normX = normX,
                                                        normY = normY,
                                                        maxRadiusNorm = 0.012f
                                                    )
                                                    if (hitWord != null) {
                                                        val wordIdx = hitWord.indexInPage
                                                        selectionAnchorWordIdx = wordIdx
                                                        handleDragPivotWordIdx = -1
                                                        activeSelection = PdfTextSelectionRange(
                                                            pdfFileId = selectedFile.id,
                                                            pageNumber = targetPage,
                                                            startWordIndex = wordIdx,
                                                            endWordIndex = wordIdx,
                                                            scope = PdfSelectionScope.WORD
                                                        )
                                                    }
                                                }
                                            }
                                        },
                                        onLongPressDragExpand = { targetPage, normX, normY ->
                                            val layout = loadedPageLayouts[targetPage] ?: return@PdfContinuousPageSurface
                                            val anchorIdx = selectionAnchorWordIdx.takeIf { it in layout.words.indices }
                                                ?: return@PdfContinuousPageSurface
                                            val nearestIdx = PdfTextSelectionEngine.findNearestWordIndex(layout, normX, normY)
                                                ?: return@PdfContinuousPageSurface
                                            activeSelection = PdfTextSelectionRange(
                                                pdfFileId = selectedFile.id,
                                                pageNumber = targetPage,
                                                startWordIndex = min(anchorIdx, nearestIdx),
                                                endWordIndex = max(anchorIdx, nearestIdx),
                                                scope = PdfSelectionScope.WORD
                                            )
                                        },
                                        onHandleDragStart = { targetPage, isStartHandle ->
                                            val currentSel = activeSelection?.takeIf { it.pageNumber == targetPage }
                                            if (currentSel != null) {
                                                // Lock the opposite handle as fixed pivot so moving start only moves start,
                                                // moving end only moves end, and crossing over swaps smoothly without jumping
                                                handleDragPivotWordIdx = if (isStartHandle) {
                                                    currentSel.normalizedEnd
                                                } else {
                                                    currentSel.normalizedStart
                                                }
                                            }
                                        },
                                        onDragSelectionHandle = { targetPage, isStartHandle, normX, normY ->
                                            val layout = loadedPageLayouts[targetPage] ?: return@PdfContinuousPageSurface
                                            val currentSel = activeSelection?.takeIf { it.pageNumber == targetPage }
                                                ?: return@PdfContinuousPageSurface
                                            val nearestIdx = PdfTextSelectionEngine.findNearestWordIndex(layout, normX, normY)
                                                ?: return@PdfContinuousPageSurface
                                            val pivot = handleDragPivotWordIdx.takeIf { it in layout.words.indices }
                                                ?: if (isStartHandle) currentSel.normalizedEnd else currentSel.normalizedStart
                                            activeSelection = currentSel.copy(
                                                startWordIndex = min(pivot, nearestIdx),
                                                endWordIndex = max(pivot, nearestIdx),
                                                scope = PdfSelectionScope.WORD
                                            )
                                        },
                                        onHandleDragEnd = {
                                            handleDragPivotWordIdx = -1
                                        },
                                        onFingerTapPage = { targetPage, normX, normY ->
                                            val effectivePageAnns = liveDrawingState.resolveEffectivePageAnnotations(targetPage, pageAnnotations)
                                            val tappedAnnotation = PdfAnnotationGeometry.hitTestTapAnnotation(effectivePageAnns, normX, normY)
                                            when {
                                                tappedAnnotation != null -> {
                                                    activeSelection = null
                                                    editingAnnotation = tappedAnnotation
                                                }
                                                gestureState.interactionMode == PdfInteractionMode.MARKUP &&
                                                    markupSubTool == MarkupSubTool.STICKY_NOTE -> {
                                                    activeSelection = null
                                                    pendingStickyNoteAnchor = Triple(
                                                        targetPage,
                                                        NormalizedStrokePoint(normX, normY),
                                                        ""
                                                    )
                                                }
                                                else -> {
                                                    activeSelection = null
                                                }
                                            }
                                        },
                                        onAspectRatioMeasured = onAspectRatioMeasuredCallback,
                                        onExpireLaserStrokes = onExpireLaserStrokesCallback
                                    )
                                }
                            }
                        }
                    }
                }

                // Smart Floating, Draggable & 4-Corner Dockable Writing & Undo/Redo Overlays (0dp layout shrinkage!)
                val floatingEdgeMarginPx = with(density) { 10.dp.toPx() }
                val floatingStackSpacingPx = with(density) { 54.dp.toPx() }

                if (selectedFile != null && gestureState.interactionMode != PdfInteractionMode.READ && showPenStripExpanded) {
                    val maxDragX = (viewportWidthPx * 0.25f).coerceAtLeast(16f)
                    val maxDragY = (viewportHeightPx - with(density) { 96.dp.toPx() }).coerceAtLeast(32f)
                    val clampedOffX = floatingToolbarOffsetX.coerceIn(-maxDragX, maxDragX)
                    val clampedOffY = floatingToolbarOffsetY.coerceIn(0f, maxDragY)

                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                            .widthIn(max = 680.dp)
                            .offset { IntOffset(clampedOffX.roundToInt(), clampedOffY.roundToInt()) }
                    ) {
                        PdfAnnotationToolbar(
                            interactionMode = gestureState.interactionMode,
                            activeTool = activeTool,
                            activeToolSettings = activeToolSettings,
                            handwritingSettings = handwritingSettings,
                            eraserBehaviorMode = eraserBehaviorMode,
                            markupSubTool = markupSubTool,
                            hasActiveLassoSelection = lassoSelection != null,
                            canUndo = canUndoAnnotation,
                            canRedo = canRedoAnnotation,
                            onSelectTool = { tool ->
                                if (activeTool != tool) previousTool = activeTool
                                activeTool = tool
                                gestureState.interactionMode = PdfInteractionMode.PEN
                                if (tool != PdfAnnotationTool.LASSO) {
                                    lassoSelection = null
                                }
                            },
                            onUpdateToolSettings = onUpdateToolSettings,
                            onUpdateHandwritingSettings = onUpdateHandwritingSettings,
                            onSelectEraserBehavior = { eraserBehaviorMode = it },
                            onSelectMarkupSubTool = { markupSubTool = it },
                            onClearCurrentPageAnnotations = {
                                onClearPageAnnotations(currentPageNumber)
                            },
                            onDeleteLassoSelection = {
                                val sel = lassoSelection ?: return@PdfAnnotationToolbar
                                val toDelete = fileAnnotations.filter { it.id in sel.selectedAnnotationIds }
                                if (toDelete.isNotEmpty()) {
                                    liveDrawingState.recordOptimisticDeletes(sel.pageNumber, sel.selectedAnnotationIds)
                                    onDeleteAnnotations(toDelete)
                                }
                                lassoSelection = null
                            },
                            onClearLassoSelection = {
                                lassoSelection = null
                            },
                            onUndo = performSingleUndo,
                            onRedo = performSingleRedo,
                            onOpenStylusSettings = { showStylusSettingsDialog = true },
                            activeShapeKind = activeShapeKind,
                            onSelectShapeKind = { activeShapeKind = it },
                            customPenPresets = customPenPresets,
                            favoritePenColors = favoritePenColors,
                            onApplyCustomPenPreset = { preset ->
                                if (activeTool != preset.settings.tool) previousTool = activeTool
                                activeTool = preset.settings.tool
                                gestureState.interactionMode = PdfInteractionMode.PEN
                                onUpdateToolSettings(preset.settings)
                            },
                            onSaveCustomPenPreset = onSaveCustomPenPreset,
                            onDeleteCustomPenPreset = onDeleteCustomPenPreset,
                            onToggleFavoriteColor = onToggleFavoritePenColor,
                            hasLassoClipboard = lassoClipboard.isNotEmpty(),
                            onCopyLassoSelection = {
                                val sel = lassoSelection ?: return@PdfAnnotationToolbar
                                val copied = fileAnnotations.filter { it.id in sel.selectedAnnotationIds }
                                if (copied.isNotEmpty()) {
                                    lassoClipboard = copied
                                    stylusToastMessage = if (isAr) "تم نسخ ${copied.size} عنصر" else "Copied ${copied.size} item(s)"
                                }
                            },
                            onPasteLassoSelection = {
                                if (lassoClipboard.isNotEmpty()) {
                                    val now = System.currentTimeMillis()
                                    val pastedList = lassoClipboard.map { orig ->
                                        orig.translatedBy(0.03f, 0.03f).copy(
                                            id = "ann_${UUID.randomUUID().toString().replace("-", "").take(12)}",
                                            pageNumber = currentPageNumber,
                                            createdAtMillis = now,
                                            updatedAtMillis = now
                                        )
                                    }
                                    pastedList.forEach { ann ->
                                        liveDrawingState.commitStrokeOptimistically(ann)
                                        onAddAnnotation(ann)
                                    }
                                    val union = NormalizedPdfRect.unionAll(pastedList.map { it.boundingBox })
                                    lassoSelection = LassoSelectionState(
                                        pageNumber = currentPageNumber,
                                        lassoPolygon = emptyList(),
                                        selectedAnnotationIds = pastedList.map { it.id }.toSet(),
                                        selectionBounds = union
                                    )
                                    stylusToastMessage = if (isAr) "تم اللصق في ص $currentPageNumber" else "Pasted on p.$currentPageNumber"
                                }
                            },
                            onQuickSwapPenEraser = {
                                gestureState.interactionMode = PdfInteractionMode.PEN
                                if (activeTool == PdfAnnotationTool.ERASER) {
                                    val restore = previousTool.takeIf { it != PdfAnnotationTool.ERASER }
                                        ?: PdfAnnotationTool.FOUNTAIN_PEN
                                    activeTool = restore
                                    stylusToastMessage = if (isAr) "القلم: ${restore.titleAr}" else restore.titleEn
                                } else {
                                    previousTool = activeTool
                                    activeTool = PdfAnnotationTool.ERASER
                                    lassoSelection = null
                                    stylusToastMessage = if (isAr) "الممحاة (Eraser)" else "Eraser"
                                }
                            },
                            language = language,
                            showSettingsPanel = showToolSettingsPopover,
                            onToggleSettingsPanel = { next ->
                                showToolSettingsPopover = next
                                if (next) showBeautifyPopover = false
                            },
                            showBeautifyPanel = showBeautifyPopover,
                            onToggleBeautifyPanel = { next ->
                                showBeautifyPopover = next
                                if (next) showToolSettingsPopover = false
                            },
                            onAddTextNote = { showAddTextNoteDialog = true },
                            onMinimizeToolbar = { showPenStripExpanded = false },
                            dragHandleModifier = Modifier.pointerInput(maxDragX, maxDragY) {
                                detectDragGestures(
                                    onDragEnd = {
                                        // Snap expanded writing strip cleanly to top or bottom edge so it never hovers mid-page
                                        floatingToolbarOffsetY = if (floatingToolbarOffsetY > maxDragY * 0.5f) maxDragY else 0f
                                    }
                                ) { change, dragAmount ->
                                    change.consume()
                                    floatingToolbarOffsetX = (floatingToolbarOffsetX + dragAmount.x).coerceIn(-maxDragX, maxDragX)
                                    floatingToolbarOffsetY = (floatingToolbarOffsetY + dragAmount.y).coerceIn(0f, maxDragY)
                                }
                            }
                        )
                    }
                }

                // Floating 4-Corner Dockable Pen Pill (always draggable to Top-Left, Top-Right, Bottom-Left, Bottom-Right!)
                val showFloatingPenPill = selectedFile != null &&
                    (gestureState.interactionMode == PdfInteractionMode.READ || !showPenStripExpanded)
                val showFloatingUndoRedoPill = selectedFile != null &&
                    (gestureState.interactionMode != PdfInteractionMode.READ || canUndoAnnotation || canRedoAnnotation)

                if (showFloatingPenPill) {
                    val isPenActiveNow = gestureState.interactionMode != PdfInteractionMode.READ
                    FloatingCornerDockableOverlay(
                        corner = localPenCorner,
                        viewportWidthPx = viewportWidthPx,
                        viewportHeightPx = viewportHeightPx,
                        edgeMarginPx = floatingEdgeMarginPx,
                        extraVerticalStackOffsetPx = 0f,
                        onCornerSnapped = { snapped ->
                            localPenCorner = snapped
                            onPenFloatingCornerChanged(snapped)
                        }
                    ) { dragMod ->
                        Surface(
                            onClick = {
                                if (gestureState.interactionMode == PdfInteractionMode.READ) {
                                    gestureState.interactionMode = PdfInteractionMode.PEN
                                    showPenStripExpanded = true
                                } else {
                                    showPenStripExpanded = true
                                }
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = if (isPenActiveNow) {
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
                            } else {
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
                            },
                            border = BorderStroke(
                                width = if (isPenActiveNow) 1.3.dp else 1.dp,
                                color = if (isPenActiveNow) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)
                                }
                            ),
                            shadowElevation = 6.dp,
                            modifier = dragMod.testTag("pdf_toolbar_restore_fab")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DragIndicator,
                                    contentDescription = if (isAr) "اسحب لنقل زر القلم لإحدى الزوايا" else "Drag pen control to any corner",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.size(14.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(Color(activeToolSettings.colorArgb))
                                )
                                Icon(
                                    imageVector = Icons.Default.Draw,
                                    contentDescription = if (isAr) "إظهار شريط أدوات الكتابة" else "Show Writing Toolbar",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    text = if (isPenActiveNow) {
                                        if (isAr) activeTool.titleAr else activeTool.titleEn
                                    } else {
                                        if (isAr) "قلم" else "Pen"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                // Floating 4-Corner Dockable Undo / Redo Pill (persists chosen corner & auto-avoids Pen pill overlap!)
                if (showFloatingUndoRedoPill) {
                    val stackOffset = if (showFloatingPenPill && localUndoRedoCorner == localPenCorner) {
                        floatingStackSpacingPx
                    } else {
                        0f
                    }
                    FloatingCornerDockableOverlay(
                        corner = localUndoRedoCorner,
                        viewportWidthPx = viewportWidthPx,
                        viewportHeightPx = viewportHeightPx,
                        edgeMarginPx = floatingEdgeMarginPx,
                        extraVerticalStackOffsetPx = stackOffset,
                        onCornerSnapped = { snapped ->
                            localUndoRedoCorner = snapped
                            onUndoRedoFloatingCornerChanged(snapped)
                        }
                    ) { dragMod ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)),
                            shadowElevation = 5.dp,
                            modifier = dragMod.testTag("pdf_floating_undo_redo_pill")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 6.dp, end = 2.dp, top = 2.dp, bottom = 2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DragIndicator,
                                    contentDescription = if (isAr) "اسحب لنقل التراجع والإعادة لإحدى الزوايا" else "Drag Undo/Redo to any corner",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.size(14.dp)
                                )
                                IconButton(
                                    onClick = performSingleUndo,
                                    enabled = canUndoAnnotation,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .testTag("pdf_floating_undo_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Undo,
                                        contentDescription = if (isAr) "تراجع خطوة واحدة" else "Undo one step",
                                        tint = if (canUndoAnnotation) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.34f)
                                        },
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                VerticalDivider(
                                    modifier = Modifier.height(18.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                )
                                IconButton(
                                    onClick = performSingleRedo,
                                    enabled = canRedoAnnotation,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .testTag("pdf_floating_redo_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Redo,
                                        contentDescription = if (isAr) "إعادة خطوة واحدة" else "Redo one step",
                                        tint = if (canRedoAnnotation) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.34f)
                                        },
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Floating Contextual Text-Selection Bar (Copy / Highlight / Underline / Strike / Sticky Note / AI / Search / Extract)
                val currentSelSnapshot = activeSelection
                val selLayout = currentSelSnapshot?.let { loadedPageLayouts[it.pageNumber] }
                if (selectedFile != null && currentSelSnapshot != null && selLayout != null) {
                    val selectedTextStr = remember(selLayout, currentSelSnapshot) {
                        PdfTextSelectionEngine.extractSelectedText(selLayout, currentSelSnapshot)
                    }
                    if (selectedTextStr.isNotBlank()) {
                        PdfSelectionActionToolbar(
                            selectedText = selectedTextStr,
                            activeScope = currentSelSnapshot.scope,
                            language = language,
                            onChangeScope = { newScope ->
                                val baseAnchor = selectionAnchorWordIdx.takeIf { it in selLayout.words.indices }
                                    ?: currentSelSnapshot.normalizedStart
                                val expanded = PdfTextSelectionEngine.expandSelection(selLayout, baseAnchor, newScope)
                                if (expanded != null) {
                                    activeSelection = expanded
                                }
                            },
                            onCopy = {
                                clipboardManager.setText(AnnotatedString(selectedTextStr))
                                activeSelection = null
                                stylusToastMessage = if (isAr) "تم نسخ النص المحدد" else "Copied selected text"
                            },
                            onHighlight = {
                                val lineRects = PdfTextSelectionEngine.computeSelectionLineRects(selLayout, currentSelSnapshot)
                                val pts = PdfTextSelectionEngine.selectionRectsToMarkupPoints(lineRects, 0.50f)
                                if (pts.isNotEmpty()) {
                                    val hlSettings = toolSettingsMap[PdfAnnotationTool.HIGHLIGHTER]
                                        ?: PenToolSettings.defaultFor(PdfAnnotationTool.HIGHLIGHTER)
                                    val avgBand = (lineRects.map { it.height }.average().toFloat() * 0.95f)
                                        .coerceIn(0.014f, 0.045f)
                                    val ann = PdfPageAnnotation(
                                        subjectId = selectedFile.subjectId,
                                        pdfFileId = selectedFile.id,
                                        pageNumber = currentSelSnapshot.pageNumber,
                                        tool = PdfAnnotationTool.HIGHLIGHTER,
                                        colorArgb = hlSettings.colorArgb,
                                        strokeWidthNormalized = avgBand,
                                        opacity = hlSettings.opacity.coerceIn(0.22f, 0.45f),
                                        pressureSensitive = false,
                                        anchoredText = selectedTextStr.take(500),
                                        points = pts
                                    )
                                    liveDrawingState.commitStrokeOptimistically(ann)
                                    onAddAnnotation(ann)
                                }
                                activeSelection = null
                            },
                            onUnderline = {
                                val lineRects = PdfTextSelectionEngine.computeSelectionLineRects(selLayout, currentSelSnapshot)
                                val pts = PdfTextSelectionEngine.selectionRectsToMarkupPoints(lineRects, 0.92f)
                                if (pts.isNotEmpty()) {
                                    val ann = PdfPageAnnotation(
                                        subjectId = selectedFile.subjectId,
                                        pdfFileId = selectedFile.id,
                                        pageNumber = currentSelSnapshot.pageNumber,
                                        tool = PdfAnnotationTool.STANDARD_PEN,
                                        colorArgb = 0xFFD81B60L,
                                        strokeWidthNormalized = 0.006f,
                                        opacity = 0.94f,
                                        pressureSensitive = false,
                                        isUnderlineMarkup = true,
                                        anchoredText = selectedTextStr.take(500),
                                        points = pts
                                    )
                                    liveDrawingState.commitStrokeOptimistically(ann)
                                    onAddAnnotation(ann)
                                }
                                activeSelection = null
                            },
                            onStrikethrough = {
                                val lineRects = PdfTextSelectionEngine.computeSelectionLineRects(selLayout, currentSelSnapshot)
                                val pts = PdfTextSelectionEngine.selectionRectsToMarkupPoints(lineRects, 0.50f)
                                if (pts.isNotEmpty()) {
                                    val ann = PdfPageAnnotation(
                                        subjectId = selectedFile.subjectId,
                                        pdfFileId = selectedFile.id,
                                        pageNumber = currentSelSnapshot.pageNumber,
                                        tool = PdfAnnotationTool.STANDARD_PEN,
                                        colorArgb = 0xFFE11D48L,
                                        strokeWidthNormalized = 0.006f,
                                        opacity = 0.94f,
                                        pressureSensitive = false,
                                        isStrikethroughMarkup = true,
                                        anchoredText = selectedTextStr.take(500),
                                        points = pts
                                    )
                                    liveDrawingState.commitStrokeOptimistically(ann)
                                    onAddAnnotation(ann)
                                }
                                activeSelection = null
                            },
                            onCreateStickyNote = {
                                val firstRect = PdfTextSelectionEngine.computeSelectionLineRects(selLayout, currentSelSnapshot).firstOrNull()
                                val anchorPt = if (firstRect != null) {
                                    NormalizedStrokePoint(
                                        x = (firstRect.x + firstRect.width).coerceIn(0.06f, 0.94f),
                                        y = (firstRect.y + firstRect.height * 0.4f).coerceIn(0.06f, 0.94f)
                                    )
                                } else {
                                    NormalizedStrokePoint(0.75f, 0.25f)
                                }
                                pendingStickyNoteAnchor = Triple(currentSelSnapshot.pageNumber, anchorPt, selectedTextStr.take(400))
                                activeSelection = null
                            },
                            onAiAction = { aiAction ->
                                val ctxText = selLayout.fullText.ifBlank {
                                    pagesByNumber[currentSelSnapshot.pageNumber]?.extractedText.orEmpty()
                                }
                                onRunSelectionAiAction(aiAction, selectedTextStr, currentSelSnapshot.pageNumber, ctxText)
                            },
                            onAskAiTutor = {
                                onExplainSelectedSnippet(selectedTextStr)
                                activeSelection = null
                            },
                            onCompareSelected = {
                                onCompareSelectedSnippet(
                                    selectedTextStr,
                                    selectedFile.displayName,
                                    currentSelSnapshot.pageNumber
                                )
                                activeSelection = null
                            },
                            onSearchInDocument = {
                                inDocSearchInitialQuery = selectedTextStr.take(64)
                                showInDocSearchDialog = true
                                activeSelection = null
                            },
                            onExtractToNotes = {
                                onSaveExtractedSelectionNote(selectedFile.displayName, currentSelSnapshot.pageNumber, selectedTextStr)
                                activeSelection = null
                            },
                            onDismiss = { activeSelection = null },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(start = 8.dp, end = 8.dp, bottom = 52.dp)
                        )
                    }
                }

                // Inline AI Selection Result Popup (Translate / Define / Explain) — preserves PDF page, scroll & zoom!
                if (selectedFile != null && selectionAiAction != null) {
                    PdfSelectionAiResultCard(
                        action = selectionAiAction,
                        selectedText = selectionAiSelectedText,
                        pageNumber = selectionAiPageNumber,
                        isLoading = isRunningSelectionAi,
                        resultText = selectionAiResult,
                        errorMessage = selectionAiError,
                        language = language,
                        onCopyResult = {
                            clipboardManager.setText(AnnotatedString(selectionAiResult))
                            stylusToastMessage = if (isAr) "تم نسخ الإجابة" else "Copied AI result"
                        },
                        onAskFollowUp = {
                            onExplainSelectedSnippet("$selectionAiSelectedText\n\n${selectionAiResult.take(400)}")
                            onDismissSelectionAiResult()
                        },
                        onSaveAsStickyNote = {
                            val pinAnn = PdfPageAnnotation(
                                subjectId = selectedFile.subjectId,
                                pdfFileId = selectedFile.id,
                                pageNumber = selectionAiPageNumber,
                                tool = PdfAnnotationTool.STANDARD_PEN,
                                colorArgb = 0xFF38BDF8L,
                                strokeWidthNormalized = 0.005f,
                                opacity = 1f,
                                isStickyNote = true,
                                noteTitle = if (isAr) selectionAiAction.arLabel else selectionAiAction.enLabel,
                                textOverlay = selectionAiResult.take(1000),
                                anchoredText = selectionAiSelectedText.take(400),
                                points = listOf(NormalizedStrokePoint(0.82f, 0.22f))
                            )
                            liveDrawingState.commitStrokeOptimistically(pinAnn)
                            onAddAnnotation(pinAnn)
                            onDismissSelectionAiResult()
                            stylusToastMessage = if (isAr) "تم تثبيت النتيجة كملاحظة لاصقة" else "Pinned as Sticky Note"
                        },
                        onDismiss = onDismissSelectionAiResult,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                    )
                }

                // Floating Stylus Shortcut Action Toast (brief confirmation on Double Tap / Barrel Button)
                androidx.compose.animation.AnimatedVisibility(
                    visible = stylusToastMessage != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.90f),
                        shadowElevation = 4.dp,
                        modifier = Modifier.testTag("stylus_shortcut_feedback_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Gesture,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.inverseOnSurface,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = stylusToastMessage.orEmpty(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.inverseOnSurface
                            )
                        }
                    }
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

    if (showAddToKbDialog && selectedFile != null && onAddPagesToKnowledgeBase != null) {
        AddPagesToKnowledgeBaseDialog(
            documentName = selectedFile.displayName,
            currentPageNumber = currentPageNumber,
            totalPages = safeTotalPages,
            missingPages = missingKnowledgeBasePages,
            isAr = isAr,
            onDismiss = { showAddToKbDialog = false },
            onConfirm = { pages, generateExplanation ->
                showAddToKbDialog = false
                onAddPagesToKnowledgeBase(pages, generateExplanation)
            }
        )
    }

    if (showAddTextNoteDialog && selectedFile != null) {
        AlertDialog(
            onDismissRequest = { showAddTextNoteDialog = false },
            title = {
                Text(
                    if (isAr) "إضافة ملاحظة نصية على الصفحة $currentPageNumber"
                    else "Add Text Note on Page $currentPageNumber"
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isAr) {
                            "ستُحفظ الملاحظة مباشرة على الصفحة ويمكن مسحها أو تحريكها بالتحديد الحر (Lasso) وتضمينها عند التصدير."
                        } else {
                            "Saved directly on the page. Movable via Lasso, erasable, and included in PDF export."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = textNoteDraft,
                        onValueChange = { textNoteDraft = it },
                        placeholder = {
                            Text(if (isAr) "اكتب ملاحظتك الدراسية هنا..." else "Type your study note...")
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 96.dp)
                            .testTag("pdf_text_note_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = textNoteDraft.trim()
                        if (clean.isNotEmpty()) {
                            val existingNotesOnPage = fileAnnotations.count {
                                it.pageNumber == currentPageNumber && it.textOverlay.isNotBlank()
                            }
                            val anchorY = (0.14f + (existingNotesOnPage % 6) * 0.12f).coerceIn(0.08f, 0.84f)
                            val anchorX = (0.10f + ((existingNotesOnPage / 6) % 2) * 0.38f).coerceIn(0.06f, 0.56f)
                            val noteAnn = PdfPageAnnotation(
                                subjectId = selectedFile.subjectId,
                                pdfFileId = selectedFile.id,
                                pageNumber = currentPageNumber,
                                tool = PdfAnnotationTool.STANDARD_PEN,
                                colorArgb = activeToolSettings.colorArgb,
                                strokeWidthNormalized = 0.004f,
                                opacity = 1f,
                                pressureSensitive = false,
                                points = listOf(NormalizedStrokePoint(anchorX, anchorY, 1f)),
                                textOverlay = clean
                            )
                            liveDrawingState.commitStrokeOptimistically(noteAnn)
                            onAddAnnotation(noteAnn)
                            textNoteDraft = ""
                            showAddTextNoteDialog = false
                            stylusToastMessage = if (isAr) "تمت إضافة الملاحظة النصية" else "Text note added"
                        }
                    },
                    enabled = textNoteDraft.isNotBlank(),
                    modifier = Modifier.testTag("confirm_add_text_note_button")
                ) {
                    Text(if (isAr) "إضافة على الصفحة" else "Add Note")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showAddTextNoteDialog = false }) {
                    Text(if (isAr) "إلغاء" else "Cancel")
                }
            }
        )
    }

    if (showStylusSettingsDialog) {
        HandwritingToolSettingsDialog(
            settings = handwritingSettings,
            language = language,
            onUpdateSettings = onUpdateHandwritingSettings,
            onDismiss = { showStylusSettingsDialog = false }
        )
    }

    val targetEditingAnnotation = editingAnnotation
    if (targetEditingAnnotation != null) {
        PdfAnnotationEditorDialog(
            annotation = targetEditingAnnotation,
            language = language,
            onSave = { updated ->
                liveDrawingState.commitStrokeOptimistically(updated)
                onUpdateAnnotation(updated)
                editingAnnotation = null
            },
            onDelete = { toDelete ->
                liveDrawingState.recordOptimisticDeletes(toDelete.pageNumber, setOf(toDelete.id))
                onDeleteAnnotations(listOf(toDelete))
                editingAnnotation = null
            },
            onDismiss = { editingAnnotation = null }
        )
    }

    val stickyAnchor = pendingStickyNoteAnchor
    if (stickyAnchor != null && selectedFile != null) {
        val (notePage, notePt, quotedText) = stickyAnchor
        PdfCreateStickyNoteDialog(
            pageNumber = notePage,
            anchoredQuote = quotedText,
            language = language,
            onConfirm = { title, body, colorArgb ->
                val stickyAnn = PdfPageAnnotation(
                    subjectId = selectedFile.subjectId,
                    pdfFileId = selectedFile.id,
                    pageNumber = notePage,
                    tool = PdfAnnotationTool.STANDARD_PEN,
                    colorArgb = colorArgb,
                    strokeWidthNormalized = 0.005f,
                    opacity = 1f,
                    pressureSensitive = false,
                    isStickyNote = true,
                    noteTitle = title,
                    textOverlay = body,
                    anchoredText = quotedText,
                    points = listOf(notePt)
                )
                liveDrawingState.commitStrokeOptimistically(stickyAnn)
                onAddAnnotation(stickyAnn)
                pendingStickyNoteAnchor = null
                stylusToastMessage = if (isAr) "تمت إضافة الملاحظة اللاصقة" else "Sticky note pinned"
            },
            onDismiss = { pendingStickyNoteAnchor = null }
        )
    }

    if (showInDocSearchDialog && selectedFile != null) {
        PdfInDocumentSearchDialog(
            initialQuery = inDocSearchInitialQuery,
            documentName = selectedFile.displayName,
            pages = allDocumentPages,
            language = language,
            onJumpToPage = onSelectPage,
            onDismiss = { showInDocSearchDialog = false }
        )
    }
}

@Composable
private fun PdfContinuousPageSurface(
    pdfFileId: String,
    pageNumber: Int,
    totalPages: Int,
    basePageWidthDp: Dp,
    pdfLocalFile: File?,
    pdfPageRenderer: PdfPageRenderer?,
    pageEntity: PdfPageEntity?,
    isRecoveringPdfFromCloud: Boolean,
    fallbackCurrentPageBitmap: Bitmap?,
    isFallbackRendering: Boolean,
    gestureState: PdfGestureState,
    liveDrawingState: PdfLiveDrawingState,
    bakedInkCachePool: DocumentBakedInkCachePool,
    handwritingSettings: HandwritingToolSettings,
    pageAnnotations: List<PdfPageAnnotation>,
    lassoSelection: LassoSelectionState?,
    eraserRadiusNorm: Float,
    laserStrokes: List<TemporaryLaserStroke>,
    activeSourceHighlight: ActiveSourceHighlight?,
    pageTextLayout: PdfPageTextLayout?,
    activeSelection: PdfTextSelectionRange?,
    isScrollInProgress: () -> Boolean,
    onLongPressSelectWord: (pageNumber: Int, normX: Float, normY: Float) -> Unit,
    onLongPressDragExpand: (pageNumber: Int, normX: Float, normY: Float) -> Unit,
    onHandleDragStart: (pageNumber: Int, isStartHandle: Boolean) -> Unit,
    onDragSelectionHandle: (pageNumber: Int, isStartHandle: Boolean, normX: Float, normY: Float) -> Unit,
    onHandleDragEnd: () -> Unit,
    onFingerTapPage: (pageNumber: Int, normX: Float, normY: Float) -> Unit,
    onAspectRatioMeasured: (Int, Float) -> Unit,
    onExpireLaserStrokes: (Long) -> Unit
) {
    val fileMeta = remember(pdfFileId, pdfLocalFile?.absolutePath, isRecoveringPdfFromCloud) {
        val f = pdfLocalFile
        val exists = f != null && f.exists() && f.length() > 0L
        val mod = if (exists) f?.lastModified() ?: 0L else 0L
        exists to mod
    }
    val fileExists = fileMeta.first
    val fileModified = fileMeta.second

    // Preserve previous crisp bitmap during zoomBucket upgrades -> ZERO white flash when zooming!
    var lastValidBitmap by remember(pdfFileId, pageNumber) {
        mutableStateOf(
            pdfLocalFile?.takeIf { fileExists }?.let { file ->
                pdfPageRenderer?.getCachedPageBitmap(file, pageNumber, 960, 1.0f)
            } ?: fallbackCurrentPageBitmap
        )
    }
    var isPageRenderInFlight by remember(pdfFileId, pageNumber, fileExists) {
        mutableStateOf(fileExists && lastValidBitmap == null)
    }

    DisposableEffect(pdfFileId, pageNumber) {
        onDispose {
            lastValidBitmap = null
        }
    }

    // Quantize zoom scale into discrete resolution buckets so pinch changes reuse cached bitmaps smoothly
    // without recomposing every visible PDF page on scroll start/stop!
    val zoomBucket by remember {
        derivedStateOf {
            when {
                gestureState.zoomScale < 1.30f -> 1.0f
                gestureState.zoomScale < 1.90f -> 1.45f
                gestureState.zoomScale < 2.65f -> 1.90f
                else -> 2.35f
            }
        }
    }

    val pageBitmap by produceState<Bitmap?>(
        initialValue = lastValidBitmap ?: pdfLocalFile?.takeIf { fileExists }?.let { file ->
            pdfPageRenderer?.getCachedPageBitmap(file, pageNumber, 960, zoomBucket)
        } ?: fallbackCurrentPageBitmap,
        pdfFileId,
        pageNumber,
        zoomBucket,
        pdfLocalFile?.absolutePath,
        fileExists,
        fileModified
    ) {
        val file = pdfLocalFile
        val renderer = pdfPageRenderer
        if (file != null && renderer != null && fileExists) {
            isPageRenderInFlight = true
            try {
                val cached = renderer.getCachedPageBitmap(file, pageNumber, 960, zoomBucket)
                if (cached != null && !cached.isRecycled) {
                    lastValidBitmap = cached
                    value = cached
                }
                if (zoomBucket > 1.0f) {
                    delay(130L)
                }
                val rendered = renderer.renderPageToBitmap(
                    file = file,
                    pageNumber = pageNumber,
                    maxDimension = 960,
                    zoomScale = zoomBucket
                )
                if (rendered != null && !rendered.isRecycled) {
                    lastValidBitmap = rendered
                    value = rendered
                }
            } finally {
                isPageRenderInFlight = false
            }
        } else {
            isPageRenderInFlight = false
            value = fallbackCurrentPageBitmap
        }
    }

    val displayBitmap = (pageBitmap?.takeIf { !it.isRecycled })
        ?: (lastValidBitmap?.takeIf { !it.isRecycled })
        ?: (fallbackCurrentPageBitmap?.takeIf { !it.isRecycled })

    val aspectRatio = remember(displayBitmap) {
        if (displayBitmap != null && displayBitmap.height > 0) {
            (displayBitmap.width.toFloat() / displayBitmap.height.toFloat()).coerceIn(0.45f, 2.2f)
        } else {
            0.707f // Standard A4 portrait aspect ratio
        }
    }

    LaunchedEffect(pageNumber, aspectRatio) {
        onAspectRatioMeasured(pageNumber, aspectRatio)
    }

    // True zoomed dimensions: LazyColumn handles full vertical scroll with ZERO clipping,
    // and horizontal translationX pans smoothly across the full zoomed width with ZERO clipping!
    val zoomedPageWidthDp = basePageWidthDp * gestureState.zoomScale
    val zoomedPageHeightDp = zoomedPageWidthDp / aspectRatio

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(zoomedPageHeightDp),
        contentAlignment = Alignment.TopCenter
    ) {
        // Seamless continuous document paper surface (no heavy card border or shadow offsets -> 0px nib-to-ink alignment!)
        Box(
            modifier = Modifier
                .requiredWidth(zoomedPageWidthDp)
                .height(zoomedPageHeightDp)
                .graphicsLayer {
                    translationX = gestureState.panOffsetX
                }
                .background(Color.White)
                .pdfFingerPageInteraction(
                    gestureState = gestureState,
                    pageNumber = pageNumber,
                    isScrollInProgress = isScrollInProgress,
                    onLongPressSelectWord = { nx, ny -> onLongPressSelectWord(pageNumber, nx, ny) },
                    onLongPressDragExpand = { nx, ny -> onLongPressDragExpand(pageNumber, nx, ny) },
                    onFingerTap = { nx, ny -> onFingerTapPage(pageNumber, nx, ny) }
                )
                .testTag("pdf_page_surface_$pageNumber")
        ) {
            val directInkModifier = Modifier
                .fillMaxSize()
                .drawDirectPdfInk(
                    pageNumber = pageNumber,
                    savedAnnotations = pageAnnotations,
                    liveDrawingState = liveDrawingState,
                    bakedInkCachePool = bakedInkCachePool,
                    lassoSelection = lassoSelection,
                    eraserRadiusNorm = eraserRadiusNorm,
                    laserStrokes = laserStrokes,
                    activeSourceHighlight = activeSourceHighlight,
                    onExpireLaserStrokes = onExpireLaserStrokes,
                    smoothingLevel = handwritingSettings.smoothingLevel
                )

            val displayImageBitmap = remember(displayBitmap) {
                displayBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
            }

            if (displayImageBitmap != null) {
                // Direct-on-PDF ink rendering: NO separate stacked annotation Canvas layer!
                Image(
                    bitmap = displayImageBitmap,
                    contentDescription = "صفحة PDF رقم $pageNumber",
                    contentScale = ContentScale.FillBounds,
                    modifier = directInkModifier
                )
            } else if (isPageRenderInFlight || isFallbackRendering || isRecoveringPdfFromCloud) {
                Box(
                    modifier = directInkModifier,
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (isRecoveringPdfFromCloud) {
                                "جاري استعادة صفحة $pageNumber من النسخة الاحتياطية..."
                            } else {
                                "صفحة $pageNumber..."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.DarkGray
                        )
                    }
                }
            } else {
                // Fallback paper sheet when binary PDF is absent or text-only backup was restored:
                // Displays restored extracted page text + full stylus annotation support instead of an infinite spinner!
                val restoredText = pageEntity?.extractedText?.trim().orEmpty()
                Box(
                    modifier = directInkModifier.padding(horizontal = 24.dp, vertical = 28.dp)
                ) {
                    if (restoredText.isNotBlank()) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color(0xFFF1F5F9)
                            ) {
                                Text(
                                    text = "محتوى الصفحة $pageNumber المسترجع (يمكنك الكتابة والتظليل بالقلم مباشرة)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF475569),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Text(
                                text = restoredText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFF1E293B),
                                lineHeight = 22.sp
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PictureAsPdf,
                                contentDescription = null,
                                tint = Color(0xFF94A3B8),
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "صفحة $pageNumber جاهزة للكتابة بالقلم",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFF475569),
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "ملف PDF الأصلي غير متوفر محلياً — ملاحظاتك ورسوماتك محفوظة على هذه الصفحة",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF64748B)
                            )
                        }
                    }
                }
            }

            // Finger-driven Text Selection Highlights & Draggable Teardrop Handles (transparent to M-Pencil!)
            if (activeSelection != null &&
                activeSelection.pageNumber == pageNumber &&
                pageTextLayout != null &&
                !pageTextLayout.isEmpty
            ) {
                PdfPageTextSelectionLayer(
                    layout = pageTextLayout,
                    selection = activeSelection,
                    gestureState = gestureState,
                    onHandleDragStart = { isStart ->
                        onHandleDragStart(pageNumber, isStart)
                    },
                    onDragHandle = { isStart, nx, ny ->
                        onDragSelectionHandle(pageNumber, isStart, nx, ny)
                    },
                    onHandleDragEnd = onHandleDragEnd,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Minimal subtle Page Number Corner Pill
            Surface(
                shape = RoundedCornerShape(bottomStart = 6.dp),
                color = Color.Black.copy(alpha = 0.36f),
                modifier = Modifier.align(Alignment.TopEnd)
            ) {
                Text(
                    text = "$pageNumber / $totalPages",
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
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
    eraserRadiusNorm: Float,
    eraserMode: EraserBehaviorMode,
    pageAnnotations: List<PdfPageAnnotation>,
    currentLasso: LassoSelectionState?,
    liveDrawingState: PdfLiveDrawingState,
    onSetLassoDragState: (Boolean, Boolean, NormalizedStrokePoint?) -> Unit,
    onClearLasso: () -> Unit
) {
    liveDrawingState.activePageNumber = pageNumber
    when {
        activeTool.isDrawingTool -> {
            onClearLasso()
            val normWidth = (toolSettings.strokeWidthDp / 420f).coerceIn(0.0012f, 0.068f)
            val meta = PdfPageAnnotation(
                subjectId = subjectId,
                pdfFileId = pdfFileId,
                pageNumber = pageNumber,
                tool = activeTool,
                colorArgb = toolSettings.colorArgb,
                strokeWidthNormalized = normWidth,
                opacity = toolSettings.opacity,
                pressureSensitive = toolSettings.pressureSensitive,
                points = emptyList()
            )
            liveDrawingState.startStroke(meta, point)
        }

        activeTool == PdfAnnotationTool.ERASER -> {
            // Start zero-lag in-memory eraser session using effective (including optimistic) annotations
            onClearLasso()
            val effectiveAnnotations = liveDrawingState.resolveEffectivePageAnnotations(pageNumber, pageAnnotations)
            liveDrawingState.beginEraserSession(pageNumber, effectiveAnnotations)
            liveDrawingState.applyLiveEraseAt(
                point = point,
                eraserRadiusNorm = eraserRadiusNorm,
                eraserMode = eraserMode
            )
        }

        activeTool == PdfAnnotationTool.LASSO -> {
            val activeSel = currentLasso?.takeIf { it.pageNumber == pageNumber }
            val bounds = activeSel?.selectionBounds
            if (activeSel != null && bounds != null) {
                val effectiveAnnotations = liveDrawingState.resolveEffectivePageAnnotations(pageNumber, pageAnnotations)
                val selectedOriginals = effectiveAnnotations.filter { it.id in activeSel.selectedAnnotationIds }
                val handleDist = hypot(point.x - bounds.right, point.y - bounds.bottom)
                if (handleDist <= 0.055f && selectedOriginals.isNotEmpty()) {
                    liveDrawingState.beginLassoDragSession(pageNumber, selectedOriginals)
                    onSetLassoDragState(false, true, point)
                    return
                }
                val expanded = NormalizedPdfRect(
                    x = (bounds.x - 0.02f).coerceAtLeast(0f),
                    y = (bounds.y - 0.02f).coerceAtLeast(0f),
                    width = (bounds.width + 0.04f).coerceAtMost(1f),
                    height = (bounds.height + 0.04f).coerceAtMost(1f)
                )
                if (expanded.contains(point.x, point.y) && selectedOriginals.isNotEmpty()) {
                    liveDrawingState.beginLassoDragSession(pageNumber, selectedOriginals)
                    onSetLassoDragState(true, false, point)
                    return
                }
            }
            onClearLasso()
            onSetLassoDragState(false, false, null)
            liveDrawingState.inProgressLassoPoints.clear()
            liveDrawingState.inProgressLassoPoints.add(point)
            liveDrawingState.invalidateDraw()
        }

        activeTool == PdfAnnotationTool.LASER_POINTER -> {
            onClearLasso()
            liveDrawingState.inProgressLaserPoints.clear()
            liveDrawingState.inProgressLaserPoints.add(point)
            liveDrawingState.invalidateDraw()
        }
    }
}

private fun handlePenStrokeMove(
    pageNumber: Int,
    point: NormalizedStrokePoint,
    activeTool: PdfAnnotationTool,
    stabilization: Float,
    strokeMinDistanceNorm: Float,
    eraserRadiusNorm: Float,
    eraserMode: EraserBehaviorMode,
    pageAnnotations: List<PdfPageAnnotation>,
    currentLasso: LassoSelectionState?,
    isDraggingLassoMove: Boolean,
    isDraggingLassoResize: Boolean,
    lassoDragLastPoint: NormalizedStrokePoint?,
    liveDrawingState: PdfLiveDrawingState,
    onUpdateLassoDragLastPoint: (NormalizedStrokePoint) -> Unit,
    onUpdateLassoSelection: (LassoSelectionState) -> Unit,
    onReplaceAnnotations: (List<PdfPageAnnotation>, List<PdfPageAnnotation>) -> Unit
) {
    when {
        activeTool.isDrawingTool -> {
            liveDrawingState.appendStrokePoint(
                point = point,
                minDistanceNorm = strokeMinDistanceNorm,
                stabilization = stabilization
            )
        }

        activeTool == PdfAnnotationTool.ERASER -> {
            // Pure in-memory 120Hz erasing — committed in ONE atomic DB write on finger/stylus lift!
            if (!liveDrawingState.isErasingPage(pageNumber)) {
                val effectiveAnnotations = liveDrawingState.resolveEffectivePageAnnotations(pageNumber, pageAnnotations)
                liveDrawingState.beginEraserSession(pageNumber, effectiveAnnotations)
            }
            liveDrawingState.applyLiveEraseAt(
                point = point,
                eraserRadiusNorm = eraserRadiusNorm,
                eraserMode = eraserMode
            )
        }

        activeTool == PdfAnnotationTool.LASSO -> {
            val activeSel = currentLasso?.takeIf { it.pageNumber == pageNumber }
            val lastPt = lassoDragLastPoint
            if (activeSel != null && lastPt != null && (isDraggingLassoMove || isDraggingLassoResize)) {
                val dx = point.x - lastPt.x
                val dy = point.y - lastPt.y
                if (abs(dx) < 0.002f && abs(dy) < 0.002f) return

                // Pure in-memory 120Hz preview — committed in ONE atomic DB/Undo write on pen/finger lift!
                if (!liveDrawingState.isDraggingLassoOnPage(pageNumber)) {
                    val effectiveAnnotations = liveDrawingState.resolveEffectivePageAnnotations(pageNumber, pageAnnotations)
                    val initialSelected = effectiveAnnotations.filter { it.id in activeSel.selectedAnnotationIds }
                    if (initialSelected.isEmpty()) return
                    liveDrawingState.beginLassoDragSession(pageNumber, initialSelected)
                }
                val currentSelected = liveDrawingState.currentLassoDragPreviewList()
                if (currentSelected.isEmpty()) return

                if (isDraggingLassoMove) {
                    val moved = currentSelected.map { it.translated(dx, dy) }
                    liveDrawingState.updateLassoDragPreview(moved)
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
                    val resized = currentSelected.map { it.scaled(pivot, scaleX, scaleY) }
                    liveDrawingState.updateLassoDragPreview(resized)
                    val newBounds = NormalizedPdfRect.unionAll(resized.map { it.boundingBox })
                    onUpdateLassoSelection(activeSel.copy(selectionBounds = newBounds))
                    onUpdateLassoDragLastPoint(point)
                }
            } else {
                val last = liveDrawingState.inProgressLassoPoints.lastOrNull()
                if (last == null || hypot(point.x - last.x, point.y - last.y) >= 0.0025f) {
                    liveDrawingState.inProgressLassoPoints.add(point)
                    liveDrawingState.invalidateDraw()
                }
            }
        }

        activeTool == PdfAnnotationTool.LASER_POINTER -> {
            val last = liveDrawingState.inProgressLaserPoints.lastOrNull()
            if (last == null || hypot(point.x - last.x, point.y - last.y) >= 0.0018f) {
                liveDrawingState.inProgressLaserPoints.add(point)
                liveDrawingState.invalidateDraw()
            }
        }
    }
}

private fun handlePenStrokeEnd(
    pageNumber: Int,
    activeTool: PdfAnnotationTool,
    stabilization: Float,
    autoShapeEnabled: Boolean,
    beautificationSettings: com.example.domain.pdf.HandwritingBeautificationSettings,
    pageAnnotations: List<PdfPageAnnotation>,
    liveDrawingState: PdfLiveDrawingState,
    laserStrokes: MutableList<TemporaryLaserStroke>,
    onSetLassoSelection: (LassoSelectionState?) -> Unit,
    onResetLassoDrag: () -> Unit,
    onAddAnnotation: (PdfPageAnnotation) -> Unit,
    onDeleteAnnotations: (List<PdfPageAnnotation>) -> Unit,
    onReplaceAnnotations: (List<PdfPageAnnotation>, List<PdfPageAnnotation>) -> Unit
) {
    when {
        activeTool.isDrawingTool -> {
            val effectiveRecent = liveDrawingState.resolveEffectivePageAnnotations(pageNumber, pageAnnotations)
            // Zero-flicker optimistic commit: stroke stays drawn continuously while Room persists asynchronously!
            val completed = liveDrawingState.finishStroke(
                stabilization = stabilization,
                autoShapeEnabled = autoShapeEnabled,
                commitOptimistically = true,
                beautificationSettings = beautificationSettings,
                recentPageAnnotations = effectiveRecent
            )
            if (completed != null && completed.points.isNotEmpty()) {
                onAddAnnotation(completed)
            }
        }

        activeTool == PdfAnnotationTool.ERASER -> {
            val diff = liveDrawingState.commitEraserSession()
            if (diff != null) {
                if (diff.createdRemainders.isEmpty() && diff.deletedOriginals.isNotEmpty()) {
                    onDeleteAnnotations(diff.deletedOriginals)
                } else if (diff.deletedOriginals.isNotEmpty() || diff.createdRemainders.isNotEmpty()) {
                    onReplaceAnnotations(diff.deletedOriginals, diff.createdRemainders)
                }
            }
        }

        activeTool == PdfAnnotationTool.LASSO -> {
            onResetLassoDrag()
            val lassoDiff = liveDrawingState.commitLassoDragSession()
            if (lassoDiff != null) {
                onReplaceAnnotations(lassoDiff.first, lassoDiff.second)
            }
            if (liveDrawingState.inProgressLassoPoints.size >= 3) {
                val polygon = liveDrawingState.inProgressLassoPoints.toList()
                val effectiveAnnotations = liveDrawingState.resolveEffectivePageAnnotations(pageNumber, pageAnnotations)
                val matching = effectiveAnnotations.filter { ann ->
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
            liveDrawingState.inProgressLassoPoints.clear()
            liveDrawingState.invalidateDraw()
        }

        activeTool == PdfAnnotationTool.LASER_POINTER -> {
            if (liveDrawingState.inProgressLaserPoints.isNotEmpty()) {
                laserStrokes.add(
                    TemporaryLaserStroke(
                        pageNumber = pageNumber,
                        points = liveDrawingState.inProgressLaserPoints.toList(),
                        finishedAtMillis = System.currentTimeMillis()
                    )
                )
            }
            liveDrawingState.inProgressLaserPoints.clear()
            liveDrawingState.invalidateDraw()
        }
    }
}
