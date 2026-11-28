package com.example.domain.ai

import androidx.compose.runtime.Immutable
import com.example.data.local.AiUsageLogEntity
import com.example.data.local.DocumentCoverageEntity
import com.example.data.local.DocumentProcessingJobEntity
import com.example.data.local.KnowledgeMapEntity
import com.example.data.local.PageProcessingCheckpointEntity
import com.example.data.local.PageProcessingStage

@Immutable
data class StageTokenBreakdown(
    val stageName: String,
    val requestCount: Int,
    val totalTokens: Long,
    val inputTokens: Long,
    val outputTokens: Long,
    val thoughtsTokens: Long,
    val cachedTokens: Long,
    val failedCount: Int,
    val retryCount: Int
)

@Immutable
data class ReprocessedPageNotice(
    val documentId: String,
    val pageNumber: Int,
    val processCount: Int,
    val reason: String,
    val stage: String
)

@Immutable
data class TokenDiagnosticsSnapshot(
    val totalTokens: Long = 0L,
    val inputTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val thoughtsTokens: Long = 0L,
    val cachedTokens: Long = 0L,
    val actualTokens: Long = 0L,
    val estimatedTokens: Long = 0L,
    val totalRequests: Int = 0,
    val successfulRequests: Int = 0,
    val failedRequests: Int = 0,
    val retriedRequests: Int = 0,
    val truncatedRequests: Int = 0,
    val cacheHits: Int = 0,
    val cacheMisses: Int = 0,
    val repeatedPayloadCount: Int = 0,
    val topModelId: String = "",
    val topModelTokens: Long = 0L,
    val topStageName: String = "",
    val topStageTokens: Long = 0L,
    val mostExpensiveRequestLabel: String = "",
    val mostExpensiveRequestTokens: Int = 0,
    val stageBreakdowns: List<StageTokenBreakdown> = emptyList(),
    val reprocessedPages: List<ReprocessedPageNotice> = emptyList(),
    val avgExtractionQuality: Int = 0,
    val avgOcrConfidence: Int = 0,
    val indexedPageCount: Int = 0,
    val needsReviewPageCount: Int = 0,
    val failedPageCount: Int = 0,
    val ocrRequiredPageCount: Int = 0,
    val totalTrackedPages: Int = 0,
    val qualityWarnings: List<String> = emptyList()
)

/**
 * Pure deterministic aggregator turning persisted Room usage logs, page checkpoints,
 * and coverage metadata into a transparent Diagnostics report for ScholarAI.
 */
object TokenDiagnosticsAggregator {

    fun aggregate(
        logs: List<AiUsageLogEntity>,
        checkpoints: List<PageProcessingCheckpointEntity> = emptyList(),
        coverage: DocumentCoverageEntity? = null,
        knowledgeMap: KnowledgeMapEntity? = null,
        processingJob: DocumentProcessingJobEntity? = null
    ): TokenDiagnosticsSnapshot {
        var totalTokens = 0L
        var inputTokens = 0L
        var outputTokens = 0L
        var thoughtsTokens = 0L
        var cachedTokens = 0L
        var actualTokens = 0L
        var estimatedTokens = 0L

        var totalRequests = 0
        var successfulRequests = 0
        var failedRequests = 0
        var retriedRequests = 0
        var truncatedRequests = 0
        var cacheHits = 0
        var cacheMisses = 0

        val payloadCounts = mutableMapOf<String, Int>()
        val modelTokens = mutableMapOf<String, Long>()
        val stageGroups = mutableMapOf<String, MutableList<AiUsageLogEntity>>()
        var maxReqLog: AiUsageLogEntity? = null

        for (log in logs) {
            if (log.usedCache) {
                cacheHits++
                continue
            }
            cacheMisses++
            val reqInc = log.apiRequestCount.coerceAtLeast(1)
            totalRequests += reqInc

            val effectiveTotal = if (log.hasActualUsageMetadata) {
                log.totalTokens.coerceAtLeast(log.inputTokens + log.outputTokens + log.thoughtsTokens)
            } else {
                log.totalTokens.coerceAtLeast(log.estimatedInputTokens)
            }

            totalTokens += effectiveTotal.toLong()
            inputTokens += log.inputTokens.coerceAtLeast(0).toLong()
            outputTokens += log.outputTokens.coerceAtLeast(0).toLong()
            thoughtsTokens += log.thoughtsTokens.coerceAtLeast(0).toLong()
            cachedTokens += log.cachedContentTokens.coerceAtLeast(0).toLong()
            if (log.hasActualUsageMetadata) {
                actualTokens += effectiveTotal.toLong()
            } else {
                estimatedTokens += effectiveTotal.toLong()
            }

            val st = log.status.uppercase()
            val fin = log.finishReason.uppercase()
            if (st.contains("FAIL") || st.contains("ERROR") || st.contains("TIMEOUT")) {
                failedRequests++
            } else {
                successfulRequests++
            }
            if (log.retried || log.retryAttempt > 0) {
                retriedRequests++
            }
            if (fin.contains("MAX_TOKENS") || st.contains("TRUNCAT")) {
                truncatedRequests++
            }

            if (log.payloadHash.isNotBlank()) {
                payloadCounts[log.payloadHash] = (payloadCounts[log.payloadHash] ?: 0) + 1
            }
            if (log.modelId.isNotBlank()) {
                modelTokens[log.modelId] = (modelTokens[log.modelId] ?: 0L) + effectiveTotal.toLong()
            }

            val stageKey = log.stage.ifBlank {
                AiTaskProfile.inferFromTaskLabel(log.operationName).stageName
            }
            stageGroups.getOrPut(stageKey) { mutableListOf() }.add(log)

            if (maxReqLog == null || effectiveTotal > maxReqLog.totalTokens) {
                maxReqLog = log
            }
        }

        val repeatedPayloadCount = payloadCounts.values.sumOf { (it - 1).coerceAtLeast(0) }
        val topModel = modelTokens.maxByOrNull { it.value }

        val stageBreakdowns = stageGroups.map { (stage, items) ->
            StageTokenBreakdown(
                stageName = stage,
                requestCount = items.sumOf { it.apiRequestCount.coerceAtLeast(1) },
                totalTokens = items.sumOf {
                    if (it.hasActualUsageMetadata) it.totalTokens.toLong() else it.estimatedInputTokens.toLong()
                },
                inputTokens = items.sumOf { it.inputTokens.toLong() },
                outputTokens = items.sumOf { it.outputTokens.toLong() },
                thoughtsTokens = items.sumOf { it.thoughtsTokens.toLong() },
                cachedTokens = items.sumOf { it.cachedContentTokens.toLong() },
                failedCount = items.count { it.status.uppercase().let { s -> s.contains("FAIL") || s.contains("ERROR") } },
                retryCount = items.count { it.retried || it.retryAttempt > 0 }
            )
        }.sortedByDescending { it.totalTokens }

        val topStage = stageBreakdowns.firstOrNull()

        val reprocessed = checkpoints
            .filter { it.processCount > 1 }
            .map { cp ->
                ReprocessedPageNotice(
                    documentId = cp.documentId,
                    pageNumber = cp.pageNumber,
                    processCount = cp.processCount,
                    reason = cp.lastReprocessReason.ifBlank { "Updated content or manual rebuild" },
                    stage = cp.stage
                )
            }

        val scoredExtraction = checkpoints.filter { it.extractionQualityScore > 0 }
        val avgExtraction = if (scoredExtraction.isEmpty()) 0 else {
            scoredExtraction.sumOf { it.extractionQualityScore } / scoredExtraction.size
        }
        val scoredOcr = checkpoints.filter { it.ocrConfidence > 0 }
        val avgOcr = if (scoredOcr.isEmpty()) 0 else {
            scoredOcr.sumOf { it.ocrConfidence } / scoredOcr.size
        }
        val indexedCount = checkpoints.count { it.stage == PageProcessingStage.KNOWLEDGE_INDEXED }
        val needsReviewCount = checkpoints.count { it.status == "NEEDS_REVIEW" || it.stage == PageProcessingStage.NEEDS_REVIEW }
        val failedPageCount = checkpoints.count { it.status == "FAILED" || it.stage == PageProcessingStage.FAILED }
        val ocrRequiredCount = checkpoints.count { it.stage == PageProcessingStage.OCR_REQUIRED }

        val warnings = mutableListOf<String>()
        if (thoughtsTokens > 0 && totalTokens > 0 && (thoughtsTokens * 100L / totalTokens) >= 40L) {
            warnings += "Thinking tokens represent ${(thoughtsTokens * 100L / totalTokens)}% of total usage."
        }
        if (truncatedRequests > 0) {
            warnings += "$truncatedRequests request(s) hit MAX_TOKENS truncation."
        }
        if (repeatedPayloadCount > 0) {
            warnings += "$repeatedPayloadCount identical request payload(s) were sent more than once."
        }
        if (needsReviewCount > 0) {
            warnings += "$needsReviewCount page(s) flagged Needs Review for extraction/OCR quality."
        }
        if (failedPageCount > 0) {
            warnings += "$failedPageCount page(s) failed processing and need retry."
        }
        if (coverage != null && !coverage.isTrulyComplete) {
            warnings += "Document coverage is partial (${coverage.blockCoveragePercent}% blocks, ${coverage.pageCoveragePercent}% pages)."
        }
        if (knowledgeMap != null && knowledgeMap.lastError.isNotBlank()) {
            warnings += "Knowledge Map notice: ${knowledgeMap.lastError.take(120)}"
        }
        if (processingJob != null && processingJob.lastError.isNotBlank()) {
            warnings += "Processing job notice: ${processingJob.lastError.take(120)}"
        }

        return TokenDiagnosticsSnapshot(
            totalTokens = totalTokens,
            inputTokens = inputTokens,
            outputTokens = outputTokens,
            thoughtsTokens = thoughtsTokens,
            cachedTokens = cachedTokens,
            actualTokens = actualTokens,
            estimatedTokens = estimatedTokens,
            totalRequests = totalRequests,
            successfulRequests = successfulRequests,
            failedRequests = failedRequests,
            retriedRequests = retriedRequests,
            truncatedRequests = truncatedRequests,
            cacheHits = cacheHits,
            cacheMisses = cacheMisses,
            repeatedPayloadCount = repeatedPayloadCount,
            topModelId = topModel?.key.orEmpty(),
            topModelTokens = topModel?.value ?: 0L,
            topStageName = topStage?.stageName.orEmpty(),
            topStageTokens = topStage?.totalTokens ?: 0L,
            mostExpensiveRequestLabel = maxReqLog?.operationName.orEmpty(),
            mostExpensiveRequestTokens = maxReqLog?.totalTokens ?: 0,
            stageBreakdowns = stageBreakdowns,
            reprocessedPages = reprocessed,
            avgExtractionQuality = avgExtraction,
            avgOcrConfidence = avgOcr,
            indexedPageCount = indexedCount,
            needsReviewPageCount = needsReviewCount,
            failedPageCount = failedPageCount,
            ocrRequiredPageCount = ocrRequiredCount,
            totalTrackedPages = checkpoints.size.coerceAtLeast(coverage?.totalPages ?: 0),
            qualityWarnings = warnings
        )
    }
}
