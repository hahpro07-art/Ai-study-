package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PanTool
import com.example.ui.components.pdf.ReaderMenuItems
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.width
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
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
import com.example.domain.pdf.NotebookPaperColor
import com.example.domain.pdf.NotebookPaperTemplate
import com.example.domain.pdf.isReaderMedia
import com.example.domain.pdf.isReaderMetadata
import com.example.domain.pdf.isInkLayerDefinition
import com.example.domain.pdf.customInkLayer
import com.example.domain.pdf.NormalizedStrokePoint
import com.example.domain.pdf.PageViewportRect
import androidx.compose.ui.draw.drawWithContent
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
import com.example.ui.components.office.*
import com.example.domain.pdf.PdfPrintAndShareHelper
import com.example.ui.components.pdf.PdfContinuousPageSurface
import com.example.ui.components.pdf.PdfEmptyStateView
import com.example.ui.components.pdf.PdfExtractedTextView
import com.example.ui.components.pdf.PdfFullscreenCornerControls
import com.example.ui.components.pdf.PdfFocusReaderHeader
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
 * - Continuous reading canvas with zero inter-page layout spacing and writable tablet margins.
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
    onRefineRecognizedInk: (List<PdfPageAnnotation>, List<PdfPageAnnotation>) -> Unit = { _, _ -> },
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
    onReorderPdfPage: ((String, Int, Int?, String) -> Unit)? = null,
    onAppendPdfPage: ((NotebookPaperTemplate, NotebookPaperColor, Int) -> Unit)? = null,
    onExpandPdfPageCopy: ((Float) -> Unit)? = null,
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

    val dockAnchor = remember { DockAnchor() }
    val ui = rememberPdfViewerUiState(penFloatingCorner, undoRedoFloatingCorner)
    val doc = remember(selectedFile?.id, selectedFile?.localPath) {
        PdfViewerDocState(
            initialReadingMode = initialReadingMode,
            initialZoomPreset = initialZoomPreset,
            initialNightMode = initialNightMode,
            initialRestoring = activeReadingPosition != null && readingPositionRestoreNonce > 0L,
            initialPdfFile = pdfLocalFile
        )
    }
    LaunchedEffect(initialReadingMode) { doc.pdfReadingMode = initialReadingMode }
    LaunchedEffect(initialZoomPreset) { doc.pdfZoomPreset = initialZoomPreset }
    LaunchedEffect(initialNightMode) { doc.pdfNightMode = initialNightMode }

    LaunchedEffect(currentPageNumber, selectedFile?.id) {
        if (selectedFile != null && currentPageNumber > 0) {
            doc.recentlyVisitedPages = com.example.domain.pdf.PdfReadingHistoryTracker.recordVisit(
                doc.recentlyVisitedPages,
                currentPageNumber
            )
        }
    }
    LaunchedEffect(penFloatingCorner) { ui.localPenCorner = penFloatingCorner }
    LaunchedEffect(undoRedoFloatingCorner) { ui.localUndoRedoCorner = undoRedoFloatingCorner }

    LaunchedEffect(selectedFile?.id, selectedFile?.localPath, pdfLocalFile?.absolutePath) {
        doc.recoveredLocalFile = pdfLocalFile
        val currentFileEntity = selectedFile ?: return@LaunchedEffect
        val resolvedNow = withContext(Dispatchers.IO) {
            pdfLocalFile?.takeIf { it.exists() && it.length() > 0L }
                ?: PdfStorageManager.resolveLocalPdfFile(context, currentFileEntity)
                    ?.takeIf { it.exists() && it.length() > 0L }
        }
        if (resolvedNow != null) {
            doc.recoveredLocalFile = resolvedNow
            doc.isRecoveringPdfFromCloud = false
        } else {
            doc.isRecoveringPdfFromCloud = true
            val cloudRecovered = withContext(Dispatchers.IO) {
                runCatching {
                    ScholarAIBackupManager.getInstance(context)
                        .recoverMissingPdfFileFromCloudIfPossible(currentFileEntity)
                }.getOrNull()?.takeIf { it.exists() && it.length() > 0L }
            }
            if (cloudRecovered != null) {
                doc.recoveredLocalFile = cloudRecovered
            }
            doc.isRecoveringPdfFromCloud = false
        }
    }

    val effectivePdfLocalFile = doc.recoveredLocalFile ?: pdfLocalFile
    val pagesByNumber = remember(allDocumentPages, currentPageEntity) {
        val map = allDocumentPages.associateBy { it.pageNumber }.toMutableMap()
        if (currentPageEntity != null) {
            map[currentPageEntity.pageNumber] = currentPageEntity
        }
        map
    }

    val gestureState = rememberPdfGestureState(initialMode = PdfInteractionMode.READ)
    val revision = selectedFile?.localPath.orEmpty()
    val liveDrawingState = androidx.compose.runtime.key(selectedFile?.id, revision) { rememberPdfLiveDrawingState() }
    LaunchedEffect(selectedFile?.id, revision) {
        ui.lassoSelection = null
        ui.editingAnnotation = null
        ui.pendingStickyNoteAnchor = null
    }
    val bakedInkCachePool = rememberDocumentBakedInkCachePool(selectedFile?.id.orEmpty() + revision)

    LaunchedEffect(liveDrawingState, ui.activeShapeKind) {
        liveDrawingState.activeShapeKind = ui.activeShapeKind
    }
    LaunchedEffect(selectedFile?.id) {
        ui.showRuler = false
        liveDrawingState.clearOptimisticBufferForDocument()
        ui.syncHardwareEraserOverride.set(false)
        ui.hardwareEraserOverride = false
        gestureState.isSelectingTextOrHandle = false
    }
    LaunchedEffect(doc.activeSelection) {
        if (doc.activeSelection == null) {
            gestureState.isSelectingTextOrHandle = false
        }
    }

    val effectiveTool = if (ui.hardwareEraserOverride) PdfAnnotationTool.ERASER else ui.activeTool
    val activeToolSettings = remember(ui.activeTool, toolSettingsMap) {
        toolSettingsMap[ui.activeTool] ?: PenToolSettings.defaultFor(ui.activeTool)
    }

    val onAspectRatioMeasuredCallback = remember(doc) {
        { pageNum: Int, ratio: Float -> doc.pageAspectRatios[pageNum] = ratio }
    }

    val safeTotalPages = totalPages.coerceAtLeast(1)
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (currentPageNumber - 1).coerceIn(0, (safeTotalPages - 1).coerceAtLeast(0))
    )
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(ui.stylusToastMessage) {
        if (ui.stylusToastMessage != null) {
            delay(1600L)
            ui.stylusToastMessage = null
        }
    }

    val performSingleUndo: () -> Unit = {
        val nowMs = System.currentTimeMillis()
        if (nowMs - ui.lastUndoActionAtMs >= 140L) {
            ui.lastUndoActionAtMs = nowMs
            liveDrawingState.cancelAllActive()
            liveDrawingState.clearOptimisticBufferForDocument()
            ui.lassoSelection = null
            onUndoAnnotation()
        }
    }
    val performSingleRedo: () -> Unit = {
        val nowMs = System.currentTimeMillis()
        if (nowMs - ui.lastRedoActionAtMs >= 140L) {
            ui.lastRedoActionAtMs = nowMs
            liveDrawingState.cancelAllActive()
            liveDrawingState.clearOptimisticBufferForDocument()
            ui.lassoSelection = null
            onRedoAnnotation()
        }
    }

    val executeStylusTrigger: (StylusHardwareTrigger) -> Unit = { trigger ->
        dispatchPdfStylusTriggerAction(
            trigger = trigger,
            isAr = isAr,
            handwritingSettings = handwritingSettings,
            gestureState = gestureState,
            liveDrawingState = liveDrawingState,
            ui = ui,
            performSingleUndo = performSingleUndo,
            performSingleRedo = performSingleRedo
        )
    }
    val latestExecuteStylusTrigger by rememberUpdatedState(executeStylusTrigger)

    LaunchedEffect(Unit) {
        StylusHardwareEventBus.events.collect { trigger ->
            latestExecuteStylusTrigger(trigger)
        }
    }

    PdfViewerScrollAndPositionEffects(
        selectedFile = selectedFile,
        currentPageNumber = currentPageNumber,
        safeTotalPages = safeTotalPages,
        explicitPageNavNonce = explicitPageNavNonce,
        activeReadingPosition = activeReadingPosition,
        readingPositionRestoreNonce = readingPositionRestoreNonce,
        activeSourceHighlight = activeSourceHighlight,
        isSplitResizing = isSplitResizing,
        pdfLocalFile = pdfLocalFile,
        pdfPageRenderer = pdfPageRenderer,
        gestureState = gestureState,
        listState = listState,
        ui = ui,
        doc = doc,
        onVisiblePageScrolled = onVisiblePageScrolled,
        onProgrammaticNavigationSettled = onProgrammaticNavigationSettled,
        onLayoutResizeAnchorLock = onLayoutResizeAnchorLock,
        onStylusWritingStateChanged = onStylusWritingStateChanged,
        onReadingViewportChanged = onReadingViewportChanged,
        onFlushReadingPositions = onFlushReadingPositions
    )

    var layerNames by rememberSaveable(selectedFile?.id) { mutableStateOf(arrayListOf<String>()) }
    var selectedCustomLayer by rememberSaveable(selectedFile?.id) { mutableStateOf("") }
    val locks = remember(context) { context.getSharedPreferences("reader_layer_locks", android.content.Context.MODE_PRIVATE) }
    val lockKey = selectedFile?.id.orEmpty()
    var lockedLayers by remember(lockKey) { mutableStateOf(locks.getStringSet(lockKey, null).orEmpty().toSet()) }
    LaunchedEffect(liveDrawingState, lockedLayers) { liveDrawingState.lockedLayers = lockedLayers }
    val customLayers = remember(fileAnnotations) { fileAnnotations.filter { it.isInkLayerDefinition } }
    LaunchedEffect(customLayers, lockedLayers) {
        if (selectedCustomLayer in lockedLayers) selectedCustomLayer = ""
    }
    val hiddenCustom = remember(layerNames) { layerNames.filter { it.startsWith("layer_") }.toSet() }
    val handwritingProfile = handwritingSettings.beautification
    val recognitionLanguage = when (handwritingProfile.writingLanguage) {
        com.example.domain.pdf.HandwritingLanguageMode.ARABIC -> "ar"
        com.example.domain.pdf.HandwritingLanguageMode.ENGLISH -> "en-US"
        else -> if (isAr) "ar" else "en-US"
    }
    val contextualInk = remember(selectedFile?.id, recognitionLanguage, handwritingProfile.enabled) {
        com.example.domain.pdf.ContextualHandwriting()
    }
    var pendingWord by remember(contextualInk) { mutableStateOf(emptyList<PdfPageAnnotation>()) }
    val currentSavedInk by rememberUpdatedState(fileAnnotations)
    val latestRefineCallback by rememberUpdatedState(onRefineRecognizedInk)
    val latestRecognitionPage by rememberUpdatedState(currentPageNumber)
    LaunchedEffect(contextualInk, handwritingProfile.enabled) {
        if (handwritingProfile.enabled && selectedFile != null) contextualInk.prepare(recognitionLanguage)
    }
    LaunchedEffect(contextualInk, pendingWord) {
        if (!handwritingProfile.enabled || pendingWord.isEmpty()) return@LaunchedEffect
        delay(800L)
        if (gestureState.isStylusWritingActive || gestureState.isMultiTouchActive) return@LaunchedEffect
        val snapshot = pendingWord
        val saved = snapshot.mapNotNull { candidate ->
            currentSavedInk.firstOrNull { it.id == candidate.id && it.points == candidate.points && it.pageNumber == candidate.pageNumber }
        }
        if (saved.size == snapshot.size && saved.first().pageNumber == latestRecognitionPage) {
            val refined = kotlinx.coroutines.withTimeoutOrNull(2500L) {
                contextualInk.refine(saved, recognitionLanguage, liveDrawingState.livePageAspectRatio)
            }
            if (refined != null && !gestureState.isStylusWritingActive && saved.first().pageNumber == latestRecognitionPage &&
                saved.all { old -> currentSavedInk.any { it == old } }) latestRefineCallback(saved, refined)
        }
        pendingWord = emptyList()
    }
    val addReaderAnnotation: (PdfPageAnnotation) -> Unit = { annotation ->
        val layer = selectedCustomLayer
        val actual = if (layer.isNotBlank() && !annotation.isReaderMetadata && annotation.customLayerId.isBlank())
            annotation.copy(customLayerId = layer) else annotation
        onAddAnnotation(actual)
    }
    val queueFinishedInk: (PdfPageAnnotation) -> Unit = { actual ->
        if (handwritingProfile.enabled && com.example.domain.pdf.ContextualHandwriting.eligible(actual)) {
            val previous = pendingWord.lastOrNull()
            pendingWord = if (previous != null && actual.createdAtMillis - previous.createdAtMillis in 0..1800 &&
                com.example.domain.pdf.ContextualHandwriting.near(previous, actual)) (pendingWord + actual).takeLast(24)
                else listOf(actual)
        } else pendingWord = emptyList()
    }
    var showLayers by rememberSaveable { mutableStateOf(false) }
    val visibleInkLayers = remember(layerNames) {
        com.example.domain.pdf.PdfInkLayer.entries.filterNot { it.name in layerNames }.toSet()
    }
    LaunchedEffect(liveDrawingState, visibleInkLayers, hiddenCustom) {
        liveDrawingState.setVisibleInkLayers(visibleInkLayers, hiddenCustom)
    }
    LaunchedEffect(liveDrawingState, selectedCustomLayer) {
        liveDrawingState.activeCustomLayerId = selectedCustomLayer
    }
    val annotationCountOnCurrentPage = remember(fileAnnotations, currentPageNumber) {
        fileAnnotations.count { it.pageNumber == currentPageNumber && !it.isReaderMetadata }
    }
    val density = LocalDensity.current
    val pageSpacingPx = 0f // Continuous paper: no inter-page padding, including zoom calculations.

    val officeOutput = remember(selectedFile?.id, selectedFile?.docFormat) { OfficeOutput() }
    val placement = remember(selectedFile?.id, revision) { ObjectPlacement() }
    val latestFileId by rememberUpdatedState(selectedFile?.id)
    var pickerFileId by rememberSaveable { mutableStateOf<String?>(null) }
    var showImageSource by rememberSaveable { mutableStateOf(false) }
    var pendingCaptureName by rememberSaveable { mutableStateOf<String?>(null) }
    fun preparePlacement() {
        ui.showTextOverlay = false
        ui.showToolSettingsPopover = false
        ui.lassoSelection = null
        doc.activeSelection = null
        doc.pdfReadingMode = com.example.domain.ecosystem.PdfReadingMode.CONTINUOUS_VERTICAL
        liveDrawingState.cancelAllActive()
        placement.reset()
    }
    fun importPlacementImage(uri: android.net.Uri, temporaryFile: java.io.File? = null) {
        val file = selectedFile
        if (file == null || pickerFileId != file.id) {
            if (temporaryFile != null) coroutineScope.launch(Dispatchers.IO) { temporaryFile.delete() }
            return
        }
        coroutineScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    com.example.domain.pdf.readAnnotationImage(context, uri)?.let { (bytes, aspect) ->
                        com.example.domain.pdf.createInlineImageAnnotation(file.subjectId, file.id, 1, bytes, aspect) to aspect
                    }
                }
                if (latestFileId != file.id || placement.active) return@launch
                if (result != null) {
                    preparePlacement()
                    placement.aspect = result.second
                    placement.pending = result.first
                } else android.widget.Toast.makeText(context, if (isAr) "تعذر قراءة الصورة" else com.example.core.uiLabel("Could not read image"), android.widget.Toast.LENGTH_SHORT).show()
            } finally {
                if (temporaryFile != null) withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { temporaryFile.delete() }
            }
        }
    }
    val imagePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) importPlacementImage(uri) }

    val cameraCapture = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingCaptureName?.let { name -> java.io.File(context.cacheDir, "camera_captures/$name") }
        pendingCaptureName = null
        if (file != null) {
            if (success) {
                val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                importPlacementImage(uri, file)
            } else coroutineScope.launch(Dispatchers.IO) { file.delete() }
        }
    }
    fun launchPlacementCamera() {
        if (latestFileId == null || pickerFileId != latestFileId) return
        coroutineScope.launch {
            var captureFile: java.io.File? = null
            try {
                val file = withContext(Dispatchers.IO) {
                    val directory = java.io.File(context.cacheDir, "camera_captures").apply { mkdirs() }
                    java.io.File.createTempFile("reader_", ".jpg", directory)
                }
                captureFile = file
                if (pickerFileId != latestFileId) {
                    withContext(Dispatchers.IO) { file.delete() }
                    return@launch
                }
                pendingCaptureName = file.name
                val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                cameraCapture.launch(uri)
            } catch (e: kotlinx.coroutines.CancellationException) {
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { captureFile?.delete() }
                pendingCaptureName = null
                throw e
            } catch (_: Exception) {
                withContext(Dispatchers.IO) { captureFile?.delete() }
                pendingCaptureName = null
                android.widget.Toast.makeText(context, if (isAr) "تعذر فتح الكاميرا" else com.example.core.uiLabel("Could not open camera", language), android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    val cameraPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchPlacementCamera()
        else android.widget.Toast.makeText(context, if (isAr) "يلزم إذن الكاميرا لالتقاط صورة" else com.example.core.uiLabel("Camera permission is required", language), android.widget.Toast.LENGTH_SHORT).show()
    }
    fun message(ar: String, en: String) {
        android.widget.Toast.makeText(context, if (isAr) ar else en, android.widget.Toast.LENGTH_SHORT).show()
    }
    fun outputOffice(print: Boolean) {
        val source = officeOutput.source
        if (source == null) {
            message("افتح عرض المستند وانتظر اكتمال التحميل", com.example.core.uiLabel("Open document view and wait for it to load"))
            return
        }
        if (officeOutput.busy) return
        val name = selectedFile?.displayName.orEmpty().substringBeforeLast('.').ifBlank { "Document" } + ".pdf"
        officeOutput.busy = true
        message("جارٍ تجهيز المستند", com.example.core.uiLabel("Preparing document"))
        coroutineScope.launch {
            try {
                val file = source.renderPdf(fileAnnotations)
                check(if (print) PdfPrintAndShareHelper.printPdfFile(context, file, name)
                    else PdfPrintAndShareHelper.shareDocumentFile(context, file, name))
            } catch (failure: Exception) {
                if (failure is kotlinx.coroutines.CancellationException && failure !is kotlinx.coroutines.TimeoutCancellationException) throw failure
                message("تعذر تجهيز الملف، أعد المحاولة", "${com.example.core.uiLabel("Could not prepare document. Please try again")}.")
            } finally { officeOutput.busy = false }
        }
    }
    fun sharePageImage() {
        if (officeOutput.busy) return
        val doc = selectedFile ?: return
        val localFile = effectivePdfLocalFile ?: return
        val page = currentPageNumber
        officeOutput.busy = true
        coroutineScope.launch {
            try {
                val bitmap = when (doc.docFormat.uppercase()) {
                    "PDF" -> pdfPageRenderer?.renderPageToBitmap(localFile, page, maxDimension = 1800, useCache = false)?.let { original ->
                        if (original.isMutable) original else {
                            try { original.copy(Bitmap.Config.ARGB_8888, true) } finally { original.recycle() }
                        }
                    }
                    "IMAGE", "IMG" -> withContext(Dispatchers.IO) {
                        val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        android.graphics.BitmapFactory.decodeFile(localFile.path, opts)
                        val sample = android.graphics.BitmapFactory.Options().apply {
                            inSampleSize = 1
                            while (maxOf(opts.outWidth, opts.outHeight) / inSampleSize > 2000) inSampleSize *= 2
                        }
                        android.graphics.BitmapFactory.decodeFile(localFile.path, sample)
                    }
                    else -> officeOutput.source?.captureVisiblePage(fileAnnotations, page,
                        doc.docFormat.equals("XLSX", true))
                } ?: error("No page image")
                val image = withContext(Dispatchers.IO) {
                    try {
                        if (doc.docFormat.equals("PDF", true)) {
                            val canvas = android.graphics.Canvas(bitmap)
                            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                            val path = android.graphics.Path()
                            fileAnnotations.filter { it.pageNumber == page }.forEach {
                                drawAnnotationToAndroidCanvas(canvas, it, bitmap.width.toFloat(), bitmap.height.toFloat(), paint, path)
                            }
                        }
                        val destination = File.createTempFile("page-", ".png", File(context.cacheDir, "incoming_docs").apply { mkdirs() })
                        destination.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                        destination
                    } finally { bitmap.recycle() }
                }
                check(PdfPrintAndShareHelper.shareDocumentFile(context, image,
                    doc.displayName.substringBeforeLast('.') + "-$page.png", "image/png"))
            } catch (failure: Exception) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                message("تعذر تجهيز الصورة", com.example.core.uiLabel("Could not export page image"))
            } finally { officeOutput.busy = false }
        }
    }
    fun extractImages() {
        if (officeOutput.busy) return
        val doc = selectedFile ?: return
        val file = effectivePdfLocalFile ?: return
        val page = currentPageNumber
        officeOutput.busy = true
        coroutineScope.launch {
            try {
                val images = com.example.domain.pdf.DocumentImageExport.extract(context, file, doc.docFormat, page)
                if (images.isEmpty()) message("لا توجد صور مضمّنة قابلة للاستخراج", com.example.core.uiLabel("No extractable embedded images"))
                else check(com.example.domain.pdf.DocumentImageExport.share(context, images))
            } catch (failure: Exception) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                message("تعذر استخراج الصور", com.example.core.uiLabel("Could not extract images"))
            } finally { officeOutput.busy = false }
        }
    }
    val officeOptions = remember(selectedFile?.id, selectedFile?.docFormat) { mutableStateOf(false) }
    val supportsOfficeInk = selectedFile?.docFormat?.uppercase() in setOf("PPTX", "DOCX", "XLSX")
    val isOfficeVisualFormat = selectedFile?.docFormat?.uppercase() in setOf("PPTX", "DOCX", "XLSX", "TXT", "IMAGE", "IMG")
    var showPageEdit by rememberSaveable(selectedFile?.id) { mutableStateOf("") }
    var showPageMedia by remember(selectedFile?.id) { mutableStateOf(false) }
    var mediaMode by remember(selectedFile?.id) { mutableStateOf("audio") }
    var mediaPage by remember(selectedFile?.id) { mutableStateOf(currentPageNumber) }
    fun openMedia(mode: String) {
        if (showPageMedia) return
        mediaMode = mode
        mediaPage = currentPageNumber
        showPageMedia = true
    }
    val editablePdf = selectedFile?.docFormat.equals("PDF", true) && !isOfficeVisualFormat
    val sharedMenu = LocalReaderMenu.current
    val menuItems: ReaderItems = { dismiss ->
        ReaderMenuItems(
            dismiss = dismiss, safePage = currentPageNumber, isAr = isAr,
            supportsOfficeInk = supportsOfficeInk,
            officeOptions = if (supportsOfficeInk || selectedFile?.docFormat?.uppercase() in setOf("IMAGE", "IMG")) ({ officeOptions.value = true }) else null,
            hasNativeViewer = isOfficeVisualFormat,
            showTextOverlay = ui.showTextOverlay,
            isOcrRunning = isOcrRunning,
            isAddingPagesToKnowledgeBase = isAddingPagesToKnowledgeBase,
            missingKnowledgeBasePagesCount = missingKnowledgeBasePages.size,
            canAddPagesToKnowledgeBase = onAddPagesToKnowledgeBase != null,
            handwritingSettings = handwritingSettings,
            onOpenAddToKnowledgeBase = { ui.showAddToKbDialog = true },
            onPinStickyNote = {
                ui.pendingStickyNoteAnchor = Triple(currentPageNumber, NormalizedStrokePoint(0.78f, 0.18f), "")
            },
            onToggleTextOverlay = { ui.showTextOverlay = !ui.showTextOverlay },
            onRunPageOcr = onAnalyzePageOcr,
            onToggleFullscreen = onToggleFullscreen?.let { toggle ->
                {
                    ui.showToolSettingsPopover = false
                    toggle()
                }
            },
            onExportAnnotatedPdf = { if (supportsOfficeInk) outputOffice(false) else onExportAnnotatedPdf() },
            onRequestClearPageAnnotations = { ui.showClearPageConfirmDialog = true },
            showWorkspaceSplitControls = sharedMenu == null && showWorkspaceSplitControls && splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF,
            splitDisplayMode = splitDisplayMode,
            splitRatio = splitRatio,
            onSelectSplitMode = onSelectSplitMode,
            onShareDocument = {
                val file = effectivePdfLocalFile
                val docName = selectedFile?.displayName.orEmpty().ifBlank { "Document.pdf" }
                if (file != null && file.exists()) {
                    val mime = when (selectedFile?.docFormat?.uppercase()) {
                        "DOCX" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                        "PPTX" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                        "XLSX" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                        "TXT" -> "text/plain"
                        "IMAGE", "IMG" -> "image/*"
                        else -> "application/pdf"
                    }
                    com.example.domain.pdf.PdfPrintAndShareHelper.shareDocumentFile(context, file, docName, mime)
                }
            },
            onSharePageImage = if (selectedFile != null) ({ sharePageImage() }) else null,
            onPageMedia = if (selectedFile != null) ({ showPageMedia = true }) else null,
            onAppendPdfPage = if (editablePdf && onAppendPdfPage != null) ({ showPageEdit = "append" }) else null,
            onExpandPdfPageCopy = if (editablePdf && onExpandPdfPageCopy != null) ({ showPageEdit = "expand" }) else null,
            onExtractImages = if (selectedFile?.docFormat?.uppercase() in setOf("PDF", "DOCX", "PPTX", "XLSX")) ({ extractImages() }) else null,
            onPrintDocument = {
                val file = effectivePdfLocalFile
                val docName = selectedFile?.displayName.orEmpty().ifBlank { "Document.pdf" }
                if (supportsOfficeInk) outputOffice(true)
                else if (file == null || !file.exists() || !selectedFile?.docFormat.equals("PDF", true) ||
                    !PdfPrintAndShareHelper.printPdfFile(context, file, docName)) {
                    message("الطباعة غير متاحة", com.example.core.uiLabel("Printing unavailable"))
                }
            }
        )
    }
    val latestItems = androidx.compose.runtime.rememberUpdatedState(menuItems)
    androidx.compose.runtime.DisposableEffect(sharedMenu, selectedFile?.id) {
        if (sharedMenu != null && selectedFile != null) sharedMenu.items = latestItems
        onDispose { if (sharedMenu != null && sharedMenu.items === latestItems) sharedMenu.items = null }
    }
    val createAction: @Composable () -> Unit = {
        if (onCreateQuickNote != null || onImportPdfOnly != null || onImportImages != null) {
            var showCreateMenu by remember { mutableStateOf(false) }
            Box {
                DockAction(ReaderIcons.Plus, if (isAr) "إنشاء أو استيراد" else com.example.core.uiLabel("Create or import")) {
                    showCreateMenu = true
                }
                CreationPlusDropdownMenu(
                    expanded = showCreateMenu,
                    language = language,
                    onDismiss = { showCreateMenu = false },
                    onCreateQuickNote = onCreateQuickNote ?: {},
                    onCreateWhiteboard = onOpenWhiteboardCreator ?: {},
                    onCreateNotebook = onOpenNotebookCreator ?: {},
                    onCreateFolder = null,
                    onImportImages = onImportImages ?: {},
                    onImportPdf = onImportPdfOnly ?: {},
                    onImportOfficeOrEpub = onImportOfficeOrEpub ?: {}
                )
            }
        }
    }
    val dockActions: @Composable () -> Unit = {
        val direction = if (isAr) LayoutDirection.Rtl else LayoutDirection.Ltr
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
            val hidden = LocalHiddenDockTools.current
            if ("search" !in hidden) DockAction(ReaderIcons.Search, if (isAr) "بحث في الملف" else com.example.core.uiLabel("Search document")) {
                ui.inDocSearchInitialQuery = ""
                ui.showInDocSearchDialog = true
            }
            if ("create" !in hidden) createAction()
            if (selectedFile != null) {
                if ("sticky" !in hidden) DockAction(Icons.AutoMirrored.Filled.StickyNote2, if (isAr) "ملاحظة لاصقة" else "Sticky note") {
                    ui.pendingStickyNoteAnchor = Triple(currentPageNumber, NormalizedStrokePoint(.5f, .35f), "")
                }
                if ("record" !in hidden) DockAction(Icons.Rounded.Mic, if (isAr) "تسجيل صوتي" else "Record") { openMedia("record") }
            }
            if (gestureState.interactionMode != PdfInteractionMode.READ) {
                DockAction(ReaderIcons.Hand, if (isAr) "وضع القراءة" else com.example.core.uiLabel("Read")) {
                    gestureState.interactionMode = PdfInteractionMode.READ
                    liveDrawingState.cancelAllActive()
                    ui.lassoSelection = null
                    ui.showToolSettingsPopover = false
                }
            }
            if (sharedMenu == null) {
                Box {
                    DockAction(ReaderIcons.Ellipsis, if (isAr) "خيارات المستند" else com.example.core.uiLabel("Document options")) {
                        ui.showToolsOverflowMenu = true
                    }
                    KnowraMenu(ui.showToolsOverflowMenu, { ui.showToolsOverflowMenu = false }) {
                        ReaderSections(isAr) { menuItems { ui.showToolsOverflowMenu = false } }
                    }
                }
            }
        }
    }
    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("pdf_viewer_pane"),
        shape = androidx.compose.ui.graphics.RectangleShape,
        color = MaterialTheme.colorScheme.surface,
        border = null
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (!isFullscreen) {
                PdfViewerTopBar(
                    documentTitle = selectedFile?.displayName,
                    hasDocument = selectedFile != null,
                    currentPageNumber = currentPageNumber,
                    totalPages = safeTotalPages,
                    isAr = isAr,
                    emptyActions = createAction,
                    onOpenPageNavigator = { ui.showPageNavigatorSheet = true },
                    subjectTitle = subjectTitle,
                    workspaceFiles = workspaceFiles,
                    selectedFileId = selectedFile?.id,
                    onBack = onBack,
                    onSelectWorkspaceFile = onSelectWorkspaceFile,
                    onToggleFilesDrawer = onToggleFilesDrawer,
                )
            }

            if (selectedFile != null && !isFullscreen) {
                PdfSourceNavigationBanner(
                    activeSourceHighlight = activeSourceHighlight,
                    previousReadingPosition = previousReadingPosition,
                    isAr = isAr,
                    onReturnToPreviousPosition = onReturnToPreviousPosition,
                    onDismissSourceHighlight = onDismissSourceHighlight
                )
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(if (doc.pdfNightMode) Color(0xFF14181F) else Color.White)
                    .clipToBounds(),
                contentAlignment = Alignment.Center
            ) {
                val viewportWidthDp = maxWidth
                val viewportHeightDp = maxHeight
                val basePageWidthDp = viewportWidthDp.coerceAtLeast(1.dp)
                val viewportWidthPx = with(density) { viewportWidthDp.toPx().coerceAtLeast(1f) }
                val viewportHeightPx = with(density) { viewportHeightDp.toPx().coerceAtLeast(1f) }
                val basePageWidthPx = with(density) { basePageWidthDp.toPx().coerceAtLeast(1f) }

                LaunchedEffect(viewportWidthPx, viewportHeightPx, basePageWidthPx, isOfficeVisualFormat) {
                    gestureState.writableMargins = !isOfficeVisualFormat
                    val prevWidth = doc.lastAnchoredViewportWidthPx
                    gestureState.updateViewportSize(viewportWidthPx, viewportHeightPx, basePageWidthPx)
                    if (prevWidth > 1f && abs(viewportWidthPx - prevWidth) > 24f) {
                        ui.layoutAnchorSuppressUntilMs = System.currentTimeMillis() + 380L
                        val anchorIdx = (currentPageNumber - 1).coerceIn(0, (safeTotalPages - 1).coerceAtLeast(0))
                        if (!isOfficeVisualFormat && listState.layoutInfo.totalItemsCount > 0 && listState.firstVisibleItemIndex != anchorIdx) {
                            ui.programmaticScrollTarget = currentPageNumber
                            runCatching { listState.scrollToItem(anchorIdx) }
                            ui.programmaticScrollTarget = -1
                        }
                    }
                    doc.lastAnchoredViewportWidthPx = viewportWidthPx
                }

                val readingSurface: @Composable (PdfFileEntity, PageViewportRect?) -> Unit = { file, officeRect ->
                    PdfViewerContinuousReadingList(
                        placement = placement,
                        onUpdateAnnotation = onUpdateAnnotation,
                        selectedFile = file,
                        officeRect = officeRect,
                        currentPageNumber = currentPageNumber,
                        safeTotalPages = safeTotalPages,
                        basePageWidthDp = basePageWidthDp,
                        viewportWidthPx = viewportWidthPx,
                        basePageWidthPx = basePageWidthPx,
                        effectivePdfLocalFile = effectivePdfLocalFile,
                        pdfPageRenderer = pdfPageRenderer,
                        renderedBitmap = renderedBitmap,
                        isRendering = isRendering,
                        pagesByNumber = pagesByNumber,
                        fileAnnotations = fileAnnotations,
                        toolSettingsMap = toolSettingsMap,
                        handwritingSettings = handwritingSettings,
                        activeToolSettings = activeToolSettings,
                        effectiveTool = effectiveTool,
                        activeSourceHighlight = activeSourceHighlight,
                        isAr = isAr,
                        gestureState = gestureState,
                        liveDrawingState = liveDrawingState,
                        bakedInkCachePool = bakedInkCachePool,
                        listState = listState,
                        coroutineScope = coroutineScope,
                        ui = ui,
                        doc = doc,
                        onAddAnnotation = addReaderAnnotation,
                        onFinishedInk = queueFinishedInk,
                        onDeleteAnnotations = onDeleteAnnotations,
                        onReplaceAnnotations = onReplaceAnnotations,
                        executeStylusTrigger = executeStylusTrigger,
                        onAspectRatioMeasuredCallback = onAspectRatioMeasuredCallback
                    )
                }

                // Keep viewport gestures on the content sibling, outside the floating control hit path.
                Box(Modifier.fillMaxSize().readerEntrance(selectedFile?.id)
                    .then(
                        if (!isOfficeVisualFormat && !placement.active) {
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
                    ), contentAlignment = Alignment.Center) {
                when {
                    selectedFile == null -> {
                        PdfEmptyStateView(isAr = isAr)
                    }

                    ui.showTextOverlay -> {
                        PdfExtractedTextView(
                            pageNumber = currentPageNumber,
                            extractedText = currentPageEntity?.extractedText.orEmpty(),
                            isAr = isAr,
                            onOpenSnippetDialog = { ui.showSnippetDialog = true },
                            onCloseTextView = { ui.showTextOverlay = false }
                        )
                    }

                    isOfficeVisualFormat -> {
                        androidx.compose.runtime.key(selectedFile.id, selectedFile.docFormat.uppercase()) {
                            val officeFile = effectivePdfLocalFile
                            val ink: @Composable (com.example.ui.components.office.OfficeViewport) -> Unit = { area ->
                                val sheet = if (selectedFile.docFormat.equals("XLSX", true)) currentPageNumber.coerceAtLeast(1) else 1
                                val rect = PageViewportRect(sheet, area.left, area.top, area.width, area.height)
                                if (gestureState.interactionMode != PdfInteractionMode.READ || placement.active || fileAnnotations.isNotEmpty()) {
                                    readingSurface(selectedFile, rect)
                                }
                            }
                            androidx.compose.runtime.CompositionLocalProvider(
                                LocalOfficePenOnly provides handwritingSettings.palmRejectionStylusOnly,
                                LocalOfficeOutput provides officeOutput,
                                LocalOfficeNight provides doc.pdfNightMode,
                                com.example.ui.components.office.LocalOfficeOptions provides officeOptions,
                                com.example.ui.components.office.LocalOfficeWriting provides (gestureState.interactionMode != PdfInteractionMode.READ),
                                com.example.ui.components.office.LocalOfficeInk provides ink
                            ) {
                                OfficeDocumentViewer(
                                    file = officeFile,
                                    docFormat = selectedFile.docFormat,
                                    currentPageNumber = currentPageNumber,
                                    isAr = isAr,
                                    onSelectPage = onSelectPage,
                                    isFullscreen = isFullscreen,
                                    onToggleFullscreen = onToggleFullscreen,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }

                    doc.pdfReadingMode == com.example.domain.ecosystem.PdfReadingMode.SINGLE_PAGE &&
                        gestureState.interactionMode == PdfInteractionMode.READ -> {
                        com.example.ui.components.pdf.PdfSinglePagePagerView(
                            pdfFileId = selectedFile.id,
                            pdfLocalFile = effectivePdfLocalFile,
                            pdfPageRenderer = pdfPageRenderer,
                            currentPageNumber = currentPageNumber,
                            totalPages = safeTotalPages,
                            zoomPreset = doc.pdfZoomPreset,
                            nightMode = doc.pdfNightMode,
                            isAr = isAr,
                            onPageChanged = onSelectPage,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    doc.pdfReadingMode == com.example.domain.ecosystem.PdfReadingMode.TWO_PAGE_SPREAD &&
                        gestureState.interactionMode == PdfInteractionMode.READ -> {
                        com.example.ui.components.pdf.PdfTwoPageSpreadPagerView(
                            pdfFileId = selectedFile.id,
                            pdfLocalFile = effectivePdfLocalFile,
                            pdfPageRenderer = pdfPageRenderer,
                            currentPageNumber = currentPageNumber,
                            totalPages = safeTotalPages,
                            zoomPreset = doc.pdfZoomPreset,
                            nightMode = doc.pdfNightMode,
                            isAr = isAr,
                            onPageChanged = onSelectPage,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    else -> {
                        readingSurface(selectedFile, null)
                    }
                }
                }

                CompositionLocalProvider(LocalDockAnchor provides dockAnchor, LocalExtras provides if (selectedFile == null) null else ReaderExtras(
                    layers = { showLayers = true }, video = { openMedia("video") }, audio = { openMedia("audio") },
                    page = if (editablePdf && onAppendPdfPage != null) ({ showPageEdit = "append" }) else null,
                    pages = { ui.showPageNavigatorSheet = !ui.showPageNavigatorSheet }, pagesVisible = ui.showPageNavigatorSheet
                )) {
                if (selectedFile != null && isFullscreen && onToggleFullscreen == null) {
                    PdfFocusReaderHeader(
                        documentTitle = selectedFile.displayName,
                        currentPageNumber = currentPageNumber,
                        totalPages = safeTotalPages,
                        zoomEvents = gestureState.zoomFeedbackEvents,
                        isAr = isAr,
                        onBack = onBack,
                        onOpenFiles = onToggleFilesDrawer,
                        onOpenPageNavigator = { ui.showPageNavigatorSheet = true },
                        modifier = Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopRight)
                            .zIndex(40f).padding(8.dp)
                    )
                }
                if (selectedFile != null && isFullscreen && onToggleFullscreen == null &&
                    (activeSourceHighlight != null || previousReadingPosition != null)) {
                    PdfSourceNavigationBanner(activeSourceHighlight, previousReadingPosition, isAr,
                        onReturnToPreviousPosition, onDismissSourceHighlight,
                        modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = 380.dp)
                            .zIndex(34f).padding(bottom = 64.dp))
                }
                if (!placement.active) PdfViewerFloatingOverlays(
                    readingList = listState, spacingPx = pageSpacingPx,
                    dockActions = dockActions,
                    scope = this,
                    selectedFile = selectedFile,
                    currentPageNumber = currentPageNumber,
                    safeTotalPages = safeTotalPages,
                    isFullscreen = isFullscreen,
                    isOfficeVisualFormat = isOfficeVisualFormat,
                    onPlaceText = { preparePlacement(); placement.text = true },
                    onInsertImage = { pickerFileId = selectedFile?.id; showImageSource = true },
                    onPageSnapshot = if (selectedFile != null) ({ sharePageImage() }) else null,
                    keepScreenOn = keepScreenOn, onToggleKeepScreenOn = onToggleKeepScreenOn,
                    onNightModeChanged = onNightModeChanged,
                    isAr = isAr,
                    language = language,
                    viewportWidthPx = viewportWidthPx,
                    viewportHeightPx = viewportHeightPx,
                    annotationCountOnCurrentPage = annotationCountOnCurrentPage,
                    fileAnnotations = fileAnnotations,
                    toolSettingsMap = toolSettingsMap,
                    activeToolSettings = activeToolSettings,
                    handwritingSettings = handwritingSettings,
                    pagesByNumber = pagesByNumber,
                    canUndoAnnotation = canUndoAnnotation,
                    canRedoAnnotation = canRedoAnnotation,
                    customPenPresets = customPenPresets,
                    favoritePenColors = favoritePenColors,
                    selectionAiAction = selectionAiAction,
                    selectionAiSelectedText = selectionAiSelectedText,
                    selectionAiPageNumber = selectionAiPageNumber,
                    selectionAiResult = selectionAiResult,
                    isRunningSelectionAi = isRunningSelectionAi,
                    selectionAiError = selectionAiError,
                    gestureState = gestureState,
                    liveDrawingState = liveDrawingState,
                    ui = ui,
                    doc = doc,
                    clipboardManager = clipboardManager,
                    performSingleUndo = performSingleUndo,
                    performSingleRedo = performSingleRedo,
                    onUpdateToolSettings = onUpdateToolSettings,
                    onUpdateHandwritingSettings = onUpdateHandwritingSettings,
                    onAddAnnotation = addReaderAnnotation,
                    onDeleteAnnotations = onDeleteAnnotations,
                    onSaveCustomPenPreset = onSaveCustomPenPreset,
                    onDeleteCustomPenPreset = onDeleteCustomPenPreset,
                    onToggleFavoritePenColor = onToggleFavoritePenColor,
                    onPenFloatingCornerChanged = onPenFloatingCornerChanged,
                    onUndoRedoFloatingCornerChanged = onUndoRedoFloatingCornerChanged,
                    onPreviousPage = onPreviousPage,
                    onNextPage = onNextPage,
                    onBack = onBack,
                    onExplainThisPage = onExplainThisPage,
                    onToggleFullscreen = onToggleFullscreen,
                    onRunSelectionAiAction = onRunSelectionAiAction,
                    onExplainSelectedSnippet = onExplainSelectedSnippet,
                    onCompareSelectedSnippet = onCompareSelectedSnippet,
                    onSaveExtractedSelectionNote = onSaveExtractedSelectionNote,
                    onDismissSelectionAiResult = onDismissSelectionAiResult
                )
                }
            }
        }
    }

    CompositionLocalProvider(LocalDockAnchor provides dockAnchor) {
    if (showPageMedia && selectedFile != null) {
        androidx.compose.runtime.key(selectedFile.id, mediaPage, mediaMode) {
            com.example.ui.components.pdf.PdfPageMediaPanel(selectedFile, mediaPage, fileAnnotations, isAr, mediaMode, onUpdateAnnotation,
                onAddAnnotation, onDeleteAnnotations) { showPageMedia = false }
        }
    }

    if (showPageEdit.isNotBlank() && selectedFile != null) {
        com.example.ui.components.pdf.PdfPageEditDialog(
            append = showPageEdit == "append", page = currentPageNumber,
            spread = doc.pdfReadingMode == com.example.domain.ecosystem.PdfReadingMode.TWO_PAGE_SPREAD, isAr = isAr,
            onDismiss = { showPageEdit = "" },
            onAppend = { template, color, insertAt -> showPageEdit = ""; onAppendPdfPage?.invoke(template, color, insertAt) },
            onExpand = { fraction -> showPageEdit = ""; onExpandPdfPageCopy?.invoke(fraction) }
        )
    }

    if (showLayers && selectedFile != null) {
        com.example.ui.components.pdf.PdfInkLayersDialog(
            isAr = isAr, customLayers = customLayers, hidden = layerNames.toSet(),
            activeLayer = selectedCustomLayer, hasSelection = ui.lassoSelection != null,
            contents = fileAnnotations.filter { it.pageNumber == currentPageNumber && !it.isReaderMetadata },
            locked = lockedLayers,
            onLock = { id ->
                lockedLayers = if (id in lockedLayers) lockedLayers - id else lockedLayers + id
                locks.edit().putStringSet(lockKey, lockedLayers).apply()
                if (selectedCustomLayer == id) selectedCustomLayer = ""
                ui.lassoSelection = null
            },
            onReorder = { from, to ->
                val arranged = customLayers.toMutableList().apply { add(to, removeAt(from)) }
                onReplaceAnnotations(customLayers, arranged.mapIndexed { index, layer -> layer.copy(textOverlay = "order:$index") })
            },
            onRemove = { definition, keep ->
                val members = fileAnnotations.filter { it.customLayerId == definition.id && !it.isReaderMetadata }
                if (keep && members.isNotEmpty()) {
                    onReplaceAnnotations(members + definition, members.map { it.copy(customLayerId = "") })
                } else onDeleteAnnotations(members + definition)
                if (selectedCustomLayer == definition.id) selectedCustomLayer = ""
                ui.lassoSelection = null
            },
            onDuplicate = { definition ->
                val copy = customInkLayer(selectedFile.subjectId, selectedFile.id, definition.anchoredText.take(48) + if (isAr) " (نسخة)" else " (copy)")
                val members = fileAnnotations.filter { it.customLayerId == definition.id && !it.isReaderMetadata }
                onReplaceAnnotations(emptyList(), listOf(copy) + members.map { it.copy(
                    id = "ann_" + java.util.UUID.randomUUID().toString().replace("-", "").take(12), customLayerId = copy.id
                ) })
            },
            onVisibility = { id, shown ->
                layerNames = ArrayList(if (shown) layerNames - id else (layerNames + id).distinct())
                if (!shown && selectedCustomLayer == id) selectedCustomLayer = ""
                ui.lassoSelection = null
            },
            onSelect = { id ->
                selectedCustomLayer = id
                layerNames = ArrayList(layerNames - id)
                liveDrawingState.activeCustomLayerId = id
            },
            onCreate = { name ->
                val definition = customInkLayer(selectedFile.subjectId, selectedFile.id, name)
                onAddAnnotation(definition)
                selectedCustomLayer = definition.id
                liveDrawingState.activeCustomLayerId = definition.id
            },
            onRename = { definition, name -> onUpdateAnnotation(definition.copy(anchoredText = name.trim().take(60))) },
            onMoveSelection = { id ->
                val selection = ui.lassoSelection
                if (selection != null) {
                    val items = fileAnnotations.filter { it.id in selection.selectedAnnotationIds && !it.isReaderMetadata }
                    onReplaceAnnotations(items, items.map { it.copy(customLayerId = id) })
                    ui.lassoSelection = null
                }
            },
            onShowAll = { layerNames = arrayListOf() },
            onDismiss = { showLayers = false }
        )
    }

    if (showImageSource && selectedFile != null) {
        DockPopup({ showImageSource = false }) {
            androidx.compose.material3.Surface(Modifier.padding(8.dp).widthIn(max = 280.dp).fillMaxWidth(),
                shape = MaterialTheme.shapes.large, shadowElevation = 6.dp) {
                Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.OutlinedButton(
                        onClick = { showImageSource = false; imagePicker.launch(arrayOf("image/*")) },
                        modifier = Modifier.weight(1f).testTag("pdf_image_from_gallery")
                    ) { Text(if (isAr) "المعرض" else com.example.core.uiLabel("Gallery", language)) }
                    androidx.compose.material3.Button(
                        onClick = {
                            showImageSource = false
                            if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) launchPlacementCamera()
                            else cameraPermission.launch(android.Manifest.permission.CAMERA)
                        },
                        modifier = Modifier.weight(1f).testTag("pdf_image_from_camera")
                    ) { Text(if (isAr) "الكاميرا" else com.example.core.uiLabel("Camera", language)) }
                }
            }
        }
    }

    }

    if (ui.showPageNavigatorSheet && selectedFile != null) {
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
            recentlyVisitedPages = doc.recentlyVisitedPages,
            onJumpToPage = { targetPage ->
                doc.activeSelection = null
                onSelectPage(targetPage)
            },
            onInvalidPageInput = { msg -> ui.stylusToastMessage = msg },
            onEditPage = if (editablePdf) ({ page ->
                doc.activeSelection = null
                ui.lassoSelection = null
                onSelectPage(page)
                ui.showPenStripExpanded = true
                ui.activeTool = PdfAnnotationTool.FOUNTAIN_PEN
                gestureState.interactionMode = PdfInteractionMode.PEN
            }) else null,
            onReorder = if (editablePdf && onReorderPdfPage != null) ({ from, to ->
                onReorderPdfPage(selectedFile.id, from, to, selectedFile.localPath)
            }) else null,
            onToggleBookmark = { page ->
                val existing = fileAnnotations.filter { it.isPageBookmark && it.pageNumber == page }
                if (existing.isNotEmpty()) onDeleteAnnotations(existing)
                else onAddAnnotation(com.example.domain.pdf.pageBookmark(selectedFile.subjectId, selectedFile.id, page))
            },
            onDismiss = { ui.showPageNavigatorSheet = false }
        )
    }

    PdfViewerSheetsHost(
        selectedFile = selectedFile,
        currentPageNumber = currentPageNumber,
        totalPages = safeTotalPages,
        language = language,
        allDocumentPages = allDocumentPages,
        fileAnnotations = fileAnnotations,
        handwritingSettings = handwritingSettings,
        missingKnowledgeBasePages = missingKnowledgeBasePages,
        liveDrawingState = liveDrawingState,
        showSnippetDialog = ui.showSnippetDialog,
        selectedTextSnippet = ui.selectedTextSnippet,
        onSnippetChange = { ui.selectedTextSnippet = it },
        onDismissSnippetDialog = { ui.showSnippetDialog = false },
        onConfirmExplainSnippet = { clean ->
            onExplainSelectedSnippet(clean)
            ui.selectedTextSnippet = ""
            ui.showSnippetDialog = false
        },
        showAddToKbDialog = ui.showAddToKbDialog,
        onDismissAddToKbDialog = { ui.showAddToKbDialog = false },
        onAddPagesToKnowledgeBase = onAddPagesToKnowledgeBase,
        onAddAnnotation = addReaderAnnotation,
        onUpdateAnnotation = onUpdateAnnotation,
        onDeleteAnnotations = onDeleteAnnotations,
        showStylusSettingsDialog = ui.showStylusSettingsDialog,
        onUpdateHandwritingSettings = onUpdateHandwritingSettings,
        onDismissStylusSettingsDialog = { ui.showStylusSettingsDialog = false },
        editingAnnotation = ui.editingAnnotation?.takeUnless { it.isStickyNote },
        onDismissEditingAnnotation = { ui.editingAnnotation = null },
        showInDocSearchDialog = ui.showInDocSearchDialog,
        inDocSearchInitialQuery = ui.inDocSearchInitialQuery,
        onSelectPage = onSelectPage,
        onDismissInDocSearchDialog = { ui.showInDocSearchDialog = false },
        showClearPageConfirmDialog = ui.showClearPageConfirmDialog,
        onDismissClearPageConfirmDialog = { ui.showClearPageConfirmDialog = false },
        onConfirmClearPageAnnotations = {
            if (lockedLayers.isEmpty() && layerNames.isEmpty()) onClearPageAnnotations(currentPageNumber)
            else {
                val editable = liveDrawingState.resolveEffectivePageAnnotations(currentPageNumber,
                    fileAnnotations.filter { it.pageNumber == currentPageNumber }).filter { liveDrawingState.canEdit(it) }
                if (editable.isNotEmpty()) onDeleteAnnotations(editable)
            }
        },
        onShowToast = { msg -> ui.stylusToastMessage = msg }
    )
}

private class PdfViewerDocState(
    initialReadingMode: com.example.domain.ecosystem.PdfReadingMode,
    initialZoomPreset: com.example.domain.ecosystem.PdfZoomPreset,
    initialNightMode: Boolean,
    initialRestoring: Boolean,
    initialPdfFile: File?
) {
    var pdfReadingMode by mutableStateOf(initialReadingMode)
    var pdfZoomPreset by mutableStateOf(initialZoomPreset)
    var pdfNightMode by mutableStateOf(initialNightMode)
    var recentlyVisitedPages by mutableStateOf<List<Int>>(emptyList())
    val loadedPageLayouts = mutableStateMapOf<Int, PdfPageTextLayout>()
    var activeSelection by mutableStateOf<PdfTextSelectionRange?>(null)
    var selectionAnchorWordIdx by mutableIntStateOf(-1)
    var handleDragPivotWordIdx by mutableIntStateOf(-1)
    var isRestoringReadingPosition by mutableStateOf(initialRestoring)
    var recoveredLocalFile by mutableStateOf(initialPdfFile)
    var isRecoveringPdfFromCloud by mutableStateOf(false)
    val pageAspectRatios = mutableMapOf<Int, Float>()
    var lastAnchoredViewportWidthPx by mutableFloatStateOf(0f)
}

object FloatingToolbarViewportMath {
    data class ResizeResult(
        val widthFraction: Float,
        val dockScale: Float,
        val offsetX: Float
    )

    fun clampOffset(
        offsetX: Float,
        offsetY: Float,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        toolbarWidthPx: Float,
        toolbarHeightPx: Float,
        edgeMarginPx: Float
    ): androidx.compose.ui.geometry.Offset {
        val safeW = toolbarWidthPx.coerceAtLeast(1f)
        val safeH = toolbarHeightPx.coerceAtLeast(1f)
        val maxX = (viewportWidthPx - safeW - edgeMarginPx).coerceAtLeast(edgeMarginPx)
        val maxY = (viewportHeightPx - safeH - edgeMarginPx).coerceAtLeast(edgeMarginPx)
        return androidx.compose.ui.geometry.Offset(
            x = offsetX.coerceIn(edgeMarginPx, maxX),
            y = offsetY.coerceIn(edgeMarginPx, maxY)
        )
    }

    fun computeResizeState(
        startFraction: Float,
        startScale: Float,
        startOffsetX: Float,
        startToolbarWidthPx: Float,
        dragDeltaX: Float,
        dragDeltaY: Float,
        viewportWidthPx: Float,
        edgeMarginPx: Float,
        isRtl: Boolean,
        minFraction: Float = 0.48f,
        maxFraction: Float = 1.0f,
        minWidthPx: Float = 210f
    ): ResizeResult {
        val vpW = viewportWidthPx.coerceAtLeast(1f)
        val maxAllowedPx = (vpW - edgeMarginPx * 2f).coerceAtLeast(1f)
        val signedDeltaX = if (isRtl) -dragDeltaX else dragDeltaX
        val initialWidth = startToolbarWidthPx.takeIf { it > 0f } ?: (startFraction * maxAllowedPx)
        val maxWidth = maxAllowedPx * maxFraction
        val minWidth = maxOf(minWidthPx, maxAllowedPx * minFraction).coerceAtMost(maxWidth)
        val approxNewWidthPx = (initialWidth + signedDeltaX).coerceIn(minWidth, maxWidth)
        val nextFraction = approxNewWidthPx / maxAllowedPx
        val nextScale = (startScale + dragDeltaY / 360f).coerceIn(0.85f, 1.25f)
        val maxX = (vpW - approxNewWidthPx - edgeMarginPx).coerceAtLeast(edgeMarginPx)
        val nextOffsetX = if (isRtl) {
            val anchoredRight = startOffsetX + initialWidth
            (anchoredRight - approxNewWidthPx).coerceIn(edgeMarginPx, maxX)
        } else {
            startOffsetX.coerceIn(edgeMarginPx, maxX)
        }
        return ResizeResult(
            widthFraction = nextFraction,
            dockScale = nextScale,
            offsetX = nextOffsetX
        )
    }
}

@Composable
private fun rememberPdfViewerUiState(
    initialPenCorner: PdfFloatingCorner,
    initialUndoRedoCorner: PdfFloatingCorner
): PdfViewerUiState {
    val saver = remember(initialPenCorner, initialUndoRedoCorner) {
        listSaver<PdfViewerUiState, Any>(
            save = { s ->
                listOf(
                    s.showPenStripExpanded,
                    s.floatingToolbarOffsetX,
                    s.floatingToolbarOffsetY,
                    s.floatingToolbarInitialized,
                    s.penDockScale,
                    s.penDockWidthFraction,
                    s.activeTool.name,
                    s.previousTool.name,
                    s.activeShapeKind.name,
                    s.eraserBehaviorMode.name,
                    s.markupSubTool.name
                )
            },
            restore = { saved ->
                PdfViewerUiState(initialPenCorner, initialUndoRedoCorner).apply {
                    showPenStripExpanded = (saved.getOrNull(0) as? Boolean) ?: true
                    floatingToolbarOffsetX = (saved.getOrNull(1) as? Float) ?: 0f
                    floatingToolbarOffsetY = (saved.getOrNull(2) as? Float) ?: 0f
                    floatingToolbarInitialized = (saved.getOrNull(3) as? Boolean) ?: false
                    penDockScale = (saved.getOrNull(4) as? Float) ?: 1f
                    penDockWidthFraction = (saved.getOrNull(5) as? Float) ?: 0.92f
                    activeTool = PdfAnnotationTool.entries.firstOrNull { it.name == saved.getOrNull(6) }
                        ?: PdfAnnotationTool.FOUNTAIN_PEN
                    previousTool = PdfAnnotationTool.entries.firstOrNull { it.name == saved.getOrNull(7) }
                        ?: PdfAnnotationTool.FOUNTAIN_PEN
                    activeShapeKind = ShapeToolKind.entries.firstOrNull { it.name == saved.getOrNull(8) }
                        ?: ShapeToolKind.AUTO
                    eraserBehaviorMode = EraserBehaviorMode.entries.firstOrNull { it.name == saved.getOrNull(9) }
                        ?: EraserBehaviorMode.PARTIAL_SPLIT
                    markupSubTool = MarkupSubTool.entries.firstOrNull { it.name == saved.getOrNull(10) }
                        ?: MarkupSubTool.TEXT_HIGHLIGHT
                }
            }
        )
    }
    return rememberSaveable(saver = saver) {
        PdfViewerUiState(initialPenCorner, initialUndoRedoCorner)
    }
}

private class PdfViewerUiState(
    initialPenCorner: PdfFloatingCorner,
    initialUndoRedoCorner: PdfFloatingCorner
) {
    var showTextOverlay by mutableStateOf(false)
    var selectedTextSnippet by mutableStateOf("")
    var showSnippetDialog by mutableStateOf(false)
    var showToolsOverflowMenu by mutableStateOf(false)
    var showPageNavigatorSheet by mutableStateOf(false)
    var showStylusSettingsDialog by mutableStateOf(false)
    var showAddToKbDialog by mutableStateOf(false)
    var showClearPageConfirmDialog by mutableStateOf(false)
    var showToolSettingsPopover by mutableStateOf(false)
    var showRuler by mutableStateOf(false)
    val rulerState = com.example.ui.components.pdf.PdfRulerState()
    var showPenStripExpanded by mutableStateOf(true)
    var floatingToolbarOffsetX by mutableFloatStateOf(0f)
    var floatingToolbarOffsetY by mutableFloatStateOf(0f)
    var floatingToolbarInitialized by mutableStateOf(false)
    var penDockScale by mutableFloatStateOf(1f)
    var penDockWidthFraction by mutableFloatStateOf(1f)
    var localPenCorner by mutableStateOf(initialPenCorner)
    var localUndoRedoCorner by mutableStateOf(initialUndoRedoCorner)
    var stylusToastMessage by mutableStateOf<String?>(null)
    var isReadingBarVisible by mutableStateOf(false)
    val penTapTimes = ArrayDeque<Long>()
    var editingAnnotation by mutableStateOf<PdfPageAnnotation?>(null)
    var pendingStickyNoteAnchor by mutableStateOf<Triple<Int, NormalizedStrokePoint, String>?>(null)
    var showInDocSearchDialog by mutableStateOf(false)
    var inDocSearchInitialQuery by mutableStateOf("")
    var lastRestoredReadingNonce by mutableLongStateOf(-1L)
    var activeTool by mutableStateOf(PdfAnnotationTool.FOUNTAIN_PEN)
    var previousTool by mutableStateOf(PdfAnnotationTool.FOUNTAIN_PEN)
    var activeShapeKind by mutableStateOf(ShapeToolKind.AUTO)
    var hardwareEraserOverride by mutableStateOf(false)
    val syncHardwareEraserOverride = AtomicBoolean(false)
    var eraserBehaviorMode by mutableStateOf(EraserBehaviorMode.PARTIAL_SPLIT)
    var markupSubTool by mutableStateOf(MarkupSubTool.TEXT_HIGHLIGHT)
    var lastTinyDotAddedAtMs by mutableLongStateOf(0L)
    var lastStylusTriggerType by mutableStateOf<StylusHardwareTrigger?>(null)
    var lastStylusTriggerAtMs by mutableLongStateOf(0L)
    var lastUndoActionAtMs by mutableLongStateOf(0L)
    var lastRedoActionAtMs by mutableLongStateOf(0L)
    var lassoSelection by mutableStateOf<LassoSelectionState?>(null)
    var lassoClipboard by mutableStateOf<List<PdfPageAnnotation>>(emptyList())
    var isDraggingLassoMove by mutableStateOf(false)
    var isDraggingLassoResize by mutableStateOf(false)
    var lassoDragLastPoint by mutableStateOf<NormalizedStrokePoint?>(null)
    val laserStrokes = mutableStateListOf<TemporaryLaserStroke>()
    var programmaticScrollTarget by mutableIntStateOf(-1)
    var lastHandledHighlightEventId by mutableLongStateOf(-1L)
    var layoutAnchorSuppressUntilMs by mutableLongStateOf(0L)
}

private fun dispatchPdfStylusTriggerAction(
    trigger: StylusHardwareTrigger,
    isAr: Boolean,
    handwritingSettings: HandwritingToolSettings,
    gestureState: PdfGestureState,
    liveDrawingState: PdfLiveDrawingState,
    ui: PdfViewerUiState,
    performSingleUndo: () -> Unit,
    performSingleRedo: () -> Unit
) {
    val nowMs = System.currentTimeMillis()
    val isDuplicateHardwareDispatch =
        ui.lastStylusTriggerType == trigger && (nowMs - ui.lastStylusTriggerAtMs) in 0L..320L
    if (isDuplicateHardwareDispatch) return
    ui.lastStylusTriggerType = trigger
    ui.lastStylusTriggerAtMs = nowMs
    val action = handwritingSettings.actionForTrigger(trigger)
    if (action == StylusShortcutAction.NONE) return
    if (action != StylusShortcutAction.UNDO &&
        action != StylusShortcutAction.REDO &&
        trigger == StylusHardwareTrigger.DOUBLE_TAP &&
        nowMs - ui.lastTinyDotAddedAtMs in 1..480L
    ) {
        ui.lastTinyDotAddedAtMs = 0L
        performSingleUndo()
    }
    when (action) {
        StylusShortcutAction.NONE -> Unit
        StylusShortcutAction.UNDO -> {
            ui.lastTinyDotAddedAtMs = 0L
            performSingleUndo()
            ui.stylusToastMessage = if (isAr) "تراجع" else com.example.core.uiLabel("Undo")
        }
        StylusShortcutAction.REDO -> {
            performSingleRedo()
            ui.stylusToastMessage = if (isAr) "إعادة" else com.example.core.uiLabel("Redo")
        }
        StylusShortcutAction.TOGGLE_ERASER -> {
            if (gestureState.interactionMode != PdfInteractionMode.PEN) {
                gestureState.interactionMode = PdfInteractionMode.PEN
                ui.showPenStripExpanded = true
            }
            liveDrawingState.cancelAllActive()
            val currentlyErasing = ui.hardwareEraserOverride ||
                ui.syncHardwareEraserOverride.get() ||
                ui.activeTool == PdfAnnotationTool.ERASER
            ui.syncHardwareEraserOverride.set(false)
            ui.hardwareEraserOverride = false
            if (currentlyErasing) {
                val restore = ui.previousTool.takeIf { it != PdfAnnotationTool.ERASER }
                    ?: PdfAnnotationTool.FOUNTAIN_PEN
                ui.activeTool = restore
                liveDrawingState.hoverIsEraser = false
                liveDrawingState.invalidatePage(liveDrawingState.hoverPageNumber)
                ui.stylusToastMessage = if (isAr) restore.titleAr else com.example.core.uiLabel(restore.titleEn)
            } else {
                ui.previousTool = ui.activeTool
                ui.activeTool = PdfAnnotationTool.ERASER
                ui.lassoSelection = null
                liveDrawingState.hoverIsEraser = true
                liveDrawingState.invalidatePage(liveDrawingState.hoverPageNumber)
                ui.stylusToastMessage = if (isAr) "الممحاة" else com.example.core.uiLabel("Eraser")
            }
        }
        StylusShortcutAction.SWITCH_HIGHLIGHTER -> {
            gestureState.interactionMode = PdfInteractionMode.PEN
            ui.syncHardwareEraserOverride.set(false)
            ui.hardwareEraserOverride = false
            if (ui.activeTool != PdfAnnotationTool.HIGHLIGHTER) ui.previousTool = ui.activeTool
            ui.activeTool = PdfAnnotationTool.HIGHLIGHTER
            ui.lassoSelection = null
            ui.stylusToastMessage = if (isAr) "المظلّل" else com.example.core.uiLabel("Highlighter")
        }
        StylusShortcutAction.SWITCH_LASSO -> {
            gestureState.interactionMode = PdfInteractionMode.PEN
            ui.syncHardwareEraserOverride.set(false)
            ui.hardwareEraserOverride = false
            if (ui.activeTool != PdfAnnotationTool.LASSO) ui.previousTool = ui.activeTool
            ui.activeTool = PdfAnnotationTool.LASSO
            ui.stylusToastMessage = if (isAr) "التحديد الحر" else com.example.core.uiLabel("Lasso")
        }
        StylusShortcutAction.SWITCH_LASER -> {
            gestureState.interactionMode = PdfInteractionMode.PEN
            ui.syncHardwareEraserOverride.set(false)
            ui.hardwareEraserOverride = false
            if (ui.activeTool != PdfAnnotationTool.LASER_POINTER) ui.previousTool = ui.activeTool
            ui.activeTool = PdfAnnotationTool.LASER_POINTER
            ui.lassoSelection = null
            ui.stylusToastMessage = if (isAr) "مؤشر الليزر" else com.example.core.uiLabel("Laser Pointer")
        }
        StylusShortcutAction.TOGGLE_READ_PEN -> {
            val nextMode = if (gestureState.interactionMode == PdfInteractionMode.PEN) {
                PdfInteractionMode.READ
            } else {
                PdfInteractionMode.PEN
            }
            gestureState.interactionMode = nextMode
            if (nextMode == PdfInteractionMode.PEN) {
                ui.showPenStripExpanded = true
            } else {
                ui.lassoSelection = null
                liveDrawingState.cancelAllActive()
            }
            ui.stylusToastMessage = if (isAr) nextMode.titleAr else com.example.core.uiLabel(nextMode.titleEn)
        }
        StylusShortcutAction.PREVIOUS_TOOL -> {
            gestureState.interactionMode = PdfInteractionMode.PEN
            ui.syncHardwareEraserOverride.set(false)
            ui.hardwareEraserOverride = false
            val prev = ui.previousTool
            ui.previousTool = ui.activeTool
            ui.activeTool = prev
            ui.stylusToastMessage = if (isAr) prev.titleAr else com.example.core.uiLabel(prev.titleEn)
        }
    }
}

private fun handlePenModeButtonToggle(
    isAr: Boolean,
    gestureState: PdfGestureState,
    liveDrawingState: PdfLiveDrawingState,
    ui: PdfViewerUiState
) {
    val now = System.currentTimeMillis()
    while (ui.penTapTimes.isNotEmpty() && now - ui.penTapTimes.first() > 550L) {
        ui.penTapTimes.removeFirst()
    }
    ui.penTapTimes.addLast(now)
    val isTripleTap = ui.penTapTimes.size >= 3

    if (gestureState.interactionMode == PdfInteractionMode.READ) {
        gestureState.interactionMode = PdfInteractionMode.PEN
        ui.showPenStripExpanded = true
    } else {
        gestureState.interactionMode = PdfInteractionMode.READ
        ui.lassoSelection = null
        liveDrawingState.cancelAllActive()
    }

    if (isTripleTap) {
        ui.penTapTimes.clear()
        gestureState.interactionMode = PdfInteractionMode.READ
        ui.lassoSelection = null
        liveDrawingState.cancelAllActive()
    }
}

@Composable
private fun PdfViewerScrollAndPositionEffects(
    selectedFile: PdfFileEntity?,
    currentPageNumber: Int,
    safeTotalPages: Int,
    explicitPageNavNonce: Long,
    activeReadingPosition: PdfReadingPositionEntity?,
    readingPositionRestoreNonce: Long,
    activeSourceHighlight: ActiveSourceHighlight?,
    isSplitResizing: Boolean,
    pdfLocalFile: File?,
    pdfPageRenderer: PdfPageRenderer?,
    gestureState: PdfGestureState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    ui: PdfViewerUiState,
    doc: PdfViewerDocState,
    onVisiblePageScrolled: (Int) -> Unit,
    onProgrammaticNavigationSettled: (Long) -> Unit,
    onLayoutResizeAnchorLock: (Boolean) -> Unit,
    onStylusWritingStateChanged: (Boolean) -> Unit,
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
    ) -> Unit,
    onFlushReadingPositions: () -> Unit
) {
    val latestCurrentPageNumber by rememberUpdatedState(currentPageNumber)
    val latestOnVisiblePageScrolled by rememberUpdatedState(onVisiblePageScrolled)
    val latestOnProgrammaticSettled by rememberUpdatedState(onProgrammaticNavigationSettled)
    val latestOnLayoutResizeLock by rememberUpdatedState(onLayoutResizeAnchorLock)
    val latestOnStylusWritingChanged by rememberUpdatedState(onStylusWritingStateChanged)
    val latestIsSplitResizing by rememberUpdatedState(isSplitResizing)
    val latestOnReadingViewportChanged by rememberUpdatedState(onReadingViewportChanged)
    val latestOnFlushReadingPositions by rememberUpdatedState(onFlushReadingPositions)
    val latestSelectedFileForPersist by rememberUpdatedState(selectedFile)

    LaunchedEffect(gestureState.isStylusWritingActive) {
        latestOnStylusWritingChanged(gestureState.isStylusWritingActive)
    }
    LaunchedEffect(isSplitResizing) {
        latestOnLayoutResizeLock(isSplitResizing)
        if (isSplitResizing) {
            ui.layoutAnchorSuppressUntilMs = System.currentTimeMillis() + 600L
        } else {
            ui.layoutAnchorSuppressUntilMs = System.currentTimeMillis() + 360L
            val anchorIdx = (latestCurrentPageNumber - 1).coerceIn(0, (safeTotalPages - 1).coerceAtLeast(0))
            if (listState.firstVisibleItemIndex != anchorIdx) {
                ui.programmaticScrollTarget = latestCurrentPageNumber
                runCatching { listState.scrollToItem(anchorIdx) }
                ui.programmaticScrollTarget = -1
            }
        }
    }

    LaunchedEffect(selectedFile?.id, readingPositionRestoreNonce, gestureState.viewportWidthPx > 1f) {
        val file = selectedFile
        val saved = activeReadingPosition
        if (file == null || saved == null || saved.documentId != file.id ||
            readingPositionRestoreNonce <= 0L || readingPositionRestoreNonce == ui.lastRestoredReadingNonce
        ) {
            doc.isRestoringReadingPosition = false
            return@LaunchedEffect
        }
        if (gestureState.viewportWidthPx <= 1f || gestureState.viewportHeightPx <= 1f) {
            doc.isRestoringReadingPosition = true
            return@LaunchedEffect
        }
        val pendingHighlight = activeSourceHighlight
        if (pendingHighlight != null &&
            pendingHighlight.eventId != ui.lastHandledHighlightEventId &&
            (pendingHighlight.anchor.documentId.isBlank() || pendingHighlight.anchor.documentId == file.id)
        ) {
            ui.lastRestoredReadingNonce = readingPositionRestoreNonce
            doc.isRestoringReadingPosition = false
            return@LaunchedEffect
        }

        doc.isRestoringReadingPosition = true
        val targetPage = (saved.visiblePageNumber.takeIf { it in 1..safeTotalPages } ?: saved.pageNumber)
            .coerceIn(1, safeTotalPages)
        val targetIdx = (targetPage - 1).coerceIn(0, (safeTotalPages - 1).coerceAtLeast(0))
        ui.programmaticScrollTarget = targetPage
        ui.layoutAnchorSuppressUntilMs = System.currentTimeMillis() + 340L
        try {
            gestureState.setViewportTransform(
                targetZoom = com.example.core.PdfReadingZoom.clamp(saved.zoomScale),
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
            ui.lastRestoredReadingNonce = readingPositionRestoreNonce
            delay(90L)
        } finally {
            ui.programmaticScrollTarget = -1
            doc.isRestoringReadingPosition = false
        }
    }

    LaunchedEffect(selectedFile?.id, explicitPageNavNonce) {
        val pendingHighlight = activeSourceHighlight
        if (pendingHighlight != null &&
            pendingHighlight.eventId != ui.lastHandledHighlightEventId &&
            pendingHighlight.anchor.pageNumber == latestCurrentPageNumber
        ) {
            latestOnProgrammaticSettled(explicitPageNavNonce)
            return@LaunchedEffect
        }
        val saved = activeReadingPosition
        if (saved != null &&
            saved.documentId == selectedFile?.id &&
            readingPositionRestoreNonce > 0L &&
            readingPositionRestoreNonce != ui.lastRestoredReadingNonce &&
            (saved.scrollOffsetPx > 0 || saved.scrollOffsetFraction > 0f || abs(saved.zoomScale - 1f) > .01f || saved.horizontalOffsetPx != 0)
        ) {
            latestOnProgrammaticSettled(explicitPageNavNonce)
            return@LaunchedEffect
        }
        val targetPage = latestCurrentPageNumber
        val targetIdx = (targetPage - 1).coerceIn(0, (safeTotalPages - 1).coerceAtLeast(0))
        ui.programmaticScrollTarget = targetPage
        ui.layoutAnchorSuppressUntilMs = System.currentTimeMillis() + 260L
        try {
            if (listState.firstVisibleItemIndex != targetIdx || listState.firstVisibleItemScrollOffset > 48) {
                runCatching { listState.scrollToItem(targetIdx) }
            }
        } finally {
            ui.programmaticScrollTarget = -1
            latestOnProgrammaticSettled(explicitPageNavNonce)
        }
    }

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
                val suppressed = ui.programmaticScrollTarget != -1 ||
                    doc.isRestoringReadingPosition ||
                    latestIsSplitResizing ||
                    gestureState.isMultiTouchActive ||
                    gestureState.isStylusWritingActive ||
                    System.currentTimeMillis() < ui.layoutAnchorSuppressUntilMs
                if (!suppressed && visiblePage in 1..safeTotalPages && visiblePage != latestCurrentPageNumber) {
                    latestOnVisiblePageScrolled(visiblePage)
                }
            }
    }

    LaunchedEffect(selectedFile?.id, listState, safeTotalPages) {
        snapshotFlow {
            // Resume with the exact settled position. Disposal still flushes mid-fling.
            if (listState.isScrollInProgress) return@snapshotFlow null
            val firstIdx = listState.firstVisibleItemIndex
            val firstOffset = listState.firstVisibleItemScrollOffset
            val itemSize = listState.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == firstIdx }?.size?.coerceAtLeast(1) ?: 1
            val fraction = (firstOffset.toFloat() / itemSize.toFloat()).coerceIn(0f, 1f)
            Triple((firstIdx + 1) to firstOffset, fraction, gestureState.zoomScale to gestureState.panOffsetX.roundToInt())
        }
            .distinctUntilChanged()
            .collect { viewport ->
                val (visiblePair, fraction, zoomPair) = viewport ?: return@collect
                val file = latestSelectedFileForPersist ?: return@collect
                val suppressed = doc.isRestoringReadingPosition ||
                    ui.programmaticScrollTarget != -1 ||
                    latestIsSplitResizing ||
                    gestureState.viewportWidthPx <= 1f ||
                    System.currentTimeMillis() < ui.layoutAnchorSuppressUntilMs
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
            if (fileSnapshot != null && !doc.isRestoringReadingPosition && gestureState.viewportWidthPx > 1f) {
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


    LaunchedEffect(activeSourceHighlight?.eventId, selectedFile?.id, safeTotalPages) {
        val highlight = activeSourceHighlight ?: return@LaunchedEffect
        val currentFile = selectedFile ?: return@LaunchedEffect
        val anchor = highlight.anchor
        if (anchor.documentId.isNotBlank() && currentFile.id != anchor.documentId) return@LaunchedEffect
        if (highlight.eventId == ui.lastHandledHighlightEventId) return@LaunchedEffect
        ui.lastHandledHighlightEventId = highlight.eventId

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
        val aspectRatio = doc.pageAspectRatios[anchor.pageNumber] ?: 0.707f
        val scrollOffsetPx = PdfSourceNavigator.computeVerticalScrollOffsetForAnchor(
            anchor = anchor,
            zoomedPageHeightPx = (basePageW * gestureState.zoomScale) / aspectRatio,
            viewportHeightPx = viewportH
        )
        ui.programmaticScrollTarget = anchor.pageNumber
        runCatching { listState.animateScrollToItem(targetIdx, scrollOffsetPx) }
            .onFailure { runCatching { listState.scrollToItem(targetIdx, scrollOffsetPx) } }
        ui.programmaticScrollTarget = -1
    }

    var lastPage by remember(selectedFile?.id) { mutableIntStateOf(currentPageNumber) }
    LaunchedEffect(selectedFile?.id, currentPageNumber) {
        val previous = lastPage
        lastPage = currentPageNumber
        ui.isReadingBarVisible = previous > 0 && previous != currentPageNumber && currentPageNumber > 0
        if (ui.isReadingBarVisible) {
            kotlinx.coroutines.delay(2800)
            ui.isReadingBarVisible = false
        }
    }
}

@Composable
private fun PdfViewerContinuousReadingList(
    placement: ObjectPlacement,
    onUpdateAnnotation: (PdfPageAnnotation) -> Unit,
    officeRect: PageViewportRect? = null,
    selectedFile: PdfFileEntity,
    currentPageNumber: Int,
    safeTotalPages: Int,
    basePageWidthDp: androidx.compose.ui.unit.Dp,
    viewportWidthPx: Float,
    basePageWidthPx: Float,
    effectivePdfLocalFile: File?,
    pdfPageRenderer: PdfPageRenderer?,
    renderedBitmap: Bitmap?,
    isRendering: Boolean,
    pagesByNumber: Map<Int, PdfPageEntity>,
    fileAnnotations: List<PdfPageAnnotation>,
    toolSettingsMap: Map<PdfAnnotationTool, PenToolSettings>,
    handwritingSettings: HandwritingToolSettings,
    activeToolSettings: PenToolSettings,
    effectiveTool: PdfAnnotationTool,
    activeSourceHighlight: ActiveSourceHighlight?,
    isAr: Boolean,
    gestureState: PdfGestureState,
    liveDrawingState: PdfLiveDrawingState,
    bakedInkCachePool: com.example.ui.components.DocumentBakedInkCachePool,
    listState: androidx.compose.foundation.lazy.LazyListState,
    coroutineScope: kotlinx.coroutines.CoroutineScope,
    ui: PdfViewerUiState,
    doc: PdfViewerDocState,
    onAddAnnotation: (PdfPageAnnotation) -> Unit,
    onFinishedInk: (PdfPageAnnotation) -> Unit,
    onDeleteAnnotations: (List<PdfPageAnnotation>) -> Unit,
    onReplaceAnnotations: (List<PdfPageAnnotation>, List<PdfPageAnnotation>) -> Unit,
    executeStylusTrigger: (StylusHardwareTrigger) -> Unit,
    onAspectRatioMeasuredCallback: (Int, Float) -> Unit
) {
    val allowListSingleFingerScroll by remember {
        derivedStateOf {
            !gestureState.isStylusWritingActive &&
                !gestureState.isMultiTouchActive &&
                !gestureState.isSelectingTextOrHandle
        }
    }
    // All lazy items use one version snapshot. No stat calls during page composition.
    val fileVersion by androidx.compose.runtime.produceState<Pair<Long, Long>?>(
        null, effectivePdfLocalFile, doc.isRecoveringPdfFromCloud, selectedFile.id
    ) {
        value = null
        val file = effectivePdfLocalFile ?: return@produceState
        value = withContext(Dispatchers.IO) { file.lastModified() to file.length() }
    }
    val readerWindow = remember(currentPageNumber, safeTotalPages) {
        com.example.domain.pdf.ReaderPageWindow.around(currentPageNumber, safeTotalPages)
    }
    val prefetchZoom by remember(gestureState) {
        derivedStateOf { com.example.domain.pdf.ReaderPageWindow.zoomBucket(gestureState.zoomScale) }
    }
    val prefetchBaseWidth = com.example.domain.pdf.PdfRenderCache.quantizeTargetWidthPx(basePageWidthPx.roundToInt().coerceAtLeast(720), 1f)
    val isWriting by remember(gestureState) { derivedStateOf { gestureState.isStylusWritingActive || gestureState.isMultiTouchActive } }
    LaunchedEffect(selectedFile.id, fileVersion, readerWindow, prefetchBaseWidth, prefetchZoom, isWriting, officeRect != null) {
        val file = effectivePdfLocalFile ?: return@LaunchedEffect
        val renderer = pdfPageRenderer ?: return@LaunchedEffect
        if (officeRect != null || fileVersion == null || isWriting) return@LaunchedEffect
        renderer.prepareReaderWindow(file, readerWindow, prefetchBaseWidth, prefetchZoom) { gestureState.isStylusWritingActive || gestureState.isMultiTouchActive }
    }
    val editingId = placement.original?.id
    val annotationsByPage = remember(fileAnnotations, editingId) {
        val visible = if (editingId == null) fileAnnotations else fileAnnotations.filterNot { it.id == editingId }
        visible.groupBy { it.pageNumber }
    }
    val latestOffice by rememberUpdatedState(officeRect)
    val liveOfficeViewport = com.example.ui.components.office.LocalOfficeViewportState.current
    val latestAnnotationsByPage by rememberUpdatedState(annotationsByPage)
    val latestSelectedFile by rememberUpdatedState(selectedFile)
    val latestActiveTool by rememberUpdatedState(ui.activeTool)
    val latestEffectiveTool by rememberUpdatedState(effectiveTool)
    val latestActiveToolSettings by rememberUpdatedState(activeToolSettings)
    val latestEraserBehavior by rememberUpdatedState(ui.eraserBehaviorMode)
    val latestMarkupSubTool by rememberUpdatedState(ui.markupSubTool)
    val latestToolSettingsMap by rememberUpdatedState(toolSettingsMap)
    val latestHandwritingSettings by rememberUpdatedState(handwritingSettings)
    // A lightweight timer is active only during a draw-and-hold-enabled pen stroke.
    LaunchedEffect(liveDrawingState.holdGestureRevision) {
        while (liveDrawingState.holdSnapActive) {
            kotlinx.coroutines.delay(55L)
            liveDrawingState.tryHoldShape()
        }
    }
    val areaErase = toolSettingsMap[PdfAnnotationTool.ERASER]?.areaErase == true
    val allowCrossPageForTool = canContinuePdfStrokeAcrossPages(ui.activeTool, areaErase)
    val onExpireLaserStrokesCallback = remember(ui.laserStrokes) {
        { nowMillis: Long ->
            ui.laserStrokes.removeAll { it.isExpired(nowMillis) }
            Unit
        }
    }

    val visibleRects: () -> List<PageViewportRect> = rects@{
        val baseOffice = latestOffice
        if (baseOffice != null) {
            val live = liveOfficeViewport
            val liveRect = if (live != null && live.hasBounds) {
                PageViewportRect(
                    pageNumber = baseOffice.pageNumber,
                    leftPx = live.leftPx,
                    topPx = live.topPx,
                    widthPx = live.widthPx,
                    heightPx = live.heightPx
                )
            } else baseOffice
            return@rects listOf(liveRect)
        }
        val visibleItems = listState.layoutInfo.visibleItemsInfo
        if (visibleItems.isNotEmpty()) {
            val pageW = (basePageWidthPx * minOf(gestureState.zoomScale, PdfGestureState.maxZoomForPage(basePageWidthPx))).coerceAtLeast(1f)
            val pageLeft = (viewportWidthPx - pageW) * 0.5f + gestureState.panOffsetX
            visibleItems.map { item ->
                PageViewportRect(
                    pageNumber = item.index + 1,
                    leftPx = pageLeft,
                    topPx = item.offset.toFloat() + listState.layoutInfo.beforeContentPadding,
                    widthPx = pageW,
                    heightPx = item.size.toFloat().coerceAtLeast(1f),
                    writableMargins = true
                )
            }
        } else emptyList()
    }
    var rulerStrokePage by remember { mutableIntStateOf(-1) }
    val rulerTolerance = with(LocalDensity.current) { 22.dp.toPx() }
    fun snapToRuler(page: Int, point: NormalizedStrokePoint, first: Boolean): NormalizedStrokePoint {
        if (!ui.showRuler || officeRect != null) return point
        val rect = visibleRects().firstOrNull { it.pageNumber == page } ?: return point
        val snap = ui.rulerState.segment().snap(point, rect, if (first) rulerTolerance else null)
        if (first) rulerStrokePage = if (snap != null) page else -1
        return snap ?: point
    }
    Box(Modifier.fillMaxSize()) {
    Box(
        modifier = if (officeRect != null && gestureState.interactionMode == PdfInteractionMode.READ) Modifier.fillMaxSize()
        else Modifier.fillMaxSize()
            .pdfDocumentStylusDispatcher(
                gestureState = gestureState,
                handwritingSettings = handwritingSettings,
                allowCrossPageContinuation = allowCrossPageForTool,
                allowCrossPageEraser = !areaErase,
                getVisiblePageRects = visibleRects,
                onAutoEdgeScroll = { deltaPx -> if (latestOffice == null) listState.dispatchRawDelta(deltaPx) },
                onPageActivated = { activatedPage -> liveDrawingState.activePageNumber = activatedPage },
                onStylusTrigger = executeStylusTrigger,
                onHardwareEraserActive = { isHwEraser ->
                    ui.syncHardwareEraserOverride.set(isHwEraser)
                    ui.hardwareEraserOverride = isHwEraser
                },
                onStylusHover = { pageNum, hoverPt ->
                    liveDrawingState.updateStylusHover(
                        pageNumber = pageNum,
                        point = hoverPt,
                        isEraser = ui.syncHardwareEraserOverride.get() || latestEffectiveTool == PdfAnnotationTool.ERASER
                    )
                },
                onSingleTapDot = { _, exactPt -> liveDrawingState.collapseActiveStrokeToDot(exactPt) },
                onStrokeStart = { pageNum, pt ->
                    if (ui.showToolSettingsPopover) ui.showToolSettingsPopover = false
                    val file = latestSelectedFile
                    val toolNow = if (ui.syncHardwareEraserOverride.get()) PdfAnnotationTool.ERASER else latestActiveTool
                    val settingsNow = latestToolSettingsMap[toolNow] ?: PenToolSettings.defaultFor(toolNow)
                    // PDF pages are one erasing surface. Area selection and the Office viewer keep
                    // their original behaviour; only ordinary stroke erasing spans the document.
                    if (toolNow == PdfAnnotationTool.ERASER && latestOffice == null && !settingsNow.areaErase) {
                        if (!liveDrawingState.isDocumentErasing) {
                            ui.lassoSelection = null
                            liveDrawingState.beginDocumentEraserSession(settingsNow.eraseHighlightsOnly)
                        }
                        liveDrawingState.applyDocumentEraseAt(pageNum, pt, visibleRects(),
                            { latestAnnotationsByPage[it].orEmpty() },
                            latestHandwritingSettings.effectiveEraserRadiusNorm, latestEraserBehavior)
                        return@pdfDocumentStylusDispatcher
                    }
                    rulerStrokePage = -1
                    val strokePoint = if (toolNow in PdfAnnotationTool.PEN_FAMILY) snapToRuler(pageNum, pt, true) else pt
                    handlePenStrokeStart(
                        pageNumber = pageNum,
                        subjectId = file.subjectId,
                        pdfFileId = file.id,
                        point = strokePoint,
                        activeTool = toolNow,
                        toolSettings = settingsNow,
                        eraserRadiusNorm = latestHandwritingSettings.effectiveEraserRadiusNorm,
                        eraserMode = latestEraserBehavior,
                        pageAnnotations = latestAnnotationsByPage[pageNum].orEmpty(),
                        currentLasso = ui.lassoSelection,
                        liveDrawingState = liveDrawingState,
                        onSetLassoDragState = { move, resize, lastPt ->
                            ui.isDraggingLassoMove = move
                            ui.isDraggingLassoResize = resize
                            ui.lassoDragLastPoint = lastPt
                        },
                        onClearLasso = { ui.lassoSelection = null },
                        pageAspectRatio = visibleRects().firstOrNull { it.pageNumber == pageNum }?.let {
                            it.widthPx / it.heightPx.coerceAtLeast(1f)
                        } ?: .707f
                    )
                },
                onStrokeMove = { pageNum, pt ->
                    if (liveDrawingState.isDocumentErasing) {
                        liveDrawingState.applyDocumentEraseAt(pageNum, pt, visibleRects(),
                            { latestAnnotationsByPage[it].orEmpty() },
                            latestHandwritingSettings.effectiveEraserRadiusNorm, latestEraserBehavior)
                        return@pdfDocumentStylusDispatcher
                    }
                    liveDrawingState.predictInk = latestActiveToolSettings.predictInk
                    val boost = if (latestActiveTool in PdfAnnotationTool.PEN_FAMILY)
                        latestHandwritingSettings.beautification.effectiveLiveSmoothingBoost else 0f
                    val effectiveLiveStab = (latestActiveToolSettings.stabilization + boost).coerceIn(0f, 1f)
                    val toolNow = if (ui.syncHardwareEraserOverride.get()) PdfAnnotationTool.ERASER else latestActiveTool
                    val strokePoint = if (rulerStrokePage == pageNum && toolNow in PdfAnnotationTool.PEN_FAMILY)
                        snapToRuler(pageNum, pt, false) else pt
                    handlePenStrokeMove(
                        pageNumber = pageNum,
                        point = strokePoint,
                        activeTool = toolNow,
                        stabilization = effectiveLiveStab,
                        strokeMinDistanceNorm = latestHandwritingSettings.effectiveStrokeMinDistanceNorm,
                        eraserRadiusNorm = latestHandwritingSettings.effectiveEraserRadiusNorm,
                        eraserMode = latestEraserBehavior,
                        pageAnnotations = latestAnnotationsByPage[pageNum].orEmpty(),
                        currentLasso = ui.lassoSelection,
                        isDraggingLassoMove = ui.isDraggingLassoMove,
                        isDraggingLassoResize = ui.isDraggingLassoResize,
                        lassoDragLastPoint = ui.lassoDragLastPoint,
                        liveDrawingState = liveDrawingState,
                        onUpdateLassoDragLastPoint = { ui.lassoDragLastPoint = it },
                        onUpdateLassoSelection = { ui.lassoSelection = it },
                        onReplaceAnnotations = onReplaceAnnotations
                    )
                },
                onStrokeEnd = { pageNum, continuingOnNextPage ->
                    val toolNow = if (ui.syncHardwareEraserOverride.get()) PdfAnnotationTool.ERASER else latestActiveTool
                    if (liveDrawingState.isDocumentErasing) {
                        if (continuingOnNextPage) return@pdfDocumentStylusDispatcher
                        val diffs = liveDrawingState.commitDocumentEraserSession()
                        val deleted = diffs.flatMap { it.deletedOriginals }
                        val created = diffs.flatMap { it.createdRemainders }
                        if (created.isEmpty() && deleted.isNotEmpty()) onDeleteAnnotations(deleted)
                        else if (deleted.isNotEmpty() || created.isNotEmpty()) onReplaceAnnotations(deleted, created)
                    } else handlePenStrokeEnd(
                        pageNumber = pageNum,
                        activeTool = toolNow,
                        stabilization = latestActiveToolSettings.stabilization,
                        autoShapeEnabled = if (toolNow in PdfAnnotationTool.PEN_FAMILY)
                            latestActiveToolSettings.snapOnRelease else latestActiveToolSettings.autoShapeEnabled,
                        beautificationSettings = latestHandwritingSettings.beautification,
                        pageAnnotations = latestAnnotationsByPage[pageNum].orEmpty(),
                        liveDrawingState = liveDrawingState,
                        laserStrokes = ui.laserStrokes,
                        onSetLassoSelection = { ui.lassoSelection = it },
                        onResetLassoDrag = {
                            ui.isDraggingLassoMove = false
                            ui.isDraggingLassoResize = false
                            ui.lassoDragLastPoint = null
                        },
                        onAddAnnotation = { annotation ->
                            if (annotation.points.size <= 3 &&
                                annotation.boundingBox.width < 0.012f &&
                                annotation.boundingBox.height < 0.012f
                            ) {
                                ui.lastTinyDotAddedAtMs = System.currentTimeMillis()
                            }
                            onAddAnnotation(annotation)
                            onFinishedInk(annotation)
                        },
                        onDeleteAnnotations = onDeleteAnnotations,
                        onReplaceAnnotations = onReplaceAnnotations
                    )
                    if (!continuingOnNextPage && toolNow == PdfAnnotationTool.ERASER && latestActiveToolSettings.returnAfterErase &&
                        latestActiveTool == PdfAnnotationTool.ERASER) {
                        ui.activeTool = ui.previousTool.takeIf { it != PdfAnnotationTool.ERASER } ?: PdfAnnotationTool.FOUNTAIN_PEN
                    }
                },
                onStrokeCancel = {
                    liveDrawingState.cancelAllActive()
                    ui.syncHardwareEraserOverride.set(false)
                    ui.hardwareEraserOverride = false
                    ui.isDraggingLassoMove = false
                    ui.isDraggingLassoResize = false
                    ui.lassoDragLastPoint = null
                },
                onMarkupStart = { pageNum, startPt ->
                    if (ui.showToolSettingsPopover) ui.showToolSettingsPopover = false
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
                    val file = latestSelectedFile
                    if (latestMarkupSubTool == MarkupSubTool.STICKY_NOTE) {
                        ui.pendingStickyNoteAnchor = Triple(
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
        if (officeRect != null) {
            val page = officeRect.pageNumber
            val live = liveOfficeViewport
            val docW = if (live != null && live.hasBounds) live.widthPx else officeRect.widthPx
            val docH = if (live != null && live.hasBounds) live.heightPx else officeRect.heightPx
            PdfAnnotationLayer(
                pageNumber = page,
                savedAnnotations = annotationsByPage[page].orEmpty(),
                liveDrawingState = liveDrawingState,
                lassoSelection = ui.lassoSelection?.takeIf { it.pageNumber == page },
                eraserRadiusNorm = handwritingSettings.effectiveEraserRadiusNorm,
                laserStrokes = ui.laserStrokes.filter { it.pageNumber == page },
                activeSourceHighlight = null,
                onExpireLaserStrokes = { now -> ui.laserStrokes.removeAll { it.isExpired(now) } },
                smoothingLevel = handwritingSettings.smoothingLevel,
                documentSize = androidx.compose.ui.geometry.Size(docW, docH),
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .graphicsLayer {
                        translationX = if (live != null && live.hasBounds) live.leftPx else officeRect.leftPx
                        translationY = if (live != null && live.hasBounds) live.topPx else officeRect.topPx
                    }
            )
        } else LazyColumn(
            state = listState,
            userScrollEnabled = allowListSingleFingerScroll,
            contentPadding = PaddingValues(top = 0.dp, bottom = 68.dp),
            verticalArrangement = Arrangement.Top,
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
                val pageLasers = if (ui.laserStrokes.isEmpty()) emptyList()
                else ui.laserStrokes.filter { it.pageNumber == pageNum }

                PdfContinuousPageSurface(
                    pdfFileId = selectedFile.id,
                    pageNumber = pageNum,
                    totalPages = safeTotalPages,
                    basePageWidthDp = basePageWidthDp,
                    basePageWidthPx = basePageWidthPx.roundToInt().coerceAtLeast(720),
                    fullResolution = pageNum in readerWindow.fullPages,
                    pdfLocalFile = effectivePdfLocalFile,
                    pdfPageRenderer = pdfPageRenderer,
                    pageEntity = pagesByNumber[pageNum],
                    isRecoveringPdfFromCloud = doc.isRecoveringPdfFromCloud,
                    fileVersion = fileVersion,
                    fallbackCurrentPageBitmap = if (renderedBitmap != null && pageNum == currentPageNumber) renderedBitmap else null,
                    isFallbackRendering = if (renderedBitmap != null && pageNum == currentPageNumber) isRendering else false,
                    gestureState = gestureState,
                    liveDrawingState = liveDrawingState,
                    bakedInkCachePool = bakedInkCachePool,
                    handwritingSettings = handwritingSettings,
                    pageAnnotations = pageAnnotations,
                    lassoSelection = ui.lassoSelection?.takeIf { it.pageNumber == pageNum },
                    eraserRadiusNorm = handwritingSettings.effectiveEraserRadiusNorm,
                    laserStrokes = pageLasers,
                    activeSourceHighlight = activeSourceHighlight?.takeIf { it.anchor.pageNumber == pageNum },
                    pageTextLayout = doc.loadedPageLayouts[pageNum],
                    activeSelection = doc.activeSelection?.takeIf { it.pageNumber == pageNum },
                    isAr = isAr,
                    isScrollInProgress = { listState.isScrollInProgress },
                    nightMode = doc.pdfNightMode,
                    onLongPressSelectWord = { targetPage, normX, normY ->
                        if (listState.isScrollInProgress || latestEffectiveTool == PdfAnnotationTool.ERASER &&
                            gestureState.interactionMode == PdfInteractionMode.PEN) return@PdfContinuousPageSurface
                        val images = liveDrawingState.resolveEffectivePageAnnotations(targetPage, pageAnnotations)
                        val hit = images.lastOrNull { item ->
                            liveDrawingState.canEdit(item) && (item.isInlineImage || item.isStickyNote) && item.boundingBox.let { b ->
                                normX in b.x..(b.x + b.width) && normY in b.y..(b.y + b.height)
                            }
                        }
                        if (hit != null) {
                            doc.activeSelection = null
                            ui.lassoSelection = null
                            placement.edit(hit)
                            return@PdfContinuousPageSurface
                        }
                        coroutineScope.launch {
                            val fallbackOcr = pagesByNumber[targetPage]?.extractedText.orEmpty()
                            val layout = doc.loadedPageLayouts[targetPage]
                                ?: PdfTextSelectionEngine.extractPageTextLayout(
                                    pdfFile = effectivePdfLocalFile,
                                    pdfFileId = selectedFile.id,
                                    pageNumber = targetPage,
                                    fallbackOcrText = fallbackOcr
                                ).also { doc.loadedPageLayouts[targetPage] = it }
                            if (layout.isEmpty) {
                                ui.stylusToastMessage = if (isAr) {
                                    "لا يوجد نص قابل للتحديد — استخدم OCR من خيارات المستند"
                                } else {
                                    com.example.core.uiLabel("No selectable text — run OCR from Document Actions")
                                }
                            } else {
                                val hitWord = PdfTextSelectionEngine.findWordAt(layout, normX, normY, maxRadiusNorm = 0.012f)
                                if (hitWord != null) {
                                    doc.selectionAnchorWordIdx = hitWord.indexInPage
                                    doc.handleDragPivotWordIdx = -1
                                    doc.activeSelection = PdfTextSelectionRange(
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
                        val layout = doc.loadedPageLayouts[targetPage] ?: return@PdfContinuousPageSurface
                        val anchorIdx = doc.selectionAnchorWordIdx.takeIf { it in layout.words.indices } ?: return@PdfContinuousPageSurface
                        val nearestIdx = PdfTextSelectionEngine.findNearestWordIndex(layout, normX, normY) ?: return@PdfContinuousPageSurface
                        doc.activeSelection = PdfTextSelectionRange(
                            pdfFileId = selectedFile.id, pageNumber = targetPage,
                            startWordIndex = min(anchorIdx, nearestIdx),
                            endWordIndex = max(anchorIdx, nearestIdx),
                            scope = PdfSelectionScope.WORD
                        )
                    },
                    onHandleDragStart = { targetPage, isStartHandle ->
                        doc.activeSelection?.takeIf { it.pageNumber == targetPage }?.let { sel ->
                            doc.handleDragPivotWordIdx = if (isStartHandle) sel.normalizedEnd else sel.normalizedStart
                        }
                    },
                    onDragSelectionHandle = { targetPage, isStartHandle, normX, normY ->
                        val layout = doc.loadedPageLayouts[targetPage] ?: return@PdfContinuousPageSurface
                        val currentSel = doc.activeSelection?.takeIf { it.pageNumber == targetPage } ?: return@PdfContinuousPageSurface
                        val nearestIdx = PdfTextSelectionEngine.findNearestWordIndex(layout, normX, normY) ?: return@PdfContinuousPageSurface
                        val pivot = doc.handleDragPivotWordIdx.takeIf { it in layout.words.indices }
                            ?: if (isStartHandle) currentSel.normalizedEnd else currentSel.normalizedStart
                        doc.activeSelection = currentSel.copy(
                            startWordIndex = min(pivot, nearestIdx),
                            endWordIndex = max(pivot, nearestIdx),
                            scope = PdfSelectionScope.WORD
                        )
                    },
                    onHandleDragEnd = { doc.handleDragPivotWordIdx = -1 },
                    onFingerTapPage = { targetPage, normX, normY ->
                        val effectivePageAnns = liveDrawingState.resolveEffectivePageAnnotations(targetPage, pageAnnotations)
                        val tappedAnnotation = PdfAnnotationGeometry.hitTestTapAnnotation(effectivePageAnns, normX, normY)
                        if (latestEffectiveTool == PdfAnnotationTool.ERASER && gestureState.interactionMode == PdfInteractionMode.PEN) {
                            // The eraser never deletes or opens sticky notes by tapping.
                            return@PdfContinuousPageSurface
                        }
                        when {
                            tappedAnnotation != null && !liveDrawingState.canEdit(tappedAnnotation) -> doc.activeSelection = null
                            tappedAnnotation?.isInlineImage == true -> doc.activeSelection = null
                            tappedAnnotation != null -> {
                                doc.activeSelection = null
                                ui.editingAnnotation = tappedAnnotation
                            }
                            gestureState.interactionMode == PdfInteractionMode.MARKUP &&
                                ui.markupSubTool == MarkupSubTool.STICKY_NOTE -> {
                                doc.activeSelection = null
                                ui.pendingStickyNoteAnchor = Triple(targetPage, NormalizedStrokePoint(normX, normY), "")
                            }
                            else -> doc.activeSelection = null
                        }
                    },
                    onAspectRatioMeasured = onAspectRatioMeasuredCallback,
                    onExpireLaserStrokes = onExpireLaserStrokesCallback
                )
            }
        }
    }
        if (ui.showRuler && officeRect == null && !placement.active) {
            com.example.ui.components.pdf.PdfInteractiveRuler(ui.rulerState, isAr, visibleRects, effectivePdfLocalFile, pdfPageRenderer) { ui.showRuler = false }
        }
        val existingNote = ui.editingAnnotation?.takeIf { it.isStickyNote }
        val noteAnchor = ui.pendingStickyNoteAnchor
        if (existingNote != null || noteAnchor != null) {
            val draft = remember(existingNote, noteAnchor, selectedFile.id) {
                existingNote ?: requireNotNull(noteAnchor).let { (page, pt, quote) ->
                    PdfPageAnnotation(subjectId = selectedFile.subjectId, pdfFileId = selectedFile.id,
                        pageNumber = page, tool = PdfAnnotationTool.STANDARD_PEN, colorArgb = 0xfffacc15L,
                        pressureSensitive = false, isStickyNote = true, anchoredText = quote, textOverlay = quote,
                        points = imageFrame(pt.x - .05f, pt.y - .03f, .32f, .18f))
                }
            }
            val closeNote = { ui.editingAnnotation = null; ui.pendingStickyNoteAnchor = null }
            InlinePaper(draft, visibleRects, isAr, closeNote, if (existingNote == null) null else ({
                onDeleteAnnotations(listOf(existingNote))
                closeNote()
            })) { note ->
                liveDrawingState.commitStrokeOptimistically(note)
                if (existingNote == null) onAddAnnotation(note) else onUpdateAnnotation(note)
                closeNote()
            }
        }
        PlacementOverlay(placement, isAr, visibleRects, ink = Color(activeToolSettings.colorArgb),
            onCommitText = { text ->
                placement.anchor?.let { (page, point) ->
                    val annotation = PdfPageAnnotation(subjectId = selectedFile.subjectId, pdfFileId = selectedFile.id,
                        pageNumber = page, colorArgb = placement.textInk ?: activeToolSettings.colorArgb, points = listOf(point),
                        noteTitle = placement.textStyle, strokeWidthNormalized = .004f, pressureSensitive = false, textOverlay = text)
                    liveDrawingState.commitStrokeOptimistically(annotation)
                    onAddAnnotation(annotation)
                }
            },
            save = { changed ->
                if (placement.original == null) {
                    liveDrawingState.commitStrokeOptimistically(changed)
                    onAddAnnotation(changed)
                } else onUpdateAnnotation(changed)
            }, delete = { onDeleteAnnotations(listOf(it)) })
    }
}

@Composable
private fun PdfViewerFloatingOverlays(
    readingList: androidx.compose.foundation.lazy.LazyListState, spacingPx: Float,
    dockActions: @Composable () -> Unit,
    scope: androidx.compose.foundation.layout.BoxScope,
    selectedFile: PdfFileEntity?,
    currentPageNumber: Int,
    safeTotalPages: Int,
    isFullscreen: Boolean,
    isOfficeVisualFormat: Boolean,
    onPlaceText: () -> Unit,
    onInsertImage: () -> Unit,
    onPageSnapshot: (() -> Unit)?,
    keepScreenOn: Boolean,
    onToggleKeepScreenOn: (() -> Unit)?,
    onNightModeChanged: ((Boolean) -> Unit)?,

    isAr: Boolean,
    language: AppLanguage,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    annotationCountOnCurrentPage: Int,
    fileAnnotations: List<PdfPageAnnotation>,
    toolSettingsMap: Map<PdfAnnotationTool, PenToolSettings>,
    activeToolSettings: PenToolSettings,
    handwritingSettings: HandwritingToolSettings,
    pagesByNumber: Map<Int, PdfPageEntity>,
    canUndoAnnotation: Boolean,
    canRedoAnnotation: Boolean,
    customPenPresets: List<CustomPenPreset>,
    favoritePenColors: List<Long>,
    selectionAiAction: PdfSelectionAiAction?,
    selectionAiSelectedText: String,
    selectionAiPageNumber: Int,
    selectionAiResult: String,
    isRunningSelectionAi: Boolean,
    selectionAiError: String?,
    gestureState: PdfGestureState,
    liveDrawingState: PdfLiveDrawingState,
    ui: PdfViewerUiState,
    doc: PdfViewerDocState,
    clipboardManager: androidx.compose.ui.platform.ClipboardManager,
    performSingleUndo: () -> Unit,
    performSingleRedo: () -> Unit,
    onUpdateToolSettings: (PenToolSettings) -> Unit,
    onUpdateHandwritingSettings: (HandwritingToolSettings) -> Unit,
    onAddAnnotation: (PdfPageAnnotation) -> Unit,
    onDeleteAnnotations: (List<PdfPageAnnotation>) -> Unit,
    onSaveCustomPenPreset: (CustomPenPreset) -> Unit,
    onDeleteCustomPenPreset: (String) -> Unit,
    onToggleFavoritePenColor: (Long) -> Unit,
    onPenFloatingCornerChanged: (PdfFloatingCorner) -> Unit,
    onUndoRedoFloatingCornerChanged: (PdfFloatingCorner) -> Unit,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onBack: (() -> Unit)?,
    onExplainThisPage: () -> Unit,
    onToggleFullscreen: (() -> Unit)?,
    onRunSelectionAiAction: (PdfSelectionAiAction, String, Int, String) -> Unit,
    onExplainSelectedSnippet: (String) -> Unit,
    onCompareSelectedSnippet: (selectedText: String, fileName: String, pageNumber: Int) -> Unit,
    onSaveExtractedSelectionNote: (String, Int, String) -> Unit,
    onDismissSelectionAiResult: () -> Unit
) {
    val density = LocalDensity.current
    val isAnnotationToolbarVisible = selectedFile != null &&
        ui.showPenStripExpanded

    // Use the grip position, independent of the height of the settings popover.
    var dockBelowCenter by remember { mutableStateOf(false) }
    val dockPreferences = LocalContext.current.getSharedPreferences("reader_dock", 0)
    with(scope) {
        if (isAnnotationToolbarVisible) {
            val fold = remember { androidx.compose.animation.core.Animatable(0f) }
            val foldScope = rememberCoroutineScope()
            val parentDirection = LocalLayoutDirection.current
            val edgeMarginPx = with(density) { 8.dp.toPx() }
            var toolbarWidth by remember { mutableIntStateOf(0) }
            var toolbarHeight by remember { mutableIntStateOf(0) }
            val maxAllowedWidthDp = with(density) {
                (viewportWidthPx - edgeMarginPx * 2f).coerceAtLeast(1f).toDp()
            }
            val context = LocalContext.current
            val prefs = remember(context) { context.getSharedPreferences("reader_dock", 0) }
            var barPx by remember { mutableStateOf(0) }
            // The scroll viewport is not the content width. Measure the unbounded tool strip
            // and cap the dock at the final control, with all visible pen slots retained when possible.
            var naturalTrayPx by remember { mutableIntStateOf(0) }
            var minimumTrayPx by remember { mutableIntStateOf(0) }
            val fixedChrome = 118.dp // grip 24 + quick tools 40 + resize 40 + padding 8 + gaps 6
            val maxWidthDp = minOf(maxAllowedWidthDp,
                if (naturalTrayPx > 0) with(density) { naturalTrayPx.toDp() } + fixedChrome else maxAllowedWidthDp)
            val minWidthDp = minOf(maxWidthDp, if (minimumTrayPx > 0)
                with(density) { minimumTrayPx.toDp() } + fixedChrome else 340.dp)
            val targetWidthDp = if (ui.floatingToolbarInitialized) {
                (maxAllowedWidthDp * ui.penDockWidthFraction).coerceIn(minWidthDp, maxWidthDp)
            } else (maxAllowedWidthDp * prefs.getFloat("width", .9f))
                .coerceIn(minWidthDp, if (prefs.contains("width")) maxWidthDp else minOf(maxWidthDp, maxOf(minWidthDp, 580.dp)))
            val actualW = toolbarWidth.toFloat().coerceAtLeast(1f)
            // Persist the pen row position independently of the popover above/below it.
            val actualH = with(density) { barPx + 13.dp.toPx() }
            val barSize = IntSize(toolbarWidth, actualH.roundToInt())
            val clampedInitial = FloatingToolbarViewportMath.clampOffset(
                offsetX = ui.floatingToolbarOffsetX,
                offsetY = ui.floatingToolbarOffsetY,
                viewportWidthPx = viewportWidthPx,
                viewportHeightPx = viewportHeightPx,
                toolbarWidthPx = actualW,
                toolbarHeightPx = actualH,
                edgeMarginPx = edgeMarginPx
            )

            // Restore relative to available travel so a bottom placement survives rotation and split changes.
            LaunchedEffect(viewportWidthPx, viewportHeightPx, toolbarWidth > 0 && barPx > 0) {
                if (toolbarWidth <= 0 || barPx <= 0) return@LaunchedEffect
                val firstLayout = !ui.floatingToolbarInitialized
                if (firstLayout) {
                    ui.penDockWidthFraction = prefs.getFloat("width", targetWidthDp.value / maxAllowedWidthDp.value)
                    ui.penDockScale = prefs.getFloat("scale", 1f).coerceIn(.85f, 1.25f)
                    ui.floatingToolbarInitialized = true
                }
                if (firstLayout || prefs.contains("x") || prefs.contains("y")) {
                    val travelX = (viewportWidthPx - actualW - 2 * edgeMarginPx).coerceAtLeast(0f)
                    val travelY = (viewportHeightPx - actualH - 2 * edgeMarginPx).coerceAtLeast(0f)
                    ui.floatingToolbarOffsetX = edgeMarginPx + prefs.getFloat("x", .5f) * travelX
                    ui.floatingToolbarOffsetY = edgeMarginPx + prefs.getFloat("y", 0f) * travelY
                    dockBelowCenter = prefs.getFloat("y", 0f) >= .5f
                } else {
                    ui.floatingToolbarOffsetX = clampedInitial.x
                    ui.floatingToolbarOffsetY = clampedInitial.y
                }
            }

            val clampedX = if (ui.floatingToolbarInitialized) {
                clampedInitial.x
            } else {
                FloatingToolbarViewportMath.clampOffset(
                    offsetX = (viewportWidthPx - actualW) * 0.5f,
                    offsetY = edgeMarginPx,
                    viewportWidthPx = viewportWidthPx,
                    viewportHeightPx = viewportHeightPx,
                    toolbarWidthPx = actualW,
                    toolbarHeightPx = actualH,
                    edgeMarginPx = edgeMarginPx
                ).x
            }
            val permanentFocus = isFullscreen && onToggleFullscreen == null
            val headerWidthPx = with(density) { 304.dp.toPx() }
            val headerHeightPx = with(density) { 64.dp.toPx() }
            val clampedY = if (permanentFocus && clampedX + actualW > viewportWidthPx - headerWidthPx &&
                clampedInitial.y < headerHeightPx) minOf(headerHeightPx, (viewportHeightPx - actualH - edgeMarginPx).coerceAtLeast(edgeMarginPx))
                else clampedInitial.y
            val preferExpandUpward = dockBelowCenter
            val maxPopoverHeightDp = with(density) {
                val spaceAbove = clampedY - edgeMarginPx - 8.dp.toPx()
                val spaceBelow = viewportHeightPx - (clampedY + actualH) - edgeMarginPx - 8.dp.toPx()
                // Keep the grip anchored. Scroll a tall panel within the available side.
                (if (preferExpandUpward) spaceAbove else spaceBelow)
                    .coerceAtLeast(96.dp.toPx())
                    .coerceAtMost((viewportHeightPx - edgeMarginPx * 2f).coerceAtLeast(96.dp.toPx()))
                    .toDp()
            }.coerceAtMost(480.dp)

            // Live references on the stationary viewport container (zero layout feedback oscillation!)
            val latestViewportW by rememberUpdatedState(viewportWidthPx)
            val latestViewportH by rememberUpdatedState(viewportHeightPx)
            val latestToolbarSize by rememberUpdatedState(barSize)
            val latestEdgeMarginPx by rememberUpdatedState(edgeMarginPx)
            val latestClampedX by rememberUpdatedState(clampedX)
            val latestClampedY by rememberUpdatedState(clampedY)
            val latestDockFraction by rememberUpdatedState(ui.penDockWidthFraction)
            val latestDockScale by rememberUpdatedState(ui.penDockScale)
            val latestMaxFraction by rememberUpdatedState(maxWidthDp.value / maxAllowedWidthDp.value)
            val latestMinWidth by rememberUpdatedState(with(density) { minWidthDp.toPx() })
            var containerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
            var dragHandleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
            var topGripCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
            var resizeHandleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

            fun makeHandleDragModifier(
                key: String,
                getHandleCoords: () -> LayoutCoordinates?
            ): Modifier = Modifier
                .onGloballyPositioned { coords ->
                    when (key) {
                        "side" -> dragHandleCoords = coords
                        "top" -> topGripCoords = coords
                        "resize" -> resizeHandleCoords = coords
                    }
                }
                .pointerInput(key) {
                    awaitEachGesture {
                        val first = awaitFirstDown(
                            requireUnconsumed = false,
                            pass = PointerEventPass.Initial
                        )
                        val down = first
                        val startFraction = latestDockFraction
                        val startScale = latestDockScale
                        val startWidth = latestToolbarSize.width.toFloat().coerceAtLeast(1f)
                        val resizing = key == "resize"
                        val cCoords = containerCoords?.takeIf { it.isAttached } ?: return@awaitEachGesture
                        val hCoords = getHandleCoords()?.takeIf { it.isAttached } ?: return@awaitEachGesture
                        val startPos = cCoords.localPositionOf(hCoords, down.position)
                        val startOffsetX = latestClampedX
                        val startOffsetY = latestClampedY
                        var engaged = false
                        val slopPx = viewConfiguration.touchSlop * .5f

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: break
                            if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                                if (engaged) {
                                    change.consume()
                                    val finalWidth = if (resizing) ui.penDockWidthFraction * (latestViewportW - 2 * latestEdgeMarginPx)
                                        else latestToolbarSize.width.toFloat()
                                    val dxRoom = latestViewportW - finalWidth - 2 * latestEdgeMarginPx
                                    val dyRoom = latestViewportH - latestToolbarSize.height - 2 * latestEdgeMarginPx
                                    val edit = prefs.edit()
                                    if (dxRoom > 1f) edit.putFloat("x", ((ui.floatingToolbarOffsetX - latestEdgeMarginPx) / dxRoom).coerceIn(0f, 1f))
                                    if (dyRoom > 1f) edit.putFloat("y", ((ui.floatingToolbarOffsetY - latestEdgeMarginPx) / dyRoom).coerceIn(0f, 1f))
                                    if (resizing) edit.putFloat("width", ui.penDockWidthFraction).putFloat("scale", ui.penDockScale)
                                    edit.apply()
                                    dockBelowCenter = prefs.getFloat("y", 0f) >= .5f
                                }
                                break
                            }
                            val curContainer = containerCoords?.takeIf { it.isAttached } ?: break
                            val curHandle = getHandleCoords()?.takeIf { it.isAttached } ?: break
                            val currPos = curContainer.localPositionOf(curHandle, change.position)
                            val dx = currPos.x - startPos.x
                            val dy = currPos.y - startPos.y
                            if (!engaged && hypot(dx, dy) >= slopPx) {
                                engaged = true
                                ui.floatingToolbarInitialized = true
                            }
                            if (engaged) {
                                change.consume()
                                if (resizing) {
                                    val next = FloatingToolbarViewportMath.computeResizeState(
                                        startFraction, startScale, startOffsetX, startWidth, dx, 0f,
                                        latestViewportW, latestEdgeMarginPx,
                                        isRtl = false,
                                        minFraction = 0f, maxFraction = latestMaxFraction,
                                        minWidthPx = latestMinWidth
                                    )
                                    ui.penDockWidthFraction = next.widthFraction
                                    ui.penDockScale = next.dockScale
                                    ui.floatingToolbarOffsetX = next.offsetX
                                    continue
                                }
                                val curSize = latestToolbarSize
                                val clamped = FloatingToolbarViewportMath.clampOffset(
                                    offsetX = startOffsetX + dx,
                                    offsetY = startOffsetY + dy,
                                    viewportWidthPx = latestViewportW,
                                    viewportHeightPx = latestViewportH,
                                    toolbarWidthPx = curSize.width.toFloat(),
                                    toolbarHeightPx = curSize.height.toFloat(),
                                    edgeMarginPx = latestEdgeMarginPx
                                )
                                ui.floatingToolbarOffsetX = clamped.x
                                ui.floatingToolbarOffsetY = clamped.y
                            }
                        }
                    }
                }

            val resizeHandleMod = remember { makeHandleDragModifier("resize") { resizeHandleCoords } }
            val sideDragMod = remember { makeHandleDragModifier("side") { dragHandleCoords } }
            val topGripDragMod = remember { makeHandleDragModifier("top") { topGripCoords } }

            // Physical LTR stationary container WITHOUT pointerInput so all touches & stylus strokes
            // outside the toolbar pass straight through to the PDF viewport behind it.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(30f)
                        .onGloballyPositioned { containerCoords = it }
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .width(targetWidthDp)
                            .offset {
                                val shift = if (preferExpandUpward) (toolbarHeight - actualH).coerceAtLeast(0f) else 0f
                                val top = (clampedY - shift).coerceIn(edgeMarginPx,
                                    (viewportHeightPx - toolbarHeight - edgeMarginPx).coerceAtLeast(edgeMarginPx))
                                IntOffset(clampedX.roundToInt(), top.roundToInt())
                            }
                            .graphicsLayer {
                                val progress = fold.value
                                val inset = 35.dp.toPx()
                                val targetX = if (ui.localPenCorner in setOf(PdfFloatingCorner.BOTTOM_LEFT, PdfFloatingCorner.TOP_LEFT))
                                    inset else viewportWidthPx - inset
                                translationX = (targetX - clampedX - size.width / 2f) * progress
                                val targetY = if (ui.localPenCorner in setOf(PdfFloatingCorner.TOP_LEFT, PdfFloatingCorner.TOP_RIGHT)) inset else viewportHeightPx - inset
                                translationY = (targetY - clampedY - size.height / 2f) * progress
                                scaleX = 1f - progress * .92f
                                scaleY = 1f - progress * .65f
                                alpha = 1f - progress * .8f
                            }
                            .tourAnchor(StudyTour.PEN, isAr)
                            .onSizeChanged { toolbarWidth = it.width; toolbarHeight = it.height }
                    ) {
                        CompositionLocalProvider(LocalLayoutDirection provides parentDirection) {
                PdfAnnotationToolbar(
                    savedPens = toolSettingsMap,
                    onTrayMeasured = { naturalTrayPx = it },
                    onMinimumTrayWidth = { minimumTrayPx = it },
                    dockActions = dockActions,
                    interactionMode = gestureState.interactionMode,
                    activeTool = ui.activeTool,
                    activeToolSettings = activeToolSettings,
                    handwritingSettings = handwritingSettings,
                    eraserBehaviorMode = ui.eraserBehaviorMode,
                    hasActiveLassoSelection = ui.lassoSelection != null,
                    onSelectTool = { tool ->
                        if (ui.activeTool != tool) ui.previousTool = ui.activeTool
                        ui.activeTool = tool
                        gestureState.interactionMode = PdfInteractionMode.PEN
                        if (tool != PdfAnnotationTool.LASSO) ui.lassoSelection = null
                    },
                    onUpdateToolSettings = onUpdateToolSettings,
                    onUpdateHandwritingSettings = onUpdateHandwritingSettings,
                    onSelectEraserBehavior = { ui.eraserBehaviorMode = it },
                    onClearCurrentPageAnnotations = { ui.showClearPageConfirmDialog = true },
                    onDeleteLassoSelection = {
                        val sel = ui.lassoSelection ?: return@PdfAnnotationToolbar
                        val toDelete = fileAnnotations.filter { it.id in sel.selectedAnnotationIds }
                        if (toDelete.isNotEmpty()) {
                            liveDrawingState.recordOptimisticDeletes(sel.pageNumber, sel.selectedAnnotationIds)
                            onDeleteAnnotations(toDelete)
                        }
                        ui.lassoSelection = null
                    },
                    onClearLassoSelection = { ui.lassoSelection = null },
                    onOpenStylusSettings = { ui.showStylusSettingsDialog = true },
                    activeShapeKind = ui.activeShapeKind,
                    onSelectShapeKind = { ui.activeShapeKind = it },
                    rulerVisible = ui.showRuler,
                    onToggleRuler = if (!isOfficeVisualFormat) ({
                        ui.showRuler = !ui.showRuler
                        if (ui.showRuler) {
                            if (ui.activeTool !in PdfAnnotationTool.PEN_FAMILY) ui.activeTool = PdfAnnotationTool.FOUNTAIN_PEN
                            gestureState.interactionMode = PdfInteractionMode.PEN
                            doc.pdfReadingMode = com.example.domain.ecosystem.PdfReadingMode.CONTINUOUS_VERTICAL
                        }
                    }) else null,
                    customPenPresets = customPenPresets,
                    favoritePenColors = favoritePenColors,
                    onApplyCustomPenPreset = { preset ->
                        if (ui.activeTool != preset.settings.tool) ui.previousTool = ui.activeTool
                        ui.activeTool = preset.settings.tool
                        gestureState.interactionMode = PdfInteractionMode.PEN
                        onUpdateToolSettings(preset.settings)
                    },
                    onSaveCustomPenPreset = onSaveCustomPenPreset,
                    onDeleteCustomPenPreset = onDeleteCustomPenPreset,
                    onToggleFavoriteColor = onToggleFavoritePenColor,
                    hasLassoClipboard = ui.lassoClipboard.isNotEmpty(),
                    onCopyLassoSelection = {
                        val sel = ui.lassoSelection ?: return@PdfAnnotationToolbar
                        val copied = fileAnnotations.filter { it.id in sel.selectedAnnotationIds }
                        if (copied.isNotEmpty()) {
                            ui.lassoClipboard = copied
                            ui.stylusToastMessage = if (isAr) "تم نسخ ${copied.size} عنصر" else "${com.example.core.uiLabel("Copied")} ${copied.size} ${com.example.core.uiLabel("item(s")})"
                        }
                    },
                    onPasteLassoSelection = {
                        if (ui.lassoClipboard.isNotEmpty()) {
                            val now = System.currentTimeMillis()
                            val pastedList = ui.lassoClipboard.map { orig ->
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
                            ui.lassoSelection = LassoSelectionState(
                                pageNumber = currentPageNumber,
                                lassoPolygon = emptyList(),
                                selectedAnnotationIds = pastedList.map { it.id }.toSet(),
                                selectionBounds = PdfAnnotationGeometry.unionAnnotationBounds(pastedList)
                            )
                            ui.stylusToastMessage = if (isAr) "تم اللصق في ص $currentPageNumber" else "${com.example.core.uiLabel("Pasted on p")}.$currentPageNumber"
                        }
                    },
                    language = language,
                    showSettingsPanel = ui.showToolSettingsPopover,
                    onToggleSettingsPanel = { next ->
                        ui.showToolSettingsPopover = next
                    },
                    onToggleFullscreen = onToggleFullscreen,
                    isFullscreen = isFullscreen,
                    onBarMeasured = { barPx = it },
                    onToggleKeepScreenOn = onToggleKeepScreenOn,
                    keepScreenOn = keepScreenOn,
                    night = doc.pdfNightMode,
                    onPageSnapshot = onPageSnapshot,
                    onNight = { doc.pdfNightMode = !doc.pdfNightMode; onNightModeChanged?.invoke(doc.pdfNightMode) },
                    onAddTextNote = onPlaceText,
                    onInsertImage = onInsertImage,
                    onMinimizeToolbar = {
                        val left = clampedX + toolbarWidth / 2f < viewportWidthPx / 2f
                        val top = clampedY + actualH / 2f < viewportHeightPx / 2f
                        val corner = if (top) {
                            if (left) PdfFloatingCorner.TOP_LEFT else PdfFloatingCorner.TOP_RIGHT
                        } else {
                            if (left) PdfFloatingCorner.BOTTOM_LEFT else PdfFloatingCorner.BOTTOM_RIGHT
                        }
                        ui.localPenCorner = corner
                        onPenFloatingCornerChanged(corner)
                        if (!fold.isRunning) foldScope.launch {
                            fold.animateTo(1f, androidx.compose.animation.core.tween(260))
                            ui.showPenStripExpanded = false
                        }
                    },
                    dockScale = ui.penDockScale.coerceIn(0.85f, 1.25f),
                    preferExpandUpward = preferExpandUpward,
                    maxPopoverHeightDp = maxPopoverHeightDp,
                    dragHandleModifier = sideDragMod,
                    topGripModifier = topGripDragMod,
                    resizeHandleModifier = resizeHandleMod
                )
                        }
                    }
                }
            }
        }

        val floatingEdgeMarginPx = with(density) { 10.dp.toPx() }
        val floatingStackSpacingPx = with(density) { 54.dp.toPx() }
        val showCollapsedPenPill = selectedFile != null &&
            !ui.showPenStripExpanded

        val showFloatingUndoRedoPill = selectedFile != null &&
            (gestureState.interactionMode != PdfInteractionMode.READ || canUndoAnnotation || canRedoAnnotation) &&
            doc.activeSelection == null

        if (showCollapsedPenPill) {
            FloatingCornerDockableOverlay(
                corner = ui.localPenCorner,
                viewportWidthPx = viewportWidthPx,
                viewportHeightPx = viewportHeightPx,
                edgeMarginPx = floatingEdgeMarginPx,
                extraVerticalStackOffsetPx = if (isFullscreen && onToggleFullscreen == null && ui.localPenCorner == PdfFloatingCorner.TOP_RIGHT) with(density) { 64.dp.toPx() } else 0f,
                onCornerSnapped = { snapped ->
                    ui.localPenCorner = snapped
                    onPenFloatingCornerChanged(snapped)
                    val left = snapped.isLeft
                    val top = snapped.isTop
                    dockPreferences.edit().putFloat("x", if (left) 0f else 1f).putFloat("y", if (top) 0f else 1f).apply()
                }
            ) { dragMod ->
                Surface(
                    onClick = { ui.showPenStripExpanded = true },
                    shape = CircleShape,
                    color = readerSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shadowElevation = 3.dp,
                    modifier = dragMod.size(50.dp).readerEntrance(Unit).testTag("pdf_toolbar_restore_fab")
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(ReaderIcons.InkOptions,
                            if (isAr) "إظهار شريط الكتابة، اسحب للتحريك" else com.example.core.uiLabel("Show pen tools, drag to move"),
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(25.dp))
                        Box(Modifier.align(Alignment.BottomEnd).padding(5.dp).size(13.dp)
                            .background(Color(activeToolSettings.colorArgb), CircleShape)
                            .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape))
                    }
                }
            }
        }

        // Prefer the opposite vertical edge while the free-floating pen dock occupies a side.
        val safeUndoCorner = if (isAnnotationToolbarVisible && ui.localUndoRedoCorner.isTop == !dockBelowCenter) {
            com.example.domain.pdf.PdfFloatingCorner.entries.first { it.isTop == dockBelowCenter && it.isLeft == ui.localUndoRedoCorner.isLeft }
        } else ui.localUndoRedoCorner
        if (showFloatingUndoRedoPill) {
            val stackOffset = if (showCollapsedPenPill && safeUndoCorner == ui.localPenCorner) floatingStackSpacingPx else 0f
            FloatingCornerDockableOverlay(
                corner = safeUndoCorner,
                viewportWidthPx = viewportWidthPx,
                viewportHeightPx = viewportHeightPx,
                edgeMarginPx = floatingEdgeMarginPx,
                extraVerticalStackOffsetPx = stackOffset + if (isFullscreen && onToggleFullscreen == null && safeUndoCorner == PdfFloatingCorner.TOP_RIGHT) with(density) { 64.dp.toPx() } else 0f,
                onCornerSnapped = { snapped ->
                    ui.localUndoRedoCorner = snapped
                    onUndoRedoFloatingCornerChanged(snapped)
                }
            ) { dragMod ->
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.pill),
                    color = readerSurface,
                    border = BorderStroke(0.75.dp, MaterialTheme.scholarColors.hairlineBorder),
                    shadowElevation = 3.dp,
                    modifier = dragMod.zIndex(32f).readerEntrance(Unit).testTag("pdf_floating_undo_redo_pill")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 6.dp, end = 2.dp)
                    ) {
                        Icon(
                            Icons.Rounded.DragIndicator,
                            contentDescription = if (isAr) "اسحب لنقل التراجع والإعادة" else com.example.core.uiLabel("Drag Undo/Redo"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(14.dp)
                        )
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = performSingleUndo,
                            enabled = canUndoAnnotation,
                            modifier = Modifier.testTag("pdf_floating_undo_button")
                        ) {
                            Icon(
                                ReaderIcons.Undo,
                                contentDescription = if (isAr) "تراجع" else com.example.core.uiLabel("Undo"),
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
                                ReaderIcons.Redo,
                                contentDescription = if (isAr) "إعادة" else com.example.core.uiLabel("Redo"),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                            }
                        }
                    }
                }
            }
        }

        if (isFullscreen && selectedFile != null && onToggleFullscreen != null) {
            PdfFullscreenCornerControls(
                currentPageNumber = currentPageNumber,
                totalPages = safeTotalPages,
                isAr = isAr,
                onOpenPageNavigator = { ui.showPageNavigatorSheet = true },
                onExitFullscreen = onToggleFullscreen,
                showPage = ui.isReadingBarVisible,
                modifier = Modifier
                    // The pen dock uses zIndex 30. Keep the exit target on the opposite edge.
                    .zIndex(31f)
                    .align(
                        if (isAnnotationToolbarVisible && !dockBelowCenter)
                            Alignment.BottomEnd
                        else Alignment.TopEnd
                    )
                    .padding(12.dp)
            )
        }

        val barAtTop = if (isAnnotationToolbarVisible) dockBelowCenter else !ui.localPenCorner.isTop
        val showReadingCapsule = selectedFile != null &&
            !isFullscreen &&
            !ui.showTextOverlay &&
            !isOfficeVisualFormat &&
            doc.activeSelection == null &&
            ui.isReadingBarVisible

        AnimatedVisibility(
            visible = showReadingCapsule,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .zIndex(31f)
                .align(if (barAtTop) Alignment.TopCenter else Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(top = if (!barAtTop) 0.dp else if (showFloatingUndoRedoPill && safeUndoCorner.isTop) 68.dp else 10.dp)
                .padding(bottom = if (barAtTop) 0.dp else if (showFloatingUndoRedoPill && !safeUndoCorner.isTop) {
                    68.dp
                } else 10.dp)
        ) {
            PdfReadingControlsBar(
                currentPageNumber = currentPageNumber,
                totalPages = safeTotalPages,
                zoomScale = gestureState.zoomScale,
                isAr = isAr,
                annotationCountOnCurrentPage = annotationCountOnCurrentPage,
                onPreviousPage = onPreviousPage,
                onNextPage = onNextPage,
                onOpenPageNavigator = { ui.showPageNavigatorSheet = true },
                onResetZoom = {
                    val layout = readingList.layoutInfo
                    val center = layout.viewportSize.height / 2f
                    val anchor = com.example.domain.pdf.PdfZoomAnchorMath.captureAnchor(
                        layout.visibleItemsInfo.map { VisiblePageSnapshot(it.index, it.offset, it.size) },
                        center, gestureState.zoomScale)
                    gestureState.resetZoomAndPan()
                    if (anchor != null && !isOfficeVisualFormat) {
                        val target = com.example.domain.pdf.PdfZoomAnchorMath.computeAnchoredScrollPosition(
                            anchor, 1f, center, spacingPx)
                        readingList.requestScrollToItem(target.firstVisibleItemIndex, target.firstVisibleItemScrollOffset)
                    }
                },
                onToggleFullscreen = onToggleFullscreen
            )
        }

        val currentSelSnapshot = doc.activeSelection
        val selLayout = currentSelSnapshot?.let { doc.loadedPageLayouts[it.pageNumber] }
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
                        val baseAnchor = doc.selectionAnchorWordIdx.takeIf { it in selLayout.words.indices }
                            ?: currentSelSnapshot.normalizedStart
                        PdfTextSelectionEngine.expandSelection(selLayout, baseAnchor, newScope)?.let {
                            doc.activeSelection = it
                        }
                    },
                    onCopy = {
                        clipboardManager.setText(AnnotatedString(selectedTextStr))
                        doc.activeSelection = null
                        ui.stylusToastMessage = if (isAr) "تم نسخ النص المحدد" else com.example.core.uiLabel("Copied selected text")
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
                        doc.activeSelection = null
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
                        doc.activeSelection = null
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
                        doc.activeSelection = null
                    },
                    onCreateStickyNote = {
                        val firstRect = PdfTextSelectionEngine.computeSelectionLineRects(selLayout, currentSelSnapshot).firstOrNull()
                        val anchorPt = if (firstRect != null) {
                            NormalizedStrokePoint(
                                (firstRect.x + firstRect.width).coerceIn(0.06f, 0.94f),
                                (firstRect.y + firstRect.height * 0.4f).coerceIn(0.06f, 0.94f)
                            )
                        } else NormalizedStrokePoint(0.75f, 0.25f)
                        ui.pendingStickyNoteAnchor = Triple(currentSelSnapshot.pageNumber, anchorPt, selectedTextStr.take(400))
                        doc.activeSelection = null
                    },
                    onAiAction = { aiAction ->
                        val ctxText = PdfTextSelectionEngine.selectionContext(selLayout, currentSelSnapshot).ifBlank {
                            pagesByNumber[currentSelSnapshot.pageNumber]?.extractedText.orEmpty()
                        }
                        onRunSelectionAiAction(aiAction, selectedTextStr, currentSelSnapshot.pageNumber, ctxText)
                    },
                    onAskAiTutor = {
                        onExplainSelectedSnippet(selectedTextStr)
                        doc.activeSelection = null
                    },
                    onCompareSelected = {
                        onCompareSelectedSnippet(selectedTextStr, selectedFile.displayName, currentSelSnapshot.pageNumber)
                        doc.activeSelection = null
                    },
                    onSearchInDocument = {
                        ui.inDocSearchInitialQuery = selectedTextStr.take(64)
                        ui.showInDocSearchDialog = true
                        doc.activeSelection = null
                    },
                    onExtractToNotes = {
                        onSaveExtractedSelectionNote(selectedFile.displayName, currentSelSnapshot.pageNumber, selectedTextStr)
                        doc.activeSelection = null
                    },
                    onDismiss = { doc.activeSelection = null },
                    modifier = Modifier
                        .align(if (barAtTop) Alignment.TopCenter else Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 12.dp)
                )
            }
        }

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
                    ui.stylusToastMessage = if (isAr) "تم نسخ الإجابة" else com.example.core.uiLabel("Copied AI result")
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
                    ui.stylusToastMessage = if (isAr) "تم تثبيت النتيجة كملاحظة لاصقة" else com.example.core.uiLabel("Pinned as Sticky Note")
                },
                onDismiss = onDismissSelectionAiResult,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            )
        }

        AnimatedVisibility(
            visible = ui.stylusToastMessage != null,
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
                        text = ui.stylusToastMessage.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }
    }
}
