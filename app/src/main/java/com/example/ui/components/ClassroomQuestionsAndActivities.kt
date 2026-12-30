package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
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
                            text = if (isAr) "نشاط تعليمي سريع من الدرس" else com.example.core.uiLabel("Quick Grounded Lesson Activity"),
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
                            contentDescription = if (isAr) "النشاط السابق" else com.example.core.uiLabel("Previous activity")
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
                            contentDescription = if (isAr) "النشاط التالي" else com.example.core.uiLabel("Next activity")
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
                            val chosenOption = pickedOption
                            if (chosenOption != null) {
                                val right = chosenOption.trim().equals(expected.trim(), ignoreCase = true)
                                Text(
                                    text = if (right) {
                                        if (isAr) "إجابة صحيحة! أحسنت." else "${com.example.core.uiLabel("Correct! Well done")}."
                                    } else {
                                        if (isAr) "الإجابة الصحيحة: $expected" else "${com.example.core.uiLabel("Correct answer")}: $expected"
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
                                    if (revealed) (if (isAr) "إخفاء الترتيب الصحيح" else com.example.core.uiLabel("Hide correct order"))
                                    else (if (isAr) "عرض الترتيب الصحيح" else com.example.core.uiLabel("Show correct order"))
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
                                    if (revealed) (if (isAr) "إخفاء الإجابة" else com.example.core.uiLabel("Hide answer"))
                                    else (if (isAr) "اقلب البطاقة / أظهر الإجابة" else com.example.core.uiLabel("Flip card / Reveal answer"))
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
        InBoardQuestionType.MCQ -> if (isAr) "اختيار من متعدد" else com.example.core.uiLabel("Multiple Choice")
        InBoardQuestionType.TRUE_FALSE -> if (isAr) "صح / خطأ" else com.example.core.uiLabel("True / False")
        InBoardQuestionType.FILL_BLANK -> if (isAr) "أكمل الفراغ" else com.example.core.uiLabel("Fill in the Blank")
        InBoardQuestionType.SHORT_ANSWER -> if (isAr) "إجابة قصيرة" else com.example.core.uiLabel("Short Answer")
        InBoardQuestionType.COMPREHENSION -> if (isAr) "سؤال فهم" else com.example.core.uiLabel("Comprehension")
        InBoardQuestionType.APPLICATION -> if (isAr) "سؤال تطبيق" else com.example.core.uiLabel("Application")
        InBoardQuestionType.CONCEPT_LINK -> if (isAr) "ربط المفاهيم" else com.example.core.uiLabel("Concept Link")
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
                            text = if (question.isCorrect) (if (isAr) "صحيحة" else com.example.core.uiLabel("Correct"))
                            else (if (isAr) "تحتاج مراجعة" else com.example.core.uiLabel("Needs review")),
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
                        Text(if (isAr) "اكتب إجابتك هنا..." else "${com.example.core.uiLabel("Write your answer here")}...")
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
                            Text(if (isAr) "تلميح" else com.example.core.uiLabel("Hint"))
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
                            Text(if (isAr) "الأستاذ يقيّم إجابتك..." else "${com.example.core.uiLabel("Professor evaluating")}...")
                        } else {
                            Text(if (isAr) "تحقق من الإجابة" else com.example.core.uiLabel("Check Answer"))
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = onRetry,
                        modifier = Modifier.testTag("inboard_q_retry_${question.id}")
                    ) {
                        Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isAr) "إعادة المحاولة" else com.example.core.uiLabel("Retry"))
                    }
                    if (onReviewRelatedIdea != null && question.conceptIndex >= 0) {
                        FilledTonalButton(
                            onClick = { onReviewRelatedIdea(question.conceptIndex) },
                            modifier = Modifier.testTag("inboard_q_review_idea_${question.id}")
                        ) {
                            Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isAr) "راجع الفكرة #${question.conceptIndex + 1}" else "${com.example.core.uiLabel("Review Idea")} #${question.conceptIndex + 1}")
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
                            text = if (isAr) "تقييم الأستاذ:" else "${com.example.core.uiLabel("Professor Feedback")}:",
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
 * Strict Multiple-Choice (MCQ ONLY) Question Card for Official Multi-Question Quizzes:
 * - ZERO text inputs, ZERO fill-in-the-blank, ZERO open-ended fields.
 * - Single-choice tap selection + explicit "تأكيد الإجابة" (Confirm Answer) button.
 * - Immediate color-coded feedback + explanation reveal after confirmation.
 */
@Composable
private fun StrictMcqQuizQuestionCard(
    question: InBoardQuestion,
    questionNumber: Int,
    pendingOption: String,
    isEvaluating: Boolean,
    language: AppLanguage,
    onSelectOption: (String) -> Unit,
    onConfirmAnswer: (String) -> Unit,
    onRevealHint: () -> Unit,
    onReviewRelatedIdea: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val optionLetters = if (isAr) listOf("أ", "ب", "ج", "د", "هـ") else listOf("A", "B", "C", "D", "E")
    val activeSelection = if (question.isSubmitted) question.studentAnswer else pendingOption

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(
            width = if (question.isSubmitted) 1.6.dp else 1.dp,
            color = when {
                question.isSubmitted && question.isCorrect == true -> SuccessGreen
                question.isSubmitted && question.isCorrect == false -> ErrorCoral
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("strict_mcq_card_${question.id}")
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
                        text = if (isAr) "سؤال #$questionNumber • اختيار من متعدد (MCQ)" else "Q#$questionNumber • ${com.example.core.uiLabel("Multiple Choice (MCQ")})",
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
                            text = if (question.isCorrect) (if (isAr) "إجابة صحيحة" else com.example.core.uiLabel("Correct"))
                            else (if (isAr) "إجابة خاطئة" else com.example.core.uiLabel("Incorrect")),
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

            // Strict MCQ Options ONLY (zero OutlinedTextField!)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                question.options.forEachIndexed { idx, opt ->
                    val isSelected = activeSelection.equals(opt, ignoreCase = true)
                    val isCorrectOption = opt.trim().equals(question.correctAnswer.trim(), ignoreCase = true)
                    val bgColor = when {
                        question.isSubmitted && isCorrectOption -> SuccessGreen.copy(alpha = 0.16f)
                        question.isSubmitted && isSelected && !isCorrectOption -> ErrorCoral.copy(alpha = 0.16f)
                        isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        else -> MaterialTheme.colorScheme.surfaceContainerLow
                    }
                    val borderColor = when {
                        question.isSubmitted && isCorrectOption -> SuccessGreen
                        question.isSubmitted && isSelected && !isCorrectOption -> ErrorCoral
                        isSelected -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.outlineVariant
                    }
                    val badgeLetter = optionLetters.getOrElse(idx) { "${idx + 1}" }

                    Surface(
                        color = bgColor,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            width = if (isSelected || (question.isSubmitted && isCorrectOption)) 1.6.dp else 1.dp,
                            color = borderColor
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable(enabled = !question.isSubmitted && !isEvaluating) {
                                onSelectOption(opt)
                            }
                            .testTag("mcq_option_${question.id}_$idx")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = if (!question.isSubmitted && !isEvaluating) {
                                    { onSelectOption(opt) }
                                } else null
                            )
                            Surface(
                                color = borderColor.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = badgeLetter,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = borderColor,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = opt,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            if (question.isSubmitted && isCorrectOption) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = SuccessGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else if (question.isSubmitted && isSelected && !isCorrectOption) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = null,
                                    tint = ErrorCoral,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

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

            if (!question.isSubmitted) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (question.hint.isNotBlank() && !question.hintRevealed) {
                        OutlinedButton(
                            onClick = onRevealHint,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("mcq_hint_${question.id}")
                        ) {
                            Icon(Icons.Rounded.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isAr) "تلميح" else com.example.core.uiLabel("Hint"))
                        }
                    }
                    Button(
                        onClick = { onConfirmAnswer(pendingOption) },
                        enabled = pendingOption.isNotBlank() && !isEvaluating,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("mcq_confirm_answer_${question.id}")
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isAr) "تأكيد الإجابة" else com.example.core.uiLabel("Confirm Answer"), fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                // Explanation revealed right after confirmation
                val explanationBody = question.aiFeedback.ifBlank { question.explanation }
                if (explanationBody.isNotBlank()) {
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
                                text = if (isAr) "تفسير الإجابة:" else "${com.example.core.uiLabel("Answer Explanation")}:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (question.isCorrect == true) SuccessGreen else ErrorCoral
                            )
                            Text(
                                text = explanationBody,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
                if (onReviewRelatedIdea != null && question.conceptIndex >= 0) {
                    FilledTonalButton(
                        onClick = { onReviewRelatedIdea(question.conceptIndex) },
                        modifier = Modifier.testTag("mcq_review_idea_${question.id}")
                    ) {
                        Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isAr) "راجع الفكرة #${question.conceptIndex + 1} على السبورة" else "${com.example.core.uiLabel("Review Idea")} #${question.conceptIndex + 1}")
                    }
                }
            }
        }
    }
}

/**
 * Official Multi-Question Configurable Quiz embedded right inside the Smartboard.
 * Strictly 100% Multiple Choice (MCQ ONLY) with 5/10/15/20 questions, question navigator pills,
 * explicit Confirm Answer flow, full explanation report, and 1-tap Retest Weak Ideas!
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
            // Strict MCQ Quiz Configurator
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
                        Column {
                            Text(
                                text = if (isAr) "اختبار متعدد الأسئلة (اختيار من متعدد فقط - MCQ)" else "${com.example.core.uiLabel("Multi-Question Quiz (Strict MCQ Only")})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isAr) "4 خيارات واضحة لكل سؤال • إجابة واحدة صحيحة • تصحيح فوري وشرح مفصّل"
                                else com.example.core.uiLabel("4 clear options per question • 1 exact answer • instant grading & explanations"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    val currentDifficulty = ExamDifficulty.entries.firstOrNull {
                        it.name.equals(quizState.selectedDifficulty, ignoreCase = true)
                    } ?: ExamDifficulty.MEDIUM

                    // Question count chips (supports 10+ questions cleanly!)
                    Text(
                        text = if (isAr) "عدد أسئلة الاختبار:" else "${com.example.core.uiLabel("Number of MCQ Questions")}:",
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 15, 20).forEach { cnt ->
                            FilterChip(
                                selected = quizState.selectedQuestionCount == cnt,
                                onClick = {
                                    actions.onUpdateQuizConfig(cnt, currentDifficulty, quizState.selectedIdeaIndices.toList())
                                },
                                label = { Text(if (isAr) "$cnt أسئلة" else "$cnt ${com.example.core.uiLabel("Qs")}") },
                                modifier = Modifier.testTag("quiz_cfg_count_$cnt")
                            )
                        }
                    }

                    // Difficulty chips
                    Text(
                        text = if (isAr) "مستوى الصعوبة:" else "${com.example.core.uiLabel("Difficulty Level")}:",
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExamDifficulty.entries.forEach { diff ->
                            val label = when (diff) {
                                ExamDifficulty.EASY -> if (isAr) "سهل" else com.example.core.uiLabel("Easy")
                                ExamDifficulty.MEDIUM -> if (isAr) "متوسط" else com.example.core.uiLabel("Medium")
                                ExamDifficulty.HARD -> if (isAr) "متقدم" else com.example.core.uiLabel("Hard")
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
                            text = if (isAr) "نطاق الأفكار المشمولة (اتركه فارغاً ليشمل كل الدرس):" else "${com.example.core.uiLabel("Covered Ideas (leave empty for full lesson")}):",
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
                            .heightIn(min = 48.dp)
                            .testTag("generate_inboard_quiz_button")
                    ) {
                        if (quizState.isGenerating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (isAr) "جاري توليد ${quizState.selectedQuestionCount} سؤال MCQ من المادة..." else "${com.example.core.uiLabel("Generating")} ${quizState.selectedQuestionCount} ${com.example.core.uiLabel("grounded MCQs")}...")
                        } else {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (isAr) "بدء اختبار الاختيار من متعدد (${quizState.selectedQuestionCount} أسئلة)" else "${com.example.core.uiLabel("Start MCQ Quiz")} (${quizState.selectedQuestionCount} ${com.example.core.uiLabel("Qs")})")
                        }
                    }
                }
            }
        } else if (quizState.isCompleted) {
            // Detailed Quiz Result Summary, Weak Topics & Retest Weak Ideas CTA
            val total = quizState.questions.size.coerceAtLeast(1)
            val correct = quizState.correctCount
            val pct = (correct * 100) / total
            val weakIdeaIndices: List<Int> = quizState.weakIdeaIndices.ifEmpty {
                quizState.questions
                    .filter { it.isCorrect != true && it.conceptIndex >= 0 }
                    .map { it.conceptIndex }
                    .distinct()
            }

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
                        text = if (isAr) "النتيجة النهائية: $correct / $total ($pct%)" else "${com.example.core.uiLabel("Final Score")}: $correct / $total ($pct%)",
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
                            text = if (isAr) "نقاط الضعف التي يُنصح بمراجعتها وإعادة اختبارها:" else "${com.example.core.uiLabel("Weak ideas to review & retest")}:",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            weakIdeaIndices.forEach { ideaIdx ->
                                val ideaTitle = plan.mainIdeas.firstOrNull { it.ideaIndex == ideaIdx }?.title
                                    ?: (if (isAr) "الفكرة ${ideaIdx + 1}" else "${com.example.core.uiLabel("Idea")} ${ideaIdx + 1}")
                                AssistChip(
                                    onClick = { actions.onJumpToOutlineIdea(ideaIdx) },
                                    leadingIcon = { Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    label = { Text(if (isAr) "راجع: $ideaTitle" else "${com.example.core.uiLabel("Review")}: $ideaTitle") },
                                    modifier = Modifier.testTag("quiz_weak_idea_$ideaIdx")
                                )
                            }
                        }

                        Button(
                            onClick = { actions.onRetestWeakQuizIdeas() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("retest_weak_ideas_button")
                        ) {
                            Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isAr) "إعادة اختبار الأفكار التي أخطأت فيها" else com.example.core.uiLabel("Retest Weak Ideas"),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Text(
                            text = if (isAr) "أداء ممتاز! أتقنت جميع الأفكار المختبرة بدون أخطاء." else "${com.example.core.uiLabel("Outstanding mastery across all tested ideas")}!",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SuccessGreen,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    HorizontalDivider()

                    Text(
                        text = if (isAr) "مراجعة تفصيلية لجميع الأسئلة والتفسيرات:" else "${com.example.core.uiLabel("Detailed Review & Explanations")}:",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )

                    quizState.questions.forEachIndexed { idx, q ->
                        val ok = q.isCorrect == true
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (ok) SuccessGreen.copy(alpha = 0.4f) else ErrorCoral.copy(alpha = 0.4f)),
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
                                if (q.studentAnswer.isNotBlank()) {
                                    Text(
                                        text = if (isAr) "إجابتك: ${q.studentAnswer}" else "${com.example.core.uiLabel("Your answer")}: ${q.studentAnswer}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (ok) SuccessGreen else ErrorCoral
                                    )
                                }
                                Text(
                                    text = if (isAr) "الإجابة الصحيحة: ${q.correctAnswer}" else "${com.example.core.uiLabel("Correct answer")}: ${q.correctAnswer}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SuccessGreen,
                                    fontWeight = FontWeight.Bold
                                )
                                val exp = q.explanation.ifBlank { q.aiFeedback }
                                if (exp.isNotBlank()) {
                                    Text(
                                        text = exp,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { actions.onResetMultiQuiz() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("reset_inboard_quiz_button")
                    ) {
                        Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isAr) "إنشاء اختبار MCQ جديد" else com.example.core.uiLabel("Create New MCQ Quiz"))
                    }
                }
            }
        } else {
            // Active Step-by-Step Strict MCQ Quiz
            val idx = quizState.currentIndex.coerceIn(0, quizState.questions.lastIndex)
            val currentQ = quizState.questions[idx]
            val pendingForCurrent = quizState.pendingSelections[currentQ.id].orEmpty()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isAr) "السؤال ${idx + 1} من ${quizState.questions.size}" else "${com.example.core.uiLabel("Question")} ${idx + 1} ${com.example.core.uiLabel("of")} ${quizState.questions.size}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isAr) "تمت الإجابة: ${quizState.answeredCount} من ${quizState.questions.size}" else "${com.example.core.uiLabel("Answered")}: ${quizState.answeredCount}/${quizState.questions.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            LinearProgressIndicator(
                progress = { (quizState.answeredCount.toFloat() / quizState.questions.size.coerceAtLeast(1)).coerceIn(0.04f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp))
            )

            // Numbered Question Navigator Strip (instant jump across all 10-20 MCQ questions)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .testTag("quiz_question_navigator"),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quizState.questions.forEachIndexed { qIdx, q ->
                    val selectedNow = qIdx == idx
                    val dotLabel = when {
                        q.isSubmitted && q.isCorrect == true -> "${qIdx + 1} ✓"
                        q.isSubmitted && q.isCorrect == false -> "${qIdx + 1} ✗"
                        else -> "${qIdx + 1}"
                    }
                    FilterChip(
                        selected = selectedNow,
                        onClick = { actions.onSelectQuizQuestion(qIdx) },
                        label = { Text(dotLabel, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("quiz_nav_pill_$qIdx")
                    )
                }
            }

            StrictMcqQuizQuestionCard(
                question = currentQ,
                questionNumber = idx + 1,
                pendingOption = pendingForCurrent,
                isEvaluating = currentQ.id in evaluatingQuestionIds,
                language = language,
                onSelectOption = { opt -> actions.onSelectPendingQuizOption(currentQ.id, opt) },
                onConfirmAnswer = { ans -> actions.onSubmitQuizAnswer(currentQ.id, ans) },
                onRevealHint = { actions.onRevealQuizHint(currentQ.id) },
                onReviewRelatedIdea = { ideaIdx -> actions.onJumpToOutlineIdea(ideaIdx) }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OutlinedButton(
                    onClick = { actions.onSelectQuizQuestion(idx - 1) },
                    enabled = idx > 0,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("quiz_prev_q_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(if (isAr) "السابق" else com.example.core.uiLabel("Previous"))
                }

                if (idx < quizState.questions.lastIndex) {
                    Button(
                        onClick = { actions.onSelectQuizQuestion(idx + 1) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("quiz_next_q_button")
                    ) {
                        Text(if (isAr) "السؤال التالي" else com.example.core.uiLabel("Next Question"))
                        Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                } else {
                    Button(
                        onClick = { actions.onFinishMultiQuiz() },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("quiz_finish_button")
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isAr) "إنهاء وعرض التقرير" else com.example.core.uiLabel("Finish & Report"))
                    }
                }
            }
        }
    }
}
