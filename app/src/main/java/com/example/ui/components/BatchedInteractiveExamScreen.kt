package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.OutlinedFlag
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.exam.ExamQuestionSelectionType
import com.example.domain.exam.InteractiveExamSession
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder

/**
 * Comfortable single-question interactive exam viewport designed for large (e.g., 100-question)
 * exams with a numbered jump grid, flag toggle, auto-save status, coverage disclosure,
 * and post-submit review with source page links.
 */
@Composable
fun BatchedInteractiveExamScreen(
    session: InteractiveExamSession,
    isArabic: Boolean,
    onSelectAnswer: (questionIndex: Int, selected: Set<Int>) -> Unit,
    onToggleFlag: (questionIndex: Int) -> Unit,
    onNavigateToIndex: (Int) -> Unit,
    onSubmitExam: () -> Unit,
    onJumpToSource: (fileName: String, pageNumber: Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val questions = session.questions
    var showJumpGrid by remember { mutableStateOf(false) }
    var showSubmitConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(ScholarSpacing.md),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header: Exam Title, Progress & Jump Grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.blueprint.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (isArabic) {
                        "تمت الإجابة: ${session.answeredCount} / ${questions.size} • الهدف: ${session.blueprint.totalTargetQuestions}"
                    } else {
                        "Answered: ${session.answeredCount} / ${questions.size} • Target: ${session.blueprint.totalTargetQuestions}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(
                onClick = { showJumpGrid = true },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("exam_open_jump_grid")
            ) {
                Icon(Icons.Rounded.GridView, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isArabic) "الشبكة" else "Grid")
            }
        }

        if (questions.isNotEmpty()) {
            LinearProgressIndicator(
                progress = { (session.answeredCount.toFloat() / questions.size.coerceAtLeast(1)).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Explicit Coverage Shortage Warning (never pad silently with unsupported questions)
        if (!session.blueprint.coverageSufficient) {
            Surface(
                shape = RoundedCornerShape(ScholarRadius.md),
                color = MaterialTheme.scholarColors.warningContainer,
                border = BorderStroke(0.75.dp, MaterialTheme.scholarColors.warning.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.scholarColors.warning,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = session.blueprint.coverageWarning(isArabic),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.scholarColors.warning
                    )
                }
            }
        }

        // Result Summary Card once submitted
        if (session.isSubmitted && questions.isNotEmpty()) {
            val pct = ((session.scoreCorrect * 100f) / questions.size).toInt()
            Surface(
                shape = RoundedCornerShape(ScholarRadius.lg),
                color = MaterialTheme.scholarColors.successContainer,
                border = BorderStroke(0.75.dp, MaterialTheme.scholarColors.success.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.scholarColors.success
                        )
                        Text(
                            text = if (isArabic) {
                                "النتيجة: ${session.scoreCorrect} / ${questions.size} ($pct%)"
                            } else {
                                "Score: ${session.scoreCorrect} / ${questions.size} ($pct%)"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.scholarColors.success
                        )
                    }
                    if (session.weakTopicWrongCounts.isNotEmpty()) {
                        val weakText = session.weakTopicWrongCounts.entries
                            .sortedByDescending { it.value }
                            .take(4)
                            .joinToString(" • ") { "${it.key} (${it.value})" }
                        Text(
                            text = if (isArabic) "مواضيع تحتاج مراجعة: $weakText" else "Topics to review: $weakText",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        val currentQ = questions.getOrNull(session.currentIndex.coerceIn(0, (questions.size - 1).coerceAtLeast(0)))
        if (currentQ != null) {
            val selectedSet = session.selectedAnswersByIndex[currentQ.index].orEmpty()
            val isFlagged = currentQ.index in session.flaggedIndices

            Surface(
                shape = RoundedCornerShape(ScholarRadius.lg),
                color = MaterialTheme.colorScheme.surface,
                border = studioHairlineBorder(0.75f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.pill),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = if (isArabic) "سؤال ${currentQ.index} من ${questions.size}" else "Question ${currentQ.index} of ${questions.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        TextButton(
                            onClick = { onToggleFlag(currentQ.index) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("exam_flag_button")
                        ) {
                            Icon(
                                imageVector = if (isFlagged) Icons.Rounded.Flag else Icons.Rounded.OutlinedFlag,
                                contentDescription = null,
                                tint = if (isFlagged) MaterialTheme.scholarColors.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (isArabic) "تعليم" else "Flag")
                        }
                    }

                    Text(
                        text = currentQ.questionText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )

                    currentQ.options.forEachIndexed { optIdx, optionText ->
                        val isSelected = optIdx in selectedSet
                        val isCorrectOpt = optIdx in currentQ.correctOptionIndices
                        val borderColor = when {
                            session.isSubmitted && isCorrectOpt -> MaterialTheme.scholarColors.success
                            session.isSubmitted && isSelected && !isCorrectOpt -> MaterialTheme.colorScheme.error
                            isSelected -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.outlineVariant
                        }
                        Surface(
                            onClick = {
                                if (!session.isSubmitted) {
                                    val next = if (currentQ.selectionType == ExamQuestionSelectionType.MULTI_CHOICE) {
                                        selectedSet.toMutableSet().apply {
                                            if (!add(optIdx)) remove(optIdx)
                                        }
                                    } else {
                                        setOf(optIdx)
                                    }
                                    onSelectAnswer(currentQ.index, next)
                                }
                            },
                            shape = RoundedCornerShape(ScholarRadius.md),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, borderColor),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("exam_option_$optIdx")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (currentQ.selectionType == ExamQuestionSelectionType.MULTI_CHOICE) {
                                    Checkbox(checked = isSelected, onCheckedChange = null)
                                } else {
                                    RadioButton(selected = isSelected, onClick = null)
                                }
                                Text(
                                    text = optionText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    if (session.isSubmitted) {
                        Spacer(Modifier.height(4.dp))
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.md),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (isArabic) "التفسير" else "Explanation",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(currentQ.explanation, style = MaterialTheme.typography.bodySmall)
                                if (currentQ.sourcePageNumber != null && currentQ.sourceFileName.isNotBlank()) {
                                    TextButton(
                                        onClick = { onJumpToSource(currentQ.sourceFileName, currentQ.sourcePageNumber) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("${currentQ.sourceFileName} • p.${currentQ.sourcePageNumber}")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Navigation Footer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { onNavigateToIndex((session.currentIndex - 1).coerceAtLeast(0)) },
                    enabled = session.currentIndex > 0,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("exam_prev_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isArabic) "السابق" else "Prev")
                }

                if (session.currentIndex < questions.lastIndex) {
                    Button(
                        onClick = { onNavigateToIndex(session.currentIndex + 1) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("exam_next_button")
                    ) {
                        Text(if (isArabic) "التالي" else "Next")
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                } else if (!session.isSubmitted) {
                    Button(
                        onClick = { showSubmitConfirm = true },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("exam_submit_button")
                    ) {
                        Text(if (isArabic) "تسليم الامتحان" else "Submit Exam")
                    }
                } else {
                    Button(
                        onClick = onClose,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("exam_done_button")
                    ) {
                        Text(if (isArabic) "إنهاء" else "Done")
                    }
                }
            }
        }
    }

    if (showJumpGrid) {
        AlertDialog(
            onDismissRequest = { showJumpGrid = false },
            title = { Text(if (isArabic) "خريطة أسئلة الامتحان" else "Question Navigator") },
            text = {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    contentPadding = PaddingValues(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.heightIn(max = 360.dp)
                ) {
                    items(
                        items = questions.indices.toList(),
                        key = { i -> questions[i].index }
                    ) { i ->
                        val q = questions[i]
                        val answered = session.selectedAnswersByIndex[q.index].orEmpty().isNotEmpty()
                        val flagged = q.index in session.flaggedIndices
                        val bg = when {
                            i == session.currentIndex -> MaterialTheme.colorScheme.primary
                            session.isSubmitted && session.selectedAnswersByIndex[q.index] == q.correctOptionIndices -> MaterialTheme.scholarColors.successContainer
                            session.isSubmitted -> MaterialTheme.colorScheme.errorContainer
                            flagged -> MaterialTheme.scholarColors.warningContainer
                            answered -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                        val fg = if (i == session.currentIndex) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        Surface(
                            onClick = {
                                onNavigateToIndex(i)
                                showJumpGrid = false
                            },
                            shape = RoundedCornerShape(ScholarRadius.sm),
                            color = bg,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(4.dp)
                            ) {
                                Text(
                                    text = "${q.index}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = fg
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showJumpGrid = false }) {
                    Text(if (isArabic) "إغلاق" else "Close")
                }
            }
        )
    }

    if (showSubmitConfirm) {
        val unanswered = (questions.size - session.answeredCount).coerceAtLeast(0)
        AlertDialog(
            onDismissRequest = { showSubmitConfirm = false },
            title = { Text(if (isArabic) "تأكيد تسليم الامتحان" else "Submit Exam?") },
            text = {
                Text(
                    if (isArabic) {
                        if (unanswered > 0) "لديك $unanswered سؤال بدون إجابة. هل تريد التسليم وحساب النتيجة الآن؟"
                        else "هل تريد تسليم الامتحان وعرض النتيجة والتفسيرات والمراجع؟"
                    } else {
                        if (unanswered > 0) "You have $unanswered unanswered question(s). Submit and grade now?"
                        else "Submit your exam and view scores, explanations, and source links?"
                    }
                )
            },
            confirmButton = {
                Button(onClick = {
                    showSubmitConfirm = false
                    onSubmitExam()
                }) {
                    Text(if (isArabic) "تسليم" else "Submit")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSubmitConfirm = false }) {
                    Text(if (isArabic) "متابعة الحل" else "Keep Going")
                }
            }
        )
    }
}
