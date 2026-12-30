package com.example.domain.intelligence

import android.util.Log
import com.example.core.AppLanguage
import com.example.data.ai.DocumentIntelligenceModelConfig
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.MaxTokensTruncatedException
import com.example.data.ai.StudyAiService
import com.example.data.local.DocumentCoverageEntity
import com.example.data.local.DocumentIntelligenceDao
import com.example.data.local.DocumentProcessingJobEntity
import com.example.data.local.KnowledgeMapEntity
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.PageProcessingCheckpointEntity
import com.example.data.local.PageProcessingStage
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.ProcessingPipelineVersion
import com.example.data.local.SemanticChunkEntity
import com.example.domain.ai.AiCallAuditContext
import com.example.domain.ai.ContentHashUtil
import com.example.domain.ai.TokenEstimator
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
    val coverage: DocumentCoverageEntity,
    val localIndexOnly: Boolean = false
)

data class IncrementalKbAdditionResult(
    val addedPages: List<Int>,
    val skippedAlreadyIndexedPages: List<Int>,
    val failedPages: List<Int>,
    val topicsBefore: Int,
    val topicsAfter: Int,
    val updatedMap: KnowledgeMapEntity,
    val updatedCoverage: DocumentCoverageEntity,
    val updatedTopics: List<KnowledgeTopicEntity> = emptyList(),
    val errorByPage: Map<Int, String> = emptyMap()
) {
    val newlyIndexedPages: List<Int>
        get() = addedPages
}

/**
 * Orchestrates the complete persistent Document Intelligence pipeline:
 * 1. Structural block extraction & semantic chunking (zero silent discarding).
 * 2. Resumable, checkpointed batch-by-batch Gemini Knowledge Map extraction.
 * 3. Deterministic cross-batch merging & deduplication across non-consecutive pages.
 * 4. Cross-chapter relationship synthesis and truthful block-level coverage verification.
 */
class DocumentIntelligenceEngine(
    private val dao: DocumentIntelligenceDao,
    private val aiService: StudyAiService,
    private val batchAnalyzerOverride: (suspend (batchIndex: Int, totalBatches: Int, batchContent: String, existingMainTitles: List<String>, denseBatch: Boolean) -> String)? = null,
    private val crossLinkSynthesizerOverride: (suspend (outlineDigest: String) -> String)? = null
) {

    /**
     * Ensures structural blocks, semantic chunks, and truthful initial coverage exist in Room
     * for [pdfFile] whenever it is imported, updated, or OCR'd — without needing any AI call.
     *
     * Incremental preservation: when `!forceRebuild`, preserves `isIndexed` and `isAnalyzed`
     * flags for all unchanged pages whose content hash matches their checkpoint, avoiding
     * full-document re-indexing after single-page edits or partial OCR waves.
     */
    suspend fun ensureExtractedStructure(
        pdfFile: PdfFileEntity,
        pages: List<PdfPageEntity>,
        forceRebuild: Boolean = false
    ): DocumentExtractionStructure {
        val docPages = pages.filter { it.pdfFileId == pdfFile.id }.sortedBy { it.pageNumber }
        val existingBlocks = if (!forceRebuild) dao.getBlocksForDocument(pdfFile.id) else emptyList()
        val existingChunks = if (!forceRebuild) dao.getSemanticChunksForDocument(pdfFile.id) else emptyList()
        val checkpointsByPage = if (!forceRebuild) {
            dao.getPageCheckpointsForDocument(pdfFile.id).associateBy { it.pageNumber }
        } else {
            emptyMap()
        }

        val currentPageHashByNum = docPages.associate { p ->
            p.pageNumber to effectivePageHash(p)
        }

        // Determine if any page changed since the existing blocks/checkpoints were built
        val existingBlocksByPage = existingBlocks.groupBy { it.pageNumber }
        val totalExpectedPages = maxOf(pdfFile.pageCount, docPages.maxOfOrNull { it.pageNumber } ?: 0)
        val changedPageNums = mutableSetOf<Int>()
        if (forceRebuild || existingBlocks.isEmpty()) {
            changedPageNums.addAll(1..totalExpectedPages)
        } else {
            for (pNum in 1..totalExpectedPages) {
                val page = docPages.firstOrNull { it.pageNumber == pNum }
                val prevBlocks = existingBlocksByPage[pNum].orEmpty()
                val cp = checkpointsByPage[pNum]
                val curHash = currentPageHashByNum[pNum].orEmpty()
                val prevWasOcrPending = prevBlocks.any { it.extractionStatus != BlockExtractionStatus.COMPLETED }
                val nowNeedsOcr = page == null || DocumentStructureExtractor.pageNeedsVisionOcr(page)
                val hashChanged = cp != null && cp.outputHash.isNotBlank() && curHash.isNotBlank() && cp.outputHash != curHash
                val contentLengthDrifted = page != null && !nowNeedsOcr && prevBlocks.isNotEmpty() &&
                    !prevWasOcrPending &&
                    kotlin.math.abs(prevBlocks.sumOf { it.content.length } - page.extractedText.trim().length) > 120
                if (prevBlocks.isEmpty() || (prevWasOcrPending && !nowNeedsOcr) || hashChanged || contentLengthDrifted) {
                    changedPageNums += pNum
                }
            }
        }

        if (!forceRebuild && changedPageNums.isEmpty() && existingBlocks.isNotEmpty() && existingChunks.isNotEmpty()) {
            val totalBatches = existingChunks.maxOfOrNull { it.batchIndex }?.plus(1) ?: 0
            val indexedIds = existingBlocks.filter { it.isIndexed }.map { it.blockId }.toSet()
            val coverage = DocumentStructureExtractor.computeCoverage(
                pdfFile = pdfFile,
                pages = docPages,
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
            pages = docPages
        )

        // Preserve `isIndexed` for blocks on unchanged pages and `isAnalyzed` for chunks whose pages are all unchanged & indexed
        val preservedIndexedBlockIds = if (!forceRebuild) {
            existingBlocks
                .filter { it.isIndexed && it.pageNumber !in changedPageNums }
                .map { it.blockId }
                .toSet()
        } else {
            emptySet()
        }
        val indexedUnchangedPages = if (!forceRebuild) {
            checkpointsByPage.values
                .filter { cp ->
                    cp.pageNumber !in changedPageNums &&
                        cp.stage == PageProcessingStage.KNOWLEDGE_INDEXED &&
                        cp.processingVersion == ProcessingPipelineVersion.CURRENT &&
                        cp.indexedContentHash.isNotBlank() &&
                        cp.indexedContentHash == currentPageHashByNum[cp.pageNumber]
                }
                .map { it.pageNumber }
                .toSet()
        } else {
            emptySet()
        }

        val finalBlocks = extracted.blocks.map { block ->
            val keepIndexed = block.blockId in preservedIndexedBlockIds ||
                (block.pageNumber in indexedUnchangedPages && block.extractionStatus == BlockExtractionStatus.COMPLETED)
            if (keepIndexed) block.copy(isIndexed = true) else block
        }
        val finalChunks = extracted.chunks.map { chunk ->
            val chunkPages = chunk.pageNumbers()
            val allPagesAlreadyIndexed = chunkPages.isNotEmpty() && chunkPages.all { it in indexedUnchangedPages }
            if (allPagesAlreadyIndexed) chunk.copy(isAnalyzed = true) else chunk
        }

        val finalCoverage = DocumentStructureExtractor.computeCoverage(
            pdfFile = pdfFile,
            pages = docPages,
            blocks = finalBlocks,
            chunks = finalChunks,
            indexedBlockIds = finalBlocks.filter { it.isIndexed }.map { it.blockId }.toSet()
        )
        dao.replaceDocumentStructureAtomically(
            documentId = pdfFile.id,
            blocks = finalBlocks,
            chunks = finalChunks,
            coverage = finalCoverage
        )
        return DocumentExtractionStructure(
            blocks = finalBlocks,
            chunks = finalChunks,
            totalBatches = extracted.totalBatches,
            initialCoverage = finalCoverage
        )
    }

    private fun effectivePageHash(page: PdfPageEntity): String {
        return page.pageHash.ifBlank {
            ContentHashUtil.computePageHash(
                pageNumber = page.pageNumber,
                extractedText = page.extractedText,
                headings = page.headings,
                hasDiagramOrImage = page.hasDiagramOrImage
            )
        }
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
        runCrossLinkSynthesis: Boolean = true,
        visualPage: (suspend (Int) -> com.example.data.ai.PdfPageSnapshot?)? = null,
        onProgress: (KnowledgeMapBuildProgress) -> Unit = {}
    ): KnowledgeMapBuildResult {
        val docPages = pages.filter { it.pdfFileId == pdfFile.id }.sortedBy { it.pageNumber }
        val docFingerprint = pdfFile.contentHash.ifBlank { pdfFile.id }
        val pageHashByNumber = docPages.associate { it.pageNumber to effectivePageHash(it) }
        val materialHash = ContentHashUtil.computeMaterialHash(
            files = listOf(pdfFile),
            pages = docPages,
            scopeFileId = pdfFile.id
        ).ifBlank { "${pdfFile.id}:${pdfFile.pageCount}:${docPages.size}" }

        val existingMap = dao.getKnowledgeMapForDocument(pdfFile.id)
        val existingTopics = existingMap?.let { dao.getTopicsForMap(it.mapId) }.orEmpty()
            .filterNot { it.topicId.startsWith("local-index:") }
        val existingJob = dao.getProcessingJob(pdfFile.id)
        val checkpointsByPage = dao.getPageCheckpointsForDocument(pdfFile.id)
            .associateBy { it.pageNumber }
            .toMutableMap()

        // Smart cache hit: document already fully analyzed for this exact content hash & pipeline version!
        val allExtractablePagesCheckpointed = docPages
            .filter { !DocumentStructureExtractor.pageNeedsVisionOcr(it) }
            .let { extractable ->
                extractable.isNotEmpty() && extractable.all { p ->
                    val cp = checkpointsByPage[p.pageNumber]
                    cp != null &&
                        cp.stage == PageProcessingStage.KNOWLEDGE_INDEXED &&
                        cp.processingVersion == ProcessingPipelineVersion.CURRENT &&
                        cp.indexedContentHash == pageHashByNumber[p.pageNumber]
                }
            }

        if (!forceRebuild &&
            existingMap != null &&
            existingMap.materialHash == materialHash &&
            existingMap.status == "COMPLETED" &&
            existingTopics.isNotEmpty() &&
            (existingJob == null || existingJob.processingVersion == ProcessingPipelineVersion.CURRENT || allExtractablePagesCheckpointed)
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
        val canIncrementalPageMerge = !forceRebuild &&
            !canExactResume &&
            existingMap != null &&
            existingTopics.isNotEmpty()
        val preserveExistingTopics = canExactResume || canIncrementalPageMerge

        // Incremental structure update: preserves isIndexed & isAnalyzed for unchanged pages!
        val structure = ensureExtractedStructure(
            pdfFile = pdfFile,
            pages = docPages,
            forceRebuild = forceRebuild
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
            dao.upsertProcessingJob(
                DocumentProcessingJobEntity(
                    documentId = pdfFile.id,
                    subjectId = pdfFile.subjectId,
                    documentName = pdfFile.displayName,
                    documentFingerprint = docFingerprint,
                    processingVersion = ProcessingPipelineVersion.CURRENT,
                    currentStage = PageProcessingStage.OCR_REQUIRED,
                    status = "PARTIAL",
                    totalPages = structure.initialCoverage.totalPages,
                    completedPages = 0,
                    ocrRequiredPages = pendingOcr,
                    ocrCompletedPages = structure.initialCoverage.ocrCompletedPages,
                    failedPages = structure.initialCoverage.failedPages,
                    crossLinksTopicsHash = existingJob?.crossLinksTopicsHash.orEmpty(),
                    lastError = errDetail.take(300),
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            return KnowledgeMapBuildResult(emptyMap, preservedTopics, structure.initialCoverage)
        }

        val startBatchIndex = if (canExactResume) existingMap.lastCompletedBatchIndex + 1 else 0
        if (!preserveExistingTopics) {
            dao.deleteTopicsForMap(mapId)
            if (forceRebuild) {
                // Reset KNOWLEDGE_INDEXED markers while preserving OCR cache
                val resetCheckpoints = checkpointsByPage.values.map { cp ->
                    cp.copy(
                        indexedContentHash = "",
                        stage = if (cp.stage == PageProcessingStage.KNOWLEDGE_INDEXED) PageProcessingStage.EXTRACTION_VERIFIED else cp.stage,
                        updatedAtMillis = System.currentTimeMillis()
                    )
                }
                if (resetCheckpoints.isNotEmpty()) {
                    dao.upsertPageCheckpoints(resetCheckpoints)
                    resetCheckpoints.forEach { checkpointsByPage[it.pageNumber] = it }
                }
            }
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
            overview = if (preserveExistingTopics) existingMap.overview else "",
            totalTopics = if (preserveExistingTopics) existingTopics.size else 0,
            updatedAtMillis = System.currentTimeMillis()
        )
        dao.upsertKnowledgeMap(workingMap)
        dao.upsertProcessingJob(
            DocumentProcessingJobEntity(
                documentId = pdfFile.id,
                subjectId = pdfFile.subjectId,
                documentName = pdfFile.displayName,
                documentFingerprint = docFingerprint,
                processingVersion = ProcessingPipelineVersion.CURRENT,
                currentStage = PageProcessingStage.KNOWLEDGE_INDEXED,
                status = "RUNNING",
                totalPages = structure.initialCoverage.totalPages,
                completedPages = checkpointsByPage.values.count { it.stage == PageProcessingStage.KNOWLEDGE_INDEXED },
                ocrRequiredPages = structure.initialCoverage.ocrPendingPages,
                ocrCompletedPages = structure.initialCoverage.ocrCompletedPages,
                failedPages = structure.initialCoverage.failedPages,
                crossLinksTopicsHash = if (forceRebuild) "" else existingJob?.crossLinksTopicsHash.orEmpty(),
                lastError = "",
                updatedAtMillis = System.currentTimeMillis()
            )
        )

        val workingTopics = if (preserveExistingTopics) existingTopics.toMutableList() else mutableListOf()
        val batchSummaries = mutableListOf<String>()
        val validBlockIds = structure.blocks.map { it.blockId }.toSet()
        val compactToFullBlockId = structure.blocks.associate { b ->
            DocumentStructureExtractor.formatCompactBlockId(b.pageNumber, b.readingOrder) to b.blockId
        }
        var newlyAnalyzedBatches = 0

        // Step 2: Process each semantic batch sequentially with deterministic checkpoint skip & auto half-split
        for ((batchIndex, batchChunks) in chunksByBatch) {
            currentCoroutineContext().ensureActive()

            val batchPages = batchChunks.flatMap { it.pageNumbers() }.distinct().sorted()
            val batchBlockIds = batchChunks.flatMap { DocumentStructureExtractor.parseJsonStringList(it.blockIdsJson) }.distinct()

            // Deterministic checkpoint skip: NEVER relies solely on Gemini's pageNumbersJson!
            val allPagesDeterministicallyIndexed = !forceRebuild && batchPages.isNotEmpty() && batchPages.all { pNum ->
                val cp = checkpointsByPage[pNum]
                val expectedHash = pageHashByNumber[pNum].orEmpty()
                cp != null &&
                    cp.stage == PageProcessingStage.KNOWLEDGE_INDEXED &&
                    cp.processingVersion == ProcessingPipelineVersion.CURRENT &&
                    cp.indexedContentHash.isNotBlank() &&
                    cp.indexedContentHash == expectedHash
            }
            val exactResumeCompleted = canExactResume && batchIndex < startBatchIndex

            if (exactResumeCompleted || allPagesDeterministicallyIndexed || (!forceRebuild && batchChunks.all { it.isAnalyzed })) {
                dao.markBatchChunksAnalyzed(pdfFile.id, batchIndex)
                batchBlockIds.chunked(400).forEach { slice -> dao.markBlocksIndexed(slice) }
                workingMap = workingMap.copy(
                    completedBatches = maxOf(workingMap.completedBatches, (batchIndex + 1).coerceAtMost(totalBatches)),
                    lastCompletedBatchIndex = maxOf(workingMap.lastCompletedBatchIndex, batchIndex),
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

            val existingMainTitles = workingTopics
                .filter { it.level == 0 }
                .map { it.title }
                .distinct()

            val batchSliceResult = try {
                analyzeBatchSliceWithAutoSplit(
                    pdfFile = pdfFile,
                    docFingerprint = docFingerprint,
                    batchIndex = batchIndex,
                    totalBatches = totalBatches,
                    sliceChunks = batchChunks,
                    visualPage = visualPage,
                    diagramPages = docPages.filter { it.hasDiagramOrImage }.map { it.pageNumber }.toSet(),
                    existingMainTitles = existingMainTitles,
                    language = language,
                    userSelectedModel = userSelectedModel,
                    validBlockIds = validBlockIds,
                    compactToFullBlockId = compactToFullBlockId
                )
            } catch (e: CancellationException) {
                val pausedMap = workingMap.copy(
                    status = "PARTIAL",
                    lastError = "Paused at batch ${batchIndex + 1}/$totalBatches",
                    updatedAtMillis = System.currentTimeMillis()
                )
                dao.upsertKnowledgeMap(pausedMap)
                throw e
            } catch (e: Exception) {
                if (com.example.core.StudyErrorFormatter.isAuthOrAppCheckError(e)) {
                    // Keep successful cloud batches. Do not advance a single cloud checkpoint for local rows.
                    val pendingIds = chunksByBatch.filterKeys { it >= batchIndex }.values.flatten()
                        .filterNot { it.isAnalyzed }
                        .flatMap { DocumentStructureExtractor.parseJsonStringList(it.blockIdsJson) }.toSet()
                    val outline = DocumentStructureExtractor.localPageIndex(
                        mapId, structure.blocks.filter { it.blockId in pendingIds },
                        (workingTopics.maxOfOrNull { it.orderIndex } ?: -1) + 1
                    )
                    if (outline.isNotEmpty() || workingTopics.isNotEmpty()) {
                        val message = if (language == AppLanguage.AR)
                            "فهرس محلي متاح. استأنف لإكمال التحليل السحابي."
                        else "Local index available. Resume to complete cloud analysis."
                        val partial = workingMap.copy(status = "PARTIAL", lastError = message,
                            totalTopics = workingTopics.size + outline.size, updatedAtMillis = System.currentTimeMillis())
                        dao.replaceLocalIndex(partial, outline)
                        dao.getProcessingJob(pdfFile.id)?.let { job ->
                            dao.upsertProcessingJob(job.copy(status = "PARTIAL", lastError = message,
                                completedPages = checkpointsByPage.values.count { it.stage == PageProcessingStage.KNOWLEDGE_INDEXED },
                                updatedAtMillis = System.currentTimeMillis()))
                        }
                        val coverage = recomputeAndSaveCoverage(pdfFile, docPages, workingTopics)
                        return KnowledgeMapBuildResult(partial, workingTopics + outline, coverage, localIndexOnly = true)
                    }
                }
                val failMsg = e.localizedMessage ?: "Batch ${batchIndex + 1} failed"
                workingMap = workingMap.copy(
                    status = if (workingMap.completedBatches > 0) "PARTIAL" else "FAILED",
                    lastError = failMsg.take(400),
                    totalTopics = workingTopics.size,
                    updatedAtMillis = System.currentTimeMillis()
                )
                dao.upsertKnowledgeMap(workingMap)
                dao.upsertProcessingJob(
                    DocumentProcessingJobEntity(
                        documentId = pdfFile.id,
                        subjectId = pdfFile.subjectId,
                        documentName = pdfFile.displayName,
                        documentFingerprint = docFingerprint,
                        processingVersion = ProcessingPipelineVersion.CURRENT,
                        currentStage = PageProcessingStage.FAILED,
                        status = if (workingMap.completedBatches > 0) "PARTIAL" else "FAILED",
                        totalPages = structure.initialCoverage.totalPages,
                        completedPages = checkpointsByPage.values.count { it.stage == PageProcessingStage.KNOWLEDGE_INDEXED },
                        ocrRequiredPages = structure.initialCoverage.ocrPendingPages,
                        ocrCompletedPages = structure.initialCoverage.ocrCompletedPages,
                        failedPages = structure.initialCoverage.failedPages,
                        crossLinksTopicsHash = existingJob?.crossLinksTopicsHash.orEmpty(),
                        lastError = failMsg.take(300),
                        updatedAtMillis = System.currentTimeMillis()
                    )
                )
                recomputeAndSaveCoverage(pdfFile, docPages, workingTopics)
                throw IllegalStateException(
                    "Batch ${batchIndex + 1}/$totalBatches failed ($failMsg). Progress saved through batch ${workingMap.completedBatches}; tap Resume to continue.",
                    e
                )
            }

            newlyAnalyzedBatches++
            batchSummaries.addAll(batchSliceResult.first)
            val parsedDrafts = batchSliceResult.second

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

            // Record deterministic per-page KNOWLEDGE_INDEXED checkpoints keyed strictly by (documentId, pageNumber)
            val nowMs = System.currentTimeMillis()
            val updatedPageCheckpoints = batchPages.map { pNum ->
                val prev = checkpointsByPage[pNum]
                val pHash = pageHashByNumber[pNum].orEmpty()
                val modelId = DocumentIntelligenceModelConfig.batchIndexingModel(
                    userSelectedModel,
                    denseBatch = batchChunks.any { it.hasTable || it.hasEquation }
                ).modelId
                (prev ?: PageProcessingCheckpointEntity(
                    checkpointId = "${pdfFile.id}::p$pNum",
                    documentId = pdfFile.id,
                    subjectId = pdfFile.subjectId,
                    pageNumber = pNum
                )).copy(
                    stage = PageProcessingStage.KNOWLEDGE_INDEXED,
                    processingVersion = ProcessingPipelineVersion.CURRENT,
                    outputHash = pHash,
                    indexedContentHash = pHash,
                    modelUsed = modelId,
                    status = "COMPLETED",
                    processCount = (prev?.processCount ?: 0) + 1,
                    lastReprocessReason = if (prev != null && prev.stage == PageProcessingStage.KNOWLEDGE_INDEXED) {
                        if (forceRebuild) "manual_force_rebuild" else "content_hash_changed"
                    } else prev?.lastReprocessReason.orEmpty(),
                    lastError = "",
                    updatedAtMillis = nowMs
                )
            }
            if (updatedPageCheckpoints.isNotEmpty()) {
                dao.upsertPageCheckpoints(updatedPageCheckpoints)
                updatedPageCheckpoints.forEach { checkpointsByPage[it.pageNumber] = it }
            }

            workingMap = workingMap.copy(
                completedBatches = batchIndex + 1,
                lastCompletedBatchIndex = batchIndex,
                totalTopics = workingTopics.size,
                lastError = "",
                updatedAtMillis = nowMs
            )
            dao.upsertKnowledgeMap(workingMap)
            recomputeAndSaveCoverage(pdfFile, docPages, workingTopics)
        }

        // Step 3: Cross-batch relationship linking & single final document overview synthesis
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

        val topicsHash = TokenEstimator.shortSha256(
            linkedTopics.sortedBy { it.normalizedTitle }
                .joinToString("|") { "${it.normalizedTitle}:${it.pageNumbersJson}" }
        )
        var resolvedCrossLinksHash = existingJob?.crossLinksTopicsHash.orEmpty()

        val shouldRunSynthesis = runCrossLinkSynthesis &&
            linkedTopics.size >= 2 &&
            (forceRebuild || resolvedCrossLinksHash != topicsHash || finalOverview.isBlank()) &&
            (newlyAnalyzedBatches > 0 || finalOverview.isBlank() || resolvedCrossLinksHash != topicsHash)

        if (shouldRunSynthesis) {
            runCatching {
                val outlineDigest = linkedTopics.take(90).joinToString("\n") { t ->
                    val indent = "  ".repeat(t.level.coerceIn(0, 2))
                    val pagesList = DocumentStructureExtractor.parseJsonIntList(t.pageNumbersJson)
                    "$indent- [${t.nodeType}] ${t.title} (pages: ${pagesList.joinToString(",")}) — ${t.summary.take(140)}"
                }
                val synthJson = crossLinkSynthesizerOverride?.invoke(outlineDigest)
                    ?: aiService.synthesizeKnowledgeMapCrossLinks(
                        documentName = pdfFile.displayName,
                        topicOutlineDigest = outlineDigest,
                        language = language,
                        userSelectedModel = userSelectedModel,
                        auditContext = AiCallAuditContext(
                            documentId = pdfFile.id,
                            documentFingerprint = docFingerprint,
                            stage = "KNOWLEDGE_MAP_SYNTHESIS",
                            pageNumbersCsv = "1-${pdfFile.pageCount}"
                        )
                    )
                val (synthOverview, extraLinks) = parseCrossLinksJson(synthJson)
                if (synthOverview.isNotBlank()) finalOverview = synthOverview.take(2_500)
                if (extraLinks.isNotEmpty()) {
                    applySynthesizedCrossLinks(linkedTopics, extraLinks)
                }
                resolvedCrossLinksHash = topicsHash
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(DOC_INTEL_TAG, "Cross-link synthesis skipped safely: ${err.message}")
            }
        }

        dao.upsertTopics(linkedTopics)
        val finalCoverage = recomputeAndSaveCoverage(pdfFile, docPages, linkedTopics)

        // Deterministic scientific quality validation (non-destructive)
        val currentBlocks = dao.getBlocksForDocument(pdfFile.id)
        val currentChunks = dao.getSemanticChunksForDocument(pdfFile.id)
        val qualityReport = KnowledgeMapQualityValidator.validate(
            pages = docPages,
            blocks = currentBlocks,
            chunks = currentChunks,
            topics = linkedTopics
        )
        if (!qualityReport.isValid) {
            Log.i(DOC_INTEL_TAG, "KnowledgeMapQualityValidator notices for ${pdfFile.displayName}: ${qualityReport.warnings.joinToString("; ")}")
        }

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
        dao.replaceLocalIndex(completedMap, emptyList())
        dao.upsertProcessingJob(
            DocumentProcessingJobEntity(
                documentId = pdfFile.id,
                subjectId = pdfFile.subjectId,
                documentName = pdfFile.displayName,
                documentFingerprint = docFingerprint,
                processingVersion = ProcessingPipelineVersion.CURRENT,
                currentStage = PageProcessingStage.KNOWLEDGE_INDEXED,
                status = finalStatus,
                totalPages = finalCoverage.totalPages,
                completedPages = checkpointsByPage.values.count { it.stage == PageProcessingStage.KNOWLEDGE_INDEXED },
                ocrRequiredPages = finalCoverage.ocrPendingPages,
                ocrCompletedPages = finalCoverage.ocrCompletedPages,
                failedPages = finalCoverage.failedPages,
                needsReviewPages = checkpointsByPage.values.count { it.status == "NEEDS_REVIEW" },
                crossLinksTopicsHash = resolvedCrossLinksHash,
                lastError = "",
                updatedAtMillis = System.currentTimeMillis()
            )
        )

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

    /**
     * Non-destructive, idempotent, atomic incremental Knowledge Base update for specific pages
     * (e.g., current page, custom range `36-38`, or previously missing/failed pages).
     *
     * Guarantees:
     * 1. NEVER deletes or rebuilds existing Knowledge Base topics, blocks, or checkpoints for other pages.
     * 2. Skips already-indexed up-to-date pages with ZERO AI calls unless [forceReprocess] is true.
     * 3. Extracts blocks/tables/equations/concepts strictly for the requested pages and merges into
     *    matching existing [KnowledgeTopicEntity] nodes via [mergeDraftsIntoTopics] without duplicates.
     * 4. Commits blocks, chunks, merged topics, checkpoints, and coverage atomically per chunk via Room
     *    `@Transaction`; failures leave all existing KB data and already-committed pages intact.
     */
    suspend fun addPagesIncrementallyToKnowledgeBase(
        pdfFile: PdfFileEntity,
        pages: List<PdfPageEntity>,
        requestedPageNumbers: List<Int>,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        forceReprocess: Boolean = false,
        onProgress: (KnowledgeMapBuildProgress) -> Unit = {}
    ): IncrementalKbAdditionResult {
        val docPages = pages.filter { it.pdfFileId == pdfFile.id }.sortedBy { it.pageNumber }
        val maxPage = maxOf(pdfFile.pageCount, docPages.maxOfOrNull { it.pageNumber } ?: 0).coerceAtLeast(1)
        val cleanRequested = requestedPageNumbers
            .filter { it in 1..maxPage }
            .distinct()
            .sorted()

        val mapId = "kmap_${pdfFile.id}"
        val docFingerprint = pdfFile.contentHash.ifBlank { pdfFile.id }
        val materialHash = ContentHashUtil.computeMaterialHash(
            files = listOf(pdfFile),
            pages = docPages,
            scopeFileId = pdfFile.id
        ).ifBlank { "${pdfFile.id}:${pdfFile.pageCount}:${docPages.size}" }
        val existingMap = dao.getKnowledgeMapForDocument(pdfFile.id)
        val existingTopics = if (existingMap != null) dao.getTopicsForMap(existingMap.mapId) else emptyList()
        val topicsBefore = existingTopics.size
        val checkpointsByPage = dao.getPageCheckpointsForDocument(pdfFile.id)
            .associateBy { it.pageNumber }
            .toMutableMap()
        val pageByNumber = docPages.associateBy { it.pageNumber }

        if (cleanRequested.isEmpty()) {
            val coverage = recomputeAndSaveCoverage(pdfFile, docPages, existingTopics)
            val map = existingMap ?: KnowledgeMapEntity(
                mapId = mapId,
                subjectId = pdfFile.subjectId,
                documentId = pdfFile.id,
                documentName = pdfFile.displayName,
                materialHash = materialHash,
                status = if (coverage.ocrPendingPages > 0 || coverage.failedPages > 0) "PARTIAL" else "COMPLETED",
                totalTopics = existingTopics.size,
                updatedAtMillis = System.currentTimeMillis()
            )
            return IncrementalKbAdditionResult(
                addedPages = emptyList(),
                skippedAlreadyIndexedPages = emptyList(),
                failedPages = emptyList(),
                topicsBefore = topicsBefore,
                topicsAfter = existingTopics.size,
                updatedMap = map,
                updatedCoverage = coverage,
                updatedTopics = existingTopics
            )
        }

        val skippedPages = mutableListOf<Int>()
        val pagesToProcess = mutableListOf<Int>()
        for (pNum in cleanRequested) {
            val pageEntity = pageByNumber[pNum]
            val currentHash = pageEntity?.let { effectivePageHash(it) }.orEmpty()
            val cp = checkpointsByPage[pNum]
            val alreadyUpToDate = !forceReprocess &&
                cp != null &&
                cp.stage == PageProcessingStage.KNOWLEDGE_INDEXED &&
                cp.status == "COMPLETED" &&
                cp.processingVersion == ProcessingPipelineVersion.CURRENT &&
                cp.indexedContentHash.isNotBlank() &&
                cp.indexedContentHash == currentHash &&
                existingTopics.any { pNum in DocumentStructureExtractor.parseJsonIntList(it.pageNumbersJson) }
            if (alreadyUpToDate) {
                skippedPages += pNum
            } else {
                pagesToProcess += pNum
            }
        }

        if (pagesToProcess.isEmpty()) {
            val coverage = recomputeAndSaveCoverage(pdfFile, docPages, existingTopics)
            val map = existingMap ?: KnowledgeMapEntity(
                mapId = mapId,
                subjectId = pdfFile.subjectId,
                documentId = pdfFile.id,
                documentName = pdfFile.displayName,
                materialHash = materialHash,
                status = if (coverage.ocrPendingPages > 0 || coverage.failedPages > 0) "PARTIAL" else "COMPLETED",
                totalTopics = existingTopics.size,
                updatedAtMillis = System.currentTimeMillis()
            )
            return IncrementalKbAdditionResult(
                addedPages = emptyList(),
                skippedAlreadyIndexedPages = skippedPages,
                failedPages = emptyList(),
                topicsBefore = topicsBefore,
                topicsAfter = existingTopics.size,
                updatedMap = map,
                updatedCoverage = coverage,
                updatedTopics = existingTopics
            )
        }

        var workingMap = existingMap ?: KnowledgeMapEntity(
            mapId = mapId,
            subjectId = pdfFile.subjectId,
            documentId = pdfFile.id,
            documentName = pdfFile.displayName,
            materialHash = materialHash,
            status = "INDEXING",
            totalBatches = 1,
            completedBatches = 0,
            lastCompletedBatchIndex = -1,
            totalTopics = existingTopics.size,
            updatedAtMillis = System.currentTimeMillis()
        )
        val workingTopics = existingTopics.toMutableList()
        val addedPages = mutableListOf<Int>()
        val failedPages = mutableListOf<Int>()
        val errorByPage = linkedMapOf<Int, String>()

        // Process in small deterministic groups (max 4 pages per Gemini batch) so partial progress
        // commits atomically and can be resumed seamlessly if a later page fails or is cancelled.
        val pageGroups = pagesToProcess.chunked(4)
        val existingBlocksAll = dao.getBlocksForDocument(pdfFile.id)
        val existingChunksAll = dao.getSemanticChunksForDocument(pdfFile.id)
        val nextBatchIdxBase = (existingChunksAll.maxOfOrNull { it.batchIndex } ?: -1) + 1

        pageGroups.forEachIndexed { groupIdx, groupPages ->
            currentCoroutineContext().ensureActive()
            onProgress(
                KnowledgeMapBuildProgress(
                    documentId = pdfFile.id,
                    documentName = pdfFile.displayName,
                    currentBatch = groupIdx + 1,
                    totalBatches = pageGroups.size,
                    phaseLabel = if (language == AppLanguage.AR) {
                        "إضافة الصفحات (${groupPages.joinToString(", ")}) إلى قاعدة المعرفة..."
                    } else {
                        "Adding pages (${groupPages.joinToString(", ")}) to Knowledge Base..."
                    },
                    fraction = (groupIdx.toFloat() / pageGroups.size.coerceAtLeast(1).toFloat()).coerceIn(0.08f, 0.92f),
                    topicsDiscovered = workingTopics.size
                )
            )

            // Mark target pages IN_PROGRESS in checkpoints without touching any other page
            val startNowMs = System.currentTimeMillis()
            val inProgressCps = groupPages.map { pNum ->
                val prev = checkpointsByPage[pNum]
                (prev ?: PageProcessingCheckpointEntity(
                    checkpointId = "${pdfFile.id}::p$pNum",
                    documentId = pdfFile.id,
                    subjectId = pdfFile.subjectId,
                    pageNumber = pNum
                )).copy(
                    status = "IN_PROGRESS",
                    lastError = "",
                    updatedAtMillis = startNowMs
                )
            }
            dao.upsertPageCheckpoints(inProgressCps)
            inProgressCps.forEach { checkpointsByPage[it.pageNumber] = it }

            val groupPageEntities = groupPages.mapNotNull { pageByNumber[it] }
            val extractedSubset = DocumentStructureExtractor.extractStructureForDocument(
                pdfFile = pdfFile,
                pages = groupPageEntities
            )
            val newBlocks = extractedSubset.blocks
                .filter { it.pageNumber in groupPages }
                .map { block ->
                    if (block.extractionStatus == BlockExtractionStatus.COMPLETED) {
                        block.copy(isIndexed = true)
                    } else {
                        block
                    }
                }
            val newChunks = extractedSubset.chunks
                .filter { chunk -> chunk.pageNumbers().any { it in groupPages } }
                .mapIndexed { idx, chunk ->
                    chunk.copy(
                        chunkId = "${pdfFile.id}_inc_b${nextBatchIdxBase + groupIdx}_c$idx",
                        batchIndex = nextBatchIdxBase + groupIdx,
                        isAnalyzed = true
                    )
                }

            val groupResult = runCatching {
                val effectiveChunks = if (newChunks.isNotEmpty()) {
                    newChunks
                } else {
                    // Synthesize fallback chunk when a page has sparse text/captions so it is still tracked
                    groupPages.mapIndexed { idx, pNum ->
                        val rawText = pageByNumber[pNum]?.extractedText?.trim().orEmpty()
                            .ifBlank { "[Page $pNum visual/diagram page]" }
                        val trimmed = rawText.take(4000)
                        SemanticChunkEntity(
                            chunkId = "${pdfFile.id}_inc_b${nextBatchIdxBase + groupIdx}_fb$idx",
                            documentId = pdfFile.id,
                            subjectId = pdfFile.subjectId,
                            fileName = pdfFile.displayName,
                            chunkOrder = idx,
                            sectionId = "${pdfFile.id}_sec_p$pNum",
                            sectionTitle = "Page $pNum",
                            pageNumbersCsv = pNum.toString(),
                            blockIdsJson = DocumentStructureExtractor.encodeStringList(
                                newBlocks.filter { it.pageNumber == pNum }.map { it.blockId }
                            ),
                            content = trimmed,
                            normalizedText = trimmed.lowercase(),
                            hasTable = false,
                            hasEquation = false,
                            hasFigure = rawText.contains("figure", ignoreCase = true) || rawText.contains("شكل"),
                            batchIndex = nextBatchIdxBase + groupIdx,
                            isAnalyzed = true
                        )
                    }
                }
                val validBlockIds = newBlocks.map { it.blockId }.toSet()
                val compactToFullBlockId = newBlocks.associate { b ->
                    DocumentStructureExtractor.formatCompactBlockId(b.pageNumber, b.readingOrder) to b.blockId
                }
                analyzeBatchSliceWithAutoSplit(
                    pdfFile = pdfFile,
                    docFingerprint = docFingerprint,
                    batchIndex = nextBatchIdxBase + groupIdx,
                    totalBatches = nextBatchIdxBase + pageGroups.size,
                    sliceChunks = effectiveChunks,
                    existingMainTitles = workingTopics.filter { it.level == 0 }.map { it.title }.distinct(),
                    language = language,
                    userSelectedModel = userSelectedModel,
                    validBlockIds = validBlockIds,
                    compactToFullBlockId = compactToFullBlockId
                )
            }

            if (groupResult.isFailure) {
                val err = groupResult.exceptionOrNull()
                if (err is CancellationException) throw err
                val errMsg = err?.message.orEmpty().ifBlank { "Incremental indexing failed" }.take(280)
                val failMs = System.currentTimeMillis()
                val failedCps = groupPages.map { pNum ->
                    failedPages += pNum
                    errorByPage[pNum] = errMsg
                    val prev = checkpointsByPage[pNum]
                    (prev ?: PageProcessingCheckpointEntity(
                        checkpointId = "${pdfFile.id}::p$pNum",
                        documentId = pdfFile.id,
                        subjectId = pdfFile.subjectId,
                        pageNumber = pNum
                    )).copy(
                        status = "FAILED",
                        lastError = errMsg,
                        updatedAtMillis = failMs
                    )
                }
                dao.upsertPageCheckpoints(failedCps)
                failedCps.forEach { checkpointsByPage[it.pageNumber] = it }
                return@forEachIndexed
            }

            val parsedDrafts = groupResult.getOrThrow().second
            val merged = mergeDraftsIntoTopics(
                existing = workingTopics,
                drafts = parsedDrafts,
                mapId = workingMap.mapId,
                subjectId = pdfFile.subjectId,
                documentId = pdfFile.id
            )
            val linked = linkRelatedTopicsDeterministically(merged)
            workingTopics.clear()
            workingTopics.addAll(linked)

            val commitMs = System.currentTimeMillis()
            val committedCps = groupPages.map { pNum ->
                val pEntity = pageByNumber[pNum]
                val pHash = pEntity?.let { effectivePageHash(it) }.orEmpty()
                val needsReview = pEntity == null || DocumentStructureExtractor.pageNeedsVisionOcr(pEntity)
                val prev = checkpointsByPage[pNum]
                (prev ?: PageProcessingCheckpointEntity(
                    checkpointId = "${pdfFile.id}::p$pNum",
                    documentId = pdfFile.id,
                    subjectId = pdfFile.subjectId,
                    pageNumber = pNum
                )).copy(
                    stage = if (needsReview) PageProcessingStage.OCR_REQUIRED else PageProcessingStage.KNOWLEDGE_INDEXED,
                    processingVersion = ProcessingPipelineVersion.CURRENT,
                    outputHash = pHash,
                    indexedContentHash = pHash,
                    modelUsed = DocumentIntelligenceModelConfig.batchIndexingModel(
                        userSelectedModel,
                        denseBatch = newChunks.any { it.hasTable || it.hasEquation }
                    ).modelId,
                    status = if (needsReview) "NEEDS_REVIEW" else "COMPLETED",
                    processCount = (prev?.processCount ?: 0) + 1,
                    lastReprocessReason = "incremental_user_add",
                    lastError = "",
                    updatedAtMillis = commitMs
                )
            }

            val combinedBlocksForCoverage = existingBlocksAll
                .filter { it.pageNumber !in groupPages } + newBlocks
            val combinedChunksForCoverage = existingChunksAll + newChunks
            val indexedBlockIds = (
                workingTopics.flatMap { DocumentStructureExtractor.parseJsonStringList(it.blockIdsJson) } +
                    combinedBlocksForCoverage.filter { it.isIndexed }.map { it.blockId }
                ).toSet()
            val updatedCoverage = DocumentStructureExtractor.computeCoverage(
                pdfFile = pdfFile,
                pages = docPages,
                blocks = combinedBlocksForCoverage,
                chunks = combinedChunksForCoverage,
                indexedBlockIds = indexedBlockIds
            )
            val updatedStatus = if (updatedCoverage.ocrPendingPages > 0 || updatedCoverage.failedPages > 0 || failedPages.isNotEmpty()) {
                "PARTIAL"
            } else {
                "COMPLETED"
            }
            workingMap = workingMap.copy(
                status = updatedStatus,
                totalTopics = workingTopics.size,
                lastError = "",
                updatedAtMillis = commitMs
            )

            // SINGLE ATOMIC ROOM TRANSACTION — zero corruption if process crashes mid-way!
            dao.commitIncrementalPageKnowledgeAtomically(
                documentId = pdfFile.id,
                updatedPageNumbers = groupPages,
                newBlocksForPages = newBlocks,
                newChunksForPages = newChunks,
                mergedTopics = workingTopics,
                updatedMap = workingMap,
                updatedCheckpoints = committedCps,
                updatedCoverage = updatedCoverage
            )
            committedCps.forEach { checkpointsByPage[it.pageNumber] = it }
            addedPages.addAll(groupPages)
        }

        val finalCoverage = recomputeAndSaveCoverage(pdfFile, docPages, workingTopics)
        val finalMap = workingMap.copy(
            status = if (finalCoverage.ocrPendingPages > 0 || finalCoverage.failedPages > 0 || failedPages.isNotEmpty()) {
                "PARTIAL"
            } else {
                "COMPLETED"
            },
            totalTopics = workingTopics.size,
            updatedAtMillis = System.currentTimeMillis()
        )
        dao.upsertKnowledgeMap(finalMap)

        onProgress(
            KnowledgeMapBuildProgress(
                documentId = pdfFile.id,
                documentName = pdfFile.displayName,
                currentBatch = pageGroups.size,
                totalBatches = pageGroups.size,
                phaseLabel = if (language == AppLanguage.AR) {
                    "تمت إضافة ${addedPages.size} صفحة إلى قاعدة المعرفة بنجاح"
                } else {
                    "Added ${addedPages.size} page(s) to Knowledge Base"
                },
                fraction = 1f,
                topicsDiscovered = workingTopics.size
            )
        )

        return IncrementalKbAdditionResult(
            addedPages = addedPages.distinct().sorted(),
            skippedAlreadyIndexedPages = skippedPages.distinct().sorted(),
            failedPages = failedPages.distinct().sorted(),
            topicsBefore = topicsBefore,
            topicsAfter = workingTopics.size,
            updatedMap = finalMap,
            updatedCoverage = finalCoverage,
            updatedTopics = workingTopics.toList(),
            errorByPage = errorByPage
        )
    }

    /**
     * Executes Knowledge Map batch analysis on [sliceChunks].
     * If Gemini truncates output (`MAX_TOKENS`), automatically halves [sliceChunks] and analyzes
     * each smaller slice cleanly so zero topics/equations are lost without blind retries.
     */
    private suspend fun analyzeBatchSliceWithAutoSplit(
        pdfFile: PdfFileEntity,
        docFingerprint: String,
        batchIndex: Int,
        totalBatches: Int,
        sliceChunks: List<SemanticChunkEntity>,
        existingMainTitles: List<String>,
        language: AppLanguage,
        userSelectedModel: GeminiModelOption,
        validBlockIds: Set<String>,
        compactToFullBlockId: Map<String, String>,
        visualPage: (suspend (Int) -> com.example.data.ai.PdfPageSnapshot?)? = null,
        diagramPages: Set<Int> = emptySet()
    ): Pair<List<String>, List<BatchTopicDraft>> {
        val slicePages = sliceChunks.flatMap { it.pageNumbers() }.distinct().sorted()
        val sliceBlockIds = sliceChunks.flatMap { DocumentStructureExtractor.parseJsonStringList(it.blockIdsJson) }.distinct()
        val sliceChunkIds = sliceChunks.map { it.chunkId }
        val batchText = sliceChunks.joinToString("\n\n===\n\n") { chunk ->
            "### ${chunk.sectionTitle} | P:${chunk.pageNumbersCsv}\n${chunk.content}"
        }
        val denseBatch = sliceChunks.any { it.hasTable || it.hasEquation }

        // Render only the current slice, once across retries. Split larger visual batches.
        val visualNumbers = slicePages.filter { it in diagramPages }
        if (visualPage != null && visualNumbers.size > 3 && sliceChunks.size > 1) {
            val mid = sliceChunks.size / 2
            val left = analyzeBatchSliceWithAutoSplit(pdfFile, docFingerprint, batchIndex, totalBatches,
                sliceChunks.take(mid), existingMainTitles, language, userSelectedModel,
                validBlockIds, compactToFullBlockId, visualPage, diagramPages)
            val prior = (existingMainTitles + left.second.filter { it.level == 0 }.map { it.title }).distinct()
            val right = analyzeBatchSliceWithAutoSplit(pdfFile, docFingerprint, batchIndex, totalBatches,
                sliceChunks.drop(mid), prior, language, userSelectedModel,
                validBlockIds, compactToFullBlockId, visualPage, diagramPages)
            return (left.first + right.first) to (left.second + right.second)
        }
        val images = visualNumbers.take(3).mapNotNull { number ->
            currentCoroutineContext().ensureActive()
            try {
                visualPage?.invoke(number)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                Log.w(DOC_INTEL_TAG, "Could not render indexing preview on page $number", failure)
                null
            }
        }
        var rawBatchJson: String? = null
        var lastError: Exception? = null

        for (attempt in 0..DocumentIntelligenceModelConfig.MAX_BATCH_RETRIES) {
            currentCoroutineContext().ensureActive()
            try {
                rawBatchJson = batchAnalyzerOverride?.invoke(
                    batchIndex,
                    totalBatches,
                    batchText,
                    existingMainTitles,
                    denseBatch
                ) ?: aiService.analyzeKnowledgeMapBatch(
                    documentName = pdfFile.displayName,
                    batchIndex = batchIndex,
                    totalBatches = totalBatches,
                    batchContent = batchText,
                    existingMainTopicTitles = existingMainTitles,
                    language = language,
                    userSelectedModel = userSelectedModel,
                    denseBatch = denseBatch,
                    pageSnapshots = images,
                    auditContext = AiCallAuditContext(
                        documentId = pdfFile.id,
                        documentFingerprint = docFingerprint,
                        stage = "KNOWLEDGE_MAP_BATCH",
                        pageNumbersCsv = slicePages.joinToString(","),
                        batchIndex = batchIndex
                    )
                )
                lastError = null
                break
            } catch (e: CancellationException) {
                throw e
            } catch (trunc: MaxTokensTruncatedException) {
                if (sliceChunks.size >= 2) {
                    val mid = sliceChunks.size / 2
                    Log.w(DOC_INTEL_TAG, "Batch ${batchIndex + 1} hit MAX_TOKENS on ${sliceChunks.size} chunks; auto-splitting into $mid + ${sliceChunks.size - mid}")
                    val left = analyzeBatchSliceWithAutoSplit(
                        pdfFile, docFingerprint, batchIndex, totalBatches,
                        sliceChunks.subList(0, mid), existingMainTitles, language, userSelectedModel,
                        validBlockIds, compactToFullBlockId, visualPage, diagramPages
                    )
                    val updatedTitles = (existingMainTitles + left.second.filter { it.level == 0 }.map { it.title }).distinct()
                    val right = analyzeBatchSliceWithAutoSplit(
                        pdfFile, docFingerprint, batchIndex, totalBatches,
                        sliceChunks.subList(mid, sliceChunks.size), updatedTitles, language, userSelectedModel,
                        validBlockIds, compactToFullBlockId, visualPage, diagramPages
                    )
                    return (left.first + right.first) to (left.second + right.second)
                }
                lastError = trunc
                break
            } catch (e: Exception) {
                if (com.example.core.StudyErrorFormatter.isAuthOrAppCheckError(e)) throw e
                lastError = e
                Log.w(DOC_INTEL_TAG, "Batch ${batchIndex + 1}/$totalBatches attempt ${attempt + 1} failed", e)
                if (attempt < DocumentIntelligenceModelConfig.MAX_BATCH_RETRIES) {
                    delay(DocumentIntelligenceModelConfig.RETRY_BASE_DELAY_MS * (attempt + 1))
                }
            }
        }

        if (rawBatchJson == null) {
            throw lastError ?: IllegalStateException("Batch ${batchIndex + 1} returned null response")
        }

        val (summary, drafts) = parseBatchTopicsJson(
            rawJson = rawBatchJson,
            validBlockIds = validBlockIds,
            compactToFullBlockId = compactToFullBlockId,
            fallbackBlockIds = sliceBlockIds,
            fallbackChunkIds = sliceChunkIds,
            fallbackPages = slicePages
        )
        return listOfNotNull(summary.takeIf { it.isNotBlank() }) to drafts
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
            compactToFullBlockId: Map<String, String> = emptyMap(),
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
            val summary = com.example.domain.text.EducationalTextFormatter.sanitizeStudentText(
                root.optString("batchSummary").trim()
            )
            val arr = root.optJSONArray("topics") ?: JSONArray()
            val drafts = mutableListOf<BatchTopicDraft>()

            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = com.example.domain.text.EducationalTextFormatter.sanitizeStudentText(
                    obj.optString("title").trim()
                )
                if (title.isBlank()) continue
                val parentTitle = com.example.domain.text.EducationalTextFormatter.sanitizeStudentText(
                    obj.optString("parentTitle").trim()
                )
                val level = obj.optInt("level", if (parentTitle.isBlank()) 0 else 1).coerceIn(0, 2)
                val nodeType = obj.optString("nodeType", if (level == 0) "MAIN_TOPIC" else if (level == 1) "SUBTOPIC" else "CONCEPT")
                    .trim().uppercase()

                val rawPages = readIntArray(obj.optJSONArray("pageNumbers"))
                val pages = if (rawPages.isNotEmpty()) rawPages else fallbackPages

                val rawBlocks = readRawStringArray(obj.optJSONArray("blockIds"))
                    .mapNotNull { ref ->
                        DocumentStructureExtractor.resolveBlockIdReference(ref, compactToFullBlockId, validBlockIds)
                    }
                    .distinct()
                val blocks = if (rawBlocks.isNotEmpty()) rawBlocks else fallbackBlockIds

                drafts += BatchTopicDraft(
                    title = title.take(180),
                    parentTitle = parentTitle.take(180),
                    level = level,
                    nodeType = nodeType,
                    summary = com.example.domain.text.EducationalTextFormatter.sanitizeStudentText(
                        obj.optString("summary").trim()
                    ).take(1_200),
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
            val overview = com.example.domain.text.EducationalTextFormatter.sanitizeStudentText(
                root.optString("documentOverview").trim()
            )
            val arr = root.optJSONArray("crossLinks") ?: return overview to emptyList()
            val links = mutableListOf<Triple<String, String, String>>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val src = com.example.domain.text.EducationalTextFormatter.sanitizeStudentText(
                    obj.optString("sourceTopic").trim()
                )
                val dst = com.example.domain.text.EducationalTextFormatter.sanitizeStudentText(
                    obj.optString("targetTopic").trim()
                )
                val rel = com.example.domain.text.EducationalTextFormatter.sanitizeStudentText(
                    obj.optString("relationship").trim()
                )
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

        private fun readRawStringArray(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            val out = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val s = arr.optString(i).trim()
                if (s.isNotEmpty()) out += s
            }
            return out.distinct()
        }

        private fun readStringArray(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            val out = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val s = com.example.domain.text.EducationalTextFormatter.sanitizeStudentText(
                    arr.optString(i).trim()
                )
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
