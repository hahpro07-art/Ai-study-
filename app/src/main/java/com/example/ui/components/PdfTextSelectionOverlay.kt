package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.data.local.PdfPageEntity
import com.example.domain.pdf.PageViewportRect
import com.example.domain.pdf.PdfDocumentSearchMatch
import com.example.domain.pdf.PdfInputSourcePolicy
import com.example.domain.pdf.PdfPageTextLayer
import com.example.domain.pdf.PdfTextSelection
import com.example.domain.pdf.PdfTextSelectionEngine
import com.example.domain.pdf.StylusHardwareEventBus
import com.example.domain.pdf.TextSelectionGranularity
import kotlin.math.roundToInt

/**
 * Interactive Finger-Only PDF Text Selection Overlay:
 * - Renders crisp line highlight boxes aligned with exact PDFBox text coordinates.
 * - Renders draggable Start & End teardrop selection handles that strictly accept Finger/Mouse
 *   events (NEVER Stylus/Eraser) and consume pointer events on `PointerEventPass.Initial` so the
 *   underlying `LazyColumn` does NOT scroll while adjusting handles.
 * - Anchors a floating Contextual Action Bar smartly above/below the selection with:
 *   Word / Sentence / Paragraph expansion, Copy, Translate, Search, Highlight, Underline, Ask AI, and Close.
 */
@Composable
fun PdfTextSelectionOverlay(
    selection: PdfTextSelection,
    textLayer: PdfPageTextLayer,
    pageRect: PageViewportRect,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    language: AppLanguage,
    allDocumentPages: List<PdfPageEntity>,
    onSelectionChanged: (PdfTextSelection) -> Unit,
    onHandleDraggingChanged: (Boolean) -> Unit,
    onHighlightSelection: (PdfTextSelection) -> Unit,
    onUnderlineSelection: (PdfTextSelection) -> Unit,
    onAskAiSelection: (PdfTextSelection) -> Unit,
    onJumpToPage: (Int) -> Unit,
    onTranslateSelectedText: suspend (selectedText: String, pageContext: String) -> Result<String>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val isAr = language == AppLanguage.AR

    val latestSelection by rememberUpdatedState(selection)
    val latestLayer by rememberUpdatedState(textLayer)
    val latestPageRect by rememberUpdatedState(pageRect)
    val latestOnSelectionChanged by rememberUpdatedState(onSelectionChanged)
    val latestOnHandleDraggingChanged by rememberUpdatedState(onHandleDraggingChanged)

    var showTranslateDialog by remember(selection.selectedText) { mutableStateOf(false) }
    var translationLoading by remember(selection.selectedText) { mutableStateOf(false) }
    var translationResult by remember(selection.selectedText) { mutableStateOf<String?>(null) }
    var translationError by remember(selection.selectedText) { mutableStateOf<String?>(null) }

    var showSearchDialog by remember(selection.selectedText) { mutableStateOf(false) }
    val searchResults = remember(showSearchDialog, selection.selectedText, allDocumentPages) {
        if (!showSearchDialog) emptyList()
        else {
            val query = selection.selectedText.trim().take(80)
            PdfTextSelectionEngine.searchInDocumentPages(
                query = query,
                pages = allDocumentPages.map { it.pageNumber to it.extractedText }
            )
        }
    }

    LaunchedEffect(showTranslateDialog, selection.selectedText) {
        if (showTranslateDialog && translationResult == null && !translationLoading) {
            translationLoading = true
            translationError = null
            val pageText = allDocumentPages.firstOrNull { it.pageNumber == selection.pageNumber }?.extractedText.orEmpty()
            val res = onTranslateSelectedText(selection.selectedText, pageText)
            res.onSuccess { text ->
                translationResult = text
            }.onFailure { err ->
                translationError = err.localizedMessage ?: if (isAr) {
                    "تعذّر الاتصال بخدمة الترجمة."
                } else {
                    "Could not reach the translation service."
                }
            }
            translationLoading = false
        }
    }

    val highlightColor = MaterialTheme.colorScheme.primary
    val handleSizeDp = 28.dp
    val handleSizePx = with(density) { handleSizeDp.toPx() }
    val handleHalfPx = handleSizePx * 0.5f

    Box(modifier = modifier.fillMaxSize()) {
        // 1. Highlight rectangles over selected text lines (pure drawing, passes through taps)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val rect = latestPageRect
            for (lineRect in latestSelection.lineRects) {
                val leftPx = rect.leftPx + lineRect.left * rect.widthPx
                val topPx = rect.topPx + lineRect.top * rect.heightPx
                val widthPx = (lineRect.width * rect.widthPx).coerceAtLeast(6f)
                val heightPx = (lineRect.height * rect.heightPx).coerceAtLeast(10f)
                drawRoundRect(
                    color = highlightColor.copy(alpha = 0.28f),
                    topLeft = Offset(leftPx, topPx),
                    size = Size(widthPx, heightPx),
                    cornerRadius = CornerRadius(6f, 6f)
                )
            }

            // Crisp vertical edge bars at selection start and end
            val startAnchorX = rect.leftPx +
                (if (latestSelection.isRtl) latestSelection.startHandleRect.right else latestSelection.startHandleRect.left) * rect.widthPx
            val startTopY = rect.topPx + latestSelection.startHandleRect.top * rect.heightPx
            val startBottomY = rect.topPx + latestSelection.startHandleRect.bottom * rect.heightPx
            drawLine(
                color = highlightColor,
                start = Offset(startAnchorX, startTopY),
                end = Offset(startAnchorX, startBottomY),
                strokeWidth = 4f
            )

            val endAnchorX = rect.leftPx +
                (if (latestSelection.isRtl) latestSelection.endHandleRect.left else latestSelection.endHandleRect.right) * rect.widthPx
            val endTopY = rect.topPx + latestSelection.endHandleRect.top * rect.heightPx
            val endBottomY = rect.topPx + latestSelection.endHandleRect.bottom * rect.heightPx
            drawLine(
                color = highlightColor,
                start = Offset(endAnchorX, endTopY),
                end = Offset(endAnchorX, endBottomY),
                strokeWidth = 4f
            )
        }

        // 2. Start & End Draggable Selection Handles (FINGER ONLY — strictly ignores Stylus/Eraser!)
        val startHandleX = (
            pageRect.leftPx +
                (if (selection.isRtl) selection.startHandleRect.right else selection.startHandleRect.left) * pageRect.widthPx
            )
        val startHandleY = pageRect.topPx + selection.startHandleRect.bottom * pageRect.heightPx

        val endHandleX = (
            pageRect.leftPx +
                (if (selection.isRtl) selection.endHandleRect.left else selection.endHandleRect.right) * pageRect.widthPx
            )
        val endHandleY = pageRect.topPx + selection.endHandleRect.bottom * pageRect.heightPx

        SelectionDragHandle(
            centerX = startHandleX,
            topY = startHandleY,
            handleHalfPx = handleHalfPx,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            handleColor = highlightColor,
            isStart = true,
            onDragStart = { latestOnHandleDraggingChanged(true) },
            onDragViewportDelta = { absViewportX, absViewportY ->
                val rect = latestPageRect
                val normX = ((absViewportX - rect.leftPx) / rect.widthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                val normY = ((absViewportY - rect.topPx) / rect.heightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                val updated = PdfTextSelectionEngine.updateSelectionHandle(
                    layer = latestLayer,
                    current = latestSelection,
                    isStartHandle = true,
                    normX = normX,
                    normY = normY
                )
                if (updated != latestSelection) {
                    latestOnSelectionChanged(updated)
                }
            },
            onDragEnd = { latestOnHandleDraggingChanged(false) },
            modifier = Modifier.testTag("pdf_selection_handle_start")
        )

        SelectionDragHandle(
            centerX = endHandleX,
            topY = endHandleY,
            handleHalfPx = handleHalfPx,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            handleColor = highlightColor,
            isStart = false,
            onDragStart = { latestOnHandleDraggingChanged(true) },
            onDragViewportDelta = { absViewportX, absViewportY ->
                val rect = latestPageRect
                val normX = ((absViewportX - rect.leftPx) / rect.widthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                val normY = ((absViewportY - rect.topPx) / rect.heightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                val updated = PdfTextSelectionEngine.updateSelectionHandle(
                    layer = latestLayer,
                    current = latestSelection,
                    isStartHandle = false,
                    normX = normX,
                    normY = normY
                )
                if (updated != latestSelection) {
                    latestOnSelectionChanged(updated)
                }
            },
            onDragEnd = { latestOnHandleDraggingChanged(false) },
            modifier = Modifier.testTag("pdf_selection_handle_end")
        )

        // 3. Smartly Anchored Floating Contextual Selection Action Toolbar
        val bounds = selection.overallBounds
        val selTopPx = pageRect.topPx + bounds.top * pageRect.heightPx
        val selBottomPx = pageRect.topPx + bounds.bottom * pageRect.heightPx
        val toolbarApproxHeightPx = with(density) { 104.dp.toPx() }
        val topMarginPx = with(density) { 12.dp.toPx() }
        val toolbarY = if (selTopPx - toolbarApproxHeightPx - topMarginPx > topMarginPx) {
            (selTopPx - toolbarApproxHeightPx - topMarginPx).roundToInt()
        } else {
            (selBottomPx + with(density) { 36.dp.toPx() })
                .coerceAtMost((viewportHeightPx - toolbarApproxHeightPx - topMarginPx).coerceAtLeast(topMarginPx))
                .roundToInt()
        }.coerceIn(topMarginPx.roundToInt(), (viewportHeightPx - toolbarApproxHeightPx).coerceAtLeast(topMarginPx).roundToInt())

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 8.dp,
            shadowElevation = 10.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(0, toolbarY) }
                .padding(horizontal = 10.dp)
                .testTag("pdf_text_selection_toolbar")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Row 1: Granularity quick-expand chips (Word / Sentence / Paragraph) + Close
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GranularityPill(
                        label = if (isAr) "كلمة" else "Word",
                        selected = selection.granularity == TextSelectionGranularity.WORD,
                        onClick = {
                            PdfTextSelectionEngine.selectWord(textLayer, selection.startWordIndex)?.let {
                                onSelectionChanged(it)
                            }
                        },
                        testTag = "pdf_sel_granularity_word"
                    )
                    GranularityPill(
                        label = if (isAr) "جملة" else "Sentence",
                        selected = selection.granularity == TextSelectionGranularity.SENTENCE,
                        onClick = {
                            onSelectionChanged(PdfTextSelectionEngine.expandToSentence(textLayer, selection))
                        },
                        testTag = "pdf_sel_granularity_sentence"
                    )
                    GranularityPill(
                        label = if (isAr) "فقرة" else "Paragraph",
                        selected = selection.granularity == TextSelectionGranularity.PARAGRAPH,
                        onClick = {
                            onSelectionChanged(PdfTextSelectionEngine.expandToParagraph(textLayer, selection))
                        },
                        testTag = "pdf_sel_granularity_paragraph"
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("pdf_sel_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = if (isAr) "إلغاء التحديد" else "Clear selection",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Row 2: Contextual Actions (Copy, Translate, Search, Highlight, Underline, Ask AI)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SelectionActionChip(
                        icon = Icons.Rounded.ContentCopy,
                        label = if (isAr) "نسخ" else "Copy",
                        testTag = "pdf_sel_action_copy",
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cb?.setPrimaryClip(ClipData.newPlainText("ScholarAI PDF Selection", selection.selectedText))
                            Toast.makeText(
                                context,
                                if (isAr) "تم نسخ النص المحدد" else "Selected text copied",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    )
                    SelectionActionChip(
                        icon = Icons.Rounded.Translate,
                        label = if (isAr) "ترجمة" else "Translate",
                        testTag = "pdf_sel_action_translate",
                        onClick = { showTranslateDialog = true }
                    )
                    SelectionActionChip(
                        icon = Icons.Rounded.Search,
                        label = if (isAr) "بحث" else "Search",
                        testTag = "pdf_sel_action_search",
                        onClick = { showSearchDialog = true }
                    )
                    SelectionActionChip(
                        icon = Icons.Rounded.Highlight,
                        label = if (isAr) "تظليل" else "Highlight",
                        testTag = "pdf_sel_action_highlight",
                        onClick = {
                            onHighlightSelection(selection)
                            onDismiss()
                        }
                    )
                    SelectionActionChip(
                        icon = Icons.Rounded.FormatUnderlined,
                        label = if (isAr) "تسطير" else "Underline",
                        testTag = "pdf_sel_action_underline",
                        onClick = {
                            onUnderlineSelection(selection)
                            onDismiss()
                        }
                    )
                    SelectionActionChip(
                        icon = Icons.Rounded.AutoAwesome,
                        label = if (isAr) "اسأل AI" else "Ask AI",
                        highlighted = true,
                        testTag = "pdf_sel_action_ask_ai",
                        onClick = {
                            onAskAiSelection(selection)
                            onDismiss()
                        }
                    )
                }
            }
        }
    }

    // Inline Translation Dialog
    if (showTranslateDialog) {
        AlertDialog(
            onDismissRequest = { showTranslateDialog = false },
            title = {
                Text(
                    text = if (isAr) "ترجمة النص المحدد" else "Translate Selection",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = selection.selectedText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    HorizontalDivider()
                    when {
                        translationLoading -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(vertical = 8.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text(
                                    text = if (isAr) "جارٍ الترجمة بدقة أكاديمية..." else "Translating accurately...",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                        translationError != null -> {
                            Text(
                                text = translationError.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        else -> {
                            Text(
                                text = translationResult.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                if (!translationResult.isNullOrBlank()) {
                    TextButton(
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cb?.setPrimaryClip(ClipData.newPlainText("ScholarAI Translation", translationResult))
                            Toast.makeText(
                                context,
                                if (isAr) "تم نسخ الترجمة" else "Translation copied",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    ) {
                        Text(if (isAr) "نسخ الترجمة" else "Copy Translation")
                    }
                }
                TextButton(onClick = { showTranslateDialog = false }) {
                    Text(if (isAr) "إغلاق" else "Close")
                }
            }
        )
    }

    // In-PDF Search Matches Dialog
    if (showSearchDialog) {
        AlertDialog(
            onDismissRequest = { showSearchDialog = false },
            title = {
                Text(
                    text = if (isAr) {
                        "نتائج البحث في الملف (${searchResults.size})"
                    } else {
                        "In-Document Search (${searchResults.size})"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                if (searchResults.isEmpty()) {
                    Text(
                        text = if (isAr) {
                            "لم يتم العثور على مطابقات إضافية داخل النص المستخرج لهذا الملف."
                        } else {
                            "No additional matches found in the extracted text of this PDF."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 340.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(searchResults, key = { it.pageNumber }) { match: PdfDocumentSearchMatch ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showSearchDialog = false
                                        onDismiss()
                                        onJumpToPage(match.pageNumber)
                                    }
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = if (isAr) {
                                            "صفحة ${match.pageNumber} • ${match.matchCount} مطابقة"
                                        } else {
                                            "Page ${match.pageNumber} • ${match.matchCount} match(es)"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = match.snippet,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSearchDialog = false }) {
                    Text(if (isAr) "إغلاق" else "Close")
                }
            }
        )
    }
}

@Composable
private fun SelectionDragHandle(
    centerX: Float,
    topY: Float,
    handleHalfPx: Float,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    handleColor: Color,
    isStart: Boolean,
    onDragStart: () -> Unit,
    onDragViewportDelta: (absViewportX: Float, absViewportY: Float) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val latestCenterX by rememberUpdatedState(centerX)
    val latestTopY by rememberUpdatedState(topY)
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragViewportDelta by rememberUpdatedState(onDragViewportDelta)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)

    val offsetX = (centerX - handleHalfPx).coerceIn(0f, (viewportWidthPx - handleHalfPx * 2f).coerceAtLeast(0f)).roundToInt()
    val offsetY = topY.coerceIn(0f, (viewportHeightPx - handleHalfPx * 2f).coerceAtLeast(0f)).roundToInt()

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .offset { IntOffset(offsetX, offsetY) }
            .size(34.dp)
            .pointerInput(isStart) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val recentAgeMs = System.currentTimeMillis() - StylusHardwareEventBus.lastObservedMotionToolTimeMs
                    val pointerKind = PdfInputSourcePolicy.resolvePointerKind(
                        composePointerType = down.type,
                        recentMotionEventToolType = StylusHardwareEventBus.lastObservedMotionToolType,
                        recentToolAgeMs = recentAgeMs
                    )
                    // STRICT SEPARATION: Stylus/M-Pencil MUST NEVER drag text selection handles!
                    if (!PdfInputSourcePolicy.canDragSelectionHandle(pointerKind)) {
                        return@awaitEachGesture
                    }
                    down.consume()
                    latestOnDragStart()
                    var currentAbsX = latestCenterX
                    var currentAbsY = latestTopY - 8f
                    var prevPos = down.position
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            val delta = change.position - prevPos
                            prevPos = change.position
                            currentAbsX += delta.x
                            currentAbsY += delta.y
                            change.consume()
                            latestOnDragViewportDelta(currentAbsX, currentAbsY)
                        }
                    } finally {
                        latestOnDragEnd()
                    }
                }
            }
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .background(
                    color = handleColor,
                    shape = if (isStart) {
                        RoundedCornerShape(topStart = 2.dp, topEnd = 10.dp, bottomStart = 10.dp, bottomEnd = 10.dp)
                    } else {
                        RoundedCornerShape(topStart = 10.dp, topEnd = 2.dp, bottomStart = 10.dp, bottomEnd = 10.dp)
                    }
                )
        )
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(Color.White.copy(alpha = 0.9f), CircleShape)
        )
    }
}

@Composable
private fun GranularityPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun SelectionActionChip(
    icon: ImageVector,
    label: String,
    testTag: String,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = if (highlighted) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier
            .height(36.dp)
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (highlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (highlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
