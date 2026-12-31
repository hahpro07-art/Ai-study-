package com.example.ui.viewmodel

import com.example.core.AppLanguage
import com.example.core.AppLogger
import com.example.data.ai.AiCompletenessValidator
import com.example.data.ai.AiUsageEvent
import com.example.data.ai.HomeworkFollowUpTurn
import com.example.data.ai.HomeworkSolutionData
import com.example.data.ai.IncompleteStreamException
import com.example.data.ai.TutorTeachingStyle
import com.example.data.local.AiUsageLogEntity
import com.example.data.local.HomeworkSolutionEntity
import com.example.data.local.PdfChunkEntity
import com.example.domain.ai.AiMemoryPromptComposer
import com.example.domain.ai.SubjectMemoryData
import com.example.domain.ai.SubjectMemoryEngine
import com.example.domain.ai.TaskBudgetProfile
import com.example.domain.assistant.CentralAssistantOrchestrator
import com.example.domain.assistant.CentralAssistantRequest
import com.example.domain.core.AssistantIntentKind
import com.example.domain.core.KnowledgeQueryScope
import com.example.domain.intelligence.QueryWorkflowIntent
import com.example.domain.intelligence.WorkflowIntentClassifier
import com.example.domain.pdf.PdfSourceNavigator
import com.example.domain.rag.EvidenceSufficiency
import com.example.domain.rag.KnowledgeSearchFilter
import com.example.domain.rag.QueryUnderstandingEngine
import com.example.domain.rag.RagRetriever
import com.example.domain.rag.UnifiedKnowledgeSearchResult
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun StudySession.askHomeworkFollowUp(question: String) {
    val cleanQ = question.trim()
    val currentState = _solverState.value
    val activeSol = currentState.activeSolution ?: return
    if (cleanQ.isEmpty() || currentState.isFollowUpResponding) return

    val updatedHistory = currentState.followUpTurns + HomeworkFollowUpTurn(isUser = true, text = cleanQ)
    _solverState.update {
        it.copy(
            followUpTurns = updatedHistory,
            isFollowUpResponding = true,
            streamingFollowUp = null,
            solverError = null
        )
    }

    viewModelScope.launch {
        try {
            // Accumulate follow-up answer silently in background and render ONCE when complete
            var reply = ""
            aiService.streamHomeworkFollowUp(
                solution = activeSol,
                followUpQuestion = cleanQ,
                history = updatedHistory,
                language = preferences.value.language,
                selectedModel = preferences.value.selectedModel
            ).collect { partial ->
                reply = partial
            }
            val finalTurns = updatedHistory + HomeworkFollowUpTurn(isUser = false, text = reply)
            _solverState.update {
                it.copy(
                    followUpTurns = finalTurns,
                    streamingFollowUp = null,
                    isFollowUpResponding = false
                )
            }
            val activeId = _solverState.value.activeSolutionId
            val existingEntity = homeworkHistory.value.firstOrNull { it.id == activeId }
            if (existingEntity != null) {
                cloudRepo.saveHomeworkSolution(
                    existingEntity.copy(followUpsJson = HomeworkFollowUpTurn.listToJson(finalTurns))
                )
            }
        } catch (e: CancellationException) {
            _solverState.update { it.copy(isFollowUpResponding = false, streamingFollowUp = null) }
            throw e
        } catch (e: Exception) {
            _solverState.update {
                it.copy(
                    isFollowUpResponding = false,
                    streamingFollowUp = null,
                    solverError = formatDetailedError(
                        e,
                        fallbackAr = "تعذّر الرد على سؤال المتابعة.",
                        fallbackEn = "Could not answer follow-up question."
                    )
                )
            }
        }
    }
}

internal fun StudySession.loadHomeworkFromHistory(entity: HomeworkSolutionEntity) {
    val parsed = HomeworkSolutionData.fromJson(entity.solutionJson) ?: return
    val turns = HomeworkFollowUpTurn.listFromJson(entity.followUpsJson)
    _solverState.value = HomeworkSolverUiState(
        activeSolutionId = entity.id,
        activeSolution = parsed,
        followUpTurns = turns
    )
}

internal fun StudySession.deleteHomeworkSolution(id: String) {
    viewModelScope.launch {
        cloudRepo.deleteHomeworkSolution(id)
        if (_solverState.value.activeSolutionId == id) {
            _solverState.value = HomeworkSolverUiState()
        }
    }
}

internal fun StudySession.clearActiveHomework() {
    _solverState.value = HomeworkSolverUiState()
}

// --- AI TUTOR & CONVERSATION HISTORY ---
internal fun StudySession.selectConversation(conversationId: String) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    if (conversationId.isBlank()) return
    val ws = _workspace.value
    val linkedFile = subjectConversations.value.firstOrNull { it.id == conversationId }?.linkedDocumentId
        ?.takeIf { id -> id.isNotBlank() && subjectPdfFiles.value.any { it.id == id } }
    if (linkedFile != null && (ws.isExplicitAllFilesScope || ws.selectedPdfFileId != linkedFile)) {
        setScopeFileId(linkedFile)
    }
    val activeFileId = linkedFile ?: ws.selectedPdfFileId?.takeIf { it.isNotBlank() } ?: ws.scopeFileId
    val scopeKey = conversationMapKey(subjectId, activeFileId, linkedFile == null && ws.isExplicitAllFilesScope)
    if (activeConversationId.value != conversationId) _olderMessagesByConversation.update { emptyMap() }
    _activeConversationIdBySubject.update { it + (scopeKey to conversationId) }
    _workspace.update { it.copy(streamingTutorReply = null, tutorError = null) }
    viewModelScope.launch(Dispatchers.IO) {
        val total = runCatching { cloudRepo.countConversationMessages(conversationId) }.getOrDefault(0)
        _totalMessageCountByConversation.update { it + (conversationId to total) }
    }
}

internal fun StudySession.startNewConversation(title: String = "") {
    val subjectId = _workspace.value.activeSubjectId ?: return
    if (_workspace.value.isTutorResponding) return
    val ws = _workspace.value
    val scopeId = ws.selectedPdfFileId?.takeIf { it.isNotBlank() && !ws.isExplicitAllFilesScope }
        ?: ws.scopeFileId?.takeIf { it.isNotBlank() && !ws.isExplicitAllFilesScope }
    val scopeKey = conversationMapKey(subjectId, scopeId, ws.isExplicitAllFilesScope)
    val scopeName = subjectPdfFiles.value.firstOrNull { it.id == scopeId }?.displayName.orEmpty()
    viewModelScope.launch(Dispatchers.IO) {
        val defaultTitle = title.ifBlank {
            if (preferences.value.language == AppLanguage.AR) "محادثة جديدة" else com.example.core.uiLabel("New Conversation")
        }
        val created = cloudRepo.createConversation(
            subjectId = subjectId,
            title = defaultTitle,
            linkedDocumentId = scopeId.orEmpty(),
            linkedDocumentName = scopeName
        ).getOrNull() ?: return@launch
        _activeConversationIdBySubject.update { it + (scopeKey to created.id) }
        _totalMessageCountByConversation.update { it + (created.id to 0) }
        _olderMessagesByConversation.update { it - created.id }
        _workspace.update { it.copy(streamingTutorReply = null, tutorError = null) }
        onLocalDataMutated()
    }
}

internal fun StudySession.renameConversation(conversationId: String, newTitle: String) {
    val clean = newTitle.trim()
    if (conversationId.isBlank() || clean.isEmpty()) return
    viewModelScope.launch(Dispatchers.IO) {
        cloudRepo.renameConversation(conversationId, clean)
        onLocalDataMutated()
    }
}

internal fun StudySession.togglePinConversation(conversationId: String, isPinned: Boolean) {
    if (conversationId.isBlank()) return
    viewModelScope.launch(Dispatchers.IO) {
        cloudRepo.togglePinConversation(conversationId, isPinned)
        onLocalDataMutated()
    }
}

internal fun StudySession.deleteConversation(conversationId: String) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    if (conversationId.isBlank() || _workspace.value.isTutorResponding) return
    val ws = _workspace.value
    val activeFileId = ws.selectedPdfFileId?.takeIf { it.isNotBlank() && !ws.isExplicitAllFilesScope }
        ?: ws.scopeFileId?.takeIf { it.isNotBlank() && !ws.isExplicitAllFilesScope }
    val scopeKey = conversationMapKey(subjectId, activeFileId, ws.isExplicitAllFilesScope)
    viewModelScope.launch(Dispatchers.IO) {
        cloudRepo.deleteConversation(conversationId)
        _olderMessagesByConversation.update { it - conversationId }
        _totalMessageCountByConversation.update { it - conversationId }
        val remaining = cloudRepo.getConversations(subjectId).let { all ->
            if (!ws.isExplicitAllFilesScope && !activeFileId.isNullOrBlank()) all.filter { it.linkedDocumentId == activeFileId }
            else all
        }
        val nextId = remaining.firstOrNull()?.id
        _activeConversationIdBySubject.update { map ->
            if (nextId != null) map + (scopeKey to nextId) else map - scopeKey
        }
        _workspace.update { it.copy(streamingTutorReply = null, tutorError = null) }
        onLocalDataMutated()
    }
}

internal fun StudySession.loadOlderMessagesForActiveConversation() {
    val convId = activeConversationId.value ?: return
    val currentLoaded = subjectChatMessages.value
    val oldestTs = currentLoaded.firstOrNull()?.createdAt?.toDate()?.time ?: return
    viewModelScope.launch(Dispatchers.IO) {
        val olderBatch = cloudRepo.loadOlderConversationMessages(
            conversationId = convId,
            beforeMillis = oldestTs,
            limit = CONVERSATION_PAGE_SIZE
        )
        val total = runCatching { cloudRepo.countConversationMessages(convId) }.getOrDefault(currentLoaded.size)
        _totalMessageCountByConversation.update { it + (convId to total) }
        if (olderBatch.isNotEmpty() && activeConversationId.value == convId) {
            _olderMessagesByConversation.update { map ->
                val merged = (olderBatch + map[convId].orEmpty())
                    .distinctBy { it.id }
                    .sortedBy { it.createdAt }
                map + (convId to merged)
            }
        }
    }
}

internal fun StudySession.sendTutorQuestion(questionText: String) {
    onLocalDataMutated()
    sendTutorQuestionInternal(questionText = questionText)
}

internal fun StudySession.sendTutorImage(questionText: String, imageBytes: ByteArray) {
    onLocalDataMutated()
    sendTutorQuestionInternal(
        questionText = questionText,
        attachedImage = imageBytes
    )
}

internal fun StudySession.sendSmartTeacherPrompt(
    prompt: String,
    intent: AssistantIntentKind,
    styleOverride: TutorTeachingStyle? = null
) {
    if (styleOverride != null) {
        _workspace.update { it.copy(tutorTeachingStyle = styleOverride) }
    }
    onLocalDataMutated()
    sendTutorQuestionInternal(
        questionText = prompt,
        intentOverride = intent
    )
}

internal fun StudySession.retryLastTutorQuestion() {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val ws = _workspace.value
    val fileId = ws.selectedPdfFileId ?: ws.scopeFileId
    val key = conversationMapKey(subjectId, fileId, ws.isExplicitAllFilesScope)
    val conversation = activeConversationId.value
    if (conversation != null && subjectConversations.value.none {
        it.id == conversation && it.subjectId == subjectId &&
            (ws.isExplicitAllFilesScope || fileId == null || it.linkedDocumentId == fileId)
    }) return
    val remembered = lastTutorPromptBySubject["$key::${conversation.orEmpty()}"]
    val messages = subjectChatMessages.value.filter { it.conversationId == conversation }
    val lastUserIndex = messages.indexOfLast { it.senderRole == "USER" }
    val lastTutorIndex = messages.indexOfLast { it.senderRole == "TUTOR" }
    val lastUserMsg = messages.getOrNull(lastUserIndex)
    val questionToRetry = remembered?.first ?: lastUserMsg?.content.orEmpty()
    if (questionToRetry.isBlank()) return
    val hasPendingUserBubble = lastUserIndex >= 0 && lastUserIndex > lastTutorIndex
    sendTutorQuestionInternal(
        questionText = questionToRetry,
        snippetOverride = remembered?.second,
        skipPersistingUserMessage = hasPendingUserBubble
    )
}

internal fun StudySession.sendTutorQuestionInternal(
    questionText: String,
    snippetOverride: String? = null,
    skipPersistingUserMessage: Boolean = false,
    intentOverride: AssistantIntentKind? = null,
    selectedFileNameOverride: String? = null,
    selectedPageOverride: Int? = null,
    attachedImage: ByteArray? = null
) {
    val cleanQuestion = questionText.trim()
    val subjectId = _workspace.value.activeSubjectId ?: return
    val subject = resolveSubjectOrUnfiled(subjectId) ?: return
    if (cleanQuestion.isEmpty()) return
    val reqKey = "chat:$subjectId"
    if (!requestCoordinator.tryAcquire(reqKey)) return

    val workspace = _workspace.value
    val isUnfiled = isUnfiledSubject(subjectId)
    val subjectFileIds = subjectPdfFiles.value.map { it.id }.toSet()
    val scopeId = if (isUnfiled) {
        workspace.selectedPdfFileId ?: workspace.scopeFileId
    } else {
        com.example.domain.assistant.SmartTeacherEngine.resolveEffectiveScopeFileId(
            scopeFileId = workspace.scopeFileId,
            selectedPdfFileId = workspace.selectedPdfFileId,
            isExplicitAllFilesScope = workspace.isExplicitAllFilesScope,
            subjectFileIds = subjectFileIds
        )
    }
    val scopeName = selectedFileNameOverride?.takeIf { it.isNotBlank() }
        ?: subjectPdfFiles.value.firstOrNull { it.id == scopeId }?.displayName.orEmpty()
    val pageAction = com.example.domain.assistant.SmartTeacherEngine.pageActionLabel(cleanQuestion)
    val workflowIntent = WorkflowIntentClassifier.classify(cleanQuestion)
    val snippet = snippetOverride?.takeIf { it.isNotBlank() } ?: if (pageAction != null) {
        // Keep page evidence private, including when the page has not been indexed yet.
        workspace.currentPageEntity?.takeIf {
            workflowIntent is QueryWorkflowIntent.PageRequest && it.pageNumber == workflowIntent.pageNumber &&
                it.pdfFileId == (scopeId ?: workspace.selectedPdfFileId)
        }?.extractedText?.take(550)?.takeIf { it.isNotBlank() }
    } else workspace.selectedSnippet.takeIf { it.isNotBlank() }
    val targetScopeKey = conversationMapKey(subjectId, scopeId, workspace.isExplicitAllFilesScope)
    val originalConversation = activeConversationId.value
    lastTutorPromptBySubject["$targetScopeKey::${originalConversation.orEmpty()}"] = cleanQuestion to snippet

    requestCoordinator.trackJob(
        reqKey,
        viewModelScope.launch {
            if (!networkMonitor.isCurrentlyOnline()) {
            requestCoordinator.release(reqKey)
            _workspace.update {
                it.copy(
                    isTutorResponding = false,
                    tutorError = if (preferences.value.language == AppLanguage.AR)
                        "لا يوجد اتصال بالإنترنت لإرسال السؤال للمدرّس الذكي."
                    else "${com.example.core.uiLabel("No internet connection to reach AI Tutor")}."
                )
            }
            return@launch
        }

        _workspace.update {
            it.copy(
                isTutorResponding = true,
                tutorError = null,
                streamingTutorReply = null,
                selectedSnippet = ""
            )
        }

        try {
            val resolvedConversationId = originalConversation?.takeIf { id ->
                subjectConversations.value.any { conversation ->
                    conversation.id == id && conversation.subjectId == subjectId &&
                        (scopeId == null || conversation.linkedDocumentId == scopeId)
                }
            } ?: run {
                val conv = if (!workspace.isExplicitAllFilesScope && !scopeId.isNullOrBlank()) {
                    cloudRepo.createConversation(
                        subjectId = subjectId,
                        title = cleanQuestion.take(60),
                        linkedDocumentId = scopeId,
                        linkedDocumentName = scopeName
                    ).getOrNull() ?: cloudRepo.ensureActiveConversation(
                        subjectId = subjectId,
                        defaultTitle = cleanQuestion.take(60),
                        linkedDocumentId = scopeId,
                        linkedDocumentName = scopeName
                    )
                } else {
                    cloudRepo.ensureActiveConversation(
                        subjectId = subjectId,
                        defaultTitle = cleanQuestion.take(60),
                        linkedDocumentId = scopeId.orEmpty(),
                        linkedDocumentName = scopeName
                    )
                }
                _activeConversationIdBySubject.update { it + (targetScopeKey to conv.id) }
                conv.id
            }

            lastTutorPromptBySubject["$targetScopeKey::$resolvedConversationId"] = cleanQuestion to snippet
            val priorMessagesSnapshot = subjectChatMessages.value.filter { it.conversationId == resolvedConversationId }

            if (!skipPersistingUserMessage) {
                val userMsgBody = pageAction ?: if (snippet != null) {
                    "$cleanQuestion\n\n> \"${snippet.take(400)}\""
                } else cleanQuestion

                cloudRepo.addChatMessage(
                    subjectId = subjectId,
                    senderRole = "USER",
                    content = userMsgBody,
                    citations = emptyList(),
                    scopeFileName = scopeName,
                    conversationId = resolvedConversationId
                ).getOrThrow()
            }

            val allFiles = localDao.getPdfFiles(subjectId)
            val allPages = localDao.getPagesForSubject(subjectId)
            val allChunks = knowledge.chunks(subjectId)
            val queryForRag = if (snippet != null) "$cleanQuestion $snippet" else cleanQuestion
            val analyzedQuery = QueryUnderstandingEngine.analyze(
                rawQuery = queryForRag,
                recentHistory = priorMessagesSnapshot
            )
            val activeFileIdForDoc = scopeId ?: workspace.selectedPdfFileId ?: allFiles.singleOrNull()?.id

            // WORKFLOW A (Page-based) vs WORKFLOW B (Full-Document Topic Knowledge Assembly) + Hybrid RAG
            var intelligenceContextBonus = ""

            suspend fun runHybridRag(): List<PdfChunkEntity> {
                val scopedPool = allChunks.filter { scopeId.isNullOrBlank() || it.pdfFileId == scopeId }
                val hybrid = RagRetriever.retrieveHybrid(
                    allChunks = scopedPool,
                    analyzedQuery = analyzedQuery,
                    scopeFileId = scopeId,
                    topK = analyzedQuery.recommendedTopK.coerceAtMost(TaskBudgetProfile.CHAT_QA.topKChunks + 4)
                )
                if (hybrid.sufficiency != EvidenceSufficiency.STRONG && !hybrid.insufficientReason.isNullOrBlank()) {
                    intelligenceContextBonus += buildString {
                        appendLine("\n[RAG EVIDENCE SUFFICIENCY: ${hybrid.sufficiency.name}]")
                        appendLine(hybrid.insufficientReason)
                        appendLine("If the imported material does not contain complete evidence for part of the question, state that honestly and do NOT fabricate page numbers or document quotes.")
                    }
                }
                return hybrid.chunks
            }

            val relevantChunks: List<PdfChunkEntity> = when (workflowIntent) {
                is QueryWorkflowIntent.PageRequest -> {
                    val targetFile = allFiles.firstOrNull { it.id == activeFileIdForDoc } ?: allFiles.singleOrNull()?.takeIf { activeFileIdForDoc == null }
                    val pageBlocks = if (targetFile != null && docIntelligenceDao != null) {
                        val existing = docIntelligenceDao.getBlocksForPage(targetFile.id, workflowIntent.pageNumber)
                        if (existing.isEmpty() && docIntelligenceEngine != null) {
                            val filePages = allPages.filter { it.pdfFileId == targetFile.id }
                            runCatching {
                                docIntelligenceEngine.ensureExtractedStructure(targetFile, filePages, forceRebuild = false)
                            }
                            docIntelligenceDao.getBlocksForPage(targetFile.id, workflowIntent.pageNumber)
                        } else existing
                    } else emptyList()

                    if (pageBlocks.isNotEmpty() && targetFile != null) {
                        pageBlocks.mapIndexed { idx, block ->
                            PdfChunkEntity(
                                pdfFileId = block.documentId,
                                subjectId = block.subjectId,
                                fileName = block.fileName,
                                pageNumber = block.pageNumber,
                                chunkIndex = idx,
                                text = block.content,
                                normalizedText = block.content.lowercase()
                            )
                        }
                    } else {
                        val exactPageChunks = allChunks.filter { c ->
                            c.pageNumber == workflowIntent.pageNumber &&
                                c.pdfFileId == targetFile?.id
                        }
                        exactPageChunks.sortedBy { it.chunkIndex }
                    }
                }

                is QueryWorkflowIntent.TopicRequest -> {
                    val assembledPkg = deepTopicTeachingEngine?.let { engine ->
                        runCatching {
                            engine.assembleTopicPackage(
                                subjectId = subjectId,
                                documentId = scopeId,
                                topicQuery = workflowIntent.topicQuery
                            )
                        }.getOrNull()
                    }

                    if (assembledPkg != null && assembledPkg.orderedBlocks.isNotEmpty()) {
                        intelligenceContextBonus = buildString {
                            appendLine("\n[WORKFLOW B — FULL-DOCUMENT TOPIC KNOWLEDGE ASSEMBLY]")
                            appendLine("Topic: ${assembledPkg.resolvedTitle}")
                            appendLine("Assembled ${assembledPkg.orderedBlocks.size} blocks across pages: ${assembledPkg.sourcePages.joinToString(", ")}")
                            if (assembledPkg.relatedCrossReferences.isNotEmpty()) {
                                appendLine("Cross-chapter links: ${assembledPkg.relatedCrossReferences.take(8).joinToString(" | ")}")
                            }
                            if (assembledPkg.missingOrOcrPendingPages.isNotEmpty()) {
                                appendLine("Coverage gap warning: OCR-pending/failed pages in document: ${assembledPkg.missingOrOcrPendingPages.joinToString(", ")}")
                            }
                            appendLine("Answer the question directly. Separate each concept with a short heading and explain it in short paragraphs. Cite source pages and identify outside information. Never display internal workflow labels.")
                        }
                        assembledPkg.orderedBlocks.take(32).mapIndexed { idx, block ->
                            PdfChunkEntity(
                                pdfFileId = block.documentId,
                                subjectId = block.subjectId,
                                fileName = block.fileName,
                                pageNumber = block.pageNumber,
                                chunkIndex = idx,
                                text = block.content,
                                normalizedText = block.content.lowercase()
                            )
                        }
                    } else {
                        runHybridRag()
                    }
                }
            }
            val memoryData = if (isUnfiled || scopeId != null || workflowIntent is QueryWorkflowIntent.PageRequest) null else SubjectMemoryData.fromEntity(cloudRepo.getSubjectMemory(subjectId))
            val contextBundle = SubjectMemoryEngine.selectContextForQuestion(
                memory = memoryData,
                question = cleanQuestion,
                recentMessages = priorMessagesSnapshot
            )
            val globalAiMem = preferences.value.globalAiMemory
            val activeFileIdForMemory = scopeId ?: workspace.selectedPdfFileId
            val activeFileNameForMemory = subjectPdfFiles.value.firstOrNull { it.id == activeFileIdForMemory }?.displayName
            val docAiMem = activeFileIdForMemory?.let { cloudRepo.getDocumentAiMemory(it) }
            val customMemoryBlock = AiMemoryPromptComposer.composeMemoryPromptBlock(
                globalConfig = globalAiMem,
                documentMemory = docAiMem,
                activePdfFileId = activeFileIdForMemory,
                activePdfFileName = activeFileNameForMemory,
                language = preferences.value.language
            )
            val useSessionContext = globalAiMem.sessionContextEnabled
            val unifiedScope = if (!scopeId.isNullOrBlank()) {
                KnowledgeQueryScope.SpecificFile(subjectId = subjectId, fileId = scopeId)
            } else {
                KnowledgeQueryScope.SubjectOnly(subjectId = subjectId)
            }
            val unifiedSearchResult = runCatching {
                searchUnifiedKnowledge(
                    query = queryForRag,
                    filter = KnowledgeSearchFilter(scope = unifiedScope, topK = 8)
                )
            }.getOrNull() ?: UnifiedKnowledgeSearchResult(
                query = queryForRag,
                scope = unifiedScope,
                items = emptyList(),
                distinctSubjectIds = emptySet(),
                distinctFileIds = emptySet(),
                analyzedQuery = analyzedQuery
            )
            val assistantIntent = intentOverride ?: CentralAssistantOrchestrator.classifyIntent(
                query = cleanQuestion,
                hasSelectedText = !snippet.isNullOrBlank()
            )
            val assistantSufficiency = CentralAssistantOrchestrator.evaluateEvidenceSufficiency(unifiedSearchResult)
            val assistantRequest = CentralAssistantRequest(
                query = cleanQuestion,
                scope = unifiedScope,
                subjectTitle = subject.title,
                language = preferences.value.language,
                allowGeneralKnowledge = true,
                selectedText = snippet.orEmpty(),
                selectedPageNumber = selectedPageOverride ?: workspace.currentPageNumber
            )
            val pageRequest = workflowIntent as? QueryWorkflowIntent.PageRequest
            val indexCoverage = com.example.domain.assistant.SmartTeacherEngine.assessDocumentIndexCoverage(
                files = allFiles,
                pages = allPages,
                effectiveScopeFileId = scopeId,
                subjectId = subjectId
            )
            val coverageDirective = if (indexCoverage.isEmpty || indexCoverage.isPartial) {
                buildString {
                    appendLine("\n[DOCUMENT EXTRACTION COVERAGE — BE HONEST]")
                    appendLine("Indexed ${indexCoverage.indexedPages}/${indexCoverage.totalPages} pages in active scope.")
                    appendLine("Do NOT pretend the entire file was read. Clearly label any general knowledge you add beyond indexed pages.")
                }
            } else ""
            val combinedSubjectMemory = if (pageRequest != null) {
                "Address only page ${pageRequest.pageNumber}. Cover its relevant concepts, diagrams and equations. Flag unclear OCR instead of guessing."
            } else buildString {
                if (scopeId == null && contextBundle.targetedMemoryBlock.isNotBlank()) appendLine(contextBundle.targetedMemoryBlock)
                if (coverageDirective.isNotBlank()) appendLine(coverageDirective)
                if (intelligenceContextBonus.isNotBlank()) appendLine(intelligenceContextBonus)
            }.trim()
            // The structured response still uses the orchestrator locally. Send only one evidence set.
            val tutorChunks = if (pageRequest != null || relevantChunks.isNotEmpty()) relevantChunks
            else unifiedSearchResult.items.take(8).map { item ->
                PdfChunkEntity(subjectId = item.subjectId, pdfFileId = item.fileId, fileName = item.fileName,
                    pageNumber = item.pageNumber, chunkIndex = item.chunkIndex, text = item.snippet,
                    normalizedText = item.snippet.lowercase())
            }
            val keepChat = useSessionContext && pageRequest == null


            // Never attach a whole book to a chat turn. Resolve media only after local retrieval.
            val pageSnapshots = when {
                attachedImage != null -> listOf(com.example.data.ai.PdfPageSnapshot("Student image", 1, attachedImage))
                pageRequest != null && activeFileIdForDoc != null -> {
                    val page = allPages.firstOrNull {
                        it.pdfFileId == activeFileIdForDoc && it.pageNumber == pageRequest.pageNumber
                    }
                    if (com.example.domain.assistant.SmartTeacherEngine.needsPageSnapshot(
                            page, tutorChunks.any { it.text.isNotBlank() }
                        )
                    ) renderCompactPageSnapshots(subjectId, activeFileIdForDoc, 1, exactPage = pageRequest.pageNumber)
                    else emptyList()
                }
                pageRequest != null || tutorChunks.any { it.text.isNotBlank() } || !snippet.isNullOrBlank() -> emptyList()
                scopeId != null -> renderCompactPageSnapshots(subjectId, scopeId, 2)
                else -> emptyList()
            }

            val requestedModelId = preferences.value.selectedModel.modelId
            // Stream chunks progressively to the chat UI (throttled ~45ms so rapid token bursts never freeze Compose)
            var fullReply = ""
            var lastUiEmitMs = 0L
            aiService.streamTutorReply(
                subjectTitle = subject.title,
                question = cleanQuestion,
                selectedSnippet = snippet,
                scopeFileName = scopeName.ifBlank { null },
                pdfSources = emptyList(),
                pageSnapshots = pageSnapshots,
                retrievedChunks = tutorChunks,
                recentHistory = if (keepChat) contextBundle.trimmedRecentHistory else emptyList(),
                language = preferences.value.language,
                selectedModel = preferences.value.selectedModel,
                teachingStyle = _workspace.value.tutorTeachingStyle,
                subjectMemoryContext = combinedSubjectMemory,
                earlierConversationSummary = if (keepChat) contextBundle.earlierConversationSummary else "",
                customMemoryPromptBlock = customMemoryBlock
            ).collect { partial ->
                if (partial.length >= fullReply.length) {
                    fullReply = partial
                    val now = System.currentTimeMillis()
                    if (now - lastUiEmitMs >= 45L || lastUiEmitMs == 0L) {
                        lastUiEmitMs = now
                        _workspace.update { state ->
                            if (state.streamingTutorReply == partial) state
                            else state.copy(streamingTutorReply = partial)
                        }
                    }
                }
            }
            fullReply = com.example.domain.assistant.AcademicResponseFormatter.directOpening(fullReply)
            // Flush final streamed snapshot immediately before finalizing
            if (fullReply.isNotBlank() && _workspace.value.streamingTutorReply != fullReply) {
                _workspace.update { it.copy(streamingTutorReply = fullReply) }
            }

            val tutorTruncReason = AiCompletenessValidator.detectTruncationReason(
                text = fullReply,
                finishReason = "STOP",
                isStream = false,
                requireSubstantiveProse = false
            )
            if (fullReply.isBlank() || tutorTruncReason != null) {
                throw IncompleteStreamException(
                    partialText = fullReply,
                    reason = tutorTruncReason ?: "IncompleteReply"
                )
            }

            val citationScope = if (pageRequest != null) activeFileIdForDoc else scopeId
            val allFilesForAnchors = allFiles.filter { citationScope == null || it.id == citationScope }
            val parsedTextWithAnchors = PdfSourceNavigator.parseTextWithInlineSourceAnchors(
                rawText = fullReply,
                files = allFilesForAnchors,
                pages = allPages,
                chunks = tutorChunks
            )
            val verifiedAnchors = RagRetriever.validateSourceAnchors(
                anchors = parsedTextWithAnchors.anchors,
                files = allFilesForAnchors,
                pages = allPages,
                evidenceChunks = tutorChunks,
                scopeFileId = citationScope
            )
            val executedModelId = aiUsageStats.value.lastModelId.ifBlank { requestedModelId }

            val verifiedCitations = verifiedAnchors.map { anchor ->
                val matchedHit = unifiedSearchResult.items.firstOrNull {
                    it.pageNumber == anchor.pageNumber && it.fileId == anchor.documentId
                }
                com.example.domain.assistant.CentralAssistantSourceCitation(
                    subjectId = subjectId,
                    subjectTitle = subject.title,
                    fileId = anchor.documentId.ifBlank { citationScope.orEmpty() },
                    fileName = anchor.documentName,
                    pageNumber = anchor.pageNumber,
                    sectionTitle = matchedHit?.sectionTitle.orEmpty(),
                    versionFingerprint = matchedHit?.versionFingerprint.orEmpty(),
                    snippet = matchedHit?.snippet.orEmpty()
                )
            }.ifEmpty {
                if (pageRequest != null) emptyList() else CentralAssistantOrchestrator.buildCitations(unifiedSearchResult, maxCitations = 6)
            }
            val structuredResponse = CentralAssistantOrchestrator.buildStructuredResponse(
                id = "resp_${System.currentTimeMillis()}",
                request = assistantRequest,
                intent = assistantIntent,
                sufficiency = assistantSufficiency,
                citations = verifiedCitations,
                generatedMarkdown = fullReply
            )
            val msgKey = fullReply.trim().take(120)

            cloudRepo.addChatMessage(
                subjectId = subjectId,
                senderRole = "TUTOR",
                content = fullReply,
                citations = verifiedAnchors.map { it.toStorageString() },
                scopeFileName = scopeName,
                conversationId = resolvedConversationId,
                modelUsed = executedModelId,
                requestedModelId = requestedModelId
            ).getOrThrow()
            _workspace.update {
                it.copy(
                    isTutorResponding = false,
                    streamingTutorReply = null,
                    centralAssistantResponsesByMsgKey = it.centralAssistantResponsesByMsgKey + (msgKey to structuredResponse)
                )
            }
            // The saved reply is already visible. Optional activity/count updates must never
            // keep the teacher spinner alive or turn a completed response into an error.
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val updatedCount = cloudRepo.countConversationMessages(resolvedConversationId)
                    _totalMessageCountByConversation.update {
                        it + (resolvedConversationId to updatedCount)
                    }
                    recordStudyProgress(subject, "TUTOR", cleanQuestion.take(80))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLogger.w(VM_TAG, "Tutor post-response bookkeeping failed", e)
                }
            }
        } catch (e: IncompleteStreamException) {
            AppLogger.w(VM_TAG, "AI Tutor stream interrupted before completion (${e.reason})", e)
            _workspace.update {
                it.copy(
                    isTutorResponding = false,
                    streamingTutorReply = e.partialText.ifBlank { null },
                    tutorError = if (preferences.value.language == AppLanguage.AR)
                        "انقطع الرد قبل الاكتمال وتم الاحتفاظ بالجزء الذي وصل. اضغط «إعادة المحاولة» لإنتاج رد كامل."
                    else "${com.example.core.uiLabel("Tutor reply was interrupted before completion")}; ${com.example.core.uiLabel("partial text was preserved. Tap Retry for a complete answer")}."
                )
            }
        } catch (e: com.example.data.ai.AiStreamingInterruptedException) {
            AppLogger.w(VM_TAG, "AI Tutor transport stream interrupted (${e.reason})", e)
            _workspace.update {
                it.copy(
                    isTutorResponding = false,
                    streamingTutorReply = e.partialText.ifBlank { null },
                    tutorError = if (preferences.value.language == AppLanguage.AR)
                        "انقطع البث المباشر أثناء التوليد وتم الاحتفاظ بالجزء الذي وصل."
                    else "${com.example.core.uiLabel("Live stream interrupted mid-generation")}; ${com.example.core.uiLabel("received partial text was preserved")}."
                )
            }
        } catch (e: TimeoutCancellationException) {
            AppLogger.e(VM_TAG, "AI Tutor timed out", e)
            _workspace.update {
                it.copy(
                    isTutorResponding = false,
                    streamingTutorReply = it.streamingTutorReply?.takeIf { s -> s.isNotBlank() },
                    tutorError = if (preferences.value.language == AppLanguage.AR)
                        "انتهت مهلة رد المدرّس الذكي. يرجى المحاولة مرة أخرى."
                    else "${com.example.core.uiLabel("AI Tutor timed out. Please try again")}."
                )
            }
        } catch (e: CancellationException) {
            _workspace.update { it.copy(isTutorResponding = false, streamingTutorReply = null) }
            throw e
        } catch (e: Exception) {
            AppLogger.e(VM_TAG, "AI Tutor failed", e)
            _workspace.update {
                it.copy(
                    isTutorResponding = false,
                    streamingTutorReply = it.streamingTutorReply?.takeIf { s -> s.isNotBlank() },
                    tutorError = formatDetailedError(
                        e,
                        fallbackAr = "تعذّر الحصول على رد من المدرّس الذكي.",
                        fallbackEn = "AI Tutor failed to respond."
                    )
                )
            }
        } finally {
            if (_workspace.value.isTutorResponding) {
                _workspace.update { it.copy(isTutorResponding = false) }
            }
            requestCoordinator.release(reqKey)
        }
    })
}

internal fun StudySession.clearSubjectChat() {
    val subjectId = _workspace.value.activeSubjectId ?: return
    if (_workspace.value.isTutorResponding) return
    val activeConvId = activeConversationId.value
    viewModelScope.launch(Dispatchers.IO) {
        val ws = _workspace.value
        val isPerFile = !ws.isExplicitAllFilesScope && !ws.selectedPdfFileId.isNullOrBlank()
        if (!activeConvId.isNullOrBlank()) {
            cloudRepo.clearConversationMessages(activeConvId)
            _olderMessagesByConversation.update { it - activeConvId }
            _totalMessageCountByConversation.update { it + (activeConvId to 0) }
        } else if (!isPerFile) {
            cloudRepo.clearChatMessages(subjectId)
        }
        _workspace.update {
            it.copy(
                streamingTutorReply = null,
                tutorError = null
            )
        }
    }
}

// --- HELPERS ---
internal suspend fun StudySession.recordCacheHitTelemetry(
    subjectId: String,
    operationName: String,
    modelId: String
) {
    val cleanModel = modelId.ifBlank { preferences.value.selectedModel.modelId }
    prefsRepo.recordAiUsage(
        AiUsageEvent(
            modelId = cleanModel,
            taskLabel = operationName,
            promptTokens = 0,
            outputTokens = 0,
            totalTokens = 0,
            usageMetadataAvailable = false,
            apiRequestCount = 0,
            durationMs = 1L,
            usedCache = true,
            reusedPreviousResult = true,
            status = "CACHE_HIT",
            subjectId = subjectId
        )
    )
    cloudRepo.recordAiUsageLog(
        AiUsageLogEntity(
            id = "log_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}",
            operationName = operationName,
            subjectId = subjectId,
            modelId = cleanModel,
            apiRequestCount = 0,
            inputTokens = 0,
            outputTokens = 0,
            totalTokens = 0,
            hasActualUsageMetadata = false,
            durationMs = 1L,
            usedCache = true,
            reusedPreviousResult = true,
            retried = false,
            retryReason = "",
            status = "CACHE_HIT"
        )
    )
}
