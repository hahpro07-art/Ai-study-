package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.ai.ExamDifficulty
import com.example.data.ai.ExamFeedbackMode
import com.example.data.local.LocalFlashcardEntity
import com.example.data.local.TopicMasteryEntity
import com.example.data.remote.StudySubject
import com.example.domain.study.RecallQuality
import com.example.domain.study.Sm2Scheduler
import com.example.ui.components.AiActionableErrorCard
import com.example.ui.components.QuizQuestionCard
import com.example.ui.components.ScholarBadgeTone
import com.example.ui.components.ScholarEmptyState
import com.example.ui.components.ScholarHairlineDivider
import com.example.ui.components.ScholarLoadingState
import com.example.ui.components.ScholarStatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder
import com.example.ui.viewmodel.ActiveQuizUiState

private enum class StudyToolsTab { EXAM_LAB, SM2_DECK, ANALYTICS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudyToolsScreen(
    strings: StudyStrings,
    language: AppLanguage,
    subjects: List<StudySubject>,
    examState: ActiveQuizUiState,
    allFlashcards: List<LocalFlashcardEntity>,
    topicMastery: List<TopicMasteryEntity>,
    onStartTimedExam: (subjectId: String, count: Int, difficulty: ExamDifficulty, timerMinutes: Int, feedbackMode: ExamFeedbackMode, weakOnly: Boolean) -> Unit,
    onSelectExamAnswer: (Int, String) -> Unit,
    onSubmitTimedExam: () -> Unit,
    onResetTimedExam: () -> Unit,
    onGenerateRevisionPlan: (String) -> Unit,
    onRateFlashcardSm2: (String, RecallQuality) -> Unit,
    onOpenSubject: (StudySubject) -> Unit,
    onOpenAiEngineClick: (() -> Unit)? = null,
    onOpenBatchedExam: ((String) -> Unit)? = null,
    savedBatchedExamsCount: Int = 0,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var activeTab by rememberSaveable { mutableStateOf(StudyToolsTab.EXAM_LAB) }
    var selectedSubjectId by rememberSaveable { mutableStateOf(subjects.firstOrNull()?.id.orEmpty()) }
    val effectiveSubjectId = selectedSubjectId.takeIf { id -> subjects.any { it.id == id } }
        ?: subjects.firstOrNull()?.id.orEmpty()

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp)
                .padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.md),
            verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md)
        ) {
            val semantic = MaterialTheme.scholarColors
            val dueFlashcardsCount = remember(allFlashcards) {
                val now = System.currentTimeMillis()
                allFlashcards.count { Sm2Scheduler.isDue(it.nextReviewAtMillis, now) }
            }
            val totalWeakTopicsCount = remember(topicMastery) {
                topicMastery.count { it.accuracyPercent < 70 }
            }

            // Calm Editorial Header + Open Inline Telemetry
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = if (isAr) "أدوات التقييم والمراجعة" else "ASSESSMENT & REVIEW",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = strings.toolsTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "$dueFlashcardsCount",
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = if (isAr) "مستحقة" else "Due",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "$totalWeakTopicsCount",
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                            fontWeight = FontWeight.Bold,
                            color = if (totalWeakTopicsCount > 0) semantic.warning else MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (isAr) "نقاط ضعف" else "Weak",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val segColors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.primary,
                    activeContentColor = MaterialTheme.colorScheme.onPrimary,
                    inactiveContainerColor = MaterialTheme.colorScheme.surface,
                    inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    activeBorderColor = MaterialTheme.colorScheme.primary,
                    inactiveBorderColor = MaterialTheme.colorScheme.outlineVariant
                )
                SegmentedButton(
                    selected = activeTab == StudyToolsTab.EXAM_LAB,
                    onClick = { activeTab = StudyToolsTab.EXAM_LAB },
                    shape = SegmentedButtonDefaults.itemShape(0, 3),
                    colors = segColors,
                    modifier = Modifier.testTag("tools_tab_exam")
                ) {
                    Text(strings.toolsTabExam, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                SegmentedButton(
                    selected = activeTab == StudyToolsTab.SM2_DECK,
                    onClick = { activeTab = StudyToolsTab.SM2_DECK },
                    shape = SegmentedButtonDefaults.itemShape(1, 3),
                    colors = segColors,
                    modifier = Modifier.testTag("tools_tab_sm2")
                ) {
                    Text(strings.toolsTabFlashcards, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                SegmentedButton(
                    selected = activeTab == StudyToolsTab.ANALYTICS,
                    onClick = { activeTab = StudyToolsTab.ANALYTICS },
                    shape = SegmentedButtonDefaults.itemShape(2, 3),
                    colors = segColors,
                    modifier = Modifier.testTag("tools_tab_analytics")
                ) {
                    Text(strings.toolsTabAnalytics, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            Box(modifier = Modifier.weight(1f)) {
                when (activeTab) {
                    StudyToolsTab.EXAM_LAB -> TimedExamLabPane(
                        strings = strings,
                        language = language,
                        subjects = subjects,
                        selectedSubjectId = effectiveSubjectId,
                        onSelectSubjectId = { selectedSubjectId = it },
                        examState = examState,
                        weakCountForSubject = topicMastery.count { it.subjectId == effectiveSubjectId && it.accuracyPercent < 70 },
                        onStartTimedExam = onStartTimedExam,
                        onSelectExamAnswer = onSelectExamAnswer,
                        onSubmitTimedExam = onSubmitTimedExam,
                        onResetTimedExam = onResetTimedExam,
                        onGenerateRevisionPlan = onGenerateRevisionPlan,
                        onOpenAiEngineClick = onOpenAiEngineClick,
                        onOpenBatchedExam = onOpenBatchedExam,
                        savedBatchedExamsCount = savedBatchedExamsCount
                    )

                    StudyToolsTab.SM2_DECK -> Sm2SpacedRepetitionPane(
                        strings = strings,
                        flashcards = allFlashcards,
                        subjects = subjects,
                        onRateCard = onRateFlashcardSm2
                    )

                    StudyToolsTab.ANALYTICS -> WeakTopicsAnalyticsPane(
                        strings = strings,
                        topicMastery = topicMastery,
                        subjects = subjects,
                        onPracticeWeakForSubject = { subjectId ->
                            selectedSubjectId = subjectId
                            activeTab = StudyToolsTab.EXAM_LAB
                            onStartTimedExam(subjectId, 6, ExamDifficulty.MEDIUM, 10, ExamFeedbackMode.IMMEDIATE, true)
                        },
                        onOpenSubject = onOpenSubject
                    )
                }
            }
        }
    }
}

@Composable
private fun TimedExamLabPane(
    strings: StudyStrings,
    language: AppLanguage,
    subjects: List<StudySubject>,
    selectedSubjectId: String,
    onSelectSubjectId: (String) -> Unit,
    examState: ActiveQuizUiState,
    weakCountForSubject: Int,
    onStartTimedExam: (String, Int, ExamDifficulty, Int, ExamFeedbackMode, Boolean) -> Unit,
    onSelectExamAnswer: (Int, String) -> Unit,
    onSubmitTimedExam: () -> Unit,
    onResetTimedExam: () -> Unit,
    onGenerateRevisionPlan: (String) -> Unit,
    onOpenAiEngineClick: (() -> Unit)? = null,
    onOpenBatchedExam: ((String) -> Unit)? = null,
    savedBatchedExamsCount: Int = 0
) {
    val semantic = MaterialTheme.scholarColors
    var difficulty by rememberSaveable { mutableStateOf(ExamDifficulty.MEDIUM) }
    var timerMinutes by rememberSaveable { mutableIntStateOf(10) }
    var questionCount by rememberSaveable { mutableIntStateOf(6) }
    var feedbackMode by rememberSaveable { mutableStateOf(ExamFeedbackMode.END_OF_EXAM) }

    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
        selectedLabelColor = MaterialTheme.colorScheme.primary
    )

    LazyColumn(
        contentPadding = PaddingValues(bottom = ScholarSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm),
        modifier = Modifier.fillMaxSize()
    ) {
        if (examState.quiz == null) {
            item {
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.lg),
                    border = studioHairlineBorder(0.75f),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(ScholarSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val isArTools = language == AppLanguage.AR
                        // 0. Clear 3-Path Exam Launcher (Single / Comprehensive / Weak Topics)
                        Text(
                            text = if (isArTools) "اختر مسار الاختبار" else "Choose Exam Path",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                onClick = {
                                    questionCount = 6
                                    timerMinutes = 10
                                },
                                shape = RoundedCornerShape(ScholarRadius.sm),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                border = studioHairlineBorder(0.75f),
                                modifier = Modifier
                                    .heightIn(min = ScholarSizes.minTouchTarget)
                                    .testTag("exam_path_single_subject")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                    Text(
                                        text = if (isArTools) "اختبار مادة" else "Single Subject",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            if (onOpenBatchedExam != null && selectedSubjectId.isNotBlank()) {
                                Surface(
                                    onClick = { onOpenBatchedExam(selectedSubjectId) },
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                    border = studioHairlineBorder(0.75f),
                                    modifier = Modifier
                                        .heightIn(min = ScholarSizes.minTouchTarget)
                                        .testTag("exam_path_comprehensive")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.secondary)
                                        Text(
                                            text = if (isArTools) {
                                                if (savedBatchedExamsCount > 0) "اختبار شامل ($savedBatchedExamsCount)" else "اختبار شامل"
                                            } else {
                                                if (savedBatchedExamsCount > 0) "Multi-Batch ($savedBatchedExamsCount)" else "Comprehensive"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                            }
                            if (weakCountForSubject > 0 && selectedSubjectId.isNotBlank()) {
                                Surface(
                                    onClick = {
                                        onStartTimedExam(selectedSubjectId, 6, ExamDifficulty.MEDIUM, 10, ExamFeedbackMode.IMMEDIATE, true)
                                    },
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    color = semantic.warning.copy(alpha = 0.14f),
                                    border = studioHairlineBorder(0.75f),
                                    modifier = Modifier
                                        .heightIn(min = ScholarSizes.minTouchTarget)
                                        .testTag("exam_path_weak_topics")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp), tint = semantic.warning)
                                        Text(
                                            text = if (isArTools) "نقاط الضعف ($weakCountForSubject)" else "Weak Topics ($weakCountForSubject)",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = semantic.warning
                                        )
                                    }
                                }
                            }
                        }

                        ScholarHairlineDivider()

                        // 1. Subject Selector Row
                        Text(
                            text = strings.examSelectSubject,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (subjects.isEmpty()) {
                            Text(
                                text = strings.noSubjectsHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                subjects.forEach { subj ->
                                    FilterChip(
                                        selected = subj.id == selectedSubjectId,
                                        onClick = { onSelectSubjectId(subj.id) },
                                        colors = chipColors,
                                        shape = RoundedCornerShape(ScholarRadius.sm),
                                        label = { Text(subj.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    )
                                }
                            }
                        }

                        // 2. Primary Action Row Right at Top (Immediate 1-Tap Access without scrolling!)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = {
                                    if (selectedSubjectId.isNotBlank()) {
                                        onStartTimedExam(selectedSubjectId, questionCount, difficulty, timerMinutes, feedbackMode, false)
                                    }
                                },
                                enabled = selectedSubjectId.isNotBlank() && !examState.isGenerating,
                                shape = RoundedCornerShape(ScholarRadius.sm),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("exam_lab_start_button")
                            ) {
                                if (examState.isGenerating) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(strings.generatingWithAi, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                } else {
                                    Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(strings.examStartTimed, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                }
                            }

                            if (weakCountForSubject > 0 && selectedSubjectId.isNotBlank()) {
                                FilledTonalButton(
                                    onClick = {
                                        onStartTimedExam(selectedSubjectId, 6, ExamDifficulty.MEDIUM, 10, ExamFeedbackMode.IMMEDIATE, true)
                                    },
                                    enabled = !examState.isGenerating,
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("exam_lab_practice_weak_button")
                                ) {
                                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("${strings.examPracticeWeakTopics} ($weakCountForSubject)", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }

                        ScholarHairlineDivider()

                        // 3. Compact Inline Parameter Rows (Label + Chips on the Same Line!)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${strings.examDifficultyLabel}:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            ExamDifficulty.entries.forEach { diff ->
                                FilterChip(
                                    selected = difficulty == diff,
                                    onClick = { difficulty = diff },
                                    colors = chipColors,
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    label = { Text(if (language == AppLanguage.AR) diff.arLabel else diff.enLabel) }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${strings.examTimerLabel}:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            listOf(0, 10, 20, 30).forEach { mins ->
                                FilterChip(
                                    selected = timerMinutes == mins,
                                    onClick = { timerMinutes = mins },
                                    colors = chipColors,
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    label = { Text(if (mins == 0) strings.examUntimed else strings.examMinutesLabel(mins)) }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${strings.quizQuestionCount}:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            listOf(5, 8, 12).forEach { cnt ->
                                FilterChip(
                                    selected = questionCount == cnt,
                                    onClick = { questionCount = cnt },
                                    colors = chipColors,
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    label = { Text("$cnt") }
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${strings.examFeedbackLabel}:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FilterChip(
                                selected = feedbackMode == ExamFeedbackMode.IMMEDIATE,
                                onClick = { feedbackMode = ExamFeedbackMode.IMMEDIATE },
                                colors = chipColors,
                                shape = RoundedCornerShape(ScholarRadius.sm),
                                label = { Text(strings.examFeedbackImmediate, style = MaterialTheme.typography.labelSmall) }
                            )
                            FilterChip(
                                selected = feedbackMode == ExamFeedbackMode.END_OF_EXAM,
                                onClick = { feedbackMode = ExamFeedbackMode.END_OF_EXAM },
                                colors = chipColors,
                                shape = RoundedCornerShape(ScholarRadius.sm),
                                label = { Text(strings.examFeedbackEnd, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }

            if (onOpenBatchedExam != null && selectedSubjectId.isNotBlank()) {
                item(key = "batched_exam_entry_card") {
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.md),
                        border = studioHairlineBorder(0.75f),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tools_open_batched_exam_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(ScholarSpacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = if (language == AppLanguage.AR) "امتحان شامل بالدفعات (حتى 100 سؤال)" else "Extended Batched Exam (up to 100 Q)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (savedBatchedExamsCount > 0) {
                                        ScholarStatusBadge(
                                            label = if (language == AppLanguage.AR) "محفوظ: $savedBatchedExamsCount" else "Saved: $savedBatchedExamsCount",
                                            tone = ScholarBadgeTone.SUCCESS
                                        )
                                    }
                                }
                                Text(
                                    text = if (language == AppLanguage.AR) "حفظ تلقائي واستئناف وإعادة اختبار نقاط الضعف" else "Auto-save, resume & retest weak topics",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = { onOpenBatchedExam(selectedSubjectId) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("tools_launch_batched_exam_button")
                            ) {
                                Text(if (language == AppLanguage.AR) "فتح" else "Open")
                            }
                        }
                    }
                }
            }

            if (examState.isGenerating) {
                item {
                    ScholarLoadingState(label = strings.generatingWithAi)
                }
            }

            if (!examState.errorMessage.isNullOrBlank()) {
                item {
                    AiActionableErrorCard(
                        message = examState.errorMessage,
                        language = language,
                        onOpenAiEngineClick = onOpenAiEngineClick
                    )
                }
            }
        } else {
            val quiz = examState.quiz
            // Active Exam Obsidian Countdown Banner
            item {
                val urgent = examState.timerMinutes > 0 && examState.remainingSeconds in 1..60 && !examState.submitted
                Surface(
                    color = if (urgent) MaterialTheme.colorScheme.error else semantic.obsidianSurface,
                    shape = RoundedCornerShape(ScholarRadius.md),
                    border = BorderStroke(
                        1.dp,
                        if (urgent) MaterialTheme.colorScheme.error
                        else semantic.brassOnDark.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(ScholarSpacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = quiz.quizTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (urgent) MaterialTheme.colorScheme.onError else semantic.onObsidian
                            )
                            if (examState.timedOut) {
                                Text(
                                    text = strings.examTimeUp,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.brassOnDark
                                )
                            }
                        }
                        if (examState.timerMinutes > 0 && !examState.submitted) {
                            val mins = examState.remainingSeconds / 60
                            val secs = examState.remainingSeconds % 60
                            Surface(
                                color = if (urgent) MaterialTheme.colorScheme.onError.copy(alpha = 0.2f)
                                else semantic.brassOnDark,
                                shape = RoundedCornerShape(ScholarRadius.xs)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Timer,
                                        contentDescription = null,
                                        tint = if (urgent) MaterialTheme.colorScheme.onError else semantic.obsidianSurface,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "%02d:%02d".format(mins, secs),
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = if (urgent) MaterialTheme.colorScheme.onError else semantic.obsidianSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Post-Exam Score + Weak Topic Breakdown + Remediation + Revision Plan
            if (examState.submitted) {
                item {
                    val total = quiz.questions.size.coerceAtLeast(1)
                    val pct = (examState.score * 100) / total
                    val passed = pct >= 70
                    val borderAccent = if (passed) semantic.success else MaterialTheme.colorScheme.error
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.md),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.25.dp, borderAccent.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(ScholarSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = strings.quizScoreTitle(examState.score, total, pct),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                OutlinedButton(
                                    onClick = onResetTimedExam,
                                    shape = RoundedCornerShape(ScholarRadius.sm)
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(strings.retakeQuiz)
                                }
                            }

                            val weakTopics = examState.topicAccuracyMap.filter { (_, pair) ->
                                val acc = if (pair.second <= 0) 100 else (pair.first * 100) / pair.second
                                acc < 70
                            }
                            if (weakTopics.isNotEmpty()) {
                                Text(
                                    text = strings.examWeakTopicsFound,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.Bold
                                )
                                weakTopics.forEach { (topic, pair) ->
                                    val acc = (pair.first * 100) / pair.second.coerceAtLeast(1)
                                    Text(
                                        text = "• $topic (${pair.first}/${pair.second} — $acc%)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            val subjId = examState.subjectId.orEmpty()
                            if (subjId.isNotBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
                                ) {
                                    FilledTonalButton(
                                        onClick = {
                                            onStartTimedExam(subjId, 6, ExamDifficulty.MEDIUM, 10, ExamFeedbackMode.IMMEDIATE, true)
                                        },
                                        shape = RoundedCornerShape(ScholarRadius.sm),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(ScholarSizes.buttonHeight)
                                    ) {
                                        Text(strings.examPracticeWeakTopics, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Button(
                                        onClick = { onGenerateRevisionPlan(subjId) },
                                        enabled = !examState.isGeneratingRevisionPlan,
                                        shape = RoundedCornerShape(ScholarRadius.sm),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(ScholarSizes.buttonHeight)
                                    ) {
                                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(strings.examGenerateRevisionPlan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }

                            if (!examState.revisionPlanText.isNullOrBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    border = studioHairlineBorder(0.6f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(ScholarSpacing.sm),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = strings.examRevisionPlanTitle,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = examState.revisionPlanText,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Exam Questions
            items(quiz.questions, key = { it.id }) { q ->
                QuizQuestionCard(
                    question = q,
                    selectedAnswer = examState.selectedAnswers[q.id].orEmpty(),
                    submitted = examState.submitted,
                    strings = strings,
                    immediateFeedback = examState.feedbackMode == ExamFeedbackMode.IMMEDIATE,
                    onAnswerChange = { onSelectExamAnswer(q.id, it) },
                    onJumpToCitation = { _, _ -> }
                )
            }

            if (!examState.submitted) {
                item {
                    Button(
                        onClick = onSubmitTimedExam,
                        shape = RoundedCornerShape(ScholarRadius.sm),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("exam_lab_submit_button")
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.submitQuiz, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun Sm2SpacedRepetitionPane(
    strings: StudyStrings,
    flashcards: List<LocalFlashcardEntity>,
    subjects: List<StudySubject>,
    onRateCard: (String, RecallQuality) -> Unit
) {
    val semantic = MaterialTheme.scholarColors
    val now = remember(flashcards) { System.currentTimeMillis() }
    val dueCards = remember(flashcards, now) {
        flashcards.filter { Sm2Scheduler.isDue(it.nextReviewAtMillis, now) }
    }
    val deck = if (dueCards.isNotEmpty()) dueCards else flashcards

    if (deck.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            ScholarEmptyState(
                icon = Icons.Rounded.Style,
                title = strings.toolsTabFlashcards,
                subtitle = strings.noSubjectsHint
            )
        }
        return
    }

    val currentCard = deck.first()
    var flipped by remember(currentCard.id) { mutableStateOf(false) }
    val subjectName = subjects.firstOrNull { it.id == currentCard.subjectId }?.title.orEmpty()

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md)
    ) {
        Surface(
            color = if (dueCards.isNotEmpty()) MaterialTheme.colorScheme.surface else semantic.successContainer.copy(alpha = 0.65f),
            shape = RoundedCornerShape(ScholarRadius.md),
            border = studioHairlineBorder(0.72f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = ScholarSpacing.md, vertical = ScholarSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (dueCards.isNotEmpty()) strings.sm2DueToday(dueCards.size) else strings.sm2AllCaughtUp,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (dueCards.isNotEmpty()) MaterialTheme.colorScheme.onSurface else semantic.onSuccessContainer
                )
                if (subjectName.isNotBlank()) {
                    ScholarStatusBadge(
                        label = subjectName,
                        tone = ScholarBadgeTone.PRIMARY
                    )
                }
            }
        }

        // Luxury Ruled Archival Index Flashcard
        Surface(
            onClick = { flipped = !flipped },
            shape = RoundedCornerShape(ScholarRadius.lg),
            border = BorderStroke(
                width = 1.25.dp,
                color = if (flipped) semantic.brassAccent.copy(alpha = 0.65f)
                else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            ),
            color = if (flipped) semantic.obsidianSurface else MaterialTheme.colorScheme.surface,
            shadowElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(276.dp)
                .testTag("sm2_flashcard_surface")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Burnished Brass / Oxford Cobalt Index Rule
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(
                            if (flipped) semantic.brassOnDark else MaterialTheme.colorScheme.primary
                        )
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ScholarSpacing.md, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (flipped) "ANSWER • الإجابة" else "PROMPT • السؤال",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        fontWeight = FontWeight.Bold,
                        color = if (flipped) semantic.brassOnDark else MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "SM-2",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = if (flipped) semantic.onObsidianMuted else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(
                            if (flipped) semantic.obsidianBorder.copy(alpha = 0.8f)
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                        )
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(ScholarSpacing.lg),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(ScholarSpacing.md)
                    ) {
                        Text(
                            text = if (flipped) currentCard.back else currentCard.front,
                            style = if (flipped) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleLarge,
                            fontWeight = if (flipped) FontWeight.Medium else FontWeight.Bold,
                            color = if (flipped) semantic.onObsidian else MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Surface(
                            color = if (flipped) semantic.obsidianSurfaceElevated else MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(ScholarRadius.xs)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Flip,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = if (flipped) semantic.brassOnDark else MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = strings.tapToFlip,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (flipped) semantic.onObsidianMuted else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4 SM-2 Recall Quality Buttons (Again / Hard / Good / Easy)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
        ) {
            val qualities = listOf(
                Triple(RecallQuality.AGAIN, strings.sm2Again, MaterialTheme.colorScheme.error),
                Triple(RecallQuality.HARD, strings.sm2Hard, semantic.warning),
                Triple(RecallQuality.GOOD, strings.sm2Good, MaterialTheme.colorScheme.primary),
                Triple(RecallQuality.EASY, strings.sm2Easy, semantic.success)
            )
            qualities.forEach { (q, label, tint) ->
                val preview = remember(currentCard.id, q) {
                    Sm2Scheduler.schedule(
                        currentEaseFactor = currentCard.easeFactor,
                        currentIntervalDays = currentCard.intervalDays,
                        currentRepetitions = currentCard.repetitions,
                        quality = q
                    )
                }
                OutlinedButton(
                    onClick = {
                        flipped = false
                        onRateCard(currentCard.id, q)
                    },
                    border = BorderStroke(1.dp, tint.copy(alpha = 0.5f)),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(ScholarRadius.sm),
                    modifier = Modifier
                        .weight(1f)
                        .height(60.dp)
                        .testTag("sm2_rate_${q.name.lowercase()}")
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = tint,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(
                            text = strings.sm2NextReviewDays(preview.intervalDays),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WeakTopicsAnalyticsPane(
    strings: StudyStrings,
    topicMastery: List<TopicMasteryEntity>,
    subjects: List<StudySubject>,
    onPracticeWeakForSubject: (String) -> Unit,
    onOpenSubject: (StudySubject) -> Unit
) {
    val semantic = MaterialTheme.scholarColors
    if (topicMastery.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            ScholarEmptyState(
                icon = Icons.Rounded.Insights,
                title = strings.toolsTabAnalytics,
                subtitle = strings.analyticsNoData
            )
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(bottom = ScholarSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm),
        modifier = Modifier.fillMaxSize()
    ) {
        items(topicMastery, key = { it.id }) { tm ->
            val pct = tm.accuracyPercent
            val isWeak = pct < 70
            val subject = subjects.firstOrNull { it.id == tm.subjectId }
            val statusColor = if (isWeak) MaterialTheme.colorScheme.error else semantic.success

            Surface(
                shape = RoundedCornerShape(ScholarRadius.md),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(ScholarSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = tm.topicLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (subject != null) {
                                Text(
                                    text = subject.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.width(ScholarSpacing.xs))
                        ScholarStatusBadge(
                            label = "$pct% • ${if (isWeak) strings.analyticsWeakBadge else strings.analyticsMasteredBadge}",
                            tone = if (isWeak) ScholarBadgeTone.ERROR else ScholarBadgeTone.SUCCESS
                        )
                    }

                    LinearProgressIndicator(
                        progress = { pct / 100f },
                        color = statusColor,
                        trackColor = statusColor.copy(alpha = 0.14f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(ScholarRadius.pill))
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${tm.correctCount} / ${tm.totalCount}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)) {
                            if (subject != null) {
                                OutlinedButton(
                                    onClick = { onOpenSubject(subject) },
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                                ) {
                                    Text(strings.homeContinueLearning, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            if (isWeak) {
                                FilledTonalButton(
                                    onClick = { onPracticeWeakForSubject(tm.subjectId) },
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                                ) {
                                    Text(strings.examPracticeWeakTopics, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
