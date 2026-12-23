package com.example.domain.ecosystem

import org.json.JSONArray
import org.json.JSONObject

enum class PdfReadingMode(val key: String, val labelEn: String, val labelAr: String) {
    CONTINUOUS_VERTICAL("continuous", "Continuous Scroll", "تمرير مستمر"),
    SINGLE_PAGE("single", "Single Page", "صفحة واحدة"),
    TWO_PAGE_SPREAD("spread", "Two-Page Spread", "صفحتان متقابلتان");

    companion object {
        fun fromKey(key: String?): PdfReadingMode =
            entries.firstOrNull { it.key == key || it.name == key } ?: CONTINUOUS_VERTICAL
    }
}

enum class PdfZoomPreset(val key: String, val labelEn: String, val labelAr: String) {
    FIT_WIDTH("fit_width", "Fit Width", "ملاءمة العرض"),
    FIT_PAGE("fit_page", "Fit Page", "ملاءمة الصفحة"),
    AUTO("auto", "Auto Zoom", "تكبير تلقائي");

    companion object {
        fun fromKey(key: String?): PdfZoomPreset =
            entries.firstOrNull { it.key == key || it.name == key } ?: FIT_WIDTH
    }
}

enum class DocxPaperTheme(val key: String, val labelEn: String, val labelAr: String) {
    AUTO("auto", "Match App Theme", "مطابقة سمة التطبيق"),
    LIGHT("light", "Crisp Paper", "ورقة فاتحة"),
    SEPIA("sepia", "Warm Sepia", "سيبيا دافئ"),
    DARK("dark", "Night Paper", "ورقة ليلية");

    companion object {
        fun fromKey(key: String?): DocxPaperTheme =
            entries.firstOrNull { it.key == key || it.name == key } ?: AUTO
    }
}

enum class DefaultPdfOpenBehavior(val key: String, val labelEn: String, val labelAr: String) {
    ASK_EVERY_TIME("ask", "Ask (Temp or Import)", "اسأل كل مرة (مؤقت أو استيراد)"),
    TEMP_VIEW_FIRST("temp", "Open Temporarily First", "فتح مؤقت مباشرة"),
    AUTO_IMPORT("import", "Import to Unfiled", "استيراد تلقائي إلى غير موزع");

    companion object {
        fun fromKey(key: String?): DefaultPdfOpenBehavior =
            entries.firstOrNull { it.key == key || it.name == key } ?: ASK_EVERY_TIME
    }
}

enum class ReminderFrequency(val key: String, val labelEn: String, val labelAr: String, val intervalHours: Long) {
    DAILY("daily", "Once Daily", "مرة يومياً", 24L),
    TWICE_DAILY("twice_daily", "Twice Daily", "مرتان يومياً", 12L),
    EVERY_TWO_DAYS("every_two_days", "Every 2 Days", "كل يومين", 48L),
    WEEKLY("weekly", "Weekly", "أسبوعياً", 168L);

    companion object {
        fun fromKey(key: String?): ReminderFrequency =
            entries.firstOrNull { it.key == key || it.name == key } ?: DAILY
    }
}

data class ExamReminderItem(
    val id: String,
    val title: String,
    val subjectName: String = "",
    val examEpochMillis: Long,
    val remindHoursBefore: Int = 24,
    val enabled: Boolean = true
) {
    companion object {
        fun encodeList(items: List<ExamReminderItem>): String {
            val arr = JSONArray()
            items.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("title", item.title)
                        put("subjectName", item.subjectName)
                        put("examEpochMillis", item.examEpochMillis)
                        put("remindHoursBefore", item.remindHoursBefore)
                        put("enabled", item.enabled)
                    }
                )
            }
            return arr.toString()
        }

        fun decodeList(raw: String): List<ExamReminderItem> {
            if (raw.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id")
                        val title = obj.optString("title")
                        val epoch = obj.optLong("examEpochMillis", 0L)
                        if (id.isNotBlank() && title.isNotBlank() && epoch > 0L) {
                            add(
                                ExamReminderItem(
                                    id = id,
                                    title = title,
                                    subjectName = obj.optString("subjectName"),
                                    examEpochMillis = epoch,
                                    remindHoursBefore = obj.optInt("remindHoursBefore", 24).coerceIn(1, 168),
                                    enabled = obj.optBoolean("enabled", true)
                                )
                            )
                        }
                    }
                }.sortedBy { it.examEpochMillis }
            }.getOrDefault(emptyList())
        }
    }
}

data class NotificationPreferences(
    val flashcardRemindersEnabled: Boolean = true,
    val studySessionRemindersEnabled: Boolean = true,
    val examRemindersEnabled: Boolean = true,
    val aiProcessingNotificationsEnabled: Boolean = true,
    val professorPlaybackNotificationsEnabled: Boolean = true,
    val dailySummaryEnabled: Boolean = true,
    val missedReviewReminderEnabled: Boolean = false,
    val quietHoursEnabled: Boolean = true,
    val quietHoursStartHour: Int = 22,
    val quietHoursEndHour: Int = 7,
    val reminderFrequency: ReminderFrequency = ReminderFrequency.DAILY,
    val studyReminderHour: Int = 19,
    val studyReminderMinute: Int = 0,
    val dailySummaryHour: Int = 21,
    val dailySummaryMinute: Int = 0,
    val examReminders: List<ExamReminderItem> = emptyList()
) {
    /**
     * Returns true if [hourOfDay] (0..23) falls inside the configured quiet-hours window.
     * Supports overnight windows (e.g., 22 -> 7) as well as same-day windows (e.g., 13 -> 15).
     */
    fun isInQuietHours(hourOfDay: Int): Boolean {
        if (!quietHoursEnabled) return false
        val h = hourOfDay.coerceIn(0, 23)
        val start = quietHoursStartHour.coerceIn(0, 23)
        val end = quietHoursEndHour.coerceIn(0, 23)
        return when {
            start == end -> false
            start < end -> h in start until end
            else -> h >= start || h < end
        }
    }
}

data class ReaderPreferences(
    val defaultPdfOpenBehavior: DefaultPdfOpenBehavior = DefaultPdfOpenBehavior.ASK_EVERY_TIME,
    val pdfReadingMode: PdfReadingMode = PdfReadingMode.CONTINUOUS_VERTICAL,
    val pdfZoomPreset: PdfZoomPreset = PdfZoomPreset.FIT_WIDTH,
    val pdfNightMode: Boolean = false,
    val pdfLandscapeReading: Boolean = false,
    val docxPaperTheme: DocxPaperTheme = DocxPaperTheme.AUTO,
    val docxPaginatedMode: Boolean = true,
    val pptxShowSpeakerNotes: Boolean = false,
    val professorBackgroundPlaybackEnabled: Boolean = true
)
