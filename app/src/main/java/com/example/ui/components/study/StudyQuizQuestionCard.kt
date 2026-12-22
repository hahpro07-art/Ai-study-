package com.example.ui.components.study

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.StudyStrings
import com.example.data.ai.QuizQuestion
import com.example.data.ai.QuizQuestionType
import com.example.domain.rag.PdfSourceAnchor
import com.example.domain.rag.RagRetriever
import com.example.ui.components.AiSourceDot
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder

internal fun isQuizQuestionCorrect(question: QuizQuestion, selectedAnswer: String): Boolean {
    return when (question.type) {
        QuizQuestionType.MCQ, QuizQuestionType.TRUE_FALSE ->
            selectedAnswer.trim().equals(question.correctAnswer.trim(), ignoreCase = true)
        QuizQuestionType.FILL_BLANK -> {
            val u = RagRetriever.normalizeForSearch(selectedAnswer)
            val e = RagRetriever.normalizeForSearch(question.correctAnswer)
            u.isNotBlank() && (u == e || u.contains(e) || e.contains(u))
        }
        QuizQuestionType.SHORT_ANSWER -> {
            val u = RagRetriever.normalizeForSearch(selectedAnswer)
            val e = RagRetriever.normalizeForSearch(question.correctAnswer)
            val tokens = e.split(" ").filter { it.length >= 3 }.distinct()
            u.isNotBlank() && (
                if (tokens.isEmpty()) u.contains(e)
                else tokens.count { u.contains(it) } >= (tokens.size * 0.4).toInt().coerceAtLeast(1)
            )
        }
        QuizQuestionType.MATCHING -> {
            if (question.matchingPairs.isEmpty()) false
            else {
                val chosenMap = selectedAnswer.split(";;").mapNotNull { entry ->
                    val parts = entry.split("=>")
                    if (parts.size == 2) parts[0].trim() to parts[1].trim() else null
                }.toMap()
                question.matchingPairs.all { (l, r) -> chosenMap[l]?.equals(r, ignoreCase = true) == true }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuizQuestionCard(
    question: QuizQuestion,
    selectedAnswer: String,
    submitted: Boolean,
    strings: StudyStrings,
    onAnswerChange: (String) -> Unit,
    onJumpToCitation: (String, Int) -> Unit,
    immediateFeedback: Boolean = false
) {
    val showResult = submitted || (
        immediateFeedback && selectedAnswer.isNotBlank() &&
            (question.type == QuizQuestionType.MCQ || question.type == QuizQuestionType.TRUE_FALSE)
        )
    val isRight = showResult && isQuizQuestionCorrect(question, selectedAnswer)
    val semantic = MaterialTheme.scholarColors

    Card(
        shape = RoundedCornerShape(ScholarRadius.lg),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = if (showResult) {
            BorderStroke(1.5.dp, if (isRight) semantic.success else MaterialTheme.colorScheme.error)
        } else {
            studioHairlineBorder(0.75f)
        },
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Q${question.id} • ${question.type.name.replace("_", " ")}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    if (question.topicTag.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(ScholarRadius.pill)
                        ) {
                            Text(
                                text = question.topicTag.take(24),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                if (showResult) {
                    Text(
                        text = if (isRight) strings.quizCorrect else strings.quizIncorrect,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isRight) semantic.success else MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Text(
                text = question.question,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            when (question.type) {
                QuizQuestionType.SHORT_ANSWER, QuizQuestionType.FILL_BLANK -> {
                    OutlinedTextField(
                        value = selectedAnswer,
                        onValueChange = onAnswerChange,
                        enabled = !submitted,
                        placeholder = {
                            Text(
                                if (question.type == QuizQuestionType.FILL_BLANK) strings.examFillBlankHint
                                else strings.quizShortAnswerHint
                            )
                        },
                        singleLine = question.type == QuizQuestionType.FILL_BLANK,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quiz_text_input_${question.id}")
                    )
                }

                QuizQuestionType.MATCHING -> {
                    val shuffledRight = remember(question.id, question.matchingPairs) {
                        question.matchingPairs.map { it.second }.sorted()
                    }
                    val chosenMap = remember(selectedAnswer) {
                        selectedAnswer.split(";;").mapNotNull { entry ->
                            val parts = entry.split("=>")
                            if (parts.size == 2) parts[0].trim() to parts[1].trim() else null
                        }.toMap().toMutableMap()
                    }
                    Text(
                        text = strings.examMatchInstruction,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    question.matchingPairs.forEachIndexed { idx, (leftTerm, _) ->
                        val currentRight = chosenMap[leftTerm].orEmpty()
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(ScholarRadius.md),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${idx + 1}. $leftTerm",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    shuffledRight.forEach { candidateRight ->
                                        FilterChip(
                                            selected = currentRight == candidateRight,
                                            enabled = !submitted,
                                            onClick = {
                                                val next = chosenMap.toMutableMap()
                                                next[leftTerm] = candidateRight
                                                val encoded = next.entries.joinToString(";;") { "${it.key}=>${it.value}" }
                                                onAnswerChange(encoded)
                                            },
                                            label = { Text(candidateRight, style = MaterialTheme.typography.labelSmall) },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                QuizQuestionType.MCQ, QuizQuestionType.TRUE_FALSE -> {
                    question.options.forEach { option ->
                        val chosen = selectedAnswer == option
                        val isCorrectOption = option.trim().equals(question.correctAnswer.trim(), ignoreCase = true)
                        val rowContainerColor = when {
                            showResult && isCorrectOption -> semantic.successContainer.copy(alpha = 0.72f)
                            showResult && chosen && !isCorrectOption -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
                            chosen -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            else -> MaterialTheme.colorScheme.surfaceContainerLow
                        }
                        val rowBorder = when {
                            showResult && isCorrectOption -> BorderStroke(1.25.dp, semantic.success)
                            showResult && chosen && !isCorrectOption -> BorderStroke(1.25.dp, MaterialTheme.colorScheme.error)
                            chosen -> BorderStroke(1.25.dp, MaterialTheme.colorScheme.primary)
                            else -> studioHairlineBorder(0.55f)
                        }

                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.sm),
                            color = rowContainerColor,
                            border = rowBorder,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = ScholarSizes.minTouchTarget)
                                .clip(RoundedCornerShape(ScholarRadius.sm))
                                .clickable(enabled = !submitted) { onAnswerChange(option) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = chosen,
                                    onClick = if (!submitted) ({ onAnswerChange(option) }) else null
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = option,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                if (showResult && isCorrectOption) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = semantic.success,
                                        modifier = Modifier.size(18.dp)
                                    )
                                } else if (showResult && chosen && !isCorrectOption) {
                                    Icon(
                                        imageVector = Icons.Rounded.Cancel,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (showResult) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(ScholarRadius.sm),
                    border = studioHairlineBorder(0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val modelText = if (question.type == QuizQuestionType.MATCHING && question.matchingPairs.isNotEmpty()) {
                            question.matchingPairs.joinToString(" • ") { "${it.first} → ${it.second}" }
                        } else question.correctAnswer
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${strings.quizModelAnswer} $modelText",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            if (question.fileName.isNotBlank()) {
                                AiSourceDot(
                                    anchor = PdfSourceAnchor(
                                        documentName = question.fileName,
                                        pageNumber = question.pageNumber,
                                        exactQuote = question.question,
                                        extractedText = question.explanation
                                    ),
                                    onNavigateToSource = { anchor ->
                                        onJumpToCitation(anchor.documentName, anchor.pageNumber)
                                    }
                                )
                            }
                        }
                        if (question.explanation.isNotBlank()) {
                            Text(
                                text = question.explanation,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
