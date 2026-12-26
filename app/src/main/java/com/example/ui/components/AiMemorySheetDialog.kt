package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.domain.ai.GlobalAiMemoryConfig

@Composable
fun AiMemorySheetDialog(
    language: AppLanguage,
    globalMemory: GlobalAiMemoryConfig,
    onUpdateGlobalMemory: (GlobalAiMemoryConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val ar = language == AppLanguage.AR
    var enabled by remember { mutableStateOf(globalMemory.globalMemoryEnabled) }
    var draft by remember { mutableStateOf(globalMemory.globalInstructions) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (ar) "الذاكرة العامة" else "Global memory") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (ar) "استخدام التعليمات" else "Use instructions", Modifier.weight(1f))
                    Switch(enabled, { enabled = it })
                }
                OutlinedTextField(
                    value = draft, onValueChange = { draft = it },
                    minLines = 3, maxLines = 7,
                    label = { Text(if (ar) "تعليماتي للمعلّم" else "My instructions") }
                )
                TextButton(onClick = { draft = "" }, enabled = draft.isNotEmpty()) {
                    Text(if (ar) "مسح" else "Clear")
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onUpdateGlobalMemory(globalMemory.copy(
                    globalInstructions = draft.trim(), globalMemoryEnabled = enabled,
                    documentMemoryEnabled = false, sessionContextEnabled = false, customNotesEnabled = false
                ))
                onDismiss()
            }) { Text(if (ar) "حفظ" else "Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (ar) "إلغاء" else "Cancel") } }
    )
}
