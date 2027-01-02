package com.example.ui.components.pdf

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.PdfPageEntity
import com.example.domain.pdf.ActiveSourceHighlight
import com.example.domain.pdf.EraserBehaviorMode
import com.example.domain.pdf.HandwritingBeautificationSettings
import com.example.domain.pdf.HandwritingToolSettings
import com.example.domain.pdf.LassoSelectionState
import com.example.domain.pdf.NormalizedStrokePoint
import com.example.domain.pdf.PdfAnnotationGeometry
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfPageAnnotation
import com.example.domain.pdf.PdfPageRenderer
import com.example.domain.pdf.PdfPageTextLayout
import com.example.domain.pdf.PdfTextSelectionRange
import com.example.domain.pdf.PenToolSettings
import com.example.domain.pdf.TemporaryLaserStroke
import com.example.domain.rag.NormalizedPdfRect
import com.example.ui.components.DocumentBakedInkCachePool
import com.example.ui.components.PdfGestureState
import com.example.ui.components.PdfLiveDrawingState
import com.example.ui.components.PdfPageTextSelectionLayer
import com.example.ui.components.drawDirectPdfInk
import com.example.ui.components.pdfFingerPageInteraction
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Calm, spacious empty state when no document is currently open in the viewer.
 */
@Composable
fun PdfEmptyStateView(
    isAr: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier.padding(horizontal = 32.dp, vertical = 24.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(ScholarRadius.lg),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                    contentDescription = if (isAr) "لم يتم اختيار ملف" else com.example.core.uiLabel("No document selected"),
                    modifier = Modifier.size(32.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = if (isAr) "افتح مستنداً للبدء" else com.example.core.uiLabel("Open a document to start reading"),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (isAr) {
                "استورد ملف PDF أو مستنداً دراسياً لقراءة الصفحات، تدوين الملاحظات، والشرح التفاعلي."
            } else {
                "${com.example.core.uiLabel("Import a PDF or study document to read pages, annotate freely, and explore AI explanations")}."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Single rendered PDF page surface inside the continuous vertical reader.
 * Preserves 120Hz direct-on-PDF ink baking, zero-flicker zoomBucket caching,
 * stylus palm rejection, and exact 0px coordinate alignment for selection handles.
 */
@Composable
internal fun PdfContinuousPageSurface(
    pdfFileId: String,
    pageNumber: Int,
    totalPages: Int,
    basePageWidthDp: Dp,
    basePageWidthPx: Int = 1080,
    fullResolution: Boolean = true,
    pdfLocalFile: File?,
    pdfPageRenderer: PdfPageRenderer?,
    pageEntity: PdfPageEntity?,
    isRecoveringPdfFromCloud: Boolean,
    fileVersion: Pair<Long, Long>?,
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
    isAr: Boolean,
    isScrollInProgress: () -> Boolean,
    nightMode: Boolean = false,
    onLongPressSelectWord: (pageNumber: Int, normX: Float, normY: Float) -> Unit,
    onLongPressDragExpand: (pageNumber: Int, normX: Float, normY: Float) -> Unit,
    onHandleDragStart: (pageNumber: Int, isStartHandle: Boolean) -> Unit,
    onDragSelectionHandle: (pageNumber: Int, isStartHandle: Boolean, normX: Float, normY: Float) -> Unit,
    onHandleDragEnd: () -> Unit,
    onFingerTapPage: (pageNumber: Int, normX: Float, normY: Float) -> Unit,
    onAspectRatioMeasured: (Int, Float) -> Unit,
    onExpireLaserStrokes: (Long) -> Unit
) {
    val fileModified = fileVersion?.first ?: 0L
    val fileLength = fileVersion?.second ?: 0L
    val fileExists = fileLength > 0L
    val adaptiveBaseWidthPx = remember(basePageWidthPx, fullResolution) {
        if (fullResolution) com.example.domain.pdf.PdfRenderCache.quantizeTargetWidthPx(basePageWidthPx.coerceAtLeast(720), 1f)
        else com.example.domain.pdf.ReaderPageWindow.PREVIEW_WIDTH
    }

    var lastValidBitmap by remember(pdfFileId, pageNumber, fileModified, fileLength) {
        mutableStateOf(fallbackCurrentPageBitmap)
    }
    var isPageRenderInFlight by remember(pdfFileId, pageNumber, fileExists, fileModified, fileLength) {
        mutableStateOf(fileExists && lastValidBitmap == null)
    }

    DisposableEffect(pdfFileId, pageNumber) {
        onDispose { lastValidBitmap = null }
    }

    val zoomBucket by remember(fullResolution, gestureState) {
        derivedStateOf { if (fullResolution) com.example.domain.pdf.ReaderPageWindow.zoomBucket(gestureState.zoomScale) else 1f }
    }
    val pageDimensions by produceState<com.example.domain.pdf.PdfPageDimensions?>(null,
        pdfFileId, pageNumber, fileVersion, pdfLocalFile) {
        value = null
        if (pdfLocalFile != null && fileExists) value = pdfPageRenderer?.getPageDimensions(pdfLocalFile, pageNumber - 1)
    }

    val pageBitmap by androidx.compose.runtime.key(pdfFileId, pageNumber, pdfLocalFile?.absolutePath, fileModified, fileLength) {
        produceState<Bitmap?>(
            initialValue = lastValidBitmap ?: fallbackCurrentPageBitmap,
            pdfFileId,
            pageNumber,
            adaptiveBaseWidthPx,
            zoomBucket,
            pdfLocalFile?.absolutePath,
            fileExists,
            fileModified,
            fileLength
        ) {
            val file = pdfLocalFile
            val renderer = pdfPageRenderer
            if (file != null && renderer != null && fileExists) {
                // Fast path: exact target-resolution cache hit avoids mutex contention & re-render
                val (exact, preview) = withContext(Dispatchers.IO) {
                    val hit = renderer.getExactCachedPageBitmap(file, pageNumber, adaptiveBaseWidthPx, zoomBucket)
                    hit to if (hit == null || hit.isRecycled) {
                        renderer.getCachedPageBitmap(file, pageNumber, adaptiveBaseWidthPx, zoomBucket)
                    } else null
                }
                if (exact != null && !exact.isRecycled) {
                    lastValidBitmap = exact
                    value = exact
                    isPageRenderInFlight = false
                    return@produceState
                }
                // Instant zero-flicker preview from best available bucket while exact bucket renders
                if (preview != null && !preview.isRecycled) {
                    lastValidBitmap = preview
                    value = preview
                }
                isPageRenderInFlight = true
                try {
                    if (pageNumber == 1 && value == null && adaptiveBaseWidthPx > 640) {
                        renderer.renderThumbnailBitmap(file, 320)?.takeUnless { it.isRecycled }?.let {
                            lastValidBitmap = it
                            value = it
                        }
                    }
                    if (zoomBucket > 1.0f) {
                        delay(110L)
                    }
                    val rendered = renderer.renderPageToBitmap(
                        file = file,
                        pageNumber = pageNumber,
                        maxDimension = adaptiveBaseWidthPx,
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
    }
    val displayBitmap = (pageBitmap?.takeIf { !it.isRecycled })
        ?: (lastValidBitmap?.takeIf { !it.isRecycled })
        ?: (fallbackCurrentPageBitmap?.takeIf { !it.isRecycled })

    val aspectRatio = remember(pageDimensions, displayBitmap) {
        val dimensions = pageDimensions
        if (dimensions != null) {
            (dimensions.widthPt.toFloat() / dimensions.heightPt.coerceAtLeast(1)).coerceIn(0.45f, 2.2f)
        } else if (displayBitmap != null && displayBitmap.height > 0) {
            (displayBitmap.width.toFloat() / displayBitmap.height.toFloat()).coerceIn(0.45f, 2.2f)
        } else {
            0.707f
        }
    }

    LaunchedEffect(pageNumber, aspectRatio) {
        onAspectRatioMeasured(pageNumber, aspectRatio)
    }

    // The first frame after a split change can precede the viewport effect.
    val physicalWidth = with(androidx.compose.ui.platform.LocalDensity.current) { basePageWidthDp.toPx() }
    val layoutZoom = minOf(gestureState.zoomScale, PdfGestureState.maxZoomForPage(physicalWidth))
    val zoomedPageWidthDp = basePageWidthDp * layoutZoom
    val zoomedPageHeightDp = zoomedPageWidthDp / aspectRatio
    var tileRegion by remember(pdfFileId, pageNumber) { mutableStateOf<android.graphics.Rect?>(null) }
    var tilePageSize by remember(pdfFileId, pageNumber) { mutableStateOf(IntSize.Zero) }
    val tileEnabled = fullResolution && layoutZoom >= 3.0f && !gestureState.isMultiTouchActive
    val tile by androidx.compose.runtime.key(pdfFileId, pageNumber, pdfLocalFile?.absolutePath, fileModified, fileLength) {
        produceState<Triple<android.graphics.Rect, Bitmap, IntSize>?>(null, tileEnabled, tileRegion,
            tilePageSize, pdfFileId, pageNumber, fileModified) {
            val region = tileRegion
            if (!tileEnabled || region == null || pdfLocalFile == null || pdfPageRenderer == null) {
                value = null
            } else {
                if (value?.third != tilePageSize) value = null
                delay(125)
                val bitmap = pdfPageRenderer.renderVisibleRegion(pdfLocalFile, pageNumber,
                    tilePageSize.width, tilePageSize.height, region)
                if (bitmap != null) value = Triple(android.graphics.Rect(region), bitmap, tilePageSize)
            }
        }
    }

    val inkSize = with(androidx.compose.ui.platform.LocalDensity.current) {
        androidx.compose.ui.geometry.Size(zoomedPageWidthDp.roundToPx().toFloat(), zoomedPageHeightDp.roundToPx().toFloat())
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(zoomedPageHeightDp)
            .testTag("pdf_continuous_page_$pageNumber")
            .drawWithContent { clipRect { this@drawWithContent.drawContent() } }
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
                smoothingLevel = handwritingSettings.smoothingLevel,
                documentSize = inkSize,
                pageOriginX = { (gestureState.viewportWidthPx - inkSize.width) / 2f + gestureState.panOffsetX }
            ),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .requiredWidth(zoomedPageWidthDp)
                .height(zoomedPageHeightDp)
                .graphicsLayer {
                    translationX = gestureState.panOffsetX
                }
                .background(if (nightMode) Color(0xFF14181F) else Color.White)
                .pdfFingerPageInteraction(
                    gestureState = gestureState,
                    pageNumber = pageNumber,
                    isScrollInProgress = isScrollInProgress,
                    onLongPressSelectWord = { nx, ny -> onLongPressSelectWord(pageNumber, nx, ny) },
                    onLongPressDragExpand = { nx, ny -> onLongPressDragExpand(pageNumber, nx, ny) },
                    onFingerTap = { nx, ny -> onFingerTapPage(pageNumber, nx, ny) }
                )
                .onGloballyPositioned { coordinates ->
                    if (tileEnabled) {
                        val bounds = coordinates.boundsInWindow()
                        val origin = coordinates.positionInWindow()
                        val width = coordinates.size.width
                        val height = coordinates.size.height
                        fun start(value: Float, max: Int) = ((value.toInt() / 256) * 256 - 256).coerceIn(0, max)
                        fun end(value: Float, max: Int) = (((value.toInt() + 255) / 256) * 256 + 256).coerceIn(0, max)
                        val l = start(bounds.left - origin.x, width)
                        val t = start(bounds.top - origin.y, height)
                        val r = minOf(end(bounds.right - origin.x, width), l + 3072)
                        val b = minOf(end(bounds.bottom - origin.y, height), t + 3072)
                        val rect = if (r > l && b > t && bounds.width > 0f && bounds.height > 0f)
                            android.graphics.Rect(l, t, r, b) else null
                        tilePageSize = coordinates.size
                        if (rect != tileRegion) tileRegion = rect
                    }
                }
                .testTag("pdf_page_surface_$pageNumber")
        ) {
            val directInkModifier = Modifier.fillMaxSize()

            val displayImageBitmap = remember(displayBitmap) {
                displayBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
            }
            val nightModeFilter = remember(nightMode) {
                if (nightMode) {
                    val matrix = floatArrayOf(
                        -0.88f, 0f, 0f, 0f, 224f,
                        0f, -0.88f, 0f, 0f, 224f,
                        0f, 0f, -0.84f, 0f, 220f,
                        0f, 0f, 0f, 1f, 0f
                    )
                    androidx.compose.ui.graphics.ColorFilter.colorMatrix(
                        androidx.compose.ui.graphics.ColorMatrix(matrix)
                    )
                } else null
            }

            if (displayImageBitmap != null) {
                Box(directInkModifier) {
                    Image(
                        bitmap = displayImageBitmap,
                        contentDescription = if (isAr) "صفحة PDF رقم $pageNumber" else "${com.example.core.uiLabel("PDF page")} $pageNumber",
                        contentScale = ContentScale.FillBounds,
                        colorFilter = nightModeFilter,
                        modifier = Modifier.fillMaxSize()
                    )
                    val highRes = tile
                    if (tileEnabled && highRes != null && !highRes.second.isRecycled) {
                        val image = remember(highRes.second) { highRes.second.asImageBitmap() }
                        Canvas(Modifier.fillMaxSize()) {
                            if (size.width.toInt() == highRes.third.width && size.height.toInt() == highRes.third.height) {
                                drawImage(image, dstOffset = IntOffset(highRes.first.left, highRes.first.top),
                                    dstSize = IntSize(highRes.first.width(), highRes.first.height()), colorFilter = nightModeFilter)
                            }
                        }
                    }
                }
            } else if (isPageRenderInFlight || isFallbackRendering || isRecoveringPdfFromCloud || (pdfLocalFile != null && fileVersion == null)) {
                Box(
                    modifier = directInkModifier,
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (isRecoveringPdfFromCloud) {
                                if (isAr) "جارٍ استعادة صفحة $pageNumber..." else "${com.example.core.uiLabel("Restoring page")} $pageNumber..."
                            } else {
                                if (isAr) "صفحة $pageNumber..." else "${com.example.core.uiLabel("Page")} $pageNumber..."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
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
                                shape = RoundedCornerShape(ScholarRadius.xs),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Text(
                                    text = if (isAr) {
                                        "محتوى الصفحة $pageNumber المسترجع (يمكنك الكتابة بالقلم مباشرة)"
                                    } else {
                                        "${com.example.core.uiLabel("Restored text for page")} $pageNumber (${com.example.core.uiLabel("ready for annotations")})"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                imageVector = Icons.Rounded.PictureAsPdf,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (isAr) "صفحة $pageNumber جاهزة للكتابة بالقلم" else "${com.example.core.uiLabel("Page")} $pageNumber ${com.example.core.uiLabel("ready for notes")}",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFF334155),
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (isAr) {
                                    "ملف PDF الأصلي غير متوفر محلياً — ملاحظاتك محفوظة"
                                } else {
                                    com.example.core.uiLabel("Original PDF binary is unavailable locally — annotations remain saved")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF64748B),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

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
        }
    }
}

internal fun handlePenStrokeStart(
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
    onClearLasso: () -> Unit,
    pageAspectRatio: Float = .707f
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
                opacity = (toolSettings.opacity*toolSettings.inkFlow).coerceAtLeast(.08f),
                pattern = toolSettings.pattern, dashLength = toolSettings.dashLength, dashGap = toolSettings.dashGap,
                pressureSensitive = toolSettings.pressureSensitive || toolSettings.nibContrast > 0f,
                points = emptyList()
            )
            liveDrawingState.straightHighlight = toolSettings.autoShapeEnabled && activeTool in PdfAnnotationTool.HIGHLIGHT_FAMILY
            liveDrawingState.inkStyle = toolSettings
            liveDrawingState.startStroke(meta, toolSettings.sample(point, null, pageAspectRatio), holdShapeEnabled = toolSettings.autoShapeEnabled, pageAspectRatio = pageAspectRatio)
        }

        activeTool == PdfAnnotationTool.ERASER -> {
            onClearLasso()
            val effectiveAnnotations = liveDrawingState.resolveEffectivePageAnnotations(pageNumber, pageAnnotations)
            liveDrawingState.eraseHighlightsOnly = toolSettings.eraseHighlightsOnly
            liveDrawingState.areaErase = toolSettings.areaErase
            if (toolSettings.areaErase) {
                liveDrawingState.inProgressLassoPoints.clear()
                liveDrawingState.inProgressLassoPoints.add(point)
                liveDrawingState.invalidateDraw()
                return
            }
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
                val handleDist = hypot(point.x - (bounds.x + bounds.width), point.y - bounds.bottom)
                if (handleDist <= 0.055f && selectedOriginals.isNotEmpty()) {
                    liveDrawingState.beginLassoDragSession(pageNumber, selectedOriginals)
                    onSetLassoDragState(false, true, point)
                    return
                }
                val expanded = NormalizedPdfRect(
                    x = bounds.x - 0.02f,
                    y = (bounds.y - 0.02f).coerceAtLeast(0f),
                    width = bounds.width + 0.04f,
                    height = (bounds.height + 0.04f).coerceAtMost(1f)
                )
                if (point.x in expanded.x..(expanded.x + expanded.width) && point.y in expanded.y..expanded.bottom && selectedOriginals.isNotEmpty()) {
                    liveDrawingState.beginLassoDragSession(pageNumber, selectedOriginals)
                    onSetLassoDragState(true, false, point)
                    return
                }
            }
            onClearLasso()
            onSetLassoDragState(false, false, null)
            liveDrawingState.rectangularLasso = toolSettings.rectangularLasso
            liveDrawingState.lassoMask = toolSettings.lassoMask
            liveDrawingState.inProgressLassoPoints.clear()
            liveDrawingState.inProgressLassoPoints.add(point)
            liveDrawingState.invalidateDraw()
        }

        activeTool == PdfAnnotationTool.LASER_POINTER -> {
            onClearLasso()
            liveDrawingState.laserStyle = toolSettings
            liveDrawingState.inProgressLaserPoints.clear()
            liveDrawingState.inProgressLaserPoints.add(point)
            liveDrawingState.invalidateDraw()
        }
    }
}

internal fun handlePenStrokeMove(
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
                point = liveDrawingState.inkStyle.sample(point, liveDrawingState.inProgressPoints.lastOrNull(), liveDrawingState.livePageAspectRatio),
                minDistanceNorm = strokeMinDistanceNorm,
                stabilization = stabilization
            )
        }

        activeTool == PdfAnnotationTool.ERASER -> {
            if (liveDrawingState.areaErase) {
                liveDrawingState.inProgressLassoPoints.add(point)
                liveDrawingState.invalidateDraw()
                return
            }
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
                    val newBounds = PdfAnnotationGeometry.unionAnnotationBounds(moved)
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
                    val newBounds = PdfAnnotationGeometry.unionAnnotationBounds(resized)
                    onUpdateLassoSelection(activeSel.copy(selectionBounds = newBounds))
                    onUpdateLassoDragLastPoint(point)
                }
            } else {
                val last = liveDrawingState.inProgressLassoPoints.lastOrNull()
                if (last == null || hypot(point.x - last.x, point.y - last.y) >= 0.0025f) {
                    val path = liveDrawingState.inProgressLassoPoints
                    if (liveDrawingState.rectangularLasso && path.isNotEmpty()) {
                        val origin = path.first()
                        path.clear()
                        path.add(origin)
                        path.add(origin.copy(x = point.x))
                        path.add(point)
                        path.add(origin.copy(y = point.y))
                        path.add(origin)
                    } else path.add(point)
                    liveDrawingState.invalidateDraw()
                }
            }
        }

        activeTool == PdfAnnotationTool.LASER_POINTER -> {
            val last = liveDrawingState.inProgressLaserPoints.lastOrNull()
            if (last == null || hypot(point.x - last.x, point.y - last.y) >= 0.0018f) {
                if (!liveDrawingState.laserStyle.laserTrail) liveDrawingState.inProgressLaserPoints.clear()
                liveDrawingState.inProgressLaserPoints.add(point)
                liveDrawingState.invalidateDraw()
            }
        }
    }
}

internal fun handlePenStrokeEnd(
    pageNumber: Int,
    activeTool: PdfAnnotationTool,
    stabilization: Float,
    autoShapeEnabled: Boolean,
    beautificationSettings: HandwritingBeautificationSettings,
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
            if (liveDrawingState.areaErase) {
                val path = liveDrawingState.inProgressLassoPoints
                if (path.size >= 3) {
                    val erased = liveDrawingState.resolveEffectivePageAnnotations(pageNumber,pageAnnotations).filter {
                        !it.isStickyNote && liveDrawingState.canEdit(it) && (!liveDrawingState.eraseHighlightsOnly ||
                            com.example.domain.pdf.PdfInkLayer.of(it) == com.example.domain.pdf.PdfInkLayer.HIGHLIGHTS) &&
                            PdfAnnotationGeometry.isAnnotationSelectedByLasso(it, path)
                    }
                    if (erased.isNotEmpty()) onDeleteAnnotations(erased)
                }
                path.clear()
                liveDrawingState.areaErase = false
                liveDrawingState.invalidateDraw()
                return
            }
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
                    liveDrawingState.canEdit(ann) &&
                        (liveDrawingState.lassoMask and (1 shl com.example.domain.pdf.PdfInkLayer.of(ann).ordinal)) != 0 &&
                        PdfAnnotationGeometry.isAnnotationSelectedByLasso(ann, polygon)
                }
                if (matching.isNotEmpty()) {
                    val unionBounds = PdfAnnotationGeometry.unionAnnotationBounds(matching)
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
                        style = liveDrawingState.laserStyle,
                        finishedAtMillis = System.currentTimeMillis()
                    )
                )
            }
            liveDrawingState.inProgressLaserPoints.clear()
            liveDrawingState.invalidateDraw()
        }
    }
}
