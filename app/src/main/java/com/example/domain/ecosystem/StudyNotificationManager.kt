package com.example.domain.ecosystem

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.core.AppLanguage
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object StudyNotificationManager {
    const val CHANNEL_FLASHCARDS = "study_flashcards_channel"
    const val CHANNEL_STUDY_SESSIONS = "study_sessions_channel"
    const val CHANNEL_EXAMS = "study_exams_channel"
    const val CHANNEL_AI_PROCESSING = "study_ai_processing_channel"
    const val CHANNEL_PROFESSOR_PLAYBACK = "study_professor_playback_channel"

    const val NOTIF_ID_FLASHCARDS = 8101
    const val NOTIF_ID_STUDY_SESSION = 8102
    const val NOTIF_ID_DAILY_SUMMARY = 8103
    const val NOTIF_ID_EXAM_BASE = 8200
    const val NOTIF_ID_AI_TASK_BASE = 8300
    const val NOTIF_ID_PROFESSOR_PLAYBACK = 8401

    private const val PREFS_NAME = "study_notification_dedupe"

    fun ensureChannels(context: Context, language: AppLanguage = AppLanguage.EN) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val isAr = language == AppLanguage.AR
        val channels = listOf(
            NotificationChannel(
                CHANNEL_FLASHCARDS,
                if (isAr) "مراجعة البطاقات (SM-2)" else com.example.core.uiLabel("Flashcard Reviews", language),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = if (isAr) "تذكيرات البطاقات المستحقة والمتأخرة"
                else "${com.example.core.uiLabel("Due and overdue SM-2 flashcard review reminders", language)}."
            },
            NotificationChannel(
                CHANNEL_STUDY_SESSIONS,
                if (isAr) "جلسات المذاكرة والملخص اليومي" else com.example.core.uiLabel("Study Sessions & Daily Summary", language),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = if (isAr) "تذكيرات المذاكرة واستئناف الجلسات والملخص اليومي"
                else "${com.example.core.uiLabel("Scheduled study reminders, session resumes, and daily summaries", language)}."
            },
            NotificationChannel(
                CHANNEL_EXAMS,
                if (isAr) "تذكيرات الاختبارات" else com.example.core.uiLabel("Exam Reminders", language),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = if (isAr) "تنبيهات الاختبارات القادمة والمواعيد المجدولة"
                else "${com.example.core.uiLabel("Upcoming exam schedules and preparation alerts", language)}."
            },
            NotificationChannel(
                CHANNEL_AI_PROCESSING,
                if (isAr) "معالجة المستندات بالذكاء الاصطناعي" else com.example.core.uiLabel("AI Document Processing", language),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = if (isAr) "حالة معالجة الملفات واكتمال المهام الطويلة"
                else "${com.example.core.uiLabel("Long-running document ingestion, completion, and retry alerts", language)}."
            },
            NotificationChannel(
                CHANNEL_PROFESSOR_PLAYBACK,
                if (isAr) "تشغيل الأستاذ الذكي" else com.example.core.uiLabel("AI Professor Playback", language),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = if (isAr) "أدوات التحكم في صوت الأستاذ الذكي بالخلفية"
                else "${com.example.core.uiLabel("Ongoing playback controls for AI Professor lessons", language)}."
                setShowBadge(false)
            }
        )
        nm.createNotificationChannels(channels)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun canPostScheduled(
        context: Context,
        prefs: NotificationPreferences,
        dedupeKey: String,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        if (prefs.isInQuietHours(hourOfDay)) return false
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val todayStamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        return sp.getString(dedupeKey, null) != todayStamp
    }

    private fun markPosted(context: Context, dedupeKey: String) {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val todayStamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        sp.edit().putString(dedupeKey, todayStamp).apply()
    }

    fun showFlashcardReminder(
        context: Context,
        prefs: NotificationPreferences,
        language: AppLanguage,
        dueCount: Int,
        overdueCount: Int,
        subjectId: String
    ): Boolean {
        if (!prefs.flashcardRemindersEnabled || (dueCount + overdueCount) <= 0) return false
        val key = "flashcards_due_${dueCount}_${overdueCount}"
        if (!canPostScheduled(context, prefs, key)) return false
        ensureChannels(context, language)
        val isAr = language == AppLanguage.AR

        val title = if (overdueCount > 0) {
            if (isAr) "لديك $overdueCount بطاقة متأخرة للمراجعة" else "$overdueCount ${com.example.core.uiLabel("Overdue Flashcards", language)}"
        } else {
            if (isAr) "حان وقت مراجعة $dueCount بطاقة اليوم" else "$dueCount ${com.example.core.uiLabel("Flashcards Due Today", language)}"
        }
        val body = if (isAr) {
            "مستحقة: $dueCount • متأخرة: $overdueCount — اضغط لبدء جلسة المراجعة بنظام SM-2."
        } else {
            "${com.example.core.uiLabel("Due", language)}: $dueCount • ${com.example.core.uiLabel("Overdue", language)}: $overdueCount — ${com.example.core.uiLabel("tap to start your SM-2 review", language)}."
        }

        val openPending = PendingIntent.getActivity(
            context,
            NOTIF_ID_FLASHCARDS,
            StudyDeepLinkContract.createMainActivityIntent(
                context,
                StudyDeepLinkContract.DeepLinkDestination(
                    target = StudyDeepLinkContract.TARGET_FLASHCARDS,
                    subjectId = subjectId,
                    origin = "notif_flashcards"
                )
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_FLASHCARDS)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .addAction(
                0,
                if (isAr) "ابدأ المراجعة" else com.example.core.uiLabel("Start Review", language),
                openPending
            )
            .build()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
            NotificationManagerCompat.from(context).notify(NOTIF_ID_FLASHCARDS, notification)
            markPosted(context, key)
            return true
        } catch (_: SecurityException) {
            return false
        } catch (_: Throwable) {
            return false
        }
    }

    fun showStudySessionReminder(
        context: Context,
        prefs: NotificationPreferences,
        language: AppLanguage,
        lastDocId: String,
        lastDocTitle: String,
        subjectId: String,
        lastPage: Int
    ): Boolean {
        if (!prefs.studySessionRemindersEnabled) return false
        val key = "study_session_${lastDocId.ifBlank { "general" }}"
        if (!canPostScheduled(context, prefs, key)) return false
        ensureChannels(context, language)
        val isAr = language == AppLanguage.AR

        val title = if (lastDocTitle.isNotBlank()) {
            if (isAr) "استأنف مذاكرتك" else com.example.core.uiLabel("Resume Your Study Session", language)
        } else {
            if (isAr) "وقت جلسة المذاكرة اليومية" else com.example.core.uiLabel("Time for Your Study Session", language)
        }
        val body = if (lastDocTitle.isNotBlank()) {
            if (isAr) "تابع «$lastDocTitle» من صفحة $lastPage"
            else "${com.example.core.uiLabel("Continue", language)} \"$lastDocTitle\" ${com.example.core.uiLabel("from page", language)} $lastPage"
        } else {
            if (isAr) "افتح موادك الدراسية وابدأ جلسة مركّزة."
            else "${com.example.core.uiLabel("Open your materials to start a focused session", language)}."
        }

        val dest = if (lastDocId.isNotBlank()) {
            StudyDeepLinkContract.DeepLinkDestination(
                target = StudyDeepLinkContract.TARGET_DOCUMENT,
                subjectId = subjectId,
                documentId = lastDocId,
                pageNumber = lastPage.coerceAtLeast(1),
                origin = "notif_study_session"
            )
        } else {
            StudyDeepLinkContract.DeepLinkDestination(
                target = StudyDeepLinkContract.TARGET_MATERIALS,
                origin = "notif_study_session"
            )
        }

        val openPending = PendingIntent.getActivity(
            context,
            NOTIF_ID_STUDY_SESSION,
            StudyDeepLinkContract.createMainActivityIntent(context, dest),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_STUDY_SESSIONS)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .addAction(0, if (isAr) "متابعة" else com.example.core.uiLabel("Resume", language), openPending)
            .build()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
            NotificationManagerCompat.from(context).notify(NOTIF_ID_STUDY_SESSION, notification)
            markPosted(context, key)
            return true
        } catch (_: SecurityException) {
            return false
        } catch (_: Throwable) {
            return false
        }
    }

    fun showDailySummaryNotification(
        context: Context,
        prefs: NotificationPreferences,
        language: AppLanguage,
        reviewedToday: Int,
        weeklySessions: Int,
        weakTopic: String?
    ): Boolean {
        if (!prefs.dailySummaryEnabled) return false
        val key = "daily_summary"
        if (!canPostScheduled(context, prefs, key)) return false
        ensureChannels(context, language)
        val isAr = language == AppLanguage.AR

        val title = if (isAr) "ملخص مذاكرتك اليومي" else com.example.core.uiLabel("Daily Study Summary", language)
        val body = buildString {
            if (isAr) {
                append("راجعت $reviewedToday بطاقة اليوم • $weeklySessions جلسات هذا الأسبوع.")
                if (!weakTopic.isNullOrBlank()) append(" ركّز غداً على: $weakTopic")
            } else {
                append("Reviewed $reviewedToday cards today • $weeklySessions sessions this week.")
                if (!weakTopic.isNullOrBlank()) append(" Focus next on: $weakTopic")
            }
        }

        val openPending = PendingIntent.getActivity(
            context,
            NOTIF_ID_DAILY_SUMMARY,
            StudyDeepLinkContract.createMainActivityIntent(
                context,
                StudyDeepLinkContract.DeepLinkDestination(
                    target = StudyDeepLinkContract.TARGET_STUDY_TOOLS,
                    origin = "notif_daily_summary"
                )
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_STUDY_SESSIONS)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .build()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
            NotificationManagerCompat.from(context).notify(NOTIF_ID_DAILY_SUMMARY, notification)
            markPosted(context, key)
            return true
        } catch (_: SecurityException) {
            return false
        } catch (_: Throwable) {
            return false
        }
    }

    fun showExamReminder(
        context: Context,
        prefs: NotificationPreferences,
        language: AppLanguage,
        exam: ExamReminderItem,
        hoursRemaining: Long
    ): Boolean {
        if (!prefs.examRemindersEnabled || !exam.enabled) return false
        val key = "exam_${exam.id}"
        if (!canPostScheduled(context, prefs, key)) return false
        ensureChannels(context, language)
        val isAr = language == AppLanguage.AR
        val safeHours = hoursRemaining.coerceAtLeast(0L)

        val title = if (isAr) "اختبار قريب: ${exam.title}" else "${com.example.core.uiLabel("Upcoming Exam", language)}: ${exam.title}"
        val body = if (isAr) {
            val subjectPart = exam.subjectName.takeIf { it.isNotBlank() }?.let { "$it • " }.orEmpty()
            "${subjectPart}متبقي حوالي $safeHours ساعة — اضغط للاستعداد."
        } else {
            val subjectPart = exam.subjectName.takeIf { it.isNotBlank() }?.let { "$it • " }.orEmpty()
            "${subjectPart}Starts in about $safeHours h — tap to prepare."
        }

        val notifId = NOTIF_ID_EXAM_BASE + (exam.id.hashCode() and 0x7FFF) % 90
        val openPending = PendingIntent.getActivity(
            context,
            notifId,
            StudyDeepLinkContract.createMainActivityIntent(
                context,
                StudyDeepLinkContract.DeepLinkDestination(
                    target = StudyDeepLinkContract.TARGET_EXAM,
                    examId = exam.id,
                    origin = "notif_exam"
                )
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_EXAMS)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .addAction(0, if (isAr) "ابدأ التحضير" else com.example.core.uiLabel("Prepare Now", language), openPending)
            .build()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
            NotificationManagerCompat.from(context).notify(notifId, notification)
            markPosted(context, key)
            return true
        } catch (_: SecurityException) {
            return false
        } catch (_: Throwable) {
            return false
        }
    }

    fun showAiProcessingResultNotification(
        context: Context,
        prefs: NotificationPreferences,
        language: AppLanguage,
        taskKey: String,
        title: String,
        message: String,
        succeeded: Boolean,
        subjectId: String = "",
        documentId: String = ""
    ) {
        if (!prefs.aiProcessingNotificationsEnabled || !hasNotificationPermission(context)) return
        ensureChannels(context, language)
        val isAr = language == AppLanguage.AR
        val notifId = NOTIF_ID_AI_TASK_BASE + (taskKey.hashCode() and 0x7FFF) % 90

        val openPending = PendingIntent.getActivity(
            context,
            notifId,
            StudyDeepLinkContract.createMainActivityIntent(
                context,
                StudyDeepLinkContract.DeepLinkDestination(
                    target = if (documentId.isNotBlank()) StudyDeepLinkContract.TARGET_DOCUMENT else StudyDeepLinkContract.TARGET_MATERIALS,
                    subjectId = subjectId,
                    documentId = documentId,
                    origin = "notif_ai_task"
                )
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_AI_PROCESSING)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(message)
            .setContentIntent(openPending)
            .setAutoCancel(true)

        if (!succeeded) {
            val retryIntent = android.content.Intent(context, StudyNotificationActionReceiver::class.java).apply {
                action = StudyNotificationActionReceiver.ACTION_RETRY_AI_TASK
                putExtra(StudyNotificationActionReceiver.EXTRA_TASK_ID, taskKey)
            }
            val retryPending = PendingIntent.getBroadcast(
                context,
                notifId + 1000,
                retryIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, if (isAr) "إعادة المحاولة" else com.example.core.uiLabel("Retry", language), retryPending)
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            NotificationManagerCompat.from(context).notify(notifId, builder.build())
        } catch (_: SecurityException) {
            // Permission revoked concurrently; skip notification.
        } catch (_: Throwable) {
            // Ignore notification delivery failures.
        }
    }
}
