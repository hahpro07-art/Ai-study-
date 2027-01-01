package com.example.ui.components

import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clipToBounds
import kotlin.math.roundToInt
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.toArgb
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
    var textInk: Long? = null
    var textStyle = ""
    var anchor by mutableStateOf<Pair<Int, NormalizedStrokePoint>?>(null)
    var original by mutableStateOf<PdfPageAnnotation?>(null)
    var draft by mutableStateOf<PdfPageAnnotation?>(null)
    val active get() = anchor != null || text || pending != null || original != null
    fun reset() {
        anchor = null
        pending = null
        text = false
        textInk = null
        textStyle = ""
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

internal fun transformImage(image: PdfPageAnnotation, dx: Float, dy: Float, resize: Boolean, left: Boolean = false, top: Boolean = false): PdfPageAnnotation {
    val b = image.boundingBox
    if (b.width <= 0 || b.height <= 0) return image
    val points = if (resize) {
        val fixedX = if (left) b.right else b.x
        val fixedY = if (top) b.bottom else b.y
        val limit = minOf((if (left) fixedX else 1f - fixedX) / b.width,
            (if (top) fixedY else 1f - fixedY) / b.height)
        val sx = (if (left) -dx else dx) / b.width
        val sy = (if (top) -dy else dy) / b.height
        val scale = (1f + if (kotlin.math.abs(sx) > kotlin.math.abs(sy)) sx else sy)
            .coerceIn(minOf(limit, .045f / b.width, 1f), limit)
        val width = (b.width * scale).coerceAtMost(1f)
        val height = (b.height * scale).coerceAtMost(1f)
        imageFrame(if (left) fixedX - width else fixedX, if (top) fixedY - height else fixedY, width, height)
    } else imageFrame(b.x + dx, b.y + dy, b.width, b.height)
    return image.copy(points = points)
}

@Composable
internal fun PlacementOverlay(state: ObjectPlacement, isAr: Boolean, pages: () -> List<PageViewportRect>,
                              onCommitText: (String) -> Unit, ink: Color = Color.Black, save: (PdfPageAnnotation) -> Unit, delete: (PdfPageAnnotation) -> Unit) {
    if (!state.active) return
    BackHandler { state.reset() }
    val latestPages by rememberUpdatedState(pages)
    val image = state.draft
    val accent = MaterialTheme.colorScheme.primary
    val anchor = state.anchor
    if (anchor != null) {
        InlinePageEditor(anchor, pages, ink, isAr, { state.reset() }) { value, color, style ->
            state.textInk = color
            state.textStyle = style
            onCommitText(value)
            state.reset()
        }
        return
    }
    Box(Modifier.fillMaxSize().clipToBounds()) {
        if (image == null) {
            Box(Modifier.fillMaxSize().pointerInput(state) {
                detectTapGestures { tap ->
                    val page = latestPages().firstOrNull { it.widthPx > 0 && it.heightPx > 0 &&
                        it.containsPoint(tap.x, tap.y) } ?: return@detectTapGestures
                    val point = page.toNormalizedPoint(tap.x, tap.y)
                    if (state.text) {
                        state.reset()
                        state.anchor = page.pageNumber to point
                    } else state.draft = state.pending?.copy(pageNumber = page.pageNumber,
                        points = placeImage(page, point, state.aspect))
                }
            })
            // The hint has no pointer handler so the centre of the page remains selectable.
            Box(Modifier.align(Alignment.Center).padding(16.dp).readerEntrance(state.text)
                .background(MaterialTheme.colorScheme.inverseSurface, RoundedCornerShape(20.dp))) {
                Text(if (state.text) {
                    if (isAr) "اضغط على الصفحة لتختار مكان الكتابة" else com.example.core.uiLabel("Tap the page to place text")
                } else if (isAr) "اضغط على الصفحة لتختار مكان الصورة" else com.example.core.uiLabel("Tap the page to place the image"),
                    Modifier.padding(14.dp), color = MaterialTheme.colorScheme.inverseOnSurface)
            }
        } else {
            Canvas(Modifier.fillMaxSize().pointerInput(image.id) {
                var start = image
                var delta = Offset.Zero
                var frame: PageViewportRect? = null
                var horizontal = false
                var vertical = false
                var resize = false
                var left = false
                var top = false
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
                        left = x < w / 2
                        top = y < h / 2
                        val distance = Offset(if (left) x else x - w, if (top) y else y - h).getDistance()
                        resize = distance <= r && (distance < minOf(w, h) * .40f || x !in 0f..w || y !in 0f..h)
                        horizontal = !resize && Offset(if (left) x else x-w, y-h/2).getDistance() < minOf(r,w*.24f)
                        vertical = !resize && !horizontal && Offset(x-w/2, if (top) y else y-h).getDistance() < minOf(r,h*.24f)
                        resize || horizontal || vertical || (x in 0f..w && y in 0f..h)
                    }
                }, onDragCancel = { state.draft = start }) { change, movement ->
                    change.consume()
                    frame?.let {
                        delta += movement
                        val dx = delta.x / it.widthPx
                        val dy = delta.y / it.heightPx
                        state.draft = if (horizontal || vertical) {
                            val b = start.boundingBox
                            val w = if (!horizontal) b.width else (b.width + if (left) -dx else dx)
                                .coerceIn(minOf(.045f,b.width), if (left) b.right else 1f-b.x)
                            val h = if (!vertical) b.height else (b.height + if (top) -dy else dy)
                                .coerceIn(minOf(.035f,b.height), if (top) b.bottom else 1f-b.y)
                            start.copy(points = imageFrame(if (left) b.right-w else b.x, if (top) b.bottom-h else b.y, w,h))
                        } else transformImage(start,dx,dy,resize,left,top)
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
                        if (image.isStickyNote) com.example.domain.pdf.drawStickyNoteOnAndroidCanvas(
                            c, image.noteTitle, image.textOverlay.ifBlank { image.anchoredText }, b, image.colorArgb.toInt(),
                            page.widthPx, page.heightPx, android.graphics.Paint()
                        ) else drawInlineImage(c, image, page.widthPx, page.heightPx)
                    } finally { c.restore() }
                }
                drawRect(Color.White, origin, extent, style = Stroke(4.dp.toPx()))
                drawRect(accent, origin, extent, style = Stroke(2.dp.toPx()))
                for (x in 0..2) for (y in 0..2) {
                    if (x == 1 && y == 1) continue
                    val handle = origin + Offset(extent.width * x/2, extent.height * y/2)
                    drawCircle(Color.White, 9.dp.toPx(), handle)
                    drawCircle(accent, 6.dp.toPx(), handle)
                }
            }
        }
        Surface(Modifier.align(if (image != null && image.boundingBox.y < .45f) Alignment.BottomCenter
            else Alignment.TopCenter).padding(8.dp).readerEntrance(image?.id),
            shape = RoundedCornerShape(24.dp), shadowElevation = 3.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { state.reset() }) { Icon(ReaderIcons.X, if (isAr) "إلغاء" else com.example.core.uiLabel("Cancel")) }
                if (image != null) {
                    Text(if (isAr) "اسحب العنصر أو إحدى الحواف" else com.example.core.uiLabel("Drag object or edge"),
                        Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelMedium)
                    state.original?.let { old ->
                        IconButton(onClick = { delete(old); state.reset() }) {
                            Icon(ReaderIcons.Trash, if (isAr) "حذف العنصر" else com.example.core.uiLabel("Delete object"), tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    IconButton(onClick = { save(image.copy(updatedAtMillis = System.currentTimeMillis())); state.reset() }) {
                        Icon(ReaderIcons.Check, if (isAr) "حفظ" else com.example.core.uiLabel("Save"), tint = accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun InlinePageEditor(anchor: Pair<Int, NormalizedStrokePoint>, pages: () -> List<PageViewportRect>,
                             ink: Color, isAr: Boolean, cancel: () -> Unit, save: (String, Long, String) -> Unit) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var value by remember(anchor) { mutableStateOf("") }
    var scale by remember(anchor) { mutableIntStateOf(100) }
    var bold by remember(anchor) { mutableStateOf(false) }
    var color by remember(anchor) { mutableLongStateOf(ink.toArgb().toLong() and 0xffffffffL) }
    fun finish() {
        if (value.isBlank()) cancel() else save(value.trim(), color, "knowra_text_v1:$scale:$bold")
    }
    BoxWithConstraints(Modifier.fillMaxSize().imePadding().clipToBounds()) {
        val frame = pages().firstOrNull { it.pageNumber == anchor.first }
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val fieldWidth = minOf(width, ((frame?.widthPx ?: width) * .44f).coerceIn(120f, 380f))
        val x = frame?.let { it.leftPx + anchor.second.x * it.widthPx } ?: 0f
        val y = frame?.let { it.topPx + anchor.second.y * it.heightPx } ?: 0f
        val density = androidx.compose.ui.platform.LocalDensity.current
        val sizePx = frame?.let { (minOf(it.widthPx, it.heightPx) * .021f).coerceIn(13f, 28f) } ?: 24f
        val scaled = sizePx * scale / 100f
        val style = MaterialTheme.typography.bodyMedium.copy(color = Color(color),
            fontWeight = if (bold) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal,
            fontSize = with(density) { scaled.toSp() }, lineHeight = with(density) { (scaled * 1.2f).toSp() })
        val accent = MaterialTheme.colorScheme.primary
        Box(Modifier.fillMaxSize().pointerInput(value) { detectTapGestures { finish() } })
        androidx.compose.foundation.text.BasicTextField(
            value = value, onValueChange = { value = it }, textStyle = style,
            cursorBrush = androidx.compose.ui.graphics.SolidColor(accent),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { finish() }),
            maxLines = 5,
            modifier = Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).layout { measurable, bounds ->
                val child = measurable.measure(bounds)
                layout(bounds.maxWidth, bounds.maxHeight) {
                    child.place(x.roundToInt().coerceIn(0, (width.toInt() - child.width).coerceAtLeast(0)),
                        y.roundToInt().coerceIn(0, (height.toInt() - child.height).coerceAtLeast(0)))
                }
            }.widthIn(max = with(density) { fieldWidth.toDp() }).focusRequester(focus).testTag("page_inline_text")
        )
        Row(Modifier.align(if (y < height / 2) Alignment.BottomEnd else Alignment.TopEnd)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(22.dp)),
            verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton({ scale -= 10 }, enabled = scale > 70) { Text("A−") }
                Text("$scale%", style = MaterialTheme.typography.labelMedium)
                IconButton({ scale += 10 }, enabled = scale < 200) { Text("A+") }
                IconToggleButton(bold, { bold = it }) {
                    Text("B", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        color = if (bold) accent else MaterialTheme.colorScheme.onSurface)
                }
                listOf(0xff111827L, 0xff2563ebL, 0xffdc2626L, 0xff15803dL, 0xffffffffL).forEach { swatch ->
                    Surface(onClick = { color = swatch }, modifier = Modifier.padding(4.dp).size(32.dp),
                        color = Color(swatch), shape = androidx.compose.foundation.shape.CircleShape,
                        border = androidx.compose.foundation.BorderStroke(if (swatch == color) 3.dp else 1.dp,
                            if (swatch == color) accent else MaterialTheme.colorScheme.outlineVariant)) {}
                }
            }
            IconButton(onClick = cancel) { Icon(ReaderIcons.X, if (isAr) "إلغاء" else com.example.core.uiLabel("Cancel")) }
            IconButton(onClick = { finish() }, enabled = value.isNotBlank(),
                modifier = Modifier.testTag("confirm_add_text_note_button")) {
                Icon(ReaderIcons.Check, if (isAr) "حفظ النص" else com.example.core.uiLabel("Save text"))
            }
        }
    }
    LaunchedEffect(focus) {
        focus.requestFocus()
        keyboard?.show()
    }
}

@Composable
internal fun InlinePaper(note: PdfPageAnnotation, pages: () -> List<PageViewportRect>, ar: Boolean,
    cancel: () -> Unit, remove: (() -> Unit)?, save: (PdfPageAnnotation) -> Unit) {
    val focus = remember { FocusRequester() }
    var text by remember(note.id) { mutableStateOf(listOf(StickyNoteStyle.title(note.noteTitle), note.textOverlay.ifBlank { note.anchoredText }).filter { it.isNotBlank() }.joinToString("\n")) }
    var ink by remember(note.id) { mutableLongStateOf(note.colorArgb) }
    var textInk by remember(note.id) { mutableLongStateOf(StickyNoteStyle.textColor(note.noteTitle)) }
    BackHandler { cancel() }
    BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
        val page = pages().firstOrNull { it.pageNumber == note.pageNumber }
        val bounds = note.boundingBox
        val density = androidx.compose.ui.platform.LocalDensity.current
        val x = page?.let { it.leftPx + bounds.x * it.widthPx } ?: 0f
        val y = page?.let { it.topPx + bounds.y * it.heightPx } ?: 0f
        val w = with(density) { (bounds.width * (page?.widthPx ?: 0f)).toDp() }.coerceIn(280.dp, 480.dp).coerceAtMost(maxWidth)
        val maxW = constraints.maxWidth
        val maxH = constraints.maxHeight
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures {} })
        Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).layout { measurable, c ->
            val child = measurable.measure(c.copy(minWidth = 0, minHeight = 0))
            layout(maxW, maxH) {
                child.place(x.roundToInt().coerceIn(0, (maxW-child.width).coerceAtLeast(0)),
                    y.roundToInt().coerceIn(0, (maxH-child.height).coerceAtLeast(0)))
            }
        }) {
            Surface(Modifier.width(w), color = Color(ink), shadowElevation = 5.dp, shape = RoundedCornerShape(16.dp)) {
            Column {
                Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .background(MaterialTheme.colorScheme.surface).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NoteColorRow(if (ar) "لون الخلفية" else com.example.core.readerCopy(com.example.core.ReaderCopy.NOTE_BACKGROUND),
                        listOf(0xfffacc15L, 0xff65dcb2L, 0xff76ccffL, 0xffff879dL, 0xffc09affL),
                        ink, "note_background") { ink = it }
                    NoteColorRow(if (ar) "لون النص" else com.example.core.readerCopy(com.example.core.ReaderCopy.NOTE_TEXT),
                        listOf(StickyNoteStyle.DEFAULT_TEXT_COLOR, 0xff1e40afL, 0xff991b1bL, 0xff166534L, 0xff581c87L),
                        textInk, "note_text") { textInk = it }
                androidx.compose.foundation.text.BasicTextField(text, { text = it.take(4000) },
                    Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 210.dp)
                        .background(androidx.compose.ui.graphics.lerp(Color.White, Color(ink), .32f)).padding(12.dp).focusRequester(focus)
                        .testTag("pdf_sticky_note_body_input"),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color(textInk)),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Color(textInk)),
                    decorationBox = { field ->
                        Box {
                            if (text.isEmpty()) Text(if (ar) "اكتب ملاحظتك…" else "Write a note…", color = Color.DarkGray)
                            field()
                        }
                    })
                }
                Row(Modifier.fillMaxWidth().background(Color.White.copy(alpha = .68f)), horizontalArrangement = Arrangement.SpaceEvenly) {
                    TextButton(onClick = cancel) { Text(if (ar) "إلغاء" else "Cancel", color = Color.Black) }
                    if (remove != null) TextButton(onClick = remove) { Text(if (ar) "حذف" else "Delete", color = Color.Black) }
                    TextButton(enabled = text.isNotBlank(), onClick = {
                        save(note.copy(textOverlay = text.trim(), noteTitle = StickyNoteStyle.encode("", textInk), colorArgb = ink, updatedAtMillis = System.currentTimeMillis()))
                    }) { Text(if (ar) "حفظ" else "Save", color = Color.Black) }
                }
            }
        }
    }
    }
    LaunchedEffect(note.id) { if (remove == null) focus.requestFocus() }
}


@Composable
internal fun NoteColorRow(label: String, colors: List<Long>, chosen: Long, tag: String, pick: (Long) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (colors + chosen).distinct().forEach { value ->
                Surface(onClick = { pick(value) },
                    modifier = Modifier.size(40.dp).testTag("${tag}_${value.toString(16)}").semantics {
                        selected = chosen == value
                        contentDescription = "$label #${(value and 0xffffffL).toString(16)}"
                    },
                    color = Color(value), shape = androidx.compose.foundation.shape.CircleShape,
                    border = androidx.compose.foundation.BorderStroke(if (chosen == value) 3.dp else 1.dp,
                        MaterialTheme.colorScheme.outline)) {
                    if (chosen == value) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(ReaderIcons.Check, null, tint = if (tag == "note_text") Color.White else Color.Black, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
