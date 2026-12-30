package com.example.ui.components.study

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewStream
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.example.domain.study.StudyQuizGrader
import com.example.data.remote.QuizResult
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder
import com.example.ui.viewmodel.ActiveQuizUiState

/**
 * Interactive Quiz Experience:
 * - Step-by-step Focus Mode OR All-Questions List toggle
 * - Progress bar + quick question jump strip with answered / pass / fail indicators
 * - Post-submit score summary + live Weak-Topic breakdown from `topicAccuracyMap`
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InteractiveQuizWorkspace(
    activeQuiz: ActiveQuizUiState,
    strings: StudyStrings,
    language: AppLanguage,
    onSelectQuizAnswer: (Int, String) -> Unit,
    onSubmitQuiz: () -> Unit,
    onResetQuiz: () -> Unit,
    onJumpToCitation: (String, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val quiz = activeQuiz.quiz ?: return
    val questions = quiz.questions
    if (questions.isEmpty()) return

    val isAr = language == AppLanguage.AR
    var focusMode by remember(quiz) { mutableStateOf(true) }
    var currentIndex by remember(quiz) { mutableIntStateOf(0) }
    val safeIndex = currentIndex.coerceIn(0, questions.lastIndex)
    val answeredCount = questions.count { StudyQuizGrader.isAnswered(it, activeQuiz.selectedAnswers[it.id].orEmpty()) }
    val semantic = MaterialTheme.scholarColors

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (activeQuiz.submitted) {
            val total = questions.size.coerceAtLeast(1)
            val pct = (activeQuiz.score * 100) / total
            val weakTopics = activeQuiz.topicAccuracyMap.entries
                .filter { (topic, pair) -> topic.isNotBlank() && pair.second > 0 && pair.first < pair.second }
                .sortedBy { it.value.first.toFloat() / it.value.second.coerceAtLeast(1) }
            val firstMissedIndex = questions.indexOfFirst { q ->
                !StudyQuizGrader.isAnswerCorrect(q, activeQuiz.selectedAnswers[q.id].orEmpty())
            }

            Surface(
                color = if (pct >= 70) semantic.successContainer else MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(ScholarRadius.lg),
                border = studioHairlineBorder(0.75f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = strings.quizScoreTitle(activeQuiz.score, total, pct),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (pct >= 70) semantic.onSuccessContainer else MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = if (pct >= 70) {
                                    if (isAr) "أداء ممتاز! راجع الشروحات لتثبيت المعلومات." else "${com.example.core.uiLabel("Great work! Review explanations to lock in mastery")}."
                                } else {
                                    if (isAr) "راجع الأسئلة غير الصحيحة ومصدرها في الملف." else "${com.example.core.uiLabel("Review missed questions and jump to their source pages")}."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = (if (pct >= 70) semantic.onSuccessContainer else MaterialTheme.colorScheme.onSecondaryContainer).copy(alpha = 0.85f)
                            )
                        }
                        OutlinedButton(
                            onClick = onResetQuiz,
                            modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.retakeQuiz)
                        }
                    }

                    if (weakTopics.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = strings.examWeakTopicsFound,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                weakTopics.forEach { (topic, stats) ->
                                    Surface(
                                        shape = RoundedCornerShape(ScholarRadius.pill),
                                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
                                    ) {
                                        Text(
                                            text = "$topic (${stats.first}/${stats.second})",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (firstMissedIndex >= 0 && focusMode) {
                        FilledTonalButton(
                            onClick = { currentIndex = firstMissedIndex },
                            modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                        ) {
                            Text(
                                text = if (isAr) "الانتقال لأول سؤال خاطئ (س${firstMissedIndex + 1})"
                                else "${com.example.core.uiLabel("Jump to First Missed (Q")}${firstMissedIndex + 1})"
                            )
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(ScholarRadius.lg),
            color = MaterialTheme.colorScheme.surface,
            border = studioHairlineBorder(0.75f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = quiz.quizTitle.ifBlank { strings.modeQuiz },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isAr) "تمت الإجابة على $answeredCount من ${questions.size}"
                            else "${com.example.core.uiLabel("Answered")} $answeredCount ${com.example.core.uiLabel("of")} ${questions.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.sm),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(ScholarRadius.sm))
                            .clickable { focusMode = !focusMode }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (focusMode) Icons.Rounded.ViewStream else Icons.Rounded.ViewAgenda,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (focusMode) {
                                    if (isAr) "عرض الكل" else com.example.core.uiLabel("Show All")
                                } else {
                                    if (isAr) "سؤال بسؤال" else com.example.core.uiLabel("Step Focus")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                LinearProgressIndicator(
                    progress = { answeredCount.toFloat() / questions.size.coerceAtLeast(1) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(ScholarRadius.pill))
                )

                if (focusMode || activeQuiz.submitted) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        questions.forEachIndexed { idx, q ->
                            val isCurrent = focusMode && idx == safeIndex
                            val ans = activeQuiz.selectedAnswers[q.id].orEmpty()
                            val hasAns = StudyQuizGrader.isAnswered(q, ans)
                            val correct = activeQuiz.submitted && StudyQuizGrader.isAnswerCorrect(q, ans)

                            val bg = when {
                                activeQuiz.submitted && correct -> semantic.successContainer
                                activeQuiz.submitted && !correct -> MaterialTheme.colorScheme.errorContainer
                                isCurrent -> MaterialTheme.colorScheme.primary
                                hasAns -> MaterialTheme.colorScheme.secondaryContainer
                                else -> MaterialTheme.colorScheme.surfaceContainerLow
                            }
                            val fg = when {
                                activeQuiz.submitted && correct -> semantic.onSuccessContainer
                                activeQuiz.submitted && !correct -> MaterialTheme.colorScheme.onErrorContainer
                                isCurrent -> MaterialTheme.colorScheme.onPrimary
                                hasAns -> MaterialTheme.colorScheme.onSecondaryContainer
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(ScholarRadius.sm))
                                    .clickable {
                                        focusMode = true
                                        currentIndex = idx
                                    }
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(ScholarRadius.sm),
                                    color = bg,
                                    border = if (isCurrent) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                    else studioHairlineBorder(0.55f),
                                    modifier = Modifier.size(width = 38.dp, height = 34.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "${idx + 1}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = fg
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (focusMode) {
            val activeQuestion = questions[safeIndex]
            QuizQuestionCard(
                question = activeQuestion,
                selectedAnswer = activeQuiz.selectedAnswers[activeQuestion.id].orEmpty(),
                submitted = activeQuiz.submitted,
                strings = strings,
                onAnswerChange = { onSelectQuizAnswer(activeQuestion.id, it) },
                onJumpToCitation = onJumpToCitation
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { currentIndex = (safeIndex - 1).coerceAtLeast(0) },
                    enabled = safeIndex > 0,
                    shape = RoundedCornerShape(ScholarRadius.md),
                    modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text(if (isAr) "السابق" else com.example.core.uiLabel("Prev"))
                }

                Spacer(Modifier.weight(1f))

                if (safeIndex < questions.lastIndex) {
                    FilledTonalButton(
                        onClick = { currentIndex = (safeIndex + 1).coerceAtMost(questions.lastIndex) },
                        shape = RoundedCornerShape(ScholarRadius.md),
                        modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                    ) {
                        Text(if (isAr) "التالي" else com.example.core.uiLabel("Next"))
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = null)
                    }
                } else if (!activeQuiz.submitted) {
                    Button(
                        onClick = onSubmitQuiz,
                        shape = RoundedCornerShape(ScholarRadius.md),
                        modifier = Modifier
                            .heightIn(min = ScholarSizes.minTouchTarget)
                            .testTag("submit_quiz_button")
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.submitQuiz, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (!activeQuiz.submitted && safeIndex < questions.lastIndex && answeredCount == questions.size) {
                Button(
                    onClick = onSubmitQuiz,
                    shape = RoundedCornerShape(ScholarRadius.md),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = ScholarSizes.minTouchTarget)
                        .testTag("submit_quiz_button")
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.submitQuiz, fontWeight = FontWeight.Bold)
                }
            }
        } else {
            questions.forEach { q ->
                QuizQuestionCard(
                    question = q,
                    selectedAnswer = activeQuiz.selectedAnswers[q.id].orEmpty(),
                    submitted = activeQuiz.submitted,
                    strings = strings,
                    onAnswerChange = { onSelectQuizAnswer(q.id, it) },
                    onJumpToCitation = onJumpToCitation
                )
            }

            if (!activeQuiz.submitted) {
                Button(
                    onClick = onSubmitQuiz,
                    shape = RoundedCornerShape(ScholarRadius.md),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("submit_quiz_button")
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.submitQuiz, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

fun LazyListScope.renderQuizHistoryItems(
    quizResults: List<QuizResult>,
    strings: StudyStrings,
    language: AppLanguage,
    initiallyExpanded: Boolean = true
) {
    if (quizResults.isEmpty()) return
    item(key = "quiz_history_section") {
        QuizHistoryCollapsibleCard(
            quizResults = quizResults,
            strings = strings,
            language = language,
            initiallyExpanded = initiallyExpanded
        )
    }
}

@Composable
private fun QuizHistoryCollapsibleCard(
    quizResults: List<QuizResult>,
    strings: StudyStrings,
    language: AppLanguage,
    initiallyExpanded: Boolean
) {
    var expanded by remember(initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    val semantic = MaterialTheme.scholarColors
    val isAr = language == AppLanguage.AR

    Surface(
        shape = RoundedCornerShape(ScholarRadius.lg),
        color = MaterialTheme.colorScheme.surface,
        border = studioHairlineBorder(0.7f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(ScholarRadius.sm))
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 4.dp, vertical = 4.dp),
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
                        text = "${strings.quizHistory} (${quizResults.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = if (expanded) {
                        if (isAr) "إخفاء" else com.example.core.uiLabel("Hide")
                    } else {
                        if (isAr) "عرض" else com.example.core.uiLabel("Show")
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (expanded) {
                quizResults.forEach { res ->
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.sm),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = studioHairlineBorder(0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = res.quizTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = res.summaryNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${res.percentage}%",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (res.percentage >= 70) semantic.success else MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
