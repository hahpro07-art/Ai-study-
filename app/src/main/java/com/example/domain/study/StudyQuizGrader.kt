package com.example.domain.study

import com.example.data.ai.QuizQuestion
import com.example.data.ai.QuizQuestionType
import com.example.domain.rag.RagRetriever

/**
 * Pure, stateless grading result for a completed quiz or timed exam.
 */
data class QuizGradingResult(
    val correctCount: Int,
    val topicAccuracyMap: Map<String, Pair<Int, Int>>
)

/**
 * Stateless grader for KNOWRA quizzes and timed exams supporting MCQ, True/False,
 * Fill-in-the-Blank, Short Answer, and Matching question types.
 */
object StudyQuizGrader {

    fun grade(
        questions: List<QuizQuestion>,
        selectedAnswers: Map<Int, String>
    ): QuizGradingResult {
        var correct = 0
        val topicStats = LinkedHashMap<String, Pair<Int, Int>>()

        for (question in questions) {
            val userAns = selectedAnswers[question.id].orEmpty().trim()
            val expected = question.correctAnswer.trim()
            val isRight = isAnswerCorrect(question, userAns, expected)
            if (isRight) correct++
            val tag = question.topicTag.ifBlank { "General" }
            val prev = topicStats[tag] ?: (0 to 0)
            topicStats[tag] = (prev.first + if (isRight) 1 else 0) to (prev.second + 1)
        }
        return QuizGradingResult(
            correctCount = correct,
            topicAccuracyMap = topicStats
        )
    }

    internal fun isAnswerCorrect(
        question: QuizQuestion,
        userAnswer: String,
        expectedAnswer: String
    ): Boolean = when (question.type) {
        QuizQuestionType.MCQ,
        QuizQuestionType.TRUE_FALSE ->
            userAnswer.equals(expectedAnswer, ignoreCase = true)

        QuizQuestionType.FILL_BLANK -> {
            val normUser = RagRetriever.normalizeForSearch(userAnswer)
            val normExp = RagRetriever.normalizeForSearch(expectedAnswer)
            normUser.isNotBlank() &&
                normExp.isNotBlank() &&
                (normUser == normExp || normUser.contains(normExp) || normExp.contains(normUser))
        }

        QuizQuestionType.SHORT_ANSWER -> {
            val normUser = RagRetriever.normalizeForSearch(userAnswer)
            val normExp = RagRetriever.normalizeForSearch(expectedAnswer)
            if (normUser.isBlank() || normExp.isBlank()) {
                false
            } else {
                val expTokens = normExp.split(" ").filter { it.length >= 3 }.distinct()
                if (expTokens.isEmpty()) {
                    normUser.contains(normExp)
                } else {
                    val required = (expTokens.size * 0.4).toInt().coerceAtLeast(1)
                    expTokens.count { normUser.contains(it) } >= required
                }
            }
        }

        QuizQuestionType.MATCHING -> {
            if (question.matchingPairs.isEmpty()) {
                false
            } else {
                val chosenMap = userAnswer.split(";;").mapNotNull { entry ->
                    val parts = entry.split("=>")
                    if (parts.size == 2) parts[0].trim() to parts[1].trim() else null
                }.toMap()
                val matchedCount = question.matchingPairs.count { (left, right) ->
                    chosenMap[left]?.equals(right, ignoreCase = true) == true
                }
                matchedCount >= question.matchingPairs.size
            }
        }
    }
}
