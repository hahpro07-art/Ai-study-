package com.example.ui.components.solver

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.HomeworkFollowUpTurn
import com.example.data.local.HomeworkSolutionEntity
import com.example.ui.components.BilingualEducationalText
import com.example.ui.components.ScholarBadgeTone
import com.example.ui.components.ScholarHairlineDivider
import com.example.ui.components.ScholarLoadingState
import com.example.ui.components.ScholarSectionHeader
import com.example.ui.components.ScholarStatusBadge
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.studioHairlineBorder

@Composable
fun SolverFollowUpCard(
    strings: StudyStrings,
    language: AppLanguage,
    followUpTurns: List<HomeworkFollowUpTurn>,
    isResponding: Boolean,
    streamingReply: String?,
    followUpInput: String,
    onFollowUpInputChange: (String) -> Unit,
    onSendFollowUp: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
    ) {
        ScholarSectionHeader(
            title = if (isAr) "أسئلة المتابعة والتعمّق" else com.example.core.uiLabel("Follow-Up Questions"),
            icon = Icons.Rounded.AutoAwesome,
            countBadge = if (followUpTurns.isNotEmpty()) "${followUpTurns.size / 2}" else null
        )

        Surface(
            shape = RoundedCornerShape(ScholarRadius.md),
            border = studioHairlineBorder(0.75f),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(ScholarSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
            ) {
                // Real suggested follow-up prompts when thread hasn't started yet
                if (followUpTurns.isEmpty() && !isResponding) {
                    val quickPrompts = if (isAr) {
                        listOf(
                            "اشرح هذه الخطوات بطريقة أبسط",
                            "تحقّق من النتيجة بطريقة أخرى",
                            "أعطني مثالاً مشابهاً للتدريب"
                        )
                    } else {
                        listOf(
                            "Explain these steps more simply",
                            "Verify the answer another way",
                            "Show a similar practice example"
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        quickPrompts.forEach { prompt ->
                            AssistChip(
                                onClick = { onSendFollowUp(prompt) },
                                label = {
                                    Text(
                                        text = prompt,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1
                                    )
                                },
                                shape = RoundedCornerShape(ScholarRadius.sm),
                                modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                            )
                        }
                    }
                }

                followUpTurns.forEach { turn ->
                    Surface(
                        color = if (turn.isUser) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        shape = RoundedCornerShape(ScholarRadius.sm),
                        border = if (turn.isUser) null else studioHairlineBorder(0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(ScholarSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (turn.isUser) {
                                    if (isAr) "سؤالك" else com.example.core.uiLabel("You")
                                } else {
                                    if (isAr) "المدرّس الذكي" else com.example.core.uiLabel("AI Tutor")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (turn.isUser) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                            if (turn.isUser) {
                                Text(
                                    text = turn.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            } else {
                                BilingualEducationalText(
                                    rawText = turn.text,
                                    language = language
                                )
                            }
                        }
                    }
                }

                if (isResponding) {
                    ScholarLoadingState(
                        label = if (isAr) "جاري تجهيز الشرح التفصيلي..." else "${com.example.core.uiLabel("Preparing detailed follow-up")}...",
                        showSkeletonLines = false
                    )
                } else if (!streamingReply.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(ScholarRadius.sm),
                        border = studioHairlineBorder(0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        BilingualEducationalText(
                            rawText = streamingReply,
                            language = language,
                            modifier = Modifier.padding(ScholarSpacing.sm)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
                ) {
                    OutlinedTextField(
                        value = followUpInput,
                        onValueChange = onFollowUpInputChange,
                        placeholder = { Text(strings.solverFollowUpHint, style = MaterialTheme.typography.bodySmall) },
                        maxLines = 2,
                        shape = RoundedCornerShape(ScholarRadius.sm),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("solver_followup_input")
                    )
                    FilledIconButton(
                        onClick = {
                            val q = followUpInput.trim()
                            if (q.isNotEmpty()) {
                                onFollowUpInputChange("")
                                onSendFollowUp(q)
                            }
                        },
                        enabled = followUpInput.isNotBlank() && !isResponding,
                        modifier = Modifier
                            .size(ScholarSizes.minTouchTarget)
                            .testTag("solver_followup_send")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = strings.send)
                    }
                }
            }
        }
    }
}

@Composable
fun SolverHistorySection(
    strings: StudyStrings,
    history: List<HomeworkSolutionEntity>,
    hasActiveSolution: Boolean,
    onLoadHistoryItem: (HomeworkSolutionEntity) -> Unit,
    onDeleteHistoryItem: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var historyExpanded by remember(hasActiveSolution) {
        mutableStateOf(!hasActiveSolution)
    }

    Surface(
        shape = RoundedCornerShape(ScholarRadius.md),
        color = MaterialTheme.colorScheme.surface,
        border = studioHairlineBorder(0.72f),
        modifier = modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable { historyExpanded = !historyExpanded }
                    .padding(horizontal = ScholarSpacing.md, vertical = 10.dp),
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
                        text = strings.solverHistoryTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (history.isNotEmpty()) {
                        ScholarStatusBadge(
                            label = "${history.size}",
                            tone = ScholarBadgeTone.NEUTRAL
                        )
                    }
                }
                Icon(
                    imageVector = if (historyExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(visible = historyExpanded) {
                Column {
                    ScholarHairlineDivider()
                    if (history.isEmpty()) {
                        Text(
                            text = strings.solverNoHistory,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(ScholarSpacing.md)
                        )
                    } else {
                        history.forEachIndexed { idx, item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clickable { onLoadHistoryItem(item) }
                                    .padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.xs)
                                    .testTag("solver_history_${item.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = item.problemText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    ScholarStatusBadge(
                                        label = item.subjectTag,
                                        tone = ScholarBadgeTone.PRIMARY
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteHistoryItem(item.id) },
                                    modifier = Modifier.size(ScholarSizes.minTouchTarget)
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = strings.delete,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (idx < history.lastIndex) {
                                ScholarHairlineDivider(horizontalInset = ScholarSpacing.md)
                            }
                        }
                    }
                }
            }
        }
    }
}
