package com.example.ui.screens.workspace

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.remote.StudyMode
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors

private fun StudyMode.modeIcon(): ImageVector = when (this) {
    StudyMode.EXPLAIN -> Icons.Rounded.AutoAwesome
    StudyMode.SIMPLIFIED -> Icons.Rounded.Psychology
    StudyMode.DETAILED -> Icons.AutoMirrored.Rounded.MenuBook
    StudyMode.SUMMARY -> Icons.Rounded.Summarize
    StudyMode.QA -> Icons.Rounded.QuestionAnswer
    StudyMode.COMPARISON -> Icons.Rounded.CompareArrows
    StudyMode.WHITEBOARD -> Icons.Rounded.RecordVoiceOver
    StudyMode.EXPLAIN_3D -> Icons.Rounded.ViewInAr
    StudyMode.QUIZ -> Icons.Rounded.Quiz
    StudyMode.FLASHCARDS -> Icons.Rounded.Style
    StudyMode.EXAM_REVIEW -> Icons.Rounded.FactCheck
}

/**
 * Grouped Study Hub mode selector replacing the flat 11-pill + 11-dropdown wall.
 * Organizes all 11 StudyModes into: Understand · Visualize · Practice.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceStudyModeSelector(
    activeMode: StudyMode,
    strings: StudyStrings,
    language: AppLanguage,
    onSelectMode: (StudyMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var selectedGroup by remember(activeMode) {
        mutableStateOf(StudyModeGroup.groupFor(activeMode))
    }
    var showCatalogSheet by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Row 1: 3 clear academic groups + Catalog sheet trigger
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(ScholarRadius.sm),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    StudyModeGroup.entries.forEach { group ->
                        val isGroupSelected = selectedGroup == group
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.xs),
                            color = if (isGroupSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(ScholarRadius.xs))
                                .clickable {
                                    selectedGroup = group
                                    if (activeMode !in group.modes) {
                                        onSelectMode(group.modes.first())
                                    }
                                }
                                .testTag("study_group_${group.name.lowercase()}")
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = group.title(isAr),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isGroupSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isGroupSelected) MaterialTheme.colorScheme.onPrimary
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

            // Full grouped Study Catalog trigger (replaces flat dropdown)
            Surface(
                shape = RoundedCornerShape(ScholarRadius.sm),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(ScholarRadius.sm))
                    .clickable { showCatalogSheet = true }
                    .testTag("study_mode_grouped_picker_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = if (isAr) "الكل" else "All",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1
                    )
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (isAr) "عرض جميع أوضاع الدراسة" else "Show all study modes",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Row 2: Focused modes within the active group only (2–6 sleek pills)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            selectedGroup.modes.forEach { mode ->
                val isSelected = activeMode == mode
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.pill),
                    color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        width = if (isSelected) 1.dp else 0.75.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.scholarColors.hairlineBorder
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(ScholarRadius.pill))
                        .clickable { onSelectMode(mode) }
                        .testTag("study_mode_pill_${mode.key.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = mode.modeIcon(),
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = mode.localizedLabel(strings),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }

    if (showCatalogSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCatalogSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 580.dp)
            ) {
                item {
                    Text(
                        text = if (isAr) "أوضاع الدراسة" else "Study Modes",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (isAr) "اختر الأداة المناسبة للفهم أو التصوّر أو التدريب." else "Pick the right tool to understand, visualize, or practice.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                StudyModeGroup.entries.forEach { group ->
                    item(key = "group_${group.name}") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Column {
                                Text(
                                    text = group.title(isAr),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                Text(
                                    text = group.subtitle(isAr),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            group.modes.forEach { mode ->
                                val isSelected = activeMode == mode
                                Surface(
                                    shape = RoundedCornerShape(ScholarRadius.md),
                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                    else MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                                    else BorderStroke(0.5.dp, MaterialTheme.scholarColors.hairlineBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(ScholarRadius.md))
                                        .clickable {
                                            selectedGroup = group
                                            onSelectMode(mode)
                                            showCatalogSheet = false
                                        }
                                        .testTag("study_mode_${mode.key.lowercase()}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = mode.modeIcon(),
                                            contentDescription = null,
                                            tint = if (isSelected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = mode.localizedLabel(strings),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = mode.workspaceDescription(isAr),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (isSelected) {
                                            Spacer(Modifier.width(8.dp))
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(
                                color = MaterialTheme.scholarColors.hairlineBorder.copy(alpha = 0.6f),
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
