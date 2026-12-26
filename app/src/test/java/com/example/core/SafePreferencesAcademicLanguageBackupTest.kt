package com.example.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SafePreferencesAcademicLanguageBackupTest {

    @Test
    fun backupRestoresReaderNotificationsAndBackupOptionsWithoutCopyingDeviceCredentials() {
        val source = AppPreferences(
            readerPrefs = com.example.domain.ecosystem.ReaderPreferences(pdfNightMode = true, docxPaginatedMode = false),
            notificationPrefs = com.example.domain.ecosystem.NotificationPreferences(
                flashcardRemindersEnabled = false, quietHoursStartHour = 15),
            cloudBackup = CloudBackupPreferences(googleDriveConnected = true,
                googleDriveRootFolderId = "remote-folder", initialRestoreDoneForUid = "other-device",
                autoBackupEnabled = false, wifiOnly = false, frequencyKey = "WEEKLY"),
            customGeminiApiKey = "never-copy"
        )
        val exported = SafePreferencesBackupCodec.toSafeExportMap(source)
        val baseline = AppPreferences(cloudBackup = CloudBackupPreferences(googleDriveRootFolderId = "local-folder"))
        val restored = SafePreferencesBackupCodec.applySafeExportMap(baseline, exported)
        assertEquals(true, restored.readerPrefs.pdfNightMode)
        assertEquals(false, restored.readerPrefs.docxPaginatedMode)
        assertEquals(false, restored.notificationPrefs.flashcardRemindersEnabled)
        assertEquals(15, restored.notificationPrefs.quietHoursStartHour)
        assertEquals(false, restored.cloudBackup.autoBackupEnabled)
        assertEquals(false, restored.cloudBackup.wifiOnly)
        assertEquals("WEEKLY", restored.cloudBackup.frequencyKey)
        assertEquals("local-folder", restored.cloudBackup.googleDriveRootFolderId)
        assertEquals("", restored.cloudBackup.initialRestoreDoneForUid)
        assertEquals(false, restored.cloudBackup.googleDriveConnected)
        assertEquals("", restored.customGeminiApiKey)
        assertEquals(false, exported.values.any { it == "never-copy" || it == "remote-folder" || it == "other-device" })
    }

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
