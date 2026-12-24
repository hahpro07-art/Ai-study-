package com.example.ui.screens.workspace

import androidx.compose.runtime.Composable
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.local.PdfFileEntity
import com.example.domain.pdf.NotebookPaperColor
import com.example.domain.pdf.NotebookPaperTemplate
import com.example.ui.components.NewNotebookCreatorDialog
import com.example.ui.components.RenamePdfDialog

/**
 * Centralized modal host for workspace secondary dialogs (rename, notebook/whiteboard creators).
 * Keeps zero duplicated ViewModel state.
 */
@Composable
fun WorkspaceModalHost(
    strings: StudyStrings,
    language: AppLanguage,
    pdfToRename: PdfFileEntity?,
    showNotebookDialog: Boolean,
    showWhiteboardDialog: Boolean,
    onDismissRename: () -> Unit,
    onConfirmRename: (PdfFileEntity, String) -> Unit,
    onDismissNotebookDialog: () -> Unit,
    onConfirmNotebook: (String, NotebookPaperTemplate, NotebookPaperColor, Int) -> Unit,
    onDismissWhiteboardDialog: () -> Unit,
    onConfirmWhiteboard: (String, NotebookPaperTemplate, NotebookPaperColor) -> Unit
) {
    pdfToRename?.let { file ->
        RenamePdfDialog(
            strings = strings,
            currentName = file.displayName,
            onDismiss = onDismissRename,
            onConfirm = { newName -> onConfirmRename(file, newName) }
        )
    }

    if (showNotebookDialog) {
        NewNotebookCreatorDialog(
            isWhiteboard = false,
            language = language,
            onDismiss = onDismissNotebookDialog,
            onConfirm = { title, template, color, pageCount ->
                onConfirmNotebook(title, template, color, pageCount)
            }
        )
    }

    if (showWhiteboardDialog) {
        NewNotebookCreatorDialog(
            isWhiteboard = true,
            language = language,
            onDismiss = onDismissWhiteboardDialog,
            onConfirm = { title, template, color, _ ->
                onConfirmWhiteboard(title, template, color)
            }
        )
    }
}
