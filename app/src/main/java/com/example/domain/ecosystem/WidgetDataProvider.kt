package com.example.domain.ecosystem

import android.content.Context
import com.example.core.AppLanguage
import com.example.core.PreferencesRepository
import com.example.data.local.StudyLocalDatabase
import com.example.domain.study.Sm2Scheduler
import kotlinx.coroutines.flow.first
import java.util.Calendar

data class StudyWidgetSnapshot(
    val language: AppLanguage = AppLanguage.EN,
    val hasLastDocument: Boolean = false,
    val lastDocId: String = "",
    val lastDocSubjectId: String = "",
    val lastDocTitle: String = "",
    val lastSubjectTitle: String = "",
    val lastDocPage: Int = 1,
    val lastDocTotalPages: Int = 1,
    val lastDocScrollFraction: Float = 0f,
    val readingProgressPercent: Int = 0,
    val flashcardsDueToday: Int = 0,
    val flashcardsOverdue: Int = 0,
    val flashcardsReviewedToday: Int = 0,
    val flashcardsTotal: Int = 0,
    val flashcardsMastered: Int = 0,
    val revisionProgressPercent: Int = 0,
    val weeklySessionsCount: Int = 0,
    val weeklyActivitiesCount: Int = 0,
    val quizAveragePercent: Int? = null,
    val overallMasteryPercent: Int = 0,
    val weakTopics: List<String> = emptyList(),
    val recentSubjectId: String = "",
    val recentSubjectTitle: String = ""
) {
    val isArabic: Boolean get() = language == AppLanguage.AR
}

object WidgetDataProvider {

    suspend fun loadSnapshot(
        context: Context,
        nowMillis: Long = System.currentTimeMillis()
    ): StudyWidgetSnapshot {
        val appContext = context.applicationContext
        val prefsRepo = PreferencesRepository(appContext)
        val language = runCatching { prefsRepo.rootShellPrefsFlow.first().language }.getOrDefault(AppLanguage.AR)
        val db = StudyLocalDatabase.getInstance(appContext)
        val pdfDao = db.studyLocalDao()
        val workspaceDao = db.workspaceLocalDao()

        val subjects = runCatching { workspaceDao.getAllSubjectsSnapshot() }.getOrDefault(emptyList())
        val subjectMap = subjects.associateBy { it.id }
        val activeFiles = runCatching { pdfDao.getAllActivePdfFilesSnapshot() }.getOrDefault(emptyList())
        val fileMap = activeFiles.associateBy { it.id }
        val recentPositions = runCatching { pdfDao.getRecentReadingPositions(12) }.getOrDefault(emptyList())

        val latestPos = recentPositions.firstOrNull { fileMap.containsKey(it.documentId) }
        val latestFile = latestPos?.let { fileMap[it.documentId] } ?: activeFiles.firstOrNull()
        val latestSubject = latestFile?.let { subjectMap[it.subjectId] } ?: subjects.maxByOrNull { it.updatedAtMillis }

        val lastPage = when {
            latestPos != null && latestPos.pageNumber > 0 -> latestPos.pageNumber
            latestFile != null && latestFile.lastReadPage > 0 -> latestFile.lastReadPage
            else -> 1
        }
        val totalPages = (latestFile?.pageCount ?: 1).coerceAtLeast(1)
        val safePage = lastPage.coerceIn(1, totalPages)
        val readingProgress = if (latestFile != null) {
            ((safePage * 100f) / totalPages).toInt().coerceIn(0, 100)
        } else {
            0
        }

        // Real SM-2 flashcard statistics
        val allCards = runCatching { workspaceDao.observeAllFlashcards().first() }.getOrDefault(emptyList())
        val startOfDayMillis = startOfDay(nowMillis)
        val oneDayMs = 86_400_000L
        var dueToday = 0
        var overdue = 0
        var reviewedToday = 0
        var mastered = 0

        for (card in allCards) {
            if (card.mastered) mastered++
            if (card.updatedAtMillis >= startOfDayMillis && card.reviewCount > 0) {
                reviewedToday++
            }
            val isDue = Sm2Scheduler.isDue(
                nextReviewAtMillis = card.nextReviewAtMillis,
                nowMillis = nowMillis
            )
            if (isDue) {
                if (card.nextReviewAtMillis > 0L && nowMillis - card.nextReviewAtMillis >= oneDayMs) {
                    overdue++
                } else {
                    dueToday++
                }
            }
        }
        val totalDueOrDoneToday = dueToday + overdue + reviewedToday
        val revisionPercent = when {
            allCards.isEmpty() -> 0
            totalDueOrDoneToday == 0 -> 100
            else -> ((reviewedToday * 100f) / totalDueOrDoneToday).toInt().coerceIn(0, 100)
        }

        // Real weekly activity, quiz performance, and topic mastery
        val weekAgoMillis = nowMillis - (7L * oneDayMs)
        val allActivities = runCatching { workspaceDao.observeActivities().first() }.getOrDefault(emptyList())
        val weeklyActivities = allActivities.filter { it.createdAtMillis >= weekAgoMillis }
        val weeklySessions = weeklyActivities.count { act ->
            val t = act.activityType.uppercase()
            t.contains("SESSION") || t.contains("QUIZ") || t.contains("EXAM") ||
                t.contains("REVIEW") || t.contains("PROFESSOR") || t.contains("READ")
        }.coerceAtLeast(if (weeklyActivities.isNotEmpty()) 1 else 0)

        val quizResults = runCatching { workspaceDao.observeRecentQuizResults().first() }.getOrDefault(emptyList())
        val quizAvg = quizResults.takeIf { it.isNotEmpty() }?.let { list ->
            (list.sumOf { it.percentage } / list.size).coerceIn(0, 100)
        }

        val masteryList = runCatching { workspaceDao.observeAllTopicMastery().first() }.getOrDefault(emptyList())
        val testedMastery = masteryList.filter { it.totalCount > 0 }
        val overallMastery = when {
            testedMastery.isNotEmpty() -> {
                val totalCorrect = testedMastery.sumOf { it.correctCount }
                val totalQuestions = testedMastery.sumOf { it.totalCount }
                if (totalQuestions > 0) ((totalCorrect * 100f) / totalQuestions).toInt().coerceIn(0, 100) else 0
            }
            allCards.isNotEmpty() -> ((mastered * 100f) / allCards.size).toInt().coerceIn(0, 100)
            else -> subjects.takeIf { it.isNotEmpty() }?.map { it.progressPercent }?.average()?.toInt()?.coerceIn(0, 100) ?: 0
        }

        val weakTopics = testedMastery
            .filter { it.accuracyPercent < 65 }
            .sortedBy { it.accuracyPercent }
            .take(3)
            .map { "${it.topicLabel} (${it.accuracyPercent}%)" }

        return StudyWidgetSnapshot(
            language = language,
            hasLastDocument = latestFile != null,
            lastDocId = latestFile?.id.orEmpty(),
            lastDocSubjectId = latestFile?.subjectId.orEmpty(),
            lastDocTitle = latestFile?.displayName.orEmpty(),
            lastSubjectTitle = latestSubject?.title.orEmpty(),
            lastDocPage = safePage,
            lastDocTotalPages = totalPages,
            lastDocScrollFraction = latestPos?.scrollOffsetFraction ?: 0f,
            readingProgressPercent = readingProgress,
            flashcardsDueToday = dueToday,
            flashcardsOverdue = overdue,
            flashcardsReviewedToday = reviewedToday,
            flashcardsTotal = allCards.size,
            flashcardsMastered = mastered,
            revisionProgressPercent = revisionPercent,
            weeklySessionsCount = weeklySessions,
            weeklyActivitiesCount = weeklyActivities.size,
            quizAveragePercent = quizAvg,
            overallMasteryPercent = overallMastery,
            weakTopics = weakTopics,
            recentSubjectId = latestSubject?.id.orEmpty(),
            recentSubjectTitle = latestSubject?.title.orEmpty()
        )
    }

    private fun startOfDay(millis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }
}
