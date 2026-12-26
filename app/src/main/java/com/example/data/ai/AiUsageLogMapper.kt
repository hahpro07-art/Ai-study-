package com.example.data.ai

import com.example.data.local.AiUsageLogEntity
import com.example.domain.ai.AiTaskProfile
import java.util.UUID

/**
 * Single mapping boundary from an AI request event to its persisted diagnostic record.
 *
 * Foreground and WorkManager execution must persist the same telemetry shape; only the
 * fallback ID prefix differs so existing log IDs remain easy to distinguish.
 */
internal fun AiUsageEvent.toAiUsageLogEntity(fallbackIdPrefix: String = "log"): AiUsageLogEntity {
    val safePrefix = fallbackIdPrefix.trim().ifBlank { "log" }
    val persistedId = requestId.ifBlank {
        "${safePrefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
    }
    return AiUsageLogEntity(
        id = persistedId,
        operationName = taskLabel,
        subjectId = subjectId,
        modelId = modelId,
        apiRequestCount = apiRequestCount,
        inputTokens = promptTokens,
        outputTokens = outputTokens,
        totalTokens = totalTokens,
        hasActualUsageMetadata = usageMetadataAvailable,
        durationMs = durationMs,
        usedCache = usedCache,
        reusedPreviousResult = reusedPreviousResult,
        retried = retried,
        retryReason = retryReason,
        status = status,
        requestId = requestId,
        parentOperationId = parentOperationId,
        documentId = documentId,
        documentFingerprint = documentFingerprint,
        stage = stage.ifBlank { AiTaskProfile.inferFromTaskLabel(taskLabel).stageName },
        pageNumbersCsv = pageNumbersCsv,
        batchIndex = batchIndex,
        waveIndex = waveIndex,
        thinkingConfigLabel = thinkingConfigLabel,
        transport = transport,
        retryAttempt = retryAttempt,
        estimatedInputTokens = estimatedInputTokens,
        thoughtsTokens = thoughtsTokens,
        cachedContentTokens = cachedContentTokens,
        finishReason = finishReason,
        payloadHash = payloadHash,
        errorMessage = errorMessage
    )
}
