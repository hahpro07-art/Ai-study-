package com.example.ui.viewmodel

import com.example.core.AppLanguage
import com.example.core.AppLogger
import com.example.core.FileNameUtils
import com.example.data.local.PdfFileEntity
import com.example.domain.assistant.CentralAssistantOrchestrator
import com.example.domain.background.DocumentPipelineSnapshot
import com.example.domain.core.AssistantIntentKind
import com.example.domain.core.KnowledgeQueryScope
import com.example.domain.rag.KnowledgeSearchFilter
import com.example.domain.rag.UnifiedKnowledgeSearchEngine
import com.example.domain.rag.UnifiedKnowledgeSearchResult
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun StudySession.closeSubject() {
    val closingSubjectId = _workspace.value.activeSubjectId
    openSubjectJob?.cancel()
    openSubjectJob = null
    batchedExamJob?.cancel()
    batchedExamJob = null
    readingPositionRepository.flushAllPendingAsync()
    selectionAiJob?.cancel()
    selectionAiJob = null
    autonomousObserversJob?.cancel()
    autonomousObserversJob = null
    syllabusPipelineJob?.cancel()
    syllabusPipelineJob = null
    tutorTurnJob?.cancel()
    tutorTurnJob = null
    lessonPrefetchJob?.cancel()
    lessonPrefetchJob = null
    professorActionJob?.cancel()
    professorActionJob = null
    autopilotAdvanceJob?.cancel()
    autopilotAdvanceJob = null
    deepTopicTeachingJob?.cancel()
    deepTopicTeachingJob = null
    duplicateAnalysisJob?.cancel()
    duplicateAnalysisJob = null
    selectPdfPageJob?.cancel()
    selectPdfPageJob = null
    scrollPageSettleJob?.cancel()
    scrollPageSettleJob = null
    if (!closingSubjectId.isNullOrBlank()) {
        requestCoordinator.cancelByPrefix("chat:$closingSubjectId")
        requestCoordinator.cancelByPrefix("mode:$closingSubjectId:")
    }
    // Release native PdfRenderer handles and trim cached bitmaps promptly when exiting a subject workspace
    viewModelScope.launch(Dispatchers.IO) {
        runCatching { pageRenderer.closeAllSessions() }
        runCatching { pageRenderer.renderCache.trimToFraction(0.35f) }
    }
    _autonomousTutorState.value = AutonomousTutorUiState()
    _docIntelControl.update {
        it.copy(
            activeExplanationId = null,
            activeExplanationOverride = null,
            indexingError = null,
            teachingError = null,
            isTeachingTopic = false
        )
    }
    _workspace.update {
        WorkspaceUiState()
    }
}

internal fun StudySession.createSubject(
    title: String,
    description: String,
    colorIndex: Int,
    iconKey: String,
    onCreated: (String) -> Unit = {}
) {
    viewModelScope.launch {
        val result = cloudRepo.createSubject(title, description, colorIndex, iconKey)
        result.onSuccess { newId ->
            onLocalDataMutated()
            onCreated(newId)
        }.onFailure { err ->
            _workspace.update { it.copy(statusBannerMessage = err.localizedMessage) }
        }
    }
}

internal fun StudySession.updateSubjectMetadata(
    subjectId: String,
    title: String,
    description: String,
    colorIndex: Int,
    iconKey: String
) {
    viewModelScope.launch {
        val res = cloudRepo.updateSubjectMetadata(subjectId, title, description, colorIndex, iconKey)
        res.onSuccess { onLocalDataMutated() }
            .onFailure { err ->
                _workspace.update { it.copy(statusBannerMessage = err.localizedMessage) }
            }
    }
}

internal fun StudySession.deleteSubject(subjectId: String) {
    viewModelScope.launch {
        val localFiles = localDao.getAllPdfFilesForSubjectIncludingTrash(subjectId)
        val contentHashes = localFiles.map { it.contentHash }.filter { it.isNotBlank() }.distinct()
        localFiles.forEach { file ->
            readingPositionRepository.clearForDocument(file.id)
            pageRenderer.closeSession(File(file.localPath))
            storageManager.deleteLocalPdf(file.localPath)
            storageManager.clearVersions(file.id)
        }
        localDao.deletePdfFilesBySubject(subjectId)
        knowledgeLifecycleManager?.let { lifecycle ->
            lifecycle.purgeSubjectDerivedKnowledge(subjectId)
            lifecycle.purgeUnreferencedOcrCache(contentHashes)
        }
        prefsRepo.addDeletedSubjectTombstone(subjectId, localFiles.map { it.id })
        cloudRepo.deleteSubject(subjectId)
        onLocalDataMutated()
        if (_workspace.value.activeSubjectId == subjectId) {
            closeSubject()
        }
    }
}

internal fun StudySession.renamePdfFile(pdfFileId: String, newName: String) {
    val clean = newName.trim()
    if (clean.isEmpty()) return
    viewModelScope.launch {
        val existing = localDao.getPdfFileById(pdfFileId)
        val normalized = FileNameUtils.preserveExtensionOnRename(
            oldFileName = existing?.displayName.orEmpty(),
            newInput = clean,
            defaultExtension = ".pdf"
        )
        localDao.renamePdfFile(pdfFileId, normalized)
        localDao.updatePagesFileName(pdfFileId, normalized)
        localDao.updateChunksFileName(pdfFileId, normalized)
    }
}

internal fun StudySession.movePdfToSubject(pdfFile: PdfFileEntity, targetSubjectId: String) {
    if (pdfFile.subjectId == targetSubjectId) return
    viewModelScope.launch {
        val sourceSubjectId = pdfFile.subjectId
        val targetFiles = localDao.getPdfFiles(targetSubjectId)
        val nextOrder = (targetFiles.maxOfOrNull { it.sortOrder } ?: -1) + 1
        localDao.movePdfFileToSubject(pdfFile.id, targetSubjectId, nextOrder)
        localDao.movePdfPagesToSubject(pdfFile.id, targetSubjectId)
        localDao.movePdfChunksToSubject(pdfFile.id, targetSubjectId)
        localDao.movePdfAnnotationsToSubject(pdfFile.id, targetSubjectId)
        localDao.movePdfReadingPositionToSubject(pdfFile.id, targetSubjectId)
        if (sourceSubjectId != com.example.data.local.UNFILED_SUBJECT_ID && sourceSubjectId.isNotBlank()) {
            runCatching { cloudRepo.invalidateSubjectAnalysisCache(sourceSubjectId) }
            val remaining = localDao.getPdfFiles(sourceSubjectId)
            runCatching {
                cloudRepo.updateSubjectProgress(
                    subjectId = sourceSubjectId,
                    fileCount = remaining.size,
                    totalPages = remaining.sumOf { it.pageCount }
                )
            }
        }
        if (targetSubjectId != com.example.data.local.UNFILED_SUBJECT_ID && targetSubjectId.isNotBlank()) {
            runCatching { cloudRepo.invalidateSubjectAnalysisCache(targetSubjectId) }
            val updatedTarget = localDao.getPdfFiles(targetSubjectId)
            runCatching {
                cloudRepo.updateSubjectProgress(
                    subjectId = targetSubjectId,
                    fileCount = updatedTarget.size,
                    totalPages = updatedTarget.sumOf { it.pageCount }
                )
            }
        }
        onLocalDataMutated()
        val lang = preferences.value.language
        val destLabel = if (targetSubjectId == com.example.data.local.UNFILED_SUBJECT_ID) {
            if (lang == AppLanguage.AR) "غير موزع" else com.example.core.uiLabel("Unfiled", lang)
        } else {
            currentSubjectsList().firstOrNull { it.id == targetSubjectId }?.title
                ?: if (lang == AppLanguage.AR) "المادة" else com.example.core.uiLabel("Subject", lang)
        }
        _workspace.update {
            it.copy(
                statusBannerMessage = if (lang == AppLanguage.AR) {
                    "تم نقل «${pdfFile.displayName}» إلى «$destLabel»."
                } else {
                    "${com.example.core.uiLabel("Moved", lang)} \"${pdfFile.displayName}\" ${com.example.core.uiLabel("to", lang)} \"$destLabel\"."
                }
            )
        }
    }
}

internal fun StudySession.reorderPdfFile(subjectId: String, pdfFileId: String, moveUp: Boolean) {
    viewModelScope.launch {
        val list = localDao.getPdfFiles(subjectId).toMutableList()
        val idx = list.indexOfFirst { it.id == pdfFileId }
        if (idx < 0) return@launch
        val targetIdx = if (moveUp) idx - 1 else idx + 1
        if (targetIdx !in list.indices) return@launch
        val item = list.removeAt(idx)
        list.add(targetIdx, item)
        list.forEachIndexed { order, entity ->
            localDao.updatePdfSortOrder(entity.id, order)
        }
    }
}

internal fun StudySession.setPdfOrder(subjectId: String, orderedIds: List<String>) {
    if (orderedIds.isEmpty()) return
    viewModelScope.launch {
        val existing = localDao.getPdfFiles(subjectId)
        if (existing.isEmpty()) return@launch
        val existingById = existing.associateBy { it.id }
        val reordered = buildList {
            orderedIds.forEach { id -> existingById[id]?.let(::add) }
            val seen = orderedIds.toSet()
            existing.forEach { entity -> if (entity.id !in seen) add(entity) }
        }
        reordered.forEachIndexed { order, entity ->
            localDao.updatePdfSortOrder(entity.id, order)
        }
    }
}

internal fun StudySession.deletePdfFile(subjectId: String, pdfFile: PdfFileEntity) {
    movePdfToTrash(subjectId, pdfFile)
}

internal fun StudySession.movePdfToTrash(subjectId: String, pdfFile: PdfFileEntity) {
    viewModelScope.launch {
        pageRenderer.closeSession(File(pdfFile.localPath))
        localDao.setPdfTrashed(pdfFile.id, isTrashed = true, trashedAtMillis = System.currentTimeMillis())
        val remaining = localDao.getPdfFiles(subjectId)
        if (subjectId != com.example.data.local.UNFILED_SUBJECT_ID) {
            cloudRepo.invalidateSubjectAnalysisCache(subjectId)
            cloudRepo.updateSubjectProgress(
                subjectId = subjectId,
                fileCount = remaining.size,
                totalPages = remaining.sumOf { it.pageCount }
            )
        }
        if (_workspace.value.selectedPdfFileId == pdfFile.id) {
            val next = remaining.firstOrNull()
            if (next != null) {
                selectPdfFile(next.id, pageNumber = null, isExplicitNavigation = true)
            } else {
                _workspace.update {
                    it.copy(
                        selectedPdfFileId = null,
                        renderedBitmap = null,
                        currentPageEntity = null
                    )
                }
            }
        }
        if (_workspace.value.scopeFileId == pdfFile.id) {
            _workspace.update { it.copy(scopeFileId = null) }
        }
        val lang = preferences.value.language
        _workspace.update {
            it.copy(
                statusBannerMessage = if (lang == AppLanguage.AR) {
                    "تم نقل \"${pdfFile.displayName}\" إلى سلة المحذوفات."
                } else {
                    "${com.example.core.uiLabel("Moved", lang)} \"${pdfFile.displayName}\" ${com.example.core.uiLabel("to Trash", lang)}."
                }
            )
        }
    }
}

internal fun StudySession.restorePdfFromTrash(pdfFile: PdfFileEntity) {
    viewModelScope.launch {
        localDao.setPdfTrashed(pdfFile.id, isTrashed = false, trashedAtMillis = 0L)
        if (pdfFile.subjectId != com.example.data.local.UNFILED_SUBJECT_ID) {
            cloudRepo.invalidateSubjectAnalysisCache(pdfFile.subjectId)
            val updated = localDao.getPdfFiles(pdfFile.subjectId)
            cloudRepo.updateSubjectProgress(
                subjectId = pdfFile.subjectId,
                fileCount = updated.size,
                totalPages = updated.sumOf { it.pageCount }
            )
        }
        val lang = preferences.value.language
        _workspace.update {
            it.copy(
                statusBannerMessage = if (lang == AppLanguage.AR) {
                    "تمت استعادة \"${pdfFile.displayName}\" بنجاح."
                } else {
                    "${com.example.core.uiLabel("Restored", lang)} \"${pdfFile.displayName}\"."
                }
            )
        }
    }
}

internal fun StudySession.permanentlyDeletePdf(pdfFile: PdfFileEntity) {
    viewModelScope.launch {
        val lifecycle = knowledgeLifecycleManager
        if (lifecycle != null) {
            lifecycle.permanentlyPurgeDocument(
                documentId = pdfFile.id,
                subjectId = pdfFile.subjectId,
                contentHash = pdfFile.contentHash,
                onBeforeRowDelete = {
                    readingPositionRepository.clearForDocument(pdfFile.id)
                    pageRenderer.closeSession(File(pdfFile.localPath))
                    storageManager.deleteLocalPdf(pdfFile.localPath)
                    storageManager.clearVersions(pdfFile.id)
                }
            )
            cloudRepo.deleteDocumentAiMemory(pdfFile.id)
        } else {
            readingPositionRepository.clearForDocument(pdfFile.id)
            pageRenderer.closeSession(File(pdfFile.localPath))
            storageManager.deleteLocalPdf(pdfFile.localPath)
            storageManager.clearVersions(pdfFile.id)
            cloudRepo.deleteChunkEmbeddingsForDocument(pdfFile.id)
            docIntelligenceDao?.deleteDocumentIntelligenceAtomically(pdfFile.id)
            localDao.deletePdfFile(pdfFile.id)
            cloudRepo.deleteDocumentAiMemory(pdfFile.id)
        }
        prefsRepo.addDeletedPdfTombstones(listOf(pdfFile.id))
        onLocalDataMutated()
    }
}

internal fun StudySession.emptyPdfTrash() {
    viewModelScope.launch {
        val trashed = localDao.getTrashedPdfFiles()
        val lifecycle = knowledgeLifecycleManager
        trashed.forEach { file ->
            if (lifecycle != null) {
                lifecycle.permanentlyPurgeDocument(
                    documentId = file.id,
                    subjectId = file.subjectId,
                    contentHash = file.contentHash,
                    onBeforeRowDelete = {
                        readingPositionRepository.clearForDocument(file.id)
                        pageRenderer.closeSession(File(file.localPath))
                        storageManager.deleteLocalPdf(file.localPath)
                        storageManager.clearVersions(file.id)
                    }
                )
                cloudRepo.deleteDocumentAiMemory(file.id)
            } else {
                readingPositionRepository.clearForDocument(file.id)
                pageRenderer.closeSession(File(file.localPath))
                storageManager.deleteLocalPdf(file.localPath)
                storageManager.clearVersions(file.id)
                cloudRepo.deleteChunkEmbeddingsForDocument(file.id)
                docIntelligenceDao?.deleteDocumentIntelligenceAtomically(file.id)
                localDao.deletePdfFile(file.id)
                cloudRepo.deleteDocumentAiMemory(file.id)
            }
        }
        if (trashed.isNotEmpty()) {
            prefsRepo.addDeletedPdfTombstones(trashed.map { it.id })
            onLocalDataMutated()
        }
    }
}

/**
 * Subject-isolated or cross-subject unified search over active (non-trashed) materials.
 * Subject-scoped queries never leak chunks from other subjects; global queries always attach
 * subject, file, format, version fingerprint, page, and section provenance.
 */
internal suspend fun StudySession.searchUnifiedKnowledge(
    query: String,
    filter: KnowledgeSearchFilter = KnowledgeSearchFilter()
): UnifiedKnowledgeSearchResult = withContext(Dispatchers.IO) {
    val activeFiles = localDao.getAllActivePdfFilesSnapshot()
    val activeFilesById = activeFiles.associateBy { it.id }
    val subjectTitlesById = currentSubjectsList().associate { it.id to it.title }
    val chunks = when (val scope = filter.scope) {
        is KnowledgeQueryScope.SubjectOnly -> knowledge.chunks(scope.subjectId)
        is KnowledgeQueryScope.SpecificFile -> knowledge.chunks(scope.subjectId)
        is KnowledgeQueryScope.AllSubjectsGlobal -> localDao.getAllActiveChunksForGlobalSearch()
    }
    val semanticChunks = when (val scope = filter.scope) {
        is KnowledgeQueryScope.SubjectOnly -> docIntelligenceDao?.getSemanticChunksForSubject(scope.subjectId).orEmpty()
        is KnowledgeQueryScope.SpecificFile -> docIntelligenceDao?.getSemanticChunksForDocument(scope.fileId).orEmpty()
        is KnowledgeQueryScope.AllSubjectsGlobal -> docIntelligenceDao?.getAllActiveSemanticChunksForGlobalSearch().orEmpty()
    }
    UnifiedKnowledgeSearchEngine.search(
        query = query,
        filter = filter,
        allActiveChunks = chunks,
        activeFilesById = activeFilesById,
        subjectTitlesById = subjectTitlesById,
        semanticChunks = semanticChunks
    )
}

internal fun StudySession.runGlobalUnifiedSearch(query: String) {
    val clean = query.trim()
    globalSearchJob?.cancel()
    if (clean.length < 2) {
        _globalSearchResults.value = null
        _isGlobalSearching.value = false
        return
    }
    globalSearchJob = viewModelScope.launch {
        _isGlobalSearching.value = true
        kotlinx.coroutines.delay(250L)
        try {
            val res = searchUnifiedKnowledge(
                query = clean,
                filter = KnowledgeSearchFilter(
                    scope = KnowledgeQueryScope.AllSubjectsGlobal,
                    topK = 20
                )
            )
            _globalSearchResults.value = res
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.w(VM_TAG, "Global unified search failed", e)
            _globalSearchResults.value = null
        } finally {
            _isGlobalSearching.value = false
        }
    }
}

internal fun StudySession.clearGlobalUnifiedSearch() {
    globalSearchJob?.cancel()
    _globalSearchResults.value = null
    _isGlobalSearching.value = false
}

internal fun StudySession.openSubjectAtCitation(subjectId: String, fileId: String, pageNumber: Int) {
    openSubject(
        subjectId = subjectId,
        initialPdfFileId = fileId,
        initialPageNumber = pageNumber.coerceAtLeast(1)
    )
}

internal fun StudySession.saveQaAsFlashcard(question: String, answer: String, sourceLabel: String = "") {
    val subjectId = _workspace.value.activeSubjectId ?: return
    if (question.isBlank() || answer.isBlank()) return
    val resolvedLabel = sourceLabel.ifBlank {
        val activeFileId = _workspace.value.scopeFileId ?: _workspace.value.selectedPdfFileId
        val activeFileName = subjectPdfFiles.value.firstOrNull { it.id == activeFileId }?.displayName
        com.example.domain.assistant.SmartTeacherEngine.formatFlashcardSourceLabel(
            citationFileName = null,
            citationPage = null,
            activeScopeFileName = activeFileName,
            isExplicitAllFiles = _workspace.value.isExplicitAllFilesScope,
            language = preferences.value.language
        )
    }
    onLocalDataMutated()
    viewModelScope.launch {
        val res = cloudRepo.addFlashcards(
            subjectId = subjectId,
            cards = listOf(Triple(question, answer, resolvedLabel))
        )
        val isAr = preferences.value.language == AppLanguage.AR
        _workspace.update {
            it.copy(
                statusBannerMessage = if (res.isSuccess) {
                    if (isAr) "تم حفظ البطاقة في مراجعة المادة." else "${com.example.core.uiLabel("Saved as flashcard")}."
                } else {
                    if (isAr) "تعذّر حفظ البطاقة." else "${com.example.core.uiLabel("Could not save flashcard")}."
                }
            )
        }
    }
}

internal fun StudySession.saveFlashcardsBatch(items: List<com.example.domain.assistant.StructuredQaItem>) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val valid = items.filter { it.question.isNotBlank() && it.answer.isNotBlank() }
    if (valid.isEmpty()) return
    val activeFileId = _workspace.value.scopeFileId ?: _workspace.value.selectedPdfFileId
    val activeFileName = subjectPdfFiles.value.firstOrNull { it.id == activeFileId }?.displayName
    val isAllFiles = _workspace.value.isExplicitAllFilesScope
    val triples = valid.map { qa ->
        val label = com.example.domain.assistant.SmartTeacherEngine.formatFlashcardSourceLabel(
            citationFileName = qa.sourceFileName.takeIf { it.isNotBlank() },
            citationPage = qa.sourcePage,
            activeScopeFileName = activeFileName,
            isExplicitAllFiles = isAllFiles,
            language = preferences.value.language
        )
        Triple(qa.question.trim(), qa.answer.trim(), label)
    }
    onLocalDataMutated()
    viewModelScope.launch {
        val res = cloudRepo.addFlashcards(subjectId = subjectId, cards = triples)
        val isAr = preferences.value.language == AppLanguage.AR
        _workspace.update {
            it.copy(
                statusBannerMessage = if (res.isSuccess) {
                    if (isAr) "تم حفظ ${triples.size} بطاقات في مراجعة المادة." else "${com.example.core.uiLabel("Saved")} ${triples.size} ${com.example.core.uiLabel("flashcards")}."
                } else {
                    if (isAr) "تعذّر حفظ البطاقات." else "${com.example.core.uiLabel("Could not save flashcards")}."
                }
            )
        }
    }
}

/**
 * Explicit PDF Selection Comparison workflow: routes selected text, file name, page number,
 * and subject-scoped excerpts through CentralAssistantOrchestrator with COMPARE intent.
 */
internal fun StudySession.compareSelectedPdfSnippet(selectedText: String, fileName: String, pageNumber: Int) {
    val clean = selectedText.trim()
    if (clean.isEmpty()) return
    val isAr = preferences.value.language == AppLanguage.AR
    val prompt = if (isAr) {
        "قارن بين المفهوم/النص المحدد من ($fileName ص.$pageNumber) والمفاهيم المقابلة أو المرتبطة به في ملفات المادة، واعرض جدول مقارنة واضح مع أوجه الشبه والاختلاف والخلاصة."
    } else {
        "${com.example.core.uiLabel("Compare the selected concept/excerpt from")} ($fileName p.$pageNumber) ${com.example.core.uiLabel("with related concepts in this subject's materials, and present a clear comparison table with criteria, differences, and a concise summary")}."
    }
    onLocalDataMutated()
    sendTutorQuestionInternal(
        questionText = prompt,
        snippetOverride = clean,
        intentOverride = AssistantIntentKind.COMPARE,
        selectedFileNameOverride = fileName,
        selectedPageOverride = pageNumber
    )
}

/**
 * Aggregated live stream of truthful 8-state [DocumentPipelineSnapshot] diagnostics keyed by
 * `documentId` across every subject, powering Materials Library status badges and filters.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal fun StudySession.observeAllDocumentPipelineSnapshots(): Flow<Map<String, DocumentPipelineSnapshot>> {
    return subjectsState.flatMapLatest { state ->
        val userSubjectIds = (state as? DataUiState.Success)?.data?.map { it.id }.orEmpty()
        val subjectIds = (userSubjectIds + com.example.data.local.UNFILED_SUBJECT_ID).distinct()
        kotlinx.coroutines.flow.combine(subjectIds.map { observeDocumentPipelineSnapshots(it) }) { perSubjectLists ->
            buildMap {
                perSubjectLists.forEach { list ->
                    list.forEach { snap -> put(snap.documentId, snap) }
                }
            }
        }
    }
}
