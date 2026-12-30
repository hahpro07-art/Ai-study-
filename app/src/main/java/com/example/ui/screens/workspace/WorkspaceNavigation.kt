package com.example.ui.screens.workspace

import com.example.ui.components.StudyTour
import com.example.ui.components.tourAnchor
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Quiz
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
import com.example.ui.components.CreationPlusDropdownMenu
import com.example.ui.components.WorkspaceSplitDisplayMode
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors

/** Short landscape screens use a single 48dp row to keep the document visible. */
@Composable
internal fun <T : Enum<T>> CompactStudyNavigation(
    items: List<Triple<T, String, androidx.compose.ui.graphics.vector.ImageVector>>,
    selected: T,
    prefix: String,
    onSelect: (T) -> Unit
) {
    Row(Modifier.fillMaxWidth()) {
        items.forEach { (tab, title, icon) ->
            val active = selected == tab
            Surface(
                selected = active,
                onClick = { onSelect(tab) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).tourAnchor(StudyTour.TOPICS, title == "المواضيع", tab.name == "KNOWLEDGE").testTag(prefix + tab.name.lowercase()),
                color = if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
            ) {
                Row(Modifier.padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

/**
 * Canonical 4-destination bottom navigation bar for compact screens:
 * Document · AI Tutor · Exams · Knowledge.
 */
@Composable
fun WorkspaceBottomNavBar(
    activeDestination: WorkspaceDestination,
    strings: StudyStrings? = null,
    language: AppLanguage = AppLanguage.AR,
    compact: Boolean = false,
    onSelectDestination: (WorkspaceDestination) -> Unit
) {
    val isAr = language == AppLanguage.AR
    HorizontalDivider(
        color = MaterialTheme.scholarColors.hairlineBorder,
        thickness = 0.75.dp
    )
    val destinations = listOf(
        Triple(WorkspaceDestination.DOCUMENT, if (isAr) "المستند" else com.example.core.uiLabel("Document"), Icons.Rounded.PictureAsPdf),
        Triple(WorkspaceDestination.TUTOR, if (isAr) "المعلّم" else com.example.core.uiLabel("Tutor"), Icons.Rounded.AutoAwesome),
        Triple(WorkspaceDestination.EXAMS, if (isAr) "الاختبارات" else com.example.core.uiLabel("Exams"), Icons.Rounded.Quiz),
        Triple(WorkspaceDestination.KNOWLEDGE, if (isAr) "المواضيع" else com.example.core.uiLabel("Topics"), Icons.Rounded.AccountTree)
    )
    if (compact) {
        CompactStudyNavigation(destinations, activeDestination, "workspace_nav_", onSelectDestination)
        return
    }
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
                modifier = Modifier.tourAnchor(StudyTour.TOPICS, isAr, destination == WorkspaceDestination.KNOWLEDGE).testTag("workspace_nav_${destination.name.lowercase()}")
            )
        }
    }
}

/**
 * Clean 3-tab selector for the AI learning pane in wide split layouts:
 * AI Tutor · Exams · Knowledge.
 */
@Composable
fun WorkspaceAssistantTabs(
    activeDestination: WorkspaceDestination,
    strings: StudyStrings? = null,
    onSelectDestination: (WorkspaceDestination) -> Unit,
    language: AppLanguage = AppLanguage.AR,
    showBackAndFilesControls: Boolean = false,
    splitDisplayMode: WorkspaceSplitDisplayMode = WorkspaceSplitDisplayMode.SPLIT,
    splitRatio: Float = 0.56f,
    onBack: (() -> Unit)? = null,
    onToggleFilesDrawer: (() -> Unit)? = null,
    onCreateQuickNote: (() -> Unit)? = null,
    onOpenWhiteboardCreator: (() -> Unit)? = null,
    onOpenNotebookCreator: (() -> Unit)? = null,
    onImportImages: (() -> Unit)? = null,
    onImportPdfOnly: (() -> Unit)? = null,
    onImportOfficeOrEpub: (() -> Unit)? = null,
    onSelectSplitMode: ((WorkspaceSplitDisplayMode, Float?) -> Unit)? = null,
    onOpenBatchedExam: (() -> Unit)? = null,
) {
    val isAr = language == AppLanguage.AR
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showCreateMenu by remember { mutableStateOf(false) }
    val tabs = listOf(
        Triple(WorkspaceDestination.TUTOR, if (isAr) "المعلّم" else com.example.core.uiLabel("Tutor"), "tablet_tab_tutor"),
        Triple(WorkspaceDestination.EXAMS, if (isAr) "الاختبارات" else com.example.core.uiLabel("Exams"), "tablet_tab_exams"),
        Triple(WorkspaceDestination.KNOWLEDGE, if (isAr) "المواضيع" else com.example.core.uiLabel("Topics"), "tablet_tab_kb")
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = com.example.ui.components.headerArrangement(4.dp)
    ) {
        if (showBackAndFilesControls && onBack != null) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("workspace_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = if (isAr) "رجوع" else com.example.core.uiLabel("Back"),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        if (showBackAndFilesControls && onToggleFilesDrawer != null) {
            IconButton(
                onClick = onToggleFilesDrawer,
                modifier = Modifier.testTag("workspace_document_switcher_button")
            ) {
                Icon(
                    imageVector = com.example.ui.components.ReaderIcons.FolderOpen,
                    contentDescription = if (isAr) "ملفات المادة" else com.example.core.uiLabel("Subject files"),
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp)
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
                horizontalArrangement = com.example.ui.components.headerArrangement(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEach { (tab, label, tag) ->
                    val selected = activeDestination == tab
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.xs),
                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(ScholarRadius.xs))
                            .clickable { onSelectDestination(tab) }
                            .tourAnchor(StudyTour.TOPICS, isAr, tab == WorkspaceDestination.KNOWLEDGE)
                            .testTag(tag)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 12.sp,
                                    lineHeight = 14.sp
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
                        imageVector = com.example.ui.components.ReaderIcons.Plus,
                        contentDescription = if (isAr) "إنشاء أو استيراد" else com.example.core.uiLabel("Create or import"),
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

        if (onSelectSplitMode != null) {
            Box {
                IconButton(
                    onClick = { showOverflowMenu = true },
                    modifier = Modifier.testTag("workspace_tools_menu_button")
                ) {
                    Icon(
                        imageVector = com.example.ui.components.ReaderIcons.Ellipsis,
                        contentDescription = if (isAr) "خيارات مساحة العمل" else com.example.core.uiLabel("Workspace options"),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
                WorkspaceActionMenu(
                    expanded = showOverflowMenu,
                    isArabic = isAr,
                    isWideWorkspace = true,
                    splitDisplayMode = splitDisplayMode,
                    splitRatio = splitRatio,
                    showFilesActionInMenu = !showBackAndFilesControls,
                    onDismiss = { showOverflowMenu = false },
                    onToggleFilesDrawer = onToggleFilesDrawer,
                    onSelectSplitMode = onSelectSplitMode ?: { _, _ -> },
                )
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.scholarColors.hairlineBorder.copy(alpha = 0.55f))
}
