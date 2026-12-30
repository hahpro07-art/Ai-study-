package com.example.ui.components.materials

import com.example.ui.components.KnowraDialog as Dialog
import com.example.ui.components.KnowraAlert as AlertDialog
import androidx.compose.foundation.layout.widthIn
import com.example.ui.components.ReaderIcons
import com.example.ui.components.DialogBadge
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
import androidx.compose.material3.Button
import com.example.ui.components.KnowraMenu as DropdownMenu
import com.example.ui.components.KnowraMenuItem as DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.Role
import com.example.ui.components.readerEntrance
import com.example.domain.pdf.NotebookPdfGenerator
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
    OPENED,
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
                Text(
                        text = if (isAr) "ملاحظة سريعة" else com.example.core.uiLabel("Quick Note"),
                        fontWeight = FontWeight.SemiBold
                    )
            },
            leadingIcon = {
                Icon(com.example.ui.components.ReaderIcons.FilePenLine, contentDescription = null)
            },
            onClick = {
                onDismiss()
                onCreateQuickNote()
            },
            modifier = Modifier.testTag("create_menu_quick_note")
        )
        DropdownMenuItem(
            text = {
                Text(
                        text = if (isAr) "سبورة جديدة" else com.example.core.uiLabel("Whiteboard"),
                        fontWeight = FontWeight.SemiBold
                    )
            },
            leadingIcon = {
                Icon(com.example.ui.components.ReaderIcons.Presentation, contentDescription = null)
            },
            onClick = {
                onDismiss()
                onCreateWhiteboard()
            },
            modifier = Modifier.testTag("create_menu_whiteboard")
        )
        DropdownMenuItem(
            text = {
                Text(
                        text = if (isAr) "دفتر ملاحظات جديد" else com.example.core.uiLabel("New Notebook"),
                        fontWeight = FontWeight.SemiBold
                    )
            },
            leadingIcon = {
                Icon(com.example.ui.components.ReaderIcons.NotebookPen, contentDescription = null)
            },
            onClick = {
                onDismiss()
                onCreateNotebook()
            },
            modifier = Modifier.testTag("create_menu_notebook")
        )
        if (onCreateFolder != null) {
            HorizontalDivider(Modifier.padding(horizontal = 15.dp, vertical = 4.dp))
            DropdownMenuItem(
                text = {
                    Text(
                        text = if (isAr) "مجلد مادة جديد" else com.example.core.uiLabel("New Subject Folder"),
                        fontWeight = FontWeight.Medium
                    )
                },
                leadingIcon = { Icon(com.example.ui.components.ReaderIcons.FolderPlus, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onCreateFolder()
                },
                modifier = Modifier.testTag("create_menu_folder")
            )
        }
        HorizontalDivider(modifier = Modifier.padding(horizontal = 15.dp, vertical = 4.dp))
        DropdownMenuItem(
            text = {
                Text(
                    text = if (isAr) "استيراد صور كـ PDF" else com.example.core.uiLabel("Import Images as PDF"),
                    fontWeight = FontWeight.Medium
                )
            },
            leadingIcon = { Icon(com.example.ui.components.ReaderIcons.Image, contentDescription = null) },
            onClick = {
                onDismiss()
                onImportImages()
            },
            modifier = Modifier.testTag("create_menu_import_images")
        )
        DropdownMenuItem(
            text = {
                Text(
                    text = if (isAr) "استيراد ملف PDF" else com.example.core.uiLabel("Import PDF Document"),
                    fontWeight = FontWeight.Medium
                )
            },
            leadingIcon = {
                Icon(com.example.ui.components.ReaderIcons.FileDown, contentDescription = null)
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
                    Text(if (isAr) "استيراد مستند أو كتاب" else com.example.core.uiLabel("Import Office or EPUB"),
                        fontWeight = FontWeight.Medium)
                    Text("DOCX · PPTX · XLSX · EPUB · TXT", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            leadingIcon = {
                Icon(com.example.ui.components.ReaderIcons.FileInput, contentDescription = null)
            },
            onClick = {
                onDismiss()
                onImportOfficeOrEpub()
            },
            modifier = Modifier.testTag("create_menu_import_office_epub")
        )
    }
}

@Composable
private fun PaperSample(template: NotebookPaperTemplate, paper: NotebookPaperColor,
    board: Boolean, modifier: Modifier, chosen: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.aspectRatio(NotebookPdfGenerator.paperAspect(board)),
        shape = RoundedCornerShape(8.dp), color = Color(paper.bgColorInt),
        border = BorderStroke(if (chosen) 2.dp else 1.dp,
            if (chosen) scheme.primary else scheme.outlineVariant),
        shadowElevation = 1.dp
    ) {
        Canvas(Modifier.fillMaxWidth()) {
            NotebookPdfGenerator.drawPreview(drawContext.canvas.nativeCanvas, size.width, board, template, paper)
        }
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
        if (isAr) "سبورة جديدة" else com.example.core.uiLabel("New Whiteboard")
    } else {
        if (isAr) "دفتر ملاحظات جديد" else com.example.core.uiLabel("New Notebook")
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
            shape = com.example.ui.components.KnowraDialogShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 0.dp,
            modifier = Modifier
                .widthIn(max = 740.dp).fillMaxWidth(0.96f)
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
                    DialogBadge(if (isWhiteboard) ReaderIcons.Presentation else ReaderIcons.NotebookPen)
                    Text(
                        modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                        text = if (isWhiteboard) {
                            if (isAr) "سبورة جديدة" else com.example.core.uiLabel("New Whiteboard")
                        } else {
                            if (isAr) "دفتر جديد" else com.example.core.uiLabel("New notebook")
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(ScholarSizes.minTouchTarget)
                    ) {
                        Icon(
                            ReaderIcons.X,
                            contentDescription = if (isAr) "إغلاق" else com.example.core.uiLabel("Close")
                        )
                    }
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    PaperSample(selectedTemplate, selectedPaperColor, isWhiteboard,
                        Modifier.fillMaxWidth(if (isWhiteboard) .34f else .26f)
                            .readerEntrance(selectedTemplate to selectedPaperColor).testTag("notebook_live_preview"))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = title, onValueChange = { title = it },
                            label = { Text(if (isAr) "اسم المستند" else com.example.core.uiLabel("Document title")) },
                            singleLine = true, shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().testTag("notebook_title_input"))
                        val format = if (isWhiteboard) "1280 × 820" else "A4"
                        val pattern = if (isAr) selectedTemplate.titleAr else com.example.core.uiLabel(selectedTemplate.titleEn)
                        Text("$format  ·  $pattern", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                androidx.compose.material3.HorizontalDivider()
                Text(if (isAr) "نمط الصفحة" else com.example.core.uiLabel("Page template"), style = MaterialTheme.typography.titleSmall)
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val cell = ((maxWidth - 36.dp) / 4).coerceIn(112.dp, 156.dp)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        NotebookPaperTemplate.entries.forEach { template ->
                            val chosen = template == selectedTemplate
                            Column(Modifier.width(cell).clip(RoundedCornerShape(12.dp))
                                .selectable(chosen, role = Role.RadioButton) { selectedTemplate = template }
                                .testTag("template_${template.name}").padding(4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                PaperSample(template, selectedPaperColor, isWhiteboard, Modifier.fillMaxWidth(), chosen)
                                Text(if (isAr) template.titleAr else com.example.core.uiLabel(template.titleEn),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (chosen) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal)
                            }
                        }
                    }
                }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val paperName = if (isAr) selectedPaperColor.titleAr else com.example.core.uiLabel(selectedPaperColor.titleEn)
                    Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                        Text(if (isAr) "لون الورق  ·  $paperName" else "${com.example.core.uiLabel("Paper")}  ·  $paperName",
                            style = MaterialTheme.typography.labelLarge)
                    }
                    NotebookPaperColor.entries.forEach { paper ->
                        val chosen = paper == selectedPaperColor
                        Box(Modifier.size(48.dp).clip(CircleShape)
                            .selectable(chosen, role = Role.RadioButton) { selectedPaperColor = paper }
                            .testTag("paper_color_${paper.name}"), contentAlignment = Alignment.Center) {
                            Surface(shape = CircleShape, color = Color(paper.bgColorInt), modifier = Modifier.size(34.dp),
                                border = BorderStroke(if (chosen) 2.dp else 1.dp,
                                    if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(ReaderIcons.Check, if (isAr) paper.titleAr else com.example.core.uiLabel(paper.titleEn),
                                        Modifier.size(18.dp), tint = when {
                                            !chosen -> Color.Transparent
                                            paper == NotebookPaperColor.SOFT_DARK -> Color.White
                                            else -> Color.Black
                                        })
                                }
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
                            modifier = Modifier.weight(1f),
                            text = if (isAr) "عدد الصفحات" else com.example.core.uiLabel("Pages"),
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
                                onClick = { if (pageCount < 40) pageCount++ },
                                enabled = pageCount < 40,
                                contentPadding = PaddingValues(0.dp),
                                modifier = Modifier.size(ScholarSizes.minTouchTarget)
                            ) {
                                Icon(ReaderIcons.Plus, contentDescription = null, modifier = Modifier.size(18.dp))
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
                        Text(if (isAr) "إلغاء" else com.example.core.uiLabel("Cancel"))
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
                        Icon(if (isWhiteboard) ReaderIcons.Presentation else ReaderIcons.NotebookPen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isAr) "إنشاء وفتح الآن" else com.example.core.uiLabel("Create & Open"))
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
        icon = { DialogBadge(ReaderIcons.FilePenLine) },
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isAr) "اختر المادة للملاحظة السريعة" else com.example.core.uiLabel("Choose Subject for Quick Note"),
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
                Text(if (isAr) "إنشاء وفتح" else com.example.core.uiLabel("Create & Open"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
            ) {
                Text(if (isAr) "إلغاء" else com.example.core.uiLabel("Cancel"))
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
        icon = { DialogBadge(ReaderIcons.PencilLine) },
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isAr) "إعادة تسمية المستند" else com.example.core.uiLabel("Rename Document"),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            OutlinedTextField(
                leadingIcon = { Icon(ReaderIcons.FilePenLine, null) },
                supportingText = { Text(initialTitle, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                value = titleText,
                onValueChange = { titleText = it },
                label = { Text(if (isAr) "الاسم الجديد" else com.example.core.uiLabel("New Title")) },
                singleLine = true,
                shape = RoundedCornerShape(ScholarRadius.md),
                modifier = Modifier
                    .fillMaxWidth()
                    .readerEntrance(initialTitle).testTag("library_rename_doc_input")
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = titleText.trim()
                    if (trimmed.isNotBlank()) onConfirm(trimmed)
                },
                enabled = titleText.trim().isNotBlank() && titleText.trim() != initialTitle.trim(),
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
                text = if (isAr) "حذف نهائي؟" else "${com.example.core.uiLabel("Delete Permanently")}?",
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.error
            )
        },
        text = {
            Text(
                text = if (isAr) {
                    "سيتم حذف «$documentTitle» وجميع شروحه وملحقاته المحلية نهائياً ولا يمكن التراجع عن ذلك."
                } else {
                    "\"$documentTitle\" ${com.example.core.uiLabel("and its local annotations/cache will be permanently removed and cannot be undone")}."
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
                Text(if (isAr) "حذف نهائي" else com.example.core.uiLabel("Delete"))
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
                text = if (isAr) "إفراغ سلة المحذوفات؟" else "${com.example.core.uiLabel("Empty Trash")}?",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = if (isAr) {
                    "سيتم حذف جميع الملفات الموجودة في السلة ($trashedCount ملف) بشكل نهائي وتحرير مساحتها."
                } else {
                    "${com.example.core.uiLabel("All")} $trashedCount ${com.example.core.uiLabel("item(s) currently in Trash will be permanently deleted to free device storage")}."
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
                Text(if (isAr) "إفراغ السلة" else com.example.core.uiLabel("Empty Trash"))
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
