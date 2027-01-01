package com.example.ui.app

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.example.core.AppLanguage
import com.example.core.AppPreferences
import com.example.data.local.PdfFileEntity
import com.example.data.remote.StudySubject
import com.example.ui.screens.SubjectWorkspaceScreen
import com.example.ui.viewmodel.StudyAppViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun StudyAppGlobalDialogsHost(
    viewModel: StudyAppViewModel,
    appUpdateManager: com.example.data.update.AppUpdateManager,
    updateUiState: com.example.data.update.UpdateUiState,
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
    language: com.example.core.AppLanguage,
    activeSubject: StudySubject?,
    subjects: List<StudySubject>,
    workspace: com.example.ui.viewmodel.WorkspaceUiState,
    toolsBatchedExamSubjectId: String?,
    onClearToolsExamSubject: () -> Unit
) {
    if (updateUiState.isDialogVisible && updateUiState.availableManifest != null) {
        com.example.ui.components.AppUpdateDialog(
            updateState = updateUiState,
            language = language,
            onUpdateNowClick = {
                scope.launch {
                    val verifyOutcome = appUpdateManager.downloadAndVerifyUpdate()
                    if (verifyOutcome is com.example.data.update.ApkVerificationOutcome.Verified) {
                        appUpdateManager.proceedToInstall(context)
                    }
                }
            },
            onInstallVerifiedApkClick = {
                appUpdateManager.proceedToInstall(context)
            },
            onGrantInstallPermissionClick = {
                appUpdateManager.openUnknownSourcesPermissionSettings(context)
            },
            onRemindMeLaterClick = {
                appUpdateManager.remindMeLater()
            }
        )
    }

    // Shared dialog host when Batched Interactive Exam is launched from Study Tools
    // (reuses the single ViewModel state owner without ejecting the user into Subject Workspace).
    if (activeSubject == null && workspace.showBatchedExamSheet) {
        val examSubject = subjects.firstOrNull { it.id == toolsBatchedExamSubjectId }
            ?: subjects.firstOrNull()
        if (examSubject != null) {
            ToolsBatchedExamHost(
                viewModel = viewModel,
                examSubject = examSubject,
                workspace = workspace,
                language = language,
                onClearToolsExamSubject = onClearToolsExamSubject
            )
        }
    }
}

@Composable
private fun ToolsBatchedExamHost(
    viewModel: StudyAppViewModel,
    examSubject: StudySubject,
    workspace: com.example.ui.viewmodel.WorkspaceUiState,
    language: AppLanguage,
    onClearToolsExamSubject: () -> Unit
) {
    val scopedSaved = com.example.domain.exam.BatchedInteractiveExamEngine.filterSessionsForSubject(
        workspace.savedBatchedExams,
        examSubject.id
    )
    val scopedActive = workspace.activeBatchedExam?.takeIf { it.blueprint.subjectId == examSubject.id }
    val scopedFiles = workspace.selectedPdfFileId?.let { emptyList<com.example.data.local.PdfFileEntity>() }.orEmpty()
    com.example.ui.components.BatchedInteractiveExamDialog(
        isArabic = language.isRtl,
        uiLanguage = language,
        subjectTitle = examSubject.title,
        activeSession = scopedActive,
        savedSessions = scopedSaved,
        isGeneratingBatch = workspace.isGeneratingExamBatch,
        batchError = workspace.examBatchError,
        onStartExam = { count, examLanguage ->
            viewModel.startBatchedInteractiveExam(
                subjectId = examSubject.id,
                requestedCount = count,
                examLanguage = examLanguage,
                scopeFileId = null,
                isExplicitAllFilesScope = true
            )
        },
        onStartExamWithPair = { count, examLanguage, pair ->
            viewModel.startBatchedInteractiveExam(subjectId = examSubject.id, requestedCount = count,
                examLanguage = examLanguage, bilingualPair = pair, scopeFileId = null, isExplicitAllFilesScope = true)
        },
        onGenerateNextBatch = { viewModel.generateNextExamBatch() },
        onSelectAnswer = { idx, sel -> viewModel.selectBatchedExamAnswer(idx, sel) },
        onToggleFlag = { idx -> viewModel.toggleBatchedExamFlag(idx) },
        onNavigateToIndex = { idx -> viewModel.navigateBatchedExamIndex(idx) },
        onSubmitExam = { viewModel.submitBatchedExam() },
        onRetestWeakTopics = { viewModel.retestWeakBatchedExamTopics() },
        onResumeSavedExam = { examId -> viewModel.resumeSavedBatchedExam(examId) },
        onDeleteSavedExam = { examId -> viewModel.deleteSavedBatchedExam(examId) },
        onRegenerateSavedExam = { examId -> viewModel.regenerateBatchedExam(examId) },
        subjectFiles = scopedFiles,
        onJumpToSource = { fileName, pageNumber ->
            viewModel.closeBatchedExamSheet()
            onClearToolsExamSubject()
            viewModel.openSubject(examSubject.id)
            viewModel.jumpToCitation(fileName, pageNumber)
        },
        onClose = {
            viewModel.closeBatchedExamSheet()
            onClearToolsExamSubject()
        }
    )
}

@Composable
internal fun ActiveSubjectWorkspaceHost(
    viewModel: StudyAppViewModel,
    activeSubject: StudySubject,
    strings: com.example.core.StudyStrings,
    prefs: AppPreferences,
    workspace: com.example.ui.viewmodel.WorkspaceUiState,
    autonomousTutorState: com.example.ui.viewmodel.AutonomousTutorUiState,
    documentIntelligenceState: com.example.ui.viewmodel.DocumentIntelligenceUiState,
    pipelineSnapshots: List<com.example.domain.background.DocumentPipelineSnapshot>,
    subjectPdfFiles: List<com.example.data.local.PdfFileEntity>,
    subjectPdfPages: List<com.example.data.local.PdfPageEntity>,
    activeFileAnnotations: List<com.example.domain.pdf.PdfPageAnnotation>,
    penToolSettingsMap: Map<com.example.domain.pdf.PdfAnnotationTool, com.example.domain.pdf.PenToolSettings>,
    canUndoAnnotation: Boolean,
    canRedoAnnotation: Boolean,
    mergedArtifacts: List<com.example.data.remote.StudyArtifact>,
    subjectFlashcards: List<com.example.data.remote.StudyFlashcard>,
    subjectQuizResults: List<com.example.data.remote.QuizResult>,
    subjectChatMessages: List<com.example.data.remote.TutorChatMessage>,
    subjectConversations: List<com.example.data.local.TutorConversation>,
    activeConversationId: String?,
    hasOlderConversationMessages: Boolean,
    isOnline: Boolean,
    aiUsageStats: com.example.data.ai.AiUsageStats,
    activeDocumentAiMemory: com.example.domain.ai.DocumentAiMemory?,
    backgroundTasks: List<com.example.data.local.BackgroundTaskEntity>,
    kbPositionsByScope: Map<String, com.example.data.local.KnowledgeBasePositionEntity>,
    topicPositionsByKey: Map<String, com.example.data.local.TopicReadingPositionEntity>,
    memoizedDeepTeachingReaderActions: com.example.ui.components.DeepTeachingReaderActions,
    memoizedClassroomActions: com.example.ui.components.ClassroomActions,
    onUploadPdfs: () -> Unit,
    onImportImages: () -> Unit,
    onImportPdfOnly: () -> Unit,
    onImportOfficeOrEpub: () -> Unit,
    onReplacePdf: (com.example.data.local.PdfFileEntity) -> Unit,
    onExportAnnotatedPdf: () -> Unit
) {
    val splitMode = remember(prefs.workspaceSplitDisplayMode) {
        com.example.ui.components.WorkspaceSplitDisplayMode.entries
            .firstOrNull { it.name.equals(prefs.workspaceSplitDisplayMode, ignoreCase = true) }
            ?: com.example.ui.components.WorkspaceSplitDisplayMode.SPLIT
    }

    val data = com.example.ui.screens.workspace.WorkspaceDataBundle(
        subject = activeSubject,
        strings = strings,
        language = prefs.language,
        workspace = workspace,
        autonomousTutorState = autonomousTutorState,
        documentIntelligenceState = documentIntelligenceState,
        pipelineSnapshots = pipelineSnapshots,
        pdfFiles = subjectPdfFiles,
        pdfPages = subjectPdfPages,
        pdfChunks = emptyList(),
        pdfPageRenderer = viewModel.pageRenderer,
        fileAnnotations = activeFileAnnotations,
        penToolSettingsMap = penToolSettingsMap,
        canUndoAnnotation = canUndoAnnotation,
        canRedoAnnotation = canRedoAnnotation,
        artifacts = mergedArtifacts,
        flashcards = subjectFlashcards,
        quizResults = subjectQuizResults,
        chatMessages = subjectChatMessages,
        conversations = subjectConversations,
        activeConversationId = activeConversationId,
        hasOlderConversationMessages = hasOlderConversationMessages,
        isOnline = isOnline,
        selectedModel = prefs.selectedModel,
        aiUsageStats = aiUsageStats,
        keepScreenOn = prefs.keepScreenOn,
        pdfNightMode = prefs.readerPrefs.pdfNightMode,
        handwritingSettings = prefs.handwritingSettings,
        globalAiMemory = prefs.globalAiMemory,
        activeDocumentAiMemory = activeDocumentAiMemory,
        customPenPresets = prefs.customPenPresets,
        favoritePenColors = prefs.favoritePenColors,
        pdfPenFloatingCorner = prefs.pdfPenFloatingCorner,
        pdfUndoRedoFloatingCorner = prefs.pdfUndoRedoFloatingCorner,
        initialSplitDisplayMode = splitMode,
        initialSplitRatio = prefs.workspaceSplitRatio,
        backgroundTasks = backgroundTasks,
        kbPositionsByScope = kbPositionsByScope,
        topicPositionsByKey = topicPositionsByKey
    )

    val documentActions = com.example.ui.screens.workspace.WorkspaceDocumentActions(
        onUploadPdfs = onUploadPdfs,
        onCreateQuickNote = { viewModel.createQuickNote(subjectId = activeSubject.id, openImmediately = true) },
        onCreateWhiteboard = { title, template, color ->
            viewModel.createWhiteboard(
                subjectId = activeSubject.id,
                title = title,
                template = template,
                paperColor = color,
                openImmediately = true
            )
        },
        onCreateNotebook = { title, template, color, pageCount ->
            viewModel.createNotebook(
                subjectId = activeSubject.id,
                title = title,
                template = template,
                paperColor = color,
                pageCount = pageCount,
                openImmediately = true
            )
        },
        onReorderPdfPage = viewModel::reorderPdfPage,
        onAppendPdfPage = viewModel::appendPdfPage,
        onExpandPdfPageCopy = viewModel::expandPdfPageCopy,
        onImportImages = onImportImages,
        onImportPdfOnly = onImportPdfOnly,
        onImportOfficeOrEpub = onImportOfficeOrEpub,
        onReplacePdf = onReplacePdf,
        onRenamePdf = { id, newName -> viewModel.renamePdfFile(id, newName) },
        onReorderPdf = { id, up -> viewModel.reorderPdfFile(activeSubject.id, id, up) },
        onReorderPdfList = { orderedIds -> viewModel.setPdfOrder(activeSubject.id, orderedIds) },
        onDeletePdf = { file -> viewModel.deletePdfFile(activeSubject.id, file) },
        onSelectPdf = { id, page -> viewModel.selectPdfFile(id, page) },
        onPageChange = { page -> viewModel.goToPage(page) },
        onVisiblePageScrolled = { page -> viewModel.onVisiblePageScrolled(page) },
        onReadingViewportChanged = { docId, subjectId, pageNum, visiblePageNum, scrollPx, scrollFraction, horizPx, zoom, immediate ->
            viewModel.onReadingViewportChanged(
                documentId = docId,
                subjectId = subjectId,
                pageNumber = pageNum,
                visiblePageNumber = visiblePageNum,
                scrollOffsetPx = scrollPx,
                scrollOffsetFraction = scrollFraction,
                horizontalOffsetPx = horizPx,
                zoomScale = zoom,
                immediate = immediate
            )
        },
        onFlushReadingPositions = { viewModel.flushPendingReadingPositions() },
        onJumpToCitation = { fileName, page -> viewModel.jumpToCitation(fileName, page) },
        onNavigateToSourceAnchor = { anchor -> viewModel.navigateToSourceAnchor(anchor) },
        onDismissSourceHighlight = { viewModel.dismissSourceHighlight() },
        onReturnToPreviousPdfPosition = { viewModel.returnToPreviousPdfPosition() },
        onAddAnnotation = { viewModel.addPdfAnnotation(it) },
        onUpdateAnnotation = { viewModel.updatePdfAnnotation(it) },
        onDeleteAnnotations = { viewModel.deletePdfAnnotations(it) },
        onReplaceAnnotations = { oldList, newList -> viewModel.replacePdfAnnotations(oldList, newList) },
        onRefineRecognizedInk = viewModel::refineRecognizedInk,
        onClearPageAnnotations = { pageNum -> viewModel.clearPageAnnotations(pageNum) },
        onUpdatePenToolSettings = { viewModel.updatePenToolSettings(it) },
        onUpdateHandwritingSettings = { viewModel.updateHandwritingSettings(it) },
        onUndoAnnotation = { viewModel.undoPdfAnnotation() },
        onRedoAnnotation = { viewModel.redoPdfAnnotation() },
        onRunSelectionAiAction = { action, selectedText, pageNum, surroundingText ->
            viewModel.runDocumentSelectionAiAction(
                action = action,
                selectedText = selectedText,
                pageNumber = pageNum,
                surroundingPageText = surroundingText
            )
        },
        onDismissSelectionAiResult = { viewModel.dismissSelectionAiPopup() },
        onSaveExtractedSelectionNote = { docName, pageNum, text ->
            viewModel.saveExtractedSelectionNote(
                documentName = docName,
                pageNumber = pageNum,
                extractedText = text
            )
        },
        onExportAnnotatedPdf = onExportAnnotatedPdf,
        onRunPageOcr = { viewModel.runOcrOnCurrentPage() },
        onSaveCustomPenPreset = { viewModel.saveCustomPenPreset(it) },
        onDeleteCustomPenPreset = { viewModel.deleteCustomPenPreset(it) },
        onToggleFavoritePenColor = { viewModel.toggleFavoritePenColor(it) },
        onPdfPenFloatingCornerChanged = { viewModel.setPdfPenFloatingCorner(it) },
        onPdfUndoRedoFloatingCornerChanged = { viewModel.setPdfUndoRedoFloatingCorner(it) },
        onProgrammaticNavigationSettled = { token -> viewModel.onProgrammaticNavigationSettled(token) },
        onLayoutResizeAnchorLock = { resizing -> viewModel.onLayoutResizeAnchorLock(resizing) },
        onStylusWritingStateChanged = { writing -> viewModel.onStylusWritingStateChanged(writing) },
        onAddPagesIncrementallyToKnowledgeBase = { docId, pages, generateExplanation ->
            viewModel.addPagesIncrementallyToKnowledgeBase(docId, pages, generateExplanation)
        }
    )

    val studyActions = com.example.ui.screens.workspace.WorkspaceStudyActions(
        onSelectScopeFile = { viewModel.setScopeFileId(it) },
        onToggleStudyTopicSelection = { viewModel.toggleStudyTopicSelection(it) },
        onClearStudyTopicSelection = { viewModel.clearStudyTopicSelection() },
        onSelectStudyMode = { viewModel.selectStudyMode(it) },
        onGenerateStudyMode = { focus, count, forceRefresh -> viewModel.generateActiveStudyMode(focus, count, forceRefresh) },
        onSubmitWhiteboardTurn = { idx, slide, input, isQ ->
            viewModel.submitWhiteboardStudentTurn(idx, slide, input, isQ)
        },
        onConsumeLatestProfessorReplyEvent = { viewModel.consumeLatestProfessorReplyEvent() },
        onBuildAutonomousSyllabus = { viewModel.buildFullCourseSyllabus() },
        onRunRemainingOcr = { viewModel.runRemainingOcrForActiveSubject() },
        onSelectAutonomousTopic = { viewModel.selectAutonomousTopic(it) },
        onUpdateAutonomousTopicStatus = { id, status -> viewModel.updateAutonomousTopicStatus(id, status) },
        onSelectAutonomousTeachingStyle = { viewModel.setAutonomousTeachingStyle(it) },
        onRequestNextAutonomousTurn = { input, isInt -> viewModel.requestNextAutonomousTurn(input, isInt) },
        onResumeFromInterrupt = { viewModel.resumeFromInterrupt() },
        onConsumeAutonomousTurnEvent = { viewModel.consumeAutonomousTurnEvent() },
        onTurnPresentationFinished = { viewModel.onAutonomousTurnPresentationFinished(it) },
        onToggleAutonomousAutopilot = { viewModel.toggleAutonomousAutopilot() },
        onToggleAutonomousVoiceAutoListen = { viewModel.toggleAutonomousVoiceAutoListen() },
        onToggleAutonomousLessonPause = { viewModel.toggleAutonomousLessonPause() },
        onConsumeAutoListenTrigger = { viewModel.consumeAutoListenTrigger() },
        onListeningStateChanged = { viewModel.setAutonomousListeningState(it) },
        onRetryScientificImage = { viewModel.retryScientificImage(it) },
        onClearSmartboard = { viewModel.clearAutonomousSmartboard() },
        onLoadSourcePageBitmap = { file, page -> viewModel.renderSourcePageSnapshot(file, page) },
        onSynthesizeCloudSpeech = { text, lang -> viewModel.synthesizeProfessorCloudSpeech(text, lang) },
        onSelectQuizAnswer = { qid, ans -> viewModel.setQuizAnswer(qid, ans) },
        onSubmitQuiz = { viewModel.submitActiveQuiz() },
        onResetQuiz = { viewModel.resetQuiz() },
        onToggleFlashcardMastery = { card, m -> viewModel.toggleFlashcardMastery(card, m) },
        classroomActions = memoizedClassroomActions
    )

    val tutorActions = com.example.ui.screens.workspace.WorkspaceTutorActions(
        onSelectTutorStyle = { viewModel.setTutorTeachingStyle(it) },
        onSendTutorQuestion = { viewModel.sendTutorQuestion(it) },
        onSendTutorImage = { q, bytes -> viewModel.sendTutorImage(q, bytes) },
        onSendSmartTeacherPrompt = { prompt, intent, styleOverride ->
            viewModel.sendSmartTeacherPrompt(prompt = prompt, intent = intent, styleOverride = styleOverride)
        },
        onRetryTutorQuestion = { viewModel.retryLastTutorQuestion() },
        onClearTutorChat = { viewModel.clearSubjectChat() },
        onSelectConversation = { viewModel.selectConversation(it) },
        onNewConversation = { viewModel.startNewConversation() },
        onRenameConversation = { id, title -> viewModel.renameConversation(id, title) },
        onTogglePinConversation = { id, pinned -> viewModel.togglePinConversation(id, pinned) },
        onDeleteConversation = { viewModel.deleteConversation(it) },
        conversationForExport = viewModel::conversationForExport,
        onLoadOlderMessages = { viewModel.loadOlderMessagesForActiveConversation() },
        onSetSelectedSnippet = { viewModel.setSelectedSnippet(it) },
        onCompareSelectedSnippet = { selectedText, fileName, pageNumber ->
            viewModel.compareSelectedPdfSnippet(selectedText, fileName, pageNumber)
        },
        onSaveQaAsFlashcard = { qa ->
            val cite = com.example.domain.assistant.SmartTeacherEngine.formatFlashcardSourceLabel(
                citationFileName = qa.sourceFileName.takeIf { it.isNotBlank() },
                citationPage = qa.sourcePage,
                activeScopeFileName = null,
                isExplicitAllFiles = false,
                language = prefs.language
            )
            viewModel.saveQaAsFlashcard(qa.question, qa.answer, cite)
        },
        onSaveFlashcardsBatch = { items -> viewModel.saveFlashcardsBatch(items) },
        onRateFlashcardSm2 = { cardId, quality -> viewModel.rateFlashcardSm2(cardId, quality) }
    )

    val knowledgeActions = com.example.ui.screens.workspace.WorkspaceKnowledgeActions(
        onBuildKnowledgeBase = { forceRefresh -> viewModel.buildSubjectKnowledgeBase(forceRefresh) },
        onCreateTopics = { fileId, rebuild, explain ->
            viewModel.buildOrResumeDocumentKnowledgeMap(fileId, rebuild, explain)
        },
        onBuildOrResumeKnowledgeMap = { fileId, force ->
            viewModel.buildOrResumeDocumentKnowledgeMap(pdfFileId = fileId, forceRebuild = force)
        },
        onCancelKnowledgeMapIndexing = { viewModel.cancelDocumentKnowledgeMapIndexing() },
        onCancelTopicTeaching = { viewModel.cancelDeepTopicTeaching() },
        onTeachTopicDeeply = { query, topicId, fileId, force ->
            viewModel.teachTopicInExtremeDetail(
                topicQuery = query,
                topicId = topicId,
                pdfFileId = fileId,
                forceRegenerate = force
            )
        },
        onTeachAllFileTopics = { fileId, force ->
            viewModel.teachAllTopicsInFileDeeply(pdfFileId = fileId, forceRegenerate = force)
        },
        onGenerateOrOpenDocumentSummary = { fileId, force, reason ->
            viewModel.generateOrOpenDocumentSummary(
                pdfFileId = fileId,
                forceRegenerate = force,
                regenerationReason = reason
            )
        },
        onExplainPageCompletely = { pageNum, fileId, force ->
            viewModel.explainPageCompletely(
                pageNumber = pageNum,
                pdfFileId = fileId,
                forceRegenerate = force
            )
        },
        onGroupTopics = { viewModel.groupTopics(it) },
        onRemoveTopic = { viewModel.removeTopic(it) },
        onOpenCachedExplanation = { viewModel.openCachedTopicExplanation(it) },
        onDismissActiveExplanation = { viewModel.dismissActiveTopicExplanation() },
        onToggleExternalKnowledge = { viewModel.setIncludeExternalKnowledge(it) },
        onSelectExplanationVersion = { viewModel.selectExplanationVersion(it) },
        onReexplainTopic = { query, topicId, fileId, reason ->
            viewModel.teachTopicInExtremeDetail(
                topicQuery = query,
                topicId = topicId,
                pdfFileId = fileId,
                forceRegenerate = true,
                regenerationReason = reason
            )
        },
        deepTeachingReaderActions = memoizedDeepTeachingReaderActions,
        onKnowledgeBasePositionChanged = { sid, docId, tabKey, listPage, firstIdx, firstOff, topicId, expId, zoom, immediate ->
            viewModel.updateKnowledgeBasePosition(
                subjectId = sid,
                documentId = docId,
                subTabKey = tabKey,
                listPageNumber = listPage,
                firstVisibleItemIndex = firstIdx,
                firstVisibleItemScrollOffset = firstOff,
                lastOpenedTopicId = topicId,
                lastOpenedExplanationId = expId,
                zoomScale = zoom,
                immediate = immediate
            )
        },
        onTopicReadingPositionChanged = { sid, docId, topicId, expId, firstIdx, firstOff, progress, secId, secTitle, secIdx, zoom, immediate ->
            viewModel.updateTopicReadingPosition(
                subjectId = sid,
                documentId = docId,
                topicId = topicId,
                explanationId = expId,
                firstVisibleItemIndex = firstIdx,
                firstVisibleItemScrollOffset = firstOff,
                scrollProgressFraction = progress,
                sectionId = secId,
                sectionTitle = secTitle,
                sectionIndex = secIdx,
                zoomScale = zoom,
                immediate = immediate
            )
        }
    )

    val chromeActions = com.example.ui.screens.workspace.WorkspaceChromeActions(
        onBack = { viewModel.closeSubject() },
        onToggleKeepScreenOn = { viewModel.toggleKeepScreenOn() },
        onDismissBanner = { viewModel.dismissBanner() },
        onUpdateGlobalAiMemory = { viewModel.updateGlobalAiMemory(it) },
        onUpdateDocumentAiMemory = { instructions, enabled ->
            viewModel.updateDocumentAiMemory(instructions, enabled)
        },
        onAddDocumentMemoryNote = { title, content, pageHint ->
            viewModel.addDocumentMemoryNote(title, content, pageHint)
        },
        onDeleteDocumentMemoryNote = { noteId ->
            viewModel.deleteDocumentMemoryNote(noteId)
        },
        onPersistSplitLayout = { mode, ratio ->
            viewModel.updateWorkspaceSplitLayout(mode.name, ratio)
        },
        onOpenBatchedExamSheet = { viewModel.openBatchedExamSheet() },
        onCloseBatchedExamSheet = { viewModel.closeBatchedExamSheet() },
        onStartBatchedExam = { count ->
            val defaultFile = if (workspace.isExplicitAllFilesScope) null
            else workspace.scopeFileId ?: workspace.selectedPdfFileId
            viewModel.startBatchedInteractiveExam(
                subjectId = activeSubject.id,
                requestedCount = count,
                scopeFileId = defaultFile,
                isExplicitAllFilesScope = workspace.isExplicitAllFilesScope
            )
        },
        onGenerateNextExamBatch = { viewModel.generateNextExamBatch() },
        onSelectBatchedExamAnswer = { idx, sel -> viewModel.selectBatchedExamAnswer(idx, sel) },
        onToggleBatchedExamFlag = { idx -> viewModel.toggleBatchedExamFlag(idx) },
        onNavigateBatchedExamIndex = { idx -> viewModel.navigateBatchedExamIndex(idx) },
        onSubmitBatchedExam = { viewModel.submitBatchedExam() },
        onRetestWeakBatchedExamTopics = { viewModel.retestWeakBatchedExamTopics() },
        onResumeSavedBatchedExam = { examId -> viewModel.resumeSavedBatchedExam(examId) },
        onConfigureAndStartBatchedExam = { req ->
            viewModel.startBatchedInteractiveExam(
                subjectId = activeSubject.id,
                requestedCount = req.requestedCount,
                scopeFileId = req.scopeFileId,
                isExplicitAllFilesScope = req.isExplicitAllFiles,
                allowedQuestionTypes = req.allowedQuestionTypes,
                difficultyPreset = req.difficultyPreset,
                examLanguage = req.examLanguage,
                bilingualPair = req.bilingualPair
            )
        },
        onDeleteSavedBatchedExam = { examId -> viewModel.deleteSavedBatchedExam(examId) },
        onRegenerateSavedBatchedExam = { examId -> viewModel.regenerateBatchedExam(examId) },
        canRegenerateBatchedExam = { session -> viewModel.canRegenerateBatchedExam(session, data.pdfFiles) }
    )

    SubjectWorkspaceScreen(
        data = data,
        documentActions = documentActions,
        studyActions = studyActions,
        tutorActions = tutorActions,
        knowledgeActions = knowledgeActions,
        chromeActions = chromeActions
    )
}
