package com.example.domain.study

import com.example.data.ai.QuizQuestion
import com.example.data.ai.QuizQuestionType
import kotlin.math.ceil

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
            val isRight = isAnswerCorrect(question, selectedAnswers[question.id].orEmpty())
            if (isRight) correct++
            val tag = question.topicTag.trim().ifBlank { "General" }
            val prev = topicStats[tag] ?: (0 to 0)
            topicStats[tag] = (prev.first + if (isRight) 1 else 0) to (prev.second + 1)
        }
        return QuizGradingResult(correct, topicStats)
    }

    internal fun matchingAnswers(answer: String): Map<String, String> =
        answer.split(";;").mapNotNull { entry ->
            val parts = entry.split("=>", limit = 2)
            if (parts.size == 2 && parts.all { it.isNotBlank() }) {
                parts[0].trim() to parts[1].trim()
            } else null
        }.toMap()

    fun isAnswered(question: QuizQuestion, answer: String): Boolean {
        if (question.type != QuizQuestionType.MATCHING) return answer.isNotBlank()
        val choices = matchingAnswers(answer)
        return question.matchingPairs.isNotEmpty() &&
            question.matchingPairs.all { (left, _) -> left.trim() in choices }
    }

    fun isAnswerCorrect(question: QuizQuestion, userAnswer: String): Boolean {
        if (userAnswer.isBlank()) return false
        if (question.type == QuizQuestionType.MATCHING) {
            val choices = matchingAnswers(userAnswer)
            return question.matchingPairs.isNotEmpty() && question.matchingPairs.all { (left, right) ->
                choices[left.trim()]?.equals(right.trim(), ignoreCase = true) == true
            }
        }

        val expected = question.correctAnswer.trim()
        if (expected.isBlank()) return false
        if (question.type == QuizQuestionType.MCQ || question.type == QuizQuestionType.TRUE_FALSE) {
            return userAnswer.trim().equals(expected, ignoreCase = true)
        }

        val actual = normalizeTerm(userAnswer)
        val target = normalizeTerm(expected)
        if (actual.isBlank() || target.isBlank()) return false
        if (actual == target) return true
        if (question.type == QuizQuestionType.FILL_BLANK) return false

        // Short answers require at least 40% of distinct model keywords, as whole words.
        val keywords = target.split(' ').filter { it.length >= 3 }.distinct()
        if (keywords.isEmpty()) return false
        val words = actual.split(' ').toSet()
        return keywords.count { it in words } >= ceil(keywords.size * 0.4).toInt()
    }

    // Keep signs, decimal points and operators meaningful in math and science answers.
    private val marks = Regex("[\u064B-\u065F\u0670\u0640]")
    private val spaces = Regex("\\s+")
    private fun normalizeTerm(text: String): String = text.lowercase()
        .replace(marks, "")
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
        .replace('ى', 'ي').replace('ة', 'ه').replace('ؤ', 'و').replace('ئ', 'ي')
        .replace('−', '-')
        .replace(spaces, " ").trim().trimEnd('.', '،', ',', '!', '؟', '?')
}
