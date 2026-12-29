package com.example.ui.components

import com.example.ui.components.KnowraAlert as AlertDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.FileNameUtils
import com.example.core.StudyStrings
import com.example.data.remote.StudySubject
import com.example.domain.pdf.IngestionProgress
import com.example.domain.pdf.IngestionStage
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.SubjectAccentColors
import com.example.ui.theme.studioHairlineBorder

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubjectEditorDialog(
    strings: StudyStrings,
    existing: StudySubject? = null,
    onDismiss: () -> Unit,
    onConfirm: (title: String, desc: String, colorIdx: Int, iconKey: String) -> Unit
) {
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var description by remember { mutableStateOf(existing?.description ?: "") }
    var colorIndex by remember { mutableIntStateOf(existing?.colorIndex ?: 0) }
    var iconKey by remember { mutableStateOf(existing?.iconKey ?: "science") }

    AlertDialog(
        icon = { DialogBadge(if (existing == null) ReaderIcons.BookOpen else ReaderIcons.PencilLine) },
        tonalElevation = 0.dp,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = if (existing == null) strings.createSubjectTitle else strings.editSubjectTitle,
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(
                    shape = RoundedCornerShape(16.dp),
                    value = title,
                    onValueChange = { if (it.length <= 120) title = it },
                    label = { Text(strings.subjectNameLabel) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("subject_title_input")
                )
                OutlinedTextField(
                    shape = RoundedCornerShape(16.dp),
                    value = description,
                    onValueChange = { if (it.length <= 400) description = it },
                    label = { Text(strings.subjectDescLabel) },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("subject_desc_input")
                )

                Text(strings.chooseColor, style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SubjectAccentColors.forEachIndexed { idx, color ->
                        val selected = idx == colorIndex
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { colorIndex = idx },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .border(
                                        width = if (selected) 3.dp else 0.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Text(strings.chooseIcon, style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SubjectIconOptions.forEach { (key, vector) ->
                        val selected = key == iconKey
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .size(48.dp)
                                .clickable { iconKey = key }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = vector,
                                    contentDescription = key,
                                    tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(title.trim(), description.trim(), colorIndex, iconKey) },
                enabled = title.trim().isNotEmpty(),
                shape = RoundedCornerShape(ScholarRadius.sm),
                modifier = Modifier.testTag("save_subject_button")
            ) {
                Text(strings.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancel)
            }
        }
    )
}

@Composable
fun PickSubjectForPdfDialog(
    strings: StudyStrings,
    subjects: List<StudySubject>,
    onDismiss: () -> Unit,
    onSubjectPicked: (StudySubject) -> Unit
) {
    AlertDialog(
        icon = { DialogBadge(ReaderIcons.FolderInput) },
        tonalElevation = 0.dp,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(strings.selectTargetSubject, style = MaterialTheme.typography.titleLarge) },
        text = {
            if (subjects.isEmpty()) {
                Text(
                    text = strings.noSubjectsHint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(subjects, key = { it.id }) { subject ->
                        val accent = SubjectAccentColors[subject.colorIndex.coerceIn(0, SubjectAccentColors.lastIndex)]
                        Surface(
                            onClick = { onSubjectPicked(subject) },
                            shape = RoundedCornerShape(ScholarRadius.sm),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = studioHairlineBorder(0.68f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pick_subject_${subject.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = ScholarSpacing.sm, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(accent.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(iconForKey(subject.iconKey), contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                                }
                                Spacer(Modifier.width(ScholarSpacing.sm))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(subject.title, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        strings.filesCount(subject.fileCount),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}

@Composable
fun RenamePdfDialog(
    strings: StudyStrings,
    currentName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val (initialBase, extension) = remember(currentName) {
        val (base, ext) = FileNameUtils.splitBaseAndExtension(currentName)
        base to ext.ifBlank { ".pdf" }
    }
    var name by remember(currentName) { mutableStateOf(initialBase) }
    AlertDialog(
        icon = { DialogBadge(ReaderIcons.PencilLine) },
        tonalElevation = 0.dp,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(strings.rename, style = MaterialTheme.typography.titleLarge) },
        text = {
            OutlinedTextField(
                shape = RoundedCornerShape(16.dp),
                value = name,
                onValueChange = { if (it.length <= 160) name = it },
                singleLine = true,
                suffix = {
                    if (extension.isNotBlank()) {
                        Text(extension, fontFamily = MonoFontFamily)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rename_pdf_input")
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = name.trim()
                    if (trimmed.isNotEmpty()) {
                        onConfirm(
                            FileNameUtils.preserveExtensionOnRename(
                                oldFileName = currentName,
                                newInput = trimmed,
                                defaultExtension = extension
                            )
                        )
                    }
                },
                enabled = name.trim().isNotEmpty(),
                modifier = Modifier.testTag("confirm_rename_pdf_button")
            ) { Text(strings.save) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}

@Composable
fun IngestionProgressCard(
    strings: StudyStrings,
    progress: IngestionProgress,
    modifier: Modifier = Modifier
) {
    val stageText = when (progress.stage) {
        IngestionStage.COPYING -> strings.ingestStageCopying
        IngestionStage.VALIDATING -> strings.ingestStageValidating
        IngestionStage.EXTRACTING -> strings.ingestStageExtracting
        IngestionStage.VISION_OCR -> strings.ingestStageOcr
        IngestionStage.CHUNKING -> strings.ingestStageChunking
        IngestionStage.COMPLETE -> strings.ingestStageComplete
    }

    Surface(
        shape = RoundedCornerShape(ScholarRadius.md),
        color = MaterialTheme.colorScheme.surface,
        border = studioHairlineBorder(0.75f),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(ScholarSpacing.md),
            verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PictureAsPdf,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${strings.processingPdfs} (${progress.currentFileIndex}/${progress.totalFiles})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${progress.currentFileName} • $stageText",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "${(progress.fraction * 100).toInt()}%",
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = MonoFontFamily,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            LinearProgressIndicator(
                progress = { progress.fraction.coerceIn(0f, 1f) },
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(ScholarRadius.pill))
            )
        }
    }
}
