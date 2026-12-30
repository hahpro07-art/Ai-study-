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
import com.example.ui.components.KnowraMenu as DropdownMenu
import com.example.ui.components.KnowraMenuItem as DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.example.ui.components.ReaderSection
import com.example.ui.components.ReaderSections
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
    onBack: () -> Unit,
    onToggleFilesDrawer: () -> Unit,
    onCreateQuickNote: () -> Unit,
    onOpenWhiteboardCreator: () -> Unit,
    onOpenNotebookCreator: () -> Unit,
    onImportImages: () -> Unit,
    onImportPdfOnly: () -> Unit,
    onImportOfficeOrEpub: () -> Unit,
    onOpenBatchedExam: (() -> Unit)? = null
) {
    val isAr = language == AppLanguage.AR
    var showCreateMenu by remember { mutableStateOf(false) }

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
                    contentDescription = if (isAr) "رجوع" else com.example.core.uiLabel("Back"),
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
                            selectedPdf == null -> if (isAr) "اختر أو أضف ملفاً" else com.example.core.uiLabel("Open or import a file")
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
                                contentDescription = if (isAr) "إنشاء أو استيراد" else com.example.core.uiLabel("Create or import"),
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

        }
        HorizontalDivider(color = MaterialTheme.scholarColors.hairlineBorder.copy(alpha = 0.55f))
    }
}

@Composable
fun WorkspaceActionMenu(
    expanded: Boolean,
    isArabic: Boolean,
    isWideWorkspace: Boolean,
    splitDisplayMode: WorkspaceSplitDisplayMode,
    splitRatio: Float,
    showFilesActionInMenu: Boolean = true,
    onDismiss: () -> Unit,
    onToggleFilesDrawer: (() -> Unit)? = null,
    onSelectSplitMode: (WorkspaceSplitDisplayMode, Float?) -> Unit,
    onOpenBatchedExam: (() -> Unit)? = null,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        val readerItems = com.example.ui.components.LocalReaderMenu.current?.items?.value
        val workspaceActions: @Composable (ReaderSection?) -> Unit = { section ->
            if (isWideWorkspace && (section == null || section == ReaderSection.VIEW)) {
                val pdfPct = (splitRatio.coerceIn(0.25f, 0.75f) * 100).toInt()
                DropdownMenuItem(
                    text = {
                        Text(
                            if (splitDisplayMode == WorkspaceSplitDisplayMode.SPLIT) {
                                if (isArabic) "✓ عرض مقسّم ($pdfPct% / ${100 - pdfPct}%)" else "✓ ${com.example.core.uiLabel("Split View")} ($pdfPct% / ${100 - pdfPct}%)"
                            } else {
                                if (isArabic) "عرض مقسّم (مستند + مساعد)" else "${com.example.core.uiLabel("Split View (Doc + Assistant")})"
                            }
                        )
                    },
                    leadingIcon = { Icon(Icons.Rounded.VerticalSplit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        onDismiss()
                        onSelectSplitMode(WorkspaceSplitDisplayMode.SPLIT, 0.64f)
                    },
                    modifier = Modifier.testTag("split_mode_restore_button")
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF) {
                                if (isArabic) "✓ تركيز على المستند" else "✓ ${com.example.core.uiLabel("Focus on Document")}"
                            } else {
                                if (isArabic) "تركيز على المستند" else com.example.core.uiLabel("Focus on Document")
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
                                if (isArabic) "✓ تركيز على المساعد" else "✓ ${com.example.core.uiLabel("Focus on Assistant")}"
                            } else {
                                if (isArabic) "تركيز على المساعد" else com.example.core.uiLabel("Focus on Assistant")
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

            if ((section == null || section == ReaderSection.FILE) && showFilesActionInMenu && onToggleFilesDrawer != null) {
                DropdownMenuItem(
                    text = {
                        Text(if (isArabic) "ملفات المادة" else com.example.core.uiLabel("Subject files"))
                    },
                    leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        onDismiss()
                        onToggleFilesDrawer()
                    }
                )
            }
        }
        if (readerItems == null) workspaceActions(null)
        else ReaderSections(isArabic) { section ->
            readerItems(onDismiss)
            workspaceActions(section)
        }
    }
}
