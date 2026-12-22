package com.example.ui.screens.workspace

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.KnowledgeBaseData
import com.example.data.local.PdfFileEntity
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder

/**
 * Side panel Files & Chapters drawer for tablets and landscape split layouts.
 */
@Composable
fun WorkspaceFilesSidebar(
    strings: StudyStrings,
    language: AppLanguage,
    pdfFiles: List<PdfFileEntity>,
    selectedFileId: String?,
    knowledgeBase: KnowledgeBaseData?,
    onSelectPdf: (PdfFileEntity) -> Unit,
    onImportClick: () -> Unit,
    onRenamePdf: (PdfFileEntity) -> Unit,
    onReplacePdf: (PdfFileEntity) -> Unit,
    onReorderPdf: (String, Boolean) -> Unit,
    onDeletePdf: (PdfFileEntity) -> Unit,
    onJumpToUnit: (String, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(ScholarRadius.md),
        border = studioHairlineBorder(0.72f),
        modifier = modifier
    ) {
        WorkspaceFilesListContent(
            strings = strings,
            language = language,
            pdfFiles = pdfFiles,
            selectedFileId = selectedFileId,
            knowledgeBase = knowledgeBase,
            onSelectPdf = onSelectPdf,
            onImportClick = onImportClick,
            onRenamePdf = onRenamePdf,
            onReplacePdf = onReplacePdf,
            onReorderPdf = onReorderPdf,
            onDeletePdf = onDeletePdf,
            onJumpToUnit = onJumpToUnit
        )
    }
}

/**
 * Modal bottom sheet Files & Chapters switcher for phones so switching documents never
 * squeezes or obscures the PDF viewport.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceFilesBottomSheet(
    strings: StudyStrings,
    language: AppLanguage,
    pdfFiles: List<PdfFileEntity>,
    selectedFileId: String?,
    knowledgeBase: KnowledgeBaseData?,
    onDismiss: () -> Unit,
    onSelectPdf: (PdfFileEntity) -> Unit,
    onImportClick: () -> Unit,
    onRenamePdf: (PdfFileEntity) -> Unit,
    onReplacePdf: (PdfFileEntity) -> Unit,
    onReorderPdf: (String, Boolean) -> Unit,
    onDeletePdf: (PdfFileEntity) -> Unit,
    onJumpToUnit: (String, Int) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        WorkspaceFilesListContent(
            strings = strings,
            language = language,
            pdfFiles = pdfFiles,
            selectedFileId = selectedFileId,
            knowledgeBase = knowledgeBase,
            onSelectPdf = {
                onSelectPdf(it)
                onDismiss()
            },
            onImportClick = {
                onDismiss()
                onImportClick()
            },
            onRenamePdf = onRenamePdf,
            onReplacePdf = onReplacePdf,
            onReorderPdf = onReorderPdf,
            onDeletePdf = onDeletePdf,
            onJumpToUnit = { file, page ->
                onJumpToUnit(file, page)
                onDismiss()
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .padding(bottom = 16.dp)
        )
    }
}

@Composable
private fun WorkspaceFilesListContent(
    strings: StudyStrings,
    language: AppLanguage,
    pdfFiles: List<PdfFileEntity>,
    selectedFileId: String?,
    knowledgeBase: KnowledgeBaseData?,
    onSelectPdf: (PdfFileEntity) -> Unit,
    onImportClick: () -> Unit,
    onRenamePdf: (PdfFileEntity) -> Unit,
    onReplacePdf: (PdfFileEntity) -> Unit,
    onReorderPdf: (String, Boolean) -> Unit,
    onDeletePdf: (PdfFileEntity) -> Unit,
    onJumpToUnit: (String, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${strings.filesAndChapters} (${pdfFiles.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                FilledTonalButton(
                    onClick = onImportClick,
                    shape = RoundedCornerShape(ScholarRadius.sm),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("files_drawer_import_button")
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(if (isAr) "إضافة" else "Add", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        if (pdfFiles.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.md),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isAr) "لا توجد ملفات بعد. اضغط إضافة لاستيراد PDF أو مستند." else "No files yet. Tap Add to import a PDF or document.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            itemsIndexed(pdfFiles, key = { _, f -> f.id }) { idx, file ->
                WorkspaceFileRowItem(
                    file = file,
                    isSelected = file.id == selectedFileId,
                    canMoveUp = idx > 0,
                    canMoveDown = idx < pdfFiles.lastIndex,
                    strings = strings,
                    isArabic = isAr,
                    onClick = { onSelectPdf(file) },
                    onRename = { onRenamePdf(file) },
                    onReplace = { onReplacePdf(file) },
                    onMoveUp = { onReorderPdf(file.id, true) },
                    onMoveDown = { onReorderPdf(file.id, false) },
                    onDelete = { onDeletePdf(file) }
                )
            }
        }

        if (knowledgeBase != null && knowledgeBase.units.isNotEmpty()) {
            item {
                HorizontalDivider(
                    color = MaterialTheme.scholarColors.hairlineBorder,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
                Text(
                    text = strings.unitsAndChapters,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold
                )
            }
            itemsIndexed(
                items = knowledgeBase.units,
                key = { idx, unit -> "${unit.fileName}:${unit.pageNumber}:${unit.unitTitle}:$idx" }
            ) { idx, unit ->
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.sm),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable {
                            if (unit.fileName.isNotBlank()) {
                                onJumpToUnit(unit.fileName, unit.pageNumber)
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Bookmark,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${idx + 1}. ${unit.unitTitle}",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (unit.fileName.isNotBlank()) {
                                Text(
                                    text = if (isAr) "ص ${unit.pageNumber}" else "p.${unit.pageNumber}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceFileRowItem(
    file: PdfFileEntity,
    isSelected: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    strings: StudyStrings,
    isArabic: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onReplace: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(ScholarRadius.md),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.PictureAsPdf,
                contentDescription = null,
                tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.displayName,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = strings.pagesCount(file.pageCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = if (isArabic) "خيارات الملف" else "File options",
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(strings.rename) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = { menuOpen = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text(strings.replaceFile) },
                        leadingIcon = { Icon(Icons.Rounded.FindReplace, contentDescription = null) },
                        onClick = { menuOpen = false; onReplace() }
                    )
                    if (canMoveUp) {
                        DropdownMenuItem(
                            text = { Text(strings.moveUp) },
                            leadingIcon = { Icon(Icons.Rounded.ArrowUpward, contentDescription = null) },
                            onClick = { menuOpen = false; onMoveUp() }
                        )
                    }
                    if (canMoveDown) {
                        DropdownMenuItem(
                            text = { Text(strings.moveDown) },
                            leadingIcon = { Icon(Icons.Rounded.ArrowDownward, contentDescription = null) },
                            onClick = { menuOpen = false; onMoveDown() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(strings.delete, color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        }
    }
}
