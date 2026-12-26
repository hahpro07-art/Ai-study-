package com.example.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SafePreferencesAcademicLanguageBackupTest {

    @Test
    fun semesterFolderMembershipSurvivesBackupAndLegacyRestore() {
        val folders = """[{"id":"fall","name":"الفصل الأول","subjects":["anatomy","physics"]}]"""
        val original = AppPreferences(semesterFolders = folders)
        val exported = SafePreferencesBackupCodec.toSafeExportMap(original)
        assertEquals(folders, exported["semester_folders"])
        assertEquals(folders, SafePreferencesBackupCodec.applySafeExportMap(AppPreferences(), exported).semesterFolders)
        assertEquals(folders, SafePreferencesBackupCodec.applySafeExportMap(original, emptyMap()).semesterFolders)
    }

    @Test
    fun safeBackupCodecExportsAndRestoresAllThreeIndependentAcademicLanguages() {
        val original = AppPreferences(
            language = AppLanguage.AR,
            academicLanguageConfig = AcademicLanguageConfig(
                learningLanguage = LearningLanguage.EN,
                examLanguage = ExamLanguage.AR,
                examExplanationLanguage = ExamExplanationLanguage.BILINGUAL
            )
        )

        val exported = SafePreferencesBackupCodec.toSafeExportMap(original)
        assertEquals("en", exported["academic_learning_language"])
        assertEquals("ar", exported["academic_exam_language"])
        assertEquals("bilingual", exported["academic_exam_explanation_language"])

        val baseline = AppPreferences(
            language = AppLanguage.EN,
            academicLanguageConfig = AcademicLanguageConfig(
                learningLanguage = LearningLanguage.BILINGUAL,
                examLanguage = ExamLanguage.EN,
                examExplanationLanguage = ExamExplanationLanguage.AR
            )
        )

        val restored = SafePreferencesBackupCodec.applySafeExportMap(baseline, exported)
        assertEquals(AppLanguage.AR, restored.language)
        assertEquals(LearningLanguage.EN, restored.academicLanguageConfig.learningLanguage)
        assertEquals(ExamLanguage.AR, restored.academicLanguageConfig.examLanguage)
        assertEquals(ExamExplanationLanguage.BILINGUAL, restored.academicLanguageConfig.examExplanationLanguage)
    }

    @Test
    fun missingAcademicLanguageKeysKeepExistingValuesWithoutMutatingAppLanguage() {
        val existing = AppPreferences(
            language = AppLanguage.EN,
            academicLanguageConfig = AcademicLanguageConfig(
                learningLanguage = LearningLanguage.AR,
                examLanguage = ExamLanguage.EN,
                examExplanationLanguage = ExamExplanationLanguage.MATCH_EXAM
            )
        )

        val restored = SafePreferencesBackupCodec.applySafeExportMap(existing, mapOf("theme" to "dark"))
        assertEquals(AppLanguage.EN, restored.language)
        assertEquals(LearningLanguage.AR, restored.academicLanguageConfig.learningLanguage)
        assertEquals(ExamLanguage.EN, restored.academicLanguageConfig.examLanguage)
        assertEquals(ExamExplanationLanguage.MATCH_EXAM, restored.academicLanguageConfig.examExplanationLanguage)
    }
}
