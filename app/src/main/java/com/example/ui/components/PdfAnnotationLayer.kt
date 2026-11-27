package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.domain.pdf.ActiveSourceHighlight
import com.example.domain.pdf.LassoSelectionState
import com.example.domain.pdf.NormalizedStrokePoint
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfPageAnnotation
import com.example.domain.pdf.TemporaryLaserStroke
import com.example.domain.rag.NormalizedPdfRect
import kotlinx.coroutines.delay
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Draw-phase-only live state holder for active pen writing, erasing, lasso selection,
 * laser pointer trails, and markup bands.
 *
 * Because `drawTick` is read ONLY inside the `Canvas { ... }` draw lambda (not during composition),
 * 120Hz–240Hz stylus and finger ink updates trigger ZERO Compose recompositions on `PdfViewerPane`
 * or `LazyColumn` — eliminating stroke stuttering, dropped samples, and choppy restarts.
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

    // Monotonic draw invalidation counter read inside Canvas draw scope ONLY
    var drawTick by mutableIntStateOf(0)
        private set

    fun invalidateDraw() {
        drawTick++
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
        invalidateDraw()
    }
}

@Composable
fun rememberPdfLiveDrawingState(): PdfLiveDrawingState = remember { PdfLiveDrawingState() }

/**
 * High-precision Compose Canvas overlay synchronized with a PDF page's exact zoomed bounds.
 *
 * Renders:
 * 1. Active AI Source Anchor highlight boxes when the user taps a `[●]` source dot.
 * 2. Saved and in-progress vector annotations for all 6 drawing tools (`FOUNTAIN_PEN`,
 *    `STANDARD_PEN`, `BALLPOINT_PEN`, `TECHNICAL_PEN`, `PENCIL`, `HIGHLIGHTER`, plus underline markup).
 * 3. Active freeform Lasso polygon trail and selection bounding box with move & resize handles.
 * 4. Active Eraser cursor ring during erasing.
 * 5. Temporary glowing Laser Pointer trails that fade automatically over 1.4 seconds.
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
    var frameNowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Drive smooth fade animation while any temporary laser strokes are present
    LaunchedEffect(laserStrokes.isNotEmpty()) {
        while (laserStrokes.isNotEmpty()) {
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

    Canvas(modifier = modifier.fillMaxSize()) {
        // Subscribe ONLY the Canvas draw phase to live 120Hz pen/laser/eraser updates!
        @Suppress("UNUSED_VARIABLE")
        val tick = liveDrawingState.drawTick

        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        // 1. Draw AI Source Anchor highlight regions (below ink so ink remains crisp)
        if (hasActiveHighlightOnThisPage && activeSourceHighlight != null) {
            val boxes = activeSourceHighlight.anchor.effectiveBoundingBoxes
            if (boxes.isNotEmpty()) {
                for (rect in boxes) {
                    val left = (rect.x * w).coerceIn(0f, w)
                    val top = (rect.y * h).coerceIn(0f, h)
                    val boxW = (rect.width * w).coerceIn(16f, (w - left).coerceAtLeast(16f))
                    val boxH = (rect.height * h).coerceIn(14f, (h - top).coerceAtLeast(14f))

                    // Soft glowing gold/amber fill
                    drawRoundRect(
                        color = Color(0xFFFFC107).copy(alpha = highlightPulseAlpha),
                        topLeft = Offset(left, top),
                        size = Size(boxW, boxH),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                    // Crisp outer border
                    drawRoundRect(
                        color = Color(0xFFFF8F00).copy(alpha = 0.94f),
                        topLeft = Offset(left, top),
                        size = Size(boxW, boxH),
                        cornerRadius = CornerRadius(6f, 6f),
                        style = Stroke(width = 2.8f)
                    )
                }
            } else {
                // Honest page-level focus border when exact coordinates are unavailable (no fabricated box)
                drawRoundRect(
                    color = Color(0xFFFF8F00).copy(alpha = (highlightPulseAlpha + 0.35f).coerceAtMost(0.85f)),
                    topLeft = Offset(4f, 4f),
                    size = Size((w - 8f).coerceAtLeast(1f), (h - 8f).coerceAtLeast(1f)),
                    cornerRadius = CornerRadius(8f, 8f),
                    style = Stroke(width = 4f)
                )
            }
        }

        // 2. Draw all saved annotations for this page
        for (annotation in savedAnnotations) {
            if (annotation.pageNumber == pageNumber) {
                drawPdfAnnotation(
                    annotation = annotation,
                    pointsOverride = annotation.points,
                    canvasW = w,
                    canvasH = h
                )
            }
        }

        // 3. Draw live in-progress stroke directly from mutable buffer (zero allocation)
        val isActivePage = liveDrawingState.activePageNumber == pageNumber
        if (isActivePage) {
            val meta = liveDrawingState.inProgressStrokeMeta
            if (meta != null && meta.pageNumber == pageNumber && liveDrawingState.inProgressPoints.isNotEmpty()) {
                drawPdfAnnotation(
                    annotation = meta,
                    pointsOverride = liveDrawingState.inProgressPoints,
                    canvasW = w,
                    canvasH = h
                )
            }

            // 4. Draw in-progress markup selection band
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

            // 5. Draw active Lasso freeform trail
            val lassoPts = liveDrawingState.inProgressLassoPoints
            if (lassoPts.size >= 2) {
                val lassoPath = Path().apply {
                    moveTo(lassoPts[0].x * w, lassoPts[0].y * h)
                    for (i in 1 until lassoPts.size) {
                        lineTo(lassoPts[i].x * w, lassoPts[i].y * h)
                    }
                }
                drawPath(
                    path = lassoPath,
                    color = Color(0xFF1E88E5).copy(alpha = 0.88f),
                    style = Stroke(
                        width = 2.8f,
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                    )
                )
            }

            // 6. Draw active Eraser cursor ring
            val eraserPt = liveDrawingState.eraserCursorPoint
            if (eraserPt != null) {
                val baseDim = min(w, h)
                val radiusPx = (eraserRadiusNorm * baseDim).coerceIn(10f, 52f)
                val center = Offset(eraserPt.x * w, eraserPt.y * h)
                drawCircle(
                    color = Color(0xFFE53935).copy(alpha = 0.16f),
                    radius = radiusPx,
                    center = center
                )
                drawCircle(
                    color = Color(0xFFE53935).copy(alpha = 0.85f),
                    radius = radiusPx,
                    center = center,
                    style = Stroke(width = 2f)
                )
            }
        }

        // 5b. Draw active Lasso selection bounding box with move & resize handle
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
                    style = Stroke(
                        width = 2.5f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                    )
                )

                val handleCenter = Offset(left + boxW, top + boxH)
                drawCircle(color = Color.White, radius = 10f, center = handleCenter)
                drawCircle(color = Color(0xFF1E88E5), radius = 8f, center = handleCenter)
            }
        }

        // 7. Draw temporary glowing Laser Pointer trails
        for (laser in laserStrokes) {
            if (laser.pageNumber == pageNumber) {
                val alpha = laser.computeAlpha(frameNowMillis)
                if (alpha > 0.02f) {
                    drawLaserTrail(points = laser.points, alpha = alpha, canvasW = w, canvasH = h)
                }
            }
        }
        if (isActivePage && liveDrawingState.inProgressLaserPoints.isNotEmpty()) {
            drawLaserTrail(
                points = liveDrawingState.inProgressLaserPoints,
                alpha = 1f,
                canvasW = w,
                canvasH = h
            )
        }
    }
}

private fun DrawScope.drawPdfAnnotation(
    annotation: PdfPageAnnotation,
    pointsOverride: List<NormalizedStrokePoint>,
    canvasW: Float,
    canvasH: Float
) {
    if (pointsOverride.isEmpty()) return

    val baseDim = min(canvasW, canvasH).coerceAtLeast(1f)
    val baseWidthPx = (annotation.strokeWidthNormalized * baseDim).coerceIn(1.5f, 72f)
    val baseColor = Color(annotation.colorArgb).copy(
        alpha = annotation.opacity.coerceIn(0.08f, 1f)
    )

    // Underline markup rendering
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

    when (annotation.tool) {
        PdfAnnotationTool.FOUNTAIN_PEN -> {
            // Smooth calligraphic stroke: draw continuous base path + smooth variable-pressure taper
            val smoothBase = buildSmoothPath(pointsOverride, canvasW, canvasH)
            drawPath(
                path = smoothBase,
                color = baseColor,
                style = Stroke(
                    width = (baseWidthPx * 0.72f).coerceIn(1.2f, 44f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
            if (annotation.pressureSensitive) {
                for (i in 0 until pointsOverride.size - 1) {
                    val a = pointsOverride[i]
                    val b = pointsOverride[i + 1]
                    val pFactor = ((a.pressure + b.pressure) * 0.5f).coerceIn(0.45f, 1.45f)
                    val segWidth = (baseWidthPx * pFactor).coerceIn(1.4f, 48f)
                    drawLine(
                        color = baseColor,
                        start = Offset(a.x * canvasW, a.y * canvasH),
                        end = Offset(b.x * canvasW, b.y * canvasH),
                        strokeWidth = segWidth,
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        PdfAnnotationTool.PENCIL -> {
            val path = buildSmoothPath(pointsOverride, canvasW, canvasH)
            drawPath(
                path = path,
                color = baseColor.copy(alpha = (annotation.opacity * 0.35f).coerceIn(0.08f, 0.5f)),
                style = Stroke(
                    width = baseWidthPx * 1.45f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
            drawPath(
                path = path,
                color = baseColor.copy(alpha = (annotation.opacity * 0.78f).coerceIn(0.15f, 0.92f)),
                style = Stroke(
                    width = baseWidthPx * 0.85f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 1.5f), 0f)
                )
            )
        }

        PdfAnnotationTool.HIGHLIGHTER -> {
            val path = buildSmoothPath(pointsOverride, canvasW, canvasH)
            drawPath(
                path = path,
                color = baseColor.copy(alpha = annotation.opacity.coerceIn(0.15f, 0.48f)),
                blendMode = BlendMode.Darken,
                style = Stroke(
                    width = max(baseWidthPx, 14f),
                    cap = StrokeCap.Butt,
                    join = StrokeJoin.Bevel
                )
            )
        }

        PdfAnnotationTool.TECHNICAL_PEN -> {
            val path = buildSmoothPath(pointsOverride, canvasW, canvasH)
            drawPath(
                path = path,
                color = baseColor,
                style = Stroke(
                    width = baseWidthPx,
                    cap = StrokeCap.Square,
                    join = StrokeJoin.Miter
                )
            )
        }

        PdfAnnotationTool.BALLPOINT_PEN,
        PdfAnnotationTool.STANDARD_PEN -> {
            val path = buildSmoothPath(pointsOverride, canvasW, canvasH)
            drawPath(
                path = path,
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
    canvasH: Float
) {
    if (points.isEmpty()) return
    val path = buildSmoothPath(points, canvasW, canvasH)

    drawPath(
        path = path,
        color = Color(0xFFFF1744).copy(alpha = 0.28f * alpha),
        style = Stroke(width = 18f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawPath(
        path = path,
        color = Color(0xFFFF5252).copy(alpha = 0.65f * alpha),
        style = Stroke(width = 9f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawPath(
        path = path,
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

private fun buildSmoothPath(
    points: List<NormalizedStrokePoint>,
    canvasW: Float,
    canvasH: Float
): Path {
    val path = Path()
    if (points.isEmpty()) return path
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
    return path
}
