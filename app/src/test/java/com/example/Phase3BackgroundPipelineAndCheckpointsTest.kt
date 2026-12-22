package com.example

import androidx.work.WorkInfo
import com.example.data.local.BackgroundTaskEntity
import com.example.data.local.BackgroundTaskStatus
import com.example.data.local.DocumentCoverageEntity
import com.example.data.local.DocumentProcessingJobEntity
import com.example.data.local.PageProcessingCheckpointEntity
import com.example.data.local.PageProcessingStage
import com.example.data.local.ProcessingPipelineVersion
import com.example.domain.background.BackgroundTaskCoordinator
import com.example.domain.background.DocumentPipelineStatusResolver
import com.example.domain.core.ProcessingLifecycleStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase3BackgroundPipelineAndCheckpointsTest {

    @Test
    fun resolveSnapshot_mapsAllEightTruthfulStates() {
        // 1. WAITING (no job, no pages processed yet)
        val waiting = DocumentPipelineStatusResolver.resolveSnapshot(
            documentId = "d1",
            subjectId = "s1",
            documentName = "Notes.pdf",
            filePageCount = 10
        )
        assertEquals(ProcessingLifecycleStatus.WAITING, waiting.lifecycleStatus)
        assertFalse(waiting.isSearchableNow)
        assertTrue(waiting.canResume)

        // 2. EXTRACTING (active worker, 0 extracted pages yet)
        val extracting = DocumentPipelineStatusResolver.resolveSnapshot(
            documentId = "d1",
            subjectId = "s1",
            documentName = "Notes.pdf",
            filePageCount = 10,
            activeTaskStatus = BackgroundTaskStatus.RUNNING
        )
        assertEquals(ProcessingLifecycleStatus.EXTRACTING, extracting.lifecycleStatus)
        assertFalse(extracting.isSearchableNow)

        // 3. ANALYZING (job running at KNOWLEDGE_INDEXED stage)
        val analyzing = DocumentPipelineStatusResolver.resolveSnapshot(
            documentId = "d1",
            subjectId = "s1",
            documentName = "Notes.pdf",
            filePageCount = 10,
            job = jobEntity(status = "RUNNING", stage = PageProcessingStage.KNOWLEDGE_INDEXED, completedPages = 5),
            activeTaskStatus = BackgroundTaskStatus.RUNNING
        )
        assertEquals(ProcessingLifecycleStatus.ANALYZING, analyzing.lifecycleStatus)
        assertTrue(analyzing.isSearchableNow)

        // 4. INDEXING (job running at CHUNKS_CREATED stage)
        val indexing = DocumentPipelineStatusResolver.resolveSnapshot(
            documentId = "d1",
            subjectId = "s1",
            documentName = "Notes.pdf",
            filePageCount = 10,
            job = jobEntity(status = "RUNNING", stage = PageProcessingStage.CHUNKS_CREATED, completedPages = 5),
            activeTaskStatus = BackgroundTaskStatus.RUNNING
        )
        assertEquals(ProcessingLifecycleStatus.INDEXING, indexing.lifecycleStatus)
        assertTrue(indexing.isSearchableNow)

        // 5. PARTIALLY_READY (4 of 10 pages indexed, searchable now!)
        val checkpoints = (1..4).map { page ->
            checkpoint(page = page, stage = PageProcessingStage.KNOWLEDGE_INDEXED, status = "COMPLETED")
        }
        val partial = DocumentPipelineStatusResolver.resolveSnapshot(
            documentId = "d1",
            subjectId = "s1",
            documentName = "Notes.pdf",
            filePageCount = 10,
            job = jobEntity(status = "PARTIAL", stage = PageProcessingStage.KNOWLEDGE_INDEXED, completedPages = 4),
            checkpoints = checkpoints
        )
        assertEquals(ProcessingLifecycleStatus.PARTIALLY_READY, partial.lifecycleStatus)
        assertTrue(partial.isSearchableNow)
        assertEquals(4, partial.indexedPages)
        assertEquals(6, partial.pendingPages)
        assertTrue(partial.truthfulFraction < 1f)
        assertTrue(partial.truthfulProgressSummary(isArabic = true).contains("4 / 10"))
        assertTrue(partial.truthfulProgressSummary(isArabic = true).contains("جاهزة للبحث"))

        // 6. COMPLETED (all 10 pages indexed, 0 failures, 0 OCR pending)
        val completed = DocumentPipelineStatusResolver.resolveSnapshot(
            documentId = "d1",
            subjectId = "s1",
            documentName = "Notes.pdf",
            filePageCount = 10,
            job = jobEntity(status = "COMPLETED", stage = PageProcessingStage.KNOWLEDGE_INDEXED, completedPages = 10),
            coverage = DocumentCoverageEntity(
                coverageId = "cov1",
                subjectId = "s1",
                documentId = "d1",
                documentName = "Notes.pdf",
                totalPages = 10,
                extractedPages = 10,
                indexedBlocks = 20,
                totalBlocks = 20,
                isTrulyComplete = true
            )
        )
        assertEquals(ProcessingLifecycleStatus.COMPLETED, completed.lifecycleStatus)
        assertTrue(completed.isSearchableNow)
        assertFalse(completed.canResume)
        assertEquals(1f, completed.truthfulFraction, 0.001f)
        assertTrue(completed.warnings.isEmpty())

        // 7. COMPLETED_WITH_WARNINGS (job says COMPLETED, but 2 pages failed!)
        val warned = DocumentPipelineStatusResolver.resolveSnapshot(
            documentId = "d1",
            subjectId = "s1",
            documentName = "Notes.pdf",
            filePageCount = 10,
            job = jobEntity(status = "COMPLETED", stage = PageProcessingStage.KNOWLEDGE_INDEXED, completedPages = 8, failedPages = 2)
        )
        assertEquals(ProcessingLifecycleStatus.COMPLETED_WITH_WARNINGS, warned.lifecycleStatus)
        assertTrue(warned.isSearchableNow)
        assertTrue(warned.canResume)
        assertTrue(warned.warnings.isNotEmpty())
        assertTrue(warned.truthfulFraction < 1f)
        assertTrue(warned.truthfulProgressSummary(isArabic = true).contains("2 متعثرة"))

        // 8. FAILED_RESUMABLE (0 pages extracted, failed task)
        val failed = DocumentPipelineStatusResolver.resolveSnapshot(
            documentId = "d1",
            subjectId = "s1",
            documentName = "Notes.pdf",
            filePageCount = 10,
            job = jobEntity(status = "FAILED", stage = PageProcessingStage.FAILED, completedPages = 0, failedPages = 1),
            activeTaskStatus = BackgroundTaskStatus.FAILED,
            activeTaskError = "Network timeout"
        )
        assertEquals(ProcessingLifecycleStatus.FAILED_RESUMABLE, failed.lifecycleStatus)
        assertFalse(failed.isSearchableNow)
        assertTrue(failed.canResume)
        assertEquals("Network timeout", failed.lastError)
    }

    @Test
    fun shouldSkipPageOnResume_skipsOnlyUnchangedCompletedCurrentVersionPages() {
        val valid = checkpoint(
            page = 3,
            stage = PageProcessingStage.KNOWLEDGE_INDEXED,
            status = "COMPLETED",
            inputHash = "hash_p3",
            version = ProcessingPipelineVersion.CURRENT
        )
        assertTrue(DocumentPipelineStatusResolver.shouldSkipPageOnResume(valid, expectedInputHash = "hash_p3"))
        assertFalse(DocumentPipelineStatusResolver.shouldSkipPageOnResume(valid, expectedInputHash = "hash_p3_changed"))
        assertFalse(DocumentPipelineStatusResolver.shouldSkipPageOnResume(valid, expectedInputHash = "hash_p3", forceReprocess = true))

        val oldVersion = valid.copy(processingVersion = ProcessingPipelineVersion.CURRENT - 1)
        assertFalse(DocumentPipelineStatusResolver.shouldSkipPageOnResume(oldVersion, expectedInputHash = "hash_p3"))

        val failed = valid.copy(status = "FAILED", stage = PageProcessingStage.FAILED)
        assertFalse(DocumentPipelineStatusResolver.shouldSkipPageOnResume(failed, expectedInputHash = "hash_p3"))

        val ocrPending = valid.copy(status = "PENDING", stage = PageProcessingStage.OCR_REQUIRED)
        assertFalse(DocumentPipelineStatusResolver.shouldSkipPageOnResume(ocrPending, expectedInputHash = "hash_p3"))

        assertFalse(DocumentPipelineStatusResolver.shouldSkipPageOnResume(null, expectedInputHash = "hash_p3"))
    }

    @Test
    fun resolveWorkerCompletionStatus_neverReportsCleanCompletedWhenWarningsOrFailuresExist() {
        assertEquals(
            BackgroundTaskStatus.COMPLETED,
            DocumentPipelineStatusResolver.resolveWorkerCompletionStatus(failedCount = 0, warningCount = 0)
        )
        assertEquals(
            BackgroundTaskStatus.COMPLETED_WITH_WARNINGS,
            DocumentPipelineStatusResolver.resolveWorkerCompletionStatus(failedCount = 2, warningCount = 0)
        )
        assertEquals(
            BackgroundTaskStatus.COMPLETED_WITH_WARNINGS,
            DocumentPipelineStatusResolver.resolveWorkerCompletionStatus(failedCount = 0, warningCount = 1)
        )
        assertTrue(BackgroundTaskStatus.isTerminal(BackgroundTaskStatus.COMPLETED_WITH_WARNINGS))
        assertFalse(BackgroundTaskStatus.isActive(BackgroundTaskStatus.COMPLETED_WITH_WARNINGS))
    }

    @Test
    fun offlineQueuedTask_resolvesToWaitingNotFailed_andKilledTaskReconcilesToResumable() {
        val offlineWaiting = DocumentPipelineStatusResolver.resolveSnapshot(
            documentId = "d_off",
            subjectId = "s1",
            documentName = "Offline.pdf",
            filePageCount = 15,
            job = jobEntity(status = "PENDING", stage = PageProcessingStage.REGISTERED, completedPages = 0),
            activeTaskStatus = BackgroundTaskStatus.QUEUED
        )
        assertEquals(ProcessingLifecycleStatus.WAITING, offlineWaiting.lifecycleStatus)
        assertTrue(offlineWaiting.canResume)

        val staleTime = System.currentTimeMillis() - 60_000L
        val runningTask = BackgroundTaskEntity(
            taskId = "t_kill",
            uniqueWorkKey = "guest|KNOWLEDGE_MAP_INDEX|s1|d_off|resume",
            taskType = "KNOWLEDGE_MAP_INDEX",
            subjectId = "s1",
            documentId = "d_off",
            status = BackgroundTaskStatus.RUNNING,
            progressFraction = 0.45f,
            completedItems = 7,
            totalItems = 15,
            updatedAtMillis = staleTime
        )
        val reconciled = BackgroundTaskCoordinator.reconcileStaleTasks(
            activeDbTasks = listOf(runningTask),
            workStatesByUniqueKey = mapOf(runningTask.uniqueWorkKey to WorkInfo.State.CANCELLED)
        )
        assertEquals(1, reconciled.size)
        assertEquals(BackgroundTaskStatus.FAILED, reconciled.first().status)
        assertTrue(reconciled.first().canResume)
        assertEquals(7, reconciled.first().completedItems)
    }

    private fun jobEntity(
        status: String,
        stage: String,
        completedPages: Int,
        failedPages: Int = 0,
        ocrRequiredPages: Int = 0,
        ocrCompletedPages: Int = 0
    ) = DocumentProcessingJobEntity(
        documentId = "d1",
        subjectId = "s1",
        documentName = "Notes.pdf",
        documentFingerprint = "fp1",
        currentStage = stage,
        status = status,
        totalPages = 10,
        completedPages = completedPages,
        failedPages = failedPages,
        ocrRequiredPages = ocrRequiredPages,
        ocrCompletedPages = ocrCompletedPages
    )

    private fun checkpoint(
        page: Int,
        stage: String,
        status: String,
        inputHash: String = "hash_p$page",
        version: Int = ProcessingPipelineVersion.CURRENT
    ) = PageProcessingCheckpointEntity(
        checkpointId = "d1::p$page",
        documentId = "d1",
        subjectId = "s1",
        pageNumber = page,
        stage = stage,
        status = status,
        inputHash = inputHash,
        processingVersion = version
    )
}
