package com.example.ui.components.pdf

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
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
    contents: List<PdfPageAnnotation>, locked: Set<String>, onLock: (String) -> Unit,
    onReorder: (Int, Int) -> Unit, onRemove: (PdfPageAnnotation, Boolean) -> Unit, onDuplicate: (PdfPageAnnotation) -> Unit,
    hasSelection: Boolean, onVisibility: (String, Boolean) -> Unit, onSelect: (String) -> Unit,
    onCreate: (String) -> Unit, onRename: (PdfPageAnnotation, String) -> Unit,
    onMoveSelection: (String) -> Unit, onShowAll: () -> Unit, onDismiss: () -> Unit
) {
    var deleting by remember { mutableStateOf<PdfPageAnnotation?>(null) }
    deleting?.let { target ->
        KnowraAlert(onDismissRequest = { deleting = null }, title = { Text(target.anchoredText) },
            text = { Text(if (isAr) "حذف الطبقة وكل محتوياتها من الملف؟" else "Delete this layer and all its contents from the document?") },
            confirmButton = { TextButton(onClick = { onRemove(target, false); deleting = null }) { Text(if (isAr) "حذف" else "Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(if (isAr) "إلغاء" else "Cancel") } })
    }
    var showDefaults by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<PdfPageAnnotation?>(null) }
    fun validName() = name.trim().isNotEmpty() && name.length <= 60 &&
        customLayers.none { it.id != editing?.id && it.anchoredText.equals(name.trim(), true) }
    com.example.ui.components.DockPanel(onDismissRequest = onDismiss,
        title = { Text(if (isAr) "طبقات الملاحظات" else "Ink layers") },
        text = {
            Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isAr) "الطبقات" else "Layers", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    TextButton(onClick = { showDefaults = !showDefaults }) { Text(if (isAr) "الافتراضية" else "Defaults") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(activeLayer.isEmpty(), { onSelect("") })
                    Text(if (isAr) "تلقائي حسب الأداة" else "Automatic by tool", Modifier.weight(1f))
                    if (hasSelection) TextButton(onClick = { onMoveSelection("") }) { Text(if (isAr) "نقل" else "Move") }
                }
                if (showDefaults) PdfInkLayer.entries.forEach { layer ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (isAr) layer.ar else layer.en, Modifier.weight(1f))
                        Switch(layer.name !in hidden, { onVisibility(layer.name, it) }, modifier = Modifier.testTag("pdf_layer_${layer.name.lowercase()}"))
                    }
                }
                HorizontalDivider()
                Text(if (isAr) "طبقاتك الخاصة" else "Custom layers", style = MaterialTheme.typography.labelLarge)
                customLayers.forEachIndexed { index, layer ->
                    val frozen = layer.id in locked
                    val selected = layer.id == activeLayer
                    var menu by remember(layer.id) { mutableStateOf(false) }
                    val here = remember(contents, layer.id) { contents.filter { it.customLayerId == layer.id } }
                    Surface(shape = MaterialTheme.shapes.medium, color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Canvas(Modifier.padding(7.dp).size(48.dp,60.dp)) {
                                drawRect(Color.White)
                                here.forEach { mark ->
                                    val b = mark.boundingBox
                                    if (mark.isStickyNote || mark.isInlineImage) {
                                        drawRect(Color(mark.colorArgb), Offset(b.x*size.width,b.y*size.height),
                                            androidx.compose.ui.geometry.Size(b.width*size.width,b.height*size.height))
                                    } else {
                                        for (i in 1 until mark.points.size) {
                                            val a = mark.points[i-1]
                                            val p = mark.points[i]
                                            drawLine(Color(mark.colorArgb), Offset(a.x*size.width,a.y*size.height), Offset(p.x*size.width,p.y*size.height))
                                        }
                                    }
                                }
                            }
                            Column(Modifier.weight(1f).clickable(enabled = !frozen) { onSelect(layer.id) }.padding(vertical = 12.dp)) {
                                Text(layer.anchoredText, style = MaterialTheme.typography.titleSmall)
                                Text(if (isAr) "${here.size} عنصر" else "${here.size} items",
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (selected) Text(if (isAr) "نشطة" else "Active", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(onClick = { onLock(layer.id) }) {
                                Icon(if (frozen) Icons.Default.Lock else Icons.Default.LockOpen, if (isAr) "قفل الطبقة" else "Lock layer")
                            }
                            IconButton(onClick = { onVisibility(layer.id, layer.id in hidden) }) {
                                Icon(if (layer.id in hidden) Icons.Default.VisibilityOff else Icons.Default.Visibility, if (isAr) "إظهار الطبقة" else "Visibility")
                            }
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, if (isAr) "خيارات" else "Options") }
                                DropdownMenu(menu, { menu = false }) {
                                    DropdownMenuItem({ Text(if (isAr) "تسمية" else "Rename") }, { menu = false; editing = layer; name = layer.anchoredText }, enabled = !frozen)
                                    DropdownMenuItem({ Text(if (isAr) "للأمام" else "Bring forward") }, { menu = false; onReorder(index, index+1) }, enabled = !frozen && index < customLayers.lastIndex)
                                    DropdownMenuItem({ Text(if (isAr) "للخلف" else "Send backward") }, { menu = false; onReorder(index, index-1) }, enabled = !frozen && index > 0)
                                    DropdownMenuItem({ Text(if (isAr) "نسخ" else "Duplicate") }, { menu = false; onDuplicate(layer) })
                                    if (hasSelection) DropdownMenuItem({ Text(if (isAr) "نقل التحديد" else "Move selection") }, { menu = false; onMoveSelection(layer.id) }, enabled = !frozen)
                                    DropdownMenuItem({ Text(if (isAr) "دمج مع الافتراضية" else "Merge into default") }, { menu = false; onRemove(layer,true) }, enabled = !frozen)
                                    DropdownMenuItem({ Text(if (isAr) "حذف" else "Delete") }, { menu = false; deleting = layer }, enabled = !frozen)
                                }
                            }
                        }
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
