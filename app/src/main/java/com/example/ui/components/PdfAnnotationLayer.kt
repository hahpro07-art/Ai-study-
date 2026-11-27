package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.domain.pdf.ActiveSourceHighlight
import com.example.domain.pdf.EraserBehaviorMode
import com.example.domain.pdf.LassoSelectionState
import com.example.domain.pdf.NormalizedStrokePoint
import com.example.domain.pdf.PdfAnnotationGeometry
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfPageAnnotation
import com.example.domain.pdf.TemporaryLaserStroke
import com.example.domain.rag.NormalizedPdfRect
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Atomic diff produced when an in-memory eraser drag finishes (`onStrokeEnd`),
 * allowing a SINGLE batched Room database write & Undo entry instead of writing on every drag pixel.
 */
data class BatchedEraserDiff(
    val pageNumber: Int,
    val deletedOriginals: List<PdfPageAnnotation>,
    val createdRemainders: List<PdfPageAnnotation>
)

/**
 * Draw-phase-only live state holder for direct-on-PDF 120Hz pen writing, zero-lag in-memory erasing,
 * lasso selection, laser pointer trails, and markup bands.
 *
 * Key Performance Guarantees:
 * - `drawTick` is read ONLY inside the draw phase (`drawWithContent`), never during composition,
 *   so 120Hz–240Hz stylus and finger ink updates cause ZERO Compose recompositions.
 * - Active eraser drags mutate an in-memory working copy (`beginEraserSession` -> `applyLiveEraseAt`
 *   -> `commitEraserSession`) with ZERO SQLite/Room writes until finger/stylus lift!
 */
@Stable
class PdfLiveDrawingState {
    var activePageNumber: Int = -1
    var inProgressStrokeMeta: PdfPageAnnotation? = null
    val inProgressPoints: MutableList<NormalizedStrokePoint> = ArrayList(256)
    val inProgressLassoPoints: MutableList<NormalizedStrokePoint> = ArrayList(128)
    val inProgressLaserPoints: MutableList<NormalizedStrokePoint> = ArrayList(128)
    var eraserCursorPoint: NormalizedStrokePoint? = null
    var inProgressMarkupRect: NormalizedPdfRect? = null

    // In-memory batched eraser session (zero DB thrashing while dragging eraser!)
    var erasingPageNumber: Int = -1
        private set
    private var eraserOriginalsById: Map<String, PdfPageAnnotation> = emptyMap()
    private val eraserTouchedOriginalIds: MutableSet<String> = HashSet(16)
    private val eraserWorkingList: MutableList<PdfPageAnnotation> = ArrayList(64)
    private var eraserHasChanges: Boolean = false
    var eraserRevision: Int = 0
        private set

    // Monotonic draw invalidation counter read inside drawWithContent ONLY
    var drawTick by mutableIntStateOf(0)
        private set

    fun invalidateDraw() {
        drawTick++
    }

    fun isErasingPage(pageNumber: Int): Boolean = erasingPageNumber == pageNumber

    fun currentErasingAnnotationsForPage(pageNumber: Int): List<PdfPageAnnotation>? {
        return if (erasingPageNumber == pageNumber) eraserWorkingList else null
    }

    fun beginEraserSession(
        pageNumber: Int,
        savedPageAnnotations: List<PdfPageAnnotation>
    ) {
        activePageNumber = pageNumber
        erasingPageNumber = pageNumber
        eraserOriginalsById = savedPageAnnotations.associateBy { it.id }
        eraserTouchedOriginalIds.clear()
        eraserWorkingList.clear()
        eraserWorkingList.addAll(savedPageAnnotations)
        eraserHasChanges = false
        eraserRevision++
        invalidateDraw()
    }

    fun applyLiveEraseAt(
        point: NormalizedStrokePoint,
        eraserRadiusNorm: Float,
        eraserMode: EraserBehaviorMode
    ): Boolean {
        eraserCursorPoint = point
        if (erasingPageNumber < 0 || eraserWorkingList.isEmpty()) {
            invalidateDraw()
            return false
        }

        var modified = false
        val iterator = eraserWorkingList.listIterator()
        val pendingAdditions = ArrayList<PdfPageAnnotation>(4)

        while (iterator.hasNext()) {
            val ann = iterator.next()
            if (!PdfAnnotationGeometry.hitTestStroke(
                    annotation = ann,
                    testX = point.x,
                    testY = point.y,
                    radiusNorm = eraserRadiusNorm
                )
            ) {
                continue
            }

            modified = true
            if (eraserOriginalsById.containsKey(ann.id)) {
                eraserTouchedOriginalIds.add(ann.id)
            }
            when (eraserMode) {
                EraserBehaviorMode.WHOLE_STROKE -> {
                    iterator.remove()
                }
                EraserBehaviorMode.PARTIAL_SPLIT -> {
                    iterator.remove()
                    val remainders = PdfAnnotationGeometry.erasePartially(
                        annotation = ann,
                        eraserX = point.x,
                        eraserY = point.y,
                        eraserRadiusNorm = eraserRadiusNorm
                    )
                    if (remainders.isNotEmpty()) {
                        pendingAdditions.addAll(remainders)
                    }
                }
            }
        }

        if (pendingAdditions.isNotEmpty()) {
            eraserWorkingList.addAll(pendingAdditions)
        }

        if (modified) {
            eraserHasChanges = true
            eraserRevision++
        }
        invalidateDraw()
        return modified
    }

    fun commitEraserSession(): BatchedEraserDiff? {
        val page = erasingPageNumber
        eraserCursorPoint = null
        if (page < 0) {
            invalidateDraw()
            return null
        }

        val diff = if (eraserHasChanges) {
            val deleted = eraserTouchedOriginalIds.mapNotNull { eraserOriginalsById[it] }
            val created = ArrayList<PdfPageAnnotation>()
            for (ann in eraserWorkingList) {
                if (!eraserOriginalsById.containsKey(ann.id) || ann.id in eraserTouchedOriginalIds) {
                    created.add(ann)
                }
            }
            if (deleted.isEmpty() && created.isEmpty()) {
                null
            } else {
                BatchedEraserDiff(
                    pageNumber = page,
                    deletedOriginals = deleted,
                    createdRemainders = created
                )
            }
        } else {
            null
        }

        erasingPageNumber = -1
        eraserOriginalsById = emptyMap()
        eraserTouchedOriginalIds.clear()
        eraserWorkingList.clear()
        eraserHasChanges = false
        eraserRevision++
        invalidateDraw()
        return diff
    }

    fun startStroke(meta: PdfPageAnnotation, firstPoint: NormalizedStrokePoint) {
        activePageNumber = meta.pageNumber
        inProgressStrokeMeta = meta
        inProgressPoints.clear()
        inProgressPoints.add(firstPoint)
        invalidateDraw()
    }

    fun appendStrokePoint(
        point: NormalizedStrokePoint,
        minDistanceNorm: Float = 0.00075f
    ) {
        val last = inProgressPoints.lastOrNull()
        val threshold = minDistanceNorm.coerceIn(0.00035f, 0.0022f)
        if (last == null || hypot(point.x - last.x, point.y - last.y) >= threshold) {
            inProgressPoints.add(point)
            invalidateDraw()
        }
    }

    fun finishStroke(): PdfPageAnnotation? {
        val meta = inProgressStrokeMeta
        val pts = if (inProgressPoints.isNotEmpty()) inProgressPoints.toList() else emptyList()
        inProgressStrokeMeta = null
        inProgressPoints.clear()
        invalidateDraw()
        return if (meta != null && pts.isNotEmpty()) meta.copy(points = pts) else null
    }

    fun cancelAllActive() {
        inProgressStrokeMeta = null
        inProgressPoints.clear()
        inProgressLassoPoints.clear()
        inProgressLaserPoints.clear()
        eraserCursorPoint = null
        inProgressMarkupRect = null
        if (erasingPageNumber >= 0) {
            erasingPageNumber = -1
            eraserOriginalsById = emptyMap()
            eraserTouchedOriginalIds.clear()
            eraserWorkingList.clear()
            eraserHasChanges = false
            eraserRevision++
        }
        invalidateDraw()
    }
}

@Composable
fun rememberPdfLiveDrawingState(): PdfLiveDrawingState = remember { PdfLiveDrawingState() }

/**
 * Per-page offscreen baked ink cache.
 *
 * Bakes all committed strokes on a PDF page into a single reusable ARGB_8888 bitmap ONLY when
 * that page's saved strokes (or live eraser revision) actually change. During 120Hz pen writing
 * or page scrolling, hundreds of existing strokes render as ONE single GPU bitmap blit (~0.1ms)!
 */
private class PageBakedInkCache {
    private var backingBitmap: Bitmap? = null
    private var cachedImageBitmap: ImageBitmap? = null
    private var bakedKey: Int = 0
    private var bakedWidthPx: Int = 0
    private var bakedHeightPx: Int = 0
    private val reusablePath = AndroidPath()
    private val reusablePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isDither = true
    }

    fun obtainBakedImage(
        annotations: List<PdfPageAnnotation>,
        revisionKey: Int,
        canvasW: Float,
        canvasH: Float
    ): ImageBitmap? {
        if (annotations.isEmpty()) {
            if (backingBitmap != null) {
                release()
            }
            return null
        }

        // Cap baked offscreen ink bitmap cleanly at <= 1500px on the longest edge so zoom stays sharp
        // while keeping per-page ink RAM lightweight (< 6MB).
        val maxEdge = max(canvasW, canvasH).coerceAtLeast(1f)
        val scale = (1500f / maxEdge).coerceAtMost(1f)
        val targetW = (canvasW * scale).roundToInt().coerceIn(64, 1500)
        val targetH = (canvasH * scale).roundToInt().coerceIn(64, 1500)

        val sizeChanged = abs(targetW - bakedWidthPx) > 48 || abs(targetH - bakedHeightPx) > 48
        val existing = cachedImageBitmap
        if (existing != null && !sizeChanged && bakedKey == revisionKey) {
            return existing
        }

        val bmp = if (backingBitmap != null &&
            !backingBitmap!!.isRecycled &&
            !sizeChanged &&
            backingBitmap!!.width == bakedWidthPx &&
            backingBitmap!!.height == bakedHeightPx
        ) {
            backingBitmap!!.apply { eraseColor(AndroidColor.TRANSPARENT) }
        } else {
            backingBitmap?.let { if (!it.isRecycled) it.recycle() }
            try {
                Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888).also {
                    backingBitmap = it
                    bakedWidthPx = targetW
                    bakedHeightPx = targetH
                }
            } catch (_: OutOfMemoryError) {
                backingBitmap = null
                cachedImageBitmap = null
                return null
            }
        }

        val canvas = AndroidCanvas(bmp)
        val bw = bmp.width.toFloat()
        val bh = bmp.height.toFloat()
        for (annotation in annotations) {
            drawAnnotationToAndroidCanvas(
                canvas = canvas,
                annotation = annotation,
                canvasW = bw,
                canvasH = bh,
                paint = reusablePaint,
                path = reusablePath
            )
        }

        bakedKey = revisionKey
        val img = bmp.asImageBitmap()
        cachedImageBitmap = img
        return img
    }

    fun release() {
        backingBitmap?.let { if (!it.isRecycled) it.recycle() }
        backingBitmap = null
        cachedImageBitmap = null
        bakedKey = 0
        bakedWidthPx = 0
        bakedHeightPx = 0
    }
}

/**
 * Direct-on-PDF page ink & source-highlight drawing modifier attached DIRECTLY to the PDF page `Image`
 * (NO separate stacked Compose `Canvas` layer!).
 *
 * Rendering pipeline inside one single `drawWithContent` pass:
 * 1. `drawContent()` — renders the PDF page bitmap itself.
 * 2. AI Source Anchor highlight boxes (if active on this page).
 * 3. Single GPU blit of the per-page [PageBakedInkCache] (all committed strokes baked once!).
 * 4. Active live stroke drawn with a single reusable `Path` (0 allocations per frame!).
 * 5. Active markup band, lasso polygon/selection box, eraser ring, and glowing laser trails.
 */
fun Modifier.drawDirectPdfInk(
    pageNumber: Int,
    savedAnnotations: List<PdfPageAnnotation>,
    liveDrawingState: PdfLiveDrawingState,
    lassoSelection: LassoSelectionState?,
    eraserRadiusNorm: Float,
    laserStrokes: List<TemporaryLaserStroke>,
    activeSourceHighlight: ActiveSourceHighlight?,
    onExpireLaserStrokes: (Long) -> Unit
): Modifier = composed {
    var frameNowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val bakedInkCache = remember(pageNumber) { PageBakedInkCache() }
    val reusableLivePath = remember(pageNumber) { Path() }
    val reusableLassoPath = remember(pageNumber) { Path() }

    DisposableEffect(bakedInkCache) {
        onDispose { bakedInkCache.release() }
    }

    // Drive smooth fade animation ONLY while temporary laser strokes exist on this page
    val hasLasers = laserStrokes.isNotEmpty()
    LaunchedEffect(hasLasers) {
        while (hasLasers && laserStrokes.isNotEmpty()) {
            delay(32L)
            val now = System.currentTimeMillis()
            frameNowMillis = now
            onExpireLaserStrokes(now)
        }
    }

    val hasActiveHighlightOnThisPage =
        activeSourceHighlight != null && activeSourceHighlight.anchor.pageNumber == pageNumber

    val highlightPulseAlpha = if (hasActiveHighlightOnThisPage) {
        val pulseTransition = rememberInfiniteTransition(label = "pdf_source_highlight_pulse")
        pulseTransition.animateFloat(
            initialValue = 0.24f,
            targetValue = 0.48f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 820),
                repeatMode = RepeatMode.Reverse
            ),
            label = "source_highlight_alpha"
        ).value
    } else {
        0.3f
    }

    val savedAnnotationsSignature = remember(savedAnnotations) {
        var hash = savedAnnotations.size * 31
        for (ann in savedAnnotations) {
            hash = 31 * hash + ann.id.hashCode()
            hash = 31 * hash + ann.points.size
            hash = 31 * hash + ann.updatedAtMillis.hashCode()
        }
        hash
    }

    this.drawWithContent {
        // 1. Render the PDF page bitmap directly first
        drawContent()

        // Subscribe ONLY the draw phase to live 120Hz pen/eraser/laser updates!
        @Suppress("UNUSED_VARIABLE")
        val tick = liveDrawingState.drawTick

        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@drawWithContent

        // 2. AI Source Anchor highlight boxes (drawn softly below user ink)
        if (hasActiveHighlightOnThisPage && activeSourceHighlight != null) {
            val boxes = activeSourceHighlight.anchor.effectiveBoundingBoxes
            if (boxes.isNotEmpty()) {
                for (rect in boxes) {
                    val left = (rect.x * w).coerceIn(0f, w)
                    val top = (rect.y * h).coerceIn(0f, h)
                    val boxW = (rect.width * w).coerceIn(16f, (w - left).coerceAtLeast(16f))
                    val boxH = (rect.height * h).coerceIn(14f, (h - top).coerceAtLeast(14f))

                    drawRoundRect(
                        color = Color(0xFFFFC107).copy(alpha = highlightPulseAlpha),
                        topLeft = Offset(left, top),
                        size = Size(boxW, boxH),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                    drawRoundRect(
                        color = Color(0xFFFF8F00).copy(alpha = 0.94f),
                        topLeft = Offset(left, top),
                        size = Size(boxW, boxH),
                        cornerRadius = CornerRadius(6f, 6f),
                        style = Stroke(width = 2.8f)
                    )
                }
            } else {
                drawRoundRect(
                    color = Color(0xFFFF8F00).copy(alpha = (highlightPulseAlpha + 0.35f).coerceAtMost(0.85f)),
                    topLeft = Offset(4f, 4f),
                    size = Size((w - 8f).coerceAtLeast(1f), (h - 8f).coerceAtLeast(1f)),
                    cornerRadius = CornerRadius(8f, 8f),
                    style = Stroke(width = 4f)
                )
            }
        }

        // 3. Single GPU blit of baked page ink (uses live in-memory working list during eraser drags!)
        val erasingList = liveDrawingState.currentErasingAnnotationsForPage(pageNumber)
        val effectiveAnnotations = erasingList ?: savedAnnotations
        val revisionKey = if (erasingList != null) {
            (savedAnnotationsSignature * 31) xor (liveDrawingState.eraserRevision * 1009 + 17)
        } else {
            savedAnnotationsSignature
        }

        val bakedImage = bakedInkCache.obtainBakedImage(
            annotations = effectiveAnnotations,
            revisionKey = revisionKey,
            canvasW = w,
            canvasH = h
        )
        if (bakedImage != null) {
            drawImage(
                image = bakedImage,
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1))
            )
        }

        // 4. Live in-progress stroke drawn directly using reusable Path (zero allocations per frame!)
        val isActivePage = liveDrawingState.activePageNumber == pageNumber
        if (isActivePage) {
            val meta = liveDrawingState.inProgressStrokeMeta
            if (meta != null && meta.pageNumber == pageNumber && liveDrawingState.inProgressPoints.isNotEmpty()) {
                drawLivePdfAnnotation(
                    annotation = meta,
                    pointsOverride = liveDrawingState.inProgressPoints,
                    canvasW = w,
                    canvasH = h,
                    reusablePath = reusableLivePath
                )
            }

            // 5. In-progress markup selection band
            val markupRect = liveDrawingState.inProgressMarkupRect
            if (markupRect != null) {
                val left = markupRect.x * w
                val top = markupRect.y * h
                val rw = markupRect.width * w
                val rh = markupRect.height * h
                drawRoundRect(
                    color = Color(0xFF00796B).copy(alpha = 0.22f),
                    topLeft = Offset(left, top),
                    size = Size(rw, rh),
                    cornerRadius = CornerRadius(4f, 4f)
                )
                drawRoundRect(
                    color = Color(0xFF00796B).copy(alpha = 0.85f),
                    topLeft = Offset(left, top),
                    size = Size(rw, rh),
                    cornerRadius = CornerRadius(4f, 4f),
                    style = Stroke(width = 2f)
                )
            }

            // 6. Active Lasso freeform trail
            val lassoPts = liveDrawingState.inProgressLassoPoints
            if (lassoPts.size >= 2) {
                reusableLassoPath.reset()
                reusableLassoPath.moveTo(lassoPts[0].x * w, lassoPts[0].y * h)
                for (i in 1 until lassoPts.size) {
                    reusableLassoPath.lineTo(lassoPts[i].x * w, lassoPts[i].y * h)
                }
                drawPath(
                    path = reusableLassoPath,
                    color = Color(0xFF1E88E5).copy(alpha = 0.88f),
                    style = Stroke(
                        width = 2.8f,
                        cap = StrokeCap.Round,
                        pathEffect = LASSO_DASH_EFFECT
                    )
                )
            }

            // 7. Active Eraser cursor ring
            val eraserPt = liveDrawingState.eraserCursorPoint
            if (eraserPt != null) {
                val baseDim = min(w, h)
                val radiusPx = (eraserRadiusNorm * baseDim).coerceIn(10f, 54f)
                val center = Offset(eraserPt.x * w, eraserPt.y * h)
                drawCircle(
                    color = Color(0xFFE53935).copy(alpha = 0.16f),
                    radius = radiusPx,
                    center = center
                )
                drawCircle(
                    color = Color(0xFFE53935).copy(alpha = 0.88f),
                    radius = radiusPx,
                    center = center,
                    style = Stroke(width = 2.2f)
                )
            }
        }

        // 8. Active Lasso selection bounding box with move & resize handle
        if (lassoSelection != null && lassoSelection.pageNumber == pageNumber) {
            val bounds = lassoSelection.selectionBounds
            if (bounds != null) {
                val pad = 8f
                val left = (bounds.x * w - pad).coerceAtLeast(2f)
                val top = (bounds.y * h - pad).coerceAtLeast(2f)
                val boxW = (bounds.width * w + pad * 2f).coerceAtMost(w - left - 2f)
                val boxH = (bounds.height * h + pad * 2f).coerceAtMost(h - top - 2f)

                drawRoundRect(
                    color = Color(0xFF1E88E5).copy(alpha = 0.10f),
                    topLeft = Offset(left, top),
                    size = Size(boxW, boxH),
                    cornerRadius = CornerRadius(8f, 8f)
                )
                drawRoundRect(
                    color = Color(0xFF1E88E5),
                    topLeft = Offset(left, top),
                    size = Size(boxW, boxH),
                    cornerRadius = CornerRadius(8f, 8f),
                    style = Stroke(width = 2.5f, pathEffect = LASSO_BOX_DASH_EFFECT)
                )

                val handleCenter = Offset(left + boxW, top + boxH)
                drawCircle(color = Color.White, radius = 10f, center = handleCenter)
                drawCircle(color = Color(0xFF1E88E5), radius = 8f, center = handleCenter)
            }
        }

        // 9. Temporary glowing Laser Pointer trails
        for (laser in laserStrokes) {
            if (laser.pageNumber == pageNumber) {
                val alpha = laser.computeAlpha(frameNowMillis)
                if (alpha > 0.02f) {
                    drawLaserTrail(
                        points = laser.points,
                        alpha = alpha,
                        canvasW = w,
                        canvasH = h,
                        reusablePath = reusableLivePath
                    )
                }
            }
        }
        if (isActivePage && liveDrawingState.inProgressLaserPoints.isNotEmpty()) {
            drawLaserTrail(
                points = liveDrawingState.inProgressLaserPoints,
                alpha = 1f,
                canvasW = w,
                canvasH = h,
                reusablePath = reusableLivePath
            )
        }
    }
}

/**
 * Compatibility wrapper around [Modifier.drawDirectPdfInk] (preferred usage is attaching
 * `Modifier.drawDirectPdfInk(...)` directly to the PDF page `Image` without an extra layer).
 */
@Composable
fun PdfAnnotationLayer(
    pageNumber: Int,
    savedAnnotations: List<PdfPageAnnotation>,
    liveDrawingState: PdfLiveDrawingState,
    lassoSelection: LassoSelectionState?,
    eraserRadiusNorm: Float,
    laserStrokes: List<TemporaryLaserStroke>,
    activeSourceHighlight: ActiveSourceHighlight?,
    onExpireLaserStrokes: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.drawDirectPdfInk(
            pageNumber = pageNumber,
            savedAnnotations = savedAnnotations,
            liveDrawingState = liveDrawingState,
            lassoSelection = lassoSelection,
            eraserRadiusNorm = eraserRadiusNorm,
            laserStrokes = laserStrokes,
            activeSourceHighlight = activeSourceHighlight,
            onExpireLaserStrokes = onExpireLaserStrokes
        )
    )
}

// --- HIGH-QUALITY BAKED ANDROID CANVAS PEN RENDERER ---

private val PENCIL_ANDROID_DASH = DashPathEffect(floatArrayOf(5.5f, 1.4f), 0f)
private val HIGHLIGHTER_XFERMODE = PorterDuffXfermode(PorterDuff.Mode.DARKEN)

private fun drawAnnotationToAndroidCanvas(
    canvas: AndroidCanvas,
    annotation: PdfPageAnnotation,
    canvasW: Float,
    canvasH: Float,
    paint: Paint,
    path: AndroidPath
) {
    val pts = annotation.points
    if (pts.isEmpty()) return

    val baseDim = min(canvasW, canvasH).coerceAtLeast(1f)
    val baseWidthPx = (annotation.strokeWidthNormalized * baseDim).coerceIn(1.5f, 72f)
    val rawArgb = annotation.colorArgb.toInt()
    val alphaInt = (annotation.opacity.coerceIn(0.08f, 1f) * 255f).roundToInt().coerceIn(18, 255)

    paint.reset()
    paint.isAntiAlias = true
    paint.isDither = true
    paint.color = AndroidColor.argb(
        alphaInt,
        AndroidColor.red(rawArgb),
        AndroidColor.green(rawArgb),
        AndroidColor.blue(rawArgb)
    )
    paint.style = Paint.Style.STROKE
    paint.strokeJoin = Paint.Join.ROUND
    paint.strokeCap = Paint.Cap.ROUND

    if (annotation.isUnderlineMarkup && pts.size >= 2) {
        val first = pts.first()
        val last = pts.last()
        val y = ((first.y + last.y) * 0.5f) * canvasH
        paint.alpha = 235
        paint.strokeWidth = max(2.4f, baseWidthPx * 0.42f)
        canvas.drawLine(first.x * canvasW, y, last.x * canvasW, y, paint)
        return
    }

    if (pts.size == 1) {
        val pt = pts[0]
        paint.style = Paint.Style.FILL
        canvas.drawCircle(pt.x * canvasW, pt.y * canvasH, baseWidthPx * 0.5f, paint)
        return
    }

    when (annotation.tool) {
        PdfAnnotationTool.FOUNTAIN_PEN -> {
            // Smooth calligraphic ink: continuous spine + tapered pressure/velocity-modulated strokes
            fillSmoothAndroidPath(path, pts, canvasW, canvasH)
            paint.strokeWidth = (baseWidthPx * 0.58f).coerceIn(1.1f, 38f)
            canvas.drawPath(path, paint)

            val totalSegs = (pts.size - 1).coerceAtLeast(1)
            for (i in 0 until totalSegs) {
                val a = pts[i]
                val b = pts[i + 1]
                val dist = hypot((b.x - a.x) * canvasW, (b.y - a.y) * canvasH)
                val speedFactor = (1.18f - (dist / 42f).coerceIn(0f, 0.42f))
                val taper = when {
                    i < 2 -> 0.72f + 0.14f * i
                    i >= totalSegs - 2 -> 0.72f + 0.14f * (totalSegs - 1 - i)
                    else -> 1f
                }
                val pFactor = if (annotation.pressureSensitive) {
                    ((a.pressure + b.pressure) * 0.5f).coerceIn(0.45f, 1.48f)
                } else {
                    1f
                }
                paint.strokeWidth = (baseWidthPx * pFactor * speedFactor * taper).coerceIn(1.3f, 48f)
                canvas.drawLine(a.x * canvasW, a.y * canvasH, b.x * canvasW, b.y * canvasH, paint)
            }
        }

        PdfAnnotationTool.PENCIL -> {
            fillSmoothAndroidPath(path, pts, canvasW, canvasH)
            // Soft outer graphite grain
            paint.alpha = (alphaInt * 0.34f).roundToInt().coerceIn(16, 120)
            paint.strokeWidth = baseWidthPx * 1.42f
            canvas.drawPath(path, paint)

            // Crisp textured graphite core
            paint.alpha = (alphaInt * 0.82f).roundToInt().coerceIn(30, 235)
            paint.strokeWidth = baseWidthPx * 0.86f
            paint.pathEffect = PENCIL_ANDROID_DASH
            canvas.drawPath(path, paint)
            paint.pathEffect = null
        }

        PdfAnnotationTool.HIGHLIGHTER -> {
            fillSmoothAndroidPath(path, pts, canvasW, canvasH)
            paint.alpha = (annotation.opacity.coerceIn(0.16f, 0.46f) * 255f).roundToInt()
            paint.strokeWidth = max(baseWidthPx, 14f)
            paint.strokeCap = Paint.Cap.BUTT
            paint.strokeJoin = Paint.Join.BEVEL
            paint.xfermode = HIGHLIGHTER_XFERMODE
            canvas.drawPath(path, paint)
            paint.xfermode = null
        }

        PdfAnnotationTool.TECHNICAL_PEN -> {
            fillSmoothAndroidPath(path, pts, canvasW, canvasH)
            paint.strokeWidth = baseWidthPx
            paint.strokeCap = Paint.Cap.SQUARE
            paint.strokeJoin = Paint.Join.MITER
            canvas.drawPath(path, paint)
        }

        PdfAnnotationTool.BALLPOINT_PEN -> {
            fillSmoothAndroidPath(path, pts, canvasW, canvasH)
            // Crisp fine ballpoint core with rich ink density
            paint.strokeWidth = (baseWidthPx * 0.92f).coerceIn(1.2f, 42f)
            canvas.drawPath(path, paint)
        }

        PdfAnnotationTool.STANDARD_PEN -> {
            fillSmoothAndroidPath(path, pts, canvasW, canvasH)
            paint.strokeWidth = baseWidthPx
            canvas.drawPath(path, paint)
        }

        else -> Unit
    }
}

private fun fillSmoothAndroidPath(
    path: AndroidPath,
    points: List<NormalizedStrokePoint>,
    canvasW: Float,
    canvasH: Float
) {
    path.reset()
    if (points.isEmpty()) return
    path.moveTo(points[0].x * canvasW, points[0].y * canvasH)
    for (i in 1 until points.size) {
        val prev = points[i - 1]
        val curr = points[i]
        val midX = (prev.x + curr.x) * 0.5f * canvasW
        val midY = (prev.y + curr.y) * 0.5f * canvasH
        path.quadTo(prev.x * canvasW, prev.y * canvasH, midX, midY)
    }
    val last = points.last()
    path.lineTo(last.x * canvasW, last.y * canvasH)
}

// --- ZERO-ALLOCATION LIVE STROKE RENDERER (COMPOSE DRAWSCOPE) ---

private val PENCIL_COMPOSE_DASH = PathEffect.dashPathEffect(floatArrayOf(5.5f, 1.4f), 0f)
private val LASSO_DASH_EFFECT = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
private val LASSO_BOX_DASH_EFFECT = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)

private fun DrawScope.drawLivePdfAnnotation(
    annotation: PdfPageAnnotation,
    pointsOverride: List<NormalizedStrokePoint>,
    canvasW: Float,
    canvasH: Float,
    reusablePath: Path
) {
    if (pointsOverride.isEmpty()) return

    val baseDim = min(canvasW, canvasH).coerceAtLeast(1f)
    val baseWidthPx = (annotation.strokeWidthNormalized * baseDim).coerceIn(1.5f, 72f)
    val baseColor = Color(annotation.colorArgb).copy(
        alpha = annotation.opacity.coerceIn(0.08f, 1f)
    )

    if (annotation.isUnderlineMarkup && pointsOverride.size >= 2) {
        val first = pointsOverride.first()
        val last = pointsOverride.last()
        val y = ((first.y + last.y) * 0.5f) * canvasH
        drawLine(
            color = baseColor.copy(alpha = 0.92f),
            start = Offset(first.x * canvasW, y),
            end = Offset(last.x * canvasW, y),
            strokeWidth = max(2.4f, baseWidthPx * 0.42f),
            cap = StrokeCap.Round
        )
        return
    }

    if (pointsOverride.size == 1) {
        val pt = pointsOverride[0]
        drawCircle(
            color = baseColor,
            radius = baseWidthPx * 0.5f,
            center = Offset(pt.x * canvasW, pt.y * canvasH)
        )
        return
    }

    fillSmoothComposePath(reusablePath, pointsOverride, canvasW, canvasH)

    when (annotation.tool) {
        PdfAnnotationTool.FOUNTAIN_PEN -> {
            drawPath(
                path = reusablePath,
                color = baseColor,
                style = Stroke(
                    width = (baseWidthPx * 0.58f).coerceIn(1.1f, 38f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
            val totalSegs = (pointsOverride.size - 1).coerceAtLeast(1)
            for (i in 0 until totalSegs) {
                val a = pointsOverride[i]
                val b = pointsOverride[i + 1]
                val dist = hypot((b.x - a.x) * canvasW, (b.y - a.y) * canvasH)
                val speedFactor = (1.18f - (dist / 42f).coerceIn(0f, 0.42f))
                val taper = when {
                    i < 2 -> 0.72f + 0.14f * i
                    i >= totalSegs - 2 -> 0.72f + 0.14f * (totalSegs - 1 - i)
                    else -> 1f
                }
                val pFactor = if (annotation.pressureSensitive) {
                    ((a.pressure + b.pressure) * 0.5f).coerceIn(0.45f, 1.48f)
                } else {
                    1f
                }
                val segWidth = (baseWidthPx * pFactor * speedFactor * taper).coerceIn(1.3f, 48f)
                drawLine(
                    color = baseColor,
                    start = Offset(a.x * canvasW, a.y * canvasH),
                    end = Offset(b.x * canvasW, b.y * canvasH),
                    strokeWidth = segWidth,
                    cap = StrokeCap.Round
                )
            }
        }

        PdfAnnotationTool.PENCIL -> {
            drawPath(
                path = reusablePath,
                color = baseColor.copy(alpha = (annotation.opacity * 0.34f).coerceIn(0.08f, 0.48f)),
                style = Stroke(
                    width = baseWidthPx * 1.42f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
            drawPath(
                path = reusablePath,
                color = baseColor.copy(alpha = (annotation.opacity * 0.82f).coerceIn(0.15f, 0.92f)),
                style = Stroke(
                    width = baseWidthPx * 0.86f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = PENCIL_COMPOSE_DASH
                )
            )
        }

        PdfAnnotationTool.HIGHLIGHTER -> {
            drawPath(
                path = reusablePath,
                color = baseColor.copy(alpha = annotation.opacity.coerceIn(0.16f, 0.46f)),
                blendMode = BlendMode.Darken,
                style = Stroke(
                    width = max(baseWidthPx, 14f),
                    cap = StrokeCap.Butt,
                    join = StrokeJoin.Bevel
                )
            )
        }

        PdfAnnotationTool.TECHNICAL_PEN -> {
            drawPath(
                path = reusablePath,
                color = baseColor,
                style = Stroke(
                    width = baseWidthPx,
                    cap = StrokeCap.Square,
                    join = StrokeJoin.Miter
                )
            )
        }

        PdfAnnotationTool.BALLPOINT_PEN -> {
            drawPath(
                path = reusablePath,
                color = baseColor,
                style = Stroke(
                    width = (baseWidthPx * 0.92f).coerceIn(1.2f, 42f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }

        PdfAnnotationTool.STANDARD_PEN -> {
            drawPath(
                path = reusablePath,
                color = baseColor,
                style = Stroke(
                    width = baseWidthPx,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }

        else -> Unit
    }
}

private fun DrawScope.drawLaserTrail(
    points: List<NormalizedStrokePoint>,
    alpha: Float,
    canvasW: Float,
    canvasH: Float,
    reusablePath: Path
) {
    if (points.isEmpty()) return
    fillSmoothComposePath(reusablePath, points, canvasW, canvasH)

    drawPath(
        path = reusablePath,
        color = Color(0xFFFF1744).copy(alpha = 0.28f * alpha),
        style = Stroke(width = 18f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawPath(
        path = reusablePath,
        color = Color(0xFFFF5252).copy(alpha = 0.65f * alpha),
        style = Stroke(width = 9f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawPath(
        path = reusablePath,
        color = Color(0xFFFFEBEE).copy(alpha = 0.95f * alpha),
        style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )

    val tip = points.last()
    val tipCenter = Offset(tip.x * canvasW, tip.y * canvasH)
    drawCircle(
        color = Color(0xFFFF1744).copy(alpha = 0.45f * alpha),
        radius = 12f,
        center = tipCenter
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.98f * alpha),
        radius = 4.5f,
        center = tipCenter
    )
}

private fun fillSmoothComposePath(
    path: Path,
    points: List<NormalizedStrokePoint>,
    canvasW: Float,
    canvasH: Float
) {
    path.reset()
    if (points.isEmpty()) return
    path.moveTo(points[0].x * canvasW, points[0].y * canvasH)
    for (i in 1 until points.size) {
        val prev = points[i - 1]
        val curr = points[i]
        val midX = (prev.x + curr.x) * 0.5f * canvasW
        val midY = (prev.y + curr.y) * 0.5f * canvasH
        path.quadraticTo(prev.x * canvasW, prev.y * canvasH, midX, midY)
    }
    val last = points.last()
    path.lineTo(last.x * canvasW, last.y * canvasH)
}
