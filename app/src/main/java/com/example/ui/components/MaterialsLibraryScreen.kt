package com.example.ui.components

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.local.PdfFileEntity
import com.example.data.remote.StudySubject
import com.example.domain.background.DocumentPipelineSnapshot
import com.example.domain.core.ProcessingLifecycleStatus
import com.example.domain.pdf.DocumentFormat
import com.example.domain.pdf.IngestionProgress
import com.example.domain.pdf.MultiFormatDocumentExtractor
import com.example.domain.pdf.NotebookPaperColor
import com.example.domain.pdf.NotebookPaperTemplate
import com.example.domain.pdf.PdfPageRenderer
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.SubjectAccentColors
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class LibraryFilterSection {
    ALL_FILES,
    TRASH,
    FOLDER
}

private enum class LibraryHealthFilter {
    ALL,
    READY,
    PROCESSING,
    NEEDS_ATTENTION
}

private enum class LibrarySortOrder {
    RECENT,
    NAME,
    PAGES
}

private object DocumentThumbnailMemoryCache {
    private val maxCacheKb: Int = run {
        val heapKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt().coerceAtLeast(16 * 1024)
        (heapKb / 16).coerceIn(4 * 1024, 24 * 1024)
    }

    private val cache = object : LruCache<String, Bitmap>(maxCacheKb) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    fun get(key: String): Bitmap? = cache.get(key)?.takeIf { !it.isRecycled }
    fun put(key: String, bmp: Bitmap) {
        if (!bmp.isRecycled) cache.put(key, bmp)
    }
}

private val libraryDateFormatThreadLocal = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US)
}

private fun formatLibraryTimestamp(timestampMillis: Long): String =
    libraryDateFormatThreadLocal.get()?.format(Date(timestampMillis))
        ?: SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date(timestampMillis))

/**
 * Reusable Freenotes-inspired `+` Creation Dropdown Menu available in both the Materials Library
 * and inside any active Subject Workspace.
 */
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
    val isAr = language == AppLanguage.AR
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("creation_plus_dropdown_menu")
    ) {
        DropdownMenuItem(
            text = { Text(if (isAr) "ملاحظة سريعة" else "QuickNote", fontWeight = FontWeight.Medium) },
            leadingIcon = { Icon(Icons.Rounded.EditNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            onClick = {
                onDismiss()
                onCreateQuickNote()
            },
            modifier = Modifier.testTag("create_menu_quicknote")
        )
        DropdownMenuItem(
            text = { Text(if (isAr) "سبورة جديدة" else "New Whiteboard", fontWeight = FontWeight.Medium) },
            leadingIcon = { Icon(Icons.Rounded.Draw, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary) },
            onClick = {
                onDismiss()
                onCreateWhiteboard()
            },
            modifier = Modifier.testTag("create_menu_whiteboard")
        )
        DropdownMenuItem(
            text = { Text(if (isAr) "دفتر جديد" else "New Notebook", fontWeight = FontWeight.Medium) },
            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
            onClick = {
                onDismiss()
                onCreateNotebook()
            },
            modifier = Modifier.testTag("create_menu_notebook")
        )
        if (onCreateFolder != null) {
            DropdownMenuItem(
                text = { Text(if (isAr) "مجلد جديد" else "New Folder", fontWeight = FontWeight.Medium) },
                leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onCreateFolder()
                },
                modifier = Modifier.testTag("create_menu_new_folder")
            )
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        DropdownMenuItem(
            text = { Text(if (isAr) "استيراد صور" else "Import Images", fontWeight = FontWeight.Medium) },
            leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, contentDescription = null) },
            onClick = {
                onDismiss()
                onImportImages()
            },
            modifier = Modifier.testTag("create_menu_image")
        )
        DropdownMenuItem(
            text = { Text(if (isAr) "استيراد PDF" else "Import PDF", fontWeight = FontWeight.Medium) },
            leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            onClick = {
                onDismiss()
                onImportPdf()
            },
            modifier = Modifier.testTag("create_menu_import_pdf")
        )
        DropdownMenuItem(
            text = { Text(if (isAr) "استيراد PPT / Word / EPUB" else "Import PPT / Word / EPUB", fontWeight = FontWeight.Medium) },
            leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null, tint = MaterialTheme.scholarColors.info) },
            onClick = {
                onDismiss()
                onImportOfficeOrEpub()
            },
            modifier = Modifier.testTag("create_menu_import_office")
        )
    }
}

/**
 * Clean Material 3 Dialog for creating a multi-page Notebook or Whiteboard with custom
 * paper template, paper tint, and page count.
 */
@Composable
fun NewNotebookCreatorDialog(
    isWhiteboard: Boolean,
    language: AppLanguage,
    onDismiss: () -> Unit,
    onConfirm: (title: String, template: NotebookPaperTemplate, paperColor: NotebookPaperColor, pageCount: Int) -> Unit
) {
    val isAr = language == AppLanguage.AR
    var title by remember { mutableStateOf("") }
    var template by remember {
        mutableStateOf(if (isWhiteboard) NotebookPaperTemplate.DOTTED else NotebookPaperTemplate.RULED)
    }
    var paperColor by remember { mutableStateOf(NotebookPaperColor.WHITE) }
    var pageCount by remember { mutableIntStateOf(if (isWhiteboard) 1 else 5) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isWhiteboard) Icons.Rounded.Draw else Icons.AutoMirrored.Rounded.MenuBook,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = if (isWhiteboard) {
                        if (isAr) "إنشاء سبورة جديدة" else "New Whiteboard"
                    } else {
                        if (isAr) "إنشاء دفتر جديد" else "New Notebook"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    label = {
                        Text(
                            if (isWhiteboard) {
                                if (isAr) "اسم السبورة (اختياري)" else "Whiteboard Title (Optional)"
                            } else {
                                if (isAr) "اسم الدفتر (اختياري)" else "Notebook Title (Optional)"
                            }
                        )
                    },
                    placeholder = {
                        Text(
                            if (isWhiteboard) {
                                if (isAr) "مثال: خريطة مفاهيم الفيزياء" else "e.g., Physics Mind Map"
                            } else {
                                if (isAr) "مثال: دفتر محاضرات الأحياء" else "e.g., Biology Lecture Notes"
                            }
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("notebook_creator_title_input")
                )

                // Paper template selector
                Text(
                    text = if (isAr) "تخطيط الورق" else "Paper Template",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NotebookPaperTemplate.entries.forEach { option ->
                        FilterChip(
                            selected = template == option,
                            onClick = { template = option },
                            label = {
                                Text(
                                    text = if (isAr) option.titleAr else option.titleEn,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            modifier = Modifier.testTag("template_${option.name.lowercase()}")
                        )
                    }
                }

                // Paper color selector
                Text(
                    text = if (isAr) "لون الورق" else "Paper Color",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NotebookPaperColor.entries.forEach { colorOpt ->
                        val selected = paperColor == colorOpt
                        Surface(
                            onClick = { paperColor = colorOpt },
                            shape = RoundedCornerShape(10.dp),
                            color = Color(colorOpt.bgColorInt),
                            border = BorderStroke(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("paper_color_${colorOpt.name.lowercase()}")
                        ) {
                            Text(
                                text = if (isAr) colorOpt.titleAr else colorOpt.titleEn,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (colorOpt == NotebookPaperColor.SOFT_DARK) Color.White else Color(0xFF1F2937),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                            )
                        }
                    }
                }

                // Page count selector (for Notebooks)
                if (!isWhiteboard) {
                    Text(
                        text = if (isAr) "عدد الصفحات المبدئي" else "Initial Page Count",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(1, 5, 10, 20).forEach { count ->
                            FilterChip(
                                selected = pageCount == count,
                                onClick = { pageCount = count },
                                label = { Text("$count") },
                                modifier = Modifier.testTag("notebook_pages_$count")
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(title, template, paperColor, pageCount) },
                modifier = Modifier.testTag("notebook_creator_confirm_button")
            ) {
                Text(if (isAr) "إنشاء وفتح" else "Create & Open")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isAr) "إلغاء" else "Cancel")
            }
        }
    )
}

/**
 * Freenotes-inspired Tablet & Mobile Document Library for the Materials tab:
 * - Left Folder Sidebar (`All Files`, `Trash`, and all Subject Folders with real counts + New Folder)
 * - Main Document Grid/List with real rendered Page 1 PDF thumbnails
 * - Top-right `+` Creation Menu (`QuickNote`, `Whiteboard`, `Notebook`, `New Folder`, `Image`, `PDF`, `PPT/Word/EPUB`)
 * - Full Trash Bin with Restore, Permanent Delete, and Empty Trash
 */
@Composable
fun MaterialsLibraryScreen(
    strings: StudyStrings,
    language: AppLanguage,
    subjects: List<StudySubject>,
    allActivePdfFiles: List<PdfFileEntity>,
    trashedPdfFiles: List<PdfFileEntity>,
    pdfPageRenderer: PdfPageRenderer,
    ingestionProgress: IngestionProgress?,
    statusBanner: String?,
    onDismissBanner: () -> Unit,
    onOpenDocument: (subjectId: String, pdfFileId: String) -> Unit,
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
    pipelineSnapshotsByDocId: Map<String, DocumentPipelineSnapshot> = emptyMap(),
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var selectedSection by remember { mutableStateOf(LibraryFilterSection.ALL_FILES) }
    var selectedFolderId by remember { mutableStateOf<String?>(null) }
    var healthFilter by remember { mutableStateOf(LibraryHealthFilter.ALL) }
    var sortOrder by remember { mutableStateOf(LibrarySortOrder.RECENT) }
    var isGridView by remember { mutableStateOf(true) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showPlusMenu by remember { mutableStateOf(false) }
    var showNotebookCreator by remember { mutableStateOf(false) }
    var showWhiteboardCreator by remember { mutableStateOf(false) }
    var showEmptyTrashConfirm by remember { mutableStateOf(false) }

    // Count active files per subject folder
    val fileCountBySubject = remember(allActivePdfFiles) {
        allActivePdfFiles.groupingBy { it.subjectId }.eachCount()
    }
    val subjectsById = remember(subjects) { subjects.associateBy { it.id } }

    // Reset folder filter if the selected folder was deleted
    LaunchedEffect(subjects, selectedFolderId) {
        if (selectedSection == LibraryFilterSection.FOLDER &&
            selectedFolderId != null &&
            subjects.none { it.id == selectedFolderId }
        ) {
            selectedSection = LibraryFilterSection.ALL_FILES
            selectedFolderId = null
        }
    }

    val activeTargetSubjectId: String? = remember(selectedSection, selectedFolderId) {
        if (selectedSection == LibraryFilterSection.FOLDER) selectedFolderId else null
    }

    val displayedFiles = remember(
        selectedSection,
        selectedFolderId,
        allActivePdfFiles,
        trashedPdfFiles,
        searchQuery,
        healthFilter,
        sortOrder,
        pipelineSnapshotsByDocId
    ) {
        val base = when (selectedSection) {
            LibraryFilterSection.ALL_FILES -> allActivePdfFiles
            LibraryFilterSection.TRASH -> trashedPdfFiles
            LibraryFilterSection.FOLDER -> allActivePdfFiles.filter { it.subjectId == selectedFolderId }
        }
        val q = searchQuery.trim()
        val byQuery = if (q.isBlank()) base else base.filter { it.displayName.contains(q, ignoreCase = true) }
        val byHealth = if (selectedSection == LibraryFilterSection.TRASH || healthFilter == LibraryHealthFilter.ALL) {
            byQuery
        } else {
            byQuery.filter { doc ->
                val status = pipelineSnapshotsByDocId[doc.id]?.lifecycleStatus
                matchesHealthFilter(status, healthFilter)
            }
        }
        when (sortOrder) {
            LibrarySortOrder.RECENT -> byHealth.sortedByDescending {
                if (selectedSection == LibraryFilterSection.TRASH && it.trashedAtMillis > 0L) it.trashedAtMillis else it.addedAtMillis
            }
            LibrarySortOrder.NAME -> byHealth.sortedBy { it.displayName.lowercase() }
            LibrarySortOrder.PAGES -> byHealth.sortedByDescending { it.pageCount }
        }
    }

    val headerTitle = when (selectedSection) {
        LibraryFilterSection.ALL_FILES -> if (isAr) "جميع الملفات" else "All Files"
        LibraryFilterSection.TRASH -> if (isAr) "سلة المحذوفات" else "Trash"
        LibraryFilterSection.FOLDER -> subjectsById[selectedFolderId]?.title
            ?: if (isAr) "مجلد" else "Folder"
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val showPersistentSidebar = maxWidth >= 680.dp

        Row(modifier = Modifier.fillMaxSize()) {
            // Left Freenotes-inspired Folder Sidebar on tablets/landscape
            if (showPersistentSidebar) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .width(236.dp)
                        .fillMaxHeight()
                ) {
                    LibrarySidebarContent(
                        isAr = isAr,
                        subjects = subjects,
                        allActiveCount = allActivePdfFiles.size,
                        trashCount = trashedPdfFiles.size,
                        fileCountBySubject = fileCountBySubject,
                        selectedSection = selectedSection,
                        selectedFolderId = selectedFolderId,
                        onSelectAll = {
                            selectedSection = LibraryFilterSection.ALL_FILES
                            selectedFolderId = null
                        },
                        onSelectTrash = {
                            selectedSection = LibraryFilterSection.TRASH
                            selectedFolderId = null
                        },
                        onSelectFolder = { subject ->
                            selectedSection = LibraryFilterSection.FOLDER
                            selectedFolderId = subject.id
                        },
                        onCreateFolder = onCreateFolder,
                        onOpenFolderWorkspace = onOpenSubjectWorkspace,
                        onEditFolder = onEditFolder,
                        onDeleteFolder = onDeleteFolder
                    )
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                )
            }

            // Main Document Browser Area
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                // Editorial Library Header Toolbar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = headerTitle,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        ScholarStatusBadge(
                            label = "${displayedFiles.size}",
                            tone = ScholarBadgeTone.PRIMARY
                        )
                        if (selectedSection == LibraryFilterSection.FOLDER) {
                            val currentSubject = subjectsById[selectedFolderId]
                            if (currentSubject != null) {
                                TextButton(
                                    onClick = { onOpenSubjectWorkspace(currentSubject) },
                                    modifier = Modifier.testTag("library_open_folder_workspace")
                                ) {
                                    Text(
                                        text = if (isAr) "فتح مساحة الدراسة" else "Open Workspace",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (selectedSection == LibraryFilterSection.TRASH && trashedPdfFiles.isNotEmpty()) {
                            FilledTonalButton(
                                onClick = { showEmptyTrashConfirm = true },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                ),
                                shape = RoundedCornerShape(ScholarRadius.sm),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("library_empty_trash_button")
                            ) {
                                Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isAr) "إفراغ السلة" else "Empty Trash", style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        IconButton(
                            onClick = {
                                showSearchBar = !showSearchBar
                                if (!showSearchBar) searchQuery = ""
                            },
                            modifier = Modifier.testTag("library_search_toggle")
                        ) {
                            Icon(
                                imageVector = if (showSearchBar) Icons.Rounded.Close else Icons.Rounded.Search,
                                contentDescription = if (isAr) "بحث" else "Search",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = { isGridView = !isGridView },
                            modifier = Modifier.testTag("library_layout_toggle")
                        ) {
                            Icon(
                                imageVector = if (isGridView) Icons.AutoMirrored.Rounded.FormatListBulleted else Icons.Rounded.GridView,
                                contentDescription = if (isAr) "تبديل العرض" else "Toggle Grid/List",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Prominent `+` Creation Menu Button
                        Box {
                            Surface(
                                onClick = { showPlusMenu = true },
                                shape = RoundedCornerShape(ScholarRadius.sm),
                                color = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier
                                    .size(ScholarSizes.minTouchTarget)
                                    .testTag("library_plus_create_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = if (isAr) "إنشاء أو استيراد" else "Create or Import",
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            CreationPlusDropdownMenu(
                                expanded = showPlusMenu,
                                language = language,
                                onDismiss = { showPlusMenu = false },
                                onCreateQuickNote = { onCreateQuickNote(activeTargetSubjectId) },
                                onCreateWhiteboard = { showWhiteboardCreator = true },
                                onCreateNotebook = { showNotebookCreator = true },
                                onCreateFolder = onCreateFolder,
                                onImportImages = { onImportImages(activeTargetSubjectId) },
                                onImportPdf = { onImportPdf(activeTargetSubjectId) },
                                onImportOfficeOrEpub = { onImportOfficeOrEpub(activeTargetSubjectId) }
                            )
                        }
                    }
                }
                ScholarHairlineDivider()

                // Compact folder & filter/sort toggle bar on compact phone screens
                var showFilterSortBar by remember { mutableStateOf(false) }
                val hasActiveFilterOrSort = healthFilter != LibraryHealthFilter.ALL || sortOrder != LibrarySortOrder.RECENT

                if (!showPersistentSidebar) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = selectedSection == LibraryFilterSection.ALL_FILES,
                            onClick = {
                                selectedSection = LibraryFilterSection.ALL_FILES
                                selectedFolderId = null
                            },
                            label = { Text("${if (isAr) "الكل" else "All"} (${allActivePdfFiles.size})") }
                        )
                        FilterChip(
                            selected = selectedSection == LibraryFilterSection.TRASH,
                            onClick = {
                                selectedSection = LibraryFilterSection.TRASH
                                selectedFolderId = null
                            },
                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("${if (isAr) "السلة" else "Trash"} (${trashedPdfFiles.size})") }
                        )
                        subjects.forEach { subj ->
                            FilterChip(
                                selected = selectedSection == LibraryFilterSection.FOLDER && selectedFolderId == subj.id,
                                onClick = {
                                    selectedSection = LibraryFilterSection.FOLDER
                                    selectedFolderId = subj.id
                                },
                                leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("${subj.title} (${fileCountBySubject[subj.id] ?: 0})") }
                            )
                        }
                        if (selectedSection != LibraryFilterSection.TRASH && allActivePdfFiles.isNotEmpty()) {
                            FilterChip(
                                selected = showFilterSortBar || hasActiveFilterOrSort,
                                onClick = { showFilterSortBar = !showFilterSortBar },
                                leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = {
                                    Text(
                                        if (hasActiveFilterOrSort) {
                                            if (isAr) "تصفية ●" else "Filter ●"
                                        } else {
                                            if (isAr) "تصفية وفرز" else "Filter & Sort"
                                        }
                                    )
                                },
                                modifier = Modifier.testTag("library_filter_sort_toggle")
                            )
                        }
                        IconButton(onClick = onCreateFolder) {
                            Icon(Icons.Rounded.CreateNewFolder, contentDescription = if (isAr) "مجلد جديد" else "New Folder")
                        }
                    }
                }

                // Health Filter & Sort Row: always visible on wide screens, collapsible on phones
                AnimatedVisibility(
                    visible = selectedSection != LibraryFilterSection.TRASH &&
                        allActivePdfFiles.isNotEmpty() &&
                        (showPersistentSidebar || showFilterSortBar || hasActiveFilterOrSort)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = ScholarSpacing.md, vertical = 4.dp)
                            .testTag("library_health_sort_bar"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val healthOptions = listOf(
                            LibraryHealthFilter.ALL to (if (isAr) "الكل" else "All"),
                            LibraryHealthFilter.READY to (if (isAr) "جاهز" else "Ready"),
                            LibraryHealthFilter.PROCESSING to (if (isAr) "قيد التحليل" else "Processing"),
                            LibraryHealthFilter.NEEDS_ATTENTION to (if (isAr) "يحتاج انتباهاً" else "Attention")
                        )
                        healthOptions.forEach { (option, label) ->
                            FilterChip(
                                selected = healthFilter == option,
                                onClick = { healthFilter = option },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("library_health_${option.name.lowercase()}")
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        val sortOptions = listOf(
                            LibrarySortOrder.RECENT to (if (isAr) "الأحدث" else "Recent"),
                            LibrarySortOrder.NAME to (if (isAr) "الاسم" else "Name"),
                            LibrarySortOrder.PAGES to (if (isAr) "الصفحات" else "Pages")
                        )
                        sortOptions.forEach { (option, label) ->
                            FilterChip(
                                selected = sortOrder == option,
                                onClick = { sortOrder = option },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("library_sort_${option.name.lowercase()}")
                            )
                        }
                    }
                }

                // Optional Search Bar
                if (showSearchBar) {
                    ScholarSearchBar(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = if (isAr) "ابحث في المستندات والدفاتر..." else "Search documents & notebooks...",
                        testTag = "library_search_input",
                        modifier = Modifier.padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.xs)
                    )
                }

                // Ingestion progress bar
                if (ingestionProgress != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "${ingestionProgress.currentFileName} (${ingestionProgress.currentFileIndex}/${ingestionProgress.totalFiles})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { ingestionProgress.fraction.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Status banner
                if (!statusBanner.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = statusBanner,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = onDismissBanner) {
                                Icon(Icons.Rounded.Close, contentDescription = if (isAr) "إغلاق" else "Dismiss", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                // Documents Content Area
                if (displayedFiles.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (selectedSection == LibraryFilterSection.TRASH) {
                                    Icons.Rounded.DeleteOutline
                                } else {
                                    Icons.Rounded.FolderOpen
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.size(56.dp)
                            )
                            Text(
                                text = when (selectedSection) {
                                    LibraryFilterSection.TRASH ->
                                        if (isAr) "سلة المحذوفات فارغة" else "Trash is empty"
                                    else ->
                                        if (isAr) "لا توجد مستندات بعد — اضغط (+) لإنشاء ملاحظة أو دفتر أو استيراد ملف"
                                        else "No documents yet — tap (+) to create a QuickNote, Whiteboard, Notebook, or import files"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (selectedSection != LibraryFilterSection.TRASH) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(
                                        onClick = { onCreateQuickNote(activeTargetSubjectId) }
                                    ) {
                                        Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (isAr) "ملاحظة سريعة" else "QuickNote")
                                    }
                                    Button(
                                        onClick = { onImportPdf(activeTargetSubjectId) }
                                    ) {
                                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (isAr) "استيراد PDF" else "Import PDF")
                                    }
                                }
                            }
                        }
                    }
                } else if (isGridView) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 152.dp),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("library_documents_grid")
                    ) {
                        items(
                            items = displayedFiles,
                            key = { it.id },
                            contentType = { "doc_grid_card" }
                        ) { doc ->
                            LibraryDocumentGridCard(
                                doc = doc,
                                folderName = subjectsById[doc.subjectId]?.title.orEmpty(),
                                pipelineSnapshot = pipelineSnapshotsByDocId[doc.id],
                                isTrashView = selectedSection == LibraryFilterSection.TRASH,
                                isAr = isAr,
                                pdfPageRenderer = pdfPageRenderer,
                                onOpen = { onOpenDocument(doc.subjectId, doc.id) },
                                onMoveToTrash = { onMoveToTrash(doc) },
                                onRestore = { onRestoreFromTrash(doc) },
                                onDeletePermanently = { onDeletePermanently(doc) }
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("library_documents_list")
                    ) {
                        items(
                            items = displayedFiles,
                            key = { it.id },
                            contentType = { "doc_list_row" }
                        ) { doc ->
                            LibraryDocumentListRow(
                                doc = doc,
                                folderName = subjectsById[doc.subjectId]?.title.orEmpty(),
                                pipelineSnapshot = pipelineSnapshotsByDocId[doc.id],
                                isTrashView = selectedSection == LibraryFilterSection.TRASH,
                                isAr = isAr,
                                onOpen = { onOpenDocument(doc.subjectId, doc.id) },
                                onMoveToTrash = { onMoveToTrash(doc) },
                                onRestore = { onRestoreFromTrash(doc) },
                                onDeletePermanently = { onDeletePermanently(doc) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNotebookCreator) {
        NewNotebookCreatorDialog(
            isWhiteboard = false,
            language = language,
            onDismiss = { showNotebookCreator = false },
            onConfirm = { title, template, color, pageCount ->
                showNotebookCreator = false
                onCreateNotebook(activeTargetSubjectId, title, template, color, pageCount)
            }
        )
    }

    if (showWhiteboardCreator) {
        NewNotebookCreatorDialog(
            isWhiteboard = true,
            language = language,
            onDismiss = { showWhiteboardCreator = false },
            onConfirm = { title, template, color, _ ->
                showWhiteboardCreator = false
                onCreateWhiteboard(activeTargetSubjectId, title, template, color)
            }
        )
    }

    if (showEmptyTrashConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyTrashConfirm = false },
            title = { Text(if (isAr) "إفراغ سلة المحذوفات؟" else "Empty Trash?") },
            text = {
                Text(
                    if (isAr) {
                        "سيتم حذف ${trashedPdfFiles.size} ملف نهائياً ولا يمكن التراجع عن ذلك."
                    } else {
                        "${trashedPdfFiles.size} item(s) will be permanently deleted and cannot be recovered."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEmptyTrashConfirm = false
                        onEmptyTrash()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(if (isAr) "حذف نهائي" else "Empty Trash")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyTrashConfirm = false }) {
                    Text(if (isAr) "إلغاء" else "Cancel")
                }
            }
        )
    }
}

@Composable
private fun LibrarySidebarContent(
    isAr: Boolean,
    subjects: List<StudySubject>,
    allActiveCount: Int,
    trashCount: Int,
    fileCountBySubject: Map<String, Int>,
    selectedSection: LibraryFilterSection,
    selectedFolderId: String?,
    onSelectAll: () -> Unit,
    onSelectTrash: () -> Unit,
    onSelectFolder: (StudySubject) -> Unit,
    onCreateFolder: () -> Unit,
    onOpenFolderWorkspace: (StudySubject) -> Unit,
    onEditFolder: (StudySubject) -> Unit,
    onDeleteFolder: (StudySubject) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item {
            SidebarNavItem(
                icon = Icons.Rounded.Inbox,
                label = if (isAr) "جميع الملفات" else "All Files",
                count = allActiveCount,
                selected = selectedSection == LibraryFilterSection.ALL_FILES,
                onClick = onSelectAll,
                testTag = "sidebar_all_files"
            )
        }
        item {
            SidebarNavItem(
                icon = Icons.Rounded.DeleteOutline,
                label = if (isAr) "سلة المحذوفات" else "Trash",
                count = trashCount,
                selected = selectedSection == LibraryFilterSection.TRASH,
                onClick = onSelectTrash,
                testTag = "sidebar_trash"
            )
        }

        item {
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isAr) "المجلدات" else "Folders",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(
                    onClick = onCreateFolder,
                    modifier = Modifier.testTag("sidebar_new_folder_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CreateNewFolder,
                        contentDescription = if (isAr) "مجلد جديد" else "New Folder",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        items(subjects, key = { it.id }) { subject ->
            val selected = selectedSection == LibraryFilterSection.FOLDER && selectedFolderId == subject.id
            val accent = SubjectAccentColors[subject.colorIndex.coerceIn(0, SubjectAccentColors.lastIndex)]
            val count = fileCountBySubject[subject.id] ?: 0
            var menuExpanded by remember { mutableStateOf(false) }

            Surface(
                onClick = { onSelectFolder(subject) },
                shape = RoundedCornerShape(ScholarRadius.sm),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f) else Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sidebar_folder_${subject.id}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (selected) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = if (selected) MaterialTheme.colorScheme.primary else accent,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = subject.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (count > 0) {
                        Surface(
                            shape = CircleShape,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            }
                        ) {
                            Text(
                                text = "$count",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = if (isAr) "خيارات المجلد" else "Folder options",
                                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (isAr) "فتح مساحة الدراسة" else "Open Study Workspace") },
                                leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenFolderWorkspace(subject)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (isAr) "تعديل المجلد" else "Edit Folder") },
                                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onEditFolder(subject)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (isAr) "حذف المجلد" else "Delete Folder", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    menuExpanded = false
                                    onDeleteFolder(subject)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SidebarNavItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(ScholarRadius.sm),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f) else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (count > 0) {
                Text(
                    text = "$count",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LibraryDocumentGridCard(
    doc: PdfFileEntity,
    folderName: String,
    pipelineSnapshot: DocumentPipelineSnapshot?,
    isTrashView: Boolean,
    isAr: Boolean,
    pdfPageRenderer: PdfPageRenderer,
    onOpen: () -> Unit,
    onMoveToTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeletePermanently: () -> Unit
) {
    var thumbnail by remember(doc.id, doc.localPath) {
        mutableStateOf(DocumentThumbnailMemoryCache.get(doc.id))
    }
    var menuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(doc.id, doc.localPath) {
        if (thumbnail != null) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            val file = File(doc.localPath)
            if (!file.exists()) return@withContext null
            when (DocumentFormat.fromStored(doc.docFormat)) {
                DocumentFormat.PDF -> pdfPageRenderer.renderThumbnailBitmap(file, maxWidthPx = 280)
                DocumentFormat.IMAGE -> MultiFormatDocumentExtractor.decodeSampledImageBitmap(file, maxDimensionPx = 280)
                else -> null
            }
        }
        if (loaded != null) {
            DocumentThumbnailMemoryCache.put(doc.id, loaded)
            thumbnail = loaded
        }
    }

    val dateStr = remember(doc.addedAtMillis, doc.trashedAtMillis, isTrashView) {
        val ts = if (isTrashView && doc.trashedAtMillis > 0L) doc.trashedAtMillis else doc.addedAtMillis
        formatLibraryTimestamp(ts)
    }
    val kindBadge = documentKindBadge(doc, isAr)

    Surface(
        onClick = { if (!isTrashView) onOpen() else menuOpen = true },
        shape = RoundedCornerShape(ScholarRadius.md),
        color = MaterialTheme.colorScheme.surface,
        border = studioHairlineBorder(0.72f),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("library_doc_card_${doc.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Document Page 1 Thumbnail Preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.84f)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                val bmp = thumbnail?.takeIf { !it.isRecycled }
                val imageBitmap = remember(bmp) { bmp?.asImageBitmap() }
                if (imageBitmap != null) {
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = doc.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = documentKindIcon(doc),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = doc.docFormat,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.Gray
                        )
                    }
                }

                // Kind badge pill
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.xs),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp)
                ) {
                    Text(
                        text = kindBadge,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                // Page count badge
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.xs),
                    color = Color.Black.copy(alpha = 0.58f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                ) {
                    Text(
                        text = "${doc.pageCount}p",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 11.sp,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                }
            }

            // Document Title & Meta
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc.displayName.removeSuffix(".pdf"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (folderName.isNotBlank()) {
                        Text(
                            text = folderName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontSize = 11.sp
                        )
                    }
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                    if (!isTrashView && pipelineSnapshot != null) {
                        Spacer(Modifier.height(4.dp))
                        DocumentHealthStatusBadge(snapshot = pipelineSnapshot, isAr = isAr)
                    }
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = if (isAr) "خيارات" else "Options",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false }
                    ) {
                        if (!isTrashView) {
                            DropdownMenuItem(
                                text = { Text(if (isAr) "فتح للكتابة والقراءة" else "Open Document") },
                                leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    onOpen()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (isAr) "نقل إلى السلة" else "Move to Trash", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    menuOpen = false
                                    onMoveToTrash()
                                }
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text(if (isAr) "استعادة" else "Restore") },
                                leadingIcon = { Icon(Icons.Rounded.RestoreFromTrash, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    menuOpen = false
                                    onRestore()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (isAr) "حذف نهائي" else "Delete Permanently", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    menuOpen = false
                                    onDeletePermanently()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryDocumentListRow(
    doc: PdfFileEntity,
    folderName: String,
    pipelineSnapshot: DocumentPipelineSnapshot?,
    isTrashView: Boolean,
    isAr: Boolean,
    onOpen: () -> Unit,
    onMoveToTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeletePermanently: () -> Unit
) {
    val dateStr = remember(doc.addedAtMillis, doc.trashedAtMillis, isTrashView) {
        val ts = if (isTrashView && doc.trashedAtMillis > 0L) doc.trashedAtMillis else doc.addedAtMillis
        formatLibraryTimestamp(ts)
    }

    Surface(
        onClick = { if (!isTrashView) onOpen() },
        shape = RoundedCornerShape(ScholarRadius.md),
        color = MaterialTheme.colorScheme.surface,
        border = studioHairlineBorder(0.7f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScholarSpacing.sm, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
        ) {
            Surface(
                shape = RoundedCornerShape(ScholarRadius.sm),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = documentKindIcon(doc),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.displayName.removeSuffix(".pdf"),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOfNotNull(
                        documentKindBadge(doc, isAr),
                        folderName.takeIf { it.isNotBlank() },
                        "${doc.pageCount}p",
                        dateStr
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!isTrashView && pipelineSnapshot != null) {
                    Spacer(Modifier.height(4.dp))
                    DocumentHealthStatusBadge(snapshot = pipelineSnapshot, isAr = isAr)
                }
            }
            if (!isTrashView) {
                IconButton(onClick = onMoveToTrash) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = if (isAr) "نقل للسلة" else "Move to Trash",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                IconButton(onClick = onRestore) {
                    Icon(
                        imageVector = Icons.Rounded.RestoreFromTrash,
                        contentDescription = if (isAr) "استعادة" else "Restore",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = onDeletePermanently) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteForever,
                        contentDescription = if (isAr) "حذف نهائي" else "Delete Permanently",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

private fun documentKindIcon(doc: PdfFileEntity): androidx.compose.ui.graphics.vector.ImageVector =
    when (doc.documentKind.uppercase()) {
        "QUICK_NOTE" -> Icons.Rounded.EditNote
        "WHITEBOARD" -> Icons.Rounded.Draw
        "NOTEBOOK" -> Icons.AutoMirrored.Rounded.MenuBook
        "IMAGE" -> Icons.Rounded.PhotoLibrary
        "EPUB", "OFFICE" -> Icons.Rounded.Description
        else -> Icons.Rounded.PictureAsPdf
    }

private fun documentKindBadge(doc: PdfFileEntity, isAr: Boolean): String =
    when (doc.documentKind.uppercase()) {
        "QUICK_NOTE" -> if (isAr) "ملاحظة" else "QuickNote"
        "WHITEBOARD" -> if (isAr) "سبورة" else "Board"
        "NOTEBOOK" -> if (isAr) "دفتر" else "Notebook"
        "IMAGE" -> if (isAr) "صور" else "Images"
        "EPUB" -> "EPUB"
        "OFFICE" -> doc.docFormat
        else -> doc.docFormat
    }

private fun matchesHealthFilter(
    status: ProcessingLifecycleStatus?,
    filter: LibraryHealthFilter
): Boolean = when (filter) {
    LibraryHealthFilter.ALL -> true
    LibraryHealthFilter.READY -> status == ProcessingLifecycleStatus.COMPLETED
    LibraryHealthFilter.PROCESSING -> status in setOf(
        ProcessingLifecycleStatus.WAITING,
        ProcessingLifecycleStatus.EXTRACTING,
        ProcessingLifecycleStatus.ANALYZING,
        ProcessingLifecycleStatus.INDEXING,
        ProcessingLifecycleStatus.PARTIALLY_READY
    )
    LibraryHealthFilter.NEEDS_ATTENTION -> status == ProcessingLifecycleStatus.COMPLETED_WITH_WARNINGS ||
        status == ProcessingLifecycleStatus.FAILED_RESUMABLE
}

@Composable
private fun DocumentHealthStatusBadge(
    snapshot: DocumentPipelineSnapshot,
    isAr: Boolean
) {
    val colors = MaterialTheme.scholarColors
    val (bg, fg, icon) = when (snapshot.lifecycleStatus) {
        ProcessingLifecycleStatus.COMPLETED ->
            Triple(colors.successContainer, colors.success, Icons.Rounded.CheckCircle)
        ProcessingLifecycleStatus.COMPLETED_WITH_WARNINGS ->
            Triple(colors.warningContainer, colors.warning, Icons.Rounded.WarningAmber)
        ProcessingLifecycleStatus.FAILED_RESUMABLE ->
            Triple(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, Icons.Rounded.ErrorOutline)
        ProcessingLifecycleStatus.PARTIALLY_READY,
        ProcessingLifecycleStatus.ANALYZING,
        ProcessingLifecycleStatus.INDEXING ->
            Triple(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, Icons.Rounded.Sync)
        ProcessingLifecycleStatus.EXTRACTING,
        ProcessingLifecycleStatus.WAITING ->
            Triple(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurfaceVariant, Icons.Rounded.HourglassTop)
    }
    Surface(
        shape = RoundedCornerShape(ScholarRadius.pill),
        color = bg,
        border = BorderStroke(0.5.dp, fg.copy(alpha = 0.25f)),
        modifier = Modifier.testTag("library_doc_health_${snapshot.documentId}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = snapshot.lifecycleStatus.label(isAr),
                tint = fg,
                modifier = Modifier.size(11.dp)
            )
            Text(
                text = snapshot.lifecycleStatus.label(isAr),
                style = MaterialTheme.typography.labelSmall,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
