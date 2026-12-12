package com.example

import com.example.core.StudyErrorFormatter
import com.example.data.ai.AiErrorDiagnostics
import com.example.data.ai.AiNetworkErrorCategory
import com.example.data.ai.GeminiDirectRestClient
import com.example.data.ai.RestUsage
import com.example.domain.ai.GeminiEmptyResponseCause
import com.example.domain.ai.GeminiEmptyResponseException
import com.example.domain.ai.GeminiResponseInspector
import com.example.domain.intelligence.DeepTeachingSection
import com.example.domain.intelligence.DeepTeachingSectionCheckpointStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GeminiEmptyResponseDiagnosticsUnitTest {

    @After
    fun tearDown() {
        DeepTeachingSectionCheckpointStore.clearAll()
    }

    @Test
    fun inspectUnaryResponse_normalText_returnsUsableTextWithNoneCause() {
        val json = JSONObject(
            """
            {
              "candidates": [
                {
                  "finishReason": "STOP",
                  "content": {
                    "role": "model",
                    "parts": [
                      {"text": "Internal reasoning", "thought": true},
                      {"text": "Simple squamous epithelium lines blood vessels."}
                    ]
                  }
                }
              ]
            }
            """.trimIndent()
        )
        val inspection = GeminiResponseInspector.inspectUnaryResponse(
            root = json,
            modelId = "gemini-3-flash-preview",
            apiVersion = "v1beta",
            httpStatus = 200
        )
        assertTrue(inspection.hasUsableText)
        assertEquals(GeminiEmptyResponseCause.NONE, inspection.cause)
        assertEquals("Simple squamous epithelium lines blood vessels.", inspection.visibleText)
        assertEquals(1, inspection.thoughtPartCount)
    }

    @Test
    fun inspectUnaryResponse_emptyCandidates_classifiedAsRetryableEmptyCandidates() {
        val json = JSONObject("""{"candidates": []}""")
        val inspection = GeminiResponseInspector.inspectUnaryResponse(
            root = json,
            modelId = "gemini-3-flash-preview",
            apiVersion = "v1beta",
            httpStatus = 200
        )
        assertFalse(inspection.hasUsableText)
        assertEquals(GeminiEmptyResponseCause.EMPTY_CANDIDATES, inspection.cause)
        assertTrue(inspection.isTransientSameModelRetryable)
        assertTrue(inspection.shouldTryFallbackModel)
    }

    @Test
    fun inspectUnaryResponse_thoughtOnlyMaxTokens_triggersBudgetExpansionNotGenericError() {
        val json = JSONObject(
            """
            {
              "candidates": [
                {
                  "finishReason": "MAX_TOKENS",
                  "content": {
                    "role": "model",
                    "parts": [
                      {"text": "Let me analyze this histology slide carefully...", "thought": true}
                    ]
                  }
                }
              ]
            }
            """.trimIndent()
        )
        val inspection = GeminiResponseInspector.inspectUnaryResponse(
            root = json,
            modelId = "gemini-3-flash-preview",
            apiVersion = "v1beta",
            httpStatus = 200,
            usage = RestUsage(
                promptTokens = 1200,
                outputTokens = 0,
                totalTokens = 3248,
                thoughtsTokens = 2048,
                finishReason = "MAX_TOKENS",
                usageMetadataAvailable = true
            )
        )
        assertFalse(inspection.hasUsableText)
        assertEquals(GeminiEmptyResponseCause.THOUGHT_ONLY_MAX_TOKENS, inspection.cause)
        assertTrue(inspection.shouldRetrySameModelWithAdjustedBudget)
        assertFalse(inspection.cause.isDeterministicContentBlock)

        val ex = GeminiEmptyResponseException(inspection)
        val diag = AiErrorDiagnostics.classify(ex)
        assertEquals(AiNetworkErrorCategory.EMPTY_RESPONSE_THOUGHT_ONLY, diag.category)
        assertTrue(ex.message.orEmpty().contains("THOUGHT_ONLY_MAX_TOKENS"))
        assertTrue(ex.message.orEmpty().contains("think=2048"))
    }

    @Test
    fun inspectUnaryResponse_promptAndCandidateSafetyBlocks_classifiedAsDeterministicAndSkipUnaryRescue() {
        val promptBlockedJson = JSONObject(
            """
            {
              "promptFeedback": {
                "blockReason": "SAFETY",
                "safetyRatings": [
                  {"category": "HARM_CATEGORY_DANGEROUS_CONTENT", "probability": "HIGH", "blocked": true}
                ]
              },
              "candidates": []
            }
            """.trimIndent()
        )
        val promptInspection = GeminiResponseInspector.inspectUnaryResponse(
            root = promptBlockedJson,
            modelId = "gemini-3-flash-preview",
            apiVersion = "v1beta",
            httpStatus = 200
        )
        assertEquals(GeminiEmptyResponseCause.PROMPT_SAFETY_BLOCKED, promptInspection.cause)
        assertTrue(promptInspection.cause.isDeterministicContentBlock)
        assertTrue(promptInspection.blockedSafetyCategories.any { it.contains("DANGEROUS_CONTENT") })

        val promptEx = GeminiEmptyResponseException(promptInspection)
        assertEquals(AiNetworkErrorCategory.EMPTY_RESPONSE_BLOCKED, AiErrorDiagnostics.classify(promptEx).category)
        assertFalse(GeminiDirectRestClient.shouldAttemptUnaryRescue(promptEx, hadPartialOutput = false))

        val candidateImageSafetyJson = JSONObject(
            """
            {
              "candidates": [
                {
                  "finishReason": "IMAGE_SAFETY",
                  "safetyRatings": [
                    {"category": "HARM_CATEGORY_SEXUALLY_EXPLICIT", "probability": "MEDIUM", "blocked": true}
                  ]
                }
              ]
            }
            """.trimIndent()
        )
        val candidateInspection = GeminiResponseInspector.inspectUnaryResponse(
            root = candidateImageSafetyJson,
            modelId = "gemini-3-flash-preview",
            apiVersion = "v1beta",
            httpStatus = 200
        )
        assertEquals(GeminiEmptyResponseCause.CANDIDATE_SAFETY_BLOCKED, candidateInspection.cause)
        assertTrue(candidateInspection.cause.isDeterministicContentBlock)

        val formattedAr = StudyErrorFormatter.formatDetailedError(
            error = GeminiEmptyResponseException(candidateInspection),
            isArabic = true,
            hasCustomApiKey = true,
            fallbackAr = "فشلت القراءة البصرية",
            fallbackEn = "Vision OCR failed"
        )
        assertTrue(formattedAr.contains("IMAGE_SAFETY"))
    }

    @Test
    fun inspectUnaryResponse_recitationAndNonTextPartsOnly_areClassifiedDistinctly() {
        val recitationJson = JSONObject(
            """{"candidates": [{"finishReason": "RECITATION"}]}"""
        )
        val recInspection = GeminiResponseInspector.inspectUnaryResponse(
            root = recitationJson,
            modelId = "gemini-3-flash-preview",
            apiVersion = "v1beta",
            httpStatus = 200
        )
        assertEquals(GeminiEmptyResponseCause.RECITATION_BLOCKED, recInspection.cause)
        assertTrue(recInspection.cause.isDeterministicContentBlock)

        val nonTextJson = JSONObject(
            """
            {
              "candidates": [
                {
                  "finishReason": "STOP",
                  "content": {
                    "parts": [{"functionCall": {"name": "lookup", "args": {}}}]
                  }
                }
              ]
            }
            """.trimIndent()
        )
        val nonTextInspection = GeminiResponseInspector.inspectUnaryResponse(
            root = nonTextJson,
            modelId = "gemini-3-flash-preview",
            apiVersion = "v1beta",
            httpStatus = 200
        )
        assertEquals(GeminiEmptyResponseCause.NON_TEXT_PARTS_ONLY, nonTextInspection.cause)
        assertEquals(1, nonTextInspection.nonTextPartCount)
    }

    @Test
    fun inspectEmptyStreamCompletion_distinguishesEmptyStreamVsInterruptedStream() {
        val emptyStream = GeminiResponseInspector.inspectEmptyStreamCompletion(
            modelId = "gemini-3-flash-preview",
            apiVersion = "v1beta",
            httpStatus = 200,
            maxCandidateCount = 0,
            finishReason = "",
            promptBlockReason = "",
            blockedSafetyCategories = emptyList(),
            thoughtPartCount = 0,
            nonTextPartCount = 0,
            hasContentObject = false,
            streamEventCount = 0,
            wasInterrupted = false
        )
        assertEquals(GeminiEmptyResponseCause.EMPTY_STREAM, emptyStream.cause)
        assertTrue(emptyStream.isTransientSameModelRetryable)

        val interruptedStream = GeminiResponseInspector.inspectEmptyStreamCompletion(
            modelId = "gemini-3-flash-preview",
            apiVersion = "v1beta",
            httpStatus = 200,
            maxCandidateCount = 1,
            finishReason = "",
            promptBlockReason = "",
            blockedSafetyCategories = emptyList(),
            thoughtPartCount = 2,
            nonTextPartCount = 0,
            hasContentObject = true,
            streamEventCount = 3,
            wasInterrupted = true
        )
        assertEquals(GeminiEmptyResponseCause.INTERRUPTED_STREAM, interruptedStream.cause)
        assertTrue(GeminiDirectRestClient.shouldAttemptUnaryRescue(GeminiEmptyResponseException(interruptedStream), hadPartialOutput = false))
    }

    @Test
    fun academicSafetySettings_apiVersionExtraction_andSecretRedactionWorkCorrectly() {
        val safety: JSONArray = GeminiResponseInspector.buildAcademicSafetySettings()
        assertEquals(4, safety.length())
        for (i in 0 until safety.length()) {
            assertEquals("BLOCK_ONLY_HIGH", safety.getJSONObject(i).getString("threshold"))
        }
        assertTrue(GeminiResponseInspector.isSafetySettingsRejection("Invalid value at 'safety_settings': HARM_CATEGORY unsupported"))
        assertEquals(
            "v1beta",
            GeminiResponseInspector.extractApiVersionFromUrl("https://generativelanguage.googleapis.com/v1beta/models/gemini-3-flash:generateContent")
        )

        // Ensure secrets are redacted even if accidentally injected into a model/error field
        val leakyInspection = GeminiResponseInspector.inspectUnaryResponse(
            root = JSONObject("""{"candidates": []}"""),
            modelId = "gemini-3-flash?key=AIzaSySecretKey12345678901234567890",
            apiVersion = "v1beta",
            httpStatus = 200
        )
        val summary = leakyInspection.formatDiagnosticSummary()
        assertFalse(summary.contains("AIzaSySecretKey"))
        assertTrue(summary.contains("cause=EMPTY_CANDIDATES"))
    }

    @Test
    fun deepTeachingSectionCheckpointStore_preservesCompletedSectionsAndPreventsEmptyOrDuplicateStorage() {
        val key = DeepTeachingSectionCheckpointStore.buildKey(
            explanationId = "exp_histology_epithelium",
            sourceBlocksHash = "abc123",
            languageCode = "ar"
        )

        // Blank section must NEVER be stored as valid
        val savedEmpty = DeepTeachingSectionCheckpointStore.saveCompletedSection(
            key,
            DeepTeachingSection(
                sectionIndex = 0,
                title = "Section 1",
                pageRangeLabel = "pp.1–3",
                contentMarkdown = "   \n  ",
                coveredBlockIds = listOf("b1")
            )
        )
        assertFalse(savedEmpty)
        assertNull(DeepTeachingSectionCheckpointStore.getCompletedSection(key, 0))

        // Save sections 0 and 1 before section 2 fails with an empty Gemini response
        assertTrue(
            DeepTeachingSectionCheckpointStore.saveCompletedSection(
                key,
                DeepTeachingSection(
                    sectionIndex = 0,
                    title = "Part 1",
                    pageRangeLabel = "pp.1–5",
                    contentMarkdown = "### Epithelial Tissue Basics\nDetailed grounded explanation.",
                    coveredBlockIds = listOf("b1", "b2")
                )
            )
        )
        assertTrue(
            DeepTeachingSectionCheckpointStore.saveCompletedSection(
                key,
                DeepTeachingSection(
                    sectionIndex = 1,
                    title = "Part 2",
                    pageRangeLabel = "pp.6–10",
                    contentMarkdown = "### Glandular Epithelium\nExocrine vs endocrine glands.",
                    coveredBlockIds = listOf("b3", "b4")
                )
            )
        )

        // Simulate retry after section 2 failed: sections 0 & 1 are restored intact, no duplication on re-save
        val restored0 = DeepTeachingSectionCheckpointStore.getCompletedSection(key, 0)
        val restored1 = DeepTeachingSectionCheckpointStore.getCompletedSection(key, 1)
        val missing2 = DeepTeachingSectionCheckpointStore.getCompletedSection(key, 2)
        assertNotNull(restored0)
        assertNotNull(restored1)
        assertNull(missing2)

        // Now section 2 succeeds on retry; re-saving section 1 does not duplicate entries
        DeepTeachingSectionCheckpointStore.saveCompletedSection(key, restored1!!)
        DeepTeachingSectionCheckpointStore.saveCompletedSection(
            key,
            DeepTeachingSection(
                sectionIndex = 2,
                title = "Part 3",
                pageRangeLabel = "pp.11–15",
                contentMarkdown = "### Basement Membrane\nBasal lamina and reticular lamina.",
                coveredBlockIds = listOf("b5")
            )
        )

        val ordered = DeepTeachingSectionCheckpointStore.getCompletedSectionsOrdered(key)
        assertEquals(3, ordered.size)
        assertEquals(listOf(0, 1, 2), ordered.map { it.sectionIndex })

        // Clearing after atomic DB persistence removes checkpoint cleanly
        DeepTeachingSectionCheckpointStore.clearCheckpoint(key)
        assertTrue(DeepTeachingSectionCheckpointStore.getCompletedSectionsOrdered(key).isEmpty())
    }
}
