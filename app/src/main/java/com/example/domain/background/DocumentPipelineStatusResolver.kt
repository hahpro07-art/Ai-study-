package com.example.domain.background

import com.example.data.local.BackgroundTaskStatus
import com.example.data.local.DocumentCoverageEntity
import com.example.data.local.DocumentProcessingJobEntity
import com.example.data.local.PageProcessingCheckpointEntity
import com.example.data.local.PageProcessingStage
import com.example.data.local.ProcessingPipelineVersion
import com.example.domain.core.ProcessingLifecycleStatus

/**
 * Truthful, page-accurate pipeline state for a single uploaded document, combining
 * [DocumentProcessingJobEntity], per-page [PageProcessingCheckpointEntity] rows,
 * [DocumentCoverageEntity], and any active/recent [com.example.data.local.BackgroundTaskEntity].
 *
 * Guarantees:
 * - Never reports [ProcessingLifecycleStatus.COMPLETED] when pages failed, need review, or await OCR.
 * - Exposes [isSearchableNow] immediately as soon as any page is extracted/indexed so students
 *   can search completed portions while remaining pages process in the background.
 * - Displays real page counts rather than fabricated completion percentages.
 */
data class DocumentPipelineSnapshot(
    val documentId: String,
    val subjectId: String,
    val documentName: String,
    val lifecycleStatus: ProcessingLifecycleStatus,
    val totalPages: Int,
    val extractedPages: Int,
    val indexedPages: Int,
    val ocrRequiredPages: Int,
    val ocrCompletedPages: Int,
    val needsReviewPages: Int,
    val failedPages: Int,
    val pendingPages: Int,
    val isSearchableNow: Boolean,
    val canResume: Boolean,
    val warnings: List<String> = emptyList(),
    val lastError: String = "",
    val updatedAtMillis: Long = 0L
) {
    /**
     * Real fraction based on completed/indexed pages over [totalPages] (never artificially 1.0f
     * if any page failed or remains pending).
     */
    val truthfulFraction: Float
        get() {
            if (totalPages <= 0) return 0f
            val ready = maxOf(indexedPages, extractedPages).coerceAtMost(totalPages)
            return if (lifecycleStatus == ProcessingLifecycleStatus.COMPLETED) {
                1f
            } else {
                (ready.toFloat() / totalPages.toFloat()).coerceIn(0f, 0.99f)
            }
        }

    fun truthfulProgressSummary(isArabic: Boolean): String {
        val statusLabel = lifecycleStatus.label(isArabic)
        if (totalPages <= 0) return statusLabel
        val readyCount = maxOf(indexedPages, extractedPages).coerceAtMost(totalPages)
        return buildString {
            append(statusLabel)
            append(" • ")
            if (isArabic) {
                append("$readyCount / $totalPages صفحة")
                if (isSearchableNow && !lifecycleStatus.isTerminal) append(" جاهزة للبحث")
                if (failedPages > 0) append(" ($failedPages متعثرة)")
                else if (ocrRequiredPages > ocrCompletedPages) {
                    val remainingOcr = ocrRequiredPages - ocrCompletedPages
                    append(" ($remainingOcr بانتظار OCR)")
                } else if (needsReviewPages > 0) {
                    append(" ($needsReviewPages تحتاج مراجعة)")
                }
            } else {
                append("$readyCount / $totalPages pages")
                if (isSearchableNow && !lifecycleStatus.isTerminal) append(" searchable")
                if (failedPages > 0) append(" ($failedPages failed)")
                else if (ocrRequiredPages > ocrCompletedPages) {
                    val remainingOcr = ocrRequiredPages - ocrCompletedPages
                    append(" ($remainingOcr pending OCR)")
                } else if (needsReviewPages > 0) {
                    append(" ($needsReviewPages need review)")
                }
            }
        }
    }
}

object DocumentPipelineStatusResolver {

    /**
     * Resolves a truthful canonical [DocumentPipelineSnapshot] from persisted Room ledgers.
     */
    fun resolveSnapshot(
        documentId: String,
        subjectId: String,
        documentName: String,
        filePageCount: Int,
        job: DocumentProcessingJobEntity? = null,
        checkpoints: List<PageProcessingCheckpointEntity> = emptyList(),
        coverage: DocumentCoverageEntity? = null,
        activeTaskStatus: String? = null,
        activeTaskError: String = ""
    ): DocumentPipelineSnapshot {
        val totalPages = maxOf(
            filePageCount,
            job?.totalPages ?: 0,
            coverage?.totalPages ?: 0,
            checkpoints.size
        ).coerceAtLeast(0)

        val indexedFromCheckpoints = checkpoints.count {
            it.stage == PageProcessingStage.KNOWLEDGE_INDEXED && it.status == "COMPLETED"
        }
        val extractedFromCheckpoints = checkpoints.count {
            it.stage in setOf(
                PageProcessingStage.NATIVE_EXTRACTED,
                PageProcessingStage.EXTRACTION_VERIFIED,
                PageProcessingStage.OCR_COMPLETED,
                PageProcessingStage.OCR_VERIFIED,
                PageProcessingStage.STRUCTURE_EXTRACTED,
                PageProcessingStage.CHUNKS_CREATED,
                PageProcessingStage.KNOWLEDGE_INDEXED
            ) && it.status != "FAILED"
        }
        val failedFromCheckpoints = checkpoints.count { it.status == "FAILED" || it.stage == PageProcessingStage.FAILED }
        val needsReviewFromCheckpoints = checkpoints.count {
            it.status == "NEEDS_REVIEW" || it.stage == PageProcessingStage.NEEDS_REVIEW
        }
        val ocrReqFromCheckpoints = checkpoints.count {
            it.stage == PageProcessingStage.OCR_REQUIRED ||
                it.stage == PageProcessingStage.OCR_COMPLETED ||
                it.stage == PageProcessingStage.OCR_VERIFIED
        }
        val ocrDoneFromCheckpoints = checkpoints.count {
            it.stage == PageProcessingStage.OCR_COMPLETED || it.stage == PageProcessingStage.OCR_VERIFIED
        }

        val indexedPages = maxOf(indexedFromCheckpoints, job?.completedPages ?: 0).coerceAtMost(totalPages)
        val extractedPages = maxOf(extractedFromCheckpoints, coverage?.extractedPages ?: 0, indexedPages).coerceAtMost(totalPages)
        val failedPages = maxOf(failedFromCheckpoints, job?.failedPages ?: 0, coverage?.failedPages ?: 0)
        val needsReviewPages = maxOf(needsReviewFromCheckpoints, job?.needsReviewPages ?: 0)
        val ocrRequiredPages = maxOf(ocrReqFromCheckpoints, job?.ocrRequiredPages ?: 0, coverage?.ocrPendingPages ?: 0)
        val ocrCompletedPages = maxOf(ocrDoneFromCheckpoints, job?.ocrCompletedPages ?: 0, coverage?.ocrCompletedPages ?: 0)
        val ocrPendingPages = (ocrRequiredPages - ocrCompletedPages).coerceAtLeast(coverage?.ocrPendingPages ?: 0)
        val pendingPages = (totalPages - indexedPages - failedPages).coerceAtLeast(0)

        val warnings = mutableListOf<String>()
        if (failedPages > 0) warnings += "$failedPages page(s) failed extraction or indexing"
        if (ocrPendingPages > 0) warnings += "$ocrPendingPages page(s) still require OCR"
        if (needsReviewPages > 0) warnings += "$needsReviewPages page(s) flagged for review"
        if (coverage != null && !coverage.isTrulyComplete && coverage.unprocessedBlocks > 0) {
            warnings += "${coverage.unprocessedBlocks} block(s) unprocessed"
        }

        val effectiveRawStatus = resolveRawStageString(
            activeTaskStatus = activeTaskStatus,
            job = job,
            indexedPages = indexedPages,
            extractedPages = extractedPages,
            failedPages = failedPages,
            needsReviewPages = needsReviewPages,
            ocrPendingPages = ocrPendingPages,
            totalPages = totalPages
        )

        val lifecycle = ProcessingLifecycleStatus.resolveTruthfulStatus(
            rawStatus = effectiveRawStatus,
            totalPages = totalPages,
            processedPages = maxOf(indexedPages, extractedPages),
            failedPages = failedPages + needsReviewPages,
            ocrPendingPages = ocrPendingPages
        )

        val isSearchableNow = indexedPages > 0 || extractedPages > 0
        val canResume = pendingPages > 0 ||
            failedPages > 0 ||
            ocrPendingPages > 0 ||
            lifecycle == ProcessingLifecycleStatus.FAILED_RESUMABLE ||
            lifecycle == ProcessingLifecycleStatus.COMPLETED_WITH_WARNINGS ||
            lifecycle == ProcessingLifecycleStatus.PARTIALLY_READY

        return DocumentPipelineSnapshot(
            documentId = documentId,
            subjectId = subjectId,
            documentName = documentName,
            lifecycleStatus = lifecycle,
            totalPages = totalPages,
            extractedPages = extractedPages,
            indexedPages = indexedPages,
            ocrRequiredPages = ocrRequiredPages,
            ocrCompletedPages = ocrCompletedPages,
            needsReviewPages = needsReviewPages,
            failedPages = failedPages,
            pendingPages = pendingPages,
            isSearchableNow = isSearchableNow,
            canResume = canResume,
            warnings = warnings,
            lastError = activeTaskError.ifBlank { job?.lastError.orEmpty() },
            updatedAtMillis = maxOf(job?.updatedAtMillis ?: 0L, coverage?.updatedAtMillis ?: 0L)
        )
    }

    /**
     * Pure-Kotlin guard ensuring resumable background jobs NEVER re-process pages that
     * already completed cleanly with the same input hash and current pipeline version.
     */
    fun shouldSkipPageOnResume(
        checkpoint: PageProcessingCheckpointEntity?,
        expectedInputHash: String,
        currentPipelineVersion: Int = ProcessingPipelineVersion.CURRENT,
        forceReprocess: Boolean = false
    ): Boolean {
        if (forceReprocess || checkpoint == null) return false
        if (checkpoint.processingVersion != currentPipelineVersion) return false
        if (checkpoint.status != "COMPLETED") return false
        if (checkpoint.stage != PageProcessingStage.KNOWLEDGE_INDEXED &&
            checkpoint.stage != PageProcessingStage.OCR_VERIFIED
        ) {
            return false
        }
        val expected = expectedInputHash.trim()
        val stored = checkpoint.inputHash.trim()
        if (expected.isNotEmpty() && stored.isNotEmpty() && expected != stored) {
            return false
        }
        return true
    }

    /**
     * Maps worker execution warnings/failures to a truthful terminal [BackgroundTaskStatus].
     */
    fun resolveWorkerCompletionStatus(
        failedCount: Int,
        warningCount: Int = 0
    ): String = if (failedCount > 0 || warningCount > 0) {
        BackgroundTaskStatus.COMPLETED_WITH_WARNINGS
    } else {
        BackgroundTaskStatus.COMPLETED
    }

    private fun resolveRawStageString(
        activeTaskStatus: String?,
        job: DocumentProcessingJobEntity?,
        indexedPages: Int,
        extractedPages: Int,
        failedPages: Int,
        needsReviewPages: Int,
        ocrPendingPages: Int,
        totalPages: Int
    ): String {
        val normalizedTask = activeTaskStatus?.trim()?.uppercase().orEmpty()
        if (normalizedTask == BackgroundTaskStatus.RUNNING) {
            return when (job?.currentStage) {
                PageProcessingStage.OCR_REQUIRED, PageProcessingStage.NATIVE_EXTRACTED -> "EXTRACTING"
                PageProcessingStage.STRUCTURE_EXTRACTED, PageProcessingStage.CHUNKS_CREATED -> "INDEXING"
                PageProcessingStage.KNOWLEDGE_INDEXED -> "ANALYZING"
                else -> if (extractedPages > 0 || indexedPages > 0) "PARTIALLY_READY" else "EXTRACTING"
            }
        }
        if (normalizedTask == BackgroundTaskStatus.QUEUED ||
            normalizedTask == BackgroundTaskStatus.WAITING ||
            normalizedTask == BackgroundTaskStatus.RETRYING
        ) {
            return if (extractedPages > 0 || indexedPages > 0) "PARTIALLY_READY" else "WAITING"
        }
        if (normalizedTask == BackgroundTaskStatus.FAILED) {
            return if (extractedPages > 0 || indexedPages > 0) "PARTIAL" else "FAILED"
        }
        if (normalizedTask == BackgroundTaskStatus.COMPLETED_WITH_WARNINGS) {
            return "COMPLETED_WITH_WARNINGS"
        }

        val jobStatus = job?.status?.trim()?.uppercase().orEmpty()
        if (jobStatus == "FAILED") return if (indexedPages > 0 || extractedPages > 0) "PARTIAL" else "FAILED"
        if (jobStatus == "NEEDS_REVIEW" || needsReviewPages > 0) return "COMPLETED_WITH_WARNINGS"
        if (jobStatus == "COMPLETED" && failedPages == 0 && ocrPendingPages == 0 &&
            (totalPages == 0 || indexedPages >= totalPages)
        ) {
            return "COMPLETED"
        }
        if (jobStatus == "RUNNING") return "ANALYZING"
        if (jobStatus == "PARTIAL") return "PARTIAL"
        if (jobStatus == "PENDING") return if (extractedPages > 0) "PARTIALLY_READY" else "WAITING"
        if (extractedPages > 0 || indexedPages > 0) {
            return if (failedPages > 0 || ocrPendingPages > 0) "COMPLETED_WITH_WARNINGS" else "PARTIALLY_READY"
        }
        return "WAITING"
    }
}
