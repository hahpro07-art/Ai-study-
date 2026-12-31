package com.example

import com.example.core.AppLanguage
import com.example.core.neutralAiDiagnostic
import com.example.core.settingsLabels
import com.example.core.studyProgressCopy
import com.example.domain.exam.BatchedInteractiveExamEngine
import com.example.domain.exam.InteractiveExamQuestion
import com.example.domain.exam.InteractiveExamSession
import org.junit.Assert.*
import org.junit.Test

class StudyExperienceProgressTest {
    @Test
    fun everySupportedLocaleHasNeutralProgressAndApiKeyLabels() {
        val languages = AppLanguage.entries.filter { it != AppLanguage.SYSTEM }
        assertEquals(30, languages.size)
        languages.forEach { lang ->
            val copy = studyProgressCopy(lang)
            assertTrue(copy.answer.isNotBlank())
            assertTrue(copy.topics.isNotBlank())
            assertTrue(copy.examAdvisory.isNotBlank())
            assertFalse((copy.answer + copy.topics + copy.examAdvisory + settingsLabels(lang).key).contains("Gemini", true))
        }
        assertEquals(30, languages.map { studyProgressCopy(it).examAdvisory }.distinct().size)
    }

    @Test
    fun generatedProgressCountsAcceptedQuestionsWithoutPadding() {
        val blueprint = BatchedInteractiveExamEngine.buildBlueprint(
            subjectId = "study", scopeFileId = "f", title = "Quiz",
            requestedQuestions = 50, topicTitles = listOf("Topic"),
            availableEvidenceChunkCount = 2
        )
        assertFalse(blueprint.coverageSufficient)
        assertTrue(blueprint.coverageWarningEn.contains("may have fewer questions"))
        val empty = InteractiveExamSession(blueprint)
        assertEquals(0f, empty.generatedFraction, 0f)
        val questions = (1..40).map {
            InteractiveExamQuestion(
                id = "q$it", index = it, topicTitle = "Topic", questionText = "Question $it",
                options = listOf("A", "B"), correctOptionIndices = setOf(0), explanation = ""
            )
        }
        val generated = BatchedInteractiveExamEngine.appendBatch(empty, questions + questions)
        assertEquals(40, generated.generatedCount)
        assertEquals(0.8f, generated.generatedFraction, 0.001f)
        assertFalse(generated.isGenerationComplete)
    }

    @Test
    fun diagnosticPresentationHidesModelIdentifiersButRetainsErrorCategory() {
        assertEquals("HTTP 503: Knowra unavailable", neutralAiDiagnostic("HTTP 503: models/gemini-3.5-flash-lite unavailable"))
        assertEquals("Knowra unavailable", neutralAiDiagnostic("Gemini 3.1 Flash-Lite unavailable"))
        assertFalse(neutralAiDiagnostic("تعذّر الاتصال بجيميناي").contains("جيميناي"))
    }
}
