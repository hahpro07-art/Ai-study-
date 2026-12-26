package com.example.domain.pdf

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
    paint: Paint
) {
    val cleanText = text.trim()
    if (cleanText.isEmpty()) return
    val baseDim = min(canvasW, canvasH).coerceAtLeast(1f)
    val textSizePx = (baseDim * 0.021f).coerceIn(13f, 28f)
    val maxBoxWidth = (canvasW * 0.44f).coerceIn(120f, 380f)
    val padH = textSizePx * 0.65f
    val padV = textSizePx * 0.48f

    val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(
            245,
            AndroidColor.red(colorArgb),
            AndroidColor.green(colorArgb),
            AndroidColor.blue(colorArgb)
        )
        textSize = textSizePx
        isFakeBoldText = false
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
    val rect = RectF(left, top, left + boxW, top + boxH)
    val cornerR = (textSizePx * 0.45f).coerceIn(6f, 14f)

    // Soft translucent warm paper card backdrop so note is legible over any PDF text/diagram
    paint.reset()
    paint.isAntiAlias = true
    paint.style = Paint.Style.FILL
    paint.color = AndroidColor.argb(232, 255, 252, 242)
    canvas.drawRoundRect(rect, cornerR, cornerR, paint)

    // Subtle colored academic hairline border
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = max(1.4f, baseDim * 0.0022f)
    paint.color = AndroidColor.argb(
        180,
        AndroidColor.red(colorArgb),
        AndroidColor.green(colorArgb),
        AndroidColor.blue(colorArgb)
    )
    canvas.drawRoundRect(rect, cornerR, cornerR, paint)

    canvas.save()
    canvas.translate(left + padH, top + padV)
    layout.draw(canvas)
    canvas.restore()
}

internal fun drawStickyNoteOnAndroidCanvas(
    canvas: AndroidCanvas,
    title: String,
    text: String,
    anchor: NormalizedStrokePoint,
    colorArgb: Int,
    canvasW: Float,
    canvasH: Float,
    paint: Paint
) {
    val baseDim = min(canvasW, canvasH).coerceAtLeast(1f)
    val badgeW = (canvasW * 0.068f).coerceIn(28f, 44f)
    val badgeH = (badgeW * 0.88f).coerceIn(24f, 40f)
    val cx = (anchor.x * canvasW).coerceIn(badgeW * 0.5f + 4f, max(badgeW * 0.5f + 4f, canvasW - badgeW * 0.5f - 4f))
    val cy = (anchor.y * canvasH).coerceIn(badgeH * 0.5f + 4f, max(badgeH * 0.5f + 4f, canvasH - badgeH * 0.5f - 4f))
    val left = cx - badgeW * 0.5f
    val top = cy - badgeH * 0.5f
    val rect = RectF(left, top, left + badgeW, top + badgeH)
    val cornerR = (badgeW * 0.2f).coerceIn(4f, 10f)

    // Soft drop shadow
    paint.reset()
    paint.isAntiAlias = true
    paint.style = Paint.Style.FILL
    paint.color = AndroidColor.argb(42, 15, 23, 42)
    canvas.drawRoundRect(
        RectF(rect.left + 1.5f, rect.top + 2.5f, rect.right + 1.5f, rect.bottom + 2.5f),
        cornerR,
        cornerR,
        paint
    )

    // Warm tinted note fill using accent color blended toward bright cream-amber
    val r = ((AndroidColor.red(colorArgb) * 0.28f) + 255f * 0.72f).roundToInt().coerceIn(0, 255)
    val g = ((AndroidColor.green(colorArgb) * 0.28f) + 247f * 0.72f).roundToInt().coerceIn(0, 255)
    val b = ((AndroidColor.blue(colorArgb) * 0.28f) + 205f * 0.72f).roundToInt().coerceIn(0, 255)
    paint.color = AndroidColor.argb(246, r, g, b)
    canvas.drawRoundRect(rect, cornerR, cornerR, paint)

    // Crisp colored top pin strip + border
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = max(1.6f, baseDim * 0.0028f)
    paint.color = AndroidColor.argb(
        225,
        AndroidColor.red(colorArgb),
        AndroidColor.green(colorArgb),
        AndroidColor.blue(colorArgb)
    )
    canvas.drawRoundRect(rect, cornerR, cornerR, paint)

    // Mini note lines inside the sticky badge
    paint.strokeCap = Paint.Cap.ROUND
    paint.strokeWidth = max(1.3f, badgeH * 0.08f)
    val lineLeft = left + badgeW * 0.22f
    val lineRight = left + badgeW * 0.78f
    canvas.drawLine(lineLeft, top + badgeH * 0.34f, lineRight, top + badgeH * 0.34f, paint)
    canvas.drawLine(lineLeft, top + badgeH * 0.56f, lineLeft + badgeW * 0.44f, top + badgeH * 0.56f, paint)
    if (title.isNotBlank() || text.isNotBlank()) {
        canvas.drawLine(lineLeft, top + badgeH * 0.76f, lineLeft + badgeW * 0.34f, top + badgeH * 0.76f, paint)
    }
}

private const val IMAGE_NOTE_MARKER = "scholar_image_v1"
private val inlineImageCache = object : android.util.LruCache<String, android.graphics.Bitmap>(8 * 1024 * 1024) {
    override fun sizeOf(key: String, value: android.graphics.Bitmap) = value.allocationByteCount
}

internal fun PdfPageAnnotation.isInlineImage() = noteTitle == IMAGE_NOTE_MARKER && anchoredText.isNotBlank()

internal fun createInlineImageAnnotation(subjectId: String, documentId: String, page: Int, jpeg: ByteArray,
    aspect: Float, anchor: NormalizedStrokePoint? = null): PdfPageAnnotation = PdfPageAnnotation(
    subjectId = subjectId, pdfFileId = documentId, pageNumber = page,
    noteTitle = IMAGE_NOTE_MARKER, anchoredText = android.util.Base64.encodeToString(jpeg, android.util.Base64.NO_WRAP),
    points = listOf(anchor ?: NormalizedStrokePoint(.12f, .18f, 1f),
        NormalizedStrokePoint(((anchor?.x ?: .12f) + .40f).coerceAtMost(1f),
            ((anchor?.y ?: .18f) + .40f / aspect.coerceIn(.5f, 3f)).coerceAtMost(1f), 1f))
)

internal fun drawInlineImage(canvas: AndroidCanvas, annotation: PdfPageAnnotation, w: Float, h: Float): Boolean {
    if (!annotation.isInlineImage()) return false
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

internal fun isInlineImageForUi(annotation: PdfPageAnnotation) = annotation.isInlineImage()
