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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.office.OfficeTextAlign
import com.example.domain.office.XlsxSheet
import com.example.domain.office.XlsxWorkbook
import com.example.ui.theme.ScholarRadius

/**
 * Interactive offline Excel (.xlsx) spreadsheet viewer with sticky row/column headers,
 * cell colors/styles, merged cell widths, formula/value inspector bar, copy action,
 * and bottom sheet tabs.
 */
@Composable
internal fun XlsxSpreadsheetViewer(
    workbook: XlsxWorkbook,
    currentPageNumber: Int,
    isAr: Boolean,
    onSelectPage: (Int) -> Unit,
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

    val clipboard = LocalClipboardManager.current
    var activeSheetIdx by remember(sheets.size, currentPageNumber) {
        mutableIntStateOf((currentPageNumber - 1).coerceIn(0, sheets.lastIndex))
    }
    val sheet = sheets[activeSheetIdx.coerceIn(0, sheets.lastIndex)]
    var selectedCellCoord by remember(activeSheetIdx) { mutableStateOf<Pair<Int, Int>?>(null) }

    val selectedCell = selectedCellCoord?.let { (r, c) -> sheet.cellAt(r, c) }
    val selectedRef = selectedCellCoord?.let { (r, c) -> "${XlsxSheet.columnLabel(c)}${r + 1}" }

    val rowHeaderWidth = 44.dp
    val defaultColWidth = 112.dp
    val rowHeight = 36.dp
    val headerHeight = 30.dp
    val visibleRows = sheet.rowCount.coerceAtLeast(1)
    val visibleCols = sheet.colCount.coerceAtLeast(1)
    val hScroll = rememberScrollState()

    val mergedByOrigin = remember(sheet.mergedRanges) {
        sheet.mergedRanges.associateBy { it.startRow to it.startCol }
    }
    val hiddenByMerge = remember(sheet.mergedRanges) {
        buildSet {
            for (m in sheet.mergedRanges) {
                for (r in m.startRow..m.endRow) {
                    for (c in m.startCol..m.endCol) {
                        if (r != m.startRow || c != m.startCol) {
                            add(XlsxSheet.cellKey(r, c))
                        }
                    }
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.White)
            .testTag("xlsx_spreadsheet_viewer")
    ) {
        // Formula / active cell inspector bar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = selectedCell?.displayText
                        ?: if (isAr) "اضغط على أي خلية لعرض قيمتها الكاملة" else "Tap any cell to inspect its full value",
                    style = MaterialTheme.typography.bodySmall,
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
            }
        }

        if (sheet.wasTruncated) {
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isAr) {
                        "تم عرض أول 250 صفاً و40 عموداً للحفاظ على السرعة. افتح الملف بتطبيق خارجي لكامل الجدول."
                    } else {
                        "Showing first 250 rows × 40 columns for smooth scrolling. Open externally for full workbook."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
        }

        // Sticky column headers row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(headerHeight)
                .background(Color(0xFFF1F5F9))
        ) {
            Box(
                modifier = Modifier
                    .width(rowHeaderWidth)
                    .height(headerHeight)
                    .border(0.5.dp, Color(0xFFCBD5E1))
            )
            Row(modifier = Modifier.horizontalScroll(hScroll)) {
                for (c in 0 until visibleCols) {
                    val colW = sheet.columnWidthsDp[c]?.dp ?: defaultColWidth
                    Box(
                        modifier = Modifier
                            .width(colW)
                            .height(headerHeight)
                            .border(0.5.dp, Color(0xFFCBD5E1)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = XlsxSheet.columnLabel(c),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF334155)
                        )
                    }
                }
            }
        }

        // Scrollable data rows
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            items(
                items = visibleRows,
                key = { rowIndex -> rowIndex }
            ) { r ->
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
                            .background(Color(0xFFF8FAFC))
                            .border(0.5.dp, Color(0xFFCBD5E1)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${r + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF475569)
                        )
                    }

                    Row(modifier = Modifier.horizontalScroll(hScroll)) {
                        var c = 0
                        while (c < visibleCols) {
                            val key = XlsxSheet.cellKey(r, c)
                            if (key in hiddenByMerge) {
                                c++
                                continue
                            }
                            val merge = mergedByOrigin[r to c]
                            val colSpanEnd = (merge?.endCol ?: c).coerceAtMost(visibleCols - 1)
                            var totalW = 0f
                            for (mc in c..colSpanEnd) {
                                totalW += sheet.columnWidthsDp[mc] ?: defaultColWidth.value
                            }
                            val cell = sheet.cellAt(r, c)
                            val isSelected = selectedCellCoord == (r to c)
                            val cellBg = cell?.fillColorArgb?.let { Color(it) } ?: Color.White
                            val textColor = cell?.textColorArgb?.let { Color(it) } ?: Color(0xFF0F172A)
                            val align = when (cell?.align) {
                                OfficeTextAlign.CENTER -> Alignment.Center
                                OfficeTextAlign.END -> Alignment.CenterEnd
                                else -> Alignment.CenterStart
                            }
                            val textAlign = when (cell?.align) {
                                OfficeTextAlign.CENTER -> TextAlign.Center
                                OfficeTextAlign.END -> TextAlign.End
                                else -> TextAlign.Start
                            }

                            Box(
                                modifier = Modifier
                                    .width(totalW.dp)
                                    .height(rowHeight)
                                    .background(if (isSelected) cellBg.copy(alpha = 0.85f) else cellBg)
                                    .border(
                                        width = if (isSelected) 1.5.dp else 0.5.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color(0xFFCBD5E1)
                                    )
                                    .clickable { selectedCellCoord = r to c }
                                    .padding(horizontal = 6.dp),
                                contentAlignment = align
                            ) {
                                if (cell != null && cell.displayText.isNotEmpty()) {
                                    Text(
                                        text = cell.displayText,
                                        color = textColor,
                                        fontSize = 12.sp,
                                        fontWeight = if (cell.isBold) FontWeight.Bold else FontWeight.Normal,
                                        fontStyle = if (cell.isItalic) FontStyle.Italic else FontStyle.Normal,
                                        textAlign = textAlign,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            c = colSpanEnd + 1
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
                    modifier = Modifier.testTag("xlsx_sheet_tab_$idx")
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
