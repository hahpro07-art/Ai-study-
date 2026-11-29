package com.example.experimental.documents

import com.example.experimental.providers.ExperimentalSourcePassage
import kotlin.math.ln

/**
 * Hybrid Keyword (Okapi BM25) + Dense Vector Cosine Similarity Retrieval Engine.
 *
 * Specifically designed for scientific PDFs:
 * - Preserves exact document ID, document name, page number, chunk ID, and section heading.
 * - Combines lexical BM25 precision (essential for exact ion names like `Na+/K+`, `ATP`, `-70 mV`,
 *   enzyme codes, and page-specific definitions) with dense vector semantic similarity.
 * - Boosts chunks whose `sectionHeading` matches query keywords.
 */
class ExperimentalRetrievalEngine(
    private val embeddingManager: ExperimentalEmbeddingManager = ExperimentalEmbeddingManager(),
    private val bm25Weight: Double = 0.58,
    private val semanticWeight: Double = 0.42
) {

    fun retrieveTopK(
        query: String,
        chunks: List<ExperimentalDocumentChunk>,
        topK: Int = 5,
        minScoreThreshold: Double = 0.05
    ): List<ExperimentalSourcePassage> {
        if (query.isBlank() || chunks.isEmpty() || topK <= 0) return emptyList()

        val queryEmbedding = embeddingManager.embedText(query)
        val queryTokens = tokenizeForBm25(query)

        val tokenizedDocs = chunks.map { chunk ->
            tokenizeForBm25("${chunk.sectionHeading} ${chunk.text}")
        }
        val avgDocLen = tokenizedDocs.map { it.size }.average().coerceAtLeast(1.0)

        // Compute inverse document frequency (IDF) for each query term
        val totalDocs = chunks.size.toDouble()
        val idfMap = HashMap<String, Double>()
        for (term in queryTokens) {
            val docsWithTerm = tokenizedDocs.count { it.contains(term) }.toDouble()
            val idf = ln(1.0 + (totalDocs - docsWithTerm + 0.5) / (docsWithTerm + 0.5))
            idfMap[term] = idf
        }

        // Raw BM25 scores
        val k1 = 1.5
        val b = 0.75
        val rawBm25Scores = DoubleArray(chunks.size)
        var maxBm25 = 1e-9

        for (i in chunks.indices) {
            val docTokens = tokenizedDocs[i]
            val docLen = docTokens.size.toDouble().coerceAtLeast(1.0)
            val freqMap = HashMap<String, Int>()
            for (t in docTokens) {
                freqMap[t] = (freqMap[t] ?: 0) + 1
            }

            var score = 0.0
            for (qTerm in queryTokens) {
                val tf = (freqMap[qTerm] ?: 0).toDouble()
                if (tf <= 0.0) continue
                val idf = idfMap[qTerm] ?: 0.0
                val numerator = tf * (k1 + 1.0)
                val denominator = tf + k1 * (1.0 - b + b * (docLen / avgDocLen))
                score += idf * (numerator / denominator)
            }

            // Boost if section heading directly contains query term
            val normalizedHeading = ExperimentalEmbeddingManager.normalizeScientificTokens(chunks[i].sectionHeading)
            val headingHits = queryTokens.count { normalizedHeading.contains(it) }
            score += headingHits * 0.75

            rawBm25Scores[i] = score
            if (score > maxBm25) maxBm25 = score
        }

        val scoredPassages = chunks.mapIndexed { index, chunk ->
            val normBm25 = if (maxBm25 > 1e-8) (rawBm25Scores[index] / maxBm25).coerceIn(0.0, 1.0) else 0.0
            val chunkVec = if (chunk.embedding.isNotEmpty()) {
                chunk.embedding
            } else {
                embeddingManager.embedText(chunk.text)
            }
            val cosine = ExperimentalEmbeddingManager.cosineSimilarity(queryEmbedding, chunkVec)
                .coerceAtLeast(0.0)

            val hybridScore = (bm25Weight * normBm25) + (semanticWeight * cosine)
            ExperimentalSourcePassage(
                documentId = chunk.documentId,
                documentName = chunk.documentName,
                pageNumber = chunk.pageNumber,
                chunkId = chunk.chunkId,
                sectionHeading = chunk.sectionHeading,
                text = chunk.text,
                relevanceScore = hybridScore
            )
        }

        return scoredPassages
            .filter { it.relevanceScore >= minScoreThreshold }
            .sortedByDescending { it.relevanceScore }
            .take(topK)
    }

    private fun tokenizeForBm25(text: String): List<String> {
        val normalized = ExperimentalEmbeddingManager.normalizeScientificTokens(text)
        return normalized.split(Regex("""\s+"""))
            .filter { it.length >= 2 }
    }
}
