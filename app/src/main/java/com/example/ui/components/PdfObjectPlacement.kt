package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.domain.pdf.*

/** A draft belongs to one open document. No Room writes or page rebakes during a drag. */
internal class ObjectPlacement {
    var pending by mutableStateOf<PdfPageAnnotation?>(null)
    var aspect = 1f
    var text by mutableStateOf(false)
    var anchor by mutableStateOf<Pair<Int, NormalizedStrokePoint>?>(null)
    var original by mutableStateOf<PdfPageAnnotation?>(null)
    var draft by mutableStateOf<PdfPageAnnotation?>(null)
    val active get() = text || pending != null || original != null
    fun reset() {
        pending = null
        text = false
        original = null
        draft = null
    }
    fun edit(image: PdfPageAnnotation) {
        original = image
        draft = image
    }
}

internal fun imageFrame(x: Float, y: Float, w: Float, h: Float): List<NormalizedStrokePoint> {
    val left = x.coerceIn(0f, 1f - w)
    val top = y.coerceIn(0f, 1f - h)
    return listOf(NormalizedStrokePoint(left, top), NormalizedStrokePoint(left + w, top + h))
}

internal fun placeImage(page: PageViewportRect, at: NormalizedStrokePoint, aspect: Float): List<NormalizedStrokePoint> {
    val ratio = page.widthPx / page.heightPx / aspect.coerceAtLeast(.001f)
    val w = minOf(.4f, .55f / ratio)
    val h = w * ratio
    return imageFrame(at.x - w / 2, at.y - h / 2, w, h)
}

internal fun transformImage(image: PdfPageAnnotation, dx: Float, dy: Float, resize: Boolean): PdfPageAnnotation {
    val b = image.boundingBox
    if (b.width <= 0 || b.height <= 0) return image
    val points = if (resize) {
        val limit = minOf((1f - b.x) / b.width, (1f - b.y) / b.height)
        val scale = (1f + (if (kotlin.math.abs(dx / b.width) > kotlin.math.abs(dy / b.height))
            dx / b.width else dy / b.height)).coerceIn(minOf(limit, .045f / b.width, 1f), limit)
        imageFrame(b.x, b.y, (b.width * scale).coerceAtMost(1f), (b.height * scale).coerceAtMost(1f))
    } else imageFrame(b.x + dx, b.y + dy, b.width, b.height)
    return image.copy(points = points)
}

@Composable
internal fun PlacementOverlay(state: ObjectPlacement, isAr: Boolean, pages: () -> List<PageViewportRect>,
                              onText: () -> Unit, save: (PdfPageAnnotation) -> Unit, delete: (PdfPageAnnotation) -> Unit) {
    if (!state.active) return
    BackHandler { state.reset() }
    val latestPages by rememberUpdatedState(pages)
    val image = state.draft
    val accent = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxSize()) {
        if (image == null) {
            Box(Modifier.fillMaxSize().pointerInput(state) {
                detectTapGestures { tap ->
                    val page = latestPages().firstOrNull { it.widthPx > 0 && it.heightPx > 0 &&
                        it.containsPoint(tap.x, tap.y) } ?: return@detectTapGestures
                    val point = page.toNormalizedPoint(tap.x, tap.y)
                    if (state.text) {
                        state.anchor = page.pageNumber to point
                        state.reset()
                        onText()
                    } else state.draft = state.pending?.copy(pageNumber = page.pageNumber,
                        points = placeImage(page, point, state.aspect))
                }
            })
            // The hint has no pointer handler so the centre of the page remains selectable.
            Box(Modifier.align(Alignment.Center).padding(16.dp).readerEntrance(state.text)
                .background(MaterialTheme.colorScheme.inverseSurface, RoundedCornerShape(20.dp))) {
                Text(if (state.text) {
                    if (isAr) "اضغط على الصفحة لتختار مكان الكتابة" else "Tap the page to place text"
                } else if (isAr) "اضغط على الصفحة لتختار مكان الصورة" else "Tap the page to place the image",
                    Modifier.padding(14.dp), color = MaterialTheme.colorScheme.inverseOnSurface)
            }
        } else {
            Canvas(Modifier.fillMaxSize().pointerInput(image.id) {
                var start = image
                var delta = Offset.Zero
                var frame: PageViewportRect? = null
                var resize = false
                detectDragGestures(onDragStart = { pos ->
                    start = state.draft ?: image
                    delta = Offset.Zero
                    val b = start.boundingBox
                    val page = latestPages().firstOrNull { it.pageNumber == start.pageNumber }
                    frame = page?.takeIf {
                        val x = pos.x - it.leftPx - b.x * it.widthPx
                        val y = pos.y - it.topPx - b.y * it.heightPx
                        val w = b.width * it.widthPx
                        val h = b.height * it.heightPx
                        val r = 24.dp.toPx()
                        resize = (Offset(x - w, y - h)).getDistance() <= r
                        resize || (x in 0f..w && y in 0f..h)
                    }
                }, onDragCancel = { state.draft = start }) { change, movement ->
                    change.consume()
                    frame?.let {
                        delta += movement
                        state.draft = transformImage(start, delta.x / it.widthPx, delta.y / it.heightPx, resize)
                    }
                }
            }) {
                val page = latestPages().firstOrNull { it.pageNumber == image.pageNumber } ?: return@Canvas
                val b = image.boundingBox
                val origin = Offset(page.leftPx + b.x * page.widthPx, page.topPx + b.y * page.heightPx)
                val extent = Size(b.width * page.widthPx, b.height * page.heightPx)
                drawIntoCanvas {
                    val c = it.nativeCanvas
                    c.save()
                    try {
                        c.translate(page.leftPx, page.topPx)
                        drawInlineImage(c, image, page.widthPx, page.heightPx)
                    } finally { c.restore() }
                }
                drawRect(Color.White, origin, extent, style = Stroke(4.dp.toPx()))
                drawRect(accent, origin, extent, style = Stroke(2.dp.toPx()))
                val handle = origin + Offset(extent.width, extent.height)
                drawCircle(Color.White, 11.dp.toPx(), handle)
                drawCircle(accent, 8.dp.toPx(), handle)
            }
        }
        Surface(Modifier.align(if (image != null && image.boundingBox.y < .45f) Alignment.BottomCenter
            else Alignment.TopCenter).padding(8.dp).readerEntrance(image?.id),
            shape = RoundedCornerShape(24.dp), shadowElevation = 3.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { state.reset() }) { Icon(ReaderIcons.X, if (isAr) "إلغاء" else "Cancel") }
                if (image != null) {
                    Text(if (isAr) "اسحب الصورة أو زاويتها" else "Drag image or corner",
                        Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelMedium)
                    state.original?.let { old ->
                        IconButton(onClick = { delete(old); state.reset() }) {
                            Icon(ReaderIcons.Trash, if (isAr) "حذف الصورة" else "Delete image", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    IconButton(onClick = { save(image.copy(updatedAtMillis = System.currentTimeMillis())); state.reset() }) {
                        Icon(ReaderIcons.Check, if (isAr) "حفظ" else "Save", tint = accent)
                    }
                }
            }
        }
    }
}
