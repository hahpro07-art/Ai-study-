package com.example.data.backup

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException

/**
 * WorkManager background worker executing safe incremental cloud backups.
 * Retries transient network errors with exponential backoff (up to 3 attempts)
 * and stops cleanly if the user signed out, disconnected Drive, or needs Drive re-authorization.
 */
class ScholarAIBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        private const val TAG = "ScholarAI_BackupWorker"
        private const val MAX_RETRY_ATTEMPTS = 3
    }

    override suspend fun doWork(): Result {
        com.example.core.configureAppCheck(applicationContext, null)
        val reason = inputData.getString(BackupScheduler.KEY_TRIGGER_REASON) ?: "background"
        Log.i(TAG, "Starting background cloud backup work (reason=$reason, attempt=$runAttemptCount)")
        return try {
            val manager = ScholarAIBackupManager.getInstance(applicationContext)
            when (val outcome = manager.executeScheduledBackgroundBackup(reason)) {
                BackgroundBackupOutcome.SUCCESS,
                BackgroundBackupOutcome.SKIPPED_NOT_APPLICABLE -> Result.success()

                BackgroundBackupOutcome.RETRYABLE_FAILURE -> {
                    if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
                        Log.w(TAG, "Transient background backup error; requesting WorkManager retry.")
                        Result.retry()
                    } else {
                        Log.e(TAG, "Background backup exceeded max retry attempts ($MAX_RETRY_ATTEMPTS).")
                        Result.failure()
                    }
                }

                BackgroundBackupOutcome.AUTH_OR_PERMANENT_FAILURE -> {
                    Log.w(TAG, "Background backup stopped: authorization or ownership guard triggered.")
                    Result.failure()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected backup worker error: ${e.javaClass.simpleName}: ${e.message}")
            if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.failure()
        }
    }
}
