package com.example.data.local

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Bitmap
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.util.Matrix
import com.example.domain.pdf.FreehandInkEngine
import com.example.domain.pdf.InkSmoothingLevel
import com.example.domain.pdf.NormalizedStrokePoint
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfPageAnnotation
import com.example.domain.pdf.isReaderMetadata
import com.example.domain.pdf.isInkLayerDefinition
import com.example.domain.pdf.validCustomLayerId
import com.example.domain.pdf.PdfPageRenderer
import com.example.domain.pdf.PenToolSettings
import com.example.domain.pdf.drawStickyNoteOnAndroidCanvas
import com.example.domain.pdf.drawTextNoteOnAndroidCanvas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.max
import kotlin.math.min

sealed class UndoableAnnotationCommand {
    data class ChangeOrder(val before: PdfFileEntity, val after: PdfFileEntity, val from: Int, val to: Int?,
        val snapshot: PageEditSnapshot) : UndoableAnnotationCommand()
    data class InsertPage(val before: PdfFileEntity, val after: PdfFileEntity, val at: Int) : UndoableAnnotationCommand()
    data class AddAnnotation(val annotation: PdfPageAnnotation) : UndoableAnnotationCommand()
    data class DeleteAnnotations(val deletedAnnotations: List<PdfPageAnnotation>) : UndoableAnnotationCommand()
    data class ReplaceAnnotations(
        val oldAnnotations: List<PdfPageAnnotation>,
        val newAnnotations: List<PdfPageAnnotation>
    ) : UndoableAnnotationCommand()
}

data class AnnotationHistoryState(
    val canUndo: Boolean = false,
    val canRedo: Boolean = false
)

class PdfAnnotationRepository(
    private val context: Context,
    private val localDao: StudyLocalDao,
    private val pdfPageRenderer: PdfPageRenderer
) {
    private val prefs by lazy {
        context.getSharedPreferences("scholar_pdf_pen_settings", Context.MODE_PRIVATE)
    }

    private val historyMutex = Mutex()
    private val undoStackByFile = mutableMapOf<String, ArrayDeque<UndoableAnnotationCommand>>()
    private val redoStackByFile = mutableMapOf<String, ArrayDeque<UndoableAnnotationCommand>>()

    private val _historyStateByFile = MutableStateFlow<Map<String, AnnotationHistoryState>>(emptyMap())
    val historyStateByFile: StateFlow<Map<String, AnnotationHistoryState>> = _historyStateByFile.asStateFlow()

    private val _toolSettings = MutableStateFlow<Map<PdfAnnotationTool, PenToolSettings>>(loadSavedToolSettings())
    val toolSettings: StateFlow<Map<PdfAnnotationTool, PenToolSettings>> = _toolSettings.asStateFlow()

    // Rank lives only on layer metadata. Stable sorting preserves stroke order within each layer.
    private fun stack(items: List<PdfPageAnnotation>): List<PdfPageAnnotation> {
        val definitions = items.filter { it.isInkLayerDefinition }
        if (definitions.isEmpty()) return items
        val ranks = definitions.sortedBy { it.textOverlay.removePrefix("order:").toIntOrNull() ?: Int.MAX_VALUE }
            .mapIndexed { index, layer -> layer.id to index }.toMap()
        return items.sortedBy { ranks[if (it.isInkLayerDefinition) it.id else it.customLayerId] ?: -1 }
    }

    fun observeAnnotationsForFile(pdfFileId: String): Flow<List<PdfPageAnnotation>> {
        return localDao.observeAnnotationsForFile(pdfFileId)
            .map { entities -> stack(entities.mapNotNull { it.toDomainModel() }) }
            .flowOn(Dispatchers.Default)
    }

    suspend fun getAnnotationsForFile(pdfFileId: String): List<PdfPageAnnotation> {
        return withContext(Dispatchers.IO) {
            stack(localDao.getAnnotationsForFile(pdfFileId).mapNotNull { it.toDomainModel() })
        }
    }

    suspend fun getAnnotationsForPage(pdfFileId: String, pageNumber: Int): List<PdfPageAnnotation> {
        return withContext(Dispatchers.IO) {
            localDao.getAnnotationsForPage(pdfFileId, pageNumber).mapNotNull { it.toDomainModel() }
        }
    }

    fun getSettingsForTool(tool: PdfAnnotationTool): PenToolSettings {
        return _toolSettings.value[tool] ?: PenToolSettings.defaultFor(tool)
    }

    fun updateToolSettings(settings: PenToolSettings) {
        val updated = _toolSettings.value.toMutableMap().apply {
            put(settings.tool, settings)
        }
        _toolSettings.value = updated
        saveToolSettingsToPrefs(settings)
    }

    suspend fun addAnnotation(annotation: PdfPageAnnotation, recordUndo: Boolean = true) {
        if (annotation.tool == PdfAnnotationTool.LASER_POINTER) {
            // Laser pointer strokes are strictly temporary and never persisted.
            return
        }
        editHistory {
            localDao.upsertAnnotation(annotation.toEntity())
            if (recordUndo) {
                pushUndoCommand(
                    pdfFileId = annotation.pdfFileId,
                    command = UndoableAnnotationCommand.AddAnnotation(annotation)
                )
            }
        }
    }

    suspend fun updateAnnotation(annotation: PdfPageAnnotation, recordUndo: Boolean = true) {
        if (annotation.tool == PdfAnnotationTool.LASER_POINTER) return
        editHistory {
            val previous = localDao.getAnnotationById(annotation.id)?.toDomainModel()
            val updated = annotation.copy(updatedAtMillis = System.currentTimeMillis())
            localDao.upsertAnnotation(updated.toEntity())
            if (recordUndo) {
                val cmd = if (previous != null) {
                    UndoableAnnotationCommand.ReplaceAnnotations(
                        oldAnnotations = listOf(previous),
                        newAnnotations = listOf(updated)
                    )
                } else {
                    UndoableAnnotationCommand.AddAnnotation(updated)
                }
                pushUndoCommand(pdfFileId = updated.pdfFileId, command = cmd)
            }
        }
    }

    suspend fun deleteAnnotations(
        pdfFileId: String,
        annotations: List<PdfPageAnnotation>,
        recordUndo: Boolean = true
    ) {
        if (annotations.isEmpty()) return
        editHistory {
            localDao.deleteAnnotationsByIds(annotations.map { it.id })
            if (recordUndo) {
                pushUndoCommand(
                    pdfFileId = pdfFileId,
                    command = UndoableAnnotationCommand.DeleteAnnotations(annotations)
                )
            }
        }
    }

    suspend fun replaceAnnotations(
        pdfFileId: String,
        oldAnnotations: List<PdfPageAnnotation>,
        newAnnotations: List<PdfPageAnnotation>,
        recordUndo: Boolean = true
    ) {
        if (oldAnnotations.isEmpty() && newAnnotations.isEmpty()) return
        editHistory {
            localDao.replaceAnnotationRows(oldAnnotations.map { it.id }, newAnnotations.map { it.toEntity() })
            if (recordUndo) {
                pushUndoCommand(
                    pdfFileId = pdfFileId,
                    command = UndoableAnnotationCommand.ReplaceAnnotations(
                        oldAnnotations = oldAnnotations,
                        newAnnotations = newAnnotations
                    )
                )
            }
        }
    }

    /** Late recognition must never resurrect undo/eraser edits or overwrite moved ink. */
    suspend fun refineUnchangedInk(old: List<PdfPageAnnotation>, updated: List<PdfPageAnnotation>): Boolean =
        editHistory {
            if (old.isEmpty() || old.size != updated.size || old.map { it.id } != updated.map { it.id }) return@editHistory false
            val fileId = old.first().pdfFileId
            if (old.any { it.pdfFileId != fileId || it.tool !in PdfAnnotationTool.PEN_FAMILY || it.isReaderMetadata }) return@editHistory false
            if (old.zip(updated).any { (a,b) -> a.copy(points = b.points, updatedAtMillis = b.updatedAtMillis) != b }) return@editHistory false
            if (old.any { localDao.getAnnotationById(it.id)?.toDomainModel() != it }) return@editHistory false
            localDao.replaceAnnotationRows(old.map { it.id }, updated.map { it.toEntity() })
            pushUndoCommand(fileId, UndoableAnnotationCommand.ReplaceAnnotations(old, updated))
            true
        }

    suspend fun clearPageAnnotations(pdfFileId: String, pageNumber: Int) {
        editHistory {
            val existing = getAnnotationsForPage(pdfFileId, pageNumber).filterNot { it.isReaderMetadata }
            if (existing.isEmpty()) return@editHistory
            localDao.deleteAnnotationsByIds(existing.map { it.id })
            pushUndoCommand(
                pdfFileId = pdfFileId,
                command = UndoableAnnotationCommand.DeleteAnnotations(existing)
            )
        }
    }

    private suspend fun <T> editHistory(action: suspend () -> T): T =
        historyMutex.withLock { withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { action() } }

    internal suspend fun insertPage(before: PdfFileEntity, path: String, bytes: Long, hash: String, at: Int) =
        editHistory {
            val after = before.copy(localPath = path, fileSizeBytes = bytes, contentHash = hash, pageCount = before.pageCount + 1)
            if (!localDao.commitAppendedPdf(before, path, bytes, hash, at)) return@editHistory false
            pushUndoCommand(before.id, UndoableAnnotationCommand.InsertPage(before, after, at))
            true
        }

    internal suspend fun reorderPages(before: PdfFileEntity, after: PdfFileEntity, from: Int, to: Int?) =
        editHistory {
            val snapshot = localDao.changePageOrder(before, after, from, to)
            pushUndoCommand(before.id, UndoableAnnotationCommand.ChangeOrder(before, after, from, to, snapshot))
        }

    suspend fun undo(pdfFileId: String): Boolean = replay(pdfFileId, false)
    suspend fun redo(pdfFileId: String): Boolean = replay(pdfFileId, true)

    private suspend fun replay(id: String, forward: Boolean): Boolean = editHistory {
        val from = (if (forward) redoStackByFile else undoStackByFile)[id] ?: return@editHistory false
        val cmd = from.lastOrNull() ?: return@editHistory false
        when (cmd) {
            is UndoableAnnotationCommand.ChangeOrder -> {
                val target = if (forward) cmd.after else cmd.before
                val file = PdfStorageManager.resolveLocalPdfFile(context, target) ?: return@editHistory false
                if (!file.isFile || file.length() != target.fileSizeBytes) return@editHistory false
                localDao.changePageOrder(cmd.before, cmd.after, cmd.from, cmd.to, if (forward) null else cmd.snapshot)
            }
            is UndoableAnnotationCommand.InsertPage -> {
                val target = if (forward) cmd.after else cmd.before
                val file = PdfStorageManager.resolveLocalPdfFile(context, target) ?: return@editHistory false
                if (!file.isFile || file.length() != target.fileSizeBytes) return@editHistory false
                val ok = if (forward) localDao.commitAppendedPdf(cmd.before, target.localPath,
                    target.fileSizeBytes, target.contentHash, cmd.at)
                else localDao.undoPageInsertion(cmd.before, cmd.after, cmd.at)
                if (!ok) return@editHistory false
            }
            is UndoableAnnotationCommand.AddAnnotation -> if (forward) localDao.upsertAnnotation(cmd.annotation.toEntity())
                else localDao.deleteAnnotationById(cmd.annotation.id)
            is UndoableAnnotationCommand.DeleteAnnotations -> if (forward)
                localDao.deleteAnnotationsByIds(cmd.deletedAnnotations.map { it.id })
                else localDao.upsertAnnotations(cmd.deletedAnnotations.map { it.toEntity() })
            is UndoableAnnotationCommand.ReplaceAnnotations -> {
                val remove = if (forward) cmd.oldAnnotations else cmd.newAnnotations
                val restore = if (forward) cmd.newAnnotations else cmd.oldAnnotations
                localDao.replaceAnnotationRows(remove.map { it.id }, restore.map { it.toEntity() })
            }
        }
        from.removeLast()
        (if (forward) undoStackByFile else redoStackByFile).getOrPut(id) { ArrayDeque() }.addLast(cmd)
        refreshHistoryStateLocked(id)
        true
    }

    /**
     * Exports a new PDF file containing all pages of the original PDF with user annotations
     * rendered cleanly at high resolution onto each page without modifying the original file.
     */
    suspend fun exportAnnotatedPdf(
        sourcePdfFile: File,
        pdfFileId: String,
        originalFileName: String
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(sourcePdfFile.exists()) { "ملف PDF الأصلي غير موجود" }
            val notes = getAnnotationsForFile(pdfFileId).groupBy { it.pageNumber }
            val exportDir = File(context.cacheDir, "exported_annotated_pdfs").apply { mkdirs() }
            val outFile = File.createTempFile("annotated-", ".pdf", exportDir)
            try {
                PDDocument.load(sourcePdfFile).use { document ->
                    require(document.numberOfPages > 0)
                    for ((number, annotations) in notes) {
                        currentCoroutineContext().ensureActive()
                        if (number !in 1..document.numberOfPages || annotations.isEmpty()) continue
                        val page = document.getPage(number - 1)
                        val crop = page.cropBox
                        val rotation = ((page.rotation % 360) + 360) % 360
                        val rotated = rotation == 90 || rotation == 270
                        val w = if (rotated) crop.height else crop.width
                        val h = if (rotated) crop.width else crop.height
                        require(w > 0 && h > 0)
                        // Expand only pages with actual side ink, preserving the original PDF text and vectors.
                        val sideInk = annotations.filterNot { it.isReaderMetadata }.flatMap { it.points }
                        val left = if (sideInk.any { it.x < 0f }) com.example.domain.pdf.PdfInkWorkspace.SIDE * w else 0f
                        val right = if (sideInk.any { it.x > 1f }) com.example.domain.pdf.PdfInkWorkspace.SIDE * w else 0f
                        val expanded = left > 0f || right > 0f
                        val expandedW = w + left + right
                        val scale = 2400f / max(expandedW, h)
                        val bitmap = Bitmap.createBitmap((expandedW * scale).toInt().coerceAtLeast(1),
                            (h * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                        try {
                            val canvas = Canvas(bitmap)
                            canvas.translate(left * scale, 0f)
                            drawAnnotationsOnAndroidCanvas(canvas, annotations, w * scale, h * scale)
                            if (expanded) {
                                val x = crop.lowerLeftX
                                val y = crop.lowerLeftY
                                val (dx, dy, dw, dh) = when (rotation) {
                                    90 -> floatArrayOf(0f, -left, 0f, left + right)
                                    180 -> floatArrayOf(-right, 0f, left + right, 0f)
                                    270 -> floatArrayOf(0f, -right, 0f, left + right)
                                    else -> floatArrayOf(-left, 0f, left + right, 0f)
                                }
                                // Hide any original content that was outside the original crop.
                                PDPageContentStream(document, page, PDPageContentStream.AppendMode.PREPEND, true, false).use { stream ->
                                    stream.saveGraphicsState()
                                    stream.addRect(x, y, crop.width, crop.height)
                                    stream.clip()
                                }
                                val newCrop = PDRectangle(x + dx, y + dy, crop.width + dw, crop.height + dh)
                                val media = page.mediaBox
                                val mx = min(media.lowerLeftX, newCrop.lowerLeftX)
                                val my = min(media.lowerLeftY, newCrop.lowerLeftY)
                                page.mediaBox = PDRectangle(mx, my, max(media.upperRightX, newCrop.upperRightX) - mx,
                                    max(media.upperRightY, newCrop.upperRightY) - my)
                                page.cropBox = newCrop
                            }
                            val image = LosslessFactory.createFromImage(document, bitmap)
                            val x = crop.lowerLeftX
                            val y = crop.lowerLeftY
                            PDPageContentStream(document, page, PDPageContentStream.AppendMode.APPEND, true, !expanded).use { stream ->
                                if (expanded) stream.restoreGraphicsState()
                                stream.transform(when (rotation) {
                                    90 -> Matrix(0f, 1f, -1f, 0f, x + crop.width, y)
                                    180 -> Matrix(-1f, 0f, 0f, -1f, x + crop.width, y + crop.height)
                                    270 -> Matrix(0f, -1f, 1f, 0f, x, y + crop.height)
                                    else -> Matrix(1f, 0f, 0f, 1f, x, y)
                                })
                                stream.drawImage(image, -left, 0f, expandedW, h)
                            }
                        } finally { bitmap.recycle() }
                    }
                    document.save(outFile)
                }
                // Preserve the original content, text layer and vector quality.
                outFile
            } catch (failure: Throwable) {
                outFile.delete()
                throw failure
            }
        }
    }

    private fun drawAnnotationsOnAndroidCanvas(
        canvas: Canvas,
        annotations: List<PdfPageAnnotation>,
        widthPx: Float,
        heightPx: Float
    ) {
        val baseDim = min(widthPx, heightPx).coerceAtLeast(1f)
        for (annotation in annotations) {
            val pts = annotation.points
            if (pts.isEmpty()) continue

            if (com.example.domain.pdf.drawInlineImage(canvas, annotation, widthPx, heightPx)) continue
            if (com.example.domain.pdf.drawPattern(canvas, annotation, pts, widthPx, heightPx)) continue
            val rawArgb = annotation.colorArgb.toInt()
            val effectiveAlpha = (annotation.opacity.coerceIn(0.08f, 1f) * 255f).toInt().coerceIn(15, 255)
            val colorWithAlpha = Color.argb(
                effectiveAlpha,
                Color.red(rawArgb),
                Color.green(rawArgb),
                Color.blue(rawArgb)
            )

            val strokePx = (annotation.strokeWidthNormalized * baseDim).coerceIn(1.5f, 80f)

            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colorWithAlpha
                style = Paint.Style.STROKE
                strokeWidth = strokePx
                strokeJoin = when (annotation.tool) {
                    PdfAnnotationTool.SHAPE_TOOL -> Paint.Join.MITER
                    PdfAnnotationTool.HIGHLIGHTER, PdfAnnotationTool.MARKER -> Paint.Join.BEVEL
                    else -> Paint.Join.ROUND
                }
                strokeCap = when (annotation.tool) {
                    PdfAnnotationTool.HIGHLIGHTER -> Paint.Cap.BUTT
                    PdfAnnotationTool.MARKER -> Paint.Cap.SQUARE
                    else -> Paint.Cap.ROUND
                }
                if (annotation.tool == PdfAnnotationTool.HIGHLIGHTER && !annotation.isUnderlineMarkup) {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DARKEN)
                }
            }

            if (annotation.isStickyNote) {
                drawStickyNoteOnAndroidCanvas(
                    canvas = canvas,
                    title = annotation.noteTitle,
                    text = annotation.textOverlay.ifBlank { annotation.anchoredText },
                    bounds = annotation.boundingBox,
                    colorArgb = rawArgb,
                    canvasW = widthPx,
                    canvasH = heightPx,
                    paint = paint
                )
                continue
            }

            if (annotation.textOverlay.isNotBlank()) {
                drawTextNoteOnAndroidCanvas(
                    style = annotation.noteTitle,
                    canvas = canvas,
                    text = annotation.textOverlay,
                    anchor = pts.first(),
                    colorArgb = rawArgb,
                    canvasW = widthPx,
                    canvasH = heightPx,
                    paint = paint
                )
                continue
            }

            if (annotation.isMultiSegmentLineMarkup) {
                if (annotation.isAnchoredHighlightMarkup) {
                    paint.alpha = (annotation.opacity.coerceIn(0.16f, 0.45f) * 255f).toInt().coerceIn(30, 140)
                    paint.strokeWidth = (annotation.strokeWidthNormalized * heightPx).coerceIn(10f, 64f)
                    paint.strokeCap = Paint.Cap.BUTT
                    paint.strokeJoin = Paint.Join.BEVEL
                    paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DARKEN)
                    var i = 0
                    while (i + 1 < pts.size) {
                        val p0 = pts[i]
                        val p1 = pts[i + 1]
                        val y = ((p0.y + p1.y) * 0.5f) * heightPx
                        canvas.drawLine(p0.x * widthPx, y, p1.x * widthPx, y, paint)
                        i += 2
                    }
                    paint.xfermode = null
                } else {
                    paint.alpha = 235
                    paint.strokeWidth = max(2.5f, strokePx * 0.45f)
                    var i = 0
                    while (i + 1 < pts.size) {
                        val p0 = pts[i]
                        val p1 = pts[i + 1]
                        val y = ((p0.y + p1.y) * 0.5f) * heightPx
                        canvas.drawLine(p0.x * widthPx, y, p1.x * widthPx, y, paint)
                        i += 2
                    }
                }
                continue
            }

            val isDot = pts.size == 1 || (pts.size <= 6 && kotlin.math.hypot(
                (pts.maxOf { it.x } - pts.minOf { it.x }) * widthPx,
                (pts.maxOf { it.y } - pts.minOf { it.y }) * heightPx
            ) <= 2.6f)
            if (isDot) {
                val pt = pts.first()
                val dotPaint = Paint(paint).apply { style = Paint.Style.FILL }
                val dotRadius = max(strokePx * 0.58f, 2.5f)
                canvas.drawCircle(pt.x * widthPx, pt.y * heightPx, dotRadius, dotPaint)
                continue
            }

            when (annotation.tool) {
                PdfAnnotationTool.FOUNTAIN_PEN,
                PdfAnnotationTool.BRUSH_PEN,
                PdfAnnotationTool.STANDARD_PEN,
                PdfAnnotationTool.BALLPOINT_PEN,
                PdfAnnotationTool.TECHNICAL_PEN -> {
                    var tiltSum = 0f
                    for (p in pts) tiltSum += p.tilt
                    val avgTilt = (tiltSum / pts.size.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val opts = FreehandInkEngine.optionsForTool(
                        tool = annotation.tool,
                        baseWidthPx = strokePx,
                        pressureSensitive = annotation.pressureSensitive,
                        smoothingLevel = InkSmoothingLevel.MEDIUM,
                        hasRealHardwarePressure = FreehandInkEngine.hasRealPressureVariation(pts),
                        avgTilt = avgTilt,
                        isComplete = true
                    )
                    val outline = FreehandInkEngine.getStrokeOutline(pts, widthPx, heightPx, opts)
                    val outlinePath = Path()
                    if (FreehandInkEngine.fillAndroidOutlinePath(outlinePath, outline)) {
                        paint.style = Paint.Style.FILL
                        canvas.drawPath(outlinePath, paint)
                    }
                }
                PdfAnnotationTool.SHAPE_TOOL -> {
                    val path = Path()
                    path.moveTo(pts[0].x * widthPx, pts[0].y * heightPx)
                    for (i in 1 until pts.size) {
                        path.lineTo(pts[i].x * widthPx, pts[i].y * heightPx)
                    }
                    canvas.drawPath(path, paint)
                }
                else -> {
                    var tiltSum = 0f
                    for (p in pts) tiltSum += p.tilt
                    val avgTilt = (tiltSum / pts.size.coerceAtLeast(1)).coerceIn(0f, 1f)
                    if (annotation.tool == PdfAnnotationTool.PENCIL && avgTilt > 0.15f) {
                        paint.strokeWidth = (strokePx * (1f + avgTilt * 1.2f)).coerceIn(1.5f, 70f)
                    } else if (annotation.tool == PdfAnnotationTool.MARKER) {
                        paint.strokeWidth = max(strokePx * (1f + avgTilt * 0.4f), 6f)
                    }
                    val path = Path()
                    path.moveTo(pts[0].x * widthPx, pts[0].y * heightPx)
                    for (i in 1 until pts.size) {
                        val prev = pts[i - 1]
                        val curr = pts[i]
                        val midX = (prev.x + curr.x) * 0.5f * widthPx
                        val midY = (prev.y + curr.y) * 0.5f * heightPx
                        path.quadTo(prev.x * widthPx, prev.y * heightPx, midX, midY)
                    }
                    val last = pts.last()
                    path.lineTo(last.x * widthPx, last.y * heightPx)
                    canvas.drawPath(path, paint)
                }
            }
        }
    }

    private fun pushUndoCommand(pdfFileId: String, command: UndoableAnnotationCommand) {
        val undoStack = undoStackByFile.getOrPut(pdfFileId) { ArrayDeque() }
        undoStack.addLast(command)
        while (undoStack.size > 50) {
            undoStack.removeFirst()
        }
        redoStackByFile[pdfFileId]?.clear()
        refreshHistoryStateLocked(pdfFileId)
    }

    private fun refreshHistoryStateLocked(pdfFileId: String) {
        val canUndo = undoStackByFile[pdfFileId]?.isNotEmpty() == true
        val canRedo = redoStackByFile[pdfFileId]?.isNotEmpty() == true
        val current = _historyStateByFile.value.toMutableMap()
        current[pdfFileId] = AnnotationHistoryState(canUndo = canUndo, canRedo = canRedo)
        _historyStateByFile.value = current
    }

    private fun loadSavedToolSettings(): Map<PdfAnnotationTool, PenToolSettings> {
        val result = mutableMapOf<PdfAnnotationTool, PenToolSettings>()
        for (tool in PdfAnnotationTool.entries) {
            val def = PenToolSettings.defaultFor(tool)
            val raw = prefs.getString("tool_${tool.name}", null)
            if (raw.isNullOrBlank()) {
                result[tool] = def
            } else {
                val parsed = runCatching {
                    val obj = JSONObject(raw)
                    if (!obj.has("tool")) obj.put("tool", tool.name)
                    PenToolSettings.fromJsonObject(obj)
                }.getOrDefault(def)
                result[tool] = parsed
            }
        }
        return result
    }

    private fun saveToolSettingsToPrefs(settings: PenToolSettings) {
        runCatching {
            prefs.edit().putString("tool_${settings.tool.name}", settings.toJsonObject().toString()).apply()
        }
    }

    companion object {
        fun encodePointsToJson(points: List<NormalizedStrokePoint>, customLayerId: String = "", ink: PdfPageAnnotation? = null): String {
            val arr = JSONArray()
            val layer = validCustomLayerId(customLayerId)
            for ((index, pt) in points.withIndex()) {
                val item = JSONArray()
                item.put((pt.x * 10000f).toInt() / 10000.0)
                item.put((pt.y * 10000f).toInt() / 10000.0)
                item.put((pt.pressure * 100f).toInt() / 100.0)
                if (pt.tilt > 0.01f || index == 0 && layer.isNotBlank()) {
                    item.put((pt.tilt * 100f).toInt() / 100.0)
                }
                if (index == 0 && layer.isNotBlank()) item.put(layer)
                if (index == 0 && ink != null && (ink.pattern != com.example.domain.pdf.InkPattern.SOLID || ink.pressureSensitive != ink.tool.supportsPressure)) {
                    if (item.length() == 3) item.put(pt.tilt.toDouble())
                    if (item.length() == 4) item.put(layer)
                    item.put(ink.pattern.name).put(ink.dashLength.toDouble()).put(ink.dashGap.toDouble()).put(ink.pressureSensitive)
                }
                arr.put(item)
            }
            return arr.toString()
        }

        fun decodeCustomLayerId(json: String): String {
            if (!json.contains("layer_")) return ""
            return runCatching {
                validCustomLayerId(JSONArray(json).optJSONArray(0)?.optString(4).orEmpty())
            }.getOrDefault("")
        }

        fun decodePointsFromJson(json: String): List<NormalizedStrokePoint> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                val list = ArrayList<NormalizedStrokePoint>(arr.length())
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONArray(i)
                    if (item != null && item.length() >= 2) {
                        val x = com.example.domain.pdf.PdfInkWorkspace.clampX(item.optDouble(0, 0.0).toFloat())
                        val y = item.optDouble(1, 0.0).toFloat().coerceIn(0f, 1f)
                        val p = item.optDouble(2, 1.0).toFloat().coerceIn(0.15f, 1.6f)
                        val t = item.optDouble(3, 0.0).toFloat().coerceIn(0f, 1f)
                        list.add(NormalizedStrokePoint(x = x, y = y, pressure = p, tilt = t))
                    } else {
                        val obj = arr.optJSONObject(i) ?: continue
                        val x = com.example.domain.pdf.PdfInkWorkspace.clampX(obj.optDouble("x", 0.0).toFloat())
                        val y = obj.optDouble("y", 0.0).toFloat().coerceIn(0f, 1f)
                        val p = obj.optDouble("p", 1.0).toFloat().coerceIn(0.15f, 1.6f)
                        val t = obj.optDouble("t", 0.0).toFloat().coerceIn(0f, 1f)
                        list.add(NormalizedStrokePoint(x = x, y = y, pressure = p, tilt = t))
                    }
                }
                list
            }.getOrDefault(emptyList())
        }
    }
}

fun PdfPageAnnotation.toEntity(): PdfAnnotationEntity {
    return PdfAnnotationEntity(
        id = id,
        subjectId = subjectId,
        pdfFileId = pdfFileId,
        pageNumber = pageNumber,
        toolType = tool.name,
        colorArgb = colorArgb,
        strokeWidthNorm = strokeWidthNormalized,
        opacity = opacity,
        pointsJson = PdfAnnotationRepository.encodePointsToJson(points, customLayerId, this),
        isUnderlineMarkup = isUnderlineMarkup,
        isStrikethroughMarkup = isStrikethroughMarkup,
        isStickyNote = isStickyNote,
        noteTitle = noteTitle,
        anchoredText = anchoredText,
        textSnippet = textOverlay,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )
}

fun PdfAnnotationEntity.toDomainModel(): PdfPageAnnotation? {
    val parsedTool = runCatching { PdfAnnotationTool.valueOf(toolType) }.getOrNull() ?: return null
    val pts = PdfAnnotationRepository.decodePointsFromJson(pointsJson)
    val style = if (pointsJson.contains("true") || pointsJson.contains("false"))
        runCatching { JSONArray(pointsJson).optJSONArray(0) }.getOrNull() else null
    val result = PdfPageAnnotation(
        id = id,
        subjectId = subjectId,
        pdfFileId = pdfFileId,
        pageNumber = pageNumber,
        tool = parsedTool,
        colorArgb = colorArgb,
        strokeWidthNormalized = strokeWidthNorm,
        opacity = opacity,
        pressureSensitive = style?.optBoolean(8, parsedTool.supportsPressure) ?: parsedTool.supportsPressure,
        pattern = com.example.domain.pdf.InkPattern.entries.firstOrNull { it.name == style?.optString(5) } ?: com.example.domain.pdf.InkPattern.SOLID,
        dashLength = style?.optDouble(6,4.0)?.toFloat()?.coerceIn(1f,12f) ?: 4f,
        dashGap = style?.optDouble(7,3.0)?.toFloat()?.coerceIn(1f,12f) ?: 3f,
        points = pts,
        isUnderlineMarkup = isUnderlineMarkup,
        isStrikethroughMarkup = isStrikethroughMarkup,
        isStickyNote = isStickyNote,
        noteTitle = noteTitle,
        anchoredText = anchoredText,
        textOverlay = textSnippet,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis,
        customLayerId = PdfAnnotationRepository.decodeCustomLayerId(pointsJson)
    )
    // Empty ink is malformed, but page metadata intentionally has no points.
    return result.takeIf { pts.isNotEmpty() || textSnippet.isNotBlank() || isStickyNote || it.isReaderMetadata }
}
