package com.example.domain.ecosystem.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import com.example.R
import com.example.domain.ecosystem.StudyDeepLinkContract
import com.example.domain.ecosystem.StudyWidgetSnapshot
import com.example.domain.ecosystem.WidgetDataProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DailyRevisionWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val snapshot = WidgetDataProvider.loadSnapshot(appContext)
                appWidgetIds.forEach { id ->
                    appWidgetManager.updateAppWidget(id, buildRemoteViews(appContext, snapshot, id))
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        fun updateAll(context: Context, manager: AppWidgetManager, snapshot: StudyWidgetSnapshot) {
            val ids = manager.getAppWidgetIds(ComponentName(context, DailyRevisionWidgetProvider::class.java))
            ids.forEach { id ->
                manager.updateAppWidget(id, buildRemoteViews(context, snapshot, id))
            }
        }

        private fun buildRemoteViews(context: Context, snapshot: StudyWidgetSnapshot, widgetId: Int): RemoteViews {
            val isAr = snapshot.isArabic
            val views = RemoteViews(context.packageName, R.layout.widget_daily_revision)
            views.setInt(
                R.id.widget_root,
                "setLayoutDirection",
                if (isAr) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            )
            views.setTextViewText(R.id.widget_header_label, if (isAr) "المراجعة اليومية • SM-2" else com.example.core.uiLabel("DAILY REVISION • SM-2", snapshot.language))
            views.setTextViewText(R.id.widget_due_count, snapshot.flashcardsDueToday.toString())
            views.setTextViewText(R.id.widget_due_label, if (isAr) "مستحقة اليوم" else com.example.core.uiLabel("Due today", snapshot.language))
            views.setTextViewText(R.id.widget_overdue_count, snapshot.flashcardsOverdue.toString())
            views.setTextViewText(R.id.widget_overdue_label, if (isAr) "متأخرة" else com.example.core.uiLabel("Overdue", snapshot.language))
            views.setTextViewText(
                R.id.widget_completed_summary,
                if (snapshot.flashcardsTotal == 0) {
                    if (isAr) "لا توجد بطاقات بعد" else com.example.core.uiLabel("No flashcards created yet", snapshot.language)
                } else if (isAr) {
                    "تمت مراجعة ${snapshot.flashcardsReviewedToday} اليوم • التقدم ${snapshot.revisionProgressPercent}%"
                } else {
                    "${com.example.core.uiLabel("Reviewed", snapshot.language)} ${snapshot.flashcardsReviewedToday} ${com.example.core.uiLabel("today", snapshot.language)} • ${snapshot.revisionProgressPercent}% ${com.example.core.uiLabel("done", snapshot.language)}"
                }
            )
            views.setProgressBar(R.id.widget_progress_bar, 100, snapshot.revisionProgressPercent, false)
            views.setTextViewText(R.id.widget_review_button, if (isAr) "ابدأ المراجعة" else com.example.core.uiLabel("Start Review", snapshot.language))

            val pending = PendingIntent.getActivity(
                context,
                2000 + widgetId,
                StudyDeepLinkContract.createMainActivityIntent(
                    context,
                    StudyDeepLinkContract.DeepLinkDestination(
                        target = StudyDeepLinkContract.TARGET_FLASHCARDS,
                        subjectId = snapshot.recentSubjectId,
                        origin = "widget_daily_revision"
                    )
                ),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            views.setOnClickPendingIntent(R.id.widget_review_button, pending)
            return views
        }
    }
}
