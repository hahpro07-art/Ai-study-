package com.example.ui.components.pdf

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import com.example.ui.components.KnowraAlert
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.rounded.StickyNote2
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import com.example.data.local.PdfPageEntity
import com.example.domain.pdf.PdfPageAnnotation
import com.example.domain.pdf.isInkLayerDefinition
import com.example.domain.pdf.isReaderMedia
import com.example.domain.pdf.PdfPageRenderer
import com.example.domain.pdf.PdfOutlineEntry
import com.example.domain.pdf.PdfOutlineExtractor
import com.example.ui.components.PdfPageJumpParser
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors
import java.io.File
import kotlin.math.roundToInt

private enum class PageNavigatorTab {
    THUMBNAILS,
    ANNOTATIONS,
    OUTLINE
}

/**
 * On-demand PDF Page Navigator modal sheet providing real, live data only:
 * 1. Thumbnails grid rendered via the existing [PdfPageRenderer] + page slider & jump box
 * 2. Annotated pages & pinned sticky notes derived strictly from live [fileAnnotations]
 * 3. Page text index derived strictly from [allDocumentPages] (shown only when extracted text exists)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfPageNavigatorSheet(
    documentName: String,
    pdfFileId: String,
    pdfLocalFile: File?,
    pdfPageRenderer: PdfPageRenderer?,
    currentPageNumber: Int,
    totalPages: Int,
    fileAnnotations: List<PdfPageAnnotation>,
    allDocumentPages: List<PdfPageEntity>,
    isAr: Boolean,
    recentlyVisitedPages: List<Int> = emptyList(),
    onJumpToPage: (Int) -> Unit,
    onInvalidPageInput: (String) -> Unit,
    onDismiss: () -> Unit,
    onToggleBookmark: ((Int) -> Unit)? = null,
    onEditPage: ((Int) -> Unit)? = null,
    onReorder: ((Int, Int?) -> Unit)? = null
) {
    val safeTotal = totalPages.coerceAtLeast(1)
    var pending by remember(pdfLocalFile, safeTotal) { mutableStateOf<Pair<Int, Boolean>?>(null) }
    pending?.let { (from, deleting) ->
        var input by remember(from) { mutableStateOf("") }
        val destination = input.toIntOrNull()
        val valid = destination != null && destination in 1..safeTotal && destination != from
        KnowraAlert(onDismissRequest = { pending = null },
            title = { Text(if (deleting) (if (isAr) "حذف الصفحة $from؟" else "Delete page $from?")
                else (if (isAr) "نقل الصفحة $from" else "Move page $from")) },
            text = {
                if (deleting) Text(if (isAr) "ستُحذف الصفحة وكتابتها وإشاراتها. يمكنك التراجع أثناء الجلسة."
                    else "This removes the page, its notes and bookmarks. You can undo during this session.")
                else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(input, { value -> input = value.filter { it.isDigit() }.take(7) },
                        singleLine = true, modifier = Modifier.fillMaxWidth().testTag("page_destination"),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                        isError = input.isNotEmpty() && !valid,
                        label = { Text(if (isAr) "رقم الصفحة بعد النقل (1–$safeTotal)" else "Final position (1–$safeTotal)") })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton({ input = "1" }, enabled = from != 1) { Text(if (isAr) "البداية" else "First") }
                        TextButton({ input = safeTotal.toString() }, enabled = from != safeTotal) { Text(if (isAr) "النهاية" else "Last") }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    onReorder?.invoke(from, if (deleting) null else destination)
                    onDismiss()
                }, enabled = safeTotal > 1 && (deleting || valid), modifier = Modifier.testTag("confirm_page_change")) {
                    if (deleting) Text(if (isAr) "حذف" else "Delete", color = MaterialTheme.colorScheme.error)
                    else Text(if (isAr) "نقل" else "Move")
                }
            },
            dismissButton = { TextButton({ pending = null }) { Text(if (isAr) "إلغاء" else "Cancel") } })
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeTab by remember { mutableStateOf(PageNavigatorTab.THUMBNAILS) }
    var sliderPage by remember(currentPageNumber) { mutableFloatStateOf(currentPageNumber.coerceIn(1, safeTotal).toFloat()) }
    var pageInput by remember(currentPageNumber) { mutableStateOf(currentPageNumber.coerceIn(1, safeTotal).toString()) }
    var pdfOutline by remember(pdfLocalFile?.absolutePath) { mutableStateOf<List<PdfOutlineEntry>>(emptyList()) }

    LaunchedEffect(pdfLocalFile?.absolutePath) {
        pdfOutline = PdfOutlineExtractor.extractOutline(pdfLocalFile)
    }

    val annotationsByPage = remember(fileAnnotations) {
        fileAnnotations.filterNot { it.isInkLayerDefinition || it.isReaderMedia }.groupBy { it.pageNumber }.toSortedMap()
    }
    val textPages = remember(allDocumentPages) {
        allDocumentPages
            .filter { it.extractedText.isNotBlank() }
            .sortedBy { it.pageNumber }
    }

    ModalBottomSheet(
        shape = com.example.ui.components.KnowraSheetShape,
        dragHandle = { com.example.ui.components.KnowraSheetGrip() },
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = com.example.ui.components.readerSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
                .testTag("pdf_page_navigator_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Sheet Title and current-page bookmark
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (isAr) "التنقل بين الصفحات" else com.example.core.uiLabel("Page Navigator"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = documentName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (onToggleBookmark != null) {
                val marked = annotationsByPage[currentPageNumber].orEmpty().any { it.isPageBookmark }
                IconButton(onClick = { onToggleBookmark(currentPageNumber) },
                    modifier = Modifier.testTag("pdf_page_bookmark_toggle")) {
                    Icon(if (marked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = if (isAr) { if (marked) "إزالة علامة الصفحة" else "حفظ علامة الصفحة" }
                        else if (marked) "Remove bookmark" else "Bookmark page",
                        tint = if (marked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            IconButton(onClick = onDismiss, modifier = Modifier.testTag("pdf_close_pages")) {
                Icon(com.example.ui.components.ReaderIcons.X, if (isAr) "إغلاق" else com.example.core.uiLabel("Close"))
            }
            }

            // Recently Visited Pages Quick Strip
            val recentFiltered = remember(recentlyVisitedPages, currentPageNumber, safeTotal) {
                recentlyVisitedPages.filter { it in 1..safeTotal && it != currentPageNumber }.take(6)
            }
            if (recentFiltered.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isAr) "زرتها مؤخراً:" else "${com.example.core.uiLabel("Recent")}:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    recentFiltered.forEach { page ->
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.pill),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .clip(RoundedCornerShape(ScholarRadius.pill))
                                .clickable {
                                    onJumpToPage(page)
                                    onDismiss()
                                }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (isAr) "ص $page" else "${com.example.core.uiLabel("Page")} $page",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
            }

            // Direct Jump Slider + Numeric Input
            Surface(
                shape = RoundedCornerShape(ScholarRadius.md),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val submitPage: () -> Unit = {
                                when (val res = PdfPageJumpParser.parse(pageInput, safeTotal)) {
                                    is PdfPageJumpParser.Result.Jump -> {
                                        onJumpToPage(res.page)
                                        onDismiss()
                                        if (res.wasClamped) {
                                            onInvalidPageInput(
                                                if (isAr) "تم الانتقال إلى آخر صفحة ($safeTotal)"
                                                else "${com.example.core.uiLabel("Clamped to last page")} ($safeTotal)"
                                            )
                                        }
                                    }
                                    PdfPageJumpParser.Result.Invalid -> {
                                        onInvalidPageInput(
                                            if (isAr) "أدخل رقم صفحة بين 1 و $safeTotal"
                                            else "${com.example.core.uiLabel("Enter a page between 1 and")} $safeTotal"
                                        )
                                    }
                                }
                        }
                        OutlinedTextField(
                            value = pageInput,
                            onValueChange = { raw ->
                                pageInput = PdfPageJumpParser.filterDigits(raw)
                                val parsed = pageInput.toIntOrNull()
                                if (parsed != null && parsed in 1..safeTotal) {
                                    sliderPage = parsed.toFloat()
                                }
                            },
                            singleLine = true,
                            label = { Text(if (isAr) "صفحة" else com.example.core.uiLabel("Page")) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = androidx.compose.ui.text.input.ImeAction.Go),
                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onGo = { submitPage() }),
                            modifier = Modifier
                                .width(76.dp)
                                .testTag("pdf_nav_jump_input")
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                text = "${sliderPage.roundToInt()} / $safeTotal",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }

                    if (safeTotal > 1) {
                        com.example.ui.components.KnowraSlider(
                            value = sliderPage,
                            onValueChange = {
                                sliderPage = it
                                pageInput = it.roundToInt().toString()
                            },
                            onValueChangeFinished = {
                                val target = sliderPage.roundToInt().coerceIn(1, safeTotal)
                                onJumpToPage(target)
                            },
                            valueRange = 1f..safeTotal.toFloat(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Segmented Tabs (hide Outline if no extracted text pages exist)
            val tabs = buildList {
                add(Triple(PageNavigatorTab.THUMBNAILS, if (isAr) "الصفحات" else com.example.core.uiLabel("Pages"), Icons.Rounded.GridView))
                add(
                    Triple(
                        PageNavigatorTab.ANNOTATIONS,
                        if (isAr) "الملاحظات (${annotationsByPage.size})" else "${com.example.core.uiLabel("Marks")} (${annotationsByPage.size})",
                        Icons.Rounded.Bookmark
                    )
                )
                if (textPages.isNotEmpty()) {
                    add(Triple(PageNavigatorTab.OUTLINE, if (isAr) "فهرس النص" else com.example.core.uiLabel("Text Index"), Icons.AutoMirrored.Rounded.Notes))
                }
            }

            Surface(
                shape = RoundedCornerShape(ScholarRadius.sm),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    tabs.forEach { (tab, label, icon) ->
                        val selected = activeTab == tab
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.xs),
                            color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(ScholarRadius.xs))
                                .clickable { activeTab = tab }
                                .testTag("pdf_nav_tab_${tab.name.lowercase()}")
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.scholarColors.hairlineBorder)

            when (activeTab) {
                PageNavigatorTab.THUMBNAILS -> {
                    val gridState = rememberLazyGridState(
                        initialFirstVisibleItemIndex = (currentPageNumber - 1).coerceIn(0, safeTotal - 1)
                    )
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = 86.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        items(count = safeTotal, key = { idx -> "${pdfFileId}_thumb_${idx + 1}" }) { idx ->
                            val pageNum = idx + 1
                            val isCurrent = pageNum == currentPageNumber
                            val marksCount = annotationsByPage[pageNum]?.size ?: 0
                            Box {
                                PdfPageThumbnailTile(
                                    pageNumber = pageNum,
                                    isCurrent = isCurrent,
                                    marksCount = marksCount,
                                    isAr = isAr,
                                    pdfLocalFile = pdfLocalFile,
                                    pdfPageRenderer = pdfPageRenderer,
                                    onClick = {
                                        onJumpToPage(pageNum)
                                        onDismiss()
                                    }
                                )
                                if (onEditPage != null || onReorder != null) {
                                    var menu by remember(pageNum) { mutableStateOf(false) }
                                    Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                                        Surface(shape = MaterialTheme.shapes.large, shadowElevation = 2.dp) {
                                            IconButton({ menu = true }, Modifier.size(44.dp).testTag("page_options_$pageNum")) {
                                                Icon(Icons.Rounded.MoreHoriz, if (isAr) "خيارات الصفحة $pageNum" else "Page $pageNum options")
                                            }
                                        }
                                        DropdownMenu(menu, { menu = false }) {
                                            if (onEditPage != null) DropdownMenuItem(
                                                { Text(if (isAr) "تعديل الصفحة" else "Edit page") },
                                                { menu = false; onEditPage(pageNum); onDismiss() })
                                            if (onReorder != null) {
                                                DropdownMenuItem({ Text(if (isAr) "نقل إلى…" else "Move to…") },
                                                    { menu = false; pending = pageNum to false }, enabled = safeTotal > 1)
                                                DropdownMenuItem({ Text(if (isAr) "حذف الصفحة" else "Delete page",
                                                    color = if (safeTotal > 1) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline) },
                                                    { menu = false; pending = pageNum to true }, enabled = safeTotal > 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                PageNavigatorTab.ANNOTATIONS -> {
                    if (annotationsByPage.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isAr) {
                                    "لا توجد ملاحظات أو تظليلات محفوظة بعد. استخدم القلم أو التحديد لإضافة علاماتك."
                                } else {
                                    "${com.example.core.uiLabel("No annotations or sticky notes saved yet. Use the pen or text selection to mark pages")}."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            items(
                                items = annotationsByPage.entries.toList(),
                                key = { (page, _) -> "marks_page_$page" }
                            ) { (page, anns) ->
                                val stickyNote = anns.firstOrNull { it.isStickyNote || it.textOverlay.isNotBlank() }
                                val marked = anns.any { it.isPageBookmark }
                                val inkCount = anns.count { !it.isPageBookmark }
                                Surface(
                                    shape = RoundedCornerShape(ScholarRadius.md),
                                    color = if (page == currentPageNumber) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(ScholarRadius.md))
                                        .clickable {
                                            onJumpToPage(page)
                                            onDismiss()
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (stickyNote != null) Icons.AutoMirrored.Rounded.StickyNote2 else Icons.Rounded.Bookmark,
                                            contentDescription = null,
                                            tint = if (stickyNote != null) MaterialTheme.scholarColors.warning
                                            else MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (marked) {
                                                    if (isAr) "الصفحة $page • محفوظة" else "Page $page • Bookmarked"
                                                } else if (isAr) "الصفحة $page ($inkCount علامة)" else "Page $page ($inkCount marks)",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold
                                            )
                                            val preview = stickyNote?.noteTitle?.let(com.example.domain.pdf.StickyNoteStyle::title)?.takeIf { it.isNotBlank() }
                                                ?: stickyNote?.textOverlay?.takeIf { it.isNotBlank() }
                                                ?: anns.firstOrNull { it.anchoredText.isNotBlank() }?.anchoredText
                                            if (!preview.isNullOrBlank()) {
                                                Text(
                                                    text = preview,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                PageNavigatorTab.OUTLINE -> {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        if (pdfOutline.isNotEmpty()) {
                            item(key = "pdf_embedded_outline_header") {
                                Text(
                                    text = if (isAr) "فهرس المستند الأصلي (${pdfOutline.size})" else "${com.example.core.uiLabel("Document Outline")} (${pdfOutline.size})",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                            items(
                                items = pdfOutline,
                                key = { "toc_${it.pageNumber}_${it.depth}_${it.title.hashCode()}" }
                            ) { entry ->
                                Surface(
                                    shape = RoundedCornerShape(ScholarRadius.md),
                                    color = if (entry.pageNumber == currentPageNumber) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = (entry.depth * 14).dp)
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(ScholarRadius.md))
                                        .clickable {
                                            onJumpToPage(entry.pageNumber)
                                            onDismiss()
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Bookmark,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = entry.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (entry.depth == 0) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = if (isAr) "ص ${entry.pageNumber}" else "${com.example.core.uiLabel("Page")} ${entry.pageNumber}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            if (textPages.isNotEmpty()) {
                                item(key = "pdf_text_index_divider") {
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                    Text(
                                        text = if (isAr) "فهرس الصفحات النصية" else com.example.core.uiLabel("Page Text Index"),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        items(
                            items = textPages,
                            key = { "outline_page_${it.pageNumber}" }
                        ) { pageEntity ->
                            val firstLine = remember(pageEntity.extractedText) {
                                pageEntity.extractedText.lineSequence()
                                    .map { it.trim() }
                                    .firstOrNull { it.isNotEmpty() }
                                    .orEmpty()
                            }
                            Surface(
                                shape = RoundedCornerShape(ScholarRadius.md),
                                color = if (pageEntity.pageNumber == currentPageNumber) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(ScholarRadius.md))
                                    .clickable {
                                        onJumpToPage(pageEntity.pageNumber)
                                        onDismiss()
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(ScholarRadius.xs),
                                        color = MaterialTheme.colorScheme.secondaryContainer
                                    ) {
                                        Text(
                                            text = pageEntity.pageNumber.toString(),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                    Text(
                                        text = firstLine.ifBlank {
                                            if (isAr) "صفحة ${pageEntity.pageNumber}" else "${com.example.core.uiLabel("Page")} ${pageEntity.pageNumber}"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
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

@Composable
private fun PdfPageThumbnailTile(
    pageNumber: Int,
    isCurrent: Boolean,
    marksCount: Int,
    isAr: Boolean = true,
    pdfLocalFile: File?,
    pdfPageRenderer: PdfPageRenderer?,
    onClick: () -> Unit
) {
    val thumbBitmap by produceState<Bitmap?>(
        initialValue = pdfLocalFile?.takeIf { it.exists() }?.let { file ->
            pdfPageRenderer?.getCachedPageBitmap(file, pageNumber, 220, 1.0f)
        },
        pdfLocalFile?.absolutePath,
        pageNumber
    ) {
        val file = pdfLocalFile
        val renderer = pdfPageRenderer
        if (file != null && renderer != null && file.exists()) {
            val rendered = renderer.renderPageToBitmap(
                file = file,
                pageNumber = pageNumber,
                maxDimension = 220,
                zoomScale = 1.0f
            )
            if (rendered != null && !rendered.isRecycled) {
                value = rendered
            }
        }
    }

    LaunchedEffect(thumbBitmap) { /* keep reactive */ }

    Surface(
        shape = RoundedCornerShape(ScholarRadius.sm),
        color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (isCurrent) 2.dp else 0.75.dp,
            color = if (isCurrent) MaterialTheme.colorScheme.primary
            else MaterialTheme.scholarColors.hairlineBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ScholarRadius.sm))
            .clickable(onClick = onClick)
            .testTag("pdf_thumbnail_$pageNumber")
    ) {
        Column(
            modifier = Modifier.padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.707f)
                    .clip(RoundedCornerShape(ScholarRadius.xs))
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                val bmp = thumbBitmap?.takeIf { !it.isRecycled }
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = if (isAr) "معاينة صفحة $pageNumber" else "${com.example.core.uiLabel("Page")} $pageNumber ${com.example.core.uiLabel("thumbnail")}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                }

                if (marksCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.pill),
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(3.dp)
                    ) {
                        Text(
                            text = marksCount.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            Text(
                text = pageNumber.toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                color = if (isCurrent) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
