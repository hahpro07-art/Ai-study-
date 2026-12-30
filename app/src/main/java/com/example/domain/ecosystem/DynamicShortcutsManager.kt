package com.example.domain.ecosystem

import android.content.Context
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Updates launcher dynamic shortcuts from real Room study activity.
 * Respects Android's 4-5 combined static+dynamic visible launcher slot budget
 * while always keeping Continue Last Document and Review Flashcards highest rank.
 */
object DynamicShortcutsManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun refreshAsync(context: Context) {
        val appContext = context.applicationContext
        scope.launch {
            runCatching { refreshNow(appContext) }
        }
    }

    suspend fun refreshNow(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return
        val snapshot = WidgetDataProvider.loadSnapshot(context)
        val isAr = snapshot.isArabic
        val icon = Icon.createWithResource(context, R.mipmap.ic_launcher)

        val maxDynamic = (sm.maxShortcutCountPerActivity - 1).coerceIn(1, 5)
        val shortcuts = buildList {
            if (snapshot.hasLastDocument) {
                add(
                    ShortcutInfo.Builder(context, "dyn_continue_last_doc")
                        .setShortLabel(if (isAr) "متابعة القراءة" else com.example.core.uiLabel("Continue Doc", snapshot.language))
                        .setLongLabel(snapshot.lastDocTitle.take(28).ifBlank {
                            if (isAr) "متابعة آخر مستند" else com.example.core.uiLabel("Continue Last Document", snapshot.language)
                        })
                        .setIcon(icon)
                        .setRank(0)
                        .setIntent(
                            StudyDeepLinkContract.createMainActivityIntent(
                                context,
                                StudyDeepLinkContract.DeepLinkDestination(
                                    target = StudyDeepLinkContract.TARGET_DOCUMENT,
                                    subjectId = snapshot.lastDocSubjectId,
                                    documentId = snapshot.lastDocId,
                                    pageNumber = snapshot.lastDocPage,
                                    origin = "shortcut_dynamic"
                                )
                            )
                        )
                        .build()
                )
            }

            add(
                ShortcutInfo.Builder(context, "dyn_review_flashcards")
                    .setShortLabel(
                        when {
                            snapshot.flashcardsDueToday + snapshot.flashcardsOverdue > 0 ->
                                if (isAr) "مراجعة (${snapshot.flashcardsDueToday + snapshot.flashcardsOverdue})"
                                else "${com.example.core.uiLabel("Review", snapshot.language)} (${snapshot.flashcardsDueToday + snapshot.flashcardsOverdue})"
                            else -> if (isAr) "مراجعة البطاقات" else com.example.core.uiLabel("Flashcards", snapshot.language)
                        }
                    )
                    .setLongLabel(if (isAr) "مراجعة البطاقات بنظام SM-2" else com.example.core.uiLabel("Review SM-2 Flashcards", snapshot.language))
                    .setIcon(icon)
                    .setRank(1)
                    .setIntent(
                        StudyDeepLinkContract.createMainActivityIntent(
                            context,
                            StudyDeepLinkContract.DeepLinkDestination(
                                target = StudyDeepLinkContract.TARGET_FLASHCARDS,
                                subjectId = snapshot.recentSubjectId,
                                origin = "shortcut_dynamic"
                            )
                        )
                    )
                    .build()
            )

            add(
                ShortcutInfo.Builder(context, "dyn_resume_professor")
                    .setShortLabel(if (isAr) "الأستاذ الذكي" else com.example.core.uiLabel("AI Professor", snapshot.language))
                    .setLongLabel(if (isAr) "استئناف الأستاذ الذكي" else com.example.core.uiLabel("Resume AI Professor", snapshot.language))
                    .setIcon(icon)
                    .setRank(2)
                    .setIntent(
                        StudyDeepLinkContract.createMainActivityIntent(
                            context,
                            StudyDeepLinkContract.DeepLinkDestination(
                                target = StudyDeepLinkContract.TARGET_AI_PROFESSOR,
                                subjectId = snapshot.recentSubjectId,
                                origin = "shortcut_dynamic"
                            )
                        )
                    )
                    .build()
            )

            if (snapshot.recentSubjectId.isNotBlank()) {
                add(
                    ShortcutInfo.Builder(context, "dyn_recent_subject")
                        .setShortLabel(snapshot.recentSubjectTitle.take(16).ifBlank {
                            if (isAr) "آخر مادة" else com.example.core.uiLabel("Recent Subject", snapshot.language)
                        })
                        .setLongLabel(snapshot.recentSubjectTitle.take(30).ifBlank {
                            if (isAr) "فتح آخر مادة" else com.example.core.uiLabel("Open Recent Subject", snapshot.language)
                        })
                        .setIcon(icon)
                        .setRank(3)
                        .setIntent(
                            StudyDeepLinkContract.createMainActivityIntent(
                                context,
                                StudyDeepLinkContract.DeepLinkDestination(
                                    target = StudyDeepLinkContract.TARGET_SUBJECT,
                                    subjectId = snapshot.recentSubjectId,
                                    origin = "shortcut_dynamic"
                                )
                            )
                        )
                        .build()
                )
            }

            add(
                ShortcutInfo.Builder(context, "dyn_recent_session")
                    .setShortLabel(if (isAr) "جلسة سريعة" else com.example.core.uiLabel("Study Session", snapshot.language))
                    .setLongLabel(if (isAr) "بدء جلسة مذاكرة حديثة" else com.example.core.uiLabel("Start Recent Study Session", snapshot.language))
                    .setIcon(icon)
                    .setRank(4)
                    .setIntent(
                        StudyDeepLinkContract.createMainActivityIntent(
                            context,
                            StudyDeepLinkContract.DeepLinkDestination(
                                target = StudyDeepLinkContract.TARGET_RECENT_SESSION,
                                subjectId = snapshot.recentSubjectId,
                                origin = "shortcut_dynamic"
                            )
                        )
                    )
                    .build()
            )
        }.take(maxDynamic)

        runCatching { sm.dynamicShortcuts = shortcuts }
    }
}
