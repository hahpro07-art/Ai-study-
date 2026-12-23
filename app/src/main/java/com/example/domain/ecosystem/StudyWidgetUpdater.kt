package com.example.domain.ecosystem

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import com.example.domain.ecosystem.widgets.DailyRevisionWidgetProvider
import com.example.domain.ecosystem.widgets.MinimalContinueWidgetProvider
import com.example.domain.ecosystem.widgets.QuickActionsWidgetProvider
import com.example.domain.ecosystem.widgets.StudyDashboardWidgetProvider
import com.example.domain.ecosystem.widgets.StudyProgressWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

enum class StudyWidgetType(val providerClass: Class<*>, val labelEn: String, val labelAr: String, val descEn: String, val descAr: String) {
    STUDY_DASHBOARD(
        StudyDashboardWidgetProvider::class.java,
        "Study Dashboard",
        "لوحة المذاكرة",
        "Continue your last document, subject, and reading page.",
        "متابعة آخر مستند ومادة ورقم صفحة القراءة."
    ),
    DAILY_REVISION(
        DailyRevisionWidgetProvider::class.java,
        "Daily Revision (SM-2)",
        "المراجعة اليومية (SM-2)",
        "Due & overdue flashcards with daily review progress.",
        "البطاقات المستحقة والمتأخرة وتقدم المراجعة اليومية."
    ),
    QUICK_ACTIONS(
        QuickActionsWidgetProvider::class.java,
        "Quick Actions",
        "إجراءات سريعة",
        "Shortcuts to Solver, Materials, AI Professor, Exam & Flashcards.",
        "وصول مباشر للحل الذكي والمواد والأستاذ الذكي والاختبار والبطاقات."
    ),
    STUDY_PROGRESS(
        StudyProgressWidgetProvider::class.java,
        "Study Progress",
        "تقدم الدراسة",
        "Weekly sessions, exam average, mastery & weak topics.",
        "جلسات الأسبوع ومتوسط الاختبارات والإتقان والمواضيع الضعيفة."
    ),
    MINIMAL_CONTINUE(
        MinimalContinueWidgetProvider::class.java,
        "Minimal Continue",
        "متابعة مصغّرة",
        "Compact one-tap resume for your last material.",
        "اختصار مدمج بنقرة واحدة لاستئناف آخر ملف."
    )
}

object StudyWidgetUpdater {
    private val updateScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun refreshAllAsync(context: Context) {
        val appContext = context.applicationContext
        updateScope.launch {
            runCatching { refreshAllNow(appContext) }
        }
    }

    suspend fun refreshAllNow(context: Context) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)
        val snapshot = WidgetDataProvider.loadSnapshot(appContext)

        StudyDashboardWidgetProvider.updateAll(appContext, manager, snapshot)
        DailyRevisionWidgetProvider.updateAll(appContext, manager, snapshot)
        QuickActionsWidgetProvider.updateAll(appContext, manager, snapshot)
        StudyProgressWidgetProvider.updateAll(appContext, manager, snapshot)
        MinimalContinueWidgetProvider.updateAll(appContext, manager, snapshot)
    }

    fun requestPinWidget(context: Context, type: StudyWidgetType): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false
        val component = ComponentName(context, type.providerClass)
        return runCatching {
            manager.requestPinAppWidget(component, null, null)
        }.getOrDefault(false)
    }
}
