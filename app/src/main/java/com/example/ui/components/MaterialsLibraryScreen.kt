package com.example.ui.components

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
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.automirrored.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.example.domain.core.ProcessingLifecycleStatus
import com.example.domain.pdf.IngestionProgress
import com.example.domain.pdf.IngestionStage
import com.example.domain.pdf.NotebookPaperColor
import com.example.domain.pdf.NotebookPaperTemplate
import com.example.domain.pdf.PdfPageRenderer
import com.example.domain.rag.UnifiedKnowledgeSearchItem
import com.example.domain.rag.UnifiedKnowledgeSearchResult
import com.example.ui.components.materials.ActiveFolderActionBanner
import com.example.ui.components.materials.ConfirmDeleteFolderDialog
import com.example.ui.components.materials.ConfirmEmptyTrashDialog
import com.example.ui.components.materials.ConfirmPermanentDeleteDialog
import com.example.ui.components.materials.DragDropFloatingGhostCard
import com.example.ui.components.materials.DragDropFloatingSubjectDock
import com.example.ui.components.materials.DragDropFloatingSubjectGhostCard
import com.example.ui.components.materials.LibraryDocHealthFilter
import com.example.ui.components.materials.LibraryDocSortOrder
import com.example.ui.components.materials.LibraryDocTypeFilter
import com.example.ui.components.materials.LibraryDocumentGridCard
import com.example.ui.components.materials.LibraryDocumentListRow
import com.example.ui.components.materials.LibraryEmptyReason
import com.example.ui.components.materials.LibraryFilterMode
import com.example.ui.components.materials.LibraryLayoutMode
import com.example.ui.components.materials.LibraryOverviewStrip
import com.example.ui.components.materials.MaterialsDragDropState
import com.example.ui.components.materials.MaterialsEmptyState
import com.example.ui.components.materials.MaterialsFolderSidebar
import com.example.ui.components.materials.MaterialsPhoneScopeAndFoldersBar
import com.example.ui.components.materials.MoveSubjectToFolderDialog
import com.example.ui.components.materials.QuickNoteSubjectDestinationDialog
import com.example.ui.components.materials.RenameDocumentDialog
import com.example.ui.components.materials.computeLibraryStatsSummary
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
    onRenameDocument: (PdfFileEntity, String) -> Unit = { _, _ -> },
    onMoveDocumentToSubject: (PdfFileEntity, String) -> Unit = { _, _ -> },
    onOpenSubjectTools: ((StudySubject) -> Unit)? = null,
    onOpenSolver: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    backgroundTasks: List<BackgroundTaskEntity> = emptyList(),
    selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH,
    planUserId: String? = null,
    aiUsageStats: AiUsageStats = AiUsageStats(),
    isSignedIn: Boolean = false,
    onOpenTaskCenter: (() -> Unit)? = null,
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
    var docTypeFilter by rememberSaveable { mutableStateOf(LibraryDocTypeFilter.ALL) }
    var healthFilter by rememberSaveable { mutableStateOf(LibraryDocHealthFilter.ALL) }
    var sortOrder by rememberSaveable { mutableStateOf(LibraryDocSortOrder.RECENT) }
    var showFilterSortBar by rememberSaveable { mutableStateOf(false) }

    var showCreateMenu by remember { mutableStateOf(false) }
    var showQuickNoteSubjectDialog by remember { mutableStateOf(false) }
    var showNewWhiteboardDialog by remember { mutableStateOf(false) }
    var showNewNotebookDialog by remember { mutableStateOf(false) }
    var docToRename by remember { mutableStateOf<PdfFileEntity?>(null) }
    var docToMove by remember { mutableStateOf<PdfFileEntity?>(null) }
    var docToConfirmDelete by remember { mutableStateOf<PdfFileEntity?>(null) }
    var folderToConfirmDelete by remember { mutableStateOf<StudySubject?>(null) }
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
    val libraryStats = remember(subjects, allActivePdfFiles, trashedPdfFiles) {
        computeLibraryStatsSummary(subjects, allActivePdfFiles, trashedPdfFiles)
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
        docTypeFilter,
        healthFilter,
        sortOrder,
        pipelineSnapshotsByDocId,
        filterMode
    ) {
        val q = searchQuery.trim()
        val filtered = scopeDocs.filter { doc ->
            val matchesQuery = q.isEmpty() || doc.displayName.contains(q, ignoreCase = true)
            if (!matchesQuery) return@filter false

            val kind = doc.documentKind.uppercase()
            val matchesType = when (docTypeFilter) {
                LibraryDocTypeFilter.ALL -> true
                LibraryDocTypeFilter.PDF ->
                    kind == "PDF" || (kind !in setOf("QUICK_NOTE", "WHITEBOARD", "NOTEBOOK", "IMAGE", "OFFICE", "EPUB"))
                LibraryDocTypeFilter.NOTES_AND_BOARDS -> kind in setOf("QUICK_NOTE", "WHITEBOARD", "NOTEBOOK")
                LibraryDocTypeFilter.OFFICE_AND_EPUB -> kind in setOf("OFFICE", "EPUB")
                LibraryDocTypeFilter.IMAGES -> kind == "IMAGE"
            }
            if (!matchesType) return@filter false

            if (filterMode == LibraryFilterMode.TRASH || healthFilter == LibraryDocHealthFilter.ALL) {
                true
            } else {
                val lifecycle = pipelineSnapshotsByDocId[doc.id]?.lifecycleStatus
                when (healthFilter) {
                    LibraryDocHealthFilter.ALL -> true
                    LibraryDocHealthFilter.READY ->
                        lifecycle == ProcessingLifecycleStatus.COMPLETED ||
                            (lifecycle == null && doc.status == "READY")
                    LibraryDocHealthFilter.PROCESSING ->
                        lifecycle in setOf(
                            ProcessingLifecycleStatus.WAITING,
                            ProcessingLifecycleStatus.EXTRACTING,
                            ProcessingLifecycleStatus.ANALYZING,
                            ProcessingLifecycleStatus.INDEXING,
                            ProcessingLifecycleStatus.PARTIALLY_READY
                        ) || (lifecycle == null && doc.status == "PROCESSING")
                    LibraryDocHealthFilter.NEEDS_ATTENTION ->
                        lifecycle in setOf(
                            ProcessingLifecycleStatus.COMPLETED_WITH_WARNINGS,
                            ProcessingLifecycleStatus.FAILED_RESUMABLE
                        ) || doc.status == "ERROR"
                }
            }
        }
        when (sortOrder) {
            LibraryDocSortOrder.RECENT -> filtered.sortedByDescending { it.addedAtMillis }
            LibraryDocSortOrder.NAME -> filtered.sortedBy { it.displayName.lowercase() }
            LibraryDocSortOrder.PAGES -> filtered.sortedByDescending { it.pageCount }
        }
    }

    val hasActiveNarrowingFilters = searchQuery.isNotBlank() ||
        docTypeFilter != LibraryDocTypeFilter.ALL ||
        healthFilter != LibraryDocHealthFilter.ALL

    val activeFilterCount = (if (docTypeFilter != LibraryDocTypeFilter.ALL) 1 else 0) +
        (if (healthFilter != LibraryDocHealthFilter.ALL) 1 else 0) +
        (if (sortOrder != LibraryDocSortOrder.RECENT) 1 else 0)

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
            .background(MaterialTheme.colorScheme.background)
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
                                    contentDescription = if (isAr) "إظهار القائمة" else "Show sidebar",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            val headerTitle = when (filterMode) {
                                LibraryFilterMode.UNFILED -> if (isAr) "غير موزع" else "Unfiled"
                                LibraryFilterMode.ALL_DOCUMENTS -> strings.navMaterials
                                LibraryFilterMode.TRASH -> if (isAr) "سلة المحذوفات" else "Trash"
                                LibraryFilterMode.FOLDER -> activeSubjectFolder?.title ?: strings.navMaterials
                            }
                            Text(
                                text = headerTitle,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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
                                        Icon(
                                            imageVector = if (isSignedIn) Icons.Rounded.CloudDone else Icons.Rounded.AccountCircle,
                                            contentDescription = if (isSignedIn) strings.signOut else strings.signInWithGoogle,
                                            tint = if (isSignedIn) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(19.dp)
                                        )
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
                                Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isAr) "إفراغ السلة" else "Empty Trash",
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
                                    Icons.Rounded.GridView
                                },
                                contentDescription = if (layoutMode == LibraryLayoutMode.GRID) {
                                    if (isAr) "عرض كقائمة" else "List view"
                                } else {
                                    if (isAr) "عرض كشبكة" else "Grid view"
                                }
                            )
                        }

                        Box {
                            Button(
                                onClick = { showCreateMenu = true },
                                shape = RoundedCornerShape(ScholarRadius.md),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .heightIn(min = ScholarSizes.minTouchTarget)
                                    .tourAnchor(StudyTour.ADD, isAr)
                                    .testTag("library_plus_create_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isAr) "إضافة" else "Add",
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

                    // Library Real Overview Metrics Strip (shown only in All Documents mode to keep folder views focused)
                    if (!compactLandscape && showFilterSortBar && filterMode == LibraryFilterMode.ALL_DOCUMENTS) {
                        LibraryOverviewStrip(
                            stats = libraryStats,
                            language = language
                        )
                    }

                    // Phone-only clean Scope & Subjects bar
                    if (!isWideTablet) {
                        MaterialsPhoneScopeAndFoldersBar(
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

                    // Active Folder Context Banner
                    if (activeSubjectFolder != null) {
                        ActiveFolderActionBanner(
                            subject = activeSubjectFolder,
                            docCount = docsPerSubject[activeSubjectFolder.id] ?: 0,
                            strings = strings,
                            language = language,
                            onOpenWorkspace = {
                                hasExplicitUserNav = true
                                onNavigationStateChanged?.invoke(filterMode, selectedFolderId)
                                onOpenSubjectWorkspace(activeSubjectFolder)
                            },
                            onOpenSubjectTools = onOpenSubjectTools?.let { cb ->
                                { cb(activeSubjectFolder) }
                            },
                            onEditFolder = { onEditFolder(activeSubjectFolder) },
                            onRequestDeleteFolder = { folderToConfirmDelete = activeSubjectFolder },
                            onAddDocument = { showCreateMenu = true }
                        )
                    }

                    // Single Unified Search Bar + Filter/Sort Trigger
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ScholarSearchBar(
                            value = searchQuery,
                            onValueChange = { next ->
                                searchQuery = next
                                onGlobalSearchQueryChanged(next)
                            },
                            placeholder = if (isAr) "ابحث في الملفات ومحتوى الصفحات..." else "Search files & page contents...",
                            clearContentDescription = strings.cancel,
                            testTag = "library_search_input",
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = { showFilterSortBar = !showFilterSortBar },
                            shape = RoundedCornerShape(ScholarRadius.md),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .heightIn(min = ScholarSizes.minTouchTarget)
                                .testTag("library_filter_sort_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (activeFilterCount > 0) {
                                    if (isAr) "تصفية ($activeFilterCount)" else "Filter ($activeFilterCount)"
                                } else {
                                    if (isAr) "تصفية" else "Filter"
                                },
                                maxLines = 1
                            )
                        }
                    }

                    // Cross-subject full-text PDF content search results
                    if (searchQuery.trim().length >= 2 && (isGlobalSearching || !globalSearchResults?.items.isNullOrEmpty())) {
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.md),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = studioHairlineBorder(0.65f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("library_global_search_results")
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isAr) "نتائج البحث داخل الصفحات" else "Matches Inside Pages",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (isGlobalSearching) {
                                        Text(
                                            text = if (isAr) "جارٍ البحث..." else "Searching...",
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
                                        color = MaterialTheme.colorScheme.surface,
                                        border = studioHairlineBorder(0.45f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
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
                            // Document Kind Quick Filter Chips
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .testTag("library_doc_type_filter_row"),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LibraryDocTypeFilter.entries.forEach { typeOption ->
                                    val label = when (typeOption) {
                                        LibraryDocTypeFilter.ALL -> if (isAr) "كل الأنواع" else "All Types"
                                        LibraryDocTypeFilter.PDF -> "PDF"
                                        LibraryDocTypeFilter.NOTES_AND_BOARDS -> if (isAr) "دفاتر وسبورات" else "Notes & Boards"
                                        LibraryDocTypeFilter.OFFICE_AND_EPUB -> if (isAr) "Office و EPUB" else "Office & EPUB"
                                        LibraryDocTypeFilter.IMAGES -> if (isAr) "صور" else "Images"
                                    }
                                    FilterChip(
                                        selected = docTypeFilter == typeOption,
                                        onClick = { docTypeFilter = typeOption },
                                        label = { Text(label, maxLines = 1) },
                                        modifier = Modifier
                                            .heightIn(min = ScholarSizes.minTouchTarget)
                                            .testTag("library_type_${typeOption.name.lowercase()}")
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .testTag("library_health_sort_bar"),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (filterMode != LibraryFilterMode.TRASH) {
                                    LibraryDocHealthFilter.entries.forEach { option ->
                                        val label = when (option) {
                                            LibraryDocHealthFilter.ALL -> if (isAr) "كل الحالات" else "All Status"
                                            LibraryDocHealthFilter.READY -> if (isAr) "جاهز" else "Ready"
                                            LibraryDocHealthFilter.PROCESSING -> if (isAr) "قيد التجهيز" else "Processing"
                                            LibraryDocHealthFilter.NEEDS_ATTENTION -> if (isAr) "يحتاج مراجعة" else "Attention"
                                        }
                                        FilterChip(
                                            selected = healthFilter == option,
                                            onClick = { healthFilter = option },
                                            label = { Text(label, maxLines = 1) },
                                            modifier = Modifier
                                                .heightIn(min = ScholarSizes.minTouchTarget)
                                                .testTag("library_health_${option.name.lowercase()}")
                                        )
                                    }
                                }
                                LibraryDocSortOrder.entries.forEach { option ->
                                    val label = when (option) {
                                        LibraryDocSortOrder.RECENT -> if (isAr) "الأحدث" else "Recent"
                                        LibraryDocSortOrder.NAME -> if (isAr) "الاسم" else "Name"
                                        LibraryDocSortOrder.PAGES -> if (isAr) "الصفحات" else "Pages"
                                    }
                                    FilterChip(
                                        selected = sortOrder == option,
                                        onClick = { sortOrder = option },
                                        leadingIcon = {
                                            Icon(
                                                Icons.AutoMirrored.Rounded.Sort,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        label = { Text(label, maxLines = 1) },
                                        modifier = Modifier
                                            .heightIn(min = ScholarSizes.minTouchTarget)
                                            .testTag("library_sort_${option.name.lowercase()}")
                                    )
                                }
                            }
                            if (activeFilterCount > 0 || sortOrder != LibraryDocSortOrder.RECENT) {
                                TextButton(
                                    onClick = {
                                        docTypeFilter = LibraryDocTypeFilter.ALL
                                        healthFilter = LibraryDocHealthFilter.ALL
                                        sortOrder = LibraryDocSortOrder.RECENT
                                        showFilterSortBar = false
                                    },
                                    modifier = Modifier.testTag("library_reset_filters")
                                ) { Text(if (isAr) "إعادة ضبط التصفية" else "Reset filters") }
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
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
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
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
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
                                    Icon(Icons.Rounded.Close, contentDescription = strings.cancel)
                                }
                            }
                        }
                    }
                }

                ScholarHairlineDivider()

                // Main Content Area with smooth folder / layout transition
                AnimatedContent(
                    targetState = Triple(filterMode, selectedFolderId, layoutMode),
                    transitionSpec = {
                        (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                            slideInVertically(tween(220, easing = FastOutSlowInEasing)) { it / 28 }) togetherWith
                            (fadeOut(tween(140)) +
                                slideOutVertically(tween(140)) { -it / 40 })
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    label = "library_folder_content_transition"
                ) { (currentFilter, _, currentLayout) ->
                    val currentFolder = if (currentFilter == LibraryFilterMode.FOLDER) activeSubjectFolder else null
                    if (emptyReason != null) {
                        MaterialsEmptyState(
                            reason = emptyReason,
                            folderTitle = currentFolder?.title,
                            language = language,
                            onCreateOrImport = { showCreateMenu = true },
                            onImportPdf = { onImportPdf(targetSubjectIdForNew) },
                            onClearFilters = {
                                searchQuery = ""
                                docTypeFilter = LibraryDocTypeFilter.ALL
                                healthFilter = LibraryDocHealthFilter.ALL
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (currentLayout == LibraryLayoutMode.GRID) {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 168.dp),
                            contentPadding = PaddingValues(ScholarSpacing.md),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("library_documents_grid")
                        ) {
                            items(visibleDocs, key = { it.id }) { doc ->
                                val folder = subjectsById[doc.subjectId]
                                val folderName = folder?.title ?: if (isAr) "غير موزع" else "Unfiled"
                                val folderAccent = if (folder != null) {
                                    subjectFolderColor(folder.colorIndex)
                                } else {
                                    MaterialTheme.colorScheme.outline
                                }
                                val targetSid = folder?.id ?: UNFILED_SUBJECT_ID
                                val snapshot = pipelineSnapshotsByDocId[doc.id]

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
                                    onRename = { docToRename = doc },
                                    onMoveToSubject = { docToMove = doc },
                                    onMoveToTrash = { onMoveToTrash(doc) },
                                    onRestore = { onRestoreFromTrash(doc) },
                                    onDeletePermanently = { docToConfirmDelete = doc },
                                    thumbnailContent = { thumbModifier ->
                                        DocumentThumbnailPreview(
                                            doc = doc,
                                            pdfPageRenderer = pdfPageRenderer,
                                            modifier = thumbModifier
                                        )
                                    },
                                    healthBadgeContent = {
                                        if (currentFilter != LibraryFilterMode.TRASH && snapshot != null) {
                                            DocumentHealthStatusBadge(snapshot = snapshot, isArabic = isAr)
                                        }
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
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("library_documents_list")
                        ) {
                            items(visibleDocs, key = { it.id }) { doc ->
                                val folder = subjectsById[doc.subjectId]
                                val folderName = folder?.title ?: if (isAr) "غير موزع" else "Unfiled"
                                val folderAccent = if (folder != null) {
                                    subjectFolderColor(folder.colorIndex)
                                } else {
                                    MaterialTheme.colorScheme.outline
                                }
                                val targetSid = folder?.id ?: UNFILED_SUBJECT_ID
                                val snapshot = pipelineSnapshotsByDocId[doc.id]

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
                                    onRename = { docToRename = doc },
                                    onMoveToSubject = { docToMove = doc },
                                    onMoveToTrash = { onMoveToTrash(doc) },
                                    onRestore = { onRestoreFromTrash(doc) },
                                    onDeletePermanently = { docToConfirmDelete = doc },
                                    thumbnailContent = { thumbModifier ->
                                        DocumentThumbnailPreview(
                                            doc = doc,
                                            pdfPageRenderer = pdfPageRenderer,
                                            modifier = thumbModifier
                                        )
                                    },
                                    healthBadgeContent = {
                                        if (currentFilter != LibraryFilterMode.TRASH && snapshot != null) {
                                            DocumentHealthStatusBadge(snapshot = snapshot, isArabic = isAr)
                                        }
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
                    text = if (isAr) "حذف المجلد «${folder.name}»؟" else "Delete folder \"${folder.name}\"?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isAr) {
                        "سيتم حذف المجلد الرئيسي فقط، وستبقى جميع المواد وملفاتها محفوظة خارج المجلد."
                    } else {
                        "Only the parent folder will be removed. All subjects and their files will remain intact."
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
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isAr) "نقل الملف إلى مادة" else "Move Document to Subject",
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
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item(key = UNFILED_SUBJECT_ID) {
                        val isCurrent = currentSubjectId == UNFILED_SUBJECT_ID
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.md),
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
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
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BookmarkBorder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = if (isAr) "غير موزع" else "Unfiled",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isCurrent) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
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
                                MaterialTheme.colorScheme.surfaceContainerLow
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
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = subject.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isCurrent) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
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
    pdfPageRenderer: PdfPageRenderer,
    modifier: Modifier = Modifier
) {
    val kindMeta = rememberDocumentKindMeta(doc)
    val cacheKey = remember(doc.id, doc.contentHash, doc.pageCount) {
        "${doc.id}:${doc.contentHash}:${doc.pageCount}"
    }
    var bitmap by remember(cacheKey) { mutableStateOf(DocumentThumbnailMemoryCache.get(cacheKey)) }

    LaunchedEffect(doc.id, doc.localPath, cacheKey) {
        if (bitmap == null && doc.localPath.isNotBlank()) {
            val rendered = withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(doc.localPath)
                    if (file.exists() && file.length() > 0L) {
                        pdfPageRenderer.renderPageToBitmap(
                            file = file,
                            pageNumber = 1,
                            maxDimension = 420
                        )
                    } else null
                }.getOrNull()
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
            contentScale = ContentScale.Crop,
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

@Composable
fun DocumentHealthStatusBadge(
    snapshot: DocumentPipelineSnapshot,
    isArabic: Boolean,
    modifier: Modifier = Modifier
) {
    val semantic = MaterialTheme.scholarColors
    val label: String
    val containerColor: Color
    val contentColor: Color
    val icon: ImageVector

    when (snapshot.lifecycleStatus) {
        ProcessingLifecycleStatus.COMPLETED -> {
            label = if (isArabic) "جاهز" else "Ready"
            containerColor = semantic.successContainer
            contentColor = semantic.onSuccessContainer
            icon = Icons.Rounded.CheckCircle
        }
        ProcessingLifecycleStatus.WAITING,
        ProcessingLifecycleStatus.EXTRACTING,
        ProcessingLifecycleStatus.ANALYZING,
        ProcessingLifecycleStatus.INDEXING,
        ProcessingLifecycleStatus.PARTIALLY_READY -> {
            val pct = (snapshot.truthfulFraction * 100f).toInt().coerceIn(0, 99)
            label = if (pct > 0) {
                if (isArabic) "تجهيز $pct%" else "Indexing $pct%"
            } else {
                snapshot.lifecycleStatus.label(isArabic)
            }
            containerColor = MaterialTheme.colorScheme.primaryContainer
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            icon = Icons.Rounded.HourglassTop
        }
        ProcessingLifecycleStatus.COMPLETED_WITH_WARNINGS -> {
            label = if (isArabic) "مكتمل بتحذيرات" else "Warnings"
            containerColor = semantic.warningContainer
            contentColor = semantic.onWarningContainer
            icon = Icons.Rounded.WarningAmber
        }
        ProcessingLifecycleStatus.FAILED_RESUMABLE -> {
            label = if (isArabic) "تعذّر التجهيز" else "Needs Retry"
            containerColor = MaterialTheme.colorScheme.errorContainer
            contentColor = MaterialTheme.colorScheme.onErrorContainer
            icon = Icons.Rounded.ErrorOutline
        }
    }

    Surface(
        shape = RoundedCornerShape(ScholarRadius.pill),
        color = containerColor.copy(alpha = 0.94f),
        border = studioHairlineBorder(0.55f),
        modifier = modifier.testTag("library_doc_health_${snapshot.documentId}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
