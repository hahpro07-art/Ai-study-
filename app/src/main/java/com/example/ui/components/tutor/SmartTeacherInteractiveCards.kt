package com.example.ui.components.tutor

import com.example.ui.components.KnowraAlert as AlertDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.remote.StudyFlashcard
import com.example.domain.assistant.InteractivePracticeQuestion
import com.example.domain.assistant.StructuredQaItem
import com.example.domain.study.RecallQuality
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder

/**
 * Interactive multiple-choice practice card rendered inline inside Smart Teacher responses.
 * Lets the student select an option, check their answer, and receive immediate right/wrong
 * feedback explaining why the answer is correct or incorrect.
 */
@Composable
fun InteractivePracticeMcqCard(
    question: InteractivePracticeQuestion,
    questionNumber: Int,
    isArabic: Boolean,
    onSaveAsFlashcard: ((StructuredQaItem) -> Unit)?,
    modifier: Modifier = Modifier
) {
    var selectedIdx by rememberSaveable(question.id) { mutableIntStateOf(-1) }
    var checked by rememberSaveable(question.id) { mutableStateOf(false) }

    val colors = MaterialTheme.scholarColors
    val isCorrect = checked && selectedIdx == question.correctOptionIndex
    val optionLetters = if (isArabic) listOf("أ", "ب", "ج", "د") else listOf("A", "B", "C", "D")

    Surface(
        shape = RoundedCornerShape(ScholarRadius.md),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = studioHairlineBorder(0.75f),
        modifier = modifier
            .fillMaxWidth()
            .testTag("smart_teacher_mcq_card_$questionNumber")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "${if (isArabic) "س$questionNumber" else "${com.example.core.uiLabel("Question")} $questionNumber"}: ${question.question}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            question.options.forEachIndexed { idx, optText ->
                val isSelected = selectedIdx == idx
                val isRightAnswer = idx == question.correctOptionIndex
                val bgColor = when {
                    checked && isRightAnswer -> colors.successContainer
                    checked && isSelected && !isRightAnswer -> MaterialTheme.colorScheme.errorContainer
                    isSelected -> MaterialTheme.colorScheme.secondaryContainer
                    else -> MaterialTheme.colorScheme.surface
                }
                val borderColor = when {
                    checked && isRightAnswer -> colors.success
                    checked && isSelected && !isRightAnswer -> MaterialTheme.colorScheme.error
                    isSelected -> MaterialTheme.colorScheme.secondary
                    else -> colors.hairlineBorder
                }
                val textColor = when {
                    checked && isRightAnswer -> colors.success
                    checked && isSelected && !isRightAnswer -> MaterialTheme.colorScheme.onErrorContainer
                    isSelected -> MaterialTheme.colorScheme.onSecondaryContainer
                    else -> MaterialTheme.colorScheme.onSurface
                }

                Surface(
                    shape = RoundedCornerShape(ScholarRadius.sm),
                    color = bgColor,
                    border = BorderStroke(1.dp, borderColor.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(ScholarRadius.sm))
                        .clickable(enabled = !checked) { selectedIdx = idx }
                        .testTag("mcq_${questionNumber}_option_$idx")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(ScholarRadius.xs))
                                .background(textColor.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = optionLetters.getOrElse(idx) { "${idx + 1}" },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = textColor
                            )
                        }
                        Text(
                            text = optText,
                            style = MaterialTheme.typography.bodySmall,
                            color = textColor,
                            modifier = Modifier.weight(1f)
                        )
                        if (checked && isRightAnswer) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = if (isArabic) "إجابة صحيحة" else com.example.core.uiLabel("Correct answer"),
                                tint = colors.success,
                                modifier = Modifier.size(18.dp)
                            )
                        } else if (checked && isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = if (isArabic) "إجابة غير صحيحة" else com.example.core.uiLabel("Incorrect answer"),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!checked) {
                    Button(
                        onClick = { checked = true },
                        enabled = selectedIdx >= 0,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("mcq_${questionNumber}_check_button")
                    ) {
                        Text(if (isArabic) "تحقق من الإجابة" else com.example.core.uiLabel("Check Answer"))
                    }
                } else {
                    TextButton(
                        onClick = {
                            selectedIdx = -1
                            checked = false
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(if (isArabic) "حاول مجدداً" else com.example.core.uiLabel("Try Again"))
                    }
                }

                if (onSaveAsFlashcard != null) TextButton(
                    onClick = {
                        val correctText = question.options.getOrElse(question.correctOptionIndex) { "" }
                        val answerBody = buildString {
                            append(correctText)
                            if (question.explanation.isNotBlank()) {
                                append("\n\n")
                                append(question.explanation)
                            }
                        }
                        onSaveAsFlashcard(
                            StructuredQaItem(
                                question = question.question,
                                answer = answerBody,
                                sourcePage = question.sourcePage,
                                sourceFileName = question.sourceFileName
                            )
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("mcq_${questionNumber}_save_flashcard_button")
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isArabic) "حفظ كبطاقة" else com.example.core.uiLabel("Save Card"))
                }
            }

            AnimatedVisibility(visible = checked) {
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.sm),
                    color = if (isCorrect) colors.successContainer else MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mcq_${questionNumber}_feedback_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = if (isCorrect) {
                                if (isArabic) "إجابة صحيحة!" else "${com.example.core.uiLabel("Correct")}!"
                            } else {
                                val correctLetter = optionLetters.getOrElse(question.correctOptionIndex) { "" }
                                if (isArabic) "غير صحيح — الإجابة الصحيحة هي ($correctLetter)." else "${com.example.core.uiLabel("Incorrect — the correct answer is")} ($correctLetter)."
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (isCorrect) colors.success else MaterialTheme.colorScheme.onErrorContainer
                        )
                        if (question.explanation.isNotBlank()) {
                            Text(
                                text = question.explanation,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isCorrect) colors.success else MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * In-place SM-2 spaced repetition flashcard review dialog hosted directly inside Smart Teacher.
 * Reuses the existing [Sm2Scheduler] and persists ratings via `onRateCard`.
 */
@Composable
fun SmartTeacherFlashcardReviewDialog(
    flashcards: List<StudyFlashcard>,
    isArabic: Boolean,
    onRateCard: (cardId: String, quality: RecallQuality) -> Unit,
    onDismiss: () -> Unit
) {
    val orderedDeck = remember(flashcards) {
        val unmastered = flashcards.filterNot { it.mastered }.sortedBy { it.reviewCount }
        val mastered = flashcards.filter { it.mastered }
        unmastered + mastered
    }
    var currentIndex by remember { mutableIntStateOf(0) }
    var reviewedCount by remember { mutableIntStateOf(0) }
    var showAnswer by remember(currentIndex) { mutableStateOf(false) }

    val total = orderedDeck.size
    val currentCard = orderedDeck.getOrNull(currentIndex)
    val masteredCount = remember(flashcards) { flashcards.count { it.mastered } }
    val progress = if (total > 0) (reviewedCount.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(ScholarRadius.xl),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Style,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = if (isArabic) "مراجعة البطاقات" else com.example.core.uiLabel("Flashcard Review"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = if (total > 0) "${(currentIndex + 1).coerceAtMost(total)}/$total" else "0/0",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("smart_teacher_flashcard_dialog"),
                verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
            ) {
                if (total == 0) {
                    Text(
                        text = if (isArabic) {
                            "لا توجد بطاقات مراجعة لهذه المادة بعد. اطلب من المعلّم الذكي إنشاء بطاقات لحفظها هنا."
                        } else {
                            "${com.example.core.uiLabel("No flashcards saved for this subject yet. Ask Smart Teacher to generate flashcards to save them here")}."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (currentCard == null) {
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.md),
                        color = MaterialTheme.scholarColors.successContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.scholarColors.success,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = if (isArabic) "أحسنت! أتممت جلسة المراجعة." else "${com.example.core.uiLabel("Nice work! Review session complete")}.",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.scholarColors.success,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = if (isArabic) {
                                    "المتقَنة: $masteredCount / $total"
                                } else {
                                    "${com.example.core.uiLabel("Mastered")}: $masteredCount / $total"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.scholarColors.success
                            )
                        }
                    }
                } else {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.secondary,
                        trackColor = MaterialTheme.scholarColors.hairlineBorder.copy(alpha = 0.4f)
                    )
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.md),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = studioHairlineBorder(0.75f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 148.dp)
                            .clip(RoundedCornerShape(ScholarRadius.md))
                            .clickable { showAnswer = !showAnswer }
                            .testTag("flashcard_review_surface")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (showAnswer) {
                                    if (isArabic) "الإجابة" else com.example.core.uiLabel("Answer")
                                } else {
                                    if (isArabic) "السؤال" else com.example.core.uiLabel("Question")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (showAnswer) currentCard.back else currentCard.front,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (showAnswer) FontWeight.Normal else FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            if (currentCard.citation.isNotBlank()) {
                                Text(
                                    text = currentCard.citation,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!showAnswer) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.TouchApp,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (isArabic) "اضغط لإظهار الإجابة" else com.example.core.uiLabel("Tap to reveal answer"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    if (showAnswer) {
                        HorizontalDivider(color = MaterialTheme.scholarColors.hairlineBorder.copy(alpha = 0.5f))
                        Text(
                            text = if (isArabic) "كيف كان تذكّرك؟" else "${com.example.core.uiLabel("How well did you recall it")}?",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                Triple(RecallQuality.AGAIN, if (isArabic) "إعادة" else com.example.core.uiLabel("Again"), MaterialTheme.colorScheme.error),
                                Triple(RecallQuality.HARD, if (isArabic) "صعب" else com.example.core.uiLabel("Hard"), MaterialTheme.scholarColors.warning),
                                Triple(RecallQuality.GOOD, if (isArabic) "جيد" else com.example.core.uiLabel("Good"), MaterialTheme.colorScheme.secondary),
                                Triple(RecallQuality.EASY, if (isArabic) "سهل" else com.example.core.uiLabel("Easy"), MaterialTheme.scholarColors.success)
                            ).forEach { (quality, label, tint) ->
                                OutlinedButton(
                                    onClick = {
                                        onRateCard(currentCard.id, quality)
                                        reviewedCount += 1
                                        currentIndex += 1
                                    },
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                    border = BorderStroke(1.dp, tint.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("flashcard_rate_${quality.name.lowercase()}")
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = tint,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (isArabic) "إغلاق" else com.example.core.uiLabel("Close"))
            }
        }
    )
}
