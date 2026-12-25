package com.example.domain.intelligence

import com.example.data.local.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Shared, read-only projection. Keep page anchors and never use a topic as evidence on its own. */
internal class SubjectKnowledge(
    private val local: StudyLocalDao,
    private val intelligence: DocumentIntelligenceDao?
) {
    suspend fun chunks(subjectId: String): List<PdfChunkEntity> = withContext(Dispatchers.Default) {
        val indexed = local.getActiveChunksForSubject(subjectId)
        val blocks = intelligence?.getUnchunkedActiveBlocks(subjectId).orEmpty().map { block ->
            PdfChunkEntity(
                subjectId = subjectId, pdfFileId = block.documentId, fileName = block.fileName,
                pageNumber = block.pageNumber, chunkIndex = block.readingOrder,
                text = block.content, normalizedText = block.content.lowercase()
            )
        }
        combineEvidence(
            indexed + blocks, local.getPagesForSubject(subjectId),
            intelligence?.getTopicsForSubject(subjectId).orEmpty()
        )
    }
}

internal fun combineEvidence(
    indexed: List<PdfChunkEntity>,
    pages: List<PdfPageEntity>,
    topics: List<KnowledgeTopicEntity>
): List<PdfChunkEntity> {
    val result = indexed.filter { it.text.isNotBlank() }.toMutableList()
    val covered = result.mapTo(hashSetOf()) { it.pdfFileId to it.pageNumber }
    for (page in pages) {
        if (page.extractedText.isBlank() || !covered.add(page.pdfFileId to page.pageNumber)) continue
        page.extractedText.chunked(1400).forEachIndexed { index, text ->
            result += PdfChunkEntity(
                subjectId = page.subjectId, pdfFileId = page.pdfFileId, fileName = page.fileName,
                pageNumber = page.pageNumber, chunkIndex = index, text = text, normalizedText = text.lowercase()
            )
        }
    }
    val labels = mutableMapOf<Pair<String, Int>, MutableSet<String>>()
    for (topic in topics) {
        for (number in Regex("[0-9]+").findAll(topic.pageNumbersJson)) {
            val page = number.value.toIntOrNull() ?: continue
            labels.getOrPut(topic.documentId to page) { linkedSetOf() }.add(topic.title)
        }
    }
    return result.sortedWith(compareBy({ it.pdfFileId }, { it.pageNumber }, { it.chunkIndex })).map {
        val context = labels[it.pdfFileId to it.pageNumber]?.take(5)?.joinToString(" • ")?.take(240)
        if (context.isNullOrBlank()) it else it.copy(
            text = "$context\n${it.text}", normalizedText = "${context.lowercase()} ${it.normalizedText}"
        )
    }
}
