package com.example

import com.example.core.AppLanguage
import com.example.core.AppLogger
import com.example.core.FeatureFlags
import com.example.data.ai.AiResponseParser
import com.example.data.ai.StudyPromptBuilder
import com.example.data.local.PdfFileEntity
import com.example.data.local.UNFILED_SUBJECT_ID
import com.example.data.remote.StudySubject
import com.example.data.update.ApkSecurityVerifier
import com.example.data.update.ApkVerificationOutcome
import com.example.data.update.UpdateErrorCategory
import com.example.data.update.UpdateManifest
import com.example.ui.viewmodel.KnowraDomainCoordinators
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KnowraRemediationUnitTest {

    @Test
    fun appLogger_redactsSecretsAndEmails() {
        val sample = "key=AIzaSyDummyKey1234567890 groq=gsk_1234567890abcdef auth=Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig " +
            "oauth=ya29.a0AfH6SMBx user=student@example.edu"
        val redacted = AppLogger.redact(sample)
        assertFalse(redacted.contains("AIzaSyDummyKey"))
        assertFalse(redacted.contains("gsk_1234567890abcdef"))
        assertFalse(redacted.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(redacted.contains("ya29.a0AfH6SMBx"))
        assertFalse(redacted.contains("student@example.edu"))
        assertTrue(redacted.contains("[REDACTED]"))
    }

    @Test
    fun featureFlags_defaultsOffAndResetsSafely() {
        FeatureFlags.resetForTesting()
        assertFalse(FeatureFlags.is3DExplanationEnabled.value)
        assertFalse(FeatureFlags.isAutonomousClassroomEnabled.value)

        FeatureFlags.resetForTesting(enable3D = true, enableAutonomousClassroom = true)
        assertTrue(FeatureFlags.is3DExplanationEnabled.value)
        assertTrue(FeatureFlags.isAutonomousClassroomEnabled.value)
        FeatureFlags.resetForTesting()
    }

    @Test
    fun studyPromptBuilder_respectsLanguageAndCharCap() {
        val arPrompt = StudyPromptBuilder.buildScopedPrompt(
            systemContext = "System",
            documentContext = "A".repeat(200),
            userTask = "اشرح الدرس",
            language = AppLanguage.AR,
            maxSourceChars = 50
        )
        assertTrue(arPrompt.contains("### سياق المصدر الدراسي:"))
        assertTrue(arPrompt.contains("A".repeat(50)))
        assertFalse(arPrompt.contains("A".repeat(51)))
        assertTrue(arPrompt.endsWith("اشرح الدرس"))
    }

    @Test
    fun aiResponseParser_extractsCleanJsonAndHandlesInvalidInput() {
        val fenced = "```json\n{\"title\":\"Cell\",\"pages\":[1,2]}\n```"
        assertEquals("{\"title\":\"Cell\",\"pages\":[1,2]}", AiResponseParser.stripMarkdownCodeFences(fenced))
        val wrapped = "Here is the answer:\n[{\"q\":\"1+1\"}]\nThanks!"
        assertEquals("[{\"q\":\"1+1\"}]", AiResponseParser.extractFirstJsonContainer(wrapped))
        assertNull(AiResponseParser.extractFirstJsonContainer("plain text without json"))
    }

    @Test
    fun knowraDomainCoordinators_isolatesStandaloneUnfiledPdf() {
        val subjects = listOf(StudySubject(id = "bio", title = "Biology"))
        val files = listOf(
            PdfFileEntity(id = "u1", subjectId = UNFILED_SUBJECT_ID, displayName = "Standalone 1.pdf", localPath = "/u1.pdf", pageCount = 1, fileSizeBytes = 100L, sortOrder = 0),
            PdfFileEntity(id = "u2", subjectId = UNFILED_SUBJECT_ID, displayName = "Standalone 2.pdf", localPath = "/u2.pdf", pageCount = 1, fileSizeBytes = 100L, sortOrder = 1),
            PdfFileEntity(id = "b1", subjectId = "bio", displayName = "Bio Ch1.pdf", localPath = "/b1.pdf", pageCount = 1, fileSizeBytes = 100L, sortOrder = 0)
        )
        val singleStandalone = KnowraDomainCoordinators.resolveLibraryScopeFiles(
            allActiveFiles = files,
            subjects = subjects,
            targetSubjectId = UNFILED_SUBJECT_ID,
            standaloneFileId = "u1"
        )
        assertEquals(listOf("u1"), singleStandalone.map { it.id })
        assertTrue(KnowraDomainCoordinators.isStandaloneUnfiled(UNFILED_SUBJECT_ID))
        assertFalse(KnowraDomainCoordinators.isStandaloneUnfiled("bio"))
    }

    @Test
    fun apkSecurityVerifier_failsClosedWhenReleaseSignatureRequiredWithoutKey() {
        val verifier = ApkSecurityVerifier()
        val manifest = UpdateManifest(
            versionCode = 10,
            versionName = "2.0.0",
            apkFileId = "1a2b3c4d5e6f7g8h9i0j12345",
            apkFileName = "KNOWRA-2.0.0.apk",
            sha256 = "a".repeat(64),
            fileSizeBytes = 1024L,
            releaseNotes = "Update",
            mandatory = false,
            minimumSupportedVersion = 1,
            publishedAt = "2026-12-25T00:00:00Z"
        )

        val releaseOutcome = verifier.verifyManifestSignature(
            manifest = manifest,
            publicKeyBase64 = "",
            requireSignature = true
        )
        assertTrue(releaseOutcome is ApkVerificationOutcome.Failed)
        assertEquals(
            UpdateErrorCategory.MANIFEST_SIGNATURE_INVALID,
            (releaseOutcome as ApkVerificationOutcome.Failed).category
        )

        val debugOutcome = verifier.verifyManifestSignature(
            manifest = manifest,
            publicKeyBase64 = "",
            requireSignature = false
        )
        assertTrue(debugOutcome is ApkVerificationOutcome.Verified)
    }
}
