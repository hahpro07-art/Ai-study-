package com.example.ui.viewmodel

import com.example.core.AppLanguage
import com.example.core.AppLogger
import com.example.data.ai.AutonomousTeachingSessionEnvelope
import com.example.data.ai.AutonomousTeachingState
import com.example.data.ai.AutonomousTeachingStyle
import com.example.data.ai.AutonomousTurnContext
import com.example.data.ai.SmartboardElement
import com.example.data.ai.SpokenBoardSegment
import com.example.data.ai.TopicCoverageStatus
import com.example.data.local.CourseTopicEntity
import com.example.data.local.PdfChunkEntity
import com.example.data.local.PdfPageEntity
import com.example.domain.pdf.MaterialPipelineStage
import com.example.domain.pdf.MaterialPipelineState
import com.example.domain.pdf.NativePdfTextExtractor
import com.example.domain.rag.RagRetriever
import com.example.domain.tutor.LessonPreparationEngine
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

internal fun selectChunksForTopic(
    allChunks: List<com.example.data.local.PdfChunkEntity>,
    topic: CourseTopicEntity,
    studentInput: String?
): List<com.example.data.local.PdfChunkEntity> {
    val pageFiltered = allChunks.filter { c ->
        val fileMatch = topic.sourceFileName.isBlank() ||
            c.fileName.equals(topic.sourceFileName, ignoreCase = true) ||
            c.fileName.contains(topic.sourceFileName.removeSuffix(".pdf"), ignoreCase = true)
        fileMatch && c.pageNumber in topic.startPage..topic.endPage
    }
    val query = listOfNotNull(topic.topicTitle, studentInput).joinToString(" ")
    val semantic = RagRetriever.retrieveRelevantChunks(allChunks, query, scopeFileId = null, topK = 5)
    return (com.example.data.ai.ClassroomAiPrompts.sampleLesson(pageFiltered, 6) + semantic + pageFiltered).distinctBy { "${it.pdfFileId}_${it.pageNumber}_${it.chunkIndex}" }.take(8)
}

internal fun computeAutonomousCoveragePercent(topics: List<CourseTopicEntity>): Int {
    if (topics.isEmpty()) return 0
    val total = topics.size * 100
    val earned = topics.sumOf { t ->
        when (TopicCoverageStatus.fromKey(t.coverageStatus)) {
            TopicCoverageStatus.MASTERED -> 100
            TopicCoverageStatus.IN_PROGRESS -> ((t.objectivesCoveredCount.toFloat() / t.objectivesTotalCount.coerceAtLeast(1)) * 85f).toInt().coerceIn(15, 85)
            else -> 0
        }
    }
    return ((earned * 100) / total).coerceIn(0, 100)
}

internal fun encodeStringList(items: List<String>): String {
    val arr = JSONArray()
    items.forEach { arr.put(it) }
    return arr.toString()
}

internal fun parseJsonStringList(raw: String): List<String> = runCatching {
    val arr = JSONArray(raw)
    (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf { s -> s.isNotEmpty() } }
}.getOrDefault(emptyList())

// --- AUTONOMOUS AI PRIVATE TUTOR ENGINE ---
internal fun StudySession.attachAutonomousObservers(subjectId: String) {
    autonomousObserversJob?.cancel()
    autonomousObserversJob = viewModelScope.launch {
        launch {
            cloudRepo.observeCourseTopics(subjectId).collectLatest { topics ->
                _autonomousTutorState.update { st ->
                    val activeId = st.activeTopicId.takeIf { id -> topics.any { it.id == id } }
                        ?: topics.firstOrNull { it.coverageStatus != TopicCoverageStatus.MASTERED.key }?.id
                        ?: topics.firstOrNull()?.id.orEmpty()
                    st.copy(syllabusTopics = topics, activeTopicId = activeId)
                }
            }
        }
        launch {
            cloudRepo.observeExtractionReport(subjectId).collectLatest { report ->
                _autonomousTutorState.update { it.copy(extractionReport = report) }
            }
        }
        launch {
            val restored = withContext(Dispatchers.IO) {
                val savedSession = cloudRepo.getAutonomousSession(subjectId) ?: return@withContext null
                val envelope = AutonomousTeachingSessionEnvelope.fromJsonString(savedSession.interruptStackJson)
                val restoredBoards = envelope.classroomBoards
                val restoredActiveBoard = restoredBoards.firstOrNull { it.id == envelope.activeBoardId }
                    ?: restoredBoards.firstOrNull()
                val restoredBusy = LessonPreparationEngine.buildGroundedBusyActivities(
                    boards = restoredBoards,
                    plan = envelope.preparationPlan,
                    language = preferences.value.language
                )
                val fallbackElements = restoredActiveBoard?.boardElements?.ifEmpty {
                    SmartboardElement.listFromJson(savedSession.boardElementsJson)
                } ?: SmartboardElement.listFromJson(savedSession.boardElementsJson)
                val fallbackSegments = restoredActiveBoard?.segments?.ifEmpty {
                    SpokenBoardSegment.listFromJson(savedSession.segmentsHistoryJson)
                } ?: SpokenBoardSegment.listFromJson(savedSession.segmentsHistoryJson)
                Triple(savedSession, envelope, Pair(restoredActiveBoard, Pair(restoredBusy, Pair(fallbackElements, fallbackSegments))))
            }
            if (restored != null) {
                val (savedSession, envelope, bundle) = restored
                val (restoredActiveBoard, inner) = bundle
                val (restoredBusy, media) = inner
                val (fallbackElements, fallbackSegments) = media
                val restoredBoards = envelope.classroomBoards
                _autonomousTutorState.update { st ->
                    st.copy(
                        sessionId = envelope.sessionId.ifBlank { "session_${subjectId.take(10)}" },
                        activeTopicId = savedSession.activeTopicId.ifBlank { st.activeTopicId },
                        preferredStyle = AutonomousTeachingStyle.fromKey(savedSession.preferredStyleKey),
                        teachingState = if (envelope.teachingState == AutonomousTeachingState.GENERATING ||
                            envelope.teachingState == AutonomousTeachingState.EVALUATING
                        ) AutonomousTeachingState.RESUMING else envelope.teachingState,
                        isAutopilotEnabled = envelope.isAutopilotEnabled,
                        isVoiceAutoListenEnabled = envelope.isVoiceAutoListenEnabled,
                        turnCount = savedSession.turnCount,
                        currentHeadline = envelope.currentHeadline.ifBlank {
                            restoredActiveBoard?.title ?: st.currentHeadline
                        },
                        currentSubConcept = envelope.currentSubConcept,
                        boardElements = fallbackElements,
                        segments = fallbackSegments,
                        interruptStack = envelope.interruptStack,
                        completedObjectivesList = envelope.completedObjectives,
                        remainingObjectivesList = envelope.remainingObjectives,
                        rollingContextSummary = envelope.rollingContextSummary,
                        qaHistory = envelope.qaHistory,
                        latestAnswerEvaluation = envelope.qaHistory.lastOrNull(),
                        askedQuestionsHistory = envelope.askedQuestionsHistory,
                        reteachAttemptsByConcept = envelope.reteachAttemptsByConcept,
                        checkpointQuestion = envelope.checkpointQuestion,
                        checkpointHint = envelope.checkpointHint,
                        questionType = envelope.questionType,
                        preparationPlan = envelope.preparationPlan,
                        classroomBoards = restoredBoards,
                        activeBoardId = restoredActiveBoard?.id.orEmpty(),
                        activeSegmentIndexSaved = envelope.activeSegmentIndexSaved.coerceAtLeast(0),
                        showProfessorInBoard = envelope.showProfessorInBoard,
                        professorDockSide = envelope.professorDockSide,
                        previousBoardIdBeforeQuiz = envelope.previousBoardIdBeforeQuiz,
                        inBoardQuiz = envelope.inBoardQuiz,
                        busyActivities = restoredBusy
                    )
                }
            }
        }
    }
}

internal suspend fun StudySession.refreshExtractionReport(subjectId: String) {
    runCatching {
        val report = ingestionEngine.computeExtractionReport(subjectId)
        cloudRepo.saveExtractionReport(report)
    }.onFailure { err ->
        AppLogger.w(VM_TAG, "Failed computing extraction report", err)
    }
}

internal fun StudySession.runRemainingOcrForActiveSubject() {
    val subjectId = _workspace.value.activeSubjectId ?: return
    if (_autonomousTutorState.value.isRunningRemainingOcr) return
    val lang = preferences.value.language
    if (!networkMonitor.isCurrentlyOnline()) {
        val msg = if (lang == AppLanguage.AR)
            "التحليل البصري OCR يتطلب اتصالاً بالإنترنت."
        else "${com.example.core.uiLabel("Vision OCR requires an active internet connection", lang)}."
        _autonomousTutorState.update { it.copy(errorMessage = msg) }
        _workspace.update { it.copy(statusBannerMessage = msg) }
        return
    }
    viewModelScope.launch {
        _autonomousTutorState.update { it.copy(isRunningRemainingOcr = true, errorMessage = null) }
        _workspace.update { it.copy(statusBannerMessage = null) }
        try {
            ingestionEngine.runRemainingVisionOcrForSubject(
                subjectId = subjectId,
                language = lang,
                selectedModel = preferences.value.selectedModel,
                maxPagesPerPass = 25,
                onProgress = { prog -> _workspace.update { it.copy(ingestionProgress = prog) } }
            )
            cloudRepo.invalidateSubjectAnalysisCache(subjectId)
            refreshExtractionReport(subjectId)
            refreshDocumentIntelligenceStructure(subjectId, forceRebuild = true)
            val activeFileId = _workspace.value.selectedPdfFileId
            val activePageNum = _workspace.value.currentPageNumber
            if (!activeFileId.isNullOrBlank()) {
                val refreshedPage = localDao.getPage(activeFileId, activePageNum)
                if (refreshedPage != null) {
                    _workspace.update { it.copy(currentPageEntity = refreshedPage) }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val formatted = formatDetailedError(
                e,
                fallbackAr = "تعذّر إكمال التحليل البصري OCR لبعض الصفحات.",
                fallbackEn = "Could not finish remaining Vision OCR."
            )
            _autonomousTutorState.update { it.copy(errorMessage = formatted) }
            _workspace.update { it.copy(statusBannerMessage = formatted) }
        } finally {
            _workspace.update { it.copy(ingestionProgress = null) }
            _autonomousTutorState.update { it.copy(isRunningRemainingOcr = false) }
        }
    }
}

/**
 * Executes the complete 11-stage Material Processing & Lesson Generation pipeline:
 *  1. PDF_IMPORT
 *  2. PDF_VALIDATION
 *  3. NATIVE_TEXT_EXTRACTION
 *  4. SELECTIVE_VISION_OCR
 *  5. TEXT_CLEANING
 *  6. INTELLIGENT_CHUNKING
 *  7. RAG_INDEXING
 *  8. COURSE_STRUCTURE_GENERATION
 *  9. TOPIC_EXTRACTION
 * 10. LESSON_GENERATION
 * 11. PROFESSOR_TEACHING_MODE
 *
 * Automatically selects the first curriculum topic after syllabus creation, generates the first
 * complete interactive lesson (spoken segments + smartboard elements), verifies non-empty output,
 * and launches Professor Teaching Mode with voice narration.
 * Supports resuming directly from [resumeFromStage] without re-extracting or re-analyzing PDFs.
 */
internal fun StudySession.buildFullCourseSyllabus(resumeFromStage: MaterialPipelineStage? = null) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val subject = resolveSubjectOrUnfiled(subjectId) ?: return
    val currentSt = _autonomousTutorState.value
    if (currentSt.isBuildingSyllabus || currentSt.isGeneratingTurn || syllabusPipelineJob?.isActive == true) {
        return
    }
    val reader = _workspace.value
    val reqKey = "syllabus:$subjectId"
    if (!requestCoordinator.tryAcquire(reqKey)) return

    tutorTurnJob?.cancel()
    syllabusPipelineJob = viewModelScope.launch {
        val lang = preferences.value.language
        val isAr = lang == AppLanguage.AR
        val completed = mutableSetOf<MaterialPipelineStage>()

        fun emitStage(
            stage: MaterialPipelineStage,
            fraction: Float,
            detailAr: String,
            detailEn: String,
            buildingSyllabus: Boolean = stage.stepNumber <= MaterialPipelineStage.TOPIC_EXTRACTION.stepNumber,
            generatingTurn: Boolean = stage.stepNumber >= MaterialPipelineStage.LESSON_GENERATION.stepNumber
        ) {
            MaterialPipelineStage.entries
                .filter { it.stepNumber < stage.stepNumber }
                .forEach { completed.add(it) }
            _autonomousTutorState.update {
                it.copy(
                    isBuildingSyllabus = buildingSyllabus,
                    isGeneratingTurn = generatingTurn,
                    errorMessage = null,
                    pipelineState = MaterialPipelineState(
                        currentStage = stage,
                        completedStages = completed.toSet(),
                        progressFraction = fraction.coerceIn(0.05f, 1f),
                        statusDetail = if (isAr) detailAr else com.example.core.uiLabel(detailEn),
                        isRunning = true,
                        failedStage = null,
                        failureReason = null
                    )
                )
            }
        }

        var activeStage = MaterialPipelineStage.PDF_IMPORT
        try {
            // Stages 1..7: Verify cached PDF pages & RAG chunks in Room (or re-chunk if chunks were missing)
            emitStage(
                stage = MaterialPipelineStage.PDF_IMPORT,
                fraction = 0.09f,
                detailAr = "التحقق من ملفات المادة المستوردة...",
                detailEn = "Checking imported study files..."
            )
            val files = localDao.getPdfFiles(subjectId)
            var pages = localDao.getPagesForSubject(subjectId)
            if (files.isEmpty() && pages.isEmpty()) {
                val msg = if (isAr) {
                    "يرجى رفع ملف دراسي واحد على الأقل قبل تحليل المادة وإنشاء الدرس."
                } else {
                    "${com.example.core.uiLabel("Please upload at least one study file before analyzing material and generating a lesson")}."
                }
                _autonomousTutorState.update {
                    it.copy(
                        isBuildingSyllabus = false,
                        isGeneratingTurn = false,
                        errorMessage = msg,
                        pipelineState = MaterialPipelineState(
                            currentStage = null,
                            completedStages = emptySet(),
                            progressFraction = 0f,
                            isRunning = false,
                            failedStage = MaterialPipelineStage.PDF_IMPORT,
                            failureReason = msg
                        )
                    )
                }
                return@launch
            }

            activeStage = MaterialPipelineStage.PDF_VALIDATION
            emitStage(
                stage = MaterialPipelineStage.PDF_VALIDATION,
                fraction = 0.18f,
                detailAr = "التحقق من سلامة ${files.size} ملف و${pages.size} صفحة...",
                detailEn = "Validating ${files.size} file(s) and ${pages.size} page(s)..."
            )

            activeStage = MaterialPipelineStage.NATIVE_TEXT_EXTRACTION
            emitStage(
                stage = MaterialPipelineStage.NATIVE_TEXT_EXTRACTION,
                fraction = 0.27f,
                detailAr = "فحص النصوص المستخرجة محلياً من الصفحات...",
                detailEn = "Inspecting natively extracted page text..."
            )

            // If any file exists on disk whose pages weren't extracted yet, extract them now
            if (pages.isEmpty() && files.isNotEmpty()) {
                for (pdfFile in files) {
                    val diskFile = File(pdfFile.localPath)
                    if (diskFile.exists() && pdfFile.docFormat.equals("PDF", ignoreCase = true)) {
                        val drafts = NativePdfTextExtractor().extractPages(diskFile, pdfFile.pageCount.coerceAtLeast(1))
                        val entities = drafts.map { d ->
                            PdfPageEntity(
                                subjectId = subjectId,
                                pdfFileId = pdfFile.id,
                                fileName = pdfFile.displayName,
                                pageNumber = d.pageNumber,
                                extractedText = d.text,
                                headings = d.headings,
                                hasDiagramOrImage = d.hasDiagramOrImage,
                                ocrProcessed = false
                            )
                        }
                        localDao.insertPages(entities)
                    }
                }
                pages = localDao.getPagesForSubject(subjectId)
            }

            activeStage = MaterialPipelineStage.SELECTIVE_VISION_OCR
            val readablePagesCount = pages.count { it.extractedText.trim().length >= 25 }
            if (readablePagesCount == 0 && isOnline.value && files.isNotEmpty()) {
                emitStage(
                    stage = MaterialPipelineStage.SELECTIVE_VISION_OCR,
                    fraction = 0.36f,
                    detailAr = "قراءة الصفحات المصوّرة بالرؤية الذكية (Vision OCR)...",
                    detailEn = "Running selective Vision OCR on scanned pages..."
                )
                runCatching {
                    ingestionEngine.runRemainingVisionOcrForSubject(
                        subjectId = subjectId,
                        language = lang,
                        selectedModel = preferences.value.selectedModel,
                        maxPagesPerPass = 3,
                        onProgress = {}
                    )
                }
                pages = localDao.getPagesForSubject(subjectId)
            }

            activeStage = MaterialPipelineStage.TEXT_CLEANING
            emitStage(
                stage = MaterialPipelineStage.TEXT_CLEANING,
                fraction = 0.45f,
                detailAr = "تنظيف وتوحيد النص العلمي والرموز...",
                detailEn = "Cleaning and normalizing scientific text..."
            )
            refreshExtractionReport(subjectId)

            activeStage = MaterialPipelineStage.INTELLIGENT_CHUNKING
            emitStage(
                stage = MaterialPipelineStage.INTELLIGENT_CHUNKING,
                fraction = 0.54f,
                detailAr = "تقطيع المحتوى إلى مقاطع دلالية مترابطة...",
                detailEn = "Segmenting content into semantic chunks..."
            )
            var allChunks = knowledge.chunks(subjectId)
            if (allChunks.isEmpty() && pages.isNotEmpty()) {
                val rebuiltChunks = pages.flatMap { page ->
                    RagRetriever.chunkPageText(
                        subjectId = subjectId,
                        pdfFileId = page.pdfFileId,
                        fileName = page.fileName,
                        pageNumber = page.pageNumber,
                        pageText = page.extractedText
                    )
                }
                if (rebuiltChunks.isNotEmpty()) {
                    localDao.insertChunks(rebuiltChunks)
                    allChunks = rebuiltChunks
                }
            }

            activeStage = MaterialPipelineStage.RAG_INDEXING
            emitStage(
                stage = MaterialPipelineStage.RAG_INDEXING,
                fraction = 0.63f,
                detailAr = "فهرسة ${allChunks.size} مقطع في محرك الاسترجاع (RAG)...",
                detailEn = "Indexed ${allChunks.size} chunks in RAG engine..."
            )

            val report = cloudRepo.getExtractionReport(subjectId)
            val unextractable = parseJsonStringList(report?.unextractablePagesJson ?: "[]")

            // Stage 8 & 9: Course Structure Generation & Topic Extraction
            // Skip syllabus regeneration if resuming directly from LESSON_GENERATION and topics already exist!
            val effectiveResumeStage = resumeFromStage ?: currentSt.pipelineState.failedStage
            val existingTopics = _autonomousTutorState.value.syllabusTopics.ifEmpty {
                cloudRepo.getCourseTopics(subjectId)
            }
            val skipSyllabusGeneration = (effectiveResumeStage == MaterialPipelineStage.LESSON_GENERATION ||
                effectiveResumeStage == MaterialPipelineStage.PROFESSOR_TEACHING_MODE) &&
                existingTopics.isNotEmpty()

            val entities: List<CourseTopicEntity> = if (skipSyllabusGeneration) {
                existingTopics
            } else {
                activeStage = MaterialPipelineStage.COURSE_STRUCTURE_GENERATION
                emitStage(
                    stage = MaterialPipelineStage.COURSE_STRUCTURE_GENERATION,
                    fraction = 0.74f,
                    detailAr = "تحليل المادة عبر Gemini وبناء هيكل المنهج الدراسي...",
                    detailEn = "Analyzing material with Gemini to build course structure..."
                )

                val blueprint = aiService.autonomousTutorClient.generateCourseSyllabus(
                    subjectTitle = subject.title,
                    pages = pages,
                    unextractablePages = unextractable,
                    language = lang,
                    selectedModel = preferences.value.selectedModel
                )

                activeStage = MaterialPipelineStage.TOPIC_EXTRACTION
                emitStage(
                    stage = MaterialPipelineStage.TOPIC_EXTRACTION,
                    fraction = 0.84f,
                    detailAr = "استخراج المواضيع والأهداف التعليمية (${blueprint.topics.size} موضوع)...",
                    detailEn = "Extracting topics and learning objectives (${blueprint.topics.size} topics)..."
                )

                val now = System.currentTimeMillis()
                val mapped = blueprint.topics.mapIndexed { idx, t ->
                    CourseTopicEntity(
                        id = "topic_${subjectId.take(10)}_${idx}_${UUID.randomUUID().toString().take(6)}",
                        subjectId = subjectId,
                        orderIndex = idx,
                        chapterTitle = t.chapterTitle,
                        unitTitle = t.unitTitle,
                        topicTitle = t.topicTitle,
                        subConceptsJson = encodeStringList(t.subConcepts),
                        objectivesJson = encodeStringList(t.learningObjectives),
                        prerequisitesJson = encodeStringList(t.prerequisites),
                        sourceFileName = t.sourceFileName,
                        startPage = t.startPage,
                        endPage = t.endPage,
                        coverageStatus = TopicCoverageStatus.NOT_STARTED.key,
                        objectivesCoveredCount = 0,
                        objectivesTotalCount = t.learningObjectives.size.coerceAtLeast(1),
                        understandingScore = 0,
                        updatedAtMillis = now
                    )
                }
                if (mapped.isEmpty()) {
                    throw IllegalStateException(
                        if (isAr) "لم يتم استخراج أي مواضيع صالحة من الملفات."
                        else "${com.example.core.uiLabel("No valid curriculum topics were extracted from the material")}."
                    )
                }
                cloudRepo.replaceCourseTopics(subjectId, mapped)
                mapped
            }

            val requestedName = files.firstOrNull { it.id == reader.selectedPdfFileId }?.displayName
            val matching = entities.filter { !requestedName.isNullOrBlank() &&
                it.sourceFileName.substringBeforeLast('.').equals(requestedName.substringBeforeLast('.'), ignoreCase = true) }
            val firstTopic = entities.firstOrNull { it.id == _autonomousTutorState.value.activeTopicId }
                ?: matching.firstOrNull { reader.currentPageNumber in it.startPage..it.endPage }
                ?: matching.firstOrNull()
                ?: entities.firstOrNull()
                ?: throw IllegalStateException(
                    if (isAr) "لا يوجد موضوع صالح لبدء الدرس."
                    else "${com.example.core.uiLabel("No valid topic found to start the lesson")}."
                )

            _autonomousTutorState.update {
                it.copy(
                    syllabusTopics = entities,
                    activeTopicId = firstTopic.id,
                    boardElements = emptyList(),
                    segments = emptyList(),
                    checkpointQuestion = "",
                    checkpointHint = "",
                    interruptStack = emptyList(),
                    suggestNextTopic = false,
                    isBuildingSyllabus = false,
                    isGeneratingTurn = true
                )
            }
            persistAutonomousSession(subjectId)

            // Stage 10: LESSON_GENERATION — Automatically generate the first interactive lesson turn!
            activeStage = MaterialPipelineStage.LESSON_GENERATION
            emitStage(
                stage = MaterialPipelineStage.LESSON_GENERATION,
                fraction = 0.92f,
                detailAr = "توليد الدرس الأول والشرح التفاعلي للموضوع: ${firstTopic.topicTitle}...",
                detailEn = "Generating first interactive lesson for: ${firstTopic.topicTitle}...",
                buildingSyllabus = false,
                generatingTurn = true
            )

            val topicChunks = selectChunksForTopic(allChunks, firstTopic, null)
            val firstTurn = aiService.autonomousTutorClient.generateAutonomousTutorTurn(
                subjectTitle = subject.title,
                activeTopic = firstTopic,
                topicChunks = topicChunks,
                unextractablePages = unextractable,
                currentBoard = emptyList(),
                recentSegments = emptyList(),
                preferredStyle = _autonomousTutorState.value.preferredStyle,
                studentInput = null,
                isInterruptQuestion = false,
                activeInterruptAnchor = null,
                language = lang,
                selectedModel = preferences.value.selectedModel,
                turnContext = AutonomousTurnContext(
                    completedObjectives = emptyList(),
                    remainingObjectives = parseJsonStringList(firstTopic.objectivesJson),
                    currentSubConcept = parseJsonStringList(firstTopic.subConceptsJson).firstOrNull().orEmpty(),
                    turnNumber = 0,
                    isAutopilotMode = _autonomousTutorState.value.isAutopilotEnabled
                )
            )

            if (firstTurn.segments.isEmpty() && firstTurn.boardOperations.isEmpty()) {
                throw IllegalStateException(
                    if (isAr) "أعاد النموذج درساً فارغاً دون فقرات شرح أو عناصر سبورة."
                    else "${com.example.core.uiLabel("AI model returned an empty lesson without spoken segments or board elements")}."
                )
            }

            // Stage 11: PROFESSOR_TEACHING_MODE — Apply lesson and auto-start voice narration + smartboard
            activeStage = MaterialPipelineStage.PROFESSOR_TEACHING_MODE
            completed.addAll(MaterialPipelineStage.entries)
            applyAutonomousTurnResult(
                subjectId = subjectId,
                subject = subject,
                activeTopic = firstTopic,
                turn = firstTurn,
                nextInterruptStack = emptyList(),
                hadStudentAnswer = false
            )
            _autonomousTutorState.update {
                it.copy(
                    isBuildingSyllabus = false,
                    isGeneratingTurn = false,
                    pipelineState = MaterialPipelineState(
                        currentStage = MaterialPipelineStage.PROFESSOR_TEACHING_MODE,
                        completedStages = MaterialPipelineStage.entries.toSet(),
                        progressFraction = 1f,
                        statusDetail = if (isAr) "بدأ الأستاذ بشرح الدرس الأول على السبورة الذكية" else com.example.core.uiLabel("Professor teaching mode active"),
                        isRunning = false,
                        failedStage = null,
                        failureReason = null,
                        targetTopicId = firstTopic.id
                    )
                )
            }

            if (!isUnfiledSubject(subjectId)) {
                cloudRepo.recordActivity(
                    subjectId = subjectId,
                    subjectTitle = subject.title,
                    activityType = "AUTONOMOUS_SYLLABUS",
                    detail = if (isAr)
                        "تم بناء خريطة المنهج (${entities.size} موضوع) وبدء الدرس الأول: ${firstTopic.topicTitle}"
                    else "${com.example.core.uiLabel("Built curriculum map")} (${entities.size} ${com.example.core.uiLabel("topics) and started lesson")}: ${firstTopic.topicTitle}"
                )
            }
        } catch (e: CancellationException) {
            _autonomousTutorState.update {
                it.copy(
                    isBuildingSyllabus = false,
                    isGeneratingTurn = false,
                    pipelineState = it.pipelineState.copy(isRunning = false)
                )
            }
            throw e
        } catch (e: Exception) {
            AppLogger.e(VM_TAG, "Material processing pipeline failed at stage $activeStage", e)
            val formattedErr = formatDetailedError(
                e,
                fallbackAr = if (activeStage == MaterialPipelineStage.LESSON_GENERATION) {
                    "تم بناء خريطة المنهج بنجاح، لكن تعذّر توليد الدرس الأول. اضغط إعادة المحاولة لتوليد الدرس فوراً دون إعادة تحليل الملفات."
                } else {
                    "فشل بناء خريطة المنهج من المادة في مرحلة: ${activeStage.labelAr}."
                },
                fallbackEn = if (activeStage == MaterialPipelineStage.LESSON_GENERATION) {
                    "Syllabus was built, but initial lesson generation failed. Tap Retry to generate the lesson immediately without re-analyzing PDFs."
                } else {
                    "Material processing failed at stage: ${activeStage.labelEn}."
                }
            )
            _autonomousTutorState.update {
                it.copy(
                    isBuildingSyllabus = false,
                    isGeneratingTurn = false,
                    errorMessage = formattedErr,
                    pipelineState = MaterialPipelineState(
                        currentStage = activeStage,
                        completedStages = completed.toSet(),
                        progressFraction = (activeStage.stepNumber.toFloat() / MaterialPipelineStage.TOTAL_STAGES).coerceIn(0.1f, 0.95f),
                        statusDetail = formattedErr,
                        isRunning = false,
                        failedStage = activeStage,
                        failureReason = formattedErr,
                        targetTopicId = it.activeTopicId
                    )
                )
            }
        } finally {
            requestCoordinator.release(reqKey)
        }
    }
}

/**
 * Resumes the Material Processing & Lesson Generation pipeline directly from the stage that failed,
 * skipping already-completed PDF extraction and syllabus generation when possible.
 */
internal fun StudySession.resumePipelineFromFailedStage() {
    val st = _autonomousTutorState.value
    val failed = st.pipelineState.failedStage
    if (failed == MaterialPipelineStage.LESSON_GENERATION && st.syllabusTopics.isNotEmpty()) {
        requestNextAutonomousTurn(studentInput = null, isInterrupt = false)
    } else {
        buildFullCourseSyllabus(resumeFromStage = failed)
    }
}
