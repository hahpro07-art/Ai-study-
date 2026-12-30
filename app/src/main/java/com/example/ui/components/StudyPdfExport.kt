package com.example.ui.components

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.domain.pdf.StudyTextPdf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Retain only the chosen item across picker rotation, never a screen, Activity or full conversation.
internal class StudyExportModel : ViewModel() {
    var pending: (suspend () -> StudyTextPdf)? by mutableStateOf(null)
    var writing by mutableStateOf(false)
        private set

    fun save(context: Context, uri: Uri?, ar: Boolean) {
        val selected = pending
        pending = null
        if (uri == null) return
        if (selected == null) {
            exportError(context, ar)
            return
        }
        writing = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val item = selected()
                    check(item.body.isNotBlank())
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { item.write(it) }
                }
                Toast.makeText(context, if (ar) "تم حفظ ملف PDF" else com.example.core.uiLabel("PDF saved"), Toast.LENGTH_SHORT).show()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                exportError(context, ar)
            } finally {
                writing = false
            }
        }
    }
}

private fun exportError(context: Context, ar: Boolean) {
    Toast.makeText(context, if (ar) "تعذر حفظ الملف. حاول مجددًا." else "${com.example.core.uiLabel("Could not save PDF. Try again")}.", Toast.LENGTH_LONG).show()
}

internal class StudyExportAction(val enabled: Boolean, val launch: (suspend () -> StudyTextPdf) -> Unit)

@Composable
internal fun rememberStudyExport(kind: String, ar: Boolean, title: String = ""): StudyExportAction {
    val context = LocalContext.current.applicationContext
    val model: StudyExportModel = viewModel(key = "study-export-$kind")
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) {
        model.save(context, it, ar)
    }
    return StudyExportAction(model.pending == null && !model.writing) { selected ->
        if (model.pending == null && !model.writing) {
            model.pending = selected
            try {
                val name = title.filter { it.isLetterOrDigit() || it in " -_" }.trim().take(48)
                val prefix = if (name.isBlank()) kind else "$kind-$name"
                picker.launch("Knowra-$prefix-" + System.currentTimeMillis() + ".pdf")
            } catch (_: android.content.ActivityNotFoundException) {
                model.pending = null
                exportError(context, ar)
            }
        }
    }
}
