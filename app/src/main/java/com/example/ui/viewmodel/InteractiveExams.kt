package com.example.ui.viewmodel

import com.example.core.AppLanguage
import com.example.core.AppLogger
import com.example.data.ai.ExamDifficulty
import com.example.data.local.PdfFileEntity
import com.example.domain.background.DocumentPipelineSnapshot
import com.example.domain.background.DocumentPipelineStatusResolver
import com.example.domain.exam.BatchedInteractiveExamEngine
import com.example.domain.exam.ExamDifficultyPreset
import com.example.domain.exam.ExamGenerationStatus
import com.example.domain.exam.ExamQuestionMapper
import com.example.domain.exam.ExamSourceValidationResult
import com.example.domain.exam.InteractiveExamSession
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

private fun StudySession.examSessionsDir(): java.io.File? = appContext?.filesDir

internal fun StudySession.openBatchedExamSheet() {
    val activeSubj = _workspace.value.activeSubjectId
    _workspace.update {
        val safeActive = it.activeBatchedExam?.takeIf { s -> s.blueprint.subjectId == activeSubj }
        it.copy(showBatchedExamSheet = true, activeBatchedExam = safeActive, examBatchError = null)
    }
    refreshSavedBatchedExams(activeSubj)
}

internal fun StudySession.closeBatchedExamSheet() {
    _workspace.update { it.copy(showBatchedExamSheet = false) }
}

internal fun StudySession.refreshSavedBatchedExams(targetSubjectId: String? = _workspace.value.activeSubjectId) {
    val baseDir = examSessionsDir() ?: return
    val filterSubject = targetSubjectId?.takeIf { it.isNotBlank() }
    viewModelScope.launch(Dispatchers.IO) {
        val isolated = com.example.domain.exam.BatchedExamStore.loadSessionsForSubject(
            baseDir = baseDir,
            subjectId = filterSubject
        )
        _workspace.update { prev ->
            val currentSubject = prev.activeSubjectId
            val shouldApply = filterSubject == null || currentSubject == null || currentSubject == filterSubject
            if (!shouldApply) prev
            else {
                val refreshedActive = prev.activeBatchedExam?.let { active ->
                    if (filterSubject != null && active.blueprint.subjectId != filterSubject) null
                    else isolated.firstOrNull { it.blueprint.examId == active.blueprint.examId } ?: active
                }
                prev.copy(
                    savedBatchedExams = isolated,
                    activeBatchedExam = refreshedActive
                )
            }
        }
    }
}

private fun StudySession.persistBatchedExamAsync(session: InteractiveExamSession) {
    val baseDir = examSessionsDir() ?: return
    viewModelScope.launch(Dispatchers.IO) {
        runCatching { com.example.domain.exam.BatchedExamStore.saveSession(baseDir, session) }
            .onFailure { err -> AppLogger.w(VM_TAG, "Failed persisting batched exam session", err) }
    }
}

internal fun StudySession.canRegenerateBatchedExam(session: InteractiveExamSession, subjectFiles: List<PdfFileEntity>): Boolean {
    val bp = session.blueprint
    if (bp.subjectId.isBlank() || subjectFiles.none { it.subjectId == bp.subjectId }) return false
    return BatchedInteractiveExamEngine.canRegenerate(
        session = session,
        subjectFiles = subjectFiles,
        hasIndexedChunksForScope = true
    )
}

internal fun StudySession.deleteSavedBatchedExam(examId: String) {
    val baseDir = examSessionsDir() ?: return
    val activeSubject = _workspace.value.activeSubjectId
    viewModelScope.launch(Dispatchers.IO) {
        val match = _workspace.value.savedBatchedExams.firstOrNull { it.blueprint.examId == examId }
        if (match != null && activeSubject != null && match.blueprint.subjectId != activeSubject) return@launch
        com.example.domain.exam.BatchedExamStore.deleteSession(baseDir, examId)
        _workspace.update { prev ->
            prev.copy(
                savedBatchedExams = prev.savedBatchedExams.filterNot { it.blueprint.examId == examId },
                activeBatchedExam = prev.activeBatchedExam?.takeIf { it.blueprint.examId != examId }
            )
        }
    }
}

internal fun StudySession.regenerateBatchedExam(examId: String) {
    val previous = _workspace.value.savedBatchedExams.firstOrNull { it.blueprint.examId == examId }
        ?: _workspace.value.activeBatchedExam?.takeIf { it.blueprint.examId == examId }
        ?: return
    val isAr = preferences.value.language == AppLanguage.AR
    val activeSubject = _workspace.value.activeSubjectId
    if (!activeSubject.isNullOrBlank() && previous.blueprint.subjectId != activeSubject) return

    viewModelScope.launch {
        val subjectFiles = withContext(Dispatchers.IO) { localDao.getPdfFiles(previous.blueprint.subjectId) }
        val scopeId = previous.blueprint.scopeFileId
        val isAll = previous.blueprint.isExplicitAllFilesScope || scopeId.isNullOrBlank()
        val allChunks = withContext(Dispatchers.IO) {
            knowledge.chunks(previous.blueprint.subjectId)
                .filter { isAll || it.pdfFileId == scopeId }
        }
        val topics = docIntelligenceDao?.let { dao ->
            withContext(Dispatchers.IO) {
                if (!isAll && !scopeId.isNullOrBlank()) dao.getTopicsForDocument(scopeId)
                else emptyList()
            }
        }.orEmpty().map { it.title }
        val newBlueprint = BatchedInteractiveExamEngine.buildRegenerateBlueprint(
            previous = previous,
            subjectFiles = subjectFiles,
            availableEvidenceChunkCount = allChunks.size,
            topicTitles = topics
        )
        if (newBlueprint == null) {
            _workspace.update {
                it.copy(
                    examBatchError = if (isAr) "تعذّر إعادة التوليد لأن ملف المصدر الأصلي لم يعد متاحاً."
                    else "${com.example.core.uiLabel("Cannot regenerate because the original source file is no longer available")}."
                )
            }
            return@launch
        }
        startBatchedInteractiveExam(
            subjectId = newBlueprint.subjectId,
            requestedCount = newBlueprint.totalTargetQuestions,
            scopeFileId = newBlueprint.scopeFileId,
            title = newBlueprint.title,
            isExplicitAllFilesScope = newBlueprint.isExplicitAllFilesScope,
            allowedQuestionTypes = newBlueprint.allowedQuestionTypes,
            difficultyPreset = newBlueprint.parsedDifficultyPreset,
            examLanguage = newBlueprint.examLanguage,
            bilingualPair = newBlueprint.bilingualPair
        )
    }
}

internal fun StudySession.startBatchedInteractiveExam(
    subjectId: String,
    requestedCount: Int = 20,
    scopeFileId: String? = null,
    title: String = "",
    weakTopicsOnly: List<String> = emptyList(),
    isExplicitAllFilesScope: Boolean = scopeFileId.isNullOrBlank(),
    allowedQuestionTypes: List<String> = BatchedInteractiveExamEngine.SUPPORTED_QUESTION_TYPES,
    difficultyPreset: ExamDifficultyPreset = ExamDifficultyPreset.MIXED,
    examLanguage: com.example.core.ExamLanguage? = null,
    bilingualPair: com.example.core.BilingualLanguagePair? = null
) {
    val subject = resolveSubjectOrUnfiled(subjectId) ?: return
    val unfiledPinnedScopeId = if (isUnfiledSubject(subjectId)) {
        scopeFileId ?: _workspace.value.selectedPdfFileId
    } else {
        scopeFileId
    }
    val effectiveExplicitAll = if (isUnfiledSubject(subjectId)) false else isExplicitAllFilesScope
    batchedExamJob?.cancel()
    viewModelScope.launch {
        val isAr = preferences.value.language == AppLanguage.AR
        val subjectFiles = withContext(Dispatchers.IO) { localDao.getPdfFiles(subjectId) }
        val allKnownMap = if (!unfiledPinnedScopeId.isNullOrBlank() && subjectFiles.none { it.id == unfiledPinnedScopeId }) {
            val foreign = withContext(Dispatchers.IO) { localDao.getPdfFileById(unfiledPinnedScopeId) }
            if (foreign != null) mapOf(foreign.id to foreign.subjectId) else emptyMap()
        } else emptyMap()

        val validation = BatchedInteractiveExamEngine.validateSourceScope(
            subjectId = subjectId,
            scopeFileId = unfiledPinnedScopeId,
            isExplicitAllFiles = effectiveExplicitAll,
            subjectFiles = subjectFiles,
            allKnownFileSubjectMap = allKnownMap
        )
        if (validation !is ExamSourceValidationResult.Valid) {
            val errorText = when (validation) {
                is ExamSourceValidationResult.CrossSubjectMismatch ->
                    if (isAr) "تم منع تعارض بين المواد: الملف لا ينتمي إلى هذه المادة." else "${com.example.core.uiLabel("Cross-subject mismatch blocked: file does not belong to this subject")}."
                is ExamSourceValidationResult.MissingSourceFile ->
                    if (isAr) "ملف المصدر المحدد غير موجود أو تم حذفه." else "${com.example.core.uiLabel("The selected source file is missing or was deleted")}."
                else ->
                    if (isAr) "أضف ملفات إلى هذه المادة أولاً لتوليد امتحان مسند بالمصادر." else "${com.example.core.uiLabel("Add files to this subject first to generate a grounded exam")}."
            }
            _workspace.update {
                it.copy(showBatchedExamSheet = true, examBatchError = errorText, isGeneratingExamBatch = false)
            }
            return@launch
        }

        val resolvedScopeId = validation.resolvedScopeFileId
        val allChunks = withContext(Dispatchers.IO) {
            knowledge.chunks(subjectId)
                .filter { resolvedScopeId == null || it.pdfFileId == resolvedScopeId }
        }
        val topics = if (weakTopicsOnly.isNotEmpty()) {
            weakTopicsOnly
        } else {
            val intelTopics = docIntelligenceDao?.let { dao ->
                withContext(Dispatchers.IO) {
                    if (!resolvedScopeId.isNullOrBlank()) dao.getTopicsForDocument(resolvedScopeId)
                    else emptyList()
                }
            }.orEmpty().map { it.title }
            intelTopics.ifEmpty { listOf(subject.title) }
        }
        val sourceLabel = if (validation.isExplicitAllFiles) {
            if (isAr) "كل ملفات المادة (${validation.matchedFiles.size})" else "${com.example.core.uiLabel("All files")} (${validation.matchedFiles.size})"
        } else {
            validation.sourceScopeLabel
        }
        val blueprint = BatchedInteractiveExamEngine.buildBlueprint(
            subjectId = subjectId,
            scopeFileId = resolvedScopeId,
            title = title.ifBlank {
                if (isAr) "امتحان ${subject.title} (${requestedCount.coerceIn(1, BatchedInteractiveExamEngine.MAX_QUESTIONS)} سؤال)"
                else "${subject.title} ${com.example.core.uiLabel("Exam")} (${requestedCount.coerceIn(1, BatchedInteractiveExamEngine.MAX_QUESTIONS)} Q)"
            },
            requestedQuestions = requestedCount,
            topicTitles = topics,
            availableEvidenceChunkCount = allChunks.size,
            batchSize = BatchedInteractiveExamEngine.DEFAULT_BATCH_SIZE,
            sourceScopeLabel = sourceLabel,
            isExplicitAllFilesScope = validation.isExplicitAllFiles,
            allowedQuestionTypes = allowedQuestionTypes,
            difficultyPreset = difficultyPreset,
            examLanguage = examLanguage ?: preferences.value.academicLanguageConfig.examLanguage,
            bilingualPair = bilingualPair ?: preferences.value.academicLanguageConfig.bilingualPair
        )
        val initialSession = InteractiveExamSession(blueprint = blueprint)
        examSessionsDir()?.let { baseDir ->
            withContext(Dispatchers.IO) {
                runCatching { BatchedInteractiveExamEngine.saveSessionToFile(baseDir, initialSession) }
            }
        }
        _workspace.update {
            it.copy(
                activeBatchedExam = initialSession,
                savedBatchedExams = (listOf(initialSession) + it.savedBatchedExams.filterNot { s -> s.blueprint.examId == blueprint.examId })
                    .filter { s -> s.blueprint.subjectId == subjectId },
                showBatchedExamSheet = true,
                examBatchError = null,
                isGeneratingExamBatch = false
            )
        }
        generateNextExamBatch(weakTopicsFocus = weakTopicsOnly)
    }
}

internal fun StudySession.generateNextExamBatch(weakTopicsFocus: List<String> = emptyList()) {
    val session = _workspace.value.activeBatchedExam ?: return
    if (_workspace.value.isGeneratingExamBatch) return
    val nextRange = BatchedInteractiveExamEngine.nextBatchRange(session) ?: return
    val subject = resolveSubjectOrUnfiled(session.blueprint.subjectId) ?: return
    val isAr = preferences.value.language == AppLanguage.AR

    if (!networkMonitor.isCurrentlyOnline()) {
        _workspace.update {
            it.copy(
                isGeneratingExamBatch = false,
                examBatchError = if (isAr) "لا يوجد اتصال بالإنترنت لتوليد دفعة الأسئلة التالية. تم حفظ تقدمك."
                else "${com.example.core.uiLabel("No internet connection to generate the next batch. Your progress is saved")}."
            )
        }
        return
    }

    _workspace.update { it.copy(isGeneratingExamBatch = true, examBatchError = null) }
    // Persist synchronously-first and enqueue via Phase 1 WorkManager infrastructure for durable multi-batch execution
    val bgCtx = appContext
    if (bgCtx != null) {
        viewModelScope.launch {
            val baseDir = examSessionsDir()
            if (baseDir != null) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        BatchedInteractiveExamEngine.saveSessionToFile(
                            baseDir,
                            session.copy(
                                blueprint = session.blueprint.copy(
                                    generationStatus = ExamGenerationStatus.GENERATING.storageKey,
                                    lastGenerationError = ""
                                )
                            )
                        )
                    }
                }
            }
            val payload = org.json.JSONObject().apply {
                put("examId", session.blueprint.examId)
                put("subjectTitle", subject.title)
                put("singleBatchOnly", false)
                put("weakTopicsFocus", org.json.JSONArray(weakTopicsFocus))
            }
            val enqueueResult = try {
                com.example.domain.background.BackgroundTaskCoordinator.enqueueOrAttachTask(
                    context = bgCtx,
                    request = com.example.domain.background.BackgroundTaskRequest(
                        ownerUserId = backgroundOwnerUserId,
                        taskType = com.example.data.local.BackgroundTaskType.EXAM_BATCH_GENERATION,
                        subjectId = session.blueprint.subjectId,
                        documentId = session.blueprint.scopeFileId.orEmpty(),
                        documentName = session.blueprint.sourceScopeLabel.ifBlank { subject.title },
                        scopeKey = session.blueprint.examId,
                        titleAr = "توليد امتحان: ${session.blueprint.title}",
                        titleEn = "Generating exam: ${session.blueprint.title}",
                        initialStageAr = "جارٍ توليد الأسئلة في الخلفية...",
                        initialStageEn = "Generating exam questions in background...",
                        payloadJson = payload.toString(),
                        totalItems = session.blueprint.totalTargetQuestions,
                        requiresNetwork = true
                    ),
                    language = preferences.value.language
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.w(VM_TAG, "Could not enqueue exam generation", e)
                null
            }
            if (enqueueResult != null) {
                if (_workspace.value.activeBatchedExam?.blueprint?.examId != session.blueprint.examId) return@launch
                _workspace.update {
                    it.copy(
                        isGeneratingExamBatch = true,
                        examBatchError = null,
                        activeBatchedExam = it.activeBatchedExam?.let { s ->
                            if (s.blueprint.examId == session.blueprint.examId) {
                                s.copy(
                                    blueprint = s.blueprint.copy(
                                        generationStatus = ExamGenerationStatus.GENERATING.storageKey,
                                        lastGenerationError = ""
                                    )
                                )
                            } else s
                        }
                    )
                }
                // Observe persisted generation until the worker reaches a terminal state.
                observeExamGeneration(session, enqueueResult.taskId)
                return@launch
            }
            val paused = session.copy(blueprint = session.blueprint.copy(
                generationStatus = ExamGenerationStatus.PAUSED_RETRYABLE.storageKey
            ))
            persistBatchedExamAsync(paused)
            _workspace.update { prev ->
                if (prev.activeBatchedExam?.blueprint?.examId != session.blueprint.examId) prev
                else prev.copy(activeBatchedExam = paused, isGeneratingExamBatch = false,
                    examBatchError = if (isAr) "تعذّر بدء إنشاء الاختبار. حاول مجدداً."
                        else com.example.core.uiLabel("Could not start exam generation. Please try again."))
            }
        }
        return
    }

    batchedExamJob?.cancel()
    batchedExamJob = viewModelScope.launch {
        _workspace.update { it.copy(isGeneratingExamBatch = true, examBatchError = null) }
        try {
            val batchSizeNeeded = (nextRange.last - nextRange.first + 1)
                .coerceAtMost(BatchedInteractiveExamEngine.SUB_BATCH_MAX_SIZE)
                .coerceAtLeast(1)
            val allChunks = withContext(Dispatchers.IO) {
                knowledge.chunks(session.blueprint.subjectId)
                    .filter { session.blueprint.scopeFileId.isNullOrBlank() || it.pdfFileId == session.blueprint.scopeFileId }
            }
            if (allChunks.isEmpty()) {
                throw IllegalStateException(
                    if (isAr) "لا يوجد نص قابل للقراءة في الملف بعد. انتظر اكتمال معالجة الملف أو أعد استخراج النص."
                    else "${com.example.core.uiLabel("No indexed study chunks available yet to generate grounded questions")}."
                )
            }
            val batchIndex = (nextRange.first - 1) / BatchedInteractiveExamEngine.SUB_BATCH_MAX_SIZE
            val windowSize = 18.coerceAtMost(allChunks.size)
            val startOffset = (batchIndex * windowSize) % allChunks.size
            val rotatedChunks = (0 until windowSize).map { i -> allChunks[(startOffset + i) % allChunks.size] }
            val suppliedSources = rotatedChunks.map { it.fileName to it.pageNumber }.distinct()
            val difficulty = when (session.blueprint.parsedDifficultyPreset) {
                ExamDifficultyPreset.EASY -> ExamDifficulty.EASY
                ExamDifficultyPreset.MEDIUM -> ExamDifficulty.MEDIUM
                ExamDifficultyPreset.HARD -> ExamDifficulty.HARD
                ExamDifficultyPreset.MIXED -> when (batchIndex % 3) {
                    0 -> ExamDifficulty.MEDIUM
                    1 -> ExamDifficulty.EASY
                    else -> ExamDifficulty.HARD
                }
            }
            val academic = preferences.value.academicLanguageConfig
            val allowedTypes = session.blueprint.allowedQuestionTypes.toSet()
            val generated = aiService.generateQuiz(
                subjectTitle = subject.title,
                pdfSources = emptyList(),
                pageSnapshots = emptyList(),
                chunks = rotatedChunks,
                questionCount = batchSizeNeeded,
                language = preferences.value.language,
                selectedModel = preferences.value.selectedModel,
                difficulty = difficulty,
                weakTopicsFocus = weakTopicsFocus,
                examLanguage = session.blueprint.examLanguage ?: academic.examLanguage,
                examExplanationLanguage = academic.examExplanationLanguage,
                bilingualPair = session.blueprint.bilingualPair ?: academic.bilingualPair,
                choiceTypes = allowedTypes,
                previousQuestions = session.questions.map { it.questionText }
            )
            val mappedQuestions = ExamQuestionMapper.mapBatch(
                generated, session.blueprint.examId, nextRange.first, subject.title,
                difficulty, allowedTypes, suppliedSources
            )

            val currentLatest = _workspace.value.activeBatchedExam ?: return@launch
            if (currentLatest.blueprint.examId != session.blueprint.examId) return@launch
            val updated = BatchedInteractiveExamEngine.appendBatch(currentLatest, mappedQuestions)
            val addedCount = updated.questions.size - currentLatest.questions.size
            _workspace.update {
                it.copy(
                    activeBatchedExam = updated,
                    isGeneratingExamBatch = false,
                    examBatchError = if (addedCount == 0) {
                        if (isAr) "لم تتوفر أسئلة جديدة غير مكررة في هذه الدفعة. يمكنك حل الأسئلة المتاحة الآن."
                        else "${com.example.core.uiLabel("No new unique questions were returned in this batch. You can proceed with the available questions")}."
                    } else null
                )
            }
            persistBatchedExamAsync(updated)
            refreshSavedBatchedExams(updated.blueprint.subjectId)
        } catch (e: CancellationException) {
            _workspace.update { it.copy(isGeneratingExamBatch = false) }
            throw e
        } catch (e: Exception) {
            AppLogger.e(VM_TAG, "Batched exam generation failed", e)
            _workspace.update {
                it.copy(
                    isGeneratingExamBatch = false,
                    examBatchError = formatDetailedError(
                        e,
                        fallbackAr = "تعذّر توليد دفعة الأسئلة التالية. تقدمك محفوظ ويمكنك الاستئناف.",
                        fallbackEn = "Could not generate the next question batch. Your progress is saved."
                    )
                )
            }
        }
    }
}

private fun StudySession.observeExamGeneration(session: InteractiveExamSession, taskId: String) {
    val ctx = appContext ?: return
    val examId = session.blueprint.examId
    val file = File(File(ctx.filesDir, "interactive_exams"), "$examId.json")
    val dao = com.example.data.local.StudyLocalDatabase.getInstance(ctx).backgroundTaskDao()
    batchedExamJob?.cancel()
    batchedExamJob = viewModelScope.launch(Dispatchers.IO) {
        try {
            while (_workspace.value.activeBatchedExam?.blueprint?.examId == examId) {
                val task = dao.getTaskById(taskId)
                val disk = BatchedInteractiveExamEngine.loadSessionFromFile(file)
                val latest = if (task?.isActive != true && disk != null && disk.blueprint.parsedGenerationStatus == ExamGenerationStatus.GENERATING) {
                    disk.copy(blueprint = disk.blueprint.copy(
                        generationStatus = ExamGenerationStatus.PAUSED_RETRYABLE.storageKey,
                        lastGenerationError = task?.errorMessage.orEmpty()
                    ))
                } else disk
                val status = latest?.blueprint?.parsedGenerationStatus
                val busy = task?.isActive == true &&
                    status != ExamGenerationStatus.COMPLETED && status != ExamGenerationStatus.PARTIAL_WARNING &&
                    status != ExamGenerationStatus.SOURCE_MISSING
                _workspace.update { prev ->
                    if (prev.activeBatchedExam?.blueprint?.examId != examId) return@update prev
                    val current = prev.activeBatchedExam ?: return@update prev
                    val merged = latest?.takeIf { !current.isSubmitted && it.generatedCount >= current.generatedCount }?.copy(
                        selectedAnswersByIndex = current.selectedAnswersByIndex,
                        flaggedIndices = current.flaggedIndices,
                        currentIndex = current.currentIndex
                    ) ?: current
                    prev.copy(
                        activeBatchedExam = merged,
                        savedBatchedExams = prev.savedBatchedExams.map { if (it.blueprint.examId == examId) merged else it },
                        isGeneratingExamBatch = busy,
                        examBatchError = merged.blueprint.lastGenerationError.takeIf { !busy && it.isNotBlank() }
                    )
                }
                if (!busy) break
                delay(1500L)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.w(VM_TAG, "Could not observe exam generation", e)
            _workspace.update { prev ->
                if (prev.activeBatchedExam?.blueprint?.examId == examId) prev.copy(
                    isGeneratingExamBatch = false,
                    activeBatchedExam = prev.activeBatchedExam?.let {
                        it.copy(blueprint = it.blueprint.copy(generationStatus = ExamGenerationStatus.PAUSED_RETRYABLE.storageKey))
                    }
                ) else prev
            }
        }
    }
}

internal fun StudySession.selectBatchedExamAnswer(questionIndex: Int, selectedIndices: Set<Int>) {
    if (_workspace.value.isGeneratingExamBatch) return
    val current = _workspace.value.activeBatchedExam ?: return
    val updated = BatchedInteractiveExamEngine.recordAnswer(current, questionIndex, selectedIndices)
    _workspace.update { it.copy(activeBatchedExam = updated) }
    persistBatchedExamAsync(updated)
}

internal fun StudySession.toggleBatchedExamFlag(questionIndex: Int) {
    if (_workspace.value.isGeneratingExamBatch) return
    val current = _workspace.value.activeBatchedExam ?: return
    val updated = BatchedInteractiveExamEngine.toggleFlag(current, questionIndex)
    _workspace.update { it.copy(activeBatchedExam = updated) }
    persistBatchedExamAsync(updated)
}

internal fun StudySession.navigateBatchedExamIndex(index: Int) {
    if (_workspace.value.isGeneratingExamBatch) return
    val current = _workspace.value.activeBatchedExam ?: return
    val clamped = index.coerceIn(0, (current.questions.size - 1).coerceAtLeast(0))
    val updated = current.copy(currentIndex = clamped, updatedAtMillis = System.currentTimeMillis())
    _workspace.update { it.copy(activeBatchedExam = updated) }
    persistBatchedExamAsync(updated)
}

internal fun StudySession.submitBatchedExam() {
    if (_workspace.value.isGeneratingExamBatch) return
    val current = _workspace.value.activeBatchedExam ?: return
    val activeSubject = _workspace.value.activeSubjectId
    if (!activeSubject.isNullOrBlank() && current.blueprint.subjectId != activeSubject) return
    val graded = BatchedInteractiveExamEngine.submitAndGrade(current)
    _workspace.update { it.copy(activeBatchedExam = graded) }
    persistBatchedExamAsync(graded)
    refreshSavedBatchedExams(graded.blueprint.subjectId)
    onLocalDataMutated()
}

internal fun StudySession.retestWeakBatchedExamTopics() {
    val current = _workspace.value.activeBatchedExam ?: return
    val weakTopics = current.weakTopicWrongCounts.entries
        .sortedByDescending { it.value }
        .map { it.key }
    if (weakTopics.isEmpty()) return
    startBatchedInteractiveExam(
        subjectId = current.blueprint.subjectId,
        requestedCount = (weakTopics.size * 5).coerceIn(10, 30),
        scopeFileId = current.blueprint.scopeFileId,
        title = if (preferences.value.language == AppLanguage.AR) "إعادة اختبار نقاط الضعف" else com.example.core.uiLabel("Weak Topics Retest"),
        weakTopicsOnly = weakTopics,
        isExplicitAllFilesScope = current.blueprint.isExplicitAllFilesScope || current.blueprint.scopeFileId.isNullOrBlank(),
        allowedQuestionTypes = current.blueprint.allowedQuestionTypes,
        difficultyPreset = current.blueprint.parsedDifficultyPreset,
        examLanguage = current.blueprint.examLanguage,
        bilingualPair = current.blueprint.bilingualPair
    )
}

internal fun StudySession.resumeSavedBatchedExam(examId: String) {
    val activeSubject = _workspace.value.activeSubjectId
    val match = _workspace.value.savedBatchedExams.firstOrNull {
        it.blueprint.examId == examId && (activeSubject.isNullOrBlank() || it.blueprint.subjectId == activeSubject)
    } ?: return
    _workspace.update {
        it.copy(
            activeBatchedExam = match,
            showBatchedExamSheet = true,
            examBatchError = null,
            isGeneratingExamBatch = false
        )
    }
    val ctx = appContext ?: return
    viewModelScope.launch {
        val uniqueKey = com.example.domain.background.BackgroundTaskCoordinator.buildUniqueWorkKey(
            ownerUserId = backgroundOwnerUserId,
            taskType = com.example.data.local.BackgroundTaskType.EXAM_BATCH_GENERATION,
            subjectId = match.blueprint.subjectId,
            documentId = match.blueprint.scopeFileId.orEmpty(),
            scopeKey = examId
        )
        val task = withContext(Dispatchers.IO) {
            com.example.data.local.StudyLocalDatabase.getInstance(ctx).backgroundTaskDao()
                .getActiveTaskByUniqueKey(backgroundOwnerUserId, uniqueKey)
        }
        if (_workspace.value.activeBatchedExam?.blueprint?.examId != examId) return@launch
        if (task != null) {
            _workspace.update { it.copy(isGeneratingExamBatch = true) }
            observeExamGeneration(match, task.taskId)
        } else {
            val disk = withContext(Dispatchers.IO) {
                BatchedInteractiveExamEngine.loadSessionFromFile(File(File(ctx.filesDir, "interactive_exams"), "$examId.json"))
            } ?: match
            val recovered = if (disk.blueprint.parsedGenerationStatus == ExamGenerationStatus.GENERATING) {
                disk.copy(blueprint = disk.blueprint.copy(generationStatus = ExamGenerationStatus.PAUSED_RETRYABLE.storageKey))
            } else disk
            _workspace.update { prev ->
                if (prev.activeBatchedExam?.blueprint?.examId == examId) prev.copy(activeBatchedExam = recovered, isGeneratingExamBatch = false)
                else prev
            }
        }
    }
}

/**
 * Live stream of truthful 8-state [DocumentPipelineSnapshot] diagnostics for every active
 * file in [subjectId], exposing partial search readiness and real page counts immediately.
 */
internal fun StudySession.observeDocumentPipelineSnapshots(subjectId: String): Flow<List<DocumentPipelineSnapshot>> {
    val intelDao = docIntelligenceDao
    return if (intelDao == null) {
        localDao.observePdfFiles(subjectId).map { files ->
            files.map { file ->
                DocumentPipelineStatusResolver.resolveSnapshot(
                    documentId = file.id,
                    subjectId = file.subjectId,
                    documentName = file.displayName,
                    filePageCount = file.pageCount
                )
            }
        }
    } else {
        kotlinx.coroutines.flow.combine(
            localDao.observePdfFiles(subjectId),
            intelDao.observeProcessingJobsForSubject(subjectId),
            intelDao.observePageCheckpointsForSubject(subjectId),
            intelDao.observeCoverageForSubject(subjectId),
            backgroundTasks
        ) { files, jobs, checkpoints, coverages, tasks ->
            val jobsByDoc = jobs.associateBy { it.documentId }
            val checkpointsByDoc = checkpoints.groupBy { it.documentId }
            val coverageByDoc = coverages.associateBy { it.documentId }
            val latestTaskByDoc = tasks
                .filter { it.subjectId == subjectId && it.documentId.isNotBlank() }
                .groupBy { it.documentId }
                .mapValues { (_, list) -> list.maxByOrNull { it.updatedAtMillis } }

            files.map { file ->
                val task = latestTaskByDoc[file.id]
                DocumentPipelineStatusResolver.resolveSnapshot(
                    documentId = file.id,
                    subjectId = file.subjectId,
                    documentName = file.displayName,
                    filePageCount = file.pageCount,
                    job = jobsByDoc[file.id],
                    checkpoints = checkpointsByDoc[file.id].orEmpty(),
                    coverage = coverageByDoc[file.id],
                    activeTaskStatus = task?.status,
                    activeTaskError = task?.errorMessage.orEmpty()
                )
            }
        }
    }
}
