package com.example.domain.pdf

import com.example.domain.rag.NormalizedPdfRect
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// The on-screen preview and exported PDF must use the same geometry.
internal fun drawTextNoteOnAndroidCanvas(
    canvas: AndroidCanvas,
    text: String,
    anchor: NormalizedStrokePoint,
    colorArgb: Int,
    canvasW: Float,
    canvasH: Float,
    paint: Paint,
    style: String = ""
) {
    val cleanText = text.trim()
    if (cleanText.isEmpty()) return
    val baseDim = min(canvasW, canvasH).coerceAtLeast(1f)
    val parts = style.takeIf { it.startsWith("knowra_text_v1:") }?.split(':')
    val scale = parts?.getOrNull(1)?.toIntOrNull()?.coerceIn(70, 200) ?: 100
    val textSizePx = (baseDim * 0.021f).coerceIn(13f, 28f) * scale / 100f
    val maxBoxWidth = (canvasW * 0.44f).coerceIn(120f, 380f)
    val padH = 0f
    val padV = 0f

    val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(
            245,
            AndroidColor.red(colorArgb),
            AndroidColor.green(colorArgb),
            AndroidColor.blue(colorArgb)
        )
        textSize = textSizePx
        isFakeBoldText = parts?.getOrNull(2) == "true"
    }

    val measuredSingleLine = textPaint.measureText(cleanText)
    val contentW = min(maxBoxWidth - padH * 2f, max(textSizePx * 3f, measuredSingleLine + 4f))
        .roundToInt()
        .coerceAtLeast(48)

    val layout = StaticLayout.Builder.obtain(cleanText, 0, cleanText.length, textPaint, contentW)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setLineSpacing(2f, 1.12f)
        .setIncludePad(false)
        .build()

    val boxW = contentW + padH * 2f
    val boxH = layout.height + padV * 2f
    val left = (anchor.x * canvasW).coerceIn(8f, max(8f, canvasW - boxW - 8f))
    val top = (anchor.y * canvasH).coerceIn(8f, max(8f, canvasH - boxH - 8f))
    // Text is ink on the page. Sticky notes retain their separate badge renderer.
    canvas.save()
    canvas.translate(left + padH, top + padV)
    layout.draw(canvas)
    canvas.restore()
}

/** Fit the whole note, including RTL text and explicit line breaks, without an ellipsis. */
internal fun fitStickyNoteLayout(content: String, color: Int, width: Int, height: Float, preferredSize: Float): StaticLayout {
    fun layout(size: Float): StaticLayout {
        val pen = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; textSize = size }
        return StaticLayout.Builder.obtain(content, 0, content.length, pen, width.coerceAtLeast(1))
            .setIncludePad(false).build()
    }
    var low = .05f
    var high = preferredSize.coerceAtLeast(low)
    val preferred = layout(high)
    if (preferred.height <= height) return preferred
    var best = layout(low)
    repeat(12) {
        val mid = (low + high) / 2f
        val candidate = layout(mid)
        if (candidate.height <= height) { best = candidate; low = mid } else high = mid
    }
    return best
}

private data class StickyLayoutKey(val text: String, val color: Int, val width: Int, val height: Int, val font: Float)
private val stickyLayouts = android.util.LruCache<StickyLayoutKey, StaticLayout>(32)

internal fun drawStickyNoteOnAndroidCanvas(
    canvas: AndroidCanvas, title: String, text: String, bounds: NormalizedPdfRect,
    colorArgb: Int, canvasW: Float, canvasH: Float, paint: Paint
) {
    val width = bounds.width * canvasW
    val height = bounds.height * canvasH
    if (width < 2 || height < 2) return
    canvas.save()
    try {
        canvas.translate(bounds.x * canvasW, bounds.y * canvasH)
        val unit = min(width, height)
        paint.reset()
        paint.isAntiAlias = true
        paint.color = 0x26000000
        canvas.drawRect(.018f*unit, .03f*unit, width+.018f*unit, height+.03f*unit, paint)
        paint.color = colorArgb
        canvas.drawRect(0f, 0f, width, height, paint)
        paint.color = 0xafffffff.toInt()
        canvas.drawRect(0f, height*.105f, width, height, paint)
        val content = listOf(StickyNoteStyle.title(title), text).filter { it.isNotBlank() }.joinToString("\n")
        val pad = unit*.065f
        val key = StickyLayoutKey(content, StickyNoteStyle.textColor(title).toInt(),
            (width - 2 * pad).toInt().coerceAtLeast(1), (height * .78f).toInt().coerceAtLeast(1), unit * .105f)
        val layout = stickyLayouts.get(key) ?: fitStickyNoteLayout(content, key.color, key.width,
            key.height.toFloat(), key.font).also { stickyLayouts.put(key, it) }
        canvas.clipRect(0f,0f,width,height)
        canvas.translate(pad, height*.15f)
        layout.draw(canvas)
    } finally { canvas.restore() }
}

private val inlineImageCache = object : android.util.LruCache<String, android.graphics.Bitmap>(8 * 1024 * 1024) {
    override fun sizeOf(key: String, value: android.graphics.Bitmap) = value.allocationByteCount
}

internal fun createInlineImageAnnotation(subjectId: String, documentId: String, page: Int, jpeg: ByteArray,
    aspect: Float, anchor: NormalizedStrokePoint? = null): PdfPageAnnotation = PdfPageAnnotation(
    subjectId = subjectId, pdfFileId = documentId, pageNumber = page,
    noteTitle = IMAGE_NOTE_MARKER, anchoredText = android.util.Base64.encodeToString(jpeg, android.util.Base64.NO_WRAP),
    points = listOf(anchor ?: NormalizedStrokePoint(.12f, .18f, 1f),
        NormalizedStrokePoint(((anchor?.x ?: .12f) + .40f).coerceAtMost(1f),
            ((anchor?.y ?: .18f) + .40f / aspect.coerceIn(.5f, 3f)).coerceAtMost(1f), 1f))
)

internal fun drawInlineImage(canvas: AndroidCanvas, annotation: PdfPageAnnotation, w: Float, h: Float): Boolean {
    if (!annotation.isInlineImage) return false
    val key = annotation.id + ":" + annotation.anchoredText.hashCode()
    val bitmap = inlineImageCache.get(key) ?: runCatching {
        val bytes = android.util.Base64.decode(annotation.anchoredText, android.util.Base64.DEFAULT)
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()?.also { inlineImageCache.put(key, it) } ?: return true
    val box = annotation.boundingBox
    val left = box.x * w
    val top = box.y * h
    val maxW = box.width * w
    val maxH = box.height * h
    val scale = min(maxW / bitmap.width, maxH / bitmap.height)
    canvas.drawBitmap(bitmap, null, RectF(left, top, left + bitmap.width * scale, top + bitmap.height * scale),
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    return true
}

/** Read through the document provider and downsample before decoding. */
internal fun readAnnotationImage(context: android.content.Context, uri: android.net.Uri): Pair<ByteArray, Float>? =
    runCatching {
        val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, opts) }
        require(opts.outWidth > 0 && opts.outHeight > 0)
        val size = android.graphics.BitmapFactory.Options().apply {
            inSampleSize = 1
            while (max(opts.outWidth, opts.outHeight) / inSampleSize > 1000) inSampleSize *= 2
        }
        val image = requireNotNull(context.contentResolver.openInputStream(uri)?.use {
            android.graphics.BitmapFactory.decodeStream(it, null, size)
        })
        try {
            val out = java.io.ByteArrayOutputStream()
            image.compress(android.graphics.Bitmap.CompressFormat.JPEG, 72, out)
            out.toByteArray() to (image.width.toFloat() / image.height)
        } finally { image.recycle() }
    }.getOrNull()

/** The same pattern geometry is used by live drawing, cached pages and PDF export. */
internal fun drawPattern(canvas: AndroidCanvas, ink: PdfPageAnnotation, points: List<NormalizedStrokePoint>,
                         w: Float, h: Float): Boolean {
    if (ink.pattern == InkPattern.SOLID || points.size < 2) return false
    val width = (ink.strokeWidthNormalized * min(w,h)).coerceAtLeast(1f)
    val gap = width * ink.dashGap.coerceIn(1f,12f)
    val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink.colorArgb.toInt()
        alpha = (255 * ink.opacity).roundToInt().coerceIn(0,255)
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val path = android.graphics.Path()
    path.moveTo(points.first().x*w, points.first().y*h)
    for (i in 1 until points.size) path.lineTo(points[i].x*w, points[i].y*h)
    if (ink.pattern == InkPattern.DASH || ink.pattern == InkPattern.DOT) {
        val length = if (ink.pattern == InkPattern.DOT) .02f else width*ink.dashLength
        brush.pathEffect = android.graphics.DashPathEffect(floatArrayOf(length, gap + width), 0f)
        canvas.drawPath(path, brush)
        return true
    }
    val measure = android.graphics.PathMeasure(path,false)
    val pos = FloatArray(2)
    val tangent = FloatArray(2)
    val steps = kotlin.math.ceil(measure.length / (gap * .28f)).toInt().coerceIn(1,8192)
    val double = ink.pattern == InkPattern.DOUBLE
    if (double) brush.strokeWidth = width*.55f
    for (side in 0..(if (double) 1 else 0)) {
        val trace = android.graphics.Path()
        for (i in 0..steps) {
            val distance = measure.length * i / steps
            if (!measure.getPosTan(distance,pos,tangent)) continue
            val phase = distance / (gap * 4f)
            val offset = when (ink.pattern) {
                InkPattern.DOUBLE -> (if (side == 0) .5f else -.5f) * gap
                InkPattern.ZIGZAG -> (4f * kotlin.math.abs(phase % 1f - .5f) - 1f) * width
                else -> kotlin.math.sin(phase*6.283185f)*width
            }
            val x = pos[0] - tangent[1]*offset
            val y = pos[1] + tangent[0]*offset
            if (i == 0) trace.moveTo(x,y) else trace.lineTo(x,y)
        }
        canvas.drawPath(trace,brush)
    }
    return true
}
