package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.data.backup.ScholarAIBackupManager
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.PdfReadingPositionEntity
import com.example.data.local.PdfStorageManager
import com.example.domain.pdf.ActiveSourceHighlight
import com.example.domain.pdf.CustomPenPreset
import com.example.domain.pdf.EraserBehaviorMode
import com.example.domain.pdf.HandwritingToolSettings
import com.example.domain.pdf.LassoSelectionState
import com.example.domain.pdf.MarkupSubTool
import com.example.domain.pdf.NormalizedStrokePoint
import com.example.domain.pdf.PageViewportRect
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
import com.example.domain.pdf.PenToolSettings
import com.example.domain.pdf.ShapeToolKind
import com.example.domain.pdf.StylusHardwareEventBus
import com.example.domain.pdf.StylusHardwareTrigger
import com.example.domain.pdf.StylusShortcutAction
import com.example.domain.pdf.TemporaryLaserStroke
import com.example.domain.pdf.VisiblePageSnapshot
import com.example.domain.rag.NormalizedPdfRect
import com.example.ui.components.office.OfficeDocumentViewer
import com.example.ui.components.pdf.PdfContinuousPageSurface
import com.example.ui.components.pdf.PdfEmptyStateView
import com.example.ui.components.pdf.PdfExtractedTextView
import com.example.ui.components.pdf.PdfFullscreenCornerControls
import com.example.ui.components.pdf.PdfPageNavigatorSheet
import com.example.ui.components.pdf.PdfReadingControlsBar
import com.example.ui.components.pdf.PdfViewerSheetsHost
import com.example.ui.components.pdf.PdfSourceNavigationBanner
import com.example.ui.components.pdf.PdfViewerTopBar
import com.example.ui.components.pdf.handlePenStrokeEnd
import com.example.ui.components.pdf.handlePenStrokeMove
import com.example.ui.components.pdf.handlePenStrokeStart
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Redesigned, modular Academic PDF Document Viewer & Annotation Workspace.
 *
 * Visual & UX hierarchy:
 * - [PdfViewerTopBar]: Slim header with document name, reading progress badge, Pen toggle,
 *   Search, and one grouped 3-section actions menu (AI & Study / Reading & View / Annotate & Export).
 * - Calm reading canvas with subtle desk contrast, 8dp page separation, and responsive tablet margins.
 * - [PdfReadingControlsBar]: Floating bottom capsule in READ mode (AutoMirrored arrows, Page Navigator
 *   sheet trigger with real thumbnails/marks/index, contextual zoom reset, fullscreen toggle).
 * - Zero duplicate controls: Undo/Redo and Pen restore pills never overlap the expanded toolbar.
 * - All backend rendering, Room persistence, stylus physics, OCR, and AI hooks remain 100% intact.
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
    subjectTitle: String? = null,
    workspaceFiles: List<PdfFileEntity> = emptyList(),
    onBack: (() -> Unit)? = null,
    onSelectWorkspaceFile: ((String) -> Unit)? = null,
    onToggleFilesDrawer: (() -> Unit)? = null,
    onCreateQuickNote: (() -> Unit)? = null,
    onOpenWhiteboardCreator: (() -> Unit)? = null,
    onOpenNotebookCreator: (() -> Unit)? = null,
    onImportImages: (() -> Unit)? = null,
    onImportPdfOnly: (() -> Unit)? = null,
    onImportOfficeOrEpub: (() -> Unit)? = null,
    showWorkspaceSplitControls: Boolean = false,
    splitDisplayMode: WorkspaceSplitDisplayMode = WorkspaceSplitDisplayMode.SPLIT,
    splitRatio: Float = 0.56f,
    onSelectSplitMode: ((WorkspaceSplitDisplayMode, Float?) -> Unit)? = null,
    keepScreenOn: Boolean = false,
    onToggleKeepScreenOn: (() -> Unit)? = null,
    onOpenBatchedExam: (() -> Unit)? = null,
    initialReadingMode: com.example.domain.ecosystem.PdfReadingMode = com.example.domain.ecosystem.PdfReadingMode.CONTINUOUS_VERTICAL,
    initialZoomPreset: com.example.domain.ecosystem.PdfZoomPreset = com.example.domain.ecosystem.PdfZoomPreset.FIT_WIDTH,
    initialNightMode: Boolean = false,
    onReadingModeChanged: ((com.example.domain.ecosystem.PdfReadingMode) -> Unit)? = null,
    onZoomPresetChanged: ((com.example.domain.ecosystem.PdfZoomPreset) -> Unit)? = null,
    onNightModeChanged: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val isAr = language == AppLanguage.AR

    // Phase 8 reading mode, zoom preset, night mode & recently visited history
    var pdfReadingMode by remember(selectedFile?.id, initialReadingMode) { mutableStateOf(initialReadingMode) }
    var pdfZoomPreset by remember(selectedFile?.id, initialZoomPreset) { mutableStateOf(initialZoomPreset) }
    var pdfNightMode by remember(selectedFile?.id, initialNightMode) { mutableStateOf(initialNightMode) }
    var recentlyVisitedPages by remember(selectedFile?.id) { mutableStateOf<List<Int>>(emptyList()) }
    LaunchedEffect(currentPageNumber, selectedFile?.id) {
        if (selectedFile != null && currentPageNumber > 0) {
            recentlyVisitedPages = com.example.domain.pdf.PdfReadingHistoryTracker.recordVisit(
                recentlyVisitedPages,
                currentPageNumber
            )
        }
    }

    // Secondary UI overlays & dialogs
    var showTextOverlay by remember { mutableStateOf(false) }
    var selectedTextSnippet by remember { mutableStateOf("") }
    var showSnippetDialog by remember { mutableStateOf(false) }
    var showToolsOverflowMenu by remember { mutableStateOf(false) }
    var showPageNavigatorSheet by remember { mutableStateOf(false) }
    var showStylusSettingsDialog by remember { mutableStateOf(false) }
    var showAddToKbDialog by remember { mutableStateOf(false) }
    var showClearPageConfirmDialog by remember { mutableStateOf(false) }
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
    var isReadingBarVisible by remember { mutableStateOf(false) }
    var manualReadingBarOverride by remember { mutableStateOf<Boolean?>(null) }
    var lastObservedPageForBar by remember(selectedFile?.id) { mutableIntStateOf(currentPageNumber) }
    val penTapTimes = remember { ArrayDeque<Long>() }

    // Per-document interactive text selection & note editing state
    val loadedPageLayouts = remember(selectedFile?.id) { mutableStateMapOf<Int, PdfPageTextLayout>() }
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

    // Resilient local file resolution + optional Cloud Backup recovery
    var recoveredLocalFile by remember(selectedFile?.id, selectedFile?.localPath, pdfLocalFile?.absolutePath) {
        mutableStateOf(pdfLocalFile)
    }
    var isRecoveringPdfFromCloud by remember(selectedFile?.id) { mutableStateOf(false) }

    LaunchedEffect(selectedFile?.id, selectedFile?.localPath, pdfLocalFile?.absolutePath) {
        val currentFileEntity = selectedFile ?: return@LaunchedEffect
        val resolvedNow = withContext(Dispatchers.IO) {
            pdfLocalFile?.takeIf { it.exists() && it.length() > 0L }
                ?: PdfStorageManager.resolveLocalPdfFile(context, currentFileEntity)
                    ?.takeIf { it.exists() && it.length() > 0L }
        }
        if (resolvedNow != null) {
            recoveredLocalFile = resolvedNow
            isRecoveringPdfFromCloud = false
        } else {
            isRecoveringPdfFromCloud = true
            val cloudRecovered = withContext(Dispatchers.IO) {
                runCatching {
                    ScholarAIBackupManager.getInstance(context)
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

    // Gesture, live ink & cache state
    val gestureState = rememberPdfGestureState(initialMode = PdfInteractionMode.READ)
    val liveDrawingState = rememberPdfLiveDrawingState()
    val bakedInkCachePool = rememberDocumentBakedInkCachePool(selectedFile?.id.orEmpty())

    var activeTool by remember { mutableStateOf(PdfAnnotationTool.FOUNTAIN_PEN) }
    var previousTool by remember { mutableStateOf(PdfAnnotationTool.FOUNTAIN_PEN) }
    var activeShapeKind by remember { mutableStateOf(ShapeToolKind.AUTO) }
    var hardwareEraserOverride by remember { mutableStateOf(false) }
    val syncHardwareEraserOverride = remember { AtomicBoolean(false) }
    var eraserBehaviorMode by remember { mutableStateOf(EraserBehaviorMode.PARTIAL_SPLIT) }
    var markupSubTool by remember { mutableStateOf(MarkupSubTool.TEXT_HIGHLIGHT) }
    var lastTinyDotAddedAtMs by remember { mutableLongStateOf(0L) }
    var lastStylusTriggerType by remember { mutableStateOf<StylusHardwareTrigger?>(null) }
    var lastStylusTriggerAtMs by remember { mutableLongStateOf(0L) }
    var lastUndoActionAtMs by remember { mutableLongStateOf(0L) }
    var lastRedoActionAtMs by remember { mutableLongStateOf(0L) }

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

    // Lasso state & laser strokes
    var lassoSelection by remember { mutableStateOf<LassoSelectionState?>(null) }
    var lassoClipboard by remember { mutableStateOf<List<PdfPageAnnotation>>(emptyList()) }
    var isDraggingLassoMove by remember { mutableStateOf(false) }
    var isDraggingLassoResize by remember { mutableStateOf(false) }
    var lassoDragLastPoint by remember { mutableStateOf<NormalizedStrokePoint?>(null) }
    val laserStrokes = remember { mutableStateListOf<TemporaryLaserStroke>() }

    val pageAspectRatios = remember(selectedFile?.id) { mutableMapOf<Int, Float>() }
    val onAspectRatioMeasuredCallback = remember(selectedFile?.id) {
        { pageNum: Int, ratio: Float -> pageAspectRatios[pageNum] = ratio }
    }

    val safeTotalPages = totalPages.coerceAtLeast(1)
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (currentPageNumber - 1).coerceIn(0, (safeTotalPages - 1).coerceAtLeast(0))
    )
    val coroutineScope = rememberCoroutineScope()
    var programmaticScrollTarget by remember { mutableIntStateOf(-1) }
    var lastHandledHighlightEventId by remember { mutableLongStateOf(-1L) }
    var layoutAnchorSuppressUntilMs by remember { mutableLongStateOf(0L) }
    var lastAnchoredViewportWidthPx by remember(selectedFile?.id) { mutableFloatStateOf(0f) }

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

    val executeStylusTrigger: (StylusHardwareTrigger) -> Unit = { trigger ->
        val nowMs = System.currentTimeMillis()
        val isDuplicateHardwareDispatch =
            lastStylusTriggerType == trigger && (nowMs - lastStylusTriggerAtMs) in 0L..320L
        if (!isDuplicateHardwareDispatch) {
            lastStylusTriggerType = trigger
            lastStylusTriggerAtMs = nowMs
            val action = handwritingSettings.actionForTrigger(trigger)
            if (action != StylusShortcutAction.NONE) {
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
                        stylusToastMessage = if (isAr) "تراجع" else "Undo"
                    }
                    StylusShortcutAction.REDO -> {
                        performSingleRedo()
                        stylusToastMessage = if (isAr) "إعادة" else "Redo"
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
                            stylusToastMessage = if (isAr) restore.titleAr else restore.titleEn
                        } else {
                            previousTool = activeTool
                            activeTool = PdfAnnotationTool.ERASER
                            lassoSelection = null
                            liveDrawingState.hoverIsEraser = true
                            liveDrawingState.invalidatePage(liveDrawingState.hoverPageNumber)
                            stylusToastMessage = if (isAr) "الممحاة" else "Eraser"
                        }
                    }
                    StylusShortcutAction.SWITCH_HIGHLIGHTER -> {
                        gestureState.interactionMode = PdfInteractionMode.PEN
                        syncHardwareEraserOverride.set(false)
                        hardwareEraserOverride = false
                        if (activeTool != PdfAnnotationTool.HIGHLIGHTER) previousTool = activeTool
                        activeTool = PdfAnnotationTool.HIGHLIGHTER
                        lassoSelection = null
                        stylusToastMessage = if (isAr) "المظلّل" else "Highlighter"
                    }
                    StylusShortcutAction.SWITCH_LASSO -> {
                        gestureState.interactionMode = PdfInteractionMode.PEN
                        syncHardwareEraserOverride.set(false)
                        hardwareEraserOverride = false
                        if (activeTool != PdfAnnotationTool.LASSO) previousTool = activeTool
                        activeTool = PdfAnnotationTool.LASSO
                        stylusToastMessage = if (isAr) "التحديد الحر" else "Lasso"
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
                        stylusToastMessage = if (isAr) nextMode.titleAr else nextMode.titleEn
                    }
                    StylusShortcutAction.PREVIOUS_TOOL -> {
                        gestureState.interactionMode = PdfInteractionMode.PEN
                        syncHardwareEraserOverride.set(false)
                        hardwareEraserOverride = false
                        val prev = previousTool
                        previousTool = activeTool
                        activeTool = prev
                        stylusToastMessage = if (isAr) prev.titleAr else prev.titleEn
                    }
                }
            }
        }
    }
    val latestExecuteStylusTrigger by rememberUpdatedState(executeStylusTrigger)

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

    // Restore saved reading position (page + scroll offset + pan + zoom)
    LaunchedEffect(selectedFile?.id, readingPositionRestoreNonce, gestureState.viewportWidthPx > 1f) {
        val file = selectedFile
        val saved = activeReadingPosition
        if (file == null || saved == null || saved.documentId != file.id ||
            readingPositionRestoreNonce <= 0L || readingPositionRestoreNonce == lastRestoredReadingNonce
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
                    .firstOrNull { it.index == targetIdx }?.size ?: 0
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

    // Explicit page navigation handler (file switch, Prev/Next, Navigator Sheet, Citation)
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

    // Track dominant center page during genuine user scrolling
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
                    val dist = abs((item.offset + item.size * 0.5f) - viewportCenter)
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
                val suppressed = programmaticScrollTarget != -1 ||
                    isRestoringReadingPosition ||
                    latestIsSplitResizing ||
                    gestureState.isMultiTouchActive ||
                    gestureState.isStylusWritingActive ||
                    System.currentTimeMillis() < layoutAnchorSuppressUntilMs
                if (!suppressed && visiblePage in 1..safeTotalPages && visiblePage != latestCurrentPageNumber) {
                    latestOnVisiblePageScrolled(visiblePage)
                }
            }
    }

    // Continuous debounced viewport persistence
    LaunchedEffect(selectedFile?.id, listState, safeTotalPages) {
        snapshotFlow {
            val firstIdx = listState.firstVisibleItemIndex
            val firstOffset = listState.firstVisibleItemScrollOffset
            val itemSize = listState.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == firstIdx }?.size?.coerceAtLeast(1) ?: 1
            val fraction = (firstOffset.toFloat() / itemSize.toFloat()).coerceIn(0f, 1f)
            Triple((firstIdx + 1) to firstOffset, fraction, gestureState.zoomScale to gestureState.panOffsetX.roundToInt())
        }
            .distinctUntilChanged()
            .collect { (visiblePair, fraction, zoomPair) ->
                val file = latestSelectedFileForPersist ?: return@collect
                val suppressed = isRestoringReadingPosition ||
                    programmaticScrollTarget != -1 ||
                    latestIsSplitResizing ||
                    gestureState.viewportWidthPx <= 1f ||
                    System.currentTimeMillis() < layoutAnchorSuppressUntilMs
                if (!suppressed) {
                    latestOnReadingViewportChanged(
                        file.id, file.subjectId,
                        latestCurrentPageNumber.coerceIn(1, safeTotalPages),
                        visiblePair.first.coerceIn(1, safeTotalPages),
                        visiblePair.second.coerceAtLeast(0),
                        fraction, zoomPair.second, zoomPair.first, false
                    )
                }
            }
    }

    DisposableEffect(selectedFile?.id) {
        val fileSnapshot = selectedFile
        onDispose {
            if (fileSnapshot != null && !isRestoringReadingPosition && gestureState.viewportWidthPx > 1f) {
                val firstIdx = listState.firstVisibleItemIndex
                val firstOffset = listState.firstVisibleItemScrollOffset.coerceAtLeast(0)
                val itemSize = listState.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.index == firstIdx }?.size?.coerceAtLeast(1) ?: 1
                val fraction = (firstOffset.toFloat() / itemSize.toFloat()).coerceIn(0f, 1f)
                latestOnReadingViewportChanged(
                    fileSnapshot.id, fileSnapshot.subjectId,
                    latestCurrentPageNumber.coerceIn(1, safeTotalPages),
                    (firstIdx + 1).coerceIn(1, safeTotalPages),
                    firstOffset, fraction, gestureState.panOffsetX.roundToInt(), gestureState.zoomScale, true
                )
            }
            latestOnFlushReadingPositions()
        }
    }

    // Idle neighbor prefetch
    LaunchedEffect(selectedFile?.id, currentPageNumber, isListScrolling, safeTotalPages) {
        if (isListScrolling) return@LaunchedEffect
        val file = pdfLocalFile ?: return@LaunchedEffect
        val renderer = pdfPageRenderer ?: return@LaunchedEffect
        if (!file.exists() || safeTotalPages <= 1) return@LaunchedEffect
        delay(140L)
        renderer.prefetchNearbyPages(file = file, centerPageNumber = currentPageNumber, totalPages = safeTotalPages, baseDimension = 960, radius = 1)
    }

    // Precision AI Source Anchor jump
    LaunchedEffect(activeSourceHighlight?.eventId, selectedFile?.id, safeTotalPages) {
        val highlight = activeSourceHighlight ?: return@LaunchedEffect
        val currentFile = selectedFile ?: return@LaunchedEffect
        val anchor = highlight.anchor
        if (anchor.documentId.isNotBlank() && currentFile.id != anchor.documentId) return@LaunchedEffect
        if (highlight.eventId == lastHandledHighlightEventId) return@LaunchedEffect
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
        gestureState.setViewportTransform(transform.targetZoomScale, transform.targetPanOffsetX, 0f)
        delay(32L)
        val aspectRatio = pageAspectRatios[anchor.pageNumber] ?: 0.707f
        val scrollOffsetPx = PdfSourceNavigator.computeVerticalScrollOffsetForAnchor(
            anchor = anchor,
            zoomedPageHeightPx = (basePageW * gestureState.zoomScale) / aspectRatio,
            viewportHeightPx = viewportH
        )
        programmaticScrollTarget = anchor.pageNumber
        runCatching { listState.animateScrollToItem(targetIdx, scrollOffsetPx) }
            .onFailure { runCatching { listState.scrollToItem(targetIdx, scrollOffsetPx) } }
        programmaticScrollTarget = -1
    }

    // Smart bottom page-navigation capsule: show only when actively switching pages while un-zoomed
    LaunchedEffect(currentPageNumber, gestureState.zoomScale, selectedFile?.id) {
        if (selectedFile == null || gestureState.zoomScale > 1.05f) {
            isReadingBarVisible = false
            if (manualReadingBarOverride == true) {
                manualReadingBarOverride = null
            }
            lastObservedPageForBar = currentPageNumber
        } else if (currentPageNumber != lastObservedPageForBar) {
            lastObservedPageForBar = currentPageNumber
            manualReadingBarOverride = null
            isReadingBarVisible = true
        }
    }

    LaunchedEffect(isReadingBarVisible, manualReadingBarOverride, currentPageNumber) {
        if (isReadingBarVisible && manualReadingBarOverride != true) {
            delay(2800L)
            isReadingBarVisible = false
        }
    }

    val annotationCountOnCurrentPage = remember(fileAnnotations, currentPageNumber) {
        fileAnnotations.count { it.pageNumber == currentPageNumber }
    }
    val density = LocalDensity.current
    val pageSpacingDp = 8.dp
    val pageSpacingPx = with(density) { pageSpacingDp.toPx() }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("pdf_viewer_pane"),
        shape = RoundedCornerShape(if (isFullscreen) 0.dp else ScholarRadius.md),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = if (isFullscreen) null else BorderStroke(0.5.dp, MaterialTheme.scholarColors.hairlineBorder.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. Integrated Top Header Bar (hidden in fullscreen reading)
            if (!isFullscreen) {
                PdfViewerTopBar(
                    documentTitle = selectedFile?.displayName,
                    hasDocument = selectedFile != null,
                    currentPageNumber = currentPageNumber,
                    totalPages = safeTotalPages,
                    isAr = isAr,
                    interactionMode = gestureState.interactionMode,
                    showTextOverlay = showTextOverlay,
                    isFullscreen = isFullscreen,
                    isOcrRunning = isOcrRunning,
                    isExportingAnnotatedPdf = isExportingAnnotatedPdf,
                    isAddingPagesToKnowledgeBase = isAddingPagesToKnowledgeBase,
                    missingKnowledgeBasePagesCount = missingKnowledgeBasePages.size,
                    canAddPagesToKnowledgeBase = onAddPagesToKnowledgeBase != null,
                    handwritingSettings = handwritingSettings,
                    showToolsMenu = showToolsOverflowMenu,
                    onSetShowToolsMenu = { showToolsOverflowMenu = it },
                    onOpenPageNavigator = { showPageNavigatorSheet = true },
                    onTogglePenMode = {
                        val now = System.currentTimeMillis()
                        while (penTapTimes.isNotEmpty() && now - penTapTimes.first() > 550L) {
                            penTapTimes.removeFirst()
                        }
                        penTapTimes.addLast(now)
                        val isTripleTap = penTapTimes.size >= 3

                        if (gestureState.interactionMode == PdfInteractionMode.READ) {
                            gestureState.interactionMode = PdfInteractionMode.PEN
                            showPenStripExpanded = true
                        } else if (showPenStripExpanded) {
                            showPenStripExpanded = false
                        } else {
                            gestureState.interactionMode = PdfInteractionMode.READ
                            lassoSelection = null
                            liveDrawingState.cancelAllActive()
                        }

                        if (isTripleTap) {
                            penTapTimes.clear()
                            gestureState.interactionMode = PdfInteractionMode.READ
                            lassoSelection = null
                            liveDrawingState.cancelAllActive()
                            val currentlyShown = isReadingBarVisible || manualReadingBarOverride == true
                            if (currentlyShown) {
                                isReadingBarVisible = false
                                manualReadingBarOverride = false
                                stylusToastMessage = if (isAr) "تم إخفاء شريط الصفحات" else "Page bar hidden"
                            } else {
                                manualReadingBarOverride = true
                                isReadingBarVisible = true
                                stylusToastMessage = if (isAr) "تم إظهار شريط الصفحات" else "Page bar shown"
                            }
                        }
                    },
                    onToggleMarkupMode = {
                        if (gestureState.interactionMode == PdfInteractionMode.MARKUP) {
                            gestureState.interactionMode = PdfInteractionMode.READ
                        } else {
                            gestureState.interactionMode = PdfInteractionMode.MARKUP
                            showPenStripExpanded = true
                        }
                    },
                    onOpenSearch = {
                        inDocSearchInitialQuery = ""
                        showInDocSearchDialog = true
                    },
                    onExplainCurrentPage = onExplainThisPage,
                    onOpenAddToKnowledgeBase = { showAddToKbDialog = true },
                    onOpenStylusSettings = { showStylusSettingsDialog = true },
                    onPinStickyNote = {
                        pendingStickyNoteAnchor = Triple(currentPageNumber, NormalizedStrokePoint(0.78f, 0.18f), "")
                    },
                    onToggleTextOverlay = { showTextOverlay = !showTextOverlay },
                    onRunPageOcr = onAnalyzePageOcr,
                    onToggleFullscreen = onToggleFullscreen?.let { toggle ->
                        {
                            showToolSettingsPopover = false
                            toggle()
                        }
                    },
                    onExportAnnotatedPdf = onExportAnnotatedPdf,
                    onRequestClearPageAnnotations = { showClearPageConfirmDialog = true },
                    subjectTitle = subjectTitle,
                    workspaceFiles = workspaceFiles,
                    selectedFileId = selectedFile?.id,
                    onBack = onBack,
                    onSelectWorkspaceFile = onSelectWorkspaceFile,
                    onToggleFilesDrawer = onToggleFilesDrawer,
                    onCreateQuickNote = onCreateQuickNote,
                    onOpenWhiteboardCreator = onOpenWhiteboardCreator,
                    onOpenNotebookCreator = onOpenNotebookCreator,
                    onImportImages = onImportImages,
                    onImportPdfOnly = onImportPdfOnly,
                    onImportOfficeOrEpub = onImportOfficeOrEpub,
                    showWorkspaceSplitControls = showWorkspaceSplitControls,
                    splitDisplayMode = splitDisplayMode,
                    splitRatio = splitRatio,
                    onSelectSplitMode = onSelectSplitMode,
                    keepScreenOn = keepScreenOn,
                    onToggleKeepScreenOn = onToggleKeepScreenOn,
                    onOpenBatchedExam = onOpenBatchedExam,
                    pdfReadingMode = pdfReadingMode,
                    onSelectReadingMode = { nextMode ->
                        pdfReadingMode = nextMode
                        onReadingModeChanged?.invoke(nextMode)
                    },
                    pdfZoomPreset = pdfZoomPreset,
                    onSelectZoomPreset = { nextPreset ->
                        pdfZoomPreset = nextPreset
                        gestureState.resetZoomAndPan()
                        onZoomPresetChanged?.invoke(nextPreset)
                    },
                    pdfNightMode = pdfNightMode,
                    onToggleNightMode = {
                        val next = !pdfNightMode
                        pdfNightMode = next
                        onNightModeChanged?.invoke(next)
                    },
                    onShareDocument = {
                        val file = effectivePdfLocalFile
                        val docName = selectedFile?.displayName.orEmpty().ifBlank { "Document.pdf" }
                        if (file != null && file.exists()) {
                            val mime = when (selectedFile?.docFormat?.uppercase()) {
                                "DOCX" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                                "PPTX" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                                "XLSX" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                                "TXT" -> "text/plain"
                                else -> "application/pdf"
                            }
                            com.example.domain.pdf.PdfPrintAndShareHelper.shareDocumentFile(context, file, docName, mime)
                        }
                    },
                    onPrintDocument = {
                        val file = effectivePdfLocalFile
                        val docName = selectedFile?.displayName.orEmpty().ifBlank { "Document.pdf" }
                        if (file != null && file.exists() && selectedFile?.docFormat.equals("PDF", ignoreCase = true)) {
                            com.example.domain.pdf.PdfPrintAndShareHelper.printPdfFile(context, file, docName)
                        }
                    }
                )
            }

            // 2. Contextual AI Reference Banner
            if (selectedFile != null && !isFullscreen) {
                PdfSourceNavigationBanner(
                    activeSourceHighlight = activeSourceHighlight,
                    previousReadingPosition = previousReadingPosition,
                    isAr = isAr,
                    onReturnToPreviousPosition = onReturnToPreviousPosition,
                    onDismissSourceHighlight = onDismissSourceHighlight
                )
            }

            val isOfficeVisualFormat = selectedFile?.docFormat?.uppercase() in setOf("PPTX", "DOCX", "XLSX")
            // 3. Main Academic Reading Viewport
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .clipToBounds()
                    .then(
                        if (!isOfficeVisualFormat) {
                            Modifier.pdfViewportZoomPanRouter(
                                gestureState = gestureState,
                                palmRejectionStylusOnly = handwritingSettings.palmRejectionStylusOnly,
                                itemSpacingPx = pageSpacingPx,
                                getVisiblePages = {
                                    listState.layoutInfo.visibleItemsInfo.map { item ->
                                        VisiblePageSnapshot(item.index, item.offset, item.size)
                                    }
                                },
                                onApplyAnchoredScroll = { targetIdx, targetOffsetPx ->
                                    listState.requestScrollToItem(
                                        index = targetIdx.coerceIn(0, (safeTotalPages - 1).coerceAtLeast(0)),
                                        scrollOffset = targetOffsetPx.coerceAtLeast(0)
                                    )
                                }
                            )
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                val viewportWidthDp = maxWidth
                val viewportHeightDp = maxHeight
                val horizontalMarginDp = if (viewportWidthDp >= 720.dp) 32.dp else 8.dp
                val basePageWidthDp = (viewportWidthDp - horizontalMarginDp * 2).coerceAtLeast(180.dp)
                val viewportWidthPx = with(density) { viewportWidthDp.toPx().coerceAtLeast(1f) }
                val viewportHeightPx = with(density) { viewportHeightDp.toPx().coerceAtLeast(1f) }
                val basePageWidthPx = with(density) { basePageWidthDp.toPx().coerceAtLeast(1f) }

                LaunchedEffect(viewportWidthPx, viewportHeightPx, basePageWidthPx) {
                    val prevWidth = lastAnchoredViewportWidthPx
                    gestureState.updateViewportSize(viewportWidthPx, viewportHeightPx, basePageWidthPx)
                    if (prevWidth > 1f && abs(viewportWidthPx - prevWidth) > 24f) {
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
                        PdfEmptyStateView(isAr = isAr)
                    }

                    showTextOverlay -> {
                        PdfExtractedTextView(
                            pageNumber = currentPageNumber,
                            extractedText = currentPageEntity?.extractedText.orEmpty(),
                            isAr = isAr,
                            onOpenSnippetDialog = { showSnippetDialog = true },
                            onCloseTextView = { showTextOverlay = false }
                        )
                    }

                    isOfficeVisualFormat -> {
                        val officeFile = pdfLocalFile ?: selectedFile?.localPath?.takeIf { it.isNotBlank() }?.let { File(it) }
                        OfficeDocumentViewer(
                            file = officeFile,
                            docFormat = selectedFile?.docFormat.orEmpty(),
                            currentPageNumber = currentPageNumber,
                            isAr = isAr,
                            onSelectPage = onSelectPage,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    pdfReadingMode == com.example.domain.ecosystem.PdfReadingMode.SINGLE_PAGE &&
                        gestureState.interactionMode == PdfInteractionMode.READ -> {
                        com.example.ui.components.pdf.PdfSinglePagePagerView(
                            pdfFileId = selectedFile.id,
                            pdfLocalFile = effectivePdfLocalFile,
                            pdfPageRenderer = pdfPageRenderer,
                            currentPageNumber = currentPageNumber,
                            totalPages = safeTotalPages,
                            zoomPreset = pdfZoomPreset,
                            nightMode = pdfNightMode,
                            isAr = isAr,
                            onPageChanged = onSelectPage,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    pdfReadingMode == com.example.domain.ecosystem.PdfReadingMode.TWO_PAGE_SPREAD &&
                        gestureState.interactionMode == PdfInteractionMode.READ -> {
                        com.example.ui.components.pdf.PdfTwoPageSpreadPagerView(
                            pdfFileId = selectedFile.id,
                            pdfLocalFile = effectivePdfLocalFile,
                            pdfPageRenderer = pdfPageRenderer,
                            currentPageNumber = currentPageNumber,
                            totalPages = safeTotalPages,
                            zoomPreset = pdfZoomPreset,
                            nightMode = pdfNightMode,
                            isAr = isAr,
                            onPageChanged = onSelectPage,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    else -> {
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

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pdfDocumentStylusDispatcher(
                                    gestureState = gestureState,
                                    handwritingSettings = handwritingSettings,
                                    allowCrossPageContinuation = allowCrossPageForTool,
                                    getVisiblePageRects = {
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
                                        } else emptyList()
                                    },
                                    onAutoEdgeScroll = { deltaPx -> listState.dispatchRawDelta(deltaPx) },
                                    onPageActivated = { activatedPage -> liveDrawingState.activePageNumber = activatedPage },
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
                                    onSingleTapDot = { _, exactPt -> liveDrawingState.collapseActiveStrokeToDot(exactPt) },
                                    onStrokeStart = { pageNum, pt ->
                                        if (showToolSettingsPopover) showToolSettingsPopover = false
                                        if (showBeautifyPopover) showBeautifyPopover = false
                                        val file = latestSelectedFile ?: return@pdfDocumentStylusDispatcher
                                        val toolNow = if (syncHardwareEraserOverride.get()) PdfAnnotationTool.ERASER else latestActiveTool
                                        handlePenStrokeStart(
                                            pageNumber = pageNum,
                                            subjectId = file.subjectId,
                                            pdfFileId = file.id,
                                            point = pt,
                                            activeTool = toolNow,
                                            toolSettings = latestActiveToolSettings,
                                            eraserRadiusNorm = latestHandwritingSettings.effectiveEraserRadiusNorm,
                                            eraserMode = latestEraserBehavior,
                                            pageAnnotations = latestAnnotationsByPage[pageNum].orEmpty(),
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
                                        val effectiveLiveStab = (latestActiveToolSettings.stabilization +
                                            latestHandwritingSettings.beautification.effectiveLiveSmoothingBoost).coerceIn(0f, 0.92f)
                                        val toolNow = if (syncHardwareEraserOverride.get()) PdfAnnotationTool.ERASER else latestActiveTool
                                        handlePenStrokeMove(
                                            pageNumber = pageNum,
                                            point = pt,
                                            activeTool = toolNow,
                                            stabilization = effectiveLiveStab,
                                            strokeMinDistanceNorm = latestHandwritingSettings.effectiveStrokeMinDistanceNorm,
                                            eraserRadiusNorm = latestHandwritingSettings.effectiveEraserRadiusNorm,
                                            eraserMode = latestEraserBehavior,
                                            pageAnnotations = latestAnnotationsByPage[pageNum].orEmpty(),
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
                                        val toolNow = if (syncHardwareEraserOverride.get()) PdfAnnotationTool.ERASER else latestActiveTool
                                        handlePenStrokeEnd(
                                            pageNumber = pageNum,
                                            activeTool = toolNow,
                                            stabilization = latestActiveToolSettings.stabilization,
                                            autoShapeEnabled = latestActiveToolSettings.autoShapeEnabled,
                                            beautificationSettings = latestHandwritingSettings.beautification,
                                            pageAnnotations = latestAnnotationsByPage[pageNum].orEmpty(),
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
                                        val existing = liveDrawingState.inProgressMarkupRect ?: return@pdfDocumentStylusDispatcher
                                        val minX = min(existing.x, currPt.x)
                                        val maxX = max(existing.right, currPt.x)
                                        val minY = min(existing.y, currPt.y - 0.01f)
                                        val maxY = max(existing.bottom, currPt.y + 0.01f)
                                        liveDrawingState.inProgressMarkupRect = NormalizedPdfRect(
                                            minX, minY, (maxX - minX).coerceAtLeast(0.02f), (maxY - minY).coerceAtLeast(0.02f)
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
                                                NormalizedStrokePoint(endPt.x.coerceIn(0.06f, 0.94f), endPt.y.coerceIn(0.06f, 0.94f)),
                                                ""
                                            )
                                            return@pdfDocumentStylusDispatcher
                                        }
                                        if (hypot(endPt.x - startPt.x, endPt.y - startPt.y) >= 0.015f) {
                                            val midY = (startPt.y + endPt.y) * 0.5f
                                            val spanPts = listOf(
                                                NormalizedStrokePoint(min(startPt.x, endPt.x), midY, 1f),
                                                NormalizedStrokePoint(max(startPt.x, endPt.x), midY, 1f)
                                            )
                                            val ann = when (latestMarkupSubTool) {
                                                MarkupSubTool.TEXT_HIGHLIGHT -> {
                                                    val hl = latestToolSettingsMap[PdfAnnotationTool.HIGHLIGHTER]
                                                        ?: PenToolSettings.defaultFor(PdfAnnotationTool.HIGHLIGHTER)
                                                    PdfPageAnnotation(
                                                        subjectId = file.subjectId, pdfFileId = file.id, pageNumber = pageNum,
                                                        tool = PdfAnnotationTool.HIGHLIGHTER, colorArgb = hl.colorArgb,
                                                        strokeWidthNormalized = 0.026f, opacity = hl.opacity.coerceIn(0.20f, 0.45f),
                                                        pressureSensitive = false, points = spanPts
                                                    )
                                                }
                                                MarkupSubTool.TEXT_UNDERLINE -> PdfPageAnnotation(
                                                    subjectId = file.subjectId, pdfFileId = file.id, pageNumber = pageNum,
                                                    tool = PdfAnnotationTool.STANDARD_PEN, colorArgb = 0xFFD81B60L,
                                                    strokeWidthNormalized = 0.008f, opacity = 0.92f,
                                                    pressureSensitive = false, isUnderlineMarkup = true, points = spanPts
                                                )
                                                MarkupSubTool.TEXT_STRIKETHROUGH -> PdfPageAnnotation(
                                                    subjectId = file.subjectId, pdfFileId = file.id, pageNumber = pageNum,
                                                    tool = PdfAnnotationTool.STANDARD_PEN, colorArgb = 0xFFE11D48L,
                                                    strokeWidthNormalized = 0.008f, opacity = 0.92f,
                                                    pressureSensitive = false, isStrikethroughMarkup = true, points = spanPts
                                                )
                                                MarkupSubTool.STICKY_NOTE -> null
                                            }
                                            if (ann != null) {
                                                liveDrawingState.commitStrokeOptimistically(ann)
                                                onAddAnnotation(ann)
                                            }
                                        }
                                    }
                                )
                        ) {
                            LazyColumn(
                                state = listState,
                                userScrollEnabled = allowListSingleFingerScroll,
                                contentPadding = PaddingValues(top = 8.dp, bottom = 76.dp),
                                verticalArrangement = Arrangement.spacedBy(pageSpacingDp),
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
                                    val pageLasers = if (laserStrokes.isEmpty()) emptyList()
                                    else laserStrokes.filter { it.pageNumber == pageNum }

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
                                        isAr = isAr,
                                        isScrollInProgress = { listState.isScrollInProgress },
                                        nightMode = pdfNightMode,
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
                                                        "لا يوجد نص قابل للتحديد — استخدم OCR من خيارات المستند"
                                                    } else {
                                                        "No selectable text — run OCR from Document Actions"
                                                    }
                                                } else {
                                                    val hitWord = PdfTextSelectionEngine.findWordAt(layout, normX, normY, maxRadiusNorm = 0.012f)
                                                    if (hitWord != null) {
                                                        selectionAnchorWordIdx = hitWord.indexInPage
                                                        handleDragPivotWordIdx = -1
                                                        activeSelection = PdfTextSelectionRange(
                                                            pdfFileId = selectedFile.id,
                                                            pageNumber = targetPage,
                                                            startWordIndex = hitWord.indexInPage,
                                                            endWordIndex = hitWord.indexInPage,
                                                            scope = PdfSelectionScope.WORD
                                                        )
                                                    }
                                                }
                                            }
                                        },
                                        onLongPressDragExpand = { targetPage, normX, normY ->
                                            val layout = loadedPageLayouts[targetPage] ?: return@PdfContinuousPageSurface
                                            val anchorIdx = selectionAnchorWordIdx.takeIf { it in layout.words.indices } ?: return@PdfContinuousPageSurface
                                            val nearestIdx = PdfTextSelectionEngine.findNearestWordIndex(layout, normX, normY) ?: return@PdfContinuousPageSurface
                                            activeSelection = PdfTextSelectionRange(
                                                pdfFileId = selectedFile.id, pageNumber = targetPage,
                                                startWordIndex = min(anchorIdx, nearestIdx),
                                                endWordIndex = max(anchorIdx, nearestIdx),
                                                scope = PdfSelectionScope.WORD
                                            )
                                        },
                                        onHandleDragStart = { targetPage, isStartHandle ->
                                            activeSelection?.takeIf { it.pageNumber == targetPage }?.let { sel ->
                                                handleDragPivotWordIdx = if (isStartHandle) sel.normalizedEnd else sel.normalizedStart
                                            }
                                        },
                                        onDragSelectionHandle = { targetPage, isStartHandle, normX, normY ->
                                            val layout = loadedPageLayouts[targetPage] ?: return@PdfContinuousPageSurface
                                            val currentSel = activeSelection?.takeIf { it.pageNumber == targetPage } ?: return@PdfContinuousPageSurface
                                            val nearestIdx = PdfTextSelectionEngine.findNearestWordIndex(layout, normX, normY) ?: return@PdfContinuousPageSurface
                                            val pivot = handleDragPivotWordIdx.takeIf { it in layout.words.indices }
                                                ?: if (isStartHandle) currentSel.normalizedEnd else currentSel.normalizedStart
                                            activeSelection = currentSel.copy(
                                                startWordIndex = min(pivot, nearestIdx),
                                                endWordIndex = max(pivot, nearestIdx),
                                                scope = PdfSelectionScope.WORD
                                            )
                                        },
                                        onHandleDragEnd = { handleDragPivotWordIdx = -1 },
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
                                                    pendingStickyNoteAnchor = Triple(targetPage, NormalizedStrokePoint(normX, normY), "")
                                                }
                                                else -> activeSelection = null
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

                // 4. Expanded Floating Annotation Toolbar (PEN/MARKUP mode only)
                val isAnnotationToolbarVisible = selectedFile != null &&
                    gestureState.interactionMode != PdfInteractionMode.READ &&
                    showPenStripExpanded

                if (isAnnotationToolbarVisible) {
                    val maxDragX = (viewportWidthPx * 0.25f).coerceAtLeast(16f)
                    val maxDragY = (viewportHeightPx - with(density) { 96.dp.toPx() }).coerceAtLeast(32f)
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                            .widthIn(max = 680.dp)
                            .offset {
                                IntOffset(
                                    floatingToolbarOffsetX.coerceIn(-maxDragX, maxDragX).roundToInt(),
                                    floatingToolbarOffsetY.coerceIn(0f, maxDragY).roundToInt()
                                )
                            }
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
                                if (tool != PdfAnnotationTool.LASSO) lassoSelection = null
                            },
                            onUpdateToolSettings = onUpdateToolSettings,
                            onUpdateHandwritingSettings = onUpdateHandwritingSettings,
                            onSelectEraserBehavior = { eraserBehaviorMode = it },
                            onSelectMarkupSubTool = { markupSubTool = it },
                            onClearCurrentPageAnnotations = { showClearPageConfirmDialog = true },
                            onDeleteLassoSelection = {
                                val sel = lassoSelection ?: return@PdfAnnotationToolbar
                                val toDelete = fileAnnotations.filter { it.id in sel.selectedAnnotationIds }
                                if (toDelete.isNotEmpty()) {
                                    liveDrawingState.recordOptimisticDeletes(sel.pageNumber, sel.selectedAnnotationIds)
                                    onDeleteAnnotations(toDelete)
                                }
                                lassoSelection = null
                            },
                            onClearLassoSelection = { lassoSelection = null },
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
                                    lassoSelection = LassoSelectionState(
                                        pageNumber = currentPageNumber,
                                        lassoPolygon = emptyList(),
                                        selectedAnnotationIds = pastedList.map { it.id }.toSet(),
                                        selectionBounds = NormalizedPdfRect.unionAll(pastedList.map { it.boundingBox })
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
                                    stylusToastMessage = if (isAr) restore.titleAr else restore.titleEn
                                } else {
                                    previousTool = activeTool
                                    activeTool = PdfAnnotationTool.ERASER
                                    lassoSelection = null
                                    stylusToastMessage = if (isAr) "الممحاة" else "Eraser"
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

                // 5. Floating Restore Pen Pill — ONLY when actively in PEN/MARKUP mode and collapsed!
                val floatingEdgeMarginPx = with(density) { 10.dp.toPx() }
                val floatingStackSpacingPx = with(density) { 54.dp.toPx() }
                val showCollapsedPenPill = selectedFile != null &&
                    gestureState.interactionMode != PdfInteractionMode.READ &&
                    !showPenStripExpanded

                // 6. Floating Undo/Redo Pill — ONLY when expanded annotation toolbar is NOT showing (zero duplicate!)
                val showFloatingUndoRedoPill = selectedFile != null &&
                    !isAnnotationToolbarVisible &&
                    (canUndoAnnotation || canRedoAnnotation) &&
                    activeSelection == null

                if (showCollapsedPenPill) {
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
                            onClick = { showPenStripExpanded = true },
                            shape = RoundedCornerShape(ScholarRadius.pill),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.75f)),
                            shadowElevation = 3.dp,
                            modifier = dragMod.testTag("pdf_toolbar_restore_fab")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.DragIndicator,
                                    contentDescription = if (isAr) "اسحب لنقل شريط القلم" else "Drag pen pill",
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
                                    Icons.Rounded.Draw,
                                    contentDescription = if (isAr) "إظهار شريط الكتابة" else "Show writing toolbar",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (isAr) activeTool.titleAr else activeTool.titleEn,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                if (showFloatingUndoRedoPill) {
                    val stackOffset = if (showCollapsedPenPill && localUndoRedoCorner == localPenCorner) floatingStackSpacingPx else 0f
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
                            shape = RoundedCornerShape(ScholarRadius.pill),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                            border = BorderStroke(0.75.dp, MaterialTheme.scholarColors.hairlineBorder),
                            shadowElevation = 3.dp,
                            modifier = dragMod.testTag("pdf_floating_undo_redo_pill")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 6.dp, end = 2.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.DragIndicator,
                                    contentDescription = if (isAr) "اسحب لنقل التراجع والإعادة" else "Drag Undo/Redo",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.size(14.dp)
                                )
                                IconButton(
                                    onClick = performSingleUndo,
                                    enabled = canUndoAnnotation,
                                    modifier = Modifier.testTag("pdf_floating_undo_button")
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.Undo,
                                        contentDescription = if (isAr) "تراجع" else "Undo",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                VerticalDivider(
                                    modifier = Modifier.height(18.dp),
                                    color = MaterialTheme.scholarColors.hairlineBorder
                                )
                                IconButton(
                                    onClick = performSingleRedo,
                                    enabled = canRedoAnnotation,
                                    modifier = Modifier.testTag("pdf_floating_redo_button")
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.Redo,
                                        contentDescription = if (isAr) "إعادة" else "Redo",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 7. Fullscreen Corner Exit & Page Badge
                if (isFullscreen && selectedFile != null && onToggleFullscreen != null) {
                    PdfFullscreenCornerControls(
                        currentPageNumber = currentPageNumber,
                        totalPages = safeTotalPages,
                        isAr = isAr,
                        onOpenPageNavigator = { showPageNavigatorSheet = true },
                        onExitFullscreen = onToggleFullscreen,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                    )
                }

                // 8. Smart Bottom Floating Reading Controls Capsule
                // Shows when actively switching pages un-zoomed (auto-hides) or toggled via triple-tapping Pen
                val showReadingCapsule = selectedFile != null &&
                    !isFullscreen &&
                    !showTextOverlay &&
                    !isOfficeVisualFormat &&
                    gestureState.interactionMode == PdfInteractionMode.READ &&
                    gestureState.zoomScale <= 1.05f &&
                    activeSelection == null &&
                    (isReadingBarVisible || manualReadingBarOverride == true)

                androidx.compose.animation.AnimatedVisibility(
                    visible = showReadingCapsule,
                    enter = fadeIn() + slideInVertically { it / 2 },
                    exit = fadeOut() + slideOutVertically { it / 2 },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 10.dp)
                ) {
                    PdfReadingControlsBar(
                        currentPageNumber = currentPageNumber,
                        totalPages = safeTotalPages,
                        zoomScale = gestureState.zoomScale,
                        isAr = isAr,
                        annotationCountOnCurrentPage = annotationCountOnCurrentPage,
                        onPreviousPage = onPreviousPage,
                        onNextPage = onNextPage,
                        onOpenPageNavigator = { showPageNavigatorSheet = true },
                        onResetZoom = { gestureState.resetZoomAndPan() },
                        onToggleFullscreen = onToggleFullscreen
                    )
                }

                // 9. Contextual Text Selection Toolbar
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
                                PdfTextSelectionEngine.expandSelection(selLayout, baseAnchor, newScope)?.let {
                                    activeSelection = it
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
                                    val hl = toolSettingsMap[PdfAnnotationTool.HIGHLIGHTER]
                                        ?: PenToolSettings.defaultFor(PdfAnnotationTool.HIGHLIGHTER)
                                    val ann = PdfPageAnnotation(
                                        subjectId = selectedFile.subjectId, pdfFileId = selectedFile.id,
                                        pageNumber = currentSelSnapshot.pageNumber, tool = PdfAnnotationTool.HIGHLIGHTER,
                                        colorArgb = hl.colorArgb,
                                        strokeWidthNormalized = (lineRects.map { it.height }.average().toFloat() * 0.95f).coerceIn(0.014f, 0.045f),
                                        opacity = hl.opacity.coerceIn(0.22f, 0.45f), pressureSensitive = false,
                                        anchoredText = selectedTextStr.take(500), points = pts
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
                                        subjectId = selectedFile.subjectId, pdfFileId = selectedFile.id,
                                        pageNumber = currentSelSnapshot.pageNumber, tool = PdfAnnotationTool.STANDARD_PEN,
                                        colorArgb = 0xFFD81B60L, strokeWidthNormalized = 0.006f, opacity = 0.94f,
                                        pressureSensitive = false, isUnderlineMarkup = true,
                                        anchoredText = selectedTextStr.take(500), points = pts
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
                                        subjectId = selectedFile.subjectId, pdfFileId = selectedFile.id,
                                        pageNumber = currentSelSnapshot.pageNumber, tool = PdfAnnotationTool.STANDARD_PEN,
                                        colorArgb = 0xFFE11D48L, strokeWidthNormalized = 0.006f, opacity = 0.94f,
                                        pressureSensitive = false, isStrikethroughMarkup = true,
                                        anchoredText = selectedTextStr.take(500), points = pts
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
                                        (firstRect.x + firstRect.width).coerceIn(0.06f, 0.94f),
                                        (firstRect.y + firstRect.height * 0.4f).coerceIn(0.06f, 0.94f)
                                    )
                                } else NormalizedStrokePoint(0.75f, 0.25f)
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
                                onCompareSelectedSnippet(selectedTextStr, selectedFile.displayName, currentSelSnapshot.pageNumber)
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
                                .navigationBarsPadding()
                                .padding(horizontal = 8.dp, vertical = 12.dp)
                        )
                    }
                }

                // 10. Inline AI Selection Result Card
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
                                subjectId = selectedFile.subjectId, pdfFileId = selectedFile.id,
                                pageNumber = selectionAiPageNumber, tool = PdfAnnotationTool.STANDARD_PEN,
                                colorArgb = 0xFF38BDF8L, strokeWidthNormalized = 0.005f, opacity = 1f,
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

                // 11. Subtle Feedback Toast Pill
                androidx.compose.animation.AnimatedVisibility(
                    visible = stylusToastMessage != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.pill),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.94f),
                        shadowElevation = 2.dp,
                        modifier = Modifier.testTag("stylus_shortcut_feedback_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Gesture,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = stylusToastMessage.orEmpty(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }
            }
        }
    }

    // On-demand Page Navigator Sheet (Thumbnails / Marks / Text Index / Slider Jump)
    if (showPageNavigatorSheet && selectedFile != null) {
        PdfPageNavigatorSheet(
            documentName = selectedFile.displayName,
            pdfFileId = selectedFile.id,
            pdfLocalFile = effectivePdfLocalFile,
            pdfPageRenderer = pdfPageRenderer,
            currentPageNumber = currentPageNumber,
            totalPages = safeTotalPages,
            fileAnnotations = fileAnnotations,
            allDocumentPages = allDocumentPages,
            isAr = isAr,
            recentlyVisitedPages = recentlyVisitedPages,
            onJumpToPage = { targetPage ->
                activeSelection = null
                onSelectPage(targetPage)
            },
            onInvalidPageInput = { msg -> stylusToastMessage = msg },
            onDismiss = { showPageNavigatorSheet = false }
        )
    }

    // Centralized Secondary Dialogs Host (with Clear Page confirmation)
    PdfViewerSheetsHost(
        selectedFile = selectedFile,
        currentPageNumber = currentPageNumber,
        totalPages = safeTotalPages,
        language = language,
        allDocumentPages = allDocumentPages,
        fileAnnotations = fileAnnotations,
        activeToolColorArgb = activeToolSettings.colorArgb,
        handwritingSettings = handwritingSettings,
        missingKnowledgeBasePages = missingKnowledgeBasePages,
        liveDrawingState = liveDrawingState,
        showSnippetDialog = showSnippetDialog,
        selectedTextSnippet = selectedTextSnippet,
        onSnippetChange = { selectedTextSnippet = it },
        onDismissSnippetDialog = { showSnippetDialog = false },
        onConfirmExplainSnippet = { clean ->
            onExplainSelectedSnippet(clean)
            selectedTextSnippet = ""
            showSnippetDialog = false
        },
        showAddToKbDialog = showAddToKbDialog,
        onDismissAddToKbDialog = { showAddToKbDialog = false },
        onAddPagesToKnowledgeBase = onAddPagesToKnowledgeBase,
        showAddTextNoteDialog = showAddTextNoteDialog,
        textNoteDraft = textNoteDraft,
        onTextNoteDraftChange = { textNoteDraft = it },
        onDismissAddTextNoteDialog = { showAddTextNoteDialog = false },
        onAddAnnotation = onAddAnnotation,
        onUpdateAnnotation = onUpdateAnnotation,
        onDeleteAnnotations = onDeleteAnnotations,
        showStylusSettingsDialog = showStylusSettingsDialog,
        onUpdateHandwritingSettings = onUpdateHandwritingSettings,
        onDismissStylusSettingsDialog = { showStylusSettingsDialog = false },
        editingAnnotation = editingAnnotation,
        onDismissEditingAnnotation = { editingAnnotation = null },
        pendingStickyNoteAnchor = pendingStickyNoteAnchor,
        onDismissStickyNoteDialog = { pendingStickyNoteAnchor = null },
        showInDocSearchDialog = showInDocSearchDialog,
        inDocSearchInitialQuery = inDocSearchInitialQuery,
        onSelectPage = onSelectPage,
        onDismissInDocSearchDialog = { showInDocSearchDialog = false },
        showClearPageConfirmDialog = showClearPageConfirmDialog,
        onDismissClearPageConfirmDialog = { showClearPageConfirmDialog = false },
        onConfirmClearPageAnnotations = { onClearPageAnnotations(currentPageNumber) },
        onShowToast = { msg -> stylusToastMessage = msg }
    )
}
