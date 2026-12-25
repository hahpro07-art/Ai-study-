package com.example.domain.study

import com.example.data.ai.QuizQuestion
import com.example.data.ai.QuizQuestionType
import org.junit.Assert.assertEquals
import org.junit.Test

class StudyQuizGraderTest {

    @Test
    fun gradesAllSupportedQuestionTypesAndAggregatesTopics() {
        val questions = listOf(
            QuizQuestion(
                id = 1,
                type = QuizQuestionType.MCQ,
                question = "Powerhouse of cell?",
                options = listOf("Mitochondria", "Ribosome"),
                correctAnswer = "Mitochondria",
                explanation = "",
                fileName = "bio.pdf",
                pageNumber = 1,
                topicTag = "Biology"
            ),
            QuizQuestion(
                id = 2,
                type = QuizQuestionType.TRUE_FALSE,
                question = "Water boils at 100C.",
                options = listOf("True", "False"),
                correctAnswer = "true",
                explanation = "",
                fileName = "phys.pdf",
                pageNumber = 2,
                topicTag = "Physics"
            ),
            QuizQuestion(
                id = 3,
                type = QuizQuestionType.FILL_BLANK,
                question = "Force equals mass times ____.",
                options = emptyList(),
                correctAnswer = "acceleration",
                explanation = "",
                fileName = "phys.pdf",
                pageNumber = 3,
                topicTag = "Physics"
            ),
            QuizQuestion(
                id = 4,
                type = QuizQuestionType.SHORT_ANSWER,
                question = "Explain osmosis.",
                options = emptyList(),
                correctAnswer = "diffusion of water across semipermeable membrane",
                explanation = "",
                fileName = "bio.pdf",
                pageNumber = 4,
                topicTag = "Biology"
            ),
            QuizQuestion(
                id = 5,
                type = QuizQuestionType.MATCHING,
                question = "Match symbols.",
                options = emptyList(),
                correctAnswer = "",
                explanation = "",
                fileName = "chem.pdf",
                pageNumber = 5,
                topicTag = "Chemistry",
                matchingPairs = listOf("H2O" to "Water", "NaCl" to "Salt")
            )
        )

        val result = StudyQuizGrader.grade(
            questions = questions,
            selectedAnswers = mapOf(
                1 to "mitochondria",
                2 to "TRUE",
                3 to "acceleration",
                4 to "water moves across membrane by diffusion",
                5 to "H2O=>Water;;NaCl=>Salt"
            )
        )

        assertEquals(5, result.correctCount)
        assertEquals(2 to 2, result.topicAccuracyMap["Biology"])
        assertEquals(2 to 2, result.topicAccuracyMap["Physics"])
        assertEquals(1 to 1, result.topicAccuracyMap["Chemistry"])
    }

    @Test
    fun blankExpectedAnswerNeverMatchesFillBlankOrShortAnswer() {
        val fillBlank = QuizQuestion(
            id = 10,
            type = QuizQuestionType.FILL_BLANK,
            question = "Blank?",
            options = emptyList(),
            correctAnswer = "   ",
            explanation = "",
            fileName = "test.pdf",
            pageNumber = 1,
            topicTag = ""
        )
        val shortAnswer = QuizQuestion(
            id = 11,
            type = QuizQuestionType.SHORT_ANSWER,
            question = "Short?",
            options = emptyList(),
            correctAnswer = "",
            explanation = "",
            fileName = "test.pdf",
            pageNumber = 1,
            topicTag = ""
        )

        val result = StudyQuizGrader.grade(
            questions = listOf(fillBlank, shortAnswer),
            selectedAnswers = mapOf(10 to "anything", 11 to "anything")
        )

        assertEquals(0, result.correctCount)
        assertEquals(0 to 2, result.topicAccuracyMap["General"])
    }
}
