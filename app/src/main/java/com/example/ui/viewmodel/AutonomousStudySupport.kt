package com.example.ui.viewmodel

import com.example.data.ai.TopicCoverageStatus
import com.example.data.local.CourseTopicEntity
import com.example.domain.rag.RagRetriever
import org.json.JSONArray

internal fun selectChunksForTopic(
    allChunks: List<com.example.data.local.PdfChunkEntity>,
    topic: CourseTopicEntity,
    studentInput: String?
): List<com.example.data.local.PdfChunkEntity> {
    val pageFiltered = allChunks.filter { c ->
        val fileMatch = topic.sourceFileName.isBlank() ||
            c.fileName.equals(topic.sourceFileName, ignoreCase = true) ||
            c.fileName.contains(topic.sourceFileName.removeSuffix(".pdf"), ignoreCase = true)
        fileMatch && c.pageNumber in topic.startPage..topic.endPage
    }
    val query = listOfNotNull(topic.topicTitle, studentInput).joinToString(" ")
    val semantic = RagRetriever.retrieveRelevantChunks(allChunks, query, scopeFileId = null, topK = 5)
    return (pageFiltered + semantic).distinctBy { "${it.pdfFileId}_${it.pageNumber}_${it.chunkIndex}" }.take(8)
}

internal fun computeAutonomousCoveragePercent(topics: List<CourseTopicEntity>): Int {
    if (topics.isEmpty()) return 0
    val total = topics.size * 100
    val earned = topics.sumOf { t ->
        when (TopicCoverageStatus.fromKey(t.coverageStatus)) {
            TopicCoverageStatus.MASTERED -> 100
            TopicCoverageStatus.IN_PROGRESS -> ((t.objectivesCoveredCount.toFloat() / t.objectivesTotalCount.coerceAtLeast(1)) * 85f).toInt().coerceIn(15, 85)
            else -> 0
        }
    }
    return ((earned * 100) / total).coerceIn(0, 100)
}

internal fun encodeStringList(items: List<String>): String {
    val arr = JSONArray()
    items.forEach { arr.put(it) }
    return arr.toString()
}

internal fun parseJsonStringList(raw: String): List<String> = runCatching {
    val arr = JSONArray(raw)
    (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf { s -> s.isNotEmpty() } }
}.getOrDefault(emptyList())
