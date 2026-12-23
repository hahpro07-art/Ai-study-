package com.example.domain.ecosystem

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.core.PreferencesRepository
import kotlinx.coroutines.flow.first
import java.util.Calendar
import java.util.concurrent.TimeUnit

class StudyReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return runCatching {
            val prefsRepo = PreferencesRepository(applicationContext)
            val appPrefs = prefsRepo.preferencesFlow.first()
            val notifPrefs = appPrefs.notificationPrefs
            val language = appPrefs.language

            // Refresh home screen widgets lazily during periodic wakeups as well
            StudyWidgetUpdater.refreshAllNow(applicationContext)

            val nowMillis = System.currentTimeMillis()
            val currentHour = Calendar.getInstance().apply { timeInMillis = nowMillis }.get(Calendar.HOUR_OF_DAY)
            if (notifPrefs.isInQuietHours(currentHour)) {
                return@runCatching Result.success()
            }

            val snapshot = WidgetDataProvider.loadSnapshot(applicationContext, nowMillis)

            // 1. SM-2 Flashcard reminders (due / overdue)
            if (notifPrefs.flashcardRemindersEnabled &&
                (snapshot.flashcardsDueToday > 0 || snapshot.flashcardsOverdue > 0)
            ) {
                StudyNotificationManager.showFlashcardReminder(
                    context = applicationContext,
                    prefs = notifPrefs,
                    language = language,
                    dueCount = snapshot.flashcardsDueToday,
                    overdueCount = snapshot.flashcardsOverdue,
                    subjectId = snapshot.recentSubjectId
                )
            }

            // 2. Upcoming exam reminders
            if (notifPrefs.examRemindersEnabled) {
                for (exam in notifPrefs.examReminders) {
                    if (!exam.enabled) continue
                    val deltaMs = exam.examEpochMillis - nowMillis
                    val windowMs = exam.remindHoursBefore * 3_600_000L
                    if (deltaMs in 1L..windowMs) {
                        val hoursLeft = (deltaMs / 3_600_000L).coerceAtLeast(1L)
                        StudyNotificationManager.showExamReminder(
                            context = applicationContext,
                            prefs = notifPrefs,
                            language = language,
                            exam = exam,
                            hoursRemaining = hoursLeft
                        )
                    }
                }
            }

            // 3. Scheduled study session reminder (within +/- 2 hour window of user time)
            if (notifPrefs.studySessionRemindersEnabled &&
                kotlin.math.abs(currentHour - notifPrefs.studyReminderHour) <= 2
            ) {
                StudyNotificationManager.showStudySessionReminder(
                    context = applicationContext,
                    prefs = notifPrefs,
                    language = language,
                    lastDocId = snapshot.lastDocId,
                    lastDocTitle = snapshot.lastDocTitle,
                    subjectId = snapshot.lastDocSubjectId,
                    lastPage = snapshot.lastDocPage
                )
            }

            // 4. Daily progress summary (within +/- 2 hour window of configured summary time)
            if (notifPrefs.dailySummaryEnabled &&
                kotlin.math.abs(currentHour - notifPrefs.dailySummaryHour) <= 2 &&
                (snapshot.flashcardsReviewedToday > 0 || snapshot.weeklyActivitiesCount > 0)
            ) {
                StudyNotificationManager.showDailySummaryNotification(
                    context = applicationContext,
                    prefs = notifPrefs,
                    language = language,
                    reviewedToday = snapshot.flashcardsReviewedToday,
                    weeklySessions = snapshot.weeklySessionsCount,
                    weakTopic = snapshot.weakTopics.firstOrNull()
                )
            }

            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "study_companion_smart_reminders"

        fun schedule(context: Context, prefs: NotificationPreferences) {
            val wm = WorkManager.getInstance(context.applicationContext)
            val anyEnabled = prefs.flashcardRemindersEnabled ||
                prefs.studySessionRemindersEnabled ||
                prefs.examRemindersEnabled ||
                prefs.dailySummaryEnabled
            if (!anyEnabled) {
                wm.cancelUniqueWork(UNIQUE_WORK_NAME)
                return
            }

            val repeatHours = prefs.reminderFrequency.intervalHours.coerceIn(6L, 24L)
            val request = PeriodicWorkRequestBuilder<StudyReminderWorker>(
                repeatHours, TimeUnit.HOURS
            )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresBatteryNotLow(true)
                        .build()
                )
                .build()

            wm.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
