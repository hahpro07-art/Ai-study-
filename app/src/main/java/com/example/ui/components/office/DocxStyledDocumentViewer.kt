package com.example.ui.components.office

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.ecosystem.DocxPaperTheme
import com.example.domain.office.DocxBlock
import com.example.domain.office.DocxDocument
import com.example.domain.office.OfficeTextAlign
import com.example.ui.theme.ScholarRadius
import kotlinx.coroutines.launch

/**
 * Professional offline Word (.docx) document viewer displaying headings, rich formatting,
 * numbered & bullet lists, hyperlinks, colors, highlights, RTL/LTR paragraphs, headers/footers,
 * page breaks, inline images, and bordered tables on an academic A4-style paper surface.
 */
@Composable
internal fun DocxStyledDocumentViewer(
    document: DocxDocument,
    isAr: Boolean,
    initialPaperTheme: DocxPaperTheme = DocxPaperTheme.AUTO,
    modifier: Modifier = Modifier
) {
    if (document.blocks.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = if (isAr) "المستند فارغ أو تعذّرت قراءة تنسيقه." else "Document is empty or unreadable.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val isSystemDark = MaterialTheme.colorScheme.surface.let {
        (0.299f * it.red + 0.587f * it.green + 0.114f * it.blue) < 0.45f
    }
    var paperTheme by remember(initialPaperTheme) { mutableStateOf(initialPaperTheme) }
    var showSearch by remember { mutableStateOf(false) }
    var showOutline by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var textScale by remember { mutableFloatStateOf(1f) }
    val transformState = rememberTransformableState { zoomChange, _, _ ->
        textScale = (textScale * zoomChange).coerceIn(0.8f, 1.85f)
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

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

    // Group blocks by explicit page breaks for clean visual paper separation
    val outlineItems = remember(document) { document.outline }
    val matchCount = remember(document, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) 0
        else document.blocks.count { block ->
            block is DocxBlock.Paragraph && block.runs.joinToString("") { it.text }.contains(q, ignoreCase = true)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { textScale = if (textScale > 1.15f) 1f else 1.35f })
            }
            .then(if (textScale > 1.02f) Modifier.transformable(state = transformState) else Modifier)
            .testTag("docx_visual_viewer")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Compact Word Reader Toolbar: Search, Outline, Paper Theme
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = { showSearch = !showSearch },
                            modifier = Modifier.testTag("docx_search_toggle_button")
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = if (isAr) "بحث" else "Search")
                        }
                        if (outlineItems.isNotEmpty()) {
                            IconButton(
                                onClick = { showOutline = !showOutline },
                                modifier = Modifier.testTag("docx_outline_toggle_button")
                            ) {
                                Icon(Icons.Rounded.FormatListBulleted, contentDescription = if (isAr) "فهرس العناوين" else "Outline")
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        listOf(
                            DocxPaperTheme.LIGHT to (if (isAr) "فاتح" else "Light"),
                            DocxPaperTheme.SEPIA to (if (isAr) "سيبيا" else "Sepia"),
                            DocxPaperTheme.DARK to (if (isAr) "ليلي" else "Dark")
                        ).forEach { (themeOpt, label) ->
                            val selected = paperTheme == themeOpt
                            Surface(
                                onClick = { paperTheme = themeOpt },
                                shape = RoundedCornerShape(ScholarRadius.pill),
                                color = if (selected) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                    if (showSearch) {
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
                                placeholder = { Text(if (isAr) "ابحث داخل المستند..." else "Search document...") },
                                trailingIcon = if (searchQuery.isNotEmpty()) {
                                    {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(Icons.Rounded.Close, contentDescription = if (isAr) "مسح" else "Clear")
                                        }
                                    }
                                } else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("docx_search_input")
                            )
                            if (searchQuery.isNotBlank()) {
                                Text(
                                    text = if (isAr) "$matchCount نتيجة" else "$matchCount hit${if (matchCount == 1) "" else "s"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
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
                                        scope.launch { listState.animateScrollToItem(item.blockIndex.coerceAtLeast(0)) }
                                    },
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .widthIn(max = 180.dp)
                                            .padding(horizontal = 10.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                }
            }

            SelectionContainer(modifier = Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 72.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                ) {
                    if (document.headers.isNotEmpty()) {
                        item(key = "docx_headers") {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = paperBg.copy(alpha = 0.85f),
                                border = BorderStroke(0.5.dp, paperBorder),
                                modifier = Modifier.fillMaxWidth().widthIn(max = 780.dp)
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

                    item(key = "docx_paper_card") {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = paperBg,
                            shadowElevation = 4.dp,
                            border = BorderStroke(0.5.dp, paperBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 780.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 28.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                for (block in document.blocks) {
                                    when (block) {
                                        is DocxBlock.Paragraph -> DocxParagraphView(
                                            para = block,
                                            textScale = textScale,
                                            defaultBodyInk = defaultBodyInk,
                                            defaultHeadingInk = defaultHeadingInk,
                                            highlightQuery = searchQuery.trim()
                                        )
                                        is DocxBlock.Image -> DocxImageView(block)
                                        is DocxBlock.Table -> DocxTableView(block, textScale)
                                        is DocxBlock.PageBreak -> {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                HorizontalDivider(modifier = Modifier.weight(1f), color = paperBorder)
                                                Text(
                                                    text = if (isAr) "صفحة ${block.pageIndexAfter}" else "Page ${block.pageIndexAfter}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = defaultBodyInk.copy(alpha = 0.55f)
                                                )
                                                HorizontalDivider(modifier = Modifier.weight(1f), color = paperBorder)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (document.footers.isNotEmpty()) {
                        item(key = "docx_footers") {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = paperBg.copy(alpha = 0.85f),
                                border = BorderStroke(0.5.dp, paperBorder),
                                modifier = Modifier.fillMaxWidth().widthIn(max = 780.dp)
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

        if (textScale > 1.05f || textScale < 0.95f) {
            Surface(
                onClick = { textScale = 1f },
                shape = RoundedCornerShape(ScholarRadius.pill),
                color = MaterialTheme.colorScheme.primaryContainer,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp)
            ) {
                Text(
                    text = "${(textScale * 100).toInt()}% • ${if (isAr) "إعادة الضبط" else "Reset"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun DocxParagraphView(
    para: DocxBlock.Paragraph,
    textScale: Float,
    defaultBodyInk: Color = Color(0xFF1E293B),
    defaultHeadingInk: Color = Color(0xFF0F172A),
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

    val annotated: AnnotatedString = remember(para, textScale, baseSp, defaultBodyInk, defaultHeadingInk, highlightQuery) {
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
                val sizeSp = ((run.fontSizeSp ?: baseSp) * textScale).coerceIn(10f, 38f).sp
                val startIdx = length
                pushStyle(
                    SpanStyle(
                        color = run.colorArgb?.let { Color(it) } ?: defaultInk,
                        background = run.highlightArgb?.let { Color(it) } ?: Color.Unspecified,
                        fontSize = sizeSp,
                        fontWeight = if (run.bold || isHeading) FontWeight.Bold else FontWeight.Normal,
                        fontStyle = if (run.italic) FontStyle.Italic else FontStyle.Normal,
                        textDecoration = deco
                    )
                )
                append(run.text)
                pop()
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

    val mod = Modifier
        .fillMaxWidth()
        .padding(top = if (isHeading) 10.dp else 0.dp, start = (para.indentLevel * 18).dp)
        .then(
            if (para.shadingColorArgb != null) {
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(para.shadingColorArgb))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            } else {
                Modifier
            }
        )
        .then(
            if (para.hasLeftBorder) {
                Modifier
                    .border(BorderStroke(0.dp, Color.Transparent))
                    .padding(start = 10.dp)
            } else {
                Modifier
            }
        )

    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Text(
            text = annotated,
            textAlign = align,
            lineHeight = (baseSp * textScale * 1.48f).sp,
            modifier = mod
        )
    }
}

@Composable
private fun DocxImageView(image: DocxBlock.Image) {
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
                .border(0.5.dp, Color(0xFFE2E8F0), RoundedCornerShape(8.dp))
        )
    }
}

@Composable
private fun DocxTableView(
    table: DocxBlock.Table,
    textScale: Float
) {
    val hScroll = rememberScrollState()
    val maxCols = table.rows.maxOfOrNull { row -> row.sumOf { it.colSpan } } ?: 1
    val minCellWidth = if (maxCols <= 4) 110.dp else 135.dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(6.dp))
            .border(0.75.dp, Color(0xFFCBD5E1), RoundedCornerShape(6.dp))
            .horizontalScroll(hScroll)
    ) {
        Column {
            for (row in table.rows) {
                Row(modifier = Modifier.background(Color.White)) {
                    for (cell in row) {
                        val bg = when {
                            cell.fillColorArgb != null -> Color(cell.fillColorArgb)
                            cell.isHeader -> Color(0xFFF1F5F9)
                            else -> Color.White
                        }
                        Box(
                            modifier = Modifier
                                .width(minCellWidth * cell.colSpan.coerceAtLeast(1))
                                .background(bg)
                                .border(0.5.dp, Color(0xFFCBD5E1))
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                for (p in cell.paragraphs) {
                                    DocxParagraphView(
                                        para = if (cell.isHeader) {
                                            p.copy(runs = p.runs.map { it.copy(bold = true) })
                                        } else {
                                            p
                                        },
                                        textScale = textScale * 0.9f
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
