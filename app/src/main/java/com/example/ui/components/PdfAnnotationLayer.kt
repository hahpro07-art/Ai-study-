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
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.example.domain.pdf.ActiveSourceHighlight
import com.example.domain.pdf.EraserBehaviorMode
import com.example.domain.pdf.FreehandInkEngine
import com.example.domain.pdf.HandwritingBeautificationSettings
import com.example.domain.pdf.HandwritingBeautifier
import com.example.domain.pdf.InkSmoothingLevel
import com.example.domain.pdf.PdfInkLayer
import com.example.domain.pdf.isReaderMetadata
import com.example.domain.pdf.LassoSelectionState
import com.example.domain.pdf.NormalizedStrokePoint
import com.example.domain.pdf.drawStickyNoteOnAndroidCanvas
import com.example.domain.pdf.drawTextNoteOnAndroidCanvas
import com.example.domain.pdf.PdfAnnotationGeometry
import com.example.domain.pdf.PageViewportRect
import com.example.domain.pdf.PdfInkWorkspace
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfPageAnnotation
import com.example.domain.pdf.ShapeRecognitionEngine
import com.example.domain.pdf.ShapeToolKind
import com.example.domain.pdf.StrokeStabilizer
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

private data class OptimisticAnnotationEntry(
    val annotation: PdfPageAnnotation,
    val committedAtMs: Long
)

private data class OptimisticDeleteEntry(
    val id: String,
    val deletedAtMs: Long
)

/**
 * Draw-phase-only live state holder for direct-on-PDF 120Hz pen writing, zero-lag in-memory erasing,
 * **zero-flicker optimistic commit buffer**, shape previews, hover cursor, lasso, and laser trails.
 *
 * Root-Cause Fix for Disappearing/Blinking Ink:
 * - Previously, `finishStroke()` cleared `inProgressPoints` immediately before Room's async write
 *   emitted back into `savedAnnotations`, causing a 20–80ms blink/disappearance on EVERY stroke!
 * - Now, `commitStrokeOptimistically()` keeps the completed stroke inside `pendingCommittedByPage`
 *   until Room confirms its ID in `reconcileSavedAnnotations(pageNumber, saved)`.
 * - Similarly, `commitEraserSession()` keeps erased IDs inside `pendingDeletedIdsByPage` and
 *   partial remainders inside `pendingCommittedByPage` until Room catches up — zero flash-back!
 */
@Stable
class PdfLiveDrawingState {
    var activePageNumber: Int = -1
    var inProgressStrokeMeta: PdfPageAnnotation? = null
    val inProgressPoints: MutableList<NormalizedStrokePoint> = ArrayList(256)
    val inProgressLassoPoints: MutableList<NormalizedStrokePoint> = ArrayList(128)
    val inProgressLaserPoints: MutableList<NormalizedStrokePoint> = ArrayList(128)
    var laserStyle = com.example.domain.pdf.PenToolSettings(PdfAnnotationTool.LASER_POINTER)
    var straightHighlight = false
    var areaErase = false
    var inkStyle = com.example.domain.pdf.PenToolSettings(PdfAnnotationTool.FOUNTAIN_PEN)
    var eraseHighlightsOnly = false
    var rectangularLasso = false
    var lassoMask = 15
    var lockedLayers = emptySet<String>()
    fun canEdit(ann: PdfPageAnnotation) = ann.customLayerId !in lockedLayers
    var predictInk = true
    var eraserCursorPoint: NormalizedStrokePoint? = null
    var inProgressMarkupRect: NormalizedPdfRect? = null

    // Shape tool live preview state
    var activeShapeKind: ShapeToolKind = ShapeToolKind.AUTO
    var shapeStartPoint: NormalizedStrokePoint? = null
    var shapeCurrentPoint: NormalizedStrokePoint? = null

    // Draw-and-hold recognition is a preview until the original stroke is committed.
    var holdGestureRevision by mutableIntStateOf(0)
        private set
    var holdSnapActive = false
        private set
    var heldShapePreview: List<NormalizedStrokePoint>? = null
        private set
    private var lastMotionAtMs = 0L
    private var lastMotionAnchor: NormalizedStrokePoint? = null
    private var holdAttempted = false
    private var latestRawInkPoint: NormalizedStrokePoint? = null
    private val rawShapeSamples = ArrayList<NormalizedStrokePoint>()
    var livePageAspectRatio: Float = .707f
    private val HOLD_TIME_MS = 480L

    // All hold timestamps share a monotonic JVM clock, including ordinary pen taps.
    // Avoid Android framework clock stubs in plain JVM unit tests.
    private fun inkUptimeMillis(): Long = System.nanoTime() / 1_000_000L

    fun tryHoldShape(nowMs: Long = inkUptimeMillis()): Boolean {
        if (!holdSnapActive || holdAttempted || heldShapePreview != null ||
            nowMs - lastMotionAtMs < HOLD_TIME_MS || rawShapeSamples.size < 4) return false
        holdAttempted = true
        val box = rawShapeSamples
        val span = hypot((box.maxOf { it.x } - box.minOf { it.x }) * livePageAspectRatio, box.maxOf { it.y } - box.minOf { it.y })
        if (span < .035f) return false  // never correct an accidental tap or a tiny letter
        val raw = rawShapeSamples.toList().ifEmpty { box.toList() }
        val snapped = ShapeRecognitionEngine.trySnapFreehandToShape(raw, livePageAspectRatio) ?: return false
        heldShapePreview = snapped
        invalidatePage(activePageNumber)
        return true
    }

    private fun resetHoldShape() {
        holdSnapActive = false
        heldShapePreview = null
        lastMotionAnchor = null
        latestRawInkPoint = null
        rawShapeSamples.clear()
        holdAttempted = false
        holdGestureRevision++
    }


    // Stylus hover cursor (Huawei M-Pencil / S-Pen)
    var hoverPageNumber: Int = -1
    var hoverPoint: NormalizedStrokePoint? = null
    var hoverIsEraser: Boolean = false

    // Optimistic zero-flicker pending buffer (bridging the async Room DB roundtrip)
    private val pendingCommittedByPage: MutableMap<Int, MutableList<OptimisticAnnotationEntry>> = HashMap()
    private val pendingDeletedByPage: MutableMap<Int, MutableMap<String, Long>> = HashMap()
    var optimisticRevision: Int = 0
        private set

    // One gesture can erase on several visible sheets, while preserving each PDF page's
    // original coordinates. Room/Undo receives the combined diff only when the pen lifts.
    private class EraserPageSession(val original: Map<String, PdfPageAnnotation>) {
        val touched = HashSet<String>()
        val working = original.values.toMutableList()
        var lastPoint: NormalizedStrokePoint? = null
        var hasChanges = false
    }
    var erasingPageNumber: Int = -1
        private set
    private val eraserPages = LinkedHashMap<Int, EraserPageSession>()
    private val documentEraserCursors = HashMap<Int, NormalizedStrokePoint>()
    var isDocumentErasing = false
        private set
    var eraserRevision: Int = 0
        private set

    // In-memory batched Lasso move/resize session (zero DB/Undo storm during drag!)
    var lassoDragPageNumber: Int = -1
        private set
    private var lassoDragOriginals: List<PdfPageAnnotation> = emptyList()
    private val lassoDragPreviewById: MutableMap<String, PdfPageAnnotation> = LinkedHashMap()
    private var lassoDragHasChanges: Boolean = false
    var lassoDragRevision: Int = 0
        private set

    // Monotonic global draw invalidation counter (used ONLY for document-wide resets)
    var drawTick by mutableIntStateOf(0)
        private set

    // Per-page draw invalidation counters so 120-240Hz M-Pencil hover/ink on page N
    // NEVER invalidates or redraws neighboring visible pages!
    private val pageDrawTicks = HashMap<Int, MutableIntState>()

    private fun pageCounter(pageNumber: Int) = pageDrawTicks.getOrPut(pageNumber) { mutableIntStateOf(0) }

    fun pageDrawTick(pageNumber: Int): Int = pageCounter(pageNumber).intValue + drawTick

    fun invalidateDraw() {
        drawTick++
    }

    fun invalidatePage(pageNumber: Int) {
        if (pageNumber < 0) {
            drawTick++
        } else {
            pageCounter(pageNumber).intValue++
        }
    }

    fun updateStylusHover(pageNumber: Int, point: NormalizedStrokePoint?, isEraser: Boolean = false) {
        if (point == null) {
            if (hoverPageNumber == pageNumber && hoverPoint != null) {
                hoverPoint = null
                invalidatePage(pageNumber)
            }
        } else {
            val prevPage = hoverPageNumber
            val prevPt = hoverPoint
            if (prevPage == pageNumber &&
                prevPt != null &&
                hoverIsEraser == isEraser &&
                hypot(point.x - prevPt.x, point.y - prevPt.y) < HOVER_MICRO_DELTA_NORM
            ) {
                return
            }
            hoverPageNumber = pageNumber
            hoverPoint = point
            hoverIsEraser = isEraser
            if (prevPage >= 0 && prevPage != pageNumber) {
                invalidatePage(prevPage)
            }
            invalidatePage(pageNumber)
        }
    }

    fun isErasingPage(pageNumber: Int): Boolean = eraserPages.containsKey(pageNumber)

    fun isDraggingLassoOnPage(pageNumber: Int): Boolean =
        lassoDragPageNumber == pageNumber && lassoDragPreviewById.isNotEmpty()

    fun currentLassoDragPreviewList(): List<PdfPageAnnotation> =
        lassoDragPreviewById.values.toList()

    fun beginLassoDragSession(
        pageNumber: Int,
        selectedOriginals: List<PdfPageAnnotation>
    ) {
        if (selectedOriginals.isEmpty()) return
        activePageNumber = pageNumber
        lassoDragPageNumber = pageNumber
        lassoDragOriginals = selectedOriginals
        lassoDragPreviewById.clear()
        for (ann in selectedOriginals) {
            lassoDragPreviewById[ann.id] = ann
        }
        lassoDragHasChanges = false
        lassoDragRevision++
        invalidatePage(pageNumber)
    }

    fun updateLassoDragPreview(transformed: List<PdfPageAnnotation>) {
        if (lassoDragPageNumber < 0 || transformed.isEmpty()) return
        for (ann in transformed) {
            lassoDragPreviewById[ann.id] = ann
        }
        lassoDragHasChanges = true
        lassoDragRevision++
        invalidatePage(lassoDragPageNumber)
    }

    fun commitLassoDragSession(
        nowMs: Long = System.currentTimeMillis()
    ): Pair<List<PdfPageAnnotation>, List<PdfPageAnnotation>>? {
        val page = lassoDragPageNumber
        if (page < 0) return null
        val result = if (lassoDragHasChanges && lassoDragOriginals.isNotEmpty() && lassoDragPreviewById.isNotEmpty()) {
            val finals = lassoDragOriginals.map { orig ->
                lassoDragPreviewById[orig.id] ?: orig
            }
            val addList = pendingCommittedByPage.getOrPut(page) { ArrayList(finals.size) }
            for (updated in finals) {
                addList.removeAll { it.annotation.id == updated.id }
                addList.add(OptimisticAnnotationEntry(updated, nowMs))
            }
            optimisticRevision++
            lassoDragOriginals to finals
        } else {
            null
        }
        lassoDragPageNumber = -1
        lassoDragOriginals = emptyList()
        lassoDragPreviewById.clear()
        lassoDragHasChanges = false
        lassoDragRevision++
        invalidatePage(page)
        return result
    }

    fun currentErasingAnnotationsForPage(pageNumber: Int): List<PdfPageAnnotation>? {
        return eraserPages[pageNumber]?.working
    }

    /**
     * Reconciles optimistic pending commits/deletes once Room emits the updated [savedAnnotations].
     * Also expires any stale entries older than 5 seconds as a safety net.
     */
    fun reconcileSavedAnnotations(pageNumber: Int, savedAnnotations: List<PdfPageAnnotation>, nowMs: Long = System.currentTimeMillis()) {
        val savedById = if (savedAnnotations.isEmpty()) {
            emptyMap()
        } else {
            savedAnnotations.associateBy { it.id }
        }
        var changed = false

        val pendingAdds = pendingCommittedByPage[pageNumber]
        if (pendingAdds != null && pendingAdds.isNotEmpty()) {
            val iter = pendingAdds.iterator()
            while (iter.hasNext()) {
                val entry = iter.next()
                val saved = savedById[entry.annotation.id]
                val confirmedInDb = saved != null && saved.updatedAtMillis >= entry.annotation.updatedAtMillis
                if (confirmedInDb || (nowMs - entry.committedAtMs) > 5_000L) {
                    iter.remove()
                    changed = true
                }
            }
            if (pendingAdds.isEmpty()) pendingCommittedByPage.remove(pageNumber)
        }

        val pendingDeletes = pendingDeletedByPage[pageNumber]
        if (pendingDeletes != null && pendingDeletes.isNotEmpty()) {
            val iter = pendingDeletes.entries.iterator()
            while (iter.hasNext()) {
                val (id, deletedAt) = iter.next()
                if (!savedById.containsKey(id) || (nowMs - deletedAt) > 5_000L) {
                    iter.remove()
                    changed = true
                }
            }
            if (pendingDeletes.isEmpty()) pendingDeletedByPage.remove(pageNumber)
        }

        if (changed) {
            optimisticRevision++
            invalidatePage(pageNumber)
        }
    }

    /**
     * Resolves the exact list of annotations that MUST be drawn on [pageNumber] right now:
     * merges Room's [savedAnnotations] with any optimistic in-flight commits/deletes, live lasso drag,
     * or live eraser copy. Guarantees 0ms blink/flicker after pen lift, move, or erase!
     */
    private var visibleInkLayers: Set<PdfInkLayer> = PdfInkLayer.entries.toSet()
    private var hiddenCustomLayers: Set<String> = emptySet()
    var activeCustomLayerId: String = ""
    private var layerRevision = 0
    internal fun layerCacheRevision(): Int = layerRevision
    internal fun setVisibleInkLayers(layers: Set<PdfInkLayer>, hiddenCustom: Set<String> = emptySet()) {
        if (visibleInkLayers == layers && hiddenCustomLayers == hiddenCustom) return
        cancelAllActive()
        visibleInkLayers = layers
        hiddenCustomLayers = hiddenCustom
        layerRevision++
        invalidateDraw()
    }

    private fun filteredInk(annotations: List<PdfPageAnnotation>): List<PdfPageAnnotation> {
        if (visibleInkLayers.size == PdfInkLayer.entries.size && hiddenCustomLayers.isEmpty() && annotations.none { it.isReaderMetadata }) return annotations
        return annotations.filter { !it.isReaderMetadata && (if (it.customLayerId.isNotBlank())
            it.customLayerId !in hiddenCustomLayers else PdfInkLayer.of(it) in visibleInkLayers) }
    }

    fun resolveEffectivePageAnnotations(
        pageNumber: Int,
        savedAnnotations: List<PdfPageAnnotation>
    ): List<PdfPageAnnotation> {
        eraserPages[pageNumber]?.let { return filteredInk(it.working) }
        val hasLassoDrag = lassoDragPageNumber == pageNumber && lassoDragPreviewById.isNotEmpty()
        val pendingAdds = pendingCommittedByPage[pageNumber]
        val pendingDeletes = pendingDeletedByPage[pageNumber]
        if (!hasLassoDrag && (pendingAdds == null || pendingAdds.isEmpty()) && (pendingDeletes == null || pendingDeletes.isEmpty())) {
            return filteredInk(savedAnnotations)
        }

        val pendingOverrideById = if (pendingAdds != null && pendingAdds.isNotEmpty()) {
            HashMap<String, PdfPageAnnotation>(pendingAdds.size).also { map ->
                for (entry in pendingAdds) {
                    map[entry.annotation.id] = entry.annotation
                }
            }
        } else {
            null
        }

        val result = ArrayList<PdfPageAnnotation>(savedAnnotations.size + (pendingAdds?.size ?: 0))
        val addedIds = HashSet<String>(savedAnnotations.size + (pendingAdds?.size ?: 0))
        for (ann in savedAnnotations) {
            if (pendingDeletes != null && pendingDeletes.containsKey(ann.id)) continue
            val overridden = when {
                hasLassoDrag && lassoDragPreviewById.containsKey(ann.id) -> lassoDragPreviewById[ann.id] ?: ann
                pendingOverrideById != null && pendingOverrideById.containsKey(ann.id) -> pendingOverrideById[ann.id] ?: ann
                else -> ann
            }
            result.add(overridden)
            addedIds.add(overridden.id)
        }
        if (pendingAdds != null) {
            for (entry in pendingAdds) {
                val id = entry.annotation.id
                if (id !in addedIds) {
                    val item = if (hasLassoDrag) lassoDragPreviewById[id] ?: entry.annotation else entry.annotation
                    result.add(item)
                    addedIds.add(id)
                }
            }
        }
        return filteredInk(result)
    }

    fun hasOptimisticChangesForPage(pageNumber: Int): Boolean {
        val hasAdds = pendingCommittedByPage[pageNumber]?.isNotEmpty() == true
        val hasDeletes = pendingDeletedByPage[pageNumber]?.isNotEmpty() == true
        val hasLasso = lassoDragPageNumber == pageNumber && lassoDragPreviewById.isNotEmpty()
        return hasAdds || hasDeletes || hasLasso
    }

    fun commitStrokeOptimistically(
        completed: PdfPageAnnotation,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val list = pendingCommittedByPage.getOrPut(completed.pageNumber) { ArrayList(4) }
        list.removeAll { it.annotation.id == completed.id }
        list.add(OptimisticAnnotationEntry(completed, nowMs))
        pendingDeletedByPage[completed.pageNumber]?.remove(completed.id)
        optimisticRevision++
        invalidatePage(completed.pageNumber)
    }

    fun recordOptimisticDeletes(
        pageNumber: Int,
        deletedIds: Collection<String>,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (deletedIds.isEmpty()) return
        val map = pendingDeletedByPage.getOrPut(pageNumber) { HashMap() }
        for (id in deletedIds) {
            map[id] = nowMs
        }
        pendingCommittedByPage[pageNumber]?.removeAll { it.annotation.id in deletedIds }
        optimisticRevision++
        invalidatePage(pageNumber)
    }

    fun clearOptimisticBufferForDocument() {
        pendingCommittedByPage.clear()
        pendingDeletedByPage.clear()
        optimisticRevision++
        invalidateDraw()
    }

    private fun createEraserPage(page: Int, saved: List<PdfPageAnnotation>): EraserPageSession =
        eraserPages.getOrPut(page) {
            EraserPageSession(resolveEffectivePageAnnotations(page, saved).associateBy { it.id })
        }

    fun beginEraserSession(pageNumber: Int, savedPageAnnotations: List<PdfPageAnnotation>) {
        resetEraserSessions()
        activePageNumber = pageNumber
        erasingPageNumber = pageNumber
        createEraserPage(pageNumber, savedPageAnnotations)
        invalidatePage(pageNumber)
    }

    fun applyLiveEraseAt(point: NormalizedStrokePoint, eraserRadiusNorm: Float,
        eraserMode: EraserBehaviorMode): Boolean {
        val page = erasingPageNumber
        val session = eraserPages[page] ?: return false
        eraserCursorPoint = point
        return applyEraserPageSample(page, session, point, eraserRadiusNorm, eraserMode)
    }

    fun beginDocumentEraserSession(highlightsOnly: Boolean) {
        resetEraserSessions()
        areaErase = false
        eraseHighlightsOnly = highlightsOnly
        isDocumentErasing = true
    }

    /**
     * Project the SAME physical pointer center into each visible page's own coordinates.
     * Do not clamp Y to [0,1]: a circle straddling the seam must hit the next page
     * even before its center enters that page. No PDF content or saved anchors move.
     */
    fun applyDocumentEraseAt(centerPage: Int, point: NormalizedStrokePoint, visiblePages: List<PageViewportRect>,
        annotationsForPage: (Int) -> List<PdfPageAnnotation>, radius: Float, mode: EraserBehaviorMode) {
        if (!isDocumentErasing) return
        val center = visiblePages.firstOrNull { it.pageNumber == centerPage } ?: return
        val vx = center.leftPx + point.x * center.widthPx
        val vy = center.topPx + point.y * center.heightPx
        activePageNumber = centerPage
        erasingPageNumber = centerPage
        eraserCursorPoint = point
        val previousCursors = documentEraserCursors.keys.toSet()
        documentEraserCursors.clear()
        for (rect in visiblePages) {
            if (!rect.writableMargins || rect.widthPx <= 0f || rect.heightPx <= 0f) continue
            val mapped = point.copy(x = (vx - rect.leftPx) / rect.widthPx,
                y = (vy - rect.topPx) / rect.heightPx)
            // Allow a little extra for the existing stroke-width-aware hit-test.
            val reach = radius + .04f
            if (mapped.y < -reach || mapped.y > 1f + reach ||
                mapped.x < -PdfInkWorkspace.SIDE - reach || mapped.x > 1f + PdfInkWorkspace.SIDE + reach) continue
            val page = rect.pageNumber
            val session = createEraserPage(page, annotationsForPage(page))
            if (mapped.y >= -radius && mapped.y <= 1f + radius)
                documentEraserCursors[page] = mapped
            applyEraserPageSample(page, session, mapped, radius, mode)
        }
        // On re-entry, do not interpolate across an unrelated excursion or scrolled-off page.
        for ((page, session) in eraserPages) {
            if (page !in documentEraserCursors) session.lastPoint = null
        }
        for (page in previousCursors) if (page !in documentEraserCursors) invalidatePage(page)
    }

    fun eraserCursorForPage(page: Int): NormalizedStrokePoint? =
        if (isDocumentErasing) documentEraserCursors[page]
        else eraserCursorPoint.takeIf { activePageNumber == page }

    private fun applyEraserPageSample(page: Int, session: EraserPageSession, point: NormalizedStrokePoint,
        radius: Float, mode: EraserBehaviorMode): Boolean {
        val last = session.lastPoint
        session.lastPoint = point
        var changed = false
        if (last != null && session.working.isNotEmpty()) {
            val steps = kotlin.math.ceil(hypot(point.x - last.x, point.y - last.y) /
                radius.coerceAtLeast(.001f)).toInt().coerceIn(1, 48)
            for (i in 1 until steps) {
                val u = i.toFloat() / steps
                val sample = point.copy(x = last.x + (point.x - last.x) * u, y = last.y + (point.y - last.y) * u)
                if (eraseSample(session, sample, radius, mode)) changed = true
            }
        }
        changed = eraseSample(session, point, radius, mode) || changed
        invalidatePage(page)
        return changed
    }

    private fun eraseSample(session: EraserPageSession, point: NormalizedStrokePoint, eraserRadiusNorm: Float,
        eraserMode: EraserBehaviorMode): Boolean {
        if (session.working.isEmpty()) return false

        var modified = false
        val iterator = session.working.listIterator()
        val pendingAdditions = ArrayList<PdfPageAnnotation>(4)

        while (iterator.hasNext()) {
            val ann = iterator.next()
            // Sticky notes are paper objects, not erasable ink. Delete them explicitly in the editor.
            if (ann.isStickyNote || !canEdit(ann) || (eraseHighlightsOnly && PdfInkLayer.of(ann) != PdfInkLayer.HIGHLIGHTS)) continue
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
            if (session.original.containsKey(ann.id)) {
                session.touched.add(ann.id)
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
            session.working.addAll(pendingAdditions)
        }

        if (modified) {
            session.hasChanges = true
            eraserRevision++
        }
        return modified
    }

    fun commitEraserSession(nowMs: Long = System.currentTimeMillis()): BatchedEraserDiff? {
        val page = erasingPageNumber
        val diff = eraserPages[page]?.let { commitEraserPage(page, it, nowMs) }
        resetEraserSessions()
        return diff
    }

    fun commitDocumentEraserSession(nowMs: Long = System.currentTimeMillis()): List<BatchedEraserDiff> {
        val diffs = eraserPages.mapNotNull { (page, session) -> commitEraserPage(page, session, nowMs) }
        resetEraserSessions()
        return diffs
    }

    private fun commitEraserPage(page: Int, session: EraserPageSession, nowMs: Long): BatchedEraserDiff? {
        val diff = if (session.hasChanges) {
            val deleted = session.touched.mapNotNull { session.original[it] }
            val created = ArrayList<PdfPageAnnotation>()
            for (ann in session.working) {
                if (!session.original.containsKey(ann.id) || ann.id in session.touched) {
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

        // Optimistically lock erased state so deleted strokes NEVER flash back during Room write!
        if (diff != null) {
            val deleteMap = pendingDeletedByPage.getOrPut(page) { HashMap() }
            val createdIds = diff.createdRemainders.mapTo(HashSet()) { it.id }
            for (del in diff.deletedOriginals) {
                if (del.id !in createdIds) {
                    deleteMap[del.id] = nowMs
                }
                pendingCommittedByPage[page]?.removeAll { it.annotation.id == del.id }
            }
            if (diff.createdRemainders.isNotEmpty()) {
                val addList = pendingCommittedByPage.getOrPut(page) { ArrayList(4) }
                for (rem in diff.createdRemainders) {
                    addList.removeAll { it.annotation.id == rem.id }
                    addList.add(OptimisticAnnotationEntry(rem, nowMs))
                    deleteMap.remove(rem.id)
                }
            }
            optimisticRevision++
        }

        return diff
    }

    private fun resetEraserSessions() {
        val affected = eraserPages.keys.toSet() + documentEraserCursors.keys
        erasingPageNumber = -1
        isDocumentErasing = false
        eraserCursorPoint = null
        eraserPages.clear()
        documentEraserCursors.clear()
        eraserRevision++
        affected.forEach(::invalidatePage)
    }

    fun startStroke(meta: PdfPageAnnotation, firstPoint: NormalizedStrokePoint,
                    holdShapeEnabled: Boolean = false,
                    pageAspectRatio: Float = .707f,
                    nowMs: Long = inkUptimeMillis()) {
        resetHoldShape()
        holdSnapActive = holdShapeEnabled && meta.tool in PdfAnnotationTool.PEN_FAMILY
        lastMotionAtMs = nowMs
        lastMotionAnchor = firstPoint
        latestRawInkPoint = firstPoint
        rawShapeSamples.add(firstPoint)
        livePageAspectRatio = pageAspectRatio.coerceIn(.3f, 3f)
        activePageNumber = meta.pageNumber
        inProgressStrokeMeta = if (activeCustomLayerId.isNotBlank()) meta.copy(customLayerId = activeCustomLayerId) else meta
        inProgressPoints.clear()
        inProgressPoints.add(firstPoint)
        shapeStartPoint = if (meta.tool == PdfAnnotationTool.SHAPE_TOOL) firstPoint else null
        shapeCurrentPoint = if (meta.tool == PdfAnnotationTool.SHAPE_TOOL) firstPoint else null
        invalidatePage(meta.pageNumber)
    }

    fun appendStrokePoint(
        point: NormalizedStrokePoint,
        minDistanceNorm: Float = 0.00075f,
        stabilization: Float = 0f,
        nowMs: Long = inkUptimeMillis()
    ) {
        val meta = inProgressStrokeMeta
        latestRawInkPoint = point
        val rawPrevious = rawShapeSamples.lastOrNull()
        if (rawPrevious == null || hypot(rawPrevious.x - point.x, rawPrevious.y - point.y) > .00045f) {
            // Bound memory and retain first/last samples during a long continuous stroke.
            if (rawShapeSamples.size >= 2048) {
                val compact = rawShapeSamples.filterIndexed { index, _ -> index % 2 == 0 }
                rawShapeSamples.clear()
                rawShapeSamples.addAll(compact)
            }
            rawShapeSamples.add(point)
        }
        val anchor = lastMotionAnchor
        if (anchor == null || hypot(point.x - anchor.x, point.y - anchor.y) >= (if (heldShapePreview != null) .009f else .0028f)) {
            lastMotionAtMs = nowMs
            holdAttempted = false
            lastMotionAnchor = point
            if (heldShapePreview != null) {
                // Move away from the held endpoint to resume freehand drawing.
                heldShapePreview = null
                invalidatePage(meta?.pageNumber ?: activePageNumber)
            }
        }
        if (heldShapePreview != null) return
        if (straightHighlight && meta != null && meta.tool in PdfAnnotationTool.HIGHLIGHT_FAMILY && inProgressPoints.isNotEmpty()) {
            if (inProgressPoints.size == 1) inProgressPoints.add(point) else inProgressPoints[1] = point
            invalidatePage(meta.pageNumber)
            return
        }
        if (meta?.tool == PdfAnnotationTool.SHAPE_TOOL && activeShapeKind != ShapeToolKind.AUTO) {
            shapeCurrentPoint = point
            val start = shapeStartPoint ?: point
            val shapePts = ShapeRecognitionEngine.generateShapePoints(activeShapeKind, start, point, livePageAspectRatio)
            inProgressPoints.clear()
            inProgressPoints.addAll(shapePts)
            invalidatePage(meta.pageNumber)
            return
        }

        val last = inProgressPoints.lastOrNull()
        val threshold = minDistanceNorm.coerceIn(0.00035f, 0.0022f)
        if (last == null || hypot(point.x - last.x, point.y - last.y) >= threshold) {
            val smoothed = if (last != null) {
                StrokeStabilizer.smoothLivePoint(last, point, stabilization)
            } else {
                point
            }
            inProgressPoints.add(smoothed)
            invalidatePage(meta?.pageNumber ?: activePageNumber)
        }
    }

    /**
     * Snaps a quick tap to the exact initial nib contact point so dots/periods (`النقطة`)
     * NEVER become tiny slashes due to stylus lift-off micro-jitter.
     */
    fun collapseActiveStrokeToDot(exactPoint: NormalizedStrokePoint) {
        val meta = inProgressStrokeMeta ?: return
        inProgressPoints.clear()
        inProgressPoints.add(exactPoint.clamped())
        resetHoldShape()
        invalidatePage(meta.pageNumber)
    }

    /**
     * Completes the live stroke, optionally applying post-stroke stabilization and auto-shape snap,
     * AND commits it optimistically so it stays visible with 0ms flicker while Room saves it!
     */
    fun finishStroke(
        stabilization: Float = 0f,
        autoShapeEnabled: Boolean = false,
        commitOptimistically: Boolean = true,
        beautificationSettings: HandwritingBeautificationSettings = HandwritingBeautificationSettings(),
        recentPageAnnotations: List<PdfPageAnnotation> = emptyList(),
        nowMs: Long = inkUptimeMillis()
    ): PdfPageAnnotation? {
        tryHoldShape(nowMs)
        val meta = inProgressStrokeMeta
        val held = heldShapePreview
        val recognitionSamples = rawShapeSamples.toList()
        val rawPts = if (inProgressPoints.size >= 4 && meta != null && meta.tool in PdfAnnotationTool.PEN_FAMILY && latestRawInkPoint != null)
            inProgressPoints.dropLast(1) + latestRawInkPoint!!
        else inProgressPoints.toList()
        resetHoldShape()
        inProgressStrokeMeta = null
        inProgressPoints.clear()
        shapeStartPoint = null
        shapeCurrentPoint = null

        if (meta == null || rawPts.isEmpty()) {
            invalidatePage(meta?.pageNumber ?: activePageNumber)
            return null
        }

        val isShapeSnapped: Boolean
        val basePoints = when {
            held != null -> {
                isShapeSnapped = true
                held
            }
            rawPts.size == 1 -> {
                isShapeSnapped = false
                rawPts
            }
            meta.tool == PdfAnnotationTool.SHAPE_TOOL && activeShapeKind != ShapeToolKind.AUTO -> {
                isShapeSnapped = true
                rawPts
            }
            meta.tool == PdfAnnotationTool.SHAPE_TOOL && activeShapeKind == ShapeToolKind.AUTO -> {
                val snapped = ShapeRecognitionEngine.trySnapFreehandToShape(recognitionSamples.ifEmpty { rawPts }, livePageAspectRatio)
                isShapeSnapped = snapped != null
                snapped ?: StrokeStabilizer.stabilizeCompletedStroke(rawPts, stabilization.coerceAtLeast(0.25f))
            }
            autoShapeEnabled && meta.tool in PdfAnnotationTool.HIGHLIGHT_FAMILY -> {
                isShapeSnapped = true
                listOf(rawPts.first(), rawPts.last())
            }
            autoShapeEnabled && meta.tool in PdfAnnotationTool.PEN_FAMILY -> {
                // Keep dots and small handwritten loops. Only larger strokes are automatic.
                val span = maxOf((rawPts.maxOf { it.x } - rawPts.minOf { it.x }) * livePageAspectRatio,
                    rawPts.maxOf { it.y } - rawPts.minOf { it.y })
                val snapped = if (span >= .048f) ShapeRecognitionEngine.trySnapFreehandToShape(recognitionSamples.ifEmpty { rawPts }, livePageAspectRatio) else null
                isShapeSnapped = snapped != null
                snapped ?: StrokeStabilizer.stabilizeCompletedStroke(rawPts, stabilization)
            }
            autoShapeEnabled && meta.tool !in PdfAnnotationTool.PEN_FAMILY -> {
                val snapped = ShapeRecognitionEngine.trySnapFreehandToShape(recognitionSamples.ifEmpty { rawPts }, livePageAspectRatio)
                isShapeSnapped = snapped != null
                snapped ?: StrokeStabilizer.stabilizeCompletedStroke(rawPts, stabilization)
            }
            else -> {
                isShapeSnapped = false
                StrokeStabilizer.stabilizeCompletedStroke(rawPts, stabilization)
            }
        }

        val shouldBeautify = beautificationSettings.enabled &&
            !isShapeSnapped &&
            meta.tool.isDrawingTool &&
            meta.tool != PdfAnnotationTool.HIGHLIGHTER &&
            meta.tool != PdfAnnotationTool.MARKER &&
            meta.tool != PdfAnnotationTool.SHAPE_TOOL

        val finalPoints = if (shouldBeautify) {
            HandwritingBeautifier.beautifyStroke(
                points = basePoints,
                settings = beautificationSettings,
                recentPageAnnotations = recentPageAnnotations
            )
        } else {
            basePoints
        }

        val effectivePressureSensitive = meta.pressureSensitive ||
            (shouldBeautify && (beautificationSettings.dynamicBold ||
                beautificationSettings.writingFont == com.example.domain.pdf.HandwritingStylePreset.CALLIGRAPHIC_NASKH))

        val completed = meta.withPencilPressure(finalPoints).copy(
            tool = if (isShapeSnapped && meta.tool in PdfAnnotationTool.PEN_FAMILY) PdfAnnotationTool.SHAPE_TOOL else meta.tool,
            points = finalPoints,
            pressureSensitive = if (isShapeSnapped) false else effectivePressureSensitive
        )
        if (commitOptimistically && completed.tool != PdfAnnotationTool.LASER_POINTER) {
            commitStrokeOptimistically(completed)
        } else {
            invalidatePage(completed.pageNumber)
        }
        return completed
    }

    fun cancelAllActive() {
        resetHoldShape()
        inProgressStrokeMeta = null
        inProgressPoints.clear()
        inProgressLassoPoints.clear()
        inProgressLaserPoints.clear()
        eraserCursorPoint = null
        inProgressMarkupRect = null
        shapeStartPoint = null
        shapeCurrentPoint = null
        resetEraserSessions()
        if (lassoDragPageNumber >= 0) {
            lassoDragPageNumber = -1
            lassoDragOriginals = emptyList()
            lassoDragPreviewById.clear()
            lassoDragHasChanges = false
            lassoDragRevision++
        }
        invalidateDraw()
    }

    companion object {
        private const val HOVER_MICRO_DELTA_NORM = 0.0025f
    }
}

@Composable
fun rememberPdfLiveDrawingState(): PdfLiveDrawingState = remember { PdfLiveDrawingState() }

/**
 * Document-scoped LRU pool of per-page baked ink bitmaps hoisted ABOVE `LazyColumn` items.
 * Scrolling off-screen & back, zooming, or resizing the split panel will NOT discard or re-allocate
 * baked ink caches for recently viewed pages!
 */
@Stable
class DocumentBakedInkCachePool(private val maxCachedPages: Int = 6) {
    private val caches = LinkedHashMap<Int, PageBakedInkCache>(maxCachedPages + 2, 0.75f, true)

    fun obtainForPage(pageNumber: Int): PageBakedInkCache {
        val existing = caches[pageNumber]
        if (existing != null) return existing

        val created = PageBakedInkCache()
        caches[pageNumber] = created
        if (caches.size > maxCachedPages) {
            val eldestKey = caches.keys.firstOrNull()
            if (eldestKey != null && eldestKey != pageNumber) {
                caches.remove(eldestKey)?.release()
            }
        }
        return created
    }

    fun releaseForPage(pageNumber: Int) {
        caches.remove(pageNumber)?.release()
    }

    fun releaseAll() {
        caches.values.forEach { it.release() }
        caches.clear()
    }
}

@Composable
fun rememberDocumentBakedInkCachePool(documentKey: String): DocumentBakedInkCachePool {
    val pool = remember(documentKey) { DocumentBakedInkCachePool(maxCachedPages = 6) }
    DisposableEffect(pool) {
        onDispose { pool.releaseAll() }
    }
    return pool
}

/**
 * Per-page offscreen baked ink cache.
 * Bakes all committed strokes on a PDF page into a single reusable ARGB_8888 bitmap ONLY when
 * that page's effective strokes actually change. During 120Hz pen writing or scrolling, hundreds
 * of existing strokes render as ONE single GPU bitmap blit (~0.1ms)!
 */
internal object InkRasterQuality {
    // Keep the cache bounded, but never magnify a lower-resolution ink bitmap.
    const val MAX_EDGE = 1120
    fun canBake(width: Float, height: Float): Boolean =
        width.isFinite() && height.isFinite() && width >= 1f && height >= 1f &&
            width <= MAX_EDGE && height <= MAX_EDGE
}

class PageBakedInkCache {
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
        canvasH: Float,
        smoothingLevel: InkSmoothingLevel = InkSmoothingLevel.MEDIUM
    ): ImageBitmap? {
        if (annotations.isEmpty()) {
            if (backingBitmap != null) {
                release()
            }
            return null
        }

        // One pixel per displayed pixel; use cached vector paths above the bitmap budget.
        if (!InkRasterQuality.canBake(canvasW, canvasH)) {
            release()
            return null
        }
        val targetW = kotlin.math.ceil(canvasW).toInt().coerceAtLeast(1)
        val targetH = kotlin.math.ceil(canvasH).toInt().coerceAtLeast(1)

        val effectiveRevision = revisionKey * 31 + smoothingLevel.ordinal * 97
        val sizeChanged = targetW != bakedWidthPx || targetH != bakedHeightPx
        val existing = cachedImageBitmap
        if (existing != null && !sizeChanged && bakedKey == effectiveRevision) {
            return existing
        }

        val currentBacking = backingBitmap
        val bmp = if (currentBacking != null &&
            !currentBacking.isRecycled &&
            !sizeChanged &&
            currentBacking.width == bakedWidthPx &&
            currentBacking.height == bakedHeightPx
        ) {
            currentBacking.apply { eraseColor(AndroidColor.TRANSPARENT) }
        } else {
            // Drop old bitmap reference instead of calling recycle() synchronously during Compose draw phase
            // so HWUI RenderThread never reads a recycled bitmap from an in-flight frame!
            backingBitmap = null
            cachedImageBitmap = null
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
                path = reusablePath,
                smoothingLevel = smoothingLevel
            )
        }

        bakedKey = effectiveRevision
        val img = bmp.asImageBitmap()
        cachedImageBitmap = img
        return img
    }

    fun release() {
        // Release strong references cleanly so GC reclaims native bitmap memory safely after RenderThread finishes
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
 */
fun Modifier.drawDirectPdfInk(
    pageNumber: Int,
    savedAnnotations: List<PdfPageAnnotation>,
    liveDrawingState: PdfLiveDrawingState,
    lassoSelection: LassoSelectionState?,
    eraserRadiusNorm: Float,
    laserStrokes: List<TemporaryLaserStroke>,
    activeSourceHighlight: ActiveSourceHighlight?,
    onExpireLaserStrokes: (Long) -> Unit,
    bakedInkCachePool: DocumentBakedInkCachePool? = null,
    smoothingLevel: InkSmoothingLevel = InkSmoothingLevel.MEDIUM,
    documentSize: Size? = null,
    pageOriginX: (() -> Float)? = null
): Modifier = composed {
    var frameNowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val localFallbackCache = remember(pageNumber, bakedInkCachePool) {
        if (bakedInkCachePool == null) PageBakedInkCache() else null
    }
    val vectorStrokeCache = remember(pageNumber) { PageVectorStrokeCache() }
    val reusableLivePath = remember(pageNumber) { Path() }
    val reusableLassoPath = remember(pageNumber) { Path() }

    DisposableEffect(localFallbackCache) {
        onDispose { localFallbackCache?.release() }
    }
    DisposableEffect(vectorStrokeCache) {
        onDispose { vectorStrokeCache.clear() }
    }

    // Reconcile optimistic pending commits/deletes as soon as Room emits new savedAnnotations
    LaunchedEffect(pageNumber, savedAnnotations) {
        liveDrawingState.reconcileSavedAnnotations(pageNumber, savedAnnotations)
    }

    // Drive smooth fade animation ONLY while temporary laser strokes exist on this page
    val latestLaserStrokes by rememberUpdatedState(laserStrokes)
    val latestOnExpireLaserStrokes by rememberUpdatedState(onExpireLaserStrokes)
    val hasLasers = laserStrokes.isNotEmpty()
    LaunchedEffect(hasLasers) {
        while (hasLasers && latestLaserStrokes.isNotEmpty()) {
            delay(32L)
            val now = System.currentTimeMillis()
            frameNowMillis = now
            latestOnExpireLaserStrokes(now)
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

        // Subscribe ONLY this page's draw phase to live 120Hz pen/eraser/laser/hover updates!
        @Suppress("UNUSED_VARIABLE")
        val tick = liveDrawingState.pageDrawTick(pageNumber)

        val w = documentSize?.width ?: size.width
        val h = documentSize?.height ?: size.height
        if (w <= 1f || h <= 1f) return@drawWithContent
        val pageLeft = pageOriginX?.invoke() ?: 0f
        translate(left = pageLeft) {

        // 2. AI Source Anchor highlight boxes (drawn softly below user ink)
        if (hasActiveHighlightOnThisPage) {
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

        // 3. Committed & optimistic page ink (cached GPU vector Paths for < 14 strokes;
        //    baked GPU bitmap blit for dense handwritten pages >= 14 strokes — 0ms per-frame CPU outline math!)
        val effectiveAnnotations = liveDrawingState.resolveEffectivePageAnnotations(pageNumber, savedAnnotations)
        if (effectiveAnnotations.isNotEmpty()) {
            if (effectiveAnnotations.size < 64 || (documentSize != null && pageOriginX == null) || !InkRasterQuality.canBake(w, h) ||
                effectiveAnnotations.any { ann -> ann.points.any { it.x < 0f || it.x > 1f } } ||
                liveDrawingState.inProgressStrokeMeta?.pageNumber == pageNumber) {
                // Zero bitmap allocation, zero GC pause, cached Path geometry, 100% vector-sharp at any zoom!
                bakedInkCachePool?.releaseForPage(pageNumber)
                localFallbackCache?.release()
                vectorStrokeCache.pruneToIds(effectiveAnnotations)
                for (ann in effectiveAnnotations) {
                    drawCachedCompletedPdfAnnotation(
                        annotation = ann,
                        canvasW = w,
                        canvasH = h,
                        cache = vectorStrokeCache,
                        smoothingLevel = smoothingLevel
                    )
                }
            } else {
                val isErasing = liveDrawingState.isErasingPage(pageNumber)
                val isDraggingLasso = liveDrawingState.isDraggingLassoOnPage(pageNumber)
                val hasOptimistic = liveDrawingState.hasOptimisticChangesForPage(pageNumber)
                val revisionKey = when {
                    isErasing -> (savedAnnotationsSignature * 31) xor (liveDrawingState.eraserRevision * 1009 + 17)
                    isDraggingLasso -> (savedAnnotationsSignature * 31) xor (liveDrawingState.lassoDragRevision * 3037 + 91)
                    hasOptimistic -> (savedAnnotationsSignature * 31) xor (liveDrawingState.optimisticRevision * 2029 + 53)
                    else -> savedAnnotationsSignature
                }

                val pageCache = bakedInkCachePool?.obtainForPage(pageNumber) ?: localFallbackCache
                val bakedImage = pageCache?.obtainBakedImage(
                    annotations = effectiveAnnotations,
                    revisionKey = revisionKey xor (liveDrawingState.layerCacheRevision() * 8191),
                    canvasW = w,
                    canvasH = h,
                    smoothingLevel = smoothingLevel
                )
                if (bakedImage != null) {
                    drawImage(
                        image = bakedImage,
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
                        filterQuality = androidx.compose.ui.graphics.FilterQuality.High
                    )
                } else {
                    // Allocation failure must never make committed ink disappear.
                    vectorStrokeCache.pruneToIds(effectiveAnnotations)
                    for (ann in effectiveAnnotations) drawCachedCompletedPdfAnnotation(
                        ann, w, h, vectorStrokeCache, smoothingLevel
                    )
                }
            }
        } else {
            vectorStrokeCache.clear()
            bakedInkCachePool?.releaseForPage(pageNumber)
            localFallbackCache?.release()
        }

        // 4. Live in-progress stroke drawn directly using reusable Path (zero allocations per frame!)
        val isActivePage = liveDrawingState.activePageNumber == pageNumber
        if (isActivePage) {
            val meta = liveDrawingState.inProgressStrokeMeta
            if (meta != null && meta.pageNumber == pageNumber && liveDrawingState.inProgressPoints.isNotEmpty()) {
                drawLivePdfAnnotation(
                    annotation = if (liveDrawingState.heldShapePreview != null) meta.copy(tool = PdfAnnotationTool.SHAPE_TOOL, pressureSensitive = false) else meta.withPencilPressure(liveDrawingState.inProgressPoints),
                    pointsOverride = liveDrawingState.heldShapePreview ?: liveDrawingState.inProgressPoints,
                    canvasW = w,
                    canvasH = h,
                    reusablePath = reusableLivePath,
                    smoothingLevel = smoothingLevel,
                    isComplete = false
                )
                if (meta.tool == PdfAnnotationTool.SHAPE_TOOL && liveDrawingState.activeShapeKind == ShapeToolKind.LINE) {
                    val first = liveDrawingState.shapeStartPoint
                    val last = liveDrawingState.shapeCurrentPoint
                    if (first != null && last != null) drawRulerGuide(first, last, w, h)
                } else if (liveDrawingState.heldShapePreview == null && meta.tool in PdfAnnotationTool.PEN_FAMILY) {
                    val points = liveDrawingState.inProgressPoints
                    val tip = if (liveDrawingState.predictInk) com.example.domain.pdf.InkMotionPrediction.tip(points) else null
                    if (tip != null) {
                        val last = points.last()
                        drawLine(Color(meta.colorArgb).copy(alpha = meta.opacity * .7f),
                            Offset(last.x * w, last.y * h), Offset(tip.x * w, tip.y * h),
                            (meta.strokeWidthNormalized * min(w, h)).coerceIn(1.6f, 76f), StrokeCap.Round)
                    }
                }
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
                reusableLassoPath.rewind()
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

        }

        // 7. One eraser cursor, projected onto every touched sheet.
        val eraserPt = liveDrawingState.eraserCursorForPage(pageNumber)
        if (eraserPt != null) {
            val baseDim = min(w, h)
            val radiusPx = (eraserRadiusNorm * baseDim).coerceAtLeast(1f)
            val center = Offset(eraserPt.x * w, eraserPt.y * h)
            drawCircle(
                color = Color(0xFFE53935).copy(alpha = 0.88f),
                radius = radiusPx,
                center = center,
                style = Stroke(width = 2.2f)
            )
        }

        // 7b. Stylus Hover Cursor (Huawei M-Pencil / S-Pen precision nib ring)
        val hoverPt = liveDrawingState.hoverPoint
        if (!liveDrawingState.hoverIsEraser && liveDrawingState.eraserCursorPoint == null && hoverPt != null && liveDrawingState.hoverPageNumber == pageNumber) {
            val center = Offset(hoverPt.x * w, hoverPt.y * h)
            val hoverColor = if (liveDrawingState.hoverIsEraser) Color(0xFFE53935) else Color(0xFF2563EB)
            drawCircle(
                color = hoverColor.copy(alpha = 0.18f),
                radius = if (liveDrawingState.hoverIsEraser) 14f else 7.5f,
                center = center
            )
            drawCircle(
                color = hoverColor.copy(alpha = 0.85f),
                radius = if (liveDrawingState.hoverIsEraser) 14f else 7.5f,
                center = center,
                style = Stroke(width = 1.6f)
            )
            drawCircle(
                color = hoverColor,
                radius = 2f,
                center = center
            )
        }

        // 8. Active Lasso selection bounding box with move & resize handle
        if (lassoSelection != null && lassoSelection.pageNumber == pageNumber) {
            val bounds = lassoSelection.selectionBounds
            if (bounds != null) {
                val pad = 8f
                val left = bounds.x * w - pad
                val top = (bounds.y * h - pad).coerceAtLeast(2f)
                val boxW = bounds.width * w + pad * 2f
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
                        points = laser.points, style = laser.style,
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
                points = liveDrawingState.inProgressLaserPoints, style = liveDrawingState.laserStyle,
                alpha = 1f,
                canvasW = w,
                canvasH = h,
                reusablePath = reusableLivePath
            )
        }
        }
    }
}

/**
 * Compatibility wrapper around [Modifier.drawDirectPdfInk].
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
    smoothingLevel: InkSmoothingLevel = InkSmoothingLevel.MEDIUM,
    documentSize: Size? = null,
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
            onExpireLaserStrokes = onExpireLaserStrokes,
            smoothingLevel = smoothingLevel,
            documentSize = documentSize
        )
    )
}

/**
 * Detects both true 1-point taps and ultra-compact micro-jitter taps (`< 2.6px` span)
 * so dots/periods (`النقطة`) NEVER vanish on Android HWUI!
 */
internal fun isDotStrokeInPixels(
    pts: List<NormalizedStrokePoint>,
    canvasW: Float,
    canvasH: Float
): Boolean {
    if (pts.size <= 1) return pts.size == 1
    if (pts.size > 6) return false
    var minX = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxY = -Float.MAX_VALUE
    for (p in pts) {
        val px = p.x * canvasW
        val py = p.y * canvasH
        if (px < minX) minX = px
        if (px > maxX) maxX = px
        if (py < minY) minY = py
        if (py > maxY) maxY = py
    }
    return hypot(maxX - minX, maxY - minY) <= 2.6f
}

// --- HIGH-QUALITY BAKED ANDROID CANVAS PEN RENDERER (ALL 10+ TOOLS) ---

private val PENCIL_ANDROID_DASH = DashPathEffect(floatArrayOf(0.8f, 0.5f, 1.7f, 0.7f, 0.45f, 0.6f), 0f)
private val HIGHLIGHTER_XFERMODE = PorterDuffXfermode(PorterDuff.Mode.DARKEN)

private fun PdfPageAnnotation.withPencilPressure(samples: List<NormalizedStrokePoint>): PdfPageAnnotation {
    if (tool != PdfAnnotationTool.PENCIL || !pressureSensitive || samples.size < 2) return this
    var force = 0f
    for (sample in samples) force += sample.pressure
    val gain = (.36f + .64f * force / samples.size).coerceIn(.45f, 1.4f)
    return copy(strokeWidthNormalized = strokeWidthNormalized * gain)
}

internal fun drawAnnotationToAndroidCanvas(
    canvas: AndroidCanvas,
    annotation: PdfPageAnnotation,
    canvasW: Float,
    canvasH: Float,
    paint: Paint,
    path: AndroidPath,
    smoothingLevel: InkSmoothingLevel = InkSmoothingLevel.MEDIUM
) {
    val pts = annotation.points
    if (pts.isEmpty()) return

    val baseDim = min(canvasW, canvasH).coerceAtLeast(1f)
    val baseWidthPx = (annotation.strokeWidthNormalized * baseDim).coerceIn(1.6f, 76f)
    val rawArgb = annotation.colorArgb.toInt()
    val alphaInt = (annotation.opacity.coerceIn(0.08f, 1f) * 255f).roundToInt().coerceIn(18, 255)

    if (com.example.domain.pdf.drawInlineImage(canvas, annotation, canvasW, canvasH)) return
    if (com.example.domain.pdf.drawPattern(canvas,annotation,pts,canvasW,canvasH)) return

    // Render Sticky Notes or inline Text Notes directly on the PDF page
    if (annotation.isStickyNote) {
        drawStickyNoteOnAndroidCanvas(
            canvas = canvas,
            title = annotation.noteTitle,
            text = annotation.textOverlay.ifBlank { annotation.anchoredText },
            bounds = annotation.boundingBox,
            colorArgb = rawArgb,
            canvasW = canvasW,
            canvasH = canvasH,
            paint = paint
        )
        return
    }
    if (annotation.textOverlay.isNotBlank()) {
        drawTextNoteOnAndroidCanvas(
            style = annotation.noteTitle,
            canvas = canvas,
            text = annotation.textOverlay,
            anchor = pts.first(),
            colorArgb = rawArgb,
            canvasW = canvasW,
            canvasH = canvasH,
            paint = paint
        )
        return
    }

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

    if (annotation.isMultiSegmentLineMarkup) {
        if (annotation.isAnchoredHighlightMarkup) {
            paint.alpha = (annotation.opacity.coerceIn(0.16f, 0.45f) * 255f).roundToInt()
            paint.strokeWidth = (annotation.strokeWidthNormalized * canvasH).coerceAtLeast(1f)
            paint.strokeCap = Paint.Cap.BUTT
            paint.strokeJoin = Paint.Join.BEVEL
            paint.xfermode = HIGHLIGHTER_XFERMODE
            var i = 0
            while (i + 1 < pts.size) {
                val p0 = pts[i]
                val p1 = pts[i + 1]
                val y = ((p0.y + p1.y) * 0.5f) * canvasH
                canvas.drawLine(p0.x * canvasW, y, p1.x * canvasW, y, paint)
                i += 2
            }
            paint.xfermode = null
        } else {
            paint.alpha = 235
            paint.strokeWidth = max(2.4f, baseWidthPx * 0.42f)
            var i = 0
            while (i + 1 < pts.size) {
                val p0 = pts[i]
                val p1 = pts[i + 1]
                val y = ((p0.y + p1.y) * 0.5f) * canvasH
                canvas.drawLine(p0.x * canvasW, y, p1.x * canvasW, y, paint)
                i += 2
            }
        }
        return
    }

    // Crisp dot / period (`النقطة`) rendering — guaranteed visible at exact nib coordinate!
    if (isDotStrokeInPixels(pts, canvasW, canvasH)) {
        val pt = pts[0]
        paint.style = Paint.Style.FILL
        val pressureBoost = if (annotation.pressureSensitive) pt.pressure.coerceIn(0.75f, 1.35f) else 1f
        val dotRadius = max(baseWidthPx * 0.58f * pressureBoost, 2.35f)
        canvas.drawCircle(pt.x * canvasW, pt.y * canvasH, dotRadius, paint)
        return
    }

    when (annotation.tool) {
        PdfAnnotationTool.FOUNTAIN_PEN,
        PdfAnnotationTool.BRUSH_PEN,
        PdfAnnotationTool.STANDARD_PEN,
        PdfAnnotationTool.BALLPOINT_PEN,
        PdfAnnotationTool.TECHNICAL_PEN -> {
            val avgTilt = computeAverageTilt(pts)
            val opts = FreehandInkEngine.optionsForTool(
                tool = annotation.tool,
                baseWidthPx = baseWidthPx,
                pressureSensitive = annotation.pressureSensitive,
                smoothingLevel = smoothingLevel,
                hasRealHardwarePressure = FreehandInkEngine.hasRealPressureVariation(pts),
                avgTilt = avgTilt,
                isComplete = true
            )
            val outline = FreehandInkEngine.getStrokeOutline(pts, canvasW, canvasH, opts)
            if (FreehandInkEngine.fillAndroidOutlinePath(path, outline)) {
                paint.style = Paint.Style.FILL
                canvas.drawPath(path, paint)
            } else {
                fillSmoothAndroidPath(path, pts, canvasW, canvasH)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = baseWidthPx
                canvas.drawPath(path, paint)
            }
        }

        PdfAnnotationTool.PENCIL -> {
            val avgTilt = computeAverageTilt(pts)
            val tiltShadeWidth = 1f + avgTilt * 1.35f
            val tiltAlphaScale = 1f - avgTilt * 0.28f

            fillSmoothAndroidPath(path, pts, canvasW, canvasH)
            // Soft outer graphite shading (widens naturally when M-Pencil is tilted!)
            paint.style = Paint.Style.STROKE
            paint.alpha = (alphaInt * 0.16f * tiltAlphaScale).roundToInt().coerceIn(16, 128)
            paint.strokeWidth = baseWidthPx * 1.96f * tiltShadeWidth
            canvas.drawPath(path, paint)

            // Crisp textured graphite core
            paint.alpha = (alphaInt * 0.58f * tiltAlphaScale).roundToInt().coerceIn(28, 235)
            paint.strokeWidth = baseWidthPx * 0.88f * (1f + avgTilt * 0.45f)
            paint.pathEffect = PENCIL_ANDROID_DASH
            canvas.drawPath(path, paint)
            paint.pathEffect = null
        }

        PdfAnnotationTool.HIGHLIGHTER -> {
            fillSmoothAndroidPath(path, pts, canvasW, canvasH)
            paint.alpha = (annotation.opacity.coerceIn(.12f, 1f) * 255f).roundToInt()
            paint.strokeWidth = baseWidthPx
            paint.strokeCap = Paint.Cap.BUTT
            paint.strokeJoin = Paint.Join.BEVEL
            paint.xfermode = HIGHLIGHTER_XFERMODE
            canvas.drawPath(path, paint)
            paint.xfermode = null
        }

        PdfAnnotationTool.MARKER -> {
            val avgTilt = computeAverageTilt(pts)
            fillSmoothAndroidPath(path, pts, canvasW, canvasH)
            paint.alpha = (annotation.opacity.coerceIn(0.45f, 0.88f) * 255f).roundToInt()
            paint.strokeWidth = max(baseWidthPx * (1f + avgTilt * 0.4f), 6f)
            paint.strokeCap = Paint.Cap.SQUARE
            paint.strokeJoin = Paint.Join.BEVEL
            canvas.drawPath(path, paint)
        }

        PdfAnnotationTool.SHAPE_TOOL -> {
            fillPolylineAndroidPath(path, pts, canvasW, canvasH)
            paint.strokeWidth = baseWidthPx
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.MITER
            canvas.drawPath(path, paint)
        }

        else -> Unit
    }
}

private fun fillPolylineAndroidPath(
    path: AndroidPath,
    points: List<NormalizedStrokePoint>,
    canvasW: Float,
    canvasH: Float
) {
    path.rewind()
    if (points.isEmpty()) return
    path.moveTo(points[0].x * canvasW, points[0].y * canvasH)
    for (i in 1 until points.size) {
        path.lineTo(points[i].x * canvasW, points[i].y * canvasH)
    }
}

private fun fillSmoothAndroidPath(
    path: AndroidPath,
    points: List<NormalizedStrokePoint>,
    canvasW: Float,
    canvasH: Float
) {
    path.rewind()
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

private val PENCIL_COMPOSE_DASH = PathEffect.dashPathEffect(floatArrayOf(0.8f, 0.5f, 1.7f, 0.7f, 0.45f, 0.6f), 0f)
private val LASSO_DASH_EFFECT = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
private val LASSO_BOX_DASH_EFFECT = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)

private val SHARED_TEXT_NOTE_PAINT = Paint(Paint.ANTI_ALIAS_FLAG)

private class CachedVectorStroke(
    val signature: Long,
    val path: Path,
    val isFill: Boolean,
    val isDot: Boolean,
    val dotX: Float,
    val dotY: Float,
    val dotRadius: Float,
    val isUnderline: Boolean,
    val underlineStart: Offset,
    val underlineEnd: Offset,
    val baseWidthPx: Float,
    val avgTilt: Float
)

private class PageVectorStrokeCache {
    private val entries = HashMap<String, CachedVectorStroke>(16)

    fun clear() {
        if (entries.isNotEmpty()) entries.clear()
    }

    fun pruneToIds(active: List<PdfPageAnnotation>) {
        if (entries.isEmpty()) return
        val activeIds = active.mapTo(HashSet(active.size)) { it.id }
        entries.keys.retainAll(activeIds)
    }

    fun getOrBuild(
        annotation: PdfPageAnnotation,
        canvasW: Float,
        canvasH: Float,
        smoothingLevel: InkSmoothingLevel
    ): CachedVectorStroke {
        val pts = annotation.points
        val wInt = canvasW.roundToInt()
        val hInt = canvasH.roundToInt()
        var sig = annotation.updatedAtMillis
        sig = sig * 31L + pts.size
        sig = sig * 31L + wInt
        sig = sig * 31L + hInt
        sig = sig * 31L + smoothingLevel.ordinal
        sig = sig * 31L + annotation.strokeWidthNormalized.toBits()
        sig = sig * 31L + annotation.tool.ordinal
        sig = sig * 31L + (if (annotation.isUnderlineMarkup) 1L else 0L)
        sig = sig * 31L + (if (annotation.isStrikethroughMarkup) 2L else 0L)
        sig = sig * 31L + (if (annotation.isAnchoredHighlightMarkup) 4L else 0L)

        val existing = entries[annotation.id]
        if (existing != null && existing.signature == sig) {
            return existing
        }

        val baseDim = min(canvasW, canvasH).coerceAtLeast(1f)
        val baseWidthPx = (annotation.strokeWidthNormalized * baseDim).coerceIn(1.6f, 76f)
        val path = existing?.path ?: Path()
        path.rewind()

        if (annotation.isMultiSegmentLineMarkup) {
            return CachedVectorStroke(
                signature = sig,
                path = path,
                isFill = false,
                isDot = false,
                dotX = 0f,
                dotY = 0f,
                dotRadius = 0f,
                isUnderline = !annotation.isAnchoredHighlightMarkup,
                underlineStart = Offset(pts.first().x * canvasW, pts.first().y * canvasH),
                underlineEnd = Offset(pts[1].x * canvasW, pts[1].y * canvasH),
                baseWidthPx = if (annotation.isAnchoredHighlightMarkup) {
                    (annotation.strokeWidthNormalized * canvasH).coerceAtLeast(1f)
                } else {
                    baseWidthPx
                },
                avgTilt = 0f
            ).also { entries[annotation.id] = it }
        }

        if (isDotStrokeInPixels(pts, canvasW, canvasH)) {
            val pt = pts[0]
            val pressureBoost = if (annotation.pressureSensitive) pt.pressure.coerceIn(0.75f, 1.35f) else 1f
            val dotRadius = max(baseWidthPx * 0.58f * pressureBoost, 2.35f)
            return CachedVectorStroke(
                signature = sig,
                path = path,
                isFill = true,
                isDot = true,
                dotX = pt.x * canvasW,
                dotY = pt.y * canvasH,
                dotRadius = dotRadius,
                isUnderline = false,
                underlineStart = Offset.Zero,
                underlineEnd = Offset.Zero,
                baseWidthPx = baseWidthPx,
                avgTilt = 0f
            ).also { entries[annotation.id] = it }
        }

        val avgTilt = computeAverageTilt(pts)
        var isFill = false
        when (annotation.tool) {
            PdfAnnotationTool.FOUNTAIN_PEN,
            PdfAnnotationTool.BRUSH_PEN,
            PdfAnnotationTool.STANDARD_PEN,
            PdfAnnotationTool.BALLPOINT_PEN,
            PdfAnnotationTool.TECHNICAL_PEN -> {
                val opts = FreehandInkEngine.optionsForTool(
                    tool = annotation.tool,
                    baseWidthPx = baseWidthPx,
                    pressureSensitive = annotation.pressureSensitive,
                    smoothingLevel = smoothingLevel,
                    hasRealHardwarePressure = FreehandInkEngine.hasRealPressureVariation(pts),
                    avgTilt = avgTilt,
                    isComplete = true
                )
                val outline = FreehandInkEngine.getStrokeOutline(pts, canvasW, canvasH, opts)
                if (FreehandInkEngine.fillComposeOutlinePath(path, outline)) {
                    isFill = true
                } else {
                    fillSmoothComposePath(path, pts, canvasW, canvasH)
                }
            }
            PdfAnnotationTool.SHAPE_TOOL -> {
                fillPolylineComposePath(path, pts, canvasW, canvasH)
            }
            else -> {
                fillSmoothComposePath(path, pts, canvasW, canvasH)
            }
        }

        return CachedVectorStroke(
            signature = sig,
            path = path,
            isFill = isFill,
            isDot = false,
            dotX = 0f,
            dotY = 0f,
            dotRadius = 0f,
            isUnderline = false,
            underlineStart = Offset.Zero,
            underlineEnd = Offset.Zero,
            baseWidthPx = baseWidthPx,
            avgTilt = avgTilt
        ).also { entries[annotation.id] = it }
    }
}

private fun DrawScope.drawCachedCompletedPdfAnnotation(
    annotation: PdfPageAnnotation,
    canvasW: Float,
    canvasH: Float,
    cache: PageVectorStrokeCache,
    smoothingLevel: InkSmoothingLevel
) {
    val pts = annotation.points
    if (pts.isEmpty()) return
    if (annotation.pattern != com.example.domain.pdf.InkPattern.SOLID && pts.size > 1) {
        drawIntoCanvas { com.example.domain.pdf.drawPattern(it.nativeCanvas, annotation, pts, canvasW, canvasH) }
        return
    }

    if (annotation.isInlineImage) {
        drawIntoCanvas { com.example.domain.pdf.drawInlineImage(it.nativeCanvas, annotation, canvasW, canvasH) }
        return
    }
    if (annotation.isStickyNote) {
        drawIntoCanvas { canvas ->
            drawStickyNoteOnAndroidCanvas(
                canvas = canvas.nativeCanvas,
                title = annotation.noteTitle,
                text = annotation.textOverlay.ifBlank { annotation.anchoredText },
                bounds = annotation.boundingBox,
                colorArgb = annotation.colorArgb.toInt(),
                canvasW = canvasW,
                canvasH = canvasH,
                paint = SHARED_TEXT_NOTE_PAINT
            )
        }
        return
    }

    if (annotation.textOverlay.isNotBlank()) {
        drawIntoCanvas { canvas ->
            drawTextNoteOnAndroidCanvas(
                style = annotation.noteTitle,
                canvas = canvas.nativeCanvas,
                text = annotation.textOverlay,
                anchor = pts.first(),
                colorArgb = annotation.colorArgb.toInt(),
                canvasW = canvasW,
                canvasH = canvasH,
                paint = SHARED_TEXT_NOTE_PAINT
            )
        }
        return
    }

    val entry = cache.getOrBuild(annotation, canvasW, canvasH, smoothingLevel)
    val baseColor = Color(annotation.colorArgb).copy(
        alpha = annotation.opacity.coerceIn(0.08f, 1f)
    )

    if (annotation.isMultiSegmentLineMarkup) {
        if (annotation.isAnchoredHighlightMarkup) {
            val bandAlpha = annotation.opacity.coerceIn(0.16f, 0.45f)
            val bandWidth = entry.baseWidthPx
            var i = 0
            while (i + 1 < pts.size) {
                val p0 = pts[i]
                val p1 = pts[i + 1]
                val y = ((p0.y + p1.y) * 0.5f) * canvasH
                drawLine(
                    color = Color(annotation.colorArgb).copy(alpha = bandAlpha),
                    start = Offset(p0.x * canvasW, y),
                    end = Offset(p1.x * canvasW, y),
                    strokeWidth = bandWidth,
                    cap = StrokeCap.Butt,
                    blendMode = BlendMode.Darken
                )
                i += 2
            }
        } else {
            val strokeW = max(2.4f, entry.baseWidthPx * 0.42f)
            var i = 0
            while (i + 1 < pts.size) {
                val p0 = pts[i]
                val p1 = pts[i + 1]
                val y = ((p0.y + p1.y) * 0.5f) * canvasH
                drawLine(
                    color = baseColor.copy(alpha = 0.92f),
                    start = Offset(p0.x * canvasW, y),
                    end = Offset(p1.x * canvasW, y),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
                i += 2
            }
        }
        return
    }

    if (entry.isDot) {
        drawCircle(
            color = baseColor,
            radius = entry.dotRadius,
            center = Offset(entry.dotX, entry.dotY)
        )
        return
    }

    when (annotation.tool) {
        PdfAnnotationTool.FOUNTAIN_PEN,
        PdfAnnotationTool.BRUSH_PEN,
        PdfAnnotationTool.STANDARD_PEN,
        PdfAnnotationTool.BALLPOINT_PEN,
        PdfAnnotationTool.TECHNICAL_PEN -> {
            if (entry.isFill) {
                drawPath(path = entry.path, color = baseColor, style = Fill)
            } else {
                drawPath(
                    path = entry.path,
                    color = baseColor,
                    style = Stroke(width = entry.baseWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }
        PdfAnnotationTool.PENCIL -> {
            val tiltShadeWidth = 1f + entry.avgTilt * 1.35f
            val tiltAlphaScale = 1f - entry.avgTilt * 0.28f
            drawPath(
                path = entry.path,
                color = baseColor.copy(alpha = (annotation.opacity * 0.16f * tiltAlphaScale).coerceIn(0.08f, 0.48f)),
                style = Stroke(width = entry.baseWidthPx * 1.96f * tiltShadeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = entry.path,
                color = baseColor.copy(alpha = (annotation.opacity * 0.58f * tiltAlphaScale).coerceIn(0.15f, 0.92f)),
                style = Stroke(
                    width = entry.baseWidthPx * 0.88f * (1f + entry.avgTilt * 0.45f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = PENCIL_COMPOSE_DASH
                )
            )
        }
        PdfAnnotationTool.HIGHLIGHTER -> {
            drawPath(
                path = entry.path,
                color = baseColor.copy(alpha = annotation.opacity.coerceIn(.12f, 1f)),
                blendMode = BlendMode.Darken,
                style = Stroke(width = entry.baseWidthPx, cap = StrokeCap.Butt, join = StrokeJoin.Bevel)
            )
        }
        PdfAnnotationTool.MARKER -> {
            drawPath(
                path = entry.path,
                color = baseColor.copy(alpha = annotation.opacity.coerceIn(0.45f, 0.88f)),
                style = Stroke(
                    width = max(entry.baseWidthPx * (1f + entry.avgTilt * 0.4f), 6f),
                    cap = StrokeCap.Square,
                    join = StrokeJoin.Bevel
                )
            )
        }
        PdfAnnotationTool.SHAPE_TOOL -> {
            drawPath(
                path = entry.path,
                color = baseColor,
                style = Stroke(width = entry.baseWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Miter)
            )
        }
        else -> Unit
    }
}

private fun DrawScope.drawLivePdfAnnotation(
    annotation: PdfPageAnnotation,
    pointsOverride: List<NormalizedStrokePoint>,
    canvasW: Float,
    canvasH: Float,
    reusablePath: Path,
    smoothingLevel: InkSmoothingLevel = InkSmoothingLevel.MEDIUM,
    isComplete: Boolean = true
) {
    if (pointsOverride.isEmpty()) return
    if (annotation.pattern != com.example.domain.pdf.InkPattern.SOLID && pointsOverride.size > 1) {
        drawIntoCanvas { com.example.domain.pdf.drawPattern(it.nativeCanvas, annotation, pointsOverride, canvasW, canvasH) }
        return
    }

    if (annotation.isInlineImage) {
        drawIntoCanvas { com.example.domain.pdf.drawInlineImage(it.nativeCanvas, annotation.copy(points = pointsOverride), canvasW, canvasH) }
        return
    }
    // Render Sticky Notes or inline Text Notes cleanly in Compose draw phase
    if (annotation.isStickyNote) {
        drawIntoCanvas { canvas ->
            drawStickyNoteOnAndroidCanvas(
                canvas = canvas.nativeCanvas,
                title = annotation.noteTitle,
                text = annotation.textOverlay.ifBlank { annotation.anchoredText },
                bounds = annotation.copy(points = pointsOverride).boundingBox,
                colorArgb = annotation.colorArgb.toInt(),
                canvasW = canvasW,
                canvasH = canvasH,
                paint = SHARED_TEXT_NOTE_PAINT
            )
        }
        return
    }
    if (annotation.textOverlay.isNotBlank()) {
        drawIntoCanvas { canvas ->
            drawTextNoteOnAndroidCanvas(
                style = annotation.noteTitle,
                canvas = canvas.nativeCanvas,
                text = annotation.textOverlay,
                anchor = pointsOverride.first(),
                colorArgb = annotation.colorArgb.toInt(),
                canvasW = canvasW,
                canvasH = canvasH,
                paint = SHARED_TEXT_NOTE_PAINT
            )
        }
        return
    }

    val baseDim = min(canvasW, canvasH).coerceAtLeast(1f)
    val baseWidthPx = (annotation.strokeWidthNormalized * baseDim).coerceIn(1.6f, 76f)
    val baseColor = Color(annotation.colorArgb).copy(
        alpha = annotation.opacity.coerceIn(0.08f, 1f)
    )

    if (annotation.isMultiSegmentLineMarkup) {
        val pts = pointsOverride
        if (annotation.isAnchoredHighlightMarkup) {
            val bandAlpha = annotation.opacity.coerceIn(0.16f, 0.45f)
            val bandWidth = (annotation.strokeWidthNormalized * canvasH).coerceAtLeast(1f)
            var i = 0
            while (i + 1 < pts.size) {
                val p0 = pts[i]
                val p1 = pts[i + 1]
                val y = ((p0.y + p1.y) * 0.5f) * canvasH
                drawLine(
                    color = Color(annotation.colorArgb).copy(alpha = bandAlpha),
                    start = Offset(p0.x * canvasW, y),
                    end = Offset(p1.x * canvasW, y),
                    strokeWidth = bandWidth,
                    cap = StrokeCap.Butt,
                    blendMode = BlendMode.Darken
                )
                i += 2
            }
        } else {
            val strokeW = max(2.4f, baseWidthPx * 0.42f)
            var i = 0
            while (i + 1 < pts.size) {
                val p0 = pts[i]
                val p1 = pts[i + 1]
                val y = ((p0.y + p1.y) * 0.5f) * canvasH
                drawLine(
                    color = baseColor.copy(alpha = 0.92f),
                    start = Offset(p0.x * canvasW, y),
                    end = Offset(p1.x * canvasW, y),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
                i += 2
            }
        }
        return
    }

    // Crisp live dot / period (`النقطة`)
    if (isDotStrokeInPixels(pointsOverride, canvasW, canvasH)) {
        val pt = pointsOverride[0]
        val pressureBoost = if (annotation.pressureSensitive) pt.pressure.coerceIn(0.75f, 1.35f) else 1f
        val dotRadius = max(baseWidthPx * 0.58f * pressureBoost, 2.35f)
        drawCircle(
            color = baseColor,
            radius = dotRadius,
            center = Offset(pt.x * canvasW, pt.y * canvasH)
        )
        return
    }

    when (annotation.tool) {
        PdfAnnotationTool.FOUNTAIN_PEN,
        PdfAnnotationTool.BRUSH_PEN,
        PdfAnnotationTool.STANDARD_PEN,
        PdfAnnotationTool.BALLPOINT_PEN,
        PdfAnnotationTool.TECHNICAL_PEN -> {
            val avgTilt = computeAverageTilt(pointsOverride)
            val opts = FreehandInkEngine.optionsForTool(
                tool = annotation.tool,
                baseWidthPx = baseWidthPx,
                pressureSensitive = annotation.pressureSensitive,
                smoothingLevel = smoothingLevel,
                hasRealHardwarePressure = FreehandInkEngine.hasRealPressureVariation(pointsOverride),
                avgTilt = avgTilt,
                isComplete = isComplete
            )
            val outline = FreehandInkEngine.getStrokeOutline(pointsOverride, canvasW, canvasH, opts)
            if (FreehandInkEngine.fillComposeOutlinePath(reusablePath, outline)) {
                drawPath(
                    path = reusablePath,
                    color = baseColor,
                    style = Fill
                )
            } else {
                fillSmoothComposePath(reusablePath, pointsOverride, canvasW, canvasH)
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
        }

        PdfAnnotationTool.PENCIL -> {
            fillSmoothComposePath(reusablePath, pointsOverride, canvasW, canvasH)
            val avgTilt = computeAverageTilt(pointsOverride)
            val tiltShadeWidth = 1f + avgTilt * 1.35f
            val tiltAlphaScale = 1f - avgTilt * 0.28f
            drawPath(
                path = reusablePath,
                color = baseColor.copy(alpha = (annotation.opacity * 0.16f * tiltAlphaScale).coerceIn(0.08f, 0.48f)),
                style = Stroke(
                    width = baseWidthPx * 1.96f * tiltShadeWidth,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
            drawPath(
                path = reusablePath,
                color = baseColor.copy(alpha = (annotation.opacity * 0.58f * tiltAlphaScale).coerceIn(0.15f, 0.92f)),
                style = Stroke(
                    width = baseWidthPx * 0.88f * (1f + avgTilt * 0.45f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = PENCIL_COMPOSE_DASH
                )
            )
        }

        PdfAnnotationTool.HIGHLIGHTER -> {
            fillSmoothComposePath(reusablePath, pointsOverride, canvasW, canvasH)
            drawPath(
                path = reusablePath,
                color = baseColor.copy(alpha = annotation.opacity.coerceIn(.12f, 1f)),
                blendMode = BlendMode.Darken,
                style = Stroke(
                    width = baseWidthPx,
                    cap = StrokeCap.Butt,
                    join = StrokeJoin.Bevel
                )
            )
        }

        PdfAnnotationTool.MARKER -> {
            fillSmoothComposePath(reusablePath, pointsOverride, canvasW, canvasH)
            val avgTilt = computeAverageTilt(pointsOverride)
            drawPath(
                path = reusablePath,
                color = baseColor.copy(alpha = annotation.opacity.coerceIn(0.45f, 0.88f)),
                style = Stroke(
                    width = max(baseWidthPx * (1f + avgTilt * 0.4f), 6f),
                    cap = StrokeCap.Square,
                    join = StrokeJoin.Bevel
                )
            )
        }

        PdfAnnotationTool.SHAPE_TOOL -> {
            fillPolylineComposePath(reusablePath, pointsOverride, canvasW, canvasH)
            drawPath(
                path = reusablePath,
                color = baseColor,
                style = Stroke(
                    width = baseWidthPx,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Miter
                )
            )
        }

        else -> Unit
    }
}

internal fun DrawScope.drawLaserTrail(
    points: List<NormalizedStrokePoint>,
    style: com.example.domain.pdf.PenToolSettings,
    alpha: Float,
    canvasW: Float,
    canvasH: Float,
    reusablePath: Path
) {
    if (points.isEmpty()) return
    val thickness = style.strokeWidthDp / style.tool.defaultWidthDp.coerceAtLeast(.1f)
    fillSmoothComposePath(reusablePath, points, canvasW, canvasH)

    drawPath(
        path = reusablePath,
        color = Color(style.colorArgb).copy(alpha = 0.28f * alpha * style.opacity),
        style = Stroke(width = 18f * thickness, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawPath(
        path = reusablePath,
        color = Color(style.colorArgb).copy(alpha = 0.65f * alpha * style.opacity),
        style = Stroke(width = 9f * thickness, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawPath(
        path = reusablePath,
        color = Color(0xFFFFEBEE).copy(alpha = 0.95f * alpha * style.opacity),
        style = Stroke(width = 3.5f * thickness, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )

    val tip = points.last()
    val tipCenter = Offset(tip.x * canvasW, tip.y * canvasH)
    drawCircle(
        color = Color(style.colorArgb).copy(alpha = 0.45f * alpha * style.opacity),
        radius = 12f * thickness,
        center = tipCenter
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.98f * alpha * style.opacity),
        radius = 4.5f * thickness,
        center = tipCenter
    )
}

private fun computeAverageTilt(points: List<NormalizedStrokePoint>): Float {
    if (points.isEmpty()) return 0f
    var sum = 0f
    for (i in points.indices) {
        sum += points[i].tilt
    }
    return (sum / points.size).coerceIn(0f, 1f)
}

private fun fillPolylineComposePath(
    path: Path,
    points: List<NormalizedStrokePoint>,
    canvasW: Float,
    canvasH: Float
) {
    path.rewind()
    if (points.isEmpty()) return
    path.moveTo(points[0].x * canvasW, points[0].y * canvasH)
    for (i in 1 until points.size) {
        path.lineTo(points[i].x * canvasW, points[i].y * canvasH)
    }
}

private fun fillSmoothComposePath(
    path: Path,
    points: List<NormalizedStrokePoint>,
    canvasW: Float,
    canvasH: Float
) {
    path.rewind()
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


/** Page-relative measuring guide. No claimed physical centimetres without calibration. */
private fun DrawScope.drawRulerGuide(start: NormalizedStrokePoint, end: NormalizedStrokePoint, w: Float, h: Float) {
    val a = Offset(start.x * w, start.y * h)
    val b = Offset(end.x * w, end.y * h)
    val dx = b.x - a.x
    val dy = b.y - a.y
    val len = hypot(dx, dy)
    if (len < 24f) return
    val normal = Offset(-dy / len, dx / len)
    val offset = normal * 18.dp.toPx()
    val color = Color(0xFF3F6475)
    drawLine(color.copy(alpha = .24f), a + offset, b + offset, 18.dp.toPx(), StrokeCap.Round)
    drawLine(color, a + offset, b + offset, 1.dp.toPx())
    val count = (len / 12.dp.toPx()).toInt().coerceIn(2, 100)
    for (i in 0..count) {
        val f = i.toFloat() / count
        val at = a + Offset(dx * f, dy * f) + offset
        drawLine(color, at, at + normal * (if (i % 5 == 0) 8.dp.toPx() else 4.dp.toPx()), 1.dp.toPx())
    }
    val degrees = kotlin.math.atan2(dy, dx) * 180f / kotlin.math.PI
    val label = "${kotlin.math.abs(degrees).toInt()}° · ${(len / w * 100f).toInt()}% W"
    drawIntoCanvas { canvas ->
        val paint = SHARED_TEXT_NOTE_PAINT
        paint.reset(); paint.isAntiAlias = true; paint.textSize = 11.dp.toPx(); paint.color = android.graphics.Color.rgb(33, 75, 90)
        val pos = a + Offset(dx * .5f, dy * .5f) + normal * 34.dp.toPx()
        canvas.nativeCanvas.drawText(label, (pos.x - paint.measureText(label) / 2).coerceIn(0f, (w - paint.measureText(label)).coerceAtLeast(0f)),
            pos.y.coerceIn(paint.textSize.coerceAtMost(h), h), paint)
    }
}
