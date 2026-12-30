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

class QuickActionsWidgetProvider : AppWidgetProvider() {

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
            val ids = manager.getAppWidgetIds(ComponentName(context, QuickActionsWidgetProvider::class.java))
            ids.forEach { id ->
                manager.updateAppWidget(id, buildRemoteViews(context, snapshot, id))
            }
        }

        private fun buildRemoteViews(context: Context, snapshot: StudyWidgetSnapshot, widgetId: Int): RemoteViews {
            val isAr = snapshot.isArabic
            val views = RemoteViews(context.packageName, R.layout.widget_quick_actions)
            views.setInt(
                R.id.widget_root,
                "setLayoutDirection",
                if (isAr) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            )
            views.setTextViewText(R.id.widget_header_label, if (isAr) "إجراءات سريعة" else com.example.core.uiLabel("QUICK STUDY ACTIONS", snapshot.language))
            views.setTextViewText(R.id.widget_btn_solver, if (isAr) "حل سؤال" else "${com.example.core.uiLabel("Solve", snapshot.language)}\n${com.example.core.uiLabel("Question", snapshot.language)}")
            views.setTextViewText(R.id.widget_btn_materials, if (isAr) "المواد" else "${com.example.core.uiLabel("Open", snapshot.language)}\n${com.example.core.uiLabel("Materials", snapshot.language)}")
            views.setTextViewText(R.id.widget_btn_professor, if (isAr) "الأستاذ الذكي" else "AI\n${com.example.core.uiLabel("Professor", snapshot.language)}")
            views.setTextViewText(R.id.widget_btn_exam, if (isAr) "اختبار" else "${com.example.core.uiLabel("Start", snapshot.language)}\n${com.example.core.uiLabel("Exam", snapshot.language)}")
            views.setTextViewText(R.id.widget_btn_flashcards, if (isAr) "البطاقات" else "${com.example.core.uiLabel("Review", snapshot.language)}\n${com.example.core.uiLabel("Cards", snapshot.language)}")

            fun pending(codeOffset: Int, target: String, subjectId: String = ""): PendingIntent =
                PendingIntent.getActivity(
                    context,
                    3000 + widgetId * 10 + codeOffset,
                    StudyDeepLinkContract.createMainActivityIntent(
                        context,
                        StudyDeepLinkContract.DeepLinkDestination(
                            target = target,
                            subjectId = subjectId,
                            origin = "widget_quick_actions"
                        )
                    ),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

            views.setOnClickPendingIntent(R.id.widget_btn_solver, pending(1, StudyDeepLinkContract.TARGET_SOLVER))
            views.setOnClickPendingIntent(R.id.widget_btn_materials, pending(2, StudyDeepLinkContract.TARGET_MATERIALS))
            views.setOnClickPendingIntent(
                R.id.widget_btn_professor,
                pending(3, StudyDeepLinkContract.TARGET_AI_PROFESSOR, snapshot.recentSubjectId)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_exam,
                pending(4, StudyDeepLinkContract.TARGET_EXAM, snapshot.recentSubjectId)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_flashcards,
                pending(5, StudyDeepLinkContract.TARGET_FLASHCARDS, snapshot.recentSubjectId)
            )
            return views
        }
    }
}
