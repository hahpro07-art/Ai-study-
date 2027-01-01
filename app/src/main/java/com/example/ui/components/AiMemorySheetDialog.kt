package com.example.ui.components

import com.example.ui.components.KnowraAlert as AlertDialog
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.ReaderCopy
import com.example.core.readerCopy
import com.example.domain.ai.GlobalAiMemoryConfig

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiMemorySheetDialog(
    language: AppLanguage,
    globalMemory: GlobalAiMemoryConfig,
    onUpdateGlobalMemory: (GlobalAiMemoryConfig) -> Unit,
    onDismiss: () -> Unit,
    embedded: Boolean = false
) {
    val ar = language == AppLanguage.AR
    var enabled by remember { mutableStateOf(globalMemory.globalMemoryEnabled) }
    var draft by remember { mutableStateOf(globalMemory.globalInstructions) }
    val save = {
        onUpdateGlobalMemory(globalMemory.copy(
            globalInstructions = draft.trim(), globalMemoryEnabled = enabled,
            documentMemoryEnabled = false, sessionContextEnabled = false, customNotesEnabled = false
        ))
        if (!embedded) onDismiss()
    }
    val editor: @Composable () -> Unit = {
            Column(if (embedded) Modifier.fillMaxWidth() else Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .42f),
                    shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth().readerEntrance(Unit)) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(ReaderIcons.BrainCircuit, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text(readerCopy(ReaderCopy.EXPLANATION_INSTRUCTIONS, language), fontWeight = FontWeight.Bold)
                            Text(if (ar) "تطبيق تعليماتي على كل المواد" else com.example.core.uiLabel("Use my instructions across subjects"),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(enabled, { enabled = it })
                    }
                }
                OutlinedTextField(
                    value = draft, onValueChange = { draft = it }, modifier = Modifier.fillMaxWidth(),
                    minLines = 3, maxLines = 7, shape = RoundedCornerShape(18.dp),
                    label = { Text(readerCopy(ReaderCopy.EXPLANATION_INSTRUCTIONS, language)) }
                )
                val suggestions = if (ar) listOf("اشرح خطوة بخطوة", "أعطني مثالًا عمليًا", "اختبرني بعد الشرح", "اكتب المصطلحات بالإنجليزية", "لخّص بنقاط")
                    else listOf("Explain step by step", "Give a practical example", "Quiz me afterwards", "Use English terms", "Summarize in bullets").map { com.example.core.uiLabel(it, language) }
                Text(if (ar) "اقتراحات سريعة" else com.example.core.uiLabel("Quick suggestions"), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    suggestions.forEach { hint ->
                        val chosen = hint in draft.lines()
                        FilterChip(shape = RoundedCornerShape(18.dp), selected = chosen, onClick = {
                            draft = if (chosen) draft.lines().filterNot { it == hint }.joinToString("\n")
                                else listOf(draft.trimEnd(), hint).filter { it.isNotEmpty() }.joinToString("\n")
                            if (!chosen) enabled = true
                        }, label = { Text(hint) })
                    }
                }
                TextButton(onClick = { draft = "" }, enabled = draft.isNotEmpty()) {
                    Text(if (ar) "مسح" else com.example.core.uiLabel("Clear"))
                }
            }
    }
    if (embedded) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(com.example.core.settingsLabels(language).memory, style = MaterialTheme.typography.titleLarge)
            editor()
            Button(onClick = save, modifier = Modifier.fillMaxWidth()) { Text(if (ar) "حفظ" else com.example.core.uiLabel("Save")) }
        }
    } else AlertDialog(
        containerColor = readerSurface, tonalElevation = 0.dp, shape = RoundedCornerShape(26.dp),
        onDismissRequest = onDismiss,
        title = { Text(com.example.core.settingsLabels(language).memory) },
        text = editor,
        confirmButton = { Button(onClick = save, modifier = Modifier.fillMaxWidth()) { Text(if (ar) "حفظ" else com.example.core.uiLabel("Save")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (ar) "إلغاء" else com.example.core.uiLabel("Cancel")) } }
    )
}
