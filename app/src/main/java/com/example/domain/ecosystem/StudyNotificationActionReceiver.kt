package com.example.domain.ecosystem

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.domain.background.BackgroundTaskCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class StudyNotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appContext = context.applicationContext
        when (action) {
            ACTION_RETRY_AI_TASK -> {
                val taskId = intent.getStringExtra(EXTRA_TASK_ID).orEmpty()
                if (taskId.isBlank()) return
                val pending = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        runCatching { BackgroundTaskCoordinator.retryOrResumeTask(appContext, taskId) }
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_RETRY_AI_TASK = "com.example.domain.ecosystem.ACTION_RETRY_AI_TASK"
        const val EXTRA_TASK_ID = "extra_task_id"
    }
}
