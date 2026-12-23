package com.example.ui.ecosystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.AppLanguage
import com.example.data.local.UNFILED_SUBJECT_ID
import com.example.data.remote.StudySubject
import com.example.domain.ecosystem.IncomingFileMetadata
import com.example.domain.ecosystem.IncomingIntentPayload
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.studioHairlineBorder
import java.util.Locale

@Composable
fun IncomingImportPreviewDialog(
    payload: IncomingIntentPayload,
    subjects: List<StudySubject>,
    language: AppLanguage,
    onDismiss: () -> Unit,
    onConfirmImportFiles: (subjectId: String, files: List<IncomingFileMetadata>, skipDuplicates: Boolean) -> Unit,
    onOpenPdfTemporarily: (IncomingFileMetadata) -> Unit,
    onOpenExistingDocument: (String) -> Unit,
    onSaveSharedTextAsMaterial: (subjectId: String, title: String, content: String) -> Unit,
    onAskAiAboutSharedText: (String) -> Unit,
    onCreateNoteFromSharedText: (subjectId: String, title: String, content: String) -> Unit
) {
    val isAr = language == AppLanguage.AR
    var selectedSubjectId by remember(subjects) {
        mutableStateOf(UNFILED_SUBJECT_ID)
    }
    var skipDuplicates by remember { mutableStateOf(true) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(ScholarRadius.xl),
            color = MaterialTheme.colorScheme.surface,
            border = studioHairlineBorder(0.9f),
            shadowElevation = 8.dp,
            modifier = Modifier
                .padding(16.dp)
                .widthIn(max = 540.dp)
                .fillMaxWidth()
                .testTag("incoming_import_preview_dialog")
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
                    Text(
                        text = when (payload) {
                            is IncomingIntentPayload.OpenExternalPdf ->
                                if (isAr) "فتح ملف PDF خارجي" else "Open External PDF"
                            is IncomingIntentPayload.ImportFiles ->
                                if (isAr) "معاينة الاستيراد" else "Import Preview"
                            is IncomingIntentPayload.SharedTextOrUrl ->
                                if (isAr) "محتوى مشترك" else "Shared Content"
                            is IncomingIntentPayload.Error ->
                                if (isAr) "تعذر فتح الملف" else "Unable to Open File"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("incoming_preview_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = if (isAr) "إغلاق" else "Close"
                        )
                    }
                }

                when (payload) {
                    is IncomingIntentPayload.Error -> {
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.md),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    if (payload.displayName.isNotBlank()) {
                                        Text(
                                            text = payload.displayName,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                    Text(
                                        text = payload.issue.userMessage(isAr),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(if (isAr) "حسناً" else "OK")
                        }
                    }

                    is IncomingIntentPayload.OpenExternalPdf -> {
                        val file = payload.file
                        IncomingFileRow(file = file, isAr = isAr)
                        if (file.isDuplicateOfFileId != null) {
                            DuplicateBanner(
                                existingTitle = file.isDuplicateTitle.orEmpty(),
                                knownPage = file.duplicateKnownPage,
                                isAr = isAr,
                                onOpenExisting = { onOpenExistingDocument(file.isDuplicateOfFileId) }
                            )
                        }
                        SubjectDestinationPicker(
                            subjects = subjects,
                            selectedSubjectId = selectedSubjectId,
                            isAr = isAr,
                            onSelect = { selectedSubjectId = it }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onOpenPdfTemporarily(file) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("incoming_open_temp_pdf_button")
                            ) {
                                Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isAr) "فتح مؤقت" else "Open Temporarily")
                            }
                            Button(
                                onClick = { onConfirmImportFiles(selectedSubjectId, listOf(file), false) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("incoming_confirm_import_button")
                            ) {
                                Text(if (isAr) "استيراد للمواد" else "Import to Materials")
                            }
                        }
                    }

                    is IncomingIntentPayload.ImportFiles -> {
                        val validFiles = payload.files.filter { it.isValid }
                        val duplicateCount = validFiles.count { it.isDuplicateOfFileId != null }
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(
                                items = payload.files,
                                key = { idx, file -> "import_${idx}_${file.uri}_${file.displayName}" }
                            ) { _, file ->
                                IncomingFileRow(file = file, isAr = isAr)
                            }
                        }

                        if (duplicateCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(ScholarRadius.md),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { skipDuplicates = !skipDuplicates }
                                    .heightIn(min = 48.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (skipDuplicates) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Text(
                                        text = if (isAr) {
                                            if (skipDuplicates) "تخطي الملفات المكررة ($duplicateCount) — اضغط للاستيراد أيضاً"
                                            else "سيتم استيراد الملفات المكررة أيضاً ($duplicateCount)"
                                        } else {
                                            if (skipDuplicates) "Skip $duplicateCount duplicate(s) — tap to include"
                                            else "Including $duplicateCount duplicate(s)"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }

                        SubjectDestinationPicker(
                            subjects = subjects,
                            selectedSubjectId = selectedSubjectId,
                            isAr = isAr,
                            onSelect = { selectedSubjectId = it }
                        )

                        val importable = if (skipDuplicates) validFiles.filter { it.isDuplicateOfFileId == null } else validFiles
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val singlePdf = payload.files.singleOrNull()?.takeIf { it.isPdf && it.isValid }
                            if (singlePdf != null) {
                                OutlinedButton(
                                    onClick = { onOpenPdfTemporarily(singlePdf) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text(if (isAr) "عرض مؤقت" else "View Only")
                                }
                            }
                            Button(
                                onClick = { onConfirmImportFiles(selectedSubjectId, importable, skipDuplicates) },
                                enabled = importable.isNotEmpty(),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("incoming_confirm_import_button")
                            ) {
                                Text(
                                    if (isAr) "تأكيد الاستيراد (${importable.size})"
                                    else "Confirm Import (${importable.size})"
                                )
                            }
                        }
                    }

                    is IncomingIntentPayload.SharedTextOrUrl -> {
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.md),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (payload.detectedUrl != null) Icons.Rounded.Link else Icons.Rounded.Description,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = payload.subjectTitle,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = payload.text.take(450),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 6,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        SubjectDestinationPicker(
                            subjects = subjects,
                            selectedSubjectId = selectedSubjectId,
                            isAr = isAr,
                            onSelect = { selectedSubjectId = it }
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    onSaveSharedTextAsMaterial(selectedSubjectId, payload.subjectTitle, payload.text)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("incoming_save_text_material_button")
                            ) {
                                Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (isAr) "حفظ كمادة دراسية" else "Save as Study Material")
                            }
                            FilledTonalButton(
                                onClick = { onAskAiAboutSharedText(payload.text) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("incoming_ask_ai_button")
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (isAr) "اسأل الذكاء الاصطناعي عن المحتوى" else "Ask AI About Content")
                            }
                            OutlinedButton(
                                onClick = {
                                    onCreateNoteFromSharedText(selectedSubjectId, payload.subjectTitle, payload.text)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("incoming_create_note_button")
                            ) {
                                Icon(Icons.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (isAr) "إنشاء ملاحظات دراسية" else "Create Study Notes")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IncomingFileRow(file: IncomingFileMetadata, isAr: Boolean) {
    val icon = when (file.format) {
        "PDF" -> Icons.Rounded.PictureAsPdf
        "DOCX" -> Icons.Rounded.Description
        "PPTX" -> Icons.Rounded.Slideshow
        "XLSX" -> Icons.Rounded.TableChart
        "IMAGE" -> Icons.Rounded.Image
        else -> Icons.Rounded.Description
    }
    Surface(
        shape = RoundedCornerShape(ScholarRadius.md),
        color = if (file.isValid) MaterialTheme.colorScheme.surfaceContainerLow
        else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
        border = studioHairlineBorder(0.7f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = file.format,
                tint = if (file.isValid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = file.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val sizeLabel = formatReadableSize(file.sizeBytes)
                val pagesLabel = if (file.pageCount > 0) {
                    if (isAr) " • ${file.pageCount} ص" else " • ${file.pageCount} pages"
                } else ""
                Text(
                    text = if (file.isValid) "${file.format} • $sizeLabel$pagesLabel"
                    else file.issue?.userMessage(isAr).orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (file.isValid) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.error
                )
            }
            if (file.isValid && file.isDuplicateOfFileId != null) {
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.pill),
                    color = MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Text(
                        text = if (isAr) "موجود" else "Exists",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DuplicateBanner(
    existingTitle: String,
    knownPage: Int?,
    isAr: Boolean,
    onOpenExisting: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(ScholarRadius.md),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isAr) "هذا الملف موجود مسبقاً في موادك" else "Already in your materials",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                val sub = buildString {
                    append(existingTitle)
                    if (knownPage != null && knownPage > 0) {
                        append(if (isAr) " • آخر صفحة: $knownPage" else " • Last page: $knownPage")
                    }
                }
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = onOpenExisting,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (isAr) "فتح المحفوظ" else "Open Saved")
            }
        }
    }
}

@Composable
private fun SubjectDestinationPicker(
    subjects: List<StudySubject>,
    selectedSubjectId: String,
    isAr: Boolean,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = if (isAr) "المادة المستهدفة" else "Destination Subject",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Surface(
            shape = RoundedCornerShape(ScholarRadius.md),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = studioHairlineBorder(0.7f),
            modifier = Modifier.fillMaxWidth()
        ) {
            LazyColumn(modifier = Modifier.heightIn(max = 150.dp)) {
                val unfiledItem = UNFILED_SUBJECT_ID to (if (isAr) "غير موزع (Unfiled)" else "Unfiled")
                val entries = listOf(unfiledItem) + subjects.map { it.id to it.title }
                items(entries, key = { it.first }) { (id, title) ->
                    val selected = selectedSubjectId == id
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { onSelect(id) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

private fun formatReadableSize(bytes: Long): String {
    if (bytes <= 0L) return "—"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}
