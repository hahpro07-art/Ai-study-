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
internal fun StudyApp(s: Session, host: Platform) {
    var ar by remember { mutableStateOf(true) }
    fun tr(a: String, e: String) = if (ar) a else e
    val navy = Color(0xFF071B49)
    val blue = Color(0xFF1267D5)
    CompositionLocalProvider(LocalLayoutDirection provides if (ar) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        MaterialTheme(colorScheme = lightColorScheme(primary = blue, onSurface = navy)) {
            Column(Modifier.fillMaxSize().background(Color(0xFFF5F8FD)).safeContentPadding().imePadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("KNOWRA", Modifier.weight(1f), color = navy, style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = { ar = !ar }) { Text(tr("English","العربية")) }
                    if (s.uid.isNotEmpty() && host !is Preview) TextButton(onClick = host::logout) { Text(tr("خروج","Sign out")) }
                }
                if (s.failure) AlertDialog(onDismissRequest = { s.failure = false },
                    text = { Text(tr("تعذّر إكمال العملية. تحقق من الاتصال والحساب.","Could not complete the request. Check your connection and account.")) },
                    confirmButton = { TextButton(onClick = { s.failure = false }) { Text(tr("حسناً","OK")) } })
                if (s.uid.isEmpty()) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(tr("مساحة دراستك","Your study space"), style = MaterialTheme.typography.headlineLarge)
                        if (s.available) Button(onClick = host::login) { Text(tr("تسجيل الدخول باستخدام Google","Sign in with Google")) }
                        else Text(tr("إعداد حسابات Apple غير مكتمل","Apple app configuration missing"))
                        OutlinedButton(onClick = host::openPdf) { Text(tr("فتح ملف PDF","Open PDF")) }
                    }
                } else key(s.uid) {
                    var id by remember { mutableStateOf("") }
                    var section by remember(id) { mutableStateOf(Section.Topics) }
                    val current = s.subjects.find { it.id == id }
                    LaunchedEffect(current?.id, section) {
                        s.entries = emptyList()
                        s.asking = false
                        s.reading = current != null
                        host.watch(current?.id.orEmpty(), section.path)
                    }
                    if (s.offline) Text(tr("بيانات مخزّنة على الجهاز","Cached data"))
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val wide = maxWidth >= 760.dp
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            if (wide || current == null) Column(
                                if (wide) Modifier.width(308.dp) else Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                var query by remember { mutableStateOf("") }
                                var adding by remember { mutableStateOf(false) }
                                Text(s.name, maxLines = 1)
                                Text(tr("موادي","My subjects"), style = MaterialTheme.typography.headlineMedium)
                                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(),
                                    label = { Text(tr("بحث","Search")) }, singleLine = true)
                                Row {
                                    Button(onClick = { adding = true }) { Text(tr("+ مادة","+ Subject")) }
                                    TextButton(onClick = host::openPdf) { Text(tr("فتح PDF","Open PDF")) }
                                }
                                if (adding) {
                                    var title by remember { mutableStateOf("") }
                                    AlertDialog(onDismissRequest = { adding = false },
                                        text = { OutlinedTextField(title, { title = it.take(120) }, singleLine = true,
                                            label = { Text(tr("اسم المادة","Subject name")) }) },
                                        confirmButton = { Button(enabled = title.isNotBlank(), onClick = {
                                            host.create(subjectTitle(title)); adding = false
                                        }) { Text(tr("إنشاء","Create")) } },
                                        dismissButton = { TextButton(onClick = { adding = false }) { Text(tr("إلغاء","Cancel")) } })
                                }
                                val rows = s.subjects.search(query)
                                if (s.loading) CircularProgressIndicator()
                                else if (rows.isEmpty()) Text(tr("لا توجد مواد","No subjects found"))
                                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items(rows, key = { it.id }) { item ->
                                        Surface(onClick = { id = item.id }, shape = RoundedCornerShape(18.dp),
                                            color = if (id == item.id) Color(0xFFE0EDFF) else Color.White) {
                                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Text(item.title, style = MaterialTheme.typography.titleMedium)
                                                if (item.summary.isNotBlank()) Text(item.summary)
                                                LinearProgressIndicator(progress = { item.progress / 100f }, modifier = Modifier.fillMaxWidth())
                                                Text("${item.progress}% · ${item.files} " + tr("ملف","files"))
                                            }
                                        }
                                    }
                                }
                            }
                            if (current != null) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (!wide) TextButton(onClick = { id = "" }) { Text(tr("رجوع للمواد","Back to subjects")) }
                                Text(current.title, style = MaterialTheme.typography.headlineSmall)
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Section.entries.forEach { tab ->
                                        FilterChip(section == tab, { section = tab }, { Text(if (ar) tab.ar else tab.en) })
                                    }
                                }
                                key(id, section) {
                                    if (section == Section.Tutor) {
                                        if (host is Preview) Text(tr("محادثة تجريبية محفوظة","Sample conversation")) else {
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
                                            Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(16.dp)).padding(16.dp)) {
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
                    }
                }
            }
        }
    }
}
