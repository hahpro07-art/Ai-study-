package com.example.ui.components.study

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.remote.StudyMode
import com.example.domain.rag.PdfSourceAnchor
import com.example.ui.components.BilingualEducationalBlockItem
import com.example.ui.components.PreparedEducationalBlock
import com.example.ui.screens.workspace.localizedLabel
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder

/**
 * Virtualizes long academic prose (EXPLAIN, SIMPLIFIED, DETAILED, SUMMARY, EXAM_REVIEW)
 * as a clean, calm, continuous document flow inside the LazyColumn instead of boxing every
 * paragraph inside repetitive "01 Idea Block 1" cards.
 */
fun LazyListScope.renderFocusedProseStudyItems(
    activeMode: StudyMode,
    strings: StudyStrings,
    language: AppLanguage,
    scopeLabel: String,
    isSavedOffline: Boolean,
    isIncompleteSavedArtifact: Boolean,
    preparedProseBlocks: List<PreparedEducationalBlock>?,
    onRegenerateIncomplete: (() -> Unit)?,
    onSelectPracticeMode: (StudyMode) -> Unit,
    onNavigateToSourceAnchor: (PdfSourceAnchor) -> Unit
) {
    val isAr = language == AppLanguage.AR

    if (isIncompleteSavedArtifact) {
        item(key = "prose_incomplete_${activeMode.name}") {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                shape = RoundedCornerShape(ScholarRadius.md),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = if (isAr) "هذا الشرح المحفوظ مسبقاً مبتور أو غير مكتمل."
                        else "${com.example.core.uiLabel("This previously saved explanation appears incomplete")}.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    if (onRegenerateIncomplete != null) {
                        TextButton(
                            onClick = onRegenerateIncomplete,
                            modifier = Modifier
                                .heightIn(min = ScholarSizes.minTouchTarget)
                                .testTag("regenerate_incomplete_artifact_button")
                        ) {
                            Text(
                                text = if (isAr) "إعادة التوليد الكامل" else com.example.core.uiLabel("Regenerate Full"),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }

    if (preparedProseBlocks == null) {
        item(key = "prose_formatting_spinner_${activeMode.name}") {
            Surface(
                shape = RoundedCornerShape(ScholarRadius.lg),
                border = studioHairlineBorder(),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        text = if (isAr) "جارٍ تنسيق الشرح الأكاديمي..." else "${com.example.core.uiLabel("Formatting academic explanation")}...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        return
    }

    item(key = "prose_doc_header_${activeMode.name}") {
        Surface(
            shape = RoundedCornerShape(ScholarRadius.lg),
            color = MaterialTheme.colorScheme.surface,
            border = studioHairlineBorder(0.75f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = activeMode.studyHubIcon(),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = activeMode.localizedLabel(strings),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = scopeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (isSavedOffline) {
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.pill),
                            color = MaterialTheme.scholarColors.successContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.scholarColors.onSuccessContainer,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = strings.savedOfflineBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.scholarColors.onSuccessContainer
                                )
                            }
                        }
                    }
                }

                if (activeMode == StudyMode.EXAM_REVIEW) {
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.sm),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.FactCheck,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (isAr) "اختبر استيعابك لهذه المراجعة فوراً"
                                    else "${com.example.core.uiLabel("Ready to test recall on this review")}?",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                            TextButton(
                                onClick = { onSelectPracticeMode(StudyMode.QUIZ) },
                                modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                            ) {
                                Icon(Icons.Rounded.Quiz, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = strings.modeQuiz,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    itemsIndexed(
        items = preparedProseBlocks,
        key = { idx, _ -> "prose_${activeMode.name}_b_$idx" }
    ) { idx, preparedBlock ->
        Surface(
            shape = when {
                preparedProseBlocks.size == 1 -> RoundedCornerShape(ScholarRadius.lg)
                idx == 0 -> RoundedCornerShape(
                    topStart = ScholarRadius.lg,
                    topEnd = ScholarRadius.lg,
                    bottomStart = 0.dp,
                    bottomEnd = 0.dp
                )
                idx == preparedProseBlocks.lastIndex -> RoundedCornerShape(
                    topStart = 0.dp,
                    topEnd = 0.dp,
                    bottomStart = ScholarRadius.lg,
                    bottomEnd = ScholarRadius.lg
                )
                else -> RectangleShape
            },
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(
                    start = 18.dp,
                    end = 18.dp,
                    top = if (idx == 0) 16.dp else 6.dp,
                    bottom = if (idx == preparedProseBlocks.lastIndex) 18.dp else 6.dp
                )
            ) {
                BilingualEducationalBlockItem(
                    prepared = preparedBlock,
                    language = language,
                    bodyStyle = MaterialTheme.typography.bodyLarge,
                    textColor = MaterialTheme.colorScheme.onSurface,
                    onNavigateToSourceAnchor = onNavigateToSourceAnchor
                )
            }
        }
    }
}
