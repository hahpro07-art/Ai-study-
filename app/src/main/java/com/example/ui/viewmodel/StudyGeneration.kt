package com.example.ui.viewmodel

import com.example.core.AppLanguage
import com.example.core.AppLogger
import com.example.data.ai.ComparisonTableData
import com.example.data.ai.Explanation3DScene
import com.example.data.ai.GeneratedQuiz
import com.example.data.ai.IncompleteStreamException
import com.example.data.ai.KnowledgeBaseData
import com.example.data.ai.QaItem
import com.example.data.ai.WhiteboardInteractionEntry
import com.example.data.ai.WhiteboardLesson
import com.example.data.ai.WhiteboardSlide
import com.example.data.local.AiAnalysisCacheEntity
import com.example.data.remote.StudyMode
import com.example.domain.ai.AiMemoryPromptComposer
import com.example.domain.ai.ContentHashUtil
import com.example.domain.ai.SubjectMemoryData
import com.example.domain.ai.SubjectMemoryEngine
import com.example.domain.ai.TaskBudgetProfile
import com.example.domain.rag.RagRetriever
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

internal fun StudySession.runOcrOnCurrentPage() {
    val fileId = _workspace.value.selectedPdfFileId ?: return
    val pageNum = _workspace.value.currentPageNumber
    val lang = preferences.value.language
    if (!networkMonitor.isCurrentlyOnline()) {
        _workspace.update {
            it.copy(
                statusBannerMessage = if (lang == AppLanguage.AR)
                    "التحليل البصري OCR يتطلب اتصالاً بالإنترنت."
                else "${com.example.core.uiLabel("Vision OCR requires an active internet connection", lang)}."
            )
        }
        return
    }
    val ctx = appContext
    if (ctx != null) {
        viewModelScope.launch(Dispatchers.IO) {
            val pdfFile = localDao.getPdfFileById(fileId) ?: return@launch
            val payload = org.json.JSONObject().apply {
                put("languageCode", lang.code)
                put("modelId", preferences.value.selectedModel.modelId)
                put("pageNumbers", org.json.JSONArray(listOf(pageNum)))
                put("bypassCache", false)
            }
            com.example.domain.background.BackgroundTaskCoordinator.enqueueOrAttachTask(
                context = ctx,
                request = com.example.domain.background.BackgroundTaskRequest(
                    ownerUserId = backgroundOwnerUserId,
                    taskType = com.example.data.local.BackgroundTaskType.DOCUMENT_OCR,
                    subjectId = pdfFile.subjectId,
                    documentId = pdfFile.id,
                    documentName = pdfFile.displayName,
                    scopeKey = "page_$pageNum",
                    titleAr = "قراءة بصرية (OCR) لصفحة $pageNum",
                    titleEn = "Vision OCR — Page $pageNum",
                    initialStageAr = "تمت الجدولة في الخلفية لصفحة $pageNum...",
                    initialStageEn = "Scheduled in background for page $pageNum...",
                    pageRangeCsv = pageNum.toString(),
                    payloadJson = payload.toString(),
                    totalItems = 1,
                    requiresNetwork = true
                ),
                language = lang
            )
            _workspace.update {
                it.copy(
                    statusBannerMessage = if (lang == AppLanguage.AR)
                        "جارٍ تحليل الصفحة $pageNum في الخلفية — يمكنك متابعة الدراسة أو مغادرة التطبيق بأمان."
                    else "${com.example.core.uiLabel("Analyzing page", lang)} $pageNum ${com.example.core.uiLabel("in background — safe to switch apps", lang)}."
                )
            }
        }
        return
    }
    val reqKey = "ocr_page:$fileId:$pageNum"
    if (!requestCoordinator.tryAcquire(reqKey)) return
    viewModelScope.launch {
        val pdfFile = localDao.getPdfFileById(fileId)
        if (pdfFile == null) {
            requestCoordinator.release(reqKey)
            return@launch
        }
        _workspace.update { it.copy(isRunningPageOcr = true, statusBannerMessage = null) }
        try {
            com.example.domain.intelligence.DocumentProcessingCoordinator.withDocumentLock(pdfFile.id) {
                ingestionEngine.runVisionOcrForSinglePage(
                    pdfFile = pdfFile,
                    pageNumber = pageNum,
                    language = lang,
                    selectedModel = preferences.value.selectedModel
                )
            }
            cloudRepo.invalidateSubjectAnalysisCache(pdfFile.subjectId)
            val updatedPage = localDao.getPage(fileId, pageNum)
            refreshExtractionReport(pdfFile.subjectId)
            // Incremental structure refresh: preserves isIndexed on all other pages!
            refreshDocumentIntelligenceStructure(pdfFile.subjectId, forceRebuild = false, targetFileId = pdfFile.id)
            _workspace.update {
                it.copy(isRunningPageOcr = false, currentPageEntity = updatedPage)
            }
        } catch (e: TimeoutCancellationException) {
            AppLogger.e(VM_TAG, "Single page OCR timed out", e)
            _workspace.update {
                it.copy(
                    isRunningPageOcr = false,
                    statusBannerMessage = if (preferences.value.language == AppLanguage.AR)
                        "انتهت مهلة التحليل البصري OCR للصفحة. يرجى المحاولة مرة أخرى."
                    else "${com.example.core.uiLabel("Vision OCR timed out for this page. Please try again")}."
                )
            }
        } catch (e: CancellationException) {
            _workspace.update { it.copy(isRunningPageOcr = false) }
            throw e
        } catch (e: Exception) {
            AppLogger.e(VM_TAG, "Single page OCR failed", e)
            _workspace.update {
                it.copy(
                    isRunningPageOcr = false,
                    statusBannerMessage = formatDetailedError(
                        e,
                        fallbackAr = "تعذّر إجراء التحليل البصري OCR للصفحة.",
                        fallbackEn = "Vision OCR failed for this page."
                    )
                )
            }
        } finally {
            requestCoordinator.release(reqKey)
        }
    }
}

// --- KNOWLEDGE BASE ENGINE ---
internal fun StudySession.buildSubjectKnowledgeBase(forceRefresh: Boolean = false) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val subject = resolveSubjectOrUnfiled(subjectId) ?: return
    val isUnfiled = isUnfiledSubject(subjectId)
    val pinnedUnfiledFileId = if (isUnfiled) {
        _workspace.value.selectedPdfFileId ?: _workspace.value.scopeFileId
    } else null
    val reqKey = if (isUnfiled && !pinnedUnfiledFileId.isNullOrBlank()) "kb:$subjectId:$pinnedUnfiledFileId" else "kb:$subjectId"
    if (!requestCoordinator.tryAcquire(reqKey)) return

    viewModelScope.launch {
        _workspace.update { it.copy(isBuildingKnowledgeBase = true, knowledgeBaseError = null) }
        try {
            val lang = preferences.value.language
            val allFiles = localDao.getPdfFiles(subjectId).let { list ->
                if (isUnfiled && !pinnedUnfiledFileId.isNullOrBlank()) list.filter { it.id == pinnedUnfiledFileId } else list
            }
            val allPages = localDao.getPagesForSubject(subjectId).let { list ->
                if (isUnfiled && !pinnedUnfiledFileId.isNullOrBlank()) list.filter { it.pdfFileId == pinnedUnfiledFileId } else list
            }
            val allChunks = knowledge.chunks(subjectId).let { list ->
                if (isUnfiled && !pinnedUnfiledFileId.isNullOrBlank()) list.filter { it.pdfFileId == pinnedUnfiledFileId } else list
            }
            if (allFiles.isEmpty() && allChunks.isEmpty()) {
                _workspace.update {
                    it.copy(
                        isBuildingKnowledgeBase = false,
                        knowledgeBaseError = if (lang == AppLanguage.AR)
                            "يرجى رفع ملف PDF واحد على الأقل أولاً."
                        else "${com.example.core.uiLabel("Please upload at least one PDF file first", lang)}."
                    )
                }
                return@launch
            }

            val materialHash = ContentHashUtil.computeMaterialHash(allFiles, allPages, scopeFileId = pinnedUnfiledFileId)
            val cacheKey = ContentHashUtil.buildAnalysisCacheKey(
                subjectId = subjectId,
                operationType = "KNOWLEDGE_BASE",
                scopeFileId = pinnedUnfiledFileId,
                materialHash = materialHash,
                focusKey = "",
                languageCode = com.example.core.learningCacheCode
            )

            // Check content-hash cache BEFORE network call (works offline with 0 API requests!)
            if (!forceRefresh && materialHash.isNotBlank()) {
                val cached = cloudRepo.getCompleteAnalysisCache(cacheKey)
                val parsedCached = cached?.let { KnowledgeBaseData.fromJsonString(it.resultJson) }
                if (cached != null && parsedCached != null) {
                    cacheLocalArtifact(
                        subjectId = subjectId,
                        mode = "KNOWLEDGE_BASE",
                        title = cached.title.ifBlank { subject.title },
                        content = cached.resultJson,
                        scopeLabel = if (isUnfiled) (allFiles.firstOrNull()?.displayName ?: "Document") else "Unified"
                    )
                    if (!isUnfiled) {
                        val existingMem = SubjectMemoryData.fromEntity(cloudRepo.getSubjectMemory(subjectId))
                        val mergedMem = SubjectMemoryEngine.mergeFromKnowledgeBase(
                            existing = existingMem,
                            subjectId = subjectId,
                            materialHash = materialHash,
                            kb = parsedCached,
                            pages = allPages
                        )
                        cloudRepo.saveSubjectMemory(mergedMem.toEntity())
                    }
                    recordCacheHitTelemetry(
                        subjectId = subjectId,
                        operationName = "KnowledgeBase",
                        modelId = cached.modelUsed.ifBlank { preferences.value.selectedModel.modelId }
                    )
                    _workspace.update { it.copy(isBuildingKnowledgeBase = false) }
                    return@launch
                }
            }

            // Fast-fail immediately if offline before launching API cascade
            if (!networkMonitor.isCurrentlyOnline()) {
                _workspace.update {
                    it.copy(
                        isBuildingKnowledgeBase = false,
                        knowledgeBaseError = if (lang == AppLanguage.AR)
                            "لا يوجد اتصال بالإنترنت لتحديث المواضيع."
                        else "${com.example.core.uiLabel("No internet connection to build Topics", lang)}."
                    )
                }
                return@launch
            }

            val selectedChunks = RagRetriever.selectRepresentativeChunks(
                allChunks = allChunks,
                maxTotalChars = TaskBudgetProfile.KNOWLEDGE_BASE.maxSourceChars
            )
            val (pdfSources, pageSnapshots) = resolveSelectiveMultimodalContext(
                subjectId = subjectId,
                scopeFileId = pinnedUnfiledFileId,
                files = allFiles,
                pages = allPages,
                chunks = allChunks,
                maxSnapshots = 4
            )
            if (allChunks.isEmpty() && pdfSources.isEmpty()) {
                _workspace.update {
                    it.copy(
                        isBuildingKnowledgeBase = false,
                        knowledgeBaseError = if (lang == AppLanguage.AR)
                            "يرجى رفع ملف PDF واحد على الأقل أولاً."
                        else "${com.example.core.uiLabel("Please upload at least one PDF file first", lang)}."
                    )
                }
                return@launch
            }

            val usedModel = preferences.value.selectedModel
            val kb = aiService.buildKnowledgeBase(
                subjectTitle = if (isUnfiled) (allFiles.firstOrNull()?.displayName ?: subject.title) else subject.title,
                pdfSources = pdfSources,
                pageSnapshots = pageSnapshots,
                chunks = selectedChunks,
                language = lang,
                selectedModel = usedModel
            )
            val kbJson = kb.toJsonString()
            val scopeLabel = if (isUnfiled) (allFiles.firstOrNull()?.displayName ?: "Document") else "Unified"
            cacheLocalArtifact(
                subjectId = subjectId,
                mode = "KNOWLEDGE_BASE",
                title = if (isUnfiled) scopeLabel else subject.title,
                content = kbJson,
                scopeLabel = scopeLabel
            )
            val existingKbId = subjectArtifacts.value.firstOrNull { it.mode == "KNOWLEDGE_BASE" }?.id
            cloudRepo.saveArtifact(
                subjectId = subjectId,
                mode = "KNOWLEDGE_BASE",
                title = if (isUnfiled) scopeLabel else subject.title,
                content = kbJson,
                scopeLabel = scopeLabel,
                existingArtifactId = existingKbId
            )
            if (materialHash.isNotBlank() && (kb.units.isNotEmpty() || kb.concepts.isNotEmpty() || kb.overview.isNotBlank())) {
                cloudRepo.saveAnalysisCache(
                    AiAnalysisCacheEntity(
                        cacheKey = cacheKey,
                        subjectId = subjectId,
                        operationType = "KNOWLEDGE_BASE",
                        scopeFileId = pinnedUnfiledFileId ?: "ALL",
                        materialHash = materialHash,
                        focusKey = "",
                        languageCode = lang.code,
                        title = if (isUnfiled) scopeLabel else subject.title,
                        resultJson = kbJson,
                        modelUsed = usedModel.modelId,
                        isComplete = true
                    )
                )
            }
            if (!isUnfiled) {
                val existingMem = SubjectMemoryData.fromEntity(cloudRepo.getSubjectMemory(subjectId))
                val mergedMem = SubjectMemoryEngine.mergeFromKnowledgeBase(
                    existing = existingMem,
                    subjectId = subjectId,
                    materialHash = materialHash,
                    kb = kb,
                    pages = allPages
                )
                cloudRepo.saveSubjectMemory(mergedMem.toEntity())

                val nextPct = (subject.progressPercent + 15).coerceAtMost(100)
                cloudRepo.updateSubjectProgress(
                    subjectId = subjectId,
                    knowledgeSummary = kb.overview.take(8000),
                    progressPercent = nextPct
                )
                cloudRepo.recordActivity(
                    subjectId = subjectId,
                    subjectTitle = subject.title,
                    activityType = "ANALYZE",
                    detail = if (lang == AppLanguage.AR)
                        "تم بناء المواضيع (${kb.units.size} وحدة، ${kb.concepts.size} مفهوم)"
                    else "${com.example.core.uiLabel("Built Topics", lang)} (${kb.units.size} ${com.example.core.uiLabel("units", lang)}, ${kb.concepts.size} ${com.example.core.uiLabel("concepts", lang)})"
                )
            }
            _workspace.update { it.copy(isBuildingKnowledgeBase = false) }
        } catch (e: TimeoutCancellationException) {
            AppLogger.e(VM_TAG, "Topics timed out", e)
            _workspace.update {
                it.copy(
                    isBuildingKnowledgeBase = false,
                    knowledgeBaseError = if (preferences.value.language == AppLanguage.AR)
                        "انتهت مهلة التحليل بالذكاء الاصطناعي. يرجى المحاولة مرة أخرى."
                    else "${com.example.core.uiLabel("Analysis timed out. Please try again")}."
                )
            }
        } catch (e: CancellationException) {
            _workspace.update { it.copy(isBuildingKnowledgeBase = false) }
            throw e
        } catch (e: Exception) {
            AppLogger.e(VM_TAG, "Topics generation failed", e)
            _workspace.update {
                it.copy(
                    isBuildingKnowledgeBase = false,
                    knowledgeBaseError = formatDetailedError(
                        e,
                        fallbackAr = "فشل بناء المواضيع عبر جيميناي.",
                        fallbackEn = "Failed to build Topics with Gemini."
                    )
                )
            }
        } finally {
            requestCoordinator.release(reqKey)
        }
    }
}

internal fun StudySession.modeStateKey(subjectId: String, mode: StudyMode): String = "$subjectId:${mode.key}"

private fun StudySession.updateModeGenerationState(
    subjectId: String,
    mode: StudyMode,
    isGenerating: Boolean? = null,
    streamingText: String? = null,
    clearStreamingText: Boolean = false,
    error: String? = null,
    clearError: Boolean = false
) {
    val key = modeStateKey(subjectId, mode)
    _workspace.update { state ->
        val nextGenerating = when (isGenerating) {
            true -> state.generatingStudyKeys + key
            false -> state.generatingStudyKeys - key
            null -> state.generatingStudyKeys
        }
        val nextStreaming = when {
            clearStreamingText -> state.streamingStudyTextByKey - key
            streamingText != null -> state.streamingStudyTextByKey + (key to streamingText)
            else -> state.streamingStudyTextByKey
        }
        val nextErrors = when {
            clearError -> state.studyErrorByKey - key
            error != null -> state.studyErrorByKey + (key to error)
            else -> state.studyErrorByKey
        }
        if (state.activeSubjectId == subjectId && state.activeStudyMode == mode) {
            state.copy(
                generatingStudyKeys = nextGenerating,
                streamingStudyTextByKey = nextStreaming,
                studyErrorByKey = nextErrors,
                isGeneratingStudy = key in nextGenerating,
                streamingStudyText = nextStreaming[key],
                studyError = nextErrors[key]
            )
        } else {
            state.copy(
                generatingStudyKeys = nextGenerating,
                streamingStudyTextByKey = nextStreaming,
                studyErrorByKey = nextErrors
            )
        }
    }
}

// --- 9 STUDY MODES ---
internal fun StudySession.selectStudyMode(mode: StudyMode) {
    _workspace.update { state ->
        var nextQuiz = state.activeQuiz
        if (mode == StudyMode.QUIZ && nextQuiz.quiz == null) {
            val savedQuizJson = state.localArtifactsCache[StudyMode.QUIZ.key]?.content
                ?: subjectArtifacts.value.firstOrNull { it.mode == StudyMode.QUIZ.key }?.content
            val parsed = savedQuizJson?.let { GeneratedQuiz.fromJsonString(it) }
            if (parsed != null) {
                nextQuiz = ActiveQuizUiState(quiz = parsed)
            }
        }
        val key = state.activeSubjectId?.let { modeStateKey(it, mode) }
        state.copy(
            activeStudyMode = mode,
            studyError = key?.let { state.studyErrorByKey[it] },
            streamingStudyText = key?.let { state.streamingStudyTextByKey[it] },
            isGeneratingStudy = key != null && key in state.generatingStudyKeys,
            activeQuiz = nextQuiz
        )
    }
}

internal fun StudySession.generateActiveStudyMode(
    comparisonFocus: String = "",
    quizQuestionCount: Int = 8,
    forceRefresh: Boolean = false
) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val subject = resolveSubjectOrUnfiled(subjectId) ?: return
    val mode = _workspace.value.activeStudyMode
    val scopeId = if (isUnfiledSubject(subjectId)) {
        _workspace.value.scopeFileId ?: _workspace.value.selectedPdfFileId
    } else {
        _workspace.value.scopeFileId
    }
    val reqKey = "mode:$subjectId:${mode.key}"
    if (!requestCoordinator.tryAcquire(reqKey)) return

    val scopeLabel = subjectPdfFiles.value.firstOrNull { it.id == scopeId }?.displayName
        ?: if (preferences.value.language == AppLanguage.AR) "جميع الملفات" else com.example.core.uiLabel("All Files")

    val job = viewModelScope.launch {
        updateModeGenerationState(
            subjectId = subjectId,
            mode = mode,
            isGenerating = true,
            clearStreamingText = true,
            clearError = true
        )
        try {
            val academic = preferences.value.academicLanguageConfig
            val lang = preferences.value.language
            val activeModel = preferences.value.selectedModel
            val allFiles = localDao.getPdfFiles(subjectId)
            val allPages = localDao.getPagesForSubject(subjectId)
            val allChunks = knowledge.chunks(subjectId)

            if (allFiles.isEmpty() && allChunks.isEmpty()) {
                updateModeGenerationState(
                    subjectId = subjectId,
                    mode = mode,
                    isGenerating = false,
                    error = if (lang == AppLanguage.AR)
                        "يرجى رفع ملف PDF للمادة أولاً ليتمكن جيميناي من الشرح."
                    else "${com.example.core.uiLabel("Please upload a PDF file first so Gemini can explain it", lang)}."
                )
                return@launch
            }

            val selectedTopicIdsForScope = _workspace.value.selectedStudyTopicIds
            val materialHash = ContentHashUtil.computeMaterialHash(allFiles, allPages, scopeFileId = scopeId)
            val focusKey = when (mode) {
                StudyMode.COMPARISON, StudyMode.EXPLAIN_3D, StudyMode.WHITEBOARD -> comparisonFocus.trim()
                StudyMode.QUIZ -> "${quizQuestionCount}_${academic.examLanguage.code}_${academic.examExplanationLanguage.code}"
                else -> if (selectedTopicIdsForScope.isEmpty()) "" else "topics:${selectedTopicIdsForScope.sorted().joinToString(",")}"
            }
            val cacheKey = ContentHashUtil.buildAnalysisCacheKey(
                subjectId = subjectId,
                operationType = mode.key,
                scopeFileId = scopeId,
                materialHash = materialHash,
                focusKey = focusKey,
                languageCode = com.example.core.learningCacheCode
            )

            // Check content-hash cache BEFORE hitting network or Gemini!
            val totalScopedSourceChars = allChunks
                .filter { scopeId == null || it.pdfFileId == scopeId }
                .sumOf { it.text.length }
            if (!forceRefresh && materialHash.isNotBlank()) {
                val cached = cloudRepo.getCompleteAnalysisCache(cacheKey)
                if (cached != null && cached.resultJson.isNotBlank()) {
                    var cacheSatisfied = false
                    when (mode) {
                        StudyMode.QUIZ -> {
                            val parsedQuiz = GeneratedQuiz.fromJsonString(cached.resultJson)
                            if (parsedQuiz != null) {
                                cacheLocalArtifact(subjectId, mode.key, cached.title, cached.resultJson, scopeLabel)
                                _workspace.update {
                                    it.copy(
                                        activeQuiz = ActiveQuizUiState(
                                            quiz = parsedQuiz,
                                            selectedAnswers = emptyMap(),
                                            submitted = false,
                                            score = 0
                                        )
                                    )
                                }
                                cacheSatisfied = true
                            }
                        }
                        StudyMode.FLASHCARDS -> {
                            if (subjectFlashcards.value.isNotEmpty()) {
                                cacheSatisfied = true
                            }
                        }
                        else -> {
                            // Auto-heal any previously poisoned 1-2 line truncated stub in cache
                            if (isStudyResultComplete(mode, cached.resultJson, totalScopedSourceChars)) {
                                cacheLocalArtifact(subjectId, mode.key, cached.title, cached.resultJson, scopeLabel)
                                if (subjectArtifacts.value.none { it.mode == mode.key }) {
                                    cloudRepo.saveArtifact(
                                        subjectId = subjectId,
                                        mode = mode.key,
                                        title = cached.title.ifBlank { "${mode.key} - $scopeLabel" },
                                        content = cached.resultJson,
                                        scopeLabel = scopeLabel,
                                        existingArtifactId = null
                                    )
                                }
                                cacheSatisfied = true
                            }
                        }
                    }
                    if (cacheSatisfied) {
                        if (!isUnfiledSubject(subjectId)) {
                            val existingMem = SubjectMemoryData.fromEntity(cloudRepo.getSubjectMemory(subjectId))
                            val mergedMem = SubjectMemoryEngine.mergeFromModeResult(
                                existing = existingMem,
                                subjectId = subjectId,
                                materialHash = materialHash,
                                modeKey = mode.key,
                                resultContent = cached.resultJson,
                                pages = allPages
                            )
                            cloudRepo.saveSubjectMemory(mergedMem.toEntity())
                        }
                        recordCacheHitTelemetry(
                            subjectId = subjectId,
                            operationName = "StudyMode:${mode.key}",
                            modelId = cached.modelUsed.ifBlank { activeModel.modelId }
                        )
                        updateModeGenerationState(
                            subjectId = subjectId,
                            mode = mode,
                            isGenerating = false,
                            clearStreamingText = true,
                            clearError = true
                        )
                        return@launch
                    }
                }
            }

            // Offline fast-fail before attempting API calls
            if (!networkMonitor.isCurrentlyOnline()) {
                updateModeGenerationState(
                    subjectId = subjectId,
                    mode = mode,
                    isGenerating = false,
                    error = if (lang == AppLanguage.AR)
                        "لا يوجد اتصال بالإنترنت لتوليد محتوى جديد."
                    else "${com.example.core.uiLabel("No internet connection to generate new content", lang)}."
                )
                return@launch
            }

            val budget = when (mode) {
                StudyMode.SUMMARY -> TaskBudgetProfile.SUMMARY
                StudyMode.SIMPLIFIED -> TaskBudgetProfile.SIMPLIFIED
                StudyMode.EXPLAIN, StudyMode.EXAM_REVIEW -> TaskBudgetProfile.EXPLAIN
                StudyMode.DETAILED -> TaskBudgetProfile.DETAILED
                StudyMode.QA -> TaskBudgetProfile.QA
                StudyMode.COMPARISON -> TaskBudgetProfile.COMPARISON
                StudyMode.QUIZ -> TaskBudgetProfile.QUIZ
                StudyMode.FLASHCARDS -> TaskBudgetProfile.FLASHCARDS
                StudyMode.EXPLAIN_3D -> TaskBudgetProfile.EXPLAIN_3D
                StudyMode.WHITEBOARD -> TaskBudgetProfile.WHITEBOARD
            }

            val selectedChunks = if (comparisonFocus.isNotBlank() &&
                (mode == StudyMode.COMPARISON || mode == StudyMode.EXPLAIN_3D || mode == StudyMode.WHITEBOARD)
            ) {
                RagRetriever.retrieveRelevantChunks(allChunks, comparisonFocus, scopeId, topK = budget.topKChunks)
            } else {
                RagRetriever.selectRepresentativeChunks(allChunks, scopeId, maxTotalChars = budget.maxSourceChars)
            }
            val (pdfSources, pageSnapshots) = resolveSelectiveMultimodalContext(
                subjectId = subjectId,
                scopeFileId = scopeId,
                files = allFiles,
                pages = allPages,
                chunks = allChunks,
                maxSnapshots = 4
            )
            if (allChunks.isEmpty() && pdfSources.isEmpty()) {
                updateModeGenerationState(
                    subjectId = subjectId,
                    mode = mode,
                    isGenerating = false,
                    error = if (lang == AppLanguage.AR)
                        "يرجى رفع ملف PDF للمادة أولاً ليتمكن جيميناي من الشرح."
                    else "${com.example.core.uiLabel("Please upload a PDF file first so Gemini can explain it", lang)}."
                )
                return@launch
            }

            var generatedContentForCache = ""
            var generatedTitleForCache = "${mode.key} - $scopeLabel"
            var cacheShouldBeSaved = false

            when (mode) {
                StudyMode.EXPLAIN, StudyMode.SUMMARY, StudyMode.SIMPLIFIED,
                StudyMode.DETAILED, StudyMode.EXAM_REVIEW -> {
                    val activeFileIdForMem = scopeId ?: _workspace.value.selectedPdfFileId
                    val activeFileNameForMem = allFiles.firstOrNull { it.id == activeFileIdForMem }?.displayName
                    val docMem = activeFileIdForMem?.let { cloudRepo.getDocumentAiMemory(it) }
                    val customMemoryPromptBlock = AiMemoryPromptComposer.composeMemoryPromptBlock(
                        globalConfig = preferences.value.globalAiMemory,
                        documentMemory = docMem,
                        activePdfFileId = activeFileIdForMem,
                        activePdfFileName = activeFileNameForMem,
                        language = lang
                    )

                    val knowledgeTopics = withContext(Dispatchers.IO) {
                        val dao = docIntelligenceDao ?: return@withContext emptyList()
                        if (scopeId != null) {
                            val map = dao.getKnowledgeMapForDocument(scopeId)
                            if (map != null) dao.getTopicsForMap(map.mapId)
                            else dao.getTopicsForSubject(subjectId).filter { it.documentId == scopeId }
                        } else {
                            dao.getTopicsForSubject(subjectId)
                        }
                    }

                    val targetScopeFile = scopeId?.let { id -> allFiles.firstOrNull { it.id == id } }
                    val validSelectedTopics = knowledgeTopics.filter { it.topicId in selectedTopicIdsForScope }
                    val studyScope: com.example.domain.intelligence.DocumentStudyScope = when {
                        targetScopeFile != null && validSelectedTopics.size == 1 -> {
                            val t = validSelectedTopics.first()
                            com.example.domain.intelligence.DocumentStudyScope.SingleTopic(
                                documentId = targetScopeFile.id,
                                documentName = targetScopeFile.displayName,
                                topicId = t.topicId,
                                topicTitle = t.title
                            )
                        }
                        targetScopeFile != null && validSelectedTopics.size > 1 -> {
                            com.example.domain.intelligence.DocumentStudyScope.SelectedTopics(
                                documentId = targetScopeFile.id,
                                documentName = targetScopeFile.displayName,
                                topicIds = validSelectedTopics.map { it.topicId },
                                topicTitles = validSelectedTopics.map { it.title }
                            )
                        }
                        targetScopeFile != null -> {
                            com.example.domain.intelligence.DocumentStudyScope.EntireDocument(
                                documentId = targetScopeFile.id,
                                documentName = targetScopeFile.displayName
                            )
                        }
                        else -> {
                            com.example.domain.intelligence.DocumentStudyScope.EntireSubject(
                                subjectId = subjectId,
                                subjectTitle = subject.title
                            )
                        }
                    }

                    // Persistent background continuation via WorkManager when appContext is available:
                    // survives Home, app switch, screen lock, and Activity destruction!
                    val bgCtx = appContext
                    if (bgCtx != null) {
                        val payload = org.json.JSONObject().apply {
                            put("languageCode", lang.code)
                            put("modelId", activeModel.modelId)
                            put("modeKey", mode.key)
                            put("scopeFileId", scopeId.orEmpty())
                            put("subjectTitle", subject.title)
                            put("forceRefresh", forceRefresh)
                            put("selectedTopicIds", org.json.JSONArray(selectedTopicIdsForScope.toList()))
                        }
                        com.example.domain.background.BackgroundTaskCoordinator.enqueueOrAttachTask(
                            context = bgCtx,
                            request = com.example.domain.background.BackgroundTaskRequest(
                                ownerUserId = backgroundOwnerUserId,
                                taskType = com.example.data.local.BackgroundTaskType.STUDY_MODE_GENERATION,
                                subjectId = subjectId,
                                documentId = scopeId.orEmpty(),
                                documentName = targetScopeFile?.displayName ?: subject.title,
                                scopeKey = "${mode.key}|${scopeId.orEmpty()}|${selectedTopicIdsForScope.sorted().joinToString(",")}",
                                titleAr = "توليد وضع الدراسة (${mode.key}) — ${studyScope.displayLabel}",
                                titleEn = "Study Mode (${mode.key}) — ${studyScope.displayLabel}",
                                initialStageAr = "جارٍ تجهيز خطة الشرح الكامل في الخلفية...",
                                initialStageEn = "Preparing full study generation in background...",
                                payloadJson = payload.toString(),
                                requiresNetwork = true
                            ),
                            language = lang
                        )
                        updateModeGenerationState(
                            subjectId = subjectId,
                            mode = mode,
                            isGenerating = false,
                            clearError = true
                        )
                        _workspace.update {
                            it.copy(
                                statusBannerMessage = if (lang == AppLanguage.AR)
                                    "بدأ التوليد في الخلفية عبر مركز المهام — سيستمر العمل حتى لو غادرت التطبيق."
                                else "${com.example.core.uiLabel("Generation started in Background Task Center — continues even if you leave Knowra", lang)}."
                            )
                        }
                        return@launch
                    }

                    val freshPlan = withContext(Dispatchers.Default) {
                        com.example.domain.intelligence.WholeDocumentStudyEngine.buildStudyPlan(
                            subjectId = subjectId,
                            mode = mode,
                            scope = studyScope,
                            materialHash = materialHash,
                            language = lang,
                            files = allFiles,
                            pages = allPages,
                            chunks = allChunks,
                            knowledgeTopics = knowledgeTopics
                        )
                    }

                    if (freshPlan.units.isEmpty()) {
                        // Fallback for scanned/image-only PDFs that have no extracted text yet
                        var finalContent = ""
                        aiService.streamProseStudyMode(
                            mode = mode,
                            subjectTitle = subject.title,
                            scopeLabel = studyScope.displayLabel,
                            pdfSources = pdfSources,
                            pageSnapshots = pageSnapshots,
                            chunks = selectedChunks,
                            language = lang,
                            selectedModel = activeModel,
                            lazyPageSnapshots = {
                                renderCompactPageSnapshots(subjectId, scopeFileId = scopeId, maxPages = 4)
                            },
                            customMemoryPromptBlock = customMemoryPromptBlock
                        ).collect { partial ->
                            finalContent = partial
                        }
                        val title = "${mode.key} - ${studyScope.displayLabel}"
                        cacheLocalArtifact(subjectId, mode.key, title, finalContent, studyScope.displayLabel)
                        val existingId = subjectArtifacts.value.firstOrNull { it.mode == mode.key }?.id
                        cloudRepo.saveArtifact(subjectId, mode.key, title, finalContent, studyScope.displayLabel, existingId)
                        recordStudyProgress(subject, "STUDY_MODE", mode.key)
                        generatedContentForCache = finalContent
                        generatedTitleForCache = title
                        cacheShouldBeSaved = true
                    } else {
                        val persistedEntity = withContext(Dispatchers.IO) {
                            cloudRepo.getAnyAnalysisCache(freshPlan.ledgerKey)
                        }
                        val sourceLookup = freshPlan.units.associate { it.unitId to it.sourceText }
                        val persistedLedger = persistedEntity?.resultJson?.let { raw ->
                            com.example.domain.intelligence.DocumentStudyCoverageLedger.fromJsonString(raw, sourceLookup)
                        }
                        val startLedger = com.example.domain.intelligence.WholeDocumentStudyEngine.reconcileForResume(
                            freshPlan = freshPlan,
                            persistedLedger = persistedLedger,
                            forceRefresh = forceRefresh
                        )

                        val completedLedger = com.example.domain.intelligence.WholeDocumentStudyEngine.executeOrResume(
                            initialLedger = startLedger,
                            mode = mode,
                            language = lang,
                            onPersistLedger = { updatedLedger ->
                                withContext(Dispatchers.IO) {
                                    cloudRepo.saveResumableAnalysisCache(
                                        AiAnalysisCacheEntity(
                                            cacheKey = updatedLedger.ledgerKey,
                                            subjectId = subjectId,
                                            operationType = com.example.domain.intelligence.WholeDocumentStudyEngine.ledgerOperationType(mode),
                                            scopeFileId = scopeId.orEmpty(),
                                            materialHash = materialHash,
                                            focusKey = updatedLedger.scopeKey,
                                            languageCode = lang.code,
                                            title = "${mode.key} - ${updatedLedger.scopeLabel}",
                                            resultJson = updatedLedger.toJsonString(),
                                            modelUsed = activeModel.modelId,
                                            isComplete = updatedLedger.isFullyCompleted,
                                            updatedAtMillis = System.currentTimeMillis()
                                        )
                                    )
                                }
                            },
                            onProgress = { progress ->
                                _workspace.update {
                                    it.copy(
                                        wholeStudyProgress = progress,
                                        wholeStudyPartialResumeAvailable = false
                                    )
                                }
                            },
                            executeBatch = { unit, unitIndex, totalUnits, priorOutline ->
                                aiService.generateWholeStudyBatch(
                                    mode = mode,
                                    subjectTitle = subject.title,
                                    scopeLabel = studyScope.displayLabel,
                                    unit = unit,
                                    unitIndex = unitIndex,
                                    totalUnits = totalUnits,
                                    priorHeadingsOutline = priorOutline,
                                    language = lang,
                                    selectedModel = activeModel,
                                    customMemoryPromptBlock = customMemoryPromptBlock,
                                    auditContext = com.example.domain.ai.AiCallAuditContext(
                                        documentId = unit.documentId,
                                        documentFingerprint = allFiles.firstOrNull { it.id == unit.documentId }?.contentHash.orEmpty(),
                                        stage = "WHOLE_STUDY_${mode.key}",
                                        pageNumbersCsv = unit.pageNumbers.joinToString(","),
                                        batchIndex = unitIndex
                                    )
                                )
                            },
                            synthesizeIntegratedReview = { _, orderedOutline ->
                                aiService.generateWholeStudyIntegratedRecap(
                                    mode = mode,
                                    scopeLabel = studyScope.displayLabel,
                                    orderedOutline = orderedOutline,
                                    language = lang,
                                    selectedModel = activeModel,
                                    auditContext = com.example.domain.ai.AiCallAuditContext(
                                        documentId = scopeId.orEmpty(),
                                        stage = "WHOLE_STUDY_RECAP_${mode.key}"
                                    )
                                )
                            },
                            repairMissingPages = { unit, missingPages, missingSourceText, _ ->
                                aiService.repairWholeStudyMissingPages(
                                    mode = mode,
                                    subjectTitle = subject.title,
                                    unit = unit,
                                    missingPages = missingPages,
                                    missingSourceText = missingSourceText,
                                    language = lang,
                                    selectedModel = activeModel,
                                    auditContext = com.example.domain.ai.AiCallAuditContext(
                                        documentId = unit.documentId,
                                        documentFingerprint = allFiles.firstOrNull { it.id == unit.documentId }?.contentHash.orEmpty(),
                                        stage = "WHOLE_STUDY_PAGE_REPAIR_${mode.key}",
                                        pageNumbersCsv = missingPages.joinToString(",")
                                    )
                                )
                            }
                        )

                        _workspace.update { it.copy(wholeStudyProgress = null) }

                        if (!completedLedger.isFullyCompleted) {
                            val done = completedLedger.completedUnitsCount
                            val total = completedLedger.totalUnitsCount
                            val partialMsg = if (lang == AppLanguage.AR) {
                                "توقفت المعالجة عند الدفعة ${done + 1} من $total. تم حفظ الدفعات المكتملة ($done/$total) ويمكنك الضغط على استئناف لإكمال الباقي دون إعادة المعالجة."
                            } else {
                                "${com.example.core.uiLabel("Processing paused at batch", lang)} ${done + 1} ${com.example.core.uiLabel("of", lang)} $total. ${com.example.core.uiLabel("Completed batches", lang)} ($done/$total) ${com.example.core.uiLabel("are saved — tap Resume to continue without re-running completed sections", lang)}."
                            }
                            _workspace.update {
                                it.copy(wholeStudyPartialResumeAvailable = done > 0)
                            }
                            updateModeGenerationState(
                                subjectId = subjectId,
                                mode = mode,
                                isGenerating = false,
                                error = partialMsg
                            )
                            return@launch
                        }

                        val finalContent = completedLedger.mergedMarkdown
                        val title = "${mode.key} - ${studyScope.displayLabel}"
                        cacheLocalArtifact(
                            subjectId = subjectId,
                            mode = mode.key,
                            title = title,
                            content = finalContent,
                            scopeLabel = studyScope.displayLabel
                        )
                        val existingId = subjectArtifacts.value.firstOrNull { it.mode == mode.key }?.id
                        cloudRepo.saveArtifact(
                            subjectId = subjectId,
                            mode = mode.key,
                            title = title,
                            content = finalContent,
                            scopeLabel = studyScope.displayLabel,
                            existingArtifactId = existingId
                        )
                        recordStudyProgress(subject, "STUDY_MODE", mode.key)
                        _workspace.update { it.copy(wholeStudyPartialResumeAvailable = false) }
                        generatedContentForCache = finalContent
                        generatedTitleForCache = title
                        cacheShouldBeSaved = true
                    }
                }

                StudyMode.WHITEBOARD -> {
                    val boardJson = aiService.generateWhiteboardLessonJson(
                        subjectTitle = subject.title,
                        scopeLabel = scopeLabel,
                        pdfSources = pdfSources,
                        pageSnapshots = pageSnapshots,
                        chunks = selectedChunks,
                        focusTopic = comparisonFocus,
                        language = lang,
                        selectedModel = activeModel
                    )
                    val title = comparisonFocus.ifBlank { "Smartboard - $scopeLabel" }
                    cacheLocalArtifact(
                        subjectId = subjectId,
                        mode = mode.key,
                        title = title,
                        content = boardJson,
                        scopeLabel = scopeLabel
                    )
                    val existingId = subjectArtifacts.value.firstOrNull { it.mode == mode.key }?.id
                    cloudRepo.saveArtifact(
                        subjectId = subjectId,
                        mode = mode.key,
                        title = title,
                        content = boardJson,
                        scopeLabel = scopeLabel,
                        existingArtifactId = existingId
                    )
                    _workspace.update {
                        it.copy(
                            whiteboardTurns = emptyMap(),
                            whiteboardFeedbackError = null,
                            latestProfessorReplyEventId = null
                        )
                    }
                    recordStudyProgress(subject, "STUDY_MODE", "Professor Smartboard")
                    generatedContentForCache = boardJson
                    generatedTitleForCache = title
                    cacheShouldBeSaved = WhiteboardLesson.fromJson(boardJson) != null
                }

                StudyMode.EXPLAIN_3D -> {
                    val sceneJson = aiService.generate3DExplanationJson(
                        subjectTitle = subject.title,
                        pdfSources = pdfSources,
                        pageSnapshots = pageSnapshots,
                        chunks = selectedChunks,
                        focusTopic = comparisonFocus,
                        language = lang,
                        selectedModel = activeModel
                    )
                    val title = comparisonFocus.ifBlank { "3D - $scopeLabel" }
                    cacheLocalArtifact(
                        subjectId = subjectId,
                        mode = mode.key,
                        title = title,
                        content = sceneJson,
                        scopeLabel = scopeLabel
                    )
                    val existingId = subjectArtifacts.value.firstOrNull { it.mode == mode.key }?.id
                    cloudRepo.saveArtifact(
                        subjectId = subjectId,
                        mode = mode.key,
                        title = title,
                        content = sceneJson,
                        scopeLabel = scopeLabel,
                        existingArtifactId = existingId
                    )
                    recordStudyProgress(subject, "STUDY_MODE", "3D Explanation")
                    generatedContentForCache = sceneJson
                    generatedTitleForCache = title
                    cacheShouldBeSaved = Explanation3DScene.fromJson(sceneJson) != null
                }

                StudyMode.QA -> {
                    val qaJson = aiService.generateQaBankJson(
                        subjectTitle = subject.title,
                        pdfSources = pdfSources,
                        pageSnapshots = pageSnapshots,
                        chunks = selectedChunks,
                        language = lang,
                        selectedModel = activeModel
                    )
                    val title = "Q&A - $scopeLabel"
                    cacheLocalArtifact(
                        subjectId = subjectId,
                        mode = mode.key,
                        title = title,
                        content = qaJson,
                        scopeLabel = scopeLabel
                    )
                    val existingId = subjectArtifacts.value.firstOrNull { it.mode == mode.key }?.id
                    cloudRepo.saveArtifact(
                        subjectId = subjectId,
                        mode = mode.key,
                        title = title,
                        content = qaJson,
                        scopeLabel = scopeLabel,
                        existingArtifactId = existingId
                    )
                    recordStudyProgress(subject, "STUDY_MODE", "Q&A")
                    generatedContentForCache = qaJson
                    generatedTitleForCache = title
                    cacheShouldBeSaved = QaItem.listFromJson(qaJson).isNotEmpty()
                }

                StudyMode.COMPARISON -> {
                    val compJson = aiService.generateComparisonJson(
                        subjectTitle = subject.title,
                        pdfSources = pdfSources,
                        pageSnapshots = pageSnapshots,
                        chunks = selectedChunks,
                        focusTopic = comparisonFocus,
                        language = lang,
                        selectedModel = activeModel
                    )
                    val title = comparisonFocus.ifBlank { "Comparison - $scopeLabel" }
                    cacheLocalArtifact(
                        subjectId = subjectId,
                        mode = mode.key,
                        title = title,
                        content = compJson,
                        scopeLabel = scopeLabel
                    )
                    val existingId = subjectArtifacts.value.firstOrNull { it.mode == mode.key }?.id
                    cloudRepo.saveArtifact(
                        subjectId = subjectId,
                        mode = mode.key,
                        title = title,
                        content = compJson,
                        scopeLabel = scopeLabel,
                        existingArtifactId = existingId
                    )
                    recordStudyProgress(subject, "STUDY_MODE", "Comparison")
                    generatedContentForCache = compJson
                    generatedTitleForCache = title
                    cacheShouldBeSaved = ComparisonTableData.fromJson(compJson) != null
                }

                StudyMode.QUIZ -> {
                    val quiz = aiService.generateQuiz(
                        subjectTitle = subject.title,
                        pdfSources = pdfSources,
                        pageSnapshots = pageSnapshots,
                        chunks = selectedChunks,
                        questionCount = quizQuestionCount,
                        language = lang,
                        examLanguage = academic.examLanguage,
                        examExplanationLanguage = academic.examExplanationLanguage,
                        selectedModel = activeModel
                    )
                    val quizJson = quiz.toJsonString()
                    val title = quiz.quizTitle.ifBlank { "Quiz - $scopeLabel" }
                    cacheLocalArtifact(
                        subjectId = subjectId,
                        mode = mode.key,
                        title = title,
                        content = quizJson,
                        scopeLabel = scopeLabel
                    )
                    val existingId = subjectArtifacts.value.firstOrNull { it.mode == mode.key }?.id
                    cloudRepo.saveArtifact(
                        subjectId = subjectId,
                        mode = mode.key,
                        title = title,
                        content = quizJson,
                        scopeLabel = scopeLabel,
                        existingArtifactId = existingId
                    )
                    _workspace.update {
                        it.copy(
                            activeQuiz = ActiveQuizUiState(
                                quiz = quiz,
                                selectedAnswers = emptyMap(),
                                submitted = false,
                                score = 0
                            )
                        )
                    }
                    generatedContentForCache = quizJson
                    generatedTitleForCache = title
                    cacheShouldBeSaved = quiz.questions.isNotEmpty()
                }

                StudyMode.FLASHCARDS -> {
                    val cards = aiService.generateFlashcards(
                        subjectTitle = subject.title,
                        pdfSources = pdfSources,
                        pageSnapshots = pageSnapshots,
                        chunks = selectedChunks,
                        count = 10,
                        language = lang,
                        selectedModel = activeModel
                    )
                    cloudRepo.addFlashcards(subjectId, cards)
                    recordStudyProgress(subject, "FLASHCARD", "${cards.size} cards")
                    generatedContentForCache = "${cards.size} flashcards"
                    generatedTitleForCache = "Flashcards - $scopeLabel"
                    cacheShouldBeSaved = cards.isNotEmpty()
                }
            }

            if (cacheShouldBeSaved && materialHash.isNotBlank() && generatedContentForCache.isNotBlank()) {
                cloudRepo.saveAnalysisCache(
                    AiAnalysisCacheEntity(
                        cacheKey = cacheKey,
                        subjectId = subjectId,
                        operationType = mode.key,
                        scopeFileId = scopeId ?: "ALL",
                        materialHash = materialHash,
                        focusKey = focusKey,
                        languageCode = lang.code,
                        title = generatedTitleForCache,
                        resultJson = generatedContentForCache,
                        modelUsed = activeModel.modelId,
                        isComplete = true
                    )
                )
                if (!isUnfiledSubject(subjectId)) {
                    val existingMem = SubjectMemoryData.fromEntity(cloudRepo.getSubjectMemory(subjectId))
                    val mergedMem = SubjectMemoryEngine.mergeFromModeResult(
                        existing = existingMem,
                        subjectId = subjectId,
                        materialHash = materialHash,
                        modeKey = mode.key,
                        resultContent = generatedContentForCache,
                        pages = allPages
                    )
                    cloudRepo.saveSubjectMemory(mergedMem.toEntity())
                }
            }

            updateModeGenerationState(
                subjectId = subjectId,
                mode = mode,
                isGenerating = false,
                clearStreamingText = true,
                clearError = true
            )
        } catch (e: IncompleteStreamException) {
            AppLogger.w(VM_TAG, "Study stream interrupted before completion (${e.reason})", e)
            updateModeGenerationState(
                subjectId = subjectId,
                mode = mode,
                isGenerating = false,
                streamingText = e.partialText.ifBlank { null },
                clearStreamingText = e.partialText.isBlank(),
                error = if (preferences.value.language == AppLanguage.AR)
                    "انقطع البث قبل اكتمال الشرح أو التلخيص (${e.reason}). تم إبقاء الجزء الظاهر على الشاشة دون حفظه كملف مكتمل — اضغط «إعادة المحاولة» لإنتاج شرح كامل."
                else
                    "${com.example.core.uiLabel("Response was interrupted before completing")} (${e.reason}). ${com.example.core.uiLabel("Partial output was kept on screen without saving — tap Retry to generate a complete response")}."
            )
        } catch (e: TimeoutCancellationException) {
            AppLogger.e(VM_TAG, "Study generation timed out", e)
            updateModeGenerationState(
                subjectId = subjectId,
                mode = mode,
                isGenerating = false,
                error = if (preferences.value.language == AppLanguage.AR)
                    "انتهت مهلة طلب الذكاء الاصطناعي. يرجى المحاولة مرة أخرى."
                else "${com.example.core.uiLabel("AI request timed out. Please retry")}."
            )
        } catch (e: CancellationException) {
            updateModeGenerationState(subjectId = subjectId, mode = mode, isGenerating = false)
            throw e
        } catch (e: Exception) {
            AppLogger.e(VM_TAG, "Study generation failed", e)
            updateModeGenerationState(
                subjectId = subjectId,
                mode = mode,
                isGenerating = false,
                error = formatDetailedError(
                    e,
                    fallbackAr = "فشل التوليد عبر جيميناي.",
                    fallbackEn = "Failed to generate study content with Gemini."
                )
            )
        } finally {
            requestCoordinator.release(reqKey)
        }
    }
    requestCoordinator.trackJob(reqKey, job)
}

// --- INTERACTIVE PROFESSOR SMARTBOARD DIALOGUE ---
internal fun StudySession.submitWhiteboardStudentTurn(
    slideIndex: Int,
    slide: WhiteboardSlide,
    studentInput: String,
    isStudentQuestion: Boolean
) {
    val trimmed = studentInput.trim()
    if (trimmed.isEmpty()) return
    val subjectId = _workspace.value.activeSubjectId ?: return
    val subject = resolveSubjectOrUnfiled(subjectId) ?: return
    val scopeId = if (isUnfiledSubject(subjectId)) {
        _workspace.value.scopeFileId ?: _workspace.value.selectedPdfFileId
    } else {
        _workspace.value.scopeFileId
    }
    val reqKey = "wb_turn:$subjectId:$slideIndex"
    if (!requestCoordinator.tryAcquire(reqKey)) return

    viewModelScope.launch {
        _workspace.update {
            it.copy(
                isProfessorEvaluating = true,
                whiteboardFeedbackError = null
            )
        }
        try {
            if (!networkMonitor.isCurrentlyOnline()) {
                _workspace.update {
                    it.copy(
                        isProfessorEvaluating = false,
                        whiteboardFeedbackError = if (preferences.value.language == AppLanguage.AR)
                            "لا يوجد اتصال بالإنترنت للتواصل مع الأستاذ."
                        else "${com.example.core.uiLabel("No internet connection to reach the professor")}."
                    )
                }
                return@launch
            }
            val allFiles = localDao.getPdfFiles(subjectId)
            val allPages = localDao.getPagesForSubject(subjectId)
            val allChunks = knowledge.chunks(subjectId)
            val queryForRag = "${slide.title} $trimmed"
            val relevantChunks = RagRetriever.retrieveRelevantChunks(
                allChunks = allChunks,
                query = queryForRag,
                scopeFileId = scopeId,
                topK = 4
            )
            val (pdfSources, pageSnapshots) = resolveSelectiveMultimodalContext(
                subjectId = subjectId,
                scopeFileId = scopeId,
                files = allFiles,
                pages = allPages,
                chunks = allChunks,
                maxSnapshots = 3
            )
            val recentTurns = _workspace.value.whiteboardTurns[slideIndex].orEmpty()

            val feedback = aiService.evaluateWhiteboardStudentTurn(
                subjectTitle = subject.title,
                slide = slide,
                studentInput = trimmed,
                isStudentQuestion = isStudentQuestion,
                recentTurns = recentTurns,
                pdfSources = pdfSources,
                pageSnapshots = pageSnapshots,
                chunks = relevantChunks,
                language = preferences.value.language,
                selectedModel = preferences.value.selectedModel
            )
            val entryId = "wb_${System.currentTimeMillis()}_${slideIndex}"
            val newEntry = WhiteboardInteractionEntry(
                id = entryId,
                studentInput = trimmed,
                isStudentQuestion = isStudentQuestion,
                feedback = feedback
            )
            _workspace.update { state ->
                val updatedList = state.whiteboardTurns[slideIndex].orEmpty() + newEntry
                state.copy(
                    isProfessorEvaluating = false,
                    whiteboardTurns = state.whiteboardTurns + (slideIndex to updatedList),
                    latestProfessorReplyEventId = entryId
                )
            }
        } catch (e: CancellationException) {
            _workspace.update { it.copy(isProfessorEvaluating = false) }
            throw e
        } catch (e: Exception) {
            AppLogger.e(VM_TAG, "Whiteboard professor evaluation failed", e)
            _workspace.update {
                it.copy(
                    isProfessorEvaluating = false,
                    whiteboardFeedbackError = formatDetailedError(
                        e,
                        fallbackAr = "تعذّر تواصل الأستاذ مع Gemini الآن. حاول مجدداً.",
                        fallbackEn = "The professor could not reach Gemini right now. Please try again."
                    )
                )
            }
        } finally {
            requestCoordinator.release(reqKey)
        }
    }
}
