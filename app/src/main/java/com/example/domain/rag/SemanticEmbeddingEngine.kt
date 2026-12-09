package com.example.domain.rag

import android.util.Log
import com.example.data.HybridStudyRepository
import com.example.data.ai.GeminiApiHttpException
import com.example.data.ai.GeminiDirectRestClient
import com.example.data.local.ChunkEmbeddingEntity
import com.example.data.local.PdfChunkEntity
import com.example.domain.ai.ContentHashUtil
import kotlin.math.sqrt

data class SemanticSearchOutcome(
    val scoresByChunkKey: Map<String, Double>,
    val usedRealEmbeddings: Boolean,
    val modelUsed: String = "",
    val fallbackReason: String? = null
)

/**
 * Production optional semantic embedding engine backed strictly by real Gemini `embedContent`
 * calls using ONLY live-discovered embedding models and cached in Room (`chunk_embeddings`).
 *
 * Guarantees:
 * - NEVER invents embedding model IDs.
 * - NEVER fabricates hash/random/fake vector embeddings.
 * - Gracefully degrades to lexical BM25 retrieval when offline, unauthenticated, or when
 *   no live embedding model is available for the user's API key.
 */
object SemanticEmbeddingEngine {

    private const val TAG = "SemanticEmbeddingEngine"
    private const val MAX_NEW_CHUNK_EMBEDS_PER_QUERY = 12
    private const val MAX_CANDIDATE_POOL = 24

    fun cosineSimilarity(a: FloatArray, b: FloatArray): Double {
        if (a.isEmpty() || b.isEmpty() || a.size != b.size) return 0.0
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            val av = a[i].toDouble()
            val bv = b[i].toDouble()
            dot += av * bv
            normA += av * av
            normB += bv * bv
        }
        val denom = sqrt(normA) * sqrt(normB)
        if (denom <= 1e-12 || !denom.isFinite()) return 0.0
        return (dot / denom).coerceIn(-1.0, 1.0)
    }

    fun encodeFloatVector(values: FloatArray): String =
        values.joinToString(",") { "%.5f".format(java.util.Locale.US, it) }

    fun decodeFloatVector(csv: String): FloatArray {
        val cleaned = csv.trim().removePrefix("[").removeSuffix("]")
        if (cleaned.isBlank()) return FloatArray(0)
        val parts = cleaned.split(',')
        val out = FloatArray(parts.size)
        var count = 0
        for (p in parts) {
            val v = p.trim().toFloatOrNull() ?: continue
            if (v.isFinite()) {
                out[count++] = v
            }
        }
        return if (count == out.size) out else out.copyOf(count)
    }

    /**
     * Computes semantic similarity scores between [query] and a bounded candidate set of [candidateChunks],
     * reusing Room-cached chunk embeddings whenever the chunk content hash and model match.
     */
    suspend fun scoreCandidatesSemantically(
        apiKey: String,
        subjectId: String,
        query: String,
        candidateChunks: List<PdfChunkEntity>,
        repository: HybridStudyRepository,
        scopeFileId: String? = null
    ): SemanticSearchOutcome {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            return SemanticSearchOutcome(
                scoresByChunkKey = emptyMap(),
                usedRealEmbeddings = false,
                fallbackReason = "No custom Gemini API key configured for REST embeddings; using lexical BM25 retrieval."
            )
        }
        val scopedCandidates = if (!scopeFileId.isNullOrBlank()) {
            candidateChunks.filter { it.pdfFileId == scopeFileId }
        } else {
            candidateChunks
        }
        if (query.isBlank() || scopedCandidates.isEmpty()) {
            return SemanticSearchOutcome(emptyMap(), usedRealEmbeddings = false, fallbackReason = "Empty query or candidates in document scope.")
        }

        // Embed the query first — if no live embedding model is available or quota fails, stop immediately
        val queryEmbed = try {
            GeminiDirectRestClient.embedText(
                apiKey = cleanKey,
                text = query.take(2_000),
                taskType = "RETRIEVAL_QUERY"
            )
        } catch (e: Exception) {
            Log.w(TAG, "Query embedding unavailable; falling back to lexical BM25", e)
            null
        }

        if (queryEmbed == null || queryEmbed.values.isEmpty()) {
            return SemanticSearchOutcome(
                scoresByChunkKey = emptyMap(),
                usedRealEmbeddings = false,
                fallbackReason = "Live embedding model unavailable; using lexical BM25 retrieval."
            )
        }

        val modelUsed = queryEmbed.modelUsed
        val queryVec = queryEmbed.values
        val boundedCandidates = scopedCandidates.take(MAX_CANDIDATE_POOL)

        val cachedList = runCatching {
            if (!scopeFileId.isNullOrBlank()) {
                repository.getChunkEmbeddingsForDocument(scopeFileId, modelUsed)
            } else {
                repository.getChunkEmbeddingsForSubject(subjectId, modelUsed)
            }
        }.getOrDefault(emptyList())
        val cachedByKey = cachedList.associateBy { it.chunkKey }

        val scores = linkedMapOf<String, Double>()
        val newlyComputed = mutableListOf<ChunkEmbeddingEntity>()
        var newCalls = 0

        for (chunk in boundedCandidates) {
            val chunkKey = RagRetriever.chunkStableKey(chunk)
            val contentHash = ContentHashUtil.sha256Hex(chunk.text.take(2_400))
            val cached = cachedByKey[chunkKey]

            val vector: FloatArray? = if (cached != null && cached.contentHash == contentHash && cached.dimensions == queryVec.size) {
                decodeFloatVector(cached.vectorJson)
            } else if (newCalls < MAX_NEW_CHUNK_EMBEDS_PER_QUERY) {
                newCalls++
                try {
                    val res = GeminiDirectRestClient.embedText(
                        apiKey = cleanKey,
                        text = chunk.text.take(2_200),
                        taskType = "RETRIEVAL_DOCUMENT"
                    )
                    if (res != null && res.values.size == queryVec.size) {
                        newlyComputed += ChunkEmbeddingEntity(
                            chunkKey = chunkKey,
                            chunkId = chunkKey,
                            documentId = chunk.pdfFileId,
                            subjectId = subjectId,
                            contentHash = contentHash,
                            embeddingModel = modelUsed,
                            dimensions = res.values.size,
                            vectorJson = encodeFloatVector(res.values)
                        )
                        res.values
                    } else {
                        null
                    }
                } catch (http: GeminiApiHttpException) {
                    if (http.statusCode == 429 || http.statusCode == 401 || http.statusCode == 403) {
                        Log.w(TAG, "Stopping batch chunk embedding due to HTTP ${http.statusCode}")
                        break
                    }
                    null
                } catch (e: Exception) {
                    Log.w(TAG, "Chunk embedding call skipped", e)
                    null
                }
            } else {
                null
            }

            if (vector != null && vector.size == queryVec.size) {
                val sim = cosineSimilarity(queryVec, vector)
                if (sim > 0.0) {
                    scores[chunkKey] = sim
                }
            }
        }

        if (newlyComputed.isNotEmpty()) {
            runCatching { repository.saveChunkEmbeddings(newlyComputed) }
        }

        return SemanticSearchOutcome(
            scoresByChunkKey = scores,
            usedRealEmbeddings = scores.isNotEmpty(),
            modelUsed = modelUsed,
            fallbackReason = if (scores.isEmpty()) "No candidate embeddings scored; lexical BM25 used." else null
        )
    }
}
