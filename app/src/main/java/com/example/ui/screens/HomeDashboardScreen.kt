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
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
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
import com.example.ui.components.iconForKey
import com.example.ui.theme.AcademicTealDeep
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.ScholarAmberLight
import com.example.ui.theme.SubjectAccentColors
import com.example.ui.theme.studioHairlineBorder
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
    language: AppLanguage = AppLanguage.AR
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
                // Offline status banner
                AnimatedVisibility(visible = !isOnline) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Rounded.CloudOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = strings.offlineBanner,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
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
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }

                if (ingestionProgress != null) {
                    IngestionProgressCard(
                        strings = strings,
                        progress = ingestionProgress,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }

                Row(modifier = Modifier.fillMaxSize()) {
                    // Main Dashboard Content
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(gridColumns),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .weight(if (isTablet) 2.3f else 1f)
                            .fillMaxHeight()
                    ) {
                        if (!isMaterialsOnlyMode) {
                            // Hero Dashboard Banner + Primary Action Buttons
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                DashboardHeroCard(
                                    strings = strings,
                                    subjectCount = subjects.size,
                                    totalFiles = totalFiles,
                                    overallProgress = avgProgress,
                                    hasSubjects = subjects.isNotEmpty(),
                                    onAddSubjectClick = onAddSubjectClick,
                                    onAddPdfsToExistingClick = onAddPdfsToExistingClick
                                )
                            }

                            // Editorial Studio 2x2 Bento Quick-Launch Grid
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                SolvelyQuickActionsRow(
                                    strings = strings,
                                    onQuickSnapSolve = onQuickSnapSolve,
                                    onQuickSmartboard = onQuickSmartboard,
                                    onQuickExamLab = onQuickExamLab,
                                    onUploadClick = if (subjects.isNotEmpty()) onAddPdfsToExistingClick else onAddSubjectClick
                                )
                            }

                            // SM-2 Spaced Repetition & Weak Topics Learning Pulse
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

                            // Recently Studied Strip
                            if (subjects.isNotEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = strings.homeContinueLearning,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            items(subjects.take(5), key = { "recent_${it.id}" }) { subject ->
                                                RecentSubjectChip(
                                                    subject = subject,
                                                    strings = strings,
                                                    onClick = { onOpenSubject(subject) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            // Materials Library Focused Header
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                MaterialsLibraryHeaderCard(
                                    strings = strings,
                                    subjectCount = subjects.size,
                                    totalFiles = totalFiles,
                                    hasSubjects = subjects.isNotEmpty(),
                                    onAddSubjectClick = onAddSubjectClick,
                                    onUploadMaterialsClick = onAddPdfsToExistingClick
                                )
                            }
                        }

                        // Search bar & Subjects Header
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "${strings.subjects} (${subjects.size})",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.weight(1f))
                                if (subjects.isNotEmpty()) {
                                    OutlinedTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        placeholder = { Text(strings.searchSubjects) },
                                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .width(if (isTablet) 280.dp else 190.dp)
                                            .testTag("search_subjects_input")
                                    )
                                }
                            }
                        }

                        // Subjects Loading / Error / Empty / Grid
                        when (subjectsState) {
                            is DataUiState.Loading -> {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(180.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator()
                                    }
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
                                    items(filteredSubjects, key = { it.id }) { subject ->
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

                        // On Phones/Compact screens, show Recent Activity below the grid
                        if (!isTablet && !isMaterialsOnlyMode) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Spacer(Modifier.height(6.dp))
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
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            LazyColumn(
                                contentPadding = PaddingValues(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                item {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.History,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = strings.recentActivity,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    HorizontalDivider()
                                }
                                if (activities.isEmpty()) {
                                    item {
                                        Text(
                                            text = strings.noActivityYet,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(vertical = 12.dp)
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
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.School,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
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
            title = { Text(subj.title) },
            text = { Text(strings.confirmDeleteSubject) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSubject(subj)
                        subjectToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text(strings.delete) }
            },
            dismissButton = {
                TextButton(onClick = { subjectToDelete = null }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun DashboardHeroCard(
    strings: StudyStrings,
    subjectCount: Int,
    totalFiles: Int,
    overallProgress: Int,
    hasSubjects: Boolean,
    onAddSubjectClick: () -> Unit,
    onAddPdfsToExistingClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_study_hero),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                MidnightNavy.copy(alpha = 0.94f),
                                AcademicTealDeep.copy(alpha = 0.84f),
                                MidnightNavy.copy(alpha = 0.78f)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            color = ScholarAmberLight.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, ScholarAmberLight.copy(alpha = 0.38f))
                        ) {
                            Text(
                                text = strings.dashboard,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = ScholarAmberLight,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        Text(
                            text = strings.appSubtitle,
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${strings.subjects}: $subjectCount  •  ${strings.filesCount(totalFiles)}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = PlusJakartaSansFontFamily,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }

                    // Mastery Ring
                    Box(
                        modifier = Modifier.size(72.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            progress = { (overallProgress / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxSize(),
                            color = ScholarAmberLight,
                            trackColor = Color.White.copy(alpha = 0.2f),
                            strokeWidth = 6.dp
                        )
                        Text(
                            text = "$overallProgress%",
                            style = MaterialTheme.typography.titleSmall,
                            fontFamily = PlusJakartaSansFontFamily,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onAddSubjectClick,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ScholarAmberLight,
                        contentColor = MidnightNavy
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("add_subject_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(strings.addSubject, fontWeight = FontWeight.Bold)
                }

                    if (hasSubjects) {
                        FilledTonalButton(
                            onClick = onAddPdfsToExistingClick,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("add_pdfs_to_existing_button")
                        ) {
                            Icon(Icons.Rounded.UploadFile, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(strings.addPdfsToSubject)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentSubjectChip(
    subject: StudySubject,
    strings: StudyStrings,
    onClick: () -> Unit
) {
    val accent = SubjectAccentColors[subject.colorIndex.coerceIn(0, SubjectAccentColors.lastIndex)]
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = studioHairlineBorder(),
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag("recent_subject_${subject.id}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(iconForKey(subject.iconKey), contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            }
            Column {
                Text(
                    text = subject.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (subject.lastFileName.isNotBlank() && subject.lastPageRead > 0)
                        strings.lastReadLabel(subject.lastFileName.take(20), subject.lastPageRead)
                    else strings.progressLabel(subject.progressPercent),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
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

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        border = studioHairlineBorder(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("subject_card_${subject.id}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .background(accent)
            )
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = iconForKey(subject.iconKey),
                            contentDescription = subject.title,
                            tint = accent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = subject.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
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
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Options")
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Rounded.PictureAsPdf,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = accent
                            )
                            Text(
                                text = strings.filesCount(subject.fileCount),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = strings.pagesCount(subject.totalPages),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = strings.progressLabel(subject.progressPercent),
                            style = MaterialTheme.typography.labelMedium,
                            color = accent,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (subject.lastPageRead > 0 && subject.lastFileName.isNotBlank()) {
                            Text(
                                text = "p.${subject.lastPageRead}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { (subject.progressPercent / 100f).coerceIn(0f, 1f) },
                        color = accent,
                        trackColor = accent.copy(alpha = 0.14f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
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
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = studioHairlineBorder(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_library),
                contentDescription = strings.noSubjectsTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(width = 220.dp, height = 160.dp)
                    .clip(RoundedCornerShape(16.dp))
            )
            Text(
                text = strings.noSubjectsTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = strings.noSubjectsHint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onAddSubjectClick,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("empty_add_subject_button")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(strings.addSubject)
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
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Rounded.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
                text = strings.recentActivity,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        if (activities.isEmpty()) {
            Text(
                text = strings.noActivityYet,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            activities.take(6).forEach { act ->
                ActivityItemRow(activity = act, onClick = { onActivityClick(act) })
            }
        }
    }
}

@Composable
private fun ActivityItemRow(
    activity: StudyActivity,
    onClick: () -> Unit
) {
    val icon = when (activity.activityType) {
        "UPLOAD" -> Icons.Rounded.UploadFile
        "QUIZ" -> Icons.Rounded.Quiz
        "FLASHCARD" -> Icons.Rounded.Style
        else -> Icons.Rounded.AutoAwesome
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = studioHairlineBorder(),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activity.subjectTitle,
                    style = MaterialTheme.typography.labelLarge,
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
}

@Composable
private fun SolvelyQuickActionsRow(
    strings: StudyStrings,
    onQuickSnapSolve: () -> Unit,
    onQuickSmartboard: () -> Unit,
    onQuickExamLab: () -> Unit,
    onUploadClick: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            QuickActionTile(
                icon = Icons.Rounded.CameraAlt,
                label = strings.homeQuickSnapSolve,
                accentColor = MaterialTheme.colorScheme.primary,
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                testTagName = "quick_action_snap_solve",
                onClick = onQuickSnapSolve,
                modifier = Modifier.weight(1f)
            )
            QuickActionTile(
                icon = Icons.Rounded.Draw,
                label = strings.homeQuickSmartboard,
                accentColor = MaterialTheme.colorScheme.tertiary,
                containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                testTagName = "quick_action_smartboard",
                onClick = onQuickSmartboard,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            QuickActionTile(
                icon = Icons.Rounded.Timer,
                label = strings.homeQuickExamLab,
                accentColor = MaterialTheme.colorScheme.secondary,
                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                testTagName = "quick_action_exam_lab",
                onClick = onQuickExamLab,
                modifier = Modifier.weight(1f)
            )
            QuickActionTile(
                icon = Icons.Rounded.UploadFile,
                label = strings.uploadMaterials,
                accentColor = MaterialTheme.colorScheme.primary,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                testTagName = "quick_action_upload_materials",
                onClick = onUploadClick,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    accentColor: Color,
    containerColor: Color,
    contentColor: Color,
    testTagName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = studioHairlineBorder(0.75f),
        modifier = modifier
            .heightIn(min = 66.dp)
            .testTag(testTagName)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = label, tint = accentColor, modifier = Modifier.size(20.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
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
    Card(
        onClick = onOpenStudyTools,
        shape = RoundedCornerShape(18.dp),
        border = studioHairlineBorder(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_learning_pulse_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (weakTopicsCount > 0) Icons.Rounded.WarningAmber else Icons.Rounded.Flip,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = strings.analyticsWeakPulseTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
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
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("pulse_open_tools_button")
            ) {
                Text(strings.navTools)
            }
        }
    }
}

@Composable
private fun MaterialsLibraryHeaderCard(
    strings: StudyStrings,
    subjectCount: Int,
    totalFiles: Int,
    hasSubjects: Boolean,
    onAddSubjectClick: () -> Unit,
    onUploadMaterialsClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        border = studioHairlineBorder(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = strings.navMaterials,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${strings.subjects}: $subjectCount  •  ${strings.filesCount(totalFiles)}  •  PDF, DOCX, PPTX, TXT, Images",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onAddSubjectClick,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("materials_add_subject_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(strings.addSubject, fontWeight = FontWeight.SemiBold)
                }
                if (hasSubjects) {
                    FilledTonalButton(
                        onClick = onUploadMaterialsClick,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("materials_upload_files_button")
                    ) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(strings.uploadMaterials)
                    }
                }
            }
        }
    }
}

