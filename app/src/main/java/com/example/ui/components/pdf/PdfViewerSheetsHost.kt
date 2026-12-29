package com.example.ui.components.pdf

import com.example.ui.components.KnowraAlert as AlertDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.domain.pdf.HandwritingToolSettings
import com.example.domain.pdf.NormalizedStrokePoint
import com.example.domain.pdf.PdfAnnotationTool
import com.example.domain.pdf.PdfPageAnnotation
import com.example.ui.components.AddPagesToKnowledgeBaseDialog
import com.example.ui.components.HandwritingToolSettingsDialog
import com.example.ui.components.PdfAnnotationEditorDialog
import com.example.ui.components.PdfCreateStickyNoteDialog
import com.example.ui.components.PdfInDocumentSearchDialog
import com.example.ui.components.PdfLiveDrawingState

/**
 * Centralized host for secondary PDF dialogs and confirmation sheets.
 * Includes a safety confirmation before clearing all annotations on a page.
 */
@Composable
fun PdfViewerSheetsHost(
    selectedFile: PdfFileEntity?,
    currentPageNumber: Int,
    totalPages: Int,
    language: AppLanguage,
    allDocumentPages: List<PdfPageEntity>,
    fileAnnotations: List<PdfPageAnnotation>,
    activeToolColorArgb: Long,
    handwritingSettings: HandwritingToolSettings,
    missingKnowledgeBasePages: List<Int>,
    liveDrawingState: PdfLiveDrawingState,
    showSnippetDialog: Boolean,
    selectedTextSnippet: String,
    onSnippetChange: (String) -> Unit,
    onDismissSnippetDialog: () -> Unit,
    onConfirmExplainSnippet: (String) -> Unit,
    showAddToKbDialog: Boolean,
    onDismissAddToKbDialog: () -> Unit,
    onAddPagesToKnowledgeBase: ((List<Int>, Boolean) -> Unit)?,
    showAddTextNoteDialog: Boolean,
    textAnnotationPage: Int = currentPageNumber,
    textAnnotationAnchor: NormalizedStrokePoint? = null,
    textNoteDraft: String,
    onTextNoteDraftChange: (String) -> Unit,
    onDismissAddTextNoteDialog: () -> Unit,
    onAddAnnotation: (PdfPageAnnotation) -> Unit,
    onUpdateAnnotation: (PdfPageAnnotation) -> Unit,
    onDeleteAnnotations: (List<PdfPageAnnotation>) -> Unit,
    showStylusSettingsDialog: Boolean,
    onUpdateHandwritingSettings: (HandwritingToolSettings) -> Unit,
    onDismissStylusSettingsDialog: () -> Unit,
    editingAnnotation: PdfPageAnnotation?,
    onDismissEditingAnnotation: () -> Unit,
    pendingStickyNoteAnchor: Triple<Int, NormalizedStrokePoint, String>?,
    onDismissStickyNoteDialog: () -> Unit,
    showInDocSearchDialog: Boolean,
    inDocSearchInitialQuery: String,
    onSelectPage: (Int) -> Unit,
    onDismissInDocSearchDialog: () -> Unit,
    showClearPageConfirmDialog: Boolean,
    onDismissClearPageConfirmDialog: () -> Unit,
    onConfirmClearPageAnnotations: () -> Unit,
    onShowToast: (String) -> Unit
) {
    val isAr = language == AppLanguage.AR

    if (showClearPageConfirmDialog && selectedFile != null) {
        val countOnPage = fileAnnotations.count { it.pageNumber == currentPageNumber }
        AlertDialog(
            onDismissRequest = onDismissClearPageConfirmDialog,
            title = {
                Text(
                    if (isAr) "مسح شروح الصفحة $currentPageNumber؟"
                    else "Clear page $currentPageNumber annotations?"
                )
            },
            text = {
                Text(
                    text = if (isAr) {
                        if (countOnPage > 0) "سيتم مسح $countOnPage شرح أو ملاحظة على هذه الصفحة. يمكنك استخدام التراجع بعد المسح."
                        else "لا توجد شروح محفوظة على هذه الصفحة حالياً."
                    } else {
                        if (countOnPage > 0) "This will remove $countOnPage annotation(s) on this page. You can undo afterward."
                        else "There are no saved annotations on this page."
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDismissClearPageConfirmDialog()
                        onConfirmClearPageAnnotations()
                    },
                    enabled = countOnPage > 0,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_clear_page_annotations_button")
                ) {
                    Text(if (isAr) "مسح الصفحة" else "Clear Page")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = onDismissClearPageConfirmDialog) {
                    Text(if (isAr) "إلغاء" else "Cancel")
                }
            }
        )
    }

    if (showSnippetDialog) {
        AlertDialog(
            onDismissRequest = onDismissSnippetDialog,
            title = {
                Text(
                    if (isAr) "شرح جزء محدد من الصفحة $currentPageNumber"
                    else "Explain a snippet from page $currentPageNumber"
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isAr) {
                            "اكتب أو الصق الجملة أو المعادلة أو المفهوم الذي تريد شرحه بالتفصيل:"
                        } else {
                            "Type or paste the sentence, equation, or concept you want explained in detail:"
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = selectedTextSnippet,
                        onValueChange = onSnippetChange,
                        placeholder = {
                            Text(if (isAr) "مثال: القانون الثاني لنيوتن أو الفقرة الثانية..." else "e.g., Newton's second law or paragraph 2...")
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 100.dp)
                            .testTag("snippet_input_field")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = selectedTextSnippet.trim()
                        if (clean.isNotEmpty()) {
                            onConfirmExplainSnippet(clean)
                        }
                    },
                    enabled = selectedTextSnippet.isNotBlank(),
                    modifier = Modifier.testTag("confirm_explain_snippet_button")
                ) {
                    Text(if (isAr) "اطلب الشرح الآن" else "Explain Now")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = onDismissSnippetDialog) {
                    Text(if (isAr) "إلغاء" else "Cancel")
                }
            }
        )
    }

    if (showAddToKbDialog && selectedFile != null && onAddPagesToKnowledgeBase != null) {
        AddPagesToKnowledgeBaseDialog(
            documentName = selectedFile.displayName,
            currentPageNumber = currentPageNumber,
            totalPages = totalPages,
            missingPages = missingKnowledgeBasePages,
            isAr = isAr,
            onDismiss = onDismissAddToKbDialog,
            onConfirm = { pages, generateExplanation ->
                onDismissAddToKbDialog()
                onAddPagesToKnowledgeBase(pages, generateExplanation)
            }
        )
    }

    if (showAddTextNoteDialog && selectedFile != null) {
        AlertDialog(
            onDismissRequest = onDismissAddTextNoteDialog,
            title = {
                Text(
                    if (isAr) "إضافة ملاحظة نصية على الصفحة $currentPageNumber"
                    else "Add Text Note on Page $currentPageNumber"
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isAr) {
                            "ستُحفظ الملاحظة مباشرة على الصفحة ويمكن مسحها أو تحريكها بالتحديد الحر (Lasso) وتضمينها عند التصدير."
                        } else {
                            "Saved directly on the page. Movable via Lasso, erasable, and included in PDF export."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = textNoteDraft,
                        onValueChange = onTextNoteDraftChange,
                        placeholder = {
                            Text(if (isAr) "اكتب ملاحظتك الدراسية هنا..." else "Type your study note...")
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 96.dp)
                            .testTag("pdf_text_note_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = textNoteDraft.trim()
                        if (clean.isNotEmpty()) {
                            val existingNotesOnPage = fileAnnotations.count {
                                it.pageNumber == textAnnotationPage && it.textOverlay.isNotBlank()
                            }
                            val anchorY = (0.14f + (existingNotesOnPage % 6) * 0.12f).coerceIn(0.08f, 0.84f)
                            val anchorX = (0.10f + ((existingNotesOnPage / 6) % 2) * 0.38f).coerceIn(0.06f, 0.56f)
                            val noteAnn = PdfPageAnnotation(
                                subjectId = selectedFile.subjectId,
                                pdfFileId = selectedFile.id,
                                pageNumber = textAnnotationPage,
                                tool = PdfAnnotationTool.STANDARD_PEN,
                                colorArgb = activeToolColorArgb,
                                strokeWidthNormalized = 0.004f,
                                opacity = 1f,
                                pressureSensitive = false,
                                points = listOf(textAnnotationAnchor ?: NormalizedStrokePoint(anchorX, anchorY, 1f)),
                                textOverlay = clean
                            )
                            liveDrawingState.commitStrokeOptimistically(noteAnn)
                            onAddAnnotation(noteAnn)
                            onTextNoteDraftChange("")
                            onDismissAddTextNoteDialog()
                            onShowToast(if (isAr) "تمت إضافة الملاحظة النصية" else "Text note added")
                        }
                    },
                    enabled = textNoteDraft.isNotBlank(),
                    modifier = Modifier.testTag("confirm_add_text_note_button")
                ) {
                    Text(if (isAr) "إضافة على الصفحة" else "Add Note")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = onDismissAddTextNoteDialog) {
                    Text(if (isAr) "إلغاء" else "Cancel")
                }
            }
        )
    }

    if (showStylusSettingsDialog) {
        HandwritingToolSettingsDialog(
            settings = handwritingSettings,
            language = language,
            onUpdateSettings = onUpdateHandwritingSettings,
            onDismiss = onDismissStylusSettingsDialog
        )
    }

    if (editingAnnotation != null) {
        PdfAnnotationEditorDialog(
            annotation = editingAnnotation,
            language = language,
            onSave = { updated ->
                liveDrawingState.commitStrokeOptimistically(updated)
                onUpdateAnnotation(updated)
                onDismissEditingAnnotation()
            },
            onDelete = { toDelete ->
                liveDrawingState.recordOptimisticDeletes(toDelete.pageNumber, setOf(toDelete.id))
                onDeleteAnnotations(listOf(toDelete))
                onDismissEditingAnnotation()
            },
            onDismiss = onDismissEditingAnnotation
        )
    }

    if (pendingStickyNoteAnchor != null && selectedFile != null) {
        val (notePage, notePt, quotedText) = pendingStickyNoteAnchor
        PdfCreateStickyNoteDialog(
            pageNumber = notePage,
            anchoredQuote = quotedText,
            language = language,
            onConfirm = { title, body, colorArgb ->
                val stickyAnn = PdfPageAnnotation(
                    subjectId = selectedFile.subjectId,
                    pdfFileId = selectedFile.id,
                    pageNumber = notePage,
                    tool = PdfAnnotationTool.STANDARD_PEN,
                    colorArgb = colorArgb,
                    strokeWidthNormalized = 0.005f,
                    opacity = 1f,
                    pressureSensitive = false,
                    isStickyNote = true,
                    noteTitle = title,
                    textOverlay = body,
                    anchoredText = quotedText,
                    points = listOf(notePt)
                )
                liveDrawingState.commitStrokeOptimistically(stickyAnn)
                onAddAnnotation(stickyAnn)
                onDismissStickyNoteDialog()
                onShowToast(if (isAr) "تمت إضافة الملاحظة اللاصقة" else "Sticky note pinned")
            },
            onDismiss = onDismissStickyNoteDialog
        )
    }

    if (showInDocSearchDialog && selectedFile != null) {
        PdfInDocumentSearchDialog(
            initialQuery = inDocSearchInitialQuery,
            documentName = selectedFile.displayName,
            pages = allDocumentPages,
            language = language,
            onJumpToPage = onSelectPage,
            onDismiss = onDismissInDocSearchDialog
        )
    }
}
