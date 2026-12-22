package com.example.ui.screens.workspace

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.StudyStrings
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors

/**
 * Canonical 4-destination bottom navigation bar for phones:
 * Document · Study · Tutor · Knowledge.
 * No redundant split/doc-only/assistant-only tabs appear here.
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
 * Clean 3-tab selector for the right assistant pane in tablet/landscape split layouts.
 */
@Composable
fun WorkspaceAssistantTabs(
    activeDestination: WorkspaceDestination,
    strings: StudyStrings,
    onSelectDestination: (WorkspaceDestination) -> Unit
) {
    val tabs = listOf(
        Triple(WorkspaceDestination.STUDY, strings.studyStudio, "tablet_tab_study"),
        Triple(WorkspaceDestination.TUTOR, strings.aiTutor, "tablet_tab_tutor"),
        Triple(WorkspaceDestination.KNOWLEDGE, strings.knowledgeBase, "tablet_tab_kb")
    )
    Surface(
        shape = RoundedCornerShape(ScholarRadius.sm),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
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
                        .testTag(tag)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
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
    HorizontalDivider(color = MaterialTheme.scholarColors.hairlineBorder.copy(alpha = 0.7f))
}
