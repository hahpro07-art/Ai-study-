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
    var pinned by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    val blue = Color(0xff087afa)
    com.example.ui.components.DockPanel(onDismissRequest = onDismiss, pinned = pinned && !naming, maxWidth = 408.dp,
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconToggleButton(pinned, { pinned = it }) {
                    Icon(Icons.Default.PushPin, if (isAr) "تثبيت" else "Pin",
                        tint = if (pinned) blue else MaterialTheme.colorScheme.onSurface)
                }
                Text(if (isAr) "الطبقات" else "Layers", Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                IconButton({ showDefaults = !showDefaults }) {
                    Icon(Icons.Default.Edit, if (isAr) "تعديل الطبقات الافتراضية" else "Edit defaults")
                }
                IconButton({ name = ""; editing = null; naming = true }) {
                    Icon(Icons.Default.Add, if (isAr) "إضافة طبقة" else "Add layer")
                }
            }
        },
        text = {
            Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HorizontalDivider()
                if (naming) {
                    OutlinedTextField(name, { name = it.take(60) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("new_ink_layer_name"),
                        label = { Text(if (isAr) "اسم الطبقة" else "Layer name") })
                    Row {
                        TextButton({ naming = false }) { Text(if (isAr) "إلغاء" else "Cancel") }
                        Button({
                            val target = editing
                            if (target == null) onCreate(name.trim()) else onRename(target, name.trim())
                            naming = false
                        }, enabled = validName()) { Text(if (isAr) "حفظ" else "Save") }
                    }
                }
                val base = activeLayer.isEmpty()
                Surface(onClick = { onSelect("") }, shape = MaterialTheme.shapes.medium,
                    color = if (base) blue else MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = if (base) Color.White else MaterialTheme.colorScheme.onSurface) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        LayerPreview(contents.filter { it.customLayerId.isEmpty() })
                        Text(if (isAr) "الطبقة الأساسية" else "Base layer", Modifier.weight(1f))
                        Icon(Icons.Default.Home, null)
                        if (hasSelection) IconButton({ onMoveSelection("") }) {
                            Icon(Icons.Default.DriveFileMove, if (isAr) "نقل التحديد" else "Move selection")
                        }
                        IconButton({ showDefaults = !showDefaults }) {
                            Icon(Icons.Default.MoreHoriz, if (isAr) "الطبقات الافتراضية" else "Defaults")
                        }
                    }
                }
                if (showDefaults) PdfInkLayer.entries.forEach { layer ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (isAr) layer.ar else layer.en, Modifier.weight(1f))
                        Switch(layer.name !in hidden, { onVisibility(layer.name, it) }, modifier = Modifier.testTag("pdf_layer_${layer.name.lowercase()}"))
                    }
                }
                customLayers.forEachIndexed { index, layer ->
                    val frozen = layer.id in locked
                    val selected = layer.id == activeLayer
                    var menu by remember(layer.id) { mutableStateOf(false) }
                    val here = remember(contents, layer.id) { contents.filter { it.customLayerId == layer.id } }
                    Surface(shape = MaterialTheme.shapes.medium,
                        color = if (selected) blue else MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = if (selected) Color.White else MaterialTheme.colorScheme.onSurface) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).clickable(enabled = !frozen) { onSelect(layer.id) },
                                verticalAlignment = Alignment.CenterVertically) {
                                LayerPreview(here)
                                Text(layer.anchoredText, style = MaterialTheme.typography.titleSmall, maxLines = 2,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { onLock(layer.id) }) {
                                Icon(if (frozen) Icons.Default.Lock else Icons.Default.LockOpen, if (isAr) "قفل الطبقة" else "Lock layer")
                            }
                            IconButton(onClick = { onVisibility(layer.id, layer.id in hidden) }) {
                                Icon(if (layer.id in hidden) Icons.Default.VisibilityOff else Icons.Default.Visibility, if (isAr) "إظهار الطبقة" else "Visibility")
                            }
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreHoriz, if (isAr) "خيارات" else "Options") }
                                DropdownMenu(menu, { menu = false }) {
                                    DropdownMenuItem({ Text(if (isAr) "تسمية" else "Rename") }, { menu = false; editing = layer; name = layer.anchoredText; naming = true }, enabled = !frozen)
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
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(if (isAr) "تم" else "Done") } },
        dismissButton = { TextButton(onClick = onShowAll) { Text(if (isAr) "إظهار الكل" else "Show all") } })
}

@Composable
private fun LayerPreview(marks: List<PdfPageAnnotation>) {
    Canvas(Modifier.padding(7.dp).size(56.dp)) {
        drawRect(Color.White)
        marks.forEach { mark ->
            val b = mark.boundingBox
            if (mark.isStickyNote || mark.isInlineImage || mark.textOverlay.isNotBlank()) {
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
}
