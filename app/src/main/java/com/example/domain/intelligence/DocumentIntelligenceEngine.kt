package com.example.domain.intelligence

import android.util.Log
import com.example.core.AppLanguage
import com.example.data.ai.DocumentIntelligenceModelConfig
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.StudyAiService
import com.example.data.local.DocumentBlockEntity
import com.example.data.local.DocumentCoverageEntity
import com.example.data.local.DocumentIntelligenceDao
import com.example.data.local.KnowledgeMapEntity
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.SemanticChunkEntity
import com.example.domain.ai.ContentHashUtil
import com.example.domain.rag.RagRetriever
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private const val DOC_INTEL_TAG = "DocumentIntelligence"

data class KnowledgeMapBuildProgress(
    val documentId: String,
    val documentName: String,
    val currentBatch: Int,
    val totalBatches: Int,
    val phaseLabel: String,
    val fraction: Float,
    val topicsDiscovered: Int = 0
)

data class BatchTopicDraft(
    val title: String,
    val parentTitle: String,
    val level: Int,
    val nodeType: String,
    val summary: String,
    val pageNumbers: List<Int>,
    val blockIds: List<String>,
    val chunkIds: List<String>,
    val definitions: List<String>,
    val terminology: List<String>,
    val mechanisms: List<String>,
    val equations: List<String>,
    val tables: List<String>,
    val figures: List<String>,
    val examples: List<String>,
    val comparisons: List<String>,
    val clinicalApps: List<String>,
    val crossReferences: List<String>
)

data class KnowledgeMapBuildResult(
    val map: KnowledgeMapEntity,
    val topics: List<KnowledgeTopicEntity>,
    val coverage: DocumentCoverageEntity
)

/**
 * Orchestrates the complete persistent Document Intelligence pipeline:
 * 1. Structural block extraction & semantic chunking (zero silent discarding).
 * 2. Resumable, checkpointed batch-by-batch Gemini Knowledge Map extraction.
 * 3. Deterministic cross-batch merging & deduplication across non-consecutive pages.
 * 4. Cross-chapter relationship synthesis and truthful block-level coverage verification.
 */
class DocumentIntelligenceEngine(
    private val dao: DocumentIntelligenceDao,
    private val aiService: StudyAiService
) {

    /**
     * Ensures structural blocks, semantic chunks, and truthful initial coverage exist in Room
     * for [pdfFile] whenever it is imported, updated, or OCR'd — without needing any AI call.
     */
    suspend fun ensureExtractedStructure(
        pdfFile: PdfFileEntity,
        pages: List<PdfPageEntity>,
        forceRebuild: Boolean = false
    ): DocumentExtractionStructure {
        val existingBlocks = if (!forceRebuild) dao.getBlocksForDocument(pdfFile.id) else emptyList()
        val existingChunks = if (!forceRebuild) dao.getSemanticChunksForDocument(pdfFile.id) else emptyList()

        if (!forceRebuild && existingBlocks.isNotEmpty() && existingChunks.isNotEmpty()) {
            val totalBatches = existingChunks.maxOfOrNull { it.batchIndex }?.plus(1) ?: 0
            val indexedIds = existingBlocks.filter { it.isIndexed }.map { it.blockId }.toSet()
            val coverage = DocumentStructureExtractor.computeCoverage(
                pdfFile = pdfFile,
                pages = pages,
                blocks = existingBlocks,
                chunks = existingChunks,
                indexedBlockIds = indexedIds
            )
            dao.upsertCoverage(coverage)
            return DocumentExtractionStructure(
                blocks = existingBlocks,
                chunks = existingChunks,
                totalBatches = totalBatches,
                initialCoverage = coverage
            )
        }

        val extracted = DocumentStructureExtractor.extractStructureForDocument(
            pdfFile = pdfFile,
            pages = pages
        )
        dao.deleteBlocksForDocument(pdfFile.id)
        dao.deleteSemanticChunksForDocument(pdfFile.id)
        if (extracted.blocks.isNotEmpty()) {
            dao.upsertBlocks(extracted.blocks)
        }
        if (extracted.chunks.isNotEmpty()) {
            dao.upsertSemanticChunks(extracted.chunks)
        }
        dao.upsertCoverage(extracted.initialCoverage)
        return extracted
    }

    /**
     * Builds or resumes the persistent hierarchical Knowledge Map for [pdfFile] in manageable
     * semantic batches.
     *
     * - If previously completed for the same [materialHash] and `!forceRebuild`, returns cached
     *   persistent data immediately with 0 Gemini requests.
     * - If previously interrupted halfway through (`PARTIAL` / `IN_PROGRESS` / `FAILED`),
     *   resumes strictly from `lastCompletedBatchIndex + 1`!
     */
    suspend fun buildOrResumeKnowledgeMap(
        pdfFile: PdfFileEntity,
        pages: List<PdfPageEntity>,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        forceRebuild: Boolean = false,
        onProgress: (KnowledgeMapBuildProgress) -> Unit = {}
    ): KnowledgeMapBuildResult {
        val docPages = pages.filter { it.pdfFileId == pdfFile.id }.sortedBy { it.pageNumber }
        val materialHash = ContentHashUtil.computeMaterialHash(
            files = listOf(pdfFile),
            pages = docPages,
            scopeFileId = pdfFile.id
        ).ifBlank { "${pdfFile.id}:${pdfFile.pageCount}:${docPages.size}" }

        val existingMap = dao.getKnowledgeMapForDocument(pdfFile.id)
        val existingTopics = existingMap?.let { dao.getTopicsForMap(it.mapId) }.orEmpty()

        // Smart cache hit: document already fully analyzed for this exact content hash!
        if (!forceRebuild &&
            existingMap != null &&
            existingMap.materialHash == materialHash &&
            existingMap.status == "COMPLETED" &&
            existingTopics.isNotEmpty()
        ) {
            val existingCoverage = dao.getCoverageForDocument(pdfFile.id)
                ?: ensureExtractedStructure(pdfFile, docPages, forceRebuild = false).initialCoverage
            onProgress(
                KnowledgeMapBuildProgress(
                    documentId = pdfFile.id,
                    documentName = pdfFile.displayName,
                    currentBatch = existingMap.totalBatches,
                    totalBatches = existingMap.totalBatches,
                    phaseLabel = if (language == AppLanguage.AR) "تم تحميل خريطة المعرفة المحفوظة" else "Loaded cached Knowledge Map",
                    fraction = 1f,
                    topicsDiscovered = existingTopics.size
                )
            )
            return KnowledgeMapBuildResult(existingMap, existingTopics, existingCoverage)
        }

        val canExactResume = !forceRebuild &&
            existingMap != null &&
            existingMap.materialHash == materialHash &&
            existingMap.lastCompletedBatchIndex >= 0
        // Incremental page-aware merge: when new scanned pages finish Vision OCR, materialHash
        // updates, so we preserve all previously indexed topics and only index batches containing
        // newly extracted/OCR'd pages instead of discarding progress or re-sending old pages!
        val canIncrementalPageMerge = !forceRebuild &&
            !canExactResume &&
            existingMap != null &&
            existingTopics.isNotEmpty()
        val preserveExistingTopics = canExactResume || canIncrementalPageMerge

        val structure = ensureExtractedStructure(
            pdfFile = pdfFile,
            pages = docPages,
            forceRebuild = forceRebuild || !canExactResume
        )

        val mapId = existingMap?.mapId ?: "km_${pdfFile.id}"
        val chunksByBatch = structure.chunks.groupBy { it.batchIndex }.toSortedMap()
        val totalBatches = chunksByBatch.size

        if (totalBatches == 0) {
            if (forceRebuild) {
                dao.deleteTopicsForMap(mapId)
            }
            val pendingOcr = structure.initialCoverage.ocrPendingPages
            val preservedTopics = if (forceRebuild) emptyList() else existingTopics
            val errDetail = if (language == AppLanguage.AR) {
                if (pendingOcr > 0) {
                    "تحتوي الوثيقة على $pendingOcr صفحة مصوّرة بانتظار القراءة البصرية (OCR) قبل فهرسة المواضيع."
                } else {
                    "لا توجد كتل نصية مستخرجة بعد؛ يرجى تشغيل OCR للصفحات المصوّرة أولاً."
                }
            } else {
                if (pendingOcr > 0) {
                    "$pendingOcr scanned/image pages require Vision OCR before topics can be indexed."
                } else {
                    "No extractable text blocks yet; run Vision OCR on scanned pages first."
                }
            }
            val emptyMap = KnowledgeMapEntity(
                mapId = mapId,
                subjectId = pdfFile.subjectId,
                documentId = pdfFile.id,
                documentName = pdfFile.displayName,
                materialHash = materialHash,
                status = "PARTIAL",
                totalBatches = 0,
                completedBatches = 0,
                lastCompletedBatchIndex = -1,
                lastError = errDetail,
                overview = existingMap?.overview.orEmpty(),
                totalTopics = preservedTopics.size,
                updatedAtMillis = System.currentTimeMillis()
            )
            dao.upsertKnowledgeMap(emptyMap)
            return KnowledgeMapBuildResult(emptyMap, preservedTopics, structure.initialCoverage)
        }

        val startBatchIndex = if (canExactResume) existingMap!!.lastCompletedBatchIndex + 1 else 0
        val alreadyIndexedPages: Set<Int> = if (canIncrementalPageMerge) {
            existingTopics.flatMap { DocumentStructureExtractor.parseJsonIntList(it.pageNumbersJson) }.toSet()
        } else {
            emptySet()
        }
        if (!preserveExistingTopics) {
            dao.deleteTopicsForMap(mapId)
        }

        var workingMap = KnowledgeMapEntity(
            mapId = mapId,
            subjectId = pdfFile.subjectId,
            documentId = pdfFile.id,
            documentName = pdfFile.displayName,
            materialHash = materialHash,
            status = "IN_PROGRESS",
            totalBatches = totalBatches,
            completedBatches = startBatchIndex.coerceIn(0, totalBatches),
            lastCompletedBatchIndex = (startBatchIndex - 1).coerceAtLeast(-1),
            lastError = "",
            overview = if (preserveExistingTopics) existingMap?.overview.orEmpty() else "",
            totalTopics = if (preserveExistingTopics) existingTopics.size else 0,
            updatedAtMillis = System.currentTimeMillis()
        )
        dao.upsertKnowledgeMap(workingMap)

        val workingTopics = if (preserveExistingTopics) existingTopics.toMutableList() else mutableListOf()
        val batchSummaries = mutableListOf<String>()
        val validBlockIds = structure.blocks.map { it.blockId }.toSet()
        var newlyAnalyzedBatches = 0

        // Step 2: Process each semantic batch sequentially with retry & persistent checkpointing
        for ((batchIndex, batchChunks) in chunksByBatch) {
            currentCoroutineContext().ensureActive()
            if (batchIndex < startBatchIndex) continue

            val batchPages = batchChunks.flatMap { it.pageNumbers() }.distinct().sorted()
            val batchBlockIds = batchChunks.flatMap { DocumentStructureExtractor.parseJsonStringList(it.blockIdsJson) }.distinct()

            // Skip batches whose pages were ALREADY indexed in an earlier OCR wave
            if (canIncrementalPageMerge && batchPages.isNotEmpty() && batchPages.all { it in alreadyIndexedPages }) {
                dao.markBatchChunksAnalyzed(pdfFile.id, batchIndex)
                batchBlockIds.chunked(400).forEach { slice -> dao.markBlocksIndexed(slice) }
                workingMap = workingMap.copy(
                    completedBatches = (batchIndex + 1).coerceAtMost(totalBatches),
                    lastCompletedBatchIndex = batchIndex,
                    updatedAtMillis = System.currentTimeMillis()
                )
                continue
            }

            val progressFraction = ((batchIndex.toFloat() + 0.15f) / (totalBatches.toFloat() + 1f)).coerceIn(0.05f, 0.90f)
            onProgress(
                KnowledgeMapBuildProgress(
                    documentId = pdfFile.id,
                    documentName = pdfFile.displayName,
                    currentBatch = batchIndex + 1,
                    totalBatches = totalBatches,
                    phaseLabel = if (language == AppLanguage.AR)
                        "تحليل الدفعة ${batchIndex + 1} من $totalBatches (صفحات ${batchPages.let { p -> if (p.isEmpty()) "-" else "${p.first()}–${p.last()}" }})"
                    else
                        "Analyzing batch ${batchIndex + 1} of $totalBatches (pages ${batchPages.let { p -> if (p.isEmpty()) "-" else "${p.first()}–${p.last()}" }})",
                    fraction = progressFraction,
                    topicsDiscovered = workingTopics.size
                )
            )

            val batchText = batchChunks.joinToString("\n\n=====\n\n") { chunk ->
                "### SECTION: ${chunk.sectionTitle} | CHUNK: ${chunk.chunkId} | PAGES: ${chunk.pageNumbersCsv}\n${chunk.content}"
            }
            val denseBatch = batchChunks.any { it.hasTable || it.hasEquation }
            val existingMainTitles = workingTopics
                .filter { it.level == 0 }
                .map { it.title }
                .distinct()

            var rawBatchJson: String? = null
            var batchErr: Exception? = null

            for (attempt in 0..DocumentIntelligenceModelConfig.MAX_BATCH_RETRIES) {
                currentCoroutineContext().ensureActive()
                try {
                    rawBatchJson = aiService.analyzeKnowledgeMapBatch(
                        documentName = pdfFile.displayName,
                        batchIndex = batchIndex,
                        totalBatches = totalBatches,
                        batchContent = batchText,
                        existingMainTopicTitles = existingMainTitles,
                        language = language,
                        userSelectedModel = userSelectedModel,
                        denseBatch = denseBatch
                    )
                    batchErr = null
                    break
                } catch (e: CancellationException) {
                    // Save checkpoint immediately before rethrowing cooperative cancellation!
                    val pausedMap = workingMap.copy(
                        status = "PARTIAL",
                        lastError = "Paused at batch ${batchIndex + 1}/$totalBatches",
                        updatedAtMillis = System.currentTimeMillis()
                    )
                    dao.upsertKnowledgeMap(pausedMap)
                    throw e
                } catch (e: Exception) {
                    batchErr = e
                    Log.w(DOC_INTEL_TAG, "Batch ${batchIndex + 1}/$totalBatches attempt ${attempt + 1} failed", e)
                    if (attempt < DocumentIntelligenceModelConfig.MAX_BATCH_RETRIES) {
                        delay(DocumentIntelligenceModelConfig.RETRY_BASE_DELAY_MS * (attempt + 1))
                    }
                }
            }

            if (rawBatchJson == null) {
                val failMsg = batchErr?.localizedMessage ?: "Batch ${batchIndex + 1} failed"
                workingMap = workingMap.copy(
                    status = if (workingMap.completedBatches > 0) "PARTIAL" else "FAILED",
                    lastError = failMsg.take(400),
                    totalTopics = workingTopics.size,
                    updatedAtMillis = System.currentTimeMillis()
                )
                dao.upsertKnowledgeMap(workingMap)
                val partialCoverage = recomputeAndSaveCoverage(pdfFile, docPages, workingTopics)
                throw IllegalStateException(
                    "Batch ${batchIndex + 1}/$totalBatches failed ($failMsg). Progress saved through batch ${workingMap.completedBatches}; tap Resume to continue.",
                    batchErr
                )
            }

            val batchChunkIds = batchChunks.map { it.chunkId }
            newlyAnalyzedBatches++

            val (batchSummary, parsedDrafts) = parseBatchTopicsJson(
                rawJson = rawBatchJson,
                validBlockIds = validBlockIds,
                fallbackBlockIds = batchBlockIds,
                fallbackChunkIds = batchChunkIds,
                fallbackPages = batchPages
            )
            if (batchSummary.isNotBlank()) batchSummaries += batchSummary

            // Merge parsed drafts into workingTopics (deduplicating across non-consecutive pages!)
            val merged = mergeDraftsIntoTopics(
                existing = workingTopics,
                drafts = parsedDrafts,
                mapId = mapId,
                subjectId = pdfFile.subjectId,
                documentId = pdfFile.id
            )
            workingTopics.clear()
            workingTopics.addAll(merged)

            // Persist incremental checkpoint to Room after EVERY batch!
            dao.upsertTopics(workingTopics)
            dao.markBatchChunksAnalyzed(pdfFile.id, batchIndex)
            val referencedBlockIds = workingTopics
                .flatMap { DocumentStructureExtractor.parseJsonStringList(it.blockIdsJson) }
                .distinct()
            val blocksToMarkIndexed = (referencedBlockIds + batchBlockIds).distinct()
            blocksToMarkIndexed.chunked(400).forEach { slice -> dao.markBlocksIndexed(slice) }

            workingMap = workingMap.copy(
                completedBatches = batchIndex + 1,
                lastCompletedBatchIndex = batchIndex,
                totalTopics = workingTopics.size,
                lastError = "",
                updatedAtMillis = System.currentTimeMillis()
            )
            dao.upsertKnowledgeMap(workingMap)
            recomputeAndSaveCoverage(pdfFile, docPages, workingTopics)
        }

        // Step 3: Cross-batch relationship linking & document overview synthesis
        onProgress(
            KnowledgeMapBuildProgress(
                documentId = pdfFile.id,
                documentName = pdfFile.displayName,
                currentBatch = totalBatches,
                totalBatches = totalBatches,
                phaseLabel = if (language == AppLanguage.AR)
                    "ربط المفاهيم عبر الفصول والتحقق من التغطية..."
                else
                    "Linking cross-chapter concepts & verifying coverage...",
                fraction = 0.94f,
                topicsDiscovered = workingTopics.size
            )
        )

        val linkedTopics = linkRelatedTopicsDeterministically(workingTopics).toMutableList()
        var finalOverview = batchSummaries.take(5).joinToString(" ").take(1_800)
            .ifBlank { existingMap?.overview.orEmpty() }

        if (linkedTopics.size >= 2 && (newlyAnalyzedBatches > 0 || finalOverview.isBlank())) {
            runCatching {
                val outlineDigest = linkedTopics.take(90).joinToString("\n") { t ->
                    val indent = "  ".repeat(t.level.coerceIn(0, 2))
                    val pagesList = DocumentStructureExtractor.parseJsonIntList(t.pageNumbersJson)
                    "$indent- [${t.nodeType}] ${t.title} (pages: ${pagesList.joinToString(",")}) — ${t.summary.take(140)}"
                }
                val synthJson = aiService.synthesizeKnowledgeMapCrossLinks(
                    documentName = pdfFile.displayName,
                    topicOutlineDigest = outlineDigest,
                    language = language,
                    userSelectedModel = userSelectedModel
                )
                val (synthOverview, extraLinks) = parseCrossLinksJson(synthJson)
                if (synthOverview.isNotBlank()) finalOverview = synthOverview.take(2_500)
                if (extraLinks.isNotEmpty()) {
                    applySynthesizedCrossLinks(linkedTopics, extraLinks)
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(DOC_INTEL_TAG, "Cross-link synthesis skipped safely: ${err.message}")
            }
        }

        dao.upsertTopics(linkedTopics)
        val finalCoverage = recomputeAndSaveCoverage(pdfFile, docPages, linkedTopics)

        val finalStatus = if (finalCoverage.ocrPendingPages > 0 || finalCoverage.failedPages > 0) {
            "PARTIAL"
        } else {
            "COMPLETED"
        }

        val completedMap = workingMap.copy(
            status = finalStatus,
            completedBatches = totalBatches,
            lastCompletedBatchIndex = totalBatches - 1,
            overview = finalOverview,
            totalTopics = linkedTopics.size,
            lastError = "",
            updatedAtMillis = System.currentTimeMillis()
        )
        dao.upsertKnowledgeMap(completedMap)

        onProgress(
            KnowledgeMapBuildProgress(
                documentId = pdfFile.id,
                documentName = pdfFile.displayName,
                currentBatch = totalBatches,
                totalBatches = totalBatches,
                phaseLabel = if (language == AppLanguage.AR) "اكتمل بناء خريطة المعرفة" else "Knowledge Map ready",
                fraction = 1f,
                topicsDiscovered = linkedTopics.size
            )
        )

        return KnowledgeMapBuildResult(
            map = completedMap,
            topics = linkedTopics,
            coverage = finalCoverage
        )
    }

    private suspend fun recomputeAndSaveCoverage(
        pdfFile: PdfFileEntity,
        docPages: List<PdfPageEntity>,
        topics: List<KnowledgeTopicEntity>
    ): DocumentCoverageEntity {
        val currentBlocks = dao.getBlocksForDocument(pdfFile.id)
        val currentChunks = dao.getSemanticChunksForDocument(pdfFile.id)
        val indexedIds = topics
            .flatMap { DocumentStructureExtractor.parseJsonStringList(it.blockIdsJson) }
            .toSet()
        val coverage = DocumentStructureExtractor.computeCoverage(
            pdfFile = pdfFile,
            pages = docPages,
            blocks = currentBlocks,
            chunks = currentChunks,
            indexedBlockIds = indexedIds
        )
        dao.upsertCoverage(coverage)
        return coverage
    }

    companion object {

        internal fun parseBatchTopicsJson(
            rawJson: String,
            validBlockIds: Set<String>,
            fallbackBlockIds: List<String>,
            fallbackChunkIds: List<String>,
            fallbackPages: List<Int>
        ): Pair<String, List<BatchTopicDraft>> {
            val cleaned = rawJson.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val root = runCatching { JSONObject(cleaned) }.getOrElse {
                val start = cleaned.indexOf('{')
                val end = cleaned.lastIndexOf('}')
                if (start in 0 until end) JSONObject(cleaned.substring(start, end + 1)) else JSONObject()
            }
            val summary = root.optString("batchSummary").trim()
            val arr = root.optJSONArray("topics") ?: JSONArray()
            val drafts = mutableListOf<BatchTopicDraft>()

            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                if (title.isBlank()) continue
                val parentTitle = obj.optString("parentTitle").trim()
                val level = obj.optInt("level", if (parentTitle.isBlank()) 0 else 1).coerceIn(0, 2)
                val nodeType = obj.optString("nodeType", if (level == 0) "MAIN_TOPIC" else if (level == 1) "SUBTOPIC" else "CONCEPT")
                    .trim().uppercase()

                val rawPages = readIntArray(obj.optJSONArray("pageNumbers"))
                val pages = if (rawPages.isNotEmpty()) rawPages else fallbackPages

                val rawBlocks = readStringArray(obj.optJSONArray("blockIds"))
                    .filter { it in validBlockIds }
                val blocks = if (rawBlocks.isNotEmpty()) rawBlocks else fallbackBlockIds

                drafts += BatchTopicDraft(
                    title = title.take(180),
                    parentTitle = parentTitle.take(180),
                    level = level,
                    nodeType = nodeType,
                    summary = obj.optString("summary").trim().take(1_200),
                    pageNumbers = pages,
                    blockIds = blocks,
                    chunkIds = fallbackChunkIds,
                    definitions = readStringArray(obj.optJSONArray("definitions")),
                    terminology = readStringArray(obj.optJSONArray("terminology")),
                    mechanisms = readStringArray(obj.optJSONArray("mechanisms")),
                    equations = readStringArray(obj.optJSONArray("equations")),
                    tables = readStringArray(obj.optJSONArray("tables")),
                    figures = readStringArray(obj.optJSONArray("figures")),
                    examples = readStringArray(obj.optJSONArray("examples")),
                    comparisons = readStringArray(obj.optJSONArray("comparisons")),
                    clinicalApps = readStringArray(obj.optJSONArray("clinicalApps")),
                    crossReferences = readStringArray(obj.optJSONArray("crossReferences"))
                )
            }
            return summary to drafts
        }

        /**
         * Deterministically merges batch topic drafts into the running hierarchical Knowledge Map:
         * - Deduplicates topics sharing the same normalized title (even when appearing in distant batches/pages!).
         * - Unions all pageNumbers, blockIds, chunkIds, definitions, equations, tables, figures,
         *   mechanisms, examples, comparisons, clinicalApps, and crossReferences.
         * - Resolves parentTopicId links cleanly across Main Topics -> Subtopics -> Nested Concepts.
         */
        internal fun mergeDraftsIntoTopics(
            existing: List<KnowledgeTopicEntity>,
            drafts: List<BatchTopicDraft>,
            mapId: String,
            subjectId: String,
            documentId: String
        ): List<KnowledgeTopicEntity> {
            val byNormTitle = linkedMapOf<String, KnowledgeTopicEntity>()
            existing.forEach { byNormTitle[it.normalizedTitle] = it }
            var nextOrder = (existing.maxOfOrNull { it.orderIndex } ?: -1) + 1

            // Process level 0 first, then 1, then 2 so parentTopicId resolves cleanly
            val orderedDrafts = drafts.sortedBy { it.level }

            for (draft in orderedDrafts) {
                val normTitle = RagRetriever.normalizeForSearch(draft.title).ifBlank { draft.title.lowercase() }
                val parentNorm = RagRetriever.normalizeForSearch(draft.parentTitle)
                var resolvedParentId = ""
                if (draft.level > 0 && parentNorm.isNotBlank()) {
                    val parentNode = byNormTitle[parentNorm]
                        ?: byNormTitle.values.firstOrNull {
                            it.level < draft.level &&
                                (it.normalizedTitle.contains(parentNorm) || parentNorm.contains(it.normalizedTitle))
                        }
                    if (parentNode != null) {
                        resolvedParentId = parentNode.topicId
                    } else if (draft.parentTitle.isNotBlank()) {
                        // Auto-create parent Main Topic node if a subtopic referenced a brand-new parent
                        val autoParentId = "kt_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                        val autoParent = KnowledgeTopicEntity(
                            topicId = autoParentId,
                            mapId = mapId,
                            subjectId = subjectId,
                            documentId = documentId,
                            parentTopicId = "",
                            level = (draft.level - 1).coerceAtLeast(0),
                            orderIndex = nextOrder++,
                            title = draft.parentTitle,
                            normalizedTitle = parentNorm,
                            summary = "",
                            nodeType = if (draft.level == 1) "MAIN_TOPIC" else "SUBTOPIC",
                            pageNumbersJson = DocumentStructureExtractor.encodeIntList(draft.pageNumbers),
                            blockIdsJson = DocumentStructureExtractor.encodeStringList(draft.blockIds),
                            chunkIdsJson = DocumentStructureExtractor.encodeStringList(draft.chunkIds)
                        )
                        byNormTitle[parentNorm] = autoParent
                        resolvedParentId = autoParentId
                    }
                }

                val existingNode = byNormTitle[normTitle]
                if (existingNode != null) {
                    val mergedPages = (DocumentStructureExtractor.parseJsonIntList(existingNode.pageNumbersJson) + draft.pageNumbers).distinct().sorted()
                    val mergedBlocks = (DocumentStructureExtractor.parseJsonStringList(existingNode.blockIdsJson) + draft.blockIds).distinct()
                    val mergedChunks = (DocumentStructureExtractor.parseJsonStringList(existingNode.chunkIdsJson) + draft.chunkIds).distinct()
                    val mergedSummary = when {
                        existingNode.summary.isBlank() -> draft.summary
                        draft.summary.isBlank() -> existingNode.summary
                        existingNode.summary.contains(draft.summary.take(40), ignoreCase = true) -> existingNode.summary
                        else -> "${existingNode.summary} ${draft.summary}".take(1_600)
                    }
                    byNormTitle[normTitle] = existingNode.copy(
                        parentTopicId = existingNode.parentTopicId.ifBlank { resolvedParentId },
                        level = minOf(existingNode.level, draft.level),
                        summary = mergedSummary,
                        pageNumbersJson = DocumentStructureExtractor.encodeIntList(mergedPages),
                        blockIdsJson = DocumentStructureExtractor.encodeStringList(mergedBlocks, 400),
                        chunkIdsJson = DocumentStructureExtractor.encodeStringList(mergedChunks, 200),
                        definitionsJson = mergeJsonLists(existingNode.definitionsJson, draft.definitions),
                        terminologyJson = mergeJsonLists(existingNode.terminologyJson, draft.terminology),
                        mechanismsJson = mergeJsonLists(existingNode.mechanismsJson, draft.mechanisms),
                        equationsJson = mergeJsonLists(existingNode.equationsJson, draft.equations),
                        tablesJson = mergeJsonLists(existingNode.tablesJson, draft.tables),
                        figuresJson = mergeJsonLists(existingNode.figuresJson, draft.figures),
                        examplesJson = mergeJsonLists(existingNode.examplesJson, draft.examples),
                        comparisonsJson = mergeJsonLists(existingNode.comparisonsJson, draft.comparisons),
                        clinicalAppsJson = mergeJsonLists(existingNode.clinicalAppsJson, draft.clinicalApps),
                        crossReferencesJson = mergeJsonLists(existingNode.crossReferencesJson, draft.crossReferences),
                        updatedAtMillis = System.currentTimeMillis()
                    )
                } else {
                    val newId = "kt_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                    byNormTitle[normTitle] = KnowledgeTopicEntity(
                        topicId = newId,
                        mapId = mapId,
                        subjectId = subjectId,
                        documentId = documentId,
                        parentTopicId = resolvedParentId,
                        level = draft.level,
                        orderIndex = nextOrder++,
                        title = draft.title,
                        normalizedTitle = normTitle,
                        summary = draft.summary,
                        nodeType = draft.nodeType,
                        pageNumbersJson = DocumentStructureExtractor.encodeIntList(draft.pageNumbers),
                        blockIdsJson = DocumentStructureExtractor.encodeStringList(draft.blockIds, 400),
                        chunkIdsJson = DocumentStructureExtractor.encodeStringList(draft.chunkIds, 200),
                        definitionsJson = DocumentStructureExtractor.encodeStringList(draft.definitions),
                        terminologyJson = DocumentStructureExtractor.encodeStringList(draft.terminology),
                        mechanismsJson = DocumentStructureExtractor.encodeStringList(draft.mechanisms),
                        equationsJson = DocumentStructureExtractor.encodeStringList(draft.equations),
                        tablesJson = DocumentStructureExtractor.encodeStringList(draft.tables),
                        figuresJson = DocumentStructureExtractor.encodeStringList(draft.figures),
                        examplesJson = DocumentStructureExtractor.encodeStringList(draft.examples),
                        comparisonsJson = DocumentStructureExtractor.encodeStringList(draft.comparisons),
                        clinicalAppsJson = DocumentStructureExtractor.encodeStringList(draft.clinicalApps),
                        crossReferencesJson = DocumentStructureExtractor.encodeStringList(draft.crossReferences),
                        updatedAtMillis = System.currentTimeMillis()
                    )
                }

                // Propagate child pages up to parent so top-level Main Topics accurately show all spanning pages
                if (resolvedParentId.isNotBlank()) {
                    val parentEntry = byNormTitle.entries.firstOrNull { it.value.topicId == resolvedParentId }
                    if (parentEntry != null) {
                        val p = parentEntry.value
                        val unionPages = (DocumentStructureExtractor.parseJsonIntList(p.pageNumbersJson) + draft.pageNumbers).distinct().sorted()
                        val unionBlocks = (DocumentStructureExtractor.parseJsonStringList(p.blockIdsJson) + draft.blockIds).distinct()
                        byNormTitle[parentEntry.key] = p.copy(
                            pageNumbersJson = DocumentStructureExtractor.encodeIntList(unionPages),
                            blockIdsJson = DocumentStructureExtractor.encodeStringList(unionBlocks, 500)
                        )
                    }
                }
            }
            return byNormTitle.values.toList()
        }

        /**
         * Discovers deterministic cross-topic links via shared terminology and cross-references.
         */
        internal fun linkRelatedTopicsDeterministically(
            topics: List<KnowledgeTopicEntity>
        ): List<KnowledgeTopicEntity> {
            if (topics.size < 2) return topics
            val termsByTopicId = topics.associate { t ->
                val terms = (DocumentStructureExtractor.parseJsonStringList(t.terminologyJson) +
                    DocumentStructureExtractor.parseJsonStringList(t.crossReferencesJson) +
                    listOf(t.title))
                    .map { RagRetriever.normalizeForSearch(it) }
                    .filter { it.length >= 4 }
                    .toSet()
                t.topicId to terms
            }

            return topics.map { topic ->
                val myTerms = termsByTopicId[topic.topicId].orEmpty()
                val existingRelated = DocumentStructureExtractor.parseJsonStringList(topic.relatedTopicIdsJson).toMutableSet()
                for (other in topics) {
                    if (other.topicId == topic.topicId || other.topicId == topic.parentTopicId || other.parentTopicId == topic.topicId) {
                        continue
                    }
                    val otherTerms = termsByTopicId[other.topicId].orEmpty()
                    val sharedCount = myTerms.count { it in otherTerms }
                    val explicitMention = DocumentStructureExtractor.parseJsonStringList(topic.crossReferencesJson)
                        .any { RagRetriever.normalizeForSearch(it).contains(other.normalizedTitle) }
                    if (sharedCount >= 2 || explicitMention) {
                        existingRelated += other.topicId
                    }
                }
                topic.copy(
                    relatedTopicIdsJson = DocumentStructureExtractor.encodeStringList(existingRelated.toList(), 20)
                )
            }
        }

        private fun parseCrossLinksJson(rawJson: String): Pair<String, List<Triple<String, String, String>>> {
            val cleaned = rawJson.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val root = runCatching { JSONObject(cleaned) }.getOrNull() ?: return "" to emptyList()
            val overview = root.optString("documentOverview").trim()
            val arr = root.optJSONArray("crossLinks") ?: return overview to emptyList()
            val links = mutableListOf<Triple<String, String, String>>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val src = obj.optString("sourceTopic").trim()
                val dst = obj.optString("targetTopic").trim()
                val rel = obj.optString("relationship").trim()
                if (src.isNotBlank() && dst.isNotBlank() && rel.isNotBlank()) {
                    links += Triple(src, dst, rel)
                }
            }
            return overview to links
        }

        private fun applySynthesizedCrossLinks(
            topics: MutableList<KnowledgeTopicEntity>,
            links: List<Triple<String, String, String>>
        ) {
            val indexByNorm = topics.withIndex().associate { it.value.normalizedTitle to it.index }
            for ((src, dst, rel) in links) {
                val srcIdx = indexByNorm[RagRetriever.normalizeForSearch(src)] ?: continue
                val dstIdx = indexByNorm[RagRetriever.normalizeForSearch(dst)] ?: continue
                if (srcIdx == dstIdx) continue
                val srcTopic = topics[srcIdx]
                val dstTopic = topics[dstIdx]

                val srcRelated = (DocumentStructureExtractor.parseJsonStringList(srcTopic.relatedTopicIdsJson) + dstTopic.topicId).distinct()
                val srcCross = (DocumentStructureExtractor.parseJsonStringList(srcTopic.crossReferencesJson) + "${dstTopic.title}: $rel").distinct()
                topics[srcIdx] = srcTopic.copy(
                    relatedTopicIdsJson = DocumentStructureExtractor.encodeStringList(srcRelated, 24),
                    crossReferencesJson = DocumentStructureExtractor.encodeStringList(srcCross, 24)
                )

                val dstRelated = (DocumentStructureExtractor.parseJsonStringList(dstTopic.relatedTopicIdsJson) + srcTopic.topicId).distinct()
                val dstCross = (DocumentStructureExtractor.parseJsonStringList(dstTopic.crossReferencesJson) + "${srcTopic.title}: $rel").distinct()
                topics[dstIdx] = dstTopic.copy(
                    relatedTopicIdsJson = DocumentStructureExtractor.encodeStringList(dstRelated, 24),
                    crossReferencesJson = DocumentStructureExtractor.encodeStringList(dstCross, 24)
                )
            }
        }

        private fun mergeJsonLists(existingJson: String, incoming: List<String>): String {
            val combined = DocumentStructureExtractor.parseJsonStringList(existingJson) + incoming
            return DocumentStructureExtractor.encodeStringList(combined, 120)
        }

        private fun readStringArray(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            val out = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val s = arr.optString(i).trim()
                if (s.isNotEmpty()) out += s
            }
            return out.distinct()
        }

        private fun readIntArray(arr: JSONArray?): List<Int> {
            if (arr == null) return emptyList()
            val out = mutableListOf<Int>()
            for (i in 0 until arr.length()) {
                val v = arr.optInt(i, -1)
                if (v > 0) out += v
            }
            return out.distinct().sorted()
        }
    }
}
