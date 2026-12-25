package com.example.domain.intelligence

import com.example.core.AppLanguage
import com.example.core.proseLanguage
import com.example.data.ai.DocumentIntelligenceModelConfig
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.StudyAiService
import com.example.data.local.DocumentBlockEntity
import com.example.data.local.DocumentIntelligenceDao
import com.example.data.local.KnowledgeMapEntity
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.ProcessingPipelineVersion
import com.example.data.local.TopicExplanationEntity
import com.example.data.local.TopicExplanationVersionEntity
import com.example.domain.ai.AiCallAuditContext
import com.example.domain.ai.ContentHashUtil
import com.example.domain.ai.TokenEstimator
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject

data class DocumentSummaryProgress(
    val documentName: String,
    val currentStep: Int,
    val totalSteps: Int,
    val statusLabel: String
)

/**
 * Generates, caches, and incrementally updates the independent whole-document summary
 * ("ملخص الملف" / "Document Summary") inside ScholarAI's per-file Knowledge Base.
 *
 * Design guarantees:
 * 1. Stored cleanly in `topic_explanations` under `workflowType = WORKFLOW_DOCUMENT_SUMMARY`
 *    with deterministic `topicId = summaryTopicId(documentId)` so it is 100% isolated from
 *    extracted `KnowledgeTopicEntity` nodes and per-topic `TOPIC` explanations.
 * 2. Synthesizes ALL extracted document pages, Knowledge Map overview, extracted topics, and
 *    cross-topic relationships — using hierarchical page-window distillation for long PDFs.
 * 3. Opening a generated summary incurs ZERO AI calls and never re-analyzes the file.
 * 4. Incremental Knowledge Base updates (`updateSummaryForAffectedPages`) surgically revise
 *    ONLY affected parts of the saved summary while preserving unaffected sections and citations.
 */
class DocumentSummaryEngine(
    private val dao: DocumentIntelligenceDao,
    private val structureEngine: DocumentIntelligenceEngine,
    private val aiService: StudyAiService
) {

    /**
     * Generates (or returns cached) the standalone whole-document summary for [pdfFile].
     * Returns immediately with 0 AI calls if a valid up-to-date summary already exists and
     * [forceRegenerate] is false.
     */
    suspend fun generateOrRefreshDocumentSummary(
        pdfFile: PdfFileEntity,
        pages: List<PdfPageEntity>,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        forceRegenerate: Boolean = false,
        regenerationReason: String = "",
        onProgress: (DocumentSummaryProgress) -> Unit = {}
    ): TopicExplanationEntity {
        val language = com.example.core.AcademicLanguageRuntime.currentLearningLanguage.proseLanguage
        val docPages = pages.filter { it.pdfFileId == pdfFile.id }.sortedBy { it.pageNumber }
        structureEngine.ensureExtractedStructure(pdfFile, docPages, forceRebuild = false)

        val blocks = dao.getBlocksForDocument(pdfFile.id)
        val knowledgeMap = dao.getKnowledgeMapForDocument(pdfFile.id)
        val topics = if (knowledgeMap != null) {
            dao.getTopicsForMap(knowledgeMap.mapId).filter { it.documentId == pdfFile.id }
        } else {
            dao.getTopicsForDocument(pdfFile.id)
        }

        val summaryHash = computeDocumentSummaryHash(
            pdfFile = pdfFile,
            pages = docPages,
            topics = topics,
            language = language
        )
        val explanationId = summaryExplanationId(pdfFile.id)
        val topicId = summaryTopicId(pdfFile.id)

        if (!forceRegenerate) {
            val cached = dao.getTopicExplanationById(explanationId)
                ?: dao.getLatestExplanationForTopicInDocument(
                    documentId = pdfFile.id,
                    topicId = topicId,
                    workflowType = WORKFLOW_DOCUMENT_SUMMARY
                )
            if (cached != null &&
                cached.documentId == pdfFile.id &&
                cached.workflowType == WORKFLOW_DOCUMENT_SUMMARY &&
                cached.fullMarkdown.isNotBlank() &&
                cached.modelUsed.isNotBlank() &&
                cached.materialHash == summaryHash &&
                cached.languageCode == com.example.core.learningCacheCode
            ) {
                return cached
            }
        }

        val perPageContent = buildPerPageTextEntries(docPages, blocks)
        val coveredPages = perPageContent.map { it.pageNumber }.distinct().sorted()
        val knowledgeMapBlueprint = buildKnowledgeMapBlueprint(knowledgeMap, topics)

        if (perPageContent.isEmpty() && knowledgeMapBlueprint.isBlank()) {
            throw IllegalStateException(
                if (language == AppLanguage.AR) {
                    "لا يوجد نص مستخرج كافٍ لإنشاء ملخص ملف «${pdfFile.displayName}». شغّل التحليل أو OCR أولاً."
                } else {
                    "Not enough extracted text to generate Document Summary for \"${pdfFile.displayName}\". Run indexing or OCR first."
                }
            )
        }

        val totalChars = perPageContent.sumOf { it.text.length }
        val needsHierarchicalDistillation =
            totalChars > SINGLE_PROMPT_MAX_SOURCE_CHARS || perPageContent.size > SINGLE_PROMPT_MAX_PAGES

        val synthesisMaterial: String = if (!needsHierarchicalDistillation) {
            onProgress(
                DocumentSummaryProgress(
                    documentName = pdfFile.displayName,
                    currentStep = 1,
                    totalSteps = 1,
                    statusLabel = if (language == AppLanguage.AR) {
                        "إنشاء ملخص الملف الشامل (${coveredPages.size} صفحة)..."
                    } else {
                        "Synthesizing comprehensive Document Summary (${coveredPages.size} pages)..."
                    }
                )
            )
            formatPageEntriesForPrompt(perPageContent, maxTotalChars = SINGLE_PROMPT_MAX_SOURCE_CHARS)
        } else {
            val windows = partitionPageEntries(
                entries = perPageContent,
                maxCharsPerWindow = WINDOW_DISTILL_MAX_CHARS,
                maxPagesPerWindow = WINDOW_DISTILL_MAX_PAGES
            )
            val totalSteps = windows.size + 1
            val digests = mutableListOf<String>()
            windows.forEachIndexed { idx, windowPages ->
                currentCoroutineContext().ensureActive()
                val firstP = windowPages.first().pageNumber
                val lastP = windowPages.last().pageNumber
                val rangeLabel = if (firstP == lastP) "p.$firstP" else "pp.$firstP–$lastP"
                onProgress(
                    DocumentSummaryProgress(
                        documentName = pdfFile.displayName,
                        currentStep = idx + 1,
                        totalSteps = totalSteps,
                        statusLabel = if (language == AppLanguage.AR) {
                            "استخلاص أهم المعلومات (${idx + 1}/$totalSteps — $rangeLabel)..."
                        } else {
                            "Distilling key concepts (${idx + 1}/$totalSteps — $rangeLabel)..."
                        }
                    )
                )
                val windowText = formatPageEntriesForPrompt(windowPages, maxTotalChars = WINDOW_DISTILL_MAX_CHARS)
                val digest = aiService.distillDocumentSummaryWindow(
                    documentName = pdfFile.displayName,
                    windowIndex = idx,
                    totalWindows = windows.size,
                    pageRangeLabel = rangeLabel,
                    windowContent = windowText,
                    language = language,
                    userSelectedModel = userSelectedModel,
                    auditContext = AiCallAuditContext(
                        documentId = pdfFile.id,
                        documentFingerprint = pdfFile.contentHash.ifBlank { pdfFile.id },
                        stage = "DOCUMENT_SUMMARY_DISTILL",
                        pageNumbersCsv = windowPages.joinToString(",") { it.pageNumber.toString() },
                        batchIndex = idx
                    )
                )
                if (digest.isNotBlank()) {
                    digests += "### [$rangeLabel]\n$digest"
                }
            }
            onProgress(
                DocumentSummaryProgress(
                    documentName = pdfFile.displayName,
                    currentStep = totalSteps,
                    totalSteps = totalSteps,
                    statusLabel = if (language == AppLanguage.AR) {
                        "تجميع وربط ملخص الملف النهائي (${totalSteps}/$totalSteps)..."
                    } else {
                        "Assembling master Document Summary (${totalSteps}/$totalSteps)..."
                    }
                )
            )
            digests.joinToString("\n\n---\n\n").take(MASTER_SYNTHESIS_MAX_DIGEST_CHARS)
        }

        currentCoroutineContext().ensureActive()
        val totalPagesCount = pdfFile.pageCount.coerceAtLeast(coveredPages.size).coerceAtLeast(1)
        val pendingOcrPages = docPages
            .filter { DocumentStructureExtractor.pageNeedsVisionOcr(it) }
            .map { it.pageNumber }
            .distinct()
            .sorted()
        val unprocessedPages = (1..totalPagesCount)
            .filter { it !in coveredPages }
        val completedBlocks = blocks.filter { it.extractionStatus == BlockExtractionStatus.COMPLETED }
        val hasTables = completedBlocks.any { it.blockType == DocumentBlockType.TABLE }
        val hasEquations = completedBlocks.any { it.blockType == DocumentBlockType.EQUATION }
        val hasFigures = completedBlocks.any {
            it.blockType == DocumentBlockType.FIGURE || it.blockType == DocumentBlockType.CAPTION
        } || docPages.any { it.hasDiagramOrImage }

        val finalMarkdown = aiService.generateComprehensiveDocumentSummary(
            documentName = pdfFile.displayName,
            totalPages = totalPagesCount,
            knowledgeMapBlueprint = knowledgeMapBlueprint,
            documentSourceMaterial = synthesisMaterial,
            language = language,
            userSelectedModel = userSelectedModel,
            regenerationReason = regenerationReason,
            coveredPageNumbers = coveredPages,
            unprocessedPageNumbers = unprocessedPages,
            ocrPendingPageNumbers = pendingOcrPages,
            hasTables = hasTables,
            hasEquations = hasEquations,
            hasFigures = hasFigures,
            auditContext = AiCallAuditContext(
                documentId = pdfFile.id,
                documentFingerprint = pdfFile.contentHash.ifBlank { pdfFile.id },
                stage = "DOCUMENT_SUMMARY",
                pageNumbersCsv = coveredPages.take(40).joinToString(",")
            )
        )
        if (finalMarkdown.isBlank()) {
            throw IllegalStateException(
                if (language == AppLanguage.AR) {
                    "لم يُرجع نموذج الذكاء الاصطناعي نصاً لملخص الملف. يرجى المحاولة مرة أخرى."
                } else {
                    "The AI model returned an empty Document Summary. Please try again."
                }
            )
        }

        val completedBlockIds = completedBlocks
            .map { it.blockId }
            .distinct()

        return persistSummaryAtomically(
            pdfFile = pdfFile,
            language = language,
            userSelectedModel = userSelectedModel,
            markdown = finalMarkdown,
            coveredPages = coveredPages,
            completedBlockIds = completedBlockIds,
            pendingOcrPages = pendingOcrPages,
            unprocessedPages = unprocessedPages,
            hasTables = hasTables,
            hasEquations = hasEquations,
            materialHash = summaryHash,
            regenerationReason = regenerationReason.trim()
        )
    }

    /**
     * Incrementally updates ONLY the affected parts of an existing Document Summary when specific
     * pages are added or reprocessed in the Knowledge Base.
     *
     * - If no Document Summary exists yet, generates the initial summary cleanly.
     * - If a Document Summary already exists, sends ONLY the existing summary + the newly updated
     *   pages & affected topics so unaffected sections and existing page citations remain intact.
     */
    suspend fun updateSummaryForAffectedPages(
        pdfFile: PdfFileEntity,
        pages: List<PdfPageEntity>,
        affectedPageNumbers: List<Int>,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        onProgress: (DocumentSummaryProgress) -> Unit = {}
    ): TopicExplanationEntity {
        val cleanAffected = affectedPageNumbers
            .filter { it > 0 }
            .distinct()
            .sorted()
        if (cleanAffected.isEmpty()) {
            return generateOrRefreshDocumentSummary(
                pdfFile = pdfFile,
                pages = pages,
                language = language,
                userSelectedModel = userSelectedModel,
                forceRegenerate = false,
                onProgress = onProgress
            )
        }

        val explanationId = summaryExplanationId(pdfFile.id)
        val topicId = summaryTopicId(pdfFile.id)
        val existing = dao.getTopicExplanationById(explanationId)
            ?: dao.getLatestExplanationForTopicInDocument(
                documentId = pdfFile.id,
                topicId = topicId,
                workflowType = WORKFLOW_DOCUMENT_SUMMARY
            )

        if (existing == null || existing.fullMarkdown.isBlank() || existing.modelUsed.isBlank()) {
            return generateOrRefreshDocumentSummary(
                pdfFile = pdfFile,
                pages = pages,
                language = language,
                userSelectedModel = userSelectedModel,
                forceRegenerate = false,
                onProgress = onProgress
            )
        }

        val docPages = pages.filter { it.pdfFileId == pdfFile.id }.sortedBy { it.pageNumber }
        val blocks = dao.getBlocksForDocument(pdfFile.id)
        val knowledgeMap = dao.getKnowledgeMapForDocument(pdfFile.id)
        val allTopics = if (knowledgeMap != null) {
            dao.getTopicsForMap(knowledgeMap.mapId).filter { it.documentId == pdfFile.id }
        } else {
            dao.getTopicsForDocument(pdfFile.id)
        }

        val affectedSet = cleanAffected.toSet()
        val affectedEntries = buildPerPageTextEntries(
            pages = docPages.filter { it.pageNumber in affectedSet },
            blocks = blocks.filter { it.pageNumber in affectedSet }
        )
        if (affectedEntries.isEmpty()) {
            return existing
        }

        val affectedTopics = allTopics.filter { topic ->
            val topicPages = DocumentStructureExtractor.parseJsonIntList(topic.pageNumbersJson)
            topicPages.any { it in affectedSet }
        }
        val affectedTopicsContext = buildKnowledgeMapBlueprint(knowledgeMap, affectedTopics)
        val affectedContent = formatPageEntriesForPrompt(affectedEntries, maxTotalChars = 16_000)

        onProgress(
            DocumentSummaryProgress(
                documentName = pdfFile.displayName,
                currentStep = 1,
                totalSteps = 1,
                statusLabel = if (language == AppLanguage.AR) {
                    "تحديث الأجزاء المتأثرة في ملخص الملف (ص ${cleanAffected.joinToString(",")})..."
                } else {
                    "Updating affected parts of Document Summary (p. ${cleanAffected.joinToString(",")})..."
                }
            )
        )

        currentCoroutineContext().ensureActive()
        val updatedMarkdown = aiService.updateDocumentSummaryIncrementally(
            documentName = pdfFile.displayName,
            existingSummaryMarkdown = existing.fullMarkdown,
            affectedPages = cleanAffected,
            affectedPagesContent = affectedContent,
            affectedTopicsContext = affectedTopicsContext,
            language = language,
            userSelectedModel = userSelectedModel,
            auditContext = AiCallAuditContext(
                documentId = pdfFile.id,
                documentFingerprint = pdfFile.contentHash.ifBlank { pdfFile.id },
                stage = "DOCUMENT_SUMMARY_INCREMENTAL_UPDATE",
                pageNumbersCsv = cleanAffected.joinToString(",")
            )
        )
        if (updatedMarkdown.isBlank()) {
            return existing
        }

        val mergedCoveredPages = (
            DocumentStructureExtractor.parseJsonIntList(existing.sourcePageNumbersJson) + cleanAffected
            ).distinct().sorted()
        val completedBlocks = blocks.filter { it.extractionStatus == BlockExtractionStatus.COMPLETED }
        val completedBlockIds = completedBlocks
            .map { it.blockId }
            .distinct()
        val pendingOcrPages = docPages
            .filter { DocumentStructureExtractor.pageNeedsVisionOcr(it) }
            .map { it.pageNumber }
            .distinct()
            .sorted()
        val totalPagesCount = pdfFile.pageCount.coerceAtLeast(mergedCoveredPages.size).coerceAtLeast(1)
        val unprocessedPages = (1..totalPagesCount).filter { it !in mergedCoveredPages }
        val hasTables = completedBlocks.any { it.blockType == DocumentBlockType.TABLE }
        val hasEquations = completedBlocks.any { it.blockType == DocumentBlockType.EQUATION }
        val newHash = computeDocumentSummaryHash(
            pdfFile = pdfFile,
            pages = docPages,
            topics = allTopics,
            language = language
        )
        val updateReason = if (language == AppLanguage.AR) {
            "تحديث تزايدي للصفحات: ${cleanAffected.joinToString(", ")}"
        } else {
            "Incremental update for pages: ${cleanAffected.joinToString(", ")}"
        }

        return persistSummaryAtomically(
            pdfFile = pdfFile,
            language = language,
            userSelectedModel = userSelectedModel,
            markdown = updatedMarkdown,
            coveredPages = mergedCoveredPages,
            completedBlockIds = completedBlockIds,
            pendingOcrPages = pendingOcrPages,
            unprocessedPages = unprocessedPages,
            hasTables = hasTables,
            hasEquations = hasEquations,
            materialHash = newHash,
            regenerationReason = updateReason
        )
    }

    private suspend fun persistSummaryAtomically(
        pdfFile: PdfFileEntity,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        markdown: String,
        coveredPages: List<Int>,
        completedBlockIds: List<String>,
        pendingOcrPages: List<Int>,
        unprocessedPages: List<Int>,
        hasTables: Boolean,
        hasEquations: Boolean,
        materialHash: String,
        regenerationReason: String
    ): TopicExplanationEntity {
        val explanationId = summaryExplanationId(pdfFile.id)
        val topicId = summaryTopicId(pdfFile.id)
        val summaryTitle = defaultSummaryTitle(language)
        val targetModelId = DocumentIntelligenceModelConfig.crossTopicSynthesisModel(userSelectedModel).modelId
        val resolvedProvider = userSelectedModel.provider.name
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
                    workflowType = WORKFLOW_DOCUMENT_SUMMARY,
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

        val totalPageCount = pdfFile.pageCount.coerceAtLeast(coveredPages.size).coerceAtLeast(1)
        val verification = DocumentSummaryVerifier.verifyAndSanitize(
            rawMarkdown = markdown,
            documentName = pdfFile.displayName,
            totalPages = totalPageCount,
            coveredPages = coveredPages,
            ocrPendingPages = pendingOcrPages,
            unprocessedPages = unprocessedPages,
            language = language,
            hasTables = hasTables,
            hasEquations = hasEquations
        )
        val verifiedMarkdown = verification.sanitizedMarkdown.ifBlank { markdown }
        val coveragePct = verification.verifiedCoveragePercent
        val uncoveredReasons = buildList {
            verification.incompletePagesWarning?.let { add(it) }
            addAll(verification.warnings)
        }.distinct()

        val sectionsJson = encodeSummarySectionsJson(
            title = summaryTitle,
            coveredPages = coveredPages,
            markdown = verifiedMarkdown,
            coveredBlockIds = completedBlockIds
        )
        val encodedPages = DocumentStructureExtractor.encodeIntList(coveredPages)
        val encodedBlocks = DocumentStructureExtractor.encodeStringList(completedBlockIds, 500)
        val encodedUncovered = DocumentStructureExtractor.encodeStringList(uncoveredReasons)

        val entity = TopicExplanationEntity(
            explanationId = explanationId,
            subjectId = pdfFile.subjectId,
            documentId = pdfFile.id,
            workflowType = WORKFLOW_DOCUMENT_SUMMARY,
            topicId = topicId,
            topicQuery = summaryTitle,
            pageNumber = 0,
            materialHash = materialHash,
            languageCode = com.example.core.learningCacheCode,
            title = summaryTitle,
            fullMarkdown = verifiedMarkdown,
            sectionsJson = sectionsJson,
            sourcePageNumbersJson = encodedPages,
            retrievedBlockIdsJson = encodedBlocks,
            coveredBlockIdsJson = encodedBlocks,
            uncoveredReasonsJson = encodedUncovered,
            coveragePercent = coveragePct,
            modelUsed = targetModelId,
            updatedAtMillis = now,
            versionNumber = nextVersionNumber,
            totalVersions = totalVersionsCount,
            providerUsed = resolvedProvider,
            createdAtMillis = existingRow?.createdAtMillis?.takeIf { it > 0L } ?: now,
            regenerationReason = regenerationReason
        )
        val versionSnapshot = TopicExplanationVersionEntity(
            versionId = "${explanationId}::v$nextVersionNumber",
            explanationId = explanationId,
            subjectId = pdfFile.subjectId,
            documentId = pdfFile.id,
            topicId = topicId,
            topicTitle = summaryTitle,
            workflowType = WORKFLOW_DOCUMENT_SUMMARY,
            versionNumber = nextVersionNumber,
            languageCode = com.example.core.learningCacheCode,
            fullMarkdown = verifiedMarkdown,
            sectionsJson = sectionsJson,
            sourcePageNumbersJson = encodedPages,
            retrievedBlockIdsJson = encodedBlocks,
            coveredBlockIdsJson = encodedBlocks,
            uncoveredReasonsJson = encodedUncovered,
            coveragePercent = coveragePct,
            providerUsed = resolvedProvider,
            modelUsed = targetModelId,
            regenerationReason = regenerationReason,
            createdAtMillis = now
        )
        dao.saveExplanationWithVersionAtomically(entity, versionSnapshot)
        return entity
    }

    data class PageTextEntry(
        val pageNumber: Int,
        val text: String
    )

    companion object {
        const val WORKFLOW_DOCUMENT_SUMMARY = "DOCUMENT_SUMMARY"
        const val SUMMARY_ENGINE_VERSION = 2

        private const val SINGLE_PROMPT_MAX_SOURCE_CHARS = 24_000
        private const val SINGLE_PROMPT_MAX_PAGES = 20
        private const val WINDOW_DISTILL_MAX_CHARS = 16_000
        private const val WINDOW_DISTILL_MAX_PAGES = 12
        private const val MASTER_SYNTHESIS_MAX_DIGEST_CHARS = 28_000
        private const val DEEP_TEACHING_CONTEXT_MAX_CHARS = 3_200

        fun summaryTopicId(documentId: String): String = "DOC_SUMMARY::$documentId"

        fun summaryExplanationId(documentId: String): String {
            val docHash = TokenEstimator.shortSha256(documentId).take(16)
            return "doc_summary_${docHash}_${documentId.take(24).replace(Regex("[^a-zA-Z0-9_-]"), "_")}"
        }

        fun defaultSummaryTitle(language: AppLanguage): String =
            if (language == AppLanguage.AR) "ملخص الملف" else "Document Summary"

        /**
         * Builds a compact, read-only big-picture context block from the file's saved Document Summary
         * for injection into Deep Topic Explanation prompts. Keeps the summary strictly independent
         * while helping the AI connect the current topic to the wider document.
         */
        fun buildBigPictureSummaryContext(
            summaryEntity: TopicExplanationEntity?,
            maxChars: Int = DEEP_TEACHING_CONTEXT_MAX_CHARS
        ): String {
            if (summaryEntity == null ||
                summaryEntity.workflowType != WORKFLOW_DOCUMENT_SUMMARY ||
                summaryEntity.fullMarkdown.isBlank()
            ) {
                return ""
            }
            val cleaned = summaryEntity.fullMarkdown
                .replace(Regex("\n{3,}"), "\n\n")
                .trim()
            if (cleaned.isBlank()) return ""
            val excerpt = if (cleaned.length <= maxChars) {
                cleaned
            } else {
                val cutoff = cleaned.lastIndexOf('\n', maxChars).takeIf { it > maxChars / 2 } ?: maxChars
                cleaned.substring(0, cutoff).trimEnd() + "\n..."
            }
            return buildString {
                appendLine("DOCUMENT BIG-PICTURE SUMMARY (READ-ONLY CONTEXT FOR CONNECTING IDEAS):")
                appendLine(
                    "Use this whole-document summary ONLY to understand the overall context of the file and clarify how the current topic connects to broader concepts across the document. Stay strictly anchored to the current topic's source blocks, and NEVER confuse or overwrite this file-level summary with the current topic's own summary."
                )
                appendLine(excerpt)
            }.trim()
        }

        fun computeDocumentSummaryHash(
            pdfFile: PdfFileEntity,
            pages: List<PdfPageEntity>,
            topics: List<KnowledgeTopicEntity>,
            language: AppLanguage
        ): String {
            val baseMaterialHash = ContentHashUtil.computeMaterialHash(
                files = listOf(pdfFile),
                pages = pages,
                scopeFileId = pdfFile.id
            ).ifBlank { "${pdfFile.id}:${pdfFile.pageCount}" }
            val topicSignature = topics
                .sortedBy { it.topicId }
                .joinToString(",") { "${it.topicId}:${it.pageNumbersJson.hashCode()}:${it.summary.hashCode()}" }
            return TokenEstimator.shortSha256(
                "DOC_SUMMARY|engine=$SUMMARY_ENGINE_VERSION|v${ProcessingPipelineVersion.CURRENT}|${language.code}|${com.example.core.learningCacheCode}|$baseMaterialHash|$topicSignature"
            )
        }

        fun buildPerPageTextEntries(
            pages: List<PdfPageEntity>,
            blocks: List<DocumentBlockEntity>
        ): List<PageTextEntry> {
            val blocksByPage = blocks
                .filter { it.extractionStatus == BlockExtractionStatus.COMPLETED && it.content.isNotBlank() }
                .groupBy { it.pageNumber }
            val pageNumbers = (pages.map { it.pageNumber } + blocksByPage.keys)
                .filter { it > 0 }
                .distinct()
                .sorted()
            val pageByNum = pages.associateBy { it.pageNumber }
            return pageNumbers.mapNotNull { pageNum ->
                val pageBlocks = blocksByPage[pageNum]
                    ?.sortedBy { it.readingOrder }
                    .orEmpty()
                val blockText = pageBlocks.joinToString("\n") { block ->
                    val prefix = when (block.blockType) {
                        DocumentBlockType.TABLE -> "[TABLE] "
                        DocumentBlockType.EQUATION -> "[EQUATION] "
                        DocumentBlockType.FIGURE -> "[FIGURE] "
                        else -> ""
                    }
                    "$prefix${block.content.trim()}"
                }
                val rawPageText = pageByNum[pageNum]?.extractedText?.trim().orEmpty()
                val baseText = if (blockText.length >= rawPageText.length * 0.75 && blockText.isNotBlank()) {
                    blockText
                } else {
                    rawPageText.ifBlank { blockText }
                }.trim()
                val hasFigureMarker = pageByNum[pageNum]?.hasDiagramOrImage == true &&
                    !baseText.contains("[FIGURE]")
                val bestText = if (hasFigureMarker && baseText.isNotBlank()) {
                    "$baseText\n[FIGURE] Page contains visual diagram/figure."
                } else {
                    baseText
                }
                if (bestText.length < 12) null else PageTextEntry(pageNumber = pageNum, text = bestText)
            }
        }

        fun partitionPageEntries(
            entries: List<PageTextEntry>,
            maxCharsPerWindow: Int = WINDOW_DISTILL_MAX_CHARS,
            maxPagesPerWindow: Int = WINDOW_DISTILL_MAX_PAGES
        ): List<List<PageTextEntry>> {
            if (entries.isEmpty()) return emptyList()
            val windows = mutableListOf<List<PageTextEntry>>()
            var current = mutableListOf<PageTextEntry>()
            var currentChars = 0
            for (entry in entries) {
                val entryLen = entry.text.length.coerceAtMost(maxCharsPerWindow)
                if (current.isNotEmpty() &&
                    (currentChars + entryLen > maxCharsPerWindow || current.size >= maxPagesPerWindow)
                ) {
                    windows += current
                    current = mutableListOf()
                    currentChars = 0
                }
                current += entry
                currentChars += entryLen
            }
            if (current.isNotEmpty()) {
                windows += current
            }
            return windows
        }

        fun formatPageEntriesForPrompt(
            entries: List<PageTextEntry>,
            maxTotalChars: Int
        ): String {
            if (entries.isEmpty()) return ""
            val perPageCap = (maxTotalChars / entries.size.coerceAtLeast(1)).coerceIn(450, 3_500)
            val sb = StringBuilder()
            for (entry in entries) {
                val header = "--- [PAGE ${entry.pageNumber}] ---\n"
                val body = if (entry.text.length > perPageCap) {
                    entry.text.take(perPageCap).trimEnd() + " ..."
                } else {
                    entry.text
                }
                if (sb.length + header.length + body.length + 2 > maxTotalChars && sb.isNotEmpty()) {
                    break
                }
                sb.append(header).append(body).append("\n\n")
            }
            return sb.toString().trim()
        }

        fun buildKnowledgeMapBlueprint(
            knowledgeMap: KnowledgeMapEntity?,
            topics: List<KnowledgeTopicEntity>
        ): String {
            val sb = StringBuilder()
            if (knowledgeMap != null && knowledgeMap.overview.isNotBlank()) {
                sb.appendLine("Knowledge Map Overview:")
                sb.appendLine(knowledgeMap.overview.trim().take(1_200))
                sb.appendLine()
            }
            if (topics.isNotEmpty()) {
                val topicsById = topics.associateBy { it.topicId }
                sb.appendLine("Extracted Knowledge Base Topics (${topics.size}):")
                topics.sortedWith(compareBy<KnowledgeTopicEntity> { it.level }.thenBy { it.orderIndex })
                    .take(45)
                    .forEach { t ->
                        val pages = DocumentStructureExtractor.parseJsonIntList(t.pageNumbersJson)
                        val pagesLabel = if (pages.isNotEmpty()) " [pp. ${pages.joinToString(",")}]" else ""
                        sb.append("- ${t.title}$pagesLabel")
                        if (t.summary.isNotBlank()) {
                            sb.append(": ${t.summary.trim().take(180)}")
                        }
                        sb.appendLine()
                        val defs = DocumentStructureExtractor.parseJsonStringList(t.definitionsJson).take(4)
                        val eqs = DocumentStructureExtractor.parseJsonStringList(t.equationsJson).take(3)
                        val mechs = DocumentStructureExtractor.parseJsonStringList(t.mechanismsJson).take(3)
                        val relIds = DocumentStructureExtractor.parseJsonStringList(t.relatedTopicIdsJson)
                            .mapNotNull { topicsById[it]?.title }
                            .distinct()
                            .take(4)
                        val crossRefs = DocumentStructureExtractor.parseJsonStringList(t.crossReferencesJson).take(3)
                        if (defs.isNotEmpty()) sb.appendLine("  * Definitions: ${defs.joinToString(" | ")}")
                        if (eqs.isNotEmpty()) sb.appendLine("  * Equations: ${eqs.joinToString(" | ")}")
                        if (mechs.isNotEmpty()) sb.appendLine("  * Mechanisms: ${mechs.joinToString(" | ")}")
                        if (relIds.isNotEmpty()) sb.appendLine("  * Related Topics: ${relIds.joinToString(" ↔ ")}")
                        if (crossRefs.isNotEmpty()) sb.appendLine("  * Cross-References: ${crossRefs.joinToString(" | ")}")
                    }
            }
            return sb.toString().trim().take(8_000)
        }

        private fun encodeSummarySectionsJson(
            title: String,
            coveredPages: List<Int>,
            markdown: String,
            coveredBlockIds: List<String>
        ): String {
            val rangeLabel = when {
                coveredPages.isEmpty() -> ""
                coveredPages.size == 1 -> "p.${coveredPages.first()}"
                else -> "pp.${coveredPages.first()}–${coveredPages.last()}"
            }
            val arr = JSONArray()
            arr.put(
                JSONObject().apply {
                    put("index", 0)
                    put("title", title)
                    put("pageRange", rangeLabel)
                    put("markdown", markdown)
                    put("coveredBlockIds", JSONArray(coveredBlockIds.take(300)))
                }
            )
            return arr.toString()
        }
    }
}
