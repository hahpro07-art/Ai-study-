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

class StudyProgressWidgetProvider : AppWidgetProvider() {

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
            val ids = manager.getAppWidgetIds(ComponentName(context, StudyProgressWidgetProvider::class.java))
            ids.forEach { id ->
                manager.updateAppWidget(id, buildRemoteViews(context, snapshot, id))
            }
        }

        private fun buildRemoteViews(context: Context, snapshot: StudyWidgetSnapshot, widgetId: Int): RemoteViews {
            val isAr = snapshot.isArabic
            val views = RemoteViews(context.packageName, R.layout.widget_study_progress)
            views.setInt(
                R.id.widget_root,
                "setLayoutDirection",
                if (isAr) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            )
            views.setTextViewText(R.id.widget_header_label, if (isAr) "تقدم الدراسة الأسبوعي" else com.example.core.uiLabel("WEEKLY STUDY PROGRESS", snapshot.language))
            views.setTextViewText(
                R.id.widget_mastery_badge,
                if (isAr) "الإتقان ${snapshot.overallMasteryPercent}%" else "${com.example.core.uiLabel("Mastery", snapshot.language)} ${snapshot.overallMasteryPercent}%"
            )
            views.setTextViewText(R.id.widget_sessions_value, snapshot.weeklySessionsCount.toString())
            views.setTextViewText(R.id.widget_sessions_label, if (isAr) "جلسات الأسبوع" else com.example.core.uiLabel("Weekly sessions", snapshot.language))
            views.setTextViewText(
                R.id.widget_exam_avg_value,
                snapshot.quizAveragePercent?.let { "$it%" } ?: "—"
            )
            views.setTextViewText(R.id.widget_exam_avg_label, if (isAr) "متوسط الاختبارات" else com.example.core.uiLabel("Exam average", snapshot.language))
            views.setProgressBar(R.id.widget_progress_bar, 100, snapshot.overallMasteryPercent, false)
            views.setTextViewText(
                R.id.widget_weak_topics,
                when {
                    snapshot.weakTopics.isNotEmpty() ->
                        if (isAr) "تحتاج مراجعة: ${snapshot.weakTopics.joinToString(" • ")}"
                        else "Needs review: ${snapshot.weakTopics.joinToString(" • ")}"
                    snapshot.weeklyActivitiesCount == 0 ->
                        if (isAr) "لا يوجد نشاط مسجّل هذا الأسبوع بعد"
                        else com.example.core.uiLabel("No study activity logged yet this week", snapshot.language)
                    else ->
                        if (isAr) "أداء ممتاز! لا توجد مواضيع ضعيفة مسجلة"
                        else com.example.core.uiLabel("Great progress — no weak topics flagged", snapshot.language)
                }
            )

            val pending = PendingIntent.getActivity(
                context,
                4000 + widgetId,
                StudyDeepLinkContract.createMainActivityIntent(
                    context,
                    StudyDeepLinkContract.DeepLinkDestination(
                        target = StudyDeepLinkContract.TARGET_STUDY_TOOLS,
                        origin = "widget_study_progress"
                    )
                ),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            return views
        }
    }
}
