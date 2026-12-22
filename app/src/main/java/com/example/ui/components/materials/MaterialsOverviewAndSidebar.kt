package com.example.ui.components.materials

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.local.PdfFileEntity
import com.example.data.remote.StudySubject
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.SubjectAccentColors
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder
import java.util.Locale

data class LibraryStatsSummary(
    val totalActiveCount: Int,
    val folderCount: Int,
    val pdfCount: Int,
    val notesAndBoardsCount: Int,
    val otherCount: Int,
    val totalActiveBytes: Long,
    val trashedCount: Int
)

fun subjectFolderColor(colorIndex: Int): Color =
    SubjectAccentColors[colorIndex.coerceAtLeast(0) % SubjectAccentColors.size]

fun computeLibraryStatsSummary(
    subjects: List<StudySubject>,
    allActivePdfFiles: List<PdfFileEntity>,
    trashedPdfFiles: List<PdfFileEntity>
): LibraryStatsSummary {
    var pdfCount = 0
    var notesAndBoards = 0
    var other = 0
    var totalBytes = 0L
    allActivePdfFiles.forEach { file ->
        totalBytes += file.fileSizeBytes.coerceAtLeast(0L)
        when (file.documentKind.uppercase()) {
            "QUICK_NOTE", "WHITEBOARD", "NOTEBOOK" -> notesAndBoards++
            "IMAGE", "OFFICE", "EPUB" -> other++
            else -> pdfCount++
        }
    }
    return LibraryStatsSummary(
        totalActiveCount = allActivePdfFiles.size,
        folderCount = subjects.size,
        pdfCount = pdfCount,
        notesAndBoardsCount = notesAndBoards,
        otherCount = other,
        totalActiveBytes = totalBytes,
        trashedCount = trashedPdfFiles.size
    )
}

fun formatLibraryStorageBytes(bytes: Long, isArabic: Boolean): String {
    if (bytes <= 0L) return if (isArabic) "0 م.ب" else "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 0.1) {
        String.format(Locale.US, if (isArabic) "%.1f م.ب" else "%.1f MB", mb)
    } else {
        val kb = (bytes / 1024.0).coerceAtLeast(1.0)
        String.format(Locale.US, if (isArabic) "%.0f ك.ب" else "%.0f KB", kb)
    }
}

@Composable
fun LibraryOverviewStrip(
    stats: LibraryStatsSummary,
    language: AppLanguage,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val storageLabel = remember(stats.totalActiveBytes, isAr) {
        formatLibraryStorageBytes(stats.totalActiveBytes, isAr)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .testTag("library_overview_strip"),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OverviewMetricPill(
            icon = Icons.Rounded.FolderOpen,
            value = "${stats.totalActiveCount}",
            label = if (isAr) "إجمالي المواد" else "Materials",
            tint = MaterialTheme.colorScheme.primary
        )
        OverviewMetricPill(
            icon = Icons.Rounded.Folder,
            value = "${stats.folderCount}",
            label = if (isAr) "المجلدات الدراسية" else "Subjects",
            tint = MaterialTheme.colorScheme.secondary
        )
        OverviewMetricPill(
            icon = Icons.Rounded.PictureAsPdf,
            value = "${stats.pdfCount}",
            label = if (isAr) "ملفات PDF" else "PDFs",
            tint = MaterialTheme.colorScheme.tertiary
        )
        if (stats.notesAndBoardsCount > 0) {
            OverviewMetricPill(
                icon = Icons.Rounded.Edit,
                value = "${stats.notesAndBoardsCount}",
                label = if (isAr) "دفاتر وسبورات" else "Notes & Boards",
                tint = MaterialTheme.scholarColors.success
            )
        }
        OverviewMetricPill(
            icon = Icons.Rounded.Storage,
            value = storageLabel,
            label = if (isAr) "الحجم المحلي" else "Local Size",
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun OverviewMetricPill(
    icon: ImageVector,
    value: String,
    label: String,
    tint: Color
) {
    Surface(
        shape = RoundedCornerShape(ScholarRadius.md),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = studioHairlineBorder(0.65f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(ScholarRadius.xs))
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(16.dp)
                )
            }
            Column {
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun MaterialsFolderSidebar(
    strings: StudyStrings,
    language: AppLanguage,
    subjects: List<StudySubject>,
    allActiveCount: Int,
    trashedCount: Int,
    docsPerSubject: Map<String, Int>,
    filterMode: LibraryFilterMode,
    selectedFolderId: String?,
    onSelectAll: () -> Unit,
    onSelectTrash: () -> Unit,
    onSelectFolder: (String) -> Unit,
    onCreateFolder: () -> Unit,
    onOpenSubjectWorkspace: (StudySubject) -> Unit,
    onEditFolder: (StudySubject) -> Unit,
    onRequestDeleteFolder: (StudySubject) -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = studioHairlineBorder(0.72f),
        modifier = modifier
            .width(268.dp)
            .fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isAr) "المجلدات الدراسية" else "Folders",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = onCreateFolder,
                    modifier = Modifier
                        .size(ScholarSizes.minTouchTarget)
                        .testTag("sidebar_create_folder")
                ) {
                    Icon(
                        Icons.Rounded.CreateNewFolder,
                        contentDescription = strings.addSubject,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            SidebarFilterRow(
                icon = Icons.Rounded.FolderOpen,
                label = if (isAr) "كل المستندات" else "All Documents",
                count = allActiveCount,
                selected = filterMode == LibraryFilterMode.ALL_DOCUMENTS,
                onClick = onSelectAll,
                testTag = "sidebar_all_docs"
            )

            SidebarFilterRow(
                icon = Icons.Rounded.DeleteOutline,
                label = if (isAr) "سلة المحذوفات" else "Trash",
                count = trashedCount,
                selected = filterMode == LibraryFilterMode.TRASH,
                accentColor = MaterialTheme.colorScheme.error,
                onClick = onSelectTrash,
                testTag = "sidebar_trash"
            )

            Text(
                text = strings.subjects,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp, start = 6.dp)
            )

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(subjects, key = { it.id }) { subject ->
                    val folderColor = subjectFolderColor(subject.colorIndex)
                    val isSelected = filterMode == LibraryFilterMode.FOLDER && selectedFolderId == subject.id
                    val count = docsPerSubject[subject.id] ?: 0
                    var showMenu by remember { mutableStateOf(false) }

                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.md),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                        else Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = ScholarSizes.minTouchTarget)
                            .clip(RoundedCornerShape(ScholarRadius.md))
                            .clickable { onSelectFolder(subject.id) }
                            .testTag("sidebar_folder_${subject.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = folderColor,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = subject.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "$count",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Box {
                                IconButton(
                                    onClick = { showMenu = true },
                                    modifier = Modifier.size(ScholarSizes.minTouchTarget)
                                ) {
                                    Icon(
                                        Icons.Rounded.MoreVert,
                                        contentDescription = if (isAr) "خيارات المجلد" else "Folder options",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = showMenu,
                                    onDismissRequest = { showMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(if (isAr) "فتح مساحة الدراسة" else "Open Study Workspace")
                                        },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            onOpenSubjectWorkspace(subject)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(strings.editSubjectTitle) },
                                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            onEditFolder(subject)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                strings.delete,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.Delete,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        },
                                        onClick = {
                                            showMenu = false
                                            onRequestDeleteFolder(subject)
                                        }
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
private fun SidebarFilterRow(
    icon: ImageVector,
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    accentColor: Color = MaterialTheme.colorScheme.primary
) {
    Surface(
        shape = RoundedCornerShape(ScholarRadius.md),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ScholarSizes.minTouchTarget)
            .clip(RoundedCornerShape(ScholarRadius.md))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else accentColor,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "$count",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun MaterialsPhoneScopeAndFoldersBar(
    strings: StudyStrings,
    language: AppLanguage,
    subjects: List<StudySubject>,
    allActiveCount: Int,
    trashedCount: Int,
    docsPerSubject: Map<String, Int>,
    filterMode: LibraryFilterMode,
    selectedFolderId: String?,
    onSelectAll: () -> Unit,
    onSelectFoldersTab: () -> Unit,
    onSelectTrash: () -> Unit,
    onSelectFolder: (String) -> Unit,
    onCreateFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("library_phone_scope_segmented")
        ) {
            SegmentedButton(
                selected = filterMode == LibraryFilterMode.ALL_DOCUMENTS,
                onClick = onSelectAll,
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3),
                modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
            ) {
                Text(
                    text = if (isAr) "الكل ($allActiveCount)" else "All ($allActiveCount)",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            SegmentedButton(
                selected = filterMode == LibraryFilterMode.FOLDER,
                onClick = onSelectFoldersTab,
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3),
                modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
            ) {
                Text(
                    text = if (isAr) "المواد (${subjects.size})" else "Subjects (${subjects.size})",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            SegmentedButton(
                selected = filterMode == LibraryFilterMode.TRASH,
                onClick = onSelectTrash,
                shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
                modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
            ) {
                Text(
                    text = if (isAr) "السلة ($trashedCount)" else "Trash ($trashedCount)",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (filterMode == LibraryFilterMode.FOLDER || subjects.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                subjects.forEach { subject ->
                    val folderColor = subjectFolderColor(subject.colorIndex)
                    val isSel = filterMode == LibraryFilterMode.FOLDER && selectedFolderId == subject.id
                    val count = docsPerSubject[subject.id] ?: 0
                    FilterChip(
                        selected = isSel,
                        onClick = { onSelectFolder(subject.id) },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(folderColor)
                            )
                        },
                        label = { Text("${subject.title} ($count)", maxLines = 1) },
                        modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                    )
                }
                OutlinedButton(
                    onClick = onCreateFolder,
                    shape = RoundedCornerShape(ScholarRadius.pill),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = ScholarSizes.minTouchTarget)
                        .testTag("library_phone_create_folder_button")
                ) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isAr) "مجلد جديد" else "New Folder", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
fun ActiveFolderActionBanner(
    subject: StudySubject,
    docCount: Int,
    strings: StudyStrings,
    language: AppLanguage,
    onOpenWorkspace: () -> Unit,
    onEditFolder: () -> Unit,
    onRequestDeleteFolder: () -> Unit,
    onAddDocument: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val accent = subjectFolderColor(subject.colorIndex)

    Surface(
        shape = RoundedCornerShape(ScholarRadius.lg),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("library_active_folder_banner")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(ScholarRadius.sm))
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = subject.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isAr) "$docCount مستند في هذه المادة" else "$docCount document(s) in this subject",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onEditFolder,
                    modifier = Modifier
                        .size(ScholarSizes.minTouchTarget)
                        .testTag("library_active_folder_edit")
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = strings.editSubjectTitle)
                }
                IconButton(
                    onClick = onRequestDeleteFolder,
                    modifier = Modifier
                        .size(ScholarSizes.minTouchTarget)
                        .testTag("library_active_folder_delete")
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = strings.delete,
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onOpenWorkspace,
                    shape = RoundedCornerShape(ScholarRadius.md),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = ScholarSizes.minTouchTarget)
                        .testTag("library_open_folder_workspace")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isAr) "فتح مساحة الدراسة" else "Open Study Workspace",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onAddDocument,
                    shape = RoundedCornerShape(ScholarRadius.md),
                    modifier = Modifier
                        .heightIn(min = ScholarSizes.minTouchTarget)
                        .testTag("library_active_folder_add_doc")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isAr) "إضافة" else "Add", maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun ConfirmDeleteFolderDialog(
    subject: StudySubject,
    docCount: Int,
    language: AppLanguage,
    strings: StudyStrings,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isAr) "حذف المادة الدراسية؟" else "Delete Subject Folder?",
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.error
            )
        },
        text = {
            Text(
                text = if (isAr) {
                    "سيتم حذف مجلد «${subject.title}» وجميع المستندات المرتبطة به ($docCount ملف). هل تريد المتابعة؟"
                } else {
                    "Deleting \"${subject.title}\" will remove the folder and its $docCount associated document(s). Continue?"
                }
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier
                    .heightIn(min = ScholarSizes.minTouchTarget)
                    .testTag("library_confirm_delete_folder")
            ) {
                Text(strings.delete)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
            ) {
                Text(strings.cancel)
            }
        }
    )
}
