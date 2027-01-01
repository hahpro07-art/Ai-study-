package com.example.ui.components.pdf

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.domain.pdf.RulerSegment
import com.example.domain.pdf.PageViewportRect
import com.example.domain.pdf.PdfPageDimensions
import com.example.domain.pdf.PdfPageRenderer
import java.io.File
import com.example.domain.pdf.rulerSegment
import kotlin.math.atan2
import kotlin.math.roundToInt

@Stable
internal class PdfRulerState {
    var x by mutableFloatStateOf(.5f)
    var y by mutableFloatStateOf(.45f)
    var degrees by mutableFloatStateOf(0f)
    var length by mutableFloatStateOf(.65f)
    var widthPx by mutableFloatStateOf(1f)
    var heightPx by mutableFloatStateOf(1f)
    fun segment(): RulerSegment = rulerSegment(widthPx, heightPx, x, y, degrees, length)
}

@Composable
internal fun PdfInteractiveRuler(state: PdfRulerState, isAr: Boolean, pages: () -> List<PageViewportRect>,
    file: File?, renderer: PdfPageRenderer?, onClose: () -> Unit) {
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().testTag("pdf_interactive_ruler"), contentAlignment = AbsoluteAlignment.TopLeft) {
        val w = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
        val h = with(density) { maxHeight.toPx().coerceAtLeast(1f) }
        SideEffect { state.widthPx = w; state.heightPx = h }
        val seg = rulerSegment(w, h, state.x, state.y, state.degrees, state.length)
        val a = Offset(seg.ax, seg.ay); val b = Offset(seg.bx, seg.by)
        val center = (a + b) / 2f
        val normal = Offset(-(b.y - a.y) / seg.length.coerceAtLeast(1f), (b.x - a.x) / seg.length.coerceAtLeast(1f))
        val page = pages().firstOrNull { it.containsPoint(seg.ax, seg.ay) && it.containsPoint(seg.bx, seg.by) }
        val dims by produceState<PdfPageDimensions?>(null, file, page?.pageNumber, renderer) {
            value = if (file != null && page != null) renderer?.getPageDimensions(file, page.pageNumber - 1) else null
        }
        val cm = page?.let { rect -> dims?.let { seg.documentCentimeters(rect, it.widthPt, it.heightPt) } }
        val ink = MaterialTheme.colorScheme.primary
        Canvas(Modifier.fillMaxSize()) {
            val depth = 48.dp.toPx()
            drawLine(ink.copy(alpha = .09f), a + normal * (depth/2), b + normal * (depth/2), depth, StrokeCap.Butt)
            drawLine(ink.copy(alpha = .65f), a, b, 1.dp.toPx(), StrokeCap.Butt)
            drawLine(ink.copy(alpha = .45f), a + normal*depth, b + normal*depth, 1.dp.toPx())
            val step = cm?.takeIf { it > 0f }?.let { seg.length / (it * 10f) } ?: 6.dp.toPx()
            val numbers = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = ink.toArgb()
                textAlign = android.graphics.Paint.Align.CENTER
                textSize = 10.dp.toPx()
            }
            if (step > 0f) for (i in 0..(seg.length/step).toInt().coerceAtMost(1200)) {
                val pos = a + (b-a)*(i*step/seg.length.coerceAtLeast(1f))
                if (cm != null && i % 5 == 0 && (i % 10 == 0 || step * 5 >= 20.dp.toPx())) {
                    val label = if (i % 10 == 0) (i / 10).toString() else "${i / 10}.5"
                    val canvas = drawContext.canvas.nativeCanvas
                    canvas.save()
                    canvas.translate(pos.x, pos.y)
                    canvas.rotate(state.degrees)
                    canvas.drawText(label, 0f, 24.dp.toPx(), numbers)
                    canvas.restore()
                }
                val tick = when { i % 10 == 0 -> 13.dp; i % 5 == 0 -> 9.dp; else -> 5.dp }
                drawLine(ink, pos, pos + normal*tick.toPx(), .75.dp.toPx())
                drawLine(ink, pos + normal*depth, pos + normal*(depth-tick.toPx()), .75.dp.toPx())
            }
        }
        val handleSize = with(density) { 44.dp.toPx() }
        fun handle(p: Offset) = Modifier.absoluteOffset {
            IntOffset((p.x - handleSize / 2).coerceIn(0f, (w - handleSize).coerceAtLeast(0f)).roundToInt(),
                (p.y - handleSize / 2).coerceIn(0f, (h - handleSize).coerceAtLeast(0f)).roundToInt())
        }.size(44.dp)
        // Only these two drag targets consume gestures; the transparent straight edge remains writable.
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer,
            modifier = handle(center + normal * with(density) { 30.dp.toPx() }).testTag("ruler_move_handle")
                .pointerInput(w, h) {
                    detectDragGestures { change, delta ->
                        change.consume()
                        val now = state.segment()
                        state.x = ((now.ax + now.bx) / 2 / w + delta.x / w).coerceIn(0f, 1f)
                        state.y = ((now.ay + now.by) / 2 / h + delta.y / h).coerceIn(0f, 1f)
                    }
                }) {
            Box(contentAlignment = Alignment.Center) { Text("✥", color = MaterialTheme.colorScheme.onPrimaryContainer) }
        }
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.tertiaryContainer,
            modifier = handle(b + normal * with(density) { 30.dp.toPx() }).testTag("ruler_rotate_handle")
                .pointerInput(w, h) {
                    var tip = Offset.Zero
                    detectDragGestures(onDragStart = {
                        val now = state.segment()
                        tip = Offset(now.bx, now.by)
                    }) { change, delta ->
                        change.consume()
                        tip += delta
                        val now = state.segment()
                        val cx = (now.ax + now.bx) / 2
                        val cy = (now.ay + now.by) / 2
                        state.degrees = (atan2(tip.y - cy, tip.x - cx) * 180f / kotlin.math.PI).toFloat()
                    }
                }) {
            Box(contentAlignment = Alignment.Center) { Text("↻", color = MaterialTheme.colorScheme.onTertiaryContainer) }
        }
        Surface(Modifier.align(Alignment.TopCenter).padding(top = 8.dp), shape = MaterialTheme.shapes.large,
            tonalElevation = 3.dp, shadowElevation = 2.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                TextButton(onClick = { state.length = (state.length - .1f).coerceAtLeast(.25f) }) { Text("−") }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${state.degrees.roundToInt()}°", style = MaterialTheme.typography.labelMedium)
                    if (cm != null) Text(String.format(java.util.Locale.US, "%.1f", cm) + if (isAr) " سم PDF" else " cm PDF",
                        style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = { state.length = (state.length + .1f).coerceAtMost(.9f) }) { Text("+") }
                TextButton(onClick = onClose) { Text(if (isAr) "إغلاق" else "Close") }
            }
        }
    }
}
