package com.example.ui.components.materials

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import com.example.ui.components.KnowraMenu as DropdownMenu
import com.example.ui.components.KnowraMenuItem as DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.local.UNFILED_SUBJECT_ID
import com.example.data.remote.StudySubject
import com.example.domain.pdf.NotebookPaperColor
import com.example.domain.pdf.NotebookPaperTemplate
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing

enum class LibraryFilterMode {
    UNFILED,
    ALL_DOCUMENTS,
    FOLDER,
    TRASH
}

enum class LibraryDocTypeFilter {
    ALL,
    PDF,
    NOTES_AND_BOARDS,
    OFFICE_AND_EPUB,
    IMAGES
}

enum class LibraryDocHealthFilter {
    ALL,
    READY,
    PROCESSING,
    NEEDS_ATTENTION
}

enum class LibraryDocSortOrder {
    RECENT,
    NAME,
    PAGES
}

enum class LibraryLayoutMode {
    GRID,
    LIST
}

@Composable
fun CreationPlusDropdownMenu(
    expanded: Boolean,
    language: AppLanguage,
    onDismiss: () -> Unit,
    onCreateQuickNote: () -> Unit,
    onCreateWhiteboard: () -> Unit,
    onCreateNotebook: () -> Unit,
    onCreateFolder: (() -> Unit)? = null,
    onImportImages: () -> Unit,
    onImportPdf: () -> Unit,
    onImportOfficeOrEpub: () -> Unit
) {
    val isAr = language == AppLanguage.AR
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("creation_plus_dropdown_menu")
    ) {
        DropdownMenuItem(
            text = {
                Column {
                    Text(
                        text = if (isAr) "ملاحظة سريعة" else "Quick Note",
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (isAr) "تدوين فوري بصفحة جاهزة" else "Instant 1-page note",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            leadingIcon = {
                Icon(Icons.Rounded.EditNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            },
            onClick = {
                onDismiss()
                onCreateQuickNote()
            },
            modifier = Modifier.testTag("create_menu_quick_note")
        )
        DropdownMenuItem(
            text = {
                Column {
                    Text(
                        text = if (isAr) "سبورة جديدة" else "Whiteboard",
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (isAr) "لوحة شرح ورسم حر" else "Freehand diagramming board",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            leadingIcon = {
                Icon(Icons.Rounded.Draw, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            },
            onClick = {
                onDismiss()
                onCreateWhiteboard()
            },
            modifier = Modifier.testTag("create_menu_whiteboard")
        )
        DropdownMenuItem(
            text = {
                Column {
                    Text(
                        text = if (isAr) "دفتر ملاحظات جديد" else "New Notebook",
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (isAr) "دفتر منظم متعدد الصفحات" else "Multi-page lined or grid notebook",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            leadingIcon = {
                Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
            },
            onClick = {
                onDismiss()
                onCreateNotebook()
            },
            modifier = Modifier.testTag("create_menu_notebook")
        )
        if (onCreateFolder != null) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = if (isAr) "مجلد مادة جديد" else "New Subject Folder",
                        fontWeight = FontWeight.Medium
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onCreateFolder()
                },
                modifier = Modifier.testTag("create_menu_folder")
            )
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        DropdownMenuItem(
            text = {
                Text(
                    text = if (isAr) "استيراد صور كـ PDF" else "Import Images as PDF",
                    fontWeight = FontWeight.Medium
                )
            },
            leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null) },
            onClick = {
                onDismiss()
                onImportImages()
            },
            modifier = Modifier.testTag("create_menu_import_images")
        )
        DropdownMenuItem(
            text = {
                Text(
                    text = if (isAr) "استيراد ملف PDF" else "Import PDF Document",
                    fontWeight = FontWeight.Medium
                )
            },
            leadingIcon = {
                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            },
            onClick = {
                onDismiss()
                onImportPdf()
            },
            modifier = Modifier.testTag("create_menu_import_pdf")
        )
        DropdownMenuItem(
            text = {
                Column {
                    Text(
                        text = if (isAr) "استيراد مستند أو كتاب" else "Import Office or EPUB",
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "DOCX • PPTX • EPUB • TXT",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            leadingIcon = {
                Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            },
            onClick = {
                onDismiss()
                onImportOfficeOrEpub()
            },
            modifier = Modifier.testTag("create_menu_import_office_epub")
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NewNotebookCreatorDialog(
    isWhiteboard: Boolean,
    language: AppLanguage,
    subjects: List<StudySubject> = emptyList(),
    initialSubjectId: String? = null,
    onSelectTargetSubject: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirm: (title: String, template: NotebookPaperTemplate, color: NotebookPaperColor, pageCount: Int) -> Unit
) {
    val isAr = language == AppLanguage.AR
    val defaultTitle = if (isWhiteboard) {
        if (isAr) "سبورة جديدة" else "New Whiteboard"
    } else {
        if (isAr) "دفتر ملاحظات جديد" else "New Notebook"
    }
    var title by rememberSaveable { mutableStateOf(defaultTitle) }
    var selectedTemplate by rememberSaveable {
        mutableStateOf(if (isWhiteboard) NotebookPaperTemplate.BLANK else NotebookPaperTemplate.RULED)
    }
    var selectedPaperColor by rememberSaveable {
        mutableStateOf(if (isWhiteboard) NotebookPaperColor.WHITE else NotebookPaperColor.WARM_CREAM)
    }
    var pageCount by rememberSaveable { mutableIntStateOf(if (isWhiteboard) 1 else 6) }
    var selectedTargetSubjectId by rememberSaveable(initialSubjectId) {
        mutableStateOf(initialSubjectId?.takeIf { it.isNotBlank() } ?: UNFILED_SUBJECT_ID)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(ScholarRadius.xl),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .padding(ScholarSpacing.sm)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isWhiteboard) {
                            if (isAr) "إعداد سبورة جديدة" else "New Whiteboard"
                        } else {
                            if (isAr) "تصميم دفتر ملاحظات جديد" else "Create Custom Notebook"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(ScholarSizes.minTouchTarget)
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = if (isAr) "إغلاق" else "Close"
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(if (isAr) "اسم الدفتر أو السبورة" else "Document Title") },
                    singleLine = true,
                    shape = RoundedCornerShape(ScholarRadius.md),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("notebook_title_input")
                )

                Text(
                    text = if (isAr) "نمط الصفحة (Template)" else "Page Template",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NotebookPaperTemplate.entries.forEach { template ->
                        val isSel = selectedTemplate == template
                        FilterChip(
                            selected = isSel,
                            onClick = { selectedTemplate = template },
                            label = {
                                Text(if (isAr) template.titleAr else template.titleEn)
                            },
                            leadingIcon = if (isSel) {
                                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            modifier = Modifier
                                .heightIn(min = ScholarSizes.minTouchTarget)
                                .testTag("template_${template.name}")
                        )
                    }
                }

                Text(
                    text = if (isAr) "لون الورق" else "Paper Color",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NotebookPaperColor.entries.forEach { paper ->
                        val isSel = selectedPaperColor == paper
                        val dotColor = Color(paper.bgColorInt)
                        Surface(
                            onClick = { selectedPaperColor = paper },
                            shape = RoundedCornerShape(ScholarRadius.md),
                            color = if (isSel) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                width = if (isSel) 2.dp else 1.dp,
                                color = if (isSel) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .heightIn(min = ScholarSizes.minTouchTarget)
                                .testTag("paper_color_${paper.name}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                                Text(
                                    text = if (isAr) paper.titleAr else paper.titleEn,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                if (!isWhiteboard) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (isAr) "عدد الصفحات المبدئي" else "Initial Pages",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { if (pageCount > 1) pageCount-- },
                                enabled = pageCount > 1,
                                contentPadding = PaddingValues(0.dp),
                                modifier = Modifier.size(ScholarSizes.minTouchTarget)
                            ) {
                                Text("−", fontWeight = FontWeight.Bold)
                            }
                            Text(
                                text = "$pageCount",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            OutlinedButton(
                                onClick = { if (pageCount < 40) pageCount += 2 },
                                enabled = pageCount < 40,
                                contentPadding = PaddingValues(0.dp),
                                modifier = Modifier.size(ScholarSizes.minTouchTarget)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                if (onSelectTargetSubject != null && subjects.isNotEmpty()) {
                    SubjectDestinationChipSelector(
                        subjects = subjects,
                        selectedSubjectId = selectedTargetSubjectId,
                        language = language,
                        onSelectSubject = { selectedTargetSubjectId = it }
                    )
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
                        Text(if (isAr) "إلغاء" else "Cancel")
                    }
                    Button(
                        onClick = {
                            onSelectTargetSubject?.invoke(selectedTargetSubjectId)
                            onConfirm(
                                title.trim().ifBlank { defaultTitle },
                                selectedTemplate,
                                selectedPaperColor,
                                if (isWhiteboard) 1 else pageCount
                            )
                        },
                        shape = RoundedCornerShape(ScholarRadius.md),
                        modifier = Modifier
                            .weight(1.4f)
                            .heightIn(min = ScholarSizes.minTouchTarget)
                            .testTag("notebook_confirm_create_button")
                    ) {
                        Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isAr) "إنشاء وفتح الآن" else "Create & Open")
                    }
                }
            }
        }
    }
}

@Composable
fun QuickNoteSubjectDestinationDialog(
    subjects: List<StudySubject>,
    initialSubjectId: String,
    language: AppLanguage,
    onCreateSubjectClick: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirm: (targetSubjectId: String) -> Unit
) {
    val isAr = language == AppLanguage.AR
    var selectedSubjectId by rememberSaveable(initialSubjectId) {
        val valid = initialSubjectId == UNFILED_SUBJECT_ID || subjects.any { it.id == initialSubjectId }
        mutableStateOf(if (valid) initialSubjectId else UNFILED_SUBJECT_ID)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isAr) "اختر المادة للملاحظة السريعة" else "Choose Subject for Quick Note",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            SubjectDestinationChipSelector(
                subjects = subjects,
                selectedSubjectId = selectedSubjectId,
                language = language,
                onSelectSubject = { selectedSubjectId = it },
                onCreateSubjectClick = onCreateSubjectClick
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedSubjectId) },
                modifier = Modifier
                    .heightIn(min = ScholarSizes.minTouchTarget)
                    .testTag("quick_note_confirm_subject_button")
            ) {
                Text(if (isAr) "إنشاء وفتح" else "Create & Open")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
            ) {
                Text(if (isAr) "إلغاء" else "Cancel")
            }
        }
    )
}

@Composable
fun RenameDocumentDialog(
    initialTitle: String,
    language: AppLanguage,
    strings: StudyStrings,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val isAr = language == AppLanguage.AR
    var titleText by rememberSaveable(initialTitle) { mutableStateOf(initialTitle) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isAr) "إعادة تسمية المستند" else "Rename Document",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            OutlinedTextField(
                value = titleText,
                onValueChange = { titleText = it },
                label = { Text(if (isAr) "الاسم الجديد" else "New Title") },
                singleLine = true,
                shape = RoundedCornerShape(ScholarRadius.md),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("library_rename_doc_input")
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = titleText.trim()
                    if (trimmed.isNotBlank()) onConfirm(trimmed)
                },
                enabled = titleText.trim().isNotBlank(),
                modifier = Modifier
                    .heightIn(min = ScholarSizes.minTouchTarget)
                    .testTag("library_rename_doc_confirm")
            ) {
                Text(strings.save)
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
fun ConfirmPermanentDeleteDialog(
    documentTitle: String,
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
                text = if (isAr) "حذف نهائي؟" else "Delete Permanently?",
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.error
            )
        },
        text = {
            Text(
                text = if (isAr) {
                    "سيتم حذف «$documentTitle» وجميع شروحه وملحقاته المحلية نهائياً ولا يمكن التراجع عن ذلك."
                } else {
                    "\"$documentTitle\" and its local annotations/cache will be permanently removed and cannot be undone."
                },
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier
                    .heightIn(min = ScholarSizes.minTouchTarget)
                    .testTag("library_confirm_permanent_delete")
            ) {
                Text(if (isAr) "حذف نهائي" else "Delete")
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
fun ConfirmEmptyTrashDialog(
    trashedCount: Int,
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
                text = if (isAr) "إفراغ سلة المحذوفات؟" else "Empty Trash?",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = if (isAr) {
                    "سيتم حذف جميع الملفات الموجودة في السلة ($trashedCount ملف) بشكل نهائي وتحرير مساحتها."
                } else {
                    "All $trashedCount item(s) currently in Trash will be permanently deleted to free device storage."
                }
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier
                    .heightIn(min = ScholarSizes.minTouchTarget)
                    .testTag("library_confirm_empty_trash")
            ) {
                Text(if (isAr) "إفراغ السلة" else "Empty Trash")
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
