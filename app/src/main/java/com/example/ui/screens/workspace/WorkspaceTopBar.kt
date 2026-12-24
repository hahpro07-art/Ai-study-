package com.example.ui.screens.workspace

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.data.local.PdfFileEntity
import com.example.ui.components.CreationPlusDropdownMenu
import com.example.ui.components.WorkspaceSplitDisplayMode
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors

/**
 * Compact single-row header used ONLY on compact screens inside the Tutor / Exams / Knowledge tabs
 * (since PdfViewerTopBar owns navigation when the Document tab is active, and wide layouts merge
 * controls directly into the document and AI pane headers).
 */
@Composable
fun WorkspacePhoneAssistantHeader(
    subjectTitle: String,
    selectedPdf: PdfFileEntity?,
    pdfFiles: List<PdfFileEntity>,
    language: AppLanguage,
    keepScreenOn: Boolean,
    onBack: () -> Unit,
    onToggleFilesDrawer: () -> Unit,
    onCreateQuickNote: () -> Unit,
    onOpenWhiteboardCreator: () -> Unit,
    onOpenNotebookCreator: () -> Unit,
    onImportImages: () -> Unit,
    onImportPdfOnly: () -> Unit,
    onImportOfficeOrEpub: () -> Unit,
    isExportingAnnotatedPdf: Boolean = false,
    onExportAnnotatedPdf: (() -> Unit)? = null,
    onToggleKeepScreenOn: () -> Unit,
    onOpenBatchedExam: (() -> Unit)? = null
) {
    val isAr = language == AppLanguage.AR
    var showCreateMenu by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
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

            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(ScholarRadius.xs))
                    .clickable(onClick = onToggleFilesDrawer)
                    .padding(horizontal = 4.dp, vertical = 4.dp)
                    .testTag("workspace_document_switcher_button"),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = subjectTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val subtitle = remember(selectedPdf?.id, selectedPdf?.displayName, selectedPdf?.pageCount, pdfFiles.size, isAr) {
                        when {
                            selectedPdf == null -> if (isAr) "اختر أو أضف ملفاً" else "Open or import a file"
                            else -> {
                                val pages = selectedPdf.pageCount.coerceAtLeast(1)
                                val pageSuffix = if (isAr) "$pages ص" else "$pages p"
                                if (pdfFiles.size > 1) {
                                    val idx = (pdfFiles.indexOfFirst { it.id == selectedPdf.id }.takeIf { it >= 0 } ?: 0) + 1
                                    "${selectedPdf.displayName} · $pageSuffix ($idx/${pdfFiles.size})"
                                } else {
                                    "${selectedPdf.displayName} · $pageSuffix"
                                }
                            }
                        }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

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
                    onCreateQuickNote = onCreateQuickNote,
                    onCreateWhiteboard = onOpenWhiteboardCreator,
                    onCreateNotebook = onOpenNotebookCreator,
                    onCreateFolder = null,
                    onImportImages = onImportImages,
                    onImportPdf = onImportPdfOnly,
                    onImportOfficeOrEpub = onImportOfficeOrEpub
                )
            }

            Box {
                IconButton(
                    onClick = { showOverflowMenu = true },
                    modifier = Modifier.testTag("workspace_tools_menu_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = if (isAr) "خيارات مساحة المادة" else "Workspace options",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                WorkspaceActionMenu(
                    expanded = showOverflowMenu,
                    isArabic = isAr,
                    isWideWorkspace = false,
                    keepScreenOn = keepScreenOn,
                    splitDisplayMode = WorkspaceSplitDisplayMode.SPLIT,
                    splitRatio = 0.56f,
                    isExportingAnnotatedPdf = isExportingAnnotatedPdf,
                    showFilesActionInMenu = false,
                    onDismiss = { showOverflowMenu = false },
                    onToggleFilesDrawer = onToggleFilesDrawer,
                    onToggleKeepScreenOn = onToggleKeepScreenOn,
                    onSelectSplitMode = { _, _ -> },
                    onExportAnnotatedPdf = onExportAnnotatedPdf
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.scholarColors.hairlineBorder.copy(alpha = 0.55f))
    }
}

@Composable
fun WorkspaceActionMenu(
    expanded: Boolean,
    isArabic: Boolean,
    isWideWorkspace: Boolean,
    keepScreenOn: Boolean,
    splitDisplayMode: WorkspaceSplitDisplayMode,
    splitRatio: Float,
    isExportingAnnotatedPdf: Boolean = false,
    showFilesActionInMenu: Boolean = true,
    onDismiss: () -> Unit,
    onToggleFilesDrawer: (() -> Unit)? = null,
    onToggleKeepScreenOn: () -> Unit,
    onSelectSplitMode: (WorkspaceSplitDisplayMode, Float?) -> Unit,
    onOpenBatchedExam: (() -> Unit)? = null,
    onExportAnnotatedPdf: (() -> Unit)? = null
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        if (isWideWorkspace) {
            val pdfPct = (splitRatio.coerceIn(0.25f, 0.75f) * 100).toInt()
            DropdownMenuItem(
                text = {
                    Text(
                        if (splitDisplayMode == WorkspaceSplitDisplayMode.SPLIT) {
                            if (isArabic) "✓ عرض مقسّم ($pdfPct% / ${100 - pdfPct}%)" else "✓ Split View ($pdfPct% / ${100 - pdfPct}%)"
                        } else {
                            if (isArabic) "عرض مقسّم (مستند + مساعد)" else "Split View (Doc + Assistant)"
                        }
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.VerticalSplit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = {
                    onDismiss()
                    onSelectSplitMode(WorkspaceSplitDisplayMode.SPLIT, 0.56f)
                },
                modifier = Modifier.testTag("split_mode_restore_button")
            )
            DropdownMenuItem(
                text = {
                    Text(
                        if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF) {
                            if (isArabic) "✓ تركيز على المستند" else "✓ Focus on Document"
                        } else {
                            if (isArabic) "تركيز على المستند" else "Focus on Document"
                        }
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = {
                    onDismiss()
                    onSelectSplitMode(WorkspaceSplitDisplayMode.MAXIMIZE_PDF, null)
                },
                modifier = Modifier.testTag("split_mode_maximize_pdf_button")
            )
            DropdownMenuItem(
                text = {
                    Text(
                        if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_AI) {
                            if (isArabic) "✓ تركيز على المساعد" else "✓ Focus on Assistant"
                        } else {
                            if (isArabic) "تركيز على المساعد" else "Focus on Assistant"
                        }
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = {
                    onDismiss()
                    onSelectSplitMode(WorkspaceSplitDisplayMode.MAXIMIZE_AI, null)
                },
                modifier = Modifier.testTag("split_mode_maximize_ai_button")
            )
            HorizontalDivider()
        }

        if (showFilesActionInMenu && onToggleFilesDrawer != null) {
            DropdownMenuItem(
                text = {
                    Text(if (isArabic) "الملفات والفصول" else "Files & Chapters")
                },
                leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp)) },
                onClick = {
                    onDismiss()
                    onToggleFilesDrawer()
                }
            )
        }

        if (onExportAnnotatedPdf != null) {
            DropdownMenuItem(
                text = {
                    Text(
                        if (isExportingAnnotatedPdf) {
                            if (isArabic) "جارٍ تصدير المستند..." else "Exporting PDF..."
                        } else {
                            if (isArabic) "تصدير PDF مع الشروح" else "Export Annotated PDF"
                        }
                    )
                },
                enabled = !isExportingAnnotatedPdf,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.IosShare,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    onDismiss()
                    onExportAnnotatedPdf()
                },
                modifier = Modifier.testTag("pdf_export_annotated_button")
            )
        }

        HorizontalDivider()

        DropdownMenuItem(
            text = {
                Text(
                    if (keepScreenOn) {
                        if (isArabic) "✓ إبقاء الشاشة مضاءة" else "✓ Keep Screen On"
                    } else {
                        if (isArabic) "إبقاء الشاشة مضاءة" else "Keep Screen On"
                    }
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.WbSunny,
                    contentDescription = null,
                    tint = if (keepScreenOn) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            },
            onClick = {
                onDismiss()
                onToggleKeepScreenOn()
            },
            modifier = Modifier.testTag("workspace_menu_keep_screen_on_button")
        )
    }
}
