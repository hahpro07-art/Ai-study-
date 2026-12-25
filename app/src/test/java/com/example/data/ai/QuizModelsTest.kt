package com.example.data.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class QuizModelsTest {
    @Test
    fun repairsDuplicateIdsWithoutLosingQuestionsOrOptions() {
        val quiz = requireNotNull(GeneratedQuiz.fromJsonString("""
            {"questions":[
              {"id":7,"question":"First","options":[" Yes ",null,""],"correctAnswer":"Yes"},
              {"id":7,"question":"Second","correctAnswer":null},
              {"id":0,"question":"Third"},
              null, {"question":" "}
            ]}
        """.trimIndent()))
        assertEquals(listOf(7, 1, 2), quiz.questions.map { it.id })
        assertEquals(listOf("Yes"), quiz.questions.first().options)
        assertEquals("", quiz.questions[1].correctAnswer)
        assertEquals(quiz, GeneratedQuiz.fromJsonString(quiz.toJsonString()))
    }

    @Test
    fun rejectsEmptyQuizzes() {
        assertNull(GeneratedQuiz.fromJsonString("""{"questions":[null,{"question":" "}]}"""))
        assertNull(GeneratedQuiz.fromJsonString("{}"))
    }
}
