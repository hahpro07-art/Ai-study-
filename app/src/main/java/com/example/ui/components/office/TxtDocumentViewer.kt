@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.example.ui.components.office

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.ecosystem.DocxPaperTheme
import com.example.ui.theme.ScholarRadius
import kotlinx.coroutines.launch

private enum class TxtFontOption { SANS, SERIF, MONO }

/**
 * Dedicated offline viewer for plain-text, Markdown, CSV, and log files (.txt, .md, .csv, .log).
 * Preserves original encoding & line structure, supports Light/Sepia/Dark themes, Sans/Serif/Mono fonts,
 * optional line numbers, word-wrap toggle, pinch zoom, selectable text, copy all, and search match navigation.
 */
@Composable
internal fun TxtDocumentViewer(
    rawText: String,
    fileName: String,
    isAr: Boolean,
    initialPaperTheme: DocxPaperTheme = DocxPaperTheme.AUTO,
    onOpenExternally: (() -> Unit)? = null,
    isFullscreen: Boolean = false,
    onToggleFullscreen: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (rawText.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = if (isAr) "الملف النصي فارغ." else "${com.example.core.uiLabel("Text file is empty")}.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val isSystemDark = MaterialTheme.colorScheme.surface.let {
        (0.299f * it.red + 0.587f * it.green + 0.114f * it.blue) < 0.45f
    }
    val defaultFontOpt = remember(fileName) {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext in setOf("csv", "log", "json", "xml", "md")) TxtFontOption.MONO else TxtFontOption.SANS
    }

    var paperTheme by remember(initialPaperTheme) { mutableStateOf(initialPaperTheme) }
    var fontOption by remember(defaultFontOpt) { mutableStateOf(defaultFontOpt) }
    var showLineNumbers by remember { mutableStateOf(false) }
    var wordWrap by remember { mutableStateOf(true) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeMatchCursor by remember { mutableIntStateOf(0) }
    var textScale by remember { mutableFloatStateOf(1f) }

    val transformState = rememberTransformableState { zoomChange, _, _ ->
        textScale = (textScale * zoomChange).coerceIn(0.8f, 2.0f)
    }
    val listState = rememberLazyListState()
    val hScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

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
    val inkColor = if (effectiveDark) Color(0xFFE2E8F0) else Color(0xFF1E293B)
    val gutterColor = if (effectiveDark) Color(0xFF64748B) else Color(0xFF94A3B8)

    val lines by androidx.compose.runtime.produceState(
        initialValue = if (rawText.length <= 80_000) rawText.split('\n') else emptyList(),
        rawText
    ) {
        if (rawText.length <= 80_000) {
            value = rawText.split('\n')
        } else {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                rawText.split('\n')
            }
        }
    }
    val matchLineIndices by androidx.compose.runtime.produceState<List<Int>>(
        initialValue = emptyList(),
        lines,
        searchQuery
    ) {
        val q = searchQuery.trim()
        if (q.isEmpty() || lines.isEmpty()) {
            value = emptyList()
            return@produceState
        }
        if (lines.size <= 2_000) {
            value = lines.mapIndexedNotNull { idx, line ->
                if (line.contains(q, ignoreCase = true)) idx else null
            }
        } else {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                lines.mapIndexedNotNull { idx, line ->
                    if (line.contains(q, ignoreCase = true)) idx else null
                }
            }
        }
    }

    LaunchedEffect(searchQuery) {
        activeMatchCursor = 0
    }

    fun jumpToLine(lineIdx: Int) {
        scope.launch { listState.animateScrollToItem(lineIdx.coerceIn(0, lines.lastIndex)) }
    }

    val chosenFontFamily = when (fontOption) {
        TxtFontOption.SANS -> FontFamily.SansSerif
        TxtFontOption.SERIF -> FontFamily.Serif
        TxtFontOption.MONO -> FontFamily.Monospace
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { textScale = if (textScale > 1.15f) 1f else 1.35f })
            }
            .transformable(state = transformState, canPan = { false })
            .testTag("txt_document_viewer")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top TXT controls bar (hidden when fullscreen to maximize reading area)
            if (!isFullscreen) Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    var showTextOptions by remember(fileName) { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = { showSearch = !showSearch },
                            modifier = Modifier.testTag("txt_search_toggle_button")
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = if (isAr) "بحث" else com.example.core.uiLabel("Search"))
                        }
                        IconButton(
                            onClick = { showLineNumbers = !showLineNumbers },
                            modifier = Modifier.testTag("txt_line_numbers_button")
                        ) {
                            Icon(
                                Icons.Rounded.FormatListNumbered,
                                contentDescription = if (isAr) "أرقام الأسطر" else com.example.core.uiLabel("Line numbers"),
                                tint = if (showLineNumbers) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { showTextOptions = !showTextOptions },
                            modifier = Modifier.testTag("txt_options_button")) {
                            Icon(Icons.Rounded.Tune, contentDescription = if (isAr) "خيارات النص" else com.example.core.uiLabel("Text options"))
                        }
                        if (onToggleFullscreen != null) {
                            IconButton(
                                onClick = onToggleFullscreen,
                                modifier = Modifier.testTag("txt_fullscreen_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Fullscreen,
                                    contentDescription = if (isAr) "ملء الشاشة" else com.example.core.uiLabel("Fullscreen"),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    if (showTextOptions) {
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { wordWrap = !wordWrap },
                                modifier = Modifier.testTag("txt_word_wrap_button")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.WrapText,
                                    contentDescription = if (isAr) "التفاف النص" else com.example.core.uiLabel("Word wrap"),
                                    tint = if (wordWrap) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { clipboard.setText(AnnotatedString(rawText)) },
                                modifier = Modifier.testTag("txt_copy_all_button")
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = if (isAr) "نسخ الكل" else com.example.core.uiLabel("Copy all"), modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { textScale = (textScale - 0.1f).coerceAtLeast(0.8f) },
                                enabled = textScale > 0.82f
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = if (isAr) "تصغير" else com.example.core.uiLabel("Smaller"), modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { textScale = (textScale + 0.1f).coerceAtMost(2.0f) },
                                enabled = textScale < 1.98f
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = if (isAr) "تكبير" else com.example.core.uiLabel("Larger"), modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            if (onOpenExternally != null) {
                                IconButton(
                                    onClick = onOpenExternally,
                                    modifier = Modifier.testTag("office_open_external_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = if (isAr) "فتح بتطبيق خارجي" else com.example.core.uiLabel("Open in external app"),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                        // Secondary compact row: font + paper theme chips
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(
                                TxtFontOption.SANS to "Sans",
                                TxtFontOption.SERIF to "Serif",
                                TxtFontOption.MONO to "Mono"
                            ).forEach { (opt, label) ->
                                val selected = fontOption == opt
                                Surface(
                                    onClick = { fontOption = opt },
                                    shape = RoundedCornerShape(ScholarRadius.pill),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            listOf(
                                DocxPaperTheme.LIGHT to (if (isAr) "فاتح" else com.example.core.uiLabel("Light")),
                                DocxPaperTheme.SEPIA to (if (isAr) "سيبيا" else com.example.core.uiLabel("Sepia")),
                                DocxPaperTheme.DARK to (if (isAr) "ليلي" else com.example.core.uiLabel("Dark"))
                            ).forEach { (themeOpt, label) ->
                                val selected = paperTheme == themeOpt
                                Surface(
                                    onClick = { paperTheme = themeOpt },
                                    shape = RoundedCornerShape(ScholarRadius.pill),
                                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.minimumInteractiveComponentSize()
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
                                placeholder = { Text(if (isAr) "ابحث في النص..." else "${com.example.core.uiLabel("Search text")}...") },
                                trailingIcon = if (searchQuery.isNotEmpty()) {
                                    {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(Icons.Rounded.Close, contentDescription = if (isAr) "مسح" else com.example.core.uiLabel("Clear"))
                                        }
                                    }
                                } else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("txt_search_input")
                            )
                            if (searchQuery.isNotBlank()) {
                                val count = matchLineIndices.size
                                val displayCursor = if (count == 0) 0 else (activeMatchCursor.coerceIn(0, count - 1) + 1)
                                Text(
                                    text = "$displayCursor/$count",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                IconButton(
                                    onClick = {
                                        if (matchLineIndices.isNotEmpty()) {
                                            activeMatchCursor = (activeMatchCursor - 1 + matchLineIndices.size) % matchLineIndices.size
                                            jumpToLine(matchLineIndices[activeMatchCursor])
                                        }
                                    },
                                    enabled = matchLineIndices.isNotEmpty()
                                ) {
                                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = if (isAr) "السابق" else com.example.core.uiLabel("Previous match"))
                                }
                                IconButton(
                                    onClick = {
                                        if (matchLineIndices.isNotEmpty()) {
                                            activeMatchCursor = (activeMatchCursor + 1) % matchLineIndices.size
                                            jumpToLine(matchLineIndices[activeMatchCursor])
                                        }
                                    },
                                    enabled = matchLineIndices.isNotEmpty()
                                ) {
                                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = if (isAr) "التالي" else com.example.core.uiLabel("Next match"))
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                }
            }

            SelectionContainer(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val containerModifier = if (wordWrap) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier
                        .fillMaxSize()
                        .horizontalScroll(hScroll)
                }

                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 72.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = containerModifier.navigationBarsPadding()
                ) {
                    itemsIndexed(
                        items = lines,
                        key = { idx, _ -> "txt_line_$idx" }
                    ) { idx, line ->
                        val isFirst = idx == 0
                        val isLast = idx == lines.lastIndex
                        val shape = RoundedCornerShape(
                            topStart = if (isFirst) 10.dp else 0.dp,
                            topEnd = if (isFirst) 10.dp else 0.dp,
                            bottomStart = if (isLast) 10.dp else 0.dp,
                            bottomEnd = if (isLast) 10.dp else 0.dp
                        )
                        val query = searchQuery.trim()
                        val annotated = remember(line, query, inkColor) {
                            buildAnnotatedString {
                                append(line.ifEmpty { " " })
                                if (query.isNotEmpty()) {
                                    var pos = line.indexOf(query, ignoreCase = true)
                                    while (pos >= 0) {
                                        addStyle(
                                            SpanStyle(background = Color(0xFFFDE047), color = Color(0xFF0F172A), fontWeight = FontWeight.Bold),
                                            pos,
                                            pos + query.length
                                        )
                                        pos = line.indexOf(query, startIndex = pos + query.length, ignoreCase = true)
                                    }
                                }
                            }
                        }
                        val lineIsRtl = remember(line) { containsArabicOrHebrew(line) }
                        val dir = if (lineIsRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

                        Row(
                            modifier = Modifier
                                .then(if (wordWrap) Modifier.fillMaxWidth().widthIn(max = 820.dp) else Modifier.widthIn(min = 680.dp))
                                .clip(shape)
                                .background(paperBg)
                                .drawBehind {
                                    val stroke = 0.75.dp.toPx()
                                    drawLine(paperBorder, Offset(0f, 0f), Offset(0f, size.height), stroke)
                                    drawLine(paperBorder, Offset(size.width, 0f), Offset(size.width, size.height), stroke)
                                    if (isFirst) drawLine(paperBorder, Offset(0f, 0f), Offset(size.width, 0f), stroke)
                                    if (isLast) drawLine(paperBorder, Offset(0f, size.height), Offset(size.width, size.height), stroke)
                                }
                                .padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = if (isFirst) 18.dp else 2.dp,
                                    bottom = if (isLast) 18.dp else 2.dp
                                ),
                            verticalAlignment = Alignment.Top
                        ) {
                            if (showLineNumbers) {
                                Text(
                                    text = "${idx + 1}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = (11f * textScale).coerceIn(9f, 18f).sp,
                                    color = gutterColor,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier
                                        .width(40.dp)
                                        .padding(end = 10.dp)
                                )
                            }
                            CompositionLocalProvider(LocalLayoutDirection provides dir) {
                                Text(
                                    text = annotated,
                                    fontFamily = chosenFontFamily,
                                    fontSize = (14f * textScale).coerceIn(10f, 28f).sp,
                                    lineHeight = (21f * textScale).coerceIn(15f, 40f).sp,
                                    color = inkColor,
                                    softWrap = wordWrap,
                                    modifier = Modifier.weight(1f, fill = wordWrap)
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

private fun containsArabicOrHebrew(text: String): Boolean {
    for (ch in text) {
        if (ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' || ch in '\u0590'..'\u05FF') {
            return true
        }
    }
    return false
}
