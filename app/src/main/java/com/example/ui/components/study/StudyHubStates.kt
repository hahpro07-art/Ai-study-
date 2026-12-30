package com.example.ui.components.study

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.remote.StudyMode
import com.example.domain.intelligence.WholeStudyProgressUpdate
import com.example.ui.components.AiActionableErrorCard
import com.example.ui.screens.workspace.localizedLabel
import com.example.ui.screens.workspace.workspaceDescription
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.studioHairlineBorder

/**
 * Tailored empty state explaining what the selected mode produces, what material it targets,
 * and giving a clear 1-tap launch CTA.
 */
@Composable
fun StudyModeEmptyState(
    mode: StudyMode,
    strings: StudyStrings,
    language: AppLanguage,
    hasFiles: Boolean,
    scopeLabel: String,
    topicSelectionCount: Int,
    quizCount: Int,
    onGenerateClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val modeOutcomeNote = remember(mode, isAr) {
        when (mode) {
            StudyMode.EXPLAIN -> if (isAr) "يبني شرحاً منظماً متدرجاً مرتبطاً بصفحات الملف." else "${com.example.core.uiLabel("Builds a clear, structured walkthrough linked to source pages")}."
            StudyMode.SIMPLIFIED -> if (isAr) "يعرض المفاهيم الصعبة بلغة سهلة وأمثلة مألوفة." else "${com.example.core.uiLabel("Breaks down tough ideas using plain language and concrete examples")}."
            StudyMode.DETAILED -> if (isAr) "يتعمق في كل محور مع التفصيلات والعلاقات بينها." else "${com.example.core.uiLabel("Walks through every nuance, edge case, and concept relationship")}."
            StudyMode.SUMMARY -> if (isAr) "يلخص أهم الأفكار والتعاريف للمراجعة السريعة." else "${com.example.core.uiLabel("Distills essential definitions and takeaways for fast review")}."
            StudyMode.QA -> if (isAr) "ينشئ بطاقات سؤال وجواب تفاعلية قابلة للطي وموثقة." else "${com.example.core.uiLabel("Creates expandable Q&A cards grounded directly in your pages")}."
            StudyMode.COMPARISON -> if (isAr) "يرتب الفروقات والسمات في جدول مقارنة واضح." else "${com.example.core.uiLabel("Organizes differences and criteria into a clean comparison table")}."
            StudyMode.EXPLAIN_3D -> if (isAr) "ينشئ نموذجاً تفاعلياً ثلاثي الأبعاد مع خطوات موجهة." else "${com.example.core.uiLabel("Builds an interactive 3D structural scene with guided inspection steps")}."
            StudyMode.QUIZ -> if (isAr) "يصمم اختباراً تفاعلياً متنوع الأسئلة مع تصحيح فوري وتحليل نقاط الضعف." else "${com.example.core.uiLabel("Generates an interactive mixed-format quiz with instant grading and topic insights")}."
            StudyMode.FLASHCARDS -> if (isAr) "ينتج بطاقات استرجاع نشط مع تتبع الإتقان والرجوع للمصدر." else "${com.example.core.uiLabel("Creates active-recall flashcards with mastery tracking and page citations")}."
            StudyMode.EXAM_REVIEW -> if (isAr) "يركز على النقاط عالية الأهمية والأسئلة المتوقعة في الامتحان." else "${com.example.core.uiLabel("Highlights high-yield concepts and common exam pitfalls")}."
            StudyMode.WHITEBOARD -> mode.workspaceDescription(isAr)
        }
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(ScholarRadius.lg),
            color = MaterialTheme.colorScheme.surface,
            border = studioHairlineBorder(0.75f),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = mode.studyHubIcon(),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = mode.localizedLabel(strings),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = modeOutcomeNote,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }

                if (hasFiles) {
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.pill),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = studioHairlineBorder(0.6f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(15.dp)
                            )
                            val scopeText = if (topicSelectionCount > 0) {
                                if (isAr) "$scopeLabel • $topicSelectionCount مواضيع"
                                else "$scopeLabel • $topicSelectionCount ${com.example.core.uiLabel("topics")}"
                            } else scopeLabel
                            Text(
                                text = scopeText,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Button(
                        onClick = onGenerateClick,
                        shape = RoundedCornerShape(ScholarRadius.md),
                        modifier = Modifier
                            .heightIn(min = ScholarSizes.minTouchTarget)
                            .widthIn(min = 200.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = when (mode) {
                                StudyMode.QUIZ -> if (isAr) "إنشاء اختبار ($quizCount أسئلة)" else "${com.example.core.uiLabel("Create")} $quizCount-${com.example.core.uiLabel("Question Quiz")}"
                                StudyMode.FLASHCARDS -> strings.generateFlashcards
                                else -> strings.generateNow
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    Text(
                        text = strings.noPdfsHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
fun StudyGenerationProgressBanner(
    strings: StudyStrings,
    language: AppLanguage,
    wholeStudyProgress: WholeStudyProgressUpdate?,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        shape = RoundedCornerShape(ScholarRadius.lg),
        modifier = modifier
            .fillMaxWidth()
            .testTag("study_generation_progress_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.4.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = wholeStudyProgress?.statusMessage ?: strings.generatingWithAi,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (wholeStudyProgress != null && wholeStudyProgress.totalUnits > 1) {
                        Text(
                            text = if (language == AppLanguage.AR) {
                                "التغطية التدريجية: ${wholeStudyProgress.completedUnits} / ${wholeStudyProgress.totalUnits} دفعة مكتملة"
                            } else {
                                "${com.example.core.uiLabel("Staged coverage", language)}: ${wholeStudyProgress.completedUnits} / ${wholeStudyProgress.totalUnits} ${com.example.core.uiLabel("batches completed", language)}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                    }
                }
            }
            if (wholeStudyProgress != null && wholeStudyProgress.totalUnits > 1) {
                LinearProgressIndicator(
                    progress = { wholeStudyProgress.fraction.coerceIn(0.04f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun StudyErrorAndResumeBanner(
    errorMessage: String,
    language: AppLanguage,
    hasFiles: Boolean,
    isGenerating: Boolean,
    wholeStudyPartialResumeAvailable: Boolean,
    onOpenAiEngineClick: () -> Unit,
    onRetry: () -> Unit,
    onResumeRemainingBatches: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AiActionableErrorCard(
            message = errorMessage,
            language = language,
            onOpenAiEngineClick = onOpenAiEngineClick,
            onRetry = if (hasFiles && !isGenerating) onRetry else null
        )
        if (wholeStudyPartialResumeAvailable && hasFiles && !isGenerating) {
            FilledTonalButton(
                onClick = onResumeRemainingBatches,
                shape = RoundedCornerShape(ScholarRadius.md),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = ScholarSizes.minTouchTarget)
                    .testTag("resume_whole_study_batches_button")
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (language == AppLanguage.AR) "استئناف من آخر دفعة متبقية (دون إعادة المكتمل)"
                    else "${com.example.core.uiLabel("Resume Remaining Batches (Keep Completed", language)})"
                )
            }
        }
    }
}
