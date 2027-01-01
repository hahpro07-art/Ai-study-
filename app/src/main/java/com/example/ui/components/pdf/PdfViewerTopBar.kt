package com.example.ui.components.pdf

import androidx.compose.ui.draw.rotate
import com.example.ui.components.readerEntrance
import com.example.ui.components.ReaderIcons
import com.example.ui.components.readerSurface
import com.example.ui.components.tourAnchor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import com.example.ui.components.LocalReaderSection
import com.example.ui.components.ReaderSection
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationSearching
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.VerticalSplit
import com.example.ui.components.KnowraMenu as DropdownMenu
import com.example.ui.components.KnowraMenuItem as DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.local.PdfFileEntity
import com.example.domain.pdf.ActiveSourceHighlight
import com.example.domain.pdf.HandwritingToolSettings
import com.example.domain.pdf.PdfNavigationUndoEntry
import com.example.ui.components.WorkspaceSplitDisplayMode
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder
import kotlin.math.roundToInt

/** A text-only switcher. Back is available inside the same menu. */
@Composable
fun PdfViewerTopBar(
    documentTitle: String?,
    hasDocument: Boolean,
    currentPageNumber: Int,
    totalPages: Int,
    isAr: Boolean,
    onOpenPageNavigator: () -> Unit,
    subjectTitle: String? = null,
    workspaceFiles: List<PdfFileEntity> = emptyList(),
    selectedFileId: String? = null,
    onBack: (() -> Unit)? = null,
    onSelectWorkspaceFile: ((String) -> Unit)? = null,
    onToggleFilesDrawer: (() -> Unit)? = null,
    emptyActions: @Composable () -> Unit = {}
) {
    val safeTotal = totalPages.coerceAtLeast(1)
    val safePage = currentPageNumber.coerceIn(1, safeTotal)
    var showFileSwitcherMenu by remember { mutableStateOf(false) }
    Row(horizontalArrangement = com.example.ui.components.headerArrangement(0.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.size(38.dp).testTag("workspace_back_button")) {
                Icon(ReaderIcons.ArrowLeft, if (isAr) "العودة إلى المكتبة" else com.example.core.uiLabel("Back to library"),
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(21.dp).rotate(if ((LocalLayoutDirection.current == LayoutDirection.Rtl) != com.example.ui.components.LocalHeadersReversed.current) 180f else 0f))
            }
        }
        Box(if (workspaceFiles.size > 1 && onSelectWorkspaceFile != null) Modifier else Modifier.weight(1f)) {
            Row(
                Modifier.readerEntrance(documentTitle).testTag("workspace_document_switcher_button")
                    .clickable { if (onToggleFilesDrawer != null) onToggleFilesDrawer() else showFileSwitcherMenu = true }
                    .padding(horizontal = 5.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(ReaderIcons.BookOpen, null, modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary)
                Text(if (isAr) "الملفات" else com.example.core.uiLabel("Files"),
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)

            }
                DropdownMenu(
                    expanded = showFileSwitcherMenu,
                    onDismissRequest = { showFileSwitcherMenu = false }
                ) {
                    if (hasDocument) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isAr) "تصفح الشبكة والصفحات ($safePage/$safeTotal)"
                                    else "${com.example.core.uiLabel("Browse Pages Grid")} ($safePage/$safeTotal)",
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    ReaderIcons.Grid2x2,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                showFileSwitcherMenu = false
                                onOpenPageNavigator()
                            },
                            modifier = Modifier.testTag("pdf_header_title_block")
                        )
                        if (workspaceFiles.isNotEmpty() || onToggleFilesDrawer != null) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        }
                    }

                    if (workspaceFiles.isNotEmpty() && onSelectWorkspaceFile != null) {
                        MenuSectionLabel(
                            text = if (!subjectTitle.isNullOrBlank()) {
                                "$subjectTitle (${workspaceFiles.size})"
                            } else if (isAr) "ملفات المادة" else com.example.core.uiLabel("Subject Files")
                        )
                        workspaceFiles.forEachIndexed { idx, file ->
                            val isActive = file.id == selectedFileId || (selectedFileId == null && idx == 0)
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = file.displayName,
                                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isActive) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Text(
                                            text = if (isAr) "${file.pageCount}ص" else "${file.pageCount}p",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.PictureAsPdf,
                                        contentDescription = null,
                                        tint = if (isActive) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                trailingIcon = if (isActive) {
                                    {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                onClick = {
                                    showFileSwitcherMenu = false
                                    onSelectWorkspaceFile(file.id)
                                },
                                modifier = Modifier.testTag("quick_file_tab_$idx")
                            )
                        }
                    }


                }
        }
        if (workspaceFiles.size > 1 && onSelectWorkspaceFile != null) {
            val tabs = rememberLazyListState()
            LaunchedEffect(selectedFileId, workspaceFiles.map { it.id }) {
                val index = workspaceFiles.indexOfFirst { it.id == selectedFileId }.coerceAtLeast(0)
                if (index < workspaceFiles.size) tabs.scrollToItem(index)
            }
            LazyRow(state = tabs, horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.weight(1f).testTag("reader_file_tabs")) {
                items(workspaceFiles, key = { it.id }) { file ->
                    val active = file.id == selectedFileId
                    Surface(
                        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        border = if (active) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = .45f)) else null,
                        shape = RoundedCornerShape(9.dp),
                        modifier = Modifier.width(138.dp).height(34.dp)
                            .clickable { onSelectWorkspaceFile(file.id) }.testTag("reader_tab_${file.id}")
                    ) {
                        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(Icons.Rounded.PictureAsPdf, null, Modifier.size(14.dp),
                                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(file.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                }
            }
        }
        if (!hasDocument) emptyActions()
    }
}

@Composable
internal fun ReaderMenuItems(
    dismiss: () -> Unit,
    safePage: Int,
    isAr: Boolean,
    showTextOverlay: Boolean,
    isOcrRunning: Boolean,
    isAddingPagesToKnowledgeBase: Boolean,
    missingKnowledgeBasePagesCount: Int,
    canAddPagesToKnowledgeBase: Boolean,
    handwritingSettings: HandwritingToolSettings,
    onOpenAddToKnowledgeBase: () -> Unit,
    onPinStickyNote: () -> Unit,
    onToggleTextOverlay: () -> Unit,
    onRunPageOcr: () -> Unit,
    onToggleFullscreen: (() -> Unit)?,
    onExportAnnotatedPdf: () -> Unit,
    onRequestClearPageAnnotations: () -> Unit,
    showWorkspaceSplitControls: Boolean = false,
    splitDisplayMode: WorkspaceSplitDisplayMode = WorkspaceSplitDisplayMode.SPLIT,
    splitRatio: Float = 0.64f,
    onSelectSplitMode: ((WorkspaceSplitDisplayMode, Float?) -> Unit)? = null,
    onShareDocument: (() -> Unit)? = null,
    onPrintDocument: (() -> Unit)? = null,
    onSharePageImage: (() -> Unit)? = null,
    onPageMedia: (() -> Unit)? = null,
    onAppendPdfPage: (() -> Unit)? = null,
    onExpandPdfPageCopy: (() -> Unit)? = null,
    onExtractImages: (() -> Unit)? = null,
    supportsOfficeInk: Boolean = false,
    officeOptions: (() -> Unit)? = null,
    hasNativeViewer: Boolean = false
) {
    val section = LocalReaderSection.current
    PdfDocumentActionsMenu(
                    hasNativeViewer = hasNativeViewer,
                    pageActions = {
                        @Composable
                        fun action(title: String, tag: String, enabled: Boolean = true, run: () -> Unit) {
                            DropdownMenuItem(
                                text = { Text(title) }, enabled = enabled,
                                leadingIcon = { Icon(when (tag) {
                                    "toggle_pdf_text_overlay_button" -> ReaderIcons.Type
                                    "reader_fullscreen" -> ReaderIcons.Maximize
                                    "pdf_add_to_knowledge_base_menu_item" -> Icons.Rounded.LibraryBooks
                                    "analyze_page_ocr_button" -> ReaderIcons.ScanText
                                    "pdf_menu_sticky_note" -> ReaderIcons.FilePenLine
                                    "pdf_append_page" -> Icons.Rounded.Add
                                    "pdf_expand_page" -> Icons.Rounded.OpenInFull
                                    "pdf_page_media" -> Icons.Rounded.PlayCircle
                                    else -> ReaderIcons.Settings2
                                }, null) },
                                modifier = Modifier.testTag(tag),
                                onClick = { dismiss(); run() }
                            )
                        }
                        if (section == ReaderSection.PAGE && canAddPagesToKnowledgeBase) {
                            val label = when {
                                isAddingPagesToKnowledgeBase -> if (isAr) "جارٍ الفهرسة…" else "${com.example.core.uiLabel("Indexing")}…"
                                missingKnowledgeBasePagesCount > 0 -> if (isAr) "فهرسة الصفحات المتبقية ($missingKnowledgeBasePagesCount)" else "${com.example.core.uiLabel("Index remaining pages")} ($missingKnowledgeBasePagesCount)"
                                else -> if (isAr) "إضافة إلى المواضيع" else com.example.core.uiLabel("Add to Topics")
                            }
                            action(label, "pdf_add_to_knowledge_base_menu_item", !isAddingPagesToKnowledgeBase, onOpenAddToKnowledgeBase)
                        }
                        if (section == ReaderSection.FILE) {
                        action(
                            if (showTextOverlay) (if (isAr) "عرض الملف" else com.example.core.uiLabel("Show document"))
                            else (if (isAr) "النص المستخرج" else com.example.core.uiLabel("Extracted text")),
                            "toggle_pdf_text_overlay_button", run = onToggleTextOverlay
                        )
                        }
                        if (section == ReaderSection.VIEW) {
                        if (onToggleFullscreen != null) action(
                            if (isAr) "ملء الشاشة" else com.example.core.uiLabel("Fullscreen"), "reader_fullscreen", run = onToggleFullscreen
                        )
                        if (officeOptions != null) action(
                            if (isAr) "خيارات العرض" else com.example.core.uiLabel("View options"), "office_view_options", run = officeOptions
                        )
                        }
                        if (section == ReaderSection.PAGE) {
                            onPageMedia?.let { action(if (isAr) "صوت وفيديو" else "Audio & video", "pdf_page_media", run = it) }
                            onAppendPdfPage?.let { action(if (isAr) "إضافة صفحة" else com.example.core.uiLabel("Add page"), "pdf_append_page", run = it) }
                            onExpandPdfPageCopy?.let { action(if (isAr) "توسيع الصفحة (نسخة)" else "Expand page (copy)", "pdf_expand_page", run = it) }
                        }
                        if (section == ReaderSection.PAGE && !hasNativeViewer) {
                            action(if (isAr) "استخراج نص الصفحة (OCR)" else "${com.example.core.uiLabel("Scan page (OCR")})", "analyze_page_ocr_button", !isOcrRunning, onRunPageOcr)
                            action(if (isAr) "إضافة ملاحظة" else com.example.core.uiLabel("Add note"), "pdf_menu_sticky_note", run = onPinStickyNote)
                        }
                    },
                        isAr = isAr,
                        currentPageNumber = safePage,
                        handwritingSettings = handwritingSettings,
                        showWorkspaceSplitControls = showWorkspaceSplitControls,
                        splitDisplayMode = splitDisplayMode,
                        splitRatio = splitRatio,
                        onSelectSplitMode = onSelectSplitMode,
                        onDismiss = dismiss,
                        onRequestClearPageAnnotations = onRequestClearPageAnnotations,
                        onShareDocument = onShareDocument,
                        onPrintDocument = onPrintDocument,
                        onSharePageImage = onSharePageImage,
                        onExtractImages = onExtractImages,
                    onExportAnnotatedPdf = if (hasNativeViewer && !supportsOfficeInk) null else onExportAnnotatedPdf
                    )
}

@Composable
private fun PdfDocumentActionsMenu(
    hasNativeViewer: Boolean,
    pageActions: @Composable () -> Unit,
    isAr: Boolean,
    currentPageNumber: Int,
    handwritingSettings: HandwritingToolSettings,
    showWorkspaceSplitControls: Boolean,
    splitDisplayMode: WorkspaceSplitDisplayMode,
    splitRatio: Float,
    onSelectSplitMode: ((WorkspaceSplitDisplayMode, Float?) -> Unit)?,
    onDismiss: () -> Unit,
    onRequestClearPageAnnotations: () -> Unit,
    onShareDocument: (() -> Unit)? = null,
    onPrintDocument: (() -> Unit)? = null,
    onSharePageImage: (() -> Unit)? = null,
    onExtractImages: (() -> Unit)? = null,
    onExportAnnotatedPdf: (() -> Unit)? = null
) {
        val section = LocalReaderSection.current
        pageActions()
        if (section == ReaderSection.PAGE) {
            if (onSharePageImage != null) {
                DropdownMenuItem(
                    text = { Text(if (isAr) "مشاركة الصفحة كصورة" else com.example.core.uiLabel("Share page as image")) },
                    leadingIcon = { Icon(ReaderIcons.Image, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { onDismiss(); onSharePageImage() },
                    modifier = Modifier.testTag("reader_share_page_image")
                )
            }
            if (hasNativeViewer && onSharePageImage == null) {
                MenuSectionLabel(if (isAr) "لا توجد خيارات لهذه الصفحة" else com.example.core.uiLabel("No page actions available"))
            }
        }
        if (section == ReaderSection.FILE) {
            if (onShareDocument != null) {
                DropdownMenuItem(
                    text = { Text(if (isAr) "مشاركة الملف الأصلي" else com.example.core.uiLabel("Share Original File")) },
                    leadingIcon = {
                        Icon(ReaderIcons.Share2, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    onClick = {
                        onDismiss()
                        onShareDocument()
                    },
                    modifier = Modifier.testTag("pdf_menu_share_file")
                )
            }
            if (onExportAnnotatedPdf != null) {
                DropdownMenuItem(
                    text = { Text(if (isAr) "مشاركة PDF مع الملاحظات" else com.example.core.uiLabel("Share annotated PDF")) },
                    leadingIcon = {
                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    onClick = {
                        onDismiss()
                        onExportAnnotatedPdf()
                    },
                    modifier = Modifier.testTag("pdf_menu_export_annotated")
                )
            }
            if (onExtractImages != null) {
                DropdownMenuItem(
                    text = { Text(if (isAr) "استخراج الصور المضمّنة" else com.example.core.uiLabel("Extract embedded images")) },
                    leadingIcon = { Icon(Icons.Rounded.Collections, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = { onDismiss(); onExtractImages() },
                    modifier = Modifier.testTag("reader_extract_images")
                )
            }
            if (onPrintDocument != null) {
                DropdownMenuItem(
                    text = { Text(if (isAr) "طباعة المستند" else com.example.core.uiLabel("Print PDF")) },
                    leadingIcon = {
                        Icon(ReaderIcons.Printer, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    onClick = {
                        onDismiss()
                        onPrintDocument()
                    },
                    modifier = Modifier.testTag("pdf_menu_print_pdf")
                )
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        }

        if (section == ReaderSection.VIEW && showWorkspaceSplitControls && onSelectSplitMode != null) {
            val pdfPct = (splitRatio.coerceIn(0.25f, 0.75f) * 100).toInt()
            DropdownMenuItem(
                text = {
                    Text(
                        if (splitDisplayMode == WorkspaceSplitDisplayMode.SPLIT) {
                            if (isAr) "✓ عرض مقسّم ($pdfPct% / ${100 - pdfPct}%)" else "✓ ${com.example.core.uiLabel("Split View")} ($pdfPct% / ${100 - pdfPct}%)"
                        } else {
                            if (isAr) "عرض مقسّم (مستند + مساعد)" else "${com.example.core.uiLabel("Split View (Doc + AI")})"
                        }
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.VerticalSplit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = {
                    onDismiss()
                    onSelectSplitMode(WorkspaceSplitDisplayMode.SPLIT, 0.64f)
                }
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        }

        if (section == ReaderSection.PAGE && !hasNativeViewer) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = if (isAr) "مسح شروح الصفحة $currentPageNumber" else "${com.example.core.uiLabel("Clear Page")} $currentPageNumber ${com.example.core.uiLabel("Annotations")}",
                        color = MaterialTheme.colorScheme.error
                    )
                },
                leadingIcon = {
                    Icon(
                        ReaderIcons.Trash,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    onDismiss()
                    onRequestClearPageAnnotations()
                },
                modifier = Modifier.testTag("pdf_menu_clear_page_annotations")
            )
        }
}

@Composable
private fun MenuSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
    )
}

/**
 * Contextual banner displayed only when jumping to an AI source citation or holding a previous position.
 */
@Composable
fun PdfSourceNavigationBanner(
    activeSourceHighlight: ActiveSourceHighlight?,
    previousReadingPosition: PdfNavigationUndoEntry?,
    isAr: Boolean,
    onReturnToPreviousPosition: () -> Unit,
    onDismissSourceHighlight: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = activeSourceHighlight != null || previousReadingPosition != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(ScholarRadius.sm),
            color = MaterialTheme.colorScheme.tertiaryContainer,
            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.25f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .testTag("pdf_source_navigation_banner")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (activeSourceHighlight?.anchor?.isApproximatePageOnly == true) {
                            Icons.Rounded.Info
                        } else {
                            Icons.Rounded.LocationSearching
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    val statusText = when {
                        activeSourceHighlight?.anchor?.isApproximatePageOnly == true ->
                            if (isAr) "صفحة ${activeSourceHighlight.anchor.pageNumber} (موقع تقريبي)"
                            else "${com.example.core.uiLabel("Page")} ${activeSourceHighlight.anchor.pageNumber} (${com.example.core.uiLabel("approx")}.)"
                        activeSourceHighlight != null ->
                            if (isAr) "الموضع المرجعي: ص ${activeSourceHighlight.anchor.pageNumber}"
                            else "${com.example.core.uiLabel("Reference: p")}.${activeSourceHighlight.anchor.pageNumber}"
                        else ->
                            if (isAr) "تم الانتقال إلى المرجع" else com.example.core.uiLabel("Jumped to reference")
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (previousReadingPosition != null) {
                        TextButton(
                            onClick = onReturnToPreviousPosition,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("pdf_return_previous_position_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Undo,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isAr) "ص ${previousReadingPosition.pageNumber}" else "${com.example.core.uiLabel("Page")} ${previousReadingPosition.pageNumber}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    if (activeSourceHighlight != null) {
                        IconButton(onClick = onDismissSourceHighlight) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = if (isAr) "إغلاق التنبيه المرجعي" else com.example.core.uiLabel("Dismiss reference"),
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Minimal translucent corner pill shown exclusively during fullscreen reading so users can
 * always see page progress, jump pages, or exit fullscreen without wasting screen space.
 */
@Composable
fun PdfFullscreenCornerControls(
    currentPageNumber: Int,
    totalPages: Int,
    isAr: Boolean,
    onOpenPageNavigator: () -> Unit,
    onExitFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
    showPage: Boolean = true
) {
    Surface(
        shape = RoundedCornerShape(ScholarRadius.pill),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        border = studioHairlineBorder(0.75f),
        shadowElevation = 4.dp,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 10.dp, end = 2.dp)
        ) {
            if (showPage) CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(ScholarRadius.sm))
                        .clickable(onClick = onOpenPageNavigator)
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "$currentPageNumber / ${totalPages.coerceAtLeast(1)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            IconButton(
                onClick = onExitFullscreen,
                modifier = Modifier.testTag("pdf_fullscreen_exit_fab")
            ) {
                Icon(
                    imageVector = ReaderIcons.Minimize,
                    contentDescription = if (isAr) "إنهاء ملء الشاشة" else com.example.core.uiLabel("Exit fullscreen"),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}


/**
 * Reader-only feedback attached to the current zoom percentage. A newer keyed effect cancels
 * the preceding timeout, so a stale timeout cannot hide the current percentage.
 */
internal class ReaderZoomFeedback(initialPercent: Int) {
    var observedPercent by mutableStateOf(initialPercent)
        private set
    var visible by mutableStateOf(false)
        private set

    fun shouldDisplay(percent: Int): Boolean = visible || percent != observedPercent

    suspend fun onScaleChanged(
        percent: Int,
        awaitTimeout: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) }
    ) {
        if (percent == observedPercent) return
        observedPercent = percent
        visible = true
        awaitTimeout(VISIBLE_MILLIS)
        // The effect is keyed by the percentage and is cancelled on a newer change.
        if (observedPercent == percent) visible = false
    }

    companion object {
        const val VISIBLE_MILLIS = 1300L
    }
}

/** Fixed reader capsule. Only document navigation belongs here; ink controls remain independent. */
@Composable
internal fun PdfFocusReaderHeader(
    documentTitle: String,
    currentPageNumber: Int,
    totalPages: Int,
    zoomScale: () -> Float,
    isAr: Boolean,
    onBack: (() -> Unit)?,
    onOpenFiles: (() -> Unit)?,
    onOpenPageNavigator: () -> Unit,
    modifier: Modifier = Modifier,
    awaitZoomTimeout: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) }
) {
    val zoomPercent = (zoomScale() * 100f).roundToInt()
    val feedback = remember(documentTitle) { ReaderZoomFeedback(zoomPercent) }
    val latestTimeout = androidx.compose.runtime.rememberUpdatedState(awaitZoomTimeout)
    LaunchedEffect(feedback, zoomPercent) {
        feedback.onScaleChanged(zoomPercent, latestTimeout.value)
    }
    // Display a newly observed percent on the very first recomposition, even before the
    // coroutine starts. Only the deferred dismissal requires the effect.
    val zoomVisible = feedback.shouldDisplay(zoomPercent)
    Column(modifier.widthIn(max = 300.dp).testTag("reader_focus_header"),
        horizontalAlignment = androidx.compose.ui.AbsoluteAlignment.Right,
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(shape = RoundedCornerShape(ScholarRadius.pill), color = readerSurface,
            border = studioHairlineBorder(.75f), shadowElevation = 3.dp) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    val total = totalPages.coerceAtLeast(1)
                    if (onBack != null) IconButton(onClick = onBack,
                        modifier = Modifier.size(42.dp).testTag("workspace_back_button")) {
                        Icon(ReaderIcons.ArrowLeft,
                            if (isAr) "العودة إلى المكتبة" else com.example.core.uiLabel("Back to library"),
                            modifier = Modifier.size(20.dp).rotate(if (isAr) 180f else 0f))
                    }
                    val nameModifier = Modifier.weight(1f, fill = false)
                        .then(if (onOpenFiles != null) Modifier.clickable(onClick = onOpenFiles) else Modifier)
                        .padding(horizontal = 6.dp, vertical = 10.dp)
                    Text(documentTitle, nameModifier.testTag("reader_focus_document_name"),
                        style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Box(Modifier.clip(RoundedCornerShape(ScholarRadius.pill))
                        .clickable(onClick = onOpenPageNavigator)
                        .testTag("reader_focus_pages")
                        .minimumInteractiveComponentSize()
                        .padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                        Text("${currentPageNumber.coerceIn(1, total)} / $total",
                            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        if (zoomVisible) {
            Surface(shape = RoundedCornerShape(ScholarRadius.pill), color = readerSurface,
                border = studioHairlineBorder(.75f), shadowElevation = 2.dp,
                modifier = Modifier.testTag("reader_focus_zoom")) {
                Text("$zoomPercent%", Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
