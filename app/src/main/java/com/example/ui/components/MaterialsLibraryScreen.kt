package com.example.ui.components

import com.example.ui.theme.ScholarSurfaces
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.rounded.Settings
import com.example.ui.components.KnowraAlert as AlertDialog
import androidx.compose.foundation.verticalScroll
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.automirrored.rounded.ViewSidebar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.AiUsageStats
import com.example.data.ai.GeminiModelOption
import com.example.data.local.BackgroundTaskEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.UNFILED_SUBJECT_ID
import com.example.data.remote.StudySubject
import com.example.domain.background.DocumentPipelineSnapshot
import com.example.domain.pdf.IngestionProgress
import com.example.domain.pdf.IngestionStage
import com.example.domain.pdf.NotebookPaperColor
import com.example.domain.pdf.NotebookPaperTemplate
import com.example.domain.pdf.PdfPageRenderer
import com.example.domain.rag.UnifiedKnowledgeSearchItem
import com.example.domain.rag.UnifiedKnowledgeSearchResult
import com.example.ui.components.materials.ConfirmDeleteFolderDialog
import com.example.ui.components.materials.ConfirmEmptyTrashDialog
import com.example.ui.components.materials.ConfirmPermanentDeleteDialog
import com.example.ui.components.materials.DragDropFloatingGhostCard
import com.example.ui.components.materials.DragDropFloatingSubjectDock
import com.example.ui.components.materials.DragDropFloatingSubjectGhostCard
import com.example.ui.components.materials.LibraryDocSortOrder
import com.example.ui.components.materials.LibraryDocumentGridCard
import com.example.ui.components.materials.LibraryDocumentListRow
import com.example.ui.components.materials.LibraryEmptyReason
import com.example.ui.components.materials.LibraryFilterMode
import com.example.ui.components.materials.LibraryLayoutMode
import com.example.ui.components.materials.MaterialsDragDropState
import com.example.ui.components.materials.MaterialsEmptyState
import com.example.ui.components.materials.MaterialsFolderSidebar
import com.example.ui.components.materials.MaterialsPhoneScopeAndFoldersBar
import com.example.ui.components.materials.MoveSubjectToFolderDialog
import com.example.ui.components.materials.QuickNoteSubjectDestinationDialog
import com.example.ui.components.materials.RenameDocumentDialog
import com.example.ui.components.materials.PdfLibraryAction
import com.example.ui.components.materials.rememberDocumentKindMeta
import com.example.ui.components.materials.subjectFolderColor
import com.example.domain.core.SemesterFolder
import kotlinx.coroutines.delay
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * In-memory LRU thumbnail cache keyed by "${file.id}:${file.contentHash}:${file.pageCount}".
 */
private val thumbnailDispatcher = Dispatchers.IO.limitedParallelism(2)

private object DocumentThumbnailMemoryCache {
    private const val MAX_CACHE_KB = 12 * 1024
    private val cache = object : LruCache<String, Bitmap>(MAX_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    fun get(key: String): Bitmap? = cache.get(key)
    fun put(key: String, bitmap: Bitmap) {
        if (!bitmap.isRecycled) cache.put(key, bitmap)
    }
}

@Composable
fun CreationPlusDropdownMenu(
    expanded: Boolean,
    language: AppLanguage,
    onDismiss: () -> Unit,
    onCreateQuickNote: () -> Unit,
    onCreateWhiteboard: () -> Unit,
    onCreateNotebook: () -> Unit,
    onCreateFolder: (() -> Unit)? = null,
    onImportImages: () -> Unit,
    onImportPdf: () -> Unit,
    onImportOfficeOrEpub: () -> Unit
) {
    com.example.ui.components.materials.CreationPlusDropdownMenu(
        expanded = expanded,
        language = language,
        onDismiss = onDismiss,
        onCreateQuickNote = onCreateQuickNote,
        onCreateWhiteboard = onCreateWhiteboard,
        onCreateNotebook = onCreateNotebook,
        onCreateFolder = onCreateFolder,
        onImportImages = onImportImages,
        onImportPdf = onImportPdf,
        onImportOfficeOrEpub = onImportOfficeOrEpub
    )
}

@Composable
fun NewNotebookCreatorDialog(
    isWhiteboard: Boolean,
    language: AppLanguage,
    subjects: List<StudySubject> = emptyList(),
    initialSubjectId: String? = null,
    onSelectTargetSubject: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirm: (title: String, template: NotebookPaperTemplate, color: NotebookPaperColor, pageCount: Int) -> Unit
) {
    com.example.ui.components.materials.NewNotebookCreatorDialog(
        isWhiteboard = isWhiteboard,
        language = language,
        subjects = subjects,
        initialSubjectId = initialSubjectId,
        onSelectTargetSubject = onSelectTargetSubject,
        onDismiss = onDismiss,
        onConfirm = onConfirm
    )
}

@Composable
fun MaterialsLibraryScreen(
    strings: StudyStrings,
    language: AppLanguage,
    subjects: List<StudySubject>,
    allActivePdfFiles: List<PdfFileEntity>,
    trashedPdfFiles: List<PdfFileEntity>,
    pipelineSnapshotsByDocId: Map<String, DocumentPipelineSnapshot> = emptyMap(),
    pdfPageRenderer: PdfPageRenderer,
    ingestionProgress: IngestionProgress?,
    statusBanner: String?,
    onDismissBanner: () -> Unit,
    onOpenDocument: (subjectId: String, fileId: String) -> Unit,
    onOpenSubjectWorkspace: (StudySubject) -> Unit,
    onCreateFolder: () -> Unit,
    onEditFolder: (StudySubject) -> Unit,
    onDeleteFolder: (StudySubject) -> Unit,
    onCreateQuickNote: (targetSubjectId: String?) -> Unit,
    onCreateWhiteboard: (targetSubjectId: String?, title: String, template: NotebookPaperTemplate, color: NotebookPaperColor) -> Unit,
    onCreateNotebook: (targetSubjectId: String?, title: String, template: NotebookPaperTemplate, color: NotebookPaperColor, pageCount: Int) -> Unit,
    onImportImages: (targetSubjectId: String?) -> Unit,
    onImportPdf: (targetSubjectId: String?) -> Unit,
    onImportOfficeOrEpub: (targetSubjectId: String?) -> Unit,
    onMoveToTrash: (PdfFileEntity) -> Unit,
    onRestoreFromTrash: (PdfFileEntity) -> Unit,
    onDeletePermanently: (PdfFileEntity) -> Unit,
    onEmptyTrash: () -> Unit,
    onCopyPdf: (PdfFileEntity, File?) -> Unit = { _, _ -> },
    onRenameDocument: (PdfFileEntity, String) -> Unit = { _, _ -> },
    onMoveDocumentToSubject: (PdfFileEntity, String) -> Unit = { _, _ -> },
    onOpenSubjectTools: ((StudySubject) -> Unit)? = null,
    onOpenPlans: (() -> Unit)? = null,
    onOpenSolver: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    backgroundTasks: List<BackgroundTaskEntity> = emptyList(),
    selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH,
    planUserId: String? = null,
    aiUsageStats: AiUsageStats = AiUsageStats(),
    isSignedIn: Boolean = false,
    accountName: String? = null,
    accountPhoto: String? = null,
    onOpenTaskCenter: (() -> Unit)? = null,
    recentIds: List<String> = emptyList(),
    retryTask: (String) -> Unit = {},
    cancelTask: (String) -> Unit = {},
    onOpenAiEngine: (() -> Unit)? = null,
    onOpenAccount: (() -> Unit)? = null,
    globalSearchResults: UnifiedKnowledgeSearchResult? = null,
    isGlobalSearching: Boolean = false,
    onGlobalSearchQueryChanged: (String) -> Unit = {},
    onOpenGlobalSearchResult: (UnifiedKnowledgeSearchItem) -> Unit = {},
    initialFilterMode: LibraryFilterMode? = null,
    initialSelectedFolderId: String? = null,
    hasExplicitNavigationSelection: Boolean = false,
    onNavigationStateChanged: ((LibraryFilterMode, String?) -> Unit)? = null,
    semesterFoldersJson: String = "[]",
    onChangeSemesterFolders: (String) -> Unit = {},
    onCreateFolderInSemester: ((String?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var showCommands by remember { mutableStateOf(false) }
    var showProcessing by remember { mutableStateOf(false) }
    fun trashDocument(doc: PdfFileEntity) = onMoveToTrash(doc)
    var filterMode by rememberSaveable {
        mutableStateOf(
            initialFilterMode
                ?: if (subjects.isNotEmpty()) LibraryFilterMode.FOLDER else LibraryFilterMode.UNFILED
        )
    }
    var selectedFolderId by rememberSaveable {
        mutableStateOf(
            if (hasExplicitNavigationSelection) initialSelectedFolderId
            else initialSelectedFolderId ?: subjects.firstOrNull()?.id
        )
    }
    val semesterFolders = remember(semesterFoldersJson) { SemesterFolder.decode(semesterFoldersJson) }
    var semester by rememberSaveable { mutableStateOf<String?>(null) }
    val createSubjectInScope: () -> Unit = { if (onCreateFolderInSemester != null) onCreateFolderInSemester(semester) else onCreateFolder() }
    var editingSemester by remember { mutableStateOf<SemesterFolder?>(null) }
    val semesterSubjects = remember(semester, semesterFolders, subjects) {
        val selected = semesterFolders.firstOrNull { it.id == semester }
        if (selected == null) subjects else subjects.filter { it.id in selected.subjectIds }
    }
    var hasExplicitUserNav by rememberSaveable { mutableStateOf(hasExplicitNavigationSelection) }
    fun selectSemester(id: String?) {
        hasExplicitUserNav = true
        semester = id
        val first = if (id == null) subjects.firstOrNull()
            else subjects.firstOrNull { it.id in semesterFolders.firstOrNull { group -> group.id == id }?.subjectIds.orEmpty() }
        selectedFolderId = first?.id
        filterMode = if (first != null) LibraryFilterMode.FOLDER else LibraryFilterMode.ALL_DOCUMENTS
        onNavigationStateChanged?.invoke(filterMode, selectedFolderId)
    }
    var isSidebarExpanded by rememberSaveable { mutableStateOf(true) }
    var hasInitializedInitialFolder by rememberSaveable { mutableStateOf(subjects.isNotEmpty() || hasExplicitNavigationSelection) }
    var layoutMode by rememberSaveable { mutableStateOf(LibraryLayoutMode.GRID) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var sortOrder by rememberSaveable { mutableStateOf(LibraryDocSortOrder.RECENT) }
    var showFilterSortBar by rememberSaveable { mutableStateOf(false) }

    var showCreateMenu by remember { mutableStateOf(false) }
    val addTurn = androidx.compose.animation.core.animateFloatAsState(
        if (showCreateMenu) 45f else 0f, tween(155), label = "create_button")
    var showQuickNoteSubjectDialog by remember { mutableStateOf(false) }
    var showNewWhiteboardDialog by remember { mutableStateOf(false) }
    var showNewNotebookDialog by remember { mutableStateOf(false) }
    val cardContext = androidx.compose.ui.platform.LocalContext.current
    val cardPrefs = remember(cardContext) { cardContext.getSharedPreferences("library_cards", android.content.Context.MODE_PRIVATE) }
    var cardRevision by remember { mutableStateOf(0) }
    var pendingGate by remember { mutableStateOf<(() -> Unit)?>(null) }
    val credential = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val action = pendingGate
        pendingGate = null
        if (result.resultCode == android.app.Activity.RESULT_OK) action?.invoke()
    }
    fun confirmDevice(action: () -> Unit) {
        val manager = cardContext.getSystemService(android.app.KeyguardManager::class.java)
        val intent = manager?.createConfirmDeviceCredentialIntent("Knowra",
            if (isAr) "تأكيد فتح الملف من المكتبة" else "Confirm library access")
        if (intent == null) {
            android.widget.Toast.makeText(cardContext, if (isAr) "فعّل قفل شاشة الجهاز أولاً" else "Set up a device screen lock first", android.widget.Toast.LENGTH_LONG).show()
        } else {
            pendingGate = action
            credential.launch(intent)
        }
    }
    var coverTarget by remember { mutableStateOf<PdfFileEntity?>(null) }
    var historyTarget by remember { mutableStateOf<PdfFileEntity?>(null) }
    fun pdfCommand(doc: PdfFileEntity, name: String) {
        val lockKey = "lock:${doc.id}"
        val command = PdfLibraryAction.valueOf(name)
        val locked = cardPrefs.getBoolean(lockKey, false)
        val execute: () -> Unit = {
        when (command) {
            PdfLibraryAction.COPY -> onCopyPdf(doc, null)
            PdfLibraryAction.COVER -> coverTarget = doc
            PdfLibraryAction.EXPORT -> {
                val ok = com.example.domain.pdf.PdfPrintAndShareHelper.shareDocumentFile(cardContext, File(doc.localPath), doc.displayName)
                if (!ok) android.widget.Toast.makeText(cardContext, if (isAr) "تعذّر تصدير الملف" else "Export failed", android.widget.Toast.LENGTH_SHORT).show()
            }
            PdfLibraryAction.LOCK -> {
                cardPrefs.edit().putBoolean(lockKey, !locked).apply()
                cardRevision++
            }
            PdfLibraryAction.HISTORY -> historyTarget = doc
        }
        }
        // Unlocking, copying, exporting, changing the cover or opening history of a locked file all require confirmation.
        if (locked || command == PdfLibraryAction.LOCK) confirmDevice(execute) else execute()
    }
    coverTarget?.let { doc ->
        val key = "cover:${doc.id}"
        var value by remember(doc.id) { mutableStateOf(cardPrefs.getInt(key, 1).toString()) }
        val page = value.toIntOrNull() ?: 0
        androidx.compose.material3.AlertDialog(onDismissRequest = { coverTarget = null },
            title = { Text(if (isAr) "غلاف الملف في المكتبة" else "Library cover") },
            text = { androidx.compose.material3.OutlinedTextField(value, { value = it.filter(Char::isDigit).take(6) },
                label = { Text(if (isAr) "رقم الصفحة من 1 إلى ${doc.pageCount}" else "Page 1–${doc.pageCount}") }) },
            confirmButton = { TextButton(enabled = page in 1..doc.pageCount, onClick = {
                cardPrefs.edit().putInt(key, page).apply()
                cardRevision++
                coverTarget = null
            }) { Text(if (isAr) "حفظ" else "Save") } })
    }
    historyTarget?.let { doc ->
        var versions by remember(doc.id) { mutableStateOf<List<File>?>(null) }
        LaunchedEffect(doc.id) { versions = com.example.data.local.PdfStorageManager(cardContext).versions(doc.id) }
        AlertDialog(onDismissRequest = { historyTarget = null },
            title = { Text(if (isAr) "سجل نسخ الملف" else "Version history") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(doc.displayName, style = MaterialTheme.typography.titleSmall)
                    Text(if (isAr) "النسخة الحالية لا تتغير؛ تُستعاد النسخ القديمة كملفات مستقلة." else "Your current document stays unchanged. Older versions are restored as separate files.",
                        style = MaterialTheme.typography.bodySmall)
                    if (versions == null) androidx.compose.material3.CircularProgressIndicator()
                    if (versions?.isEmpty() == true) Text(if (isAr) "لا توجد نسخ سابقة على هذا الجهاز." else "No previous versions on this device.")
                    versions.orEmpty().forEach { version ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(version.lastModified())), style = MaterialTheme.typography.labelLarge)
                                Text(android.text.format.Formatter.formatFileSize(cardContext, version.length()), style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { historyTarget = null; onCopyPdf(doc, version) }) {
                                Text(if (isAr) "استعادة نسخة" else "Restore copy")
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { historyTarget = null }) { Text(if (isAr) "إغلاق" else "Close") } })
    }
    var docToRename by remember { mutableStateOf<PdfFileEntity?>(null) }
    var docToMove by remember { mutableStateOf<PdfFileEntity?>(null) }
    var docToConfirmDelete by remember { mutableStateOf<PdfFileEntity?>(null) }
    var folderToConfirmDelete by remember { mutableStateOf<StudySubject?>(null) }
    var phoneActions by remember { mutableStateOf<StudySubject?>(null) }
    var showEmptyTrashConfirm by remember { mutableStateOf(false) }
    val dragDropState = remember { MaterialsDragDropState() }
    val expandedFolderIdsState = rememberSaveable(
        stateSaver = androidx.compose.runtime.saveable.listSaver<Set<String>, String>(
            save = { it.toList() },
            restore = { it.toSet() }
        )
    ) {
        val initialParent = selectedFolderId?.let { SemesterFolder.findParentFolderId(semesterFolders, it) }
        val initialSet = buildSet {
            if (initialParent != null) add(initialParent)
            else semesterFolders.firstOrNull()?.id?.let { add(it) }
        }
        mutableStateOf(initialSet)
    }
    val expandedFolderIds = expandedFolderIdsState.value
    fun setFolderExpanded(folderId: String, expanded: Boolean) {
        val current = expandedFolderIdsState.value
        val next = if (expanded) current + folderId else current - folderId
        if (next != current) expandedFolderIdsState.value = next
    }
    fun toggleFolderExpanded(folderId: String) {
        val current = expandedFolderIdsState.value
        expandedFolderIdsState.value = if (folderId in current) current - folderId else current + folderId
    }
    fun assignSubjectToFolder(subjectId: String, targetFolderId: String?) {
        val next = SemesterFolder.assignSubject(semesterFolders, subjectId, targetFolderId)
        onChangeSemesterFolders(SemesterFolder.encode(next))
        if (!targetFolderId.isNullOrBlank() && targetFolderId != SemesterFolder.ROOT_DROP_TARGET_ID) {
            setFolderExpanded(targetFolderId, true)
        }
    }
    var editedSemesterFromSidebar by remember { mutableStateOf(false) }
    var subjectToMoveFolder by remember { mutableStateOf<StudySubject?>(null) }
    var semesterFolderToConfirmDelete by remember { mutableStateOf<SemesterFolder?>(null) }

    // Auto-expand collapsed parent folders when hovering a dragged document over them for 450ms
    val isDraggingDoc = dragDropState.draggingDoc != null
    val hoveredCollapsedFolderForDoc = if (isDraggingDoc) {
        val ptr = dragDropState.pointerInRoot
        dragDropState.folderDropZones.entries.firstOrNull { (key, rect) ->
            if (!key.startsWith("folder:") || rect.isEmpty) return@firstOrNull false
            val fid = key.removePrefix("folder:")
            fid != SemesterFolder.ROOT_DROP_TARGET_ID && fid !in expandedFolderIds && rect.contains(ptr)
        }?.key?.removePrefix("folder:")
    } else null
    LaunchedEffect(hoveredCollapsedFolderForDoc) {
        val fid = hoveredCollapsedFolderForDoc ?: return@LaunchedEffect
        delay(450L)
        setFolderExpanded(fid, true)
    }

    LaunchedEffect(semesterSubjects, filterMode, selectedFolderId) {
        if (!hasExplicitUserNav && !hasInitializedInitialFolder && subjects.isNotEmpty()) {
            hasInitializedInitialFolder = true
            if (filterMode == LibraryFilterMode.UNFILED && allActivePdfFiles.none {
                    it.subjectId == UNFILED_SUBJECT_ID || it.subjectId.isBlank()
                }
            ) {
                filterMode = LibraryFilterMode.FOLDER
                selectedFolderId = subjects.first().id
            }
        }
        if (filterMode == LibraryFilterMode.FOLDER) {
            if (semesterSubjects.isEmpty()) {
                filterMode = if (semester == null) LibraryFilterMode.UNFILED else LibraryFilterMode.ALL_DOCUMENTS
                selectedFolderId = null
            } else if (selectedFolderId == null || semesterSubjects.none { it.id == selectedFolderId }) {
                selectedFolderId = semesterSubjects.first().id
            }
        }
        if (hasExplicitUserNav) {
            onNavigationStateChanged?.invoke(filterMode, selectedFolderId)
        }
    }

    val subjectsById = remember(subjects) { subjects.associateBy { it.id } }
    val unfiledDocs = remember(allActivePdfFiles) {
        allActivePdfFiles.filter { doc ->
            doc.subjectId == UNFILED_SUBJECT_ID || doc.subjectId.isBlank()
        }
    }
    val docsPerSubject = remember(allActivePdfFiles, subjectsById) {
        allActivePdfFiles
            .filter { it.subjectId in subjectsById }
            .groupingBy { it.subjectId }
            .eachCount()
    }
    val activeSubjectFolder = remember(filterMode, selectedFolderId, subjectsById) {
        if (filterMode == LibraryFilterMode.FOLDER) selectedFolderId?.let { subjectsById[it] } else null
    }
    val targetSubjectIdForNew = when (filterMode) {
        LibraryFilterMode.FOLDER -> activeSubjectFolder?.id
        LibraryFilterMode.UNFILED -> UNFILED_SUBJECT_ID
        else -> activeSubjectFolder?.id ?: UNFILED_SUBJECT_ID
    }

    val scopeDocs = remember(filterMode, selectedFolderId, allActivePdfFiles, unfiledDocs, trashedPdfFiles, semester, semesterSubjects) {
        when (filterMode) {
            LibraryFilterMode.UNFILED -> unfiledDocs
            LibraryFilterMode.ALL_DOCUMENTS -> if (semester == null) allActivePdfFiles else allActivePdfFiles.filter { doc -> semesterSubjects.any { it.id == doc.subjectId } }
            LibraryFilterMode.FOLDER -> {
                val sid = selectedFolderId
                if (sid == null) allActivePdfFiles.filter { semester == null || semesterSubjects.any { sub -> sub.id == it.subjectId } } else allActivePdfFiles.filter { it.subjectId == sid }
            }
            LibraryFilterMode.TRASH -> trashedPdfFiles
        }
    }

    val visibleDocs = remember(
        scopeDocs,
        searchQuery,
        sortOrder, recentIds,
    ) {
        val q = searchQuery.trim()
        val filtered = scopeDocs.filter { doc ->
            q.isEmpty() || doc.displayName.contains(q, ignoreCase = true)
        }
        when (sortOrder) {
            LibraryDocSortOrder.OPENED -> {
                val byId = filtered.associateBy { it.id }
                recentIds.mapNotNull { byId[it] }.take(12)
            }
            LibraryDocSortOrder.RECENT -> filtered.sortedByDescending { it.addedAtMillis }
            LibraryDocSortOrder.NAME -> filtered.sortedBy { it.displayName.lowercase() }
            LibraryDocSortOrder.PAGES -> filtered.sortedByDescending { it.pageCount }
        }
    }

    val hasActiveNarrowingFilters = searchQuery.isNotBlank() || sortOrder == LibraryDocSortOrder.OPENED
    val taskLabel = if (isAr) "مركز المعالجة" else com.example.core.uiLabel("Background Task Center")
    val quickLabel = if (isAr) "إجراءات سريعة" else com.example.core.uiLabel("Quick Study Tools")
    if (showCommands) {
        val commands = mutableListOf<Pair<String, () -> Unit>>()
        commands.add(taskLabel to { if (onOpenTaskCenter != null) onOpenTaskCenter() else showProcessing = true })
        commands.add((if (isAr) "فُتحت مؤخراً" else com.example.core.uiLabel("Recent Materials")) to {
            sortOrder = LibraryDocSortOrder.OPENED
            showFilterSortBar = true
        })
        if (filterMode != LibraryFilterMode.TRASH) {
            commands.add((if (isAr) "استيراد PDF" else com.example.core.uiLabel("Import PDF")) to { onImportPdf(targetSubjectIdForNew) })
            commands.add((if (isAr) "ملاحظة سريعة" else com.example.core.uiLabel("Quick Note")) to { onCreateQuickNote(targetSubjectIdForNew) })
            commands.add((if (isAr) "مادة جديدة" else com.example.core.uiLabel("New Subject")) to createSubjectInScope)
        }
        if (onOpenSettings != null) commands.add(strings.navSettings to onOpenSettings)
        if (onOpenSolver != null) commands.add((if (isAr) "حل الواجبات" else com.example.core.uiLabel("Solver")) to onOpenSolver)
        if (onOpenPlans != null) commands.add((if (isAr) "الاشتراكات" else com.example.core.uiLabel("Plans")) to onOpenPlans)
        LibraryCommands(quickLabel, commands, isAr) { showCommands = false }
    }
    if (showProcessing) LibraryProcessingDialog(taskLabel, backgroundTasks, isAr, retryTask, cancelTask) { showProcessing = false }

    val emptyReason = when {
        visibleDocs.isNotEmpty() -> null
        filterMode == LibraryFilterMode.TRASH && !hasActiveNarrowingFilters -> LibraryEmptyReason.EMPTY_TRASH
        scopeDocs.isNotEmpty() && hasActiveNarrowingFilters -> LibraryEmptyReason.NO_SEARCH_OR_FILTER_MATCH
        filterMode == LibraryFilterMode.UNFILED -> LibraryEmptyReason.EMPTY_UNFILED
        filterMode == LibraryFilterMode.FOLDER -> LibraryEmptyReason.EMPTY_FOLDER
        else -> LibraryEmptyReason.EMPTY_LIBRARY
    }

    editingSemester?.let { folder ->
        com.example.ui.components.materials.SemesterFolderEditor(folder, subjects, isAr,
            onDismiss = { editingSemester = null },
            onSave = { updated ->
                val next = semesterFolders.filterNot { it.id == updated.id }.map {
                    it.copy(subjectIds = it.subjectIds - updated.subjectIds)
                } + updated
                onChangeSemesterFolders(SemesterFolder.encode(next))
                setFolderExpanded(updated.id, true)
                if (!editedSemesterFromSidebar) {
                    hasExplicitUserNav = true
                    semester = updated.id
                    selectedFolderId = subjects.firstOrNull { it.id in updated.subjectIds }?.id
                    filterMode = if (selectedFolderId == null) LibraryFilterMode.ALL_DOCUMENTS else LibraryFilterMode.FOLDER
                } else {
                    semester = null
                }
                editingSemester = null
            },
            onDelete = if (semesterFolders.any { it.id == folder.id }) ({
                onChangeSemesterFolders(SemesterFolder.encode(semesterFolders.filterNot { it.id == folder.id }))
                if (semester == folder.id) selectSemester(null)
                setFolderExpanded(folder.id, false)
                editingSemester = null
            }) else null)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ScholarSurfaces.canvas)
            .onGloballyPositioned { coords ->
                dragDropState.rootOriginInRoot = coords.positionInRoot()
            }
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize()
        ) {
            val compactLandscape = maxWidth > maxHeight && maxHeight < 480.dp
            val controlsHeight = (maxHeight * 0.38f).coerceAtLeast(56.dp)
            val isWideTablet = maxWidth >= 840.dp && !compactLandscape

            Row(modifier = Modifier.fillMaxSize()) {
                if (isWideTablet) {
                    AnimatedVisibility(
                        visible = isSidebarExpanded,
                        enter = expandHorizontally(
                            animationSpec = tween(260, easing = FastOutSlowInEasing)
                        ) + fadeIn(tween(200)),
                        exit = shrinkHorizontally(
                            animationSpec = tween(220, easing = FastOutSlowInEasing)
                        ) + fadeOut(tween(150))
                    ) {
                        MaterialsFolderSidebar(
                            strings = strings,
                            language = language,
                            subjects = subjects,
                            allActiveCount = allActivePdfFiles.size,
                            unfiledCount = unfiledDocs.size,
                            trashedCount = trashedPdfFiles.size,
                            docsPerSubject = docsPerSubject,
                            filterMode = filterMode,
                            selectedFolderId = selectedFolderId,
                            onSelectUnfiled = {
                                hasExplicitUserNav = true
                                semester = null
                                filterMode = LibraryFilterMode.UNFILED
                                selectedFolderId = null
                                onNavigationStateChanged?.invoke(LibraryFilterMode.UNFILED, null)
                            },
                            onSelectAll = {
                                hasExplicitUserNav = true
                                semester = null
                                filterMode = LibraryFilterMode.ALL_DOCUMENTS
                                selectedFolderId = null
                                onNavigationStateChanged?.invoke(LibraryFilterMode.ALL_DOCUMENTS, null)
                            },
                            onSelectTrash = {
                                hasExplicitUserNav = true
                                semester = null
                                filterMode = LibraryFilterMode.TRASH
                                selectedFolderId = null
                                onNavigationStateChanged?.invoke(LibraryFilterMode.TRASH, null)
                            },
                            onSelectFolder = { sid ->
                                hasExplicitUserNav = true
                                semester = null
                                filterMode = LibraryFilterMode.FOLDER
                                selectedFolderId = sid
                                SemesterFolder.findParentFolderId(semesterFolders, sid)?.let {
                                    setFolderExpanded(it, true)
                                }
                                onNavigationStateChanged?.invoke(LibraryFilterMode.FOLDER, sid)
                            },
                            onCreateFolder = {
                                if (onCreateFolderInSemester != null) onCreateFolderInSemester(null)
                                else onCreateFolder()
                            },
                            onOpenSubjectWorkspace = { subj ->
                                hasExplicitUserNav = true
                                onNavigationStateChanged?.invoke(filterMode, selectedFolderId)
                                onOpenSubjectWorkspace(subj)
                            },
                            onOpenSubjectTools = onOpenSubjectTools,
                            onEditFolder = onEditFolder,
                            onRequestDeleteFolder = { folderToConfirmDelete = it },
                            onCollapseSidebar = { isSidebarExpanded = false },
                            onOpenPlans = onOpenPlans,
                            onOpenSolver = onOpenSolver,
                            onOpenSettings = onOpenSettings,
                            hoveredDropTargetId = dragDropState.hoveredTargetId,
                            onRegisterDropZone = { zoneKey, bounds ->
                                dragDropState.registerDropZone(zoneKey, bounds)
                            },
                            onUnregisterDropZone = { zoneKey ->
                                dragDropState.unregisterDropZone(zoneKey)
                            },
                            onUnregisterDropZonesPrefix = { prefix ->
                                dragDropState.unregisterDropZonesWithPrefix(prefix)
                            },
                            semesterFolders = semesterFolders,
                            expandedFolderIds = expandedFolderIds,
                            onToggleFolderExpanded = { fid -> toggleFolderExpanded(fid) },
                            onCreateSemesterFolder = {
                                editedSemesterFromSidebar = true
                                editingSemester = SemesterFolder(java.util.UUID.randomUUID().toString(), "", emptySet())
                            },
                            onEditSemesterFolder = { folder ->
                                editedSemesterFromSidebar = true
                                editingSemester = folder
                            },
                            onDeleteSemesterFolder = { folder ->
                                semesterFolderToConfirmDelete = folder
                            },
                            onCreateSubjectInSemester = { folderId ->
                                setFolderExpanded(folderId, true)
                                if (onCreateFolderInSemester != null) onCreateFolderInSemester(folderId)
                                else onCreateFolder()
                            },
                            onRequestMoveSubjectToFolder = { subject ->
                                subjectToMoveFolder = subject
                            },
                            onMoveSubjectToSemester = { subject, targetFolderId ->
                                assignSubjectToFolder(subject.id, targetFolderId)
                            },
                            draggingSubjectId = dragDropState.draggingSubject?.id,
                            draggingSubjectSourceFolderId = dragDropState.draggingSubjectSourceFolderId,
                            hoveredFolderDropTargetId = dragDropState.hoveredFolderTargetId,
                            onRegisterFolderDropZone = { zoneKey, bounds ->
                                dragDropState.registerFolderDropZone(zoneKey, bounds)
                            },
                            onUnregisterFolderDropZone = { zoneKey ->
                                dragDropState.unregisterFolderDropZone(zoneKey)
                            },
                            onUnregisterFolderDropZonesPrefix = { prefix ->
                                dragDropState.unregisterFolderDropZonesWithPrefix(prefix)
                            },
                            onSubjectDragStart = { subject, sourceFolderId, rootPos ->
                                dragDropState.startSubjectDrag(subject, sourceFolderId, rootPos)
                            },
                            onSubjectDragMove = { rootPos ->
                                dragDropState.updateDragPosition(rootPos)
                            },
                            onSubjectDragEnd = {
                                dragDropState.endSubjectDrag()?.let { (subject, targetFolderId) ->
                                    assignSubjectToFolder(subject.id, targetFolderId)
                                }
                            },
                            onSubjectDragCancel = {
                                dragDropState.cancelSubjectDrag()
                            }
                        )
                    }
                }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                if (!isWideTablet) {
                    com.example.ui.components.materials.SemesterFolderBar(
                        folders = semesterFolders, selectedId = semester, isAr = isAr,
                        onSelect = ::selectSemester,
                        onEdit = {
                            editedSemesterFromSidebar = false
                            editingSemester = it
                        },
                        onCreate = {
                            editedSemesterFromSidebar = false
                            editingSemester = SemesterFolder(java.util.UUID.randomUUID().toString(), "", emptySet())
                        }
                    )
                }
                // Header & Unified Library Controls
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (compactLandscape) Modifier.heightIn(max = controlsHeight)
                            .verticalScroll(rememberScrollState()) else Modifier)
                        .padding(horizontal = ScholarSpacing.md, vertical = if (compactLandscape) 2.dp else 10.dp),
                    verticalArrangement = Arrangement.spacedBy(if (compactLandscape) 2.dp else 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isWideTablet && !isSidebarExpanded) {
                            IconButton(
                                onClick = { isSidebarExpanded = true },
                                modifier = Modifier
                                    .size(ScholarSizes.minTouchTarget)
                                    .testTag("sidebar_expand_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ViewSidebar,
                                    contentDescription = if (isAr) "إظهار القائمة" else com.example.core.uiLabel("Show sidebar"),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            val headerTitle = when (filterMode) {
                                LibraryFilterMode.UNFILED -> if (isAr) "غير موزع" else com.example.core.uiLabel("Unfiled")
                                LibraryFilterMode.ALL_DOCUMENTS -> strings.navMaterials
                                LibraryFilterMode.TRASH -> if (isAr) "سلة المحذوفات" else com.example.core.uiLabel("Trash")
                                LibraryFilterMode.FOLDER -> activeSubjectFolder?.title ?: strings.navMaterials
                            }
                            Text(
                                text = headerTitle,
                                modifier = Modifier.readerEntrance(headerTitle).then(
                                    if (isWideTablet || activeSubjectFolder == null) Modifier
                                    else Modifier.clickable { phoneActions = activeSubjectFolder }),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        phoneActions?.let { subject ->
                            var open by remember(subject.id) { mutableStateOf(true) }
                            LaunchedEffect(open) { if (!open) phoneActions = null }
                            Box {
                                KnowraMenu(open, { open = false }) {
                                    KnowraMenuItem(
                                        text = { Text(if (isAr) "استكمال الدراسة" else com.example.core.uiLabel("Resume study")) },
                                        leadingIcon = { Icon(Icons.Rounded.School, null) },
                                        onClick = {
                                            open = false
                                            hasExplicitUserNav = true
                                            onNavigationStateChanged?.invoke(filterMode, selectedFolderId)
                                            onOpenSubjectWorkspace(subject)
                                        }
                                    )
                                    if (onOpenSubjectTools != null) KnowraMenuItem(
                                        text = { Text(if (isAr) "أدوات المادة" else com.example.core.uiLabel("Subject tools")) },
                                        leadingIcon = { Icon(Icons.Rounded.Settings, null) },
                                        onClick = { open = false; onOpenSubjectTools(subject) }
                                    )
                                    KnowraMenuItem(
                                        text = { Text(if (isAr) "تعديل المادة" else com.example.core.uiLabel("Edit subject")) },
                                        leadingIcon = { Icon(ReaderIcons.PencilLine, null) },
                                        onClick = { open = false; onEditFolder(subject) }
                                    )
                                    KnowraMenuItem(
                                        text = { Text(if (isAr) "حذف المادة" else com.example.core.uiLabel("Delete subject"), color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = { Icon(ReaderIcons.Trash, null, tint = MaterialTheme.colorScheme.error) },
                                        onClick = { open = false; folderToConfirmDelete = subject }
                                    )
                                }
                            }
                        }
                        PlanMeter(planUserId, isAr)
                        if (onOpenAccount != null) {
                            IconButton(
                                onClick = onOpenAccount,
                                modifier = Modifier
                                    .size(ScholarSizes.minTouchTarget)
                                    .testTag("library_account_button")
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (isSignedIn) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    },
                                    border = studioHairlineBorder(if (isSignedIn) 0.9f else 0.7f),
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        AccountAvatar(accountName, accountPhoto,
                                            accountName ?: strings.signInWithGoogle)
                                    }
                                }
                            }
                        }

                        if (filterMode == LibraryFilterMode.TRASH && trashedPdfFiles.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { showEmptyTrashConfirm = true },
                                shape = RoundedCornerShape(ScholarRadius.md),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                modifier = Modifier
                                    .heightIn(min = ScholarSizes.minTouchTarget)
                                    .testTag("library_empty_trash_button")
                            ) {
                                Icon(ReaderIcons.Trash, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isAr) "إفراغ السلة" else com.example.core.uiLabel("Empty Trash"),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                layoutMode = if (layoutMode == LibraryLayoutMode.GRID) {
                                    LibraryLayoutMode.LIST
                                } else {
                                    LibraryLayoutMode.GRID
                                }
                            },
                            modifier = Modifier
                                .size(ScholarSizes.minTouchTarget)
                                .testTag("library_layout_toggle")
                        ) {
                            Icon(
                                imageVector = if (layoutMode == LibraryLayoutMode.GRID) {
                                    Icons.AutoMirrored.Rounded.ViewList
                                } else {
                                    ReaderIcons.Grid2x2
                                },
                                contentDescription = if (layoutMode == LibraryLayoutMode.GRID) {
                                    if (isAr) "عرض كقائمة" else com.example.core.uiLabel("List view")
                                } else {
                                    if (isAr) "عرض كشبكة" else com.example.core.uiLabel("Grid view")
                                }
                            )
                        }

                        Box {
                            Button(
                                onClick = { showCreateMenu = true },
                                shape = RoundedCornerShape(ScholarRadius.md),
                                contentPadding = PaddingValues(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.xs),
                                modifier = Modifier
                                    .heightIn(min = ScholarSizes.minTouchTarget)
                                    .tourAnchor(StudyTour.ADD, isAr)
                                    .testTag("library_plus_create_button")
                            ) {
                                Icon(ReaderIcons.Plus, contentDescription = null, modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = addTurn.value })
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isAr) "إضافة" else com.example.core.uiLabel("Add"),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            CreationPlusDropdownMenu(
                                expanded = showCreateMenu,
                                language = language,
                                onDismiss = { showCreateMenu = false },
                                onCreateQuickNote = { showQuickNoteSubjectDialog = true },
                                onCreateWhiteboard = { showNewWhiteboardDialog = true },
                                onCreateNotebook = { showNewNotebookDialog = true },
                                onCreateFolder = createSubjectInScope,
                                onImportImages = { onImportImages(targetSubjectIdForNew) },
                                onImportPdf = { onImportPdf(targetSubjectIdForNew) },
                                onImportOfficeOrEpub = { onImportOfficeOrEpub(targetSubjectIdForNew) }
                            )
                        }
                    }

                    // Phone-only clean Scope & Subjects bar
                    if (!isWideTablet) {
                        MaterialsPhoneScopeAndFoldersBar(
                            onSubjectOptions = { phoneActions = it },
                            strings = strings,
                            language = language,
                            subjects = semesterSubjects,
                            allActiveCount = allActivePdfFiles.size,
                            unfiledCount = unfiledDocs.size,
                            trashedCount = trashedPdfFiles.size,
                            docsPerSubject = docsPerSubject,
                            filterMode = filterMode,
                            selectedFolderId = selectedFolderId,
                            onSelectUnfiled = {
                                hasExplicitUserNav = true
                                filterMode = LibraryFilterMode.UNFILED
                                selectedFolderId = null
                                onNavigationStateChanged?.invoke(LibraryFilterMode.UNFILED, null)
                            },
                            onSelectAll = {
                                hasExplicitUserNav = true
                                filterMode = LibraryFilterMode.ALL_DOCUMENTS
                                selectedFolderId = null
                                onNavigationStateChanged?.invoke(LibraryFilterMode.ALL_DOCUMENTS, null)
                            },
                            onSelectFoldersTab = {
                                if (semesterSubjects.isNotEmpty()) {
                                    hasExplicitUserNav = true
                                    filterMode = LibraryFilterMode.FOLDER
                                    if (selectedFolderId == null || semesterSubjects.none { it.id == selectedFolderId }) {
                                        selectedFolderId = semesterSubjects.first().id
                                    }
                                    onNavigationStateChanged?.invoke(LibraryFilterMode.FOLDER, selectedFolderId)
                                } else {
                                    createSubjectInScope()
                                }
                            },
                            onSelectTrash = {
                                hasExplicitUserNav = true
                                filterMode = LibraryFilterMode.TRASH
                                selectedFolderId = null
                                onNavigationStateChanged?.invoke(LibraryFilterMode.TRASH, null)
                            },
                            onSelectFolder = { sid ->
                                hasExplicitUserNav = true
                                filterMode = LibraryFilterMode.FOLDER
                                selectedFolderId = sid
                                onNavigationStateChanged?.invoke(LibraryFilterMode.FOLDER, sid)
                            },
                            onCreateFolder = createSubjectInScope,
                            hoveredDropTargetId = dragDropState.hoveredTargetId,
                            onRegisterDropZone = { zoneKey, bounds ->
                                dragDropState.registerDropZone(zoneKey, bounds)
                            },
                            onUnregisterDropZonesPrefix = { prefix ->
                                dragDropState.unregisterDropZonesWithPrefix(prefix)
                            }
                        )
                    }

                    // Single Unified Search Bar + Filter/Sort Trigger
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(onClick = { showCommands = true }, modifier = Modifier.testTag("library_commands")) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = quickLabel)
                        }
                        ScholarSearchBar(
                            value = searchQuery,
                            onValueChange = { next ->
                                searchQuery = next
                                onGlobalSearchQueryChanged(next)
                            },
                            placeholder = if (isAr) "ابحث في الملفات ومحتوى الصفحات..." else "${com.example.core.uiLabel("Search files & page contents")}...",
                            clearContentDescription = strings.cancel,
                            testTag = "library_search_input",
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = { showFilterSortBar = !showFilterSortBar },
                            shape = RoundedCornerShape(ScholarRadius.md),
                            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 3.dp),
                            modifier = Modifier.testTag("library_filter_sort_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (isAr) "ترتيب" else com.example.core.uiLabel("Sort"), style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                    }

                    // Cross-subject full-text PDF content search results
                    if (searchQuery.trim().length >= 2 && (isGlobalSearching || !globalSearchResults?.items.isNullOrEmpty())) {
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.md),
                            color = ScholarSurfaces.supporting,
                            border = studioHairlineBorder(0.65f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("library_global_search_results")
                        ) {
                            Column(
                                modifier = Modifier.padding(ScholarSpacing.xs),
                                verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isAr) "نتائج البحث داخل الصفحات" else com.example.core.uiLabel("Matches Inside Pages"),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (isGlobalSearching) {
                                        Text(
                                            text = if (isAr) "جارٍ البحث..." else "${com.example.core.uiLabel("Searching")}...",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        Text(
                                            text = "${globalSearchResults?.items?.size ?: 0}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                globalSearchResults?.items?.take(4)?.forEach { hit ->
                                    Surface(
                                        onClick = { onOpenGlobalSearchResult(hit) },
                                        shape = RoundedCornerShape(ScholarRadius.sm),
                                        color = ScholarSurfaces.content,
                                        border = studioHairlineBorder(0.45f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = ScholarSpacing.xs, vertical = ScholarSpacing.xs),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = hit.citationLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = hit.snippet,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = showFilterSortBar) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .testTag("library_sort_bar"),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                LibraryDocSortOrder.entries.forEach { option ->
                                    val label = when (option) {
                                        LibraryDocSortOrder.OPENED -> if (isAr) "فُتحت مؤخراً" else com.example.core.uiLabel("Recent Materials")
                                        LibraryDocSortOrder.RECENT -> if (isAr) "الأحدث" else com.example.core.uiLabel("Recent")
                                        LibraryDocSortOrder.NAME -> if (isAr) "الاسم" else com.example.core.uiLabel("Name")
                                        LibraryDocSortOrder.PAGES -> if (isAr) "الصفحات" else com.example.core.uiLabel("Pages")
                                    }
                                    FilterChip(
                                        selected = sortOrder == option,
                                        onClick = { sortOrder = option },
                                        label = { Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                                        modifier = Modifier
                                            .testTag("library_sort_${option.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }

                    // Ingestion Progress Indicator
                    if (ingestionProgress != null) {
                        val stageTitle = when (ingestionProgress.stage) {
                            IngestionStage.COPYING -> strings.ingestStageCopying
                            IngestionStage.VALIDATING -> strings.ingestStageValidating
                            IngestionStage.EXTRACTING -> strings.ingestStageExtracting
                            IngestionStage.VISION_OCR -> strings.ingestStageOcr
                            IngestionStage.CHUNKING -> strings.ingestStageChunking
                            IngestionStage.COMPLETE -> strings.ingestStageComplete
                        }
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.md),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("library_ingestion_progress")
                        ) {
                            Column(
                                modifier = Modifier.padding(ScholarSpacing.md),
                                verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
                            ) {
                                Text(
                                    text = "${ingestionProgress.currentFileName} (${ingestionProgress.currentFileIndex}/${ingestionProgress.totalFiles}) • $stageTitle",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                LinearProgressIndicator(
                                    progress = { ingestionProgress.fraction.coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(ScholarRadius.pill))
                                )
                            }
                        }
                    }

                    // Status / Error Banner
                    if (!statusBanner.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.md),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.xs),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = statusBanner,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = onDismissBanner,
                                    modifier = Modifier.size(ScholarSizes.minTouchTarget)
                                ) {
                                    Icon(ReaderIcons.X, contentDescription = strings.cancel)
                                }
                            }
                        }
                    }
                }

                ScholarHairlineDivider()

                // One lazy list per selection, with no outgoing duplicate thumbnail work.
                val folderKey = Triple(filterMode, selectedFolderId, layoutMode)
                Box(Modifier.weight(1f).fillMaxWidth().readerEntrance(folderKey)) {
                    val currentFilter = filterMode
                    val currentLayout = layoutMode
                    val currentFolder = if (currentFilter == LibraryFilterMode.FOLDER) activeSubjectFolder else null
                    if (emptyReason != null) {
                        MaterialsEmptyState(
                            reason = emptyReason,
                            folderTitle = currentFolder?.title,
                            language = language,
                            onCreateOrImport = { showCreateMenu = true },
                            onImportPdf = { onImportPdf(targetSubjectIdForNew) },
                            onClearFilters = {
                                sortOrder = LibraryDocSortOrder.RECENT
                                onGlobalSearchQueryChanged("")
                                searchQuery = ""
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (currentLayout == LibraryLayoutMode.GRID) {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 168.dp),
                            contentPadding = PaddingValues(ScholarSpacing.md),
                            horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("library_documents_grid")
                        ) {
                            items(visibleDocs, key = { it.id }) { doc ->
                                val folder = subjectsById[doc.subjectId]
                                val folderName = folder?.title ?: if (isAr) "غير موزع" else com.example.core.uiLabel("Unfiled")
                                val folderAccent = if (folder != null) {
                                    subjectFolderColor(folder.colorIndex)
                                } else {
                                    MaterialTheme.colorScheme.outline
                                }
                                val targetSid = folder?.id ?: UNFILED_SUBJECT_ID
                                val locked = remember(doc.id, cardRevision) { cardPrefs.getBoolean("lock:${doc.id}", false) }
                                val cover = remember(doc.id, doc.pageCount, cardRevision) {
                                    cardPrefs.getInt("cover:${doc.id}", 1).coerceIn(1, doc.pageCount.coerceAtLeast(1))
                                }

                                LibraryDocumentGridCard(
                                    doc = doc,
                                    folderName = folderName,
                                    folderAccent = folderAccent,
                                    isTrashMode = currentFilter == LibraryFilterMode.TRASH,
                                    language = language,
                                    strings = strings,
                                    onOpen = {
                                        hasExplicitUserNav = true
                                        onNavigationStateChanged?.invoke(filterMode, selectedFolderId)
                                        onOpenDocument(targetSid, doc.id)
                                    },
                                    locked = locked,
                                    authorize = { action -> if (locked) confirmDevice(action) else action() },
                                    pdfAction = if (doc.docFormat.equals("PDF", true)) ({ name -> pdfCommand(doc, name) }) else null,
                                    onRename = { docToRename = doc },
                                    onMoveToSubject = { docToMove = doc },
                                    onMoveToTrash = { trashDocument(doc) },
                                    onRestore = { onRestoreFromTrash(doc) },
                                    onDeletePermanently = { docToConfirmDelete = doc },
                                    thumbnailContent = { thumbModifier ->
                                        DocumentThumbnailPreview(
                                            doc = doc,
                                            pdfPageRenderer = pdfPageRenderer,
                                            cover = cover,
                                            modifier = thumbModifier
                                        )
                                    },
                                    isBeingDragged = dragDropState.draggingDoc?.id == doc.id,
                                    onDragStart = { startedDoc, rootOffset ->
                                        dragDropState.startDrag(startedDoc, rootOffset)
                                    },
                                    onDragMovePosition = { rootPos ->
                                        dragDropState.updateDragPosition(rootPos)
                                    },
                                    onDragEnd = {
                                        dragDropState.endDrag()?.let { (droppedDoc, dropTargetSid) ->
                                            onMoveDocumentToSubject(droppedDoc, dropTargetSid)
                                        }
                                    },
                                    onDragCancel = {
                                        dragDropState.cancelDrag()
                                    }
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(ScholarSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("library_documents_list")
                        ) {
                            items(visibleDocs, key = { it.id }) { doc ->
                                val folder = subjectsById[doc.subjectId]
                                val folderName = folder?.title ?: if (isAr) "غير موزع" else com.example.core.uiLabel("Unfiled")
                                val folderAccent = if (folder != null) {
                                    subjectFolderColor(folder.colorIndex)
                                } else {
                                    MaterialTheme.colorScheme.outline
                                }
                                val targetSid = folder?.id ?: UNFILED_SUBJECT_ID
                                val locked = remember(doc.id, cardRevision) { cardPrefs.getBoolean("lock:${doc.id}", false) }
                                val cover = remember(doc.id, doc.pageCount, cardRevision) {
                                    cardPrefs.getInt("cover:${doc.id}", 1).coerceIn(1, doc.pageCount.coerceAtLeast(1))
                                }

                                LibraryDocumentListRow(
                                    doc = doc,
                                    folderName = folderName,
                                    folderAccent = folderAccent,
                                    isTrashMode = currentFilter == LibraryFilterMode.TRASH,
                                    language = language,
                                    strings = strings,
                                    onOpen = {
                                        hasExplicitUserNav = true
                                        onNavigationStateChanged?.invoke(filterMode, selectedFolderId)
                                        onOpenDocument(targetSid, doc.id)
                                    },
                                    locked = locked,
                                    authorize = { action -> if (locked) confirmDevice(action) else action() },
                                    pdfAction = if (doc.docFormat.equals("PDF", true)) ({ name -> pdfCommand(doc, name) }) else null,
                                    onRename = { docToRename = doc },
                                    onMoveToSubject = { docToMove = doc },
                                    onMoveToTrash = { trashDocument(doc) },
                                    onRestore = { onRestoreFromTrash(doc) },
                                    onDeletePermanently = { docToConfirmDelete = doc },
                                    thumbnailContent = { thumbModifier ->
                                        DocumentThumbnailPreview(
                                            doc = doc,
                                            pdfPageRenderer = pdfPageRenderer,
                                            cover = cover,
                                            modifier = thumbModifier
                                        )
                                    },
                                    isBeingDragged = dragDropState.draggingDoc?.id == doc.id,
                                    onDragStart = { startedDoc, rootOffset ->
                                        dragDropState.startDrag(startedDoc, rootOffset)
                                    },
                                    onDragMovePosition = { rootPos ->
                                        dragDropState.updateDragPosition(rootPos)
                                    },
                                    onDragEnd = {
                                        dragDropState.endDrag()?.let { (droppedDoc, dropTargetSid) ->
                                            onMoveDocumentToSubject(droppedDoc, dropTargetSid)
                                        }
                                    },
                                    onDragCancel = {
                                        dragDropState.cancelDrag()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
        }

        DragDropFloatingSubjectDock(
            dragState = dragDropState,
            subjects = subjects,
            language = language,
            modifier = Modifier.align(Alignment.TopCenter)
        )
        DragDropFloatingGhostCard(
            dragState = dragDropState,
            subjectsById = subjectsById,
            language = language
        )
        DragDropFloatingSubjectGhostCard(
            dragState = dragDropState,
            foldersById = remember(semesterFolders) { semesterFolders.associateBy { it.id } },
            language = language
        )
    }

    if (showQuickNoteSubjectDialog) {
        QuickNoteSubjectDestinationDialog(
            subjects = subjects,
            initialSubjectId = targetSubjectIdForNew ?: UNFILED_SUBJECT_ID,
            language = language,
            onCreateSubjectClick = {
                showQuickNoteSubjectDialog = false
                createSubjectInScope()
            },
            onDismiss = { showQuickNoteSubjectDialog = false },
            onConfirm = { chosenSubjectId ->
                showQuickNoteSubjectDialog = false
                hasExplicitUserNav = true
                onNavigationStateChanged?.invoke(filterMode, selectedFolderId)
                onCreateQuickNote(chosenSubjectId)
            }
        )
    }

    if (showNewWhiteboardDialog) {
        var whiteboardTargetSubjectId by remember(targetSubjectIdForNew) {
            mutableStateOf(targetSubjectIdForNew ?: UNFILED_SUBJECT_ID)
        }
        NewNotebookCreatorDialog(
            isWhiteboard = true,
            language = language,
            subjects = subjects,
            initialSubjectId = whiteboardTargetSubjectId,
            onSelectTargetSubject = { whiteboardTargetSubjectId = it },
            onDismiss = { showNewWhiteboardDialog = false },
            onConfirm = { title, template, color, _ ->
                showNewWhiteboardDialog = false
                hasExplicitUserNav = true
                onNavigationStateChanged?.invoke(filterMode, selectedFolderId)
                onCreateWhiteboard(whiteboardTargetSubjectId, title, template, color)
            }
        )
    }

    if (showNewNotebookDialog) {
        var notebookTargetSubjectId by remember(targetSubjectIdForNew) {
            mutableStateOf(targetSubjectIdForNew ?: UNFILED_SUBJECT_ID)
        }
        NewNotebookCreatorDialog(
            isWhiteboard = false,
            language = language,
            subjects = subjects,
            initialSubjectId = notebookTargetSubjectId,
            onSelectTargetSubject = { notebookTargetSubjectId = it },
            onDismiss = { showNewNotebookDialog = false },
            onConfirm = { title, template, color, count ->
                showNewNotebookDialog = false
                hasExplicitUserNav = true
                onNavigationStateChanged?.invoke(filterMode, selectedFolderId)
                onCreateNotebook(notebookTargetSubjectId, title, template, color, count)
            }
        )
    }

    docToRename?.let { targetDoc ->
        RenameDocumentDialog(
            initialTitle = targetDoc.displayName,
            language = language,
            strings = strings,
            onDismiss = { docToRename = null },
            onConfirm = { newName ->
                onRenameDocument(targetDoc, newName)
                docToRename = null
            }
        )
    }

    docToConfirmDelete?.let { targetDoc ->
        ConfirmPermanentDeleteDialog(
            documentTitle = targetDoc.displayName,
            language = language,
            strings = strings,
            onDismiss = { docToConfirmDelete = null },
            onConfirm = {
                onDeletePermanently(targetDoc)
                docToConfirmDelete = null
            }
        )
    }

    folderToConfirmDelete?.let { folder ->
        ConfirmDeleteFolderDialog(
            subject = folder,
            docCount = docsPerSubject[folder.id] ?: 0,
            language = language,
            strings = strings,
            onDismiss = { folderToConfirmDelete = null },
            onConfirm = {
                onDeleteFolder(folder)
                if (selectedFolderId == folder.id) {
                    selectedFolderId = null
                    filterMode = LibraryFilterMode.UNFILED
                    hasExplicitUserNav = true
                    onNavigationStateChanged?.invoke(LibraryFilterMode.UNFILED, null)
                }
                folderToConfirmDelete = null
            }
        )
    }

    docToMove?.let { movingDoc ->
        MoveDocumentToSubjectDialog(
            documentTitle = movingDoc.displayName,
            folders = semesterFolders,
            currentSubjectId = if (movingDoc.subjectId.isBlank() || movingDoc.subjectId == UNFILED_SUBJECT_ID) {
                UNFILED_SUBJECT_ID
            } else {
                movingDoc.subjectId
            },
            subjects = subjects,
            language = language,
            strings = strings,
            onDismiss = { docToMove = null },
            onSelectTarget = { targetSubjectId ->
                onMoveDocumentToSubject(movingDoc, targetSubjectId)
                docToMove = null
            }
        )
    }

    if (showEmptyTrashConfirm) {
        ConfirmEmptyTrashDialog(
            trashedCount = trashedPdfFiles.size,
            language = language,
            strings = strings,
            onDismiss = { showEmptyTrashConfirm = false },
            onConfirm = {
                onEmptyTrash()
                showEmptyTrashConfirm = false
            }
        )
    }

    subjectToMoveFolder?.let { movingSubject ->
        MoveSubjectToFolderDialog(
            subject = movingSubject,
            currentFolderId = SemesterFolder.findParentFolderId(semesterFolders, movingSubject.id),
            folders = semesterFolders,
            isAr = isAr,
            strings = strings,
            onDismiss = { subjectToMoveFolder = null },
            onSelectFolder = { targetFolderId ->
                assignSubjectToFolder(movingSubject.id, targetFolderId)
                subjectToMoveFolder = null
            }
        )
    }

    semesterFolderToConfirmDelete?.let { folder ->
        AlertDialog(
            onDismissRequest = { semesterFolderToConfirmDelete = null },
            title = {
                Text(
                    text = if (isAr) "حذف المجلد «${folder.name}»؟" else "${com.example.core.uiLabel("Delete folder")} \"${folder.name}\"?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isAr) {
                        "سيتم حذف المجلد الرئيسي فقط، وستبقى جميع المواد وملفاتها محفوظة خارج المجلد."
                    } else {
                        "${com.example.core.uiLabel("Only the parent folder will be removed. All subjects and their files will remain intact")}."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onChangeSemesterFolders(SemesterFolder.encode(semesterFolders.filterNot { it.id == folder.id }))
                        if (semester == folder.id) selectSemester(null)
                        setFolderExpanded(folder.id, false)
                        semesterFolderToConfirmDelete = null
                    },
                    modifier = Modifier
                        .heightIn(min = ScholarSizes.minTouchTarget)
                        .testTag("confirm_delete_semester_folder")
                ) {
                    Text(strings.delete)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { semesterFolderToConfirmDelete = null },
                    modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                ) {
                    Text(strings.cancel)
                }
            }
        )
    }
}

@Composable
private fun MoveDocumentToSubjectDialog(
    folders: List<SemesterFolder>,
    documentTitle: String,
    currentSubjectId: String,
    subjects: List<StudySubject>,
    language: AppLanguage,
    strings: StudyStrings,
    onDismiss: () -> Unit,
    onSelectTarget: (String) -> Unit
) {
    val isAr = language == AppLanguage.AR
    AlertDialog(
        icon = { DialogBadge(ReaderIcons.FolderInput) },
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(28.dp),
        containerColor = ScholarSurfaces.content,
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isAr) "نقل الملف إلى مادة" else com.example.core.uiLabel("Move Document to Subject"),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = documentTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
                ) {
                    item(key = UNFILED_SUBJECT_ID) {
                        val isCurrent = currentSubjectId == UNFILED_SUBJECT_ID
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.md),
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                            } else {
                                ScholarSurfaces.supporting
                            },
                            border = studioHairlineBorder(0.6f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = ScholarSizes.minTouchTarget)
                                .clip(RoundedCornerShape(ScholarRadius.md))
                                .clickable { onSelectTarget(UNFILED_SUBJECT_ID) }
                                .testTag("move_target_unfiled")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.xs),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BookmarkBorder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = if (isAr) "غير موزع" else com.example.core.uiLabel("Unfiled"),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isCurrent) {
                                    Icon(
                                        imageVector = ReaderIcons.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                    items(subjects, key = { it.id }) { subject ->
                        val isCurrent = currentSubjectId == subject.id
                        val accent = subjectFolderColor(subject.colorIndex)
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.md),
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                            } else {
                                ScholarSurfaces.supporting
                            },
                            border = studioHairlineBorder(0.6f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = ScholarSizes.minTouchTarget)
                                .clip(RoundedCornerShape(ScholarRadius.md))
                                .clickable { onSelectTarget(subject.id) }
                                .testTag("move_target_${subject.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.xs),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
                            ) {
                                Icon(
                                    imageVector = ReaderIcons.Folder,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = folders.firstOrNull { subject.id in it.subjectIds }
                                        ?.let { "${it.name}  /  ${subject.title}" } ?: subject.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isCurrent) {
                                    Icon(
                                        imageVector = ReaderIcons.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
            ) {
                Text(strings.cancel)
            }
        }
    )
}

@Composable
private fun DocumentThumbnailPreview(
    doc: PdfFileEntity,
    cover: Int = 1,
    pdfPageRenderer: PdfPageRenderer,
    modifier: Modifier = Modifier
) {
    val kindMeta = rememberDocumentKindMeta(doc)
    val cacheKey = remember(doc.id, doc.localPath, doc.contentHash, doc.pageCount, cover) {
        "${doc.id}:${doc.localPath}:${doc.contentHash}:${doc.pageCount}:$cover"
    }
    var bitmap by remember(cacheKey) { mutableStateOf(DocumentThumbnailMemoryCache.get(cacheKey)) }

    LaunchedEffect(doc.id, doc.localPath, cacheKey) {
        if (bitmap == null && doc.localPath.isNotBlank()) {
            // Skip transient folders when rapidly stepping through subjects.
            kotlinx.coroutines.delay(85)
            val rendered = withContext(thumbnailDispatcher) {
                runCatching {
                    val file = File(doc.localPath)
                    if (file.exists() && file.length() > 0L) {
                        if (cover == 1) pdfPageRenderer.renderThumbnailBitmap(file, 320)
                        else pdfPageRenderer.renderPageToBitmap(
                            file = file,
                            pageNumber = cover,
                            maxDimension = 420
                        )
                    } else null
                }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()
            }
            if (rendered != null) {
                DocumentThumbnailMemoryCache.put(cacheKey, rendered)
                bitmap = rendered
            }
        }
    }

    val safeBitmap = bitmap?.takeIf { !it.isRecycled }
    if (safeBitmap != null) {
        Image(
            bitmap = safeBitmap.asImageBitmap(),
            contentDescription = doc.displayName,
            contentScale = ContentScale.Fit,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(kindMeta.accent.copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = kindMeta.icon,
                contentDescription = doc.displayName,
                tint = kindMeta.accent,
                modifier = Modifier.size(38.dp)
            )
        }
    }
}
