package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.uiLabel
import com.example.data.local.BackgroundTaskEntity
import com.example.data.local.BackgroundTaskStatus

@Composable
internal fun LibraryCommands(
    title: String, actions: List<Pair<String, () -> Unit>>, ar: Boolean, close: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    KnowraDialog(close, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(.94f).heightIn(max = 580.dp), shape = KnowraDialogShape) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(query, { query = it }, singleLine = true,
                    placeholder = { Text(if (ar) "ابحث عن أداة" else uiLabel("Search")) },
                    modifier = Modifier.fillMaxWidth().testTag("library_command_search"))
                val results = actions.filter { it.first.contains(query.trim(), ignoreCase = true) }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    if (results.isEmpty()) Text(if (ar) "لا توجد نتائج" else uiLabel("No results"))
                    results.forEach { (label, action) ->
                        KnowraMenuItem(text = { Text(label) }, onClick = { close(); action() })
                    }
                }
                TextButton(onClick = close) { Text(if (ar) "إغلاق" else uiLabel("Close")) }
            }
        }
    }
}

@Composable
internal fun LibraryProcessingDialog(
    title: String, tasks: List<BackgroundTaskEntity>, ar: Boolean,
    retry: (String) -> Unit, cancel: (String) -> Unit, close: () -> Unit
) {
    val visible = remember(tasks) {
        tasks.filter { it.isActive || it.status == BackgroundTaskStatus.FAILED || it.canResume || it.canRetry }
            .sortedWith(compareByDescending<BackgroundTaskEntity> { it.isActive }.thenByDescending { it.updatedAtMillis })
    }
    KnowraDialog(close, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(.94f).heightIn(max = 580.dp), shape = KnowraDialogShape) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                if (visible.isEmpty()) Text(if (ar) "لا توجد مهام جارية أو متعثرة" else com.example.core.uiLabel("No active or failed tasks"))
                LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(visible, key = { it.taskId }) { task ->
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text((if (ar) task.titleAr else task.titleEn).ifBlank { task.documentName.ifBlank { task.taskType } },
                                    style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (task.isActive) {
                                    if (task.currentStage.isNotBlank()) Text(task.currentStage, style = MaterialTheme.typography.bodySmall)
                                    if (task.progressFraction > 0f) LinearProgressIndicator(
                                        progress = { task.progressFraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                                    if (task.canCancel) TextButton(onClick = { cancel(task.taskId) }) {
                                        Text(if (ar) "إلغاء" else uiLabel("Cancel"))
                                    }
                                } else {
                                    Text(if (task.status == BackgroundTaskStatus.FAILED) {
                                        if (ar) "تعذّرت المعالجة" else uiLabel("Failed")
                                    } else if (ar) "متوقفة" else com.example.core.uiLabel("Paused"), color = MaterialTheme.colorScheme.error)
                                    if (task.canRetry || task.canResume) OutlinedButton(onClick = { retry(task.taskId) }) {
                                        Text(if (task.canResume) { if (ar) "استئناف" else uiLabel("Resume") }
                                            else if (ar) "إعادة المحاولة" else uiLabel("Retry"))
                                    }
                                }
                            }
                        }
                    }
                }
                TextButton(onClick = close) { Text(if (ar) "إغلاق" else uiLabel("Close")) }
            }
        }
    }
}
