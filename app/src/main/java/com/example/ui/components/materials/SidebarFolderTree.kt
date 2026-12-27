package com.example.ui.components.materials

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.remote.StudySubject
import com.example.domain.core.SemesterFolder
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.studioHairlineBorder

/**
 * Parent Folder row displayed in the sidebar (e.g., "first year - first sem").
 * Distinct visual treatment from nested Subject rows: solid Folder icon, expandable chevron,
 * aggregate document count, and highlighted drop-target border when a subject is dragged over it.
 */
@Composable
internal fun SidebarParentFolderRow(
    folder: SemesterFolder,
    isExpanded: Boolean,
    subjectCount: Int,
    totalDocCount: Int,
    isSubjectDropHovered: Boolean,
    isAr: Boolean,
    onToggleExpanded: () -> Unit,
    onCreateSubjectInside: (() -> Unit)?,
    onEditFolder: (() -> Unit)?,
    onDeleteFolder: (() -> Unit)?,
    onRegisterFolderDropZone: ((String, Rect) -> Unit)?,
    onUnregisterFolderDropZone: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var showMenu by remember { mutableStateOf(false) }

    DisposableEffect(folder.id, onUnregisterFolderDropZone) {
        onDispose { onUnregisterFolderDropZone?.invoke("folder:${folder.id}") }
    }

    Surface(
        shape = RoundedCornerShape(ScholarRadius.md),
        color = when {
            isSubjectDropHovered -> MaterialTheme.colorScheme.primaryContainer
            isExpanded -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainer
        },
        border = when {
            isSubjectDropHovered -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
            isExpanded -> studioHairlineBorder(0.75f)
            else -> studioHairlineBorder(0.45f)
        },
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = ScholarSizes.minTouchTarget)
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    onRegisterFolderDropZone?.invoke("folder:${folder.id}", coords.boundsInRoot())
                }
            }
            .clip(RoundedCornerShape(ScholarRadius.md))
            .clickable(onClick = onToggleExpanded)
            .testTag("sidebar_semester_folder_${folder.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (isExpanded || isSubjectDropHovered) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                contentDescription = if (isAr) "مجلد رئيسي" else "Parent folder",
                tint = if (isSubjectDropHovered) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isSubjectDropHovered) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isSubjectDropHovered) {
                    Text(
                        text = if (isAr) "أفلت لإضافة المادة هنا" else "Drop to add subject",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                }
            }
            Text(
                text = "$totalDocCount",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                fontWeight = if (totalDocCount > 0) FontWeight.SemiBold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Icon(
                imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (isExpanded) {
                    if (isAr) "طي المجلد" else "Collapse folder"
                } else {
                    if (isAr) "توسيع المجلد" else "Expand folder"
                },
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(18.dp)
                    .testTag("sidebar_semester_toggle_${folder.id}")
            )
            Box {
                IconButton(
                    onClick = { showMenu = true },
                    modifier = Modifier.size(ScholarSizes.minTouchTarget)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = if (isAr) "خيارات المجلد" else "Folder options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    if (onCreateSubjectInside != null) {
                        DropdownMenuItem(
                            text = { Text(if (isAr) "إضافة مادة داخل المجلد" else "New subject in folder") },
                            leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                onCreateSubjectInside()
                            }
                        )
                    }
                    if (onEditFolder != null) {
                        DropdownMenuItem(
                            text = { Text(if (isAr) "إدارة المجلد والمواد ($subjectCount)" else "Manage folder ($subjectCount)") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                onEditFolder()
                            }
                        )
                    }
                    if (onDeleteFolder != null) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isAr) "حذف المجلد فقط" else "Delete folder only",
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
                                onDeleteFolder()
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Subject row (sub-folder item) clearly differentiated from parent Folders via a color-coded
 * book badge, optional tree indentation with guide line when nested inside a Folder, and
 * long-press Drag & Drop directly into any parent Folder (or back outside folders).
 */
@Composable
internal fun SidebarSubjectItemRow(
    subject: StudySubject,
    parentFolderId: String?,
    isNestedInFolder: Boolean,
    isSelected: Boolean,
    isDocDropHovered: Boolean,
    isBeingDragged: Boolean,
    docCount: Int,
    strings: StudyStrings,
    isAr: Boolean,
    canMoveToFolder: Boolean,
    onSelect: () -> Unit,
    onOpenWorkspace: () -> Unit,
    onMoveToFolder: (() -> Unit)?,
    onRemoveFromFolder: (() -> Unit)?,
    onEditSubject: () -> Unit,
    onRequestDeleteSubject: () -> Unit,
    onRegisterDocDropZone: ((String, Rect) -> Unit)?,
    onUnregisterDocDropZone: ((String) -> Unit)? = null,
    onDragStart: ((StudySubject, String?, Offset) -> Unit)?,
    onDragMove: ((Offset) -> Unit)?,
    onDragEnd: (() -> Unit)?,
    onDragCancel: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val accent = subjectFolderColor(subject.colorIndex)
    val haptics = LocalHapticFeedback.current
    var showMenu by remember { mutableStateOf(false) }
    var rowCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    DisposableEffect(subject.id, onUnregisterDocDropZone) {
        onDispose { onUnregisterDocDropZone?.invoke("sidebar:${subject.id}") }
    }

    val latestSubject by rememberUpdatedState(subject)
    val latestParentId by rememberUpdatedState(parentFolderId)
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragMove by rememberUpdatedState(onDragMove)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    val latestOnDragCancel by rememberUpdatedState(onDragCancel)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (isNestedInFolder) Modifier.padding(start = 16.dp) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isNestedInFolder) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(accent.copy(alpha = 0.55f))
            )
            Spacer(Modifier.width(6.dp))
        }

        Surface(
            shape = RoundedCornerShape(ScholarRadius.md),
            color = when {
                isDocDropHovered -> MaterialTheme.colorScheme.primaryContainer
                isSelected -> MaterialTheme.colorScheme.primary
                else -> Color.Transparent
            },
            border = if (isDocDropHovered) {
                BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
            } else null,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = ScholarSizes.minTouchTarget)
                .alpha(if (isBeingDragged) 0.38f else 1f)
                .onGloballyPositioned { coords ->
                    rowCoords = coords
                    if (coords.isAttached) {
                        onRegisterDocDropZone?.invoke("sidebar:${subject.id}", coords.boundsInRoot())
                    }
                }
                .then(
                    if (onDragStart != null) {
                        Modifier.pointerInput(subject.id, parentFolderId) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { localOffset ->
                                    val rootPos = rowCoords?.takeIf { it.isAttached }
                                        ?.localToRoot(localOffset) ?: localOffset
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    latestOnDragStart?.invoke(latestSubject, latestParentId, rootPos)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val rootPos = rowCoords?.takeIf { it.isAttached }
                                        ?.localToRoot(change.position) ?: change.position
                                    latestOnDragMove?.invoke(rootPos)
                                },
                                onDragEnd = { latestOnDragEnd?.invoke() },
                                onDragCancel = { latestOnDragCancel?.invoke() }
                            )
                        }
                    } else Modifier
                )
                .clip(RoundedCornerShape(ScholarRadius.md))
                .clickable(onClick = onSelect)
                .testTag("sidebar_folder_${subject.id}")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Color-coded Subject badge distinguishes Subjects from parent Folders at a glance
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.2f)
                            else accent.copy(alpha = 0.16f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MenuBook,
                        contentDescription = if (isAr) "مادة دراسية" else "Subject",
                        tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else accent,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Text(
                    text = subject.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isSelected) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.onPrimary
                    ) {
                        Text(
                            text = "$docCount",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                } else {
                    Text(
                        text = "$docCount",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (onDragStart != null && !isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.DragIndicator,
                        contentDescription = if (isAr) "اسحب مطولاً للنقل إلى مجلد" else "Long-press to drag into folder",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.size(14.dp)
                    )
                }
                Box {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier.size(ScholarSizes.minTouchTarget)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = if (isAr) "خيارات المادة" else "Subject options",
                            tint = if (isSelected) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (isAr) "فتح مساحة الدراسة" else "Open Study Workspace") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                onOpenWorkspace()
                            }
                        )
                        if (canMoveToFolder && onMoveToFolder != null) {
                            DropdownMenuItem(
                                text = { Text(if (isAr) "نقل إلى مجلد" else "Move to folder") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    onMoveToFolder()
                                }
                            )
                        }
                        if (isNestedInFolder && onRemoveFromFolder != null) {
                            DropdownMenuItem(
                                text = { Text(if (isAr) "إخراج من المجلد" else "Remove from folder") },
                                leadingIcon = { Icon(Icons.Rounded.FolderOff, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    onRemoveFromFolder()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(strings.editSubjectTitle) },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                onEditSubject()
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
                                onRequestDeleteSubject()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SidebarEmptyFolderHint(
    folderId: String,
    isDropHovered: Boolean,
    isAr: Boolean,
    onRegisterFolderDropZone: ((String, Rect) -> Unit)?,
    onUnregisterFolderDropZone: ((String) -> Unit)? = null
) {
    DisposableEffect(folderId, onUnregisterFolderDropZone) {
        onDispose { onUnregisterFolderDropZone?.invoke("folder_hint:$folderId") }
    }
    Surface(
        shape = RoundedCornerShape(ScholarRadius.sm),
        color = if (isDropHovered) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (isDropHovered) 1.5.dp else 1.dp,
            color = if (isDropHovered) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, top = 2.dp, bottom = 4.dp)
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    onRegisterFolderDropZone?.invoke("folder_hint:$folderId", coords.boundsInRoot())
                }
            }
    ) {
        Text(
            text = if (isDropHovered) {
                if (isAr) "أفلت لإضافة المادة هنا" else "Release to add here"
            } else {
                if (isAr) "اسحب أي مادة وأفلتها هنا" else "Drag a subject here"
            },
            style = MaterialTheme.typography.labelSmall,
            color = if (isDropHovered) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
        )
    }
}

@Composable
internal fun SidebarRootSubjectsHeader(
    isDraggingNestedSubject: Boolean,
    isHovered: Boolean,
    isAr: Boolean,
    onRegisterFolderDropZone: ((String, Rect) -> Unit)?,
    onUnregisterFolderDropZone: ((String) -> Unit)? = null
) {
    DisposableEffect(onUnregisterFolderDropZone) {
        onDispose {
            onUnregisterFolderDropZone?.invoke("folder:${SemesterFolder.ROOT_DROP_TARGET_ID}")
        }
    }
    Surface(
        shape = RoundedCornerShape(ScholarRadius.sm),
        color = if (isHovered) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        border = if (isHovered) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else if (isDraggingNestedSubject) {
            studioHairlineBorder(0.75f)
        } else null,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 2.dp)
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    onRegisterFolderDropZone?.invoke(
                        "folder:${SemesterFolder.ROOT_DROP_TARGET_ID}",
                        coords.boundsInRoot()
                    )
                }
            }
            .testTag("sidebar_root_subjects_drop_zone")
    ) {
        Text(
            text = if (isDraggingNestedSubject) {
                if (isHovered) {
                    if (isAr) "أفلت لإخراج المادة من المجلد" else "Release to move outside folders"
                } else {
                    if (isAr) "اسحب هنا لإخراجها من المجلد" else "Drop here to unassign"
                }
            } else {
                if (isAr) "مواد خارج المجلدات" else "Subjects"
            },
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (isHovered) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
internal fun MoveSubjectToFolderDialog(
    subject: StudySubject,
    currentFolderId: String?,
    folders: List<SemesterFolder>,
    isAr: Boolean,
    strings: StudyStrings,
    onDismiss: () -> Unit,
    onSelectFolder: (String?) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isAr) "نقل المادة إلى مجلد" else "Move Subject to Folder",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = subject.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item(key = SemesterFolder.ROOT_DROP_TARGET_ID) {
                        val isCurrent = currentFolderId == null
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.md),
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = studioHairlineBorder(0.6f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = ScholarSizes.minTouchTarget)
                                .clip(RoundedCornerShape(ScholarRadius.md))
                                .clickable { onSelectFolder(null) }
                                .testTag("move_subject_target_root")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = if (isAr) "خارج المجلدات" else "Outside folders",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isCurrent) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                    items(folders, key = { it.id }) { folder ->
                        val isCurrent = currentFolderId == folder.id
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.md),
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = studioHairlineBorder(0.6f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = ScholarSizes.minTouchTarget)
                                .clip(RoundedCornerShape(ScholarRadius.md))
                                .clickable { onSelectFolder(folder.id) }
                                .testTag("move_subject_target_${folder.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = folder.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isCurrent) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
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
