package com.example.ui.components.pdf

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import com.example.domain.pdf.NotebookPdfGenerator
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.pdf.NotebookPaperColor
import com.example.domain.pdf.NotebookPaperTemplate
import com.example.ui.components.KnowraAlert

@Composable
internal fun PdfPageEditDialog(
    append: Boolean, page: Int, spread: Boolean = false, isAr: Boolean, onDismiss: () -> Unit,
    onAppend: (NotebookPaperTemplate, NotebookPaperColor, Int) -> Unit, onExpand: (Float) -> Unit
) {
    val anchorPage = remember { page }
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    var before by remember { mutableStateOf(false) }
    var template by remember { mutableStateOf(NotebookPaperTemplate.BLANK) }
    var paper by remember { mutableStateOf(NotebookPaperColor.WHITE) }
    var fraction by remember { mutableFloatStateOf(.35f) }
    com.example.ui.components.DockPanel(
        onDismissRequest = onDismiss,
        title = { Text(if (append) { if (isAr) "إضافة صفحة" else "Add page" }
            else { if (isAr) "توسيع الصفحة $anchorPage" else "Expand page $anchorPage" }) },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (append) {
                    Text(if (isAr) "مكان الصفحة الجديدة بالنسبة للصفحة $anchorPage" else "Insert relative to page $anchorPage")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val first = if (!spread) (if (isAr) "فوق" else "Above")
                            else if (rtl) (if (isAr) "يمين" else "Right") else (if (isAr) "يسار" else "Left")
                        val second = if (!spread) (if (isAr) "تحت" else "Below")
                            else if (rtl) (if (isAr) "يسار" else "Left") else (if (isAr) "يمين" else "Right")
                        FilterChip(before, { before = true }, { Text(first) })
                        FilterChip(!before, { before = false }, { Text(second) })
                    }
                    Text(if (isAr) "رقم الصفحة الجديدة: ${if (before) anchorPage else anchorPage + 1}" else "New page number: ${if (before) anchorPage else anchorPage + 1}")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NotebookPaperTemplate.entries.forEach { option ->
                            Surface(onClick = { template = option }, modifier = Modifier.width(98.dp).testTag("append_template_${option.name}"),
                                shape = MaterialTheme.shapes.medium, border = androidx.compose.foundation.BorderStroke(
                                    if (option == template) 2.dp else 1.dp,
                                    if (option == template) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)) {
                                Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Canvas(Modifier.fillMaxWidth().aspectRatio(NotebookPdfGenerator.paperAspect(false))) {
                                        drawIntoCanvas { NotebookPdfGenerator.drawPreview(it.nativeCanvas, size.width, false, option, paper) }
                                    }
                                    Text(if (isAr) option.titleAr else option.titleEn, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                    Text(if (isAr) "لون الورق" else "Paper color", style = MaterialTheme.typography.labelLarge)
                    NotebookPaperColor.entries.forEach { option ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(paper == option, { paper = option })
                            Text(if (isAr) option.titleAr else option.titleEn)
                        }
                    }
                } else {
                    Text(if (isAr) "يُنشأ ملف PDF منفصل بمساحة كتابة إضافية على يمين الصفحة. يحافظ الملف الأصلي على الملاحظات القابلة للتعديل والمراجع؛ تُدمج الملاحظات المرئية في النسخة."
                        else "Create a separate PDF with extra writing space on the right. The original retains editable annotations and references; visible notes are flattened into the copy.")
                    Text("${(fraction * 100).toInt()}%")
                    Slider(fraction, { fraction = it }, valueRange = 0.15f..0.75f, modifier = Modifier.testTag("page_expand_fraction"))
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (append) onAppend(template, paper, if (before) anchorPage else anchorPage + 1) else onExpand(fraction) }) {
            Text(if (append) { if (isAr) "إضافة" else "Add" } else { if (isAr) "إنشاء نسخة" else "Create copy" })
        } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (isAr) "إلغاء" else "Cancel") } }
    )
}
