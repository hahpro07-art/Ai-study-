package com.example.domain.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min

/**
 * Paper templates available when creating a Notebook, QuickNote, or Whiteboard PDF.
 */
enum class NotebookPaperTemplate(
    val titleAr: String,
    val titleEn: String
) {
    BLANK("ورق فارغ", "Blank"),
    RULED("ورق مسطّر", "Ruled / Lined"),
    GRID("مربعات (شبكة)", "Grid"),
    DOTTED("ورق منقّط", "Dotted"),
    CORNELL("نظام كورنيل", "Cornell Notes"),
    ENGINEERING("شبكة هندسية", "Engineering Grid"),
    ISOMETRIC("شبكة متساوية القياس", "Isometric Grid"),
    WIDE_RULED("سطور واسعة", "Wide Ruled");
}

/**
 * Paper background tints for comfortable long-duration tablet reading and writing.
 */
enum class NotebookPaperColor(
    val titleAr: String,
    val titleEn: String,
    val bgColorInt: Int,
    val lineColorInt: Int,
    val accentLineColorInt: Int
) {
    WHITE(
        titleAr = "أبيض نقي",
        titleEn = "Crisp White",
        bgColorInt = Color.rgb(255, 255, 255),
        lineColorInt = Color.rgb(214, 222, 234),
        accentLineColorInt = Color.rgb(235, 165, 165)
    ),
    WARM_CREAM(
        titleAr = "كريمي دافئ",
        titleEn = "Warm Cream",
        bgColorInt = Color.rgb(252, 248, 236),
        lineColorInt = Color.rgb(218, 209, 188),
        accentLineColorInt = Color.rgb(219, 152, 138)
    ),
    SOFT_DARK(
        titleAr = "داكن مريح للعين",
        titleEn = "Soft Dark",
        bgColorInt = Color.rgb(28, 32, 40),
        lineColorInt = Color.rgb(58, 66, 82),
        accentLineColorInt = Color.rgb(112, 86, 128)
    );
}

/**
 * Generates genuine, standards-compliant native PDF files on disk using [android.graphics.pdf.PdfDocument]
 * for QuickNotes, Whiteboards, Multi-Page Study Notebooks, and Multi-Image PDFs.
 *
 * Because every created document is a real PDF, ScholarAI's 120Hz direct-on-PDF pen engine,
 * pinch zoom, beautification, AI OCR, AI Tutor explanations, and annotated PDF export all work
 * seamlessly with zero special-case hacks.
 */
object NotebookPdfGenerator {

    // Standard A4 at 72pt/inch (crisp vector rendering at any zoom via PdfRenderer)
    private const val A4_WIDTH_PT = 595
    private const val A4_HEIGHT_PT = 842

    // Wide canvas whiteboard ratio (16:10 spacious tablet board)
    private const val WHITEBOARD_WIDTH_PT = 1280
    private const val WHITEBOARD_HEIGHT_PT = 820

    suspend fun createQuickNotePdf(
        targetFile: File,
        template: NotebookPaperTemplate = NotebookPaperTemplate.DOTTED,
        paperColor: NotebookPaperColor = NotebookPaperColor.WHITE
    ): Int = createNotebookPdf(
        targetFile = targetFile,
        template = template,
        paperColor = paperColor,
        pageCount = 1,
        pageWidthPt = A4_WIDTH_PT,
        pageHeightPt = A4_HEIGHT_PT
    )

    suspend fun createWhiteboardPdf(
        targetFile: File,
        template: NotebookPaperTemplate = NotebookPaperTemplate.DOTTED,
        paperColor: NotebookPaperColor = NotebookPaperColor.WHITE,
        pageCount: Int = 1
    ): Int = createNotebookPdf(
        targetFile = targetFile,
        template = template,
        paperColor = paperColor,
        pageCount = pageCount.coerceIn(1, 20),
        pageWidthPt = WHITEBOARD_WIDTH_PT,
        pageHeightPt = WHITEBOARD_HEIGHT_PT
    )

    suspend fun createNotebookPdf(
        targetFile: File,
        template: NotebookPaperTemplate,
        paperColor: NotebookPaperColor,
        pageCount: Int,
        pageWidthPt: Int = A4_WIDTH_PT,
        pageHeightPt: Int = A4_HEIGHT_PT
    ): Int = withContext(Dispatchers.IO) {
        val safeCount = pageCount.coerceIn(1, 50)
        targetFile.parentFile?.let { if (!it.exists()) it.mkdirs() }

        val pdf = PdfDocument()
        try {
            for (pageNum in 1..safeCount) {
                val info = PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, pageNum).create()
                val page = pdf.startPage(info)
                drawTemplateBackground(
                    canvas = page.canvas,
                    width = pageWidthPt.toFloat(),
                    height = pageHeightPt.toFloat(),
                    template = template,
                    paperColor = paperColor
                )
                pdf.finishPage(page)
            }
            FileOutputStream(targetFile).use { out ->
                pdf.writeTo(out)
                out.flush()
            }
            safeCount
        } finally {
            pdf.close()
        }
    }

    /**
     * Converts 1 or more picked photos (from the zero-permission Android Photo Picker) into a
     * crisp multi-page PDF ready for direct pen annotation and Vision OCR.
     */
    suspend fun createPdfFromImageUris(
        context: Context,
        uris: List<Uri>,
        targetFile: File
    ): Int = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext 0
        targetFile.parentFile?.let { if (!it.exists()) it.mkdirs() }

        val pdf = PdfDocument()
        var writtenPages = 0
        try {
            uris.forEach { uri ->
                val bmp = decodeSampledBitmapFromUri(context, uri, maxDimensionPx = 2560) ?: return@forEach
                try {
                    val isLandscape = bmp.width > bmp.height
                    val pageW = if (isLandscape) A4_HEIGHT_PT else A4_WIDTH_PT
                    val pageH = if (isLandscape) A4_WIDTH_PT else A4_HEIGHT_PT

                    val info = PdfDocument.PageInfo.Builder(pageW, pageH, writtenPages + 1).create()
                    val page = pdf.startPage(info)
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)

                    val margin = 18f
                    val availW = pageW - margin * 2f
                    val availH = pageH - margin * 2f
                    val scale = min(availW / bmp.width.toFloat(), availH / bmp.height.toFloat())
                    val drawW = bmp.width * scale
                    val drawH = bmp.height * scale
                    val left = (pageW - drawW) * 0.5f
                    val top = (pageH - drawH) * 0.5f

                    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    canvas.drawBitmap(bmp, null, RectF(left, top, left + drawW, top + drawH), paint)
                    pdf.finishPage(page)
                    writtenPages++
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }

            if (writtenPages > 0) {
                FileOutputStream(targetFile).use { out ->
                    pdf.writeTo(out)
                    out.flush()
                }
            }
            writtenPages
        } finally {
            pdf.close()
        }
    }

    internal fun decodeSampledBitmapFromUri(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int
    ): Bitmap? = runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxDimensionPx || bounds.outHeight / sampleSize > maxDimensionPx) {
            sampleSize *= 2
        }

        val rawBitmap = try {
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        } catch (_: OutOfMemoryError) {
            val fallbackOpts = BitmapFactory.Options().apply {
                inSampleSize = (sampleSize * 2).coerceAtLeast(2)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, fallbackOpts) }
        } ?: return@runCatching null

        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        applyExifOrientation(rawBitmap, orientation)
    }.getOrNull()

    internal fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return runCatching {
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) bitmap.recycle()
            rotated
        }.getOrDefault(bitmap)
    }

    internal fun paperAspect(board: Boolean) = if (board)
        WHITEBOARD_WIDTH_PT.toFloat() / WHITEBOARD_HEIGHT_PT else A4_WIDTH_PT.toFloat() / A4_HEIGHT_PT

    internal fun drawPreview(canvas: Canvas, widthPx: Float, board: Boolean,
        template: NotebookPaperTemplate, paper: NotebookPaperColor) {
        if (widthPx <= 0f) return
        val width = if (board) WHITEBOARD_WIDTH_PT.toFloat() else A4_WIDTH_PT.toFloat()
        val height = if (board) WHITEBOARD_HEIGHT_PT.toFloat() else A4_HEIGHT_PT.toFloat()
        val scale = widthPx / width
        val saved = canvas.save()
        try {
            canvas.scale(scale, scale)
            canvas.clipRect(0f, 0f, width, height)
            drawTemplateBackground(canvas, width, height, template, paper, 1f / scale)
        } finally {
            canvas.restoreToCount(saved)
        }
    }

    private fun drawTemplateBackground(
        canvas: Canvas,
        width: Float,
        height: Float,
        template: NotebookPaperTemplate,
        paperColor: NotebookPaperColor,
        minStroke: Float = 0f
    ) {
        canvas.drawColor(paperColor.bgColorInt)
        if (template == NotebookPaperTemplate.BLANK) return

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = paperColor.lineColorInt
            strokeWidth = maxOf(0.85f, minStroke)
            style = Paint.Style.STROKE
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = paperColor.accentLineColorInt
            strokeWidth = maxOf(1.25f, minStroke * 1.5f)
            style = Paint.Style.STROKE
        }

        when (template) {
            NotebookPaperTemplate.BLANK -> Unit

            NotebookPaperTemplate.RULED -> {
                val topHeader = 64f
                val step = 28f
                val marginX = 36f
                var y = topHeader
                while (y < height - 28f) {
                    canvas.drawLine(marginX, y, width - marginX, y, linePaint)
                    y += step
                }
                // Subtle side margin line
                canvas.drawLine(width - 66f, 0f, width - 66f, height, accentPaint)
            }

            NotebookPaperTemplate.GRID -> {
                val step = 24f
                var x = step
                while (x < width) {
                    canvas.drawLine(x, 0f, x, height, linePaint)
                    x += step
                }
                var y = step
                while (y < height) {
                    canvas.drawLine(0f, y, width, y, linePaint)
                    y += step
                }
            }

            NotebookPaperTemplate.ENGINEERING -> {
                val step = 12f
                var index = 1
                while (index * step < width) {
                    val x = index * step
                    canvas.drawLine(x, 0f, x, height, if (index % 5 == 0) accentPaint else linePaint)
                    index++
                }
                index = 1
                while (index * step < height) {
                    val y = index * step
                    canvas.drawLine(0f, y, width, y, if (index % 5 == 0) accentPaint else linePaint)
                    index++
                }
            }

            NotebookPaperTemplate.ISOMETRIC -> {
                val step = 24f
                val slope = .5773503f
                var y = step
                while (y < height) {
                    canvas.drawLine(0f, y, width, y, linePaint)
                    y += step
                }
                y = -width * slope
                while (y <= height + width * slope) {
                    canvas.drawLine(0f, y, width, y + width * slope, linePaint)
                    canvas.drawLine(0f, y, width, y - width * slope, linePaint)
                    y += step
                }
            }

            NotebookPaperTemplate.WIDE_RULED -> {
                var y = 72f
                while (y < height - 36f) {
                    canvas.drawLine(24f, y, width - 24f, y, linePaint)
                    y += 40f
                }
            }

            NotebookPaperTemplate.DOTTED -> {
                val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = paperColor.lineColorInt
                    style = Paint.Style.FILL
                }
                val step = 24f
                var y = step
                while (y < height - 12f) {
                    var x = step
                    while (x < width - 12f) {
                        canvas.drawCircle(x, y, maxOf(1.35f, minStroke), dotPaint)
                        x += step
                    }
                    y += step
                }
            }

            NotebookPaperTemplate.CORNELL -> {
                val headerY = 78f
                val footerY = height - 128f
                val cueLineX = width * 0.28f

                // Ruled lines in main notes section
                var y = headerY + 28f
                while (y < footerY - 8f) {
                    canvas.drawLine(cueLineX + 12f, y, width - 28f, y, linePaint)
                    y += 26f
                }
                // Summary ruled lines
                var sy = footerY + 28f
                while (sy < height - 20f) {
                    canvas.drawLine(28f, sy, width - 28f, sy, linePaint)
                    sy += 26f
                }
                // Structural Cornell dividers
                canvas.drawLine(24f, headerY, width - 24f, headerY, accentPaint)
                canvas.drawLine(24f, footerY, width - 24f, footerY, accentPaint)
                canvas.drawLine(cueLineX, headerY, cueLineX, footerY, accentPaint)
            }
        }
    }
}
