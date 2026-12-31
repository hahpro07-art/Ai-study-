package knowra

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.*

class Session {
    internal var local by mutableStateOf(DeviceLibrary())
    internal var loaded by mutableStateOf(false)
    internal var selectedFile by mutableStateOf("")
    fun attachDocument(id: String, subject: String, title: String, pages: Int, bytes: Long, kind: String) {
        local = local.replace(com.example.data.local.PdfFileEntity(id, subject, title, id, pages, bytes,
            local.documents.size, documentKind = kind))
        selectedFile = id
    }
    internal var uid by mutableStateOf("")
    internal var name by mutableStateOf("")
    internal var subjects by mutableStateOf(emptyList<Subject>())
    internal var entries by mutableStateOf(emptyList<Entry>())
    internal var failure by mutableStateOf(false)
    internal var loading by mutableStateOf(false)
    internal var asking by mutableStateOf(false)
    internal var sent by mutableStateOf(0)
    fun answered(success: Boolean) {
        asking = false
        if (success) sent++ else failed()
    }
    internal var reading by mutableStateOf(false)
    internal var available by mutableStateOf(false)
    internal var offline by mutableStateOf(false)
    fun configure(enabled: Boolean) { available = enabled }
    fun account(owner: String, label: String) {
        asking = false
        loaded = false
        local = DeviceLibrary()
        selectedFile = ""
        uid = owner
        name = label
        subjects = emptyList()
        entries = emptyList()
        loading = owner.isNotEmpty()
        failure = false
        offline = false
    }
    fun library(owner: String, rows: List<Subject>, cached: Boolean) {
        if (owner.isEmpty() || uid != owner) return
        subjects = rows
        offline = cached
        loading = false
    }
    fun content(owner: String, rows: List<Entry>) {
        if (owner.isEmpty() || uid != owner) return
        entries = rows
        reading = false
    }
    fun failed() { failure = true; loading = false; reading = false }
}

@Composable
internal fun StudyContent(s: Session, host: Platform, current: com.example.data.remote.StudySubject, section: Section, ar: Boolean) {
    val id = current.id
    val blue = MaterialTheme.colorScheme.primary
    fun tr(a: String, e: String) = if (ar) a else e
    LaunchedEffect(id, section) {
        s.entries = emptyList()
        s.asking = false
        s.reading = s.available
        if (s.available) host.watch(id, section.path)
    }
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        key(id, section) {
            if (section == Section.Tutor) {
                if (!s.available) Text(tr("المعلّم يحتاج تسجيل الدخول","Sign in to use the tutor")) else {
                var question by remember { mutableStateOf("") }
                LaunchedEffect(s.sent) { if (s.sent > 0) question = "" }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(question, { question = it.take(4000) }, Modifier.weight(1f),
                        enabled = !s.asking, maxLines = 3,
                        label = { Text(tr("اسأل المعلم","Ask the tutor")) })
                    if (s.asking) CircularProgressIndicator(Modifier.size(32.dp))
                    else TextButton(enabled = !s.reading && question.isNotBlank(), onClick = {
                        s.asking = true
                        host.ask(question.trim(), current.title + "\n" + s.entries.recentChat())
                    }) { Text(tr("إرسال","Send")) }
                }
            }
            }
            if (s.reading) CircularProgressIndicator()
            else if (s.entries.isEmpty()) Text(tr("لا يوجد محتوى محفوظ","No saved content"))
            if (section == Section.Cards) Practice(s.entries, ar, host)
            if (section == Section.Tutor || section == Section.Lessons || section == Section.Topics) {
                val hasContent = s.entries.any { section != Section.Tutor || it.title == "TUTOR" }
                if (hasContent) TextButton(onClick = {
                    host.exportPdf(current.title + " · " + if (ar) section.ar else section.en,
                        s.entries.pdfText(section))
                }) { Text(if (section == Section.Tutor) tr("تصدير رسائل المعلم PDF", "Export tutor replies PDF")
                    else tr("تصدير القسم PDF", "Export section PDF")) }
            }
            val scroll = rememberLazyListState()
            LaunchedEffect(s.entries.size) {
                if (section == Section.Tutor && s.entries.isNotEmpty())
                    scroll.scrollToItem(s.entries.lastIndex)
            }
            LazyColumn(state = scroll, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(s.entries.ordered(section), key = { it.id }) { entry ->
                    var flipped by remember { mutableStateOf(false) }
                    val card = section == Section.Cards
                    val title = if (section != Section.Tutor) entry.title else
                        if (entry.title == "USER") tr("أنت","You") else tr("المعلم","Tutor")
                    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp)).padding(16.dp)) {
                        Text(title, color = blue, style = MaterialTheme.typography.titleMedium)
                        if (!card || flipped) Text(entry.body, Modifier.padding(top = 8.dp))
                        if (section == Section.Lessons || section == Section.Topics) {
                            TextButton(onClick = { host.exportPdf(title, entry.body) }) {
                                Text(tr("تصدير PDF", "Export PDF"))
                            }
                        }
                        if (card && flipped) Row {
                            TextButton(onClick = { host.review(entry.id, true); flipped = false }) {
                                Text(tr("أتقنتها", "Mastered"))
                            }
                            TextButton(onClick = { host.review(entry.id, false); flipped = false }) {
                                Text(tr("أراجعها", "Review again"))
                            }
                        }
                        if (card) TextButton(onClick = { flipped = !flipped }) {
                            Text(if (flipped) tr("إخفاء","Hide") else tr("عرض الإجابة","Reveal answer"))
                        }
                    }
                }
            }
        }
    }
}
