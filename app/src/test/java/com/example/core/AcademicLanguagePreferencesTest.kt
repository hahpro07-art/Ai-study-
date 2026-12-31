package com.example.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AcademicLanguagePreferencesTest {
    @org.junit.Test
    fun completeCatalogRoundTripsAndDrivesIndependentExamPrompts() {
        val supported = AppLanguage.entries.filterNot { it == AppLanguage.SYSTEM }
        assertEquals(30, supported.map { it.code }.distinct().size)
        for (language in supported) {
            val exam = ExamLanguage.fromCode(language.code)
            assertEquals(language, exam.locale)
            assertEquals(language.code, LearningLanguage.fromCode(language.code).code)
            assertEquals(exam, ExamExplanationLanguage.fromCode(language.code).resolveEffective(ExamLanguage.AR))
            val config = AcademicLanguageConfig(
                learningLanguage = LearningLanguage.fromCode(language.code),
                examLanguage = exam,
                examExplanationLanguage = ExamExplanationLanguage.MATCH_EXAM
            )
            assertEquals(exam, config.effectiveExplanationLanguage)
            assertTrue(stringsFor(language).questionLanguage.isNotBlank())
            if (language != AppLanguage.AR && language != AppLanguage.EN) {
                assertTrue(config.buildExamPromptDirective().contains(language.promptName))
                assertTrue(config.buildLearningPromptDirective().contains(language.promptName))
            }
        }
        assertEquals(AppLanguage.ZH_HANT, AppLanguage.SYSTEM.resolved(java.util.Locale.TAIWAN))
        assertEquals(AppLanguage.ZH_HANS, AppLanguage.SYSTEM.resolved(java.util.Locale.CHINA))
        assertEquals(AppLanguage.PT_BR, AppLanguage.SYSTEM.resolved(java.util.Locale.forLanguageTag("pt-BR")))
        assertEquals(AppLanguage.EN, AppLanguage.SYSTEM.resolved(java.util.Locale.ROOT))
    }


    @Test fun fileLanguageAndCustomPairAreIndependentOfUi() {
        val pair = BilingualLanguagePair(AppLanguage.ES, AppLanguage.DE)
        assertEquals(pair, BilingualLanguagePair.fromCode(pair.code))
        assertEquals(BilingualLanguagePair(), BilingualLanguagePair.fromCode("es|es"))
        val config = AcademicLanguageConfig(examLanguage = ExamLanguage.SOURCE,
            examExplanationLanguage = ExamExplanationLanguage.MATCH_EXAM, bilingualPair = pair)
        assertTrue(config.buildExamPromptDirective().contains("actual source content"))
        assertEquals(ExamLanguage.SOURCE, config.effectiveExplanationLanguage)
        val bilingual = config.copy(examLanguage = ExamLanguage.BILINGUAL)
        assertTrue(bilingual.buildExamPromptDirective().contains(AppLanguage.ES.promptName))
        assertTrue(bilingual.buildExamPromptDirective().contains(AppLanguage.DE.promptName))
        assertEquals("learning-v2-bilingual", AcademicLanguageConfig().learningCacheCode)
        assertTrue(config.learningCacheCode.endsWith(pair.code))
    }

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
