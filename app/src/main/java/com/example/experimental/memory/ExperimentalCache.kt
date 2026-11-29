package com.example.experimental.memory

import com.example.experimental.providers.ExperimentalAIResponse

/**
 * Isolated LRU + TTL cache for experimental responses and embeddings.
 *
 * Completely independent from production `TopicTeachingCacheEntity` and Room database caches.
 */
class ExperimentalCache(
    private val maxResponseEntries: Int = 128,
    private val maxEmbeddingEntries: Int = 1024,
    private val responseTtlMs: Long = 30L * 60L * 1000L // 30 minutes
) {
    private data class TimedEntry<T>(
        val value: T,
        val createdAtMs: Long
    )

    private val responseCache = object : LinkedHashMap<String, TimedEntry<ExperimentalAIResponse>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TimedEntry<ExperimentalAIResponse>>?): Boolean {
            return size > maxResponseEntries
        }
    }

    private val embeddingCache = object : LinkedHashMap<String, FloatArray>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FloatArray>?): Boolean {
            return size > maxEmbeddingEntries
        }
    }

    @Synchronized
    fun getResponse(key: String, nowMs: Long = System.currentTimeMillis()): ExperimentalAIResponse? {
        val entry = responseCache[key] ?: return null
        if (nowMs - entry.createdAtMs > responseTtlMs) {
            responseCache.remove(key)
            return null
        }
        return entry.value
    }

    @Synchronized
    fun putResponse(key: String, response: ExperimentalAIResponse, nowMs: Long = System.currentTimeMillis()) {
        responseCache[key] = TimedEntry(response, nowMs)
    }

    @Synchronized
    fun getOrComputeEmbedding(chunkId: String, compute: () -> FloatArray): FloatArray {
        embeddingCache[chunkId]?.let { return it }
        val computed = compute()
        embeddingCache[chunkId] = computed
        return computed
    }

    @Synchronized
    fun clearAll() {
        responseCache.clear()
        embeddingCache.clear()
    }

    @Synchronized
    fun stats(): Map<String, Int> = mapOf(
        "cachedResponses" to responseCache.size,
        "cachedEmbeddings" to embeddingCache.size
    )
}
