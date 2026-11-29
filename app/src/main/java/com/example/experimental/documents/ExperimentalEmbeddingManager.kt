package com.example.experimental.documents

import kotlin.math.sqrt

/**
 * Isolated Embedding & Vector Similarity Manager for the Experimental AI Engine.
 *
 * Supports:
 * 1. Deterministic, zero-cost, bilingual (Arabic + English + scientific ions/formulas) hashed
 *    word + character n-gram dense embeddings (`dimension = 256`, L2-normalized) that run
 *    in-memory on any JVM/Android device without external model weights or network calls.
 * 2. Optional pluggable external embedding delegate (e.g., local Ollama `nomic-embed-text` or
 *    `bge-m3` via `/api/embeddings`) when a local embedding server is running.
 */
fun interface ExternalEmbeddingDelegate {
    fun embed(text: String): FloatArray?
}

class ExperimentalEmbeddingManager(
    val dimension: Int = DEFAULT_EMBEDDING_DIMENSION,
    private val externalDelegate: ExternalEmbeddingDelegate? = null
) {
    init {
        require(dimension >= 32) { "Embedding dimension must be at least 32." }
    }

    fun embedText(text: String): FloatArray {
        if (text.isBlank()) return FloatArray(dimension)
        externalDelegate?.embed(text)?.takeIf { it.isNotEmpty() }?.let { return l2Normalize(it) }
        return computeDeterministicScientificEmbedding(text)
    }

    /**
     * Computes a dense L2-normalized vector combining:
     * - Word unigrams and scientific symbols (`Na⁺`, `K⁺`, `ATP`, `membrane`, `غشاء`, `جهد`)
     * - Word bigrams (preserving multi-word scientific terms like `membrane potential`, `جهد الغشاء`)
     * - Character 3-grams and 4-grams (handling Arabic morphological prefixes/suffixes and scientific roots)
     */
    private fun computeDeterministicScientificEmbedding(text: String): FloatArray {
        val vec = FloatArray(dimension)
        val normalized = normalizeScientificTokens(text)
        val tokens = normalized.split(Regex("""\s+""")).filter { it.isNotBlank() }

        // 1. Word unigrams (weight = 2.2f, boosted to 3.2f for scientific terms/formulas)
        for (token in tokens) {
            val weight = if (isScientificTermOrFormula(token)) 3.2f else 2.2f
            accumulateSignedHash(vec, "w1:$token", weight)
        }

        // 2. Word bigrams (weight = 2.6f)
        for (i in 0 until tokens.size - 1) {
            val bigram = "${tokens[i]}_${tokens[i + 1]}"
            accumulateSignedHash(vec, "w2:$bigram", 2.6f)
        }

        // 3. Character 3-grams and 4-grams across tokens (weight = 0.75f)
        for (token in tokens) {
            if (token.length >= 3) {
                for (i in 0..token.length - 3) {
                    accumulateSignedHash(vec, "c3:${token.substring(i, i + 3)}", 0.75f)
                }
            }
            if (token.length >= 4) {
                for (i in 0..token.length - 4) {
                    accumulateSignedHash(vec, "c4:${token.substring(i, i + 4)}", 0.85f)
                }
            }
        }

        return l2Normalize(vec)
    }

    private fun accumulateSignedHash(vec: FloatArray, feature: String, weight: Float) {
        val h1 = fnv1a32(feature)
        val idx = (h1 and 0x7FFFFFFF) % vec.size
        val sign = if ((h1 ushr 31) == 0) 1f else -1f
        vec[idx] += sign * weight
    }

    private fun fnv1a32(input: String): Int {
        var hash = -0x7ee3623b
        for (ch in input) {
            hash = hash xor ch.code
            hash *= 0x01000193
        }
        return hash
    }

    companion object {
        const val DEFAULT_EMBEDDING_DIMENSION = 256

        fun cosineSimilarity(a: FloatArray, b: FloatArray): Double {
            if (a.isEmpty() || b.isEmpty() || a.size != b.size) return 0.0
            var dot = 0.0
            var normA = 0.0
            var normB = 0.0
            for (i in a.indices) {
                val va = a[i].toDouble()
                val vb = b[i].toDouble()
                dot += va * vb
                normA += va * va
                normB += vb * vb
            }
            if (normA <= 1e-12 || normB <= 1e-12) return 0.0
            return (dot / (sqrt(normA) * sqrt(normB))).coerceIn(-1.0, 1.0)
        }

        fun l2Normalize(vec: FloatArray): FloatArray {
            var sumSq = 0.0
            for (v in vec) {
                sumSq += v.toDouble() * v.toDouble()
            }
            if (sumSq <= 1e-12) return vec
            val invNorm = (1.0 / sqrt(sumSq)).toFloat()
            return FloatArray(vec.size) { i -> vec[i] * invNorm }
        }

        fun normalizeScientificTokens(raw: String): String {
            return raw.lowercase()
                .replace("na⁺", "na+")
                .replace("k⁺", "k+")
                .replace("ca²⁺", "ca2+")
                .replace("cl⁻", "cl-")
                .replace("h₂o", "h2o")
                .replace(Regex("""[أإآ]"""), "ا")
                .replace("ة", "ه")
                .replace("ى", "ي")
                .replace(Regex("""[^\p{L}\p{N}+\-/]+"""), " ")
                .trim()
        }

        private fun isScientificTermOrFormula(token: String): Boolean {
            return token.any { it.isDigit() || it == '+' || it == '-' || it == '/' } ||
                token.length >= 6
        }
    }
}
