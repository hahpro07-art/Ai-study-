package com.example.ui.components

import com.example.ui.components.KnowraAlert as AlertDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.OutlinedFlag
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.exam.BatchedInteractiveExamEngine
import com.example.domain.exam.ExamGenerationStatus
import com.example.domain.exam.ExamQuestionSelectionType
import com.example.domain.exam.InteractiveExamQuestion
import com.example.domain.exam.InteractiveExamSession
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder

/**
 * Multi-question interactive exam viewport displaying a practical group of 5 questions per page
 * with clear answer separation, preserved progress, jump-grid navigation, coverage warnings,
 * and a detailed results/review view with verified source page links only.
 */
@OptIn(ExperimentalLayoutApi::class)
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
    modifier: Modifier = Modifier,
    questionsPerPage: Int = BatchedInteractiveExamEngine.QUESTIONS_PER_PAGE
) {
    val questions = session.questions
    val totalPages = remember(questions.size, questionsPerPage) {
        BatchedInteractiveExamEngine.pageCount(questions.size, questionsPerPage)
    }
    val currentPage = remember(session.currentIndex, totalPages, questionsPerPage) {
        if (totalPages <= 0) 0
        else BatchedInteractiveExamEngine.pageForQuestionIndex(session.currentIndex, questionsPerPage)
            .coerceIn(0, totalPages - 1)
    }
    val pageQuestions = remember(questions, currentPage, questionsPerPage) {
        BatchedInteractiveExamEngine.questionsForPage(questions, currentPage, questionsPerPage)
    }

    var showJumpGrid by remember { mutableStateOf(false) }
    var showSubmitConfirm by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    LaunchedEffect(currentPage) {
        scrollState.scrollTo(0)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(scrollState)
            .padding(ScholarSpacing.md)
            .testTag("batched_exam_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header: Exam Title, Source Scope, Progress & Jump Grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = session.blueprint.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        if (session.blueprint.sourceScopeLabel.isNotBlank()) {
                            append(session.blueprint.sourceScopeLabel)
                            append(" • ")
                        }
                        append(
                            if (isArabic) {
                                "مجاب: ${session.answeredCount}/${questions.size} • الهدف: ${session.blueprint.totalTargetQuestions}"
                            } else {
                                "${com.example.core.uiLabel("Answered")}: ${session.answeredCount}/${questions.size} • ${com.example.core.uiLabel("Target")}: ${session.blueprint.totalTargetQuestions}"
                            }
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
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
                Text(if (isArabic) "الشبكة" else com.example.core.uiLabel("Grid"))
            }
        }

        if (questions.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val firstNum = pageQuestions.firstOrNull()?.index ?: 0
                val lastNum = pageQuestions.lastOrNull()?.index ?: 0
                Text(
                    text = if (isArabic) {
                        "صفحة ${currentPage + 1} من $totalPages (أسئلة $firstNum–$lastNum)"
                    } else {
                        "${com.example.core.uiLabel("Page")} ${currentPage + 1} ${com.example.core.uiLabel("of")} $totalPages (${com.example.core.uiLabel("Questions")} $firstNum–$lastNum)"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("exam_page_indicator")
                )
                val pct = ((session.answeredCount * 100f) / questions.size.coerceAtLeast(1)).toInt()
                Text(
                    text = "$pct%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LinearProgressIndicator(
                progress = { (session.answeredCount.toFloat() / questions.size.coerceAtLeast(1)).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Explicit Coverage Shortage Warning
        if (!session.blueprint.coverageSufficient && !session.isGenerationComplete && session.blueprint.parsedGenerationStatus == ExamGenerationStatus.IDLE) {
            Surface(
                shape = RoundedCornerShape(ScholarRadius.md),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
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
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = com.example.core.studyProgressCopy(if (isArabic) com.example.core.AppLanguage.AR else com.example.core.UiLocaleState.current).examAdvisory,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Result Summary Card once submitted
        if (session.isSubmitted && questions.isNotEmpty()) {
            val pct = ((session.scoreCorrect * 100f) / questions.size).toInt()
            val incorrect = (questions.size - session.scoreCorrect).coerceAtLeast(0)
            Surface(
                shape = RoundedCornerShape(ScholarRadius.lg),
                color = MaterialTheme.scholarColors.successContainer,
                border = BorderStroke(0.75.dp, MaterialTheme.scholarColors.success.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("exam_results_summary")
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
                                "${com.example.core.uiLabel("Score")}: ${session.scoreCorrect} / ${questions.size} ($pct%)"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.scholarColors.success
                        )
                    }
                    Text(
                        text = if (isArabic) {
                            "صحيح: ${session.scoreCorrect} • خطأ/بدون إجابة: $incorrect"
                        } else {
                            "${com.example.core.uiLabel("Correct")}: ${session.scoreCorrect} • ${com.example.core.uiLabel("Incorrect/Unanswered")}: $incorrect"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (session.weakTopicWrongCounts.isNotEmpty()) {
                        val weakText = session.weakTopicWrongCounts.entries
                            .sortedByDescending { it.value }
                            .take(4)
                            .joinToString(" • ") { "${it.key} (${it.value})" }
                        Text(
                            text = if (isArabic) "مواضيع تحتاج مراجعة: $weakText" else "${com.example.core.uiLabel("Topics to review")}: $weakText",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Empty state
        if (pageQuestions.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(ScholarRadius.md),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = studioHairlineBorder(0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isArabic) {
                        "لا توجد أسئلة جاهزة للعرض في هذا الامتحان بعد."
                    } else {
                        "${com.example.core.uiLabel("No questions are ready to display in this exam yet")}."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(ScholarSpacing.md)
                )
            }
        } else {
            // Render all questions in the current page group (default 5 together)
            pageQuestions.forEach { q ->
                val selectedSet = session.selectedAnswersByIndex[q.index].orEmpty()
                val isFlagged = q.index in session.flaggedIndices
                ExamQuestionCard(
                    question = q,
                    totalQuestions = questions.size,
                    selectedIndices = selectedSet,
                    isFlagged = isFlagged,
                    isSubmitted = session.isSubmitted,
                    isArabic = isArabic,
                    onSelectOption = { optIdx ->
                        if (!session.isSubmitted) {
                            val next = if (q.selectionType == ExamQuestionSelectionType.MULTI_CHOICE) {
                                selectedSet.toMutableSet().apply { if (!add(optIdx)) remove(optIdx) }
                            } else {
                                setOf(optIdx)
                            }
                            onSelectAnswer(q.index, next)
                        }
                    },
                    onToggleFlag = { onToggleFlag(q.index) },
                    onJumpToSource = onJumpToSource
                )
            }

            // Page Group Navigation Footer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        val prevPage = (currentPage - 1).coerceAtLeast(0)
                        onNavigateToIndex(prevPage * questionsPerPage)
                    },
                    enabled = currentPage > 0,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("exam_prev_page_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isArabic) "السابق" else com.example.core.uiLabel("Previous"))
                }

                if (currentPage < totalPages - 1) {
                    Button(
                        onClick = {
                            val nextPage = (currentPage + 1).coerceAtMost(totalPages - 1)
                            onNavigateToIndex(nextPage * questionsPerPage)
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("exam_next_page_button")
                    ) {
                        Text(if (isArabic) "المجموعة التالية" else com.example.core.uiLabel("Next Group"))
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                } else if (!session.isSubmitted) {
                    Button(
                        onClick = { showSubmitConfirm = true },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("exam_submit_button")
                    ) {
                        Text(if (isArabic) "تسليم الامتحان" else com.example.core.uiLabel("Submit Exam"))
                    }
                } else {
                    Button(
                        onClick = onClose,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("exam_done_button")
                    ) {
                        Text(if (isArabic) "إنهاء" else com.example.core.uiLabel("Done"))
                    }
                }
            }
        }
    }

    if (showJumpGrid) {
        AlertDialog(
            onDismissRequest = { showJumpGrid = false },
            title = { Text(if (isArabic) "خريطة أسئلة الامتحان" else com.example.core.uiLabel("Question Navigator")) },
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
                        val inCurrentPage = BatchedInteractiveExamEngine.pageForQuestionIndex(i, questionsPerPage) == currentPage
                        val bg = when {
                            session.isSubmitted && session.selectedAnswersByIndex[q.index] == q.correctOptionIndices -> MaterialTheme.scholarColors.successContainer
                            session.isSubmitted -> MaterialTheme.colorScheme.errorContainer
                            flagged -> MaterialTheme.scholarColors.warningContainer
                            answered -> MaterialTheme.colorScheme.primaryContainer
                            inCurrentPage -> MaterialTheme.colorScheme.secondaryContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                        val border = if (inCurrentPage) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null
                        Surface(
                            onClick = {
                                onNavigateToIndex(i)
                                showJumpGrid = false
                            },
                            shape = RoundedCornerShape(ScholarRadius.sm),
                            color = bg,
                            border = border,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("exam_grid_q_${q.index}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(4.dp)
                            ) {
                                Text(
                                    text = "${q.index}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showJumpGrid = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (isArabic) "إغلاق" else com.example.core.uiLabel("Close"))
                }
            }
        )
    }

    if (showSubmitConfirm) {
        val unanswered = (questions.size - session.answeredCount).coerceAtLeast(0)
        AlertDialog(
            onDismissRequest = { showSubmitConfirm = false },
            title = { Text(if (isArabic) "تأكيد تسليم الامتحان" else "${com.example.core.uiLabel("Submit Exam")}?") },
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
                Button(
                    onClick = {
                        showSubmitConfirm = false
                        onSubmitExam()
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("exam_submit_confirm_button")
                ) {
                    Text(if (isArabic) "تسليم" else com.example.core.uiLabel("Submit"))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSubmitConfirm = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (isArabic) "متابعة الحل" else com.example.core.uiLabel("Keep Going"))
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExamQuestionCard(
    question: InteractiveExamQuestion,
    totalQuestions: Int,
    selectedIndices: Set<Int>,
    isFlagged: Boolean,
    isSubmitted: Boolean,
    isArabic: Boolean,
    onSelectOption: (Int) -> Unit,
    onToggleFlag: () -> Unit,
    onJumpToSource: (fileName: String, pageNumber: Int) -> Unit
) {
    val colors = MaterialTheme.scholarColors
    val isQuestionCorrect = isSubmitted && selectedIndices == question.correctOptionIndices
    val cardBorderColor = when {
        isSubmitted && isQuestionCorrect -> colors.success.copy(alpha = 0.5f)
        isSubmitted && !isQuestionCorrect -> MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
        else -> colors.hairlineBorder.copy(alpha = 0.75f)
    }

    val typeBadgeLabel = when {
        question.questionType.equals("TRUE_FALSE", ignoreCase = true) -> if (isArabic) "صح / خطأ" else com.example.core.uiLabel("True / False")
        question.selectionType == ExamQuestionSelectionType.MULTI_CHOICE -> if (isArabic) "اختيار متعدد" else com.example.core.uiLabel("Multi-Select")
        else -> if (isArabic) "اختيار من متعدد" else com.example.core.stringsFor(com.example.core.UiLocaleState.current).multipleChoice
    }

    Surface(
        shape = RoundedCornerShape(ScholarRadius.lg),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.9.dp, cardBorderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("exam_question_card_${question.index}")
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.pill),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = if (isArabic) "س${question.index}/$totalQuestions" else "${com.example.core.uiLabel("Question")} ${question.index}/$totalQuestions",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.pill),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = typeBadgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    if (isSubmitted) {
                        Icon(
                            imageVector = if (isQuestionCorrect) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            contentDescription = if (isQuestionCorrect) {
                                if (isArabic) "صحيح" else com.example.core.uiLabel("Correct")
                            } else {
                                if (isArabic) "خطأ" else com.example.core.uiLabel("Incorrect")
                            },
                            tint = if (isQuestionCorrect) colors.success else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                TextButton(
                    onClick = onToggleFlag,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("exam_flag_button_${question.index}")
                ) {
                    Icon(
                        imageVector = if (isFlagged) Icons.Rounded.Flag else Icons.Rounded.OutlinedFlag,
                        contentDescription = if (isArabic) "تعليم للمراجعة" else com.example.core.uiLabel("Flag for review"),
                        tint = if (isFlagged) colors.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (isArabic) "تعليم" else com.example.core.uiLabel("Flag"))
                }
            }

            Text(
                text = question.questionText,
                style = MaterialTheme.typography.titleMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content),
                modifier = Modifier.fillMaxWidth(),
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                question.options.forEachIndexed { optIdx, optionText ->
                    val isSelected = optIdx in selectedIndices
                    val isCorrectOpt = optIdx in question.correctOptionIndices
                    val borderColor = when {
                        isSubmitted && isCorrectOpt -> colors.success
                        isSubmitted && isSelected && !isCorrectOpt -> MaterialTheme.colorScheme.error
                        isSelected -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.outlineVariant
                    }
                    val bgColor = when {
                        isSubmitted && isCorrectOpt -> colors.successContainer.copy(alpha = 0.7f)
                        isSubmitted && isSelected && !isCorrectOpt -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                        isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        else -> MaterialTheme.colorScheme.surfaceContainerLowest
                    }
                    Surface(
                        onClick = { onSelectOption(optIdx) },
                        enabled = !isSubmitted,
                        shape = RoundedCornerShape(ScholarRadius.md),
                        color = bgColor,
                        border = BorderStroke(1.dp, borderColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("exam_q${question.index}_option_$optIdx")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (question.selectionType == ExamQuestionSelectionType.MULTI_CHOICE) {
                                Checkbox(checked = isSelected, onCheckedChange = null)
                            } else {
                                RadioButton(selected = isSelected, onClick = null)
                            }
                            Text(
                                text = optionText,
                                style = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSubmitted && isCorrectOpt) {
                                Text(
                                    text = if (isArabic) "صحيحة" else com.example.core.uiLabel("Correct"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.success
                                )
                            } else if (isSubmitted && isSelected) {
                                Text(
                                    text = if (isArabic) "إجابتك" else com.example.core.uiLabel("Your choice"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }

            if (isSubmitted) {
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.md),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (question.explanation.isNotBlank()) {
                            Text(
                                text = if (isArabic) "التفسير" else com.example.core.uiLabel("Explanation"),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = question.explanation,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (question.sourceFileName.isNotBlank()) {
                            val sourceText = if (question.sourcePageNumber != null && question.sourcePageNumber > 0) {
                                "${question.sourceFileName} • p.${question.sourcePageNumber}"
                            } else {
                                question.sourceFileName
                            }
                            TextButton(
                                onClick = {
                                    onJumpToSource(question.sourceFileName, question.sourcePageNumber ?: 1)
                                },
                                enabled = question.sourcePageNumber != null && question.sourcePageNumber > 0,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(sourceText)
                            }
                        }
                    }
                }
            }
        }
    }
}
