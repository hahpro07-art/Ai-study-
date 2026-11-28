package com.example.domain.intelligence

import com.example.core.AppLanguage
import com.example.data.ai.DocumentIntelligenceModelConfig
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.PdfPageSnapshot
import com.example.data.ai.StudyAiService
import com.example.data.local.DocumentBlockEntity
import com.example.data.local.DocumentIntelligenceDao
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.ProcessingPipelineVersion
import com.example.data.local.SemanticChunkEntity
import com.example.data.local.TopicExplanationEntity
import com.example.domain.ai.AiCallAuditContext
import com.example.domain.ai.ContentHashUtil
import com.example.domain.ai.TokenEstimator
import com.example.domain.rag.RagRetriever
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject

/**
 * Complete Topic Knowledge Package assembled from across the ENTIRE document
 * (spanning non-consecutive pages, nested subtopics, related chapters, tables, equations, and figures).
 */
data class TopicKnowledgePackage(
    val topicQuery: String,
    val resolvedTitle: String,
    val primaryTopic: KnowledgeTopicEntity?,
    val matchedTopics: List<KnowledgeTopicEntity>,
    val orderedBlocks: List<DocumentBlockEntity>,
    val sourcePages: List<Int>,
    val missingOrOcrPendingPages: List<Int>,
    val relatedCrossReferences: List<String>,
    val totalChars: Int
)

data class DeepTeachingSection(
    val sectionIndex: Int,
    val title: String,
    val pageRangeLabel: String,
    val contentMarkdown: String,
    val coveredBlockIds: List<String>
)

data class DeepTeachingProgress(
    val topicTitle: String,
    val currentSection: Int,
    val totalSections: Int,
    val statusLabel: String
)

/**
 * Detects whether a student's request is:
 * - WORKFLOW A: Page-based request ("Explain page 7", "اشرح صفحة 7")
 * - WORKFLOW B: Topic-based request ("Explain Glycolysis in extreme detail", "اشرح تحلل الجلوكوز")
 */
sealed interface QueryWorkflowIntent {
    data class PageRequest(val pageNumber: Int, val rawQuery: String) : QueryWorkflowIntent
    data class TopicRequest(val topicQuery: String, val isDeepRequest: Boolean) : QueryWorkflowIntent
}

object WorkflowIntentClassifier {
    private val pagePattern = Regex(
        """(?:صفحة|الصفحة|ص\.?|page|p\.?)\s*(\d+)""",
        RegexOption.IGNORE_CASE
    )
    private val deepSignalPattern = Regex(
        """(?:بالتفصيل|تفصيل|شرح عميق|كامل|شامل|مفصل|in detail|extreme detail|comprehensive|deep|everything about|all about|teach me|explain)""",
        RegexOption.IGNORE_CASE
    )

    fun classify(query: String): QueryWorkflowIntent {
        val trimmed = query.trim()
        val pageMatch = pagePattern.find(trimmed)
        if (pageMatch != null) {
            val pageNum = pageMatch.groupValues[1].toIntOrNull()
            if (pageNum != null && pageNum > 0) {
                return QueryWorkflowIntent.PageRequest(pageNumber = pageNum, rawQuery = trimmed)
            }
        }
        val cleanedTopic = trimmed
            .replace(Regex("""^(?:اشرح\s+لي|اشرح|وضح|ما\s+هو|ما\s+هي|تكلم\s+عن|explain|teach\s+me|what\s+is|describe)\s+""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*(?:بالتفصيل\s+الممل|بالتفصيل|بشكل\s+كامل|in\s+extreme\s+detail|in\s+detail|comprehensively)\s*$""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { trimmed }
        return QueryWorkflowIntent.TopicRequest(
            topicQuery = cleanedTopic,
            isDeepRequest = deepSignalPattern.containsMatchIn(trimmed)
        )
    }
}

/**
 * Core Topic Knowledge Assembly & Deep Topic Teaching Engine.
 *
 * Strictly separates:
 * - **WORKFLOW A** (`explainCompletePage`): Retrieves ALL blocks belonging to a specific page
 *   and teaches the entire page without reprocessing the document.
 * - **WORKFLOW B** (`teachTopicInExtremeDetail` & `assembleTopicPackage`): Searches the persistent
 *   Knowledge Map + ALL document blocks across non-consecutive pages/chapters, orders them in a
 *   logical educational sequence, generates multi-section professor-grade explanations when needed,
 *   verifies block coverage honestly, and caches results for instant reuse.
 */
class DeepTopicTeachingEngine(
    private val dao: DocumentIntelligenceDao,
    private val structureEngine: DocumentIntelligenceEngine,
    private val aiService: StudyAiService
) {

    /**
     * Assembles ALL knowledge related to [topicQuery] (or explicit [topicId]) from the entire document
     * or subject — never stopping at the first matching page or a top-5 chunk cap!
     */
    suspend fun assembleTopicPackage(
        subjectId: String,
        documentId: String?,
        topicQuery: String,
        topicId: String? = null
    ): TopicKnowledgePackage {
        val allTopics = if (!documentId.isNullOrBlank()) {
            val map = dao.getKnowledgeMapForDocument(documentId)
            if (map != null) dao.getTopicsForMap(map.mapId) else dao.getTopicsForSubject(subjectId)
        } else {
            dao.getTopicsForSubject(subjectId)
        }

        val allBlocks = if (!documentId.isNullOrBlank()) {
            dao.getBlocksForDocument(documentId)
        } else {
            dao.getBlocksForSubject(subjectId)
        }

        val allChunks = if (!documentId.isNullOrBlank()) {
            dao.getSemanticChunksForDocument(documentId)
        } else {
            dao.getSemanticChunksForSubject(subjectId)
        }

        return assembleFromMemory(
            topicQuery = topicQuery,
            topicId = topicId,
            allTopics = allTopics,
            allBlocks = allBlocks,
            allChunks = allChunks
        )
    }

    /**
     * Workflow B: Teaches ANY topic in extreme university-professor detail using the complete
     * cross-document [TopicKnowledgePackage], splitting into coherent sections if the topic spans
     * many pages, verifying coverage against retrieved blocks, and caching persistently.
     */
    suspend fun teachTopicInExtremeDetail(
        pdfFile: PdfFileEntity,
        pages: List<PdfPageEntity>,
        topicQuery: String,
        topicId: String? = null,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        includeExternalKnowledge: Boolean = false,
        forceRegenerate: Boolean = false,
        onProgress: (DeepTeachingProgress) -> Unit = {}
    ): TopicExplanationEntity {
        val docPages = pages.filter { it.pdfFileId == pdfFile.id }.sortedBy { it.pageNumber }
        structureEngine.ensureExtractedStructure(pdfFile, docPages, forceRebuild = false)

        val materialHash = ContentHashUtil.computeMaterialHash(
            files = listOf(pdfFile),
            pages = docPages,
            scopeFileId = pdfFile.id
        ).ifBlank { "${pdfFile.id}:${pdfFile.pageCount}" }

        val normKey = RagRetriever.normalizeForSearch(topicId?.ifBlank { null } ?: topicQuery)
            .replace(Regex("\\s+"), "_")
            .take(64)
        val explanationId = "exp_topic_${pdfFile.id.take(20)}_${normKey}_${language.code}_${if (includeExternalKnowledge) "ext" else "doc"}"
        val targetModelId = DocumentIntelligenceModelConfig.deepTeachingModel(userSelectedModel).modelId

        val pkg = assembleTopicPackage(
            subjectId = pdfFile.subjectId,
            documentId = pdfFile.id,
            topicQuery = topicQuery,
            topicId = topicId
        )

        // Deterministic cache hash keyed by assembled source blocks + model + pipeline version
        val sourceBlocksHash = TokenEstimator.shortSha256(
            buildString {
                append(pdfFile.id).append('|').append(targetModelId).append("|v").append(ProcessingPipelineVersion.CURRENT).append('|')
                pkg.orderedBlocks.forEach { b ->
                    append(b.blockId).append(':').append(b.content.hashCode()).append(',')
                }
            }
        )

        // Smart cache lookup: 0 Gemini calls if topic was already explained for these exact source blocks!
        if (!forceRegenerate) {
            val cached = dao.getTopicExplanationById(explanationId)
            if (cached != null &&
                cached.fullMarkdown.isNotBlank() &&
                (cached.materialHash == sourceBlocksHash || cached.materialHash == materialHash)
            ) {
                return cached
            }
        }

        if (pkg.orderedBlocks.isEmpty()) {
            val emptyMsg = if (language == AppLanguage.AR) {
                "لم يُعثر على كتل نصية مطابقة لموضوع «${pkg.resolvedTitle}» داخل «${pdfFile.displayName}». " +
                    if (pkg.missingOrOcrPendingPages.isNotEmpty()) {
                        "توجد صفحات بانتظار OCR: ${pkg.missingOrOcrPendingPages.joinToString(", ")}."
                    } else {
                        "جرّب بناء خريطة المعرفة أولاً أو استخدام مصطلح علمي مطابق لمحتوى الملف."
                    }
            } else {
                "No extracted content blocks matched \"${pkg.resolvedTitle}\" inside \"${pdfFile.displayName}\". " +
                    if (pkg.missingOrOcrPendingPages.isNotEmpty()) {
                        "OCR-pending pages detected: ${pkg.missingOrOcrPendingPages.joinToString(", ")}."
                    } else {
                        "Try indexing the Knowledge Map or searching an exact scientific term from the PDF."
                    }
            }
            return TopicExplanationEntity(
                explanationId = explanationId,
                subjectId = pdfFile.subjectId,
                documentId = pdfFile.id,
                workflowType = "TOPIC",
                topicId = pkg.primaryTopic?.topicId.orEmpty(),
                topicQuery = topicQuery,
                pageNumber = 0,
                materialHash = materialHash,
                languageCode = language.code,
                title = pkg.resolvedTitle,
                fullMarkdown = emptyMsg,
                sectionsJson = "[]",
                sourcePageNumbersJson = "[]",
                retrievedBlockIdsJson = "[]",
                coveredBlockIdsJson = "[]",
                uncoveredReasonsJson = DocumentStructureExtractor.encodeStringList(listOf(emptyMsg)),
                coveragePercent = 0,
                modelUsed = "",
                updatedAtMillis = System.currentTimeMillis()
            )
        }

        // Partition assembled blocks into coherent teaching sections when a topic spans many pages
        val evidencePartitions = partitionBlocksForTeaching(
            blocks = pkg.orderedBlocks,
            maxCharsPerSection = DocumentIntelligenceModelConfig.TEACHING_SECTION_MAX_SOURCE_CHARS
        )
        val totalSections = evidencePartitions.size

        val relatedContext = buildString {
            pkg.primaryTopic?.let { primary ->
                val defs = DocumentStructureExtractor.parseJsonStringList(primary.definitionsJson)
                val eqs = DocumentStructureExtractor.parseJsonStringList(primary.equationsJson)
                val mechs = DocumentStructureExtractor.parseJsonStringList(primary.mechanismsJson)
                val clin = DocumentStructureExtractor.parseJsonStringList(primary.clinicalAppsJson)
                if (defs.isNotEmpty()) appendLine("Known Definitions: ${defs.take(8).joinToString(" | ")}")
                if (mechs.isNotEmpty()) appendLine("Known Mechanisms/Pathways: ${mechs.take(8).joinToString(" | ")}")
                if (eqs.isNotEmpty()) appendLine("Known Equations: ${eqs.take(8).joinToString(" | ")}")
                if (clin.isNotEmpty()) appendLine("Known Clinical Connections: ${clin.take(6).joinToString(" | ")}")
            }
            if (pkg.matchedTopics.size > 1) {
                appendLine("Nested / Connected Topics across document:")
                pkg.matchedTopics.take(20).forEach { t ->
                    val pagesStr = DocumentStructureExtractor.parseJsonIntList(t.pageNumbersJson).joinToString(",")
                    appendLine("- ${t.title} [${t.nodeType}] (pages: $pagesStr)")
                }
            }
            if (pkg.relatedCrossReferences.isNotEmpty()) {
                appendLine("Cross-Chapter Relationships:")
                pkg.relatedCrossReferences.take(10).forEach { appendLine("- $it") }
            }
        }.trim()

        val generatedSections = mutableListOf<DeepTeachingSection>()
        val coveredBlockIds = linkedSetOf<String>()

        evidencePartitions.forEachIndexed { idx, partBlocks ->
            currentCoroutineContext().ensureActive()
            val partPages = partBlocks.map { it.pageNumber }.distinct().sorted()
            val rangeLabel = if (partPages.size <= 1) {
                "p.${partPages.firstOrNull() ?: 1}"
            } else {
                "pp.${partPages.first()}–${partPages.last()}"
            }
            val secTitle = deriveSectionTitle(idx, totalSections, pkg.resolvedTitle, rangeLabel, language)

            onProgress(
                DeepTeachingProgress(
                    topicTitle = pkg.resolvedTitle,
                    currentSection = idx + 1,
                    totalSections = totalSections,
                    statusLabel = if (language == AppLanguage.AR)
                        "توليد الشرح الجامعي العميق (${idx + 1}/$totalSections — $rangeLabel)..."
                    else
                        "Generating deep university lecture (${idx + 1}/$totalSections — $rangeLabel)..."
                )
            )

            val formattedEvidence = partBlocks.joinToString("\n\n") { b ->
                val compactId = DocumentStructureExtractor.formatCompactBlockId(b.pageNumber, b.readingOrder)
                "[B:$compactId|P${b.pageNumber}|${DocumentStructureExtractor.shortTypeCode(b.blockType)}|${b.extractionStatus}]\n${b.content}"
            }

            val sectionMarkdown = aiService.generateDeepTopicTeachingSection(
                documentName = pdfFile.displayName,
                topicTitle = pkg.resolvedTitle,
                sectionTitle = secTitle,
                sectionIndex = idx,
                totalSections = totalSections,
                assembledEvidence = formattedEvidence,
                relatedTopicsContext = relatedContext,
                language = language,
                userSelectedModel = userSelectedModel,
                includeExternalKnowledge = includeExternalKnowledge,
                auditContext = AiCallAuditContext(
                    documentId = pdfFile.id,
                    documentFingerprint = pdfFile.contentHash.ifBlank { pdfFile.id },
                    stage = "DEEP_TEACHING",
                    pageNumbersCsv = partPages.joinToString(","),
                    batchIndex = idx
                )
            )
            if (sectionMarkdown.isBlank()) {
                throw IllegalStateException(
                    if (language == AppLanguage.AR)
                        "لم يُرجع نموذج الذكاء الاصطناعي نصاً للشرح. يرجى المحاولة مرة أخرى."
                    else
                        "The AI model returned an empty explanation. Please try again."
                )
            }

            val completedInPart = partBlocks
                .filter { it.extractionStatus == BlockExtractionStatus.COMPLETED }
                .map { it.blockId }
            coveredBlockIds.addAll(completedInPart)

            generatedSections += DeepTeachingSection(
                sectionIndex = idx,
                title = secTitle,
                pageRangeLabel = rangeLabel,
                contentMarkdown = sectionMarkdown,
                coveredBlockIds = completedInPart
            )
        }

        var unifiedMarkdown = if (generatedSections.size == 1) {
            generatedSections.first().contentMarkdown
        } else {
            generatedSections.joinToString("\n\n---\n\n") { sec ->
                "## ${sec.title} (${sec.pageRangeLabel})\n\n${sec.contentMarkdown}"
            }
        }

        // Post-generation coverage verification: if >= 2 critical source blocks (equations, tables, definitions, figures)
        // were omitted from the generated lecture, run ONE targeted gap-fill sending ONLY those uncovered blocks!
        val missedCriticalBlocks = findUncoveredCriticalBlocks(pkg.orderedBlocks, unifiedMarkdown)
        if (missedCriticalBlocks.size >= 2) {
            val gapFillSlice = missedCriticalBlocks.take(8)
            val gapEvidence = gapFillSlice.joinToString("\n\n") { b ->
                val compactId = DocumentStructureExtractor.formatCompactBlockId(b.pageNumber, b.readingOrder)
                "[B:$compactId|P${b.pageNumber}|${DocumentStructureExtractor.shortTypeCode(b.blockType)}]\n${b.content}"
            }
            if (gapEvidence.length <= 6_500) {
                runCatching {
                    val gapMarkdown = aiService.generateDeepTopicGapFill(
                        documentName = pdfFile.displayName,
                        topicTitle = pkg.resolvedTitle,
                        uncoveredEvidence = gapEvidence,
                        language = language,
                        userSelectedModel = userSelectedModel,
                        auditContext = AiCallAuditContext(
                            documentId = pdfFile.id,
                            documentFingerprint = pdfFile.contentHash.ifBlank { pdfFile.id },
                            stage = "DEEP_TEACHING_GAP_FILL",
                            pageNumbersCsv = gapFillSlice.map { it.pageNumber }.distinct().sorted().joinToString(",")
                        )
                    )
                    if (gapMarkdown.isNotBlank()) {
                        unifiedMarkdown = "$unifiedMarkdown\n\n---\n\n$gapMarkdown"
                        generatedSections += DeepTeachingSection(
                            sectionIndex = generatedSections.size,
                            title = if (language == AppLanguage.AR) "استكمال المعادلات والجداول والتفاصيل" else "Additional Equations, Tables & Details",
                            pageRangeLabel = gapFillSlice.map { it.pageNumber }.distinct().sorted().joinToString(",") { "p.$it" },
                            contentMarkdown = gapMarkdown,
                            coveredBlockIds = gapFillSlice.map { it.blockId }
                        )
                    }
                }
            }
        }

        val retrievedIds = pkg.orderedBlocks.map { it.blockId }.distinct()
        val uncoveredReasons = mutableListOf<String>()
        if (pkg.missingOrOcrPendingPages.isNotEmpty()) {
            uncoveredReasons += if (language == AppLanguage.AR) {
                "صفحات تحتوي على صور/مخططات أو نص غير مقروء وتحتاج OCR: ${pkg.missingOrOcrPendingPages.joinToString(", ")}"
            } else {
                "Pages with scanned/diagram content requiring Vision OCR: ${pkg.missingOrOcrPendingPages.joinToString(", ")}"
            }
        }
        val coveragePct = if (retrievedIds.isEmpty()) 0 else {
            ((coveredBlockIds.size * 100) / retrievedIds.size).coerceIn(0, 100)
        }

        val entity = TopicExplanationEntity(
            explanationId = explanationId,
            subjectId = pdfFile.subjectId,
            documentId = pdfFile.id,
            workflowType = "TOPIC",
            topicId = pkg.primaryTopic?.topicId.orEmpty(),
            topicQuery = topicQuery,
            pageNumber = 0,
            materialHash = sourceBlocksHash,
            languageCode = language.code,
            title = pkg.resolvedTitle,
            fullMarkdown = unifiedMarkdown,
            sectionsJson = encodeSections(generatedSections),
            sourcePageNumbersJson = DocumentStructureExtractor.encodeIntList(pkg.sourcePages),
            retrievedBlockIdsJson = DocumentStructureExtractor.encodeStringList(retrievedIds, 500),
            coveredBlockIdsJson = DocumentStructureExtractor.encodeStringList(coveredBlockIds.toList(), 500),
            uncoveredReasonsJson = DocumentStructureExtractor.encodeStringList(uncoveredReasons),
            coveragePercent = coveragePct,
            modelUsed = targetModelId,
            updatedAtMillis = System.currentTimeMillis()
        )
        dao.upsertTopicExplanation(entity)
        return entity
    }

    /**
     * Workflow A: Complete Page Explanation.
     * Retrieves ALL extracted blocks strictly on [pageNumber] without reprocessing the document,
     * checks the smart cache, and teaches the complete page with exact source coverage tracking.
     */
    suspend fun explainCompletePage(
        pdfFile: PdfFileEntity,
        pages: List<PdfPageEntity>,
        pageNumber: Int,
        pageSnapshot: PdfPageSnapshot?,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        forceRegenerate: Boolean = false
    ): TopicExplanationEntity {
        val docPages = pages.filter { it.pdfFileId == pdfFile.id }.sortedBy { it.pageNumber }
        structureEngine.ensureExtractedStructure(pdfFile, docPages, forceRebuild = false)

        val safePage = pageNumber.coerceIn(1, pdfFile.pageCount.coerceAtLeast(1))
        val materialHash = ContentHashUtil.computeMaterialHash(
            files = listOf(pdfFile),
            pages = docPages,
            scopeFileId = pdfFile.id
        ).ifBlank { "${pdfFile.id}:${pdfFile.pageCount}" }

        if (!forceRegenerate) {
            val cached = dao.getCachedPageExplanation(
                subjectId = pdfFile.subjectId,
                documentId = pdfFile.id,
                pageNumber = safePage,
                materialHash = materialHash,
                languageCode = language.code
            )
            if (cached != null && cached.fullMarkdown.isNotBlank()) {
                return cached
            }
        }

        val pageBlocks = dao.getBlocksForPage(pdfFile.id, safePage)
        val formattedBlocks = if (pageBlocks.isNotEmpty()) {
            pageBlocks.joinToString("\n\n") { b ->
                "[BLOCK:${b.blockId} | PAGE:${b.pageNumber} | TYPE:${b.blockType} | STATUS:${b.extractionStatus}]\n${b.content}"
            }
        } else {
            val fallbackPageText = docPages.firstOrNull { it.pageNumber == safePage }?.extractedText.orEmpty()
            if (fallbackPageText.isNotBlank()) {
                "[PAGE:$safePage]\n$fallbackPageText"
            } else {
                "[PAGE:$safePage | STATUS:NEEDS_OCR] No extracted text found; inspect visual snapshot if attached."
            }
        }

        val markdown = aiService.generateCompletePageExplanation(
            documentName = pdfFile.displayName,
            pageNumber = safePage,
            pageBlocksContent = formattedBlocks,
            pageSnapshot = pageSnapshot,
            language = language,
            userSelectedModel = userSelectedModel,
            auditContext = AiCallAuditContext(
                documentId = pdfFile.id,
                documentFingerprint = pdfFile.contentHash.ifBlank { pdfFile.id },
                stage = "PAGE_EXPLANATION",
                pageNumbersCsv = safePage.toString()
            )
        )
        if (markdown.isBlank()) {
            throw IllegalStateException(
                if (language == AppLanguage.AR)
                    "لم يُرجع نموذج الذكاء الاصطناعي شرحاً للصفحة $safePage. يرجى المحاولة مرة أخرى."
                else
                    "The AI model returned an empty explanation for page $safePage. Please try again."
            )
        }

        val retrievedIds = pageBlocks.map { it.blockId }
        val completedIds = pageBlocks
            .filter { it.extractionStatus == BlockExtractionStatus.COMPLETED }
            .map { it.blockId }
        val pendingBlocks = pageBlocks.filter { it.extractionStatus != BlockExtractionStatus.COMPLETED }
        val uncoveredReasons = if (pendingBlocks.isNotEmpty() && pageSnapshot == null) {
            listOf(
                if (language == AppLanguage.AR)
                    "تحتوي صفحة $safePage على عناصر غير مستخرجة نصياً وتحتاج OCR."
                else
                    "Page $safePage contains non-extracted/scanned elements requiring OCR."
            )
        } else emptyList()

        val coveragePct = when {
            retrievedIds.isEmpty() -> if (pageSnapshot != null) 100 else 0
            pageSnapshot != null -> 100
            else -> ((completedIds.size * 100) / retrievedIds.size).coerceIn(0, 100)
        }

        val title = if (language == AppLanguage.AR) {
            "شرح صفحة $safePage — ${pdfFile.displayName.removeSuffix(".pdf")}"
        } else {
            "Page $safePage Complete Explanation — ${pdfFile.displayName.removeSuffix(".pdf")}"
        }

        val explanationId = "exp_page_${pdfFile.id.take(24)}_p${safePage}_${language.code}"
        val entity = TopicExplanationEntity(
            explanationId = explanationId,
            subjectId = pdfFile.subjectId,
            documentId = pdfFile.id,
            workflowType = "PAGE",
            topicId = "",
            topicQuery = "page $safePage",
            pageNumber = safePage,
            materialHash = materialHash,
            languageCode = language.code,
            title = title,
            fullMarkdown = markdown,
            sectionsJson = encodeSections(
                listOf(
                    DeepTeachingSection(
                        sectionIndex = 0,
                        title = title,
                        pageRangeLabel = "p.$safePage",
                        contentMarkdown = markdown,
                        coveredBlockIds = completedIds
                    )
                )
            ),
            sourcePageNumbersJson = DocumentStructureExtractor.encodeIntList(listOf(safePage)),
            retrievedBlockIdsJson = DocumentStructureExtractor.encodeStringList(retrievedIds),
            coveredBlockIdsJson = DocumentStructureExtractor.encodeStringList(completedIds),
            uncoveredReasonsJson = DocumentStructureExtractor.encodeStringList(uncoveredReasons),
            coveragePercent = coveragePct,
            modelUsed = DocumentIntelligenceModelConfig.deepTeachingModel(userSelectedModel).modelId,
            updatedAtMillis = System.currentTimeMillis()
        )
        dao.upsertTopicExplanation(entity)
        return entity
    }

    companion object {
        /**
         * Pure deterministic Topic Knowledge Assembly over in-memory topics, blocks, and chunks.
         * Collects:
         *  1. Exact & fuzzy matched topic nodes + ALL descendant subtopics/concepts
         *  2. Linked cross-chapter related topics
         *  3. ALL referenced blockIds & chunk blockIds
         *  4. Full-document lexical sweep across ALL blocks (capturing mentions on distant pages
         *     even outside the first chapter, e.g., pages 12, 18, 24, 35, and 67!)
         *  5. Pedagogical ordering: Foundations/Definitions -> Headings/Prose -> Equations/Mechanisms -> Tables/Figures -> Clinical/Examples.
         */
        fun assembleFromMemory(
            topicQuery: String,
            topicId: String? = null,
            allTopics: List<KnowledgeTopicEntity>,
            allBlocks: List<DocumentBlockEntity>,
            allChunks: List<SemanticChunkEntity>
        ): TopicKnowledgePackage {
            val normQuery = RagRetriever.normalizeForSearch(topicQuery)
            val queryTokens = normQuery.split(' ').filter { it.length >= 2 }.distinct()
            val topicsById = allTopics.associateBy { it.topicId }
            val blocksById = allBlocks.associateBy { it.blockId }

            // Step 1 & 2: Match primary topic + ALL nested descendants + related cross-chapter topics
            val primaryTopic = topicId?.takeIf { it.isNotBlank() }?.let { topicsById[it] }
                ?: allTopics.firstOrNull { it.normalizedTitle == normQuery }
                ?: allTopics.maxByOrNull { scoreTopicMatch(it, normQuery, queryTokens) }
                    ?.takeIf { scoreTopicMatch(it, normQuery, queryTokens) >= 1.5 }

            val matchedTopicMap = linkedMapOf<String, KnowledgeTopicEntity>()
            fun collectSubtree(rootId: String) {
                val node = topicsById[rootId] ?: return
                if (matchedTopicMap.putIfAbsent(node.topicId, node) != null) return
                allTopics.filter { it.parentTopicId == node.topicId }.forEach { child ->
                    collectSubtree(child.topicId)
                }
            }

            if (primaryTopic != null) {
                collectSubtree(primaryTopic.topicId)
                // Also pull strongly related cross-chapter topics
                DocumentStructureExtractor.parseJsonStringList(primaryTopic.relatedTopicIdsJson).forEach { relId ->
                    topicsById[relId]?.let { matchedTopicMap.putIfAbsent(it.topicId, it) }
                }
            }

            // Also include any other topics across distant chapters whose title/terminology/summary matches the query
            for (topic in allTopics) {
                if (scoreTopicMatch(topic, normQuery, queryTokens) >= 2.0) {
                    collectSubtree(topic.topicId)
                }
            }

            val matchedTopics = matchedTopicMap.values.toList()
            val candidateBlockIds = linkedSetOf<String>()

            // Step 3: Collect all blockIds referenced directly by matched topics and their semantic chunks
            for (topic in matchedTopics) {
                candidateBlockIds.addAll(DocumentStructureExtractor.parseJsonStringList(topic.blockIdsJson))
                val topicChunkIds = DocumentStructureExtractor.parseJsonStringList(topic.chunkIdsJson).toSet()
                allChunks.filter { it.chunkId in topicChunkIds }.forEach { ch ->
                    candidateBlockIds.addAll(DocumentStructureExtractor.parseJsonStringList(ch.blockIdsJson))
                }
                // Also gather blocks on pages explicitly tied to this topic when blockIds list is sparse
                if (candidateBlockIds.size < 4) {
                    val topicPages = DocumentStructureExtractor.parseJsonIntList(topic.pageNumbersJson).toSet()
                    allBlocks.filter { it.pageNumber in topicPages }.forEach { b ->
                        val bNorm = RagRetriever.normalizeForSearch(b.content)
                        if (queryTokens.any { bNorm.contains(it) } || bNorm.contains(topic.normalizedTitle)) {
                            candidateBlockIds += b.blockId
                        }
                    }
                }
            }

            // Step 4 & 5: Full-document lexical sweep across ALL blocks & chunks to catch every
            // distributed mention, table, equation, figure, and clinical note across the entire PDF!
            val expandedSearchTerms = buildSet {
                if (normQuery.length >= 3) add(normQuery)
                addAll(queryTokens.filter { it.length >= 3 })
                primaryTopic?.let { pt ->
                    if (pt.normalizedTitle.length >= 3) add(pt.normalizedTitle)
                    DocumentStructureExtractor.parseJsonStringList(pt.terminologyJson)
                        .map { RagRetriever.normalizeForSearch(it) }
                        .filter { it.length >= 4 }
                        .take(12)
                        .forEach { add(it) }
                }
            }

            if (expandedSearchTerms.isNotEmpty()) {
                val minTokenHits = when {
                    queryTokens.size <= 1 -> 1
                    queryTokens.size <= 3 -> 1
                    else -> 2
                }
                for (block in allBlocks) {
                    if (block.blockId in candidateBlockIds) continue
                    val normContent = RagRetriever.normalizeForSearch(block.content)
                    val exactPhrase = normQuery.length >= 4 && normContent.contains(normQuery)
                    val primaryTitleHit = primaryTopic != null &&
                        primaryTopic.normalizedTitle.length >= 4 &&
                        normContent.contains(primaryTopic.normalizedTitle)
                    val tokenHits = queryTokens.count { tok ->
                        normContent.contains(tok) || normContent.contains(RagRetriever.stemArabicToken(tok))
                    }
                    if (exactPhrase || primaryTitleHit || tokenHits >= minTokenHits) {
                        candidateBlockIds += block.blockId
                        // Also include immediately adjacent table/equation/caption blocks on the same page
                        // so a table or equation is never separated from its surrounding explanation!
                        allBlocks.filter {
                            it.documentId == block.documentId &&
                                it.pageNumber == block.pageNumber &&
                                kotlin.math.abs(it.readingOrder - block.readingOrder) == 1 &&
                                it.blockType in setOf(
                                    DocumentBlockType.TABLE,
                                    DocumentBlockType.EQUATION,
                                    DocumentBlockType.CAPTION,
                                    DocumentBlockType.FIGURE,
                                    DocumentBlockType.DEFINITION
                                )
                        }.forEach { neighbor -> candidateBlockIds += neighbor.blockId }
                    }
                }
            }

            // Step 6 & 7: Materialize blocks & sort into a coherent educational + chronological sequence
            val assembledBlocks = candidateBlockIds
                .mapNotNull { blocksById[it] }
                .distinctBy { it.blockId }
                .sortedWith(
                    compareBy<DocumentBlockEntity> { blockPedagogicalPhase(it) }
                        .thenBy { it.pageNumber }
                        .thenBy { it.readingOrder }
                )

            val sourcePages = assembledBlocks
                .filter { it.extractionStatus == BlockExtractionStatus.COMPLETED }
                .map { it.pageNumber }
                .distinct()
                .sorted()

            val relevantPageSet = (sourcePages + matchedTopics.flatMap {
                DocumentStructureExtractor.parseJsonIntList(it.pageNumbersJson)
            }).toSet()

            val missingOrOcrPendingPages = allBlocks
                .filter {
                    it.pageNumber in relevantPageSet &&
                        it.extractionStatus != BlockExtractionStatus.COMPLETED
                }
                .map { it.pageNumber }
                .distinct()
                .sorted()

            val crossRefs = matchedTopics
                .flatMap { DocumentStructureExtractor.parseJsonStringList(it.crossReferencesJson) }
                .distinct()

            return TopicKnowledgePackage(
                topicQuery = topicQuery,
                resolvedTitle = primaryTopic?.title ?: topicQuery.trim().ifBlank { "Topic" },
                primaryTopic = primaryTopic,
                matchedTopics = matchedTopics,
                orderedBlocks = assembledBlocks,
                sourcePages = sourcePages,
                missingOrOcrPendingPages = missingOrOcrPendingPages,
                relatedCrossReferences = crossRefs,
                totalChars = assembledBlocks.sumOf { it.content.length }
            )
        }

        private fun scoreTopicMatch(
            topic: KnowledgeTopicEntity,
            normQuery: String,
            queryTokens: List<String>
        ): Double {
            if (normQuery.isBlank()) return 0.0
            var score = 0.0
            if (topic.normalizedTitle == normQuery) score += 10.0
            else if (topic.normalizedTitle.contains(normQuery) || normQuery.contains(topic.normalizedTitle)) score += 5.5

            val searchable = RagRetriever.normalizeForSearch(
                buildString {
                    append(topic.title).append(' ')
                    append(topic.summary).append(' ')
                    append(DocumentStructureExtractor.parseJsonStringList(topic.terminologyJson).joinToString(" ")).append(' ')
                    append(DocumentStructureExtractor.parseJsonStringList(topic.definitionsJson).joinToString(" "))
                }
            )
            if (normQuery.length >= 4 && searchable.contains(normQuery)) score += 3.0
            for (tok in queryTokens) {
                val stemmed = RagRetriever.stemArabicToken(tok)
                if (topic.normalizedTitle.contains(tok) || topic.normalizedTitle.contains(stemmed)) {
                    score += 1.8
                } else if (searchable.contains(tok) || searchable.contains(stemmed)) {
                    score += 0.9
                }
            }
            return score
        }

        /**
         * Orders assembled blocks into a logical educational teaching sequence:
         * 0: Foundations (Headings & Definitions)
         * 1: Core Explanations, Lists & Mechanisms
         * 2: Equations, Tables & Figures
         * 3: OCR-pending / diagnostic notices
         */
        private fun blockPedagogicalPhase(block: DocumentBlockEntity): Int = when {
            block.extractionStatus != BlockExtractionStatus.COMPLETED -> 3
            block.blockType == DocumentBlockType.DEFINITION -> 0
            block.blockType == DocumentBlockType.HEADING -> 0
            block.blockType == DocumentBlockType.PARAGRAPH || block.blockType == DocumentBlockType.LIST -> 1
            block.blockType == DocumentBlockType.EQUATION ||
                block.blockType == DocumentBlockType.TABLE ||
                block.blockType == DocumentBlockType.FIGURE ||
                block.blockType == DocumentBlockType.CAPTION -> 2
            else -> 1
        }

        internal fun partitionBlocksForTeaching(
            blocks: List<DocumentBlockEntity>,
            maxCharsPerSection: Int,
            maxSections: Int = 6
        ): List<List<DocumentBlockEntity>> {
            if (blocks.isEmpty()) return emptyList()
            val partitions = mutableListOf<MutableList<DocumentBlockEntity>>()
            var current = mutableListOf<DocumentBlockEntity>()
            var chars = 0
            for (block in blocks) {
                if (current.isNotEmpty() && chars + block.content.length > maxCharsPerSection) {
                    partitions += current
                    current = mutableListOf()
                    chars = 0
                }
                current += block
                chars += block.content.length + 60
            }
            if (current.isNotEmpty()) partitions += current
            // Never drop any block! If a gigantic topic exceeds maxSections, merge overflow blocks into the last section.
            if (partitions.size > maxSections && maxSections >= 1) {
                val head = partitions.take(maxSections - 1).toMutableList()
                val mergedTail = partitions.drop(maxSections - 1).flatten().toMutableList()
                head += mergedTail
                return head
            }
            return partitions
        }

        private fun deriveSectionTitle(
            index: Int,
            total: Int,
            topicTitle: String,
            pageRange: String,
            language: AppLanguage
        ): String {
            if (total <= 1) return topicTitle
            return if (language == AppLanguage.AR) {
                when (index) {
                    0 -> "الجزء 1: الأساسيات والمفاهيم الجوهرية — $topicTitle"
                    1 -> "الجزء 2: الآليات والتفاصيل العلمية والمعادلات — $topicTitle"
                    2 -> "الجزء 3: التنظيم والجداول والمقارنات والتطبيقات — $topicTitle"
                    else -> "الجزء ${index + 1}: استكمال التغطية الشاملة ($pageRange) — $topicTitle"
                }
            } else {
                when (index) {
                    0 -> "Part 1: Foundations, Definitions & Core Concepts — $topicTitle"
                    1 -> "Part 2: Detailed Mechanisms, Reactions & Equations — $topicTitle"
                    2 -> "Part 3: Regulation, Tables, Comparisons & Applications — $topicTitle"
                    else -> "Part ${index + 1}: Extended Coverage ($pageRange) — $topicTitle"
                }
            }
        }

        fun encodeSections(sections: List<DeepTeachingSection>): String {
            val arr = JSONArray()
            sections.forEach { s ->
                arr.put(
                    JSONObject().apply {
                        put("sectionIndex", s.sectionIndex)
                        put("title", s.title)
                        put("pageRangeLabel", s.pageRangeLabel)
                        put("contentMarkdown", s.contentMarkdown)
                        put("coveredBlockIds", JSONArray(s.coveredBlockIds))
                    }
                )
            }
            return arr.toString()
        }

        fun decodeSections(rawJson: String): List<DeepTeachingSection> {
            if (rawJson.isBlank() || rawJson == "[]") return emptyList()
            val out = mutableListOf<DeepTeachingSection>()
            runCatching {
                val arr = JSONArray(rawJson)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val ids = mutableListOf<String>()
                    val idArr = obj.optJSONArray("coveredBlockIds")
                    if (idArr != null) {
                        for (j in 0 until idArr.length()) {
                            idArr.optString(j).takeIf { it.isNotBlank() }?.let { ids += it }
                        }
                    }
                    out += DeepTeachingSection(
                        sectionIndex = obj.optInt("sectionIndex", i),
                        title = obj.optString("title"),
                        pageRangeLabel = obj.optString("pageRangeLabel"),
                        contentMarkdown = obj.optString("contentMarkdown"),
                        coveredBlockIds = ids
                    )
                }
            }
            return out
        }
        /**
         * Verifies whether critical retrieved blocks (equations, tables, definitions, figures/captions)
         * were reflected in [generatedMarkdown], returning only blocks that appear completely omitted.
         */
        internal fun findUncoveredCriticalBlocks(
            blocks: List<DocumentBlockEntity>,
            generatedMarkdown: String
        ): List<DocumentBlockEntity> {
            val normOut = RagRetriever.normalizeForSearch(generatedMarkdown)
            if (normOut.isBlank()) return emptyList()
            val criticalTypes = setOf(
                DocumentBlockType.EQUATION,
                DocumentBlockType.TABLE,
                DocumentBlockType.DEFINITION,
                DocumentBlockType.FIGURE,
                DocumentBlockType.CAPTION
            )
            return blocks.filter { b ->
                b.extractionStatus == BlockExtractionStatus.COMPLETED &&
                    b.blockType in criticalTypes &&
                    b.content.length >= 25 &&
                    !b.content.startsWith("[Visual diagram/figure")
            }.filter { block ->
                val tokens = RagRetriever.normalizeForSearch(block.content)
                    .split(' ')
                    .filter { it.length >= 4 }
                    .distinct()
                    .take(8)
                if (tokens.isEmpty()) {
                    false
                } else {
                    val matched = tokens.count { tok -> normOut.contains(tok) }
                    val minNeeded = if (tokens.size <= 3) 1 else 2
                    matched < minNeeded
                }
            }
        }
    }
}
