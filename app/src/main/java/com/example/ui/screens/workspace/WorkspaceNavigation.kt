package com.example.ui.screens.workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.AiUsageStats
import com.example.data.ai.GeminiModelOption
import com.example.data.local.BackgroundTaskEntity
import com.example.ui.components.CreationPlusDropdownMenu
import com.example.ui.components.WorkspaceSplitDisplayMode
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors

/**
 * Canonical 4-destination bottom navigation bar for phones:
 * Document · Study · Tutor · Knowledge.
 */
@Composable
fun WorkspaceBottomNavBar(
    activeDestination: WorkspaceDestination,
    strings: StudyStrings,
    onSelectDestination: (WorkspaceDestination) -> Unit
) {
    HorizontalDivider(
        color = MaterialTheme.scholarColors.hairlineBorder,
        thickness = 0.75.dp
    )
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        windowInsets = WindowInsets.navigationBars,
        modifier = Modifier.testTag("workspace_bottom_nav_bar")
    ) {
        val navColors = NavigationBarItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.secondary,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val destinations = listOf(
            Triple(WorkspaceDestination.DOCUMENT, strings.pdfViewer, Icons.Rounded.PictureAsPdf),
            Triple(WorkspaceDestination.STUDY, strings.studyStudio, Icons.Rounded.School),
            Triple(WorkspaceDestination.TUTOR, strings.aiTutor, Icons.Rounded.AutoAwesome),
            Triple(WorkspaceDestination.KNOWLEDGE, strings.knowledgeBase, Icons.Rounded.AccountTree)
        )
        destinations.forEach { (destination, label, icon) ->
            NavigationBarItem(
                selected = activeDestination == destination,
                onClick = { onSelectDestination(destination) },
                colors = navColors,
                icon = { Icon(icon, contentDescription = label) },
                label = {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                modifier = Modifier.testTag("workspace_nav_${destination.name.lowercase()}")
            )
        }
    }
}

/**
 * Clean 3-tab selector for the assistant pane in tablet/landscape split layouts,
 * seamlessly hosting Background Tasks + Workspace/AI options (and Back/Files/+ when PDF pane is hidden).
 */
@Composable
fun WorkspaceAssistantTabs(
    activeDestination: WorkspaceDestination,
    strings: StudyStrings,
    onSelectDestination: (WorkspaceDestination) -> Unit,
    language: AppLanguage = AppLanguage.AR,
    backgroundTasks: List<BackgroundTaskEntity> = emptyList(),
    showBackAndFilesControls: Boolean = false,
    keepScreenOn: Boolean = false,
    hasActiveAiMemory: Boolean = false,
    selectedModel: GeminiModelOption = GeminiModelOption.GEMINI_3_8_FLASH,
    aiUsageStats: AiUsageStats = AiUsageStats(),
    splitDisplayMode: WorkspaceSplitDisplayMode = WorkspaceSplitDisplayMode.SPLIT,
    splitRatio: Float = 0.56f,
    isExportingAnnotatedPdf: Boolean = false,
    onBack: (() -> Unit)? = null,
    onToggleFilesDrawer: (() -> Unit)? = null,
    onOpenTaskCenter: (() -> Unit)? = null,
    onCreateQuickNote: (() -> Unit)? = null,
    onOpenWhiteboardCreator: (() -> Unit)? = null,
    onOpenNotebookCreator: (() -> Unit)? = null,
    onImportImages: (() -> Unit)? = null,
    onImportPdfOnly: (() -> Unit)? = null,
    onImportOfficeOrEpub: (() -> Unit)? = null,
    onToggleKeepScreenOn: (() -> Unit)? = null,
    onSelectSplitMode: ((WorkspaceSplitDisplayMode, Float?) -> Unit)? = null,
    onOpenBatchedExam: (() -> Unit)? = null,
    onExportAnnotatedPdf: (() -> Unit)? = null,
    onOpenAiMemory: (() -> Unit)? = null,
    onOpenAiEngine: (() -> Unit)? = null
) {
    val isAr = language == AppLanguage.AR
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showCreateMenu by remember { mutableStateOf(false) }
    val tabs = listOf(
        Triple(WorkspaceDestination.STUDY, strings.studyStudio, "tablet_tab_study"),
        Triple(WorkspaceDestination.TUTOR, strings.aiTutor, "tablet_tab_tutor"),
        Triple(WorkspaceDestination.KNOWLEDGE, strings.knowledgeBase, "tablet_tab_kb")
    )

    val hasTaskBadge = backgroundTasks.any { it.isActive || !it.isDismissedFromBanner }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (showBackAndFilesControls && onBack != null) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("workspace_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = if (isAr) "رجوع" else "Back",
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        if (showBackAndFilesControls && onToggleFilesDrawer != null) {
            IconButton(
                onClick = onToggleFilesDrawer,
                modifier = Modifier.testTag("workspace_document_switcher_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = strings.filesAndChapters,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(ScholarRadius.sm),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.weight(1f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEach { (tab, label, tag) ->
                    val selected = activeDestination == tab
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.xs),
                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 32.dp)
                            .clip(RoundedCornerShape(ScholarRadius.xs))
                            .clickable { onSelectDestination(tab) }
                            .testTag(tag)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    lineHeight = 13.sp
                                ),
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        if (showBackAndFilesControls && onImportPdfOnly != null) {
            Box {
                IconButton(
                    onClick = { showCreateMenu = true },
                    modifier = Modifier.testTag("workspace_plus_create_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = if (isAr) "إنشاء أو استيراد" else "Create or import",
                        modifier = Modifier.size(20.dp)
                    )
                }
                CreationPlusDropdownMenu(
                    expanded = showCreateMenu,
                    language = language,
                    onDismiss = { showCreateMenu = false },
                    onCreateQuickNote = onCreateQuickNote ?: {},
                    onCreateWhiteboard = onOpenWhiteboardCreator ?: {},
                    onCreateNotebook = onOpenNotebookCreator ?: {},
                    onCreateFolder = null,
                    onImportImages = onImportImages ?: {},
                    onImportPdf = onImportPdfOnly,
                    onImportOfficeOrEpub = onImportOfficeOrEpub ?: {}
                )
            }
        }

        if (onOpenAiEngine != null && onOpenAiMemory != null) {
            Box {
                IconButton(
                    onClick = { showOverflowMenu = true },
                    modifier = Modifier.testTag("workspace_tools_menu_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = if (isAr) "خيارات المساعد ومساحة العمل" else "Workspace & AI options",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                        if (hasTaskBadge || hasActiveAiMemory) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (hasTaskBadge) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.secondary
                                    )
                            )
                        }
                    }
                }
                WorkspaceActionMenu(
                    expanded = showOverflowMenu,
                    isArabic = isAr,
                    isWideWorkspace = true,
                    keepScreenOn = keepScreenOn,
                    hasActiveAiMemory = hasActiveAiMemory,
                    selectedModel = selectedModel,
                    aiUsageStats = aiUsageStats,
                    splitDisplayMode = splitDisplayMode,
                    splitRatio = splitRatio,
                    backgroundTasksCount = backgroundTasks.size,
                    isExportingAnnotatedPdf = isExportingAnnotatedPdf,
                    showFilesActionInMenu = !showBackAndFilesControls,
                    onDismiss = { showOverflowMenu = false },
                    onToggleFilesDrawer = onToggleFilesDrawer,
                    onOpenTaskCenter = onOpenTaskCenter,
                    onToggleKeepScreenOn = onToggleKeepScreenOn ?: {},
                    onSelectSplitMode = onSelectSplitMode ?: { _, _ -> },
                    onOpenBatchedExam = onOpenBatchedExam ?: {},
                    onExportAnnotatedPdf = onExportAnnotatedPdf,
                    onOpenAiMemory = onOpenAiMemory,
                    onOpenAiEngine = onOpenAiEngine
                )
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.scholarColors.hairlineBorder.copy(alpha = 0.55f))
}
