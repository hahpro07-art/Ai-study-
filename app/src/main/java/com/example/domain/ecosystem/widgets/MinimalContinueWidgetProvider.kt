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

class MinimalContinueWidgetProvider : AppWidgetProvider() {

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
            val ids = manager.getAppWidgetIds(ComponentName(context, MinimalContinueWidgetProvider::class.java))
            ids.forEach { id ->
                manager.updateAppWidget(id, buildRemoteViews(context, snapshot, id))
            }
        }

        private fun buildRemoteViews(context: Context, snapshot: StudyWidgetSnapshot, widgetId: Int): RemoteViews {
            val isAr = snapshot.isArabic
            val views = RemoteViews(context.packageName, R.layout.widget_minimal_continue)
            views.setInt(
                R.id.widget_root,
                "setLayoutDirection",
                if (isAr) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            )
            if (snapshot.hasLastDocument) {
                views.setTextViewText(R.id.widget_minimal_title, snapshot.lastDocTitle)
                views.setTextViewText(
                    R.id.widget_minimal_position,
                    if (isAr) "ص ${snapshot.lastDocPage}/${snapshot.lastDocTotalPages} • ${snapshot.readingProgressPercent}%"
                    else "${com.example.core.uiLabel("Page", snapshot.language)} ${snapshot.lastDocPage}/${snapshot.lastDocTotalPages} • ${snapshot.readingProgressPercent}%"
                )
            } else {
                views.setTextViewText(
                    R.id.widget_minimal_title,
                    if (isAr) "KNOWRA" else "KNOWRA"
                )
                views.setTextViewText(
                    R.id.widget_minimal_position,
                    if (isAr) "اضغط لفتح موادك" else com.example.core.uiLabel("Tap to open materials", snapshot.language)
                )
            }
            views.setTextViewText(R.id.widget_minimal_resume_btn, if (isAr) "استئناف" else com.example.core.uiLabel("Resume", snapshot.language))

            val dest = if (snapshot.hasLastDocument) {
                StudyDeepLinkContract.DeepLinkDestination(
                    target = StudyDeepLinkContract.TARGET_DOCUMENT,
                    subjectId = snapshot.lastDocSubjectId,
                    documentId = snapshot.lastDocId,
                    pageNumber = snapshot.lastDocPage,
                    scrollFraction = snapshot.lastDocScrollFraction,
                    origin = "widget_minimal"
                )
            } else {
                StudyDeepLinkContract.DeepLinkDestination(
                    target = StudyDeepLinkContract.TARGET_MATERIALS,
                    origin = "widget_minimal"
                )
            }
            val pending = PendingIntent.getActivity(
                context,
                5000 + widgetId,
                StudyDeepLinkContract.createMainActivityIntent(context, dest),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            views.setOnClickPendingIntent(R.id.widget_minimal_resume_btn, pending)
            return views
        }
    }
}
