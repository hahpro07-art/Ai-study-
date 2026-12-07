package com.example.domain.background

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles the notification "Safe Cancel" action for running ScholarAI background tasks.
 * Cancels the active WorkManager job cleanly while preserving all committed Room checkpoints.
 */
class BackgroundTaskActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_CANCEL_TASK) return
        val taskId = intent.getStringExtra(EXTRA_TASK_ID)?.trim().orEmpty()
        if (taskId.isBlank()) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                BackgroundTaskCoordinator.cancelTask(appContext, taskId)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_CANCEL_TASK = "com.example.domain.background.ACTION_CANCEL_TASK"
        const val EXTRA_TASK_ID = "com.example.domain.background.EXTRA_TASK_ID"
    }
}
