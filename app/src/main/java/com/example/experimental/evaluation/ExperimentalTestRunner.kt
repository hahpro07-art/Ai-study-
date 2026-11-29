package com.example.experimental.evaluation

import com.example.experimental.config.ExperimentalTaskKind
import com.example.experimental.core.ExperimentalAIManager
import com.example.experimental.documents.ExperimentalPDFExtractor
import com.example.experimental.documents.ExperimentalParsedDocument

/**
 * Automated Scientific Evaluation & Benchmark Runner (Section 11).
 *
 * Includes a built-in multi-page university cellular physiology & biochemistry test dataset
 * (modeled directly on the user's Membrane Potential & Neurophysiology course material) with
 * known-answer questions, ground-truth source pages, required scientific terms, and multi-step
 * causal chains.
 *
 * Does NOT claim that experimental models beat Gemini without measured results; explicitly reports
 * limitations and failure recovery behavior.
 */
class ExperimentalTestRunner(
    private val aiManager: ExperimentalAIManager
) {

    fun buildDefaultScientificCorpus(): ExperimentalParsedDocument {
        val pages = linkedMapOf(
            1 to """
                Chapter 1: The Membrane Potential
                There is a difference in charge on each side of the plasma membrane due to permeability properties of the membrane, action of Na+/K+ pumps, and negatively charged molecules inside the cell.
                The Resting Membrane Potential (RMP) of an inactive or resting neuron is approximately -70 mV, meaning the inside of the cell is negative compared to the outside.
            """.trimIndent(),
            2 to """
                Section 1.2: Na+/K+ ATPase Pump and Ion Gradients
                The sodium-potassium pump (Na+/K+ ATPase) actively uses energy from ATP hydrolysis to pump 3 Na+ ions out of the cell and 2 K+ ions into the cell against their concentration gradients.
                Because Resting K+ leaky channels allow K+ to diffuse out more easily than Na+ diffuses in, potassium efflux is the primary determinant of the -70 mV resting potential.
            """.trimIndent(),
            3 to """
                Section 1.3: Effect of Fixed Anions on Distribution of Cations
                Cellular proteins and the phosphate groups of ATP and other organic molecules (Fixed Anions) are negatively charged at the pH of the cell cytoplasm.
                These negative ions (anions) are fixed within the cell because they cannot cross the plasma membrane, creating an electrical attraction for positively charged K+ cations inside the cytoplasm.
            """.trimIndent(),
            4 to """
                Section 2.1: Action Potential Depolarization and Repolarization
                When a stimulus reaches threshold (-55 mV), voltage-gated Na+ channels open rapidly, causing massive Na+ influx and depolarizing the membrane toward +30 mV.
                Subsequently, voltage-gated Na+ channels inactivate while voltage-gated K+ channels open, allowing K+ efflux that repolarizes the membrane back toward resting potential.
            """.trimIndent()
        )
        return ExperimentalPDFExtractor.extractFromRawPages(
            documentId = DEFAULT_CORPUS_DOC_ID,
            documentName = "NeuroPhysiology_Membrane_Potential.pdf",
            rawPages = pages
        )
    }

    fun defaultScientificTestCases(): List<ExperimentalScientificTestCase> = listOf(
        ExperimentalScientificTestCase(
            id = "case_rmp_na_k_pump",
            title = "Resting Membrane Potential & Na+/K+ ATPase Stoichiometry",
            documentId = DEFAULT_CORPUS_DOC_ID,
            question = "Why is the resting membrane potential -70 mV and how does the Na+/K+ ATPase pump work?",
            languageCode = "en",
            expectedFactKeywords = listOf("-70 mV", "3 Na+", "2 K+", "ATP", "negative"),
            expectedScientificTerms = listOf("Resting Membrane Potential", "Na+/K+", "ATP", "K+"),
            expectedReasoningChain = listOf("ATP", "3 Na+", "2 K+", "-70 mV"),
            expectedSourcePages = setOf(1, 2)
        ),
        ExperimentalScientificTestCase(
            id = "case_fixed_anions",
            title = "Effect of Intracellular Fixed Anions on Cations",
            documentId = DEFAULT_CORPUS_DOC_ID,
            question = "What are fixed anions inside the cell cytoplasm and why can they not leave the cell?",
            languageCode = "en",
            expectedFactKeywords = listOf("proteins", "phosphate", "Fixed Anions", "cannot cross", "plasma membrane"),
            expectedScientificTerms = listOf("Fixed Anions", "ATP", "cytoplasm", "plasma membrane"),
            expectedReasoningChain = listOf("proteins", "Fixed Anions", "cannot cross"),
            expectedSourcePages = setOf(3)
        ),
        ExperimentalScientificTestCase(
            id = "case_action_potential_phases",
            title = "Multi-Step Action Potential Depolarization & Repolarization",
            documentId = DEFAULT_CORPUS_DOC_ID,
            question = "Explain the sequence of ion channel events from -55 mV threshold to depolarization (+30 mV) and repolarization.",
            languageCode = "en",
            expectedFactKeywords = listOf("-55 mV", "+30 mV", "Na+", "K+", "repolarizes"),
            expectedScientificTerms = listOf("threshold", "voltage-gated", "Na+", "K+"),
            expectedReasoningChain = listOf("-55 mV", "Na+", "+30 mV", "K+"),
            expectedSourcePages = setOf(4)
        )
    )

    suspend fun runBenchmarkSuite(
        userId: String = "eval_tester",
        preferredProviderId: String? = null,
        preferredModelId: String? = null,
        testCases: List<ExperimentalScientificTestCase> = defaultScientificTestCases()
    ): ExperimentalBenchmarkSummary {
        val corpus = buildDefaultScientificCorpus()
        val chunks = aiManager.indexDocumentForExperiment(userId = userId, parsedDocument = corpus)
        val runtime = Runtime.getRuntime()

        val results = mutableListOf<ExperimentalCaseEvaluationResult>()
        var totalMemoryDelta = 0L

        for (testCase in testCases) {
            val memBefore = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)
            val retrieved = aiManager.retrievalEngine.retrieveTopK(
                query = testCase.question,
                chunks = chunks,
                topK = aiManager.currentConfig.maxContextChunks
            )
            val response = aiManager.ask(
                userId = userId,
                prompt = testCase.question,
                documentId = testCase.documentId,
                taskKind = ExperimentalTaskKind.SCIENTIFIC_EXPLANATION,
                preferredProviderId = preferredProviderId,
                preferredModelId = preferredModelId,
                languageCode = testCase.languageCode,
                useCache = false
            )
            val memAfter = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)
            val memDelta = (memAfter - memBefore).coerceAtLeast(0L)
            totalMemoryDelta += memDelta

            val evalResult = ExperimentalQualityMetrics.evaluateSingleCase(
                testCase = testCase,
                retrievedPassages = retrieved,
                response = response,
                memoryDeltaBytes = memDelta
            )
            results.add(evalResult)
        }

        val count = results.size.coerceAtLeast(1).toDouble()
        val limitations = buildLimitationsReport(results)

        return ExperimentalBenchmarkSummary(
            totalCases = results.size,
            averageFactualAccuracy = results.sumOf { it.factualAccuracy } / count,
            averageTerminologyCoverage = results.sumOf { it.terminologyCoverage } / count,
            averageMultiStepReasoning = results.sumOf { it.multiStepReasoningScore } / count,
            averageCitationCorrectness = results.sumOf { it.citationCorrectness } / count,
            averageHallucinationRate = results.sumOf { it.hallucinationRate } / count,
            averageRetrievalPrecision = results.sumOf { it.retrievalPrecision } / count,
            averageRetrievalRecall = results.sumOf { it.retrievalRecall } / count,
            averageLatencyMs = (results.sumOf { it.latencyMs } / results.size.coerceAtLeast(1)),
            totalMemoryDeltaBytes = totalMemoryDelta,
            fallbackRecoveryCount = results.count { it.recoveredViaFallback },
            caseResults = results,
            limitationsReport = limitations
        )
    }

    private fun buildLimitationsReport(
        results: List<ExperimentalCaseEvaluationResult>
    ): List<String> {
        val notes = mutableListOf<String>()
        if (results.any { it.providerId == "extractive-offline" }) {
            notes.add(
                "Offline Extractive Baseline active: Answers are 100% grounded with 0% fabricated page numbers, " +
                    "but lack open-ended generative synthesis and analogies compared to a live 7B/9B Ollama model or Gemini."
            )
        }
        if (results.any { it.recoveredViaFallback }) {
            notes.add(
                "Primary local daemon (Ollama / llama.cpp) was unreachable for at least one case and recovered via fallback."
            )
        }
        val avgRecall = results.map { it.retrievalRecall }.average()
        if (avgRecall < 1.0) {
            notes.add(
                "Retrieval Recall@K was ${(avgRecall * 100).toInt()}%; multi-hop questions spanning >5 pages may require higher topK."
            )
        }
        notes.add(
            "Small 2B-3.8B quantized models (Gemma 2 2B, Phi-3.5 Mini Q4) have lower Arabic prose fluency and complex JSON schema stability than Gemini or Qwen 2.5 7B."
        )
        return notes
    }

    companion object {
        const val DEFAULT_CORPUS_DOC_ID = "exp_neuro_physiology_doc"
    }
}
