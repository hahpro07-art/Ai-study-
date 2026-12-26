package com.example.ui.components.settings

import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.domain.ecosystem.DefaultPdfOpenBehavior
import com.example.domain.ecosystem.DocxPaperTheme
import com.example.domain.ecosystem.ExamReminderItem
import com.example.domain.ecosystem.NotificationPreferences
import com.example.domain.ecosystem.PdfReadingMode
import com.example.domain.ecosystem.PdfZoomPreset
import com.example.domain.ecosystem.ReaderPreferences
import com.example.domain.ecosystem.ReminderFrequency
import com.example.domain.ecosystem.StudyNotificationManager
import com.example.domain.ecosystem.StudyWidgetType
import com.example.domain.ecosystem.StudyWidgetUpdater
import com.example.ui.components.ScholarBadgeTone
import com.example.ui.components.ScholarGroupedContainer
import com.example.ui.components.ScholarHairlineDivider
import com.example.ui.components.ScholarSectionHeader
import com.example.ui.components.ScholarStatusBadge
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import java.util.Calendar

@Composable
internal fun PersonalUsage(isAr: Boolean, usage: Pair<Long, Long>) {
    ScholarGroupedContainer {
        Column(Modifier.padding(16.dp)) {
            Text(if (isAr) "استخدامي على هذا الجهاز" else "My usage on this device", fontWeight = FontWeight.Bold)
            Text(if (isAr) "${usage.first} طلب · نحو ${usage.second} رمز" else "${usage.first} requests · ~${usage.second} tokens")
        }
    }
}

@Composable
fun SettingsEcosystemAndReaderContent(
    language: AppLanguage,
    notificationPrefs: NotificationPreferences,
    onUpdateNotificationPrefs: (NotificationPreferences) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(StudyNotificationManager.hasNotificationPermission(context)) }
    androidx.lifecycle.compose.LifecycleResumeEffect(context) {
        allowed = StudyNotificationManager.hasNotificationPermission(context)
        onPauseOrDispose { }
    }
    ScholarGroupedContainer(modifier = modifier.testTag("settings_notifications_card")) {
        EcoToggleRow(
            title = if (isAr) "الإشعارات" else "Notifications",
            subtitle = if (!allowed) (if (isAr) "تحتاج إذن الجهاز" else "Permission required")
                else if (isAr) "الدراسة والاختبارات" else "Study and exams",
            checked = notificationPrefs.examRemindersEnabled && allowed,
            onCheckedChange = { enabled ->
                if (enabled && !allowed) onRequestNotificationPermission()
                onUpdateNotificationPrefs(notificationPrefs.copy(
                    examRemindersEnabled = enabled, flashcardRemindersEnabled = enabled,
                    studySessionRemindersEnabled = enabled, aiProcessingNotificationsEnabled = enabled,
                    professorPlaybackNotificationsEnabled = enabled, dailySummaryEnabled = enabled,
                    missedReviewReminderEnabled = enabled
                ))
            },
            testTag = "notifications_enabled"
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderAppearance(
    language: AppLanguage, readerPrefs: ReaderPreferences, onUpdateReaderPrefs: (ReaderPreferences) -> Unit
) {
    val isAr = language == AppLanguage.AR
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // 3. Document Viewer & Reader Defaults
        ScholarSectionHeader(
            title = if (isAr) "تفضيلات قارئ المستندات" else "Document Viewer Defaults"
        )
        ScholarGroupedContainer(modifier = Modifier.testTag("settings_reader_defaults_card")) {
            Column(modifier = Modifier.padding(ScholarSpacing.md), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (isAr) "سلوك فتح ملفات PDF الخارجية" else "External PDF Open-With Behavior",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DefaultPdfOpenBehavior.entries.forEach { behavior ->
                        FilterChip(
                            selected = readerPrefs.defaultPdfOpenBehavior == behavior,
                            onClick = { onUpdateReaderPrefs(readerPrefs.copy(defaultPdfOpenBehavior = behavior)) },
                            label = { Text(if (isAr) behavior.labelAr else behavior.labelEn) },
                            modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                        )
                    }
                }

                ScholarHairlineDivider()
                Text(
                    text = if (isAr) "وضع قراءة PDF الافتراضي" else "Default PDF Reading Mode",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PdfReadingMode.entries.forEach { mode ->
                        FilterChip(
                            selected = readerPrefs.pdfReadingMode == mode,
                            onClick = { onUpdateReaderPrefs(readerPrefs.copy(pdfReadingMode = mode)) },
                            label = { Text(if (isAr) mode.labelAr else mode.labelEn) },
                            modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                        )
                    }
                }

                Text(
                    text = if (isAr) "مستوى التكبير الافتراضي" else "Default PDF Zoom Preset",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PdfZoomPreset.entries.forEach { zoom ->
                        FilterChip(
                            selected = readerPrefs.pdfZoomPreset == zoom,
                            onClick = { onUpdateReaderPrefs(readerPrefs.copy(pdfZoomPreset = zoom)) },
                            label = { Text(if (isAr) zoom.labelAr else zoom.labelEn) },
                            modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                        )
                    }
                }

                Text(
                    text = if (isAr) "مظهر ورقة مستندات Word" else "Word (DOCX) Paper Theme",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DocxPaperTheme.entries.forEach { theme ->
                        FilterChip(
                            selected = readerPrefs.docxPaperTheme == theme,
                            onClick = { onUpdateReaderPrefs(readerPrefs.copy(docxPaperTheme = theme)) },
                            label = { Text(if (isAr) theme.labelAr else theme.labelEn) },
                            modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                        )
                    }
                }
            }
            ScholarHairlineDivider()
            EcoToggleRow(
                title = if (isAr) "القراءة الليلية لملفات PDF" else "PDF Night Reading Mode",
                subtitle = if (isAr) "عكس ألوان الصفحات لراحة العين" else "Invert bright pages for comfortable night reading",
                checked = readerPrefs.pdfNightMode,
                onCheckedChange = { onUpdateReaderPrefs(readerPrefs.copy(pdfNightMode = it)) },
                testTag = "settings_reader_night_mode"
            )
        }

    }
}

@Composable
internal fun ExamSchedule(
    language: AppLanguage,
    prefs: NotificationPreferences,
    update: (NotificationPreferences) -> Unit,
    onPermission: () -> Unit
) {
    val ar = language == AppLanguage.AR
    val context = LocalContext.current
    var editing by remember { mutableStateOf<ExamReminderItem?>(null) }
    var deleting by remember { mutableStateOf<ExamReminderItem?>(null) }
    val date = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
    val now = System.currentTimeMillis()
    val ordered = prefs.examReminders.sortedWith(compareBy({ it.examEpochMillis < now }, { it.examEpochMillis }))
    fun save(item: ExamReminderItem) {
        update(prefs.copy(examReminders = prefs.examReminders.filterNot { it.id == item.id } + item))
        if (item.enabled && prefs.examRemindersEnabled && !StudyNotificationManager.hasNotificationPermission(context)) onPermission()
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = {
            editing = ExamReminderItem(UUID.randomUUID().toString(), "", examEpochMillis = System.currentTimeMillis() + 172800000L)
        }, modifier = Modifier.fillMaxWidth().testTag("settings_add_exam_reminder_button")) {
            Text(if (ar) "إضافة اختبار" else "Add exam")
        }
        if (!prefs.examRemindersEnabled) Text(if (ar) "التذكيرات متوقفة من الإعدادات" else "Notifications disabled in settings")
        if (ordered.isEmpty()) Text(if (ar) "لا توجد اختبارات مجدولة" else "No exams scheduled")
        ordered.forEach { exam ->
            ScholarGroupedContainer {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(listOf(exam.subjectName, exam.title).filter { it.isNotBlank() }.joinToString(" · "),
                            Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        Switch(exam.enabled, { save(exam.copy(enabled = it)) }, enabled = exam.examEpochMillis > now)
                    }
                    Text(date.format(Date(exam.examEpochMillis)))
                    Text(if (exam.examEpochMillis <= now) (if (ar) "انتهى" else "Past")
                        else if (ar) "تذكير قبل ${exam.remindHoursBefore} س" else "Remind ${exam.remindHoursBefore} h before")
                    Row {
                        TextButton(onClick = { editing = exam }) { Text(if (ar) "تعديل" else "Edit") }
                        TextButton(onClick = { deleting = exam }) { Text(if (ar) "حذف" else "Delete") }
                    }
                }
            }
        }
    }
    deleting?.let { item ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text(if (ar) "حذف ${item.title}؟" else "Delete ${item.title}?") },
            confirmButton = { TextButton(onClick = {
                update(prefs.copy(examReminders = prefs.examReminders.filterNot { it.id == item.id }))
                deleting = null
            }) { Text(if (ar) "حذف" else "Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(if (ar) "إلغاء" else "Cancel") } })
    }
    editing?.let { exam ->
        var title by remember(exam) { mutableStateOf(exam.title) }
        var subject by remember(exam) { mutableStateOf(exam.subjectName) }
        var time by remember(exam) { mutableStateOf(exam.examEpochMillis) }
        var lead by remember(exam) { mutableIntStateOf(exam.remindHoursBefore) }
        AlertDialog(onDismissRequest = { editing = null },
            title = { Text(if (ar) "موعد الاختبار" else "Exam details") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, singleLine = true, label = { Text(if (ar) "الاختبار" else "Exam") })
                    OutlinedTextField(subject, { subject = it }, singleLine = true, label = { Text(if (ar) "المادة" else "Subject") })
                    OutlinedButton(onClick = {
                        val cal = Calendar.getInstance().apply { timeInMillis = time }
                        android.app.DatePickerDialog(context, { _, y, m, d ->
                            cal.set(y, m, d)
                            android.app.TimePickerDialog(context, { _, hour, minute ->
                                cal.set(y, m, d, hour, minute, 0)
                                cal.set(Calendar.MILLISECOND, 0)
                                time = cal.timeInMillis
                            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), true).show()
                        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
                    }) { Text(date.format(Date(time))) }
                    if (time <= now) Text(if (ar) "اختر موعدًا قادمًا" else "Choose a future time")
                    Text(if (ar) "ذكّرني قبل (ساعة)" else "Hours before")
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1, 3, 12, 24).forEach { hours ->
                            FilterChip(lead == hours, { lead = hours }, label = { Text(hours.toString()) })
                        }
                    }
                }
            },
            confirmButton = { Button(enabled = title.isNotBlank() && time > now, onClick = {
                if (time > System.currentTimeMillis()) {
                    save(exam.copy(title = title.trim(), subjectName = subject.trim(), examEpochMillis = time, remindHoursBefore = lead))
                    editing = null
                }
            }) { Text(if (ar) "حفظ" else "Save") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(if (ar) "إلغاء" else "Cancel") } })
    }
}

@Composable
private fun EcoToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ScholarSpacing.md, vertical = 10.dp)
            .heightIn(min = ScholarSizes.minTouchTarget),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
