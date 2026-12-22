package com.example.ui.screens.workspace

import androidx.compose.runtime.Composable
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.local.PdfFileEntity
import com.example.domain.ai.DocumentAiMemory
import com.example.domain.ai.GlobalAiMemoryConfig
import com.example.domain.pdf.NotebookPaperColor
import com.example.domain.pdf.NotebookPaperTemplate
import com.example.ui.components.AiMemorySheetDialog
import com.example.ui.components.NewNotebookCreatorDialog
import com.example.ui.components.RenamePdfDialog

/**
 * Centralized modal host for workspace secondary dialogs (rename, AI memory, notebook/whiteboard creators).
 * Keeps zero duplicated ViewModel state.
 */
@Composable
fun WorkspaceModalHost(
    strings: StudyStrings,
    language: AppLanguage,
    pdfToRename: PdfFileEntity?,
    showAiMemoryDialog: Boolean,
    showNotebookDialog: Boolean,
    showWhiteboardDialog: Boolean,
    selectedPdf: PdfFileEntity?,
    currentPageNumber: Int,
    globalAiMemory: GlobalAiMemoryConfig,
    activeDocumentAiMemory: DocumentAiMemory?,
    onDismissRename: () -> Unit,
    onConfirmRename: (PdfFileEntity, String) -> Unit,
    onDismissAiMemory: () -> Unit,
    onUpdateGlobalAiMemory: (GlobalAiMemoryConfig) -> Unit,
    onUpdateDocumentAiMemory: (String, Boolean) -> Unit,
    onAddDocumentMemoryNote: (String, String, Int?) -> Unit,
    onDeleteDocumentMemoryNote: (String) -> Unit,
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

    if (showAiMemoryDialog) {
        AiMemorySheetDialog(
            language = language,
            globalMemory = globalAiMemory,
            activePdfFileId = selectedPdf?.id,
            activePdfFileName = selectedPdf?.displayName,
            currentPdfPageNumber = currentPageNumber,
            documentMemory = activeDocumentAiMemory,
            onUpdateGlobalMemory = onUpdateGlobalAiMemory,
            onUpdateDocumentMemory = onUpdateDocumentAiMemory,
            onAddDocumentNote = onAddDocumentMemoryNote,
            onDeleteDocumentNote = onDeleteDocumentMemoryNote,
            onDismiss = onDismissAiMemory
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
