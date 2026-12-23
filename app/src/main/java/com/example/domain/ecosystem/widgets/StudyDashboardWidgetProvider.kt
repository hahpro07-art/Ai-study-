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

class StudyDashboardWidgetProvider : AppWidgetProvider() {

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
            val ids = manager.getAppWidgetIds(ComponentName(context, StudyDashboardWidgetProvider::class.java))
            ids.forEach { id ->
                manager.updateAppWidget(id, buildRemoteViews(context, snapshot, id))
            }
        }

        private fun buildRemoteViews(context: Context, snapshot: StudyWidgetSnapshot, widgetId: Int): RemoteViews {
            val isAr = snapshot.isArabic
            val views = RemoteViews(context.packageName, R.layout.widget_study_dashboard)
            views.setInt(
                R.id.widget_root,
                "setLayoutDirection",
                if (isAr) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            )
            views.setTextViewText(
                R.id.widget_header_label,
                if (isAr) "متابعة المذاكرة" else "CONTINUE LEARNING"
            )
            if (snapshot.hasLastDocument) {
                views.setTextViewText(R.id.widget_doc_title, snapshot.lastDocTitle)
                val subject = snapshot.lastSubjectTitle.ifBlank { if (isAr) "غير موزع" else "Unfiled" }
                views.setTextViewText(
                    R.id.widget_subject_page,
                    if (isAr) "$subject • ص ${snapshot.lastDocPage} من ${snapshot.lastDocTotalPages}"
                    else "$subject • Page ${snapshot.lastDocPage} of ${snapshot.lastDocTotalPages}"
                )
                views.setTextViewText(R.id.widget_progress_badge, "${snapshot.readingProgressPercent}%")
                views.setProgressBar(R.id.widget_progress_bar, 100, snapshot.readingProgressPercent, false)
                views.setTextViewText(R.id.widget_continue_button, if (isAr) "متابعة" else "Continue")
            } else {
                views.setTextViewText(
                    R.id.widget_doc_title,
                    if (isAr) "لا يوجد مستند مفتوح بعد" else "No document opened yet"
                )
                views.setTextViewText(
                    R.id.widget_subject_page,
                    if (isAr) "أضف ملف PDF أو Word أو PPTX للبدء" else "Open Materials to start reading"
                )
                views.setTextViewText(R.id.widget_progress_badge, "0%")
                views.setProgressBar(R.id.widget_progress_bar, 100, 0, false)
                views.setTextViewText(R.id.widget_continue_button, if (isAr) "فتح المواد" else "Open Materials")
            }

            val dest = if (snapshot.hasLastDocument) {
                StudyDeepLinkContract.DeepLinkDestination(
                    target = StudyDeepLinkContract.TARGET_DOCUMENT,
                    subjectId = snapshot.lastDocSubjectId,
                    documentId = snapshot.lastDocId,
                    pageNumber = snapshot.lastDocPage,
                    scrollFraction = snapshot.lastDocScrollFraction,
                    origin = "widget_dashboard"
                )
            } else {
                StudyDeepLinkContract.DeepLinkDestination(
                    target = StudyDeepLinkContract.TARGET_MATERIALS,
                    origin = "widget_dashboard"
                )
            }
            val pending = PendingIntent.getActivity(
                context,
                1000 + widgetId,
                StudyDeepLinkContract.createMainActivityIntent(context, dest),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            views.setOnClickPendingIntent(R.id.widget_continue_button, pending)
            return views
        }
    }
}
