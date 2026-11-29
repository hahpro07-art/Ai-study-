package com.example.experimental.evaluation

import com.example.experimental.providers.ExperimentalAIResponse
import com.example.experimental.providers.ExperimentalSourcePassage

/**
 * Comprehensive Scientific Quality Evaluation Metrics (Section 11).
 *
 * Measures:
 * 1. Factual Accuracy (0.0..1.0) against known-answer scientific concepts.
 * 2. Scientific Terminology Coverage (0.0..1.0) for required English/Arabic scientific terms & ions.
 * 3. Multi-Step Reasoning Score (0.0..1.0) verifying causal chains (e.g., step 1 -> step 2 -> outcome).
 * 4. Citation Correctness (0.0..1.0) verifying that cited pages match ground-truth source pages.
 * 5. Hallucination Rate (0.0..1.0) measuring fabricated citations or unsupported numeric claims.
 * 6. Retrieval Precision@K (0.0..1.0) fraction of retrieved top-K passages from relevant target pages.
 * 7. Retrieval Recall@K (0.0..1.0) fraction of ground-truth target pages covered by top-K retrieval.
 * 8. Response Latency (`latencyMs`).
 * 9. Memory Consumption Delta (`memoryDeltaBytes`).
 * 10. Provider Failure Recovery (`recoveredViaFallback`).
 */
data class ExperimentalCaseEvaluationResult(
    val testCaseId: String,
    val title: String,
    val providerId: String,
    val modelId: String,
    val factualAccuracy: Double,
    val terminologyCoverage: Double,
    val multiStepReasoningScore: Double,
    val citationCorrectness: Double,
    val hallucinationRate: Double,
    val retrievalPrecision: Double,
    val retrievalRecall: Double,
    val latencyMs: Long,
    val memoryDeltaBytes: Long,
    val recoveredViaFallback: Boolean,
    val responsePreview: String,
    val warnings: List<String>
) {
    val compositeQualityScore: Double
        get() = (
            (factualAccuracy * 0.25) +
                (terminologyCoverage * 0.20) +
                (multiStepReasoningScore * 0.15) +
                (citationCorrectness * 0.20) +
                ((1.0 - hallucinationRate) * 0.10) +
                (retrievalRecall * 0.10)
            ).coerceIn(0.0, 1.0)
}

data class ExperimentalBenchmarkSummary(
    val totalCases: Int,
    val averageFactualAccuracy: Double,
    val averageTerminologyCoverage: Double,
    val averageMultiStepReasoning: Double,
    val averageCitationCorrectness: Double,
    val averageHallucinationRate: Double,
    val averageRetrievalPrecision: Double,
    val averageRetrievalRecall: Double,
    val averageLatencyMs: Long,
    val totalMemoryDeltaBytes: Long,
    val fallbackRecoveryCount: Int,
    val caseResults: List<ExperimentalCaseEvaluationResult>,
    val limitationsReport: List<String>
)

data class ExperimentalScientificTestCase(
    val id: String,
    val title: String,
    val documentId: String,
    val question: String,
    val languageCode: String = "ar",
    val expectedFactKeywords: List<String>,
    val expectedScientificTerms: List<String>,
    val expectedReasoningChain: List<String>,
    val expectedSourcePages: Set<Int>
)

object ExperimentalQualityMetrics {

    fun evaluateSingleCase(
        testCase: ExperimentalScientificTestCase,
        retrievedPassages: List<ExperimentalSourcePassage>,
        response: ExperimentalAIResponse,
        memoryDeltaBytes: Long
    ): ExperimentalCaseEvaluationResult {
        val textLower = normalizeScientificComparison(response.text)

        // 1. Factual accuracy
        val matchedFacts = testCase.expectedFactKeywords.count { kw ->
            textLower.contains(normalizeScientificComparison(kw))
        }
        val factualAccuracy = if (testCase.expectedFactKeywords.isEmpty()) 1.0 else {
            matchedFacts.toDouble() / testCase.expectedFactKeywords.size.toDouble()
        }

        // 2. Scientific terminology coverage
        val matchedTerms = testCase.expectedScientificTerms.count { term ->
            textLower.contains(normalizeScientificComparison(term))
        }
        val terminologyCoverage = if (testCase.expectedScientificTerms.isEmpty()) 1.0 else {
            matchedTerms.toDouble() / testCase.expectedScientificTerms.size.toDouble()
        }

        // 3. Multi-step reasoning score (checks both presence and sequential order of causal steps)
        val multiStepScore = computeMultiStepReasoningScore(
            normalizedText = textLower,
            expectedSteps = testCase.expectedReasoningChain
        )

        // 4. Retrieval Precision@K & Recall@K
        val retrievedPages = retrievedPassages.map { it.pageNumber }
        val relevantRetrievedCount = retrievedPages.count { it in testCase.expectedSourcePages }
        val retrievalPrecision = if (retrievedPages.isEmpty()) 0.0 else {
            relevantRetrievedCount.toDouble() / retrievedPages.size.toDouble()
        }
        val distinctRelevantRetrievedPages = retrievedPages.toSet().intersect(testCase.expectedSourcePages)
        val retrievalRecall = if (testCase.expectedSourcePages.isEmpty()) 1.0 else {
            distinctRelevantRetrievedPages.size.toDouble() / testCase.expectedSourcePages.size.toDouble()
        }

        // 5. Citation correctness & Hallucination rate
        val citations = response.citations
        val retrievedPageSet = retrievedPassages.map { it.pageNumber }.toSet()
        val verifiedInRetrievedOrExpected = citations.count {
            it.verifiedInSource && (it.pageNumber in retrievedPageSet || it.pageNumber in testCase.expectedSourcePages)
        }
        val citationCorrectness = if (citations.isEmpty()) {
            0.0
        } else {
            (verifiedInRetrievedOrExpected.toDouble() / citations.size.toDouble()).coerceIn(0.0, 1.0)
        }

        val unverifiedWarningCount = response.validationWarnings.count {
            it.contains("unverified citation", ignoreCase = true)
        }
        val totalCitationAttempts = citations.size + unverifiedWarningCount
        val hallucinationRate = if (totalCitationAttempts == 0) {
            if (response.text.isBlank()) 1.0 else 0.25 // Uncited prose carries partial hallucination risk
        } else {
            val badCitations = unverifiedWarningCount + citations.count { !it.verifiedInSource }
            (badCitations.toDouble() / totalCitationAttempts.toDouble()).coerceIn(0.0, 1.0)
        }

        return ExperimentalCaseEvaluationResult(
            testCaseId = testCase.id,
            title = testCase.title,
            providerId = response.providerId,
            modelId = response.modelId,
            factualAccuracy = factualAccuracy,
            terminologyCoverage = terminologyCoverage,
            multiStepReasoningScore = multiStepScore,
            citationCorrectness = citationCorrectness,
            hallucinationRate = hallucinationRate,
            retrievalPrecision = retrievalPrecision,
            retrievalRecall = retrievalRecall,
            latencyMs = response.latencyMs,
            memoryDeltaBytes = memoryDeltaBytes.coerceAtLeast(0L),
            recoveredViaFallback = response.fallbackUsed,
            responsePreview = response.text.take(360),
            warnings = response.validationWarnings
        )
    }

    private fun computeMultiStepReasoningScore(
        normalizedText: String,
        expectedSteps: List<String>
    ): Double {
        if (expectedSteps.isEmpty()) return 1.0
        var lastIndex = -1
        var presentCount = 0
        var orderedCount = 0

        for (step in expectedSteps) {
            val normStep = normalizeScientificComparison(step)
            val idx = normalizedText.indexOf(normStep)
            if (idx >= 0) {
                presentCount++
                if (idx >= lastIndex) {
                    orderedCount++
                    lastIndex = idx
                }
            }
        }
        val presenceRatio = presentCount.toDouble() / expectedSteps.size.toDouble()
        val orderRatio = orderedCount.toDouble() / expectedSteps.size.toDouble()
        return ((presenceRatio * 0.65) + (orderRatio * 0.35)).coerceIn(0.0, 1.0)
    }

    private fun normalizeScientificComparison(raw: String): String {
        return raw.lowercase()
            .replace("na⁺", "na+")
            .replace("k⁺", "k+")
            .replace("ca²⁺", "ca2+")
            .replace("cl⁻", "cl-")
            .replace("h₂o", "h2o")
            .replace(Regex("""[أإآ]"""), "ا")
            .replace("ة", "ه")
            .replace("ى", "ي")
    }
}
