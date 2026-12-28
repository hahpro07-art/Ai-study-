package com.example.domain.intelligence

import com.example.core.AppLanguage
import com.example.core.proseLanguage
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
import com.example.data.local.TopicExplanationVersionEntity
import com.example.domain.ai.AiCallAuditContext
import com.example.domain.ai.ContentHashUtil
import com.example.domain.ai.TokenEstimator
import com.example.domain.rag.RagRetriever
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject

/**
 * Explicit structured scope enforced during Deep Topic Teaching so main explanation
 * evidence is strictly confined to the selected topic and never leaks sibling/unrelated topics.
 */
data class TopicTeachingScope(
    val documentId: String,
    val selectedTopicId: String,
    val topicTitle: String,
    val allowedPageNumbers: Set<Int>,
    val allowedChunkIds: Set<String>,
    val allowedBlockIds: Set<String>
)

/**
 * Isolated optional reference to a genuinely related topic in the same PDF,
 * displayed ONLY in the optional closing section ("Related Topics — مواضيع مرتبطة").
 */
data class RelatedTopicSuggestion(
    val topicId: String,
    val topicTitle: String,
    val knownPageNumbers: List<Int>,
    val relationshipSummary: String,
    val whyItHelps: String
)

/**
 * Complete Topic Knowledge Package assembled strictly for the selected topic
 * (including its direct nested subtopics/concepts), with related topics isolated separately.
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
    val totalChars: Int,
    val scope: TopicTeachingScope? = null,
    val relatedTopicSuggestions: List<RelatedTopicSuggestion> = emptyList()
)

data class DeepTeachingSection(
    val sectionIndex: Int,
    val title: String,
    val pageRangeLabel: String,
    val contentMarkdown: String,
    val coveredBlockIds: List<String>,
    val practiceLine: String = ""
)

data class DeepTeachingProgress(
    val topicTitle: String,
    val currentSection: Int,
    val totalSections: Int,
    val statusLabel: String
)

/**
 * Thread-safe resumable checkpoint store for multi-section Deep Topic Teaching runs.
 * Preserves completed non-empty sections if a later section fails (e.g., Gemini empty response
 * or transient interruption), resumes cleanly without regenerating or duplicating completed
 * sections, and strictly refuses to persist empty/blank sections as valid.
 */
object DeepTeachingSectionCheckpointStore {
    private val checkpoints = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.ConcurrentHashMap<Int, DeepTeachingSection>>()

    fun buildKey(explanationId: String, sourceBlocksHash: String, languageCode: String): String =
        "$explanationId::$sourceBlocksHash::$languageCode"

    fun saveCompletedSection(checkpointKey: String, section: DeepTeachingSection): Boolean {
        if (section.contentMarkdown.isBlank()) return false
        val bucket = checkpoints.computeIfAbsent(checkpointKey) {
            java.util.concurrent.ConcurrentHashMap()
        }
        bucket[section.sectionIndex] = section
        return true
    }

    fun getCompletedSection(checkpointKey: String, sectionIndex: Int): DeepTeachingSection? =
        checkpoints[checkpointKey]?.get(sectionIndex)?.takeIf { it.contentMarkdown.isNotBlank() }

    fun getCompletedSectionsOrdered(checkpointKey: String): List<DeepTeachingSection> =
        checkpoints[checkpointKey]
            ?.values
            ?.filter { it.contentMarkdown.isNotBlank() }
            ?.sortedBy { it.sectionIndex }
            .orEmpty()

    fun clearCheckpoint(checkpointKey: String) {
        checkpoints.remove(checkpointKey)
    }

    fun clearAll() {
        checkpoints.clear()
    }
}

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
            if (map != null) {
                dao.getTopicsForMap(map.mapId).filter { it.documentId == documentId }
            } else {
                // Strictly isolated to this documentId — NEVER leak topics from other files!
                dao.getTopicsForDocument(documentId)
            }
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
        regenerationReason: String = "",
        onProgress: (DeepTeachingProgress) -> Unit = {}
    ): TopicExplanationEntity {
        val language = com.example.core.AcademicLanguageRuntime.currentLearningLanguage.proseLanguage
        val docPages = pages.filter { it.pdfFileId == pdfFile.id }.sortedBy { it.pageNumber }
        structureEngine.ensureExtractedStructure(pdfFile, docPages, forceRebuild = false)

        val materialHash = ContentHashUtil.computeMaterialHash(
            files = listOf(pdfFile),
            pages = docPages,
            scopeFileId = pdfFile.id
        ).ifBlank { "${pdfFile.id}:${pdfFile.pageCount}" }

        val pkg = assembleTopicPackage(
            subjectId = pdfFile.subjectId,
            documentId = pdfFile.id,
            topicQuery = topicQuery,
            topicId = topicId
        )

        val resolvedTopicId = topicId?.trim()?.ifBlank { null } ?: pkg.primaryTopic?.topicId.orEmpty()
        val explanationId = buildStableTopicExplanationId(
            documentId = pdfFile.id,
            topicId = resolvedTopicId,
            topicQuery = topicQuery,
            languageCode = com.example.core.learningCacheCode,
            includeExternalKnowledge = includeExternalKnowledge
        )
        val targetModelOption = DocumentIntelligenceModelConfig.deepTeachingModel(userSelectedModel)
        val targetModelId = targetModelOption.modelId
        val resolvedProviderName = userSelectedModel.provider.name

        // Deterministic cache hash keyed by assembled source blocks + model + pipeline version
        val sourceBlocksHash = TokenEstimator.shortSha256(
            buildString {
                append(pdfFile.id).append('|').append(targetModelId).append("|v").append(ProcessingPipelineVersion.CURRENT).append('|')
                pkg.orderedBlocks.forEach { b ->
                    append(b.blockId).append(':').append(b.content.hashCode()).append(',')
                }
            }
        )

        // Smart cache lookup: 0 AI calls if topic was already explained for this exact document & topic!
        if (!forceRegenerate) {
            val cached = dao.getTopicExplanationById(explanationId)
                ?: resolvedTopicId.takeIf { it.isNotBlank() }?.let {
                    dao.getLatestExplanationForTopicInDocument(pdfFile.id, it, "TOPIC")
                }
            if (cached != null &&
                cached.documentId == pdfFile.id &&
                cached.languageCode == com.example.core.learningCacheCode &&
                cached.fullMarkdown.isNotBlank() &&
                cached.modelUsed.isNotBlank() &&
                (cached.materialHash == sourceBlocksHash || cached.materialHash == materialHash || resolvedTopicId.isNotBlank())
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
                languageCode = com.example.core.learningCacheCode,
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

        // Optional holistic context from the file's independent Document Summary ("ملخص الملف").
        // Read-only: gives the AI a big-picture map to connect ideas across the file while staying
        // strictly anchored to this topic's source blocks and independent of any per-topic summary.
        val savedDocumentSummary = runCatching {
            dao.getTopicExplanationById(DocumentSummaryEngine.summaryExplanationId(pdfFile.id))
                ?: dao.getLatestExplanationForTopicInDocument(
                    documentId = pdfFile.id,
                    topicId = DocumentSummaryEngine.summaryTopicId(pdfFile.id),
                    workflowType = DocumentSummaryEngine.WORKFLOW_DOCUMENT_SUMMARY
                )
        }.getOrNull()
        val bigPictureSummaryContext = DocumentSummaryEngine.buildBigPictureSummaryContext(savedDocumentSummary)

        // Strictly scoped topic metadata ONLY from the selected primary topic (and its own direct subtopics).
        // NEVER inject other topics or cross-chapter related topics into the main explanation body!
        val scopedTopicContext = buildString {
            pkg.primaryTopic?.let { primary ->
                val defs = DocumentStructureExtractor.parseJsonStringList(primary.definitionsJson)
                val eqs = DocumentStructureExtractor.parseJsonStringList(primary.equationsJson)
                val mechs = DocumentStructureExtractor.parseJsonStringList(primary.mechanismsJson)
                val clin = DocumentStructureExtractor.parseJsonStringList(primary.clinicalAppsJson)
                if (defs.isNotEmpty()) appendLine("Scoped Topic Definitions: ${defs.take(8).joinToString(" | ")}")
                if (mechs.isNotEmpty()) appendLine("Scoped Topic Mechanisms/Pathways: ${mechs.take(8).joinToString(" | ")}")
                if (eqs.isNotEmpty()) appendLine("Scoped Topic Equations: ${eqs.take(8).joinToString(" | ")}")
                if (clin.isNotEmpty()) appendLine("Scoped Topic Clinical Connections: ${clin.take(6).joinToString(" | ")}")
            }
            val directSubtopics = pkg.matchedTopics.filter { it.topicId != pkg.primaryTopic?.topicId }
            if (directSubtopics.isNotEmpty()) {
                appendLine("Direct Subtopics Within This Topic Only:")
                directSubtopics.take(15).forEach { t ->
                    val pagesStr = DocumentStructureExtractor.parseJsonIntList(t.pageNumbersJson).joinToString(",")
                    appendLine("- ${t.title} [${t.nodeType}] (pages: $pagesStr)")
                }
            }
            if (bigPictureSummaryContext.isNotBlank()) {
                appendLine()
                appendLine(bigPictureSummaryContext)
                appendLine()
            }
            if (forceRegenerate) {
                appendLine(
                    if (regenerationReason.isNotBlank()) {
                        "RE-EXPLANATION DIRECTIVE: The student requested a fresh re-explanation ($regenerationReason). Explain the underlying WHY and HOW more clearly with structured intuition, step-by-step reasoning, and concrete examples grounded strictly in the source pages."
                    } else {
                        "RE-EXPLANATION DIRECTIVE: The student requested a fresh, clearer, more thorough re-explanation. Prioritize deep conceptual understanding (why and how) over dry translation, strictly citing the source pages."
                    }
                )
            }
            if (includeExternalKnowledge) {
                appendLine(
                    "EXTERNAL CONTEXT SEPARATION RULE: Any supplementary context not explicitly present in the source file MUST be placed under a clearly labeled note: [معلومة إضافية من خارج المصدر / Additional Context Outside Source] and NEVER attributed to the file."
                )
            } else {
                appendLine(
                    "STRICT GROUNDING RULE: Never invent facts or attribute information to the file if it does not appear in the provided blocks."
                )
            }
        }.trim()

        val checkpointKey = DeepTeachingSectionCheckpointStore.buildKey(
            explanationId = explanationId,
            sourceBlocksHash = sourceBlocksHash,
            languageCode = com.example.core.learningCacheCode
        )
        if (forceRegenerate) {
            DeepTeachingSectionCheckpointStore.clearCheckpoint(checkpointKey)
        }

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

            val restoredSection = DeepTeachingSectionCheckpointStore.getCompletedSection(checkpointKey, idx)
            if (restoredSection != null) {
                onProgress(
                    DeepTeachingProgress(
                        topicTitle = pkg.resolvedTitle,
                        currentSection = idx + 1,
                        totalSections = totalSections,
                        statusLabel = if (language == AppLanguage.AR)
                            "استعادة القسم المكتمل (${idx + 1}/$totalSections — $rangeLabel)..."
                        else
                            "Restoring completed section (${idx + 1}/$totalSections — $rangeLabel)..."
                    )
                )
                coveredBlockIds.addAll(restoredSection.coveredBlockIds)
                generatedSections += restoredSection
                return@forEachIndexed
            }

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

            var sectionMarkdown = aiService.generateDeepTopicTeachingSection(
                documentName = pdfFile.displayName,
                topicTitle = pkg.resolvedTitle,
                sectionTitle = secTitle,
                sectionIndex = idx,
                totalSections = totalSections,
                assembledEvidence = formattedEvidence,
                relatedTopicsContext = scopedTopicContext,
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
            // Remove practice metadata before checking coverage or exporting the lesson.
            val practicePages = partBlocks.filter {
                it.extractionStatus == BlockExtractionStatus.COMPLETED && it.content.isNotBlank()
            }.map { it.pageNumber }.distinct()
            val (lesson, practiceLine) = TopicPractice.extract(sectionMarkdown, practicePages)
            sectionMarkdown = lesson
            if (sectionMarkdown.isBlank()) {
                throw IllegalStateException(
                    if (language == AppLanguage.AR)
                        "لم يُرجع نموذج الذكاء الاصطناعي نصاً للقسم (${idx + 1}/$totalSections). تم حفظ الأقسام المكتملة سابقاً للمتابعة دون فقدان."
                    else
                        "The AI model returned empty output for section ${idx + 1}/$totalSections. Previously completed sections were preserved for resume."
                )
            }

            // Immediate per-section missing-page check: recover any skipped page right now and splice it in page order
            val missedSectionPages = findUncoveredPagesInSection(partBlocks, sectionMarkdown)
            if (missedSectionPages.isNotEmpty()) {
                val missedBlocks = partBlocks.filter {
                    it.pageNumber in missedSectionPages && it.extractionStatus == BlockExtractionStatus.COMPLETED
                }
                val missedEvidence = missedBlocks.joinToString("\n\n") { b ->
                    val compactId = DocumentStructureExtractor.formatCompactBlockId(b.pageNumber, b.readingOrder)
                    "[B:$compactId|P${b.pageNumber}|${DocumentStructureExtractor.shortTypeCode(b.blockType)}]\n${b.content}"
                }
                if (missedEvidence.isNotBlank() && missedEvidence.length <= 6_500) {
                    runCatching {
                        val recovered = aiService.generateDeepTopicGapFill(
                            documentName = pdfFile.displayName,
                            topicTitle = pkg.resolvedTitle,
                            uncoveredEvidence = missedEvidence,
                            language = language,
                            userSelectedModel = userSelectedModel,
                            auditContext = AiCallAuditContext(
                                documentId = pdfFile.id,
                                documentFingerprint = pdfFile.contentHash.ifBlank { pdfFile.id },
                                stage = "DEEP_TEACHING_PAGE_REPAIR",
                                pageNumbersCsv = missedSectionPages.joinToString(","),
                                batchIndex = idx
                            )
                        )
                        if (recovered.isNotBlank()) {
                            sectionMarkdown = WholeDocumentStudyEngine.mergeRepairedPagesInOrder(
                                existingMarkdown = sectionMarkdown,
                                repairedMarkdown = recovered,
                                orderedUnitPages = partPages
                            )
                        }
                    }
                }
            }

            val completedInPart = partBlocks
                .filter { it.extractionStatus == BlockExtractionStatus.COMPLETED }
                .map { it.blockId }
            coveredBlockIds.addAll(completedInPart)

            val completedSection = DeepTeachingSection(
                sectionIndex = idx,
                title = secTitle,
                pageRangeLabel = rangeLabel,
                contentMarkdown = sectionMarkdown,
                coveredBlockIds = completedInPart,
                practiceLine = practiceLine
            )
            DeepTeachingSectionCheckpointStore.saveCompletedSection(checkpointKey, completedSection)
            generatedSections += completedSection
        }

        var unifiedMarkdown = if (generatedSections.size == 1) {
            generatedSections.first().contentMarkdown
        } else {
            generatedSections.joinToString("\n\n---\n\n") { sec ->
                "## ${sec.title} (${sec.pageRangeLabel})\n\n${sec.contentMarkdown}"
            }
        }

        // Post-generation coverage verification: if >= 2 critical source blocks (equations, tables, definitions, figures)
        // were omitted from the generated lecture, run ONE targeted gap-fill sending ONLY those uncovered blocks
        // and splice them in page order rather than dumping pages late at the end!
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
                        unifiedMarkdown = WholeDocumentStudyEngine.mergeRepairedPagesInOrder(
                            existingMarkdown = unifiedMarkdown,
                            repairedMarkdown = gapMarkdown,
                            orderedUnitPages = pkg.sourcePages
                        )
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

        // Strictly isolated optional closing section: "Related Topics — مواضيع مرتبطة".
        // NEVER mixed into the main explanation; completely omitted if no genuinely related topics exist.
        val relatedClosingSection = formatOptionalRelatedTopicsSection(
            suggestions = pkg.relatedTopicSuggestions,
            language = language
        )
        if (relatedClosingSection.isNotBlank()) {
            unifiedMarkdown = "$unifiedMarkdown\n\n---\n\n$relatedClosingSection"
            generatedSections += DeepTeachingSection(
                sectionIndex = generatedSections.size,
                title = RELATED_TOPICS_SECTION_TITLE,
                pageRangeLabel = pkg.relatedTopicSuggestions
                    .flatMap { it.knownPageNumbers }
                    .distinct()
                    .sorted()
                    .takeIf { it.isNotEmpty() }
                    ?.joinToString(",") { "p.$it" }
                    .orEmpty(),
                contentMarkdown = relatedClosingSection,
                coveredBlockIds = emptyList()
            )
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

        if (unifiedMarkdown.isBlank()) {
            throw IllegalStateException(
                if (language == AppLanguage.AR)
                    "تعذّر حفظ الشرح لأن النموذج أرجع نصاً فارغاً. يرجى المحاولة مرة أخرى."
                else
                    "Could not save explanation because the AI returned empty output. Please retry."
            )
        }

        val now = System.currentTimeMillis()
        val existingRow = dao.getTopicExplanationById(explanationId)
        val existingVersions = dao.getVersionsForExplanation(explanationId)
        // Backfill pre-existing row as v1 if version history table did not yet record it
        if (existingRow != null && existingRow.fullMarkdown.isNotBlank() && existingVersions.isEmpty()) {
            dao.upsertExplanationVersion(
                TopicExplanationVersionEntity(
                    versionId = "${existingRow.explanationId}::v${existingRow.versionNumber.coerceAtLeast(1)}",
                    explanationId = existingRow.explanationId,
                    subjectId = existingRow.subjectId,
                    documentId = existingRow.documentId,
                    topicId = existingRow.topicId,
                    topicTitle = existingRow.title,
                    workflowType = existingRow.workflowType,
                    versionNumber = existingRow.versionNumber.coerceAtLeast(1),
                    languageCode = existingRow.languageCode,
                    fullMarkdown = existingRow.fullMarkdown,
                    sectionsJson = existingRow.sectionsJson,
                    sourcePageNumbersJson = existingRow.sourcePageNumbersJson,
                    retrievedBlockIdsJson = existingRow.retrievedBlockIdsJson,
                    coveredBlockIdsJson = existingRow.coveredBlockIdsJson,
                    uncoveredReasonsJson = existingRow.uncoveredReasonsJson,
                    coveragePercent = existingRow.coveragePercent,
                    providerUsed = existingRow.providerUsed.ifBlank { "GEMINI" },
                    modelUsed = existingRow.modelUsed,
                    regenerationReason = existingRow.regenerationReason,
                    createdAtMillis = existingRow.createdAtMillis.takeIf { it > 0L } ?: existingRow.updatedAtMillis
                )
            )
        }
        val maxPriorVersion = dao.getMaxVersionNumberForExplanation(explanationId) ?: 0
        val nextVersionNumber = maxPriorVersion + 1
        val totalVersionsCount = dao.getVersionCountForExplanation(explanationId) + 1
        val encodedSections = encodeSections(generatedSections)
        val encodedPages = DocumentStructureExtractor.encodeIntList(pkg.sourcePages)
        val encodedRetrieved = DocumentStructureExtractor.encodeStringList(retrievedIds, 500)
        val encodedCovered = DocumentStructureExtractor.encodeStringList(coveredBlockIds.toList(), 500)
        val encodedUncovered = DocumentStructureExtractor.encodeStringList(uncoveredReasons)

        val entity = TopicExplanationEntity(
            explanationId = explanationId,
            subjectId = pdfFile.subjectId,
            documentId = pdfFile.id,
            workflowType = "TOPIC",
            topicId = resolvedTopicId,
            topicQuery = topicQuery,
            pageNumber = 0,
            materialHash = sourceBlocksHash,
            languageCode = com.example.core.learningCacheCode,
            title = pkg.resolvedTitle,
            fullMarkdown = unifiedMarkdown,
            sectionsJson = encodedSections,
            sourcePageNumbersJson = encodedPages,
            retrievedBlockIdsJson = encodedRetrieved,
            coveredBlockIdsJson = encodedCovered,
            uncoveredReasonsJson = encodedUncovered,
            coveragePercent = coveragePct,
            modelUsed = targetModelId,
            updatedAtMillis = now,
            versionNumber = nextVersionNumber,
            totalVersions = totalVersionsCount,
            providerUsed = resolvedProviderName,
            createdAtMillis = existingRow?.createdAtMillis?.takeIf { it > 0L } ?: now,
            regenerationReason = regenerationReason.trim()
        )
        val versionSnapshot = TopicExplanationVersionEntity(
            versionId = "${explanationId}::v$nextVersionNumber",
            explanationId = explanationId,
            subjectId = pdfFile.subjectId,
            documentId = pdfFile.id,
            topicId = resolvedTopicId,
            topicTitle = pkg.resolvedTitle,
            workflowType = "TOPIC",
            versionNumber = nextVersionNumber,
            languageCode = com.example.core.learningCacheCode,
            fullMarkdown = unifiedMarkdown,
            sectionsJson = encodedSections,
            sourcePageNumbersJson = encodedPages,
            retrievedBlockIdsJson = encodedRetrieved,
            coveredBlockIdsJson = encodedCovered,
            uncoveredReasonsJson = encodedUncovered,
            coveragePercent = coveragePct,
            providerUsed = resolvedProviderName,
            modelUsed = targetModelId,
            regenerationReason = regenerationReason.trim(),
            createdAtMillis = now
        )
        dao.saveExplanationWithVersionAtomically(entity, versionSnapshot)
        DeepTeachingSectionCheckpointStore.clearCheckpoint(checkpointKey)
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
        val language = com.example.core.AcademicLanguageRuntime.currentLearningLanguage.proseLanguage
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
                languageCode = com.example.core.learningCacheCode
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

        val explanationId = "exp_page_${pdfFile.id.take(24)}_p${safePage}_${com.example.core.learningCacheCode}"
        val now = System.currentTimeMillis()
        val existingRow = dao.getTopicExplanationById(explanationId)
        val existingVersions = dao.getVersionsForExplanation(explanationId)
        if (existingRow != null && existingRow.fullMarkdown.isNotBlank() && existingVersions.isEmpty()) {
            dao.upsertExplanationVersion(
                TopicExplanationVersionEntity(
                    versionId = "${existingRow.explanationId}::v${existingRow.versionNumber.coerceAtLeast(1)}",
                    explanationId = existingRow.explanationId,
                    subjectId = existingRow.subjectId,
                    documentId = existingRow.documentId,
                    topicId = existingRow.topicId,
                    topicTitle = existingRow.title,
                    workflowType = existingRow.workflowType,
                    versionNumber = existingRow.versionNumber.coerceAtLeast(1),
                    languageCode = existingRow.languageCode,
                    fullMarkdown = existingRow.fullMarkdown,
                    sectionsJson = existingRow.sectionsJson,
                    sourcePageNumbersJson = existingRow.sourcePageNumbersJson,
                    retrievedBlockIdsJson = existingRow.retrievedBlockIdsJson,
                    coveredBlockIdsJson = existingRow.coveredBlockIdsJson,
                    uncoveredReasonsJson = existingRow.uncoveredReasonsJson,
                    coveragePercent = existingRow.coveragePercent,
                    providerUsed = existingRow.providerUsed.ifBlank { "GEMINI" },
                    modelUsed = existingRow.modelUsed,
                    regenerationReason = existingRow.regenerationReason,
                    createdAtMillis = existingRow.createdAtMillis.takeIf { it > 0L } ?: existingRow.updatedAtMillis
                )
            )
        }
        val nextVersionNumber = (dao.getMaxVersionNumberForExplanation(explanationId) ?: 0) + 1
        val totalVersionsCount = dao.getVersionCountForExplanation(explanationId) + 1
        val pageModelId = DocumentIntelligenceModelConfig.deepTeachingModel(userSelectedModel).modelId
        val pageProviderName = userSelectedModel.provider.name
        val encodedSections = encodeSections(
            listOf(
                DeepTeachingSection(
                    sectionIndex = 0,
                    title = title,
                    pageRangeLabel = "p.$safePage",
                    contentMarkdown = markdown,
                    coveredBlockIds = completedIds
                )
            )
        )
        val encodedPages = DocumentStructureExtractor.encodeIntList(listOf(safePage))
        val encodedRetrieved = DocumentStructureExtractor.encodeStringList(retrievedIds)
        val encodedCovered = DocumentStructureExtractor.encodeStringList(completedIds)
        val encodedUncovered = DocumentStructureExtractor.encodeStringList(uncoveredReasons)

        val entity = TopicExplanationEntity(
            explanationId = explanationId,
            subjectId = pdfFile.subjectId,
            documentId = pdfFile.id,
            workflowType = "PAGE",
            topicId = "",
            topicQuery = "page $safePage",
            pageNumber = safePage,
            materialHash = materialHash,
            languageCode = com.example.core.learningCacheCode,
            title = title,
            fullMarkdown = markdown,
            sectionsJson = encodedSections,
            sourcePageNumbersJson = encodedPages,
            retrievedBlockIdsJson = encodedRetrieved,
            coveredBlockIdsJson = encodedCovered,
            uncoveredReasonsJson = encodedUncovered,
            coveragePercent = coveragePct,
            modelUsed = pageModelId,
            updatedAtMillis = now,
            versionNumber = nextVersionNumber,
            totalVersions = totalVersionsCount,
            providerUsed = pageProviderName,
            createdAtMillis = existingRow?.createdAtMillis?.takeIf { it > 0L } ?: now
        )
        val versionSnapshot = TopicExplanationVersionEntity(
            versionId = "${explanationId}::v$nextVersionNumber",
            explanationId = explanationId,
            subjectId = pdfFile.subjectId,
            documentId = pdfFile.id,
            topicId = "",
            topicTitle = title,
            workflowType = "PAGE",
            versionNumber = nextVersionNumber,
            languageCode = com.example.core.learningCacheCode,
            fullMarkdown = markdown,
            sectionsJson = encodedSections,
            sourcePageNumbersJson = encodedPages,
            retrievedBlockIdsJson = encodedRetrieved,
            coveredBlockIdsJson = encodedCovered,
            uncoveredReasonsJson = encodedUncovered,
            coveragePercent = coveragePct,
            providerUsed = pageProviderName,
            modelUsed = pageModelId,
            regenerationReason = "",
            createdAtMillis = now
        )
        dao.saveExplanationWithVersionAtomically(entity, versionSnapshot)
        return entity
    }

    companion object {
        const val RELATED_TOPICS_SECTION_TITLE = "Related Topics — مواضيع مرتبطة"

        /**
         * Builds a deterministic, strictly per-file explanation key bound to `(documentId, topicId/query)`.
         * Guarantees two different files with identically titled topics NEVER collide or overwrite each other.
         */
        fun buildStableTopicExplanationId(
            documentId: String,
            topicId: String,
            topicQuery: String,
            languageCode: String,
            includeExternalKnowledge: Boolean
        ): String {
            val docHash = TokenEstimator.shortSha256(documentId).take(12)
            val normKey = RagRetriever.normalizeForSearch(topicId.ifBlank { topicQuery })
                .replace(Regex("\\s+"), "_")
                .take(48)
            val topicHash = TokenEstimator.shortSha256("$documentId::$topicId::$topicQuery").take(8)
            return "exp_topic_${docHash}_${normKey}_${topicHash}_${languageCode}_${if (includeExternalKnowledge) "ext" else "doc"}"
        }

        /**
         * Formats the strictly isolated optional closing section for genuinely related topics.
         * Returns empty string (omitted cleanly) when no related topics exist.
         */
        fun formatOptionalRelatedTopicsSection(
            suggestions: List<RelatedTopicSuggestion>,
            language: AppLanguage
        ): String {
            if (suggestions.isEmpty()) return ""
            return buildString {
                appendLine("## $RELATED_TOPICS_SECTION_TITLE")
                appendLine()
                val intro = if (language == AppLanguage.AR) {
                    "المواضيع التالية تقع خارج نطاق الشرح الأساسي لهذا الموضوع، لكنها مرتبطة به في نفس المستند ويمكن مراجعتها بشكل مستقل لتعميق الفهم:"
                } else {
                    "The following topics are outside the main scope of this explanation, but connect directly to it in this document if you wish to review them separately:"
                }
                appendLine(intro)
                appendLine()
                suggestions.take(6).forEach { rel ->
                    val pageLabel = if (rel.knownPageNumbers.isNotEmpty()) {
                        val range = WholeDocumentStudyEngine.formatPageRange(rel.knownPageNumbers)
                        if (language == AppLanguage.AR) " (صفحات: $range)" else " (Pages: $range)"
                    } else {
                        ""
                    }
                    appendLine("- **${rel.topicTitle}**$pageLabel")
                    if (rel.relationshipSummary.isNotBlank()) {
                        val relPrefix = if (language == AppLanguage.AR) "العلاقة:" else "Relationship:"
                        appendLine("  - $relPrefix ${rel.relationshipSummary}")
                    }
                    if (rel.whyItHelps.isNotBlank()) {
                        val helpPrefix = if (language == AppLanguage.AR) "لماذا يفيد:" else "Why it helps:"
                        appendLine("  - $helpPrefix ${rel.whyItHelps}")
                    }
                }
            }.trim()
        }

        /**
         * Strict deterministic Topic Knowledge Assembly over in-memory topics, blocks, and chunks.
         *
         * SCOPE ENFORCEMENT RULES:
         * 1. When a structured [primaryTopic] is resolved (by explicit [topicId] or exact/high-confidence match),
         *    ONLY [primaryTopic] and its direct descendant subtopics (`parentTopicId` subtree) are included in
         *    the main explanation evidence (`orderedBlocks`).
         * 2. `relatedTopicIdsJson` and sibling/other topics are NEVER merged into `matchedTopics` or `orderedBlocks`.
         *    Instead, they are isolated into [TopicKnowledgePackage.relatedTopicSuggestions] for the optional
         *    closing section ("Related Topics — مواضيع مرتبطة").
         * 3. Unrestricted full-document lexical sweeps are NEVER executed across other topics when a structured
         *    topic is selected; shared-page fallback stops cleanly at sibling topic boundaries.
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

            // Step 1: Resolve primary topic strictly (explicit topicId ALWAYS wins)
            val primaryTopic = topicId?.takeIf { it.isNotBlank() }?.let { topicsById[it] }
                ?: allTopics.firstOrNull { it.normalizedTitle == normQuery }
                ?: allTopics.maxByOrNull { scoreTopicMatch(it, normQuery, queryTokens) }
                    ?.takeIf { scoreTopicMatch(it, normQuery, queryTokens) >= 1.5 }

            val matchedTopicMap = linkedMapOf<String, KnowledgeTopicEntity>()
            fun collectDirectSubtree(rootId: String) {
                val node = topicsById[rootId] ?: return
                if (matchedTopicMap.putIfAbsent(node.topicId, node) != null) return
                allTopics.filter { it.parentTopicId == node.topicId }.forEach { child ->
                    collectDirectSubtree(child.topicId)
                }
            }

            if (primaryTopic != null) {
                // STRICT: Collect ONLY the selected topic and its direct descendant subtopics/concepts!
                // NEVER pull relatedTopicIdsJson or sibling topics into matchedTopicMap!
                collectDirectSubtree(primaryTopic.topicId)
            }

            val matchedTopics = matchedTopicMap.values.toList()
            val matchedTopicIds = matchedTopics.map { it.topicId }.toSet()

            // Collect blocks belonging to OTHER (non-selected) topics so we never leak them into this topic's body
            val otherTopics = allTopics.filter { it.topicId !in matchedTopicIds }
            val otherTopicExplicitBlockIds = hashSetOf<String>()
            val otherTopicNormalizedTitles = hashSetOf<String>()
            for (other in otherTopics) {
                otherTopicExplicitBlockIds.addAll(DocumentStructureExtractor.parseJsonStringList(other.blockIdsJson))
                val otherChunkIds = DocumentStructureExtractor.parseJsonStringList(other.chunkIdsJson).toSet()
                if (otherChunkIds.isNotEmpty()) {
                    allChunks.filter { it.chunkId in otherChunkIds }.forEach { ch ->
                        otherTopicExplicitBlockIds.addAll(DocumentStructureExtractor.parseJsonStringList(ch.blockIdsJson))
                    }
                }
                if (other.normalizedTitle.length >= 4) {
                    otherTopicNormalizedTitles.add(other.normalizedTitle)
                }
            }

            val candidateBlockIds = linkedSetOf<String>()
            val allowedChunkIds = linkedSetOf<String>()
            val allowedPageNumbers = linkedSetOf<Int>()

            if (primaryTopic != null) {
                // Step 2: Gather ONLY explicit blockIds & chunk blockIds owned by the selected topic subtree
                val targetDocId = primaryTopic.documentId
                val scopedDocBlocks = allBlocks.filter { targetDocId.isBlank() || it.documentId == targetDocId }

                for (topic in matchedTopics) {
                    allowedPageNumbers.addAll(DocumentStructureExtractor.parseJsonIntList(topic.pageNumbersJson))
                    candidateBlockIds.addAll(DocumentStructureExtractor.parseJsonStringList(topic.blockIdsJson))
                    val topicChunkIds = DocumentStructureExtractor.parseJsonStringList(topic.chunkIdsJson)
                    allowedChunkIds.addAll(topicChunkIds)
                    val topicChunkSet = topicChunkIds.toSet()
                    if (topicChunkSet.isNotEmpty()) {
                        allChunks.filter { it.chunkId in topicChunkSet }.forEach { ch ->
                            candidateBlockIds.addAll(DocumentStructureExtractor.parseJsonStringList(ch.blockIdsJson))
                        }
                    }
                }

                // Step 3: If explicit blockIds are absent/sparse, collect blocks STRICTLY from this topic's
                // declared pageNumbersJson, excluding blocks owned by other topics and respecting sibling headings on shared pages.
                if (candidateBlockIds.isEmpty() && allowedPageNumbers.isNotEmpty()) {
                    val blocksOnTopicPages = scopedDocBlocks
                        .filter { it.pageNumber in allowedPageNumbers }
                        .sortedWith(compareBy({ it.pageNumber }, { it.readingOrder }))

                    val primaryNormTitle = primaryTopic.normalizedTitle
                    val matchedTitlesNorm = matchedTopics.map { it.normalizedTitle }.filter { it.length >= 3 }.toSet()

                    for (pageNum in allowedPageNumbers.sorted()) {
                        val pageBlocks = blocksOnTopicPages.filter { it.pageNumber == pageNum }
                        val hasSiblingHeadingOnPage = pageBlocks.any { b ->
                            b.blockType == DocumentBlockType.HEADING &&
                                otherTopicNormalizedTitles.any { ot ->
                                    val bNorm = RagRetriever.normalizeForSearch(b.content)
                                    bNorm.isNotBlank() && (bNorm == ot || bNorm.contains(ot) || ot.contains(bNorm))
                                }
                        }
                        if (!hasSiblingHeadingOnPage) {
                            pageBlocks.filter { it.blockId !in otherTopicExplicitBlockIds }
                                .forEach { candidateBlockIds += it.blockId }
                        } else {
                            // Shared page with another topic: capture ONLY the slice belonging to the selected topic!
                            var insideSelectedSlice = pageBlocks.none { b ->
                                b.blockType == DocumentBlockType.HEADING &&
                                    matchedTitlesNorm.any { mt ->
                                        RagRetriever.normalizeForSearch(b.content).contains(mt)
                                    }
                            }
                            for (b in pageBlocks) {
                                if (b.blockId in otherTopicExplicitBlockIds) {
                                    insideSelectedSlice = false
                                    continue
                                }
                                if (b.blockType == DocumentBlockType.HEADING) {
                                    val bNorm = RagRetriever.normalizeForSearch(b.content)
                                    val isOurs = bNorm.isNotBlank() && (
                                        (primaryNormTitle.length >= 3 && (bNorm.contains(primaryNormTitle) || primaryNormTitle.contains(bNorm))) ||
                                            matchedTitlesNorm.any { mt -> bNorm.contains(mt) || mt.contains(bNorm) }
                                        )
                                    val isOther = !isOurs && otherTopicNormalizedTitles.any { ot ->
                                        bNorm.isNotBlank() && (bNorm == ot || bNorm.contains(ot) || ot.contains(bNorm))
                                    }
                                    if (isOurs) {
                                        insideSelectedSlice = true
                                    } else if (isOther) {
                                        insideSelectedSlice = false
                                        continue
                                    }
                                }
                                if (insideSelectedSlice) {
                                    candidateBlockIds += b.blockId
                                }
                            }
                        }
                    }
                }
            } else {
                // Free-text query with NO Knowledge Map topic present: narrow high-precision lexical search
                val minTokenHits = when {
                    queryTokens.size <= 1 -> 1
                    queryTokens.size <= 2 -> 2
                    else -> ((queryTokens.size + 1) / 2).coerceAtLeast(2)
                }
                for (block in allBlocks) {
                    val normContent = RagRetriever.normalizeForSearch(block.content)
                    val exactPhrase = normQuery.length >= 4 && normContent.contains(normQuery)
                    val tokenHits = queryTokens.count { tok ->
                        normContent.contains(tok) || normContent.contains(RagRetriever.stemArabicToken(tok))
                    }
                    if (exactPhrase || tokenHits >= minTokenHits) {
                        candidateBlockIds += block.blockId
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

            // Step 4: Materialize ONLY strictly in-scope blocks & preserve strict document page reading order
            // so equations/diagrams from Page 2 are NEVER delayed after paragraphs from Page 8!
            val assembledBlocks = candidateBlockIds
                .mapNotNull { blocksById[it] }
                .distinctBy { it.blockId }
                .filter { b ->
                    primaryTopic == null ||
                        primaryTopic.documentId.isBlank() ||
                        b.documentId == primaryTopic.documentId
                }
                .sortedWith(
                    compareBy<DocumentBlockEntity> { if (it.extractionStatus == BlockExtractionStatus.COMPLETED) 0 else 1 }
                        .thenBy { it.pageNumber }
                        .thenBy { it.readingOrder }
                )

            val sourcePages = assembledBlocks
                .filter { it.extractionStatus == BlockExtractionStatus.COMPLETED }
                .map { it.pageNumber }
                .distinct()
                .sorted()

            val relevantPageSet = (sourcePages + allowedPageNumbers).toSet()

            val missingOrOcrPendingPages = allBlocks
                .filter {
                    (primaryTopic == null || primaryTopic.documentId.isBlank() || it.documentId == primaryTopic.documentId) &&
                        it.pageNumber in relevantPageSet &&
                        it.extractionStatus != BlockExtractionStatus.COMPLETED
                }
                .map { it.pageNumber }
                .distinct()
                .sorted()

            // Step 5: Build strictly ISOLATED relatedTopicSuggestions (NEVER injected into orderedBlocks!)
            val relatedSuggestions = buildIsolatedRelatedTopicSuggestions(
                primaryTopic = primaryTopic,
                matchedTopics = matchedTopics,
                matchedTopicIds = matchedTopicIds,
                topicsById = topicsById
            )

            val crossRefs = matchedTopics
                .flatMap { DocumentStructureExtractor.parseJsonStringList(it.crossReferencesJson) }
                .distinct()

            val scope = primaryTopic?.let { pt ->
                TopicTeachingScope(
                    documentId = pt.documentId,
                    selectedTopicId = pt.topicId,
                    topicTitle = pt.title,
                    allowedPageNumbers = relevantPageSet,
                    allowedChunkIds = allowedChunkIds.toSet(),
                    allowedBlockIds = assembledBlocks.map { it.blockId }.toSet()
                )
            }

            return TopicKnowledgePackage(
                topicQuery = topicQuery,
                resolvedTitle = primaryTopic?.title ?: topicQuery.trim().ifBlank { "Topic" },
                primaryTopic = primaryTopic,
                matchedTopics = matchedTopics,
                orderedBlocks = assembledBlocks,
                sourcePages = sourcePages,
                missingOrOcrPendingPages = missingOrOcrPendingPages,
                relatedCrossReferences = crossRefs,
                totalChars = assembledBlocks.sumOf { it.content.length },
                scope = scope,
                relatedTopicSuggestions = relatedSuggestions
            )
        }

        private fun buildIsolatedRelatedTopicSuggestions(
            primaryTopic: KnowledgeTopicEntity?,
            matchedTopics: List<KnowledgeTopicEntity>,
            matchedTopicIds: Set<String>,
            topicsById: Map<String, KnowledgeTopicEntity>
        ): List<RelatedTopicSuggestion> {
            if (primaryTopic == null) return emptyList()
            val suggestions = linkedMapOf<String, RelatedTopicSuggestion>()

            // 1. Explicit relatedTopicIdsJson linked in Knowledge Map (same document, outside selected subtree)
            val explicitRelatedIds = matchedTopics
                .flatMap { DocumentStructureExtractor.parseJsonStringList(it.relatedTopicIdsJson) }
                .distinct()

            for (relId in explicitRelatedIds) {
                if (relId in matchedTopicIds) continue
                val relTopic = topicsById[relId] ?: continue
                if (primaryTopic.documentId.isNotBlank() && relTopic.documentId != primaryTopic.documentId) continue
                val knownPages = DocumentStructureExtractor.parseJsonIntList(relTopic.pageNumbersJson)
                suggestions.putIfAbsent(
                    relTopic.topicId,
                    RelatedTopicSuggestion(
                        topicId = relTopic.topicId,
                        topicTitle = relTopic.title,
                        knownPageNumbers = knownPages,
                        relationshipSummary = relTopic.summary.take(180).ifBlank {
                            "Linked topic in the same document."
                        },
                        whyItHelps = "Provides useful background or downstream context connected to ${primaryTopic.title}."
                    )
                )
            }

            // 2. Explicit crossReferencesJson mentioning another verified Knowledge Map topic
            val crossRefs = matchedTopics
                .flatMap { DocumentStructureExtractor.parseJsonStringList(it.crossReferencesJson) }
                .distinct()
            val candidateOtherTopics = topicsById.values.filter {
                it.topicId !in matchedTopicIds &&
                    (primaryTopic.documentId.isBlank() || it.documentId == primaryTopic.documentId)
            }
            for (refText in crossRefs) {
                val normRef = RagRetriever.normalizeForSearch(refText)
                val matchedOther = candidateOtherTopics.firstOrNull { other ->
                    other.normalizedTitle.length >= 4 && normRef.contains(other.normalizedTitle)
                }
                if (matchedOther != null && matchedOther.topicId !in suggestions) {
                    suggestions[matchedOther.topicId] = RelatedTopicSuggestion(
                        topicId = matchedOther.topicId,
                        topicTitle = matchedOther.title,
                        knownPageNumbers = DocumentStructureExtractor.parseJsonIntList(matchedOther.pageNumbersJson),
                        relationshipSummary = refText.take(200),
                        whyItHelps = "Clarifies how ${primaryTopic.title} connects to ${matchedOther.title}."
                    )
                }
            }

            return suggestions.values.toList()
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
                        if (s.practiceLine.isNotBlank()) put("practiceLine", s.practiceLine)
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
                        coveredBlockIds = ids,
                        practiceLine = obj.optString("practiceLine")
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

        /**
         * Verifies that EVERY substantive page inside a Deep Topic Teaching section was covered
         * in [generatedMarkdown] — returns strictly ascending page numbers that were skipped.
         */
        internal fun findUncoveredPagesInSection(
            partBlocks: List<DocumentBlockEntity>,
            generatedMarkdown: String
        ): List<Int> {
            val completedByPage = partBlocks
                .filter { it.extractionStatus == BlockExtractionStatus.COMPLETED && it.content.trim().length >= 25 }
                .groupBy { it.pageNumber }
            if (completedByPage.size < 2 || generatedMarkdown.isBlank()) return emptyList()

            val mentionedPages = WholeDocumentStudyEngine.extractMentionedPagesFromMarkdown(generatedMarkdown)
            val normOut = RagRetriever.normalizeForSearch(generatedMarkdown)
            val missed = mutableListOf<Int>()

            for ((pageNum, pageBlocks) in completedByPage.entries.sortedBy { it.key }) {
                if (pageNum in mentionedPages) continue
                val combined = pageBlocks.joinToString(" ") { it.content }
                if (combined.length < 40) continue
                val tokens = RagRetriever.normalizeForSearch(combined)
                    .split(' ')
                    .filter { it.length >= 5 }
                    .distinct()
                    .take(10)
                if (tokens.isEmpty()) continue
                val hits = tokens.count { normOut.contains(it) }
                if (hits < 2 && hits.toFloat() / tokens.size.toFloat() < 0.25f) {
                    missed += pageNum
                }
            }
            return missed
        }
    }
}
