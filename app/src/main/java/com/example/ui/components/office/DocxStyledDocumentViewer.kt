@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.example.ui.components.office

import com.example.ui.components.KnowraMenuItem as DropdownMenuItem
import com.example.ui.components.KnowraMenu as DropdownMenu
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.ecosystem.DocxPaperTheme
import com.example.domain.office.DocxBlock
import com.example.domain.office.DocxDocument
import com.example.domain.office.OfficeTextAlign
import com.example.domain.office.OfficeWpsHtmlEngine
import com.example.ui.theme.ScholarRadius
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Professional offline Word (.docx) document viewer offering WPS-Office paginated WebView layout
 * by default with an instant Mobile Reflow toggle, Light/Sepia/Dark paper themes, outline drawer,
 * in-document search, and external opener.
 */
@Composable
internal fun DocxStyledDocumentViewer(
    document: DocxDocument,
    isAr: Boolean,
    currentPageNumber: Int = 1,
    initialPaperTheme: DocxPaperTheme = DocxPaperTheme.AUTO,
    onOpenExternally: (() -> Unit)? = null,
    isFullscreen: Boolean = false,
    onToggleFullscreen: (() -> Unit)? = null,
    docKey: String = "",
    modifier: Modifier = Modifier
) {
    if (document.blocks.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = if (isAr) "المستند فارغ أو تعذّرت قراءة تنسيقه." else "${com.example.core.uiLabel("Document is empty or unreadable")}.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val isSystemDark = LocalOfficeNight.current ?: MaterialTheme.colorScheme.surface.let {
        (0.299f * it.red + 0.587f * it.green + 0.114f * it.blue) < 0.45f
    }
    var useWpsWebView by remember(docKey) { mutableStateOf(!isRobolectricRuntime()) }
    var paperTheme by remember(docKey, initialPaperTheme) { mutableStateOf(initialPaperTheme) }
    var showSearch by remember(docKey) { mutableStateOf(false) }
    var showOutline by remember(docKey) { mutableStateOf(false) }
    var showMoreMenu by remember(docKey) { mutableStateOf(false) }
    var searchQuery by remember(docKey) { mutableStateOf("") }
    var activeMatchCursor by remember(docKey) { mutableIntStateOf(0) }
    var webSearchTotal by remember(docKey) { mutableIntStateOf(0) }
    var webSearchCursor by remember(docKey) { mutableIntStateOf(0) }
    var jsCommand by remember(docKey) { mutableStateOf<String?>(null) }
    var jsCommandNonce by remember(docKey) { mutableLongStateOf(0L) }
    var textScale by remember(docKey) { mutableFloatStateOf(1f) }
    val transformState = rememberTransformableState { zoomChange, _, _ ->
        textScale = (textScale * zoomChange).coerceIn(0.8f, 1.9f)
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    fun dispatchJs(cmd: String) {
        jsCommand = cmd
        jsCommandNonce++
    }

    LaunchedEffect(currentPageNumber, useWpsWebView, docKey) {
        if (useWpsWebView && currentPageNumber > 1) {
            dispatchJs("document.getElementById('wps-page-$currentPageNumber')?.scrollIntoView()")
        }
    }

    LaunchedEffect(isSystemDark) { if (isSystemDark) paperTheme = DocxPaperTheme.AUTO }
    val effectiveDark = paperTheme == DocxPaperTheme.DARK || (paperTheme == DocxPaperTheme.AUTO && isSystemDark)
    val paperBg = when (paperTheme) {
        DocxPaperTheme.LIGHT -> Color.White
        DocxPaperTheme.SEPIA -> Color(0xFFF6EFE2)
        DocxPaperTheme.DARK -> Color(0xFF171B22)
        DocxPaperTheme.AUTO -> if (isSystemDark) Color(0xFF171B22) else Color.White
    }
    val paperBorder = when (paperTheme) {
        DocxPaperTheme.SEPIA -> Color(0xFFD8CBB2)
        else -> if (effectiveDark) Color(0xFF2D3542) else Color(0xFFCBD5E1)
    }
    val defaultBodyInk = if (effectiveDark) Color(0xFFE2E8F0) else Color(0xFF1E293B)
    val defaultHeadingInk = if (effectiveDark) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val linkInk = if (effectiveDark) Color(0xFF60A5FA) else Color(0xFF2563EB)

    val outlineItems = remember(document) { document.outline }
    val headerSlotCount = if (document.headers.isNotEmpty()) 1 else 0
    val matchingBlockIndices = remember(document, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) emptyList()
        else document.blocks.mapIndexedNotNull { idx, block ->
            val hits = when (block) {
                is DocxBlock.Paragraph -> block.runs.joinToString("") { it.text }.contains(q, ignoreCase = true)
                is DocxBlock.Table -> block.rows.any { row ->
                    row.any { cell ->
                        cell.paragraphs.any { p -> p.runs.joinToString("") { it.text }.contains(q, ignoreCase = true) }
                    }
                }
                else -> false
            }
            if (hits) idx else null
        }
    }

    LaunchedEffect(searchQuery, useWpsWebView) {
        activeMatchCursor = 0
        if (useWpsWebView) {
            val q = searchQuery.trim()
            dispatchJs("if(window.wpsSearch) wpsSearch(${JSONObject.quote(q)});")
        }
    }

    fun scrollToBlockIndex(blockIndex: Int) {
        if (useWpsWebView) {
            dispatchJs("if(window.wpsScrollToBlock) wpsScrollToBlock($blockIndex);")
            return
        }
        val targetListIndex = (headerSlotCount + blockIndex).coerceIn(0, (headerSlotCount + document.blocks.lastIndex).coerceAtLeast(0))
        scope.launch {
            listState.animateScrollToItem(targetListIndex)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .then(
                if (!useWpsWebView) {
                    Modifier
                        .pointerInput(docKey) {
                            detectTapGestures(onDoubleTap = { textScale = if (textScale > 1.15f) 1f else 1.35f })
                        }
                        .transformable(state = transformState, canPan = { false })
                } else {
                    Modifier
                }
            )
            .testTag("docx_visual_viewer")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Word Reader Toolbar: Search, Outline, Font Size, Paper Theme, WPS Mode, External & Fullscreen
            if (!isFullscreen) Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = { showSearch = !showSearch },
                            modifier = Modifier.testTag("docx_search_toggle_button")
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = if (isAr) "بحث" else com.example.core.uiLabel("Search"))
                        }
                        if (outlineItems.isNotEmpty()) {
                            IconButton(
                                onClick = { showOutline = !showOutline },
                                modifier = Modifier.testTag("docx_outline_toggle_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = if (isAr) "فهرس العناوين" else com.example.core.uiLabel("Outline"))
                            }
                        }
                        if (onToggleFullscreen != null) {
                            IconButton(
                                onClick = onToggleFullscreen,
                                modifier = Modifier.testTag("docx_fullscreen_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Fullscreen,
                                    contentDescription = if (isAr) "ملء الشاشة" else com.example.core.uiLabel("Fullscreen"),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Box {
                            IconButton(
                                onClick = { showMoreMenu = true },
                                modifier = Modifier.testTag("docx_more_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = if (isAr) "المزيد من الخيارات" else com.example.core.uiLabel("More options"),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false }
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { textScale = (textScale - 0.1f).coerceAtLeast(0.8f) },
                                        enabled = textScale > 0.82f,
                                        modifier = Modifier.testTag("docx_zoom_out_button")
                                    ) {
                                        Icon(Icons.Rounded.Remove, contentDescription = if (isAr) "تصغير النص" else com.example.core.uiLabel("Decrease text size"))
                                    }
                                    Text(
                                        text = "${(textScale * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 2.dp)
                                    )
                                    IconButton(
                                        onClick = { textScale = (textScale + 0.1f).coerceAtMost(1.9f) },
                                        enabled = textScale < 1.88f,
                                        modifier = Modifier.testTag("docx_zoom_in_button")
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = if (isAr) "تكبير النص" else com.example.core.uiLabel("Increase text size"))
                                    }
                                }
                                ReaderLayoutItem(isAr, useWpsWebView, "docx", "انسيابي", "Reflow") {
                                    useWpsWebView = !useWpsWebView
                                    showMoreMenu = false
                                }
                                listOf(
                                    DocxPaperTheme.LIGHT to (if (isAr) "ورقة فاتحة" else com.example.core.uiLabel("Paper: Light")),
                                    DocxPaperTheme.SEPIA to (if (isAr) "ورقة سيبيا" else com.example.core.uiLabel("Paper: Sepia")),
                                    DocxPaperTheme.DARK to (if (isAr) "ورقة ليلية" else com.example.core.uiLabel("Paper: Dark"))
                                ).forEach { (themeOpt, label) ->
                                    val selected = paperTheme == themeOpt
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (selected) "✓ $label" else label,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        onClick = {
                                            paperTheme = themeOpt
                                            showMoreMenu = false
                                        }
                                    )
                                }
                                if (onOpenExternally != null) {
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text(if (isAr) "فتح بتطبيق خارجي" else com.example.core.uiLabel("Open in external app")) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            onOpenExternally()
                                        },
                                        modifier = Modifier.testTag("office_open_external_button")
                                    )
                                }
                            }
                        }
                    }
                    if (showSearch) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                placeholder = { Text(if (isAr) "ابحث داخل المستند..." else "${com.example.core.uiLabel("Search document")}...") },
                                trailingIcon = if (searchQuery.isNotEmpty()) {
                                    {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(Icons.Rounded.Close, contentDescription = if (isAr) "مسح" else com.example.core.uiLabel("Clear"))
                                        }
                                    }
                                } else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("docx_search_input")
                            )
                            if (searchQuery.isNotBlank()) {
                                val count = if (useWpsWebView) webSearchTotal else matchingBlockIndices.size
                                val displayCursor = when {
                                    count == 0 -> 0
                                    useWpsWebView -> webSearchCursor.coerceIn(1, count)
                                    else -> activeMatchCursor.coerceIn(0, count - 1) + 1
                                }
                                Text(
                                    text = "$displayCursor/$count",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                IconButton(
                                    onClick = {
                                        if (useWpsWebView) {
                                            if (webSearchTotal > 0) {
                                                val prevZeroBased = (webSearchCursor - 2 + webSearchTotal) % webSearchTotal
                                                dispatchJs("if(window.wpsJumpMatch) wpsJumpMatch($prevZeroBased);")
                                            }
                                        } else if (matchingBlockIndices.isNotEmpty()) {
                                            activeMatchCursor = (activeMatchCursor - 1 + matchingBlockIndices.size) % matchingBlockIndices.size
                                            scrollToBlockIndex(matchingBlockIndices[activeMatchCursor])
                                        }
                                    },
                                    enabled = count > 0
                                ) {
                                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = if (isAr) "النتيجة السابقة" else com.example.core.uiLabel("Previous match"))
                                }
                                IconButton(
                                    onClick = {
                                        if (useWpsWebView) {
                                            if (webSearchTotal > 0) {
                                                val nextZeroBased = webSearchCursor % webSearchTotal
                                                dispatchJs("if(window.wpsJumpMatch) wpsJumpMatch($nextZeroBased);")
                                            }
                                        } else if (matchingBlockIndices.isNotEmpty()) {
                                            activeMatchCursor = (activeMatchCursor + 1) % matchingBlockIndices.size
                                            scrollToBlockIndex(matchingBlockIndices[activeMatchCursor])
                                        }
                                    },
                                    enabled = count > 0
                                ) {
                                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = if (isAr) "النتيجة التالية" else com.example.core.uiLabel("Next match"))
                                }
                            }
                        }
                    }
                    if (showOutline && outlineItems.isNotEmpty()) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(outlineItems, key = { "docx_out_${it.blockIndex}" }) { item ->
                                Surface(
                                    onClick = {
                                        showOutline = false
                                        scrollToBlockIndex(item.blockIndex)
                                    },
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .widthIn(max = 200.dp)
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                }
            }

            if (useWpsWebView) {
                val stableId = docKey.ifBlank { document.hashCode().toString() }
                val htmlKey = "docx_${stableId}_${paperTheme.name}_${isSystemDark}_${isAr}_${(textScale * 100).toInt()}"
                val cachedHtml = remember(htmlKey) {
                    com.example.domain.office.OfficeDocumentCache.getHtml(htmlKey)
                }
                val docxHtml by androidx.compose.runtime.produceState<String?>(
                    initialValue = cachedHtml,
                    htmlKey,
                    document
                ) {
                    if (cachedHtml != null) {
                        value = cachedHtml
                        return@produceState
                    }
                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        OfficeWpsHtmlEngine.buildDocxHtml(
                            document = document,
                            paperTheme = paperTheme,
                            isSystemDark = isSystemDark,
                            isAr = isAr,
                            fontScale = textScale
                        ).also {
                            com.example.domain.office.OfficeDocumentCache.putHtml(htmlKey, it)
                        }
                    }
                }
                val readyHtml = docxHtml
                if (readyHtml != null) {
                    OfficeWpsWebView(
                        htmlContent = readyHtml,
                        htmlKey = htmlKey,
                        jsCommand = jsCommand,
                        jsCommandNonce = jsCommandNonce,
                        onSearchResults = { total, cur ->
                            webSearchTotal = total
                            webSearchCursor = cur
                        },
                        testTagName = "docx_wps_webview",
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
            } else SelectionContainer(modifier = Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 72.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                ) {
                    if (document.headers.isNotEmpty()) {
                        item(key = "docx_headers") {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = paperBg.copy(alpha = 0.9f),
                                border = BorderStroke(0.5.dp, paperBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 780.dp)
                                    .padding(bottom = 8.dp)
                            ) {
                                Text(
                                    text = document.headers.joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = defaultBodyInk.copy(alpha = 0.65f),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    itemsIndexed(
                        items = document.blocks,
                        key = { idx, _ -> "docx_block_$idx" }
                    ) { idx, block ->
                        if (block is DocxBlock.PageBreak) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 780.dp)
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HorizontalDivider(modifier = Modifier.weight(1f), color = paperBorder)
                                Surface(
                                    shape = RoundedCornerShape(ScholarRadius.pill),
                                    color = paperBg.copy(alpha = 0.92f),
                                    border = BorderStroke(0.5.dp, paperBorder)
                                ) {
                                    Text(
                                        text = if (isAr) "صفحة ${block.pageIndexAfter}" else "${com.example.core.uiLabel("Page")} ${block.pageIndexAfter}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = defaultBodyInk.copy(alpha = 0.7f),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                    )
                                }
                                HorizontalDivider(modifier = Modifier.weight(1f), color = paperBorder)
                            }
                        } else {
                            val prevIsPageBreak = idx == 0 || document.blocks[idx - 1] is DocxBlock.PageBreak
                            val nextIsPageBreak = idx == document.blocks.lastIndex || document.blocks[idx + 1] is DocxBlock.PageBreak
                            val topCorner = if (prevIsPageBreak) 10.dp else 0.dp
                            val botCorner = if (nextIsPageBreak) 10.dp else 0.dp
                            val cardShape = RoundedCornerShape(
                                topStart = topCorner,
                                topEnd = topCorner,
                                bottomStart = botCorner,
                                bottomEnd = botCorner
                            )
                            val isActiveMatch = searchQuery.isNotBlank() &&
                                matchingBlockIndices.getOrNull(activeMatchCursor) == idx

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 780.dp)
                                    .clip(cardShape)
                                    .background(if (isActiveMatch) paperBg.copy(alpha = 0.95f) else paperBg)
                                    .drawBehind {
                                        val strokePx = 0.8.dp.toPx()
                                        // Side paper borders
                                        drawLine(paperBorder, Offset(0f, 0f), Offset(0f, size.height), strokePx)
                                        drawLine(paperBorder, Offset(size.width, 0f), Offset(size.width, size.height), strokePx)
                                        if (prevIsPageBreak) {
                                            drawLine(paperBorder, Offset(0f, 0f), Offset(size.width, 0f), strokePx)
                                        }
                                        if (nextIsPageBreak) {
                                            drawLine(paperBorder, Offset(0f, size.height), Offset(size.width, size.height), strokePx)
                                        }
                                    }
                                    .padding(
                                        start = 24.dp,
                                        end = 24.dp,
                                        top = if (prevIsPageBreak) 24.dp else 4.dp,
                                        bottom = if (nextIsPageBreak) 24.dp else 4.dp
                                    )
                            ) {
                                when (block) {
                                    is DocxBlock.Paragraph -> DocxParagraphView(
                                        para = block,
                                        textScale = textScale,
                                        defaultBodyInk = defaultBodyInk,
                                        defaultHeadingInk = defaultHeadingInk,
                                        linkInk = linkInk,
                                        paperBorder = paperBorder,
                                        highlightQuery = searchQuery.trim()
                                    )
                                    is DocxBlock.Image -> DocxImageView(block, paperBorder)
                                    is DocxBlock.Table -> DocxTableView(
                                        table = block,
                                        textScale = textScale,
                                        effectiveDark = effectiveDark,
                                        paperBorder = paperBorder,
                                        defaultBodyInk = defaultBodyInk,
                                        defaultHeadingInk = defaultHeadingInk,
                                        linkInk = linkInk,
                                        highlightQuery = searchQuery.trim()
                                    )
                                    is DocxBlock.PageBreak -> Unit
                                }
                            }
                        }
                    }

                    if (document.footers.isNotEmpty()) {
                        item(key = "docx_footers") {
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = paperBg.copy(alpha = 0.9f),
                                border = BorderStroke(0.5.dp, paperBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 780.dp)
                            ) {
                                Text(
                                    text = document.footers.joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = defaultBodyInk.copy(alpha = 0.65f),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!useWpsWebView && (textScale > 1.05f || textScale < 0.95f)) {
            Surface(
                onClick = { textScale = 1f },
                shape = RoundedCornerShape(ScholarRadius.pill),
                color = MaterialTheme.colorScheme.primaryContainer,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp)
                    .minimumInteractiveComponentSize()
            ) {
                Text(
                    text = "${(textScale * 100).toInt()}% • ${if (isAr) "إعادة الضبط" else com.example.core.uiLabel("Reset")}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun DocxParagraphView(
    para: DocxBlock.Paragraph,
    textScale: Float,
    defaultBodyInk: Color,
    defaultHeadingInk: Color,
    linkInk: Color,
    paperBorder: Color,
    highlightQuery: String = ""
) {
    val baseSp = when (para.headingLevel) {
        1 -> 22f
        2 -> 18.5f
        3 -> 16f
        4 -> 14.5f
        else -> 13.5f
    }
    val isHeading = para.headingLevel > 0
    val direction = if (para.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val align = when (para.align) {
        OfficeTextAlign.CENTER -> TextAlign.Center
        OfficeTextAlign.END -> TextAlign.End
        OfficeTextAlign.JUSTIFY -> TextAlign.Justify
        OfficeTextAlign.START -> if (para.isRtl) TextAlign.Right else TextAlign.Left
    }

    val annotated: AnnotatedString = remember(para, textScale, baseSp, defaultBodyInk, defaultHeadingInk, linkInk, highlightQuery) {
        buildAnnotatedString {
            if (!para.bulletPrefix.isNullOrBlank()) {
                pushStyle(
                    SpanStyle(
                        color = defaultHeadingInk,
                        fontSize = (baseSp * textScale).sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                append("${para.bulletPrefix}  ")
                pop()
            }
            for (run in para.runs) {
                val deco = when {
                    run.underline && run.strike -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                    run.underline -> TextDecoration.Underline
                    run.strike -> TextDecoration.LineThrough
                    else -> TextDecoration.None
                }
                val defaultInk = if (isHeading) defaultHeadingInk else defaultBodyInk
                val rawSp = (run.fontSizeSp ?: baseSp) * textScale
                val adjustedSp = if (run.isSuperscript || run.isSubscript) rawSp * 0.74f else rawSp
                val sizeSp = adjustedSp.coerceIn(9f, 40f).sp
                val baselineShift = when {
                    run.isSuperscript -> BaselineShift.Superscript
                    run.isSubscript -> BaselineShift.Subscript
                    else -> null
                }
                val safeUrl = run.hyperlinkUrl?.trim()?.takeIf {
                    it.startsWith("http://", ignoreCase = true) ||
                        it.startsWith("https://", ignoreCase = true) ||
                        it.startsWith("mailto:", ignoreCase = true)
                }

                val style = SpanStyle(
                    color = if (safeUrl != null) linkInk else (run.colorArgb?.let { Color(it) } ?: defaultInk),
                    background = run.highlightArgb?.let { Color(it) } ?: Color.Unspecified,
                    fontSize = sizeSp,
                    fontWeight = if (run.bold || isHeading) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (run.italic) FontStyle.Italic else FontStyle.Normal,
                    fontFamily = if (run.isMonospace) FontFamily.Monospace else null,
                    textDecoration = if (safeUrl != null) TextDecoration.Underline else deco,
                    baselineShift = baselineShift
                )
                val startIdx = length
                if (safeUrl != null) {
                    withLink(
                        LinkAnnotation.Url(
                            url = safeUrl,
                            styles = TextLinkStyles(style = style)
                        )
                    ) {
                        append(run.text)
                    }
                } else {
                    pushStyle(style)
                    append(run.text)
                    pop()
                }
                if (highlightQuery.isNotEmpty()) {
                    var idx = run.text.indexOf(highlightQuery, ignoreCase = true)
                    while (idx >= 0) {
                        addStyle(
                            SpanStyle(background = Color(0xFFFDE047), color = Color(0xFF0F172A)),
                            startIdx + idx,
                            startIdx + idx + highlightQuery.length
                        )
                        idx = run.text.indexOf(highlightQuery, startIndex = idx + highlightQuery.length, ignoreCase = true)
                    }
                }
            }
        }
    }

    val topPad = (if (para.spaceBeforeDp > 0f) para.spaceBeforeDp else if (isHeading) 10f else 0f).coerceIn(0f, 32f).dp
    val botPad = para.spaceAfterDp.coerceIn(0f, 24f).dp
    val indentPad = (para.leftIndentDp.coerceAtLeast(para.indentLevel * 18f)).coerceIn(0f, 120f).dp
    val quoteAccent = para.leftBorderColorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.primary

    val mod = Modifier
        .fillMaxWidth()
        .padding(top = topPad, bottom = botPad, start = indentPad)
        .then(
            if (para.shadingColorArgb != null) {
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(para.shadingColorArgb))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            } else if (para.hasLeftBorder) {
                Modifier
                    .clip(RoundedCornerShape(topEnd = 6.dp, bottomEnd = 6.dp))
                    .background(paperBorder.copy(alpha = 0.22f))
                    .drawBehind {
                        val barW = 3.5.dp.toPx()
                        val xPos = if (direction == LayoutDirection.Rtl) size.width - barW / 2f else barW / 2f
                        drawLine(
                            color = quoteAccent,
                            start = Offset(xPos, 0f),
                            end = Offset(xPos, size.height),
                            strokeWidth = barW
                        )
                    }
                    .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
            } else {
                Modifier
            }
        )

    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Text(
            text = annotated,
            textAlign = align,
            lineHeight = (baseSp * textScale * para.lineSpacingMultiplier.coerceIn(1.1f, 2.2f)).sp,
            modifier = mod
        )
    }
}

@Composable
private fun DocxImageView(image: DocxBlock.Image, borderColor: Color) {
    val bmp = remember(image.bitmap) {
        image.bitmap.takeIf { !it.isRecycled }?.asImageBitmap()
    } ?: return
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .aspectRatio(image.aspectRatio)
                .clip(RoundedCornerShape(8.dp))
                .border(0.5.dp, borderColor, RoundedCornerShape(8.dp))
        )
    }
}

@Composable
private fun DocxTableView(
    table: DocxBlock.Table,
    textScale: Float,
    effectiveDark: Boolean,
    paperBorder: Color,
    defaultBodyInk: Color,
    defaultHeadingInk: Color,
    linkInk: Color,
    highlightQuery: String
) {
    val hScroll = rememberScrollState()
    val maxCols = table.rows.maxOfOrNull { row -> row.sumOf { it.colSpan } } ?: 1
    val minCellWidth = when {
        maxCols <= 2 -> 150.dp
        maxCols <= 4 -> 118.dp
        else -> 136.dp
    }
    val defaultCellBg = if (effectiveDark) Color(0xFF1E242E) else Color.White
    val headerCellBg = if (effectiveDark) Color(0xFF28313F) else Color(0xFFF1F5F9)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(6.dp))
            .border(0.75.dp, paperBorder, RoundedCornerShape(6.dp))
            .horizontalScroll(hScroll)
    ) {
        Column {
            for (row in table.rows) {
                Row(modifier = Modifier.background(defaultCellBg)) {
                    for (cell in row) {
                        val bg = when {
                            cell.fillColorArgb != null -> Color(cell.fillColorArgb)
                            cell.isHeader -> headerCellBg
                            else -> defaultCellBg
                        }
                        Box(
                            modifier = Modifier
                                .width(minCellWidth * cell.colSpan.coerceAtLeast(1))
                                .background(bg)
                                .border(0.5.dp, paperBorder)
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            if (!cell.isVerticalMergedContinuation) {
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    for (p in cell.paragraphs) {
                                        DocxParagraphView(
                                            para = if (cell.isHeader) {
                                                p.copy(runs = p.runs.map { it.copy(bold = true) })
                                            } else {
                                                p
                                            },
                                            textScale = textScale * 0.9f,
                                            defaultBodyInk = defaultBodyInk,
                                            defaultHeadingInk = defaultHeadingInk,
                                            linkInk = linkInk,
                                            paperBorder = paperBorder,
                                            highlightQuery = highlightQuery
                                        )
                                    }
                                    for (img in cell.images) {
                                        DocxImageView(img, paperBorder)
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
