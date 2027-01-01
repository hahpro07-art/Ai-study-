package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AppLanguage
import com.example.core.NetworkMonitor
import com.example.core.PreferencesRepository
import com.example.core.ThemePreference
import com.example.data.HybridStudyRepository
import com.example.data.ai.AutonomousTeachingStyle
import com.example.data.ai.ExamDifficulty
import com.example.data.ai.ExamFeedbackMode
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.HomeworkSubjectTag
import com.example.data.ai.ProfessorControlAction
import com.example.data.ai.StudyAiService
import com.example.data.ai.TopicCoverageStatus
import com.example.data.ai.TutorTeachingStyle
import com.example.data.ai.WhiteboardSlide
import com.example.data.local.DocumentIntelligenceDao
import com.example.data.local.HomeworkSolutionEntity
import com.example.data.local.PdfAnnotationRepository
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfStorageManager
import com.example.data.local.StudyLocalDao
import com.example.data.remote.StudyFlashcard
import com.example.data.remote.StudyMode
import com.example.domain.ai.DocumentAiMemory
import com.example.domain.ai.GlobalAiMemoryConfig
import com.example.domain.background.DocumentPipelineSnapshot
import com.example.domain.core.AssistantIntentKind
import com.example.domain.exam.BatchedInteractiveExamEngine
import com.example.domain.exam.ExamDifficultyPreset
import com.example.domain.exam.InteractiveExamSession
import com.example.domain.pdf.CustomPenPreset
import com.example.domain.pdf.MaterialPipelineStage
import com.example.domain.pdf.NotebookPaperColor
import com.example.domain.pdf.NotebookPaperTemplate
import com.example.domain.pdf.PdfIngestionEngine
import com.example.domain.pdf.PdfPageAnnotation
import com.example.domain.pdf.PdfPageRenderer
import com.example.domain.pdf.PdfSelectionAiAction
import com.example.domain.pdf.PenToolSettings
import com.example.domain.pdf.PreparedImportFile
import com.example.domain.rag.KnowledgeSearchFilter
import com.example.domain.rag.PdfSourceAnchor
import com.example.domain.rag.UnifiedKnowledgeSearchResult
import com.example.domain.study.RecallQuality
import com.example.domain.voice.CloudTtsResult
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Primary application-scoped ViewModel orchestrating study workspaces, PDF/Office viewing,
 * annotations, knowledge base indexing, AI study modes, exams, flashcards, and ecosystem sync.
 *
 * Immutable state snapshots are exposed as [kotlinx.coroutines.flow.StateFlow] instances backed
 * by Room, DataStore, and repository flows; expensive parsing/IO executes off the main thread.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StudyAppViewModel(
    cloudRepo: HybridStudyRepository,
    localDao: StudyLocalDao,
    storageManager: PdfStorageManager,
    ingestionEngine: PdfIngestionEngine,
    val pageRenderer: PdfPageRenderer,
    aiService: StudyAiService,
    prefsRepo: PreferencesRepository,
    networkMonitor: NetworkMonitor,
    val currentUserId: String?,
    val annotationRepository: PdfAnnotationRepository? = null,
    docIntelligenceDao: DocumentIntelligenceDao? = null,
    onLocalDataMutated: () -> Unit = {},
    appContext: android.content.Context? = null
) : ViewModel() {
    private val session = StudySession(
        viewModelScope, cloudRepo, localDao, storageManager, ingestionEngine,
        pageRenderer, aiService, prefsRepo, networkMonitor, currentUserId,
        annotationRepository, docIntelligenceDao, onLocalDataMutated, appContext
    )

    val backgroundTasks = session.backgroundTasks

    suspend fun claimLocalOwnershipAndSync(uid: String) = session.claimLocalOwnershipAndSync(uid)

    val kbPositionsByScope = session.kbPositionsByScope

    val topicPositionsByKey = session.topicPositionsByKey

    val preferences = session.preferences

    val aiUsageStats = session.aiUsageStats

    val aiUsageLogs = session.aiUsageLogs

    val isOnline = session.isOnline

    val subjectsState = session.subjectsState

    val activitiesState = session.activitiesState

    val recentlyOpenedIds = session.localDao.observeRecentlyOpenedIds()
    val allActivePdfFiles = session.allActivePdfFiles

    val trashedPdfFiles = session.trashedPdfFiles

    val workspace = session.workspace

    val startupReadiness = session.startupReadiness

    val libraryNavigationState = session.libraryNavigationState

    fun verifyStartupReadiness() = session.verifyStartupReadiness()

    fun updateLibraryNavigationState(
        filterModeName: String,
        selectedFolderId: String?
    ) = session.updateLibraryNavigationState(filterModeName, selectedFolderId)

    val subjectPdfFiles = session.subjectPdfFiles

    val subjectPdfPages = session.subjectPdfPages

    val subjectPdfChunks = session.subjectPdfChunks

    val activeFileAnnotations = session.activeFileAnnotations

    val activeDocumentAiMemory = session.activeDocumentAiMemory

    val documentIntelligenceState = session.documentIntelligenceState

    val penToolSettingsMap = session.penToolSettingsMap

    val annotationHistoryByFile = session.annotationHistoryByFile

    val subjectArtifacts = session.subjectArtifacts

    val subjectFlashcards = session.subjectFlashcards

    val subjectQuizResults = session.subjectQuizResults

    val subjectConversations = session.subjectConversations

    val activeConversationId = session.activeConversationId

    val subjectChatMessages = session.subjectChatMessages

    val hasOlderMessagesForActiveConversation = session.hasOlderMessagesForActiveConversation

    val allLocalFlashcards = session.allLocalFlashcards

    val allTopicMastery = session.allTopicMastery

    val homeworkHistory = session.homeworkHistory

    val recentQuizResults = session.recentQuizResults

    val solverState = session.solverState

    val examLabState = session.examLabState

    val autonomousTutorState = session.autonomousTutorState

    fun setLanguage(language: AppLanguage) = session.setLanguage(language)

    fun toggleLanguage() = session.toggleLanguage()

    fun setTheme(theme: ThemePreference) = session.setTheme(theme)

    fun toggleTheme(currentlyDark: Boolean) = session.toggleTheme(currentlyDark)

    fun toggleKeepScreenOn() = session.toggleKeepScreenOn()

    fun assignSubjectToSemester(subjectId: String, semesterId: String) {
        viewModelScope.launch {
            val folders = com.example.domain.core.SemesterFolder.decode(session.prefsRepo.getPreferencesNow().semesterFolders)
            if (folders.none { it.id == semesterId }) return@launch
            val updated = folders.map {
                it.copy(subjectIds = if (it.id == semesterId) it.subjectIds + subjectId else it.subjectIds - subjectId)
            }
            session.prefsRepo.setSemesterFolders(com.example.domain.core.SemesterFolder.encode(updated))
            session.onLocalDataMutated()
        }
    }
    fun updateSemesterFolders(value: String) {
        viewModelScope.launch {
            session.prefsRepo.setSemesterFolders(value)
            session.onLocalDataMutated()
        }
    }
    fun setKeepScreenOn(enabled: Boolean) = session.setKeepScreenOn(enabled)

    fun updateHandwritingSettings(settings: com.example.domain.pdf.HandwritingToolSettings) = session.updateHandwritingSettings(settings)

    fun updateNotificationPreferences(prefs: com.example.domain.ecosystem.NotificationPreferences) = session.updateNotificationPreferences(prefs)

    fun updateReaderPreferences(prefs: com.example.domain.ecosystem.ReaderPreferences) = session.updateReaderPreferences(prefs)

    fun refreshEcosystemWidgetsAndShortcuts() = session.refreshEcosystemWidgetsAndShortcuts()

    fun saveSharedTextAsMaterial(subjectId: String, title: String, content: String) = session.saveSharedTextAsMaterial(subjectId, title, content)

    fun updateWorkspaceSplitLayout(modeName: String, ratio: Float) = session.updateWorkspaceSplitLayout(modeName, ratio)

    fun selectGeminiModel(model: GeminiModelOption) = session.selectGeminiModel(model)

    fun resetAiUsageStats() = session.resetAiUsageStats()

    fun dismissBanner() = session.dismissBanner()

    fun openSubject(
        subjectId: String,
        initialPdfFileId: String? = null,
        initialPageNumber: Int? = null
    ) = session.openSubject(subjectId, initialPdfFileId, initialPageNumber)

    fun closeSubject() = session.closeSubject()

    fun createSubject(
        title: String,
        description: String,
        colorIndex: Int,
        iconKey: String,
        onCreated: (String) -> Unit = {}
    ) = session.createSubject(title, description, colorIndex, iconKey, onCreated)

    fun updateSubjectMetadata(
        subjectId: String,
        title: String,
        description: String,
        colorIndex: Int,
        iconKey: String
    ) = session.updateSubjectMetadata(subjectId, title, description, colorIndex, iconKey)

    fun deleteSubject(subjectId: String) = session.deleteSubject(subjectId)

    fun createQuickNote(
        subjectId: String? = null,
        openImmediately: Boolean = true
    ) = session.createQuickNote(subjectId, openImmediately)

    fun createWhiteboard(
        subjectId: String? = null,
        title: String = "",
        template: NotebookPaperTemplate = NotebookPaperTemplate.DOTTED,
        paperColor: NotebookPaperColor = NotebookPaperColor.WHITE,
        openImmediately: Boolean = true
    ) = session.createWhiteboard(subjectId, title, template, paperColor, openImmediately)

    fun createNotebook(
        subjectId: String? = null,
        title: String,
        template: NotebookPaperTemplate = NotebookPaperTemplate.RULED,
        paperColor: NotebookPaperColor = NotebookPaperColor.WHITE,
        pageCount: Int = 5,
        openImmediately: Boolean = true
    ) = session.createNotebook(subjectId, title, template, paperColor, pageCount, openImmediately)

    fun reorderPdfPage(fileId: String, from: Int, to: Int?, revision: String) =
        session.reorderPdfPage(fileId, from, to, revision)
    fun appendPdfPage(fileId: String, template: NotebookPaperTemplate, color: NotebookPaperColor, insertAt: Int) =
        session.appendPdfPage(fileId, template, color, insertAt)

    fun expandPdfPageCopy(fileId: String, page: Int, fraction: Float) =
        session.expandPdfPageCopy(fileId, page, fraction)

    fun importImagesAsPdf(
        context: Context,
        subjectId: String? = null,
        uris: List<Uri>,
        openImmediately: Boolean = true
    ) = session.importImagesAsPdf(context, subjectId, uris, openImmediately)

    suspend fun inspectUrisForImport(
        context: Context,
        uris: List<Uri>
    ): List<PreparedImportFile> = session.inspectUrisForImport(context, uris)

    fun executePreparedImports(
        targetSubjectId: String,
        items: List<PreparedImportFile>
    ) = session.executePreparedImports(targetSubjectId, items)

    fun ingestPdfsForSubject(
        subjectId: String,
        uris: List<Uri>,
        replaceFileId: String? = null,
        allowDuplicateCopy: Boolean = false,
        overrideDisplayNamesByUri: Map<String, String> = emptyMap()
    ) = session.ingestPdfsForSubject(subjectId, uris, replaceFileId, allowDuplicateCopy, overrideDisplayNamesByUri)

    fun renamePdfFile(pdfFileId: String, newName: String) = session.renamePdfFile(pdfFileId, newName)

    fun movePdfToSubject(pdfFile: PdfFileEntity, targetSubjectId: String) = session.movePdfToSubject(pdfFile, targetSubjectId)

    fun reorderPdfFile(subjectId: String, pdfFileId: String, moveUp: Boolean) = session.reorderPdfFile(subjectId, pdfFileId, moveUp)

    fun setPdfOrder(subjectId: String, orderedIds: List<String>) = session.setPdfOrder(subjectId, orderedIds)

    fun deletePdfFile(subjectId: String, pdfFile: PdfFileEntity) = session.deletePdfFile(subjectId, pdfFile)

    fun movePdfToTrash(subjectId: String, pdfFile: PdfFileEntity) = session.movePdfToTrash(subjectId, pdfFile)

    fun restorePdfFromTrash(pdfFile: PdfFileEntity) = session.restorePdfFromTrash(pdfFile)

    fun permanentlyDeletePdf(pdfFile: PdfFileEntity) = session.permanentlyDeletePdf(pdfFile)

    fun emptyPdfTrash() = session.emptyPdfTrash()

    suspend fun searchUnifiedKnowledge(
        query: String,
        filter: KnowledgeSearchFilter = KnowledgeSearchFilter()
    ): UnifiedKnowledgeSearchResult = session.searchUnifiedKnowledge(query, filter)

    val globalSearchResults = session.globalSearchResults

    val isGlobalSearching = session.isGlobalSearching

    fun runGlobalUnifiedSearch(query: String) = session.runGlobalUnifiedSearch(query)

    fun clearGlobalUnifiedSearch() = session.clearGlobalUnifiedSearch()

    fun openSubjectAtCitation(subjectId: String, fileId: String, pageNumber: Int) = session.openSubjectAtCitation(subjectId, fileId, pageNumber)

    fun saveQaAsFlashcard(question: String, answer: String, sourceLabel: String = "") = session.saveQaAsFlashcard(question, answer, sourceLabel)

    fun saveFlashcardsBatch(items: List<com.example.domain.assistant.StructuredQaItem>) = session.saveFlashcardsBatch(items)

    fun compareSelectedPdfSnippet(selectedText: String, fileName: String, pageNumber: Int) = session.compareSelectedPdfSnippet(selectedText, fileName, pageNumber)

    fun openBatchedExamSheet() = session.openBatchedExamSheet()

    fun closeBatchedExamSheet() = session.closeBatchedExamSheet()

    fun refreshSavedBatchedExams(targetSubjectId: String? = workspace.value.activeSubjectId) = session.refreshSavedBatchedExams(targetSubjectId)

    fun canRegenerateBatchedExam(session: InteractiveExamSession, subjectFiles: List<PdfFileEntity>): Boolean = this.session.canRegenerateBatchedExam(session, subjectFiles)

    fun deleteSavedBatchedExam(examId: String) = session.deleteSavedBatchedExam(examId)

    fun regenerateBatchedExam(examId: String) = session.regenerateBatchedExam(examId)

    fun startBatchedInteractiveExam(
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
    ) = session.startBatchedInteractiveExam(subjectId, requestedCount, scopeFileId, title, weakTopicsOnly, isExplicitAllFilesScope, allowedQuestionTypes, difficultyPreset, examLanguage, bilingualPair)

    fun generateNextExamBatch(weakTopicsFocus: List<String> = emptyList()) = session.generateNextExamBatch(weakTopicsFocus)

    fun selectBatchedExamAnswer(questionIndex: Int, selectedIndices: Set<Int>) = session.selectBatchedExamAnswer(questionIndex, selectedIndices)

    fun toggleBatchedExamFlag(questionIndex: Int) = session.toggleBatchedExamFlag(questionIndex)

    fun navigateBatchedExamIndex(index: Int) = session.navigateBatchedExamIndex(index)

    fun submitBatchedExam() = session.submitBatchedExam()

    fun retestWeakBatchedExamTopics() = session.retestWeakBatchedExamTopics()

    fun resumeSavedBatchedExam(examId: String) = session.resumeSavedBatchedExam(examId)

    fun observeDocumentPipelineSnapshots(subjectId: String): Flow<List<DocumentPipelineSnapshot>> = session.observeDocumentPipelineSnapshots(subjectId)

    fun observeAllDocumentPipelineSnapshots(): Flow<Map<String, DocumentPipelineSnapshot>> = session.observeAllDocumentPipelineSnapshots()

    fun selectPdfFile(
        pdfFileId: String,
        pageNumber: Int? = null,
        isExplicitNavigation: Boolean = pageNumber != null
    ) = session.selectPdfFile(pdfFileId, pageNumber, isExplicitNavigation)

    fun goToPage(pageNumber: Int) = session.goToPage(pageNumber)

    fun onProgrammaticNavigationSettled(token: Long) = session.onProgrammaticNavigationSettled(token)

    fun onLayoutResizeAnchorLock(isResizing: Boolean) = session.onLayoutResizeAnchorLock(isResizing)

    fun onStylusWritingStateChanged(isWriting: Boolean) = session.onStylusWritingStateChanged(isWriting)

    fun onVisiblePageScrolled(pageNumber: Int) = session.onVisiblePageScrolled(pageNumber)

    fun jumpToCitation(fileName: String, pageNumber: Int) = session.jumpToCitation(fileName, pageNumber)

    fun navigateToSourceAnchor(anchor: PdfSourceAnchor) = session.navigateToSourceAnchor(anchor)

    fun dismissSourceHighlight() = session.dismissSourceHighlight()

    fun returnToPreviousPdfPosition() = session.returnToPreviousPdfPosition()

    fun addPdfAnnotation(annotation: PdfPageAnnotation) = session.addPdfAnnotation(annotation)

    fun deletePdfAnnotations(annotations: List<PdfPageAnnotation>) = session.deletePdfAnnotations(annotations)

    fun replacePdfAnnotations(
        oldAnnotations: List<PdfPageAnnotation>,
        newAnnotations: List<PdfPageAnnotation>
    ) = session.replacePdfAnnotations(oldAnnotations, newAnnotations)

    fun refineRecognizedInk(old: List<PdfPageAnnotation>, updated: List<PdfPageAnnotation>) = session.refineRecognizedInk(old, updated)

    fun clearPageAnnotations(pageNumber: Int) = session.clearPageAnnotations(pageNumber)

    fun updatePenToolSettings(settings: PenToolSettings) = session.updatePenToolSettings(settings)

    fun undoPdfAnnotation() = session.undoPdfAnnotation()

    fun redoPdfAnnotation() = session.redoPdfAnnotation()

    fun updatePdfAnnotation(annotation: PdfPageAnnotation) = session.updatePdfAnnotation(annotation)

    fun onReadingViewportChanged(
        documentId: String,
        subjectId: String,
        pageNumber: Int,
        visiblePageNumber: Int,
        scrollOffsetPx: Int,
        scrollOffsetFraction: Float,
        horizontalOffsetPx: Int,
        zoomScale: Float,
        immediate: Boolean = false
    ) = session.onReadingViewportChanged(documentId, subjectId, pageNumber, visiblePageNumber, scrollOffsetPx, scrollOffsetFraction, horizontalOffsetPx, zoomScale, immediate)

    fun flushPendingReadingPositions() = session.flushPendingReadingPositions()

    fun updateKnowledgeBasePosition(
        subjectId: String,
        documentId: String?,
        subTabKey: String,
        listPageNumber: Int,
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int,
        lastOpenedTopicId: String,
        lastOpenedExplanationId: String,
        zoomScale: Float,
        immediate: Boolean
    ) = session.updateKnowledgeBasePosition(subjectId, documentId, subTabKey, listPageNumber, firstVisibleItemIndex, firstVisibleItemScrollOffset, lastOpenedTopicId, lastOpenedExplanationId, zoomScale, immediate)

    fun updateTopicReadingPosition(
        subjectId: String,
        documentId: String,
        topicId: String,
        explanationId: String,
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int,
        scrollProgressFraction: Float,
        sectionId: String,
        sectionTitle: String,
        sectionIndex: Int,
        zoomScale: Float,
        immediate: Boolean
    ) = session.updateTopicReadingPosition(subjectId, documentId, topicId, explanationId, firstVisibleItemIndex, firstVisibleItemScrollOffset, scrollProgressFraction, sectionId, sectionTitle, sectionIndex, zoomScale, immediate)

    fun dismissSelectionAiPopup() = session.dismissSelectionAiPopup()

    fun runDocumentSelectionAiAction(
        action: PdfSelectionAiAction,
        selectedText: String,
        pageNumber: Int,
        surroundingPageText: String
    ) = session.runDocumentSelectionAiAction(action, selectedText, pageNumber, surroundingPageText)

    fun saveExtractedSelectionNote(
        documentName: String,
        pageNumber: Int,
        extractedText: String
    ) = session.saveExtractedSelectionNote(documentName, pageNumber, extractedText)

    fun saveCustomPenPreset(preset: CustomPenPreset) = session.saveCustomPenPreset(preset)

    fun deleteCustomPenPreset(presetId: String) = session.deleteCustomPenPreset(presetId)

    fun toggleFavoritePenColor(colorArgb: Long) = session.toggleFavoritePenColor(colorArgb)

    fun setPdfPenFloatingCorner(corner: com.example.domain.pdf.PdfFloatingCorner) = session.setPdfPenFloatingCorner(corner)

    fun setPdfUndoRedoFloatingCorner(corner: com.example.domain.pdf.PdfFloatingCorner) = session.setPdfUndoRedoFloatingCorner(corner)

    fun updateGlobalAiMemory(config: GlobalAiMemoryConfig) = session.updateGlobalAiMemory(config)

    fun observeDocumentAiMemory(pdfFileId: String): Flow<DocumentAiMemory?> = session.observeDocumentAiMemory(pdfFileId)

    fun updateDocumentAiMemory(
        instructions: String,
        isEnabled: Boolean,
        pdfFileId: String = workspace.value.selectedPdfFileId.orEmpty(),
        subjectIdOverride: String? = null
    ) = session.updateDocumentAiMemory(instructions, isEnabled, pdfFileId, subjectIdOverride)

    fun addDocumentMemoryNote(
        title: String,
        content: String,
        pageHint: Int? = null,
        pdfFileId: String = workspace.value.selectedPdfFileId.orEmpty(),
        subjectIdOverride: String? = null
    ) = session.addDocumentMemoryNote(title, content, pageHint, pdfFileId, subjectIdOverride)

    fun deleteDocumentMemoryNote(
        noteId: String,
        pdfFileId: String = workspace.value.selectedPdfFileId.orEmpty(),
        subjectIdOverride: String? = null
    ) = session.deleteDocumentMemoryNote(noteId, pdfFileId, subjectIdOverride)

    fun exportCurrentAnnotatedPdf(onExportedFileReady: (File) -> Unit = {}) = session.exportCurrentAnnotatedPdf(onExportedFileReady)

    fun setScopeFileId(fileId: String?) = session.setScopeFileId(fileId)

    fun toggleStudyTopicSelection(topicId: String) = session.toggleStudyTopicSelection(topicId)

    fun clearStudyTopicSelection() = session.clearStudyTopicSelection()

    fun setSelectedSnippet(snippet: String) = session.setSelectedSnippet(snippet)

    fun runOcrOnCurrentPage() = session.runOcrOnCurrentPage()

    fun buildSubjectKnowledgeBase(forceRefresh: Boolean = false) = session.buildSubjectKnowledgeBase(forceRefresh)

    fun selectStudyMode(mode: StudyMode) = session.selectStudyMode(mode)

    fun generateActiveStudyMode(
        comparisonFocus: String = "",
        quizQuestionCount: Int = 8,
        forceRefresh: Boolean = false
    ) = session.generateActiveStudyMode(comparisonFocus, quizQuestionCount, forceRefresh)

    fun submitWhiteboardStudentTurn(
        slideIndex: Int,
        slide: WhiteboardSlide,
        studentInput: String,
        isStudentQuestion: Boolean
    ) = session.submitWhiteboardStudentTurn(slideIndex, slide, studentInput, isStudentQuestion)

    fun consumeLatestProfessorReplyEvent() = session.consumeLatestProfessorReplyEvent()

    fun setQuizAnswer(questionId: Int, answer: String) = session.setQuizAnswer(questionId, answer)

    fun submitActiveQuiz() = session.submitActiveQuiz()

    fun resetQuiz() = session.resetQuiz()

    fun toggleFlashcardMastery(card: StudyFlashcard, mastered: Boolean) = session.toggleFlashcardMastery(card, mastered)

    fun rateFlashcardSm2(cardId: String, quality: RecallQuality) = session.rateFlashcardSm2(cardId, quality)

    fun setTutorTeachingStyle(style: TutorTeachingStyle) = session.setTutorTeachingStyle(style)

    fun generateTimedExam(
        subjectId: String,
        questionCount: Int,
        difficulty: ExamDifficulty,
        timerMinutes: Int,
        feedbackMode: ExamFeedbackMode,
        weakTopicsOnly: Boolean = false,
        examLanguage: com.example.core.ExamLanguage? = null
    ) = session.generateTimedExam(subjectId, questionCount, difficulty, timerMinutes, feedbackMode, weakTopicsOnly, examLanguage)

    fun setExamLabAnswer(questionId: Int, answer: String) = session.setExamLabAnswer(questionId, answer)

    fun submitTimedExam() = session.submitTimedExam()

    fun resetTimedExam() = session.resetTimedExam()

    fun generateWeakTopicsRevisionPlan(subjectId: String) = session.generateWeakTopicsRevisionPlan(subjectId)

    fun solveHomework(
        problemText: String,
        imageUri: Uri?,
        subjectTag: HomeworkSubjectTag,
        context: Context
    ) = session.solveHomework(problemText, imageUri, subjectTag, context)

    fun askHomeworkFollowUp(question: String) = session.askHomeworkFollowUp(question)

    fun loadHomeworkFromHistory(entity: HomeworkSolutionEntity) = session.loadHomeworkFromHistory(entity)

    fun deleteHomeworkSolution(id: String) = session.deleteHomeworkSolution(id)

    fun clearActiveHomework() = session.clearActiveHomework()

    fun selectConversation(conversationId: String) = session.selectConversation(conversationId)

    fun startNewConversation(title: String = "") = session.startNewConversation(title)

    fun renameConversation(conversationId: String, newTitle: String) = session.renameConversation(conversationId, newTitle)

    fun togglePinConversation(conversationId: String, isPinned: Boolean) = session.togglePinConversation(conversationId, isPinned)

    fun deleteConversation(conversationId: String) = session.deleteConversation(conversationId)

    suspend fun conversationForExport(id: String) = session.cloudRepo.conversationForExport(id)

    fun loadOlderMessagesForActiveConversation() = session.loadOlderMessagesForActiveConversation()

    fun sendTutorQuestion(questionText: String) = session.sendTutorQuestion(questionText)

    fun sendTutorImage(questionText: String, imageBytes: ByteArray) = session.sendTutorImage(questionText, imageBytes)

    fun sendSmartTeacherPrompt(
        prompt: String,
        intent: AssistantIntentKind,
        styleOverride: TutorTeachingStyle? = null
    ) = session.sendSmartTeacherPrompt(prompt, intent, styleOverride)

    fun retryLastTutorQuestion() = session.retryLastTutorQuestion()

    fun clearSubjectChat() = session.clearSubjectChat()

    internal fun isStudyResultComplete(
        mode: StudyMode,
        content: String,
        sourceChars: Int
    ): Boolean = session.isStudyResultComplete(mode, content, sourceChars)

    fun runRemainingOcrForActiveSubject() = session.runRemainingOcrForActiveSubject()

    fun buildFullCourseSyllabus(resumeFromStage: MaterialPipelineStage? = null) = session.buildFullCourseSyllabus(resumeFromStage)

    fun resumePipelineFromFailedStage() = session.resumePipelineFromFailedStage()

    fun selectAutonomousTopic(topicId: String, autoStartLesson: Boolean = true) = session.selectAutonomousTopic(topicId, autoStartLesson)

    fun toggleAutonomousAutopilot() = session.toggleAutonomousAutopilot()

    fun toggleAutonomousVoiceAutoListen() = session.toggleAutonomousVoiceAutoListen()

    fun toggleAutonomousLessonPause() = session.toggleAutonomousLessonPause()

    fun consumeAutoListenTrigger() = session.consumeAutoListenTrigger()

    fun setAutonomousListeningState(listening: Boolean) = session.setAutonomousListeningState(listening)

    fun onAutonomousTurnPresentationFinished(turnEventId: String) = session.onAutonomousTurnPresentationFinished(turnEventId)

    fun updateAutonomousTopicStatus(topicId: String, status: TopicCoverageStatus) = session.updateAutonomousTopicStatus(topicId, status)

    fun setAutonomousTeachingStyle(style: AutonomousTeachingStyle) = session.setAutonomousTeachingStyle(style)

    fun consumeAutonomousTurnEvent() = session.consumeAutonomousTurnEvent()

    fun clearAutonomousSmartboard() = session.clearAutonomousSmartboard()

    fun requestNextAutonomousTurn(
        studentInput: String? = null,
        isInterrupt: Boolean = false
    ) = session.requestNextAutonomousTurn(studentInput, isInterrupt)

    fun resumeFromInterrupt() = session.resumeFromInterrupt()

    fun retryScientificImage(elementId: String) = session.retryScientificImage(elementId)

    suspend fun renderSourcePageSnapshot(fileName: String, pageNumber: Int): Bitmap? = session.renderSourcePageSnapshot(fileName, pageNumber)

    suspend fun synthesizeProfessorCloudSpeech(text: String, language: AppLanguage): CloudTtsResult = session.synthesizeProfessorCloudSpeech(text, language)

    fun prepareFullLessonForActiveTopic(forceRebuild: Boolean = false) = session.prepareFullLessonForActiveTopic(forceRebuild)

    fun switchClassroomBoard(boardId: String, autoSpeak: Boolean = false) = session.switchClassroomBoard(boardId, autoSpeak)

    fun jumpToOutlineIdea(ideaIndex: Int) = session.jumpToOutlineIdea(ideaIndex)

    fun goToNextIdeaBoard(forceAdvance: Boolean = false) = session.goToNextIdeaBoard(forceAdvance)

    fun confirmForceAdvanceToNextIdea() = session.confirmForceAdvanceToNextIdea()

    fun dismissIncompleteGuard() = session.dismissIncompleteGuard()

    fun completeRemainingPointsForActiveIdea() = session.completeRemainingPointsForActiveIdea()

    fun goToPreviousIdeaBoard() = session.goToPreviousIdeaBoard()

    fun jumpToQuestionsBoard() = session.jumpToQuestionsBoard()

    fun returnToExplanationFromQuestions() = session.returnToExplanationFromQuestions()

    fun toggleProfessorInBoard() = session.toggleProfessorInBoard()

    fun flipProfessorDockSide() = session.flipProfessorDockSide()

    fun setBoardFullscreen(fullscreen: Boolean) = session.setBoardFullscreen(fullscreen)

    fun setLessonOutlineSheetVisible(visible: Boolean) = session.setLessonOutlineSheetVisible(visible)

    fun setVoicePickerSheetVisible(visible: Boolean) = session.setVoicePickerSheetVisible(visible)

    fun redrawActiveBoardDiagrams() = session.redrawActiveBoardDiagrams()

    fun recordActiveBoardSegmentPosition(boardId: String, segmentIndex: Int) = session.recordActiveBoardSegmentPosition(boardId, segmentIndex)

    fun markClassroomSegmentCompleted(boardId: String, segmentIndex: Int) = session.markClassroomSegmentCompleted(boardId, segmentIndex)

    fun runProfessorControlAction(action: ProfessorControlAction, currentSegmentText: String) = session.runProfessorControlAction(action, currentSegmentText)

    fun revealInBoardQuestionHint(boardId: String, questionId: String) = session.revealInBoardQuestionHint(boardId, questionId)

    fun retryInBoardQuestion(boardId: String, questionId: String) = session.retryInBoardQuestion(boardId, questionId)

    fun submitInBoardQuestionAnswer(boardId: String, questionId: String, studentAnswer: String) = session.submitInBoardQuestionAnswer(boardId, questionId, studentAnswer)

    fun updateInBoardQuizConfig(count: Int, difficulty: ExamDifficulty, ideaIndices: List<Int>) = session.updateInBoardQuizConfig(count, difficulty, ideaIndices)

    fun generateInBoardMultiQuiz() = session.generateInBoardMultiQuiz()

    fun selectInBoardQuizQuestion(index: Int) = session.selectInBoardQuizQuestion(index)

    fun revealInBoardQuizHint(questionId: String) = session.revealInBoardQuizHint(questionId)

    fun submitInBoardQuizAnswer(questionId: String, studentAnswer: String) = session.submitInBoardQuizAnswer(questionId, studentAnswer)

    fun finishInBoardMultiQuiz() = session.finishInBoardMultiQuiz()

    fun resetInBoardMultiQuiz() = session.resetInBoardMultiQuiz()

    fun selectPendingInBoardQuizOption(questionId: String, optionText: String) = session.selectPendingInBoardQuizOption(questionId, optionText)

    fun retestWeakInBoardQuizIdeas() = session.retestWeakInBoardQuizIdeas()

    fun buildOrResumeDocumentKnowledgeMap(
        pdfFileId: String? = null,
        forceRebuild: Boolean = false,
        explainAfterIndex: Boolean = false
    ) = session.buildOrResumeDocumentKnowledgeMap(pdfFileId, forceRebuild, explainAfterIndex)

    fun cancelDocumentKnowledgeMapIndexing() = session.cancelDocumentKnowledgeMapIndexing()

    fun cancelDeepTopicTeaching() = session.cancelDeepTopicTeaching()

    fun teachTopicInExtremeDetail(
        topicQuery: String,
        topicId: String? = null,
        pdfFileId: String? = null,
        forceRegenerate: Boolean = false,
        regenerationReason: String = ""
    ) = session.teachTopicInExtremeDetail(topicQuery, topicId, pdfFileId, forceRegenerate, regenerationReason)

    fun teachAllTopicsInFileDeeply(
        pdfFileId: String? = null,
        forceRegenerate: Boolean = false
    ) = session.teachAllTopicsInFileDeeply(pdfFileId, forceRegenerate)

    fun explainPageCompletely(
        pageNumber: Int,
        pdfFileId: String? = null,
        forceRegenerate: Boolean = false
    ) = session.explainPageCompletely(pageNumber, pdfFileId, forceRegenerate)

    fun groupTopics(request: com.example.data.local.TopicGrouping) = session.groupTopics(request)
    fun removeTopic(request: com.example.data.local.TopicRemoval) = session.removeTopic(request)
    fun openCachedTopicExplanation(explanationId: String) = session.openCachedTopicExplanation(explanationId)

    fun selectExplanationVersion(versionNumber: Int?) = session.selectExplanationVersion(versionNumber)

    fun dismissActiveTopicExplanation() = session.dismissActiveTopicExplanation()

    fun setIncludeExternalKnowledge(enabled: Boolean) = session.setIncludeExternalKnowledge(enabled)

    fun setHideRepeatedInformation(hide: Boolean) = session.setHideRepeatedInformation(hide)

    fun markTeachingStoppingPoint(
        explanation: com.example.data.local.TopicExplanationEntity,
        sectionId: String,
        sectionTitle: String,
        sectionIndex: Int,
        subsectionId: String,
        subsectionTitle: String,
        contentBlockId: String,
        positionLabel: String,
        positionIndex: Int
    ) = session.markTeachingStoppingPoint(explanation, sectionId, sectionTitle, sectionIndex, subsectionId, subsectionTitle, contentBlockId, positionLabel, positionIndex)

    fun toggleTeachingSectionCompleted(
        explanation: com.example.data.local.TopicExplanationEntity,
        sectionId: String,
        sectionTitle: String,
        sectionIndex: Int,
        completed: Boolean
    ) = session.toggleTeachingSectionCompleted(explanation, sectionId, sectionTitle, sectionIndex, completed)

    fun markTeachingSectionVisited(
        explanation: com.example.data.local.TopicExplanationEntity,
        sectionId: String,
        sectionTitle: String,
        sectionIndex: Int
    ) = session.markTeachingSectionVisited(explanation, sectionId, sectionTitle, sectionIndex)

    fun addPagesIncrementallyToKnowledgeBase(
        pdfFileId: String,
        pageNumbers: List<Int>,
        generateExplanation: Boolean = false
    ) = session.addPagesIncrementallyToKnowledgeBase(pdfFileId, pageNumbers, generateExplanation)

    fun generateOrOpenDocumentSummary(
        pdfFileId: String? = null,
        forceRegenerate: Boolean = false,
        regenerationReason: String = ""
    ) = session.generateOrOpenDocumentSummary(pdfFileId, forceRegenerate, regenerationReason)

    fun reconcileBackgroundTasks() = session.reconcileBackgroundTasks()

    fun cancelBackgroundTask(taskId: String) = session.cancelBackgroundTask(taskId)

    fun retryOrResumeBackgroundTask(taskId: String) = session.retryOrResumeBackgroundTask(taskId)

    fun dismissBackgroundTask(taskId: String) = session.dismissBackgroundTask(taskId)

    fun openBackgroundTaskTarget(task: com.example.data.local.BackgroundTaskEntity) = session.openBackgroundTaskTarget(task)

    fun openBackgroundTaskTargetByIds(
        subjectId: String,
        documentId: String,
        pageNumber: Int?,
        resultReferenceId: String = "",
        taskType: String = ""
    ) = session.openBackgroundTaskTargetByIds(subjectId, documentId, pageNumber, resultReferenceId, taskType)

    override fun onCleared() {
        super.onCleared()
        session.close()
    }
}
