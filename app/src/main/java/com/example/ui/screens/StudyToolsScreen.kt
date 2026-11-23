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
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SuccessGreen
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
    modifier: Modifier = Modifier
) {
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
                .widthIn(max = 820.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = strings.toolsTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = activeTab == StudyToolsTab.EXAM_LAB,
                    onClick = { activeTab = StudyToolsTab.EXAM_LAB },
                    shape = SegmentedButtonDefaults.itemShape(0, 3),
                    modifier = Modifier.testTag("tools_tab_exam")
                ) {
                    Text(strings.toolsTabExam, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                SegmentedButton(
                    selected = activeTab == StudyToolsTab.SM2_DECK,
                    onClick = { activeTab = StudyToolsTab.SM2_DECK },
                    shape = SegmentedButtonDefaults.itemShape(1, 3),
                    modifier = Modifier.testTag("tools_tab_sm2")
                ) {
                    Text(strings.toolsTabFlashcards, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                SegmentedButton(
                    selected = activeTab == StudyToolsTab.ANALYTICS,
                    onClick = { activeTab = StudyToolsTab.ANALYTICS },
                    shape = SegmentedButtonDefaults.itemShape(2, 3),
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
                        onOpenAiEngineClick = onOpenAiEngineClick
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
    onOpenAiEngineClick: (() -> Unit)? = null
) {
    var difficulty by rememberSaveable { mutableStateOf(ExamDifficulty.MEDIUM) }
    var timerMinutes by rememberSaveable { mutableIntStateOf(10) }
    var questionCount by rememberSaveable { mutableIntStateOf(6) }
    var feedbackMode by rememberSaveable { mutableStateOf(ExamFeedbackMode.END_OF_EXAM) }

    LazyColumn(
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (examState.quiz == null) {
            // Exam Setup Card
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    border = studioHairlineBorder(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(strings.examSelectSubject, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (subjects.isEmpty()) {
                            Text(strings.noSubjectsHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                subjects.forEach { subj ->
                                    FilterChip(
                                        selected = subj.id == selectedSubjectId,
                                        onClick = { onSelectSubjectId(subj.id) },
                                        label = { Text(subj.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    )
                                }
                            }
                        }

                        // Difficulty pills
                        Text(strings.examDifficultyLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ExamDifficulty.entries.forEach { diff ->
                                FilterChip(
                                    selected = difficulty == diff,
                                    onClick = { difficulty = diff },
                                    label = { Text(if (language == AppLanguage.AR) diff.arLabel else diff.enLabel) }
                                )
                            }
                        }

                        // Timer pills
                        Text(strings.examTimerLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(0, 10, 20, 30).forEach { mins ->
                                FilterChip(
                                    selected = timerMinutes == mins,
                                    onClick = { timerMinutes = mins },
                                    label = { Text(if (mins == 0) strings.examUntimed else strings.examMinutesLabel(mins)) }
                                )
                            }
                        }

                        // Question count + Feedback mode
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${strings.quizQuestionCount}:", style = MaterialTheme.typography.labelLarge)
                            listOf(5, 8, 12).forEach { cnt ->
                                FilterChip(
                                    selected = questionCount == cnt,
                                    onClick = { questionCount = cnt },
                                    label = { Text("$cnt") }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${strings.examFeedbackLabel}:", style = MaterialTheme.typography.labelLarge)
                            FilterChip(
                                selected = feedbackMode == ExamFeedbackMode.IMMEDIATE,
                                onClick = { feedbackMode = ExamFeedbackMode.IMMEDIATE },
                                label = { Text(strings.examFeedbackImmediate, style = MaterialTheme.typography.labelSmall) }
                            )
                            FilterChip(
                                selected = feedbackMode == ExamFeedbackMode.END_OF_EXAM,
                                onClick = { feedbackMode = ExamFeedbackMode.END_OF_EXAM },
                                label = { Text(strings.examFeedbackEnd, style = MaterialTheme.typography.labelSmall) }
                            )
                        }

                        Button(
                            onClick = {
                                if (selectedSubjectId.isNotBlank()) {
                                    onStartTimedExam(selectedSubjectId, questionCount, difficulty, timerMinutes, feedbackMode, false)
                                }
                            },
                            enabled = selectedSubjectId.isNotBlank() && !examState.isGenerating,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("exam_lab_start_button")
                        ) {
                            if (examState.isGenerating) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                Spacer(Modifier.width(8.dp))
                                Text(strings.generatingWithAi, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            } else {
                                Icon(Icons.Rounded.Timer, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(strings.examStartTimed, fontWeight = FontWeight.Bold)
                            }
                        }

                        if (weakCountForSubject > 0 && selectedSubjectId.isNotBlank()) {
                            FilledTonalButton(
                                onClick = {
                                    onStartTimedExam(selectedSubjectId, 6, ExamDifficulty.MEDIUM, 10, ExamFeedbackMode.IMMEDIATE, true)
                                },
                                enabled = !examState.isGenerating,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("exam_lab_practice_weak_button")
                            ) {
                                Icon(Icons.Rounded.WarningAmber, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("${strings.examPracticeWeakTopics} ($weakCountForSubject)")
                            }
                        }
                    }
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
            // Active Exam Timer Bar
            item {
                val urgent = examState.timerMinutes > 0 && examState.remainingSeconds in 1..60 && !examState.submitted
                Surface(
                    color = if (urgent) ErrorCoral.copy(alpha = 0.16f) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(quiz.quizTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            if (examState.timedOut) {
                                Text(strings.examTimeUp, style = MaterialTheme.typography.labelSmall, color = ErrorCoral)
                            }
                        }
                        if (examState.timerMinutes > 0 && !examState.submitted) {
                            val mins = examState.remainingSeconds / 60
                            val secs = examState.remainingSeconds % 60
                            Surface(
                                color = if (urgent) ErrorCoral else MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Rounded.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = "%02d:%02d".format(mins, secs),
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimary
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
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.5.dp, if (pct >= 70) SuccessGreen else ErrorCoral),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = strings.quizScoreTitle(examState.score, total, pct),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                OutlinedButton(onClick = onResetTimedExam) {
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
                                    color = ErrorCoral,
                                    fontWeight = FontWeight.Bold
                                )
                                weakTopics.forEach { (topic, pair) ->
                                    val acc = (pair.first * 100) / pair.second.coerceAtLeast(1)
                                    Text(
                                        text = "• $topic (${pair.first}/${pair.second} — $acc%)",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }

                            val subjId = examState.subjectId.orEmpty()
                            if (subjId.isNotBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = {
                                            onStartTimedExam(subjId, 6, ExamDifficulty.MEDIUM, 10, ExamFeedbackMode.IMMEDIATE, true)
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(strings.examPracticeWeakTopics, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Button(
                                        onClick = { onGenerateRevisionPlan(subjId) },
                                        enabled = !examState.isGeneratingRevisionPlan,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(strings.examGenerateRevisionPlan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }

                            if (!examState.revisionPlanText.isNullOrBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(strings.examRevisionPlanTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text(examState.revisionPlanText, style = MaterialTheme.typography.bodySmall)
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
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("exam_lab_submit_button")
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.submitQuiz, fontWeight = FontWeight.Bold)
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
    val now = remember(flashcards) { System.currentTimeMillis() }
    val dueCards = remember(flashcards, now) {
        flashcards.filter { Sm2Scheduler.isDue(it.nextReviewAtMillis, now) }
    }
    val deck = if (dueCards.isNotEmpty()) dueCards else flashcards

    if (deck.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(strings.noSubjectsHint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    val currentCard = deck.first()
    var flipped by remember(currentCard.id) { mutableStateOf(false) }
    val subjectName = subjects.firstOrNull { it.id == currentCard.subjectId }?.title.orEmpty()

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            color = if (dueCards.isNotEmpty()) MaterialTheme.colorScheme.primaryContainer else SuccessGreen.copy(alpha = 0.16f),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (dueCards.isNotEmpty()) strings.sm2DueToday(dueCards.size) else strings.sm2AllCaughtUp,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                if (subjectName.isNotBlank()) {
                    Text(subjectName, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        Card(
            onClick = { flipped = !flipped },
            shape = RoundedCornerShape(22.dp),
            border = studioHairlineBorder(),
            colors = CardDefaults.cardColors(
                containerColor = if (flipped) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .testTag("sm2_flashcard_surface")
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(22.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (flipped) currentCard.back else currentCard.front,
                        style = if (flipped) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleLarge,
                        fontWeight = if (flipped) FontWeight.Normal else FontWeight.Bold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.Flip, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(strings.tapToFlip, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // 4 SM-2 Recall Quality Buttons (Again / Hard / Good / Easy)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val qualities = listOf(
                Triple(RecallQuality.AGAIN, strings.sm2Again, ErrorCoral),
                Triple(RecallQuality.HARD, strings.sm2Hard, MaterialTheme.colorScheme.tertiary),
                Triple(RecallQuality.GOOD, strings.sm2Good, MaterialTheme.colorScheme.primary),
                Triple(RecallQuality.EASY, strings.sm2Easy, SuccessGreen)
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
                    border = BorderStroke(1.dp, tint.copy(alpha = 0.6f)),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp)
                        .testTag("sm2_rate_${q.name.lowercase()}")
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(label, style = MaterialTheme.typography.labelMedium, color = tint, fontWeight = FontWeight.Bold, maxLines = 1)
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
    if (topicMastery.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(24.dp)
            ) {
                Icon(Icons.Rounded.Insights, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                Text(strings.analyticsNoData, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(topicMastery, key = { it.id }) { tm ->
            val pct = tm.accuracyPercent
            val isWeak = pct < 70
            val subject = subjects.firstOrNull { it.id == tm.subjectId }
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, (if (isWeak) ErrorCoral else SuccessGreen).copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tm.topicLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            if (subject != null) {
                                Text(subject.title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Surface(
                            color = (if (isWeak) ErrorCoral else SuccessGreen).copy(alpha = 0.16f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = "$pct% • ${if (isWeak) strings.analyticsWeakBadge else strings.analyticsMasteredBadge}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isWeak) ErrorCoral else SuccessGreen,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    LinearProgressIndicator(
                        progress = { pct / 100f },
                        color = if (isWeak) ErrorCoral else SuccessGreen,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${tm.correctCount} / ${tm.totalCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (subject != null) {
                                OutlinedButton(
                                    onClick = { onOpenSubject(subject) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(strings.homeContinueLearning, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            if (isWeak) {
                                FilledTonalButton(
                                    onClick = { onPracticeWeakForSubject(tm.subjectId) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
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
