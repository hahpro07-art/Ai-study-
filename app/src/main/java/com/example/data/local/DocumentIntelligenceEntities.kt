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
 * Strictly anchored to (documentId, topicId) so explanations from one file never leak into another.
 */
@Entity(
    tableName = "topic_explanations",
    indices = [
        Index(value = ["subjectId", "workflowType"]),
        Index(value = ["documentId"]),
        Index(value = ["topicId"]),
        Index(value = ["documentId", "topicId", "workflowType"])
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
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val versionNumber: Int = 1,
    val totalVersions: Int = 1,
    val providerUsed: String = "GEMINI",
    val createdAtMillis: Long = updatedAtMillis,
    val regenerationReason: String = ""
)

/**
 * Immutable historical version snapshot of a Deep Topic or Complete Page explanation.
 * Re-explaining a topic creates a new version (v2, v3, ...) without ever deleting earlier versions,
 * strictly isolated by (documentId, topicId).
 */
@Entity(
    tableName = "topic_explanation_versions",
    indices = [
        Index(value = ["explanationId", "versionNumber"], unique = true),
        Index(value = ["documentId", "topicId", "versionNumber"]),
        Index(value = ["subjectId"])
    ]
)
data class TopicExplanationVersionEntity(
    @PrimaryKey val versionId: String, // "${explanationId}::v${versionNumber}"
    val explanationId: String,
    val subjectId: String,
    val documentId: String,
    val topicId: String = "",
    val topicTitle: String,
    val workflowType: String = "TOPIC", // TOPIC or PAGE
    val versionNumber: Int = 1,
    val languageCode: String = "ar",
    val fullMarkdown: String,
    val sectionsJson: String = "[]",
    val sourcePageNumbersJson: String = "[]",
    val retrievedBlockIdsJson: String = "[]",
    val coveredBlockIdsJson: String = "[]",
    val uncoveredReasonsJson: String = "[]",
    val coveragePercent: Int = 0,
    val providerUsed: String = "GEMINI",
    val modelUsed: String = "",
    val regenerationReason: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

object ProcessingPipelineVersion {
    const val CURRENT: Int = 2
}

object PageProcessingStage {
    const val REGISTERED = "REGISTERED"
    const val NATIVE_EXTRACTED = "NATIVE_EXTRACTED"
    const val EXTRACTION_VERIFIED = "EXTRACTION_VERIFIED"
    const val OCR_REQUIRED = "OCR_REQUIRED"
    const val OCR_COMPLETED = "OCR_COMPLETED"
    const val OCR_VERIFIED = "OCR_VERIFIED"
    const val STRUCTURE_EXTRACTED = "STRUCTURE_EXTRACTED"
    const val CHUNKS_CREATED = "CHUNKS_CREATED"
    const val KNOWLEDGE_INDEXED = "KNOWLEDGE_INDEXED"
    const val FAILED = "FAILED"
    const val NEEDS_REVIEW = "NEEDS_REVIEW"
}

/**
 * Deterministic per-page checkpoint ledger keyed strictly by (documentId, pageNumber).
 * NEVER relies on Gemini's pageNumbersJson citations to decide whether a page was already indexed.
 */
@Entity(
    tableName = "page_processing_checkpoints",
    indices = [
        Index(value = ["documentId", "pageNumber"], unique = true),
        Index(value = ["subjectId"]),
        Index(value = ["stage"])
    ]
)
data class PageProcessingCheckpointEntity(
    @PrimaryKey val checkpointId: String, // "${documentId}::p${pageNumber}"
    val documentId: String,
    val subjectId: String,
    val pageNumber: Int,
    val stage: String = PageProcessingStage.REGISTERED,
    val processingVersion: Int = ProcessingPipelineVersion.CURRENT,
    val inputHash: String = "",
    val outputHash: String = "",
    val indexedContentHash: String = "",
    val extractionMethod: String = "",
    val extractionQualityScore: Int = 0,
    val ocrConfidence: Int = 0,
    val modelUsed: String = "",
    val status: String = "PENDING", // PENDING, COMPLETED, NEEDS_REVIEW, FAILED
    val retryCount: Int = 0,
    val processCount: Int = 0,
    val lastReprocessReason: String = "",
    val lastError: String = "",
    val lastUsageJson: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis()
)

/**
 * Persistent page-level OCR result cache keyed by deterministic composite key:
 * SHA-256(docFingerprint | pageNumber | imageFingerprint | ocrModel | ocrConfigKey | processingVersion).
 * Prevents re-OCR on crash recovery, duplicate imports, or repeated indexing passes.
 */
@Entity(
    tableName = "ocr_result_cache",
    indices = [
        Index(value = ["documentFingerprint", "pageNumber"]),
        Index(value = ["updatedAtMillis"])
    ]
)
data class OcrResultCacheEntity(
    @PrimaryKey val cacheKey: String,
    val documentFingerprint: String,
    val pageNumber: Int,
    val imageFingerprint: String,
    val ocrModel: String,
    val ocrConfigKey: String,
    val processingVersion: Int = ProcessingPipelineVersion.CURRENT,
    val extractedText: String,
    val hasDiagram: Boolean = false,
    val ocrConfidence: Int = 0,
    val qualityWarningsJson: String = "[]",
    val tokensUsed: Int = 0,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

/**
 * Persistent document-level processing job & cross-link fingerprint ledger.
 * Guarantees idempotent resume, prevents duplicate Cross-Link Synthesis, and powers Diagnostics.
 */
@Entity(
    tableName = "document_processing_jobs",
    indices = [
        Index(value = ["subjectId"]),
        Index(value = ["documentFingerprint"])
    ]
)
data class DocumentProcessingJobEntity(
    @PrimaryKey val documentId: String,
    val subjectId: String,
    val documentName: String,
    val documentFingerprint: String,
    val processingVersion: Int = ProcessingPipelineVersion.CURRENT,
    val currentStage: String = PageProcessingStage.REGISTERED,
    val status: String = "PENDING", // PENDING, RUNNING, PARTIAL, COMPLETED, NEEDS_REVIEW, FAILED
    val totalPages: Int = 0,
    val completedPages: Int = 0,
    val ocrRequiredPages: Int = 0,
    val ocrCompletedPages: Int = 0,
    val failedPages: Int = 0,
    val needsReviewPages: Int = 0,
    val crossLinksTopicsHash: String = "",
    val lastError: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis()
)

object TeachingSectionStatus {
    const val NOT_STARTED = "NOT_STARTED"
    const val IN_PROGRESS = "IN_PROGRESS"
    const val COMPLETED = "COMPLETED"
}

object DuplicateInfoCategory {
    const val EXACT_DUPLICATE = "EXACT_DUPLICATE"
    const val SEMANTIC_DUPLICATE = "SEMANTIC_DUPLICATE"
    const val PARTIALLY_REPEATED = "PARTIALLY_REPEATED"
    const val REFERENCE_ONLY = "REFERENCE_ONLY"
    const val NEW_INFORMATION = "NEW_INFORMATION"

    const val AUTO_HIDE_CONFIDENCE_THRESHOLD: Float = 0.78f

    fun isVisibleIndicator(type: String): Boolean =
        type == EXACT_DUPLICATE || type == SEMANTIC_DUPLICATE || type == PARTIALLY_REPEATED

    fun isAutoHideEligible(type: String, confidence: Float): Boolean = when (type) {
        EXACT_DUPLICATE -> confidence >= 0.75f
        SEMANTIC_DUPLICATE -> confidence >= AUTO_HIDE_CONFIDENCE_THRESHOLD
        else -> false
    }
}

/**
 * Persisted active stopping point ("علّم مكان توقفي" / "Mark as My Stopping Point")
 * for a Deep Topic Teaching explanation. Strictly one active stopping point per explanation.
 */
@Entity(
    tableName = "teaching_learning_progress",
    indices = [
        Index(value = ["subjectId", "updatedAtMillis"]),
        Index(value = ["topicId"]),
        Index(value = ["explanationId"])
    ]
)
data class TeachingLearningProgressEntity(
    @PrimaryKey val progressKey: String,
    val explanationId: String,
    val subjectId: String,
    val documentId: String = "",
    val topicId: String = "",
    val topicTitle: String = "",
    val lastSectionId: String = "",
    val lastSectionTitle: String = "",
    val lastSectionIndex: Int = 0,
    val lastSubsectionId: String = "",
    val lastSubsectionTitle: String = "",
    val lastContentBlockId: String = "",
    val lastPositionLabel: String = "",
    val lastPositionIndex: Int = 0,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

/**
 * Per-section learning progress state (`NOT_STARTED`, `IN_PROGRESS`, `COMPLETED`)
 * keyed by stable `(explanationId, sectionId)`. Sections are NEVER auto-completed merely on open.
 */
@Entity(
    tableName = "teaching_section_progress",
    indices = [
        Index(value = ["explanationId", "sectionIndex"]),
        Index(value = ["subjectId"])
    ]
)
data class TeachingSectionProgressEntity(
    @PrimaryKey val id: String,
    val explanationId: String,
    val subjectId: String,
    val topicId: String = "",
    val sectionId: String,
    val sectionTitle: String = "",
    val sectionIndex: Int = 0,
    val status: String = TeachingSectionStatus.NOT_STARTED,
    val completedAtMillis: Long = 0L,
    val lastVisitedAtMillis: Long = 0L,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

/**
 * Cached adjacent-section repeated-information analysis finding for a specific content block
 * inside a Deep Topic Teaching explanation, keyed by `(explanationId, contentHash)` for zero-rework reuse.
 */
@Entity(
    tableName = "teaching_duplicate_findings",
    indices = [
        Index(value = ["explanationId", "contentHash"]),
        Index(value = ["subjectId"])
    ]
)
data class TeachingDuplicateInfoEntity(
    @PrimaryKey val id: String,
    val explanationId: String,
    val subjectId: String,
    val contentHash: String,
    val currentSectionId: String,
    val currentSubsectionId: String = "",
    val currentBlockId: String,
    val originalSectionId: String,
    val originalSectionTitle: String,
    val originalSubsectionId: String = "",
    val originalBlockId: String = "",
    val duplicateType: String,
    val confidence: Float = 0f,
    val explanation: String = "",
    val matchedExcerpt: String = "",
    val analysisSource: String = "HYBRID_LOCAL",
    val updatedAtMillis: Long = System.currentTimeMillis()
)




/** A confirmed choice from the topic list. A null topic retains the index entry. */
data class TopicRemoval(
    val topic: KnowledgeTopicEntity?,
    val lesson: TopicExplanationEntity?
) {
    val subjectId = topic?.subjectId ?: requireNotNull(lesson).subjectId
    val documentId = topic?.documentId ?: requireNotNull(lesson).documentId
    init {
        require(topic == null || topic.topicId.isNotBlank())
        require(lesson == null || (lesson.workflowType == "TOPIC" &&
            lesson.subjectId == subjectId && lesson.documentId == documentId &&
            (topic == null || lesson.topicId.isBlank() || lesson.topicId == topic.topicId)))
    }

    fun matches(row: TopicExplanationEntity): Boolean =
        row.subjectId == subjectId && row.documentId == documentId && row.workflowType == "TOPIC" &&
            (row.explanationId == lesson?.explanationId || row.topicId == topic?.topicId)

    fun promoted(nodes: List<KnowledgeTopicEntity>): List<KnowledgeTopicEntity> {
        val removed = topic ?: return emptyList()
        val children = nodes.filter { it.mapId == removed.mapId && it.documentId == documentId &&
            it.subjectId == subjectId && it.topicId != removed.topicId }.groupBy { it.parentTopicId }
        val queue = ArrayDeque<KnowledgeTopicEntity>()
        val result = linkedMapOf<String, KnowledgeTopicEntity>()
        queue.add(removed)
        while (queue.isNotEmpty()) {
            val parent = queue.removeFirst()
            for (child in children[parent.topicId].orEmpty()) {
                if (child.topicId in result) continue
                val direct = parent.topicId == removed.topicId
                val level = if (direct) removed.level else parent.level + 1
                val next = child.copy(
                    parentTopicId = if (direct) removed.parentTopicId else child.parentTopicId,
                    level = level, nodeType = if (level == 0) "MAIN_TOPIC" else child.nodeType
                )
                result[next.topicId] = next
                queue.add(next)
            }
        }
        return result.values.toList()
    }
}

/** Keep source ownership and saved lesson IDs on the original nodes. */
data class TopicGrouping(val title: String, val roots: List<KnowledgeTopicEntity>) {
    fun grouped(map: KnowledgeMapEntity, nodes: List<KnowledgeTopicEntity>): List<KnowledgeTopicEntity> {
        val ids = roots.map { it.topicId }.toSet()
        require(ids.size >= 2 && ids.size == roots.size)
        require(nodes.all { it.mapId == map.mapId && it.subjectId == map.subjectId && it.documentId == map.documentId })
        val byId = nodes.associateBy { it.topicId }
        require(roots.all { it.level == 0 && it.parentTopicId.isBlank() && byId[it.topicId] == it })
        val name = title.trim()
        val normalized = com.example.domain.rag.RagRetriever.normalizeForSearch(name)
        require(name.length in 1..120 && normalized.isNotBlank() && nodes.none { it.normalizedTitle == normalized })
        val groupId = "group_" + java.util.UUID.randomUUID()
        val now = System.currentTimeMillis()
        val children = nodes.groupBy { it.parentTopicId }
        val subtree = ids.toMutableSet()
        val queue = ArrayDeque(ids)
        while (queue.isNotEmpty()) {
            children[queue.removeFirst()].orEmpty().forEach { if (subtree.add(it.topicId)) queue.addLast(it.topicId) }
        }
        val pages = nodes.filter { it.topicId in subtree }.flatMap {
            com.example.domain.intelligence.DocumentStructureExtractor.parseJsonIntList(it.pageNumbersJson)
        }.distinct().sorted()
        val parent = KnowledgeTopicEntity(
            topicId = groupId, subjectId = map.subjectId, documentId = map.documentId, mapId = map.mapId,
            orderIndex = roots.minOf { it.orderIndex }, title = name, normalizedTitle = normalized,
            pageNumbersJson = com.example.domain.intelligence.DocumentStructureExtractor.encodeIntList(pages),
            updatedAtMillis = now
        )
        return nodes.map { node ->
            when (node.topicId) {
                in ids -> node.copy(parentTopicId = groupId, level = 1, nodeType = "SUBTOPIC", updatedAtMillis = now)
                in subtree -> node.copy(level = 2, updatedAtMillis = now)
                else -> node
            }
        } + parent
    }
}
