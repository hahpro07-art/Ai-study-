package com.example.ui.components.study

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.GeminiModelOption
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.PdfFileEntity
import com.example.data.remote.StudyMode
import com.example.domain.intelligence.WholeDocumentStudyEngine
import com.example.ui.screens.workspace.localizedLabel
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder

internal fun StudyMode.studyHubIcon(): ImageVector = when (this) {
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
 * Compact, single-level session dock for active study modes:
 * - Shows clear orientation (active mode + scope + saved state)
 * - Keeps primary Generate / Regenerate CTA pinned & accessible (>= 48.dp)
 * - Collapses extra scope/model/count controls cleanly when results are already on screen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudySessionDock(
    activeMode: StudyMode,
    strings: StudyStrings,
    language: AppLanguage,
    selectedModel: GeminiModelOption,
    pdfFiles: List<PdfFileEntity>,
    scopeFileId: String?,
    availableTopics: List<KnowledgeTopicEntity>,
    selectedStudyTopicIds: Set<String>,
    hasExistingResult: Boolean,
    isGenerating: Boolean,
    hasFiles: Boolean,
    focusTopic: String,
    onFocusTopicChange: (String) -> Unit,
    quizCount: Int,
    onQuizCountChange: (Int) -> Unit,
    onSelectScopeFile: (String?) -> Unit,
    onToggleStudyTopicSelection: (String) -> Unit,
    onClearStudyTopicSelection: () -> Unit,
    onOpenAiEngineClick: () -> Unit,
    onGenerateClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var showScopePickerMenu by remember { mutableStateOf(false) }
    var showOptionsDrawer by remember(activeMode, hasExistingResult) {
        mutableStateOf(
            !hasExistingResult &&
                (activeMode == StudyMode.COMPARISON || activeMode == StudyMode.EXPLAIN_3D || activeMode == StudyMode.QUIZ)
        )
    }

    val supportsWholeDocScope = remember(activeMode) {
        WholeDocumentStudyEngine.supportsMultiStageWholeCoverage(activeMode)
    }
    val scopedMainTopics = remember(availableTopics, scopeFileId) {
        if (scopeFileId == null) emptyList()
        else availableTopics.filter { it.documentId == scopeFileId && it.level == 0 }
            .sortedBy { it.orderIndex }
    }
    val activeScopeLabel = remember(scopeFileId, pdfFiles, strings.allFilesUnified) {
        if (scopeFileId == null) strings.allFilesUnified
        else pdfFiles.firstOrNull { it.id == scopeFileId }?.displayName ?: strings.allFilesUnified
    }
    val topicBadgeText = when (selectedStudyTopicIds.size) {
        0 -> if (isAr) "الملف بالكامل" else "Entire PDF"
        1 -> if (isAr) "موضوع واحد" else "1 topic"
        else -> if (isAr) "${selectedStudyTopicIds.size} مواضيع" else "${selectedStudyTopicIds.size} topics"
    }
    val hasConfigurableExtras = pdfFiles.size > 1 ||
        (supportsWholeDocScope && scopeFileId != null) ||
        activeMode == StudyMode.COMPARISON ||
        activeMode == StudyMode.EXPLAIN_3D ||
        activeMode == StudyMode.QUIZ

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = activeMode.localizedLabel(strings),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (hasExistingResult) {
                            Surface(
                                shape = RoundedCornerShape(ScholarRadius.pill),
                                color = MaterialTheme.scholarColors.successContainer
                            ) {
                                Text(
                                    text = if (isAr) "محفوظ" else "Saved",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.scholarColors.onSuccessContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        if (pdfFiles.size > 1) {
                            Box {
                                Surface(
                                    shape = RoundedCornerShape(ScholarRadius.xs),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = studioHairlineBorder(0.65f),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(ScholarRadius.xs))
                                        .clickable { showScopePickerMenu = true }
                                        .testTag("study_scope_grouped_picker_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.FolderOpen,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = activeScopeLabel.take(16),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = showScopePickerMenu,
                                    onDismissRequest = { showScopePickerMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                strings.allFilesUnified,
                                                fontWeight = if (scopeFileId == null) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        trailingIcon = if (scopeFileId == null) {
                                            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                        } else null,
                                        onClick = {
                                            onSelectScopeFile(null)
                                            showScopePickerMenu = false
                                        }
                                    )
                                    pdfFiles.forEach { file ->
                                        val isSelected = scopeFileId == file.id
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    file.displayName,
                                                    maxLines = 1,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            trailingIcon = if (isSelected) {
                                                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                            } else null,
                                            onClick = {
                                                onSelectScopeFile(file.id)
                                                showScopePickerMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        } else if (pdfFiles.isNotEmpty()) {
                            Text(
                                text = activeScopeLabel.take(22),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (supportsWholeDocScope && scopeFileId != null) {
                            Surface(
                                shape = RoundedCornerShape(ScholarRadius.xs),
                                color = if (selectedStudyTopicIds.isNotEmpty() || showOptionsDrawer) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(ScholarRadius.xs))
                                    .clickable { showOptionsDrawer = !showOptionsDrawer }
                                    .testTag("study_scope_indicator_label")
                            ) {
                                Text(
                                    text = if (scopedMainTopics.isNotEmpty()) "$topicBadgeText ▾" else topicBadgeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (hasConfigurableExtras) {
                            Surface(
                                shape = RoundedCornerShape(ScholarRadius.xs),
                                color = if (showOptionsDrawer) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(ScholarRadius.xs))
                                    .clickable { showOptionsDrawer = !showOptionsDrawer }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Tune,
                                        contentDescription = if (isAr) "خيارات التوليد" else "Session options",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (isAr) "خيارات" else "Options",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = selectedModel.shortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(ScholarRadius.xs))
                                    .clickable(onClick = onOpenAiEngineClick)
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                if (hasExistingResult || isGenerating) {
                    Button(
                        onClick = onGenerateClick,
                        enabled = !isGenerating && hasFiles,
                        shape = RoundedCornerShape(ScholarRadius.md),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = ScholarSizes.minTouchTarget)
                            .testTag("generate_study_mode_button")
                    ) {
                        if (isGenerating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = activeMode.studyHubIcon(),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isGenerating) {
                                if (isAr) "جارٍ..." else "Working..."
                            } else {
                                strings.regenerate
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }

            AnimatedVisibility(visible = showOptionsDrawer) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (activeMode == StudyMode.COMPARISON || activeMode == StudyMode.EXPLAIN_3D) {
                        OutlinedTextField(
                            value = focusTopic,
                            onValueChange = onFocusTopicChange,
                            placeholder = {
                                Text(
                                    text = if (activeMode == StudyMode.EXPLAIN_3D) strings.explain3DFocusHint
                                    else strings.comparisonFocusHint,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            },
                            singleLine = true,
                            leadingIcon = {
                                Icon(
                                    imageVector = if (activeMode == StudyMode.EXPLAIN_3D) Icons.Rounded.ViewInAr
                                    else Icons.Rounded.CompareArrows,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("study_mode_focus_input")
                        )
                    }

                    if (activeMode == StudyMode.QUIZ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = strings.quizQuestionCount,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            listOf(5, 8, 12).forEach { count ->
                                FilterChip(
                                    selected = quizCount == count,
                                    onClick = { onQuizCountChange(count) },
                                    label = { Text("$count", style = MaterialTheme.typography.labelMedium) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                )
                            }
                        }
                    }

                    if (supportsWholeDocScope && scopeFileId != null && scopedMainTopics.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            FilterChip(
                                selected = selectedStudyTopicIds.isEmpty(),
                                onClick = onClearStudyTopicSelection,
                                label = {
                                    Text(
                                        if (isAr) "الملف بالكامل" else "Entire PDF",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("study_scope_entire_pdf_chip")
                            )
                            scopedMainTopics.forEach { topic ->
                                val isPicked = topic.topicId in selectedStudyTopicIds
                                FilterChip(
                                    selected = isPicked,
                                    onClick = { onToggleStudyTopicSelection(topic.topicId) },
                                    label = {
                                        Text(
                                            text = topic.title.take(28),
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1
                                        )
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("study_scope_topic_chip_${topic.topicId}")
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isAr) "المحرك الذكي: ${selectedModel.shortLabel}" else "AI Model: ${selectedModel.shortLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(ScholarRadius.xs))
                                .clickable(onClick = onOpenAiEngineClick)
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
