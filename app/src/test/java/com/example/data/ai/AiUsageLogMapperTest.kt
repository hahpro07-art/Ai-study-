package com.example.data.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiUsageLogMapperTest {

    @Test
    fun mapsForegroundAndBackgroundUsageEventsToTheSamePersistedShape() {
        val event = AiUsageEvent(
            modelId = "gemini-3.8-flash",
            taskLabel = "DOCUMENT_SUMMARY",
            promptTokens = 120,
            outputTokens = 80,
            totalTokens = 200,
            usageMetadataAvailable = true,
            apiRequestCount = 2,
            durationMs = 1_250L,
            usedCache = true,
            reusedPreviousResult = false,
            retried = true,
            retryReason = "503",
            status = "SUCCESS",
            subjectId = "subject-1",
            requestId = "request-1",
            parentOperationId = "operation-1",
            documentId = "document-1",
            documentFingerprint = "sha256:abc",
            stage = "SUMMARY",
            pageNumbersCsv = "1,2,3",
            batchIndex = 2,
            waveIndex = 1,
            thinkingConfigLabel = "HIGH",
            transport = "DIRECT_REST",
            retryAttempt = 1,
            estimatedInputTokens = 100,
            thoughtsTokens = 10,
            cachedContentTokens = 20,
            finishReason = "STOP",
            payloadHash = "payload-hash",
            errorMessage = ""
        )

        val foreground = event.toAiUsageLogEntity(fallbackIdPrefix = "log")
        val background = event.toAiUsageLogEntity(fallbackIdPrefix = "bglog")

        assertEquals("request-1", foreground.id)
        assertEquals(foreground.copy(id = background.id, createdAtMillis = background.createdAtMillis), background)
        assertEquals("DOCUMENT_SUMMARY", foreground.operationName)
        assertEquals("subject-1", foreground.subjectId)
        assertEquals("gemini-3.8-flash", foreground.modelId)
        assertEquals(120, foreground.inputTokens)
        assertEquals(80, foreground.outputTokens)
        assertEquals(200, foreground.totalTokens)
        assertEquals(1_250L, foreground.durationMs)
        assertEquals("SUMMARY", foreground.stage)
        assertEquals("1,2,3", foreground.pageNumbersCsv)
        assertEquals("DIRECT_REST", foreground.transport)
        assertEquals(10, foreground.thoughtsTokens)
        assertEquals(20, foreground.cachedContentTokens)
        assertEquals("STOP", foreground.finishReason)
    }

    @Test
    fun generatesProviderSpecificFallbackIdOnlyWhenRequestIdIsBlank() {
        val event = AiUsageEvent(
            modelId = "gemini-3.8-flash",
            taskLabel = "VISION_OCR",
            promptTokens = 0,
            outputTokens = 0,
            totalTokens = 0,
            requestId = ""
        )

        val background = event.toAiUsageLogEntity(fallbackIdPrefix = "bglog")
        val foreground = event.toAiUsageLogEntity(fallbackIdPrefix = "log")

        assertTrue(background.id.startsWith("bglog_"))
        assertTrue(foreground.id.startsWith("log_"))
        assertTrue(background.stage.isNotBlank())
        assertTrue(foreground.stage.isNotBlank())
    }
}
