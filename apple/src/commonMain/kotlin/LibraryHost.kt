package knowra

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.*
import com.example.core.*
import com.example.data.local.*
import com.example.data.remote.StudySubject
import com.example.domain.pdf.*
import com.example.ui.components.*
import com.example.ui.screens.workspace.*
import com.example.ui.theme.StudyCompanionTheme
import kotlin.uuid.Uuid

@Composable
internal fun StudyApp(s: Session, host: Platform, reader: @Composable (Modifier) -> Unit) {
    var ar by remember { mutableStateOf(true) }
    val language = if (ar) AppLanguage.AR else AppLanguage.EN
    val strings = stringsFor(language)
    val signedIn = s.uid.isNotEmpty()
    fun tr(a: String, e: String) = if (ar) a else e
    CompositionLocalProvider(LocalLayoutDirection provides if (ar) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        StudyCompanionTheme {
            Surface(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), color = MaterialTheme.colorScheme.background) {
                key(s.uid) {
                    val tab = remember { mutableStateOf(AppNavTab.LIBRARY) }
                    var active by remember { mutableStateOf<String?>(null) }
                    var editing by remember { mutableStateOf<StudySubject?>(null) }
                    var banner by remember { mutableStateOf<String?>(null) }
                    val subjects = if (signedIn) s.subjects.search("").map {
                        StudySubject(it.id,s.uid,it.title,it.summary,it.color,it.icon,it.files,progressPercent=it.progress)
                    } else s.local.subjects
                    val docs = s.local.documents
                    val current = subjects.find { it.id == active }
                    val settings = { tab.value = AppNavTab.SETTINGS }
                    val unsupported = { banner = tr("هذه الميزة لم تنتقل بعد إلى iOS","This feature is not yet available on iOS") }
                    fun notebook(sid: String?, title: String, kind: String, template: NotebookPaperTemplate,
                                 color: NotebookPaperColor, count: Int) {
                        host.notebook(sid ?: UNFILED_SUBJECT_ID, title, kind, template.name, color.bgColorInt, color.lineColorInt, count)
                    }
                    LaunchedEffect(Unit) {
                        try {
                            s.local = DeviceLibrary.decode(host.loadLibrary())
                            s.loaded = true
                        } catch (_: IllegalArgumentException) { s.failed() }
                    }
                    LaunchedEffect(s.local, s.loaded) { if (s.loaded) host.persistLibrary(s.local.encode()) }
                    if (s.failure) AlertDialog(onDismissRequest = { s.failure = false },
                        text = { Text(tr("تعذّر إكمال العملية","Could not complete the request")) },
                        confirmButton = { TextButton(onClick = { s.failure = false }) { Text("OK") } })
                    if (s.loaded && current == null) {
                        AndroidShell(language, signedIn, { settings() }, tab) { destination ->
                            when (destination) {
                                AppNavTab.LIBRARY -> MaterialsLibraryScreen(
                                    strings = strings, language = language, subjects = subjects,
                                    allActivePdfFiles = docs.filterNot { it.isTrashed },
                                    trashedPdfFiles = docs.filter { it.isTrashed },
                                    ingestionProgress = null, statusBanner = banner, onDismissBanner = { banner = null },
                                    onOpenDocument = { sid, id ->
                                        s.selectedFile = id
                                        host.selectDocument(id)
                                        if (subjects.any { it.id == sid }) active = sid else host.openPdf()
                                    },
                                    onOpenSubjectWorkspace = { active = it.id },
                                    onCreateFolder = { editing = StudySubject() },
                                    onEditFolder = { editing = it },
                                    onDeleteFolder = { folder ->
                                        if (signedIn) unsupported() else s.local = s.local.copy(
                                            subjects = subjects - folder,
                                            documents = docs.map { if (it.subjectId == folder.id) it.copy(subjectId = UNFILED_SUBJECT_ID) else it })
                                    },
                                    onCreateQuickNote = { notebook(it,tr("ملاحظة","Note"),"QUICK_NOTE",NotebookPaperTemplate.RULED,NotebookPaperColor.WHITE,1) },
                                    onCreateWhiteboard = { sid,t,p,c -> notebook(sid,t,"WHITEBOARD",p,c,1) },
                                    onCreateNotebook = { sid,t,p,c,n -> notebook(sid,t,"NOTEBOOK",p,c,n) },
                                    onImportImages = { host.importDocument(it ?: UNFILED_SUBJECT_ID,true) },
                                    onImportPdf = { host.importDocument(it ?: UNFILED_SUBJECT_ID,false) },
                                    onImportOfficeOrEpub = { unsupported() },
                                    onMoveToTrash = { s.local = s.local.replace(it.copy(isTrashed=true)) },
                                    onRestoreFromTrash = { s.local = s.local.replace(it.copy(isTrashed=false)) },
                                    onDeletePermanently = { s.local = s.local.copy(documents=docs-it); host.removeDocument(it.id) },
                                    onEmptyTrash = {
                                        s.local = s.local.copy(documents=docs.filterNot { it.isTrashed })
                                        docs.filter { it.isTrashed }.forEach { host.removeDocument(it.id) }
                                    },
                                    onRenameDocument = { doc, name -> s.local = s.local.replace(doc.copy(displayName=name)) },
                                    onMoveDocumentToSubject = { doc, id -> s.local = s.local.replace(doc.copy(subjectId=id)) },
                                    onOpenSolver = { tab.value = AppNavTab.SOLVER }, onOpenSettings = settings,
                                    onOpenAccount = settings, isSignedIn = signedIn,
                                    semesterFoldersJson = s.local.folders,
                                    onChangeSemesterFolders = { s.local = s.local.copy(folders=it) })
                                AppNavTab.SETTINGS -> Column(Modifier.padding(16.dp)) {
                                    Text(s.name.ifBlank { tr("مكتبة محلية","Local library") })
                                    TextButton(onClick = { ar = !ar }) { Text(tr("English","العربية")) }
                                    if (s.available) Button(onClick = if (signedIn) host::logout else host::login) {
                                        Text(if (signedIn) strings.signOut else strings.signInWithGoogle)
                                    }
                                }
                                AppNavTab.SOLVER -> Text(tr("حل الواجبات غير متاح بعد على iOS","Homework solver is not yet available on iOS"),Modifier.padding(16.dp))
                            }
                        }
                    } else if (current != null) {
                        SubjectHost(s,host,current,language,reader) {
                            active = null
                            if (signedIn) host.watch("", "")
                        }
                    }
                    editing?.let { original ->
                        SubjectEditorDialog(strings,original.takeIf { it.id.isNotEmpty() },{ editing = null }) { title, desc, color, icon ->
                            if (signedIn) host.saveSubject(original.id,title,desc,color,icon)
                            else {
                                val subject = original.copy(id=original.id.ifBlank { Uuid.random().toString() },
                                    title=title,description=desc,colorIndex=color,iconKey=icon)
                                s.local = s.local.copy(subjects=(subjects-original)+subject)
                            }
                            editing = null
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubjectHost(s: Session, host: Platform, subject: StudySubject, language: AppLanguage,
                        reader: @Composable (Modifier) -> Unit, back: () -> Unit) {
    val docs = s.local.documents.filter { it.subjectId == subject.id && !it.isTrashed }
    val file = docs.find { it.id == s.selectedFile } ?: docs.firstOrNull()
    val ar = language == AppLanguage.AR
    var section by remember { mutableStateOf(Section.Tutor) }
    var mode by remember { mutableStateOf(WorkspaceSplitDisplayMode.SPLIT) }
    var ratio by remember { mutableStateOf(0.56f) }
    LaunchedEffect(file?.id) { file?.let { host.selectDocument(it.id) } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 720.dp && maxHeight >= 480.dp
        val short = maxWidth > maxHeight && maxHeight < 480.dp
        var dest by remember(wide) { mutableStateOf(if (wide) WorkspaceDestination.TUTOR else WorkspaceDestination.DOCUMENT) }
        val select: (WorkspaceDestination) -> Unit = {
            dest = it
            section = when (it) {
                WorkspaceDestination.EXAMS -> Section.Cards
                WorkspaceDestination.KNOWLEDGE -> Section.Topics
                else -> Section.Tutor
            }
        }
        val document: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    TextButton(onClick=back) { Text(stringsFor(language).navMaterials) }
                    Text(file?.displayName ?: subject.title, Modifier.weight(1f),maxLines=1)
                    if (file != null) TextButton(onClick=host::openPdf) { Text(if (ar) "تعليق" else "Annotate") }
                }
                if (file == null) Button(onClick={ host.importDocument(subject.id,false) }) { Text(stringsFor(language).uploadPdfs) }
                else key(file.id) { reader(Modifier.fillMaxSize()) }
            }
        }
        val assistant: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier) {
                if (wide) WorkspaceAssistantTabs(dest,stringsFor(language),select,language,
                    showBackAndFilesControls=mode == WorkspaceSplitDisplayMode.MAXIMIZE_AI,
                    splitDisplayMode=mode, splitRatio=ratio, onBack=back,
                    onSelectSplitMode={ m,r -> mode=m; if (r != null) ratio=r })
                else TextButton(onClick=back) { Text(stringsFor(language).navMaterials) }
                val choices = when(dest) {
                    WorkspaceDestination.EXAMS -> listOf(Section.Cards,Section.Scores)
                    WorkspaceDestination.KNOWLEDGE -> listOf(Section.Topics,Section.Lessons,Section.Notes)
                    else -> emptyList()
                }
                Row { choices.forEach { item ->
                    FilterChip(section == item, { section = item }, { Text(if (ar) item.ar else item.en) })
                } }
                StudyContent(s,host,subject,section,ar)
            }
        }
        if (wide) PdfSplitWorkspace(mode,ratio,{mode=it},{ratio=it.coerceIn(.25f,.75f)},document,assistant,
            showTopControlBar=false,modifier=Modifier.fillMaxSize().padding(horizontal=6.dp,vertical=2.dp))
        else Column {
            if (dest == WorkspaceDestination.DOCUMENT) document(Modifier.weight(1f))
            else assistant(Modifier.weight(1f))
            WorkspaceBottomNavBar(dest, stringsFor(language), language, short, select)
        }
    }
}
