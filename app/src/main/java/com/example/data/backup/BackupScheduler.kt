package com.example.data.backup

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

/**
 * Schedules automatic, debounced, and periodic background backups using Android WorkManager.
 * Respects user Wi-Fi-only preferences, battery/network constraints, and exponential backoff retries.
 */
object BackupScheduler {
    private const val TAG = "ScholarAI_BackupSched"
    private const val WORK_IMMEDIATE = "scholarai_cloud_backup_immediate"
    private const val WORK_DEBOUNCED = "scholarai_cloud_backup_debounced"
    private const val WORK_PERIODIC = "scholarai_cloud_backup_periodic"

    const val KEY_TRIGGER_REASON = "trigger_reason"
    private const val DEBOUNCE_DELAY_SECONDS = 45L

    private fun buildConstraints(wifiOnly: Boolean): Constraints = Constraints.Builder()
        .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(false)
        .build()

    fun enqueueImmediateBackup(
        context: Context,
        wifiOnly: Boolean = false,
        reason: String = "immediate",
        replaceExisting: Boolean = false,
        expedited: Boolean = false
    ) {
        runCatching {
            val builder = OneTimeWorkRequestBuilder<ScholarAIBackupWorker>()
                .setConstraints(buildConstraints(wifiOnly))
                .setInputData(workDataOf(KEY_TRIGGER_REASON to reason))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            if (expedited) {
                builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            }
            val request = builder.build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(
                    WORK_IMMEDIATE,
                    if (replaceExisting) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                    request
                )
            Log.i(TAG, "Enqueued immediate cloud backup (reason=$reason, wifiOnly=$wifiOnly, expedited=$expedited)")
        }.onFailure { e ->
            Log.w(TAG, "Unable to enqueue immediate backup: ${e.javaClass.simpleName}")
        }
    }

    /**
     * Debounces rapid study edits (annotations, tutor messages, quiz answers) into a single
     * incremental background backup 45 seconds after the latest change.
     */
    fun scheduleDebouncedChangeBackup(
        context: Context,
        wifiOnly: Boolean
    ) {
        runCatching {
            val request = OneTimeWorkRequestBuilder<ScholarAIBackupWorker>()
                .setConstraints(buildConstraints(wifiOnly))
                .setInitialDelay(DEBOUNCE_DELAY_SECONDS, TimeUnit.SECONDS)
                .setInputData(workDataOf(KEY_TRIGGER_REASON to "change_debounced"))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(WORK_DEBOUNCED, ExistingWorkPolicy.REPLACE, request)
            Log.d(TAG, "Scheduled debounced change backup (${DEBOUNCE_DELAY_SECONDS}s delay, wifiOnly=$wifiOnly)")
        }.onFailure { e ->
            Log.w(TAG, "Unable to schedule debounced backup: ${e.javaClass.simpleName}")
        }
    }

    fun syncPeriodicBackupSchedule(
        context: Context,
        enabled: Boolean,
        frequency: BackupFrequency,
        wifiOnly: Boolean
    ) {
        runCatching {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (!enabled || frequency == BackupFrequency.MANUAL_ONLY) {
                wm.cancelUniqueWork(WORK_PERIODIC)
                wm.cancelUniqueWork(WORK_DEBOUNCED)
                Log.i(TAG, "Cancelled automatic periodic backups (enabled=$enabled, frequency=${frequency.key})")
                return
            }

            val intervalHours = when (frequency) {
                BackupFrequency.ON_CHANGES -> 24L // Daily safety net in addition to debounced change triggers
                BackupFrequency.DAILY -> 24L
                BackupFrequency.WEEKLY -> 24L * 7L
                BackupFrequency.MANUAL_ONLY -> return
            }

            val periodicRequest = PeriodicWorkRequestBuilder<ScholarAIBackupWorker>(
                repeatInterval = intervalHours,
                repeatIntervalTimeUnit = TimeUnit.HOURS
            )
                .setConstraints(buildConstraints(wifiOnly))
                .setInputData(workDataOf(KEY_TRIGGER_REASON to "periodic_${frequency.key.lowercase()}"))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .build()

            wm.enqueueUniquePeriodicWork(
                WORK_PERIODIC,
                ExistingPeriodicWorkPolicy.UPDATE,
                periodicRequest
            )
            Log.i(TAG, "Synced periodic backup schedule (every ${intervalHours}h, wifiOnly=$wifiOnly)")
        }.onFailure { e ->
            Log.w(TAG, "Unable to sync periodic backup schedule: ${e.javaClass.simpleName}")
        }
    }

    fun cancelAllScheduledBackups(context: Context) {
        runCatching {
            val wm = WorkManager.getInstance(context.applicationContext)
            wm.cancelUniqueWork(WORK_IMMEDIATE)
            wm.cancelUniqueWork(WORK_DEBOUNCED)
            wm.cancelUniqueWork(WORK_PERIODIC)
            Log.i(TAG, "Cancelled all scheduled cloud backups.")
        }
    }
}
