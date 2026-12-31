package com.example.domain.background

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ForegroundInfo
import com.example.MainActivity
import com.example.R
import com.example.core.AppLanguage
import com.example.data.local.BackgroundTaskEntity
import com.example.data.local.BackgroundTaskStatus

/**
 * Manages foreground progress notifications and completion/failure notifications
 * for ScholarAI background tasks.
 *
 * Security & privacy guarantee:
 * - Never includes API keys, tokens, or private document excerpts in notifications.
 * - Gracefully handles denied POST_NOTIFICATIONS permission on Android 13+ without crashing.
 */
object BackgroundTaskNotificationHelper {

    const val CHANNEL_PROGRESS_ID = "scholarai_bg_tasks"
    const val CHANNEL_TERMINAL_ID = "scholarai_bg_done"

    const val EXTRA_OPEN_TASK_ID = "com.example.extra.OPEN_TASK_ID"
    const val EXTRA_OPEN_TASK_SUBJECT_ID = "com.example.extra.OPEN_TASK_SUBJECT_ID"
    const val EXTRA_OPEN_TASK_DOC_ID = "com.example.extra.OPEN_TASK_DOC_ID"
    const val EXTRA_OPEN_TASK_PAGE = "com.example.extra.OPEN_TASK_PAGE"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val progressChannel = NotificationChannel(
            CHANNEL_PROGRESS_ID,
            "KNOWRA Background Tasks",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Live progress for topics, document reading and explanations."
            setShowBadge(false)
        }
        val terminalChannel = NotificationChannel(
            CHANNEL_TERMINAL_ID,
            "KNOWRA Task Results",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Completion and status alerts for KNOWRA background tasks."
        }
        manager.createNotificationChannel(progressChannel)
        manager.createNotificationChannel(terminalChannel)
    }

    private fun modernTaskLabel(value: String, language: AppLanguage): String =
        value.replace("Knowledge Base", com.example.core.uiLabel("Topics", language), ignoreCase = true)
            .replace("قاعدة المعرفة", "المواضيع")
            .replace("تجميع كل مقاطع الموضوع من المستند", "شرح الموضوع")

    fun progressNotificationId(taskId: String): Int {
        return 12000 + ((taskId.hashCode() and 0x7FFFFFFF) % 7000)
    }

    fun terminalNotificationId(taskId: String): Int {
        return 20000 + ((taskId.hashCode() and 0x7FFFFFFF) % 7000)
    }

    fun createForegroundInfo(
        context: Context,
        taskId: String,
        title: String,
        stageText: String,
        progressPercent: Int,
        subjectId: String,
        documentId: String,
        pageNumber: Int?,
        language: AppLanguage
    ): ForegroundInfo {
        ensureChannels(context)
        val notification = buildProgressNotification(
            context = context,
            taskId = taskId,
            title = title,
            stageText = stageText,
            progressPercent = progressPercent,
            subjectId = subjectId,
            documentId = documentId,
            pageNumber = pageNumber,
            language = language
        )
        val notifId = progressNotificationId(taskId)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                notifId,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(notifId, notification)
        }
    }

    fun buildProgressNotification(
        context: Context,
        taskId: String,
        title: String,
        stageText: String,
        progressPercent: Int,
        subjectId: String,
        documentId: String,
        pageNumber: Int?,
        language: AppLanguage
    ): Notification {
        val openPendingIntent = buildOpenAppPendingIntent(
            context = context,
            requestCode = progressNotificationId(taskId),
            taskId = taskId,
            subjectId = subjectId,
            documentId = documentId,
            pageNumber = pageNumber
        )

        val cancelIntent = Intent(context, BackgroundTaskActionReceiver::class.java).apply {
            action = BackgroundTaskActionReceiver.ACTION_CANCEL_TASK
            putExtra(BackgroundTaskActionReceiver.EXTRA_TASK_ID, taskId)
        }
        val cancelPendingIntent = PendingIntent.getBroadcast(
            context,
            progressNotificationId(taskId) + 1,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val clampedPct = progressPercent.coerceIn(0, 100)
        val safeTitle = modernTaskLabel(title, language).trim().ifBlank { "KNOWRA" }.take(80)
        val safeStage = modernTaskLabel(stageText, language).trim().ifBlank {
            if (language == AppLanguage.AR) "جارٍ المعالجة في الخلفية..." else "${com.example.core.uiLabel("Processing in background", language)}..."
        }.take(140)
        val cancelLabel = if (language == AppLanguage.AR) "إيقاف آمن" else com.example.core.uiLabel("Safe Cancel", language)

        return NotificationCompat.Builder(context, CHANNEL_PROGRESS_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(safeTitle)
            .setContentText(safeStage)
            .setStyle(NotificationCompat.BigTextStyle().bigText(safeStage))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(100, clampedPct, clampedPct <= 0)
            .setContentIntent(openPendingIntent)
            .addAction(0, cancelLabel, cancelPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()
    }

    fun postTerminalNotification(
        context: Context,
        task: BackgroundTaskEntity,
        language: AppLanguage
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val isCompleted = task.status == BackgroundTaskStatus.COMPLETED
        val isCompletedWithWarnings = task.status == BackgroundTaskStatus.COMPLETED_WITH_WARNINGS
        val isCancelled = task.status == BackgroundTaskStatus.CANCELLED
        val title = when {
            isCompleted -> if (language == AppLanguage.AR) "اكتملت المهمة: ${task.titleAr.ifBlank { task.titleEn }}" else "${com.example.core.uiLabel("Completed", language)}: ${task.titleEn.ifBlank { task.titleAr }}"
            isCompletedWithWarnings -> if (language == AppLanguage.AR) "مكتملة مع تحذيرات: ${task.titleAr.ifBlank { task.titleEn }}" else "${com.example.core.uiLabel("Completed with warnings", language)}: ${task.titleEn.ifBlank { task.titleAr }}"
            isCancelled -> if (language == AppLanguage.AR) "تم إيقاف المهمة مع حفظ التقدم" else com.example.core.uiLabel("Task paused — progress saved", language)
            else -> if (language == AppLanguage.AR) "توقفت المهمة: ${task.titleAr.ifBlank { task.titleEn }}" else "${com.example.core.uiLabel("Task stopped", language)}: ${task.titleEn.ifBlank { task.titleAr }}"
        }.let { modernTaskLabel(it, language) }.take(85)

        val body = when {
            isCompleted -> task.currentStage.ifBlank {
                if (language == AppLanguage.AR) "اضغط لفتح النتيجة مباشرة داخل KNOWRA." else "${com.example.core.uiLabel("Tap to open the saved result in KNOWRA", language)}."
            }
            isCompletedWithWarnings -> task.currentStage.ifBlank {
                if (language == AppLanguage.AR) "الأجزاء الجاهزة متاحة للبحث؛ بعض الصفحات تحتاج مراجعة أو استئناف." else "${com.example.core.uiLabel("Ready pages are searchable; some pages need review or resume", language)}."
            }
            isCancelled -> if (language == AppLanguage.AR) {
                "تم حفظ الصفحات والدفعات المكتملة. افتح المستند للمتابعة."
            } else {
                "${com.example.core.uiLabel("Completed pages and checkpoints are saved. Open the document to continue", language)}."
            }
            else -> task.errorMessage.ifBlank {
                if (language == AppLanguage.AR) "افتح المستند للمتابعة أو إعادة المحاولة." else "${com.example.core.uiLabel("Open the document to continue or try again", language)}."
            }
        }.let { modernTaskLabel(it, language) }.take(180)

        val openPendingIntent = buildOpenAppPendingIntent(
            context = context,
            requestCode = terminalNotificationId(task.taskId),
            taskId = task.taskId,
            subjectId = task.subjectId,
            documentId = task.documentId,
            pageNumber = task.primaryPageNumber
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_TERMINAL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(openPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        try {
            NotificationManagerCompat.from(context).notify(
                terminalNotificationId(task.taskId),
                notification
            )
        } catch (_: SecurityException) {
            // Permission revoked concurrently; skip notification.
        } catch (_: Throwable) {
            // Notification delivery failure should not crash background task completion.
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun buildOpenAppPendingIntent(
        context: Context,
        requestCode: Int,
        taskId: String,
        subjectId: String,
        documentId: String,
        pageNumber: Int?
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TASK_ID, taskId)
            putExtra(EXTRA_OPEN_TASK_SUBJECT_ID, subjectId)
            putExtra(EXTRA_OPEN_TASK_DOC_ID, documentId)
            if (pageNumber != null && pageNumber > 0) {
                putExtra(EXTRA_OPEN_TASK_PAGE, pageNumber)
            }
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
