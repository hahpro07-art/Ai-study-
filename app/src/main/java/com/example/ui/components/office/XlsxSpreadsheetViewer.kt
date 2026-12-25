package com.example.ui.components.office

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.office.OfficeTextAlign
import com.example.domain.office.OfficeWpsHtmlEngine
import com.example.domain.office.XlsxMergedRange
import com.example.domain.office.XlsxSheet
import com.example.domain.office.XlsxWorkbook
import com.example.ui.theme.ScholarRadius
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Interactive offline Excel (.xlsx) spreadsheet viewer using sticky-pane WPS HTML table rendering
 * by default with a 1-tap Compose Grid toggle, formula bar (`fx`), in-sheet search, and sheet tabs.
 */
@Composable
internal fun XlsxSpreadsheetViewer(
    workbook: XlsxWorkbook,
    currentPageNumber: Int,
    isAr: Boolean,
    onSelectPage: (Int) -> Unit,
    onOpenExternally: (() -> Unit)? = null,
    isFullscreen: Boolean = false,
    onToggleFullscreen: (() -> Unit)? = null,
    docKey: String = "",
    modifier: Modifier = Modifier
) {
    val sheets = workbook.sheets
    if (sheets.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = if (isAr) "لا توجد أوراق بيانات في هذا الملف." else "No sheets found in this workbook.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val isSystemDark = MaterialTheme.colorScheme.surface.let {
        (0.299f * it.red + 0.587f * it.green + 0.114f * it.blue) < 0.45f
    }
    val gridBg = if (isSystemDark) Color(0xFF141820) else Color.White
    val headerBg = if (isSystemDark) Color(0xFF1E2532) else Color(0xFFF1F5F9)
    val rowNumBg = if (isSystemDark) Color(0xFF1A202B) else Color(0xFFF8FAFC)
    val headerTextColor = if (isSystemDark) Color(0xFFCBD5E1) else Color(0xFF334155)
    val gridLineColor = if (isSystemDark) Color(0xFF2D3748) else Color(0xFFCBD5E1)
    val cellBorderAccent = if (isSystemDark) Color(0xFF94A3B8) else Color(0xFF475569)
    val defaultInkColor = if (isSystemDark) Color(0xFFE2E8F0) else Color(0xFF0F172A)

    var useWpsWebView by remember { mutableStateOf(!isRobolectricRuntime()) }
    var jsCommand by remember(docKey) { mutableStateOf<String?>(null) }
    var jsCommandNonce by remember(docKey) { mutableLongStateOf(0L) }
    var webSearchTotal by remember(docKey) { mutableIntStateOf(0) }
    var webSearchCursor by remember(docKey) { mutableIntStateOf(0) }
    val clipboard = LocalClipboardManager.current
    var activeSheetIdx by remember(docKey, sheets.size, currentPageNumber) {
        mutableIntStateOf((currentPageNumber - 1).coerceIn(0, sheets.lastIndex))
    }
    val sheet = sheets[activeSheetIdx.coerceIn(0, sheets.lastIndex)]
    var selectedCellCoord by remember(docKey, activeSheetIdx) { mutableStateOf<Pair<Int, Int>?>(null) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var showSearch by remember(docKey) { mutableStateOf(false) }
    var showMoreMenu by remember(docKey) { mutableStateOf(false) }
    var searchQuery by remember(docKey, activeSheetIdx) { mutableStateOf("") }
    var activeMatchIdx by remember(docKey, activeSheetIdx) { mutableIntStateOf(0) }

    fun dispatchJs(cmd: String) {
        jsCommand = cmd
        jsCommandNonce++
    }

    val selectedCell = selectedCellCoord?.let { (r, c) -> sheet.cellAt(r, c) }
    val selectedRef = selectedCellCoord?.let { (r, c) -> "${XlsxSheet.columnLabel(c)}${r + 1}" }

    val visibleRowIndices = remember(sheet) {
        (0 until sheet.rowCount.coerceAtLeast(1)).filter { it !in sheet.hiddenRows }
    }
    val visibleColIndices = remember(sheet) {
        (0 until sheet.colCount.coerceAtLeast(1)).filter { it !in sheet.hiddenCols }
    }
    val visibleColIndexSet = remember(visibleColIndices) { visibleColIndices.toSet() }

    val rowHeaderWidth = (44f * zoomScale.coerceIn(0.85f, 1.3f)).dp
    val defaultColWidthDp = 112f * zoomScale
    val headerHeight = (30f * zoomScale.coerceIn(0.85f, 1.35f)).dp
    val hScroll = rememberScrollState()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val mergedByCoord = remember(sheet.mergedRanges) {
        buildMap<Long, XlsxMergedRange> {
            for (m in sheet.mergedRanges) {
                for (r in m.startRow..m.endRow) {
                    for (c in m.startCol..m.endCol) {
                        put(XlsxSheet.cellKey(r, c), m)
                    }
                }
            }
        }
    }

    val searchMatches = remember(sheet, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) emptyList()
        else sheet.cells.values
            .filter { it.row !in sheet.hiddenRows && it.col !in sheet.hiddenCols && it.displayText.contains(q, ignoreCase = true) }
            .sortedWith(compareBy({ it.row }, { it.col }))
            .map { it.row to it.col }
    }

    LaunchedEffect(searchQuery, activeSheetIdx, useWpsWebView) {
        activeMatchIdx = 0
        if (useWpsWebView) {
            dispatchJs("if(window.wpsSearch) wpsSearch(${JSONObject.quote(searchQuery.trim())});")
        }
    }

    fun jumpToMatch(index: Int) {
        val coord = searchMatches.getOrNull(index) ?: return
        selectedCellCoord = coord
        val listRow = visibleRowIndices.indexOf(coord.first)
        if (listRow >= 0) {
            scope.launch { listState.animateScrollToItem(listRow) }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(gridBg)
            .testTag("xlsx_spreadsheet_viewer")
    ) {
        // Formula / active cell inspector bar + Zoom & Search controls
        if (!isFullscreen) Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.xs),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = selectedRef ?: "fx",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    val inspectorText = when {
                        selectedCell == null -> if (isAr) "اضغط على أي خلية" else "Tap any cell"
                        selectedCell.isFormula && selectedCell.formulaText.isNotBlank() -> {
                            val fx = if (selectedCell.formulaText.startsWith("=")) selectedCell.formulaText else "=${selectedCell.formulaText}"
                            "$fx  →  ${selectedCell.displayText}"
                        }
                        else -> selectedCell.displayText
                    }
                    Text(
                        text = inspectorText,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = if (selectedCell?.isFormula == true) FontFamily.Monospace else FontFamily.Default
                        ),
                        color = if (selectedCell != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (selectedCell != null && selectedCell.displayText.isNotEmpty()) {
                        IconButton(
                            onClick = { clipboard.setText(AnnotatedString(selectedCell.displayText)) }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = if (isAr) "نسخ الخلية" else "Copy cell",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    IconButton(
                        onClick = { showSearch = !showSearch },
                        modifier = Modifier.testTag("xlsx_search_toggle_button")
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = if (isAr) "بحث في الجدول" else "Search sheet", modifier = Modifier.size(18.dp))
                    }
                    Surface(
                        onClick = { useWpsWebView = !useWpsWebView },
                        shape = RoundedCornerShape(ScholarRadius.pill),
                        color = if (useWpsWebView) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("xlsx_wps_mode_toggle_button")
                    ) {
                        Text(
                            text = if (useWpsWebView) "WPS" else if (isAr) "شبكة" else "Grid",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (useWpsWebView) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                    if (onToggleFullscreen != null) {
                        IconButton(
                            onClick = onToggleFullscreen,
                            modifier = Modifier.testTag("xlsx_fullscreen_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Fullscreen,
                                contentDescription = if (isAr) "ملء الشاشة" else "Fullscreen",
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { showMoreMenu = true },
                            modifier = Modifier.testTag("xlsx_more_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = if (isAr) "المزيد من الخيارات" else "More options",
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (isAr) "تكبير الجدول (+15%)" else "Zoom in (+15%)") },
                                leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                enabled = zoomScale < 1.63f,
                                onClick = {
                                    zoomScale = (zoomScale + 0.15f).coerceAtMost(1.65f)
                                },
                                modifier = Modifier.testTag("xlsx_zoom_in_button")
                            )
                            DropdownMenuItem(
                                text = { Text(if (isAr) "تصغير الجدول (-15%)" else "Zoom out (-15%)") },
                                leadingIcon = { Icon(Icons.Rounded.Remove, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                enabled = zoomScale > 0.77f,
                                onClick = {
                                    zoomScale = (zoomScale - 0.15f).coerceAtLeast(0.75f)
                                },
                                modifier = Modifier.testTag("xlsx_zoom_out_button")
                            )
                            if (onOpenExternally != null) {
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(if (isAr) "فتح بتطبيق خارجي" else "Open in external app") },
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
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            placeholder = { Text(if (isAr) "ابحث في هذه الورقة..." else "Search active sheet...") },
                            trailingIcon = if (searchQuery.isNotEmpty()) {
                                {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = if (isAr) "مسح" else "Clear")
                                    }
                                }
                            } else null,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("xlsx_search_input")
                        )
                        if (searchQuery.isNotBlank()) {
                            val total = if (useWpsWebView) webSearchTotal else searchMatches.size
                            val cursor = when {
                                total == 0 -> 0
                                useWpsWebView -> webSearchCursor.coerceIn(1, total)
                                else -> activeMatchIdx.coerceIn(0, total - 1) + 1
                            }
                            Text(
                                text = "$cursor/$total",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            IconButton(
                                onClick = {
                                    if (useWpsWebView) {
                                        if (webSearchTotal > 0) {
                                            val prevIdx = (webSearchCursor - 2 + webSearchTotal) % webSearchTotal
                                            dispatchJs("if(window.wpsJumpMatch) wpsJumpMatch($prevIdx);")
                                        }
                                    } else if (searchMatches.isNotEmpty()) {
                                        activeMatchIdx = (activeMatchIdx - 1 + searchMatches.size) % searchMatches.size
                                        jumpToMatch(activeMatchIdx)
                                    }
                                },
                                enabled = total > 0
                            ) {
                                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = if (isAr) "السابق" else "Previous match")
                            }
                            IconButton(
                                onClick = {
                                    if (useWpsWebView) {
                                        if (webSearchTotal > 0) {
                                            val nextIdx = webSearchCursor % webSearchTotal
                                            dispatchJs("if(window.wpsJumpMatch) wpsJumpMatch($nextIdx);")
                                        }
                                    } else if (searchMatches.isNotEmpty()) {
                                        activeMatchIdx = (activeMatchIdx + 1) % searchMatches.size
                                        jumpToMatch(activeMatchIdx)
                                    }
                                },
                                enabled = total > 0
                            ) {
                                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = if (isAr) "التالي" else "Next match")
                            }
                        }
                    }
                }
            }
        }

        if (sheet.wasTruncated) {
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isAr) {
                        "تم عرض أول ${sheet.rowCount} صفاً و${sheet.colCount} عموداً للحفاظ على السرعة. افتح الملف بتطبيق خارجي لكامل الجدول."
                    } else {
                        "Showing first ${sheet.rowCount} rows × ${sheet.colCount} columns for smooth scrolling. Open externally for full workbook."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
        }

        if (useWpsWebView) {
            val stableId = docKey.ifBlank { workbook.hashCode().toString() }
            val htmlKey = "xlsx_${stableId}_${activeSheetIdx}_${sheet.name}_${isSystemDark}_${isAr}_${(zoomScale * 100).toInt()}"
            val cachedHtml = remember(htmlKey) {
                com.example.domain.office.OfficeDocumentCache.getHtml(htmlKey)
            }
            val xlsxHtml by androidx.compose.runtime.produceState<String?>(
                initialValue = cachedHtml,
                htmlKey,
                sheet
            ) {
                if (cachedHtml != null) {
                    value = cachedHtml
                    return@produceState
                }
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    OfficeWpsHtmlEngine.buildXlsxHtml(
                        sheet = sheet,
                        isSystemDark = isSystemDark,
                        isAr = isAr,
                        zoomScale = zoomScale
                    ).also {
                        com.example.domain.office.OfficeDocumentCache.putHtml(htmlKey, it)
                    }
                }
            }
            val readyHtml = xlsxHtml
            if (readyHtml != null) {
                OfficeWpsWebView(
                    htmlContent = readyHtml,
                    htmlKey = htmlKey,
                    jsCommand = jsCommand,
                    jsCommandNonce = jsCommandNonce,
                    onCellSelected = { r, c -> selectedCellCoord = r to c },
                    onSearchResults = { total, cur ->
                        webSearchTotal = total
                        webSearchCursor = cur
                    },
                    testTagName = "xlsx_wps_webview",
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
        } else {
        // Sticky column headers row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(headerHeight)
                .background(headerBg)
        ) {
            Box(
                modifier = Modifier
                    .width(rowHeaderWidth)
                    .height(headerHeight)
                    .border(0.5.dp, gridLineColor)
            )
            Row(modifier = Modifier.horizontalScroll(hScroll)) {
                for (c in visibleColIndices) {
                    val colW = ((sheet.columnWidthsDp[c] ?: 112f) * zoomScale).dp
                    Box(
                        modifier = Modifier
                            .width(colW)
                            .height(headerHeight)
                            .border(0.5.dp, gridLineColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = XlsxSheet.columnLabel(c),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = headerTextColor
                        )
                    }
                }
            }
        }

        // Scrollable data rows
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            items(
                items = visibleRowIndices,
                key = { rowIndex -> rowIndex }
            ) { r ->
                // Calculate dynamic row height accounting for custom XML height and wrapText
                val baseRowH = (sheet.rowHeightsDp[r] ?: 36f)
                val maxWrapLines = visibleColIndices.maxOfOrNull { c ->
                    val cell = sheet.cellAt(r, c)
                    if (cell != null && cell.wrapText && cell.displayText.isNotBlank()) {
                        val approxColChars = (((sheet.columnWidthsDp[c] ?: 112f) - 12f) / 7f).coerceAtLeast(8f)
                        val lineCount = (cell.displayText.length / approxColChars).toInt() + 1 + cell.displayText.count { it == '\n' }
                        lineCount.coerceIn(1, 5)
                    } else 1
                } ?: 1
                val rowHeightDp = maxOf(baseRowH, 20f + maxWrapLines * 17f) * zoomScale
                val rowHeight = rowHeightDp.dp

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(rowHeight)
                ) {
                    // Sticky row number header
                    Box(
                        modifier = Modifier
                            .width(rowHeaderWidth)
                            .height(rowHeight)
                            .background(rowNumBg)
                            .border(0.5.dp, gridLineColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${r + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = headerTextColor
                        )
                    }

                    Row(modifier = Modifier.horizontalScroll(hScroll)) {
                        var colPos = 0
                        while (colPos < visibleColIndices.size) {
                            val c = visibleColIndices[colPos]
                            val merge = mergedByCoord[XlsxSheet.cellKey(r, c)]
                            val isHorizontalContinuation = merge != null && c > merge.startCol
                            if (isHorizontalContinuation) {
                                colPos++
                                continue
                            }
                            val isVerticalContinuation = merge != null && r > merge.startRow && c == merge.startCol

                            val colSpanEnd = (merge?.endCol ?: c).coerceAtMost(sheet.colCount - 1)
                            var totalW = 0f
                            var nextColPos = colPos + 1
                            for (mc in c..colSpanEnd) {
                                if (mc in visibleColIndexSet) {
                                    totalW += (sheet.columnWidthsDp[mc] ?: 112f) * zoomScale
                                }
                                if (mc > c && nextColPos < visibleColIndices.size && visibleColIndices[nextColPos] == mc) {
                                    nextColPos++
                                }
                            }
                            if (totalW <= 1f) totalW = defaultColWidthDp

                            val originCell = if (isVerticalContinuation) {
                                sheet.cellAt(merge.startRow, merge.startCol)
                            } else {
                                sheet.cellAt(r, c)
                            }
                            val displayCell = if (isVerticalContinuation) null else originCell

                            val coordForSelect = if (merge != null) (merge.startRow to merge.startCol) else (r to c)
                            val isSelected = selectedCellCoord == coordForSelect
                            val isSearchHit = searchQuery.isNotBlank() &&
                                displayCell?.displayText?.contains(searchQuery.trim(), ignoreCase = true) == true

                            val rawFill = originCell?.fillColorArgb?.let { Color(it) }
                            val cellBg = when {
                                isSearchHit -> Color(0xFFFEF08A)
                                rawFill != null -> rawFill
                                else -> gridBg
                            }
                            val textColor = when {
                                isSearchHit -> Color(0xFF0F172A)
                                displayCell?.textColorArgb != null -> {
                                    val cColor = Color(displayCell.textColorArgb)
                                    val luminance = 0.299f * cColor.red + 0.587f * cColor.green + 0.114f * cColor.blue
                                    if (isSystemDark && rawFill == null && luminance < 0.28f) defaultInkColor else cColor
                                }
                                else -> defaultInkColor
                            }
                            val align = when (displayCell?.align) {
                                OfficeTextAlign.CENTER -> Alignment.Center
                                OfficeTextAlign.END -> Alignment.CenterEnd
                                else -> Alignment.CenterStart
                            }
                            val textAlign = when (displayCell?.align) {
                                OfficeTextAlign.CENTER -> TextAlign.Center
                                OfficeTextAlign.END -> TextAlign.End
                                else -> TextAlign.Start
                            }

                            val suppressTop = isVerticalContinuation
                            val suppressBottom = merge != null && r < merge.endRow

                            Box(
                                modifier = Modifier
                                    .width(totalW.dp)
                                    .height(rowHeight)
                                    .background(if (isSelected) cellBg.copy(alpha = 0.88f) else cellBg)
                                    .drawBehind {
                                        val gridW = 0.5.dp.toPx()
                                        val accentW = 1.25.dp.toPx()
                                        if (isSelected) {
                                            drawRect(
                                                color = Color(0xFF2563EB),
                                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                                            )
                                        } else {
                                            if (!suppressTop) {
                                                drawLine(
                                                    color = if (originCell?.hasTopBorder == true) cellBorderAccent else gridLineColor,
                                                    start = Offset(0f, 0f),
                                                    end = Offset(size.width, 0f),
                                                    strokeWidth = if (originCell?.hasTopBorder == true) accentW else gridW
                                                )
                                            }
                                            if (!suppressBottom) {
                                                drawLine(
                                                    color = if (originCell?.hasBottomBorder == true) cellBorderAccent else gridLineColor,
                                                    start = Offset(0f, size.height),
                                                    end = Offset(size.width, size.height),
                                                    strokeWidth = if (originCell?.hasBottomBorder == true) accentW else gridW
                                                )
                                            }
                                            drawLine(
                                                color = if (originCell?.hasLeftBorder == true) cellBorderAccent else gridLineColor,
                                                start = Offset(0f, 0f),
                                                end = Offset(0f, size.height),
                                                strokeWidth = if (originCell?.hasLeftBorder == true) accentW else gridW
                                            )
                                            drawLine(
                                                color = if (originCell?.hasRightBorder == true) cellBorderAccent else gridLineColor,
                                                start = Offset(size.width, 0f),
                                                end = Offset(size.width, size.height),
                                                strokeWidth = if (originCell?.hasRightBorder == true) accentW else gridW
                                            )
                                        }
                                    }
                                    .clickable { selectedCellCoord = coordForSelect }
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                contentAlignment = align
                            ) {
                                if (displayCell != null && displayCell.displayText.isNotEmpty()) {
                                    Text(
                                        text = displayCell.displayText,
                                        color = textColor,
                                        fontSize = (12f * zoomScale).coerceIn(9f, 18f).sp,
                                        fontWeight = if (displayCell.isBold) FontWeight.Bold else FontWeight.Normal,
                                        fontStyle = if (displayCell.isItalic) FontStyle.Italic else FontStyle.Normal,
                                        textAlign = textAlign,
                                        maxLines = if (displayCell.wrapText) 5 else 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            colPos = nextColPos
                        }
                    }
                }
            }
        }
        }

        // Bottom sheet tabs bar
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            itemsIndexed(sheets, key = { idx, s -> "sheet_${idx}_${s.name}" }) { idx, s ->
                val isActive = idx == activeSheetIdx
                Surface(
                    onClick = {
                        activeSheetIdx = idx
                        onSelectPage(idx + 1)
                    },
                    shape = RoundedCornerShape(ScholarRadius.sm),
                    color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        width = if (isActive) 1.dp else 0.5.dp,
                        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("xlsx_sheet_tab_$idx")
                ) {
                    Text(
                        text = s.name,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                        color = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}
