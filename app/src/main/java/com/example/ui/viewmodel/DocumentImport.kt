package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import com.example.core.AppLanguage
import com.example.data.local.PdfFileEntity
import com.example.data.local.PdfPageEntity
import com.example.domain.ai.ContentHashUtil
import com.example.domain.ai.SubjectMemoryData
import com.example.domain.ai.SubjectMemoryEngine
import com.example.domain.intelligence.DocumentVersionTransition
import com.example.domain.pdf.DocumentFormat
import com.example.domain.pdf.DuplicateFileDetector
import com.example.domain.pdf.DuplicateResolutionChoice
import com.example.domain.pdf.IngestionSummary
import com.example.domain.pdf.NotebookPaperColor
import com.example.domain.pdf.NotebookPaperTemplate
import com.example.domain.pdf.NotebookPdfGenerator
import com.example.domain.pdf.PreparedImportFile
import java.io.File
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal suspend fun StudySession.ensureTargetSubjectId(preferredSubjectId: String?): String {
    if (preferredSubjectId == com.example.data.local.UNFILED_SUBJECT_ID) {
        return com.example.data.local.UNFILED_SUBJECT_ID
    }
    val existingSubjects = currentSubjectsList()
    if (!preferredSubjectId.isNullOrBlank() && existingSubjects.any { it.id == preferredSubjectId }) {
        return preferredSubjectId
    }
    val active = _workspace.value.activeSubjectId
    if (active == com.example.data.local.UNFILED_SUBJECT_ID) {
        return com.example.data.local.UNFILED_SUBJECT_ID
    }
    if (!active.isNullOrBlank() && existingSubjects.any { it.id == active }) {
        return active
    }
    return com.example.data.local.UNFILED_SUBJECT_ID
}

private suspend fun StudySession.registerGeneratedPdfDocument(
    subjectId: String,
    fileId: String,
    targetFile: File,
    displayName: String,
    pageCount: Int,
    documentKind: String,
    openImmediately: Boolean
) {
    val existingFiles = localDao.getPdfFiles(subjectId)
    val nextOrder = (existingFiles.maxOfOrNull { it.sortOrder } ?: -1) + 1
    val normalizedName = if (displayName.lowercase().endsWith(".pdf")) displayName else "$displayName.pdf"
    val fileHash = ContentHashUtil.sha256File(targetFile)

    val entity = PdfFileEntity(
        id = fileId,
        subjectId = subjectId,
        displayName = normalizedName,
        localPath = targetFile.absolutePath,
        pageCount = pageCount.coerceAtLeast(1),
        fileSizeBytes = targetFile.length(),
        sortOrder = nextOrder,
        lastReadPage = 1,
        status = "READY",
        docFormat = DocumentFormat.PDF.name,
        contentHash = fileHash,
        isTrashed = false,
        trashedAtMillis = 0L,
        documentKind = documentKind
    )
    localDao.upsertPdfFile(entity)

    val pages = (1..pageCount.coerceAtLeast(1)).map { p ->
        PdfPageEntity(
            subjectId = subjectId,
            pdfFileId = fileId,
            fileName = normalizedName,
            pageNumber = p,
            extractedText = "",
            headings = displayName,
            hasDiagramOrImage = documentKind == "IMAGE" || documentKind == "WHITEBOARD",
            ocrProcessed = false,
            pageHash = "$fileHash:$p"
        )
    }
    localDao.insertPages(pages)

    val updatedFiles = localDao.getPdfFiles(subjectId)
    if (subjectId != com.example.data.local.UNFILED_SUBJECT_ID) {
        cloudRepo.updateSubjectProgress(
            subjectId = subjectId,
            fileCount = updatedFiles.size,
            totalPages = updatedFiles.sumOf { it.pageCount }
        )
        val subjectObj = currentSubjectsList().firstOrNull { it.id == subjectId }
        if (subjectObj != null) {
            val lang = preferences.value.language
            val detail = if (lang == AppLanguage.AR) "إنشاء مستند جديد: $displayName" else "${com.example.core.uiLabel("Created new document", lang)}: $displayName"
            cloudRepo.recordActivity(subjectId, subjectObj.title, "UPLOAD", detail)
        }
    }

    if (openImmediately) {
        if (_workspace.value.activeSubjectId == subjectId) {
            selectPdfFile(fileId, 1, isExplicitNavigation = true)
        } else {
            openSubject(subjectId, initialPdfFileId = fileId)
        }
    }
}

internal fun StudySession.createQuickNote(
    subjectId: String? = null,
    openImmediately: Boolean = true
) {
    viewModelScope.launch {
        runCatching {
            val targetSubjectId = ensureTargetSubjectId(subjectId)
            val lang = preferences.value.language
            val stamp = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US).format(java.util.Date())
            val title = if (lang == AppLanguage.AR) "ملاحظة سريعة $stamp" else "${com.example.core.uiLabel("QuickNote", lang)} $stamp"
            val (fileId, targetFile) = storageManager.allocateGeneratedPdfFile("qnote")
            val pages = NotebookPdfGenerator.createQuickNotePdf(
                targetFile = targetFile,
                template = NotebookPaperTemplate.DOTTED,
                paperColor = NotebookPaperColor.WHITE
            )
            registerGeneratedPdfDocument(
                subjectId = targetSubjectId,
                fileId = fileId,
                targetFile = targetFile,
                displayName = title,
                pageCount = pages,
                documentKind = "QUICK_NOTE",
                openImmediately = openImmediately
            )
        }.onFailure { err ->
            _workspace.update { it.copy(statusBannerMessage = err.localizedMessage) }
        }
    }
}

internal fun StudySession.createWhiteboard(
    subjectId: String? = null,
    title: String = "",
    template: NotebookPaperTemplate = NotebookPaperTemplate.DOTTED,
    paperColor: NotebookPaperColor = NotebookPaperColor.WHITE,
    openImmediately: Boolean = true
) {
    viewModelScope.launch {
        runCatching {
            val targetSubjectId = ensureTargetSubjectId(subjectId)
            val lang = preferences.value.language
            val stamp = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US).format(java.util.Date())
            val resolvedTitle = title.trim().ifBlank {
                if (lang == AppLanguage.AR) "سبورة جديدة $stamp" else "${com.example.core.uiLabel("Whiteboard", lang)} $stamp"
            }
            val (fileId, targetFile) = storageManager.allocateGeneratedPdfFile("wboard")
            val pages = NotebookPdfGenerator.createWhiteboardPdf(
                targetFile = targetFile,
                template = template,
                paperColor = paperColor,
                pageCount = 1
            )
            registerGeneratedPdfDocument(
                subjectId = targetSubjectId,
                fileId = fileId,
                targetFile = targetFile,
                displayName = resolvedTitle,
                pageCount = pages,
                documentKind = "WHITEBOARD",
                openImmediately = openImmediately
            )
        }.onFailure { err ->
            _workspace.update { it.copy(statusBannerMessage = err.localizedMessage) }
        }
    }
}

internal fun StudySession.createNotebook(
    subjectId: String? = null,
    title: String,
    template: NotebookPaperTemplate = NotebookPaperTemplate.RULED,
    paperColor: NotebookPaperColor = NotebookPaperColor.WHITE,
    pageCount: Int = 5,
    openImmediately: Boolean = true
) {
    viewModelScope.launch {
        runCatching {
            val targetSubjectId = ensureTargetSubjectId(subjectId)
            val lang = preferences.value.language
            val stamp = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US).format(java.util.Date())
            val resolvedTitle = title.trim().ifBlank {
                if (lang == AppLanguage.AR) "دفتر جديد $stamp" else "${com.example.core.uiLabel("Notebook", lang)} $stamp"
            }
            val (fileId, targetFile) = storageManager.allocateGeneratedPdfFile("nbk")
            val pages = NotebookPdfGenerator.createNotebookPdf(
                targetFile = targetFile,
                template = template,
                paperColor = paperColor,
                pageCount = pageCount
            )
            registerGeneratedPdfDocument(
                subjectId = targetSubjectId,
                fileId = fileId,
                targetFile = targetFile,
                displayName = resolvedTitle,
                pageCount = pages,
                documentKind = "NOTEBOOK",
                openImmediately = openImmediately
            )
        }.onFailure { err ->
            _workspace.update { it.copy(statusBannerMessage = err.localizedMessage) }
        }
    }
}

internal fun StudySession.importImagesAsPdf(
    context: Context,
    subjectId: String? = null,
    uris: List<Uri>,
    openImmediately: Boolean = true
) {
    if (uris.isEmpty()) return
    viewModelScope.launch {
        runCatching {
            val targetSubjectId = ensureTargetSubjectId(subjectId)
            val lang = preferences.value.language
            val stamp = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US).format(java.util.Date())
            val title = if (lang == AppLanguage.AR) {
                if (uris.size == 1) "صورة دراسية $stamp" else "صور مجمّعة (${uris.size}) $stamp"
            } else {
                if (uris.size == 1) "Study Image $stamp" else "Images (${uris.size}) $stamp"
            }
            val (fileId, targetFile) = storageManager.allocateGeneratedPdfFile("imgpdf")
            val written = NotebookPdfGenerator.createPdfFromImageUris(
                context = context.applicationContext,
                uris = uris,
                targetFile = targetFile
            )
            if (written <= 0) {
                storageManager.deleteLocalPdf(targetFile.absolutePath)
                throw IllegalStateException(
                    if (lang == AppLanguage.AR) "تعذّر قراءة الصور المختارة." else "${com.example.core.uiLabel("Could not decode selected images", lang)}."
                )
            }
            registerGeneratedPdfDocument(
                subjectId = targetSubjectId,
                fileId = fileId,
                targetFile = targetFile,
                displayName = title,
                pageCount = written,
                documentKind = "IMAGE",
                openImmediately = openImmediately
            )
        }.onFailure { err ->
            _workspace.update { it.copy(statusBannerMessage = err.localizedMessage) }
        }
    }
}

// --- PDF FILE MANAGEMENT ---
internal suspend fun StudySession.inspectUrisForImport(
    context: Context,
    uris: List<Uri>
): List<PreparedImportFile> {
    val activeFiles = localDao.getAllActivePdfFilesSnapshot()
    return DuplicateFileDetector.inspectImportUris(
        context = context.applicationContext,
        uris = uris,
        allActiveFiles = activeFiles
    )
}

internal fun StudySession.executePreparedImports(
    targetSubjectId: String,
    items: List<PreparedImportFile>
) {
    val actionable = items.filter { it.choice != DuplicateResolutionChoice.SKIP }
    if (actionable.isEmpty()) return

    viewModelScope.launch {
        val resolvedSubjectId = ensureTargetSubjectId(targetSubjectId)
        val reqKey = "ingest:$resolvedSubjectId"
        if (!requestCoordinator.tryAcquire(reqKey)) return@launch
        try {
            // 1. Process explicit overwrites first (replacing exact target document ID)
            val overwrites = actionable.filter {
                it.choice == DuplicateResolutionChoice.OVERWRITE_EXISTING && it.existingDuplicate != null
            }
            for (item in overwrites) {
                val dup = item.existingDuplicate ?: continue
                if (dup.subjectId != resolvedSubjectId) {
                    val targetFiles = localDao.getPdfFiles(resolvedSubjectId)
                    val nextOrder = (targetFiles.maxOfOrNull { it.sortOrder } ?: -1) + 1
                    localDao.movePdfFileToSubject(dup.id, resolvedSubjectId, nextOrder)
                    localDao.movePdfPagesToSubject(dup.id, resolvedSubjectId)
                    localDao.movePdfChunksToSubject(dup.id, resolvedSubjectId)
                    localDao.movePdfAnnotationsToSubject(dup.id, resolvedSubjectId)
                    localDao.movePdfReadingPositionToSubject(dup.id, resolvedSubjectId)
                    if (dup.subjectId != com.example.data.local.UNFILED_SUBJECT_ID && dup.subjectId.isNotBlank()) {
                        runCatching { cloudRepo.invalidateSubjectAnalysisCache(dup.subjectId) }
                        val remaining = localDao.getPdfFiles(dup.subjectId)
                        runCatching {
                            cloudRepo.updateSubjectProgress(
                                subjectId = dup.subjectId,
                                fileCount = remaining.size,
                                totalPages = remaining.sumOf { it.pageCount }
                            )
                        }
                    }
                }
                runIngestIntoSubjectLocked(
                    subjectId = resolvedSubjectId,
                    uris = listOf(item.uri),
                    replaceFileId = dup.id,
                    allowDuplicateCopy = true,
                    overrideDisplayNamesByUri = emptyMap()
                )
            }

            // 2. Process fresh files + numbered copies (`Lecture (2).pdf`, etc.)
            val remainingItems = actionable.filterNot {
                it.choice == DuplicateResolutionChoice.OVERWRITE_EXISTING && it.existingDuplicate != null
            }
            if (remainingItems.isNotEmpty()) {
                val overrideNames = remainingItems
                    .filter { it.choice == DuplicateResolutionChoice.KEEP_BOTH_NUMBERED && it.existingDuplicate != null }
                    .associate { it.uri.toString() to it.suggestedNumberedName }
                runIngestIntoSubjectLocked(
                    subjectId = resolvedSubjectId,
                    uris = remainingItems.map { it.uri },
                    replaceFileId = null,
                    allowDuplicateCopy = true,
                    overrideDisplayNamesByUri = overrideNames
                )
            }
        } finally {
            requestCoordinator.release(reqKey)
            _workspace.update { it.copy(ingestionProgress = null) }
        }
    }
}

internal fun StudySession.ingestPdfsForSubject(
    subjectId: String,
    uris: List<Uri>,
    replaceFileId: String? = null,
    allowDuplicateCopy: Boolean = false,
    overrideDisplayNamesByUri: Map<String, String> = emptyMap()
) {
    if (uris.isEmpty()) return
    val reqKey = "ingest:$subjectId"
    if (!requestCoordinator.tryAcquire(reqKey)) return
    pdfIngestionJob = viewModelScope.launch {
        try {
            runIngestIntoSubjectLocked(
                subjectId = subjectId,
                uris = uris,
                replaceFileId = replaceFileId,
                allowDuplicateCopy = allowDuplicateCopy,
                overrideDisplayNamesByUri = overrideDisplayNamesByUri
            )
        } finally {
            requestCoordinator.release(reqKey)
            _workspace.update { it.copy(ingestionProgress = null) }
        }
    }
}

private suspend fun StudySession.runIngestIntoSubjectLocked(
    subjectId: String,
    uris: List<Uri>,
    replaceFileId: String?,
    allowDuplicateCopy: Boolean,
    overrideDisplayNamesByUri: Map<String, String>
) {
    val lang = preferences.value.language
    val selectedModel = preferences.value.selectedModel
    val online = networkMonitor.isCurrentlyOnline()
    val previousFileBeforeReplace = replaceFileId
        ?.takeIf { it.isNotBlank() }
        ?.let { localDao.getPdfFileById(it) }
    val summary: IngestionSummary = ingestionEngine.ingestPdfs(
        subjectId = subjectId,
        uris = uris,
        isOnline = online,
        language = lang,
        selectedModel = selectedModel,
        replaceFileId = replaceFileId,
        allowDuplicateCopy = allowDuplicateCopy,
        overrideDisplayNamesByUri = overrideDisplayNamesByUri,
        onProgress = { progress ->
            _workspace.update { it.copy(ingestionProgress = progress) }
        }
    )

    val allFiles = localDao.getPdfFiles(subjectId)
    val allPages = localDao.getPagesForSubject(subjectId)
    if (summary.succeededCount > 0) {
        if (previousFileBeforeReplace != null && !replaceFileId.isNullOrBlank()) {
            val updatedFile = allFiles.firstOrNull { it.id == replaceFileId }
                ?: localDao.getPdfFileById(replaceFileId)
            if (updatedFile != null) {
                val transition = DocumentVersionTransition(
                    documentId = replaceFileId,
                    subjectId = subjectId,
                    previousFingerprint = previousFileBeforeReplace.contentHash,
                    newFingerprint = updatedFile.contentHash,
                    previousFileName = previousFileBeforeReplace.displayName,
                    newFileName = updatedFile.displayName
                )
                val lifecycle = knowledgeLifecycleManager
                if (lifecycle != null) {
                    lifecycle.purgeStaleDerivedKnowledgeAfterReplacement(transition)
                } else if (transition.contentChanged) {
                    cloudRepo.deleteChunkEmbeddingsForDocument(replaceFileId)
                    cloudRepo.deleteDocumentAiMemory(replaceFileId)
                    docIntelligenceDao?.deleteDocumentIntelligenceAtomically(replaceFileId)
                }
            }
        }
        cloudRepo.invalidateSubjectAnalysisCache(subjectId)
        if (!isUnfiledSubject(subjectId)) {
            val updatedHash = ContentHashUtil.computeMaterialHash(allFiles, allPages, scopeFileId = null)
            val existingMemory = SubjectMemoryData.fromEntity(cloudRepo.getSubjectMemory(subjectId))
            val refreshedMemory = SubjectMemoryEngine.mergeFromModeResult(
                existing = existingMemory,
                subjectId = subjectId,
                materialHash = updatedHash,
                modeKey = "INGESTION",
                resultContent = "",
                pages = allPages
            )
            cloudRepo.saveSubjectMemory(refreshedMemory.toEntity())
        }
    }

    val totalPages = allFiles.sumOf { it.pageCount }
    val currentSubject = currentSubjectsList().firstOrNull { it.id == subjectId }
    if (subjectId != com.example.data.local.UNFILED_SUBJECT_ID) {
        val progressPct = computeSubjectProgress(
            files = allFiles,
            existingPct = currentSubject?.progressPercent ?: 0
        )
        cloudRepo.updateSubjectProgress(
            subjectId = subjectId,
            fileCount = allFiles.size,
            totalPages = totalPages,
            progressPercent = progressPct
        )
        if (summary.succeededCount > 0 && currentSubject != null) {
            val detail = if (lang == AppLanguage.AR) {
                "تم رفع ومعالجة ${summary.succeededCount} ملف دراسي (${summary.totalPagesAdded} صفحة)"
            } else {
                "${com.example.core.uiLabel("Uploaded & indexed", lang)} ${summary.succeededCount} ${com.example.core.uiLabel("study file(s", lang)}) (${summary.totalPagesAdded} ${com.example.core.uiLabel("pages", lang)})"
            }
            cloudRepo.recordActivity(subjectId, currentSubject.title, "UPLOAD", detail)
        }
    }
    if (summary.succeededCount > 0) {
        onLocalDataMutated()
    }

    var uploadedTargetId: String? = null
    if (_workspace.value.activeSubjectId == subjectId) {
        val targetFile = if (replaceFileId != null) {
            allFiles.firstOrNull { it.id == replaceFileId }
        } else {
            allFiles.lastOrNull()
        }
        if (targetFile != null) {
            uploadedTargetId = targetFile.id
            selectPdfFile(targetFile.id, 1)
        }
    }

    val failNotice = if (summary.failedFiles.isNotEmpty()) {
        summary.failedFiles.joinToString("\n") { (name, reason) ->
            val readable = when {
                reason.contains("PASSWORD_PROTECTED") ->
                    if (lang == AppLanguage.AR) "محمي بكلمة مرور" else com.example.core.uiLabel("Password-protected", lang)
                else ->
                    if (lang == AppLanguage.AR) "ملف تالف أو غير صالح" else com.example.core.uiLabel("Corrupted or unreadable", lang)
            }
            "$name: $readable"
        }
    } else null

    val ocrNotice = summary.ocrFailure?.let { err ->
        formatDetailedError(
            err,
            fallbackAr = "تم استيراد الملف بنجاح، لكن تعذّر تشغيل OCR التلقائي للصفحات المصوّرة.",
            fallbackEn = "File imported, but automatic Vision OCR could not process scanned pages."
        )
    }
    val combinedNotice = listOfNotNull(failNotice, ocrNotice)
        .filter { it.isNotBlank() }
        .joinToString("\n\n")
        .ifBlank { null }

    refreshExtractionReport(subjectId)
    if (summary.succeededCount > 0) {
        refreshDocumentIntelligenceStructure(subjectId, forceRebuild = true)
    }
    _workspace.update {
        it.copy(
            ingestionProgress = null,
            statusBannerMessage = combinedNotice
        )
    }
    if (summary.succeededCount > 0) {
        val autoTargetFile = if (replaceFileId != null) {
            allFiles.firstOrNull { it.id == replaceFileId }
        } else {
            allFiles.lastOrNull()
        }
        if (autoTargetFile != null) {
            val bgCtx = appContext
            if (!online) {
                docIntelligenceDao?.upsertProcessingJob(
                    com.example.data.local.DocumentProcessingJobEntity(
                        documentId = autoTargetFile.id,
                        subjectId = subjectId,
                        documentName = autoTargetFile.displayName,
                        documentFingerprint = autoTargetFile.contentHash,
                        currentStage = com.example.data.local.PageProcessingStage.REGISTERED,
                        status = "PENDING",
                        totalPages = autoTargetFile.pageCount.coerceAtLeast(1),
                        completedPages = 0
                    )
                )
            }
            if (bgCtx != null) {
                val payload = org.json.JSONObject().apply {
                    put("languageCode", lang.code)
                    put("modelId", selectedModel.modelId)
                    put("forceRebuild", replaceFileId != null)
                }
                com.example.domain.background.BackgroundTaskCoordinator.enqueueOrAttachTask(
                    context = bgCtx,
                    request = com.example.domain.background.BackgroundTaskRequest(
                        ownerUserId = backgroundOwnerUserId,
                        taskType = com.example.data.local.BackgroundTaskType.KNOWLEDGE_MAP_INDEX,
                        subjectId = subjectId,
                        documentId = autoTargetFile.id,
                        documentName = autoTargetFile.displayName,
                        scopeKey = if (replaceFileId != null) "rebuild" else "resume",
                        titleAr = "تحليل وفهرسة: ${autoTargetFile.displayName}",
                        titleEn = "Analyze & index: ${autoTargetFile.displayName}",
                        initialStageAr = if (online) {
                            "جارٍ بدء التحليل والفهرسة تلقائياً في الخلفية..."
                        } else {
                            "قيد الانتظار — سيبدأ التحليل تلقائياً عند توفر الاتصال..."
                        },
                        initialStageEn = if (online) {
                            "Starting automatic analysis & indexing in background..."
                        } else {
                            "Waiting — analysis will start automatically when online..."
                        },
                        payloadJson = payload.toString(),
                        totalItems = autoTargetFile.pageCount.coerceAtLeast(1),
                        requiresNetwork = true
                    ),
                    language = lang
                )
            } else if (online && _workspace.value.activeSubjectId == subjectId) {
                buildOrResumeDocumentKnowledgeMap(
                    pdfFileId = uploadedTargetId ?: autoTargetFile.id,
                    forceRebuild = replaceFileId != null
                )
            }
        }
    }
}
