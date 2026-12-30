package com.example.ui.viewmodel

import android.graphics.Bitmap
import com.example.core.AppLanguage
import com.example.core.AppLogger
import com.example.data.ai.PdfPageSnapshot
import com.example.data.local.PdfFileEntity
import com.example.domain.intelligence.DeepTeachingProgress
import com.example.domain.intelligence.KnowledgeMapBuildProgress
import com.example.domain.pdf.DocumentFormat
import com.example.domain.pdf.MultiFormatDocumentExtractor
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal suspend fun StudySession.refreshDocumentIntelligenceStructure(
    subjectId: String,
    forceRebuild: Boolean = false,
    targetFileId: String? = null
) {
    val engine = docIntelligenceEngine ?: return
    val files = localDao.getPdfFiles(subjectId).let { list ->
        if (targetFileId.isNullOrBlank()) list else list.filter { it.id == targetFileId }
    }
    if (files.isEmpty()) return
    files.forEach { pdf ->
        runCatching {
            val healedPages = ingestionEngine.ensureAllPdfPageRowsExist(pdf)
            val existingCoverage = docIntelligenceDao?.getCoverageForDocument(pdf.id)
            val needsRefresh = forceRebuild ||
                existingCoverage == null ||
                existingCoverage.failedPages > 0 ||
                existingCoverage.totalPages != pdf.pageCount
            engine.ensureExtractedStructure(
                pdfFile = pdf,
                pages = healedPages,
                forceRebuild = needsRefresh
            )
        }
    }
}

/**
 * Builds or resumes the complete persistent hierarchical Knowledge Map for the active PDF
 * (or all PDFs in the active subject) in resumable, checkpointed batches.
 *
 * For scanned/image-heavy PDFs with OCR-pending pages, automatically self-heals any missing
 * page rows and runs fast 3x-parallel rolling Vision OCR waves (9 pages per wave -> re-extract
 * blocks -> incrementally index new Knowledge Map batches -> checkpoint) until 100% of pages
 * are read and indexed.
 */
internal fun StudySession.buildOrResumeDocumentKnowledgeMap(
    pdfFileId: String? = null,
    forceRebuild: Boolean = false,
    explainAfterIndex: Boolean = false
) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val engine = docIntelligenceEngine ?: return
    val lang = preferences.value.language
    if (!networkMonitor.isCurrentlyOnline()) {
        _docIntelControl.update {
            it.copy(
                indexingError = if (lang == AppLanguage.AR)
                    "بناء خريطة المعرفة الكاملة يتطلب اتصالاً بالإنترنت."
                else "${com.example.core.uiLabel("Building the complete Document Knowledge Map requires an active internet connection", lang)}."
            )
        }
        return
    }
    val bgCtx = appContext
    if (bgCtx != null) {
        viewModelScope.launch(Dispatchers.IO) {
            val allFiles = localDao.getPdfFiles(subjectId)
            val targetFileId = pdfFileId ?: _workspace.value.scopeFileId ?: _workspace.value.selectedPdfFileId
            val targetFile = allFiles.firstOrNull { it.id == targetFileId } ?: allFiles.firstOrNull()
            if (targetFile == null) {
                _docIntelControl.update {
                    it.copy(
                        indexingError = if (lang == AppLanguage.AR)
                            "يرجى رفع ملف PDF واحد على الأقل لبناء خريطة المعرفة."
                        else "${com.example.core.uiLabel("Please upload at least one PDF file to build its Knowledge Map", lang)}."
                    )
                }
                return@launch
            }
            _docIntelControl.update { it.copy(indexingError = null) }
            val payload = org.json.JSONObject().apply {
                put("languageCode", lang.code)
                put("modelId", preferences.value.selectedModel.modelId)
                put("forceRebuild", forceRebuild)
                put("explainAfterIndex", explainAfterIndex)
            }
            com.example.domain.background.BackgroundTaskCoordinator.enqueueOrAttachTask(
                context = bgCtx,
                request = com.example.domain.background.BackgroundTaskRequest(
                    ownerUserId = backgroundOwnerUserId,
                    taskType = com.example.data.local.BackgroundTaskType.KNOWLEDGE_MAP_INDEX,
                    subjectId = subjectId,
                    documentId = targetFile.id,
                    documentName = targetFile.displayName,
                    scopeKey = (if (forceRebuild) "rebuild" else "resume") + if (explainAfterIndex) ":explain" else "",
                    titleAr = "بناء خريطة المعرفة: ${targetFile.displayName}",
                    titleEn = "Knowledge Map: ${targetFile.displayName}",
                    initialStageAr = "جارٍ بدء الفهرسة والقراءة البصرية في الخلفية...",
                    initialStageEn = "Starting indexing & Vision OCR in background...",
                    payloadJson = payload.toString(),
                    totalItems = targetFile.pageCount.coerceAtLeast(1),
                    requiresNetwork = true
                ),
                language = lang
            )
        }
        return
    }
    if (knowledgeMapIndexingJob?.isActive == true) return

    // Synchronous immediate UI response on tap (never snap back silently!)
    _docIntelControl.update {
        it.copy(
            isIndexing = true,
            indexingError = null,
            indexingProgress = com.example.domain.intelligence.KnowledgeMapBuildProgress(
                documentId = pdfFileId.orEmpty(),
                documentName = "",
                currentBatch = 0,
                totalBatches = 0,
                phaseLabel = if (lang == AppLanguage.AR)
                    "جارٍ فحص صفحات المستند واستخراج البنية..."
                else "${com.example.core.uiLabel("Inspecting document pages & structure", lang)}...",
                fraction = 0.05f
            )
        )
    }

    knowledgeMapIndexingJob = viewModelScope.launch(Dispatchers.IO) {
        try {
            val allFiles = localDao.getPdfFiles(subjectId)
            val targetFiles = when {
                !pdfFileId.isNullOrBlank() -> allFiles.filter { it.id == pdfFileId }
                !_workspace.value.scopeFileId.isNullOrBlank() -> allFiles.filter { it.id == _workspace.value.scopeFileId }
                !_workspace.value.selectedPdfFileId.isNullOrBlank() -> allFiles.filter { it.id == _workspace.value.selectedPdfFileId }
                else -> allFiles
            }
            if (targetFiles.isEmpty()) {
                _docIntelControl.update {
                    it.copy(
                        isIndexing = false,
                        indexingProgress = null,
                        indexingError = if (lang == AppLanguage.AR)
                            "يرجى رفع ملف PDF واحد على الأقل لبناء خريطة المعرفة."
                        else "${com.example.core.uiLabel("Please upload at least one PDF file to build its Knowledge Map", lang)}."
                    )
                }
                return@launch
            }

            val selectedModel = preferences.value.selectedModel
            val subject = currentSubjectsList().firstOrNull { it.id == subjectId }
            var terminalNotice: String? = null
            var readyToExplain: String? = null

            for (pdf in targetFiles) {
                val executed = com.example.domain.intelligence.DocumentProcessingCoordinator.tryWithDocumentLock(pdf.id) {
                    // Self-heal any missing pdf_pages rows so 100% of 1..pageCount are visible to OCR & structure extraction
                    var docPages = ingestionEngine.ensureAllPdfPageRowsExist(pdf)

                    // PHASE 1 — COMPLETE ALL PENDING VISION OCR WAVES FIRST (0 Knowledge Map rebuilds or cross-link calls between waves!)
                    val maxOcrWaves = ((pdf.pageCount.coerceAtLeast(1) + 8) / 9).coerceIn(1, 60) + 2
                    for (waveIdx in 0 until maxOcrWaves) {
                        currentCoroutineContext().ensureActive()
                        val pendingOcrPages = docPages.count { p ->
                            com.example.domain.intelligence.DocumentStructureExtractor.pageNeedsVisionOcr(p)
                        }
                        if (pendingOcrPages <= 0) break

                        val ocrWave = ingestionEngine.runVisionOcrForDocumentPendingPages(
                            pdfFile = pdf,
                            language = lang,
                            selectedModel = selectedModel,
                            maxPages = 9,
                            maxConcurrency = 3,
                            holdLock = false,
                            onPageProgress = { inWave, waveTotal, pageNum, totalPending ->
                                val doneBefore = (pdf.pageCount - totalPending).coerceAtLeast(0)
                                val approxFrac = (((doneBefore + inWave).toFloat() / pdf.pageCount.coerceAtLeast(1)) * 0.45f)
                                    .coerceIn(0.06f, 0.48f)
                                _docIntelControl.update {
                                    it.copy(
                                        indexingProgress = com.example.domain.intelligence.KnowledgeMapBuildProgress(
                                            documentId = pdf.id,
                                            documentName = pdf.displayName,
                                            currentBatch = doneBefore + inWave,
                                            totalBatches = pdf.pageCount.coerceAtLeast(waveTotal),
                                            phaseLabel = if (lang == AppLanguage.AR)
                                                "قراءة بصرية (OCR) لصفحة $pageNum من ${pdf.pageCount} (متبقي ${(totalPending - inWave).coerceAtLeast(0)} صفحة)..."
                                            else
                                                "${com.example.core.uiLabel("Vision OCR page", lang)} $pageNum ${com.example.core.uiLabel("of", lang)} ${pdf.pageCount} (${(totalPending - inWave).coerceAtLeast(0)} ${com.example.core.uiLabel("pages left", lang)})...",
                                            fraction = approxFrac
                                        )
                                    )
                                }
                            }
                        )

                        docPages = localDao.getPagesForSubject(subjectId)
                            .filter { it.pdfFileId == pdf.id }
                            .sortedBy { it.pageNumber }
                        refreshExtractionReport(subjectId)

                        if (ocrWave.processedPages == 0) {
                            val err = ocrWave.lastError
                            if (err != null && docPages.none {
                                    !com.example.domain.intelligence.DocumentStructureExtractor.pageNeedsVisionOcr(it)
                                }) throw err
                            break
                        }
                        if (ocrWave.remainingPendingPages <= 0) break
                    }

                    // PHASE 2 — EXTRACT DOCUMENT STRUCTURE ONCE (preserving checkpoints on unchanged pages unless forceRebuild)
                    currentCoroutineContext().ensureActive()
                    engine.ensureExtractedStructure(
                        pdfFile = pdf,
                        pages = docPages,
                        forceRebuild = forceRebuild
                    )

                    // PHASE 3 — BUILD / RESUME KNOWLEDGE MAP & SINGLE FINAL CROSS-LINK SYNTHESIS ONCE
                    currentCoroutineContext().ensureActive()
                    val result = engine.buildOrResumeKnowledgeMap(
                        pdfFile = pdf,
                        pages = docPages,
                        language = lang,
                        userSelectedModel = selectedModel,
                        forceRebuild = forceRebuild,
                        runCrossLinkSynthesis = true,
                        visualPage = { page -> renderSinglePageSnapshot(pdf, page) },
                        onProgress = { progress ->
                            _docIntelControl.update {
                                it.copy(
                                    indexingProgress = progress.copy(
                                        fraction = (0.48f + progress.fraction * 0.52f).coerceIn(0.05f, 1f)
                                    )
                                )
                            }
                        }
                    )
                    if (explainAfterIndex && !result.localIndexOnly && result.map.status == "COMPLETED" &&
                        result.topics.isNotEmpty() && result.map.lastError.isBlank()) readyToExplain = pdf.id
                    if (result.map.lastError.isNotBlank()) {
                        terminalNotice = result.map.lastError
                    }

                    // PHASE 4 — SYNC TO FIRESTORE ONCE AFTER COMPLETION (deduplicated by hash, skipped for virtual unfiled bucket)
                    if (!result.localIndexOnly && !isUnfiledSubject(subjectId)) {
                        runCatching {
                            cloudRepo.syncKnowledgeMapAndTopics(
                                map = result.map,
                                topics = result.topics,
                                coverage = result.coverage
                            )
                        }
                        if (subject != null && result.map.status == "COMPLETED") {
                            val detail = if (lang == AppLanguage.AR)
                                "تم بناء خريطة المعرفة الكاملة لملف ${pdf.displayName} (${result.topics.size} موضوع ومفهوم)"
                            else
                                "${com.example.core.uiLabel("Built complete Knowledge Map for", lang)} ${pdf.displayName} (${result.topics.size} ${com.example.core.uiLabel("topics & concepts", lang)})"
                            runCatching { cloudRepo.recordActivity(subjectId, subject.title, "ANALYZE", detail) }
                        }
                    }
                }
                if (executed == null) {
                    terminalNotice = if (lang == AppLanguage.AR) {
                        "جاري معالجة الملف حالياً بالفعل."
                    } else {
                        "${com.example.core.uiLabel("This document is already being processed", lang)}."
                    }
                }
            }
            _docIntelControl.update {
                it.copy(isIndexing = false, indexingProgress = null, indexingError = terminalNotice)
            }
            if (terminalNotice == null) readyToExplain?.let { teachAllTopicsInFileDeeply(it, false) }
        } catch (e: CancellationException) {
            _docIntelControl.update {
                it.copy(
                    isIndexing = false,
                    indexingProgress = null,
                    indexingError = if (lang == AppLanguage.AR)
                        "تم إيقاف الفهرسة مؤقتاً — تم حفظ آخر دفعة والصفحات المقروءة ويمكنك الاستئناف في أي وقت."
                    else "${com.example.core.uiLabel("Indexing paused — progress was saved and you can resume anytime", lang)}."
                )
            }
            throw e
        } catch (e: Exception) {
            AppLogger.e(VM_TAG, "Document Knowledge Map indexing failed", e)
            _docIntelControl.update {
                it.copy(
                    isIndexing = false,
                    indexingProgress = null,
                    indexingError = formatDetailedError(
                        e,
                        fallbackAr = "تعذّر إكمال بناء خريطة المعرفة. تم حفظ الدفعات المكتملة ويمكنك الاستئناف.",
                        fallbackEn = "Knowledge Map indexing paused on error. Completed batches are saved — tap Resume."
                    )
                )
            }
        }
    }
}

internal fun StudySession.cancelDocumentKnowledgeMapIndexing() {
    knowledgeMapIndexingJob?.cancel()
    knowledgeMapIndexingJob = null
    val ctx = appContext ?: return
    val activeIndexTasks = backgroundTasks.value.filter {
        it.isActive && (
            it.taskType == com.example.data.local.BackgroundTaskType.KNOWLEDGE_MAP_INDEX ||
                it.taskType == com.example.data.local.BackgroundTaskType.INCREMENTAL_KB_PAGES
            )
    }
    if (activeIndexTasks.isNotEmpty()) {
        viewModelScope.launch(Dispatchers.IO) {
            activeIndexTasks.forEach { task ->
                com.example.domain.background.BackgroundTaskCoordinator.cancelTask(ctx, task.taskId)
            }
        }
    }
}

internal fun StudySession.cancelDeepTopicTeaching() {
    deepTopicTeachingJob?.cancel()
    deepTopicTeachingJob = null
    val ctx = appContext
    if (ctx != null) {
        val activeTeachTasks = backgroundTasks.value.filter {
            it.isActive && (
                it.taskType == com.example.data.local.BackgroundTaskType.DEEP_TOPIC_TEACHING ||
                    it.taskType == com.example.data.local.BackgroundTaskType.DEEP_TEACH_ALL_FILE_TOPICS ||
                    it.taskType == com.example.data.local.BackgroundTaskType.DOCUMENT_SUMMARY_GENERATION ||
                    it.taskType == com.example.data.local.BackgroundTaskType.COMPLETE_PAGE_EXPLANATION
                )
        }
        if (activeTeachTasks.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                activeTeachTasks.forEach { task ->
                    com.example.domain.background.BackgroundTaskCoordinator.cancelTask(ctx, task.taskId)
                }
            }
        }
    }
    _docIntelControl.update {
        it.copy(isTeachingTopic = false, teachingProgress = null, teachingError = null)
    }
}

private suspend fun StudySession.renderSinglePageSnapshot(
    doc: PdfFileEntity,
    pageNumber: Int
): PdfPageSnapshot? = withContext(Dispatchers.IO) {
    val file = File(doc.localPath)
    if (!file.exists() || doc.pageCount <= 0) return@withContext null
    val fmt = DocumentFormat.fromStored(doc.docFormat)
    val bmp: Bitmap? = when (fmt) {
        DocumentFormat.IMAGE -> MultiFormatDocumentExtractor.decodeSampledImageBitmap(file, maxDimensionPx = 1152)
        DocumentFormat.PDF -> pageRenderer.renderPageBitmap(
            file = file,
            pageIndexZeroBased = (pageNumber - 1).coerceIn(0, (doc.pageCount - 1).coerceAtLeast(0)),
            targetWidthPx = 1152,
            useCache = false
        )
        else -> null
    }
    if (bmp == null) return@withContext null
    try {
        val bytes = ByteArrayOutputStream().use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 78, out)
            out.toByteArray()
        }
        if (bytes.isNotEmpty()) PdfPageSnapshot(doc.displayName, pageNumber, bytes) else null
    } finally {
        if (!bmp.isRecycled) bmp.recycle()
    }
}

/**
 * WORKFLOW B: Topic-Based Deep Teaching.
 * Assembles ALL relevant blocks across the entire document (non-consecutive pages, nested subtopics,
 * equations, tables, figures, and cross-chapter references), generates a multi-section professor-grade
 * explanation with A/B/C provenance tags, verifies coverage honestly, caches locally, and syncs to Firestore.
 */
internal fun StudySession.teachTopicInExtremeDetail(
    topicQuery: String,
    topicId: String? = null,
    pdfFileId: String? = null,
    forceRegenerate: Boolean = false,
    regenerationReason: String = ""
) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val engine = deepTopicTeachingEngine ?: return
    val cleanQuery = topicQuery.trim()
    if (cleanQuery.isBlank() && topicId.isNullOrBlank()) return
    val lang = preferences.value.language

    val bgCtx = appContext
    if (bgCtx != null) {
        viewModelScope.launch(Dispatchers.IO) {
            val allFiles = localDao.getPdfFiles(subjectId)
            val targetFile = allFiles.firstOrNull { it.id == (pdfFileId ?: _workspace.value.scopeFileId ?: _workspace.value.selectedPdfFileId) }
                ?: allFiles.firstOrNull()
                ?: return@launch
            _docIntelControl.update { it.copy(teachingError = null, selectedVersionNumber = null) }
            val payload = org.json.JSONObject().apply {
                put("languageCode", lang.code)
                put("modelId", preferences.value.selectedModel.modelId)
                put("topicQuery", cleanQuery)
                put("topicId", topicId.orEmpty())
                put("includeExternalKnowledge", _docIntelControl.value.includeExternalKnowledge)
                put("forceRegenerate", forceRegenerate)
                put("regenerationReason", regenerationReason.trim())
            }
            com.example.domain.background.BackgroundTaskCoordinator.enqueueOrAttachTask(
                context = bgCtx,
                request = com.example.domain.background.BackgroundTaskRequest(
                    ownerUserId = backgroundOwnerUserId,
                    taskType = com.example.data.local.BackgroundTaskType.DEEP_TOPIC_TEACHING,
                    subjectId = subjectId,
                    documentId = targetFile.id,
                    documentName = targetFile.displayName,
                    scopeKey = topicId?.ifBlank { cleanQuery.lowercase() } ?: cleanQuery.lowercase(),
                    titleAr = if (forceRegenerate) "إعادة شرح: ${cleanQuery.ifBlank { "موضوع محدد" }}" else "شرح عميق: ${cleanQuery.ifBlank { "موضوع محدد" }}",
                    titleEn = if (forceRegenerate) "Re-explain: ${cleanQuery.ifBlank { "Selected Topic" }}" else "Deep Teaching: ${cleanQuery.ifBlank { "Selected Topic" }}",
                    initialStageAr = "جارٍ تجميع مقاطع الموضوع وتوليد الشرح في الخلفية...",
                    initialStageEn = "Assembling topic sections in background...",
                    payloadJson = payload.toString(),
                    totalItems = 1,
                    requiresNetwork = true
                ),
                language = lang
            )
        }
        return
    }

    deepTopicTeachingJob?.cancel()
    _docIntelControl.update {
        it.copy(
            isTeachingTopic = true,
            teachingError = null,
            selectedVersionNumber = null,
            teachingProgress = com.example.domain.intelligence.DeepTeachingProgress(
                topicTitle = cleanQuery,
                currentSection = 0,
                totalSections = 1,
                statusLabel = if (lang == AppLanguage.AR)
                    "جارٍ تجميع كل مقاطع الموضوع من كامل المستند..."
                else "${com.example.core.uiLabel("Assembling all topic sections across the document", lang)}..."
            )
        )
    }
    deepTopicTeachingJob = viewModelScope.launch(Dispatchers.IO) {
        try {
            val allFiles = localDao.getPdfFiles(subjectId)
            val targetFile = allFiles.firstOrNull { it.id == (pdfFileId ?: _workspace.value.scopeFileId ?: _workspace.value.selectedPdfFileId) }
                ?: allFiles.firstOrNull()
                ?: throw IllegalStateException(
                    if (lang == AppLanguage.AR) "لا يوجد ملف PDF محدد." else "${com.example.core.uiLabel("No PDF file selected", lang)}."
                )
            val allPages = localDao.getPagesForSubject(subjectId)
            val filePages = allPages.filter { it.pdfFileId == targetFile.id }

            // Ensure blocks exist before assembling
            refreshDocumentIntelligenceStructure(subjectId, forceRebuild = false, targetFileId = targetFile.id)

            val explanation = engine.teachTopicInExtremeDetail(
                pdfFile = targetFile,
                pages = filePages,
                topicQuery = cleanQuery,
                topicId = topicId,
                language = lang,
                userSelectedModel = preferences.value.selectedModel,
                includeExternalKnowledge = _docIntelControl.value.includeExternalKnowledge,
                forceRegenerate = forceRegenerate,
                regenerationReason = regenerationReason,
                onProgress = { progress ->
                    _docIntelControl.update { it.copy(teachingProgress = progress) }
                }
            )

            _docIntelControl.update {
                it.copy(
                    isTeachingTopic = false,
                    teachingProgress = null,
                    teachingError = null,
                    activeExplanationId = explanation.explanationId,
                    activeExplanationOverride = explanation,
                    selectedVersionNumber = null
                )
            }
            ensureDuplicateAnalysisForExplanation(explanation)
            onLocalDataMutated()
            runCatching { cloudRepo.syncTopicExplanation(explanation) }
        } catch (e: CancellationException) {
            _docIntelControl.update { it.copy(isTeachingTopic = false, teachingProgress = null) }
            throw e
        } catch (e: Exception) {
            AppLogger.e(VM_TAG, "Deep Topic Teaching failed", e)
            _docIntelControl.update {
                it.copy(
                    isTeachingTopic = false,
                    teachingProgress = null,
                    teachingError = formatDetailedError(
                        e,
                        fallbackAr = "تعذّر توليد الشرح الأكاديمي العميق للموضوع.",
                        fallbackEn = "Could not generate the deep academic topic explanation."
                    )
                )
            }
        }
    }
}

/**
 * Batch Deep Teaching: sequentially explains EVERY extracted topic of the target file in
 * extreme detail, skipping already-explained topics unless [forceRegenerate] is true so
 * students can press one button instead of clicking each topic manually.
 */
internal fun StudySession.teachAllTopicsInFileDeeply(
    pdfFileId: String? = null,
    forceRegenerate: Boolean = false
) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val engine = deepTopicTeachingEngine ?: return
    val lang = preferences.value.language

    val bgCtx = appContext
    if (bgCtx != null) {
        viewModelScope.launch(Dispatchers.IO) {
            val allFiles = localDao.getPdfFiles(subjectId)
            val targetFile = allFiles.firstOrNull { it.id == (pdfFileId ?: _workspace.value.scopeFileId ?: _workspace.value.selectedPdfFileId) }
                ?: allFiles.firstOrNull()
                ?: return@launch

            val activeMap = docIntelligenceDao?.getKnowledgeMapForDocument(targetFile.id)
            val allTopics = if (activeMap != null) {
                docIntelligenceDao.getTopicsForMap(activeMap.mapId)
            } else {
                docIntelligenceDao?.getTopicsForDocument(targetFile.id).orEmpty()
            }
            if (allTopics.isEmpty()) {
                _docIntelControl.update {
                    it.copy(
                        teachingError = if (lang == AppLanguage.AR) {
                            "لا توجد مواضيع مستخرجة لهذا الملف بعد. اضغط «بناء خريطة المعرفة» أولاً."
                        } else {
                            "${com.example.core.uiLabel("No extracted topics found yet. Build the Knowledge Map first", lang)}."
                        }
                    )
                }
                return@launch
            }

            val rootTopics = allTopics.filter { it.level == 0 || it.parentTopicId.isBlank() }
            val targetTopics = (if (rootTopics.isNotEmpty()) rootTopics else allTopics)
                .sortedBy { it.orderIndex }
            val existing = docIntelligenceDao?.getTopicExplanationsForDocument(targetFile.id)
                .orEmpty()
                .filter { it.workflowType == "TOPIC" && it.languageCode == com.example.core.learningCacheCode && it.fullMarkdown.isNotBlank() && it.modelUsed.isNotBlank() }
            val pendingCount = if (forceRegenerate) {
                targetTopics.size
            } else {
                targetTopics.count { topic ->
                    val cleanTitle = topic.title.trim()
                    existing.none { exp ->
                        exp.topicId == topic.topicId ||
                            (cleanTitle.isNotBlank() && exp.title.trim().equals(cleanTitle, ignoreCase = true))
                    }
                }
            }
            val effectiveTotal = pendingCount.coerceAtLeast(1)

            _docIntelControl.update { it.copy(teachingError = null, selectedVersionNumber = null) }
            val payload = org.json.JSONObject().apply {
                put("languageCode", lang.code)
                put("modelId", preferences.value.selectedModel.modelId)
                put("includeExternalKnowledge", _docIntelControl.value.includeExternalKnowledge)
                put("forceRegenerate", forceRegenerate)
            }
            com.example.domain.background.BackgroundTaskCoordinator.enqueueOrAttachTask(
                context = bgCtx,
                request = com.example.domain.background.BackgroundTaskRequest(
                    ownerUserId = backgroundOwnerUserId,
                    taskType = com.example.data.local.BackgroundTaskType.DEEP_TEACH_ALL_FILE_TOPICS,
                    subjectId = subjectId,
                    documentId = targetFile.id,
                    documentName = targetFile.displayName,
                    scopeKey = "all_topics_${targetFile.id}",
                    titleAr = if (forceRegenerate) {
                        "إعادة شرح كل مواضيع: ${targetFile.displayName}"
                    } else {
                        "شرح كل مواضيع الملف بعمق ($effectiveTotal)"
                    },
                    titleEn = if (forceRegenerate) {
                        "Re-explain all topics: ${targetFile.displayName}"
                    } else {
                        "Deep Explain All Topics ($effectiveTotal)"
                    },
                    initialStageAr = "جارٍ التحضير لشرح $effectiveTotal موضوعاً على حدة بعمق...",
                    initialStageEn = "Preparing to deeply explain $effectiveTotal topic(s) individually...",
                    payloadJson = payload.toString(),
                    totalItems = effectiveTotal,
                    requiresNetwork = true
                ),
                language = lang
            )
        }
        return
    }

    // Fallback path when appContext == null (unit tests)
    deepTopicTeachingJob?.cancel()
    deepTopicTeachingJob = viewModelScope.launch(Dispatchers.IO) {
        try {
            val allFiles = localDao.getPdfFiles(subjectId)
            val targetFile = allFiles.firstOrNull { it.id == (pdfFileId ?: _workspace.value.scopeFileId ?: _workspace.value.selectedPdfFileId) }
                ?: allFiles.firstOrNull()
                ?: return@launch
            val filePages = localDao.getPagesForSubject(subjectId).filter { it.pdfFileId == targetFile.id }
            val activeMap = docIntelligenceDao?.getKnowledgeMapForDocument(targetFile.id)
            val allTopics = if (activeMap != null) {
                docIntelligenceDao.getTopicsForMap(activeMap.mapId)
            } else {
                docIntelligenceDao?.getTopicsForDocument(targetFile.id).orEmpty()
            }
            val rootTopics = allTopics.filter { it.level == 0 || it.parentTopicId.isBlank() }
            val targetTopics = (if (rootTopics.isNotEmpty()) rootTopics else allTopics).sortedBy { it.orderIndex }
            if (targetTopics.isEmpty()) return@launch

            val existing = docIntelligenceDao?.getTopicExplanationsForDocument(targetFile.id)
                .orEmpty()
                .filter { it.workflowType == "TOPIC" && it.languageCode == com.example.core.learningCacheCode && it.fullMarkdown.isNotBlank() && it.modelUsed.isNotBlank() }
            val pendingTopics = if (forceRegenerate) {
                targetTopics
            } else {
                targetTopics.filterNot { topic ->
                    existing.any { exp ->
                        exp.topicId == topic.topicId ||
                            exp.title.trim().equals(topic.title.trim(), ignoreCase = true)
                    }
                }
            }
            if (pendingTopics.isEmpty()) return@launch

            _docIntelControl.update {
                it.copy(isTeachingTopic = true, teachingError = null, selectedVersionNumber = null)
            }

            var lastExplanation: com.example.data.local.TopicExplanationEntity? = null
            pendingTopics.forEachIndexed { idx, topic ->
                _docIntelControl.update {
                    it.copy(
                        teachingProgress = com.example.domain.intelligence.DeepTeachingProgress(
                            topicTitle = topic.title,
                            currentSection = idx + 1,
                            totalSections = pendingTopics.size,
                            statusLabel = if (lang == AppLanguage.AR) {
                                "موضوع ${idx + 1}/${pendingTopics.size}: ${topic.title}"
                            } else {
                                "${com.example.core.uiLabel("Topic", lang)} ${idx + 1}/${pendingTopics.size}: ${topic.title}"
                            }
                        )
                    )
                }
                val explanation = engine.teachTopicInExtremeDetail(
                    pdfFile = targetFile,
                    pages = filePages,
                    topicQuery = topic.title,
                    topicId = topic.topicId,
                    language = lang,
                    userSelectedModel = preferences.value.selectedModel,
                    includeExternalKnowledge = _docIntelControl.value.includeExternalKnowledge,
                    forceRegenerate = forceRegenerate
                )
                runCatching { cloudRepo.syncTopicExplanation(explanation) }
                lastExplanation = explanation
            }

            _docIntelControl.update {
                it.copy(
                    isTeachingTopic = false,
                    teachingProgress = null,
                    activeExplanationId = it.activeExplanationId ?: lastExplanation?.explanationId,
                    activeExplanationOverride = if (it.activeExplanationId == null) lastExplanation else it.activeExplanationOverride
                )
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            _docIntelControl.update { it.copy(isTeachingTopic = false, teachingProgress = null) }
            throw ce
        } catch (e: Exception) {
            AppLogger.e(VM_TAG, "Batch Deep Topic Teaching failed", e)
            _docIntelControl.update {
                it.copy(
                    isTeachingTopic = false,
                    teachingProgress = null,
                    teachingError = formatDetailedError(
                        e,
                        fallbackAr = "تعذّر إكمال الشرح العميق لجميع مواضيع الملف.",
                        fallbackEn = "Could not complete deep explanation for all file topics."
                    )
                )
            }
        }
    }
}

/**
 * WORKFLOW A: Complete Page Explanation.
 * Retrieves ALL extracted blocks of [pageNumber] AND attaches a live rendered visual snapshot
 * of the page so diagrams, equations, tables, handwritten notes, and scanned slides are explained
 * accurately without reprocessing the entire PDF.
 */
internal fun StudySession.explainPageCompletely(
    pageNumber: Int,
    pdfFileId: String? = null,
    forceRegenerate: Boolean = false
) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val engine = deepTopicTeachingEngine ?: return
    val lang = preferences.value.language

    val bgCtx = appContext
    if (bgCtx != null) {
        viewModelScope.launch(Dispatchers.IO) {
            val allFiles = localDao.getPdfFiles(subjectId)
            val targetFile = allFiles.firstOrNull { it.id == (pdfFileId ?: _workspace.value.selectedPdfFileId) }
                ?: allFiles.firstOrNull()
                ?: return@launch
            val safePage = pageNumber.coerceIn(1, targetFile.pageCount.coerceAtLeast(1))
            _docIntelControl.update { it.copy(teachingError = null) }
            val payload = org.json.JSONObject().apply {
                put("languageCode", lang.code)
                put("modelId", preferences.value.selectedModel.modelId)
                put("pageNumber", safePage)
                put("forceRegenerate", forceRegenerate)
            }
            com.example.domain.background.BackgroundTaskCoordinator.enqueueOrAttachTask(
                context = bgCtx,
                request = com.example.domain.background.BackgroundTaskRequest(
                    ownerUserId = backgroundOwnerUserId,
                    taskType = com.example.data.local.BackgroundTaskType.COMPLETE_PAGE_EXPLANATION,
                    subjectId = subjectId,
                    documentId = targetFile.id,
                    documentName = targetFile.displayName,
                    scopeKey = "page_$safePage",
                    titleAr = "شرح كامل للصفحة $safePage",
                    titleEn = "Complete Explanation — Page $safePage",
                    initialStageAr = "جارٍ قراءة الصفحة $safePage ومخططاتها في الخلفية...",
                    initialStageEn = "Reading page $safePage & diagrams in background...",
                    pageRangeCsv = safePage.toString(),
                    payloadJson = payload.toString(),
                    totalItems = 1,
                    requiresNetwork = true
                ),
                language = lang
            )
        }
        return
    }

    deepTopicTeachingJob?.cancel()
    _docIntelControl.update {
        it.copy(
            isTeachingTopic = true,
            teachingError = null,
            teachingProgress = com.example.domain.intelligence.DeepTeachingProgress(
                topicTitle = if (lang == AppLanguage.AR) "صفحة $pageNumber" else "${com.example.core.uiLabel("Page", lang)} $pageNumber",
                currentSection = 1,
                totalSections = 1,
                statusLabel = if (lang == AppLanguage.AR)
                    "جارٍ قراءة الصفحة $pageNumber ومخططاتها وتوليد الشرح الكامل..."
                else "${com.example.core.uiLabel("Reading page", lang)} $pageNumber & ${com.example.core.uiLabel("diagrams to generate complete explanation", lang)}..."
            )
        )
    }
    deepTopicTeachingJob = viewModelScope.launch(Dispatchers.IO) {
        try {
            val allFiles = localDao.getPdfFiles(subjectId)
            val targetFile = allFiles.firstOrNull { it.id == (pdfFileId ?: _workspace.value.selectedPdfFileId) }
                ?: allFiles.firstOrNull()
                ?: throw IllegalStateException(
                    if (lang == AppLanguage.AR) "لا يوجد ملف PDF محدد." else "${com.example.core.uiLabel("No PDF file selected", lang)}."
                )
            val safePage = pageNumber.coerceIn(1, targetFile.pageCount.coerceAtLeast(1))
            val filePages = localDao.getPagesForSubject(subjectId).filter { it.pdfFileId == targetFile.id }

            // Render a crisp visual snapshot of the exact page so Workflow A sees diagrams,
            // handwritten slide annotations, and scanned slides immediately!
            val snapshot = runCatching { renderSinglePageSnapshot(targetFile, safePage) }.getOrNull()

            val explanation = engine.explainCompletePage(
                pdfFile = targetFile,
                pages = filePages,
                pageNumber = safePage,
                pageSnapshot = snapshot,
                language = lang,
                userSelectedModel = preferences.value.selectedModel,
                forceRegenerate = forceRegenerate
            )

            _docIntelControl.update {
                it.copy(
                    isTeachingTopic = false,
                    teachingProgress = null,
                    teachingError = null,
                    activeExplanationId = explanation.explanationId,
                    activeExplanationOverride = explanation
                )
            }
            ensureDuplicateAnalysisForExplanation(explanation)
            onLocalDataMutated()
            runCatching { cloudRepo.syncTopicExplanation(explanation) }
        } catch (e: CancellationException) {
            _docIntelControl.update { it.copy(isTeachingTopic = false, teachingProgress = null) }
            throw e
        } catch (e: Exception) {
            AppLogger.e(VM_TAG, "Complete Page Explanation failed", e)
            _docIntelControl.update {
                it.copy(
                    isTeachingTopic = false,
                    teachingProgress = null,
                    teachingError = formatDetailedError(
                        e,
                        fallbackAr = "تعذّر توليد الشرح الكامل للصفحة.",
                        fallbackEn = "Could not generate complete page explanation."
                    )
                )
            }
        }
    }
}
