package com.example.ui.components.office

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.SpeakerNotes
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.office.OfficeTextAlign
import com.example.domain.office.PptxParagraph
import com.example.domain.office.PptxPresentation
import com.example.domain.office.PptxShapeKind
import com.example.domain.office.PptxSlide
import com.example.domain.office.PptxSlideElement
import com.example.ui.theme.ScholarRadius
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Offline visual PowerPoint (.pptx) slide deck viewer with exact slide ratios,
 * backgrounds, shapes, positioned rich text, embedded images, tables, speaker notes,
 * pinch-to-zoom, and page synchronization for AI citations.
 */
@Composable
internal fun PptxSlideDeckViewer(
    presentation: PptxPresentation,
    currentPageNumber: Int,
    isAr: Boolean,
    onSelectPage: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val slides = presentation.slides
    if (slides.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = if (isAr) "لا توجد شرائح قابلة للعرض في هذا الملف." else "No slides found in this presentation.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var expandedNotesSlide by remember { mutableIntStateOf(-1) }
    var lastScrolledFromExternal by remember { mutableIntStateOf(-1) }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val next = (zoomScale * zoomChange).coerceIn(1f, 2.8f)
        zoomScale = next
        panOffset = if (next > 1.02f) {
            Offset(
                x = (panOffset.x + panChange.x).coerceIn(-600f, 600f),
                y = (panOffset.y + panChange.y).coerceIn(-400f, 400f)
            )
        } else {
            Offset.Zero
        }
    }

    LaunchedEffect(currentPageNumber, slides.size) {
        val targetIdx = (currentPageNumber - 1).coerceIn(0, slides.lastIndex)
        if (lastScrolledFromExternal != currentPageNumber && listState.firstVisibleItemIndex != targetIdx) {
            lastScrolledFromExternal = currentPageNumber
            runCatching { listState.animateScrollToItem(targetIdx) }
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex + 1 }
            .distinctUntilChanged()
            .collect { visiblePage ->
                if (visiblePage in 1..slides.size && visiblePage != currentPageNumber) {
                    lastScrolledFromExternal = visiblePage
                    onSelectPage(visiblePage)
                }
            }
    }

    val safeCurrent = currentPageNumber.coerceIn(1, slides.size)
    val activeSlide = slides.getOrNull(safeCurrent - 1)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
    ) {
        LazyColumn(
            state = listState,
            userScrollEnabled = zoomScale <= 1.05f,
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            zoomScale = if (zoomScale > 1.2f) 1f else 1.85f
                            panOffset = Offset.Zero
                        }
                    )
                }
                .then(
                    if (zoomScale > 1.02f) {
                        Modifier.transformable(state = transformState)
                    } else {
                        Modifier
                    }
                )
        ) {
            itemsIndexed(slides, key = { _, s -> "slide_${s.slideNumber}" }) { _, slide ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 920.dp)
                        .graphicsLayer {
                            scaleX = if (slide.slideNumber == safeCurrent) zoomScale else 1f
                            scaleY = if (slide.slideNumber == safeCurrent) zoomScale else 1f
                            translationX = if (slide.slideNumber == safeCurrent) panOffset.x else 0f
                            translationY = if (slide.slideNumber == safeCurrent) panOffset.y else 0f
                        },
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isAr) "شريحة ${slide.slideNumber} / ${slides.size}" else "Slide ${slide.slideNumber} / ${slides.size}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (slide.speakerNotes.isNotBlank()) {
                            Surface(
                                onClick = {
                                    expandedNotesSlide = if (expandedNotesSlide == slide.slideNumber) -1 else slide.slideNumber
                                },
                                shape = RoundedCornerShape(ScholarRadius.pill),
                                color = if (expandedNotesSlide == slide.slideNumber) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SpeakerNotes,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = if (isAr) "ملاحظات المحاضر" else "Speaker notes",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    PptxSlideCanvasCard(
                        slide = slide,
                        aspectRatio = presentation.aspectRatio,
                        isSelected = slide.slideNumber == safeCurrent
                    )

                    AnimatedVisibility(
                        visible = expandedNotesSlide == slide.slideNumber && slide.speakerNotes.isNotBlank(),
                        enter = expandVertically(),
                        exit = shrinkVertically()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.sm),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = slide.speakerNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }

        // Floating slide navigation & thumbnail strip capsule
        Surface(
            shape = RoundedCornerShape(ScholarRadius.pill),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 12.dp, start = 12.dp, end = 12.dp)
                .testTag("pptx_bottom_nav_capsule")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                IconButton(
                    onClick = {
                        val prev = (safeCurrent - 1).coerceAtLeast(1)
                        onSelectPage(prev)
                        scope.launch { listState.animateScrollToItem(prev - 1) }
                    },
                    enabled = safeCurrent > 1
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = if (isAr) "الشريحة السابقة" else "Previous slide"
                    )
                }

                Text(
                    text = "$safeCurrent / ${slides.size}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )

                IconButton(
                    onClick = {
                        val next = (safeCurrent + 1).coerceAtMost(slides.size)
                        onSelectPage(next)
                        scope.launch { listState.animateScrollToItem(next - 1) }
                    },
                    enabled = safeCurrent < slides.size
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = if (isAr) "الشريحة التالية" else "Next slide"
                    )
                }

                if (zoomScale > 1.05f) {
                    Surface(
                        onClick = { zoomScale = 1f; panOffset = Offset.Zero },
                        shape = RoundedCornerShape(ScholarRadius.pill),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Text(
                            text = "${(zoomScale * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                } else if (slides.size > 1) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .widthIn(max = 180.dp)
                            .padding(end = 8.dp)
                    ) {
                        itemsIndexed(slides, key = { idx, _ -> "dot_$idx" }) { idx, _ ->
                            val pageNum = idx + 1
                            val isCurrent = pageNum == safeCurrent
                            Box(
                                modifier = Modifier
                                    .size(width = if (isCurrent) 20.dp else 7.dp, height = 7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isCurrent) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant
                                    )
                                    .clickable {
                                        onSelectPage(pageNum)
                                        scope.launch { listState.animateScrollToItem(idx) }
                                    }
                            )
                        }
                    }
                }

                // Fullscreen presentation mode trigger
                var showPresentationMode by remember { mutableStateOf(false) }
                IconButton(
                    onClick = { showPresentationMode = true },
                    modifier = Modifier.testTag("pptx_fullscreen_present_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Fullscreen,
                        contentDescription = if (isAr) "وضع العرض الكامل" else "Presentation mode"
                    )
                }

                if (showPresentationMode) {
                    Dialog(
                        onDismissRequest = { showPresentationMode = false },
                        properties = DialogProperties(usePlatformDefaultWidth = false)
                    ) {
                        val pagerState = rememberPagerState(
                            initialPage = (safeCurrent - 1).coerceIn(0, (slides.size - 1).coerceAtLeast(0))
                        ) { slides.size }
                        LaunchedEffect(pagerState.currentPage) {
                            onSelectPage(pagerState.currentPage + 1)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF0B0F17))
                        ) {
                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.fillMaxSize()
                            ) { idx ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    PptxSlideCanvasCard(
                                        slide = slides[idx],
                                        aspectRatio = presentation.aspectRatio,
                                        isSelected = false,
                                        isAr = isAr
                                    )
                                }
                            }
                            LinearProgressIndicator(
                                progress = { (pagerState.currentPage + 1f) / slides.size.coerceAtLeast(1) },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                            )
                            Surface(
                                shape = RoundedCornerShape(ScholarRadius.pill),
                                color = Color.Black.copy(alpha = 0.65f),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(16.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "${pagerState.currentPage + 1} / ${slides.size}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                        modifier = Modifier.padding(start = 14.dp, end = 4.dp)
                                    )
                                    IconButton(onClick = { showPresentationMode = false }) {
                                        Icon(Icons.Rounded.Close, contentDescription = if (isAr) "إغلاق العرض" else "Exit presentation", tint = Color.White)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PptxSlideCanvasCard(
    slide: PptxSlide,
    aspectRatio: Float,
    isSelected: Boolean,
    isAr: Boolean = false
) {
    val bgBrush = remember(slide.background) {
        val start = Color(slide.background.solidColor)
        val end = slide.background.gradientEndColor?.let { Color(it) }
        if (end != null) Brush.verticalGradient(listOf(start, end)) else null
    }
    val bgImage = remember(slide.background.imageBitmap) {
        slide.background.imageBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .shadow(elevation = if (isSelected) 6.dp else 3.dp, shape = RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
            .then(
                if (bgBrush != null) Modifier.background(bgBrush)
                else Modifier.background(Color(slide.background.solidColor))
            )
            .border(
                width = if (isSelected) 1.5.dp else 0.5.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f) else Color(0xFFCBD5E1),
                shape = RoundedCornerShape(8.dp)
            )
            .testTag("pptx_slide_card_${slide.slideNumber}")
    ) {
        val slideW = maxWidth
        val slideH = maxHeight
        // Scale font size relative to standard 960dp wide 16:9 PowerPoint canvas (~13.33 in * 72 pt)
        val fontScaleFactor = (slideW.value / 720f).coerceIn(0.32f, 1.35f)

        if (bgImage != null) {
            Image(
                bitmap = bgImage,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        for (element in slide.elements) {
            val ex = slideW * element.bounds.x
            val ey = slideH * element.bounds.y
            val ew = (slideW * element.bounds.w).coerceAtLeast(1.dp)
            val eh = (slideH * element.bounds.h).coerceAtLeast(1.dp)

            when (element) {
                is PptxSlideElement.Image -> {
                    val bmp = remember(element.bitmap) {
                        element.bitmap.takeIf { !it.isRecycled }?.asImageBitmap()
                    }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .offset(x = ex, y = ey)
                                .size(width = ew, height = eh)
                                .rotate(element.rotationDeg)
                        )
                    }
                }

                is PptxSlideElement.Shape -> {
                    PptxShapeView(
                        element = element,
                        x = ex,
                        y = ey,
                        w = ew,
                        h = eh,
                        fontScaleFactor = fontScaleFactor
                    )
                }

                is PptxSlideElement.Table -> {
                    PptxTableView(
                        element = element,
                        x = ex,
                        y = ey,
                        w = ew,
                        h = eh,
                        fontScaleFactor = fontScaleFactor
                    )
                }

                is PptxSlideElement.Chart -> {
                    PptxChartPreviewView(
                        element = element,
                        x = ex,
                        y = ey,
                        w = ew,
                        h = eh,
                        fontScaleFactor = fontScaleFactor,
                        isAr = isAr
                    )
                }
            }
        }
    }
}

@Composable
private fun PptxShapeView(
    element: PptxSlideElement.Shape,
    x: Dp,
    y: Dp,
    w: Dp,
    h: Dp,
    fontScaleFactor: Float
) {
    val isVectorShape = element.kind == PptxShapeKind.LINE ||
        element.kind == PptxShapeKind.TRIANGLE ||
        element.kind == PptxShapeKind.DIAMOND ||
        element.kind == PptxShapeKind.RIGHT_ARROW ||
        element.kind == PptxShapeKind.LEFT_ARROW ||
        element.kind == PptxShapeKind.UP_ARROW ||
        element.kind == PptxShapeKind.DOWN_ARROW

    if (isVectorShape) {
        val density = LocalDensity.current
        val strokePx = with(density) { (element.strokeWidthPt * fontScaleFactor).coerceAtLeast(0.7f).dp.toPx() }
        Box(
            modifier = Modifier
                .offset(x = x, y = y)
                .size(width = w, height = h)
                .rotate(element.rotationDeg),
            contentAlignment = if (element.verticalCenter) Alignment.Center else Alignment.TopStart
        ) {
            PptxVectorShapeBackdrop(element = element, strokeWidthPx = strokePx)
            if (element.paragraphs.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = (6f * fontScaleFactor).dp, vertical = (2f * fontScaleFactor).dp),
                    verticalArrangement = Arrangement.spacedBy((2.5f * fontScaleFactor).dp)
                ) {
                    for (para in element.paragraphs) {
                        PptxParagraphView(para = para, fontScaleFactor = fontScaleFactor)
                    }
                }
            }
        }
        return
    }

    val shape: Shape = when (element.kind) {
        PptxShapeKind.ROUND_RECT -> RoundedCornerShape((8f * fontScaleFactor).dp)
        PptxShapeKind.ELLIPSE -> CircleShape
        else -> RoundedCornerShape(0.dp)
    }

    val boxMod = Modifier
        .offset(x = x, y = y)
        .size(width = w, height = h)
        .rotate(element.rotationDeg)
        .clip(shape)
        .then(
            if (element.fillColorArgb != null) Modifier.background(Color(element.fillColorArgb)) else Modifier
        )
        .then(
            if (element.strokeColorArgb != null && element.strokeWidthPt > 0f) {
                Modifier.border(
                    width = (element.strokeWidthPt * fontScaleFactor).coerceAtLeast(0.7f).dp,
                    color = Color(element.strokeColorArgb),
                    shape = shape
                )
            } else {
                Modifier
            }
        )

    Box(
        modifier = boxMod.padding(horizontal = (6f * fontScaleFactor).dp, vertical = (3f * fontScaleFactor).dp),
        contentAlignment = if (element.verticalCenter) Alignment.CenterStart else Alignment.TopStart
    ) {
        if (element.paragraphs.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy((2.5f * fontScaleFactor).dp)
            ) {
                for (para in element.paragraphs) {
                    PptxParagraphView(para = para, fontScaleFactor = fontScaleFactor)
                }
            }
        }
    }
}

@Composable
private fun PptxTableView(
    element: PptxSlideElement.Table,
    x: Dp,
    y: Dp,
    w: Dp,
    h: Dp,
    fontScaleFactor: Float
) {
    Column(
        modifier = Modifier
            .offset(x = x, y = y)
            .size(width = w, height = h)
            .background(Color.White.copy(alpha = 0.92f))
            .border(0.75.dp, Color(0xFFCBD5E1))
    ) {
        val rowCount = element.rows.size.coerceAtLeast(1)
        for (row in element.rows) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f / rowCount)
            ) {
                val colCount = row.size.coerceAtLeast(1)
                row.forEachIndexed { colIdx, cell ->
                    val weight = element.columnWeights.getOrNull(colIdx) ?: (1f / colCount)
                    Box(
                        modifier = Modifier
                            .weight(weight.coerceAtLeast(0.05f))
                            .fillMaxHeight()
                            .then(
                                if (cell.fillColorArgb != null) Modifier.background(Color(cell.fillColorArgb))
                                else Modifier
                            )
                            .border(0.5.dp, Color(cell.borderColorArgb ?: 0xFFCBD5E1.toInt()))
                            .padding((3f * fontScaleFactor).dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            for (para in cell.paragraphs) {
                                PptxParagraphView(para = para, fontScaleFactor = fontScaleFactor * 0.92f)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PptxParagraphView(
    para: PptxParagraph,
    fontScaleFactor: Float
) {
    val direction = if (para.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val align = when (para.align) {
        OfficeTextAlign.CENTER -> TextAlign.Center
        OfficeTextAlign.END -> TextAlign.End
        OfficeTextAlign.JUSTIFY -> TextAlign.Justify
        OfficeTextAlign.START -> if (para.isRtl) TextAlign.Right else TextAlign.Left
    }

    val annotated: AnnotatedString = remember(para, fontScaleFactor) {
        buildAnnotatedString {
            val bullet = para.bullet
            if (!bullet.isNullOrBlank()) {
                val leadColor = para.runs.firstOrNull()?.colorArgb ?: 0xFF1E293B.toInt()
                val leadSize = (para.runs.firstOrNull()?.fontSizeSp ?: 14f) * fontScaleFactor
                pushStyle(
                    SpanStyle(
                        color = Color(leadColor),
                        fontSize = leadSize.coerceIn(7f, 44f).sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                append("$bullet ")
                pop()
            }
            for (run in para.runs) {
                val scaledSp = (run.fontSizeSp * fontScaleFactor).coerceIn(7f, 46f).sp
                pushStyle(
                    SpanStyle(
                        color = Color(run.colorArgb),
                        fontSize = scaledSp,
                        fontWeight = if (run.bold) FontWeight.Bold else FontWeight.Normal,
                        fontStyle = if (run.italic) FontStyle.Italic else FontStyle.Normal,
                        textDecoration = if (run.underline) TextDecoration.Underline else TextDecoration.None
                    )
                )
                append(run.text)
                pop()
            }
        }
    }

    val startPad = (para.indentLevel * 12f * fontScaleFactor).dp
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Text(
            text = annotated,
            textAlign = align,
            lineHeight = ((para.runs.maxOfOrNull { it.fontSizeSp } ?: 14f) * fontScaleFactor * 1.24f)
                .coerceIn(9f, 54f).sp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = startPad)
        )
    }
}
