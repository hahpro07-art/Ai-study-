package com.example.domain.exam

import com.example.data.ai.ExamDifficulty
import com.example.data.ai.GeneratedQuiz
import com.example.data.ai.QuizQuestion
import com.example.data.ai.QuizQuestionType
import org.junit.Assert.assertEquals
import org.junit.Test

class ExamQuestionMapperTest {
    private val question = QuizQuestion(
        1, QuizQuestionType.MCQ, "Capital?", listOf("Irbid", "Amman"), "Amman",
        "Explanation", "notes.pdf", 4
    )

    private fun map(vararg items: QuizQuestion, types: Set<String> = setOf("MCQ", "TRUE_FALSE")) =
        ExamQuestionMapper.mapBatch(
            GeneratedQuiz("Test", items.toList()), "exam", 3, "Geography",
            ExamDifficulty.MEDIUM, types, listOf("notes.pdf" to 4)
        )

    @Test
    fun invalidOrAmbiguousKeysNeverDefaultToTheFirstChoice() {
        val items = map(
            question.copy(correctAnswer = "missing"),
            question.copy(options = listOf("Amman", "AMMAN")),
            question.copy(correctAnswer = " amman ")
        )
        assertEquals(1, items.size)
        assertEquals(setOf(1), items.single().correctOptionIndices)
        assertEquals(4, items.single().sourcePageNumber)
    }

    @Test
    fun choicesFollowAnswerLanguageAndBlueprint() {
        val arabic = question.copy(type = QuizQuestionType.TRUE_FALSE, options = emptyList(), correctAnswer = "خطأ")
        val mapped = map(question, arabic, types = setOf("TRUE_FALSE")).single()
        assertEquals(listOf("صحيح", "خطأ"), mapped.options)
        assertEquals(setOf(1), mapped.correctOptionIndices)
        assertEquals("Geography", mapped.topicTitle)
    }
}
