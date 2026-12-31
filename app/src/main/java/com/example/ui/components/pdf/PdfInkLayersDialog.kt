package com.example.ui.components.pdf

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.pdf.PdfInkLayer
import com.example.domain.pdf.PdfPageAnnotation
import com.example.ui.components.KnowraAlert

@Composable
internal fun PdfInkLayersDialog(
    isAr: Boolean, customLayers: List<PdfPageAnnotation>, hidden: Set<String>, activeLayer: String,
    hasSelection: Boolean, onVisibility: (String, Boolean) -> Unit, onSelect: (String) -> Unit,
    onCreate: (String) -> Unit, onRename: (PdfPageAnnotation, String) -> Unit,
    onMoveSelection: (String) -> Unit, onShowAll: () -> Unit, onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<PdfPageAnnotation?>(null) }
    fun validName() = name.trim().isNotEmpty() && name.length <= 60 &&
        customLayers.none { it.id != editing?.id && it.anchoredText.equals(name.trim(), true) }
    KnowraAlert(onDismissRequest = onDismiss,
        title = { Text(if (isAr) "طبقات الملاحظات" else "Ink layers") },
        text = {
            Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (isAr) "الطبقات الافتراضية" else "Default categories", style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(activeLayer.isEmpty(), { onSelect("") })
                    Text(if (isAr) "تلقائي حسب الأداة" else "Automatic by tool", Modifier.weight(1f))
                    if (hasSelection) TextButton(onClick = { onMoveSelection("") }) { Text(if (isAr) "نقل" else "Move") }
                }
                PdfInkLayer.entries.forEach { layer ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (isAr) layer.ar else layer.en, Modifier.weight(1f))
                        Switch(layer.name !in hidden, { onVisibility(layer.name, it) }, modifier = Modifier.testTag("pdf_layer_${layer.name.lowercase()}"))
                    }
                }
                HorizontalDivider()
                Text(if (isAr) "طبقاتك الخاصة" else "Custom layers", style = MaterialTheme.typography.labelLarge)
                customLayers.forEach { layer ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(activeLayer == layer.id, { onSelect(layer.id) })
                        Text(layer.anchoredText, Modifier.weight(1f))
                        Switch(layer.id !in hidden, { onVisibility(layer.id, it) })
                        TextButton(onClick = { editing = layer; name = layer.anchoredText }) { Text(if (isAr) "اسم" else "Name") }
                        if (hasSelection) TextButton(onClick = { onMoveSelection(layer.id) }) { Text(if (isAr) "نقل" else "Move") }
                    }
                }
                OutlinedTextField(name, { name = it.take(60) }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("new_ink_layer_name"),
                    label = { Text(if (isAr) "اسم الطبقة" else "Layer name") })
                Button(onClick = {
                    val previous = editing
                    if (previous == null) onCreate(name) else onRename(previous, name)
                    name = ""; editing = null
                }, enabled = validName(), modifier = Modifier.fillMaxWidth()) {
                    Text(if (editing == null) { if (isAr) "إنشاء طبقة" else "Create layer" } else { if (isAr) "حفظ الاسم" else "Rename layer" })
                }
                Text(if (isAr) "الملاحظات الجديدة تذهب إلى الطبقة النشطة. الإخفاء لا يحذف المحتوى؛ التصدير يتضمن جميع الطبقات."
                    else "New annotations go to the active layer. Hiding never deletes ink; export includes all layers.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(if (isAr) "تم" else "Done") } },
        dismissButton = { TextButton(onClick = onShowAll) { Text(if (isAr) "إظهار الكل" else "Show all") } })
}
