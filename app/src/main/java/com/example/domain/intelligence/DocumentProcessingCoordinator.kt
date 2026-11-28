package com.example.domain.intelligence

import com.example.data.local.DocumentBlockEntity
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.SemanticChunkEntity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Per-document concurrency guard preventing overlapping OCR, Structure Extraction,
 * Knowledge Map indexing, or Cross-Linking jobs on the same document while allowing
 * distinct documents to run safely in parallel.
 */
object DocumentProcessingCoordinator {
    private val locks = ConcurrentHashMap<String, Mutex>()

    private fun mutexFor(documentId: String): Mutex =
        locks.computeIfAbsent(documentId.ifBlank { "__global__" }) { Mutex() }

    fun isLocked(documentId: String): Boolean = mutexFor(documentId).isLocked

    suspend fun <T> withDocumentLock(documentId: String, block: suspend () -> T): T {
        return mutexFor(documentId).withLock { block() }
    }

    /**
     * Attempts to run [block] exclusively for [documentId]; returns null immediately
     * if another operation is already actively mutating this document.
     */
    suspend fun <T> tryWithDocumentLock(documentId: String, block: suspend () -> T): T? {
        val mutex = mutexFor(documentId)
        if (!mutex.tryLock()) return null
        return try {
            block()
        } finally {
            mutex.unlock()
        }
    }
}

data class KnowledgeMapQualityReport(
    val isValid: Boolean,
    val emptyTopicCount: Int,
    val duplicateTopicCount: Int,
    val missingSourcePagesTopicCount: Int,
    val missingSourceBlocksTopicCount: Int,
    val unrepresentedPageNumbers: List<Int>,
    val unlinkedChunkIds: List<String>,
    val equationsInSource: Int,
    val equationsCaptured: Int,
    val tablesInSource: Int,
    val tablesCaptured: Int,
    val warnings: List<String>
)

/**
 * Deterministic scientific quality validator executed before finalizing a Knowledge Map.
 * Checks empty topics, duplicates, missing citations/blocks, unrepresented pages, and
 * equation/table preservation — flagging only affected slices without forcing full rebuilds.
 */
object KnowledgeMapQualityValidator {

    fun validate(
        pages: List<PdfPageEntity>,
        blocks: List<DocumentBlockEntity>,
        chunks: List<SemanticChunkEntity>,
        topics: List<KnowledgeTopicEntity>
    ): KnowledgeMapQualityReport {
        val warnings = mutableListOf<String>()

        val emptyTopics = topics.count { it.title.isBlank() || (it.summary.isBlank() && it.level > 0) }
        val duplicates = topics.groupBy { it.normalizedTitle }.values.sumOf { (it.size - 1).coerceAtLeast(0) }
        val validPageNums = pages.map { it.pageNumber }.toSet()
        val validBlockIds = blocks.map { it.blockId }.toSet()

        var missingPagesCount = 0
        var missingBlocksCount = 0
        val representedPages = mutableSetOf<Int>()
        val linkedChunkIds = mutableSetOf<String>()

        for (topic in topics) {
            val tPages = DocumentStructureExtractor.parseJsonIntList(topic.pageNumbersJson)
                .filter { it in validPageNums }
            val tBlocks = DocumentStructureExtractor.parseJsonStringList(topic.blockIdsJson)
                .filter { it in validBlockIds }
            val tChunks = DocumentStructureExtractor.parseJsonStringList(topic.chunkIdsJson)

            if (tPages.isEmpty()) missingPagesCount++
            if (tBlocks.isEmpty()) missingBlocksCount++
            representedPages.addAll(tPages)
            linkedChunkIds.addAll(tChunks)
        }

        val completedPages = blocks
            .filter { it.extractionStatus == BlockExtractionStatus.COMPLETED && it.content.isNotBlank() }
            .map { it.pageNumber }
            .distinct()
            .sorted()

        val unrepresentedPages = completedPages.filter { it !in representedPages }
        val unlinkedChunks = chunks.filter { it.chunkId !in linkedChunkIds }.map { it.chunkId }

        val eqBlocks = blocks.count { it.blockType == DocumentBlockType.EQUATION }
        val tableBlocks = blocks.count { it.blockType == DocumentBlockType.TABLE }
        val eqCaptured = topics.sumOf { DocumentStructureExtractor.parseJsonStringList(it.equationsJson).size }
        val tableCaptured = topics.sumOf { DocumentStructureExtractor.parseJsonStringList(it.tablesJson).size }

        if (emptyTopics > 0) warnings += "$emptyTopics topic(s) have empty titles or summaries."
        if (duplicates > 0) warnings += "$duplicates duplicate normalized topic title(s) detected."
        if (missingPagesCount > 0) warnings += "$missingPagesCount topic(s) lacked verified source page numbers."
        if (missingBlocksCount > 0) warnings += "$missingBlocksCount topic(s) lacked verified source block IDs."
        if (unrepresentedPages.isNotEmpty()) {
            warnings += "Extractable pages with no explicit topic citation: ${unrepresentedPages.take(15).joinToString(",")}"
        }
        if (eqBlocks > 0 && eqCaptured == 0) {
            warnings += "Document contains $eqBlocks equation block(s) but 0 equations were extracted into topic metadata."
        }
        if (tableBlocks > 0 && tableCaptured == 0) {
            warnings += "Document contains $tableBlocks table block(s) but 0 tables were extracted into topic metadata."
        }

        return KnowledgeMapQualityReport(
            isValid = warnings.isEmpty(),
            emptyTopicCount = emptyTopics,
            duplicateTopicCount = duplicates,
            missingSourcePagesTopicCount = missingPagesCount,
            missingSourceBlocksTopicCount = missingBlocksCount,
            unrepresentedPageNumbers = unrepresentedPages,
            unlinkedChunkIds = unlinkedChunks,
            equationsInSource = eqBlocks,
            equationsCaptured = eqCaptured,
            tablesInSource = tableBlocks,
            tablesCaptured = tableCaptured,
            warnings = warnings
        )
    }
}
