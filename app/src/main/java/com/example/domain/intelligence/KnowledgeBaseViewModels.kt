package com.example.domain.intelligence

import com.example.data.ai.KnowledgeBaseData
import com.example.data.local.DocumentCoverageEntity
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.PdfFileEntity
import com.example.domain.background.DocumentPipelineSnapshot
import com.example.domain.core.ProcessingLifecycleStatus

enum class KnowledgeRelationProvenance {
    EXTRACTED_MATCH,
    AI_INFERRED
}

enum class KnowledgeNodeKind {
    FILE,
    CONCEPT
}

data class KnowledgeGraphNode(
    val id: String,
    val label: String,
    val kind: KnowledgeNodeKind,
    val documentId: String? = null,
    val fileName: String = "",
    val pageNumber: Int? = null,
    val summary: String = "",
    val provenance: KnowledgeRelationProvenance = KnowledgeRelationProvenance.EXTRACTED_MATCH
)

data class KnowledgeGraphEdge(
    val fromId: String,
    val toId: String,
    val provenance: KnowledgeRelationProvenance,
    val explanation: String = ""
)

data class KnowledgeRelationGraph(
    val nodes: List<KnowledgeGraphNode>,
    val edges: List<KnowledgeGraphEdge>,
    val isDenseFallbackRecommended: Boolean
) {
    val isEmpty: Boolean get() = nodes.isEmpty() || edges.isEmpty()
}

data class SummaryTreeNode(
    val id: String,
    val title: String,
    val shortSummary: String,
    val level: Int,
    val documentId: String? = null,
    val fileName: String = "",
    val pageNumber: Int? = null,
    val provenance: KnowledgeRelationProvenance = KnowledgeRelationProvenance.EXTRACTED_MATCH,
    val children: List<SummaryTreeNode> = emptyList()
)

enum class CoverageFileStatus {
    COMPLETED,
    PARTIAL,
    QUEUED,
    FAILED,
    UNSUPPORTED,
    NOT_INDEXED
}

data class FileCoverageSummary(
    val documentId: String,
    val fileName: String,
    val status: CoverageFileStatus,
    val extractedPages: Int?,
    val totalPages: Int?,
    val ocrPendingPages: Int,
    val failedPages: Int,
    val indexedBlocks: Int,
    val totalBlocks: Int,
    val reasonAr: String,
    val reasonEn: String,
    val canResume: Boolean,
    val canReprocess: Boolean
) {
    fun reason(isArabic: Boolean): String = if (isArabic) reasonAr else reasonEn

    val pageProgressFraction: Float?
        get() = if (extractedPages != null && totalPages != null && totalPages > 0) {
            (extractedPages.toFloat() / totalPages.toFloat()).coerceIn(0f, 1f)
        } else null
}

object KnowledgeBaseViewModels {

    private val diacriticsRegex = Regex("[\\u064B-\\u065F\\u0670]")
    private val nonWordRegex = Regex("[^\\p{L}\\p{N}\\s]")
    private val multiSpaceRegex = Regex("\\s+")
    private val firstDigitRegex = Regex("\\d+")
    private val supportedExtensions = setOf("pdf", "docx", "doc", "pptx", "ppt", "txt", "md", "png", "jpg", "jpeg", "webp")

    fun normalizeKey(raw: String): String = raw.lowercase()
        .replace(diacriticsRegex, "")
        .replace(nonWordRegex, " ")
        .replace(multiSpaceRegex, " ")
        .trim()

    private fun verifiedFirstPage(pagesJson: String): Int? {
        val m = firstDigitRegex.find(pagesJson) ?: return null
        return m.value.toIntOrNull()?.takeIf { it > 0 }
    }

    /**
     * Filters files strictly to [subjectId] and the active scope (selected file default,
     * All Files only when explicitly selected). Never leaks cross-subject data.
     */
    fun filterScopedFiles(
        subjectId: String,
        pdfFiles: List<PdfFileEntity>,
        scopeFileId: String?,
        isExplicitAllFiles: Boolean
    ): List<PdfFileEntity> {
        val ownFiles = if (subjectId.isBlank()) pdfFiles else pdfFiles.filter { it.subjectId == subjectId }
        if (isExplicitAllFiles) return ownFiles
        if (!scopeFileId.isNullOrBlank()) {
            return ownFiles.filter { it.id == scopeFileId }
        }
        return ownFiles.firstOrNull()?.let { listOf(it) } ?: emptyList()
    }

    /**
     * Builds an interactive subject-isolated relationship graph connecting Files <-> Concepts.
     * Extracted matches are strictly separated from AI-inferred links via [KnowledgeRelationProvenance].
     * Never fabricates page numbers when absent.
     */
    fun buildRelationGraph(
        subjectId: String,
        pdfFiles: List<PdfFileEntity>,
        topics: List<KnowledgeTopicEntity>,
        knowledgeBase: KnowledgeBaseData?,
        scopeFileId: String?,
        isExplicitAllFiles: Boolean
    ): KnowledgeRelationGraph {
        val ownFiles = if (subjectId.isBlank()) pdfFiles else pdfFiles.filter { it.subjectId == subjectId }
        val scopedFiles = filterScopedFiles(subjectId, pdfFiles, scopeFileId, isExplicitAllFiles)
        if (scopedFiles.isEmpty()) {
            return KnowledgeRelationGraph(emptyList(), emptyList(), isDenseFallbackRecommended = false)
        }
        val ownFileIds = ownFiles.map { it.id }.toSet()
        val scopedFileIds = scopedFiles.map { it.id }.toSet()
        val fileById = ownFiles.associateBy { it.id }
        val fileByLowerName = ownFiles.associateBy { it.displayName.lowercase() }

        val subjectTopics = topics.filter {
            (subjectId.isBlank() || it.subjectId == subjectId) && it.documentId in ownFileIds
        }

        val nodes = LinkedHashMap<String, KnowledgeGraphNode>()
        val edges = LinkedHashMap<String, KnowledgeGraphEdge>()

        fun ensureFileNode(file: PdfFileEntity): String {
            val id = "file:${file.id}"
            nodes.putIfAbsent(
                id,
                KnowledgeGraphNode(
                    id = id,
                    label = file.displayName.removeSuffix(".pdf").take(26),
                    kind = KnowledgeNodeKind.FILE,
                    documentId = file.id,
                    fileName = file.displayName,
                    provenance = KnowledgeRelationProvenance.EXTRACTED_MATCH
                )
            )
            return id
        }

        // 1. Extracted shared topics across 2+ files (always kept if connected to scoped files)
        val groupedTopics = subjectTopics.groupBy { normalizeKey(it.title) }
            .filterKeys { it.length >= 3 }

        groupedTopics.forEach { (key, list) ->
            val distinctDocIds = list.map { it.documentId }.distinct()
            val intersectsScope = distinctDocIds.any { it in scopedFileIds }
            if (distinctDocIds.size >= 2 && intersectsScope) {
                val conceptId = "concept:ext:$key"
                val rep = list.first()
                nodes.putIfAbsent(
                    conceptId,
                    KnowledgeGraphNode(
                        id = conceptId,
                        label = rep.title.take(28),
                        kind = KnowledgeNodeKind.CONCEPT,
                        documentId = rep.documentId,
                        fileName = fileById[rep.documentId]?.displayName.orEmpty(),
                        pageNumber = verifiedFirstPage(rep.pageNumbersJson),
                        summary = rep.summary.trim().take(180),
                        provenance = KnowledgeRelationProvenance.EXTRACTED_MATCH
                    )
                )
                distinctDocIds.take(6).forEach { docId ->
                    val f = fileById[docId] ?: return@forEach
                    val fId = ensureFileNode(f)
                    val edgeKey = "$fId->$conceptId"
                    edges.putIfAbsent(
                        edgeKey,
                        KnowledgeGraphEdge(
                            fromId = fId,
                            toId = conceptId,
                            provenance = KnowledgeRelationProvenance.EXTRACTED_MATCH
                        )
                    )
                }
            } else if (distinctDocIds.size == 1 && distinctDocIds.first() in scopedFileIds && !isExplicitAllFiles) {
                // Single-file scope: show top extracted main topics connected to the active file
                val rep = list.first()
                if (rep.level == 0 && nodes.size < 14) {
                    val f = fileById[rep.documentId] ?: return@forEach
                    val fId = ensureFileNode(f)
                    val conceptId = "concept:local:${rep.topicId}"
                    nodes.putIfAbsent(
                        conceptId,
                        KnowledgeGraphNode(
                            id = conceptId,
                            label = rep.title.take(28),
                            kind = KnowledgeNodeKind.CONCEPT,
                            documentId = rep.documentId,
                            fileName = f.displayName,
                            pageNumber = verifiedFirstPage(rep.pageNumbersJson),
                            summary = rep.summary.trim().take(180),
                            provenance = KnowledgeRelationProvenance.EXTRACTED_MATCH
                        )
                    )
                    edges.putIfAbsent(
                        "$fId->$conceptId",
                        KnowledgeGraphEdge(
                            fromId = fId,
                            toId = conceptId,
                            provenance = KnowledgeRelationProvenance.EXTRACTED_MATCH
                        )
                    )
                }
            }
        }

        // 2. AI-inferred cross-file relations (explicitly labeled AI_INFERRED)
        knowledgeBase?.crossFileRelations.orEmpty().forEach { rel ->
            val matchedFiles = rel.sourceFiles.mapNotNull { raw ->
                fileByLowerName[raw.trim().lowercase()]
                    ?: ownFiles.firstOrNull {
                        it.displayName.contains(raw.trim(), ignoreCase = true) ||
                            raw.trim().contains(it.displayName.removeSuffix(".pdf"), ignoreCase = true)
                    }
            }.distinctBy { it.id }
            if (matchedFiles.size >= 2 && matchedFiles.any { it.id in scopedFileIds }) {
                val conceptId = "concept:ai:${normalizeKey(rel.title)}"
                nodes.putIfAbsent(
                    conceptId,
                    KnowledgeGraphNode(
                        id = conceptId,
                        label = rel.title.take(28),
                        kind = KnowledgeNodeKind.CONCEPT,
                        summary = rel.explanation.trim().take(200),
                        provenance = KnowledgeRelationProvenance.AI_INFERRED
                    )
                )
                matchedFiles.forEach { f ->
                    val fId = ensureFileNode(f)
                    edges.putIfAbsent(
                        "$fId->$conceptId",
                        KnowledgeGraphEdge(
                            fromId = fId,
                            toId = conceptId,
                            provenance = KnowledgeRelationProvenance.AI_INFERRED,
                            explanation = rel.explanation.trim()
                        )
                    )
                }
            }
        }

        val nodeList = nodes.values.toList()
        val edgeList = edges.values.toList()
        return KnowledgeRelationGraph(
            nodes = nodeList,
            edges = edgeList,
            isDenseFallbackRecommended = nodeList.size > 14 || edgeList.size > 24
        )
    }

    /**
     * Builds a deduplicated, hierarchical Summary Concept Tree (main topics -> subtopics)
     * strictly isolated to [subjectId] and the active file/scope.
     */
    fun buildSummaryConceptTree(
        subjectId: String,
        knowledgeBase: KnowledgeBaseData?,
        topics: List<KnowledgeTopicEntity>,
        pdfFiles: List<PdfFileEntity>,
        scopeFileId: String?,
        isExplicitAllFiles: Boolean
    ): List<SummaryTreeNode> {
        val scopedFiles = filterScopedFiles(subjectId, pdfFiles, scopeFileId, isExplicitAllFiles)
        val scopedIds = scopedFiles.map { it.id }.toSet()
        val fileById = scopedFiles.associateBy { it.id }
        val fileByLowerName = scopedFiles.associateBy { it.displayName.lowercase() }
        val seenTitles = mutableSetOf<String>()

        val roots = mutableListOf<SummaryTreeNode>()

        // 1. Hierarchical extracted topics from Knowledge Map (most authoritative & granular)
        val scopedTopics = topics
            .filter { (subjectId.isBlank() || it.subjectId == subjectId) && it.documentId in scopedIds }
            .sortedWith(compareBy({ it.level }, { it.orderIndex }))

        val childrenByParent = scopedTopics.filter { it.parentTopicId.isNotBlank() }
            .groupBy { it.parentTopicId }

        fun mapTopic(topic: KnowledgeTopicEntity, depth: Int): SummaryTreeNode? {
            val key = normalizeKey(topic.title)
            if (key.isBlank() || !seenTitles.add(key)) return null
            val childNodes = if (depth < 2) {
                childrenByParent[topic.topicId].orEmpty().mapNotNull { mapTopic(it, depth + 1) }
            } else emptyList()
            return SummaryTreeNode(
                id = "topic_${topic.topicId}",
                title = topic.title.trim(),
                shortSummary = topic.summary.trim().take(240),
                level = depth,
                documentId = topic.documentId,
                fileName = fileById[topic.documentId]?.displayName.orEmpty(),
                pageNumber = verifiedFirstPage(topic.pageNumbersJson),
                provenance = KnowledgeRelationProvenance.EXTRACTED_MATCH,
                children = childNodes
            )
        }

        scopedTopics.filter { it.parentTopicId.isBlank() || it.level == 0 }.forEach { root ->
            mapTopic(root, 0)?.let(roots::add)
        }

        // 2. Supplement with non-duplicate units from KnowledgeBaseData (if matching active scope)
        knowledgeBase?.units.orEmpty().forEachIndexed { idx, unit ->
            val matchedFile = fileByLowerName[unit.fileName.trim().lowercase()]
            if (unit.fileName.isNotBlank() && matchedFile == null) return@forEachIndexed
            val key = normalizeKey(unit.unitTitle)
            if (key.isBlank() || !seenTitles.add(key)) return@forEachIndexed
            val childTopics = unit.topics.mapNotNull { t ->
                val ck = normalizeKey(t)
                if (ck.isBlank() || !seenTitles.add(ck)) null
                else SummaryTreeNode(
                    id = "unit_${idx}_${ck.hashCode()}",
                    title = t.trim(),
                    shortSummary = "",
                    level = 1,
                    documentId = matchedFile?.id,
                    fileName = matchedFile?.displayName.orEmpty(),
                    pageNumber = unit.pageNumber.takeIf { it > 0 && matchedFile != null },
                    provenance = KnowledgeRelationProvenance.AI_INFERRED
                )
            }
            roots += SummaryTreeNode(
                id = "unit_root_$idx",
                title = unit.unitTitle.trim(),
                shortSummary = unit.summary.trim().take(240),
                level = 0,
                documentId = matchedFile?.id,
                fileName = matchedFile?.displayName.orEmpty(),
                pageNumber = unit.pageNumber.takeIf { it > 0 && matchedFile != null },
                provenance = KnowledgeRelationProvenance.AI_INFERRED,
                children = childTopics
            )
        }

        return roots
    }

    /**
     * Produces truthful, plain-language coverage status for every file in the active scope.
     * Never claims full coverage when partial, never fabricates page counts, and never leaks stack traces.
     */
    fun buildCoverageSummaries(
        subjectId: String,
        pdfFiles: List<PdfFileEntity>,
        coverages: List<DocumentCoverageEntity>,
        pipelineSnapshots: List<DocumentPipelineSnapshot>,
        scopeFileId: String?,
        isExplicitAllFiles: Boolean
    ): List<FileCoverageSummary> {
        val scopedFiles = filterScopedFiles(subjectId, pdfFiles, scopeFileId, isExplicitAllFiles)
        val covByDoc = coverages.filter { subjectId.isBlank() || it.subjectId == subjectId }.associateBy { it.documentId }
        val snapByDoc = pipelineSnapshots.filter { subjectId.isBlank() || it.subjectId == subjectId }.associateBy { it.documentId }

        return scopedFiles.map { file ->
            val ext = file.displayName.substringAfterLast('.', "").lowercase()
            val cov = covByDoc[file.id]
            val snap = snapByDoc[file.id]
            val isUnsupported = ext.isNotBlank() && ext !in supportedExtensions

            val ocrPending = maxOf(
                cov?.ocrPendingPages ?: 0,
                if (snap != null) (snap.ocrRequiredPages - snap.ocrCompletedPages).coerceAtLeast(0) else 0
            )
            val failedPagesCount = maxOf(cov?.failedPages ?: 0, snap?.failedPages ?: 0)
            val status = when {
                isUnsupported -> CoverageFileStatus.UNSUPPORTED
                snap?.lifecycleStatus == ProcessingLifecycleStatus.WAITING ||
                    snap?.lifecycleStatus == ProcessingLifecycleStatus.EXTRACTING ||
                    snap?.lifecycleStatus == ProcessingLifecycleStatus.ANALYZING ||
                    snap?.lifecycleStatus == ProcessingLifecycleStatus.INDEXING -> CoverageFileStatus.QUEUED
                snap?.lifecycleStatus == ProcessingLifecycleStatus.FAILED_RESUMABLE -> CoverageFileStatus.FAILED
                snap?.lifecycleStatus == ProcessingLifecycleStatus.COMPLETED_WITH_WARNINGS -> CoverageFileStatus.PARTIAL
                snap?.lifecycleStatus == ProcessingLifecycleStatus.PARTIALLY_READY -> CoverageFileStatus.PARTIAL
                cov?.isTrulyComplete == true && failedPagesCount == 0 && ocrPending == 0 ->
                    CoverageFileStatus.COMPLETED
                snap?.lifecycleStatus == ProcessingLifecycleStatus.COMPLETED && failedPagesCount == 0 && ocrPending == 0 && cov == null ->
                    CoverageFileStatus.COMPLETED
                cov != null && (cov.extractedPages > 0 || cov.indexedBlocks > 0) ->
                    CoverageFileStatus.PARTIAL
                snap != null && (snap.indexedPages > 0 || snap.extractedPages > 0) -> CoverageFileStatus.PARTIAL
                else -> CoverageFileStatus.NOT_INDEXED
            }

            val reliableTotal = when {
                cov != null && cov.totalPages > 0 -> cov.totalPages
                snap != null && snap.totalPages > 0 -> snap.totalPages
                file.pageCount > 0 -> file.pageCount
                else -> null
            }
            val reliableExtracted = when {
                cov != null && cov.totalPages > 0 -> cov.extractedPages.coerceAtLeast(0).coerceAtMost(cov.totalPages)
                snap != null && snap.totalPages > 0 && (snap.indexedPages > 0 || snap.extractedPages > 0) ->
                    maxOf(snap.indexedPages, snap.extractedPages).coerceAtMost(snap.totalPages)
                snap != null && snap.indexedPages > 0 -> snap.indexedPages
                else -> null
            }

            val (reasonAr, reasonEn) = when (status) {
                CoverageFileStatus.UNSUPPORTED ->
                    "صيغة الملف غير مدعومة للاستخراج الكامل." to "This file format is not supported for full extraction."
                CoverageFileStatus.FAILED ->
                    "توقفت الفهرسة قبل الاكتمال. يمكنك الاستئناف أو إعادة المعالجة." to "Indexing stopped before completion. You can resume or reprocess."
                CoverageFileStatus.QUEUED ->
                    "جارٍ المعالجة في الخلفية الآن." to "Currently queued or processing in the background."
                CoverageFileStatus.COMPLETED ->
                    "تمت فهرسة جميع الصفحات والكتل بنجاح." to "All pages and content blocks are indexed."
                CoverageFileStatus.PARTIAL -> {
                    val ocrNoteAr = if (ocrPending > 0) " ($ocrPending صفحة تحتاج OCR)" else ""
                    val ocrNoteEn = if (ocrPending > 0) " ($ocrPending page(s) need OCR)" else ""
                    val failNoteAr = if (failedPagesCount > 0) " ($failedPagesCount صفحة تعذّر استخراجها)" else ""
                    val failNoteEn = if (failedPagesCount > 0) " ($failedPagesCount page(s) failed)" else ""
                    "استخراج جزئي — لم تُقرأ كل الصفحات بعد$ocrNoteAr$failNoteAr." to "Partial extraction — not every page is indexed yet$ocrNoteEn$failNoteEn."
                }
                CoverageFileStatus.NOT_INDEXED ->
                    "لم تتم فهرسة هذا الملف بعد. ابدأ الفهرسة لاستخراج المواضيع والروابط." to "Not indexed yet. Start indexing to extract topics and relationships."
            }

            FileCoverageSummary(
                documentId = file.id,
                fileName = file.displayName,
                status = status,
                extractedPages = reliableExtracted,
                totalPages = reliableTotal,
                ocrPendingPages = ocrPending,
                failedPages = failedPagesCount,
                indexedBlocks = cov?.indexedBlocks ?: 0,
                totalBlocks = cov?.totalBlocks ?: 0,
                reasonAr = reasonAr,
                reasonEn = reasonEn,
                canResume = status == CoverageFileStatus.PARTIAL || status == CoverageFileStatus.FAILED || status == CoverageFileStatus.NOT_INDEXED,
                canReprocess = status != CoverageFileStatus.UNSUPPORTED && status != CoverageFileStatus.QUEUED
            )
        }
    }
}
