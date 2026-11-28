package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Stable, page-anchored extracted structural element from a PDF or academic document.
 * Block IDs follow deterministic formatting: `<documentId>_block_007_004` (page 7, block 4).
 */
@Entity(
    tableName = "document_blocks",
    foreignKeys = [
        ForeignKey(
            entity = PdfFileEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["documentId", "pageNumber", "readingOrder"]),
        Index(value = ["subjectId"]),
        Index(value = ["sectionId"])
    ]
)
data class DocumentBlockEntity(
    @PrimaryKey val blockId: String,
    val documentId: String,
    val subjectId: String,
    val fileName: String,
    val pageNumber: Int, // 1-based original PDF page
    val readingOrder: Int,
    val blockType: String, // HEADING, PARAGRAPH, DEFINITION, EQUATION, TABLE, FIGURE, CAPTION, LIST, OCR_PENDING, EXTRACTION_FAILED
    val sectionId: String,
    val content: String,
    val extractionStatus: String = "COMPLETED", // COMPLETED, NEEDS_OCR, FAILED
    val isIndexed: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

/**
 * Context-preserving semantic chunk grouping cohesive blocks (e.g., definition + explanation,
 * table + caption, formula + variables, scientific process steps) without breaking meaning.
 */
@Entity(
    tableName = "semantic_chunks",
    foreignKeys = [
        ForeignKey(
            entity = PdfFileEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["documentId", "chunkOrder"]),
        Index(value = ["subjectId"]),
        Index(value = ["batchIndex"])
    ]
)
data class SemanticChunkEntity(
    @PrimaryKey val chunkId: String,
    val documentId: String,
    val subjectId: String,
    val fileName: String,
    val chunkOrder: Int,
    val sectionId: String,
    val sectionTitle: String,
    val pageNumbersCsv: String, // e.g., "12,13"
    val blockIdsJson: String,   // JSON array of DocumentBlockEntity.blockId
    val content: String,
    val normalizedText: String,
    val hasTable: Boolean = false,
    val hasEquation: Boolean = false,
    val hasFigure: Boolean = false,
    val batchIndex: Int = 0,
    val isAnalyzed: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    fun pageNumbers(): List<Int> = pageNumbersCsv
        .split(",")
        .mapNotNull { it.trim().toIntOrNull() }
        .distinct()
        .sorted()
}

/**
 * Persistent Knowledge Map root record with batch-level checkpointing for resumable processing.
 */
@Entity(
    tableName = "knowledge_maps",
    indices = [
        Index(value = ["subjectId"]),
        Index(value = ["documentId"], unique = true)
    ]
)
data class KnowledgeMapEntity(
    @PrimaryKey val mapId: String,
    val subjectId: String,
    val documentId: String, // Specific PdfFileEntity.id or "SUBJECT::<subjectId>"
    val documentName: String,
    val materialHash: String,
    val status: String = "PENDING", // PENDING, IN_PROGRESS, PARTIAL, COMPLETED, FAILED
    val totalBatches: Int = 0,
    val completedBatches: Int = 0,
    val lastCompletedBatchIndex: Int = -1,
    val lastError: String = "",
    val overview: String = "",
    val totalTopics: Int = 0,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

/**
 * Hierarchical Knowledge Map node (Main Topic -> Subtopic -> Nested Concept) linking
 * across non-consecutive pages and original document blocks.
 */
@Entity(
    tableName = "knowledge_topics",
    indices = [
        Index(value = ["mapId", "level", "orderIndex"]),
        Index(value = ["subjectId"]),
        Index(value = ["documentId"]),
        Index(value = ["parentTopicId"])
    ]
)
data class KnowledgeTopicEntity(
    @PrimaryKey val topicId: String,
    val mapId: String,
    val subjectId: String,
    val documentId: String,
    val parentTopicId: String = "",
    val level: Int = 0, // 0 = Main Topic, 1 = Subtopic, 2 = Nested Concept
    val orderIndex: Int = 0,
    val title: String,
    val normalizedTitle: String,
    val summary: String = "",
    val nodeType: String = "MAIN_TOPIC", // MAIN_TOPIC, SUBTOPIC, CONCEPT, DEFINITION, PROCESS, EQUATION, TABLE, FIGURE, CLASSIFICATION, EXAMPLE, COMPARISON, CLINICAL
    val pageNumbersJson: String = "[]",     // JSON array of Ints
    val blockIdsJson: String = "[]",        // JSON array of DocumentBlockEntity.blockId
    val chunkIdsJson: String = "[]",        // JSON array of SemanticChunkEntity.chunkId
    val definitionsJson: String = "[]",     // JSON array of strings
    val terminologyJson: String = "[]",     // JSON array of strings
    val mechanismsJson: String = "[]",      // JSON array of strings
    val equationsJson: String = "[]",       // JSON array of strings
    val tablesJson: String = "[]",          // JSON array of strings
    val figuresJson: String = "[]",         // JSON array of strings
    val examplesJson: String = "[]",        // JSON array of strings
    val comparisonsJson: String = "[]",     // JSON array of strings
    val clinicalAppsJson: String = "[]",    // JSON array of strings
    val relatedTopicIdsJson: String = "[]", // JSON array of topicIds
    val crossReferencesJson: String = "[]", // JSON array of human-readable cross-chapter links
    val updatedAtMillis: Long = System.currentTimeMillis()
)

/**
 * Truthful block- and page-level Document Coverage ledger.
 * Never claims 100% completion unless every processable block is indexed or explicitly accounted for.
 */
@Entity(
    tableName = "document_coverage",
    indices = [
        Index(value = ["subjectId"]),
        Index(value = ["documentId"], unique = true)
    ]
)
data class DocumentCoverageEntity(
    @PrimaryKey val coverageId: String,
    val subjectId: String,
    val documentId: String,
    val documentName: String,
    val totalPages: Int = 0,
    val extractedPages: Int = 0,
    val ocrPendingPages: Int = 0,
    val ocrCompletedPages: Int = 0,
    val failedPages: Int = 0,
    val totalBlocks: Int = 0,
    val analyzedBlocks: Int = 0,
    val indexedBlocks: Int = 0,
    val unprocessedBlocks: Int = 0,
    val failedBlocks: Int = 0,
    val tablesProcessed: Int = 0,
    val figuresProcessed: Int = 0,
    val equationsProcessed: Int = 0,
    val isTrulyComplete: Boolean = false,
    val incompleteReasonsJson: String = "[]", // JSON array of explicit page/block gap explanations
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    val blockCoveragePercent: Int
        get() = if (totalBlocks <= 0) 0 else ((indexedBlocks * 100) / totalBlocks).coerceIn(0, 100)

    val pageCoveragePercent: Int
        get() = if (totalPages <= 0) 0 else ((extractedPages * 100) / totalPages).coerceIn(0, 100)
}

/**
 * Cached Deep Topic Explanation (Workflow B) or Complete Page Explanation (Workflow A)
 * with verified source block coverage metadata so revisits incur 0 AI calls.
 */
@Entity(
    tableName = "topic_explanations",
    indices = [
        Index(value = ["subjectId", "workflowType"]),
        Index(value = ["documentId"]),
        Index(value = ["topicId"])
    ]
)
data class TopicExplanationEntity(
    @PrimaryKey val explanationId: String,
    val subjectId: String,
    val documentId: String,
    val workflowType: String, // TOPIC or PAGE
    val topicId: String = "",
    val topicQuery: String = "",
    val pageNumber: Int = 0,
    val materialHash: String,
    val languageCode: String = "ar",
    val title: String,
    val fullMarkdown: String,
    val sectionsJson: String = "[]",
    val sourcePageNumbersJson: String = "[]",
    val retrievedBlockIdsJson: String = "[]",
    val coveredBlockIdsJson: String = "[]",
    val uncoveredReasonsJson: String = "[]",
    val coveragePercent: Int = 0,
    val modelUsed: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis()
)
