package com.example.domain.intelligence

import com.example.core.AppLanguage
import com.example.core.PerformanceMonitor
import com.example.data.local.KnowledgeTopicEntity
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.data.local.decodeStringListJson
import com.example.data.remote.StudyMode

/**
 * Explicit execution scope for Study Studio modes (`SUMMARY`, `DETAILED`, `EXPLAIN`, `SIMPLIFIED`, `EXAM_REVIEW`).
 * Eliminates ambiguity between whole-document processing and single/selected-topic processing.
 */
sealed interface DocumentStudyScope {
    val scopeKey: String
    val displayLabel: String

    data class EntireSubject(
        val subjectId: String,
        val subjectTitle: String
    ) : DocumentStudyScope {
        override val scopeKey: String = "SUBJECT::$subjectId"
        override val displayLabel: String = subjectTitle
    }

    data class EntireDocument(
        val documentId: String,
        val documentName: String
    ) : DocumentStudyScope {
        override val scopeKey: String = "DOC::$documentId"
        override val displayLabel: String = documentName
    }

    data class SingleTopic(
        val documentId: String,
        val documentName: String,
        val topicId: String,
        val topicTitle: String
    ) : DocumentStudyScope {
        override val scopeKey: String = "TOPIC::$documentId::$topicId"
        override val displayLabel: String = "$documentName — $topicTitle"
    }

    data class SelectedTopics(
        val documentId: String,
        val documentName: String,
        val topicIds: List<String>,
        val topicTitles: List<String>
    ) : DocumentStudyScope {
        override val scopeKey: String =
            "TOPICS::$documentId::${topicIds.sorted().joinToString(",")}"
        override val displayLabel: String =
            "$documentName (${topicTitles.size} topics)"
    }
}

object StudyBatchStatus {
    const val PENDING = "PENDING"
    const val IN_PROGRESS = "IN_PROGRESS"
    const val COMPLETED = "COMPLETED"
    const val FAILED = "FAILED"
}

object StudyLedgerStatus {
    const val PENDING = "PENDING"
    const val IN_PROGRESS = "IN_PROGRESS"
    const val PARTIAL = "PARTIAL"
    const val COMPLETED = "COMPLETED"
    const val FAILED = "FAILED"
}

data class StudyBatchUnit(
    val unitId: String,
    val orderIndex: Int,
    val title: String,
    val documentId: String,
    val documentName: String,
    val topicIds: List<String>,
    val pageNumbers: List<Int>,
    val chunkIds: List<String>,
    val sourceText: String = "",
    val estimatedTokens: Int,
    val status: String = StudyBatchStatus.PENDING,
    val generatedMarkdown: String = "",
    val errorMessage: String = ""
)

/**
 * Persistent coverage & resumability ledger for whole-PDF and topic-scoped study generation.
 * Tracks every page, topic, chunk, and processing batch so large PDFs never stop silently at
 * Topic 1 and interrupted runs resume strictly from pending/failed batches.
 */
data class DocumentStudyCoverageLedger(
    val ledgerKey: String,
    val subjectId: String,
    val modeKey: String,
    val scopeKey: String,
    val scopeLabel: String,
    val materialHash: String,
    val totalPdfPages: Int,
    val extractedPages: Int,
    val failedOrOcrPendingPages: List<Int>,
    val detectedTopicTitles: List<String>,
    val topicPageRanges: Map<String, List<Int>>,
    val totalChunks: Int,
    val processedChunkIds: List<String>,
    val units: List<StudyBatchUnit>,
    val finalStatus: String = StudyLedgerStatus.PENDING,
    val mergedMarkdown: String = "",
    val coverageWarnings: List<String> = emptyList(),
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    val completedUnitsCount: Int get() = units.count { it.status == StudyBatchStatus.COMPLETED }
    val failedUnitsCount: Int get() = units.count { it.status == StudyBatchStatus.FAILED }
    val pendingUnitsCount: Int get() = units.count {
        it.status == StudyBatchStatus.PENDING || it.status == StudyBatchStatus.IN_PROGRESS
    }
    val totalUnitsCount: Int get() = units.size
    val isFullyCompleted: Boolean
        get() = finalStatus == StudyLedgerStatus.COMPLETED &&
            units.isNotEmpty() &&
            units.all { it.status == StudyBatchStatus.COMPLETED && it.generatedMarkdown.isNotBlank() }

    val progressFraction: Float
        get() = if (units.isEmpty()) 0f else (completedUnitsCount.toFloat() / units.size.toFloat()).coerceIn(0f, 1f)

    /**
     * Persists compact pure-Kotlin RFC-8259 JSON without duplicating raw PDF `sourceText` payloads on disk.
     */
    fun toJsonString(): String = buildString {
        append('{')
        appendJsonField("ledgerKey", ledgerKey); append(',')
        appendJsonField("subjectId", subjectId); append(',')
        appendJsonField("modeKey", modeKey); append(',')
        appendJsonField("scopeKey", scopeKey); append(',')
        appendJsonField("scopeLabel", scopeLabel); append(',')
        appendJsonField("materialHash", materialHash); append(',')
        appendJsonInt("totalPdfPages", totalPdfPages); append(',')
        appendJsonInt("extractedPages", extractedPages); append(',')
        appendJsonIntList("failedOrOcrPendingPages", failedOrOcrPendingPages); append(',')
        appendJsonStringList("detectedTopicTitles", detectedTopicTitles); append(',')
        append("\"topicPageRanges\":{")
        topicPageRanges.entries.forEachIndexed { idx, (k, v) ->
            if (idx > 0) append(',')
            appendQuoted(k); append(':')
            append(v.joinToString(prefix = "[", postfix = "]"))
        }
        append("},")
        appendJsonInt("totalChunks", totalChunks); append(',')
        appendJsonStringList("processedChunkIds", processedChunkIds); append(',')
        append("\"units\":[")
        units.forEachIndexed { idx, u ->
            if (idx > 0) append(',')
            append('{')
            appendJsonField("unitId", u.unitId); append(',')
            appendJsonInt("orderIndex", u.orderIndex); append(',')
            appendJsonField("title", u.title); append(',')
            appendJsonField("documentId", u.documentId); append(',')
            appendJsonField("documentName", u.documentName); append(',')
            appendJsonStringList("topicIds", u.topicIds); append(',')
            appendJsonIntList("pageNumbers", u.pageNumbers); append(',')
            appendJsonStringList("chunkIds", u.chunkIds); append(',')
            appendJsonInt("estimatedTokens", u.estimatedTokens); append(',')
            appendJsonField("status", u.status); append(',')
            appendJsonField("generatedMarkdown", u.generatedMarkdown); append(',')
            appendJsonField("errorMessage", u.errorMessage)
            append('}')
        }
        append("],")
        appendJsonField("finalStatus", finalStatus); append(',')
        appendJsonField("mergedMarkdown", mergedMarkdown); append(',')
        appendJsonStringList("coverageWarnings", coverageWarnings); append(',')
        append("\"updatedAtMillis\":"); append(updatedAtMillis)
        append('}')
    }

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun fromJsonString(
            raw: String,
            sourceTextLookup: Map<String, String> = emptyMap()
        ): DocumentStudyCoverageLedger? = runCatching {
            val root = PureJsonParser(raw).parseValue() as? Map<String, Any?> ?: return@runCatching null
            val rangesRaw = root["topicPageRanges"] as? Map<String, Any?> ?: emptyMap()
            val rangesMap = linkedMapOf<String, List<Int>>()
            rangesRaw.forEach { (k, v) ->
                rangesMap[k] = (v as? List<Any?>).orEmpty().mapNotNull { (it as? Number)?.toInt() }
            }
            val unitsRaw = (root["units"] as? List<Any?>).orEmpty()
            val parsedUnits = unitsRaw.mapNotNull { item ->
                val u = item as? Map<String, Any?> ?: return@mapNotNull null
                val uid = u["unitId"] as? String ?: ""
                StudyBatchUnit(
                    unitId = uid,
                    orderIndex = (u["orderIndex"] as? Number)?.toInt() ?: 0,
                    title = u["title"] as? String ?: "",
                    documentId = u["documentId"] as? String ?: "",
                    documentName = u["documentName"] as? String ?: "",
                    topicIds = (u["topicIds"] as? List<Any?>).orEmpty().mapNotNull { it as? String },
                    pageNumbers = (u["pageNumbers"] as? List<Any?>).orEmpty().mapNotNull { (it as? Number)?.toInt() },
                    chunkIds = (u["chunkIds"] as? List<Any?>).orEmpty().mapNotNull { it as? String },
                    sourceText = sourceTextLookup[uid].orEmpty(),
                    estimatedTokens = (u["estimatedTokens"] as? Number)?.toInt() ?: 0,
                    status = u["status"] as? String ?: StudyBatchStatus.PENDING,
                    generatedMarkdown = u["generatedMarkdown"] as? String ?: "",
                    errorMessage = u["errorMessage"] as? String ?: ""
                )
            }.sortedBy { it.orderIndex }

            DocumentStudyCoverageLedger(
                ledgerKey = root["ledgerKey"] as? String ?: "",
                subjectId = root["subjectId"] as? String ?: "",
                modeKey = root["modeKey"] as? String ?: "",
                scopeKey = root["scopeKey"] as? String ?: "",
                scopeLabel = root["scopeLabel"] as? String ?: "",
                materialHash = root["materialHash"] as? String ?: "",
                totalPdfPages = (root["totalPdfPages"] as? Number)?.toInt() ?: 0,
                extractedPages = (root["extractedPages"] as? Number)?.toInt() ?: 0,
                failedOrOcrPendingPages = (root["failedOrOcrPendingPages"] as? List<Any?>).orEmpty().mapNotNull { (it as? Number)?.toInt() },
                detectedTopicTitles = (root["detectedTopicTitles"] as? List<Any?>).orEmpty().mapNotNull { it as? String },
                topicPageRanges = rangesMap,
                totalChunks = (root["totalChunks"] as? Number)?.toInt() ?: 0,
                processedChunkIds = (root["processedChunkIds"] as? List<Any?>).orEmpty().mapNotNull { it as? String },
                units = parsedUnits,
                finalStatus = root["finalStatus"] as? String ?: StudyLedgerStatus.PENDING,
                mergedMarkdown = root["mergedMarkdown"] as? String ?: "",
                coverageWarnings = (root["coverageWarnings"] as? List<Any?>).orEmpty().mapNotNull { it as? String },
                updatedAtMillis = (root["updatedAtMillis"] as? Number)?.toLong() ?: 0L
            )
        }.getOrNull()
    }
}

data class WholeStudyProgressUpdate(
    val completedUnits: Int,
    val totalUnits: Int,
    val currentUnitTitle: String,
    val statusMessage: String
) {
    val fraction: Float
        get() = if (totalUnits <= 0) 0f else (completedUnits.toFloat() / totalUnits.toFloat()).coerceIn(0f, 1f)
}

/**
 * Deterministic, pure-Kotlin multi-stage study engine ensuring that document-level
 * Summary (`SUMMARY`), Detailed Study (`DETAILED`), and Normal Study (`EXPLAIN`, `SIMPLIFIED`, `EXAM_REVIEW`)
 * cover the ENTIRE PDF across ALL topics and pages in source order with persistent batch resumability.
 *
 * Key invariants:
 * - NEVER truncates a multi-topic PDF to a single `maxSourceChars` sample.
 * - NEVER stops after the first topic.
 * - Respects explicit scope boundaries (`EntireDocument` / `EntireSubject` vs `SingleTopic` vs `SelectedTopics`).
 * - Persists completed batch outputs immediately and resumes strictly from pending/failed units.
 * - Verifies unit & page coverage before marking `COMPLETED`.
 */
object WholeDocumentStudyEngine {

    const val LEDGER_CACHE_OPERATION_PREFIX = "WHOLE_STUDY_LEDGER::"

    fun supportsMultiStageWholeCoverage(mode: StudyMode): Boolean = when (mode) {
        StudyMode.SUMMARY,
        StudyMode.DETAILED,
        StudyMode.EXPLAIN,
        StudyMode.SIMPLIFIED,
        StudyMode.EXAM_REVIEW -> true
        else -> false
    }

    fun ledgerOperationType(mode: StudyMode): String = "$LEDGER_CACHE_OPERATION_PREFIX${mode.key}"

    fun buildLedgerKey(
        subjectId: String,
        mode: StudyMode,
        scope: DocumentStudyScope,
        language: AppLanguage
    ): String = "study_ledger:${subjectId}:${mode.key}:${scope.scopeKey}:${language.code}"

    /**
     * Discovers all ordered topic/section units within the requested [scope], guarantees every
     * extracted page/chunk inside that scope is assigned to a unit without silent omissions,
     * and splits oversized units into bounded token batches.
     */
    fun buildStudyPlan(
        subjectId: String,
        mode: StudyMode,
        scope: DocumentStudyScope,
        materialHash: String,
        language: AppLanguage,
        files: List<PdfFileEntity>,
        pages: List<PdfPageEntity>,
        chunks: List<PdfChunkEntity>,
        knowledgeTopics: List<KnowledgeTopicEntity>,
        maxCharsPerBatch: Int = defaultMaxCharsPerBatch(mode),
        maxPagesPerBatch: Int = defaultMaxPagesPerBatch(mode)
    ): DocumentStudyCoverageLedger {
        val scopedFiles = when (scope) {
            is DocumentStudyScope.EntireSubject -> files.sortedWith(compareBy({ it.sortOrder }, { it.addedAtMillis }))
            is DocumentStudyScope.EntireDocument -> files.filter { it.id == scope.documentId }
            is DocumentStudyScope.SingleTopic -> files.filter { it.id == scope.documentId }
            is DocumentStudyScope.SelectedTopics -> files.filter { it.id == scope.documentId }
        }
        val scopedFileIds = scopedFiles.map { it.id }.toSet()
        val scopedPages = pages.filter { it.pdfFileId in scopedFileIds }
            .sortedWith(compareBy({ scopedFiles.indexOfFirst { f -> f.id == it.pdfFileId } }, { it.pageNumber }))
        val scopedChunks = chunks.filter { it.pdfFileId in scopedFileIds }
            .sortedWith(compareBy({ scopedFiles.indexOfFirst { f -> f.id == it.pdfFileId } }, { it.pageNumber }, { it.chunkIndex }))

        val totalPdfPages = scopedFiles.sumOf { file ->
            val pagesCount = scopedPages.count { it.pdfFileId == file.id }
            maxOf(file.pageCount, pagesCount)
        }
        val extractedPageKeys = scopedPages.filter { it.extractedText.trim().length >= 16 }
            .map { "${it.pdfFileId}#${it.pageNumber}" }
            .toSet()
        val failedOrOcrPages = scopedPages
            .filter { it.extractedText.trim().length < 16 || (it.hasDiagramOrImage && !it.ocrProcessed && it.extractedText.trim().length < 48) }
            .map { it.pageNumber }
            .distinct()
            .sorted()

        val units = mutableListOf<StudyBatchUnit>()
        val detectedTopicTitles = mutableListOf<String>()
        val topicPageRanges = linkedMapOf<String, List<Int>>()

        for (file in scopedFiles) {
            val filePages = scopedPages.filter { it.pdfFileId == file.id }.sortedBy { it.pageNumber }
            val fileChunks = scopedChunks.filter { it.pdfFileId == file.id }
                .sortedWith(compareBy({ it.pageNumber }, { it.chunkIndex }))
            val fileTopics = knowledgeTopics.filter { it.documentId == file.id }

            val rawUnitsForFile = when (scope) {
                is DocumentStudyScope.SingleTopic -> buildScopedTopicUnits(
                    file = file,
                    filePages = filePages,
                    fileChunks = fileChunks,
                    fileTopics = fileTopics,
                    selectedTopicIds = listOf(scope.topicId),
                    maxCharsPerBatch = maxCharsPerBatch,
                    maxPagesPerBatch = maxPagesPerBatch
                )
                is DocumentStudyScope.SelectedTopics -> buildScopedTopicUnits(
                    file = file,
                    filePages = filePages,
                    fileChunks = fileChunks,
                    fileTopics = fileTopics,
                    selectedTopicIds = scope.topicIds,
                    maxCharsPerBatch = maxCharsPerBatch,
                    maxPagesPerBatch = maxPagesPerBatch
                )
                is DocumentStudyScope.EntireDocument,
                is DocumentStudyScope.EntireSubject -> buildWholeFileOrderedUnits(
                    file = file,
                    filePages = filePages,
                    fileChunks = fileChunks,
                    fileTopics = fileTopics,
                    maxCharsPerBatch = maxCharsPerBatch,
                    maxPagesPerBatch = maxPagesPerBatch,
                    language = language
                )
            }

            rawUnitsForFile.forEach { rawUnit ->
                val cleanTitle = rawUnit.title.ifBlank { file.displayName }
                if (cleanTitle !in detectedTopicTitles) {
                    detectedTopicTitles.add(cleanTitle)
                }
                topicPageRanges[cleanTitle] = (topicPageRanges[cleanTitle].orEmpty() + rawUnit.pageNumbers)
                    .distinct()
                    .sorted()
                units.add(
                    rawUnit.copy(
                        orderIndex = units.size,
                        unitId = "unit_${units.size + 1}_${file.id.take(10)}_${rawUnit.pageNumbers.firstOrNull() ?: 0}"
                    )
                )
            }
        }

        val warnings = mutableListOf<String>()
        if (failedOrOcrPages.isNotEmpty()) {
            warnings += if (language == AppLanguage.AR) {
                "تنبيه تغطية: الصفحات (${failedOrOcrPages.joinToString("، ")}) لا تحتوي على نص مستخرج كافٍ أو تحتاج إلى تحليل بصري OCR، ولن يتم اختلاق محتواها."
            } else {
                "Coverage notice: Pages (${failedOrOcrPages.joinToString(", ")}) lack extracted text or require OCR; their content will not be fabricated."
            }
        }

        val ledgerKey = buildLedgerKey(subjectId, mode, scope, language)
        return DocumentStudyCoverageLedger(
            ledgerKey = ledgerKey,
            subjectId = subjectId,
            modeKey = mode.key,
            scopeKey = scope.scopeKey,
            scopeLabel = scope.displayLabel,
            materialHash = materialHash,
            totalPdfPages = totalPdfPages,
            extractedPages = extractedPageKeys.size,
            failedOrOcrPendingPages = failedOrOcrPages,
            detectedTopicTitles = detectedTopicTitles,
            topicPageRanges = topicPageRanges,
            totalChunks = units.flatMap { it.chunkIds }.distinct().size.coerceAtLeast(scopedChunks.size),
            processedChunkIds = emptyList(),
            units = units,
            finalStatus = StudyLedgerStatus.PENDING,
            mergedMarkdown = "",
            coverageWarnings = warnings
        )
    }

    /**
     * Reconciles a freshly computed [freshPlan] with a previously persisted [persistedLedger]
     * so completed batches are reused untouched and only pending/failed batches are scheduled.
     */
    fun reconcileForResume(
        freshPlan: DocumentStudyCoverageLedger,
        persistedLedger: DocumentStudyCoverageLedger?,
        forceRefresh: Boolean
    ): DocumentStudyCoverageLedger {
        if (forceRefresh || persistedLedger == null) return freshPlan
        if (persistedLedger.materialHash != freshPlan.materialHash ||
            persistedLedger.scopeKey != freshPlan.scopeKey ||
            persistedLedger.modeKey != freshPlan.modeKey
        ) {
            return freshPlan
        }
        val persistedById = persistedLedger.units.associateBy { it.unitId }
        val mergedUnits = freshPlan.units.map { unit ->
            val old = persistedById[unit.unitId]
            if (old != null && old.status == StudyBatchStatus.COMPLETED && old.generatedMarkdown.isNotBlank()) {
                unit.copy(
                    status = StudyBatchStatus.COMPLETED,
                    generatedMarkdown = old.generatedMarkdown,
                    errorMessage = ""
                )
            } else {
                unit
            }
        }
        val processedChunks = mergedUnits
            .filter { it.status == StudyBatchStatus.COMPLETED }
            .flatMap { it.chunkIds }
            .distinct()
        val status = when {
            mergedUnits.isNotEmpty() && mergedUnits.all { it.status == StudyBatchStatus.COMPLETED } ->
                StudyLedgerStatus.COMPLETED
            mergedUnits.any { it.status == StudyBatchStatus.COMPLETED } ->
                StudyLedgerStatus.PARTIAL
            else -> StudyLedgerStatus.PENDING
        }
        return freshPlan.copy(
            units = mergedUnits,
            processedChunkIds = processedChunks,
            finalStatus = status,
            mergedMarkdown = if (status == StudyLedgerStatus.COMPLETED) persistedLedger.mergedMarkdown else ""
        )
    }

    /**
     * Executes all pending/failed batches in original document order, persisting after every batch
     * so any network/quota interruption can resume cleanly without repeating completed batches.
     */
    suspend fun executeOrResume(
        initialLedger: DocumentStudyCoverageLedger,
        mode: StudyMode,
        language: AppLanguage,
        onPersistLedger: suspend (DocumentStudyCoverageLedger) -> Unit,
        onProgress: (WholeStudyProgressUpdate) -> Unit,
        executeBatch: suspend (unit: StudyBatchUnit, unitIndex: Int, totalUnits: Int, priorHeadingsOutline: String) -> String,
        synthesizeIntegratedReview: (suspend (ledger: DocumentStudyCoverageLedger, orderedOutline: String) -> String)? = null,
        repairMissingPages: (suspend (unit: StudyBatchUnit, missingPages: List<Int>, missingSourceText: String, existingMarkdown: String) -> String)? = null
    ): DocumentStudyCoverageLedger {
        if (initialLedger.units.isEmpty()) {
            val failed = initialLedger.copy(
                finalStatus = StudyLedgerStatus.FAILED,
                updatedAtMillis = System.currentTimeMillis()
            )
            onPersistLedger(failed)
            return failed
        }

        // Fast path: already verified complete
        if (initialLedger.isFullyCompleted && initialLedger.mergedMarkdown.isNotBlank()) {
            return initialLedger
        }

        val workingUnits = initialLedger.units.toMutableList()
        var currentLedger = initialLedger.copy(
            finalStatus = StudyLedgerStatus.IN_PROGRESS,
            updatedAtMillis = System.currentTimeMillis()
        )
        onPersistLedger(currentLedger)

        for (index in workingUnits.indices) {
            val unit = workingUnits[index]
            if (unit.status == StudyBatchStatus.COMPLETED && unit.generatedMarkdown.isNotBlank()) {
                continue
            }

            val completedSoFar = workingUnits.count { it.status == StudyBatchStatus.COMPLETED }
            onProgress(
                WholeStudyProgressUpdate(
                    completedUnits = completedSoFar,
                    totalUnits = workingUnits.size,
                    currentUnitTitle = unit.title,
                    statusMessage = if (language == AppLanguage.AR) {
                        "معالجة الدفعة ${index + 1} من ${workingUnits.size}: ${unit.title}"
                    } else {
                        "Processing batch ${index + 1} of ${workingUnits.size}: ${unit.title}"
                    }
                )
            )

            workingUnits[index] = unit.copy(status = StudyBatchStatus.IN_PROGRESS, errorMessage = "")
            val priorOutline = workingUnits.take(index)
                .filter { it.status == StudyBatchStatus.COMPLETED }
                .joinToString("\n") { prev ->
                    "- ${prev.title} (p. ${formatPageRange(prev.pageNumbers)})"
                }

            val batchStartNs = System.nanoTime()
            try {
                var output = executeBatch(unit, index, workingUnits.size, priorOutline).trim()
                PerformanceMonitor.recordCategoryMs(
                    category = "study_batch_${mode.key}",
                    durationMs = (System.nanoTime() - batchStartNs) / 1_000_000L,
                    slowThresholdMs = 8_000L
                )
                if (output.isBlank()) {
                    throw IllegalStateException("Empty batch output for unit ${unit.unitId}")
                }

                // Immediate per-batch page-coverage verification: if the AI silently skipped any page inside
                // this batch, recover ONLY those missing pages right now and splice them in strict page order!
                if (repairMissingPages != null && unit.pageNumbers.size >= 2) {
                    val missingPages = detectMissingPagesInBatchOutput(unit, output)
                    if (missingPages.isNotEmpty()) {
                        val missingSource = extractSourceTextForPages(unit, missingPages)
                        if (missingSource.isNotBlank()) {
                            onProgress(
                                WholeStudyProgressUpdate(
                                    completedUnits = completedSoFar,
                                    totalUnits = workingUnits.size,
                                    currentUnitTitle = unit.title,
                                    statusMessage = if (language == AppLanguage.AR) {
                                        "استكمال فوري للصفحات المفقودة (${formatPageRange(missingPages)}) في ترتيبها الدقيق..."
                                    } else {
                                        "Recovering skipped pages (${formatPageRange(missingPages)}) in exact page order..."
                                    }
                                )
                            )
                            val repaired = runCatching {
                                repairMissingPages(unit, missingPages, missingSource, output).trim()
                            }.getOrDefault("")
                            if (repaired.isNotBlank()) {
                                output = mergeRepairedPagesInOrder(
                                    existingMarkdown = output,
                                    repairedMarkdown = repaired,
                                    orderedUnitPages = unit.pageNumbers
                                )
                            }
                        }
                    }
                }

                workingUnits[index] = unit.copy(
                    status = StudyBatchStatus.COMPLETED,
                    generatedMarkdown = output,
                    errorMessage = ""
                )
                currentLedger = currentLedger.copy(
                    units = workingUnits.toList(),
                    processedChunkIds = workingUnits
                        .filter { it.status == StudyBatchStatus.COMPLETED }
                        .flatMap { it.chunkIds }
                        .distinct(),
                    finalStatus = StudyLedgerStatus.IN_PROGRESS,
                    updatedAtMillis = System.currentTimeMillis()
                )
                onPersistLedger(currentLedger)
            } catch (e: kotlinx.coroutines.CancellationException) {
                workingUnits[index] = unit.copy(status = StudyBatchStatus.PENDING)
                val pausedLedger = currentLedger.copy(
                    units = workingUnits.toList(),
                    finalStatus = if (workingUnits.any { it.status == StudyBatchStatus.COMPLETED }) {
                        StudyLedgerStatus.PARTIAL
                    } else {
                        StudyLedgerStatus.PENDING
                    },
                    updatedAtMillis = System.currentTimeMillis()
                )
                onPersistLedger(pausedLedger)
                throw e
            } catch (e: Exception) {
                workingUnits[index] = unit.copy(
                    status = StudyBatchStatus.FAILED,
                    errorMessage = e.message?.take(260).orEmpty()
                )
                val partialStatus = if (workingUnits.any { it.status == StudyBatchStatus.COMPLETED }) {
                    StudyLedgerStatus.PARTIAL
                } else {
                    StudyLedgerStatus.FAILED
                }
                val partialLedger = currentLedger.copy(
                    units = workingUnits.toList(),
                    processedChunkIds = workingUnits
                        .filter { it.status == StudyBatchStatus.COMPLETED }
                        .flatMap { it.chunkIds }
                        .distinct(),
                    finalStatus = partialStatus,
                    updatedAtMillis = System.currentTimeMillis()
                )
                onPersistLedger(partialLedger)
                return partialLedger
            }
        }

        // Verification pass before marking COMPLETED: every unit must have non-empty verified output
        val allCompleted = workingUnits.all {
            it.status == StudyBatchStatus.COMPLETED && it.generatedMarkdown.isNotBlank()
        }
        if (!allCompleted) {
            val incomplete = currentLedger.copy(
                units = workingUnits.toList(),
                finalStatus = StudyLedgerStatus.PARTIAL,
                updatedAtMillis = System.currentTimeMillis()
            )
            onPersistLedger(incomplete)
            return incomplete
        }

        val orderedOutline = workingUnits.joinToString("\n") { u ->
            "${u.orderIndex + 1}. ${u.title} (${u.documentName}, p. ${formatPageRange(u.pageNumbers)})"
        }
        val integratedClosing = if (workingUnits.size > 1 && synthesizeIntegratedReview != null) {
            runCatching {
                onProgress(
                    WholeStudyProgressUpdate(
                        completedUnits = workingUnits.size,
                        totalUnits = workingUnits.size,
                        currentUnitTitle = if (language == AppLanguage.AR) "المراجعة الختامية الشاملة" else "Final Integrated Recap",
                        statusMessage = if (language == AppLanguage.AR) {
                            "جاري تجميع وتدقيق التغطية الشاملة للمستند..."
                        } else {
                            "Assembling and verifying full-document coverage..."
                        }
                    )
                )
                synthesizeIntegratedReview(currentLedger.copy(units = workingUnits.toList()), orderedOutline).trim()
            }.getOrDefault("")
        } else {
            ""
        }

        val merged = assembleVerifiedDocumentOutput(
            ledger = currentLedger.copy(units = workingUnits.toList()),
            mode = mode,
            language = language,
            integratedClosing = integratedClosing
        )

        val completedLedger = currentLedger.copy(
            units = workingUnits.toList(),
            processedChunkIds = workingUnits.flatMap { it.chunkIds }.distinct(),
            finalStatus = StudyLedgerStatus.COMPLETED,
            mergedMarkdown = merged,
            updatedAtMillis = System.currentTimeMillis()
        )
        onPersistLedger(completedLedger)
        return completedLedger
    }

    /**
     * Merges all completed batch outputs in exact original document order, adds a concise
     * coverage summary header, appends any integrated recap, and surfaces honest OCR/extraction warnings.
     */
    fun assembleVerifiedDocumentOutput(
        ledger: DocumentStudyCoverageLedger,
        mode: StudyMode,
        language: AppLanguage,
        integratedClosing: String = ""
    ): String = buildString {
        val orderedUnits = ledger.units.sortedBy { it.orderIndex }
        val modeHeading = when (mode) {
            StudyMode.SUMMARY -> if (language == AppLanguage.AR) "الملخص الشامل للمستند" else "Comprehensive Document Summary"
            StudyMode.DETAILED -> if (language == AppLanguage.AR) "الدراسة التفصيلية الشاملة" else "Comprehensive Detailed Study"
            StudyMode.SIMPLIFIED -> if (language == AppLanguage.AR) "الشرح المبسّط الكامل" else "Complete Simplified Explanation"
            StudyMode.EXAM_REVIEW -> if (language == AppLanguage.AR) "مراجعة الامتحان الشاملة" else "Comprehensive Exam Review"
            else -> if (language == AppLanguage.AR) "الشرح الدراسي الشامل" else "Complete Study Explanation"
        }

        appendLine("# $modeHeading — ${ledger.scopeLabel}")
        appendLine()
        val coverageLine = if (language == AppLanguage.AR) {
            "> **نطاق التغطية:** ${orderedUnits.size} وحدة/موضوع • ${ledger.extractedPages}/${ledger.totalPdfPages.coerceAtLeast(ledger.extractedPages)} صفحة مستخرجة • بالترتيب الأصلي للمستند"
        } else {
            "> **Coverage:** ${orderedUnits.size} topic/section units • ${ledger.extractedPages}/${ledger.totalPdfPages.coerceAtLeast(ledger.extractedPages)} extracted pages • in original document order"
        }
        appendLine(coverageLine)
        appendLine()

        var previousTailSignature = ""
        orderedUnits.forEachIndexed { idx, unit ->
            val pageRange = formatPageRange(unit.pageNumbers)
            val cleanedBody = trimRedundantLeadingOverlap(unit.generatedMarkdown.trim(), previousTailSignature)
            val hasTopHeading = cleanedBody.startsWith("#")
            if (!hasTopHeading) {
                val pageTag = if (pageRange.isNotBlank()) {
                    if (language == AppLanguage.AR) " (ص $pageRange)" else " (p. $pageRange)"
                } else ""
                appendLine("## ${idx + 1}. ${unit.title}$pageTag")
                appendLine()
            }
            appendLine(cleanedBody)
            appendLine()
            if (idx < orderedUnits.lastIndex) {
                appendLine("---")
                appendLine()
            }
            previousTailSignature = cleanedBody.lines()
                .lastOrNull { it.trim().length >= 24 }
                ?.trim()
                ?.lowercase()
                .orEmpty()
        }

        if (integratedClosing.isNotBlank()) {
            appendLine("---")
            appendLine()
            if (!integratedClosing.startsWith("#")) {
                val closingTitle = if (language == AppLanguage.AR) {
                    "## الخلاصة الشاملة والمراجعة المتكاملة للملف"
                } else {
                    "## Final Integrated Document Review"
                }
                appendLine(closingTitle)
                appendLine()
            }
            appendLine(integratedClosing.trim())
            appendLine()
        }

        if (ledger.coverageWarnings.isNotEmpty()) {
            appendLine("---")
            appendLine()
            val warnHeading = if (language == AppLanguage.AR) {
                "### ملاحظات التغطية والصفحات غير المستخرجة"
            } else {
                "### Coverage & Unextracted Pages Notice"
            }
            appendLine(warnHeading)
            ledger.coverageWarnings.forEach { warning ->
                appendLine("- $warning")
            }
        }
    }.trim()

    private fun buildWholeFileOrderedUnits(
        file: PdfFileEntity,
        filePages: List<PdfPageEntity>,
        fileChunks: List<PdfChunkEntity>,
        fileTopics: List<KnowledgeTopicEntity>,
        maxCharsPerBatch: Int,
        maxPagesPerBatch: Int,
        language: AppLanguage
    ): List<StudyBatchUnit> {
        val mainTopics = fileTopics
            .filter { it.level == 0 }
            .sortedWith(compareBy({ parseIntListJson(it.pageNumbersJson).minOrNull() ?: Int.MAX_VALUE }, { it.orderIndex }))

        val units = mutableListOf<StudyBatchUnit>()

        if (mainTopics.isNotEmpty()) {
            val allSubtopicsByParent = fileTopics.filter { it.parentTopicId.isNotBlank() }
                .groupBy { it.parentTopicId }
            val assignedPages = linkedSetOf<Int>()

            for (topic in mainTopics) {
                val subtree = collectSubtree(topic, allSubtopicsByParent)
                val subtreeIds = subtree.map { it.topicId }
                val topicPages = subtree.flatMap { parseIntListJson(it.pageNumbersJson) }
                    .distinct()
                    .sorted()
                val topicChunkIdsFromMap = subtree.flatMap { decodeStringListJson(it.chunkIdsJson) }.toSet()

                val matchedChunks = fileChunks.filter { chunk ->
                    chunk.id.toString() in topicChunkIdsFromMap || chunk.pageNumber in topicPages
                }.sortedWith(compareBy({ it.pageNumber }, { it.chunkIndex }))

                // Deduplicate against already-claimed pages so NO page is duplicated or pulled out of sequence
                val unclaimedPageNums = (topicPages + matchedChunks.map { it.pageNumber })
                    .distinct()
                    .sorted()
                    .filter { it !in assignedPages }
                if (unclaimedPageNums.isEmpty()) continue
                assignedPages.addAll(unclaimedPageNums)

                // Split non-contiguous jumps (e.g., [1, 2, 16] caused by Knowledge Map cross-references)
                // into strictly monotonic contiguous spans so Page 16 stays at position 16 instead of jumping ahead!
                val contiguousRuns = groupContiguousPages(unclaimedPageNums)
                contiguousRuns.forEachIndexed { runIdx, runPages ->
                    val runChunks = matchedChunks.filter { it.pageNumber in runPages }
                    val sourceEntries = buildSourceEntriesForPages(file, runPages, filePages, runChunks)
                    val runTitle = if (contiguousRuns.size > 1 && runIdx > 0) {
                        if (language == AppLanguage.AR) "${topic.title} — استكمال (ص ${formatPageRange(runPages)})"
                        else "${topic.title} — Continued (p. ${formatPageRange(runPages)})"
                    } else {
                        topic.title
                    }
                    units.addAll(
                        splitEntriesIntoBoundedUnits(
                            baseTitle = runTitle,
                            file = file,
                            topicIds = subtreeIds,
                            entries = sourceEntries,
                            maxCharsPerBatch = maxCharsPerBatch,
                            maxPagesPerBatch = maxPagesPerBatch
                        )
                    )
                }
            }

            // Guarantee ZERO pages are dropped: capture any extracted pages not claimed by any Knowledge Map topic!
            val allCandidatePages = (filePages.filter { it.extractedText.isNotBlank() }.map { it.pageNumber } +
                fileChunks.map { it.pageNumber }).distinct().sorted()
            val uncoveredPages = allCandidatePages.filter { it !in assignedPages }
            if (uncoveredPages.isNotEmpty()) {
                for (contiguousGroup in groupContiguousPages(uncoveredPages)) {
                    val rangeLabel = formatPageRange(contiguousGroup)
                    val groupChunks = fileChunks.filter { it.pageNumber in contiguousGroup }
                    val entries = buildSourceEntriesForPages(file, contiguousGroup, filePages, groupChunks)
                    val detectedTitle = entries.firstOrNull()?.let { detectLeadingHeading(it.text) }
                    val title = detectedTitle ?: if (language == AppLanguage.AR) {
                        "شرح الصفحات ($rangeLabel)"
                    } else {
                        "Pages $rangeLabel"
                    }
                    units.addAll(
                        splitEntriesIntoBoundedUnits(
                            baseTitle = title,
                            file = file,
                            topicIds = emptyList(),
                            entries = entries,
                            maxCharsPerBatch = maxCharsPerBatch,
                            maxPagesPerBatch = maxPagesPerBatch
                        )
                    )
                }
            }

            // Strictly ascending document page order — pages NEVER appear late or out of sequence!
            return units.sortedWith(
                compareBy<StudyBatchUnit> { it.pageNumbers.minOrNull() ?: Int.MAX_VALUE }
                    .thenBy { it.pageNumbers.maxOrNull() ?: Int.MAX_VALUE }
            )
        }

        // Fallback when Knowledge Map has not been built yet: deterministic structural segmentation across ALL pages!
        val sections = segmentPagesByDetectedHeadings(file, filePages, fileChunks, language)
        for (sec in sections) {
            units.addAll(
                splitEntriesIntoBoundedUnits(
                    baseTitle = sec.title,
                    file = file,
                    topicIds = emptyList(),
                    entries = sec.entries,
                    maxCharsPerBatch = maxCharsPerBatch,
                    maxPagesPerBatch = maxPagesPerBatch
                )
            )
        }
        return units.sortedWith(
            compareBy<StudyBatchUnit> { it.pageNumbers.minOrNull() ?: Int.MAX_VALUE }
                .thenBy { it.pageNumbers.maxOrNull() ?: Int.MAX_VALUE }
        )
    }

    private fun buildScopedTopicUnits(
        file: PdfFileEntity,
        filePages: List<PdfPageEntity>,
        fileChunks: List<PdfChunkEntity>,
        fileTopics: List<KnowledgeTopicEntity>,
        selectedTopicIds: List<String>,
        maxCharsPerBatch: Int,
        maxPagesPerBatch: Int
    ): List<StudyBatchUnit> {
        val selectedSet = selectedTopicIds.toSet()
        val topicsById = fileTopics.associateBy { it.topicId }
        val childrenByParent = fileTopics.filter { it.parentTopicId.isNotBlank() }
            .groupBy { it.parentTopicId }

        val targetTopics = selectedTopicIds.mapNotNull { topicsById[it] }
            .ifEmpty { fileTopics.filter { it.topicId in selectedSet } }
            .sortedWith(compareBy({ parseIntListJson(it.pageNumbersJson).minOrNull() ?: Int.MAX_VALUE }, { it.orderIndex }))

        val units = mutableListOf<StudyBatchUnit>()
        for (topic in targetTopics) {
            val subtree = collectSubtree(topic, childrenByParent)
            val subtreeIds = subtree.map { it.topicId }
            val topicPages = subtree.flatMap { parseIntListJson(it.pageNumbersJson) }.distinct().sorted()
            val explicitChunkIds = subtree.flatMap { decodeStringListJson(it.chunkIdsJson) }.toSet()

            val matchedChunks = if (explicitChunkIds.isNotEmpty()) {
                fileChunks.filter { it.id.toString() in explicitChunkIds }
                    .ifEmpty { fileChunks.filter { it.pageNumber in topicPages } }
            } else {
                fileChunks.filter { it.pageNumber in topicPages }
            }.sortedWith(compareBy({ it.pageNumber }, { it.chunkIndex }))

            val pageNums = (topicPages + matchedChunks.map { it.pageNumber }).distinct().sorted()
            val entries = buildSourceEntriesForPages(file, pageNums, filePages, matchedChunks)
            units.addAll(
                splitEntriesIntoBoundedUnits(
                    baseTitle = topic.title,
                    file = file,
                    topicIds = subtreeIds,
                    entries = entries,
                    maxCharsPerBatch = maxCharsPerBatch,
                    maxPagesPerBatch = maxPagesPerBatch
                )
            )
        }
        return units
    }

    private data class PageTextEntry(
        val pageNumber: Int,
        val chunkIds: List<String>,
        val text: String
    )

    private data class StructuralSection(
        val title: String,
        val entries: List<PageTextEntry>
    )

    private fun buildSourceEntriesForPages(
        file: PdfFileEntity,
        pageNumbers: List<Int>,
        filePages: List<PdfPageEntity>,
        matchedChunks: List<PdfChunkEntity>
    ): List<PageTextEntry> {
        val chunksByPage = matchedChunks.groupBy { it.pageNumber }
        val pagesByNum = filePages.associateBy { it.pageNumber }
        val targetPages = pageNumbers.distinct().sorted()

        return targetPages.mapNotNull { pageNum ->
            val pChunks = chunksByPage[pageNum].orEmpty().sortedBy { it.chunkIndex }
            val combinedText = if (pChunks.isNotEmpty()) {
                pChunks.joinToString("\n\n") { it.text.trim() }
            } else {
                pagesByNum[pageNum]?.extractedText?.trim().orEmpty()
            }
            if (combinedText.isBlank()) {
                null
            } else {
                PageTextEntry(
                    pageNumber = pageNum,
                    chunkIds = pChunks.map { it.id.toString() },
                    text = "[SOURCE: ${file.displayName} | PAGE: $pageNum]\n$combinedText"
                )
            }
        }
    }

    private fun segmentPagesByDetectedHeadings(
        file: PdfFileEntity,
        filePages: List<PdfPageEntity>,
        fileChunks: List<PdfChunkEntity>,
        language: AppLanguage
    ): List<StructuralSection> {
        val allPages = (filePages.map { it.pageNumber } + fileChunks.map { it.pageNumber })
            .distinct()
            .sorted()
        if (allPages.isEmpty()) return emptyList()

        val allEntries = buildSourceEntriesForPages(file, allPages, filePages, fileChunks)
        if (allEntries.isEmpty()) return emptyList()

        val sections = mutableListOf<StructuralSection>()
        var currentTitle = detectLeadingHeading(allEntries.first().text)
            ?: if (language == AppLanguage.AR) "بداية المستند" else "Document Introduction"
        var currentEntries = mutableListOf<PageTextEntry>()

        for ((idx, entry) in allEntries.withIndex()) {
            val detected = if (idx == 0) null else detectLeadingHeading(entry.text)
            if (detected != null && currentEntries.isNotEmpty()) {
                sections.add(StructuralSection(title = currentTitle, entries = currentEntries.toList()))
                currentTitle = detected
                currentEntries = mutableListOf(entry)
            } else {
                currentEntries.add(entry)
            }
        }
        if (currentEntries.isNotEmpty()) {
            sections.add(StructuralSection(title = currentTitle, entries = currentEntries.toList()))
        }
        return sections
    }

    private fun detectLeadingHeading(pageTaggedText: String): String? {
        val bodyLines = pageTaggedText.lines()
            .drop(1) // skip [SOURCE: ... | PAGE: ...]
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .take(5)
        for (line in bodyLines) {
            if (line.length !in 4..96) continue
            val isExplicitHeading =
                line.startsWith("#") ||
                    Regex("^(?:chapter|unit|section|topic|part|lecture|lesson|module|الفصل|الوحدة|الباب|المحاضرة|الموضوع|القسم|الدرس)\\s*[\\d٠-٩IVX]+", RegexOption.IGNORE_CASE).containsMatchIn(line) ||
                    Regex("^\\d+(?:\\.\\d+){0,2}\\s+[\\p{L}].+").matches(line)
            if (isExplicitHeading) {
                return line.trimStart('#', ' ', '-', '•').trim().take(90)
            }
        }
        return null
    }

    private fun splitEntriesIntoBoundedUnits(
        baseTitle: String,
        file: PdfFileEntity,
        topicIds: List<String>,
        entries: List<PageTextEntry>,
        maxCharsPerBatch: Int,
        maxPagesPerBatch: Int = 4
    ): List<StudyBatchUnit> {
        if (entries.isEmpty()) return emptyList()
        val safeBudget = maxCharsPerBatch.coerceIn(2_500, 14_000)
        val safePageCap = maxPagesPerBatch.coerceIn(1, 12)

        val buckets = mutableListOf<List<PageTextEntry>>()
        var currentBucket = mutableListOf<PageTextEntry>()
        var currentChars = 0

        for (entry in entries) {
            val wouldExceedChars = currentChars + entry.text.length > safeBudget
            val wouldExceedPages = currentBucket.size >= safePageCap
            if (currentBucket.isNotEmpty() && (wouldExceedChars || wouldExceedPages)) {
                buckets.add(currentBucket.toList())
                currentBucket = mutableListOf(entry)
                currentChars = entry.text.length
            } else {
                currentBucket.add(entry)
                currentChars += entry.text.length
            }
        }
        if (currentBucket.isNotEmpty()) {
            buckets.add(currentBucket.toList())
        }

        return buckets.mapIndexed { partIdx, bucket ->
            val combinedSource = bucket.joinToString("\n\n---\n\n") { it.text }
            val unitTitle = if (buckets.size > 1) {
                "$baseTitle (${partIdx + 1}/${buckets.size})"
            } else {
                baseTitle
            }
            StudyBatchUnit(
                unitId = "",
                orderIndex = 0,
                title = unitTitle,
                documentId = file.id,
                documentName = file.displayName,
                topicIds = topicIds,
                pageNumbers = bucket.map { it.pageNumber }.distinct().sorted(),
                chunkIds = bucket.flatMap { it.chunkIds }.distinct(),
                sourceText = combinedSource,
                estimatedTokens = (combinedSource.length / 4).coerceAtLeast(1)
            )
        }
    }

    private fun collectSubtree(
        root: KnowledgeTopicEntity,
        childrenByParent: Map<String, List<KnowledgeTopicEntity>>
    ): List<KnowledgeTopicEntity> {
        val result = mutableListOf<KnowledgeTopicEntity>()
        val visited = hashSetOf<String>()
        fun visit(node: KnowledgeTopicEntity) {
            if (!visited.add(node.topicId)) return
            result.add(node)
            childrenByParent[node.topicId].orEmpty()
                .sortedBy { it.orderIndex }
                .forEach { visit(it) }
        }
        visit(root)
        return result
    }

    private fun groupContiguousPages(pages: List<Int>): List<List<Int>> {
        if (pages.isEmpty()) return emptyList()
        val sorted = pages.distinct().sorted()
        val groups = mutableListOf<MutableList<Int>>()
        for (p in sorted) {
            val last = groups.lastOrNull()
            if (last == null || p > last.last() + 1) {
                groups.add(mutableListOf(p))
            } else {
                last.add(p)
            }
        }
        return groups
    }

    private fun trimRedundantLeadingOverlap(current: String, previousTailLine: String): String {
        if (previousTailLine.isBlank()) return current
        val lines = current.lines()
        if (lines.size < 2) return current
        return if (lines.first().trim().lowercase() == previousTailLine) {
            lines.drop(1).joinToString("\n").trimStart()
        } else {
            current
        }
    }

    fun formatPageRange(pages: List<Int>): String {
        val sorted = pages.distinct().sorted()
        if (sorted.isEmpty()) return ""
        if (sorted.size == 1) return sorted.first().toString()
        val ranges = mutableListOf<String>()
        var start = sorted.first()
        var prev = start
        for (i in 1 until sorted.size) {
            val curr = sorted[i]
            if (curr == prev + 1) {
                prev = curr
            } else {
                ranges.add(if (start == prev) "$start" else "$start–$prev")
                start = curr
                prev = curr
            }
        }
        ranges.add(if (start == prev) "$start" else "$start–$prev")
        return ranges.joinToString(", ")
    }

    fun defaultMaxCharsPerBatch(mode: StudyMode): Int = when (mode) {
        StudyMode.DETAILED -> 4_800
        StudyMode.EXPLAIN -> 6_000
        StudyMode.SIMPLIFIED, StudyMode.EXAM_REVIEW -> 6_500
        StudyMode.SUMMARY -> 9_000
        else -> 6_500
    }

    fun defaultMaxPagesPerBatch(mode: StudyMode): Int = when (mode) {
        StudyMode.DETAILED -> 3
        StudyMode.EXPLAIN, StudyMode.SIMPLIFIED, StudyMode.EXAM_REVIEW -> 4
        StudyMode.SUMMARY -> 6
        else -> 4
    }

    /**
     * Parses a batch unit's `sourceText` into a map of `pageNumber -> bodyText`.
     */
    fun parseSourceBlocksByPage(sourceText: String): Map<Int, String> {
        if (sourceText.isBlank()) return emptyMap()
        val headerRegex = Regex("""\[SOURCE:[^\]]*?\|\s*PAGE:\s*(\d+)\]""", RegexOption.IGNORE_CASE)
        val matches = headerRegex.findAll(sourceText).toList()
        if (matches.isEmpty()) return emptyMap()
        val result = linkedMapOf<Int, String>()
        for (i in matches.indices) {
            val pageNum = matches[i].groupValues[1].toIntOrNull() ?: continue
            val contentStart = matches[i].range.last + 1
            val contentEnd = if (i + 1 < matches.size) matches[i + 1].range.first else sourceText.length
            val body = sourceText.substring(contentStart, contentEnd).trim().trim('-').trim()
            if (body.isNotBlank()) {
                result[pageNum] = if (result.containsKey(pageNum)) "${result[pageNum]}\n\n$body" else body
            }
        }
        return result
    }

    /**
     * Extracts ONLY the `[SOURCE: ... | PAGE: N]` blocks for [targetPages] in strict ascending page order.
     */
    fun extractSourceTextForPages(unit: StudyBatchUnit, targetPages: List<Int>): String {
        val byPage = parseSourceBlocksByPage(unit.sourceText)
        return targetPages.distinct().sorted().mapNotNull { pageNum ->
            val body = byPage[pageNum]?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            "[SOURCE: ${unit.documentName} | PAGE: $pageNum]\n$body"
        }.joinToString("\n\n---\n\n")
    }

    /**
     * Detects which pages inside [unit] were silently skipped by the LLM in [output].
     * A page is flagged ONLY when:
     * 1. Its extracted source text is substantive (>= 35 chars), AND
     * 2. [output] contains NO explicit page reference covering that page number (e.g., `صفحة 5`, `ص 5`, `p. 5`, `page 5`, or a range `4–6`), AND
     * 3. Fewer than 25% (and fewer than 2) of that page's distinctive keywords appear in [output].
     */
    fun detectMissingPagesInBatchOutput(unit: StudyBatchUnit, output: String): List<Int> {
        if (unit.pageNumbers.size < 2 || output.isBlank()) return emptyList()
        val sourceByPage = parseSourceBlocksByPage(unit.sourceText)
        if (sourceByPage.isEmpty()) return emptyList()

        // Strip the top-level batch header line (e.g. "## 1. Topic Title (ص 1–3)") so a page range
        // echoed in the batch heading NEVER masks a page that the AI actually skipped in the body!
        val bodyLines = output.lines().dropWhile { it.isBlank() }
        val bodyWithoutBatchHeader = if (bodyLines.firstOrNull()?.trim()?.startsWith("## ") == true) {
            bodyLines.drop(1).joinToString("\n")
        } else {
            output
        }

        val mentionedPages = extractMentionedPagesFromMarkdown(bodyWithoutBatchHeader)
        val normalizedOutput = normalizePlainForMatch(bodyWithoutBatchHeader)

        val missing = mutableListOf<Int>()
        for (pageNum in unit.pageNumbers.distinct().sorted()) {
            val pageText = sourceByPage[pageNum].orEmpty()
            if (pageText.length < 35) continue
            if (pageNum in mentionedPages) continue

            // Secondary lexical check: if the model explained the page's core concepts without writing the page tag
            val distinctiveTokens = extractDistinctiveKeywords(pageText)
            if (distinctiveTokens.isEmpty()) continue
            val hitCount = distinctiveTokens.count { tok -> normalizedOutput.contains(tok) }
            val hitRatio = hitCount.toFloat() / distinctiveTokens.size.toFloat()
            if (hitCount < 2 && hitRatio < 0.25f) {
                missing += pageNum
            }
        }
        return missing
    }

    /**
     * Splices [repairedMarkdown] for missed pages into [existingMarkdown] in strict ascending page order
     * so recovered pages appear in their exact natural spot (e.g., Page 5 between Page 4 and Page 6)
     * rather than showing up randomly later at the end of the document.
     */
    fun mergeRepairedPagesInOrder(
        existingMarkdown: String,
        repairedMarkdown: String,
        orderedUnitPages: List<Int>
    ): String {
        val cleanExisting = existingMarkdown.trim()
        val cleanRepaired = repairedMarkdown.trim()
        if (cleanRepaired.isBlank()) return cleanExisting
        if (cleanExisting.isBlank()) return cleanRepaired

        val existingSegments = splitMarkdownIntoPageSegments(cleanExisting)
        val repairedSegments = splitMarkdownIntoPageSegments(cleanRepaired)

        // If either side has identifiable per-page headings, merge and sort strictly by page number
        val hasPageAnchoredExisting = existingSegments.any { it.anchorPage != null }
        val hasPageAnchoredRepaired = repairedSegments.any { it.anchorPage != null }
        if (hasPageAnchoredExisting && hasPageAnchoredRepaired) {
            val preamble = existingSegments.takeWhile { it.anchorPage == null }
            val existingBody = existingSegments.drop(preamble.size)
            val repairedBody = repairedSegments.filter { it.anchorPage != null }
            val unanchoredRepair = repairedSegments.filter { it.anchorPage == null && it.text.isNotBlank() }

            val combined = (existingBody + repairedBody).sortedWith(
                compareBy<PageAnchoredSegment> { it.anchorPage ?: (orderedUnitPages.maxOrNull() ?: Int.MAX_VALUE) + 1 }
                    .thenBy { it.originalIndex }
            )
            return buildString {
                if (preamble.isNotEmpty()) {
                    append(preamble.joinToString("\n\n") { it.text }.trim())
                    append("\n\n")
                }
                append(combined.joinToString("\n\n---\n\n") { it.text.trim() })
                if (unanchoredRepair.isNotEmpty()) {
                    append("\n\n---\n\n")
                    append(unanchoredRepair.joinToString("\n\n") { it.text.trim() })
                }
            }.trim()
        }

        // Clean fallback: attach right inside this batch (still in strict batch order before later units)
        return "$cleanExisting\n\n---\n\n$cleanRepaired"
    }

    private data class PageAnchoredSegment(
        val anchorPage: Int?,
        val originalIndex: Int,
        val text: String
    )

    private fun splitMarkdownIntoPageSegments(markdown: String): List<PageAnchoredSegment> {
        val lines = markdown.lines()
        val segments = mutableListOf<PageAnchoredSegment>()
        var currentAnchor: Int? = null
        val buffer = mutableListOf<String>()

        fun flush() {
            val content = buffer.joinToString("\n").trim().trim('-').trim()
            if (content.isNotBlank()) {
                segments += PageAnchoredSegment(
                    anchorPage = currentAnchor,
                    originalIndex = segments.size,
                    text = content
                )
            }
            buffer.clear()
        }

        val pageHeadingRegex = Regex(
            """^#{2,4}\s+.*?(?:صفحة|الصفحة|ص\.?|page|pp?\.?)\s*(\d+)""",
            RegexOption.IGNORE_CASE
        )
        val rangeInBatchHeaderRegex = Regex(
            """^##\s+.*?(?:صفحات|ص\.?|pages?|pp?\.?)\s*\d+\s*[–—\-]\s*\d+""",
            RegexOption.IGNORE_CASE
        )

        for (line in lines) {
            val trimmed = line.trim()
            val isTopRangeBatchHeader = segments.isEmpty() && currentAnchor == null && rangeInBatchHeaderRegex.containsMatchIn(trimmed)
            val headingMatch = if (isTopRangeBatchHeader) null else pageHeadingRegex.find(trimmed)
            if (headingMatch != null) {
                val pageNum = headingMatch.groupValues[1].toIntOrNull()
                if (pageNum != null && pageNum > 0) {
                    if (buffer.isNotEmpty()) flush()
                    currentAnchor = pageNum
                }
            }
            buffer += line
        }
        if (buffer.isNotEmpty()) flush()
        return segments
    }

    internal fun extractMentionedPagesFromMarkdown(text: String): Set<Int> {
        val out = hashSetOf<Int>()
        // Match explicit page ranges like "صفحات 3–5", "ص 3-5", "pp. 3–5", "pages 3-5"
        val rangeRegex = Regex(
            """(?:صفحات|صفحة|الصفحة|ص\.?|pages?|pp?\.?)\s*(\d+)\s*[–—\-]\s*(\d+)""",
            RegexOption.IGNORE_CASE
        )
        rangeRegex.findAll(text).forEach { m ->
            val start = m.groupValues[1].toIntOrNull() ?: return@forEach
            val end = m.groupValues[2].toIntOrNull() ?: return@forEach
            if (start in 1..2000 && end in start..(start + 30)) {
                for (p in start..end) out += p
            }
        }
        // Match single page mentions like "صفحة 5", "ص 5", "ص.5", "p. 5", "Page 5", "pages [3, 4]"
        val singleRegex = Regex(
            """(?:صفحة|الصفحة|صفحات|ص\.?|pages?|pp?\.?)\s*\[?\s*(\d+(?:\s*[,،]\s*\d+)*)""",
            RegexOption.IGNORE_CASE
        )
        singleRegex.findAll(text).forEach { m ->
            Regex("\\d+").findAll(m.groupValues[1]).forEach { num ->
                num.value.toIntOrNull()?.takeIf { it in 1..2000 }?.let { out += it }
            }
        }
        return out
    }

    private fun extractDistinctiveKeywords(text: String): List<String> {
        val stopWords = setOf(
            "the", "and", "for", "with", "that", "this", "from", "into", "which", "their", "these", "those",
            "about", "where", "when", "what", "there", "have", "been", "being", "also", "such", "more", "than",
            "page", "source", "figure", "table", "slide", "chapter", "section", "lecture",
            "التي", "الذي", "الذين", "يمكن", "خلال", "عندما", "حيث", "بشكل", "على", "إلى", "هناك", "أيضاً", "وكذلك"
        )
        return normalizePlainForMatch(text)
            .split(' ')
            .filter { it.length >= 5 && it !in stopWords && !it.all { ch -> ch.isDigit() } }
            .distinct()
            .take(10)
    }

    private fun normalizePlainForMatch(raw: String): String =
        raw.lowercase()
            .replace(Regex("[^\\p{L}\\p{Nd}]+"), " ")
            .trim()

    private fun parseIntListJson(raw: String): List<Int> {
        if (raw.isBlank() || raw == "[]") return emptyList()
        return Regex("\\d+").findAll(raw)
            .mapNotNull { it.value.toIntOrNull() }
            .filter { it > 0 }
            .distinct()
            .sorted()
            .toList()
    }
}

private fun StringBuilder.appendQuoted(value: String) {
    append('"')
    for (ch in value) {
        when (ch) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            else -> if (ch.code < 0x20) {
                append("\\u")
                append(ch.code.toString(16).padStart(4, '0'))
            } else {
                append(ch)
            }
        }
    }
    append('"')
}

private fun StringBuilder.appendJsonField(key: String, value: String) {
    appendQuoted(key); append(':'); appendQuoted(value)
}

private fun StringBuilder.appendJsonInt(key: String, value: Int) {
    appendQuoted(key); append(':'); append(value)
}

private fun StringBuilder.appendJsonIntList(key: String, values: List<Int>) {
    appendQuoted(key); append(':'); append(values.joinToString(prefix = "[", postfix = "]"))
}

private fun StringBuilder.appendJsonStringList(key: String, values: List<String>) {
    appendQuoted(key); append(":[")
    values.forEachIndexed { idx, v ->
        if (idx > 0) append(',')
        appendQuoted(v)
    }
    append(']')
}

/**
 * Compact, zero-dependency pure-Kotlin RFC-8259 JSON parser so ledger persistence works
 * identically on Android runtime and pure-JVM unit tests without `org.json` stub errors.
 */
private class PureJsonParser(private val src: String) {
    private var idx = 0

    fun parseValue(): Any? {
        skipWs()
        if (idx >= src.length) return null
        return when (src[idx]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> { idx += 4; true }
            'f' -> { idx += 5; false }
            'n' -> { idx += 4; null }
            else -> parseNumber()
        }
    }

    private fun parseObject(): Map<String, Any?> {
        val map = linkedMapOf<String, Any?>()
        idx++ // '{'
        skipWs()
        if (idx < src.length && src[idx] == '}') { idx++; return map }
        while (idx < src.length) {
            skipWs()
            val key = parseString()
            skipWs()
            if (idx < src.length && src[idx] == ':') idx++
            map[key] = parseValue()
            skipWs()
            if (idx < src.length && src[idx] == ',') {
                idx++
            } else {
                if (idx < src.length && src[idx] == '}') idx++
                break
            }
        }
        return map
    }

    private fun parseArray(): List<Any?> {
        val list = mutableListOf<Any?>()
        idx++ // '['
        skipWs()
        if (idx < src.length && src[idx] == ']') { idx++; return list }
        while (idx < src.length) {
            list += parseValue()
            skipWs()
            if (idx < src.length && src[idx] == ',') {
                idx++
            } else {
                if (idx < src.length && src[idx] == ']') idx++
                break
            }
        }
        return list
    }

    private fun parseString(): String {
        idx++ // opening '"'
        val sb = StringBuilder()
        while (idx < src.length) {
            val ch = src[idx++]
            if (ch == '"') break
            if (ch == '\\' && idx < src.length) {
                when (val esc = src[idx++]) {
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    '/' -> sb.append('/')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'u' -> if (idx + 4 <= src.length) {
                        val hex = src.substring(idx, idx + 4)
                        hex.toIntOrNull(16)?.let { sb.append(it.toChar()) }
                        idx += 4
                    }
                    else -> sb.append(esc)
                }
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun parseNumber(): Number {
        val start = idx
        while (idx < src.length && src[idx] in "0123456789-+eE.") idx++
        val token = src.substring(start, idx)
        return if (token.contains('.') || token.contains('e', ignoreCase = true)) {
            token.toDoubleOrNull() ?: 0.0
        } else {
            token.toLongOrNull() ?: 0L
        }
    }

    private fun skipWs() {
        while (idx < src.length && src[idx].isWhitespace()) idx++
    }
}
