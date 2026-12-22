package com.example.ui.components

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.local.PdfFileEntity
import com.example.data.remote.StudySubject
import com.example.domain.background.DocumentPipelineSnapshot
import com.example.domain.core.ProcessingLifecycleStatus
import com.example.domain.pdf.IngestionProgress
import com.example.domain.pdf.IngestionStage
import com.example.domain.pdf.NotebookPaperColor
import com.example.domain.pdf.NotebookPaperTemplate
import com.example.domain.pdf.PdfPageRenderer
import com.example.ui.components.materials.ActiveFolderActionBanner
import com.example.ui.components.materials.ConfirmDeleteFolderDialog
import com.example.ui.components.materials.ConfirmEmptyTrashDialog
import com.example.ui.components.materials.ConfirmPermanentDeleteDialog
import com.example.ui.components.materials.LibraryDocHealthFilter
import com.example.ui.components.materials.LibraryDocSortOrder
import com.example.ui.components.materials.LibraryDocTypeFilter
import com.example.ui.components.materials.LibraryDocumentGridCard
import com.example.ui.components.materials.LibraryDocumentListRow
import com.example.ui.components.materials.LibraryEmptyReason
import com.example.ui.components.materials.LibraryFilterMode
import com.example.ui.components.materials.LibraryLayoutMode
import com.example.ui.components.materials.LibraryOverviewStrip
import com.example.ui.components.materials.MaterialsEmptyState
import com.example.ui.components.materials.MaterialsFolderSidebar
import com.example.ui.components.materials.MaterialsPhoneScopeAndFoldersBar
import com.example.ui.components.materials.RenameDocumentDialog
import com.example.ui.components.materials.computeLibraryStatsSummary
import com.example.ui.components.materials.rememberDocumentKindMeta
import com.example.ui.components.materials.subjectFolderColor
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
    onDismiss: () -> Unit,
    onConfirm: (title: String, template: NotebookPaperTemplate, color: NotebookPaperColor, pageCount: Int) -> Unit
) {
    com.example.ui.components.materials.NewNotebookCreatorDialog(
        isWhiteboard = isWhiteboard,
        language = language,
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
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var filterMode by rememberSaveable { mutableStateOf(LibraryFilterMode.ALL_DOCUMENTS) }
    var selectedFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    var layoutMode by rememberSaveable { mutableStateOf(LibraryLayoutMode.GRID) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var docTypeFilter by rememberSaveable { mutableStateOf(LibraryDocTypeFilter.ALL) }
    var healthFilter by rememberSaveable { mutableStateOf(LibraryDocHealthFilter.ALL) }
    var sortOrder by rememberSaveable { mutableStateOf(LibraryDocSortOrder.RECENT) }
    var showFilterSortBar by rememberSaveable { mutableStateOf(false) }

    var showCreateMenu by remember { mutableStateOf(false) }
    var showNewWhiteboardDialog by remember { mutableStateOf(false) }
    var showNewNotebookDialog by remember { mutableStateOf(false) }
    var docToRename by remember { mutableStateOf<PdfFileEntity?>(null) }
    var docToConfirmDelete by remember { mutableStateOf<PdfFileEntity?>(null) }
    var folderToConfirmDelete by remember { mutableStateOf<StudySubject?>(null) }
    var showEmptyTrashConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(subjects, filterMode, selectedFolderId) {
        if (filterMode == LibraryFilterMode.FOLDER) {
            if (subjects.isEmpty()) {
                filterMode = LibraryFilterMode.ALL_DOCUMENTS
                selectedFolderId = null
            } else if (selectedFolderId == null || subjects.none { it.id == selectedFolderId }) {
                selectedFolderId = subjects.first().id
            }
        }
    }

    val subjectsById = remember(subjects) { subjects.associateBy { it.id } }
    val docsPerSubject = remember(allActivePdfFiles) {
        allActivePdfFiles.groupingBy { it.subjectId }.eachCount()
    }
    val libraryStats = remember(subjects, allActivePdfFiles, trashedPdfFiles) {
        computeLibraryStatsSummary(subjects, allActivePdfFiles, trashedPdfFiles)
    }
    val activeSubjectFolder = remember(filterMode, selectedFolderId, subjectsById) {
        if (filterMode == LibraryFilterMode.FOLDER) selectedFolderId?.let { subjectsById[it] } else null
    }
    val targetSubjectIdForNew = activeSubjectFolder?.id

    val scopeDocs = remember(filterMode, selectedFolderId, allActivePdfFiles, trashedPdfFiles) {
        when (filterMode) {
            LibraryFilterMode.ALL_DOCUMENTS -> allActivePdfFiles
            LibraryFilterMode.FOLDER -> {
                val sid = selectedFolderId
                if (sid == null) allActivePdfFiles else allActivePdfFiles.filter { it.subjectId == sid }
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
        filterMode == LibraryFilterMode.FOLDER -> LibraryEmptyReason.EMPTY_FOLDER
        else -> LibraryEmptyReason.EMPTY_LIBRARY
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val isWideTablet = maxWidth >= 840.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (isWideTablet) {
                MaterialsFolderSidebar(
                    strings = strings,
                    language = language,
                    subjects = subjects,
                    allActiveCount = allActivePdfFiles.size,
                    trashedCount = trashedPdfFiles.size,
                    docsPerSubject = docsPerSubject,
                    filterMode = filterMode,
                    selectedFolderId = selectedFolderId,
                    onSelectAll = {
                        filterMode = LibraryFilterMode.ALL_DOCUMENTS
                        selectedFolderId = null
                    },
                    onSelectTrash = {
                        filterMode = LibraryFilterMode.TRASH
                        selectedFolderId = null
                    },
                    onSelectFolder = { sid ->
                        filterMode = LibraryFilterMode.FOLDER
                        selectedFolderId = sid
                    },
                    onCreateFolder = onCreateFolder,
                    onOpenSubjectWorkspace = onOpenSubjectWorkspace,
                    onEditFolder = onEditFolder,
                    onRequestDeleteFolder = { folderToConfirmDelete = it }
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                // Header & Unified Library Controls
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val headerTitle = when (filterMode) {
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
                            Text(
                                text = if (isAr) {
                                    "تصفح مستنداتك ومجلداتك وملفاتك المستوردة من مكان واحد"
                                } else {
                                    "Browse, search, and organize all imported study materials"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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
                                onCreateQuickNote = { onCreateQuickNote(targetSubjectIdForNew) },
                                onCreateWhiteboard = { showNewWhiteboardDialog = true },
                                onCreateNotebook = { showNewNotebookDialog = true },
                                onCreateFolder = onCreateFolder,
                                onImportImages = { onImportImages(targetSubjectIdForNew) },
                                onImportPdf = { onImportPdf(targetSubjectIdForNew) },
                                onImportOfficeOrEpub = { onImportOfficeOrEpub(targetSubjectIdForNew) }
                            )
                        }
                    }

                    // Library Real Overview Metrics Strip
                    LibraryOverviewStrip(
                        stats = libraryStats,
                        language = language
                    )

                    // Phone-only clean Scope & Subjects bar
                    if (!isWideTablet) {
                        MaterialsPhoneScopeAndFoldersBar(
                            strings = strings,
                            language = language,
                            subjects = subjects,
                            allActiveCount = allActivePdfFiles.size,
                            trashedCount = trashedPdfFiles.size,
                            docsPerSubject = docsPerSubject,
                            filterMode = filterMode,
                            selectedFolderId = selectedFolderId,
                            onSelectAll = {
                                filterMode = LibraryFilterMode.ALL_DOCUMENTS
                                selectedFolderId = null
                            },
                            onSelectFoldersTab = {
                                if (subjects.isNotEmpty()) {
                                    filterMode = LibraryFilterMode.FOLDER
                                    if (selectedFolderId == null || subjects.none { it.id == selectedFolderId }) {
                                        selectedFolderId = subjects.first().id
                                    }
                                } else {
                                    onCreateFolder()
                                }
                            },
                            onSelectTrash = {
                                filterMode = LibraryFilterMode.TRASH
                                selectedFolderId = null
                            },
                            onSelectFolder = { sid ->
                                filterMode = LibraryFilterMode.FOLDER
                                selectedFolderId = sid
                            },
                            onCreateFolder = onCreateFolder
                        )
                    }

                    // Active Folder Context Banner
                    if (activeSubjectFolder != null) {
                        ActiveFolderActionBanner(
                            subject = activeSubjectFolder,
                            docCount = docsPerSubject[activeSubjectFolder.id] ?: 0,
                            strings = strings,
                            language = language,
                            onOpenWorkspace = { onOpenSubjectWorkspace(activeSubjectFolder) },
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
                            onValueChange = { searchQuery = it },
                            placeholder = if (isAr) "ابحث في المستندات والملفات..." else "Search materials & files...",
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
                                    if (isAr) "فرز ($activeFilterCount)" else "Filter ($activeFilterCount)"
                                } else {
                                    if (isAr) "فرز" else "Sort"
                                },
                                maxLines = 1
                            )
                        }
                    }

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

                    // Expandable Health & Sort Bar
                    AnimatedVisibility(visible = showFilterSortBar) {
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

                // Main Content Area
                if (emptyReason != null) {
                    MaterialsEmptyState(
                        reason = emptyReason,
                        folderTitle = activeSubjectFolder?.title,
                        language = language,
                        onCreateOrImport = { showCreateMenu = true },
                        onImportPdf = { onImportPdf(targetSubjectIdForNew) },
                        onClearFilters = {
                            searchQuery = ""
                            docTypeFilter = LibraryDocTypeFilter.ALL
                            healthFilter = LibraryDocHealthFilter.ALL
                        },
                        modifier = Modifier.weight(1f)
                    )
                } else if (layoutMode == LibraryLayoutMode.GRID) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 168.dp),
                        contentPadding = PaddingValues(ScholarSpacing.md),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("library_documents_grid")
                    ) {
                        items(visibleDocs, key = { it.id }) { doc ->
                            val folder = subjectsById[doc.subjectId]
                            val folderName = folder?.title ?: if (isAr) "غير مصنّف" else "Unassigned"
                            val folderAccent = subjectFolderColor(folder?.colorIndex ?: 0)
                            val snapshot = pipelineSnapshotsByDocId[doc.id]

                            LibraryDocumentGridCard(
                                doc = doc,
                                folderName = folderName,
                                folderAccent = folderAccent,
                                isTrashMode = filterMode == LibraryFilterMode.TRASH,
                                language = language,
                                strings = strings,
                                onOpen = { onOpenDocument(doc.subjectId, doc.id) },
                                onRename = { docToRename = doc },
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
                                    if (filterMode != LibraryFilterMode.TRASH && snapshot != null) {
                                        DocumentHealthStatusBadge(snapshot = snapshot, isArabic = isAr)
                                    }
                                }
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(ScholarSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("library_documents_list")
                    ) {
                        items(visibleDocs, key = { it.id }) { doc ->
                            val folder = subjectsById[doc.subjectId]
                            val folderName = folder?.title ?: if (isAr) "غير مصنّف" else "Unassigned"
                            val folderAccent = subjectFolderColor(folder?.colorIndex ?: 0)
                            val snapshot = pipelineSnapshotsByDocId[doc.id]

                            LibraryDocumentListRow(
                                doc = doc,
                                folderName = folderName,
                                folderAccent = folderAccent,
                                isTrashMode = filterMode == LibraryFilterMode.TRASH,
                                language = language,
                                strings = strings,
                                onOpen = { onOpenDocument(doc.subjectId, doc.id) },
                                onRename = { docToRename = doc },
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
                                    if (filterMode != LibraryFilterMode.TRASH && snapshot != null) {
                                        DocumentHealthStatusBadge(snapshot = snapshot, isArabic = isAr)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNewWhiteboardDialog) {
        NewNotebookCreatorDialog(
            isWhiteboard = true,
            language = language,
            onDismiss = { showNewWhiteboardDialog = false },
            onConfirm = { title, template, color, _ ->
                showNewWhiteboardDialog = false
                onCreateWhiteboard(targetSubjectIdForNew, title, template, color)
            }
        )
    }

    if (showNewNotebookDialog) {
        NewNotebookCreatorDialog(
            isWhiteboard = false,
            language = language,
            onDismiss = { showNewNotebookDialog = false },
            onConfirm = { title, template, color, count ->
                showNewNotebookDialog = false
                onCreateNotebook(targetSubjectIdForNew, title, template, color, count)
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
                    filterMode = LibraryFilterMode.ALL_DOCUMENTS
                }
                folderToConfirmDelete = null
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
