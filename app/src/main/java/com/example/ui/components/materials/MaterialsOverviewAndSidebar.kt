package com.example.ui.components.materials

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.selection.toggleable
import com.example.ui.components.readerEntrance
import com.example.ui.components.KnowraAlert as AlertDialog
import com.example.ui.components.ReaderIcons
import com.example.ui.components.DialogBadge
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.automirrored.rounded.ViewSidebar
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Button
import com.example.ui.components.KnowraMenu as DropdownMenu
import com.example.ui.components.KnowraMenuItem as DropdownMenuItem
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.local.PdfFileEntity
import com.example.data.local.UNFILED_SUBJECT_ID
import com.example.data.remote.StudySubject
import com.example.domain.core.SemesterFolder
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
    if (bytes <= 0L) return if (isArabic) "0 م.ب" else com.example.core.uiLabel("0 MB")
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 0.1) {
        String.format(Locale.US, if (isArabic) "%.1f م.ب" else "%.${com.example.core.uiLabel("1f MB")}", mb)
    } else {
        val kb = (bytes / 1024.0).coerceAtLeast(1.0)
        String.format(Locale.US, if (isArabic) "%.0f ك.ب" else "%.${com.example.core.uiLabel("0f KB")}", kb)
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
            icon = ReaderIcons.FolderOpen,
            value = "${stats.totalActiveCount}",
            label = if (isAr) "إجمالي المواد" else com.example.core.uiLabel("Materials"),
            tint = MaterialTheme.colorScheme.primary
        )
        OverviewMetricPill(
            icon = ReaderIcons.Folder,
            value = "${stats.folderCount}",
            label = if (isAr) "المجلدات الدراسية" else com.example.core.uiLabel("Subjects"),
            tint = MaterialTheme.colorScheme.secondary
        )
        OverviewMetricPill(
            icon = Icons.Rounded.PictureAsPdf,
            value = "${stats.pdfCount}",
            label = if (isAr) "ملفات PDF" else com.example.core.uiLabel("PDFs"),
            tint = MaterialTheme.colorScheme.tertiary
        )
        if (stats.notesAndBoardsCount > 0) {
            OverviewMetricPill(
                icon = ReaderIcons.PencilLine,
                value = "${stats.notesAndBoardsCount}",
                label = if (isAr) "دفاتر وسبورات" else com.example.core.uiLabel("Notes & Boards"),
                tint = MaterialTheme.scholarColors.success
            )
        }
        OverviewMetricPill(
            icon = Icons.Rounded.Storage,
            value = storageLabel,
            label = if (isAr) "الحجم المحلي" else com.example.core.uiLabel("Local Size"),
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
    unfiledCount: Int,
    trashedCount: Int,
    docsPerSubject: Map<String, Int>,
    filterMode: LibraryFilterMode,
    selectedFolderId: String?,
    onSelectUnfiled: () -> Unit,
    onSelectAll: () -> Unit,
    onSelectTrash: () -> Unit,
    onSelectFolder: (String) -> Unit,
    onCreateFolder: () -> Unit,
    onOpenSubjectWorkspace: (StudySubject) -> Unit,
    onOpenSubjectTools: ((StudySubject) -> Unit)? = null,
    onEditFolder: (StudySubject) -> Unit,
    onRequestDeleteFolder: (StudySubject) -> Unit,
    onCollapseSidebar: (() -> Unit)? = null,
    onOpenPlans: (() -> Unit)? = null,
    onOpenSolver: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    hoveredDropTargetId: String? = null,
    onRegisterDropZone: ((String, Rect) -> Unit)? = null,
    onUnregisterDropZone: ((String) -> Unit)? = null,
    onUnregisterDropZonesPrefix: ((String) -> Unit)? = null,
    semesterFolders: List<SemesterFolder> = emptyList(),
    expandedFolderIds: Set<String> = emptySet(),
    onToggleFolderExpanded: ((String) -> Unit)? = null,
    onCreateSemesterFolder: (() -> Unit)? = null,
    onEditSemesterFolder: ((SemesterFolder) -> Unit)? = null,
    onDeleteSemesterFolder: ((SemesterFolder) -> Unit)? = null,
    onCreateSubjectInSemester: ((String) -> Unit)? = null,
    onRequestMoveSubjectToFolder: ((StudySubject) -> Unit)? = null,
    onMoveSubjectToSemester: ((StudySubject, String?) -> Unit)? = null,
    draggingSubjectId: String? = null,
    draggingSubjectSourceFolderId: String? = null,
    hoveredFolderDropTargetId: String? = null,
    onRegisterFolderDropZone: ((String, Rect) -> Unit)? = null,
    onUnregisterFolderDropZone: ((String) -> Unit)? = null,
    onUnregisterFolderDropZonesPrefix: ((String) -> Unit)? = null,
    onSubjectDragStart: ((StudySubject, String?, Offset) -> Unit)? = null,
    onSubjectDragMove: ((Offset) -> Unit)? = null,
    onSubjectDragEnd: (() -> Unit)? = null,
    onSubjectDragCancel: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var showCreateTypeMenu by remember { mutableStateOf(false) }
    val folderButtonScale = androidx.compose.animation.core.animateFloatAsState(
        if (showCreateTypeMenu) .84f else 1f, androidx.compose.animation.core.tween(130), label = "folder_button")
    val latestOnToggleFolderExpanded by androidx.compose.runtime.rememberUpdatedState(onToggleFolderExpanded)

    val subjectsById = remember(subjects) { subjects.associateBy { it.id } }
    val assignedSubjectIds = remember(semesterFolders, subjectsById) {
        semesterFolders
            .flatMap { folder -> folder.subjectIds.filter { it in subjectsById } }
            .toSet()
    }
    val rootSubjects = remember(subjects, assignedSubjectIds) {
        subjects.filter { it.id !in assignedSubjectIds }
    }
    val isDraggingNestedSubject = draggingSubjectId != null && !draggingSubjectSourceFolderId.isNullOrBlank()

    DisposableEffect(onUnregisterDropZonesPrefix, onUnregisterFolderDropZonesPrefix) {
        onDispose {
            onUnregisterDropZonesPrefix?.invoke("sidebar:")
            onUnregisterFolderDropZonesPrefix?.invoke("folder")
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = studioHairlineBorder(0.6f),
        modifier = modifier
            .width(264.dp)
            .fillMaxHeight()
            .testTag("materials_folder_sidebar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Top bar: Collapse toggle button matching reference layout
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (onCollapseSidebar != null) {
                    IconButton(
                        onClick = onCollapseSidebar,
                        modifier = Modifier
                            .size(ScholarSizes.minTouchTarget)
                            .testTag("sidebar_collapse_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ViewSidebar,
                            contentDescription = if (isAr) "إخفاء القائمة" else com.example.core.uiLabel("Hide sidebar"),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                } else {
                    Text(
                        text = if (onCreateSemesterFolder != null) {
                            if (isAr) "المجلدات" else com.example.core.uiLabel("Folders")
                        } else strings.subjects,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }

            // Unfiled bucket (PDFs not assigned to a subject yet)
            val isUnfiledDropHovered = hoveredDropTargetId == UNFILED_SUBJECT_ID
            SidebarFilterRow(
                icon = Icons.Rounded.BookmarkBorder,
                label = if (isAr) "ملفات مستقلة (غير موزع)" else "${com.example.core.uiLabel("Standalone (Unfiled")})",
                count = unfiledCount,
                selected = filterMode == LibraryFilterMode.UNFILED,
                isDropHovered = isUnfiledDropHovered,
                accentColor = MaterialTheme.colorScheme.primary,
                onClick = onSelectUnfiled,
                testTag = "sidebar_unfiled",
                modifier = if (onRegisterDropZone != null) {
                    Modifier.onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            onRegisterDropZone("sidebar:$UNFILED_SUBJECT_ID", coords.boundsInRoot())
                        }
                    }
                } else Modifier
            )

            // Trash bucket
            SidebarFilterRow(
                icon = ReaderIcons.Trash,
                label = if (isAr) "سلة المحذوفات" else com.example.core.uiLabel("Trash"),
                count = trashedCount,
                selected = filterMode == LibraryFilterMode.TRASH,
                accentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = onSelectTrash,
                testTag = "sidebar_trash"
            )

            // Trailing Add menu row right above Folders & Subjects tree
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 2.dp, start = 8.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (onCreateSemesterFolder != null) {
                        if (isAr) "المجلدات والمواد" else com.example.core.uiLabel("Folders")
                    } else strings.subjects,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box {
                    IconButton(
                        onClick = {
                            if (onCreateSemesterFolder != null) {
                                showCreateTypeMenu = true
                            } else {
                                onCreateFolder()
                            }
                        },
                        modifier = Modifier
                            .size(ScholarSizes.minTouchTarget)
                            .graphicsLayer { scaleX = folderButtonScale.value; scaleY = scaleX }
                            .testTag("sidebar_create_folder")
                    ) {
                        Icon(
                            ReaderIcons.FolderPlus,
                            contentDescription = if (onCreateSemesterFolder != null) {
                                if (isAr) "إنشاء مجلد أو مادة" else com.example.core.uiLabel("New folder or subject")
                            } else strings.addSubject,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    if (onCreateSemesterFolder != null) {
                        DropdownMenu(
                            expanded = showCreateTypeMenu,
                            onDismissRequest = { showCreateTypeMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(if (isAr) "مجلد رئيسي جديد" else com.example.core.uiLabel("New Folder"))
                                },
                                leadingIcon = {
                                    Icon(
                                        ReaderIcons.FolderPlus,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                onClick = {
                                    showCreateTypeMenu = false
                                    onCreateSemesterFolder()
                                },
                                modifier = Modifier.testTag("sidebar_create_semester_folder_option")
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(if (isAr) "مادة جديدة" else com.example.core.uiLabel("New Subject"))
                                },
                                leadingIcon = {
                                    Icon(
                                        ReaderIcons.BookOpen,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary
                                    )
                                },
                                onClick = {
                                    showCreateTypeMenu = false
                                    onCreateFolder()
                                },
                                modifier = Modifier.testTag("sidebar_create_subject_option")
                            )
                        }
                    }
                }
            }

            // Hierarchical Folder -> Subject tree with long-press Drag & Drop
            LazyColumn(
                modifier = Modifier.weight(1f),
                userScrollEnabled = draggingSubjectId == null,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                semesterFolders.forEach { folder ->
                    val folderSubjects = subjects.filter { it.id in folder.subjectIds }
                    val isExpanded = folder.id in expandedFolderIds
                    val isFolderDropHovered = hoveredFolderDropTargetId == folder.id

                    item(key = "folder_header_${folder.id}") {
                        Box(Modifier.animateItem()) {
                            SidebarParentFolderRow(
                                folder = folder,
                                isExpanded = isExpanded,
                                subjectCount = folderSubjects.size,
                                isSubjectDropHovered = isFolderDropHovered,
                                isAr = isAr,
                                onToggleExpanded = { latestOnToggleFolderExpanded?.invoke(folder.id) },
                                onCreateSubjectInside = onCreateSubjectInSemester?.let { cb -> { cb(folder.id) } },
                                onEditFolder = onEditSemesterFolder?.let { cb -> { cb(folder) } },
                                onDeleteFolder = onDeleteSemesterFolder?.let { cb -> { cb(folder) } },
                                onRegisterFolderDropZone = onRegisterFolderDropZone,
                                onUnregisterFolderDropZone = onUnregisterFolderDropZone
                            )
                        }
                    }

                    if (isExpanded) {
                        if (folderSubjects.isEmpty()) {
                            item(key = "folder_empty_${folder.id}") {
                                Box(Modifier.animateItem()) {
                                    SidebarEmptyFolderHint(
                                        folderId = folder.id,
                                        isDropHovered = isFolderDropHovered,
                                        isAr = isAr,
                                        onRegisterFolderDropZone = onRegisterFolderDropZone,
                                        onUnregisterFolderDropZone = onUnregisterFolderDropZone
                                    )
                                }
                            }
                        } else {
                            items(
                                items = folderSubjects,
                                key = { subject -> "nested_${folder.id}_${subject.id}" }
                            ) { subject ->
                                Box(Modifier.animateItem()) {
                                    SidebarSubjectItemRow(
                                        subject = subject,
                                        parentFolderId = folder.id,
                                        isNestedInFolder = true,
                                        isSelected = filterMode == LibraryFilterMode.FOLDER && selectedFolderId == subject.id,
                                        isDocDropHovered = hoveredDropTargetId == subject.id,
                                        isBeingDragged = draggingSubjectId == subject.id,
                                        docCount = docsPerSubject[subject.id] ?: 0,
                                        strings = strings,
                                        isAr = isAr,
                                        canMoveToFolder = semesterFolders.isNotEmpty(),
                                        onSelect = { onSelectFolder(subject.id) },
                                        onOpenWorkspace = { onOpenSubjectWorkspace(subject) },
                                        onMoveToFolder = onRequestMoveSubjectToFolder?.let { cb -> { cb(subject) } },
                                        onRemoveFromFolder = onMoveSubjectToSemester?.let { cb -> { cb(subject, null) } },
                                        onEditSubject = { onEditFolder(subject) },
                                        onRequestDeleteSubject = { onRequestDeleteFolder(subject) },
                                        onRegisterDocDropZone = onRegisterDropZone,
                                        onUnregisterDocDropZone = onUnregisterDropZone,
                                        onDragStart = onSubjectDragStart,
                                        onDragMove = onSubjectDragMove,
                                        onDragEnd = onSubjectDragEnd,
                                        onDragCancel = onSubjectDragCancel
                                    )
                                }
                            }
                        }
                    }
                }

                if (semesterFolders.isNotEmpty() && (rootSubjects.isNotEmpty() || isDraggingNestedSubject)) {
                    item(key = "root_subjects_header") {
                        SidebarRootSubjectsHeader(
                            isDraggingNestedSubject = isDraggingNestedSubject,
                            isHovered = hoveredFolderDropTargetId == SemesterFolder.ROOT_DROP_TARGET_ID,
                            isAr = isAr,
                            onRegisterFolderDropZone = onRegisterFolderDropZone,
                            onUnregisterFolderDropZone = onUnregisterFolderDropZone
                        )
                    }
                }

                items(rootSubjects, key = { "root_${it.id}" }) { subject ->
                    Box(Modifier.animateItem()) {
                        SidebarSubjectItemRow(
                            subject = subject,
                            parentFolderId = null,
                            isNestedInFolder = false,
                            isSelected = filterMode == LibraryFilterMode.FOLDER && selectedFolderId == subject.id,
                            isDocDropHovered = hoveredDropTargetId == subject.id,
                            isBeingDragged = draggingSubjectId == subject.id,
                            docCount = docsPerSubject[subject.id] ?: 0,
                            strings = strings,
                            isAr = isAr,
                            canMoveToFolder = semesterFolders.isNotEmpty(),
                            onSelect = { onSelectFolder(subject.id) },
                            onOpenWorkspace = { onOpenSubjectWorkspace(subject) },
                            onMoveToFolder = onRequestMoveSubjectToFolder?.let { cb -> { cb(subject) } },
                            onRemoveFromFolder = null,
                            onEditSubject = { onEditFolder(subject) },
                            onRequestDeleteSubject = { onRequestDeleteFolder(subject) },
                            onRegisterDocDropZone = onRegisterDropZone,
                            onUnregisterDocDropZone = onUnregisterDropZone,
                            onDragStart = onSubjectDragStart,
                            onDragMove = onSubjectDragMove,
                            onDragEnd = onSubjectDragEnd,
                            onDragCancel = onSubjectDragCancel
                        )
                    }
                }
            }

            // Bottom dock: Strictly 2 compact buttons — Settings & Problem Solver
            if (onOpenSettings != null || onOpenSolver != null) {
                HorizontalDivider(
                    color = MaterialTheme.scholarColors.hairlineBorder.copy(alpha = 0.6f),
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onOpenSettings != null) {
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier
                                .size(ScholarSizes.minTouchTarget)
                                .clip(RoundedCornerShape(ScholarRadius.md))
                                .testTag("sidebar_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = strings.navSettings,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    if (onOpenPlans != null) {
                        IconButton(onClick = onOpenPlans, modifier = Modifier.testTag("sidebar_plans_button")) {
                            Icon(Icons.Rounded.Star, if (isAr) "الاشتراكات" else com.example.core.uiLabel("Subscriptions"),
                                tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (onOpenSolver != null) {
                        Surface(
                            onClick = onOpenSolver,
                            shape = RoundedCornerShape(ScholarRadius.md),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = ScholarSizes.minTouchTarget)
                                .testTag("sidebar_solver_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = ReaderIcons.ScanText,
                                    contentDescription = strings.navSolver,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = strings.navSolver,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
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

@Composable
private fun SidebarFilterRow(
    icon: ImageVector,
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    isDropHovered: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(ScholarRadius.md),
        color = when {
            isDropHovered -> MaterialTheme.colorScheme.primaryContainer
            selected -> MaterialTheme.colorScheme.primary
            else -> Color.Transparent
        },
        border = if (isDropHovered) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = modifier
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
                tint = if (selected) MaterialTheme.colorScheme.onPrimary else accentColor,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun MaterialsPhoneScopeAndFoldersBar(
    onSubjectOptions: (StudySubject) -> Unit = {},
    strings: StudyStrings,
    language: AppLanguage,
    subjects: List<StudySubject>,
    allActiveCount: Int,
    unfiledCount: Int,
    trashedCount: Int,
    docsPerSubject: Map<String, Int>,
    filterMode: LibraryFilterMode,
    selectedFolderId: String?,
    onSelectUnfiled: () -> Unit,
    onSelectAll: () -> Unit,
    onSelectFoldersTab: () -> Unit,
    onSelectTrash: () -> Unit,
    onSelectFolder: (String) -> Unit,
    onCreateFolder: () -> Unit,
    hoveredDropTargetId: String? = null,
    onRegisterDropZone: ((String, Rect) -> Unit)? = null,
    onUnregisterDropZonesPrefix: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR

    DisposableEffect(onUnregisterDropZonesPrefix) {
        onDispose {
            onUnregisterDropZonesPrefix?.invoke("phone:")
        }
    }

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
                selected = filterMode == LibraryFilterMode.UNFILED,
                onClick = onSelectUnfiled,
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3),
                modifier = Modifier
                    .heightIn(min = ScholarSizes.minTouchTarget)
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            onRegisterDropZone?.invoke("phone:$UNFILED_SUBJECT_ID", coords.boundsInRoot())
                        }
                    }
            ) {
                Text(
                    text = if (isAr) "ملفات مستقلة ($unfiledCount)" else "${com.example.core.uiLabel("Standalone")} ($unfiledCount)",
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
                    text = if (isAr) "المواد (${subjects.size})" else "${com.example.core.uiLabel("Subjects")} (${subjects.size})",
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
                    text = if (isAr) "السلة ($trashedCount)" else "${com.example.core.uiLabel("Trash")} ($trashedCount)",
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
                    val isDropHovered = hoveredDropTargetId == subject.id
                    FilterChip(
                        selected = isSel || isDropHovered,
                        onClick = { onSelectFolder(subject.id) },
                            label = { Text(subject.title, maxLines = 1) },
                        modifier = Modifier
                            .holdForActions(subject.id, onOpen = { onSubjectOptions(subject) })
                            .heightIn(min = ScholarSizes.minTouchTarget)
                            .onGloballyPositioned { coords ->
                                if (coords.isAttached) {
                                    onRegisterDropZone?.invoke("phone:${subject.id}", coords.boundsInRoot())
                                }
                            }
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
                    Icon(ReaderIcons.FolderPlus, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isAr) "مجلد جديد" else com.example.core.uiLabel("New Folder"), style = MaterialTheme.typography.labelMedium)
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
    onOpenSubjectTools: (() -> Unit)? = null,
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
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("library_active_folder_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(ScholarRadius.sm))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = ReaderIcons.Folder,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = subject.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isAr) "$docCount ملف" else "$docCount ${com.example.core.uiLabel("file(s")})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FilledTonalButton(
                onClick = onOpenWorkspace,
                shape = RoundedCornerShape(ScholarRadius.md),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .heightIn(min = ScholarSizes.minTouchTarget)
                    .testTag("library_open_folder_workspace")
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (isAr) "دراسة" else com.example.core.uiLabel("Study"),
                    maxLines = 1,
                    style = MaterialTheme.typography.labelMedium
                )
            }
            if (onOpenSubjectTools != null) {
                OutlinedButton(
                    onClick = onOpenSubjectTools,
                    shape = RoundedCornerShape(ScholarRadius.md),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = ScholarSizes.minTouchTarget)
                        .testTag("library_open_subject_tools_button")
                ) {
                    Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isAr) "الاختبارات" else com.example.core.uiLabel("Exams"),
                        maxLines = 1,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
            IconButton(
                onClick = onEditFolder,
                modifier = Modifier
                    .size(ScholarSizes.minTouchTarget)
                    .testTag("library_active_folder_edit")
            ) {
                Icon(ReaderIcons.PencilLine, contentDescription = strings.editSubjectTitle, modifier = Modifier.size(19.dp))
            }
            IconButton(
                onClick = onRequestDeleteFolder,
                modifier = Modifier
                    .size(ScholarSizes.minTouchTarget)
                    .testTag("library_active_folder_delete")
            ) {
                Icon(
                    ReaderIcons.Trash,
                    contentDescription = strings.delete,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(19.dp)
                )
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
                text = if (isAr) "حذف المادة الدراسية؟" else "${com.example.core.uiLabel("Delete Subject Folder")}?",
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.error
            )
        },
        text = {
            Text(
                text = if (isAr) {
                    "سيتم حذف مجلد «${subject.title}» وجميع المستندات المرتبطة به ($docCount ملف). هل تريد المتابعة؟"
                } else {
                    "${com.example.core.uiLabel("Deleting")} \"${subject.title}\" ${com.example.core.uiLabel("will remove the folder and its")} $docCount ${com.example.core.uiLabel("associated document(s). Continue")}?"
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

@Composable
internal fun SemesterFolderBar(folders: List<SemesterFolder>, selectedId: String?, isAr: Boolean,
    onSelect: (String?) -> Unit, onEdit: (SemesterFolder) -> Unit, onCreate: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item("all") {
                FilterChip(selectedId == null, { onSelect(null) }, { Text(if (isAr) "كل المواد" else com.example.core.uiLabel("All subjects")) })
            }
            items(folders, key = { "folder_${it.id}" }) { folder ->
                Row(Modifier.animateItem(), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(selectedId == folder.id, { onSelect(folder.id) }, { Text(folder.name) },
                        leadingIcon = { Icon(ReaderIcons.Folder, null, Modifier.size(18.dp)) })
                    if (selectedId == folder.id) IconButton(onClick = { onEdit(folder) }) {
                        Icon(ReaderIcons.PencilLine, if (isAr) "إدارة المجلد" else com.example.core.uiLabel("Manage folder"))
                    }
                }
            }
        }
        IconButton(onClick = onCreate, modifier = Modifier.testTag("semester_create_button")) {
            Icon(ReaderIcons.FolderPlus, if (isAr) "مجلد فصل دراسي" else com.example.core.uiLabel("New semester folder"))
        }
    }
}

@Composable
internal fun SemesterFolderEditor(folder: SemesterFolder, subjects: List<StudySubject>, isAr: Boolean,
    onDismiss: () -> Unit, onSave: (SemesterFolder) -> Unit, onDelete: (() -> Unit)?) {
    var name by remember(folder.id) { mutableStateOf(folder.name) }
    var members by remember(folder.id) { mutableStateOf(folder.subjectIds) }
    AlertDialog(
        icon = { DialogBadge(if (onDelete == null) ReaderIcons.FolderPlus else ReaderIcons.PencilLine) },
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        onDismissRequest = onDismiss,
        title = { Text(if (onDelete == null) {
            if (isAr) "مجلد رئيسي جديد" else com.example.core.uiLabel("New folder")
        } else if (isAr) "اسم المجلد والمواد" else com.example.core.uiLabel("Folder name and subjects")) },
        text = {
            Column(Modifier.readerEntrance(folder.id).heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                androidx.compose.material3.OutlinedTextField(name, { name = it.take(80) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                    label = { Text(if (isAr) "اسم المجلد" else com.example.core.uiLabel("Folder name")) })
                if (subjects.isNotEmpty()) Text(
                    if (isAr) "المواد داخل المجلد (${members.size})" else "${com.example.core.uiLabel("Subjects in folder")} (${members.size})",
                    modifier = Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.labelLarge
                )
                subjects.forEach { subject ->
                    val checked = subject.id in members
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(if (checked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .toggleable(checked) {
                            members = if (it) members + subject.id else members - subject.id
                        }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(checked, onCheckedChange = null)
                        Text(subject.title, Modifier.padding(horizontal = 10.dp))
                    }
                }
                if (onDelete != null) TextButton(onClick = onDelete) {
                    Text(if (isAr) "حذف المجلد فقط (تبقى المواد)" else "${com.example.core.uiLabel("Delete folder only (keep subjects")})")
                }
            }
        },
        confirmButton = { androidx.compose.material3.Button({ onSave(folder.copy(name = name.trim(), subjectIds = members)) },
            enabled = name.isNotBlank()) { Text(if (isAr) "حفظ" else com.example.core.uiLabel("Save")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (isAr) "إلغاء" else com.example.core.uiLabel("Cancel")) } })
}
