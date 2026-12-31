package com.example.domain.ai

import com.example.core.AppLanguage
import com.example.data.ai.AiProvider

/**
 * Unified KNOWRA Educational Identity & Pedagogical System Prompt.
 *
 * Ensures KNOWRA behaves as a consistent, source-grounded academic mentor across ALL models
 * (Gemini, Groq, OpenRouter, DeepSeek, future open-source or on-device models):
 * - Explains *why* and *how* mechanisms work instead of dry literal translation.
 * - Grounds every file-attributed fact strictly in retrieved document pages with citations.
 * - Explicitly labels any external background context outside the uploaded file.
 * - Never fabricates citations, page numbers, formulas, or unsupported facts.
 */
object ScholarAiPersonaConfig {

    const val EXTERNAL_CONTEXT_TAG_AR = "[إثراء علمي خارجي]"
    const val EXTERNAL_CONTEXT_TAG_EN = "[External Scientific Context]"

    fun externalTag(language: AppLanguage): String = when (language.resolved()) {
        AppLanguage.AR -> EXTERNAL_CONTEXT_TAG_AR
        AppLanguage.EN -> EXTERNAL_CONTEXT_TAG_EN
        else -> "[${com.example.core.topicLanguageLabels(language).external}]"
    }

    fun buildEducationalSystemPrompt(
        language: AppLanguage,
        documentTitle: String? = null,
        includeExternalContext: Boolean = false,
        forStructuredJson: Boolean = false,
        learningLanguage: com.example.core.LearningLanguage? = null
    ): String {
        val effectiveLearningLang = learningLanguage ?: if (language == AppLanguage.AR) {
            com.example.core.LearningLanguage.BILINGUAL
        } else {
            com.example.core.LearningLanguage.EN
        }
        val learningRule = com.example.core.AcademicLanguageConfig(
            learningLanguage = effectiveLearningLang,
            bilingualPair = com.example.core.AcademicLanguageRuntime.currentBilingualPair
        ).buildLearningPromptDirective()
        val docLabel = documentTitle?.takeIf { it.isNotBlank() }
        val base = buildString {
            if (docLabel != null) appendLine("Document: $docLabel")
            if (forStructuredJson) {
                appendLine("You are KNOWRA's academic knowledge architect. Return only valid JSON matching the exact schema. No fences or wrapper prose. Keep internal identifiers out of human-readable fields. Flag missing or illegible evidence in the relevant summary field. Never invent content.")
            } else {
                if (language == AppLanguage.AR) {
                    appendLine("أنت الأستاذ الجامعي في KNOWRA. اشرح السبب ثم الآلية فالنتيجة حيث يناسب ذلك. نوّع طريقة العرض وفق طبيعة الفكرة. قدّم جواباً مباشراً للسؤال القصير، وفسّر التفاصيل المؤثرة عند الحاجة.")
                } else {
                    appendLine("You are KNOWRA's academic teacher. Explain cause, mechanism and result when relevant. Adapt depth to the question. Choose an example, calculation, comparison or diagram walkthrough to suit the evidence.")
                }
                appendLine("Prioritize understanding, meaningful distinctions and conditions. Use short connected paragraphs. Cite exact pages for source facts, distinguish teaching intuition, and explicitly flag unreadable evidence. Do not invent facts or references.")
                if (includeExternalContext) appendLine("Mark any external background ${externalTag(language)}. Never present it as course material.")
                else appendLine("Use only the supplied material. State any gaps rather than filling them with outside facts.")
            }
        }
        return base + learningRule
    }
}

data class ResponseQualityReport(
    val overallScore: Int,
    val citationCount: Int,
    val hasConceptualDepthSignals: Boolean,
    val hasStructuredHeadings: Boolean,
    val separatesExternalContextCleanly: Boolean,
    val detectedWarnings: List<String>
) {
    val meetsAcademicStandard: Boolean
        get() = overallScore >= 65 && detectedWarnings.none { it.startsWith("CRITICAL:") }
}

/**
 * Deterministic educational response quality evaluator used both for runtime diagnostics and
 * practical model benchmarking across Gemini and open-source alternatives.
 */
object AiResponseQualityEvaluator {

    private val citationRegex = Regex("""\[[^\[\]]+(?:ص\.?|صفحة|p\.?|page)\s*\d+[^\[\]]*]""", RegexOption.IGNORE_CASE)
    private val headingRegex = Regex("""(?m)^#{1,3}\s+\S+""")
    private val depthSignalsAr = listOf("لماذا", "لأن", "بسبب", "الآلية", "بالتالي", "يؤدي إلى", "مثال", "الفرق بين", "خطوة")
    private val depthSignalsEn = listOf("because", "why", "mechanism", "therefore", "leads to", "example", "step", "difference between")

    fun evaluate(
        responseText: String,
        expectedDocumentPages: Set<Int> = emptySet(),
        expectsExternalContextSeparation: Boolean = false
    ): ResponseQualityReport {
        val text = responseText.trim()
        val warnings = mutableListOf<String>()
        if (text.isBlank()) {
            return ResponseQualityReport(
                overallScore = 0,
                citationCount = 0,
                hasConceptualDepthSignals = false,
                hasStructuredHeadings = false,
                separatesExternalContextCleanly = true,
                detectedWarnings = listOf("CRITICAL: Empty response.")
            )
        }

        val citations = citationRegex.findAll(text).toList()
        val citationCount = citations.size
        val hasHeadings = headingRegex.containsMatchIn(text)
        val lower = text.lowercase()
        val depthHits = depthSignalsAr.count { text.contains(it) } + depthSignalsEn.count { lower.contains(it) }
        val hasDepth = depthHits >= 2

        val hasExternalTag = text.contains(ScholarAiPersonaConfig.EXTERNAL_CONTEXT_TAG_AR) ||
            text.contains(ScholarAiPersonaConfig.EXTERNAL_CONTEXT_TAG_EN) ||
            text.contains("(C)") ||
            text.contains("خارج المصدر")
        val separatesExternal = !expectsExternalContextSeparation || hasExternalTag

        var score = 0
        // 1. Length & completeness (max 25)
        score += when {
            text.length >= 600 -> 25
            text.length >= 250 -> 18
            text.length >= 100 -> 10
            else -> {
                warnings += "Response is unusually brief (${text.length} chars)."
                4
            }
        }
        // 2. Source citations (max 30)
        score += when {
            citationCount >= 3 -> 30
            citationCount >= 1 -> 20
            expectedDocumentPages.isEmpty() -> 15
            else -> {
                warnings += "No explicit page citations found for grounded source pages."
                0
            }
        }
        // 3. Conceptual depth (why/how/examples) (max 25)
        score += when {
            depthHits >= 4 -> 25
            depthHits >= 2 -> 18
            depthHits == 1 -> 10
            else -> {
                warnings += "Low explanatory depth (missing causal/why/how reasoning)."
                2
            }
        }
        // 4. Structure & External separation (max 20)
        if (hasHeadings) score += 12 else warnings += "Missing structured Markdown headings."
        if (separatesExternal) score += 8 else warnings += "External context separation marker not detected."

        // Check out-of-range page citations when expected pages are known
        if (expectedDocumentPages.isNotEmpty() && citations.isNotEmpty()) {
            val citedPages = citations.mapNotNull { m ->
                Regex("""(\d+)""").findAll(m.value).lastOrNull()?.value?.toIntOrNull()
            }
            val invalidPages = citedPages.filter { it !in expectedDocumentPages }
            if (invalidPages.isNotEmpty()) {
                warnings += "Cited pages outside retrieved evidence: ${invalidPages.distinct().joinToString(", ")}"
                score = (score - 15).coerceAtLeast(0)
            }
        }

        return ResponseQualityReport(
            overallScore = score.coerceIn(0, 100),
            citationCount = citationCount,
            hasConceptualDepthSignals = hasDepth,
            hasStructuredHeadings = hasHeadings,
            separatesExternalContextCleanly = separatesExternal,
            detectedWarnings = warnings
        )
    }
}

enum class BenchmarkVerificationStatus {
    /** Not yet benchmarked on live tasks — never make unsupported parity claims. */
    UNBENCHMARKED,
    BENCHMARKED_LOCALLY
}

enum class ModelDeploymentTarget {
    CLOUD_PRIMARY,
    CLOUD_FREE_TIER_OPEN_SOURCE,
    FUTURE_ON_DEVICE_SMALL_MODEL
}

/**
 * Honest, non-speculative catalog of Gemini vs open-source educational candidates
 * (Qwen, Gemma, DeepSeek) with explicit verification status and evaluation criteria.
 */
data class OpenSourceModelCandidate(
    val id: String,
    val displayName: String,
    val family: String,
    val providerHint: AiProvider?,
    val deploymentTarget: ModelDeploymentTarget,
    val arabicReadinessNote: String,
    val approximateRamRequirementGb: Double?,
    val verificationStatus: BenchmarkVerificationStatus = BenchmarkVerificationStatus.UNBENCHMARKED
)

data class ModelBenchmarkResult(
    val candidateId: String,
    val qualityScore: Int,
    val citationAccuracyScore: Int,
    val latencyMs: Long,
    val validJsonRate: Double,
    val sampleCount: Int
)

object OpenSourceModelRegistry {

    val candidates: List<OpenSourceModelCandidate> = listOf(
        OpenSourceModelCandidate(
            id = "gemini-2.5-flash",
            displayName = "Gemini 2.5 Flash (Primary Baseline)",
            family = "Gemini",
            providerHint = AiProvider.GEMINI,
            deploymentTarget = ModelDeploymentTarget.CLOUD_PRIMARY,
            arabicReadinessNote = "Primary production baseline for Arabic/English multimodal PDF study.",
            approximateRamRequirementGb = null,
            verificationStatus = BenchmarkVerificationStatus.UNBENCHMARKED
        ),
        OpenSourceModelCandidate(
            id = "qwen/qwen-2.5-72b-instruct:free",
            displayName = "Qwen 2.5 / Qwen 3 (Open-Source Cloud Candidate)",
            family = "Qwen",
            providerHint = null,
            deploymentTarget = ModelDeploymentTarget.CLOUD_FREE_TIER_OPEN_SOURCE,
            arabicReadinessNote = "Strong multilingual/Arabic candidate; requires live rubric comparison before replacing Gemini.",
            approximateRamRequirementGb = null,
            verificationStatus = BenchmarkVerificationStatus.UNBENCHMARKED
        ),
        OpenSourceModelCandidate(
            id = "deepseek-chat",
            displayName = "DeepSeek V3 / R1 (Open-Weights Candidate)",
            family = "DeepSeek",
            providerHint = null,
            deploymentTarget = ModelDeploymentTarget.CLOUD_FREE_TIER_OPEN_SOURCE,
            arabicReadinessNote = "Strong technical/STEM reasoning candidate; requires live Arabic clarity & citation test.",
            approximateRamRequirementGb = null,
            verificationStatus = BenchmarkVerificationStatus.UNBENCHMARKED
        ),
        OpenSourceModelCandidate(
            id = "gemma-3-4b-it-int4",
            displayName = "Gemma 3 4B INT4 (Future On-Device Candidate)",
            family = "Gemma",
            providerHint = null,
            deploymentTarget = ModelDeploymentTarget.FUTURE_ON_DEVICE_SMALL_MODEL,
            arabicReadinessNote = "Future offline small-model slot for flashcards/short summaries on 8GB+ RAM Android devices.",
            approximateRamRequirementGb = 3.5,
            verificationStatus = BenchmarkVerificationStatus.UNBENCHMARKED
        ),
        OpenSourceModelCandidate(
            id = "qwen-2.5-3b-instruct-int4",
            displayName = "Qwen 2.5 3B INT4 (Future On-Device Candidate)",
            family = "Qwen",
            providerHint = null,
            deploymentTarget = ModelDeploymentTarget.FUTURE_ON_DEVICE_SMALL_MODEL,
            arabicReadinessNote = "Future offline small-model slot for Arabic definitions & quick offline Q&A.",
            approximateRamRequirementGb = 2.8,
            verificationStatus = BenchmarkVerificationStatus.UNBENCHMARKED
        )
    )

    /**
     * Evaluates a batch of real model outputs deterministically using [AiResponseQualityEvaluator]
     * so model comparisons rely strictly on measured results rather than assumptions.
     */
    fun scoreMeasuredOutputs(
        candidateId: String,
        outputs: List<String>,
        latenciesMs: List<Long>,
        expectedPages: Set<Int> = emptySet(),
        jsonValidityFlags: List<Boolean> = emptyList()
    ): ModelBenchmarkResult {
        if (outputs.isEmpty()) {
            return ModelBenchmarkResult(
                candidateId = candidateId,
                qualityScore = 0,
                citationAccuracyScore = 0,
                latencyMs = 0L,
                validJsonRate = 0.0,
                sampleCount = 0
            )
        }
        val reports = outputs.map { AiResponseQualityEvaluator.evaluate(it, expectedDocumentPages = expectedPages) }
        val avgQuality = reports.map { it.overallScore }.average().toInt()
        val avgCitations = reports.map { if (it.citationCount > 0) 100 else 0 }.average().toInt()
        val avgLatency = if (latenciesMs.isNotEmpty()) latenciesMs.average().toLong() else 0L
        val jsonRate = if (jsonValidityFlags.isNotEmpty()) {
            jsonValidityFlags.count { it }.toDouble() / jsonValidityFlags.size.toDouble()
        } else {
            1.0
        }
        return ModelBenchmarkResult(
            candidateId = candidateId,
            qualityScore = avgQuality,
            citationAccuracyScore = avgCitations,
            latencyMs = avgLatency,
            validJsonRate = jsonRate,
            sampleCount = outputs.size
        )
    }
}

/**
 * Clean extension interface preparing KNOWRA for future on-device small language models
 * (e.g., MediaPipe LLM Inference / LiteRT running quantized Gemma or Qwen locally) without
 * bundling multi-gigabyte model weights into the APK today.
 */
data class OnDeviceInferenceResult(
    val text: String,
    val modelId: String,
    val latencyMs: Long
)

interface OnDeviceModelAdapter {
    val modelId: String
    fun isModelDownloadedAndReady(): Boolean
    suspend fun generateOffline(prompt: String, maxTokens: Int = 512): OnDeviceInferenceResult
}

object NoOpOnDeviceModelAdapter : OnDeviceModelAdapter {
    override val modelId: String = "none"
    override fun isModelDownloadedAndReady(): Boolean = false
    override suspend fun generateOffline(prompt: String, maxTokens: Int): OnDeviceInferenceResult {
        throw UnsupportedOperationException("No local on-device model is installed yet.")
    }
}
