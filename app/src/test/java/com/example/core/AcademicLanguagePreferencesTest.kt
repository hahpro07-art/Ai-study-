package com.example.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AcademicLanguagePreferencesTest {

    @Test
    fun defaultsAreIndependentLayers() {
        val config = AcademicLanguageConfig()
        assertEquals(LearningLanguage.BILINGUAL, config.learningLanguage)
        assertEquals(ExamLanguage.EN, config.examLanguage)
        assertEquals(ExamExplanationLanguage.AR, config.examExplanationLanguage)
        assertEquals(ExamLanguage.AR, config.effectiveExplanationLanguage)
    }

    @Test
    fun bilingualDirectiveForbidsMirroredDoubleTranslation() {
        val directive = AcademicLanguageConfig(learningLanguage = LearningLanguage.BILINGUAL)
            .buildLearningPromptDirective()
        assertTrue(directive.contains("Arabic", ignoreCase = true))
        assertTrue(directive.contains("English", ignoreCase = true))
        assertTrue(directive.contains("NEVER translate every sentence twice", ignoreCase = true))
    }

    @Test
    fun examPromptSupportsEnglishQuestionsWithArabicExplanations() {
        val config = AcademicLanguageConfig(
            examLanguage = ExamLanguage.EN,
            examExplanationLanguage = ExamExplanationLanguage.AR
        )
        val directive = config.buildExamPromptDirective()
        assertTrue(directive.contains("ENGLISH"))
        assertTrue(directive.contains("ACADEMIC ARABIC"))
        assertTrue(directive.contains("INDEPENDENTLY OF UI LANGUAGE"))
    }

    @Test
    fun matchExamResolvesToActiveExamLanguage() {
        val enConfig = AcademicLanguageConfig(
            examLanguage = ExamLanguage.EN,
            examExplanationLanguage = ExamExplanationLanguage.MATCH_EXAM
        )
        val arConfig = AcademicLanguageConfig(
            examLanguage = ExamLanguage.AR,
            examExplanationLanguage = ExamExplanationLanguage.MATCH_EXAM
        )
        assertEquals(ExamLanguage.EN, enConfig.effectiveExplanationLanguage)
        assertEquals(ExamLanguage.AR, arConfig.effectiveExplanationLanguage)
    }

    @Test
    fun runtimeCacheSyncsAllThreeIndependentLanguages() {
        val prev = AcademicLanguageConfig(
            learningLanguage = AcademicLanguageRuntime.currentLearningLanguage,
            examLanguage = AcademicLanguageRuntime.currentExamLanguage,
            examExplanationLanguage = AcademicLanguageRuntime.currentExamExplanationLanguage
        )
        try {
            val updated = AcademicLanguageConfig(
                learningLanguage = LearningLanguage.EN,
                examLanguage = ExamLanguage.AR,
                examExplanationLanguage = ExamExplanationLanguage.BILINGUAL
            )
            AcademicLanguageRuntime.update(updated)
            assertEquals(LearningLanguage.EN, AcademicLanguageRuntime.currentLearningLanguage)
            assertEquals(ExamLanguage.AR, AcademicLanguageRuntime.currentExamLanguage)
            assertEquals(ExamExplanationLanguage.BILINGUAL, AcademicLanguageRuntime.currentExamExplanationLanguage)
        } finally {
            AcademicLanguageRuntime.update(prev)
        }
    }
}
