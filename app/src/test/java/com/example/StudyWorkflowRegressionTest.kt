package com.example

import com.example.core.*
import com.example.data.ai.*
import com.example.data.backup.*
import com.example.data.local.*
import com.example.domain.intelligence.combineEvidence
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class StudyWorkflowRegressionTest {
    private fun question(number: Int) = QuizQuestion(
        0, QuizQuestionType.SHORT_ANSWER, "Question $number?", emptyList(), "A", "Reason", "file", 1
    )

    @Test fun twentyQuestionsRecoverFromRepeatedAndShortBatches() = runBlocking {
        val counts = mutableListOf<Int>()
        val result = collectQuizQuestions(20, listOf("Question 0")) { count, _, offset ->
            counts.add(count)
            when (offset) {
                0 -> (0..9).map(::question)
                1 -> (9..18).map(::question)
                else -> listOf(question(19), question(20))
            }
        }
        assertEquals(listOf(10, 10, 2), counts)
        assertEquals((1..20).map(::question).map { it.question }, result.map { it.question })
        assertEquals((1..20).toList(), result.map { it.id })
    }

    @Test fun repeatedOutputStopsAfterBoundedAttempts() {
        var calls = 0
        val error = runCatching {
            runBlocking { collectQuizQuestions(20, emptyList()) { _, _, _ -> calls++; listOf(question(1)) } }
        }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertEquals(4, calls)
    }

    @Test fun ocrFillsOnlyMissingPagesAndTopicsStayInTheirOwnFile() {
        val page = PdfPageEntity(subjectId = "s", pdfFileId = "a", fileName = "a.pdf",
            pageNumber = 1, extractedText = "OCR", ocrProcessed = true)
        val indexed = PdfChunkEntity(subjectId = "s", pdfFileId = "a", fileName = "a.pdf",
            pageNumber = 1, chunkIndex = 0, text = "Indexed", normalizedText = "indexed")
        val topic = KnowledgeTopicEntity(topicId = "t", mapId = "m", subjectId = "s",
            documentId = "a", title = "Cell", normalizedTitle = "cell", pageNumbersJson = "[1]")
        val result = combineEvidence(listOf(indexed), listOf(page, page.copy(pdfFileId = "b")), listOf(topic))
        assertEquals(listOf("Cell\nIndexed", "OCR"), result.map { it.text })
    }

    @Test fun oldBackupsCanBeRenamedAndDeletedButLatestIsProtected() {
        val latest = BackupSnapshotEntry("new", "latest", 2L, "1", 1, 1, "file", "id", "hash",
            1L, 1L, 1, 1, 1, 1, 1)
        val old = latest.copy(snapshotId = "old", slot = "previous", createdAtMillis = 1L)
        val manifest = BackupManifest(firebaseUid = "user", latestSnapshot = latest,
            previousSnapshot = old, history = listOf(old))
        val renamed = manifest.editSnapshot("old", "قبل الامتحان")
        val restored = requireNotNull(BackupJsonCodec.decodeManifest(BackupJsonCodec.encodeManifest(renamed)))
        assertEquals("قبل الامتحان", restored.previousSnapshot?.label)
        assertEquals(listOf(latest), restored.editSnapshot("old", null).allAvailableSnapshots())
        assertTrue(runCatching { restored.editSnapshot("new", null) }.isFailure)
    }

    @Test fun freshDeviceWithSubjectNamesMustRestoreBeforePublishing() {
        val complete = BackupSnapshotEntry("full", "latest", 10L, "1", 15, 1, "zip", "id", "hash",
            4L, 100L, 8, 23, 2, 10, 23)
        val manifest = BackupManifest(firebaseUid = "user", latestSnapshot = complete)
        assertTrue(BackupInitializationPolicy.shouldRestore(false, 0, 0, false, complete))
        assertTrue(BackupInitializationPolicy.wouldReplaceWithIncompleteBackup(manifest, 0, 0, emptySet(), emptySet()))
        assertTrue(BackupInitializationPolicy.wouldReplaceWithIncompleteBackup(manifest, 23, 0, emptySet(), emptySet()))
        assertFalse(BackupInitializationPolicy.wouldReplaceWithIncompleteBackup(manifest, 23, 23, emptySet(), emptySet()))
        assertFalse(BackupInitializationPolicy.shouldRestore(true, 23, 23, false, complete))
        assertFalse(BackupInitializationPolicy.restoreVerified(RestoreResult(success = true, missingBinaryFiles = 1)))
        assertFalse(BackupInitializationPolicy.restoreVerified(RestoreResult(success = false)))
        assertTrue(BackupInitializationPolicy.restoreVerified(RestoreResult(success = true, verifiedBinaryFiles = 23)))
    }

    @Test fun oldMetadataOnlySnapshotRecoversPreviousCompleteBackupUnlessExplicitlyDeleted() {
        val empty = BackupSnapshotEntry("empty", "latest", 20L, "1", 15, 1, "zip", "id", "hash",
            1L, 0L, 8, 0, 0, 0, 0)
        val full = empty.copy(snapshotId = "full", slot = "previous", createdAtMillis = 10L,
            documentCount = 15, assetCount = 15, totalAssetSizeBytes = 100L)
        val manifest = BackupManifest(firebaseUid = "user", latestSnapshot = empty, previousSnapshot = full)
        assertEquals(full, BackupInitializationPolicy.preferredSnapshot(manifest))
        assertTrue(BackupInitializationPolicy.shouldRestore(true, 0, 0, false, full))
        assertEquals(empty, BackupInitializationPolicy.preferredSnapshot(manifest.copy(deletedPdfIds = setOf("doc"))))
        assertFalse(BackupInitializationPolicy.shouldRestore(true, 0, 0, true, full))
        assertFalse(BackupInitializationPolicy.wouldReplaceWithIncompleteBackup(manifest, 0, 0, setOf("doc"), emptySet()))
        assertFalse(BackupInitializationPolicy.wouldReplaceWithIncompleteBackup(null, 0, 0, emptySet(), emptySet()))
    }

    @Test fun learningLanguageControlsExplanationIndependentlyOfUi() {
        assertEquals(AppLanguage.EN, LearningLanguage.EN.proseLanguage)
        assertEquals(AppLanguage.AR, LearningLanguage.AR.proseLanguage)
        assertEquals(AppLanguage.AR, LearningLanguage.BILINGUAL.proseLanguage)
        assertTrue(AcademicLanguageConfig(learningLanguage = LearningLanguage.EN)
            .buildLearningPromptDirective().contains("English"))
    }
}
