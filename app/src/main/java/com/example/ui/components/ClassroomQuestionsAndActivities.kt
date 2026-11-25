package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.data.ai.BusyActivityItem
import com.example.data.ai.BusyActivityKind
import com.example.data.ai.ExamDifficulty
import com.example.data.ai.InBoardQuestion
import com.example.data.ai.InBoardQuestionType
import com.example.data.ai.LessonPreparationPlan
import com.example.data.ai.MultiQuestionQuizState
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.studioHairlineBorder

/**
 * Grounded Busy-Time Learning Activity Card displayed while the professor analyzes
 * or prepares the next idea in the background. Strictly derived from real lesson content.
 */
@Composable
fun BusyTimeActivityCard(
    activities: List<BusyActivityItem>,
    statusLabel: String,
    isBusy: Boolean,
    language: AppLanguage,
    modifier: Modifier = Modifier
) {
    if (activities.isEmpty()) return
    val isAr = language == AppLanguage.AR
    var activeIndex by rememberSaveable(activities.size) { mutableIntStateOf(0) }
    val item = activities[activeIndex.coerceIn(0, activities.lastIndex)]
    var revealed by remember(item.id) { mutableStateOf(false) }
    var pickedOption by remember(item.id) { mutableStateOf<String?>(null) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("busy_time_activity_card")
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            Icons.Rounded.Psychology,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = if (isAr) "نشاط تعليمي سريع من الدرس" else "Quick Grounded Lesson Activity",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        if (statusLabel.isNotBlank()) {
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            activeIndex = if (activeIndex <= 0) activities.lastIndex else activeIndex - 1
                        },
                        modifier = Modifier.testTag("busy_activity_prev")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.NavigateBefore,
                            contentDescription = if (isAr) "النشاط السابق" else "Previous activity"
                        )
                    }
                    Text(
                        text = "${activeIndex + 1}/${activities.size}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    IconButton(
                        onClick = {
                            activeIndex = (activeIndex + 1) % activities.size
                        },
                        modifier = Modifier.testTag("busy_activity_next")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.NavigateNext,
                            contentDescription = if (isAr) "النشاط التالي" else "Next activity"
                        )
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(12.dp),
                border = studioHairlineBorder(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = item.frontPrompt,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )

                    when (item.kind) {
                        BusyActivityKind.MCQ_WARMUP -> {
                            val expected = item.correctOption.ifBlank { item.backAnswer }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                item.options.forEach { opt ->
                                    val isChosen = pickedOption == opt
                                    val isCorrect = opt.trim().equals(expected.trim(), ignoreCase = true)
                                    val bg = when {
                                        pickedOption == null -> MaterialTheme.colorScheme.surfaceContainerLow
                                        isCorrect -> SuccessGreen.copy(alpha = 0.16f)
                                        isChosen && !isCorrect -> ErrorCoral.copy(alpha = 0.16f)
                                        else -> MaterialTheme.colorScheme.surfaceContainerLow
                                    }
                                    Surface(
                                        color = bg,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isChosen) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { pickedOption = opt }
                                    ) {
                                        Text(
                                            text = opt,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                        )
                                    }
                                }
                            }
                            if (pickedOption != null) {
                                val right = pickedOption!!.trim().equals(expected.trim(), ignoreCase = true)
                                Text(
                                    text = if (right) {
                                        if (isAr) "إجابة صحيحة! أحسنت." else "Correct! Well done."
                                    } else {
                                        if (isAr) "الإجابة الصحيحة: $expected" else "Correct answer: $expected"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (right) SuccessGreen else ErrorCoral,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        BusyActivityKind.STEP_ORDERING -> {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                item.orderedSteps.forEachIndexed { idx, step ->
                                    Text(
                                        text = "${idx + 1}. $step",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                            TextButton(
                                onClick = { revealed = !revealed },
                                modifier = Modifier.testTag("busy_activity_reveal")
                            ) {
                                Icon(Icons.Rounded.Flip, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (revealed) (if (isAr) "إخفاء الترتيب الصحيح" else "Hide correct order")
                                    else (if (isAr) "عرض الترتيب الصحيح" else "Show correct order")
                                )
                            }
                            AnimatedVisibility(visible = revealed) {
                                Text(
                                    text = item.backAnswer,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SuccessGreen,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        else -> {
                            TextButton(
                                onClick = { revealed = !revealed },
                                modifier = Modifier.testTag("busy_activity_reveal")
                            ) {
                                Icon(Icons.Rounded.Flip, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (revealed) (if (isAr) "إخفاء الإجابة" else "Hide answer")
                                    else (if (isAr) "اقلب البطاقة / أظهر الإجابة" else "Flip card / Reveal answer")
                                )
                            }
                            AnimatedVisibility(visible = revealed) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = item.backAnswer,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Interactive In-Board Question Card supporting MCQ, True/False, Fill-in-the-Blank,
 * Short Answer, Comprehension, Application, and Concept Link with Hint, Submit,
 * Professor Evaluation Feedback, Retry, and jump-back to related idea board.
 */
@Composable
fun InBoardQuestionCard(
    question: InBoardQuestion,
    isEvaluating: Boolean,
    language: AppLanguage,
    onSubmitAnswer: (String) -> Unit,
    onRevealHint: () -> Unit,
    onRetry: () -> Unit,
    onReviewRelatedIdea: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    var draftAnswer by remember(question.id, question.isSubmitted) {
        mutableStateOf(question.studentAnswer)
    }

    val typeLabel = when (question.type) {
        InBoardQuestionType.MCQ -> if (isAr) "اختيار من متعدد" else "Multiple Choice"
        InBoardQuestionType.TRUE_FALSE -> if (isAr) "صح / خطأ" else "True / False"
        InBoardQuestionType.FILL_BLANK -> if (isAr) "أكمل الفراغ" else "Fill in the Blank"
        InBoardQuestionType.SHORT_ANSWER -> if (isAr) "إجابة قصيرة" else "Short Answer"
        InBoardQuestionType.COMPREHENSION -> if (isAr) "سؤال فهم" else "Comprehension"
        InBoardQuestionType.APPLICATION -> if (isAr) "سؤال تطبيق" else "Application"
        InBoardQuestionType.CONCEPT_LINK -> if (isAr) "ربط المفاهيم" else "Concept Link"
    }

    val effectiveOptions = when (question.type) {
        InBoardQuestionType.TRUE_FALSE -> question.options.ifEmpty {
            if (isAr) listOf("صحيح", "خطأ") else listOf("True", "False")
        }
        InBoardQuestionType.MCQ -> question.options
        else -> emptyList()
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        border = BorderStroke(
            width = if (question.isSubmitted) 1.5.dp else 1.dp,
            color = when {
                question.isSubmitted && question.isCorrect == true -> SuccessGreen
                question.isSubmitted && question.isCorrect == false -> ErrorCoral
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("inboard_question_card_${question.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = typeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                if (question.isSubmitted && question.isCorrect != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (question.isCorrect) Icons.Rounded.CheckCircle else Icons.Rounded.Close,
                            contentDescription = null,
                            tint = if (question.isCorrect) SuccessGreen else ErrorCoral,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (question.isCorrect) (if (isAr) "صحيحة" else "Correct")
                            else (if (isAr) "تحتاج مراجعة" else "Needs review"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (question.isCorrect) SuccessGreen else ErrorCoral
                        )
                    }
                }
            }

            Text(
                text = question.prompt,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )

            // Answer input (options or text field)
            if (effectiveOptions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    effectiveOptions.forEachIndexed { idx, opt ->
                        val selected = draftAnswer.equals(opt, ignoreCase = true)
                        Surface(
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !question.isSubmitted && !isEvaluating) {
                                    draftAnswer = opt
                                }
                                .testTag("inboard_q_option_${question.id}_$idx")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = if (!question.isSubmitted && !isEvaluating) {
                                        { draftAnswer = opt }
                                    } else null
                                )
                                Text(
                                    text = opt,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = draftAnswer,
                    onValueChange = { if (!question.isSubmitted) draftAnswer = it },
                    enabled = !question.isSubmitted && !isEvaluating,
                    label = {
                        Text(if (isAr) "اكتب إجابتك هنا..." else "Write your answer here...")
                    },
                    minLines = if (question.type == InBoardQuestionType.FILL_BLANK) 1 else 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("inboard_q_input_${question.id}")
                )
            }

            // Hint banner
            AnimatedVisibility(visible = question.hintRevealed && question.hint.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Rounded.Lightbulb,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = question.hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }

            // Action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!question.isSubmitted) {
                    if (question.hint.isNotBlank() && !question.hintRevealed) {
                        OutlinedButton(
                            onClick = onRevealHint,
                            modifier = Modifier.testTag("inboard_q_hint_${question.id}")
                        ) {
                            Icon(Icons.Rounded.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isAr) "تلميح" else "Hint")
                        }
                    }
                    Button(
                        onClick = { onSubmitAnswer(draftAnswer) },
                        enabled = draftAnswer.isNotBlank() && !isEvaluating,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("inboard_q_submit_${question.id}")
                    ) {
                        if (isEvaluating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (isAr) "الأستاذ يقيّم إجابتك..." else "Professor evaluating...")
                        } else {
                            Text(if (isAr) "تحقق من الإجابة" else "Check Answer")
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = onRetry,
                        modifier = Modifier.testTag("inboard_q_retry_${question.id}")
                    ) {
                        Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isAr) "إعادة المحاولة" else "Retry")
                    }
                    if (onReviewRelatedIdea != null && question.conceptIndex >= 0) {
                        FilledTonalButton(
                            onClick = { onReviewRelatedIdea(question.conceptIndex) },
                            modifier = Modifier.testTag("inboard_q_review_idea_${question.id}")
                        ) {
                            Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isAr) "راجع الفكرة #${question.conceptIndex + 1}" else "Review Idea #${question.conceptIndex + 1}")
                        }
                    }
                }
            }

            // Professor evaluation feedback box
            AnimatedVisibility(visible = question.isSubmitted && question.aiFeedback.isNotBlank()) {
                Surface(
                    color = if (question.isCorrect == true) SuccessGreen.copy(alpha = 0.12f)
                    else ErrorCoral.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (isAr) "تقييم الأستاذ:" else "Professor Feedback:",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (question.isCorrect == true) SuccessGreen else ErrorCoral
                        )
                        Text(
                            text = question.aiFeedback,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

/**
 * Full Multi-Question Configurable Quiz embedded right inside the Smartboard.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InBoardMultiQuizPane(
    quizState: MultiQuestionQuizState,
    plan: LessonPreparationPlan,
    evaluatingQuestionIds: Set<String>,
    language: AppLanguage,
    actions: ClassroomActions,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("inboard_multi_quiz_pane"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (quizState.questions.isEmpty()) {
            // Quiz Configurator
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                border = studioHairlineBorder(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Quiz, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (isAr) "إعداد اختبار تفاعلي متعدد الأسئلة" else "Configure Multi-Question Quiz",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    val currentDifficulty = ExamDifficulty.entries.firstOrNull {
                        it.name.equals(quizState.selectedDifficulty, ignoreCase = true)
                    } ?: ExamDifficulty.MEDIUM

                    // Question count chips
                    Text(
                        text = if (isAr) "عدد الأسئلة:" else "Number of Questions:",
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(3, 5, 7, 10).forEach { cnt ->
                            FilterChip(
                                selected = quizState.selectedQuestionCount == cnt,
                                onClick = {
                                    actions.onUpdateQuizConfig(cnt, currentDifficulty, quizState.selectedIdeaIndices.toList())
                                },
                                label = { Text(if (isAr) "$cnt أسئلة" else "$cnt Qs") },
                                modifier = Modifier.testTag("quiz_cfg_count_$cnt")
                            )
                        }
                    }

                    // Difficulty chips
                    Text(
                        text = if (isAr) "مستوى الصعوبة:" else "Difficulty Level:",
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExamDifficulty.entries.forEach { diff ->
                            val label = when (diff) {
                                ExamDifficulty.EASY -> if (isAr) "سهل" else "Easy"
                                ExamDifficulty.MEDIUM -> if (isAr) "متوسط" else "Medium"
                                ExamDifficulty.HARD -> if (isAr) "متقدم" else "Hard"
                            }
                            FilterChip(
                                selected = currentDifficulty == diff,
                                onClick = {
                                    actions.onUpdateQuizConfig(quizState.selectedQuestionCount, diff, quizState.selectedIdeaIndices.toList())
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("quiz_cfg_diff_${diff.name.lowercase()}")
                            )
                        }
                    }

                    // Ideas filter
                    if (plan.mainIdeas.isNotEmpty()) {
                        Text(
                            text = if (isAr) "الأفكار المشمولة (اتركه فارغاً ليشمل كل الدرس):" else "Covered Ideas (leave empty for full lesson):",
                            style = MaterialTheme.typography.labelLarge
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            plan.mainIdeas.forEach { idea ->
                                val selected = idea.ideaIndex in quizState.selectedIdeaIndices
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        val next = if (selected) {
                                            quizState.selectedIdeaIndices - idea.ideaIndex
                                        } else {
                                            quizState.selectedIdeaIndices + idea.ideaIndex
                                        }
                                        actions.onUpdateQuizConfig(quizState.selectedQuestionCount, currentDifficulty, next.toList())
                                    },
                                    label = { Text("${idea.ideaIndex + 1}. ${idea.title.take(24)}") }
                                )
                            }
                        }
                    }

                    if (!quizState.errorMessage.isNullOrBlank()) {
                        Text(
                            text = quizState.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = ErrorCoral
                        )
                    }

                    Button(
                        onClick = { actions.onGenerateMultiQuiz() },
                        enabled = !quizState.isGenerating,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("generate_inboard_quiz_button")
                    ) {
                        if (quizState.isGenerating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (isAr) "جاري إعداد أسئلة الاختبار من المادة..." else "Generating grounded quiz questions...")
                        } else {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (isAr) "بدء الاختبار الآن" else "Start Interactive Quiz")
                        }
                    }
                }
            }
        } else if (quizState.isCompleted) {
            // Detailed Quiz Result Summary & Weak Topics Review
            val total = quizState.questions.size.coerceAtLeast(1)
            val correct = quizState.correctCount
            val pct = (correct * 100) / total
            val weakIdeaIndices: List<Int> = quizState.questions
                .filter { it.isCorrect != true && it.conceptIndex >= 0 }
                .map { it.conceptIndex }
                .distinct()

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                border = studioHairlineBorder(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("inboard_quiz_result_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (isAr) "نتيجة الاختبار: $correct / $total ($pct%)" else "Quiz Score: $correct / $total ($pct%)",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (pct >= 70) SuccessGreen else MaterialTheme.colorScheme.primary
                    )
                    LinearProgressIndicator(
                        progress = { pct / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )

                    if (weakIdeaIndices.isNotEmpty()) {
                        Text(
                            text = if (isAr) "نقاط يُنصح بمراجعتها على السبورة:" else "Concepts recommended to review:",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            weakIdeaIndices.forEach { ideaIdx ->
                                val ideaTitle = plan.mainIdeas.firstOrNull { it.ideaIndex == ideaIdx }?.title
                                    ?: (if (isAr) "الفكرة ${ideaIdx + 1}" else "Idea ${ideaIdx + 1}")
                                AssistChip(
                                    onClick = { actions.onJumpToOutlineIdea(ideaIdx) },
                                    leadingIcon = { Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    label = { Text(if (isAr) "راجع: $ideaTitle" else "Review: $ideaTitle") },
                                    modifier = Modifier.testTag("quiz_weak_idea_$ideaIdx")
                                )
                            }
                        }
                    } else {
                        Text(
                            text = if (isAr) "أداء رائع! أتقنت جميع الأفكار المختبرة." else "Outstanding mastery across all tested ideas!",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SuccessGreen,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    HorizontalDivider()

                    // Review each question explanation briefly
                    quizState.questions.forEachIndexed { idx, q ->
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(10.dp),
                            border = studioHairlineBorder(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "${idx + 1}. ${q.prompt}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (isAr) "الإجابة الصحيحة: ${q.correctAnswer}" else "Correct: ${q.correctAnswer}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SuccessGreen
                                )
                                if (q.aiFeedback.isNotBlank()) {
                                    Text(
                                        text = q.aiFeedback,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { actions.onResetMultiQuiz() },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reset_inboard_quiz_button")
                        ) {
                            Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isAr) "إنشاء اختبار جديد" else "New Quiz")
                        }
                    }
                }
            }
        } else {
            // Active Step-by-Step Quiz
            val idx = quizState.currentIndex.coerceIn(0, quizState.questions.lastIndex)
            val currentQ = quizState.questions[idx]

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isAr) "السؤال ${idx + 1} من ${quizState.questions.size}" else "Question ${idx + 1} of ${quizState.questions.size}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isAr) "تمت الإجابة: ${quizState.answeredCount}/${quizState.questions.size}" else "Answered: ${quizState.answeredCount}/${quizState.questions.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            LinearProgressIndicator(
                progress = { (idx + 1f) / quizState.questions.size.coerceAtLeast(1) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp))
            )

            InBoardQuestionCard(
                question = currentQ,
                isEvaluating = currentQ.id in evaluatingQuestionIds,
                language = language,
                onSubmitAnswer = { ans -> actions.onSubmitQuizAnswer(currentQ.id, ans) },
                onRevealHint = { actions.onRevealQuizHint(currentQ.id) },
                onRetry = {},
                onReviewRelatedIdea = { ideaIdx -> actions.onJumpToOutlineIdea(ideaIdx) }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OutlinedButton(
                    onClick = { actions.onSelectQuizQuestion(idx - 1) },
                    enabled = idx > 0,
                    modifier = Modifier.testTag("quiz_prev_q_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(if (isAr) "السابق" else "Previous")
                }

                if (idx < quizState.questions.lastIndex) {
                    Button(
                        onClick = { actions.onSelectQuizQuestion(idx + 1) },
                        modifier = Modifier.testTag("quiz_next_q_button")
                    ) {
                        Text(if (isAr) "التالي" else "Next")
                        Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                } else {
                    Button(
                        onClick = { actions.onFinishMultiQuiz() },
                        modifier = Modifier.testTag("quiz_finish_button")
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isAr) "إنهاء وعرض التقرير" else "Finish & Report")
                    }
                }
            }
        }
    }
}
