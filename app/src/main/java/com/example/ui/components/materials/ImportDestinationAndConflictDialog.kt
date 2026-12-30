package com.example.ui.components.materials

import com.example.ui.components.KnowraDialog as Dialog
import com.example.domain.core.SemesterFolder
import com.example.ui.components.ReaderIcons
import com.example.ui.components.DialogBadge
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.window.DialogProperties
import com.example.core.AppLanguage
import com.example.data.local.UNFILED_SUBJECT_ID
import com.example.data.remote.StudySubject
import com.example.domain.pdf.DuplicateResolutionChoice
import com.example.domain.pdf.PreparedImportFile
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.studioHairlineBorder
import java.util.Locale

data class PendingImportReviewState(
    val preparedFiles: List<PreparedImportFile>,
    val initialSubjectId: String
)

data class PendingImageImportReviewState(
    val uris: List<Uri>,
    val initialSubjectId: String
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImportDestinationAndConflictDialog(
    reviewState: PendingImportReviewState,
    subjects: List<StudySubject>,
    language: AppLanguage,
    folders: List<SemesterFolder> = emptyList(),
    onCreateSubjectClick: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirm: (targetSubjectId: String, resolvedFiles: List<PreparedImportFile>) -> Unit
) {
    val isAr = language == AppLanguage.AR
    var selectedSubjectId by remember(reviewState, subjects) {
        val valid = reviewState.initialSubjectId == UNFILED_SUBJECT_ID ||
            subjects.any { it.id == reviewState.initialSubjectId }
        mutableStateOf(
            if (valid) reviewState.initialSubjectId else UNFILED_SUBJECT_ID
        )
    }
    val itemsState = remember(reviewState) {
        mutableStateListOf<PreparedImportFile>().apply { addAll(reviewState.preparedFiles) }
    }
    val subjectsById = remember(subjects) { subjects.associateBy { it.id } }
    val duplicateCount = itemsState.count { it.existingDuplicate != null }
    val actionableCount = itemsState.count { it.choice != DuplicateResolutionChoice.SKIP }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = com.example.ui.components.KnowraDialogShape,
            color = MaterialTheme.colorScheme.surface,
            border = studioHairlineBorder(0.9f),
            shadowElevation = 3.dp,
            modifier = Modifier
                .padding(16.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .testTag("import_destination_conflict_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    DialogBadge(ReaderIcons.FolderInput)
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(
                            text = if (isAr) {
                                if (duplicateCount > 0) "وجهة الإضافة ومعالجة التكرار" else "اختر المادة لإضافة الملفات"
                            } else {
                                if (duplicateCount > 0) "Import Destination & Duplicates" else "Choose Destination Subject"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isAr) {
                                "${itemsState.size} ملف محدد" + if (duplicateCount > 0) " • $duplicateCount مكرر" else ""
                            } else {
                                "${itemsState.size} selected file(s)" + if (duplicateCount > 0) " • $duplicateCount duplicate(s)" else ""
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(ScholarSizes.minTouchTarget)
                            .testTag("import_review_close_button")
                    ) {
                        Icon(
                            imageVector = ReaderIcons.X,
                            contentDescription = if (isAr) "إلغاء" else com.example.core.uiLabel("Close")
                        )
                    }
                }

                // Target Subject Chips
                SubjectDestinationChipSelector(
                    subjects = subjects,
                    selectedSubjectId = selectedSubjectId,
                    language = language,
                    onSelectSubject = { selectedSubjectId = it },
                    folders = folders,
                    onCreateSubjectClick = onCreateSubjectClick
                )

                // File list with duplicate actions
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(
                        items = itemsState,
                        key = { idx, item -> "prep_${idx}_${item.uri}" }
                    ) { index, item ->
                        val dup = item.existingDuplicate
                        val existingSubjectName = dup?.let { existing ->
                            if (existing.subjectId == UNFILED_SUBJECT_ID || existing.subjectId.isBlank()) {
                                if (isAr) "غير موزع" else com.example.core.uiLabel("Unfiled")
                            } else {
                                subjectsById[existing.subjectId]?.title ?: if (isAr) "مادة أخرى" else com.example.core.uiLabel("Other Subject")
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.md),
                            color = if (dup != null) {
                                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.28f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                width = if (dup != null) 1.dp else 0.75.dp,
                                color = if (dup != null) {
                                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("import_review_item_$index")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (dup != null) Icons.Rounded.WarningAmber else Icons.Rounded.Description,
                                        contentDescription = null,
                                        tint = if (dup != null) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (dup != null && item.choice == DuplicateResolutionChoice.KEEP_BOTH_NUMBERED) {
                                                item.suggestedNumberedName
                                            } else {
                                                item.displayName
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (item.sizeBytes > 0L) {
                                            Text(
                                                text = formatBytesReadable(item.sizeBytes),
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    if (dup != null) {
                                        Surface(
                                            shape = RoundedCornerShape(ScholarRadius.pill),
                                            color = MaterialTheme.colorScheme.tertiaryContainer
                                        ) {
                                            Text(
                                                text = if (isAr) "ملف مكرر" else com.example.core.uiLabel("Duplicate"),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }

                                if (dup != null) {
                                    Text(
                                        text = if (isAr) {
                                            "موجود مسبقاً باسم «${dup.displayName}» في «$existingSubjectName»"
                                        } else {
                                            "${com.example.core.uiLabel("Already exists as")} \"${dup.displayName}\" ${com.example.core.uiLabel("in")} \"$existingSubjectName\""
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        FilterChip(
                                            selected = item.choice == DuplicateResolutionChoice.OVERWRITE_EXISTING,
                                            onClick = {
                                                itemsState[index] = item.copy(choice = DuplicateResolutionChoice.OVERWRITE_EXISTING)
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Rounded.FindReplace,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = if (isAr) "كتابة فوق القديم" else com.example.core.uiLabel("Overwrite existing"),
                                                    maxLines = 1
                                                )
                                            },
                                            modifier = Modifier
                                                .heightIn(min = ScholarSizes.minTouchTarget)
                                                .testTag("duplicate_choice_overwrite_$index")
                                        )
                                        FilterChip(
                                            selected = item.choice == DuplicateResolutionChoice.KEEP_BOTH_NUMBERED,
                                            onClick = {
                                                itemsState[index] = item.copy(choice = DuplicateResolutionChoice.KEEP_BOTH_NUMBERED)
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Rounded.AddCircleOutline,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = if (isAr) {
                                                        "إضافة جديد (${item.suggestedNumberedName})"
                                                    } else {
                                                        "${com.example.core.uiLabel("Add new")} (${item.suggestedNumberedName})"
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            },
                                            modifier = Modifier
                                                .heightIn(min = ScholarSizes.minTouchTarget)
                                                .testTag("duplicate_choice_numbered_$index")
                                        )
                                        FilterChip(
                                            selected = item.choice == DuplicateResolutionChoice.SKIP,
                                            onClick = {
                                                itemsState[index] = item.copy(choice = DuplicateResolutionChoice.SKIP)
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Rounded.SkipNext,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            },
                                            label = {
                                                Text(if (isAr) "تخطي" else com.example.core.uiLabel("Skip"), maxLines = 1)
                                            },
                                            modifier = Modifier
                                                .heightIn(min = ScholarSizes.minTouchTarget)
                                                .testTag("duplicate_choice_skip_$index")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = ScholarSizes.minTouchTarget)
                    ) {
                        Text(if (isAr) "إلغاء" else com.example.core.uiLabel("Cancel"))
                    }
                    Button(
                        onClick = { onConfirm(selectedSubjectId, itemsState.toList()) },
                        enabled = actionableCount > 0,
                        modifier = Modifier
                            .weight(1.5f)
                            .heightIn(min = ScholarSizes.minTouchTarget)
                            .testTag("import_review_confirm_button")
                    ) {
                        Icon(ReaderIcons.FolderInput, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isAr) "استيراد الآن ($actionableCount)" else "${com.example.core.uiLabel("Import")} ($actionableCount)",
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ImportImagesDestinationDialog(
    reviewState: PendingImageImportReviewState,
    subjects: List<StudySubject>,
    language: AppLanguage,
    folders: List<SemesterFolder> = emptyList(),
    onCreateSubjectClick: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirm: (targetSubjectId: String, uris: List<Uri>) -> Unit
) {
    val isAr = language == AppLanguage.AR
    var selectedSubjectId by remember(reviewState, subjects) {
        val valid = reviewState.initialSubjectId == UNFILED_SUBJECT_ID ||
            subjects.any { it.id == reviewState.initialSubjectId }
        mutableStateOf(
            if (valid) reviewState.initialSubjectId else UNFILED_SUBJECT_ID
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = com.example.ui.components.KnowraDialogShape,
            color = MaterialTheme.colorScheme.surface,
            border = studioHairlineBorder(0.9f),
            shadowElevation = 3.dp,
            modifier = Modifier
                .padding(16.dp)
                .widthIn(max = 500.dp)
                .fillMaxWidth()
                .testTag("import_images_destination_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DialogBadge(ReaderIcons.Image)
                    Text(
                        text = if (isAr) {
                            "تصدير ${reviewState.uris.size} صورة كملف PDF"
                        } else {
                            "${com.example.core.uiLabel("Import")} ${reviewState.uris.size} ${com.example.core.uiLabel("Image(s) as PDF")}"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                SubjectDestinationChipSelector(
                    subjects = subjects,
                    selectedSubjectId = selectedSubjectId,
                    language = language,
                    onSelectSubject = { selectedSubjectId = it },
                    folders = folders,
                    onCreateSubjectClick = onCreateSubjectClick
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = ScholarSizes.minTouchTarget)
                    ) {
                        Text(if (isAr) "إلغاء" else com.example.core.uiLabel("Cancel"))
                    }
                    Button(
                        onClick = { onConfirm(selectedSubjectId, reviewState.uris) },
                        modifier = Modifier
                            .weight(1.4f)
                            .heightIn(min = ScholarSizes.minTouchTarget)
                            .testTag("import_images_confirm_button")
                    ) {
                        Text(if (isAr) "إضافة للمادة" else com.example.core.uiLabel("Add to Subject"))
                    }
                }
            }
        }
    }
}

@Composable
fun SubjectDestinationChipSelector(
    subjects: List<StudySubject>,
    selectedSubjectId: String,
    language: AppLanguage,
    onSelectSubject: (String) -> Unit,
    folders: List<SemesterFolder> = emptyList(),
    onCreateSubjectClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = if (isAr) "المادة المستهدفة" else com.example.core.uiLabel("Target Subject"),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val isUnfiled = selectedSubjectId == UNFILED_SUBJECT_ID
            FilterChip(
                shape = RoundedCornerShape(16.dp),
                selected = isUnfiled,
                onClick = { onSelectSubject(UNFILED_SUBJECT_ID) },
                leadingIcon = {
                    Icon(
                        imageVector = if (isUnfiled) ReaderIcons.Check else Icons.Rounded.BookmarkBorder,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text(if (isAr) "غير موزع" else com.example.core.uiLabel("Unfiled"), maxLines = 1) },
                modifier = Modifier
                    .heightIn(min = ScholarSizes.minTouchTarget)
                    .testTag("import_target_subject_unfiled")
            )
            subjects.forEach { subject ->
                val isSel = selectedSubjectId == subject.id
                val dotColor = subjectFolderColor(subject.colorIndex)
                FilterChip(
                    shape = RoundedCornerShape(16.dp),
                    selected = isSel,
                    onClick = { onSelectSubject(subject.id) },
                    leadingIcon = {
                        if (isSel) {
                            Icon(
                                imageVector = ReaderIcons.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                        }
                    },
                    label = {
                        Text(
                            modifier = Modifier.widthIn(max = 250.dp),
                            text = folders.firstOrNull { subject.id in it.subjectIds }?.let { "${it.name}  /  ${subject.title}" } ?: subject.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = ScholarSizes.minTouchTarget)
                        .testTag("import_target_subject_${subject.id}")
                )
            }
            if (onCreateSubjectClick != null) {
                OutlinedButton(
                    onClick = onCreateSubjectClick,
                    shape = RoundedCornerShape(ScholarRadius.pill),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = ScholarSizes.minTouchTarget)
                        .testTag("import_create_new_subject_button")
                ) {
                    Icon(ReaderIcons.FolderPlus, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isAr) "مادة جديدة" else com.example.core.uiLabel("New Subject"), maxLines = 1)
                }
            }
        }
    }
}

private fun formatBytesReadable(bytes: Long): String {
    if (bytes <= 0L) return "—"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}
