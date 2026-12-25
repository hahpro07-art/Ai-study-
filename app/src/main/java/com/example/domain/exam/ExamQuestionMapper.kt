package com.example.domain.exam

import com.example.data.ai.ExamDifficulty
import com.example.data.ai.GeneratedQuiz
import com.example.data.ai.QuizQuestionType
import java.util.UUID

/** Shared by the interactive screen and WorkManager so both grade the same choices. */
internal object ExamQuestionMapper {
    fun mapBatch(
        quiz: GeneratedQuiz,
        examId: String,
        firstIndex: Int,
        subjectTitle: String,
        difficulty: ExamDifficulty,
        allowedTypes: Set<String>,
        suppliedSources: List<Pair<String, Int>>
    ): List<InteractiveExamQuestion> = quiz.questions.mapIndexedNotNull { index, question ->
        if (allowedTypes.isNotEmpty() && question.type.name !in allowedTypes) return@mapIndexedNotNull null
        val answer = question.correctAnswer.trim()
        if (question.question.isBlank() || answer.isBlank()) return@mapIndexedNotNull null
        val options = when (question.type) {
            QuizQuestionType.TRUE_FALSE -> question.options.ifEmpty {
                if (answer == "صحيح" || answer == "خطأ") listOf("صحيح", "خطأ") else listOf("True", "False")
            }
            QuizQuestionType.MCQ -> question.options
            else -> return@mapIndexedNotNull null
        }.map { it.trim() }
        if (options.size < 2 || options.any { it.isBlank() }) return@mapIndexedNotNull null
        // A missing or ambiguous answer key cannot be graded as option zero.
        val correct = options.indices.singleOrNull { options[it].equals(answer, ignoreCase = true) }
            ?: return@mapIndexedNotNull null
        val (file, page) = BatchedInteractiveExamEngine.sanitizeQuestionSource(
            question.fileName, question.pageNumber, suppliedSources
        )
        InteractiveExamQuestion(
            id = "bq_${examId}_${firstIndex + index}_${UUID.randomUUID().toString().take(6)}",
            index = firstIndex + index,
            topicTitle = question.topicTag.ifBlank { subjectTitle },
            questionText = question.question.trim(),
            options = options,
            correctOptionIndices = setOf(correct),
            explanation = question.explanation.trim(),
            sourceFileName = file,
            sourcePageNumber = page,
            selectionType = ExamQuestionSelectionType.SINGLE_CHOICE,
            difficulty = when (difficulty) {
                ExamDifficulty.EASY -> ExamQuestionDifficulty.EASY
                ExamDifficulty.MEDIUM -> ExamQuestionDifficulty.MEDIUM
                ExamDifficulty.HARD -> ExamQuestionDifficulty.HARD
            },
            questionType = question.type.name
        )
    }
}
