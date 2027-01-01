package com.example.ui.viewmodel

import com.example.core.AppLanguage
import com.example.data.local.PdfReadingPositionEntity
import com.example.domain.ai.CustomMemoryNote
import com.example.domain.ai.DocumentAiMemory
import com.example.domain.ai.GlobalAiMemoryConfig
import com.example.domain.pdf.ActiveSourceHighlight
import com.example.domain.pdf.CustomPenPreset
import com.example.domain.pdf.DocumentFormat
import com.example.domain.pdf.MultiFormatDocumentExtractor
import com.example.domain.pdf.PdfNavigationUndoEntry
import com.example.domain.pdf.PdfPageAnnotation
import com.example.domain.pdf.PdfPageRenderer
import com.example.domain.pdf.PdfSelectionAiAction
import com.example.domain.pdf.PdfSourceNavigator
import com.example.domain.pdf.PenToolSettings
import com.example.domain.rag.PdfSourceAnchor
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// --- PDF VIEWER & PAGE RENDERING ---
internal fun StudySession.selectPdfFile(
    pdfFileId: String,
    pageNumber: Int? = null,
    isExplicitNavigation: Boolean = pageNumber != null,
    selectAsScope: Boolean = false
) {
    selectPdfPageJob?.cancel()
    scrollPageSettleJob?.cancel()
    selectPdfPageJob = viewModelScope.launch {
        val previousFileId = _workspace.value.selectedPdfFileId
        if (!previousFileId.isNullOrBlank() && previousFileId != pdfFileId) {
            readingPositionRepository.flushDocumentNow(previousFileId)
        }

        val file = withContext(Dispatchers.IO) { localDao.getPdfFileById(pdfFileId) } ?: return@launch
        if (selectAsScope && file.subjectId != _workspace.value.activeSubjectId) return@launch
        val totalPages = file.pageCount.coerceAtLeast(1)
        val isSameFile = _workspace.value.selectedPdfFileId == pdfFileId

        val savedPosition = if (pageNumber == null) {
            readingPositionRepository.getPosition(
                documentId = pdfFileId,
                subjectId = file.subjectId,
                fallbackLastReadPage = file.lastReadPage,
                maxPageCount = totalPages
            )
        } else {
            val explicitClamped = pageNumber.coerceIn(1, totalPages)
            PdfReadingPositionEntity(
                documentId = pdfFileId,
                subjectId = file.subjectId,
                pageNumber = explicitClamped,
                visiblePageNumber = explicitClamped,
                scrollOffsetPx = 0,
                scrollOffsetFraction = 0f,
                horizontalOffsetPx = 0,
                zoomScale = 1f,
                lastOpenedAtMillis = System.currentTimeMillis()
            )
        }

        val clampedPage = savedPosition.pageNumber.coerceIn(1, totalPages)
        val format = DocumentFormat.fromStored(file.docFormat)
        val restoreNonce = readingPositionRestoreNonceCounter.incrementAndGet()

        val navSnapshot = if (!isSameFile) {
            navStateController.onDocumentOpened(
                documentId = pdfFileId,
                initialPage = clampedPage,
                pageCount = totalPages
            )
        } else if (isExplicitNavigation) {
            navStateController.requestExplicitNavigation(
                documentId = pdfFileId,
                targetPage = clampedPage,
                pageCount = totalPages,
                reason = com.example.domain.pdf.PdfNavigationReason.EXPLICIT_BUTTON
            )
        } else {
            navStateController.currentSnapshot()
        }

        // Native PDF pages are rendered & cached by PdfContinuousPageSurface via PdfPageRenderer,
        // and standalone IMAGE files are adaptively decoded (2048px -> 4096px) by ImageAndScanViewer.
        val needsFallbackBitmap = false

        _workspace.update {
            val isUnfiledFile = isUnfiledSubject(file.subjectId)
            val followOpenFileScope = selectAsScope || isUnfiledFile || (!isSameFile && !it.isExplicitAllFilesScope)
            it.copy(
                selectedPdfFileId = pdfFileId,
                scopeFileId = if (followOpenFileScope || (it.scopeFileId.isNullOrBlank() && !it.isExplicitAllFilesScope)) pdfFileId else it.scopeFileId,
                isExplicitAllFilesScope = if (selectAsScope || isUnfiledFile) false else it.isExplicitAllFilesScope,
                selectedStudyTopicIds = if (selectAsScope || !isSameFile) emptySet() else it.selectedStudyTopicIds,
                wholeStudyPartialResumeAvailable = isSameFile && !selectAsScope && it.wholeStudyPartialResumeAvailable,
                selectedSnippet = if (isSameFile) it.selectedSnippet else "",
                currentPageEntity = it.currentPageEntity?.takeIf { page ->
                    page.pdfFileId == pdfFileId && page.pageNumber == navSnapshot.authoritativePage
                },
                currentPageNumber = navSnapshot.authoritativePage,
                explicitPageNavNonce = if (isExplicitNavigation || !isSameFile) navSnapshot.sequenceToken else it.explicitPageNavNonce,
                activeReadingPosition = savedPosition,
                readingPositionRestoreNonce = if (!isSameFile || pageNumber != null) restoreNonce else it.readingPositionRestoreNonce,
                isRenderingPage = needsFallbackBitmap,
                renderedBitmap = if (isSameFile) it.renderedBitmap else null,
                selectionAiAction = if (isSameFile) it.selectionAiAction else null,
                selectionAiSelectedText = if (isSameFile) it.selectionAiSelectedText else "",
                selectionAiResult = if (isSameFile) it.selectionAiResult else "",
                isRunningSelectionAi = if (isSameFile) it.isRunningSelectionAi else false,
                selectionAiError = if (isSameFile) it.selectionAiError else null
            )
        }

        val pageEntity = withContext(Dispatchers.IO) {
            localDao.updateLastReadPage(pdfFileId, navSnapshot.authoritativePage)
            localDao.getPage(pdfFileId, navSnapshot.authoritativePage)
        }

        val bitmap = if (needsFallbackBitmap) {
            withContext(Dispatchers.IO) {
                MultiFormatDocumentExtractor.decodeSampledImageBitmap(File(file.localPath), maxDimensionPx = 1440)
            }
        } else {
            null
        }

        if (navStateController.isAsyncSyncStillValid(pdfFileId, navSnapshot.authoritativePage, navSnapshot.sequenceToken)) {
            _workspace.update {
                it.copy(
                    renderedBitmap = if (needsFallbackBitmap) bitmap else it.renderedBitmap,
                    isRenderingPage = false,
                    currentPageEntity = pageEntity
                )
            }
        } else if (needsFallbackBitmap) {
            _workspace.update { it.copy(isRenderingPage = false) }
        }

        // Persist last read file & page + reading progress asynchronously (throttled when same file, skipped for virtual unfiled bucket)
        val sid = file.subjectId
        val nowMs = System.currentTimeMillis()
        if (!isUnfiledSubject(sid) && (!isSameFile || nowMs - lastCloudProgressSyncMs >= 10_000L)) {
            lastCloudProgressSyncMs = nowMs
            val allFiles = withContext(Dispatchers.IO) { localDao.getPdfFiles(sid) }
            val currentSubject = currentSubjectsList().firstOrNull { it.id == sid }
            val updatedPct = computeSubjectProgress(allFiles, currentSubject?.progressPercent ?: 0)
            cloudRepo.updateSubjectProgress(
                subjectId = sid,
                lastFileName = file.displayName,
                lastPageRead = navSnapshot.authoritativePage,
                progressPercent = updatedPct
            )
        }
    }
}

/**
 * Explicit page navigation (Next/Prev buttons, sidebar, citation jump):
 * issues a monotonic [PdfNavigationStateController] sequence token so stale passive
 * scroll callbacks from before/during the scroll are strictly rejected.
 */
internal fun StudySession.goToPage(pageNumber: Int) {
    val currentFileId = _workspace.value.selectedPdfFileId ?: return
    val totalPages = subjectPdfFiles.value
        .firstOrNull { it.id == currentFileId }
        ?.pageCount
        ?.coerceAtLeast(1)
        ?: Int.MAX_VALUE
    val navSnapshot = navStateController.requestExplicitNavigation(
        documentId = currentFileId,
        targetPage = pageNumber,
        pageCount = totalPages,
        reason = com.example.domain.pdf.PdfNavigationReason.EXPLICIT_BUTTON
    )
    _workspace.update {
        it.copy(
            currentPageNumber = navSnapshot.authoritativePage,
            explicitPageNavNonce = navSnapshot.sequenceToken
        )
    }
    scheduleSettledPageSync(
        pdfFileId = currentFileId,
        pageNumber = navSnapshot.authoritativePage,
        debounceMs = 180L,
        expectedToken = navSnapshot.sequenceToken
    )
}

internal fun StudySession.onProgrammaticNavigationSettled(token: Long) {
    navStateController.confirmProgrammaticSettled(token)
}

internal fun StudySession.onLayoutResizeAnchorLock(isResizing: Boolean) {
    navStateController.setResizeInProgress(isResizing)
}

internal fun StudySession.onStylusWritingStateChanged(isWriting: Boolean) {
    navStateController.setStylusWritingActive(isWriting)
}

/**
 * Lightweight passive scroll synchronization when the user scrolls the continuous PDF viewer.
 * Guarded by [PdfNavigationStateController] so programmatic jumps, split-screen resizing,
 * and active stylus writing can NEVER be reverted by stale scroll callbacks.
 */
internal fun StudySession.onVisiblePageScrolled(pageNumber: Int) {
    val currentFileId = _workspace.value.selectedPdfFileId ?: return
    val acceptedPage = navStateController.onPassiveScrollCandidate(
        documentId = currentFileId,
        candidatePage = pageNumber
    ) ?: return
    if (_workspace.value.currentPageNumber == acceptedPage) return
    val currentToken = navStateController.sequenceToken
    _workspace.update { it.copy(currentPageNumber = acceptedPage) }
    scheduleSettledPageSync(
        pdfFileId = currentFileId,
        pageNumber = acceptedPage,
        debounceMs = 650L,
        expectedToken = currentToken
    )
}

private fun StudySession.scheduleSettledPageSync(
    pdfFileId: String,
    pageNumber: Int,
    debounceMs: Long,
    expectedToken: Long
) {
    scrollPageSettleJob?.cancel()
    scrollPageSettleJob = viewModelScope.launch {
        delay(debounceMs)
        if (!navStateController.isAsyncSyncStillValid(pdfFileId, pageNumber, expectedToken)) {
            return@launch
        }
        if (_workspace.value.selectedPdfFileId != pdfFileId) return@launch
        val file = withContext(Dispatchers.IO) { localDao.getPdfFileById(pdfFileId) } ?: return@launch
        val clamped = pageNumber.coerceIn(1, file.pageCount.coerceAtLeast(1))
        val pageEntity = withContext(Dispatchers.IO) {
            if (file.lastReadPage != clamped) {
                localDao.updateLastReadPage(pdfFileId, clamped)
            }
            localDao.getPage(pdfFileId, clamped)
        }
        if (navStateController.isAsyncSyncStillValid(pdfFileId, clamped, expectedToken) &&
            _workspace.value.selectedPdfFileId == pdfFileId &&
            _workspace.value.currentPageNumber == clamped
        ) {
            _workspace.update { it.copy(currentPageEntity = pageEntity) }
        }

        // Throttle Firestore subject progress writes to at most once every 12 seconds during reading (skip virtual unfiled bucket)
        val sid = file.subjectId
        val nowMs = System.currentTimeMillis()
        if (!isUnfiledSubject(sid) && nowMs - lastCloudProgressSyncMs >= 12_000L) {
            lastCloudProgressSyncMs = nowMs
            val allFiles = withContext(Dispatchers.IO) { localDao.getPdfFiles(sid) }
            val currentSubject = currentSubjectsList().firstOrNull { it.id == sid }
            val updatedPct = computeSubjectProgress(allFiles, currentSubject?.progressPercent ?: 0)
            cloudRepo.updateSubjectProgress(
                subjectId = sid,
                lastFileName = file.displayName,
                lastPageRead = clamped,
                progressPercent = updatedPct
            )
        }
    }
}

internal fun StudySession.jumpToCitation(fileName: String, pageNumber: Int) {
    navigateToSourceAnchor(
        PdfSourceAnchor(
            documentName = fileName,
            pageNumber = pageNumber
        )
    )
}

/**
 * Precision AI Source Anchor Navigation:
 * 1. Resolves the exact target PDF document prioritizing `documentId` first, then `documentName`.
 * 2. Saves the user's current reading position (`previousReadingPosition`) so they can return with one tap.
 * 3. Resolves exact line bounding boxes via `PdfSourceNavigator.resolveAnchorAgainstMaterial`
 *    (or falls back honestly to `PAGE_APPROXIMATE` without inventing coordinates).
 * 4. Opens/switches to the target PDF page and triggers `activeSourceHighlight` to center & highlight the region.
 */
internal fun StudySession.navigateToSourceAnchor(anchor: PdfSourceAnchor) {
    viewModelScope.launch {
        val subjectId = _workspace.value.activeSubjectId ?: return@launch
        val files = subjectPdfFiles.value.ifEmpty { localDao.getPdfFiles(subjectId) }
        if (files.isEmpty()) return@launch

        val pages = withContext(Dispatchers.IO) { localDao.getPagesForSubject(subjectId) }
        val chunks = withContext(Dispatchers.IO) { knowledge.chunks(subjectId) }
        val resolvedAnchor = withContext(Dispatchers.Default) {
            PdfSourceNavigator.resolveAnchorAgainstMaterial(
                anchor = anchor,
                files = files,
                pages = pages,
                chunks = chunks
            )
        }

        val matchedFile = PdfSourceNavigator.resolveDocument(
            documentId = resolvedAnchor.documentId,
            documentName = resolvedAnchor.documentName,
            files = files
        ) ?: files.firstOrNull() ?: return@launch

        val currentFileId = _workspace.value.selectedPdfFileId
        val currentFile = files.firstOrNull { it.id == currentFileId }
        val currentPage = _workspace.value.currentPageNumber

        val previousEntry = if (currentFile != null &&
            (currentFile.id != matchedFile.id || currentPage != resolvedAnchor.pageNumber)
        ) {
            PdfNavigationUndoEntry(
                documentId = currentFile.id,
                documentName = currentFile.displayName,
                pageNumber = currentPage,
                zoomScale = 1f,
                panOffsetX = 0f,
                panOffsetY = 0f
            )
        } else {
            _workspace.value.previousReadingPosition
        }

        val finalAnchor = resolvedAnchor.copy(
            documentId = matchedFile.id,
            documentName = matchedFile.displayName,
            pageNumber = resolvedAnchor.pageNumber.coerceIn(1, matchedFile.pageCount.coerceAtLeast(1))
        )

        _workspace.update {
            it.copy(
                selectedPdfFileId = matchedFile.id,
                currentPageNumber = finalAnchor.pageNumber,
                previousReadingPosition = previousEntry,
                activeSourceHighlight = ActiveSourceHighlight(
                    anchor = finalAnchor,
                    previousPosition = previousEntry
                )
            )
        }

        selectPdfFile(matchedFile.id, finalAnchor.pageNumber)
    }
}

internal fun StudySession.dismissSourceHighlight() {
    _workspace.update { it.copy(activeSourceHighlight = null) }
}

internal fun StudySession.returnToPreviousPdfPosition() {
    val prev = _workspace.value.previousReadingPosition ?: return
    _workspace.update {
        it.copy(
            previousReadingPosition = null,
            activeSourceHighlight = null
        )
    }
    selectPdfFile(prev.documentId, prev.pageNumber)
}

private fun StudySession.scheduleDebouncedAnnotationMutationNotice() {
    annotationSyncDebounceJob?.cancel()
    annotationSyncDebounceJob = viewModelScope.launch {
        delay(2_000L)
        onLocalDataMutated()
    }
}

internal fun StudySession.addPdfAnnotation(annotation: PdfPageAnnotation) {
    val repo = annotationRepository ?: return
    viewModelScope.launch(Dispatchers.IO) {
        repo.addAnnotation(annotation)
        scheduleDebouncedAnnotationMutationNotice()
    }
}

internal fun StudySession.deletePdfAnnotations(annotations: List<PdfPageAnnotation>) {
    val repo = annotationRepository ?: return
    val fileId = _workspace.value.selectedPdfFileId ?: annotations.firstOrNull()?.pdfFileId ?: return
    viewModelScope.launch(Dispatchers.IO) {
        repo.deleteAnnotations(fileId, annotations)
        scheduleDebouncedAnnotationMutationNotice()
    }
}

internal fun StudySession.replacePdfAnnotations(
    oldAnnotations: List<PdfPageAnnotation>,
    newAnnotations: List<PdfPageAnnotation>
) {
    val repo = annotationRepository ?: return
    val fileId = _workspace.value.selectedPdfFileId
        ?: oldAnnotations.firstOrNull()?.pdfFileId
        ?: newAnnotations.firstOrNull()?.pdfFileId
        ?: return
    viewModelScope.launch(Dispatchers.IO) {
        repo.replaceAnnotations(fileId, oldAnnotations, newAnnotations)
        scheduleDebouncedAnnotationMutationNotice()
    }
}

internal fun StudySession.refineRecognizedInk(old: List<PdfPageAnnotation>, updated: List<PdfPageAnnotation>) {
    val repo = annotationRepository ?: return
    if (old.firstOrNull()?.pdfFileId != _workspace.value.selectedPdfFileId) return
    viewModelScope.launch(Dispatchers.IO) {
        if (repo.refineUnchangedInk(old, updated)) scheduleDebouncedAnnotationMutationNotice()
    }
}

internal fun StudySession.clearPageAnnotations(pageNumber: Int) {
    val repo = annotationRepository ?: return
    val fileId = _workspace.value.selectedPdfFileId ?: return
    viewModelScope.launch(Dispatchers.IO) {
        repo.clearPageAnnotations(fileId, pageNumber)
        scheduleDebouncedAnnotationMutationNotice()
    }
}

internal fun StudySession.updatePenToolSettings(settings: PenToolSettings) {
    annotationRepository?.updateToolSettings(settings)
}

internal fun StudySession.undoPdfAnnotation() {
    val repo = annotationRepository ?: return
    val fileId = _workspace.value.selectedPdfFileId ?: return
    viewModelScope.launch {
        val path = localDao.getPdfFileById(fileId)?.localPath
        if (repo.undo(fileId) && localDao.getPdfFileById(fileId)?.localPath != path) {
            onLocalDataMutated()
            if (_workspace.value.selectedPdfFileId == fileId)
                selectPdfFile(fileId, _workspace.value.currentPageNumber, isExplicitNavigation = true)
        }
    }
}

internal fun StudySession.redoPdfAnnotation() {
    val repo = annotationRepository ?: return
    val fileId = _workspace.value.selectedPdfFileId ?: return
    viewModelScope.launch {
        val path = localDao.getPdfFileById(fileId)?.localPath
        if (repo.redo(fileId) && localDao.getPdfFileById(fileId)?.localPath != path) {
            onLocalDataMutated()
            if (_workspace.value.selectedPdfFileId == fileId)
                selectPdfFile(fileId, _workspace.value.currentPageNumber, isExplicitNavigation = true)
        }
    }
}

internal fun StudySession.updatePdfAnnotation(annotation: PdfPageAnnotation) {
    val repo = annotationRepository ?: return
    viewModelScope.launch(Dispatchers.IO) {
        repo.updateAnnotation(annotation, recordUndo = true)
        scheduleDebouncedAnnotationMutationNotice()
    }
}

// --- PER-DOCUMENT PERSISTENT READING POSITION ---
internal fun StudySession.onReadingViewportChanged(
    documentId: String,
    subjectId: String,
    pageNumber: Int,
    visiblePageNumber: Int,
    scrollOffsetPx: Int,
    scrollOffsetFraction: Float,
    horizontalOffsetPx: Int,
    zoomScale: Float,
    immediate: Boolean = false
) {
    if (documentId.isBlank() || _workspace.value.selectedPdfFileId != documentId) return
    val position = PdfReadingPositionEntity(
        documentId = documentId,
        subjectId = subjectId,
        pageNumber = pageNumber.coerceAtLeast(1),
        visiblePageNumber = visiblePageNumber.coerceAtLeast(1),
        scrollOffsetPx = scrollOffsetPx.coerceAtLeast(0),
        scrollOffsetFraction = scrollOffsetFraction.coerceIn(0f, 1f),
        horizontalOffsetPx = horizontalOffsetPx,
        zoomScale = com.example.core.PdfReadingZoom.clamp(zoomScale),
        lastOpenedAtMillis = System.currentTimeMillis()
    )
    if (immediate) {
        viewModelScope.launch {
            readingPositionRepository.savePositionNow(position)
        }
    } else {
        readingPositionRepository.scheduleDebouncedSave(position)
    }
}

internal fun StudySession.flushPendingReadingPositions() {
    readingPositionRepository.flushAllPendingAsync()
    refreshEcosystemWidgetsAndShortcuts()
}

internal fun StudySession.updateKnowledgeBasePosition(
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
) {
    if (subjectId.isBlank()) return
    val scopeKey = com.example.data.local.KnowledgeBasePositionEntity.buildScopeKey(subjectId, documentId)
    val entry = com.example.data.local.KnowledgeBasePositionEntity(
        scopeKey = scopeKey,
        subjectId = subjectId,
        documentId = documentId?.trim().orEmpty(),
        subTabKey = subTabKey,
        listPageNumber = listPageNumber.coerceAtLeast(1),
        firstVisibleItemIndex = firstVisibleItemIndex.coerceAtLeast(0),
        firstVisibleItemScrollOffset = firstVisibleItemScrollOffset.coerceAtLeast(0),
        lastOpenedTopicId = lastOpenedTopicId,
        lastOpenedExplanationId = lastOpenedExplanationId,
        zoomScale = zoomScale.coerceIn(1f, 15f),
        lastReadAtMillis = System.currentTimeMillis()
    )
    _kbPositionsByScope.update { it + (scopeKey to entry) }
}

internal fun StudySession.updateTopicReadingPosition(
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
) {
    val topicKey = com.example.data.local.TopicReadingPositionEntity.buildTopicKey(
        documentId = documentId,
        topicId = topicId,
        explanationId = explanationId
    )
    val entry = com.example.data.local.TopicReadingPositionEntity(
        topicKey = topicKey,
        subjectId = subjectId,
        documentId = documentId,
        topicId = topicId,
        explanationId = explanationId,
        firstVisibleItemIndex = firstVisibleItemIndex.coerceAtLeast(0),
        firstVisibleItemScrollOffset = firstVisibleItemScrollOffset.coerceAtLeast(0),
        scrollProgressFraction = scrollProgressFraction.coerceIn(0f, 1f),
        sectionId = sectionId,
        sectionTitle = sectionTitle,
        sectionIndex = sectionIndex.coerceAtLeast(0),
        zoomScale = zoomScale.coerceIn(1f, 15f),
        lastReadAtMillis = System.currentTimeMillis()
    )
    _topicPositionsByKey.update { it + (topicKey to entry) }
}

// --- CONTEXTUAL PDF SELECTION AI ACTIONS (IN-PLACE WITHOUT LEAVING READER) ---
internal fun StudySession.dismissSelectionAiPopup() {
    selectionAiJob?.cancel()
    _workspace.update {
        it.copy(
            selectionAiAction = null,
            selectionAiSelectedText = "",
            selectionAiResult = "",
            isRunningSelectionAi = false,
            selectionAiError = null
        )
    }
}

internal fun StudySession.runDocumentSelectionAiAction(
    action: PdfSelectionAiAction,
    selectedText: String,
    pageNumber: Int,
    surroundingPageText: String
) {
    val clean = selectedText.trim()
    if (clean.isEmpty()) return
    val fileId = _workspace.value.selectedPdfFileId ?: return
    val lang = preferences.value.language
    val model = preferences.value.selectedModel
    val docEntity = subjectPdfFiles.value.firstOrNull { it.id == fileId }
    val docName = docEntity?.displayName ?: "Document"

    selectionAiJob?.cancel()
    _workspace.update {
        it.copy(
            selectionAiAction = action,
            selectionAiSelectedText = clean,
            selectionAiPageNumber = pageNumber,
            selectionAiResult = "",
            isRunningSelectionAi = true,
            selectionAiError = null
        )
    }

    selectionAiJob = viewModelScope.launch {
        try {
            val pageCtx = surroundingPageText.ifBlank {
                withContext(Dispatchers.IO) {
                    localDao.getPage(fileId, pageNumber)?.extractedText.orEmpty()
                }
            }
            val result = aiService.quickDocumentSelectionAction(
                action = action,
                selectedText = clean,
                documentName = docName,
                pageNumber = pageNumber,
                surroundingPageContext = pageCtx,
                language = lang,
                userSelectedModel = model,
                auditContext = com.example.domain.ai.AiCallAuditContext(
                    documentId = fileId,
                    documentFingerprint = docEntity?.contentHash.orEmpty(),
                    stage = "PDF_SELECTION_${action.name}",
                    pageNumbersCsv = pageNumber.toString()
                )
            )
            _workspace.update {
                it.copy(
                    isRunningSelectionAi = false,
                    selectionAiResult = result.ifBlank {
                        if (lang == AppLanguage.AR) "لم يرجع الذكاء الاصطناعي نتيجة نصية." else "${com.example.core.uiLabel("No text response returned", lang)}."
                    },
                    selectionAiError = null
                )
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _workspace.update {
                it.copy(
                    isRunningSelectionAi = false,
                    selectionAiError = formatDetailedError(
                        e = e,
                        fallbackAr = "تعذر تنفيذ طلب الذكاء الاصطناعي للنص المحدد.",
                        fallbackEn = "Could not complete AI action for the selected text."
                    )
                )
            }
        }
    }
}

internal fun StudySession.saveExtractedSelectionNote(
    documentName: String,
    pageNumber: Int,
    extractedText: String
) {
    val clean = extractedText.trim()
    val fileId = _workspace.value.selectedPdfFileId ?: return
    if (clean.isEmpty()) return
    val lang = preferences.value.language
    val noteTitle = if (lang == AppLanguage.AR) {
        "مقتطف • $documentName (ص $pageNumber)"
    } else {
        "${com.example.core.uiLabel("Excerpt", lang)} • $documentName (p.$pageNumber)"
    }
    addDocumentMemoryNote(
        title = noteTitle,
        content = clean,
        pageHint = pageNumber,
        pdfFileId = fileId
    )
    _workspace.update {
        it.copy(
            statusBannerMessage = if (lang == AppLanguage.AR) {
                "تم حفظ المقتطف في ملاحظات المستند (ص $pageNumber)."
            } else {
                "${com.example.core.uiLabel("Saved excerpt to document notes (p", lang)}.$pageNumber)."
            }
        )
    }
}

// --- CUSTOM PEN PRESETS & FAVORITE COLORS ---
internal fun StudySession.saveCustomPenPreset(preset: CustomPenPreset) {
    viewModelScope.launch {
        val current = preferences.value.customPenPresets.toMutableList()
        val idx = current.indexOfFirst { it.id == preset.id }
        if (idx >= 0) current[idx] = preset else current.add(0, preset)
        prefsRepo.setCustomPenPresets(current.take(12))
    }
}

internal fun StudySession.deleteCustomPenPreset(presetId: String) {
    viewModelScope.launch {
        val updated = preferences.value.customPenPresets.filterNot { it.id == presetId }
        prefsRepo.setCustomPenPresets(updated)
    }
}

internal fun StudySession.toggleFavoritePenColor(colorArgb: Long) {
    viewModelScope.launch {
        val current = preferences.value.favoritePenColors.toMutableList()
        if (colorArgb in current) {
            if (current.size > 2) current.remove(colorArgb)
        } else {
            current.add(0, colorArgb)
        }
        prefsRepo.setFavoritePenColors(current.take(12))
    }
}

internal fun StudySession.setPdfPenFloatingCorner(corner: com.example.domain.pdf.PdfFloatingCorner) {
    viewModelScope.launch {
        prefsRepo.setPdfPenFloatingCorner(corner)
    }
}

internal fun StudySession.setPdfUndoRedoFloatingCorner(corner: com.example.domain.pdf.PdfFloatingCorner) {
    viewModelScope.launch {
        prefsRepo.setPdfUndoRedoFloatingCorner(corner)
    }
}

// --- 4-TIER AI MEMORY & CUSTOM INSTRUCTIONS ---
internal fun StudySession.updateGlobalAiMemory(config: GlobalAiMemoryConfig) {
    viewModelScope.launch {
        prefsRepo.setGlobalAiMemory(config)
    }
}

internal fun StudySession.observeDocumentAiMemory(pdfFileId: String): Flow<DocumentAiMemory?> =
    cloudRepo.observeDocumentAiMemory(pdfFileId).distinctUntilChanged()

internal fun StudySession.updateDocumentAiMemory(
    instructions: String,
    isEnabled: Boolean,
    pdfFileId: String = _workspace.value.selectedPdfFileId.orEmpty(),
    subjectIdOverride: String? = null
) {
    val subjectId = subjectIdOverride?.takeIf { it.isNotBlank() }
        ?: _workspace.value.activeSubjectId
        ?: return
    if (pdfFileId.isBlank()) return
    viewModelScope.launch {
        val existing = cloudRepo.getDocumentAiMemory(pdfFileId)
        val updated = DocumentAiMemory(
            pdfFileId = pdfFileId,
            subjectId = subjectId,
            documentInstructions = instructions.trim().take(4000),
            customNotes = existing?.customNotes.orEmpty(),
            isEnabled = isEnabled,
            updatedAtMillis = System.currentTimeMillis()
        )
        cloudRepo.saveDocumentAiMemory(updated)
    }
}

internal fun StudySession.addDocumentMemoryNote(
    title: String,
    content: String,
    pageHint: Int? = null,
    pdfFileId: String = _workspace.value.selectedPdfFileId.orEmpty(),
    subjectIdOverride: String? = null
) {
    val subjectId = subjectIdOverride?.takeIf { it.isNotBlank() }
        ?: _workspace.value.activeSubjectId
        ?: return
    val cleanContent = content.trim()
    if (pdfFileId.isBlank() || cleanContent.isBlank()) return
    viewModelScope.launch {
        val existing = cloudRepo.getDocumentAiMemory(pdfFileId)
        val newNote = CustomMemoryNote(
            title = title.trim().ifBlank { "ملاحظة" }.take(120),
            content = cleanContent.take(1000),
            pageHint = pageHint
        )
        val updated = DocumentAiMemory(
            pdfFileId = pdfFileId,
            subjectId = subjectId,
            documentInstructions = existing?.documentInstructions.orEmpty(),
            customNotes = listOf(newNote) + existing?.customNotes.orEmpty().take(24),
            isEnabled = existing?.isEnabled ?: true,
            updatedAtMillis = System.currentTimeMillis()
        )
        cloudRepo.saveDocumentAiMemory(updated)
    }
}

internal fun StudySession.deleteDocumentMemoryNote(
    noteId: String,
    pdfFileId: String = _workspace.value.selectedPdfFileId.orEmpty(),
    subjectIdOverride: String? = null
) {
    val subjectId = subjectIdOverride?.takeIf { it.isNotBlank() }
        ?: _workspace.value.activeSubjectId
        ?: return
    if (pdfFileId.isBlank() || noteId.isBlank()) return
    viewModelScope.launch {
        val existing = cloudRepo.getDocumentAiMemory(pdfFileId) ?: return@launch
        val updated = existing.copy(
            subjectId = subjectId,
            customNotes = existing.customNotes.filterNot { it.id == noteId },
            updatedAtMillis = System.currentTimeMillis()
        )
        cloudRepo.saveDocumentAiMemory(updated)
    }
}

internal fun StudySession.exportCurrentAnnotatedPdf(onExportedFileReady: (File) -> Unit = {}) {
    val repo = annotationRepository ?: return
    val fileId = _workspace.value.selectedPdfFileId ?: return
    val fileEntity = subjectPdfFiles.value.firstOrNull { it.id == fileId } ?: return
    val sourceFile = File(fileEntity.localPath)
    val lang = preferences.value.language

    viewModelScope.launch {
        _workspace.update { it.copy(isExportingAnnotatedPdf = true, statusBannerMessage = null) }
        val result = repo.exportAnnotatedPdf(
            sourcePdfFile = sourceFile,
            pdfFileId = fileEntity.id,
            originalFileName = fileEntity.displayName
        )
        result.onSuccess { exportedFile ->
            _workspace.update {
                it.copy(
                    isExportingAnnotatedPdf = false,
                    statusBannerMessage = null
                )
            }
            onExportedFileReady(exportedFile)
        }.onFailure { err ->
            _workspace.update {
                it.copy(
                    isExportingAnnotatedPdf = false,
                    statusBannerMessage = if (lang == AppLanguage.AR) {
                        "تعذّر تصدير ملف PDF مع الشروح: ${err.localizedMessage.orEmpty()}"
                    } else {
                        "${com.example.core.uiLabel("Could not export annotated PDF", lang)}: ${err.localizedMessage.orEmpty()}"
                    }
                )
            }
        }
    }
}

internal fun StudySession.setScopeFileId(fileId: String?) {
    if (fileId != null) {
        if (subjectPdfFiles.value.none { it.id == fileId }) return
        // Commit the scope and reader together after restoring this document's position.
        selectPdfFile(fileId, selectAsScope = true)
        return
    }
    _workspace.update { state ->
        val isUnfiled = isUnfiledSubject(state.activeSubjectId.orEmpty())
        val effectiveFileId = if (isUnfiled) (fileId ?: state.selectedPdfFileId) else fileId
        state.copy(
            scopeFileId = effectiveFileId,
            isExplicitAllFilesScope = !isUnfiled && (effectiveFileId == null),
            selectedStudyTopicIds = emptySet(),
            wholeStudyPartialResumeAvailable = false
        )
    }
}

internal fun StudySession.toggleStudyTopicSelection(topicId: String) {
    if (topicId.isBlank()) return
    _workspace.update { state ->
        val next = if (topicId in state.selectedStudyTopicIds) {
            state.selectedStudyTopicIds - topicId
        } else {
            state.selectedStudyTopicIds + topicId
        }
        state.copy(
            selectedStudyTopicIds = next,
            wholeStudyPartialResumeAvailable = false
        )
    }
}

internal fun StudySession.clearStudyTopicSelection() {
    _workspace.update {
        it.copy(
            selectedStudyTopicIds = emptySet(),
            wholeStudyPartialResumeAvailable = false
        )
    }
}

internal fun StudySession.setSelectedSnippet(snippet: String) {
    _workspace.update { it.copy(selectedSnippet = snippet.trim()) }
}
