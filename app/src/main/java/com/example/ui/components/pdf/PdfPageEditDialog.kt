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
import com.example.domain.pdf.NotebookPaperColor
import com.example.domain.pdf.NotebookPaperTemplate
import com.example.ui.components.KnowraAlert

@Composable
internal fun PdfPageEditDialog(
    append: Boolean, page: Int, isAr: Boolean, onDismiss: () -> Unit,
    onAppend: (NotebookPaperTemplate, NotebookPaperColor) -> Unit, onExpand: (Float) -> Unit
) {
    var template by remember { mutableStateOf(NotebookPaperTemplate.BLANK) }
    var paper by remember { mutableStateOf(NotebookPaperColor.WHITE) }
    var fraction by remember { mutableFloatStateOf(.35f) }
    KnowraAlert(
        onDismissRequest = onDismiss,
        title = { Text(if (append) { if (isAr) "إضافة صفحة" else "Add page" }
            else { if (isAr) "توسيع الصفحة $page" else "Expand page $page" }) },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (append) {
                    Text(if (isAr) "تضاف الصفحة في نهاية هذا الملف، دون تغيير الصفحات والملاحظات السابقة."
                        else "A new page is appended without changing earlier pages or annotations.")
                    NotebookPaperTemplate.entries.forEach { option ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(template == option, { template = option }, Modifier.testTag("append_template_${option.name}"))
                            Text(if (isAr) option.titleAr else option.titleEn)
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
        confirmButton = { TextButton(onClick = { if (append) onAppend(template, paper) else onExpand(fraction) }) {
            Text(if (append) { if (isAr) "إضافة" else "Add" } else { if (isAr) "إنشاء نسخة" else "Create copy" })
        } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (isAr) "إلغاء" else "Cancel") } }
    )
}
