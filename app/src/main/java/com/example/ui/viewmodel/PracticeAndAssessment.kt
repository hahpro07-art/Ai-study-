package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.core.AppLanguage
import com.example.core.AppLogger
import com.example.data.ai.ExamDifficulty
import com.example.data.ai.ExamFeedbackMode
import com.example.data.ai.GeneratedQuiz
import com.example.data.ai.HomeworkSubjectTag
import com.example.data.ai.TutorTeachingStyle
import com.example.data.local.AiAnalysisCacheEntity
import com.example.data.local.HomeworkSolutionEntity
import com.example.data.remote.StudyFlashcard
import com.example.domain.ai.ContentHashUtil
import com.example.domain.ai.SubjectMemoryData
import com.example.domain.ai.SubjectMemoryEngine
import com.example.domain.ai.TaskBudgetProfile
import com.example.domain.pdf.MultiFormatDocumentExtractor
import com.example.domain.rag.RagRetriever
import com.example.domain.study.RecallQuality
import com.example.domain.study.StudyQuizGrader
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun StudySession.consumeLatestProfessorReplyEvent() {
    _workspace.update { it.copy(latestProfessorReplyEventId = null) }
}

// --- INTERACTIVE QUIZ ---
internal fun StudySession.setQuizAnswer(questionId: Int, answer: String) {
    _workspace.update { state ->
        if (state.activeQuiz.submitted) return@update state
        state.copy(
            activeQuiz = state.activeQuiz.copy(
                selectedAnswers = state.activeQuiz.selectedAnswers + (questionId to answer)
            )
        )
    }
}

internal fun StudySession.submitActiveQuiz() {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val subject = resolveSubjectOrUnfiled(subjectId) ?: return
    val quizState = _workspace.value.activeQuiz
    val quiz = quizState.quiz ?: return
    if (quizState.submitted) return

    val (correct, topicStats) = StudyQuizGrader.grade(quiz.questions, quizState.selectedAnswers)

    _workspace.update {
        it.copy(
            activeQuiz = it.activeQuiz.copy(
                submitted = true,
                score = correct,
                topicAccuracyMap = topicStats
            )
        )
    }

    viewModelScope.launch {
        val total = quiz.questions.size.coerceAtLeast(1)
        val pct = (correct * 100) / total
        val summary = if (preferences.value.language == AppLanguage.AR)
            "أجاب على $correct من $total بشكل صحيح"
        else "${com.example.core.uiLabel("Scored")} $correct/$total ($pct%)"
        cloudRepo.recordQuizResult(subjectId, quiz.quizTitle, correct, total, summary)
        cloudRepo.recordTopicMasteryBatch(subjectId, topicStats)
        recordStudyProgress(subject, "QUIZ", "${quiz.quizTitle} ($pct%)")
        onLocalDataMutated()
    }
}

internal fun StudySession.resetQuiz() {
    _workspace.update { it.copy(activeQuiz = ActiveQuizUiState()) }
}

// --- FLASHCARDS & SM-2 SPACED REPETITION ---
internal fun StudySession.toggleFlashcardMastery(card: StudyFlashcard, mastered: Boolean) {
    viewModelScope.launch {
        cloudRepo.updateFlashcardMastery(card.id, mastered, card.reviewCount + 1)
        onLocalDataMutated()
    }
}

internal fun StudySession.rateFlashcardSm2(cardId: String, quality: RecallQuality) {
    viewModelScope.launch {
        cloudRepo.rateFlashcardSm2(cardId, quality)
        onLocalDataMutated()
    }
}

internal fun StudySession.setTutorTeachingStyle(style: TutorTeachingStyle) {
    _workspace.update { it.copy(tutorTeachingStyle = style) }
}

// --- TIMED EXAM LAB & WEAK-TOPIC REMEDIATION ---
internal fun StudySession.generateTimedExam(
    subjectId: String,
    questionCount: Int,
    difficulty: ExamDifficulty,
    timerMinutes: Int,
    feedbackMode: ExamFeedbackMode,
    weakTopicsOnly: Boolean = false,
    examLanguage: com.example.core.ExamLanguage? = null
) {
    val subject = resolveSubjectOrUnfiled(subjectId) ?: return
    if (examGenerationJob?.isActive == true && _examLabState.value.subjectId == subjectId) return
    cancelExamJobs()
    examGenerationJob = viewModelScope.launch {
        _examLabState.value = ActiveQuizUiState(
            subjectId = subjectId,
            difficulty = difficulty,
            timerMinutes = timerMinutes,
            remainingSeconds = timerMinutes * 60,
            feedbackMode = feedbackMode,
            isGenerating = true
        )
        try {
            val defaults = preferences.value.academicLanguageConfig
            val academic = defaults.copy(examLanguage = examLanguage ?: defaults.examLanguage)
            val lang = preferences.value.language
            val activeModel = preferences.value.selectedModel
            val allFiles = localDao.getPdfFiles(subjectId)
            val allPages = localDao.getPagesForSubject(subjectId)
            val allChunks = knowledge.chunks(subjectId)

            if (allFiles.isEmpty() && allChunks.isEmpty()) {
                _examLabState.update {
                    it.copy(
                        isGenerating = false,
                        errorMessage = if (lang == AppLanguage.AR)
                            "يرجى رفع ملف دراسي واحد على الأقل لهذه المادة أولاً."
                        else "${com.example.core.uiLabel("Please upload at least one study document to this subject first", lang)}."
                    )
                }
                return@launch
            }

            val materialHash = ContentHashUtil.computeMaterialHash(allFiles, allPages, scopeFileId = null)
            val focusKey = "${questionCount}_${difficulty.name}_${if (weakTopicsOnly) "WEAK" else "ALL"}_" +
                "${academic.examLanguage.code}_${academic.examExplanationLanguage.code}"
            val cacheKey = ContentHashUtil.buildAnalysisCacheKey(
                subjectId = subjectId,
                operationType = "TIMED_EXAM",
                scopeFileId = null,
                materialHash = materialHash,
                focusKey = focusKey,
                languageCode = lang.code
            )

            if (!weakTopicsOnly && materialHash.isNotBlank()) {
                val cached = cloudRepo.getCompleteAnalysisCache(cacheKey)
                val parsedQuiz = cached?.let { GeneratedQuiz.fromJsonString(it.resultJson) }
                if (cached != null && parsedQuiz != null && parsedQuiz.questions.size == questionCount) {
                    recordCacheHitTelemetry(
                        subjectId = subjectId,
                        operationName = "TimedExam",
                        modelId = cached.modelUsed.ifBlank { activeModel.modelId }
                    )
                    currentCoroutineContext().ensureActive()
                    _examLabState.update {
                        it.copy(
                            quiz = parsedQuiz,
                            isGenerating = false,
                            errorMessage = null,
                            remainingSeconds = timerMinutes * 60
                        )
                    }
                    if (timerMinutes > 0) {
                        startExamCountdown()
                    }
                    return@launch
                }
            }

            if (!networkMonitor.isCurrentlyOnline()) {
                _examLabState.update {
                    it.copy(
                        isGenerating = false,
                        errorMessage = if (lang == AppLanguage.AR)
                            "لا يوجد اتصال بالإنترنت لإنشاء الامتحان."
                        else "${com.example.core.uiLabel("No internet connection to generate the exam", lang)}."
                    )
                }
                return@launch
            }

            val weakTopics = if (weakTopicsOnly) {
                allTopicMastery.value
                    .filter { it.subjectId == subjectId && it.accuracyPercent < 70 }
                    .map { it.topicLabel }
                    .take(5)
            } else emptyList()

            val selectedChunks = if (weakTopics.isNotEmpty()) {
                RagRetriever.retrieveRelevantChunks(allChunks, weakTopics.joinToString(" "), null, topK = 6)
            } else {
                RagRetriever.selectRepresentativeChunks(
                    allChunks = allChunks,
                    scopeFileId = null,
                    maxTotalChars = TaskBudgetProfile.TIMED_EXAM.maxSourceChars
                )
            }
            val (pdfSources, snapshots) = resolveSelectiveMultimodalContext(
                subjectId = subjectId,
                scopeFileId = null,
                files = allFiles,
                pages = allPages,
                chunks = allChunks,
                maxSnapshots = 3
            )
            if (allChunks.isEmpty() && pdfSources.isEmpty()) {
                _examLabState.update {
                    it.copy(
                        isGenerating = false,
                        errorMessage = if (lang == AppLanguage.AR)
                            "يرجى رفع ملف دراسي واحد على الأقل لهذه المادة أولاً."
                        else "${com.example.core.uiLabel("Please upload at least one study document to this subject first", lang)}."
                    )
                }
                return@launch
            }

            val quiz = aiService.generateQuiz(
                subjectTitle = subject.title,
                pdfSources = pdfSources,
                pageSnapshots = snapshots,
                chunks = selectedChunks,
                questionCount = questionCount,
                language = lang,
                examLanguage = academic.examLanguage,
                examExplanationLanguage = academic.examExplanationLanguage,
                selectedModel = activeModel,
                difficulty = difficulty,
                weakTopicsFocus = weakTopics
            )
            if (!weakTopicsOnly && materialHash.isNotBlank() && quiz.questions.isNotEmpty()) {
                val quizJson = quiz.toJsonString()
                cloudRepo.saveAnalysisCache(
                    AiAnalysisCacheEntity(
                        cacheKey = cacheKey,
                        subjectId = subjectId,
                        operationType = "TIMED_EXAM",
                        scopeFileId = "ALL",
                        materialHash = materialHash,
                        focusKey = focusKey,
                        languageCode = lang.code,
                        title = quiz.quizTitle,
                        resultJson = quizJson,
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
                        modeKey = "QUIZ",
                        resultContent = quizJson,
                        pages = allPages,
                        weakTopics = weakTopics
                    )
                    cloudRepo.saveSubjectMemory(mergedMem.toEntity())
                }
            }
            currentCoroutineContext().ensureActive()
            _examLabState.update {
                it.copy(
                    quiz = quiz,
                    isGenerating = false,
                    errorMessage = null,
                    remainingSeconds = timerMinutes * 60
                )
            }
            if (timerMinutes > 0) {
                startExamCountdown()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            AppLogger.e(VM_TAG, "Timed exam generation failed", e)
            _examLabState.update {
                it.copy(
                    isGenerating = false,
                    errorMessage = formatDetailedError(
                        e,
                        fallbackAr = "فشل إنشاء الامتحان عبر Gemini.",
                        fallbackEn = "Failed to generate exam with Gemini."
                    )
                )
            }
        }
    }
}

internal fun StudySession.cancelExamJobs() {
    examTimerJob?.cancel()
    revisionPlanJob?.cancel()
    examGenerationJob?.cancel()
}

private fun StudySession.startExamCountdown() {
    examTimerJob?.cancel()
    val deadline = android.os.SystemClock.elapsedRealtime() + _examLabState.value.remainingSeconds * 1000L
    examTimerJob = viewModelScope.launch {
        while (true) {
            val current = _examLabState.value
            if (current.submitted || current.quiz == null) break
            val remainingMs = deadline - android.os.SystemClock.elapsedRealtime()
            if (remainingMs <= 0L) {
                _examLabState.update { it.copy(remainingSeconds = 0, timedOut = true) }
                submitTimedExam()
                break
            }
            val seconds = ((remainingMs + 999L) / 1000L).toInt()
            _examLabState.update { it.copy(remainingSeconds = seconds) }
            delay((remainingMs - (seconds - 1) * 1000L).coerceAtLeast(1L))
        }
    }
}

internal fun StudySession.setExamLabAnswer(questionId: Int, answer: String) {
    _examLabState.update { state ->
        if (state.submitted) return@update state
        state.copy(selectedAnswers = state.selectedAnswers + (questionId to answer))
    }
}

internal fun StudySession.submitTimedExam() {
    examTimerJob?.cancel()
    val state = _examLabState.value
    val quiz = state.quiz ?: return
    if (state.submitted) return
    val subjectId = state.subjectId ?: return
    val subject = currentSubjectsList().firstOrNull { it.id == subjectId }

    val (correct, topicStats) = StudyQuizGrader.grade(quiz.questions, state.selectedAnswers)
    _examLabState.update {
        it.copy(
            submitted = true,
            score = correct,
            topicAccuracyMap = topicStats
        )
    }
    viewModelScope.launch {
        val total = quiz.questions.size.coerceAtLeast(1)
        val pct = (correct * 100) / total
        val summary = if (preferences.value.language == AppLanguage.AR)
            "امتحان موقوت: $correct من $total ($pct%)"
        else "${com.example.core.uiLabel("Timed Exam")}: $correct/$total ($pct%)"
        cloudRepo.recordQuizResult(subjectId, quiz.quizTitle, correct, total, summary)
        cloudRepo.recordTopicMasteryBatch(subjectId, topicStats)
        if (subject != null) {
            recordStudyProgress(subject, "QUIZ", "${quiz.quizTitle} ($pct%)")
        }
    }
}

internal fun StudySession.resetTimedExam() {
    cancelExamJobs()
    _examLabState.value = ActiveQuizUiState()
}

internal fun StudySession.generateWeakTopicsRevisionPlan(subjectId: String) {
    val subject = resolveSubjectOrUnfiled(subjectId) ?: return
    revisionPlanJob?.cancel()
    revisionPlanJob = viewModelScope.launch {
        _examLabState.update { it.copy(isGeneratingRevisionPlan = true, revisionPlanText = "", errorMessage = null) }
        try {
            val weakList = allTopicMastery.value
                .filter { it.subjectId == subjectId }
                .sortedBy { it.accuracyPercent }
                .take(8)
            val summary = if (weakList.isNotEmpty()) {
                weakList.joinToString("\n") { "- ${it.topicLabel}: ${it.correctCount}/${it.totalCount} (${it.accuracyPercent}%)" }
            } else {
                "General review of core exam concepts."
            }
            val allChunks = knowledge.chunks(subjectId)
            val relevant = RagRetriever.retrieveRelevantChunks(
                allChunks,
                weakList.joinToString(" ") { it.topicLabel },
                null,
                topK = 5
            )
            aiService.streamWeakTopicsRevisionPlan(
                subjectTitle = subject.title,
                weakTopicsSummary = summary,
                chunks = relevant,
                language = preferences.value.language,
                selectedModel = preferences.value.selectedModel
            ).collect { partial ->
                _examLabState.update { it.copy(revisionPlanText = partial) }
            }
            _examLabState.update { it.copy(isGeneratingRevisionPlan = false) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            _examLabState.update {
                it.copy(
                    isGeneratingRevisionPlan = false,
                    errorMessage = formatDetailedError(
                        e,
                        fallbackAr = "تعذّر إنشاء خطة المراجعة حالياً.",
                        fallbackEn = "Could not generate revision plan right now."
                    )
                )
            }
        }
    }
}

// --- AI HOMEWORK SOLVER ---
internal fun StudySession.solveHomework(
    problemText: String,
    imageUri: Uri?,
    subjectTag: HomeworkSubjectTag,
    context: Context
) {
    val cleanText = problemText.trim()
    if (cleanText.isEmpty() && imageUri == null) return
    val reqKey = "homework_solve"
    if (!requestCoordinator.tryAcquire(reqKey)) return

    requestCoordinator.trackJob(
        reqKey,
        viewModelScope.launch {
            if (!networkMonitor.isCurrentlyOnline()) {
            requestCoordinator.release(reqKey)
            _solverState.value = HomeworkSolverUiState(
                isSolving = false,
                solverError = if (preferences.value.language == AppLanguage.AR)
                    "لا يوجد اتصال بالإنترنت لحل المسألة."
                else "${com.example.core.uiLabel("No internet connection to solve the problem")}."
            )
            return@launch
        }
        _solverState.value = HomeworkSolverUiState(isSolving = true)
        try {
            val bitmap: Bitmap? = if (imageUri != null) {
                withContext(Dispatchers.IO) {
                    val tempFile = File(context.cacheDir, "solver_input_${System.currentTimeMillis()}.jpg")
                    context.contentResolver.openInputStream(imageUri)?.use { input ->
                        tempFile.outputStream().use { output -> input.copyTo(output) }
                    }
                    val decoded = MultiFormatDocumentExtractor.decodeSampledImageBitmap(tempFile, maxDimensionPx = 1280)
                    tempFile.delete()
                    decoded
                }
            } else null

            val solution = try {
                aiService.solveHomeworkProblem(
                    problemText = cleanText,
                    imageBitmap = bitmap,
                    subjectTag = subjectTag,
                    language = preferences.value.language,
                    selectedModel = preferences.value.selectedModel
                )
            } finally {
                bitmap?.recycle()
            }
            val newId = "hw_${System.currentTimeMillis()}"
            val entity = HomeworkSolutionEntity(
                id = newId,
                subjectTag = subjectTag.name,
                problemText = solution.recognizedProblem.ifBlank { cleanText }.take(500),
                imagePath = "",
                solutionJson = solution.toJsonString(),
                followUpsJson = "[]",
                createdAtMillis = System.currentTimeMillis()
            )
            cloudRepo.saveHomeworkSolution(entity)
            _solverState.value = HomeworkSolverUiState(
                activeSolutionId = newId,
                activeSolution = solution,
                isSolving = false
            )
        } catch (e: CancellationException) {
            _solverState.update { it.copy(isSolving = false) }
            throw e
        } catch (e: Exception) {
            AppLogger.e(VM_TAG, "Homework solver failed", e)
            _solverState.update {
                it.copy(
                    isSolving = false,
                    solverError = formatDetailedError(
                        e,
                        fallbackAr = "تعذّر حل المسألة عبر Gemini. تأكد من الاتصال أو وضوح الصورة.",
                        fallbackEn = "Failed to solve problem with Gemini. Check connection or image clarity."
                    )
                )
            }
        } finally {
            requestCoordinator.release(reqKey)
        }
    })
}
