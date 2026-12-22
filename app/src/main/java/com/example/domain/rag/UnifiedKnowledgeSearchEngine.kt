package com.example.domain.rag

import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.SemanticChunkEntity
import com.example.domain.core.KnowledgeQueryScope

/**
 * Facet content filter for unified knowledge search.
 */
enum class KnowledgeContentFilter(val labelAr: String, val labelEn: String) {
    ALL("الكل", "All"),
    TEXT("نصوص", "Text"),
    TABLE("جداول", "Tables"),
    EQUATION("معادلات", "Equations"),
    FIGURE("أشكال وصور", "Figures");

    fun label(isArabic: Boolean): String = if (isArabic) labelAr else labelEn
}

/**
 * Multi-facet filter parameters for unified subject-isolated or cross-subject knowledge search.
 */
data class KnowledgeSearchFilter(
    val scope: KnowledgeQueryScope = KnowledgeQueryScope.AllSubjectsGlobal,
    val sectionOrTopicQuery: String = "",
    val contentFilter: KnowledgeContentFilter = KnowledgeContentFilter.ALL,
    val topK: Int = 12,
    val minScore: Double = 0.45
)

/**
 * Fully traceable knowledge search hit always carrying subject, file, version, page, and section provenance.
 */
data class UnifiedKnowledgeSearchItem(
    val subjectId: String,
    val subjectTitle: String,
    val fileId: String,
    val fileName: String,
    val documentFormat: String,
    val versionFingerprint: String,
    val pageNumber: Int,
    val chunkIndex: Int,
    val sectionTitle: String,
    val snippet: String,
    val score: Double,
    val hasTable: Boolean = false,
    val hasEquation: Boolean = false,
    val hasFigure: Boolean = false
) {
    val citationLabel: String
        get() = buildString {
            if (subjectTitle.isNotBlank()) append(subjectTitle).append(" • ")
            append(fileName)
            append(" (p.").append(pageNumber).append(")")
            if (sectionTitle.isNotBlank()) append(" — ").append(sectionTitle)
        }
}

/**
 * Aggregated result from [UnifiedKnowledgeSearchEngine] with explicit cross-subject disclosure flags.
 */
data class UnifiedKnowledgeSearchResult(
    val query: String,
    val scope: KnowledgeQueryScope,
    val items: List<UnifiedKnowledgeSearchItem>,
    val distinctSubjectIds: Set<String>,
    val distinctFileIds: Set<String>,
    val analyzedQuery: AnalyzedQuery
) {
    val hasMixedSubjects: Boolean get() = distinctSubjectIds.size > 1
    val isEmpty: Boolean get() = items.isEmpty()
}

/**
 * Subject-isolated & cross-subject unified search layer built directly on top of [RagRetriever].
 *
 * Guarantees:
 * 1. Requests scoped to [KnowledgeQueryScope.SubjectOnly] or [KnowledgeQueryScope.SpecificFile]
 *    NEVER return chunks from any other subject or trashed file.
 * 2. Cross-subject global search ([KnowledgeQueryScope.AllSubjectsGlobal]) ALWAYS tags every hit
 *    with subject title, file name, page number, format, and fingerprint, and flags [hasMixedSubjects]
 *    so callers disclose provenance clearly without silently blending sources.
 * 3. Supports filtering by subject, file, section/topic text, and structural content type.
 */
object UnifiedKnowledgeSearchEngine {

    fun search(
        query: String,
        filter: KnowledgeSearchFilter,
        allActiveChunks: List<PdfChunkEntity>,
        activeFilesById: Map<String, PdfFileEntity>,
        subjectTitlesById: Map<String, String>,
        semanticChunks: List<SemanticChunkEntity> = emptyList()
    ): UnifiedKnowledgeSearchResult {
        val trimmedQuery = query.trim()
        val analyzed = QueryUnderstandingEngine.analyze(trimmedQuery)
        if (trimmedQuery.isEmpty()) {
            return UnifiedKnowledgeSearchResult(
                query = "",
                scope = filter.scope,
                items = emptyList(),
                distinctSubjectIds = emptySet(),
                distinctFileIds = emptySet(),
                analyzedQuery = analyzed
            )
        }

        // Step 1: Enforce strict logical scope & exclude trashed/missing files
        val activeFileIds = activeFilesById.values
            .filter { !it.isTrashed }
            .map { it.id }
            .toHashSet()

        val scopedChunks = allActiveChunks.filter { chunk ->
            if (chunk.pdfFileId !in activeFileIds) return@filter false
            when (val s = filter.scope) {
                is KnowledgeQueryScope.SubjectOnly ->
                    chunk.subjectId == s.subjectId && (s.scopeFileId.isNullOrBlank() || chunk.pdfFileId == s.scopeFileId)
                is KnowledgeQueryScope.SpecificFile ->
                    chunk.subjectId == s.subjectId && chunk.pdfFileId == s.fileId
                is KnowledgeQueryScope.AllSubjectsGlobal -> true
            }
        }

        if (scopedChunks.isEmpty()) {
            return UnifiedKnowledgeSearchResult(
                query = trimmedQuery,
                scope = filter.scope,
                items = emptyList(),
                distinctSubjectIds = emptySet(),
                distinctFileIds = emptySet(),
                analyzedQuery = analyzed
            )
        }

        // Build lookup index of semantic metadata per (documentId, pageNumber)
        val semanticByDocPage: Map<Pair<String, Int>, List<SemanticChunkEntity>> =
            semanticChunks
                .filter { it.documentId in activeFileIds }
                .flatMap { sc -> sc.pageNumbers().map { pg -> (sc.documentId to pg) to sc } }
                .groupBy({ it.first }, { it.second })

        val normalizedSectionFilter = RagRetriever.normalizeForSearch(filter.sectionOrTopicQuery)
        val explicitSectionScope = (filter.scope as? KnowledgeQueryScope.SpecificFile)?.sectionId?.trim().orEmpty()

        // Step 2: Pre-filter by section/topic/contentType if requested
        val facetFilteredChunks = scopedChunks.filter { chunk ->
            val matchingSem = semanticByDocPage[chunk.pdfFileId to chunk.pageNumber].orEmpty()
            val matchesExplicitSection = explicitSectionScope.isBlank() ||
                matchingSem.any { it.sectionId == explicitSectionScope }
            if (!matchesExplicitSection) return@filter false

            val matchesSectionQuery = normalizedSectionFilter.isBlank() ||
                matchingSem.any { RagRetriever.normalizeForSearch(it.sectionTitle).contains(normalizedSectionFilter) } ||
                chunk.normalizedText.contains(normalizedSectionFilter)
            if (!matchesSectionQuery) return@filter false

            when (filter.contentFilter) {
                KnowledgeContentFilter.ALL -> true
                KnowledgeContentFilter.TEXT -> matchingSem.isEmpty() || matchingSem.any { !it.hasTable && !it.hasEquation && !it.hasFigure } || chunk.text.length > 40
                KnowledgeContentFilter.TABLE -> matchingSem.any { it.hasTable } || containsTableSignal(chunk.text)
                KnowledgeContentFilter.EQUATION -> matchingSem.any { it.hasEquation } || containsEquationSignal(chunk.text)
                KnowledgeContentFilter.FIGURE -> matchingSem.any { it.hasFigure } || containsFigureSignal(chunk.text)
            }
        }

        // Step 3: Score via existing BM25 + Arabic stemmer + bilingual expansion engine
        val ranked = RagRetriever.retrieveRankedChunks(
            allChunks = facetFilteredChunks,
            query = analyzed.effectiveSearchQuery,
            scopeFileId = null, // Already strictly filtered above
            topK = filter.topK.coerceAtLeast(1),
            minScore = filter.minScore,
            expandedTerms = analyzed.expandedTerms
        )

        val items = ranked.map { hit ->
            val c = hit.chunk
            val file = activeFilesById[c.pdfFileId]
            val matchingSem = semanticByDocPage[c.pdfFileId to c.pageNumber].orEmpty()
            val sectionTitle = matchingSem.firstOrNull { it.sectionTitle.isNotBlank() }?.sectionTitle.orEmpty()
            UnifiedKnowledgeSearchItem(
                subjectId = c.subjectId,
                subjectTitle = subjectTitlesById[c.subjectId].orEmpty(),
                fileId = c.pdfFileId,
                fileName = file?.displayName ?: c.fileName,
                documentFormat = file?.docFormat ?: "PDF",
                versionFingerprint = file?.contentHash.orEmpty(),
                pageNumber = c.pageNumber,
                chunkIndex = c.chunkIndex,
                sectionTitle = sectionTitle,
                snippet = c.text.trim().take(320),
                score = hit.score,
                hasTable = matchingSem.any { it.hasTable } || containsTableSignal(c.text),
                hasEquation = matchingSem.any { it.hasEquation } || containsEquationSignal(c.text),
                hasFigure = matchingSem.any { it.hasFigure } || containsFigureSignal(c.text)
            )
        }

        return UnifiedKnowledgeSearchResult(
            query = trimmedQuery,
            scope = filter.scope,
            items = items,
            distinctSubjectIds = items.map { it.subjectId }.toSet(),
            distinctFileIds = items.map { it.fileId }.toSet(),
            analyzedQuery = analyzed
        )
    }

    private fun containsTableSignal(text: String): Boolean =
        text.contains("|") && text.count { it == '|' } >= 3 ||
            text.contains("جدول", ignoreCase = true) ||
            text.contains("table ", ignoreCase = true)

    private fun containsEquationSignal(text: String): Boolean =
        text.contains("=") || text.contains("$") || text.contains("Δ") || text.contains("∫") ||
            text.contains("∑") || text.contains("√") || text.contains("±")

    private fun containsFigureSignal(text: String): Boolean =
        text.contains("شكل", ignoreCase = true) ||
            text.contains("figure", ignoreCase = true) ||
            text.contains("fig.", ignoreCase = true) ||
            text.contains("diagram", ignoreCase = true)
}
