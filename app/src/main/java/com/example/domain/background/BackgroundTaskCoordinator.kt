package com.example.domain.background

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.core.AppLanguage
import com.example.data.local.BackgroundTaskEntity
import com.example.data.local.BackgroundTaskStatus
import com.example.data.local.StudyLocalDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class BackgroundRetryDecision {
    RETRY_BACKOFF,
    FAIL_TERMINAL
}

data class BackgroundTaskRequest(
    val ownerUserId: String,
    val taskType: String,
    val subjectId: String,
    val documentId: String,
    val documentName: String,
    val scopeKey: String,
    val titleAr: String,
    val titleEn: String,
    val initialStageAr: String,
    val initialStageEn: String,
    val pageRangeCsv: String = "",
    val payloadJson: String = "{}",
    val totalItems: Int = 0,
    val requiresNetwork: Boolean = true,
    val maxRetries: Int = 3
)

data class EnqueueTaskResult(
    val taskId: String,
    val uniqueWorkKey: String,
    val attachedToExisting: Boolean
)

/**
 * Coordinates persistent WorkManager scheduling, deduplication, safe cancellation,
 * checkpoint-aware resume, retry classification, and honest Force-Stop / process-kill reconciliation.
 */
object BackgroundTaskCoordinator {

    const val TAG_SCHOLARAI_BG_TASK = "scholarai_bg_task"
    const val KEY_TASK_ID = "task_id"

    private const val STALE_PENDING_GRACE_MS = 10_000L
    private const val TERMINAL_RETENTION_MS = 14L * 24L * 60L * 60L * 1000L
    private val enqueueMutex = Mutex()

    fun buildUniqueWorkKey(
        ownerUserId: String,
        taskType: String,
        subjectId: String,
        documentId: String,
        scopeKey: String
    ): String {
        val safeOwner = ownerUserId.ifBlank { "local_guest" }
        val safeScope = scopeKey.trim().ifBlank { "default" }
        return listOf(safeOwner, taskType, subjectId, documentId, safeScope)
            .joinToString("|")
            .take(180)
    }

    /**
     * Pure-Kotlin retry policy classifier preventing infinite retry loops on fatal errors
     * while allowing bounded exponential backoff on transient network / 429 / 5xx failures.
     */
    fun classifyErrorForRetry(
        errorMessage: String,
        retryCount: Int,
        maxRetries: Int
    ): BackgroundRetryDecision {
        if (retryCount >= maxRetries.coerceAtLeast(0)) {
            return BackgroundRetryDecision.FAIL_TERMINAL
        }
        val normalized = errorMessage.lowercase()

        // A real App Check rejection can be caused by an expired or temporarily unavailable
        // attestation. Allow one backed-off refresh only; persistent rejection remains terminal.
        val appCheckRejection = listOf("app check", "appcheck", "firebase token", "attestation")
            .any { normalized.contains(it) }
        val permanentAppCheck = listOf("not configured", "not registered", "unregistered", "missing recaptcha")
            .any { normalized.contains(it) }
        if (appCheckRejection) {
            return if (!permanentAppCheck && retryCount == 0) BackgroundRetryDecision.RETRY_BACKOFF
            else BackgroundRetryDecision.FAIL_TERMINAL
        }

        // Fatal non-retryable errors: invalid auth/key, quota/billing exhaustion, missing local source, invalid request
        val fatalMarkers = listOf(
            "401", "403", "unauthorized", "permission_denied", "permission denied",
            "api_key_invalid", "api key not valid", "invalid api key",
            "quota", "billing", "resource_exhausted", "daily limit", "exhausted",
            "400", "invalid_argument", "bad request",
            "missing on disk", "file not found", "no such file", "document not found",
            "could not render", "corrupted pdf", "outofmemory"
        )
        if (fatalMarkers.any { normalized.contains(it) }) {
            return BackgroundRetryDecision.FAIL_TERMINAL
        }

        // Transient retryable errors: connectivity loss, DNS, socket, timeouts, rate spikes, 5xx
        val transientMarkers = listOf(
            "offline", "no internet", "network", "unable to resolve host", "unknownhost",
            "socket", "timeout", "timed out", "connection reset", "connection aborted",
            "broken pipe", "eof", "502", "503", "504", "500", "unavailable",
            "temporarily", "429", "rate limit", "too many requests", "try again"
        )
        return if (transientMarkers.any { normalized.contains(it) }) {
            BackgroundRetryDecision.RETRY_BACKOFF
        } else {
            BackgroundRetryDecision.FAIL_TERMINAL
        }
    }

    /**
     * Pure-Kotlin reconciliation for active Room tasks against current WorkManager states.
     *
     * Honest Android platform behavior:
     * If the user Force Stops ScholarAI in Android Settings or the OS permanently drops
     * a job, WorkManager clears or marks the work dead while Room still shows RUNNING/QUEUED.
     * On next app launch, those stale records are transitioned honestly to FAILED with
     * `canResume = true` so the student can resume cleanly from saved checkpoints.
     */
    fun reconcileStaleTasks(
        activeDbTasks: List<BackgroundTaskEntity>,
        workStatesByUniqueKey: Map<String, WorkInfo.State?>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<BackgroundTaskEntity> {
        val updates = mutableListOf<BackgroundTaskEntity>()
        for (task in activeDbTasks) {
            if (!task.isActive) continue
            val wmState = workStatesByUniqueKey[task.uniqueWorkKey]
            val isWorkAlive = wmState == WorkInfo.State.ENQUEUED ||
                wmState == WorkInfo.State.RUNNING ||
                wmState == WorkInfo.State.BLOCKED
            if (isWorkAlive) continue

            // Avoid racing a brand-new task that was inserted milliseconds before WorkManager registered it
            if (wmState == null && (nowMillis - task.updatedAtMillis) < STALE_PENDING_GRACE_MS) {
                continue
            }

            if (wmState == WorkInfo.State.SUCCEEDED) {
                updates += task.copy(
                    status = BackgroundTaskStatus.COMPLETED,
                    progressFraction = 1f,
                    canCancel = false,
                    canRetry = false,
                    canResume = false,
                    updatedAtMillis = nowMillis
                )
            } else {
                val reason = "توقفت المهمة من النظام (إيقاف إجباري أو إنهاء العملية). تم حفظ كل التقدم والدفعات المكتملة ويمكنك الاستئناف الآن."
                updates += task.copy(
                    status = BackgroundTaskStatus.FAILED,
                    currentStage = "متوقفة — جاهزة للاستئناف من آخر نقطة حفظ",
                    errorMessage = reason,
                    canCancel = false,
                    canRetry = true,
                    canResume = true,
                    updatedAtMillis = nowMillis
                )
            }
        }
        return updates
    }

    /**
     * Enqueues a unique WorkManager foreground task or attaches to an already-active one
     * so repeated taps never spawn duplicate workers or duplicate AI bills.
     */
    suspend fun enqueueOrAttachTask(
        context: Context,
        request: BackgroundTaskRequest,
        language: AppLanguage = AppLanguage.AR
    ): EnqueueTaskResult = withContext(Dispatchers.IO) {
        enqueueMutex.withLock {
        val appContext = context.applicationContext
        val dao = StudyLocalDatabase.getInstance(appContext).backgroundTaskDao()
        val workManager = WorkManager.getInstance(appContext)
        val uniqueKey = buildUniqueWorkKey(
            ownerUserId = request.ownerUserId,
            taskType = request.taskType,
            subjectId = request.subjectId,
            documentId = request.documentId,
            scopeKey = request.scopeKey
        )

        // Check for existing active task + verify WorkManager still knows it is alive
        val existingActive = dao.getActiveTaskByUniqueKey(
            ownerUserId = request.ownerUserId.ifBlank { "local_guest" },
            uniqueWorkKey = uniqueKey
        )
        if (existingActive != null) {
            val existingInfos = runCatching {
                workManager.getWorkInfosForUniqueWork(uniqueKey).get()
            }.getOrDefault(emptyList())
            val isAlive = existingInfos.any {
                it.state == WorkInfo.State.ENQUEUED ||
                    it.state == WorkInfo.State.RUNNING ||
                    it.state == WorkInfo.State.BLOCKED
            }
            if (isAlive) {
                return@withContext EnqueueTaskResult(
                    taskId = existingActive.taskId,
                    uniqueWorkKey = uniqueKey,
                    attachedToExisting = true
                )
            } else {
                // Stale DB row from previous OS kill/Force Stop -> reconcile before re-enqueueing
                dao.updateTaskState(
                    taskId = existingActive.taskId,
                    status = BackgroundTaskStatus.FAILED,
                    stage = existingActive.currentStage,
                    progressFraction = existingActive.progressFraction,
                    errorMessage = "تم استبدال مهمة متوقفة بمهمة جديدة من آخر نقطة حفظ.",
                    retryCount = existingActive.retryCount,
                    canCancel = false,
                    canRetry = true,
                    canResume = true,
                    resultReferenceId = existingActive.resultReferenceId
                )
            }
        }

        val now = System.currentTimeMillis()
        val taskId = "bgtask_${now}_${UUID.randomUUID().toString().take(8)}"
        val entity = BackgroundTaskEntity(
            taskId = taskId,
            uniqueWorkKey = uniqueKey,
            taskType = request.taskType,
            ownerUserId = request.ownerUserId.ifBlank { "local_guest" },
            subjectId = request.subjectId,
            documentId = request.documentId,
            documentName = request.documentName,
            titleAr = request.titleAr,
            titleEn = request.titleEn,
            pageRangeCsv = request.pageRangeCsv,
            payloadJson = request.payloadJson,
            status = BackgroundTaskStatus.QUEUED,
            currentStage = if (language == AppLanguage.AR) request.initialStageAr else request.initialStageEn,
            progressFraction = 0.02f,
            completedItems = 0,
            totalItems = request.totalItems,
            startedAtMillis = now,
            updatedAtMillis = now,
            errorMessage = "",
            retryCount = 0,
            maxRetries = request.maxRetries,
            canCancel = true,
            canRetry = false,
            canResume = false,
            resultReferenceId = "",
            partialOutputPreview = "",
            isDismissedFromBanner = false
        )
        dao.upsertTask(entity)

        enqueueWorkRequest(
            workManager = workManager,
            taskId = taskId,
            uniqueKey = uniqueKey,
            requiresNetwork = request.requiresNetwork,
            policy = ExistingWorkPolicy.REPLACE
        )

        EnqueueTaskResult(
            taskId = taskId,
            uniqueWorkKey = uniqueKey,
            attachedToExisting = false
        )
        }
    }

    /**
     * Reconciles active tasks on app launch so Force-Stopped or OS-killed jobs are honestly
     * surfaced as resumable instead of stuck indefinitely in RUNNING.
     */
    suspend fun reconcileInterruptedTasksOnAppStart(
        context: Context,
        ownerUserId: String
    ) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val safeOwner = ownerUserId.ifBlank { "local_guest" }
        val dao = StudyLocalDatabase.getInstance(appContext).backgroundTaskDao()
        val workManager = WorkManager.getInstance(appContext)
        val activeTasks = dao.getAllActiveTasksForOwner(safeOwner)
        if (activeTasks.isNotEmpty()) {
            val stateMap = mutableMapOf<String, WorkInfo.State?>()
            activeTasks.map { it.uniqueWorkKey }.distinct().forEach { key ->
                val infos = runCatching {
                    workManager.getWorkInfosForUniqueWork(key).get()
                }.getOrDefault(emptyList())
                val bestState = infos.firstOrNull {
                    it.state == WorkInfo.State.RUNNING ||
                        it.state == WorkInfo.State.ENQUEUED ||
                        it.state == WorkInfo.State.BLOCKED
                }?.state ?: infos.firstOrNull()?.state
                stateMap[key] = bestState
            }
            val staleUpdates = reconcileStaleTasks(activeTasks, stateMap)
            staleUpdates.forEach { updated ->
                dao.upsertTask(updated)
            }
        }
        // Recover old automatic import jobs once, never user-cancelled work or a superseded task.
        val recent = dao.getTasksForOwner(safeOwner)
        for (task in recent.sortedByDescending { it.updatedAtMillis }.distinctBy { it.documentId }) {
            if (task.taskType != com.example.data.local.BackgroundTaskType.KNOWLEDGE_MAP_INDEX ||
                task.status != BackgroundTaskStatus.FAILED || task.documentId.isBlank() ||
                task.isDismissedFromBanner || !task.canResume ||
                !task.errorMessage.contains("Firebase App Check", ignoreCase = true) ||
                !task.errorMessage.contains("Huawei", ignoreCase = true) ||
                runCatching { org.json.JSONObject(task.payloadJson).optBoolean("forceRebuild", false) }
                    .getOrDefault(true)) continue
            val source = StudyLocalDatabase.getInstance(appContext).studyLocalDao().getPdfFileById(task.documentId)
            if (source != null && !source.isTrashed && source.subjectId == task.subjectId &&
                java.io.File(source.localPath).isFile) {
                retryOrResumeTask(appContext, task.taskId)
            }
        }
        runCatching {
            dao.pruneOldTerminalTasks(
                ownerUserId = safeOwner,
                olderThanMillis = System.currentTimeMillis() - TERMINAL_RETENTION_MS
            )
        }
    }

    /**
     * Safely cancels an active WorkManager task while preserving ALL already-saved checkpoints,
     * pages, OCR results, and Knowledge Base entries.
     */
    suspend fun cancelTask(context: Context, taskId: String) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val dao = StudyLocalDatabase.getInstance(appContext).backgroundTaskDao()
        val task = dao.getTaskById(taskId) ?: return@withContext
        val workManager = WorkManager.getInstance(appContext)

        // Update Room first so worker observes CANCELLED status cleanly when stopping
        dao.updateTaskState(
            taskId = task.taskId,
            status = BackgroundTaskStatus.CANCELLED,
            stage = "تم الإيقاف الآمن — تم حفظ كل التقدم المكتمل",
            progressFraction = task.progressFraction,
            errorMessage = "",
            retryCount = task.retryCount,
            canCancel = false,
            canRetry = true,
            canResume = true,
            resultReferenceId = task.resultReferenceId
        )
        runCatching { workManager.cancelUniqueWork(task.uniqueWorkKey) }
    }

    /**
     * Resumes or retries a failed/cancelled/interrupted task from its saved Room checkpoints,
     * guaranteeing no duplicate running task for the same unique key.
     */
    suspend fun retryOrResumeTask(
        context: Context,
        taskId: String,
        language: AppLanguage = AppLanguage.AR
    ): Boolean = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val dao = StudyLocalDatabase.getInstance(appContext).backgroundTaskDao()
        val task = dao.getTaskById(taskId) ?: return@withContext false
        val workManager = WorkManager.getInstance(appContext)

        // Never spawn duplicate work if another active instance exists for the same uniqueWorkKey
        val activeSibling = dao.getActiveTaskByUniqueKey(task.ownerUserId, task.uniqueWorkKey)
        if (activeSibling != null && activeSibling.taskId != task.taskId) {
            val infos = runCatching {
                workManager.getWorkInfosForUniqueWork(task.uniqueWorkKey).get()
            }.getOrDefault(emptyList())
            val alive = infos.any {
                it.state == WorkInfo.State.ENQUEUED ||
                    it.state == WorkInfo.State.RUNNING ||
                    it.state == WorkInfo.State.BLOCKED
            }
            if (alive) return@withContext false
        }

        val resumed = task.copy(
            status = BackgroundTaskStatus.QUEUED,
            currentStage = if (language == AppLanguage.AR) {
                "جارٍ الاستئناف من آخر نقطة حفظ..."
            } else {
                "Resuming from last saved checkpoint..."
            },
            errorMessage = "",
            retryCount = 0,
            canCancel = true,
            canRetry = false,
            canResume = false,
            isDismissedFromBanner = false,
            updatedAtMillis = System.currentTimeMillis()
        )
        dao.upsertTask(resumed)

        enqueueWorkRequest(
            workManager = workManager,
            taskId = resumed.taskId,
            uniqueKey = resumed.uniqueWorkKey,
            requiresNetwork = true,
            policy = ExistingWorkPolicy.REPLACE
        )
        true
    }

    /**
     * Dismisses a task card from the quick banner/list WITHOUT EVER cancelling active WorkManager work.
     */
    suspend fun dismissTaskFromBanner(context: Context, taskId: String) = withContext(Dispatchers.IO) {
        val dao = StudyLocalDatabase.getInstance(context.applicationContext).backgroundTaskDao()
        dao.dismissTaskFromBanner(taskId)
    }

    private fun enqueueWorkRequest(
        workManager: WorkManager,
        taskId: String,
        uniqueKey: String,
        requiresNetwork: Boolean,
        policy: ExistingWorkPolicy
    ) {
        val constraints = Constraints.Builder()
            .apply {
                if (requiresNetwork) {
                    setRequiredNetworkType(NetworkType.CONNECTED)
                }
            }
            .build()

        val inputData = Data.Builder()
            .putString(KEY_TASK_ID, taskId)
            .build()

        val workRequest = OneTimeWorkRequestBuilder<ScholarAiLongTaskWorker>()
            .setInputData(inputData)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.SECONDS)
            .addTag(TAG_SCHOLARAI_BG_TASK)
            .addTag("task:$taskId")
            .build()

        workManager.enqueueUniqueWork(uniqueKey, policy, workRequest)
    }
}
