@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.example.ui.components.office

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.SpeakerNotes
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.domain.office.OfficeTextAlign
import com.example.domain.office.OfficeWpsHtmlEngine
import com.example.domain.office.PptxParagraph
import com.example.domain.office.PptxPresentation
import com.example.domain.office.PptxShapeKind
import com.example.domain.office.PptxSlide
import com.example.domain.office.PptxSlideElement
import com.example.ui.theme.ScholarRadius
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.min

/**
 * Offline visual PowerPoint (.pptx) slide deck viewer using proportional HTML5+SVG WPS deck layout
 * by default with a 1-tap Compose Card Deck toggle, speaker notes, slide grid navigator, search, and presentation mode.
 */
@Composable
internal fun PptxSlideDeckViewer(
    presentation: PptxPresentation,
    currentPageNumber: Int,
    isAr: Boolean,
    onSelectPage: (Int) -> Unit,
    onOpenExternally: (() -> Unit)? = null,
    isFullscreen: Boolean = false,
    onToggleFullscreen: (() -> Unit)? = null,
    docKey: String = "",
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

    val slideBaseWidthPt = remember(presentation.slideWidthEmu) {
        (presentation.slideWidthEmu / 12_700f).coerceIn(480f, 1400f)
    }

    val isSystemDark = MaterialTheme.colorScheme.surface.let {
        (0.299f * it.red + 0.587f * it.green + 0.114f * it.blue) < 0.45f
    }
    var useWpsWebView by remember { mutableStateOf(!isRobolectricRuntime()) }
    var jsCommand by remember(docKey) { mutableStateOf<String?>(null) }
    var jsCommandNonce by remember(docKey) { mutableLongStateOf(0L) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var zoomScale by remember(docKey) { mutableFloatStateOf(1f) }
    var panOffset by remember(docKey) { mutableStateOf(Offset.Zero) }
    var expandedNotesSlide by remember(docKey) { mutableIntStateOf(-1) }
    var lastScrolledFromExternal by remember(docKey) { mutableIntStateOf(-1) }
    var showSlideGrid by remember(docKey) { mutableStateOf(false) }
    var showSearch by remember(docKey) { mutableStateOf(false) }
    var searchQuery by remember(docKey) { mutableStateOf("") }
    var showPresentationMode by remember(docKey) { mutableStateOf(false) }

    fun dispatchJs(cmd: String) {
        jsCommand = cmd
        jsCommandNonce++
    }

    fun jumpToSlide(slideNum: Int) {
        onSelectPage(slideNum)
        if (useWpsWebView) {
            dispatchJs("if(window.wpsScrollToSlide) wpsScrollToSlide($slideNum);")
        } else {
            scope.launch { listState.animateScrollToItem((slideNum - 1).coerceIn(0, slides.lastIndex)) }
        }
    }

    LaunchedEffect(searchQuery, useWpsWebView) {
        if (useWpsWebView) {
            dispatchJs("if(window.wpsSearch) wpsSearch(${JSONObject.quote(searchQuery.trim())});")
        }
    }

    val matchingSlides = remember(slides, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) emptyList()
        else slides.filter { slide ->
            slide.speakerNotes.contains(q, ignoreCase = true) ||
                slide.elements.any { el ->
                    when (el) {
                        is PptxSlideElement.Shape -> el.paragraphs.any { p ->
                            p.runs.any { it.text.contains(q, ignoreCase = true) }
                        }
                        is PptxSlideElement.Table -> el.rows.any { row ->
                            row.any { cell -> cell.paragraphs.any { p -> p.runs.any { it.text.contains(q, ignoreCase = true) } } }
                        }
                        is PptxSlideElement.Chart -> el.title.contains(q, ignoreCase = true)
                        else -> false
                    }
                }
        }
    }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val next = (zoomScale * zoomChange).coerceIn(1f, 3.0f)
        zoomScale = next
        val maxPanX = 680f * (next - 1f).coerceAtLeast(0f)
        val maxPanY = 460f * (next - 1f).coerceAtLeast(0f)
        panOffset = if (next > 1.02f) {
            Offset(
                x = (panOffset.x + panChange.x).coerceIn(-maxPanX, maxPanX),
                y = (panOffset.y + panChange.y).coerceIn(-maxPanY, maxPanY)
            )
        } else {
            Offset.Zero
        }
    }

    LaunchedEffect(currentPageNumber, slides.size, useWpsWebView) {
        val targetSlide = currentPageNumber.coerceIn(1, slides.size)
        val targetIdx = targetSlide - 1
        if (lastScrolledFromExternal != currentPageNumber) {
            lastScrolledFromExternal = currentPageNumber
            if (useWpsWebView) {
                if (targetSlide > 1) {
                    dispatchJs("if(window.wpsScrollToSlide) wpsScrollToSlide($targetSlide);")
                }
            } else if (listState.firstVisibleItemIndex != targetIdx) {
                runCatching { listState.animateScrollToItem(targetIdx) }
            }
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .testTag("pptx_slide_deck_viewer")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (showSearch) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                placeholder = { Text(if (isAr) "ابحث في الشرائح والملاحظات..." else "Search slides & speaker notes...") },
                                trailingIcon = {
                                    IconButton(onClick = {
                                        if (searchQuery.isNotEmpty()) searchQuery = "" else showSearch = false
                                    }) {
                                        Icon(Icons.Rounded.Close, contentDescription = if (isAr) "مسح" else "Clear")
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pptx_search_input")
                            )
                        }
                        if (searchQuery.isNotBlank()) {
                            if (matchingSlides.isEmpty()) {
                                Text(
                                    text = if (isAr) "لا توجد نتائج مطابقة" else "No matching slides",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                                )
                            } else {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    itemsIndexed(matchingSlides, key = { _, s -> "hit_${s.slideNumber}" }) { _, s ->
                                        Surface(
                                            onClick = { jumpToSlide(s.slideNumber) },
                                            shape = RoundedCornerShape(ScholarRadius.sm),
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Text(
                                                text = if (isAr) "شريحة ${s.slideNumber}" else "Slide ${s.slideNumber}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    }
                }
            }

            if (useWpsWebView) {
                val stableId = docKey.ifBlank { presentation.hashCode().toString() }
                val htmlKey = "pptx_${stableId}_${isSystemDark}_$isAr"
                val cachedHtml = remember(htmlKey) {
                    com.example.domain.office.OfficeDocumentCache.getHtml(htmlKey)
                }
                val pptxHtml by androidx.compose.runtime.produceState<String?>(
                    initialValue = cachedHtml,
                    htmlKey,
                    presentation
                ) {
                    if (cachedHtml != null) {
                        value = cachedHtml
                        return@produceState
                    }
                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        OfficeWpsHtmlEngine.buildPptxHtml(
                            presentation = presentation,
                            isSystemDark = isSystemDark,
                            isAr = isAr
                        ).also {
                            com.example.domain.office.OfficeDocumentCache.putHtml(htmlKey, it)
                        }
                    }
                }
                val readyHtml = pptxHtml
                if (readyHtml != null) {
                    OfficeWpsWebView(
                        htmlContent = readyHtml,
                        htmlKey = htmlKey,
                        jsCommand = jsCommand,
                        jsCommandNonce = jsCommandNonce,
                        testTagName = "pptx_wps_webview",
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.material3.CircularProgressIndicator(strokeWidth = 2.dp)
                    }
                }
            } else LazyColumn(
                state = listState,
                userScrollEnabled = zoomScale <= 1.05f,
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                zoomScale = if (zoomScale > 1.2f) 1f else 1.85f
                                panOffset = Offset.Zero
                            }
                        )
                    }
                    .transformable(state = transformState, canPan = { zoomScale > 1.02f })
            ) {
                itemsIndexed(slides, key = { _, s -> "slide_${s.slideNumber}" }) { _, slide ->
                    val isCurrentSlide = slide.slideNumber == safeCurrent
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 920.dp)
                            .graphicsLayer {
                                scaleX = if (isCurrentSlide) zoomScale else 1f
                                scaleY = if (isCurrentSlide) zoomScale else 1f
                                translationX = if (isCurrentSlide) panOffset.x else 0f
                                translationY = if (isCurrentSlide) panOffset.y else 0f
                            },
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = buildString {
                                    append(if (isAr) "شريحة ${slide.slideNumber} / ${slides.size}" else "Slide ${slide.slideNumber} / ${slides.size}")
                                    val title = slide.inferredTitle
                                    if (title.isNotBlank()) append(" • $title")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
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
                                    },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.SpeakerNotes,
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
                            slideBaseWidthPt = slideBaseWidthPt,
                            isSelected = isCurrentSlide,
                            isAr = isAr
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
        }

        // Floating slide navigation & tools capsule
        if (!isFullscreen) Surface(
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
                    onClick = { jumpToSlide((safeCurrent - 1).coerceAtLeast(1)) },
                    enabled = safeCurrent > 1
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = if (isAr) "الشريحة السابقة" else "Previous slide"
                    )
                }

                Surface(
                    onClick = { showSlideGrid = true },
                    shape = RoundedCornerShape(ScholarRadius.pill),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = "$safeCurrent / ${slides.size}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                IconButton(
                    onClick = { jumpToSlide((safeCurrent + 1).coerceAtMost(slides.size)) },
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
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .minimumInteractiveComponentSize()
                    ) {
                        Text(
                            text = "${(zoomScale * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                } else if (slides.size in 2..12) {
                    // Decorative visual indicator dots; tap counter or Grid button to pick any slide
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.padding(horizontal = 4.dp)
                    ) {
                        slides.forEachIndexed { idx, _ ->
                            val isCurrent = (idx + 1) == safeCurrent
                            Box(
                                modifier = Modifier
                                    .size(width = if (isCurrent) 16.dp else 6.dp, height = 6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isCurrent) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant
                                    )
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { showSearch = !showSearch },
                    modifier = Modifier.testTag("pptx_search_toggle_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = if (isAr) "بحث في الشرائح" else "Search slides"
                    )
                }

                IconButton(
                    onClick = { showSlideGrid = true },
                    modifier = Modifier.testTag("pptx_grid_toggle_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GridView,
                        contentDescription = if (isAr) "عرض شبكة الشرائح" else "Slide overview"
                    )
                }

                Surface(
                    onClick = { useWpsWebView = !useWpsWebView },
                    shape = RoundedCornerShape(ScholarRadius.pill),
                    color = if (useWpsWebView) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("pptx_wps_mode_toggle_button")
                ) {
                    Text(
                        text = if (useWpsWebView) "WPS" else if (isAr) "بطاقات" else "Cards",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (useWpsWebView) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }

                if (onOpenExternally != null) {
                    IconButton(
                        onClick = onOpenExternally,
                        modifier = Modifier.testTag("office_open_external_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = if (isAr) "فتح بتطبيق خارجي" else "Open in external app",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                IconButton(
                    onClick = { onToggleFullscreen?.invoke() ?: run { showPresentationMode = true } },
                    modifier = Modifier.testTag("pptx_fullscreen_present_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Fullscreen,
                        contentDescription = if (isAr) "وضع العرض الكامل" else "Presentation mode"
                    )
                }
            }
        }

        if (showSlideGrid) {
            Dialog(
                onDismissRequest = { showSlideGrid = false },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.lg),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isAr) "جميع الشرائح (${slides.size})" else "All Slides (${slides.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(onClick = { showSlideGrid = false }) {
                                Icon(Icons.Rounded.Close, contentDescription = if (isAr) "إغلاق" else "Close")
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 156.dp),
                            contentPadding = PaddingValues(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            itemsIndexed(slides, key = { _, s -> "grid_${s.slideNumber}" }) { idx, s ->
                                val isCurrent = s.slideNumber == safeCurrent
                                Surface(
                                    onClick = {
                                        showSlideGrid = false
                                        jumpToSlide(s.slideNumber)
                                    },
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(
                                        width = if (isCurrent) 1.5.dp else 0.75.dp,
                                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "#${s.slideNumber}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            if (s.speakerNotes.isNotBlank()) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.SpeakerNotes,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(14.dp),
                                                    tint = MaterialTheme.colorScheme.secondary
                                                )
                                            }
                                        }
                                        Text(
                                            text = s.inferredTitle.ifBlank {
                                                if (isAr) "شريحة ${s.slideNumber}" else "Slide ${s.slideNumber}"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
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
                                slideBaseWidthPt = slideBaseWidthPt,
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

@Composable
private fun PptxSlideCanvasCard(
    slide: PptxSlide,
    aspectRatio: Float,
    slideBaseWidthPt: Float,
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
        // Proportionally scales OOXML point sizes to rendered slide width (handles both 4:3 720pt and 16:9 960pt)
        val fontScaleFactor = (slideW.value / slideBaseWidthPt).coerceIn(0.32f, 1.45f)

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
                                .graphicsLayer {
                                    scaleX = if (element.flipH) -1f else 1f
                                    scaleY = if (element.flipV) -1f else 1f
                                }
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

    val verticalAlignment: Alignment = when (element.verticalAlign) {
        "ctr" -> Alignment.CenterStart
        "b" -> Alignment.BottomStart
        else -> if (element.verticalCenter) Alignment.CenterStart else Alignment.TopStart
    }
    val vectorVerticalAlignment: Alignment = when (element.verticalAlign) {
        "ctr" -> Alignment.Center
        "b" -> Alignment.BottomCenter
        else -> if (element.verticalCenter) Alignment.Center else Alignment.TopCenter
    }
    val padStart = (element.insetLeftPt * fontScaleFactor).coerceIn(0f, 36f).dp
    val padTop = (element.insetTopPt * fontScaleFactor).coerceIn(0f, 28f).dp
    val padEnd = (element.insetRightPt * fontScaleFactor).coerceIn(0f, 36f).dp
    val padBottom = (element.insetBottomPt * fontScaleFactor).coerceIn(0f, 28f).dp
    val effectiveFontScale = fontScaleFactor * element.fontScale.coerceIn(0.45f, 1.35f)

    if (isVectorShape) {
        val density = LocalDensity.current
        val strokePx = with(density) { (element.strokeWidthPt * fontScaleFactor).coerceAtLeast(0.7f).dp.toPx() }
        Box(
            modifier = Modifier
                .offset(x = x, y = y)
                .size(width = w, height = h)
                .rotate(element.rotationDeg),
            contentAlignment = vectorVerticalAlignment
        ) {
            PptxVectorShapeBackdrop(element = element, strokeWidthPx = strokePx)
            if (element.paragraphs.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = padStart, top = padTop, end = padEnd, bottom = padBottom)
                ) {
                    for (para in element.paragraphs) {
                        PptxParagraphView(
                            para = para,
                            fontScaleFactor = effectiveFontScale,
                            lineSpacingReduction = element.lineSpacingReduction,
                            wrapText = element.wrapText
                        )
                    }
                }
            }
        }
        return
    }

    val shape: Shape = when (element.kind) {
        PptxShapeKind.ROUND_RECT -> {
            val radiusDp = (min(w.value, h.value) * element.cornerRadiusRatio.coerceIn(0.03f, 0.45f)).dp
            RoundedCornerShape(radiusDp)
        }
        PptxShapeKind.ELLIPSE -> CircleShape
        else -> RoundedCornerShape(0.dp)
    }

    val fillCol = element.fillColorArgb?.let { Color(it) }
    val gradEndCol = element.gradientEndColorArgb?.let { Color(it) }
    val fillModifier = when {
        fillCol != null && gradEndCol != null -> Modifier.background(Brush.verticalGradient(listOf(fillCol, gradEndCol)))
        fillCol != null -> Modifier.background(fillCol)
        else -> Modifier
    }

    val boxMod = Modifier
        .offset(x = x, y = y)
        .size(width = w, height = h)
        .rotate(element.rotationDeg)
        .clip(shape)
        .then(fillModifier)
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
        modifier = boxMod.padding(start = padStart, top = padTop, end = padEnd, bottom = padBottom),
        contentAlignment = verticalAlignment
    ) {
        if (element.paragraphs.isNotEmpty()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                for (para in element.paragraphs) {
                    PptxParagraphView(
                        para = para,
                        fontScaleFactor = effectiveFontScale,
                        lineSpacingReduction = element.lineSpacingReduction,
                        wrapText = element.wrapText
                    )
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
            .background(Color.White.copy(alpha = 0.94f))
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
                    if (cell.isMergedContinuation) return@forEachIndexed
                    val spannedWeight = (colIdx until (colIdx + cell.colSpan).coerceAtMost(colCount))
                        .sumOf { idx -> (element.columnWeights.getOrNull(idx) ?: (1f / colCount)).toDouble() }
                        .toFloat()
                        .coerceAtLeast(0.05f)
                    val cellAlign = when (cell.verticalAlign) {
                        "t" -> Alignment.TopStart
                        "b" -> Alignment.BottomStart
                        else -> Alignment.CenterStart
                    }
                    Box(
                        modifier = Modifier
                            .weight(spannedWeight)
                            .fillMaxHeight()
                            .then(
                                if (cell.fillColorArgb != null) Modifier.background(Color(cell.fillColorArgb))
                                else Modifier
                            )
                            .border(0.5.dp, Color(cell.borderColorArgb ?: 0xFFCBD5E1.toInt()))
                            .padding((3f * fontScaleFactor).dp),
                        contentAlignment = cellAlign
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            for (para in cell.paragraphs) {
                                PptxParagraphView(para = para, fontScaleFactor = fontScaleFactor * 0.94f)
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
    fontScaleFactor: Float,
    lineSpacingReduction: Float = 0f,
    wrapText: Boolean = true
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
                val scaledSp = (run.fontSizeSp * fontScaleFactor).coerceIn(7f, 48f).sp
                val decoration = when {
                    run.underline && run.strike -> TextDecoration.combine(
                        listOf(TextDecoration.Underline, TextDecoration.LineThrough)
                    )
                    run.underline -> TextDecoration.Underline
                    run.strike -> TextDecoration.LineThrough
                    else -> TextDecoration.None
                }
                pushStyle(
                    SpanStyle(
                        color = Color(run.colorArgb),
                        fontSize = scaledSp,
                        fontWeight = if (run.bold) FontWeight.Bold else FontWeight.Normal,
                        fontStyle = if (run.italic) FontStyle.Italic else FontStyle.Normal,
                        textDecoration = decoration
                    )
                )
                append(run.text)
                pop()
            }
        }
    }

    val startPad = if (para.marginLeftPt > 0f) {
        (para.marginLeftPt * fontScaleFactor).coerceIn(0f, 96f).dp
    } else {
        (para.indentLevel * 12f * fontScaleFactor).dp
    }
    val topPad = (para.spaceBeforePt * fontScaleFactor).coerceIn(0f, 24f).dp
    val bottomPad = (para.spaceAfterPt * fontScaleFactor).coerceIn(0f, 24f).dp
    val lineMult = (para.lineSpacingMultiplier - lineSpacingReduction).coerceIn(0.95f, 2.5f)
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Text(
            text = annotated,
            textAlign = align,
            softWrap = wrapText,
            lineHeight = ((para.runs.maxOfOrNull { it.fontSizeSp } ?: 14f) * fontScaleFactor * lineMult)
                .coerceIn(8.5f, 58f).sp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = startPad, top = topPad, bottom = bottomPad)
        )
    }
}
