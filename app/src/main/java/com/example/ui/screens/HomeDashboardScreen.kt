package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.AiUsageStats
import com.example.data.ai.GeminiModelOption
import com.example.data.remote.StudyActivity
import com.example.data.remote.StudySubject
import com.example.domain.pdf.IngestionProgress
import com.example.ui.components.AiActionableErrorCard
import com.example.ui.components.GeminiModelUsageChip
import com.example.ui.components.IngestionProgressCard
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.ui.components.ScholarArchitecturalMasthead
import com.example.ui.components.ScholarAtelierMonogram
import com.example.ui.components.ScholarBadgeTone
import com.example.ui.components.ScholarFolioRingProgress
import com.example.ui.components.ScholarHairlineDivider
import com.example.ui.components.ScholarLoadingState
import com.example.ui.components.ScholarSearchBar
import com.example.ui.components.ScholarSectionHeader
import com.example.ui.components.ScholarStatusBadge
import com.example.ui.components.iconForKey
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.SubjectAccentColors
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder
import com.example.domain.rag.UnifiedKnowledgeSearchItem
import com.example.domain.rag.UnifiedKnowledgeSearchResult
import com.example.ui.viewmodel.DataUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeDashboardScreen(
    strings: StudyStrings,
    subjectsState: DataUiState<List<StudySubject>>,
    activitiesState: DataUiState<List<StudyActivity>>,
    isOnline: Boolean,
    isDarkTheme: Boolean,
    selectedModel: GeminiModelOption,
    aiUsageStats: AiUsageStats,
    ingestionProgress: IngestionProgress?,
    statusBanner: String?,
    onDismissBanner: () -> Unit,
    onOpenAiEngineClick: () -> Unit,
    onOpenSubject: (StudySubject) -> Unit,
    onAddSubjectClick: () -> Unit,
    onAddPdfsToExistingClick: () -> Unit,
    onEditSubject: (StudySubject) -> Unit,
    onDeleteSubject: (StudySubject) -> Unit,
    onToggleTheme: () -> Unit,
    onToggleLanguage: () -> Unit,
    isSignedIn: Boolean,
    onOpenAccountClick: () -> Unit,
    isMaterialsOnlyMode: Boolean = false,
    showTopBar: Boolean = true,
    dueFlashcardsCount: Int = 0,
    weakTopicsCount: Int = 0,
    onQuickSnapSolve: () -> Unit = {},
    onQuickSmartboard: () -> Unit = {},
    onQuickExamLab: () -> Unit = {},
    language: AppLanguage = AppLanguage.AR,
    globalSearchResults: UnifiedKnowledgeSearchResult? = null,
    isGlobalSearching: Boolean = false,
    onGlobalSearchQueryChanged: (String) -> Unit = {},
    onOpenGlobalSearchResult: (UnifiedKnowledgeSearchItem) -> Unit = {}
) {
    var searchQuery by remember { mutableStateOf("") }
    var subjectToDelete by remember { mutableStateOf<StudySubject?>(null) }

    val subjects = (subjectsState as? DataUiState.Success)?.data.orEmpty()
    val activities = (activitiesState as? DataUiState.Success)?.data.orEmpty()
    val filteredSubjects = remember(subjects, searchQuery) {
        if (searchQuery.isBlank()) subjects
        else subjects.filter {
            it.title.contains(searchQuery, ignoreCase = true) ||
                it.description.contains(searchQuery, ignoreCase = true)
        }
    }
    val totalFiles = remember(subjects) { subjects.sumOf { it.fileCount } }
    val avgProgress = remember(subjects) {
        if (subjects.isEmpty()) 0 else subjects.sumOf { it.progressPercent } / subjects.size
    }

    val dashboardBody: @Composable (Modifier) -> Unit = { contentModifier ->
        BoxWithConstraints(
            modifier = contentModifier.fillMaxSize()
        ) {
            val isTablet = maxWidth >= 840.dp
            val gridColumns = when {
                maxWidth >= 1180.dp -> 3
                maxWidth >= 600.dp -> 2
                else -> 1
            }

            Column(modifier = Modifier.fillMaxSize()) {
                // Offline status strip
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
                    // Main Dashboard Canvas
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(gridColumns),
                        contentPadding = PaddingValues(
                            horizontal = if (isTablet) ScholarSpacing.xl else ScholarSpacing.md,
                            vertical = ScholarSpacing.md
                        ),
                        horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md),
                        modifier = Modifier
                            .weight(if (isTablet) 2.4f else 1f)
                            .fillMaxHeight()
                    ) {
                        if (!isMaterialsOnlyMode) {
                            // 1. Compact Studio Status & Quick-Resume Header (No duplicate buttons here)
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                val lastStudied = remember(subjects) {
                                    subjects.firstOrNull { it.lastFileName.isNotBlank() && it.lastPageRead > 0 }
                                        ?: subjects.firstOrNull()
                                }
                                ScholarStudioHeroCard(
                                    strings = strings,
                                    language = language,
                                    subjectCount = subjects.size,
                                    totalFiles = totalFiles,
                                    overallProgress = avgProgress,
                                    lastStudiedSubject = lastStudied,
                                    onResumeSubject = onOpenSubject
                                )
                            }

                            // 2. Single-Row Ergonomic Tool Dock (Replaces the 3 stacked rows of giant cards)
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                ScholarStudioShortcutsGrid(
                                    strings = strings,
                                    language = language,
                                    onQuickSnapSolve = onQuickSnapSolve,
                                    onQuickSmartboard = onQuickSmartboard,
                                    onQuickExamLab = onQuickExamLab,
                                    onUploadClick = if (subjects.isNotEmpty()) onAddPdfsToExistingClick else onAddSubjectClick
                                )
                            }

                            // 3. SM-2 Spaced Repetition & Weak Topics Learning Pulse (only when actionable)
                            if (dueFlashcardsCount > 0 || weakTopicsCount > 0) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    LearningPulseCard(
                                        strings = strings,
                                        dueFlashcardsCount = dueFlashcardsCount,
                                        weakTopicsCount = weakTopicsCount,
                                        onOpenStudyTools = onQuickExamLab
                                    )
                                }
                            }
                        } else {
                            // Materials Library Architectural Masthead
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                MaterialsLibraryHeaderCard(
                                    strings = strings,
                                    language = language,
                                    subjectCount = subjects.size,
                                    totalFiles = totalFiles,
                                    hasSubjects = subjects.isNotEmpty(),
                                    onAddSubjectClick = onAddSubjectClick,
                                    onUploadMaterialsClick = onAddPdfsToExistingClick
                                )
                            }
                        }

                        // 4. Subjects Command Bar (Primary Creation + PDF Upload + Search in One Logical Place)
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            val isAr = language == AppLanguage.AR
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

                                    // Ergonomic Action Buttons Positioned Directly Next to Subjects Header
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (subjects.isNotEmpty()) {
                                            FilledTonalButton(
                                                onClick = onAddPdfsToExistingClick,
                                                shape = RoundedCornerShape(ScholarRadius.sm),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("add_pdfs_to_existing_button")
                                            ) {
                                                Icon(
                                                    Icons.Rounded.UploadFile,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(Modifier.width(5.dp))
                                                Text(
                                                    text = if (isAr) "رفع PDF" else "Add PDF",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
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
                                }

                                if (subjects.isNotEmpty()) {
                                    ScholarSearchBar(
                                        value = searchQuery,
                                        onValueChange = {
                                            searchQuery = it
                                            onGlobalSearchQueryChanged(it)
                                        },
                                        placeholder = if (language == AppLanguage.AR) "ابحث في المواد وجميع الملفات المفهرسة..." else "Search subjects & all indexed files...",
                                        testTag = "search_subjects_input"
                                    )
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

                        // 5. Subjects Loading / Error / Empty / Grid (Immediately Above the Fold!)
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
                                        EmptySubjectsCard(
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
                                        SubjectCard(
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

                        // 6. On Phones/Compact screens, show Recent Activity as a clean collapsible drawer card
                        if (!isTablet && !isMaterialsOnlyMode && activities.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Spacer(Modifier.height(ScholarSpacing.xs))
                                RecentActivitySection(
                                    strings = strings,
                                    activities = activities,
                                    onActivityClick = { act ->
                                        subjects.firstOrNull { it.id == act.subjectId }?.let(onOpenSubject)
                                    }
                                )
                            }
                        }
                    }

                    // Tablet Supporting Pane: Recent Activity Feed
                    if (isTablet && !isMaterialsOnlyMode) {
                        VerticalDivider(
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            LazyColumn(
                                contentPadding = PaddingValues(ScholarSpacing.lg),
                                verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
                            ) {
                                item {
                                    ScholarSectionHeader(
                                        title = strings.recentActivity,
                                        icon = Icons.Rounded.History
                                    )
                                    Spacer(Modifier.height(ScholarSpacing.sm))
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
                                        ActivityItemRow(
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

    if (showTopBar) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ScholarAtelierMonogram(size = 36.dp)
                            Column {
                                Text(
                                    text = strings.appTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = strings.appSubtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    actions = {
                        GeminiModelUsageChip(
                            selectedModel = selectedModel,
                            usageStats = aiUsageStats,
                            onClick = onOpenAiEngineClick,
                            modifier = Modifier.padding(end = 4.dp)
                        )
                        TextButton(
                            onClick = onToggleLanguage,
                            modifier = Modifier.testTag("dashboard_language_toggle")
                        ) {
                            Icon(Icons.Rounded.Language, contentDescription = strings.toggleLanguage, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.toggleLanguage, style = MaterialTheme.typography.labelMedium)
                        }
                        IconButton(
                            onClick = onToggleTheme,
                            modifier = Modifier.testTag("dashboard_theme_toggle")
                        ) {
                            Icon(
                                imageVector = if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                contentDescription = strings.toggleTheme
                            )
                        }
                        IconButton(
                            onClick = onOpenAccountClick,
                            modifier = Modifier.testTag("dashboard_account_button")
                        ) {
                            Icon(
                                imageVector = if (isSignedIn) Icons.Rounded.CloudDone else Icons.Rounded.AccountCircle,
                                contentDescription = if (isSignedIn) strings.signOut else strings.signInWithGoogle,
                                tint = if (isSignedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }
        ) { innerPadding ->
            dashboardBody(
                Modifier
                    .padding(innerPadding)
                    .navigationBarsPadding()
            )
        }
    } else {
        dashboardBody(Modifier)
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

@Composable
private fun ScholarStudioHeroCard(
    strings: StudyStrings,
    language: AppLanguage,
    subjectCount: Int,
    totalFiles: Int,
    overallProgress: Int,
    lastStudiedSubject: StudySubject?,
    onResumeSubject: (StudySubject) -> Unit
) {
    val semantic = MaterialTheme.scholarColors
    val isAr = language == AppLanguage.AR

    Surface(
        shape = RoundedCornerShape(ScholarRadius.lg),
        color = semantic.obsidianSurface,
        border = BorderStroke(1.dp, semantic.obsidianBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScholarSpacing.md, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Row: Compact Telemetry Pills + Mastery Ring
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (isAr) "مرصد الإتقان الأكاديمي" else "ACADEMIC MASTERY PULSE",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = semantic.brassOnDark
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HeroInlineStatPill(
                            label = strings.subjects,
                            value = "$subjectCount"
                        )
                        HeroInlineStatPill(
                            label = if (isAr) "الملفات" else "Files",
                            value = "$totalFiles"
                        )
                        HeroInlineStatPill(
                            label = if (isAr) "الإتقان" else "Mastery",
                            value = "$overallProgress%",
                            highlight = true
                        )
                    }
                }

                // Compact 48dp Mastery Ring
                val clamped = (overallProgress / 100f).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokePx = 4.dp.toPx()
                        drawArc(
                            color = semantic.obsidianBorder.copy(alpha = 0.7f),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                        if (clamped > 0f) {
                            drawArc(
                                color = semantic.brassOnDark,
                                startAngle = -90f,
                                sweepAngle = 360f * clamped,
                                useCenter = false,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round)
                            )
                        }
                    }
                    Text(
                        text = "$overallProgress%",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        fontWeight = FontWeight.Bold,
                        color = semantic.onObsidian
                    )
                }
            }

            // 1-Tap "Resume Last Session" Bar (Replaces the duplicate 5-subject horizontal list!)
            if (lastStudiedSubject != null) {
                val accent = SubjectAccentColors[
                    lastStudiedSubject.colorIndex.coerceIn(0, SubjectAccentColors.lastIndex)
                ]
                Surface(
                    onClick = { onResumeSubject(lastStudiedSubject) },
                    shape = RoundedCornerShape(ScholarRadius.sm),
                    color = semantic.obsidianSurfaceElevated,
                    border = BorderStroke(1.dp, semantic.brassOnDark.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("recent_subject_${lastStudiedSubject.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(ScholarRadius.xs))
                                .background(accent.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = iconForKey(lastStudiedSubject.iconKey),
                                contentDescription = null,
                                tint = semantic.brassOnDark,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                text = "${strings.homeContinueLearning}: ${lastStudiedSubject.title}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = semantic.onObsidian,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (lastStudiedSubject.lastFileName.isNotBlank() && lastStudiedSubject.lastPageRead > 0) {
                                    strings.lastReadLabel(
                                        lastStudiedSubject.lastFileName.take(28),
                                        lastStudiedSubject.lastPageRead
                                    )
                                } else {
                                    strings.progressLabel(lastStudiedSubject.progressPercent)
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = semantic.onObsidianMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.xs),
                            color = semantic.brassOnDark,
                            contentColor = semantic.obsidianSurface
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (isAr) "متابعة" else "Resume",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroInlineStatPill(
    label: String,
    value: String,
    highlight: Boolean = false
) {
    val semantic = MaterialTheme.scholarColors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
            fontWeight = FontWeight.Bold,
            color = if (highlight) semantic.brassOnDark else semantic.onObsidian
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = semantic.onObsidianMuted
        )
    }
}

@Composable
private fun ScholarStudioShortcutsGrid(
    strings: StudyStrings,
    language: AppLanguage,
    onQuickSnapSolve: () -> Unit,
    onQuickSmartboard: () -> Unit,
    onQuickExamLab: () -> Unit,
    onUploadClick: () -> Unit
) {
    val semantic = MaterialTheme.scholarColors
    val isAr = language == AppLanguage.AR

    // Single-Row Ergonomic Command Dock (Replaces the 3 stacked banner rows)
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        item {
            CompactCommandPill(
                icon = Icons.Rounded.CameraAlt,
                label = if (isAr) "حل المسائل بالكاميرا" else "Snap & Solve",
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                iconTint = semantic.brassOnDark,
                testTagName = "quick_action_snap_solve",
                onClick = onQuickSnapSolve
            )
        }
        item {
            CompactCommandPill(
                icon = Icons.Rounded.Draw,
                label = if (isAr) "السبورة الذكية" else "Smartboard",
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                iconTint = MaterialTheme.colorScheme.tertiary,
                testTagName = "quick_action_smartboard",
                onClick = onQuickSmartboard
            )
        }
        item {
            CompactCommandPill(
                icon = Icons.Rounded.Timer,
                label = if (isAr) "مختبر الاختبارات" else "Exam Lab",
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                iconTint = semantic.brassAccent,
                testTagName = "quick_action_exam_lab",
                onClick = onQuickExamLab
            )
        }
        item {
            CompactCommandPill(
                icon = Icons.Rounded.UploadFile,
                label = strings.uploadMaterials,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                iconTint = MaterialTheme.colorScheme.primary,
                testTagName = "quick_action_upload_materials",
                onClick = onUploadClick
            )
        }
    }
}

@Composable
private fun CompactCommandPill(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    contentColor: Color,
    iconTint: Color,
    testTagName: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(ScholarRadius.pill),
        color = containerColor,
        contentColor = contentColor,
        border = studioHairlineBorder(0.85f),
        shadowElevation = 1.dp,
        modifier = Modifier
            .height(44.dp)
            .testTag(testTagName)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SubjectCard(
    subject: StudySubject,
    strings: StudyStrings,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val accent = SubjectAccentColors[subject.colorIndex.coerceIn(0, SubjectAccentColors.lastIndex)]
    var menuExpanded by remember { mutableStateOf(false) }

    // Hardcover Academic Folio Dossier Card
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(ScholarRadius.md),
        border = studioHairlineBorder(0.85f),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("subject_card_${subject.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            // Signature Vertical Hardcover Book-Spine Accent Strip
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .fillMaxHeight()
                    .background(accent)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(ScholarSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
                ) {
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.xs),
                        color = accent.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = iconForKey(subject.iconKey),
                                contentDescription = subject.title,
                                tint = accent,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = subject.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (subject.description.isNotBlank()) {
                            Text(
                                text = subject.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(ScholarSizes.minTouchTarget)
                        ) {
                            Icon(
                                Icons.Rounded.MoreVert,
                                contentDescription = "Options",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(strings.editSubjectTitle) },
                                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onEdit()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.delete, color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDelete()
                                }
                            )
                        }
                    }
                }

                ScholarHairlineDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(ScholarRadius.xs)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.PictureAsPdf,
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp),
                                        tint = accent
                                    )
                                    Text(
                                        text = strings.filesCount(subject.fileCount),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(ScholarRadius.xs)
                            ) {
                                Text(
                                    text = strings.pagesCount(subject.totalPages),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        if (subject.lastPageRead > 0 && subject.lastFileName.isNotBlank()) {
                            Text(
                                text = strings.lastReadLabel(subject.lastFileName.take(22), subject.lastPageRead),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(Modifier.width(ScholarSpacing.sm))

                    // Precision Canvas Circular Folio Mastery Ring
                    ScholarFolioRingProgress(
                        progress = (subject.progressPercent / 100f).coerceIn(0f, 1f),
                        accentColor = accent,
                        size = 48.dp
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptySubjectsCard(
    strings: StudyStrings,
    onAddSubjectClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(ScholarRadius.lg),
        color = MaterialTheme.colorScheme.surface,
        border = studioHairlineBorder(0.7f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScholarSpacing.xl, vertical = ScholarSpacing.xxl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_library),
                contentDescription = strings.noSubjectsTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(width = 200.dp, height = 144.dp)
                    .clip(RoundedCornerShape(ScholarRadius.md))
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = strings.noSubjectsTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = strings.noSubjectsHint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onAddSubjectClick,
                shape = RoundedCornerShape(ScholarRadius.sm),
                modifier = Modifier
                    .height(ScholarSizes.buttonHeight)
                    .testTag("empty_add_subject_button")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(strings.addSubject, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun RecentActivitySection(
    strings: StudyStrings,
    activities: List<StudyActivity>,
    onActivityClick: (StudyActivity) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(ScholarRadius.md),
        color = MaterialTheme.colorScheme.surface,
        border = studioHairlineBorder(0.68f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = ScholarSpacing.md, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = strings.recentActivity,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    ScholarStatusBadge(
                        label = "${activities.size}",
                        tone = ScholarBadgeTone.NEUTRAL
                    )
                }
                Text(
                    text = if (expanded) "▲" else "▼",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column {
                    ScholarHairlineDivider()
                    val displayed = activities.take(6)
                    displayed.forEachIndexed { idx, act ->
                        ActivityItemRow(activity = act, onClick = { onActivityClick(act) })
                        if (idx < displayed.lastIndex) {
                            ScholarHairlineDivider(horizontalInset = ScholarSpacing.md)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityItemRow(
    activity: StudyActivity,
    onClick: () -> Unit
) {
    val semantic = MaterialTheme.scholarColors
    val (icon, nodeColor) = when (activity.activityType) {
        "UPLOAD" -> Icons.Rounded.UploadFile to MaterialTheme.colorScheme.primary
        "QUIZ" -> Icons.Rounded.Quiz to semantic.brassAccent
        "FLASHCARD" -> Icons.Rounded.Style to MaterialTheme.colorScheme.tertiary
        else -> Icons.Rounded.AutoAwesome to MaterialTheme.colorScheme.primary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
    ) {
        // Editorial timeline node marker
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(nodeColor)
        )
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(ScholarRadius.xs))
                .background(nodeColor.copy(alpha = 0.11f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = nodeColor,
                modifier = Modifier.size(17.dp)
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = activity.subjectTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = activity.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LearningPulseCard(
    strings: StudyStrings,
    dueFlashcardsCount: Int,
    weakTopicsCount: Int,
    onOpenStudyTools: () -> Unit
) {
    val semantic = MaterialTheme.scholarColors
    val accent = if (weakTopicsCount > 0) semantic.warning else MaterialTheme.colorScheme.primary
    val iconBg = if (weakTopicsCount > 0) semantic.warningContainer else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)

    Surface(
        onClick = onOpenStudyTools,
        shape = RoundedCornerShape(ScholarRadius.md),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_learning_pulse_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(ScholarRadius.sm))
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (weakTopicsCount > 0) Icons.Rounded.WarningAmber else Icons.Rounded.Flip,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = strings.analyticsWeakPulseTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val details = buildList {
                    if (dueFlashcardsCount > 0) add(strings.sm2DueToday(dueFlashcardsCount))
                    if (weakTopicsCount > 0) add("${strings.analyticsWeakBadge}: $weakTopicsCount")
                }.joinToString("  •  ")
                Text(
                    text = details,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FilledTonalButton(
                onClick = onOpenStudyTools,
                shape = RoundedCornerShape(ScholarRadius.sm),
                modifier = Modifier
                    .heightIn(min = ScholarSizes.buttonHeight)
                    .testTag("pulse_open_tools_button")
            ) {
                Text(strings.navTools, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun MaterialsLibraryHeaderCard(
    strings: StudyStrings,
    language: AppLanguage,
    subjectCount: Int,
    totalFiles: Int,
    hasSubjects: Boolean,
    onAddSubjectClick: () -> Unit,
    onUploadMaterialsClick: () -> Unit
) {
    val semantic = MaterialTheme.scholarColors
    val isAr = language == AppLanguage.AR

    ScholarArchitecturalMasthead(
        eyebrow = if (isAr) "أرشيف المقررات • ARCHIVE" else "COURSE ARCHIVE • FOLIO VAULT",
        title = strings.navMaterials,
        subtitle = "${strings.subjects}: $subjectCount  •  ${strings.filesCount(totalFiles)}  •  PDF, DOCX, PPTX, TXT",
        backgroundArtRes = R.drawable.img_atelier_hero_banner_1796856357139
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
        ) {
            Button(
                onClick = onAddSubjectClick,
                shape = RoundedCornerShape(ScholarRadius.sm),
                colors = ButtonDefaults.buttonColors(
                    containerColor = semantic.brassOnDark,
                    contentColor = semantic.obsidianSurface
                ),
                modifier = Modifier
                    .height(ScholarSizes.buttonHeight)
                    .testTag("materials_add_subject_button")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(strings.addSubject, fontWeight = FontWeight.Bold)
            }
            if (hasSubjects) {
                OutlinedButton(
                    onClick = onUploadMaterialsClick,
                    shape = RoundedCornerShape(ScholarRadius.sm),
                    border = BorderStroke(1.dp, semantic.onObsidian.copy(alpha = 0.35f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = semantic.obsidianSurfaceElevated.copy(alpha = 0.55f),
                        contentColor = semantic.onObsidian
                    ),
                    modifier = Modifier
                        .height(ScholarSizes.buttonHeight)
                        .testTag("materials_upload_files_button")
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.uploadMaterials)
                }
            }
        }
    }
}
