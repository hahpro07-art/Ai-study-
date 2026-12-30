package com.example.ui.viewmodel

import com.example.core.AppLanguage
import com.example.data.remote.StudyMode
import com.example.domain.intelligence.DeepTeachingProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

internal fun StudySession.groupTopics(request: com.example.data.local.TopicGrouping) {
    if (request.roots.firstOrNull()?.subjectId != _workspace.value.activeSubjectId ||
        documentIntelligenceState.value.isIndexing || documentIntelligenceState.value.isTeachingTopic) return
    viewModelScope.launch(Dispatchers.IO) {
        try {
            cloudRepo.groupTopics(request)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            _docIntelControl.update { it.copy(teachingError = if (preferences.value.language == AppLanguage.AR)
                "تعذّر دمج المواضيع. تحقق من الاتصال وحدّث القائمة ثم حاول مجددًا."
                else "${com.example.core.uiLabel("Could not group topics. Check your connection and refresh the list")}.") }
        }
    }
}

internal fun StudySession.removeTopic(request: com.example.data.local.TopicRemoval) {
    if (request.subjectId != _workspace.value.activeSubjectId || documentIntelligenceState.value.isIndexing ||
        documentIntelligenceState.value.isTeachingTopic) return
    viewModelScope.launch(Dispatchers.IO) {
        try {
            val removed = cloudRepo.removeTopic(request)
            _topicPositionsByKey.update { positions ->
                positions.filterValues { it.explanationId !in removed }
            }
            if (_docIntelControl.value.activeExplanationId in removed) dismissActiveTopicExplanation()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            _docIntelControl.update { it.copy(teachingError = if (preferences.value.language == AppLanguage.AR)
                "تعذّر إتمام الحذف. تحقّق من الاتصال وافتح أحدث نسخة ثم حاول مجدداً."
                else "${com.example.core.uiLabel("Could not complete deletion. Check your connection and reopen the latest version")}.") }
        }
    }
}

internal fun StudySession.openCachedTopicExplanation(explanationId: String) {
    val found = documentIntelligenceState.value.cachedExplanations
        .firstOrNull { it.explanationId == explanationId }
    _docIntelControl.update {
        it.copy(
            activeExplanationId = explanationId,
            activeExplanationOverride = found,
            selectedVersionNumber = null,
            teachingError = null
        )
    }
    if (found != null) {
        ensureDuplicateAnalysisForExplanation(found)
    }
}

internal fun StudySession.selectExplanationVersion(versionNumber: Int?) {
    _docIntelControl.update {
        it.copy(selectedVersionNumber = versionNumber)
    }
}

internal fun StudySession.dismissActiveTopicExplanation() {
    _docIntelControl.update {
        it.copy(
            activeExplanationId = null,
            activeExplanationOverride = null,
            selectedVersionNumber = null,
            teachingError = null
        )
    }
}

internal fun StudySession.setIncludeExternalKnowledge(enabled: Boolean) {
    _docIntelControl.update { it.copy(includeExternalKnowledge = enabled) }
}

internal fun StudySession.setHideRepeatedInformation(hide: Boolean) {
    viewModelScope.launch(Dispatchers.IO) {
        prefsRepo.setHideRepeatedInformation(hide)
        onLocalDataMutated()
    }
}

/**
 * Saves the student's active stopping point ("علّم مكان توقفي" / "Mark as My Stopping Point")
 * using stable IDs (`explanationId`, `sectionId`, `subsectionId`, `contentBlockId`).
 * Preserves all previously completed section statuses and triggers cloud backup sync.
 */
internal fun StudySession.markTeachingStoppingPoint(
    explanation: com.example.data.local.TopicExplanationEntity,
    sectionId: String,
    sectionTitle: String,
    sectionIndex: Int,
    subsectionId: String,
    subsectionTitle: String,
    contentBlockId: String,
    positionLabel: String,
    positionIndex: Int
) {
    val dao = docIntelligenceDao ?: return
    viewModelScope.launch(Dispatchers.IO) {
        val existingSections = dao.getSectionProgressForExplanation(explanation.explanationId)
            .associateBy { it.sectionId }
        val (stoppingPoint, updatedSection) = com.example.domain.intelligence.TeachingProgressResolver.buildStoppingPointUpdate(
            explanation = explanation,
            sectionId = sectionId,
            sectionTitle = sectionTitle,
            sectionIndex = sectionIndex,
            subsectionId = subsectionId,
            subsectionTitle = subsectionTitle,
            contentBlockId = contentBlockId,
            positionLabel = positionLabel,
            positionIndex = positionIndex,
            existingSectionProgress = existingSections
        )
        dao.upsertLearningProgress(stoppingPoint)
        dao.upsertSectionProgress(updatedSection)
        onLocalDataMutated()
    }
}

/**
 * Manual toggle to mark a Deep Topic Teaching section as Completed or back to In Progress.
 * Sections are NEVER auto-completed merely on open.
 */
internal fun StudySession.toggleTeachingSectionCompleted(
    explanation: com.example.data.local.TopicExplanationEntity,
    sectionId: String,
    sectionTitle: String,
    sectionIndex: Int,
    completed: Boolean
) {
    val dao = docIntelligenceDao ?: return
    viewModelScope.launch(Dispatchers.IO) {
        val existing = dao.getSectionProgressForExplanation(explanation.explanationId)
            .firstOrNull { it.sectionId == sectionId }
        val updated = com.example.domain.intelligence.TeachingProgressResolver.buildManualSectionCompletionToggle(
            explanation = explanation,
            sectionId = sectionId,
            sectionTitle = sectionTitle,
            sectionIndex = sectionIndex,
            completed = completed,
            existing = existing
        )
        dao.upsertSectionProgress(updated)
        onLocalDataMutated()
    }
}

/**
 * Records a section visit (`NOT_STARTED -> IN_PROGRESS` only; NEVER auto-completes).
 */
internal fun StudySession.markTeachingSectionVisited(
    explanation: com.example.data.local.TopicExplanationEntity,
    sectionId: String,
    sectionTitle: String,
    sectionIndex: Int
) {
    val dao = docIntelligenceDao ?: return
    viewModelScope.launch(Dispatchers.IO) {
        val existing = dao.getSectionProgressForExplanation(explanation.explanationId)
            .firstOrNull { it.sectionId == sectionId }
        if (existing != null && (existing.status == com.example.data.local.TeachingSectionStatus.COMPLETED ||
                existing.status == com.example.data.local.TeachingSectionStatus.IN_PROGRESS)
        ) {
            return@launch
        }
        val updated = com.example.domain.intelligence.TeachingProgressResolver.buildSectionVisitUpdate(
            explanation = explanation,
            sectionId = sectionId,
            sectionTitle = sectionTitle,
            sectionIndex = sectionIndex,
            existing = existing
        )
        dao.upsertSectionProgress(updated)
    }
}

/**
 * Post-generation adjacent-section duplicate analysis with persistent Room caching keyed by
 * `(explanationId, contentHash)`. Runs asynchronously on [Dispatchers.Default] and NEVER
 * blocks teaching generation or alters/deletes original explanation content.
 */
internal fun StudySession.ensureDuplicateAnalysisForExplanation(
    explanation: com.example.data.local.TopicExplanationEntity
) {
    val dao = docIntelligenceDao ?: return
    duplicateAnalysisJob?.cancel()
    duplicateAnalysisJob = viewModelScope.launch(Dispatchers.Default) {
        val parsed = com.example.domain.intelligence.DeepTeachingStructureParser.parse(explanation)
        if (parsed.sections.size < 2) {
            _docIntelControl.update { it.copy(isAnalyzingDuplicates = false) }
            return@launch
        }
        if (analyzedDuplicateHashes[explanation.explanationId] == parsed.contentHash) {
            _docIntelControl.update { it.copy(isAnalyzingDuplicates = false) }
            return@launch
        }
        val cached = withContext(Dispatchers.IO) {
            dao.getCachedDuplicateFindings(explanation.explanationId, parsed.contentHash)
        }
        if (cached.isNotEmpty()) {
            analyzedDuplicateHashes[explanation.explanationId] = parsed.contentHash
            _docIntelControl.update { it.copy(isAnalyzingDuplicates = false) }
            return@launch
        }
        _docIntelControl.update { it.copy(isAnalyzingDuplicates = true) }
        try {
            val findings = com.example.domain.intelligence.AdjacentSectionDuplicateDetector.analyze(
                parsed = parsed,
                subjectId = explanation.subjectId
            )
            withContext(Dispatchers.IO) {
                dao.deleteDuplicateFindingsForExplanation(explanation.explanationId)
                if (findings.isNotEmpty()) {
                    dao.upsertDuplicateFindings(findings)
                }
            }
            analyzedDuplicateHashes[explanation.explanationId] = parsed.contentHash
        } finally {
            _docIntelControl.update { it.copy(isAnalyzingDuplicates = false) }
        }
    }
}

/**
 * Non-destructive incremental Knowledge Base addition for specific page(s)
 * (current page, custom range `36-38`, or missing pages).
 * Never deletes or rebuilds existing KB data; runs cleanly in the background via WorkManager.
 */
internal fun StudySession.addPagesIncrementallyToKnowledgeBase(
    pdfFileId: String,
    pageNumbers: List<Int>,
    generateExplanation: Boolean = false
) {
    val cleanPages = pageNumbers.filter { it > 0 }.distinct().sorted()
    if (cleanPages.isEmpty()) return
    val lang = preferences.value.language
    if (!networkMonitor.isCurrentlyOnline()) {
        _workspace.update {
            it.copy(
                statusBannerMessage = if (lang == AppLanguage.AR)
                    "إضافة الصفحات إلى المواضيع تتطلب اتصالاً بالإنترنت."
                else "${com.example.core.uiLabel("Adding pages to the Topics requires an internet connection", lang)}."
            )
        }
        return
    }

    val ctx = appContext
    if (ctx != null) {
        viewModelScope.launch(Dispatchers.IO) {
            val pdfFile = localDao.getPdfFileById(pdfFileId) ?: return@launch
            val rangeLabel = if (cleanPages.size <= 3) {
                cleanPages.joinToString(",")
            } else {
                "${cleanPages.first()}-${cleanPages.last()} (${cleanPages.size})"
            }
            val payload = org.json.JSONObject().apply {
                put("languageCode", lang.code)
                put("modelId", preferences.value.selectedModel.modelId)
                put("pageNumbers", org.json.JSONArray(cleanPages))
                put("forceReprocess", false)
                put("generateExplanation", generateExplanation)
            }
            com.example.domain.background.BackgroundTaskCoordinator.enqueueOrAttachTask(
                context = ctx,
                request = com.example.domain.background.BackgroundTaskRequest(
                    ownerUserId = backgroundOwnerUserId,
                    taskType = com.example.data.local.BackgroundTaskType.INCREMENTAL_KB_PAGES,
                    subjectId = pdfFile.subjectId,
                    documentId = pdfFile.id,
                    documentName = pdfFile.displayName,
                    scopeKey = cleanPages.joinToString(","),
                    titleAr = "إضافة تزايدية لالمواضيع (ص $rangeLabel)",
                    titleEn = "Incremental KB Add (p. $rangeLabel)",
                    initialStageAr = "جارٍ فحص وإضافة الصفحات ($rangeLabel) دون المساس بالمواضيع الحالية...",
                    initialStageEn = "Adding page(s) ($rangeLabel) incrementally without touching existing KB...",
                    pageRangeCsv = cleanPages.joinToString(","),
                    payloadJson = payload.toString(),
                    totalItems = cleanPages.size,
                    requiresNetwork = true
                ),
                language = lang
            )
            _workspace.update {
                it.copy(
                    statusBannerMessage = if (lang == AppLanguage.AR)
                        "تمت جدولة إضافة الصفحات ($rangeLabel) تزايدياً في الخلفية — لن تُحذف أي بيانات سابقة."
                    else "${com.example.core.uiLabel("Scheduled incremental KB addition for page(s", lang)}) $rangeLabel ${com.example.core.uiLabel("in background", lang)}."
                )
            }
        }
        return
    }

    val engine = docIntelligenceEngine ?: return
    viewModelScope.launch(Dispatchers.IO) {
        val pdfFile = localDao.getPdfFileById(pdfFileId) ?: return@launch
        val pages = localDao.getPagesForSubject(pdfFile.subjectId).filter { it.pdfFileId == pdfFile.id }
        runCatching {
            val res = engine.addPagesIncrementallyToKnowledgeBase(
                pdfFile = pdfFile,
                pages = pages,
                requestedPageNumbers = cleanPages,
                language = lang,
                userSelectedModel = preferences.value.selectedModel
            )
            if (res.addedPages.isNotEmpty()) {
                documentSummaryEngine?.updateSummaryForAffectedPages(
                    pdfFile = pdfFile,
                    pages = pages,
                    affectedPageNumbers = res.addedPages,
                    language = lang,
                    userSelectedModel = preferences.value.selectedModel
                )
            }
        }
    }
}

/**
 * Opens the file's independent Document Summary ("ملخص الملف") instantly with 0 AI calls if
 * already generated and [!forceRegenerate], or generates / updates it in the background.
 */
internal fun StudySession.generateOrOpenDocumentSummary(
    pdfFileId: String? = null,
    forceRegenerate: Boolean = false,
    regenerationReason: String = ""
) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val engine = documentSummaryEngine ?: return
    val lang = preferences.value.language

    viewModelScope.launch(Dispatchers.IO) {
        val allFiles = localDao.getPdfFiles(subjectId)
        val targetFile = allFiles.firstOrNull {
            it.id == (pdfFileId ?: _workspace.value.scopeFileId ?: _workspace.value.selectedPdfFileId)
        } ?: allFiles.firstOrNull() ?: return@launch

        // Zero-cost instant open when a saved Document Summary already exists and regeneration was not requested
        if (!forceRegenerate) {
            val existing = docIntelligenceDao?.getTopicExplanationById(
                com.example.domain.intelligence.DocumentSummaryEngine.summaryExplanationId(targetFile.id)
            ) ?: docIntelligenceDao?.getLatestExplanationForTopicInDocument(
                documentId = targetFile.id,
                topicId = com.example.domain.intelligence.DocumentSummaryEngine.summaryTopicId(targetFile.id),
                workflowType = com.example.domain.intelligence.DocumentSummaryEngine.WORKFLOW_DOCUMENT_SUMMARY
            )
            if (existing != null && existing.languageCode == com.example.core.learningCacheCode && existing.fullMarkdown.isNotBlank() && existing.modelUsed.isNotBlank()) {
                openCachedTopicExplanation(existing.explanationId)
                return@launch
            }
        }

        if (!networkMonitor.isCurrentlyOnline()) {
            _docIntelControl.update {
                it.copy(
                    teachingError = if (lang == AppLanguage.AR) {
                        "إنشاء أو تحديث ملخص الملف يتطلب اتصالاً بالإنترنت."
                    } else {
                        "${com.example.core.uiLabel("Generating or updating the Document Summary requires an internet connection", lang)}."
                    }
                )
            }
            return@launch
        }

        val bgCtx = appContext
        if (bgCtx != null) {
            _docIntelControl.update { it.copy(teachingError = null, selectedVersionNumber = null) }
            val payload = org.json.JSONObject().apply {
                put("languageCode", lang.code)
                put("modelId", preferences.value.selectedModel.modelId)
                put("forceRegenerate", forceRegenerate)
                put("regenerationReason", regenerationReason.trim())
            }
            com.example.domain.background.BackgroundTaskCoordinator.enqueueOrAttachTask(
                context = bgCtx,
                request = com.example.domain.background.BackgroundTaskRequest(
                    ownerUserId = backgroundOwnerUserId,
                    taskType = com.example.data.local.BackgroundTaskType.DOCUMENT_SUMMARY_GENERATION,
                    subjectId = subjectId,
                    documentId = targetFile.id,
                    documentName = targetFile.displayName,
                    scopeKey = "doc_summary_${targetFile.id}",
                    titleAr = if (forceRegenerate) {
                        "تحديث ملخص الملف: ${targetFile.displayName}"
                    } else {
                        "إنشاء ملخص الملف: ${targetFile.displayName}"
                    },
                    titleEn = if (forceRegenerate) {
                        "Refresh Document Summary: ${targetFile.displayName}"
                    } else {
                        "Generate Document Summary: ${targetFile.displayName}"
                    },
                    initialStageAr = "جارٍ تجميع محتوى الملف وبناء ملخص الملف الشامل...",
                    initialStageEn = "Synthesizing whole-document summary from all pages and Knowledge Map...",
                    payloadJson = payload.toString(),
                    totalItems = 1,
                    requiresNetwork = true
                ),
                language = lang
            )
            return@launch
        }

        // Fallback path when appContext == null (unit tests)
        try {
            _docIntelControl.update {
                it.copy(
                    isTeachingTopic = true,
                    teachingError = null,
                    teachingProgress = DeepTeachingProgress(
                        topicTitle = com.example.domain.intelligence.DocumentSummaryEngine.defaultSummaryTitle(lang),
                        currentSection = 1,
                        totalSections = 1,
                        statusLabel = if (lang == AppLanguage.AR) "جارٍ إنشاء ملخص الملف..." else "${com.example.core.uiLabel("Generating Document Summary", lang)}..."
                    )
                )
            }
            val docPages = localDao.getPagesForSubject(subjectId).filter { it.pdfFileId == targetFile.id }
            val summaryEntity = engine.generateOrRefreshDocumentSummary(
                pdfFile = targetFile,
                pages = docPages,
                language = lang,
                userSelectedModel = preferences.value.selectedModel,
                forceRegenerate = forceRegenerate,
                regenerationReason = regenerationReason,
                onProgress = { p ->
                    _docIntelControl.update {
                        it.copy(
                            teachingProgress = DeepTeachingProgress(
                                topicTitle = com.example.domain.intelligence.DocumentSummaryEngine.defaultSummaryTitle(lang),
                                currentSection = p.currentStep,
                                totalSections = p.totalSteps,
                                statusLabel = p.statusLabel
                            )
                        )
                    }
                }
            )
            runCatching { cloudRepo.syncTopicExplanation(summaryEntity) }
            _docIntelControl.update {
                it.copy(
                    isTeachingTopic = false,
                    teachingProgress = null,
                    activeExplanationId = summaryEntity.explanationId,
                    activeExplanationOverride = summaryEntity,
                    selectedVersionNumber = null
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _docIntelControl.update {
                it.copy(
                    isTeachingTopic = false,
                    teachingProgress = null,
                    teachingError = e.localizedMessage ?: "Failed to generate Document Summary"
                )
            }
        }
    }
}

internal fun StudySession.reconcileBackgroundTasks() {
    val ctx = appContext ?: return
    viewModelScope.launch(Dispatchers.IO) {
        com.example.domain.background.BackgroundTaskCoordinator.reconcileInterruptedTasksOnAppStart(
            context = ctx,
            ownerUserId = backgroundOwnerUserId
        )
    }
}

internal fun StudySession.cancelBackgroundTask(taskId: String) {
    val ctx = appContext ?: return
    viewModelScope.launch(Dispatchers.IO) {
        com.example.domain.background.BackgroundTaskCoordinator.cancelTask(ctx, taskId)
    }
}

internal fun StudySession.retryOrResumeBackgroundTask(taskId: String) {
    val ctx = appContext ?: return
    val lang = preferences.value.language
    viewModelScope.launch(Dispatchers.IO) {
        com.example.domain.background.BackgroundTaskCoordinator.retryOrResumeTask(ctx, taskId, lang)
    }
}

internal fun StudySession.dismissBackgroundTask(taskId: String) {
    val ctx = appContext ?: return
    viewModelScope.launch(Dispatchers.IO) {
        com.example.domain.background.BackgroundTaskCoordinator.dismissTaskFromBanner(ctx, taskId)
    }
}

internal fun StudySession.openBackgroundTaskTarget(task: com.example.data.local.BackgroundTaskEntity) {
    openBackgroundTaskTargetByIds(
        subjectId = task.subjectId,
        documentId = task.documentId,
        pageNumber = task.primaryPageNumber,
        resultReferenceId = task.resultReferenceId,
        taskType = task.taskType
    )
}

internal fun StudySession.openBackgroundTaskTargetByIds(
    subjectId: String,
    documentId: String,
    pageNumber: Int?,
    resultReferenceId: String = "",
    taskType: String = ""
) {
    if (subjectId.isNotBlank()) {
        openSubject(
            subjectId = subjectId,
            initialPdfFileId = documentId.takeIf { it.isNotBlank() },
            initialPageNumber = pageNumber?.coerceAtLeast(1)
        )
    } else if (documentId.isNotBlank()) {
        selectPdfFile(
            pdfFileId = documentId,
            pageNumber = pageNumber?.coerceAtLeast(1),
            isExplicitNavigation = true
        )
    }
    if (taskType == com.example.data.local.BackgroundTaskType.STUDY_MODE_GENERATION && resultReferenceId.isNotBlank()) {
        selectStudyMode(StudyMode.fromKey(resultReferenceId))
    } else if (resultReferenceId.isNotBlank() &&
        (taskType == com.example.data.local.BackgroundTaskType.DEEP_TOPIC_TEACHING ||
            taskType == com.example.data.local.BackgroundTaskType.DEEP_TEACH_ALL_FILE_TOPICS ||
            taskType == com.example.data.local.BackgroundTaskType.DOCUMENT_SUMMARY_GENERATION ||
            taskType == com.example.data.local.BackgroundTaskType.COMPLETE_PAGE_EXPLANATION ||
            taskType == com.example.data.local.BackgroundTaskType.INCREMENTAL_KB_PAGES)
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val exp = docIntelligenceDao?.getTopicExplanationById(resultReferenceId)
            if (exp != null) {
                _docIntelControl.update {
                    it.copy(
                        activeExplanationId = exp.explanationId,
                        activeExplanationOverride = exp
                    )
                }
            }
        }
    }
}
