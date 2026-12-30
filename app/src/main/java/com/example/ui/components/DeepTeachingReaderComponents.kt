package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.data.local.DuplicateInfoCategory
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.TeachingDuplicateInfoEntity
import com.example.data.local.TeachingLearningProgressEntity
import com.example.data.local.TopicExplanationEntity
import com.example.domain.intelligence.EffectiveSectionState
import com.example.domain.intelligence.ParsedTeachingBlock
import com.example.domain.intelligence.ParsedTeachingSection
import com.example.domain.intelligence.ParsedTeachingSubsection
import com.example.domain.intelligence.TopicProgressSummary
import com.example.domain.rag.PdfSourceAnchor
import com.example.ui.theme.studioHairlineBorder
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * Callbacks for Deep Topic Teaching Learning Progress Tags and Repeated Information Management.
 */
data class DeepTeachingReaderActions(
    val onMarkStoppingPoint: (
        explanation: TopicExplanationEntity,
        sectionId: String,
        sectionTitle: String,
        sectionIndex: Int,
        subsectionId: String,
        subsectionTitle: String,
        contentBlockId: String,
        positionLabel: String,
        positionIndex: Int
    ) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    val onToggleSectionCompleted: (
        explanation: TopicExplanationEntity,
        sectionId: String,
        sectionTitle: String,
        sectionIndex: Int,
        completed: Boolean
    ) -> Unit = { _, _, _, _, _ -> },
    val onMarkSectionVisited: (
        explanation: TopicExplanationEntity,
        sectionId: String,
        sectionTitle: String,
        sectionIndex: Int
    ) -> Unit = { _, _, _, _ -> },
    val onToggleHideRepeatedInformation: (Boolean) -> Unit = {}
)

internal fun formatTeachingStudyTimestamp(timestampMillis: Long, language: AppLanguage): String {
    if (timestampMillis <= 0L) return ""
    return runCatching {
        val locale = if (language == AppLanguage.AR) Locale.forLanguageTag("ar") else Locale.US
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
            .format(Date(timestampMillis))
    }.getOrDefault("")
}

/**
 * "Continue Where You Left Off" / "أكمل من حيث توقفت" banner shown when reopening
 * a previously studied topic (and as a quick-resume card in the Knowledge Map).
 */
@Composable
fun DeepTopicResumeBanner(
    progress: TeachingLearningProgressEntity,
    language: AppLanguage,
    onResumeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val formattedDate = remember(progress.updatedAtMillis, language) {
        formatTeachingStudyTimestamp(progress.updatedAtMillis, language)
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("deep_teaching_resume_banner")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bookmark,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .padding(6.dp)
                            .size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAr) "أكمل من حيث توقفت" else com.example.core.uiLabel("Continue Where You Left Off"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    if (progress.topicTitle.isNotBlank()) {
                        Text(
                            text = progress.topicTitle,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.88f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Button(
                    onClick = onResumeClick,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("deep_teaching_resume_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isAr) "استئناف" else com.example.core.uiLabel("Resume"),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (progress.lastSectionTitle.isNotBlank()) {
                    Text(
                        text = if (isAr) {
                            "آخر قسم: ${progress.lastSectionIndex + 1}. ${progress.lastSectionTitle}"
                        } else {
                            "${com.example.core.uiLabel("Last section")}: ${progress.lastSectionIndex + 1}. ${progress.lastSectionTitle}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (progress.lastSubsectionTitle.isNotBlank()) {
                    Text(
                        text = if (isAr) {
                            "القسم الفرعي: ${progress.lastSubsectionTitle}"
                        } else {
                            "${com.example.core.uiLabel("Subsection")}: ${progress.lastSubsectionTitle}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (progress.lastPositionLabel.isNotBlank() &&
                    progress.lastPositionLabel != progress.lastSectionTitle &&
                    progress.lastPositionLabel != progress.lastSubsectionTitle
                ) {
                    Text(
                        text = if (isAr) {
                            "الموضع المحفوظ: ${progress.lastPositionLabel}"
                        } else {
                            "${com.example.core.uiLabel("Saved position")}: ${progress.lastPositionLabel}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (formattedDate.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f),
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (isAr) "آخر دراسة: $formattedDate" else "${com.example.core.uiLabel("Last studied")}: $formattedDate",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact header controls for Deep Topic Teaching:
 * - Section completion progress meter
 * - Persistent "Hide Repeated Information" / "إخفاء المعلومات المكررة" toggle with detected repeat count
 */
@Composable
fun DeepTeachingProgressAndDuplicateBar(
    summary: TopicProgressSummary,
    detectedRepeatCount: Int,
    autoHideableCount: Int,
    hideRepeatedInformation: Boolean,
    isAnalyzingDuplicates: Boolean,
    language: AppLanguage,
    onToggleHideRepeatedInformation: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    Card(
        shape = RoundedCornerShape(16.dp),
        border = studioHairlineBorder(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Section progress bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isAr) {
                        "تقدم الدراسة: ${summary.completedSections} من ${summary.totalSections} أقسام مكتملة"
                    } else {
                        "${com.example.core.uiLabel("Study Progress")}: ${summary.completedSections} / ${summary.totalSections} ${com.example.core.uiLabel("sections completed")}"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${summary.completionPercent}%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            LinearProgressIndicator(
                progress = { (summary.completionPercent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )

            // Hide Repeated Information Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (hideRepeatedInformation) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = null,
                    tint = if (hideRepeatedInformation) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAr) "إخفاء المعلومات المكررة" else com.example.core.uiLabel("Hide Repeated Information"),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    val subtitle = when {
                        isAnalyzingDuplicates -> if (isAr) "جارٍ فحص التكرار بين الأقسام المتجاورة..." else "${com.example.core.uiLabel("Checking adjacent sections for repeated info")}..."
                        detectedRepeatCount == 0 -> if (isAr) "لا توجد معلومات مكررة بين الأقسام المتجاورة" else com.example.core.uiLabel("No repeated passages detected across adjacent sections")
                        hideRepeatedInformation -> if (isAr) {
                            "يتم طي $autoHideableCount فقرة مكررة فقط مع إمكانية عرضها بضغطة واحدة"
                        } else {
                            "${com.example.core.uiLabel("Collapsing")} $autoHideableCount ${com.example.core.uiLabel("repeated block(s); tap any notice to view")}"
                        }
                        else -> if (isAr) {
                            "تم رصد $detectedRepeatCount فقرة مكررة من القسم السابق (معروضة مع شارة)"
                        } else {
                            "$detectedRepeatCount ${com.example.core.uiLabel("repeated passage(s) detected from preceding section")}"
                        }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = hideRepeatedInformation,
                    onCheckedChange = onToggleHideRepeatedInformation,
                    modifier = Modifier.testTag("hide_repeated_info_switch")
                )
            }
        }
    }
}

/**
 * Clean, non-crowded Section Header with:
 * - Visual section status badge (`NOT_STARTED`, `IN_PROGRESS`, `COMPLETED`, `LAST_STOPPING_POINT`)
 * - Manual "Completed" toggle (48dp touch target)
 * - "Mark as My Stopping Point" / "علّم مكان توقفي" bookmark action (48dp touch target)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeepTeachingSectionHeaderCard(
    section: ParsedTeachingSection,
    effectiveState: EffectiveSectionState,
    isManuallyCompleted: Boolean,
    isActiveStoppingPoint: Boolean,
    isHighlighted: Boolean,
    language: AppLanguage,
    onToggleCompleted: (Boolean) -> Unit,
    onMarkStoppingPoint: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val containerColor by animateColorAsState(
        targetValue = when {
            isHighlighted -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
            isActiveStoppingPoint -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.36f)
            isManuallyCompleted -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.28f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        animationSpec = tween(durationMillis = 350),
        label = "section_header_bg"
    )
    val borderStroke = if (isActiveStoppingPoint || isHighlighted) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
        studioHairlineBorder()
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = borderStroke,
        modifier = modifier
            .fillMaxWidth()
            .testTag("teaching_section_header_${section.sectionId}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SectionStateBadge(
                            state = effectiveState,
                            isManuallyCompleted = isManuallyCompleted,
                            language = language
                        )
                        if (section.pageRangeLabel.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = section.pageRangeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = "${section.sectionIndex + 1}. ${section.title}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                // Manual Completed Toggle (48dp accessible touch target)
                val completeLabel = if (isManuallyCompleted) {
                    if (isAr) "إلغاء علامة الاكتمال" else com.example.core.uiLabel("Mark section incomplete")
                } else {
                    if (isAr) "تحديد القسم كمكتمل" else com.example.core.uiLabel("Mark section completed")
                }
                IconButton(
                    onClick = { onToggleCompleted(!isManuallyCompleted) },
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("section_complete_toggle_${section.sectionId}")
                        .semantics { contentDescription = completeLabel }
                ) {
                    Icon(
                        imageVector = if (isManuallyCompleted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = completeLabel,
                        tint = if (isManuallyCompleted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Mark as My Stopping Point (48dp accessible touch target)
                val stopLabel = if (isAr) "علّم مكان توقفي" else com.example.core.uiLabel("Mark as My Stopping Point")
                FilledTonalIconButton(
                    onClick = onMarkStoppingPoint,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (isActiveStoppingPoint) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        contentColor = if (isActiveStoppingPoint) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    ),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("section_mark_stop_${section.sectionId}")
                        .semantics { contentDescription = stopLabel }
                ) {
                    Icon(
                        imageVector = if (isActiveStoppingPoint) Icons.Rounded.BookmarkAdded else Icons.Rounded.BookmarkAdd,
                        contentDescription = stopLabel,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (isActiveStoppingPoint) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bookmark,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (isAr) "آخر مكان وصلت إليه" else com.example.core.uiLabel("Last Stopping Point"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionStateBadge(
    state: EffectiveSectionState,
    isManuallyCompleted: Boolean,
    language: AppLanguage
) {
    val isAr = language == AppLanguage.AR
    val (label, tint) = when (state) {
        EffectiveSectionState.LAST_STOPPING_POINT -> {
            val suffix = if (isManuallyCompleted) {
                if (isAr) " • مكتمل" else " • ${com.example.core.uiLabel("Completed")}"
            } else ""
            (if (isAr) "آخر مكان وصلت إليه$suffix" else "${com.example.core.uiLabel("Last Stopping Point")}$suffix") to MaterialTheme.colorScheme.primary
        }
        EffectiveSectionState.COMPLETED -> (if (isAr) "مكتمل" else com.example.core.uiLabel("Completed")) to MaterialTheme.colorScheme.primary
        EffectiveSectionState.IN_PROGRESS -> (if (isAr) "قيد الدراسة" else com.example.core.uiLabel("In Progress")) to MaterialTheme.colorScheme.secondary
        EffectiveSectionState.NOT_STARTED -> (if (isAr) "لم يبدأ" else com.example.core.uiLabel("Not Started")) to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = tint.copy(alpha = 0.14f),
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = tint,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

/**
 * Subsection header (`###`) with compact stopping-point bookmark action and active marker.
 */
@Composable
fun DeepTeachingSubsectionHeaderRow(
    subsection: ParsedTeachingSubsection,
    isActiveStoppingPoint: Boolean,
    isHighlighted: Boolean,
    language: AppLanguage,
    onMarkStoppingPoint: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val stopLabel = if (isAr) "علّم مكان توقفي" else com.example.core.uiLabel("Mark as My Stopping Point")
    val bgColor by animateColorAsState(
        targetValue = when {
            isHighlighted -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            isActiveStoppingPoint -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = 300),
        label = "subsection_header_bg"
    )

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        modifier = modifier
            .fillMaxWidth()
            .testTag("teaching_subsection_header_${subsection.subsectionId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = subsection.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (isActiveStoppingPoint) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bookmark,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (isAr) "آخر مكان وصلت إليه" else com.example.core.uiLabel("Last Stopping Point"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            IconButton(
                onClick = onMarkStoppingPoint,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("subsection_mark_stop_${subsection.subsectionId}")
                    .semantics { contentDescription = stopLabel }
            ) {
                Icon(
                    imageVector = if (isActiveStoppingPoint) Icons.Rounded.BookmarkAdded else Icons.Rounded.BookmarkAdd,
                    contentDescription = stopLabel,
                    tint = if (isActiveStoppingPoint) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

/**
 * Renders an individual parsed teaching block with:
 * - Untouched original bilingual educational markdown rendering
 * - Non-intrusive duplicate badge when toggle is OFF (with tap-to-jump to original section)
 * - Clean expandable collapse notice ONLY for high-confidence duplicates when toggle is ON
 * - Temporary reveal on tap without modifying or losing original text
 */
@Composable
fun DeepTeachingContentBlockCard(
    block: ParsedTeachingBlock,
    duplicateFinding: TeachingDuplicateInfoEntity?,
    hideRepeatedInformation: Boolean,
    isTemporarilyExpanded: Boolean,
    isHighlighted: Boolean,
    language: AppLanguage,
    pdfFiles: List<PdfFileEntity>,
    pdfPages: List<PdfPageEntity>,
    pdfChunks: List<PdfChunkEntity>,
    onToggleTempExpand: () -> Unit,
    onJumpToOriginalSection: (sectionId: String, blockId: String) -> Unit,
    onNavigateToSourceAnchor: (PdfSourceAnchor) -> Unit,
    modifier: Modifier = Modifier,
    renderTopicTables: Boolean = false
) {
    val isAr = language == AppLanguage.AR
    val hasVisibleIndicator = duplicateFinding != null &&
        DuplicateInfoCategory.isVisibleIndicator(duplicateFinding.duplicateType)
    val shouldCollapse = hideRepeatedInformation &&
        duplicateFinding != null &&
        DuplicateInfoCategory.isAutoHideEligible(duplicateFinding.duplicateType, duplicateFinding.confidence) &&
        !isTemporarilyExpanded

    val highlightBg by animateColorAsState(
        targetValue = if (isHighlighted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        animationSpec = tween(durationMillis = 350),
        label = "block_highlight_bg"
    )

    if (shouldCollapse) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            border = studioHairlineBorder(),
            modifier = modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clickable(onClick = onToggleTempExpand)
                .testTag("collapsed_duplicate_notice_${block.blockId}")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (isAr) {
                        "تم شرح هذه المعلومة في القسم السابق (${duplicateFinding.originalSectionTitle}) — اضغط لعرضها"
                    } else {
                        "${com.example.core.uiLabel("Previously explained in")} ${duplicateFinding.originalSectionTitle} — ${com.example.core.uiLabel("Tap to view")}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = if (isAr) "عرض المعلومة المكررة" else com.example.core.uiLabel("Expand repeated content"),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        return
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (renderTopicTables && !isHighlighted) androidx.compose.ui.graphics.Color.Transparent else highlightBg,
        border = if (isHighlighted) BorderStroke(1.25.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = modifier
            .fillMaxWidth()
            .testTag("teaching_content_block_${block.blockId}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = if (renderTopicTables) 2.dp else 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (hasVisibleIndicator) {
                val isPartial = duplicateFinding.duplicateType == DuplicateInfoCategory.PARTIALLY_REPEATED
                val badgeTint = if (isPartial) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                val badgeText = if (isAr) {
                    if (isPartial) {
                        "معلومة مكررة جزئياً • سبق ذكرها في: ${duplicateFinding.originalSectionTitle}"
                    } else {
                        "معلومة مكررة من القسم السابق • سبق شرحها في: ${duplicateFinding.originalSectionTitle}"
                    }
                } else {
                    if (isPartial) {
                        "Partially repeated • Also discussed in: ${duplicateFinding.originalSectionTitle}"
                    } else {
                        "Previously explained in: ${duplicateFinding.originalSectionTitle}"
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = badgeTint.copy(alpha = 0.11f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onJumpToOriginalSection(
                                    duplicateFinding.originalSectionId,
                                    duplicateFinding.originalBlockId
                                )
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            tint = badgeTint,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeTint,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = if (isAr) "الانتقال للقسم الأصلي" else com.example.core.uiLabel("Jump to original section"),
                            tint = badgeTint,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                if (hideRepeatedInformation && isTemporarilyExpanded &&
                    DuplicateInfoCategory.isAutoHideEligible(duplicateFinding.duplicateType, duplicateFinding.confidence)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = onToggleTempExpand,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("collapse_duplicate_again_${block.blockId}")
                        ) {
                            Icon(Icons.Rounded.ExpandLess, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (isAr) "طي المعلومة المكررة" else com.example.core.uiLabel("Hide again"),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }

            val parts = remember(block.markdown, renderTopicTables, isAr) {
                val readable = com.example.domain.assistant.AcademicResponseFormatter.studentTopic(block.markdown)
                if (renderTopicTables) com.example.domain.assistant.AcademicResponseFormatter.topicParts(readable, isAr)
                else listOf(readable to null)
            }
            parts.forEach { (text, table) ->
                if (table != null) FormattedAcademicBody(table)
                if (text.isNotBlank()) BilingualEducationalText(
                    rawText = text,
                    language = language,
                    bodyStyle = if (renderTopicTables) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                    pdfFiles = pdfFiles,
                    pdfPages = pdfPages,
                    pdfChunks = pdfChunks,
                    onNavigateToSourceAnchor = onNavigateToSourceAnchor
                )
            }
        }
    }
}
