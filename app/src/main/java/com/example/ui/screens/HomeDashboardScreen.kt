package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.local.PdfFileEntity
import com.example.data.remote.StudyActivity
import com.example.data.remote.StudySubject
import com.example.domain.pdf.IngestionProgress
import com.example.domain.rag.UnifiedKnowledgeSearchItem
import com.example.domain.rag.UnifiedKnowledgeSearchResult
import com.example.ui.components.AiActionableErrorCard
import com.example.ui.components.IngestionProgressCard
import com.example.ui.components.ScholarBadgeTone
import com.example.ui.components.ScholarHairlineDivider
import com.example.ui.components.ScholarLoadingState
import com.example.ui.components.ScholarSearchBar
import com.example.ui.components.ScholarSectionHeader
import com.example.ui.components.ScholarStatusBadge
import com.example.ui.components.home.HomeAcademicGreetingHeader
import com.example.ui.components.home.HomeActivityItemRow
import com.example.ui.components.home.HomeEmptySubjectsCard
import com.example.ui.components.home.HomeLearningPulseCard
import com.example.ui.components.home.HomePrimaryFocusCard
import com.example.ui.components.home.HomeQuickDiscoveryStrip
import com.example.ui.components.home.HomeRecentActivityCard
import com.example.ui.components.home.HomeRecentDocumentsShelf
import com.example.ui.components.home.HomeSubjectCard
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder
import com.example.ui.viewmodel.DataUiState

@Composable
fun HomeDashboardScreen(
    strings: StudyStrings,
    subjectsState: DataUiState<List<StudySubject>>,
    activitiesState: DataUiState<List<StudyActivity>>,
    isOnline: Boolean,
    ingestionProgress: IngestionProgress?,
    statusBanner: String?,
    onDismissBanner: () -> Unit,
    onOpenAiEngineClick: () -> Unit,
    onOpenSubject: (StudySubject) -> Unit,
    onAddSubjectClick: () -> Unit,
    onAddPdfsToExistingClick: () -> Unit,
    onEditSubject: (StudySubject) -> Unit,
    onDeleteSubject: (StudySubject) -> Unit,
    dueFlashcardsCount: Int = 0,
    weakTopicsCount: Int = 0,
    onQuickSnapSolve: () -> Unit = {},
    onQuickSmartboard: () -> Unit = {},
    onQuickExamLab: () -> Unit = {},
    language: AppLanguage = AppLanguage.AR,
    recentDocuments: List<PdfFileEntity> = emptyList(),
    onOpenDocument: (subjectId: String, fileId: String) -> Unit = { _, _ -> },
    onOpenMaterialsTab: () -> Unit = {},
    globalSearchResults: UnifiedKnowledgeSearchResult? = null,
    isGlobalSearching: Boolean = false,
    onGlobalSearchQueryChanged: (String) -> Unit = {},
    onOpenGlobalSearchResult: (UnifiedKnowledgeSearchItem) -> Unit = {}
) {
    var searchQuery by remember { mutableStateOf("") }
    var subjectToDelete by remember { mutableStateOf<StudySubject?>(null) }
    var showActivityPanel by rememberSaveable { mutableStateOf(false) }

    val subjects = (subjectsState as? DataUiState.Success)?.data.orEmpty()
    val activities = (activitiesState as? DataUiState.Success)?.data.orEmpty()
    val subjectsById = remember(subjects) { subjects.associateBy { it.id } }
    val filteredSubjects = remember(subjects, searchQuery) {
        if (searchQuery.isBlank()) subjects
        else subjects.filter {
            it.title.contains(searchQuery, ignoreCase = true) ||
                it.description.contains(searchQuery, ignoreCase = true)
        }
    }
    val sortedRecentDocs = remember(recentDocuments) {
        recentDocuments
            .sortedWith(
                compareByDescending<PdfFileEntity> { it.lastReadPage > 1 }
                    .thenByDescending { it.addedAtMillis }
            )
            .take(6)
    }
    val totalFiles = remember(subjects) { subjects.sumOf { it.fileCount } }
    val avgProgress = remember(subjects) {
        if (subjects.isEmpty()) 0 else subjects.sumOf { it.progressPercent } / subjects.size
    }
    val lastStudied = remember(subjects) {
        subjects.firstOrNull { it.lastFileName.isNotBlank() && it.lastPageRead > 0 }
            ?: subjects.firstOrNull()
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize()
    ) {
        val isTablet = maxWidth >= 840.dp
        val gridColumns = when {
            isTablet && !showActivityPanel && maxWidth >= 900.dp -> 3
            maxWidth >= 600.dp -> 2
            else -> 1
        }

        Column(modifier = Modifier.fillMaxSize()) {
            AnimatedVisibility(visible = !isOnline) {
                Surface(
                    color = MaterialTheme.scholarColors.warningContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = ScholarSpacing.md, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
                    ) {
                        Icon(
                            Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.scholarColors.onWarningContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = strings.offlineBanner,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.scholarColors.onWarningContainer
                        )
                    }
                }
            }

            if (!statusBanner.isNullOrBlank()) {
                AiActionableErrorCard(
                    message = statusBanner,
                    language = language,
                    onOpenAiEngineClick = onOpenAiEngineClick,
                    onDismiss = onDismissBanner,
                    modifier = Modifier.padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.xs)
                )
            }

            if (ingestionProgress != null) {
                IngestionProgressCard(
                    strings = strings,
                    progress = ingestionProgress,
                    modifier = Modifier.padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.xs)
                )
            }

            Row(modifier = Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(gridColumns),
                    contentPadding = PaddingValues(
                        horizontal = if (isTablet) ScholarSpacing.xl else ScholarSpacing.md,
                        vertical = ScholarSpacing.md
                    ),
                    horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    // 1. Primary Academic Greeting & Focus Card
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        val isArHeader = language == AppLanguage.AR
                        Column(verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                HomeAcademicGreetingHeader(
                                    language = language,
                                    subjectCount = subjects.size,
                                    dueFlashcardsCount = dueFlashcardsCount,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isTablet) {
                                    Surface(
                                        onClick = { showActivityPanel = !showActivityPanel },
                                        shape = RoundedCornerShape(ScholarRadius.pill),
                                        color = if (showActivityPanel) {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surface
                                        },
                                        border = studioHairlineBorder(0.7f),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("home_toggle_activity_sidebar_button")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.History,
                                                contentDescription = strings.recentActivity,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = if (activities.isNotEmpty()) {
                                                    "${strings.recentActivity} (${activities.size})"
                                                } else {
                                                    strings.recentActivity
                                                },
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                            HomePrimaryFocusCard(
                                strings = strings,
                                language = language,
                                subjectCount = subjects.size,
                                totalFiles = totalFiles,
                                overallProgress = avgProgress,
                                lastStudiedSubject = lastStudied,
                                onResumeSubject = onOpenSubject,
                                onAddSubjectClick = onAddSubjectClick,
                                onImportMaterialClick = onAddPdfsToExistingClick
                            )
                        }
                    }

                    // 2. Actionable Learning Pulse (only when cards are due or weak topics exist)
                    if (dueFlashcardsCount > 0 || weakTopicsCount > 0) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            HomeLearningPulseCard(
                                strings = strings,
                                dueFlashcardsCount = dueFlashcardsCount,
                                weakTopicsCount = weakTopicsCount,
                                onOpenStudyTools = onQuickExamLab
                            )
                        }
                    }

                    // 3. Recent Materials Shelf (only when real active documents exist)
                    if (sortedRecentDocs.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            HomeRecentDocumentsShelf(
                                language = language,
                                recentDocuments = sortedRecentDocs,
                                subjectsById = subjectsById,
                                isTablet = isTablet,
                                onOpenDocument = onOpenDocument,
                                onOpenMaterialsTab = onOpenMaterialsTab
                            )
                        }
                    }

                    // 4. Compact Feature Discovery Strip (skips redundant NavigationRail tabs on tablet)
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        HomeQuickDiscoveryStrip(
                            strings = strings,
                            language = language,
                            isTablet = isTablet,
                            onQuickSnapSolve = onQuickSnapSolve,
                            onQuickSmartboard = onQuickSmartboard,
                            onQuickExamLab = onQuickExamLab,
                            onOpenMaterialsTab = onOpenMaterialsTab
                        )
                    }

                    // 5. Subjects Header, Add Subject CTA & Cross-Subject Unified Search
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        val isAr = language == AppLanguage.AR
                        if (isTablet) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
                                ) {
                                    Text(
                                        text = strings.subjects,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    ScholarStatusBadge(
                                        label = "${subjects.size}",
                                        tone = ScholarBadgeTone.PRIMARY
                                    )
                                }

                                if (subjects.isNotEmpty()) {
                                    ScholarSearchBar(
                                        value = searchQuery,
                                        onValueChange = {
                                            searchQuery = it
                                            onGlobalSearchQueryChanged(it)
                                        },
                                        placeholder = if (isAr) "ابحث في المواد والملفات..." else "Search subjects & files...",
                                        testTag = "search_subjects_input",
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    Spacer(Modifier.weight(1f))
                                }

                                Button(
                                    onClick = onAddSubjectClick,
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("add_subject_button")
                                ) {
                                    Icon(
                                        Icons.Rounded.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = strings.addSubject,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
                                    ) {
                                        Text(
                                            text = strings.subjects,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onBackground
                                        )
                                        ScholarStatusBadge(
                                            label = "${subjects.size}",
                                            tone = ScholarBadgeTone.PRIMARY
                                        )
                                    }

                                    Button(
                                        onClick = onAddSubjectClick,
                                        shape = RoundedCornerShape(ScholarRadius.sm),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("add_subject_button")
                                    ) {
                                        Icon(
                                            Icons.Rounded.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = strings.addSubject,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                if (subjects.isNotEmpty()) {
                                    ScholarSearchBar(
                                        value = searchQuery,
                                        onValueChange = {
                                            searchQuery = it
                                            onGlobalSearchQueryChanged(it)
                                        },
                                        placeholder = if (isAr) "ابحث في المواد وجميع الملفات المفهرسة..." else "Search subjects & all indexed files...",
                                        testTag = "search_subjects_input"
                                    )
                                }
                            }
                        }
                    }

                    if (searchQuery.trim().length >= 2 && (isGlobalSearching || globalSearchResults != null)) {
                        item(key = "global_unified_search_results", span = { GridItemSpan(maxLineSpan) }) {
                            val isArSearch = language == AppLanguage.AR
                            Surface(
                                shape = RoundedCornerShape(ScholarRadius.lg),
                                color = MaterialTheme.colorScheme.surface,
                                border = studioHairlineBorder(0.75f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("global_search_results_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(ScholarSpacing.md),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(
                                                text = if (isArSearch) "نتائج البحث الموحّد عبر المواد" else "Cross-Subject Unified Results",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            val totalHits = globalSearchResults?.items?.size ?: 0
                                            if (!isGlobalSearching && totalHits > 0) {
                                                ScholarStatusBadge(
                                                    label = "$totalHits",
                                                    tone = ScholarBadgeTone.PRIMARY
                                                )
                                            }
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (isGlobalSearching) {
                                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                            }
                                            IconButton(
                                                onClick = {
                                                    searchQuery = ""
                                                    onGlobalSearchQueryChanged("")
                                                },
                                                modifier = Modifier.testTag("global_search_clear_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = if (isArSearch) "مسح البحث" else "Clear search",
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                    if (globalSearchResults?.hasMixedSubjects == true) {
                                        Text(
                                            text = if (isArSearch) "تنبيه: النتائج التالية مأخوذة من مواد مختلفة وموسومة بمصدر كل نتيجة."
                                            else "Note: Results span multiple subjects; each item lists its exact source.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.scholarColors.warning
                                        )
                                    }
                                    val hits = globalSearchResults?.items.orEmpty()
                                    if (!isGlobalSearching && hits.isEmpty()) {
                                        Text(
                                            text = if (isArSearch) "لا توجد مقاطع مطابقة في الملفات المفهرسة." else "No matching excerpts in indexed files.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        hits.take(6).forEach { hit ->
                                            Surface(
                                                onClick = { onOpenGlobalSearchResult(hit) },
                                                shape = RoundedCornerShape(ScholarRadius.md),
                                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .testTag("global_search_hit_${hit.fileId}_p${hit.pageNumber}")
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Text(
                                                        text = hit.citationLabel,
                                                        style = MaterialTheme.typography.labelMedium,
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
                        }
                    }

                    // 6. Subjects Grid / Loading / Error / Empty
                    when (subjectsState) {
                        is DataUiState.Loading -> {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                ScholarLoadingState(label = strings.subjects)
                            }
                        }
                        is DataUiState.Error -> {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                AiActionableErrorCard(
                                    message = subjectsState.message,
                                    language = language,
                                    onOpenAiEngineClick = onOpenAiEngineClick
                                )
                            }
                        }
                        is DataUiState.Success -> {
                            if (filteredSubjects.isEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    HomeEmptySubjectsCard(
                                        strings = strings,
                                        onAddSubjectClick = onAddSubjectClick
                                    )
                                }
                            } else {
                                items(
                                    items = filteredSubjects,
                                    key = { it.id },
                                    contentType = { "subject_card" }
                                ) { subject ->
                                    HomeSubjectCard(
                                        subject = subject,
                                        strings = strings,
                                        onClick = { onOpenSubject(subject) },
                                        onEdit = { onEditSubject(subject) },
                                        onDelete = { subjectToDelete = subject }
                                    )
                                }
                            }
                        }
                    }

                    // 7. Recent Activity (visible top-3 preview on phones, full list in side pane on tablets)
                    if (!isTablet && activities.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            HomeRecentActivityCard(
                                strings = strings,
                                language = language,
                                activities = activities,
                                onActivityClick = { act ->
                                    subjects.firstOrNull { it.id == act.subjectId }?.let(onOpenSubject)
                                }
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = isTablet && showActivityPanel) {
                    Row(modifier = Modifier.fillMaxHeight()) {
                        VerticalDivider(
                            thickness = 0.75.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.48f)
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .width(304.dp)
                                .fillMaxHeight()
                        ) {
                            LazyColumn(
                                contentPadding = PaddingValues(ScholarSpacing.md),
                                verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
                            ) {
                                item {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        ScholarSectionHeader(
                                            title = strings.recentActivity,
                                            icon = Icons.Rounded.History,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = { showActivityPanel = false },
                                            modifier = Modifier.testTag("home_close_activity_sidebar_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = strings.cancel,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(ScholarSpacing.xs))
                                    ScholarHairlineDivider()
                                    Spacer(Modifier.height(ScholarSpacing.xs))
                                }
                                if (activities.isEmpty()) {
                                    item {
                                        Text(
                                            text = strings.noActivityYet,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(vertical = ScholarSpacing.md)
                                        )
                                    }
                                } else {
                                    items(activities, key = { it.id }) { act ->
                                        HomeActivityItemRow(
                                            activity = act,
                                            onClick = {
                                                subjects.firstOrNull { it.id == act.subjectId }
                                                    ?.let(onOpenSubject)
                                            }
                                        )
                                        ScholarHairlineDivider(horizontalInset = 4.dp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    subjectToDelete?.let { subj ->
        AlertDialog(
            onDismissRequest = { subjectToDelete = null },
            title = { Text(subj.title, style = MaterialTheme.typography.titleLarge) },
            text = { Text(strings.confirmDeleteSubject, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSubject(subj)
                        subjectToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(ScholarRadius.sm)
                ) { Text(strings.delete) }
            },
            dismissButton = {
                TextButton(onClick = { subjectToDelete = null }) { Text(strings.cancel) }
            }
        )
    }
}
