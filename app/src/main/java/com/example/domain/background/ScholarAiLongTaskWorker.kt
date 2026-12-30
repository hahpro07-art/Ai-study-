package com.example.domain.background

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.core.AppLanguage
import com.example.core.StudyErrorFormatter
import com.example.data.ai.ExamDifficulty
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.PdfPageSnapshot
import com.example.data.local.AiAnalysisCacheEntity
import com.example.data.local.BackgroundTaskEntity
import com.example.data.local.BackgroundTaskStatus
import com.example.data.local.BackgroundTaskType
import com.example.data.local.PdfFileEntity
import com.example.domain.ai.AiCallAuditContext
import com.example.domain.ai.ContentHashUtil
import com.example.domain.exam.BatchedInteractiveExamEngine
import com.example.domain.exam.ExamDifficultyPreset
import com.example.domain.exam.ExamGenerationStatus
import com.example.domain.exam.ExamSourceValidationResult
import com.example.domain.exam.ExamQuestionMapper
import com.example.domain.intelligence.DocumentProcessingCoordinator
import com.example.domain.intelligence.DocumentStructureExtractor
import com.example.domain.intelligence.DocumentStudyCoverageLedger
import com.example.domain.intelligence.DocumentStudyScope
import com.example.domain.intelligence.WholeDocumentStudyEngine
import com.example.data.remote.StudyMode
import com.example.domain.pdf.DocumentFormat
import com.example.domain.pdf.MultiFormatDocumentExtractor
import com.example.domain.rag.RagRetriever
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicLong

private const val WORKER_TAG = "ScholarAiLongTaskWorker"

/**
 * Persistent foreground-capable WorkManager worker executing all long-running ScholarAI tasks:
 * - [BackgroundTaskType.KNOWLEDGE_MAP_INDEX]
 * - [BackgroundTaskType.INCREMENTAL_KB_PAGES]
 * - [BackgroundTaskType.DOCUMENT_OCR]
 * - [BackgroundTaskType.DEEP_TOPIC_TEACHING]
 * - [BackgroundTaskType.COMPLETE_PAGE_EXPLANATION]
 * - [BackgroundTaskType.STUDY_MODE_GENERATION]
 *
 * Guarantees:
 * - Continues cleanly when the user leaves ScholarAI (Home, app switcher, screen lock, Activity destroyed).
 * - Uses the exact same full-quality domain engines with zero quality reduction.
 * - Persists checkpoints incrementally to Room so cancellation, network drops, or OS kills resume cleanly.
 */
class ScholarAiLongTaskWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    private val lastProgressEmitMs = AtomicLong(0L)

    override suspend fun doWork(): Result {
        com.example.core.configureAppCheck(applicationContext, null)
        val taskId = inputData.getString(BackgroundTaskCoordinator.KEY_TASK_ID)?.trim().orEmpty()
        if (taskId.isBlank()) return Result.failure()

        val runtime = ScholarAiBackgroundRuntime.getInstance(applicationContext)
        val taskDao = runtime.backgroundTaskDao
        val task = taskDao.getTaskById(taskId) ?: return Result.failure()

        if (task.status == BackgroundTaskStatus.CANCELLED) {
            return Result.failure()
        }

        val owner = runtime.prefsRepo.manualOwner()
        if (task.ownerUserId != owner || runtime.owner != owner) {
            taskDao.upsertTask(task.copy(status = BackgroundTaskStatus.FAILED, canResume = true,
                canRetry = true, canCancel = false, errorMessage = "سجّل الدخول بحساب المهمة لاستئنافها / Sign in with the original account"))
            return Result.failure()
        }
        val payload = runCatching { JSONObject(task.payloadJson.ifBlank { "{}" }) }.getOrElse { JSONObject() }
        val lang = AppLanguage.entries.firstOrNull {
            it.code.equals(payload.optString("languageCode", "ar"), ignoreCase = true)
        }?.resolved() ?: AppLanguage.AR
        runtime.prefsRepo.getAcademicLanguageConfigNow()
        val defaultModelId = runCatching {
            runtime.prefsRepo.preferencesFlow.first().selectedModel.modelId
        }.getOrDefault(GeminiModelOption.GEMINI_3_8_FLASH.modelId)
        val selectedModel = GeminiModelOption.fromModelId(
            payload.optString("modelId", defaultModelId)
        )

        suspend fun emitProgress(
            stageText: String,
            fraction: Float,
            completedItems: Int = task.completedItems,
            totalItems: Int = task.totalItems,
            partialPreview: String = "",
            force: Boolean = false
        ) {
            val now = System.currentTimeMillis()
            val prev = lastProgressEmitMs.get()
            if (!force && (now - prev) < 750L) return
            lastProgressEmitMs.set(now)

            val clamped = fraction.coerceIn(0.01f, 0.99f)
            runCatching {
                taskDao.updateTaskProgress(
                    taskId = taskId,
                    status = BackgroundTaskStatus.RUNNING,
                    stage = stageText.take(180),
                    progressFraction = clamped,
                    completedItems = completedItems,
                    totalItems = totalItems,
                    partialPreview = partialPreview.take(400),
                    updatedAtMillis = now
                )
            }
            promoteForegroundSafely(
                task = task,
                stageText = stageText,
                progressPercent = (clamped * 100f).toInt(),
                language = lang
            )
        }

        // Promote worker to dataSync foreground service immediately (gracefully degrades if OS restricts FGS)
        emitProgress(
            stageText = task.currentStage.ifBlank {
                if (lang == AppLanguage.AR) "جارٍ البدء في الخلفية..." else "${com.example.core.uiLabel("Starting in background", lang)}..."
            },
            fraction = task.progressFraction.coerceAtLeast(0.03f),
            force = true
        )

        return try {
            val completion = coroutineScope {
                val progressChannel = Channel<ProgressEvent>(
                    capacity = 32,
                    onBufferOverflow = BufferOverflow.DROP_OLDEST
                )
                val progressCollector = launch {
                    for (ev in progressChannel) {
                        emitProgress(
                            stageText = ev.stageText,
                            fraction = ev.fraction,
                            completedItems = ev.completedItems,
                            totalItems = ev.totalItems,
                            partialPreview = ev.partialPreview,
                            force = ev.force
                        )
                    }
                }
                fun postProgress(
                    stageText: String,
                    fraction: Float,
                    completedItems: Int = task.completedItems,
                    totalItems: Int = task.totalItems,
                    partialPreview: String = "",
                    force: Boolean = false
                ) {
                    progressChannel.trySend(
                        ProgressEvent(
                            stageText = stageText,
                            fraction = fraction,
                            completedItems = completedItems,
                            totalItems = totalItems,
                            partialPreview = partialPreview,
                            force = force
                        )
                    )
                }

                try {
                    when (task.taskType) {
                        BackgroundTaskType.KNOWLEDGE_MAP_INDEX -> {
                            val explain = payload.optBoolean("explainAfterIndex", false) && task.documentId.isNotBlank()
                            val indexed = executeKnowledgeMapIndex(runtime, task, payload, lang, selectedModel) { stage, frac, done, total ->
                                postProgress(stage, if (explain) frac * 0.5f else frac, done, total)
                            }
                            if (!explain || indexed.hasWarnings) indexed else {
                                currentCoroutineContext().ensureActive()
                                val lessons = executeDeepTeachAllFileTopics(runtime, task, payload, lang, selectedModel) { stage, frac, done, total, force ->
                                    postProgress(stage, 0.5f + frac * 0.5f, done, total, force = force)
                                }
                                lessons.copy(resultReferenceId = indexed.resultReferenceId)
                            }
                        }
                        BackgroundTaskType.INCREMENTAL_KB_PAGES -> executeIncrementalKbPages(
                            runtime = runtime,
                            task = task,
                            payload = payload,
                            language = lang,
                            selectedModel = selectedModel,
                            onProgress = { stage, frac, done, total ->
                                postProgress(stage, frac, done, total)
                            }
                        )
                        BackgroundTaskType.DOCUMENT_OCR -> executeDocumentOcr(
                            runtime = runtime,
                            task = task,
                            payload = payload,
                            language = lang,
                            selectedModel = selectedModel,
                            onProgress = { stage, frac, done, total ->
                                postProgress(stage, frac, done, total)
                            }
                        )
                        BackgroundTaskType.DEEP_TOPIC_TEACHING -> executeDeepTopicTeaching(
                            runtime = runtime,
                            task = task,
                            payload = payload,
                            language = lang,
                            selectedModel = selectedModel,
                            onProgress = { stage, frac, done, total ->
                                postProgress(stage, frac, done, total)
                            }
                        )
                        BackgroundTaskType.DEEP_TEACH_ALL_FILE_TOPICS -> executeDeepTeachAllFileTopics(
                            runtime = runtime,
                            task = task,
                            payload = payload,
                            language = lang,
                            selectedModel = selectedModel,
                            onProgress = { stage, frac, done, total, force ->
                                postProgress(stage, frac, done, total, force = force)
                            }
                        )
                        BackgroundTaskType.DOCUMENT_SUMMARY_GENERATION -> executeDocumentSummaryGeneration(
                            runtime = runtime,
                            task = task,
                            payload = payload,
                            language = lang,
                            selectedModel = selectedModel,
                            onProgress = { stage, frac, done, total ->
                                postProgress(stage, frac, done, total)
                            }
                        )
                        BackgroundTaskType.COMPLETE_PAGE_EXPLANATION -> executeCompletePageExplanation(
                            runtime = runtime,
                            task = task,
                            payload = payload,
                            language = lang,
                            selectedModel = selectedModel,
                            onProgress = { stage, frac ->
                                postProgress(stage, frac)
                            }
                        )
                        BackgroundTaskType.STUDY_MODE_GENERATION -> executeStudyModeGeneration(
                            runtime = runtime,
                            task = task,
                            payload = payload,
                            language = lang,
                            selectedModel = selectedModel,
                            onProgress = { stage, frac, done, total, preview ->
                                postProgress(stage, frac, done, total, preview)
                            }
                        )
                        BackgroundTaskType.EXAM_BATCH_GENERATION -> executeExamBatchGeneration(
                            runtime = runtime,
                            task = task,
                            payload = payload,
                            language = lang,
                            selectedModel = selectedModel,
                            onProgress = { stage, frac, done, total, preview ->
                                postProgress(stage, frac, done, total, preview, force = true)
                            }
                        )
                        else -> throw IllegalArgumentException("Unsupported background task type: ${task.taskType}")
                    }
                } finally {
                    progressChannel.close()
                    if (!progressCollector.isCancelled) {
                        runCatching { progressCollector.join() }
                    }
                }
            }

            // Re-check if user cancelled just as we finished
            val latest = taskDao.getTaskById(taskId)
            if (latest?.status == BackgroundTaskStatus.CANCELLED || isStopped) {
                return Result.failure()
            }

            val now = System.currentTimeMillis()
            val finalTotal = completion.totalItems.coerceAtLeast(completion.completedItems)
            val finalStatus = if (completion.hasWarnings) {
                BackgroundTaskStatus.COMPLETED_WITH_WARNINGS
            } else {
                BackgroundTaskStatus.COMPLETED
            }
            val finalFraction = if (!completion.hasWarnings || finalTotal <= 0) {
                1f
            } else {
                (completion.completedItems.toFloat() / finalTotal.toFloat()).coerceIn(0.05f, 0.99f)
            }
            val completedEntity = (latest ?: task).copy(
                status = finalStatus,
                currentStage = completion.summaryStage,
                progressFraction = finalFraction,
                completedItems = completion.completedItems,
                totalItems = finalTotal,
                errorMessage = completion.warningMessage,
                canCancel = false,
                canRetry = completion.canResumeAfterCompletion,
                canResume = completion.canResumeAfterCompletion,
                resultReferenceId = completion.resultReferenceId,
                partialOutputPreview = completion.preview.take(400),
                updatedAtMillis = now
            )
            taskDao.upsertTask(completedEntity)
            BackgroundTaskNotificationHelper.postTerminalNotification(applicationContext, completedEntity, lang)
            Result.success()
        } catch (ce: CancellationException) {
            val latest = taskDao.getTaskById(taskId)
            if (latest != null && latest.status == BackgroundTaskStatus.CANCELLED) {
                BackgroundTaskNotificationHelper.postTerminalNotification(applicationContext, latest, lang)
                Result.failure()
            } else {
                // Worker stopped by OS constraints (e.g., network dropped / Doze) -> mark WAITING and let WorkManager resume!
                runCatching {
                    taskDao.updateTaskState(
                        taskId = taskId,
                        status = BackgroundTaskStatus.WAITING,
                        stage = if (lang == AppLanguage.AR) {
                            "بانتظار استقرار الاتصال/النظام للاستئناف تلقائياً..."
                        } else {
                            "${com.example.core.uiLabel("Waiting for stable network/system to resume automatically", lang)}..."
                        },
                        progressFraction = latest?.progressFraction ?: task.progressFraction,
                        errorMessage = "",
                        retryCount = latest?.retryCount ?: task.retryCount,
                        canCancel = true,
                        canRetry = false,
                        canResume = false,
                        resultReferenceId = latest?.resultReferenceId.orEmpty()
                    )
                }
                throw ce
            }
        } catch (e: Exception) {
            Log.e(WORKER_TAG, "Background task $taskId (${task.taskType}) failed", e)
            val latest = taskDao.getTaskById(taskId) ?: task
            if (latest.status == BackgroundTaskStatus.CANCELLED) {
                return Result.failure()
            }

            val rawMessage = StudyErrorFormatter.formatDetailedError(
                error = e,
                isArabic = lang == AppLanguage.AR,
                hasCustomApiKey = runCatching { runtime.prefsRepo.hasManualKey() }.getOrDefault(false),
                fallbackAr = "تعذّر إكمال المهمة في الخلفية. تم حفظ التقدم المكتمل.",
                fallbackEn = "Background task paused on error. Completed checkpoints were saved."
            )
            val diagnosticText = StudyErrorFormatter.collectCauseChainMessages(e).joinToString(" ")
            if (StudyErrorFormatter.isAppCheckError(e)) com.example.core.markAppCheckFallbackRejected()
            val decision = BackgroundTaskCoordinator.classifyErrorForRetry(
                errorMessage = diagnosticText,
                retryCount = runAttemptCount,
                maxRetries = latest.maxRetries
            )

            if (decision == BackgroundRetryDecision.RETRY_BACKOFF) {
                val nextRetry = runAttemptCount + 1
                taskDao.updateTaskState(
                    taskId = taskId,
                    status = BackgroundTaskStatus.RETRYING,
                    stage = if (lang == AppLanguage.AR) {
                        "انقطع الاتصال — إعادة المحاولة تلقائياً ($nextRetry/${latest.maxRetries})..."
                    } else {
                        "${com.example.core.uiLabel("Connection interrupted — retrying automatically", lang)} ($nextRetry/${latest.maxRetries})..."
                    },
                    progressFraction = latest.progressFraction,
                    errorMessage = rawMessage,
                    retryCount = nextRetry,
                    canCancel = true,
                    canRetry = false,
                    canResume = false,
                    resultReferenceId = latest.resultReferenceId
                )
                Result.retry()
            } else {
                val failedEntity = latest.copy(
                    status = BackgroundTaskStatus.FAILED,
                    currentStage = if (lang == AppLanguage.AR) {
                        "توقفت المهمة — التقدم المكتمل محفوظ ويمكنك الاستئناف"
                    } else {
                        com.example.core.uiLabel("Task failed — completed checkpoints saved for resume", lang)
                    },
                    errorMessage = rawMessage,
                    retryCount = runAttemptCount,
                    canCancel = false,
                    canRetry = true,
                    canResume = true,
                    updatedAtMillis = System.currentTimeMillis()
                )
                taskDao.upsertTask(failedEntity)
                BackgroundTaskNotificationHelper.postTerminalNotification(applicationContext, failedEntity, lang)
                Result.failure()
            }
        }
    }

    private suspend fun promoteForegroundSafely(
        task: BackgroundTaskEntity,
        stageText: String,
        progressPercent: Int,
        language: AppLanguage
    ) {
        val title = if (language == AppLanguage.AR) {
            task.titleAr.ifBlank { task.titleEn.ifBlank { "KNOWRA" } }
        } else {
            task.titleEn.ifBlank { task.titleAr.ifBlank { "KNOWRA" } }
        }
        runCatching {
            val fgInfo = BackgroundTaskNotificationHelper.createForegroundInfo(
                context = applicationContext,
                taskId = task.taskId,
                title = title,
                stageText = stageText,
                progressPercent = progressPercent,
                subjectId = task.subjectId,
                documentId = task.documentId,
                pageNumber = task.primaryPageNumber,
                language = language
            )
            setForeground(fgInfo)
        }.onFailure { err ->
            Log.w(WORKER_TAG, "setForeground skipped cleanly: ${err.message}")
        }
    }

    private data class ProgressEvent(
        val stageText: String,
        val fraction: Float,
        val completedItems: Int,
        val totalItems: Int,
        val partialPreview: String = "",
        val force: Boolean = false
    )

    private data class TaskCompletion(
        val summaryStage: String,
        val completedItems: Int,
        val totalItems: Int,
        val resultReferenceId: String = "",
        val preview: String = "",
        val hasWarnings: Boolean = false,
        val warningMessage: String = "",
        val canResumeAfterCompletion: Boolean = false
    )

    private suspend fun executeKnowledgeMapIndex(
        runtime: ScholarAiBackgroundRuntime,
        task: BackgroundTaskEntity,
        payload: JSONObject,
        language: AppLanguage,
        selectedModel: GeminiModelOption,
        onProgress: (String, Float, Int, Int) -> Unit
    ): TaskCompletion {
        val forceRebuild = payload.optBoolean("forceRebuild", false)
        val allFiles = runtime.localDao.getPdfFiles(task.subjectId)
        val targetFiles = if (task.documentId.isNotBlank()) {
            allFiles.filter { it.id == task.documentId }
        } else {
            allFiles
        }
        if (targetFiles.isEmpty()) {
            throw IllegalStateException("Document not found for Knowledge Map indexing.")
        }

        var localIndexAvailable = false
        var totalTopics = 0
        var totalPagesProcessed = 0
        var totalExpectedPages = 0
        var totalFailedPages = 0
        var totalOcrPendingPages = 0
        var readyForLessons = true
        var lastMapId = ""

        for ((fileIdx, pdf) in targetFiles.withIndex()) {
            currentCoroutineContext().ensureActive()
            DocumentProcessingCoordinator.withDocumentLock(pdf.id) {
                var docPages = runtime.ingestionEngine.ensureAllPdfPageRowsExist(pdf)

                // Phase 1: Rolling Vision OCR waves on pending scanned pages
                val deferredPages = mutableSetOf<Int>()
                val maxOcrWaves = ((pdf.pageCount.coerceAtLeast(1) + 8) / 9).coerceIn(1, 60) + 2
                for (waveIdx in 0 until maxOcrWaves) {
                    currentCoroutineContext().ensureActive()
                    val pendingOcrCount = docPages.count { DocumentStructureExtractor.pageNeedsVisionOcr(it) }
                    if (pendingOcrCount <= 0) break

                    val wave = runtime.ingestionEngine.runVisionOcrForDocumentPendingPages(
                        pdfFile = pdf,
                        language = language,
                        selectedModel = selectedModel,
                        maxPages = 9,
                        maxConcurrency = 3,
                        holdLock = false,
                        excludePages = deferredPages,
                        onPageProgress = { inWave, _, pageNum, totalPending ->
                            val doneBefore = (pdf.pageCount - totalPending).coerceAtLeast(0)
                            val frac = (((doneBefore + inWave).toFloat() / pdf.pageCount.coerceAtLeast(1)) * 0.45f)
                                .coerceIn(0.05f, 0.48f)
                            val stage = if (language == AppLanguage.AR) {
                                "قراءة بصرية (OCR) لصفحة $pageNum من ${pdf.pageCount}..."
                            } else {
                                "${com.example.core.uiLabel("Vision OCR page", language)} $pageNum ${com.example.core.uiLabel("of", language)} ${pdf.pageCount}..."
                            }
                            onProgress(stage, frac, doneBefore + inWave, pdf.pageCount)
                        }
                    )
                    docPages = runtime.localDao.getPagesForSubject(task.subjectId)
                        .filter { it.pdfFileId == pdf.id }
                        .sortedBy { it.pageNumber }
                    deferredPages.addAll(wave.failedPageNumbers)
                    if (wave.processedPages == 0) {
                        // A scanned page must not prevent indexing the rest of a mixed document.
                        if (docPages.none { !DocumentStructureExtractor.pageNeedsVisionOcr(it) }) {
                            wave.lastError?.let { throw it }
                        }
                        break
                    }
                    if (wave.remainingPendingPages <= 0) break
                }

                // Phase 2: Structure extraction
                currentCoroutineContext().ensureActive()
                onProgress(
                    if (language == AppLanguage.AR) "استخراج البنية الأكاديمية لملف ${pdf.displayName}..."
                    else "${com.example.core.uiLabel("Extracting academic structure for", language)} ${pdf.displayName}...",
                    0.50f,
                    fileIdx,
                    targetFiles.size
                )
                runtime.documentIntelligenceEngine.ensureExtractedStructure(
                    pdfFile = pdf,
                    pages = docPages,
                    forceRebuild = forceRebuild
                )

                // Phase 3: Build/Resume Knowledge Map with per-batch checkpoints
                currentCoroutineContext().ensureActive()
                val result = runtime.documentIntelligenceEngine.buildOrResumeKnowledgeMap(
                    pdfFile = pdf,
                    pages = docPages,
                    language = language,
                    userSelectedModel = selectedModel,
                    forceRebuild = forceRebuild,
                    runCrossLinkSynthesis = true,
                    visualPage = { page -> renderSinglePageSnapshot(runtime, pdf, page) },
                    onProgress = { p ->
                        val frac = (0.50f + p.fraction * 0.48f).coerceIn(0.50f, 0.98f)
                        onProgress(p.phaseLabel, frac, p.currentBatch, p.totalBatches.coerceAtLeast(1))
                    }
                )
                readyForLessons = readyForLessons && result.map.status == "COMPLETED" && result.topics.isNotEmpty()
                totalTopics += result.topics.size
                totalExpectedPages += pdf.pageCount.coerceAtLeast(1)
                totalPagesProcessed += result.coverage.extractedPages.coerceAtLeast(0)
                totalFailedPages += result.coverage.failedPages.coerceAtLeast(0)
                totalOcrPendingPages += result.coverage.ocrPendingPages.coerceAtLeast(0)
                lastMapId = result.map.mapId
                if (result.localIndexOnly) {
                    localIndexAvailable = true
                    return@withDocumentLock
                }

                // Phase 3.5: Automatically generate the independent whole-document summary ("ملخص الملف")
                // once after Knowledge Map completion without blocking map persistence on transient errors.
                currentCoroutineContext().ensureActive()
                onProgress(
                    if (language == AppLanguage.AR) "إنشاء ملخص الملف الشامل: ${pdf.displayName}..."
                    else "${com.example.core.uiLabel("Generating Document Summary", language)}: ${pdf.displayName}...",
                    0.96f,
                    fileIdx + 1,
                    targetFiles.size
                )
                runCatching {
                    val summaryEntity = runtime.documentSummaryEngine.generateOrRefreshDocumentSummary(
                        pdfFile = pdf,
                        pages = docPages,
                        language = language,
                        userSelectedModel = selectedModel,
                        forceRegenerate = forceRebuild
                    )
                    runtime.hybridRepo.syncTopicExplanation(summaryEntity)
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    Log.w(WORKER_TAG, "Auto Document Summary generation failed for ${pdf.displayName}", err)
                }

                // Phase 4: Sync completed Knowledge Map to Firestore when signed in
                runCatching {
                    runtime.hybridRepo.syncKnowledgeMapAndTopics(
                        map = result.map,
                        topics = result.topics,
                        coverage = result.coverage
                    )
                }
            }
        }

        val hasWarnings = !readyForLessons || localIndexAvailable || totalFailedPages > 0 || totalOcrPendingPages > 0
        val warningSummary = if (hasWarnings) {
            if (language == AppLanguage.AR) {
                buildString {
                    if (totalFailedPages > 0) append("$totalFailedPages صفحة متعثرة")
                    if (totalOcrPendingPages > 0) {
                        if (isNotEmpty()) append(" • ")
                        append("$totalOcrPendingPages صفحة بانتظار OCR")
                    }
                }
            } else {
                buildString {
                    if (totalFailedPages > 0) append("$totalFailedPages failed page(s)")
                    if (totalOcrPendingPages > 0) {
                        if (isNotEmpty()) append(" • ")
                        append("$totalOcrPendingPages page(s) pending OCR")
                    }
                }
            }
        } else ""
        val localNotice = if (language == AppLanguage.AR)
            "الفهرس المحلي متاح. استأنف لإكمال التحليل السحابي."
        else "${com.example.core.uiLabel("Local index available. Resume to complete cloud analysis", language)}."
        val summary = if (localIndexAvailable) {
            localNotice
        } else if (hasWarnings) {
            if (language == AppLanguage.AR) {
                "خريطة المعرفة مكتملة مع تحذيرات ($totalTopics موضوع • $warningSummary)"
            } else {
                "${com.example.core.uiLabel("Knowledge Map complete with warnings", language)} ($totalTopics ${com.example.core.uiLabel("topics", language)} • $warningSummary)"
            }
        } else if (language == AppLanguage.AR) {
            "اكتملت خريطة المعرفة بنجاح ($totalTopics موضوع ومفهوم)"
        } else {
            "${com.example.core.uiLabel("Knowledge Map complete", language)} ($totalTopics ${com.example.core.uiLabel("topics & concepts", language)})"
        }
        return TaskCompletion(
            summaryStage = summary,
            completedItems = totalPagesProcessed.coerceAtLeast(if (hasWarnings) 0 else 1),
            totalItems = totalExpectedPages.coerceAtLeast(totalPagesProcessed.coerceAtLeast(1)),
            resultReferenceId = lastMapId,
            hasWarnings = hasWarnings,
            warningMessage = if (localIndexAvailable) listOf(localNotice, warningSummary).filter { it.isNotBlank() }.joinToString(" ") else warningSummary,
            canResumeAfterCompletion = hasWarnings
        )
    }

    private suspend fun executeIncrementalKbPages(
        runtime: ScholarAiBackgroundRuntime,
        task: BackgroundTaskEntity,
        payload: JSONObject,
        language: AppLanguage,
        selectedModel: GeminiModelOption,
        onProgress: (String, Float, Int, Int) -> Unit
    ): TaskCompletion {
        val pdf = runtime.localDao.getPdfFileById(task.documentId)
            ?: throw IllegalStateException("Document not found on disk.")
        val requestedPages = parseIntArray(payload.optJSONArray("pageNumbers"))
            .ifEmpty {
                task.pageRangeCsv.split(",").mapNotNull { it.trim().toIntOrNull() }
            }
            .filter { it in 1..pdf.pageCount.coerceAtLeast(1) }
            .distinct()
            .sorted()
        if (requestedPages.isEmpty()) {
            throw IllegalArgumentException("No valid pages requested for incremental Knowledge Base addition.")
        }
        val forceReprocess = payload.optBoolean("forceReprocess", false)
        val generateExplanation = payload.optBoolean("generateExplanation", false)

        return DocumentProcessingCoordinator.withDocumentLock(pdf.id) {
            var docPages = runtime.ingestionEngine.ensureAllPdfPageRowsExist(pdf)
            val pageByNum = docPages.associateBy { it.pageNumber }

            // Phase 1: Run Vision OCR strictly on requested pages that actually need OCR
            val ocrTargets = requestedPages.filter { pageNum ->
                val page = pageByNum[pageNum]
                page == null || DocumentStructureExtractor.pageNeedsVisionOcr(page)
            }
            ocrTargets.forEachIndexed { idx, pageNum ->
                currentCoroutineContext().ensureActive()
                val frac = 0.05f + ((idx.toFloat() / ocrTargets.size.coerceAtLeast(1)) * 0.40f)
                onProgress(
                    if (language == AppLanguage.AR) "قراءة بصرية (OCR) للصفحة $pageNum..."
                    else "${com.example.core.uiLabel("Vision OCR for page", language)} $pageNum...",
                    frac,
                    idx,
                    requestedPages.size
                )
                runtime.ingestionEngine.runVisionOcrForSinglePage(
                    pdfFile = pdf,
                    pageNumber = pageNum,
                    language = language,
                    selectedModel = selectedModel,
                    bypassCache = forceReprocess
                )
            }

            docPages = runtime.localDao.getPagesForSubject(task.subjectId)
                .filter { it.pdfFileId == pdf.id }
                .sortedBy { it.pageNumber }

            // Phase 2: Atomic non-destructive incremental KB merge
            val addResult = runtime.documentIntelligenceEngine.addPagesIncrementallyToKnowledgeBase(
                pdfFile = pdf,
                pages = docPages,
                requestedPageNumbers = requestedPages,
                language = language,
                userSelectedModel = selectedModel,
                forceReprocess = forceReprocess,
                onProgress = { p ->
                    val frac = (0.48f + p.fraction * 0.40f).coerceIn(0.48f, 0.90f)
                    onProgress(p.phaseLabel, frac, p.currentBatch, p.totalBatches.coerceAtLeast(1))
                }
            )

            runCatching {
                runtime.hybridRepo.syncKnowledgeMapAndTopics(
                    map = addResult.updatedMap,
                    topics = addResult.updatedTopics,
                    coverage = addResult.updatedCoverage
                )
            }

            // Phase 2.5: Incrementally update ONLY affected sections of the saved Document Summary
            if (addResult.addedPages.isNotEmpty()) {
                currentCoroutineContext().ensureActive()
                onProgress(
                    if (language == AppLanguage.AR) "تحديث الأجزاء المتأثرة في ملخص الملف..."
                    else "${com.example.core.uiLabel("Updating affected parts of Document Summary", language)}...",
                    0.89f,
                    addResult.addedPages.size,
                    requestedPages.size
                )
                runCatching {
                    val updatedSummary = runtime.documentSummaryEngine.updateSummaryForAffectedPages(
                        pdfFile = pdf,
                        pages = docPages,
                        affectedPageNumbers = addResult.addedPages,
                        language = language,
                        userSelectedModel = selectedModel
                    )
                    runtime.hybridRepo.syncTopicExplanation(updatedSummary)
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    Log.w(WORKER_TAG, "Incremental Document Summary update failed for ${pdf.displayName}", err)
                }
            }

            var explanationId = ""
            if (generateExplanation) {
                val targetExplainPage = addResult.addedPages.firstOrNull() ?: requestedPages.first()
                onProgress(
                    if (language == AppLanguage.AR) "توليد شرح الصفحة $targetExplainPage بعد إضافتها..."
                    else "${com.example.core.uiLabel("Generating complete explanation for page", language)} $targetExplainPage...",
                    0.92f,
                    requestedPages.size,
                    requestedPages.size
                )
                val snapshot = runCatching { renderSinglePageSnapshot(runtime, pdf, targetExplainPage) }.getOrNull()
                val explanation = runtime.deepTopicTeachingEngine.explainCompletePage(
                    pdfFile = pdf,
                    pages = docPages,
                    pageNumber = targetExplainPage,
                    pageSnapshot = snapshot,
                    language = language,
                    userSelectedModel = selectedModel,
                    forceRegenerate = false
                )
                explanationId = explanation.explanationId
                runCatching { runtime.hybridRepo.syncTopicExplanation(explanation) }
            }

            val hasIncrementalWarnings = addResult.failedPages.isNotEmpty()
            val warningMsg = if (hasIncrementalWarnings) {
                val csv = addResult.failedPages.sorted().take(6).joinToString(", ")
                if (language == AppLanguage.AR) "تعذّرت فهرسة الصفحات: $csv"
                else "${com.example.core.uiLabel("Failed to index pages", language)}: $csv"
            } else ""
            val summary = if (hasIncrementalWarnings) {
                if (language == AppLanguage.AR) {
                    "تمت إضافة ${addResult.addedPages.size} صفحة مع تحذيرات (${addResult.failedPages.size} متعثرة)"
                } else {
                    "${com.example.core.uiLabel("Added", language)} ${addResult.addedPages.size} ${com.example.core.uiLabel("page(s) with warnings", language)} (${addResult.failedPages.size} ${com.example.core.uiLabel("failed", language)})"
                }
            } else if (language == AppLanguage.AR) {
                "تمت إضافة ${addResult.addedPages.size} صفحة (تخطي ${addResult.skippedAlreadyIndexedPages.size} مفهرسة مسبقاً)"
            } else {
                "${com.example.core.uiLabel("Added", language)} ${addResult.addedPages.size} ${com.example.core.uiLabel("page(s", language)}) (${addResult.skippedAlreadyIndexedPages.size} ${com.example.core.uiLabel("already indexed", language)})"
            }
            TaskCompletion(
                summaryStage = summary,
                completedItems = addResult.addedPages.size + addResult.skippedAlreadyIndexedPages.size,
                totalItems = requestedPages.size,
                resultReferenceId = explanationId.ifBlank { addResult.updatedMap.mapId },
                hasWarnings = hasIncrementalWarnings,
                warningMessage = warningMsg,
                canResumeAfterCompletion = hasIncrementalWarnings
            )
        }
    }

    private suspend fun executeDocumentOcr(
        runtime: ScholarAiBackgroundRuntime,
        task: BackgroundTaskEntity,
        payload: JSONObject,
        language: AppLanguage,
        selectedModel: GeminiModelOption,
        onProgress: (String, Float, Int, Int) -> Unit
    ): TaskCompletion {
        val pdf = runtime.localDao.getPdfFileById(task.documentId)
            ?: throw IllegalStateException("Document not found on disk.")
        val requestedPages = parseIntArray(payload.optJSONArray("pageNumbers"))
            .filter { it in 1..pdf.pageCount.coerceAtLeast(1) }
            .distinct()
            .sorted()
        val bypassCache = payload.optBoolean("bypassCache", false)

        return if (requestedPages.isNotEmpty()) {
            requestedPages.forEachIndexed { idx, pageNum ->
                currentCoroutineContext().ensureActive()
                val frac = ((idx.toFloat() / requestedPages.size.coerceAtLeast(1)) * 0.90f).coerceIn(0.05f, 0.95f)
                onProgress(
                    if (language == AppLanguage.AR) "قراءة بصرية (OCR) للصفحة $pageNum..."
                    else "${com.example.core.uiLabel("Vision OCR for page", language)} $pageNum...",
                    frac,
                    idx,
                    requestedPages.size
                )
                runtime.ingestionEngine.runVisionOcrForSinglePage(
                    pdfFile = pdf,
                    pageNumber = pageNum,
                    language = language,
                    selectedModel = selectedModel,
                    bypassCache = bypassCache
                )
            }
            val summary = if (language == AppLanguage.AR) {
                "اكتملت القراءة البصرية لـ ${requestedPages.size} صفحة"
            } else {
                "${com.example.core.uiLabel("Vision OCR complete for", language)} ${requestedPages.size} ${com.example.core.uiLabel("page(s", language)})"
            }
            TaskCompletion(summary, requestedPages.size, requestedPages.size, pdf.id)
        } else {
            var totalDone = 0
            val failedPagesInRun = linkedSetOf<Int>()
            var lastWaveError: Throwable? = null
            val maxWaves = ((pdf.pageCount.coerceAtLeast(1) + 8) / 9).coerceIn(1, 60) + 2
            for (waveIdx in 0 until maxWaves) {
                currentCoroutineContext().ensureActive()
                val wave = runtime.ingestionEngine.runVisionOcrForDocumentPendingPages(
                    pdfFile = pdf,
                    language = language,
                    selectedModel = selectedModel,
                    maxPages = 9,
                    maxConcurrency = 3,
                    holdLock = true,
                    excludePages = failedPagesInRun.toSet(),
                    onPageProgress = { inWave, _, pageNum, totalPending ->
                        val doneBefore = (pdf.pageCount - totalPending).coerceAtLeast(0)
                        val frac = ((doneBefore + inWave).toFloat() / pdf.pageCount.coerceAtLeast(1)).coerceIn(0.05f, 0.96f)
                        onProgress(
                            if (language == AppLanguage.AR) "قراءة بصرية لصفحة $pageNum من ${pdf.pageCount}..."
                            else "${com.example.core.uiLabel("Vision OCR page", language)} $pageNum ${com.example.core.uiLabel("of", language)} ${pdf.pageCount}...",
                            frac,
                            doneBefore + inWave,
                            pdf.pageCount
                        )
                    }
                )
                totalDone += wave.processedPages
                if (wave.failedPageNumbers.isNotEmpty()) {
                    failedPagesInRun.addAll(wave.failedPageNumbers)
                }
                if (wave.lastError != null) {
                    lastWaveError = wave.lastError
                }
                if (wave.processedPages == 0) {
                    if (totalDone == 0 && lastWaveError != null) {
                        throw lastWaveError
                    }
                    break
                }
                if (wave.remainingPendingPages <= 0) break
            }
            val summary = if (failedPagesInRun.isNotEmpty()) {
                val skippedCsv = failedPagesInRun.sorted().take(6).joinToString(", ")
                if (language == AppLanguage.AR) {
                    "اكتملت القراءة البصرية لـ $totalDone صفحة (تعذّرت ${failedPagesInRun.size} صفحة: $skippedCsv)"
                } else {
                    "${com.example.core.uiLabel("Vision OCR completed", language)} $totalDone ${com.example.core.uiLabel("page(s", language)}) (${failedPagesInRun.size} ${com.example.core.uiLabel("page(s) failed", language)}: $skippedCsv)"
                }
            } else {
                if (language == AppLanguage.AR) {
                    "اكتملت القراءة البصرية للمستند ($totalDone صفحة)"
                } else {
                    "${com.example.core.uiLabel("Document Vision OCR complete", language)} ($totalDone ${com.example.core.uiLabel("page(s", language)}))"
                }
            }
            val hasOcrWarnings = failedPagesInRun.isNotEmpty()
            val ocrWarningMsg = if (hasOcrWarnings) {
                val skippedCsv = failedPagesInRun.sorted().take(6).joinToString(", ")
                if (language == AppLanguage.AR) "الصفحات المتعثرة: $skippedCsv"
                else "${com.example.core.uiLabel("Failed pages", language)}: $skippedCsv"
            } else ""
            TaskCompletion(
                summaryStage = summary,
                completedItems = totalDone.coerceAtLeast(if (hasOcrWarnings) 0 else 1),
                totalItems = pdf.pageCount.coerceAtLeast(1),
                resultReferenceId = pdf.id,
                hasWarnings = hasOcrWarnings,
                warningMessage = ocrWarningMsg,
                canResumeAfterCompletion = hasOcrWarnings
            )
        }
    }

    private suspend fun executeDeepTopicTeaching(
        runtime: ScholarAiBackgroundRuntime,
        task: BackgroundTaskEntity,
        payload: JSONObject,
        language: AppLanguage,
        selectedModel: GeminiModelOption,
        onProgress: (String, Float, Int, Int) -> Unit
    ): TaskCompletion {
        val pdf = runtime.localDao.getPdfFileById(task.documentId)
            ?: throw IllegalStateException("Document not found on disk.")
        val topicQuery = payload.optString("topicQuery").trim()
        val topicId = payload.optString("topicId").trim().ifBlank { null }
        val includeExternal = payload.optBoolean("includeExternalKnowledge", false)
        val forceRegenerate = payload.optBoolean("forceRegenerate", false)
        val regenerationReason = payload.optString("regenerationReason").trim()

        val filePages = runtime.localDao.getPagesForSubject(task.subjectId)
            .filter { it.pdfFileId == pdf.id }
            .sortedBy { it.pageNumber }

        onProgress(
            if (language == AppLanguage.AR) "تجميع كل مقاطع الموضوع من المستند..."
            else "${com.example.core.uiLabel("Assembling all topic sections across the document", language)}...",
            0.12f,
            0,
            1
        )

        val explanation = runtime.deepTopicTeachingEngine.teachTopicInExtremeDetail(
            pdfFile = pdf,
            pages = filePages,
            topicQuery = topicQuery,
            topicId = topicId,
            language = language,
            userSelectedModel = selectedModel,
            includeExternalKnowledge = includeExternal,
            forceRegenerate = forceRegenerate,
            regenerationReason = regenerationReason,
            onProgress = { p ->
                val frac = (0.15f + (p.currentSection.toFloat() / p.totalSections.coerceAtLeast(1)) * 0.80f)
                    .coerceIn(0.15f, 0.96f)
                onProgress(p.statusLabel, frac, p.currentSection, p.totalSections)
            }
        )

        runCatching { runtime.hybridRepo.syncTopicExplanation(explanation) }

        val summary = if (language == AppLanguage.AR) {
            "اكتمل الشرح العميق لموضوع: ${explanation.title}"
        } else {
            "${com.example.core.uiLabel("Deep explanation ready", language)}: ${explanation.title}"
        }
        return TaskCompletion(
            summaryStage = summary,
            completedItems = 1,
            totalItems = 1,
            resultReferenceId = explanation.explanationId,
            preview = explanation.fullMarkdown.take(320)
        )
    }

    private suspend fun executeDeepTeachAllFileTopics(
        runtime: ScholarAiBackgroundRuntime,
        task: BackgroundTaskEntity,
        payload: JSONObject,
        language: AppLanguage,
        selectedModel: GeminiModelOption,
        onProgress: (String, Float, Int, Int, Boolean) -> Unit
    ): TaskCompletion {
        val pdf = runtime.localDao.getPdfFileById(task.documentId)
            ?: throw IllegalStateException(
                if (language == AppLanguage.AR) "لم يتم العثور على الملف على الجهاز."
                else "${com.example.core.uiLabel("Document not found on disk", language)}."
            )
        val includeExternal = payload.optBoolean("includeExternalKnowledge", false)
        val forceRegenerate = payload.optBoolean("forceRegenerate", false)

        val filePages = runtime.localDao.getPagesForSubject(task.subjectId)
            .filter { it.pdfFileId == pdf.id }
            .sortedBy { it.pageNumber }

        val activeMap = runtime.docIntelligenceDao.getKnowledgeMapForDocument(pdf.id)
        val allDocTopics = if (activeMap != null) {
            runtime.docIntelligenceDao.getTopicsForMap(activeMap.mapId)
        } else {
            runtime.docIntelligenceDao.getTopicsForDocument(pdf.id)
        }
        if (allDocTopics.isEmpty()) {
            throw IllegalStateException(
                if (language == AppLanguage.AR) {
                    "لا توجد مواضيع مستخرجة لهذا الملف بعد. قم ببناء خريطة المعرفة أولاً."
                } else {
                    "${com.example.core.uiLabel("No extracted topics found for this file yet. Build the Knowledge Map first", language)}."
                }
            )
        }

        val rootTopics = allDocTopics.filter { it.level == 0 || it.parentTopicId.isBlank() }
        val targetTopics = (if (rootTopics.isNotEmpty()) rootTopics else allDocTopics)
            .sortedBy { it.orderIndex }

        val existingExplanations = runtime.docIntelligenceDao.getTopicExplanationsForDocument(pdf.id)
            .filter { it.workflowType == "TOPIC" && it.languageCode == com.example.core.learningCacheCode && it.fullMarkdown.isNotBlank() && it.modelUsed.isNotBlank() }

        val pendingTopics = if (forceRegenerate) {
            targetTopics
        } else {
            targetTopics.filterNot { topic ->
                val cleanTitle = topic.title.trim()
                existingExplanations.any { exp ->
                    exp.topicId == topic.topicId ||
                        (cleanTitle.isNotBlank() && exp.title.trim().equals(cleanTitle, ignoreCase = true))
                }
            }
        }

        if (pendingTopics.isEmpty()) {
            val latestExpId = existingExplanations.firstOrNull()?.explanationId.orEmpty()
            val summary = if (language == AppLanguage.AR) {
                "جميع مواضيع الملف (${targetTopics.size}) مشروحة بالفعل بعمق."
            } else {
                "${com.example.core.uiLabel("All", language)} ${targetTopics.size} ${com.example.core.uiLabel("topic(s) in this file already have deep explanations", language)}."
            }
            return TaskCompletion(
                summaryStage = summary,
                completedItems = targetTopics.size,
                totalItems = targetTopics.size,
                resultReferenceId = latestExpId
            )
        }

        val total = pendingTopics.size
        var succeededCount = 0
        var failedCount = 0
        var lastError: Exception? = null
        var lastExplanation: com.example.data.local.TopicExplanationEntity? = null

        for ((index, topic) in pendingTopics.withIndex()) {
            currentCoroutineContext().ensureActive()
            val latestTask = runtime.backgroundTaskDao.getTaskById(task.taskId)
            if (latestTask?.status == BackgroundTaskStatus.CANCELLED || isStopped) {
                throw CancellationException("Batch deep teaching cancelled by user")
            }

            val topicNumber = index + 1
            val topicLabel = topic.title.trim().ifBlank {
                if (language == AppLanguage.AR) "موضوع $topicNumber" else "${com.example.core.uiLabel("Topic", language)} $topicNumber"
            }
            val startFrac = (0.04f + (index.toFloat() / total) * 0.94f).coerceIn(0.04f, 0.96f)
            onProgress(
                if (language == AppLanguage.AR) {
                    "موضوع $topicNumber/$total: $topicLabel — جارٍ الشرح العميق..."
                } else {
                    "${com.example.core.uiLabel("Topic", language)} $topicNumber/$total: $topicLabel — ${com.example.core.uiLabel("deep teaching", language)}..."
                },
                startFrac,
                index,
                total,
                true
            )

            try {
                val explanation = runtime.deepTopicTeachingEngine.teachTopicInExtremeDetail(
                    pdfFile = pdf,
                    pages = filePages,
                    topicQuery = topicLabel,
                    topicId = topic.topicId,
                    language = language,
                    userSelectedModel = selectedModel,
                    includeExternalKnowledge = includeExternal,
                    forceRegenerate = forceRegenerate,
                    regenerationReason = "",
                    onProgress = { p ->
                        val innerFrac = (p.currentSection.toFloat() / p.totalSections.coerceAtLeast(1))
                            .coerceIn(0f, 1f)
                        val combinedFrac = (0.04f + ((index + innerFrac) / total) * 0.94f)
                            .coerceIn(0.05f, 0.98f)
                        val stage = if (language == AppLanguage.AR) {
                            "موضوع $topicNumber/$total (${topicLabel.take(26)}): ${p.statusLabel}"
                        } else {
                            "${com.example.core.uiLabel("Topic", language)} $topicNumber/$total (${topicLabel.take(26)}): ${p.statusLabel}"
                        }
                        onProgress(stage, combinedFrac, topicNumber, total, false)
                    }
                )
                runCatching { runtime.hybridRepo.syncTopicExplanation(explanation) }
                succeededCount++
                lastExplanation = explanation
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(WORKER_TAG, "Batch deep teach failed on topic '${topic.title}' ($topicNumber/$total)", e)
                failedCount++
                lastError = e
            }
        }

        if (succeededCount == 0 && lastError != null) {
            throw lastError
        }

        val summary = if (language == AppLanguage.AR) {
            if (failedCount == 0) {
                "اكتمل الشرح العميق لجميع المواضيع ($succeededCount/$total) في ${pdf.displayName}"
            } else {
                "اكتمل شرح $succeededCount من $total موضوع (تعذر شرح $failedCount)"
            }
        } else {
            if (failedCount == 0) {
                "Deeply explained all $succeededCount/$total topics in ${pdf.displayName}"
            } else {
                "Explained $succeededCount of $total topics ($failedCount failed)"
            }
        }

        return TaskCompletion(
            summaryStage = summary,
            completedItems = succeededCount,
            totalItems = total,
            resultReferenceId = lastExplanation?.explanationId.orEmpty(),
            preview = lastExplanation?.fullMarkdown?.take(320).orEmpty(),
            hasWarnings = failedCount > 0,
            warningMessage = if (failedCount > 0) summary else "",
            canResumeAfterCompletion = failedCount > 0
        )
    }

    private suspend fun executeDocumentSummaryGeneration(
        runtime: ScholarAiBackgroundRuntime,
        task: BackgroundTaskEntity,
        payload: JSONObject,
        language: AppLanguage,
        selectedModel: GeminiModelOption,
        onProgress: (String, Float, Int, Int) -> Unit
    ): TaskCompletion {
        val pdf = runtime.localDao.getPdfFileById(task.documentId)
            ?: throw IllegalStateException("Document not found on disk.")
        val forceRegenerate = payload.optBoolean("forceRegenerate", false)
        val regenerationReason = payload.optString("regenerationReason", "")
        val docPages = runtime.localDao.getPagesForSubject(task.subjectId)
            .filter { it.pdfFileId == pdf.id }
            .sortedBy { it.pageNumber }

        val summaryEntity = runtime.documentSummaryEngine.generateOrRefreshDocumentSummary(
            pdfFile = pdf,
            pages = docPages,
            language = language,
            userSelectedModel = selectedModel,
            forceRegenerate = forceRegenerate,
            regenerationReason = regenerationReason,
            onProgress = { p ->
                val frac = (p.currentStep.toFloat() / p.totalSteps.coerceAtLeast(1)).coerceIn(0.08f, 0.96f)
                onProgress(p.statusLabel, frac, p.currentStep, p.totalSteps.coerceAtLeast(1))
            }
        )
        runCatching { runtime.hybridRepo.syncTopicExplanation(summaryEntity) }

        val stageSummary = if (language == AppLanguage.AR) {
            "اكتمل إنشاء ملخص الملف: ${pdf.displayName}"
        } else {
            "${com.example.core.uiLabel("Document Summary ready", language)}: ${pdf.displayName}"
        }
        return TaskCompletion(
            summaryStage = stageSummary,
            completedItems = 1,
            totalItems = 1,
            resultReferenceId = summaryEntity.explanationId,
            preview = summaryEntity.fullMarkdown.take(320)
        )
    }

    private suspend fun executeCompletePageExplanation(
        runtime: ScholarAiBackgroundRuntime,
        task: BackgroundTaskEntity,
        payload: JSONObject,
        language: AppLanguage,
        selectedModel: GeminiModelOption,
        onProgress: (String, Float) -> Unit
    ): TaskCompletion {
        val pdf = runtime.localDao.getPdfFileById(task.documentId)
            ?: throw IllegalStateException("Document not found on disk.")
        val pageNumber = payload.optInt("pageNumber", task.primaryPageNumber ?: 1)
            .coerceIn(1, pdf.pageCount.coerceAtLeast(1))
        val forceRegenerate = payload.optBoolean("forceRegenerate", false)

        onProgress(
            if (language == AppLanguage.AR) "قراءة الصفحة $pageNumber ومخططاتها وتوليد الشرح الكامل..."
            else "${com.example.core.uiLabel("Reading page", language)} $pageNumber & ${com.example.core.uiLabel("diagrams to generate complete explanation", language)}...",
            0.25f
        )

        val filePages = runtime.localDao.getPagesForSubject(task.subjectId)
            .filter { it.pdfFileId == pdf.id }
            .sortedBy { it.pageNumber }
        val snapshot = runCatching { renderSinglePageSnapshot(runtime, pdf, pageNumber) }.getOrNull()

        val explanation = runtime.deepTopicTeachingEngine.explainCompletePage(
            pdfFile = pdf,
            pages = filePages,
            pageNumber = pageNumber,
            pageSnapshot = snapshot,
            language = language,
            userSelectedModel = selectedModel,
            forceRegenerate = forceRegenerate
        )

        runCatching { runtime.hybridRepo.syncTopicExplanation(explanation) }

        val summary = if (language == AppLanguage.AR) {
            "اكتمل شرح الصفحة $pageNumber"
        } else {
            "${com.example.core.uiLabel("Complete explanation ready for page", language)} $pageNumber"
        }
        return TaskCompletion(
            summaryStage = summary,
            completedItems = 1,
            totalItems = 1,
            resultReferenceId = explanation.explanationId,
            preview = explanation.fullMarkdown.take(320)
        )
    }

    private suspend fun executeStudyModeGeneration(
        runtime: ScholarAiBackgroundRuntime,
        task: BackgroundTaskEntity,
        payload: JSONObject,
        language: AppLanguage,
        selectedModel: GeminiModelOption,
        onProgress: (String, Float, Int, Int, String) -> Unit
    ): TaskCompletion {
        val modeKey = payload.optString("modeKey", StudyMode.EXPLAIN.key)
        val mode = StudyMode.fromKey(modeKey)
        val scopeId = payload.optString("scopeFileId").trim().ifBlank { null }
        val forceRefresh = payload.optBoolean("forceRefresh", false)
        val selectedTopicIds = parseStringArray(payload.optJSONArray("selectedTopicIds"))

        val subject = runtime.localDb.workspaceLocalDao().getAllSubjectsSnapshot()
            .firstOrNull { it.id == task.subjectId }
        val subjectTitle = subject?.title?.ifBlank { payload.optString("subjectTitle", "Study Material") }
            ?: payload.optString("subjectTitle", "Study Material")

        val allFiles = runtime.localDao.getPdfFiles(task.subjectId)
        val allPages = runtime.localDao.getPagesForSubject(task.subjectId)
        val allChunks = com.example.domain.intelligence.SubjectKnowledge(runtime.localDao, runtime.docIntelligenceDao).chunks(task.subjectId)
        val knowledgeTopics = runtime.docIntelligenceDao.getTopicsForSubject(task.subjectId)
        val targetScopeFile = scopeId?.let { id -> allFiles.firstOrNull { it.id == id } }
        val validSelectedTopics = if (selectedTopicIds.isNotEmpty()) {
            knowledgeTopics.filter { it.topicId in selectedTopicIds }
        } else {
            emptyList()
        }

        val studyScope = when {
            validSelectedTopics.isNotEmpty() -> DocumentStudyScope.SelectedTopics(
                documentId = targetScopeFile?.id.orEmpty(),
                documentName = targetScopeFile?.displayName ?: subjectTitle,
                topicIds = validSelectedTopics.map { it.topicId },
                topicTitles = validSelectedTopics.map { it.title }
            )
            targetScopeFile != null -> DocumentStudyScope.EntireDocument(
                documentId = targetScopeFile.id,
                documentName = targetScopeFile.displayName
            )
            else -> DocumentStudyScope.EntireSubject(
                subjectId = task.subjectId,
                subjectTitle = subjectTitle
            )
        }

        val materialHash = ContentHashUtil.computeMaterialHash(
            files = allFiles,
            pages = allPages,
            scopeFileId = scopeId
        ).ifBlank { "${task.subjectId}:${allFiles.size}:${allPages.size}" }

        val customMemoryPromptBlock = runCatching {
            runtime.hybridRepo.getSubjectMemory(task.subjectId)?.summaryDigest.orEmpty()
        }.getOrDefault("")

        val freshPlan = withContext(Dispatchers.Default) {
            WholeDocumentStudyEngine.buildStudyPlan(
                subjectId = task.subjectId,
                mode = mode,
                scope = studyScope,
                materialHash = materialHash,
                language = language,
                files = allFiles,
                pages = allPages,
                chunks = allChunks,
                knowledgeTopics = knowledgeTopics
            )
        }

        val finalContent: String
        val finalUnitsDone: Int
        val finalUnitsTotal: Int

        if (freshPlan.units.isEmpty()) {
            // Fallback for scanned/image-only PDFs with no extracted text yet
            onProgress(
                if (language == AppLanguage.AR) "توليد المحتوى التعليمي من المستند..."
                else "${com.example.core.uiLabel("Generating study mode content", language)}...",
                0.25f,
                0,
                1,
                ""
            )
            val scopedChunks = if (scopeId != null) allChunks.filter { it.pdfFileId == scopeId } else allChunks
            val selectedChunks = RagRetriever.selectRepresentativeChunks(
                allChunks = scopedChunks,
                scopeFileId = scopeId,
                maxTotalChars = 11_000
            )
            val snapshots = buildCompactSnapshots(runtime, allFiles, scopeId, maxPages = 4)
            var latestText = ""
            runtime.aiService.streamProseStudyMode(
                mode = mode,
                subjectTitle = subjectTitle,
                scopeLabel = studyScope.displayLabel,
                pdfSources = emptyList(),
                pageSnapshots = snapshots,
                chunks = selectedChunks,
                language = language,
                selectedModel = selectedModel,
                customMemoryPromptBlock = customMemoryPromptBlock
            ).collect { partial ->
                currentCoroutineContext().ensureActive()
                latestText = partial
                onProgress(
                    if (language == AppLanguage.AR) "جارٍ كتابة الشرح الكامل في الخلفية..."
                    else "${com.example.core.uiLabel("Writing full explanation in background", language)}...",
                    0.65f,
                    0,
                    1,
                    partial.takeLast(280)
                )
            }
            finalContent = latestText
            finalUnitsDone = 1
            finalUnitsTotal = 1
        } else {
            val persistedEntity = runtime.hybridRepo.getAnyAnalysisCache(freshPlan.ledgerKey)
            val sourceLookup = freshPlan.units.associate { it.unitId to it.sourceText }
            val persistedLedger = persistedEntity?.resultJson?.let { raw ->
                DocumentStudyCoverageLedger.fromJsonString(raw, sourceLookup)
            }
            val startLedger = WholeDocumentStudyEngine.reconcileForResume(
                freshPlan = freshPlan,
                persistedLedger = persistedLedger,
                forceRefresh = forceRefresh
            )

            val completedLedger = WholeDocumentStudyEngine.executeOrResume(
                initialLedger = startLedger,
                mode = mode,
                language = language,
                onPersistLedger = { updatedLedger ->
                    runtime.hybridRepo.saveResumableAnalysisCache(
                        AiAnalysisCacheEntity(
                            cacheKey = updatedLedger.ledgerKey,
                            subjectId = task.subjectId,
                            operationType = WholeDocumentStudyEngine.ledgerOperationType(mode),
                            scopeFileId = scopeId.orEmpty(),
                            materialHash = materialHash,
                            focusKey = updatedLedger.scopeKey,
                            languageCode = language.code,
                            title = "${mode.key} - ${updatedLedger.scopeLabel}",
                            resultJson = updatedLedger.toJsonString(),
                            modelUsed = selectedModel.modelId,
                            isComplete = updatedLedger.isFullyCompleted,
                            updatedAtMillis = System.currentTimeMillis()
                        )
                    )
                },
                onProgress = { progress ->
                    val frac = (progress.completedUnits.toFloat() / progress.totalUnits.coerceAtLeast(1))
                        .coerceIn(0.05f, 0.96f)
                    onProgress(
                        progress.statusMessage,
                        frac,
                        progress.completedUnits,
                        progress.totalUnits,
                        ""
                    )
                },
                executeBatch = { unit, unitIndex, totalUnits, priorOutline ->
                    val batchDoc = allFiles.firstOrNull { it.id == unit.documentId }
                    val batchSnapshots = if (batchDoc != null && selectedModel.supportsVision) {
                        val visualPages = unit.pageNumbers.filter { pNum ->
                            val pageRow = allPages.firstOrNull { it.pdfFileId == unit.documentId && it.pageNumber == pNum }
                            pageRow != null && (
                                (pageRow.hasDiagramOrImage && !pageRow.ocrProcessed) ||
                                    pageRow.extractedText.trim().length < 160
                                )
                        }.take(2)
                        visualPages.mapNotNull { pNum ->
                            runCatching { renderSinglePageSnapshot(runtime, batchDoc, pNum) }.getOrNull()
                        }
                    } else {
                        emptyList()
                    }
                    runtime.aiService.generateWholeStudyBatch(
                        mode = mode,
                        subjectTitle = subjectTitle,
                        scopeLabel = studyScope.displayLabel,
                        unit = unit,
                        unitIndex = unitIndex,
                        totalUnits = totalUnits,
                        priorHeadingsOutline = priorOutline,
                        language = language,
                        selectedModel = selectedModel,
                        customMemoryPromptBlock = customMemoryPromptBlock,
                        pageSnapshots = batchSnapshots,
                        auditContext = AiCallAuditContext(
                            documentId = unit.documentId,
                            documentFingerprint = batchDoc?.contentHash.orEmpty(),
                            stage = "WHOLE_STUDY_${mode.key}",
                            pageNumbersCsv = unit.pageNumbers.joinToString(","),
                            batchIndex = unitIndex
                        )
                    )
                },
                synthesizeIntegratedReview = { _, orderedOutline ->
                    runtime.aiService.generateWholeStudyIntegratedRecap(
                        mode = mode,
                        scopeLabel = studyScope.displayLabel,
                        orderedOutline = orderedOutline,
                        language = language,
                        selectedModel = selectedModel,
                        auditContext = AiCallAuditContext(
                            documentId = scopeId.orEmpty(),
                            stage = "WHOLE_STUDY_RECAP_${mode.key}"
                        )
                    )
                },
                repairMissingPages = { unit, missingPages, missingSourceText, _ ->
                    val batchDoc = allFiles.firstOrNull { it.id == unit.documentId }
                    val repairSnapshots = if (batchDoc != null && selectedModel.supportsVision) {
                        missingPages.take(2).mapNotNull { pNum ->
                            runCatching { renderSinglePageSnapshot(runtime, batchDoc, pNum) }.getOrNull()
                        }
                    } else {
                        emptyList()
                    }
                    runtime.aiService.repairWholeStudyMissingPages(
                        mode = mode,
                        subjectTitle = subjectTitle,
                        unit = unit,
                        missingPages = missingPages,
                        missingSourceText = missingSourceText,
                        language = language,
                        selectedModel = selectedModel,
                        pageSnapshots = repairSnapshots,
                        auditContext = AiCallAuditContext(
                            documentId = unit.documentId,
                            documentFingerprint = batchDoc?.contentHash.orEmpty(),
                            stage = "WHOLE_STUDY_PAGE_REPAIR_${mode.key}",
                            pageNumbersCsv = missingPages.joinToString(",")
                        )
                    )
                }
            )

            if (!completedLedger.isFullyCompleted) {
                throw IllegalStateException(
                    if (language == AppLanguage.AR) {
                        "توقفت المعالجة عند الدفعة ${completedLedger.completedUnitsCount + 1} من ${completedLedger.totalUnitsCount}. تم حفظ الدفعات المكتملة للاستئناف."
                    } else {
                        "${com.example.core.uiLabel("Processing stopped at batch", language)} ${completedLedger.completedUnitsCount + 1} ${com.example.core.uiLabel("of", language)} ${completedLedger.totalUnitsCount}. ${com.example.core.uiLabel("Completed batches are saved for resume", language)}."
                    }
                )
            }
            finalContent = completedLedger.mergedMarkdown
            finalUnitsDone = completedLedger.completedUnitsCount
            finalUnitsTotal = completedLedger.totalUnitsCount
        }

        val title = "${mode.key} - ${studyScope.displayLabel}"
        val existingArtifact = runtime.localDb.workspaceLocalDao()
            .observeArtifacts(task.subjectId)
            .first()
            .firstOrNull { it.mode == mode.key }
        runtime.hybridRepo.saveArtifact(
            subjectId = task.subjectId,
            mode = mode.key,
            title = title,
            content = finalContent,
            scopeLabel = studyScope.displayLabel,
            existingArtifactId = existingArtifact?.id
        )

        val focusKey = if (validSelectedTopics.isNotEmpty()) {
            "topics:${validSelectedTopics.map { it.topicId }.sorted().joinToString(",")}"
        } else {
            ""
        }
        val cacheKey = ContentHashUtil.buildAnalysisCacheKey(
            subjectId = task.subjectId,
            operationType = mode.key,
            scopeFileId = scopeId,
            materialHash = materialHash,
            focusKey = focusKey,
            languageCode = com.example.core.learningCacheCode
        )
        runtime.hybridRepo.saveAnalysisCache(
            AiAnalysisCacheEntity(
                cacheKey = cacheKey,
                subjectId = task.subjectId,
                operationType = "STUDY_MODE_${mode.key}",
                scopeFileId = scopeId.orEmpty(),
                materialHash = materialHash,
                focusKey = focusKey,
                languageCode = language.code,
                title = title,
                resultJson = finalContent,
                modelUsed = selectedModel.modelId,
                isComplete = true,
                updatedAtMillis = System.currentTimeMillis()
            )
        )

        val summary = if (language == AppLanguage.AR) {
            "اكتمل توليد وضع الدراسة (${mode.key}) وحفظه بنجاح"
        } else {
            "${com.example.core.uiLabel("Study mode", language)} (${mode.key}) ${com.example.core.uiLabel("generated and saved", language)}"
        }
        return TaskCompletion(
            summaryStage = summary,
            completedItems = finalUnitsDone,
            totalItems = finalUnitsTotal,
            resultReferenceId = mode.key,
            preview = finalContent.take(320)
        )
    }

    private suspend fun renderSinglePageSnapshot(
        runtime: ScholarAiBackgroundRuntime,
        doc: PdfFileEntity,
        pageNumber: Int
    ): PdfPageSnapshot? = withContext(Dispatchers.IO) {
        val file = File(doc.localPath)
        if (!file.exists() || doc.pageCount <= 0) return@withContext null
        val fmt = DocumentFormat.fromStored(doc.docFormat)
        val bmp: Bitmap? = when (fmt) {
            DocumentFormat.IMAGE -> MultiFormatDocumentExtractor.decodeSampledImageBitmap(file, maxDimensionPx = 1152)
            DocumentFormat.PDF -> runtime.pageRenderer.renderPageBitmap(
                file = file,
                pageIndexZeroBased = (pageNumber - 1).coerceIn(0, (doc.pageCount - 1).coerceAtLeast(0)),
                targetWidthPx = 1152,
                useCache = false
            )
            else -> null
        }
        if (bmp == null) return@withContext null
        try {
            val bytes = ByteArrayOutputStream().use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 78, out)
                out.toByteArray()
            }
            if (bytes.isNotEmpty()) PdfPageSnapshot(doc.displayName, pageNumber, bytes) else null
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    private suspend fun buildCompactSnapshots(
        runtime: ScholarAiBackgroundRuntime,
        allFiles: List<PdfFileEntity>,
        scopeFileId: String?,
        maxPages: Int
    ): List<PdfPageSnapshot> {
        val targetFiles = if (scopeFileId != null) allFiles.filter { it.id == scopeFileId } else allFiles
        val out = mutableListOf<PdfPageSnapshot>()
        for (doc in targetFiles) {
            for (p in 1..doc.pageCount.coerceAtLeast(1)) {
                if (out.size >= maxPages) return out
                val snap = runCatching { renderSinglePageSnapshot(runtime, doc, p) }.getOrNull()
                if (snap != null) out += snap
            }
        }
        return out
    }

    private fun parseIntArray(arr: JSONArray?): List<Int> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val v = arr.optInt(i, -1)
                if (v > 0) add(v)
            }
        }
    }

    private fun parseStringArray(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val s = arr.optString(i).trim()
                if (s.isNotBlank()) add(s)
            }
        }
    }

    private suspend fun executeExamBatchGeneration(
        runtime: ScholarAiBackgroundRuntime,
        task: BackgroundTaskEntity,
        payload: JSONObject,
        language: AppLanguage,
        selectedModel: GeminiModelOption,
        onProgress: (String, Float, Int, Int, String) -> Unit
    ): TaskCompletion {
        val isAr = language == AppLanguage.AR
        val examId = payload.optString("examId").trim().ifBlank { task.resultReferenceId.trim() }
        val weakTopics = parseStringArray(payload.optJSONArray("weakTopicsFocus"))
        val singleBatchOnly = payload.optBoolean("singleBatchOnly", false)
        val baseDir = applicationContext.filesDir
        val sessionFile = File(File(baseDir, "interactive_exams"), "$examId.json")

        var session = BatchedInteractiveExamEngine.loadSessionFromFile(sessionFile)
            ?: throw IllegalStateException(
                if (isAr) "ملف جلسة الامتحان غير موجود." else "${com.example.core.uiLabel("Exam session file not found")}."
            )

        // Strict cross-subject safeguard
        if (session.blueprint.subjectId != task.subjectId) {
            throw IllegalStateException("Cross-subject exam mismatch blocked.")
        }

        val subject = runtime.localDb.workspaceLocalDao().getAllSubjectsSnapshot()
            .firstOrNull { it.id == task.subjectId }
        val subjectTitle = subject?.title ?: payload.optString("subjectTitle", "Study Material")
        val subjectFiles = runtime.localDao.getPdfFiles(task.subjectId)
        val bp = session.blueprint

        val validation = BatchedInteractiveExamEngine.validateSourceScope(
            subjectId = task.subjectId,
            scopeFileId = bp.scopeFileId,
            isExplicitAllFiles = bp.isExplicitAllFilesScope || bp.scopeFileId.isNullOrBlank(),
            subjectFiles = subjectFiles
        )
        if (validation !is ExamSourceValidationResult.Valid) {
            val missingMsg = when (validation) {
                is ExamSourceValidationResult.MissingSourceFile ->
                    if (isAr) "تم حذف ملف المصدر الأصلي أو لم يعد متاحاً." else "${com.example.core.uiLabel("The original source file was deleted or is unavailable")}."
                is ExamSourceValidationResult.CrossSubjectMismatch ->
                    if (isAr) "تم حظر تعارض بين المواد لحماية دقة الامتحان." else "${com.example.core.uiLabel("Cross-subject mismatch blocked to protect exam accuracy")}."
                else ->
                    if (isAr) "لا توجد ملفات مصدر متاحة في هذه المادة." else "${com.example.core.uiLabel("No source files available in this subject")}."
            }
            session = session.copy(
                blueprint = bp.copy(
                    generationStatus = ExamGenerationStatus.SOURCE_MISSING.storageKey,
                    lastGenerationError = missingMsg
                ),
                updatedAtMillis = System.currentTimeMillis()
            )
            BatchedInteractiveExamEngine.saveSessionToFile(baseDir, session)
            return TaskCompletion(
                summaryStage = missingMsg,
                completedItems = session.questions.size,
                totalItems = bp.totalTargetQuestions,
                resultReferenceId = examId,
                hasWarnings = true,
                warningMessage = missingMsg,
                canResumeAfterCompletion = false
            )
        }

        val allChunks = com.example.domain.intelligence.SubjectKnowledge(runtime.localDao, runtime.docIntelligenceDao).chunks(task.subjectId)
            .filter { validation.resolvedScopeFileId == null || it.pdfFileId == validation.resolvedScopeFileId }
        if (allChunks.isEmpty()) {
            val msg = if (isAr) "لا توجد مقاطع مفهرسة كافية في المصدر المحدد." else "${com.example.core.uiLabel("No indexed text chunks available for the selected source")}."
            session = session.copy(
                blueprint = bp.copy(
                    generationStatus = ExamGenerationStatus.PARTIAL_WARNING.storageKey,
                    lastGenerationError = msg
                ),
                updatedAtMillis = System.currentTimeMillis()
            )
            BatchedInteractiveExamEngine.saveSessionToFile(baseDir, session)
            return TaskCompletion(
                summaryStage = msg,
                completedItems = session.questions.size,
                totalItems = bp.totalTargetQuestions,
                resultReferenceId = examId,
                hasWarnings = true,
                warningMessage = msg,
                canResumeAfterCompletion = true
            )
        }

        session = session.copy(
            blueprint = bp.copy(
                generationStatus = ExamGenerationStatus.GENERATING.storageKey,
                lastGenerationError = ""
            ),
            updatedAtMillis = System.currentTimeMillis()
        )
        BatchedInteractiveExamEngine.saveSessionToFile(baseDir, session)

        val targetTotal = session.blueprint.totalTargetQuestions
        val startCount = session.questions.size
        val allowedTypes = session.blueprint.allowedQuestionTypes.toSet()
        var subBatchCounter = startCount / BatchedInteractiveExamEngine.SUB_BATCH_MAX_SIZE
        var consecutiveEmpty = 0
        var warningMsg = ""

        val academicLangConfig = runCatching {
            com.example.core.PreferencesRepository(applicationContext).getAcademicLanguageConfigNow()
        }.getOrDefault(com.example.core.AcademicLanguageConfig())

        try {
            while (session.questions.size < targetTotal) {
                currentCoroutineContext().ensureActive()
                val remaining = targetTotal - session.questions.size
                val callTarget = remaining.coerceAtMost(BatchedInteractiveExamEngine.SUB_BATCH_MAX_SIZE)
                val safeApiCount = callTarget.coerceIn(4, 15)

                val windowSize = 18.coerceAtMost(allChunks.size)
                val startOffset = (subBatchCounter * windowSize) % allChunks.size
                val rotatedChunks = (0 until windowSize).map { i -> allChunks[(startOffset + i) % allChunks.size] }
                val suppliedSources = rotatedChunks.map { it.fileName to it.pageNumber }.distinct()

                val difficulty = when (session.blueprint.parsedDifficultyPreset) {
                    ExamDifficultyPreset.EASY -> ExamDifficulty.EASY
                    ExamDifficultyPreset.MEDIUM -> ExamDifficulty.MEDIUM
                    ExamDifficultyPreset.HARD -> ExamDifficulty.HARD
                    ExamDifficultyPreset.MIXED -> when (subBatchCounter % 3) {
                        0 -> ExamDifficulty.MEDIUM
                        1 -> ExamDifficulty.EASY
                        else -> ExamDifficulty.HARD
                    }
                }

                onProgress(
                    if (isAr) "جارٍ توليد الأسئلة ${session.questions.size + 1}..${(session.questions.size + callTarget).coerceAtMost(targetTotal)} من $targetTotal"
                    else "${com.example.core.uiLabel("Generating questions")} ${session.questions.size + 1}..${(session.questions.size + callTarget).coerceAtMost(targetTotal)} ${com.example.core.uiLabel("of")} $targetTotal",
                    (session.questions.size.toFloat() / targetTotal.toFloat()).coerceIn(0.05f, 0.95f),
                    session.questions.size,
                    targetTotal,
                    ""
                )

                val generated = runtime.aiService.generateQuiz(
                    subjectTitle = subjectTitle,
                    pdfSources = emptyList(),
                    pageSnapshots = emptyList(),
                    chunks = rotatedChunks,
                    questionCount = safeApiCount,
                    language = language,
                    selectedModel = selectedModel,
                    difficulty = difficulty,
                    weakTopicsFocus = weakTopics,
                    examLanguage = session.blueprint.examLanguage ?: academicLangConfig.examLanguage,
                    examExplanationLanguage = academicLangConfig.examExplanationLanguage,
                    choiceTypes = allowedTypes,
                    previousQuestions = session.questions.map { it.questionText }
                )
                val mapped = ExamQuestionMapper.mapBatch(
                    generated, examId, session.questions.size + 1, subjectTitle,
                    difficulty, allowedTypes, suppliedSources
                )

                // Reload latest file before appending so concurrent user answers/flags are NEVER overwritten!
                val latestOnDisk = BatchedInteractiveExamEngine.loadSessionFromFile(sessionFile) ?: session
                val beforeSize = latestOnDisk.questions.size
                val updated = BatchedInteractiveExamEngine.appendBatch(latestOnDisk, mapped)
                session = updated
                BatchedInteractiveExamEngine.saveSessionToFile(baseDir, session)

                val added = session.questions.size - beforeSize
                subBatchCounter += 1
                if (added == 0) {
                    consecutiveEmpty += 1
                    if (consecutiveEmpty >= 2) {
                        warningMsg = if (isAr) {
                            "تم حفظ ${session.questions.size} من $targetTotal سؤال. لم تتوفر أسئلة جديدة غير مكررة من المصدر."
                        } else {
                            "${com.example.core.uiLabel("Saved")} ${session.questions.size} ${com.example.core.uiLabel("of")} $targetTotal ${com.example.core.uiLabel("questions. No additional unique questions could be generated from the source")}."
                        }
                        break
                    }
                } else {
                    consecutiveEmpty = 0
                }

                if (singleBatchOnly && (session.questions.size - startCount) >= session.blueprint.batchSize) {
                    break
                }
            }
        } catch (e: CancellationException) {
            val latest = BatchedInteractiveExamEngine.loadSessionFromFile(sessionFile) ?: session
            BatchedInteractiveExamEngine.saveSessionToFile(
                baseDir,
                latest.copy(
                    blueprint = latest.blueprint.copy(
                        generationStatus = ExamGenerationStatus.PAUSED_RETRYABLE.storageKey
                    ),
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            throw e
        } catch (e: Exception) {
            val latest = BatchedInteractiveExamEngine.loadSessionFromFile(sessionFile) ?: session
            val msg = StudyErrorFormatter.formatDetailedError(
                error = e,
                isArabic = isAr,
                hasCustomApiKey = false,
                fallbackAr = "تعذّر توليد دفعة الأسئلة التالية. تم حفظ تقدمك ويمكنك الاستئناف.",
                fallbackEn = "Could not generate the next question batch. Your progress is saved."
            )
            BatchedInteractiveExamEngine.saveSessionToFile(
                baseDir,
                latest.copy(
                    blueprint = latest.blueprint.copy(
                        generationStatus = ExamGenerationStatus.PAUSED_RETRYABLE.storageKey,
                        lastGenerationError = msg
                    ),
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            throw e
        }

        val finalDone = session.questions.size
        val isComplete = finalDone >= targetTotal
        val finalStatus = if (isComplete) ExamGenerationStatus.COMPLETED else ExamGenerationStatus.PARTIAL_WARNING
        session = session.copy(
            blueprint = session.blueprint.copy(
                generationStatus = finalStatus.storageKey,
                lastGenerationError = warningMsg
            ),
            updatedAtMillis = System.currentTimeMillis()
        )
        BatchedInteractiveExamEngine.saveSessionToFile(baseDir, session)

        return TaskCompletion(
            summaryStage = if (isComplete) {
                if (isAr) "اكتمل توليد الامتحان ($finalDone/$targetTotal سؤال)" else "${com.example.core.uiLabel("Exam ready")} ($finalDone/$targetTotal ${com.example.core.uiLabel("questions")})"
            } else {
                warningMsg.ifBlank {
                    if (isAr) "تم توليد $finalDone من $targetTotal سؤال" else "${com.example.core.uiLabel("Generated")} $finalDone ${com.example.core.uiLabel("of")} $targetTotal ${com.example.core.uiLabel("questions")}"
                }
            },
            completedItems = finalDone,
            totalItems = targetTotal,
            resultReferenceId = examId,
            hasWarnings = !isComplete,
            warningMessage = warningMsg,
            canResumeAfterCompletion = !isComplete
        )
    }
}
