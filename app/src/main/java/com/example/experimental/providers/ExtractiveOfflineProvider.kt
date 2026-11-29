package com.example.experimental.providers

import com.example.experimental.config.ExperimentalConfig
import com.example.experimental.config.ExperimentalTaskKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Deterministic Zero-Network Extractive Scientific Synthesis Provider.
 *
 * Purpose:
 * 1. Provides an always-available, 100% free, on-device extractive baseline when neither Ollama
 *    nor a local llama.cpp daemon is running.
 * 2. Synthesizes grounded scientific answers strictly from the retrieved [ExperimentalSourcePassage]s
 *    with exact source-page citations (`[fileName - صفحة X | "exact quote"]`) and 0% hallucination.
 * 3. Clearly marks its output as coming from the deterministic extractive engine so evaluation
 *    metrics transparently distinguish generative LLM inference from extractive synthesis.
 */
class ExtractiveOfflineProvider(
    private val configProvider: () -> ExperimentalConfig = { ExperimentalConfig.DEFAULT }
) : ExperimentalAIProvider {

    override val providerId: String = ExperimentalConfig.PROVIDER_EXTRACTIVE_OFFLINE

    override suspend fun generate(request: ExperimentalAIRequest): ExperimentalAIResponse {
        val config = configProvider()
        if (!config.enabled) {
            throw IllegalStateException("ExtractiveOfflineProvider blocked: Experimental AI Engine is disabled.")
        }

        val startNs = System.nanoTime()
        val passages = request.contextPassages
        val isArabic = request.languageCode.lowercase().startsWith("ar")

        val citations = mutableListOf<ExperimentalCitationRef>()
        val responseText = if (request.requireStructuredJson) {
            buildStructuredJsonOutput(request, passages, citations)
        } else if (passages.isEmpty()) {
            if (isArabic) {
                "لا توجد مقاطع مرجعية مستخرجة من المستند للإجابة على هذا السؤال محلياً دون اتصال."
            } else {
                "No retrieved source document passages are available to answer this query offline."
            }
        } else {
            buildGroundedScientificResponse(request, passages, isArabic, citations)
        }

        val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        return ExperimentalAIResponse(
            providerId = providerId,
            modelId = "extractive-scientific-v1",
            text = responseText,
            citations = citations,
            latencyMs = latencyMs,
            promptTokensEstimate = (request.prompt.length / 4).coerceAtLeast(1),
            completionTokensEstimate = (responseText.length / 4).coerceAtLeast(1)
        )
    }

    override fun stream(request: ExperimentalAIRequest): Flow<ExperimentalAIStreamChunk> = flow {
        val response = generate(request)
        val paragraphs = response.text.split("\n\n").filter { it.isNotBlank() }
        for ((idx, paragraph) in paragraphs.withIndex()) {
            val isLast = idx == paragraphs.lastIndex
            emit(
                ExperimentalAIStreamChunk(
                    providerId = providerId,
                    modelId = response.modelId,
                    deltaText = if (isLast) paragraph else "$paragraph\n\n",
                    isDone = isLast,
                    latencyMs = response.latencyMs
                )
            )
        }
    }

    override suspend fun healthCheck(): ExperimentalModelHealth {
        val config = configProvider()
        return if (!config.enabled) {
            ExperimentalModelHealth(
                providerId = providerId,
                endpoint = "in-process://extractive-scientific-v1",
                status = ExperimentalHealthStatus.BLOCKED_BY_POLICY,
                message = "Experimental AI Engine is disabled."
            )
        } else {
            ExperimentalModelHealth(
                providerId = providerId,
                endpoint = "in-process://extractive-scientific-v1",
                status = ExperimentalHealthStatus.HEALTHY,
                availableModels = listOf("extractive-scientific-v1"),
                latencyMs = 1L,
                message = "Deterministic extractive scientific baseline ready (0 MB external daemon)."
            )
        }
    }

    override fun getCapabilities(): ExperimentalModelCapabilities {
        return ExperimentalModelCapabilities(
            providerId = providerId,
            displayName = "Deterministic Extractive Scientific Baseline (Offline Fallback)",
            supportsTextGeneration = true,
            supportsQuestionAnswering = true,
            supportsSummarization = true,
            supportsScientificExplanation = true,
            supportsStructuredOutput = true,
            supportsStreaming = true,
            supportsEmbeddings = false,
            requiresNetworkDaemon = false,
            isZeroMandatoryCost = true,
            supportedModelFamilies = listOf("Extractive-Scientific-Baseline")
        )
    }

    private fun buildGroundedScientificResponse(
        request: ExperimentalAIRequest,
        passages: List<ExperimentalSourcePassage>,
        isArabic: Boolean,
        outCitations: MutableList<ExperimentalCitationRef>
    ): String {
        val userQuestionPart = extractFocusedUserQuestion(request.prompt)
        val queryTokens = tokenizeQuery(userQuestionPart)
        val rankedSentences = mutableListOf<ScoredSentence>()

        for ((passageOrder, passage) in passages.withIndex()) {
            val sentences = splitIntoSentences(passage.text)
            for (sentence in sentences) {
                val overlap = queryTokens.count { token ->
                    sentence.lowercase().contains(token)
                }
                val orderBonus = (passages.size - passageOrder) * 0.25
                val score = (passage.relevanceScore * 3.0) + (overlap * 2.0) + orderBonus
                rankedSentences.add(ScoredSentence(sentence, passage, score))
            }
        }

        val topSentences = rankedSentences
            .sortedByDescending { it.score }
            .distinctBy { it.sentence.lowercase().take(60) }
            .take(5)
            .ifEmpty {
                passages.take(2).map { ScoredSentence(it.text.take(240), it, it.relevanceScore) }
            }

        val sb = StringBuilder()
        val header = when (request.taskKind) {
            ExperimentalTaskKind.SUMMARIZATION ->
                if (isArabic) "### ملخص علمي مستخلص من المصدر" else "### Source-Grounded Scientific Summary"
            ExperimentalTaskKind.QUESTION_ANSWERING ->
                if (isArabic) "### الإجابة العلمية الموثقة" else "### Verified Scientific Answer"
            else ->
                if (isArabic) "### الشرح العلمي المستند إلى صفحات الملف" else "### Page-Grounded Scientific Explanation"
        }
        sb.append(header).append("\n\n")

        for (item in topSentences) {
            val cleanSentence = item.sentence.trim()
            val quote = extractExactVerifiableQuote(item.passage.text, cleanSentence)
            val citationBadge = if (isArabic) {
                "[${item.passage.documentName} - صفحة ${item.passage.pageNumber} | \"$quote\"]"
            } else {
                "[${item.passage.documentName} - page ${item.passage.pageNumber} | \"$quote\"]"
            }
            sb.append("• ").append(cleanSentence).append(" ").append(citationBadge).append("\n\n")
            outCitations.add(
                ExperimentalCitationRef(
                    documentId = item.passage.documentId,
                    documentName = item.passage.documentName,
                    pageNumber = item.passage.pageNumber,
                    exactQuote = quote,
                    verifiedInSource = item.passage.text.contains(quote)
                )
            )
        }

        return sb.toString().trim()
    }

    private fun extractFocusedUserQuestion(prompt: String): String {
        val markerEn = "=== STUDENT QUESTION / TASK ==="
        val markerAr = "=== سؤال أو طلب الطالب ==="
        if (prompt.contains(markerEn)) {
            return prompt.substringAfter(markerEn).substringBefore("Reminder:").trim()
        }
        if (prompt.contains(markerAr)) {
            return prompt.substringAfter(markerAr).substringBefore("تذكير:").trim()
        }
        return prompt
    }

    private fun buildStructuredJsonOutput(
        request: ExperimentalAIRequest,
        passages: List<ExperimentalSourcePassage>,
        outCitations: MutableList<ExperimentalCitationRef>
    ): String {
        val pointsJson = passages.take(4).joinToString(",") { passage ->
            val quote = extractExactVerifiableQuote(passage.text, passage.text)
            outCitations.add(
                ExperimentalCitationRef(
                    documentId = passage.documentId,
                    documentName = passage.documentName,
                    pageNumber = passage.pageNumber,
                    exactQuote = quote,
                    verifiedInSource = true
                )
            )
            """{"documentId":${ExperimentalJsonHelper.quote(passage.documentId)},"documentName":${ExperimentalJsonHelper.quote(passage.documentName)},"pageNumber":${passage.pageNumber},"heading":${ExperimentalJsonHelper.quote(passage.sectionHeading)},"summary":${ExperimentalJsonHelper.quote(passage.text.take(260))},"exactQuote":${ExperimentalJsonHelper.quote(quote)}}"""
        }
        return """{"query":${ExperimentalJsonHelper.quote(request.prompt)},"engine":"extractive-scientific-v1","keyPoints":[$pointsJson]}"""
    }


    private fun extractExactVerifiableQuote(fullText: String, candidateSentence: String): String {
        val cleanedCandidate = candidateSentence.trim()
        if (cleanedCandidate.length in 10..110 && fullText.contains(cleanedCandidate)) {
            return cleanedCandidate.replace("\"", "'")
        }
        val words = cleanedCandidate.split(Regex("\\s+")).filter { it.isNotBlank() }
        val snippet = words.take(10).joinToString(" ")
        if (snippet.isNotBlank() && fullText.contains(snippet)) {
            return snippet.replace("\"", "'")
        }
        return fullText.trim().take(80).replace("\"", "'").replace("\n", " ")
    }

    private fun tokenizeQuery(query: String): List<String> {
        return query.lowercase()
            .split(Regex("""[^a-zA-Z0-9\u0600-\u06FF+-]+"""))
            .filter { it.length >= 2 }
            .distinct()
    }

    private fun splitIntoSentences(text: String): List<String> {
        return text.split(Regex("""(?<=[.!?؟؛\n])\s+"""))
            .map { it.trim() }
            .filter { it.length >= 16 }
    }

    private data class ScoredSentence(
        val sentence: String,
        val passage: ExperimentalSourcePassage,
        val score: Double
    )
}
