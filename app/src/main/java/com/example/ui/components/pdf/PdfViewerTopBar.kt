package com.example.ui.components.pdf

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.LocationSearching
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import com.example.core.AppLanguage
import com.example.data.local.PdfFileEntity
import com.example.domain.pdf.ActiveSourceHighlight
import com.example.domain.pdf.HandwritingToolSettings
import com.example.domain.pdf.PdfInteractionMode
import com.example.domain.pdf.PdfNavigationUndoEntry
import com.example.ui.components.CreationPlusDropdownMenu
import com.example.ui.components.WorkspaceSplitDisplayMode
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder

/**
 * Clean, integrated Academic PDF Header uniting document reading controls with
 * Back navigation, Subject/File switcher dropdown, and Create/Import (+).
 */
@Composable
fun PdfViewerTopBar(
    documentTitle: String?,
    hasDocument: Boolean,
    currentPageNumber: Int,
    totalPages: Int,
    isAr: Boolean,
    interactionMode: PdfInteractionMode,
    showTextOverlay: Boolean,
    isFullscreen: Boolean,
    isOcrRunning: Boolean,
    isExportingAnnotatedPdf: Boolean,
    isAddingPagesToKnowledgeBase: Boolean,
    missingKnowledgeBasePagesCount: Int,
    canAddPagesToKnowledgeBase: Boolean,
    handwritingSettings: HandwritingToolSettings,
    showToolsMenu: Boolean,
    onSetShowToolsMenu: (Boolean) -> Unit,
    onOpenPageNavigator: () -> Unit,
    onTogglePenMode: () -> Unit,
    onToggleMarkupMode: () -> Unit,
    onOpenSearch: () -> Unit,
    onExplainCurrentPage: () -> Unit,
    onOpenAddToKnowledgeBase: () -> Unit,
    onOpenStylusSettings: () -> Unit,
    onPinStickyNote: () -> Unit,
    onToggleTextOverlay: () -> Unit,
    onRunPageOcr: () -> Unit,
    onToggleFullscreen: (() -> Unit)?,
    onExportAnnotatedPdf: () -> Unit,
    onRequestClearPageAnnotations: () -> Unit,
    subjectTitle: String? = null,
    workspaceFiles: List<PdfFileEntity> = emptyList(),
    selectedFileId: String? = null,
    onBack: (() -> Unit)? = null,
    onSelectWorkspaceFile: ((String) -> Unit)? = null,
    onToggleFilesDrawer: (() -> Unit)? = null,
    onCreateQuickNote: (() -> Unit)? = null,
    onOpenWhiteboardCreator: (() -> Unit)? = null,
    onOpenNotebookCreator: (() -> Unit)? = null,
    onImportImages: (() -> Unit)? = null,
    onImportPdfOnly: (() -> Unit)? = null,
    onImportOfficeOrEpub: (() -> Unit)? = null,
    showWorkspaceSplitControls: Boolean = false,
    splitDisplayMode: WorkspaceSplitDisplayMode = WorkspaceSplitDisplayMode.SPLIT,
    splitRatio: Float = 0.56f,
    onSelectSplitMode: ((WorkspaceSplitDisplayMode, Float?) -> Unit)? = null
) {
    val safeTotal = totalPages.coerceAtLeast(1)
    val safePage = currentPageNumber.coerceIn(1, safeTotal)
    val progress = (safePage.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
    val isPenActive = interactionMode != PdfInteractionMode.READ
    val language = if (isAr) AppLanguage.AR else AppLanguage.EN

    var showFileSwitcherMenu by remember { mutableStateOf(false) }
    var showCreateMenu by remember { mutableStateOf(false) }
    val hasCreateOrImportActions = onCreateQuickNote != null || onImportPdfOnly != null || onImportImages != null
    val hasFileSwitcher = workspaceFiles.isNotEmpty() || onToggleFilesDrawer != null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .testTag("pdf_main_header_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (onBack != null) 2.dp else 12.dp,
                    end = 2.dp,
                    top = 2.dp,
                    bottom = 2.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (onBack != null) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("workspace_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = if (isAr) "رجوع" else "Back",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Integrated Subject + Document Switcher + Progress badge
            Box(modifier = Modifier.weight(1f)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(ScholarRadius.xs))
                        .clickable(enabled = hasDocument || hasFileSwitcher) {
                            if (hasFileSwitcher) {
                                showFileSwitcherMenu = true
                            } else if (hasDocument) {
                                onOpenPageNavigator()
                            }
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag(if (hasFileSwitcher) "workspace_document_switcher_button" else "pdf_header_title_block"),
                    verticalArrangement = Arrangement.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val fileCountSuffix = if (workspaceFiles.size > 1) {
                            val activeIdx = workspaceFiles.indexOfFirst { it.id == selectedFileId }
                                .takeIf { it >= 0 } ?: 0
                            " (${activeIdx + 1}/${workspaceFiles.size})"
                        } else ""
                        val primaryHeading = when {
                            !documentTitle.isNullOrBlank() -> "$documentTitle$fileCountSuffix"
                            !subjectTitle.isNullOrBlank() -> subjectTitle
                            else -> if (isAr) "اختر مستنداً للقراءة" else "Select a document"
                        }
                        Text(
                            text = primaryHeading,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (hasFileSwitcher) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = if (isAr) "تبديل الملف" else "Switch file",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }

                    val percent = (progress * 100).toInt()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (!subjectTitle.isNullOrBlank() && !documentTitle.isNullOrBlank()) {
                            Text(
                                text = subjectTitle,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                        if (hasDocument) {
                            if (!subjectTitle.isNullOrBlank()) {
                                Text(
                                    text = "•",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = "$safePage / $safeTotal",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            Text(
                                text = "• $percent%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        } else if (hasFileSwitcher) {
                            Text(
                                text = if (isAr) "اضغط لإضافة أو اختيار ملف" else "Tap to pick or import a file",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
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
                                    else "Browse Pages Grid ($safePage/$safeTotal)",
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.GridView,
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
                            } else if (isAr) "ملفات المادة" else "Subject Files"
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

                    if (onToggleFilesDrawer != null) {
                        if (workspaceFiles.isNotEmpty()) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (isAr) "إدارة الملفات والفصول..." else "Manage Files & Chapters...",
                                    fontWeight = FontWeight.Medium
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.FolderOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                showFileSwitcherMenu = false
                                onToggleFilesDrawer()
                            }
                        )
                    }
                }
            }

            if (hasCreateOrImportActions) {
                Box {
                    IconButton(
                        onClick = { showCreateMenu = true },
                        modifier = Modifier.testTag("workspace_plus_create_button")
                    ) {
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.sm),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = if (isAr) "إنشاء أو استيراد" else "Create or import",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    CreationPlusDropdownMenu(
                        expanded = showCreateMenu,
                        language = language,
                        onDismiss = { showCreateMenu = false },
                        onCreateQuickNote = onCreateQuickNote ?: {},
                        onCreateWhiteboard = onOpenWhiteboardCreator ?: {},
                        onCreateNotebook = onOpenNotebookCreator ?: {},
                        onCreateFolder = null,
                        onImportImages = onImportImages ?: {},
                        onImportPdf = onImportPdfOnly ?: {},
                        onImportOfficeOrEpub = onImportOfficeOrEpub ?: {}
                    )
                }
            }

            if (hasDocument) {
                // Single canonical Pen / Annotate toggle (48dp touch target)
                IconButton(
                    onClick = onTogglePenMode,
                    modifier = Modifier.testTag(if (isPenActive) "pdf_mode_read" else "pdf_mode_pen")
                ) {
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.sm),
                        color = if (isPenActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Draw,
                                contentDescription = if (isPenActive) {
                                    if (isAr) "إنهاء وضع الكتابة" else "Exit pen mode"
                                } else {
                                    if (isAr) "وضع الكتابة والتظليل" else "Pen & annotations"
                                },
                                tint = if (isPenActive) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }

                // In-document search (48dp touch target)
                IconButton(
                    onClick = onOpenSearch,
                    modifier = Modifier.testTag("pdf_in_doc_search_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = if (isAr) "بحث داخل المستند" else "Search document",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Single grouped Document Actions Menu (48dp touch target)
                Box {
                    IconButton(
                        onClick = { onSetShowToolsMenu(true) },
                        modifier = Modifier.testTag("pdf_tools_overflow_button")
                    ) {
                        if (isOcrRunning || isExportingAnnotatedPdf) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = if (isAr) "خيارات وأدوات المستند" else "Document actions & tools",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                                if (showTextOverlay || interactionMode == PdfInteractionMode.MARKUP) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.secondary)
                                    )
                                }
                            }
                        }
                    }

                    PdfDocumentActionsMenu(
                        expanded = showToolsMenu,
                        isAr = isAr,
                        currentPageNumber = safePage,
                        interactionMode = interactionMode,
                        showTextOverlay = showTextOverlay,
                        isFullscreen = isFullscreen,
                        isOcrRunning = isOcrRunning,
                        isExportingAnnotatedPdf = isExportingAnnotatedPdf,
                        isAddingPagesToKnowledgeBase = isAddingPagesToKnowledgeBase,
                        missingKnowledgeBasePagesCount = missingKnowledgeBasePagesCount,
                        canAddPagesToKnowledgeBase = canAddPagesToKnowledgeBase,
                        handwritingSettings = handwritingSettings,
                        showWorkspaceSplitControls = showWorkspaceSplitControls,
                        splitDisplayMode = splitDisplayMode,
                        splitRatio = splitRatio,
                        onSelectSplitMode = onSelectSplitMode,
                        onDismiss = { onSetShowToolsMenu(false) },
                        onExplainCurrentPage = onExplainCurrentPage,
                        onOpenAddToKnowledgeBase = onOpenAddToKnowledgeBase,
                        onToggleMarkupMode = onToggleMarkupMode,
                        onOpenStylusSettings = onOpenStylusSettings,
                        onPinStickyNote = onPinStickyNote,
                        onToggleTextOverlay = onToggleTextOverlay,
                        onRunPageOcr = onRunPageOcr,
                        onToggleFullscreen = onToggleFullscreen,
                        onExportAnnotatedPdf = onExportAnnotatedPdf,
                        onRequestClearPageAnnotations = onRequestClearPageAnnotations
                    )
                }
            }
        }

        // Hairline reading progress bar along bottom of top header
        if (hasDocument) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = MaterialTheme.colorScheme.secondary,
                trackColor = MaterialTheme.scholarColors.hairlineBorder.copy(alpha = 0.45f)
            )
        } else {
            HorizontalDivider(
                thickness = 0.75.dp,
                color = MaterialTheme.scholarColors.hairlineBorder
            )
        }
    }
}

@Composable
private fun PdfDocumentActionsMenu(
    expanded: Boolean,
    isAr: Boolean,
    currentPageNumber: Int,
    interactionMode: PdfInteractionMode,
    showTextOverlay: Boolean,
    isFullscreen: Boolean,
    isOcrRunning: Boolean,
    isExportingAnnotatedPdf: Boolean,
    isAddingPagesToKnowledgeBase: Boolean,
    missingKnowledgeBasePagesCount: Int,
    canAddPagesToKnowledgeBase: Boolean,
    handwritingSettings: HandwritingToolSettings,
    showWorkspaceSplitControls: Boolean,
    splitDisplayMode: WorkspaceSplitDisplayMode,
    splitRatio: Float,
    onSelectSplitMode: ((WorkspaceSplitDisplayMode, Float?) -> Unit)?,
    onDismiss: () -> Unit,
    onExplainCurrentPage: () -> Unit,
    onOpenAddToKnowledgeBase: () -> Unit,
    onToggleMarkupMode: () -> Unit,
    onOpenStylusSettings: () -> Unit,
    onPinStickyNote: () -> Unit,
    onToggleTextOverlay: () -> Unit,
    onRunPageOcr: () -> Unit,
    onToggleFullscreen: (() -> Unit)?,
    onExportAnnotatedPdf: () -> Unit,
    onRequestClearPageAnnotations: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        // Section 1: AI & Study
        MenuSectionLabel(text = if (isAr) "الذكاء الاصطناعي والدراسة" else "AI & Study")
        DropdownMenuItem(
            text = {
                Text(
                    text = if (isAr) "اشرح الصفحة $currentPageNumber" else "Explain Page $currentPageNumber",
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            },
            leadingIcon = {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            },
            onClick = {
                onDismiss()
                onExplainCurrentPage()
            },
            modifier = Modifier.testTag("explain_current_pdf_page_button")
        )
        if (canAddPagesToKnowledgeBase) {
            DropdownMenuItem(
                text = {
                    Column {
                        Text(
                            text = if (isAr) {
                                if (isAddingPagesToKnowledgeBase) "جارٍ الإضافة لقاعدة المعرفة..."
                                else "إضافة لقاعدة المعرفة"
                            } else {
                                if (isAddingPagesToKnowledgeBase) "Adding to Knowledge Base..."
                                else "Add to Knowledge Base"
                            },
                            fontWeight = FontWeight.Medium
                        )
                        if (missingKnowledgeBasePagesCount > 0) {
                            Text(
                                text = if (isAr) "$missingKnowledgeBasePagesCount صفحة ناقصة" else "$missingKnowledgeBasePagesCount missing pages",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                enabled = !isAddingPagesToKnowledgeBase,
                leadingIcon = {
                    Icon(
                        Icons.Rounded.LibraryAdd,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    onDismiss()
                    onOpenAddToKnowledgeBase()
                },
                modifier = Modifier.testTag("pdf_add_to_knowledge_base_menu_item")
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        // Section 2: Reading & View
        MenuSectionLabel(text = if (isAr) "القراءة والعرض" else "Reading & View")
        if (showWorkspaceSplitControls && onSelectSplitMode != null) {
            val pdfPct = (splitRatio.coerceIn(0.25f, 0.75f) * 100).toInt()
            DropdownMenuItem(
                text = {
                    Text(
                        if (splitDisplayMode == WorkspaceSplitDisplayMode.SPLIT) {
                            if (isAr) "✓ عرض مقسّم ($pdfPct% / ${100 - pdfPct}%)" else "✓ Split View ($pdfPct% / ${100 - pdfPct}%)"
                        } else {
                            if (isAr) "عرض مقسّم (مستند + مساعد)" else "Split View (Doc + AI)"
                        }
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.VerticalSplit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = {
                    onDismiss()
                    onSelectSplitMode(WorkspaceSplitDisplayMode.SPLIT, 0.56f)
                }
            )
            DropdownMenuItem(
                text = {
                    Text(
                        if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF) {
                            if (isAr) "✓ تركيز على المستند" else "✓ Focus on Document"
                        } else {
                            if (isAr) "تركيز على المستند" else "Focus on Document"
                        }
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = {
                    onDismiss()
                    onSelectSplitMode(WorkspaceSplitDisplayMode.MAXIMIZE_PDF, null)
                }
            )
            DropdownMenuItem(
                text = {
                    Text(
                        if (isAr) "تركيز على المساعد" else "Focus on Assistant"
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = {
                    onDismiss()
                    onSelectSplitMode(WorkspaceSplitDisplayMode.MAXIMIZE_AI, null)
                }
            )
        }
        DropdownMenuItem(
            text = {
                Text(
                    if (showTextOverlay) {
                        if (isAr) "عرض صفحات المستند" else "Show PDF Pages"
                    } else {
                        if (isAr) "عرض النص المستخرج" else "Extracted Text View"
                    }
                )
            },
            leadingIcon = {
                Icon(Icons.Rounded.TextFields, contentDescription = null, modifier = Modifier.size(18.dp))
            },
            onClick = {
                onDismiss()
                onToggleTextOverlay()
            },
            modifier = Modifier.testTag("toggle_pdf_text_overlay_button")
        )
        DropdownMenuItem(
            text = {
                Text(
                    if (isOcrRunning) {
                        if (isAr) "جارٍ فحص OCR..." else "Running OCR..."
                    } else {
                        if (isAr) "تحليل بصري OCR للصفحة" else "Run OCR on Page"
                    }
                )
            },
            enabled = !isOcrRunning,
            leadingIcon = {
                Icon(Icons.Rounded.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
            },
            onClick = {
                onDismiss()
                onRunPageOcr()
            },
            modifier = Modifier.testTag("analyze_page_ocr_button")
        )
        if (onToggleFullscreen != null) {
            DropdownMenuItem(
                text = {
                    Text(
                        if (isFullscreen) {
                            if (isAr) "إنهاء ملء الشاشة" else "Exit Fullscreen"
                        } else {
                            if (isAr) "قراءة بملء الشاشة" else "Fullscreen Reading"
                        }
                    )
                },
                leadingIcon = {
                    Icon(
                        if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    onDismiss()
                    onToggleFullscreen()
                },
                modifier = Modifier.testTag("pdf_fullscreen_menu_item")
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        // Section 3: Annotate & Export
        MenuSectionLabel(text = if (isAr) "الشروح والتصدير" else "Annotate & Export")
        DropdownMenuItem(
            text = {
                Text(
                    if (interactionMode == PdfInteractionMode.MARKUP) {
                        if (isAr) "✓ وضع التظليل والتحديد" else "✓ Markup Mode"
                    } else {
                        if (isAr) "وضع التظليل والتحديد" else "Markup Mode"
                    }
                )
            },
            leadingIcon = {
                Icon(Icons.Rounded.BorderColor, contentDescription = null, modifier = Modifier.size(18.dp))
            },
            onClick = {
                onDismiss()
                onToggleMarkupMode()
            },
            modifier = Modifier.testTag("pdf_mode_markup")
        )
        DropdownMenuItem(
            text = {
                Text(
                    if (isAr) "إضافة ملاحظة لاصقة (ص $currentPageNumber)"
                    else "Pin Sticky Note (p.$currentPageNumber)"
                )
            },
            leadingIcon = {
                Icon(
                    Icons.Rounded.StickyNote2,
                    contentDescription = null,
                    tint = MaterialTheme.scholarColors.warning,
                    modifier = Modifier.size(18.dp)
                )
            },
            onClick = {
                onDismiss()
                onPinStickyNote()
            },
            modifier = Modifier.testTag("pdf_menu_sticky_note")
        )
        DropdownMenuItem(
            text = {
                Column {
                    Text(if (isAr) "إعدادات القلم والستيلس" else "Stylus & Pen Settings")
                    Text(
                        text = if (isAr) {
                            "النقر المزدوج: ${handwritingSettings.stylusDoubleTapAction.shortBadgeAr}"
                        } else {
                            "Double Tap: ${handwritingSettings.stylusDoubleTapAction.shortBadgeEn}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            },
            leadingIcon = {
                Icon(Icons.Rounded.Gesture, contentDescription = null, modifier = Modifier.size(18.dp))
            },
            onClick = {
                onDismiss()
                onOpenStylusSettings()
            },
            modifier = Modifier.testTag("pdf_menu_stylus_settings_item")
        )
        DropdownMenuItem(
            text = {
                Text(
                    if (isExportingAnnotatedPdf) {
                        if (isAr) "جارٍ تصدير المستند..." else "Exporting PDF..."
                    } else {
                        if (isAr) "تصدير PDF مع الشروح" else "Export Annotated PDF"
                    }
                )
            },
            enabled = !isExportingAnnotatedPdf,
            leadingIcon = {
                Icon(Icons.Rounded.IosShare, contentDescription = null, modifier = Modifier.size(18.dp))
            },
            onClick = {
                onDismiss()
                onExportAnnotatedPdf()
            },
            modifier = Modifier.testTag("pdf_export_annotated_button")
        )
        DropdownMenuItem(
            text = {
                Text(
                    text = if (isAr) "مسح شروح الصفحة $currentPageNumber" else "Clear Page $currentPageNumber Annotations",
                    color = MaterialTheme.colorScheme.error
                )
            },
            leadingIcon = {
                Icon(
                    Icons.Rounded.DeleteSweep,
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
                            else "Page ${activeSourceHighlight.anchor.pageNumber} (approx.)"
                        activeSourceHighlight != null ->
                            if (isAr) "الموضع المرجعي: ص ${activeSourceHighlight.anchor.pageNumber}"
                            else "Reference: p.${activeSourceHighlight.anchor.pageNumber}"
                        else ->
                            if (isAr) "تم الانتقال إلى المرجع" else "Jumped to reference"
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
                                text = if (isAr) "ص ${previousReadingPosition.pageNumber}" else "p.${previousReadingPosition.pageNumber}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    if (activeSourceHighlight != null) {
                        IconButton(onClick = onDismissSourceHighlight) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = if (isAr) "إغلاق التنبيه المرجعي" else "Dismiss reference",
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
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(ScholarRadius.pill),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
        border = studioHairlineBorder(0.75f),
        shadowElevation = 3.dp,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 10.dp, end = 2.dp)
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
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
                    imageVector = Icons.Rounded.FullscreenExit,
                    contentDescription = if (isAr) "إنهاء ملء الشاشة" else "Exit fullscreen",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
